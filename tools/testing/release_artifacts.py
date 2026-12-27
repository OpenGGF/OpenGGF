"""Validate downloaded release files before handing their paths to the publisher."""
import hashlib
import json
import os
from pathlib import Path
import sys
import tarfile
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'modding/marketplace'))
import settings as store_settings  # noqa: E402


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


def check_offline_mods(path):
    """Every mod the store offers must be in the file, or players without a connection can't get them."""
    with zipfile.ZipFile(path) as archive:
        names = set(archive.namelist())
        index = json.loads(archive.read('catalogue.json'))
        expected = {'catalogue.json', 'catalogue.sig'}
        for release, official in zip(index['releases'], index['official'], strict=True):
            expected |= {f"packages/{release['sha256']}.jar", f"previews/{official['cover']['sha256']}.png"}
            if hashlib.sha256(archive.read(f"packages/{release['sha256']}.jar")).hexdigest() != release['sha256']:
                raise ValueError(f"{path}: {release['id']} does not match the list")
        if not index['releases'] or names != expected:
            raise ValueError(f'{path}: not every mod of the store and its list')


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
    files = []
    for folder, filename, prefix in packages:
        path = artifacts / f'openggf-{folder}' / f'OpenGGF-{filename}'
        check_notice(path, prefix, notice)
        files.append(path)
    if store_settings.load(root / store_settings.FILE.relative_to(store_settings.ROOT))['open']:
        path = artifacts / 'openggf-offline-mods/OpenGGF-mods.zip'
        check_offline_mods(path)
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
