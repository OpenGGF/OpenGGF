#!/usr/bin/env python3
"""Linux agent-run test and Maven launcher for OpenGGF.

Coordinates local Maven/test runs through `agent-run` (when available on PATH),
serializes concurrent access to the same worktree's `target/` directory via
`fcntl.flock`, auto-discovers verified cartridge ROMs and Sonic CD disc images
through `rom_inputs.py`, and defaults to display-free surfaceless EGL rendering.

On 64-bit HotSpot 25, --compact-maven trades extra collections for a
smaller compiler footprint. It leaves the test forks and heap limit alone.

Usage:
  python3 tools/testing/maven_queue.py --suite main [--forks 2] [--no-roms]
  python3 tools/testing/maven_queue.py --suite guards
  python3 tools/testing/maven_queue.py --suite trace [--forks 2]
  python3 tools/testing/maven_queue.py --suite trace-torture [--forks 2] [--fill-missing | --filter REGEX]
  python3 tools/testing/maven_queue.py --suite segment s3k/runs/.../hcz
  python3 tools/testing/maven_queue.py --suite i18n [--base origin/develop]
  python3 tools/testing/maven_queue.py --suite all [--forks 2]
  python3 tools/testing/maven_queue.py [--no-roms] --batch TestFoo TestBar
  python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestFoo test
"""

from contextlib import ExitStack, contextmanager
import fcntl
import os
from pathlib import Path
import re
import shutil
import signal
import subprocess
import sys
import time
import uuid

SCRIPT_DIR = Path(__file__).resolve().parent


def _rom_inputs():
    if str(SCRIPT_DIR) not in sys.path:
        sys.path.insert(0, str(SCRIPT_DIR))
    import rom_inputs
    return rom_inputs

SUITE_DEFAULTS = {
    'main': {'cores': 4, 'mem': '4G', 'est': '5m'},
    'guards': {'cores': 3, 'mem': '4G', 'est': '3m'},
    'trace': {'cores': 4, 'mem': '4G', 'est': '10m'},
    'trace-torture': {'cores': 4, 'mem': '5G', 'est': '30m'},
    'segment': {'cores': 3, 'mem': '3G', 'est': '2m'},
    'i18n': {'cores': 1, 'mem': '512M', 'est': '30s'},
    'all': {'cores': 4, 'mem': '4500M', 'est': '7m'},
    'focused': {'cores': 3, 'mem': '3G', 'est': '90s'},
    'build': {'cores': 3, 'mem': '3G', 'est': '60s'},
}

TEST_GOALS = frozenset({'test', 'surefire:test', 'verify', 'integration-test', 'package', 'install'})


def repo_root(cwd=None):
    base = Path(cwd or Path.cwd()).resolve()
    try:
        out = subprocess.check_output(
            ['git', 'rev-parse', '--show-toplevel'],
            cwd=base, stderr=subprocess.DEVNULL, text=True).strip()
        if out:
            return Path(out).resolve()
    except (OSError, subprocess.CalledProcessError):
        pass
    return base


def _git_dir(root):
    root = Path(root).resolve()
    try:
        out = subprocess.check_output(
            ['git', 'rev-parse', '--absolute-git-dir'],
            cwd=root, stderr=subprocess.DEVNULL, text=True).strip()
        if out:
            return Path(out).resolve()
    except (OSError, subprocess.CalledProcessError):
        pass
    return root / '.git'


def _open_lock(stack, lock_path):
    lock_path.parent.mkdir(parents=True, exist_ok=True)
    handle = open(lock_path, 'a+', encoding='utf-8')
    stack.callback(handle.close)
    return handle


def _acquire(handle, *, shared=False):
    try:
        mode = fcntl.LOCK_SH if shared else fcntl.LOCK_EX
        fcntl.flock(handle.fileno(), mode | fcntl.LOCK_NB)
        return True
    except BlockingIOError:
        return False


