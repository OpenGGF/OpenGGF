#!/usr/bin/env python3
"""Run python3 tools/android/check_portability.py after package_engine.py.
Requires JDK 25 and glslangValidator on PATH. Checks D8 at the app minimum API,
surviving JDK signatures, and bundled shaders as OpenGL ES 3.0.
Use --apk to check the actual app DEX, and --isolated with it for an unshrunk
isolated-mod app, which has extra libraries. Add --release-apk to check the
optimised build against the same audited engine surface in the same run.
"""

import argparse
from collections import Counter
import json
import os
from pathlib import Path
import re
import shutil
import struct
import subprocess
import tempfile
from zipfile import ZipFile

from common import HERE, JAR, OUTPUT, TOOLS, app_min_sdk, jdk, tool

JDK_PREFIXES = ("Ljava/", "Ljavax/", "Lcom/sun/", "Lsun/", "Ljdk/")
LWJGL_PREFIX = "org/lwjgl/"
TEST_PREFIXES = ("org/junit/", "org/mockito/", "com/tngtech/archunit/")
PRECISION = ("precision highp float;\nprecision highp int;\n"
             "precision highp sampler2D;\nprecision highp usampler2D;\n")
INCLUDE = re.compile(r'(?m)^[ \t]*#include[ \t]+"([^"\n]+)"[^\n]*$')


def dex_references(data):
    """Read DEX type, field and method IDs, including full overload descriptors."""
    def integers(offset, count):
        return struct.unpack_from(f"<{count}I", data, offset)

    (string_count, string_offset, type_count, type_offset, proto_count, proto_offset,
     field_count, field_offset, method_count, method_offset) = integers(56, 10)
    strings = []
    for offset in integers(string_offset, string_count):
        while data[offset] & 0x80:
            offset += 1
        offset += 1
        strings.append(data[offset:data.index(0, offset)].decode("utf-8", errors="replace"))
    types = [strings[index] for index in integers(type_offset, type_count)]
    prototypes = []
    for index in range(proto_count):
        _, result, parameters = integers(proto_offset + 12 * index, 3)
        arguments = ()
        if parameters:
            count, = integers(parameters, 1)
            arguments = struct.unpack_from(f"<{count}H", data, parameters + 4)
        prototypes.append("(" + "".join(types[arg] for arg in arguments) + ")" + types[result])

    for descriptor in types:
        base = descriptor.lstrip("[")
        if base.startswith("L"):
            yield ("type", base[1:-1])
    for kind, count, offset, descriptors in (
        ("field", field_count, field_offset, types),
        ("method", method_count, method_offset, prototypes),
    ):
        for index in range(count):
            owner, signature, name = struct.unpack_from("<HHI", data, offset + 8 * index)
            if types[owner].startswith("L"):
                yield (kind, types[owner][1:-1], strings[name], descriptors[signature])
    class_count, class_offset = integers(96, 2)
    for index in range(class_count):
        owner, = integers(class_offset + 32 * index, 1)
        yield ("definition", types[owner][1:-1])


def api_failures(references, work, min_api):
    listing = work / "references.tsv"
    ordered = sorted(ref for ref in references if ref[0] != "definition" and ("L" + ref[1]).startswith(JDK_PREFIXES))
    listing.write_text("".join("\t".join(ref) + "\n" for ref in ordered), encoding="utf-8")
    classpath = os.pathsep.join(str(tool(name)) for name in ("asm.jar", "animal-sniffer.jar"))
    result = subprocess.run([jdk("java"), "-cp", classpath, str(HERE / "ApiCheck.java"),
                             str(tool(f"api{min_api}.signature")), str(listing), str(work)],
                            check=True, stdout=subprocess.PIPE, text=True)
    failures = {}
    for line in result.stdout.splitlines():
        # The synthetic line number ties the diagnostic to its exact descriptor.
        match = re.search(r"DexReferences(\d+)\.(?:class|java):(\d+): Undefined reference:", line)
        if not match:
            raise ValueError(f"Unexpected signature checker output: {line}")
        reference = ordered[int(match[1]) + int(match[2]) - 1]
        failures["jdk " + " ".join(reference)] = line.split("Undefined reference:", 1)[1].strip()
    return failures


def dependency_failures(references, guarded_dex):
    failures = {}
    for ref in references:
        if not ref[1].startswith((LWJGL_PREFIX, *TEST_PREFIXES)):
            continue
        signature = " ".join(ref)
        if (ref[0] == "definition" or ref[1].startswith(TEST_PREFIXES) or signature not in guarded_dex):
            failures["dependency " + signature] = "Unexpected desktop or test dependency in DEX"
    return failures


