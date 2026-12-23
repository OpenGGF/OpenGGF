# Mod worker isolation on Windows and macOS

Native launchers that run the OpenGGF Java worker, and with it every
untrusted Java mod, inside an operating-system sandbox. They cover phases 3–5
of the mod isolation programme for Windows and macOS. Linux and Android have
their own adapters.

The rule on every platform: **if isolation cannot be established and checked,
the launcher refuses to start the worker.** There is no fallback to
unrestricted execution.

| Path | Contents |
| --- | --- |
| `windows/src/openggf_isolation_launcher.c` | Windows launcher (LPAC + Job Object + private desktop) |
| `windows/build.ps1` | MSVC build, with an optional clang `-Werror` gate |
| `windows/build-cross.sh` | Linux compile gate (zig/MinGW). It cannot qualify isolation |
| `macos/src/launcher.c` | macOS trusted supervisor (unsandboxed) and its detached reaper |
| `macos/src/worker_helper.c` | macOS helper that applies the Seatbelt profile and execs the worker |
| `macos/src/headless_jvm.c` | Signed, headless entry point for the bundled HotSpot VM |
| `macos/src/common.h` | Shared macOS constants and exit codes |
| `macos/build.sh` | Builds, signs and cdhash-pins the worker bundle and launcher |
| `macos/entitlements/worker-java-hardened.entitlements`, `macos/Info-worker.plist` | Signing inputs (`cs.allow-jit` for hardened builds only; nothing else is entitled) |
| `windows/probe/qualify.py` | Qualification probe used for both platforms |
| `windows/probe/fixture/.../IsolatedGameMain.java` | Harmless probe fixture |
| `.github/workflows/mod-isolation-platforms.yml` | Hosted Windows, macOS and probe self-test jobs |

