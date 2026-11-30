"""Source-level impact and bounded admission for local change-based smoke."""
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


def source_impact(root, paths, test_roots, inventory):
    """Rank changed tests, direct references, then tests of one-hop dependents.

    Resolve by identifier so same-package, wildcard-import, nested-type and
    fully qualified references all work. Name collisions deliberately overselect.
    Use source filenames for deleted/moved types and literal paths for resources.
    """
    source_roots = [root / 'src/main/java', *test_roots]
    source_roots += [source.parent.parent / 'main/java' for source in test_roots
                     if source.parent.name == 'test']
    source_roots = sorted(set(source_roots))
    direct = set()
    resources = {}
    seeds = set()
    ranks = {}
    sources = {}
    for path in paths:
        file = root / path
        if file.suffix == '.java' and any(file.is_relative_to(source) for source in source_roots):
            seeds.add(file.stem)
            direct.add(file)
            if file.is_file():
                seeds.update(DECLARATION.findall(JAVA_TRIVIA.sub(' ', file.read_text(encoding='utf-8'))))
        elif '/resources/' in path or path.startswith('assets/'):
            resources[path] = file.name

    if not seeds and not resources:
        return ranks
    references = set()
    for source in source_roots:
        for file in source.rglob('*.java'):
            content = file.read_text(encoding='utf-8')
            candidate = file.relative_to(source).as_posix() if source in test_roots else None
            sources[file] = (candidate, set(IDENTIFIER.findall(JAVA_TRIVIA.sub(' ', content))))
            if file in direct:
                if candidate in inventory:
                    ranks[candidate] = 0
            elif resources and any(name in content for name in resources.values()):
                if candidate in inventory:
                    ranks[candidate] = 1
                else:
                    seeds.add(file.stem)
    for file, (candidate, identifiers) in sources.items():
        if file in direct or not identifiers.intersection(seeds):
            continue
        if candidate in inventory:
            ranks.setdefault(candidate, 1)
        references.add(file.stem)
    for file, (candidate, identifiers) in sources.items():
        if candidate in inventory and candidate not in ranks and identifiers.intersection(references):
            ranks[candidate] = 2
    return ranks


def disc_candidates(skip_policy, inventory):
    """Use exact skip-policy identities, including mixed classes and nested tests."""
    return {rule['match'].split('#', 1)[0].split('$', 1)[0].replace('.', '/') + '.java'
            for rule in skip_policy['rules'] if rule['allowed_when_absent'] in DISC_INPUTS} & inventory


def budget(ranks, disc, seconds, guards, batch_size, costs=None):
    available = max(0, seconds - SETUP_SECONDS - guards * GUARD_SECONDS)
    # Reserve per-invocation overhead for both heap pools, even if one is empty.
    chosen = []
    estimated_work = 0
    costs = costs or {}
    for test in sorted(ranks, key=lambda test: (ranks[test], test not in disc, test)):
        count = len(chosen) + 1
        cost = costs.get(test, DISC_CLASS_SECONDS if test in disc else CLASS_SECONDS)
        estimated = estimated_work + cost + BATCH_SECONDS * ((count - 1) // batch_size + 2)
        if estimated <= available:
            chosen.append(test)
            estimated_work += cost
    return chosen, sorted(set(ranks) - set(chosen))
