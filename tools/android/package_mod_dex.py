#!/usr/bin/env python3
"""Add Android bytecode to a Java mod package for the Android app, or for the isolated developer app.

Run after package_engine.py. Writes a copy of the package with exactly one
META-INF/openggf/android/classes.dex. The package's .class entries stay unchanged; only
the DEX is converted. Conversion applies the engine's own API rewrites (Rewrite.java --mod)
against the packaged Android engine, then runs the pinned D8 at the app's minimum API.
Records keep their ordered names in the engine's metadata. D8 adds compiler synthetics (lambda,
backport and private-access classes); each must be named after one of the package's own
classes, which is how the engine tells whose code is calling it (HostModClasses).
The copy is a different package: hash and sign it after this step.

--isolated makes a package for the isolated developer app instead, whose worker links creator code
on Android 14 and later. It keeps java.lang.Record as the superclass of the mod's records, because
that worker refuses D8's shared RecordTag as a class outside the package.

Fails on reserved or engine class names, on extra DEX or Android-bytecode entries in the
input, on unattributable D8 output, on references to engine types the Android engine does
not provide, and on JDK APIs missing at the minimum API. Engine members (not types) and
references into other mods are not checked here; a missing one fails only when it is used.
"""

import argparse
from pathlib import Path
import re
import subprocess
import sys
import tempfile
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

from check_portability import api_failures, d8_library, dex_references
from common import JAR, OUTPUT, app_min_sdk, java_source, jdk, tool

DEX_ENTRY = "META-INF/openggf/android/classes.dex"
ANDROID_ENTRIES = "META-INF/openggf/android/"
MIN_API = app_min_sdk()
ISOLATED_MIN_API = 34
# Matches AndroidWorkerPlatform.RESERVED: a package never defines these, even as a synthetic.
RESERVED = ("java.", "javax.", "jdk.", "sun.", "android.", "androidx.", "dalvik.", "libcore.", "kotlin.",
            "com.android.", "com.google.android.", "org.apache.harmony.", "com.openggf.")
RECORD_TAG = "com.android.tools.r8.RecordTag"
# D8 joins a synthetic to its context class with '$' or '-' and a compiler suffix.
SYNTHETIC_SUFFIX = re.compile(r"[A-Za-z0-9_$-]+")
# Keep java.lang.Record as the superclass without generating a global RecordTag.
# Rewrite moves the component names off ART's native record annotation first.
ISOLATED_D8_PROPERTIES = ("-Dcom.android.tools.r8.emitRecordAnnotationsInDex=true",)


def package_classes(source):
    """Binary names of the package's classes."""
    names = set()
    with ZipFile(source) as archive:
        for name in archive.namelist():
            if not name.endswith(".class") or name == "module-info.class":
                continue
            if name.startswith("META-INF/"):
                raise ValueError(f"Version-specific classes are unsupported: {name}")
            names.add(name[:-len(".class")].replace("/", "."))
    if not names:
        raise ValueError("The package has no classes")
    return names


def check_package_entries(source):
    """Refuse Android bytecode the engine would not read; an old DEX_ENTRY is replaced."""
    with ZipFile(source) as archive:
        for name in archive.namelist():
            if name == DEX_ENTRY:
                continue
            if name.lower().endswith(".dex") or (
                    name.startswith(ANDROID_ENTRIES) and not name.endswith("/")):
                raise ValueError(f"Unexpected Android bytecode entry: {name}")


def reserved_names(names):
    return sorted(name for name in names if name.startswith(RESERVED))


def dex_classes(data):
    """Class names defined by one DEX file (classes.dex only, as the engine reads it)."""
    if len(data) < 0x70 or not re.fullmatch(rb"dex\n03[5-9]\x00", data[:8]):
        raise ValueError("Unsupported DEX format")
    return {ref[1].replace("/", ".") for ref in dex_references(data) if ref[0] == "definition"}


def without_package_info(names):
    return {name for name in names if name != "package-info" and not name.endswith(".package-info")}


def synthetic_context(name, own):
    """The nearest package class a compiler synthetic is named after, or None."""
    for index in range(len(name) - 1, 0, -1):
        if name[index] in "$-" and name[:index] in own and SYNTHETIC_SUFFIX.fullmatch(name[index + 1:]):
            return name[:index]
    return None


