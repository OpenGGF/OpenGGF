"""Exercise the release workflow's Linux packaging with a native build fixture."""

import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import tarfile
import tempfile
import textwrap
import unittest
import zipfile


ROOT = Path(__file__).resolve().parents[2]


class LinuxPackageTests(unittest.TestCase):
    def test_packages_native_build_without_overwriting_executable(self):
        workflow = (ROOT / ".github/workflows/release.yml").read_text(encoding="utf-8")
        step = workflow.split("      - name: Package (Linux)\n", 1)[1].split(
            "      - name:", 1)[0]
        settings, script = step.split("        run: |\n", 1)
        env = dict(re.findall(r"^          (\w+): (.+)$", settings, re.MULTILINE))

        with tempfile.TemporaryDirectory(prefix="openggf linux package ") as tmp:
            project = Path(tmp)
            (project / "tools/native-image").mkdir(parents=True)
            shutil.copy2(ROOT / "tools/native-image/package_inventory.py", project / "tools/native-image")
            build = project / env["BUILD_ROOT"]
            (build / "native-libs").mkdir(parents=True)
            executable = build / "OpenGGF"
            payload = b"#!/bin/sh\nexit 0\n"
            executable.write_bytes(payload)
            executable.chmod(0o755)
            # Native boot checks may leave real settings beside the executable.
            (build / "config.yaml").write_text("discord:\n  enabled: true\n", encoding="utf-8")
            example = (ROOT / "src/main/resources/config.yaml").read_bytes()
            (build / "config.yaml.example").write_bytes(example)
            (project / "src/main/resources").mkdir(parents=True)
            (project / "src/main/resources/config.yaml").write_bytes(example)
            (build / "native-libs/liblwjgl.so").write_bytes(b"native fixture")
            (build / "liblwjgl.so").write_bytes(b"native fixture")
            (build / "libjvm.so").write_bytes(b"runtime-loading support fixture")
            (build / "bundled").mkdir()
            (build / "bundled/time-attack-1.0.0.jar").write_bytes(b"bundled mod fixture")
            notices = build / "native-licenses/GraalVM"
            (notices / "legal").mkdir(parents=True)
            (notices / "LICENSE.txt").write_text("Community license fixture\n")
            (notices / "SOURCE.txt").write_text("Community source fixture\n")
            (notices / "legal/fixture.txt").write_text("Third-party notice fixture\n")
            for name in ("LICENSE", "NOTICE.md", "CREDITS.md"):
                shutil.copy2(ROOT / name, project / name)
            shutil.copytree(ROOT / "LICENSES", project / "LICENSES")

            result = subprocess.run(
                ["bash", "-e", "-c", textwrap.dedent(script)],
                cwd=project, env={**os.environ, **env, "PLATFORM": "linux"}, capture_output=True, text=True,
            )
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertEqual(executable.read_bytes(), payload)
            self.assertTrue(os.access(executable, os.X_OK))
            # This is the location consumed by both artifact validation and upload.
            with tarfile.open(project / "target/OpenGGF-linux.tar.gz", "r:gz") as archive:
                settings = project / "existing install/OpenGGF/config.yaml"
                settings.parent.mkdir(parents=True)
                preferences = b"discord:\n  enabled: false\n"
                settings.write_bytes(preferences)
                archive.extractall(settings.parent.parent, filter="data")
                self.assertEqual(settings.read_bytes(), preferences)
                self.assertNotIn("OpenGGF/config.yaml", archive.getnames())
                self.assertEqual(settings.with_name("config.yaml.example").read_bytes(), example)

                manifest = settings.with_name("OpenGGF.files").read_text().splitlines()
                self.assertEqual(manifest[0], "OpenGGF/1 OpenGGF-linux.tar.gz")
                self.assertIn(hashlib.sha256(payload).hexdigest() + "  OpenGGF", manifest)
                self.assertFalse(any(row.endswith("  config.yaml") for row in manifest))
                required = {
                    "OpenGGF/OpenGGF.files",
                    "OpenGGF/OpenGGF", "OpenGGF/liblwjgl.so",
                    "OpenGGF/LICENSE", "OpenGGF/NOTICE.md", "OpenGGF/CREDITS.md",
                    "OpenGGF/LICENSES/LGPL-2.1.txt",
                    "OpenGGF/libjvm.so", "OpenGGF/bundled/time-attack-1.0.0.jar",
                    "OpenGGF/LICENSES/GraalVM/LICENSE.txt", "OpenGGF/LICENSES/GraalVM/SOURCE.txt",
                    "OpenGGF/LICENSES/GraalVM/legal/fixture.txt",
                }
                self.assertTrue(required.issubset(archive.getnames()))
                self.assertEqual(archive.extractfile("OpenGGF/OpenGGF").read(), payload)
                self.assertEqual(archive.extractfile("OpenGGF/libjvm.so").read(),
                                 b"runtime-loading support fixture")
                self.assertNotEqual(archive.getmember("OpenGGF/OpenGGF").mode & 0o111, 0)

            subprocess.run(["bash", "-e", "-c", textwrap.dedent(script)], cwd=project,
                           env={**os.environ, **env, "PLATFORM": "linux-arm64"}, check=True)
            with zipfile.ZipFile(project / "target/OpenGGF-linux-arm64.zip") as archive:
                self.assertTrue(required.issubset(archive.namelist()))
                self.assertEqual(archive.read("OpenGGF/OpenGGF.files").decode().splitlines(),
                                 ["OpenGGF/1 OpenGGF-linux-arm64.zip", *manifest[1:]])
                self.assertNotIn("OpenGGF/config.yaml", archive.namelist())
                self.assertEqual(archive.read("OpenGGF/config.yaml.example"), example)
                self.assertEqual(archive.read("OpenGGF/OpenGGF"), payload)
                self.assertTrue((archive.getinfo("OpenGGF/OpenGGF").external_attr >> 16) & 0o100)


if __name__ == "__main__":
    unittest.main()