def _unlock(handle):
    try:
        fcntl.flock(handle.fileno(), fcntl.LOCK_UN)
    except OSError:
        pass


def check_deadline(deadline):
    if deadline is not None and time.monotonic() >= deadline:
        raise TimeoutError('Timed out waiting for worktree lock')


@contextmanager
def worktree_build_slot(root, *, deadline=None):
    """Serialize concurrent Maven/tool writes to the same worktree's target/."""
    root = Path(root).resolve()
    lock_path = _git_dir(root) / 'maven-worktree.lock'
    with ExitStack() as stack:
        lease = _open_lock(stack, lock_path)
        started = next_notice = time.monotonic()
        while not _acquire(lease):
            check_deadline(deadline)
            now = time.monotonic()
            if now >= next_notice:
                print(f'Waiting for worktree build/test lock ({now - started:.0f}s): {root}',
                      flush=True)
                next_notice = now + 30
            time.sleep(0.2)
        stack.callback(_unlock, lease)
        yield lease.fileno()


def inherited_slot(fd, extra=()):
    """Keep the worktree lock file descriptor open in child processes."""
    descriptors = (fd if isinstance(fd, tuple) else () if fd is None else (fd,)) + tuple(extra)
    if os.name != 'posix' or not descriptors:
        return {}
    return {'pass_fds': descriptors}


@contextmanager
def handle_termination():
    """Route SIGTERM through KeyboardInterrupt so subprocess cleanup runs."""
    previous = signal.getsignal(signal.SIGTERM)

    def terminate(signum, frame):
        raise KeyboardInterrupt

    signal.signal(signal.SIGTERM, terminate)
    try:
        yield
    finally:
        signal.signal(signal.SIGTERM, previous)


def is_test_invocation(mvn_args):
    # A later -D definition replaces the same property, including an explicit false.
    skips = {}
    for arg in mvn_args:
        key, sep, value = arg.partition('=')
        if key in ('-DskipTests', '-Dmaven.test.skip'):
            skips[key] = not sep or value.lower() == 'true'
    if any(skips.values()):
        return False
    return any(arg in TEST_GOALS or arg.startswith('-Dtest=') for arg in mvn_args)


def has_flag_prefix(args, prefix):
    return any(arg == prefix or arg.startswith(prefix + '=') for arg in args)


def _caller_supplied_rom_props(mvn_args, env):
    ri = _rom_inputs()
    supplied = set()
    all_props = ri.injected_properties() | set(ri.CALLER_ALIASES)
    for arg in mvn_args:
        if not arg.startswith('-D'):
            continue
        key = arg[2:].split('=', 1)[0]
        if key in all_props:
            supplied.add(ri.CALLER_ALIASES.get(key, key))
    for prop, env_var in ri.ROM_ENVIRONMENT.items():
        if env.get(env_var):
            supplied.add(prop)
    return supplied


def discover_rom_flags(root, mvn_args, *, env, no_roms=False, rom_dir=None):
    """Return (-D... flags, summary line) for verified ROMs and Sonic CD CHD."""
    if no_roms:
        return [], 'ROM properties disabled (--no-roms)'
    ri = _rom_inputs()
    caller = _caller_supplied_rom_props(mvn_args, env)
    discovered = ri.rom_args(root, rom_directory=rom_dir)
    injected = []
    found_names = []
    for flag in discovered:
        prop = flag[2:].split('=', 1)[0]
        if prop in caller:
            continue
        injected.append(flag)
        found_names.append(prop)
    all_known = sorted(ri.injected_properties())
    present = set(found_names) | caller
    missing = [p for p in all_known if p not in present]
    summary = (
        f'ROM properties found={",".join(sorted(present)) or "none"} '
        f'missing={",".join(missing) or "none"}'
    )
    return injected, summary


def build_headless_env(base_env, *, keep_display=False):
    env = dict(base_env)
    if not keep_display:
        env.pop('DISPLAY', None)
        env.pop('WAYLAND_DISPLAY', None)
    return env


