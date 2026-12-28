#!/usr/bin/env python3
"""Check and carry disassembly line-number citations in OpenGGF sources.

Purpose: engine comments, tests and Markdown cite the disassembly submodules by
line number (``s2.asm:76942-76956``, ``sonic3k.asm lines 60377-60427``,
``_incObj/18 Platforms.asm:54-67``, or a bare ``:199033-199037`` that inherits
the last explicit file named in the same source file). Those numbers drift when
a disassembly gains comments or labels. This tool:

* ``check``  verifies every citation against one disassembly revision (default:
  the superproject's pinned gitlink): the file must exist, the lines must exist,
  and when a disassembly label is named just before the citation, that label
  must sit in or just before the cited range.
* ``repair`` searches local history, newest first, for an ``ok`` labelled citation
  and carries its unchanged range to the pin with the same diff mapping. Changed
  ranges and citations without historical evidence are reported and left alone.
* ``check-staged`` rejects per-file increases in stale/out-of-range citations in
  the index versus HEAD (the pre-commit guard); unavailable references warn.
* ``remap``  carries citations from revision A to revision B of one submodule
  through the line mapping of ``git diff A B``. Citations touching changed
  lines are reported, never guessed. Run it in the same commit that moves a
  submodule pin, so citations follow the content.

Archived documents under ``docs/archive/`` are excluded from every mode, like
the disassembly trees themselves.

Inputs: the superproject (cwd or --repo); disassembly history is read from git
objects, so a linked worktree whose submodules are not initialised still works
(the main checkout's submodule repositories are used).
Outputs: a report on stdout (``--json`` for machine use); ``remap --write`` or ``repair --write``
edits citing files in place, preserving line endings.
Origin: citation-audit task, 2026-10-09 (feature/ai-disasm-citation-check).
"""
import argparse
import collections
import functools
import json
import os
import re
import subprocess
import sys
import time
from contextlib import contextmanager
from pathlib import Path

DEFAULT_SCAN = ('src/main/java', 'src/test/java', 'docs', '.agents', '.claude', 'tools')
DISASM_PREFIXES = ('docs/s1disasm/', 'docs/s2disasm/', 'docs/skdisasm/', 'docs/kis2disasm/', 'docs/scddisasm/')
# Archived plans and audits are historical records: their citations describe the pin they were
# written against, so check, remap, repair and the commit hook all leave them alone.
ARCHIVE_PREFIXES = ('docs/archive/',)
SKIP_PREFIXES = DISASM_PREFIXES + ARCHIVE_PREFIXES
SCAN_SUFFIXES = ('.java', '.md', '.py', '.lua', '.ps1', '.sh', '.json')
LINE_COMMENT = {'.py': '#', '.sh': '#', '.ps1': '#', '.lua': '--'}

# file.asm:N[-M][, N[-M]...]   or   file.asm line(s) N[-M]. The path is read backwards
# from ".asm" (S1 names contain spaces, e.g. "_incObj/18 Platforms.asm"); the longest
# candidate that resolves to one disassembly file wins.
RANGE = r'(?P<a>\d{1,6})(?:\s*[-\u2013]\s*(?P<b>\d{1,6}))?'
ASM_AT = re.compile(r'\.asm(?::|,?\s+lines?\s+)' + RANGE)
NAME_PREFIX = re.compile(r'^(?:[0-9A-F]{1,2},?|sub|&)$')
PATH_TAIL = re.compile(r'[\w.&+/,-]+(?: [\w&+,-][\w.&+/,-]*)*$')
MORE = re.compile(r'\s*,\s*' + RANGE)
LISTING = re.compile(r'[\w.-]+\.lst(?::|,?\s+lines?\s+)\d+')
BARE = re.compile(r'(?:(?<=[\s(])|^):' + RANGE + r'\b')
LABEL_DEF = re.compile(r'^([A-Za-z_][\w.]*):')
ADDR_ALIAS = re.compile(r':\s*;\s*((?:loc|sub|locret|word|byte)_[0-9A-F]{4,6})\b')
IDENT = re.compile(r'[A-Za-z_][\w.]*')
GAME_HINTS = {'s1disasm': ('sonic1', 's1-', '/s1', 'sonic 1', 's1disasm'),
              's2disasm': ('sonic2', 's2-', '/s2', 'sonic 2', 's2disasm'),
              'skdisasm': ('sonic3k', 's3k', 'skdisasm', 'sonic 3')}
ANCHOR_WINDOW = 120   # characters before the citation searched for a label name
ROUTINE_SPAN = 250    # a range may sit this many lines inside the named label's code


def run(args, cwd=None, check=True, env=None):
    p = subprocess.run(args, cwd=cwd, env=env, capture_output=True, text=True, errors='replace')
    if check and p.returncode:
        raise RuntimeError(f'{" ".join(args)}: {p.stderr.strip()[:300]}')
    return p


