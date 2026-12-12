#!/usr/bin/env python3
"""Summarize trace fleet inventory and executed trace-torture frame totals.

Usage:
  # Instant offline inventory of all committed trace fixtures:
  python3 tools/testing/summarize_trace_torture.py --inventory

  # Summarize executed reports after running --suite trace-torture (or trace):
  python3 tools/testing/summarize_trace_torture.py --reports target/trace-reports

  # Also emit machine-readable JSON (e.g. for release notes or Advent Day 25 stats):
  python3 tools/testing/summarize_trace_torture.py --reports target/trace-reports --json target/trace-torture-summary.json
"""

import argparse
import json
from pathlib import Path
import re
import sys

DEFAULT_TRACES_ROOT = Path('src/test/resources/traces')


def _format_millions(frames):
    return f'{frames / 1_000_000:.2f}M'


def scan_inventory(traces_root=DEFAULT_TRACES_ROOT):
    root = Path(traces_root)
    by_game = {}
    run_segment_frames = {}
    total_dirs = 0
    total_frames = 0

    for meta_path in sorted(root.rglob('metadata.json')):
        data = json.loads(meta_path.read_text(encoding='utf-8'))
        rel = meta_path.parent.relative_to(root).as_posix()
        game = rel.split('/', 1)[0]
        frames = int(data.get('trace_frame_count') or 0)
        total_dirs += 1
        total_frames += frames
        bucket = by_game.setdefault(game, {'fixtures': 0, 'frames': 0, 'run_segments': 0, 'standalone': 0})
        bucket['fixtures'] += 1
        bucket['frames'] += frames
        if '/runs/' in ('/' + rel):
            bucket['run_segments'] += 1
        else:
            bucket['standalone'] += 1

    # Map run-chain logical keys (<run-id>_seg<N>) to (game, declared frames).
    for manifest_path in sorted(root.rglob('run_manifest.json')):
        manifest = json.loads(manifest_path.read_text(encoding='utf-8'))
        rel_run = manifest_path.parent.relative_to(root).as_posix()
        game = rel_run.split('/', 1)[0]
        run_id = manifest.get('run_id') or manifest_path.parent.name
        for idx, seg in enumerate(manifest.get('segments', [])):
            seg_dir = seg.get('dir') if isinstance(seg, dict) else None
            if not seg_dir:
                continue
            seg_meta = manifest_path.parent / seg_dir / 'metadata.json'
            frames = 0
            if seg_meta.is_file():
                frames = int(json.loads(seg_meta.read_text(encoding='utf-8')).get('trace_frame_count') or 0)
            run_segment_frames[f'{run_id}_seg{idx}'] = (game, frames)

    return {
        'traces_root': root.as_posix(),
        'total_fixtures': total_dirs,
        'total_frames': total_frames,
        'total_frames_millions': round(total_frames / 1_000_000, 3),
        'by_game': dict(sorted(by_game.items())),
        '_run_segment_frames': run_segment_frames,
    }


def _infer_game_from_key(logical_key):
    lower = logical_key.lower()
    for prefix, game in (('kis2', 'kis2'), ('s3k', 's3k'), ('s3-', 's3k'), ('s2', 's2'), ('s1', 's1'), ('scd', 'scd')):
        if lower.startswith(prefix):
            return game
    return 'other'