def compact_maven(env, root):
    """Tune Maven alone. Never set JAVA_TOOL_OPTIONS or cap the compiler heap."""
    sources = {key: env.get(key, '') for key in
               ('MAVEN_OPTS', 'JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS', '_JAVA_OPTIONS')}
    config = root / '.mvn/jvm.config'
    if config.is_file():
        sources['.mvn/jvm.config'] = config.read_text()
    for source, options in sources.items():
        if re.search(r'-Xmn|-XX:(?:[+-]Use(?:\w+GC|CompactObjectHeaders)\b|(?:MaxNewSize|NewSize|NewRatio)=)',
                     options):
            raise SystemExit(f'Existing JVM tuning in {source}. Rerun without --compact-maven.')
    extra = '-XX:+UseParallelGC -XX:+UseCompactObjectHeaders -XX:MaxNewSize=768m'
    env['MAVEN_OPTS'] = (sources['MAVEN_OPTS'] + ' ' + extra).strip()
    print(f'Additional MAVEN_OPTS: {extra}', flush=True)


def _default_agent_run_bin():
    found = shutil.which('agent-run')
    if found:
        return found
    candidate = Path.home() / '.local' / 'bin' / 'agent-run'
    if candidate.is_file() and os.access(candidate, os.X_OK):
        return str(candidate)
    return None


def wrap_with_agent_run(command, *, cores, mem, est, java_cores=True,
                        use_agent_run=True, agent_run_bin=None):
    """Wrap command with `agent-run` when installed and enabled."""
    if not use_agent_run:
        return list(command)
    executable = agent_run_bin or _default_agent_run_bin()
    if not executable:
        return list(command)
    wrapped = [executable, '--cores', str(cores), '--mem', str(mem), '--est', str(est)]
    if java_cores:
        wrapped.append('--java-cores')
    wrapped.append('--')
    wrapped.extend(command)
    return wrapped


def parse_wrapper_args(argv):
    """Split wrapper options from pass-through Maven arguments."""
    opts = {
        'suite': None,
        'segment': None,
        'filter': None,
        'fill_missing': False,
        'forks': None,
        'cores': None,
        'mem': None,
        'est': None,
        'base': 'origin/develop',
        'no_roms': False,
        'rom_dir': None,
        'no_agent_run': False,
        'display': False,
        'dry_run': False,
    }
    mvn_args = []
    i = 0
    while i < len(argv):
        arg = argv[i]
        if arg == '--':
            mvn_args.extend(argv[i + 1:])
            break
        if arg in ('--suite', '--forks', '--cores', '--mem', '--est', '--base', '--rom-dir', '--filter'):
            if i + 1 >= len(argv):
                raise SystemExit(f'Missing value for {arg}')
            key = arg[2:].replace('-', '_')
            opts[key] = argv[i + 1]
            i += 2
            if key == 'suite' and opts['suite'] == 'segment' and i < len(argv) and not argv[i].startswith('-'):
                opts['segment'] = argv[i]
                i += 1
            continue
        if arg == '--segment':
            if i + 1 >= len(argv):
                raise SystemExit('Missing value for --segment')
            opts['segment'] = argv[i + 1]
            i += 2
            continue
        if arg == '--batch':
            # The remaining arguments are literal classes under one test
            # configuration. Leave arbitrary Maven selectors to pass-through.
            names = list(dict.fromkeys(argv[i + 1:]))
            if not names or not all(part.isidentifier() for name in names for part in name.split('.')):
                raise SystemExit('--batch needs test class names as separate arguments after all options')
            if (opts['suite'] is not None or opts['segment'] is not None or opts['filter'] is not None
                    or opts['fill_missing'] or any(not arg.startswith('-Dopenggf.test.tmpdir=')
                                                   and arg != '-Dmse=off' for arg in mvn_args)):
                raise SystemExit('--batch runs the default profile. Use raw Maven arguments separately.')
            opts['batch'] = True
            mvn_args.extend(['-B', '-Dtest=' + ','.join(names), 'test'])
            break
        if arg == '--fill-missing':
            opts['fill_missing'] = True
            i += 1
            continue
        if arg == '--no-roms':
            opts['no_roms'] = True
            i += 1
            continue
        if arg == '--no-agent-run':
            opts['no_agent_run'] = True
            i += 1
            continue
        if arg == '--compact-maven':
            opts['compact_maven'] = True
            i += 1
            continue
        if arg in ('--display', '--keep-display'):
            opts['display'] = True
            i += 1
            continue
        if arg == '--dry-run':
            opts['dry_run'] = True
            i += 1
            continue
        if arg in ('-h', '--help') and not mvn_args and opts['suite'] is None:
            print(__doc__)
            raise SystemExit(0)
        mvn_args.append(arg)
        i += 1
    if '--lean' in mvn_args:
        raise SystemExit(
            '--lean was retired. Even a single -Dtest selector can trigger full compilation. '
            'The Maven compiler uses the build JVM heap (check MAVEN_OPTS). '
            'Surefire forks have a separate heap (check surefire.argLine). '
            'Rerun the queued command without --lean.')
    return opts, mvn_args


