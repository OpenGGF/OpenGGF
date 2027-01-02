"""Validate downloaded release files before handing their paths to the publisher."""
import hashlib
import json
import os
from pathlib import Path
import re
import struct
import sys
import tarfile
import unicodedata
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'modding/marketplace'))
import settings as market_settings  # noqa: E402


IDENTITY = 'version.properties'
SETTINGS = 'META-INF/openggf/marketplace.properties'
NOTICE = 'LICENSES/OpenGGF-Mods-MIT.txt'
# Projects with a licence of their own, unlike the MIT examples.
OWN_LICENCES = {'will-it-run': 'LICENSES/GPL-2.0.txt'}
KIT_FILES = {'engine.jar', 'sdk.jar', 'mod-testkit.jar', 'api-docs.jar', 'ggfmod', 'ggfmod.ps1',
             'tools/build_project.py', 'handbook/getting-started.md', 'README.md'}


def check_kit(path, version, api, commit):
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        manifest = json.loads(archive.read('creator-kit.json'))
        expected = {'formatVersion': 1, 'sourceCommit': commit, 'sourceDirty': False,
                    'apiVersion': api, 'apiStatus': 'published', 'engineVersion': version}
        for field, value in expected.items():
            if manifest.get(field) != value:
                raise ValueError(f'{path}: incorrect {field}')
        hashes = manifest['sha256']
        if (not KIT_FILES.issubset(hashes) or set(names) != set(hashes) | {'creator-kit.json'}
                or len(names) != len(set(names))):
            raise ValueError(f'{path}: incomplete or duplicate kit contents')
        for name, digest in hashes.items():
            if hashlib.sha256(archive.read(name)).hexdigest() != digest:
                raise ValueError(f'{path}: checksum mismatch for {name}')


def check_notice(path, prefix, expected):
    name = prefix + NOTICE
    if path.name.endswith('.tar.gz'):
        with tarfile.open(path, 'r:gz') as archive:
            member = archive.getmember(name)
            if not member.isfile():
                raise ValueError(f'{path}: {name} must be a regular file')
            content = archive.extractfile(member).read()
    else:
        with zipfile.ZipFile(path) as archive:
            content = archive.read(name)
    if content.replace(b'\r\n', b'\n') != expected.replace(b'\r\n', b'\n'):
        raise ValueError(f'{path}: incorrect {name}')


def check_offline_mods(path, pins, version):
    """Players without a connection get every mod from this file, so check it as the game will, and that all are there."""
    if not path.is_file():
        raise FileNotFoundError(path)
    import offline  # Needs python3-cryptography, which only a release with a marketplace has to have.
    try:
        offline.check_file(path, pins, version)
    except (offline.market.Stop, zipfile.BadZipFile) as problem:
        raise ValueError(f'{path}: {problem}') from problem


def with_lf(data):
    return data.replace(b'\r\n', b'\n')


def check_jar_text(path, name, accepted):
    """Java reads the last value of a name, so the whole entry must be right, and there may be only one."""
    with zipfile.ZipFile(path) as archive:
        entries = [entry for entry in archive.namelist() if re.fullmatch(rf'(META-INF/versions/[^/]+/)?{re.escape(name)}', entry)]
        if entries != [name] or with_lf(archive.read(name)) not in accepted:
            raise ValueError(f'{path}: {name} is not that of a build for players from this checkout')


def native_program(path):
    if path.name.endswith('.tar.gz'):
        with tarfile.open(path, 'r:gz') as archive:
            return archive.extractfile('OpenGGF/OpenGGF').read()
    with zipfile.ZipFile(path) as archive:
        if path.name == 'OpenGGF-linux-arm64.zip':
            return archive.read('OpenGGF/OpenGGF')
        return archive.read('OpenGGF/OpenGGF.exe' if 'windows' in path.name else 'OpenGGF.app/Contents/MacOS/OpenGGF.bin')


def check_native_text(path, program, name, accepted):
    """A native program holds each resource as a Java array: its length in four bytes, then the bytes themselves.

    So text before or after the expected one shows. Every place where the resource's first characters appear must be it.
    """
    start = re.match(rb'[^\n]*?=|[^\n]*', accepted[0])[0]
    copies = sum(program.count(struct.pack('<I', len(text)) + text)
                 for each in accepted for text in (each, each.replace(b'\n', b'\r\n')))
    if not copies or copies != program.count(start):
        raise ValueError(f'{path}: {name} is not that of a build for players from this checkout')


def check_identity(path, version, commit, root):
    """A build made to rehearse the marketplace, or with another marketplace's settings, never reaches players."""
    resources = root / 'src/main'
    template = with_lf((resources / 'resources-filtered' / IDENTITY).read_bytes()).decode()
    for name, value in (('project.version', version), ('openggf.git.dirty', 'false'), ('openggf.marketTest', 'false')):
        template = template.replace('${' + name + '}', value)
    # Git writes nine digits of the commit, or more where nine would be ambiguous.
    texts = {IDENTITY: [template.replace('${openggf.git.commit}', commit[:length]).encode() for length in range(9, 41)],
             SETTINGS: [with_lf((resources / 'resources' / SETTINGS).read_bytes())]}
    program = None if path.suffix == '.jar' else native_program(path)
    for name, accepted in texts.items():
        if program is None:
            check_jar_text(path, name, accepted)
        else:
            check_native_text(path, program, name, accepted)


_FLAG = re.compile(r'<!--\s*update:([a-z-]+)\s*-->')


