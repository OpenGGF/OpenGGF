#!/usr/bin/env python3
"""Summarize trace fleet inventory and executed trace-torture frame totals.

The December 2026 five-game check added per-fixture accounting. Join the
metadata inventory to coverage records from one queued sweep. Keep each
attempt visible and count overlapping rows only once per recording.

Usage:
  # Instant offline inventory of all committed trace fixtures:
  python3 tools/testing/summarize_trace_torture.py --inventory

  # Summarize the most recent queued trace-torture sweep:
  python3 tools/testing/summarize_trace_torture.py --reports target/trace-reports

  # Also emit machine-readable JSON (e.g. for release notes or Advent Day 25 stats):
  python3 tools/testing/summarize_trace_torture.py --reports target/trace-reports --json target/trace-torture-summary.json
"""

import argparse
import csv
import gzip
import json
from pathlib import Path

DEFAULT_TRACES_ROOT = Path('src/test/resources/traces')
CARTRIDGES = ('s1', 's2', 's3k', 'kis2')


def _format_millions(frames):
    return f'{frames / 1_000_000:.2f}M'


def scan_inventory(traces_root=DEFAULT_TRACES_ROOT):
    root = Path(traces_root)
    by_game = {}
    fixtures = {}
    specials = set()
    total_dirs = 0
    total_frames = 0

    for meta_path in sorted(root.rglob('metadata.json')):
        data = json.loads(meta_path.read_text(encoding='utf-8'))
        rel = meta_path.parent.relative_to(root).as_posix()
        game = rel.split('/', 1)[0]
        frames = int(data.get('trace_frame_count') or 0)
        fixtures[rel] = frames
        if ('/runs/' in rel and game in CARTRIDGES
                and data.get('trace_profile') in ('s1_special_stage', 's2_special_stage', 's3k_special_stage')):
            specials.add(rel)
        total_dirs += 1
        total_frames += frames
        bucket = by_game.setdefault(game, {'fixtures': 0, 'frames': 0, 'run_segments': 0, 'standalone': 0})
        bucket['fixtures'] += 1
        bucket['frames'] += frames
        if '/runs/' in ('/' + rel):
            bucket['run_segments'] += 1
        else:
            bucket['standalone'] += 1

    return {
        'traces_root': root.as_posix(),
        'total_fixtures': total_dirs,
        'total_frames': total_frames,
        'total_frames_millions': round(total_frames / 1_000_000, 3),
        'by_game': dict(sorted(by_game.items())),
        '_fixtures': fixtures,
        '_specials': specials,
    }


def _read_observations(directory, sweep, fixtures, traces_root):
    """Group by installed path. Rebased indices and zone names are not identities."""
    by_fixture = {}
    expected = Path(traces_root).resolve()
    for path in sorted(directory.glob('*.jsonl')):
        row = json.loads(path.read_text(encoding='utf-8'))
        if row['sweep'] != sweep:
            continue
        # Pre-existing reports establish coverage of the installed set only.
        # A candidate typically has exactly the same paths and frame counts.
        source = row.get('fixture_root', str(DEFAULT_TRACES_ROOT))
        if not isinstance(source, str) or not source.strip() or Path(source).resolve() != expected:
            raise ValueError(f'{path}: fixture root {source!r} does not match {traces_root!s}')
        fixture = row['fixture']
        if fixture not in fixtures:
            raise ValueError(f'{path}: unknown fixture {fixture!r}')
        if (row['lane'] not in ('replay', 'chain', 'special', 'presentation', 'dynamic_art')
                or type(row['complete']) is not bool
                or type(row['compared']) is not int
                or not 0 <= row['compared'] <= fixtures[fixture]
                or type(row['errors']) is not int or row['errors'] < 0
                or (row['lane'] == 'presentation' and row['complete']
                    and row['compared'] != fixtures[fixture])):
            raise ValueError(f'{path}: invalid coverage observation {row}')
        by_fixture.setdefault(fixture, []).append(row)
    return by_fixture


def _physics_rows(directory):
    files = [directory / name for name in ('physics.csv', 'physics.csv.gz') if (directory / name).is_file()]
    if len(files) != 1:
        return
    read = gzip.open if files[0].suffix == '.gz' else open
    with read(files[0], 'rt', encoding='utf-8', newline='') as stream:
        yield from csv.DictReader(stream)


