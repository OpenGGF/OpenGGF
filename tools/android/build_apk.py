#!/usr/bin/env python3
"""Compile the shared engine, package it for ART, and assemble a local APK."""

import argparse
import subprocess
import sys

from common import ROOT


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--non-debuggable", action="store_true",
                        help="assemble the non-debuggable local variant signed with the debug key")
    args = parser.parse_args()
    variant, task = ("localRelease", "assembleLocalRelease") if args.non_debuggable else ("debug", "assembleDebug")

    subprocess.run([sys.executable, "tools/testing/maven_queue.py", "-Dmse=off",
                    "compile", "dependency:build-classpath", "-Dmdep.outputFile=target/cp.txt"],
                   cwd=ROOT, check=True)
    subprocess.run([sys.executable, "tools/android/package_engine.py"], cwd=ROOT, check=True)
    subprocess.run(["./gradlew", f":app:{task}"], cwd=ROOT / "android", check=True)
    apk = ROOT / f"android/app/build/outputs/apk/{variant}/app-{variant}.apk"
    print(f"{apk.relative_to(ROOT)}: {apk.stat().st_size:,} bytes")


if __name__ == "__main__":
    main()
