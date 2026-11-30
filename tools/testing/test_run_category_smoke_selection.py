"""Regression controls for source impact, disc ownership and smoke budgeting."""
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from smoke_selection import budget, cartridge_requirements, disc_candidates, source_impact


class SmokeSelectionTests(unittest.TestCase):
    def test_changed_types_and_one_hop_dependents_select_across_source_roots(self):
        sources = {
            'src/main/java/a/Core.java': 'package a; class Core {}',
            'src/main/java/a/Direct.java': 'class Direct extends Core {}',
            'src/main/java/a/Far.java': 'class Far extends Direct {}',
            'src/test/java/a/TestDirect.java': 'class TestDirect { a.Core field; }',
            'src/test/java/a/TestDownstream.java': 'class TestDownstream { Direct field; }',
            'src/test/java/a/TestInherited.java': 'class TestInherited extends TestDirect {}',
            'src/test/java/a/TestFar.java': 'class TestFar { Far field; }',
            'src/test/java/a/TestComment.java': 'class TestComment { /* Core */ }',
            'src/test/java/a/Helper.java': 'class Helper { Removed oldType; }',
            'extras/src/test/java/a/TestWithHelper.java': 'class TestWithHelper { Helper field; }',
            'extras/src/test/java/a/TestChanged.java': 'class TestChanged {}',
            'src/test/java/a/TestResource.java': 'class TestResource { String f = "fixture.json"; }',
        }
        with TemporaryDirectory() as temporary:
            root = Path(temporary)
            for path, source in sources.items():
                file = root / path
                file.parent.mkdir(parents=True, exist_ok=True)
                file.write_text(source)
            test_roots = [root / 'src/test/java', root / 'extras/src/test/java']
            inventory = {'a/' + Path(p).name for p in sources if '/Test' in p}
            impact, unmapped, shared, guards = source_impact(root, [
                'src/main/java/a/Core.java',
                'src/main/java/a/Removed.java',
                'extras/src/test/java/a/TestChanged.java',
                'src/test/resources/fixture.json',
            ], test_roots, inventory)
        self.assertEqual([], unmapped)
        self.assertEqual([], shared)
        self.assertEqual([], guards)
        self.assertEqual({
            'a/TestChanged.java': 0, 'a/TestDirect.java': 1,
            'a/TestDownstream.java': 2, 'a/TestWithHelper.java': 2, 'a/TestInherited.java': 2,
            'a/TestResource.java': 1,
        }, impact)

    def test_global_registration_and_unmapped_paths_are_explicit(self):
        with TemporaryDirectory() as temporary:
            root = Path(temporary)
            test_root = root / 'src/test/java'
            test_root.mkdir(parents=True)
            registration = root / 'src/test/resources/META-INF/services/org.junit.jupiter.api.extension.Extension'
            registration.parent.mkdir(parents=True)
            registration.write_text('example.GlobalReset # global reset\n')
            paths = ['src/test/java/example/GlobalReset.java',
                     'src/test/resources/junit-platform.properties',
                     str(registration.relative_to(root)), 'pom.xml',
                     'src/test/resources/dynamic-path.csv',
                     'src/test/resources/fixture.md', 'docs/tutorial.md']
            _, unmapped, shared, guards = source_impact(root, paths, [test_root], set())
        self.assertEqual(sorted(paths[:3]), shared)
        self.assertEqual(sorted(paths[3:-1]), unmapped)

    def test_test_helper_reaches_users_through_multiple_layers(self):
        sources = {
            'Fixture': 'class Fixture {}',
            'Support': 'class Support { Fixture f; }',
            'BaseCase': 'class BaseCase extends Support {}',
            'TestConsumer': 'class TestConsumer extends BaseCase {}',
            'TestUnrelated': 'class TestUnrelated {}',
        }
        with TemporaryDirectory() as temporary:
            root = Path(temporary)
            test_root = root / 'src/test/java'
            test_root.mkdir(parents=True)
            for name, code in sources.items():
                (test_root / (name + '.java')).write_text(code)
            actual = source_impact(root, ['src/test/java/Fixture.java'], [test_root],
                                   {'TestConsumer.java', 'TestUnrelated.java'})
        self.assertEqual(({'TestConsumer.java': 2}, [], [], []), actual)

    def test_cartridge_inventory_includes_inheritance_and_nested_gates(self):
        sources = {
            'Base': '@RequiresRom(SonicGame.SONIC_1) abstract class Base {}',
            'Child': 'class Child extends Base {}',
            'TestMixed': 'class TestMixed extends Child { @RequiresRom(SONIC_3K) class Nested {} }',
            'TestManual': 'class TestManual { void test() { RomTestUtils.ensureSonic2RomAvailable(); } }',
            'TestComment': 'class TestComment { /* @RequiresRom(SONIC_1) */ }',
        }
        with TemporaryDirectory() as temporary:
            root = Path(temporary)
            for name, code in sources.items():
                (root / (name + '.java')).write_text(code)
            actual = cartridge_requirements([root], {'TestMixed.java', 'TestComment.java', 'TestManual.java'})
        self.assertEqual({'TestMixed.java': ['s3k.rom.path', 'sonic1.rom.path'],
                          'TestManual.java': ['sonic2.rom.path']}, actual)

    def test_disc_policy_matches_exact_enclosing_classes(self):
        policy = {'rules': [
            {'match': 'a.TestDisc$Region#usesMedia', 'allowed_when_absent': 'soniccd_media'},
            {'match': 'a.TestRom#usesRom', 'allowed_when_absent': None},
            {'match': 'a.TestExcluded#usesDisc', 'allowed_when_absent': 'soniccd_disc'},
        ]}
        self.assertEqual({'a/TestDisc.java'}, disc_candidates(
            policy, {'a/TestDisc.java', 'a/TestDiscUtility.java', 'a/TestRom.java'}))

    def test_budget_keeps_edited_and_disc_classes_and_names_every_deferment(self):
        ranks = {'edited': 0, 'disc': 1, 'direct': 1, 'dependent': 2, 'extra': 3}
        chosen, deferred = budget(ranks, {'disc'}, 282, False, 50)
        self.assertEqual(['edited', 'disc'], chosen)
        self.assertEqual(['dependent', 'direct', 'extra'], deferred)
        self.assertEqual(([], sorted(ranks)), budget(ranks, {'disc'}, 282, True, 50))

    def test_disc_priority_requires_available_media(self):
        ranks = {'a-cartridge': 1, 'z-disc': 1}
        self.assertEqual((['a-cartridge'], ['z-disc']),
                         budget(ranks, {'z-disc'}, 278, False, 50, disc_available=False))

    def test_shared_fallback_spreads_budget_across_owner_categories(self):
        ranks = dict.fromkeys(('a-first', 'a-second', 'b-first', 'z-disc'), 3)
        groups = {'a-first': 'audio', 'a-second': 'audio',
                  'b-first': 'content', 'z-disc': 'gameplay'}
        chosen, deferred = budget(ranks, {'z-disc'}, 276, False, 50, fallback_groups=groups)
        self.assertEqual(['a-first', 'b-first'], chosen)
        self.assertEqual(['a-second', 'z-disc'], deferred)
