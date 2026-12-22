"""Rebuild the MICA and TALON music from portable OpenSMPS-Deck exports.

The .bank.hex files hold the compiled arrangements with zeroed voice slots.
The only embedded sounds are the original percussion and envelopes in the
editable score. The engine fills each stock reference from the player's ROM.
"""
import argparse
import base64
import hashlib
import io
import json
from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parent
FULL_SONG = "run-into-the-sunshine"
SONGS = ("sunshine-s1", "sunshine-s2", "sunshine-s3", "sunshine-s3k", FULL_SONG)


def verified(data, entry):
    if hashlib.sha256(data).hexdigest() != entry["sha256"]:
        raise ValueError(f"Stale {entry['path']}. Refresh the matching Deck export.")
    return data


def song_files(song, project=ROOT):
    """Restore one portable package using only its checked-in score, bank and metadata."""
    music = project / "tools/music"
    manifest = json.loads((music / f"{song}.manifest.json").read_text(encoding="utf-8"))
    raw = (music / f"{song}.smps.json").read_text(encoding="utf-8").encode()
    score = json.loads(raw)
    bank = bytes.fromhex((music / f"{song}.bank.hex").read_text(encoding="ascii"))
    provenance = manifest["provenance"]
    if (manifest["profile"] != "portable" or manifest["package"]["id"] != song
            or not manifest["source"]["redacted"] or provenance["containsRomDerivedData"]
            or provenance["containsRetailSongData"] or provenance["warnings"]):
        raise ValueError(f"Expected an original portable score for {song}")
    for fill in manifest["bank"]["fills"]:
        start = fill["offset"]
        if bank[start:start + fill["length"]] != bytes(fill["length"]):
            raise ValueError(f"Expected an empty stock voice slot in {song}")
    for group in ("voices", "envelopes", "samples"):
        for item in score[group]:
            if item.get("origin", {}).get("ref") and ("bytes" in item or "pcmBase64" in item):
                raise ValueError(f"Unredacted cartridge data in {song}")

    # Keep the full notice with the score even when the package travels alone.
    manifest["package"]["rights"]["notes"] = (project / "LICENSE").read_text(encoding="utf-8")
    files = {
        "manifest.json": (json.dumps(manifest, ensure_ascii=False, indent=2) + "\n").encode(),
        "track.bin": verified(bank, manifest["bank"]),
    }
    envelopes = {item["id"]: item for item in score["envelopes"]}
    samples = {item["id"]: item for item in score["samples"]}
    for asset in manifest["assets"]:
        if asset["origin"]["type"] == "stock":
            continue
        if asset["origin"]["type"] != "original":
            raise ValueError(f"Unexpected asset origin in {song}")
        if asset["kind"] == "PSG_VOLUME":
            data = bytes(envelopes[asset["id"]]["bytes"])
            path = f"psg/asset-{int(asset['key'].split('/')[1]) + 1:03d}.bin"
        elif asset["kind"] == "DAC_SAMPLE":
            data = base64.b64decode(samples[asset["id"]]["pcmBase64"], validate=True)
            path = f"dac/asset-{int(asset['key'].split('/')[1]):03d}.pcm"
        else:
            raise ValueError(f"Unexpected embedded asset in {song}")
        if path != asset["path"]:
            raise ValueError(f"Unexpected asset path in {song}")
        files[path] = verified(data, asset)
    files["source.smps.json"] = verified(raw, manifest["source"])
    return files


def portable_song(project=ROOT):
    """Deck requires stored entries with Unix time zero in both ZIP headers."""
    output = io.BytesIO()
    with zipfile.ZipFile(output, "w") as archive:
        for name, data in song_files(FULL_SONG, project).items():
            info = zipfile.ZipInfo(name)
            info.create_system = 0
            info.extra = bytes.fromhex("55 54 05 00 01 00 00 00 00")  # Extended timestamp, mtime 0.
            archive.writestr(info, data)
    return output.getvalue()


def build(classes):
    for song in SONGS:
        for name, data in song_files(song).items():
            path = classes / "audio/smps" / song / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("classes", type=Path, nargs="?")
    mode.add_argument("--portable", type=Path, metavar="DIRECTORY", help="write a Deck package")
    args = parser.parse_args()
    if args.portable:
        args.portable.mkdir(parents=True, exist_ok=True)
        output = args.portable / f"{FULL_SONG}.smps.zip"
        output.write_bytes(portable_song())
        print(output)
    else:
        build(args.classes)
