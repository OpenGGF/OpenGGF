#!/usr/bin/env python3
"""Queue local Maven tests; builds bypass admission but honor measurement isolation.

Usage: python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestExample test
Build without shared admission: python3 tools/testing/maven_queue.py -DskipTests package
Qualified focused checks compile with normal Maven memory, then run with 1 GiB JVM
heaps automatically. Use --normal to opt out. Explicit low-memory lane: add --lean.
Test lifecycles add verified original ROM properties the caller did not set
(see rom_inputs.py); build, custom-goal and alternate-POM commands run as written.
The OS owns execution and waiting leases. Short estimated runs are preferred;
five-minute aging protects larger waiters. Origin: 2026-09-14 testing queue cleanup.
On Linux, an available agent-run admits this CLI before any repository lock.
`maven_queue.py --stats` summarises recorded wait/hold/memory telemetry.
`maven_queue.py --dashboard [--port 8766]` serves a read-only local browser view.
"""
from contextlib import contextmanager, ExitStack, nullcontext
import errno
import json
import math
import os
import re
from pathlib import Path
import signal
import shlex
import shutil
import subprocess
import sys
import time


def _try_lock(stream, shared=False):
    if os.name == 'posix':
        import fcntl
        fcntl.flock(stream, (fcntl.LOCK_SH if shared else fcntl.LOCK_EX) | fcntl.LOCK_NB)
    else:
        import msvcrt
        stream.seek(0)
        msvcrt.locking(stream.fileno(), msvcrt.LK_NBLCK, 1)


def _unlock(stream):
    if os.name == 'posix':
        import fcntl
        fcntl.flock(stream, fcntl.LOCK_UN)
    else:
        import msvcrt
        stream.seek(0)
        msvcrt.locking(stream.fileno(), msvcrt.LK_UNLCK, 1)


def _open_lock(stack, path):
    stream = stack.enter_context(path.open('a+b'))
    if os.fstat(stream.fileno()).st_size == 0:
        stream.write(b'\0')
        stream.flush()
    return stream


def _acquire(stream, shared=False):
    try:
        _try_lock(stream, shared)
        return True
    except OSError as error:
        if error.errno not in (errno.EACCES, errno.EAGAIN, errno.EDEADLK):
            raise
        return False


@contextmanager
def worktree_build_slot(root):
    """Protect target/ without joining the shared test scheduler.

    Retain the same local lease as queued tests, including in the Maven child.
    Other worktrees' tests, serial overrides and queue capacity cannot block it.
    """
    root = Path(root).resolve()
    git_dir = Path(subprocess.check_output(
        ['git', 'rev-parse', '--absolute-git-dir'], cwd=root, text=True).strip()).resolve()
    with ExitStack() as stack:
        lease = _open_lock(stack, git_dir / 'maven-worktree.lock')
        started = next_notice = time.monotonic()
        while not _acquire(lease):
            now = time.monotonic()
            if now >= next_notice:
                print(f'Waiting for this worktree\'s build/test lock ({now - started:.0f}s): {root}',
                      flush=True)
                next_notice = now + 30
            time.sleep(.2)
        stack.callback(_unlock, lease)
        print(f'Worktree build/test lock acquired (shared test admission is separate): {root}', flush=True)
        yield lease.fileno()


@contextmanager
def worktree_metadata_slot(root):
    """Protect local diagnostics without reserving a JVM execution slot.

    Use the same tree/compatibility lock order as Maven. A shared compatibility
    lease permits other resource-aware worktrees but excludes legacy/serial
    clients. Windows retains exclusive compatibility locking.
    """
    root = Path(root).resolve()
    common = Path(subprocess.check_output(
        ['git', 'rev-parse', '--path-format=absolute', '--git-common-dir'],
        cwd=root, text=True).strip()).resolve()
    git_dir = Path(subprocess.check_output(
        ['git', 'rev-parse', '--absolute-git-dir'], cwd=root, text=True).strip()).resolve()
    with ExitStack() as stack:
        started = next_notice = time.monotonic()
        for path, shared in ((git_dir / 'maven-worktree.lock', False),
                             (common / 'maven-queue.lock', True)):
            lease = _open_lock(stack, path)
            while not _acquire(lease, shared=shared):
                now = time.monotonic()
                if now >= next_notice:
                    print(f'Waiting for diagnostic cleanup lock ({now - started:.0f}s): {root}',
                          flush=True)
                    next_notice = now + 30
                time.sleep(.2)
            stack.callback(_unlock, lease)
        yield


