#!/usr/bin/env python3
"""Build the standalone sandbox benchmark with the normal Android engine rewrite and D8."""

import argparse
import os
from pathlib import Path
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(ROOT / "tools/android"))
from common import app_min_sdk, jdk, tool
from package_engine import package_engine

OUT = ROOT / "target/android/sandbox-bench"
ENGINE = OUT / "engine.jar"


def run(*args):
    subprocess.run(args, cwd=ROOT, check=True)


def build_engine():
    with tempfile.TemporaryDirectory(dir=OUT) as temporary:
        build = Path(temporary)
        # A single outer reservation covers Maven, the rewrite and D8. No tests or ROMs.
        run(sys.executable, "tools/testing/maven_queue.py", "--no-agent-run", "--no-roms",
            "-B", "-Dmse=off", f"-Dopenggf.android.buildDirectory={build}", "compile",
            "-Dopenggf.bundled.mods=examples/hello-scene,examples/flappy-tails,examples/eggmans-sky",
            "-Dopenggf.bundled.default.enabled=false", "exec:exec@generate-bundled-mod-resources",
            "exec:exec@prepare-bundled-mods",
            "dependency:build-classpath", "-DincludeScope=runtime", f"-Dmdep.outputFile={build / 'cp.txt'}")
        package_engine(build, with_example_mods=True, destination=ENGINE)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reuse-engine", action="store_true", help="only after edits confined to this probe")
    args = parser.parse_args()
    sdk = Path(os.getenv("ANDROID_HOME", Path.home() / "Android/Sdk"))
    tools = sdk / "build-tools/37.0.0"
    platform = sdk / "platforms" / ("android-" + os.getenv("ANDROID_COMPILE_SDK", "37")) / "android.jar"
    if not platform.is_file() or not tools.is_dir():
        parser.error(f"Expected {platform} and {tools}")
    OUT.mkdir(parents=True, exist_ok=True)
    if not args.reuse_engine:
        build_engine()
    keystore = OUT / "local.jks"
    apk = OUT / "sandbox-bench.apk"
    minimum = str(app_min_sdk())
    with tempfile.TemporaryDirectory(dir=OUT) as temporary:
        work = Path(temporary)
        (work / "dex").mkdir()
        run(jdk("javac"), "--release", "17", "-proc:none", "-cp", os.pathsep.join(map(str, [platform, ENGINE])),
            "-d", work / "classes", ROOT / "android/app/src/main/java/com/openggf/android/AndroidGlDriver.java",
            *sorted((HERE / "src").rglob("*.java")))
        check_cp = os.pathsep.join(map(str, [ENGINE, work / "classes", work / "check"]))
        run(jdk("javac"), "--release", "17", "-proc:none", "-cp", check_cp,
            "-d", work / "check", HERE / "check/FrameWireCheck.java")
        subprocess.run([jdk("java"), "-Xmx640m", f"-Duser.home={work}", "-cp", check_cp,
                        "com.openggf.android.FrameWireCheck"], cwd=work, check=True)
        run(jdk("jar"), "cf", work / "probe.jar", "-C", work / "classes", ".")
        run(jdk("java"), "-Xmx3g", "-cp", tool("r8.jar"), "com.android.tools.r8.D8",
            "--min-api", minimum, "--lib", platform, "--output", work / "dex", ENGINE, work / "probe.jar")
        run(tools / "aapt2", "link", "--min-sdk-version", minimum, "-I", platform,
            "--manifest", HERE / "AndroidManifest.xml", "-o", work / "base.apk")
        run(sys.executable, HERE.parent / "art-feasibility/pack_apk.py", work, ENGINE)
        run(tools / "zipalign", "-f", "4", work / "base.apk", work / "aligned.apk")
        if not keystore.exists():
            run(jdk("keytool"), "-genkeypair", "-noprompt", "-keystore", keystore, "-storepass", "android",
                "-keypass", "android", "-alias", "bench", "-dname", "CN=OpenGGF sandbox probe",
                "-keyalg", "RSA", "-validity", "365")
        run(tools / "apksigner", "sign", "--ks", keystore, "--ks-pass", "pass:android",
            "--out", apk, work / "aligned.apk")
    print(apk)


if __name__ == "__main__":
    main()
