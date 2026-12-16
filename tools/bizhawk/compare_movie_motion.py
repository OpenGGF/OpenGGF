#!/usr/bin/env python3
"""Check ordinary V5 cartridge rows against a power-on MovieEndpointProbe run.

Inputs are the original BK2, the probe's log and per-input gzip CSV, and a
fixture root. Origin: December 2026 release audit. This checks the reference
data only. It does not test engine replay or compare special-stage formats.
"""
import argparse
import gzip
import hashlib
import json
import re
import sys
from collections import Counter
from operator import itemgetter
from pathlib import Path

FIELDS = "x y x_sub y_sub x_speed y_speed g_speed angle air rolling routine status".split()
HEADER = ["input_index", "mode_hex", "zone_act_hex", *FIELDS, "partner_occupied",
          *("p2_" + name for name in FIELDS)]
SPECIAL = {"s1_special_stage", "s2_special_stage", "s3k_special_stage"}


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest().upper()


def read_probe(movie, log, motion):
    lines = log.read_text().splitlines()
    match = re.fullmatch(r"(s1|s2|kis2|s3k) ROM SHA1 ([0-9A-F]{40}) BK2 SHA256 "
                         r"([0-9A-F]{64}) inputs ([0-9]+)", lines[0] if lines else "")
    if not match or match[3] != sha256(movie):
        raise ValueError("missing or mismatched movie identity")
    count = int(match[4])
    if not count or not lines[-1].startswith(f"Completed {count} inputs, last mode "):
        raise ValueError("incomplete probe log")
    identities = [line for line in lines if line.startswith("Movement SHA256 ")]
    if identities != [f"Movement SHA256 {sha256(motion)}"]:
        raise ValueError("missing or mismatched movement digest")
    with gzip.open(motion, "rb") as stream:
        if stream.readline().decode().strip().split(",") != HEADER:
            raise ValueError("unexpected movement header")
        rows = stream.readlines()
    if len(rows) != count:
        raise ValueError(f"expected {count} movie inputs, got {len(rows)}")
    for i, row in enumerate(rows):
        cols = row.rstrip().split(b",")
        if len(cols) != len(HEADER) or int(cols[0]) != i or cols[15] not in (b"0", b"1"):
            raise ValueError(f"invalid probe record at input {i}")
    return rows


def selector(header, prefix):
    return itemgetter(*(header.index(prefix + ("status_byte" if k == "status" else k))
                        for k in FIELDS))


def state_start(folder, meta, movie_length):
    """Return the zero-based input that produced the first post-advance state."""
    offset = meta["bk2_frame_offset"]
    length = meta["trace_frame_count"]
    # S3KTraceCaptureRunner keeps the arm frame in this profile. Its input
    # column looks ahead to BK2[offset + row], which has not executed yet.
    # The probe samples immediately AFTER the previous completed input.
    arm_recorded = meta.get("trace_profile") == "aiz_end_to_end"
    if (type(offset) is not int or type(length) is not int
            or (arm_recorded and meta.get("game") != "s3k")
            or offset < int(arm_recorded) or length <= 0 or offset + length > movie_length):
        raise ValueError(f"{folder} is outside the input range or has an invalid capture profile")
    return offset - int(arm_recorded)


def compare(folder, meta, rows):
    start = state_start(folder, meta, len(rows))
    length = meta["trace_frame_count"]
    counts = Counter()
    first = {}

    def check(who, expected, actual):
        counts[who] += 1
        if expected == actual:
            return
        if expected[:10] != actual[:10]:
            counts[who + "_movement_differences"] += 1
        for field, a, b in zip(FIELDS, expected, actual, strict=True):
            if a != b:
                key = who + "." + field
                first.setdefault(key, (index, a.decode(), b.decode()))

    with gzip.open(folder / "physics.csv.gz", "rb") as stream:
        header = stream.readline().decode().strip().split(",")
        primary = selector(header, "player_")
        partner = selector(header, "sidekick_")
        frame = header.index("frame")
        p1 = header.index("player_present")
        p2 = header.index("sidekick_present")
        for ordinal, line in enumerate(stream):
            index = start + ordinal
            data = line.rstrip().split(b",")
            if (ordinal >= length or len(data) != len(header) or int(data[frame], 16) != ordinal
                    or data[p1] not in (b"0", b"1") or data[p2] not in (b"0", b"1")):
                raise ValueError(f"{folder} invalid V5 row {ordinal}")
            live = rows[index].rstrip().split(b",")
            if data[p1] == b"1":
                check("p1", primary(data), tuple(live[3:15]))
            if data[p2] != live[15]:
                first.setdefault("occupancy", (index, data[p2].decode(), live[15].decode()))
            elif data[p2] == b"1":
                check("p2", partner(data), tuple(live[16:28]))
            counts["rows"] += 1
    if counts["rows"] != length or not counts["p1"]:
        raise ValueError(f"{folder} incomplete or empty player reference")
    for field, (index, recorded, native) in first.items():
        print(f"{folder} row {index-start} after input {index} {field} "
              f"recorded {recorded} native {native}", file=sys.stderr)
    counts["different_fixtures"] += bool(first)
    return counts


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("movie", type=Path)
    parser.add_argument("log", type=Path)
    parser.add_argument("motion", type=Path)
    parser.add_argument("--root", type=Path, default=Path("src/test/resources/traces"))
    args = parser.parse_args()
    rows = read_probe(args.movie, args.log, args.motion)
    totals = Counter()
    digest = sha256(args.movie)
    for copy in args.root.rglob("*.bk2"):
        if copy.name == args.movie.name and sha256(copy) != digest:
            raise ValueError(f"{copy} has different movie bytes")
    for path in sorted(args.root.rglob("metadata.json")):
        meta = json.loads(path.read_bytes())
        source = meta.get("source_bk2")
        local = path.parent / args.movie.name
        if source != args.movie.name:
            if source or not local.is_file():
                continue
            if len(list(path.parent.glob("*.bk2"))) != 1:
                raise ValueError(f"{path} has no unambiguous movie")
        if meta.get("trace_schema") != 5:
            raise ValueError(f"{path} requires V5 metadata")
        if meta.get("trace_profile") in SPECIAL:
            totals["specials_excluded"] += 1
            continue
        totals.update(compare(path.parent, meta, rows))
        totals["fixtures"] += 1
    if not totals["fixtures"]:
        raise ValueError("no ordinary V5 fixtures found for the named movie")
    print(args.movie.name, json.dumps(dict(totals), sort_keys=True))
    return int(totals["different_fixtures"] != 0)


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, ValueError, KeyError, EOFError) as exc:
        sys.exit(f"Cannot compare movement records. {exc}")
