#!/usr/bin/env python3
"""Measure engine retention on macOS or Linux, from the 2026-12-22 Mac build investigation.

Input is a fresh target/ from Maven's native preparation. Always leave the
release argfile unchanged. Run in a disposable checkout without other builds.
"""

import argparse
import json
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
TARGET = ROOT / 'target'
WORK = TARGET / 'native-mods'
PROBE = WORK / 'retention-probe'
GC_LOG = PROBE / 'gc.log'


def prepare(jdk):
    args = [json.loads(line) for line in (WORK / 'native-image.args').read_text().splitlines()]
    cp = args.index('-cp') + 1
    paths = args[cp].split(os.pathsep)
    original = WORK / 'host-classes'
    if paths[0] != str(original) or args[-1] != str(TARGET / 'OpenGGF'):
        raise ValueError('Expected a fresh, locally prepared native build')
    if (original / 'native-mod-members.tsv').read_bytes() != (WORK / 'contract/members.tsv').read_bytes():
        raise ValueError('Embedded member list differs from the prepared contract')
    PROBE.mkdir()
    host = PROBE / 'classes'
    shutil.copytree(original, host)
    args[cp] = os.pathsep.join([str(host), *paths[1:]])
    subprocess.run([jdk / 'bin/javac', '--release', '25', '-proc:none', '-cp',
                    str(WORK / 'hosted-sdk.jar') + os.pathsep + args[cp],
                    '-d', host, HERE / 'ExactNativeMetadata.java'], check=True)

    # Keep the exact engine slice on the classpath. Only its blanket preservation
    # changes. Every JDK package and dependency path stays in the argument.
    preserve = next(i for i, arg in enumerate(args) if arg.startswith('-H:Preserve='))
    prefix = '-H:Preserve=path=' + str(WORK / 'contract/preserved-engine.jar') + ','
    if not args[preserve].startswith(prefix):
        raise ValueError('Unexpected native preservation selector')
    args[preserve] = '-H:Preserve=' + args[preserve].removeprefix(prefix)
    feature = next(i for i, arg in enumerate(args) if arg.startswith('--features='))
    args[feature] += ',com.openggf.tools.nativeimage.ExactNativeMetadata'
    args = [arg for arg in args if not arg.startswith(('-J-Xmx', '--parallelism=', '-O'))]
    args = ['-Os', '-J-Xmx5g', '-J-XX:+UseCompactObjectHeaders', '--parallelism=2',
            '-J-Xlog:gc:file=' + str(GC_LOG) + '::filecount=1,filesize=8m', *args]
    path = PROBE / 'probe.args'
    path.write_text(''.join(json.dumps(a) + '\n' for a in args))
    return path


def report():
    rss = subprocess.check_output(['ps', '-A', '-o', 'rss='], text=True)
    peak = max(int(n) for n in rss.split()) / 1024
    print(f'Largest resident process now: {peak:.0f} MiB', flush=True)
    if platform.system() == 'Darwin':
        subprocess.run(['sysctl', 'vm.swapusage'], check=False)
        for line in subprocess.check_output(['vm_stat'], text=True).splitlines():
            if 'compressor' in line or line.startswith(('Pageouts', 'Swapins', 'Swapouts')):
                print(line, flush=True)
    if GC_LOG.exists():
        print('\n'.join(GC_LOG.read_text(errors='replace').splitlines()[-3:]), flush=True)


def qualify():
    # Build the test mod only after analysis so that none of its code can
    # accidentally make a runtime target reachable.
    sys.path.insert(0, str(ROOT / 'tools/modding/native-windows'))
    from build_windows import bootstrap_control
    exe = TARGET / 'OpenGGF'
    with tempfile.TemporaryDirectory() as temp:
        work = Path(temp)
        jar = bootstrap_control(work, next(TARGET.glob('OpenGGF-*-jar-with-dependencies.jar')))
        mods = TARGET / 'mods'
        mods.mkdir()
        control = mods / 'native-bootstrap-control.jar'
        shutil.copyfile(jar, control)
        try:
            subprocess.run([exe, '--check-mods', 'native-bootstrap-control'], check=True, cwd=work)
        finally:
            control.unlink()
            mods.rmdir()
        subprocess.run([exe, '--check-engine', 'boss-rush'], check=True, cwd=work)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--prepare-only', action='store_true')
    options = parser.parse_args()
    jdk = Path(os.environ['JAVA_HOME'])
    if (TARGET / 'OpenGGF').exists() or (TARGET / 'mods').exists():
        raise SystemExit('Use a clean native preparation directory')
    path = prepare(jdk)
    if options.prepare_only:
        print(path)
    else:
        with subprocess.Popen([jdk / 'bin/native-image', '@' + str(path)], cwd=TARGET) as compiler:
            while True:
                try:
                    result = compiler.wait(timeout=60)
                    break
                except subprocess.TimeoutExpired:
                    report()
        report()
        if result:
            raise SystemExit(result)
        qualify()
