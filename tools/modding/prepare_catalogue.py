#!/usr/bin/env python3
"""Prepare a reviewed static catalogue from an OpenGGF-Mods checkout.

Only the trusted SDK and this script run. Candidate files are data. Use
--objects for an offline rehearsal with <sha256>.jar files instead of GitHub.
Without --signing-key this validates the whole submission set without secrets.
"""

import argparse
from contextlib import contextmanager
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import time
from urllib.parse import urlsplit
import urllib.request

SHA = re.compile(r"[0-9a-f]{64}")
MOD_ID = re.compile(r"[a-z0-9][a-z0-9-]{0,63}")
VERSION = re.compile(r"(?:0|[1-9]\d{0,9})(?:\.(?:0|[1-9]\d{0,9})){2}", re.ASCII)
RELEASE = re.compile(r"https://github\.com/[\w.-]+/[\w.-]+/releases/download/[\w.+-]+/[\w.+-]+\.jar", re.ASCII)
ASSET_HOSTS = {"release-assets.githubusercontent.com", "objects.githubusercontent.com",
               "github-releases.githubusercontent.com"}
MAX_PACKAGE = 32 * 1024 * 1024
MAX_BYTES = 8 * 1024 ** 3


def require(ok, reason):
    if not ok:
        raise ValueError(reason)


def small_file(path, limit):
    require(path.is_file() and not path.is_symlink(), f"Expected a regular {path.name}")
    with path.open("rb") as stream:
        data = stream.read(limit + 1)
    require(len(data) <= limit, f"Oversized {path.name}")
    return data


def children(folder, limit):
    require(folder.is_dir() and not folder.is_symlink(), f"Expected a directory at {folder}")
    items = []
    for path in folder.iterdir():
        require(len(items) < limit, f"Too many entries in {folder}")
        require(not path.is_symlink(), f"Unexpected symlink in {folder}")
        items.append(path)
    return sorted(items)


class AssetRedirect(urllib.request.HTTPRedirectHandler):
    """GitHub release assets redirect to a short-lived object URL. Keep it out of logs."""

    max_redirections = 2

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        location = urlsplit(newurl)
        require(location.scheme == "https" and location.netloc in ASSET_HOSTS,
                "Unexpected release asset redirect")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


@contextmanager
def package(url, sha, objects):
    require(RELEASE.fullmatch(url) and not set(url.split("/")).intersection({".", ".."}),
            "Use a direct GitHub release .jar asset")
    if objects:
        file = objects / (sha + ".jar")
        require(file.is_file() and not file.is_symlink(), f"No local object for {sha}")
        with file.open("rb") as stream:
            yield stream
        return
    opener = urllib.request.build_opener(AssetRedirect())
    try:
        with opener.open(url, timeout=15) as response:
            require(response.status == 200, "Expected a complete release")
            yield response
    except OSError:
        raise ValueError(f"Could not fetch {url}") from None


def withdrawal_list(root):
    lines = small_file(root / "withdrawn.txt", 4096 * 66).decode("ascii").splitlines()
    require(len(lines) <= 4096 and len(lines) == len(set(lines)) and all(SHA.fullmatch(h) for h in lines),
            "Expected unique withdrawn SHA-256 digests, one per line")
    return set(lines)


def submissions(root, identities=None):
    # Compare the two retained versions, and when checking a PR also any version
    # removed from the protected base. The SDK checks these claims against the JAR.
    if identities is None:
        identities = {}
    count = 0
    # Allow an identity per withdrawal in addition to the active pack limit.
    for mod in children(root / "submissions", 512 + 4096 + 1):
        if mod.name == ".gitkeep" and mod.is_file():
            require(not small_file(mod, 0), "Expected empty .gitkeep")
            continue
        require(MOD_ID.fullmatch(mod.name), "Invalid submission ID")
        versions = children(mod, 2)
        if versions == [mod / "retired.json"]:
            marker = json.loads(small_file(versions[0], 256))
            require(isinstance(marker, dict) and set(marker) == {"baseGame", "kind"}
                    and all(isinstance(value, str) and value for value in marker.values()),
                    f"Expected only baseGame and kind in {mod.name}/retired.json")
            identities[mod.name] = marker["baseGame"], marker["kind"]
            continue
        count += 1
        require(count <= 512, "Too many active submission IDs")
        require(versions and all(VERSION.fullmatch(v.name) for v in versions), "Expected one or two versions")
        for version in versions:
            review = json.loads(small_file(version / "listing.json", 16384))
            identity = review["baseGame"], review["kind"]
            require(identities.setdefault(mod.name, identity) == identity,
                    f"Use a new ID to change the game or pack kind for {mod.name}")
        yield sorted(versions, key=lambda p: tuple(map(int, p.name.split("."))), reverse=True)


def check_history(root, baseline):
    """Compare PR data with the protected base without running either checkout's code."""
    require(withdrawal_list(root).issuperset(withdrawal_list(baseline)), "Cannot drop earlier withdrawals")
    identities, proposed = {}, {}
    approved = {(v.parent.name, v.name): json.loads(small_file(v / "listing.json", 16384))["sha256"]
                for versions in submissions(baseline, identities) for v in versions}
    for versions in submissions(root, proposed):
        for v in versions:
            prior = approved.get((v.parent.name, v.name))
            if prior is not None:
                require(prior == json.loads(small_file(v / "listing.json", 16384))["sha256"],
                        "Use a new version for changed release bytes")
    for mod_id, identity in identities.items():
        require(mod_id in proposed, f"Keep {mod_id}/retired.json when removing the last version")
        require(proposed[mod_id] == identity, f"Use a new ID to change the game or pack kind for {mod_id}")
    for mod_id in proposed.keys() - identities.keys():
        require(not (root / "submissions" / mod_id / "retired.json").exists(),
                f"Only previously approved packs can be retired: {mod_id}")


