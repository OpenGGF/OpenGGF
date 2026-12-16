#!/usr/bin/env python3
"""Check the two S3K LevelLoop interrupt observations against a fresh capture.

Inputs are a V5 native movie capture (or one member) and the installed run or leaves.
Output columns are origin, movie, installed directory, event, member frame,
movie frame, return PC and SHA-256 of the original line with its terminator.
Exit 0 means equality, 1 means different observations, 2 means invalid inputs.
Origin was the December 2026 five-game audit. Legacy leaf names differ from
the recorder's, so match the movie and physical window before inspecting rows.
This is a read-only check of specific observations. Use TraceChaser's V5
validator and literal inventory comparison as well for publication.
"""

import argparse
import gzip
import hashlib
import json
import sys
from pathlib import Path

PARTIAL = 'partial_object_pass'
HOLD = 's3k_level_loop_module_hold'
STREAMS = (('aux_state.jsonl', PARTIAL, 'frame'), ('hardware_timing.jsonl', HOLD, 'raw_frame'))


def members(paths):
    found = {}
    for folder in paths:
        files = ([folder / 'metadata.json'] if (folder / 'metadata.json').is_file()
                 else sorted(folder.glob('*/metadata.json')))
        if not files:
            raise ValueError(f'{folder} contains no recording')
        for path in files:
            meta = json.loads(path.read_bytes())
            if not isinstance(meta, dict):
                raise ValueError(f'{path} needs a metadata object')
            movie = meta.get('source_bk2')
            start = meta.get('bk2_frame_offset')
            count = meta.get('trace_frame_count')
            if (meta.get('game') != 's3k' or meta.get('trace_schema') != 5
                    or not isinstance(movie, str) or not movie.strip()
                    or not isinstance(meta.get('aux_schema_extras', []), list)
                    or type(start) is not int or start < 0 or type(count) is not int or count < 1):
                raise ValueError(f'{path} needs an S3K V5 movie window')
            key = (movie, start)
            if key in found:
                raise ValueError(f'duplicate window {key} in {path} and {found[key][0]}')
            found[key] = path.parent, meta
    return found


def payload(directory, name):
    files = [p for p in (directory / name, directory / (name + '.gz')) if p.is_file()]
    if len(files) != 1:
        raise ValueError(f'expected one {name} in {directory}, found {len(files)}')
    path = files[0]
    return gzip.open(path, 'rb') if path.suffix == '.gz' else path.open('rb')


def observations(directory, meta):
    records = []
    for name, kind, field in STREAMS:
        selected = []
        token = kind.encode()
        with payload(directory, name) as stream:
            for line in stream:
                # Avoid parsing millions of unrelated sprite samples. Escaped
                # strings may still encode the requested event name.
                if token not in line and b'\\u' not in line:
                    continue
                row = json.loads(line)
                if not isinstance(row, dict):
                    raise ValueError(f'{directory} expected a JSON object in {name}')
                if row.get('event') != kind:
                    continue
                frame, pc = row.get(field), row.get('vint_return_pc')
                if (type(frame) is not int or not 0 <= frame < meta['trace_frame_count']
                        or type(pc) is not int or pc < 0 or pc & 1
                        or (selected and frame <= selected[-1][1])):
                    raise ValueError(f'{directory} invalid or unordered {kind} at {frame}')
                previous = row.get('partial_frame')
                if kind == PARTIAL and (not frame or type(previous) is not int or previous != frame - 1):
                    raise ValueError(f'{directory} invalid partial pair at {frame}')
                selected.append((kind, frame, pc, hashlib.sha256(line).hexdigest()))
        if kind == PARTIAL and bool(selected) != (PARTIAL in meta.get('aux_schema_extras', [])):
            raise ValueError(f'{directory} partial pass capability disagrees with its rows')
        records.extend(selected)
    return records


def compare(capture, installed):
    source = members([capture])
    destination = members(installed)
    if source.keys() != destination.keys():
        raise ValueError(f'movie windows differ {sorted(source.keys() ^ destination.keys())}')
    same = True
    totals = {PARTIAL: 0, HOLD: 0}
    samples = 0
    installed_totals = totals.copy()
    for key in sorted(source):
        left, observed = source[key]
        right, existing = destination[key]
        for field in ('trace_profile', 'rom_checksum', 'run_id', 'segment_index', 'zone_id',
                      'act', 'special_stage_index', 'bonus_stage_type', 'trace_frame_count'):
            if observed.get(field) != existing.get(field):
                raise ValueError(f'{right} differs from {left} in {field}')
        with payload(left, 'physics.csv') as raw, payload(right, 'physics.csv') as saved:
            if hashlib.file_digest(raw, 'sha256').digest() != hashlib.file_digest(saved, 'sha256').digest():
                raise ValueError(f'{right} differs from {left} in physics')
        samples += observed['trace_frame_count']
        before = observations(left, observed)
        after = observations(right, existing)
        for kind, *_ in before:
            totals[kind] += 1
        for kind, *_ in after:
            installed_totals[kind] += 1
        if before == after:
            groups = [('matched', before)]
        else:
            same = False
            groups = [('native', before), ('installed', after)]
            print(f'{right} differs from {left}', file=sys.stderr)
        for origin, records in groups:
            for kind, frame, pc, digest in records:
                print(origin, key[0], right.name, kind, frame, key[1] + frame, f'0x{pc:X}', digest, sep='\t')
    print(f'{len(source)} members, {samples} physics samples, '
          f'partial passes {totals[PARTIAL]} native / {installed_totals[PARTIAL]} installed, '
          f'module holds {totals[HOLD]} native / {installed_totals[HOLD]} installed')
    return same


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('capture', type=Path)
    parser.add_argument('installed', nargs='+', type=Path)
    args = parser.parse_args()
    try:
        return 0 if compare(args.capture, args.installed) else 1
    except (OSError, EOFError, ValueError) as exc:
        parser.error(str(exc))


if __name__ == '__main__':
    sys.exit(main())
