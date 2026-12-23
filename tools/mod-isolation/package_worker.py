#!/usr/bin/env python3
"""Stage a restricted worker beside an OpenGGF distribution.

Inputs: the trusted JDK 25 installation, engine jar-with-dependencies, platform launcher
and (on non-Linux systems) the platform's software GL distribution. No mod input.
Origin: isolation phases 1-4. The directory is installed as a unit, never overlaid.
"""

import argparse
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent
MAIN = "com/openggf/isolation/IsolatedGameMain.class"
MODULES = ("java.base,java.compiler,java.desktop,java.logging,java.management,java.naming,"
           "java.net.http,java.sql,java.xml,jdk.charsets,jdk.crypto.ec,jdk.management,"
           "jdk.unsupported,jdk.zipfs")
EXCLUDE = ("openggf-bundled/", "META-INF/openggf/bundled-mods.json",
           "META-INF/openggf/isolated-catalog.properties", "META-INF/openggf/webzone-catalogue.properties",
           "META-INF/openggf-mod-sdk/",
           "META-INF/services/com.sun.source.util.Plugin")


def write_engine(source, target):
    """Remove nested mod payloads and distribution settings from an already trusted engine jar."""
    with zipfile.ZipFile(source) as src:
        if src.namelist().count(MAIN) != 1:
            raise ValueError("Expected exactly one game worker entry point")
        provider = "META-INF/services/com.openggf.isolation.WorkerPlatform"
        if provider in src.namelist() or src.namelist().count("com/openggf/desktop/DesktopWorker.class") != 1:
            raise ValueError("Expected a single desktop worker implementation with no installed provider")
        with zipfile.ZipFile(target, "x", zipfile.ZIP_DEFLATED, compresslevel=1) as dst:
            dst.writestr(provider, b"com.openggf.desktop.DesktopWorker\n")
            for entry in src.infolist():
                name = entry.filename
                if (name.startswith(EXCLUDE) or entry.is_dir()
                        or name.lower().endswith((".dll", ".so", ".dylib"))):
                    continue
                if name.lower().endswith((".jar", ".dex", ".gen", ".chd")):
                    raise ValueError(f"Unexpected payload in the engine: {name}")
                dst.writestr(name, src.read(entry))


def stage_natives(source, runtime, os_name):
    """Install trusted binary dependencies beside java before sealing the worker image."""
    system, suffix = {"Linux": ("linux", ".so"), "Darwin": ("macos", ".dylib"),
                      "Windows": ("windows", ".dll")}[os_name]
    machine = platform.machine().lower()
    arch = {"amd64": "x64", "x86_64": "x64", "arm64": "arm64", "aarch64": "arm64"}.get(machine)
    if not arch:
        raise ValueError(f"Unsupported worker architecture: {machine}")
    prefix = f"{system}/{arch}/org/lwjgl/"
    # No desktop window, audio device or arbitrary extra DLL in a worker image.
    stem = "" if os_name == "Windows" else "lib"
    required = {stem + module + suffix for module in ("lwjgl", "lwjgl_opengl", "lwjgl_stb", "freetype")}
    loaded = set()
    with zipfile.ZipFile(source) as src:
        for member in src.infolist():
            if not member.filename.startswith(prefix) or not member.filename.endswith(suffix):
                continue
            name = Path(member.filename).name
            if name not in required:
                continue
            # Windows java.desktop already owns bin/freetype.dll. The supervisor
            # gives LWJGL the absolute path to its own build, including its extensions.
            installed = "openggf-freetype.dll" if name == "freetype.dll" else name
            with src.open(member) as binary, (runtime / "bin" / installed).open("xb") as output:
                shutil.copyfileobj(binary, output)
            loaded.add(name)
    missing = required - loaded
    if missing:
        raise ValueError(f"Engine missing {system}/{arch} libraries: {sorted(missing)}")


def jdk():
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        return Path(java_home)
    javac = shutil.which("javac")
    if not javac:
        raise ValueError("Select JDK 25 with JAVA_HOME")
    return Path(javac).resolve().parents[1]


