#!/usr/bin/env python3
"""Build OpenGGF's own mods as marketplace packages, check them, and make a signed feed for review.

    python3 tools/modding/marketplace/build.py --output NEW_FOLDER

The packages come from a clean compile of this checkout. Each mod is one JAR for every platform:
its Java classes, plus Android bytecode unless mods.json or tools/android/android-mods-excluded.json
says why it does not run there. The output folder holds

    feed/         the signed list, packages and covers, as a web server would offer them
    downloads/    one file per mod for players without a connection, for Import from file
    review.md     what is in the feed
    test-feed.args    settings which point a rehearsal build on this computer at the feed. Released
                      builds ignore them. Make one with: mvn -Dopenggf.marketTest=true package
                      OpenGGF $(cat test-feed.args)

Mods another mod needs come from its own manifest. To say what is new, give the mod in mods.json
"whatsNew": {"1.1.0": "One plain line of up to 280 characters."}; every later version then needs its own.

    python3 tools/modding/marketplace/build.py --verify SIGNED_FEED --list-keys KEYS --code-keys KEYS --output NEW_FOLDER

checks a feed which market.py signed: this checkout's own game installs every mod from it, and again
from the files it makes in downloads/.

The feed is signed with test keys, made on first use in --keys, which must be apart from the output
folder. A build that fails a check leaves no output folder behind. Nothing is uploaded, and there is
no option for the real keys: see market.py. Needs JDK 25 and the pinned Android tools (downloaded once), not an SDK.
"""

import argparse
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
sys.path.insert(0, str(ROOT / "tools/android"))
from android_mods import all_mods_projects, excluded_projects, mod_id  # noqa: E402
from common import OUTPUT, jdk  # noqa: E402
from package_engine import package_engine  # noqa: E402
from package_mod_dex import package_mod  # noqa: E402


def settings():
    """The mods to offer: mods.json without those held back, and with Android's reasons for the mods it leaves out."""
    data = json.loads((HERE / "mods.json").read_text(encoding="utf-8"))
    projects = [project for project in all_mods_projects() if project not in data["builtIn"]]
    ids = {project: mod_id(project) for project in projects}
    if sorted(ids.values()) != sorted(data["mods"]):
        raise SystemExit("mods.json and the pom's all-builtin-mods list name different mods: "
                         + ", ".join(sorted(set(ids.values()) ^ set(data["mods"]))))
    data["heldBack"] = {name: mod["heldBack"] for name, mod in data["mods"].items() if "heldBack" in mod}
    projects = [project for project in projects if ids[project] not in data["heldBack"]]
    data["mods"] = {name: mod for name, mod in data["mods"].items() if name not in data["heldBack"]}
    for project, reason in excluded_projects().items():
        if project in projects:
            data["mods"][ids[project]].setdefault("unavailable", {}).setdefault("android", reason)
    data["builtIn"] = [mod_id(project) for project in data["builtIn"]]
    return projects, data


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--output", type=Path, required=True, help="folder to create")
    parser.add_argument("--keys", type=Path, default=ROOT / "target/marketplace-test-keys",
                        help="folder for the test keys; keep it to publish an update to the same test build")
    parser.add_argument("--revision", type=int, default=1, help="raise this for each new list")
    parser.add_argument("--verify", type=Path, metavar="SIGNED_FEED", help="check this feed instead of building one")
    parser.add_argument("--list-keys", help="with --verify: the public list keys")
    parser.add_argument("--code-keys", help="with --verify: the public code keys, separated by commas")
    args = parser.parse_args()
    if bool(args.verify) != bool(args.list_keys and args.code_keys):
        parser.error("--verify needs --list-keys and --code-keys")
    output = args.output.resolve()
    if output.exists():
        raise SystemExit(f"Choose a new folder: {output} exists.")
    keys = args.keys.resolve()
    if keys.is_relative_to(output) or output.is_relative_to(keys):
        raise SystemExit("Keep --keys apart from --output, which is what gets published.")
    projects, data = settings()

    OUTPUT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="marketplace-", dir=OUTPUT) as directory:
        work = Path(directory)
        classpath = work / "cp.txt"
        subprocess.run([sys.executable, "tools/testing/maven_queue.py", "-Dmse=off",
                        f"-Dopenggf.android.buildDirectory={work}", "compile", "exec:exec@pack-host-catalogs",
                        f"-Dopenggf.bundled.mods={','.join(projects)}", "-Dopenggf.bundled.default.enabled=false",
                        f"-Dbundled.python={sys.executable}", "exec:exec@generate-bundled-mod-resources",
                        "exec:exec@prepare-mica-bundled-resources", "exec:exec@prepare-bundled-mods",
                        "dependency:build-classpath", "-DincludeScope=runtime", f"-Dmdep.outputFile={classpath}"],
                       cwd=ROOT, check=True)
        merged = work / "mods.json"
        merged.write_text(json.dumps(data), encoding="utf-8")
        output.parent.mkdir(parents=True, exist_ok=True)

        def run(*arguments):
            subprocess.run([jdk("java"), "-Xmx2g", "--enable-native-access=ALL-UNNAMED",
                            "-cp", os.pathsep.join((str(work / "classes"), classpath.read_text().strip())),
                            "com.openggf.tools.modsdk.MarketplaceBuild", *map(str, arguments), str(output)], check=True)

        if args.verify:
            run("verify", args.verify.resolve(), merged, args.list_keys, args.code_keys)
            return
        package_engine(work)
        packages = work / "marketplace"
        packages.mkdir()
        listed = json.loads((work / "classes/META-INF/openggf/bundled-mods.json").read_bytes())["mods"]
        for mod in listed:
            source, target = work / "bundled" / mod["file"], packages / mod["file"]
            if "android" in data["mods"][mod["id"]].get("unavailable", {}):
                target.write_bytes(source.read_bytes())
                continue
            with tempfile.TemporaryDirectory(dir=work) as conversion:
                package_mod(source, target, Path(conversion))
            print(f"{mod['id']}: added Android code", flush=True)
        run(packages, HERE / "covers", merged, keys, args.revision)


if __name__ == "__main__":
    main()
