"""Coordinate the last CI refresh before an authorised PR merge.

Inputs are a destination, PR number and (on release) the claim token.
Origin: December 2026 review of competing base refreshes across worktrees.
This local advisory record never changes a Git ref or contacts the forge.
"""
import argparse
import json
import os
from pathlib import Path
import secrets
import subprocess
import time


def update(common, args):
    import fcntl

    record = common / f'pr-turn-{args.target}.json'
    # Serialise only the local read/replace, never a build or a CI wait.
    with record.with_suffix('.lock').open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        now = int(time.time())
        turn = json.loads(record.read_text()) if record.exists() else None
        if turn and turn['expires'] <= now:
            turn = None
        if args.action == 'claim' and not turn:
            turn = dict(pr=args.pr, expires=now + 30 * 60, token=secrets.token_hex(16))
            pending = record.with_suffix('.tmp')
            pending.write_text(json.dumps(turn) + '\n')
            pending.replace(record)
            return 0, turn
        if args.action == 'release' and turn and args.token == turn['token']:
            record.unlink()
            return 0, None
        if turn:
            del turn['token']
        return (0 if args.action == 'status' else 1), turn


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('target', choices=('develop', 'next'))
    commands = parser.add_subparsers(dest='action', required=True)
    commands.add_parser('status')
    commands.add_parser('claim').add_argument('pr', type=int)
    commands.add_parser('release').add_argument('token')
    args = parser.parse_args()
    if os.name != 'posix':
        parser.error('Local PR coordination requires POSIX file locks')
    if args.action == 'claim' and args.pr < 1:
        parser.error('Expected a positive PR number')
    try:
        common = subprocess.check_output(['git', 'rev-parse', '--path-format=absolute',
                                          '--git-common-dir'], text=True).strip()
        status, turn = update(Path(common), args)
    except (OSError, ValueError, KeyError, TypeError, subprocess.CalledProcessError) as error:
        parser.error(str(error))
    print(json.dumps(turn))
    return status


if __name__ == '__main__':
    raise SystemExit(main())