def _execution_leases(stack, common, request, config, tree_fd=None, observation=None):
    """Probe capacity under the admission lock; retain leases in stack on success."""
    from maven_schedule import WORKTREE_BUSY

    observation = {} if observation is None else observation
    if tree_fd is None:
        tree = _open_lock(stack, Path(request['tree']))
        if not _acquire(tree):
            observation['reason'] = 'worktree'
            return WORKTREE_BUSY
        stack.callback(_unlock, tree)
    else:
        # Category batches retain target/ ownership between admissions. The
        # duplicate shares the existing OS lease; never unlock the caller's
        # retained lease when releasing this batch's shared resource slots.
        tree = stack.enter_context(os.fdopen(os.dup(tree_fd), 'a+b'))
        if os.name == 'posix' and not _acquire(tree):
            # A matching inode alone is not permission to bypass a foreign
            # holder. flock on our retained open-file description is idempotent.
            observation['reason'] = 'worktree'
            return WORKTREE_BUSY
    shared = _shared_execution_leases(stack, common, request, config, observation)
    return (tree, *shared) if shared is not None else None


def _shared_execution_leases(stack, common, request, config, observation=None):
    """Probe shared capacity without granting worktree ownership."""
    from maven_resources import GIB, snapshot, admission_reason
    from maven_running import live_load

    observation = {} if observation is None else observation
    legacy = _open_lock(stack, common / 'maven-queue.lock')
    if not _acquire(legacy, shared=request['auto']):
        observation['reason'] = 'exclusive'
        return None
    stack.callback(_unlock, legacy)
    if not request['auto']:
        observation['reason'] = 'ready'
        return (legacy,)
    # Fixed namespace still sees live slots if maxRuns was lowered.
    slots = [_open_lock(stack, common / f'maven-slot-{i}.lock') for i in range(64)]
    free = []
    try:
        for slot in slots:
            if _acquire(slot):
                free.append(slot)
        resources = snapshot()
        active = len(slots) - len(free)
        normal = (config['memoryGiB'] * GIB, config['cpuCores'])
        credit, reserved = live_load(common, _acquire, active, normal)
        observation.update(admission_reason(resources, config, active, credit,
                reservation=request.get('reservation', normal), reserved=reserved)
                if resources is not None else dict(reason='unknown'))
        if not free:
            observation['reason'] = 'slots'
        if observation['reason'] == 'ready':
            selected = free.pop(0)
            stack.callback(_unlock, selected)
            return legacy, selected
        return None
    finally:
        for slot in free:
            _unlock(slot)


