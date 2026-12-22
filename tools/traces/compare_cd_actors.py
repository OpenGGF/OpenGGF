#!/usr/bin/env python3
"""Check TestCdLocalDynamicAudit output against original local Sonic CD V5 traces.

December 2026 beta audit. Arguments are the private writer output directory
and the same local native root. No replay XML or gameplay input is produced.
Exit 1 means a mismatch, 2 means incomplete or inconsistent evidence.
"""

import argparse
import csv
import json
import re
import struct
import sys
from collections import Counter
from itertools import groupby
from pathlib import Path

RECORD = struct.Struct(">II20H")
FIELDS = ("present", "x", "x_sub", "y", "y_sub", "x_speed", "y_speed", "g_speed",
          "angle", "air", "rolling", "ground_mode", "routine", "status_byte",
          "stand_on_obj", "animation_id", "mapping_frame", "camera_x", "camera_y", "rings")
COLUMNS = tuple("player_" + k if i < 17 else k for i, k in enumerate(FIELDS))
CONTACT = struct.Struct(">hh?")
GROUPS = {
    "motion": range(1, 9),
    "state": (0, 9, 10, 11, 12, 13),
    "pose": (15, 16),
    "camera": (17, 18),
    "rings": (19,),
}
FAILED = (*GROUPS, "support", "active_byte", "retained_byte", "binder", "slots", "LOST", "SHIFT", "OMITTED")


def rows(path):
    with path.open("rt", encoding="utf-8", newline="") as stream:
        for number, row in enumerate(csv.DictReader(stream)):
            if int(row["frame"], 16) != number:
                raise ValueError(f"{path} unexpected row {row['frame']}")
            if int(row["sidekick_present"], 16):
                raise ValueError(f"{path} unexpected second player at row {number}")
            yield number, int(row["gameplay_frame_counter"], 16), [int(row[k], 16) for k in COLUMNS]


def events(path, restore, completed, frames, advance):
    counts = Counter()
    first = {}
    captures = set()
    trials, finished, triggers = [], [], set()
    owners = {"NEW": set(), "VIA": set(), "REQ": set()}
    opened = None
    for line in (path / "owners.tsv").read_text(encoding="utf-8").splitlines():
        kind, value, *detail = line.split("\t")
        frame = int(value)
        if frame not in completed:
            raise ValueError(f"event outside completed updates at {frame}")
        counts[kind] += 1
        if kind == "CAPTURE":
            if frame in captures:
                raise ValueError(f"duplicate capture at {frame}")
            captures.add(frame)
        elif kind in owners:
            if frame not in captures or len(detail) < 2 or not detail[1].strip():
                raise ValueError(f"incomplete {kind} event at {frame}")
            # VIA also names the parent. REQ includes existing objects alongside
            # the newly observed families that triggered this restore.
            identity = (frame, int(detail[0]), detail[1].split(" ", 1)[0])
            if identity in owners[kind]:
                raise ValueError(f"duplicate {kind} event for {identity}")
            owners[kind].add(identity)
            if kind == "NEW":
                triggers.add(frame)
            elif kind == "REQ" and opened != frame:
                raise ValueError(f"object requested outside restore trials at {frame}")
        elif kind == "TRY":
            if opened is not None or frame not in triggers:
                raise ValueError(f"unexpected restore trials at {frame}")
            opened = frame
            trials.append(frame)
        elif kind == "DONE":
            if opened != frame:
                raise ValueError(f"unmatched restore trials at {frame}")
            opened = None
            finished.append(frame)
            # Only legacy, immediate rebuild runs have no advance file or detail.
            if advance is not None or detail:
                if advance is None or len(detail) != 2:
                    raise ValueError(f"missing advance or resume evidence at {frame}")
                resume, discarded = map(int, detail)
                if resume != completed[frame] or discarded != min(advance, frames - resume):
                    raise ValueError(f"invalid discarded range at {frame}")
                counts["discarded"] += discarded
        elif kind in ("LOST", "SHIFT", "OMITTED", "SLOT"):
            first.setdefault(kind, [frame, *detail])
        elif kind != "RIDE":
            raise ValueError(f"unknown event {kind!r}")
    if advance is not None and not set(list(completed)[52::53]).issubset(captures):
        raise ValueError("missing periodic capture")
    if not captures or owners["NEW"] != owners["VIA"]:
        raise ValueError("missing capture or owner events")
    expected = sorted(triggers) if restore else []
    if trials != expected or finished != expected:
        raise ValueError(f"expected {len(expected)} trials, saw {len(trials)}, finished {len(finished)}")
    if restore and advance is not None and not owners["NEW"].issubset(owners["REQ"]):
        raise ValueError("missing restore request for a newly observed object")
    return counts, first


