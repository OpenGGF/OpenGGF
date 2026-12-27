#!/usr/bin/env python3
"""The list of methods Android prepares before play (android/app/gameplay-profile.txt).

collect: rebuild it from play. LOG is the output of a run with -XX:+PrintCompilation (for example
         TraceBenchmarkTool --mode full over a zone's trace), or a list dumped from a device's own
         profile. Give an assembled APK, which tells which classes exist.
check:   fail unless an APK carries profiles made for exactly its own code.

Rules name whole classes, and a whole package once most of it is busy, so renaming a method or
adding an object next to the others needs no new collection. The app build compiles the rules and
stops when many of the named classes are gone.
"""

import argparse
from collections import defaultdict
from pathlib import Path
import re
import struct
import sys
import zipfile
import zlib

from common import ROOT
from package_mod_dex import dex_classes

RULES = ROOT / "android/app/gameplay-profile.txt"
PROFILES = {"assets/art-profile/baseline.prof": b"pro\0" + b"015\0",
            "assets/art-profile/android-10.prof": b"pro\0" + b"010\0"}
PACKAGE_SHARE = 0.6
HOTSPOT = re.compile(rb"([\w$.]+)::\S+ ")
DEVICE = re.compile(rb"^H?S?P?L([\w$/-]+);->", re.MULTILINE)
SYNTHETIC = "$$ExternalSynthetic"


def busy_classes(logs):
    found = set()
    for log in logs:
        data = Path(log).read_bytes()
        found.update(name.decode().replace(".", "/") for name in HOTSPOT.findall(data))
        found.update(name.decode() for name in DEVICE.findall(data))
    # A lambda's class is numbered by the compiler and belongs to the class around it.
    return {name.split(SYNTHETIC)[0].split("$$Lambda")[0] for name in found}


def dex_files(apk):
    with zipfile.ZipFile(apk) as archive:
        names = [name for name in archive.namelist() if re.fullmatch(r"classes\d*\.dex", name)]
        names.sort(key=lambda name: int(name[7:-4] or 1))
        return [archive.read(name) for name in names]


def rules(busy, classes):
    """Package rules where most classes are busy, class rules for the rest."""
    packages = defaultdict(set)
    for name in classes:
        if SYNTHETIC not in name:
            packages[name.rpartition("/")[0]].add(name)
    for package, members in sorted(packages.items()):
        used = members & busy
        if not used:
            continue
        if package.startswith("com/openggf/") and len(members) >= 4 and len(used) >= PACKAGE_SHARE * len(members):
            yield f"HSPL{package}/*;->**(**)**"
            continue
        for name in sorted(used):
            yield f"HSPL{name};->**(**)**"
            if any(other.startswith(name + SYNTHETIC) for other in classes):
                yield f"HSPL{name}{SYNTHETIC}*;->**(**)**"


def profile_dexes(profile, magic):
    """Checksum and name of each DEX file a compiled profile was made for."""
    if not profile.startswith(magic):
        raise ValueError("not a profile for the expected Android version")
    if magic.endswith(b"015\0"):
        _, start, stored, full = struct.unpack_from("<4I", profile, 12)
        section = profile[start:start + stored]
        section = zlib.decompress(section) if full else section
        at = 2
        for _ in range(struct.unpack_from("<H", section)[0]):
            checksum, _, _, size = struct.unpack_from("<3IH", section, at)
            yield checksum, section[at + 14:at + 14 + size].decode()
            at += 14 + size
        return
    count, full, stored = struct.unpack_from("<B2I", profile, 8)
    body = zlib.decompress(profile[17:17 + stored])
    at = 0
    for _ in range(count):
        size, _, _, checksum, _ = struct.unpack_from("<2H3I", body, at)
        yield checksum, body[at + 16:at + 16 + size].decode()
        at += 16 + size


def check(apk):
    """Problems with an APK's gameplay profiles."""
    expected = {"classes.dex" if index == 0 else f"classes{index + 1}.dex": zlib.crc32(dex)
                for index, dex in enumerate(dex_files(apk))}
    problems = []
    with zipfile.ZipFile(apk) as archive:
        for name, magic in PROFILES.items():
            try:
                info = archive.getinfo(name)
            except KeyError:
                problems.append(f"{name} is missing")
                continue
            if info.compress_type != zipfile.ZIP_STORED:
                problems.append(f"{name} is compressed")
            try:
                found = {key.rpartition("!")[2]: checksum for checksum, key in profile_dexes(archive.read(info), magic)}
            except (ValueError, struct.error, zlib.error) as failure:
                problems.append(f"{name} cannot be read: {failure}")
                continue
            # Android names the first file after the APK alone.
            found = {"classes.dex" if key == "base.apk" else key: value for key, value in found.items()}
            stale = sorted(key for key, value in found.items() if expected.get(key) != value)
            if stale or not found:
                problems.append(f"{name} was not made for this APK's {', '.join(stale) or 'code'}")
    return problems


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    collect = commands.add_parser("collect")
    collect.add_argument("--apk", type=Path, required=True)
    collect.add_argument("--output", type=Path, default=RULES)
    collect.add_argument("logs", type=Path, nargs="+")
    commands.add_parser("check").add_argument("apk", type=Path)
    args = parser.parse_args()
    if args.command == "check":
        problems = check(args.apk)
        for problem in problems:
            print(f"error: {problem}", file=sys.stderr)
        return 1 if problems else 0
    classes = {name.replace(".", "/") for dex in dex_files(args.apk) for name in dex_classes(dex)}
    lines = list(rules(busy_classes(args.logs), classes))
    args.output.write_text("# Written by tools/android/gameplay_profile.py collect.\n" + "\n".join(lines) + "\n")
    print(f"{args.output}: {len(lines)} rules")
    return 0


if __name__ == "__main__":
    sys.exit(main())