@contextmanager
def blob_reader(root, env=None):
    """One Git process, one blob in flight. Only object IDs or parsed assembly paths go on stdin."""
    with subprocess.Popen(['git', 'cat-file', '--batch'], cwd=root, env=env,
                          stdin=subprocess.PIPE, stdout=subprocess.PIPE) as proc:
        def read(spec):
            if '\n' in spec:
                raise ValueError('Unexpected newline in Git object name')
            proc.stdin.write(os.fsencode(spec) + b'\n')
            proc.stdin.flush()
            header = proc.stdout.readline()
            if header == os.fsencode(spec) + b' missing\n':
                return None
            _, kind, size = header.split()
            content = proc.stdout.read(int(size))
            if proc.stdout.read(1) != b'\n':
                raise ValueError(f'Truncated Git blob for {spec}')
            if kind != b'blob':
                # An explicit .asm path can name a tree. Preserve git show's
                # rendering after draining the whole response for the next read.
                shown = subprocess.run(['git', 'show', spec], cwd=root, env=env, capture_output=True)
                return shown.stdout if not shown.returncode else None
            return content

        yield read
        proc.stdin.close()
        if proc.wait():
            raise subprocess.CalledProcessError(proc.returncode, proc.args)


def labelled_lines(content):
    if content is None:
        return None, None
    text = content.splitlines()
    labels = {}
    for i, t in enumerate(text, 1):
        m = LABEL_DEF.match(t)
        if m:
            labels.setdefault(m.group(1), i)
            alias = ADDR_ALIAS.search(t)
            if alias:
                labels.setdefault(alias.group(1), i)
    return text, labels


class Superproject:
    def __init__(self, root):
        self.root = Path(run(['git', 'rev-parse', '--show-toplevel'], cwd=root).stdout.strip())
        self.subs = self._submodules()

    def _submodules(self):
        out = {}
        p = run(['git', 'config', '-f', '.gitmodules', '--get-regexp', r'^submodule\..*\.path$'],
                cwd=self.root, check=False)
        for line in p.stdout.splitlines():
            path = line.split(None, 1)[1].strip()
            name = path.rsplit('/', 1)[-1]
            if name.endswith('disasm'):
                out[name] = Disasm(self, name, path)
        return out

    @functools.cached_property
    def main_worktree(self):
        p = run(['git', 'worktree', 'list', '--porcelain'], cwd=self.root)
        first = p.stdout.split('\n', 1)[0]
        return Path(first.split(' ', 1)[1]) if first.startswith('worktree ') else self.root

    def pinned(self, path, rev='HEAD'):
        p = run(['git', 'ls-tree', rev, path], cwd=self.root, check=False)
        parts = p.stdout.split()
        if len(parts) >= 3 and parts[1] == 'commit':
            return parts[2]
        # A submodule added by the commit being made (or a merge in progress)
        # has no HEAD gitlink yet; its pin is the staged one.
        if rev == 'HEAD':
            p = run(['git', 'ls-files', '-s', '--', path], cwd=self.root, check=False)
            parts = p.stdout.split()
            if len(parts) >= 2 and parts[0] == '160000':
                return parts[1]
        return None

    def tracked(self, scan):
        p = run(['git', 'ls-files', '-z', '--', *scan], cwd=self.root)
        return [f for f in p.stdout.split('\0') if f and f.endswith(SCAN_SUFFIXES)
                and not f.startswith(SKIP_PREFIXES)]


class Disasm:
    def __init__(self, sp, name, path):
        self.sp, self.name, self.path = sp, name, path
        self._gitdir = None
        self._files, self._trees, self._renames = collections.OrderedDict(), {}, None
        self._history = None
        # Commit hooks in linked worktrees export GIT_DIR and other local state.
        # Keep that state for index/HEAD reads, but never pass it to another repo.
        self.env = os.environ.copy()
        for key in run(['git', 'rev-parse', '--local-env-vars'], cwd=sp.root).stdout.splitlines():
            self.env.pop(key, None)

    def gitdir(self):
        if self._gitdir is None:
            env = os.environ.get('OPENGGF_' + self.name.upper() + '_GIT')
            candidates = [Path(env)] if env else []
            candidates += [self.sp.root / self.path, self.sp.main_worktree / self.path]
            common = Path(run(['git', 'rev-parse', '--git-common-dir'], cwd=self.sp.root).stdout.strip())
            if not common.is_absolute():
                common = self.sp.root / common
            candidates.append(common / 'modules' / self.path)
            for c in candidates:
                if (c / '.git').exists() or (c / 'HEAD').exists() and (c / 'objects').exists():
                    p = run(['git', '-C', str(c), 'rev-parse', '--git-dir'], check=False, env=self.env)
                    if p.returncode == 0:
                        self._gitdir = str(c)
                        break
            else:
                self._gitdir = ''
        return self._gitdir or None

    def git(self, *args, check=True):
        return run(['git', '-C', self.gitdir(), *args], check=check, env=self.env)

    def resolve_rev(self, rev):
        if rev in (None, 'pinned'):
            return self.sp.pinned(self.path)
        if rev == 'checkout':
            return self.git('rev-parse', 'HEAD').stdout.strip()
        return self.git('rev-parse', '--verify', rev + '^{commit}').stdout.strip()

    def has(self, rev):
        return self.git('cat-file', '-e', rev + '^{commit}', check=False).returncode == 0

    def renamed_to(self, rel, rev):
        """Current name of a file that renames moved away from, if git history records it."""
        if self._renames is None:
            self._renames = {}
            p = self.git('log', '--all', '--format=', '--name-status', '-M', '--diff-filter=R', check=False)
            for line in p.stdout.splitlines():
                parts = line.split('\t')
                if len(parts) == 3:
                    self._renames.setdefault(parts[1], parts[2])
        seen, cur = set(), rel
        while cur in self._renames and cur not in seen:
            seen.add(cur)
            cur = self._renames[cur]
            if cur in self.tree(rev):
                return cur
        return None

    def tree(self, rev):
        if rev not in self._trees:
            self._trees[rev] = self.git('ls-tree', '-r', '--name-only', rev).stdout.splitlines()
        return self._trees[rev]

    def lines(self, rev, rel):
        """(lines, labels) of a file at rev, or (None, None) if absent."""
        key = (rev, rel)
        if key not in self._files:
            p = self.git('show', f'{rev}:{rel}', check=False)
            self._files[key] = labelled_lines(None if p.returncode else p.stdout)
        self._files.move_to_end(key)
        # History contains large monolithic files; bound the per-revision cache.
        while len(self._files) > 8:
            self._files.popitem(last=False)
        return self._files[key]

    def history_versions(self, pin, rel):
        """Newest local revisions of each distinct file blob, including unpushed refs.

        Batch object lookup avoids one git process per revision. Date order keeps
        descendants before ancestors; equal versions need only be examined once.
        """
        if self._history is None:
            self._history = self.git(
                "rev-list", "--date-order", "--all", pin).stdout.splitlines()
        specs = [f"{rev}:{rel}" for rev in self._history]
        p = subprocess.run(["git", "-C", self.gitdir(), "cat-file",
                            "--batch-check=%(objectname) %(objecttype)"],
                           input="\n".join(specs) + "\n", capture_output=True, text=True, check=True, env=self.env)
        seen = set()
        for rev, entry in zip(self._history, p.stdout.splitlines()):
            oid, kind = entry.rsplit(" ", 1)
            if kind == "blob" and oid not in seen:
                seen.add(oid)
                yield rev