def summarize_reports(reports_dir, traces_root=DEFAULT_TRACES_ROOT):
    inventory = scan_inventory(traces_root)
    seg_lookup = inventory['_run_segment_frames']
    root = Path(reports_dir)

    seen_run_keys = {}
    standalone_reports = []

    if root.is_dir():
        for json_path in sorted(root.rglob('*.json')):
            name = json_path.name
            if name.endswith('.owner.json') or name.endswith('-context.json'):
                continue
            try:
                data = json.loads(json_path.read_text(encoding='utf-8'))
            except (OSError, json.JSONDecodeError):
                continue
            if not isinstance(data, dict):
                continue

            owner_path = Path(str(json_path) + '.owner.json')
            logical_key = None
            if owner_path.is_file():
                try:
                    logical_key = json.loads(owner_path.read_text(encoding='utf-8')).get('logical_key')
                except (OSError, json.JSONDecodeError):
                    logical_key = None

            # Standalone DivergenceReport JSON
            if 'total_frames' in data and 'error_count' in data:
                frames = int(data.get('total_frames') or 0)
                errors = int(data.get('error_count') or 0) + int(data.get('bootstrap_error_count') or 0)
                gate = data.get('replay_gate') or {}
                complete = bool(gate.get('comparison_gate_reached', True))
                game = _infer_game_from_key(logical_key or name)
                standalone_reports.append({
                    'key': logical_key or name,
                    'game': game,
                    'frames': frames,
                    'errors': errors,
                    'complete': complete,
                })
                continue

            # Run-chain segment report JSON
            if 'errorCount' in data and logical_key:
                m_seg = re.search(r'^(.+)_seg(\d+)(?:_dynamic_art)?$', logical_key)
                if not m_seg:
                    continue
                is_dyn_art = logical_key.endswith('_dynamic_art')
                canonical_key = f'{m_seg.group(1)}_seg{m_seg.group(2)}'
                game, frames = seg_lookup.get(canonical_key, (_infer_game_from_key(canonical_key), 0))
                errors = int(data.get('errorCount') or 0) + int(data.get('bootstrapErrorCount') or 0)
                complete = bool(data.get('complete', True))
                prev = seen_run_keys.get(canonical_key)
                # Prefer full segment report over dynamic_art side-report; otherwise keep best observation.
                if prev is None or (prev['is_dyn_art'] and not is_dyn_art) or (
                        prev['is_dyn_art'] == is_dyn_art and ((complete and not prev['complete']) or errors < prev['errors'])):
                    seen_run_keys[canonical_key] = {
                        'key': canonical_key,
                        'game': game,
                        'frames': frames,
                        'errors': errors,
                        'complete': complete,
                        'is_dyn_art': is_dyn_art,
                    }

    entries = list(seen_run_keys.values()) + standalone_reports
    by_game = {}
    compared_frames = 0
    zero_error_frames = 0
    passed = 0
    failed = 0

    for entry in entries:
        g = entry['game']
        fr = entry['frames']
        ok = entry['complete'] and entry['errors'] == 0
        compared_frames += fr
        if ok:
            zero_error_frames += fr
            passed += 1
        else:
            failed += 1
        bucket = by_game.setdefault(g, {'reports': 0, 'passed': 0, 'failed': 0, 'compared_frames': 0, 'zero_error_frames': 0})
        bucket['reports'] += 1
        bucket['compared_frames'] += fr
        if ok:
            bucket['passed'] += 1
            bucket['zero_error_frames'] += fr
        else:
            bucket['failed'] += 1

    public_inventory = {k: v for k, v in inventory.items() if not k.startswith('_')}
    return {
        'reports_dir': root.as_posix(),
        'executed_reports': len(entries),
        'run_chain_segments': len(seen_run_keys),
        'standalone_reports': len(standalone_reports),
        'passed_reports': passed,
        'failed_reports': failed,
        'compared_frames': compared_frames,
        'compared_frames_millions': round(compared_frames / 1_000_000, 3),
        'zero_error_frames': zero_error_frames,
        'zero_error_frames_millions': round(zero_error_frames / 1_000_000, 3),
        'by_game': dict(sorted(by_game.items())),
        'fleet_inventory': public_inventory,
    }


def print_inventory(inv):
    print(f"Trace fleet inventory: {inv['total_fixtures']} fixtures, "
          f"{inv['total_frames']:,} frames ({_format_millions(inv['total_frames'])})")
    for game, stats in inv['by_game'].items():
        print(f"  {game:6s}: {stats['fixtures']:4d} fixtures "
              f"({stats['run_segments']:3d} run segments, {stats['standalone']:2d} standalone), "
              f"{stats['frames']:10,d} frames ({_format_millions(stats['frames'])})")


def print_summary(summary):
    inv = summary['fleet_inventory']
    print(f"Trace torture summary ({summary['reports_dir']}):")
    print(f"  Reports: {summary['executed_reports']} executed "
          f"({summary['run_chain_segments']} run-chain segments, {summary['standalone_reports']} standalone) | "
          f"passed={summary['passed_reports']} failed={summary['failed_reports']}")
    print(f"  Frames compared:   {summary['compared_frames']:10,d} ({_format_millions(summary['compared_frames'])}) "
          f"of {inv['total_frames']:,} fleet ({_format_millions(inv['total_frames'])})")
    print(f"  Zero-error frames: {summary['zero_error_frames']:10,d} ({_format_millions(summary['zero_error_frames'])})")
    for game, stats in summary['by_game'].items():
        print(f"    {game:6s}: {stats['passed']:3d}/{stats['reports']:3d} pass | "
              f"compared={stats['compared_frames']:10,d} ({_format_millions(stats['compared_frames'])}) | "
              f"zero-error={stats['zero_error_frames']:10,d}")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--traces-root', default=str(DEFAULT_TRACES_ROOT))
    parser.add_argument('--inventory', action='store_true', help='Print committed trace fleet inventory')
    parser.add_argument('--reports', help='Summarize executed JSON trace reports under this directory')
    parser.add_argument('--json', dest='json_out', help='Optional path to write JSON summary')
    args = parser.parse_args(argv)

    if args.reports:
        result = summarize_reports(args.reports, traces_root=args.traces_root)
        print_summary(result)
    else:
        inv = scan_inventory(args.traces_root)
        result = {k: v for k, v in inv.items() if not k.startswith('_')}
        print_inventory(result)

    if args.json_out:
        out = Path(args.json_out)
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(json.dumps(result, indent=2) + '\n', encoding='utf-8')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