@contextmanager
def maven_slot(root, *, exclusive=False, estimate=900, kind='maven', reservation=None,
               tree_fd=None, service_credit=None, small_job=False):
    """Automatically schedule waiters, then retain OS-owned execution leases.

    Short estimates win until five-minute aging promotes arrival order. Blocked
    unaged requests allow backfilling. An aged head permits one bounded small
    request when memory/CPU blocks it, then drains. Busy trees retain local priority.
    Older clients retain lock compatibility but not priority.
    While running, a usage lease lets later admissions credit this job's realised
    RSS/CPU; the finished job appends one telemetry line.

    ``tree_fd`` is an already-held worktree_build_slot lease. Validate its inode
    against this root, retain it for Maven, and release only shared admission at
    the end of a batch. Other waiters still probe the locked tree normally.
    ``service_credit`` carries bounded waiting priority across this invocation's
    batches. Only its virtual arrival affects ordering; telemetry uses real time.
    ``small_job`` marks a caller-enforced bounded execution shape. It permits
    one backfill only with <=4 GiB/4 cores and an estimate <=60s, not a timeout.
    """
    from maven_resources import GIB, policy, snapshot
    from maven_running import RunningLease, UsageSampler, append_log, trim_log
    from maven_schedule import (WaitingRequest, select, BackfillLedger, aged,
                                WORKTREE_BUSY, WORKTREE_GONE, TOOLING_REVISION)

    if type(small_job) is not bool:
        raise ValueError('Small-job eligibility must be boolean')
    if not isinstance(estimate, (int, float)) or not math.isfinite(estimate) or estimate <= 0:
        raise ValueError('Maven duration estimate must be finite and positive')
    if reservation is not None and (not isinstance(reservation, (tuple, list)) or len(reservation) != 2
            or not all(type(v) in (int, float) and math.isfinite(v) and v > 0 for v in reservation)):
        raise ValueError('Maven resource reservation must contain positive finite bytes and cores')
    root = Path(root).resolve()
    common = Path(subprocess.check_output(
        ['git', 'rev-parse', '--path-format=absolute', '--git-common-dir'],
        cwd=root, text=True).strip()).resolve()
    git_dir = Path(subprocess.check_output(
        ['git', 'rev-parse', '--absolute-git-dir'], cwd=root, text=True).strip()).resolve()
    if tree_fd is not None:
        try:
            matches = (type(tree_fd) is int and tree_fd >= 0
                       and os.path.samestat(os.fstat(tree_fd), (git_dir / 'maven-worktree.lock').stat()))
        except OSError:
            matches = False
        if not matches:
            raise ValueError('Retained descriptor must belong to this worktree build/test lock')
    mode = os.environ.get('OPENGGF_MAVEN_QUEUE', 'auto')
    if mode not in ('auto', 'serial'):
        raise ValueError('OPENGGF_MAVEN_QUEUE must be auto or serial')
    config = policy(root)
    reservation = (config['memoryGiB'] * GIB, config['cpuCores']) if reservation is None else reservation
    resources = snapshot() if mode == 'auto' and not exclusive and os.name == 'posix' else None
    auto = resources is not None and resources[1] >= 2 * reservation[1]
    with ExitStack() as stack:
        gate = _open_lock(stack, common / 'maven-admission.lock')
        started = next_notice = time.monotonic()
        enqueued = service_credit.enqueued(started) if service_credit is not None else started
        request = None
        execution = None
        leases = None
        running = sampler = None
        admitted = None
        next_status = 0
        outcome = 'cancelled-waiting'
        try:
            while leases is None:
                if _acquire(gate):
                    try:
                        if request is None:
                            request = WaitingRequest(common, dict(
                                tree=str(git_dir / 'maven-worktree.lock'), auto=auto,
                                retained_tree=tree_fd is not None, small_job=small_job,
                                estimate=estimate, enqueued=enqueued, reservation=reservation,
                                submitted=started, kind=str(kind)[:160], pid=os.getpid(),
                                worktree=root.name[:160], toolingRevision=TOOLING_REVISION), _acquire)

                        reasons = {}

                        def fits(record):
                            nonlocal execution, leases
                            candidate = ExitStack()
                            observation = reasons.setdefault(record['id'], {})
                            try:
                                try:
                                    found = _execution_leases(candidate, common, record, config,
                                        tree_fd=tree_fd if record['id'] == request.record['id'] else None,
                                        observation=observation)
                                except FileNotFoundError as error:
                                    # Another worktree can disappear after its live
                                    # waiting record was read. Skip only that exact
                                    # foreign lock-open race, never our own lock,
                                    # a dangling target in existing metadata, or a
                                    # failure opening shared admission/resource files.
                                    if (record['id'] == request.record['id']
                                            or error.filename != record['tree']):
                                        raise
                                    try:
                                        Path(record['tree']).parent.stat()
                                    except FileNotFoundError:
                                        return WORKTREE_GONE
                                    raise
                                if found is WORKTREE_BUSY:
                                    if (record['id'] != request.record['id']
                                            and record.get('retained_tree', False)):
                                        # Its owner can reuse target/. Probe shared
                                        # capacity so another process cannot bypass
                                        # that continuation's scheduling priority.
                                        return _shared_execution_leases(
                                            candidate, common, record, config, observation) is not None
                                    return found
                                if found and record['id'] == request.record['id']:
                                    execution, leases = candidate, found
                                    return True
                                return found is not None
                            finally:
                                if candidate is not execution:
                                    candidate.close()

                        pending = request.pending(_acquire)
                        backfill = BackfillLedger(common, pending)
                        decision = select(pending, time.monotonic(), fits,
                                          backfill=backfill, reasons=reasons)
                        if (leases is not None and decision.backfill_for is not None
                                and not backfill.consume(decision.backfill_for)):
                            execution.close()
                            execution = leases = None
                            reasons[request.record['id']] = dict(reason='draining')
                        if leases is None:
                            status = reasons.get(request.record['id'])
                            if status is None:
                                status = dict(reason='draining' if decision.draining else 'priority')
                            blocker = decision.blocked_by or (decision.request or {}).get('id')
                            status = dict(
                                memoryShortfallBytes=None, cpuShortfallCores=None,
                                blockedBy=blocker if blocker != request.record['id'] else None,
                                backfillAvailable=(backfill.available(request.record['id'])
                                    if status.get('reason') in ('memory', 'cpu')
                                    and aged(request.record, time.monotonic()) and auto else None),
                            ) | status
                            previous = request.record.get('admission', {})
                            if (time.monotonic() >= next_status
                                    or any(previous.get(key) != status[key]
                                           for key in ('reason', 'blockedBy', 'backfillAvailable'))):
                                request.record['admission'] = dict(status, updated=time.time())
                                request.publish()
                                next_status = time.monotonic() + 2
                        if leases is not None:
                            admitted = time.monotonic()
                            request.remove()
                            try:
                                running = RunningLease(common, reservation, _acquire, display=dict(
                                    worktree=root.name[:160], kind=str(kind)[:160], pid=os.getpid(),
                                    submitted=started, admitted=admitted,
                                    mode='resource-aware' if auto else 'serial',
                                    toolingRevision=TOOLING_REVISION))
                            except (OSError, RuntimeError):
                                running = None  # No lease only forfeits credit; admission stays valid.
                    finally:
                        _unlock(gate)
                if leases is None:
                    now = time.monotonic()
                    if now >= next_notice:
                        priority = 'aged FIFO' if request and aged(request.record, now) else 'short-run priority'
                        print(f'Waiting for Maven slot ({now - started:.0f}s; estimate {estimate:g}s; '
                              f'{priority}): {root}. Higher-priority requests or capacity may delay admission. '
                              'It will start automatically; Ctrl-C cancels this request.', flush=True)
                        next_notice = now + 30
                    time.sleep(.2)
            print(f'Maven slot acquired ({"resource-aware" if auto else "serial"}; '
                  f'budget {reservation[0] / GIB:g} GiB/{reservation[1]:g} cores; '
                  f'estimate {estimate:g}s; waited {admitted - started:.0f}s): {root}', flush=True)
            sampler = UsageSampler(running)
            sampler.start()
            outcome = 'interrupted'
            yield tuple(stream.fileno() for stream in leases)
            outcome = 'completed'
        finally:
            if sampler is not None:
                sampler.stop()
            if running is not None:
                running.remove()
            if execution is not None:
                execution.close()
            if request is not None:
                # A killed waiter leaves an unlocked file, pruned by the next
                # scheduler scan. Never wait for cleanup during cancellation.
                request.close()
                if _acquire(gate):
                    try:
                        request.remove()
                        trim_log(common)
                    finally:
                        _unlock(gate)
            ended = time.monotonic()
            if admitted is not None and service_credit is not None:
                service_credit.account(waited=admitted - started, held=ended - admitted)
            try:
                append_log(common, dict(
                    kind=kind, tree=root.name, mode='resource-aware' if auto else 'serial',
                    estimate=estimate, outcome=outcome,
                    waitSeconds=round((admitted or ended) - started, 1),
                    holdSeconds=round(ended - admitted, 1) if admitted else 0,
                    **(sampler.summary() if sampler is not None else dict(peakRssGiB=0, meanCores=0))))
            except OSError:
                pass  # Telemetry never changes the job's result.


