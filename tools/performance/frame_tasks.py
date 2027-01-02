"""Observe Linux scheduler and fault counters in a single child JVM.

Origin: December 2026 Marble Garden first-draw investigation. Inputs are an
opt-in level_suite command and its measured frame timestamps. No arbitrary
PIDs, tracing privileges, cache flushes or changes to the timed Java loop.
"""
from array import array
from contextlib import contextmanager, ExitStack
import os
from pathlib import Path
import re
import subprocess
import sys
import time

DEFAULT_NAMES = r"java(?::.*)?|main"
MARGIN = 100_000  # ns. Instant.now() follows the frame's monotonic start.
FIELDS = "begin_ns end_ns cpu_ns runnable_ns slices minor major".split()


def settings(args, count):
    if args.task_frame is None:
        if args.task_delay is not None or args.task_name is not None:
            raise ValueError("use --task-delay and --task-name only with --task-frame")
        return None
    if not sys.platform.startswith("linux") or not Path("/proc/self/schedstat").is_file():
        raise ValueError("--task-frame requires Linux with /proc task scheduling counters")
    if args.task_frame < 0 or count != 1:
        raise ValueError("use --task-frame with a nonnegative frame and exactly one case")
    delay = args.task_delay
    if delay is None:
        delay = max(0, args.task_frame // 60 - 1) if args.paced else 0
    if not 0 <= delay < args.timeout:
        raise ValueError("task sampling must start before the timeout")
    names = args.task_name if args.task_name is not None else DEFAULT_NAMES
    re.compile(names)
    return dict(frame=args.task_frame, delay=delay, names=names)


def counters(stat, schedstat):
    # A comm may contain spaces and even ')'. State is field 3, minflt 10
    # and majflt 12. Ignore both counters for reaped children.
    fields = stat.rsplit(b") ", 1)[-1].split()
    ticks = schedstat.split()
    if len(fields) < 10 or len(ticks) != 3:
        raise ValueError("incomplete /proc counters")
    return tuple(map(int, (*ticks, fields[7], fields[9])))


@contextmanager
def open_task(path):
    with (path / "stat").open("rb", buffering=0) as stat, (path / "schedstat").open("rb", buffering=0) as sched:
        yield stat, sched


def discover(root, pattern, files, recordings, active):
    for task in root.iterdir():
        if task.name in recordings:
            continue
        try:
            name = (task / "comm").read_text(errors="replace").rstrip("\n")
            if not pattern.fullmatch(name):
                continue
            stat, sched = files.enter_context(open_task(task))
        except (FileNotFoundError, ProcessLookupError):
            continue  # short-lived JVM worker
        values = array("Q")
        recordings[task.name] = name, values
        active[task.name] = stat, sched, values


def collect(child, config, deadline):
    try:
        child.wait(timeout=config["delay"])
        return {}
    except subprocess.TimeoutExpired:
        pass
    root = Path("/proc") / str(child.pid) / "task"
    pattern = re.compile(config["names"])
    until = min(time.monotonic() + 30, deadline)
    recordings, active = {}, {}
    scan = total = 0
    # Bound both duration and storage (56 MB of counters). No writes while
    # Java is running. Keep open task files so a reused TID cannot silently
    # turn an existing series into a different task.
    with ExitStack() as files:
        while time.monotonic() < until and total < 1_000_000 and child.poll() is None:
            if time.monotonic() >= scan:
                scan = time.monotonic() + .05
                try:
                    discover(root, pattern, files, recordings, active)
                except (FileNotFoundError, ProcessLookupError):
                    break  # the child exited
            for tid, (stat, sched, values) in list(active.items()):
                begin = time.time_ns()
                try:
                    state = os.pread(stat.fileno(), 1024, 0)
                    ticks = os.pread(sched.fileno(), 128, 0)
                except (FileNotFoundError, ProcessLookupError):
                    del active[tid]
                    continue
                end = time.time_ns()
                if state and ticks:
                    values.extend((begin, end, *counters(state, ticks)))
                    total += 1
            time.sleep(.00018)
    return recordings


def measure(cmd, config, timeout, **kwargs):
    with subprocess.Popen(cmd, **kwargs) as child:
        deadline = time.monotonic() + timeout
        try:
            recordings = collect(child, config, deadline)
            child.wait(timeout=max(0, deadline - time.monotonic()))
        except BaseException:
            child.kill()
            raise
        return child.returncode, (config["frame"], recordings)


def window(recordings, rows, frame):
    """Retain just the raw samples strictly inside this frame's work."""
    if not 0 <= frame < len(rows):
        raise ValueError(f"missing measured frame {frame}")
    row = rows[frame]
    epoch = int(row["epoch_us"]) * 1000
    work = int(row["work_ns"])
    for other in rows[max(0, frame - 1):frame + 2]:
        wall = int(other["epoch_us"]) * 1000 - epoch
        mono = int(other["start_ns"]) - int(row["start_ns"])
        if abs(wall - mono) > MARGIN:
            raise ValueError("wall and monotonic frame clocks disagree")
    samples = []
    width = len(FIELDS)
    for tid, (name, values) in recordings.items():
        group = []
        for i in range(0, len(values), width):
            if values[i] >= epoch + MARGIN and values[i + 1] <= epoch + work - MARGIN:
                a, b, *counts = values[i:i + width]
                group.append([a - epoch, b - epoch, *counts])
        if len(group) >= 2:
            samples.append(dict(tid=tid, name=name, readings=group))
    if not samples:
        raise ValueError(f"no task sample pair inside frame {frame}, check --task-delay, --task-name and work duration")
    return dict(frame=frame, epoch_us=epoch // 1000, work_ns=work, margin_ns=MARGIN, fields=FIELDS, tasks=samples)


def summarize(data, row, frame):
    if (data["frame"] != frame or data["epoch_us"] != int(row["epoch_us"])
            or data["work_ns"] != int(row["work_ns"]) or data["margin_ns"] != MARGIN
            or data["fields"] != FIELDS or not data["tasks"]):
        raise ValueError("task recording does not match frame")
    result = []
    for task in data["tasks"]:
        readings = task["readings"]
        if len(readings) < 2:
            raise ValueError("need two task samples")
        for sample in readings:
            if (len(sample) != len(FIELDS) or any(type(v) is not int or v < 0 for v in sample)
                    or not MARGIN <= sample[0] <= sample[1] <= data["work_ns"] - MARGIN):
                raise ValueError("invalid task sample")
        largest = 0
        for a, b in zip(readings, readings[1:]):
            if b[0] < a[1] or any(x > y for x, y in zip(a[2:], b[2:])):
                raise ValueError("task clocks or counters went backwards")
            largest = max(largest, b[1] - a[0])
        first, last = readings[0], readings[-1]
        change = {key: last[i] - first[i] for i, key in enumerate(FIELDS[2:], 2)}
        result.append(dict(tid=task["tid"], name=task["name"], samples=len(readings),
                           begin_ns=first[0], end_ns=last[1], max_gap_ns=largest, **change))
    return sorted(result, key=lambda t: (-t["major"], -t["cpu_ns"], t["tid"]))
