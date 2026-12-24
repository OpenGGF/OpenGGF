"""Creator kit contracts: reproducibility, identity and authored-source boundaries."""
import hashlib
import importlib.util
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import xml.etree.ElementTree as ET
import zipfile

import build_creator_kit as kit
import build_project


class CreatorKitTest(unittest.TestCase):
    def test_starter_templates_have_separate_pinned_test_profile_and_nonempty_discovery(self):
        templates = Path(__file__).resolve().parents[2] / "src/main/resources/META-INF/openggf-mod-sdk/templates"
        namespace = {"m": "http://maven.apache.org/POM/4.0.0"}
        for name in ("pom.xml.template", "simple-pom.xml.template"):
            with self.subTest(template=name):
                text = (templates / name).read_text().replace("{{CONVERSION}}", "")
                document = ET.fromstring(text)
                profiles = {p.findtext("m:id", namespaces=namespace): p
                            for p in document.findall("m:profiles/m:profile", namespace)}
                self.assertIn("creator-tests", profiles)
                profile = profiles["creator-tests"]
                self.assertEqual("false", profile.findtext("m:properties/m:skipTests", namespaces=namespace))
                dependencies = profile.findall("m:dependencies/m:dependency", namespace)
                self.assertTrue(all(d.findtext("m:scope", namespaces=namespace) == "test" for d in dependencies))
                self.assertIn("<failIfNoTests>true</failIfNoTests>", text)

    def test_shared_example_builder_preserves_legacy_output_and_run_arguments(self):
        script = Path(__file__).resolve().parents[2] / "examples/build_example.py"
        spec = importlib.util.spec_from_file_location("example_builder", script)
        builder = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(builder)
        project = self.root / "examples/infinite-sonic"
        manifest = project / "src/main/resources/META-INF/openggf-mod.yaml"
        manifest.parent.mkdir(parents=True)
        manifest.write_text("id: infinite-sonic\n")
        (project / "src/main/java").mkdir(parents=True)
        (self.root / "target/examples-classpath.txt").write_text("dependencies")
        legacy = self.root / "target/infinite-sonic"
        with patch.object(builder, "ROOT", self.root), patch.object(builder.subprocess, "run") as run:
            jar = builder.build("infinite-sonic", run=True, skip_engine=True, output=legacy)
        self.assertEqual(legacy / "infinite-sonic.jar", jar)
        package, launch = run.call_args_list[-2:]
        self.assertEqual(["package", "--input", str(legacy / "classes"), "--out", str(jar)],
                         package.args[0][-5:])
        self.assertEqual(["run", str(legacy / "classes")], launch.args[0][-2:])

    def test_exports_every_authored_test_resource_and_source_generator(self):
        project = self.root / "examples/model-demo"
        inputs = {
            "src/main/resources/META-INF/openggf-mod.yaml": "id: model-demo\n",
            "src/test/java/demo/ModelTest.java": "// portable Jupiter test\n",
            "src/test/resources/fixture.txt": "authored fixture\n",
            "tools/generate_maps.py": "# reproducible source generator\n",
            "generate_resources.py": "# shared launcher's authored resource generator\n",
            "tools/__pycache__/stale.pyc": "not an authored input\n",
            "target/test-classes/demo/ModelTest.class": "not an authored input\n",
        }
        for relative, text in inputs.items():
            path = project / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
        entries = kit.export_examples(self.root)
        for relative in ("src/test/java/demo/ModelTest.java", "src/test/resources/fixture.txt",
                         "tools/generate_maps.py", "generate_resources.py"):
            self.assertEqual((project / relative).read_bytes(), entries["examples/model-demo/" + relative])
        self.assertFalse(any("__pycache__" in name or "target/test-classes" in name
                             or "ggfmod.local.json" in name for name in entries))
        readme = entries["examples/model-demo/README.md"].decode()
        self.assertIn("--test", readme)
        pom = ET.fromstring(entries["examples/model-demo/pom.xml"])
        ns = {"m": "http://maven.apache.org/POM/4.0.0"}
        execution = next(e for e in pom.findall("m:build/m:plugins/m:plugin/m:executions/m:execution", ns)
                         if e.findtext("m:id", namespaces=ns) == "generate-authored-resources")
        self.assertEqual("process-resources", execution.findtext("m:phase", namespaces=ns))
        self.assertEqual("${openggf.python}", execution.findtext("m:configuration/m:executable", namespaces=ns))

    def test_actual_export_includes_every_portable_example_test_and_three_islands_generator(self):
        root = Path(__file__).resolve().parents[2]
        entries = kit.export_examples(root)
        for name, project in kit.exported_projects(root).items():
            for file in (project / "src/test").rglob("*"):
                if file.is_file():
                    self.assertEqual(file.read_bytes(), entries["examples/" + name + "/" + file.relative_to(project).as_posix()])
        self.assertIn("examples/three-islands/tools/generate_maps.py", entries)
        mod = "examples/will-it-run/"
        notices = mod + "src/main/resources/META-INF/"
        self.assertIn(b"GPL-2.0-or-later", entries[notices + "NOTICE.md"])
        self.assertIn(b"id Software", entries[notices + "CREDITS.md"])
        self.assertIn(b"Chocolate Doom", entries[notices + "CREDITS.md"])
        self.assertEqual((root / "LICENSES/GPL-2.0.txt").read_bytes(), entries[mod + "LICENSE"])
        self.assertFalse(any(path.lower().endswith(".wad") for path in entries))
        for name, project in kit.exported_projects(root).items():
            licence = "GNU GENERAL PUBLIC LICENSE" if name == "will-it-run" else "MIT License"
            self.assertIn(licence, (project / "LICENSE").read_text(), name)
            self.assertEqual((project / "LICENSE").read_bytes(), entries["examples/" + name + "/LICENSE"])

    def test_sunshine_deck_package_matches_the_example_and_leaves_stock_sounds_on_the_rom(self):
        root = Path(__file__).resolve().parents[2]
        entries = kit.export_examples(root)
        project = "examples/mica-and-talon/"
        song = "run-into-the-sunshine"
        with zipfile.ZipFile(io.BytesIO(entries[project + song + ".smps.zip"])) as archive:
            manifest = json.loads(archive.read("manifest.json"))
            self.assertEqual("portable", manifest["profile"])
            self.assertTrue(manifest["source"]["redacted"])
            self.assertEqual("MIT", manifest["package"]["license"])
            self.assertIn("MIT License", manifest["package"]["rights"]["notes"])
            self.assertEqual(entries[project + "tools/music/" + song + ".smps.json"],
                             archive.read("source.smps.json"))
            bank = archive.read("track.bin")
            self.assertEqual(manifest["bank"]["sha256"], hashlib.sha256(bank).hexdigest())
            for fill in manifest["bank"]["fills"]:
                start = fill["offset"]
                self.assertEqual(bytes(fill["length"]), bank[start:start + fill["length"]])
            score = json.loads(archive.read("source.smps.json"))
            for asset in score["voices"] + score["envelopes"] + score["samples"]:
                if "ref" in asset.get("origin", {}):
                    self.assertNotIn("bytes", asset)
                    self.assertNotIn("pcmBase64", asset)
            for item in archive.infolist():
                self.assertEqual(zipfile.ZIP_STORED, item.compress_type)
                self.assertEqual(bytes.fromhex("555405000100000000"), item.extra)

    def test_archive_preserves_authored_walkthroughs_without_runtime_outputs(self):
        project = self.root / "examples/walkthrough-demo"
        inputs = {
            "src/main/resources/META-INF/openggf-mod.yaml": b"id: walkthrough-demo\nbaseGame: s3k\n",
            "walkthroughs/routes/cold.script": b"frames 20 RIGHT\n",
            "walkthroughs/routes/cold.bk2": b"authored controller movie\n",
            "walkthroughs/characters/README.md": b"# Authored character inputs\n",
            "walkthroughs/player.gen": b"private ROM bytes",
            "walkthroughs/config.yaml": b"private paths",
            "walkthroughs/frames/001.png": b"generated image",
            "walkthroughs/target/recorded.bk2": b"generated movie",
            "walkthroughs/saves/checkpoint.script": b"private save",
            "walkthroughs/.private/input.script": b"private workflow input",
            "walkthroughs/__pycache__/stale.script": b"not an authored input",
        }
        for relative, data in inputs.items():
            path = project / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
        entries = kit.collect(self.root, "abcdef123456")
        archive = self.root / "creator-kit.zip"
        kit.write_zip(entries, archive)
        expected = {"walkthroughs/routes/cold.script", "walkthroughs/routes/cold.bk2",
                    "walkthroughs/characters/README.md"}
        prefix = "examples/walkthrough-demo/"
        with zipfile.ZipFile(archive) as exported:
            actual = {name.removeprefix(prefix) for name in exported.namelist()
                      if name.startswith(prefix + "walkthroughs/")}
            self.assertEqual(expected, actual)
            manifest = json.loads(exported.read("creator-kit.json"))
            for relative in expected:
                name = prefix + relative
                self.assertEqual(inputs[relative], exported.read(name))
                self.assertEqual(hashlib.sha256(inputs[relative]).hexdigest(), manifest["sha256"][name])

    def test_walkthrough_export_does_not_follow_symlinked_inputs(self):
        project = self.root / "examples/link-demo"
        manifest = project / "src/main/resources/META-INF/openggf-mod.yaml"
        manifest.parent.mkdir(parents=True)
        manifest.write_text("id: link-demo\n")
        walkthroughs = project / "walkthroughs"
        walkthroughs.mkdir()
        (walkthroughs / "local.script").write_text("authored input")
        private = self.root / "private.gen"
        private.write_bytes(b"private ROM")
        try:
            (walkthroughs / "linked.bk2").symlink_to(private)
        except (OSError, NotImplementedError) as error:
            self.skipTest("Host does not permit creating symlinks: " + str(error))
        entries = kit.export_examples(self.root)
        self.assertTrue("examples/link-demo/walkthroughs/local.script" in entries,
                        "The ordinary authored input must be exported")
        self.assertFalse("examples/link-demo/walkthroughs/linked.bk2" in entries,
                         "A symlink must not supply controller input bytes")
        (walkthroughs / "linked.bk2").unlink()
        (walkthroughs / "local.script").unlink()
        walkthroughs.rmdir()
        private_directory = self.root / "private-inputs"
        private_directory.mkdir()
        (private_directory / "linked.script").write_text("private input")
        walkthroughs.symlink_to(private_directory, target_is_directory=True)
        self.assertFalse(any(name.startswith("examples/link-demo/walkthroughs/")
                             for name in kit.export_examples(self.root)))

    def test_generated_commands_supply_supported_game_roms(self):
        for game in ("s1", "s2", "s3k", "any", "scd", None):
            with self.subTest(base_game=game):
                name = "native-" + game if game else "standalone-demo"
                manifest = self.root / "examples" / name / "src/main/resources/META-INF/openggf-mod.yaml"
                manifest.parent.mkdir(parents=True)
                manifest.write_text("id: " + name + "\n" + ("baseGame: " + game + "\n" if game else ""))
                readme = kit.export_examples(self.root)["examples/" + name + "/README.md"].decode()
                command = next(line for line in readme.splitlines()
                               if line.startswith("python3 ../../tools/build_project.py . --test "))
                expected = "python3 ../../tools/build_project.py . --test --testkit ../../mod-testkit.jar"
                if game in ("s1", "s2", "s3k"):
                    expected += f' --{game} "/absolute/own-{game}.gen"'
                elif game == "scd":
                    expected += ' --scd "/absolute/own-scd.chd"'
                self.assertEqual(expected, command)
                self.assertIn("other tested games or donors", readme)

                launch = next(line for line in readme.splitlines()
                              if line.startswith("python3 ../../tools/build_project.py . --run"))
                launch_game = game if game in ("s1", "s2", "s3k") else "s2"
                media = ('--scd "/absolute/own-scd.chd"' if game == "scd"
                         else f'--{launch_game} "/absolute/own-{launch_game}.gen"')
                self.assertEqual("python3 ../../tools/build_project.py . --run" + (f" {media}" if game else ""), launch)

    def test_actual_second_strike_export_preserves_documented_controller_recipes(self):
        root = Path(__file__).resolve().parents[2]
        project = root / "examples/second-strike"
        inputs = sorted((project / "walkthroughs").rglob("*.script"))
        inputs += sorted((project / "walkthroughs").rglob("*.bk2"))
        self.assertTrue(inputs, "The maintained example must provide its documented inputs")
        entries = kit.export_examples(root)
        for source in inputs:
            name = "examples/second-strike/" + source.relative_to(project).as_posix()
            self.assertTrue(name in entries, "Missing authored controller recipe: " + name)
            self.assertEqual(source.read_bytes(), entries[name])
        self.assertIn(b'--test --testkit ../../mod-testkit.jar --s3k "/absolute/own-s3k.gen"',
                      entries["examples/second-strike/README.md"])

    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        (self.root / "target").mkdir()
        (self.root / "LICENSES").mkdir()
        for notice in ("LICENSE", "NOTICE.md", "CREDITS.md", "LICENSES/GPL-2.0.txt", "LICENSES/Schubfach-LICENSE"):
            (self.root / notice).write_bytes(notice.encode())
        (self.root / "docs/modding").mkdir(parents=True)
        (self.root / "examples").mkdir()
        (self.root / "tools/modding").mkdir(parents=True)
        (self.root / "tools/modding/build_project.py").write_text("# launcher")
        (self.root / "tools/modding/prepare_catalogue.py").write_text("# publisher")
        (self.root / "tools/modding/copy_example.py").write_text("# copier")
        template = self.root / "tools/modding/catalogue-repository"
        (template / ".github/workflows").mkdir(parents=True)
        (template / ".github/workflows/catalogue.yml").write_text("name: Validate")
        (template / "submissions").mkdir()
        (template / "submissions/.gitkeep").touch()
        (template / "withdrawn.txt").touch()
        (template / "README.md").write_text("Review")
        (template / "private.der").write_bytes(b"unrelated local file")
        (self.root / "pom.xml").write_text('<project xmlns="http://maven.apache.org/POM/4.0.0"><version>0.7.prerelease</version></project>')
        (self.root / "mod-api-release-policy.properties").write_text("currentApi=0.7.0\ncurrentStatus=candidate\n")
        self.campaign()
        self.artifacts()

    def test_project_resource_generator_runs_after_copy_and_propagates_failure(self):
        project = self.root / "generated-example"
        resources = project / "src/main/resources"
        resources.mkdir(parents=True)
        (resources / "source.txt").write_text("original")
        generator = project / "generate_resources.py"
        generator.write_text("from pathlib import Path\nimport sys\n"
            "out = Path(sys.argv[1])\n"
            "assert (out / 'source.txt').read_text() == 'original'\n"
            "(out / 'generated.dat').write_bytes(b'authored')\n")
        classes = project / "target/classes"
        build_project.copy_resources(project, classes)
        self.assertEqual(b"authored", (classes / "generated.dat").read_bytes())
        generator.write_text("raise SystemExit(17)\n")
        import subprocess
        with self.assertRaises(subprocess.CalledProcessError) as failure:
            build_project.copy_resources(project, classes)
        self.assertEqual(17, failure.exception.returncode)

    def campaign(self):
        project = self.root / kit.CAMPAIGN_SOURCE
        for relative, data in {"README.md": "[guide](../../../../../../docs/modding/guides/two-act-campaign.md)\n",
                               "tools/generate_assets.py": "# original reproducible fixture generator\n",
                               "src/main/java/example/tide/TideCircuitMod.java": "// original campaign fixture\n",
                               "src/main/resources/META-INF/openggf-mod.yaml": "id: sample-tide-circuit\nbaseGame: s2\n"}.items():
            path = project / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(data)
        for act in (1, 2):
            folder = project / f"src/main/resources/levels/tide/act{act}"
            folder.mkdir(parents=True)
            assets = {name.removesuffix(".bin"): name for name in sorted(kit.CAMPAIGN_ASSETS)}
            (folder / "level.json").write_text(json.dumps({"assets": assets}))
            for name in kit.CAMPAIGN_ASSETS:
                (folder / name).write_bytes((str(act) + name).encode())

    def artifacts(self, commit="abcdef123", dirty=False):
        identity = f"app.baseVersion=0.7.prerelease\napp.commit={commit}\napp.dirty={str(dirty).lower()}\n"
        for suffix in ("jar-with-dependencies", "openggf-mod-sdk", "openggf-mod-sdk-javadoc", "mod-testkit"):
            with zipfile.ZipFile(self.root / f"target/OpenGGF-0.7.prerelease-{suffix}.jar", "w") as jar:
                jar.writestr("version.properties" if suffix == "jar-with-dependencies" else "META-INF/openggf-build.properties", identity)
                if suffix == "mod-testkit":
                    for name in ("ModTestKit", "DeterministicInput", "CreatorTestLauncher"):
                        jar.writestr("com/openggf/mods/testing/" + name + ".class", b"class fixture")

    def mica_bundle(self, *, omit=None, wrong_digest=False):
        project = self.root / "examples/mica-and-talon"
        manifest = project / "src/main/resources/META-INF/openggf-mod.yaml"
        manifest.parent.mkdir(parents=True)
        manifest.write_text("id: mica-and-talon\nbaseGame: any\n")
        surface = project / "art/mica/portrait/hero.png"
        surface.parent.mkdir(parents=True)
        surface.write_bytes(b"original art")
        (surface.parent / "player.gen").write_bytes(b"private")
        stale = self.root / "target/bundled-mod-resources/examples/mica-and-talon/art"
        stale.mkdir(parents=True)
        (stale / "mica.ggfp").write_bytes(b"stale")
        (stale / "config.yaml").write_bytes(b"private")
        art = {f"art/{hero}{variant}.ggfp": b"GGFP\x00\x02\x00\x04fixture"
               for hero in ("mica", "talon") for variant in ("", "-powered-s2", "-powered-s3k")}
        art["art/mica/portrait/hero.png"] = surface.read_bytes()
        packed = io.BytesIO()
        with zipfile.ZipFile(packed, "w") as mod:
            for name, data in art.items():
                if name != omit:
                    mod.writestr(name, data)
            mod.writestr("micaandtalon/MicaMod.class", b"compiled")
            mod.writestr("network-defaults.properties", b"distribution only")
        data = packed.getvalue()
        record = dict(id="mica-and-talon", file="mica-and-talon-0.1.0.jar", size=len(data),
                      sha256="0" * 64 if wrong_digest else hashlib.sha256(data).hexdigest())
        with zipfile.ZipFile(self.root / "target/OpenGGF-0.7.prerelease-jar-with-dependencies.jar", "a") as engine:
            engine.writestr("META-INF/openggf/bundled-mods.json", json.dumps(dict(formatVersion=1, mods=[record])))
            engine.writestr("openggf-bundled/" + record["file"], data)
        return art

    def test_mica_export_uses_pinned_sheets_and_authored_surfaces_only(self):
        art = self.mica_bundle()
        entries = kit.collect(self.root, "abcdef123456")
        prefix = "examples/mica-and-talon/src/main/resources/"
        self.assertEqual(art, {key[len(prefix):]: data for key, data in entries.items()
                               if key.startswith(prefix) and not key.startswith(prefix + "META-INF/")})
        hashes = json.loads(entries["creator-kit.json"])["sha256"]
        for name, data in art.items():
            self.assertEqual(hashlib.sha256(data).hexdigest(), hashes[prefix + name])

    def test_mica_export_rejects_incomplete_sheet_set(self):
        self.mica_bundle(omit="art/talon-powered-s3k.ggfp")
        with self.assertRaisesRegex(ValueError, "talon-powered-s3k.ggfp"):
            kit.collect(self.root, "abcdef123456")

    def test_mica_export_rejects_stale_surface(self):
        self.mica_bundle()
        (self.root / "examples/mica-and-talon/art/mica/portrait/hero.png").write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "stale.*hero.png"):
            kit.collect(self.root, "abcdef123456")

    def test_mica_export_rejects_unpinned_nested_jar(self):
        self.mica_bundle(wrong_digest=True)
        with self.assertRaisesRegex(ValueError, "differs from the engine manifest"):
            kit.collect(self.root, "abcdef123456")

    def test_mica_export_rejects_removed_surface_even_when_engine_still_contains_it(self):
        self.mica_bundle()
        (self.root / "examples/mica-and-talon/art/mica/portrait/hero.png").unlink()
        with self.assertRaisesRegex(ValueError, "removed.*hero.png"):
            kit.collect(self.root, "abcdef123456")

    def test_reproducible_archive_hash_inventory_and_no_generated_assets(self):
        project = self.root / "examples/demo"
        (project / "src/main/resources/META-INF").mkdir(parents=True)
        (project / "src/main/resources/META-INF/openggf-mod.yaml").write_text("id: demo")
        (project / "target").mkdir()
        (project / "target/player.gen").write_bytes(b"not exported")
        (project / "config.yaml").write_text("private paths")
        (project / "README.md").write_text("[handbook](../../docs/modding/index.md)")
        (self.root / "docs/modding/index.md").write_text("[example](../../examples/demo/README.md) [source](../../src/Example.java)")
        entries = kit.collect(self.root, "abcdef123456")
        self.assertIn(b"${JAVA_HOME:+$JAVA_HOME/bin/}java", entries["ggfmod"])
        self.assertIn(b"$env:JAVA_HOME", entries["ggfmod.ps1"])
        manifest = json.loads(entries["creator-kit.json"])
        for notice in ("LICENSE", "NOTICE.md", "CREDITS.md", "LICENSES/GPL-2.0.txt", "LICENSES/Schubfach-LICENSE"):
            self.assertEqual(notice.encode(), entries[notice])
            self.assertIn(notice, manifest["sha256"])
        self.assertEqual(b"# publisher", entries["tools/prepare_catalogue.py"])
        self.assertEqual(b"# copier", entries["tools/copy_example.py"])
        self.assertEqual(b"name: Validate", entries["tools/catalogue-repository/.github/workflows/catalogue.yml"])
        self.assertIn("tools/catalogue-repository/submissions/.gitkeep", entries)
        self.assertNotIn("tools/catalogue-repository/private.der", entries)
        self.assertEqual("candidate", manifest["apiStatus"])
        self.assertIn(b"Mutable unpublished Mod API 0.7.0 candidate.", entries["examples/demo/README.md"])
        self.assertFalse(manifest["sourceDirty"])
        for name, digest in manifest["sha256"].items():
            self.assertEqual(hashlib.sha256(entries[name]).hexdigest(), digest)
        self.assertFalse(any("player.gen" in name or "config.yaml" in name for name in entries))
        self.assertIn(b"maven-compiler-plugin", entries["examples/demo/pom.xml"])
        self.assertIn(b"../../handbook/index.md", entries["examples/demo/README.md"])
        self.assertIn(b"../examples/demo/README.md", entries["handbook/index.md"])
        self.assertIn(b"https://github.com/OpenGGF/OpenGGF/blob/abcdef123456/src/Example.java", entries["handbook/index.md"])
        first, second = self.root / "first.zip", self.root / "second.zip"
        kit.write_zip(entries, first)
        kit.write_zip(entries, second)
        self.assertEqual(first.read_bytes(), second.read_bytes())
        with self.assertRaises(FileExistsError):
            kit.write_zip(entries, first)

    def test_published_kit_readme_and_metadata_name_the_frozen_contract(self):
        (self.root / "mod-api-release-policy.properties").write_text(
            "currentApi=0.8.0\ncurrentStatus=published\n")
        entries = kit.collect(self.root, "abcdef123456")
        manifest = json.loads(entries["creator-kit.json"])
        self.assertEqual("published", manifest["apiStatus"])
        self.assertEqual("0.8.0", manifest["apiVersion"])
        self.assertIn(b"Published Mod API 0.8.0", entries["README.md"])
        self.assertNotIn(b"unpublished", entries["README.md"])
        example = entries["examples/tide-circuit/README.md"]
        self.assertIn(b"Published Mod API 0.8.0", example)
        self.assertNotIn(b"mutable candidate", example)

    def test_rejects_mismatched_stale_and_unlabelled_dirty_artifacts(self):
        self.artifacts(commit="old")
        with self.assertRaisesRegex(ValueError, "commit"):
            kit.collect(self.root, "abcdef123456")
        self.artifacts(dirty=True)
        with self.assertRaisesRegex(ValueError, "dirty"):
            kit.collect(self.root, "abcdef123456")
        self.assertTrue(json.loads(kit.collect(self.root, "abcdef123456", True)["creator-kit.json"])["sourceDirty"])
        with zipfile.ZipFile(self.root / "target/OpenGGF-0.7.prerelease-mod-testkit.jar", "w") as jar:
            jar.writestr("META-INF/openggf-build.properties", "app.commit=different")
        with self.assertRaisesRegex(ValueError, "do not match"):
            kit.collect(self.root, "abcdef123456", True)

    def test_clean_engine_does_not_hide_edited_kit_sources(self):
        with self.assertRaisesRegex(ValueError, "dirty"):
            kit.collect(self.root, "abcdef123456", source_dirty=True)
        report = json.loads(kit.collect(self.root, "abcdef123456", True, source_dirty=True)["creator-kit.json"])
        self.assertTrue(report["sourceDirty"])

    def test_rejects_incomplete_or_mixed_testkit_classifier_contents(self):
        artifact = self.root / "target/OpenGGF-0.7.prerelease-mod-testkit.jar"
        with zipfile.ZipFile(artifact) as archive:
            original = {name: archive.read(name) for name in archive.namelist()}
        required = "com/openggf/mods/testing/CreatorTestLauncher.class"
        with zipfile.ZipFile(artifact, "w") as archive:
            for name, data in original.items():
                if name != required:
                    archive.writestr(name, data)
        with self.assertRaisesRegex(ValueError, "incomplete.*CreatorTestLauncher"):
            kit.collect(self.root, "abcdef123456")
        for unrelated in ("com/openggf/Engine.class", "com/openggf/tools/modsdk/GgfModCli.class",
                          "org/junit/jupiter/api/Test.class", "com/openggf/mods/testing/source.java"):
            with self.subTest(unrelated=unrelated), zipfile.ZipFile(artifact, "w") as archive:
                for name, data in original.items():
                    archive.writestr(name, data)
                archive.writestr(unrelated, b"unrelated fixture")
            with self.assertRaisesRegex(ValueError, "unrelated inputs"):
                kit.collect(self.root, "abcdef123456")

    def test_jar_payloads_are_reproducible_across_maven_entry_timestamps_and_order(self):
        archives = []
        for year, names in ((2020, ("b", "a")), (2026, ("a", "b"))):
            stream = io.BytesIO()
            with zipfile.ZipFile(stream, "w") as archive:
                for name in names:
                    archive.writestr(zipfile.ZipInfo(name, (year, 1, 1, 0, 0, 0)), name.encode())
            archives.append(kit.normalize_jar(stream.getvalue()))
        self.assertEqual(*archives)
        with zipfile.ZipFile(io.BytesIO(archives[0])) as archive:
            self.assertEqual(b"a", archive.read("a"))

    def test_portable_launch_isolates_config_and_passes_space_containing_rom_paths(self):
        project = self.root / "my project"
        (project / "src/main/resources/META-INF").mkdir(parents=True)
        (project / "src/main/resources/META-INF/openggf-mod.yaml").write_text("id: demo")
        (project / "config.yaml").write_text("untouched")
        rom = self.root / "own s2.gen"
        rom.write_bytes(b"own asset")
        engine, sdk = self.root / "engine.jar", self.root / "sdk.jar"
        for artifact, path in ((engine, "version.properties"), (sdk, "META-INF/openggf-build.properties")):
            with zipfile.ZipFile(artifact, "w") as archive:
                archive.writestr(path, "app.baseVersion=0.7.prerelease\napp.commit=abcdef123\napp.dirty=false")
        with patch.object(build_project.subprocess, "run") as run:
            build_project.build(project, engine, sdk, run=True, roms={"sonic2": rom})
        self.assertEqual("untouched", (project / "config.yaml").read_text())
        config = (project / "target/play/config.yaml").read_text()
        self.assertIn(json.dumps(str(rom)), config)
        self.assertEqual(project / "target/play", run.call_args.kwargs["cwd"])
        self.assertEqual(["run", str(project / "target/classes")], run.call_args.args[0][-2:])
        self.assertIn("--enable-native-access=ALL-UNNAMED", run.call_args.args[0])
        self.assertEqual(b"own asset", rom.read_bytes())

    def test_exported_hello_tests_use_opt_in_jupiter_profile_and_never_enter_production_inputs(self):
        project = self.root / "examples/hello-scene"
        main = project / "src/main/resources/META-INF/openggf-mod.yaml"
        main.parent.mkdir(parents=True)
        main.write_text("id: hello-scene")
        specimen = project / "src/test/java/hello/HelloSceneIntegrationTest.java"
        specimen.parent.mkdir(parents=True)
        specimen.write_text("// production-backed test specimen")
        entries = kit.export_examples(self.root)
        self.assertEqual(specimen.read_bytes(), entries["examples/hello-scene/src/test/java/hello/HelloSceneIntegrationTest.java"])
        pom = entries["examples/hello-scene/pom.xml"]
        self.assertIn(b"<maven.compiler.release>25</maven.compiler.release>", pom)
        self.assertIn(b"<executable>${java.home}/bin/java</executable>", pom)
        self.assertIn(b"<argLine>--enable-native-access=ALL-UNNAMED</argLine>", pom)
        self.assertIn(b"src/creator-tests-disabled", pom)
        self.assertIn(b"<skipTests>true</skipTests>", pom)
        self.assertIn(b"<skipTests>false</skipTests>", pom)
        self.assertIn(b"<classifier>mod-testkit</classifier><scope>test</scope>", pom)
        self.assertIn(b"<artifactId>maven-surefire-plugin</artifactId><version>3.2.5", pom)

    def test_actual_export_builds_only_pending_migration_examples_in_the_expert_lane(self):
        root = Path(__file__).resolve().parents[2]
        pending = kit.pending_migration(root)
        self.assertTrue(pending <= set(kit.exported_projects(root)), pending)
        entries = kit.export_examples(root)
        for name in kit.exported_projects(root):
            readme = entries["examples/" + name + "/README.md"].decode()
            self.assertEqual(name in pending, "build_project.py . --expert-legacy" in readme, name)

    def test_exported_readme_leads_with_artifact_build_and_run_instructions(self):
        project = self.root / "examples/hello-scene"
        main = project / "src/main/resources/META-INF/openggf-mod.yaml"
        main.parent.mkdir(parents=True)
        main.write_text("id: hello-scene\nbaseGame: s3k\n")
        original = "# Original scene notes\n\nBuild from source with python3 play.py.\n"
        (project / "README.md").write_text(original)
        readme = kit.export_examples(self.root)["examples/hello-scene/README.md"].decode()
        self.assertTrue(readme.startswith("# Build hello-scene from the creator kit"))
        self.assertLess(readme.index("python3 ../../tools/build_project.py ."), readme.index("python3 play.py"))
        for instruction in ("25 JDK", '-Dopenggf.engine.jar="/absolute/kit/engine.jar"',
                            '-Dopenggf.sdk.jar="/absolute/kit/sdk.jar"', "target/hello-scene-mod.jar",
                            '--run --s3k "/absolute/own-s3k.gen"', "target/play"):
            self.assertIn(instruction, readme)
        self.assertTrue(readme.endswith(original))

    def test_campaign_export_contains_all_original_assets_generator_and_local_guide_links(self):
        guide = self.root / "docs/modding/guides/two-act-campaign.md"
        guide.parent.mkdir(parents=True)
        guide.write_text("[complete campaign](../../../src/test/resources/mods/sample-two-act-campaign-src/project/)\n")
        entries = kit.collect(self.root, "abcdef123456")
        prefix = "examples/tide-circuit/"
        assets = [name for name in entries if name.startswith(prefix) and name.endswith(".bin")]
        self.assertEqual(22, len(assets))
        for name in assets:
            source = self.root / kit.CAMPAIGN_SOURCE / name.removeprefix(prefix)
            self.assertEqual(source.read_bytes(), entries[name])
        self.assertIn(prefix + "tools/generate_assets.py", entries)
        pom = entries[prefix + "pom.xml"]
        self.assertIn(b"<artifactId>tide-circuit</artifactId>", pom)
        self.assertIn(b"maven-compiler-plugin</artifactId><version>3.14.0", pom)
        self.assertNotIn(b"published-openggf", pom)
        self.assertIn(b'--run --s2 "/absolute/own-s2.gen"', entries[prefix + "README.md"])
        self.assertIn(b"../../handbook/guides/two-act-campaign.md", entries[prefix + "README.md"])
        self.assertIn(b"../../examples/tide-circuit/README.md", entries["handbook/guides/two-act-campaign.md"])

    def test_campaign_export_fails_on_missing_generated_source_assets_or_generator(self):
        project = self.root / kit.CAMPAIGN_SOURCE
        asset = project / "src/main/resources/levels/tide/act2/patterns.bin"
        payload = asset.read_bytes()
        asset.unlink()
        with self.assertRaisesRegex(ValueError, "Missing maintained campaign asset.*act2/patterns.bin"):
            kit.export_examples(self.root)
        asset.write_bytes(payload)
        (project / "tools/generate_assets.py").unlink()
        with self.assertRaisesRegex(ValueError, "Missing maintained campaign source input.*generate_assets.py"):
            kit.export_examples(self.root)

    def test_portable_build_refuses_wrong_testkit_identity_before_compiling(self):
        engine = self.root / "target/OpenGGF-0.7.prerelease-jar-with-dependencies.jar"
        sdk = self.root / "target/OpenGGF-0.7.prerelease-openggf-mod-sdk.jar"
        testkit = self.root / "wrong-testkit.jar"
        with zipfile.ZipFile(testkit, "w") as archive:
            archive.writestr("META-INF/openggf-build.properties", "app.commit=other")
        with self.assertRaisesRegex(ValueError, "same candidate"):
            build_project.matching_artifacts(engine, sdk, testkit)

    def test_matching_local_artifacts_are_not_default_profiles_suppressed_by_native_or_test_profiles(self):
        root = Path(__file__).resolve().parents[2]
        template = root / "src/main/resources/META-INF/openggf-mod-sdk/templates/pom.xml.template"
        poms = [template, *sorted((root / "src/test/resources/mods").glob("*/project/pom.xml"))]
        namespace = {"m": "http://maven.apache.org/POM/4.0.0"}
        checked = set()
        for path in poms:
            document = ET.parse(path)
            profiles = {profile.findtext("m:id", namespaces=namespace): profile
                        for profile in document.findall("m:profiles/m:profile", namespace)}
            if "local-openggf" not in profiles:
                continue
            with self.subTest(pom=str(path.relative_to(root))):
                local = profiles["local-openggf"]
                self.assertEqual("openggf.engine.jar", local.findtext("m:activation/m:property/m:name", namespaces=namespace))
                self.assertIsNone(local.find("m:activation/m:activeByDefault", namespace))
                dependencies = local.findall("m:dependencies/m:dependency", namespace)
                system_paths = {dependency.findtext("m:systemPath", namespaces=namespace)
                                for dependency in dependencies}
                self.assertTrue({"${openggf.engine.jar}", "${openggf.sdk.jar}"}.issubset(system_paths))
                if "published-openggf" in profiles:
                    self.assertIsNone(profiles["published-openggf"].find("m:activation", namespace))
                checked.add(path)
        expected = {template, *(root / f"src/test/resources/mods/{sample}/project/pom.xml"
                               for sample in ("sample-mod-src", "sample-flappy-src", "sample-rom-art-remix-src",
                                              "sample-standalone-src", "sample-platformer-src"))}
        self.assertTrue(expected.issubset(checked), "The maintained projects and embedded generic template must remain covered")

        platformer = ET.parse(root / "src/test/resources/mods/sample-platformer-src/project/pom.xml")
        profiles = {profile.findtext("m:id", namespaces=namespace): profile
                    for profile in platformer.findall("m:profiles/m:profile", namespace)}
        for native in ("linux", "macos", "macos-arm64", "windows"):
            self.assertIsNotNone(profiles[f"lwjgl-natives-{native}"].find("m:activation/m:os", namespace))
        dependencies = profiles["local-openggf"].findall("m:dependencies/m:dependency", namespace)
        native_dependencies = {(dependency.findtext("m:artifactId", namespaces=namespace),
                                dependency.findtext("m:classifier", namespaces=namespace))
                               for dependency in dependencies}
        self.assertTrue({("lwjgl", "${lwjgl.natives}"), ("lwjgl-stb", "${lwjgl.natives}")}.issubset(native_dependencies))


if __name__ == "__main__":
    unittest.main()
