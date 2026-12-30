#!/usr/bin/env python3
"""Find frame-budget misses and repeated spikes in one or more level_suite batches.

Origin: December 2026 Android hitch investigation and iOS headless benchmark.
Inputs: the suite.json manifests, their frame logs and probe logs. No game media
or GL context is required for reporting. See docs/guide/contributing/testing.md#reproducing-a-slow-frame.
"""
import argparse
from collections import Counter, defaultdict
import csv
import hashlib
import json
import math
from pathlib import Path
import re
import subprocess
import sys

import frame_tasks
import level_suite as suite
import level_sweep as sweep

sys.path.insert(0, str(suite.TOOLS / "android"))
import surface_timing

# A budget applies to measured work. Start gaps include waiting between steps.
NS = 1_000_000
KIB = 1024
TIMES = ("work", "thread", "step", "step_cpu", "paint", "finish", "upload", "upload_max")
BYTES = ("texture", "buffer", "unpack")
# Absolute increase from the previous frame AND at least a doubling. Use raw
# units so a formatted value at the boundary cannot change classification.
JUMPS = {"thread": 2 * NS, "step_cpu": 2 * NS, "upload": NS, "finish": 2 * NS,
         "client": 128 * KIB, "texture": 128 * KIB, "buffer": 128 * KIB, "unpack": 128 * KIB}
TRACE_FIELDS = ["trace_position", "trace_dx", "trace_dy", "unlogged_to_next"]
EVENT_FIELDS = ("id run frame trace_index phase scene previous_mode zone act mode level_tick main_x main_y flags "
                "work_ms thread_ms step_ms step_cpu_ms paint_ms finish_ms upload_ms upload_max_ms "
                "upload_calls draw_calls texture_bytes buffer_bytes client_bytes unpack_bytes "
                "alloc_kb gc_count gc_ms next_start_ms between_ms top_section section_ms gap_scene").split() + TRACE_FIELDS
# The location and breakdown belong to the first hit in the cluster.
# Report them together. A named profiler section can cover only a tiny
# fraction of a slow update, e.g. on the first title card after a death.
EXAMPLE_FIELDS = ("id frame run trace_index previous_mode zone act mode level_tick main_x main_y "
                  "work_ms step_ms step_cpu_ms paint_ms finish_ms upload_ms client_bytes top_section section_ms").split() + TRACE_FIELDS
RECUR_FIELDS = "id phase scene signal frame runs low high unit".split() + EXAMPLE_FIELDS[2:]


def distribution(values, divisor=1):
    if not values:
        return None
    v = sorted(values)
    return {label: round(v[math.ceil(len(v) * fraction) - 1] / divisor, 4)
            for label, fraction in (("p50", .50), ("p95", .95), ("p99", .99), ("max", 1))}


def longest_streak(values):
    peak = current = 0
    for hit in values:
        current = current + 1 if hit else 0
        peak = max(current, peak)
    return peak


def window(series, begin, end, paced):
    if begin >= end:
        return None
    work = series["work"][begin:end]
    # Attribute a gap to the preceding frame, including the one crossing the cut.
    gaps = series["gap"][begin:end]
    misses = [t * 60 > 10**9 for t in work]
    cadence, sequences = surface_timing.cadence_stats(gaps) if paced else (None, None)
    result = dict(frames=len(work), over60=sum(misses), over120=sum(t * 120 > 10**9 for t in work),
                  longest_over60=longest_streak(misses), intervals=len(gaps),
                  next_start_ms=distribution(gaps, NS),
                  between_ms=distribution(series["between"][begin:end], NS),
                  uneven=cadence["uneven"] if paced else None)
    if paced:
        result["cadence_sequences"] = sequences
    for k in TIMES:
        result[k + "_ms"] = distribution(series[k][begin:end], NS)
    # A single large level load can leave the maximum unchanged even when
    # hundreds of smaller uploads disappear. Keep exact, additive counts for
    # each window. Unpack reads don't add to the bytes supplied by the client.
    for k in (*BYTES, "client"):
        payload = series[k][begin:end]
        result[k + "_kib"] = distribution(payload, KIB)
        result[k + "_bytes_total"] = sum(payload)
    for k in ("upload_calls", "draw_calls"):
        result[k + "_total"] = sum(series[k][begin:end])
    for k in ("upload_calls", "draw_calls", "alloc_kb"):
        result[k] = distribution(series[k][begin:end])
    result["gc_frames"] = sum(x > 0 for x in series["gc_count"][begin:end])
    return result