Citation = collections.namedtuple('Citation', 'file line spans sub rel a b kind anchor text')
# spans: [(start, end)] character spans of the number(s) a and b in the source line


@functools.lru_cache(maxsize=128)
def game_hint(path):
    low = path.lower()
    return tuple(s for s, hints in GAME_HINTS.items() if any(h in low for h in hints))


class Resolver:
    """Maps a cited path to (submodule, path inside it) at the reference revisions.

    Ambiguous names (one basename in several directories or disassemblies, after
    using the citing file's game as a hint) stay unresolved rather than guessed.
    """

    def __init__(self, sp, revs):
        self.sp, self.revs, self.cache = sp, revs, {}

    @functools.cached_property
    def _paths(self):
        """Index each suffix at a directory boundary, and S1 names at word boundaries."""
        exact, folded, partial = {}, {}, {}
        for name, d in self.sp.subs.items():
            if not self.revs.get(name):
                continue
            for path in d.tree(self.revs[name]):
                if not path.lower().endswith('.asm'):
                    continue
                item = (name, path)
                parts = path.split('/')
                for i in range(len(parts)):
                    suffix = '/'.join(parts[i:])
                    exact.setdefault(suffix, []).append(item)
                    folded.setdefault(suffix.lower(), []).append(item)
                for i, ch in enumerate(parts[-1]):
                    if ch == ' ':
                        partial.setdefault(parts[-1][i + 1:], []).append(item)
        return exact, folded, partial

    def __call__(self, cited, source, loose=True):
        """loose: also accept S1 "NN Name.asm" partial names and case-insensitive names."""
        key = (cited, game_hint(source), loose)
        if key in self.cache:
            return self.cache[key]
        p = cited.replace('\\', '/').lstrip('./')
        p = re.sub(r'^docs/', '', p)
        result = (None, p)
        m = re.match(r'(\w*disasm)/(.*)', p)
        if m and m.group(1) in self.sp.subs:
            result = (m.group(1), m.group(2))
        else:
            p = p.lstrip(', ')
            paths, folded, partial = self._paths
            hits = paths.get(p, [])
            if loose:
                hits = hits + partial.get(p, [])
            elif p in partial:
                hits = []   # a shortened name that also ends another file's name is ambiguous
            if not hits and loose:
                hits = folded.get(p.lower(), [])
            if len({h[0] for h in hits}) > 1:
                hinted = [h for h in hits if h[0] in game_hint(source)]
                hits = hinted or hits
            exact = [h for h in hits if h[1] == p or h[1].endswith('/' + p)]
            if len(hits) > 1 and len(exact) == 1:
                hits = exact
            if len(hits) == 1:
                result = hits[0]
        self.cache[key] = result
        return result


def is_comment_context(source, text, pos):
    """True when text[pos] is inside a comment (Java, scripts) or anywhere in Markdown/JSON."""
    if source.endswith(('.md', '.json')):
        return True
    if source.endswith('.java'):
        s = text.lstrip()
        return s.startswith(('//', '*', '/*')) or '//' in text[:pos] or '/*' in text[:pos]
    marker = LINE_COMMENT.get(Path(source).suffix)
    return bool(marker) and marker in text[:pos]


