#!/usr/bin/env python3
"""Sign and publish approved mods, and keep the published list alive.

Every command only says what it would do until you add --go. docs/project/marketplace-runbook.md
has the order to run them in and how to check each one.

    setup      choose the site and create it
    keys       make the list key, the code key and a spare of each
    spare      make one more spare key, for the next build of the game to know
    use-key    put a key from the backup into service
    prepare    sign a folder made by build.py as the next revision
    withdraw   take exact files, old or current, away from everyone, as the next revision
    rollback   list the mods of an earlier revision again, as the next revision
    upload     publish the next revision and compare what the site serves
    discard    forget a next revision which was not published
    restore    put the live revision back when someone else changed the site
    check      compare the live site with the archive (changes nothing)
    renew      give the live list a new expiry date when it is due; the timer runs this

A revision is saved before it is published and never changed, so an interrupted upload can be
repeated. Its number is never used again. Two keys sign: the code key, only in "prepare", vouches for
a mod's exact file, and the list key says what is offered. Renewing, withdrawing and rolling back need
only the list key. Renewing never changes what is offered.
"""

import argparse
import base64
from datetime import UTC, datetime, timedelta
from email.utils import parsedate_to_datetime
import fcntl
import getpass
import hashlib
import http.client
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

HOME = Path.home() / ".local/share/openggf-market"
TOKEN = Path.home() / ".config/openggf/cloudflare-pages-token"
WRANGLER = Path.home() / ".local/share/openggf-webzone-deploy/tools/node_modules/wrangler"
WRANGLER_VERSION = "4.171.0"
INDEX, SIGNATURE = "catalogue.json", "catalogue.sig"
# Online races compare this mod's results, so it only ever comes with the game. The game refuses it too.
GAME_ONLY = {"time-attack"}
LIFETIME, WINDOW = timedelta(days=84), timedelta(days=28)
HEADERS = b"""/catalogue.*
  Cache-Control: no-store
/packages/*
  Cache-Control: public, max-age=31536000, immutable
/previews/*
  Cache-Control: public, max-age=31536000, immutable
"""
# The site has this page from its first day, so that "no list yet" is an answer only our own site can give.
NO_FILE = b"The OpenGGF Marketplace has no such file."
MISSING = b"<!doctype html><title>Not found</title><p>" + NO_FILE + b"</p>\n"
# As in settings.py, which the builds use. market-addresses.txt holds the examples for both.
ADDRESS = re.compile(r"https://([a-z0-9]([a-z0-9-]*[a-z0-9])?\.)*[a-z]([a-z0-9-]*[a-z0-9])?(:[1-9][0-9]{0,4})?/"
                     r"([A-Za-z0-9_-][A-Za-z0-9._-]*/)*")


def address(text):
    found = ADDRESS.fullmatch(text)
    return bool(found) and int((found[4] or ":443")[1:]) <= 65535


class Stop(Exception):
    """A check failed. The message says what to do; nothing was published."""


class NotThere(Stop):
    """The site answered 404. Any other answer, or none, says nothing about what it holds."""

    def __init__(self, message, page):
        super().__init__(message)
        self.page = page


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


def outside(path):
    """Keys, backups and revisions never go where a commit could pick them up."""
    path = path.resolve()
    marks = [folder / ".git" for folder in (path, *path.parents)]
    require(not any(mark.is_file() or (mark / "HEAD").exists() for mark in marks), f"{path} is inside a Git checkout.")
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


def verify(files, list_keys, code_keys):
    """The list, every mod's signature, and every file it names. Returns the list."""
    require(INDEX in files and SIGNATURE in files, "There is no signed list here.")
    require(signed(list_keys, files[INDEX], files[SIGNATURE]), "No list key signed this list.")
    index = json.loads(files[INDEX])
    require(index["formatVersion"] == 3 and len(index["official"]) == len(index["releases"]), "Unexpected list format.")
    require(len(mods(index)) == len(index["releases"]), "A Marketplace ID is listed twice.")
    for release, official in zip(index["releases"], index["official"], strict=True):
        require(release["id"] not in GAME_ONLY, f"{release['id']} only ever comes with the game.")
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


