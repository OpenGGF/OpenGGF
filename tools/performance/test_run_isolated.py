"""Regression checks for the P5 measurement isolation/ownership hazard."""
import importlib.util
import json
import os
from pathlib import Path
import selectors
import shlex
import signal
import sys
import tempfile
import subprocess
import unittest
from unittest.mock import Mock, patch

spec = importlib.util.spec_from_file_location('run_isolated', Path(__file__).with_name('run_isolated.py'))
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)
import diagnostic_process as processes


class TestMeasurementIsolation(unittest.TestCase):
    def test_benchmark_classpath_is_not_a_maven_launcher(self):
        self.assertFalse(module.interfering_command([
            '/usr/bin/java', '-cp', '/tmp/org.codehaus.plexus.classworlds.launcher.Launcher.jar',
            'com.openggf.tools.RuntimeEngineBenchmarkTool']))
        self.assertFalse(module.interfering_command([]))

    def test_standalone_gameplay_input_branch_probe_is_interference(self):
        self.assertTrue(module.interfering_command([
            'java', '-Xmx1g', '-XX:ActiveProcessorCount=2',
            '-Dopenggf.headless.gl=surfaceless-egl', '-cp',
            '/tmp/immutable-openggf-runtime.jar:/tmp/lwjgl.jar',
            'com.openggf.tools.GameplayInputBranchTool', '/tmp/rom.gen',
            's3k', 'lrz', '1', '320', 'sonic', 'tails', '/tmp/route.bk2']))
        self.assertTrue(module.interfering_command([
            'java', '--class-path=/tmp/openggf.jar', '--add-opens',
            'java.base/java.lang=ALL-UNNAMED',
            'com.openggf.tools.GameplayInputBranchTool']))
        self.assertFalse(module.interfering_command([
            'java', '-cp', '/tmp/com.openggf.tools.GameplayInputBranchTool.jar',
            'com.openggf.tools.RuntimeEngineBenchmarkTool']))
        for command in [
                ['java', '-cp', 'com.openggf.tools.GameplayInputBranchTool',
                 'com.example.OtherMain'],
                ['java', '-cp', '/tmp/openggf.jar', 'com.example.OtherMain',
                 'com.openggf.tools.GameplayInputBranchTool'],
                ['java', '-jar', '/tmp/tool.jar',
                 'com.openggf.tools.GameplayInputBranchTool'],
                ['java', '@launcher.args',
                 'com.openggf.tools.GameplayInputBranchTool'],
                ['java', '--source', '25',
                 'com.openggf.tools.GameplayInputBranchTool'],
                ['java', '--class-path']]:
            with self.subTest(command=command):
                self.assertFalse(module.interfering_command(command))

    def test_direct_compiler_and_real_test_launchers_are_detected(self):
        for command in [['/usr/bin/javac', 'Probe.java'],
                        ['java', 'org.codehaus.plexus.classworlds.launcher.Launcher', 'compile'],
                        ['java', '-jar', '/tmp/surefirebooter-123.jar'],
                        ['/tmp/asprof', 'collect']]:
            with self.subTest(command=command):
                self.assertTrue(module.interfering_command(command))

    @unittest.skipUnless(os.name == 'posix', 'POSIX process groups')
    def test_changed_session_identity_cannot_signal_a_foreign_group(self):
        process = Mock(pid=123)
        process.poll.return_value = None
        with patch.object(processes.os, 'getpgid', return_value=124), patch.object(processes.os, 'killpg') as kill:
            with self.assertRaisesRegex(RuntimeError, 'identity changed'):
                processes.stop_owned_group(process)
            kill.assert_not_called()

    @unittest.skipUnless(os.name == 'posix', 'POSIX process groups')
    def test_unresponsive_owned_session_has_bounded_cleanup(self):
        process = Mock(pid=123)
        process.poll.return_value = None
        process.wait.side_effect = [subprocess.TimeoutExpired('owned', 10), 0]
        with patch.object(processes.os, 'getpgid', return_value=123), patch.object(processes.os, 'killpg') as kill:
            processes.stop_owned_group(process)
            self.assertEqual(kill.call_args_list[0].args, (123, signal.SIGTERM))
            self.assertEqual(kill.call_args_list[1].args, (123, signal.SIGKILL))
            process.wait.assert_any_call(timeout=10)


    def test_windows_tree_cleanup_includes_descendants_and_falls_back_to_kill(self):
        process = Mock(pid=123)
        process.poll.return_value = None
        with patch.object(processes.os, 'name', 'nt'), patch.object(subprocess, 'run', side_effect=OSError) as taskkill:
            processes.stop_owned_group(process)
        self.assertEqual(['taskkill', '/PID', '123', '/T', '/F'], taskkill.call_args.args[0])
        process.kill.assert_called_once()
        process.wait.assert_called_once()


def controlled_measurement(root, *args):
    """A private test worker replaces /proc only. Real jobs on the host must remain untouched."""
    module.interfering_processes = lambda: [{'pid': 999}] if Path(root, 'interference').exists() else []
    return module.measure(root, *args)


