# Linux mod-isolation launcher (`openggf-isolate`)

`openggf-isolate` starts the isolated game worker
(`com.openggf.isolation.IsolatedGameMain`) inside a Linux OS sandbox built
from bubblewrap, a libseccomp filter and a transient systemd user scope with
cgroup v2 limits. It fails closed: when any part of the sandbox or its limits
cannot be established and verified, the worker is not started.

This folder owns only the Linux launcher and its tests. The worker, the
protocol, packaging and the Windows, macOS and Android launchers live
elsewhere.

## Interface for the parent

```
openggf-isolate <runtime-root>
```

- Exactly one argument: the absolute path of a dedicated, trusted, read-only
  installed runtime root. Anything else exits 64.
- The launcher is a Python 3.9+ script with no third-party modules. Its
  shebang is `#!/usr/bin/python3 -I`. A parent that prefers to name the
  interpreter can run `/usr/bin/python3 -I <launcher> <runtime-root>`.
- Spawn it from the host JVM with `ProcessBuilder` and three pipes
  (the default `Redirect.PIPE`). File descriptors 0 and 1 must be pipes;
  fd 2 must be a pipe, a regular file or `/dev/null`. A terminal on any of
  them exits 78.
- The launcher writes nothing to stdout. Its own diagnostics go to stderr,
  one line each, prefixed `openggf-isolate:`. The worker's stdin and stdout
  are the parent's pipes, passed through unchanged as raw bytes.

### Runtime root layout

```
<runtime-root>/
  bin/java                 Java 25 launcher (jlink image, JDK or JRE)
  lib/openggf-worker.jar   fat worker jar with every dependency
  lib/...                  the Java runtime's own files
```

The launcher rejects the root (exit 78) unless all of these hold:

- the path is absolute, exists, is a directory and contains no `..`;
- it is not `/`, a top-level system directory, the user's home or an
  ancestor of it, and does not contain the user's home;
- every entry beneath it is owned by the current user or root, is not
  group- or world-writable, and is not setuid or setgid;
- every symlink beneath it resolves inside the root (distribution JDKs that
  link into `/etc` are refused; stage a `jlink` image instead);
- `bin/java` is a regular executable file and `lib/openggf-worker.jar` is a
  regular file, both inside the root.

The root is mounted read-only at `/opt/openggf/runtime` inside the sandbox.
Nothing else from the parent's file system is visible except the system
library directories listed below.

### What the worker sees

| Item | Value inside the sandbox |
| --- | --- |
| Command | `/opt/openggf/runtime/bin/java <JVM options> -cp /opt/openggf/runtime/lib/openggf-worker.jar com.openggf.isolation.IsolatedGameMain` (no program arguments) |
| Working directory | `/sandbox/work`, empty, private, writable |
| `java.io.tmpdir`, `TMPDIR` | `/sandbox/tmp` (`/tmp` links to it) |
| `user.home`, `HOME` | `/sandbox/home` |
| Writable storage | one private tmpfs at `/sandbox`, 256 MiB where bubblewrap supports `--size`; always charged to the cgroup memory limit; discarded at exit |
| JVM options | `-Xms32m -Xmx512m -XX:MaxMetaspaceSize=256m -XX:ReservedCodeCacheSize=128m -XX:MaxDirectMemorySize=256m -XX:ActiveProcessorCount=2 -XX:+DisableAttachMechanism -XX:-UsePerfData -XX:+ExitOnOutOfMemoryError -XX:ErrorFile=/sandbox/tmp/hs_err_pid%p.log -Djava.io.tmpdir=/sandbox/tmp -Duser.home=/sandbox/home -Duser.name=openggf -Djava.awt.headless=true -Dopenggf.headless.gl=surfaceless-egl -Dfile.encoding=UTF-8 --enable-native-access=ALL-UNNAMED` |
| Environment | cleared, then only `PATH=/opt/openggf/runtime/bin`, `HOME`, `TMPDIR`, `USER=openggf`, `LANG`/`LC_ALL=C.UTF-8`, `TZ=UTC`, `MALLOC_ARENA_MAX=2`, `XDG_CACHE_HOME`/`XDG_CONFIG_HOME`/`XDG_DATA_HOME` under the home, and the Mesa variables below |
| Graphics | `EGL_PLATFORM=surfaceless`, `__EGL_VENDOR_LIBRARY_FILENAMES` naming a launcher-written Mesa vendor file, `LIBGL_ALWAYS_SOFTWARE=1`, `GALLIUM_DRIVER=llvmpipe`, `LP_NUM_THREADS=2`, `MESA_SHADER_CACHE_DISABLE=true`, `__GLX_VENDOR_LIBRARY_NAME=mesa` |
| Devices | a minimal `/dev` (null, zero, full, random, urandom, tty, shm); no `/dev/dri`, no GPU, no input or sound devices |
| `/proc` | a fresh procfs for the sandbox's own PID namespace |
| Identity | `/etc/passwd` and `/etc/group` contain only the sandbox user `openggf`; host name `openggf-sandbox` |

