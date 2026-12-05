#!/usr/bin/env python3
"""Run python3 tools/android/check_portability.py after package_engine.py.
Requires JDK 25 and glslangValidator on PATH. Checks D8 at the app minimum API,
surviving JDK signatures, and bundled shaders as OpenGL ES 3.0.
Use --apk to check the actual app DEX instead of running D8 on the engine.
"""

import argparse
from collections import Counter
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import tempfile
from zipfile import ZipFile

from common import HERE, JAR, OUTPUT, TOOLS, app_min_sdk, d8_record_options, jdk, tool

JDK_PREFIXES = ("Ljava/", "Ljavax/", "Lcom/sun/", "Lsun/", "Ljdk/")
PRECISION = ("precision highp float;\nprecision highp int;\n"
             "precision highp sampler2D;\nprecision highp usampler2D;\n")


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
        if base.startswith(JDK_PREFIXES):
            yield ("type", base[1:-1])
    for kind, count, offset, descriptors in (
        ("field", field_count, field_offset, types),
        ("method", method_count, method_offset, prototypes),
    ):
        for index in range(count):
            owner, signature, name = struct.unpack_from("<HHI", data, offset + 8 * index)
            if types[owner].startswith(JDK_PREFIXES):
                yield (kind, types[owner][1:-1], strings[name], descriptors[signature])


def api_failures(dex_files, work, min_api):
    references = set()
    for path in dex_files:
        references.update(dex_references(path.read_bytes()))
    listing = work / "references.tsv"
    ordered = sorted(references)
    listing.write_text("".join("\t".join(ref) + "\n" for ref in ordered))
    classpath = os.pathsep.join(str(tool(name)) for name in ("asm.jar", "animal-sniffer.jar"))
    result = subprocess.run([jdk("java"), "-cp", classpath, str(HERE / "ApiCheck.java"),
                             str(tool(f"api{min_api}.signature")), str(listing), str(work / "DexReferences.class")],
                            check=True, stdout=subprocess.PIPE, text=True)
    failures = {}
    for line in result.stdout.splitlines():
        # The synthetic line number ties the diagnostic to its exact descriptor.
        match = re.search(r":(\d+): Undefined reference:", line)
        if not match:
            raise ValueError(f"Unexpected signature checker output: {line}")
        reference = ordered[int(match[1]) - 1]
        failures["jdk " + " ".join(reference)] = line.split("Undefined reference:", 1)[1].strip()
    return failures


def shader_failures(jar, work):
    failures = {}
    with ZipFile(jar) as archive:
        shaders = sorted(name for name in archive.namelist()
                         if name.startswith("shaders/") and name.endswith((".glsl", ".vert", ".frag")))
        if not shaders:
            raise ValueError("No bundled shaders found")
        for name in shaders:
            source = archive.read(name).decode("utf-8")
            stage = "vert" if name.endswith(".vert") or (
                name.endswith(".glsl") and re.search(r"\bgl_Position\s*=", source)) else "frag"
            source = re.sub(r"(?m)^\s*#version[^\n]*\n", "", source, count=1)
            shader = work / ("shader." + stage)
            shader.write_text("#version 300 es\n" + PRECISION + source)
            result = subprocess.run(["glslangValidator", str(shader)], text=True,
                                    stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            if result.returncode:
                errors = [line for line in result.stdout.splitlines() if line.startswith("ERROR:")]
                if not errors:
                    raise RuntimeError(result.stdout)
                # Ignore line-number churn. A different compiler error requires review.
                diagnostic = re.sub(r"^ERROR: \d+:\d+:\s*", "", errors[0]).strip()
                failures[f"shader {name} {diagnostic}"] = result.stdout.strip()
    print(f"Checked {len(shaders)} bundled shaders as ES 3.0")
    return failures


def compare_exceptions(failures, exceptions):
    if any(not isinstance(reason, str) or not reason.strip() for reason in exceptions.values()):
        raise ValueError("Every portability exception requires a reason")
    return sorted(failures.keys() - exceptions.keys()), sorted(exceptions.keys() - failures.keys())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    supported = sorted(int(name[3:-10]) for name in TOOLS if name.endswith(".signature"))
    parser.add_argument("--min-api", type=int, choices=supported,
                        help="minimum Android API to check (defaults to the app minSdk)")
    parser.add_argument("--apk", type=Path, help="inspect DEX from an assembled APK")
    args = parser.parse_args()
    min_api = args.min_api or app_min_sdk()
    if min_api not in supported:
        parser.error(f"No pinned signature for app minSdk {min_api}")
    if not JAR.is_file():
        raise SystemExit("Run tools/android/package_engine.py first.")
    java_home = Path(os.environ.get("JAVA_HOME") or Path(subprocess.check_output(
        ["which", "java"], text=True).strip()).resolve().parents[1])
    with tempfile.TemporaryDirectory(dir=OUTPUT) as directory:
        work = Path(directory)
        if args.apk:
            with ZipFile(args.apk) as archive:
                for name in archive.namelist():
                    if re.fullmatch(r"classes[0-9]*\.dex", name):
                        (work / name).write_bytes(archive.read(name))
        else:
            subprocess.run([jdk("java"), "-Xmx4g", *d8_record_options(),
                            "-cp", str(tool("r8.jar")), "com.android.tools.r8.D8",
                            "--release", "--min-api", str(min_api), "--lib", str(java_home),
                            "--output", str(work), str(JAR)], check=True)
        dex_files = sorted(work.glob("classes*.dex"))
        if not dex_files:
            raise ValueError("D8 produced no DEX files")
        source = "APK" if args.apk else "D8"
        print(f"{source} API {min_api}: " + ", ".join(f"{f.name} {f.stat().st_size:,} bytes" for f in dex_files), flush=True)
        failures = api_failures(dex_files, work, min_api)
        failures.update(shader_failures(JAR, work))
    inventory = json.loads((HERE / "portability_exceptions.json").read_text())
    variant = f"apk{min_api}" if args.apk else "d8"
    exceptions = inventory["common"] | inventory[str(min_api)] | inventory[variant]
    new, stale = compare_exceptions(failures, exceptions)
    for reason, count in sorted(Counter(exceptions[key] for key in failures.keys() & exceptions.keys()).items()):
        print(f"{count:4d} reviewed: {reason}")
    for key in new:
        print(f"Unreviewed: {key}\n  {failures[key]}")
    for key in stale:
        print(f"Stale: {key}")
    return bool(new or stale)


if __name__ == "__main__":
    raise SystemExit(main())
