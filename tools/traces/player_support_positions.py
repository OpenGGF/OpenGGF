"""Inspect supports beneath matching player movement in the December 2026 beta audit.

Pair PlayerSnapshotAudit supports with same-row V5 object positions. With the
optional slot dump directory, read only the parent's position on divergent dumps.
Keep the original coordinates, collision piece and any corresponding
point (the middle log of a bridge, for example) separate. A position match
alone cannot identify the owner or establish coverage of unobserved contacts.
"""
import argparse
import csv
import gzip
import json
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path
from urllib.parse import unquote

from compare_player_snapshots import STATE, observations, slot_words

SOURCE = re.compile(r"# source: file:.*/src/test/resources/traces/(.+)/ game=")
DUMP = re.compile(r"^f([0-9]+) \(")
ENGINE = re.compile(r" (\d+)=[^(\s]+\((\w+) @(-?\d+),(-?\d+) spawn=")
COLUMNS = ("fixture", "row", "player", "rom_slot", "live_slot", "rom_type",
           "live_class", "rom_x", "rom_y", "live_x", "live_y", "piece", "parent_x", "parent_y",
           "point_x", "point_y", "point_basis", "slot_now")


def reports(directory):
    result = defaultdict(list)
    for report in directory.glob("slot-occupancy-*.txt"):
        with report.open(encoding="utf-8") as stream:
            next(stream, None)
            source = SOURCE.search(next(stream, ""))
            if source:
                result[unquote(source[1])].append(report)
    return result


INTERACTION_COLUMNS = (
    "fixture", "row", "player", "rom_slot", "live_ride_slot", "live_interact_slot",
    "ride", "latch", "occupant", "occupant_x", "occupant_y", "occupant_is_ride",
    "occupant_is_latch", "released", "object_control", "rom_type", "rom_x", "rom_y",
)


HISTORY_COLUMNS = ("fixture", "player", "first_row", "last_row", "rom_slot",
                   "live_interact_slot", "live_ride_slot", "rom_standing", "live_standing")


def slot_history(directory, counts):
    """Report runs of unchanged contact, splitting on holes and actor absences."""
    for path in sorted({p.parent for p in directory.rglob("*.bin")}):
        name = path.relative_to(directory).as_posix()
        words = slot_words(path)
        samples = observations(path)
        for actor in range(2):
            offset = actor * 2 * STATE.size
            current = None
            for frame, states in samples:
                recorded = STATE.unpack_from(states, offset)
                live = STATE.unpack_from(states, offset + STATE.size)
                if not recorded[0] or not live[0]:
                    continue
                slot = words[frame][actor]
                counts["paired"] += 1
                if recorded[14] == 0 and slot > 0:
                    counts["recorded_zero_live_positive"] += 1
                flags = tuple("" if s[13] == 65535 else int(bool(s[13] & 8)) for s in (recorded, live))
                key = recorded[14], slot, live[14], *flags
                if current is not None and (frame != end + 1 or current != key):
                    yield name, actor + 1, begin, end, *current
                    current = None
                if current is None:
                    begin, current = frame, key
                end = frame
            if current is not None:
                yield name, actor + 1, begin, end, *current


def interaction_states(visits):
    """Only actors whose standing bit is set on both sides, including missing slots."""
    wanted = {}
    for row, data in observations(visits):
        for actor in range(2):
            offset = actor * 2 * STATE.size
            native = STATE.unpack_from(data, offset)
            live = STATE.unpack_from(data, offset + STATE.size)
            if not native[0] or not live[0]:
                continue
            if 65535 in (native[13], live[13]) or (native[13] ^ live[13]) & 8:
                raise ValueError(f"invalid support bit in {visits} at {row}, actor {actor + 1}")
            if native[13] & 8:
                wanted[row, actor + 1] = native[14], live[14]
    return wanted