def build_suite_steps(opts, extra_mvn_args, rom_flags):
    """Build the ordered list of commands to run for a preset or pass-through call."""
    suite = opts['suite']
    if opts['fill_missing'] and (suite != 'trace-torture' or opts['filter']
                                 or any(has_flag_prefix(extra_mvn_args, flag) for flag in
                                        ('-Dtest', '-Dtrace.torture.filter', '-Dtrace.segment'))):
        raise SystemExit('--fill-missing requires an unfiltered --suite trace-torture')
    forks = int(opts['forks']) if opts['forks'] is not None else None
    fork_flags = [f'-Dsurefire.forkCount={forks}'] if forks is not None else []
    egl_flag = [] if opts['display'] else ['-Dopenggf.headless.gl=surfaceless-egl']

    def mvn_cmd(*parts, include_roms=True, include_egl=True, include_forks=True):
        cmd = ['mvn', '-Dmse=off', '-B']
        if include_egl and not has_flag_prefix(extra_mvn_args, '-Dopenggf.headless.gl'):
            cmd.extend(egl_flag)
        if include_forks:
            cmd.extend(fork_flags)
        cmd.extend(parts)
        cmd.extend(extra_mvn_args)
        if include_roms:
            cmd.extend(rom_flags)
        return cmd

    if suite is None:
        if not extra_mvn_args:
            raise SystemExit('Provide --suite <main|guards|trace|trace-torture|segment|i18n|all> or Maven arguments.')
        cmd = ['mvn']
        if not has_flag_prefix(extra_mvn_args, '-Dmse'):
            cmd.append('-Dmse=off')
        if is_test_invocation(extra_mvn_args) and not opts['display'] and not has_flag_prefix(extra_mvn_args, '-Dopenggf.headless.gl'):
            cmd.append('-Dopenggf.headless.gl=surfaceless-egl')
        cmd.extend(fork_flags)
        cmd.extend(extra_mvn_args)
        if is_test_invocation(extra_mvn_args):
            cmd.extend(rom_flags)
        if opts.get('batch'):
            # Allocate the report directory after admission. Retrying a
            # detached ticket must send the same command to the scheduler.
            return [[sys.executable, '-B', str(SCRIPT_DIR / 'focused_batch.py'), *cmd]]
        return [cmd]

    if suite == 'main':
        return [mvn_cmd('test-compile', 'surefire:test')]
    if suite == 'guards':
        return [mvn_cmd('-Pguards', 'test-compile', 'surefire:test',
                        '-Dopenggf.surefire.reports=target/guard-reports',
                        include_roms=False, include_egl=False, include_forks=False)]
    if suite == 'trace':
        return [mvn_cmd('-Ptrace-replay', 'test-compile', 'surefire:test')]
    if suite == 'trace-torture':
        filter_flags = [f'-Dtrace.torture.filter={opts["filter"]}'] if opts['filter'] else []
        sweep = uuid.uuid4().hex
        def property_value(key, default):
            prefix = f'-D{key}='
            return next((arg[len(prefix):] for arg in reversed(extra_mvn_args)
                         if arg.startswith(prefix)), default)
        reports = property_value('openggf.trace.reports', 'target/trace-reports')
        fixtures = property_value('openggf.trace.fixtureRoot', 'src/test/resources/traces')
        sweep_flag = f'-Dopenggf.trace.sweep={sweep}'
        summary = [sys.executable, 'tools/testing/summarize_trace_torture.py', '--reports', reports,
                   '--traces-root', fixtures, '--sweep', sweep]
        steps = [mvn_cmd('-Ptrace-torture', *filter_flags, sweep_flag, 'test-compile', 'surefire:test')]
        if opts['fill_missing']:
            pending = Path(reports) / 'coverage' / f'{sweep}.txt'
            steps.append([*summary, '--pending', str(pending)])
            steps.append(mvn_cmd('-Ptrace-segment', f'-Dtrace.segment=@{pending}', sweep_flag, 'surefire:test'))
            summary.append('--require-complete')
        return [*steps, summary]
    if suite == 'segment':
        segment = opts['segment']
        if not segment:
            raise SystemExit('--suite segment requires a segment path, e.g. s3k/runs/.../hcz')
        return [mvn_cmd('-Ptrace-segment', f'-Dtrace.segment={segment}',
                        'test-compile', 'surefire:test')]
    if suite == 'i18n':
        return [
            [sys.executable, '-m', 'unittest', 'discover', '-s', 'tools/i18n', '-p', 'test_*.py'],
            [sys.executable, 'tools/i18n/catalogs.py', 'check'],
            [sys.executable, 'tools/i18n/catalogs.py', 'warn-gaps', '--base', opts['base']],
        ]
    if suite == 'all':
        return [
            mvn_cmd('test-compile', include_roms=False, include_egl=False, include_forks=False),
            mvn_cmd('surefire:test'),
            mvn_cmd('-Pguards', 'surefire:test',
                    '-Dopenggf.surefire.reports=target/guard-reports',
                    include_roms=False, include_egl=False, include_forks=False),
            [sys.executable, '-m', 'unittest', 'discover', '-s', 'tools/i18n', '-p', 'test_*.py'],
            [sys.executable, 'tools/i18n/catalogs.py', 'check'],
            [sys.executable, 'tools/i18n/catalogs.py', 'warn-gaps', '--base', opts['base']],
        ]
    raise SystemExit(f'Unknown --suite: {suite} (expected main, guards, trace, trace-torture, segment, i18n, all)')


