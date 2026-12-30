#!/usr/bin/env python3
"""Prepare #1333's ROM-free compiler input from Maven's native prepare-package.

The JVM and the C-callable library use the same engine JAR and benchmark classes.
Keep runtime mod loading and platform native libraries out of this experiment.
"""
import argparse
import json
import os
from pathlib import Path
import subprocess
import sys

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
OUT = ROOT / "target/ios-headless"
NATIVE = ROOT / "tools/native-image"
ART = ROOT / "android/art-feasibility/src/com/openggf/tools/ArtFeasibilityProbe.java"
sys.path.insert(0, str(NATIVE))
from build import check_toolchain, native_dependencies, write_engine_jar


def prepare(home, output=OUT):
    classes = ROOT / "target/classes"
    if not (classes / "i18n/catalogs.json").is_file():
        raise ValueError("Run Maven -Pnative prepare-package first")
    dependencies = native_dependencies((ROOT / "target/native-runtime-classpath.txt").read_text().strip())
    jars = [path for path in dependencies.split(os.pathsep) if "-natives-" not in Path(path).name]
    output.mkdir(parents=True, exist_ok=True)
    # A preparation-only or failed rebuild must not pair a previous image with new JVM inputs.
    (output / "host").unlink(missing_ok=True)
    engine = output / "engine.jar"
    write_engine_jar(classes, engine)
    cp = os.pathsep.join([str(output / "classes"), str(engine), *jars])
    subprocess.run([home / "bin/javac", "--add-modules", "org.graalvm.nativeimage",
                    "-cp", cp, "-d", output / "classes", HERE / "HeadlessBenchmark.java",
                    ART, NATIVE / "NativeRewindMetadata.java"], check=True, cwd=output)
    reflect = output / "reflect-config.json"
    subprocess.run([home / "bin/java", "--enable-native-access=ALL-UNNAMED", "-cp", cp,
                    "com.openggf.tools.NativeRewindMetadata", engine, reflect], check=True, cwd=output)
    entries = json.loads(reflect.read_text())
    # The desktop image registers JSON types in its mod-loading feature.
    # Here only the save envelope and the probe's record check need extra metadata.
    for name in ("com.openggf.game.save.SaveEnvelope", "com.openggf.control.PlayerInputState"):
        entries.append({"name": name, "allRecordComponents": True, "allDeclaredFields": True,
                        "allDeclaredConstructors": True, "allDeclaredMethods": True})
    reflect.write_text(json.dumps(entries))
    (output / "classpath.txt").write_text(cp)
    return cp, reflect


def compile_library(home):
    subprocess.run([home / "bin/native-image", "--shared", "-O2", "-march=compatibility",
                    "-J-Xmx8g", "-J-XX:ActiveProcessorCount=4", "--parallelism=3",
                    "-H:+UnlockExperimentalVMOptions", "-H:-ForeignAPISupport",
                    "-R:ReservedAddressSpaceSize=2g", "-R:MaxHeapSize=512m",
                    f"-H:ReflectionConfigurationFiles={OUT / 'reflect-config.json'}",
                    "-H:-UnlockExperimentalVMOptions", "-cp", (OUT / "classpath.txt").read_text(),
                    "-o", "libheadless"], cwd=OUT, check=True)
    subprocess.run(["cc", "-std=c11", "-Wall", "-Wextra", "-Werror", "-I.", HERE / "host.c",
                    "-L.", "-lheadless", f"-Wl,-rpath,{OUT}", "-o", "host"], cwd=OUT, check=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("stage", choices=["prepare", "compile"])
    args = parser.parse_args()
    if not os.environ.get("JAVA_HOME"):
        parser.error("Set JAVA_HOME to the pinned GraalVM Community JDK")
    jdk = Path(os.environ["JAVA_HOME"]).resolve()
    check_toolchain(jdk)
    prepare(jdk)
    if args.stage == "compile":
        compile_library(jdk)
