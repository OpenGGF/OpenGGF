#!/usr/bin/env python3
"""Compare the same transitions in two sets of level_suite captures.

Origin: December 2026 restart and Special Stage hitch investigation.
Inputs: completed, uninstrumented suite manifests and their per-frame CSVs.
See docs/guide/contributing/testing.md#comparing-level-transitions.
"""
import argparse
import csv
import hashlib
from pathlib import Path

import level_report as report
import level_suite as suite

COUNTERS = ("draw_calls", "upload_calls", "texture_bytes", "buffer_bytes", "unpack_bytes")
MEASURES = tuple(k + "_ns" for k in report.TIMES) + COUNTERS + (
    "gc_count", "gc_ms", "alloc_kb", "next_start_ns", "window_work_ns", "window_misses", "other_peak_ns")
EVENT = ("id", "repeat", "frame", "trace_index", "previous_mode", "mode", "zone", "act",
         "level_tick", "window_first", "window_last")
CONTROL = ("id", "repeat", "frames", "state_sha256", "renderer", "module", "cartridge", "movie_sha256")
PAIR = CONTROL + ("changes", "before_revision", "before_dirty", "before_sha256",
                  "after_revision", "after_dirty", "after_sha256", "before_jar_sha256", "after_jar_sha256")
SETTINGS = ("repeat", "audio", "rewind", "paced", "limit", "java")


def batches(directories):
    cases = {}
    packages = set()
    for directory in directories:
        data, runs = report.read_batch(directory)
        packages.add(data.get("jar_sha256"))
        if len(packages) > 1:
            raise ValueError("use loose classes or one package per side of the comparison")
        if not data["completed"] or len(runs) != len(data["cases"]) * data["repeat"]:
            raise ValueError(f"incomplete batch in {directory}")
        if (data.get("jfr") or data.get("method_trace") or data.get("class_loads")
                or data.get("gpu_frame") is not None or data.get("tasks") is not None):
            raise ValueError(f"keep diagnostic captures separate from timing in {directory}")
        data["java"] = suite.java_version(data["java"])
        for case in data["cases"]:
            name = case["id"]
            if name in cases:
                raise ValueError(f"duplicate case {name}")
            cases[name] = directory, case, data, runs
    return cases


def controls(case, item, rows):
    # The 14 state fields omit absent players and skipped trace inputs.
    inputs = hashlib.sha256()
    for row in rows:
        inputs.update((row["has_player"] + "," + row.get("trace_index", "") + "\n").encode())
    if case["kind"] != "opening" and not item["movie_sha256"]:
        raise ValueError(f"{case['id']}: missing recording fingerprint")
    if case["game"] != "scd" and not item["cartridge"]:
        raise ValueError(f"{case['id']}: missing cartridge fingerprint")
    # The host's state can be identical in different special stage layouts.
    # Keep older, unforced captures comparable with each other.
    extra = case.get("extra", [])
    layout = item.get("special_layout")
    if "--special-layout" in extra:
        i = extra.index("--special-layout") + 1
        if i >= len(extra) or not layout or layout != extra[i]:
            raise ValueError(f"{case['id']}: missing or incorrect special stage layout")
    elif layout is not None and ("SPECIAL_STAGE" not in extra or layout != "1"):
        raise ValueError(f"{case['id']}: unexpected special stage layout")
    return (item["state_sha256"], inputs.digest(), item["module"], item["renderer"],
            item["cartridge"], item["movie_sha256"], layout)


def measure(rows, index, first, last):
    row = rows[index]
    work = [int(r["work_ns"]) for r in rows[first:last + 1]]
    gap = int(rows[index + 1]["start_ns"]) - int(row["start_ns"]) if index + 1 < len(rows) else ""
    values = {k: row[k] for k in MEASURES if k in row}
    values.update(next_start_ns=gap, window_work_ns=sum(work),
                  window_misses=sum(v * 60 > 10**9 for v in work),
                  other_peak_ns=max((v for i, v in enumerate(work, first) if i != index), default=""))
    return values


