#!/usr/bin/env python3
"""Build the ROM-free #1333 control or prepare its ARM64 iOS app with Community 25.

The small control uses selected sources. --engine adds Maven's prepared
engine, the headless benchmark and a no-media startup check to the same image.
Only the iOS target needs the pinned mobile JDK archives. --benchmark
uses an explicitly supplied local cartridge after the ROM-free check.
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
sys.path.insert(0, str(HERE / "headless"))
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


def reference(java_home, work, engine):
    java = java_home / "bin"
    flags = ["--add-modules", "org.graalvm.nativeimage"]
    reflect = HERE / "reflect-config.json"
    classpath = "classes"
    if engine:
        from build_probe import prepare
        classpath, metadata = prepare(java_home, work)
        # Let Native Image combine the two sets of reflection registrations.
        reflect = f"{metadata},{reflect}"
        sources = ["-cp", classpath, HERE / "headless/EngineStartup.java"]
    else:
        sources = ["--source-path", ROOT / "src/main/java"]
    subprocess.run([java / "javac", *flags, "-d", "classes", *sources,
                    HERE / "EngineProbe.java"], cwd=work, check=True)
    if engine:
        subprocess.run([java / "java", *flags, "-Xmx192m", "--enable-native-access=ALL-UNNAMED",
                        "-cp", classpath, "com.openggf.tools.EngineStartup", work], cwd=work, check=True)
    # Run A, B, A within the same isolate to catch state left between calls.
    seeds = [0, 0x13579bdf, 0]
    output = subprocess.check_output([java / "java", *flags, "-cp", classpath,
                                      "EngineProbe", *map(str, seeds)], cwd=work, text=True)
    checksums = list(map(int, output.splitlines()))
    a, b, repeat = checksums
    if a != repeat or a == b or not all(0 <= x <= 0xffffffff for x in checksums):
        raise ValueError(f"Invalid JVM reference {checksums}")
    print("JVM checksums", *checksums, flush=True)
    rows = "".join(f"    {{{seed}, {crc}}},\n" for seed, crc in zip(seeds, checksums))
    (work / "reference.h").write_text(
        f"#define PROBE_WITH_ENGINE {int(engine)}\n"
        "static const struct { int seed; int64_t expected; } cases[] = {\n" + rows + "};\n")
    return classpath, reflect


def prepare_project(work, mobile, output):
    # The builder normally discards this object after linking. The explicit
    # TempDirectory keeps it in a new SVM-* directory until we have copied it.
    obj, = (work / "objects").glob("SVM-*/libengineprobe.o")
    shutil.copy2(obj, output)
    for header in ("reference.h", "graal_isolate.h", "libengineprobe.h"):
        shutil.copy2(work / header, output)
    for target in ("ios-arm64", "ios-arm64-simulator"):
        shutil.copytree(work / "jdk-mobile-libs" / target, output / target, dirs_exist_ok=True)
    with ZipFile(mobile) as jar:
        for member in jar.namelist():
            if member == "META-INF/NOTICE" or member.startswith("META-INF/legal/"):
                jar.extract(member, output / "mobile-notices")
    for source in ("Probe.c", "Probe.h", "ProbeApp.swift"):
        shutil.copy2(HERE / source, output)
    project = output / "OpenGGFProbe.xcodeproj"
    project.mkdir(exist_ok=True)
    shutil.copy2(HERE / "project.pbxproj", project)
    print(f"Prepared {project} (local signing settings reset)")


def build(java_home, ios, engine, image=None):
    check_toolchain(java_home)
    if ios and (platform.system(), platform.machine()) != ("Darwin", "arm64"):
        raise SystemExit("The iOS target needs Apple Silicon, macOS and Xcode. Use host here.")
    if engine:
        import private_benchmark
    if image is not None:
        if not engine:
            raise SystemExit("--benchmark requires --engine")
        image = private_benchmark.private_image(image)
    java = java_home / "bin"
    output = ROOT / "target/ios-engine" if engine else OUT
    output.mkdir(exist_ok=True, parents=True)
    with tempfile.TemporaryDirectory(dir=output) as tmp:
        work = Path(tmp)
        classpath, reflect = reference(java_home, work, engine)
        options = ["--shared", "-Ob", "--parallelism=2", "-J-Xmx5g" if engine else "-J-Xmx2700m",
                   "-J-XX:ActiveProcessorCount=3",
                   "-H:+UnlockExperimentalVMOptions", "-H:-ForeignAPISupport",
                   "-R:ReservedAddressSpaceSize=2g",
                   f"-H:ReflectionConfigurationFiles={reflect}"]
        if engine:
            options += ["-J-XX:-UseParallelGC", "-J-XX:+UseSerialGC", "-R:MaxHeapSize=192m"]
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
            prepare_project(work, mobile, output)
            if image is not None:
                # Keep this build's exact JVM classpath alive for both local references.
                subprocess.run(["bash", HERE / "check-apple.sh", "--engine",
                                "--benchmark", image, work], check=True)
        else:
            if engine:
                # Linux Native Image strips the ordinary symbol table. Inspect the exports.
                nm = (["nm", "-gU", "libengineprobe.dylib"] if sys.platform == "darwin" else
                      ["nm", "-gD", "libengineprobe.so"])
                names = subprocess.check_output(nm, cwd=work, text=True)
                if not any(line.split()[-2:] in (["T", "openggf_headless"], ["T", "_openggf_headless"])
                           for line in names.splitlines()):
                    raise RuntimeError("Missing openggf_headless benchmark entry point")
            subprocess.run(["cc", "-std=c11", "-Wall", "-Wextra", "-Werror", "-DPROBE_CLI",
                            "-I.", HERE / "Probe.c", "-L.", "-lengineprobe",
                            f"-Wl,-rpath,{work}", "-o", "probe"], cwd=work, check=True)
            subprocess.run([work / "probe", work], cwd=work, check=True)
            if engine:
                # A regular file cannot contain the app's private working directory.
                bad = subprocess.run([work / "probe", work / "reference.h"], cwd=work,
                                     stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
                if bad.returncode != 4:
                    raise RuntimeError(f"Invalid storage returned {bad.returncode}: {bad.stdout}")
                print("PASS invalid engine storage rejected")
                private_benchmark.host(work, java_home, image)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target", choices=["host", "ios"])
    parser.add_argument("--engine", action="store_true", help="include the full headless engine and verify startup")
    parser.add_argument("--benchmark", type=Path, metavar="ROM",
                        help="run Emerald Hill twice with a local Sonic 2 World REV01 image")
    args = parser.parse_args()
    if not os.environ.get("JAVA_HOME"):
        parser.error(f"Set JAVA_HOME to GraalVM Community {VERSION}")
    build(Path(os.environ["JAVA_HOME"]).resolve(), args.target == "ios", args.engine, args.benchmark)
