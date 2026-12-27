#!/usr/bin/env python3
"""2026-10-24 Sideways research: build/run the bounded, comparison-only C# probe.

Inputs are an explicit BizHawk 2.11 installation and original S2 REV01/CPZ2 BK2.
All generated sources, binaries and observations stay in an owned external root.
No engine hydration, canonical publication, desktop, native patch or lock changes.
"""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import subprocess
import sys
import tarfile
import tempfile
import time

sys.dont_write_bytecode = True
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'tools/testing'))
from maven_activity import build_activity_slot
from diagnostic_process import agent_lease, handle_termination, owned_process, run_admitted
if sys.platform == 'linux':
    from maven_queue import worktree_build_slot

PIN = '322851cbfa2e1c1803332142e11ab74b4eb34eea'
NATIVE = '34fc7f130a96db171e1a1c43e28e0bad81cd6ca7'
CASES = ('live-last', 'empty-last', 'reinstall-last', 'live-two', 'empty-two', 'reinstall-two')


def sha(path, algorithm='sha256'):
    h = hashlib.new(algorithm)
    with Path(path).open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            h.update(block)
    return h.hexdigest()


def save(path, value):
    path.write_text(json.dumps(value, indent=2) + '\n')


def command(args, env, log, leases, cwd, timeout=180):
    start = time.monotonic()
    with log.open('w') as output, owned_process(args, cwd=cwd, env=env, stdout=output,
                                              stderr=subprocess.STDOUT, leases=leases) as process:
        code = process.wait(timeout=timeout)
    return dict(command=list(map(str, args)), exit_code=code,
                execution_seconds=time.monotonic() - start, log=str(log))


def file_fingerprints(root, paths):
    result = {}
    for relative in sorted(paths):
        path = root / relative
        if not path.is_file():
            raise ValueError('Required runtime/dependency file missing: ' + str(path))
        result[relative] = dict(sha256=sha(path), resolved=str(path.resolve()))
    return result


def runtime_binding(home, stage):
    """Bind the selected installation and every potentially shadowing staged dependency."""
    lock = json.loads((stage / 'dependencies/bizhawk-2.11-linux-x64.lock.json').read_text())
    paths = set(lock['required_files'])
    for path in (home / 'dll').rglob('*'):
        if path.is_symlink() and path.is_dir():
            raise ValueError('Runtime directory symlink cannot be fingerprinted: ' + str(path))
        if path.is_file():
            paths.add(str(path.relative_to(home)))
    binary = stage / 'bizhawk-headless/bin/Release'
    dependencies = {str(path.relative_to(binary)) for path in binary.rglob('*')
                    if path.is_file() and path.suffix.lower() in ('.dll', '.config', '.so', '.zst', '.wbx')}
    return dict(home=str(home.resolve()), installation=file_fingerprints(home, paths),
                staged_dependencies=file_fingerprints(binary, dependencies))


def require_runtime_binding(prepared, home, stage):
    if 'runtime_binding' not in prepared or runtime_binding(home, stage) != prepared['runtime_binding']:
        raise ValueError('Selected installation/dependencies do not match prepared runtime; prepare a new owned root')


def runtime_environment(home, stage, *, preparing=False):
    env = os.environ.copy()
    for name in ('DISPLAY', 'WAYLAND_DISPLAY', 'XAUTHORITY', 'JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS'):
        env.pop(name, None)
    env.update(BIZHAWK_HOME=str(home), PYTHONDONTWRITEBYTECODE='1',
               MONO_PATH=(str(home / 'dll') if preparing else
                          str(stage / 'bizhawk-headless/bin/Release') + ':' + str(home / 'dll')),
               LD_LIBRARY_PATH=str(home / 'dll'))
    return env