class Market:
    """One private folder: settings with the public keys, encrypted keys, and every revision."""

    def __init__(self, home):
        self.home = outside(home)
        require(self.home.is_dir(), f"Run setup first: {self.home} does not exist.")
        private(self.home)
        self.lock = open(self.home / "lock", "w", encoding="ascii")
        try:
            fcntl.flock(self.lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            raise Stop("Another marketplace command is running.") from None
        # Only now, or this could be what a command which just ended has replaced.
        self.settings = json.loads((self.home / "market.json").read_bytes())

    def save(self, **changes):
        self.settings.update(changes)
        write(self.home / "market.json", json.dumps(self.settings, indent=2).encode() + b"\n")

    @property
    def pins(self):
        """The public list keys and code keys. Old ones stay, so that what they signed stays valid."""
        require("listKeys" in self.settings, "Run keys first.")
        return self.settings["listKeys"], self.settings["codeKeys"]

    def revisions(self):
        folder = self.home / "revisions"
        return sorted(int(path.name) for path in folder.iterdir() if path.name.isdigit()) if folder.is_dir() else []

    @property
    def live(self):
        """The last revision whose upload was confirmed, or 0."""
        return self.settings.get("live", 0)

    @property
    def given_up(self):
        """Discarded after an upload was tried. A player may have seen them, so they stay in the archive."""
        return self.settings.get("givenUp", [])

    @property
    def pending(self):
        newer = [number for number in self.revisions() if number > self.live and number not in self.given_up]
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
        result = subprocess.run(["systemd-creds", "encrypt", "--user", f"--name=openggf-market-{role}", "-", "-"],
                                input=der, capture_output=True, env=session(), check=False)
        require(result.returncode == 0, "systemd-creds could not encrypt the key.")
        write(self.home / "keys" / f"{role}.cred", result.stdout)

    def sign(self, role, messages):
        path = private(self.home / "keys" / f"{role}.cred")
        name = f"openggf-market-{role}"
        result = subprocess.run([
            "systemd-run", "--user", "--quiet", "--pipe", "--wait", "--collect", "-p", "PrivateNetwork=yes",
            "-p", "RestrictAddressFamilies=AF_UNIX", "-p", "UMask=0077", "-p", "NoNewPrivileges=yes",
            "-p", "LimitCORE=0", "-p", "RuntimeMaxSec=60", "-p", f"LoadCredentialEncrypted={name}:{path}",
            "/usr/bin/python3", "-I", "-B", "-c", SIGNER, name],
            input=json.dumps([b64(message) for message in messages]).encode(), capture_output=True, timeout=90,
            env=session(), check=False)
        require(result.returncode == 0, f"Signing with the {role} key failed. Is this the account that made it?")
        public, *signatures = json.loads(result.stdout)
        list_keys, code_keys = self.pins
        require(public in (list_keys if role == "list" else code_keys), f"The {role} key is not a pinned one.")
        return signatures


class Directory:
    """Rehearsal: publish into a folder which a web server on this computer offers."""

    def __init__(self, settings):
        self.folder = Path(settings["directory"])

    def create(self, go):
        if go:
            self.folder.mkdir(parents=True, exist_ok=True)

    def ours(self, name, page):
        return self.folder.is_dir() and not (self.folder / name).exists()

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

    def ours(self, name, page):
        return NO_FILE in page

    def upload(self, files, marker):
        require(json.loads((WRANGLER / "package.json").read_bytes())["version"] == WRANGLER_VERSION,
                "Review the changed uploader before you use it.")
        with tempfile.TemporaryDirectory(prefix="openggf-market-", dir=HOME.parent) as work:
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
        require(result.returncode == 0, "The upload was not confirmed. Run the same command again: nothing is lost.")


def host(settings):
    return (Directory if "directory" in settings else Pages)(settings)


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def fetch(settings, name, limit):
    request = Request(settings["url"] + name, headers={"User-Agent": "OpenGGF-Market-Check/1.0",
                                                       "Accept-Encoding": "identity", "Cache-Control": "no-cache"})
    try:
        with build_opener(ProxyHandler({}), NoRedirect()).open(request, timeout=60) as response:
            data = response.read(limit + 1)
            if name == INDEX and response.headers.get("Date"):
                skew = abs(now() - parsedate_to_datetime(response.headers["Date"]))
                require(skew < timedelta(minutes=5), "This computer's clock is wrong.")
            return data
    except (OSError, http.client.HTTPException) as failure:
        reason = f"{settings['url']}{name}: {getattr(failure, 'reason', '') or failure or type(failure).__name__}"
        if isinstance(failure, urllib.error.HTTPError) and failure.code == 404:
            raise NotThere(reason, failure.read(1 << 16)) from None
        raise Stop(reason) from None


def nothing_there(settings, tried):
    """Stops unless our own site says it has no list, or serves the first one from an upload which broke off."""
    for name in (INDEX, SIGNATURE):
        try:
            data = fetch(settings, name, len(tried[name]) if tried else 0)
        except NotThere as answer:
            require(host(settings).ours(name, answer.page), f"{answer}, but not from our own site. Is the address set up?")
        else:
            require(tried and data == tried[name], "The site already serves a list from somewhere else.")


def serves(settings, *allowed):
    """Stops unless the site's list is one of these, byte for byte. Halfway through an upload it can be a mix."""
    for name in (INDEX, SIGNATURE):
        require(fetch(settings, name, max(len(files[name]) for files in allowed)) in [files[name] for files in allowed],
                f"The site's {name} is not what revision {json.loads(allowed[0][INDEX])['revision']} holds. "
                "Someone else changed the site: find out who before you do anything else.")


def compare(settings, files):
    """What players download, byte for byte."""
    for name in sorted(files, key=lambda item: not item.startswith("catalogue")):
        if name in ("_headers", "404.html"):
            continue
        require(fetch(settings, name, len(files[name])) == files[name],
                f"The site's {name} is not what revision {json.loads(files[INDEX])['revision']} holds.")


def only_a_new_date(before, after):
    """Whether two lists offer and withdraw exactly the same."""
    return before | {"revision": after["revision"], "expires": after["expires"]} == after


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


def stage(market, index, sources, go, code=False):
    """Signs a list as the next revision and saves it. Files come from the sources, by name."""
    revision = max([market.settings.get("last", 0), *market.revisions()]) + 1
    live = market.read(market.live) if market.live else None
    index["revision"] = revision
    index["expires"] = stamp(now().replace(hour=0, minute=0, second=0, microsecond=0) + LIFETIME)
    print(f"Revision {revision}, after {market.live or 'nothing'}:")
    show(live and live[1], index)
    if not go:
        print("Nothing was signed. Add --go to sign and save it.")
        return
    if code:
        found = market.sign("code", [statement(*pair) for pair in zip(index["releases"], index["official"])])
        for official, signature in zip(index["official"], found, strict=True):
            official["signature"] = signature
    files = {"_headers": HEADERS, "404.html": MISSING, INDEX: encode(index)}
    files[SIGNATURE] = base64.b64decode(market.sign("list", [files[INDEX]])[0])
    wanted = [f"packages/{mod['sha256']}.jar" for mod in index["releases"]]
    wanted += [f"previews/{official['cover']['sha256']}.png" for official in index["official"]]
    # A player who read the last list a moment ago can still finish that download.
    wanted += [f"packages/{mod['sha256']}.jar" for mod in (live[1]["releases"] if live else [])
               if mod["sha256"] not in index["revokedSha256"]]
    for name in wanted:
        files[name] = next(source[name] for source in sources if name in source)
    market.save(last=revision)
    market.add(revision, files)
    print(f"Saved revision {revision}. Nothing is live yet.")


def next_list(market):
    require(market.live, "Nothing is published yet.")
    require(not market.pending, f"Revision {market.pending} is waiting: run upload, or discard it.")
    return market.read(market.live)


def setup(_, args):
    file = outside(args.home) / "market.json"
    url = args.url.rstrip("/") + "/"
    require(address(url), "The game only reads https:// addresses in lower case, with a port up to 65535.")
    require(bool(args.directory) != bool(args.project and args.account), "Give --project and --account, or --directory.")
    settings = {"url": url} | ({"directory": str(args.directory.absolute())} if args.directory
                               else {"project": args.project, "account": args.account})
    unfinished = file.exists() and json.loads(file.read_bytes()) == settings
    require(unfinished or not file.exists(), f"{args.home} is already set up.")
    if not unfinished:
        host(settings).create(args.go)
    print(f"{'Using' if args.go else 'Would use'} {args.home} for {url}")
    if args.go:
        args.home.mkdir(mode=0o700, parents=True, exist_ok=True)
        write(file, encode(settings))
        host(settings).upload({"_headers": HEADERS, "404.html": MISSING}, "OpenGGF mods, no list yet")
        write(file, json.dumps(settings | {"ready": True}, indent=2).encode() + b"\n")
        print("The site is there, without a list.")


def passphrase(again):
    first = getpass.getpass("Backup passphrase: ")
    require(len(first) >= 12, "Use at least 12 characters.")
    require(not again or getpass.getpass("The same again: ") == first, "They differ.")
    return first.encode()


def public(key):
    return b64(key.public_key().public_bytes(Encoding.DER, PublicFormat.SubjectPublicKeyInfo))


def pkcs8(key):
    return key.private_bytes(Encoding.DER, PrivateFormat.PKCS8, NoEncryption())


def make(market, args, roles):
    """New keys, written to the backup and read back. Nothing else holds them yet."""
    backup = outside(args.backup)
    require(backup.is_dir() and not any(backup.iterdir()), f"{backup} must be an empty folder.")
    require(not backup.is_relative_to(market.home), "Keep the backup away from the marketplace.")
    if os.stat(backup).st_dev == os.stat(market.home).st_dev:
        print("Note: the backup is on the same drive as the marketplace. Use a removable one for the real keys.")
    print(f"{'Making' if args.go else 'Would make'} {', '.join(roles)} in {backup}.")
    if not args.go:
        return {}
    phrase = passphrase(True)
    made = {role: Ed25519PrivateKey.generate() for role in roles}
    for role, key in made.items():
        file = backup / f"openggf-market-{role}.pem"
        write(file, key.private_bytes(Encoding.PEM, PrivateFormat.PKCS8, BestAvailableEncryption(phrase)))
        require(public(load_pem_private_key(file.read_bytes(), phrase)) == public(key), "The backup does not read back.")
    return made


def keys(market, args):
    require("listKeys" not in market.settings, "This marketplace has its keys. To add one, use spare.")
    made = make(market, args, ("list", "list-spare", "code", "code-spare"))
    if not made:
        return
    pins = {f"{role}Keys": [public(made[role]), public(made[f"{role}-spare"])] for role in ("list", "code")}
    market.settings.update(pins)
    for role in ("list", "code"):
        market.install_key(role, pkcs8(made[role]))
        market.sign(role, [b"OpenGGF marketplace key test"])
    market.save(**pins)
    print("Both keys sign, and the backup reads back. Take the backup away from this computer: "
          "the spare keys are only there.")
    show_pins(market)


def spare(market, args):
    known = dict(zip(("listKeys", "codeKeys"), market.pins))[f"{args.role}Keys"]
    made = make(market, args, (f"{args.role}-spare",))
    if made:
        market.save(**{f"{args.role}Keys": [*known, public(made[f"{args.role}-spare"])]})
        print("Ship these settings in the next build of the game. Builds before it do not know the new key, "
              "so do not use it until players have moved on.")
        show_pins(market)


def show_pins(market):
    list_keys, code_keys = market.pins
    print(f"For src/main/resources/META-INF/openggf/marketplace.properties:\n\nurl={market.settings['url']}\n"
          f"listKeys={','.join(list_keys)}\ncodeKeys={','.join(code_keys)}\nredirectHosts=")


def use_key(market, args):
    list_keys, code_keys = market.pins
    key = load_pem_private_key(args.file.read_bytes(), passphrase(False))
    role = "list" if public(key) in list_keys else "code" if public(key) in code_keys else None
    require(role, "No build of OpenGGF knows this key.")
    print(f"{'Putting' if args.go else 'Would put'} this in service as the {role} key.")
    if args.go:
        market.install_key(role, pkcs8(key))
        market.sign(role, [b"OpenGGF marketplace key test"])


def owners(index):
    """Format 3 puts the public creator credit in whatsNew. Ignore ordinary release notes."""
    result = {}
    for mod, details in zip(index["releases"], index["official"], strict=True):
        news = details["whatsNew"]
        result[mod["id"]] = (news if news.startswith("Player-made by ") else "", mod["authors"])
    return result


def every_file(market, proposed=None):
    """Each file ever listed: {mod: {version: digest}}."""
    published = {}
    for revision in market.revisions():
        index = market.read(revision)[1]
        if proposed:
            for name, before in owners(index).items():
                if name in proposed:
                    require(before == proposed[name],
                            f"{name}: owner in revision {revision} was {before!r}, proposed {proposed[name]!r}.")
        for name, mod in mods(index).items():
            published.setdefault(name, {})[mod["version"]] = mod["sha256"]
    return published


def prepare(market, args):
    require(not market.pending, f"Revision {market.pending} is waiting: run upload, or discard it.")
    live = market.read(market.live) if market.live else None
    feed = args.build / "feed"
    require((feed / INDEX).is_file(), f"{args.build} is not a folder made by build.py.")
    built = {path.relative_to(feed).as_posix(): path.read_bytes() for path in feed.rglob("*") if path.is_file()}
    # build.py made these test keys, so this says that nothing changed since it checked the packages.
    settings = dict(re.findall(r"^-Dopenggf\.marketplace\.(\w+)=(.*)$", (args.build / "test-feed.args").read_text(), re.M))
    index = verify(built, settings["listKeys"].split(","), settings["codeKeys"].split(","))
    index["revokedSha256"] = live[1]["revokedSha256"] if live else []
    published = every_file(market, owners(index))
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
    stage(market, index, [built, live[0] if live else {}], args.go, code=True)
    if args.go:
        list_keys, code_keys = market.pins
        print("Let the game check it, then run upload:\n\npython3 tools/modding/marketplace/build.py --verify "
              f"{market.home / 'revisions' / str(market.pending) / 'public'} --list-keys {','.join(list_keys)} "
              f"--code-keys {','.join(code_keys)} --output NEW_FOLDER")


def without(index, unwanted):
    pairs = [pair for pair in zip(index["releases"], index["official"]) if not unwanted(pair[0])]
    left = {release["id"] for release, _ in pairs}
    for release, official in pairs:
        gone = set(official["requires"]) & (set(mods(index)) - left)
        require(not gone, f"{release['id']} needs {', '.join(sorted(gone))}. Name both.")
    index["releases"], index["official"] = [pair[0] for pair in pairs], [pair[1] for pair in pairs]


def withdraw(market, args):
    files, index = next_list(market)
    listed = {release["sha256"] for release in index["releases"]}
    known = {digest: f"{name} {version}" for name, versions in every_file(market).items()
             for version, digest in versions.items()}
    for digest in args.sha256:
        choices = "".join(f"\n  {each}  {what}{' (offered now)' if each in listed else ''}" for each, what in known.items()
                          if each not in index["revokedSha256"] and what.split()[0] == digest)
        require(digest in known, f"Name the exact file by its SHA-256:{choices}" if choices
                else f"{digest} was never published here.")
        require(digest not in index["revokedSha256"], f"{known[digest]} is already withdrawn.")
        print(f"Withdrawing {known[digest]}, {'offered now' if digest in listed else 'an older file'}.")
    without(index, lambda release: release["sha256"] in args.sha256)
    index["revokedSha256"] += sorted(set(args.sha256))
    stage(market, index, [files], args.go)


def rollback(market, args):
    files, live = next_list(market)
    earlier = [each for each in market.revisions() if each < market.live and each not in market.given_up]
    require(args.revision in earlier, f"Choose an earlier revision: {', '.join(map(str, earlier))}")
    old, index = market.read(args.revision)
    # Newer versions stay with the players who have them, and a withdrawal is for good.
    index["revokedSha256"] = live["revokedSha256"]
    without(index, lambda release: release["sha256"] in live["revokedSha256"])
    stage(market, index, [old, files], args.go)


def discard(market, args):
    revision = market.pending
    require(revision, "Nothing is waiting.")
    tried = market.settings.get("uploading") == revision
    if tried:
        require(market.live, f"Revision {revision} may be live already: run upload again.")
        files, index = market.read(market.live)
        serves(market.settings, files)
        # A player who saw the withdrawal refuses every later list without it.
        require(market.read(revision)[1]["revokedSha256"] == index["revokedSha256"],
                f"Revision {revision} withdraws a file and may have been seen: run upload again.")
    print(f"{'Discarding' if args.go else 'Would discard'} revision {revision}. Its number is not used again.")
    if args.go:
        market.settings.pop("uploading", None)
        if tried:
            market.save(givenUp=[*market.given_up, revision])
        else:
            market.save()
            shutil.rmtree(market.home / "revisions" / str(revision))


def send(market, files, revision):
    host(market.settings).upload(files, f"OpenGGF mods revision {revision}")
    for delay in (0, 2, 5, 10, 20, 30):
        time.sleep(delay)
        try:
            return compare(market.settings, files)
        except Stop as late:
            reason = late
    raise Stop(f"Uploaded, but not confirmed ({reason}). Run the same command again.")


def publish(market, go):
    revision = market.pending
    require(revision, "Nothing is waiting.")
    files, index = market.read(revision)
    require(expiry(index) - now() > WINDOW, "This revision was signed too long ago. Discard it and make it again.")
    live = market.read(market.live) if market.live else None
    show(live and live[1], index)
    # What the site serves now is ours, or this very revision from an upload that broke off.
    tried = [files] if market.settings.get("uploading") == revision else []
    if live:
        serves(market.settings, live[0], *tried)
    else:
        nothing_there(market.settings, tried and files)
    if not go:
        print(f"Would publish revision {revision} to {market.settings['url']}. Add --go.")
        return
    market.save(uploading=revision)
    send(market, files, revision)
    del market.settings["uploading"]
    market.save(live=revision)
    print(f"Revision {revision} is live. Every file on the site matches.")


def upload(market, args):
    publish(market, args.go)


def restore(market, args):
    """The only command which overwrites what someone else put there, and only with what was live before."""
    require(market.live, "Nothing is published yet.")
    files, index = market.read(market.live)
    show(index, index)
    print(f"{'Putting' if args.go else 'Would put'} revision {market.live} back on {market.settings['url']}.")
    if args.go:
        send(market, files, market.live)
        print("Every file on the site matches.")


def check(market, args):
    if args.pins:
        show_pins(market)
        return
    require(market.live, "Nothing is published yet.")
    files, index = market.read(market.live)
    compare(market.settings, files)
    show(index, index)
    left = (expiry(index) - now()).days
    print(f"Revision {market.live} is live and matches the archive. {left} days left; renewal starts at {WINDOW.days}.")
    if market.pending:
        print(f"Revision {market.pending} is waiting for upload.")
    require(left > 0, "The list has expired: players can't get mods until you run renew --go.")


def renew(market, args):
    """The timer's command. It extends the date of exactly what is live, and stops at anything else."""
    require(market.live, "Nothing is published yet.")
    files, index = market.read(market.live)
    due = now() if args.now else expiry(index) - WINDOW
    print(f"Revision {market.live} expires {index['expires']}. Renewal starts {'now' if args.now else stamp(due)}.")
    waiting = market.pending
    tried = waiting and market.settings.get("uploading") == waiting
    if waiting and (tried or now() >= due):
        require(only_a_new_date(index, market.read(waiting)[1]),
                f"Revision {waiting} {'was sent but not confirmed' if tried else 'is waiting'}, and it changes more "
                "than the date. A person must upload or discard it before renewal can go on.")
        publish(market, args.go)
        return
    serves(market.settings, files)
    if now() < due:
        print("The live list matches the archive. Nothing to renew.")
        return
    stage(market, index, [files], args.go)
    if args.go:
        publish(market, True)


def main(arguments=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--home", type=Path, default=HOME, help="the marketplace's private folder")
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
    command(spare, "spare", ("role", {"choices": ("list", "code")}),
            ("--backup", {"type": Path, "required": True, "help": "an empty folder on a removable drive"}))
    command(use_key, "use-key", ("file", {"type": Path}))
    command(prepare, "prepare", ("build", {"type": Path}), ("--drop", {"action": "append", "default": []}))
    command(withdraw, "withdraw", ("sha256", {"nargs": "+", "help": "a mod's ID lists its files"}))
    command(rollback, "rollback", ("revision", {"type": int}))
    command(discard, "discard")
    command(upload, "upload")
    command(restore, "restore")
    command(check, "check", ("--pins", {"action": "store_true", "help": "print the settings for a build"}), go=False)
    command(renew, "renew", ("--now", {"action": "store_true", "help": "before it is due, to sign with a changed key"}))
    args = parser.parse_args(arguments)
    os.umask(0o077)
    resource.setrlimit(resource.RLIMIT_CORE, (0, 0))
    if args.command == "setup":
        setup(None, args)
        return
    market = Market(args.home)
    with market.lock:
        args.run(market, args)


if __name__ == "__main__":
    try:
        main()
    except Stop as stop:
        sys.exit(f"Stopped: {stop}")
