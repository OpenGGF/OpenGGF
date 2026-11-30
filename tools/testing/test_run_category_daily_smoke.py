"""Small controls for daily smoke evidence and the develop comparison chain."""
from collections import Counter
from contextlib import redirect_stdout
import io
import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import daily_smoke as daily
import run_categories as runner


class DailySmokeTests(unittest.TestCase):
    def test_inventory_counts_repeated_and_nested_identities(self):
        with TemporaryDirectory() as temporary:
            reports = Path(temporary)
            (reports / 'TEST-example.xml').write_text('''<testsuite>
                <testcase classname="example.Test$Nested" name="case" />
                <testcase classname="example.Test$Nested" name="case"><error /></testcase>
                <testcase classname="example.Test$Nested" name="case"><error /></testcase>
                <testcase classname="example.Test" name="skips"><skipped /></testcase>
                </testsuite>''')
            summary = dict(tests=4, failures=0, errors=2, skipped=1)
            counts = daily.collect_cases(reports, 'ordinary', summary)
            self.assertEqual(2, counts['ordinary', 'example.Test$Nested', 'case', 'error'])
            self.assertEqual(1, counts['ordinary', 'example.Test$Nested', 'case', 'passed'])
            with self.assertRaisesRegex(ValueError, 'Incomplete case inventory'):
                daily.collect_cases(reports, 'ordinary', dict(summary, tests=5))

    def test_deltas_distinguish_pass_to_fail_skip_and_added_failure_occurrence(self):
        previous = [['ordinary', 'Test', 'same', 'error', 1],
                    ['ordinary', 'Test', 'same', 'passed', 1],
                    ['guards', 'Guard', 'example', 'passed', 1]]
        current = [['ordinary', 'Test', 'same', 'error', 2],
                   ['guards', 'Guard', 'example', 'skipped', 1]]
        delta = daily.compare_cases(previous, current)
        self.assertEqual([['ordinary', 'Test', 'same', 'error', 1]], delta['new_failures'])
        self.assertEqual([['ordinary', 'Test', 'same', 'error', 1]], delta['still_failing'])
        self.assertEqual([['guards', 'Guard', 'example', 'skipped', 1]], delta['new_skips'])
        self.assertEqual([], delta['added_identities'])
        self.assertEqual([], delta['removed_identities'])

    def test_incomplete_attempt_preserves_previous_complete_daily_range(self):
        with TemporaryDirectory() as temporary, redirect_stdout(io.StringIO()):
            root = Path(temporary)
            state = root / 'state'
            state.mkdir()
            subprocess.run(['git', 'init', '-q', '-b', 'develop'], cwd=root, check=True)

            def commit(message):
                subprocess.run(['git', '-c', 'user.name=Test', '-c', 'user.email=test@example.test',
                                'commit', '-q', '--allow-empty', '-m', message], cwd=root, check=True)
                return daily.git(root, 'rev-parse', 'HEAD')

            def attempt(day, sha, complete, outcome):
                directory = state / f'daily-202611{day}T050000Z-fixture'
                directory.mkdir()
                cases = Counter({('ordinary', 'Test', 'case', outcome): 1})
                daily.write_inventory(directory / 'cases.json.gz', sha, 'VERDICT FIXTURE', cases, complete)
                result = daily.finish_attempt(state, directory, sha, int(outcome == 'failure'), False, root)
                return result, json.loads((directory / 'result.json').read_text())

            before = commit('first daily')
            self.assertEqual('BASELINE_RECORDED', attempt('27', before, True, 'passed')[1]['status'])
            incomplete = commit('incomplete daily')
            self.assertEqual('INCOMPLETE', attempt('28', incomplete, False, 'passed')[1]['status'])
            after = commit('another develop merge')
            status, result = attempt('29', after, True, 'failure')
            next_tip = commit('failure persists')
            persistent_status, persistent = attempt('30', next_tip, True, 'failure')
            recovery_tip = commit('failure fixed')
            recovery_status, recovery = attempt('31', recovery_tip, True, 'passed')
        self.assertEqual(1, persistent_status)
        self.assertEqual('STILL_FAILING', persistent['status'])
        self.assertEqual(f'{after}..{next_tip}', persistent['range'])
        self.assertEqual([], persistent['new_failures'])
        self.assertEqual([['ordinary', 'Test', 'case', 'failure', 1]], persistent['still_failing'])
        self.assertEqual(0, recovery_status)
        self.assertEqual('NO_NEW_FAILURES', recovery['status'])
        self.assertEqual(f'{next_tip}..{recovery_tip}', recovery['range'])
        self.assertEqual(persistent['still_failing'], recovery['cleared_failures'])
        self.assertEqual(1, status)
        self.assertEqual('NEW_FAILURES', result['status'])
        self.assertEqual(f'{before}..{after}', result['range'])
        self.assertEqual([['ordinary', 'Test', 'case', 'failure', 1]], result['new_failures'])
        self.assertEqual(2, len(result['develop_commits']))

    def test_daily_pins_remote_develop_in_a_detached_worktree(self):
        with TemporaryDirectory() as temporary, redirect_stdout(io.StringIO()):
            root = Path(temporary) / 'main'
            root.mkdir()
            state = root.parent / 'state'
            checkout = root.parent / 'linked'
            subprocess.run(['git', 'init', '-q', '-b', 'develop'], cwd=root, check=True)
            runner_path = root / 'tools/testing/run_categories.py'
            runner_path.parent.mkdir(parents=True)
            runner_path.write_text('''import gzip, json, subprocess, sys
assert sys.argv[1:5] == ['--category', 'all', '--workers', '2']
assert 'surfaceless-egl' in sys.argv
assert '--run' in sys.argv
sha = subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip()
with gzip.open(sys.argv[sys.argv.index('--daily-evidence') + 1], 'wt') as out:
    json.dump(dict(schema=1, sha=sha, verdict='VERDICT PASSED', complete=True,
                   cases=[['ordinary', 'Test', 'case', 'passed', 1]]), out)
''')
            subprocess.run(['git', 'add', '.'], cwd=root, check=True)

            def commit(message):
                subprocess.run(['git', '-c', 'user.name=Test', '-c', 'user.email=test@example.test',
                                'commit', '-q', '--allow-empty', '-m', message], cwd=root, check=True)

            commit('older tip')
            subprocess.run(['git', 'worktree', 'add', '-q', '--detach', checkout], cwd=root, check=True)
            commit('new tip')
            subprocess.run(['git', 'remote', 'add', 'origin', root], cwd=root, check=True)
            expected = daily.git(root, 'rev-parse', 'HEAD')

            with patch.object(daily, 'ROOT', root), \
                    patch('maven_queue.machine_lease_fd', return_value=1):
                self.assertEqual(0, daily.run_daily(checkout, state, None, 180))
                with self.assertRaisesRegex(ValueError, 'dedicated detached linked worktree'):
                    daily.validate_checkout(root, state)
            (attempt,) = state.glob('daily-*')
            result = json.loads((attempt / 'result.json').read_text())
        self.assertEqual(expected, result['sha'])
        self.assertEqual('BASELINE_RECORDED', result['status'])

    def test_runner_writes_full_red_daily_inventory_from_both_lanes(self):
        with TemporaryDirectory() as temporary, redirect_stdout(io.StringIO()):
            root = Path(temporary)
            evidence = root / 'cases.json.gz'
            combined = {'head': 'a' * 40, 'categories': ['common'], 'mode': 'daily',
                        'tests': ['TestExample.java'], 'workers': 2, 'inventory_count': 1, 'guards': True}
            arguments = [f'-D{key}=/local/media'
                         for key in (*runner.ROM_PROPERTIES.values(), 'soniccd.disc.path')]

            def maven(command, *args, **kwargs):
                if 'test-compile' in command:
                    return 0
                reports = Path(next(arg.split('=', 1)[1] for arg in command
                                    if arg.startswith('-Dopenggf.surefire.reports=')))
                reports.mkdir()
                guard = '-Pguards' in command
                failures = 0 if guard else 1
                marker = '' if guard else '<failure type="AssertionError" />'
                (reports / 'TEST-example.xml').write_text(
                    f'<testsuite tests="1" failures="{failures}" errors="0" skipped="0">'
                    f'<testcase classname="TestExample" name="case">{marker}</testcase></testsuite>')
                return failures

            with patch.object(runner, 'tree_state', return_value='clean'), \
                    patch.object(runner, 'caller_rom_properties', return_value=set()), \
                    patch.object(runner, 'rom_args', return_value=arguments), \
                    patch.object(runner, 'run_logged', side_effect=maven):
                self.assertEqual(1, runner.run_plan(root, combined, daily_evidence=evidence))
            recorded = daily.read_inventory(evidence)
        self.assertTrue(recorded['complete'])
        self.assertIn('VERDICT FAILED', recorded['verdict'])
        self.assertEqual([['guards', 'TestExample', 'case', 'passed', 1],
                          ['ordinary', 'TestExample', 'case', 'failure', 1]], recorded['cases'])
