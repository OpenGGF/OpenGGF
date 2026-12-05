#!/usr/bin/env python3
"""Start and stop the OpenGGF API 34/36 Android emulators headlessly."""

import argparse
import os
from pathlib import Path
import subprocess
import sys
import time


SDK = Path(os.environ.get("ANDROID_HOME") or Path.home() / "Android/Sdk")
EMULATOR = SDK / "emulator/emulator"
ADB = SDK / "platform-tools/adb"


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
    subprocess.Popen([str(EMULATOR), "-avd", args.name, "-port", str(port), "-no-window",
                      "-no-audio", "-no-boot-anim", "-accel", "on", "-gpu", gpu],
                     stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
    device = f"emulator-{port}"
    run([str(ADB), "-s", device, "wait-for-device"])
    deadline = time.monotonic() + 240
    while time.monotonic() < deadline:
        result = subprocess.run([str(ADB), "-s", device, "shell", "getprop", "sys.boot_completed"],
                                capture_output=True, text=True)
        if result.stdout.strip() == "1":
            print(f"Booted {args.name} on {device}; SDK: {SDK}; renderer: {gpu}")
            return
        time.sleep(2)
    print(f"Timed out waiting for {args.name}; run this script's stop command.", file=sys.stderr)
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
