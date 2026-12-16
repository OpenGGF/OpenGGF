#!/usr/bin/env python3
"""Compare moving S3K rings per movie input and per completed level step.

Use after compare_s3k_run_polls.py. Inputs are its poll CSV, the same BK2 and
the MovieEndpointProbe log and ring CSV.gz from a native power-on run. Origin:
December 2026 continuous Sonic and Tails audit. This tool is read-only. A
literal sample difference always fails, even if the completed steps match.
"""

import argparse
import csv
import gzip
import hashlib
import json
from itertools import groupby
from pathlib import Path


HEADER = ('input_index,vblank_counter,gameplay_frame_counter,rings,slot,x,y,'
          'x_speed,y_speed,x_sub,y_sub,routine,render_flags,object_code')


def sha256(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest().upper()


def verify_capture(movie, log, rings):
    lines = log.read_text().splitlines()
    count = int(lines[0].split()[-1])
    header = ('s3k ROM SHA1 CFBF98C36C776677290A872547AC47C53D2761D6 '
              f'BK2 SHA256 {sha256(movie)} inputs {count}')
    if (count <= 0 or lines[0] != header or not lines[-1].startswith(f'Completed {count} inputs,')
            or [s for s in lines if s.startswith('Rings SHA256 ')] != [f'Rings SHA256 {sha256(rings)}']):
        raise ValueError('missing or inconsistent native movie, ROM or ring sample identity')
    return count


def cartridge(stream):
    if stream.readline().strip() != HEADER:
        raise ValueError('unexpected native columns')
    samples = groupby(csv.reader(stream), key=lambda row: int(row[0]))
    for index, (number, rows) in enumerate(samples):
        slots = set()
        moving = {}
        clock = None
        for row in rows:
            counters = tuple(map(int, row[1:4]))
            if len(row) != 14 or number != index or (clock is not None and clock != counters):
                raise ValueError(f'inconsistent native row at {index}')
            clock = counters
            if not row[4] and not slots and not any(row[4:]):
                slots.add(None)
                continue
            slot, x, y, vx, vy, xf, yf, routine, flags, code = map(int, row[4:])
            # Obj_Bouncing_Ring and its reverse-gravity entry (sonic3k.asm:35560-35585).
            if (None in slots or slot in slots or not 0 <= slot < 110 or code not in (0x1A64A, 0x1A662)
                    or routine not in (0, 2, 4, 6, 8) or not 0 <= flags <= 255):
                raise ValueError(f'invalid native slot {slot} at {index}')
            slots.add(slot)
            if routine == 2:
                moving[slot] = x, y, vx, vy, xf, yf
        yield index, clock[1], moving


def engine(words):
    fields = list(map(int, words.split()))
    moving = {}
    for offset in range(0, len(fields), 7):
        slot, x, y, vx, vy, xf, yf = fields[offset:offset + 7]
        if not 0 <= slot < 110 or slot in moving:
            raise ValueError(f'invalid engine slot {slot}')
        moving[slot] = x, y, vx, vy, xf, yf
    return moving


def compare(samples, polls, length):
    # The cursor is continuous after the intro. Every physical row, including
    # empty samples, participates. A resumed object pass keeps the same counter.
    results = {name: dict(samples=0, differences=0, first=[]) for name in ('input', 'step')}
    poll = next(polls)
    first = int(poll['poll'])
    consumed = 0
    for counter, group in groupby(samples, key=lambda sample: sample[1]):
        for index, _, native in group:
            consumed += 1
            if index < first:
                if native:
                    raise ValueError(f'moving rings before playback at {index}')
                continue
            if poll is None or int(poll['poll']) != index:
                raise ValueError(f'noncontiguous movie at {index}')
            observed = engine(poll['movingRings'])
            if (native or observed) and counter != int(poll['level']) & 0xFFFF:
                raise ValueError(f'different level counter at input {index}')
            record(results['input'], index, native, observed)
            poll = next(polls, None)
        if index >= first:
            record(results['step'], index, native, observed)
    if poll is not None or consumed != length or not results['input']['samples']:
        raise ValueError('incomplete coverage or no moving rings')
    return results


def record(result, index, native, observed):
    for slot in sorted(native.keys() | observed.keys()):
        result['samples'] += 1
        if native.get(slot) != observed.get(slot):
            result['differences'] += 1
            if len(result['first']) < 10:
                result['first'].append((index, slot, native.get(slot), observed.get(slot)))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for arg in ('polls', 'movie', 'log', 'rings'):
        parser.add_argument(arg, type=Path)
    args = parser.parse_args()
    count = verify_capture(args.movie, args.log, args.rings)
    with gzip.open(args.rings, 'rt', newline='') as data, args.polls.open(newline='') as polls:
        result = compare(cartridge(data), csv.DictReader(polls), count)
    print(json.dumps(result))
    return int(any(s['differences'] for s in result.values()))


if __name__ == '__main__':
    raise SystemExit(main())
