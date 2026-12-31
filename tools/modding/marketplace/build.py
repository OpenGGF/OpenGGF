#!/usr/bin/env python3
"""Build approved marketplace packages, check them, and make a signed feed for review.

    python3 tools/modding/marketplace/build.py --output NEW_FOLDER

OpenGGF mods come from a clean compile of this checkout. For creators.json also pass
--creators FOLDER with ID/built.jar (our reviewed build) and ID/cover.png for each mod.
Each mod is one JAR for every platform:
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
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
sys.path.insert(0, str(ROOT / "tools/android"))
from android_mods import all_mods_projects, excluded_projects, mod_id  # noqa: E402
from market import GAME_ONLY, HOME as MARKET_HOME, INDEX, SIGNATURE, TOKEN, sha256  # noqa: E402
from common import JAR, OUTPUT, jdk, tool  # noqa: E402
from package_engine import package_engine  # noqa: E402
from package_mod_dex import MIN_API, package_mod  # noqa: E402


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


def unique(pairs):
    result = dict(pairs)
    if len(result) != len(pairs):
        raise SystemExit("Duplicate JSON key in Marketplace approvals")
    return result


def version(text):
    if isinstance(text, str) and re.fullmatch(r"(?:0|[1-9][0-9]{0,9})(?:\.(?:0|[1-9][0-9]{0,9})){2}", text):
        numbers = tuple(map(int, text.split(".")))
        if max(numbers) <= 2147483647:
            return numbers
    raise SystemExit(f"Expected MAJOR.MINOR.PATCH, got {text!r}")


def creators(data):
    """Only public approval data. Never discover packages by scanning the input folder."""
    approved = {}
    reserved = set(data["mods"]) | set(data["heldBack"]) | set(data["builtIn"]) | GAME_ONLY
    owners = json.loads((HERE / "owners.json").read_bytes(), object_pairs_hook=unique)
    if not isinstance(owners, dict):
        raise SystemExit("Expected an ID to credit mapping in owners.json")
    for name in reserved:
        if owners.get(name) != "OpenGGF":
            raise SystemExit(f"{name}: OpenGGF must own this ID in owners.json")
    required = {"id", "version", "sha256", "coverSha256", "credit", "kind"}
    entries = json.loads((HERE / "creators.json").read_bytes(), object_pairs_hook=unique)
    if not isinstance(entries, list):
        raise SystemExit("Expected an array in creators.json")
    for mod in entries:
        if (not isinstance(mod, dict) or mod.keys() - required - {"unavailable", "minimumEngine"}
                or not all(isinstance(mod.get(key), str) and mod[key].strip() for key in required)):
            raise SystemExit("Unexpected or missing fields in creators.json")
        name = mod["id"]
        if not re.fullmatch(r"[a-z0-9][a-z0-9-]{0,63}", name) or name in reserved or name in approved or name == "openggf":
            raise SystemExit(f"{name}: invalid, reserved or duplicate creator ID")
        if not all(re.fullmatch("[0-9a-f]{64}", mod[key]) for key in ("sha256", "coverSha256")):
            raise SystemExit(f"{name}: expected SHA-256 for our build and its cover")
        if owners.get(name) != mod["credit"] or "openggf" in mod["credit"].casefold():
            raise SystemExit(f"{name}: creator credit must match the permanent owner in owners.json")
        if mod["kind"] not in {"GAME", "CHALLENGE", "CAMPAIGN", "CHARACTER", "MUSIC", "RESKIN"}:
            raise SystemExit(f"{name}: unknown category")
        version(mod["version"])
        minimum = data["minimumEngine"]
        if version(mod.get("minimumEngine", minimum)) < version(minimum):
            raise SystemExit(f"{name}: minimumEngine must be at least {minimum}")
        away = mod.get("unavailable", {})
        if (not isinstance(away, dict) or away.keys() - {"linux", "macos", "windows", "android"}
                or any(not isinstance(why, str) or not why.strip() or not why.isprintable() or len(why) > 256
                       for why in away.values())):
            raise SystemExit(f"{name}: give a reason for each excluded platform and keep Java available")
        approved[name] = mod
    return approved


def stage_creators(approved, folder, work, covers):
    """Hash the private copies we actually convert. The game's parser checks identity and credit."""
    if approved and not folder:
        raise SystemExit("Give --creators the folder with our approved builds")
    inputs = work / "creator-inputs"
    inputs.mkdir()
    sources = {}
    for name, mod in approved.items():
        sources[name] = inputs / (name + ".jar")
        for file, key, target in (("built.jar", "sha256", sources[name]),
                                  ("cover.png", "coverSha256", covers / (name + ".png"))):
            source = folder / name / file
            if folder.is_symlink() or source.parent.is_symlink() or source.is_symlink() or not source.is_file():
                raise SystemExit(f"{name}: expected a regular {file}")
            shutil.copyfile(source, target)
            if hashlib.sha256(target.read_bytes()).hexdigest() != mod[key]:
                raise SystemExit(f"{name}: {file} does not match the approved SHA-256")
    return sources


