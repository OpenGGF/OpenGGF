#!/usr/bin/env python3
"""Locate regional title, special stage and movie assets on the user's three Sonic CD discs.

Run with --media-root <parent of USA, Japan, Europe> [--check]. Compare each
catalogued block to the actual retail program, resolving changed blocks at
their own labels. Output contains file offsets and lengths only.
Origin: Sonic CD regional player support, December 2026.
"""
from __future__ import annotations

import argparse
import csv
import re
import sys
from contextlib import ExitStack
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from retail_profiles import parse_cue
from special_stage_catalogue import mapping_tables
from stage_inventory import RawIso, require, unique

RESOURCES = Path(__file__).resolve().parents[2] / "src/main/resources/soniccd"
OUTPUT = RESOURCES / "regional-programs.tsv"


def read(disc: RawIso, name: str) -> bytes:
    entry = disc.files[name + ";1"]
    return disc.read(entry["lba"] * 2048, entry["size"])


def open_region(stack: ExitStack, root: Path, region: str) -> RawIso:
    cues = list((root / region).glob("*.cue"))
    require(len(cues) == 1, f"Expected one {region} CUE")
    cue = cues[0]
    track = (cue.parent / parse_cue(cue.read_text())[0]["file"]).resolve()
    require(track.is_relative_to(cue.parent.resolve()), f"{region}: track escapes media directory")
    disc = stack.enter_context(RawIso(track))
    # Main.asm:61-67. Do not accidentally generate a catalogue from a swapped pair of discs.
    market = {"USA": b"U", "Japan": b"J", "Europe": b"E"}[region]
    require(disc.read(0x1F0, 16).rstrip(b" \0") == market, f"{region}: wrong market in data header")
    return disc


def locate(file: str, usa: bytes, data: bytes, entries: dict) -> dict:
    ranges = {}
    for name, (start, size) in entries.items():
        if size == 0:
            continue
        block = usa[start:start + size]
        require(len(block) == size, f"{file}: truncated {name}")
        if block == data[start:start + size]:
            ranges[name] = start, size
        elif block in data:
            ranges[name] = unique(data, block, name), size

    if file == "TITLEM.MMD":
        # ObjCopyright (Title Screen/Objects/Copyright/Main.asm:7-19): oMap followed by tile $E6F0.
        opcode = re.escape(bytes.fromhex("217C")) + b"(....)" + re.escape(bytes.fromhex("0006 317C E6F0"))
        pointer, = re.findall(opcode, data, re.S)
        start = int.from_bytes(pointer, "big") - int.from_bytes(data[2:6], "big") + 0x100
        # One frame, a count and five bytes per piece.
        require(data[start:start + 2] == b"\x00\x02" and data[start + 2] == 3, "Copyright frame differs")
        ranges["mapSprCopyright"] = start, 18
        # Art_Copyright immediately precedes Art_TM (Title Screen/Main.asm:1901-1917).
        begin = sum(ranges["artMenuArrow"])
        end = ranges["artTm"][0]
        require(end - begin == 128 and data[begin:end] in usa, "Copyright art differs")
        ranges["artCopyright"] = begin, end - begin

    if file == "ENDING.MMD":
        # EndingEventData follows EndingTimeAttackData. EndingJapanTilesA is the five
        # rows of 30 words before EndingJapanTilesD (FMV/Main (Ending).asm).
        start = sum(ranges["endStillPicture"])
        stop = ranges["endFontBad"][0] - 5 * 30 * 2
        require(data[stop-2:stop] == b"\xff\xff" and stop > start, "Missing ending event terminator")
        ranges["endEvents"] = start, stop - start
        ranges["endTextBad"] = stop, 5 * 30 * 2

    if file == "SPSS__.BIN":
        # Zero-length catalogue rows are addresses. PAL relocates the dust and
        # Time Stone pointer graphs even where their animation contents match.
        for name, offset, _, _ in mapping_tables(data):
            ranges[name] = offset, 0
        # SonicArt starts the fixed 3D sprite section (Sub.asm:2691-2696).
        start, _ = entries["SonicArt"]
        stop = ranges["MapSpr_Sonic"][0]
        require(data[start:stop] == usa[start:stop] and start < stop, "Sonic art differs")
        ranges["SonicArt"] = start, 0

    if file == "SPMM__.MMD":
        # The USA-only Art_ExtraPlayersText is not loaded by the other releases.
        # DrawTilemaps (Special Stage/Main.asm:3707-3740) uses 12-byte records. The
        # map pointers move and Map_ExtraPlayersText is one cell wider.
        ranges["Art_ExtraPlayersText"] = 0, 0
        original, size = entries["Tilemaps"]
        start = original + ranges["NumTilesLower"][0] - entries["NumTilesLower"][0]
        for i in range(0, size, 12):
            a, b = original + i, start + i
            require(usa[a+4:a+8] == data[b+4:b+8] and usa[a+10:a+12] == data[b+10:b+12],
                    f"Tilemap {i // 12} differs")
        ranges["Tilemaps"] = start, size
        # Both LEAs select the actual compressed streams (Special Stage/Main.asm:152-159).
        # PAL changes the split, even though the combined length is the same.
        pattern = rb"\x41\xFA..\x0C\x39\x00\x05....\x66\x04\x41\xFA.."
        selection, = re.finditer(pattern, data, re.S)
        first, second = (pc + int.from_bytes(data[pc:pc + 2], "big", signed=True)
                         for pc in (selection.start() + 2, selection.start() + 16))
        end = ranges["Art_SS6BGWater"][0]
        require(first == sum(ranges["Art_UFO"]) and first < second < end,
                "Unexpected special stage demo extents")
        ranges["Stage1Demo"] = first, second - first
        ranges["Stage6Demo"] = second, end - second

    require(set(ranges) == set(entries), f"{file}: unresolved {set(entries) - set(ranges)}")
    for name, (start, size) in ranges.items():
        require(0 <= start <= start + size <= len(data), f"{file}: {name} out of bounds")
    return ranges


