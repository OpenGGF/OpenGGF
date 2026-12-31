"""Index/HEAD citation regression checks through the installed pre-commit path.

Run: python3 -m unittest discover -s tools/testing -p 'test_disasm_citation_policy.py'
"""
import contextlib
import io
import os
from pathlib import Path
import shutil
import subprocess
import sys
import unittest

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'tools/disasm'))
import disasm_citations as dc
from test_disasm_citations import Fixture, git


class CitationPolicyTest(unittest.TestCase):
    def setUp(self):
        self.fx = Fixture()
        hooks = self.fx.sup / '.githooks'
        hooks.mkdir()
        for path in (ROOT / '.githooks').iterdir():
            if path.is_file():
                shutil.copy2(path, hooks / path.name)
        tool = self.fx.sup / 'tools/disasm/disasm_citations.py'
        tool.parent.mkdir(parents=True)
        shutil.copy2(ROOT / 'tools/disasm/disasm_citations.py', tool)

    def tearDown(self):
        self.fx.close()

    def policy(self):
        return subprocess.run(['sh', '.githooks/pre-commit'], cwd=self.fx.sup,
                              text=True, capture_output=True)

    def test_staged_increase_fails_even_with_valid_working_copy(self):
        path = self.fx.write('src/main/java/M.java', '// Obj_A (game.asm:5-7)\n')
        path.write_text('// Obj_A (game.asm:10-12)\n')
        result = self.policy()
        self.assertNotEqual(result.returncode, 0, result.stderr)
        self.assertIn('increased 0 -> 1', result.stderr)

    def test_real_git_hook_keeps_submodule_lookups_outside_superproject_environment(self):
        self.fx.write('src/main/java/M.java', '// Obj_A (game.asm:5-7)\n')
        result = subprocess.run(['git', '-c', 'user.name=t', '-c', 'user.email=t@example.invalid',
                                 '-c', 'core.hooksPath=.githooks', '-c', 'commit.gpgsign=false',
                                 'commit', '-m', 'must be rejected'],
                                cwd=self.fx.sup, text=True, capture_output=True,
                                env={**os.environ, 'GIT_DIR': str(self.fx.sup / '.git')})
        self.assertNotEqual(result.returncode, 0)
        self.assertIn('increased 0 -> 1', result.stderr)
        self.assertNotIn('revision ' + self.fx.A[:12] + ' not present', result.stderr)

    def test_existing_debt_and_unstaged_regression_do_not_block(self):
        path = self.fx.write('src/main/java/M.java', '// Obj_A (game.asm:5-7)\n')
        git(self.fx.sup, 'commit', '-qm', 'existing debt')
        self.fx.write('src/main/java/M.java', '// Obj_A (game.asm:5-7)\n// harmless\n')
        self.assertEqual(self.policy().returncode, 0)
        self.fx.write('src/main/java/M.java', '// Obj_A (game.asm:10-12)\n')
        path.write_text('// Obj_A (game.asm:10-12)\n// Obj_A (game.asm:5-7)\n')
        self.assertEqual(self.policy().returncode, 0)

    def test_inherited_stale_label_after_unrelated_files_and_a_quoted_name(self):
        self.fx.write('docs/A.md', 'Only a listing.lst:400 and no assembly reference.\n')
        self.fx.write('docs/B.md', 'No prior filename. A bare :100 has no meaning here.\n')
        name = 'docs/with\nlinebreak.md' if os.name == 'posix' else 'docs/with space.md'
        self.fx.write(name, 'game.asm:10\nObj_A (:5)\n')
        with contextlib.redirect_stderr(io.StringIO()) as err:
            result = dc.main(['--repo', str(self.fx.sup), 'check-staged'])
        self.assertEqual(1, result)
        self.assertIn(name + ': stale/out-of-range citations increased 0 -> 1', err.getvalue())

    def test_out_of_range_new_file_and_per_file_budget(self):
        self.fx.write('src/main/java/A.java', '// Obj_A (game.asm:5-7)\n')
        git(self.fx.sup, 'commit', '-qm', 'existing debt')
        self.fx.write('src/main/java/A.java', '// Obj_A (game.asm:10-12)\n')
        self.fx.write('src/main/java/B.java', '// Obj_A (game.asm:900)\n')
        result = self.policy()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn('B.java: stale/out-of-range citations increased 0 -> 1', result.stderr)

    def test_deleted_file_and_unstaged_files_are_not_scanned(self):
        self.fx.write('src/main/java/M.java', '// Obj_A (game.asm:5-7)\n')
        git(self.fx.sup, 'commit', '-qm', 'existing debt')
        git(self.fx.sup, 'rm', 'src/main/java/M.java')
        (self.fx.sup / 'src/main/java').mkdir(parents=True, exist_ok=True)
        (self.fx.sup / 'src/main/java/Untracked.java').write_text('// Obj_A (game.asm:900)\n')
        self.assertEqual(self.policy().returncode, 0)

    def test_protected_history_and_crlf_byte_prefix(self):
        first = b'// Obj_A (game.asm:5-7)\r\n'
        self.fx.write('.githooks/machine-local-path-grandfather.sha256',
                      f'# baseline-prefix\t{len(first)}\t{"0" * 64}\tsrc/main/java/M.java\n')
        # Test the guard directly; the resource hook separately authenticates prefix hashes.
        self.fx.write('src/main/java/M.java', first.decode() + '// Obj_A (game.asm:900)\r\n')
        with contextlib.redirect_stderr(io.StringIO()) as err:
            result = dc.main(['--repo', str(self.fx.sup), 'check-staged'])
        self.assertEqual(result, 1)
        self.assertIn('increased 0 -> 1', err.getvalue())


if __name__ == '__main__':
    unittest.main()
