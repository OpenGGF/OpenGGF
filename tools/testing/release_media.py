"""Verify the private release runner inputs and pass exactly those files to Maven.

Use the queued runner's cartridge identities and CHD v5 raw-data identity. The
disc reader validates the complete image on open. Never copy media into a tree.
"""
import hashlib
import os
from pathlib import Path
import re
import sys

import rom_inputs


MEDIA = {
    'SONIC1_ROM_PATH': 'sonic1.rom.path',
    'SONIC1_REV00_ROM_PATH': 'sonic1.rev00.rom.path',
    'SONIC2_ROM_PATH': 'sonic2.rom.path',
    'SONIC2_REV00_ROM_PATH': 'sonic2.rev00.rom.path',
    'S3K_ROM_PATH': 's3k.rom.path',
    'KIS2_ROM_PATH': 'kis2.rom.path',
    'SONICCD_DISC_PATH': 'soniccd.disc.path',
}


def verified_flags(env):
    competing = set(MEDIA.values()) | set(rom_inputs.CALLER_ALIASES)
    for name in rom_inputs.LAUNCH_VARIABLES:
        if any(key in competing for key in re.findall(r'-D([\w.]+)', env.get(name, ''))):
            raise ValueError(f'{name} overrides release media selection')
    flags = []
    for variable, prop in MEDIA.items():
        path = Path(env.get(variable, ''))
        if not path.is_absolute() or not path.is_file():
            raise ValueError(f'{variable} must name an existing absolute file')
        if prop == 'soniccd.disc.path':
            actual = rom_inputs.DISC_PROPERTIES.get(rom_inputs.chd_raw_sha1(path))
        else:
            with path.open('rb') as stream:
                actual = rom_inputs.ROM_PROPERTIES.get(hashlib.file_digest(stream, 'sha1').hexdigest())
        if actual != prop:
            raise ValueError(f'{variable} has the wrong media identity for {prop}')
        flags.append(f'-D{prop}={path}')
    return flags


def main(args):
    if args and args[0] != 'mvn':
        sys.exit('usage: release_media.py [mvn <Maven arguments>]')
    try:
        flags = verified_flags(os.environ)
    except (OSError, ValueError) as error:
        sys.exit(f'Release media rejected: {error}')
    print('Verified release media: ' + ', '.join(MEDIA.values()), flush=True)
    if args:
        os.execvp('mvn', [*args, *flags])


if __name__ == '__main__':
    main(sys.argv[1:])
