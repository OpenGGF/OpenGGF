"""Pack tools/engine_tables.json into the two tables the mod loads. Every build runs this; it needs only Python.

Usage: python3 examples/will-it-run/generate_resources.py <classes directory>

Writes willitrun/tables.bin (trigonometry, gamma, random numbers) and willitrun/info.bin (states, things, sprite
names, sounds, songs), read by core.Tables and info.Info, and META-INF/LICENSE. The JSON holds engine constants from id's GPL source
release, written by tools/gen_tables.py. Nothing in it comes from a WAD.
"""
import json
from pathlib import Path
import struct
import sys

PROJECT = Path(__file__).resolve().parent
SOURCE = PROJECT / "tools/engine_tables.json"


def ints(values):
    return struct.pack(f">{len(values)}i", *values)


def text(name):
    return bytes([len(name)]) + name.encode("ascii")


def pack(data):
    tables = b"".join(ints(data[key]) for key in ("finesine", "finetangent", "tantoangle"))
    tables += b"".join(bytes(level) for level in data["gamma"]) + bytes(data["random"])
    kinds = ("states", "things", "sprites", "sounds", "music")
    info = ints([len(data[kind]) for kind in kinds])
    info += b"".join(ints(row) for kind in ("states", "things") for row in data[kind])
    info += b"".join(text(name) for name in data["sprites"])
    info += b"".join(text(name) + ints(row) for name, *row in data["sounds"])
    info += b"".join(text(name) for name in data["music"])
    return {"tables.bin": tables, "info.bin": info}


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    out = Path(sys.argv[1]) / "willitrun"
    out.mkdir(parents=True, exist_ok=True)
    for name, content in pack(json.loads(SOURCE.read_text(encoding="ascii"))).items():
        (out / name).write_bytes(content)
    # The GPL asks for its text beside every copy, and the jar travels alone.
    notice = Path(sys.argv[1]) / "META-INF/LICENSE"
    notice.parent.mkdir(exist_ok=True)
    notice.write_bytes((PROJECT / "LICENSE").read_bytes())


if __name__ == "__main__":
    main()
