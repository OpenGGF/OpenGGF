#!/usr/bin/env python3
"""Build a disposable test-only Android APK for matched frame measurements.

Inputs: JDK 25, a configured Android SDK and the packaged Android engine JAR.
Origin: December 2026 isolated-game performance checks. Never edits the app
or its assembled artifacts. Install only on a development device.
"""
import argparse
from pathlib import Path
import shutil
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parents[3]


def prepare(root: Path, project: Path):
    android = project / "android"
    main = android / "app/src/main/java/com/openggf/android"
    sideload = android / "app/src/sideload/java/com/openggf/android"
    app = root / "app"
    java = app / "src/main/java"
    java.mkdir(parents=True)
    for name in ("settings.gradle", "build.gradle", "gradle.properties"):
        shutil.copyfile(android / name, root / name)
    shutil.copyfile(HERE / "app.gradle", app / "build.gradle")
    shutil.copyfile(HERE / "AndroidManifest.xml", java.parent / "AndroidManifest.xml")
    for source in (main / "AndroidGlDriver.java", main / "AndroidVorbisDecoder.java",
                   HERE.parent / "FrameCost.java", HERE / "FrameCostCheck.java"):
        shutil.copyfile(source, java / source.name)
    for name in ("AndroidWorkerPlatform", "CreatorClassScope", "DexClassNames",
                 "IsolatedSessionLauncher", "OffscreenEgl"):
        shutil.copyfile(sideload / (name + ".java"), java / (name + ".java"))
    # Keep the production binding, UID and permission checks, two pipes and
    # teardown. Only the test APK runs the known drawing loop at service entry.
    service = sideload / "IsolatedSessionService.java"
    code = service.read_text(encoding="utf-8")
    entry = "SessionWorker.run(new AndroidWorkerPlatform(), in, out);"
    if code.count(entry) != 1:
        raise ValueError("Review the changed service entry point before measuring")
    fixture = "com.openggf.isolation.FrameCost.serve(new AndroidWorkerPlatform(), in, out);"
    (java / service.name).write_text(code.replace(entry, fixture), encoding="utf-8")


def run():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--scratch", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    args = parser.parse_args()
    if args.output.exists() or args.output.is_symlink():
        raise FileExistsError("Use a fresh output file for the calibration APK")
    engine = (PROJECT / "target/android/openggf-engine-android.jar").resolve(strict=True)
    scratch = args.scratch.resolve(strict=True)
    with tempfile.TemporaryDirectory(prefix="frame-cost-android-", dir=scratch) as name:
        root = Path(name)
        prepare(root, PROJECT)
        subprocess.run([str(PROJECT / "android/gradlew"), "--no-daemon", "--max-workers=3",
                        f"-Pengine={engine}", "-Dorg.gradle.jvmargs=-Xmx3g -XX:ActiveProcessorCount=4 "
                        f"-Djava.io.tmpdir={scratch} -Dfile.encoding=UTF-8", ":app:assembleDebug"],
                       cwd=root, timeout=600, check=True)
        apk = root / "app/build/outputs/apk/debug/app-debug.apk"
        with apk.open("rb") as source, args.output.open("xb") as target:
            shutil.copyfileobj(source, target)


if __name__ == "__main__":
    run()
