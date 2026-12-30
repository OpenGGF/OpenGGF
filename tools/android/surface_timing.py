#!/usr/bin/env python3
"""Measure presented pictures on an Android SurfaceView from SurfaceFlinger --latency.

Use a running OpenGGF device or a saved single-layer latency dump. The Android
terrain investigation (December 2026) needed a check independent of game ticks
and buffer swaps. SurfaceFlinger only retains a short history for each layer.
For a short event such as the Angel Island title card, compare the same two
game events on each launch using that launch's device monotonic timestamps.
"""

import argparse
from collections import Counter
import json
import math
import os
from pathlib import Path
import re
import shlex
import subprocess
import time


LONG_GAP_NS = 25_000_000
# Scale by 60 to compare integer nanoseconds without rounding the target period.
CADENCE_TOLERANCE = 3_000_000 * 60


def first_long_gap(previous, current, repeated):
    """Locate a threshold crossing, without assigning a cause or inferring a buffer."""
    desired, actual, ready = current
    last_desired, last_actual, last_ready = previous
    if (actual in repeated or last_actual in repeated
            or not 0 < last_desired <= last_actual or not 0 < desired <= actual
            or not 0 < last_ready <= last_actual or not 0 < ready <= actual
            or desired < last_desired or ready < last_ready):
        return "uncertain"
    if desired - last_desired > LONG_GAP_NS:
        return "desired"
    if ready - last_ready > LONG_GAP_NS:
        return "ready"
    return "display"


def history(lines):
    """Return the refresh period and the most recent uninterrupted presentation records."""
    lines = iter(line for line in lines if line.strip())
    period = int(next(lines, "0"))
    if period <= 0:
        raise ValueError("Missing display period. Check SurfaceFlinger latency support.")
    frames = []
    interrupted = False
    for line in lines:
        # Desired presentation time, actual presentation time, frame ready time.
        desired, actual, ready = map(int, line.split())
        if not 0 < actual < (1 << 63) - 1:
            interrupted = True
            continue
        # Keep the last complete run. A pending fence at the end is normal,
        # but a missing time between two pictures would create a false hitch.
        if interrupted:
            frames.clear()
            interrupted = False
        if frames and actual < frames[-1][1]:
            raise ValueError("Presentation timestamps went backwards.")
        frames.append((desired, actual, ready))
    return period, frames


def cadence_stats(intervals):
    """Compare ordered intervals in ns to 60 Hz, including on 120 Hz panels.

    A Galaxy S21 Ultra alternated between 8 and 25 ms for 13 intervals.
    Percentiles hide that ordering. Count each late interval only once
    when an adjacent short interval brings the pair within 3 ms of two ticks.
    """
    tolerance = CADENCE_TOLERANCE
    errors = [duration * 60 - 10**9 for duration in intervals]
    short = long = paired = episodes = length = longest = 0
    start = None
    for i, error in enumerate(errors):
        if abs(error) <= tolerance:
            length = 0
            continue
        if not length:
            episodes += 1
        length += 1
        if length > longest:
            longest = length
            start = i + 1 - length
        if error < 0:
            short += 1
        else:
            long += 1
            if any(0 <= j < len(errors) and errors[j] < -tolerance
                   and abs(errors[j] + error) <= tolerance for j in (i - 1, i + 1)):
                paired += 1
    counts = dict(intervals=len(errors), short=short, long=long, uneven=short + long)
    streaks = dict(episodes=episodes, longest=longest, first_interval=start, paired_long=paired)
    return counts, streaks


def cadence_pairs(stamps, ready):
    """Use the same two pictures for the ready and display intervals.

    A queue can smooth a late submission or introduce an uneven interval.
    Count the relationship without inferring which part of the stack caused it.
    """
    pairs = dict(both_within=0, ready_only=0, display_only=0, both_uneven=0, uncertain=0)
    for a, b in zip(stamps, stamps[1:]):
        if a not in ready or b not in ready or ready[b] <= ready[a]:
            pairs["uncertain"] += 1
            continue
        uneven_ready = abs((ready[b] - ready[a]) * 60 - 10**9) > CADENCE_TOLERANCE
        uneven_display = abs((b - a) * 60 - 10**9) > CADENCE_TOLERANCE
        if uneven_ready:
            pairs["both_uneven" if uneven_display else "ready_only"] += 1
        else:
            pairs["display_only" if uneven_display else "both_within"] += 1
    return pairs