def generate(root: Path) -> str:
    files = {}
    for resource in ("program-assets", "fmv-assets", "special-stage-catalogue",
                     "timeattack-assets", "backupram-assets"):
        with (RESOURCES / (resource + ".tsv")).open() as stream:
            for row in csv.DictReader((line for line in stream if not line.startswith("#")), delimiter="\t"):
                file = row["file"].removesuffix(";1")
                if file in ("-", "layout"):
                    continue
                files.setdefault(file, {})[row["name"]] = int(row["offset"], 16), int(row["length"], 16)
    lines = ["# Generated by tools/soniccd/regional_program_catalogue.py. Hex file offsets and lengths.",
             "file\tname\tusa\tusaLength\tjapan\tjapanLength\teurope\teuropeLength"]
    with ExitStack() as stack:
        discs = [open_region(stack, root, region) for region in ("USA", "Japan", "Europe")]
        for file, entries in sorted(files.items()):
            usa, jp, eu = (read(d, file) for d in discs)
            if file in ("ATTACK.MMD", "BRAMINIT.MMD"):
                # These owners use the same label tables directly on all releases.
                # Verify each range even though the surrounding programs differ.
                for name, (start, size) in entries.items():
                    block = usa[start:start + size]
                    require(len(block) == size and block == jp[start:start + size] == eu[start:start + size],
                            f"{file}: shared {name} differs")
                continue
            if usa == jp == eu:
                continue
            japan = locate(file, usa, jp, entries)
            europe = locate(file, usa, eu, entries)
            for name, region in entries.items():
                if region != japan[name] or region != europe[name]:
                    values = (*region, *japan[name], *europe[name])
                    lines.append("\t".join([file, name, *(f"{value:X}" for value in values)]))
    return "\n".join(lines) + "\n"


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--media-root", type=Path, required=True)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    content = generate(args.media_root.expanduser())
    if args.check:
        require(OUTPUT.read_text() == content, f"Stale catalogue: {OUTPUT}")
    else:
        OUTPUT.write_text(content)
    print(f"{'Checked' if args.check else 'Wrote'} {OUTPUT.name}")


if __name__ == "__main__":
    main()
