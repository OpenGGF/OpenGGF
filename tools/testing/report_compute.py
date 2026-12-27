#!/usr/bin/env python3
"""Summarise CPU, memory and waiting for a checkout without listing its jobs.

Inputs are completed agent-run telemetry JSONL files, plain or gzip, plus one
or more checkout roots. Originated in the December 2026 OpenGGF compute audit.
"""
import argparse
from collections import Counter, defaultdict
from datetime import datetime, timezone
import gzip
import json
from pathlib import Path


def wait_kind(reason):
    # An exclusive reason may include a free-form job name. CPU sampling is
    # a scheduler operation, not evidence that a processor was unavailable.
    if reason.startswith('Exclusive job'):
        return 'exclusive'
    if 'aged waiter' in reason:
        return 'older_waiter'
    cpu = 'Reserved CPU' in reason or 'Live CPU' in reason
    memory = 'Reserved memory' in reason or 'Live memory' in reason
    if cpu and memory:
        return 'cpu_and_memory'
    if cpu:
        return 'cpu'
    return 'memory' if memory else 'other'


def jobs(files, roots, agents_only=False, label=None, since=None, until=None, *, label_prefix=None):
    seen = set()
    for path in files:
        opener = gzip.open if path.suffix == '.gz' else open
        with opener(path, 'rt', encoding='utf-8') as source:
            for number, line in enumerate(source, 1):
                try:
                    row = json.loads(line)
                except json.JSONDecodeError:
                    raise ValueError(f'Invalid telemetry in {path.name} at line {number}') from None
                if agents_only and not row.get('agent'):
                    continue
                if label is not None and row.get('label') != label:
                    continue
                if label_prefix is not None and not (row.get('label') or '').startswith(label_prefix):
                    continue
                if since is not None and row['time'] < since:
                    continue
                if until is not None and row['time'] >= until:
                    continue
                # Old worktrees may no longer exist. Never traverse their contents.
                if not any(Path(row['cwd']).is_relative_to(root) for root in roots):
                    continue
                if row.get('id'):
                    if row['id'] in seen:
                        continue
                    seen.add(row['id'])
                yield row


def queued_seconds(intervals):
    """Count a time span once even if multiple selected jobs waited together."""
    end = float('-inf')
    seconds = 0.
    for start, stop in sorted(intervals):
        if stop > end:
            seconds += stop - max(start, end)
            end = stop
    return seconds