def runtime_image(home, runtime):
    if 'JAVA_VERSION="25' not in (home / "release").read_text(encoding="utf-8"):
        raise ValueError("The worker needs JDK 25")
    linker = home / "bin" / ("jlink.exe" if os.name == "nt" else "jlink")
    subprocess.run([str(linker), "-J-XX:ActiveProcessorCount=2", "-J-Xmx768m",
                    "--add-modules", MODULES, "--no-header-files", "--no-man-pages",
                    "--strip-debug", "--output", str(runtime)], check=True)


def windows_tier(report, launcher):
    if not report:
        return "experimental"
    subprocess.run([sys.executable, "-I", str(HERE / "windows/probe/qualify.py"), "verify-release",
                    "--platform", "windows", "--report", str(report), "--launcher", str(launcher)], check=True)
    return "release"


def stage(args):
    engine = args.engine.resolve(strict=True)
    out = args.output.absolute() if args.output else engine.parent / "isolation"
    if out.exists() or out.is_symlink():
        raise ValueError(f"Choose a fresh install directory: {out}")
    os_name = platform.system()
    out.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=out.parent, prefix=".isolate-") as temp:
        work = Path(temp)
        stage_dir = work / "stage"
        stage_dir.mkdir()
        runtime = stage_dir / "runtime"
        runtime_image(jdk(), runtime)
        stage_natives(engine, runtime, os_name)
        write_engine(engine, runtime / "lib/openggf-worker.jar")
        if os_name in ("Windows", "Darwin"):
            if not args.osmesa:
                raise ValueError("Supply the trusted software renderer directory with --osmesa")
            library = "osmesa.dll" if os_name == "Windows" else "libOSMesa.dylib"
            if not (args.osmesa / library).is_file():
                raise ValueError("Missing " + library)
            for item in args.osmesa.iterdir():
                if item.is_file() and item.suffix.lower() in (".dll", ".dylib"):
                    destination = runtime / "bin" / item.name
                    with item.open("rb") as src, destination.open("xb") as dst:
                        shutil.copyfileobj(src, dst)
        if os_name == "Linux":
            launcher = stage_dir / "openggf-isolate"
            shutil.copyfile(HERE / "linux/openggf-isolate", launcher)
            launcher.chmod(0o755)
        elif os_name == "Windows":
            if not args.launcher:
                raise ValueError("Supply the compiled Windows launcher with --launcher")
            shutil.copyfile(args.launcher, stage_dir / "openggf-isolate.exe")
            tier = windows_tier(args.qualification_report, stage_dir / "openggf-isolate.exe")
            (stage_dir / "isolation-tier.txt").write_bytes(f"tier={tier}\n".encode("ascii"))
        elif os_name == "Darwin":
            signed = work / "signed"
            command = ["bash", str(HERE / "macos/build.sh"), "--runtime-source", str(runtime),
                       "--out", str(signed), "--identity", args.identity]
            if args.hardened:
                command.append("--hardened")
            if args.qualification_report:
                command.extend(["--tier", "release", "--qualification-report", str(args.qualification_report)])
            subprocess.run(command, check=True)
            stage_dir = signed
        else:
            raise ValueError("Unsupported worker platform")
        stage_dir.rename(out)
    print(f"Staged {os_name} worker at {out}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("engine", type=Path, help="the trusted jar-with-dependencies")
    parser.add_argument("--output", type=Path, help="default: isolation next to the engine jar")
    parser.add_argument("--osmesa", type=Path, help="Windows or macOS private OSMesa directory")
    parser.add_argument("--launcher", type=Path, help="Windows supervisor binary")
    parser.add_argument("--identity", default="-", help="macOS signing identity")
    parser.add_argument("--hardened", action="store_true", help="sign a hardened macOS worker")
    parser.add_argument("--qualification-report", type=Path,
                        help="passing native qualification report for this Windows or macOS build")
    stage(parser.parse_args())


if __name__ == "__main__":
    main()