def machine_lease_fd():
    """Recognize the agent-run slot inherited by this process on Linux."""
    if sys.platform == 'linux':
        try:
            fd = int(os.environ['AGENT_RUN_LEASE_FD'])
            slot = Path(os.readlink(f'/proc/self/fd/{fd}'))
        except (KeyError, ValueError, OSError):
            return None
        state = Path(os.environ.get('XDG_STATE_HOME') or Path.home() / '.local/state')
        if slot.parent == (state / 'agent-run').resolve() and re.fullmatch(r'slot-[0-9]+\.lock', slot.name):
            return fd
    return None


def enter_machine_queue(root, estimate, *, lean, reservation=None, command=None,
                        label='OpenGGF Maven'):
    """Re-enter this CLI under a machine lease, before any repository lock."""
    if sys.platform != 'linux' or machine_lease_fd() is not None:
        return
    runner = shutil.which('agent-run')
    if not runner:
        return
    from maven_resources import GIB, policy

    if reservation is None:
        config = policy(root)
        reservation = config['memoryGiB'] * GIB, config['cpuCores']
    memory, cores = map(math.ceil, reservation)
    if lean:
        # One lease covers both normal-memory preparation and lean execution.
        memory, cores = max(memory, 4 * GIB), max(cores, 4)
    if command is None:
        command = [sys.executable, str(Path(__file__).resolve()), *sys.argv[1:]]
    os.execv(runner, [runner, '--mem', str(memory), '--cores', str(cores),
                      '--est', f'{math.ceil(estimate)}s', '--label', label,
                      '--', *command])