def report(events, *, memory_by_request=False):
    wait = []
    intervals = []
    short_jobs = short_nonzero = 0
    short_wait = short_held = 0.
    rss = []
    request_peaks = defaultdict(list)
    reasons = Counter()
    held = cpu = 0.
    sampled = above_memory = above_cpu = cpu_budgets = nonzero = 0
    for row in events:
        wait.append(row['wait_seconds'])
        held += row['hold_seconds']
        # The telemetry timestamp records completion, including for jobs
        # that entered the queue before the requested reporting window.
        admitted = row['time'] - row['hold_seconds']
        intervals.append((admitted - row['wait_seconds'], admitted))
        if row['wait_seconds'] > 600 and row['hold_seconds'] < 30:
            short_jobs += 1
            short_wait += row['wait_seconds']
            short_held += row['hold_seconds']
            short_nonzero += row['exit_code'] != 0
        nonzero += row['exit_code'] != 0
        usage = row.get('usage') or {}
        if memory_by_request:
            request = (row.get('cores'), row.get('mem'), row.get('estimate'))
            request_peaks[request].append(usage.get('peak_rss'))
        if usage.get('avg_cores') is not None and usage.get('wall_seconds') is not None:
            sampled += 1
            cpu += usage['avg_cores'] * usage['wall_seconds']
            if row.get('cores') is not None:
                cpu_budgets += 1
                above_cpu += usage['avg_cores'] > row['cores']
        if usage.get('peak_rss') is not None and row.get('mem') is not None:
            peak = usage['peak_rss']
            rss.append(peak / 2**30)
            above_memory += peak > row['mem']

        # Polling intervals can slightly overshoot the measured wait. Scale
        # only that job's reasons and leave unobserved time unclassified.
        spans = row.get('wait_reasons') or {}
        total = sum(spans.values())
        scale = min(1., wait[-1] / total) if total else 1.
        for reason, seconds in spans.items():
            reasons[wait_kind(reason)] += seconds * scale
        reasons['unclassified'] += max(0., wait[-1] - total)

    def hours(seconds):
        return round(seconds / 3600, 3)

    def percentile(ordered, fraction):
        if ordered:
            return round(ordered[int((len(ordered) - 1) * fraction)], 2)

    wait.sort()
    rss.sort()
    result = {
        'jobs': len(wait), 'nonzero_exits': nonzero,
        'sampled_cpu_jobs': sampled, 'cpu_core_hours': hours(cpu) if sampled else None,
        'sampled_jobs_with_cpu_budget': cpu_budgets, 'jobs_averaging_above_reserved_cores': above_cpu,
        'sampled_memory_jobs': len(rss), 'jobs_above_reserved_memory': above_memory,
        'p95_peak_rss_gib': percentile(rss, .95),
        'admitted_job_hours': hours(held), 'queued_job_hours': hours(sum(wait)),
        'estimated_clock_hours_with_waiters': hours(queued_seconds(intervals)),
        'p50_wait_seconds': percentile(wait, .5), 'p95_wait_seconds': percentile(wait, .95),
        'waits_above_ten_minutes': sum(s > 600 for s in wait),
        'hours_in_waits_above_ten_minutes': hours(sum(s for s in wait if s > 600)),
        'wait_over_10m_run_under_30s': {
            'jobs': short_jobs, 'nonzero_exits': short_nonzero,
            'queued_job_hours': hours(short_wait), 'admitted_job_hours': hours(short_held),
        },
        'waits_at_least_one_hour': sum(s >= 3600 for s in wait),
        'queue_hours_by_reason': {k: hours(v) for k, v in sorted(reasons.items())},
    }
    if memory_by_request:
        groups = []
        for (cores, memory, estimate), values in request_peaks.items():
            peaks = sorted(v / 2**30 for v in values if v is not None)
            groups.append({
                'cores': cores, 'memory_bytes': memory, 'estimate_seconds': estimate,
                'jobs': len(values), 'sampled_peak_rss_jobs': len(peaks),
                'p50_peak_rss_gib': percentile(peaks, .5),
                'p95_peak_rss_gib': percentile(peaks, .95),
                'jobs_above_reserved_memory': (
                    sum(v > memory for v in values if v is not None) if memory is not None else None),
            })
        result['memory_by_request'] = sorted(groups, key=lambda group: -group['jobs'])
    return result


def timestamp(text):
    if text.endswith('Z'):  # Python 3.10 needs the numeric UTC offset.
        text = text[:-1] + '+00:00'
    date = datetime.fromisoformat(text)
    return (date if date.tzinfo else date.replace(tzinfo=timezone.utc)).timestamp()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('files', type=Path, nargs='+', help='agent-run telemetry*.jsonl or .jsonl.gz files')
    parser.add_argument('--root', type=Path, action='append',
                        help='checkout or worktree parent, repeatable (defaults to this checkout)')
    parser.add_argument('--agents-only', action='store_true', help='require an agent tag')
    labels = parser.add_mutually_exclusive_group()
    labels.add_argument('--label', help='exact job label')
    labels.add_argument('--label-prefix', help='case-sensitive start of a job label')
    parser.add_argument('--memory-by-request', action='store_true',
                        help='group peak RSS by requested cores, memory and duration')
    parser.add_argument('--since', type=timestamp, help='inclusive ISO completion time, UTC by default')
    parser.add_argument('--until', type=timestamp, help='exclusive ISO completion time, UTC by default')
    args = parser.parse_args()
    roots = [p.resolve() for p in args.root] if args.root else [Path(__file__).resolve().parents[2]]
    try:
        events = jobs(args.files, roots, args.agents_only, args.label, args.since, args.until,
                      label_prefix=args.label_prefix)
        result = report(events, memory_by_request=args.memory_by_request)
    except (OSError, EOFError, ValueError, KeyError) as error:
        parser.error(str(error))
    print(json.dumps(result, indent=2))


if __name__ == '__main__':
    main()
