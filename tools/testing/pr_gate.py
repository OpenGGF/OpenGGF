#!/usr/bin/env python3
"""Local PR gate: post bounded local-ci results to Forgejo pull requests.

Each poll lists open, non-draft PRs into develop, next or master over the REST
API, posts a cheap merge check for every one, then tests at most a bounded
number of PRs. A test run makes a throwaway merge of the head into the base
tip in a dedicated detached worktree, runs the branch-policy script and the
change-based smoke selection with guards, and posts the results. Evidence is
current only for the exact head SHA and base tip it tested; when the base
moves, it turns stale and the PR queues for one more run. Only PRs from this
repository run code; a fork head runs only after `approve` names that SHA.
"""
import argparse
from contextlib import contextmanager
from datetime import datetime, timezone
import html
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
from urllib.request import Request, urlopen

from daily_smoke import ROOT, SHA, git, write_json

REPO = 'OpenGGF/OpenGGF'
FORGEJO_API = 'https://git.openggf.com/api/v1'
BASES = ('develop', 'next', 'master')
CONTEXT = 'local-ci/'
DESCRIPTION_LIMIT = 140
AWAITING_APPROVAL = 'awaiting maintainer approval'
QUEUED = 'queued for the local PR gate'
STATES = ('pending', 'success', 'failure', 'error')
FINAL_STATES = ('success', 'failure', 'error')


def now():
    return datetime.now(timezone.utc).strftime('%Y-%m-%dT%H:%M:%SZ')


def truncate(text, limit=DESCRIPTION_LIMIT):
    text = ' '.join(str(text).split())
    return text if len(text) <= limit else text[:limit - 3].rstrip() + '...'


def status_payload(context, state, description):
    """A commit status body. Logs stay local, so no target_url is sent."""
    if state not in STATES:
        raise ValueError(f'Invalid commit status state: {state}')
    return {'state': state, 'context': CONTEXT + context, 'description': truncate(description)}


def trusted(pull, repo=REPO):
    head_repo = (pull.get('head') or {}).get('repo') or {}
    return str(head_repo.get('full_name', '')).lower() == repo.lower()


def eligible(pull):
    return (pull.get('state') == 'open' and not pull.get('draft')
            and pull['base']['ref'] in BASES)


def select_pulls(pulls, only=()):
    chosen = [pull for pull in pulls if eligible(pull) and (not only or pull['number'] in only)]
    return sorted(chosen, key=lambda pull: pull['number'])


def merge_description(clean, base_ref, base_tip, conflicts=()):
    target = f'{base_ref}@{base_tip[:10]}'
    if clean:
        return f'merges cleanly into {target}'
    if not conflicts:
        return f'conflicts with {target}'
    prefix = f'conflicts with {target}: '
    shown = []
    for index, path in enumerate(conflicts):
        more = len(conflicts) - index - 1
        suffix = f' (+{more} more)' if more else ''
        candidate = prefix + ', '.join(shown + [path]) + suffix
        if len(candidate) > DESCRIPTION_LIMIT:
            hidden = len(conflicts) - len(shown)
            return truncate(prefix + ', '.join(shown) + f' (+{hidden} more)' if shown
                            else prefix + path)
        shown.append(path)
    return prefix + ', '.join(shown)


def merge_check(checkout, base_tip, head_sha):
    """Return (clean, conflicting paths) without touching any worktree or ref."""
    result = subprocess.run(['git', 'merge-tree', '--write-tree', '--name-only', '--no-messages',
                             base_tip, head_sha], cwd=checkout, capture_output=True, text=True)
    if result.returncode not in (0, 1):
        raise ValueError(f'merge-tree failed: {result.stderr.strip()}')
    paths = list(dict.fromkeys(line for line in result.stdout.splitlines()[1:] if line))
    return result.returncode == 0, paths


VERDICT = re.compile(r'^VERDICT (?P<status>[^:]+):')
COUNT = re.compile(r'\b(tests|failures|errors|skipped)=(\d+)')


