#!/usr/bin/env python3
"""Make OpenGGF-mods.zip, every mod the marketplace offers in one file for players without a connection.

    python3 tools/modding/marketplace/offline.py --output target/OpenGGF-mods.zip

The release workflow attaches it to each release while the checked-in marketplace settings are filled in.
It downloads the live list and packages, checks every signature and hash, and holds no secrets.
Mods > Discover > Import reads the file. With empty settings this makes nothing.

It must hold every mod in mods.json except those with "heldBack", plus only those approved creator IDs
still offered. A creator can withdraw at any time. Each listed version must be current or newer.
Publish changed mods before the release. Remove retired OpenGGF mods from mods.json and the pom too.

    python3 tools/modding/marketplace/offline.py --check OpenGGF-mods.zip --engine 0.8.20261227

checks a finished file in the same way, as the release does right before publishing it.
"""
import argparse
import json
from pathlib import Path
import re
import sys
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

sys.path.insert(0, str(Path(__file__).parent))
import settings  # noqa: E402
import market  # noqa: E402


# What the game reads at most, from ModCatalogue and ModShelf: one file too large and it refuses all of them.
LIMIT = 256 << 20
LIMITS = {market.INDEX: 2 << 20, market.SIGNATURE: 64, "packages": 32 << 20, "previews": 24 << 10}


def limit(name):
    found = LIMITS.get(name) or LIMITS.get(name.partition("/")[0])
    market.require(found, f"There are files which are not in the list: {name}")
    return found


def require_size(name, size):
    market.require(size <= limit(name), f"{name} is larger than the {limit(name)} bytes which the game accepts.")


def inventory():
    """Every mod the marketplace must have: its version in this checkout, and the platforms it does not run on."""
    import build
    projects, data = build.settings()
    mods = {}
    for project in projects:
        name = build.mod_id(project)
        text = (build.ROOT / project / "src/main/resources/META-INF/openggf-mod.yaml").read_text(encoding="utf-8")
        mods[name] = (re.search(r"^version: (\S+)$", text, re.MULTILINE)[1], set(data["mods"][name].get("unavailable", {})))
    return mods


def held_back():
    """The mods which must not be in the marketplace yet, with the reasons."""
    import build
    return build.settings()[1]["heldBack"]


def creators():
    import build
    return build.creators(build.settings()[1])


def check(files, pins, engine=None):
    """All of it is signed by our keys, nothing is missing or extra, and this engine can run it. Returns the list."""
    index = market.verify(files, pins["listKeys"].split(","), pins["codeKeys"].split(","))
    names = {market.INDEX, market.SIGNATURE}
    listed = {}
    for release, official in zip(index["releases"], index["official"], strict=True):
        names |= {f"packages/{release['sha256']}.jar", f"previews/{official['cover']['sha256']}.png"}
        market.require(release["id"] not in listed, f"{release['id']} is listed twice.")
        listed[release["id"]] = release, official
    market.require(set(files) == names, "There are files which are not in the list: " + ", ".join(sorted(set(files) - names)))
    market.require(market.expiry(index) > market.now(), "The list has expired. Renew it first.")
    for name, reason in held_back().items():
        market.require(name not in listed, f"{name} must not be in the marketplace yet. {reason}")
    expected = inventory()
    # The signed list cannot be trimmed. A new ID needs a checkout which knows it.
    for name, mod in creators().items():
        if name in listed:
            market.require(listed[name][1]["whatsNew"] == "Player-made by " + mod["credit"],
                           f"{name}: signed creator credit differs from the approved owner.")
            expected[name] = mod["version"], set(mod.get("unavailable", {}))
    market.require(set(listed) == set(expected), "The marketplace and this checkout name different mods: "
                  + ", ".join(sorted(set(listed) ^ set(expected))))
    for name, (version, unavailable) in expected.items():
        release, official = listed[name]
        market.require(market.number(release["version"]) >= market.number(version),
                      f"The marketplace has {name} {release['version']}, and this checkout {version}. "
                      "Publish it in the marketplace first.")
        market.require(set(official["unavailable"]) == unavailable,
                       f"{name}: the marketplace and this checkout differ on where it runs.")
        market.require(engine is None or market.number(official["minimumEngine"]) <= market.number(engine),
                      f"{name} needs OpenGGF {official['minimumEngine']}.")
    return index


def check_file(path, pins, engine=None):
    market.require(path.stat().st_size <= LIMIT, f"{path.name} is larger than the {LIMIT >> 20} MiB which Import accepts.")
    with ZipFile(path) as archive:
        names = archive.namelist()
        market.require(len(set(names)) == len(names), f"{path.name} holds a name twice.")
        for entry in archive.infolist():  # Before anything is unpacked. zipfile reads no more than this size.
            require_size(entry.filename, entry.file_size)
        return check({name: archive.read(name) for name in names}, pins, engine)


def collect(pins):
    """The files of the live list by name, all verified."""
    files = {name: market.fetch(pins, name, limit(name)) for name in (market.INDEX, market.SIGNATURE)}
    require_size(market.INDEX, len(files[market.INDEX]))
    list_keys, code_keys = pins["listKeys"].split(","), pins["codeKeys"].split(",")
    market.require(market.signed(list_keys, files[market.INDEX], files[market.SIGNATURE]), "No list key signed the live list.")
    index = json.loads(files[market.INDEX])
    for release, official in zip(index["releases"], index["official"], strict=True):
        for name, item in ((f"previews/{official['cover']['sha256']}.png", official["cover"]),
                           (f"packages/{release['sha256']}.jar", release)):
            require_size(name, item["size"])
            files[name] = market.fetch(pins, name, item["size"])
    return files


def write(files, output):
    with ZipFile(output, "x", ZIP_DEFLATED) as archive:
        for name, data in files.items():
            archive.writestr(ZipInfo(name, (1980, 1, 1, 0, 0, 0)), data, ZIP_DEFLATED)


def main(arguments=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    action = parser.add_mutually_exclusive_group(required=True)
    action.add_argument("--output", type=Path, help="the file to make")
    action.add_argument("--check", type=Path, help="the file to check")
    parser.add_argument("--engine", help="with --check: the version of the game it goes with")
    args = parser.parse_args(arguments)
    pins = settings.load()
    if not pins["open"]:
        print("The marketplace settings are empty, so there is no such file.")
        return
    if args.output:
        files = collect(pins)
        check(files, pins)
        write(files, args.output)
    path = args.output or args.check
    index = check_file(path, pins, args.engine)
    print(f"{path}: {len(index['releases'])} mods of revision {index['revision']}, "
          f"{path.stat().st_size / 1e6:.1f} MB")


if __name__ == "__main__":
    try:
        main()
    except (market.Stop, ValueError) as problem:
        sys.exit(f"Stopped: {problem}")