def machine_capacity():
    """Read an inherited agent-run reservation, or its configured host budget.

    The public status headline rounds memory. Only consume whole GiB and leave
    one extra GiB below that figure so a rounded-up value cannot over-request.
    """
    from maven_resources import GIB

    fd = machine_lease_fd()
    if fd is not None:
        try:
            record = json.loads(os.pread(fd, 4096, 0))
            memory, cores = record['mem'], record['cores']
            if type(memory) is int and memory > 0 and type(cores) is int and cores > 0:
                return memory, cores
        except (OSError, ValueError, KeyError, TypeError):
            pass
        raise ValueError('Cannot size category forks from the inherited agent-run lease')
    runner = shutil.which('agent-run') if sys.platform == 'linux' else None
    if runner is not None:
        try:
            status = subprocess.check_output([runner, '--status'], text=True, timeout=10)
        except subprocess.TimeoutExpired as error:
            raise ValueError('Timed out reading the agent-run machine budget') from error
        match = re.match(r'Machine budget (\d+) cores? / ([\d.]+)G\b', status)
        if match:
            return max(0, int(float(match[2])) - 1) * GIB, int(match[1])
    return None


def inherited_slot(fd, extra=()):
    # Retain all leases in Maven if the Python parent is killed unexpectedly.
    descriptors = (fd if isinstance(fd, tuple) else () if fd is None else (fd,)) + extra
    machine = machine_lease_fd()
    if machine is not None and machine not in descriptors:
        descriptors += (machine,)
    if os.name != 'posix' or not descriptors:
        return {}
    return {'pass_fds': descriptors}


@contextmanager
def handle_termination():
    """Route CLI termination through subprocess/queue cleanup, like Ctrl-C."""
    previous = signal.getsignal(signal.SIGTERM)

    def terminate(signum, frame):
        raise KeyboardInterrupt

    signal.signal(signal.SIGTERM, terminate)
    try:
        yield
    finally:
        signal.signal(signal.SIGTERM, previous)


# Profiles that keep the default shape: one reused fork with the shared -Xmx3g
# surefire.argLine and no external emulator. They run within the default
# reservation; test_run_category_resources pins that shape against pom.xml.
# Benchmarks (wall-clock), test-concurrent (two forks), audio-stress (unmeasured),
# tracechaser-integration (external tools) and packaging stay exclusive.
SHARED_PROFILES = frozenset({
    'smoke', 'guards', 'ci', 'trace-replay', 'trace-segments', 'trace-replay-r7',
    'trace-diagnostics', 'fbz-routes', 'audio-reference', 'audio-local-wave'})


