#!/usr/bin/env python3
"""Sign and publish OpenGGF's own mods, and keep the published list alive.

Every command only says what it would do until you add --go. docs/project/marketplace-runbook.md
has the order to run them in and how to check each one.

    setup      choose the site and create it
    keys       make the list key, the code key and a spare code key
    use-key    put a key from the backup into service
    prepare    sign a folder made by build.py as the next revision
    withdraw   take a mod's published version away from everyone, as the next revision
    rollback   list the mods of an earlier revision again, as the next revision
    upload     publish the next revision and compare what the site serves
    discard    forget a next revision which was not published
    check      compare the live site with the archive (changes nothing)
    renew      give the list a new expiry date when it is due; the timer runs this

A revision is saved before it is published and never changed, so an interrupted upload can be
repeated. Two keys sign: the code key, only in "prepare", vouches for a mod's exact file, and the
list key says what is offered. Renewing, withdrawing and rolling back need only the list key.
"""

import argparse
import base64
from datetime import UTC, datetime, timedelta
from email.utils import parsedate_to_datetime
import fcntl
import getpass
import hashlib
import json
import os
from pathlib import Path
import re
import resource
import shutil
import stat
import subprocess
import sys
import tempfile
import time
import urllib.error
from urllib.request import HTTPRedirectHandler, ProxyHandler, Request, build_opener

from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
from cryptography.hazmat.primitives.serialization import (
    BestAvailableEncryption, Encoding, NoEncryption, PrivateFormat, PublicFormat, load_der_public_key,
    load_pem_private_key)

HOME = Path.home() / ".local/share/openggf-store"
TOKEN = Path.home() / ".config/openggf/cloudflare-pages-token"
WRANGLER = Path.home() / ".local/share/openggf-webzone-deploy/tools/node_modules/wrangler"
WRANGLER_VERSION = "4.171.0"
INDEX, SIGNATURE = "catalogue.json", "catalogue.sig"
LIFETIME, WINDOW = timedelta(days=84), timedelta(days=28)
HEADERS = b"""/catalogue.*
  Cache-Control: no-store
/packages/*
  Cache-Control: public, max-age=31536000, immutable
/previews/*
  Cache-Control: public, max-age=31536000, immutable
"""
MISSING = b"<!doctype html><title>Not found</title><p>Not found.</p>\n"


class Stop(Exception):
    """A check failed. The message says what to do; nothing was published."""


def require(ok, message):
    if not ok:
        raise Stop(message)


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def b64(data):
    return base64.b64encode(data).decode("ascii")


def encode(data):
    return json.dumps(data, separators=(",", ":"), ensure_ascii=False).encode()


def now():
    return datetime.now(UTC)


def stamp(when):
    return when.strftime("%Y-%m-%dT%H:%M:%SZ")


def expiry(index):
    return datetime.fromisoformat(index["expires"])


def number(version):
    return [int(part) for part in version.split(".")]


def private(path):
    info = path.lstat()
    require(info.st_uid == os.getuid() and not info.st_mode & 0o077 and not stat.S_ISLNK(info.st_mode),
            f"{path} must be yours alone (chmod go-rwx) and not a link.")
    return path


def write(path, data):
    path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as file:
        file.write(data)
        file.flush()
        os.fsync(file.fileno())
    os.replace(file.name, path)


def statement(release, official):
    """What the code key signs. ModCatalogue.Official.statement builds the same bytes in the game."""
    lines = ["OpenGGF code package 1", release["id"], release["version"], release["sha256"], str(release["size"]),
             official["minimumEngine"]]
    lines += [f"{name}={why}" for name, why in sorted(official["unavailable"].items())]
    lines += [f"requires {name}={version}" for name, version in sorted(official["requires"].items())]
    return ("\n".join([*lines, "new " + official["whatsNew"]]) + "\n").encode()


def signed(keys, message, signature):
    for key in keys:
        try:
            load_der_public_key(base64.b64decode(key)).verify(signature, message)
            return True
        except InvalidSignature:
            pass
    return False