def parse_file(source, content, resolve):
    out, context = [], None
    markdown = source.endswith('.md')
    for n, text in enumerate(content.splitlines(), 1):
        if markdown and text.startswith('#'):
            context = None   # a bare :N-M inherits its file only within one Markdown section
        if '.asm' not in text and '.lst' not in text and not (context and ':' in text):
            continue
        taken = []
        for m in (LISTING.finditer(text) if '.lst' in text else ()):
            if is_comment_context(source, text, m.start()):
                out.append(Citation(source, n, [], None, m.group(0), 0, 0, 'generated', [], text))
        for m in (ASM_AT.finditer(text) if '.asm' in text else ()):
            tail = PATH_TAIL.search(text[max(0, m.start() - 160):m.start()])
            if not tail or not is_comment_context(source, text, m.start()):
                continue
            words = tail.group(0).split(' ')
            sub, rel = None, ' '.join(words) + '.asm'
            for i in range(len(words)):
                if i and NAME_PREFIX.match(words[i - 1]):
                    continue   # never strip an S1 object-number prefix such as "11" or "sub"
                sub, rel = resolve(' '.join(words[i:]) + '.asm', source, loose=(i == 0))
                if sub:
                    break
            start = m.start() - len(tail.group(0))
            context = (sub, rel) if sub else context
            ranges = [(m.start('a'), m.end('a'), m.start('b'), m.end('b'), m.group('a'), m.group('b'))]
            end = m.end()
            while True:
                more = MORE.match(text, end)
                if not more or (end < len(text) and text[more.end():more.end() + 1] in ':.' and
                                text[more.end():more.end() + 2].strip(':.').isdigit()):
                    break
                ranges.append((more.start('a'), more.end('a'), more.start('b'), more.end('b'),
                               more.group('a'), more.group('b')))
                end = more.end()
            for sa, ea, sb, eb, a, b in ranges:
                taken.append((sa, eb if b else ea))
                out.append(_cite(source, n, text, sub, rel, sa, ea, sb, eb, a, b, 'explicit', start))
        if context and context[0] and ':' in text and not source.endswith('.json'):
            for m in BARE.finditer(text):
                if any(s <= m.start() < e or m.start() == e for s, e in taken):
                    continue
                if not is_comment_context(source, text, m.start()):
                    continue
                out.append(_cite(source, n, text, context[0], context[1], m.start('a'), m.end('a'),
                                 m.start('b'), m.end('b'), m.group('a'), m.group('b'), 'bare', m.start()))
    return out


def _cite(source, n, text, sub, rel, sa, ea, sb, eb, a, b, kind, at):
    spans = [(sa, ea)] + ([(sb, eb)] if b else [])
    before = text[max(0, at - ANCHOR_WINDOW):at]
    return Citation(source, n, spans, sub, rel, int(a), int(b or a), kind, IDENT.findall(before), text)


ADDRESS_LABEL = re.compile(r'^(?:loc|sub|locret)_[0-9A-F]{4,6}$')


def anchor_status(c, lines, labels):
    """('none'|'ok'|'near'|'mismatch', label, label_line) for the nearest named label.

    If the nearest address-style name (loc_XXXX) is not a label at this revision
    (a fork renamed it without keeping the address), the citation is not judged
    by some farther label: that would report false matches.
    """
    for ident in reversed(c.anchor):
        if ident not in labels and ADDRESS_LABEL.match(ident):
            return 'none', None, None
        if ident in labels:
            at = labels[ident]
            if c.a - 3 <= at <= c.b:
                return 'ok', ident, at
            if at <= c.a and c.b - at <= ROUTINE_SPAN:
                return 'near', ident, at
            return 'mismatch', ident, at
    return 'none', None, None


def scan(sp, revs, scan_paths):
    resolve = Resolver(sp, revs)
    protected = protected_prefixes(sp.root)
    cites = []
    for f in sp.tracked(scan_paths):
        try:
            raw = (sp.root / f).read_bytes()
        except OSError:
            continue
        # A bare line number is meaningful only after an explicit .asm citation.
        if b'.asm' not in raw and b'.lst' not in raw:
            continue
        cites.extend(parse_protected(f, raw, resolve, protected.get(f, 0)))
    return cites


def parse_protected(source, raw, resolve, protected=0):
    found = parse_file(source, raw.decode('utf-8', errors='replace'), resolve)
    # The first line starting at/after the prefix is eligible, even for a partial line prefix.
    prefix = raw[:protected]
    last = prefix.count(b'\n') + bool(prefix and not prefix.endswith(b'\n'))
    return [c._replace(kind='historic') if c.line <= last else c for c in found]


def reference_revs(sp, rev_arg, need_objects=True):
    revs, problems = {}, []
    for name, d in sp.subs.items():
        if not d.gitdir():
            problems.append(f'{name}: no local repository (git submodule update --init {d.path})')
            continue
        want = rev_arg.get(name, rev_arg.get('*', 'pinned'))
        try:
            rev = d.resolve_rev(want)
        except RuntimeError:
            rev = d.sp.pinned(d.path) if want == 'pinned' else want
        if rev and need_objects and not d.has(rev):
            problems.append(f'{name}: revision {rev[:12]} not present; run '
                            f'git -C {d.gitdir()} fetch origin {rev}')
            continue
        revs[name] = rev
    return revs, problems


