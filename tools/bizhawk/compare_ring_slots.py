#!/usr/bin/env python3
"""Compare dropped rings by physical input and slot, then by completed step.

Inputs are MovieEndpointProbe outputs, the original BK2, installed V5 segments
and RingSlotAudit CSVs. Origin: the December 2026 release audit. Read-only.
"""
import argparse
import csv
import gzip
import json
import re
import sys
import zlib
from collections import Counter
from pathlib import Path

from compare_movie_motion import SPECIAL, sha256, state_start
from compare_spill_motion import ROM_SHA1, native

HEADER = "row,slot,x,y,x_speed,y_speed,x_sub,y_sub,phase,state".split(",")
STATES = {0: "pending", 2: "moving", 4: "spark", 6: "spark", 8: "spark"}


def capture(log, rings, movie):
    lines = log.read_text().splitlines()
    identity = re.fullmatch(r"(\w+) ROM SHA1 ([A-F0-9]{40}) BK2 SHA256 ([A-F0-9]{64}) inputs (\d+)",
                            lines[0] if lines else "")
    if (not identity or identity[3] != sha256(movie) or identity[1] not in ROM_SHA1
            or sum(" ROM SHA1 " in s for s in lines) != 1):
        raise ValueError(f"wrong movie or missing identity in {log}")
    game, count = identity[1], int(identity[4])
    if (not count or not re.fullmatch(rf"Completed {count} inputs, last mode 0x[0-9A-F]{{2}}", lines[-1])
            or sum(s.startswith("Completed ") for s in lines) != 1):
        raise ValueError(f"incomplete capture in {log}")
    clocks, slots, _ = native(log, rings, count, game=game, all_states=True)
    return game, clocks, slots


def fixture(root, segment, game, movie, length):
    path = (root / segment).resolve()
    if not path.is_relative_to((root / game).resolve()) or path.relative_to(root.resolve()).as_posix() != segment:
        raise ValueError(f"expected a relative {game} segment, got {segment}")
    meta = json.loads((path / "metadata.json").read_bytes())
    name = meta.get("source_bk2")
    movies = (root / game).rglob("*.bk2") if name else path.glob("*.bk2")
    identities = {sha256(p) for p in movies if not name or p.name == name}
    start = state_start(path, meta, length)
    count = meta["trace_frame_count"]
    if (meta["trace_schema"] != 5 or meta["game"] != ("s2" if game == "kis2" else game)
            or meta.get("trace_profile") in SPECIAL or identities != {sha256(movie)}):
        raise ValueError(f"review metadata, movie or extent for {segment}")
    with gzip.open(path / "physics.csv.gz", "rt", newline="") as stream:
        rows = csv.reader(stream)
        keys = next(rows, [])
        if len(set(keys)) != len(keys):
            raise ValueError(f"duplicate physics column for {segment}")
        index = [keys.index(k) for k in ("frame", "vblank_counter", "gameplay_frame_counter", "rings")]
        clocks = []
        for i, row in enumerate(rows):
            if len(row) != len(keys) or int(row[index[0]], 16) != i:
                raise ValueError(f"malformed physics row {i} for {segment}")
            values = tuple(int(row[j], 16) for j in index[1:])
            if not all(0 <= value <= 65535 for value in values):
                raise ValueError(f"invalid counters in physics row {i} for {segment}")
            clocks.append(values)
        if len(clocks) != count:
            raise ValueError(f"short or extended physics file for {segment}")
    return start, clocks


def read_sample(path, count, limit):
    rows = []
    with path.open(newline="") as stream:
        reader = csv.reader(stream)
        if next(reader, []) != HEADER:
            raise ValueError(f"unexpected sample header in {path}")
        for values in reader:
            if len(values) != len(HEADER):
                raise ValueError(f"wrong column count at {path}:{reader.line_num}")
            i = int(values[0])
            if not any(values[1:]):
                if i != len(rows) or i > count:
                    raise ValueError(f"missing or repeated callback {i} in {path}")
                rows.append({})
                continue
            if not rows or i != len(rows) - 1 or i >= count:
                raise ValueError(f"slot outside observation {i} in {path}")
            slot, x, y, vx, vy, xf, yf, phase = map(int, values[1:-1])
            if (slot in rows[i] or not 0 <= slot < limit or values[-1] not in STATES.values()
                    or not all(0 <= w <= 65535 for w in (x, y, xf, yf))
                    or not all(-32768 <= v <= 32767 for v in (vx, vy))):
                raise ValueError(f"invalid or duplicate slot {slot} at {path}:{reader.line_num}")
            rows[i][slot] = x, y, vx, vy, xf, yf, values[-1], phase
    return rows


