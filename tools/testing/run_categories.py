#!/usr/bin/env python3
"""Plan and run bounded smoke categories; exhaustive suites are release-only."""
from __future__ import annotations

import argparse
from collections import Counter
from contextlib import nullcontext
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
from classify_surefire_skips import PolicyError, classify, load_policy, read_skips
from category_control import DEFAULT_MINUTES, IDLE_SECONDS, preflight, is_broad
from maven_queue import (enter_machine_queue, handle_termination, machine_capacity, maven_slot,
                         needs_exclusive, worktree_build_slot)
from maven_resources import GIB, policy as resource_policy
from maven_schedule import ServiceCredit, plan_estimate
from maven_small import batch_lean, qualified_candidates, batch_backfill_eligible
# Reexported for existing callers; rom_inputs owns discovery for both queue routes.
from rom_inputs import ROM_PROPERTIES, caller_rom_properties, describe, rom_args, rom_properties, without_caller

ROOT = Path(__file__).resolve().parents[2]
TEST_ROOT = Path('src/test/java')
PACKAGE = 'com/openggf/'
ORDINARY_BATCH_CLASSES = 50
ISOLATED_FORK_CORES = 4
# A fresh fork also keeps this class out of the JVM that previously aborted
# with exit 134. Keep it in the selection and report its outcome normally.
ISOLATED_SNAPSHOT = 'com/openggf/game/sonic3k/specialstage/TestSonic3kSpecialStageManagerSnapshot.java'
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
    for rule in data['change_rules']:
        if not rule['categories'] or not set(rule['categories']) <= valid:
            raise ValueError(f'Invalid change rule: {rule}')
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


def select_changes(paths, data):
    categories = {'common'}
    reasons = []
    full = False
    for path in paths:
        if path.startswith('src/test/java/') and path.endswith('.java') and re.fullmatch(r'(Test.+|.+Tests?|.+TestCase)\.java', Path(path).name):
            selected = owners(path.removeprefix('src/test/java/'), data)
            reason = 'test ownership'
            if selected == {'common'}:
                selected = set(data['categories'])
                reason = 'shared test infrastructure: all smoke categories'
                full = True
        else:
            # Multiple matching rules add coverage; ordering cannot narrow a rule.
            selected = set()
            for rule in data['change_rules']:
                if path.startswith(tuple(rule['prefixes'])):
                    selected.update(rule['categories'])
            reason = 'subsystem rule'
            if not selected:
                selected = set(data['categories'])
                reason = 'shared or unclassified change: all smoke categories'
                full = True
        categories.update(selected)
        reasons.append({'path': path, 'categories': sorted(selected), 'reason': reason})
    return categories, full, reasons


def make_plan(root, data, base, requested, guards=False, workers=1):
    if workers not in (1, 2):
        raise ValueError('Ordinary workers must be 1 or 2')
    validate_preparation_contract(root)
    tests = inventory(root, data)
    base_sha, paths = changed_files(root, base) if base else (None, [])
    selected, full, reasons = select_changes(paths, data) if base else ({'common'}, False, [])
    if 'all' in requested:
        selected = set(data['categories'])
        full = True
    else:
        selected.update(requested)
    if not selected <= set(data['categories']):
        raise ValueError('Unknown category')
    chosen = sorted(p for p, labels in tests.items() if labels & selected)
    if not chosen:
        raise ValueError('No tests selected')
    return {'schema': 1, 'head': git(root, 'rev-parse', 'HEAD'), 'base': base_sha,
            'mode': 'change-based' if base else 'focused', 'full': full,
            'categories': sorted(selected), 'reasons': reasons, 'tests': chosen,
            'inventory_count': len(tests), 'guards': bool(base or full or guards),
            'workers': workers,
            'suite': 'smoke',
            'scope': 'bounded smoke suite and guards; full-suite is public-release-only; trace/native profiles are separate'}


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


def verdict(status, plan, results, stopped=None):
    """One bounded line: identity, executed coverage, skip classification and limits."""
    lanes = ('ordinary', 'guards') if plan.get('guards') else ('ordinary',)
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
            + '; bounded smoke selection, not a full-suite pass')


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