HARD = ('missing-file', 'out-of-range')


def classify(sp, revs, c, source=None, *, suggest_renames=True):
    """Status of one citation at the reference revisions, with a detail string.

    ok            a named label sits in or just before the cited range
    near          the range lies within ROUTINE_SPAN lines after the named label (plausible,
                  but a shift inside the routine would go unnoticed)
    stale         a named label exists but is elsewhere (the numbers drifted or are wrong)
    unverifiable  the lines exist but no label is named next to the citation
    generated     cites an assembler listing (.lst), which no revision contains
    historic      inside a hook-protected append-only history; written against an older revision
    missing-file / out-of-range   hard errors; unresolved-file / no-reference   not checked
    """
    if c.kind == 'historic':
        return 'historic', 'inside a hook-protected historic prefix; not judged'
    if c.kind == 'generated':
        return 'generated', f'{c.rel}: listing files are build output; cite the .asm line instead'
    if not c.sub:
        return 'unresolved-file', f'cannot resolve {c.rel!r} to one disassembly file'
    if c.sub not in revs:
        return 'no-reference', f'{c.sub} has no reference revision'
    d = sp.subs[c.sub]
    lines, labels = source if source is not None else d.lines(revs[c.sub], c.rel)
    bad_range = lines is not None and (c.a < 1 or c.a > c.b or c.b > len(lines))
    if c.kind == 'bare' and (lines is None or bad_range):
        return 'unverifiable', f'bare citation; {c.rel} (inherited) does not fit'
    if lines is None:
        new = d.renamed_to(c.rel, revs[c.sub]) if suggest_renames else None
        return 'missing-file', f'{c.sub}/{c.rel} absent at {revs[c.sub][:12]}' + (f'; renamed to {new!r}' if new else '')
    if bad_range:
        return 'out-of-range', f'{c.a}-{c.b} outside 1-{len(lines)}'
    status, label, at = anchor_status(c, lines, labels)
    if status in ('ok', 'near'):
        return status, label
    if status == 'mismatch':
        return 'stale', f'{label} is at line {at}'
    return 'unverifiable', ''


def classify_all(sp, revs, cites, *, suggest_renames=False):
    """Read each cited file once and restore source order for reporting and repair."""
    groups = collections.defaultdict(dict)
    results = [None] * len(cites)
    for index, c in enumerate(cites):
        if c.kind in ('historic', 'generated') or c.sub not in revs:
            results[index] = classify(sp, revs, c)
        else:
            groups[c.sub].setdefault(c.rel, []).append(index)
    for sub, paths in groups.items():
        d = sp.subs[sub]
        with blob_reader(d.gitdir(), d.env) as read:
            for path, indices in paths.items():
                raw = read(f'{revs[sub]}:{path}')
                source = labelled_lines(raw.decode('utf-8', errors='replace') if raw is not None else None)
                for index in indices:
                    results[index] = classify(sp, revs, cites[index], source, suggest_renames=suggest_renames)
    return results


def cmd_check(args):
    sp = Superproject(args.repo)
    revs, problems = reference_revs(sp, parse_rev_args(args.rev))
    for p in problems:
        print('warning:', p, file=sys.stderr)
    for name, d in sp.subs.items():
        if d.gitdir() and name in revs:
            head = d.resolve_rev('checkout')
            if head != revs[name]:
                print(f'warning: {name} checkout {head[:12]} differs from the reference {revs[name][:12]}; '
                      f'line numbers you read locally will not match this check', file=sys.stderr)
    cites = scan(sp, revs, args.paths or DEFAULT_SCAN)
    findings, counts = [], collections.Counter()
    for c, (status, detail) in zip(cites, classify_all(sp, revs, cites, suggest_renames=True)):
        counts[status] += 1
        if status in HARD or status == 'stale' or (args.verbose and status in ('unresolved-file', 'generated')):
            findings.append((status, c, detail))
    if args.json:
        print(json.dumps({'reference': revs, 'counts': counts, 'findings': [
            {'kind': k, 'file': c.file, 'line': c.line, 'sub': c.sub, 'path': c.rel, 'a': c.a, 'b': c.b,
             'detail': d} for k, c, d in findings]}, indent=1))
    else:
        for k, c, d in findings[:args.limit or None]:
            print(f'{c.file}:{c.line}: {k}: {c.sub}/{c.rel}:{c.a}-{c.b}: {d}')
        print('reference:', ', '.join(f'{k}={v[:12]}' for k, v in revs.items()))
        print('summary:', ', '.join(f'{k}={v}' for k, v in sorted(counts.items())))
    hard = sum(counts[k] for k in HARD) + (counts['stale'] if args.strict else 0)
    return 1 if hard else 0


