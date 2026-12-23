#!/usr/bin/env python3
"""Compare submitted pictures over the same gameplay updates in live host CSVs.

Supply all iterations from boot, including warmup. Each row records the mode,
services this iteration (svc), a swap flag (pic), cumulative swaps (swapCount),
discarded wall time (discard), measurement flag (measured), start and work.
All times are nanoseconds. Use the end of work, including swap, for both bounds.
These are app timings. Use SurfaceFlinger separately to check visible motion.
Origin: Android Angel Island title-card investigation, 2026-12-21.
"""

import argparse
import csv
import json
import math
from pathlib import Path


def measure(rows, first, last):
    """Use only intervals with both completions inside the requested window."""
    if not 0 <= first < last:
        raise ValueError("expected nonnegative, increasing update bounds")
    update = 0
    points = []
    for row in rows:
        if row["mode"] != "LEVEL":
            if first <= update < last and points:
                raise ValueError("level interrupted inside window")
            continue
        ticks = int(row["svc"])
        if ticks < 0:
            raise ValueError("negative service count")
        update += ticks
        if update > last:
            break
        if update < first:
            continue
        if not int(row["measured"]):
            raise ValueError("window overlaps unmeasured iterations")
        if int(row["pic"]):
            points.append((update, int(row["start"]) + int(row["work"]),
                           int(row["swapCount"]), int(row["discard"])))
    if update < last or len(points) < 2:
        raise ValueError("incomplete window or fewer than two swaps")
    gaps = []
    for a, b in zip(points, points[1:]):
        if b[1] <= a[1] or b[2] != a[2] + 1 or b[3] < a[3]:
            raise ValueError("missing swap or non-monotonic recording")
        gaps.append((b[1] - a[1]) / 1e6)
    start, end = points[0], points[-1]
    seconds = (end[1] - start[1]) / 1e9
    return dict(first=start[0], last=end[0], intervals=len(gaps),
                picturesPerSecond=len(gaps) / seconds,
                updatesPerSecond=(end[0] - start[0]) / seconds,
                p95GapMs=sorted(gaps)[math.ceil(.95 * len(gaps)) - 1],
                maxGapMs=max(gaps), discardedMs=(end[3] - start[3]) / 1e6)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--first", type=int, required=True)
    parser.add_argument("--last", type=int, required=True)
    parser.add_argument("runs", nargs="+", type=Path)
    args = parser.parse_args()
    for path in args.runs:
        with path.open(newline="") as source:
            result = measure(csv.DictReader(source), args.first, args.last)
        print(json.dumps({"file": str(path), **result}))


if __name__ == "__main__":
    main()