@unittest.skipUnless(sys.platform.startswith('linux'), 'Linux OS lease regression')
class ExclusiveRunner(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory(prefix='ggf-isolation-')
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.git('init', '-b', 'main')
        self.audit = self.root / 'audit.json'
        # Only the scheduler is a stand-in. Use real tree/activity locks,
        # subprocesses and lease inheritance, without reserving the host.
        scheduler = self.root / 'agent-run'
        scheduler.write_text(f'#!{sys.executable}\n' + """
import fcntl, json, os, subprocess, sys
from pathlib import Path
boundary = sys.argv.index('--')
options = sys.argv[1:boundary]
stage = options[options.index('--label')+1].removeprefix('runtime-performance-')
assert ('--exclusive' in options) == (stage == 'measurement')
if stage == 'measurement':
    assert options[options.index('--vram')+1] == '128M'
else:
    assert '--vram' not in options
assert '--java-cores' not in options
estimate = {'prepare': '3s', 'measurement': '2s', 'analyse': '4s'}[stage]
for name, expected in [('--cores','2'), ('--mem','1G'), ('--est',estimate)]:
    assert options[options.index(name)+1] == expected
with open('.git/maven-worktree.lock') as tree:
    try: fcntl.flock(tree,fcntl.LOCK_EX|fcntl.LOCK_NB)
    except BlockingIOError: pass
    else: raise AssertionError('no tree lock at queue boundary')
with open('.git/maven-build-intent.lock', 'a+') as intent:
    fcntl.flock(intent,fcntl.LOCK_EX|fcntl.LOCK_NB)
with open('admission', 'a+') as lease:
    fcntl.flock(lease,fcntl.LOCK_EX)
    lease.write(stage+'\\n')
    lease.flush()
    os.environ['AGENT_RUN_LEASE_FD'] = str(lease.fileno())
    raise SystemExit(subprocess.call(sys.argv[boundary+1:], pass_fds=(lease.fileno(),), start_new_session=True))
""")
        scheduler.chmod(0o700)
        self.env = dict(os.environ, PATH=str(self.root) + os.pathsep + os.environ['PATH'])
        self.env.pop('AGENT_RUN_LEASE_FD', None)

    def git(self, *args):
        subprocess.run(['git', *args], cwd=self.root, check=True, capture_output=True)

    def start(self, payload='pass', *options):
        script = f"""
import sys
sys.path.insert(0, {str(Path(__file__).resolve().parent)!r})
from test_run_isolated import module, controlled_measurement
module.measure = controlled_measurement
raise SystemExit(module.main())
"""
        proc = subprocess.Popen([sys.executable, '-Bu', '-c', script, '--audit-report', str(self.audit),
                                 '--cores', '2', '--mem', '1G', '--vram', '128M', '--estimate-seconds', '1.3',
                                 *options, '--', sys.executable, '-c', payload],
                                cwd=self.root, env=self.env, stdout=subprocess.PIPE,
                                stderr=subprocess.STDOUT, text=True)
        self.addCleanup(self.stop, proc)
        return proc

    @staticmethod
    def stop(process):
        if process.poll() is None:
            process.terminate()
            process.communicate(timeout=10)

    def waiting(self, proc, reason):
        with selectors.DefaultSelector() as reader:
            reader.register(proc.stdout, selectors.EVENT_READ)
            self.assertTrue(reader.select(timeout=5), 'Worker did not reach lock wait')
            self.assertIn(reason, proc.stdout.readline())
        self.assertIsNone(proc.poll())

    def test_busy_own_tree_waits_outside_shared_queue(self):
        from maven_queue import worktree_build_slot
        with worktree_build_slot(self.root):
            proc = self.start()
            self.waiting(proc, 'Waiting for worktree build/test lock')
            self.assertFalse((self.root / 'admission').exists())
        output, _ = proc.communicate(timeout=10)
        self.assertEqual(0, proc.returncode, output)

    def test_active_build_drains_after_admission_and_idle_peer_does_not_block(self):
        from maven_queue import worktree_build_slot
        self.git('-c', 'user.name=OpenGGF test fixture', '-c', 'user.email=noreply@openai.com',
                 'commit', '--allow-empty', '-m', 'test: isolated lease fixture')
        peer = self.root / '.worktrees' / 'peer'
        self.git('worktree', 'add', '--detach', str(peer), 'HEAD')
        with worktree_build_slot(peer):
            with module.build_activity_slot(peer):
                proc = self.start("""
import fcntl, os
os.fstat(int(os.environ['AGENT_RUN_LEASE_FD']))
for name in ('admission', '.git/maven-worktree.lock', '.git/maven-build-activity.lock'):
    with open(name) as reader:
        try: fcntl.flock(reader, fcntl.LOCK_SH | fcntl.LOCK_NB)
        except BlockingIOError: pass
        else: raise AssertionError('lease not held exclusively: ' + name)
raise SystemExit(7)
""")
                self.waiting(proc, 'Waiting for active builds to finish')
                self.assertTrue((self.root / 'admission').exists())
                self.assertFalse(self.audit.exists())
            output, _ = proc.communicate(timeout=10)
            self.assertEqual(7, proc.returncode, output)
        report = json.loads(self.audit.read_text())
        self.assertEqual(7, report['exit_code'])
        self.assertTrue(report['exclusive_test_lease'])
        self.assertTrue(report['exclusive_build_activity_lease'])
        self.assertEqual(['measurement'], (self.root / 'admission').read_text().splitlines())

    def test_shared_work_brackets_only_a_successful_measurement(self):
        # Quoted arguments survive without invoking a shell. Shared work
        # must have its own lease and no exclusive activity lock.
        shared = """
import fcntl, os, sys
from pathlib import Path
os.fstat(int(os.environ['AGENT_RUN_LEASE_FD']))
with open('.git/maven-build-activity.lock', 'a+') as lock:
    fcntl.flock(lock, fcntl.LOCK_SH | fcntl.LOCK_NB)
Path(sys.argv[1]).write_text(str(Path('audit.json').exists()))
"""
        proc = self.start("from pathlib import Path; assert Path('setup done').read_text() == 'False'",
                          '--prepare', '3', shlex.join([sys.executable, '-c', shared, 'setup done']),
                          '--analyse', '4', shlex.join([sys.executable, '-c', shared, 'report done']))
        output, _ = proc.communicate(timeout=10)
        self.assertEqual(0, proc.returncode, output)
        self.assertEqual(['prepare', 'measurement', 'analyse'], (self.root / 'admission').read_text().splitlines())
        self.assertEqual('True', (self.root / 'report done').read_text())

    def test_first_failed_stage_stops_admission_and_preserves_timing_verdict(self):
        for failed in ('prepare', 'measurement', 'analyse'):
            with self.subTest(failed=failed):
                def payload(stage):
                    return 'raise SystemExit(9)' if stage == failed else 'pass'

                proc = self.start(payload('measurement'),
                                  '--prepare', '3', shlex.join([sys.executable, '-c', payload('prepare')]),
                                  '--analyse', '4', shlex.join([sys.executable, '-c', payload('analyse')]))
                output, _ = proc.communicate(timeout=10)
                self.assertEqual(9, proc.returncode, output)
                stages = ['prepare', 'measurement', 'analyse']
                self.assertEqual(stages[:stages.index(failed) + 1], (self.root / 'admission').read_text().splitlines())
                (self.root / 'admission').write_text('')
                if failed == 'prepare':
                    self.assertFalse(self.audit.exists())
                else:
                    self.assertEqual(9 if failed == 'measurement' else 0, json.loads(self.audit.read_text())['exit_code'])

    def test_invalid_analysis_stops_before_preparation(self):
        for seconds, command in [('0', 'pass'), ('4', ' '), ('4', '"'), ('4', 'agent-run -- true'),
                                 ('4', 'python3 tools/testing/maven_queue.py test'),
                                 ('4', 'python3 -B tools/testing/maven_queue.py --batch TestCollisionLogic')]:
            with self.subTest(command=command):
                proc = self.start('pass', '--prepare', '3', 'true', '--analyse', seconds, command)
                output, _ = proc.communicate(timeout=10)
                self.assertEqual(2, proc.returncode, output)
                self.assertFalse((self.root / 'admission').exists())

    def test_short_measurement_wakes_on_exit_between_guard_samples(self):
        # A half-second sleep after the last sample held both exclusive
        # leases unnecessarily. Exercise a real child without a timing bound.
        with (self.root / 'lease').open('w') as lease:
            os.set_inheritable(lease.fileno(), True)
            with patch.dict(os.environ, AGENT_RUN_LEASE_FD=str(lease.fileno())), \
                    patch.object(module, 'time', wraps=module.time) as clock, \
                    patch.object(module, 'interfering_processes', return_value=[]):
                self.assertEqual(0, module.measure(self.root, self.root, self.audit, sys.executable,
                                                   '-c', 'import time; time.sleep(.025)'))
                clock.sleep.assert_not_called()

    def test_interference_rejects_batch_and_reaps_owned_leader(self):
        proc = self.start("from pathlib import Path; import time; Path('interference').touch(); time.sleep(30)")
        output, _ = proc.communicate(timeout=10)
        self.assertNotEqual(0, proc.returncode)
        self.assertIn('Rejected timing batch', output)
        report = json.loads(self.audit.read_text())
        self.assertEqual([{'pid': 999}], report['interference'])
        self.assertFalse(Path('/proc', str(report['batch_pid'])).exists())

    def test_missing_scheduler_and_nested_reservations_fail_closed(self):
        args = ['--worktree', str(self.root), '--audit-report', str(self.audit), '--', 'never-executed']
        with patch.dict(os.environ, self.env, clear=True), patch('maven_queue._default_agent_run_bin', return_value=None), \
                patch('sys.stderr'):
            with self.assertRaises(SystemExit):
                module.main(args)
            with (self.root / 'lease').open('w') as lease:
                os.set_inheritable(lease.fileno(), True)
                os.environ['AGENT_RUN_LEASE_FD'] = str(lease.fileno())
                with self.assertRaises(SystemExit):
                    module.main(args)
        self.assertFalse(self.audit.exists())


if __name__ == '__main__':
    unittest.main()
