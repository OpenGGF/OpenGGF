"""Exercise the shared Maven queue with real competing processes, without Java."""
import os
import json
import errno
from contextlib import redirect_stdout
from io import StringIO
from pathlib import Path
import subprocess
import sys
import tempfile
import shutil
import time
from types import SimpleNamespace
import unittest
from unittest.mock import patch

TOOLS = Path(__file__).resolve().parent


class MachineCapacityTests(unittest.TestCase):
    def test_inherited_budget_takes_precedence_over_machine_status(self):
        import maven_queue as queue

        with patch.object(queue, 'machine_lease_fd', return_value=12), \
                patch.object(queue.os, 'pread', return_value=b'{"mem": 1234, "cores": 6}', create=True), \
                patch.object(queue.subprocess, 'check_output') as status:
            self.assertEqual((1234, 6), queue.machine_capacity())
        status.assert_not_called()

    def test_machine_memory_headline_is_rounded_down_with_headroom(self):
        import maven_queue as queue
        from maven_resources import GIB

        with patch.object(queue.sys, 'platform', 'linux'), \
                patch.object(queue, 'machine_lease_fd', return_value=None), \
                patch.object(queue.shutil, 'which', return_value='/bin/agent-run'), \
                patch.object(queue.subprocess, 'check_output',
                             return_value='Machine budget 28 cores / 24.4G  |  Live headroom 5G\n'):
            self.assertEqual((23 * GIB, 28), queue.machine_capacity())


