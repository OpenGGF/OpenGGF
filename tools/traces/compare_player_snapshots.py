"""Compare recorded and live player motion. Originated in the December 2026 beta audit.

Input is one fresh PlayerSnapshotAudit directory, with visit files underneath each
fixture name. Count a row once only if every overlapping observation agrees. See
the release audit for the two different selections and independent native hashes.
"""

import argparse
import csv
import gzip
import hashlib
import json
import struct
from collections import Counter
from itertools import groupby
from pathlib import Path

# Row, then recorded lead, live lead, recorded partner and live partner.
ROW = struct.Struct(">I")
STATE = struct.Struct(">17H")
SIZE = ROW.size + 4 * STATE.size
SAMPLE = struct.Struct(">IB10H")
FIELDS = ("x", "y", "x_sub", "y_sub", "x_speed", "y_speed", "g_speed", "angle", "air", "rolling")


# -1 means no prior contact. -2 denotes a manager-owned synthetic surface.
# Keep both values, even when the recorded slot is zero.
SLOTS = struct.Struct(">Ihh")
ABSENT_SLOT = -32768


def slot_words(directory):
    """Pair each visit with its own sidecar before combining repeated observations."""
    result = {}
    for visit in sorted(directory.glob("*.bin")):
        path = visit.with_suffix(".bin.slots")
        if not path.is_file():
            raise ValueError(f"missing slot file for {visit}")
        players, slots = visit.read_bytes(), path.read_bytes()
        if not players or len(players) % SIZE or len(slots) != len(players) // SIZE * SLOTS.size:
            raise ValueError(f"inconsistent slot file length for {visit}")
        for index, (frame, first, second) in enumerate(SLOTS.iter_unpack(slots)):
            start = index * SIZE
            if ROW.unpack_from(players, start)[0] != frame:
                raise ValueError(f"slot row differs at sample {index} in {visit}")
            for actor, value in enumerate((first, second)):
                offset = start + ROW.size + (actor * 2 + 1) * STATE.size
                present = STATE.unpack_from(players, offset)[0]
                if bool(present) != (value != ABSENT_SLOT):
                    raise ValueError(f"slot presence differs at row {frame} in {visit}")
            if result.setdefault(frame, (first, second)) != (first, second):
                raise ValueError(f"conflicting slot observations at row {frame} in {visit}")
    return result


def observations(directory):
    seen = {}
    for path in sorted(directory.glob("*.bin")):
        data = path.read_bytes()
        if not data or len(data) % SIZE:
            raise ValueError(f"Empty or truncated visit in {path}")
        for start in range(0, len(data), SIZE):
            row, = ROW.unpack_from(data, start)
            states = data[start + ROW.size:start + SIZE]
            if seen.setdefault(row, states) != states:
                raise ValueError(f"Conflicting observations in {path} at row {row}")
    return sorted(seen.items())


CLOCK = struct.Struct(">I4i")
COUNTERS = ("gameplay_frame_counter", "vblank_counter", "rings", "life_count")


