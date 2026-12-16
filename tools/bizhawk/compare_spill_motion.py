#!/usr/bin/env python3
"""Compare standalone ring and actor motion in the S3K Sonic and Tails movie.

Inputs: MovieEndpointProbe log and both gzip CSVs, SpillSampleAudit output,
and the V5 fixture tree. Origin: December 2026 release audit. These observations
never drive the engine. See README.md for the supported selection and limits.
"""
import argparse
import csv
import gzip
import json
import struct
import sys
from collections import Counter, defaultdict
from pathlib import Path

from compare_movie_motion import read_probe, sha256

MOVIE = "s3k-complete-sonic-tails.bk2"
RING_HEADER = ("input_index,vblank_counter,gameplay_frame_counter,rings,slot,x,y,"
               "x_speed,y_speed,x_sub,y_sub,routine,render_flags,object_code")
NORMAL, REVERSE = 0x1A64A, 0x1A662


def windows(root, length, reports):
    """The 14 gameplay segments, before the separate ending in this movie."""
    selected = {}
    for path in root.glob("*/metadata.json"):
        meta = json.loads(path.read_bytes())
        if meta.get("source_bk2") != MOVIE:
            continue
        index = meta["segment_index"]
        start, size = meta["bk2_frame_offset"], meta["trace_frame_count"]
        if (meta["trace_schema"] != 5 or meta["game"] != "s3k"
                or meta["trace_profile"] != "complete_run" or index in selected
                or start < 0 or size <= 0 or start + size > length):
            raise ValueError(f"invalid or duplicate recording {path}")
        selected[index] = path.parent.name, start, start + size, f"s3k_{meta['zone']}{meta['act']}"
    if (set(selected) != set(range(15)) or selected[14][0] != "ddz_completerun"
            or any(selected[i][2] + 1 != selected[i + 1][1] for i in range(14))):
        raise ValueError("unexpected movie layout, review segment boundaries")
    result = {}
    for index in range(14):
        fixture, start, end, key = selected[index]
        # total_frames counts binder comparisons. Never accept a short capture.
        paths = list(reports.glob(f"{key}-single-*.owner.json"))
        if len(paths) != 1 or json.loads(paths[0].read_bytes())["logical_key"] != key:
            raise ValueError(f"missing or ambiguous replay report for {fixture}")
        report = json.loads(paths[0].with_suffix("").with_suffix("").read_bytes())
        gate = report["replay_gate"]
        if (gate["schema"] != 1 or gate["comparison_gate_reached"] is not True
                or gate["verification"] != "all" or gate["planned_trace_rows"] != end - start
                or report["error_count"] != 0 or report["bootstrap_error_count"] != 0
                or not 0 < report["total_frames"] <= end - start):
            raise ValueError(f"incomplete replay for {fixture}")
        result[fixture] = start, end, report["total_frames"]
    return result


ROM_SHA1 = {
    "s1": "69E102855D4389C3FD1A8F3DC7D193F8EEE5FE5B",
    "s2": "8BCA5DCEF1AF3E00098666FD892DC1C2A76333F9",
    "kis2": "6CD0537A3AEE0E012BB86D5837DDFF9342595004",
    "s3k": "CFBF98C36C776677290A872547AC47C53D2761D6",
}


