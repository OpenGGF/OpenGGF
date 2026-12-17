#!/usr/bin/env python3
"""Compare the December 2026 S2 REV01 1-up probe, including its first song-load service.

Run from the repository root. Use the external fixture and a verified stock GPGX
transfer CSV. Only the transferred request bytes, slots and service ordinals go
to Java. The reference state and writes are strictly offline comparisons.
"""
import argparse
import bisect
import csv
import gzip
import hashlib
import json
from collections import Counter
from pathlib import Path

CONTRACT = Path("src/test/resources/audio/contracts/external-fixtures-v1.json")
REFERENCE = "audio/parity/s2/s2-driver-state-w20107-23600.reference-v2.jsonl.gz"
ROM_SHA1 = "8bca5dcef1af3e00098666fd892dc1c2a76333f9"
MOVIE_SHA256 = "e850798f882b8c580aad148bc97cb50f260cae1d336dd649fe2f4dfae6796aa5"
# Verified 68K stores from power-on to the end of the reference window.
TRANSFERS_SHA256 = "f8728b9ebe565409c658ef1fb6da1e0f127e0f402540eb8ebe5806e5ec96424a"
ADMISSION, RESTORE, END = 2875, 3085, 3484


def require(condition, message):
    if not condition:
        raise ValueError(message)


def read_reference(path):
    pin = next(f for f in json.loads(CONTRACT.read_bytes())["files"] if f["path"] == REFERENCE)
    raw = path.read_bytes()
    require(len(raw) == pin["bytes"] and hashlib.sha256(raw).hexdigest() == pin["sha256"],
            "reference does not match the external fixture contract")
    header, *ticks, terminal = map(json.loads, gzip.decompress(raw).splitlines())
    require(header["rom_sha1"] == ROM_SHA1 and header["bk2_sha256"] == MOVIE_SHA256,
            "reference source mismatch")
    require(terminal["ticks"] == END and [r["tick"] for r in ticks] == list(range(END)),
            "incomplete reference services")
    frames = [r["frame"] for r in ticks]
    require(frames == sorted(set(frames)), "ambiguous service projection")
    return ticks


def project(path, ticks):
    raw = path.read_bytes()
    require(hashlib.sha256(raw).hexdigest() == TRANSFERS_SHA256, "stock transfer identity mismatch")
    frames = [r["frame"] for r in ticks]
    inputs, effects = [], []
    for row, site, request, slot, sp, pc in csv.reader(raw.decode("ascii").splitlines()):
        frame, sound, mailbox = int(row), int(request), int(slot)
        if frame < frames[0]:
            continue
        # Project a store onto the first completed service at or after it.
        tick = bisect.bisect_left(frames, frame)
        require(tick < len(frames) and tick != 1, "unrepresented transfer at activation or end")
        if site == "sfx":
            require(mailbox in (0, 1) and int(pc) == 0x10D6, "unrepresented SFX transfer")
            effects.append((frame, int(sp)))
        else:
            require(site == "music" and mailbox == 4 and int(pc) == 0x10C0, "invalid music transfer")
        inputs.append((tick, sound, mailbox))
    require(len(inputs) == len({x[0] for x in inputs}) == 127, "missing or overlapping requests")
    require(effects == [(r["frame"], int(q["a7"])) for r in ticks for q in r["requests"]],
            "stock SFX transfers disagree with archived markers")
    return inputs


def render(w):
    if w[0] == "ym":
        return f"{w[1]}:{w[2]:02x}:{w[3]:02x}"
    require(w[0] == "psg", "unknown write kind")
    return f"p{w[1]:02x}"


def parse(events, lines, inputs, opening_count, count):
    early, received = [], []
    for line in events:
        kind, data = line.split(" ", 1)
        if kind == "input":
            received.append(tuple(map(int, data.split(","))))
        else:
            index, body = data.split("|")
            require(kind == "opening" and int(index) == len(early) + 1, "unexpected opening service")
            early.append(body.split())
    require(received == inputs, "dropped, changed or reordered input")
    require(len(early) == opening_count and early and not any(early[1:]),
            "missing opening service or non-silent load hold")
    groups = [(early[0], None, [])]
    for line in lines:
        head, body = line.split("|")
        tick, song, tempo, steps, wait, active, dac, *tracks = head.split()
        require(int(tick) == len(groups), "missing, duplicate or reordered active service")
        require(active in ("true", "false") and dac in ("true", "false"), "invalid flags")
        state = (int(tempo), int(steps), int(wait), active == "true", dac == "true")
        groups.append((body.split(), state, [list(map(int, tr.split(","))) for tr in tracks]))
    require(len(groups) == count, "incomplete active services")
    return groups


