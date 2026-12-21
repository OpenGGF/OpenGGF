#!/usr/bin/env python3
"""Measure presented pictures on an Android SurfaceView from SurfaceFlinger --latency.

Use a running OpenGGF device or a saved single-layer latency dump. The Android
terrain investigation (December 2026) needed a check independent of game ticks
and buffer swaps. SurfaceFlinger only retains a short history for each layer.
"""

import argparse
import math
import os
from pathlib import Path
import shlex
import subprocess


def measure(lines, limit):
    """Summarise a suffix of actual presentation times. All input times are ns."""
    lines = iter(line for line in lines if line.strip())
    period = int(next(lines, "0"))
    if period <= 0:
        raise ValueError("Missing display period. Check SurfaceFlinger latency support.")
    times = []
    interrupted = False
    for line in lines:
        # Desired presentation time, actual presentation time, frame ready time.
        _, actual, _ = map(int, line.split())
        if not 0 < actual < (1 << 63) - 1:
            interrupted = True
            continue
        # Keep the last complete run. A pending fence at the end is normal,
        # but a missing time between two pictures would create a false hitch.
        if interrupted:
            times.clear()
            interrupted = False
        if times and actual < times[-1]:
            raise ValueError("Presentation timestamps went backwards.")
        times.append(actual)
    # Multiple submissions can share a presentation. Count that instant once.
    stamps = list(dict.fromkeys(times[-limit:]))
    if len(stamps) < 2:
        raise ValueError("No presentation interval. Keep the level visible and try again.")
    gaps = sorted((b - a) / 1e6 for a, b in zip(stamps, stamps[1:]))
    return {
        "samples": min(len(times), limit),
        "distinct": len(stamps),
        "period_ms": period / 1e6,
        "pictures_per_second": len(gaps) * 1e9 / (stamps[-1] - stamps[0]),
        "gap_p95_ms": gaps[math.ceil(0.95 * len(gaps)) - 1],
        "gap_max_ms": gaps[-1],
    }


def select_layer(names, package):
    prefixes = (f"SurfaceView[{package}/", f"SurfaceView - {package}/")
    views = [name for name in names if name.startswith(prefixes)]
    candidates = [name for name in views if "(BLAST)" in name] or views
    if len(candidates) != 1:
        raise ValueError(f"Expected one active SurfaceView for {package}, found {len(candidates)}.")
    return candidates[0]


def read_device(serial, package):
    sdk = Path(os.environ.get("ANDROID_HOME") or Path.home() / "Android/Sdk")
    adb = sdk / "platform-tools/adb"

    def query(*args):
        return subprocess.check_output(
            [str(adb) if adb.is_file() else "adb", "-s", serial, "shell",
             "dumpsys", "SurfaceFlinger", *args], text=True, timeout=10).splitlines()

    layer = select_layer(query("--list"), package)
    return query("--latency", shlex.quote(layer))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--serial", help="ADB serial of the running device")
    source.add_argument("--input", type=Path, help="Saved dumpsys SurfaceFlinger --latency output")
    parser.add_argument("--package", default="com.openggf.android.dev", help="OpenGGF application ID")
    parser.add_argument("--samples", type=int, default=100, help="Maximum trailing valid timestamps")
    args = parser.parse_args()
    if args.samples < 2:
        parser.error("--samples must be at least 2")
    try:
        lines = args.input.read_text().splitlines() if args.input else read_device(args.serial, args.package)
        result = measure(lines, args.samples)
    except (OSError, subprocess.SubprocessError, ValueError) as error:
        parser.error(str(error))
    print("{distinct} distinct presentations in {samples} samples at {period_ms:.2f} ms refresh. "
          "{pictures_per_second:.2f} pictures/s, p95 gap {gap_p95_ms:.2f} ms, "
          "longest gap {gap_max_ms:.2f} ms.".format(**result))


if __name__ == "__main__":
    main()
