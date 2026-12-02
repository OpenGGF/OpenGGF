#!/usr/bin/env python3
"""Plan and run bounded smoke categories; exhaustive suites are release-only."""
from __future__ import annotations

import argparse
from collections import Counter
from contextlib import ExitStack, nullcontext
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
import math
import os
import shlex
import uuid
import xml.etree.ElementTree as ET

from category_artifacts import compact_run, prune_runs, run_logged, acknowledge_run
from daily_smoke import collect_cases, write_inventory
from classify_surefire_skips import PolicyError, classify, load_policy, read_skips
from category_control import DEFAULT_MINUTES, IDLE_SECONDS, preflight, is_broad
from maven_queue import maven_slot, worktree_build_slot, handle_termination, needs_exclusive
from maven_schedule import ServiceCredit, plan_estimate
from smoke_selection import WALL_MINUTES, budget, cartridge_requirements, disc_candidates, source_impact
from maven_small import batch_lean, qualified_candidates, batch_backfill_eligible
# Reexported for existing callers; rom_inputs owns discovery for both queue routes.
from rom_inputs import ROM_PROPERTIES, caller_rom_properties, describe, rom_args, rom_properties, without_caller

ROOT = Path(__file__).resolve().parents[2]
TEST_ROOT = Path('src/test/java')
PACKAGE = 'com/openggf/'
ORDINARY_BATCH_CLASSES = 50
SLOWEST_LIMIT = 20
NS = {'m': 'http://maven.apache.org/POM/4.0.0'}
# The release workflow's exact skip policy; every ordinary and guard skip is classified.
SKIP_POLICY = Path(__file__).resolve().parent / 'release-skip-policy.json'
# Test JVMs see -D properties only from these variables: the runner forwards no other.
SKIP_INPUT_PROPERTIES = {'s2_bk2': 's2.request.bk2.path',
                         's3k_observations': 's3k.request.observations',
                         'soniccd_media': 'soniccd.media.root',
                         'soniccd_native': 'soniccd.native.root'}
# The USA disc reaches single-disc tests as either property; the wrapper discovers the root CHD.
DISC_INPUT_PROPERTIES = ('soniccd.disc.path', 'soniccd.media.root')
JVM_OPTION_VARIABLES = ('JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS', '_JAVA_OPTIONS', 'MAVEN_ARGS')
# Generated local references (BizHawk capture, AudioReferenceGenerator WAVs) are never supplied.
LOCAL_REFERENCE_INPUTS = {'s1_bizhawk_reference', 'audio_reference_files'}
UNEXPLAINED_SKIPS = ('unclassified', 'required_skipped', 'undeclared_input', 'unidentified')
CASE_LIMIT = 1000


def policy(root=ROOT):
    data = json.loads((root / 'tools/testing/test-categories.json').read_text())
    valid = set(data['categories'])
    for category, _ in data['owners']:
        if category not in valid:
            raise ValueError(f'Unknown owner category: {category}')
    for category, pattern in (data['name_owners'] | data['fallback_name_owners']).items():
        if category not in valid:
            raise ValueError(f'Unknown name category: {category}')
        re.compile(pattern)
    return data


def ant_match(path, pattern):
    """Surefire's Ant-style paths: **/ can also match zero directories."""
    escaped = re.escape(pattern)
    escaped = escaped.replace(r'\*\*/', '(?:.*/)?')
    escaped = escaped.replace(r'\*\*', '.*').replace(r'\*', '[^/]*').replace(r'\?', '[^/]')
    return re.fullmatch(escaped, path) is not None


def test_source_roots(root, pom):
    """Read ordinary static source roots; profile-only executions are not active here."""
    checkout = root.resolve()
    configured = [pom.findtext('m:build/m:testSourceDirectory', default=str(TEST_ROOT), namespaces=NS)]
    for plugin in pom.findall('m:build/m:plugins/m:plugin', NS):
        if (plugin.findtext('m:groupId', namespaces=NS) != 'org.codehaus.mojo'
                or plugin.findtext('m:artifactId', namespaces=NS) != 'build-helper-maven-plugin'):
            continue
        for execution in plugin.findall('m:executions/m:execution', NS):
            goals = [goal.text for goal in execution.findall('m:goals/m:goal', NS)]
            if 'add-test-source' not in goals:
                continue
            # Execution configuration overrides plugin-level defaults, as Maven does.
            sources = execution.find('m:configuration/m:sources', NS)
            if sources is None:
                sources = plugin.find('m:configuration/m:sources', NS)
            if sources is None:
                raise ValueError('build-helper add-test-source has no static sources')
            configured.extend(source.text for source in sources.findall('m:source', NS))
    roots = []
    for value in configured:
        if not value or not value.strip():
            raise ValueError('Empty test source root in pom.xml')
        value = value.strip().replace('${project.basedir}', checkout.as_posix()).replace('${basedir}', checkout.as_posix())
        if '${' in value or '\\' in value:
            raise ValueError(f'Test source root must be a static portable path: {value}')
        source = (checkout / value).resolve()
        if not source.is_relative_to(checkout) or source == checkout:
            raise ValueError(f'Test source root must stay inside the checkout: {value}')
        if not source.is_dir():
            raise ValueError(f'Test source root does not exist: {value}')
        if source in roots:
            continue
        if any(source.is_relative_to(other) or other.is_relative_to(source) for other in roots):
            raise ValueError(f'Overlapping test source roots would give ambiguous class paths: {value}')
        roots.append(source)
    return roots


def inventory(root, data):
    pom = ET.parse(root / 'pom.xml')
    config = pom.find("m:build/m:plugins/m:plugin[m:artifactId='maven-surefire-plugin']/m:configuration", NS)
    if config is None:
        raise ValueError('Cannot find ordinary Surefire configuration')
    # Read existing exclusions: never bring trace/native/manual classes into the ordinary lane.
    excludes = [e.text for e in config.findall('m:excludes/m:exclude', NS)]
    defaults = ['**/Test*.java', '**/*Test.java', '**/*Tests.java', '**/*TestCase.java']
    includes = [e.text for e in config.findall('m:includes/m:include', NS)] or defaults
    result = {}
    source_files = {}
    for source in test_source_roots(root, pom):
        for file in sorted(source.rglob('*')):
            # Directory links are not traversed by rglob; rejecting them avoids silent gaps.
            if file.is_symlink():
                raise ValueError(f'Symlink inside test source root is unsupported: {file}')
            if not file.is_file() or file.suffix != '.java':
                continue
            path = file.relative_to(source).as_posix()
            if path in source_files:
                raise ValueError(f'Duplicate Java class path across test roots: {path} '
                                 f'({source_files[path]} and {file})')
            source_files[path] = file
            if any(ant_match(path, p) for p in includes) and not any(ant_match(path, p) for p in excludes):
                result[path] = owners(path, data)
    if not result:
        raise ValueError('Ordinary test inventory is empty')
    return result


