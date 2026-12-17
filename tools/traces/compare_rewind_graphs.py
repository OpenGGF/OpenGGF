"""Compare the December 2026 group rewind inventory with live observations.

Read TestRewindGraphInventory, ObservedRestore and TrialGraph output, plus the
exact independent-start list. Report evidence by object class. No game data is
loaded. Slot equality cannot establish that the next gameplay update is correct.
"""

import argparse
import csv
import sys
from collections import Counter, defaultdict
from pathlib import Path


def rows(path):
    with path.open(encoding="utf-8") as source:
        for line in source:
            yield line.rstrip("\r\n").split("\t")


def inventory(path):
    entries = {}
    for actor, citation, status, matches in rows(path / "declarations.tsv"):
        if not actor or actor in entries or not citation:
            raise ValueError(f"Invalid or duplicate declaration {actor}")
        names = matches.split(",") if matches else []
        expected = "absent" if not names else "present" if len(names) == 1 else "ambiguous"
        if status != expected:
            raise ValueError(f"Inconsistent class match for {actor}")
        entries[actor] = (citation, status, matches)
    if not entries or sorted(entries) != (path / "wanted.txt").read_text().splitlines():
        raise ValueError("Wanted classes differ from declarations")
    return entries


def observations(root):
    matches, issues = defaultdict(set), defaultdict(set)
    for file in root.glob("restored-*.tsv"):
        for kind, actor, result, resolved, caller in rows(file):
            if kind not in ("layout", "dynamic") or not caller:
                raise ValueError(f"Malformed observation in {file}")
            if result == "match" and actor == resolved:
                matches[actor].add(caller)
            elif result in ("no-key", "lost", "replaced", "unknown", "moved"):
                issues[actor].add(result)
            else:
                raise ValueError(f"Inconsistent restore of {actor} in {file}")
    if not matches:
        raise ValueError("No completed object matches from the suite")
    return matches, issues


def segment(path):
    return path.replace("\\", "/").split("src/test/resources/traces/")[-1]


def trials(root, selection, entries, mode):
    starts = Counter(segment(line.strip()) for line in selection.read_text().splitlines() if line.strip())
    if not starts or max(starts.values()) > 1:
        raise ValueError("Expected a list of unique independent starts")
    if sorted(entries) != sorted((root / "wanted.txt").read_text().splitlines()):
        raise ValueError("Trial selection differs from the declared object classes")
    visits, totals, outcomes = Counter(), Counter(), defaultdict(Counter)
    for file in root.glob("trial-*.tsv"):
        events = iter(rows(file))
        start, _, directory, actual = next(events, [""] * 4)
        if start != "START" or mode != actual:
            raise ValueError(f"Unexpected trial mode or header in {file}")
        visits[segment(directory)] += 1
        active = None
        pending = None
        seen = set()
        for event, frame, actor, *detail in events:
            totals[event] += 1
            if event == "FIRST":
                if (actor not in entries or actor in seen or active is not None
                        or pending not in (None, frame)):
                    raise ValueError(f"Unexpected trigger at {file} row {frame}")
                seen.add(actor)
                pending = frame
                outcomes[actor]["FIRST"] += 1
            elif event == "NOID" and frame == pending and active is None:
                outcomes[actor]["NOID"] += 1
            elif event == "TRY" and frame == pending and active is None:
                active = captured_min = int(detail[0])
                if active < 0:
                    raise ValueError(f"Invalid population size at {file} row {frame}")
            elif event == "EXTRA" and frame == pending and active == 0:
                if len(detail) != 1 or not detail[0].lstrip("-").isdigit():
                    raise ValueError(f"Invalid extra object at {file} row {frame}")
                outcomes[actor]["EXTRA"] += 1
            elif event == "DONE" and frame == pending and active == 0:
                # A pending removal can still occupy a saved slot. TRY counts live
                # objects only. Allow that extra slot without admitting a short capture.
                if len(detail) != 1 or int(detail[0]) < captured_min:
                    raise ValueError(f"Short capture at {file} row {frame}")
                pending = active = None
            elif (event in {"SAME", "NEW", "SHIFT", "OMITTED", "LOST", "REPLACED"}
                  and frame == pending and active):
                expected, _, restored = detail
                if event in {"SAME", "NEW"} and (expected != restored or mode == "capture" and event == "NEW"):
                    raise ValueError(f"Inconsistent slot match at {file} row {frame}")
                if event == "OMITTED":
                    captured_min -= 1
                outcomes[actor][event] += 1
                active -= 1
            else:
                raise ValueError(f"Unexpected {event} at {file} row {frame}")
        if pending is not None:
            raise ValueError(f"Unfinished trial at {file} row {pending}")
    if visits != starts or not totals["DONE"]:
        raise ValueError(f"Missing or extra visits or no trials, missing {starts - visits}, extra {visits - starts}")
    return outcomes, totals


def report(entries, matches, issues, outcomes, dest):
    writer = csv.writer(dest, delimiter="\t", lineterminator="\n")
    columns = ("FIRST", "NEW", "SAME", "LOST", "SHIFT", "REPLACED", "OMITTED", "NOID", "EXTRA")
    writer.writerow(("object", "citation", "class_check", "compiled", "cited_caller", "callers",
                     "suite_issues", *columns))
    for actor, (citation, status, resolved) in sorted(entries.items()):
        callers = matches.get(actor, set()) - {"unattributed"}
        method = citation.partition("#")[2]
        named = any(c.split("#")[0] == resolved and (not method or c == resolved + "#" + method)
                    for c in callers)
        writer.writerow((actor, citation, status, resolved, int(named), ",".join(sorted(callers)),
                         ",".join(sorted(issues.get(actor, ()))), *(outcomes[actor][c] for c in columns)))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("inventory", "suite", "trials", "selection"):
        parser.add_argument(name, type=Path)
    parser.add_argument("--mode", choices=("force", "normal", "capture"), default="force")
    args = parser.parse_args()
    entries = inventory(args.inventory)
    matches, issues = observations(args.suite)
    results, totals = trials(args.trials, args.selection, entries, args.mode)
    report(entries, matches, issues, results, sys.stdout)
    print("All trial events", dict(sorted(totals.items())), file=sys.stderr)


if __name__ == "__main__":
    main()
