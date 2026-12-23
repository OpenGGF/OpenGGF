"""Qualification of installed worker inputs using small synthetic distribution archives."""

from pathlib import Path
import tempfile
import unittest
from unittest import mock
import zipfile

import package_worker as worker


class TestPackageWorker(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.jar = self.root / "player.jar"
        self.out = self.root / "worker.jar"
        self.desktop = "com/openggf/desktop/DesktopWorker.class"
        self.provider = "META-INF/services/com.openggf.isolation.WorkerPlatform"
        with zipfile.ZipFile(self.jar, "x") as distribution:
            for name in (worker.MAIN, self.desktop, "com/openggf/Engine.class"):
                distribution.writestr(name, b"engine")

    def test_only_trusted_platform_is_registered_and_player_content_is_removed(self):
        with zipfile.ZipFile(self.jar, "a") as distribution:
            for name in ("openggf-bundled/sample.jar", "META-INF/openggf/bundled-mods.json",
                         "META-INF/openggf/isolated-catalog.properties", "META-INF/openggf/webzone-catalogue.properties",
                         "META-INF/openggf-mod-sdk/api.jar",
                         "META-INF/services/com.sun.source.util.Plugin", "injected.dll", "libsample.so"):
                distribution.writestr(name, b"player")
        worker.write_engine(self.jar, self.out)
        with zipfile.ZipFile(self.out) as engine:
            self.assertEqual(set(engine.namelist()),
                             {worker.MAIN, self.desktop, self.provider, "com/openggf/Engine.class"})
            self.assertEqual(engine.read(self.provider), b"com.openggf.desktop.DesktopWorker\n")

    def test_runtime_rejects_extra_payload_and_preexisting_service_provider(self):
        for name in ("unknown.JAR", "embedded.dex", "image.gen", "disc.chd", self.provider):
            with self.subTest(name=name):
                with zipfile.ZipFile(self.jar, "w") as distribution:
                    for entry in (worker.MAIN, self.desktop, name):
                        distribution.writestr(entry, b"input")
                with self.assertRaises(ValueError):
                    worker.write_engine(self.jar, self.out)
                self.out.unlink(missing_ok=True)

    def test_native_libraries_are_limited_to_the_selected_architecture_and_worker_needs(self):
        modules = ("lwjgl", "lwjgl_opengl", "lwjgl_stb", "freetype")
        cases = (("Linux", "linux", "x86_64", "x64", "lib", ".so"),
                 ("Windows", "windows", "AMD64", "x64", "", ".dll"),
                 ("Darwin", "macos", "arm64", "arm64", "lib", ".dylib"))
        with zipfile.ZipFile(self.jar, "a") as distribution:
            for _, folder, _, arch, prefix, ext in cases:
                for module in (*modules, "glfw", "openal", "unknown", "java"):
                    name = prefix + module + ext
                    distribution.writestr(f"{folder}/{arch}/org/lwjgl/test/{name}", b"expected")
                    distribution.writestr(f"{folder}/x86/org/lwjgl/test/{name}", b"other")
        for system, _, machine, _, prefix, ext in cases:
            runtime = self.root / system
            binaries = runtime / "bin"
            binaries.mkdir(parents=True)
            with self.subTest(system=system), mock.patch("package_worker.platform.machine", return_value=machine):
                worker.stage_natives(self.jar, runtime, system)
                expected = {prefix + m + ext: b"expected" for m in modules}
                if system == "Windows":
                    expected["openggf-freetype.dll"] = expected.pop("freetype.dll")
                self.assertEqual({path.name: path.read_bytes() for path in binaries.iterdir()}, expected)
                with self.assertRaises(FileExistsError):
                    worker.stage_natives(self.jar, runtime, system)

    def test_windows_keeps_jlink_freetype_and_stages_the_lwjgl_build_separately(self):
        binaries = self.root / "bin"
        binaries.mkdir()
        (binaries / "freetype.dll").write_bytes(b"java.desktop")
        with zipfile.ZipFile(self.jar, "a") as distribution:
            for module in ("lwjgl", "lwjgl_opengl", "lwjgl_stb", "freetype"):
                distribution.writestr(f"windows/x64/org/lwjgl/{module}.dll", module.encode())
        with mock.patch("package_worker.platform.machine", return_value="AMD64"):
            worker.stage_natives(self.jar, self.root, "Windows")
        self.assertEqual(b"java.desktop", (binaries / "freetype.dll").read_bytes())
        self.assertEqual(b"freetype", (binaries / "openggf-freetype.dll").read_bytes())

    def test_incomplete_native_set_is_unusable(self):
        (self.root / "bin").mkdir()
        with mock.patch("package_worker.platform.machine", return_value="x86_64"):
            with self.assertRaisesRegex(ValueError, "lwjgl"):
                worker.stage_natives(self.jar, self.root, "Linux")


if __name__ == "__main__":
    unittest.main()
