#!/usr/bin/env python3
"""Run and compare complete local smoke inventories at pinned develop tips."""
import argparse
from collections import Counter
from contextlib import contextmanager
from datetime import datetime, timezone
import gzip
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
OUTCOMES = ('passed', 'failure', 'error', 'skipped')
SHA = re.compile(r'[0-9a-f]{40}')


def collect_cases(reports, lane, summary):
    """Collect every case before the category runner disposes of Surefire XML."""
    cases = Counter()
    for report in sorted(reports.glob('TEST-*.xml')):
        for case in ET.parse(report).getroot().findall('testcase'):
            identity = (lane, case.get('classname'), case.get('name'))
            markers = [name for name in OUTCOMES[1:] if case.find(name) is not None]
            if not all(identity) or len(markers) > 1:
                raise ValueError(f'Invalid Surefire testcase identity or outcome in {report.name}')
            cases[(*identity, markers[0] if markers else 'passed')] += 1
    actual = Counter()
    for (*_, outcome), count in cases.items():
        actual[outcome] += count
    if (cases.total() != summary['tests'] or actual['failure'] != summary['failures']
            or actual['error'] != summary['errors'] or actual['skipped'] != summary['skipped']):
        raise ValueError(f'Incomplete case inventory for {lane} batch')
    return cases


def rows(cases):
    return [[*key, count] for key, count in sorted(cases.items())]


def compare_cases(previous, current):
    """Compare multisets so repeated parameterized identities remain countable."""
    previous_counts = Counter({tuple(row[:-1]): row[-1] for row in previous})
    current_counts = Counter({tuple(row[:-1]): row[-1] for row in current})
    added = current_counts - previous_counts
    removed = previous_counts - current_counts

    def identities(outcomes):
        result = Counter()
        for key, count in outcomes.items():
            result[key[:-1]] += count
        return result

    return {
        'new_failures': rows({key: count for key, count in added.items() if key[-1] in ('failure', 'error')}),
        'still_failing': rows({key: count for key, count in (previous_counts & current_counts).items()
                               if key[-1] in ('failure', 'error')}),
        'cleared_failures': rows({key: count for key, count in removed.items() if key[-1] in ('failure', 'error')}),
        'new_skips': rows({key: count for key, count in added.items() if key[-1] == 'skipped'}),
        'removed_identities': rows(identities(previous_counts) - identities(current_counts)),
        'added_identities': rows(identities(current_counts) - identities(previous_counts)),
    }


def write_json(path, data):
    # Replace only after the full record is written. A killed attempt cannot
    # leave a half-written baseline pointer.
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as temporary:
        pending = Path(temporary.name)
    try:
        if path.suffix == '.gz':
            with gzip.open(pending, 'wt', encoding='utf-8') as stream:
                json.dump(data, stream, separators=(',', ':'))
        else:
            pending.write_text(json.dumps(data, indent=2) + '\n', encoding='utf-8')
        pending.replace(path)
    finally:
        pending.unlink(missing_ok=True)


def write_inventory(path, sha, verdict, cases, complete):
    write_json(path, dict(schema=1, sha=sha, verdict=verdict, complete=complete, cases=rows(cases)))


def read_inventory(path):
    with gzip.open(path, 'rt', encoding='utf-8') as stream:
        evidence = json.load(stream)
    if evidence['schema'] != 1 or not SHA.fullmatch(evidence['sha']):
        raise ValueError(f'Invalid smoke inventory identity: {path}')
    return evidence


def git(root, *args):
    return subprocess.check_output(['git', '-C', str(root), *args], text=True).strip()


def validate_checkout(checkout, state):
    if (checkout == ROOT or not (checkout / '.git').is_file()
            or git(checkout, 'rev-parse', '--path-format=absolute', '--git-common-dir')
            != git(ROOT, 'rev-parse', '--path-format=absolute', '--git-common-dir')
            or git(checkout, 'rev-parse', '--abbrev-ref', 'HEAD') != 'HEAD'):
        raise ValueError('Use a dedicated detached linked worktree of this repository')
    if state.is_relative_to(checkout):
        raise ValueError('Put the daily state directory outside the smoke worktree')
    if git(checkout, 'status', '--porcelain', '--untracked-files=normal'):
        raise ValueError('The daily smoke worktree must be clean')


@contextmanager
def daily_lock(path):
    import fcntl

    with path.open('a') as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError as error:
            raise ValueError(f'Another daily smoke holds {path}') from error
        yield lock.fileno()


def compare_daily(previous, current, checkout):
    before, after = previous['sha'], current['sha']
    if subprocess.run(['git', 'merge-base', '--is-ancestor', before, after],
                      cwd=checkout).returncode:
        return dict(status='NON_LINEAR_HISTORY', previous_sha=before)
    commit_range = f'{before}..{after}'
    changes = compare_cases(previous['cases'], current['cases'])
    status = ('NEW_FAILURES' if changes['new_failures'] else 'STILL_FAILING' if changes['still_failing']
              else 'NO_NEW_FAILURES')
    return dict(status=status, previous_sha=before, range=commit_range,
                develop_commits=git(checkout, 'log', '--first-parent', '--format=%H %s',
                                    commit_range).splitlines(),
                **changes)