def verify(files, list_key, code_keys):
    """The list, every mod's signature, and every file it names. Returns the list."""
    require(INDEX in files and SIGNATURE in files, "There is no signed list here.")
    require(signed([list_key], files[INDEX], files[SIGNATURE]), "The list key did not sign this list.")
    index = json.loads(files[INDEX])
    require(index["formatVersion"] == 3 and len(index["official"]) == len(index["releases"]), "Unexpected list format.")
    for release, official in zip(index["releases"], index["official"], strict=True):
        require(official["id"] == release["id"] and signed(code_keys, statement(release, official),
                base64.b64decode(official["signature"])), f"No code key signed {release['id']}.")
        for name, item in ((f"packages/{release['sha256']}.jar", release),
                           (f"previews/{official['cover']['sha256']}.png", official["cover"])):
            data = files.get(name)
            require(data is not None and len(data) == item["size"] and sha256(data) == item["sha256"],
                    f"{release['id']}: {name} is missing or damaged.")
        require(release["sha256"] not in index["revokedSha256"], f"{release['id']} is withdrawn and listed.")
    return index


# Only this short-lived process, without a network, ever holds a private key which is in service.
SIGNER = r"""
import base64, json, os, pathlib, sys
from cryptography.hazmat.primitives.serialization import load_der_private_key, Encoding, PublicFormat
key = load_der_private_key((pathlib.Path(os.environ["CREDENTIALS_DIRECTORY"]) / sys.argv[1]).read_bytes(), None)
public = key.public_key().public_bytes(Encoding.DER, PublicFormat.SubjectPublicKeyInfo)
messages = json.load(sys.stdin)
json.dump([base64.b64encode(public).decode()]
          + [base64.b64encode(key.sign(base64.b64decode(m))).decode() for m in messages], sys.stdout)
"""


def session():
    runtime = f"/run/user/{os.getuid()}"
    return {"PATH": "/usr/bin", "HOME": str(Path.home()), "XDG_RUNTIME_DIR": runtime,
            "DBUS_SESSION_BUS_ADDRESS": f"unix:path={runtime}/bus"}