def build_only(args):
    """Recognize build lifecycles/classpath generation; uncertain invocations stay queued.

    Skip properties use the last command-line definition, as Maven does. Never
    infer that arbitrary plugin goals obey Surefire's test-skip properties.
    Custom launch arguments/POMs/profiles may introduce earlier test executions.
    """
    if os.environ.get('MAVEN_ARGS'):
        return False
    config = Path.cwd() / '.mvn/maven.config'
    if config.exists() and set(shlex.split(config.read_text(), comments=True)) - {'-Dmse=relaxed', '-Dmse=off'}:
        return False
    before_tests = {
        'clean', 'validate', 'initialize', 'generate-sources', 'process-sources',
        'generate-resources', 'process-resources', 'compile', 'process-classes',
        'generate-test-sources', 'process-test-sources', 'generate-test-resources',
        'process-test-resources', 'test-compile', 'process-test-classes',
        # This dependency goal writes the mod launchers' classpath without
        # executing or forking a lifecycle. Dependency resolution runs no tests.
        'dependency:build-classpath'}
    after_tests = {'test', 'prepare-package', 'package', 'pre-integration-test',
                   'integration-test', 'post-integration-test', 'verify', 'install', 'deploy'}
    profiles = SHARED_PROFILES | {'tracechaser-integration', 'benchmarks', 'test-concurrent',
        'audio-stress', 'native', 'universal-jar', 'dev-run', 'lwjgl-natives-linux',
        'lwjgl-natives-macos', 'lwjgl-natives-macos-arm64', 'lwjgl-natives-windows'}
    switches = {'-B', '--batch-mode', '-q', '--quiet', '-e', '--errors', '-X', '--debug',
                '-U', '--update-snapshots', '-o', '--offline', '-ntp', '--no-transfer-progress',
                '-nsu', '--no-snapshot-updates', '-C', '--strict-checksums', '-c', '--lax-checksums'}
    properties, goals = {}, []
    tokens = iter(args)
    for token in tokens:
        if token in ('-D', '--define', '-P', '--activate-profiles', '-T', '--threads'):
            value = next(tokens, None)
            if value is None or value.startswith('-'):
                return False
            token = ('-D' if token in ('-D', '--define') else
                     '-P' if token in ('-P', '--activate-profiles') else '-T') + value
        if token.startswith(('-D', '--define=')):
            definition = token[2:] if token.startswith('-D') else token.split('=', 1)[1]
            key, separator, value = definition.partition('=')
            properties[key] = value if separator else 'true'
        elif token.startswith(('-P', '--activate-profiles=')):
            value = token[2:] if token.startswith('-P') else token.split('=', 1)[1]
            if not value or any(p.lstrip('!?-') not in profiles for p in value.split(',')):
                return False
        elif token in switches or token.startswith(('-T', '--threads=', '--color=')):
            continue
        elif token in before_tests | after_tests:
            goals.append(token)
        else:
            return False
    skip = any(properties.get(key, '').lower() == 'true' for key in ('skipTests', 'maven.test.skip'))
    return bool(goals) and (skip or all(goal in before_tests for goal in goals))


# Lifecycle phases whose default bindings run Surefire. Plugin goals, alternate
# POMs, custom launch arguments and option values that look like goals keep the
# caller's exact command; discovered ROM properties are never added to them.
SUREFIRE_PHASES = frozenset({'test', 'package', 'verify'})
_FAIL_SWITCHES = {'-fae', '-ff', '-fn', '--fail-at-end', '--fail-fast', '--fail-never'}


def runs_surefire_lifecycle(args):
    if os.environ.get('MAVEN_ARGS'):
        return False
    # Match the tracked launch defaults rather than interpreting arbitrary Maven
    # configuration: it may select another POM, reactor or even extra goals.
    config = Path.cwd() / '.mvn/maven.config'
    try:
        if config.exists() and set(shlex.split(config.read_text(), comments=True)) - {'-Dmse=relaxed', '-Dmse=off'}:
            return False
    except (OSError, ValueError):
        return False
    switches = _FAIL_SWITCHES | {'-B', '--batch-mode', '-q', '--quiet', '-e', '--errors',
                                '-X', '--debug', '-o', '--offline', '-U', '--update-snapshots',
                                '-ntp', '--no-transfer-progress', '-V', '--show-version'}
    goals = []
    tokens = iter(args)
    for token in tokens:
        if token in ('-D', '--define', '-P', '--activate-profiles', '-T', '--threads'):
            if next(tokens, None) is None:
                return False
        elif token.startswith(('-D', '-P', '-T', '--define=', '--activate-profiles=', '--threads=')):
            continue
        elif token.startswith('-'):
            if token not in switches:
                return False
        else:
            goals.append(token)
    return bool(SUREFIRE_PHASES & set(goals)) and set(goals) <= SUREFIRE_PHASES | {'clean'}


def _jvm_environment_requires_exclusive():
    # This exact runtime flag selects the supported isolated graphics backend;
    # it changes neither JVM heaps nor fork/thread counts. Keep all unmeasured
    # options conservative, including a safe flag mixed with an unsafe one.
    allowed = {'-Dopenggf.headless.gl=surfaceless-egl'}
    for key in ('JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS', '_JAVA_OPTIONS', 'MAVEN_OPTS'):
        try:
            if set(shlex.split(os.environ.get(key, ''))) - allowed:
                return True
        except ValueError:
            return True
    return False


def needs_exclusive(args):
    """Unmeasured fork/heap/profile overrides retain the serial contract."""
    from maven_schedule import profiles_of
    # An explicit spelling of the measured POM default changes no resource shape.
    defaults = {'-Dsurefire.forkCount=1', '-Dsurefire.reuseForks=true'}
    if any(arg.startswith(('-T', '--threads'))
           or any(key in arg for key in ('argLine', 'forkCount', 'reuseForks', '-Xmx', '-Xms'))
           for arg in args if arg not in defaults):
        return True
    profiles, following_profile = profiles_of(args)
    return (following_profile or bool(set(profiles) - SHARED_PROFILES)
            or _jvm_environment_requires_exclusive())


