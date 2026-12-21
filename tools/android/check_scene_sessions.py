"""Exercise Android scene packets with real ROM art on the JVM (2026-12-21 isolated sessions).
Requires the exampleMods engine and the verified S1, S2 and S3&K cartridges. No emulator or GL.
"""

from pathlib import Path
import os
import subprocess
import sys
import tempfile

from common import HERE, OUTPUT, ROOT, jdk
from package_engine import EXAMPLES_JAR

sys.path.insert(0, str(ROOT / "tools/testing"))
from rom_inputs import rom_args, rom_properties


def main():
    if not EXAMPLES_JAR.is_file():
        raise SystemExit("Run python3 tools/android/build_apk.py --with-example-mods first.")
    required = {"sonic1.rom.path", "sonic2.rom.path", "s3k.rom.path"}
    roms = [arg for arg in rom_args(ROOT) if arg[2:].split("=", 1)[0] in required]
    missing = required.difference(rom_properties(roms)["found"])
    if missing:
        raise SystemExit("Missing verified cartridge(s): " + ", ".join(sorted(missing)))

    # Compile only the session code that has no dependencies on the Android SDK.
    src = ROOT / "android/app/src/exampleMods/java/com/openggf"
    sources = [src / name for name in ("IsolatedSceneLoop.java", "io/WorkerAssets.java",
               "mods/code/WorkerRegistration.java", "mods/scene/host/SessionMedia.java",
               "android/scene/BundledScene.java")]
    with tempfile.TemporaryDirectory(dir=OUTPUT) as directory:
        work = Path(directory)
        log = work / "logging.properties"
        log.write_text("handlers=java.util.logging.ConsoleHandler\n.level=WARNING\n")
        subprocess.run([jdk("javac"), "--release", "17", "-proc:none", "-cp", str(EXAMPLES_JAR),
                        "-d", work, *sources, HERE / "SceneSessionCheck.java"], check=True)
        subprocess.run([jdk("java"), "-Xmx1200m", f"-Djava.util.logging.config.file={log}",
                        f"-Duser.home={work}", f"-Djava.io.tmpdir={work}", *roms, "-cp",
                        os.pathsep.join((str(work), str(EXAMPLES_JAR))),
                        "com.openggf.android.scene.SceneSessionCheck"], cwd=work, check=True)


if __name__ == "__main__":
    main()
