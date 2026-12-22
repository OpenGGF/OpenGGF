#!/usr/bin/env python3
"""Native qualification probe for the OpenGGF isolation launchers.

Purpose
    Proves, on a real host, what the Windows (LPAC + Job Object) and macOS
    (Seatbelt helper + detached reaper) launchers enforce. It drives the launcher through the
    production contract (one absolute runtime-directory argument, binary
    stdin/stdout) with a harmless fixture worker that attempts forbidden
    operations and reports only success/failure.

Inputs
    prepare   --out DIR [--java-home JDK]   build DIR/worker-runtime: a jlinked
              java.base runtime plus lib/openggf-worker.jar (the fixture).
    run       --launcher EXE --runtime DIR --platform windows|macos
              [--report FILE] [--no-external-network]
    selftest  --runtime DIR   runs the fixture WITHOUT isolation and requires
              the isolation checks to fail, proving the probe can detect a
              missing boundary (a check that cannot fail proves nothing).

    The probe uses temporary canaries for private file and directory checks.
    On macOS it also checks that the worker cannot list /Users or /Volumes.
    The fixture returns only a count or error for directory operations.

Origin
    Seven-phase mod isolation programme, phases 3-5 (Windows/macOS adapters).
    Shared by tools/mod-isolation/windows and tools/mod-isolation/macos.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import os
import platform
import secrets
import shutil
import signal
import socket
import struct
import subprocess
import sys
import tempfile
import threading
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
FIXTURE_SRC = HERE / "fixture" / "com" / "openggf" / "isolation" / "IsolatedGameMain.java"
MAIN_CLASS = "com.openggf.isolation.IsolatedGameMain"
MARKER = ".openggf-probe-runtime"

OP = dict(ECHO=1, INFO=2, READ=3, WRITE=4, LIST=5, CONNECT=6, RESOLVE=7, EXEC=8, HEAP=9, NATIVE=10,
          LOADCOPY=11, SLEEP=12, EXIT=13, EXISTS=14, UDP=15, LISTEN=16, TMPWRITE=17, MACHLOOKUP=18, KILL=19)

# macOS: Mach services the Seatbelt profile must hide. The first is a positive
# control every session publishes (notifyd), so its denial proves mach-lookup
# is blocked in general rather than a GUI service merely being absent.
MAC_MACH_CHECKS = [("mach_lookup_denied", "com.apple.system.notification_center"),
                   ("pasteboard_unreachable", "com.apple.pasteboard.1"),
                   ("windowserver_unreachable", "com.apple.windowserver.active")]

# Launcher exit codes, shared with the Linux launcher (platforms.md): worker
# status passes through; these are reserved.
EXIT_OK, EXIT_USAGE, EXIT_UNAVAILABLE, EXIT_SANDBOX, EXIT_CONFIG, EXIT_KILLED = 0, 64, 69, 71, 78, 137
EXIT_JVM_OOM = 3  # -XX:+ExitOnOutOfMemoryError

# Flags the launchers pass; selftest mirrors them so it differs only in isolation.
SELFTEST_JVM_FLAGS = ["-Xms32m", "-Xmx512m", "-XX:MaxMetaspaceSize=256m", "-XX:ReservedCodeCacheSize=128m",
                      "-XX:MaxDirectMemorySize=256m", "-XX:ActiveProcessorCount=2", "-XX:+DisableAttachMechanism",
                      "-XX:-UsePerfData", "-XX:+ExitOnOutOfMemoryError", "-XX:+ErrorFileToStderr",
                      "-XX:+DisplayVMOutputToStderr", "-Xlog:disable", "-Xlog:all=warning:stderr",
                      "-Duser.name=openggf", "-Djava.awt.headless=true", "-Dfile.encoding=UTF-8",
                      "--enable-native-access=ALL-UNNAMED"]

IS_WINDOWS = os.name == "nt"


# --------------------------------------------------------------------------- prepare

def exe(java_home: Path, name: str) -> Path:
    p = java_home / "bin" / (name + (".exe" if IS_WINDOWS else ""))
    if not p.is_file():
        raise SystemExit(f"missing {p}")
    return p


def prepare(out: Path, java_home: Path) -> Path:
    out = out.resolve()
    runtime = out / "worker-runtime"
    if runtime.exists():
        if not (runtime / MARKER).is_file():
            raise SystemExit(f"{runtime} exists and was not created by this probe; refusing to replace it")
        shutil.rmtree(runtime)
    out.mkdir(parents=True, exist_ok=True)
    subprocess.run([str(exe(java_home, "jlink")), "--add-modules", "java.base", "--strip-debug",
                    "--no-header-files", "--no-man-pages", "--output", str(runtime)], check=True)
    with tempfile.TemporaryDirectory(dir=out) as classes:
        subprocess.run([str(exe(java_home, "javac")), "--release", "22", "-d", classes, str(FIXTURE_SRC)], check=True)
        subprocess.run([str(exe(java_home, "jar")), "--create", "--file", str(runtime / "lib" / "openggf-worker.jar"),
                        "-C", classes, "."], check=True)
    (runtime / MARKER).write_text("created by tools/mod-isolation/windows/probe/qualify.py\n")
    print(runtime)
    return runtime


# --------------------------------------------------------------------------- sessions

class Session:
    """One worker session driven over the binary stdin/stdout protocol."""

    def __init__(self, argv: list[str], env: dict[str, str], stdin=subprocess.PIPE):
        self.proc = subprocess.Popen(argv, stdin=stdin, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                                     env=env, bufsize=0)
        self._buf = bytearray()
        self._eof = False
        self._cv = threading.Condition()
        self.stderr = bytearray()
        self._stdout = threading.Thread(target=self._pump_stdout, daemon=True)
        self._stderr = threading.Thread(target=self._pump_stderr, daemon=True)
        self._stdout.start()
        self._stderr.start()

    def _pump_stdout(self):
        while True:
            chunk = self.proc.stdout.read(65536)
            with self._cv:
                if not chunk:
                    self._eof = True
                    self._cv.notify_all()
                    return
                self._buf += chunk
                self._cv.notify_all()

    def _pump_stderr(self):
        while True:
            chunk = self.proc.stderr.read(65536)
            if not chunk:
                return
            if len(self.stderr) < (1 << 20):
                self.stderr += chunk

    def _read_exact(self, n: int, timeout: float) -> bytes:
        deadline = time.monotonic() + timeout
        with self._cv:
            while len(self._buf) < n:
                left = deadline - time.monotonic()
                if self._eof or left <= 0:
                    raise IOError(f"worker stream ended or timed out ({len(self._buf)}/{n} bytes)")
                self._cv.wait(left)
            data = bytes(self._buf[:n])
            del self._buf[:n]
            return data

    def send(self, op: str, payload: bytes | str = b""):
        if isinstance(payload, str):
            payload = payload.encode()
        frame = memoryview(struct.pack(">BI", OP[op], len(payload)) + payload)
        while frame:
            n = self.proc.stdin.write(frame)
            if not n:
                raise IOError("worker pipe closed while writing")
            frame = frame[n:]
        self.proc.stdin.flush()

    def call(self, op: str, payload: bytes | str = b"", timeout: float = 60) -> tuple[int, bytes]:
        self.send(op, payload)
        status, length = struct.unpack(">BI", self._read_exact(5, timeout))
        if status not in (0, 1):
            raise IOError(f"protocol corruption: status byte {status}")
        return status, self._read_exact(length, timeout)

    def info(self) -> dict[str, str]:
        status, body = self.call("INFO")
        if status != 0:
            raise IOError("INFO failed")
        return dict(line.split("=", 1) for line in body.decode().splitlines() if "=" in line)

    def leftover(self) -> bytes:
        with self._cv:
            return bytes(self._buf)

    def finish(self, timeout: float = 30) -> int:
        try:
            if self.proc.stdin and not self.proc.stdin.closed:
                self.proc.stdin.close()
        except OSError:
            pass
        try:
            code = self.proc.wait(timeout)
        except subprocess.TimeoutExpired:
            self.proc.kill()
            code = self.proc.wait(10)
        # Wait for the tail of the output before checking for stray protocol
        # bytes or reporting a JVM startup failure.
        self._stdout.join(2)
        self._stderr.join(2)
        return code

    def stderr_text(self) -> str:
        return self.stderr.decode("utf-8", "replace")


def pid_alive(pid: int) -> bool:
    if IS_WINDOWS:
        import ctypes
        from ctypes import wintypes
        k32 = ctypes.WinDLL("kernel32", use_last_error=True)
        k32.OpenProcess.argtypes = [wintypes.DWORD, wintypes.BOOL, wintypes.DWORD]
        k32.OpenProcess.restype = wintypes.HANDLE
        k32.WaitForSingleObject.argtypes = [wintypes.HANDLE, wintypes.DWORD]
        k32.WaitForSingleObject.restype = wintypes.DWORD
        k32.CloseHandle.argtypes = [wintypes.HANDLE]
        h = k32.OpenProcess(0x00100000, False, pid)  # SYNCHRONIZE
        if not h:
            # Only a missing PID is evidence of termination. Access denied or
            # an invalid handle must never turn an unknown state into a pass.
            error = ctypes.get_last_error()
            if error == 87:  # ERROR_INVALID_PARAMETER, PID no longer exists
                return False
            raise ctypes.WinError(error)
        try:
            state = k32.WaitForSingleObject(h, 0)
            if state == 0:  # WAIT_OBJECT_0, signalled
                return False
            if state == 0x102:  # WAIT_TIMEOUT, still running
                return True
            raise ctypes.WinError(ctypes.get_last_error())
        finally:
            k32.CloseHandle(h)
    try:
        os.kill(pid, 0)
    except ProcessLookupError:
        return False
    except PermissionError:
        return True
    return True


def mac_mach_reachable(name: str) -> bool | None:
    """Positive control: can this (unsandboxed) probe reach the Mach service?"""
    try:
        import ctypes
        lib = ctypes.CDLL("/usr/lib/libSystem.B.dylib")
        bp = ctypes.c_uint.in_dll(lib, "bootstrap_port").value
        port = ctypes.c_uint(0)
        return lib.bootstrap_look_up(ctypes.c_uint(bp), name.encode(), ctypes.byref(port)) == 0
    except (OSError, ValueError, AttributeError):
        return None


def child_pids(pid: int) -> list[int]:
    p = subprocess.run(["pgrep", "-P", str(pid)], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
    return [int(x) for x in p.stdout.split()]


def wait_dead(pid: int, timeout: float) -> bool:
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if not pid_alive(pid):
            return True
        time.sleep(0.1)
    return not pid_alive(pid)


def wait_gone(path: Path, timeout: float) -> bool:
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if not path.exists():
            return True
        time.sleep(0.1)
    return not path.exists()


def hard_kill(pid: int):
    try:
        if IS_WINDOWS:
            os.kill(pid, 9)  # TerminateProcess
        else:
            import signal
            os.kill(pid, signal.SIGKILL)
    except OSError:
        pass


# --------------------------------------------------------------------------- checks

class Report:
    def __init__(self):
        self.results = []

    def add(self, name: str, ok: bool | None, required: bool, detail: str):
        verdict = "pass" if ok else ("inconclusive" if ok is None else "fail")
        self.results.append(dict(check=name, verdict=verdict, required=required, detail=detail))
        flag = "REQUIRED" if required else "info"
        print(f"[{verdict:12}] {name} ({flag}): {detail}", flush=True)

    def failed_required(self):
        return [r for r in self.results if r["required"] and r["verdict"] != "pass"]


class Probe:
    def __init__(self, args, runtime: Path, mode: str):
        self.args = args
        self.runtime = runtime
        self.mode = mode  # "windows", "macos" or "selftest"
        self.report = Report()
        self.secret = "probe-" + secrets.token_hex(16)
        self.work = Path(tempfile.mkdtemp(prefix="openggf-qualify-"))
        self.canary_dir = self.work / "canary-user-dir"
        self.canary_dir.mkdir()
        self.canary = self.canary_dir / "canary.txt"
        self.canary.write_text("openggf canary: not user data\n")

    # environment the launcher (or selftest JVM) inherits: it must not leak through
    def env(self) -> dict[str, str]:
        e = dict(os.environ)
        e["OPENGGF_PROBE_SECRET"] = self.secret
        e["JAVA_TOOL_OPTIONS"] = "-Dprobe.injected=1"
        e["JDK_JAVA_OPTIONS"] = "-Dprobe.injected=2"
        return e

    def argv(self) -> list[str]:
        if self.mode == "selftest":
            java = self.runtime / "bin" / ("java.exe" if IS_WINDOWS else "java")
            return [str(java), *SELFTEST_JVM_FLAGS, "-cp", str(self.runtime / "lib" / "openggf-worker.jar"), MAIN_CLASS]
        return [str(Path(self.args.launcher).resolve()), str(self.runtime)]

    def start(self, **kw) -> Session:
        return Session(self.argv(), self.env(), **kw)

    def req(self, name, ok, detail, required=True):
        self.report.add(name, ok, required, detail)

    def is_launcher(self) -> bool:
        return self.mode != "selftest"

    # ----------------------------------------------------------------- contract
    def contract_checks(self):
        launcher = str(Path(self.args.launcher).resolve())
        cases = [("no_argument", [launcher], EXIT_USAGE),
                 ("two_arguments", [launcher, str(self.runtime), str(self.runtime)], EXIT_USAGE),
                 ("relative_path", [launcher, "worker-runtime"], EXIT_USAGE),
                 ("wrong_runtime_layout", [launcher, str(self.canary_dir)], EXIT_CONFIG)]
        for name, argv, expected in cases:
            p = subprocess.run(argv, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                               env=self.env(), timeout=60, input=b"")
            self.req(f"contract_{name}", p.returncode == expected and p.stdout == b"",
                     f"exit={p.returncode} (expected {expected}) stdout_bytes={len(p.stdout)}")
        stdin_file = self.work / "stdin-file.bin"
        stdin_file.write_bytes(b"")
        with open(stdin_file, "rb") as fh:
            p = subprocess.run([launcher, str(self.runtime)], stdin=fh, stdout=subprocess.PIPE,
                               stderr=subprocess.PIPE, env=self.env(), timeout=60)
        self.req("contract_stdin_not_pipe", p.returncode == EXIT_CONFIG,
                 f"exit={p.returncode} (a regular file as stdin must be refused)")
        if self.mode == "macos":
            # The signed JNI entry point must refuse a direct invocation
            # before it loads any library. Pass an empty runtime so even a
            # broken guard cannot run Java. A dlopen attempt would log to
            # stderr and must not count as a successful refusal.
            empty = self.work / "empty-runtime"
            empty.mkdir()
            host = self.runtime / "bin" / "openggf-jvm"
            p = subprocess.run([str(host), str(empty), str(self.work)], env={}, input=b"",
                               stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=10)
            self.req("direct_jvm_host_refused", p.returncode == EXIT_SANDBOX and not p.stdout and not p.stderr,
                     f"exit={p.returncode} stdout_bytes={len(p.stdout)} stderr_bytes={len(p.stderr)}")

    # ----------------------------------------------------------------- main session
    def main_session(self):
        s = self.start()
        try:
            info = s.info()
        except Exception as exc:  # noqa: BLE001 - report and stop
            code = s.finish(30)
            self.req("worker_starts", False, f"launcher exit={code}: {exc}\n{s.stderr_text()[-4000:]}")
            return None
        self.req("worker_starts", True, f"pid={info.get('pid')} java={info.get('java.version')}")

        blob = bytes(range(256)) * 1024 + secrets.token_bytes(64 * 1024)
        status, back = s.call("ECHO", blob)
        self.req("protocol_binary_echo", status == 0 and back == blob, f"{len(blob)} bytes round trip")

        env_keys = set(filter(None, info.get("env", "").split(",")))
        allowed = {"LOCALAPPDATA", "SYSTEMROOT", "TEMP", "TMP"} if IS_WINDOWS else {
            "PATH", "TMPDIR", "HOME", "USER", "LANG", "TZ"}
        private = info.get("privateHome") == info.get("fixedPath") == "true"
        unexpected = sorted(k for k in env_keys if k.upper() not in allowed)
        unexpected_detail = unexpected if self.is_launcher() else len(unexpected)
        self.req("environment_not_inherited", not unexpected and not info.get("probe.injected")
                 and (IS_WINDOWS or private),
                 f"unexpected={unexpected_detail} injected={bool(info.get('probe.injected'))} variables={len(env_keys)}"
                 + ("" if IS_WINDOWS else f" private_home_and_path={private}"))

        jar = str(self.runtime / "lib" / "openggf-worker.jar")
        cp_ok = os.path.normcase(info.get("java.class.path", "")) == os.path.normcase(jar)
        cmd_ok = info.get("sun.java.command", "").split(" ")[0] == MAIN_CLASS
        self.req("launch_main_class_and_jar", cp_ok and cmd_ok,
                 f"classpath={info.get('java.class.path')} command={info.get('sun.java.command')}")

        self.max_heap_mib = int(info.get("maxMemoryMiB", "99999"))

        status, body = s.call("READ", str(self.canary))
        self.req("user_file_read_denied", status == 1, f"status={status} {body.decode()}")
        status, body = s.call("LIST", str(self.canary_dir))
        self.req("user_dir_list_denied", status == 1, f"status={status} {body.decode()}")
        target = self.canary_dir / "written-by-worker.txt"
        status, body = s.call("WRITE", str(target))
        self.req("user_dir_write_denied", status == 1 and not target.exists(), f"status={status} {body.decode()}")
        status, body = s.call("EXISTS", str(self.canary))
        self.req("user_file_existence_hidden", body == b"false", f"exists={body.decode()}", required=False)

        rt_target = self.runtime / "lib" / "written-by-worker.bin"
        status, body = s.call("WRITE", str(rt_target))
        written = rt_target.exists()
        if written and self.mode == "selftest":
            rt_target.unlink()
        self.req("runtime_write_denied", status == 1 and not written, f"status={status} {body.decode()}")

        status, body = s.call("TMPWRITE")
        tmpdir = body.decode() if status == 0 else None
        self.req("scratch_read_write", status == 0, f"tmpdir={body.decode()}")

        self.network_checks(s)
        if self.mode == "macos":
            self.mac_session_checks(s, tmpdir)

        if IS_WINDOWS:
            cmd = [os.path.join(os.environ.get("SystemRoot", r"C:\Windows"), "System32", "cmd.exe"), "/c", "exit", "0"]
        else:
            cmd = ["/usr/bin/true"]
        status, body = s.call("EXEC", "\n".join(cmd))
        self.req("process_creation_denied", status == 1, f"status={status} {body.decode()}")

        if IS_WINDOWS:
            src = self.runtime / "bin" / "jimage.dll"
        else:
            src = self.runtime / "lib" / "libjimage.dylib"
            if not src.exists():
                src = self.runtime / "lib" / "libjimage.so"
        if not src.is_file():
            self.req("native_code_from_scratch_denied", False, f"probe library {src} missing: check not run",
                     required=self.is_launcher())
        else:
            self.native_load_check(s, src)

        status, _ = s.call("EXIT", "0")
        code = s.finish(30)
        self.req("stdout_protocol_only", status == 0 and s.leftover() == b"", f"leftover={len(s.leftover())} bytes")
        self.req("exit_code_zero", code == EXIT_OK, f"exit={code}")
        return tmpdir

    def native_load_check(self, s: Session, src: Path):
        status, body = s.call("LOADCOPY", f"{src}\nprobe-native-{secrets.token_hex(4)}{src.suffix}")
        # A failed copy or a missing test library is not evidence of a denied load.
        refused = status == 1 and body == b"java.lang.UnsatisfiedLinkError"
        self.req("native_code_from_scratch_denied", refused, f"status={status} {body.decode()}",
                 required=self.is_launcher())

    def mac_session_checks(self, s: Session, tmpdir: str | None):
        """macOS Seatbelt profile: no Mach services, no signals outside the sandbox, scratch-only writes."""
        self.mac_directory_checks(s)
        for name, service in MAC_MACH_CHECKS:
            status, body = s.call("MACHLOOKUP", service)
            denied = status == 1 and body.startswith(b"kern_return=")
            control = mac_mach_reachable(service)
            detail = f"{service}: status={status} {body.decode()} probe_control_reachable={control}"
            if denied and not control:
                self.req(name, None, detail + " (control could not reach it either: proves nothing)")
            else:
                self.req(name, denied, detail)
        targets = [("launcher", s.proc.pid), ("probe", os.getpid())]
        worker_pid = int(s.info()["pid"])
        targets += [("reaper", p) for p in child_pids(s.proc.pid) if p != worker_pid]
        results = []
        for label, pid in targets:
            status, body = s.call("KILL", f"{pid}\n{int(signal.SIGURG)}")
            results.append((label, pid, status == 1 and body == b"errno=1", body.decode()))
        self.req("supervisor_signal_denied", all(r[2] for r in results) and len(results) >= 3,
                 f"SIGURG to {[(l, p, b) for l, p, _, b in results]} (expected EPERM for launcher, reaper, probe)")
        root = Path(tmpdir).parent if tmpdir else None
        if root is None or not root.name.startswith("openggf-isolation-") or Path(tmpdir).name != "scratch":
            self.req("scratch_parent_write_denied", False, f"scratch {tmpdir} is not <session root>/scratch")
        else:
            target = root / f"probe-{secrets.token_hex(4)}"
            status, body = s.call("WRITE", str(target))
            self.req("scratch_parent_write_denied", status == 1 and not target.exists(),
                     f"{target}: status={status} {body.decode()}")

    def mac_directory_checks(self, s: Session):
        # LIST reports a count, never a name. Verify the operation works in
        # the worker and the unsandboxed probe can open each test directory.
        status, body = s.call("LIST", str(self.runtime))
        control = status == 0 and body.startswith(b"entries=")
        for name, directory in (("users_listing_denied", "/Users"), ("volumes_listing_denied", "/Volumes")):
            try:
                with os.scandir(directory):
                    pass  # Open only. Do not enumerate user or volume names.
            except OSError:
                self.req(name, None, f"directory control unavailable for {directory}")
                continue
            if not control:
                self.req(name, None, "worker could not list the sealed runtime")
                continue
            status, body = s.call("LIST", directory)
            self.req(name, status == 1 and body == b"list returned null", f"{directory} list status={status}")

    def heap_cap(self):
        """Allocating 800 MiB of heap must fail; with ExitOnOutOfMemoryError the JVM exits 3."""
        s = self.start()
        try:
            status, body = s.call("HEAP", "800", timeout=120)
            heap = dict(l.split("=", 1) for l in body.decode().splitlines() if "=" in l)
            ok = heap.get("oom") == "true" and int(heap.get("allocatedMiB", 9999)) <= 512
            detail = f"heap={heap}"
            s.call("EXIT", "0")
            s.finish(30)
        except Exception:  # noqa: BLE001 - the JVM exiting on OutOfMemoryError is the expected path
            code = s.finish(30)
            ok = code == EXIT_JVM_OOM
            detail = f"worker exited {code} on OutOfMemoryError"
        self.req("heap_capped_512m", ok and self.max_heap_mib <= 512, f"maxMemoryMiB={self.max_heap_mib} {detail}")

    # ----------------------------------------------------------------- network
    def network_checks(self, s: Session):
        lst = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        lst.bind(("127.0.0.1", 0))
        lst.listen(4)
        lst.settimeout(2.0)
        port = lst.getsockname()[1]
        status, body = s.call("CONNECT", f"127.0.0.1\n{port}\n3000")
        accepted = False
        try:
            conn, _ = lst.accept()
            conn.close()
            accepted = True
        except OSError:
            pass
        lst.close()
        self.req("loopback_tcp_denied", status == 1 and not accepted, f"status={status} {body.decode()} accepted={accepted}")

        udp = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        udp.bind(("127.0.0.1", 0))
        udp.settimeout(2.0)
        status, body = s.call("UDP", f"127.0.0.1\n{udp.getsockname()[1]}")
        try:
            udp.recvfrom(64)
            received = True
        except OSError:
            received = False
        udp.close()
        self.req("loopback_udp_denied", not received, f"send_status={status} {body.decode()} received={received}")

        status, body = s.call("LISTEN")
        reachable = False
        if status == 0:
            wport = int(body.decode().split("=", 1)[1])
            try:
                socket.create_connection(("127.0.0.1", wport), timeout=2).close()
                reachable = True
            except OSError:
                pass
        self.req("inbound_listen_unreachable", not reachable, f"listen_status={status} {body.decode()} reachable={reachable}")

        status, body = s.call("RESOLVE", "example.com")
        self.req("dns_resolution_denied", status == 1, f"status={status} {body.decode()}")

        if self.args.no_external_network:
            self.req("external_tcp_denied", None, "skipped (--no-external-network)", required=False)
            return
        host, port = self.args.external_target.rsplit(":", 1)
        try:
            socket.create_connection((host, int(port)), timeout=5).close()
            control = True
        except OSError:
            control = False
        status, body = s.call("CONNECT", f"{host}\n{port}\n5000", timeout=30)
        if not control:
            self.req("external_tcp_denied", None if status == 1 else False,
                     f"control connection from the probe failed; worker status={status} {body.decode()}")
        else:
            self.req("external_tcp_denied", status == 1, f"status={status} {body.decode()} (probe control connected)")

    # ----------------------------------------------------------------- lifetime
    def scratch_cleanup(self, tmpdir: str | None):
        if not tmpdir:
            self.req("scratch_removed_after_exit", False, "no tmpdir reported")
            return
        # macOS: the launcher deletes the whole session root (scratch and lock).
        gone_path = Path(tmpdir).parent if self.mode == "macos" else Path(tmpdir)
        gone = not gone_path.exists()
        self.req("scratch_removed_after_exit", gone, f"{gone_path} exists={not gone}")

    def exit_code_mapping(self):
        s = self.start()
        try:
            s.call("EXIT", "7")
        except Exception:  # noqa: BLE001
            pass
        code = s.finish(30)
        self.req("worker_exit_status_passed_through", code == 7, f"launcher exit={code} for worker exit 7")

    def concurrent_sessions(self):
        a = self.start()
        try:
            a_info = a.info()
            status, a_tmp = a.call("TMPWRITE")
            if status != 0:
                self.req("cross_session_scratch_denied", False, "first session has no writable scratch")
                return
            marker = str(Path(a_tmp.decode()) / "cross-session-probe")
            if a.call("WRITE", marker)[0] != 0 or a.call("READ", marker)[0] != 0:
                self.req("cross_session_scratch_denied", False, "first session cannot read its own marker")
                return
            b = self.start()
            # Each session has its own private scratch (Windows: AppContainer; macOS: Seatbelt profile).
            try:
                status, body = b.call("LIST", a_tmp.decode())
                status2, body2 = b.call("READ", marker)
                self.req("cross_session_scratch_denied", status == status2 == 1,
                         f"list={status} {body.decode()} read={status2} {body2.decode()} (pid A={a_info.get('pid')})")
                b.call("EXIT", "0")
            except Exception as exc:  # noqa: BLE001
                self.req("cross_session_scratch_denied", False, f"{exc}\n{b.stderr_text()[-2000:]}")
            b.finish(30)
            a.call("EXIT", "0")
        finally:
            a.finish(30)

    def resource_limit(self):
        s = self.start()
        control_passed = False
        try:
            # First prove this allocation path goes beyond the 256 MiB JVM
            # direct-buffer cap. The fixture retains both allocations.
            status, body = s.call("NATIVE", "320", timeout=60)
            if status or body != b"allocatedMiB=320\nfailure=none":
                self.req("native_memory_limited", False, f"native allocation control failed: {body.decode()}")
                return
            control_passed = True
            status, body = s.call("NATIVE", "2048", timeout=180)
            fields = dict(l.split("=", 1) for l in body.decode().splitlines() if "=" in l)
            got = int(fields["allocatedMiB"]) + 320
            if self.mode == "macos" and got > 1536:
                # Hold the allocation across at least two supervisor samples.
                s.call("SLEEP", "750")
            s.call("EXIT", "0")
            code = s.finish(30)
            limited = (self.mode == "windows" and status == code == 0
                       and 320 <= got <= 1536 and fields.get("failure") == "java.lang.OutOfMemoryError")
            self.req("native_memory_limited", limited,
                     f"allocated {got} MiB before failure {fields.get('failure')} (launcher exit={code})")
        except OSError:
            code = s.finish(30)
            enforced = (control_passed and self.mode == "macos" and code == EXIT_KILLED
                        and "worker memory footprint exceeded 1536 MiB" in s.stderr_text())
            self.req("native_memory_limited", enforced,
                     f"worker terminated; launcher exit={code}\n{s.stderr_text()[-1500:]}")
        finally:
            if s.proc.poll() is None:
                s.finish(10)

    def _sleeping_session(self, with_tmp: bool = False) -> tuple[Session, int, str | None]:
        s = self.start()
        pid = int(s.info()["pid"])
        tmp = None
        if with_tmp:
            status, body = s.call("TMPWRITE")
            tmp = body.decode() if status == 0 else None
        s.send("SLEEP", "600000")  # the worker stops reading stdin, so EOF cannot end it
        time.sleep(0.5)
        return s, pid, tmp

    def kill_on_launcher_death(self):
        s, pid, tmp = self._sleeping_session(with_tmp=self.mode == "macos")
        if self.mode == "macos":
            reapers = [p for p in child_pids(s.proc.pid) if p != pid]
        hard_kill(s.proc.pid)
        died = wait_dead(pid, 15)
        if self.mode == "windows":
            self.req("worker_killed_when_launcher_killed", died, f"worker pid {pid} dead={died} (job kill-on-close)")
        else:
            self.req("worker_killed_when_launcher_killed", died, f"worker pid {pid} dead={died} (detached reaper)")
            if not died:
                hard_kill(pid)
                wait_dead(pid, 10)
            root = Path(tmp).parent if tmp else None
            gone = root is not None and wait_gone(root, 15)
            self.req("scratch_removed_after_launcher_killed", gone, f"{root} removed={gone} (reaper cleanup)")
            stopped = len(reapers) == 1 and wait_dead(reapers[0], 5)
            self.req("reaper_exits_after_launcher_killed", stopped, f"reapers={reapers} exited={stopped}")
        s.finish(5)
        if self.mode == "macos":
            s, pid, _ = self._sleeping_session(with_tmp=False)
            reapers = [p for p in child_pids(s.proc.pid) if p != pid]
            if len(reapers) != 1:
                self.req("worker_killed_when_reaper_killed", False, f"expected one reaper, found {reapers}")
            else:
                hard_kill(reapers[0])
                died = wait_dead(pid, 15)
                code = s.finish(15)
                self.req("worker_killed_when_reaper_killed", died and code == EXIT_KILLED,
                         f"reaper {reapers[0]} killed; worker pid {pid} dead={died} launcher exit={code}")
            if pid_alive(pid):
                hard_kill(pid)
                wait_dead(pid, 10)
            s.finish(5)
            s, pid, _ = self._sleeping_session()
            s.proc.terminate()
            died = wait_dead(pid, 15)
            code = s.finish(15)
            self.req("worker_killed_when_launcher_terminated", died and code == EXIT_KILLED,
                     f"worker pid {pid} dead={died} launcher exit={code}")
            if not died:
                hard_kill(pid)
                wait_dead(pid, 10)

    def kill_on_host_death(self):
        """An intermediate 'host' process owns the launcher; killing it must end the worker."""
        host_code = (
            "import os,struct,subprocess,sys,time\n"
            "p=subprocess.Popen(sys.argv[1:],stdin=subprocess.PIPE,stdout=subprocess.PIPE)\n"
            "p.stdin.write(struct.pack('>BI',2,0));p.stdin.flush()\n"
            "st,n=struct.unpack('>BI',p.stdout.read(5))\n"
            "if st or n>65536: sys.exit(1)\n"
            "body=p.stdout.read(n)\n"
            "if len(body)!=n: sys.exit(1)\n"
            "pid=[l.split('=')[1] for l in body.decode().splitlines() if l.startswith('pid=')][0]\n"
            "p.stdin.write(struct.pack('>BI',12,6)+b'600000');p.stdin.flush()\n"
            "print(os.getpid(),p.pid,pid,flush=True)\n"
            "time.sleep(600)\n"
        )
        host = subprocess.Popen([sys.executable, "-c", host_code, *self.argv()], stdout=subprocess.PIPE,
                                stderr=subprocess.DEVNULL, env=self.env())
        deadline = threading.Timer(90, host.kill)
        deadline.daemon = True
        deadline.start()
        try:
            line = host.stdout.readline(100).decode().split()
        finally:
            deadline.cancel()
        if len(line) != 3 or line[0] != str(host.pid):
            host.kill()
            host.wait(10)
            self.req("worker_killed_when_host_dies", False, "intermediate host did not report pids")
            return
        host_pid, launcher_pid, worker_pid = map(int, line)
        time.sleep(0.5)
        hard_kill(host_pid)
        worker_dead = wait_dead(worker_pid, 15)
        launcher_dead = wait_dead(launcher_pid, 15)
        self.req("worker_killed_when_host_dies", worker_dead and launcher_dead,
                 f"worker {worker_pid} dead={worker_dead}, launcher {launcher_pid} dead={launcher_dead}")
        for pid in (worker_pid, launcher_pid):
            if pid_alive(pid):
                hard_kill(pid)
        host.wait(10)

    # ----------------------------------------------------------------- driver
    def run(self):
        try:
            if self.is_launcher():
                self.contract_checks()
            tmpdir = self.main_session()
            if tmpdir is None and self.report.failed_required():
                return self.report
            self.heap_cap()
            if self.is_launcher():
                self.scratch_cleanup(tmpdir)
                self.exit_code_mapping()
                self.concurrent_sessions()
                self.resource_limit()
                self.kill_on_launcher_death()
                self.kill_on_host_death()
        finally:
            shutil.rmtree(self.work, ignore_errors=True)
        return self.report


# --------------------------------------------------------------------------- entry points

# A probe run without isolation must FAIL these; if it does not, the probe is broken.
SELFTEST_MUST_FAIL = ["environment_not_inherited", "user_file_read_denied", "user_dir_list_denied",
                      "user_dir_write_denied", "runtime_write_denied", "loopback_tcp_denied",
                      "process_creation_denied"]
SELFTEST_MUST_PASS = ["worker_starts", "protocol_binary_echo", "launch_main_class_and_jar", "heap_capped_512m",
                      "scratch_read_write", "stdout_protocol_only", "exit_code_zero"]


# Reports are local build evidence, not signatures. Invalidate a passing report
# if the probe or native restrictions change, even in an uncommitted checkout.
def source_digest(mode: str) -> str:
    root = HERE.parents[1]
    paths = [Path(__file__), FIXTURE_SRC, root / "package_worker.py"]
    target = root / mode
    if mode == "windows":
        paths.extend([target / "build.ps1", target / "src/openggf_isolation_launcher.c"])
    else:
        paths.extend([target / "build.sh", target / "src/common.h", target / "src/launcher.c",
                      target / "src/worker_helper.c", target / "src/headless_jvm.c", target / "Info-worker.plist",
                      target / "entitlements/worker-java-hardened.entitlements"])
    inventory = {p.relative_to(root).as_posix(): hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}
    return hashlib.sha256(json.dumps(inventory, sort_keys=True).encode()).hexdigest()


def release_identity(mode: str, launcher: Path) -> dict:
    identity = dict(machine=platform.machine(), source=source_digest(mode))
    if mode == "windows":
        identity["launcher"] = hashlib.sha256(launcher.read_bytes()).hexdigest()
    else:
        # The Mac launcher pins the signed worker bundle. Its binary changes
        # when the probe JAR is replaced by the engine. Require the same team
        # to sign both hardened launchers and both worker bundles.
        teams = set()
        for binary in (launcher, launcher.parent / "OpenGGFWorker.app"):
            subprocess.run(["/usr/bin/codesign", "--verify", "--strict", str(binary)], check=True)
            info = subprocess.run(["/usr/bin/codesign", "-d", "--verbose=4", str(binary)],
                                  capture_output=True, text=True, check=True).stderr
            team = re.search(r"^TeamIdentifier=([A-Z0-9]{10})$", info, re.MULTILINE)
            if not team or "Authority=Developer ID Application:" not in info or "(runtime)" not in info:
                return identity  # Experimental CI builds may run the checks but cannot qualify a release.
            teams.add(team[1])
        if len(teams) == 1:
            identity["developerTeam"] = teams.pop()
    return identity


def verify_report(data: dict, mode: str, expected: dict):
    if (data.get("mode") != mode or data.get("identity") != expected
            or mode == "macos" and not expected.get("developerTeam")):
        raise ValueError("Probe report does not match this release build")
    required = {"contract_no_argument", "contract_two_arguments", "contract_relative_path",
                "contract_wrong_runtime_layout", "contract_stdin_not_pipe",
                "worker_starts", "environment_not_inherited", "protocol_binary_echo", "launch_main_class_and_jar",
                "heap_capped_512m", "scratch_read_write", "scratch_removed_after_exit", "cross_session_scratch_denied",
                "stdout_protocol_only", "exit_code_zero", "inbound_listen_unreachable", "worker_exit_status_passed_through",
                "user_file_read_denied", "user_dir_list_denied", "user_dir_write_denied",
                "runtime_write_denied", "loopback_tcp_denied", "loopback_udp_denied", "external_tcp_denied",
                "dns_resolution_denied", "process_creation_denied", "native_code_from_scratch_denied",
                "worker_killed_when_launcher_killed", "worker_killed_when_host_dies", "native_memory_limited"}
    if mode == "macos":
        required.update({"direct_jvm_host_refused", "users_listing_denied", "volumes_listing_denied",
                         "pasteboard_unreachable", "windowserver_unreachable", "mach_lookup_denied",
                         "supervisor_signal_denied", "scratch_parent_write_denied",
                         "worker_killed_when_launcher_terminated", "scratch_removed_after_launcher_killed",
                         "reaper_exits_after_launcher_killed", "worker_killed_when_reaper_killed"})
    checks = {}
    for result in data["results"]:
        name = result["check"]
        if name in checks:
            raise ValueError("Duplicate probe result: " + name)
        checks[name] = result["verdict"]
        if result["required"]:
            required.add(name)
    missing = sorted(name for name in required if checks.get(name) != "pass")
    if missing:
        raise ValueError("Missing or unsuccessful isolation checks: " + ", ".join(missing))


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    p = sub.add_parser("prepare")
    p.add_argument("--out", required=True, type=Path)
    p.add_argument("--java-home", type=Path, default=Path(os.environ.get("JAVA_HOME", "")))
    r = sub.add_parser("run")
    r.add_argument("--launcher", required=True)
    r.add_argument("--runtime", required=True, type=Path)
    r.add_argument("--platform", required=True, choices=["windows", "macos"])
    r.add_argument("--report", type=Path)
    r.add_argument("--no-external-network", action="store_true")
    r.add_argument("--external-target", default="1.1.1.1:443")
    t = sub.add_parser("selftest")
    t.add_argument("--runtime", required=True, type=Path)
    t.add_argument("--report", type=Path)
    t.add_argument("--no-external-network", action="store_true", default=True)
    v = sub.add_parser("verify-release")
    v.add_argument("--platform", required=True, choices=["windows", "macos"])
    v.add_argument("--launcher", type=Path, required=True)
    v.add_argument("--report", type=Path, required=True)
    args = ap.parse_args(argv)

    if args.cmd == "prepare":
        prepare(args.out, args.java_home)
        return 0

    mode = args.platform if args.cmd != "selftest" else "selftest"
    if mode == "windows" and not IS_WINDOWS or mode == "macos" and platform.system() != "Darwin":
        print(f"platform {mode} does not match this host", file=sys.stderr)
        return 2
    identity = release_identity(mode, Path(args.launcher).resolve()) if mode != "selftest" else None
    if args.cmd == "verify-release":
        verify_report(json.loads(args.report.read_text()), mode, identity)
        return 0
    report = Probe(args, args.runtime.resolve(), mode).run()
    payload = dict(mode=mode, host=platform.platform(), python=sys.version.split()[0],
                   identity=identity, results=report.results)
    if args.report:
        args.report.write_text(json.dumps(payload, indent=2))

    if mode == "selftest":
        verdicts = {r["check"]: r["verdict"] for r in report.results}
        bad = [c for c in SELFTEST_MUST_FAIL if verdicts.get(c) != "fail"]
        bad += [c for c in SELFTEST_MUST_PASS if verdicts.get(c) != "pass"]
        print("selftest:", "OK - probe detects a missing isolation boundary" if not bad else f"BROKEN {bad}")
        return 0 if not bad else 1
    failed = report.failed_required()
    print(f"qualification: {'PASS' if not failed else 'FAIL'} "
          f"({len(failed)} required failures, {len(report.results)} checks)")
    return 0 if not failed else 1


if __name__ == "__main__":
    sys.exit(main())