def choose_resources(opts, extra_mvn_args):
    suite = opts['suite']
    if suite in SUITE_DEFAULTS:
        defaults = dict(SUITE_DEFAULTS[suite])
    elif is_test_invocation(extra_mvn_args):
        defaults = dict(SUITE_DEFAULTS['focused'])
    else:
        defaults = dict(SUITE_DEFAULTS['build'])

    forks = int(opts['forks']) if opts['forks'] is not None else 1
    if forks > 1 and opts['mem'] is None:
        defaults['mem'] = f'{min(8, 2 * forks + 1)}G'
    if forks > 1 and opts['cores'] is None:
        defaults['cores'] = max(defaults['cores'], 2 * forks)

    return (
        int(opts['cores']) if opts['cores'] is not None else defaults['cores'],
        opts['mem'] or defaults['mem'],
        opts['est'] or defaults['est'],
    )


def main(argv=None):
    opts, extra_mvn_args = parse_wrapper_args(sys.argv[1:] if argv is None else list(argv))
    root = repo_root()
    env = build_headless_env(os.environ, keep_display=opts['display'])
    if opts.get('compact_maven'):
        if opts['suite'] == 'i18n':
            raise SystemExit('--suite i18n does not run Maven')
        compact_maven(env, root)

    need_roms = (
        opts['suite'] in ('main', 'trace', 'trace-torture', 'segment', 'all')
        or (opts['suite'] is None and is_test_invocation(extra_mvn_args))
    )
    if need_roms:
        rom_flags, rom_summary = discover_rom_flags(
            root, extra_mvn_args, env=env, no_roms=opts['no_roms'], rom_dir=opts['rom_dir'])
        print(rom_summary, flush=True)
    else:
        rom_flags = []

    steps = build_suite_steps(opts, extra_mvn_args, rom_flags)
    cores, mem, est = choose_resources(opts, extra_mvn_args)
    use_agent_run = (not opts['no_agent_run']) and (env.get('CI') != 'true')
    java_cores = opts['suite'] != 'i18n'

    if len(steps) == 1:
        wrapped = wrap_with_agent_run(
            steps[0], cores=cores, mem=mem, est=est,
            java_cores=java_cores, use_agent_run=use_agent_run)
        run_steps = [wrapped]
    else:
        # Run multi-step suites inside a single agent-run reservation so the
        # reservation stays continuous across compile -> main -> guards -> i18n.
        # For trace-torture, always emit the frame ledger summary even if some
        # frontier tests fail, while preserving Maven's exit code.
        if opts['suite'] == 'trace-torture':
            script = (
                'import json, os, subprocess, sys\n'
                'cmds = json.loads(sys.argv[1])\n'
                'rc = subprocess.run(cmds[0]).returncode\n'
                'for post in cmds[1:]:\n'
                '    if "-Ptrace-segment" in post:\n'
                '        pending = next(arg.split("@", 1)[1] for arg in post if arg.startswith("-Dtrace.segment=@"))\n'
                '        if not os.path.isfile(pending) or not os.path.getsize(pending):\n'
                '            continue\n'
                '    summary_rc = subprocess.run(post).returncode\n'
                '    rc = rc or summary_rc\n'
                'sys.exit(rc)\n'
            )
        else:
            script = (
                'import json, subprocess, sys\n'
                'for cmd in json.loads(sys.argv[1]):\n'
                '    r = subprocess.run(cmd)\n'
                '    if r.returncode != 0:\n'
                '        sys.exit(r.returncode)\n'
            )
        import json
        batch = [sys.executable, '-c', script, json.dumps(steps)]
        wrapped = wrap_with_agent_run(
            batch, cores=cores, mem=mem, est=est,
            java_cores=java_cores, use_agent_run=use_agent_run)
        run_steps = [wrapped]

    if opts['dry_run']:
        for step in steps:
            print('STEP:', ' '.join(step))
        print(f'AGENT_RUN: cores={cores} mem={mem} est={est} enabled={use_agent_run}')
        return 0

    with handle_termination(), worktree_build_slot(root) as fd:
        # An already admitted caller may run --no-agent-run. Keep its
        # execution lease live through the batch worker and Maven.
        extra = ()
        if opts.get('batch') and not use_agent_run and 'AGENT_RUN_LEASE_FD' in env:
            from diagnostic_process import agent_lease
            extra = (agent_lease(required=True),)
        lease_kwargs = inherited_slot(fd, extra)
        for cmd in run_steps:
            proc = subprocess.Popen(cmd, cwd=root, env=env, **lease_kwargs)
            try:
                rc = proc.wait()
            except KeyboardInterrupt:
                proc.terminate()
                try:
                    proc.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    proc.kill()
                    proc.wait()
                return 130
            if rc != 0:
                return rc
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