def _installed_special_stage(root, run, index):
    stage = run['segments'][index]
    name = stage.get('dir')
    if not isinstance(name, str) or not name or name == '..' or Path(name).name != name:
        return False
    path = root / name / 'metadata.json'
    if not path.is_file():
        return False
    meta = json.loads(path.read_text(encoding='utf-8'))
    if (run.get('game') not in ('s1', 's2', 's3k') or not run.get('run_id') or not run.get('source_bk2')
            or meta.get('trace_profile') != run['game'] + '_special_stage'
            or type(meta.get('segment_index')) is not int or meta['segment_index'] != index
            or any(meta.get(k) != run.get(k) for k in ('game', 'run_id', 'source_bk2'))
            or meta['trace_profile'] != stage.get('trace_profile')
            or any(type(stage.get(k)) is not int or stage[k] < 0
                   or type(meta.get(k)) is not int or meta[k] != stage[k]
                   for k in ('special_stage_index', 'bk2_frame_offset', 'trace_frame_count'))):
        return False
    count = 0
    for count, row in enumerate(_physics_rows(path.parent), 1):
        if row.get('frame') != str(count - 1) or not row.get('input') or not row.get('lag'):
            return False
    return (count > 0 and count == stage['trace_frame_count']
            and stage['bk2_frame_offset'] + count <= run['segments'][index + 1].get('bk2_frame_offset', -1))


def _presentation_bridge(directory, frames):
    """A special-stage exit with no further gameplay tick after its first row."""
    manifest = directory.parent / 'run_manifest.json'
    if frames < 2 or not manifest.is_file():
        return False
    run = json.loads(manifest.read_text(encoding='utf-8'))
    segments = run.get('segments', [])
    # S1 level metadata omits run_id and segment_index. The movie and
    # physical offset still identify the destination of the stage exit.
    level = json.loads((directory / 'metadata.json').read_text(encoding='utf-8'))
    if (level.get('game') != run.get('game') or level.get('source_bk2') != run.get('source_bk2')
            or type(level.get('bk2_frame_offset')) is not int):
        return False
    if not any(
            type(i := edge['to_segment']) is int and 0 < i < len(segments)
            and type(edge['from_segment']) is int and edge['from_segment'] == i - 1
            and edge['entry_kind'] == 'stage_exit'
            and segments[i - 1]['kind'] == 'special_stage' and segments[i]['kind'] == 'level'
            and segments[i]['dir'] == directory.name and segments[i]['trace_frame_count'] == frames
            and segments[i]['bk2_frame_offset'] == level['bk2_frame_offset']
            and _installed_special_stage(directory.parent, run, i - 1)
            for edge in run.get('transitions', [])):
        return False
    counter = None
    count = 0
    for count, row in enumerate(_physics_rows(directory), 1):
        value = row.get('gameplay_frame_counter')
        if not value or (counter is not None and counter != value):
            return False
        counter = value
    return count == frames


def _fixture_result(fixture, attempts, inventory):
    # Overlapping attempts count once. Retain every divergence and distinguish
    # observations of dynamic art alone from full comparisons. A bridge
    # compares every presentation row under the native input/queue/art contract.
    replays = [r for r in attempts if r['lane'] != 'dynamic_art']
    frames = max((r['compared'] for r in replays), default=0)
    lanes = {r['lane'] for r in replays}
    special = fixture in inventory['_specials']
    if 'presentation' in lanes and not _presentation_bridge(
            Path(inventory['traces_root']) / fixture, inventory['_fixtures'][fixture]):
        raise ValueError(f'{fixture}: unexpected presentation comparison')
    if 'special' in lanes and not special:
        raise ValueError(f'{fixture}: unexpected special-stage comparison')
    live = bool(lanes & {'chain', 'presentation', 'special'})
    if any(r['errors'] for r in attempts):
        status = 'failed'
    elif not replays:
        status = 'structural_only'
    elif '/runs/' in fixture and not live:
        # A clean independent start cannot certify the incoming handoff.
        status = 'incomplete'
    elif special and (not {'replay', 'special'} <= lanes or any(r['compared'] != frames for r in replays)):
        status = 'incomplete'
    elif not all(r['complete'] for r in attempts) or not all(r['compared'] for r in replays):
        status = 'incomplete'
    else:
        status = 'passed'
    return {'fixture': fixture, 'game': fixture.split('/', 1)[0],
            'frames': frames, 'status': status,
            'chain': live,
            'presentation': 'presentation' in lanes,
            'attempts': [{k: r[k] for k in ('lane', 'compared', 'complete', 'errors')} for r in attempts]}


