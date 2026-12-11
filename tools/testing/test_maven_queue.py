"""Unit tests for the Linux agent-run test launcher (maven_queue.py) and rom_inputs.py."""

import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

TOOLS_TESTING = Path(__file__).resolve().parent
if str(TOOLS_TESTING) not in sys.path:
    sys.path.insert(0, str(TOOLS_TESTING))

import maven_queue
import rom_inputs


class MavenQueueTests(unittest.TestCase):
    def test_wrap_with_agent_run_adds_resource_flags_and_java_cores(self):
        cmd = maven_queue.wrap_with_agent_run(
            ['mvn', '-Dmse=off', 'test'],
            cores=4, mem='4G', est='5m', java_cores=True,
            use_agent_run=True, agent_run_bin='/usr/local/bin/agent-run')
        self.assertEqual(cmd, [
            '/usr/local/bin/agent-run', '--cores', '4', '--mem', '4G',
            '--est', '5m', '--java-cores', '--', 'mvn', '-Dmse=off', 'test',
        ])

    def test_wrap_with_agent_run_falls_back_when_disabled(self):
        cmd = maven_queue.wrap_with_agent_run(
            ['mvn', 'compile'], cores=2, mem='2G', est='30s',
            use_agent_run=False, agent_run_bin='/usr/local/bin/agent-run')
        self.assertEqual(cmd, ['mvn', 'compile'])

    def test_headless_env_strips_display_variables_by_default(self):
        env = maven_queue.build_headless_env(
            {'DISPLAY': ':0', 'WAYLAND_DISPLAY': 'wayland-0', 'HOME': '/tmp/h'})
        self.assertNotIn('DISPLAY', env)
        self.assertNotIn('WAYLAND_DISPLAY', env)
        self.assertEqual(env['HOME'], '/tmp/h')

    def test_headless_env_retains_display_when_requested(self):
        env = maven_queue.build_headless_env({'DISPLAY': ':99'}, keep_display=True)
        self.assertEqual(env['DISPLAY'], ':99')

    def test_suite_main_uses_surfaceless_egl_and_optional_forks(self):
        opts, extra = maven_queue.parse_wrapper_args(['--suite', 'main', '--forks', '2'])
        steps = maven_queue.build_suite_steps(opts, extra, ['-Ds3k.rom.path=/roms/s3k.gen'])
        self.assertEqual(len(steps), 1)
        cmd = steps[0]
        self.assertIn('-Dopenggf.headless.gl=surfaceless-egl', cmd)
        self.assertIn('-Dsurefire.forkCount=2', cmd)
        self.assertIn('-Ds3k.rom.path=/roms/s3k.gen', cmd)
        self.assertIn('test-compile', cmd)
        self.assertIn('surefire:test', cmd)

    def test_suite_guards_omits_roms_and_uses_guard_reports_dir(self):
        opts, extra = maven_queue.parse_wrapper_args(['--suite', 'guards'])
        steps = maven_queue.build_suite_steps(opts, extra, ['-Ds3k.rom.path=/roms/s3k.gen'])
        self.assertEqual(len(steps), 1)
        cmd = steps[0]
        self.assertIn('-Pguards', cmd)
        self.assertIn('-Dopenggf.surefire.reports=target/guard-reports', cmd)
        self.assertNotIn('-Ds3k.rom.path=/roms/s3k.gen', cmd)

    def test_suite_segment_passes_trace_segment_property(self):
        opts, extra = maven_queue.parse_wrapper_args(
            ['--suite', 'segment', 's3k/runs/s3k-sonic-tails-complete-emeralds/hcz'])
        steps = maven_queue.build_suite_steps(opts, extra, ['-Ds3k.rom.path=/roms/s3k.gen'])
        self.assertEqual(len(steps), 1)
        self.assertIn('-Ptrace-segment', steps[0])
        self.assertIn('-Dtrace.segment=s3k/runs/s3k-sonic-tails-complete-emeralds/hcz', steps[0])

    def test_suite_trace_torture_uses_profile_filter_and_frame_summary(self):
        opts, extra = maven_queue.parse_wrapper_args(
            ['--suite', 'trace-torture', '--forks', '2', '--filter', '^s1/'])
        steps = maven_queue.build_suite_steps(opts, extra, ['-Dsonic1.rom.path=/roms/s1.gen'])
        self.assertEqual(len(steps), 2)
        self.assertIn('-Ptrace-torture', steps[0])
        self.assertIn('-Dtrace.torture.filter=^s1/', steps[0])
        self.assertIn('-Dsurefire.forkCount=2', steps[0])
        self.assertIn('-Dsonic1.rom.path=/roms/s1.gen', steps[0])
        self.assertIn('tools/testing/summarize_trace_torture.py', steps[1])

    def test_summarize_trace_torture_counts_committed_fleet_and_reports(self):
        import summarize_trace_torture
        root = Path(__file__).resolve().parents[2]
        inv = summarize_trace_torture.scan_inventory(root / 'src/test/resources/traces')
        self.assertGreaterEqual(inv['total_fixtures'], 400)
        self.assertGreaterEqual(inv['total_frames'], 3_000_000)

        with tempfile.TemporaryDirectory() as tmp:
            reports = Path(tmp)
            trace_dir = reports / 'trace'
            trace_dir.mkdir(parents=True)
            (trace_dir / 's1_ghz1.json').write_text(
                '{"total_frames": 5598, "error_count": 0, "bootstrap_error_count": 0, '
                '"replay_gate": {"comparison_gate_reached": true}}\n',
                encoding='utf-8')
            summary = summarize_trace_torture.summarize_reports(reports, traces_root=root / 'src/test/resources/traces')
            self.assertEqual(summary['executed_reports'], 1)
            self.assertEqual(summary['passed_reports'], 1)
            self.assertEqual(summary['compared_frames'], 5598)
            self.assertEqual(summary['zero_error_frames'], 5598)

    def test_suite_all_compiles_once_then_runs_main_guards_and_i18n(self):
        opts, extra = maven_queue.parse_wrapper_args(
            ['--suite', 'all', '--forks', '2', '--base', 'origin/next'])
        steps = maven_queue.build_suite_steps(opts, extra, [])
        self.assertEqual(len(steps), 6)
        self.assertIn('test-compile', steps[0])
        self.assertNotIn('surefire:test', steps[0])
        self.assertNotIn('-Dsurefire.forkCount=2', steps[0])
        self.assertIn('surefire:test', steps[1])
        self.assertNotIn('test-compile', steps[1])
        self.assertIn('-Dsurefire.forkCount=2', steps[1])
        self.assertIn('-Pguards', steps[2])
        self.assertNotIn('test-compile', steps[2])
        self.assertNotIn('-Dsurefire.forkCount=2', steps[2])
        self.assertIn('warn-gaps', steps[5])
        self.assertIn('origin/next', steps[5])

    def test_passthrough_focused_test_injects_mse_egl_and_roms(self):
        opts, extra = maven_queue.parse_wrapper_args(['-Dtest=TestCollisionLogic', 'test'])
        steps = maven_queue.build_suite_steps(opts, extra, ['-Dsonic1.rom.path=/roms/s1.gen'])
        self.assertEqual(len(steps), 1)
        cmd = steps[0]
        self.assertIn('-Dmse=off', cmd)
        self.assertIn('-Dopenggf.headless.gl=surfaceless-egl', cmd)
        self.assertIn('-Dtest=TestCollisionLogic', cmd)
        self.assertIn('-Dsonic1.rom.path=/roms/s1.gen', cmd)

    def test_passthrough_package_skip_tests_omits_roms_and_egl(self):
        opts, extra = maven_queue.parse_wrapper_args(['package', '-DskipTests'])
        steps = maven_queue.build_suite_steps(opts, extra, ['-Dsonic1.rom.path=/roms/s1.gen'])
        self.assertEqual(len(steps), 1)
        self.assertNotIn('-Dopenggf.headless.gl=surfaceless-egl', steps[0])
        self.assertNotIn('-Dsonic1.rom.path=/roms/s1.gen', steps[0])

    def test_discover_rom_flags_respects_no_roms_and_caller_override(self):
        with tempfile.TemporaryDirectory() as tmp:
            flags, summary = maven_queue.discover_rom_flags(
                Path(tmp), [], env={}, no_roms=True)
            self.assertEqual(flags, [])
            self.assertIn('--no-roms', summary)

            flags2, summary2 = maven_queue.discover_rom_flags(
                Path(tmp), ['-Dsonic1.rom.path=/custom/s1.gen'], env={})
            self.assertEqual(flags2, [])
            self.assertIn('sonic1.rom.path', summary2)

    def test_worktree_build_slot_acquires_and_releases_lock(self):
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            subprocess.run(['git', 'init', '-q', str(repo)], check=True)
            with maven_queue.worktree_build_slot(repo) as fd:
                self.assertIsInstance(fd, int)
                self.assertTrue((repo / '.git' / 'maven-worktree.lock').is_file())
                # Second acquisition in-process on same lock must time out immediately
                with self.assertRaises(TimeoutError):
                    with maven_queue.worktree_build_slot(repo, deadline=0):
                        pass
            # After exiting, lock can be acquired again cleanly
            with maven_queue.worktree_build_slot(repo) as fd2:
                self.assertIsInstance(fd2, int)

    def test_rom_inputs_exposes_expected_properties(self):
        props = rom_inputs.injected_properties()
        self.assertIn('sonic1.rom.path', props)
        self.assertIn('sonic2.rom.path', props)
        self.assertIn('s3k.rom.path', props)
        self.assertIn('soniccd.disc.path', props)


if __name__ == '__main__':
    unittest.main()