def validate_preparation_contract(root):
    """Reject lifecycle shapes that test-compile followed by surefire:test would omit.

    This checks this repository's standalone POM, including every profile. Maven
    still resolves OS/environment profiles in each invocation. Lane profiles may
    only change Surefire, so preparation does not need a lane-specific rebuild.
    """
    pom = ET.parse(root / 'pom.xml')
    if (pom.find('m:parent', NS) is not None
            or pom.find('m:build/m:extensions', NS) is not None):
        raise ValueError('Prepare-once validation requires a standalone POM without lifecycle extensions')
    for plugin in pom.findall('.//m:plugin', NS):
        artifact = plugin.findtext('m:artifactId', default='', namespaces=NS)
        for execution in plugin.findall('m:executions/m:execution', NS):
            name = execution.findtext('m:id', default='unnamed', namespaces=NS)
            phase = execution.findtext('m:phase', default='', namespaces=NS).strip()
            goals = execution.findall('m:goals/m:goal', NS)
            if artifact == 'maven-surefire-plugin':
                raise ValueError(f'Prepare-once validation does not support Surefire executions: {name}')
            if phase in ('process-test-classes', 'test') or '${' in phase or (goals and not phase):
                raise ValueError(f'Prepare-once validation cannot preserve execution {artifact}/{name} '
                                 f'in phase {phase or "<implicit>"}')
    for profile in pom.findall('m:profiles/m:profile', NS):
        name = profile.findtext('m:id', default='', namespaces=NS)
        if profile.findtext('m:activation/m:activeByDefault', namespaces=NS) == 'true':
            raise ValueError('Prepare-once validation does not support activeByDefault profiles')
        if name not in ('smoke', 'test-concurrent', 'guards'):
            continue
        for child in profile:
            tag = child.tag.removeprefix('{' + NS['m'] + '}')
            if tag in ('id', 'activation'):
                continue
            if tag == 'properties' and all(item.tag.split('}')[-1].startswith('surefire.')
                                           for item in child):
                continue
            if tag == 'build' and all(item.tag == '{' + NS['m'] + '}plugins' for item in child):
                if all(plugin.findtext('m:artifactId', namespaces=NS) == 'maven-surefire-plugin'
                       for plugin in child.findall('m:plugins/m:plugin', NS)):
                    continue
            raise ValueError(f'Prepare-once validation requires the {name} profile to change only Surefire')


def owners(path, data):
    relative = path.removeprefix(PACKAGE)
    found = set()
    for category, prefixes in data['owners']:
        if relative.startswith(tuple(prefixes)):
            found.add(category)
            break
    for category, pattern in data['name_owners'].items():
        if re.search(pattern, Path(path).stem):
            found.add(category)
    if not found:
        for category, pattern in data['fallback_name_owners'].items():
            if re.search(pattern, Path(path).stem):
                found.add(category)
    return found or {'common'}


def git(root, *args):
    return subprocess.check_output(['git', *args], cwd=root).decode().strip()


def changed_files(root, base):
    # Validate the ref before using it in a diff; include staged, unstaged, deleted,
    # renamed (both paths), and untracked files, as well as committed branch work.
    base_sha = git(root, 'rev-parse', '--verify', f'{base}^{{commit}}')
    raw = subprocess.check_output(['git', 'diff', '--name-only', '--no-renames', '-z', base_sha, '--'], cwd=root)
    raw += subprocess.check_output(['git', 'ls-files', '--others', '--exclude-standard', '-z'], cwd=root)
    return base_sha, sorted(set(p for p in raw.decode().split('\0') if p))


def make_plan(root, data, base, requested, guards=False, workers=1, *,
              max_minutes=None, disc_only=False, rom_only=False, uncapped=False, rom_directory=None):
    if workers not in (1, 2):
        raise ValueError('Ordinary workers must be 1 or 2')
    validate_preparation_contract(root)
    tests = inventory(root, data)
    base_sha, paths = changed_files(root, base) if base else (None, [])
    full = 'all' in requested
    selected = set(data['categories']) if full else set(requested)
    if not selected <= set(data['categories']):
        raise ValueError('Unknown category')
    affected_disc = set()
    affected_rom = {}
    unmapped = shared = guard_paths = deferred = []
    guards = full or guards
    if base and not full:
        pom = ET.parse(root / 'pom.xml')
        roots = test_source_roots(root, pom)
        guard_profile = pom.find("m:profiles/m:profile[m:id='guards']", NS)
        includes = [] if guard_profile is None else guard_profile.findall(
            "m:build/m:plugins/m:plugin[m:artifactId='maven-surefire-plugin']"
            "/m:configuration/m:includes/m:include", NS)
        guard_patterns = [include.text for include in includes]
        impact, unmapped, shared, guard_paths = source_impact(
            root, paths, roots, tests, lambda path: any(ant_match(path, pattern) for pattern in guard_patterns))
        if guard_paths and not (disc_only or rom_only):
            guards = True
        if unmapped or shared:
            for test in tests:
                impact.setdefault(test, 3)
            guards = guards or not (disc_only or rom_only)
        skip_policy = load_policy(root / 'tools/testing/release-skip-policy.json')
        disc = disc_candidates(skip_policy, set(tests))
        affected_disc = disc & impact.keys()
        for test, labels in tests.items():
            if test not in disc and labels & selected:
                impact.setdefault(test, 3)
        if impact:
            affected_rom = cartridge_requirements(roots, set(impact))
        if disc_only:
            chosen = sorted(affected_disc)
        elif rom_only:
            chosen = sorted(affected_rom)
        elif uncapped:
            chosen = sorted(impact)
        else:
            costs = json.loads((root / 'tools/testing/smoke-cost-overrides.json').read_text())['seconds']
            disc_available = not affected_disc or any(
                arg.startswith('-Dsoniccd.disc.path=') for arg in rom_args(root, rom_directory))
            fallback_groups = {test: min(labels) for test, labels in tests.items()} if unmapped or shared else None
            chosen, deferred = budget(impact, affected_disc, (max_minutes or WALL_MINUTES) * 60,
                                      guards, ORDINARY_BATCH_CLASSES, costs, disc_available=disc_available,
                                      fallback_groups=fallback_groups)
        selected.update(label for test in chosen for label in tests[test])
    else:
        selected.add('common')
        chosen = [test for test, labels in tests.items() if labels & selected]
    return {'schema': 1, 'head': git(root, 'rev-parse', 'HEAD'), 'base': base_sha,
            'mode': 'affected-disc' if disc_only else 'affected-rom' if rom_only else
                    'change-based' if base else 'focused',
            'full': full, 'budgeted': bool(base and not full and not (disc_only or rom_only or uncapped)),
            'categories': sorted(selected), 'changed_paths': paths, 'tests': sorted(chosen),
            'deferred_tests': deferred, 'affected_disc_tests': sorted(affected_disc),
            'affected_rom_tests': affected_rom, 'unmapped_paths': unmapped, 'shared_paths': shared, 'guard_paths': guard_paths,
            'deferred_disc_tests': sorted(affected_disc.intersection(deferred)),
            'deferred_rom_tests': sorted(affected_rom.keys() & set(deferred)),
            'inventory_count': len(tests), 'guards': guards,
            'workers': workers, 'suite': 'smoke',
            'scope': 'local smoke; hosted PR CI exercises only non-ROM, non-disc coverage'}