def prepare(task, home, started):
    task, home = Path(task), Path(home)
    stage = task / 'tracechaser'
    source = ROOT / 'tools/bizhawk/S2FixedTailPressureProbe.cs'
    exe = task / 'S2FixedTailPressureProbe.exe'
    env = runtime_environment(home, stage, preparing=True)
    timings = {}
    with handle_termination(), build_activity_slot(ROOT, timings=timings) as activity:
        timings['lease_wait_seconds'] = time.monotonic() - float(started)
        leases = (agent_lease(required=True), *activity)
        if not stage.exists():
            archive = subprocess.check_output(['git', '-C', str(ROOT / 'tools/tracechaser'),
                                              'archive', PIN, 'bizhawk', 'bizhawk-headless', 'dependencies', 'docs'])
            # A retry reuses any existing stage. Only expose a complete extraction.
            with tempfile.TemporaryDirectory(dir=task) as scratch:
                candidate = Path(scratch) / 'tree'
                candidate.mkdir()
                with tarfile.open(fileobj=io.BytesIO(archive)) as files:
                    files.extractall(candidate, filter='data')
                candidate.rename(stage)
        records = []
        selected_before_build = runtime_binding(home, stage)['installation']
        for name, cmd in (
            ('explicit-preflight', ['bash', str(stage / 'bizhawk/preflight_bizhawk_2_11.sh'), '--bizhawk-home', str(home)]),
            ('pinned-host-build', ['bash', str(stage / 'bizhawk-headless/build.sh')]),
            ('probe-compile', ['mono', '/usr/lib/mono/msbuild/Current/bin/Roslyn/csc.exe', '/nologo', '/deterministic+',
                              '/langversion:7.3', '/out:' + str(exe),
                              '/reference:' + str(stage / 'bizhawk-headless/bin/Release/BizHawk.Headless.Gpgx.exe'),
                              *['/reference:' + str(home / 'dll' / name) for name in
                                ('BizHawk.Emulation.Cores.dll', 'BizHawk.Emulation.Common.dll', 'Newtonsoft.Json.dll')],
                              '/reference:/usr/lib/mono/4.8-api/Facades/netstandard.dll', str(source)])):
            record = command(cmd, env, task / (name + '.log'), leases, stage)
            records.append(record); print(json.dumps(record), flush=True)
            if record['exit_code']:
                save(task / 'prepare.json', dict(execution_status='failed', timings=timings, commands=records))
                return record['exit_code']
        binding = runtime_binding(home, stage)
        if binding['installation'] != selected_before_build:
            raise ValueError('Runtime changed during preparation; no prepared authority published')
    save(task / 'prepare.json', dict(execution_status='completed', timings=timings, commands=records,
         source_sha256=sha(source), host_sha256=sha(stage / 'bizhawk-headless/bin/Release/BizHawk.Headless.Gpgx.exe'),
         probe_sha256=sha(exe), tracechaser=PIN, native=NATIVE, runtime_binding=binding))
    return 0


def preflight(task, home, started):
    task, home = Path(task), Path(home)
    stage = task / 'tracechaser'
    timings = {}
    with handle_termination(), build_activity_slot(ROOT, timings=timings) as activity:
        timings['lease_wait_seconds'] = time.monotonic() - float(started)
        record = command(['bash', str(stage / 'bizhawk/preflight_bizhawk_2_11.sh'),
                          '--bizhawk-home', str(home)], runtime_environment(home, stage),
                         task / 'run-preflight.log', (agent_lease(required=True), *activity), stage)
        save(task / 'run-preflight.json', dict(command=record, timings=timings))
        return record['exit_code']


def run_build_stage(worker, task, home):
    # Same ordering as queued Maven work. The scheduler and parent retain
    # the worktree lock. Only the admitted worker takes the activity lock.
    started = time.monotonic()
    with handle_termination(), worktree_build_slot(ROOT) as tree:
        return run_admitted(worker, str(task), str(home), str(started), tree_fd=tree,
                            label='s2-fixed-tail-' + worker.__name__, cores=2, mem='2G', est='1m')