def compare_counters(directory, recording):
    """Compare each raw sample at its input. Do not collapse two visits or move a lagged sample."""
    visits = {}
    for path in sorted(directory.glob("*.bin")):
        actors = path.read_bytes()
        samples = path.with_name(path.name + ".counters").read_bytes()
        if not samples or len(samples) % CLOCK.size or len(actors) != len(samples) // CLOCK.size * SIZE:
            raise ValueError(f"Missing or truncated counters in {path}")
        for i, (frame, *state) in enumerate(CLOCK.iter_unpack(samples)):
            if ROW.unpack_from(actors, i * SIZE)[0] != frame:
                raise ValueError(f"Counter and actor row differ in {path} at sample {i}")
            visits.setdefault(frame, []).append(tuple(state))
    if not visits:
        raise ValueError(f"No counters in {directory}")
    counts = Counter(rows=len(visits), inconsistent_rows=sum(len(set(v)) > 1 for v in visits.values()))
    first = {}
    with gzip.open(recording / "physics.csv.gz", "rt", newline="") as stream:
        rows = csv.reader(stream)
        header = next(rows, [])
        columns = [header.index(key) if key in header else None for key in COUNTERS]
        if header[:1] != ["frame"] or None in columns[:3]:
            raise ValueError(f"Missing counter columns in {recording}")
        for i, row in enumerate(rows):
            if not row or len(row) != len(header) or int(row[0], 16) != i:
                raise ValueError(f"Unexpected native input at {recording} row {i}")
            counts["source_rows"] += 1
            for sample in visits.pop(i, ()):
                counts["observations"] += 1
                for field, column, value in zip(COUNTERS, columns, sample):
                    if column is None or not row[column]:
                        counts[field + "_omitted"] += 1
                        continue
                    expected = int(row[column], 16)
                    if value < 0 or expected != (value & 0xffff):
                        counts[field + "_different"] += 1
                        first.setdefault(field, (i, expected, value))
                    else:
                        counts[field + "_equal"] += 1
    if visits:
        raise ValueError(f"Live counter outside recording {recording} at row {min(visits)}")
    return dict(counts=counts, first=first)


def counter_report(root, traces):
    fixtures = {path.parent.relative_to(root) for path in root.rglob("*.bin")}
    if not fixtures:
        raise ValueError(f"No recordings in {root}")
    for name in sorted(fixtures):
        yield name.as_posix(), compare_counters(root / name, traces / name)


def movement(state):
    # Canonical digest order differs from the position/fraction pairs in the file.
    return (state[1], state[3], state[2], state[4], *state[5:8], state[8] & 255, state[9], state[10])


def independent_starts(root):
    """Select the plain cartridge starts, including the S3K bonus visits."""
    for path in sorted(root.glob("*/runs/*/*/metadata.json")):
        name = path.parent.relative_to(root)
        if name.parts[0] not in {"s1", "s2", "kis2", "s3k"}:
            continue
        if (json.loads(path.read_text()).get("trace_profile") or "").endswith("_special_stage"):
            continue
        if name.parts[0] == "s1":
            doc = json.loads((path.parent.parent / "run_manifest.json").read_text())
            exits = {doc["segments"][t["to_segment"]]["dir"] for t in doc["transitions"]
                     if t["entry_kind"] == "stage_exit"}
            if name.name in exits:
                continue
        yield name.as_posix()


ACTOR_COLUMNS = ("present", "x", "x_sub", "y", "y_sub", "x_speed", "y_speed", "g_speed",
              "angle", "air", "rolling", "ground_mode", "routine", "status_byte",
              "stand_on_obj", "animation_id", "mapping_frame")