def compare(before, after, radius=12, *, compare_packaging=False):
    if radius < 0:
        raise ValueError("negative window radius")
    left, right = batches(before), batches(after)
    if not left or left.keys() != right.keys():
        raise ValueError(f"different case sets: {sorted(left.keys() ^ right.keys())}")
    pairs, events = [], []
    for name in sorted(left):
        old, case, settings, a = left[name]
        new, other, options, b = right[name]
        report.check_packaging(settings, options, compare_packaging=compare_packaging)
        if case != other or any(settings[k] != options[k] for k in SETTINGS):
            raise ValueError(f"{name}: different inputs or measurement settings")
        reference = None
        for rep in range(1, settings["repeat"] + 1):
            key = name, rep
            x = report.read_frames(old, case, a[key])
            y = report.read_frames(new, case, b[key])
            for item, rows in ((a[key], x), (b[key], y)):
                current = controls(case, item, rows)
                if reference is not None and current != reference:
                    raise ValueError(f"{name} repeat {rep}: state, inputs, module or renderer changed")
                reference = current
            first_event = len(events)
            for i, scene in enumerate(report.scenes(x)):
                if scene != "change":
                    continue
                first, last = max(i - radius, 0), min(i + radius, len(x) - 1)
                event = dict(id=name, repeat=rep, frame=i, trace_index=x[i].get("trace_index", ""),
                             previous_mode=x[i - 1]["mode"], mode=x[i]["mode"], zone=x[i]["zone"],
                             act=x[i]["act"], level_tick=x[i]["level_tick"], window_first=first, window_last=last)
                for side, rows in (("before", x), ("after", y)):
                    event.update({side + "_" + k: v for k, v in measure(rows, i, first, last).items()})
                events.append(event)
            # Record counter drift anywhere in the run, including frames with no change of scene.
            pair = {k: a[key][k] for k in CONTROL}
            pair["changes"] = len(events) - first_event
            for side, data, item in (("before", settings, a[key]), ("after", options, b[key])):
                pair[side + "_revision"] = data["revision"]
                pair[side + "_dirty"] = data["dirty"]
                pair[side + "_sha256"] = item["sha256"]
                pair[side + "_jar_sha256"] = data.get("jar_sha256")
            for k in COUNTERS:
                pair[k + "_changed_frames"] = sum(u[k] != v[k] for u, v in zip(x, y, strict=True))
            pairs.append(pair)
            # Do not retain either long trace while loading the next pair.
            del x, y, rows
    return pairs, events


def write(before, after, out, radius=12, *, compare_packaging=False):
    pairs, events = compare(before, after, radius, compare_packaging=compare_packaging)
    out.mkdir(parents=True, exist_ok=False)
    for path, fields, data in (
            ("runs.csv", PAIR + tuple(k + "_changed_frames" for k in COUNTERS), pairs),
            ("changes.csv", EVENT + tuple(s + k for s in ("before_", "after_") for k in MEASURES), events)):
        with (out / path).open("w", newline="") as stream:
            writer = csv.DictWriter(stream, fieldnames=fields)
            writer.writeheader()
            writer.writerows(data)
    print(f"{len(pairs)} matched runs, {sum(p['frames'] for p in pairs)} frames per build, {len(events)} transitions")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--before", type=Path, nargs="+", required=True)
    parser.add_argument("--after", type=Path, nargs="+", required=True)
    parser.add_argument("--out", type=Path, required=True, help="new directory for runs.csv and changes.csv")
    parser.add_argument("--radius", type=int, default=12, help="frames to either side of a change")
    parser.add_argument("--compare-packaging", action="store_true", help="compare a packaged JAR with loose classes")
    args = parser.parse_args()
    try:
        write(args.before, args.after, args.out, args.radius, compare_packaging=args.compare_packaging)
    except (ValueError, OSError, KeyError, TypeError, csv.Error) as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()