def _legacy_reports(root):
    """Older reports have no fixture identity. Show attempts separately from sweep coverage."""
    for path in sorted(root.rglob('*.json')):
        if path.name.endswith(('.owner.json', '-context.json')):
            continue
        data = json.loads(path.read_text(encoding='utf-8'))
        if not isinstance(data, dict):
            continue
        if 'total_frames' in data and 'error_count' in data:
            gate = data.get('replay_gate') or {}
            frames = data['total_frames']
            complete = gate.get('comparison_gate_reached') is True and gate.get('verification', 'all') == 'all'
            errors = data['error_count']
            chain = False
        elif 'errorCount' in data and 'complete' in data:
            frames = data.get('comparedFrames', 0)
            complete = data['complete'] is True
            errors = data['errorCount']
            chain = True
        else:
            continue
        yield {'fixture': path.relative_to(root).as_posix(), 'game': 'unattributed',
               'chain': chain, 'frames': frames,
               'status': 'failed' if errors else 'passed' if complete and frames else 'incomplete'}


def summarize_reports(reports_dir, traces_root=DEFAULT_TRACES_ROOT, sweep=None):
    inventory = scan_inventory(traces_root)
    fixtures = inventory['_fixtures']
    root = Path(reports_dir)
    coverage = root / 'coverage'
    marker = coverage / 'latest'
    if sweep is None and marker.is_file():
        sweep = marker.read_text(encoding='utf-8').strip()
    if sweep:
        observations = _read_observations(coverage, sweep, fixtures, traces_root)
        entries = [_fixture_result(name, attempts, inventory)
                   for name, attempts in sorted(observations.items())]
        missing = sorted(fixtures.keys() - observations.keys())
    else:
        entries = list(_legacy_reports(root))
        missing = None

    def totals(rows):
        passed = [e for e in rows if e['status'] == 'passed']
        return {
            'reports': len(rows),
            'passed': len(passed),
            'failed': sum(e['status'] == 'failed' for e in rows),
            'incomplete': sum(e['status'] == 'incomplete' for e in rows),
            'structural_only': sum(e['status'] == 'structural_only' for e in rows),
            'presentation_frames': sum(e['frames'] for e in rows if e.get('presentation')),
            'compared_frames': sum(e['frames'] for e in rows),
            'zero_error_frames': sum(e['frames'] for e in passed),
        }

    counts = totals(entries)
    games = inventory['by_game'] if sweep else ['unattributed']
    by_game = {game: totals([e for e in entries if e['game'] == game]) for game in games}
    if sweep:
        for game, stats in by_game.items():
            stats['missing'] = games[game]['fixtures'] - stats['reports']
    return {
        'reports_dir': root.as_posix(),
        'sweep': sweep,
        'executed_reports': counts['reports'],
        'run_chain_segments': sum(e['chain'] for e in entries),
        'standalone_reports': sum(not e['chain'] and e['status'] != 'structural_only' for e in entries),
        'passed_reports': counts['passed'],
        'failed_reports': counts['failed'],
        'incomplete_reports': counts['incomplete'],
        'structural_only': counts['structural_only'],
        'presentation_frames': counts['presentation_frames'],
        'compared_frames': counts['compared_frames'],
        'compared_frames_millions': round(counts['compared_frames'] / 1_000_000, 3),
        'zero_error_frames': counts['zero_error_frames'],
        'zero_error_frames_millions': round(counts['zero_error_frames'] / 1_000_000, 3),
        'by_game': by_game,
        'fleet_inventory': {k: v for k, v in inventory.items() if not k.startswith('_')},
        'observations': entries,
        'missing': missing,
    }


def pending_segments(summary):
    """Cartridge run members still missing a complete, independent or continuous replay."""
    if not summary['sweep']:
        raise ValueError('Generating a segment list requires a queued sweep')
    pending = set(summary['missing'])
    for result in summary['observations']:
        if not any(a['lane'] not in ('dynamic_art', 'special') and a['complete'] and a['compared']
                   for a in result['attempts']):
            pending.add(result['fixture'])
    return sorted(key for key in pending
                  if '/runs/' in key and key.split('/', 1)[0] in CARTRIDGES)