The worker gets no arguments, no mod paths and no ROM paths from the
launcher. Mods, ROM bytes and every other input must reach it over stdin.
LWJGL may extract its natives under `/sandbox/tmp`, which allows execution.

### Host requirements

Checked at every launch; a missing one exits 69 with a message naming it.

- Linux on x86_64 or aarch64, cgroup v2 mounted at `/sys/fs/cgroup`.
- `bwrap` (bubblewrap) at `/usr/bin/bwrap` or `/bin/bwrap`. The launcher
  reads `bwrap --help` and refuses to start unless every option it uses is
  listed (bubblewrap 0.6 or newer has them). `--disable-userns` (0.8+) and
  `--size` are used when listed. Unprivileged user namespaces must be usable
  by bubblewrap; on Ubuntu 23.10 and later AppArmor restricts them to
  profiles with a `userns` rule, and whether the stock profile set covers
  `/usr/bin/bwrap` was not verified here.
- `libseccomp.so.2`.
- `systemd-run` and a running systemd user manager reachable through
  `XDG_RUNTIME_DIR` or `DBUS_SESSION_BUS_ADDRESS`, with the CPU, memory and pids
  controllers delegated to it.
- Mesa with GLVND: `libEGL.so.1`, `libGL.so.1`, `libOpenGL.so.0`,
  `libGLESv2.so.2`, `libEGL_mesa.so.0`, and llvmpipe as either
  `libgallium-*.so` or `dri/swrast_dri.so`.
  Arch: `mesa libglvnd`. Ubuntu: `libegl1 libgl1 libopengl0 libgles2
  libegl-mesa0 libgl1-mesa-dri`.

## Sandbox layers

1. **Supervisor.** The launcher process stays alive outside the sandbox. It
   holds a pidfd on its parent and on its child. When the parent process
   dies, or the launcher receives SIGTERM, SIGINT or SIGHUP (session hang-up),
   it SIGKILLs the sandbox through the pidfd and then kills anything left in
   the scope through systemd. It never signals a process it did not start.
   It uses process-level pidfds, not `PR_SET_PDEATHSIG`, so the host JVM may
   spawn it from any thread.
