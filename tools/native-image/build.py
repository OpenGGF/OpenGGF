#!/usr/bin/env python3
"""Default native build, originating in the 2026-10-27 native code-mod promotion.

Inputs: Java 25 classes, runtime classpath, bundled mods and the pinned Community
JDK. Generates exact-byte API/service retention, audits it, then builds one image.
Friends packaging calls this same recipe with extra mod-reference inputs.
"""
import argparse
import json
import os
import platform
from pathlib import Path
import shutil
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[2]
from toolchain import VERSION
from runtime_control import compile_bootstrap_control
IMPLEMENTATION_ROOTS = (
    'com.openggf.game.GameModule',
    'com.openggf.game.mutators.PreparedMutatorConfiguration',
    'com.openggf.game.mutators.TransientMutatorPolicySource',
    'com.openggf.game.session.WorldSessionPolicyProvider',
    'com.openggf.game.session.WorldSessionPolicyState',
)
# Master discovery (MasterClient.connect with a bare host name) uses the JDK's JNDI DNS
# provider. Computed modules only scan java.*, and -H:Preserve retains classes by package,
# so the provider module and its reflectively created factory are named explicitly.
DNS_PROVIDER_MODULE = 'jdk.naming.dns'
DNS_CONTEXT_FACTORY = 'com.sun.jndi.dns.DnsContextFactory'
JDK_PACKAGES = {
    'java.lang', 'java.lang.invoke', 'java.lang.runtime', 'java.lang.reflect',
    'java.util', 'java.util.function', 'java.util.stream', 'java.nio.charset',
    'java.nio.file', 'java.io',
}

def run(command, cwd=ROOT):
    subprocess.run(list(map(str, command)), cwd=cwd, check=True)


def check_toolchain(graal):
    release = dict(line.split('=', 1) for line in (graal / 'release').read_text().splitlines() if '=' in line)
    if (release.get('IMPLEMENTOR', '').strip('"') != 'GraalVM Community'
            or release.get('GRAALVM_VERSION', '').strip('"') != VERSION.split('+')[0]):
        raise ValueError(f'Native mods require GraalVM Community {VERSION}; no closed-world fallback')


def native_dependencies(dependencies):
    # Other LWJGL modules transitively request the ordinary core. Native images
    # use upstream's JNI/Unsafe core; never let the FFM multi-release core win.
    dependency_paths = dependencies.split(os.pathsep)
    unsafe = [p for p in dependency_paths if Path(p).name.startswith('lwjgl-') and Path(p).name.endswith('-unsafe.jar')]
    if len(unsafe) != 1: raise ValueError('Native build requires exactly one upstream LWJGL unsafe core')
    regular = Path(unsafe[0]).name.removesuffix('-unsafe.jar') + '.jar'
    dependency_paths = [p for p in dependency_paths if Path(p).name != regular and p not in unsafe]
    dependencies = os.pathsep.join([*unsafe, *dependency_paths])
    return dependencies


def reflection_metadata(rewind=()):
    entries = [{'name': 'sun.net.www.protocol.jar.Handler', 'allDeclaredConstructors': True},
               # URL looks this up by name. Preserve the no-argument constructor for
               # self-contained images even with runtime class loading enabled.
               {'name': 'sun.net.www.protocol.https.Handler', 'methods': [{'name': '<init>', 'parameterTypes': []}]},
               {'name': DNS_CONTEXT_FACTORY, 'allDeclaredConstructors': True}]
    entries.extend(rewind)
    # These records are consumed by Jackson, outside the creator API preservation closure.
    for name in ('ModCatalogue', 'ModCatalogue$Legacy', 'ModCatalogue$Gallery', 'ModCatalogue$Official', 'ModCatalogue$Release', 'ModCatalogue$Kind',
                 'ModCatalogue$Listing', 'ModCatalogue$Screenshot', 'CatalogueStore$Library', 'CatalogueStore$Copy'):
        entries.append({'name': 'com.openggf.mods.catalogue.' + name, 'allDeclaredConstructors': True,
                        'allDeclaredMethods': True, 'allDeclaredFields': True})
    return json.dumps(entries, separators=(',', ':')) + '\n'


