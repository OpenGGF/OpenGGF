#!/usr/bin/env python3
"""The built-in mods of the Android mod builds, and a check that an APK carries exactly them.

The Android list is the desktop all-mods edition's list (the pom's all-builtin-mods profile)
minus the projects named in android-mods-excluded.json, each with the reason it cannot run on
Android. Run `python3 tools/android/android_mods.py --apk PATH` to compare an assembled APK's
bundled-mod manifest and archives with that list.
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

BUNDLED_MANIFEST = "META-INF/openggf/bundled-mods.json"
EXCLUSIONS = "tools/android/android-mods-excluded.json"
POM_NAMESPACE = {"m": "http://maven.apache.org/POM/4.0.0"}


def all_mods_projects(root=ROOT):
    """The project directories of the all-builtin-mods profile, in pom order."""
    pom = ElementTree.parse(root / "pom.xml")
    for profile in pom.getroot().iterfind("m:profiles/m:profile", POM_NAMESPACE):
        if profile.findtext("m:id", namespaces=POM_NAMESPACE) == "all-builtin-mods":
            listed = profile.findtext("m:properties/m:openggf.bundled.mods", namespaces=POM_NAMESPACE) or ""
            projects = [entry.strip() for entry in listed.split(",") if entry.strip()]
            if projects:
                return projects
    raise SystemExit("pom.xml has no all-builtin-mods profile listing the bundled mods.")


def excluded_projects(root=ROOT, path=None):
    """Projects left out of the Android builds, mapped to the reason they cannot run there."""
    data = json.loads((path or root / EXCLUSIONS).read_text(encoding="utf-8"))
    excluded = data["excluded"]
    for project, reason in excluded.items():
        if not isinstance(reason, str) or not reason.strip():
            raise SystemExit(f"Give the reason {project} is left out of the Android builds.")
    return excluded


def android_projects(root=ROOT):
    projects = all_mods_projects(root)
    excluded = excluded_projects(root)
    unknown = sorted(set(excluded) - set(projects))
    if unknown:
        raise SystemExit(f"Android exclusions name projects outside the all-mods list: {', '.join(unknown)}")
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
        failures.append(f"mod IDs differ from the Android all-mods list: missing "
                        f"{sorted(set(expected_ids) - set(actual))}, unexpected {sorted(set(actual) - set(expected_ids))}")
    return failures


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--apk", type=Path, help="assembled APK to compare with the Android mod list")
    args = parser.parse_args()
    projects = android_projects()
    expected = [mod_id(project) for project in projects]
    if args.apk is None:
        print("\n".join(projects))
        return
    failures = apk_failures(args.apk, expected)
    if failures:
        print("\n".join(failures), file=sys.stderr)
        raise SystemExit(1)
    excluded = excluded_projects()
    print(f"{args.apk.name} carries the {len(expected)} Android built-in mods: {', '.join(sorted(expected))}")
    for project, reason in excluded.items():
        print(f"left out: {project}: {reason}")


if __name__ == "__main__":
    main()
