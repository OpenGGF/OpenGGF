#!/usr/bin/env python3
"""Offline ARB contribution tools. Java CatalogTool alone validates ICU grammar."""
from __future__ import annotations

import argparse
from collections import Counter
from dataclasses import dataclass, field
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

REPO_ROOT = Path(__file__).resolve().parents[2]
DEFAULT_ROOT = REPO_ROOT / 'src/main/resources/i18n'
# Example mods ship the same catalog layout; default check/warn-gaps runs cover them too.
# Mod catalogs: every examples/* project plus each project pom.xml bundles (openggf.bundled.mods).
MOD_CATALOG = 'src/main/resources/i18n'
BUNDLED_MODS = re.compile(r'<openggf\.bundled\.mods>(.*?)</openggf\.bundled\.mods>', re.S)
MESSAGE_ID = re.compile(r'[A-Za-z][A-Za-z0-9_.-]*\Z')
HASH = re.compile(r'[0-9a-f]{64}\Z')
ORIGINS = {'human', 'claude-haiku-5-5', 'claude-opus-5-5', 'claude-opus-5-6', 'openai-codex-gpt-6', 'gemini-4-neon'}
PLACEHOLDER_TYPES = {'String', 'string', 'int', 'long', 'double', 'num', 'number', 'Number'}


class CatalogError(ValueError):
    pass


def canonical_tag(value: str) -> str:
    """Structural language/script/region/variant tags; ICU owns locale negotiation."""
    parts = value.strip().split('-')
    if not parts or not re.fullmatch(r'[A-Za-z]{2,8}', parts[0]) or parts[0].lower() == 'und':
        raise CatalogError(f'Invalid language tag: {value!r}')
    language = parts.pop(0).lower()
    # Locale.Builder canonicalizes these legacy ISO spellings, independent of catalogs.
    language = {'iw': 'he', 'ji': 'yi', 'in': 'id'}.get(language, language)
    if len(language) <= 3:
        extlangs = []
        while parts and len(extlangs) < 3 and re.fullmatch(r'[A-Za-z]{3}', parts[0]):
            extlangs.append(parts.pop(0).lower())
        if extlangs:
            language = extlangs[0]
    result = [language]
    if parts and re.fullmatch(r'[A-Za-z]{4}', parts[0]):
        result.append(parts.pop(0).title())
    if parts and re.fullmatch(r'[A-Za-z]{2}|[0-9]{3}', parts[0]):
        result.append(parts.pop(0).upper())
    variants = set()
    for part in parts:
        if not re.fullmatch(r'[A-Za-z0-9]{5,8}|[0-9][A-Za-z0-9]{3}', part) or part.lower() in variants:
            raise CatalogError(f'Invalid or unsupported language tag: {value!r}; use language/script/region/variant subtags')
        variants.add(part.lower())
        result.append(part)
    return '-'.join(result)


