"""Worker for maven_queue.py --batch. Check every requested test class ran.

Input is the single Maven test command assembled by the queue. Origin:
December 2026 queue audit. Surefire can succeed with an unmatched selector
when another selector in the same command did match.
"""
from pathlib import Path
import signal
import sys
import tempfile
import xml.etree.ElementTree as ET

from diagnostic_process import agent_lease, handle_termination, owned_process, wait_for_owned_process


def verify(reports, requested):
    ran = set()
    for report in reports.glob('TEST-*.xml'):
        for case in ET.parse(report).findall('testcase'):
            name = case.attrib['classname'].partition('$')[0]
            if any(case.find(tag) is not None for tag in ('failure', 'error', 'skipped')):
                raise ValueError(f'{name} has a failed or skipped test')
            ran.add(name)
    for name in requested:
        matches = [owner for owner in ran if name in (owner, owner.rsplit('.', 1)[-1])]
        if not matches:
            raise ValueError(f'No test cases ran for {name}')
        if len(matches) > 1:
            raise ValueError(f'Ambiguous class {name}. Use the fully qualified name.')


def main(command):
    selectors = next(arg.split('=', 1)[1] for arg in command if arg.startswith('-Dtest='))
    parent = Path('target/focused-reports')
    parent.mkdir(parents=True, exist_ok=True)
    reports = Path(tempfile.mkdtemp(dir=parent, prefix='batch-')).resolve()
    print(f'Focused reports: {reports}', flush=True)
    try:
        lease = agent_lease()
        with handle_termination(), owned_process(
                [*command, f'-Dopenggf.surefire.reports={reports}'],
                leases=() if lease is None else (lease,)) as proc:
            status = wait_for_owned_process(proc)
        if status:
            return status
        verify(reports, selectors.split(','))
    except KeyboardInterrupt:
        return 130
    except (OSError, KeyError, ValueError, ET.ParseError) as error:
        print(f'Focused batch failed: {error}', file=sys.stderr)
        return 1
    print(f'All requested test classes ran without skips: {selectors}', flush=True)
    return 0


if __name__ == '__main__':
    # agent-run forwards these to the worker's group. Maven is in its own
    # session. Use the SIGTERM path that owned_process defers during spawn.
    for sig in (signal.SIGHUP, signal.SIGQUIT):
        signal.signal(sig, lambda *_: signal.raise_signal(signal.SIGTERM))
    raise SystemExit(main(sys.argv[1:]))
