#!/usr/bin/env python3
"""Install and launch the debug APK, then save a screenshot and logcat."""

import argparse
import os
from pathlib import Path
import subprocess
import time


ROOT = Path(__file__).resolve().parents[2]
SDK = Path(os.environ.get("ANDROID_HOME") or Path.home() / "Android/Sdk")
ADB = SDK / "platform-tools/adb"
APK = ROOT / "android/app/build/outputs/apk/debug/app-debug.apk"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=ROOT / "target/android/run")
    parser.add_argument("--serial", default=os.environ.get("ANDROID_SERIAL"))
    args = parser.parse_args()
    device = [str(ADB)] + (["-s", args.serial] if args.serial else [])
    args.output.mkdir(parents=True, exist_ok=True)
    subprocess.run(device + ["install", "-r", str(APK)], check=True)
    subprocess.run(device + ["shell", "am", "force-stop", "com.openggf.android.dev"], check=False)
    subprocess.run(device + ["shell", "am", "start", "-n",
                             "com.openggf.android.dev/com.openggf.android.MainActivity"], check=True)
    time.sleep(2)
    with (args.output / "screenshot.png").open("wb") as image:
        subprocess.run(device + ["exec-out", "screencap", "-p"], stdout=image, check=True)
    with (args.output / "logcat.txt").open("wb") as log:
        subprocess.run(device + ["logcat", "-d", "-v", "time"], stdout=log, check=True)
    print(f"Installed {APK}; SDK: {SDK}; output: {args.output}")


if __name__ == "__main__":
    main()
