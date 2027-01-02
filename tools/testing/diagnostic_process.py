"""Own diagnostic process groups through cancellation and resource-lease release.

Shared by the S2 compiler/native probe, timing measurements and the parity
producer. Linux subreaping and spawn handling come from the S2 pressure probe.
"""
from contextlib import contextmanager
import ctypes
import os
from pathlib import Path
import signal
import stat
import subprocess
import sys


@contextmanager
def handle_termination():
    """The POSIX Maven launcher imports fcntl. Keep standalone CLI imports portable."""
    if os.name == 'posix':
        from maven_queue import handle_termination as maven_termination
        with maven_termination():
            yield
        return

    def terminate(signum, frame):
        raise KeyboardInterrupt

    previous = signal.signal(signal.SIGTERM, terminate)
    try:
        yield
    finally:
        signal.signal(signal.SIGTERM, previous)


@contextmanager
def owned_child_reaper():
    """Adopt orphaned compiler children so this Linux launcher can reap its group."""
    if sys.platform != 'linux':
        yield
        return
    libc = ctypes.CDLL(None, use_errno=True)
    previous = ctypes.c_int()
    if libc.prctl(37, ctypes.byref(previous), 0, 0, 0) or libc.prctl(36, 1, 0, 0, 0):
        raise OSError(ctypes.get_errno(), 'Cannot acquire owned child-subreaper scope')
    try:
        yield
    finally:
        if libc.prctl(36, previous.value, 0, 0, 0):
            raise OSError(ctypes.get_errno(), 'Cannot restore child-subreaper scope')


def _nested_groups(pid):
    """agent-run starts its payload in another session. Remember only our descendants."""
    groups = []
    pending = [pid] if sys.platform == 'linux' else []
    while pending:
        parent = pending.pop()
        try:
            children = Path(f'/proc/{parent}/task/{parent}/children').read_text().split()
        except OSError:
            continue
        for child in map(int, children):
            pending.append(child)
            try:
                if os.getpgid(child) == child:
                    groups.append(child)
            except ProcessLookupError:
                pass
    return groups


def wait_for_owned_process(process):
    """Collect exited workers adopted by the Linux subreaper while the leader runs."""
    if sys.platform != 'linux' or signal.getsignal(signal.SIGCHLD) != signal.SIG_DFL:
        return process.wait()

    def reap_adopted(*_):
        # A test may wait for its worker's descendants to disappear before it
        # can finish. Waiting for Maven first would leave those exits as zombies.
        try:
            children = Path('/proc/thread-self/children').read_text().split()
        except OSError:
            return
        adopted = set(map(int, children)) - {process.pid}
        if not adopted:
            return
        groups = {process.pid, *_nested_groups(process.pid)}
        for pid in adopted:
            try:
                if os.getpgid(pid) in groups:
                    os.waitpid(pid, os.WNOHANG)
            except (ChildProcessError, ProcessLookupError):
                pass

    # Leave the leader to Popen and unrelated child statuses to their owners.
    # SIGCHLD wakes a blocking wait without polling during long suites.
    previous = signal.signal(signal.SIGCHLD, reap_adopted)
    try:
        reap_adopted()
        return process.wait()
    finally:
        signal.signal(signal.SIGCHLD, previous)


def _adopted_payload_groups(marker):
    """Find the scheduler's surviving sessions after their parent has exited."""
    try:
        children = Path('/proc/thread-self/children').read_text().split()
    except OSError:
        return set()
    groups = set()
    for child in children:
        try:
            # Subreaping alone is not proof of ownership. A caller can have
            # other children, including sessions launched during our wait.
            if marker in Path(f'/proc/{child}/environ').read_bytes().split(b'\0'):
                groups.add(os.getpgid(int(child)))
        except OSError:
            continue
    return groups


def _reap_group(group):
    """Escalate only if a surviving process in the group is now our own adopted child."""
    while True:
        try:
            if os.waitpid(-group, os.WNOHANG)[0] == 0:
                os.killpg(group, signal.SIGKILL)
                os.waitpid(-group, 0)
        except (ChildProcessError, ProcessLookupError):
            return


def stop_owned_group(process, *, grace=10):
    """Reap the session we launched, including children that outlive its leader."""
    pid = process.pid
    if type(pid) is not int or pid <= 1:
        raise ValueError('Child PID must be an integer greater than one')
    if os.name != 'posix':
        if process.poll() is None:
            try:
                subprocess.run(['taskkill', '/PID', str(pid), '/T', '/F'],
                               stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=grace)
                process.wait(timeout=grace)
            except (OSError, subprocess.TimeoutExpired):
                process.kill()
                process.wait()
        return

    # Only signal our new session. A leader that has already exited can still
    # leave a compiler, benchmark or test descendant in the original group.
    exited = process.poll() is not None
    try:
        group = os.getpgid(pid)
    except ProcessLookupError:
        pass  # The original leader may already have been reaped.
    else:
        if exited or group != pid:
            raise RuntimeError('Owned process group identity changed')
    nested = [] if exited else _nested_groups(pid)
    try:
        os.killpg(pid, signal.SIGTERM)
    except ProcessLookupError:
        pass
    try:
        process.wait(timeout=grace)
    except subprocess.TimeoutExpired:
        pass
    try:
        os.killpg(pid, signal.SIGKILL)
    except ProcessLookupError:
        pass
    process.wait()
    _reap_group(pid)
    for group in nested:
        _reap_group(group)