class LineMap:
    """Line mapping old->new for one file, from ``git diff -U0`` hunks.

    A hunk ``-os,oc +ns,nc`` replaces old lines os..os+oc-1; when oc == 0 it
    inserts after old line os. An old line outside every hunk moves by the net
    size change of the hunks before it; a line inside a hunk has no mapping.
    """

    def __init__(self, hunks, old_lines=None, new_lines=None):
        self.hunks = hunks          # [(old_start, old_count, new_start, new_count)]
        self.old, self.new = old_lines or [], new_lines or []

    def map_range(self, a, b, carry_edited=False):
        """(new_a, new_b), or None if any line of a..b changed or lines were inserted inside it.

        carry_edited: also carry a range across in-place edits, i.e. hunks that replace
        each line with one line of the same kind (same mnemonic, or both labels/comments),
        such as an upstream rename of a constant. Insertions and deletions still refuse.
        """
        shift = {}
        for os_, oc, ns, nc in self.hunks:
            if (oc and os_ <= b and a <= os_ + oc - 1) or (not oc and a <= os_ < b):
                if not (carry_edited and oc == nc and self._in_place(os_, ns, oc)):
                    return None
                for k in range(oc):
                    shift[os_ + k] = ns + k
        return shift.get(a) or self.map(a), shift.get(b) or self.map(b)

    def _in_place(self, os_, ns, count):
        return all(line_kind(self.old[os_ + k - 1]) == line_kind(self.new[ns + k - 1])
                   for k in range(count) if os_ + k - 1 < len(self.old) and ns + k - 1 < len(self.new))

    def map(self, n):
        delta = 0
        for os_, oc, ns, nc in self.hunks:
            if oc and os_ <= n < os_ + oc:
                return None
            if (oc and os_ + oc - 1 < n) or (not oc and os_ < n):
                delta += nc - oc
        return n + delta


def line_kind(line):
    """Shape of an assembly line for in-place comparison: mnemonic, 'label', 'comment' or ''."""
    code = line.split(';', 1)[0]
    if not code.strip():
        return 'comment' if line.strip() else ''
    if LABEL_DEF.match(code):
        return 'label'
    return code.split()[0].lower().split('.', 1)[0]


def file_linemap(d, a, b, rel):
    p = d.git('diff', '--no-ext-diff', '--no-color', '--ignore-cr-at-eol', '-U0', a, b, '--', rel, check=True)
    hunks = []
    for line in p.stdout.splitlines():
        m = re.match(r'^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@', line)
        if m:
            hunks.append((int(m.group(1)), int(m.group(2) or 1), int(m.group(3)), int(m.group(4) or 1)))
    return LineMap(hunks, d.lines(a, rel)[0], d.lines(b, rel)[0])


def renamed_path(d, a, b, rel):
    if d.lines(b, rel)[0] is not None:
        return rel
    p = d.git('diff', '--name-status', '-M', a, b, check=False)
    for line in p.stdout.splitlines():
        parts = line.split('\t')
        if parts[0].startswith('R') and parts[1] == rel:
            return parts[2]
    return None


def cmd_remap(args):
    sp = Superproject(args.repo)
    if args.sub not in sp.subs:
        sys.exit(f'unknown disassembly {args.sub}; known: {", ".join(sp.subs)}')
    d = sp.subs[args.sub]
    a, b = d.resolve_rev(args.src), d.resolve_rev(args.dst)
    for r in (a, b):
        if not d.has(r):
            sys.exit(f'{r[:12]} not present; run git -C {d.gitdir()} fetch origin {r}')
    revs = {args.sub: a}
    every = [c for c in scan(sp, revs, args.paths or DEFAULT_SCAN) if c.sub == args.sub]
    cites = [c for c in every if c.kind != 'historic' and not c.file.endswith('.json')]
    maps, edits, report = {}, collections.defaultdict(list), collections.Counter()
    historic = sum(1 for c in every if c.kind == 'historic')
    if historic:
        report['protected-history (left as written)'] = historic
    evidence = sum(1 for c in every if c.kind != 'historic' and c.file.endswith('.json'))
    if evidence:
        # JSON evidence may be pinned by hash (e.g. reviewed capture manifests): check it, never rewrite it
        report['json-evidence (left as written)'] = evidence
    unmapped = []
    for c in cites:
        if c.rel not in maps:
            new_rel = renamed_path(d, a, b, c.rel)
            maps[c.rel] = (new_rel, file_linemap(d, a, b, c.rel) if new_rel else None)
        new_rel, lm = maps[c.rel]
        if lm is None:
            report['file-gone'] += 1
            unmapped.append((c, f'{c.rel} absent at {b[:12]}'))
            continue
        if new_rel != c.rel:
            report['file-renamed'] += 1
            unmapped.append((c, f'{c.rel} renamed to {new_rel}; edit the path by hand'))
            continue
        mapped = lm.map_range(c.a, c.b)
        if mapped is None and args.carry_edited:
            mapped = lm.map_range(c.a, c.b, carry_edited=True)
            if mapped is not None:
                report['carried-across-in-place-edits'] += 1
        if mapped is None:
            report['touches-changed-lines'] += 1
            unmapped.append((c, f'{c.a}-{c.b} touches lines changed between revisions'))
            continue
        na, nb = mapped
        if (na, nb) == (c.a, c.b):
            report['unchanged'] += 1
            continue
        report['moved'] += 1
        new = [str(na)] + ([str(nb)] if len(c.spans) > 1 else [])
        edits[c.file].append((c.line, c.spans, new))
    for c, why in unmapped:
        print(f'{c.file}:{c.line}: needs review: {c.sub}/{c.rel}:{c.a}-{c.b}: {why}')
    if args.write:
        protected = protected_prefixes(sp.root)
        for f, items in edits.items():
            skipped = apply_edits(sp.root / f, items, protected.get(f, 0))
            if skipped:
                report['protected-history (left as written)'] += skipped
                print(f'{f}: {skipped} cited lines are in the hook-protected historic prefix; left unchanged')
    print(f'{args.sub} {a[:12]} -> {b[:12]}:', ', '.join(f'{k}={v}' for k, v in sorted(report.items())),
          '(written)' if args.write else '(dry run; --write to apply)')
    return 1 if unmapped and args.strict else 0


