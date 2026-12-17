"""Exercise the release route gate without a ROM, a Maven build or a runner."""
from contextlib import contextmanager, redirect_stderr, redirect_stdout
import hashlib
import io
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from unittest.mock import patch
import xml.etree.ElementTree as ET

import check_route_obligations as gate


class RoutePilot(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name).resolve() / 'candidate'
        self.root.mkdir()
        self.checkout = gate.ROOT
        self.inventory = gate.read_json(self.checkout / gate.INVENTORY)
        self.cases = gate.case_inventory(gate.ROOT, self.inventory)
        self.assertEqual(26, len(self.cases))
        owners = {owner for owner, _ in self.cases}
        self.assertEqual(6, len(owners))
        for relative in (gate.INVENTORY, *('src/test/java/' + owner.replace('.', '/') + '.java'
                                          for owner in owners)):
            destination = self.root / relative
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(gate.ROOT / relative, destination)
        for relative in self.inventory['fixtures']:
            path = self.root / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            if path.name == 'metadata.json':
                path.write_text(json.dumps(dict(trace_schema=5, game='s3k', characters=['sonic', 'tails'])))
            else:
                path.write_bytes(b'fixture')
        self.pom = self.root / 'pom.xml'
        self.pom.write_text('<project xmlns="http://maven.apache.org/POM/4.0.0"><properties>'
                            '<surefire.excludedGroups>slow-suite,audio-reference</surefire.excludedGroups>'
                            '</properties></project>')
        self.source = self.root / 'bossrush/boss-rush/src/main/java/Extra.java'
        self.source.parent.mkdir(parents=True)
        self.source.write_text('class Extra {}')
        (self.root / '.gitignore').write_text('target/\n*.ignored\n')
        self.git('init', '-q')
        self.git('add', '.')
        self.git('-c', 'user.email=pilot@example.invalid', '-c', 'user.name=Pilot',
                 '-c', 'commit.gpgsign=false', 'commit', '-qm', 'test fixture')
        self.sha = self.git('rev-parse', 'HEAD')
        self.rom = self.root.parent / 'synthetic-input'
        self.rom.write_bytes(b'gate unit test')
        digest = hashlib.sha1(self.rom.read_bytes()).hexdigest()
        self.enterContext(patch.dict(gate.rom_inputs.ROM_PROPERTIES, {digest: gate.ROM_PROPERTY}))
        self.enterContext(patch.object(gate, 'ROOT', self.root))
        self.enterContext(patch.dict(os.environ, {key: '' for key in gate.rom_inputs.LAUNCH_VARIABLES}))
        self.queue = self.enterContext(patch.object(gate.maven_queue, 'main', side_effect=self.execute))

    def git(self, *args):
        return subprocess.check_output(['git', '-C', str(self.root), *args], text=True).strip()

    def invoke(self, mode='--run', sha=None, extra=()):
        args = [mode, '--rom', 's3k=' + str(self.rom), *extra]
        if sha != '':
            args += ['--expected-candidate', self.sha if sha is None else sha]
        self.log = io.StringIO()
        with redirect_stderr(self.log), redirect_stdout(self.log):
            return gate.main(args)

    def write_reports(self, reports):
        for owner in {owner for owner, _ in self.cases}:
            names = [name for name_owner, name in self.cases if name_owner == owner]
            suite = ET.Element('testsuite', name=owner, tests=str(len(names)),
                               failures='0', errors='0', skipped='0')
            for name in names:
                ET.SubElement(suite, 'testcase', classname=owner, name=name)
            ET.ElementTree(suite).write(reports / f'TEST-{owner}.xml')

    def execute(self, args):
        self.reports = Path(next(arg.split('=', 1)[1] for arg in args
                                 if arg.startswith('-Dopenggf.surefire.reports=')))
        self.assertEqual(self.root / 'target', self.reports.parent)
        self.assertEqual([], list(self.reports.iterdir()))
        if 'clean' in args:
            self.reports.rmdir()  # Maven clean drops the empty run directory.
            self.reports.mkdir()
        self.write_reports(self.reports)
        return 0

    def test_checked_in_fixture_paths_pass_the_real_preflight(self):
        # The scratch tree fabricates its fixtures from the list itself. A
        # recorder can compress a companion while leaving that list stale.
        cases, _, files, _, _ = gate.preflight(self.checkout, None, self.rom)
        self.assertEqual(self.cases, cases)
        self.assertEqual(set(self.inventory['fixtures']), files.keys())

    def test_canonical_inventory_matches_six_opt_in_owners_and_five_menu_widths(self):
        self.assertEqual([320, 352, 400, 528, 800], self.inventory['parameter_sources'][-1]['values'])
        for owner in {owner for owner, _ in self.cases}:
            source = self.root / 'src/test/java' / (owner.replace('.', '/') + '.java')
            self.assertIn('@Tag("slow-suite")', source.read_text())
        self.assertEqual(0, self.invoke('--preflight'), self.log.getvalue())
        self.queue.assert_not_called()
        self.assertFalse((self.root / 'target').exists())
        self.assertNotIn('passed', self.log.getvalue())

    def test_fresh_exact_run_releases_lock_for_queue_and_cleans_up(self):
        held = False

        @contextmanager
        def lock(_):
            nonlocal held
            self.assertFalse(held)
            held = True
            try:
                yield
            finally:
                held = False

        def execute(args):
            self.assertFalse(held)
            self.assertIn('-Dmse=off', args)
            self.assertIn('-Dopenggf.headless.gl=surfaceless-egl', args)
            self.assertIn(f'-Ds3k.rom.path={self.rom}', args)
            self.assertIn('-Dsurefire.excludedGroups=audio-reference', args)
            self.assertNotIn('--no-agent-run', args)
            self.assertEqual(['clean', 'test'], args[-2:])
            owners = next(arg[7:].split(',') for arg in args if arg.startswith('-Dtest='))
            self.assertEqual(sorted({owner for owner, _ in self.cases}), owners)
            return self.execute(args)

        self.queue.side_effect = execute
        with patch.object(gate.maven_queue, 'worktree_build_slot', lock):
            self.assertEqual(0, self.invoke(), self.log.getvalue())
        self.assertIn(self.sha, self.log.getvalue())
        self.assertFalse(self.reports.exists())

    def test_wrong_commit_moving_ref_and_unreviewed_inputs_stop_before_queue(self):
        for ref in ('HEAD', '0' * 40, self.sha[:8]):
            self.assertNotEqual(0, self.invoke(sha=ref))
        self.source.write_text('class Dirty {}')
        self.assertNotEqual(0, self.invoke())
        self.git('add', '.')
        self.assertNotEqual(0, self.invoke())
        self.queue.assert_not_called()

    def test_ignored_build_input_fails_even_with_clean_git_status(self):
        (self.source.parent / 'extra.ignored').write_text('ignored')
        self.assertEqual('', self.git('status', '--porcelain'))
        self.assertNotEqual(0, self.invoke())
        self.queue.assert_not_called()

    def test_stale_parameter_source_or_commented_annotation_cannot_relabel_results(self):
        owner = self.inventory['parameter_sources'][-1]['class']
        path = self.root / 'src/test/java' / (owner.replace('.', '/') + '.java')
        code = path.read_text()
        for pattern, replacement in (('320, 352', '352, 320'), ('@ValueSource', '// @ValueSource'),
                                     ('BOSS_ACTIVE, BOSS_HIT', 'BOSS_HIT, BOSS_ACTIVE')):
            path.write_text(code.replace(pattern, replacement))
            with self.assertRaises(ValueError):
                gate.case_inventory(self.root, self.inventory)

    def test_no_old_reports_or_inventory_override(self):
        for flag in ('--reports', '--inventory'):
            with self.assertRaises(SystemExit):
                self.invoke(extra=(flag, 'old'))
        self.queue.assert_not_called()

    def test_missing_fixture_bad_rom_and_environment_override_stop_development_too(self):
        with patch.dict(os.environ, {'MAVEN_ARGS': '-Ds3k.rom.path=other'}):
            self.assertNotEqual(0, self.invoke(sha=''))
        self.rom.write_bytes(b'wrong ROM')
        self.assertNotEqual(0, self.invoke(sha=''))
        self.rom.write_bytes(b'gate unit test')
        (self.root / self.inventory['fixtures'][0]).unlink()
        self.assertNotEqual(0, self.invoke(sha=''))
        self.queue.assert_not_called()

    def test_verify_real_bytes_again_after_queue_even_with_assume_unchanged(self):
        for path in (self.pom, self.source, self.root / gate.INVENTORY,
                     self.root / self.inventory['fixtures'][1], self.rom):
            with self.subTest(path=path):
                original = path.read_bytes()
                if path != self.rom:
                    self.git('update-index', '--assume-unchanged', str(path.relative_to(self.root)))

                def drift(args):
                    status = self.execute(args)
                    path.write_bytes(original + b' ')
                    return status

                self.queue.side_effect = drift
                self.queue.reset_mock()
                self.assertNotEqual(0, self.invoke())
                self.queue.assert_called_once()
                self.assertFalse(self.reports.exists())
                path.write_bytes(original)

    def test_rejects_missing_duplicate_unexpected_and_forged_results(self):
        directory = self.root.parent / 'xml'
        directory.mkdir()
        with self.assertRaises(ValueError):
            gate.check_reports(directory, self.cases, 0)
        for outcome in ('skipped', 'failure', 'error', 'flakyFailure', 'rerunError',
                        'duplicate', 'unexpected', 'counter', 'stale'):
            with self.subTest(outcome=outcome):
                self.write_reports(directory)
                path = next(directory.glob('*RouteRewind.xml'))
                tree = ET.parse(path)
                suite = tree.getroot()
                first, second = suite.findall('testcase')[:2]
                if outcome == 'duplicate':
                    second.set('name', first.get('name'))
                elif outcome == 'unexpected':
                    first.set('name', 'unlisted')
                elif outcome == 'counter':
                    suite.set('skipped', '1')
                elif outcome != 'stale':
                    ET.SubElement(first, outcome)
                tree.write(path)
                if outcome == 'stale':
                    os.utime(path, (1, 1))
                with self.assertRaises(ValueError):
                    gate.check_reports(directory, self.cases, 2_000_000_000)

    def test_nonzero_exit_or_cancellation_cannot_qualify_passing_reports(self):
        def fail(args):
            self.execute(args)
            return 1

        def cancel(args):
            self.execute(args)
            raise KeyboardInterrupt

        for launch, code in ((fail, 1), (cancel, 130)):
            self.queue.side_effect = launch
            self.assertEqual(code, self.invoke(), self.log.getvalue())
            self.assertFalse(self.reports.exists())
            self.assertNotIn('passed', self.log.getvalue())


if __name__ == '__main__':
    unittest.main()
