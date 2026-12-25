"""Offline contributor behavior; ICU grammar remains owned by the Java runtime."""
import contextlib
import hashlib
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest import mock

import catalogs


class CatalogToolTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name) / 'i18n'
        (self.root / 'source').mkdir(parents=True)
        self.source = {
            '@@locale': 'en',
            'action.save': 'Save',
            '@action.save': {'description': 'Commit the pending settings.'},
            'item.count': '{count, plural, one {# item} other {# items}}',
            '@item.count': {'description': 'Number of items.', 'placeholders': {'count': {'type': 'int'}}},
            'legal.notice': 'An independent project.',
            '@legal.notice': {'description': 'Legal meaning must be reviewed.', 'x-openggf': {'critical': True}},
        }
        self.write(self.root / 'source' / 'core.arb', self.source)

    @staticmethod
    def write(path, value):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')

    def command(self, *args):
        stdout, stderr = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(stderr):
            code = catalogs.main(['--root', str(self.root), *args])
        return code, stdout.getvalue(), stderr.getvalue()

    def init(self, tag='fr', name='Français'):
        code, out, error = self.command('init', tag, '--name', name)
        self.assertEqual(0, code, error)
        return self.root / 'locales' / f'{catalogs.canonical_tag(tag)}.arb'

    def translate(self, path, message='action.save', pattern='Enregistrer', origin='human'):
        document = catalogs.read_json(path)
        document[message] = pattern
        document['@' + message]['x-openggf']['origin'] = origin
        self.write(path, document)

    def report(self, tag='fr'):
        return catalogs.inspect(self.root)[1][tag]

    def test_init_adds_one_catalog_with_open_language_script_and_region_tag_and_no_java(self):
        marker = self.root / 'Engine.java'
        marker.write_text('unchanged', encoding='utf-8')
        before = set(self.root.rglob('*'))
        path = self.init('sr-latn-rs', 'Srpski (latinica)')
        document = catalogs.read_json(path)
        self.assertEqual('sr-Latn-RS', document['@@locale'])
        self.assertEqual('Srpski (latinica)', document['@@name'])
        self.assertEqual('community draft', document['@@quality'])
        self.assertEqual('', document['action.save'])
        stamp = document['@action.save']['x-openggf']
        self.assertRegex(stamp['sourceHash'], r'^[0-9a-f]{64}$')
        self.assertEqual('human', stamp['origin'])
        self.assertFalse(stamp['reviewed'])
        self.assertEqual('unchanged', marker.read_text())
        self.assertEqual({self.root / 'locales', path}, set(self.root.rglob('*')) - before)
        self.assertNotEqual(0, self.command('init', 'sr-Latn-RS', '--name', 'Overwrite')[0])

    def test_fingerprint_uses_exact_utf8_description_and_sorted_placeholder_contract(self):
        metadata = {'description': 'Greeting', 'placeholders': {'z': {'type': 'int'}, 'name': {}}}
        expected = hashlib.sha256('Hi {name}\nGreeting\nname:String\nz:int'.encode('utf-8')).hexdigest()
        self.assertEqual(expected, catalogs.source_fingerprint('Hi {name}', metadata))
        self.assertNotEqual(expected, catalogs.source_fingerprint('Hi {name}', {**metadata, 'description': 'New note'}))

    def test_partial_catalog_status_counts_missing_and_does_not_count_copied_english(self):
        path = self.init()
        self.translate(path)
        self.translate(path, 'item.count', self.source['item.count'])
        report = self.report()
        self.assertEqual(1, report.usable)
        self.assertEqual(1, report.identical)
        self.assertEqual(1, report.missing)
        code, output, error = self.command('check')
        self.assertEqual(0, code, error)
        self.assertIn('ICU', output)
        self.assertIn('English-identical', output)

    def test_source_revision_becomes_stale_until_deliberate_stamp_and_review_is_cleared(self):
        path = self.init()
        self.translate(path)
        self.assertEqual(0, self.command('review', 'fr', '--reviewer', 'Camille', '--ids', 'action.save')[0])
        self.source['@action.save']['description'] = 'Revised source meaning.'
        self.write(self.root / 'source' / 'core.arb', self.source)
        self.assertEqual(1, self.report().stale)
        self.assertEqual(0, self.command('stamp', 'fr', '--ids', 'action.save')[0])
        stamp = catalogs.read_json(path)['@action.save']['x-openggf']
        self.assertFalse(stamp['reviewed'])
        self.assertNotIn('translationHash', stamp)
        self.assertNotIn('reviewer', stamp)
        self.assertEqual(1, self.report().usable)

    def test_review_records_exact_pattern_and_keeps_machine_origin_and_critical_fallback(self):
        path = self.init()
        self.translate(path, 'legal.notice', 'Un projet indépendant.', 'claude-haiku-5-5')
        self.assertEqual(1, self.report().unreviewed_critical)
        self.assertEqual(0, self.command('review', 'fr', '--reviewer', 'Camille', '--ids', 'legal.notice')[0])
        document = catalogs.read_json(path)
        stamp = document['@legal.notice']['x-openggf']
        self.assertEqual('claude-haiku-5-5', stamp['origin'])
        self.assertEqual('Camille', stamp['reviewer'])
        self.assertEqual(hashlib.sha256(document['legal.notice'].encode('utf-8')).hexdigest(), stamp['translationHash'])
        self.assertEqual(1, self.report().reviewed)
        document['legal.notice'] = 'Une nouvelle traduction.'
        self.write(path, document)
        report = self.report()
        self.assertEqual(0, report.reviewed)
        self.assertEqual(1, report.review_invalidated)
        self.assertEqual(1, report.unreviewed_critical)

    def test_duplicate_json_keys_invalid_utf8_unknown_ids_and_nonstring_shapes_fail(self):
        path = self.init()
        original = path.read_bytes()
        bad = [
            b'{"@@locale":"fr","@@locale":"de"}',
            b'{"@@locale":"fr","@@name":"\xff"}',
            json.dumps({'@@locale': 'fr', '@@name': 'Français', '@@quality': 'community draft', 'unknown.id': 'Bonjour'}).encode(),
            json.dumps({'@@locale': 'fr', '@@name': 4}).encode(),
            original.replace(b'"action.save": ""', b'"action.save": []'),
            original.replace(b'"reviewed": false', b'"reviewed": "false"'),
        ]
        for payload in bad:
            with self.subTest(payload=payload[:80]):
                path.write_bytes(payload)
                self.assertNotEqual(0, self.command('check')[0])
        path.write_bytes(original)
        self.assertEqual(0, self.command('check')[0])

    def test_source_fragments_cannot_duplicate_ids_or_orphan_metadata(self):
        self.write(self.root / 'source' / 'duplicate.arb', {'@@locale': 'en', 'action.save': 'Duplicate'})
        self.assertNotEqual(0, self.command('check')[0])

    def test_placeholder_contract_metadata_has_string_types_and_json_rejects_surrogates(self):
        self.source['@item.count']['placeholders']['count']['type'] = []
        self.write(self.root / 'source' / 'core.arb', self.source)
        self.assertNotEqual(0, self.command('check')[0])
        self.source['@item.count']['placeholders']['count']['type'] = 'int'
        self.source['item.count'] = '{owner}: {count, plural, one {# item} other {# items}}'
        self.source['@item.count']['placeholders'] = {'owner': {'type': 'text'}, 'count': {'type': 'int'}}
        self.write(self.root / 'source' / 'core.arb', self.source)
        self.assertNotEqual(0, self.command('check')[0], 'every placeholder is checked, not only the last')
        self.source['@item.count']['placeholders']['owner']['type'] = 'String'
        self.write(self.root / 'source' / 'core.arb', self.source)
        path = self.init()
        path.write_bytes(b'{"@@locale":"fr","@@name":"\\ud800"}')
        self.assertNotEqual(0, self.command('check')[0])

    def test_review_refuses_empty_entries_and_stamp_cannot_relabel_a_machine_origin(self):
        path = self.init()
        before = path.read_bytes()
        self.assertNotEqual(0, self.command('review', 'fr', '--reviewer', 'Camille', '--ids', 'legal.notice')[0])
        self.assertEqual(before, path.read_bytes(), 'failed review must not partially publish edits')
        self.translate(path, origin='claude-haiku-5-5')
        before = path.read_bytes()
        self.assertNotEqual(0, self.command('stamp', 'fr', '--origin', 'human', '--ids', 'action.save')[0])
        self.assertEqual(before, path.read_bytes())
        self.write(self.root / 'source' / 'duplicate.arb', {'@@locale': 'en', '@missing.id': {}})
        self.assertNotEqual(0, self.command('check')[0])

    def test_invalid_provenance_hash_shapes_and_fallback_cycles_fail(self):
        path = self.init()
        self.translate(path)
        original = catalogs.read_json(path)
        for key, value in [('sourceHash', 'wrong'), ('origin', 'machine'), ('reviewed', 1)]:
            document = json.loads(json.dumps(original))
            document['@action.save']['x-openggf'][key] = value
            self.write(path, document)
            self.assertNotEqual(0, self.command('check')[0])
        original['@@parents'] = ['fr']
        self.write(path, original)
        self.assertNotEqual(0, self.command('check')[0])

    def test_quick_checks_do_not_parse_icu_and_runtime_uses_the_queued_java_authority(self):
        path = self.init()
        self.translate(path, pattern='{not valid ICU')
        self.assertEqual(0, self.command('check')[0])
        with mock.patch.object(catalogs.subprocess, 'run', return_value=mock.Mock(returncode=7)) as run:
            code, _, _ = self.command('check', '--runtime')
        self.assertEqual(7, code)
        args = run.call_args.args[0]
        self.assertTrue(any(str(argument).endswith('tools/testing/maven_queue.py') for argument in args))
        self.assertIn('compile', args)
        self.assertIn('exec:java', args)
        self.assertIn('-Dexec.mainClass=com.openggf.i18n.CatalogTool', args)
        self.assertNotIn('test', args)

    def test_status_is_read_only_and_reports_new_source_ids(self):
        path = self.init()
        before = path.read_bytes()
        self.source['action.new'] = 'New action'
        self.source['@action.new'] = {'description': 'Added later.'}
        self.write(self.root / 'source' / 'core.arb', self.source)
        code, output, error = self.command('status', 'fr', '--details')
        self.assertEqual(0, code, error)
        self.assertIn('action.new', output)
        self.assertEqual(before, path.read_bytes())

    def test_warn_gaps_applies_parent_fallback_and_emits_non_blocking_warnings(self):
        es = self.init('es', 'Español')
        self.translate(es, 'action.save', 'Guardar')
        self.translate(es, 'item.count', '{count, plural, one {# elemento} other {# elementos}}')
        es_419 = self.init('es-419', 'Español (Latinoamérica)')
        doc = catalogs.read_json(es_419)
        doc['@@parents'] = ['es']
        doc['action.save'] = 'Grabar'
        self.write(es_419, doc)
        code, output, error = self.command('warn-gaps', '--ci-annotations')
        self.assertEqual(0, code, error)
        self.assertIn('::warning title=Translation gaps::', output)
        # es-419 inherits item.count from es, so both only miss legal.notice (1 missing, not 2).
        self.assertIn('es-419  :    2/3', output)
        self.assertIn('missing=1', output)


    def test_default_check_and_warn_gaps_also_cover_every_first_party_mod_catalog(self):
        repo = Path(self.temp.name) / 'repo'
        host = repo / 'src/main/resources/i18n'
        self.write(host / 'source' / 'core.arb', self.source)
        mod = repo / 'examples/ring-lab/src/main/resources/i18n'
        self.write(mod / 'source' / 'mod.arb', {'@@locale': 'en', 'mod.name': 'Ring Lab'})
        self.write(mod / 'locales' / 'de.arb', {'@@locale': 'de', '@@name': 'Deutsch', '@@quality': 'machine',
                                                'unknown.id': 'x'})
        (repo / 'examples/no-catalog/src').mkdir(parents=True)
        # A bundled mod outside examples/ is found through pom.xml's openggf.bundled.mods list.
        (repo / 'pom.xml').write_text('<openggf.bundled.mods>\n  racing/time-trial,\n  examples/ring-lab\n'
                                      '</openggf.bundled.mods>', encoding='utf-8')
        (repo / 'racing/unbundled/src/main/resources/i18n/source').mkdir(parents=True)
        racing = repo / 'racing/time-trial/src/main/resources/i18n'
        self.write(racing / 'source' / 'mod.arb', {'@@locale': 'en', 'mod.name': 'Time Trial'})
        self.write(racing / 'locales' / 'fr.arb', {'@@locale': 'fr', '@@name': 'Français', '@@quality': 'machine',
                                                   'unknown.lap': 'x'})
        stdout, stderr = io.StringIO(), io.StringIO()
        with mock.patch.object(catalogs, 'REPO_ROOT', repo), mock.patch.object(catalogs, 'DEFAULT_ROOT', host), \
                contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(stderr):
            self.assertEqual(2, catalogs.main(['check']))
            self.assertIn('unknown message unknown.id', stderr.getvalue())
            self.assertIn(str(mod.resolve()), stdout.getvalue())
            self.assertIn('unknown message unknown.lap', stderr.getvalue())
            self.assertIn(str(racing.resolve()), stdout.getvalue())
            self.assertNotIn('unbundled', stdout.getvalue())
            self.write(racing / 'locales' / 'fr.arb', {'@@locale': 'fr', '@@name': 'Français', '@@quality': 'machine'})
            self.write(mod / 'locales' / 'de.arb', {'@@locale': 'de', '@@name': 'Deutsch', '@@quality': 'machine'})
            self.assertEqual(0, catalogs.main(['check']))
            self.assertEqual(0, catalogs.main(['warn-gaps']))
            # An explicit --root checks only that catalog.
            self.assertEqual(0, catalogs.main(['--root', str(mod), 'check']))

    def test_mods_without_a_language_are_reported_and_one_runtime_job_covers_every_catalog(self):
        repo = Path(self.temp.name) / 'repo'
        host, mod, bare = (repo / project / 'src/main/resources/i18n'
                           for project in ('', 'examples/ring-lab', 'examples/new-mod'))
        self.write(host / 'source' / 'core.arb', self.source)
        for root, tags in ((host, ('de', 'fr')), (mod, ('de',))):
            for tag in tags:
                self.write(root / 'locales' / f'{tag}.arb', {'@@locale': tag, '@@name': tag, '@@quality': 'machine'})
        for root in (mod, bare):
            self.write(root / 'source' / 'mod.arb', {'@@locale': 'en', 'mod.name': 'Ring Lab'})
        (repo / 'pom.xml').write_text('<project/>', encoding='utf-8')
        stdout = io.StringIO()
        with mock.patch.object(catalogs, 'REPO_ROOT', repo), mock.patch.object(catalogs, 'DEFAULT_ROOT', host), \
                mock.patch.object(catalogs.subprocess, 'run', return_value=mock.Mock(returncode=0)) as run, \
                contextlib.redirect_stdout(stdout):
            self.assertEqual(0, catalogs.main(['warn-gaps', '--ci-annotations']))
            self.assertEqual(0, catalogs.main(['check', '--runtime']))
        self.assertIn('::warning title=Untranslated catalog::examples/ring-lab has no translation file '
                      'for 1 of 2 languages: fr', stdout.getvalue())
        self.assertIn('examples/new-mod has no translation file for 2 of 2 languages: de, fr', stdout.getvalue())
        self.assertNotIn('OpenGGF has no translation file', stdout.getvalue())
        run.assert_called_once()
        arguments = next(argument for argument in run.call_args.args[0] if argument.startswith('-Dexec.args='))
        for root in (host, mod, bare):
            self.assertIn(f'"{root.resolve()}"', arguments)


if __name__ == '__main__':
    unittest.main()