def cmd_repair(args):
    started = time.monotonic()
    sp = Superproject(args.repo)
    revs, problems = reference_revs(sp, {})
    for problem in problems:
        print('warning:', problem, file=sys.stderr)
    counts, groups = collections.Counter(), collections.defaultdict(list)
    cites = scan(sp, revs, args.paths or DEFAULT_SCAN)
    for c, (status, _) in zip(cites, classify_all(sp, revs, cites)):
        if status == 'historic':
            counts['protected-history'] += 1
        elif status in ('stale', 'out-of-range'):
            if c.file.endswith('.json'):
                counts['json-evidence'] += 1
            else:
                groups[c.sub, c.rel].append(c)
    edits, findings = collections.defaultdict(list), []

    def leave(c, reason):
        counts[reason] += 1
        findings.append((c, reason))

    for (sub, rel), candidates in sorted(groups.items()):
        d, pin = sp.subs[sub], revs[sub]
        pin_lines, pin_labels = d.lines(pin, rel)
        pending = []
        for c in candidates:
            _, label, _ = anchor_status(c, pin_lines, pin_labels)
            if label is None:
                leave(c, 'no-named-label')
            else:
                pending.append((c, label))
        if not pending:
            continue
        print(f'searching {sub}/{rel}: {len(pending)} citations', file=sys.stderr, flush=True)
        for rev in d.history_versions(pin, rel):
            lines, labels = d.lines(rev, rel)
            remaining, matched = [], []
            for c, label in pending:
                if (1 <= c.a <= c.b <= len(lines) and
                        anchor_status(c, lines, labels)[:2] == ('ok', label)):
                    matched.append(c)
                else:
                    remaining.append((c, label))
            if matched:
                lm = file_linemap(d, rev, pin, rel)
                for c in matched:
                    mapped = lm.map_range(c.a, c.b)
                    if mapped is None:
                        leave(c, 'touches-changed-lines')
                        continue
                    na, nb = mapped
                    updated = c._replace(a=na, b=nb)
                    if classify(sp, revs, updated)[0] != 'ok':
                        leave(c, 'mapped-anchor-not-ok')
                        continue
                    counts['repaired'] += 1
                    values = [str(na)] + ([str(nb)] if len(c.spans) > 1 else [])
                    edits[c.file].append((c.line, c.spans, values))
                    print(f'{c.file}:{c.line}: repair: {sub}/{rel}:{c.a}-{c.b} -> '
                          f'{na}-{nb} (source {rev[:12]})')
            pending = remaining
            if not pending:
                break
        for c, _ in pending:
            leave(c, 'no-ok-revision')
    for c, reason in findings:
        print(f'{c.file}:{c.line}: needs review: {c.sub}/{c.rel}:{c.a}-{c.b}: {reason}')
    if args.write:
        protected = protected_prefixes(sp.root)
        for f, items in edits.items():
            skipped = apply_edits(sp.root / f, items, protected.get(f, 0))
            counts['repaired'] -= skipped
            counts['protected-history'] += skipped
    left = sum(counts[k] for k in ('no-named-label', 'touches-changed-lines',
                                  'mapped-anchor-not-ok', 'no-ok-revision', 'json-evidence'))
    print('repair summary:', ', '.join(f'{k}={v}' for k, v in sorted(counts.items())),
          f'; left={left}; runtime={time.monotonic() - started:.2f}s',
          '(written)' if args.write else '(dry run; --write to apply)')
    return 1 if args.strict and (left or problems) else 0


def staged_sources(root):
    """Pair HEAD and index blobs by ID, including paths that contain tabs or newlines."""
    raw = subprocess.check_output(['git', 'diff', '--cached', '--raw', '-z', '--no-abbrev',
                                   '--diff-filter=AMT', '--no-renames'], cwd=root)
    entries = iter(raw.split(b'\0'))
    with blob_reader(root) as read:
        for header in entries:
            if not header:
                break
            path = os.fsdecode(next(entries))
            if not path.endswith(SCAN_SUFFIXES) or path.startswith(SKIP_PREFIXES):
                continue
            old_mode, new_mode, before, after, _ = header[1:].decode('ascii').split()
            if new_mode == '160000' or before == after:
                continue
            new = read(after)
            if new is None:
                raise ValueError(f'Cannot read staged blob for {path}')
            # Bare citations require a preceding .asm. Listings never count as
            # stale or out of range, so this file cannot increase its count.
            if b'.asm' not in new:
                continue
            old = b'' if old_mode in ('000000', '160000') else read(before)
            if old is None:
                raise ValueError(f'Cannot read HEAD blob for {path}')
            yield path, old, new


