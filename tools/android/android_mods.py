#!/usr/bin/env python3
"""The built-in mods of the Android mod builds, and a check that an APK carries exactly them.

The local example build carries every mod in the pom's all-builtin-mods profile. So does the
signed release until marketplace.properties holds the marketplace's address. From then on it carries
the mods every desktop download carries (openggf.bundled.mods in pom.xml), because players can
get the others back from the marketplace. Both leave out the projects named in
android-mods-excluded.json, each with the reason it cannot run on Android. Run
`python3 tools/android/android_mods.py --apk PATH` to compare a release APK's bundled-mod
manifest and archives with its list, and add --examples for a local example build.
"""

import argparse
import hashlib
import json
from pathlib import Path
import re
import sys
from xml.etree import ElementTree
from zipfile import ZipFile

from common import ROOT

sys.path.insert(0, str(ROOT / "tools/modding/marketplace"))
import settings as market_settings  # noqa: E402

BUNDLED_MANIFEST = "META-INF/openggf/bundled-mods.json"
EXCLUSIONS = "tools/android/android-mods-excluded.json"
MARKET = "src/main/resources/META-INF/openggf/marketplace.properties"
POM_NAMESPACE = {"m": "http://maven.apache.org/POM/4.0.0"}


def listed_projects(text):
    return [entry.strip() for entry in (text or "").split(",") if entry.strip()]


def core_projects(root=ROOT):
    """The project directories every download carries, in pom order."""
    pom = ElementTree.parse(root / "pom.xml")
    projects = listed_projects(pom.findtext("m:properties/m:openggf.bundled.mods", namespaces=POM_NAMESPACE))
    if not projects:
        raise SystemExit("pom.xml does not list the bundled mods in openggf.bundled.mods.")
    return projects


def all_mods_projects(root=ROOT):
    """The project directories of the all-builtin-mods profile, in pom order."""
    pom = ElementTree.parse(root / "pom.xml")
    for profile in pom.getroot().iterfind("m:profiles/m:profile", POM_NAMESPACE):
        if profile.findtext("m:id", namespaces=POM_NAMESPACE) == "all-builtin-mods":
            projects = listed_projects(
                profile.findtext("m:properties/m:openggf.bundled.mods", namespaces=POM_NAMESPACE))
            if projects:
                return projects
    raise SystemExit("pom.xml has no all-builtin-mods profile listing the bundled mods.")


def market_is_open(root=ROOT):
    """Whether this build knows where players can get the mods it leaves out."""
    return market(root)["open"]


def market(root=ROOT):
    """The marketplace settings, from the parser which android/app/build.gradle uses too."""
    try:
        return market_settings.load(root / MARKET)
    except ValueError as problem:
        raise SystemExit(f"{MARKET}: {problem}") from None


def market_failures(apk, settings):
    """An APK which leaves out mods must itself hold the address and every key to get them back with."""
    if not settings["open"]:
        return []
    with ZipFile(apk) as archive:
        code = b"".join(archive.read(name) for name in archive.namelist() if re.fullmatch(r"classes\d*\.dex", name))
    wanted = [settings["url"], *settings["listKeys"].split(","), *settings["codeKeys"].split(",")]
    return [f"the app does not hold the marketplace setting {value}" for value in wanted if value.encode() not in code]


def excluded_projects(root=ROOT, path=None):
    """Projects left out of the Android builds, mapped to the reason they cannot run there."""
    data = json.loads((path or root / EXCLUSIONS).read_text(encoding="utf-8"))
    excluded = data["excluded"]
    for project, reason in excluded.items():
        if not isinstance(reason, str) or not reason.strip():
            raise SystemExit(f"Give the reason {project} is left out of the Android builds.")
    return excluded


def android_projects(root=ROOT, *, examples=False):
    """The mods of the signed release, or with examples=True those of the local example build."""
    every = all_mods_projects(root)
    excluded = excluded_projects(root)
    unknown = sorted(set(excluded) - set(every))
    if unknown:
        raise SystemExit(f"Android exclusions name projects outside the all-mods list: {', '.join(unknown)}")
    projects = core_projects(root) if market_is_open(root) and not examples else every
    return [project for project in projects if project not in excluded]


def mod_id(project, root=ROOT):
    descriptor = root / project / "src/main/resources/META-INF/openggf-mod.yaml"
    found = re.search(r"^id: (\S+)$", descriptor.read_text(encoding="utf-8"), re.MULTILINE)
    if not found:
        raise SystemExit(f"Could not read the mod ID from {descriptor}")
    return found[1]


def apk_failures(apk, expected_ids):
    """Differences between an APK's bundled mods and the expected IDs; empty when they match."""
    failures = []
    with ZipFile(apk) as archive:
        names = set(archive.namelist())
        if BUNDLED_MANIFEST not in names:
            return [f"{apk} has no bundled mod manifest {BUNDLED_MANIFEST}"]
        manifest = json.loads(archive.read(BUNDLED_MANIFEST))
        listed = {}
        for mod in manifest.get("mods", []):
            entry = "openggf-bundled/" + mod["file"]
            if entry not in names:
                failures.append(f"{mod['id']}: {entry} is missing")
                continue
            data = archive.read(entry)
            if len(data) != mod["size"] or hashlib.sha256(data).hexdigest() != mod["sha256"]:
                failures.append(f"{mod['id']}: {entry} does not match its pinned size and SHA-256")
            if mod.get("enabledByDefault", True):
                failures.append(f"{mod['id']} starts switched on")
            listed[entry] = mod["id"]
        extra = sorted(name for name in names
                       if name.startswith("openggf-bundled/") and not name.endswith("/") and name not in listed)
        if extra:
            failures.append(f"archives missing from the manifest: {', '.join(extra)}")
        wads = sorted(name for name in names if name.lower().endswith(".wad"))
        if wads:
            failures.append(f"WAD files in the package: {', '.join(wads)}")
        raw_catalogs = sorted(name for name in names
                              if name == "i18n/catalogs.list"
                              or (name.startswith("i18n/") and name.endswith(".arb")))
        if raw_catalogs:
            failures.append(f"raw host i18n catalogs in the package (ship i18n/catalogs.json instead): "
                            f"{', '.join(raw_catalogs[:5])}")
        if "i18n/openggf-host-catalog.list" in names and "i18n/catalogs.json" not in names:
            failures.append("host catalog marker present without packed i18n/catalogs.json")
    actual = sorted(listed.values())
    if actual != sorted(expected_ids):
        failures.append(f"mod IDs differ from the Android list: missing "
                        f"{sorted(set(expected_ids) - set(actual))}, unexpected {sorted(set(actual) - set(expected_ids))}")
    return failures


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--apk", type=Path, help="assembled APK to compare with the Android mod list")
    parser.add_argument("--examples", action="store_true",
                        help="use the local example build's list instead of the signed release's")
    args = parser.parse_args()
    projects = android_projects(examples=args.examples)
    expected = [mod_id(project) for project in projects]
    if args.apk is None:
        print("\n".join(projects))
        return
    failures = apk_failures(args.apk, expected) + ([] if args.examples else market_failures(args.apk, market()))
    if failures:
        print("\n".join(failures), file=sys.stderr)
        raise SystemExit(1)
    excluded = excluded_projects()
    print(f"{args.apk.name} carries the {len(expected)} Android built-in mods: {', '.join(sorted(expected))}")
    for project, reason in excluded.items() if args.examples else ():
        print(f"left out: {project}: {reason}")


if __name__ == "__main__":
    main()