def interactions(directory, root, counts):
    """Dereference the persistent contact separately from the object doing the carrying."""
    for path in sorted({p.parent for p in directory.rglob("*.bin")}):
        name = path.relative_to(directory).as_posix()
        if name.startswith(("s1/credits_", "scd/")):
            continue
        wanted = interaction_states(path)
        live = {}
        for visit in sorted(path.glob("*.bin")):
            with visit.with_name(visit.name + ".interactions.tsv").open(encoding="utf-8", newline="") as stream:
                for fields in csv.reader(stream, delimiter="\t"):
                    if len(fields) != 13 or any(flag not in ("true", "false") for flag in fields[-4:]):
                        raise ValueError(f"malformed interaction in {visit}")
                    key = int(fields[0]), int(fields[1])
                    if key not in wanted or (int(fields[2]) & 65535) != wanted[key][1]:
                        raise ValueError(f"interaction disagrees with actor in {visit} at {key}")
                    if live.setdefault(key, fields) != fields:
                        raise ValueError(f"conflicting interaction in {visit} at {key}")
        missing = wanted.keys() - live.keys()
        if missing:
            raise ValueError(f"missing interaction in {path} at {min(missing)}")
        slots = {(row, slot) for (row, _), (slot, _) in wanted.items() if slot not in (0, 65535)}
        recorded = recorded_owners(root / name / "aux_state.jsonl.gz", slots)
        for (row, actor), fields in sorted(live.items()):
            slot, ride = wanted[row, actor]
            counts["standing"] += 1
            if ride in (0, 65535):
                counts["no_ride_slot"] += 1
            ref = recorded.get((row, slot))
            if not ref:
                counts["no_recorded_position"] += 1
            elif not ref[0]:
                counts["vacant_in_recording"] += 1
            elif fields[6] == "-":
                counts["no_live_occupant"] += 1
            else:
                xy = (int(fields[7]) & 65535, int(fields[8]) & 65535)
                counts["same_origin" if xy == ref[1:] else "different_origin"] += 1
            yield (name, row, actor, slot, *fields[2:], *((hex(ref[0]), *ref[1:]) if ref else ("", "", "")))


def supported(visits, counts):
    """Index only positive pairs. Compare slots only while both actors have support."""
    rides = {}
    for key, slots in interaction_states(visits).items():
        counts["supported"] += 1
        if any(value in (0, 65535) for value in slots):
            counts["missing_slot"] += 1
            continue
        counts["different_slot" if slots[0] != slots[1] else "same_slot"] += 1
        rides[key] = slots
    return rides


def live_owners(files, rides):
    result = {}
    for path in files:
        row = None
        with path.open(encoding="utf-8") as stream:
            for line in stream:
                if line.startswith("f"):
                    match = DUMP.match(line)
                    row = int(match[1]) if match else None
                elif line.startswith("    eng:") and row is not None:
                    for player in (1, 2):
                        key = row, player
                        if key not in rides:
                            continue
                        slot = rides[key][1]
                        for index, owner, x, y in ENGINE.findall(line):
                            if int(index) == slot:
                                pos = int(x) & 65535, int(y) & 65535
                                value = owner, *pos, -1, *pos
                                if result.setdefault(key, value) != value:
                                    raise ValueError(f"conflicting owner in {path} at {key}")
                    row = None
    return result


def captured_supports(directory, rides, points=None):
    """Check the recorded owner against the actor's slot before using a contact piece."""
    owners = {}
    if points is None:
        points = {}
    for visit in sorted(directory.glob("*.bin")):
        path = visit.with_name(visit.name + ".supports.tsv")
        with path.open(encoding="utf-8", newline="") as stream:
            for observation in csv.reader(stream, delimiter="\t"):
                if len(observation) not in (9, 13):
                    raise ValueError(f"malformed support in {path}")
                frame, player, slot, name, x, y, piece, px, py = observation[:9]
                key = int(frame), int(player)
                if key not in rides:
                    continue  # A slot is missing on the recorded side.
                if int(slot) != rides[key][1]:
                    raise ValueError(f"inconsistent support slot in {path} at {key}")
                value = name, int(px) & 65535, int(py) & 65535, int(piece), int(x) & 65535, int(y) & 65535
                # First-generation sidecars contain the first nine columns.
                if len(observation) == 13:
                    a, b, basis, identity = observation[9:]
                    point = int(a) & 65535, int(b) & 65535, basis, identity
                else:
                    point = value[1], value[2], "piece", "unobserved"
                if (owners.setdefault(key, value) != value
                        or points.setdefault(key, point) != point):
                    raise ValueError(f"conflicting support in {path} at {key}")
    missing = rides.keys() - owners.keys()
    if missing:
        raise ValueError(f"missing support in {directory} at {min(missing)}")
    return owners