def _paragraph(markdown):
    """The game draws plain text. Keep links and formatting in the full changelog."""
    text = ' '.join(_FLAG.sub('', markdown).split())
    text = re.sub(r'\[([^]]+)\]\([^)]+\)', r'\1', text).replace('**', '').replace('`', '')
    if '<' in text or len(text.encode('utf-8')) > 800:
        return ''
    if any(unicodedata.category(c) in ('Cc', 'Cf') for c in text):
        return ''
    return text


def player_highlights(root, version):
    """Count explicitly classified changes in this release, independently of the English examples."""
    line = '.'.join(version.split('.')[:2])
    path = root / f'CHANGELOG.{line}.md'
    if not path.is_file():
        return ''
    chapters = re.split(r'^# OpenGGF (\S+)[ \t]*$', path.read_text(encoding='utf-8'), flags=re.M)
    chapter = next((body for tag, body in zip(chapters[1::2], chapters[2::2]) if tag == version), '')
    intro, *sections = re.split(r'^## .+$', chapter, flags=re.M)
    summary = re.sub(r'^\d{1,2} [a-zA-Z]+ \d{4}\.\s*', '', intro.strip().split('\n\n', 1)[0])
    counts = dict(fix=0, performance=0, feature=0)
    examples = {}
    for item in re.findall(r'^- .*(?:\n[ \t].*)*', chapter, flags=re.M):
        flags = _FLAG.findall(item)
        if not flags:
            continue
        if len(flags) != 1 or flags[0] not in counts:
            continue
        kind = flags[0]
        counts[kind] += 1
        if kind not in examples and (plain := _paragraph(item)):
            examples[kind] = plain
    if len(re.findall(r'<!--\s*update\s*:', chapter, re.I)) != sum(counts.values()):
        print('::warning ::Check for misplaced, invalid or ambiguous update flags in this release.', file=sys.stderr)
    marker = ''
    if any(counts.values()):
        marker = ('<!-- openggf-counts fixes={fix} performance={performance} features={feature} -->\n'
                  .format(**counts))
        paragraphs = [_paragraph(summary), *examples.values()]
    else:
        # Releases without classifications still have readable notes. Never guess from prose.
        bullets = [re.search(r'^- .*(?:\n[ \t].*)*', section, flags=re.M) for section in sections]
        paragraphs = [_paragraph(summary), *(_paragraph(b[0]) for b in bullets if b)]
    text = [p for p in paragraphs if p]
    if not text and not marker:
        return ''
    return (f'## What’s new in OpenGGF {version}\n\n<!-- openggf-highlights {version} -->\n'
            + marker + '\n\n'.join(text[:6]) + '\n<!-- /openggf-highlights -->\n\n')


def release_files(root, macos, version, commit, *, linux_arm64=False):
    policy = dict(line.split('=', 1) for line in
                  (root / 'mod-api-release-policy.properties').read_text().splitlines()
                  if '=' in line and not line.startswith('#'))
    if policy['currentStatus'] not in ('published', 'candidate'):
        raise ValueError('Unknown Mod API release status')
    artifacts = root / 'artifacts'
    packages = [('windows', 'windows.zip', 'OpenGGF/')]
    if linux_arm64:
        packages.append(('linux-arm64', 'linux-arm64.zip', 'OpenGGF/'))
    if macos:
        packages.append(('macos', 'macos.zip', ''))
    packages.extend([('linux', 'linux.tar.gz', 'OpenGGF/'),
                     ('universal-jar', 'universal.jar', 'META-INF/openggf/')])
    notice = (root / NOTICE).read_bytes()
    settings = root / 'src/main/resources' / SETTINGS
    files = []
    for folder, filename, prefix in packages:
        path = artifacts / f'openggf-{folder}' / f'OpenGGF-{filename}'
        check_notice(path, prefix, notice)
        check_identity(path, version, commit, root)
        files.append(path)
    pins = market_settings.load(settings)
    if not pins['open']:
        raise ValueError('The marketplace settings are empty, so players could not get the mods this release leaves out')
    path = artifacts / 'openggf-offline-mods/OpenGGF-mods.zip'
    check_offline_mods(path, pins, version)
    files.append(path)
    if policy['currentStatus'] == 'published':
        path = artifacts / 'openggf-creator-kit/OpenGGF-creator-kit.zip'
        check_kit(path, version, policy['currentApi'], commit)
        files.append(path)
    return files


if __name__ == '__main__':
    if os.environ['MACOS_OUTCOME'] != 'success':
        print('::warning ::Publishing without a macOS package.', file=sys.stderr)
    arm = os.environ.get('LINUX_ARM64_OUTCOME') == 'success'
    if not arm:
        print('::warning ::Publishing without a Linux ARM64 package.', file=sys.stderr)
    files = release_files(Path('.'), os.environ['MACOS_OUTCOME'] == 'success',
                          os.environ['VERSION'], os.environ['GITHUB_SHA'], linux_arm64=arm)
    highlights = player_highlights(Path('.'), os.environ['VERSION'])
    if not highlights:
        print('::warning ::No player highlights found for this release.', file=sys.stderr)
    (Path(os.environ['RUNNER_TEMP']) / 'player-highlights.md').write_text(highlights, encoding='utf-8')
    with open(os.environ['GITHUB_OUTPUT'], 'a', encoding='utf-8') as output:
        print('list<<EOF', *files, 'EOF', sep='\n', file=output)
