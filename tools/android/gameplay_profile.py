#!/usr/bin/env python3
"""The list of methods Android prepares before play (android/app/gameplay-profile.txt).

refresh: replay starts, titles, the halfpipe and bonus stages, retaining earlier scene coverage.
collect: rebuild it from play. LOG is the output of a run with -XX:+PrintCompilation (for example
         TraceBenchmarkTool --mode full over a zone's trace), or a list dumped from a device's own
         profile. Give an assembled APK, which tells which classes exist.
check:   fail unless an APK carries profiles made for exactly its own code.

Rules cover all methods of a class. A fresh collection groups mostly busy packages.
A refresh retains that coverage and adds newly sampled classes individually. The app
build compiles the rules and stops when many of the named classes are gone.
"""

import argparse
import os
import subprocess
from tempfile import TemporaryDirectory
from collections import defaultdict
from pathlib import Path
import re
import struct
import sys
import zipfile
import zlib

from common import HERE, ROOT, jdk
from package_mod_dex import dex_classes

RULES = ROOT / "android/app/gameplay-profile.txt"
PROFILES = {"assets/art-profile/baseline.prof": b"pro\0" + b"015\0",
            "assets/art-profile/android-10.prof": b"pro\0" + b"010\0"}
PACKAGE_SHARE = 0.6
HOTSPOT = re.compile(rb"([\w$.]+)::\S+ ")
INITIALIZED = re.compile(rb"\[class,init\]\s+\d+ Initializing '([\w$/]+)'")
DEVICE = re.compile(rb"^H?S?P?L([\w$/-]+);->", re.MULTILINE)
SYNTHETIC = "$$ExternalSynthetic"


def busy_classes(logs):
    found = set()
    for log in logs:
        data = Path(log).read_bytes()
        found.update(name.decode().replace(".", "/") for name in HOTSPOT.findall(data))
        found.update(name.decode() for name in INITIALIZED.findall(data))
        found.update(name.decode() for name in DEVICE.findall(data))
    # A lambda's class is numbered by the compiler and belongs to the class around it.
    return {name.split(SYNTHETIC)[0].split("$$Lambda")[0] for name in found}


def dex_files(apk):
    with zipfile.ZipFile(apk) as archive:
        names = [name for name in archive.namelist() if re.fullmatch(r"classes\d*\.dex", name)]
        names.sort(key=lambda name: int(name[7:-4] or 1))
        return [archive.read(name) for name in names]


def rules(busy, classes, package_share=PACKAGE_SHARE):
    """Package rules where most classes are busy, class rules for the rest."""
    packages = defaultdict(set)
    synthetic_parents = {name.split(SYNTHETIC)[0] for name in classes if SYNTHETIC in name}
    for name in classes:
        if SYNTHETIC not in name:
            packages[name.rpartition("/")[0]].add(name)
    for package, members in sorted(packages.items()):
        used = members & busy
        if not used:
            continue
        if package.startswith("com/openggf/") and len(members) >= 4 and len(used) >= package_share * len(members):
            yield f"HSPL{package}/*;->**(**)**"
            continue
        for name in sorted(used):
            yield f"HSPL{name};->**(**)**"
            if name in synthetic_parents:
                yield f"HSPL{name}{SYNTHETIC}*;->**(**)**"


def covered_classes(lines, classes):
    """Expand the three rule forms written by rules(), without crossing package boundaries."""
    selectors = {line[4:line.index(";")] for line in lines if line.startswith("HSPL") and line.endswith(";->**(**)**")}
    return {name for name in classes if name in selectors
            or name.rpartition("/")[0] + "/*" in selectors
            or (SYNTHETIC in name and name.split(SYNTHETIC)[0] + SYNTHETIC + "*" in selectors)}


def missing_classes(busy, classes, lines):
    # D8 emits numbered lambda classes absent from HotSpot's logs.
    required = busy & classes
    required.update(name for name in classes if SYNTHETIC in name and name.split(SYNTHETIC)[0] in required)
    return sorted(required - covered_classes(lines, classes))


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


def scenes():
    """The four games' opening levels and the extra paths in the slow-tablet reports."""
    for game, first in (("s1", "ghz"), ("s2", "ehz"), ("s3k", "aiz"), ("scd", "R11A")):
        for mode in ("LEVEL", "TITLE_SCREEN", "SPECIAL_STAGE"):
            yield game, mode, first, 1, ""
        if game in ("s2", "s3k"):
            yield game, "LEVEL_SELECT", first, 1, ""
        if game in ("s1", "scd"):
            yield game, "LEVEL", first, 1, "next"
    yield "s2", "OPTIONS", "ehz", 1, ""
    for kind in ("SLOT_MACHINE", "GUMBALL", "GLOWING_SPHERE"):
        yield "s3k", "BONUS_STAGE", "aiz", 1, kind
    for game, zone, act in (("s1", "lz", 2), ("s1", "sbz", 3), ("s2", "cpz", 2),
                            ("s3k", "fbz", 1), ("s3k", "soz", 2), ("s3k", "aiz", 2)):
        yield game, "LEVEL", zone, act, ""
    for zone in ("R61C", "R62C", "R71A", "R33D"):
        yield "scd", "LEVEL", zone, 1, ""


