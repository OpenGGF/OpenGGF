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
# Clip boundaries in Deck ticks. The suffix is the first bar heard.
ENTRANCES = {
    "thirteen-9": ("thirteen", 576), "thirteen-21": ("thirteen", 1440),
    "loose-9": ("loose", 768), "loose-13": ("loose", 1152),
    "kettle-9": ("kettle", 576), "kettle-13": ("kettle", 864),
    "mainspring-9": ("mainspring", 768), "mainspring-17": ("mainspring", 1536),
}


def score_for(song):
    """Rotate whole phrases before export. The runtime only starts ordinary songs."""
    base, offset = ENTRANCES.get(song, (song, 0))
    score = (MUSIC / f"{base}.smps.json").read_text(encoding="utf-8")
    if not offset:
        return score.encode()
    project = json.loads(score)
    end = project["loop"]["endTick"]
    if project["loop"]["startTick"] != 0 or offset >= end:
        raise ValueError(f"{song} needs a complete loop")
    for clip in project["clips"]:
        clip["startTick"] = (clip["startTick"] - offset) % end
        if clip["startTick"] + clip["lengthTicks"] > end:
            raise ValueError(f"{song} cuts across {clip['id']}")
    return (json.dumps(project, indent=2, ensure_ascii=False) + "\n").encode()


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
        if song not in (*SONGS, *ENTRANCES) or len(package.namelist()) != 3:
            raise ValueError(f"Unexpected export {path}")
    check(song, manifest, score, bank)
    if song in ENTRANCES and score != score_for(song):
        raise ValueError(f"Regenerate {song} from its original score with --entrances")
    MUSIC.mkdir(parents=True, exist_ok=True)
    (MUSIC / f"{song}.manifest.json").write_bytes(manifest)
    if song in SONGS:
        (MUSIC / f"{song}.smps.json").write_bytes(score)
    rows = (bank[i:i+24].hex(" ") for i in range(0, len(bank), 24))
    (MUSIC / f"{song}.bank.hex").write_text("\n".join(rows) + "\n", encoding="ascii")


def build(classes):
    for song in (*SONGS, *ENTRANCES):
        manifest = (MUSIC / f"{song}.manifest.json").read_text(encoding="utf-8").encode()
        score = score_for(song)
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
    mode.add_argument("--entrances", metavar="DIRECTORY", type=Path)
    args = parser.parse_args()
    if args.import_songs:
        for archive in args.import_songs:
            import_song(archive)
    elif args.entrances:
        args.entrances.mkdir(parents=True, exist_ok=True)
        for song in ENTRANCES:
            (args.entrances / f"{song}.smps.json").write_bytes(score_for(song))
    else:
        build(args.classes)
