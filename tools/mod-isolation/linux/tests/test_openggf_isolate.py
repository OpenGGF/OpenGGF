#!/usr/bin/python3 -I
"""Bounded defence smoke tests for the Linux mod-isolation launcher.

Purpose: prove that tools/mod-isolation/linux/openggf-isolate starts a worker with the promised
isolation, limits and stdio, and refuses to start one when it cannot.
Inputs: synthetic only. A disposable jlink runtime is built from OPENGGF_ISOLATE_TEST_JDK (default:
the `java` on PATH) with the probe worker in tests/probe as lib/openggf-worker.jar, under
OPENGGF_ISOLATE_TEST_TMPDIR (default: Python's temporary directory), and removed afterwards.
Run: python3 -I tools/mod-isolation/linux/tests/test_openggf_isolate.py -v (through agent-run).
"""

import importlib.machinery
import importlib.util
import json
import os
import platform
import pty
import random
import select
import shutil
import signal
import struct
import subprocess
import sys
import tempfile
import time
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
LAUNCHER = os.path.join(os.path.dirname(HERE), "openggf-isolate")
PROBE_SOURCE = os.path.join(HERE, "probe", "com", "openggf", "isolation", "IsolatedGameMain.java")
MAGIC = 0x4F474746
TIMEOUT = 60
WORK = None
RUNTIME = None


def tool_env():
    env = {k: v for k, v in os.environ.items()
           if k not in ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "CLASSPATH")}
    return env


def jdk_home():
    explicit = os.environ.get("OPENGGF_ISOLATE_TEST_JDK")
    if explicit:
        return explicit
    java = shutil.which("java")
    if not java:
        raise unittest.SkipTest("no JDK: set OPENGGF_ISOLATE_TEST_JDK")
    return os.path.dirname(os.path.dirname(os.path.realpath(java)))


def setUpModule():
    global WORK, RUNTIME
    base = os.environ.get("OPENGGF_ISOLATE_TEST_TMPDIR") or None
    WORK = tempfile.mkdtemp(prefix="openggf-isolate-test-", dir=base)
    os.chmod(WORK, 0o755)
    jdk = jdk_home()
    classes = os.path.join(WORK, "classes")
    RUNTIME = os.path.join(WORK, "runtime")
    old_umask = os.umask(0o022)
    try:
        run = lambda *cmd: subprocess.run(cmd, check=True, env=tool_env(), timeout=300,
                                          stdin=subprocess.DEVNULL, capture_output=True)
        run(os.path.join(jdk, "bin", "javac"), "--release", "25", "-d", classes, PROBE_SOURCE)
        run(os.path.join(jdk, "bin", "jlink"), "--add-modules", "java.base", "--strip-debug",
            "--no-header-files", "--no-man-pages", "--output", RUNTIME)
        run(os.path.join(jdk, "bin", "jar"), "--create", "--file",
            os.path.join(RUNTIME, "lib", "openggf-worker.jar"), "-C", classes, ".")
    finally:
        os.umask(old_umask)


def tearDownModule():
    if WORK and os.path.isdir(WORK):
        shutil.rmtree(WORK)


def utf(text):
    data = text.encode("utf-8")
    return struct.pack(">H", len(data)) + data


def request(mode, args=()):
    return utf(mode) + struct.pack(">i", len(args)) + b"".join(utf(a) for a in args)


def frames(data):
    out = []
    while data:
        magic, length = struct.unpack(">ii", data[:8])
        assert magic == MAGIC, "stdout is not a probe frame: %r" % data[:64]
        out.append(data[8:8 + length])
        data = data[8 + length:]
    return out


def launch(mode, args=(), extra=b"", root=None, env=None, timeout=TIMEOUT):
    proc = subprocess.run([LAUNCHER, root or RUNTIME], input=request(mode, args) + extra,
                          capture_output=True, timeout=timeout, env=env)
    return proc.returncode, proc.stdout, proc.stderr.decode("utf-8", "replace")


def unit_from(stderr_text):
    for line in stderr_text.splitlines():
        if "started openggf-isolate-" in line:
            return line.rsplit(" ", 1)[1]
    return None


