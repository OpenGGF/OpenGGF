"""ROM-free mobile probe packaging, comparison and device ownership tests."""

from contextlib import redirect_stdout
from io import StringIO
from pathlib import Path
import tempfile
import unittest
from unittest.mock import Mock, patch
from zipfile import ZipFile

import cost_probe as cost


def report(digest="abc", count=10):
    rows = [f"SAMPLE layout {count} {i} 1300 1500 600 0 {digest}" for i in range(7)]
    return "\n".join(["DEVICE sdk=29 is64=false heap=16777216 model=test", *rows,
                      "PROBE_OK", "INSTRUMENTATION_CODE: -1"])


class TestAndroidCostProbe(unittest.TestCase):
    def test_sdk_platform_with_or_without_minor_version(self):
        with tempfile.TemporaryDirectory() as folder:
            sdk = Path(folder)
            with self.assertRaises(FileNotFoundError):
                cost.compile_platform(sdk)
            for version in ("37.0", "37"):
                jar = sdk / "platforms" / f"android-{version}" / "android.jar"
                jar.parent.mkdir(parents=True)
                jar.touch()
                self.assertEqual(jar, cost.compile_platform(sdk))

    def test_preserves_release_dex_and_leaves_resources_behind(self):
        with tempfile.TemporaryDirectory() as folder:
            base, apk, driver = [Path(folder) / name for name in ("base.apk", "app.apk", "probe.zip")]
            with ZipFile(base, "w") as archive:
                archive.writestr("AndroidManifest.xml", b"test-only")
            with ZipFile(apk, "w") as archive:
                archive.writestr("classes2.dex", b"two")
                archive.writestr("classes.dex", b"one")
                archive.writestr("assets/extra", b"excluded")
                archive.writestr("AndroidManifest.xml", b"excluded")
            with ZipFile(driver, "w") as archive:
                archive.writestr("classes.dex", b"driver")
            cost.add_dex(base, apk, driver)
            with ZipFile(base) as archive:
                self.assertEqual({name: archive.read(name) for name in archive.namelist()}, {
                    "AndroidManifest.xml": b"test-only", "classes.dex": b"one",
                    "classes2.dex": b"two", "classes3.dex": b"driver"})

    def test_rejects_wrong_or_incomplete_work_before_reporting_speed(self):
        good = cost.samples(report())
        for bad in (cost.samples(report("changed")), cost.samples(report(count=11)),
                    {"different": good["layout"]}, {"layout": good["layout"][:-1]}):
            with redirect_stdout(StringIO()) as output, self.assertRaises(ValueError):
                cost.compare([good, good, bad, good])
            self.assertEqual("", output.getvalue())
        with self.assertRaises(ValueError):
            cost.samples(report().replace("PROBE_OK", "failure"))
        with self.assertRaises(ValueError):
            cost.samples(report().replace("layout 10 2", "layout 10 1"))
        with redirect_stdout(StringIO()) as output:
            cost.compare([good] * 4)
        self.assertEqual(["A", "B", "B", "A"], [line.split()[1] for line in output.getvalue().splitlines()])
        self.assertIn("cpu_ns=130.0", output.getvalue())

    def setUp(self):
        self.pair = [cost.Build(cost.PREFIX + name, "Probe", Path(name + ".apk")) for name in ("one", "two")]
        self.device = Mock(command=["adb", "-s", "test"])
        self.device.shell.return_value = ""

    @patch("cost_probe.subprocess.run")
    def test_never_replaces_or_removes_an_existing_package(self, run):
        self.device.shell.return_value = "package:" + self.pair[0].package
        with self.assertRaises(RuntimeError):
            cost.batch(self.device, [self.pair], None)
        run.assert_not_called()

    @patch("cost_probe.subprocess.run")
    def test_locked_device_is_untouched(self, run):
        self.device.require_unlocked.side_effect = RuntimeError("locked")
        with self.assertRaisesRegex(RuntimeError, "locked"):
            cost.batch(self.device, [self.pair], None)
        self.device.shell.assert_not_called()
        run.assert_not_called()

    @patch("cost_probe.subprocess.run")
    def test_changed_device_invalidates_pair_and_both_packages_are_removed(self, run):
        run.return_value = Mock(returncode=0, stdout="Success\n")
        self.device.shell.side_effect = ["", "", "", report(), report().replace("sdk=29", "sdk=30"), ""]
        with tempfile.TemporaryDirectory() as folder, redirect_stdout(StringIO()) as output:
            with self.assertRaisesRegex(ValueError, "changed during comparison"):
                cost.batch(self.device, [self.pair], Path(folder))
            self.assertNotIn("cpu_ns=", output.getvalue())
            self.assertEqual(["0-0-A.log", "0-1-B.log"], sorted(p.name for p in Path(folder).iterdir()))
        self.assertEqual([["uninstall", b.package] for b in self.pair],
                         [call.args[0][-2:] for call in run.call_args_list[2:]])

    @patch("cost_probe.subprocess.run")
    def test_uploads_may_change_between_builds_but_must_repeat_within_each_build(self, run):
        pair = [cost.Build(build.package, cost.CASES["atlas"][0], build.path) for build in self.pair]
        run.return_value = Mock(returncode=0, stdout="Success\n")
        base = "\n".join(["GLES renderer", "UPLOAD atlas-previous frames=64 calls=47 bytes=36096",
                          "UPLOAD atlas-current frames=64 calls=16 bytes=12288", report()])
        change = base.replace("47 bytes=36096", "31 bytes=23808")
        for repeat in (change, base, report(), change.replace("atlas-current", "atlas-previous"),
                       change.replace("calls=31", "calls=?")):
            with self.subTest(repeat=repeat), tempfile.TemporaryDirectory() as folder, redirect_stdout(StringIO()) as out:
                # Device properties, two installs, then A B B A and cleanup.
                self.device.shell.side_effect = ["", "", "", base, change, repeat, base, "", "", ""]
                if repeat == change:
                    cost.batch(self.device, [pair], Path(folder))
                    self.assertIn("cpu_ns=", out.getvalue())
                else:
                    with self.assertRaises(ValueError):
                        cost.batch(self.device, [pair], Path(folder))
                    self.assertNotIn("cpu_ns=", out.getvalue())
                self.assertEqual([["uninstall", build.package] for build in pair],
                                 [call.args[0][-2:] for call in run.call_args_list[-2:]])

    @patch("cost_probe.subprocess.run")
    def test_failed_second_install_removes_only_the_first_package(self, run):
        run.side_effect = [Mock(returncode=0, stdout="Success\n"),
                           Mock(returncode=1, stdout="", stderr="failed"), Mock(returncode=0)]
        with redirect_stdout(StringIO()), self.assertRaisesRegex(RuntimeError, "failed"):
            cost.batch(self.device, [self.pair], None)
        commands = [call.args[0] for call in run.call_args_list]
        self.assertEqual([["adb", "-s", "test", "install", "--no-incremental", "-R", "one.apk"],
                          ["adb", "-s", "test", "install", "--no-incremental", "-R", "two.apk"],
                          ["adb", "-s", "test", "uninstall", self.pair[0].package]], commands)
