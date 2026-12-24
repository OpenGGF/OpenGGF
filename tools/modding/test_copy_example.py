"""Exercise the exported example copier with the kit builder's real source layout."""
import hashlib
import json
from pathlib import Path
import tempfile
import unittest

import build_creator_kit
import copy_example

ROOT = Path(__file__).resolve().parents[2]


class CopyExampleTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        exported = build_creator_kit.export_examples(ROOT)
        cls.example = {key: value for key, value in exported.items() if key.startswith("examples/hello-scene/")}

    def setUp(self):
        scratch = tempfile.TemporaryDirectory()
        self.addCleanup(scratch.cleanup)
        root = Path(scratch.name)
        self.kit = root / "kit"
        self.destination = root / "my scene"
        self.manifest = self.kit / "creator-kit.json"
        self.project = self.kit / "examples/hello-scene"
        for name, content in self.example.items():
            path = self.kit / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(content)
        self.hashes = {name: hashlib.sha256(content).hexdigest() for name, content in self.example.items()}
        self.write_inventory()

    def write_inventory(self):
        self.manifest.write_text(json.dumps({"formatVersion": 1, "sha256": self.hashes}), encoding="utf-8")

    def test_copy_preserves_notice_and_settings_but_excludes_local_outputs(self):
        (self.project / "ggfmod.local.json").write_text("{}")
        (self.project / "target").mkdir()
        (self.project / "target/test.jar").touch()
        result = copy_example.copy_example(self.kit, "hello-scene", self.destination)
        self.assertEqual((self.project / "LICENSE").read_bytes(), (result / "LICENSE").read_bytes())
        self.assertTrue((result / "src/main/resources/META-INF/openggf-settings.yaml").is_file())
        self.assertFalse((result / "ggfmod.local.json").exists())
        self.assertFalse((result / "target").exists())
        edit = result / "src/main/java/hello/HelloScene.java"
        edit.write_text("changed")
        with self.assertRaises(ValueError):
            copy_example.copy_example(self.kit, "hello-scene", result)
        self.assertEqual("changed", edit.read_text())
        self.assertIn("MUSIC_AIZ1", (self.project / edit.relative_to(result)).read_text(encoding="utf-8"))

    def test_refuses_changed_source_and_unsafe_names_without_publishing_partial_copy(self):
        for name, dest in (("../hello-scene", self.destination), ("missing", self.destination),
                           ("hello-scene", self.kit / "work")):
            with self.assertRaises(ValueError):
                copy_example.copy_example(self.kit, name, dest)
            self.assertFalse(dest.exists())
        self.hashes["examples/hello-scene/../escape"] = "0" * 64
        self.write_inventory()
        with self.assertRaises(ValueError):
            copy_example.copy_example(self.kit, "hello-scene", self.destination)
        self.assertFalse(self.destination.exists())
        self.hashes.pop("examples/hello-scene/../escape")
        self.write_inventory()
        (self.project / "LICENSE").write_text("changed")
        with self.assertRaisesRegex(ValueError, "Kit source changed"):
            copy_example.copy_example(self.kit, "hello-scene", self.destination)
        self.assertFalse(self.destination.exists())