def unit_active(unit):
    out = subprocess.run(["systemctl", "--user", "is-active", unit], capture_output=True, timeout=10)
    return out.stdout.decode().strip() in ("active", "activating", "deactivating")


def wait_until(predicate, seconds=10.0):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if predicate():
            return True
        time.sleep(0.05)
    return predicate()


class StartedLauncher:
    """A launcher started in the background, waiting in the probe's sleep mode."""

    def __init__(self, test, argv_prefix=()):
        self.proc = subprocess.Popen(list(argv_prefix) + [LAUNCHER, RUNTIME], stdin=subprocess.PIPE,
                                     stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        self.proc.stdin.write(request("sleep"))
        self.proc.stdin.flush()
        self.stderr = b""
        header = self.read_exact(self.proc.stdout, 8, test)
        magic, length = struct.unpack(">ii", header)
        test.assertEqual(MAGIC, magic)
        test.assertEqual({"ready": True}, json.loads(self.read_exact(self.proc.stdout, length, test)))
        deadline = time.monotonic() + 10
        while b"started openggf-isolate-" not in self.stderr and time.monotonic() < deadline:
            if select.select([self.proc.stderr], [], [], 0.5)[0]:
                self.stderr += os.read(self.proc.stderr.fileno(), 4096)
        self.unit = unit_from(self.stderr.decode())
        test.assertIsNotNone(self.unit, self.stderr)

    @staticmethod
    def read_exact(stream, n, test):
        data = b""
        deadline = time.monotonic() + TIMEOUT
        while len(data) < n:
            test.assertLess(time.monotonic(), deadline, "timed out waiting for the probe")
            if select.select([stream], [], [], 1)[0]:
                chunk = os.read(stream.fileno(), n - len(data))
                test.assertTrue(chunk, "probe stdout closed early")
                data += chunk
        return data

    def close(self):
        for stream in (self.proc.stdin, self.proc.stdout, self.proc.stderr):
            try:
                stream.close()
            except OSError:
                pass

    def stdout_closed(self):
        if select.select([self.proc.stdout], [], [], 0)[0]:
            return os.read(self.proc.stdout.fileno(), 4096) == b""
        return False


def load_launcher_module():
    sys.dont_write_bytecode = True  # importing the launcher must not leave __pycache__ in the tree
    loader = importlib.machinery.SourceFileLoader("openggf_isolate", LAUNCHER)
    spec = importlib.util.spec_from_loader("openggf_isolate", loader)
    module = importlib.util.module_from_spec(spec)
    loader.exec_module(module)
    return module


class RejectionTests(unittest.TestCase):
    def fake_root(self, name):
        root = os.path.join(WORK, name)
        os.makedirs(os.path.join(root, "bin"), mode=0o755)
        os.makedirs(os.path.join(root, "lib"), mode=0o755)
        for path, mode in (("bin/java", 0o755), ("lib/openggf-worker.jar", 0o644)):
            full = os.path.join(root, path)
            with open(full, "wb") as f:
                f.write(b"synthetic")
            os.chmod(full, mode)
        os.chmod(root, 0o755)
        return root

    def assert_refused(self, argv, code, needle):
        proc = subprocess.run([LAUNCHER] + argv, input=b"", capture_output=True, timeout=TIMEOUT)
        self.assertEqual(code, proc.returncode, proc.stderr)
        self.assertEqual(b"", proc.stdout)
        self.assertIn(needle, proc.stderr.decode())

    def test_usage(self):
        self.assert_refused([], 64, "usage")
        self.assert_refused([RUNTIME, RUNTIME], 64, "usage")
        self.assert_refused(["relative/root"], 64, "absolute")

    def test_root_validation(self):
        self.assert_refused([os.path.join(WORK, "missing")], 78, "rejected")
        self.assert_refused(["/usr"], 78, "system directory")
        self.assert_refused([os.path.dirname(os.path.realpath(os.path.expanduser("~")))], 78, "rejected")
        root = self.fake_root("writable")
        os.chmod(os.path.join(root, "lib", "openggf-worker.jar"), 0o664)
        self.assert_refused([root], 78, "group- or world-writable")
        root = self.fake_root("escaping")
        os.symlink("/etc/hostname", os.path.join(root, "lib", "escape"))
        self.assert_refused([root], 78, "leaves the root")
        root = self.fake_root("nojar")
        os.unlink(os.path.join(root, "lib", "openggf-worker.jar"))
        self.assert_refused([root], 78, "missing lib/openggf-worker.jar")
        root = self.fake_root("setuid")
        os.chmod(os.path.join(root, "bin", "java"), 0o4755)
        self.assert_refused([root], 78, "setuid")
        self.assert_refused([RUNTIME + "/../runtime"], 78, "'..'")

    def test_terminal_stdio_refused(self):
        controller, terminal = pty.openpty()
        try:
            proc = subprocess.run([LAUNCHER, RUNTIME], stdin=subprocess.PIPE, stdout=terminal,
                                  stderr=subprocess.PIPE, timeout=TIMEOUT)
        finally:
            os.close(terminal)
            os.close(controller)
        self.assertEqual(78, proc.returncode, proc.stderr)
        self.assertIn(b"terminal", proc.stderr)

    def test_limit_verification_fails_closed(self):
        self.refuse_scope("1G", "200%", b"memory.max is")
        # Outside any launcher scope the check refuses as well.
        module = load_launcher_module()
        with self.assertRaises(module.LaunchError) as raised:
            module.verify_limits("openggf-isolate-not-this-one.scope")
        self.assertEqual(71, raised.exception.code)

    def test_loose_cpu_quota_refused_before_start(self):
        self.refuse_scope("1536M", "300%", b"cpu.max is")

    def refuse_scope(self, memory, cpu, reason):
        unit = "openggf-isolate-test-%d-%s.scope" % (os.getpid(), memory)
        status_r, status_w = os.pipe()
        try:
            # The configured limit differs from the contract. Refuse it before starting bubblewrap.
            proc = subprocess.run(
                ["systemd-run", "--user", "--scope", "--quiet", "--collect", "--unit=" + unit,
                 "-p", "MemoryMax=" + memory, "-p", "MemorySwapMax=0", "-p", "TasksMax=512",
                 "-p", "CPUQuota=" + cpu, "--",
                 sys.executable, "-I", LAUNCHER, "--openggf-internal-stage2", RUNTIME, unit, str(status_w)],
                stdin=subprocess.DEVNULL, capture_output=True, timeout=TIMEOUT, pass_fds=(status_w,))
            os.close(status_w)
            status_w = None
            self.assertEqual(71, proc.returncode, proc.stderr)
            self.assertIn(reason, proc.stderr)
            self.assertEqual(b"", os.read(status_r, 100))
        finally:
            os.close(status_r)
            if status_w is not None:
                os.close(status_w)


class SandboxTests(unittest.TestCase):
    def test_binary_stdio_is_byte_exact(self):
        payload = bytes(range(256)) * 512 + bytes(random.Random(7).randbytes(65536))
        rc, out, err = launch("echo", extra=struct.pack(">i", len(payload)) + payload)
        self.assertEqual(0, rc, err)
        self.assertEqual([payload], frames(out))

    def test_isolation(self):
        secret = "openggf-test-secret-%d" % random.Random().randrange(1 << 30)
        env = dict(os.environ, OPENGGF_TEST_SECRET=secret, SSH_AUTH_SOCK="/run/user/0/fake-agent",
                   JAVA_TOOL_OPTIONS="-Dleak=" + secret, LD_PRELOAD="/nonexistent/" + secret + ".so")
        sentinel = os.path.join(WORK, "host-sentinel")
        with open(sentinel, "w") as f:
            f.write(secret)
        hidden = [os.path.realpath(os.path.expanduser("~")), "/run/user/%d" % os.getuid(), "/run/dbus",
                  "/tmp/.X11-unix", "/tmp/.ICE-unix", sentinel, WORK, "/root", "/var", "/srv", "/mnt",
                  "/media", "/sys/fs/cgroup", "/dev/dri", "/dev/input", "/dev/snd", "/bin/sh", "/usr/bin",
                  "/usr/share", "/etc/shadow", "/etc/ssh", "/etc/hostname", "/etc/resolv.conf",
                  os.path.realpath(LAUNCHER)]
        envs = ["OPENGGF_TEST_SECRET", "DISPLAY", "WAYLAND_DISPLAY", "DBUS_SESSION_BUS_ADDRESS",
                "XDG_RUNTIME_DIR", "SSH_AUTH_SOCK", "JAVA_TOOL_OPTIONS", "LD_PRELOAD", "LD_LIBRARY_PATH"]
        args = ["hide:" + p for p in hidden] + ["secret:" + secret] + ["env:" + e for e in envs]
        rc, out, err = launch("checks", args, env=env)
        self.assertEqual(0, rc, err)
        r = json.loads(frames(out)[0])

        self.assertEqual("/sandbox/work", r["cwd"])
        self.assertTrue(r["cwd_empty"])
        self.assertEqual(("/sandbox/tmp", "/sandbox/home", "openggf"),
                         (r["tmpdir"], r["user_home"], r["user_name"]))
        for key in ("cwd_writable", "tmpdir_writable", "home_writable", "slash_tmp_writable"):
            self.assertTrue(r[key], key)
        self.assertEqual({}, {p: v for p, v in r["write_refused"].items() if not v})
        self.assertEqual({}, {p: v for p, v in r["hidden_paths_absent"].items() if not v})
        self.assertEqual([], r["env_leaks"])
        self.assertNotIn(secret, json.dumps(r))
        self.assertTrue(r["passwd"].startswith("openggf:") and r["passwd"].count("\n") == 1, r["passwd"])

        self.assertLessEqual(r["max_heap"], 512 * 1024 * 1024)
        self.assertEqual(2, r["processors"])
        self.assertLess(r["pid"], 10)
        self.assertLessEqual(r["visible_processes"], 3)
        self.assertEqual("openggf-sandbox", r["hostname"])
        self.assertEqual(["lo"], r["net_interfaces"])
        self.assertEqual("1", r["status"]["NoNewPrivs"])
        self.assertEqual("2", r["status"]["Seccomp"])
        for cap in ("CapEff", "CapPrm", "CapBnd"):
            self.assertEqual(0, int(r["status"][cap], 16), cap)
        self.assertIn("0::/", r["cgroup"].splitlines())

        s = r["syscalls"]
        for name in ("socket_inet", "socket_inet6", "socket_unix", "socket_netlink"):
            self.assertEqual("errno 13", s[name], name)
        self.assertEqual("ok", s["socketpair_unix"])
        self.assertEqual("errno 97", s["socketpair_inet"])
        for name in ("unshare_user", "unshare_mount", "unshare_net", "mount", "ptrace_traceme",
                     "personality_no_aslr", "ioctl_tiocsti", "bpf", "keyctl", "perf_event_open", "setns",
                     "userfaultfd"):
            self.assertEqual("errno 1", s[name], name)
        self.assertEqual("errno 38", s["io_uring_setup"])
        self.assertEqual("errno 38", s["clone3"])

        j = r["jdk"]
        self.assertTrue(j["tcp_connect"].startswith("failed"), j["tcp_connect"])
        self.assertTrue(j["socket_channel"].startswith("failed"), j["socket_channel"])
        self.assertTrue(j["spawn_sh"].startswith("failed"), j["spawn_sh"])
        for name in ("selector", "nio_pipe", "dlopen_from_tmp", "dlopen_libEGL.so.1", "dlopen_libGL.so.1",
                     "dlopen_libOpenGL.so.0", "dlopen_libGLESv2.so.2"):
            self.assertEqual("ok", j[name], name)

    def test_surfaceless_egl_uses_llvmpipe(self):
        rc, out, err = launch("egl")
        self.assertEqual(0, rc, err)
        r = json.loads(frames(out)[0])
        self.assertIn("llvmpipe", r["gl_renderer"])
        self.assertEqual("Mesa Project", r["egl_vendor"])
        for actual, expected in zip(r["pixel"], (64, 128, 191, 255)):
            self.assertLessEqual(abs(actual - expected), 1, r["pixel"])

    @unittest.skipUnless(platform.machine() == "x86_64", "x32 ABI exists only on x86_64")
    def test_foreign_abi_is_killed(self):
        rc, out, err = launch("x32")
        self.assertEqual(128 + signal.SIGSYS, rc, err)
        self.assertEqual([b'{"ready":true}'], frames(out))

    def test_task_limit(self):
        rc, out, err = launch("threads")
        self.assertEqual(0, rc, err)
        r = json.loads(frames(out)[0])
        self.assertLess(r["started"], 512)
        self.assertIn("unable to create native thread", r["failure"])
        self.assertNotIn(b"[warning]", out)

    def test_memory_limit(self):
        rc, out, err = launch("alloc")
        self.assertIn(rc, (137, 143), err)  # 137 with OOMPolicy=kill (systemd 253+), else 143
        mib = max([int(line.split()[2]) for line in err.splitlines() if line.startswith("probe: allocated")]
                  or [0])
        self.assertLess(mib, 1536)

    def test_limits_seen_from_the_host(self):
        started = StartedLauncher(self)
        try:
            cgroup = subprocess.run(["systemctl", "--user", "show", "-P", "ControlGroup", started.unit],
                                    capture_output=True, timeout=10).stdout.decode().strip()
            base = "/sys/fs/cgroup" + cgroup
            def read(name):
                with open(os.path.join(base, name)) as f:
                    return f.read().strip()
            self.assertEqual(str(1536 * 1024 * 1024), read("memory.max"))
            self.assertEqual("0", read("memory.swap.max"))
            self.assertEqual("512", read("pids.max"))
            self.assertEqual("200000 100000", read("cpu.max"))
            procs = read("cgroup.procs").split()
            self.assertGreaterEqual(len(procs), 2)
            self.assertNotIn(str(started.proc.pid), procs)  # the supervisor stays outside the scope
        finally:
            started.proc.send_signal(signal.SIGTERM)
            started.proc.wait(timeout=TIMEOUT)
            started.close()

    def test_signals_kill_the_sandbox(self):
        for sig in (signal.SIGTERM, signal.SIGHUP, signal.SIGINT):
            started = StartedLauncher(self)
            started.proc.send_signal(sig)
            self.assertEqual(137, started.proc.wait(timeout=TIMEOUT))
            self.assertTrue(wait_until(started.stdout_closed), "worker stdout still open")
            self.assertTrue(wait_until(lambda: not unit_active(started.unit)), started.unit)
            started.close()

    def test_supervisor_kill_kills_the_sandbox(self):
        started = StartedLauncher(self)
        started.proc.kill()
        self.assertEqual(-signal.SIGKILL, started.proc.wait(timeout=TIMEOUT))
        self.assertTrue(wait_until(started.stdout_closed), "worker stdout still open")
        self.assertTrue(wait_until(lambda: not unit_active(started.unit)), started.unit)
        started.close()

    def test_parent_death_kills_the_sandbox(self):
        # The parent is an intermediate process that starts the launcher and is then SIGKILLed.
        parent = ("import os, sys\n"
                  "pid = os.fork()\n"
                  "if pid == 0:\n"
                  "    os.execv(sys.argv[1], sys.argv[1:])\n"
                  "os.write(2, b'launcher %d\\n' % pid)\n"
                  "os.waitpid(pid, 0)\n")
        started = StartedLauncher(self, argv_prefix=(sys.executable, "-I", "-c", parent))
        launcher_pid = int(started.stderr.decode().split("launcher ", 1)[1].split()[0])
        launcher_fd = os.pidfd_open(launcher_pid)
        try:
            started.proc.kill()
            started.proc.wait(timeout=TIMEOUT)
            self.assertTrue(select.select([launcher_fd], [], [], 10)[0], "launcher did not exit")
            self.assertTrue(wait_until(started.stdout_closed), "worker stdout still open")
            self.assertTrue(wait_until(lambda: not unit_active(started.unit)), started.unit)
        finally:
            os.close(launcher_fd)
            started.close()


if __name__ == "__main__":
    unittest.main()