def sample():
    sys.path.insert(0, str(ROOT / "tools/testing"))
    from maven_queue import build_headless_env, wrap_with_agent_run
    from rom_inputs import rom_args

    flags = rom_args(ROOT)
    props = dict(flag[2:].split("=", 1) for flag in flags)
    try:
        games = {game: props[key] for game, key in [("s1", "sonic1.rom.path"), ("s2", "sonic2.rom.path"),
                                                     ("s3k", "s3k.rom.path"), ("scd", "soniccd.disc.path")]}
    except KeyError as missing:
        raise SystemExit(f"Profile collection needs the verified game for {missing.args[0]}") from missing

    env = build_headless_env(os.environ)
    env.update(ALSOFT_DRIVERS="null", PULSE_SERVER="/dev/null", OPENGGF_DISCORD_PRESENCE="off", LP_NUM_THREADS="1")
    cp = ROOT / "target/profile-classpath.txt"
    subprocess.run([sys.executable, "tools/testing/maven_queue.py", "--cores", "4", "--mem", "4G", "-Dmse=off",
                    "compile", "dependency:build-classpath", f"-Dmdep.outputFile={cp}"], cwd=ROOT, env=env, check=True)
    with TemporaryDirectory(dir=ROOT / "target", prefix="profile-") as scratch:
        out = Path(scratch)
        classpath = os.pathsep.join([scratch, str(ROOT / "target/classes"), cp.read_text().strip()])
        compile_scene = [jdk("javac"), "-proc:none", "-cp", classpath, "-d", scratch, str(HERE / "GameplayProfileScenes.java")]
        subprocess.run(wrap_with_agent_run(compile_scene, cores=2, mem="512M", est="5s"), cwd=ROOT, env=env, check=True)
        logging = out / "logging.properties"
        logging.write_text("handlers=java.util.logging.ConsoleHandler\n.level=SEVERE\n")
        busy = set()
        for game, mode, zone, act, kind in scenes():
            print("Sampling", game, zone, act, kind or mode, flush=True)
            log = out / "compilations.log"
            command = [jdk("java"), "-Xms128m", "-Xmx1g", "--enable-native-access=ALL-UNNAMED",
                       "-Djava.awt.headless=true", "-Dopenggf.headless.gl=surfaceless-egl", "-Dopenggf.discord.presence=off",
                       f"-Djava.io.tmpdir={scratch}", f"-Duser.home={scratch}", "-Xbatch", "-XX:TieredStopAtLevel=1",
                       f"-Djava.util.logging.config.file={logging}", "-Xlog:class+init=info:stdout",
                       "-XX:CompileThresholdScaling=0.05", "-XX:+PrintCompilation", *flags,
                       "-cp", classpath, "com.openggf.tools.GameplayProfileScenes", game, mode, games[game], zone, str(act), kind]
            estimate = "20s" if game == "scd" else "8s"
            with log.open("wb") as output:
                subprocess.run(wrap_with_agent_run(command, cores=2, mem="700M", est=estimate),
                               cwd=ROOT, env=env, stdout=output, check=True)
            found = {name for name in busy_classes([log]) if name.startswith("com/openggf/")}
            if not found:
                raise SystemExit(f"No engine samples from {game} {kind or mode}")
            busy.update(found)
        hits = ROOT / "target/gameplay-hits.txt"
        hits.write_text("".join(f"HSPL{name};->**(**)**\n" for name in sorted(busy)))
        return busy


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    collect = commands.add_parser("collect")
    collect.add_argument("--apk", type=Path, required=True)
    collect.add_argument("--output", type=Path, default=RULES)
    collect.add_argument("logs", type=Path, nargs="+")
    refresh = commands.add_parser("refresh")
    refresh.add_argument("--apk", type=Path, required=True)
    refresh.add_argument("--output", type=Path, default=RULES)
    refresh.add_argument("--verify-only", action="store_true", help="Sample again and reject missing classes without writing")
    check_apk = commands.add_parser("check")
    check_apk.add_argument("apk", type=Path)
    check_apk.add_argument("--samples", type=Path, nargs="+", help="Check source rules against existing compilation logs")
    args = parser.parse_args()
    if args.command == "check":
        problems = check(args.apk)
        if args.samples:
            classes = {name.replace(".", "/") for dex in dex_files(args.apk) for name in dex_classes(dex)}
            problems.extend(f"missing gameplay rule for {name}" for name in missing_classes(
                busy_classes(args.samples), classes, RULES.read_text().splitlines()))
        for problem in problems:
            print(f"error: {problem}", file=sys.stderr)
        return 1 if problems else 0
    classes = {name.replace(".", "/") for dex in dex_files(args.apk) for name in dex_classes(dex)}
    if args.command == "refresh":
        previous = RULES.read_text().splitlines()
        busy = sample()
        if not busy & classes:
            raise SystemExit("No sampled engine classes in the APK. Check the candidate build.")
        missing = missing_classes(busy, classes, previous)
        print(f"{len(busy & classes)} sampled engine classes in DEX, "
              f"{len(missing)} missing (including synthetic classes) from {RULES}")
        if args.verify_only:
            for name in missing:
                print(f"error: missing gameplay rule for {name}", file=sys.stderr)
            return int(bool(missing))
        # Retain earlier trace runs, dropping classes that have left the APK.
        busy |= covered_classes(previous, classes)
    else:
        busy = busy_classes(args.logs)
    # Preserve earlier package coverage, without promoting a whole package
    # because a few of its classes initialized during startup.
    lines = list(rules(busy, classes, 1.0 if args.command == "refresh" else PACKAGE_SHARE))
    omitted = missing_classes(busy, classes, lines)
    if omitted:
        raise SystemExit(f"Generated rules missed {len(omitted)} classes, starting with {omitted[0]}")
    args.output.write_text("# Written by tools/android/gameplay_profile.py.\n" + "\n".join(lines) + "\n")
    print(f"{args.output}: {len(lines)} rules")
    return 0


if __name__ == "__main__":
    sys.exit(main())
