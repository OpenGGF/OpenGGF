#!/usr/bin/env python3
"""The one reader of the marketplace settings for builds: src/main/resources/META-INF/openggf/marketplace.properties.

    python3 tools/modding/marketplace/settings.py              check the checked-in file
    python3 tools/modding/marketplace/settings.py --test TEXT  check a rehearsal's settings instead

Prints the settings as JSON with "open": true or false. Anything unclear is an error, so that no two
parts of a build can disagree on whether the marketplace is on.
"""
import argparse
import base64
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
FILE = ROOT / "src/main/resources/META-INF/openggf/marketplace.properties"
NAMES = ("url", "listKeys", "codeKeys", "redirectHosts")
SPKI = bytes.fromhex("302a300506032b6570032100")
# The game has the same two patterns in CatalogueSource. market-addresses.txt holds examples both must agree on.
ADDRESS = re.compile(r"https://([a-z0-9]([a-z0-9-]*[a-z0-9])?\.)*[a-z]([a-z0-9-]*[a-z0-9])?(:[1-9][0-9]{0,4})?/"
                     r"([A-Za-z0-9_-][A-Za-z0-9._-]*/)*")
HOST = re.compile(r"([a-z0-9]([a-z0-9-]*[a-z0-9])?\.)+[a-z]([a-z0-9-]*[a-z0-9])?")


def keys(name, text, test):
    found = text.split(",")
    for key in found:
        try:
            raw = base64.b64decode(key, validate=True)
        except ValueError:
            raw = b""
        if len(raw) != 44 or not raw.startswith(SPKI) or base64.b64encode(raw).decode() != key:
            raise ValueError(f"{name}: expected Base64 Ed25519 public keys separated by commas")
    if len(found) < 2 and not test:
        raise ValueError(f"{name}: a spare key must already be in the builds players have")
    return found


def address(text):
    """A marketplace address: lower-case HTTPS host, optional port, and a directory with a trailing slash."""
    found = ADDRESS.fullmatch(text)
    return bool(found) and int((found[4] or ":443")[1:]) <= 65535


def redirect_hosts(text):
    """Different host names separated by commas, or nothing."""
    hosts = text.split(",")
    return not text or all(HOST.fullmatch(host) for host in hosts) and len(set(hosts)) == len(hosts)


def parse(text, test=False):
    """The settings by name, plus "open". Raises ValueError for anything but four plain name=value lines.

    test: rehearsal settings, which need no spare keys and may use a server on this computer.
    """
    settings = {}
    for number, line in enumerate(text.split("\n"), 1):
        line = line.removesuffix("\r")
        if not line.strip() or line.startswith("#"):
            continue
        name, equals, value = line.partition("=")
        if not equals or name not in NAMES:
            raise ValueError(f"line {number}: expected one of {', '.join(NAMES)}, then = and a value")
        if name in settings:
            raise ValueError(f"line {number}: {name} is set twice")
        if not re.fullmatch(r"[!-\[\]-~]*", value):
            raise ValueError(f"line {number}: {name} has a space or a character which does not belong there")
        settings[name] = value
    missing = [name for name in NAMES if name not in settings]
    if missing:
        raise ValueError(f"missing: {', '.join(missing)}")
    settings["open"] = any(settings.values())
    if settings["open"]:
        if not address(settings["url"]):
            raise ValueError("url: expected an HTTPS directory with a trailing slash, in lower case")
        used = keys("listKeys", settings["listKeys"], test) + keys("codeKeys", settings["codeKeys"], test)
        if len(set(used)) != len(used):
            raise ValueError("a key is used twice; every key has one job")
        if not redirect_hosts(settings["redirectHosts"]):
            raise ValueError("redirectHosts: expected different host names separated by commas")
    return settings


def load(path=FILE):
    return parse(Path(path).read_text(encoding="utf-8"))


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--test", metavar="TEXT", help="the text of a rehearsal's settings, which need no spare keys")
    args = parser.parse_args()
    try:
        print(json.dumps(load() if args.test is None else parse(args.test, test=True)))
    except (OSError, ValueError) as problem:
        raise SystemExit(f"Marketplace settings: {problem}")


if __name__ == "__main__":
    main()
