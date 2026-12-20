"""Build High Tide's native SMPS package from the original score and its Deck export.

Normal example and creator-kit builds need only Python. After editing the score,
run this script with --export and the OpenSMPS-Deck headless jar to refresh the bank.
"""
import argparse
import base64
import hashlib
import json
from pathlib import Path
import subprocess
import tempfile
import zipfile


ROOT = Path(__file__).resolve().parent
SONG = ROOT / "tools/music/high-tide.smps.json"
BANK = ROOT / "tools/music/high-tide.bank.hex"
PACKAGE = Path("audio/smps/victory")


def export(deck, digest):
    with tempfile.TemporaryDirectory() as temp:
        archive = Path(temp) / "victory.smps.zip"
        subprocess.run(["java", "-jar", deck, "compile-package", SONG, archive, "--portable",
                        "--package-id", "victory", "--author", "OpenGGF contributors",
                        "--license", "MIT", "--no-source"], check=True)
        subprocess.run(["java", "-jar", deck, "validate-package", archive], check=True)
        with zipfile.ZipFile(archive) as package:
            bank = package.read("track.bin")
            manifest = package.read("manifest.json")
    # The project already holds the envelopes and samples. Only the compiled bank is extra.
    rows = [bank[i:i+24].hex(" ") for i in range(0, len(bank), 24)]
    BANK.write_text("\n".join([digest, *rows, ""]), encoding="ascii")
    (ROOT / "src/main/resources" / PACKAGE / "manifest.json").write_bytes(manifest)


def build(classes, score, digest):
    expected, bank = BANK.read_text(encoding="ascii").split("\n", 1)
    if expected != digest:
        raise SystemExit("High Tide changed. Run generate_resources.py --export <deck.jar> first.")
    out = classes / PACKAGE
    (out / "psg").mkdir(parents=True, exist_ok=True)
    (out / "dac").mkdir(exist_ok=True)
    (out / "track.bin").write_bytes(bytes.fromhex(bank))
    for i, envelope in enumerate(score["envelopes"], 1):
        (out / f"psg/asset-{i:03d}.bin").write_bytes(bytes(envelope["bytes"]))
    for i, sample in enumerate(score["samples"]):
        (out / f"dac/asset-{i:03d}.pcm").write_bytes(base64.b64decode(sample["pcmBase64"], validate=True))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("classes", type=Path, nargs="?")
    mode.add_argument("--export", type=Path, metavar="DECK_JAR")
    args = parser.parse_args()
    source = SONG.read_text(encoding="utf-8")
    digest = hashlib.sha256(source.encode()).hexdigest()
    if args.export:
        export(args.export, digest)
    else:
        build(args.classes, json.loads(source), digest)