def compare_actor_rows(directory, recording):
    """Use the physical CSV index. Report omissions and substitutions without filling either."""
    visits = dict(observations(directory))
    counts, differences, first = Counter(), Counter(), {}
    previous = None
    # A repeated clock doesn't imply a repeated position. For each missing
    # actor compare its motion with the neighbouring live observations only.
    before, gaps = {}, {}
    uncovered = {}

    def finish_gap(actor, after):
        for number, sample in gaps.pop(actor, []):
            if sample == before.get(actor):
                counts[f"{actor}_matches_previous"] += 1
            elif sample == after:
                counts[f"{actor}_matches_next"] += 1
            else:
                counts[f"{actor}_matches_neither"] += 1
                uncovered.setdefault(actor, number)
        before[actor] = after

    with gzip.open(recording / "physics.csv.gz", "rt", encoding="utf-8", newline="") as stream:
        rows = csv.reader(stream)
        header = next(rows, [])
        if header[:1] != ["frame"] or len(header) != len(set(header)):
            raise ValueError(f"Invalid actor header in {recording}")
        clock = header.index("gameplay_frame_counter")
        fields = {actor: [header.index(f"{actor}_{key}") for key in ACTOR_COLUMNS]
                  for actor in ("player", "sidekick")}
        for frame, row in enumerate(rows):
            if len(row) != len(header) or int(row[0], 16) != frame:
                raise ValueError(f"Invalid actor row {frame} in {recording}")
            counts["rows"] += 1
            states = visits.pop(frame, None)
            tick = int(row[clock], 16)
            if states is None:
                counts["unobserved"] += 1
                counts["held_counter" if tick == previous else "new_counter"] += 1
            else:
                counts["observed"] += 1
            previous = tick
            for index, (actor, columns) in enumerate(fields.items()):
                present = int(row[columns[0]], 16)
                if present not in (0, 1):
                    raise ValueError(f"Invalid {actor} presence at row {frame} in {recording}")
                if states is None:
                    counts[f"unobserved_{actor}"] += present
                    if present:
                        value = tuple(int(row[column], 16) for column in columns)
                        gaps.setdefault(actor, []).append((frame, movement(value)))
                    continue
                original = tuple(int(row[column], 16) for column in columns)
                offset = 2 * index * STATE.size
                live = STATE.unpack_from(states, offset + STATE.size)
                finish_gap(actor, movement(live) if live[0] else None)
                for label, pos in (("reader", offset), ("engine", offset + STATE.size)):
                    sample = STATE.unpack_from(states, pos)
                    if sample[0] == present == 1:
                        counts[f"{label}_{actor}"] += 1
                    if original == sample:
                        continue
                    # Coordinates in an absent slot have no player to compare.
                    length = len(original) if present == sample[0] == 1 else 1
                    for i in range(length):
                        if original[i] != sample[i]:
                            key = f"{label}_{actor}_{ACTOR_COLUMNS[i]}"
                            differences[key] += 1
                            first.setdefault(key, [frame, original[i], sample[i]])
                            if ACTOR_COLUMNS[i] == "stand_on_obj" and original[13] & 8:
                                counts[f"{label}_{actor}_different_standing_slot"] += 1
    for actor in fields:
        finish_gap(actor, None)
    if visits or not counts["observed"]:
        raise ValueError(f"Missing or out-of-range observations for {recording}")
    return dict(counts=counts, differences=differences, first=first, first_unmatched_gap=uncovered)


def actor_report(root, traces):
    """Include cartridge ending demos. The CD stage observer uses completed updates."""
    items = {p.parent.relative_to(root) for p in root.rglob("*.bin")}
    cartridges = [path for path in sorted(items) if path.parts[:1] != ("scd",)]
    if not cartridges:
        raise ValueError(f"No cartridge observations in {root}")
    for name in cartridges:
        if not name.parts or name.parts[0] not in {"s1", "s2", "kis2", "s3k"}:
            raise ValueError(f"Unrecognised recording {name}")
        yield name.as_posix(), compare_actor_rows(root / name, traces / name)


def cd_steps(path, totals, expected_count):
    """Group consecutive samples of one counter. Its last row is the completed state."""
    with gzip.open(path / "physics.csv.gz", "rt", encoding="utf-8", newline="") as stream:
        count = 0
        for _, group in groupby(csv.DictReader(stream), lambda r: int(r["gameplay_frame_counter"], 16)):
            samples = []
            for row in group:
                number = int(row["frame"], 16)
                if number != count:
                    raise ValueError(f"Unexpected CD row in {path} at {number}")
                count += 1
                player = tuple(int(row["player_" + field], 16) for field in ACTOR_COLUMNS)
                if player[0] != 1 or int(row["sidekick_present"], 16):
                    raise ValueError(f"Unexpected CD player presence in {path} on row {number}")
                samples.append((number, player))
            end, final = samples[-1]
            totals["interrupted"] += len(samples) - 1
            totals["movement_changed_during_step"] += sum(
                movement(p) != movement(final) for _, p in samples[:-1])
            yield end, final
        if count != expected_count:
            raise ValueError(f"Incomplete CD recording in {path}")


