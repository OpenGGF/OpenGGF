"""Unit tests for the Linux agent-run test launcher (maven_queue.py) and rom_inputs.py."""

import json
import os
from pathlib import Path
import re
import shlex
import signal
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

TOOLS_TESTING = Path(__file__).resolve().parent
if str(TOOLS_TESTING) not in sys.path:
    sys.path.insert(0, str(TOOLS_TESTING))

import maven_queue
import rom_inputs


class TraceCommandExamples(unittest.TestCase):
    """Check the line-oriented Bash examples in trace skills without executing them."""

    @staticmethod
    def unqueued(source):
        fence, command = None, ''
        for number, raw in enumerate(source.splitlines(), 1):
            line = raw.strip()
            if line.startswith('~~~') or line.startswith('```'):
                if fence is None:
                    fence = line
                elif line == fence[:3]:
                    fence, command = None, ''
                continue
            if not fence or fence[3:].strip() not in {'sh', 'shell', 'bash'}:
                continue
            if not command:
                start = number
            command += line.removesuffix('\\') + ' '
            if line.endswith('\\'):
                continue
            lexer = shlex.shlex(command, posix=True, punctuation_chars=';&|')
            lexer.whitespace_split = True
            parts = []
            for token in [*lexer, ';']:
                if token not in {';', '&&', '||', '|', '&'}:
                    parts.append(token)
                    continue
                # Maintained examples include working-directory changes and inline environment settings.
                while parts and (parts[0] in {'env', 'command'} or re.match(r'^[A-Za-z_]\w*=', parts[0])):
                    parts.pop(0)
                if (parts and Path(parts[0]).name in {'mvn', 'mvnw', 'mvn.cmd', 'mvnw.cmd'}
                        and maven_queue.is_test_invocation(parts[1:])):
                    yield start
                parts = []
            command = ''

    def test_direct_test_runs_in_shell_examples_are_rejected(self):
        for command in ('mvn test', './mvnw verify', 'mvn package', 'mvn surefire:test',
                        'cd "$WORKTREE" && mvn -Ptrace-replay "-Dtest=$TRACE_TEST" test',
                        'env JAVA_HOME="$JDK" mvn -DskipTests=false package',
                        'mvn -DskipTests=true -DskipTests=false package',
                        'mvn -Dmse=off \\\n  "-Ds3k.rom.path=/absolute/game.gen" test'):
            with self.subTest(command=command):
                self.assertEqual([2], list(self.unqueued(f'```bash\n{command}\n```')))

    def test_queued_build_only_and_explanatory_text_are_allowed(self):
        for command in ('python3 tools/testing/maven_queue.py --suite trace',
                        'python3 "/absolute/Main/tools/testing/maven_queue.py" test',
                        'mvn compile', 'mvn test-compile', 'mvn -DskipTests package',
                        'mvn package -Dmaven.test.skip=true', '# mvn test', 'echo "mvn test"'):
            with self.subTest(command=command):
                self.assertEqual([], list(self.unqueued(f'```sh\n{command}\n```')))
        prose = 'Avoid `mvn test`.\n> ```bash\n> mvn test\n> ```\n```text\nmvn test\n```'
        self.assertEqual([], list(self.unqueued(prose)))

    def test_current_trace_examples_and_their_mirrors(self):
        root = TOOLS_TESTING.parents[1]
        skills = root / '.agents/skills'
        trace = sorted(skills.glob('*trace*/SKILL.md'))
        self.assertIn(skills / 'trace-replay-bug-fixing/SKILL.md', trace)
        for skill in trace:
            with self.subTest(skill=skill.relative_to(root)):
                mirror = root / '.claude/skills' / skill.relative_to(skills)
                self.assertEqual(skill.read_bytes(), mirror.read_bytes())
                self.assertEqual([], list(self.unqueued(skill.read_text(encoding='utf-8'))),
                                 'Run tests through tools/testing/maven_queue.py')