def native(log, path, length, *, game="s3k", all_states=False):
    """Read all physical polls, including explicit empty slots and the launch pass."""
    limit, valid = (110, (NORMAL, REVERSE)) if game == "s3k" else (128, (0x37,))
    lines = log.read_text().splitlines()
    if (not lines or not lines[0].startswith(f"{game} ROM SHA1 {ROM_SHA1[game]} ")
            or [s for s in lines if s.startswith("Rings SHA256 ")] != [f"Rings SHA256 {sha256(path)}"]):
        raise ValueError("missing or mismatched cartridge or ring identity")
    clocks, live, codes = [], defaultdict(dict), Counter()
    with gzip.open(path, "rt", newline="") as stream:
        if stream.readline().strip() != RING_HEADER:
            raise ValueError("unexpected ring header")
        slots = set()
        for row in csv.reader(stream):
            if len(row) != 14:
                raise ValueError("incorrect ring column count")
            i, ticks, level, count = map(int, row[:4])
            if i == len(clocks):
                slots.clear()
                clocks.append((ticks, level, count))
            if (i < 0 or i != len(clocks) - 1 or clocks[i] != (ticks, level, count)
                    or not all(0 <= x <= 65535 for x in clocks[i])):
                raise ValueError(f"invalid counter record at {i}")
            if not row[4]:
                if slots or any(row[4:]):
                    raise ValueError(f"malformed empty row at {i}")
                slots.add(None)
                continue
            slot, x, y, vx, vy, xf, yf, routine, flags, code = map(int, row[4:])
            if (None in slots or slot in slots or not 0 <= slot < limit or code not in valid
                    or not all(0 <= w <= 65535 for w in (x, y, xf, yf))
                    or not all(-32768 <= v <= 32767 for v in (vx, vy))
                    or not 0 <= flags <= 255 or routine not in (0, 2, 4, 6, 8)):
                raise ValueError(f"invalid ring slot {slot} at {i}")
            slots.add(slot)
            codes[code] += 1
            if all_states:
                live[i][slot] = (x, y, vx, vy, xf, yf, routine)
            elif routine == 2:
                live[i][slot] = (x, y, vx, vy, xf, yf)
    if len(clocks) != length or (not all_states and not live):
        raise ValueError("incomplete movie or no moving rings")
    return clocks, live, codes


def unpack(stream, fmt):
    return struct.unpack(fmt, stream.read(struct.calcsize(fmt)))


def name(stream):
    size, = unpack(stream, ">H")
    data = stream.read(size)
    if len(data) != size:
        raise ValueError("truncated sample name")
    return data.decode("ascii")


def actor(stream):
    present, = unpack(stream, ">B")
    if present > 1:
        raise ValueError("invalid presence marker")
    return unpack(stream, ">7H3B2H") if present else None


def observations(path):
    with gzip.open(path, "rb") as stream:
        if name(stream) != "OpenGGF-Spill-1":
            raise ValueError("wrong engine sample format")
        total = 0
        while fixture := name(stream):
            frame, compared, ticks, level, count = unpack(stream, ">5i")
            if frame != compared:
                raise ValueError(f"comparison row moved in {fixture} at {frame}")
            players = actor(stream), actor(stream)
            slots, live = set(), {}
            while True:
                slot, = unpack(stream, ">h")
                if slot == -32768:
                    break
                x, y, vx, vy, phase, status, xf, yf = unpack(stream, ">HHhhhBBB")
                if slot in slots or not 0 <= slot < 110 or status not in (0, 1, 2):
                    raise ValueError(f"invalid engine slot in {fixture} at {frame}")
                slots.add(slot)
                if status == 0:
                    if (slot + phase) % 8 != 109 % 8:
                        raise ValueError(f"review ring phase at {fixture} {frame} slot {slot}")
                    live[slot] = (x, y, vx, vy, xf << 8, yf << 8)
            total += 1
            yield fixture, frame, (ticks & 65535, level & 65535, count), players, live
        if not total or unpack(stream, ">i") != (total,) or stream.read(1):
            raise ValueError("missing samples, invalid count or trailing engine data")


def match_drops(recorded, observed):
    # Associate a pair only at the loss, before using position or later motion.
    a = {v[2:4]: slot for slot, v in recorded.items()}
    b = {v[2:4]: slot for slot, v in observed.items()}
    if len(a) != len(recorded) or len(b) != len(observed) or a.keys() != b.keys():
        return None
    return {s: b[key] for key, s in a.items()}


