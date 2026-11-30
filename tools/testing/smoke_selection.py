"""Source-level impact and bounded admission for local change-based smoke."""
from collections import defaultdict
from pathlib import PurePosixPath
import re

WALL_MINUTES = 15
# Allow time for cold compilation, admission and diagnostics. Do not assume
# perfect two-fork balance: a long test can occupy one fork for the whole batch.
SETUP_SECONDS = 240
GUARD_SECONDS = 195
BATCH_SECONDS = 14
CLASS_SECONDS = 4
DISC_CLASS_SECONDS = 10
IDENTIFIER = re.compile(r'[A-Za-z_$][\w$]*')
JAVA_TRIVIA = re.compile(r'//[^\n]*|/\*.*?\*/|""".*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'',
                         re.DOTALL)
DECLARATION = re.compile(r'\b(?:class|interface|enum|record)\s+([A-Z_$][\w$]*)')
DISC_INPUTS = {'soniccd_disc', 'soniccd_media', 'soniccd_native'}


def is_documentation_path(path):
    """Identify paths eligible for prose-only checks when no source reads them."""
    return (path.endswith(('.md', '.rst', '.adoc'))
            and ('/' not in path or path.startswith(('docs/', '.agents/skills/', '.claude/skills/'))
                 or (path.startswith('tools/') and path.endswith('/README.md'))))


def resource_references(path, documentation):
    file = PurePosixPath(path)
    references = {path, file.name}
    # Readers often walk a directory, use a glob, or assemble a path from
    # a directory literal followed by the filename.
    if documentation:
        for parent in file.parents:
            if len(parent.parts) > 1:
                references.update((f'"{parent}"', f'"{parent}/"', f'"{parent}/*'))
    return references


def source_impact(root, paths, test_roots, inventory, is_guard=None):
    """Rank changed tests, direct references, then tests of one-hop dependents.

    Resolve by identifier so same-package, wildcard-import, nested-type and
    fully qualified references all work. Name collisions deliberately overselect.
    Use source filenames for deleted/moved types and literal paths for resources.
    Return per-class ranks plus paths needing a broad or globally shared plan.
    """
    source_roots = [root / 'src/main/java', *test_roots]
    source_roots += [source.parent.parent / 'main/java' for source in test_roots
                     if source.parent.name == 'test']
    source_roots = sorted(set(source_roots))
    if not paths:
        return {}, [], [], []
    candidates = {}
    test_paths = {}
    guard_paths = set()
    sources = {}
    registrations = set()
    for source in test_roots:
        manifest = source.parent / 'resources/META-INF/services/org.junit.jupiter.api.extension.Extension'
        if not manifest.is_file():
            continue
        for line in manifest.read_text(encoding='utf-8').splitlines():
            provider = line.partition('#')[0].strip()
            if provider:
                registrations.add(provider.replace('.', '/') + '.java')
    for source in source_roots:
        for file in source.rglob('*.java'):
            content = file.read_text(encoding='utf-8')
            candidate = file.relative_to(source).as_posix() if source in test_roots else None
            if candidate in inventory:
                candidates[file] = candidate
            if candidate is not None:
                test_paths[file] = candidate
            sources[file] = content

    shared = set()
    unmapped = set()
    ranks = {}
    seeds = {}
    resources = {}
    for path in paths:
        file = root / path
        test_path = next((file.relative_to(source).as_posix() for source in test_roots
                          if file.is_relative_to(source)), None)
        if file.name == 'junit-platform.properties' or '/META-INF/services/' in path:
            shared.add(path)
        elif test_path in registrations:
            shared.add(path)
            if test_path in inventory:
                ranks[test_path] = 0
        elif file.suffix == '.java' and any(file.is_relative_to(source) for source in source_roots):
            content = JAVA_TRIVIA.sub(' ', sources.get(file, ''))
            seeds[path] = {file.stem, *DECLARATION.findall(content)}
        elif is_documentation_path(path) or '/resources/' in path or path.startswith('assets/'):
            resources[path] = is_documentation_path(path)
        else:
            unmapped.add(path)

    def add_tests(files, rank):
        for file in files & candidates.keys():
            candidate = candidates[file]
            ranks[candidate] = min(rank, ranks.get(candidate, rank))

    if seeds or resources:
        names = {file.stem for file in sources}.union(*seeds.values())
        users = defaultdict(set)
        for file, content in sources.items():
            identifiers = set(IDENTIFIER.findall(JAVA_TRIVIA.sub(' ', content)))
            for name in identifiers & names:
                users[name].add(file)

        for path in sorted(seeds.keys() | resources.keys()):
            changed = root / path
            if path in seeds:
                direct = set().union(*(users[name] for name in seeds[path])) - {changed}
            else:
                documentation = resources[path]
                references = resource_references(path, documentation)
                direct = {file for file, content in sources.items()
                          if any(reference in content for reference in references)}
                if documentation and not direct:
                    continue

            add_tests({changed}, 0)
            add_tests(direct, 1)
            # Test helpers and base classes can be shared through multiple layers
            # of test infrastructure. Production sources keep the one-hop scope.
            test_change = any(changed.is_relative_to(source) for source in test_roots)
            dependents = set().union(*(users[file.stem] for file in direct))
            if test_change:
                seen = {changed, *direct}
                pending = dependents - seen
                while pending:
                    file = pending.pop()
                    if any(file.is_relative_to(source) for source in test_roots):
                        pending.update(users[file.stem] - seen - {file})
                    seen.add(file)
                    dependents.add(file)
            add_tests(dependents, 2)
            readers = {changed} | direct | dependents
            guard_read = path in resources and is_guard and any(
                is_guard(test_paths[file]) for file in readers & test_paths.keys())
            if guard_read:
                guard_paths.add(path)
            if not guard_read and not readers & candidates.keys():
                unmapped.add(path)
    return ranks, sorted(unmapped), sorted(shared), sorted(guard_paths)