def verdict_status(output):
    """Map the runner's final VERDICT line to a commit status state and summary."""
    lines = [line for line in output.splitlines() if line.startswith('VERDICT ')]
    if not lines:
        return 'error', 'no VERDICT line; validation incomplete', None
    line = lines[-1]
    status = VERDICT.match(line).group('status').strip()
    counts = dict(COUNT.findall(line))
    state = {'PASSED': 'success', 'BOUNDED': 'success', 'FAILED': 'failure',
             'NO LOCAL JAVA TESTS SELECTED': 'success'}.get(status, 'error')
    summary = status.lower()
    if counts:
        summary += ': ' + ' '.join(f'{key}={counts[key]}' for key in
                                   ('tests', 'failures', 'errors', 'skipped') if key in counts)
    stopped = re.search(r'; stopped: ([^;]+)', line)
    if stopped:
        summary += '; stopped: ' + stopped.group(1).strip()
    if 'budget deferred=' in line:
        summary += '; ' + re.search(r'budget deferred=\d+ classes', line).group(0)
    return state, summary, line


# Candidate order within one poll: explicit reruns, then interrupted runs, then
# heads with no evidence, then evidence made stale by a moved base. Ties go to
# the PR updated longest ago, then the lower PR number.
REASON_PRIORITY = {'rerun requested': 0, 'interrupted run': 1, 'new head': 2, 'base moved': 3}


def tested_target(base_ref, entry):
    return f"{base_ref}@{entry['base_tip'][:10]}" if entry.get('base_tip') else base_ref


def evidence_current(entry, head, base_tip):
    """Policy/test evidence counts only for the exact head and base tip it tested."""
    return (entry.get('head_sha') == head and entry.get('base_tip') == base_tip
            and entry.get('state') in FINAL_STATES)


def stale_description(base_ref, entry):
    return f'stale: tested against {tested_target(base_ref, entry)}; queued'


def tests_reason(pull, result, base_tip, approved_sha, rerun, is_trusted):
    """Why this PR needs a test run now, or None. Evidence is keyed on head SHA and base tip."""
    head = pull['head']['sha']
    if not is_trusted and approved_sha != head:
        return None
    if rerun:
        return 'rerun requested'
    tests = (result or {}).get('tests') or {}
    if tests.get('head_sha') == head and tests.get('state') == 'running':
        return 'interrupted run'
    if tests.get('head_sha') != head or tests.get('state') not in FINAL_STATES:
        return 'new head'
    if tests.get('base_tip') != base_tip:
        return 'base moved'
    return None


class State:
    """Per-PR records under a state directory outside the repository."""

    def __init__(self, directory):
        self.directory = directory
        for name in ('results', 'approvals', 'reruns', 'logs'):
            (directory / name).mkdir(parents=True, exist_ok=True)

    def _read(self, path):
        try:
            return json.loads(path.read_text(encoding='utf-8'))
        except FileNotFoundError:
            return None

    def result(self, number):
        return self._read(self.directory / 'results' / f'{number}.json') or {}

    def save(self, number, data):
        write_json(self.directory / 'results' / f'{number}.json', data)

    def approval(self, number):
        record = self._read(self.directory / 'approvals' / f'{number}.json')
        return record and record.get('head_sha')

    def approve(self, number, sha):
        if not SHA.fullmatch(sha):
            raise ValueError('approve needs the full 40-character head SHA')
        write_json(self.directory / 'approvals' / f'{number}.json',
                   {'number': number, 'head_sha': sha, 'approved': now()})

    def rerun_requested(self, number):
        return (self.directory / 'reruns' / str(number)).exists()

    def request_rerun(self, number):
        (self.directory / 'reruns' / str(number)).write_text(now() + '\n', encoding='utf-8')

    def clear_rerun(self, number):
        (self.directory / 'reruns' / str(number)).unlink(missing_ok=True)