def lean_command(args, *, root=None):
    """Bound both JVM heaps for explicit focused tests, preserving test agents.

    Automatic callers qualify classes separately; memory-heavy tests use the
    normal lane. Never silently retry
    an OOM as a passing lean run. Unknown shapes cannot borrow its smaller budget.
    Goals are exactly ``[clean] test`` so prepared_lean can split the lifecycle.
    """
    from maven_schedule import profiles_of, maven_estimate, FULL_SECONDS
    if (needs_exclusive(args) or profiles_of(args)[0] or maven_estimate(args) == FULL_SECONDS
            or [arg for arg in args if not arg.startswith('-')] not in (['test'], ['clean', 'test'])
            or any(arg in ('-D', '--define') for arg in args)
            or any(arg.startswith(('-f', '--file', '-s', '--settings', '-gs', '--global-settings',
                                   '-t', '--toolchains', '-Dmaven.compiler.', '-Dmaven.surefire.debug'))
                   or 'reuseForks' in arg for arg in args)
            or os.environ.get('MAVEN_ARGS')):
        raise ValueError('--lean requires exact -Dtest selectors and the test goal, without profiles or JVM/build overrides')
    for name in ('jvm.config', 'maven.config'):
        path = (Path.cwd() if root is None else Path(root)) / '.mvn' / name
        # The tracked defaults only isolate Maven's temporary files and set
        # log verbosity. Any custom launch configuration needs its own budget.
        allowed = {'-Djava.io.tmpdir=target/maven-tmp'} if name == 'jvm.config' else {'-Dmse=relaxed'}
        if path.exists() and set(shlex.split(path.read_text(), comments=True)) - allowed:
            raise ValueError('--lean cannot bound custom .mvn/' + name + '; use the normal lane')
    # A literal flag also works when this wrapper serves an older worktree
    # whose POM predates native.access.argLine (Java 21 accepts the flag).
    line = '--enable-native-access=ALL-UNNAMED ${test.cds.argLine} ${mockito.agent.argLine} -Xmx1g'
    if sys.platform == 'darwin':
        line = '-XstartOnFirstThread ' + line
    return [*args, '-Dsurefire.argLine=' + line, '-Dsurefire.forkCount=1',
            '-Dsurefire.reuseForks=true'], dict(os.environ,
                MAVEN_OPTS=(os.environ.get('MAVEN_OPTS', '').strip() + ' -Xmx1g').strip())


def run_maven(args, environment=None, inherited=None):
    from category_artifacts import stop_process_tree
    with subprocess.Popen(['mvn', *args], start_new_session=(os.name == 'posix'),
                          env=environment, **(inherited or {})) as process:
        try:
            return process.wait()
        finally:
            stop_process_tree(process)


def prepared_lean(root, initial, preparation, execution, environment, admission):
    """Compile with normal Maven memory, then queue only the 1 GiB test execution.

    The callers' lean_command shape has passed run_categories'
    validate_preparation_contract and ``initial`` is its tree_state. Compilation
    holds this worktree's lock and the build activity lease, never test admission;
    the activity lease ends before admission(tree_fd) waits. The worktree lock
    spans both stages, so no other build replaces target/ in between. Edits
    invalidate the prepared classes. A failed preparation returns its status and
    launches no tests; nothing is retried. Execution runs surefire:test only.
    """
    from maven_activity import build_activity_slot
    from run_categories import tree_state

    with worktree_build_slot(root) as tree_fd:
        with build_activity_slot(root) as activity_fds:
            print('Compiling tests with normal Maven memory before lean execution; '
                  'no test admission is held.', flush=True)
            code = run_maven(preparation, None, inherited_slot(tree_fd, activity_fds))
        if code:
            print('Test preparation failed; no tests launched.', flush=True)
            return code
        if tree_state(root) != initial:
            raise ValueError('Working tree changed during test preparation; no tests launched')
        with admission(tree_fd) as fds:
            if tree_state(root) != initial:
                raise ValueError('Working tree changed while waiting for test admission; no tests launched')
            return run_maven(execution, environment, inherited_slot(fds))