CARTRIDGE_PROPERTIES = {
    'SONIC_1': 'sonic1.rom.path',
    'SONIC_2': 'sonic2.rom.path',
    'SONIC_3K': 's3k.rom.path',
}
ROM_ANNOTATION = re.compile(r'@(?:[\w.]+\.)?RequiresRom\s*\(\s*(?:[\w.]+\.)?(SONIC_1|SONIC_2|SONIC_3K)\b')
ROM_LOOKUPS = {
    'ensureSonic1RomAvailable': 'sonic1.rom.path',
    'ensureSonic2RomAvailable': 'sonic2.rom.path',
    'ensureSonic3kRomAvailable': 's3k.rom.path',
    'ensureRomAvailable': 'sonic2.rom.path',
}
ROM_LOOKUP = re.compile(r'\b(' + '|'.join(ROM_LOOKUPS) + r')\s*\(')
PARENT_TYPE = re.compile(r'\bextends\s+(?:[\w.]+\.)?([A-Z_$][\w$]*)')


def cartridge_requirements(test_roots, candidates):
    """Inventory known cartridge gates, including methods, nested tests and inherited fixtures."""
    requirements = defaultdict(set)
    subclasses = defaultdict(set)
    classes = {}
    for root in test_roots:
        for file in root.rglob('*.java'):
            path = file.relative_to(root).as_posix()
            classes[path] = file.stem
            code = JAVA_TRIVIA.sub(' ', file.read_text(encoding='utf-8'))
            properties = {CARTRIDGE_PROPERTIES[game] for game in ROM_ANNOTATION.findall(code)}
            if file.stem != 'RomTestUtils':
                properties.update(ROM_LOOKUPS[lookup] for lookup in ROM_LOOKUP.findall(code))
            requirements[file.stem].update(properties)
            for parent in PARENT_TYPE.findall(code):
                subclasses[parent].add(file.stem)
    pending = [name for name, properties in requirements.items() if properties]
    while pending:
        parent = pending.pop()
        for child in subclasses[parent]:
            added = requirements[parent] - requirements[child]
            if added:
                requirements[child].update(added)
                pending.append(child)
    return {path: sorted(requirements[classes[path]]) for path in sorted(candidates & classes.keys())
            if requirements[classes[path]]}


def disc_candidates(skip_policy, inventory):
    """Use exact skip-policy identities, including mixed classes and nested tests."""
    return {rule['match'].split('#', 1)[0].split('$', 1)[0].replace('.', '/') + '.java'
            for rule in skip_policy['rules'] if rule['allowed_when_absent'] in DISC_INPUTS} & inventory


def budget(ranks, disc, seconds, guards, batch_size, costs=None, *,
           disc_available=True, fallback_groups=None):
    available = max(0, seconds - SETUP_SECONDS - guards * GUARD_SECONDS)
    # Reserve per-invocation overhead for both heap pools, even if one is empty.
    chosen = []
    estimated_work = 0
    costs = costs or {}
    fallback_order = {}
    group_sizes = defaultdict(int)
    for test, group in sorted((fallback_groups or {}).items()):
        if ranks[test] == 3:
            fallback_order[test] = group_sizes[group]
            group_sizes[group] += 1

    def priority(test):
        disc_first = disc_available and test in disc and test not in fallback_order
        return ranks[test], not disc_first, fallback_order.get(test, 0), test

    for test in sorted(ranks, key=priority):
        count = len(chosen) + 1
        cost = costs.get(test, DISC_CLASS_SECONDS if test in disc else CLASS_SECONDS)
        estimated = estimated_work + cost + BATCH_SECONDS * ((count - 1) // batch_size + 2)
        if estimated <= available:
            chosen.append(test)
            estimated_work += cost
    return chosen, sorted(set(ranks) - set(chosen))