def _pairs(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise CatalogError(f'Duplicate JSON key: {key}')
        result[key] = value
    return result


def _reject_constant(value):
    raise CatalogError(f'Invalid JSON constant: {value}')


def _unicode(value):
    if isinstance(value, str):
        value.encode('utf-8', errors='strict')
    elif isinstance(value, dict):
        for key, item in value.items():
            _unicode(key)
            _unicode(item)
    elif isinstance(value, list):
        for item in value:
            _unicode(item)


def read_json(path: Path) -> dict:
    try:
        value = json.loads(path.read_bytes().decode('utf-8', errors='strict'),
                           object_pairs_hook=_pairs, parse_constant=_reject_constant)
        if not isinstance(value, dict):
            raise CatalogError('Catalog must be a JSON object')
        _unicode(value)
        return value
    except (OSError, UnicodeError, json.JSONDecodeError, CatalogError) as error:
        raise CatalogError(f'{path}: {error}') from error


def text_hash(pattern: str) -> str:
    return hashlib.sha256(pattern.encode('utf-8')).hexdigest()


def source_fingerprint(pattern: str, metadata: dict) -> str:
    contracts = sorted(name + ':' + item.get('type', 'String')
                       for name, item in metadata.get('placeholders', {}).items())
    return text_hash(pattern + '\n' + metadata.get('description', '') + '\n' + '\n'.join(contracts))


def _string(value, where, *, nonempty=False):
    if not isinstance(value, str) or (nonempty and not value.strip()):
        raise CatalogError(f'{where}: expected {"nonempty " if nonempty else ""}string')


def validate_document(path: Path, document: dict, *, source: bool):
    for key, value in document.items():
        where = f'{path}: {key}'
        if key.startswith('@@'):
            if key not in {'@@locale', '@@name', '@@quality', '@@parents', '@@description'}:
                raise CatalogError(f'{where}: unknown catalog metadata')
            if key == '@@parents':
                if not isinstance(value, list) or any(not isinstance(tag, str) for tag in value):
                    raise CatalogError(f'{where}: expected language-tag array')
                parents = [canonical_tag(tag) for tag in value]
                if parents != value or len(set(parents)) != len(parents):
                    raise CatalogError(f'{where}: expected unique canonical tags')
            else:
                _string(value, where, nonempty=True)
            continue
        if key.startswith('@'):
            message = key[1:]
            if message not in document or not MESSAGE_ID.fullmatch(message):
                raise CatalogError(f'{where}: metadata has no matching message')
            if not isinstance(value, dict):
                raise CatalogError(f'{where}: expected metadata object')
            if 'description' in value:
                _string(value['description'], where + '.description')
            if 'placeholders' in value:
                if not isinstance(value['placeholders'], dict):
                    raise CatalogError(f'{where}.placeholders: expected object')
                for name, item in value['placeholders'].items():
                    if not MESSAGE_ID.fullmatch(name) or not isinstance(item, dict):
                        raise CatalogError(f'{where}.placeholders: invalid placeholder {name}')
                    kind = item.get('type', 'String')
                    if not isinstance(kind, str) or kind not in PLACEHOLDER_TYPES:
                        raise CatalogError(f'{where}.placeholders.{name}: unsupported type')
            stamp = value.get('x-openggf', {})
            if not isinstance(stamp, dict):
                raise CatalogError(f'{where}.x-openggf: expected object')
            if source:
                if 'critical' in stamp and not isinstance(stamp['critical'], bool):
                    raise CatalogError(f'{where}: critical must be boolean')
            else:
                for name in ('sourceHash', 'translationHash'):
                    if name in stamp and (not isinstance(stamp[name], str) or not HASH.fullmatch(stamp[name])):
                        raise CatalogError(f'{where}: {name} must be lowercase SHA-256')
                if 'origin' in stamp and (not isinstance(stamp['origin'], str) or stamp['origin'] not in ORIGINS):
                    raise CatalogError(f'{where}: origin must be one of {sorted(ORIGINS)}')
                if 'reviewed' in stamp and not isinstance(stamp['reviewed'], bool):
                    raise CatalogError(f'{where}: reviewed must be boolean')
                if 'reviewer' in stamp:
                    _string(stamp['reviewer'], where + '.reviewer', nonempty=True)
            continue
        if not MESSAGE_ID.fullmatch(key):
            raise CatalogError(f'{where}: invalid message ID')
        _string(value, where)
    if document.get('@@locale') != 'en' and source:
        raise CatalogError(f'{path}: source @@locale must be en')
    if not source:
        for name in ('@@locale', '@@name', '@@quality'):
            _string(document.get(name), f'{path}: {name}', nonempty=True)
        if '\n' in document['@@name'] or '\r' in document['@@name']:
            raise CatalogError(f'{path}: @@name must fit one line')
        tag = canonical_tag(document['@@locale'])
        if tag == 'en' or tag != document['@@locale'] or path.name != tag + '.arb':
            raise CatalogError(f'{path}: canonical @@locale must match filename; English belongs in source/')


@dataclass(frozen=True)
class Source:
    pattern: str
    metadata: dict
    fingerprint: str


def load_source(root: Path) -> dict[str, Source]:
    messages = {}
    for path in sorted((root / 'source').rglob('*.arb')):
        document = read_json(path)
        validate_document(path, document, source=True)
        for message, pattern in document.items():
            if message.startswith('@'):
                continue
            if message in messages:
                raise CatalogError(f'{path}: duplicate source message {message}')
            metadata = document.get('@' + message, {})
            messages[message] = Source(pattern, metadata, source_fingerprint(pattern, metadata))
    if not messages:
        raise CatalogError(f'{root}: no English source messages')
    return messages


@dataclass
class Report:
    tag: str
    quality: str
    total: int
    usable: int = 0
    missing: int = 0
    stale: int = 0
    identical: int = 0
    unreviewed_critical: int = 0
    reviewed: int = 0
    review_invalidated: int = 0
    origins: Counter = field(default_factory=Counter)
    details: list[str] = field(default_factory=list)


def _target(path: Path, source: dict[str, Source]) -> dict:
    document = read_json(path)
    validate_document(path, document, source=False)
    for message in document:
        if not message.startswith('@') and message not in source:
            raise CatalogError(f'{path}: unknown message {message}')
    return document


def _report(path: Path, document: dict, source: dict[str, Source]) -> Report:
    report = Report(document['@@locale'], document['@@quality'], len(source))
    for message, original in source.items():
        pattern = document.get(message, '')
        stamp = document.get('@' + message, {}).get('x-openggf', {})
        if not pattern:
            state = 'missing'
        else:
            if 'origin' not in stamp:
                raise CatalogError(f'{path}: {message}: missing origin; stamp with an explicit --origin')
            report.origins[stamp['origin']] += 1
            current = stamp.get('sourceHash') == original.fingerprint
            reviewed = (stamp.get('reviewed') is True and current
                        and stamp.get('translationHash') == text_hash(pattern))
            if stamp.get('reviewed') is True and not reviewed:
                report.review_invalidated += 1
            if not current:
                state = 'stale'
            elif pattern == original.pattern:
                state = 'identical'
            elif original.metadata.get('x-openggf', {}).get('critical', False) and not reviewed:
                state = 'unreviewed_critical'
            else:
                state = 'usable'
                if reviewed:
                    report.reviewed += 1
        setattr(report, state, getattr(report, state) + 1)
        if state != 'usable':
            report.details.append(f'{message}: {state.replace("_", " ")}')
    return report


def _load_locale_documents(root: Path, source: dict[str, Source]) -> dict[str, tuple[Path, dict]]:
    documents = {}
    for path in sorted((root / 'locales').rglob('*.arb')):
        if path.parent != root / 'locales':
            raise CatalogError(f'{path}: locale catalogs must be directly inside locales/')
        document = _target(path, source)
        documents[document['@@locale']] = (path, document)
    def parents(tag, seen):
        if tag == 'en':
            return
        if tag in seen:
            raise CatalogError(f'Locale fallback cycle: {" -> ".join([*seen, tag])}')
        if tag not in documents:
            raise CatalogError(f'Missing fallback locale: {tag}')
        for parent in documents[tag][1].get('@@parents', []):
            if parent != 'en' and parent.split('-')[0] != tag.split('-')[0]:
                raise CatalogError(f'Fallback crosses languages: {tag} -> {parent}')
            parents(parent, [*seen, tag])
    for tag in documents:
        parents(tag, [])
    return documents


def _effective_document(tag: str, documents: dict[str, tuple[Path, dict]]) -> dict:
    """Merge @@parents fallback entries under this locale so regional deltas report true gaps."""
    chain = []
    seen = set()
    def walk(current):
        if current == 'en' or current in seen or current not in documents:
            return
        seen.add(current)
        _, doc = documents[current]
        for parent in doc.get('@@parents', []):
            walk(parent)
        chain.append(doc)
    walk(tag)
    merged = {}
    for doc in chain:
        for key, value in doc.items():
            if key.startswith('@@'):
                continue
            if key.startswith('@'):
                base_id = key[1:]
                if doc.get(base_id):
                    merged[key] = value
            elif value:
                merged[key] = value
    own = documents[tag][1]
    merged['@@locale'] = own['@@locale']
    merged['@@quality'] = own['@@quality']
    if '@@parents' in own:
        merged['@@parents'] = own['@@parents']
    return merged


def inspect(root: Path) -> tuple[dict[str, Source], dict[str, Report]]:
    source = load_source(root)
    documents = _load_locale_documents(root, source)
    return source, {tag: _report(path, document, source) for tag, (path, document) in documents.items()}


def inspect_effective(root: Path) -> tuple[dict[str, Source], dict[str, Report]]:
    """Inspect every locale after applying declared @@parents fallback chains."""
    source = load_source(root)
    documents = _load_locale_documents(root, source)
    return source, {
        tag: _report(path, _effective_document(tag, documents), source)
        for tag, (path, _) in documents.items()
    }


def changed_source_ids(root: Path, base_ref: str) -> set[str]:
    """English source IDs added or modified relative to base_ref (empty if unavailable)."""
    current = load_source(root)
    try:
        rel_source = root.resolve().relative_to(REPO_ROOT.resolve()) / 'source'
    except ValueError:
        return set()
    listed = subprocess.run(
        ['git', 'ls-tree', '-r', '--name-only', base_ref, '--', rel_source.as_posix()],
        cwd=REPO_ROOT, capture_output=True, text=True, check=False)
    if listed.returncode != 0:
        return set()
    baseline: dict[str, str] = {}
    for rel_path in listed.stdout.splitlines():
        if not rel_path.endswith('.arb'):
            continue
        blob = subprocess.run(
            ['git', 'show', f'{base_ref}:{rel_path}'],
            cwd=REPO_ROOT, capture_output=True, text=True, check=False)
        if blob.returncode != 0:
            continue
        try:
            doc = json.loads(blob.stdout)
        except json.JSONDecodeError:
            continue
        for msg, pattern in doc.items():
            if not msg.startswith('@') and isinstance(pattern, str):
                baseline[msg] = source_fingerprint(pattern, doc.get('@' + msg, {}))
    return {msg for msg, src in current.items() if baseline.get(msg) != src.fingerprint}


def warn_gaps(root: Path, *, base_ref: str | None = None, ci_annotations: bool = False,
              details: bool = False, expected: frozenset[str] = frozenset()) -> int:
    """Validate catalogs (fail on structural errors) and emit non-blocking translation gap warnings.

    expected names the languages this catalog should ship. A language with no file at all has no
    report below, so without this a completely untranslated mod would print no warning.
    """
    source, reports = inspect_effective(root)
    changed = changed_source_ids(root, base_ref) if base_ref else set()
    print(f'i18n translation gap check: {len(source)} English source messages across {len(reports)} locales.')
    absent = sorted(expected - reports.keys())
    if absent:
        msg = (f'{catalog_name(root)} has no translation file for {len(absent)} of {len(expected)} languages: '
               + ', '.join(absent))
        print(f'::warning title=Untranslated catalog::{msg}' if ci_annotations else f'WARNING: {msg}')
    locales_with_gaps = []
    for report in reports.values():
        gaps = report.missing + report.stale + report.unreviewed_critical
        pct = (100.0 * report.usable / report.total) if report.total else 100.0
        print(f'  {report.tag:8s}: {report.usable:4d}/{report.total} ({pct:5.1f}%) usable | '
              f'missing={report.missing} stale={report.stale} identical={report.identical} '
              f'unreviewed_critical={report.unreviewed_critical}')
        if gaps > 0:
            locales_with_gaps.append((report, gaps))
        if details and report.details:
            for item in report.details[:20]:
                print('    - ' + item)
            if len(report.details) > 20:
                print(f'    ... +{len(report.details) - 20} more')
    if locales_with_gaps:
        summary = ', '.join(f'{r.tag}(-{r.missing}m/{r.stale}s/{r.unreviewed_critical}c)'
                            for r, _ in locales_with_gaps)
        msg = f'Translation gaps in {len(locales_with_gaps)}/{len(reports)} locales: {summary}'
        print(f'::warning title=Translation gaps::{msg}' if ci_annotations else f'WARNING: {msg}')
    if changed:
        per_key_gaps = []
        for report in reports.values():
            detail_map = {entry.split(': ', 1)[0]: entry.split(': ', 1)[1] for entry in report.details}
            for msg_id in sorted(changed):
                if msg_id in detail_map:
                    per_key_gaps.append((msg_id, report.tag, detail_map[msg_id]))
        if per_key_gaps:
            touched_keys = sorted({k for k, _, _ in per_key_gaps})
            preview = ', '.join(touched_keys[:10]) + (f' (+{len(touched_keys) - 10} more)' if len(touched_keys) > 10 else '')
            note = (f'{len(touched_keys)} English key(s) changed since {base_ref} have translation gaps '
                    f'({len(per_key_gaps)} locale entries): {preview}')
            print(f'::warning title=New/changed untranslated keys::{note}' if ci_annotations else f'WARNING: {note}')
    return 0


def catalog_name(root: Path) -> str:
    """The project that owns a catalog root, such as examples/tractor-factor."""
    path = root.resolve()
    if path.as_posix().endswith('/' + MOD_CATALOG):
        path = path.parents[len(Path(MOD_CATALOG).parts) - 1]
    if path == REPO_ROOT:
        return 'OpenGGF'
    return path.relative_to(REPO_ROOT).as_posix() if path.is_relative_to(REPO_ROOT) else str(path)


def write_json(path: Path, document: dict):
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = None
    try:
        with tempfile.NamedTemporaryFile(mode='w', encoding='utf-8', dir=path.parent,
                                         prefix=path.name + '.', suffix='.tmp', delete=False) as handle:
            temporary = Path(handle.name)
            json.dump(document, handle, ensure_ascii=False, indent=2)
            handle.write('\n')
        os.replace(temporary, path)
    finally:
        if temporary is not None:
            temporary.unlink(missing_ok=True)


def initialize(root: Path, tag: str, name: str):
    tag = canonical_tag(tag)
    if tag == 'en':
        raise CatalogError('English source messages belong in source/')
    _string(name, '--name', nonempty=True)
    if '\n' in name or '\r' in name:
        raise CatalogError('--name must fit one line')
    path = root / 'locales' / (tag + '.arb')
    if path.exists():
        raise CatalogError(f'{path}: already exists; no file changed')
    document = {'@@locale': tag, '@@name': name.strip(), '@@quality': 'community draft'}
    for message, original in sorted(load_source(root).items()):
        document[message] = ''
        document['@' + message] = {'x-openggf': {
            'sourceHash': original.fingerprint, 'origin': 'human', 'reviewed': False}}
    write_json(path, document)
    print(f'Created {path}; translate empty messages. No Java, ROM or registry change is needed.')


def stamp(root: Path, tag: str, ids, *, reviewer=None, origin=None):
    source = load_source(root)
    path = root / 'locales' / (canonical_tag(tag) + '.arb')
    document = _target(path, source)
    selected = ids if ids is not None else [message for message in source
                                         if message in document and (reviewer is None or document[message])]
    if reviewer is not None:
        _string(reviewer, '--reviewer', nonempty=True)
    for message in selected:
        if message not in source:
            raise CatalogError(f'Unknown source message: {message}')
        pattern = document.setdefault(message, '')
        metadata = document.setdefault('@' + message, {})
        provenance = metadata.setdefault('x-openggf', {})
        existing = provenance.get('origin')
        if origin is not None and existing is not None and origin != existing:
            raise CatalogError(f'{message}: preserve its existing {existing} origin; review does not replace provenance')
        if existing is None and origin is None:
            raise CatalogError(f'{message}: choose an explicit --origin from {sorted(ORIGINS)}')
        provenance['origin'] = existing or origin
        provenance['sourceHash'] = source[message].fingerprint
        provenance['reviewed'] = reviewer is not None
        provenance.pop('translationHash', None)
        provenance.pop('reviewer', None)
        if reviewer is not None:
            if not pattern:
                raise CatalogError(f'{message}: cannot review an empty translation')
            provenance['translationHash'] = text_hash(pattern)
            provenance['reviewer'] = reviewer.strip()
    write_json(path, document)
    print(f'{path}: {len(selected)} message(s) {"reviewed" if reviewer is not None else "stamped; previous review invalidated"}.')


def show(source, reports, tag=None, details=False):
    print(f'English source: {len(source)} messages. Coverage excludes missing, stale and English-identical entries.')
    if tag is not None:
        tag = canonical_tag(tag)
        if tag not in reports:
            raise CatalogError(f'No locale catalog: {tag}')
        reports = {tag: reports[tag]}
    for report in reports.values():
        print(f'{report.tag}: {report.usable}/{report.total} current translated; {report.missing} missing, '
              f'{report.stale} stale, {report.identical} English-identical, '
              f'{report.unreviewed_critical} critical awaiting review; {report.reviewed} reviewed, '
              f'{report.review_invalidated} invalidated reviews; quality={report.quality}; '
              f'origins={dict(report.origins)}')
        if details:
            for item in report.details:
                print('  ' + item)


def runtime_check(roots: list[Path]) -> int:
    # Keep Maven admission/build isolation centralized. No shell, credentials or online translator.
    arguments = ' '.join('"' + str(root.resolve()).replace('"', '\\"') + '"' for root in roots)
    command = [sys.executable, str(REPO_ROOT / 'tools/testing/maven_queue.py'), '-Dmse=off',
               'compile', 'exec:java', '-Dexec.mainClass=com.openggf.i18n.CatalogTool',
               '-Dexec.args=' + arguments]
    return subprocess.run(command, cwd=REPO_ROOT, check=False).returncode


def mod_roots() -> list[Path]:
    """Every first-party mod catalog root with an English source tree."""
    projects = set(REPO_ROOT.glob('examples/*'))
    pom = REPO_ROOT / 'pom.xml'
    if pom.is_file():
        for listed in BUNDLED_MODS.findall(pom.read_text(encoding='utf-8')):
            projects.update(REPO_ROOT / name.strip() for name in listed.split(',') if name.strip())
    return sorted(project / MOD_CATALOG for project in projects if (project / MOD_CATALOG / 'source').is_dir())


def run_command(args, root: Path, expected: frozenset[str]) -> int:
    if args.command == 'init':
        initialize(root, args.tag, args.name)
    elif args.command in ('stamp', 'review'):
        stamp(root, args.tag, args.ids, reviewer=getattr(args, 'reviewer', None), origin=getattr(args, 'origin', None))
    elif args.command == 'warn-gaps':
        return warn_gaps(root, base_ref=args.base, ci_annotations=args.ci_annotations, details=args.details,
                         expected=expected)
    else:
        source, reports = inspect(root)
        show(source, reports, getattr(args, 'tag', None), args.details)
        if args.command == 'check':
            print('Quick checks passed. ICU syntax, argument equivalence and locale plural rules require --runtime.', flush=True)
    return 0


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root', type=Path, default=None,
                        help='i18n resource directory (default: the host catalog; check and warn-gaps '
                             'then also cover every examples/* mod and every mod pom.xml bundles)')
    commands = parser.add_subparsers(dest='command', required=True)
    for name in ('init', 'check', 'status', 'stamp', 'review', 'warn-gaps'):
        command = commands.add_parser(name)
        command.add_argument('--root', type=Path, default=argparse.SUPPRESS)
        if name in ('init', 'stamp', 'review'):
            command.add_argument('tag')
        elif name == 'status':
            command.add_argument('tag', nargs='?')
        if name == 'init':
            command.add_argument('--name', required=True, help='language endonym')
        if name in ('check', 'status', 'warn-gaps'):
            command.add_argument('--details', action='store_true', help='show missing/stale IDs')
        if name == 'check':
            command.add_argument('--runtime', action='store_true', help='compile and run the queued authoritative Java/ICU checker')
        if name == 'warn-gaps':
            command.add_argument('--base', default=None, help='git ref to highlight newly added/changed untranslated English keys')
            command.add_argument('--ci-annotations', action='store_true', help='emit ::warning:: CI annotations for gaps')
        if name in ('stamp', 'review'):
            command.add_argument('--ids', nargs='+', help='selected message IDs; default is all existing entries')
        if name == 'stamp':
            command.add_argument('--origin', choices=sorted(ORIGINS), help='required only when importing entries without provenance')
        if name == 'review':
            command.add_argument('--reviewer', required=True, help='who checked the exact translation against current source: a person, or a model '
                                      'panel named as one together with who accepted its result')
    args = parser.parse_args(argv)
    roots = [args.root.resolve()] if args.root is not None else [DEFAULT_ROOT.resolve()]
    if args.root is None and args.command in ('check', 'warn-gaps'):
        roots += [root.resolve() for root in mod_roots()]
    # First-party mods ship in the same languages as the host.
    expected = frozenset(path.stem for path in (roots[0] / 'locales').glob('*.arb')) if len(roots) > 1 else frozenset()
    result = 0
    sound = []
    for root in roots:
        if len(roots) > 1:
            print(f'== {root}', flush=True)
        try:
            result = max(result, run_command(args, root, expected))
            sound.append(root)
        except (CatalogError, OSError) as error:
            print(f'Catalog error: {error}', file=sys.stderr)
            result = 2
    if args.command == 'check' and args.runtime and sound:
        result = max(result, runtime_check(sound))
    return result


if __name__ == '__main__':
    raise SystemExit(main())
