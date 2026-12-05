#!/usr/bin/env python3
"""Stage and announce a release when GitHub Actions is unavailable.

Purpose: the GitHub-outage contingency in docs/project/release-publishing.md.
On a non-GitHub Actions host (the project's Gitea back end), release.yml cannot
create a GitHub release. It stages the binaries, a GPL-3 source tarball of the
released commit, SHA256SUMS and a small latest.json for the downloads bucket
(R2, served at downloads.openggf.com), then creates a notes-only Codeberg
release whose body links those files. Binaries never go to Codeberg.

Inputs:
  stage            the release files, the released commit (local full clone),
                   the version and the public base URL. Writes <out>/files/ (the
                   upload set, including the source tarball and SHA256SUMS),
                   <out>/latest.json and <out>/release-notes.md.
  codeberg-release the tag, commit and notes file; CODEBERG_TOKEN from the
                   environment (never an argument). Refuses an existing release
                   for the tag: a version is never reused.

Origin: 2026-12-05, after GitHub blocked the organization's Actions.
"""
import argparse
import datetime
import hashlib
import json
import os
import shutil
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

DEFAULT_API = "https://codeberg.org/api/v1"
DEFAULT_REPOSITORY = "OpenGGF/OpenGGF"


def sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for block in iter(lambda: handle.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def source_name(version):
    return f"OpenGGF-{version}-source.tar.gz"


def stage(version, commit, files, out, base_url, date=None, repo_root="."):
    out = Path(out)
    upload = out / "files"
    if upload.exists():
        shutil.rmtree(upload)
    upload.mkdir(parents=True)
    names = []
    for file in files:
        path = Path(file)
        if not path.is_file():
            raise SystemExit(f"missing release file: {path}")
        if path.name in names:
            raise SystemExit(f"duplicate release file name: {path.name}")
        shutil.copy2(path, upload / path.name)
        names.append(path.name)

    # GPL-3 corresponding source: the exact released tree, not a working copy.
    source = upload / source_name(version)
    subprocess.run(["git", "-C", str(repo_root), "archive", "--format=tar.gz",
                    f"--prefix=OpenGGF-{version}/", "-o", str(source.resolve()), commit],
                   check=True)
    names.append(source.name)

    entries = []
    for name in names:
        path = upload / name
        entries.append({"name": name, "size": path.stat().st_size, "sha256": sha256(path),
                        "url": f"{base_url.rstrip('/')}/releases/{version}/{urllib.parse.quote(name)}"})
    (upload / "SHA256SUMS").write_text(
        "".join(f"{entry['sha256']}  {entry['name']}\n" for entry in entries), encoding="utf-8")

    date = date or datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    latest = {"version": version, "tag": f"v{version}", "commit": commit, "date": date,
              "sha256sums": f"{base_url.rstrip('/')}/releases/{version}/SHA256SUMS",
              "files": entries}
    (out / "latest.json").write_text(json.dumps(latest, indent=2) + "\n", encoding="utf-8")
    (out / "release-notes.md").write_text(notes(version, commit, entries, latest["sha256sums"]),
                                          encoding="utf-8")
    return latest


def notes(version, commit, entries, sums_url):
    lines = [
        f"OpenGGF {version}, built from `{commit}`.",
        "",
        "Downloads are hosted at downloads.openggf.com, not on this page.",
        "",
        "| File | Size | SHA-256 |",
        "|---|---:|---|",
    ]
    for entry in entries:
        lines.append(f"| [{entry['name']}]({entry['url']}) | {entry['size']:,} bytes | `{entry['sha256']}` |")
    lines += [
        "",
        f"Checksums: [SHA256SUMS]({sums_url}). The source tarball is the `git archive` of "
        "the released commit (GPL-3 corresponding source).",
        "",
        f"Changes are listed in the release changelog in the source tree at `v{version}`.",
        "",
    ]
    return "\n".join(lines)


def api_request(method, url, token, payload=None):
    data = None if payload is None else json.dumps(payload).encode("utf-8")
    request = urllib.request.Request(url, data=data, method=method, headers={
        "Authorization": f"token {token}",
        "Accept": "application/json",
        "Content-Type": "application/json",
        "User-Agent": "openggf-release",
    })
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            return response.status, json.loads(response.read() or b"null")
    except urllib.error.HTTPError as error:
        return error.code, error.read().decode("utf-8", errors="replace")


def codeberg_release(tag, commit, notes_file, api=DEFAULT_API, repository=DEFAULT_REPOSITORY,
                     request=api_request):
    token = os.environ.get("CODEBERG_TOKEN", "")
    if not token:
        raise SystemExit("CODEBERG_TOKEN is not set")
    base = f"{api.rstrip('/')}/repos/{repository}/releases"
    status, body = request("GET", f"{base}/tags/{urllib.parse.quote(tag)}", token)
    if status == 200:
        raise SystemExit(f"a Codeberg release for {tag} already exists; versions are never reused")
    if status != 404:
        raise SystemExit(f"checking the Codeberg release for {tag} failed: HTTP {status} {body}")
    status, body = request("POST", base, token, {
        "tag_name": tag, "target_commitish": commit, "name": tag,
        "body": Path(notes_file).read_text(encoding="utf-8"),
        "draft": False, "prerelease": False,
    })
    if status not in (200, 201):
        raise SystemExit(f"creating the Codeberg release for {tag} failed: HTTP {status} {body}")
    print(f"Codeberg release {tag}: {body.get('html_url', '') if isinstance(body, dict) else ''}")
    return body


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    sub = parser.add_subparsers(dest="command", required=True)
    staging = sub.add_parser("stage")
    staging.add_argument("--version", required=True)
    staging.add_argument("--commit", required=True)
    staging.add_argument("--out", required=True)
    staging.add_argument("--base-url", default="https://downloads.openggf.com")
    staging.add_argument("files", nargs="+")
    release = sub.add_parser("codeberg-release")
    release.add_argument("--tag", required=True)
    release.add_argument("--commit", required=True)
    release.add_argument("--notes", required=True)
    release.add_argument("--api", default=DEFAULT_API)
    release.add_argument("--repository", default=DEFAULT_REPOSITORY)
    args = parser.parse_args(argv)
    if args.command == "stage":
        latest = stage(args.version, args.commit, args.files, args.out, args.base_url)
        for entry in latest["files"]:
            print(f"{entry['sha256']}  {entry['name']}")
    else:
        codeberg_release(args.tag, args.commit, args.notes, args.api, args.repository)
    return 0


if __name__ == "__main__":
    sys.exit(main())
