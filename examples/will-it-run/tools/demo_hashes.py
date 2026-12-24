#!/usr/bin/env python3
"""Turn reference demo states into the small file DemoSyncTest compares with.

Usage: python3 examples/will-it-run/tools/demo_hashes.py <iwad> <DEMO lump>=<state file> ...

A state file holds one line per level tic, printed by a Chocolate Doom 3.1.0 build with a dump added to G_Ticker;
willitrun.game.StateDump prints the same text. The result is src/test/resources/willitrun/demos/<SHA-1 of the
IWAD>.txt: for each demo its length, a 64-bit FNV-1a hash of every 35 lines, and its last line. No WAD data.
Origin: first made for the shareware Doom 1.9 and Freedoom 0.13.0 IWADs, 2026-12-24.
"""
from pathlib import Path
import hashlib
import sys

OUT = Path(__file__).resolve().parents[1] / "src/test/resources/willitrun/demos"
BLOCK = 35


def fnv(data):
    h = 0xcbf29ce484222325
    for b in data:
        h = (h ^ b) * 0x100000001b3 & 0xffffffffffffffff
    return f"{h:016x}"


def main():
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    wad = Path(sys.argv[1])
    out = [f"# {wad.name}: made by tools/demo_hashes.py"]
    for pair in sys.argv[2:]:
        demo, state = pair.split("=", 1)
        lines = [l for l in Path(state).read_text().splitlines() if not l.startswith("#")]
        out.append(f"demo {demo} {len(lines)}")
        hashes = [fnv("".join(l + "\n" for l in lines[i:i + BLOCK]).encode()) for i in range(0, len(lines), BLOCK)]
        out += [" ".join(hashes[i:i + 6]) for i in range(0, len(hashes), 6)]
        out.append(f"last {lines[-1]}")
    OUT.mkdir(parents=True, exist_ok=True)
    target = OUT / (hashlib.sha1(wad.read_bytes()).hexdigest() + ".txt")
    target.write_text("\n".join(out) + "\n")
    print(target)


main()
