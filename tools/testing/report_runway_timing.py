#!/usr/bin/env python3
"""Correlate paired cold runway and native captures with HotSpot safepoints.

Input is one Maven console LOG per fresh JVM and its sibling LOGSTEM-jvm-%p.events
from -Xlog:gc,safepoint,gc+metaspace=debug:file=...:timenanos,tags. Use the PID
printed by TestHostedCartridgeHandoff, never Maven's PID. Linux HotSpot and the
test both use the monotonic clock. See the continuous track reproduction notes.
Fails if a log is incomplete, the timed test failed, or a metadata GC or
allocation safepoint fell between launch release and the end of the controls.
Also rejects incomplete preparation, repeated passage images or a skipped
or repeated gameplay step. Use --stock-opening for the independent, unhosted
source fight and escape only. Optional --pictures compares the PNG sequence from
repeated trials of the same input and publication tick on the same renderer.
Use LOGSTEM-pictures/track-NNN.png. Optional --loads uses the sibling .classes,
.mem and .indy traces with uptime, timenanos, tid and tags decorations.
Origin: OpenGGF Boss Rush HUD review, 13 December 2026.
"""

import argparse
from collections import Counter
from pathlib import Path
import re
import sys


PHASES = ("Escape", "Runway", "Approach", "Retry", "NativeIntro")


def one(pattern: str, text: str) -> tuple[str, ...]:
    matches = list(re.finditer(pattern, text, re.MULTILINE))
    if len(matches) != 1:
        raise ValueError(f"expected one {pattern!r}, found {len(matches)}")
    return matches[0].groups()


def load_kind(name: str) -> str:
    if "$$Lambda/" in name:
        return "lambda"
    if "$$StringConcat/" in name:
        return "concat"
    if name.startswith(("java.lang.invoke.LambdaForm$", "java.lang.invoke.BoundMethodHandle$Species_")):
        return "adapter"
    if name.startswith(("jdk.internal.reflect.", "sun.reflect.")) and "Accessor" in name:
        return "accessor"
    return "other-hidden" if "/0x" in name else "named"


def load_window(stem: Path, release: int, seconds: tuple[float, float]) -> None:
    """HotSpot 25, 64-bit. Cross-check the word count against each GC before reporting KiB."""
    start, end = (release + round(t * 1e9) for t in seconds)
    if start >= end:
        raise ValueError("empty load window")

    def events(extension: str):
        with stem.with_name(stem.name + extension).open(encoding="utf-8") as stream:
            for line in stream:
                match = re.match(r"\[([\d.]+)s\]\[(\d+)ns\]\[(\d+)\]\[[^]]+\] (.*)", line)
                if match:
                    yield int(match[2]), match[3], match[4]

    committed = verified = before = after = 0
    owners = Counter()
    for stamp, tid, detail in events(".mem"):
        delta = re.search(r"\.\.\. (un)?committed (\d+) (?:additional )?words\.", detail)
        if delta:
            committed += int(delta[2]) * (-8 if delta[1] else 8)
            if stamp < start:
                before = committed
            elif stamp < end:
                owners[tid] += 1
            if stamp < end:
                after = committed
        actual = re.search(r"\bMetaspace\s+used \d+K, committed (\d+)K", detail)
        if actual:
            if int(actual[1]) * 1024 != committed:
                raise ValueError("metaspace accounting disagrees with HotSpot")
            verified += 1
    if not verified or not before:
        raise ValueError("missing 64-bit HotSpot metaspace trace")

    loads = Counter()
    indys = Counter()
    sources = resolutions = 0
    for stamp, _, detail in events(".classes"):
        if " source: " in detail:
            sources += 1
            if start <= stamp < end:
                loads[load_kind(detail.split()[0])] += 1
    for stamp, _, detail in events(".indy"):
        if "resolve_invokedynamic Bootstrap" in detail:
            resolutions += 1
        if start <= stamp < end:
            site = re.search(r"resolve_invokedynamic Bootstrap in (\S+) indy#\d+@CP\[\d+\] (\w+):", detail)
            if site:
                indys[site[2]] += 1
    if not sources or not resolutions:
        raise ValueError("missing class or indy log channel")
    print(f"  release {seconds[0]:+.3f}…{seconds[1]:+.3f} s, committed "
          f"{before // 1024} → {after // 1024} KiB, commit events by thread {dict(owners)}")
    concat = sum(n for method, n in indys.items() if "Concat" in method)
    print(f"  {loads.total()} classes {dict(loads)}, {indys.total()} indy sites including {concat} concat")