def measure(lines, limit=None, *, window_ns=None, stages=False, following=(),
            cadence=False, allow_refresh_changes=False):
    """Count intervals across one or more overlapping dumps of the same layer."""
    if window_ns is not None and limit is not None:
        raise ValueError("Choose a timestamp window or a trailing sample count.")
    if limit is not None and limit < 2:
        raise ValueError("At least two samples are required.")
    period, frames = history(lines)
    observed = [period]
    for later in following:
        refresh, more = history(later)
        if ((period != refresh and not allow_refresh_changes)
                or not frames or not more or more[-1][1] <= frames[-1][1]):
            raise ValueError("Expected the same refresh period and a later presentation.")
        # Match all three timestamps across at least one complete interval.
        # Joining by presentation time alone could hide a missing buffer.
        observed.append(refresh)
        # The suffix cannot be longer than the incoming history.
        start = next((i for i in range(max(0, len(frames) - len(more)), len(frames))
                      if frames[i] == more[0]), len(frames))
        overlap = len(frames) - start
        if overlap < 2 or more[0][1] == frames[-1][1] or frames[start:] != more[:overlap]:
            raise ValueError("Dumps must share a continuous, identical presentation interval.")
        frames.extend(more[overlap:])
    # Identify ambiguous instants before a suffix can cut through a group.
    counts = Counter(frame[1] for frame in frames)
    repeated = {stamp for stamp, count in counts.items() if count > 1}
    if window_ns is not None:
        first, last = window_ns
        if not 0 <= first < last:
            raise ValueError("Expected increasing, nonnegative timestamps in nanoseconds.")
        if not frames or frames[0][1] > first or frames[-1][1] < last:
            raise ValueError("The complete window is missing from the continuous display history.")
        frames = [frame for frame in frames if first <= frame[1] <= last]
    elif limit is not None:
        frames = frames[-limit:]
    # Multiple submissions can share a presentation. Count that instant once.
    stamps = list(dict.fromkeys(frame[1] for frame in frames))
    if len(stamps) < 2:
        raise ValueError("No presentation interval. Keep the level visible and try again.")
    periods = [b - a for a, b in zip(stamps, stamps[1:])]
    gaps = sorted(period_ns / 1e6 for period_ns in periods)
    result = {
        "samples": len(frames),
        "distinct": len(stamps),
        "period_ms": period / 1e6,
        "pictures_per_second": len(gaps) * 1e9 / (stamps[-1] - stamps[0]),
        "gap_p95_ms": gaps[math.ceil(0.95 * len(gaps)) - 1],
        "gap_max_ms": gaps[-1],
        "gaps_over_25_ms": sum(gap > LONG_GAP_NS / 1e6 for gap in gaps),
    }
    if allow_refresh_changes:
        # Headers describe whole dumps, not individual picture times, and
        # the history may be wider than the requested measurement window.
        result["history_dumps_by_period_ns"] = dict(Counter(observed))
        result["history_period_changes"] = sum(a != b for a, b in zip(observed, observed[1:]))
        if result["history_period_changes"]:
            result["period_ms"] = None
    if cadence:
        result["cadence_60hz"], result["cadence_sequences"] = cadence_stats(periods)
        # A shared presentation cannot be attributed to an individual buffer.
        ready_by_stamp = {actual: ready for _, actual, ready in frames
                          if actual not in repeated and 0 < ready <= actual}
        result["cadence_pairs"] = cadence_pairs(stamps, ready_by_stamp)
        waits = sorted(actual - ready for actual, ready in ready_by_stamp.items())
        result["ready_to_display_ms"] = {
            "samples": len(waits),
            "p50": waits[(len(waits) - 1) // 2] / 1e6 if waits else None,
            "p95": waits[math.ceil(.95 * len(waits)) - 1] / 1e6 if waits else None,
        }
    if stages:
        long_gaps = Counter(first_long_gap(a, b, repeated) for a, b in zip(frames, frames[1:])
                            if b[1] - a[1] > LONG_GAP_NS)
        result["stages"] = {key: long_gaps[key] for key in ("desired", "ready", "display", "uncertain")}
    return result


def select_layer(names, package):
    # Android 15 wraps each name: RequestedLayerState{NAME#1 parentId=2 z=3}
    names = [re.sub(r"^RequestedLayerState\{(.*?#\d+)(?: .*)?\}$", r"\1", name.strip()) for name in names]
    prefixes = (f"SurfaceView[{package}/", f"SurfaceView - {package}/")
    views = [name for name in names if name.startswith(prefixes)]
    candidates = [name for name in views if "(BLAST)" in name] or views
    if len(candidates) != 1:
        raise ValueError(f"Expected one active SurfaceView for {package}, found {len(candidates)}.")
    return candidates[0]


def device_reader(serial, package):
    """Resolve the layer once so a recording cannot follow a replacement surface."""
    sdk = Path(os.environ.get("ANDROID_HOME") or Path.home() / "Android/Sdk")
    adb = sdk / "platform-tools/adb"

    def query(*args):
        return subprocess.check_output(
            [str(adb) if adb.is_file() else "adb", "-s", serial, "shell",
             "dumpsys", "SurfaceFlinger", *args], text=True, timeout=10).splitlines()

    layer = select_layer(query("--list"), package)
    return lambda: query("--latency", shlex.quote(layer))


def read_device(serial, package):
    return device_reader(serial, package)()


def record(path, serial, package, seconds):
    """Save overlapping raw dumps. Bound the sample by device presentation times."""
    if seconds <= 0:
        raise ValueError("Recording duration must be positive.")
    read = device_reader(serial, package)
    with path.open("x") as stream:
        def snapshot():
            packet = read()
            _, frames = history(packet)
            if not frames:
                raise ValueError("No presentations. Keep the game visible throughout the capture.")
            stream.write(json.dumps(packet) + "\n")
            stream.flush()
            return frames[-1][1]

        start = snapshot()
        deadline = time.monotonic() + seconds
        # A dump can contain just over one second on a 120 Hz panel.
        while True:
            time.sleep(.6)
            end = snapshot()
            if time.monotonic() >= deadline:
                return start, end


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--serial", help="ADB serial of the running device")
    source.add_argument("--input", type=Path, action="append",
                        help="Saved SurfaceFlinger --latency dump. Repeat in order for overlapping dumps.")
    parser.add_argument("--package", default="com.openggf.android.dev", help="OpenGGF application ID")
    parser.add_argument("--stages", action="store_true",
                        help="For long display gaps, show where the interval first exceeded 25 ms")
    span = parser.add_mutually_exclusive_group()
    span.add_argument("--samples", type=int, help="Maximum trailing valid timestamps (default 100)")
    span.add_argument("--window-ns", type=int, nargs=2, metavar=("START", "END"),
                      help="Inclusive device monotonic time bounds in ns, covered by the supplied history")
    args = parser.parse_args()
    if args.samples is None and args.window_ns is None:
        args.samples = 100
    try:
        dumps = (path.read_text().splitlines() for path in args.input or ())
        lines = next(dumps) if args.input else read_device(args.serial, args.package)
        result = measure(lines, args.samples, window_ns=args.window_ns, stages=args.stages,
                         cadence=args.stages, following=dumps)
    except (OSError, subprocess.SubprocessError, ValueError) as error:
        parser.error(str(error))
    print("{distinct} distinct presentations in {samples} samples at {period_ms:.2f} ms refresh. "
          "{pictures_per_second:.2f} pictures/s, p95 gap {gap_p95_ms:.2f} ms, "
          "longest gap {gap_max_ms:.2f} ms, {gaps_over_25_ms} intervals over 25 ms.".format(**result))
    if args.stages:
        print("Of those intervals, {desired} were already long at desired presentation time, "
              "{ready} first ran long at buffer readiness and {display} at display. "
              "{uncertain} could not be classified.".format(**result["stages"]))
        print("{uneven}/{intervals} intervals outside 60 Hz ±3 ms ({short} short, {long} long)."
              .format(**result["cadence_60hz"]))
        print("{ready_only} uneven at readiness only, {display_only} at display only, "
              "{both_uneven} at both. {both_within} within tolerance and {uncertain} uncertain."
              .format(**result["cadence_pairs"]))
        if result["ready_to_display_ms"]["samples"]:
            print("Buffer ready to display, p50 {p50:.2f} ms and p95 {p95:.2f} ms over {samples} pictures."
                  .format(**result["ready_to_display_ms"]))


if __name__ == "__main__":
    main()