def image_modules(computed):
    # Time Attack also consumes java.net.http; master discovery needs the JNDI DNS provider.
    return {'java.logging', 'jdk.crypto.ec', DNS_PROVIDER_MODULE, *computed}


def verify_master_discovery(arguments, reflect_json):
    """Refuse a recipe that lost the DNS provider master discovery needs at run time."""
    modules = [module for argument in arguments if argument.startswith('--add-modules=')
               for module in argument.removeprefix('--add-modules=').split(',')]
    if DNS_PROVIDER_MODULE not in modules:
        raise ValueError(f'Native image omits {DNS_PROVIDER_MODULE}; master discovery would fail')
    if DNS_CONTEXT_FACTORY not in {entry.get('name') for entry in json.loads(reflect_json)}:
        raise ValueError(f'Native reflection metadata omits {DNS_CONTEXT_FACTORY}')


def compile_prepared(graal, output):
    graal, output = graal.resolve(), output.resolve()
    check_toolchain(graal)
    argfile = output / 'native-mods/native-image.args'
    if not argfile.is_file():
        raise ValueError('Prepare the native build before compiling its image')
    run([graal / ('bin/native-image.cmd' if os.name == 'nt' else 'bin/native-image'), '@' + str(argfile)], output)


def write_engine_jar(classes, engine):
    # The development classpath has both representations after Maven package.
    # Keep the compiler input consistent with the distributed host jars.
    with zipfile.ZipFile(engine, 'w', zipfile.ZIP_DEFLATED) as jar:
        for path in sorted(classes.rglob('*')):
            if not path.is_file():
                continue
            name = path.relative_to(classes).as_posix()
            if name == 'i18n/catalogs.list' or (name.startswith('i18n/') and name.endswith('.arb')):
                continue
            jar.write(path, name)


def compiler_options():
    macos = platform.system() == 'Darwin'
    heap = os.environ.get('OPENGGF_NATIVE_IMAGE_HEAP', '14g' if macos else '8g')
    options = ['-J-Xmx' + heap, '-J-XX:-UseParallelGC', '-J-XX:ActiveProcessorCount=3', '--parallelism=2']
    if not macos:
        return [*options, '-J-XX:+UseG1GC']
    # The free Mac has 7 GiB and the compiler keeps 5.4 GiB of live data, so
    # each full collection drags the whole heap through macOS's memory
    # compressor for minutes. Give garbage somewhere to sit and
    # collect only the young generation. G1's concurrent marking has the same
    # cost. The code cache otherwise requests full collections of its own.
    # These flags change the JVM running the compiler, never the game.
    return ['-Os', *options, '-J-XX:+UseSerialGC', '-J-Xmn1200m', '-J-XX:+UseCompactObjectHeaders',
            '-J-XX:SweeperThreshold=100', '-J-XX:MetaspaceSize=1g']


