"""Read app-local stop-the-world GC slices from a dalvik atrace capture."""

from collections import defaultdict
from pathlib import Path
import re
from statistics import median
import sys

MARKER = re.compile(
    r"-(\d+)\s+\(\s*\d+\)\s+\[\d+\].*? (\d+\.\d+): "
    r"tracing_mark_write: (B|E)\|(\d+)(?:\|(.*))?$"
)


def pause_times(path):
    stacks = defaultdict(list)
    intervals = []
    window = None
    with path.open() as trace:
        for line in trace:
            match = MARKER.search(line)
            if not match:
                continue
            thread, timestamp, kind, process, name = match.groups()
            timestamp = float(timestamp)
            stack = stacks[process, thread]
            if kind == "B":
                stack.append((timestamp, name))
            elif stack:
                start, name = stack.pop()
                if name == "OpenGGF probe frames":
                    window = process, start, timestamp
                elif name == "Mutator threads suspended for ScopedPause":
                    if any(parent.endswith(" GC") for _, parent in stack):
                        intervals.append((process, start, timestamp))
    if window is None:
        raise ValueError(f"No complete probe window in {path}")
    process, begin, end = window
    return [(min(stop, end) - max(start, begin)) * 1000
            for pid, start, stop in intervals if pid == process and start < end and stop > begin]


for filename in sys.argv[1:]:
    path = Path(filename)
    pauses = pause_times(path)
    if pauses:
        print(f"{path.name}: {len(pauses)} GC pauses, median {median(pauses):.3f} ms,"
              f" max {max(pauses):.3f} ms, total {sum(pauses):.3f} ms")
    else:
        print(f"{path.name}: no GC pause slices in the frame window")