def restore_errors(groups, ticks):
    errors = Counter()
    for t in range(RESTORE, END):
        _, state, tracks = groups[t]
        data = bytes.fromhex(ticks[t]["ram"])

        def at(addr):
            return data[addr - 0x12fe]

        if state != (at(0x1b81), at(0x1b90), at(0x1b8f), bool(at(0x1b8e)), bool(at(0x1b98) & 4)):
            errors["tempo/fade/DAC"] += 1
        for key, tr in zip((0, 1, 2, 3, 4, 5, 7, 8, 9), tracks, strict=True):
            p = 0x1b98 + 42 * key
            if tr[0] + 0x1380 != at(p + 3) + 256 * at(p + 4):
                errors["pointer"] += 1
            if tr[1] != at(p + 11):
                errors["duration"] += 1
            if key and (tr[2] & 255) != at(p + 6):
                errors["volume"] += 1
            if key and tr[7] != (at(p) >> 1) & 1:
                errors["rest"] += 1
            if key > 6 and tr[3] != at(p + 9):
                errors["flutter"] += 1
    return dict(errors)


def differences(groups, writes):
    return [i for i, (group, ref) in enumerate(zip(groups, writes, strict=True)) if group[0] != ref]


def compare(out, ticks, inputs):
    writes = [[render(w) for w in r["writes"] if w[:3] != ["ym", 0, 0x2a]] for r in ticks]
    opening_count = ticks[1]["frame"] - ticks[0]["frame"]
    for mode in ("all", "afterrestore", "noeffects"):
        selected = [x for x in inputs if mode == "all" or x[0] in (0, ADMISSION)
                    or (mode == "afterrestore" and x[0] >= RESTORE)]
        groups = parse((out / (mode + ".events")).read_text().splitlines(),
                       (out / (mode + ".log")).read_text().splitlines(),
                       selected, opening_count, END)
        bad = differences(groups, writes)
        errors = restore_errors(groups, ticks)
        print(mode, "inputs", len(selected), "restored state errors", errors)
        for name, lo, hi in (("opening", 0, 1), ("level", 1, ADMISSION),
                             ("admission", ADMISSION, ADMISSION + 1), ("jingle", ADMISSION + 1, RESTORE),
                             ("restore", RESTORE, END)):
            wrong = [t for t in bad if lo <= t < hi]
            print(f"  {name} {len(wrong)}/{hi-lo} differing groups, writes ref/live "
                  f"{sum(map(len, writes[lo:hi]))}/{sum(len(g[0]) for g in groups[lo:hi])}")
            if wrong:
                t = wrong[0]
                a, b = writes[t], groups[t][0]
                i = next((i for i, (x, y) in enumerate(zip(a, b)) if x != y), min(len(a), len(b)))
                print("   first frame", ticks[t]["frame"], "tick", t, "write", i, a[i:i+4], b[i:i+4])
        if mode == "all":
            require(not bad and not errors, "production driver differs from the reference")
            full = groups
            print("  exact ordered writes", sum(map(len, writes)), "services", len(full),
                  "silent opening holds", opening_count - 1)
        elif mode == "afterrestore":
            require(groups[RESTORE:] == full[RESTORE:], "tail-only control changed the restored song")
        else:
            require(any(t >= RESTORE for t in bad), "missing-effects negative control lost sensitivity")


def arguments():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reference", required=True, type=Path, help="external S2 driver-state gzip")
    parser.add_argument("--transfers", required=True, type=Path, help="verified stock GPGX transfer CSV")
    parser.add_argument("--out", required=True, type=Path, help="private observation directory")
    return parser.parse_args()


if __name__ == "__main__":
    args = arguments()
    services = read_reference(args.reference)
    compare(args.out, services, project(args.transfers, services))