def cmd_check_staged(args):
    root = run(['git', 'rev-parse', '--show-toplevel'], cwd=args.repo).stdout.strip()
    spans, cites = [], []
    resolve = None
    for path, old, new in staged_sources(root):
        if resolve is None:
            sp = Superproject(root)
            revs, problems = reference_revs(sp, {})
            resolve, protected = Resolver(sp, revs), protected_prefixes(sp.root)
        start = len(cites)
        cites.extend(parse_protected(path, old, resolve, protected.get(path, 0)))
        middle = len(cites)
        cites.extend(parse_protected(path, new, resolve, protected.get(path, 0)))
        spans.append((path, start, middle, len(cites)))
    if not spans:
        return 0
    # Share the pinned file reads across both sides, keeping a separate budget
    # per path. Only the full check needs rename suggestions from Git history.
    invalid = [status in ('stale', 'out-of-range') for status, _ in classify_all(sp, revs, cites)]
    failures = []
    for path, start, middle, end in spans:
        before, after = sum(invalid[start:middle]), sum(invalid[middle:end])
        if after > before:
            failures.append(f'{path}: stale/out-of-range citations increased {before} -> {after}; '
                            'cite the pinned disassembly (check/repair for details)')
    for problem in problems:
        print('warning: citation guard:', problem, file=sys.stderr)
    for failure in failures:
        print(failure, file=sys.stderr)
    return int(bool(failures))


PROTECTED_LIST = '.githooks/machine-local-path-grandfather.sha256'


def protected_prefixes(root):
    """{path: byte length} of append-only histories whose prefix a commit hook pins by hash."""
    out = {}
    try:
        for line in (root / PROTECTED_LIST).read_text().splitlines():
            parts = line.split('\t')
            if len(parts) >= 4 and parts[0] == '# baseline-prefix' and parts[1].isdigit():
                out[parts[3]] = int(parts[1])
    except OSError:
        pass
    return out


def apply_edits(path, items, protected=0):
    """Rewrite cited numbers in place; lines starting inside a protected byte prefix are kept.

    Returns the number of edited lines skipped because they are protected history.
    """
    raw = path.read_bytes()
    text = raw.decode('utf-8', errors='surrogateescape')
    lines = text.splitlines(keepends=True)
    starts, offset = [], 0
    for line in lines:
        starts.append(offset)
        offset += len(line.encode('utf-8', errors='surrogateescape'))
    by_line = collections.defaultdict(list)
    for line, spans, new in items:
        by_line[line].extend(zip(spans, new))
    skipped = sum(1 for line in by_line if starts[line - 1] < protected)
    by_line = {k: v for k, v in by_line.items() if starts[k - 1] >= protected}
    for line, reps in by_line.items():
        s = lines[line - 1]
        for (start, end), value in sorted(reps, key=lambda r: -r[0][0]):
            s = s[:start] + value + s[end:]
        lines[line - 1] = s
    path.write_bytes(''.join(lines).encode('utf-8', errors='surrogateescape'))
    return skipped


def parse_rev_args(values):
    out = {}
    for v in values or []:
        if '=' in v:
            k, r = v.split('=', 1)
            out[k] = r
        else:
            out['*'] = v
    return out


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument('--repo', default='.', help='superproject path (default: cwd)')
    sub = p.add_subparsers(dest='cmd', required=True)
    c = sub.add_parser('check', help='verify citations against one revision per disassembly')
    c.add_argument('paths', nargs='*', help=f'paths to scan (default: {" ".join(DEFAULT_SCAN)})')
    c.add_argument('--rev', action='append', metavar='[NAME=]REV',
                   help="reference revision: pinned (default), checkout, or a commit; NAME=REV for one disassembly")
    c.add_argument('--strict', action='store_true', help='also fail on anchor mismatches')
    c.add_argument('--json', action='store_true')
    c.add_argument('--limit', type=int, default=0, help='print at most N findings')
    c.add_argument('-v', '--verbose', action='store_true', help='also list unresolvable file names')
    r = sub.add_parser('remap', help='carry citations from one revision of a disassembly to another')
    r.add_argument('sub', help='disassembly name, e.g. skdisasm')
    r.add_argument('src', help='revision the citations are correct for (pinned, checkout, or a commit)')
    r.add_argument('dst', help='revision to carry them to')
    r.add_argument('paths', nargs='*')
    r.add_argument('--write', action='store_true', help='edit files in place')
    r.add_argument('--carry-edited', action='store_true',
                   help='also carry ranges across same-size, same-mnemonic edits (e.g. renamed constants)')
    r.add_argument('--strict', action='store_true', help='exit non-zero when any citation needs review')
    r = sub.add_parser('repair', help='recover labelled citations from local history and map to the pin')
    r.add_argument('paths', nargs='*')
    r.add_argument('--write', action='store_true', help='edit files in place; default is a dry run')
    r.add_argument('--strict', action='store_true', help='exit non-zero for citations left for review')
    sub.add_parser('check-staged', help='reject per-file increases in stale/out-of-range index citations')
    args = p.parse_args(argv)
    return {'check': cmd_check, 'remap': cmd_remap, 'repair': cmd_repair,
            'check-staged': cmd_check_staged}[args.cmd](args)


if __name__ == '__main__':
    sys.exit(main())
