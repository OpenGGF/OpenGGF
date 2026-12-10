"""Trust, keying, payload and lock rules for the local PR gate, with Forgejo mocked."""
from contextlib import redirect_stdout
import io
import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import pr_gate as gate

HEAD_A = 'a' * 40
HEAD_B = 'b' * 40
BASE_1 = '1' * 40
BASE_2 = '2' * 40


def pull(number, head=HEAD_A, base='develop', repo='OpenGGF/OpenGGF', draft=False, state='open'):
    return {'number': number, 'title': f'PR {number}', 'state': state, 'draft': draft,
            'updated_at': f'2026-12-0{number % 9 + 1}T00:00:00Z',
            'head': {'sha': head, 'ref': f'feature/ai-{number}',
                     'repo': None if repo is None else {'full_name': repo}},
            'base': {'ref': base, 'sha': BASE_1}}


class FakeForgejo(gate.Forgejo):
    def __init__(self, pulls, dry_run=False):
        super().__init__('OpenGGF/OpenGGF', dry_run, open_url=self.fail)
        self.pulls = pulls

    @staticmethod
    def fail(*args, **kwargs):
        raise AssertionError('no HTTP request in unit tests')

    def open_pulls(self):
        return list(self.pulls)

    def api(self, *args, payload=None):
        return None


class FilteringAndTrustTests(unittest.TestCase):
    def test_only_open_ready_prs_into_integration_branches(self):
        pulls = [pull(1), pull(2, draft=True), pull(3, base='feature/x'), pull(4, base='next'),
                 pull(5, base='master'), pull(6, state='closed')]
        self.assertEqual([1, 4, 5], [p['number'] for p in gate.select_pulls(pulls)])
        self.assertEqual([4], [p['number'] for p in gate.select_pulls(pulls, {4, 2})])

    def test_only_same_repository_heads_are_trusted(self):
        self.assertTrue(gate.trusted(pull(1)))
        self.assertTrue(gate.trusted(pull(1, repo='openggf/OpenGGF')))
        self.assertFalse(gate.trusted(pull(1, repo='someone/OpenGGF')))
        self.assertFalse(gate.trusted(pull(1, repo=None)))

    def test_fork_runs_only_for_the_approved_head(self):
        fork = pull(9, repo='someone/OpenGGF')
        self.assertIsNone(gate.tests_reason(fork, {}, BASE_1, None, False, False))
        self.assertIsNone(gate.tests_reason(fork, {}, BASE_1, HEAD_B, False, False))
        self.assertIsNone(gate.tests_reason(fork, {}, BASE_1, None, True, False), 'rerun cannot bypass approval')
        self.assertEqual('new head', gate.tests_reason(fork, {}, BASE_1, HEAD_A, False, False))
        done = {'tests': {'head_sha': HEAD_A, 'base_tip': BASE_1, 'state': 'success'}}
        self.assertEqual('base moved', gate.tests_reason(fork, done, BASE_2, HEAD_A, False, False),
                         'approval stays keyed on the head, not the base')


class KeyingTests(unittest.TestCase):
    def test_evidence_is_keyed_on_head_sha_and_base_tip(self):
        done = {'tests': {'head_sha': HEAD_A, 'base_tip': BASE_1, 'state': 'success'}}
        self.assertIsNone(gate.tests_reason(pull(1), done, BASE_1, None, False, True))
        self.assertEqual('base moved', gate.tests_reason(pull(1), done, BASE_2, None, False, True))
        self.assertEqual('new head', gate.tests_reason(pull(1, head=HEAD_B), done, BASE_1, None, False, True))
        self.assertEqual('rerun requested', gate.tests_reason(pull(1), done, BASE_1, None, True, True))
        running = {'tests': {'head_sha': HEAD_A, 'state': 'running'}}
        self.assertEqual('interrupted run', gate.tests_reason(pull(1), running, BASE_1, None, False, True))

    def test_approvals_and_reruns_are_recorded_per_pr(self):
        with TemporaryDirectory() as temporary:
            state = gate.State(Path(temporary))
            with self.assertRaisesRegex(ValueError, '40-character'):
                state.approve(7, 'abc123')
            state.approve(7, HEAD_A)
            self.assertEqual(HEAD_A, state.approval(7))
            self.assertIsNone(state.approval(8))
            state.request_rerun(7)
            self.assertTrue(state.rerun_requested(7))
            state.clear_rerun(7)
            self.assertFalse(state.rerun_requested(7))


