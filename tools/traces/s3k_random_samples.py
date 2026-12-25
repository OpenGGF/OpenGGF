"""Compare S3K random seeds and capsule animals in the December 2026 beta audit.

Inputs are PlayerSnapshotAudit visits (-Daudit.contact.random=true) and
unmodified V5 auxiliary records. No state flows back into the game. A step
distance describes the two recorded seeds. It cannot identify the caller,
distinguish a load from a draw, or see changes between identical endpoints.
Use --draws with the optional GameRng observer to check actual call sites.
"""

import argparse
import gzip
import json
import struct
from collections import Counter, defaultdict
from itertools import pairwise
from pathlib import Path

from compare_player_snapshots import ROW, SIZE

SEED = struct.Struct(">Iq")
# skdisasm 8b2cf3c, loc_86820 through loc_868F2. Use addresses for the
# offline object_state filter only. No game code reads this classification.
ANIMALS = {0x86820: "initial", 0x8683E: "stand", 0x86854: "bounce",
           0x8689C: "hover", 0x868B6: "orbit", 0x868F2: "away"}


def next_seed(before):
    # Random_Number (sonic3k.asm:3024-3041) tests just the low word.
    if before & 0xFFFF == 0:
        before = 0x2A6D365B
    product = before * 41 & 0xFFFFFFFF
    return ((product + (product >> 16)) & 0xFFFF) << 16 | (product & 0xFFFF)


def distance(before, after, limit=128):
    """Shortest forward distance, or None for a reset or unrecognised transition."""
    for count in range(limit + 1):
        if before == after:
            return count
        before = next_seed(before)
    return None


def native(path):
    seeds = {}
    animals = defaultdict(dict)
    with gzip.open(path, "rb") as stream:
        for raw in stream:
            # A slot dump may have millions of unrelated JSON records. The
            # V5 object_code is an eight-digit, zero-padded hexadecimal string.
            if b'"air_countdown_state"' in raw:
                event = json.loads(raw)
                if event["event"] == "air_countdown_state" and event["owner"] == "p1" and "rng_seed" in event:
                    frame, seed = event["frame"], int(event["rng_seed"], 0)
                    if seeds.setdefault(frame, seed) != seed:
                        raise ValueError(f"Conflicting native seed in {path} at row {frame}")
            elif b'"object_state"' in raw and b'"0x000868' in raw:
                event = json.loads(raw)
                phase = ANIMALS.get(int(event["object_code"], 0))
                if not phase:
                    continue
                frame, slot = event["frame"], event["slot"]
                animal = tuple(int(event[k], 0) for k in ("subtype", "x", "y"))
                if slot in animals[frame]:
                    raise ValueError(f"Duplicate slot {slot} in {path} at row {frame}")
                animals[frame][slot] = (animal, phase)
    return seeds, animals


def visits(directory):
    seen = {}
    for path in sorted(directory.glob("*.bin")):
        data = path.read_bytes()
        seed_data = path.with_name(path.name + ".rng").read_bytes()
        if not data or len(data) % SIZE or len(seed_data) != len(data) // SIZE * SEED.size:
            raise ValueError(f"Missing or truncated random samples in {path}")
        children = defaultdict(dict)
        with path.with_name(path.name + ".capsule.tsv").open(encoding="utf-8") as source:
            for line in source:
                frame, slot, name, subtype, x, y = line.split("\t")
                if "Animal" not in name:
                    continue
                animals = children[int(frame)]
                if int(slot) in animals:
                    raise ValueError(f"Duplicate slot {slot} in {path} at row {frame}")
                animals[int(slot)] = (int(subtype), int(x) & 0xFFFF, int(y) & 0xFFFF)
        for index, (frame, seed) in enumerate(SEED.iter_unpack(seed_data)):
            if frame != ROW.unpack_from(data, index * SIZE)[0] or not -1 <= seed <= 0xFFFFFFFF:
                raise ValueError(f"Invalid random sample in {path} at index {index}")
            sample = seed, children.pop(frame, {})
            if seen.setdefault(frame, sample) != sample:
                raise ValueError(f"Conflicting random observations in {path} at row {frame}")
        if children:
            raise ValueError(f"Animal without a player observation in {path} at row {min(children)}")
    if not seen:
        raise ValueError(f"No player observations in {directory}")
    return seen


def seed_spans(shared, different):
    """Group adjacent unequal physical rows. A gap ends a span, never proves recovery."""
    spans = []
    for frame in different:
        if not spans or frame != spans[-1][1] + 1:
            spans.append([frame, frame])
        else:
            spans[-1][1] = frame
    isolated = sum(a == b and a - 1 in shared and a + 1 in shared for a, b in spans)
    followed = sum(b + 1 in shared for _, b in spans)
    longest = sorted(spans, key=lambda pair: pair[0] - pair[1])[:5]
    return dict(count=len(spans), isolated=isolated, next_row_agrees=followed, longest=longest)