class Store:
    """One private folder: settings with the public keys, encrypted keys, and every revision."""

    def __init__(self, home):
        self.home = home.absolute()
        require(self.home.is_dir(), f"Run setup first: {self.home} does not exist.")
        private(self.home)
        self.settings = json.loads((self.home / "store.json").read_bytes())
        self.lock = open(self.home / "lock", "w", encoding="ascii")
        try:
            fcntl.flock(self.lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            raise Stop("Another store command is running.") from None

    def save(self, **changes):
        self.settings.update(changes)
        write(self.home / "store.json", json.dumps(self.settings, indent=2).encode() + b"\n")

    @property
    def pins(self):
        require("listKey" in self.settings, "Run keys first.")
        return self.settings["listKey"], self.settings["codeKeys"]

    def revisions(self):
        folder = self.home / "revisions"
        return sorted(int(path.name) for path in folder.iterdir() if path.name.isdigit()) if folder.is_dir() else []

    @property
    def live(self):
        """The last revision whose upload was confirmed, or 0."""
        return self.settings.get("live", 0)

    @property
    def pending(self):
        newer = [number for number in self.revisions() if number > self.live]
        require(len(newer) < 2, "More than one unpublished revision is saved.")
        return newer[0] if newer else 0

    def read(self, revision):
        folder = private(self.home / "revisions" / str(revision))
        sums = dict(reversed(line.split("  ", 1)) for line in (folder / "SHA256SUMS").read_text().splitlines())
        files = {path.relative_to(folder / "public").as_posix(): path.read_bytes()
                 for path in (folder / "public").rglob("*") if path.is_file()}
        require({name: sha256(data) for name, data in files.items()} == sums, f"Saved revision {revision} was changed.")
        index = verify(files, *self.pins)
        require(index["revision"] == revision, f"Saved revision {revision} holds another list.")
        return files, index

    def add(self, revision, files):
        verify(files, *self.pins)
        target = self.home / "revisions" / str(revision)
        require(not target.exists(), f"Revision {revision} is already saved.")
        target.parent.mkdir(mode=0o700, exist_ok=True)
        work = Path(tempfile.mkdtemp(dir=target.parent, prefix=".saving-"))
        try:
            for name, data in files.items():
                write(work / "public" / name, data)
            write(work / "SHA256SUMS", "".join(f"{sha256(files[name])}  {name}\n" for name in sorted(files)).encode())
            work.rename(target)
        finally:
            shutil.rmtree(work, ignore_errors=True)

    def install_key(self, role, der):
        result = subprocess.run(["systemd-creds", "encrypt", "--user", f"--name=openggf-store-{role}", "-", "-"],
                                input=der, capture_output=True, env=session(), check=False)
        require(result.returncode == 0, "systemd-creds could not encrypt the key.")
        write(self.home / "keys" / f"{role}.cred", result.stdout)

    def sign(self, role, messages):
        path = private(self.home / "keys" / f"{role}.cred")
        name = f"openggf-store-{role}"
        result = subprocess.run([
            "systemd-run", "--user", "--quiet", "--pipe", "--wait", "--collect", "-p", "PrivateNetwork=yes",
            "-p", "RestrictAddressFamilies=AF_UNIX", "-p", "UMask=0077", "-p", "NoNewPrivileges=yes",
            "-p", "LimitCORE=0", "-p", "RuntimeMaxSec=60", "-p", f"LoadCredentialEncrypted={name}:{path}",
            "/usr/bin/python3", "-I", "-B", "-c", SIGNER, name],
            input=json.dumps([b64(message) for message in messages]).encode(), capture_output=True, timeout=90,
            env=session(), check=False)
        require(result.returncode == 0, f"Signing with the {role} key failed. Is this the account that made it?")
        public, *signatures = json.loads(result.stdout)
        list_key, code_keys = self.pins
        require(public == list_key if role == "list" else public in code_keys, f"The {role} key is not a pinned one.")
        return signatures


class Directory:
    """Rehearsal: publish into a folder which a web server on this computer offers."""

    def __init__(self, settings):
        self.folder = Path(settings["directory"])

    def create(self, go):
        if go:
            self.folder.mkdir(parents=True, exist_ok=True)

    def upload(self, files, marker):
        for name, data in sorted(files.items(), key=lambda item: item[0].startswith("catalogue")):
            write(self.folder / name, data)
            (self.folder / name).chmod(0o644)


class Pages:
    """A Cloudflare Pages project of its own: an upload replaces the whole site."""

    def __init__(self, settings):
        self.project, self.account = settings["project"], settings["account"]
        require(re.fullmatch("[0-9a-f]{32}", self.account), "The account ID is 32 hexadecimal digits.")
        self.token = private(TOKEN).read_text().strip()

    def api(self, path="", body=None):
        request = Request(f"https://api.cloudflare.com/client/v4/accounts/{self.account}/pages/projects{path}",
                          data=None if body is None else encode(body),
                          headers={"Authorization": f"Bearer {self.token}", "Content-Type": "application/json"})
        with build_opener(NoRedirect()).open(request, timeout=30) as response:
            return json.load(response)["result"]

    def create(self, go):
        try:
            found = self.api("/" + self.project)
        except urllib.error.HTTPError as failure:
            require(failure.code == 404, f"Cloudflare answered {failure.code}.")
            print(f"{'Creating' if go else 'Would create'} the Pages project {self.project}.")
            if go:
                self.api(body={"name": self.project, "production_branch": "main"})
            return
        require(found["production_branch"] == "main" and not found.get("source")
                and not found.get("canonical_deployment"), f"{self.project} is already in use. Choose another name.")

    def upload(self, files, marker):
        require(json.loads((WRANGLER / "package.json").read_bytes())["version"] == WRANGLER_VERSION,
                "Review the changed uploader before you use it.")
        with tempfile.TemporaryDirectory(prefix="openggf-store-", dir=HOME.parent) as work:
            for name, data in files.items():
                write(Path(work) / "public" / name, data)
            # The uploader gets the site token and the public files, and nothing else from this account.
            result = subprocess.run(
                ["/usr/bin/node", str(WRANGLER / "bin/wrangler.js"), "pages", "deploy", "public", "--project-name",
                 self.project, "--branch", "main", "--commit-message", marker, "--force"], cwd=work,
                stdin=subprocess.DEVNULL, capture_output=True, timeout=600, check=False, env={
                    "HOME": work, "TMPDIR": work, "XDG_CONFIG_HOME": work, "XDG_CACHE_HOME": work, "CI": "1",
                    "WRANGLER_SEND_METRICS": "false", "PATH": "/usr/bin", "CLOUDFLARE_API_TOKEN": self.token,
                    "CLOUDFLARE_ACCOUNT_ID": self.account})
        require(result.returncode == 0, "The upload was not confirmed. Run upload again: the revision is saved.")


def host(settings):
    return (Directory if "directory" in settings else Pages)(settings)


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def fetch(settings, name, limit):
    request = Request(settings["url"] + name, headers={"User-Agent": "OpenGGF-Store-Check/1.0",
                                                       "Accept-Encoding": "identity", "Cache-Control": "no-cache"})
    try:
        with build_opener(ProxyHandler({}), NoRedirect()).open(request, timeout=60) as response:
            data = response.read(limit + 1)
            if name == INDEX and response.headers.get("Date"):
                skew = abs(now() - parsedate_to_datetime(response.headers["Date"]))
                require(skew < timedelta(minutes=5), "This computer's clock is wrong.")
            return data
    except urllib.error.URLError as failure:
        raise Stop(f"{settings['url']}{name}: {getattr(failure, 'reason', failure)}") from None


def compare(settings, files, everything=True):
    """What players download, byte for byte."""
    for name in sorted(files, key=lambda item: not item.startswith("catalogue")):
        if name in ("_headers", "404.html") or not everything and name not in (INDEX, SIGNATURE):
            continue
        require(fetch(settings, name, len(files[name])) == files[name],
                f"The site's {name} is not what revision {json.loads(files[INDEX])['revision']} holds.")


def mods(index):
    return {release["id"]: release for release in index["releases"]}


def show(before, after):
    old, new = mods(before) if before else {}, mods(after)
    for name in sorted(old.keys() | new.keys()):
        was, will = old.get(name), new.get(name)
        if was is None:
            print(f"  new        {name} {will['version']}")
        elif will is None:
            gone = "withdrawn" if was["sha256"] in after["revokedSha256"] else "removed"
            print(f"  {gone:10} {name} {was['version']}")
        elif was["sha256"] != will["sha256"]:
            print(f"  changed    {name} {was['version']} -> {will['version']}")
    print(f"  {len(new)} mods, {sum(mod['size'] for mod in new.values()) / 1e6:.1f} MB, "
          f"{len(after['revokedSha256'])} withdrawn, expires {after['expires']}")


def stage(store, index, sources, go, code=False):
    """Signs a list as the next revision and saves it. Files come from the sources, by name."""
    revision = max([0, *store.revisions()]) + 1
    live = store.read(store.live) if store.live else None
    index["revision"] = revision
    index["expires"] = stamp(now().replace(hour=0, minute=0, second=0, microsecond=0) + LIFETIME)
    print(f"Revision {revision}, after {store.live or 'nothing'}:")
    show(live and live[1], index)
    if not go:
        print("Nothing was signed. Add --go to sign and save it.")
        return
    if code:
        found = store.sign("code", [statement(*pair) for pair in zip(index["releases"], index["official"])])
        for official, signature in zip(index["official"], found, strict=True):
            official["signature"] = signature
    files = {"_headers": HEADERS, "404.html": MISSING, INDEX: encode(index)}
    files[SIGNATURE] = base64.b64decode(store.sign("list", [files[INDEX]])[0])
    wanted = [f"packages/{mod['sha256']}.jar" for mod in index["releases"]]
    wanted += [f"previews/{official['cover']['sha256']}.png" for official in index["official"]]
    # A player who read the last list a moment ago can still finish that download.
    wanted += [f"packages/{mod['sha256']}.jar" for mod in (live[1]["releases"] if live else [])
               if mod["sha256"] not in index["revokedSha256"]]
    for name in wanted:
        files[name] = next(source[name] for source in sources if name in source)
    store.add(revision, files)
    print(f"Saved revision {revision}. Nothing is live yet.")


def next_list(store):
    require(store.live, "Nothing is published yet.")
    require(not store.pending, f"Revision {store.pending} is waiting: run upload, or discard it.")
    return store.read(store.live)


def setup(_, args):
    require(not (args.home / "store.json").exists(), f"{args.home} is already set up.")
    url = args.url.rstrip("/") + "/"
    require(url.startswith("https://"), "The game only reads https:// addresses.")
    require(bool(args.directory) != bool(args.project and args.account), "Give --project and --account, or --directory.")
    settings = {"url": url} | ({"directory": str(args.directory.absolute())} if args.directory
                               else {"project": args.project, "account": args.account})
    host(settings).create(args.go)
    print(f"{'Using' if args.go else 'Would use'} {args.home} for {url}")
    if args.go:
        args.home.mkdir(mode=0o700, parents=True)
        write(args.home / "store.json", json.dumps(settings, indent=2).encode() + b"\n")


def passphrase(again):
    first = getpass.getpass("Backup passphrase: ")
    require(len(first) >= 12, "Use at least 12 characters.")
    require(not again or getpass.getpass("The same again: ") == first, "They differ.")
    return first.encode()


def public(key):
    return b64(key.public_key().public_bytes(Encoding.DER, PublicFormat.SubjectPublicKeyInfo))


def pkcs8(key):
    return key.private_bytes(Encoding.DER, PrivateFormat.PKCS8, NoEncryption())


def keys(store, args):
    backup = args.backup.absolute()
    require("listKey" not in store.settings, "This store has its keys. New ones would need a new OpenGGF build.")
    require(backup.is_dir() and not any(backup.iterdir()), f"{backup} must be an empty folder.")
    require(not backup.is_relative_to(store.home), "Keep the backup away from the store.")
    if os.stat(backup).st_dev == os.stat(store.home).st_dev:
        print("Note: the backup is on the same drive as the store. Use a removable one for the real keys.")
    if not args.go:
        print(f"Would put the list and code keys in service, and a backup of them and the spare in {backup}.")
        return
    phrase = passphrase(True)
    made = {role: Ed25519PrivateKey.generate() for role in ("list", "code", "code-spare")}
    for role, key in made.items():
        file = backup / f"openggf-store-{role}.pem"
        write(file, key.private_bytes(Encoding.PEM, PrivateFormat.PKCS8, BestAvailableEncryption(phrase)))
        require(public(load_pem_private_key(file.read_bytes(), phrase)) == public(key), "The backup does not read back.")
    pins = {"listKey": public(made["list"]), "codeKeys": [public(made["code"]), public(made["code-spare"])]}
    store.settings.update(pins)
    for role in ("list", "code"):
        store.install_key(role, pkcs8(made[role]))
        store.sign(role, [b"OpenGGF store key test"])
    store.save(**pins)
    print("Both keys sign, and the backup reads back. Take the backup away from this computer: "
          "the spare code key is only there.")
    show_pins(store)


def show_pins(store):
    list_key, code_keys = store.pins
    print(f"For src/main/resources/META-INF/openggf/marketplace.properties:\n\nurl={store.settings['url']}\n"
          f"listKey={list_key}\ncodeKeys={','.join(code_keys)}")


def use_key(store, args):
    list_key, code_keys = store.pins
    key = load_pem_private_key(args.file.read_bytes(), passphrase(False))
    role = "list" if public(key) == list_key else "code" if public(key) in code_keys else None
    require(role, "No build of OpenGGF knows this key.")
    print(f"{'Putting' if args.go else 'Would put'} this in service as the {role} key.")
    if args.go:
        store.install_key(role, pkcs8(key))
        store.sign(role, [b"OpenGGF store key test"])


def prepare(store, args):
    require(not store.pending, f"Revision {store.pending} is waiting: run upload, or discard it.")
    live = store.read(store.live) if store.live else None
    feed = args.build / "feed"
    require((feed / INDEX).is_file(), f"{args.build} is not a folder made by build.py.")
    built = {path.relative_to(feed).as_posix(): path.read_bytes() for path in feed.rglob("*") if path.is_file()}
    # build.py made these test keys, so this says that nothing changed since it checked the packages.
    settings = dict(re.findall(r"^-Dopenggf\.marketplace\.(\w+)=(.*)$", (args.build / "test-feed.args").read_text(), re.M))
    index = verify(built, settings["listKey"], settings["codeKeys"].split(","))
    index["revokedSha256"] = live[1]["revokedSha256"] if live else []
    published = {}
    for revision in store.revisions():
        for name, mod in mods(store.read(revision)[1]).items():
            published.setdefault(name, {})[mod["version"]] = mod["sha256"]
    problems = []
    for name, mod in mods(index).items():
        before = published.get(name, {})
        if mod["sha256"] in index["revokedSha256"]:
            problems.append(f"{name} {mod['version']} was withdrawn")
        elif before.get(mod["version"], mod["sha256"]) != mod["sha256"]:
            problems.append(f"{name} changed, but {mod['version']} is already published: give it a new version")
        elif any(number(version) > number(mod["version"]) for version in before):
            problems.append(f"{name} {mod['version']} is older than what players have")
    missing = set(mods(live[1])) - set(mods(index)) if live else set()
    problems += [f"{name} is published but not in this build: add --drop {name} to stop offering it"
                 for name in sorted(missing - set(args.drop))]
    require(not problems, "Not signed:\n  " + "\n  ".join(problems))
    stage(store, index, [built, live[0] if live else {}], args.go, code=True)
    if args.go:
        list_key, code_keys = store.pins
        print("Let the game check it, then run upload:\n\npython3 tools/modding/marketplace/build.py --verify "
              f"{store.home / 'revisions' / str(store.pending) / 'public'} --list-key {list_key} "
              f"--code-keys {','.join(code_keys)} --output NEW_FOLDER")


def without(index, unwanted):
    pairs = [pair for pair in zip(index["releases"], index["official"]) if not unwanted(pair[0])]
    left = {release["id"] for release, _ in pairs}
    for release, official in pairs:
        gone = set(official["requires"]) & (set(mods(index)) - left)
        require(not gone, f"{release['id']} needs {', '.join(sorted(gone))}. Name both.")
    index["releases"], index["official"] = [pair[0] for pair in pairs], [pair[1] for pair in pairs]


def withdraw(store, args):
    files, index = next_list(store)
    offered = mods(index)
    for name in args.mod:
        require(name in offered, f"{name} is not offered. Offered: {', '.join(sorted(offered))}")
    gone = [offered[name]["sha256"] for name in args.mod]
    without(index, lambda release: release["sha256"] in gone)
    index["revokedSha256"] += gone
    stage(store, index, [files], args.go)


def rollback(store, args):
    files, live = next_list(store)
    require(args.revision in store.revisions() and args.revision < store.live,
            f"Choose an earlier revision: {', '.join(str(each) for each in store.revisions())}")
    old, index = store.read(args.revision)
    # Newer versions stay with the players who have them, and a withdrawal is for good.
    index["revokedSha256"] = live["revokedSha256"]
    without(index, lambda release: release["sha256"] in live["revokedSha256"])
    stage(store, index, [old, files], args.go)


def discard(store, args):
    require(store.pending, "Nothing is waiting.")
    if store.settings.get("uploading"):
        require(store.live, f"Revision {store.pending} may be live already: run upload again.")
        compare(store.settings, store.read(store.live)[0], everything=False)
    print(f"{'Discarding' if args.go else 'Would discard'} revision {store.pending}.")
    if args.go:
        shutil.rmtree(store.home / "revisions" / str(store.pending))
        store.settings.pop("uploading", None)
        store.save()


def publish(store, go):
    revision = store.pending
    require(revision, "Nothing is waiting.")
    files, index = store.read(revision)
    require(expiry(index) - now() > WINDOW, "This revision was signed too long ago. Discard it and make it again.")
    show(store.read(store.live)[1] if store.live else None, index)
    retry = store.settings.get("uploading") == revision
    if store.live and not retry:
        compare(store.settings, store.read(store.live)[0], everything=False)  # Someone else's upload is never replaced.
    if not go:
        print(f"Would publish revision {revision} to {store.settings['url']}. Add --go.")
        return
    store.save(uploading=revision)
    host(store.settings).upload(files, f"OpenGGF mods revision {revision}")
    for delay in (0, 2, 5, 10, 20, 30):
        time.sleep(delay)
        try:
            compare(store.settings, files)
            break
        except Stop as late:
            reason = late
    else:
        raise Stop(f"Uploaded, but not confirmed ({reason}). Run upload again.")
    del store.settings["uploading"]
    store.save(live=revision)
    print(f"Revision {revision} is live. Every file on the site matches.")


def upload(store, args):
    publish(store, args.go)


def check(store, args):
    if args.pins:
        show_pins(store)
        return
    require(store.live, "Nothing is published yet.")
    files, index = store.read(store.live)
    compare(store.settings, files)
    show(index, index)
    left = (expiry(index) - now()).days
    print(f"Revision {store.live} is live and matches the archive. {left} days left; renewal starts at {WINDOW.days}.")
    if store.pending:
        print(f"Revision {store.pending} is waiting for upload.")
    require(left > 0, "The list has expired: players can't get mods until you run renew --go.")


def renew(store, args):
    require(store.live, "Nothing is published yet.")
    files, index = store.read(store.live)
    due = expiry(index) - WINDOW
    print(f"Revision {store.live} expires {index['expires']}. Renewal starts {stamp(due)}.")
    if store.settings.get("uploading"):
        publish(store, args.go)
        return
    if now() < due:
        compare(store.settings, files, everything=False)
        print("The live list matches the archive. Nothing to renew.")
        return
    # A revision that someone prepared and left is theirs to publish. It has its own new expiry date.
    require(not store.pending, f"Revision {store.pending} is waiting. Upload or discard it so that renewal can go on.")
    stage(store, index, [files], args.go)
    if args.go:
        publish(store, True)


def main(arguments=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--home", type=Path, default=HOME, help="the store's private folder")
    commands = parser.add_subparsers(dest="command", required=True)

    def command(run, name, *options, go=True):
        added = commands.add_parser(name)
        for option, settings in options:
            added.add_argument(option, **settings)
        if go:
            added.add_argument("--go", action="store_true", help="do it, instead of saying what would happen")
        added.set_defaults(run=run)

    command(setup, "setup", ("--url", {"required": True}), ("--project", {}), ("--account", {}),
            ("--directory", {"type": Path, "help": "rehearse with a folder which a local server offers"}))
    command(keys, "keys", ("--backup", {"type": Path, "required": True, "help": "an empty folder on a removable drive"}))
    command(use_key, "use-key", ("file", {"type": Path}))
    command(prepare, "prepare", ("build", {"type": Path}), ("--drop", {"action": "append", "default": []}))
    command(withdraw, "withdraw", ("mod", {"nargs": "+"}))
    command(rollback, "rollback", ("revision", {"type": int}))
    command(discard, "discard")
    command(upload, "upload")
    command(check, "check", ("--pins", {"action": "store_true", "help": "print the settings for a build"}), go=False)
    command(renew, "renew")
    args = parser.parse_args(arguments)
    os.umask(0o077)
    resource.setrlimit(resource.RLIMIT_CORE, (0, 0))
    if args.command == "setup":
        setup(None, args)
        return
    store = Store(args.home)
    with store.lock:
        args.run(store, args)


if __name__ == "__main__":
    try:
        main()
    except Stop as stop:
        sys.exit(f"Stopped: {stop}")