class PayloadTests(unittest.TestCase):
    def test_payload_is_bounded_and_has_no_target_url(self):
        payload = gate.status_payload('tests', 'success', 'x' * 500)
        self.assertEqual({'state', 'context', 'description'}, set(payload))
        self.assertEqual('local-ci/tests', payload['context'])
        self.assertLessEqual(len(payload['description']), 140)
        with self.assertRaises(ValueError):
            gate.status_payload('tests', 'passed', 'x')

    def test_merge_description_names_conflicts_within_the_limit(self):
        self.assertEqual('merges cleanly into develop@1111111111',
                         gate.merge_description(True, 'develop', BASE_1))
        short = gate.merge_description(False, 'develop', BASE_1, ['a.java', 'b.md'])
        self.assertEqual('conflicts with develop@1111111111: a.java, b.md', short)
        paths = [f'src/main/java/com/openggf/some/deep/package/File{i}.java' for i in range(10)]
        long = gate.merge_description(False, 'next', BASE_1, paths)
        self.assertLessEqual(len(long), 140)
        self.assertIn('File0.java', long)
        self.assertRegex(long, r'\(\+\d+ more\)$')

    def test_verdict_maps_to_status_state(self):
        line = ('VERDICT PASSED: head=abc source=def change-based 3/900 candidate classes; ordinary 1/1 '
                'batches; tests=42 failures=0 errors=0 skipped=2 (allowed=2 unexplained=0); x')
        self.assertEqual(('success', 'passed: tests=42 failures=0 errors=0 skipped=2', line),
                         gate.verdict_status('noise\n' + line + '\nRunner wall time: 1s\n'))
        self.assertEqual('failure', gate.verdict_status('VERDICT FAILED: tests=1 failures=1')[0])
        incomplete = gate.verdict_status('VERDICT INCOMPLETE: head=x; tests=3 failures=0 errors=0 skipped=0 '
                                         '(allowed=0 unexplained=0); stopped: wall budget exhausted; '
                                         'budget deferred=9 classes; bounded')
        self.assertEqual(('error', 'incomplete: tests=3 failures=0 errors=0 skipped=0; stopped: wall budget '
                                   'exhausted; budget deferred=9 classes'), incomplete[:2])
        self.assertEqual('error', gate.verdict_status('Category validation failed: boom')[0])
        bounded = gate.verdict_status('VERDICT BOUNDED: tests=5 failures=0; budget deferred=4 classes; y')
        self.assertEqual(('success', 'bounded: tests=5 failures=0; budget deferred=4 classes'), bounded[:2])

    def test_post_sends_payload_through_rest_statuses(self):
        calls = []

        def open_url(request, timeout):
            calls.append(request)
            return io.BytesIO(b'{}')

        forgejo = gate.Forgejo(gate.REPO, token='test-token', open_url=open_url)
        with redirect_stdout(io.StringIO()):
            forgejo.post(HEAD_A, gate.status_payload('merge', 'success', 'ok'))
        request, = calls
        self.assertEqual('POST', request.get_method())
        self.assertEqual(f'{gate.FORGEJO_API}/repos/{gate.REPO}/statuses/{HEAD_A}', request.full_url)
        self.assertEqual('token test-token', request.get_header('Authorization'))
        self.assertEqual({'state': 'success', 'context': 'local-ci/merge', 'description': 'ok'},
                         json.loads(request.data))

    def test_pull_listing_reads_past_a_server_capped_page(self):
        forgejo = gate.Forgejo(gate.REPO)
        with patch.object(forgejo, 'api', side_effect=[[pull(1)], [pull(2)], []]) as api:
            self.assertEqual([1, 2], [p['number'] for p in forgejo.open_pulls()])
        self.assertEqual('pulls?state=open&limit=50&page=3', api.call_args.args[0])

    def test_dry_run_posts_nothing(self):
        forgejo = gate.Forgejo('OpenGGF/OpenGGF', dry_run=True, open_url=FakeForgejo.fail)
        with redirect_stdout(io.StringIO()):
            forgejo.post(HEAD_A, gate.status_payload('merge', 'success', 'ok'))


class MergeCheckTests(unittest.TestCase):
    def test_merge_tree_reports_conflicting_paths_without_touching_the_checkout(self):
        with TemporaryDirectory() as temporary:
            root = Path(temporary)

            def run(*args):
                return subprocess.run(['git', '-c', 'user.name=Test', '-c', 'user.email=t@example.test',
                                       *args], cwd=root, check=True, capture_output=True,
                                      text=True).stdout.strip()

            run('init', '-q', '-b', 'develop')
            (root / 'a.txt').write_text('base\n')
            run('add', 'a.txt')
            run('commit', '-q', '-m', 'base')
            base = run('rev-parse', 'HEAD')
            (root / 'a.txt').write_text('develop\n')
            run('commit', '-q', '-am', 'develop')
            tip = run('rev-parse', 'HEAD')
            run('switch', '-q', '-c', 'feature', base)
            (root / 'b.txt').write_text('new\n')
            run('add', 'b.txt')
            run('commit', '-q', '-m', 'clean')
            clean = run('rev-parse', 'HEAD')
            (root / 'a.txt').write_text('feature\n')
            run('commit', '-q', '-am', 'conflict')
            conflicting = run('rev-parse', 'HEAD')
            self.assertEqual((True, []), gate.merge_check(root, tip, clean))
            self.assertEqual((False, ['a.txt']), gate.merge_check(root, tip, conflicting))
            self.assertEqual('', run('status', '--porcelain'))


