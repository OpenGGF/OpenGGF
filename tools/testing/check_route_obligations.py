#!/usr/bin/env python3
"""Run the local AIZ1/HCZ1 pilot. Only --run --expected-candidate binds a release SHA."""
import argparse
from collections import Counter
from contextlib import chdir
import hashlib
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET

import maven_queue
import rom_inputs
from compare_release_traces import clean_checkout, fresh, git, read_json, require

ROOT = Path(__file__).resolve().parents[2]
INVENTORY = Path('tools/testing/aiz-hcz-route-obligations.json')
# Include the extra source/resource roots and launch inputs in the current POM.
BUILD_INPUTS = ('src', 'racing', 'bossrush', 'examples', '.mvn', 'pom.xml', 'mvnw', 'mvnw.cmd',
                'mod-api-release-policy.properties', 'tools/testing', '.githooks',
                'LICENSE', 'LICENSES', 'NOTICE.md', 'CREDITS.md')
ROM_PROPERTY = 's3k.rom.path'


def file_sha1(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha1').hexdigest()


def regular(root, relative):
    path = root / relative
    require(path.is_relative_to(root) and path.resolve() == path and path.is_file(),
            f'missing or nonregular pilot input: {relative}')
    return path


def verify_candidate(root, expected):
    """Compare actual checked-out bytes to the reviewed tree, even for assume-unchanged inputs."""
    require(bool(re.fullmatch('[0-9a-f]{40}', expected)), 'expected candidate must be a full lowercase SHA')
    require(git(root, 'rev-parse', 'HEAD') == expected, f'HEAD differs from candidate {expected}')
    clean_checkout(root)
    # Without --exclude-standard Git includes ignored files too.
    extras = subprocess.check_output(['git', 'ls-files', '-oz', '--', *BUILD_INPUTS], cwd=root)
    for name in filter(None, extras.split(b'\0')):
        require(re.fullmatch(rb'tools/testing/(?:[^/]+/)*__pycache__/[^/]+\.pyc', name),
                f'untracked build input: {os.fsdecode(name)}')
    tree = subprocess.check_output(['git', 'ls-tree', '-rz', expected, '--', *BUILD_INPUTS], cwd=root)
    for entry in filter(None, tree.split(b'\0')):
        fields, name = entry.split(b'\t', 1)
        mode, kind, blob = fields.split()
        path = regular(root, os.fsdecode(name))
        require(kind == b'blob' and mode in (b'100644', b'100755'), f'unsupported build input: {path}')
        require(bool(path.stat().st_mode & 0o100) == (mode == b'100755'), f'file mode changed: {path}')
        digest = hashlib.sha1(f'blob {path.stat().st_size}\0'.encode())
        with path.open('rb') as stream:
            while block := stream.read(1024 * 1024):
                digest.update(block)
        require(digest.hexdigest().encode() == blob, f'candidate input differs from reviewed blob: {path}')


def java_code(source):
    # Ignore commented annotations and strings when binding Surefire's numeric invocations.
    return re.sub(r'/\*.*?\*/|//[^\r\n]*|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'', ' ', source, flags=re.S)


def parameter_values(source, binding):
    """Support only the two literal parameter sources used by this pilot."""
    method = re.escape(binding['method'])
    if binding['kind'] == 'enum' and binding['type'] == 'Spot':
        match = re.search(r'\benum\s+Spot\s*\{([^{}]*)\}', source)
        require(match and re.search(r'@EnumSource\(\s*Spot\.class\s*\)\s*void\s+' + method
                                    + r'\s*\(\s*Spot\s+\w+\s*\)', source), f'unbound Spot source: {method}')
        values = [item.strip() for item in match[1].strip().rstrip(',').split(',')]
        require(all(re.fullmatch('[A-Z][A-Z0-9_]*', item) for item in values),
                f'expected plain Spot constants: {method}')
        return 'Spot', values
    require(binding['kind'] == 'ints', 'unsupported route parameter source')
    match = re.search(r'@ValueSource\(\s*ints\s*=\s*\{([^{}]*)\}\s*\)\s*void\s+' + method
                      + r'\s*\(\s*int\s+\w+\s*\)', source)
    require(match and re.fullmatch(r'\s*\d+(?:\s*,\s*\d+)*\s*', match[1]),
            f'expected literal widths on {method}')
    return 'int', [int(item) for item in match[1].split(',')]


def case_inventory(root, inventory):
    """Map a unique obligation to each exact XML identity before launching Maven."""
    require(inventory['schema'] == 1 and inventory['lane'] == 'aiz-hcz-native-route-pilot'
            and inventory['roms'] == ['s3k'], 'wrong route inventory')
    sources = {}
    expected = {}
    singles = set()
    for case in inventory['cases']:
        owner, method = case['class'], case['method']
        require(re.fullmatch(r'(?:\w+\.)+\w+', owner) and re.fullmatch(r'\w+', method),
                'invalid route selector')
        if owner not in sources:
            source = regular(root, 'src/test/java/' + owner.replace('.', '/') + '.java')
            sources[owner] = java_code(source.read_text())
        key = (owner, case['name'])
        require(key not in expected and len(case['obligations']) == 1, f'duplicate or unbound case: {key}')
        expected[key] = case['obligations'][0]
        if case['name'] == method:
            require(re.search(r'@Test\s+void\s+' + method + r'\s*\(\s*\)', sources[owner]),
                    f'missing test: {key}')
            singles.add(key)
    bound = set(singles)
    for binding in inventory['parameter_sources']:
        owner, method = binding['class'], binding['method']
        kind, values = parameter_values(sources[owner], binding)
        require(values == binding['values'], f'parameter order changed: {owner}#{method}')
        for index, value in enumerate(values, 1):
            key = (owner, f'{method}({kind})[{index}]')
            label = expected.get(key, '')
            require(key not in bound and (label.endswith('.' + value) if kind == 'Spot'
                                           else f'.width{value}.' in label), f'stale parameter mapping: {key}')
            bound.add(key)
    require(bound == expected.keys() and len(set(expected.values())) == len(expected)
            and len(expected) == 27 and len(sources) == 6, 'incomplete route inventory')
    return expected


def preflight(root, expected, rom):
    if expected is not None:
        verify_candidate(root, expected)
    manifest = regular(root, INVENTORY)
    inventory = read_json(manifest)
    cases = case_inventory(root, inventory)
    require(rom.is_absolute() and rom.is_file() and not rom.is_symlink(),
            's3k must name the original ROM by absolute path')
    for variable in rom_inputs.LAUNCH_VARIABLES:
        require(ROM_PROPERTY not in os.environ.get(variable, ''), f'{variable} overrides the selected ROM')
    digest = file_sha1(rom)
    require(rom_inputs.ROM_PROPERTIES.get(digest) == ROM_PROPERTY, 'wrong S3K ROM identity')
    fixtures = {}
    for name in inventory['fixtures']:
        path = regular(root, name)
        if path.name == 'metadata.json':
            metadata = read_json(path)
            require(metadata['trace_schema'] == 5 and metadata['game'] == 's3k'
                    and metadata['characters'] == ['sonic', 'tails'], f'wrong trace fixture: {name}')
        fixtures[name] = file_sha1(path)
    require(len(fixtures) == len(inventory['fixtures']) == 10, 'incomplete route fixtures')
    return cases, file_sha1(manifest), fixtures, rom.resolve(), digest


def check_reports(reports, expected, started):
    require(reports.is_dir() and not reports.is_symlink(), 'missing fresh report directory')
    observed = Counter()
    for path in sorted(reports.glob('TEST-*.xml')):
        fresh(path, started)
        suite = ET.parse(path).getroot()
        cases = suite.findall('testcase')
        require(suite.tag == 'testsuite' and cases and suite.get('tests') == str(len(cases)),
                f'invalid XML test count: {path.name}')
        for case in cases:
            key = (case.get('classname'), case.get('name'))
            require(key[0] == suite.get('name') and key in expected, f'unexpected case: {key}')
            observed[key] += 1
            for outcome in ('skipped', 'failure', 'error', 'flakyFailure', 'flakyError',
                            'rerunFailure', 'rerunError'):
                require(case.find(outcome) is None, f'{outcome}: {expected[key]} ({key})')
        for field in ('failures', 'errors', 'skipped'):
            require(suite.get(field) == '0', f'nonzero or missing XML {field}: {path.name}')
    missing = [label for key, label in expected.items() if observed[key] != 1]
    require(not missing, 'missing or duplicated route cases: ' + ', '.join(missing))


def queue_args(root, reports, cases, rom, strict):
    groups = ET.parse(root / 'pom.xml').findtext('./{*}properties/{*}surefire.excludedGroups')
    require(groups and 'slow-suite' in groups.split(','), 'POM must exclude the opt-in pilot by default')
    excluded = ','.join(tag for tag in groups.split(',') if tag != 'slow-suite')
    owners = ','.join(sorted({owner for owner, _ in cases}))
    return ['-Dmse=off', '-B', '-Dopenggf.headless.gl=surfaceless-egl', '-Dtest=' + owners,
            '-Dsurefire.excludedGroups=' + excluded, '-DfailIfNoTests=true',
            '-Dsurefire.failIfNoSpecifiedTests=true', f'-Dopenggf.surefire.reports={reports}',
            f'-D{ROM_PROPERTY}={rom}', *(['clean'] if strict else []), 'test']


def run(root, expected, rom, before):
    # clean removes the directory; Surefire recreates this run's unique name.
    # The queue takes its own lease. Never hold a competing lease over admission.
    with maven_queue.worktree_build_slot(root):
        target = root / 'target'
        require(not target.is_symlink(), 'unsafe target directory')
        target.mkdir(exist_ok=True)
        temporary = tempfile.TemporaryDirectory(prefix='route-obligations-', dir=target)
    try:
        reports = Path(temporary.name)
        args = queue_args(root, reports, before[0], rom, expected is not None)
        started = time.time_ns()
        with chdir(root):
            status = maven_queue.main(args)
        with maven_queue.worktree_build_slot(root):
            require(preflight(root, expected, rom) == before, 'route inputs changed during execution')
            check_reports(reports, before[0], started)
            require(status == 0, f'queued Maven run failed with exit {status}')
    finally:
        with maven_queue.worktree_build_slot(root):
            temporary.cleanup()


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_mutually_exclusive_group(required=True)
    modes.add_argument('--run', action='store_true')
    modes.add_argument('--preflight', action='store_true')
    parser.add_argument('--expected-candidate', help='reviewed full commit SHA for release qualification')
    parser.add_argument('--rom', required=True, help='s3k=/absolute/path/to/original.gen')
    args = parser.parse_args(argv)
    try:
        game, _, path = args.rom.partition('=')
        require(game == 's3k' and path, 'use --rom s3k=/absolute/path/to/original.gen')
        rom = Path(path)
        before = preflight(ROOT, args.expected_candidate, rom)
        if args.preflight:
            print('Route prerequisites verified. No cases executed or qualified.')
            return 0
        with maven_queue.handle_termination():
            run(ROOT, args.expected_candidate, rom, before)
        label = f'candidate {args.expected_candidate}' if args.expected_candidate else 'development run only'
        print(f'Route pilot passed for {label}. {len(before[0])} exact cases, zero skips.')
        return 0
    except KeyboardInterrupt:
        print('Route pilot cancelled. No qualification.', file=sys.stderr)
        return 130
    except (OSError, ValueError, KeyError, TypeError, ET.ParseError, subprocess.CalledProcessError) as error:
        print(f'Route pilot rejected. {error}', file=sys.stderr)
        return 1


if __name__ == '__main__':
    raise SystemExit(main())