def report(log: Path, loads: tuple[float, float] | None = None, *, stock_opening: bool = False) -> bool:
    text = log.read_text(encoding="utf-8")
    if "Hosted route preflight completed" in text or "Could not preflight hosted entrance" in text:
        raise ValueError("incomplete route preflight")
    pid, = one(r"^Capture JVM (\d+)$", text)
    events = log.with_name(f"{log.stem}-jvm-{pid}.events").read_text(encoding="utf-8")
    if "[gc,metaspace" not in events or "[safepoint" not in events:
        raise ValueError("missing GC metadata or safepoint log channel")
    label = "Stock load" if stock_opening else "Route setup"
    setup, release = map(int, one(rf"^{label} (\d+)\.\.(\d+) ns$", text))
    if setup >= release:
        raise ValueError("invalid setup window")
    last = release
    windows = {}
    phases = ("Opening", "Escape") if stock_opening else PHASES
    for phase in phases:
        start, end = map(int, one(rf"^Window {phase} (\d+)\.\.(\d+) ns$", text))
        if not last <= start < end:
            raise ValueError(f"invalid or out-of-order {phase} window")
        windows[phase] = start, end
        last = end

    # An allocation request can be satisfied without collecting. Count the
    # safepoint and the actual GC separately. Include gaps between captures.
    counts = Counter()
    active = []
    points = []
    for match in re.finditer(r"^\[(\d+)ns\]\[.*?\] (.+)$", events, re.MULTILINE):
        end, detail = int(match[1]), match[2]
        point = re.search(r'Safepoint "([^"]+)".*Total: (\d+) ns', detail)
        start = end
        if point:
            start -= int(point[2])
            points.append((start, end, point[1]))
            if point[1] != "CollectForMetadataAllocation":
                continue
            cause = "metadata safepoint"
        elif "Metadata GC Threshold" in detail and "Pause" in detail:
            cause = "metadata GC"
        else:
            continue
        if end <= release:
            counts["launch", cause] += 1
        elif start <= last:
            phase = next((p for p, (a, b) in windows.items() if start <= b and a <= end),
                         "first fight" if end < windows["Escape"][0] else "between phases")
            active.append(f"{phase} {cause} ending at {end} ns")
    if not any(end <= setup for _, end, _ in points):
        raise ValueError("missing monotonic safepoint timestamps for launch")

    print(f"{log.stem} (PID {pid})  setup {(release-setup)/1e6:.2f} ms, "
          f"launch metadata GCs {counts['launch', 'metadata GC']}, "
          f"launch metadata safepoints {counts['launch', 'metadata safepoint']}, "
          f"after release {len(active)}")
    if loads is not None:
        load_window(log.with_name(f"{log.stem}-jvm-{pid}"), release, loads)
    for event in active:
        print(f"  {event}")
    cadence = ("Escape",) if stock_opening else ("Escape", "Passage", "Retry")
    for phase in cadence:
        peak, lost = one(rf"^Cadence {phase} \w+ longest interval ([\d.]+)ms lost periods (\d+)", text)
        print(f"  {phase} peak {peak} ms, lost {lost}")
        for gap in re.finditer(rf"^Gap {phase} #(\d+) from (\d+)ns total ([\d.]+)ms .+$", text, re.MULTILINE):
            t = int(gap[2])
            finish = t + round(float(gap[3]) * 1e6)
            overlaps = [f"{name} {(min(b, finish)-max(a, t))/1e6:.3f} ms"
                        for a, b, name in points if a < finish and t < b]
            if overlaps or int(lost):
                print("   ", gap[0], "overlap", ", ".join(overlaps) or "none")
    build, = one(r"^\[\w+\] BUILD (SUCCESS|FAILURE)$", text)
    if stock_opening:
        return not active and build == "SUCCESS"
    same, skipped = one(r"^Cadence Passage .*same pixels (\d+) ordinal breaks (\d+)$", text)
    if int(same) or int(skipped):
        print(f"  Passage repeats {same}, nonconsecutive gameplay steps {skipped}")
    return not active and not int(same) and not int(skipped) and build == "SUCCESS"


def compare_pictures(logs: list[Path]) -> bool:
    """Require a matching trial for each route, renderer and publication tick."""
    groups = {}
    for log in dict.fromkeys(path.resolve() for path in logs):
        text = log.read_text(encoding="utf-8")
        renderer, = one(r"^Renderer (.+)$", text)
        source, = one(r"^Escape (\w+) peak ", text)
        boss, = one(r"^Worker .* (\w+) attackable at ", text)
        tick, = one(r"^Handoff \w+ \+0 frame (\d+) ", text)
        groups.setdefault((renderer, source, boss, tick), []).append(log)

    ok = True
    for group in groups.values():
        if len(group) < 2:
            print(f"{group[0].stem} has no matching trial", file=sys.stderr)
            ok = False
            continue
        different = []
        for age in range(141):
            pictures = {log.with_name(log.stem + "-pictures").joinpath(f"track-{age:03}.png").read_bytes()
                        for log in group}
            if not all(picture.startswith(bytes.fromhex("89504e470d0a1a0a")) for picture in pictures):
                raise ValueError(f"invalid PNG in {group[0].stem} group at +{age}")
            if len(pictures) != 1:
                different.append(age)
        names = ", ".join(log.stem for log in group)
        print(f"Pictures {names}  {141-len(different)}/141 identical")
        if different:
            print(f"  different steps after publication {different}")
            ok = False
    return ok


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("logs", type=Path, nargs="+")
    parser.add_argument("--loads", type=float, nargs=2, metavar=("START", "END"),
                        help="class, indy and committed metaspace changes in seconds from route release")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--stock-opening", action="store_true",
                      help="analyse the fresh, unhosted emeraldHillStockOpening control")
    mode.add_argument("--pictures", action="store_true",
                      help="compare track PNGs from repeated fresh JVMs using identical input")
    args = parser.parse_args()
    ok = True
    for log in args.logs:
        try:
            if not report(log, args.loads, stock_opening=args.stock_opening):
                ok = False
        except (ValueError, OSError) as error:
            print(f"{log}: {error}", file=sys.stderr)
            ok = False
    if args.pictures:
        try:
            if not compare_pictures(args.logs):
                ok = False
        except (ValueError, OSError) as error:
            print(f"Pictures unavailable for comparison ({error})", file=sys.stderr)
            ok = False
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
