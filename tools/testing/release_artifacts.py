"""Validate downloaded release files before handing their paths to the publisher."""
import hashlib
import json
import os
from pathlib import Path
import re
import sys
import tarfile
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'modding/marketplace'))
import settings as store_settings  # noqa: E402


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
    import offline  # Needs python3-cryptography, which only a release with a store has to have.
    try:
        offline.check_file(path, pins, version)
    except (offline.store.Stop, zipfile.BadZipFile) as problem:
        raise ValueError(f'{path}: {problem}') from problem


def program(path):
    """What the packaged game says about itself: two entries of a JAR, or the whole program, which holds them as text."""
    if path.name.endswith('.tar.gz'):
        with tarfile.open(path, 'r:gz') as archive:
            return archive.extractfile('OpenGGF/OpenGGF').read()
    with zipfile.ZipFile(path) as archive:
        if path.suffix == '.jar':
            return b'\n'.join(archive.read(name) for name in ('version.properties', SETTINGS))
        return archive.read('OpenGGF/OpenGGF.exe' if 'windows' in path.name else 'OpenGGF.app/Contents/MacOS/OpenGGF.bin')


def check_identity(path, version, commit, settings):
    """A build made to rehearse the store, or with another store's keys, never reaches players."""
    data = program(path)
    said = {line.decode() for line in re.findall(rb'\bapp\.\w+=[ -~]*', data)}
    # Git writes nine digits of the commit, or more where nine would be ambiguous.
    built = {f'app.commit={commit[:length]}' for length in range(9, len(commit) + 1)}
    if len(said & built) != 1 or said - built != {f'app.version={version}', f'app.baseVersion={version}',
                                                  'app.dirty=false', 'app.storeTest=false'}:
        raise ValueError(f'{path}: not a build of {version} at {commit} for players: {sorted(said)}')
    text = settings.replace(b'\r\n', b'\n')
    if text not in data and text.replace(b'\n', b'\r\n') not in data:
        raise ValueError(f"{path}: its store settings are not this checkout's")


def release_files(root, macos, version, commit):
    policy = dict(line.split('=', 1) for line in
                  (root / 'mod-api-release-policy.properties').read_text().splitlines()
                  if '=' in line and not line.startswith('#'))
    if policy['currentStatus'] not in ('published', 'candidate'):
        raise ValueError('Unknown Mod API release status')
    artifacts = root / 'artifacts'
    packages = [('windows', 'windows.zip', 'OpenGGF/')]
    if macos:
        packages.append(('macos', 'macos.zip', ''))
    packages.extend([('linux', 'linux.tar.gz', 'OpenGGF/'),
                     ('universal-jar', 'universal.jar', 'META-INF/openggf/'),
                     ('universal-jar-all-mods', 'universal-all-mods.jar', 'META-INF/openggf/')])
    notice = (root / NOTICE).read_bytes()
    settings = root / 'src/main/resources' / SETTINGS
    files = []
    for folder, filename, prefix in packages:
        path = artifacts / f'openggf-{folder}' / f'OpenGGF-{filename}'
        check_notice(path, prefix, notice)
        check_identity(path, version, commit, settings.read_bytes())
        files.append(path)
    pins = store_settings.load(settings)
    if pins['open']:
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
    files = release_files(Path('.'), os.environ['MACOS_OUTCOME'] == 'success',
                          os.environ['VERSION'], os.environ['GITHUB_SHA'])
    with open(os.environ['GITHUB_OUTPUT'], 'a', encoding='utf-8') as output:
        print('list<<EOF', *files, 'EOF', sep='\n', file=output)