def compare(path, source, restore, advance):
    if (path / "error.txt").exists():
        raise ValueError("writer reported an exception")
    summary = (path / "summary.txt").read_text(encoding="utf-8").splitlines()
    if len(summary) < 2:
        raise ValueError("missing stage summary")
    frames, updates, binder, slots = map(int, summary[1].split())
    if not 0 < updates <= frames or not 0 <= binder <= updates or not 0 <= slots <= updates:
        raise ValueError("invalid writer counts")
    records = RECORD.iter_unpack((path / "actors.bin").read_bytes())
    contacts = CONTACT.iter_unpack((path / "contacts.bin").read_bytes())
    counts = Counter(binder=binder, slots=slots)
    first = {}
    completed = {}

    def mark(key, detail):
        counts[key] += 1
        first.setdefault(key, [end, detail])

    # The first row of a repeated counter advances gameplay. The last one
    # has the completed native result. Neither half of the range is optional.
    for _, run in groupby(rows(source / "trace" / "physics.csv"), key=lambda item: item[1]):
        group = list(run)
        end, _, native = group[-1]
        # The writer compares with the final native value on the first
        # physical row. Interrupt rows in this group are still ahead of it.
        completed[end] = group[0][0] + 1
        row = next(records, None)
        contact = next(contacts, None)
        if not row or not contact or row[:2] != (group[0][0], end):
            raise ValueError(f"missing or misaligned observation at {group[0][0]}..{end}")
        counts["updates"] += 1
        counts["frames"] += len(group)
        counts["interrupts"] += len(group) - 1
        live = row[2:]
        for category, indices in GROUPS.items():
            errors = [(FIELDS[i], native[i], live[i]) for i in indices if native[i] != live[i]]
            if errors:
                mark(category, errors)

        riding = bool(native[13] & 8)
        held, slot = native[14], live[14]
        interact, latched, released = contact
        # An unset engine contact represents the cleared CD byte. A dismount
        # can leave that byte live long after the physical ride has ended.
        if interact == -1:
            interact = 0
        if interact != held:
            mark("active_byte" if riding else "retained_byte", [held, interact])
        if riding:
            counts["riders"] += 1
            # Flippers use a live latch instead of a manager ride. Never
            # replace a conflicting ride or count a released latch as active.
            if slot == 0xFFFF and latched >= 0 and not released:
                slot = latched
                counts["latch"] += 1
            if slot != held:
                mark("support", [held, slot, latched, released])

    if next(records, None) is not None or next(contacts, None) is not None:
        raise ValueError("extra actor or contact observations")
    if (counts["frames"], counts["updates"]) != (frames, updates):
        raise ValueError("native frame counts disagree with writer")
    log, issues = events(path, restore, completed, frames, advance)
    if log["SLOT"] != slots:
        raise ValueError("slot log disagrees with writer")
    counts.update(log)
    first.update(issues)
    return counts, first


def audit(base, media):
    mode = (base / "mode").read_text(encoding="utf-8").strip()
    if mode not in ("observe", "restore", "reuse"):
        raise ValueError(f"unknown audit mode {mode!r}")
    advance = None
    count = base / "advance"
    if count.exists() or mode == "reuse":
        value = count.read_text(encoding="utf-8").strip()
        if not re.fullmatch(r"[0-9]+", value) or (mode == "observe" and int(value)):
            raise ValueError(f"invalid advance {value!r} for {mode}")
        advance = int(value)
    selection = (base / "selection.txt").read_text(encoding="utf-8").splitlines()
    if not selection or len(selection) != len(set(selection)):
        raise ValueError("expected a nonempty selection without duplicates")
    for name in selection:
        if not re.fullmatch(r"[a-z0-9-]+/[a-zA-Z0-9_-]+", name):
            raise ValueError(f"invalid recording {name!r}")
    present = {p.parent.relative_to(base).as_posix() for p in base.glob("*/*/actors.bin")}
    if present != set(selection):
        raise ValueError(f"recordings disagree with selection {sorted(present ^ set(selection))}")

    totals = Counter()
    details = {}
    for name in selection:
        try:
            counts, first = compare(base / name, media / name, mode != "observe", advance)
        except (OSError, KeyError, ValueError, struct.error, csv.Error) as exc:
            raise ValueError(f"{name} {exc}") from exc
        totals.update(counts)
        failures = {key: counts[key] for key in FAILED if counts[key]}
        if failures:
            details[name] = {"counts": failures, "first": first}
    if mode != "observe" and not totals["DONE"]:
        raise ValueError("no restore ran")
    if advance and not totals["discarded"]:
        raise ValueError("no discarded inputs")
    return {"mode": mode, "advance": advance or 0, "recordings": len(selection),
            "counts": totals, "differences": details}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    parser.add_argument("native", type=Path)
    args = parser.parse_args()
    try:
        report = audit(args.output, args.native)
    except (OSError, ValueError) as exc:
        print(f"Incomplete audit evidence at {exc}", file=sys.stderr)
        return 2
    print(json.dumps(report, indent=2, sort_keys=True))
    return int(bool(report["differences"]))


if __name__ == "__main__":
    sys.exit(main())