def compare_seeds(expected, observed):
    shared = {f for f in expected.keys() & observed.keys() if observed[f][0] >= 0}
    different = [f for f in sorted(shared) if expected[f] != observed[f][0]]
    deltas = Counter()
    examples = []
    for frame in sorted(shared):
        if frame - 1 not in shared:
            continue
        before, after = expected[frame - 1], expected[frame]
        previous, current = observed[frame - 1][0], observed[frame][0]
        left, right = distance(before, after), distance(previous, current)
        deltas[f"{left}/{right}"] += 1
        if left != right and len(examples) < 6:
            examples.append([frame, left, right])
    return dict(native=len(expected), observed=len(observed), paired=len(shared),
                unavailable=sum(v[0] < 0 for v in observed.values()), different=len(different),
                first_difference=different[0] if different else None,
                spans=seed_spans(shared, different),
                adjacent_steps=deltas, step_difference_examples=examples)


def compare_animals(expected, observed):
    counts = Counter()
    phases = defaultdict(Counter)
    examples = []
    for frame, children in sorted(expected.items()):
        counts["native"] += len(children)
        if frame not in observed:
            continue
        found = observed[frame][1]
        remaining = Counter(found.values())
        counts["on_observed_rows"] += len(children)
        # Match each observed occupant at most once. Prefer exact slot matches.
        for slot, (animal, phase) in sorted(children.items(), key=lambda p: found.get(p[0]) != p[1][0]):
            if found.get(slot) == animal:
                result = "same_slot"
            elif remaining[animal]:
                result = "different_slot"
            else:
                result = "no_match"
            if result != "no_match":
                remaining[animal] -= 1
            elif len(examples) < 5:
                examples.append([frame, slot, phase, animal, found.get(slot)])
            counts[result] += 1
            phases[phase][result] += 1
        counts["unpaired_live_on_native_rows"] += sum(remaining.values())
    return dict(counts=counts, phases=phases, first_misses=examples)


def draw_intervals(directory, expected, observed):
    """Explain step differences only inside an actual, uninterrupted visit."""
    # A caller log from a different run might show the right number of calls.
    # Require both endpoints and every intermediate seed in this visit.
    intervals = {}
    for path in sorted(directory.glob("*.bin")):
        samples = list(SEED.iter_unpack(path.with_suffix(".bin.rng").read_bytes()))
        frames = {frame for frame, _ in samples}
        if len(frames) != len(samples):
            raise ValueError(f"Ambiguous repeated row within {path}")
        calls = defaultdict(list)
        with path.with_suffix(".bin.draws.tsv").open(encoding="utf-8") as stream:
            for line in stream:
                row, source, before, after, caller = line.rstrip("\n").split("\t")
                frame, before, after = int(row), int(before), int(after)
                if (frame not in frames or source not in {"game", "other"} or not caller
                        or not 0 <= before <= 0xFFFFFFFF or next_seed(before) != after):
                    raise ValueError(f"Invalid draw at row {frame} in {path}")
                if source == "game":
                    calls[frame].append((before, after, caller))

        for (previous, begin), (frame, end) in pairwise(samples):
            if previous != frame - 1 or min(begin, end) < 0:
                continue
            items = calls[frame]
            if [begin] + [b for _, b, _ in items] != [a for a, _, _ in items] + [end]:
                # A load, reset or omitted draw breaks attribution for this row.
                callers = None
            else:
                callers = [origin for _, _, origin in items]
            if intervals.setdefault(frame, callers) != callers:
                raise ValueError(f"Conflicting draw histories at row {frame} in {path}")

    differences = []
    for frame in sorted(expected.keys() & observed.keys()):
        if frame - 1 not in expected or frame - 1 not in observed:
            continue
        begin, end = observed[frame - 1][0], observed[frame][0]
        if min(begin, end) < 0:
            continue
        native_steps = distance(expected[frame - 1], expected[frame])
        live_steps = distance(begin, end)
        if native_steps != live_steps:
            differences.append(dict(row=frame, native_steps=native_steps, live_steps=live_steps,
                                    callers=intervals.get(frame)))
    return dict(verified=sum(value is not None for value in intervals.values()),
                interrupted=sum(value is None for value in intervals.values()),
                differences=differences)


def report(root, traces, *, draws=False):
    files = sorted((root / "s3k").rglob("*.bin"))
    if not files:
        raise ValueError(f"No S3K player visits under {root}")
    for directory in sorted({p.parent for p in files}):
        name = directory.relative_to(root)
        observed = visits(directory)
        path = traces / name / "aux_state.jsonl.gz"
        if not path.is_file():
            yield dict(fixture=name.as_posix(), missing_auxiliary_file=True, observed=len(observed))
            continue
        seeds, children = native(path)
        result = dict(fixture=name.as_posix(), random=compare_seeds(seeds, observed),
                      animals=compare_animals(children, observed))
        if draws:
            result["draws"] = draw_intervals(directory, seeds, observed)
        yield result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    parser.add_argument("--traces", type=Path, default=Path("src/test/resources/traces"))
    parser.add_argument("--draws", action="store_true", help="verify the .draws.tsv sidecars")
    args = parser.parse_args()
    for row in report(args.directory, args.traces, draws=args.draws):
        print(json.dumps(row), flush=True)


if __name__ == "__main__":
    main()