class _SpawnDefaultSignal(BaseException):
    def __init__(self, signum):
        self.signum = signum


@contextmanager
def defer_spawn_cancellation():
    """Defer parent handlers until Popen's result can be registered for cleanup."""
    signals = (signal.SIGINT, signal.SIGTERM)
    previous = {}
    pending = []

    def defer(signum, frame):
        pending.append((signum, frame))

    try:
        mask = signal.pthread_sigmask(signal.SIG_BLOCK, signals) if os.name == 'posix' else None
        try:
            for sig in signals:
                previous[sig] = signal.getsignal(sig)
                if previous[sig] != signal.SIG_IGN:
                    signal.signal(sig, defer)
        finally:
            # Never create a child under our temporary mask. Ignored signals stay ignored.
            if mask is not None:
                signal.pthread_sigmask(signal.SIG_SETMASK, mask)
        yield
    finally:
        mask = signal.pthread_sigmask(signal.SIG_BLOCK, signals) if os.name == 'posix' else None
        try:
            for sig, handler in previous.items():
                signal.signal(sig, handler)
        finally:
            if mask is not None:
                signal.pthread_sigmask(signal.SIG_SETMASK, mask)
        for sig, frame in pending:
            handler = previous[sig]
            if handler == signal.SIG_DFL:
                # Deliver fatal defaults only after owned_process's finally has reaped its group.
                raise _SpawnDefaultSignal(sig)
            if callable(handler):
                handler(sig, frame)


@contextmanager
def owned_process(command, *, leases=(), grace=10, track_payload=False, **kwargs):
    """Register a group before delivering pending signals and retire it on every exit."""
    if os.name == 'posix' and leases:
        kwargs['pass_fds'] = tuple(leases)
    marker = None
    if track_payload and sys.platform == 'linux':
        # agent-run starts its payload in a new session. If it dies before
        # cancellation, its original process tree is no longer available.
        token = os.urandom(16).hex()
        env = kwargs.get('env')
        kwargs['env'] = dict(os.environ if env is None else env, OPENGGF_LAUNCH_ID=token)
        marker = f'OPENGGF_LAUNCH_ID={token}'.encode()
    try:
        with owned_child_reaper():
            process = None
            try:
                with defer_spawn_cancellation():
                    process = subprocess.Popen(command, start_new_session=os.name == 'posix', **kwargs)
                yield process
            finally:
                if process is not None:
                    previous = {s: signal.signal(s, signal.SIG_IGN) for s in (signal.SIGINT, signal.SIGTERM)}
                    try:
                        stop_owned_group(process, grace=grace)
                        # Stopping a session can expose another owned session
                        # to this subreaper. Finish before returning the slot.
                        while marker and (groups := _adopted_payload_groups(marker)):
                            for group in groups:
                                _reap_group(group)
                        if process.stdout is not None:
                            process.stdout.close()
                    finally:
                        for sig, handler in previous.items():
                            signal.signal(sig, handler)
    except _SpawnDefaultSignal as cancellation:
        signal.raise_signal(cancellation.signum)
        raise RuntimeError('Default cancellation signal unexpectedly returned')


def agent_lease(*, required=False):
    """Preserve agent-run's inherited descriptor. Never nest behind our own allocation."""
    raw = os.environ.get('AGENT_RUN_LEASE_FD')
    if raw is None:
        if required:
            raise ValueError('agent-run did not pass its execution lease')
        return None
    try:
        fd = int(raw)
        if fd > 2 and os.get_inheritable(fd) and stat.S_ISREG(os.fstat(fd).st_mode):
            return fd
    except (ValueError, OverflowError, OSError):
        pass
    raise ValueError('Invalid AGENT_RUN_LEASE_FD. Run directly or pass the existing lease descriptor.')


def run_admitted(worker, *arguments, label, cores, mem, est, tree_fd=None, exclusive=False, vram=None):
    """Run a foreground diagnostic under one reservation. Only workers acquire activity locks."""
    from maven_queue import wrap_with_agent_run

    if agent_lease() is not None:
        if exclusive:
            raise ValueError('Start the isolated benchmark directly, outside any existing agent-run job')
        return worker(*arguments)

    # Dispatch a private worker in the same source file. There is deliberately
    # no public switch for skipping admission or claiming an exclusive lease.
    command = [sys.executable, '-B', '-c',
               'import runpy,sys; raise SystemExit(runpy.run_path(sys.argv[1])[sys.argv[2]](*sys.argv[3:]))',
               str(Path(worker.__code__.co_filename).resolve()), worker.__name__, *arguments]
    wrapped = wrap_with_agent_run(command, cores=cores, mem=mem, est=est, java_cores=False)
    if wrapped == command:
        raise ValueError('This diagnostic requires agent-run on PATH or in ~/.local/bin')
    wrapped[1:1] = ['--label', label] + (['--exclusive'] if exclusive else [])
    if vram is not None:
        wrapped[1:1] = ['--vram', vram]
    # agent-run retains the tree descriptor while its foreground worker owns
    # the scheduler lease. Give that worker time to finish its own escalation.
    with owned_process(wrapped, leases=() if tree_fd is None else (tree_fd,), grace=15) as process:
        return process.wait()
