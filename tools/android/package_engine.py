#!/usr/bin/env python3
"""Run python3 tools/android/package_engine.py after Maven compile and
dependency:build-classpath -Dmdep.outputFile=target/cp.txt. Uses JDK 25
and writes target/android/openggf-engine-android.jar.
"""

from collections import defaultdict
import os
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZIP_DEFLATED, ZipFile

from common import HERE, JAR, OUTPUT, ROOT, java_source, jdk, tool


JACKSON_DATABIND_VERSION = "2.22.4"
JACKSON_DATABIND_METADATA = "META-INF/maven/com.fasterxml.jackson.core/jackson-databind/pom.properties"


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
    for entry in classpath.strip().split(os.pathsep):
        jar = Path(entry)
        if jar.suffix == ".jar" and not jar.name.startswith(("lwjgl-", "lwjgl.")):
            # The default build-classpath goal also emits test dependencies.
            if jar.name.startswith(("junit-", "opentest4j-", "apiguardian-", "archunit-",
                                    "slf4j-", "mockito-", "byte-buddy-", "objenesis-",
                                    "netty-", "bcpkix-", "bcprov-", "bcutil-", "sqlite-jdbc-")):
                continue
            yield jar


def merge(classes, libraries, destination):
    seen = set()
    services = defaultdict(dict)

    def add(name, data):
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

    with ZipFile(destination, "w", ZIP_DEFLATED) as output:
        for path in sorted(classes.rglob("*")):
            if path.is_file():
                add(path.relative_to(classes).as_posix(), path.read_bytes())
        for library in libraries:
            with ZipFile(library) as archive:
                for name in archive.namelist():
                    if not name.endswith("/"):
                        add(name, archive.read(name))
        for name, providers in sorted(services.items()):
            output.writestr(name, "".join(provider + "\n" for provider in providers))


def package_engine(build_dir):
    classes = build_dir / "classes"
    if not classes.is_dir():
        raise SystemExit("Compile the engine before packaging.")
    libraries = list(runtime_jars((build_dir / "cp.txt").read_text()))
    require_jackson_record_accessor_version(libraries)
    OUTPUT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=OUTPUT) as directory:
        work = Path(directory)
        subprocess.run([jdk("javac"), "--release", "17", "-d", str(work / "helper"),
                        str(HERE / "AndroidCompat.java"),
                        str(HERE / "EngineCallerInspectionBootstrap.java")], check=True)
        merge(classes, libraries, work / "merged.jar")
        java_source("Rewrite.java", [tool("asm.jar")], work / "merged.jar",
                    work / "helper", work / "engine.jar")
        subprocess.run([jdk("javac"), "-proc:none", "--release", "17", "-cp", str(work / "engine.jar"),
                        "-d", str(work / "jackson"), str(HERE / "jackson/JDK14Util$RecordAccessor.java")],
                       check=True)
        java_source("PackageRecords.java", [tool("asm.jar")], work / "engine.jar",
                    work / "jackson", work / "indexed.jar")
        (work / "indexed.jar").replace(JAR)
    print(f"{JAR.relative_to(ROOT)}: {JAR.stat().st_size:,} bytes")


if __name__ == "__main__":
    package_engine(ROOT / "target")
