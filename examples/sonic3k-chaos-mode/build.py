#!/usr/bin/env python3
"""Build/package Sonic3K Chaos Mode against this checkout (Java 25 + Maven).

Origin: Sonic3K Chaos Mode implementation, 2026-10-13. No ROM data is included in the jar.
"""
import argparse
import os
from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[2]
PROJECT = Path(__file__).resolve().parent
OUTPUT = ROOT / "target" / "sonic3k-chaos-mode"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--run", action="store_true", help="launch the JVM engine with this development mod")
    parser.add_argument("--save-root", type=Path, default=OUTPUT / "player-settings",
                        help="developer player settings root (requested settings only)")
    args = parser.parse_args()
    java_home = os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    def java_tool(name):
        return str(Path(java_home) / "bin" / (name + suffix)) if java_home else name
    def run(command):
        subprocess.run(command, cwd=ROOT, check=True)
    import sys
    run([sys.executable, "tools/testing/maven_queue.py", "-B", "-Dmse=off", "-DskipTests",
         "compile", "dependency:build-classpath", "-Dmdep.outputFile=target/chaos-classpath.txt"])
    classes = OUTPUT / "classes"
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir(parents=True)
    classpath = os.pathsep.join([str(ROOT / "target/classes"),
                                (ROOT / "target/chaos-classpath.txt").read_text().strip()])
    run([java_tool("javac"), "--release", "25", "-cp", classpath, "-d", str(classes),
         *map(str, sorted((PROJECT / "src/main/java").rglob("*.java")))])
    shutil.copytree(PROJECT / "src/main/resources", classes, dirs_exist_ok=True)
    jar = OUTPUT / "sonic3k-chaos-mode.jar"
    jar.unlink(missing_ok=True)
    cli = [java_tool("java"), "--enable-native-access=ALL-UNNAMED", "-cp", classpath,
           "com.openggf.tools.modsdk.GgfModCli"]
    run([*cli, "package", "--input", str(classes), "--out", str(jar), "--warnings", "error"])
    print(f"Built {jar}", flush=True)
    if args.run:
        save_root = args.save_root.absolute()
        mod_root = save_root / "mods"
        if save_root.is_symlink() or mod_root.is_symlink():
            raise SystemExit("Settings roots must be owned directories, not symlinks")
        mod_root.mkdir(parents=True, exist_ok=True)
        run([java_tool("java"), "--enable-native-access=ALL-UNNAMED",
             "-Dopenggf.discord.presence=off",
             "-Dggfmod.dev.modDir=" + str(classes),
             "-Dopenggf.saveRoot=" + str(save_root), "-cp", classpath, "com.openggf.Engine"])


if __name__ == "__main__":
    main()