2. **Resource limits.** `systemd-run --user --scope --collect` creates a
   transient `openggf-isolate-<random>.scope` with `MemoryMax=1536M`,
   `MemorySwapMax=0`, `TasksMax=512` and `CPUQuota=200%`. Before starting
   bubblewrap, the launcher reads its own cgroup's `memory.max`,
   `memory.swap.max`, `cpu.max` and `pids.max` and refuses to continue unless they match.
   On systemd 253 and later the scope also gets `OOMPolicy=kill`, so an
   out-of-memory kill takes down the whole sandbox at once (otherwise
   systemd's default `stop` terminates the rest with SIGTERM).
   A missing CPU controller stops the launch. The launcher also sets
   `RLIMIT_CORE=0`, `RLIMIT_NOFILE=4096`, `RLIMIT_FSIZE=256 MiB` and caps
   `RLIMIT_MEMLOCK` at 64 MiB. The scope vanishes when its processes exit.
3. **Namespaces.** `bwrap --unshare-all --unshare-user --disable-userns
   --die-with-parent --new-session --cap-drop ALL --clearenv`, with
   `PR_SET_PDEATHSIG` also set on the launcher's child before it execs
   `systemd-run`, so the chain dies with the supervisor even before
   bubblewrap's own `--die-with-parent` takes effect: new user, mount,
   PID, network (loopback only), IPC, UTS and cgroup namespaces, no nested
   user namespaces, no capabilities, a new session with no controlling
   terminal. Killing bubblewrap kills every process in the PID namespace.
4. **File system.** Read-only binds of the runtime root and of the host
   library directories (`/usr/lib`, plus `/usr/lib64`, `/lib`, `/lib64` as
   directories or the host's own symlinks) and `/etc/ld.so.cache`; synthetic
   read-only `/etc/passwd`, `/etc/group` and EGL vendor file; one private
   tmpfs. Not mounted: `/home`, `/root`, `/run` (no session, D-Bus, Wayland,
   X11, PulseAudio or PipeWire sockets), `/tmp`, `/var`, `/sys`, `/usr/bin`,
   `/usr/share`, the rest of `/etc`, `/dev/dri`.
5. **Seccomp.** A default-allow libseccomp filter (in the style of Flatpak's
   and Docker's default profiles) that returns an error for: `socket` of any
   family, `socketpair` other than `AF_UNIX`, mount and the new mount API,
   `unshare`, `setns`, `clone`/`clone3` namespace flags (`clone3` returns
   `ENOSYS` so glibc falls back to `clone`), `ptrace`, `process_vm_*`,
   `pidfd_getfd`, `kcmp`, `bpf`, `perf_event_open`, `userfaultfd`,
   `io_uring_*`, kernel keyrings, module and kexec calls, `open_by_handle_at`,
   `name_to_handle_at`, `fanotify_init`, clock and time setting, swap, reboot,
   `syslog`, `acct`, `quotactl`, `chroot`, `pivot_root`, `vhangup`, NUMA page
   migration, `ioctl(TIOCSTI)`, `ioctl(TIOCLINUX)` and `personality` flags that
   disable ASLR or imply executable reads. Calls from a foreign architecture
   ABI (i386 or x32 on x86_64) kill the process.

## Exit status

| Code | Meaning |
| --- | --- |
| 0–63, 79–127 | The worker's own exit status, passed through. |
| 64 | Usage error: not exactly one absolute argument. |
| 69 | A host requirement above is missing. |
| 71 | The sandbox or its limits could not be set up or verified (for example the scope was not created, a cgroup limit did not match, or the seccomp filter could not be built). |
| 78 | The runtime root or the stdio descriptors failed validation. |
| 128+N | The worker or the sandbox was killed by signal N. 137 (SIGKILL): out-of-memory kill with `OOMPolicy=kill`, or the launcher killed the sandbox after parent death or SIGTERM/SIGINT/SIGHUP. 143 (SIGTERM): out-of-memory kill on systemd older than 253. 159 (SIGSYS): a system call from a foreign ABI. |
| 3 | HotSpot's `-XX:+ExitOnOutOfMemoryError` (Java heap exhausted). |

The worker should avoid 64, 69, 71 and 78 as its own exit codes. A
bubblewrap failure inside the sandbox's own setup (after the scope is
verified) reports bubblewrap's status 1 with a `bwrap:` line on stderr; the
parent cannot tell it from a worker exit 1 by status alone.

## Tests

```
OPENGGF_ISOLATE_TEST_TMPDIR="$HOME/scratch/agent-tmp/runtime" \
agent-run --cores 6 --mem 2G --est 1m --label "openggf-isolate tests" -- \
  python3 -I tools/mod-isolation/linux/tests/test_openggf_isolate.py -v
```

The tests use only synthetic inputs. They build a disposable `jlink` runtime
from the JDK named by `OPENGGF_ISOLATE_TEST_JDK` (default: the `java` on
`PATH`), compile the probe worker in `tests/probe/` into
`lib/openggf-worker.jar`, and run it through the real launcher. They need
the same host requirements as the launcher plus a JDK 25 with `jlink` and
`javac`. With no `OPENGGF_ISOLATE_TEST_TMPDIR` they use Python's default
temporary directory. Each test is bounded by a timeout and removes its
files afterwards. The sandbox scopes run outside agent-run's own cgroup, so
agent-run does not see their memory; the memory-limit test briefly reaches
the 1.5 GiB scope limit.

The probe checks, from inside the sandbox: byte-exact binary stdio, the
private writable working, temporary and home directories, a cleared
environment, invisible host paths (home, `/run/user`, D-Bus, X11 and Wayland
sockets, a host sentinel file), refused writes outside the tmpfs, the heap
cap, the PID, network and UTS namespaces, refused `socket`, `unshare`,
`mount`, `ptrace`, `io_uring_setup`, `clone3`, `personality` and `TIOCSTI`,
working `socketpair`, NIO selectors and pipes, absent host binaries, and a
real llvmpipe GL context through surfaceless EGL with a pixel read-back.
Outside the probe, they check argument, root and stdio rejection, the task
limit, the memory limit, and cleanup after the parent is SIGKILLed or the
launcher gets SIGTERM.

## Limits and remaining gaps

See [Local qualification](#local-qualification) for what was run where.

- This is a same-kernel sandbox. A kernel vulnerability reachable through the
  allowed system calls (the filter is a denylist, and the JVM, LWJGL and
  Mesa need a wide set) escapes it. It is not a virtual machine.
- Exec is allowed from the private tmpfs (LWJGL extracts natives there), and
  the worker runs with `--enable-native-access=ALL-UNNAMED`. Untrusted mod
  code inside the JVM must be assumed able to run arbitrary native code with
  the sandbox's privileges; the OS sandbox, not the JVM, is the boundary.
- The host library directories are readable in full. They hold no user data
  but do reveal installed packages and versions.
- `/proc/cpuinfo`, `/proc/meminfo` and similar host-wide procfs files remain
  readable, as in other bubblewrap sandboxes.
- `CPUQuota=200%` limits the whole session to two logical processors of CPU time.
- No fallback exists for hosts without a systemd user manager, cgroup v2 or
  usable unprivileged user namespaces; the launcher refuses to start there.
- The filter is built for the native ABI only (x86_64 or aarch64).
- Not qualified on Ubuntu by this change; see below.

## Local qualification

2026-12-21, on the base `next` 7e359afc18 plus this folder (uncommitted):

| Host component | Version |
| --- | --- |
| Distribution, kernel | Arch Linux (CachyOS kernel 7.3.4), x86_64, glibc 2.44 |
| bubblewrap, libseccomp | 0.13.1, 2.6.0 |
| systemd (user manager) | 262.2, cgroup v2 with cpu, io, memory and pids delegated |
| Mesa, libglvnd | 26.3.1 (llvmpipe, LLVM 23.1.5), 1.7.0 |
| Python, JDK | 3.14.10, OpenJDK 25.0.5 (runtime root: `jlink` image of `java.base`) |

The 15-test suite passed through `agent-run` in about six seconds.
The launch checks rejected an incorrect memory limit and a 300% CPU quota
before starting the worker. The running sandbox reported `200000 100000`
in `cpu.max`. The original 14 checks also passed in four earlier runs.
Observed inside the sandbox: renderer `llvmpipe (LLVM 23.1.5,
256 bits)`, OpenGL 4.6 compatibility through surfaceless EGL 1.5 from the
Mesa vendor, clear colour read back as (64, 128, 191, 255); `Seccomp: 2`,
`NoNewPrivs: 1`, empty capability sets; only `lo` in the network namespace;
two visible processes. The thread probe stopped at 491 threads; the native
allocation probe was killed by the kernel OOM killer at about 1.5 GiB
(status 137); the x32 system call ended the process with SIGSYS (159). A
cold launch to the worker's first frame took about 0.2 to 0.4 seconds.

Found and fixed during qualification: HotSpot writes unified-logging
warnings (for example a failed thread start) to stdout by default, which
corrupted the binary protocol. The launcher now passes `-Xlog:disable
-Xlog:all=warning:stderr:uptime,level,tags -XX:+DisplayVMOutputToStderr`,
and the thread test asserts that stdout stays clean.

The [game session checks](../README.md#exercise-the-packaged-game-on-linux)
exercise the real staged worker, LWJGL, graphics context and save handshake.
The startup timing above applies only to the lightweight fixture.

Not qualified:

- Ubuntu (22.04 or 24.04): not run. Ubuntu 22.04's bubblewrap 0.6.1 lacks
  `--disable-userns` and `--size`, so it relies on seccomp for nested
  namespaces and on the cgroup for tmpfs size. Ubuntu 24.04's AppArmor
  user-namespace restriction for `bwrap` is unverified, and its systemd
  (255) is used with `OOMPolicy=kill`; 22.04's systemd 249 is not, and may
  not delegate the CPU controller, which prevents a launch.
- aarch64: the filter supports it, but no run was made.
- A failing `bwrap --help` feature check, a missing Mesa library, and a host
  without a systemd user manager are coded to exit 69 but have no automated
  test, since faking them needs changes to trusted system paths.