def test_environment(plan, environment):
    if plan.get('headless_gl') == 'surfaceless-egl':
        return {key: value for key, value in environment.items()
                if key not in ('DISPLAY', 'WAYLAND_DISPLAY')}
    return environment


def skip_capabilities(skip_policy, environment, roms=()):
    """Declare only inputs this launch demonstrably supplies or never supplies.

    gl mirrors the release gate's display check. Property inputs reach test JVMs
    only through JVM/Maven option variables; soniccd_disc is also supplied by a
    discovered disc in ``roms`` (the launch's injected -D arguments). Generated
    local references are never supplied. Unknown or unparseable inputs stay
    undeclared, so their skips fail closed.
    """
    try:
        tokens = [token for key in JVM_OPTION_VARIABLES
                  for token in shlex.split(environment.get(key, ''))]
    except ValueError:
        tokens = None
    capabilities = {}
    for name in skip_policy.get('inputs') or {}:
        if name == 'gl':
            capabilities[name] = bool(environment.get('DISPLAY') or environment.get('WAYLAND_DISPLAY'))
        elif name in SKIP_INPUT_PROPERTIES and tokens is not None:
            prefix = f'-D{SKIP_INPUT_PROPERTIES[name]}='
            capabilities[name] = any(token.startswith(prefix) and token != prefix for token in tokens)
        elif name == 'soniccd_disc' and tokens is not None:
            prefixes = tuple(f'-D{key}=' for key in DISC_INPUT_PROPERTIES)
            capabilities[name] = any(token.startswith(prefixes) and token not in prefixes
                                     for token in [*tokens, *roms])
        elif name in LOCAL_REFERENCE_INPUTS:
            capabilities[name] = False
    return capabilities


def classify_skips(reports, skipped, skip_policy, capabilities):
    """Classify one batch's skip identities with the release classifier.

    A skip count that unique report identities cannot account for, including a
    repeated identity, is unexplained.
    """
    try:
        identities = read_skips(reports)
    except PolicyError:
        identities = {}
    result = classify(identities, skip_policy, capabilities)
    counts = {kind: len(result[kind]) for kind in ('allowed', *UNEXPLAINED_SKIPS[:3])}
    counts['unidentified'] = max(0, skipped - len(identities))
    unexplained = [dict(entry, kind=kind) for kind in UNEXPLAINED_SKIPS[:3] for entry in result[kind]]
    if counts['unidentified']:
        unexplained.append({'identity': '<no report identity>', 'kind': 'unidentified',
                            'message': f"{counts['unidentified']} skipped cases lack a unique report identity"})
    return counts, unexplained


def merge_skips(total, counts, unexplained):
    for kind, count in counts.items():
        total['skip_classification'][kind] += count
    cases = total['unexplained_skips']
    available = CASE_LIMIT - len(cases)
    cases.extend(unexplained[:max(0, available)])
    total['unexplained_skips_omitted'] += max(0, len(unexplained) - max(0, available))


def report_deferred_media(plan, classes):
    for label, affected, flag in (
        ('cartridge ROM', plan.get('affected_rom_tests', {}), '--rom-only'),
        ('Sonic CD disc', plan.get('affected_disc_tests', []), '--disc-only'),
    ):
        deferred = sorted(set(classes).intersection(affected))
        if deferred:
            print(f'Deferred {label} classes ({len(deferred)}):\n' + '\n'.join(deferred), flush=True)
            print(f'Run affected {label} classes locally with --base <sha> {flag} --run.', flush=True)


def verdict(status, plan, results, stopped=None):
    """One bounded line: identity, executed coverage, skip classification and limits."""
    lanes = (['ordinary'] if plan['tests'] else []) + (['guards'] if plan.get('guards') else [])
    by_lane = {result['lane']: result for result in results}
    coverage = '; '.join(
        f"{lane} {by_lane[lane]['batches_completed']}/{by_lane[lane]['batches_planned']} batches"
        if lane in by_lane else f'{lane} not run' for lane in lanes)
    totals = {key: sum(result.get(key, 0) for result in results)
              for key in ('tests', 'failures', 'errors', 'skipped')}
    skips = Counter()
    for result in results:
        skips.update(result.get('skip_classification', {}))
    roms = plan.get('rom_properties', {})
    inputs = ','.join(f'{name}={str(value).lower()}'
                      for name, value in sorted(plan.get('skip_capabilities', {}).items())) or '-'
    return (f"VERDICT {status.upper()}: head={str(plan.get('head') or 'unknown')[:12]} "
            f"source={str(plan.get('working_tree_fingerprint') or 'unknown')[:12]} "
            f"{plan.get('mode', 'focused')} {len(plan['tests'])}/{plan.get('inventory_count', '?')} "
            f"candidate classes; {coverage}; tests={totals['tests']} failures={totals['failures']} "
            f"errors={totals['errors']} skipped={totals['skipped']} (allowed={skips['allowed']} "
            f"unexplained={sum(skips[kind] for kind in UNEXPLAINED_SKIPS)}); "
            f"missing ROM properties={','.join(roms.get('missing', [])) or 'none'}; skip inputs {inputs}"
            + (f'; stopped: {stopped}' if stopped else '')
            + (f"; budget deferred={len(plan['deferred_tests'])} classes"
               if plan.get('deferred_tests') else '')
            + ('; local full-smoke plan; public-release suite is separate' if plan.get('mode') == 'daily'
               else '; bounded smoke selection, not a full-suite pass'))