def read_visits(directory, segment, count, limit):
    # A chain can replay the same prefix in several tests. Every overlapping row
    # must match. The extra callback at an outgoing boundary must have no rings.
    stem = segment.replace("/", "--") + "~"
    visits = sorted(p for p in directory.glob("*.csv") if p.name.startswith(stem))
    observed, boundaries, empty_visits = [], 0, 0
    for file in visits:
        rows = read_sample(file, count, limit)
        # A launch assertion can stop before its first replay callback.
        # Report that file separately. It never contributes to coverage.
        empty_visits += not rows
        boundaries += len(rows) > count
        rows = rows[:count]
        common = min(len(rows), len(observed))
        if rows[:common] != observed[:common]:
            raise ValueError(f"repeated playback differs in {file}")
        observed.extend(rows[common:])
    if len(observed) != count:
        raise ValueError(f"{segment}: observed {len(observed)} of {count} rows")
    return observed, len(visits), boundaries, empty_visits


def compare(segment, offset, recorded, observations, clocks, slots):
    if not recorded or len(observations) != len(recorded):
        raise ValueError(f"incomplete comparison for {segment}")
    result = {"segment": segment, "first_input": offset, "first": {}}
    for scope in ("physical", "interrupted", "completed"):
        result[scope] = Counter()
    pending = False
    for i, objects in enumerate(observations):
        absolute = i + offset
        expected = slots.get(absolute, {})
        current = recorded[i]
        following = recorded[i + 1] if i + 1 < len(recorded) else None
        held = following is not None and current[0] != following[0] and current[1] == following[1]
        counts = Counter(rows=1)
        differences = {}

        def note(kind, slot, source, actual):
            counts[kind] += 1
            differences.setdefault(kind, [i, absolute, slot, source, actual])

        if clocks[absolute] != current:
            note("capture_clock_or_count", None, clocks[absolute], current)
        for slot in sorted(expected.keys() | objects.keys()):
            source, actual = expected.get(slot), objects.get(slot)
            if source is not None:
                state = STATES[source[-1]]
                counts[state] += 1
            if source is None:
                note("extra_" + actual[6], slot, None, actual)
            elif actual is None:
                note("missing_" + state, slot, source, None)
            elif actual[6] != state:
                note("state", slot, source, actual)
            elif state == "moving" and source[:6] != actual[:6]:
                note("motion", slot, source, actual)
            elif state != "moving" and source[:2] != actual[:2]:
                note("stationary_position", slot, source, actual)
            else:
                counts["matched_" + state] += 1
        if differences:
            counts["different_rows"] += 1
        # Explain a split only when the entire engine observation remains
        # unchanged and the next cartridge sample agrees at its original index.
        # The previous row still fails the physical comparison.
        if pending and not differences and observations[i - 1] == objects:
            result["interrupted"]["matches_next_interrupt"] += 1
        pending = held and bool(differences) and "capture_clock_or_count" not in differences
        for scope in ("physical", "interrupted" if held else "completed"):
            result[scope].update(counts)
            for kind, values in differences.items():
                result["first"].setdefault(scope, {}).setdefault(kind, values)
    return result


def run(args):
    game, clocks, slots = capture(args.log, args.rings, args.movie)
    if len(set(args.segment)) != len(args.segment):
        raise ValueError("duplicate fixture selection")
    failed = False
    for segment in args.segment:
        offset, recorded = fixture(args.root, segment, game, args.movie, len(clocks))
        observations, visits, boundaries, empty_visits = read_visits(
            args.samples, segment, len(recorded), 110 if game == "s3k" else 128)
        report = compare(segment, offset, recorded, observations, clocks, slots)
        report.update(visits=visits, visits_without_callbacks=empty_visits, empty_boundary_callbacks=boundaries)
        print(json.dumps(report))
        failed |= bool(report["physical"]["different_rows"])
    return int(failed)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", type=Path)
    parser.add_argument("rings", type=Path)
    parser.add_argument("movie", type=Path)
    parser.add_argument("samples", type=Path)
    parser.add_argument("segment", nargs="+")
    parser.add_argument("--root", type=Path, default=Path("src/test/resources/traces"))
    args = parser.parse_args()
    try:
        return run(args)
    except (OSError, ValueError, KeyError, IndexError, TypeError, csv.Error, EOFError, zlib.error) as exc:
        print(f"Invalid evidence: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