def main(argv=None):
    from maven_schedule import maven_estimate, maven_kind

    args = list(sys.argv[1:] if argv is None else argv)
    if not args or args == ['--help']:
        print(__doc__)
        return 0
    if args[0] == '--dashboard':
        from queue_dashboard import main as dashboard_main
        return dashboard_main(args[1:])
    if args == ['--stats']:
        from maven_running import summarise
        print(summarise(Path(subprocess.check_output(
            ['git', 'rev-parse', '--path-format=absolute', '--git-common-dir'], text=True).strip())))
        return 0
    if args[0] == '--':
        args.pop(0)
    lean = normal = False
    while args and args[0] in ('--lean', '--normal'):
        flag = args.pop(0)
        lean = lean or flag == '--lean'
        normal = normal or flag == '--normal'
    if lean and normal:
        raise ValueError('--lean and --normal are mutually exclusive')
    if not args:
        raise ValueError('Supply Maven arguments after --')
    requested = list(args)
    # Use the caller's worktree, including when this script lives in another one.
    exclusive = needs_exclusive(args)
    environment = None
    reservation = None
    kind = maven_kind(args, exclusive)
    estimate = maven_estimate(args)
    automatic = bounded = initial = None
    build = build_only(args)
    if not normal and not build:
        from maven_small import automatic_lean
        automatic = automatic_lean(args, root=Path.cwd())
    if argv is None and args not in (['-v'], ['--version']):
        enter_machine_queue(Path.cwd(), 600 if build else estimate,
                            lean=lean or automatic is not None)
    if lean or automatic is not None:
        import xml.etree.ElementTree as ET
        from run_categories import tree_state, validate_preparation_contract
        bounded = lean_command(args) if lean else automatic
        # Fingerprint first: a POM edited after this check invalidates the run.
        initial = tree_state(Path.cwd())
        try:
            validate_preparation_contract(Path.cwd())
        except (OSError, ValueError, ET.ParseError) as error:
            # Never omit bound executions by splitting an unknown lifecycle.
            if lean:
                raise ValueError(f'--lean compiles before its bounded tests; {error}') from None
            print(f'Normal lane: {error}', flush=True)
            bounded = automatic = None
    if bounded is not None:
        args, environment = bounded
        from maven_resources import GIB
        reservation = (4 * GIB, 4)
        kind = 'focused-lean' if lean else 'focused-auto-lean'
        if automatic is not None:
            print('Qualified small job: normal-memory compilation, then 1 GiB test JVM heaps; '
                  '4 GiB/4-core reservation. Use --normal if this check needs the larger heap.', flush=True)
    building = not lean and build_only(args)
    if not building and runs_surefire_lifecycle(requested):
        # Admission, lean qualification and estimates above use the caller's
        # command; ROM paths can neither widen nor narrow them.
        from rom_inputs import (caller_rom_properties, describe, injected_properties, rom_args,
                                rom_properties, without_caller)
        caller = caller_rom_properties(requested, Path.cwd())
        # A command naming any ROM or disc property chose its ROM set (the route
        # gate's strict inputs, an empty value proving a skip); keep it hermetic.
        named = any(key in token for key in injected_properties() for token in requested)
        roms = [] if named else without_caller(rom_args(Path.cwd()), caller)
        print(describe(rom_properties(roms, caller)) + '; tests for missing ROMs skip.', flush=True)
        args = [*args, *roms]

    def admission(tree_fd=None):
        return maven_slot(Path.cwd(), exclusive=exclusive, estimate=estimate,
                          kind=kind, reservation=reservation,
                          small_job=automatic is not None, tree_fd=tree_fd)
    if bounded is not None:
        # lean_command admits only [clean] test goals: clean runs once, while
        # compiling, and execution never re-enters the compile phases.
        preparation = ['test-compile' if arg == 'test' else arg for arg in requested]
        execution = ['surefire:test' if arg == 'test' else arg for arg in args if arg != 'clean']
        return prepared_lean(Path.cwd(), initial, preparation, execution, environment, admission)
    slot = worktree_build_slot(Path.cwd()) if building else admission()
    from maven_activity import build_activity_slot
    activity = build_activity_slot(Path.cwd()) if building else nullcontext(())
    with slot as fd, activity as activity_fds:
        return run_maven(args, environment, inherited_slot(fd, activity_fds))


if __name__ == '__main__':
    try:
        with handle_termination():
            sys.exit(main())
    except KeyboardInterrupt:
        print('Maven request cancelled; validation is incomplete.', file=sys.stderr)
        sys.exit(130)
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        print(error, file=sys.stderr)
        sys.exit(2)
