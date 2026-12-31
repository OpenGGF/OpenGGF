"""Narrow the POSIX hook's per-path checks using the exact Git blobs under review.

Input is the hook's existing name or name-status list, one record per line.
Keep uncertain rows for the full checks. The caller also retains the original
list if Python or Git's batch-command protocol is unavailable.
"""
import os
from pathlib import Path
import re
import subprocess
import sys


def small_blob(git, ref, path):
    """Read only ordinary, small blobs. Never consult a working file."""
    if not re.fullmatch(rb'[a-zA-Z0-9_./ -]+', path):
        return None
    spec = (b'' if ref == 'INDEX' else os.fsencode(ref)) + b':' + path + b'\n'
    git.stdin.write(b'info ' + spec)
    git.stdin.flush()
    header = git.stdout.readline()
    match = re.fullmatch(rb'100(?:644|755) blob ([0-9]+)\n', header)
    if not match or int(match[1]) >= 1_048_576:
        return None
    git.stdin.write(b'contents ' + spec)
    git.stdin.flush()
    if git.stdout.readline() != header:
        raise ValueError('object metadata changed during policy check')
    data = git.stdout.read(int(match[1]))
    if len(data) != int(match[1]) or git.stdout.read(1) != b'\n':
        raise ValueError('incomplete policy blob')
    return None if b'\0' in data else data


def content_candidates(git, rows, ref, manifest):
    # A textconv driver can introduce a home path that is absent from the blob.
    # Only skip the per-path diffs when Git confirms no driver is configured.
    if subprocess.run(['git', 'config', '--get-regexp', r'^diff\..*\.textconv$'],
                      stdout=subprocess.DEVNULL).returncode != 1:
        yield from rows
        return
    # Prefix verification applies even to a final blob with no home paths.
    protected = Path(manifest).read_bytes()
    for path in rows:
        if b'/' not in path or path in protected:
            yield path
            continue
        data = small_blob(git, ref, path)
        # All home-path patterns in validate-policy.sh require one of these
        # roots. Keep the actual patterns, diff and allowances there.
        if data is None or b'/home/' in data or re.search(rb'[\\/]users[\\/]', data, re.I):
            yield path


def api_candidates(git, rows, before, after, version, descriptor, pin_prefix):
    version, descriptor, pin_prefix = map(os.fsencode, (version, descriptor, pin_prefix))
    for row in rows:
        status, *paths = row.split(b'\t')
        if (len(paths) != 1 or status not in (b'A', b'D', b'M')
                or paths[0] in (version, descriptor) or paths[0].startswith(pin_prefix)):
            yield row
            continue
        path = paths[0]
        if not path.endswith(b'.java'):
            continue
        refs = {b'A': (after,), b'D': (before,), b'M': (before, after)}[status]
        for ref in refs:
            data = small_blob(git, ref, path)
            if data is None or b'@ModApi' in data or b'@com.openggf.game.ModApi' in data:
                yield row
                break


def main(mode, *args):
    select = {'content': content_candidates, 'api': api_candidates}[mode]
    rows = (line.removesuffix(b'\n') for line in sys.stdin.buffer)
    with subprocess.Popen(['git', 'cat-file', '--batch-command=%(objectmode) %(objecttype) %(objectsize)'],
                          stdin=subprocess.PIPE, stdout=subprocess.PIPE) as git:
        for row in select(git, rows, *args):
            sys.stdout.buffer.write(row + b'\n')
        git.stdin.close()
        if git.wait():
            raise subprocess.CalledProcessError(git.returncode, git.args)


if __name__ == '__main__':
    main(*sys.argv[1:])
