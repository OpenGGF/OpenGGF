#!/usr/bin/env python3
"""Compile the shared engine, package it for ART, and assemble the debug APK."""

import subprocess
import sys

from common import ROOT


def main():
    subprocess.run([sys.executable, "tools/testing/maven_queue.py", "-Dmse=off",
                    "compile", "dependency:build-classpath", "-Dmdep.outputFile=target/cp.txt"],
                   cwd=ROOT, check=True)
    subprocess.run([sys.executable, "tools/android/package_engine.py"], cwd=ROOT, check=True)
    subprocess.run(["./gradlew", ":app:assembleDebug"], cwd=ROOT / "android", check=True)
    apk = ROOT / "android/app/build/outputs/apk/debug/app-debug.apk"
    print(f"{apk.relative_to(ROOT)}: {apk.stat().st_size:,} bytes")


if __name__ == "__main__":
    main()
