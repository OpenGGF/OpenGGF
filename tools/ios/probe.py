#!/usr/bin/env python3
"""Build the ROM-free #1333 control or prepare its ARM64 iOS app with Community 25.

Inputs are JAVA_HOME, selected production sources and (iOS only) the pinned
mobile JDK archives. Nothing from the desktop distribution is on the class path.
"""
import argparse
import hashlib
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys
import tempfile
import urllib.request
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
OUT = ROOT / "target/ios-probe"
sys.path.insert(0, str(ROOT / "tools/native-image"))
from build import check_toolchain
from toolchain import VERSION

MOBILE_VERSION = "25.4.4.1.1"
MOBILE_SHA256 = "7cbc6106b5f7dc8ce0b2daf5e29c606d971f2ddf2d3418d614a67fae0235584e"
MOBILE_URL = ("https://repo.maven.apache.org/maven2/us/hebi/graalvm/jdk-mobile-libs/"
              f"{MOBILE_VERSION}/jdk-mobile-libs-{MOBILE_VERSION}.jar")


def mobile_jar(work):
    # This jar runs a build feature inside native-image. Check it before use.
    if VERSION.split("+")[0] != MOBILE_VERSION:
        raise ValueError("Re-qualify the mobile libraries against the new Community pin")
    jar = work / "mobile.jar"
    with urllib.request.urlopen(MOBILE_URL, timeout=60) as source, jar.open("wb") as dest:
        shutil.copyfileobj(source, dest)
    with jar.open("rb") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != MOBILE_SHA256:
            raise ValueError("Mobile library checksum mismatch")
    return jar


def reference(java, work):
    flags = ["--add-modules", "org.graalvm.nativeimage"]
    subprocess.run([java / "javac", *flags, "--source-path", ROOT / "src/main/java",
                    "-d", "classes", HERE / "EngineProbe.java"], cwd=work, check=True)
    # Run A, B, A within the same isolate to catch state left between calls.
    seeds = [0, 0x13579bdf, 0]
    output = subprocess.check_output([java / "java", *flags, "-cp", "classes",
                                      "EngineProbe", *map(str, seeds)], cwd=work, text=True)
    checksums = list(map(int, output.splitlines()))
    a, b, repeat = checksums
    if a != repeat or a == b or not all(0 <= x <= 0xffffffff for x in checksums):
        raise ValueError(f"Invalid JVM reference {checksums}")
    print("JVM checksums", *checksums, flush=True)
    rows = "".join(f"    {{{seed}, {crc}}},\n" for seed, crc in zip(seeds, checksums))
    (work / "reference.h").write_text(
        "static const struct { int seed; int64_t expected; } cases[] = {\n" + rows + "};\n")


def prepare_project(work, mobile):
    # The builder normally discards this object after linking. The explicit
    # TempDirectory keeps it in a new SVM-* directory until we have copied it.
    obj, = (work / "objects").glob("SVM-*/libengineprobe.o")
    shutil.copy2(obj, OUT)
    for header in ("reference.h", "graal_isolate.h", "libengineprobe.h"):
        shutil.copy2(work / header, OUT)
    for target in ("ios-arm64", "ios-arm64-simulator"):
        shutil.copytree(work / "jdk-mobile-libs" / target, OUT / target, dirs_exist_ok=True)
    with ZipFile(mobile) as jar:
        for member in jar.namelist():
            if member == "META-INF/NOTICE" or member.startswith("META-INF/legal/"):
                jar.extract(member, OUT / "mobile-notices")
    for source in ("Probe.c", "Probe.h", "ProbeApp.swift"):
        shutil.copy2(HERE / source, OUT)
    project = OUT / "OpenGGFProbe.xcodeproj"
    project.mkdir(exist_ok=True)
    shutil.copy2(HERE / "project.pbxproj", project)
    print(f"Prepared {project} (local signing settings reset)")


def build(java_home, ios):
    check_toolchain(java_home)
    if ios and (platform.system(), platform.machine()) != ("Darwin", "arm64"):
        raise SystemExit("The iOS target needs Apple Silicon, macOS and Xcode. Use host here.")
    java = java_home / "bin"
    OUT.mkdir(exist_ok=True, parents=True)
    with tempfile.TemporaryDirectory(dir=OUT) as tmp:
        work = Path(tmp)
        reference(java, work)
        options = ["--shared", "-Ob", "--parallelism=2", "-J-Xmx2700m",
                   "-J-XX:ActiveProcessorCount=3",
                   "-H:+UnlockExperimentalVMOptions", "-H:-ForeignAPISupport",
                   "-R:ReservedAddressSpaceSize=2g",
                   f"-H:ReflectionConfigurationFiles={HERE / 'reflect-config.json'}"]
        classpath = "classes"
        if ios:
            mobile = mobile_jar(work)
            classpath += os.pathsep + str(mobile)
            # One AOT object, two distinct sets of platform archives. Xcode links
            # each statically into its app. No embedded standalone dylib.
            options += ["-Dsvm.platform=org.graalvm.nativeimage.Platform$IOS_AARCH64",
                        "-H:+ExitAfterRelocatableImageWrite", f"-H:TempDirectory={work / 'objects'}"]
        subprocess.run([java / "native-image", *options, "-H:-UnlockExperimentalVMOptions",
                        "-cp", classpath, "-o", "libengineprobe"], cwd=work, check=True)
        if ios:
            prepare_project(work, mobile)
        else:
            subprocess.run(["cc", "-std=c11", "-Wall", "-Wextra", "-Werror", "-DPROBE_CLI",
                            "-I.", HERE / "Probe.c", "-L.", "-lengineprobe",
                            f"-Wl,-rpath,{work}", "-o", "probe"], cwd=work, check=True)
            subprocess.run([work / "probe"], cwd=work, check=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target", choices=["host", "ios"])
    args = parser.parse_args()
    if not os.environ.get("JAVA_HOME"):
        parser.error(f"Set JAVA_HOME to GraalVM Community {VERSION}")
    build(Path(os.environ["JAVA_HOME"]).resolve(), args.target == "ios")