def require_bubblewrap():
    if not shutil.which("bwrap"):
        raise SystemExit("Install bubblewrap to build or verify creator mods")


def isolated(command, inputs, outputs):
    """Only the listed files and toolchain are visible. No network, host home, credentials or fallback."""
    # A mistaken --keys or --verify must not expose signing or deployment credentials.
    for source, _ in inputs + outputs:
        path = Path(source).resolve()
        for private in (MARKET_HOME / "keys", TOKEN.parent):
            if path.is_relative_to(private) or private.is_relative_to(path):
                raise SystemExit("Keep private credentials outside the sandbox")
    require_bubblewrap()
    java = Path(shutil.which(jdk("java"))).resolve().parents[1]
    with tempfile.TemporaryDirectory(dir=OUTPUT) as scratch:
        args = ["bwrap", "--unshare-all", "--die-with-parent", "--new-session", "--clearenv",
                "--proc", "/proc", "--dev", "/dev", "--bind", scratch, "/scratch", "--chdir", "/scratch",
                "--setenv", "HOME", "/scratch", "--setenv", "TMPDIR", "/scratch",
                "--setenv", "PATH", f"{java}/bin:/usr/bin", "--setenv", "JAVA_HOME", java,
                "--setenv", "ALSOFT_DRIVERS", "null", "--setenv", "PULSE_SERVER", "/dev/null",
                "--setenv", "OPENGGF_DISCORD_PRESENCE", "off",
                "--setenv", "JAVA_TOOL_OPTIONS", "-Djava.io.tmpdir=/scratch -XX:ActiveProcessorCount=4"]
        for path in ["/usr", "/lib", "/lib64", "/bin", "/etc/alternatives", *Path("/etc").glob("java*"), java]:
            args.extend(["--ro-bind-try", path, path])
        for source, target in outputs:
            args.extend(["--bind", source, target])
        for source, target in inputs:
            args.extend(["--ro-bind", source, target])
        subprocess.run([*args, "--", *command], stdin=subprocess.DEVNULL, check=True)


def creator_dex(source, target, work):
    # Fetch and verify the tools before cutting the network. Only the converted JAR leaves this directory.
    tools = ROOT / "tools/android"
    cache = tool("r8.jar").parent
    for name in ("asm.jar", "asm-commons.jar", "animal-sniffer.jar", f"api{MIN_API}.signature"):
        tool(name)
    isolated([sys.executable, tools / "package_mod_dex.py", source, OUTPUT / "converted.jar"],
             [(path, path) for path in (tools, ROOT / "android/app/build.gradle", source, JAR)]
             + [(cache, "/scratch/.cache/openggf/android")], [(work, OUTPUT)])
    converted = work / "converted.jar"
    if converted.is_symlink() or not converted.is_file():
        raise SystemExit("Expected a regular Android package")
    converted.rename(target)


