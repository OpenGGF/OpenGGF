#!/usr/bin/env python3
"""Compile the shared engine, package it for ART, and assemble a local APK."""

import argparse
import os
from pathlib import Path
import subprocess
import sys
import tempfile

from common import OUTPUT, ROOT
from android_mods import android_projects
from gameplay_profile import check
from package_engine import package_engine


def bundled_mod_goals(*, examples, isolated):
    projects = android_projects(examples=examples)
    if isolated:
        # Leave out Boss Rush and Time Attack so the instrumentation can import them.
        projects = [project for project in projects if project.startswith("examples/")]
    return [f"-Dopenggf.bundled.mods={','.join(projects)}", "-Dopenggf.bundled.default.enabled=false",
            f"-Dbundled.python={sys.executable}", "exec:exec@generate-bundled-mod-resources",
            "exec:exec@prepare-mica-bundled-resources", "exec:exec@prepare-bundled-mods"]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--non-debuggable", action="store_true",
                        help="assemble the non-debuggable local variant signed with the debug key")
    parser.add_argument("--with-example-mods", action="store_true",
                        help="assemble the non-debuggable exampleMods APK with every example Android can run")
    parser.add_argument("--release-mods", action="store_true",
                        help="assemble the signed releaseMods APK (com.openggf.android) with the same built-in"
                             " mods as the desktop downloads; needs the release keystore settings")
    parser.add_argument("--isolated-mods", action="store_true",
                        help="assemble the developer isolatedMods APK, which runs mods in isolated sessions")
    args = parser.parse_args()
    if args.release_mods and args.isolated_mods:
        parser.error("--release-mods and --isolated-mods select different apps")
    with_mods = args.release_mods or args.with_example_mods or args.isolated_mods
    variant = ("releaseMods" if args.release_mods else "isolatedMods" if args.isolated_mods
               else "exampleMods" if args.with_example_mods else "localRelease" if args.non_debuggable else "debug")
    task = "assemble" + variant[0].upper() + variant[1:]

    OUTPUT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="engine-", dir=OUTPUT) as directory:
        build_dir = Path(directory)
        subprocess.run([sys.executable, "tools/testing/maven_queue.py", "-Dmse=off",
                        f"-Dopenggf.android.buildDirectory={build_dir}",
                        "compile", "exec:exec@pack-host-catalogs",
                        *(bundled_mod_goals(examples=not args.release_mods, isolated=args.isolated_mods) if with_mods else []),
                        "dependency:build-classpath", "-DincludeScope=runtime",
                        f"-Dmdep.outputFile={build_dir / 'cp.txt'}"],
                       cwd=ROOT, check=True)
        package_engine(build_dir, with_example_mods=with_mods, isolated=args.isolated_mods)
    gradle = ROOT / "android" / ("gradlew.bat" if os.name == "nt" else "gradlew")
    subprocess.run([str(gradle), f":app:{task}"], cwd=gradle.parent, check=True)
    apk = ROOT / f"android/app/build/outputs/apk/{variant}/app-{variant}.apk"
    if variant != "debug":
        problems = check(apk)
        if problems:
            sys.exit("error: " + "\nerror: ".join(problems))
    print(f"{apk.relative_to(ROOT)}: {apk.stat().st_size:,} bytes")


if __name__ == "__main__":
    main()
