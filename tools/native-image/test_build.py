"""Native toolchain/platform safety controls; no compiler process or downloads."""
import tempfile
from pathlib import Path
import unittest
from zipfile import ZipFile
from build import build, check_toolchain, compile_prepared, native_dependencies, compiler_options, write_engine_jar, VERSION
from build import image_modules, reflection_metadata, verify_master_discovery, DNS_PROVIDER_MODULE, DNS_CONTEXT_FACTORY
import json
from unittest.mock import patch
import os
from toolchain import ASSETS

class NativeBuildTests(unittest.TestCase):
    def test_image_input_keeps_only_packed_host_catalogs(self):
        with tempfile.TemporaryDirectory() as temp:
            classes, engine = Path(temp) / 'classes', Path(temp) / 'engine.jar'
            kept = {'i18n/openggf-host-catalog.list', 'other/source/example.arb', 'com/openggf/Engine.class'}
            for name in kept | {'i18n/catalogs.list', 'i18n/source/ui.arb', 'i18n/locales/ja.arb'}:
                (classes / name).parent.mkdir(parents=True, exist_ok=True)
                (classes / name).write_bytes(b'test')
            (classes / 'i18n/catalogs.json').write_bytes(b'{"packed":true}')
            write_engine_jar(classes, engine)
            with ZipFile(engine) as jar:
                self.assertEqual(kept | {'i18n/catalogs.json'}, set(jar.namelist()))
                self.assertEqual(b'{"packed":true}', jar.read('i18n/catalogs.json'))

    def test_platform_recipes_and_heap_override(self):
        for system in ('Darwin', 'Linux', 'Windows', 'FreeBSD'):
            with self.subTest(system=system), patch('build.platform.system', return_value=system):
                with patch.dict(os.environ, {}, clear=True):
                    options = compiler_options()
                self.assertEqual(system == 'Darwin', '-Os' in options)
                self.assertFalse(any(option.startswith('-O') and option != '-Os' for option in options))
                self.assertEqual(system == 'Darwin', '-J-XX:+UseCompactObjectHeaders' in options)
                self.assertEqual(['-J-Xmx14g' if system == 'Darwin' else '-J-Xmx8g'],
                                 [option for option in options if option.startswith('-J-Xmx')])
                # native-image selects ParallelGC itself; a second collector stops the JVM starting.
                self.assertIn('-J-XX:-UseParallelGC', options)
                self.assertEqual(['-J-XX:+UseSerialGC' if system == 'Darwin' else '-J-XX:+UseG1GC'],
                                 [option for option in options if option.startswith('-J-XX:+Use') and option.endswith('GC')])
                self.assertEqual(system == 'Darwin', '-J-XX:SweeperThreshold=100' in options)
                self.assertIn('-J-XX:ActiveProcessorCount=3', options)
                self.assertIn('--parallelism=2', options)
                with patch.dict(os.environ, {'OPENGGF_NATIVE_IMAGE_HEAP': '10g'}, clear=True):
                    overridden = compiler_options()
                self.assertEqual([option for option in options if not option.startswith('-J-Xmx')],
                                 [option for option in overridden if not option.startswith('-J-Xmx')])
                self.assertIn('-J-Xmx10g', overridden)

    def test_compile_stage_reuses_the_prepared_recipe(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            graal, output = root / 'jdk', root / 'target'
            (graal / 'jmods').mkdir(parents=True)
            with ZipFile(graal / 'jmods/org.graalvm.nativeimage.jmod', 'w') as module:
                module.writestr('classes/Stub.class', b'test')
            (graal / 'release').write_text(f'IMPLEMENTOR="GraalVM Community"\nGRAALVM_VERSION="{VERSION.split("+")[0]}"\n')
            with self.assertRaisesRegex(ValueError, 'Prepare the native build'):
                compile_prepared(graal, output)
            argfile = output / 'native-mods/native-image.args'
            argfile.parent.mkdir(parents=True)
            argfile.write_text('"prepared arguments"\n')
            # An intervening Maven compile clears the packed catalog. A failed
            # attempt to prepare again must leave the last recipe usable.
            with self.assertRaisesRegex(ValueError, 'packed host catalogs'):
                build(graal, root / 'classes', '', output, compile_image=False)
            self.assertEqual('"prepared arguments"\n', argfile.read_text())
            with patch('build.run') as launch:
                compile_prepared(graal, output)
                executable = 'native-image.cmd' if os.name == 'nt' else 'native-image'
                launch.assert_called_once_with([graal / 'bin' / executable, '@' + str(argfile)], output)

    def test_all_release_targets_have_distinct_pinned_archives(self):
        self.assertEqual({('Linux', 'x86_64'), ('Linux', 'aarch64'), ('Windows', 'AMD64'), ('Darwin', 'arm64')}, set(ASSETS))
        self.assertEqual(len(ASSETS), len({name for name, _ in ASSETS.values()}))
        for _, checksum in ASSETS.values(): self.assertRegex(checksum, r'^[0-9a-f]{64}$')

    def test_native_analysis_excludes_the_transitive_ffm_core(self):
        paths = ['deps/lwjgl-3.4.1.jar', 'deps/lwjgl-opengl-3.4.1.jar', 'deps/lwjgl-3.4.1-unsafe.jar']
        self.assertEqual(['deps/lwjgl-3.4.1-unsafe.jar', 'deps/lwjgl-opengl-3.4.1.jar'],
                         native_dependencies(os.pathsep.join(paths)).split(os.pathsep))
        with self.assertRaisesRegex(ValueError, 'unsafe core'):
            native_dependencies(os.pathsep.join(paths[:2]))

    def test_closed_world_and_oracle_toolchains_are_refused(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            for implementor, version in [('Oracle Corporation', VERSION.split('+')[0]), ('GraalVM Community', '25.3.4.1')]:
                (root / 'release').write_text(f'IMPLEMENTOR="{implementor}"\nGRAALVM_VERSION="{version}"\n')
                with self.assertRaisesRegex(ValueError, 'no closed-world fallback'): check_toolchain(root)
            (root / 'release').write_text(f'IMPLEMENTOR="GraalVM Community"\nGRAALVM_VERSION="{VERSION.split("+")[0]}"\n')
            check_toolchain(root)

    def test_catalogue_recipe_includes_https_handler_and_ec_provider(self):
        self.assertIn('jdk.crypto.ec', image_modules(set()))
        entries = {entry['name']: entry for entry in json.loads(reflection_metadata())}
        handler = entries['sun.net.www.protocol.https.Handler']
        self.assertIn({'name': '<init>', 'parameterTypes': []}, handler['methods'])

    def test_master_discovery_provider_is_in_every_recipe(self):
        modules = image_modules({'java.net.http'})
        self.assertIn(DNS_PROVIDER_MODULE, modules)
        self.assertIn('java.logging', modules)
        reflect = reflection_metadata()
        self.assertIn(DNS_CONTEXT_FACTORY, {entry['name'] for entry in json.loads(reflect)})
        self.assertIn('sun.net.www.protocol.jar.Handler', {entry['name'] for entry in json.loads(reflect)})
        arguments = ['--add-modules=' + ','.join(sorted(modules))]
        verify_master_discovery(arguments, reflect)
        # Broken cases: a recipe without the module or the factory entry is refused.
        with self.assertRaisesRegex(ValueError, DNS_PROVIDER_MODULE):
            verify_master_discovery(['--add-modules=java.logging,java.net.http'], reflect)
        with self.assertRaisesRegex(ValueError, DNS_CONTEXT_FACTORY):
            verify_master_discovery(arguments, '[{"name":"sun.net.www.protocol.jar.Handler"}]')

if __name__ == '__main__': unittest.main()