def summarize_skip_reason(reason):
    """Validate an uncapped JUnit abort stack before retaining its causal line."""
    lines = reason.rstrip('\r\n').splitlines()
    if (len(lines) > 1 and len(lines[0]) < 4096
            and lines[0].startswith('org.opentest4j.TestAbortedException: ')
            and all(re.fullmatch(r'\s+at [^\r\n]+\([^\r\n]+\)', frame)
                    for frame in lines[1:])):
        return {'reason': lines[0], 'reason_projection': 'validated-junit-abort-cause',
                'reason_source_chars': len(reason), 'reason_stack_frames': len(lines) - 1}
    # Unknown or chained tails remain bounded excerpts and cannot become proof
    # of a complete cause merely because their first line looks familiar.
    return {'reason': reason[:4096]}


def slowest(records):
    """Bound timing evidence independently of arrival order and batch boundaries."""
    return sorted(records, key=lambda row: (-row['reported_seconds'], row['class'],
                                            row.get('test', '')))[:SLOWEST_LIMIT]


def record_timing(records, element, **identity):
    try:
        seconds = float(element.get('time', ''))
    except ValueError:
        return
    if math.isfinite(seconds) and seconds >= 0:
        records[:] = slowest([*records, dict(identity, reported_seconds=seconds)])


def summarize(reports):
    totals = Counter(tests=0, failures=0, errors=0, skipped=0)
    skipped = []
    failures = []
    classes = []
    cases = []
    skipped_count = failed_count = 0
    files = sorted(reports.glob('TEST-*.xml'))
    for path in files:
        suite = ET.parse(path).getroot()
        record_timing(classes, suite, **{'class': (suite.get('name') or path.stem[5:])[:512]})
        for key in totals:
            totals[key] += int(suite.get(key, '0'))
        for case in suite.findall('testcase'):
            record_timing(cases, case, **{'class': (case.get('classname') or '')[:512],
                                         'test': (case.get('name') or '')[:512]})
            skip = case.find('skipped')
            if skip is not None:
                skipped_count += 1
                if len(skipped) < 1000:
                    skipped.append({'class': (case.get('classname') or '')[:512],
                                    'test': (case.get('name') or '')[:512],
                                    **summarize_skip_reason(skip.get('message', skip.text or ''))})
            for kind in ('failure', 'error'):
                failure = case.find(kind)
                if failure is not None:
                    failed_count += 1
                    if len(failures) < 1000:
                        failures.append({'class': (case.get('classname') or '')[:512],
                                         'test': (case.get('name') or '')[:512], 'kind': kind,
                                         'type': failure.get('type', '')[:512],
                                         'message': failure.get('message', '')[:2048],
                                         'detail': (failure.text or '')[:8192]})
    return {'reports': len(files), **totals, 'skipped_cases': skipped,
            'slowest_classes': classes, 'slowest_cases': cases,
            'failed_cases': failures, 'skipped_cases_omitted': skipped_count - len(skipped),
            'failed_cases_omitted': failed_count - len(failures)}


def tree_state(root):
    digest = hashlib.sha256()
    digest.update(git(root, 'rev-parse', 'HEAD').encode())
    digest.update(subprocess.check_output(['git', 'diff', '--binary', 'HEAD', '--'], cwd=root))
    untracked = subprocess.check_output(['git', 'ls-files', '--others', '--exclude-standard', '-z'], cwd=root)
    for name in sorted(filter(None, untracked.decode().split('\0'))):
        digest.update(name.encode())
        digest.update((root / name).read_bytes())
    return digest.hexdigest()


def ordinary_batches(tests, root=None, *, qualified=None):
    """Stable-partition by qualified resource shape, preserving every candidate.

    Relative order within each pool is unchanged. Qualified classes run first;
    unknown/changed classes retain normal heaps. Neither pool changes smoke tag
    filtering or the <=50-class admission boundary.
    """
    if qualified is None:
        qualified = qualified_candidates(tests, root) if root is not None else frozenset()
    pools = ([test for test in tests if test in qualified],
             [test for test in tests if test not in qualified])
    return [pool[offset:offset + ORDINARY_BATCH_CLASSES]
            for pool in pools for offset in range(0, len(pool), ORDINARY_BATCH_CLASSES)]


def batch_admission_options(batch_plan, lane):
    """Reviewed prepared pairs can share; heavy pairs and forced shapes serialize."""
    from maven_resources import GIB
    forced = needs_exclusive([])
    workers = batch_plan.get('workers', 1)
    low_heap = (lane == 'ordinary' and workers in (1, 2)
                and batch_plan.get('low_heap', False) and not forced)
    reservation = ((4 * GIB, 4) if workers == 1 else (5 * GIB, 8)) if low_heap else None
    return dict(exclusive=forced or (lane == 'ordinary' and workers > 1 and not low_heap),
                kind=('category-batch-lean' if low_heap else 'category-batch')
                if lane == 'ordinary' else 'category-guards',
                reservation=reservation,
                small_job=low_heap and workers == 1 and batch_plan.get('small_job', False))


def merge_summary(total, summary):
    """Aggregate counts and bounded case evidence without losing omitted-case counts."""
    for key in ('reports', 'tests', 'failures', 'errors', 'skipped'):
        total[key] = total.get(key, 0) + summary[key]
    for key in ('slowest_classes', 'slowest_cases'):
        total[key] = slowest([*total.get(key, []), *summary.get(key, [])])
    for key in ('skipped_cases', 'failed_cases'):
        cases = total.setdefault(key, [])
        incoming = summary.get(key, [])
        available = 1000 - len(cases)
        cases.extend(incoming[:available])
        omitted = key + '_omitted'
        total[omitted] = (total.get(omitted, 0) + summary.get(omitted, 0)
                          + max(0, len(incoming) - available))