def check_dex_classes(defined, expected, isolated=False):
    """Every package class, plus only synthetics attributable to one of them."""
    own = without_package_info(expected)
    # Below API 34, D8 gives records this shared superclass. The app's own copy is found first.
    defined = without_package_info(defined) - (set() if isolated else {RECORD_TAG})
    missing = sorted(own - defined)
    if missing:
        raise ValueError(f"D8 output lacks package classes: {missing[:5]}")
    stray = sorted(name for name in defined - own if synthetic_context(name, own) is None)
    if stray:
        raise ValueError(f"D8 output defines classes outside the package: {stray[:5]}")
    reserved = reserved_names(defined)
    if reserved:
        raise ValueError(f"D8 output defines reserved classes: {reserved[:5]}")
    return defined - own


def write_package(source, destination, dex):
    """Copy every entry except an older DEX entry, then add the new one."""
    with ZipFile(source) as archive, ZipFile(destination, "w", ZIP_DEFLATED) as output:
        for info in archive.infolist():
            if info.filename != DEX_ENTRY:
                output.writestr(info, archive.read(info))
        # A fixed date, so the same mod always gives the same package and hash.
        entry = ZipInfo(DEX_ENTRY, (1980, 1, 1, 0, 0, 0))
        entry.compress_type = ZIP_DEFLATED
        output.writestr(entry, dex)


def rewrite_classes(source, work, engine):
    """The package's classes with the engine's Android API rewrites applied."""
    classes = work / "classes.jar"
    with ZipFile(source) as archive, ZipFile(classes, "w") as output:
        for name in archive.namelist():
            if name.endswith(".class") and name != "module-info.class":
                output.writestr(name, archive.read(name))
    rewritten = work / "rewritten.jar"
    java_source("Rewrite.java", [tool("asm.jar"), tool("asm-commons.jar")], "--mod", classes, engine, rewritten)
    return rewritten


def compile_dex(source, work, engine=None, isolated=False):
    engine = engine or JAR
    min_api = ISOLATED_MIN_API if isolated else MIN_API
    classes = rewrite_classes(source, work, engine)
    out = work / "dex"
    out.mkdir()
    subprocess.run([jdk("java"), "-Xmx2g", *(ISOLATED_D8_PROPERTIES if isolated else ()),
                    "-cp", str(tool("r8.jar")), "com.android.tools.r8.D8",
                    "--release", "--min-api", str(min_api), "--lib", str(d8_library(min_api)),
                    "--classpath", str(engine), "--output", str(out), str(classes)], check=True)
    produced = sorted(path.name for path in out.iterdir())
    if produced != ["classes.dex"]:
        raise ValueError(f"Expected exactly one classes.dex, D8 produced {produced}")
    return (out / "classes.dex").read_bytes()


def package_mod(source, destination, work, engine=None, isolated=False):
    """Validate, convert and write; returns (dex bytes, package classes, synthetics)."""
    check_package_entries(source)
    expected = package_classes(source)
    reserved = reserved_names(without_package_info(expected))
    if reserved:
        raise ValueError(f"The package defines reserved class names: {reserved[:5]}")
    min_api = ISOLATED_MIN_API if isolated else MIN_API
    dex = compile_dex(source, work, engine, isolated)
    references = set(dex_references(dex))
    if ("type", "dalvik/annotation/Record") in references:
        raise ValueError("Unexpected native record annotation in creator bytecode")
    synthetics = check_dex_classes(dex_classes(dex), expected, isolated)
    failures = api_failures(references, work, min_api)
    if failures:
        for reference, reason in sorted(failures.items()):
            print(f"{reference}: {reason}", file=sys.stderr)
        raise ValueError(f"{len(failures)} JDK reference(s) are unavailable on API {min_api}.")
    write_package(source, destination, dex)
    return dex, expected, synthetics


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("package", type=Path, help="validated mod .jar")
    parser.add_argument("output", type=Path, help="new .jar with Android bytecode")
    parser.add_argument("--isolated", action="store_true", help="package for the isolated developer app (Android 14+)")
    args = parser.parse_args()
    if not JAR.is_file():
        raise SystemExit("Run tools/android/package_engine.py first.")
    if args.output.resolve() == args.package.resolve():
        raise SystemExit("Write the Android package to a new file.")
    OUTPUT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=OUTPUT) as directory:
        try:
            dex, expected, synthetics = package_mod(args.package, args.output, Path(directory),
                                                    isolated=args.isolated)
        except (ValueError, subprocess.CalledProcessError) as error:
            raise SystemExit(str(error))
    print(f"{args.output}: {len(dex):,} bytes of Android bytecode for {len(expected)} classes"
          f" and {len(synthetics)} compiler synthetics")


if __name__ == "__main__":
    main()
