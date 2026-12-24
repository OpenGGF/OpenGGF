"""Portable launcher behavior: local settings, diagnostics and legacy interfaces."""
import contextlib
import io
import json
import os
from pathlib import Path
import subprocess
import struct
import sys
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import build_project as launcher


class BuildProjectTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix="creator project ")
        self.addCleanup(self.temp.cleanup)
        self.project = Path(self.temp.name) / "my mod"
        resources = self.project / "src/main/resources"
        (resources / "META-INF").mkdir(parents=True)
        (resources / "META-INF/openggf-mod.yaml").write_text("formatVersion: 1\nid: sample\n")
        self.engine = self.jar("engine.jar", "version.properties")
        self.sdk = self.jar("sdk.jar", "META-INF/openggf-build.properties")
        self.testkit = self.jar("testkit.jar", "META-INF/openggf-build.properties")
        self.config = self.project / launcher.LOCAL_CONFIG

    def jar(self, name, metadata, commit="abc123"):
        path = Path(self.temp.name) / name
        with zipfile.ZipFile(path, "w") as archive:
            archive.writestr(metadata, f"app.commit={commit}\napp.baseVersion=0.7\n")
        return path

    def settings(self, **values):
        self.config.write_text(json.dumps(dict(schemaVersion=1, engine="../engine.jar", sdk="../sdk.jar", **values)))

    def invoke(self, *flags):
        output = io.StringIO()
        with contextlib.redirect_stdout(output):
            result = launcher.main([str(self.project), *map(str, flags)])
        return result, output.getvalue()

    def probe(self, command, **kwargs):
        return subprocess.CompletedProcess(command, 0, Path(command[0]).stem + " 25.0.1\n", "")

    def doctor(self, *flags):
        with patch.object(launcher.subprocess, "run", side_effect=self.probe):
            result, output = self.invoke("--doctor", "--format", "json", *flags)
        return result, json.loads(output)

    def test_config_relative_paths_cli_overrides_and_spaces(self):
        self.settings(s2="../own rom.gen", testkit="../testkit.jar")
        data = json.loads(self.config.read_text())
        data["engine"] = "missing-overridden-engine.jar"
        self.config.write_text(json.dumps(data))
        rom = Path(self.temp.name) / "override rom.gen"
        rom.touch()
        with patch.object(launcher, "doctor", return_value=[]), patch.object(launcher, "build") as build:
            result, _ = self.invoke("--run", "--s2", rom, "--engine", self.engine)
        self.assertEqual(0, result)
        args, kwargs = build.call_args
        self.assertEqual((self.project, self.engine, self.sdk), args)
        self.assertEqual(rom, kwargs["roms"]["sonic2"])
        self.assertEqual(self.testkit, kwargs["testkit"])
        self.assertTrue(kwargs["run"])

    def test_direct_act_is_only_passed_to_dev_run(self):
        self.settings()
        with patch.object(launcher.subprocess, "run", side_effect=self.probe) as calls:
            result, output = self.invoke("--run", "--zone", "Angel Island", "--act", "2")
        self.assertEqual(0, result, output)
        self.assertEqual(["--zone", "Angel Island", "--act", "2"], calls.call_args.args[0][-4:])
        self.assertEqual(self.project / "target/play", calls.call_args.kwargs["cwd"])
        self.assertTrue(all("--zone" not in call.args[0] for call in calls.call_args_list[:-1]))
        for flags in (("--zone", "Angel Island"), ("--run", "--act", "1"),
                      ("--run", "--zone", "Angel Island", "--act", "0")):
            with contextlib.redirect_stderr(io.StringIO()) as error:
                self.assertEqual(1, self.invoke(*flags)[0])
            self.assertIn("Use --run with both --zone", error.getvalue())

    def test_run_writes_explicit_sonic_cd_disc_to_isolated_config(self):
        self.settings(scd="missing-local.chd")
        disc = Path(self.temp.name) / "Sonic CD (USA).chd"
        disc.touch()
        with patch.object(launcher.subprocess, "run", side_effect=self.probe):
            result, _ = self.invoke("--run", "--scd", disc)
        self.assertEqual(0, result)
        config = self.project / "target/play/config.yaml"
        self.assertIn(f"  soniccd: {json.dumps(str(disc))}", config.read_text().splitlines())

    def test_sonic_cd_disc_is_passed_to_junit_launcher(self):
        self.settings(scd="missing-local.chd", testkit="../testkit.jar")
        disc = Path(self.temp.name) / "Sonic CD (USA).chd"
        disc.touch()
        source = self.project / "src/test/java/ModTest.java"
        source.parent.mkdir(parents=True)
        source.write_text("class ModTest {}")
        console = self.project / "target/test-libs/junit-platform-console-standalone-1.10.3.jar"
        console.parent.mkdir(parents=True)
        console.touch()
        with patch.object(launcher.subprocess, "run", side_effect=self.probe) as run:
            result, _ = self.invoke("--test", "--scd", disc)
        self.assertEqual(0, result)
        command = next(call.args[0] for call in run.call_args_list
                       if "com.openggf.mods.testing.CreatorTestLauncher" in call.args[0])
        self.assertIn(f"-Dsoniccd.disc.path={disc.resolve()}", command)

    def test_supported_default_and_expert_opt_out(self):
        source = self.project / "src/main/java/Probe.java"
        source.parent.mkdir(parents=True)
        source.write_text("class Probe {}")
        for expert in (False, True):
            with self.subTest(expert=expert), patch.object(launcher.subprocess, "run") as run:
                launcher.build(self.project, self.engine, self.sdk, expert_legacy=expert)
                commands = [call.args[0] for call in run.call_args_list]
                javac = next(cmd for cmd in commands if Path(cmd[0]).stem == "javac")
                self.assertEqual(not expert, "-Xplugin:OpenGGFSupported" in javac)
                self.assertEqual(not expert, any("com.openggf.tools.modsdk.SupportedSourceCheckCli" in cmd for cmd in commands))

    def test_external_config_paths_use_config_directory(self):
        self.settings()
        external = Path(self.temp.name) / "settings.json"
        external.write_text(json.dumps(dict(schemaVersion=1, engine="engine.jar", sdk="sdk.jar")))
        result, output = self.invoke("--config", external, "--verify-only")
        self.assertEqual(0, result)
        self.assertEqual("abc123", json.loads(output)["app.commit"])

    def test_legacy_explicit_paths_verify_without_jdk_or_project_build(self):
        with patch.object(launcher.subprocess, "run", side_effect=AssertionError("must not probe")):
            result, output = self.invoke("--verify-only", "--engine", self.engine, "--sdk", self.sdk)
        self.assertEqual(0, result)
        self.assertEqual("abc123", json.loads(output)["app.commit"])
        self.assertFalse((self.project / "target").exists())

    def test_legacy_build_flags(self):
        with patch.object(launcher, "doctor", return_value=[]), patch.object(launcher, "build") as build:
            self.invoke("--engine", self.engine, "--sdk", self.sdk, "--testkit", self.testkit, "--test")
        self.assertTrue(build.call_args.kwargs["test"])

    def test_default_config_absent_is_optional_but_explicit_missing_fails(self):
        result, report = self.doctor("--engine", self.engine, "--sdk", self.sdk)
        self.assertEqual(0, result)
        result, report = self.doctor("--config", self.project / "missing.json")
        self.assertEqual(1, result)
        self.assertEqual("config.invalid", report["findings"][0]["code"])

    def test_strict_invalid_configs_fail_as_json(self):
        for content in ('{', '[]', '{"schemaVersion":true}', '{"schemaVersion":2}',
                        '{"schemaVersion":1,"unknown":1}', '{"schemaVersion":1,"sdk":null}',
                        '{"schemaVersion":1,"sdk":""}', '{"schemaVersion":1,"sdk":3}',
                        '{"schemaVersion":1,"sdk":"a","sdk":"b"}'):
            with self.subTest(content=content):
                self.config.write_text(content)
                result, report = self.doctor()
                self.assertEqual(1, result)
                self.assertEqual("fail", report["result"])
                self.assertEqual(1, report["formatVersion"])
                self.assertEqual({"code", "severity", "message", "path", "guidance"}, set(report["findings"][0]))

    def test_mismatching_and_malformed_artifacts(self):
        self.settings()
        wrong = self.jar("wrong.jar", "META-INF/openggf-build.properties", "different")
        for artifact in (wrong, self.config):
            if artifact == self.config:
                self.config.write_text("{}")
            # CLI-only configuration to inspect an invalid ZIP independently.
            result, report = self.doctor("--config", self.write_external_config(), "--sdk", artifact)
            self.assertEqual(1, result)
            self.assertIn("artifact.identity", [f["code"] for f in report["findings"]])

    def test_unreadable_compressed_identity_members_remain_json(self):
        self.settings()
        member = "META-INF/openggf-build.properties"
        for shape in ("corrupt-deflate", "unsupported-compression", "encrypted"):
            with self.subTest(shape=shape):
                artifact = Path(self.temp.name) / "unreadable.jar"
                with zipfile.ZipFile(artifact, "w", compression=zipfile.ZIP_DEFLATED) as archive:
                    archive.writestr(member, "app.commit=abc123\napp.baseVersion=0.7\n")
                raw = bytearray(artifact.read_bytes())
                central = raw.index(b"PK\x01\x02")
                if shape == "corrupt-deflate":
                    name_size, extra_size = struct.unpack_from("<HH", raw, 26)
                    raw[30 + name_size + extra_size] = 7  # Reserved DEFLATE block type.
                elif shape == "unsupported-compression":
                    struct.pack_into("<H", raw, 8, 99)
                    struct.pack_into("<H", raw, central + 10, 99)
                else:
                    struct.pack_into("<H", raw, 6, 1)
                    struct.pack_into("<H", raw, central + 8, 1)
                artifact.write_bytes(raw)
                result, report = self.doctor("--sdk", artifact)
                self.assertEqual(1, result)
                self.assertEqual("artifact.identity", report["findings"][0]["code"])
                self.assertEqual("fail", report["result"])
                self.assertFalse((self.project / "target").exists())

    def write_external_config(self):
        path = Path(self.temp.name) / "valid.json"
        path.write_text(json.dumps(dict(schemaVersion=1, engine=str(self.engine), sdk=str(self.sdk))))
        return path

    def test_optional_testkit_rom_maven_not_required_for_build_doctor(self):
        self.settings()
        with patch.object(launcher.shutil, "which", return_value=None):
            result, report = self.doctor()
        self.assertEqual(0, result)
        self.assertEqual([], report["findings"])

    def test_cached_console_test_setup_does_not_need_maven(self):
        self.settings(testkit="../testkit.jar")
        tests = self.project / "src/test/java/ModTest.java"
        tests.parent.mkdir(parents=True)
        tests.write_text("class ModTest {}")
        console = self.project / "target/test-libs/junit-platform-console-standalone-1.10.3.jar"
        console.parent.mkdir(parents=True)
        console.touch()
        with patch.object(launcher.shutil, "which", return_value=None):
            result, report = self.doctor("--test")
        self.assertEqual(0, result)
        self.assertEqual([], report["findings"])

    def test_legacy_default_artifacts_still_resolve_beside_kit_tools(self):
        with patch.object(launcher, "doctor", return_value=[]), patch.object(launcher, "build") as build:
            result, _ = self.invoke()
        self.assertEqual(0, result)
        kit = Path(launcher.__file__).resolve().parent.parent
        self.assertEqual((self.project, kit / "engine.jar", kit / "sdk.jar"), build.call_args.args)

    def test_test_prerequisites_and_supplied_rom_are_actionable(self):
        self.settings(s1="missing.gen")
        with patch.object(launcher.shutil, "which", return_value=None):
            result, report = self.doctor("--test")
        self.assertEqual(1, result)
        self.assertEqual({"testkit.required", "test.maven", "test.sources", "rom.missing"},
                         {f["code"] for f in report["findings"]})
        self.assertTrue(all(f["guidance"] for f in report["findings"]))

    def test_doctor_is_read_only_and_only_probes_jdk(self):
        self.settings()
        before = {p: p.read_bytes() for p in Path(self.temp.name).rglob("*") if p.is_file()}
        with patch.object(launcher.subprocess, "run", side_effect=self.probe) as run:
            result, output = self.invoke("--doctor", "--format=json", "--run")
        self.assertEqual(0, result)
        json.loads(output)
        self.assertEqual([["--version"]] * 3, [c.args[0][1:] for c in run.call_args_list])
        after = {p: p.read_bytes() for p in Path(self.temp.name).rglob("*") if p.is_file()}
        self.assertEqual(before, after)
        self.assertFalse((self.project / "target").exists())

    def test_missing_or_wrong_jdk_fails_without_traceback(self):
        self.settings()
        for outcome in (FileNotFoundError("java unavailable"), subprocess.CompletedProcess([], 0, "openjdk 21", "")):
            with patch.object(launcher.subprocess, "run", side_effect=outcome if isinstance(outcome, Exception) else None,
                              return_value=outcome):
                result, output = self.invoke("--doctor", "--format", "json")
            self.assertEqual(1, result)
            self.assertEqual(["jdk.tool"] * 3, [f["code"] for f in json.loads(output)["findings"]])

    def test_argument_failure_json_equals_form(self):
        result, output = self.invoke("--doctor", "--format=json", "--unknown")
        self.assertEqual(1, result)
        self.assertEqual("fail", json.loads(output)["result"])

    def test_starter_conversions_use_authored_inputs_and_fresh_output(self):
        source = self.project / "src/main/mod"
        source.mkdir(parents=True)
        (source / "sample.png").write_bytes(b"original PNG")
        (source / "sample-sheet.yaml").write_text("original sheet")
        (source / "level-source").mkdir()
        classes = self.project / "target/classes"
        (classes / "art").mkdir(parents=True)
        (classes / "art/sample.ggfs").touch()
        (classes / "levels/sample").mkdir(parents=True)
        with patch.object(launcher.subprocess, "run") as run:
            launcher.convert_starter_resources(self.project, classes, ["sdk-cli"])
        self.assertFalse((classes / "art/sample.ggfs").exists())
        self.assertFalse((classes / "levels/sample").exists())
        self.assertEqual(["sdk-cli", "convert", "art", "--image", str(source / "sample.png"),
                          "--sheet", str(source / "sample-sheet.yaml"), "--out", str(classes / "art/sample.ggfs")],
                         run.call_args_list[0].args[0])
        self.assertEqual(["sdk-cli", "convert", "level", "--from-export", str(source / "level-source"),
                          "--out", str(classes / "levels/sample")], run.call_args_list[1].args[0])
        self.assertEqual(b"original PNG", (source / "sample.png").read_bytes())

    def test_playable_starter_rebuilds_runner_art_without_changing_sources(self):
        source = self.project / "src/main/mod"
        source.mkdir(parents=True)
        (source / "runner.png").write_bytes(b"authored playable PNG")
        (source / "runner-sheet.yaml").write_text("playable sheet")
        classes = self.project / "target/classes"
        (classes / "art").mkdir(parents=True)
        output = classes / "art/runner.ggfp"
        output.write_bytes(b"stale")
        def convert(command, **kwargs):
            self.assertEqual(["sdk-cli", "convert", "art", "--playable", "--image",
                              str(source / "runner.png"), "--sheet", str(source / "runner-sheet.yaml"),
                              "--out", str(output)], command)
            self.assertFalse(output.exists(), "converter outputs must be fresh")
            output.write_bytes(b"rebuilt playable art")
        with patch.object(launcher.subprocess, "run", side_effect=convert):
            launcher.convert_starter_resources(self.project, classes, ["sdk-cli"])
        self.assertEqual(b"rebuilt playable art", output.read_bytes())
        self.assertEqual(b"authored playable PNG", (source / "runner.png").read_bytes())

    def test_local_settings_never_copied_to_packaged_resources(self):
        resources = self.project / "src/main/resources"
        (resources / launcher.LOCAL_CONFIG).write_text('{"s1":"private"}')
        target = self.project / "target/classes"
        launcher.copy_resources(self.project, target)
        self.assertFalse((target / launcher.LOCAL_CONFIG).exists())
        self.assertTrue((target / "META-INF/openggf-mod.yaml").is_file())

    def test_resource_generator_receives_converter_classpath(self):
        (self.project / "generate_resources.py").write_text(
            "import os, pathlib, sys\n"
            "pathlib.Path(sys.argv[1], 'cp.txt').write_text(os.environ.get('OPENGGF_CLI_CLASSPATH', 'unset'))\n")
        target = self.project / "target/classes"
        launcher.copy_resources(self.project, target, "engine.jar" + os.pathsep + "sdk.jar")
        self.assertEqual("engine.jar" + os.pathsep + "sdk.jar", (target / "cp.txt").read_text())
        launcher.copy_resources(self.project, target)
        self.assertEqual(os.environ.get("OPENGGF_CLI_CLASSPATH", "unset"), (target / "cp.txt").read_text())

    def test_starpost_build_keeps_every_message_and_review_stamp(self):
        project = Path(__file__).resolve().parents[2] / "examples/starpost-valley"
        target = self.project / "target/classes"
        launcher.copy_resources(project, target)
        source = project / "src/main/resources/i18n"
        files = sorted(source.rglob("*.arb"))
        self.assertTrue(files)
        total = 0
        for file in files:
            packed = target / "i18n" / file.relative_to(source)
            total += packed.stat().st_size
            expected = json.loads(file.read_bytes())
            actual = json.loads(packed.read_bytes())
            self.assertEqual(expected.keys(), actual.keys(), file)
            for key, value in expected.items():
                if file.parent.name == "locales" and key.startswith("@") and not key.startswith("@@"):
                    before = value["x-openggf"]
                    after = actual[key]["x-openggf"]
                    self.assertEqual(before["sourceHash"], after["sourceHash"], key)
                    self.assertEqual(before.get("reviewed", False), after.get("reviewed", False), key)
                    self.assertEqual(before.get("translationHash"), after.get("translationHash"), key)
                else:
                    self.assertEqual(value, actual[key], key)
        self.assertLessEqual(total, 8 * 1024 * 1024, "mod catalog budget")

    def test_starpost_compaction_keeps_parent_overrides_and_rejects_duplicate_keys(self):
        generator = Path(__file__).resolve().parents[2] / "examples/starpost-valley/generate_resources.py"
        (self.project / generator.name).write_bytes(generator.read_bytes())
        root = self.project / "src/main/resources/i18n"
        (root / "source").mkdir(parents=True)
        (root / "locales").mkdir()
        (root / "source/base.arb").write_text('{"name":"Starpost Valley"}')
        # The regional catalog can deliberately override its parent's translation with English.
        stamp = {"reviewed": True, "sourceHash": "source", "translationHash": "translation"}
        entries = {"@@locale": "es-419", "@@parents": ["es", "en"], "name": "Starpost Valley",
                   "@name": {"x-openggf": stamp}}
        file = root / "locales/es-419.arb"
        file.write_text(json.dumps(entries))
        target = self.project / "target/classes"
        launcher.copy_resources(self.project, target)
        self.assertEqual(entries, json.loads((target / "i18n/locales/es-419.arb").read_bytes()))
        (target / "i18n/locales/es-419.arb").write_text('{"name":"one","name":"two"}')
        result = subprocess.run([sys.executable, str(generator), str(target)],
                                capture_output=True, text=True)
        self.assertNotEqual(0, result.returncode)
        self.assertIn("Duplicate catalog key", result.stderr)


if __name__ == "__main__":
    unittest.main()
