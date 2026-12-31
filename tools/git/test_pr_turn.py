"""Coordinate final refreshes across real linked worktrees in a disposable clone."""
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest


SCRIPT = Path(__file__).with_name('pr_turn.py').resolve()


@unittest.skipUnless(os.name == 'posix', 'Requires POSIX file locks')
class PrTurnTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.tree = Path(temporary.name)
        self.peer = self.tree / 'peer'
        self.env = {key: value for key, value in os.environ.items() if not key.startswith('GIT_')}
        self.env.update(GIT_CONFIG_GLOBAL=os.devnull, GIT_CONFIG_NOSYSTEM='1')
        self.git('init', '-b', 'first')
        self.git('-c', 'user.name=Test', '-c', 'user.email=test@example.invalid',
                 'commit', '--allow-empty', '-m', 'base')
        self.git('worktree', 'add', '-b', 'second', str(self.peer))

    def git(self, *args):
        return subprocess.check_output(['git', *args], cwd=self.tree, env=self.env,
                                       stderr=subprocess.PIPE, text=True)

    def launch(self, tree, *args):
        return subprocess.Popen([sys.executable, '-B', str(SCRIPT), *args], cwd=tree,
                                env=self.env, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)

    def result(self, process, code):
        output, error = process.communicate(timeout=5)
        self.assertEqual(code, process.returncode, error + output)
        return json.loads(output)

    def test_contending_worktrees_share_one_turn_per_destination(self):
        before = self.git('show-ref')
        first = self.launch(self.tree, 'develop', 'claim', '12')
        second = self.launch(self.peer, 'develop', 'claim', '37')
        responses = [p.communicate(timeout=5) for p in (first, second)]
        self.assertEqual([0, 1], sorted([first.returncode, second.returncode]), responses)
        won, busy = [json.loads(out) for out, _ in (responses if not first.returncode else responses[::-1])]
        self.assertEqual(won['pr'], busy['pr'])
        self.assertNotIn('token', busy)
        self.assertEqual(busy, self.result(self.launch(self.tree, 'develop', 'status'), 0))
        self.result(self.launch(self.peer, 'next', 'claim', '99'), 0)
        self.result(self.launch(self.tree, 'develop', 'release', won['token']), 0)
        self.assertIsNone(self.result(self.launch(self.peer, 'develop', 'status'), 0))
        self.assertEqual(99, self.result(self.launch(self.tree, 'next', 'status'), 0)['pr'])
        self.assertEqual(before, self.git('show-ref'))

    def test_expired_turn_and_delayed_release_cannot_displace_a_successor(self):
        old = self.result(self.launch(self.tree, 'develop', 'claim', '12'), 0)
        record = self.tree / '.git' / 'pr-turn-develop.json'
        record.write_text(json.dumps(dict(old, expires=0)))
        self.assertIsNone(self.result(self.launch(self.peer, 'develop', 'status'), 0))
        current = self.result(self.launch(self.peer, 'develop', 'claim', '12'), 0)
        self.assertNotEqual(old['token'], current['token'])
        self.result(self.launch(self.tree, 'develop', 'release', old['token']), 1)
        self.assertEqual(12, self.result(self.launch(self.peer, 'develop', 'status'), 0)['pr'])
        self.result(self.launch(self.peer, 'develop', 'release', current['token']), 0)
