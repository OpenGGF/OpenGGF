#!/usr/bin/env python3
"""Time a matched direct draw and a pipe round trip without running a mod in the player.

Inputs: Linux isolation prerequisites, JDK 25, the trusted assembled engine JAR
and disk-backed scratch. Origin: December 2026 full-session performance checks.
"""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent


def run():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("engine", type=Path)
    parser.add_argument("--scratch", required=True, type=Path)
    parser.add_argument("--smoke", action="store_true")
    args = parser.parse_args()
    engine = args.engine.resolve(strict=True)
    with tempfile.TemporaryDirectory(prefix="frame-cost-", dir=args.scratch.resolve(strict=True)) as name:
        root = Path(name)
        fixture = root / "probe.jar"
        classes = root / "classes"
        classes.mkdir()
        # Create a fresh test installation. Never update any supplied archive or installed runtime.
        shutil.copyfile(engine, fixture)
        subprocess.run(["javac", "--release", "25", "-proc:none", "-cp", str(fixture), "-d", str(classes),
                        str(HERE / "IsolatedGameMain.java"), str(HERE / "FrameCost.java")], check=True, cwd=root)
        subprocess.run(["jar", "--update", "--file", str(fixture), "-C", str(classes), "."],
                       check=True, cwd=root)
        subprocess.run(["python3", str(HERE.parent / "package_worker.py"), str(fixture)],
                       check=True, cwd=root)
        env = os.environ.copy()
        for key in ("DISPLAY", "WAYLAND_DISPLAY"):
            env.pop(key, None)
        env.update(LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", LP_NUM_THREADS="2",
                   MESA_SHADER_CACHE_DISABLE="true", EGL_PLATFORM="surfaceless")
        subprocess.run(["java", "--enable-native-access=ALL-UNNAMED", "-Xmx280m",
                        "-Dorg.lwjgl.librarypath=" + str(root / "isolation/runtime/bin"),
                        "-Dprobe.smoke=" + str(args.smoke).lower(), "-cp", str(fixture),
                        "com.openggf.isolation.IsolatedGameMain$Player"],
                       env=env, cwd=root, timeout=60, check=True)


if __name__ == "__main__":
    run()