class MavenQueueTests(unittest.TestCase):
    def test_obsolete_lean_requests_stop_before_discovery_or_admission(self):
        for args in (['--lean', '-Dtest=Example', 'test'], ['--suite', 'main', '--lean', '--dry-run'],
                     ['--', '--lean', 'test-compile']):
            with self.subTest(args=args), patch.object(maven_queue, 'repo_root',
                                                       side_effect=AssertionError("reached repository discovery")) as root:
                with self.assertRaisesRegex(SystemExit, 'Maven.*compiler.*Surefire.*without --lean'):
                    maven_queue.main(args)
                root.assert_not_called()

    def test_heap_diagnostics_do_not_consume_ordinary_maven_arguments(self):
        args = ['-Dmse=off', '-Dtest=Example', '-Dlabel=--lean', 'test']
        opts, extra = maven_queue.parse_wrapper_args(args)
        self.assertEqual(args, extra)
        self.assertEqual(maven_queue.SUITE_DEFAULTS['focused']['mem'],
                         maven_queue.choose_resources(opts, extra)[1])
        self.assertTrue(maven_queue.is_test_invocation(['package', '-Dmaven.test.skip', '-Dmaven.test.skip=false']))
        self.assertFalse(maven_queue.is_test_invocation(['package', '-DskipTests=false', '-DskipTests=true']))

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

    def test_compact_maven_only_changes_the_build_jvm_when_requested(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            mvn = root / 'mvn'
            mvn.write_text(f'#!{sys.executable}\n' + """
import json, os, sys
from pathlib import Path
Path('seen').write_text(json.dumps([sys.argv[1:], os.getenv('MAVEN_OPTS'), os.getenv('JAVA_TOOL_OPTIONS')]))
""")
            mvn.chmod(0o700)
            env = dict(os.environ, PATH=str(root) + os.pathsep + os.environ['PATH'],
                       MAVEN_OPTS='-Xmx4g -Dmy.property=yes', JAVA_TOOL_OPTIONS='-Djava.io.tmpdir=.')
            for key in ('JDK_JAVA_OPTIONS', '_JAVA_OPTIONS'):
                env.pop(key, None)
            args = [sys.executable, '-B', str(TOOLS_TESTING / 'maven_queue.py'), '--no-roms', '--no-agent-run']
            for flags in ([], ['--compact-maven']):
                with self.subTest(flags=flags):
                    subprocess.run([*args, *flags, '-Dtest=TestFoo', 'test'], env=env, cwd=root,
                                   capture_output=True, check=True, timeout=10)
                    command, opts, java = json.loads((root / 'seen').read_text())
                    self.assertEqual(['-Dmse=off', '-Dopenggf.headless.gl=surfaceless-egl', '-Dtest=TestFoo', 'test'],
                                     command)
                    self.assertEqual(env['JAVA_TOOL_OPTIONS'], java)
                    expected = env['MAVEN_OPTS'].split()
                    if flags:
                        expected.extend(['-XX:+UseParallelGC', '-XX:+UseCompactObjectHeaders', '-XX:MaxNewSize=768m'])
                    self.assertEqual(expected, opts.split())

    def test_compact_maven_rejects_conflicts_before_admission(self):
        for source, value in [('JAVA_TOOL_OPTIONS', '-XX:+UseG1GC'), ('MAVEN_OPTS', '-Xmn256m'),
                              ('JDK_JAVA_OPTIONS', '-XX:-UseCompactObjectHeaders'), ('_JAVA_OPTIONS', '-XX:NewSize=1g')]:
            with self.subTest(source=source), patch.dict(os.environ, {source: value}, clear=True), \
                    patch.object(maven_queue, 'wrap_with_agent_run', side_effect=AssertionError('admission')):
                with self.assertRaisesRegex(SystemExit, source):
                    maven_queue.main(['--compact-maven', 'compile'])

        with tempfile.TemporaryDirectory() as directory, patch.dict(os.environ, {}, clear=True):
            root = Path(directory)
            (root / '.mvn').mkdir()
            (root / '.mvn/jvm.config').write_text('-XX:MaxNewSize=1g\n')
            with patch.object(maven_queue, 'repo_root', return_value=root):
                with self.assertRaisesRegex(SystemExit, 'jvm.config'):
                    maven_queue.main(['--compact-maven', 'compile'])
                with self.assertRaisesRegex(SystemExit, 'does not run Maven'):
                    maven_queue.main(['--suite', 'i18n', '--compact-maven'])

    def test_suite_main_uses_surfaceless_egl_and_optional_forks(self):
        opts, extra = maven_queue.parse_wrapper_args(['--suite', 'main', '--forks', '2'])
        steps = maven_queue.build_suite_steps(opts, extra, ['-Ds3k.rom.path=/roms/s3k.gen'])
        compile_cmd, test_cmd = steps
        self.assertEqual([x for x in compile_cmd if x != 'test-compile'],
                         [x for x in test_cmd if x != 'surefire:test'])
        self.assertIn('test-compile', compile_cmd)
        self.assertNotIn('surefire:test', compile_cmd)
        self.assertIn('surefire:test', test_cmd)
        self.assertNotIn('test-compile', test_cmd)
        self.assertIn('-Dopenggf.headless.gl=surfaceless-egl', test_cmd)
        self.assertIn('-Dsurefire.forkCount=2', test_cmd)
        self.assertIn('-Ds3k.rom.path=/roms/s3k.gen', test_cmd)

    def test_suite_guards_omits_roms_and_uses_guard_reports_dir(self):
        opts, extra = maven_queue.parse_wrapper_args(['--suite', 'guards', '--forks', '4'])
        compile_cmd, test_cmd = maven_queue.build_suite_steps(opts, extra, ['-Ds3k.rom.path=/roms/s3k.gen'])
        self.assertIn('test-compile', compile_cmd)
        self.assertIn('surefire:test', test_cmd)
        for cmd in (compile_cmd, test_cmd):
            self.assertIn('-Pguards', cmd)
            self.assertIn('-Dopenggf.surefire.reports=target/guard-reports', cmd)
            self.assertNotIn('-Ds3k.rom.path=/roms/s3k.gen', cmd)
            self.assertNotIn('-Dsurefire.forkCount=4', cmd)
            self.assertNotIn('-Dopenggf.headless.gl=surfaceless-egl', cmd)

    def test_suite_segment_passes_trace_segment_property(self):
        opts, extra = maven_queue.parse_wrapper_args(
            ['--suite', 'segment', 's3k/runs/s3k-sonic-tails-complete-emeralds/hcz'])
        compile_cmd, test_cmd = maven_queue.build_suite_steps(opts, extra, ['-Ds3k.rom.path=/roms/s3k.gen'])
        for cmd in (compile_cmd, test_cmd):
            self.assertIn('-Ptrace-segment', cmd)
            self.assertIn('-Dtrace.segment=s3k/runs/s3k-sonic-tails-complete-emeralds/hcz', cmd)

    def test_extra_goals_and_custom_options_run_once(self):
        opts, _ = maven_queue.parse_wrapper_args(['--suite', 'trace'])
        for extra in (['package'], ['-f', 'custom.xml'], ['-Pcustom'], ['-l', 'report.log']):
            cmd, = maven_queue.build_suite_steps(opts, extra, [])
            self.assertEqual(['test-compile', 'surefire:test', *extra], cmd[-len(extra)-2:])
        # A second clean would erase the tests before Surefire can run them.
        with patch.dict(os.environ, MAVEN_ARGS='-B clean'):
            cmd, = maven_queue.build_suite_steps(opts, [], [])
            self.assertEqual(['test-compile', 'surefire:test'], cmd[-2:])
        with patch.dict(os.environ, MAVEN_ARGS='-B -Dstyle.color=never'):
            self.assertEqual(2, len(maven_queue.build_suite_steps(opts, [], [])))

    def test_warm_preset_reuses_the_maven_jvm_but_still_checks_sources(self):
        for suite in ('main', 'trace', 'segment', 'guards', 'trace-torture'):
            args = ['--suite', suite, '--segment', 's1/example', '--no-roms', '-Dtest=Example']
            opts, extra = maven_queue.parse_wrapper_args(args)
            steps = maven_queue.build_suite_steps(opts, extra, [], cold=False)
            self.assertEqual(['test-compile', 'surefire:test', '-Dtest=Example'], steps[0][-3:])
            self.assertEqual(2 if suite == 'trace-torture' else 1, len(steps))

    def test_suite_trace_torture_uses_profile_filter_and_frame_summary(self):
        opts, extra = maven_queue.parse_wrapper_args(
            ['--suite', 'trace-torture', '--forks', '2', '--filter', '^s1/',
             '-Dopenggf.trace.reports=target/fresh-reports', '-Dopenggf.trace.fixtureRoot=fixtures'])
        compile_cmd, test_cmd, summary = maven_queue.build_suite_steps(opts, extra, ['-Dsonic1.rom.path=/roms/s1.gen'])
        self.assertIn('tools/testing/summarize_trace_torture.py', summary)
        self.assertEqual('target/fresh-reports', summary[summary.index('--reports') + 1])
        self.assertEqual('fixtures', summary[summary.index('--traces-root') + 1])
        sweep = summary[summary.index('--sweep') + 1]
        for cmd in (compile_cmd, test_cmd):
            self.assertIn('-Ptrace-torture', cmd)
            self.assertIn('-Dtrace.torture.filter=^s1/', cmd)
            self.assertIn('-Dsurefire.forkCount=2', cmd)
            self.assertIn('-Dsonic1.rom.path=/roms/s1.gen', cmd)
            self.assertIn('-Dopenggf.trace.sweep=' + sweep, cmd)

    def test_only_jobs_with_forks_reserve_extra_capacity(self):
        for args in (['--suite', 'guards'], ['--suite', 'i18n'], ['package', '-DskipTests'], ['test-compile']):
            plain, extra = maven_queue.parse_wrapper_args(args)
            many, _ = maven_queue.parse_wrapper_args(['--forks', '4', *args])
            self.assertEqual(maven_queue.choose_resources(plain, extra),
                             maven_queue.choose_resources(many, extra))
            self.assertEqual(maven_queue.queue_label(plain, extra), maven_queue.queue_label(many, extra))
        opts, extra = maven_queue.parse_wrapper_args(['--suite', 'main', '--forks', '3'])
        self.assertEqual((6, '7G'), maven_queue.choose_resources(opts, extra)[:2])
        opts, extra = maven_queue.parse_wrapper_args(
            ['--suite', 'guards', '--forks', '3', '--cores', '2', '--mem', '6G', '--est', '9m'])
        self.assertEqual((2, '6G', '9m'), maven_queue.choose_resources(opts, extra))

    def test_queue_labels_group_jobs_without_revealing_inputs(self):
        opts, extra = maven_queue.parse_wrapper_args(['--suite', 'main', '--forks', '2', '--no-roms'])
        self.assertEqual('OpenGGF main --forks 2 --no-roms', maven_queue.queue_label(opts, extra))
        self.assertEqual('OpenGGF main cold --forks 2 --no-roms',
                         maven_queue.queue_label(opts, extra, cold=True))
        self.assertEqual('OpenGGF main filtered --forks 2 --no-roms',
                         maven_queue.queue_label(opts, ['-Dtest=TestPrivate']))
        opts, extra = maven_queue.parse_wrapper_args(['-Dtest=TestPrivate', '-Ds3k.rom.path=/private/file', 'test'])
        label = maven_queue.queue_label(opts, extra)
        self.assertEqual('OpenGGF focused', label)
        self.assertIn(label, maven_queue.wrap_with_agent_run(
            ['mvn', 'test'], cores=3, mem='3G', est='1m', agent_run_bin='agent-run', label=label))

    @unittest.skipUnless(os.name == 'posix', 'uses a shell stand-in for Maven')
    def test_split_jobs_stop_on_compile_failure_and_preserve_sweep_failure(self):
        # Use the real summary so an older successful sweep cannot stay current.
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            (root / '.git').mkdir()
            launcher = root / 'mvn'
            launcher.write_text('#!/bin/sh\necho "$@" >> ran\n'
                                'case " $* " in *" test-compile "*) exit "$COMPILE_STATUS";; esac\n'
                                'exit 7\n', encoding='utf-8')
            launcher.chmod(0o755)
            summary = root / 'tools/testing/summarize_trace_torture.py'
            summary.parent.mkdir(parents=True)
            summary.symlink_to(TOOLS_TESTING / summary.name)
            marker = root / 'target/trace-reports/coverage/latest'
            marker.parent.mkdir(parents=True)
            marker.write_text('old-success\n')
            env = {'PATH': temp + os.pathsep + os.environ['PATH'], 'COMPILE_STATUS': '3'}
            with patch.dict(os.environ, env), patch.object(maven_queue, 'repo_root', return_value=root):
                flags = ['--no-roms', '--no-agent-run']
                self.assertEqual(3, maven_queue.main(['--suite', 'trace', *flags]))
                self.assertEqual('old-success', marker.read_text().strip())
                self.assertEqual(3, maven_queue.main(['--suite', 'trace-torture', '--fill-missing', *flags]))
                self.assertEqual(2, len((root / 'ran').read_text().splitlines()))
                self.assertNotIn('surefire:test', (root / 'ran').read_text())
                sweep = marker.read_text().strip()
                self.assertIn('-Dopenggf.trace.sweep=' + sweep, (root / 'ran').read_text())
                self.assertFalse((marker.parent / (sweep + '.txt')).exists())
                os.environ['COMPILE_STATUS'] = '0'
                self.assertEqual(7, maven_queue.main(['--suite', 'trace-torture', *flags]))
                self.assertIn('surefire:test', (root / 'ran').read_text())
                self.assertNotEqual(sweep, marker.read_text().strip())

    @unittest.skipUnless(os.name == 'posix', 'uses a shell stand-in for Maven')
    def test_sweep_ticket_is_stable_but_each_worker_has_a_fresh_ledger(self):
        def command(*args):
            opts, extra = maven_queue.parse_wrapper_args(['--suite', 'trace-torture', *args])
            return maven_queue.batch_command(opts, extra, [])

        retry = command('--fill-missing')
        self.assertEqual(retry, command('--fill-missing'))
        self.assertNotEqual(retry, command('--filter', '^s1/'))
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            launcher = root / 'mvn'
            launcher.write_text('#!/bin/sh\necho "$@" >> ran\n')
            launcher.chmod(0o755)
            summary = root / 'tools/testing/summarize_trace_torture.py'
            summary.parent.mkdir(parents=True)
            summary.write_text('import sys\nprint(*sys.argv[1:])\n')
            env = {**os.environ, 'PATH': temp + os.pathsep + os.environ['PATH']}
            ids = set()
            for _ in range(2):
                result = subprocess.run(retry, env=env, cwd=root, text=True,
                                        stdout=subprocess.PIPE, check=True)
                sweep, final = re.findall(r'--sweep (\w+)', result.stdout)
                self.assertEqual(sweep, final)
                self.assertIn(sweep + '.txt', result.stdout)
                ran = (root / 'ran').read_text().splitlines()
                for step in ran[-2:]:
                    self.assertIn('-Dopenggf.trace.sweep=' + sweep, step)
                ids.add(sweep)
            self.assertEqual(2, len(ids))

    def test_retry_keeps_its_ticket_after_another_build_warms_the_tree(self):
        with tempfile.TemporaryDirectory() as temp, \
                patch.object(maven_queue, 'repo_root', return_value=Path(temp)), \
                patch.object(maven_queue, 'wrap_with_agent_run') as wrap, patch('builtins.print'):
            def ticket(suite):
                maven_queue.main(['--suite', suite, '--no-roms', '--dry-run'])
                return wrap.call_args.args[0]

            suites = ('trace-torture', 'main')
            cold = [ticket(suite) for suite in suites]
            (Path(temp) / 'target/test-classes').mkdir(parents=True)
            self.assertEqual(cold, [ticket(suite) for suite in suites])

    def test_sweep_only_runs_the_requested_fill_when_the_ledger_is_nonempty(self):
        with tempfile.TemporaryDirectory() as temp:
            pending = Path(temp) / 'pending.txt'
            sweep = ['mvn', '-Ptrace-torture', 'surefire:test']
            fill = ['mvn', '-Ptrace-segment', f'-Dtrace.segment=@{pending}', 'surefire:test']
            ledger = ['summary', '--pending', str(pending)]
            final = ['summary']
            steps = [sweep, ledger, fill, final]
            for entries in ('', 's3k/act'):
                pending.write_text(entries)
                expected = [sweep, ledger, *([fill] if entries else []), final]
                with patch.object(subprocess, 'run') as run:
                    run.side_effect = [subprocess.CompletedProcess(cmd, 5 if cmd == final else 0)
                                       for cmd in expected]
                    self.assertEqual(5, maven_queue.run_suite_batch('trace-torture', steps))
                self.assertEqual(expected, [call.args[0] for call in run.call_args_list])

    @unittest.skipUnless(os.name == 'posix', 'uses a shell stand-in for Maven')
    def test_split_suite_keeps_a_single_maven_verdict_for_release_evidence(self):
        from compare_release_traces import completed_summary
        compiler = '[INFO] BUILD SUCCESS\n[INFO] Finished at: compiler'
        tests = ('[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0\n'
                 '[INFO] BUILD SUCCESS\n[INFO] Finished at: tests')
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            (root / '.git').mkdir()
            launcher = root / 'mvn'
            launcher.write_text('#!/bin/sh\ncase " $* " in *" test-compile "*) '
                                f'echo "{compiler}";; *) echo "{tests}";; esac\n')
            launcher.chmod(0o755)
            env = {**os.environ, 'PATH': temp + os.pathsep + os.environ['PATH'],
                   'GIT_CEILING_DIRECTORIES': str(root.parent)}
            result = subprocess.run([sys.executable, str(TOOLS_TESTING / 'maven_queue.py'),
                                     '--suite', 'trace', '--no-roms', '--no-agent-run'],
                                    cwd=root, env=env, stdout=subprocess.PIPE,
                                    stderr=subprocess.STDOUT, text=True, check=True)
            self.assertEqual((3, 0, 0, 0), completed_summary(result.stdout, result.returncode))
            self.assertEqual(compiler, (root / 'target/maven-queue-compile.log').read_text().strip())

    @unittest.skipUnless(sys.platform == 'linux', 'requires Linux child subreaping')
    def test_maven_observes_adopted_worker_exit_before_the_suite_finishes(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            (root / '.git').mkdir()
            # A route test stops its worker and the worker's descendant. It
            # waits for the descendant to disappear before Maven can return.
            launcher = root / 'mvn'
            launcher.write_text(f'#!{sys.executable}\n' + """
import os, sys, time
from pathlib import Path
if not os.fork():
    pid = os.fork()
    if not pid:
        os._exit(0)
    Path('worker.pid').write_text(str(pid))
    os._exit(0)
os.wait()
worker = Path('/proc') / Path('worker.pid').read_text()
end = time.monotonic() + 2
while worker.exists() and time.monotonic() < end:
    time.sleep(0.01)
sys.exit(9 if worker.exists() else 17)
""")
            launcher.chmod(0o755)
            # agent-run starts its payload in a second session.
            scheduler = root / 'agent-run'
            scheduler.write_text(f'#!{sys.executable}\nimport subprocess, sys\n'
                                 'sys.exit(subprocess.call(sys.argv[sys.argv.index("--") + 1:], '
                                 'start_new_session=True))\n')
            scheduler.chmod(0o755)
            env = {'PATH': temp + os.pathsep + os.environ['PATH'], 'CI': 'false'}
            with patch.dict(os.environ, env), patch.object(maven_queue, 'repo_root', return_value=root):
                for args in (['--no-agent-run', 'compile'], ['compile'], ['--no-agent-run', '--batch', 'A']):
                    with self.subTest(args=args), subprocess.Popen(
                            [sys.executable, '-c', 'raise SystemExit(37)']) as unrelated:
                        status = maven_queue.main(['--no-roms', *args])
                        self.assertEqual(17, status)
                        self.assertEqual(37, unrelated.wait())

    @unittest.skipUnless(sys.platform == 'linux', 'requires Linux child subreaping')
    def test_scheduler_exit_reaps_the_adopted_payload_before_unlocking(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            (root / '.git').mkdir()
            scheduler = root / 'agent-run'
            scheduler.write_text(f'#!{sys.executable}\n' + """
import subprocess, sys
from pathlib import Path
worker = ("import subprocess; child = subprocess.Popen(['sleep', '3'], start_new_session=True); "
          "print(child.pid, flush=True); child.wait()")
payload = subprocess.Popen([sys.executable, '-c', worker], start_new_session=True,
                           stdout=subprocess.PIPE, text=True)
Path('payload.pid').write_text(f'{payload.pid} {payload.stdout.readline()}')
raise SystemExit(23)
""")
            scheduler.chmod(0o755)
            env = {'PATH': temp + os.pathsep + os.environ['PATH'], 'CI': 'false'}
            with patch.dict(os.environ, env), patch.object(maven_queue, 'repo_root', return_value=root), \
                    subprocess.Popen(['cat'], stdin=subprocess.PIPE, start_new_session=True) as unrelated:
                status = maven_queue.main(['--no-roms', 'compile'])
                children = list(map(int, (root / 'payload.pid').read_text().split()))
                self.assertEqual(2, len(children))
                try:
                    self.assertEqual(23, status)
                    self.assertIsNone(unrelated.poll())
                    for child in children:
                        with self.assertRaises(ProcessLookupError):
                            os.kill(child, 0)
                    with maven_queue.worktree_build_slot(root, deadline=0):
                        pass
                finally:
                    for child in children:
                        if Path(f'/proc/{child}').exists():
                            os.waitpid(child, 0)

    @unittest.skipUnless(sys.platform == 'linux', 'requires Linux child subreaping')
    def test_cancelled_batch_reaps_compiler_before_unlocking(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            (root / '.git').mkdir()
            launcher = root / 'mvn'
            launcher.write_text('#!/bin/sh\necho $$ > compiler.pid\n'
                                'kill -TERM "$QUEUE_PID"\nexec sleep 10\n')
            launcher.chmod(0o755)
            # Only the queue subprocess receives the signal, as on a scheduler cancellation.
            runner = ('import os, sys, maven_queue; os.environ["QUEUE_PID"] = str(os.getpid()); '
                      'sys.exit(maven_queue.main())')
            env = {**os.environ, 'PATH': temp + os.pathsep + os.environ['PATH'],
                   'PYTHONPATH': str(TOOLS_TESTING), 'GIT_CEILING_DIRECTORIES': str(root.parent)}
            completed = subprocess.run(
                [sys.executable, '-c', runner, '--suite', 'main', '--no-roms', '--no-agent-run'],
                cwd=root, env=env, timeout=20)
            self.assertEqual(130, completed.returncode)
            with self.assertRaises(ProcessLookupError):
                os.kill(int((root / 'compiler.pid').read_text()), 0)
            with maven_queue.worktree_build_slot(root, deadline=0):
                pass

    @staticmethod
    def _install_bridge(directory, frames):
        game = directory.parents[2].name
        stage = {'trace_profile': game + '_special_stage', 'bk2_frame_offset': 4,
                 'trace_frame_count': 2, 'special_stage_index': 0}
        run = {'game': game, 'run_id': directory.parent.name, 'source_bk2': 'run.bk2', 'trace_schema': 5}
        special = directory.parent / 'ss'
        special.mkdir()
        (special / 'metadata.json').write_text(json.dumps({**stage, **run, 'segment_index': 0}), encoding='utf-8')
        (special / 'physics.csv').write_text('frame,input,lag\n0,0,0\n1,0,0\n', encoding='utf-8')
        (directory / 'metadata.json').write_text(json.dumps({
            **run, 'segment_index': 1, 'bk2_frame_offset': 7, 'trace_frame_count': frames}), encoding='utf-8')
        (directory.parent / 'run_manifest.json').write_text(json.dumps({
            **run,
            'segments': [{'dir': 'ss', 'kind': 'special_stage', **stage},
                         {'dir': directory.name, 'kind': 'level', 'bk2_frame_offset': 7, 'trace_frame_count': frames}],
            'transitions': [{'from_segment': 0, 'to_segment': 1, 'entry_kind': 'stage_exit'}]
        }), encoding='utf-8')
        (directory / 'physics.csv').write_text(
            'gameplay_frame_counter\n' + '0001\n' * frames, encoding='utf-8')

    def test_presentation_requires_both_a_stage_exit_and_no_gameplay_after_entry(self):
        import summarize_trace_torture as ledger
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            key = 's2/runs/r/return'
            directory = root / 'fixtures' / key
            directory.mkdir(parents=True)
            (directory / 'metadata.json').write_text('{"trace_frame_count": 3}', encoding='utf-8')
            coverage = root / 'reports/coverage'
            coverage.mkdir(parents=True)
            (coverage / 'row.jsonl').write_text(json.dumps({
                'sweep': 'test', 'fixture_root': str(root / 'fixtures'), 'fixture': key, 'lane': 'presentation',
                'compared': 3, 'errors': 0, 'complete': True}), encoding='utf-8')

            def summarize():
                return ledger.summarize_reports(coverage.parent, root / 'fixtures', sweep='test')

            with self.assertRaisesRegex(ValueError, 'presentation'):
                summarize()
            self._install_bridge(directory, 3)
            self.assertEqual(1, summarize()['passed_reports'])
            special = directory.parent / 'ss'
            metadata = special / 'metadata.json'
            actual = json.loads(metadata.read_text())
            metadata.unlink()
            with self.assertRaisesRegex(ValueError, 'presentation'):
                summarize()
            for change in ({'trace_profile': 'complete_run'}, {'bk2_frame_offset': 5},
                           {'trace_frame_count': 3}, {'special_stage_index': 1}, {'run_id': 'other'},
                           {'segment_index': False}, {'special_stage_index': False}, {'source_bk2': 'other.bk2'}):
                with self.subTest(change=change):
                    metadata.write_text(json.dumps({**actual, **change}))
                    with self.assertRaisesRegex(ValueError, 'presentation'):
                        summarize()
            metadata.write_text(json.dumps(actual))
            physics = special / 'physics.csv'
            original = physics.read_text()
            for invalid in ('frame\n0\n1\n', 'frame,input,lag\n0,0,0\n', 'frame,input,lag\n0,0,0\n0,0,0\n'):
                physics.write_text(invalid)
                with self.assertRaisesRegex(ValueError, 'presentation'):
                    summarize()
            physics.write_text(original)
            level = directory / 'metadata.json'
            before = level.read_text()
            level.write_text(json.dumps({**json.loads(before), 'bk2_frame_offset': 8}))
            with self.assertRaisesRegex(ValueError, 'presentation'):
                summarize()
            level.write_text(before)
            self.assertEqual(1, summarize()['passed_reports'])
            (directory / 'physics.csv').write_text(
                'gameplay_frame_counter\n0001\n0001\n0002\n', encoding='utf-8')
            with self.assertRaisesRegex(ValueError, 'presentation'):
                summarize()

    def test_sweep_counts_a_fixture_once_and_retains_failed_or_incomplete_evidence(self):
        import summarize_trace_torture as ledger
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            fixtures = root / 'fixtures'
            coverage = root / 'reports/coverage'
            coverage.mkdir(parents=True)
            for name in ('kis2/ehz1', 's1/runs/run/bridge', 's2/ehz1',
                         's3k/runs/run/aiz', 'scd/R11A'):
                (fixtures / name).mkdir(parents=True)
                (fixtures / name / 'metadata.json').write_text('{"trace_frame_count": 20}', encoding='utf-8')

            self._install_bridge(fixtures / 's1/runs/run/bridge', 20)

            def record(name, fixture, lane, frames, complete=True, errors=0, sweep='current'):
                (coverage / (name + '.jsonl')).write_text(json.dumps({
                    'sweep': sweep, 'fixture_root': str(fixtures), 'fixture': fixture, 'lane': lane, 'compared': frames,
                    'complete': complete, 'errors': errors}), encoding='utf-8')

            record('stale', 's2/ehz1', 'replay', 20, sweep='old')
            record('lockon', 'kis2/ehz1', 'replay', 18)
            record('special', 's1/runs/run/ss', 'dynamic_art', 1)
            record('bridge', 's1/runs/run/bridge', 'presentation', 20)
            record('partial', 's3k/runs/run/aiz', 'chain', 3, complete=False)
            record('disc', 'scd/R11A', 'replay', 10)
            record('failed', 'scd/R11A', 'replay', 10, errors=1)
            result = ledger.summarize_reports(coverage.parent, fixtures, sweep='current')
            self.assertEqual(['s2/ehz1'], result['missing'])
            self.assertEqual(1, result['structural_only'])
            self.assertEqual(1, result['incomplete_reports'])
            self.assertEqual(1, result['failed_reports'])
            self.assertEqual(2, result['passed_reports'])
            self.assertEqual(['s1/runs/run/ss', 's3k/runs/run/aiz'], ledger.pending_segments(result))
            self.assertEqual(['s3k/runs/run/aiz'], ledger.cold_segments(result))
            self.assertEqual(51, result['compared_frames'])
            self.assertEqual(38, result['zero_error_frames'])
            self.assertEqual(20, result['presentation_frames'])
            self.assertEqual(18, result['by_game']['kis2']['compared_frames'])
            record('special', 's1/runs/run/ss', 'dynamic_art', 1, complete=False)
            record('full', 's1/runs/run/ss', 'replay', 2)
            result = ledger.summarize_reports(coverage.parent, fixtures, sweep='current')
            self.assertEqual(2, result['incomplete_reports'])
            self.assertEqual(38, result['zero_error_frames'])
            record('bridge', 's1/runs/run/bridge', 'presentation', 19)
            with self.assertRaisesRegex(ValueError, 'invalid coverage'):
                ledger.summarize_reports(coverage.parent, fixtures, sweep='current')
            record('bridge', 's1/runs/run/bridge', 'presentation', 20)
            record('overflow', 'scd/R11A', 'chain', 21)
            with self.assertRaisesRegex(ValueError, 'invalid coverage'):
                ledger.summarize_reports(coverage.parent, fixtures, sweep='current')

    def test_complete_sweep_needs_the_live_handoff_even_after_a_clean_independent_start(self):
        import summarize_trace_torture as ledger
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            key = 's2/runs/sample/ehz'
            fixture = root / 'fixtures' / key
            fixture.mkdir(parents=True)
            (fixture / 'metadata.json').write_text('{"trace_frame_count": 3}', encoding='utf-8')
            coverage = root / 'reports/coverage'
            coverage.mkdir(parents=True)
            args = ['--reports', str(coverage.parent), '--traces-root', str(root / 'fixtures'),
                    '--sweep', 'new', '--require-complete', '--json', str(root / 'summary.json')]
            row = {'sweep': 'new', 'fixture_root': str(root / 'fixtures'), 'fixture': key,
                   'complete': True, 'compared': 3, 'errors': 0}
            (coverage / 'replay.jsonl').write_text(json.dumps(dict(row, lane='replay')), encoding='utf-8')
            self.assertEqual(1, ledger.main(args))
            result = json.loads((root / 'summary.json').read_text())
            self.assertEqual(1, result['incomplete_reports'])
            self.assertEqual(3, result['compared_frames'])
            self.assertEqual(0, result['zero_error_frames'])
            self.assertEqual([], ledger.pending_segments(result), 'another independent start cannot fill this gap')
            (coverage / 'chain.jsonl').write_text(json.dumps(dict(row, lane='chain')), encoding='utf-8')
            self.assertEqual(0, ledger.main(args))
            result = json.loads((root / 'summary.json').read_text())
            self.assertEqual(3, result['zero_error_frames'])
            self.assertEqual(1, result['run_chain_segments'])

    def test_cartridge_special_requires_live_and_standalone_gameplay(self):
        import summarize_trace_torture as ledger
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            key = 's3k/runs/test/ss'
            directory = root / 'fixtures' / key
            directory.mkdir(parents=True)
            (directory / 'metadata.json').write_text(json.dumps({
                'trace_frame_count': 31, 'trace_profile': 's3k_special_stage'}), encoding='utf-8')
            coverage = root / 'reports/coverage'
            coverage.mkdir(parents=True)

            def add(lane, count):
                (coverage / f'{lane}.jsonl').write_text(json.dumps({
                    'sweep': 'live', 'fixture_root': str(root / 'fixtures'), 'fixture': key, 'lane': lane, 'complete': True,
                    'compared': count, 'errors': 0}), encoding='utf-8')
                return ledger.summarize_reports(coverage.parent, root / 'fixtures', sweep='live')

            live = add('special', 20)
            self.assertEqual([key], ledger.pending_segments(live))
            self.assertEqual(1, live['incomplete_reports'])
            self.assertEqual(1, add('replay', 19)['incomplete_reports'])
            both = add('replay', 20)
            self.assertEqual([], ledger.pending_segments(both))
            self.assertEqual([], ledger.cold_segments(both))
            self.assertEqual(1, both['run_chain_segments'])
            self.assertEqual(20, both['zero_error_frames'])
            (coverage / 'special.jsonl').unlink()
            self.assertEqual(1, add('replay', 20)['incomplete_reports'])

    def test_fill_missing_reuses_the_sweep_and_compiled_classes(self):
        opts, extra = maven_queue.parse_wrapper_args(['--suite', 'trace-torture', '--fill-missing'])
        compile_cmd, full, plan, segments, summary = maven_queue.build_suite_steps(opts, extra, [])
        self.assertIn('test-compile', compile_cmd)
        self.assertNotIn('test-compile', full)
        sweep_flag = next(arg for arg in full if arg.startswith('-Dopenggf.trace.sweep='))
        self.assertIn(sweep_flag, segments)
        self.assertIn('-Ptrace-segment', segments)
        self.assertNotIn('test-compile', segments)
        self.assertIn('-Dtrace.segment=@' + plan[plan.index('--pending') + 1], segments)
        self.assertEqual(summary, plan[:-2] + ['--require-complete'])
        for flag in ('-Dtest=TestOne', '-Dtrace.torture.filter=^s1/', '-Dtrace.segment=s1/ghz'):
            with self.assertRaisesRegex(SystemExit, 'unfiltered'):
                maven_queue.build_suite_steps(opts, [flag], [])

    def test_cold_list_includes_passing_gameplay_once_and_never_selects_disc_or_presentation(self):
        import summarize_trace_torture as ledger
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            fixtures = root / 'fixtures'
            coverage = root / 'reports/coverage'
            coverage.mkdir(parents=True)
            for i, (fixture, lane) in enumerate((
                    ('s2/runs/r/ehz', 'chain'), ('s2/runs/r/ehz', 'replay'),
                    ('scd/runs/r/stage', 'chain'), ('s1/runs/r/outro', 'presentation'),
                    ('kis2/runs/k/arz', 'chain'), ('s3k/runs/r/ss', 'dynamic_art'))):
                (fixtures / fixture).mkdir(parents=True, exist_ok=True)
                (fixtures / fixture / 'metadata.json').write_text('{"trace_frame_count": 10}', encoding='utf-8')
                (coverage / f'{i}.jsonl').write_text(json.dumps({
                    'sweep': 'latest', 'fixture_root': str(fixtures), 'fixture': fixture, 'lane': lane, 'compared': 10,
                    'complete': True, 'errors': 0}), encoding='utf-8')
            self._install_bridge(fixtures / 's1/runs/r/outro', 10)
            destination = root / 'lists/cold.txt'
            self.assertEqual(0, ledger.main(['--reports', str(coverage.parent), '--sweep', 'latest',
                                              '--traces-root', str(fixtures), '--cold-list', str(destination)]))
            self.assertEqual(['kis2/runs/k/arz', 's2/runs/r/ehz'], destination.read_text().splitlines())

    def test_identical_names_and_row_counts_cannot_mix_fixture_roots(self):
        import summarize_trace_torture as ledger
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            coverage = root / 'reports/coverage'
            coverage.mkdir(parents=True)
            for name in ('installed', 'candidate'):
                directory = root / name / 's2/ehz1'
                directory.mkdir(parents=True)
                (directory / 'metadata.json').write_text('{"trace_frame_count": 3}', encoding='utf-8')
            row = {'sweep': 'same', 'fixture': 's2/ehz1', 'lane': 'replay',
                   'compared': 3, 'complete': True, 'errors': 0}

            def summarize():
                (coverage / 'row.jsonl').write_text(json.dumps(row), encoding='utf-8')
                return ledger.summarize_reports(coverage.parent, root / 'candidate', sweep='same')

            with self.assertRaisesRegex(ValueError, 'fixture root'):
                summarize()
            row['fixture_root'] = str(root / 'installed')
            with self.assertRaisesRegex(ValueError, 'fixture root'):
                summarize()
            row['fixture_root'] = str(root / 'candidate')
            self.assertEqual(1, summarize()['passed_reports'])

    def test_full_fleet_requires_clean_attributed_results_even_when_maven_succeeds(self):
        import summarize_trace_torture as ledger
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            coverage = root / 'reports/coverage'
            coverage.mkdir(parents=True)
            args = ['--reports', str(coverage.parent), '--traces-root', str(root / 'fixtures'),
                    '--require-complete', '--json', str(root / 'summary.json')]
            self.assertEqual(1, ledger.main(args + ['--sweep', 'empty']))
            fixture = root / 'fixtures/s2/ehz1'
            fixture.mkdir(parents=True)
            (fixture / 'metadata.json').write_text('{"trace_frame_count": 20}', encoding='utf-8')
            args += ['--sweep', 'fresh']
            self.assertEqual(1, ledger.main(args))
            self.assertEqual(['s2/ehz1'], json.loads((root / 'summary.json').read_text())['missing'])
            for lane, complete, errors, expected in (
                    ('dynamic_art', True, 0, 1), ('chain', False, 0, 1),
                    ('replay', True, 1, 1), ('replay', True, 0, 0)):
                (coverage / 'current.jsonl').write_text(json.dumps({
                    'sweep': 'fresh', 'fixture_root': str(root / 'fixtures'),
                    'fixture': 's2/ehz1', 'lane': lane, 'compared': 18,
                    'complete': complete, 'errors': errors}), encoding='utf-8')
                self.assertEqual(expected, ledger.main(args))

    def test_legacy_reports_never_credit_unmeasured_or_structural_only_rows(self):
        import summarize_trace_torture as ledger
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            for name, payload in (
                    ('no_gate', {'total_frames': 8, 'error_count': 0}),
                    ('chain', {'complete': False, 'errorCount': 0, 'comparedFrames': 7}),
                    ('art', {'comparisonCount': 20, 'errorCount': 0})):
                (root / (name + '.json')).write_text(json.dumps(payload), encoding='utf-8')
            result = ledger.summarize_reports(root, root)
            self.assertEqual(15, result['compared_frames'])
            self.assertEqual(2, result['incomplete_reports'])
            self.assertEqual(0, result['passed_reports'])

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


class FocusedBatchTests(unittest.TestCase):
    @unittest.skipUnless(sys.platform == 'linux', 'Linux child subreaping and scheduler signals')
    def test_queue_cancellation_and_worker_loss_retire_the_focused_build(self):
        from diagnostic_process import owned_child_reaper

        # Isolate the queue's group. Maven and the focused worker each start a
        # separate session, outside the reach of the scheduler's group signal.
        runner = ('import os, resource, sys, maven_queue; '
                  'resource.setrlimit(resource.RLIMIT_CORE, (0, 0)); '
                  'os.environ["QUEUE_PID"] = str(os.getpid()); sys.exit(maven_queue.main())')
        child = f'#!{sys.executable}\n' + """
import os, signal, time
from pathlib import Path
queue = int(os.environ['QUEUE_PID'])
worker = os.getppid()
assert worker > 1 and worker != queue and os.getsid(worker) == worker
assert os.getsid(queue) == queue and os.getsid(0) == os.getpid()
Path('children').write_text(f'{worker} {os.getpid()}')
sig = int(os.environ['CANCEL'])
if sig == signal.SIGKILL:
    os.kill(worker, sig)
else:
    os.killpg(queue, sig)
time.sleep(2)
"""
        for sig in (signal.SIGHUP, signal.SIGQUIT, signal.SIGKILL):
            with self.subTest(sig=sig), tempfile.TemporaryDirectory() as directory, owned_child_reaper():
                root = Path(directory)
                mvn = root / 'mvn'
                mvn.write_text(child)
                mvn.chmod(0o700)
                env = dict(os.environ, PATH=directory + os.pathsep + os.environ['PATH'],
                           PYTHONPATH=str(TOOLS_TESTING), CANCEL=str(int(sig)))
                env.pop('AGENT_RUN_LEASE_FD', None)
                run = subprocess.run([sys.executable, '-B', '-c', runner, '--no-agent-run', '--no-roms',
                                      '--batch', 'A'], cwd=root, start_new_session=True, env=env, timeout=10)
                children = list(map(int, (root / 'children').read_text().split()))
                try:
                    self.assertEqual((-sig) % 256 if sig == signal.SIGKILL else 130, run.returncode)
                    for pid in children:
                        with self.assertRaises(ProcessLookupError):
                            os.kill(pid, 0)
                    with maven_queue.worktree_build_slot(root, deadline=0):
                        pass
                finally:
                    for pid in children:
                        try:
                            os.waitpid(pid, 0)
                        except ChildProcessError:
                            pass

    @unittest.skipUnless(sys.platform.startswith('linux'), 'Linux agent-run signals and leases')
    def test_scheduler_cancellation_reaps_maven_with_its_lease(self):
        child = f'#!{sys.executable}\n' + """
import os, signal, sys
from pathlib import Path
def stopped(*_):
    Path('stopped').touch()
    sys.exit(0)
signal.signal(signal.SIGTERM, stopped)
signal.alarm(5)
assert os.path.samestat(os.stat('lease'), os.fstat(int(os.environ['AGENT_RUN_LEASE_FD'])))
os.kill(os.getppid(), int(os.environ['CANCEL']))
signal.pause()
"""
        for sig in (signal.SIGHUP, signal.SIGQUIT, signal.SIGINT, signal.SIGTERM):
            with self.subTest(sig=sig), tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                mvn = root / 'mvn'
                mvn.write_text(child)
                mvn.chmod(0o700)
                with (root / 'lease').open('w') as lease:
                    env = dict(os.environ, PATH=str(root) + os.pathsep + os.environ['PATH'],
                               AGENT_RUN_LEASE_FD=str(lease.fileno()), CANCEL=str(int(sig)))
                    command = [sys.executable, '-B', str(TOOLS_TESTING / 'maven_queue.py'),
                               '--no-agent-run', '--no-roms', '--batch', 'A']
                    run = subprocess.run(command, cwd=root, env=env, pass_fds=(lease.fileno(),),
                                         text=True, capture_output=True, timeout=10)
                self.assertEqual(130, run.returncode, run.stdout + run.stderr)
                self.assertTrue((root / 'stopped').exists())

    def test_batch_requires_literal_classes_and_one_configuration(self):
        for args in (['--batch'], ['--batch', 'A#method'], ['--batch', '*'], ['--batch', '!A'],
                     ['--batch', 'Foo,Bar'], ['--batch', 'Foo', '-Pguards'],
                     ['--suite', 'trace', '--batch', 'Foo'], ['--filter', 'x', '--batch', 'Foo'],
                     ['-DskipTests', '--batch', 'Foo'], ['-Dtest=X', '--batch', 'Foo'],
                     ['clean', '--batch', 'Foo'], ['--segment', 'abc', '--batch', 'Foo']):
            with self.subTest(args=args), self.assertRaises(SystemExit):
                maven_queue.parse_wrapper_args(args)

    def test_one_stable_command_and_fresh_evidence_for_each_admission(self):
        opts, mvn = maven_queue.parse_wrapper_args(['--forks', '2', '--batch', 'A', 'pkg.B', 'A'])
        self.assertTrue(maven_queue.is_test_invocation(mvn))
        steps = maven_queue.build_suite_steps(opts, mvn, ['-Dsonic1.rom.path=game.gen'])
        self.assertEqual(steps, maven_queue.build_suite_steps(opts, mvn, ['-Dsonic1.rom.path=game.gen']))
        command, = steps
        self.assertIn('-Dsurefire.forkCount=2', command)
        self.assertIn('-Dopenggf.headless.gl=surfaceless-egl', command)
        self.assertIn('-Dsonic1.rom.path=game.gen', command)
        self.assertEqual(['-Dtest=A,pkg.B'], [arg for arg in command if arg.startswith('-Dtest=')])

        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            fake = root / 'mvn'
            fake.write_text(f'#!{sys.executable}\n' + """
from pathlib import Path
import os, sys
reports = Path(next(x.split('=',1)[1] for x in sys.argv if x.startswith('-Dopenggf.surefire.reports=')))
with open('runs', 'a') as log:
    print(reports, file=log)
for name in os.environ['CASES'].split():
    case = '<testcase classname="'+name+'">'+os.environ.get('RESULT', '')+'</testcase>'
    (reports / ('TEST-'+name+'.xml')).write_text('<testsuite>'+case+'</testsuite>')
raise SystemExit(int(os.environ['STATUS']))
""")
            fake.chmod(0o700)
            scenarios = [
                    ('p.A pkg.B', '', 0, 0), ('p.A', '', 0, 1), ('p.A other.B', '', 0, 1),
                    ('p.A q.A pkg.B', '', 0, 1), ('p.A$Nested pkg.B', '', 0, 0),
                    ('p.A pkg.B', '<skipped/>', 0, 1), ('p.A pkg.B', '<failure/>', 0, 1),
                    ('p.A pkg.B', '', 7, 7)]
            for cases, result, status, expected in scenarios:
                with self.subTest(cases=cases, result=result, status=status):
                    env = dict(os.environ, PATH=str(root) + os.pathsep + os.environ['PATH'],
                               CASES=cases, RESULT=result, STATUS=str(status))
                    env.pop('AGENT_RUN_LEASE_FD', None)
                    run = subprocess.run(command, env=env, cwd=root, text=True, capture_output=True, timeout=10)
                    self.assertEqual(expected, run.returncode, run.stdout + run.stderr)
            runs = (root / 'runs').read_text().splitlines()
            self.assertEqual(len(scenarios), len(set(runs)))
            self.assertEqual(len(scenarios), len(runs))


if __name__ == '__main__':
    unittest.main()