class LockTests(unittest.TestCase):
    def test_overlapping_holder_gets_none_immediately(self):
        with TemporaryDirectory() as temporary:
            path = Path(temporary) / 'gate.lock'
            with gate.gate_lock(path) as first:
                self.assertIsNotNone(first)
                with gate.gate_lock(path) as second:
                    self.assertIsNone(second)
            with gate.gate_lock(path) as again:
                self.assertIsNotNone(again)


class PollTests(unittest.TestCase):
    def setUp(self):
        temporary = TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.state = gate.State(self.root / 'state')
        self.tip = {'develop': BASE_1}
        self.conflicts = {}
        self.runs = []

        def run_pull(forgejo, state, checkout, pr, base_tip, fds, headless_gl):
            self.runs.append((pr['number'], pr['head']['sha'], base_tip))
            state.clear_rerun(pr['number'])
            result = state.result(pr['number'])
            target = f"{pr['base']['ref']}@{base_tip[:10]}"
            result['policy'] = dict(state='success', head_sha=pr['head']['sha'], base_tip=base_tip,
                                    description=f'branch policy passed against {target}')
            result['tests'] = dict(state='success', head_sha=pr['head']['sha'], base_tip=base_tip,
                                   description=f'{target}: passed', seconds=61, log='x.log')
            for context in ('policy', 'tests'):
                gate.post_once(forgejo, result, pr['head']['sha'],
                               gate.status_payload(context, 'success', result[context]['description']))
            state.save(pr['number'], result)

        def git(checkout, *args):
            if args[0] == 'rev-parse' and args[1] == '--verify':
                return self.tip[args[2].split('/')[3].split('^')[0]]
            return str(self.root / 'metadata')

        for target, replacement in (
                ('validate_checkout', lambda *a: None), ('fetch', lambda *a: None),
                ('has_commit', lambda *a: True), ('git', git), ('run_pull', run_pull),
                ('merge_check', lambda checkout, base, head: (head not in self.conflicts,
                                                              self.conflicts.get(head, [])))):
            patcher = patch.object(gate, target, replacement)
            patcher.start()
            self.addCleanup(patcher.stop)
        (self.root / 'metadata').mkdir()

    def poll(self, pulls, **options):
        return [(sha, p['context'], p['state']) for sha, p in self.poll_payloads(pulls, **options)]

    def poll_payloads(self, pulls, **options):
        forgejo = FakeForgejo(pulls, options.pop('dry_run', False))
        with redirect_stdout(io.StringIO()):
            gate.poll(forgejo, self.state, self.root / 'checkout', **options)
        return forgejo.posted

    def report(self):
        rows = json.loads((self.state.directory / 'status.json').read_text())['prs']
        return {row['number']: row for row in rows}

    def test_fork_gets_merge_check_and_awaiting_approval_until_approved(self):
        fork = pull(3, repo='someone/OpenGGF')
        posted = self.poll([fork])
        self.assertEqual([(HEAD_A, 'local-ci/merge', 'success'), (HEAD_A, 'local-ci/tests', 'pending')], posted)
        self.assertEqual(gate.AWAITING_APPROVAL, self.state.result(3)['tests']['description'])
        self.assertEqual([], self.runs)
        self.assertEqual([], self.poll([fork]), 'unchanged statuses are not reposted')
        self.state.approve(3, HEAD_A)
        self.poll([fork])
        self.assertEqual([(3, HEAD_A, BASE_1)], self.runs)
        self.poll([pull(3, head=HEAD_B, repo='someone/OpenGGF')])
        self.assertEqual(1, len(self.runs), 'approval covers exactly one head SHA')

    def test_runs_once_per_head_and_bounded_per_poll(self):
        first = self.poll([pull(1), pull(2)])
        self.assertEqual([(1, HEAD_A, BASE_1)], self.runs)
        self.assertIn((HEAD_A, 'local-ci/tests', 'pending'), first)
        self.poll([pull(1), pull(2)])
        self.assertEqual([1, 2], [run[0] for run in self.runs])
        self.assertEqual([], self.poll([pull(1), pull(2)])[2:], 'current evidence is not reposted')
        self.assertEqual(2, len(self.runs))
        self.poll([pull(1, head=HEAD_B), pull(2)])
        self.assertEqual((1, HEAD_B, BASE_1), self.runs[-1])
        self.state.request_rerun(2)
        self.poll([pull(1, head=HEAD_B), pull(2)])
        self.assertEqual((2, HEAD_A, BASE_1), self.runs[-1])
        self.assertEqual(4, len(self.runs))

    def test_moved_base_makes_evidence_stale_and_queues_one_candidate(self):
        self.poll([pull(1), pull(2)])
        self.poll([pull(1), pull(2)])
        self.assertEqual([(1, HEAD_A, BASE_1), (2, HEAD_A, BASE_1)], self.runs)
        self.tip['develop'] = BASE_2
        posted = self.poll_payloads([pull(1), pull(2)], max_runs=0)
        self.assertEqual(2, len(self.runs), 'max_runs=0 launches nothing')
        stale = {(sha, p['context'], p['description']) for sha, p in posted if p['state'] == 'pending'}
        self.assertEqual({(HEAD_A, context, 'stale: tested against develop@1111111111; queued')
                          for context in ('local-ci/policy', 'local-ci/tests')}, stale)
        rows = self.report()
        self.assertEqual('stale', rows[1]['tests']['state'])
        self.assertEqual('stale', rows[2]['policy']['state'])
        self.assertEqual('develop@1111111111', rows[1]['tested_base'])
        self.assertFalse(rows[1]['evidence_current'])
        # The next poll runs exactly one: PR 1 was updated longest ago (2026-12-02 vs 12-03).
        self.poll([pull(1), pull(2)])
        self.assertEqual([(1, HEAD_A, BASE_2)], self.runs[2:])

    def test_rerun_against_new_base_makes_evidence_current_again(self):
        self.poll([pull(1)])
        self.tip['develop'] = BASE_2
        self.poll([pull(1)], max_runs=0)
        self.assertEqual('stale', self.report()[1]['tests']['state'])
        posted = self.poll_payloads([pull(1)])
        self.assertEqual((1, HEAD_A, BASE_2), self.runs[-1])
        final = {p['context']: p for _, p in posted if p['state'] == 'success'}
        self.assertEqual('develop@2222222222: passed', final['local-ci/tests']['description'])
        self.assertIn('develop@2222222222', final['local-ci/policy']['description'])
        row = self.report()[1]
        self.assertEqual('success', row['tests']['state'])
        self.assertEqual('develop@2222222222', row['tested_base'])
        self.assertTrue(row['evidence_current'])
        self.assertIn('develop@2222222222', (self.state.directory / 'index.html').read_text())
        self.assertEqual([], [p for p in self.poll([pull(1)]) if p[1] != 'local-ci/merge'])
        self.assertEqual(2, len(self.runs))

    def test_conflicting_head_is_reported_and_not_tested(self):
        self.conflicts[HEAD_A] = ['README.md']
        posted = self.poll([pull(1)])
        self.assertEqual([], self.runs)
        self.assertIn((HEAD_A, 'local-ci/merge', 'failure'), posted)
        self.assertIn('README.md', self.state.result(1)['merge']['description'])

    def test_only_limits_statuses_and_report_lists_every_open_pr(self):
        posted = self.poll([pull(1), pull(2)], only={2})
        self.assertEqual({HEAD_A}, {sha for sha, _, _ in posted})
        self.assertEqual([(2, HEAD_A, BASE_1)], self.runs)
        report = json.loads((self.state.directory / 'status.json').read_text())
        self.assertEqual([1, 2], [row['number'] for row in report['prs']])
        self.assertEqual('success', report['prs'][1]['tests']['state'])
        self.assertEqual('unknown', report['prs'][0]['merge']['state'])
        self.assertIn('#2', (self.state.directory / 'index.html').read_text())

    def test_dry_run_posts_runs_and_records_nothing(self):
        forgejo = FakeForgejo([pull(1)], dry_run=True)
        with redirect_stdout(io.StringIO()):
            gate.poll(forgejo, self.state, self.root / 'checkout')
        self.assertEqual([], self.runs)
        self.assertEqual({}, self.state.result(1))
        self.assertFalse((self.state.directory / 'status.json').exists())

    def test_overlapping_poll_exits_without_work(self):
        with gate.gate_lock(self.state.directory / 'pr-gate.lock'):
            self.assertEqual([], self.poll([pull(1)]))
        self.assertEqual([], self.runs)


if __name__ == '__main__':
    unittest.main()