def finish_attempt(state, attempt, sha, exit_code, interrupted, checkout):
    latest = state / 'latest-complete.json'
    record = dict(sha=sha, verdict='VERDICT INCOMPLETE: no valid case inventory',
                  runner_exit=exit_code, status='INCOMPLETE')
    try:
        evidence = read_inventory(attempt / 'cases.json.gz')
        if evidence['sha'] != sha:
            raise ValueError('Case inventory SHA differs from the pinned develop tip')
        record['verdict'] = evidence['verdict']
        if evidence['complete'] and exit_code in (0, 1) and not interrupted:
            if latest.exists():
                previous_name = json.loads(latest.read_text(encoding='utf-8'))['attempt']
                if not re.fullmatch(r'daily-\d{8}T\d{6}Z-[a-z0-9_]+', previous_name):
                    raise ValueError('Invalid daily baseline pointer')
                previous = read_inventory(state / previous_name / 'cases.json.gz')
                if not previous['complete']:
                    raise ValueError('Daily baseline inventory is incomplete')
                record.update(compare_daily(previous, evidence, checkout))
            else:
                record['status'] = 'BASELINE_RECORDED'
    except (OSError, ValueError, KeyError, TypeError, EOFError, subprocess.CalledProcessError) as error:
        record['reason'] = str(error)
    write_json(attempt / 'result.json', record)
    if record['status'] in ('BASELINE_RECORDED', 'NEW_FAILURES', 'STILL_FAILING', 'NO_NEW_FAILURES'):
        write_json(latest, {'attempt': attempt.name})
    print(record['verdict'], flush=True)
    print(f"DAILY SMOKE {record['status']}: head={sha} range={record.get('range', '-')} "
          f"new failure entries={len(record.get('new_failures', []))}, "
          f"still failing entries={len(record.get('still_failing', []))}; {attempt / 'result.json'}", flush=True)
    if interrupted:
        return 130
    if record['status'] == 'BASELINE_RECORDED':
        return exit_code
    return int(record['status'] != 'NO_NEW_FAILURES')


def run_daily(checkout, state, rom_directory, max_minutes):
    from maven_queue import handle_termination, inherited_slot, machine_lease_fd

    if machine_lease_fd() is None:
        raise ValueError('Launch daily smoke through agent-run')
    validate_checkout(checkout, state)
    state.mkdir(parents=True, exist_ok=True)
    metadata = Path(git(checkout, 'rev-parse', '--absolute-git-dir'))
    with daily_lock(state / 'daily.lock') as state_fd, daily_lock(metadata / 'daily-smoke.lock') as checkout_fd:
        validate_checkout(checkout, state)
        subprocess.run(['git', 'fetch', 'origin', 'refs/heads/develop:refs/remotes/origin/develop'],
                       cwd=checkout, check=True)
        sha = git(checkout, 'rev-parse', '--verify', 'refs/remotes/origin/develop^{commit}')
        subprocess.run(['git', 'switch', '--detach', sha], cwd=checkout, check=True)
        timestamp = datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ')
        attempt = Path(tempfile.mkdtemp(prefix=f'daily-{timestamp}-', dir=state))
        write_json(attempt / 'attempt.json', {'sha': sha, 'started': timestamp})
        command = [sys.executable, 'tools/testing/run_categories.py', '--category', 'all',
                   '--workers', '2', '--headless-gl', 'surfaceless-egl', '--max-minutes', str(max_minutes),
                   '--daily-evidence', str(attempt / 'cases.json.gz'), '--run']
        if rom_directory is not None:
            command += ['--rom-directory', str(rom_directory)]
        log_path = attempt / 'runner.log'
        print(f'Daily smoke at {sha}; runner output: {log_path}', flush=True)
        interrupted = False
        with log_path.open('w', encoding='utf-8') as log, handle_termination():
            with subprocess.Popen(command, cwd=checkout, stdout=log, stderr=subprocess.STDOUT,
                                  **inherited_slot(None, (state_fd, checkout_fd))) as process:
                try:
                    exit_code = process.wait()
                except KeyboardInterrupt:
                    interrupted = True
                    process.terminate()
                    exit_code = process.wait()
        return finish_attempt(state, attempt, sha, exit_code, interrupted, checkout)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--worktree', type=Path, required=True, help='dedicated detached checkout')
    parser.add_argument('--state-dir', type=Path, required=True, help='daily records outside that checkout')
    parser.add_argument('--rom-directory', type=Path, help='extra directory for verified local media')
    parser.add_argument('--max-minutes', type=int, default=180, help='Maven execution limit, excluding queue wait')
    args = parser.parse_args(argv)
    if args.max_minutes < 1:
        parser.error('--max-minutes must be positive')
    try:
        return run_daily(args.worktree.resolve(), args.state_dir.resolve(),
                         args.rom_directory.resolve() if args.rom_directory else None, args.max_minutes)
    except (OSError, ValueError, KeyError, subprocess.CalledProcessError) as error:
        print(f'Daily smoke incomplete: {error}', file=sys.stderr)
        return 2


if __name__ == '__main__':
    sys.exit(main())
