"""Restore original OpenSMPS-Deck scores with empty S3K instrument slots.

Imports are portable, redacted Deck archives. As in Mica and Talon, the
ordinary example build needs only Python, the editable scores and bank hex.
"""
import argparse
import hashlib
import json
from pathlib import Path
import zipfile

PROJECT = Path(__file__).resolve().parent
MUSIC = PROJECT / "tools/music"
SONGS = ("thirteen", "loose", "kettle", "mainspring", "supper")


def check(song, manifest, score, bank):
    data = json.loads(manifest)
    provenance = data["provenance"]
    if (data["package"]["id"] != song or data["profile"] != "portable"
            or data.get("driver", "s3k") != "s3k"
            or data["requires"] != {"stockAssets": True, "games": ["s3k"]}
            or provenance["containsRomDerivedData"] or provenance["containsRetailSongData"]
            or provenance["warnings"] or not data["source"]["redacted"]):
        raise ValueError(f"{song} must be an original redacted S3K package")
    for key, value in (("source", score), ("bank", bank)):
        if hashlib.sha256(value).hexdigest() != data[key]["sha256"]:
            raise ValueError(f"Stale {key} for {song}. Refresh the portable export.")
    for fill in data["bank"]["fills"]:
        start = fill["offset"]
        if bank[start:start + fill["length"]] != bytes(fill["length"]):
            raise ValueError(f"Expected empty voice slots in {song}")
    project = json.loads(score)
    for group in ("voices", "samples", "envelopes"):
        for asset in project[group]:
            if asset["origin"]["type"] != "stock" or "pcmBase64" in asset or "bytes" in asset:
                raise ValueError(f"{song} must reference instruments by ID")


def import_song(path):
    with zipfile.ZipFile(path) as package:
        manifest = package.read("manifest.json")
        score = package.read("source.smps.json")
        bank = package.read("track.bin")
        song = json.loads(manifest)["package"]["id"]
        if song not in SONGS or len(package.namelist()) != 3:
            raise ValueError(f"Unexpected export {path}")
    check(song, manifest, score, bank)
    MUSIC.mkdir(parents=True, exist_ok=True)
    (MUSIC / f"{song}.manifest.json").write_bytes(manifest)
    (MUSIC / f"{song}.smps.json").write_bytes(score)
    rows = (bank[i:i+24].hex(" ") for i in range(0, len(bank), 24))
    (MUSIC / f"{song}.bank.hex").write_text("\n".join(rows) + "\n", encoding="ascii")


def build(classes):
    for song in SONGS:
        manifest = (MUSIC / f"{song}.manifest.json").read_text(encoding="utf-8").encode()
        score = (MUSIC / f"{song}.smps.json").read_text(encoding="utf-8").encode()
        bank = bytes.fromhex((MUSIC / f"{song}.bank.hex").read_text(encoding="ascii"))
        check(song, manifest, score, bank)
        folder = classes / "audio/smps" / song
        folder.mkdir(parents=True, exist_ok=True)
        (folder / "manifest.json").write_bytes(manifest)
        (folder / "source.smps.json").write_bytes(score)
        (folder / "track.bin").write_bytes(bank)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("classes", type=Path, nargs="?")
    mode.add_argument("--import-songs", metavar="ARCHIVE", type=Path, nargs="+")
    args = parser.parse_args()
    if args.import_songs:
        for archive in args.import_songs:
            import_song(archive)
    else:
        build(args.classes)
