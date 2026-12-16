#!/usr/bin/env python3
"""Check S3kNativeRunProbe polls against a native V5 level-only run.

Inputs are a validated run directory and the CSV from -Dopenggf.probe.polls.
Origin: December 2026 continuous Sonic and Tails audit. This is an offline
comparison. Nothing here supplies game input or changes the native files.
"""

import argparse
import csv
import gzip
import json
from collections import Counter
from pathlib import Path


FIELDS = {
    'x': 'x', 'y': 'y', 'vx': 'x_speed', 'vy': 'y_speed', 'ground': 'g_speed',
    'xSub': 'x_sub', 'ySub': 'y_sub', 'angle': 'angle', 'air': 'air', 'rolling': 'rolling',
}


def actor(row, poll, name, index):
    columns = {key if name == 'player' else 'partner' + key[0].upper() + key[1:]: native
               for key, native in FIELDS.items()}
    present = row[name + '_present']
    if present not in ('0', '1') or any(bool(poll[key]) != (present == '1') for key in columns):
        raise ValueError(f'input {index} {name} presence differs or actor is incomplete')
    if present == '0':
        return 0
    for key, suffix in columns.items():
        expected = int(row[name + '_' + suffix], 16)
        actual = int(poll[key]) & 0xFFFF
        if expected != actual:
            raise ValueError(f'input {index} {key} native {expected:04x} engine {actual:04x}')
    return 1


def take(polls, index, advance):
    poll = next(polls, None)
    if (not poll or None in poll or None in poll.values()
            or int(poll['poll']) != index or int(poll['next']) != index + advance):
        raise ValueError(f'expected poll {index} followed by {index + advance}')
    for flag in ('sourcePending', 'postPending', 'paused'):
        if poll[flag] not in ('true', 'false'):
            raise ValueError(f'input {index} invalid {flag}')
    return poll


def compare(run, stream):
    manifest = json.loads((run / 'run_manifest.json').read_bytes())
    if (manifest.get('game') != 's3k' or manifest.get('trace_schema') != 5
            or not manifest.get('source_bk2') or not manifest.get('segments')):
        raise ValueError('expected a nonempty V5 S3K run with a source movie')
    counts = Counter()
    polls = csv.DictReader(stream)
    end = None
    for number, member in enumerate(manifest['segments']):
        offset, size = member['bk2_frame_offset'], member['trace_frame_count']
        directory = run / member['dir']
        meta = json.loads((directory / 'metadata.json').read_bytes())
        if (member['kind'] != 'level' or member['trace_profile'] != 'complete_run'
                or size <= 0 or offset < 0 or meta['segment_index'] != number
                or any(meta[key] != manifest[key] for key in ('game', 'trace_schema', 'source_bk2'))
                or any(meta[key] != member[key] for key in ('trace_profile', 'bk2_frame_offset', 'trace_frame_count'))):
            raise ValueError(f'unexpected level member {directory}')
        if end is not None:
            # The recorded one-row boundary closes the pending load before
            # the next comparison attaches. Never search ahead for a match.
            if offset != end + 1 or take(polls, end, 0)['sourcePending'] != 'true':
                raise ValueError(f'expected a single pending load at input {end}')
            counts['handoffs'] += 1
        end = offset + size
        paths = [path for path in (directory / 'physics.csv.gz', directory / 'physics.csv') if path.is_file()]
        if len(paths) != 1:
            raise ValueError(f'expected exactly one physics stream in {directory}')
        opener = gzip.open if paths[0].suffix == '.gz' else open
        with opener(paths[0], 'rt', newline='') as source:
            rows = csv.DictReader(source)
            for frame in range(size):
                row = next(rows, None)
                index = offset + frame
                if not row or int(row['frame'], 16) != frame:
                    raise ValueError(f'expected frame {frame} in {directory}')
                poll = take(polls, index, 1)
                counts['rows'] += 1
                counts['paused'] += poll['paused'] == 'true'
                if int(row['vblank_counter'], 16) != int(poll['vint']) & 0xFFFF:
                    raise ValueError(f'input {index} interrupt counter differs')
                if 'true' in (poll['sourcePending'], poll['postPending']):
                    counts['pending'] += 1
                    continue
                if int(row['rings'], 16) != int(poll['rings']):
                    raise ValueError(f'input {index} ring count differs')
                for name in ('player', 'sidekick'):
                    counts[name] += actor(row, poll, name, index)
            if next(rows, None) is not None:
                raise ValueError(f'extra physics row in {directory}')
    take(polls, end, 0)
    if next(polls, None) is not None or not counts['player']:
        raise ValueError('unexpected trailing input or no playable observations')
    return counts


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('run', type=Path)
    parser.add_argument('polls', type=Path)
    args = parser.parse_args()
    with args.polls.open(newline='') as stream:
        print(json.dumps(compare(args.run, stream), sort_keys=True))


if __name__ == '__main__':
    main()
