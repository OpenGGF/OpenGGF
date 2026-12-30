"""Isolate a prebuilt Linux measurement from linked-worktree builds and tests.

Origin: 2026-10-12 runtime performance series. Take the worktree lock before
requesting exclusive agent-run admission. Once admitted, drain remaining build
activity and sample /proc for bypassing tools every half second. Optional
preparation and analysis each get a shared reservation. Run prebuilt commands
only. Queued builds and tests would wait for this job's own worktree lock.
"""
import argparse
import json
import math
from pathlib import Path
import shlex
import subprocess
import sys
import time

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'testing'))
from diagnostic_process import agent_lease, handle_termination, owned_process, run_admitted
from maven_activity import build_activity_slot


def launches_java_class(args, main_class):
    """Recognize an explicit class launch, excluding option values and app args."""
    options_with_value = {
        '-cp', '-classpath', '--class-path', '-p', '--module-path',
        '--upgrade-module-path', '--add-modules', '--limit-modules',
        '--add-reads', '--add-exports', '--add-opens', '--patch-module',
        '--enable-native-access', '--illegal-native-access',
    }
    arguments = iter(args[1:])
    for argument in arguments:
        if argument in options_with_value:
            next(arguments, None)
        elif argument in ('-jar', '-m', '--module', '--source') or argument.startswith(
                ('--module=', '--source=', '@')):
            # Other launch modes/argument files do not expose a class target here.
            return False
        elif not argument.startswith('-'):
            return argument == main_class
    return False


def interfering_command(args):
    if not args:
        return False
    executable = Path(args[0]).name
    return executable in ('mvn', 'mvnw', 'javac', 'asprof') or (
        executable == 'java' and (
            'org.codehaus.plexus.classworlds.launcher.Launcher' in args
            or launches_java_class(args, 'com.openggf.tools.GameplayInputBranchTool')
            or any('surefirebooter' in value for value in args)))


def interfering_processes():
    bad = []
    for item in Path('/proc').iterdir():
        if not item.name.isdecimal():
            continue
        try:
            args = [value.decode(errors='replace')
                    for value in (item/'cmdline').read_bytes().split(b'\0') if value]
            if interfering_command(args):
                bad.append({'pid': int(item.name), 'executable': Path(args[0]).name,
                            'cwd': str((item/'cwd').resolve())})
        except (FileNotFoundError, PermissionError, ProcessLookupError):
            pass
    return bad


def measure(root, cwd, report, *command):
    """Only the exclusive worker takes the activity lock, after the queue wait."""
    lease = agent_lease(required=True)
    with handle_termination(), build_activity_slot(Path(root), exclusive=True) as build_fds:
        print('Exclusive agent-run and build activity leases held', flush=True)
        bad = interfering_processes()
        if bad:
            raise SystemExit('Unexpected build/test/profiler before batch: ' + str(bad))
        audit = {'started_utc_epoch': time.time(), 'guard_interval_seconds': 0.5,
                 'admission': 'agent-run --exclusive', 'exclusive_test_lease': True,
                 'exclusive_build_activity_lease': True}
        try:
            with owned_process(command, cwd=cwd, leases=(lease, *build_fds)) as process:
                audit['batch_pid'] = process.pid
                while process.poll() is None:
                    bad = interfering_processes()
                    if bad:
                        audit['interference'] = bad
                        raise SystemExit('Rejected timing batch due to bypassing build/test/profiler: ' + str(bad))
                    # An early exit should give the machine back immediately.
                    try:
                        process.wait(timeout=audit['guard_interval_seconds'])
                    except subprocess.TimeoutExpired:
                        continue
                audit['exit_code'] = process.returncode
                return process.returncode
        finally:
            audit['ended_utc_epoch'] = time.time()
            path = Path(report)
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(json.dumps(audit, indent=2) + '\n')


def shared_stage(root, cwd, *command):
    lease = agent_lease(required=True)
    with handle_termination(), build_activity_slot(Path(root)) as build_fds:
        with owned_process(command, cwd=cwd, leases=(lease, *build_fds)) as process:
            return process.wait()


def parse_stage(option):
    if not option:
        return None
    seconds, command = option
    args = shlex.split(command)
    if int(seconds) <= 0 or not args or not args[0]:
        raise ValueError('Shared stages require positive whole seconds and a command')
    # A Python launcher may have interpreter switches before the script.
    script = next((arg for arg in args[1:] if not arg.startswith('-')), '')
    if Path(args[0]).name in ('agent-run', 'maven_queue.py') or Path(script).name == 'maven_queue.py':
        raise ValueError('Run queued commands separately, outside the worktree lock')
    return f'{int(seconds)}s', args


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--worktree', type=Path, default=Path.cwd())
    parser.add_argument('--cwd', type=Path, default=Path.cwd())
    parser.add_argument('--audit-report', type=Path, required=True)
    parser.add_argument('--estimate-seconds', type=float, default=1800)
    parser.add_argument('--cores', type=int, default=4)
    parser.add_argument('--mem', default='4G')
    parser.add_argument('--vram', help='GPU memory estimate for the rendered measurement only')
    for flag in ('--prepare', '--analyse'):
        parser.add_argument(flag, nargs=2, metavar=('SECONDS', 'COMMAND'),
                            help='Shared stage with its own estimate. Quote the command as one argument, no shell.')
    parser.add_argument('command', nargs=argparse.REMAINDER)
    args = parser.parse_args(argv)
    command = args.command[1:] if args.command[:1] == ['--'] else args.command
    if not command:
        parser.error('a prebuilt measurement command is required')
    if not sys.platform.startswith('linux') or not Path('/proc').is_dir():
        parser.error('Linux /proc is required for bypass detection')
    if not math.isfinite(args.estimate_seconds) or args.estimate_seconds <= 0 or args.cores <= 0:
        parser.error('a positive finite estimate and positive core count are required')

    from maven_queue import worktree_build_slot
    root = Path(subprocess.check_output(['git', 'rev-parse', '--show-toplevel'],
                                        cwd=args.worktree, text=True).strip()).resolve()
    try:
        # In particular do not wait for the tree from inside an exclusive job.
        if agent_lease() is not None:
            parser.error('Start the isolated benchmark directly, outside any existing agent-run job')
        prepare = parse_stage(args.prepare)
        analyse = parse_stage(args.analyse)
        with handle_termination(), worktree_build_slot(root) as tree_fd:
            resources = dict(cores=args.cores, mem=args.mem, tree_fd=tree_fd)
            if prepare:
                status = run_admitted(shared_stage, str(root), str(args.cwd), *prepare[1],
                                      label='runtime-performance-prepare', est=prepare[0], **resources)
                if status:
                    return status
            status = run_admitted(measure, str(root), str(args.cwd), str(args.audit_report), *command,
                                  label='runtime-performance-measurement', exclusive=True, vram=args.vram,
                                  est=f'{math.ceil(args.estimate_seconds)}s', **resources)
            if status or not analyse:
                return status
            return run_admitted(shared_stage, str(root), str(args.cwd), *analyse[1],
                                label='runtime-performance-analyse', est=analyse[0], **resources)
    except ValueError as error:
        parser.error(str(error))
    except KeyboardInterrupt:
        return 130


if __name__ == '__main__':
    raise SystemExit(main())