def check_shader_batch(batch, work):
    # Without -l glslang compiles each source independently, even when several
    # shaders in this batch declare main() for the same stage.
    result = subprocess.run(["glslangValidator", *(str(path.absolute()) for _, path in batch)],
                            text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    if result.returncode == 0:
        return {}

    # A batch error doesn't reliably name the offending archive member. Recover
    # the original per-shader diagnostics used by the reviewed exception list.
    failures = {}
    for name, path in batch:
        shader = work / ("shader" + path.suffix)
        shutil.copyfile(path, shader)
        single = subprocess.run(["glslangValidator", str(shader)], text=True,
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        if single.returncode:
            errors = [line for line in single.stdout.splitlines() if line.startswith("ERROR:")]
            if not errors:
                raise RuntimeError(single.stdout)
            # Ignore line-number churn. A different compiler error requires review.
            diagnostic = re.sub(r"^ERROR: \d+:\d+:\s*", "", errors[0]).strip()
            failures[f"shader {name.removeprefix('assets/')} {diagnostic}"] = single.stdout.strip()
    if not failures:
        raise RuntimeError("Shader batch failed without an individual diagnostic: " + result.stdout)
    return failures


def pasted_source(archive, name, seen):
    """A shader with each file it includes pasted in once, as the special stage looks load theirs.

    Include paths start at the folder below shaders/ that the shader is in. Adds what it read to seen.
    """
    seen.add(name)
    root = re.match(r"(?:assets/)?shaders/(?:[^/]+/)?", name)[0]
    return INCLUDE.sub(lambda line: "" if root + line[1] in seen else pasted_source(archive, root + line[1], seen),
                       archive.read(name).decode("utf-8"))


def shader_failures(bundle, work):
    failures = {}
    with ZipFile(bundle) as archive:
        shaders = sorted(name for name in archive.namelist()
                         if name.startswith(("shaders/", "assets/shaders/"))
                         and name.endswith((".glsl", ".vert", ".frag")))
        if not shaders:
            raise ValueError("No bundled shaders found")
        sources, parts = {}, set()
        for name in shaders:
            seen = set()
            sources[name] = pasted_source(archive, name, seen)
            parts |= seen - {name}
        # A file that is only ever pasted into others is checked in each of them.
        shaders = [name for name in shaders if name not in parts or re.search(r"\bvoid\s+main\s*\(", sources[name])]
        batch = []
        for name in shaders:
            source = sources[name]
            stage = "vert" if name.endswith(".vert") or (
                name.endswith(".glsl") and re.search(r"\bgl_Position\s*=", source)) else "frag"
            source = re.sub(r"(?m)^\s*#version[^\n]*\n", "", source, count=1)
            shader = work / f"shader-{len(batch)}.{stage}"
            shader.write_text("#version 300 es\n" + PRECISION + source)
            batch.append((name, shader))
            if len(batch) == 64:  # Bound command length and temporary space for large bundles.
                failures.update(check_shader_batch(batch, work))
                batch.clear()
        if batch:
            failures.update(check_shader_batch(batch, work))
    print(f"Checked {len(shaders)} bundled shaders as ES 3.0")
    return failures


def catalog_failures(bundle):
    failures = {}
    with ZipFile(bundle) as archive:
        names = set(archive.namelist())
        raw = sorted(name for name in names
                     if name == "i18n/catalogs.list"
                     or (name.startswith("i18n/") and name.endswith(".arb")))
        for name in raw:
            failures[f"catalog raw {name}"] = (
                "Android package must carry packed i18n/catalogs.json, not raw editable catalogs"
            )
        if "i18n/openggf-host-catalog.list" in names and "i18n/catalogs.json" not in names:
            failures["catalog missing i18n/catalogs.json"] = (
                "Android package with host catalog marker is missing packed i18n/catalogs.json"
            )
    return failures


def compare_exceptions(failures, exceptions):
    if any(not isinstance(reason, str) or not reason.strip() for reason in exceptions.values()):
        raise ValueError("Every portability exception requires a reason")
    return sorted(failures.keys() - exceptions.keys()), sorted(exceptions.keys() - failures.keys())


def d8_library(min_api):
    installed = []
    for variable in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        sdk = os.environ.get(variable)
        if not sdk:
            continue
        platforms = Path(sdk) / "platforms"
        for jar in platforms.glob("android-*/android.jar"):
            version = jar.parent.name.removeprefix("android-")
            if jar.is_file() and re.fullmatch(r"\d+(?:\.\d+)*", version):
                installed.append((tuple(map(int, version.split("."))), jar))
    matching = [item for item in installed if item[0][0] >= min_api]
    if matching:
        return min(matching, key=lambda item: item[0])[1]
    if installed:
        return max(installed, key=lambda item: item[0])[1]
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        return Path(java_home)
    java = shutil.which("java")
    if java is None:
        raise SystemExit("Set JAVA_HOME or put java on PATH to run D8.")
    return Path(java).resolve().parents[1]


def inspect_bundle(apk, min_api, inventory):
    # Rewrite verifies that these LWJGL references originate in the optional desktop font face.
    guarded_dex = set(inventory["guardedDex"]["com/openggf/graphics/text/OpenTypeFace"])
    with tempfile.TemporaryDirectory(dir=None if apk else OUTPUT) as directory:
        work = Path(directory)
        if apk:
            with ZipFile(apk) as archive:
                for name in archive.namelist():
                    if re.fullmatch(r"classes[0-9]*\.dex", name):
                        (work / name).write_bytes(archive.read(name))
        else:
            subprocess.run([jdk("java"), "-Xmx4g",
                            "-cp", str(tool("r8.jar")), "com.android.tools.r8.D8",
                            "--release", "--min-api", str(min_api), "--lib", str(d8_library(min_api)),
                            "--output", str(work), str(JAR)], check=True)
        dex_files = sorted(work.glob("classes*.dex"))
        if not dex_files:
            raise ValueError("No classes*.dex files found")
        source = apk.name if apk else "D8"
        print(f"{source} API {min_api}: " + ", ".join(f"{f.name} {f.stat().st_size:,} bytes" for f in dex_files), flush=True)
        references = {ref for path in dex_files for ref in dex_references(path.read_bytes())}
        failures = api_failures(references, work, min_api)
        failures.update(dependency_failures(references, guarded_dex))
        failures.update(shader_failures(apk or JAR, work))
        failures.update(catalog_failures(apk or JAR))
    if not apk:
        # Only the unshrunk engine must retain every optional desktop font signature.
        missing = sorted(guarded_dex - {" ".join(ref) for ref in references})
    else:
        missing = []
    return failures, missing


def compare_release(release, unshrunk, engine_exceptions):
    # R8 strips unused APIs. Require every surviving exception to be both reviewed
    # and present in the unshrunk app. Debug-only and isolated-only libraries never qualify.
    return sorted(release.keys() - (unshrunk.keys() & engine_exceptions.keys()))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    supported = sorted(int(name[3:-10]) for name in TOOLS if name.endswith(".signature"))
    parser.add_argument("--min-api", type=int, choices=supported,
                        help="minimum Android API to check (defaults to the app minSdk)")
    parser.add_argument("--apk", type=Path, help="inspect DEX from a matching unshrunk APK")
    parser.add_argument("--isolated", action="store_true",
                        help="allow the reviewed libraries of the isolatedMods and sideload apps")
    parser.add_argument("--release-apk", type=Path, help="also inspect the corresponding shrunk release")
    args = parser.parse_args()
    min_api = args.min_api or app_min_sdk()
    if min_api not in supported:
        parser.error(f"No pinned signature for app minSdk {min_api}")
    if args.release_apk and not args.apk:
        parser.error("--release-apk requires --apk from the same build")
    if args.isolated and not args.apk:
        parser.error("--isolated requires --apk")
    if args.apk is None and not JAR.is_file():
        raise SystemExit("Run tools/android/package_engine.py first.")
    inventory = json.loads((HERE / "portability_exceptions.json").read_text())
    failures, missing = inspect_bundle(args.apk, min_api, inventory)
    engine = inventory["common"] | inventory[str(min_api)]
    variant = inventory[f"apk{min_api}"] if args.apk else inventory["d8"]
    if args.isolated:
        variant |= inventory["isolatedApk"] | inventory[f"isolatedApk{min_api}"]
    exceptions = engine | variant
    new, stale = compare_exceptions(failures, exceptions)
    stale.extend(missing)
    if args.release_apk:
        release, _ = inspect_bundle(args.release_apk, min_api, inventory)
        for key in compare_release(release, failures, engine):
            failures["release " + key] = release[key]
            new.append("release " + key)
    for reason, count in sorted(Counter(exceptions[key] for key in failures.keys() & exceptions.keys()).items()):
        print(f"{count:4d} reviewed: {reason}")
    for key in new:
        print(f"Unreviewed: {key}\n  {failures[key]}")
    for key in stale:
        print(f"Stale: {key}")
    print(f"Portability: {len(new)} unreviewed, {len(stale)} stale")
    return bool(new or stale)


if __name__ == "__main__":
    raise SystemExit(main())