def signals(series, i, paced):
    if series["work"][i] * 60 > 10**9:
        yield "work"
    if series["gc_count"][i]:
        yield "gc"
    if series["alloc_kb"][i] >= sweep.RELOAD_KB:
        yield "allocation"
    if i < len(series["gap"]):
        if paced and abs(series["gap"][i] * 60 - 10**9) > 180 * NS:
            yield "cadence"
        if not paced and series["between"][i] >= 2 * NS:
            yield "between"
    if i:
        for name, increase in JUMPS.items():
            now, before = series[name][i], series[name][i - 1]
            if now >= 2 * before and now - before >= increase:
                yield name


def scenes(rows):
    """A held direction can lead back to the title and then an unrelated demo."""
    last = None
    returned = False
    for row in rows:
        mode = row["mode"]
        if returned:
            label = "after-title"
        elif last is None:
            label = "initial"
        elif (mode != last["mode"] or row["zone"] != last["zone"] or row["act"] != last["act"]
              or (mode == "LEVEL" and int(row["level_tick"]) < int(last["level_tick"]))):
            label = "change"
        elif mode == "LEVEL":
            label = "level"
        elif mode in ("SPECIAL_STAGE", "BONUS_STAGE"):
            label = "stage"
        else:
            label = "other"
        yield label
        returned |= mode in ("TITLE_SCREEN", "MASTER_TITLE_SCREEN")
        last = row


def scene_counts(labels, work, cut):
    by_scene = defaultdict(list)
    for label, value in zip(labels[cut:], work[cut:]):
        by_scene[label].append(value)
    return {name: dict(frames=len(values), over60=sum(v * 60 > 10**9 for v in values),
                       work_ms=distribution(values, NS)) for name, values in by_scene.items()}


def peaks(series, cut):
    """Envelope of actual measured maxima and their frame numbers for the offline chart."""
    end = len(series["work"])
    size = max(1, math.ceil((end - cut) / 96))
    result = {"width": size}
    for k in ("work", "thread", "step_cpu", "paint", "finish", "upload", "client", "gap"):
        values = series[k]
        result[k] = []
        for first in range(cut, len(values), size):
            peak = max(range(first, min(len(values), first + size)), key=values.__getitem__)
            result[k].append([peak, round(values[peak] / (KIB if k == "client" else NS), 4)])
    return result