class QueueTests(unittest.TestCase):
    def setUp(self):
        self.mode = patch.dict(os.environ, {"OPENGGF_MAVEN_QUEUE": "serial"})
        self.mode.start()
        self.addCleanup(self.mode.stop)
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name) / 'repo'
        self.root.mkdir()
        self.git('init', '-q')
        (self.root / '.git/info/exclude').write_text('target/\n')
        self.git('-c', 'user.name=Test', '-c', 'user.email=test@example.com',
                 'commit', '--allow-empty', '-qm', 'initial')
        self.linked = Path(self.temp.name) / 'linked'
        self.git('worktree', 'add', '--detach', '-q', str(self.linked))
        self.processes = []
        self.addCleanup(self.stop_processes)

    def git(self, *args):
        subprocess.run(['git', *args], cwd=self.root, check=True, capture_output=True)

    def stop_processes(self):
        for process in self.processes:
            if process.poll() is None:
                process.kill()
            process.communicate(timeout=5)

    def launch(self, name, root=None, resource_snapshot=(100 * 1024**3, 128, 0),
               estimate=900, aging_seconds=300, realised_rss=0, reservation=None, clock=None, small_job=False):
        code = '''
import sys, time, json
from pathlib import Path
sys.path.insert(0, sys.argv[1])
from maven_queue import maven_slot, handle_termination
import maven_resources, maven_schedule
if sys.argv[9]:
    import maven_queue
    from types import SimpleNamespace
    maven_queue.time = SimpleNamespace(
        monotonic=lambda: float(Path(sys.argv[9]).read_text()), sleep=time.sleep, time=time.time)
maven_schedule.AGING_SECONDS = float(sys.argv[6])
maven_resources.snapshot = lambda: json.loads(sys.argv[4])
if float(sys.argv[7]):
    # Stand-in for a grown Maven tree: one descendant with this RSS.
    maven_resources.tree_usage = lambda pid, proc=None: {(1, 1): (float(sys.argv[7]), 0.0)}
root, marker = map(Path, sys.argv[2:4])
try:
    with handle_termination(), maven_slot(root, estimate=float(sys.argv[5]),
                                         reservation=json.loads(sys.argv[8]), small_job=sys.argv[10] == "True"):
        marker.with_suffix('.started').touch()
        while not marker.with_suffix('.release').exists():
            time.sleep(.02)
except KeyboardInterrupt:
    sys.exit(130)
'''
        marker = Path(self.temp.name) / name
        process = subprocess.Popen([sys.executable, '-c', code, str(TOOLS),
                                    str(root or self.root), str(marker), json.dumps(resource_snapshot),
                                    str(estimate), str(aging_seconds), str(realised_rss), json.dumps(reservation),
                                    str(clock) if clock is not None else '', str(small_job)],
                                   stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        self.processes.append(process)
        return process, marker

    def wait_started(self, process, marker):
        deadline = time.monotonic() + 5
        while not marker.with_suffix('.started').exists():
            if process.poll() is not None:
                self.fail(process.communicate()[0])
            if time.monotonic() > deadline:
                self.fail('Queued process did not acquire its slot')
            time.sleep(.02)

    def wait_queued(self, count):
        deadline = time.monotonic() + 5
        while len(list((self.root / '.git/maven-waiters').glob('*.request'))) < count:
            if time.monotonic() > deadline:
                self.fail('Requests were not published to the scheduler')
            time.sleep(.02)

    def launch_cleanup(self, root=None):
        root = root or self.linked
        run = root / 'target/category-tests/20261007T120000Z-00000000'
        run.mkdir(parents=True)
        (run / 'plan.json').write_text('{}')
        code = '''
import sys
from pathlib import Path
sys.path.insert(0, sys.argv[1])
from category_artifacts import acknowledge_run
from maven_queue import handle_termination
with handle_termination():
    acknowledge_run(Path(sys.argv[2]), sys.argv[3])
'''
        process = subprocess.Popen([sys.executable, '-c', code, str(TOOLS), str(root), run.name],
                                   stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        self.processes.append(process)
        return process, run

    def test_retained_worktree_lock_releases_shared_admission_between_batches(self):
        code = '''
import sys, time
from pathlib import Path
sys.path.insert(0, sys.argv[1])
from maven_queue import maven_slot, worktree_build_slot
import maven_schedule
maven_schedule.AGING_SECONDS = .1
root, marker = map(Path, sys.argv[2:4])
with worktree_build_slot(root) as tree_fd:
    for number in (1, 2):
        with maven_slot(root, estimate=30, tree_fd=tree_fd):
            marker.with_name(marker.name + f'-{number}').with_suffix('.started').touch()
            while not marker.with_suffix(f'.{number}.release').exists():
                time.sleep(.02)
        marker.with_suffix(f'.{number}.released').touch()
        if number == 1:
            while not marker.with_suffix('.next').exists():
                time.sleep(.02)
'''
        marker = Path(self.temp.name) / 'batched'
        process = subprocess.Popen([sys.executable, '-c', code, str(TOOLS), str(self.root), str(marker)],
                                   stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        self.processes.append(process)
        self.wait_started(process, marker.with_name(marker.name + '-1'))
        same, same_marker = self.launch('same-tree', estimate=30, aging_seconds=.1)
        self.wait_queued(1)
        other, other_marker = self.launch('other-tree', self.linked, estimate=30)
        self.wait_queued(2)
        time.sleep(.2)  # Aged same-tree waiters cannot prevent their holder resuming.
        marker.with_suffix('.1.release').touch()
        self.wait_started(other, other_marker)
        self.assertFalse(same_marker.with_suffix('.started').exists())
        marker.with_suffix('.next').touch()
        self.wait_queued(2)
        self.assertFalse(marker.with_name(marker.name + '-2').with_suffix('.started').exists())
        other_marker.with_suffix('.release').touch()
        other.wait(timeout=5)
        self.wait_started(process, marker.with_name(marker.name + '-2'))
        self.assertFalse(same_marker.with_suffix('.started').exists())
        marker.with_suffix('.2.release').touch()
        self.assertEqual(0, process.wait(timeout=5), process.communicate()[0])
        self.wait_started(same, same_marker)
        same_marker.with_suffix('.release').touch()
        self.assertEqual(0, same.wait(timeout=5))

    def test_retained_descriptor_must_belong_to_the_requested_worktree(self):
        from maven_queue import maven_slot
        with (self.root / 'unrelated-file').open('w+b') as unrelated:
            with self.assertRaisesRegex(ValueError, 'worktree'):
                with maven_slot(self.root, tree_fd=unrelated.fileno()):
                    self.fail('foreign lease accepted')
        for descriptor in (True, -1, '1'):
            with self.subTest(descriptor=descriptor), self.assertRaises(ValueError):
                with maven_slot(self.root, tree_fd=descriptor):
                    self.fail('invalid lease accepted')

    def test_retained_continuation_uses_credit_against_a_real_competing_process(self):
        self.assert_retained_continuation_priority()

    @unittest.skipUnless(sys.platform == 'linux', 'Linux resource admission')
    def test_resource_aware_retained_continuation_preserves_priority_against_foreign_probe(self):
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        self.git('config', 'openggf.mavenMaxRuns', '1')
        self.assert_retained_continuation_priority()

    def assert_retained_continuation_priority(self):
        import maven_queue as queue
        code = '''
import sys, time
from pathlib import Path
from types import SimpleNamespace
sys.path.insert(0, sys.argv[1])
import maven_queue as queue
import maven_resources
from maven_schedule import ServiceCredit
maven_resources.snapshot = lambda: (100 * 1024**3, 128, 0)
root, marker, clock = map(Path, sys.argv[2:5])
queue.time = SimpleNamespace(monotonic=lambda: float(clock.read_text()), sleep=time.sleep, time=time.time)
credit = ServiceCredit()
with queue.worktree_build_slot(root) as tree_fd:
    for number in (1, 2):
        with queue.maven_slot(root, estimate=45, tree_fd=tree_fd,
                              service_credit=credit, kind='category'):
            marker.with_name(marker.name + f'-{number}').with_suffix('.started').touch()
            while not marker.with_suffix(f'.{number}.release').exists():
                time.sleep(.02)
        marker.with_suffix('.credit').write_text(str(credit.seconds))
        if number == 1:
            marker.with_name(marker.name + '-between').with_suffix('.started').touch()
            while not marker.with_suffix('.next').exists():
                time.sleep(.02)
'''
        clock = Path(self.temp.name) / 'clock'
        def advance(now):
            replacement = clock.with_suffix('.next')
            replacement.write_text(str(now))
            replacement.replace(clock)
        advance(1000)
        marker = Path(self.temp.name) / 'credited-batches'
        with (self.root / '.git/maven-queue.lock').open('a+b') as legacy:
            self.assertTrue(queue._acquire(legacy))
            process = subprocess.Popen([sys.executable, '-c', code, str(TOOLS),
                                        str(self.root), str(marker), str(clock)],
                                       stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
            self.processes.append(process)
            self.wait_queued(1)
            advance(4600)
            queue._unlock(legacy)
            self.wait_started(process, marker.with_name(marker.name + '-1'))
            advance(4640)
            marker.with_suffix('.1.release').touch()
            self.wait_started(process, marker.with_name(marker.name + '-between'))
            self.assertEqual(260, float(marker.with_suffix('.credit').read_text()))
            with (self.root / '.git/maven-worktree.lock').open('a+b') as competing:
                self.assertFalse(queue._acquire(competing))
            self.assertTrue(queue._acquire(legacy))
            focused, focused_marker = self.launch('focused', self.linked, estimate=30, clock=clock)
            self.wait_queued(1)
            marker.with_suffix('.next').touch()
            self.wait_queued(2)
            advance(4680)
            queue._unlock(legacy)
            self.wait_started(process, marker.with_name(marker.name + '-2'))
            self.assertFalse(focused_marker.with_suffix('.started').exists())
            advance(4720)
            marker.with_suffix('.2.release').touch()
            self.assertEqual(0, process.wait(timeout=5), process.communicate()[0])
            self.assertEqual(260, float(marker.with_suffix('.credit').read_text()))
            self.wait_started(focused, focused_marker)
            advance(4750)
            focused_marker.with_suffix('.release').touch()
            self.assertEqual(0, focused.wait(timeout=5), focused.communicate()[0])
        rows = [json.loads(line) for line in
                (self.root / '.git/maven-queue-log.jsonl').read_text().splitlines()]
        self.assertEqual([(3600, 40), (40, 40)],
                         [(row['waitSeconds'], row['holdSeconds']) for row in rows
                          if row['kind'] == 'category'])
        expected_mode = 'resource-aware' if os.environ['OPENGGF_MAVEN_QUEUE'] == 'auto' else 'serial'
        self.assertEqual({expected_mode}, {row['mode'] for row in rows})
        self.assertEqual([], list((self.root / '.git/maven-waiters').glob('*.request')))

    def test_service_credit_preserves_actual_wait_telemetry_and_charges_interrupted_service(self):
        import maven_queue as queue
        from maven_schedule import ServiceCredit
        common = self.root / '.git'
        credit = ServiceCredit(250)
        clock = [1000]
        output = StringIO()
        with (common / 'maven-queue.lock').open('a+b') as legacy:
            self.assertTrue(queue._acquire(legacy))
            def release_after_wait(_delay):
                records = list((common / 'maven-waiters').glob('*.request'))
                self.assertEqual(1, len(records))
                record = json.loads(records[0].read_bytes()[1:])
                self.assertEqual(750, record['enqueued'])
                clock[0] = 1010
                queue._unlock(legacy)
            with patch.object(queue, 'time', SimpleNamespace(
                    monotonic=lambda: clock[0], sleep=release_after_wait, time=time.time)), redirect_stdout(output):
                with self.assertRaisesRegex(RuntimeError, 'interrupted batch'):
                    with queue.maven_slot(self.root, service_credit=credit):
                        clock[0] = 1050
                        raise RuntimeError('interrupted batch')
        self.assertEqual(220, credit.seconds)
        row, = map(json.loads, (common / 'maven-queue-log.jsonl').read_text().splitlines())
        self.assertEqual('interrupted', row['outcome'])
        self.assertEqual(10, row['waitSeconds'])
        self.assertEqual(40, row['holdSeconds'])
        self.assertIn('Waiting for Maven slot (0s;', output.getvalue())
        self.assertIn('waited 10s)', output.getvalue())
        self.assertEqual([], list((common / 'maven-waiters').glob('*.request')))
        self.assertEqual([], list((common / 'maven-running').glob('*.lease')))
        with queue.maven_slot(self.root):
            pass

    def test_cancelled_wait_does_not_earn_credit_or_release_retained_tree(self):
        import maven_queue as queue
        from maven_schedule import ServiceCredit
        common = self.root / '.git'
        credit = ServiceCredit(250)
        clock = [1000]
        def cancel_after_wait(_delay):
            clock[0] = 4600
            raise KeyboardInterrupt
        with queue.worktree_build_slot(self.root) as tree_fd:
            with (common / 'maven-queue.lock').open('a+b') as legacy:
                self.assertTrue(queue._acquire(legacy))
                with patch.object(queue, 'time', SimpleNamespace(
                        monotonic=lambda: clock[0], sleep=cancel_after_wait, time=time.time)):
                    with self.assertRaises(KeyboardInterrupt):
                        with queue.maven_slot(self.root, tree_fd=tree_fd, service_credit=credit):
                            self.fail('blocked request admitted')
            self.assertEqual(250, credit.seconds)
            with (common / 'maven-worktree.lock').open('a+b') as competing:
                self.assertFalse(queue._acquire(competing))
            self.assertEqual([], list((common / 'maven-waiters').glob('*.request')))
        row, = map(json.loads, (common / 'maven-queue-log.jsonl').read_text().splitlines())
        self.assertEqual('cancelled-waiting', row['outcome'])
        self.assertEqual(3600, row['waitSeconds'])
        self.assertEqual(0, row['holdSeconds'])
        with queue.maven_slot(self.root):
            pass

    def test_vanished_foreign_metadata_during_probe_does_not_block_aged_serial_waiter(self):
        import maven_queue as queue
        from maven_schedule import WaitingRequest, AGING_SECONDS
        common = self.root / '.git'
        metadata = Path(subprocess.check_output(
            ['git', 'rev-parse', '--absolute-git-dir'], cwd=self.linked, text=True).strip())
        foreign_lock = metadata / 'maven-worktree.lock'
        foreign = WaitingRequest(common, dict(tree=str(foreign_lock), auto=False,
                estimate=30, enqueued=time.monotonic() - AGING_SECONDS - 1), queue._acquire)
        original = queue._open_lock
        probed = []
        def remove_metadata_during_open(stack, path):
            if path == foreign_lock:
                probed.append(path)
                shutil.rmtree(metadata)
            return original(stack, path)
        try:
            with patch.object(queue, '_open_lock', side_effect=remove_metadata_during_open):
                with queue.maven_slot(self.root) as leases:
                    self.assertTrue(leases)
                    # Admission still owns a real worktree lease; it did not
                    # merely ignore the vanished request and bypass locking.
                    with (common / 'maven-worktree.lock').open('a+b') as competing:
                        self.assertFalse(queue._acquire(competing))
            self.assertEqual([foreign_lock], probed)
            self.assertFalse(metadata.exists(), 'never recreate another worktree metadata directory')
            self.assertTrue(foreign.path.exists(), 'the foreign live waiting lease belongs to its owner')
        finally:
            foreign.remove()

    def test_own_metadata_disappearing_during_probe_remains_fatal(self):
        import maven_queue as queue
        import maven_schedule as schedule
        metadata = Path(subprocess.check_output(
            ['git', 'rev-parse', '--absolute-git-dir'], cwd=self.linked, text=True).strip())
        own_lock = metadata / 'maven-worktree.lock'
        original = queue._open_lock
        def remove_own_metadata(stack, path):
            if path == own_lock:
                shutil.rmtree(metadata)
            return original(stack, path)
        def probe_once(requests, now, fits, **kwargs):
            self.assertEqual(1, len(requests))
            fits(requests[0])
            self.fail('the current worktree cannot be skipped when its own lock disappears')
        with patch.object(queue, '_open_lock', side_effect=remove_own_metadata), \
                patch.object(schedule, 'select', side_effect=probe_once):
            with self.assertRaises(FileNotFoundError) as failure:
                with queue.maven_slot(self.linked):
                    self.fail('own missing worktree admitted')
        self.assertEqual(str(own_lock), failure.exception.filename)

    def test_foreign_lock_errors_with_existing_metadata_remain_fatal(self):
        import maven_queue as queue
        from maven_schedule import WaitingRequest, AGING_SECONDS
        common = self.root / '.git'
        metadata = Path(subprocess.check_output(
            ['git', 'rev-parse', '--absolute-git-dir'], cwd=self.linked, text=True).strip())
        foreign_lock = metadata / 'maven-worktree.lock'
        foreign = WaitingRequest(common, dict(tree=str(foreign_lock), auto=False,
                estimate=30, enqueued=time.monotonic() - AGING_SECONDS - 1), queue._acquire)
        original = queue._open_lock
        try:
            for error in (FileNotFoundError(errno.ENOENT, 'dangling lock target', str(foreign_lock)),
                          PermissionError(errno.EACCES, 'permission denied', str(foreign_lock)),
                          OSError(errno.EIO, 'I/O error', str(foreign_lock))):
                def failing_open(stack, path):
                    if path == foreign_lock:
                        raise error
                    return original(stack, path)
                with self.subTest(error=type(error).__name__), \
                        patch.object(queue, '_open_lock', side_effect=failing_open):
                    with self.assertRaises(type(error)) as failure:
                        with queue.maven_slot(self.root):
                            self.fail('an existing foreign worktree error was ignored')
                    self.assertIs(error, failure.exception)
                    self.assertTrue(metadata.is_dir())
        finally:
            foreign.remove()

    def test_foreign_metadata_inspection_permission_error_is_not_treated_as_vanished(self):
        import maven_queue as queue
        from maven_schedule import WaitingRequest, AGING_SECONDS
        common = self.root / '.git'
        metadata = Path(subprocess.check_output(
            ['git', 'rev-parse', '--absolute-git-dir'], cwd=self.linked, text=True).strip())
        foreign_lock = metadata / 'maven-worktree.lock'
        foreign = WaitingRequest(common, dict(tree=str(foreign_lock), auto=False,
                estimate=30, enqueued=time.monotonic() - AGING_SECONDS - 1), queue._acquire)
        original_open, original_stat = queue._open_lock, Path.stat
        denied = PermissionError(errno.EACCES, 'metadata inspection denied', str(metadata))
        def failing_open(stack, path):
            if path == foreign_lock:
                raise FileNotFoundError(errno.ENOENT, 'lock unavailable', str(path))
            return original_open(stack, path)
        def failing_stat(path, *args, **kwargs):
            if path == metadata:
                raise denied
            return original_stat(path, *args, **kwargs)
        try:
            with patch.object(queue, '_open_lock', side_effect=failing_open), \
                    patch.object(Path, 'stat', failing_stat):
                with self.assertRaises(PermissionError) as failure:
                    with queue.maven_slot(self.root):
                        self.fail('metadata inspection failure was ignored')
            self.assertIs(denied, failure.exception)
        finally:
            foreign.remove()

    def test_other_missing_file_is_fatal_even_if_foreign_metadata_also_disappeared(self):
        import maven_queue as queue
        from maven_schedule import WaitingRequest, AGING_SECONDS
        common = self.root / '.git'
        metadata = Path(subprocess.check_output(
            ['git', 'rev-parse', '--absolute-git-dir'], cwd=self.linked, text=True).strip())
        foreign_lock = metadata / 'maven-worktree.lock'
        foreign = WaitingRequest(common, dict(tree=str(foreign_lock), auto=False,
                estimate=30, enqueued=time.monotonic() - AGING_SECONDS - 1), queue._acquire)
        original = queue._open_lock
        missing = FileNotFoundError(errno.ENOENT, 'shared file unavailable', str(common / 'maven-queue.lock'))
        def failing_open(stack, path):
            if path == foreign_lock:
                shutil.rmtree(metadata)
                raise missing
            return original(stack, path)
        try:
            with patch.object(queue, '_open_lock', side_effect=failing_open):
                with self.assertRaises(FileNotFoundError) as failure:
                    with queue.maven_slot(self.root):
                        self.fail('a shared-file failure was ignored')
            self.assertIs(missing, failure.exception)
        finally:
            foreign.remove()

    @unittest.skipUnless(os.name == 'posix', 'POSIX open-file-description leases')
    def test_unowned_descriptor_cannot_bypass_a_foreign_worktree_holder(self):
        from contextlib import ExitStack
        from maven_queue import _execution_leases
        holder, marker = self.launch('holder')
        self.wait_started(holder, marker)
        lock = self.root / '.git/maven-worktree.lock'
        request = dict(tree=str(lock), auto=False)
        with lock.open('a+b') as unowned, ExitStack() as stack:
            import maven_schedule
            self.assertIs(maven_schedule.WORKTREE_BUSY,
                          _execution_leases(stack, self.root / '.git', request, {}, tree_fd=unowned.fileno()))
        self.assertIsNone(holder.poll())
        marker.with_suffix('.release').touch()

    @unittest.skipUnless(sys.platform == 'linux', 'Linux resource admission')
    def test_acknowledgment_overlaps_another_worktree_job(self):
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        holder, marker = self.launch('holder')
        self.wait_started(holder, marker)
        cleanup, run = self.launch_cleanup()
        output = cleanup.communicate(timeout=3)[0]
        self.assertEqual(0, cleanup.returncode, output)
        self.assertFalse(run.exists())
        self.assertIsNone(holder.poll())
        self.assertEqual([], list((self.root / '.git/maven-waiters').glob('*.request')))
        marker.with_suffix('.release').touch()

    @unittest.skipUnless(sys.platform == 'linux', 'Linux resource admission')
    def test_acknowledgment_waits_for_its_own_worktree(self):
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        holder, marker = self.launch('holder', self.linked)
        self.wait_started(holder, marker)
        cleanup, run = self.launch_cleanup()
        time.sleep(.3)
        self.assertIsNone(cleanup.poll())
        self.assertTrue(run.exists())
        marker.with_suffix('.release').touch()
        holder.wait(timeout=5)
        output = cleanup.communicate(timeout=3)[0]
        self.assertEqual(0, cleanup.returncode, output)
        self.assertFalse(run.exists())

    def test_acknowledgment_waits_for_legacy_exclusive_lock(self):
        from maven_queue import _try_lock, _unlock
        with (self.root / '.git/maven-queue.lock').open('a+b') as legacy:
            legacy.write(b'\0')
            legacy.flush()
            _try_lock(legacy)
            try:
                cleanup, run = self.launch_cleanup()
                time.sleep(.3)
                self.assertIsNone(cleanup.poll())
                self.assertTrue(run.exists())
            finally:
                _unlock(legacy)
            output = cleanup.communicate(timeout=3)[0]
            self.assertEqual(0, cleanup.returncode, output)
            self.assertFalse(run.exists())

    @unittest.skipUnless(os.name == 'posix', 'POSIX process termination')
    def test_cancelled_cleanup_releases_its_worktree_lock(self):
        from maven_queue import _try_lock, _unlock, _acquire
        git_dir = Path(subprocess.check_output(['git', 'rev-parse', '--absolute-git-dir'],
                                              cwd=self.linked, text=True).strip())
        with (self.root / '.git/maven-queue.lock').open('a+b') as legacy:
            legacy.write(b'\0')
            legacy.flush()
            _try_lock(legacy)
            try:
                cleanup, run = self.launch_cleanup()
                tree_path = git_dir / 'maven-worktree.lock'
                deadline = time.monotonic() + 3
                while not tree_path.exists():
                    self.assertLess(time.monotonic(), deadline)
                    time.sleep(.02)
                with tree_path.open('a+b') as tree:
                    # Wait until cleanup owns its local lock, blocked on compatibility.
                    while _acquire(tree):
                        _unlock(tree)
                        self.assertLess(time.monotonic(), deadline)
                        time.sleep(.02)
                    cleanup.terminate()
                    cleanup.communicate(timeout=3)
                    self.assertTrue(_acquire(tree))
                    _unlock(tree)
                    self.assertTrue(run.exists())
            finally:
                _unlock(legacy)

    def test_legacy_unregistered_lock_and_scheduler_remain_mutually_exclusive(self):
        from maven_queue import _try_lock, _unlock, _acquire
        with (self.root / '.git/maven-queue.lock').open('a+b') as legacy:
            legacy.write(b'\0')
            legacy.flush()
            _try_lock(legacy)
            try:
                process, marker = self.launch('new-client', self.linked, estimate=30)
                self.wait_queued(1)
                self.assertFalse(marker.with_suffix('.started').exists())
            finally:
                _unlock(legacy)
            self.wait_started(process, marker)
            self.assertFalse(_acquire(legacy))
            marker.with_suffix('.release').touch()
            process.wait(timeout=5)
            self.assertTrue(_acquire(legacy))
            _unlock(legacy)

    def test_short_run_overtakes_queued_full_suite(self):
        holder, first = self.launch('holder')
        self.wait_started(holder, first)
        large, full = self.launch('full', self.linked, estimate=900)
        self.wait_queued(1)
        small, focused = self.launch('focused', estimate=30)
        self.wait_queued(2)
        first.with_suffix('.release').touch()
        holder.wait(timeout=5)
        self.wait_started(small, focused)
        self.assertFalse(full.with_suffix('.started').exists())
        focused.with_suffix('.release').touch()
        small.wait(timeout=5)
        self.wait_started(large, full)
        full.with_suffix('.release').touch()
        large.wait(timeout=5)
        self.assertEqual([], list((self.root / '.git/maven-waiters').glob('*.request')))

    def test_aged_large_run_wins_before_new_short_run(self):
        holder, first = self.launch('holder', aging_seconds=.3)
        self.wait_started(holder, first)
        large, full = self.launch('full', self.linked, estimate=900, aging_seconds=.3)
        self.wait_queued(1)
        time.sleep(.4)
        small, focused = self.launch('focused', estimate=30, aging_seconds=.3)
        self.wait_queued(2)
        first.with_suffix('.release').touch()
        holder.wait(timeout=5)
        self.wait_started(large, full)
        self.assertFalse(focused.with_suffix('.started').exists())
        full.with_suffix('.release').touch()
        large.wait(timeout=5)
        self.wait_started(small, focused)
        focused.with_suffix('.release').touch()

    @unittest.skipUnless(sys.platform == 'linux', 'Linux resource admission')
    def test_aged_busy_worktree_allows_unrelated_backfill(self):
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        other = Path(self.temp.name) / 'other'
        self.git('worktree', 'add', '--detach', '-q', str(other))
        holder, first = self.launch('holder', aging_seconds=.5)
        self.wait_started(holder, first)
        blocked, waiting = self.launch('blocked', estimate=30, aging_seconds=.5)
        self.wait_queued(1)
        backfill, second = self.launch('backfill', self.linked, estimate=60, aging_seconds=.5)
        self.wait_started(backfill, second)
        self.assertFalse(waiting.with_suffix('.started').exists())
        time.sleep(.6)
        second.with_suffix('.release').touch()
        backfill.wait(timeout=5)
        later, third = self.launch('later', other, estimate=30, aging_seconds=.5)
        self.wait_started(later, third)
        self.assertFalse(waiting.with_suffix('.started').exists())
        self.assertIsNone(holder.poll())  # Aging never preempts running work.
        first.with_suffix('.release').touch()
        holder.wait(timeout=5)
        self.wait_started(blocked, waiting)
        self.wait_started(later, third)
        waiting.with_suffix('.release').touch()
        third.with_suffix('.release').touch()

    @unittest.skipUnless(sys.platform == 'linux', 'Linux resource admission')
    def test_two_lean_runs_fit_where_two_normal_runs_cannot(self):
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        snapshot = (10 * 1024**3, 32, 0)
        lean = (4 * 1024**3, 4)
        holder, first = self.launch('lean-one', resource_snapshot=snapshot, reservation=lean)
        self.wait_started(holder, first)
        normal, large = self.launch('normal', self.linked, resource_snapshot=snapshot)
        self.wait_queued(1)
        small, second = self.launch('lean-two', self.linked, resource_snapshot=snapshot, reservation=lean)
        self.wait_started(small, second)
        self.assertFalse(large.with_suffix('.started').exists())
        first.with_suffix('.release').touch()
        second.with_suffix('.release').touch()
        holder.wait(timeout=5)
        small.wait(timeout=5)
        self.wait_started(normal, large)
        large.with_suffix('.release').touch()

    @unittest.skipUnless(sys.platform == 'linux', 'Linux resource admission')
    def test_aged_resource_blocked_normal_run_still_drains_lean_backfill(self):
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        snapshot = (10 * 1024**3, 32, 0)
        lean = (4 * 1024**3, 4)
        other = Path(self.temp.name) / 'other'
        self.git('worktree', 'add', '--detach', '-q', str(other))
        holder, first = self.launch('lean-holder', resource_snapshot=snapshot, reservation=lean)
        self.wait_started(holder, first)
        normal, large = self.launch('aged-normal', self.linked, resource_snapshot=snapshot, aging_seconds=.3)
        self.wait_queued(1)
        time.sleep(.4)
        small, second = self.launch('lean-backfill', other, resource_snapshot=snapshot,
                                    reservation=lean, aging_seconds=.3)
        self.wait_queued(2)
        time.sleep(.3)
        self.assertFalse(second.with_suffix('.started').exists())
        first.with_suffix('.release').touch()
        holder.wait(timeout=5)
        self.wait_started(normal, large)
        self.assertFalse(second.with_suffix('.started').exists())
        large.with_suffix('.release').touch()
        normal.wait(timeout=5)
        self.wait_started(small, second)
        second.with_suffix('.release').touch()

    @unittest.skipUnless(sys.platform == 'linux', 'Linux resource admission')
    def test_one_backfill_across_competing_owners_survives_its_completion_then_head_runs(self):
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        gib = 1024 ** 3
        available = (14 * gib, 64, 0)
        small_budget = (4 * gib, 4)
        worktrees = [Path(self.temp.name) / name for name in ('small-a', 'small-b')]
        for root in worktrees:
            self.git('worktree', 'add', '--detach', '-q', str(root))
        holder, first = self.launch('holder', resource_snapshot=available, reservation=small_budget)
        self.wait_started(holder, first)
        head, large = self.launch('aged-head', self.linked, resource_snapshot=available,
                                  reservation=(12 * gib, 8), aging_seconds=.3)
        self.wait_queued(1)
        time.sleep(.4)
        candidates = [self.launch('candidate-' + str(index), root, resource_snapshot=available,
                     reservation=small_budget, estimate=30, aging_seconds=.3, small_job=True)
                      for index, root in enumerate(worktrees)]
        deadline = time.monotonic() + 5
        started = []
        while not started and time.monotonic() < deadline:
            started = [(process, marker) for process, marker in candidates
                       if marker.with_suffix('.started').exists()]
            time.sleep(.02)
        self.assertEqual(1, len(started))
        winner, completed = started[0]
        loser, waiting = next(item for item in candidates if item != started[0])
        time.sleep(.3)
        self.assertFalse(waiting.with_suffix('.started').exists(), 'only one owner may spend the allowance')
        records = [json.loads(path.read_bytes()[1:])
                   for path in (self.root / '.git/maven-waiters').glob('*.request')]
        aged_record = next(record for record in records if record['worktree'] == self.linked.name)
        ledger = json.loads((self.root / '.git/maven-backfill.json').read_text())
        self.assertEqual([aged_record['id']], ledger['used'])
        self.assertEqual('memory', aged_record['admission']['reason'])
        self.assertGreater(aged_record['admission']['memoryShortfallBytes'], 0)
        self.assertLess(abs(time.time() - aged_record['admission']['updated']), 3)
        completed.with_suffix('.release').touch()
        self.assertEqual(0, winner.wait(timeout=5))
        time.sleep(.4)
        self.assertFalse(waiting.with_suffix('.started').exists(), 'completed backfill cannot replenish allowance')
        self.assertFalse(large.with_suffix('.started').exists())
        first.with_suffix('.release').touch()
        self.assertEqual(0, holder.wait(timeout=5))
        self.wait_started(head, large)
        self.assertFalse(waiting.with_suffix('.started').exists())
        large.with_suffix('.release').touch()
        self.assertEqual(0, head.wait(timeout=5))
        self.wait_started(loser, waiting)
        waiting.with_suffix('.release').touch()
        self.assertEqual(0, loser.wait(timeout=5))

    @unittest.skipUnless(sys.platform == 'linux', 'Linux resource admission')
    def test_small_backfill_cannot_use_the_aged_heads_worktree(self):
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        available = (10 * 1024 ** 3, 32, 0)
        small_budget = (4 * 1024 ** 3, 4)
        holder, first = self.launch('holder', resource_snapshot=available, reservation=small_budget)
        self.wait_started(holder, first)
        head, large = self.launch('aged-head', self.linked, resource_snapshot=available, aging_seconds=.3)
        self.wait_queued(1)
        time.sleep(.4)
        small, waiting = self.launch('same-tree-small', self.linked, resource_snapshot=available,
                                     reservation=small_budget, estimate=30, aging_seconds=.3, small_job=True)
        self.wait_queued(2)
        time.sleep(.3)
        self.assertFalse(waiting.with_suffix('.started').exists())
        self.assertFalse((self.root / '.git/maven-backfill.json').exists())
        first.with_suffix('.release').touch()
        holder.wait(timeout=5)
        self.wait_started(head, large)
        self.assertFalse(waiting.with_suffix('.started').exists())
        large.with_suffix('.release').touch()
        head.wait(timeout=5)
        self.wait_started(small, waiting)
        waiting.with_suffix('.release').touch()

    @unittest.skipUnless(sys.platform == 'linux', 'Linux resource admission')
    def test_failed_backfill_ledger_commit_releases_candidate_leases_without_running(self):
        import maven_queue as queue
        import maven_resources as resources
        from maven_schedule import BackfillLedger, WaitingRequest, AGING_SECONDS
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        common = self.root / '.git'
        other = Path(self.temp.name) / 'small'
        self.git('worktree', 'add', '--detach', '-q', str(other))
        metadata = Path(subprocess.check_output(
            ['git', 'rev-parse', '--absolute-git-dir'], cwd=self.linked, text=True).strip())
        own_metadata = Path(subprocess.check_output(
            ['git', 'rev-parse', '--absolute-git-dir'], cwd=other, text=True).strip())
        budget = (4 * resources.GIB, 4)
        checked = []
        def inspect_and_cancel(_delay):
            with (own_metadata / 'maven-worktree.lock').open('a+b') as probe:
                self.assertTrue(queue._acquire(probe), 'failed commit must release worktree lease')
                queue._unlock(probe)
            records = [json.loads(path.read_bytes()[1:])
                       for path in (common / 'maven-waiters').glob('*.request')]
            own = next(record for record in records if record.get('worktree') == other.name)
            self.assertEqual('draining', own['admission']['reason'])
            checked.append(True)
            raise KeyboardInterrupt
        with patch.object(resources, 'snapshot', return_value=(10 * resources.GIB, 32, 0)), \
                redirect_stdout(StringIO()):
            with queue.maven_slot(self.root, reservation=budget):
                head = WaitingRequest(common, dict(tree=str(metadata / 'maven-worktree.lock'), auto=True,
                    reservation=[7 * resources.GIB, 8], estimate=900,
                    enqueued=time.monotonic() - AGING_SECONDS - 1), queue._acquire)
                try:
                    with patch.object(BackfillLedger, '_save', side_effect=OSError('no disk')), \
                            patch.object(queue.time, 'sleep', side_effect=inspect_and_cancel):
                        with self.assertRaises(KeyboardInterrupt):
                            with queue.maven_slot(other, estimate=30, reservation=budget, small_job=True):
                                self.fail('uncommitted backfill cannot execute')
                finally:
                    head.remove()
        self.assertEqual([True], checked)

    @unittest.skipUnless(sys.platform == 'linux', 'agent-run requires Linux')
    def test_cli_admits_machine_lease_before_worktree_and_passes_it_to_maven(self):
        tools = Path(self.temp.name) / 'bin'
        tools.mkdir()
        state = Path(self.temp.name) / 'state'
        slots = state / 'agent-run'
        slots.mkdir(parents=True)

        def fake_executable(name, body):
            executable = tools / name
            executable.write_text(f'#!{sys.executable}\n' + body)
            executable.chmod(0o755)

        fake_executable('agent-run', '''
import fcntl, os, sys
from pathlib import Path
options, command = sys.argv[1:sys.argv.index('--')], sys.argv[sys.argv.index('--') + 1:]
assert dict(zip(options[::2], options[1::2])) == {
    '--mem': str(5 * 1024**3), '--cores': '3', '--est': '600s', '--label': 'OpenGGF Maven'}
# The machine scheduler must run before any repository lock is taken.
with Path('.git/maven-worktree.lock').open('a') as tree:
    fcntl.flock(tree, fcntl.LOCK_EX | fcntl.LOCK_NB)
path = Path(os.environ['XDG_STATE_HOME']) / 'agent-run' / 'slot-0.lock'
fd = os.open(path, os.O_CREAT | os.O_RDWR, 0o600)
fcntl.flock(fd, fcntl.LOCK_EX)
os.set_inheritable(fd, True)
os.environ['AGENT_RUN_LEASE_FD'] = str(fd)
Path('agent-run-called').touch()
os.execv(command[0], command)
''')
        fake_executable('mvn', '''
import fcntl, os, sys
from pathlib import Path
assert sys.argv[1:] == ['-DskipTests', 'package'], sys.argv
fd = int(os.environ['AGENT_RUN_LEASE_FD'])
os.fstat(fd)
try:
    with Path(os.readlink(f'/proc/self/fd/{fd}')).open() as other:
        fcntl.flock(other, fcntl.LOCK_EX | fcntl.LOCK_NB)
except BlockingIOError:
    sys.exit(37)
sys.exit('machine lease was not held')
''')
        self.git('config', 'openggf.mavenMemoryGiB', '5')
        self.git('config', 'openggf.mavenCpuCores', '2.5')
        # An inherited string with a closed descriptor must not bypass admission.
        env = dict(os.environ, PATH=f'{tools}{os.pathsep}{os.environ["PATH"]}',
                   XDG_STATE_HOME=str(state), AGENT_RUN_LEASE_FD='424242')
        result = subprocess.run([sys.executable, str(TOOLS / 'maven_queue.py'),
                                 '-DskipTests', 'package'], cwd=self.root, env=env,
                                capture_output=True, text=True, timeout=5)
        self.assertEqual(37, result.returncode, result.stdout + result.stderr)
        self.assertTrue((self.root / 'agent-run-called').exists())

    def test_normal_cli_opt_out_and_auto_lean_share_the_expected_budget_contract(self):
        from contextlib import nullcontext
        import maven_queue as queue
        import maven_activity
        import maven_small
        import run_categories
        with patch.object(queue, 'maven_slot', return_value=nullcontext(None)) as slot, \
                patch.object(queue, 'worktree_build_slot', return_value=nullcontext(41)) as tree, \
                patch.object(maven_activity, 'build_activity_slot', return_value=nullcontext(())), \
                patch.object(run_categories, 'tree_state', return_value='unchanged'), \
                patch.object(run_categories, 'validate_preparation_contract') as contract, \
                patch.object(maven_small, 'automatic_lean', return_value=(['-Dtest=One', 'test', 'bounded'], {'SMALL': '1'})) as automatic, \
                patch('rom_inputs.rom_args', return_value=[]), \
                patch('category_artifacts.stop_process_tree'), \
                patch.object(queue.subprocess, 'Popen') as popen, redirect_stdout(StringIO()):
            popen.return_value.__enter__.return_value.wait.return_value = 0
            self.assertEqual(0, queue.main(['-Dtest=One', 'clean', 'test']))
            self.assertTrue(slot.call_args.kwargs['small_job'])
            self.assertEqual((4 * 1024 ** 3, 4), slot.call_args.kwargs['reservation'])
            self.assertEqual('focused-auto-lean', slot.call_args.kwargs['kind'])
            # One admission, entered with the worktree lease retained from compilation.
            self.assertEqual(1, slot.call_count)
            self.assertEqual(41, slot.call_args.kwargs['tree_fd'])
            self.assertEqual([['mvn', '-Dtest=One', 'clean', 'test-compile'],
                              ['mvn', '-Dtest=One', 'surefire:test', 'bounded']],
                             [call.args[0] for call in popen.call_args_list])
            self.assertEqual([None, {'SMALL': '1'}], [call.kwargs['env'] for call in popen.call_args_list])
            automatic.reset_mock()
            popen.reset_mock()
            tree.reset_mock()
            self.assertEqual(0, queue.main(['--normal', '-Dtest=One', 'test']))
            automatic.assert_not_called()
            tree.assert_not_called()
            self.assertFalse(slot.call_args.kwargs['small_job'])
            self.assertIsNone(slot.call_args.kwargs['reservation'])
            self.assertEqual(['mvn', '-Dtest=One', 'test'], popen.call_args.args[0])
            # An unsupported lifecycle keeps automatic qualification on the normal lane.
            contract.side_effect = ValueError('custom bound execution')
            popen.reset_mock()
            self.assertEqual(0, queue.main(['-Dtest=One', 'test']))
            self.assertEqual([['mvn', '-Dtest=One', 'test']], [call.args[0] for call in popen.call_args_list])
            self.assertIsNone(slot.call_args.kwargs['reservation'])
            self.assertFalse(slot.call_args.kwargs['small_job'])
            with self.assertRaisesRegex(ValueError, 'custom bound execution'):
                queue.main(['--lean', '-Dtest=One', 'test'])
            contract.side_effect = None
            automatic.return_value = None
            with patch.object(queue, 'lean_command', return_value=(['-Dtest=Heavy', 'test', 'bounded'], {'SMALL': '1'})):
                self.assertEqual(0, queue.main(['--lean', '-Dtest=Heavy', 'test']))
            self.assertFalse(slot.call_args.kwargs['small_job'])
            self.assertEqual((4 * 1024 ** 3, 4), slot.call_args.kwargs['reservation'])
            self.assertEqual(['mvn', '-Dtest=Heavy', 'surefire:test', 'bounded'], popen.call_args.args[0])
            with self.assertRaisesRegex(ValueError, 'mutually exclusive'):
                queue.main(['--normal', '--lean', '-Dtest=One', 'test'])
            with self.assertRaisesRegex(ValueError, 'mutually exclusive'):
                queue.main(['--lean', '--normal', '-Dtest=One', 'test'])

    def test_published_wait_reason_is_owner_authored_and_preserves_foreign_record(self):
        import maven_queue as queue
        from maven_schedule import WaitingRequest, AGING_SECONDS, TOOLING_REVISION
        common = self.root / '.git'
        metadata = Path(subprocess.check_output(
            ['git', 'rev-parse', '--absolute-git-dir'], cwd=self.linked, text=True).strip())
        foreign = WaitingRequest(common, dict(tree=str(metadata / 'maven-worktree.lock'), auto=False,
            estimate=30, enqueued=time.monotonic() - AGING_SECONDS - 1), queue._acquire)
        before = foreign.path.read_bytes()
        observed = []
        def cancel(_delay):
            records = [json.loads(path.read_bytes()[1:])
                       for path in (common / 'maven-waiters').glob('*.request') if path != foreign.path]
            observed.extend(records)
            raise KeyboardInterrupt
        try:
            with patch.object(queue.time, 'sleep', side_effect=cancel), redirect_stdout(StringIO()):
                with self.assertRaises(KeyboardInterrupt):
                    with queue.maven_slot(self.root):
                        self.fail('higher-priority foreign owner should enter first')
            self.assertEqual(before, foreign.path.read_bytes())
            self.assertEqual(1, len(observed))
            self.assertEqual(TOOLING_REVISION, observed[0]['toolingRevision'])
            self.assertEqual('priority', observed[0]['admission']['reason'])
            self.assertEqual(foreign.record['id'], observed[0]['admission']['blockedBy'])
        finally:
            foreign.remove()

    def test_linked_worktrees_wait_and_continue_without_task_registration(self):
        holder, first = self.launch('first')
        self.wait_started(holder, first)
        waiter, second = self.launch('second', self.linked)
        time.sleep(.3)
        self.assertIsNone(waiter.poll())
        self.assertFalse(second.with_suffix('.started').exists())
        first.with_suffix('.release').touch()
        self.assertEqual(0, holder.wait(timeout=5))
        self.wait_started(waiter, second)
        second.with_suffix('.release').touch()
        output = waiter.communicate(timeout=5)[0]
        self.assertEqual(0, waiter.returncode, output)
        self.assertIn('Waiting', output)
        # Persistent lock files are not ownership: the next process still runs.
        third, marker = self.launch('third')
        self.wait_started(third, marker)
        marker.with_suffix('.release').touch()
        self.assertEqual(0, third.wait(timeout=5))

    def test_cancelled_waiter_does_not_block_later_work(self):
        holder, first = self.launch('first')
        self.wait_started(holder, first)
        cancelled, second = self.launch('cancelled', self.linked)
        time.sleep(.2)
        cancelled.terminate()
        cancelled.wait(timeout=5)
        first.with_suffix('.release').touch()
        holder.wait(timeout=5)
        later, third = self.launch('later')
        self.wait_started(later, third)
        self.assertFalse(second.with_suffix('.started').exists())
        third.with_suffix('.release').touch()
        self.assertEqual(0, later.wait(timeout=5))

    def test_dead_holder_releases_os_lock_without_manual_cleanup(self):
        holder, first = self.launch('first')
        self.wait_started(holder, first)
        waiter, second = self.launch('second')
        holder.kill()
        holder.wait(timeout=5)
        self.wait_started(waiter, second)
        second.with_suffix('.release').touch()
        self.assertEqual(0, waiter.wait(timeout=5))

    @unittest.skipUnless(sys.platform == 'linux', 'Linux resource admission')
    def test_auto_allows_linked_worktrees_but_serializes_same_tree(self):
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        self.git('config', 'openggf.mavenMemoryGiB', '0.01')
        self.git('config', 'openggf.mavenCpuCores', '0.01')
        self.git('config', 'openggf.mavenHeadroomGiB', '0.01')
        first_process, first = self.launch('first')
        self.wait_started(first_process, first)
        second_process, second = self.launch('second', self.linked)
        self.wait_started(second_process, second)
        third_process, third = self.launch('third')
        time.sleep(.3)
        self.assertFalse(third.with_suffix('.started').exists())
        first.with_suffix('.release').touch()
        first_process.wait(timeout=5)
        self.wait_started(third_process, third)
        second.with_suffix('.release').touch()
        third.with_suffix('.release').touch()

    @unittest.skipUnless(sys.platform == 'linux', 'Linux resource admission')
    def test_auto_queues_when_memory_budget_cannot_fit(self):
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        self.git('config', 'openggf.mavenMemoryGiB', '1000000')
        process, marker = self.launch('too-large')
        time.sleep(.4)
        self.assertIsNone(process.poll())
        self.assertFalse(marker.with_suffix('.started').exists())

    @unittest.skipUnless(sys.platform == 'linux', 'Linux resource admission')
    def test_realised_usage_credit_admits_a_run_that_double_counting_blocked(self):
        # 15 GiB free: one 7 GiB reservation plus 2 GiB headroom fits; two do not,
        # unless the running job's own 3 GiB is credited instead of counted twice.
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        snapshot = (15 * 1024**3, 128, 0)
        for realised, admitted in ((0, False), (3 * 1024**3, True)):
            with self.subTest(realised=realised):
                holder, first = self.launch(f'holder-{realised}', resource_snapshot=snapshot,
                                            realised_rss=realised)
                self.wait_started(holder, first)
                waiter, second = self.launch(f'second-{realised}', self.linked, resource_snapshot=snapshot)
                if admitted:
                    self.wait_started(waiter, second)
                    second.with_suffix('.release').touch()
                    waiter.wait(timeout=5)
                else:
                    time.sleep(.5)
                    self.assertFalse(second.with_suffix('.started').exists())
                first.with_suffix('.release').touch()
                holder.wait(timeout=5)
                if not admitted:
                    self.wait_started(waiter, second)
                    second.with_suffix('.release').touch()
                    waiter.wait(timeout=5)
        self.assertEqual([], list((self.root / '.git/maven-running').glob('*.lease')))

    def test_finished_and_cancelled_requests_leave_one_telemetry_line_each(self):
        from maven_running import summarise
        holder, first = self.launch('holder', estimate=30)
        self.wait_started(holder, first)
        waiter, second = self.launch('cancelled', self.linked)
        self.wait_queued(1)
        waiter.terminate()
        waiter.wait(timeout=5)
        time.sleep(.3)  # Hold long enough to register at 0.1-second resolution.
        first.with_suffix('.release').touch()
        holder.wait(timeout=5)
        log = self.root / '.git/maven-queue-log.jsonl'
        deadline = time.monotonic() + 5
        while len(log.read_text().splitlines()) < 2 and time.monotonic() < deadline:
            time.sleep(.02)
        rows = sorted((json.loads(line) for line in log.read_text().splitlines()), key=lambda r: r['outcome'])
        self.assertEqual(['cancelled-waiting', 'completed'], [row['outcome'] for row in rows])
        self.assertEqual(0, rows[0]['holdSeconds'])
        self.assertGreater(rows[1]['holdSeconds'], 0)
        self.assertEqual({'maven'}, {row['kind'] for row in rows})
        self.assertNotIn('args', rows[1])
        self.assertIn('maven', summarise(self.root / '.git'))
        self.assertEqual([], list((self.root / '.git/maven-running').glob('*.lease')))

    @unittest.skipUnless(sys.platform == 'linux', 'Linux resource admission')
    def test_serial_holder_excludes_auto_request(self):
        holder, first = self.launch('serial')
        self.wait_started(holder, first)
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        waiter, second = self.launch('auto', self.linked)
        time.sleep(.3)
        self.assertFalse(second.with_suffix('.started').exists())
        self.assertIsNone(waiter.poll())

    @unittest.skipUnless(sys.platform == 'linux', 'Linux resource admission')
    def test_auto_ceiling_blocks_a_fourth_distinct_worktree(self):
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        trees = []
        for name in ('other', 'another'):
            trees.append(Path(self.temp.name) / name)
            self.git('worktree', 'add', '--detach', '-q', str(trees[-1]))
        holder, first = self.launch('first')
        self.wait_started(holder, first)
        second_process, second = self.launch('second', self.linked)
        self.wait_started(second_process, second)
        third_process, third = self.launch('third', trees[0])
        self.wait_started(third_process, third)
        fourth_process, fourth = self.launch('fourth', trees[1])
        time.sleep(.3)
        self.assertFalse(fourth.with_suffix('.started').exists())
        first.with_suffix('.release').touch()
        holder.wait(timeout=5)
        self.wait_started(fourth_process, fourth)
        for marker in (second, third, fourth):
            marker.with_suffix('.release').touch()

    @unittest.skipUnless(sys.platform == 'linux', 'Linux resource admission')
    def test_auto_holder_excludes_serial_request(self):
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        holder, first = self.launch('auto')
        self.wait_started(holder, first)
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'serial'
        waiter, second = self.launch('serial', self.linked)
        time.sleep(.3)
        self.assertFalse(second.with_suffix('.started').exists())
        first.with_suffix('.release').touch()
        holder.wait(timeout=5)
        self.wait_started(waiter, second)
        second.with_suffix('.release').touch()

    @unittest.skipUnless(sys.platform == 'linux', 'Linux inherited descriptor contract')
    def test_auto_killed_wrapper_retains_worktree_lease(self):
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        command, marker = self.launch_command('auto-killed')
        self.wait_started(command, marker)
        command.kill()
        command.wait(timeout=5)
        later, last = self.launch('same-tree', self.linked)
        time.sleep(.3)
        self.assertFalse(last.with_suffix('.started').exists())
        # Another tree may still use the second slot.
        other, other_marker = self.launch('other-tree')
        self.wait_started(other, other_marker)
        marker.with_suffix('.release').touch()
        self.wait_started(later, last)
        last.with_suffix('.release').touch()
        other_marker.with_suffix('.release').touch()

    @unittest.skipUnless(sys.platform == 'linux', 'Linux resource admission')
    def test_unavailable_counters_and_small_cpu_allocations_keep_serial_progress(self):
        os.environ['OPENGGF_MAVEN_QUEUE'] = 'auto'
        for index, snapshot in enumerate((None, (100 * 1024**3, 2, 0))):
            first_process, first = self.launch(f'fallback-{index}', resource_snapshot=snapshot)
            self.wait_started(first_process, first)
            second_process, second = self.launch(f'fallback-next-{index}', self.linked,
                                                  resource_snapshot=snapshot)
            time.sleep(.3)
            self.assertFalse(second.with_suffix('.started').exists())
            first.with_suffix('.release').touch()
            first_process.wait(timeout=5)
            self.wait_started(second_process, second)
            second.with_suffix('.release').touch()
            second_process.wait(timeout=5)

    def launch_command(self, name, category=False, exit_code=0, lean=False, args=None, root=None):
        """Run the real CLIs/runner, replacing only the Maven executable with a probe."""
        marker = Path(self.temp.name) / name
        self.addCleanup(marker.with_suffix('.release').touch)
        fake_maven = r"""
import json, os, sys, time
from pathlib import Path
marker = Path(sys.argv[1])
if sys.argv[3] in ('yes', 'lean') and 'test-compile' in sys.argv[4:]:
    marker.with_suffix('.prepared').write_text(json.dumps({'args': sys.argv[4:], 'pid': os.getpid(),
                                                          'mavenOpts': os.environ.get('MAVEN_OPTS')}))
    while marker.with_suffix('.hold-prep').exists():
        time.sleep(.02)
    print('preparation output', flush=True)
    failure = marker.with_suffix('.prep-exit')
    sys.exit(int(failure.read_text()) if failure.exists() else 0)
marker.with_suffix('.args').write_text(json.dumps({'cwd': str(Path.cwd()), 'args': sys.argv[4:],
                                                  'mavenOpts': os.environ.get('MAVEN_OPTS')}))
marker.with_suffix('.started').touch()
while not marker.with_suffix('.release').exists():
    time.sleep(.02)
for arg in sys.argv[4:]:
    if arg.startswith('-Dopenggf.surefire.reports='):
        reports = Path(arg.split('=', 1)[1])
        reports.mkdir(parents=True)
        (reports / 'TEST-probe.xml').write_text('<testsuite tests="1" failures="0" errors="0" skipped="0"><testcase classname="Probe" name="ran"/></testsuite>')
print('probe output', flush=True)
sys.exit(int(sys.argv[2]))
"""
        launcher = r"""
import sys, subprocess
from pathlib import Path
from unittest.mock import patch
sys.path.insert(0, sys.argv[1])
import maven_queue as queue
import maven_resources
maven_resources.snapshot = lambda: (100 * 1024**3, 128, 0)
import run_categories as runner
original = subprocess.Popen
marker, fake, code, category, lean, supplied_args = sys.argv[2:]
def probe(command, *args, **kwargs):
    if command[0] == 'mvn':
        command = [sys.executable, '-u', '-c', fake, marker, code,
                   'lean' if lean == 'yes' else category, *command[1:]]
    return original(command, *args, **kwargs)
try:
    with queue.handle_termination(), patch.object(subprocess, 'Popen', probe):
        if category == 'yes':
            runner.ROOT = Path.cwd()
            plan = dict(full=False, tests=['Probe.java'], guards=False, categories=['common'], inventory_count=1)
            with patch.object(runner, 'make_plan', return_value=plan), patch.object(runner, 'preflight'):
                result = runner.main(['--category', 'common', '--run', '--max-minutes', '0.05'])
        else:
            import json
            args = json.loads(supplied_args) if supplied_args != 'null' else ['-Dmse=off', '-Dprobe=spaces and $literal', 'test']
            if lean == 'yes':
                args = ['--lean', '-Dtest=TestProbe', *args]
            result = queue.main(args)
    sys.exit(result)
except KeyboardInterrupt:
    sys.exit(130)
"""
        process = subprocess.Popen([sys.executable, '-c', launcher, str(TOOLS), str(marker),
                                    fake_maven, str(exit_code), 'yes' if category else 'no', 'yes' if lean else 'no',
                                    json.dumps(args)],
                                   cwd=root or self.linked, stdout=subprocess.PIPE,
                                   stderr=subprocess.STDOUT, text=True)
        self.processes.append(process)
        return process, marker

    def test_build_cli_bypasses_another_worktrees_serial_test_queue(self):
        holder, first = self.launch('test-holder')
        self.wait_started(holder, first)
        args = ['-Dmse=off', '-Dprobe=spaces and $literal', 'clean', 'package', '-DskipTests']
        build, marker = self.launch_command('build', args=args, exit_code=7)
        self.wait_started(build, marker)
        self.assertIsNone(holder.poll())
        self.assertEqual([], list((self.root / '.git/maven-waiters').glob('*.request')))
        observed = json.loads(marker.with_suffix('.args').read_text())
        self.assertEqual(args, observed['args'])
        self.assertEqual(str(self.linked.resolve()), observed['cwd'])
        marker.with_suffix('.release').touch()
        output = build.communicate(timeout=5)[0]
        self.assertEqual(7, build.returncode, output)
        self.assertIn('probe output', output)
        self.assertNotIn('Maven slot acquired', output)
        first.with_suffix('.release').touch()

    def test_mod_launcher_build_bypasses_another_worktrees_test_queue(self):
        holder, first = self.launch('test-holder')
        self.wait_started(holder, first)
        args = ['-B', '-q', '-Dmse=off', '-DskipTests', 'compile',
                'dependency:build-classpath', '-Dmdep.outputFile=target/examples-classpath.txt']
        build, marker = self.launch_command('mod-build', args=args)
        self.wait_started(build, marker)
        self.assertIsNone(holder.poll())
        self.assertEqual([], list((self.root / '.git/maven-waiters').glob('*.request')))
        observed = json.loads(marker.with_suffix('.args').read_text())
        self.assertEqual(args, observed['args'])
        self.assertEqual(str(self.linked.resolve()), observed['cwd'])
        marker.with_suffix('.release').touch()
        output = build.communicate(timeout=5)[0]
        self.assertEqual(0, build.returncode, output)
        self.assertNotIn('Maven slot acquired', output)
        first.with_suffix('.release').touch()

    def test_mod_launcher_build_waits_for_its_own_worktree_test(self):
        holder, first = self.launch('same-tree-test', self.linked)
        self.wait_started(holder, first)
        build, marker = self.launch_command('mod-build', args=[
            '-DskipTests', 'compile', 'dependency:build-classpath'])
        time.sleep(.3)
        self.assertFalse(marker.with_suffix('.started').exists())
        first.with_suffix('.release').touch()
        holder.wait(timeout=5)
        self.wait_started(build, marker)
        marker.with_suffix('.release').touch()

    def test_compile_waits_for_its_own_worktree_test(self):
        holder, first = self.launch('same-tree-test', self.linked)
        self.wait_started(holder, first)
        build, marker = self.launch_command('compile', args=['compile'])
        time.sleep(.3)
        self.assertFalse(marker.with_suffix('.started').exists())
        first.with_suffix('.release').touch()
        holder.wait(timeout=5)
        self.wait_started(build, marker)
        marker.with_suffix('.release').touch()

    def test_test_waits_for_its_own_worktree_build(self):
        build, marker = self.launch_command('compile-holder', args=['test-compile'])
        self.wait_started(build, marker)
        test, last = self.launch('same-tree-test', self.linked)
        self.wait_queued(1)
        self.assertFalse(last.with_suffix('.started').exists())
        marker.with_suffix('.release').touch()
        build.wait(timeout=5)
        self.wait_started(test, last)
        last.with_suffix('.release').touch()

    def test_two_builds_in_one_worktree_serialize(self):
        build, first = self.launch_command('first-build', args=['compile'])
        self.wait_started(build, first)
        later, last = self.launch_command('second-build', args=['package', '-Dmaven.test.skip=true'])
        time.sleep(.3)
        self.assertFalse(last.with_suffix('.started').exists())
        first.with_suffix('.release').touch()
        build.wait(timeout=5)
        self.wait_started(later, last)
        last.with_suffix('.release').touch()

    @unittest.skipUnless(os.name == 'posix', 'POSIX SIGTERM and inherited descriptor contract')
    def test_build_cancellation_and_killed_parent_preserve_worktree_safety(self):
        for killed in (False, True):
            with self.subTest(killed=killed):
                build, first = self.launch_command(f'build-{killed}', args=['compile'])
                self.wait_started(build, first)
                build.kill() if killed else build.terminate()
                build.wait(timeout=5)
                later, last = self.launch_command(f'after-{killed}', args=['compile'])
                if killed:
                    time.sleep(.3)
                    self.assertFalse(last.with_suffix('.started').exists())
                    first.with_suffix('.release').touch()
                self.wait_started(later, last)
                last.with_suffix('.release').touch()
                later.wait(timeout=5)

    def write_pom(self, root=None, build=''):
        (root or self.linked).joinpath('pom.xml').write_text(
            '<project xmlns="http://maven.apache.org/POM/4.0.0"><modelVersion>4.0.0</modelVersion>'
            f'{build}</project>')

    def lock_free(self, path, shared=False):
        """Probe an OS lease from this process, releasing it immediately."""
        import fcntl
        with path.open('a+b') as stream:
            try:
                fcntl.flock(stream, (fcntl.LOCK_SH if shared else fcntl.LOCK_EX) | fcntl.LOCK_NB)
            except OSError:
                return False
            fcntl.flock(stream, fcntl.LOCK_UN)
            return True

    def test_lean_cli_compiles_normally_then_runs_prepared_tests_with_bounded_heaps(self):
        from maven_schedule import TOOLING_REVISION
        self.write_pom()
        rom = '-Ds3k.rom.path=/roms with spaces/S3 & K [!].gen'
        caller = ['-Dmse=off', '-Dprobe=spaces and $literal', rom, 'clean', 'test']
        process, marker = self.launch_command('lean-cli', lean=True, args=caller)
        self.wait_started(process, marker)
        prepared = json.loads(marker.with_suffix('.prepared').read_text())
        # Compilation is the caller's command and normal Maven environment.
        self.assertEqual(['-Dtest=TestProbe', *caller[:-1], 'test-compile'], prepared['args'])
        self.assertEqual(os.environ.get('MAVEN_OPTS'), prepared['mavenOpts'])
        invoked = json.loads(marker.with_suffix('.args').read_text())
        self.assertEqual('-Xmx1g', invoked['mavenOpts'])
        self.assertEqual(['-Dtest=TestProbe', *caller[:3], 'surefire:test'], invoked['args'][:5])
        self.assertNotIn('clean', invoked['args'])
        self.assertNotIn('test-compile', invoked['args'])
        self.assertIn('-Dsurefire.argLine=--enable-native-access=ALL-UNNAMED ${test.cds.argLine} ${mockito.agent.argLine} -Xmx1g', invoked['args'])
        self.assertIn('-Dsurefire.forkCount=1', invoked['args'])
        self.assertIn('-Dsurefire.reuseForks=true', invoked['args'])
        records = list((self.root / '.git/maven-running').glob('*.lease'))
        self.assertEqual(1, len(records))
        self.assertEqual(4 * 1024**3, json.loads(records[0].read_bytes()[1:])['memoryBytes'])
        self.assertEqual(TOOLING_REVISION, json.loads(records[0].read_bytes()[1:])['toolingRevision'])
        marker.with_suffix('.release').touch()
        output = process.communicate(timeout=5)[0]
        self.assertEqual(0, process.returncode, output)
        self.assertIn('budget 4 GiB/4 cores', output)
        self.assertIn('Compiling tests with normal Maven memory', output)
        rows = (self.root / '.git/maven-queue-log.jsonl').read_text().splitlines()
        self.assertEqual(['focused-lean'], [json.loads(row)['kind'] for row in rows])

    def test_lean_preparation_failure_launches_and_queues_nothing(self):
        self.write_pom()
        marker = Path(self.temp.name) / 'lean-fails'
        marker.with_suffix('.prep-exit').write_text('5')
        process, _ = self.launch_command('lean-fails', lean=True, exit_code=0)
        output = process.communicate(timeout=10)[0]
        self.assertEqual(5, process.returncode, output)
        self.assertIn('no tests launched', output)
        self.assertFalse(marker.with_suffix('.args').exists())
        self.assertFalse((self.root / '.git/maven-queue-log.jsonl').exists())

    def test_lean_failing_tests_return_their_status(self):
        self.write_pom()
        process, marker = self.launch_command('lean-red', lean=True, exit_code=7)
        self.wait_started(process, marker)
        marker.with_suffix('.release').touch()
        output = process.communicate(timeout=5)[0]
        self.assertEqual(7, process.returncode, output)
        self.assertIn('probe output', output)

    def test_lean_rejects_lifecycles_it_cannot_split(self):
        self.write_pom(build='<build><plugins><plugin><artifactId>custom</artifactId><executions><execution>'
                             '<id>bound</id><phase>process-test-classes</phase><goals><goal>x</goal></goals>'
                             '</execution></executions></plugin></plugins></build>')
        process, marker = self.launch_command('lean-bound', lean=True)
        output = process.communicate(timeout=10)[0]
        self.assertNotEqual(0, process.returncode)
        self.assertIn('--lean compiles before its bounded tests', output)
        self.assertFalse(marker.with_suffix('.prepared').exists())
        self.assertFalse(marker.with_suffix('.args').exists())

    @unittest.skipUnless(os.name == 'posix', 'POSIX flock probes')
    def test_lean_retains_worktree_across_stages_and_releases_activity_before_queueing(self):
        self.write_pom()
        holder, first = self.launch('holder')
        self.wait_started(holder, first)
        marker = Path(self.temp.name) / 'lean-staged'
        marker.with_suffix('.hold-prep').touch()
        process, _ = self.launch_command('lean-staged', lean=True)
        tree = self.root / '.git/worktrees/linked/maven-worktree.lock'
        activity = self.root / '.git/maven-build-activity.lock'
        deadline = time.monotonic() + 5
        while not marker.with_suffix('.prepared').exists():
            self.assertLess(time.monotonic(), deadline, 'preparation did not start')
            time.sleep(.02)
        # Compiling: own tree and shared build activity, but no test admission request.
        self.assertFalse(self.lock_free(tree))
        self.assertFalse(self.lock_free(activity))
        self.assertEqual([], list((self.root / '.git/maven-waiters').glob('*.request')))
        competitor, rival = self.launch_command('competitor', args=['compile'])
        # Ignored build output and Git metadata are not source edits.
        (self.linked / 'target').mkdir(exist_ok=True)
        (self.linked / 'target/generated.txt').write_text('output')
        (self.root / '.git/probe-output.txt').write_text('output')
        marker.with_suffix('.hold-prep').unlink()
        self.wait_queued(1)
        time.sleep(.3)
        self.assertEqual(1, len(list((self.root / '.git/maven-waiters').glob('*.request'))))
        self.assertTrue(self.lock_free(activity))
        self.assertFalse(self.lock_free(tree))
        self.assertFalse(rival.with_suffix('.started').exists())
        first.with_suffix('.release').touch()
        holder.wait(timeout=5)
        self.wait_started(process, marker)
        self.assertFalse(rival.with_suffix('.started').exists())
        marker.with_suffix('.release').touch()
        output = process.communicate(timeout=5)[0]
        self.assertEqual(0, process.returncode, output)
        self.wait_started(competitor, rival)
        rival.with_suffix('.release').touch()
        self.assertEqual(0, competitor.wait(timeout=5))

    def test_lean_source_edits_during_preparation_or_admission_launch_no_tests(self):
        self.write_pom()
        for stage in ('preparation', 'admission'):
            with self.subTest(stage=stage):
                holder, first = self.launch(f'holder-{stage}')
                self.wait_started(holder, first)
                marker = Path(self.temp.name) / f'lean-edit-{stage}'
                marker.with_suffix('.hold-prep').touch()
                process, _ = self.launch_command(f'lean-edit-{stage}', lean=True)
                deadline = time.monotonic() + 5
                while not marker.with_suffix('.prepared').exists():
                    self.assertLess(time.monotonic(), deadline, 'preparation did not start')
                    time.sleep(.02)
                if stage == 'preparation':
                    (self.linked / 'Edited.java').write_text('edited while compiling')
                    marker.with_suffix('.hold-prep').unlink()
                else:
                    marker.with_suffix('.hold-prep').unlink()
                    self.wait_queued(1)
                    (self.linked / 'Edited.java').write_text('edited while waiting')
                    first.with_suffix('.release').touch()
                output = process.communicate(timeout=10)[0]
                # The CLI maps this ValueError to exit 2; this launcher exits 1.
                self.assertNotEqual(0, process.returncode, output)
                self.assertIn(f'Working tree changed {"during test preparation" if stage == "preparation" else "while waiting for test admission"}', output)
                self.assertFalse(marker.with_suffix('.args').exists())
                first.with_suffix('.release').touch()
                holder.wait(timeout=5)
                (self.linked / 'Edited.java').unlink()

    @unittest.skipUnless(os.name == 'posix', 'POSIX SIGTERM and process-group contract')
    def test_cancelling_lean_preparation_reaps_compiler_and_releases_worktree(self):
        self.write_pom()
        marker = Path(self.temp.name) / 'lean-cancel'
        marker.with_suffix('.hold-prep').touch()
        process, _ = self.launch_command('lean-cancel', lean=True)
        deadline = time.monotonic() + 5
        while not marker.with_suffix('.prepared').exists():
            self.assertLess(time.monotonic(), deadline, 'preparation did not start')
            time.sleep(.02)
        compiler = json.loads(marker.with_suffix('.prepared').read_text())['pid']
        process.terminate()
        output = process.communicate(timeout=15)[0]
        self.assertEqual(130, process.returncode, output)
        with self.assertRaises(ProcessLookupError):
            os.kill(compiler, 0)
        self.assertFalse(marker.with_suffix('.args').exists())
        later, last = self.launch_command('after-lean-cancel', args=['compile'])
        self.wait_started(later, last)
        last.with_suffix('.release').touch()
        self.assertEqual(0, later.wait(timeout=5))

    def test_maven_wrapper_waits_for_same_slot_preserves_args_cwd_output_and_failure(self):
        holder, first = self.launch('holder')
        self.wait_started(holder, first)
        command, marker = self.launch_command('maven', exit_code=7)
        time.sleep(.3)
        self.assertIsNone(command.poll())
        self.assertFalse(marker.with_suffix('.started').exists())
        first.with_suffix('.release').touch()
        holder.wait(timeout=5)
        self.wait_started(command, marker)
        marker.with_suffix('.release').touch()
        output = command.communicate(timeout=5)[0]
        self.assertEqual(7, command.returncode, output)
        self.assertIn('probe output', output)
        self.assertIn('Waiting', output)
        observed = json.loads(marker.with_suffix('.args').read_text())
        self.assertEqual(str(self.linked.resolve()), observed['cwd'])
        self.assertEqual(['-Dmse=off', '-Dprobe=spaces and $literal', 'test'], observed['args'])
        later, last = self.launch('after-failure')
        self.wait_started(later, last)
        last.with_suffix('.release').touch()
        self.assertEqual(0, later.wait(timeout=5))

    def test_category_cli_waits_ignores_old_receipts_and_excludes_wait_from_timeout(self):
        legacy = self.root / '.git/openggf-validation'
        legacy.mkdir()
        (legacy / 'task.json').write_text('old receipt is deliberately not parseable')
        (legacy / 'task.lock').write_text('not a new queue lock')
        holder, first = self.launch('holder')
        self.wait_started(holder, first)
        command, marker = self.launch_command('category', category=True)
        # Longer than the entire category invocation timeout (three seconds).
        time.sleep(3.2)
        self.assertIsNone(command.poll())
        self.assertTrue(marker.with_suffix('.prepared').exists())
        self.assertFalse(marker.with_suffix('.started').exists())
        first.with_suffix('.release').touch()
        holder.wait(timeout=5)
        self.wait_started(command, marker)
        marker.with_suffix('.release').touch()
        output = command.communicate(timeout=5)[0]
        self.assertEqual(0, command.returncode, output)
        self.assertIn('VERDICT PASSED', output)
        self.assertIn('Waiting', output)
        # The CLI consumes a passing result through its verdict and leaves nothing to acknowledge.
        self.assertIn('Passing diagnostics removed.', output)
        self.assertFalse((self.linked / 'target/category-tests').exists())
        self.assertFalse((self.linked / 'target/category-tests-last-broad.json').exists())
        self.assertEqual('not a new queue lock', (legacy / 'task.lock').read_text())

    @unittest.skipUnless(os.name == 'posix', 'POSIX SIGTERM and inherited descriptor contract')
    def test_terminating_running_wrapper_reaps_child_before_next_slot(self):
        command, marker = self.launch_command('maven')
        self.wait_started(command, marker)
        command.terminate()
        output = command.communicate(timeout=5)[0]
        self.assertEqual(130, command.returncode, output)
        marker.with_suffix('.release').touch()
        self.assertNotIn('probe output', output)
        later, last = self.launch('after-cancel')
        self.wait_started(later, last)
        last.with_suffix('.release').touch()
        self.assertEqual(0, later.wait(timeout=5))

    @unittest.skipUnless(os.name == 'posix', 'POSIX inherited descriptor contract')
    def test_killed_wrapper_keeps_slot_until_inheriting_child_exits(self):
        command, marker = self.launch_command('maven')
        self.wait_started(command, marker)
        command.kill()
        command.wait(timeout=5)
        later, last = self.launch('after-kill')
        time.sleep(.3)
        self.assertIsNone(later.poll())
        self.assertFalse(last.with_suffix('.started').exists())
        marker.with_suffix('.release').touch()
        self.wait_started(later, last)
        last.with_suffix('.release').touch()
        self.assertEqual(0, later.wait(timeout=5))


if __name__ == '__main__':
    unittest.main()