@contextmanager
def gate_lock(path):
    """Hold an exclusive lock, or yield None at once when another poll has it."""
    import fcntl

    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('a') as stream:
        try:
            fcntl.flock(stream, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            yield None
            return
        yield stream.fileno()


class Forgejo:
    """Read pull requests and publish statuses through Forgejo's REST API."""

    def __init__(self, repo, dry_run=False, token=None, open_url=urlopen):
        self.repo = repo
        self.dry_run = dry_run
        self.token = token
        self.open_url = open_url
        self.posted = []

    def api(self, path, payload=None):
        headers = {'Accept': 'application/json', 'User-Agent': 'OpenGGF-PR-Gate/1.0'}
        if self.token:
            headers['Authorization'] = f'token {self.token}'
        body = None
        if payload is not None:
            headers['Content-Type'] = 'application/json'
            body = json.dumps(payload).encode()
        request = Request(f'{FORGEJO_API}/repos/{self.repo}/{path}', body, headers)
        with self.open_url(request, timeout=30) as response:
            return json.load(response)

    def open_pulls(self):
        pulls, page = [], 1
        while True:
            batch = self.api(f'pulls?state=open&limit=50&page={page}')
            if not batch:
                return pulls
            pulls.extend(batch)
            page += 1

    def post(self, sha, payload):
        self.posted.append((sha, payload))
        print(f"{'[dry-run] ' if self.dry_run else ''}{payload['context']} {payload['state']} "
              f"{sha[:12]}: {payload['description']}", flush=True)
        if not self.dry_run:
            self.api(f'statuses/{sha}', payload=payload)


def post_once(forgejo, result, sha, payload):
    """Post a status only when it differs from what this gate last posted for the SHA."""
    posted = result.setdefault('posted', {})
    record = [sha, payload['state'], payload['description']]
    if posted.get(payload['context']) == record:
        return False
    forgejo.post(sha, payload)
    if not forgejo.dry_run:
        posted[payload['context']] = record
    return True


def validate_checkout(checkout, state_dir):
    if (checkout == ROOT or not (checkout / '.git').is_file()
            or git(checkout, 'rev-parse', '--path-format=absolute', '--git-common-dir')
            != git(ROOT, 'rev-parse', '--path-format=absolute', '--git-common-dir')
            or git(checkout, 'rev-parse', '--abbrev-ref', 'HEAD') != 'HEAD'):
        raise ValueError('Use a dedicated detached linked worktree of this repository')
    if state_dir.is_relative_to(checkout) or state_dir.is_relative_to(ROOT):
        raise ValueError('Put the PR gate state directory outside the repository')


def reset_checkout(checkout, keep_build=False):
    """Discard the throwaway merge. Ignored files (ROM links, config) stay."""
    subprocess.run(['git', 'merge', '--abort'], cwd=checkout, capture_output=True)
    subprocess.run(['git', 'reset', '--hard', '-q'], cwd=checkout, check=True)
    subprocess.run(['git', 'clean', '-fdq'], cwd=checkout, check=True)
    if not keep_build:
        # Another head's stale classes must not survive into this build.
        shutil.rmtree(checkout / 'target', ignore_errors=True)


def fetch(checkout, base_refs, numbers):
    specs = [f'refs/heads/{ref}:refs/remotes/origin/{ref}' for ref in sorted(base_refs)]
    specs += [f'refs/pull/{number}/head' for number in numbers]
    if specs:
        subprocess.run(['git', 'fetch', '--quiet', '--no-tags', 'origin', *specs], cwd=checkout, check=True)


def has_commit(checkout, sha):
    return subprocess.run(['git', 'cat-file', '-e', f'{sha}^{{commit}}'], cwd=checkout,
                          capture_output=True).returncode == 0


def run_logged(command, checkout, log, fds):
    from maven_queue import handle_termination

    log.write(f'$ {" ".join(command)}\n')
    log.flush()
    with handle_termination():
        with subprocess.Popen(command, cwd=checkout, stdout=log, stderr=subprocess.STDOUT,
                              pass_fds=fds) as process:
            try:
                return process.wait()
            except KeyboardInterrupt:
                process.terminate()
                process.wait()
                raise


def last_line(text):
    lines = [line.strip() for line in text.splitlines() if line.strip()]
    return lines[-1] if lines else ''


def run_pull(forgejo, state, checkout, pull, base_tip, fds, headless_gl):
    """Throwaway merge, then branch policy and change-based smoke with guards."""
    number, head, base_ref = pull['number'], pull['head']['sha'], pull['base']['ref']
    result = state.result(number)
    stamp = datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ')
    log_path = state.directory / 'logs' / f'pr{number}-{head[:12]}-{stamp}.log'
    started = time.monotonic()
    tests = dict(state='running', head_sha=head, base_tip=base_tip, started=now(), log=str(log_path))
    result.update(tests=tests, policy=dict(state='running', head_sha=head, base_tip=base_tip))
    target = f'{base_ref}@{base_tip[:10]}'
    post_once(forgejo, result, head, status_payload('policy', 'pending', f'checking branch policy against {target}'))
    post_once(forgejo, result, head, status_payload('tests', 'pending',
                                                   f'running change-based smoke + guards on merge with {target}'))
    state.save(number, result)
    state.clear_rerun(number)
    print(f'PR #{number} {head[:12]} into {target}; log {log_path}', flush=True)
    with log_path.open('w', encoding='utf-8') as log:
        reset_checkout(checkout)
        subprocess.run(['git', 'switch', '--quiet', '--detach', base_tip], cwd=checkout, check=True,
                       stdout=log, stderr=subprocess.STDOUT)
        merge = subprocess.run(['git', '-c', 'user.name=OpenGGF PR gate', '-c', 'user.email=pr-gate@localhost',
                                'merge', '--quiet', '--no-ff', '--no-commit', head], cwd=checkout,
                               stdout=log, stderr=subprocess.STDOUT)
        if merge.returncode:
            for context in ('policy', 'tests'):
                result[context].update(state='error', description=f'throwaway merge into {target} failed')
        else:
            log.write('\n== Branch policy ==\n')
            policy_start = log.tell()
            code = run_logged(['bash', '.githooks/validate-policy.sh', 'ci-pr', base_tip, head, base_ref,
                               pull['head']['ref']], checkout, log, fds)
            log.flush()
            policy_text = log_path.read_text(encoding='utf-8', errors='replace')[policy_start:]
            result['policy'].update(state='success' if code == 0 else 'failure',
                                    description=f'branch policy passed against {target}' if code == 0
                                    else 'policy: ' + last_line(policy_text).removeprefix('policy: '))
            log.write('\n== Change-based smoke with guards ==\n')
            tests_start = log.tell()
            command = [sys.executable, 'tools/testing/run_categories.py', '--base', base_tip, '--guards',
                       '--workers', '2', '--run']
            if headless_gl:
                command[-1:-1] = ['--headless-gl', headless_gl]
            run_logged(command, checkout, log, fds)
            log.flush()
            state_name, summary, line = verdict_status(
                log_path.read_text(encoding='utf-8', errors='replace')[tests_start:])
            result['tests'].update(state=state_name, description=f'{target}: {summary}', verdict=line)
    seconds = round(time.monotonic() - started)
    result['tests'].update(finished=now(), seconds=seconds)
    for context in ('policy', 'tests'):
        post_once(forgejo, result, head, status_payload(context, result[context]['state'],
                                                       result[context]['description']))
    state.save(number, result)
    # Retained runner diagnostics stay in target/ until the next run starts.
    reset_checkout(checkout, keep_build=True)
    print(f"PR #{number}: policy {result['policy']['state']}, tests {result['tests']['state']} "
          f"({seconds}s)", flush=True)
    if result['tests'].get('verdict'):
        print(result['tests']['verdict'], flush=True)
    return result


def report_row(pull, result, approved_sha, is_trusted, base_tip=None):
    head, base_ref = pull['head']['sha'], pull['base']['ref']
    base_tip = base_tip or (result.get('merge') or {}).get('base_tip')

    def current(context):
        entry = result.get(context) or {}
        if entry.get('head_sha') != head:
            return {'state': 'not run' if context != 'merge' else 'unknown'}
        if context == 'merge':
            if entry.get('base_tip') != base_tip:
                return {'state': 'unknown'}
        elif entry.get('state') in FINAL_STATES and not evidence_current(entry, head, base_tip):
            return {'state': 'stale', 'description': stale_description(base_ref, entry)}
        return {key: entry[key] for key in ('state', 'description') if key in entry}

    tests = result.get('tests') or {}
    tested = tests.get('head_sha') == head and tests.get('base_tip')
    return {
        'number': pull['number'], 'title': pull['title'], 'branch': pull['head']['ref'],
        'base': pull['base']['ref'], 'head_sha': head, 'trusted': is_trusted,
        'approved': is_trusted or approved_sha == head,
        'merge': current('merge'), 'policy': current('policy'), 'tests': current('tests'),
        'run_seconds': tests.get('seconds') if tests.get('head_sha') == head else None,
        'log': tests.get('log') if tests.get('head_sha') == head else None,
        'base_tip': base_tip,
        'tested_base': tested_target(base_ref, tests) if tested else None,
        'evidence_current': bool(tested) and evidence_current(tests, head, base_tip),
    }


def duration(seconds):
    return '' if seconds is None else f'{seconds // 60}m {seconds % 60:02d}s'


def write_reports(directory, rows):
    data = {'generated': now(), 'prs': rows}
    write_json(directory / 'status.json', data)

    def cell(entry):
        state = entry.get('state', '')
        title = html.escape(entry.get('description', ''), quote=True)
        return f'<td class="{html.escape(state.replace(" ", "-"))}" title="{title}">{html.escape(state)}</td>'

    body = '\n'.join(
        f"<tr><td>#{row['number']}</td><td>{html.escape(row['title'])}</td>"
        f"<td>{html.escape(row['branch'])} &rarr; {html.escape(row['base'])}"
        f"{'' if row['trusted'] else ' (fork)'}</td><td><code>{row['head_sha'][:12]}</code></td>"
        f"{cell(row['merge'])}{cell(row['policy'])}{cell(row['tests'])}"
        f"<td><code>{html.escape(row.get('tested_base') or '')}</code></td>"
        f"<td>{duration(row['run_seconds'])}</td>"
        f"<td><code>{html.escape(row['log'] or '')}</code></td></tr>"
        for row in rows)
    page = f"""<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>Local PR gate</title>
<style>
:root {{ --bg: #fff; --fg: #1d1d1f; --line: #ddd; --ok: #1a7f37; --bad: #cf222e; --wait: #9a6700; }}
@media (prefers-color-scheme: dark) {{ :root {{ --bg: #111; --fg: #eee; --line: #333; --ok: #3fb950; --bad: #f85149; --wait: #d29922; }} }}
body {{ background: var(--bg); color: var(--fg); font: 14px system-ui, sans-serif; margin: 16px; }}
table {{ border-collapse: collapse; width: 100%; }}
th, td {{ border-bottom: 1px solid var(--line); padding: 6px 8px; text-align: left; vertical-align: top; }}
.success {{ color: var(--ok); }} .failure, .error {{ color: var(--bad); }} .pending, .running, .stale, .queued {{ color: var(--wait); }}
</style></head><body>
<h1>Local PR gate</h1>
<p>Generated {html.escape(data['generated'])}. Hover a state for its status description.</p>
<table><thead><tr><th>PR</th><th>Title</th><th>Branch</th><th>Head</th><th>Merge</th><th>Policy</th>
<th>Tests</th><th>Tested base</th><th>Run time</th><th>Log</th></tr></thead>
<tbody>
{body}
</tbody></table></body></html>
"""
    (directory / 'index.html').write_text(page, encoding='utf-8')


def poll(forgejo, state, checkout, *, max_runs=1, only=(), headless_gl='surfaceless-egl'):
    """One bounded pass: merge statuses for every PR, then at most max_runs test runs."""
    validate_checkout(checkout, state.directory)
    metadata = Path(git(checkout, 'rev-parse', '--absolute-git-dir'))
    with gate_lock(state.directory / 'pr-gate.lock') as state_fd, \
            gate_lock(metadata / 'pr-gate.lock') as checkout_fd:
        if state_fd is None or checkout_fd is None:
            print('Another PR gate poll holds the lock; exiting.', flush=True)
            return 0
        listed = select_pulls(forgejo.open_pulls())
        pulls = [pull for pull in listed if not only or pull['number'] in only]
        if only and not pulls:
            raise ValueError(f'No open, non-draft PR into {"/".join(BASES)} matches {sorted(only)}')
        fetch(checkout, {pull['base']['ref'] for pull in pulls}, [pull['number'] for pull in pulls])
        tips = {ref: git(checkout, 'rev-parse', '--verify', f'refs/remotes/origin/{ref}^{{commit}}')
                for ref in {pull['base']['ref'] for pull in pulls}}
        candidates, waiting = [], {}
        for pull in pulls:
            number, head, base_ref = pull['number'], pull['head']['sha'], pull['base']['ref']
            result = state.result(number)
            result.update(number=number, title=pull['title'], branch=pull['head']['ref'], base=base_ref)
            is_trusted = trusted(pull, forgejo.repo)
            if not has_commit(checkout, head):
                print(f'PR #{number}: head {head[:12]} not fetched yet; skipped this poll', flush=True)
                continue
            clean, conflicts = merge_check(checkout, tips[base_ref], head)
            description = merge_description(clean, base_ref, tips[base_ref], conflicts)
            result['merge'] = dict(state='success' if clean else 'failure', description=description,
                                   head_sha=head, base_tip=tips[base_ref], checked=now())
            post_once(forgejo, result, head, status_payload('merge', result['merge']['state'], description))
            reason = tests_reason(pull, result, tips[base_ref], state.approval(number),
                                  state.rerun_requested(number), is_trusted)
            tests = result.get('tests') or {}
            if not is_trusted and state.approval(number) != head:
                if tests.get('head_sha') != head:
                    result['tests'] = dict(state='pending', head_sha=head, description=AWAITING_APPROVAL)
                post_once(forgejo, result, head, status_payload('tests', 'pending', AWAITING_APPROVAL))
            elif reason and not clean:
                if tests.get('head_sha') != head or tests.get('state') == 'running':
                    result['tests'] = dict(state='queued', head_sha=head,
                                           description=f'not run: resolve conflicts with {base_ref}')
                post_once(forgejo, result, head, status_payload('tests', 'pending', result['tests']['description']))
            elif reason:
                candidates.append((REASON_PRIORITY[reason], pull.get('updated_at', ''), number))
                if tests.get('head_sha') != head:
                    result['tests'] = dict(state='queued', head_sha=head, description=QUEUED)
                if reason == 'base moved':
                    # Old evidence stays on record for the dashboard, but no longer counts.
                    waiting[number] = stale_description(base_ref, tests)
            if not forgejo.dry_run:
                state.save(number, result)
        by_number = {pull['number']: pull for pull in pulls}
        selected = [number for _, _, number in sorted(candidates)[:max_runs]]
        for _, _, number in sorted(candidates)[max_runs:]:
            # Waiting heads show a pending check until a later poll reaches them.
            result, head = state.result(number), by_number[number]['head']['sha']
            for context in ('policy', 'tests'):
                post_once(forgejo, result, head,
                          status_payload(context, 'pending', waiting.get(number, QUEUED)))
            if not forgejo.dry_run:
                state.save(number, result)
        for number in selected:
            pull = by_number[number]
            if forgejo.dry_run:
                print(f"[dry-run] would test PR #{number} {pull['head']['sha'][:12]} against "
                      f"{pull['base']['ref']}@{tips[pull['base']['ref']][:10]}", flush=True)
                continue
            run_pull(forgejo, state, checkout, pull, tips[pull['base']['ref']],
                     (state_fd, checkout_fd), headless_gl)
        if not forgejo.dry_run:
            write_reports(state.directory, [
                report_row(pull, state.result(pull['number']), state.approval(pull['number']),
                           trusted(pull, forgejo.repo), tips.get(pull['base']['ref'])) for pull in listed])
        return 0


def print_status(directory):
    path = directory / 'status.json'
    if not path.exists():
        print(f'No status yet in {directory}; run a poll first.')
        return 0
    data = json.loads(path.read_text(encoding='utf-8'))
    print(f"Local PR gate status, generated {data['generated']}")
    for row in data['prs']:
        print(f"#{row['number']:<5} {row['head_sha'][:12]} {row['base']:8} merge={row['merge']['state']:8} "
              f"policy={row['policy']['state']:8} tests={row['tests']['state']:8} "
              f"tested={row.get('tested_base') or '-':20} "
              f"{duration(row['run_seconds']):>8}  {row['title']}")
        if row['tests'].get('description'):
            print(f"       tests: {row['tests']['description']}")
    print(f"Report: {directory / 'index.html'}")
    return 0


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.split('\n\n')[0])
    parser.add_argument('--state-dir', type=Path, required=True, help='logs and results, outside the repository')
    parser.add_argument('--repo', default=REPO, help='Forgejo repository (default: %(default)s)')
    parser.add_argument('--token-file', type=Path, help='Forgejo repository-write token file for poll')
    parser.add_argument('--dry-run', action='store_true', help='post nothing, run no tests, change no state')
    commands = parser.add_subparsers(dest='command', required=True)
    poll_parser = commands.add_parser('poll', help='one pass: merge statuses, then bounded test runs')
    poll_parser.add_argument('--worktree', type=Path, required=True, help='dedicated detached checkout')
    poll_parser.add_argument('--max-runs', type=int, default=1, help='PR test runs per poll (default: 1)')
    poll_parser.add_argument('--only', type=int, action='append', default=[], metavar='NUMBER',
                             help='limit statuses and runs to this PR (repeatable)')
    poll_parser.add_argument('--headless-gl', default='surfaceless-egl', choices=('surfaceless-egl', 'none'),
                             help='GL backend for the runner (default: %(default)s)')
    approve = commands.add_parser('approve', help='allow a fork PR to run code at exactly this head SHA')
    approve.add_argument('number', type=int)
    approve.add_argument('head_sha')
    rerun = commands.add_parser('rerun', help='test this PR again at the next poll')
    rerun.add_argument('number', type=int)
    commands.add_parser('status', help='print the last report')
    args = parser.parse_args(argv)
    state_dir = args.state_dir.resolve()
    try:
        if args.command == 'status':
            return print_status(state_dir)
        if args.dry_run and args.command != 'poll':
            print(f'[dry-run] would record {args.command} for PR #{args.number}')
            return 0
        state = State(state_dir)
        if args.command == 'approve':
            state.approve(args.number, args.head_sha)
            print(f'Approved PR #{args.number} at {args.head_sha}; the next poll may run it.')
            return 0
        if args.command == 'rerun':
            state.request_rerun(args.number)
            print(f'PR #{args.number} will be tested again at the next poll.')
            return 0
        if args.max_runs < 0:
            parser.error('--max-runs must not be negative')
        token = args.token_file.read_text().strip() if args.token_file else None
        if not args.dry_run and not token:
            parser.error('poll requires --token-file to post Forgejo statuses')
        return poll(Forgejo(args.repo, args.dry_run, token), state, args.worktree.resolve(),
                    max_runs=args.max_runs, only=set(args.only),
                    headless_gl=None if args.headless_gl == 'none' else args.headless_gl)
    except KeyboardInterrupt:
        print('PR gate interrupted; the run will repeat at the next poll.', file=sys.stderr)
        return 130
    except (OSError, ValueError, KeyError, subprocess.CalledProcessError) as error:
        detail = getattr(error, 'stderr', None)
        print(f'PR gate failed: {error}' + (f': {detail.strip()}' if detail else ''), file=sys.stderr)
        return 2


if __name__ == '__main__':
    sys.exit(main())