def isolated_resources(root, worker_limit):
    """Budget the 3 GiB heaps plus native overhead and a Maven coordinator."""
    capacity = machine_capacity()
    if capacity is None:
        config = resource_policy(root)
        capacity = int(config['memoryGiB'] * GIB), int(config['cpuCores'])
    memory, cores = capacity
    workers = max(1, min((memory - 2 * GIB) // (4 * GIB),
                         (cores - 2) // ISOLATED_FORK_CORES))
    if worker_limit is not None:
        workers = min(workers, worker_limit)
    return workers, (min(memory, max(9, 2 + 4 * workers) * GIB),
                     min(cores, 2 + ISOLATED_FORK_CORES * workers))


def isolated_batches(tests):
    ordinary = [test for test in tests if test != ISOLATED_SNAPSHOT]
    return ([ordinary] if ordinary else []) + [[test] for test in tests if test == ISOLATED_SNAPSHOT]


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
             rom_directory=None, admission=None, tree_fd=None, skip_policy=None, clean_passed=False):
    """Run prepared tests under the caller's worktree lock.

    Narrow explicit categories request admission per batch after preparation.
    Change-based and broad runs inherit queue_fd for preparation, isolated
    forks and guards.
    Skips outside the release skip policy leave the run incomplete. The CLI sets
    clean_passed, deleting a passing run after its verdict; direct callers keep it.
    """
    workers = plan.get('workers', 1)
    isolated = 'run_reservation' in plan
    if type(workers) is not int or workers < 1 or (not isolated and workers > 2):
        raise ValueError('Invalid ordinary worker count')
    headless_gl = plan.get('headless_gl')
    if headless_gl not in (None, 'surfaceless-egl'):
        raise ValueError('Unsupported headless GL backend; use surfaceless-egl')
    headless_gl_args = [] if headless_gl is None else ['-Dopenggf.headless.gl=surfaceless-egl']
    if not plan['tests']:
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
    try:
        base = target / 'category-tests'
        prune_runs(base)
        run = base / (datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ') + '-' + uuid.uuid4().hex[:8])
        run.mkdir(parents=True)
        if keep_diagnostics:
            (run / 'keep-diagnostics').touch()
        print(f'Bounded diagnostics: {run}', flush=True)
        qualified = frozenset() if isolated else qualified_candidates(plan['tests'], root)
        batches = (isolated_batches(plan['tests']) if isolated
                   else ordinary_batches(plan['tests'], qualified=qualified))
        print(f"Categories: {', '.join(plan['categories'])}; "
              f"{len(plan['tests'])}/{plan['inventory_count']} candidate classes; "
              f"{len(batches)} ordinary invocations; "
              f"ordinary workers={workers}; guards={'on (1 worker)' if plan['guards'] else 'off'}", flush=True)
        initial_state = tree_state(root)
        # The runner forwards launch variables; a ROM property set there stays the caller's.
        caller = caller_rom_properties((), root)
        roms = without_caller(rom_args(root, rom_directory), caller)
        capabilities = skip_capabilities(skip_policy, os.environ, roms)
        plan['working_tree_fingerprint'] = initial_state
        plan['max_minutes'] = max_minutes
        plan['ordinary_batch_classes'] = max(map(len, batches))
        plan['rom_properties'] = rom_properties(roms, caller)
        # A wrapper invoked by absolute path from another worktree has its own policy file.
        plan['skip_policy'] = (SKIP_POLICY.relative_to(root.resolve()).as_posix()
                               if SKIP_POLICY.is_relative_to(root.resolve()) else str(SKIP_POLICY))
        plan['skip_capabilities'] = capabilities
        (run / 'plan.json').write_text(json.dumps(plan, indent=2) + '\n')
        (run / 'results.json').write_text('[]\n')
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
                                                   timeout=max_minutes * 60,
                                                   idle_timeout=IDLE_SECONDS,
                                                   queue_fd=queue_fd if isolated else tree_fd,
                                                   timings=preparation)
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
            elapsed += max(0, time.monotonic() - started - preparation.get('build_wait_seconds', 0))
            preparation['elapsed_seconds'] = round(elapsed, 2)
            preparation_path.write_text(json.dumps(preparation, indent=2) + '\n')
            shutil.rmtree(temporary)
            print('Preparation: ' + json.dumps(preparation), flush=True)
        if preparation['exit_code']:
            return 1
        includes = run / 'includes.txt'
        failed = incomplete = False
        for lane in (('ordinary', 'guards') if plan['guards'] else ('ordinary',)):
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
                if elapsed >= max_minutes * 60:
                    total['reason'] = 'Invocation timeout exhausted before another batch'
                    (run / 'results.json').write_text(json.dumps(results, indent=2) + '\n')
                    raise TimeoutError(total['reason'])
                lean = (batch_lean(candidates, root, workers=workers)
                        if not isolated and lane == 'ordinary'
                        and all(test in qualified for test in candidates) else None)
                batch_workers = (min(workers, len(candidates)) if isolated and lane == 'ordinary'
                                 else workers if lane == 'ordinary' else 1)
                batch_plan = dict(plan, full=False, tests=candidates, guards=(lane == 'guards'),
                                  workers=batch_workers, low_heap=lean is not None,
                                  small_job=lean is not None and batch_workers == 1
                                  and batch_backfill_eligible(candidates))
                batch_result = dict(index=index, candidate_classes=len(candidates),
                                    workers=batch_workers, low_heap=batch_plan['low_heap'],
                                    small_job=batch_plan['small_job'],
                                    queue=({'kind': 'category-run', 'retained': True,
                                            'reservation': plan['run_reservation']} if isolated
                                           else batch_admission_options(batch_plan, lane)),
                                    status='queued', exit_code=None, elapsed_seconds=0.0)
                total['batches'].append(batch_result)
                (run / 'results.json').write_text(json.dumps(results, indent=2) + '\n')
                slot = admission(batch_plan, lane) if admission else nullcontext(queue_fd)
                with slot as fd:
                    # Edits made while waiting invalidate both the selection and any
                    # previous results; never launch another batch from stale inputs.
                    if tree_state(root) != initial_state:
                        raise ValueError('Working tree changed while waiting for validation admission')
                    if reports.exists():
                        shutil.rmtree(reports)
                    for fork in range(1, max(2, batch_workers) + 1):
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
                        if isolated:
                            fork_cores = max(1, min(ISOLATED_FORK_CORES,
                                                    (plan['run_reservation'][1] - 2) // batch_workers))
                            command += ['-Ptest-concurrent', f'-Dsurefire.forkCount={batch_workers}',
                                        '-Dsurefire.reuseForks=false',
                                        f'-Dsurefire.concurrentJvmOptions=-XX:ActiveProcessorCount={fork_cores}']
                        elif batch_workers == 2 and lean is None:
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
                        options = dict(timeout=max_minutes * 60 - elapsed,
                                       idle_timeout=IDLE_SECONDS, queue_fd=fd)
                        if lean is not None:
                            options['environment'] = lean[1]
                        exit_code = run_logged(command, root, run / f'{lane}.log', temporary, **options)
                    except TimeoutError as error:
                        total['reason'] = str(error)
                        raise
                    finally:
                        duration = time.monotonic() - started
                        batch_result.update(elapsed_seconds=round(duration, 2), exit_code=exit_code,
                                            status='incomplete')
                        elapsed += duration
                        total['elapsed_seconds'] = round(total['elapsed_seconds'] + duration, 2)
                        batch_summary = summarize(reports)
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
        status = 'failed' if failed else 'incomplete' if incomplete else 'passed'
        return int(status != 'passed')
    except BaseException as error:
        stopped = str(error) or type(error).__name__
        raise
    finally:
        if run is not None:
            (run / 'status.json').write_text(json.dumps({'status': status}) + '\n')
            compact_run(run, failed=(status != 'passed' or keep_diagnostics))
            for result in results:
                for skip in result.get('unexplained_skips', [])[:20]:
                    print(f"Unexplained {result['lane']} skip [{skip['kind']}"
                          + (f" {skip['input']}" if skip.get('input') else '') + f"]: {skip['identity']}"
                          + (f" -- {skip['message']}" if skip.get('message') else ''), flush=True)
            print(verdict(status, plan, results, stopped), flush=True)
            if status == 'passed' and clean_passed and not keep_diagnostics:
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
    parser.add_argument('--guards', action='store_true', help='also run guards during focused development (automatic with --base or all)')
    parser.add_argument('--workers', type=int, choices=(1, 2),
                        help='cap ordinary JVM workers (narrow explicit categories: 1; otherwise: automatic)')
    parser.add_argument('--headless-gl', choices=('surfaceless-egl',),
                        help='explicit Linux graphics backend for preparation and every test batch')
    parser.add_argument('--run', action='store_true', help='execute the plan; otherwise print JSON only')
    parser.add_argument('--preflight', action='store_true', help='check Java and guard tools without running tests')
    parser.add_argument('--max-minutes', type=float, default=DEFAULT_MINUTES, help='per-invocation Maven timeout across lanes, excluding queue wait (default: 40 minutes)')
    parser.add_argument('--acknowledge', metavar='RUN_ID', help='delete inspected results without running tests')
    parser.add_argument('--keep-diagnostics', action='store_true', help='explicitly retain bounded diagnostics across runs until acknowledged')
    parser.add_argument('--json', action='store_true', help='print the complete dry-run plan, including every class')
    parser.add_argument('--rom-directory', type=Path,
                        help='also discover verified original ROMs in this directory before the main checkout; never creates links')
    args = parser.parse_args(argv)
    try:
        if not math.isfinite(args.max_minutes) or args.max_minutes <= 0:
            parser.error('--max-minutes must be a positive finite number')
        if args.acknowledge:
            if args.run or args.preflight or args.base or args.category or args.guards or args.list or args.json or args.keep_diagnostics or args.workers is not None or args.rom_directory or args.headless_gl:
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
        plan = make_plan(ROOT, data, args.base, args.category, args.guards, args.workers or 1)
        if args.headless_gl is not None:
            plan['headless_gl'] = args.headless_gl
        if args.rom_directory is not None:
            plan['rom_directory'] = str(args.rom_directory)
        if args.run or args.preflight:
            broad = is_broad(plan)
            single_admission = broad or args.base is not None
            if broad:
                print(f'BROAD smoke selection: {len(plan["tests"])} candidate classes.', flush=True)
            print(f'Invocation timeout: {args.max_minutes:g} minutes, excluding queue wait; '
                  '10 minutes without output. Timeout means incomplete.', flush=True)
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
                inputs = skip_capabilities(skip_policy, os.environ, discovered)
                print(f"Skip policy: {len(skip_policy['rules'])} exact rules; skip inputs "
                      + (','.join(f'{k}={str(v).lower()}' for k, v in sorted(inputs.items())) or '-')
                      + f'; {describe(roms)}')
                print('Tool prerequisites passed; no tests executed. --run repeats this check.')
                return 0
            if single_admission:
                print('One admission covers preparation, isolated ordinary forks and guards.', flush=True)
                workers, reservation = isolated_resources(ROOT, args.workers)
                enter_machine_queue(
                    ROOT, 900, lean=False, reservation=reservation,
                    command=[sys.executable, str(Path(__file__).resolve()),
                             *(sys.argv[1:] if argv is None else argv)],
                    label='OpenGGF smoke validation')
            with worktree_build_slot(ROOT) as tree_fd:
                plan = make_plan(ROOT, data, args.base, args.category, args.guards, args.workers or 1)
                if args.base is None and is_broad(plan) != broad:
                    raise ValueError('Smoke selection size changed while waiting for the worktree; rerun')
                if args.headless_gl is not None:
                    plan['headless_gl'] = args.headless_gl
                if args.rom_directory is not None:
                    plan['rom_directory'] = str(args.rom_directory)
                preflight(ROOT, plan)
                if single_admission:
                    initial_state = tree_state(ROOT)
                    waiting = time.monotonic()
                    with maven_slot(ROOT, tree_fd=tree_fd, estimate=900, exclusive=True,
                                    reservation=reservation, kind='category-run') as fd:
                        if tree_state(ROOT) != initial_state:
                            raise ValueError('Working tree changed while waiting for validation admission')
                        plan.update(workers=workers, run_reservation=reservation,
                                    repository_wait_seconds=round(time.monotonic() - waiting, 2))
                        return run_plan(ROOT, plan, args.max_minutes, args.keep_diagnostics,
                                        queue_fd=fd, tree_fd=tree_fd, rom_directory=args.rom_directory,
                                        skip_policy=skip_policy, clean_passed=True)
                service_credit = ServiceCredit()

                def admission(batch_plan, lane):
                    return maven_slot(ROOT, tree_fd=tree_fd,
                                      estimate=plan_estimate(batch_plan),
                                      **batch_admission_options(batch_plan, lane),
                                      service_credit=service_credit)

                return run_plan(ROOT, plan, args.max_minutes, args.keep_diagnostics,
                                rom_directory=args.rom_directory, admission=admission, tree_fd=tree_fd,
                                skip_policy=skip_policy, clean_passed=True)
        display = plan if args.json else {
            **{k: v for k, v in plan.items() if k not in ('tests', 'reasons')},
            'selected_classes': len(plan['tests']), 'reasons': plan['reasons'][:50],
            'additional_changed_paths': max(0, len(plan['reasons']) - 50)}
        print(json.dumps(display, indent=2) + '\n')
        return 0
    except KeyboardInterrupt:
        print('Category validation interrupted; Maven stopped and temporary output cleaned.', file=sys.stderr)
        return 130
    except (ValueError, OSError, subprocess.CalledProcessError, ET.ParseError) as error:
        print(f'Category validation failed: {error}', file=sys.stderr)
        return 2


if __name__ == '__main__':
    with handle_termination():
        sys.exit(main())