def cold_segments(summary):
    """Replay observed cartridge gameplay from a new level session for each segment.

    A presentation bridge requires its preceding special stage. The sweep
    already pairs live special stages with their dedicated replays.
    The disc programs use their own runner.
    """
    if not summary['sweep']:
        raise ValueError('Generating a segment list requires a queued sweep')
    return sorted(row['fixture'] for row in summary['observations']
                  if row['game'] in CARTRIDGES and '/runs/' in row['fixture']
                  and any(attempt['lane'] == 'chain' for attempt in row['attempts']))


def print_inventory(inv):
    print(f"Trace fleet inventory: {inv['total_fixtures']} fixtures, "
          f"{inv['total_frames']:,} frames ({_format_millions(inv['total_frames'])})")
    for game, stats in inv['by_game'].items():
        print(f"  {game:6s}: {stats['fixtures']:4d} fixtures "
              f"({stats['run_segments']:3d} run segments, {stats['standalone']:2d} standalone), "
              f"{stats['frames']:10,d} frames ({_format_millions(stats['frames'])})")


def print_summary(summary):
    print(f"Trace torture summary ({summary['reports_dir']})")
    if not summary['sweep']:
        print('  Unattributed report attempts only. Rerun --suite trace-torture for fixture coverage.')
    else:
        print(f"  {summary['fleet_inventory']['total_fixtures']} fixtures, "
              f"{len(summary['missing'])} without observations")
    print(f"  Passed {summary['passed_reports']}, failed {summary['failed_reports']}, "
          f"incomplete {summary['incomplete_reports']}, structural only {summary['structural_only']}")
    print(f"  Compared {summary['compared_frames']:,} rows, "
          f"{summary['zero_error_frames']:,} in completed zero-error replays")
    if summary['presentation_frames']:
        print(f"  Includes {summary['presentation_frames']:,} presentation rows "
              "(input, queues and dynamic art only)")
    for game, stats in summary['by_game'].items():
        print(f"    {game:12s} {stats['passed']:3d}/{stats['reports']:3d} pass | "
              f"compared={stats['compared_frames']:10,d} | "
              f"complete and clean={stats['zero_error_frames']:10,d}")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--traces-root', default=str(DEFAULT_TRACES_ROOT))
    parser.add_argument('--inventory', action='store_true', help='Print committed trace fleet inventory')
    parser.add_argument('--reports', help='Summarize executed JSON trace reports under this directory')
    parser.add_argument('--sweep', help='Select and mark this queued sweep for subsequent reports')
    selection = parser.add_mutually_exclusive_group()
    selection.add_argument('--pending', type=Path, help='Write missing or incomplete cartridge segments')
    selection.add_argument('--cold-list', type=Path,
                           help='Write cartridge gameplay segments observed in chains for independent replay')
    parser.add_argument('--require-complete', action='store_true',
                        help='Fail unless every installed fixture has complete, clean replay evidence')
    parser.add_argument('--json', dest='json_out', help='Optional path to write JSON summary')
    args = parser.parse_args(argv)
    if args.require_complete and not args.reports:
        parser.error('--require-complete requires --reports')
    if (args.cold_list or args.pending) and not args.reports:
        parser.error('Writing a segment list requires --reports')

    if args.reports:
        result = summarize_reports(args.reports, traces_root=args.traces_root, sweep=args.sweep)
        if args.sweep:
            directory = Path(args.reports) / 'coverage'
            directory.mkdir(parents=True, exist_ok=True)
            (directory / 'latest').write_text(args.sweep + '\n', encoding='utf-8')
        destination = args.cold_list or args.pending
        if destination:
            rows = cold_segments(result) if args.cold_list else pending_segments(result)
            destination.parent.mkdir(parents=True, exist_ok=True)
            destination.write_text(''.join(key + '\n' for key in rows), encoding='utf-8')
        print_summary(result)
    else:
        inv = scan_inventory(args.traces_root)
        result = {k: v for k, v in inv.items() if not k.startswith('_')}
        print_inventory(result)

    if args.json_out:
        out = Path(args.json_out)
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(json.dumps(result, indent=2) + '\n', encoding='utf-8')
    if args.require_complete:
        expected = result['fleet_inventory']['total_fixtures']
        if not result['sweep'] or not expected or result['passed_reports'] != expected:
            print('Fleet validation requires a nonempty sweep with a clean result for every fixture.')
            return 1
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