def verify_output(output, case, rom):
    """Require completion markers, exact contexts/counts and unbroken observation identity."""
    summary = json.loads((output / 'summary.json').read_text())
    data = output / 'observations.jsonl'
    if not data.stat().st_size or sha(data) != summary['observations_sha256']:
        raise ValueError('Missing/changed observations')
    events = [json.loads(line) for line in data.read_text().splitlines()]
    if summary['execution_status'] != 'completed' or summary['case'] != case or summary['unmet_assertions']:
        raise ValueError('Case is not completed with all asserted paths')
    if [x['sequence'] for x in events] != list(range(1, len(events) + 1)):
        raise ValueError('Observation sequence discontinuity')
    frames = [x for x in events if x['boundary'] == 'frame_end']
    first = summary['setup_input_row']
    if [x['input_row'] for x in frames] != list(range(first, first + 361)):
        raise ValueError('Incomplete finite input window')
    if [x['completed_frame'] for x in frames] != list(range(frames[0]['completed_frame'], frames[0]['completed_frame'] + 361)):
        raise ValueError('Hardware-frame discontinuity')
    parent_count = 2 if case.endswith('two') else 1
    for name in ('parent_init', 'allocator_call', 'allocator_return', 'load_subobject',
                 'post_failure_writes', 'parent_retire', 'physical_tail_delete', 'pair_clear_confirmed'):
        if sum(x['boundary'] == name for x in events) != parent_count:
            raise ValueError('Missing/excess boundary: ' + name)
    for event in events:
        if event['boundary'] == 'allocator_return':
            regs = event['registers']
            if regs['pc'] != 0x18014 or regs['a1'] != 0xFFFFD000 or regs['caller'] != 0x2940C or regs['sr'] & 4:
                raise ValueError('Wrong exhausted-allocation CPU/caller context')
    # LoadTailsTailsDynPLC/TPLC_ReadEntry (pinned s2.asm:41637-41693).
    # Compare original-ROM descriptors with observed requests, never engine input.
    rom_bytes = rom.read_bytes()
    if hashlib.sha1(rom_bytes).hexdigest() != '8bca5dcef1af3e00098666fd892dc1c2a76333f9':
        raise ValueError('DPLC verification requires original S2 REV01')
    word = lambda address: int.from_bytes(rom_bytes[address:address+2], 'big')
    expected = None
    requests = []
    decisions = 0
    for event in events:
        boundary = event['boundary']
        if boundary == 'tail_dplc_entry':
            if expected is not None:
                raise ValueError('Overlapping tail DPLC decisions')
            frame = bytes.fromhex(event['tail'])[0x1A]
            expected = []; requests = []
            if frame != event['cache']:
                cursor = 0x7446C + int.from_bytes(rom_bytes[0x7446C+frame*2:0x7446E+frame*2], 'big', signed=True)
                entries = word(cursor)
                if entries > 64:
                    raise ValueError('Unbounded/unrecognised DPLC descriptor')
                destination = 0xF600
                for index in range(entries):
                    entry = word(cursor + 2 + index*2)
                    words = ((entry >> 12) + 1)*16
                    expected.append((0x64320 + ((entry & 0xFFF) << 5), destination, words))
                    destination += words*2
        elif boundary == 'tail_dma_request':
            detail = event['detail']
            # QueueDMATransfer consumes D2.w/D3.w; retain full raw registers in capture.
            requests.append((detail['source'], detail['destination'] & 0xFFFF, detail['words'] & 0xFFFF))
        elif boundary == 'tail_dplc_return':
            if expected != requests or event['cache'] != frame:
                raise ValueError('DPLC/cache/request evidence differs from original-ROM descriptor')
            decisions += 1; expected = None
    if expected is not None:
        raise ValueError('Unfinished tail DPLC decision')
    if case.startswith(('live', 'reinstall')) and not decisions:
        raise ValueError('Missing positive tail DPLC path')
    return dict(execution_status='completed', observations_sha256=sha(data), events=len(events), frames=len(frames))


