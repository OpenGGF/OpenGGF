#!/usr/bin/env python3
"""Run python3 tools/android/package_engine.py after Maven compile and
dependency:build-classpath -DincludeScope=runtime -Dmdep.outputFile=target/cp.txt. Uses JDK 25
and writes target/android/openggf-engine-android.jar.
"""

import argparse
from collections import defaultdict
import hashlib
from io import BytesIO
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import ZIP_STORED, ZipFile

from common import HERE, JAR, OUTPUT, ROOT, java_source, jdk, tool


JACKSON_DATABIND_VERSION = "2.22.4"
JACKSON_DATABIND_METADATA = "META-INF/maven/com.fasterxml.jackson.core/jackson-databind/pom.properties"
BUNDLED_MANIFEST = "META-INF/openggf/bundled-mods.json"
ISOLATED_FEED = "META-INF/openggf/isolated-catalog.properties"
HOST_CATALOG_MARKER = "i18n/openggf-host-catalog.list"
HOST_CATALOG_INDEX = "i18n/catalogs.list"
HOST_CATALOG_COMPACT = "i18n/catalogs.json"
EXAMPLES_JAR = OUTPUT / "openggf-engine-android-examples.jar"
# The isolated developer apps link their own package, so building one never changes a release input.
ISOLATED_JAR = OUTPUT / "openggf-engine-android-isolated.jar"
LICENCE_ROOT = "META-INF/openggf/"
LICENCE_INDEX = LICENCE_ROOT + "licences.index"
# Notices for LWJGL and the native libraries it loads on desktop: GLFW, OpenAL Soft, FreeType and
# HarfBuzz with their libpng and zlib, libffi, liburing, stb and the Khronos OpenGL definitions.
# Android uses the platform's OpenGL ES, audio and text shaping and packs no native code.
DESKTOP_ONLY_LICENCES = {LICENCE_ROOT + "LICENSES/" + name for name in (
    "FreeType-FTL.txt", "HarfBuzz-MIT.txt", "GLFW.txt", "Khronos.txt", "LWJGL-BSD-3-Clause.txt",
    "LGPL-2.0.txt", "OpenAL-Soft-ThirdParty.txt", "libffi-MIT.txt", "liburing-MIT.txt", "libpng.txt",
    "stb.txt", "zlib.txt", "Apache-Commons-Archives-NOTICE.txt")}
# The licence of each third-party group the Android package keeps. A new dependency stops
# packaging until its licence is reviewed here and its notices are confirmed in NOTICE.md.
LIBRARY_LICENCES = {
    "com.fasterxml.jackson.core": "Apache-2.0",
    "com.fasterxml.jackson.dataformat": "Apache-2.0",
    "com.ibm.icu": "Unicode-3.0",
    "io.nayuki": "MIT",
    "org.objectweb.asm": "BSD-3-Clause",
    "org.apache.commons": "Apache-2.0",
    "org.yaml": "Apache-2.0",
}


def require_jackson_record_accessor_version(libraries):
    versions = []
    for library in libraries:
        with ZipFile(library) as archive:
            if JACKSON_DATABIND_METADATA not in archive.namelist():
                continue
            properties = archive.read(JACKSON_DATABIND_METADATA).decode("iso-8859-1")
            version = next((line.removeprefix("version=") for line in properties.splitlines()
                            if line.startswith("version=")), "<missing version>")
            versions.append(version)
    if versions != [JACKSON_DATABIND_VERSION]:
        found = ", ".join(versions) or "none"
        raise SystemExit(
            f"Android Jackson record accessor requires exactly one jackson-databind "
            f"{JACKSON_DATABIND_VERSION} dependency (found: {found}). "
            "Review and update tools/android/jackson/JDK14Util$RecordAccessor.java "
            "for the new version before packaging."
        )


def runtime_jars(classpath):
    # LWJGL belongs to the desktop host. The standalone racing server owns
    # Netty, Bouncy Castle and SQLite. Maven supplies only runtime dependencies.
    # Only the desktop host offers the local cartridge archive picker.
    desktop_only = ("lwjgl-", "lwjgl.", "netty-", "bcpkix-", "bcprov-", "bcutil-", "sqlite-jdbc-",
                    "commons-compress-", "commons-codec-", "commons-io-", "xz-")
    for jar in sorted(map(Path, classpath.strip().split(os.pathsep))):
        if jar.suffix == ".jar" and not jar.name.startswith(desktop_only):
            yield jar