def recorded_owners(path, wanted):
    """Use same-row events only, even if a nearby event contains the same slot."""
    owners = {}
    if not wanted:
        return owners
    frames = {frame for frame, _ in wanted}
    with gzip.open(path, "rb") as stream:
        for line in stream:
            if line.startswith(b'{"frame":') and int(line[9:line.index(b",")]) not in frames:
                continue
            if not any(tag in line for tag in (
                    b'"object_near"', b'"object_state"', b'"sidekick_interact_object"')):
                continue
            obj = json.loads(line)
            if obj["event"] not in ("object_near", "object_state", "sidekick_interact_object"):
                continue
            sidekick = obj["event"] == "sidekick_interact_object"
            slot = obj.get("interact_slot") if sidekick else obj.get("slot")
            key = obj["frame"], slot
            if key not in wanted:
                continue
            x, y = ("object_x", "object_y") if sidekick else ("x", "y")
            code = obj.get("object_code", obj.get("type"))
            if code is None or x not in obj or y not in obj:
                continue
            value = tuple(int(str(i), 0) for i in (code, obj[x], obj[y]))
            if owners.setdefault(key, value) != value:
                raise ValueError(f"ambiguous native object in {path} at {key}")
    return owners


def paired(visits, root, slot_dir, counts):
    sources = reports(slot_dir) if slot_dir is not None else None
    paths = sorted({p.parent for p in visits.rglob("*.bin")})
    for path in paths:
        name = path.relative_to(visits).as_posix()
        if name.startswith(("s1/credits_", "scd/")):
            continue
        if not name.startswith(("s1/", "s2/", "kis2/", "s3k/")):
            raise ValueError(f"unrecognised recording {name}")
        counts["fixtures"] += 1
        rides = supported(path, counts)
        points = {}
        engine = (live_owners(sources.get(name, ()), rides) if sources is not None
                  else captured_supports(path, rides, points))
        counts["live_positions"] += len(engine)
        wanted = {(row, rides[row, who][0]) for row, who in engine}
        rom = recorded_owners(root / name / "aux_state.jsonl.gz", wanted)
        for (row, who), (cls, x, y, piece, parent_x, parent_y) in sorted(engine.items()):
            a, b = rides[row, who]
            if (row, a) not in rom:
                continue
            code, rx, ry = rom[row, a]
            counts["same_position" if (x, y) == (rx, ry) else "different_position"] += 1
            point = points.get((row, who), (x, y, "parent", "unobserved"))
            counts["same_point" if point[:2] == (rx, ry) else "different_point"] += 1
            if not code:
                counts["cleared_rom_slot"] += 1
            if point[3] not in ("same", "unobserved"):
                counts["retired_live_slot"] += 1
            yield (name, row, who, a, b, hex(code), cls, rx, ry, x, y, piece, parent_x, parent_y, *point)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("visits", type=Path)
    parser.add_argument("slots", nargs="?", type=Path, help="Use the full slot dumps instead of support files")
    parser.add_argument("--traces", type=Path, default=Path("src/test/resources/traces"))
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--interactions", action="store_true",
                       help="Compare each standing player's stored contact with its current occupant")
    modes.add_argument("--slot-history", action="store_true",
                       help="Show changes to persistent slots even while airborne, with -Daudit.contact.words=true")
    args = parser.parse_args()
    stats = Counter()
    writer = csv.writer(sys.stdout, lineterminator="\n")
    if args.slot_history:
        if args.slots is not None:
            parser.error("slot history requires the continuous observer")
        writer.writerow(HISTORY_COLUMNS)
        writer.writerows(slot_history(args.visits, stats))
        if not stats["paired"]:
            parser.error("no paired players")
    elif args.interactions:
        if args.slots is not None:
            parser.error("interaction samples require the continuous observer")
        writer.writerow(INTERACTION_COLUMNS)
        writer.writerows(interactions(args.visits, args.traces, stats))
        if not stats["standing"]:
            parser.error("no standing actors")
    else:
        writer.writerow(COLUMNS)
        writer.writerows(paired(args.visits, args.traces, args.slots, stats))
        if not stats["same_position"] and not stats["different_position"]:
            parser.error("no comparable positions, check the actor and object observations")
    print(dict(stats), file=sys.stderr)
