#!/usr/bin/env python3
"""Make OpenGGF-mods.zip, every mod the store offers in one file for players without a connection.

    python3 tools/modding/marketplace/offline.py --output target/OpenGGF-mods.zip

The release workflow attaches it to each release while the checked-in store settings are filled in.
It downloads the live list and packages, checks every signature and hash, and holds no secrets.
Mods > Discover > Import reads the file. With empty settings this makes nothing.
"""
import argparse
import json
from pathlib import Path
import sys
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

sys.path.insert(0, str(Path(__file__).parent))
import settings  # noqa: E402
import store  # noqa: E402


def collect(pins):
    """The files of the live list by name, all verified."""
    files = {store.INDEX: store.fetch(pins, store.INDEX, 2 << 20), store.SIGNATURE: store.fetch(pins, store.SIGNATURE, 64)}
    list_keys, code_keys = pins["listKeys"].split(","), pins["codeKeys"].split(",")
    store.require(store.signed(list_keys, files[store.INDEX], files[store.SIGNATURE]), "No list key signed the live list.")
    index = json.loads(files[store.INDEX])
    store.require(index["releases"], "The store offers nothing.")
    store.require(store.expiry(index) > store.now(), "The live list has expired. Renew it first.")
    for release, official in zip(index["releases"], index["official"], strict=True):
        for name, item in ((f"previews/{official['cover']['sha256']}.png", official["cover"]),
                           (f"packages/{release['sha256']}.jar", release)):
            files[name] = store.fetch(pins, name, item["size"])
    return files, store.verify(files, list_keys, code_keys)


def write(files, output):
    with ZipFile(output, "x", ZIP_DEFLATED) as archive:
        for name, data in files.items():
            archive.writestr(ZipInfo(name, (1980, 1, 1, 0, 0, 0)), data, ZIP_DEFLATED)


def main(arguments=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args(arguments)
    pins = settings.load()
    if not pins["open"]:
        print("The store settings are empty, so there is no file to make.")
        return
    files, index = collect(pins)
    write(files, args.output)
    print(f"{args.output}: {len(index['releases'])} mods of revision {index['revision']}, "
          f"{args.output.stat().st_size / 1e6:.1f} MB")


if __name__ == "__main__":
    try:
        main()
    except (store.Stop, ValueError) as problem:
        sys.exit(f"Stopped: {problem}")
