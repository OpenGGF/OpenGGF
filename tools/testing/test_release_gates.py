"""Exercise the Release workflow's publishing checks with private local fixtures."""
import base64
from datetime import UTC, datetime, timedelta
import hashlib
import io
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import sys
import tarfile
import tempfile
import textwrap
import unittest
import warnings
from unittest.mock import patch
from xml.etree import ElementTree
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parent))
import release_artifacts
import release_media
import rom_inputs

ROOT = Path(__file__).resolve().parents[2]
WORKFLOW = (ROOT / '.github/workflows/release.yml').read_text()
PUBLISH = WORKFLOW.split('\n  release:\n', 1)[1].split('\n  notify-website:', 1)[0]

IDENTITY = (b'app.version=0.8.123\napp.baseVersion=0.8.123\napp.commit=' + b'f' * 9
            + b'\napp.dirty=false\napp.marketTest=false\n')


def native(*resources):
    """A program which holds each resource as native-image does. Checked against the published 0.8.20261227."""
    return b'\x7f\0' + b''.join(b'\x10\x69\x20\x08' + struct.pack('<I', len(data)) + data + b'\0' for data in resources)


class PublishChecks(unittest.TestCase):
    def test_update_highlights_come_from_the_exact_release_and_keep_whole_examples(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "CHANGELOG.0.9.md").write_text(textwrap.dedent("""\
                # OpenGGF 0.9.20270102.1

                2 January 2027. Try smooth special stages
                in **Sonic CD**.

                ## Playing

                - Press `H` to change the display
                  during a stage.
                - Second example

                ## Mods

                - [Mods](guide.md) keep working.

                # OpenGGF 0.9.20270102

                Earlier release.
            """), encoding="utf-8")
            body = release_artifacts.player_highlights(root, "0.9.20270102.1")
            self.assertIn("<!-- openggf-highlights 0.9.20270102.1 -->\n", body)
            self.assertTrue(body.endswith("\n<!-- /openggf-highlights -->\n\n"))
            self.assertIn("Try smooth special stages in Sonic CD.", body)
            self.assertIn("- Press H to change the display during a stage.", body)
            self.assertIn("- Mods keep working.", body)
            self.assertNotIn("Second example", body)
            self.assertNotIn("Earlier release", body)
            self.assertEqual("", release_artifacts.player_highlights(root, "0.9.20270103"))
            self.assertEqual("", release_artifacts.player_highlights(root, "0.10.20270102"))

    def test_update_highlights_omit_long_entries_and_never_include_other_versions(self):
        path = self.root / "CHANGELOG.0.9.md"
        path.write_text("# OpenGGF 0.9.20270102\n\n" + "é" * 401 + "\n\n"
                        + "".join(f"## Area {i}\n\n- Example {i}\n\n" for i in range(9))
                        + "# OpenGGF 0.9.20270101\n\nOlder update.", encoding="utf-8")
        body = release_artifacts.player_highlights(self.root, "0.9.20270102")
        self.assertNotIn("é", body)
        self.assertEqual(6, body.count("- Example"))
        self.assertIn("- Example 5", body)
        self.assertNotIn("Older update", body)

    def test_update_counts_use_the_main_change_of_each_flagged_item_in_this_release(self):
        path = self.root / "CHANGELOG.0.9.md"
        path.write_text(textwrap.dedent("""\
            # OpenGGF 0.9.20270102.1

            2 January 2027. Try the new editor.

            ## Playing

            - A stuck partner can move again. <!-- update:fix -->
            - The game waits less often for a processor,
              so fewer frames arrive late. <!-- update:performance -->
            - A performance panel shows frame times. <!-- update:feature -->
            - A second fix. <!-- update:fix -->
            - Fixes and performance in this sentence carry no classification.
            - Do not count two labels. <!-- update:fix --> <!-- update:performance -->

            ## Modding

            - Level editor. <!-- update:feature -->
              - Drag objects.
              - Drag rings.
            - Unsupported flag. <!-- update:other -->

            # OpenGGF 0.9.20270102

            - Older feature. <!-- update:feature -->
        """), encoding='utf-8')
        with patch('sys.stderr', new_callable=io.StringIO) as warnings_out:
            body = release_artifacts.player_highlights(self.root, "0.9.20270102.1")
        self.assertIn("ambiguous update flags", warnings_out.getvalue())
        self.assertIn("<!-- openggf-counts fixes=2 performance=1 features=2 -->", body)
        self.assertIn("A stuck partner can move again.", body)
        self.assertIn("so fewer frames arrive late.", body)
        self.assertIn("A performance panel shows frame times.", body)
        self.assertNotIn("update:", body)
        self.assertNotIn("Older feature", body)

    def test_warns_if_a_flag_is_misplaced_or_misspelt(self):
        for note in ("- A fix.\n\n<!-- update:fix -->", "- A fix. <!-- update: fix -->"):
            (self.root / "CHANGELOG.0.9.md").write_text(
                "# OpenGGF 0.9.20270102\n\n## Playing\n\n" + note, encoding="utf-8")
            with patch('sys.stderr', new_callable=io.StringIO) as output:
                text = release_artifacts.player_highlights(self.root, "0.9.20270102")
            self.assertNotIn("openggf-counts", text)
            self.assertIn("::warning", output.getvalue())

    def test_non_displayable_example_does_not_hide_the_counts_or_other_examples(self):
        path = self.root / "CHANGELOG.0.9.md"
        path.write_text("# OpenGGF 0.9.20270102\n\n## Playing\n\n"
                        "- Hidden \u202edirection. <!-- update:fix -->\n"
                        "- A visible change. <!-- update:fix -->\n"
                        "- " + "é" * 401 + " <!-- update:feature -->\n", encoding='utf-8')
        body = release_artifacts.player_highlights(self.root, "0.9.20270102")
        self.assertIn("fixes=2 performance=0 features=1", body)
        self.assertIn("A visible change.", body)
        self.assertNotIn("Hidden", body)
        self.assertNotIn("é", body)

    def setUp(self):
        temp = tempfile.TemporaryDirectory(prefix='release with spaces ')
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)

    def test_policy_and_test_success_are_mandatory_even_with_all_artifacts(self):
        dependencies = re.search(r'^    needs: \[(.*)]$', PUBLISH, re.M).group(1).split(', ')
        self.assertEqual({'policy', 'test', 'build', 'build-macos', 'build-linux-arm64', 'universal-jar'}, set(dependencies))
        clauses = re.search(r'^    if: (.+)$', PUBLISH, re.M).group(1).split(' && ')
        for clause in ["github.event_name == 'push'", "github.ref == 'refs/heads/master'",
                       'github.event.deleted == false', '!cancelled()',
                       "needs.policy.result == 'success'", "needs.test.result == 'success'",
                       "needs.build.result == 'success'", "needs.universal-jar.result == 'success'"]:
            self.assertIn(clause, clauses)
        required, optional = WORKFLOW.split('\n  build:\n', 1)[1].split('\n  build-macos:\n', 1)
        optional = optional.split('\n  universal-jar:', 1)[0]
        self.assertEqual(['windows', 'linux'], re.findall(r'^ +platform: (\w+)$', required, re.M))
        self.assertEqual(['macos', 'linux-arm64'], re.findall(r'^ +platform: ([\w-]+)$', optional, re.M))
        self.assertIn('os: ubuntu-24.04-arm', optional)
        self.assertNotIn('continue-on-error:', required)
        self.assertEqual(2, optional.count('continue-on-error: true'))
        packaging = WORKFLOW.split('\n  build:\n', 1)[1].split('\n  release:\n', 1)[0]
        uploads = re.split(r'uses: actions/upload-artifact@\w+', packaging)[1:]
        self.assertEqual(4, len(uploads))  # Shared native steps, published kit, the marketplace's mods, universal JAR.
        for upload in uploads:
            self.assertIn('if-no-files-found: error', upload.split('\n      - ', 1)[0])
        self.assertLess(PUBLISH.index('release_artifacts.py'), PUBLISH.index('action-gh-release'))

    def test_optional_jobs_cannot_stop_the_other_platforms(self):
        """Runs 51751714145 and 52108738875 skipped publication: GitHub had no Mac runner to give.

        That job shows as cancelled, but its result in the release condition is 'abandoned' (probe run
        52145332205). Evaluate the real condition for every result, including ones GitHub may add.
        """
        arm_job = WORKFLOW.split('\n  build-linux-arm64:\n', 1)[1].split('\n  universal-jar:', 1)[0]
        self.assertNotIn('timeout-minutes:', arm_job)
        compiler = WORKFLOW.split('      - name: Build native image\n', 1)[1].split('\n      - name:', 1)[0]
        self.assertIn("matrix.platform == 'linux-arm64' && 45", compiler)

        condition = re.search(r'^    if: (.+)$', PUBLISH, re.M).group(1)
        jobs = re.search(r'^    needs: \[(.*)]$', PUBLISH, re.M).group(1).split(', ')

        def publishes(cancelled=False, **results):
            results = {job: results.get(job.replace('-', '_'), 'success') for job in jobs}
            text = re.sub(r'needs\.([\w-]+)\.result', lambda match: repr(results[match.group(1)]), condition)
            for github, value in (('github.event_name', "'push'"), ('github.ref', "'refs/heads/master'"),
                                  ('github.event.deleted', 'False'), ('!cancelled()', str(not cancelled)),
                                  ('false', 'False'), ('&&', 'and'), ('||', 'or')):
                text = text.replace(github, value)
            return eval(text, {'__builtins__': {}})

        for mac in ('success', 'failure', 'cancelled', 'abandoned', 'skipped', 'something new'):
            with self.subTest(mac=mac):
                self.assertTrue(publishes(build_macos=mac))
                self.assertTrue(publishes(build_linux_arm64=mac))
                self.assertFalse(publishes(build_macos=mac, cancelled=True))
        for required in ('policy', 'test', 'build', 'universal_jar'):
            for result in ('failure', 'cancelled', 'abandoned', 'skipped'):
                with self.subTest(required=required, result=result):
                    self.assertFalse(publishes(**{required: result}))

    def test_optional_macos_uses_the_completed_upload_and_download(self):
        mac = WORKFLOW.split('\n  build-macos:\n', 1)[1].split('\n  universal-jar:', 1)[0]
        self.assertIn('id: native-upload\n        uses: actions/upload-artifact@', WORKFLOW)
        self.assertIn('artifact-id: ${{ steps.native-upload.outputs.artifact-id }}', mac)
        download = PUBLISH.split('        id: macos\n', 1)[1].split('\n      - name:', 1)[0]
        self.assertIn("if: needs.build-macos.result == 'success' && "
                      "needs.build-macos.outputs.artifact-id != ''", download)
        self.assertIn('artifact-ids: ${{ needs.build-macos.outputs.artifact-id }}', download)
        self.assertIn('digest-mismatch: error', download)
        self.assertIn('continue-on-error: true', download)
        self.assertIn('MACOS_OUTCOME: ${{ steps.macos.outcome }}', PUBLISH)
        notify = WORKFLOW.split('\n  notify-website:\n', 1)[1]
        self.assertIn("if: ${{ !cancelled() && needs.release.result == 'success' }}", notify)

    def test_linux_window_setup_retries_once_before_the_graphics_gate(self):
        setup, check = WORKFLOW.split('      - name: Install Xvfb and Mesa ', 1)[1].split(
            '      - name: Start the extracted Linux game window ', 1)
        check = check.split('\n      - name:', 1)[0]
        for step in (setup, check):
            self.assertIn("if: matrix.platform == 'linux' || matrix.platform == 'linux-arm64'", step)
            self.assertIn('timeout-minutes: 5', step)
            self.assertNotIn('continue-on-error:', step)
        self.assertIn('--check-graphics es', check)
        script = textwrap.dedent(setup.split('        run: |\n', 1)[1])
        # Stand in for sudo. A timeout returns 124 and apt errors return 100.
        stub = textwrap.dedent("""
            calls=0
            sudo() {
                echo "$*"
                calls=$((calls + 1))
                return "${codes[calls-1]:?unexpected extra attempt}"
            }
        """)
        for codes, success in (('0 0', True), ('124 0 0', True), ('0 100 0 0', True),
                               ('124 124', False), ('0 100 0 100', False)):
            with self.subTest(codes=codes):
                result = subprocess.run(['bash', '-e', '-c', f'codes=({codes})\n' + stub + script],
                                        cwd=self.root, capture_output=True, text=True, timeout=5)
                self.assertEqual(len(codes.split()), len(result.stdout.splitlines()), result.stderr)
                self.assertEqual(success, result.returncode == 0, result.stdout + result.stderr)

    def test_arm_package_must_be_from_this_run(self):
        download = PUBLISH.split('        id: linux-arm64\n', 1)[1].split('\n      - name:', 1)[0]
        self.assertIn("if: needs.build-linux-arm64.result == 'success' && "
                      "needs.build-linux-arm64.outputs.artifact-id != ''", download)
        self.assertIn('artifact-ids: ${{ needs.build-linux-arm64.outputs.artifact-id }}', download)
        self.assertIn('digest-mismatch: error', download)
        self.assertIn('continue-on-error: true', download)
        self.assertIn('LINUX_ARM64_OUTCOME: ${{ steps.linux-arm64.outcome }}', PUBLISH)
        self.packages()
        arm = self.root / 'artifacts/openggf-linux-arm64/OpenGGF-linux-arm64.zip'
        arm.parent.mkdir()
        settings = self.root / 'src/main/resources' / release_artifacts.SETTINGS
        for identity in (IDENTITY, IDENTITY.replace(b'dirty=false', b'dirty=true')):
            with zipfile.ZipFile(arm, 'w') as archive:
                archive.write(self.root / release_artifacts.NOTICE, 'OpenGGF/' + release_artifacts.NOTICE)
                archive.writestr('OpenGGF/OpenGGF', native(identity, settings.read_bytes()))
            self.assertNotIn(arm, self.files())
            if identity == IDENTITY:
                self.assertIn(arm, self.files(linux_arm64=True))
            else:
                with self.assertRaisesRegex(ValueError, 'for players'):
                    self.files(linux_arm64=True)

    def test_tag_check_accepts_only_a_confirmed_no_match(self):
        block = PUBLISH.split('      - name: Check release tag ', 1)[1].split('      - name:', 1)[0]
        script = textwrap.dedent(block.split('        run: |\n', 1)[1])
        git = self.root / 'git'
        git.write_text('#!/bin/sh\n[ "$*" = "ls-remote --exit-code --tags origin refs/tags/v0.8.123" ] || exit 99\n'
                       'exit "$TAG_RESULT"\n')
        git.chmod(0o755)
        for code in (0, 1, 2, 128):
            with self.subTest(code=code):
                env = dict(os.environ, TAG_RESULT=str(code), VERSION='0.8.123',
                           PATH=str(self.root) + os.pathsep + os.environ['PATH'])
                result = subprocess.run(['bash', '-eo', 'pipefail', '-c', script], cwd=self.root,
                                        env=env, capture_output=True, text=True)
                self.assertEqual(code == 2, result.returncode == 0, result.stdout + result.stderr)

    def packages(self, status='candidate'):
        (self.root / 'mod-api-release-policy.properties').write_text(
            f'currentStatus={status}\ncurrentApi=0.8.0\n')
        self.open_market()
        self.write_packages()
        self.write_mods(self.signed_mods())

    def write_packages(self, identity=IDENTITY, settings=None):
        notice = (ROOT / release_artifacts.NOTICE).read_bytes()
        settings = settings or (self.root / 'src/main/resources' / release_artifacts.SETTINGS).read_bytes()
        template = self.root / 'src/main/resources-filtered/version.properties'
        template.parent.mkdir(exist_ok=True)
        template.write_bytes((ROOT / 'src/main/resources-filtered/version.properties').read_bytes())
        (self.root / 'LICENSES').mkdir(exist_ok=True)
        (self.root / release_artifacts.NOTICE).write_bytes(notice)
        root = self.root / 'artifacts'
        for folder, name, prefix in [('windows', 'windows.zip', 'OpenGGF/'),
                                      ('universal-jar', 'universal.jar', 'META-INF/openggf/')]:
            path = root / ('openggf-' + folder) / ('OpenGGF-' + name)
            path.parent.mkdir(parents=True, exist_ok=True)
            with zipfile.ZipFile(path, 'w') as archive:
                archive.writestr(prefix + release_artifacts.NOTICE, notice)
                if folder == 'windows':  # Built on Windows, whose checkout has other line ends.
                    archive.writestr('OpenGGF/OpenGGF.exe',
                                     native(*(text.replace(b'\n', b'\r\n') for text in (identity, settings))))
                else:
                    archive.writestr('version.properties', identity)
                    archive.writestr(release_artifacts.SETTINGS, settings)
        path = root / 'openggf-linux/OpenGGF-linux.tar.gz'
        path.parent.mkdir(parents=True, exist_ok=True)
        with tarfile.open(path, 'w:gz') as archive:
            for name, data in ((release_artifacts.NOTICE, notice), ('OpenGGF', native(identity, settings))):
                member = tarfile.TarInfo('OpenGGF/' + name)
                member.size = len(data)
                archive.addfile(member, io.BytesIO(data))

    def test_a_rehearsal_or_another_checkout_is_never_released(self):
        self.packages()
        self.files()
        self.write_packages(IDENTITY.replace(b'f' * 9, b'f' * 11))
        self.files()
        good = (self.root / 'src/main/resources' / release_artifacts.SETTINGS).read_bytes()
        for identity, settings in ((IDENTITY.replace(b'marketTest=false', b'marketTest=true'), good),
                                   (IDENTITY.replace(b'0.8.123', b'0.8.123-market-test'), good),
                                   (IDENTITY.replace(b'app.marketTest=false\n', b''), good),
                                   (IDENTITY.replace(b'dirty=false', b'dirty=true'), good),
                                   (IDENTITY.replace(b'f' * 9, b'a' * 9), good),
                                   (IDENTITY.replace(b'f' * 9, b'f' * 8), good),
                                   (IDENTITY + b'app.marketTest = true\n', good),
                                   (b'app.marketTest=false\n' + IDENTITY, good),
                                   (IDENTITY, good + b'url=https://other.example/\n'),
                                   (IDENTITY, b'url=https://other.example/\n' + good),
                                   (IDENTITY, good.replace(b'url=', b'url=https://other.example/'))):
            for package in [folder.name.removeprefix('openggf-') for folder in (self.root / 'artifacts').iterdir()
                            if folder.name != 'openggf-offline-mods']:
                with self.subTest(identity=identity, package=package):
                    self.write_packages(identity, settings)
                    bad = next((self.root / 'artifacts' / f'openggf-{package}').iterdir())
                    held = bad.read_bytes()
                    self.write_packages()
                    bad.write_bytes(held)
                    with self.assertRaisesRegex(ValueError, 'for players'):
                        self.files()
        for name in (release_artifacts.SETTINGS, 'META-INF/versions/25/version.properties'):
            self.write_packages()
            with zipfile.ZipFile(self.root / 'artifacts/openggf-universal-jar/OpenGGF-universal.jar', 'a') as jar, \
                    warnings.catch_warnings():
                warnings.simplefilter('ignore')
                jar.writestr(name, good if name == release_artifacts.SETTINGS else IDENTITY)
            with self.subTest(second=name), self.assertRaisesRegex(ValueError, 'for players'):
                self.files()

    def market(self, keys=('',) * 4):
        is_open = any(keys)
        settings = self.root / 'src/main/resources/META-INF/openggf/marketplace.properties'
        settings.parent.mkdir(parents=True, exist_ok=True)
        settings.write_text(f"url={'https://market.invalid/' if is_open else ''}\n"
                            f"listKeys={','.join(filter(None, keys[:2]))}\n"
                            f"codeKeys={','.join(filter(None, keys[2:]))}\nredirectHosts=\n")

    def offline(self):
        try:
            import offline
        except ModuleNotFoundError as missing:
            self.skipTest(f'needs python3-{missing.name}')
        return offline

    def open_market(self):
        """Pins a marketplace with keys which exist only in this test."""
        market = self.offline().market
        self.list_key, self.code_key, self.other_code_key, spare = (market.Ed25519PrivateKey.generate() for _ in range(4))
        self.market([market.public(key) for key in (self.list_key, spare, self.code_key, self.other_code_key)])

    def signed_mods(self, code=None, days=1, leave_out=(), twice=(), padding=0, **changes):
        """The files of a list with every mod of this checkout, or with one thing wrong and still signed."""
        market = self.offline().market
        files, releases, official = {}, [], []
        mods = {name: {'version': version, 'away': away, 'engine': '0.8.123'}
                for name, (version, away) in self.offline().inventory().items() if name not in leave_out}
        for name, change in changes.items():
            mods.setdefault(name, {'version': '1.0.0', 'away': (), 'engine': '0.8.123'}).update(change)
        for name in [*mods, *twice]:
            mod = mods[name]
            package, cover = mod.get('package', (name + ' code').encode()), mod.get('cover', (name + ' cover').encode())
            releases.append({'id': name, 'version': mod['version'], 'sha256': market.sha256(package), 'size': len(package)})
            details = {'id': name, 'minimumEngine': mod['engine'], 'requires': {}, 'whatsNew': '',
                       'unavailable': dict.fromkeys(mod['away'], 'Needs a keyboard'),
                       'cover': {'sha256': market.sha256(cover), 'size': len(cover)}}
            details['signature'] = market.b64((code or self.code_key).sign(market.statement(releases[-1], details)))
            official.append(details)
            files |= {f"packages/{market.sha256(package)}.jar": package, f"previews/{market.sha256(cover)}.png": cover}
        index = market.encode({'formatVersion': 3, 'revision': 1, 'expires': market.stamp(market.now() + timedelta(days=days)),
                              'releases': releases, 'official': official, 'revokedSha256': []}) + b' ' * padding
        return {'catalogue.json': index, 'catalogue.sig': self.list_key.sign(index), **files}

    def write_mods(self, files, *more):
        path = self.root / 'artifacts/openggf-offline-mods/OpenGGF-mods.zip'
        path.parent.mkdir(exist_ok=True)
        with zipfile.ZipFile(path, 'w') as archive, warnings.catch_warnings():
            warnings.simplefilter('ignore')  # It names the duplicate a test makes on purpose.
            for name, data in [*files.items(), *more]:
                archive.writestr(name, data)
        return path

    def test_a_release_without_all_mods_needs_an_open_market_and_the_whole_signed_file(self):
        self.packages()
        held = self.write_mods(self.signed_mods())
        *others, path = self.files()
        self.assertEqual(held, path)
        path.unlink()
        with self.assertRaises(FileNotFoundError):
            self.files()
        pins = self.root / 'src/main/resources' / release_artifacts.SETTINGS
        saved = pins.read_bytes()
        self.market()
        self.write_packages()
        with self.assertRaisesRegex(ValueError, 'marketplace settings are empty'):
            self.files()
        pins.write_bytes(saved)
        self.write_packages()
        good = self.signed_mods()
        newer = self.signed_mods(code=self.other_code_key, **{'boss-rush': {'version': '99.0'}})
        for files in (good, newer):
            path = self.write_mods(files)
            self.assertEqual([*others, path], self.files())
        package, cover = (next(name for name in good if name.startswith(folder)) for folder in ('packages', 'previews'))
        for why, bad in {
                'No list key': {**good, 'catalogue.sig': b''},
                'previews/.* damaged': {**good, cover: b'other'},
                'packages/.* damaged': {**good, package: b'other'},
                'packages/.* missing': {name: data for name, data in good.items() if name != package},
                'not in the list': {**good, 'extra': b''},
                'No code key': self.signed_mods(code=self.list_key),
                'different mods: boss-rush': self.signed_mods(leave_out=['boss-rush']),
                'different mods: chess': self.signed_mods(chess={}),
                'only ever comes with the game': self.signed_mods(**{'time-attack': {}}),
                'listed twice': self.signed_mods(twice=['boss-rush']),
                'Publish it in the marketplace first': self.signed_mods(**{'boss-rush': {'version': '0.0.1'}}),
                'where it runs': self.signed_mods(**{'will-it-run': {'away': ()}}),
                'needs OpenGGF 0.8.124': self.signed_mods(**{'boss-rush': {'engine': '0.8.124'}}),
                'previews/.* larger than the 24576 bytes': self.signed_mods(**{'boss-rush': {'cover': bytes(24577)}}),
                'packages/.* larger than the 33554432 bytes': self.signed_mods(**{'boss-rush': {'package': bytes((32 << 20) + 1)}}),
                'catalogue.json is larger than the 2097152 bytes': self.signed_mods(padding=2 << 20),
                'catalogue.sig is larger than the 64 bytes': {**good, 'catalogue.sig': good['catalogue.sig'] + b' '},
                'expired': self.signed_mods(days=-1)}.items():
            with self.subTest(why):
                self.write_mods(bad)
                with self.assertRaisesRegex(ValueError, why):
                    self.files()
        with patch.object(self.offline(), 'held_back', lambda: {'chess': 'Its pawns are missing.'}), \
                self.assertRaisesRegex(ValueError, 'chess must not be in the marketplace yet. Its pawns are missing'):
            self.write_mods(self.signed_mods(chess={}))
            self.files()
        self.write_mods(good, (cover, good[cover]))
        with self.assertRaisesRegex(ValueError, 'twice'):
            self.files()
        self.write_mods(good)
        with patch.object(self.offline(), 'LIMIT', path.stat().st_size - 1), self.assertRaisesRegex(ValueError, 'larger'):
            self.files()

    def test_the_check_and_the_game_accept_the_same_file(self):
        # TestCatalogueShelf.theFileWhichTheReleaseCheckAcceptsCanBeImported imports it, with real JAR and PNG data.
        offline = self.offline()
        text = (ROOT / 'src/test/resources/mods/offline-mods.properties').read_text()
        fixture = dict(line.split('=', 1) for line in text.splitlines() if not line.startswith('#'))
        pins = {name: fixture.pop(name) for name in ('listKeys', 'codeKeys')}
        (self.root / 'artifacts').mkdir()
        path = self.write_mods({name: bytes.fromhex(data) for name, data in fixture.items()})
        with patch.object(offline, 'inventory', lambda: {'sample-game': ('1.0.0', set())}), \
                patch.object(offline.market, 'now', lambda: datetime(2026, 12, 26, tzinfo=UTC)):
            index = offline.check_file(path, pins, '0.8.20261227')
        self.assertEqual(['sample-game'], [release['id'] for release in index['releases']])

    def test_the_market_must_have_every_mod_except_time_attack_and_those_held_back(self):
        offline = self.offline()
        import build
        mods = offline.inventory()
        held_back = offline.held_back()
        self.assertEqual({build.mod_id(project) for project in build.all_mods_projects()} - {'time-attack', *held_back}, set(mods))
        self.assertTrue(all(held_back.values()), 'each with a reason')
        projects, data = build.settings()  # What gets built, signed and checked.
        self.assertEqual((set(mods), set(mods)), ({build.mod_id(project) for project in projects}, set(data['mods'])))
        self.assertGreaterEqual(len(mods), 23)
        self.assertEqual({'android'}, mods['will-it-run'][1])
        java = (ROOT / 'src/main/java/com/openggf/mods/catalogue/ModCatalogue.java').read_text()
        shelf = (ROOT / 'src/main/java/com/openggf/mods/marketplace/ModShelf.java').read_text()
        self.assertIn(f'MAX_DOWNLOAD_BYTES = {offline.LIMIT >> 20}L * 1024 * 1024;', java)
        self.assertIn(f"MAX_BYTES = {offline.LIMITS['catalogue.json'] >> 20} * 1024 * 1024;", java)
        self.assertIn(f"MAX_PACKAGE_BYTES = {offline.LIMITS['packages'] >> 20}L * 1024 * 1024;", java)
        self.assertIn(f"MAX_COVER_BYTES = {offline.LIMITS['previews'] >> 10} * 1024;", shelf)

    def files(self, macos=False, linux_arm64=False):
        return release_artifacts.release_files(self.root, macos, '0.8.123', 'f' * 40, linux_arm64=linux_arm64)

    def test_missing_macos_is_optional_but_other_archives_are_required(self):
        self.packages()
        required = self.files()
        self.assertEqual(4, len(required))
        with self.assertRaises(FileNotFoundError):
            self.files(macos=True)
        for path in required:
            saved = path.rename(path.with_suffix('.held'))
            with self.assertRaises(FileNotFoundError):
                self.files()
            saved.rename(path)
        with zipfile.ZipFile(required[0], 'w') as archive:
            archive.writestr('OpenGGF/' + release_artifacts.NOTICE, b'MIT-0')
        with self.assertRaisesRegex(ValueError, 'incorrect'):
            self.files()

    def test_publisher_ignores_leftover_macos_bytes_after_an_incomplete_download(self):
        self.packages()
        required = self.files()
        mac = self.root / 'artifacts/openggf-macos/OpenGGF-macos.zip'
        mac.parent.mkdir()
        output = self.root / 'outputs'
        notes = self.root / 'player-highlights.md'
        (self.root / 'CHANGELOG.0.8.md').write_text(
            '# OpenGGF 0.8.123\n\nResume the race after a disconnect.\n', encoding='utf-8')
        for outcome in ['skipped', 'failure', 'cancelled', 'success']:
            with self.subTest(outcome=outcome):
                if outcome in ('skipped', 'success'):
                    with zipfile.ZipFile(mac, 'w') as archive:
                        archive.write(self.root / release_artifacts.NOTICE, release_artifacts.NOTICE)
                        settings = self.root / 'src/main/resources' / release_artifacts.SETTINGS
                        archive.writestr('OpenGGF.app/Contents/MacOS/OpenGGF.bin', native(IDENTITY, settings.read_bytes()))
                else:
                    mac.write_bytes(b'PK partial download')
                output.write_text('')
                env = dict(os.environ, MACOS_OUTCOME=outcome, GITHUB_OUTPUT=str(output), RUNNER_TEMP=str(self.root),
                           VERSION='0.8.123', GITHUB_SHA='f' * 40)
                subprocess.run([sys.executable, release_artifacts.__file__], cwd=self.root,
                               env=env, check=True, capture_output=True)
                self.assertIn('Resume the race after a disconnect.', notes.read_text(encoding='utf-8'))
                names = output.read_text().splitlines()
                self.assertEqual(('list<<EOF', 'EOF'), (names[0], names[-1]))
                expected = required + ([mac] if outcome == 'success' else [])
                self.assertCountEqual([self.root / p for p in names[1:-1]], expected)

    def test_notices_cover_every_first_party_source(self):
        for project in [ROOT / 'racing/time-attack', ROOT / 'bossrush/boss-rush',
                        ROOT / 'src/test/resources/mods/sample-two-act-campaign-src/project',
                        *(p for p in (ROOT / 'examples').iterdir() if p.is_dir() and (p / 'src').is_dir())]:
            expected = ROOT / release_artifacts.OWN_LICENCES.get(project.name, release_artifacts.NOTICE)
            self.assertEqual(expected.read_text().strip(), (project / 'LICENSE').read_text().strip(), str(project))

    def test_all_mods_list_names_the_default_set_and_every_example_mod(self):
        # The Marketplace and the Android example build both read this list.
        ns = {'m': 'http://maven.apache.org/POM/4.0.0'}
        pom = ElementTree.parse(ROOT / 'pom.xml').getroot()

        def mods(properties):
            folders = properties.findtext('m:openggf.bundled.mods', namespaces=ns)
            return [folder.strip() for folder in folders.split(',') if folder.strip()]

        profile = pom.find("m:profiles/m:profile[m:id='all-builtin-mods']/m:properties", ns)
        examples = {p.relative_to(ROOT).as_posix() for p in (ROOT / 'examples').iterdir()
                    if (p / 'src/main/resources/META-INF/openggf-mod.yaml').is_file()}
        self.assertTrue(examples)
        defaults = mods(pom.find('m:properties', ns))
        self.assertCountEqual(set(defaults) | examples, mods(profile))

    def test_published_kit_must_be_complete_clean_and_bound_to_the_release(self):
        self.packages('published')
        with self.assertRaises(FileNotFoundError):
            self.files()
        path = self.root / 'artifacts/openggf-creator-kit/OpenGGF-creator-kit.zip'
        path.parent.mkdir(parents=True)
        entries = {name: name.encode() for name in release_artifacts.KIT_FILES}

        def write(data, **overrides):
            metadata = dict(formatVersion=1, sourceCommit='f' * 40, sourceDirty=False, engineVersion='0.8.123',
                            apiVersion='0.8.0', apiStatus='published',
                            sha256={k: hashlib.sha256(v).hexdigest() for k, v in entries.items()})
            metadata.update(overrides)
            with zipfile.ZipFile(path, 'w') as archive:
                for key, value in data.items():
                    archive.writestr(key, value)
                archive.writestr('creator-kit.json', json.dumps(metadata))

        write(entries)
        self.assertIn(path, self.files())
        for change in ({'sourceDirty': True}, {'sourceCommit': 'a' * 40}, {'apiStatus': 'candidate'}):
            write(entries, **change)
            with self.assertRaises(ValueError):
                self.files()
        write({k: v for k, v in entries.items() if k != 'sdk.jar'})
        with self.assertRaisesRegex(ValueError, 'incomplete'):
            self.files()
        write({**entries, 'sdk.jar': b'wrong'})
        with self.assertRaisesRegex(ValueError, 'checksum'):
            self.files()

    def test_media_are_verified_before_maven_and_never_inferred_by_name(self):
        env, identities = {}, {}
        for name, prop in release_media.MEDIA.items():
            path = self.root / name
            env[name] = str(path)
            if name == 'SONICCD_DISC_PATH':
                header = bytearray(124)
                header[:16] = b'MComprHD' + (124).to_bytes(4, 'big') + (5).to_bytes(4, 'big')
                header[0x40:0x54] = bytes.fromhex(next(iter(rom_inputs.DISC_PROPERTIES)))
                path.write_bytes(header)
            else:
                path.write_bytes(name.encode())
                identities[hashlib.sha1(name.encode()).hexdigest()] = prop
            self.assertIn('vars.' + name, WORKFLOW)
        with patch.object(rom_inputs, 'ROM_PROPERTIES', identities):
            flags = release_media.verified_flags(env)
            self.assertEqual(set(rom_inputs.injected_properties()),
                             {flag.split('=')[0][2:] for flag in flags})
            for variable in env:
                with self.subTest(variable=variable), self.assertRaisesRegex(ValueError, variable):
                    release_media.verified_flags({**env, variable: ''})
            with self.assertRaisesRegex(ValueError, 'overrides'):
                release_media.verified_flags({**env, 'MAVEN_OPTS': '-Dsoniccd.media.root=other'})
            with self.assertRaisesRegex(ValueError, 'wrong media identity'):
                release_media.verified_flags({**env, 'SONIC1_ROM_PATH': env['SONIC1_REV00_ROM_PATH']})
            Path(env['SONICCD_DISC_PATH']).write_bytes(b'not a CHD')
            with self.assertRaisesRegex(ValueError, 'SONICCD_DISC_PATH'):
                release_media.verified_flags(env)