def prelinked_classes(archive, mod_id):
    """Keep the verified desktop archive intact. Substitute only the solo app's DEX link target."""
    uploader = "openggf/timeattack/mp/RecordingUploader"
    solo = mod_id == "time-attack" and uploader + ".class" in archive.namelist()
    for name in archive.namelist():
        if not name.endswith(".class"):
            continue
        if solo and (name == uploader + ".class" or name.startswith(uploader + "$")):
            continue
        yield name, archive.read(name)
    if solo:
        with tempfile.TemporaryDirectory() as directory:
            subprocess.run([jdk("javac"), "-proc:none", "--release", "17", "-d", directory,
                            str(HERE / "RecordingUploader.java")], check=True)
            for path in sorted(Path(directory).rglob("*.class")):
                yield path.relative_to(directory).as_posix(), path.read_bytes()


def add_example_mods(output, classes, seen):
    # Retain each validated archive as the bounded asset root and ownership inventory.
    # Only the classes join the engine's API rewrite, record index and DEX compilation.
    catalog = json.loads((classes / BUNDLED_MANIFEST).read_bytes())
    mods = catalog["mods"]
    if not mods:
        raise ValueError("Expected a nonempty example mod catalog")
    # Android starts every built-in mod switched off, including the first-party extras whose
    # bundled.properties switch them on in the desktop editions. The player turns each one on.
    switched_on = [mod["id"] for mod in mods if mod.get("enabledByDefault", True)]
    for mod in mods:
        mod["enabledByDefault"] = False
    if switched_on:
        print(f"Android starts these built-in mods switched off: {', '.join(switched_on)}")
    output.writestr(BUNDLED_MANIFEST, json.dumps(catalog, indent=2) + "\n")
    for mod in mods:
        jar = classes.parent / "bundled" / mod["file"]
        data = jar.read_bytes()
        if len(data) != mod["size"] or hashlib.sha256(data).hexdigest() != mod["sha256"]:
            raise ValueError(f"Bundled mod does not match the build manifest: {jar.name}")
        output.writestr("openggf-bundled/" + jar.name, data)
        with ZipFile(BytesIO(data)) as archive:
            for name, bytecode in prelinked_classes(archive, mod.get("id")):
                if name in seen:
                    raise ValueError(f"Duplicate prelinked class in {jar.name}: {name}")
                output.writestr(name, bytecode)
                seen.add(name)


def library_identity(library, archive):
    for name in archive.namelist():
        if name.startswith("META-INF/maven/") and name.endswith("/pom.properties"):
            properties = dict(line.split("=", 1) for line in archive.read(name).decode("iso-8859-1").splitlines()
                              if "=" in line and not line.startswith("#"))
            if library.stem == f"{properties.get('artifactId')}-{properties.get('version')}":
                return properties["groupId"], properties["artifactId"], properties["version"]
    # ASM publishes an OSGi manifest instead of Maven metadata.
    manifest = archive.read("META-INF/MANIFEST.MF").decode("utf-8") if "META-INF/MANIFEST.MF" in archive.namelist() else ""
    bundle = re.search(r"^Bundle-SymbolicName: ([^;\s]+)", manifest, re.MULTILINE)
    version = re.search(r"^Bundle-Version: (\S+)", manifest, re.MULTILINE)
    if bundle and version and library.stem.endswith("-" + version[1]):
        return bundle[1], library.stem.removesuffix("-" + version[1]), version[1]
    raise SystemExit(f"{library.name} has no Maven identity. Review its licence before packaging it for Android.")


def is_raw_host_catalog_entry(name):
    return name == HOST_CATALOG_INDEX or (name.startswith("i18n/") and name.endswith(".arb"))