def level_progress(rows, labels):
    """Count first visits to 16 px cells by act, excluding entries, menus and later title demos."""
    cells = defaultdict(set)
    frames = Counter()
    last = None
    longest = still = 0
    for row, label in zip(rows, labels):
        if label != "level" or row["has_player"] != "1":
            last = None
            continue
        x, y = int(row["main_x"]), int(row["main_y"])
        key = (row["zone"], row["act"])
        cells[key].add((x // 16, y // 16))
        frames[key] += 1
        still = still + 1 if last == (x, y) else 0
        last = (x, y)
        longest = max(longest, still)
    areas = [dict(zone=z, act=a, frames=frames[z, a], cells=len(visited),
                  columns=len({x for x, _ in visited})) for (z, a), visited in cells.items()]
    return dict(level_cells=sum(x["cells"] for x in areas), level_areas=areas, longest_still_in_level=longest)


def observations(case, item, rows, warmup, paced):
    """Keep detailed rows only for leads. Profiler sections may overlap the GL timings."""
    kind = case["kind"]
    header = list(rows[0])
    base = sweep.BASE_TRACE if kind == "trace" else sweep.BASE_ROUTE
    sections = [k for k in header if k not in base | sweep.DETAIL_COLUMNS]
    progress = sweep.progress(kind, {k: i for i, k in enumerate(header)}, [list(row.values()) for row in rows])
    if "on_route_pct" in progress:
        progress["on_route_pct"] = round(progress["on_route_pct"], 3)
    if kind == "trace":
        start_row = int(rows[0]["trace_index"])
        progress["first_trace_index"] = start_row
        progress["exact_positions"] = sum(
            r["has_player"] == "1" and int(r["player_x"]) == int(r["trace_x"])
            and int(r["player_y"]) == int(r["trace_y"]) for r in rows)
        progress["unlogged_rows_between_steps"] = int(rows[-1]["trace_index"]) - start_row + 1 - len(rows)
    progress["modes"] = dict(Counter(row["mode"] for row in rows))
    progress["absent_player"] = sum(row["has_player"] != "1" for row in rows)
    series = {k: [int(row[k + "_ns"]) for row in rows] for k in ("start", *TIMES)}
    for k in BYTES:
        series[k] = [int(row[k + "_bytes"]) for row in rows]
    for k in ("gc_count", "draw_calls", "upload_calls"):
        series[k] = [int(row[k]) for row in rows]
    series["alloc_kb"] = [float(row["alloc_kb"]) for row in rows]
    series["client"] = [t + b for t, b in zip(series["texture"], series["buffer"])]
    series["gap"] = [b - a for a, b in zip(series["start"], series["start"][1:])]
    series["between"] = [g - w for g, w in zip(series["gap"], series["work"])]
    cut = min(len(rows), warmup)
    labels = list(scenes(rows))
    progress.update(level_progress(rows, labels))
    report = dict(run=item["repeat"], frames=len(rows), progress=progress,
                  scenes=scene_counts(labels, series["work"], cut), peaks=peaks(series, cut),
                  initial_offset_ms=round(series["start"][0] / NS, 4),
                  cold=window(series, 0, cut, paced), steady=window(series, cut, len(rows), paced))
    events = []
    for i, row in enumerate(rows):
        flags = list(signals(series, i, paced))
        if not flags:
            continue
        event = {k: row[k] for k in EVENT_FIELDS if k in row}
        if kind == "trace":
            # Use the coordinates compared by the trace driver. A deterministic
            # replay can still reach a different part of the stage.
            if row["has_player"] == "1":
                dx = int(row["player_x"]) - int(row["trace_x"])
                dy = int(row["player_y"]) - int(row["trace_y"])
                error = max(abs(dx), abs(dy))
                event.update(trace_dx=dx, trace_dy=dy,
                             trace_position="exact" if error == 0 else "near" if error <= 16 else "off")
            else:
                event["trace_position"] = "absent"
        top = max(sections, key=lambda k: float(row[k]), default=None)
        event.update(id=case["id"], run=item["repeat"], frame=i, phase="cold" if i < cut else "steady",
                     scene=labels[i], previous_mode=rows[i - 1]["mode"] if i else None,
                     flags=" ".join(flags), top_section=top, section_ms=row[top] if top else None,
                     client_bytes=series["client"][i])
        for k in TIMES:
            event[k + "_ms"] = round(series[k][i] / NS, 6)
        if i < len(series["gap"]):
            # Work belongs to the current step. A gap can span a load or trace
            # rows that the driver intentionally excluded from gameplay timing.
            gap_scene = "change" if labels[i + 1] == "change" else labels[i]
            if kind == "trace":
                skipped = int(rows[i + 1]["trace_index"]) - int(row["trace_index"]) - 1
                event["unlogged_to_next"] = skipped
                if skipped:
                    gap_scene = "trace-gap"
            event.update(next_start_ms=series["gap"][i] / NS, between_ms=series["between"][i] / NS,
                         gap_scene=gap_scene)
        events.append(event)
    return report, events


def signal_value(event, signal):
    if signal in ("client", *BYTES):
        return int(event[signal + "_bytes"]) / KIB, "KiB"
    if signal == "allocation":
        return float(event["alloc_kb"]), "KiB"
    if signal == "gc":
        return int(event["gc_count"]), "collections"
    field = "next_start_ms" if signal == "cadence" else signal + "_ms"
    return event[field], "ms"


def recurring(events, tolerance=2):
    """Match a signal once per run within a two-frame window, never across the warmup cut."""
    groups = defaultdict(list)
    for event in events:
        for signal in event["flags"].split():
            scene = event["gap_scene"] if signal in ("cadence", "between") else event["scene"]
            groups[(event["phase"], scene, signal)].append(event)
    for (phase, scene, signal), hits in groups.items():
        hits.sort(key=lambda x: x["frame"])
        i = 0
        while i < len(hits):
            first = hits[i]
            j = i
            values = {}
            while j < len(hits) and hits[j]["frame"] <= first["frame"] + tolerance:
                value, unit = signal_value(hits[j], signal)
                run = hits[j]["run"]
                values[run] = max(values.get(run, 0), value)
                j += 1
            if len(values) < 2:
                i += 1
                continue
            row = {k: first.get(k) for k in EXAMPLE_FIELDS}
            row.update(phase=phase, scene=scene, signal=signal, runs=len(values), low=round(min(values.values()), 4),
                       high=round(max(values.values()), 4), unit=unit)
            yield row
            i = j


def read_batch(directory):
    data = json.loads((directory / "suite.json").read_text())
    ids = [c["id"] for c in data["cases"]]
    if (data["version"] != 1 or data["repeat"] < 1 or not ids or len(set(ids)) != len(ids)
            or not all(re.fullmatch("[a-z0-9_-]+", name) for name in ids)):
        raise ValueError(f"invalid suite manifest in {directory}")
    runs = {}
    for item in data["runs"]:
        key = item["id"], item["repeat"]
        if (key[0] not in ids or not 1 <= key[1] <= data["repeat"]
                or key in runs or item["name"] != "%s-r%d" % key):
            raise ValueError(f"unexpected or duplicate run in {directory}")
        runs[key] = item
    return data, runs


def read_frames(directory, case, item):
    if item["status"] != "ok":
        raise ValueError(item.get("error", "unsuccessful probe"))
    path = directory / (item["name"] + ".csv")
    if item["sha256"] != suite.sha256(path):
        raise ValueError("frame log checksum changed")
    rows = suite.checked_frames(path, item["frames"])
    if ((case["kind"] == "opening" and len(rows) != case["frames"])
            or (case["kind"] == "trace") != ("trace_index" in rows[0])):
        raise ValueError("unexpected capture length or layout")
    if hashlib.sha256(suite.state_bytes(rows)).hexdigest() != item["state_sha256"]:
        raise ValueError("state checksum changed")
    return rows


def analyse_case(directory, case, runs, options, warmup, writer):
    entry = dict(id=case["id"], kind=case["kind"], runs=[], errors=[], recurring={})
    controls = set()
    events = []
    for rep in range(1, options["repeat"] + 1):
        item = runs.get((case["id"], rep))
        try:
            if item is None:
                raise ValueError("missing run")
            rows = read_frames(directory, case, item)
            report, hits = observations(case, item, rows, warmup, options["paced"])
            if options.get("gpu_frame") is not None:
                path = directory / (item["name"] + ".uploads.csv")
                if item["uploads_sha256"] != suite.sha256(path):
                    raise ValueError("upload log checksum changed")
                with path.open(newline="") as stream:
                    report["uploads"] = list(csv.DictReader(stream, strict=True))
            elif "uploads_sha256" in item:
                raise ValueError("unlabelled GPU diagnostic")
            if options.get("tasks") is not None:
                frame = options["tasks"]["frame"]
                path = directory / (item["name"] + ".tasks.json")
                if not 0 <= frame < len(rows) or item["tasks_sha256"] != suite.sha256(path):
                    raise ValueError("task frame missing or recording checksum changed")
                report["tasks"] = frame_tasks.summarize(json.loads(path.read_text()), rows[frame], frame)
                report["task_work_ns"] = int(rows[frame]["work_ns"])
            elif "tasks_sha256" in item:
                raise ValueError("unlabelled task diagnostic")
            # Include missing leaders and skipped input rows in the repeat check.
            drive = hashlib.sha256(json.dumps(case, sort_keys=True).encode())
            if case["kind"] != "opening":
                drive.update(item["movie_sha256"].encode())
            for row in rows:
                drive.update((row["has_player"] + "," + row.get("trace_index", "") + "\n").encode())
            controls.add((item["state_sha256"], drive.digest(), item["renderer"], item["module"]))
            del rows
        except (ValueError, TypeError, OSError, csv.Error, KeyError) as error:
            entry["errors"].append(f"run {rep} — {error}")
            continue
        report.update(state_sha256=item["state_sha256"], drive_sha256=drive.hexdigest(),
                      renderer=item["renderer"], module=item["module"])
        writer.writerows(hits)
        events.extend(hits)
        entry["runs"].append(report)
    if entry["errors"] or not options["completed"]:
        status = "incomplete"
    elif len(controls) != 1:
        status = "different"
    elif options["repeat"] == 1:
        status = "single"
    else:
        status = "matched"
    entry["status"] = status
    leads = list(recurring(events)) if status == "matched" else []
    steady = [hit for hit in leads if hit["phase"] == "steady"]
    entry["recurring"] = dict(Counter(hit["signal"] for hit in steady))
    entry["by_scene"] = dict(Counter(hit["scene"] for hit in steady if hit["signal"] == "work"))
    entry["repeated_work_ms"] = max((hit["low"] for hit in steady if hit["signal"] == "work"), default=None)
    # Keep a small, navigable sample in the page. The CSV retains every match.
    examples = {}
    for hit in steady:
        key = (hit["signal"], hit["scene"] if hit["signal"] == "work" else "")
        if key not in examples or hit["low"] > examples[key]["low"]:
            examples[key] = hit
    entry["examples"] = list(examples.values())
    return entry, leads


def check_shards(manifests):
    """Never report a subset of a split selection as the whole sweep."""
    plans = {}
    for manifest in manifests:
        part = manifest.get("shard")
        if part is None:
            continue
        index, count = part["index"], part["count"]
        parts = plans.setdefault((part["selection"], count), {})
        if not 1 <= index <= count or index in parts:
            raise ValueError("invalid or duplicate shard")
        parts[index] = manifest["cases"]
    for (expected, count), parts in plans.items():
        if len(parts) != count:
            missing = next(i for i in range(1, count+1) if i not in parts)
            raise ValueError(f"missing shard {missing}/{count}")
        joined = [None] * sum(map(len, parts.values()))
        for i, cases in parts.items():
            joined[i-1::count] = cases
        if suite.selection_digest(joined) != expected:
            raise ValueError("shard contents differ from the planned workload")


def analyse(sources, out, warmup):
    batches = []
    names = set()
    common = None
    for folder in sources:
        manifest, runs = read_batch(folder)
        settings = {k: manifest[k] for k in ("revision", "dirty", "audio", "rewind", "paced", "repeat", "limit", "java")}
        settings["java"] = suite.java_version(settings["java"])
        settings["jfr"] = manifest.get("jfr", False)
        settings["gpu_frame"] = manifest.get("gpu_frame")
        settings["tasks"] = manifest.get("tasks")
        settings["class_loads"] = manifest.get("class_loads", False)
        settings["method_trace"] = manifest.get("method_trace")
        if common is not None and settings != common:
            raise ValueError("run settings or revisions differ, report the batches separately")
        common = settings
        ids = {c["id"] for c in manifest["cases"]}
        if ids & names:
            raise ValueError("each case must come from a single batch")
        names.update(ids)
        batches.append((folder, manifest, runs))
    check_shards(manifest for _, manifest, _ in batches)
    result = dict(settings=common, warmup=warmup, cases=[])
    out.mkdir(parents=True, exist_ok=False)
    with (out / "events.csv").open("w", newline="") as all_hits, (out / "repeated.csv").open("w", newline="") as repeat:
        writer = csv.DictWriter(all_hits, fieldnames=EVENT_FIELDS)
        repeats = csv.DictWriter(repeat, fieldnames=RECUR_FIELDS)
        writer.writeheader()
        repeats.writeheader()
        for folder, manifest, runs in batches:
            for case in manifest["cases"]:
                summary, leads = analyse_case(folder, case, runs, manifest, warmup, writer)
                result["cases"].append(summary)
                repeats.writerows(leads)
    result["counts"] = dict(Counter(c["status"] for c in result["cases"]))
    result["frames"] = sum(r["frames"] for c in result["cases"] for r in c["runs"])
    suite.write_json(out / "report.json", result)
    template = Path(__file__).with_name("level_report.html").read_text()
    payload = json.dumps(result, allow_nan=False, separators=(",", ":")).replace("<", r"\u003c")
    (out / "index.html").write_text(template.replace("/*REPORT*/", payload))
    return result


def comparison(before, after, output):
    """Write repeat ranges. A non-overlapping range is a lead to check, not a significance test."""
    keys = ("audio", "rewind", "paced", "limit", "java", "jfr")
    if (before["warmup"] != after["warmup"]
            or before["settings"].get("gpu_frame") != after["settings"].get("gpu_frame")
            or before["settings"].get("tasks") != after["settings"].get("tasks")
            or before["settings"].get("method_trace") != after["settings"].get("method_trace")
            or before["settings"].get("class_loads", False) != after["settings"].get("class_loads", False)
            or any(before["settings"][k] != after["settings"][k] for k in keys)):
        raise ValueError("different measurement settings or Java runtime")
    a, b = ({c["id"]: c for c in d["cases"]} for d in (before, after))
    writer = csv.writer(output)
    writer.writerow(["id", "metric", "before_low", "before_high", "after_low", "after_high", "range"])
    skipped = 0
    for name in sorted(a.keys() | b.keys()):
        reason = ""
        if name not in a or name not in b:
            reason = "missing case"
        elif a[name]["status"] != "matched" or b[name]["status"] != "matched":
            reason = "unmatched repeats"
        else:
            old, new = a[name]["runs"], b[name]["runs"]
            controls = {(r["state_sha256"], r["drive_sha256"], r["renderer"], r["module"]) for r in old + new}
            if len(controls) != 1:
                reason = "different workload or renderer"
            elif any(r["steady"] is None for r in old + new):
                reason = "no post-warmup frames"
        if reason:
            writer.writerow([name, "", "", "", "", "", reason])
            skipped += 1
            continue

        # Older saved reports have distributions but no exact totals. Only
        # compare a count when both builds recorded it on every pass.
        totals = [k for k in ("client_bytes_total", "texture_bytes_total", "buffer_bytes_total",
                              "unpack_bytes_total", "upload_calls_total", "draw_calls_total")
                  if all(k in r["steady"] for r in old + new)]

        def metrics(run):
            steady = run["steady"]
            live = sum(x["over60"] for k, x in run["scenes"].items() if k in ("level", "stage"))
            values = {"in_play_misses": live, "all_misses": steady["over60"],
                      "client_kib_max": steady["client_kib"]["max"],
                      "work_ms_max": steady["work_ms"]["max"], "max_consecutive_misses": steady["longest_over60"]}
            values.update((k, steady[k]) for k in totals)
            for k in ("work_ms", "thread_ms", "step_cpu_ms", "paint_ms", "finish_ms", "upload_ms",
                      "client_kib", "upload_calls"):
                values[k + "_p99"] = steady[k]["p99"]
            if steady["uneven"] is not None:
                values["uneven"] = steady["uneven"]
            if steady["intervals"]:
                values["gap_ms_max"] = steady["next_start_ms"]["max"]
                values["between_ms_max"] = steady["between_ms"]["max"]
            return values

        left, right = ([metrics(r) for r in runs] for runs in (old, new))
        for key in left[0]:
            x, y = sorted(r[key] for r in left), sorted(r[key] for r in right)
            change = "higher" if y[0] > x[-1] else "lower" if y[-1] < x[0] else "overlap"
            writer.writerow([name, key, x[0], x[-1], y[0], y[-1], change])
    return skipped


def timing(path, warmup):
    """Read the one-based frame,ns,workNs recording from the rendered benchmark."""
    with path.open(newline="") as stream:
        rows = list(csv.DictReader(stream, strict=True))
    if len(rows) < 2:
        raise ValueError("need at least two timing rows")
    start, work = [], []
    for i, row in enumerate(rows, 1):
        t, w = int(row["ns"]), int(row["workNs"])
        if int(row["frame"]) != i or w <= 0 or t < (start[-1] + work[-1] if start else 0):
            raise ValueError(f"invalid start or duration at frame {i}")
        start.append(t)
        work.append(w)

    def span(begin, end):
        if begin >= end:
            return None
        gaps = [start[j+1] - start[j] for j in range(begin, min(end, len(start)-1))]
        return dict(frames=end - begin, work_ms=distribution(work[begin:end], NS),
                    intervals=len(gaps), uneven=sum(abs(g * 60 - 10**9) > 180 * NS for g in gaps),
                    next_start_ms=distribution(gaps, NS),
                    between_ms=distribution([gap - work[begin + k] for k, gap in enumerate(gaps)], NS),
                    over60_frames=[j + 1 for j in range(begin, end) if work[j] * 60 > 10**9],
                    long_gap_after=[begin + k + 1 for k, g in enumerate(gaps) if g > 25 * NS])
    cut = min(len(rows), warmup)
    return dict(file=path.name, cold=span(0, cut), steady=span(cut, len(rows)))


def surface(path, window=None, *, serial=None, package="com.openggf.android.dev", seconds=30,
            allow_refresh_changes=False):
    """Check actual presentations independently of the offscreen frame budget."""
    if serial is not None:
        if window is not None:
            raise ValueError("choose a recording or a window from saved data")
        window = surface_timing.record(path, serial, package, seconds)
    packets = [json.loads(s) for s in path.read_text().splitlines() if s.strip()]
    if not packets or not all(isinstance(p, list) and all(isinstance(s, str) for s in p) for p in packets):
        raise ValueError("expected a JSON array of SurfaceFlinger lines per dump")
    result = surface_timing.measure(packets[0], following=packets[1:], stages=True, cadence=True,
                                    allow_refresh_changes=allow_refresh_changes, window_ns=window)
    if window is not None:
        result["window_ns"] = list(window)
    return result


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    commands = cli.add_subparsers(dest="action", required=True)
    run = commands.add_parser("report", help="rank comparable repeats and export individual spikes")
    run.add_argument("batches", type=Path, nargs="+")
    run.add_argument("--out", type=Path, required=True)
    run.add_argument("--warmup", type=int, default=600, help="first N measured rows reported separately")
    diff = commands.add_parser("compare", help="compare repeat ranges in two report.json files")
    diff.add_argument("baseline", type=Path)
    diff.add_argument("candidate", type=Path)
    stamps = commands.add_parser("timing", help="read an existing frame,ns,workNs capture")
    stamps.add_argument("csv", type=Path)
    stamps.add_argument("--warmup", type=int, default=600)
    display = commands.add_parser("surface", help="collect or read Android presentation history")
    display.add_argument("jsonl", type=Path)
    display.add_argument("--serial", help="record a foreground OpenGGF surface to a new JSONL file")
    display.add_argument("--package", help="application ID for recording")
    display.add_argument("--seconds", type=suite.positive, help="recording duration (default 30 s)")
    display.add_argument("--allow-refresh-changes", action="store_true",
                         help="accept rate changes only across identical overlapping histories")
    display.add_argument("--window-ns", nargs=2, type=int, metavar=("FIRST", "LAST"),
                         help="inclusive monotonic timestamps inside the recorded history")
    args = cli.parse_args()
    try:
        if getattr(args, "warmup", 0) < 0:
            raise ValueError("warmup must be nonnegative")
        if args.action == "compare":
            left, right = (json.loads(path.read_text()) for path in (args.baseline, args.candidate))
            return int(comparison(left, right, sys.stdout) > 0)
        if args.action == "report":
            r = analyse(args.batches, args.out, args.warmup)
            print(json.dumps(dict(counts=r["counts"], frames=r["frames"])))
            return int("incomplete" in r["counts"] or "different" in r["counts"])
        if args.action == "timing":
            data = timing(args.csv, args.warmup)
        else:
            if not args.serial and (args.seconds or args.package):
                raise ValueError("--seconds and --package require --serial")
            data = surface(args.jsonl, args.window_ns, serial=args.serial, seconds=args.seconds or 30,
                           package=args.package or "com.openggf.android.dev",
                           allow_refresh_changes=args.allow_refresh_changes)
        print(json.dumps(data, indent=2, allow_nan=False))
        return 0
    except (OSError, subprocess.SubprocessError, csv.Error, ValueError, TypeError, KeyError) as error:
        cli.error(str(error))


if __name__ == "__main__":
    sys.exit(main())