def collect(folder, target, objects, revoked):
    info = {file.name for file in children(folder, 5)}
    require({"listing.json", "source.txt"} <= info <= {"listing.json", "source.txt", "1.png", "2.png", "3.png"},
            f"Unexpected or missing submission files in {folder}")
    mod_id = folder.parent.name
    review = small_file(folder / "listing.json", 16 * 1024)
    data = json.loads(review.decode("utf-8"))
    sha = data["sha256"]
    require(SHA.fullmatch(sha) and sha not in revoked, f"Invalid or withdrawn digest for {mod_id}")
    require(data["version"] == folder.name, f"Review version mismatch for {mod_id}")
    url = small_file(folder / "source.txt", 512).decode("ascii").strip()
    listing = target / "listings" / mod_id
    listing.mkdir()
    (listing / "listing.json").write_bytes(review)
    for item in info - {"listing.json", "source.txt"}:
        (listing / item).write_bytes(small_file(folder / item, 512 * 1024))

    size = 0
    digest = hashlib.sha256()
    start = time.monotonic()
    with package(url, sha, objects) as source, (target / "input" / (sha + ".jar")).open("xb") as out:
        while block := source.read(65536):
            size += len(block)
            require(size <= MAX_PACKAGE, f"Oversized package for {mod_id}")
            require(time.monotonic() - start <= 120, "Release transfer timed out")
            digest.update(block)
            out.write(block)
    require(size and digest.hexdigest() == sha, f"Release bytes changed for {mod_id}")
    return size


def prepare(root, work, objects):
    lines = withdrawal_list(root)
    releases = work / "current", work / "previous"
    for target in releases:
        (target / "input").mkdir(parents=True)
        (target / "listings").mkdir()
    used = 0
    for versions in submissions(root):
        for folder, target in zip(versions, releases):
            used += collect(folder, target, objects, lines)
            require(used <= MAX_BYTES, "Combined release storage budget exceeded")
    return releases, lines


def cli(args):
    if args.kit:
        return ["sh", str(args.kit.resolve() / "ggfmod"), "catalogue"]
    target = args.engine.resolve() / "target"
    return ["java", "--enable-native-access=ALL-UNNAMED", "-cp",
            str(target / "classes") + os.pathsep + (target / "catalogue.cp").read_text().strip(),
            "com.openggf.tools.modsdk.GgfModCli", "catalogue"]


def run(args):
    signing = [args.signing_key, args.public_key, args.revision, args.expires, args.out]
    require(all(s is None for s in signing) or all(signing), "Supply all five signing flags together")
    root = args.repository.resolve()
    for key in (args.signing_key, args.public_key):
        if key:
            require(not key.resolve().is_relative_to(root), "Keep keys outside the submissions checkout")
    if args.baseline:
        check_history(root, args.baseline.resolve())
    if args.out:
        require(not args.out.resolve().is_relative_to(root), "Keep distributions outside the submissions checkout")
        require(not args.out.exists() and not args.out.is_symlink(), "Choose a new output directory")
    with tempfile.TemporaryDirectory(dir=args.out.parent if args.out else None) as tmp:
        work = Path(tmp)
        (current, previous), revoked = prepare(root, work, args.objects)
        command = cli(args)
        def inputs(target):
            flags = ["--input", str(target / "input"), "--listings", str(target / "listings")]
            if revoked:
                flags.extend(["--revoke-file", str(root / "withdrawn.txt")])
            return flags

        for target in (previous, current):
            subprocess.run([*command, "check", *inputs(target)], check=True)
        if not args.out:
            return

        # Only current releases are advertised. Older approved objects retain their
        # immutable paths for existing installations and in-flight signed indices.
        output = work / "repository"
        subprocess.run([*command, "build", *inputs(current), "--out", str(output),
                        "--revision", str(args.revision), "--expires", args.expires,
                        "--signing-key", str(args.signing_key)], check=True)
        subprocess.run([*command, "verify", "--repo", str(output), "--public-key", str(args.public_key),
                        "--state", str(work / "state")], check=True)
        for jar in (previous / "input").iterdir():
            jar.rename(output / "packages" / jar.name)
        output.rename(args.out)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("repository", type=Path)
    tools = parser.add_mutually_exclusive_group(required=True)
    tools.add_argument("--kit", type=Path, help="extracted creator kit")
    tools.add_argument("--engine", type=Path, help="trusted compiled checkout with target/catalogue.cp")
    parser.add_argument("--baseline", type=Path, help="approved checkout for version and withdrawal checks")
    parser.add_argument("--objects", type=Path)
    parser.add_argument("--out", type=Path)
    parser.add_argument("--revision", type=int)
    parser.add_argument("--expires")
    parser.add_argument("--signing-key", type=Path)
    parser.add_argument("--public-key", type=Path)
    try:
        run(parser.parse_args())
    except (ValueError, OSError, TypeError, KeyError, RecursionError, subprocess.CalledProcessError) as error:
        parser.error(str(error))