def run_cases(run, provenance_hash, started):
    admitted = time.monotonic()
    run = Path(run)
    task, stage = run.parent, run.parent / 'tracechaser'
    # Preserve the preflight's selected inputs across the queue wait. A
    # replacement preparation file must never authorize a different binary.
    raw = (run / 'provenance.json').read_bytes()
    if hashlib.sha256(raw).hexdigest() != provenance_hash:
        raise ValueError('Native launch provenance changed during admission')
    provenance = json.loads(raw)
    prepared = provenance['prepared']
    home = Path(prepared['runtime_binding']['home'])
    rom, movie = Path(provenance['rom']), Path(provenance['movie'])
    exe = task / 'S2FixedTailPressureProbe.exe'
    env = runtime_environment(home, stage)
    records = []
    leases = (agent_lease(required=True),)
    with handle_termination():
        for case in provenance['cases']:
            argv = ['mono', str(exe), str(rom), str(movie), str(run / case), case]
            record = dict(command=argv, exit_code=None)
            try:
                require_runtime_binding(prepared, home, stage)
                if (sha(exe) != prepared['probe_sha256']
                        or sha(stage / 'bizhawk-headless/bin/Release/BizHawk.Headless.Gpgx.exe') != prepared['host_sha256']
                        or sha(rom, 'sha1') != provenance['rom_sha1'] or sha(movie) != provenance['movie_sha256']):
                    raise ValueError('Prepared binary or native input changed during admission')
                record = command(argv, env, run / (case + '.launch.log'), leases, task, timeout=180)
                require_runtime_binding(prepared, home, stage)
                record['output_check'] = verify_output(run / case, case, rom)
            except (subprocess.TimeoutExpired, OSError, ValueError, KeyError) as error:
                record.update(execution_status='incomplete', error=str(error))
            records.append(record)
            print(json.dumps(record), flush=True)
    complete = all(x['exit_code'] == 0 and x.get('output_check', {}).get('execution_status') == 'completed' for x in records)
    save(run / 'host.json', dict(execution_status='completed' if complete else 'incomplete',
        admission_wait_seconds=admitted-float(started), execution_seconds=time.monotonic()-admitted, commands=records))
    print('ARTIFACTS ' + str(run), flush=True)
    return 0 if complete else 2


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--task-root', required=True, type=Path)
    parser.add_argument('--bizhawk-home', required=True, type=Path)
    parser.add_argument('--rom', required=True, type=Path)
    parser.add_argument('--movie', required=True, type=Path)
    parser.add_argument('--phase', choices=('prepare', 'run'), required=True)
    parser.add_argument('--case', action='append', choices=CASES)
    args = parser.parse_args(argv)
    if sys.platform != 'linux':
        parser.error('This native launcher requires Linux child-subreaper support')
    for path in (args.task_root, args.bizhawk_home, args.rom, args.movie):
        if not path.is_absolute() or path.is_symlink():
            parser.error('Inputs/root must be absolute, nonsymlink paths')
    task = args.task_root
    if task == ROOT or ROOT in task.parents or task in ROOT.parents:
        parser.error('Task root must be outside the source checkout')
    marker = task / 'ownership.json'
    if not task.exists():
        if args.phase != 'prepare':
            parser.error('Prepare an absent external root first')
        task.mkdir(mode=0o700)
        save(marker, dict(task='S2 fixed-tail native pressure 2026-10-24', uid=os.getuid(),
                          worktree=str(ROOT), tracechaser=PIN, s2disasm=NATIVE))
    owner = json.loads(marker.read_text())
    if task.stat().st_uid != os.getuid() or owner.get('uid') != os.getuid() or owner.get('worktree') != str(ROOT) or owner.get('tracechaser') != PIN:
        parser.error('External ownership mismatch; preserve contents')
    if sha(args.rom, 'sha1') != '8bca5dcef1af3e00098666fd892dc1c2a76333f9':
        parser.error('Original ROM is not expected S2 REV01')
    if args.phase == 'prepare':
        return run_build_stage(prepare, task, args.bizhawk_home)
    stage = task / 'tracechaser'
    source = ROOT / 'tools/bizhawk/S2FixedTailPressureProbe.cs'
    exe = task / 'S2FixedTailPressureProbe.exe'
    prepared = json.loads((task / 'prepare.json').read_text())
    if (prepared['execution_status'] != 'completed' or prepared['source_sha256'] != sha(source)
            or prepared['probe_sha256'] != sha(exe)
            or prepared['host_sha256'] != sha(stage / 'bizhawk-headless/bin/Release/BizHawk.Headless.Gpgx.exe')):
        parser.error('Prepared probe fingerprint does not match current source/binary')
    try:
        require_runtime_binding(prepared, args.bizhawk_home, stage)
        if run_build_stage(preflight, task, args.bizhawk_home):
            parser.error('Selected installation failed strict run preflight. Native admission refused.')
        require_runtime_binding(prepared, args.bizhawk_home, stage)
        run_preflight = json.loads((task / 'run-preflight.json').read_text())
    except (OSError, ValueError) as error:
        parser.error(str(error))
    run = task / time.strftime('run-%Y%m%dT%H%M%SZ', time.gmtime())
    run.mkdir()  # no reuse of an existing output
    save(run / 'setup-manifest.json', dict(
        authority='declared diagnostic construction, comparison-only; not natural-route/canonical fixture authority',
        tracechaser=PIN, native=NATIVE, probe_source_sha256=sha(source),
        ingress='original CPZ2 BK2 from power-on; native level/zone/act, unlocked player, live initialized Sidekick/tail, ID-empty final parent slots',
        limits=dict(max_ingress_frames=11000, post_setup_frames=360, per_process_timeout_seconds=180),
        setup_boundary='RunObject $15FCC before the selected final dynamic slot ID read, after Sidekick dispatch',
        writes=[
            'Clear each ID-empty selected 64-byte parent SST; construct ID7A, subtype06, routine0.',
            'First original X = Camera_X_pos + $A8; next original X += $80; Y = Camera_Y_pos + $200.',
            'Set respawn_index $BD (last) or $BC (penultimate); set its initially-unused bit7 at Obj_respawn_data + index.',
            'Empty/reinstall cases clear all64 fixed-tail bytes once. DPLC cache and DMA state are untouched.',
            'Reinstall cases separately set Sidekick routine byte to0 once, after its dispatch. No subsequent correction.'],
        skipped_events='Native placement-loader admission/original route to these platforms and natural Sidekick death/respawn; synthetic remember entries do not prove placement-loader respawn.',
        native_sources=['Obj7A_Properties/Init/SubObjectLoop/End s2.asm:56276-56353',
                        'RunObject s2.asm:29832-29846', 'Obj02_Init_Continued s2.asm:38934-38952',
                        'Obj05 s2.asm:41713-41764', 'LoadTailsTailsDynPLC s2.asm:41637-41693',
                        'loc_294C4 s2.asm:56374-56387', 'DeleteObject2 s2.asm:30334-30345',
                        'SST layout s2.constants.asm:1139-1152'],
        cases=args.case or CASES))
    save(run / 'provenance.json', dict(prepared=prepared, rom=str(args.rom), movie=str(args.movie),
        rom_sha1=sha(args.rom, 'sha1'), movie_sha256=sha(args.movie),
        runtime={name: sha(args.bizhawk_home / 'dll' / name) for name in
                 ('BizHawk.Common.dll', 'BizHawk.Emulation.Cores.dll', 'gpgx.wbx.zst', 'libwaterboxhost.so')},
        launcher_sha256=sha(Path(__file__)), run_preflight=run_preflight, cases=args.case or CASES))
    with handle_termination():
        return run_admitted(run_cases, str(run), sha(run / 'provenance.json'), str(time.monotonic()),
                            label='s2-fixed-tail-native', cores=2, mem='2G', est='10m')


if __name__ == '__main__':
    try:
        sys.exit(main())
    except KeyboardInterrupt:
        sys.exit(130)
    except (ValueError, OSError) as error:
        sys.exit(f'S2 fixed-tail diagnostic: {error}')