def run_plan(root, plan, max_minutes=DEFAULT_MINUTES, keep_diagnostics=False, queue_fd=None,
             rom_directory=None, admission=None, tree_fd=None, skip_policy=None, clean_passed=False,
             deadline=None, daily_evidence=None):
    """Run batches under a retained worktree lock, releasing shared admission between jobs.

    admission(batch_plan, lane) yields that job's shared queue descriptor. Direct
    callers may instead supply a trusted, already-held queue_fd as before.
    The plan has passed validate_preparation_contract. Preparation inherits only
    tree_fd, retaining local build ownership without requesting shared admission.
    Skips outside the release skip policy leave the run incomplete. The CLI sets
    clean_passed, deleting a passing run after its verdict; direct callers keep it.
    """
    workers = plan.get('workers', 1)
    if workers not in (1, 2):
        raise ValueError('Ordinary workers must be 1 or 2')
    headless_gl = plan.get('headless_gl')
    if headless_gl not in (None, 'surfaceless-egl'):
        raise ValueError('Unsupported headless GL backend; use surfaceless-egl')
    headless_gl_args = [] if headless_gl is None else ['-Dopenggf.headless.gl=surfaceless-egl']
    if not plan['tests'] and not plan['guards']:
        raise ValueError('No tests selected')
    if skip_policy is None:
        skip_policy = load_policy(SKIP_POLICY)
    target = root / 'target'
    target.mkdir(exist_ok=True)
    run = None
    status = 'incomplete'
    stopped = None
    results = []
    elapsed = 0.0
    queue_seconds = 0.0
    remaining_tests = set(plan['tests'])
    daily_cases = Counter()
    daily_complete = False
    deadline_options = {'deadline': deadline} if deadline is not None else {}

    def remaining_time():
        execution = max_minutes * 60 - elapsed
        return execution if deadline is None else min(execution, deadline - time.monotonic())

    try:
        base = target / 'category-tests'
        prune_runs(base)
        run = base / (datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ') + '-' + uuid.uuid4().hex[:8])
        run.mkdir(parents=True)
        if keep_diagnostics:
            (run / 'keep-diagnostics').touch()
        print(f'Bounded diagnostics: {run}', flush=True)
        qualified = qualified_candidates(plan['tests'], root)
        batches = ordinary_batches(plan['tests'], qualified=qualified)
        print(f"Categories: {', '.join(plan['categories'])}; "
              f"{len(plan['tests'])}/{plan['inventory_count']} candidate classes; "
              f"{len(batches)} ordinary batches (at most {ORDINARY_BATCH_CLASSES} classes); "
              f"ordinary workers={workers}; guards={'on (1 worker)' if plan['guards'] else 'off'}", flush=True)
        initial_state = tree_state(root)
        # The runner forwards launch variables; a ROM property set there stays the caller's.
        caller = caller_rom_properties((), root)
        roms = without_caller(rom_args(root, rom_directory), caller)
        environment = test_environment(plan, os.environ)
        capabilities = skip_capabilities(skip_policy, environment, roms)
        launch_options = {'environment': environment} if headless_gl else {}
        plan['working_tree_fingerprint'] = initial_state
        plan['max_minutes'] = max_minutes
        plan['ordinary_batch_classes'] = ORDINARY_BATCH_CLASSES
        plan['rom_properties'] = rom_properties(roms, caller)
        # A wrapper invoked by absolute path from another worktree has its own policy file.
        plan['skip_policy'] = (SKIP_POLICY.relative_to(root.resolve()).as_posix()
                               if SKIP_POLICY.is_relative_to(root.resolve()) else str(SKIP_POLICY))
        plan['skip_capabilities'] = capabilities
        (run / 'plan.json').write_text(json.dumps(plan, indent=2) + '\n')
        (run / 'results.json').write_text('[]\n')
        if daily_evidence is not None and (plan['rom_properties']['missing']
                                           or not capabilities.get('soniccd_disc')):
            stopped = 'Daily smoke requires all verified cartridge ROMs and the Sonic CD disc'
            return 1
        if plan.get('mode') == 'affected-disc' and not capabilities.get('soniccd_disc'):
            stopped = 'Affected Sonic CD classes require verified local disc media'
            return 1
        if plan.get('mode') == 'affected-rom':
            required = set().union(*(plan['affected_rom_tests'][test] for test in plan['tests']))
            missing = sorted(required.intersection(plan['rom_properties']['missing']))
            if missing:
                stopped = 'Affected cartridge classes require local ROM properties: ' + ', '.join(missing)
                return 1
        preparation = dict(status='incomplete', exit_code=None, elapsed_seconds=0.0,
                           working_tree_fingerprint=initial_state)
        preparation_path = run / 'preparation.json'
        preparation_path.write_text(json.dumps(preparation, indent=2) + '\n')
        command = ['mvn', '-Dmse=off', *headless_gl_args, 'test-compile', '-B']
        (run / 'preparation-command.json').write_text(json.dumps(command, indent=2) + '\n')
        temporary = run / 'preparation-tmp'
        temporary.mkdir()
        print(f'Preparing compiled tests once; rolling output: {run / "preparation.log"}', flush=True)
        started = time.monotonic()
        try:
            preparation['exit_code'] = run_logged(command, root, run / 'preparation.log', temporary,
                                                   timeout=remaining_time(),
                                                   idle_timeout=IDLE_SECONDS, queue_fd=tree_fd,
                                                   timings=preparation, **deadline_options, **launch_options)
            if tree_state(root) != initial_state:
                raise ValueError('Working tree changed during preparation; no test batches launched')
            if preparation['exit_code']:
                preparation.update(status='failed', reason='Maven preparation failed; no test batches launched')
            else:
                preparation['status'] = 'passed'
        except BaseException as error:
            preparation['reason'] = str(error) or type(error).__name__
            raise
        finally:
            queue_seconds += preparation.get('build_wait_seconds', 0)
            elapsed += max(0, time.monotonic() - started - preparation.get('build_wait_seconds', 0))
            preparation['elapsed_seconds'] = round(elapsed, 2)
            preparation_path.write_text(json.dumps(preparation, indent=2) + '\n')
            shutil.rmtree(temporary)
            print('Preparation: ' + json.dumps(preparation), flush=True)
        if preparation['exit_code']:
            return 1
        includes = run / 'includes.txt'
        failed = incomplete = False
        for lane in (['ordinary'] if batches else []) + (['guards'] if plan['guards'] else []):
            lane_batches = batches if lane == 'ordinary' else [[]]
            total = dict(lane=lane, workers=workers if lane == 'ordinary' else 1,
                         batches_planned=len(lane_batches), batches_completed=0,
                         batches=[], exit_code=0, elapsed_seconds=0.0, status='incomplete',
                         skip_classification=dict.fromkeys(('allowed', *UNEXPLAINED_SKIPS), 0),
                         unexplained_skips=[], unexplained_skips_omitted=0)
            merge_summary(total, dict(reports=0, tests=0, failures=0, errors=0, skipped=0))
            results.append(total)
            (run / 'results.json').write_text(json.dumps(results, indent=2) + '\n')
            reports = run / f'{lane}-reports'
            temporary = run / f'{lane}-tmp'
            for index, candidates in enumerate(lane_batches, 1):
                if tree_state(root) != initial_state:
                    raise ValueError('Working tree changed during validation; stop before another batch')
                if remaining_time() <= 0:
                    total['reason'] = 'Invocation timeout exhausted before another batch'
                    (run / 'results.json').write_text(json.dumps(results, indent=2) + '\n')
                    raise TimeoutError(total['reason'])
                lean = (batch_lean(candidates, root, workers=workers)
                        if lane == 'ordinary' and all(test in qualified for test in candidates) else None)
                batch_workers = workers if lane == 'ordinary' else 1
                batch_plan = dict(plan, full=False, tests=candidates, guards=(lane == 'guards'),
                                  workers=batch_workers, low_heap=lean is not None,
                                  small_job=lean is not None and batch_workers == 1
                                  and batch_backfill_eligible(candidates))
                batch_result = dict(index=index, candidate_classes=len(candidates),
                                    workers=batch_workers, low_heap=batch_plan['low_heap'],
                                    small_job=batch_plan['small_job'],
                                    queue=batch_admission_options(batch_plan, lane),
                                    status='queued', exit_code=None, elapsed_seconds=0.0)
                total['batches'].append(batch_result)
                (run / 'results.json').write_text(json.dumps(results, indent=2) + '\n')
                slot = admission(batch_plan, lane) if admission else nullcontext(queue_fd)
                with ExitStack() as leases:
                    queued_at = time.monotonic()
                    try:
                        fd = leases.enter_context(slot)
                    finally:
                        queue_seconds += time.monotonic() - queued_at
                    # Edits made while waiting invalidate both the selection and any
                    # previous results; never launch another batch from stale inputs.
                    if tree_state(root) != initial_state:
                        raise ValueError('Working tree changed while waiting for validation admission')
                    if reports.exists():
                        shutil.rmtree(reports)
                    for fork in (1, 2):
                        (temporary / f'fork-{fork}').mkdir(parents=True)
                    command = ['mvn', '-Dmse=off', *headless_gl_args, 'surefire:test', '-B',
                               f'-Dopenggf.surefire.reports={reports}',
                               f'-Dopenggf.test.tmpdir={temporary}']
                    if lane == 'guards':
                        command.append('-Pguards')
                    else:
                        includes.write_text('\n'.join(candidates) + '\n')
                        command += ['-Psmoke', f'-Dsurefire.includesFile={includes}',
                                    '-Dsurefire.failIfNoSpecifiedTests=false', '-DfailIfNoTests=false']
                        if batch_workers == 2 and lean is None:
                            command.append('-Ptest-concurrent')
                    command.extend(roms)
                    if lean is not None:
                        # Keep the original includes selection and profile. Only
                        # apply the bounded JVM shape from the qualified command.
                        command.extend(lean[0][3:])
                    command_name = (f'ordinary-command-{index:03d}.json' if lane == 'ordinary'
                                    else 'guards-command.json')
                    (run / command_name).write_text(json.dumps(command, indent=2) + '\n')
                    print(f'Running {lane} batch {index}/{len(lane_batches)}; '
                          f'rolling output: {run / (lane + ".log")}', flush=True)
                    batch_result['status'] = 'running'
                    (run / 'results.json').write_text(json.dumps(results, indent=2) + '\n')
                    started = time.monotonic()
                    exit_code = None
                    try:
                        options = dict(timeout=remaining_time(),
                                       idle_timeout=IDLE_SECONDS, queue_fd=fd, timings=batch_result,
                                       **deadline_options, **launch_options)
                        if lean is not None:
                            options['environment'] = test_environment(plan, lean[1])
                        exit_code = run_logged(command, root, run / f'{lane}.log', temporary, **options)
                    except TimeoutError as error:
                        total['reason'] = str(error)
                        raise
                    finally:
                        wait = batch_result.get('build_wait_seconds', 0)
                        queue_seconds += wait
                        duration = max(0, time.monotonic() - started - wait)
                        batch_result.update(elapsed_seconds=round(duration, 2), exit_code=exit_code,
                                            status='incomplete')
                        elapsed += duration
                        total['elapsed_seconds'] = round(total['elapsed_seconds'] + duration, 2)
                        batch_summary = summarize(reports)
                        if daily_evidence is not None:
                            daily_cases.update(collect_cases(reports, lane, batch_summary))
                            if any(reports.glob('*.dump')):
                                raise ValueError(f'Surefire produced a fork dump in {lane} batch {index}')
                        if exit_code is not None:
                            batch_result['status'] = ('failed' if exit_code or batch_summary['failures']
                                                      or batch_summary['errors'] else 'passed')
                        merge_summary(total, batch_summary)
                        merge_skips(total, *classify_skips(reports, batch_summary['skipped'],
                                                           skip_policy, capabilities))
                        timing = batch_summary.get('slowest_classes', [])[:3]
                        if timing:
                            print(f'{lane} batch {index}/{len(lane_batches)}: {duration:.2f}s execution; '
                                  'slowest reported classes (JUnit seconds): '
                                  + ', '.join(f"{row['class']}={row['reported_seconds']:.3f}s"
                                              for row in timing), flush=True)
                        if exit_code is not None:
                            total['exit_code'] = total['exit_code'] or exit_code
                            total['batches_completed'] += 1
                            if not exit_code or batch_summary['failures'] or batch_summary['errors']:
                                remaining_tests.difference_update(candidates)
                        (run / 'results.json').write_text(json.dumps(results, indent=2) + '\n')
                        # run_logged has reaped Maven. Keep case evidence in JSON,
                        # not stale XML that the next batch could count again.
                        shutil.rmtree(temporary)
                        if reports.exists():
                            shutil.rmtree(reports)
                if exit_code and not (batch_summary['failures'] or batch_summary['errors']):
                    # Compilation/launcher/crashed-JVM failures without JUnit
                    # failure reports are not a completed test lane. Stop here
                    # instead of retrying the same build or overwriting its only
                    # causal log with the output from a later batch.
                    total.update(failed_batch=index,
                                 reason='Maven batch failed without test failure reports; remaining coverage not run')
                    (run / 'results.json').write_text(json.dumps(results, indent=2) + '\n')
                    return 1
                if tree_state(root) != initial_state:
                    raise ValueError('Working tree changed during validation; stop before another batch')
            # Tag-excluded/helper-only batches are valid; only an entirely empty
            # or entirely skipped lane cannot demonstrate executed coverage.
            empty = not total['reports'] or total['tests'] == total['skipped']
            lane_failed = bool(empty or total['exit_code'] or total['failures'] or total['errors'])
            # Failures take precedence; a skip the release policy cannot explain is
            # missing coverage, so the lane is incomplete rather than passed.
            unexplained = any(total['skip_classification'][kind] for kind in UNEXPLAINED_SKIPS)
            total['status'] = 'failed' if lane_failed else 'incomplete' if unexplained else 'passed'
            (run / 'results.json').write_text(json.dumps(results, indent=2) + '\n')
            print(json.dumps({k: v for k, v in total.items()
                              if k not in ('skipped_cases', 'failed_cases', 'unexplained_skips',
                                           'slowest_classes', 'slowest_cases', 'batches')}), flush=True)
            if empty:
                status = 'failed'
                return 1
            failed |= lane_failed
            incomplete |= unexplained
        status = ('failed' if failed else 'incomplete' if incomplete
                  else 'bounded' if plan.get('deferred_tests') else 'passed')
        daily_complete = not incomplete and not remaining_tests
        return int(status not in ('passed', 'bounded'))
    except BaseException as error:
        stopped = str(error) or type(error).__name__
        raise
    finally:
        if run is not None:
            if remaining_tests and plan.get('budgeted'):
                print('Selected classes without a completed Maven batch:\n' +
                      '\n'.join(sorted(remaining_tests)), flush=True)
                report_deferred_media(plan, remaining_tests)
            print(f'Maven execution: {elapsed:.2f}s; measured queue wait: {queue_seconds:.2f}s', flush=True)
            (run / 'status.json').write_text(json.dumps({'status': status}) + '\n')
            compact_run(run, failed=(status not in ('passed', 'bounded') or keep_diagnostics))
            for result in results:
                for skip in result.get('unexplained_skips', [])[:20]:
                    print(f"Unexplained {result['lane']} skip [{skip['kind']}"
                          + (f" {skip['input']}" if skip.get('input') else '') + f"]: {skip['identity']}"
                          + (f" -- {skip['message']}" if skip.get('message') else ''), flush=True)
            verdict_line = verdict(status, plan, results, stopped)
            print(verdict_line, flush=True)
            if daily_evidence is not None:
                write_inventory(daily_evidence, plan['head'], verdict_line, daily_cases, daily_complete)
            if status in ('passed', 'bounded') and clean_passed and not keep_diagnostics:
                # The verdict above is the consumed result; nothing remains to acknowledge.
                shutil.rmtree(run)
                prune_runs(run.parent)
                if not any(run.parent.iterdir()):
                    run.parent.rmdir()
                print('Passing diagnostics removed.', flush=True)
            else:
                # Failed/incomplete results remain until acknowledged or the next
                # launch; explicit opt-in retention is separately bounded.
                prune_runs(run.parent, active=None if keep_diagnostics else run)
                print(f'Diagnostics retained in {run}; after reading results.json, delete them: '
                      f'python3 tools/testing/run_categories.py --acknowledge {run.name}', flush=True)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--list', action='store_true', help='list categories and candidate class counts')
    parser.add_argument('--base', help='compare the working tree against this integration/base commit')
    parser.add_argument('--category', action='append', default=[], help='add a category (repeatable), or all')
    parser.add_argument('--guards', action='store_true', help='also run guards (automatic for shared changes and --category all)')
    parser.add_argument('--workers', type=int, choices=(1, 2), default=1,
                        help='ordinary JVM workers (default: 1); guards always use one worker')
    parser.add_argument('--headless-gl', choices=('surfaceless-egl',),
                        help='Linux EGL backend with display variables removed for Maven children')
    parser.add_argument('--run', action='store_true', help='execute the plan; otherwise print JSON only')
    parser.add_argument('--preflight', action='store_true', help='check Java and guard tools without running tests')
    parser.add_argument('--max-minutes', type=float, help='shorten the change-based wall budget; otherwise set the Maven execution timeout (default: 40 minutes)')
    parser.add_argument('--uncapped', action='store_true', help='run the complete affected selection with --base; no 15-minute cap')
    media = parser.add_mutually_exclusive_group()
    media.add_argument('--rom-only', action='store_true', help='run affected cartridge ROM classes locally with --base; no 15-minute cap')
    media.add_argument('--disc-only', action='store_true', help='run all affected disc classes locally with --base; no 15-minute cap')
    parser.add_argument('--daily-evidence', type=Path, help=argparse.SUPPRESS)
    parser.add_argument('--acknowledge', metavar='RUN_ID', help='delete inspected results without running tests')
    parser.add_argument('--keep-diagnostics', action='store_true', help='explicitly retain bounded diagnostics across runs until acknowledged')
    parser.add_argument('--json', action='store_true', help='print the complete dry-run plan, including every class')
    parser.add_argument('--rom-directory', type=Path,
                        help='also discover verified original ROMs in this directory before the main checkout; never creates links')
    started = time.monotonic()
    args = parser.parse_args(argv)
    plan = None
    entered_run = False
    try:
        if args.max_minutes is not None and (not math.isfinite(args.max_minutes) or args.max_minutes <= 0):
            parser.error('--max-minutes must be a positive finite number')
        media_only = args.disc_only or args.rom_only
        if args.uncapped and (not args.base or media_only or 'all' in args.category):
            parser.error('--uncapped requires a change-based selection')
        if media_only and (not args.base or args.category):
            parser.error('--disc-only and --rom-only require --base and cannot be combined with --category')
        if args.daily_evidence is not None:
            if not args.run or args.base or args.category != ['all'] or args.workers != 2:
                parser.error('--daily-evidence requires --category all --workers 2 --run')
            args.daily_evidence = args.daily_evidence.resolve()
            if (args.daily_evidence.suffix != '.gz' or args.daily_evidence.exists()
                    or not args.daily_evidence.parent.is_dir()
                    or args.daily_evidence.is_relative_to(ROOT)):
                parser.error('--daily-evidence needs a new .gz file outside the worktree')
        if args.acknowledge:
            if args.run or args.preflight or args.base or args.category or args.guards or args.list or args.json or args.keep_diagnostics or args.workers != 1 or args.rom_directory or args.headless_gl or args.max_minutes is not None or media_only or args.uncapped:
                parser.error('--acknowledge must be used alone')
            acknowledge_run(ROOT, args.acknowledge)
            print('Diagnostics deleted.')
            return 0
        if args.keep_diagnostics and not args.run:
            parser.error('--keep-diagnostics requires --run')
        if args.rom_directory is not None:
            args.rom_directory = args.rom_directory.resolve()
            if not args.rom_directory.is_dir():
                parser.error('--rom-directory must name an existing directory')
        data = policy()
        if args.list:
            tests = inventory(ROOT, data)
            for category, description in data['categories'].items():
                print(f'{category:12} {sum(category in labels for labels in tests.values()):4}  {description}')
            return 0
        if not args.base and not args.category:
            parser.error('use --base for change-based checks or --category for focused development')
        if set(args.category) - (set(data['categories']) | {'all'}):
            parser.error('unknown category; use --list')
        budgeted = bool(args.base and 'all' not in args.category and not (media_only or args.uncapped))
        minutes = (min(args.max_minutes or WALL_MINUTES, WALL_MINUTES) if budgeted
                   else args.max_minutes or DEFAULT_MINUTES)
        # Leave time to reap the process tree and write the final diagnostics.
        deadline = started + max(0, minutes * 60 - 15) if budgeted else None
        deadline_options = {'deadline': deadline} if deadline is not None else {}

        def build_plan():
            return make_plan(ROOT, data, args.base, args.category, args.guards, args.workers,
                             max_minutes=minutes, disc_only=args.disc_only, rom_only=args.rom_only,
                             uncapped=args.uncapped, rom_directory=args.rom_directory)

        plan = build_plan()
        if args.headless_gl is not None:
            plan['headless_gl'] = args.headless_gl
        if args.rom_directory is not None:
            plan['rom_directory'] = str(args.rom_directory)
        if args.run or args.preflight:
            if is_broad(plan):
                print('BROAD smoke selection: exhaustive slow-suite tests remain excluded; '
                      'ROM-heavy coverage can still take an hour. Ordinary work releases admission '
                      'between batches of at most 50 candidates, then queues guards separately. '
                      'This is not full-suite validation.', flush=True)
            scope = 'including queue wait' if budgeted else 'excluding queue wait'
            print(f'Invocation budget: {minutes:g} minutes, {scope}. Timeout means incomplete.', flush=True)
            if sys.platform == 'darwin':
                print('Native tests need macOS display/service access. Launch in the known working '
                      'native environment; tool preflight does not prove GLFW access.', flush=True)
            # A malformed skip policy stops before any tool or Maven launch.
            skip_policy = load_policy(SKIP_POLICY)
            if args.preflight and not args.run:
                preflight(ROOT, plan)
                caller = caller_rom_properties((), ROOT)
                discovered = without_caller(rom_args(ROOT, args.rom_directory), caller)
                roms = rom_properties(discovered, caller)
                inputs = skip_capabilities(skip_policy, test_environment(plan, os.environ), discovered)
                print(f"Skip policy: {len(skip_policy['rules'])} exact rules; skip inputs "
                      + (','.join(f'{k}={str(v).lower()}' for k, v in sorted(inputs.items())) or '-')
                      + f'; {describe(roms)}')
                print('Tool prerequisites passed; no tests executed. --run repeats this check.')
                return 0
            # Keep target/ and diagnostics exclusively owned while shared CPU/RAM
            # admission is released between bounded batches and the guard lane.
            before_lock = time.monotonic()
            with worktree_build_slot(ROOT, **deadline_options) as tree_fd:
                print(f'Worktree lock wait: {time.monotonic() - before_lock:.2f}s', flush=True)
                plan = build_plan()
                if args.daily_evidence is not None:
                    if git(ROOT, 'status', '--porcelain', '--untracked-files=normal'):
                        raise ValueError('Daily smoke requires a clean worktree')
                    plan['mode'] = 'daily'
                if args.headless_gl is not None:
                    plan['headless_gl'] = args.headless_gl
                if args.rom_directory is not None:
                    plan['rom_directory'] = str(args.rom_directory)
                for key, label in (('unmapped_paths', 'Unmapped paths (shared fallback)'),
                                   ('shared_paths', 'Globally shared test inputs'),
                                   ('guard_paths', 'Inputs covered by structural guards')):
                    if plan.get(key):
                        print(label + ':\n' + '\n'.join(plan[key]), flush=True)
                if plan.get('deferred_tests'):
                    print(f"Budget deferred {len(plan['deferred_tests'])} candidate classes:\n"
                          + '\n'.join(plan['deferred_tests']), flush=True)
                    print('Run all affected classes with --base <sha> --uncapped --run.', flush=True)
                    report_deferred_media(plan, plan['deferred_tests'])
                if not plan['tests'] and plan.get('deferred_tests'):
                    print(verdict('incomplete', plan, [], 'Budget admitted no candidate classes'), flush=True)
                    return 1
                if not plan['tests'] and not plan['guards']:
                    print(verdict('no local Java tests selected', plan, []), flush=True)
                    return 0
                preflight(ROOT, plan, **deadline_options)
                service_credit = ServiceCredit()

                def admission(batch_plan, lane):
                    return maven_slot(ROOT, tree_fd=tree_fd,
                                      estimate=plan_estimate(batch_plan),
                                      **batch_admission_options(batch_plan, lane),
                                      service_credit=service_credit, **deadline_options)

                entered_run = True
                return run_plan(ROOT, plan, minutes, args.keep_diagnostics,
                                rom_directory=args.rom_directory, admission=admission, tree_fd=tree_fd,
                                skip_policy=skip_policy, clean_passed=True, daily_evidence=args.daily_evidence,
                                **deadline_options)
        display = plan if args.json else {
            **{k: v for k, v in plan.items() if k not in ('tests', 'changed_paths', 'deferred_tests', 'affected_disc_tests',
                         'affected_rom_tests', 'deferred_disc_tests', 'deferred_rom_tests')},
            'selected_classes': len(plan['tests']), 'deferred_classes': len(plan['deferred_tests']),
            'affected_disc_classes': len(plan['affected_disc_tests']),
            'deferred_disc_classes': len(plan['deferred_disc_tests']),
            'deferred_rom_classes': len(plan['deferred_rom_tests']),
            'changed_paths': plan['changed_paths'][:50],
            'additional_changed_paths': max(0, len(plan['changed_paths']) - 50)}
        print(json.dumps(display, indent=2) + '\n')
        return 0
    except KeyboardInterrupt:
        print('Category validation interrupted; Maven stopped and temporary output cleaned.', file=sys.stderr)
        return 130
    except TimeoutError as error:
        if plan is None or not plan.get('budgeted'):
            print(f'Category validation failed: {error}', file=sys.stderr)
            return 2
        if not entered_run:
            unrun = sorted(set(plan['tests']) | set(plan['deferred_tests']))
            if unrun:
                print('Wall budget deferred these classes before Maven started:\n'
                      + '\n'.join(unrun), flush=True)
                report_deferred_media(plan, unrun)
            print(verdict('incomplete', plan, [], str(error)), flush=True)
        return 2
    except (ValueError, OSError, subprocess.CalledProcessError, ET.ParseError) as error:
        print(f'Category validation failed: {error}', file=sys.stderr)
        return 2
    finally:
        if args.run:
            print(f'Runner wall time: {time.monotonic() - started:.2f}s', flush=True)


if __name__ == '__main__':
    with handle_termination():
        sys.exit(main())