def compare_cd(root, traces, expected_digest=None):
    """Check the completed actor and the persistent interaction slot from -Daudit.contact.words=true."""
    totals, digest = Counter(), hashlib.sha256()
    for meta in sorted((traces / "scd").rglob("metadata.json")):
        info = json.loads(meta.read_text(encoding="utf-8"))
        if info.get("trace_profile") != "scd_stage":
            continue
        name = meta.parent.relative_to(traces).as_posix()
        totals["recordings"] += 1
        visits = dict(observations(root / name))
        slots = slot_words(root / name)
        values = bytearray()
        for number, native in cd_steps(meta.parent, totals, info['trace_frame_count']):
            at = f"{name}, row {number}"
            data = visits.pop(number, None)
            if data is None:
                raise ValueError(f"Missing completed CD observation at {at}")
            if any(STATE.unpack_from(data, actor * STATE.size)[0] for actor in (2, 3)):
                raise ValueError(f"Unexpected CD partner at {at}")
            for index, side in enumerate(("recorded", "live")):
                actor = STATE.unpack_from(data, index * STATE.size)
                for pos, field in enumerate(ACTOR_COLUMNS):
                    value = actor[pos] & 255 if field == "angle" else actor[pos]
                    if side == "live" and field == "stand_on_obj":
                        # oPlayerStandObj can outlive the object. Always compare that
                        # byte. Require the live ride as well when the player stands.
                        standing = bool(native[13] & 8)
                        contact = slots[number][0]
                        if not standing and contact == -1:
                            contact = 0
                        if contact != native[pos]:
                            raise ValueError(f"{at} interaction slot differs ({contact} vs {native[pos]})")
                        if not standing and value == 0xffff:
                            if contact:
                                totals["retained_without_ride"] += 1
                            continue
                    if value != native[pos]:
                        raise ValueError(f"{at} {side} {field} differs ({value} vs {native[pos]})")
            totals["lead"] += 1
            values.extend(SAMPLE.pack(number, 0, *movement(native)))
        if visits or not values:
            raise ValueError(f"Unexpected CD observation selection in {name}")
        digest.update(name.encode() + b"\0" + ROW.pack(len(values) // SAMPLE.size))
        digest.update(values)
    if not totals["lead"]:
        raise ValueError("No completed CD observations")
    if expected_digest and digest.hexdigest() != expected_digest:
        raise ValueError(f"Unexpected CD selection or values, digest {digest.hexdigest()}")
    return totals, digest.hexdigest()


def compare(root, traces, empty_leads=0, expected_digest=None):
    totals = Counter()
    reference, engine = hashlib.sha256(), hashlib.sha256()
    fixtures = {p.parent.relative_to(root).as_posix() for p in root.rglob("*.bin")}
    for name in sorted(fixtures):
        if name.startswith(("s1/credits_", "scd/")):
            continue
        known = name.startswith(("s1/", "s2/", "kis2/", "s3k/"))
        if not known or not (traces / name / "metadata.json").is_file():
            raise ValueError(f"Unrecognised recording {name}")
        totals["recordings"] += 1
        recorded, live = bytearray(), bytearray()
        for row, data in observations(root / name):
            for actor in (0, 1):
                pos = actor * 2 * STATE.size
                left = STATE.unpack_from(data, pos)
                right = STATE.unpack_from(data, pos + STATE.size)
                at = f"{name}, row {row}, player {actor + 1}"
                if left[0] == right[0] == 0:
                    continue
                if not actor and name.startswith("s1/") and (left[0], right[0]) == (1, 0):
                    totals["empty_s1_leads"] += 1
                    continue
                if left[0] != 1 or right[0] != 1:
                    raise ValueError(f"{at} has inconsistent player presence")
                a, b = movement(left), movement(right)
                if a != b:
                    diff = [f"{f} {x} vs {y}" for f, x, y in zip(FIELDS, a, b) if x != y]
                    raise ValueError(f"{at} differs in {', '.join(diff)}")
                # The CSV stores a label derived from angle and airborne state.
                # Live ground mode caches the direction used by the collision probes.
                label = 0 if a[8] else ((a[7] + 0x20) & 0xff) >> 6
                if left[11] != label:
                    raise ValueError(f"{at} has inconsistent recorded ground mode")
                if right[11] != label:
                    totals["different_cached_mode"] += 1
                for index, field in ((12, "routine"), (13, "status"), (15, "animation"), (16, "mapping frame")):
                    if left[index] == 0xffff or left[index] != right[index]:
                        raise ValueError(
                            f"{at} has missing or unequal {field} ({left[index]} vs {right[index]})")
                totals["partner" if actor else "lead"] += 1
                recorded.extend(SAMPLE.pack(row, actor, *a))
                live.extend(SAMPLE.pack(row, actor, *b))
        header = name.encode() + b"\0" + ROW.pack(len(recorded) // SAMPLE.size)
        for digest, values in ((reference, recorded), (engine, live)):
            digest.update(header)
            digest.update(values)
    if not totals["lead"]:
        raise ValueError("No paired lead observations")
    if totals["empty_s1_leads"] != empty_leads:
        raise ValueError(f"Empty S1 lead on {totals['empty_s1_leads']} rows, expected {empty_leads}")
    if expected_digest and reference.hexdigest() != expected_digest:
        raise ValueError(f"Unexpected selection or values, digest {reference.hexdigest()}")
    return totals, reference.hexdigest(), engine.hexdigest()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path, nargs="?")
    selection = parser.add_mutually_exclusive_group()
    selection.add_argument("--cd-stages", action="store_true", help="Check CD stages and .bin.slots against physics.csv.gz")
    selection.add_argument("--actor-rows", action="store_true", help="Report original cartridge rows and coverage")
    selection.add_argument("--counters", action="store_true", help="Report raw clocks, rings and available lives")
    selection.add_argument("--list-starts", action="store_true", help="Print the independent replay list and exit")
    parser.add_argument("--traces", type=Path, default=Path("src/test/resources/traces"))
    parser.add_argument("--empty-s1-leads", type=int, default=0)
    parser.add_argument("--expected-digest", help="SHA-256 for this selection, including fixture and row keys")
    args = parser.parse_args()
    if args.list_starts:
        if args.directory is not None or args.expected_digest or args.empty_s1_leads:
            parser.error("--list-starts needs only the trace root")
        names = list(independent_starts(args.traces))
        if not names:
            parser.error("No independent cartridge starts found")
        print("\n".join(names))
        raise SystemExit(0)
    if args.directory is None:
        parser.error("Specify the observation directory")
    try:
        if args.counters or args.actor_rows:
            if args.empty_s1_leads or args.expected_digest:
                parser.error("Raw comparisons do not take movement digest arguments")
            report = counter_report if args.counters else actor_report
            for name, result in report(args.directory, args.traces):
                print(json.dumps({"recording": name, **result}, sort_keys=True))
            raise SystemExit(0)
        if args.cd_stages:
            if args.empty_s1_leads:
                parser.error("--cd-stages cannot include S1")
            counts, digest = compare_cd(args.directory, args.traces, args.expected_digest)
            print(dict(counts))
            print("CD movement", digest)
            raise SystemExit(0)
        counts, recorded_hash, live_hash = compare(
            args.directory, args.traces, args.empty_s1_leads, args.expected_digest)
    except (OSError, ValueError) as exc:
        parser.error(str(exc))
    print(dict(counts))
    print("Recorded", recorded_hash)
    print("Live    ", live_hash)
