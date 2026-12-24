#!/usr/bin/env python3
"""Measure Android display gaps from one SurfaceView's dumpsys SurfaceFlinger --latency output.

For an event, supply a CSV from the same run ending at the same swap. Use
start (iteration start), work (elapsed time including swap) and swap (duration)
in ns, pic (1 for a swap) and services (cumulative game updates). Check the
alignment with requested timestamps. Only actual timestamps give display gaps.
See AOSP FrameTracker::dumpStats, frameworks/native/services/surfaceflinger.
Origin: 2026-12-20 Angel Island first-sprite investigation on Android 12.
"""

import argparse
import csv
import json
import statistics
from pathlib import Path

PENDING = (1 << 63) - 1


def read_history(lines):
    source = iter(lines)
    period = int(next(source, "0"))
    records = []
    for line in source:
        if line.strip():
            desired, actual, ready = map(int, line.split())
            if records or desired or actual or ready:  # Initial unused ring slots
                records.append((desired, actual))
    if period <= 0 or len(records) < 2:
        raise ValueError("no display history for this layer")
    return period, records


def display_gaps(records):
    # Never join the two sides of an unresolved fence into a spurious hitch.
    return [b - a for (_, a), (_, b) in zip(records, records[1:]) if 0 < a < b < PENDING]


def match_update(period, records, frames, update):
    """Check the common suffix without searching for a nearby large gap."""
    swaps = [(int(row["services"]), int(row["start"]) + int(row["work"]) - int(row["swap"]))
             for row in frames if int(row["pic"]) == 1]
    if len(swaps) < len(records) or len(records) < 32:
        raise ValueError("need at least 32 display records and a swap for each one")
    swaps = swaps[-len(records):]
    if any(a > b or x >= y for (a, x), (b, y) in zip(swaps, swaps[1:])):
        raise ValueError("swaps must be from a single run in chronological order")
    i = next((j for j, (count, _) in enumerate(swaps) if count >= update), None)
    if i is None or i == 0:
        raise ValueError("the update and its predecessor must both be in the display history")

    offsets = [desired - start for (_, start), (desired, _) in zip(swaps, records)]
    centre = statistics.median(offsets)
    errors = [abs(offset - centre) for offset in offsets]
    p95 = sorted(errors)[int(len(errors) * .95)]
    local = max(errors[i - 1:i + 1])
    if max(p95, local) >= period / 4:
        raise ValueError("swap and display histories disagree by a quarter refresh or more")
    gaps = display_gaps(records[i - 1:i + 1])
    if not gaps:
        raise ValueError("missing or unordered presentation time at requested update")
    return dict(earlierUpdate=swaps[i - 1][0], through=swaps[i][0],
                desiredGapMs=(records[i][0] - records[i - 1][0]) / 1e6, presentGapMs=gaps[0] / 1e6,
                alignmentP95Ms=p95 / 1e6, eventAlignmentMaxMs=local / 1e6)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("history", type=Path, help="one SurfaceFlinger --latency text dump")
    parser.add_argument("--frames", type=Path, help="app frame CSV with matching end")
    parser.add_argument("--update", type=int, help="match the first swap reaching this update")
    args = parser.parse_args()
    if (args.frames is None) != (args.update is None):
        parser.error("use --frames and --update together")
    try:
        period, records = read_history(args.history.read_text().splitlines())
        gaps = display_gaps(records)
        if not gaps:
            raise ValueError("no consecutive completed presentations")
        result = dict(intervals=len(gaps), excluded=len(records) - 1 - len(gaps),
                      medianMs=statistics.median(gaps) / 1e6, maximumMs=max(gaps) / 1e6)
        if args.frames:
            with args.frames.open(newline="") as stream:
                result["event"] = match_update(period, records, csv.DictReader(stream), args.update)
    except (OSError, ValueError, KeyError, TypeError, csv.Error) as error:
        parser.error(str(error))
    print(json.dumps(result))


if __name__ == "__main__":
    main()
