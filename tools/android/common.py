"""Shared paths and verified Maven downloads for the Android build tools."""

import hashlib
import os
import re
from pathlib import Path
import subprocess
import tempfile
import urllib.request

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
OUTPUT = ROOT / "target/android"
JAR = OUTPUT / "openggf-engine-android.jar"
CENTRAL = "https://repo.maven.apache.org/maven2/"
TOOLS = {
    "asm.jar": (CENTRAL + "org/ow2/asm/asm/9.9.1/asm-9.9.1.jar",
                "6f3828a215c920059a5efa2fb55c233d6c54ec5cadca99ce1b1bdd10077c7ddd"),
    "asm-commons.jar": (CENTRAL + "org/ow2/asm/asm-commons/9.9.1/asm-commons-9.9.1.jar",
                        "c2319e014ce7199f2b7f7d56d6bb991863168c3f4b6cd6c9f542a4937ef7ef88"),
    "animal-sniffer.jar": (CENTRAL + "org/codehaus/mojo/animal-sniffer/1.29.2/animal-sniffer-1.29.2.jar",
                           "1f8bca194a5de60a481a851018e23ad258c75ae7b4a288fb2bfbd06207daedb1"),
    "api29.signature": (CENTRAL + "com/toasttab/android/gummy-bears-api-29/0.16.0/gummy-bears-api-29-0.16.0.signature",
                        "99f4919c3bfd54cd1b5f867c26bd1c7ab23eb42cb0134fcc69f03cd1bb9f29fc"),
    "api34.signature": (CENTRAL + "com/toasttab/android/gummy-bears-api-34/0.16.0/gummy-bears-api-34-0.16.0.signature",
                        "3be54231b1b5ec074ccf965f3d6a3ee2332f1b9dcd16674dd37f22d9a3043789"),
    "r8.jar": ("https://dl.google.com/dl/android/maven2/com/android/tools/r8/9.5.34/r8-9.5.34.jar",
               "4707833a0187bc2715a0f7da0193954a27e411bfdf2f4ebdd320d35fdb630a35"),
}


def tool(name):
    url, expected = TOOLS[name]
    path = Path(os.environ.get("XDG_CACHE_HOME") or Path.home() / ".cache") / "openggf/android" / name
    if path.is_file() and hashlib.sha256(path.read_bytes()).hexdigest() == expected:
        return path
    with urllib.request.urlopen(url, timeout=60) as response:
        data = response.read()
    if hashlib.sha256(data).hexdigest() != expected:
        raise ValueError(f"SHA-256 mismatch for {url}")
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = tempfile.NamedTemporaryFile(dir=path.parent, delete=False)
    download = Path(temporary.name)
    try:
        with temporary:
            temporary.write(data)
        download.replace(path)
    finally:
        download.unlink(missing_ok=True)
    return path


def jdk(command):
    java_home = os.environ.get("JAVA_HOME")
    return str(Path(java_home) / "bin" / command) if java_home else command


def java_source(source, classpath, *args):
    subprocess.run([jdk("java"), "-cp", os.pathsep.join(map(str, classpath)),
                    str(HERE / source), *map(str, args)], check=True)


def app_min_sdk():
    gradle = (ROOT / "android/app/build.gradle").read_text()
    match = re.search(r"^\s*minSdk\s+(\d+)\s*$", gradle, re.MULTILINE)
    if match is None:
        raise ValueError("Expected a numeric minSdk in android/app/build.gradle")
    return int(match[1])
