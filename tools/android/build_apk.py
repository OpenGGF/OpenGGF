#!/usr/bin/env python3
"""Compile the shared engine, package it for ART, and assemble a local APK."""

import argparse
import os
from pathlib import Path
import subprocess
import sys
import tempfile

from common import OUTPUT, ROOT
from package_engine import package_engine


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--non-debuggable", action="store_true",
                        help="assemble the non-debuggable local variant signed with the debug key")
    args = parser.parse_args()
    variant, task = ("localRelease", "assembleLocalRelease") if args.non_debuggable else ("debug", "assembleDebug")

    OUTPUT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="engine-", dir=OUTPUT) as directory:
        build_dir = Path(directory)
        subprocess.run([sys.executable, "tools/testing/maven_queue.py", "-Dmse=off",
                        f"-Dopenggf.android.buildDirectory={build_dir}",
                        "compile", "dependency:build-classpath", "-DincludeScope=runtime",
                        f"-Dmdep.outputFile={build_dir / 'cp.txt'}"],
                       cwd=ROOT, check=True)
        package_engine(build_dir)
    gradle = ROOT / "android" / ("gradlew.bat" if os.name == "nt" else "gradlew")
    subprocess.run([str(gradle), f":app:{task}"], cwd=gradle.parent, check=True)
    apk = ROOT / f"android/app/build/outputs/apk/{variant}/app-{variant}.apk"
    print(f"{apk.relative_to(ROOT)}: {apk.stat().st_size:,} bytes")


if __name__ == "__main__":
    main()