def merge(classes, libraries, destination, *, with_example_mods=False):
    seen = set()
    services = defaultdict(dict)
    # Packages built from the engine carry its notices; index what this package actually holds.
    inventory = (classes / LICENCE_ROOT / "LICENSE").is_file()
    has_host_catalog = (classes / HOST_CATALOG_MARKER).is_file()
    if has_host_catalog and not (classes / HOST_CATALOG_COMPACT).is_file():
        raise SystemExit(
            f"Missing packed host catalog {HOST_CATALOG_COMPACT}. "
            "Run Maven exec:exec@pack-host-catalogs (or build via tools/android/build_apk.py) before packaging."
        )
    entries = []

    def add(name, data):
        # A desktop package left in target/classes must never enable Android mods.
        if name == BUNDLED_MANIFEST or name.startswith("openggf-bundled/"):
            return
        if name == ISOLATED_FEED:
            raise ValueError("The isolated code-mod feed must not be packaged. Remove " + name)
        # Distribution Android packages carry the packed catalogs.json, never raw editable ARBs.
        if is_raw_host_catalog_entry(name):
            return
        if name in DESKTOP_ONLY_LICENCES or name == LICENCE_INDEX:
            return
        # javac discovers this desktop mod compiler plugin from its compile classpath.
        # It is not an Android runtime service.
        if name in {"META-INF/services/com.sun.source.util.Plugin",
                    "META-INF/services/jdk.javadoc.doclet.Taglet"}:
            return
        if (name.startswith("com/ibm/icu/dev/tool/")
                or name == "module-info.class" or name.startswith("META-INF/versions/")
                or name.upper() == "META-INF/MANIFEST.MF"
                or (name.startswith("META-INF/") and name.upper().endswith((".SF", ".RSA", ".DSA", ".EC")))):
            return
        if name in {"META-INF/services/com.openggf.platform.gl.GlDriver",
                    "META-INF/services/com.openggf.platform.PlatformHost"}:
            # Android installs the host and EGL driver before the engine starts.
            return
        if name.startswith("META-INF/services/"):
            for line in data.decode("utf-8").splitlines():
                provider = line.partition("#")[0].strip()
                if provider:
                    services[name][provider] = None
        elif name not in seen:
            output.writestr(name, data)
            seen.add(name)

    # Rewrite consumes this temporary archive immediately. Only the final
    # indexed engine JAR needs to pay for compression.
    with ZipFile(destination, "w", ZIP_STORED) as output:
        for path in sorted(classes.rglob("*")):
            if path.is_file():
                add(path.relative_to(classes).as_posix(), path.read_bytes())
        for library in libraries:
            with ZipFile(library) as archive:
                if inventory:
                    group, artifact, version = library_identity(library, archive)
                    if group not in LIBRARY_LICENCES:
                        raise SystemExit(f"Review the licence of {group}:{artifact} and add it to LIBRARY_LICENCES.")
                    entries.append(f"library\t{artifact}\t{version}\t{LIBRARY_LICENCES[group]}")
                for name in archive.namelist():
                    if not name.endswith("/"):
                        add(name, archive.read(name))
        if inventory:
            root = classes / LICENCE_ROOT
            texts = sorted(path.relative_to(root).as_posix() for path in (root / "LICENSES").glob("*")
                           if path.is_file() and LICENCE_ROOT + path.relative_to(root).as_posix()
                           not in DESKTOP_ONLY_LICENCES)
            # NOTICE.md maps each library to its texts in LICENSES/, including their own notices.
            documents = ["NOTICE.md", "LICENSE", *texts, "CREDITS.md"]
            missing = [document for document in documents if not (root / document).is_file()]
            if missing:
                raise SystemExit(f"Missing engine licence texts: {', '.join(missing)}")
            entries += [f"document\t{document}" for document in documents]
            output.writestr(LICENCE_INDEX, "".join(entry + "\n" for entry in entries))
        for name, providers in sorted(services.items()):
            output.writestr(name, "".join(provider + "\n" for provider in providers))
        if with_example_mods:
            add_example_mods(output, classes, seen)


def package_engine(build_dir, *, with_example_mods=False, isolated=False):
    classes = build_dir / "classes"
    if not classes.is_dir():
        raise SystemExit("Compile the engine before packaging.")
    classpath = build_dir / "cp.txt"
    if not classpath.is_file():
        raise SystemExit(f"Generate the runtime classpath at {classpath} with dependency:build-classpath.")
    libraries = list(runtime_jars(classpath.read_text()))
    require_jackson_record_accessor_version(libraries)
    OUTPUT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=OUTPUT) as directory:
        work = Path(directory)
        subprocess.run([jdk("javac"), "-proc:none", "--release", "17", "-cp", str(classes),
                        "-d", str(work / "helper"),
                        str(HERE / "AndroidCompat.java"),
                        str(HERE / "AndroidModCompat.java"),
                        str(HERE / "AndroidScopedValue.java"),
                        str(HERE / "EngineCallerInspectionBootstrap.java")], check=True)
        merge(classes, libraries, work / "merged.jar", with_example_mods=with_example_mods)
        java_source("Rewrite.java", [tool("asm.jar"), tool("asm-commons.jar")], work / "merged.jar",
                    work / "helper", work / "engine.jar")
        (work / "merged.jar").unlink()  # Release the larger input before writing the indexed JAR.
        subprocess.run([jdk("javac"), "-proc:none", "--release", "17", "-cp", str(work / "engine.jar"),
                        "-d", str(work / "jackson"), str(HERE / "jackson/JDK14Util$RecordAccessor.java")],
                       check=True)
        java_source("PackageRecords.java", [tool("asm.jar")], work / "engine.jar",
                    work / "jackson", work / "indexed.jar")
        destination = ISOLATED_JAR if isolated else EXAMPLES_JAR if with_example_mods else JAR
        (work / "indexed.jar").replace(destination)
    print(f"{destination.relative_to(ROOT)}: {destination.stat().st_size:,} bytes")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--build-dir", type=Path, default=ROOT / "target",
                        help="Maven output directory containing classes and cp.txt")
    package_engine(parser.parse_args().build_dir)
