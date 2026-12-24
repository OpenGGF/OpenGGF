#!/usr/bin/env python3
"""Start and stop the OpenGGF API 34/36 Android emulators headlessly."""

import argparse
import os
from pathlib import Path
import subprocess
import tempfile
import time


SDK = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or Path.home() / "Android/Sdk")
SUFFIX = ".exe" if os.name == "nt" else ""
EMULATOR = SDK / "emulator" / ("emulator" + SUFFIX)
ADB = SDK / "platform-tools" / ("adb" + SUFFIX)


def run(args):
    return subprocess.run(args, check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    start = commands.add_parser("start", help="start a named AVD without a window")
    start.add_argument("name", choices=("openggf-api34", "openggf-api36"))
    start.add_argument("--software", action="store_true", help="use SwiftShader instead of host graphics")
    stop = commands.add_parser("stop", help="stop a named AVD")
    stop.add_argument("name", choices=("openggf-api34", "openggf-api36"))
    args = parser.parse_args()
    if args.command == "stop":
        run([str(ADB), "-s", f"emulator-{5554 if args.name.endswith('34') else 5556}", "emu", "kill"])
        return
    port = 5554 if args.name.endswith("34") else 5556
    gpu = "swiftshader_indirect" if args.software else "host"
    with tempfile.NamedTemporaryFile(prefix=args.name + "-", suffix=".log", delete=False) as log:
        emulator = subprocess.Popen([str(EMULATOR), "-avd", args.name, "-port", str(port), "-no-window",
                                     "-no-audio", "-no-boot-anim", "-accel", "on", "-gpu", gpu],
                                    stdout=log, stderr=subprocess.STDOUT, start_new_session=os.name != "nt",
                                    creationflags=subprocess.CREATE_NEW_PROCESS_GROUP if os.name == "nt" else 0)
    def check_running():
        if emulator.poll() is not None:
            raise SystemExit(f"{args.name} exited with status {emulator.returncode}. See {log.name}")

    device = f"emulator-{port}"
    try:
        subprocess.run([str(ADB), "-s", device, "wait-for-device"], check=True, timeout=60)
    except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as failure:
        check_running()
        raise SystemExit(f"ADB could not connect to {args.name}: {failure}. See {log.name}") from failure
    deadline = time.monotonic() + 240
    while time.monotonic() < deadline:
        check_running()
        try:
            result = subprocess.run([str(ADB), "-s", device, "shell", "getprop", "sys.boot_completed"],
                                    capture_output=True, text=True, timeout=10)
        except subprocess.TimeoutExpired:
            continue
        if result.returncode == 0 and result.stdout.strip() == "1":
            print(f"Booted {args.name} on {device}; SDK: {SDK}; renderer: {gpu}")
            return
        time.sleep(2)
    raise SystemExit(f"Timed out waiting for {args.name}; run this script's stop command. See {log.name}")


if __name__ == "__main__":
    raise SystemExit(main())
