"""Regression controls for Windows archive integrity and launcher inputs.

Runs without a Windows compiler; actual binary/audit/registration qualification
is performed by build_windows.py on the Windows builder.
"""
import json
from pathlib import Path
import struct
import subprocess
import sys
import tempfile
import unittest
import zipfile

from build_windows import bootstrap_manifest, archive_bundle, assemble, digest, extract_jar, pe_x64, run, retention_inputs
from qualify_wine import verify_bundle


def fake_pe():
    data = bytearray(128)
    data[:2] = b"MZ"
    struct.pack_into("<I", data, 60, 64)
    data[64:68] = b"PE\0\0"
    struct.pack_into("<H", data, 68, 0x8664)
    return data


class PackagingTests(unittest.TestCase):
    def test_runtime_control_tracks_the_built_api_and_rejects_incomplete_policy(self):
        with tempfile.TemporaryDirectory() as temp:
            policy = Path(temp) / "mod-api-release-policy.properties"
            for api, status in (("0.7.0", "candidate"), ("0.8.0", "published"), ("0.8.1", "published")):
                with self.subTest(api=api):
                    policy.write_text(f"masterLine=0.7\ncurrentApi={api}\ncurrentStatus={status}\n")
                    lines = bootstrap_manifest(policy).splitlines()
                    self.assertEqual([f'engineApiRange: "{api}"'],
                                     [line for line in lines if line.startswith("engineApiRange:")])
                    self.assertIn("entrypoint: nativecontrol.BootstrapControl", lines)
            for invalid in ("", "currentApi=*", "currentApi=0.8", "currentApi=0.7.0\ncurrentApi=0.8.0"):
                with self.subTest(invalid=invalid):
                    policy.write_text(invalid)
                    with self.assertRaisesRegex(ValueError, "currentApi"):
                        bootstrap_manifest(policy)

    def test_complete_bundle_and_tampered_mod(self):
        with tempfile.TemporaryDirectory(prefix="windows zip spaces ") as temp:
            root = Path(temp)
            image = root / "native/OpenGGF.exe"
            image.parent.mkdir()
            image.write_bytes(fake_pe())
            (image.parent / "support.dll").write_bytes(fake_pe())
            engine = root / "engine.jar"
            with zipfile.ZipFile(engine, "w") as jar:
                for index in range(5):
                    jar.writestr(f"windows/x64/org/lwjgl/{index}/lib{index}.dll", fake_pe())
            inputs = root / "inputs"
            (inputs / "mods").mkdir(parents=True)
            mod = inputs / "mods/hello-scene.jar"
            with zipfile.ZipFile(mod, "w") as jar:
                jar.writestr("META-INF/openggf-mod.yaml", "id: hello-scene\n")
                jar.writestr("content/sample.bin", b"unchanged")
            (inputs / "build-info.json").write_text(json.dumps({"sourceCommit": "a" * 40,
                "mods": [{"slug": "hello-scene", "id": "hello-scene", "jarSha256": digest(mod)}]}))
            fixture = root / "bootstrap-control.jar"
            with zipfile.ZipFile(fixture, "w") as jar:
                jar.writestr("control.txt", "runtime-only regression")
            scan_inputs = retention_inputs(inputs / "mods", fixture, root / "retention-inputs")
            self.assertEqual({mod.name, fixture.name}, {p.name for p in scan_inputs.iterdir()})
            self.assertEqual(digest(fixture), digest(scan_inputs / fixture.name))
            self.assertEqual(digest(mod), digest(scan_inputs / mod.name))
            self.assertFalse((inputs / "mods" / fixture.name).exists())
            contract = root / "contract"
            contract.mkdir()
            (contract / "members.tsv").write_text("C\tcom.openggf.Engine\n")
            graal = root / "graal"
            (graal / "legal").mkdir(parents=True)
            (graal / "legal/notice").write_text("notice")
            for name in ("LICENSE.txt", "THIRD_PARTY_LICENSE.txt"):
                (graal / name).write_text("retained")
            bundle = root / "bundle"
            assemble(bundle, image, engine, inputs, contract, graal, {}, "b" * 40)
            self.assertFalse((bundle / "mods" / fixture.name).exists())
            self.assertFalse((bundle / "quick-mods/bootstrap-control").exists())
            self.assertEqual("b" * 40, json.loads((bundle / "build-info.json").read_text())["nativeBuildSourceCommit"])
            self.assertIn("/tree/" + "b" * 40, (bundle / "README.txt").read_text())
            launcher = (bundle / "_launch.bat").read_text()
            self.assertIn('pushd "%~dp0"', launcher)
            self.assertIn('OpenGGF.exe %*', launcher)
            self.assertIn('-Dggfmod.dev.modDir=%~dp0quick-mods\\hello-scene" %*',
                          (bundle / "Launch hello-scene.bat").read_text())
            self.assertEqual(b"unchanged", (bundle / "quick-mods/hello-scene/content/sample.bin").read_bytes())
            config = (bundle / "config.yaml").read_text()
            for rom in ("s1.gen", "s2.gen", "s3k.gen"): self.assertIn('"' + rom + '"', config)
            output = root / "friends.zip"
            archive_bundle(bundle, output)
            self.assertEqual("b" * 40, verify_bundle(bundle)["nativeBuildSourceCommit"])
            untouched = (bundle / "SHA256SUMS.txt").read_bytes()
            (bundle / "SHA256SUMS.txt").write_text("")
            with self.assertRaisesRegex(ValueError, "coverage"): verify_bundle(bundle)
            (bundle / "SHA256SUMS.txt").write_bytes(untouched)
            with zipfile.ZipFile(output) as archive:
                self.assertIsNone(archive.testzip())
                self.assertIn("bundle/Launch hello-scene.bat", archive.namelist())
                self.assertNotIn("bundle/engine.jar", archive.namelist())
                self.assertIn("bundle/LICENSES/GraalVM/legal/notice", archive.namelist())
            self.assertIn(digest(output), output.with_suffix(".zip.sha256").read_text())
            with self.assertRaises(FileExistsError): archive_bundle(bundle, output)
            (bundle / "s1.gen").write_bytes(b"private")
            with self.assertRaisesRegex(ValueError, "ROM"): archive_bundle(bundle, root / "roms.zip")
            mod.write_bytes(b"tampered")
            with self.assertRaisesRegex(ValueError, "hash drift"):
                assemble(root / "tampered", image, engine, inputs, contract, graal, {})

    def test_invalid_pe_and_traversal(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            binary = root / "wrong.exe"
            data = fake_pe()
            struct.pack_into("<H", data, 68, 0x14c)
            binary.write_bytes(data)
            with self.assertRaisesRegex(ValueError, "AMD64"): pe_x64(binary)
            binary.write_bytes(b"text")
            with self.assertRaisesRegex(ValueError, "PE header"): pe_x64(binary)
            jar = root / "unsafe.jar"
            with zipfile.ZipFile(jar, "w") as archive: archive.writestr("../escaped", b"bad")
            with self.assertRaisesRegex(ValueError, "Unsafe"): extract_jar(jar, root / "extract")
            self.assertFalse((root / "escaped").exists())

    def test_abort_is_not_a_missing_member_pass(self):
        with tempfile.TemporaryDirectory() as temp:
            for code in (0, 2, 134):
                with self.assertRaisesRegex(AssertionError, "ordinary exit 1"):
                    run([sys.executable, "-c", f"print('MISSING native member: F'); raise SystemExit({code})"], temp,
                        "MISSING native member: F")
            run([sys.executable, "-c", "print('MISSING native member: F'); raise SystemExit(1)"], temp,
                "MISSING native member: F")


if __name__ == "__main__": unittest.main()