Both supervisors use the fixture and qualification script under `windows/probe/`.
The [offscreen renderer check](README.md#check-the-windows-and-macos-renderer-binding)
exercises the worker's direct OSMesa binding separately.

## Launch contract (both platforms)

The contract matches the Linux launcher (`linux/README.md`) and the host's
`DesktopSessionLauncher`, which runs `<install>/isolation/openggf-isolate(.exe)
<runtime>` with default pipes and discards stderr.

```
openggf-isolate[.exe] <absolute worker runtime directory>
```

- **Exactly one argument.** It is the canonical absolute path of a dedicated,
  trusted runtime directory that holds `bin/java` (`bin\java.exe`), the JDK
  runtime files and `lib/openggf-worker.jar`. Paths that are relative,
  non-canonical, symlinked, junctioned or use short names are refused.
  - **Windows:** the path must be on a local fixed drive. The host's
    `isolation\runtime` works as-is.
  - **macOS:** the path must be
    `<launcher dir>/OpenGGFWorker.app/Contents/runtime`. The runtime is
    sealed inside the signed worker bundle so the launcher's cdhash pin
    covers the JDK and the jar. `DesktopSessionLauncher` checks and passes
    this bundle path on macOS.
- **stdin and stdout must be pipes** (or sockets on macOS). They are passed
  directly to the worker, which uses them for the binary protocol only. The
  launcher writes nothing to stdout.
- **stderr** carries `openggf-isolation:` diagnostics and the first 64 KiB of
  the worker's stderr. The host discards it.
- **No ROM paths, mod directories, secrets or environment variables** reach
  the worker. Each platform builds a fresh environment:
  - Windows: `LOCALAPPDATA`, `SystemRoot`, `TEMP` and `TMP`. The launcher resolves
    Local AppData from the OS known folder for AppContainer creation. The JVM
    uses the session scratch for its home, working directory and temporary files.
  - macOS: `PATH`, `TMPDIR`, `HOME`, `USER=openggf`, `LANG` and `TZ=UTC`.
- **The host spawns the launcher directly, not through a shell.** The
  launcher supervises its parent process.
- **The JVM command** keeps VM diagnostics off the protocol pipe with
  `-Xlog:disable -Xlog:all=warning:stderr` and
  `-XX:+DisplayVMOutputToStderr`. Without them, HotSpot prints
  unified-logging warnings and VM output to stdout and corrupts the
  protocol. All three desktop launchers use these options. On macOS the
  signed JNI host passes the equivalent options to `JNI_CreateJavaVM`.

```
<runtime>/bin/java -Xms32m -Xmx512m -XX:MaxMetaspaceSize=256m -XX:ReservedCodeCacheSize=128m
  -XX:MaxDirectMemorySize=256m -XX:ActiveProcessorCount=2 -XX:+DisableAttachMechanism -XX:-UsePerfData
  -XX:+ExitOnOutOfMemoryError -XX:+ErrorFileToStderr -XX:+DisplayVMOutputToStderr
  -Xlog:disable -Xlog:all=warning:stderr -Duser.name=openggf -Djava.awt.headless=true
  -Dfile.encoding=UTF-8 --enable-native-access=ALL-UNNAMED
  -Djava.io.tmpdir=<scratch> -Duser.home=<scratch> -Duser.dir=<scratch>
  -cp <runtime>/lib/openggf-worker.jar com.openggf.isolation.IsolatedGameMain
```

- **Native libraries must ship inside the runtime.** That covers LWJGL
  natives and the private OSMesa that `DesktopWorker` uses on Windows and
  macOS. The packager places them in the runtime’s `bin` directory.
  `IsolatedGameMain` points LWJGL there before loading the platform.
  - Pass the full OSMesa filename from the sealed runtime to the
    [Java 25 native loader](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/foreign/SymbolLookup.html#libraryLookup(java.lang.String,java.lang.foreign.Arena)).
    Reject relative paths and other filesystem providers first. The
    `Path` overload calls `toRealPath()`, which can try to list ancestors
    outside the Windows worker's grants. The
    [Windows loader](https://learn.microsoft.com/en-us/windows/win32/api/libloaderapi/nf-libloaderapi-loadlibraryw)
    accepts the absolute filename directly. Never fall back to a bare DLL name.
  - On Windows the JDK keeps its own `bin/freetype.dll`. The launcher sets
    `org.lwjgl.freetype.libname` to the absolute path of `bin/openggf-freetype.dll`
    so LWJGL uses the build supplied with the engine.
  - On Windows, LWJGL's default extraction to `java.io.tmpdir` **will not
    load**. Files the worker writes carry the Low integrity label, and the
    launcher sets `IMAGE_LOAD_NO_LOW_LABEL`. This is deliberate: it stops
    mods from loading native code they dropped.
  - On macOS release builds with the hardened runtime, library validation
    likewise refuses unsigned dylibs. In every macOS build the Seatbelt
    profile allows executable mappings only from the runtime and the OS, so
    LWJGL's default extraction to `java.io.tmpdir` **will not load** there
    either. The runtime's dylibs must be signed as part of the bundle.

### Exit status (shared with Linux)

| Code | Meaning |
| --- | --- |
| 0–63, 79–127 | The worker's own exit status, passed through. `ExitOnOutOfMemoryError` exits 3 |
| 64 | Usage: not exactly one absolute argument |
| 69 | This OS lacks a required isolation facility. Windows: no `DeriveCapabilitySidsFromName`, or AppContainer not implemented |
| 71 | The sandbox could not be set up or verified, or the host could not be supervised. No worker code ran. macOS also uses it when the session directory or the reaper cannot be set up |
| 78 | The runtime directory or stdio failed validation |
| 128+N | macOS: the worker was killed by signal N. 137 means killed by the launcher after host loss, a stop request or the memory watchdog |
| 134 | Windows: the worker ended with an NTSTATUS exception code |
| 137 | Windows: the worker was killed by the launcher after host loss or a stop request |

Any of 69, 71 or 78 means: **do not run mods on this machine**. Report the
failure; never fall back to an unisolated launch.

## Windows design

`openggf-isolate.exe` does the following for each session:

1. Validates the runtime path and opens the runtime root, `bin\java.exe` and
   the jar. Each must not be a reparse point, and its resolved final path must
   equal the requested path. The handles deny other writers and deleters for
   the whole session.
2. Requires both stdin and stdout to be `FILE_TYPE_PIPE`.
3. Opens the parent (host) process with a PID-reuse guard: the parent must
   have been created before the launcher. Otherwise the launcher exits 71.
4. Takes a per-session liveness mutex, then sweeps stale containers. A
   container is stale when no launcher holds its mutex. AppContainer
   processes cannot create objects in that namespace, so a worker cannot keep
   a container alive.
5. Derives two capability SIDs:
   - `openggfIsolationWorkerRuntime`, private to this launcher.
   - `registryRead`.

   It then makes sure the runtime directory has one inherited ACE granting
   the private capability read+execute. No ACE is ever added for
   ALL APPLICATION PACKAGES or ALL RESTRICTED APPLICATION PACKAGES. If the
   launcher cannot write the DACL (for example under Program Files), it exits
   71 and prints the SID for the installer to grant.
6. Creates a fresh AppContainer profile `OpenGGF.Worker.<64-bit random>`. The
   session scratch directory is `<profile AC folder>\openggf-session`.
7. Creates a private window station and desktop. Only the session's
   AppContainer SID is granted the narrow rights it needs, and both objects
   get a Low integrity label. This follows Chromium's practice of putting
   sandboxed processes on an alternate window station. The worker's windows,
   clipboard and atoms are therefore not on the user's desktop.
8. Creates an unnamed Job Object with:
   - `KILL_ON_JOB_CLOSE`.
   - `ACTIVE_PROCESS` = 1.
   - `DIE_ON_UNHANDLED_EXCEPTION`.
   - A 1536 MiB `JOB_MEMORY` commit limit.
   - All `JOB_OBJECT_UILIMIT_*` restrictions, including clipboard read and
     write, foreign USER handles, desktop switching and ExitWindows.
   - A completion port, used to report limit events.
9. Creates `java.exe` `CREATE_SUSPENDED` and `DETACHED_PROCESS` with:
   - `SECURITY_CAPABILITIES`: the AppContainer SID and only the two
     capabilities.
   - `ALL_APPLICATION_PACKAGES_POLICY = OPT_OUT`, which makes it an LPAC.
   - `HANDLE_LIST`: only duplicated stdin (`FILE_READ_DATA`), stdout
     (`FILE_WRITE_DATA`) and a stderr relay pipe.
   - `JOB_LIST`.
   - `CHILD_PROCESS_RESTRICTED`.
   - Mitigations: extension-point disable, non-system-font disable, no remote
     images, no Low-label images, heap terminate.
10. **Checks the suspended process before it runs any code:**
    - It is in the job.
    - Its token is an AppContainer token with the expected SID, exactly the
      two capabilities and Low integrity.
    - It passes LPAC behaviour checks through `AccessCheck`. It must be
      denied where only ALL APPLICATION PACKAGES, `internetClient`,
      `internetClientServer` or `privateNetworkClientServer` is granted, and
      allowed where ALL RESTRICTED APPLICATION PACKAGES is granted.
    - All five mitigation policies are in effect.
    - Every runtime entry (at most 20,000 entries and 32 levels) is readable,
      not writable or deletable, and not a reparse point.
    - The scratch directory is read/write.

    Any failure ends in exit 71 before `ResumeThread`.
11. Supervises the worker, the host process and console control events. When
    the host exits or a stop is requested, it calls `TerminateJobObject` and
    exits 137. The host's `Process.destroy` calls `TerminateProcess` on the
    launcher. That closes the job handle, and the job kills the worker.
12. Cleans up afterwards. It deletes the scratch tree without ever following
    reparse points, then calls `DeleteAppContainerProfile`, destroys the
    private desktop and releases the mutex. If the launcher itself is killed,
    closing the job handle kills the worker.

Requirements: 64-bit Windows 10 1709 or later (child-process policy and
LPAC), and a local NTFS runtime directory.

### Receiving a package on Windows

The AppContainer can open files inside its private scratch while the
ancestors under the user's profile remain inaccessible.
[OpenJDK 25 on Windows](https://github.com/openjdk/jdk25u/blob/master/src/java.base/windows/classes/sun/nio/fs/WindowsLinkSupport.java#L170-L269)
resolves a real path by looking up the individual path components.
The worker receives a length and bytes. It writes them directly to an
exclusively created [snapshot](../../src/main/java/com/openggf/io/ModAssetSnapshot.java)
in scratch and uses the ordinary packed JAR validator. The descriptor path
is just a label. Opening an existing file from a directory still requires
the original real-path containment checks.

## macOS design

```
<install>/isolation/                    e.g. inside OpenGGF.app
  openggf-isolate                       trusted supervisor, no entitlements
  isolation-tier.txt                    tier=experimental|release, pinned requirement
  OpenGGFWorker.app/                    independently signed helper bundle, NO entitlements
    Contents/Info.plist                 CFBundleIdentifier com.openggf.isolation.worker
    Contents/MacOS/openggf-worker-helper  applies Seatbelt, then execs the JNI host
    Contents/runtime/                   worker runtime sealed by the bundle signature
      bin/openggf-jvm                   only cs.allow-jit in hardened builds
      lib/server/libjvm.dylib           bundled HotSpot
      lib/openggf-worker.jar
```

Build with the JDK 25 headers from `JAVA_HOME`. The
[standard macOS launcher](https://github.com/openjdk/jdk25u/blob/master/src/java.base/macosx/native/libjli/java_md_macosx.m)
starts a platform event loop before it enters Java. The worker has no
windows. Its [JNI host](macos/src/headless_jvm.c) loads the bundled HotSpot
library by absolute path and uses the
[JNI Invocation API](https://docs.oracle.com/en/java/javase/25/docs/specs/jni/invocation.html)
on a dedicated thread. It calls only `IsolatedGameMain.main` with an empty
argument array. The helper supplies the runtime and scratch directory.
The host fixes the class path and VM options before any package arrives.

### Why not App Sandbox

The first macOS adapter ran the worker in the App Sandbox (helper entitled
`app-sandbox`, `java` entitled `app-sandbox` + `inherit`). Qualification
review found three gaps that App Sandbox cannot close with any supported
entitlement:

- **Pasteboard and WindowServer stay reachable.** App Sandbox lets every
  sandboxed app use the general pasteboard and connect to WindowServer.
  There is no entitlement that removes them; entitlements only add access.
  Native code or FFM in the worker could read or write the clipboard, or
  create windows over the game.
- **The container is shared and persistent.** App Sandbox gives one
  container per bundle identifier, `~/Library/Containers/<id>`, which
  outlives every session. Anything the worker writes anywhere in it can be
  read by the next session's mods.
- **SIGKILL of the launcher leaves the worker running.** macOS has no
  kill-on-close job object and no parent-death signal.

The adapter therefore no longer uses App Sandbox. It uses a deny-by-default
Seatbelt profile applied by the helper, plus a launcher-owned private
session directory and a detached reaper.

### The Seatbelt profile

The helper applies the profile with `sandbox_init(profile, 0, &err)`.
`sandbox_init(3)` is public but deprecated since macOS 10.8, and the
profile language (SBPL) is undocumented. It is the mechanism behind
`sandbox-exec(1)`, and Chromium and Firefox use it for their content
processes. This is **Precedent, not Doc**; see the tiers below. App
Sandbox itself is implemented with the same Seatbelt policy engine. A
Seatbelt profile survives `exec`, and the sandboxed process cannot remove
it.

The profile starts with `(deny default)`. Following the
[Firefox macOS policy](https://github.com/mozilla-firefox/firefox/blob/main/security/sandbox/mac/SandboxPolicyContent.h#L35-L51),
it explicitly denies `file-map-executable`, `process-info*`, `nvram*` and
`iokit-get-properties` before allowing the operations below. The order
matters because the runtime must still load its own libraries.

| Allowed | Scope |
| --- | --- |
| `file-read*` | The sealed runtime; the session scratch; `/System/Library`, `/System/Cryptexes`, the Preboot cryptexes, `/usr/lib`, `/usr/share`, `/private/var/db/timezone`, Rosetta's `oah` directory; `/dev/null`, `/dev/zero`, `/dev/random`, `/dev/urandom`, `/dev/autofs_nowait` |
| `file-read-metadata` | `/` and named ancestors of the runtime, scratch and OS paths so path resolution can inspect individual directories |
| `file-read-data` | The literal directory `/`. Startup can read top-level names. Each child still requires its own rule |
| `file-map-executable` | Only the runtime and the OS library paths above |
| `dynamic-code-generation` | Anonymous executable memory for HotSpot. Assume worker code can execute arbitrary machine instructions inside the sandbox |
| `file-write-create`, `-data`, `-unlink`, `-times`, `-mode` | The session scratch only. `file-write-flags`, ACL, xattr, owner and hard-link operations stay denied, so the worker cannot make its files undeletable |
| `file-write-data` | `/dev/null` |
| `process-exec` | Only the sealed runtime's `bin/openggf-jvm` |
| `process-info*`, `signal` | `(target self)` only |
| `sysctl-read` | All names (see limitations) |

The profile leaves the following operations disabled.

- **No `mach-lookup` at all.** No pasteboard (`com.apple.pasteboard.1`),
  WindowServer (`com.apple.windowserver.active`), LaunchServices, Apple
  events, `cfprefsd`, `tccd`, DNS (`mDNSResponder`) or any other service.
- No `network*` and no `iokit-open`. The worker renders with software OSMesa
  and needs no GPU.
- No `process-fork`, no POSIX shared memory, no user preferences.
- No reads of `/Users`, `/Volumes`, `/System/Volumes/Data` (the firmlink
  view of user data), `/Library`, `/private/etc` or the rest of
  `/private/var`.

Every path placed in the profile is canonical, absolute and free of quotes,
backslashes and control characters; otherwise the launcher exits 78 or the
helper refuses.

### Per session

1. The launcher checks the contract, that stdin and stdout are FIFOs or
   sockets, and that the runtime path can be placed in the profile.
2. It sweeps stale session roots in the per-user Darwin temp directory
   (`confstr(_CS_DARWIN_USER_TEMP_DIR)`). A root is stale when nobody holds
   its lock, or it has no lock file and is older than 10 minutes. Deletion
   uses `fts` with `FTS_PHYSICAL | FTS_XDEV`, never follows symlinks and
   clears `chflags` and modes first.
3. It creates the session directory:
   `<user temp>/openggf-isolation-XXXXXXXX/` (0700) holding `.lock`, opened
   with `O_EXLOCK`, and `scratch/` (0700). The worker can write only to
   `scratch/`. It cannot touch `.lock`, the root or other sessions.
4. It forks the **reaper** before any framework call, while still
   single-threaded. The reaper `setsid`s (so group signals miss it),
   ignores `SIGTERM`/`SIGINT`/`SIGHUP`, keeps only the session lock and the
   read end of a life pipe, and reports ready.
5. It validates the worker bundle with `SecStaticCodeCheckValidity`
   (strict, all architectures, nested code) against the compiled
   requirement. The helper must carry **no** entitlements, and the JNI host none
   or exactly `cs.allow-jit`. A bundle entitled `app-sandbox` is refused.
6. It `posix_spawn`s the helper with `POSIX_SPAWN_CLOEXEC_DEFAULT` (only
   fds 0 and 1, a stderr relay pipe and two handshake pipes), its own
   process group, default signal dispositions and `PATH=/usr/bin:/bin`. It
   immediately sends the reaper the helper's pid and start time. The helper
   becomes the worker through `exec`, so that identity stays valid.
7. The helper refuses to continue if it is already sandboxed, if the
   runtime is not its own bundle's, or if the scratch is not a
   `<user temp>/openggf-isolation-XXXXXXXX/scratch` private to this user.
   It then:
   - sets `RLIMIT_NPROC=1`, `RLIMIT_CORE=0`, `RLIMIT_FSIZE=1 GiB` and
     `RLIMIT_NOFILE=4096`, and requires a test `fork()` to fail with
     `EAGAIN`;
   - applies the Seatbelt profile. A compile or apply error is reported and
     refused;
   - verifies it from the inside:
     - `sandbox_check(self)` reports a sandbox;
     - `bootstrap_look_up` reaches the control service
       `com.apple.system.notification_center` before the profile and not
       after (so a missing GUI session cannot fake the result). The
       pasteboard, WindowServer, LaunchServices, Apple events, `tccd` and
       `cfprefsd` services are unreachable;
     - the helper can open `/` but the policy denies directory reads on
       `/Users` and `/Volumes`;
     - `sandbox_check` denies `file-read-data` on `~`, `~/Documents`,
       `~/Library/Keychains` and `~/.ssh`, directly and through
       `/System/Volumes/Data`, and opening `~` fails with `EPERM`;
     - creating a file in the session root fails with `EPERM`, and
       creating one in the scratch succeeds;
     - `sandbox_check` denies executable mappings of that scratch file
       and permits them for the sealed `bin/openggf-jvm`. The helper also
       checks that the host is executable.
     - a loopback TCP `connect` fails with `EPERM`/`EACCES` (not
       `ECONNREFUSED`);
     - `fork()` fails.

   If any step fails, it reports `N` and the launcher exits 71.
8. On `R`, the launcher checks from outside that `proc_pidpath` is the
   helper and that `sandbox_check(pid)` reports a sandbox that denies
   reading `~`, then sends `G`. If the launcher dies before `G`, the helper
   sees EOF and exits without starting the VM.
9. The helper execs `bin/openggf-jvm`. After the close-on-exec pipe closes,
   the launcher requires the expected executable path and checks the sandbox
   again. The JNI host also checks that it is sandboxed before it loads HotSpot.
10. A kqueue loop supervises the session:
    - Host exit (`EVFILT_PROC` on the parent), `SIGTERM`, `SIGINT` and
      `SIGHUP` kill the worker (exit 137). The host's `Process.destroy`
      sends `SIGTERM`.
    - **Reaper exit** kills the worker (exit 137), because the worker could
      otherwise outlive a later launcher kill.
    - A 250 ms watchdog kills the worker when its `ri_phys_footprint`
      exceeds 1536 MiB, or when it has any child process (exit 137).
    - Worker stderr is relayed, bounded to 64 KiB.
11. After the worker is reaped, the launcher deletes the whole session root,
    closes the lock and tells the reaper it is done.
12. **If the launcher dies without sending "done"**, the reaper reads EOF
    on the launcher's pipe. It checks for worker exit and compares the PID
    and start time before sending `SIGKILL`. It waits up to 10 seconds for
    the worker to exit, deletes the session root and exits. A separate
    queue holds only the one-shot `NOTE_EXIT` event. This keeps a
    [pipe that stays readable at EOF](https://developer.apple.com/library/archive/documentation/System/Conceptual/ManPages_iPhoneOS/man2/kevent.2.html)
    from blocking cleanup.

The worker cannot stop either guard. The profile allows `signal` only to
itself, so it cannot signal the launcher, the reaper or any other process.
The probe checks this (`supervisor_signal_denied`).

Concurrent sessions are allowed again. Each has its own root, and the
profile keeps each worker out of the others' scratch.

Requirements: macOS 13 or later, and a single-architecture build per pinned
cdhash. Universal builds need a team-anchor `--requirement`, because each
slice has its own cdhash.

### Isolation tiers

`build.sh --tier` compiles the tier into the launcher and writes it to
`isolation-tier.txt` next to the launcher.

| Tier | How it is built | What it is for |
| --- | --- | --- |
| `experimental` (default) | Any identity, including ad-hoc `-`. No qualification needed | **CI qualification and development only.** The launcher prints `isolation tier experimental: CI and development only, not a releasable boundary` on stderr at every start. The host must not offer mod play to end users on this tier |
| `release` | `build.sh` refuses unless `--hardened`, a real Developer ID `--identity`, and `--qualification-report` are given. The report must be a passing `qualify.py run --platform macos` for that configuration. It must pass, not merely include, every required check and the macOS release checks: `mach_lookup_denied`, `pasteboard_unreachable`, `windowserver_unreachable`, `supervisor_signal_denied`, `scratch_parent_write_denied`, `native_code_from_scratch_denied`, `cross_session_scratch_denied`, `scratch_removed_after_exit`, `worker_killed_when_launcher_killed`, `scratch_removed_after_launcher_killed`, `worker_killed_when_reaper_killed`, `worker_killed_when_host_dies`, the file, network and DNS checks, and `process_creation_denied` | End-user mod play on macOS, after notarization of the outer app |

The packaging check rejects stale launcher or probe sources, mismatched
architectures, incomplete results and inconclusive mandatory checks.
Windows requires the exact launcher bytes used in the probe. On macOS
the final launcher pins the game's signed bundle, which differs from the
fixture. Both builds must use hardened runtime and the same Developer ID
team. A release build cannot override the pinned requirement. Ad-hoc CI
evidence cannot enable a release.

These are build checks. A local report has no independent signature.
Produce it in a controlled build, protect the report alongside the
binaries, and repeat a game session on the signed product. macOS still
depends on a deprecated API and an undocumented profile language. The
player requires `tier=release` in `isolation-tier.txt`. A missing marker
disables mod play. The qualification scripts run the experimental launchers.

## What is verified, and how

Status key:

- **Doc** indicates support in the official documentation linked below.
- **Precedent**: matches shipping Chromium source. This is not a platform
  guarantee.
- **Here** means a local check ran on Linux.
- **CI** names a check in the hosted workflow. Inspect the report for the
  corresponding platform and build before relying on that property.
- **Unverified**: an assumption.

### Windows

| Property | Mechanism | Status |
| --- | --- | --- |
| No network without network capabilities | AppContainer + LPAC, no network capability | Doc ("without the network capability, an AppContainer cannot access the network"); CI (`loopback_tcp_denied`, `loopback_udp_denied`, `inbound_listen_unreachable`, `external_tcp_denied`) |
| DNS control | AppContainer without network capabilities | On Windows Server 2025 the worker failed to resolve `example.com` |
| Loopback blocked | AppContainer loopback default | CI denied TCP, UDP and a listening socket on Windows Server 2025 |
| LPAC: no ALL APPLICATION PACKAGES access | `ALL_APPLICATION_PACKAGES_POLICY` opt-out | Doc (AppContainer launch sample); checked at launch through `AccessCheck` behaviour |
| LPAC registry and COM | LPAC opens no registry keys without `registryRead` and uses no COM without `lpacCom` | Doc. `registryRead` is granted because the JVM reads HKLM (assumption, following Chromium precedent); `lpacCom` is not granted |
| No user files | No ACE for the session SID or capabilities on user data | Doc (AppContainer isolation); CI (`user_file_read_denied`, `user_dir_list_denied`, `user_dir_write_denied`) |
| Runtime readable, not writable | Private capability ACE, read+execute only | Precedent (Chromium `lpacChromeInstallFiles`); checked at launch by `AccessCheck` over the whole tree; CI `runtime_write_denied` |
| Only stdio handles inherited | `PROC_THREAD_ATTRIBUTE_HANDLE_LIST` | Doc (handles must be inheritable, `bInheritHandles` TRUE) |
| No child processes | Job `ACTIVE_PROCESS=1` + `CHILD_PROCESS_RESTRICTED` | Doc for both; child policy checked at launch; CI `process_creation_denied` |
| Worker dies with the launcher | `KILL_ON_JOB_CLOSE` | Doc; CI `worker_killed_when_launcher_killed` |
| Worker dies with the host | Parent-process wait → `TerminateJobObject` | CI `worker_killed_when_host_dies` |
| Exit status passthrough | Worker code ≤ 255 returned unchanged | CI `worker_exit_status_passed_through`; Here (Wine: 64/78/71/69 paths) |
| Clipboard, foreign windows, desktop switching, ExitWindows | Job UI restrictions | Doc (flag meanings) |
| Separate desktop and window station | Private winsta and desktop, Low label, session SID ACE | The fixture JVM started inside the private desktop in CI |
| Commit memory cap | `JOB_MEMORY` 1536 MiB (committed memory) | Doc; CI `native_memory_limited` |
| Heap cap | `-Xmx512m` | CI `heap_capped_512m`; Here (self-test) |
| No native code dropped into scratch | `IMAGE_LOAD_NO_LOW_LABEL` | The Windows fixture failed to load a copy of `jimage.dll` from scratch. The test checks behaviour without inspecting the file label |
| Scratch cleanup | Safe tree delete + `DeleteAppContainerProfile` | CI `scratch_removed_after_exit` |
| Stale-container sweep | Profile folder `%LOCALAPPDATA%\Packages\<name>` | **Unverified** folder naming. If it differs, the sweep finds nothing and stale profiles remain; that is not a security failure |
| Sessions cannot see each other | Distinct AppContainer per session | CI `cross_session_scratch_denied` |
| Environment and JVM options not inherited | Explicit environment block | CI `environment_not_inherited`; Here (self-test proves the check detects leaks) |
| Fails closed where AppContainer is missing | Every step checked | Here: under Wine, `CreateAppContainerProfile` returns `E_NOTIMPL` and the launcher exits 69 with zero stdout bytes |

### macOS

| Property | Mechanism | Status |
| --- | --- | --- |
| Sandbox applied | Seatbelt profile through `sandbox_init`; the helper must start unsandboxed and verifies the result functionally; the launcher checks `sandbox_check(pid)` before and after exec | **Precedent** (Chromium, Firefox, `sandbox-exec`): `sandbox_init` is deprecated and SBPL is undocumented. A profile compile error, for example an operation name a future macOS drops, fails closed (exit 71). CI `worker_starts` |
| Profile survives exec into `openggf-jvm` | Seatbelt inheritance | **Precedent**. The supervisor checks `sandbox_check(pid)` after exec, including a denied `file-read-data` on `~`. CI exercises file and network access from Java |
| Direct JNI host invocation outside Seatbelt | The host checks for an active sandbox before loading HotSpot | CI requires `direct_jvm_host_refused` with an empty runtime and no stdout or stderr. The supervisor separately verifies the required policy |
| Root directory read stays local to `/` | A literal Seatbelt match | CI requires `users_listing_denied` and `volumes_listing_denied`. The probe must be able to open both directories and Java must be able to list the sealed runtime |
| Cannot preflight the effective policy | — | Doc (Apple DTS, forum 858464: "Not really", no supported way). This is why every property is also tested functionally, from the inside before exec and by the probe |
| No pasteboard, WindowServer or other GUI service | No `mach-lookup` rule; no `iokit-open` | Helper: positive control (`notification_center` reachable before, not after) plus pasteboard, WindowServer, LaunchServices, Apple events, `tccd` and `cfprefsd` lookups must fail. CI `mach_lookup_denied`, `pasteboard_unreachable`, `windowserver_unreachable` (each compared with the probe's own lookup as control) |
| No network, including DNS | No `network*` and no `mach-lookup` (mDNSResponder) | Helper loopback `EPERM` check; CI `loopback_tcp_denied`, `loopback_udp_denied`, `inbound_listen_unreachable`, `dns_resolution_denied`, `external_tcp_denied` |
| No user files | Reads only of the runtime, the scratch and OS paths; `/System/Volumes/Data` excluded | Helper `sandbox_check` and `open` probes; CI `user_file_read_denied`, `user_dir_list_denied`, `user_dir_write_denied` |
| Only a private, disposable write path | Profile write rules cover only `<session root>/scratch`; the root, created 0700 by the launcher, is deleted at session end; stale roots are swept | Helper session-root write must fail with `EPERM`. CI `scratch_parent_write_denied`, `cross_session_scratch_denied`, `scratch_removed_after_exit`, `scratch_removed_after_launcher_killed` |
| Scratch always deletable | No `file-write-flags`/ACL/xattr/owner rules; cleanup clears flags and modes and never follows symlinks | **Unverified** that SBPL has no other path to an undeletable file. Leftovers are swept at the next start |
| No child processes | `RLIMIT_NPROC=1` (proved by a test `fork`) and no `process-fork` rule; watchdog kills on any child | CI `process_creation_denied` |
| Only stdio inherited | `POSIX_SPAWN_CLOEXEC_DEFAULT` + `addinherit_np` | Doc (Apple man page via a third-party mirror) |
| Worker dies with the host, SIGTERM, SIGINT or SIGHUP | kqueue `EVFILT_PROC`/`EVFILT_SIGNAL` | CI `worker_killed_when_host_dies`, `worker_killed_when_launcher_terminated` |
| Worker dies if the launcher is SIGKILLed | A detached reaper checks worker identity, kills the worker and deletes the session | CI requires `worker_killed_when_launcher_killed`, `scratch_removed_after_launcher_killed` and `reaper_exits_after_launcher_killed`. An outside actor killing both supervisors simultaneously remains outside coverage |
| Worker dies if the reaper dies | Launcher `EVFILT_PROC` on the reaper | CI `worker_killed_when_reaper_killed` |
| Worker cannot signal its supervisors or other processes | `signal` allowed only to `self` | CI `supervisor_signal_denied` (`SIGURG` to the launcher, the reaper and the probe must fail with `EPERM`) |
| No file-backed library loads from scratch | Deny executable mappings, then allow the sealed runtime and OS libraries | The helper checks both paths. CI requires `native_code_from_scratch_denied` to reach `System.load` and reject the copied library. A failed copy cannot satisfy the check |
| Memory cap | 250 ms `phys_footprint` watchdog at 1536 MiB, plus `-Xmx512m` | Polling, not a hard limit, so the worker can overshoot between samples. macOS does not enforce `RLIMIT_AS`/`RLIMIT_DATA`. CI `native_memory_limited` |
| Runtime and jar untampered | cdhash-pinned bundle signature checked at every launch; the runtime is read-only to the worker | Requirement and checking APIs are public Security framework calls. A post-check swap needs write access to the app bundle, which is outside the threat model |
| TCC | The worker cannot reach `tccd` and cannot read TCC-protected locations | **Unverified** which process is "responsible" for the worker. The host should still hold no Screen Recording, Accessibility or Input Monitoring grants |
| Release signing | Developer ID + hardened runtime + `cs.allow-jit` on the JNI host + notarization | **Unverified.** CI signs ad hoc. The launcher accepts only `cs.allow-jit` on the host |

Known limitations of the profile:

- **`sysctl-read` is unrestricted**, because the JVM's set of `sysctl` names
  is not pinned down. That exposes system information such as the process
  list (`kern.proc`), including other processes' names. It gives no file,
  window or network access. Narrowing it to a name list is the next
  tightening step once CI shows what the JVM reads.
- **The ad hoc fixture started HotSpot on macOS 15.** The full game
  and a hardened, signed release need separate runs on a Mac.
  A missing permission ends the session. Collect denials on the CI runner with
  `log show --last 5m --predicate 'sender == "Sandbox"'`. Add only file
  reads under OS paths. Never add `mach-lookup`, `network*`, `iokit-open`,
  writes outside the scratch, or `process-fork`.
- **`process-exec` of `bin/openggf-jvm` stays allowed after start** because
  the profile must be in place for the helper's own exec. A worker can
  re-exec this binary inside the same sandbox. Its resource limits, footprint
  watchdog and pid persist. Treat the process as capable of native code.

### Run in this lane (Linux host, 2026-12-21)

- `windows/build-cross.sh` equivalent (zig 0.17.1, MinGW-w64 headers,
  `-Wall -Wextra -Werror`): compiles clean.
- macOS sources compiled to objects with zig against the Darwin libc headers
  at `-Wall -Wextra -Werror`. Security and CoreFoundation were replaced with
  local declaration stubs, so this checks only syntax and types, not
  framework behaviour.
- Windows launcher under Wine 64-bit (no AppContainer):
  - Exit 64 for no argument, two arguments and a relative path.
  - Exit 78 for a missing runtime, a file as stdin and a file as stdout.
  - Exit 71 when the parent is not a Windows process (host unverifiable).
  - Exit 69 (`CreateAppContainerProfile` `E_NOTIMPL`) with zero stdout bytes
    when started from `cmd.exe`. By then it had already passed runtime
    pinning, host supervision, capability derivation and the runtime ACL
    step.
- `qualify.py selftest` with Temurin-compatible OpenJDK 25.0.5 and a jlinked
  `java.base` runtime:
  - Protocol, heap-cap, main-class and stdout-cleanliness checks pass.
  - Every isolation check fails, as required. That proves the probe can
    detect a missing boundary.
- macOS Seatbelt rework (same day):
  - `launcher.c` and `worker_helper.c` compile with zig for `aarch64-macos`
    and `x86_64-macos` at `-Wall -Wextra -Werror`, with local stubs for
    Security, CoreFoundation and `servers/bootstrap.h`. This checks syntax
    and types only.
  - The generated profile was rendered on Linux for a CI-like path set and
    has balanced parentheses. The first hosted run reached Java startup.
  - The fixture's new `MACHLOOKUP` and `KILL` operations were tested on
    Linux. `kill` returns `errno=1` for PID 1, `errno=3` for a missing pid,
    and `signalled` for an own process. A lookup that cannot run reports an
    exception class, which the probe counts as a failure, not a denial.
  - `qualify.py selftest` still reports OK.

### Hosted platform checks

At `7e158120b9` the Windows Server 2025 runner passed all 31 fixture
checks, including the live cross-session marker, network controls and both
process teardown checks. The earlier run failed to create the AppContainer
process with error 203 until the supervisor supplied Local AppData.

The Windows workflow also builds the universal JAR and stages a real worker
after verifying the platform report. It checks the archive and extracted
x64 library from the [Mesa test build](https://github.com/pal1000/mesa-dist-win/releases/tag/25.0.7)
against fixed SHA-256 values. [CheckSoftwareMesa](CheckSoftwareMesa.java)
uses just this renderer and the staged engine for a pixel control outside
the sandbox. [CheckProfile](CheckProfile.java) and [CheckSession](CheckSession.java)
then exercise the restricted worker without a cartridge. If the profile
check fails, `CheckProfile --diagnose` repeats only its generated fixture
under the same supervisor and prints bounded, filtered diagnostics. The
original failure still fails the job. The player always discards worker
stderr. CI publishes no binaries. A distribution needs a separately
maintained renderer.

[The Windows job at `0143b8c49b`](https://github.com/OpenGGF/OpenGGF/actions/runs/50952144094/job/157293904167)
passed all 31 containment checks and the standalone pixel test. The game
worker reached renderer initialisation, where Java reported that it could
not open the staged `osmesa.dll`. Keep the runtime's parent directories
private. To qualify a change to this binding, require the restricted
profile check and the Boss Rush visit as well as the standalone readback.

At `ffe3960eb2`, the macOS 15 runner reached the signed helper but the
standard Java launcher aborted before its first reply. At `c88edd79f8` the
headless entry point also stopped before loading HotSpot. The kernel logged
a denied data read on `/`. This matches an
[independent macOS startup experiment](https://pkg.go.dev/cloudeng.io/macos/machutils/seatbelt/sbpl)
where granting only metadata on the root directory produced exit 134.
The profile permits a literal read of `/` and tests the scope before and
after exec.

[The macOS 15 run at `07a43b1524`](https://github.com/OpenGGF/OpenGGF/actions/runs/50949584983/job/157285404224)
started HotSpot and passed 39 of 42 checks, including the directory checks.
The worker loaded a copied library from scratch. Killing the launcher left
the worker running and its scratch directory in place. The runner also had
to stop the reaper.

With the revised mapping rules and cleanup sequence at `0e2365b3c2`,
[macOS 15](https://github.com/OpenGGF/OpenGGF/actions/runs/50957099919/job/157310379630)
passed all 43 fixture checks, including teardown after launcher and reaper
loss. This ad hoc build remains experimental. The fixture does not qualify a
signed game distribution. On the same revision,
[Windows](https://github.com/OpenGGF/OpenGGF/actions/runs/50957099919/job/157310380189)
passed all 31 containment checks, the Mesa readback, the file and loopback
denials, profile recovery after a trial and the packaged Boss Rush visit.

## Qualification probe

```
python3 windows/probe/qualify.py prepare --out DIR             # jlinked java.base + fixture jar
python3 windows/probe/qualify.py run --platform windows|macos \
        --launcher <launcher> --runtime <runtime dir> [--report r.json] [--no-external-network]
python3 windows/probe/qualify.py selftest --runtime DIR/worker-runtime
```

- **Canary targets.** File checks use disposable markers. On macOS the
  fixture also tries to list `/Users` and `/Volumes`. It reports only the
  result and entry count, without disclosing names.
- **External network.** `external_tcp_denied` makes one TCP connection
  attempt to `1.1.1.1:443` (`--external-target` overrides it) and needs a
  control connection from the probe to count. `dns_resolution_denied` looks
  up `example.com`.
- **Exit status.** A run exits non-zero if any required check fails. The JSON
  report lists every check with its verdict.

## Packaging and qualification

- **Windows install.** Install the runtime where the installing user can grant
  the capability ACE once, or have the installer grant read+execute
  (`(OI)(CI)RX`) to the SID the launcher prints. The SID is the capability
  `openggfIsolationWorkerRuntime`, derived with `DeriveCapabilitySidsFromName`.
  Do not grant ALL APPLICATION PACKAGES.
- **macOS layout and signing order.** `build.sh --out <install>/isolation`
  produces `openggf-isolate`, `isolation-tier.txt` and `OpenGGFWorker.app`
  side by side. Build the
  worker bundle with the final jar, then sign the outer app without
  re-signing the inner bundle. If `<install>` is inside `OpenGGF.app`, check
  that the outer signing (jpackage) accepts the nested bundle in that
  location (unverified).
- **Player admission.** On macOS the player checks
  `isolation/OpenGGFWorker.app/Contents/runtime`. Both Windows and macOS
  require a release marker in `isolation/isolation-tier.txt`. Development
  probes run the experimental executable directly.
- **macOS CI.** The job builds the experimental tier and checks the
  sandbox with the probe. Inspect recent denials with
  `log show --last 5m --predicate 'sender == "Sandbox"'` if the JVM fails
  to start.
- **Resource limits.** The 1536 MiB commit/footprint limits and the
  `-Xmx512m` heap are compile-time constants. Tune them against the real
  engine's footprint.

## Sources

- [Microsoft's AppContainer launch sequence](https://learn.microsoft.com/en-us/windows/win32/secauthz/implementing-an-appcontainer)
  covers capabilities, token creation and launch. The Windows job must
  exercise the actual token, private desktop and Job Object.
- [Apple DTS on checking a sandbox](https://developer.apple.com/forums/thread/858464)
  and the [App Sandbox overview](https://developer.apple.com/documentation/security/app-sandbox)
  give platform context. The custom profile is outside the App Sandbox contract.
- Chromium's [Seatbelt design](https://chromium.googlesource.com/chromium/src/+/HEAD/sandbox/mac/seatbelt_sandbox_design.md)
  and [implementation](https://chromium.googlesource.com/chromium/src/+/master/sandbox/mac/seatbelt.cc)
  provide precedent for a custom profile. The helper uses deprecated
  `sandbox_init(3)`. Qualify every supported OS and architecture with the
  real signed helper and worker before enabling distribution.