def run(args):
    motion = read_probe(args.root / "_movies" / MOVIE, args.log, args.motion)
    bounds = windows(args.root, len(motion), args.reports)
    clocks, live, codes = native(args.log, args.rings, len(motion))
    drops = {i for i in live if i and clocks[i - 1][2] and not clocks[i][2]}
    stats, first, splits, ends = Counter(), {}, [], []
    prev, counts, tracks = {}, Counter(), {}
    previous_fixture, previous_end = None, None
    loss = None

    def difference(field):
        stats[field] += 1
        first[field] = min(i, first.get(field, i))

    for fixture, frame, clock, players, engine in observations(args.samples):
        start, end, _ = bounds[fixture]
        i = start + frame
        if not start <= i < end or i <= prev.get(fixture, -1):
            raise ValueError(f"duplicate, unordered or out-of-range input {i} in {fixture}")
        if previous_fixture != fixture and fixture in counts:
            raise ValueError(f"interleaved recording {fixture}")
        counts[fixture] += 1
        # End tracks across a recording boundary, missing step, new spill or
        # loss of either slot. Never pick another ring after a mismatch.
        if fixture != previous_fixture or i != previous_end + 1:
            tracks.clear()
        prev[fixture] = i
        j = i
        while j + 1 < end and clocks[j + 1][1] == clocks[i][1]:
            j += 1
        previous_fixture, previous_end = fixture, j
        stats["steps"] += 1
        for field, a, b in zip(("interrupt", "level", "ring_count"), clocks[i], clock):
            if a != b:
                difference(field)
        raw = motion[i].rstrip().split(b",")
        for who, offset, actor_state in zip(("lead", "partner"), (3, 16), players):
            present = who == "lead" or raw[15] == b"1"
            if present != (actor_state is not None):
                difference(who + "_presence")
            elif present:
                stats[who] += 1
                ref = tuple(int(x, 16) for x in raw[offset:offset + 12])
                if ref[:10] != actor_state[:10]:
                    difference(who + "_motion")
                if ref[10:] != actor_state[10:]:
                    difference(who + "_routine_or_status")

        # Literal input and last input of this step are separate measurements.
        stats["engine_slots"] += len(engine)
        for label, at in (("literal", i), ("step", j)):
            group = live.get(at, {})
            common = group.keys() & engine.keys()
            equal = sum(group[s] == engine[s] for s in common)
            stats[label + "_native_slots"] += len(group)
            stats[label + "_shared_slots"] += len(common)
            stats[label + "_same_slot_and_motion"] += equal
            if engine != group:
                difference(label + "_unequal_rows")
                a, b = Counter(group.values()), Counter(engine.values())
                stats[label + "_other_slot_same_motion"] += sum((a & b).values()) - equal
                if a != b:
                    difference(label + "_unequal_motion_sets")

        group = live.get(j, {})
        if i in drops:
            drops.remove(i)
            loss = i
            stats["losses"] += 1
            tracks = match_drops(group, engine)
            if not tracks:
                difference("ambiguous_loss")
                tracks = {}
            else:
                stats["pairs_at_loss"] += len(tracks)
                if group == engine:
                    stats["identical_losses"] += 1
                elif Counter(group.values()) == Counter(engine.values()):
                    stats["different_slots_at_loss"] += 1
                else:
                    stats["different_motion_at_loss"] += 1
        for s, t in list(tracks.items()):
            if s not in group or t not in engine:
                if (s in group) != (t in engine):
                    difference("one_sided_end")
                    ends.append(dict(loss=loss, input=i, step_end=j, native_slot=s, engine_slot=t,
                                     remaining="native" if s in group else "engine", counter=clock[0]))
                del tracks[s]
            elif group[s] != engine[t]:
                splits.append(dict(loss=loss, input=i, step_end=j, native_slot=s, engine_slot=t,
                                   native=group[s], engine=engine[t], counter=clock[0]))
                del tracks[s]

    for fixture, (_, _, expected) in bounds.items():
        if counts[fixture] != expected:
            raise ValueError(f"{fixture} expected {expected} samples, got {counts[fixture]}")
    if drops or not stats["losses"] or not stats["engine_slots"]:
        raise ValueError(f"incomplete recording or loss selection, missing {len(drops)} losses")
    result = dict(inputs=len(motion), normal=codes[NORMAL], reverse=codes[REVERSE],
                  compared=stats, first=first, pairs_with_split=len(splits),
                  losses_with_split=len({p["loss"] for p in splits}), splits=splits,
                  one_sided_ends=ends)
    print(json.dumps(result, sort_keys=True))
    return int(bool(first or splits))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for item in ("log", "motion", "rings", "samples"):
        parser.add_argument(item, type=Path)
    parser.add_argument("--reports", type=Path, default=Path("target/trace-reports/trace"))
    parser.add_argument("--root", type=Path, default=Path("src/test/resources/traces/s3k"))
    try:
        sys.exit(run(parser.parse_args()))
    except (ValueError, KeyError, TypeError, OSError, EOFError, struct.error, csv.Error) as exc:
        parser.error(str(exc))