def check_output(output, packages, covers, ids):
    """Compare the sandbox's list and files with the read-only inputs, without opening any archive."""
    if output.is_symlink() or any(p.is_symlink() or not (p.is_dir() or p.is_file()) for p in output.rglob("*")):
        raise SystemExit("Unexpected link or special file in Marketplace output")
    feed = output / "feed"
    index = json.loads((feed / INDEX).read_bytes(), object_pairs_hook=unique)
    remaining = set(ids)
    expected = {feed / INDEX, feed / SIGNATURE}
    for release, official in zip(index["releases"], index["official"], strict=True):
        name = release["id"]
        if name not in remaining or official["id"] != name:
            raise SystemExit(f"{name}: unexpected or repeated Marketplace ID")
        remaining.remove(name)
        for source, item, folder in ((packages / f"{name}.jar", release, "packages"),
                                     (covers / f"{name}.png", official["cover"], "previews")):
            digest = sha256(source.read_bytes())
            file = feed / folder / (digest + source.suffix)
            if item["sha256"] != digest or not file.is_file() or sha256(file.read_bytes()) != digest:
                raise SystemExit(f"{source.name}: feed differs from the checked input")
            expected.add(file)
    if remaining or expected != {p for p in feed.rglob("*") if p.is_file()}:
        raise SystemExit("Missing or extra Marketplace files")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--output", type=Path, required=True, help="folder to create")
    parser.add_argument("--creators", type=Path, help="folder of approved ID/built.jar and ID/cover.png pairs")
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
    approved = creators(data)
    data["mods"].update(approved)
    if approved:
        require_bubblewrap()

    OUTPUT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="marketplace-", dir=OUTPUT) as directory:
        work = Path(directory)
        if not args.verify:
            covers = shutil.copytree(HERE / "covers", work / "covers")
            sources = stage_creators(approved, args.creators, work, covers)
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
            cp = classpath.read_text().strip()
            command = [jdk("java"), "-Xmx2g", "--enable-native-access=ALL-UNNAMED",
                       "-cp", os.pathsep.join((str(work / "classes"), cp)),
                       "com.openggf.tools.modsdk.MarketplaceBuild", *map(str, arguments), str(output)]
            if not approved:
                subprocess.run(command, check=True)
                return
            # Keep the final path in test-feed.args without exposing the output's parent to the reader.
            with tempfile.TemporaryDirectory(dir=output.parent) as staging:
                inputs = [work, *cp.split(os.pathsep)]
                outputs = [(staging, output.parent)]
                if args.verify:
                    inputs.append(args.verify.resolve())
                else:
                    keys.mkdir(parents=True, exist_ok=True)
                    outputs.append((keys, keys))
                isolated(command, [(path, path) for path in inputs], outputs)
                result = Path(staging) / output.name
                if not args.verify:
                    check_output(result, packages, covers, data["mods"])
                result.rename(output)

        if args.verify:
            run("verify", args.verify.resolve(), merged, args.list_keys, args.code_keys)
            return
        package_engine(work)
        packages = work / "marketplace"
        packages.mkdir()
        listed = json.loads((work / "classes/META-INF/openggf/bundled-mods.json").read_bytes())["mods"]
        sources.update({mod["id"]: work / "bundled" / mod["file"] for mod in listed})
        for name, source in sources.items():
            target = packages / (name + ".jar")
            if "android" in data["mods"][name].get("unavailable", {}):
                target.write_bytes(source.read_bytes())
                continue
            with tempfile.TemporaryDirectory(dir=work) as conversion:
                convert = creator_dex if name in approved else package_mod
                convert(source, target, Path(conversion))
            print(f"{name}: added Android code", flush=True)
        run(packages, covers, merged, keys, args.revision)


if __name__ == "__main__":
    main()