def build(graal, classes, dependencies, output, mods=None, compile_image=True):
    graal, classes, output = graal.resolve(), classes.resolve(), output.resolve()
    check_toolchain(graal)
    # Maven compile clears the packed file. Keep the last preparation usable in that case.
    if not (classes / 'i18n/catalogs.json').is_file():
        raise ValueError('Missing packed host catalogs. Run Maven package before preparing a native image.')
    work = output / 'native-mods'
    if work.exists(): shutil.rmtree(work)
    work.mkdir(parents=True)
    suffix = '.exe' if os.name == 'nt' else ''
    java, javac = (graal / ('bin/' + tool + suffix) for tool in ('java', 'javac'))
    sdk = work / 'hosted-sdk.jar'
    with zipfile.ZipFile(graal / 'jmods/org.graalvm.nativeimage.jmod') as module, zipfile.ZipFile(sdk, 'w') as jar:
        for name in module.namelist():
            if name.startswith('classes/') and name.endswith('.class'):
                jar.writestr(name.removeprefix('classes/'), module.read(name))
    engine = work / 'engine-input.jar'
    write_engine_jar(classes, engine)
    host = work / 'host-classes'
    host.mkdir()
    sources = sorted(Path(__file__).parent.glob('*.java'))
    sources += [ROOT / 'tools/modding/native-feasibility/NativeModRegistrationProbe.java',
                ROOT / 'tools/modding/native-windows/ExperimentalEngineBootCheck.java',
                ROOT / 'tools/modding/native-linux/NativeGameplayCheck.java',
                ROOT / 'tools/modding/native-linux/NativeSceneInspection.java']
    dependencies = native_dependencies(dependencies)
    cp = os.pathsep.join((str(classes), dependencies))
    javac_args = ['--release', '25', '-cp', cp + os.pathsep + str(sdk), '-d', str(host), *map(str, sources)]
    javac_file = work / 'javac.args'
    javac_file.write_text('\n'.join(json.dumps(a) for a in javac_args), encoding='utf-8')
    run([javac, '@' + str(javac_file)])
    host_cp = str(host) + os.pathsep + cp
    launch = [java, '--enable-native-access=ALL-UNNAMED', '-cp', host_cp]
    run([*launch, 'com.openggf.tools.NativeModMemberContractTest', work / 'fixtures'])
    scan = work / 'mods'
    scan.mkdir()
    for directory in (output / 'bundled', mods):
        if directory is not None and directory.is_dir():
            for jar in directory.glob('*.jar'): shutil.copy2(jar, scan / jar.name)
    # The three bundled mods don't exercise all the JDK packages used by external mods.
    # Scan a separate mod for the same --jdk-members contract. Never put its classes
    # on native_cp, where the compiler would see the calls before runtime loading.
    control = compile_bootstrap_control(work, javac, cp)
    with zipfile.ZipFile(scan / 'native-jdk-calls.jar', 'x') as jar:
        for path in sorted(control.rglob('*.class')):
            jar.write(path, path.relative_to(control))
    contract = work / 'contract'
    run([*launch, 'com.openggf.tools.NativeModMemberContract', engine, scan, contract,
         *('--implementation-root=' + root for root in IMPLEMENTATION_ROOTS), '--service-factories', '--jdk-members'])
    run([*launch, 'com.openggf.tools.NativeModMemberAudit', contract / 'members.tsv'])
    shutil.copy2(contract / 'members.tsv', host / 'native-mod-members.tsv')
    shutil.copy2(contract / 'members.tsv', output / 'native-mod-members.tsv')
    metadata = work / 'metadata'
    metadata.mkdir()
    rewind = work / 'rewind-reflection.json'
    run([*launch, 'com.openggf.tools.NativeRewindMetadata', engine, rewind])
    run([*launch, 'com.openggf.tools.nativeimage.NativeReflectionAudit',
         rewind, host / 'native-reflection.json'])
    reflect_json = reflection_metadata(json.loads(rewind.read_text(encoding='utf-8')))
    (metadata / 'reflect-config.json').write_text(reflect_json)
    packages = JDK_PACKAGES | set((contract / 'jdk-preserve-packages.txt').read_text().splitlines())
    retained_paths = [str(contract / 'preserved-engine.jar'),
                      *(contract / 'dependency-preserve-paths.txt').read_text().splitlines()]
    preserve = ','.join('path=' + p for p in retained_paths) + ',' + ','.join('package=' + p for p in sorted(packages))
    # Keep the prepared image input immutable across the separate CI stages.
    native_cp = os.pathsep.join((str(host), str(contract / 'preserved-engine.jar'), str(engine), dependencies))
    # Preserve requests are resolved before ordinary reachability resolves modules.
    # Include the owning JDK modules.
    computed = set()
    requested_paths = {p.replace('.', '/') for p in packages}
    for module in (graal / 'jmods').glob('java.*.jmod'):
        with zipfile.ZipFile(module) as contents:
            if any(name.startswith('classes/') and name.endswith('.class')
                   and name.removeprefix('classes/').rsplit('/', 1)[0] in requested_paths
                   for name in contents.namelist()):
                computed.add(module.stem)
    modules = image_modules(computed)
    # The 16 GiB Linux/Windows runners can afford default -O2 and an 8 GiB heap.
    # Two workers / three active processors bound compiler and G1 overhead;
    # Linux -O2 qualification with these limits peaked at 9.14 GiB RSS.
    arguments = ['--enable-native-access=ALL-UNNAMED', '-march=compatibility',
        *compiler_options(),
        '--add-modules=' + ','.join(sorted(modules)), '--initialize-at-run-time=org.lwjgl,java.awt,javax.swing,sun.awt,sun.java2d',
        # Preserve Java members, without blanket JNI exports of every member.
        # Actual JNI users (including LWJGL) retain their normal JNI metadata.
        '-H:+UnlockExperimentalVMOptions', '-H:+RuntimeClassLoading', '-H:-PreserveIncludesJNI', '-H:Preserve=' + preserve,
        r'-H:IncludeResources=com/openggf/.*\.class|META-INF/openggf/bundled-mods.json|native-mod-members.tsv|native-reflection.json',
        '-H:ConfigurationFileDirectories=' + str(metadata),
        '-J--add-exports=org.graalvm.nativeimage.builder/com.oracle.svm.core.hub=ALL-UNNAMED',
        '-J--add-exports=org.graalvm.nativeimage.shared/com.oracle.svm.shared.option=ALL-UNNAMED',
        '--features=com.openggf.tools.nativeimage.NativeModFeature', '-cp', native_cp,
        'com.openggf.tools.nativeimage.NativeEngine', str(output / 'OpenGGF')]
    verify_master_discovery(arguments, reflect_json)
    argfile = work / 'native-image.args'
    argfile.write_text('\n'.join(json.dumps(a) for a in arguments), encoding='utf-8')
    notices = output / 'native-licenses/GraalVM'
    if notices.exists(): shutil.rmtree(notices)
    notices.mkdir(parents=True)
    for name in ('LICENSE.txt', 'THIRD_PARTY_LICENSE.txt'): shutil.copy2(graal / name, notices / name)
    shutil.copytree(graal / 'legal', notices / 'legal')
    (notices / 'SOURCE.txt').write_text('GraalVM Community ' + VERSION + '\nhttps://github.com/oracle/graal/tree/graal-25.4.4.1.1\nhttps://github.com/graalvm/graalvm-ce-builds/releases/tag/graal-25.4.4.1.1\n')
    if compile_image:
        compile_prepared(graal, output)

if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--graal', type=Path, default=Path(os.environ.get('JAVA_HOME', '')))
    parser.add_argument('--classes', type=Path, default=ROOT / 'target/classes')
    parser.add_argument('--classpath', type=Path, default=ROOT / 'target/native-runtime-classpath.txt')
    parser.add_argument('--output', type=Path, default=ROOT / 'target')
    parser.add_argument('--mods', type=Path)
    stages = parser.add_mutually_exclusive_group()
    stages.add_argument('--stage', choices=('all', 'prepare', 'compile'), default='all')
    stages.add_argument('--prepare-only', action='store_true', help='compatibility alias for --stage prepare')
    args = parser.parse_args()
    if args.stage == 'compile':
        compile_prepared(args.graal, args.output)
    else:
        build(args.graal, args.classes, args.classpath.read_text().strip(), args.output, args.mods,
              args.stage == 'all' and not args.prepare_only)
