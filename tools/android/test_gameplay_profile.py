"""Run with python3 -m unittest discover -s tools/android."""

from pathlib import Path
import struct
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZIP_DEFLATED, ZIP_STORED, ZipFile
import zlib

import build_apk
import gameplay_profile
from gameplay_profile import busy_classes, check, rules

CODE = [b"first dex", b"second dex"]


def profile(version, dexes):
    keys = [("base.apk" if index == 0 else f"base.apk!classes{index + 1}.dex").encode() for index in range(len(dexes))]
    if version == b"015\0":
        section = struct.pack("<H", len(dexes)) + b"".join(
            struct.pack("<3IH", zlib.crc32(dex), 1, 1, len(key)) + key for dex, key in zip(dexes, keys))
        return b"pro\0" + version + struct.pack("<5I", 1, 0, 28, len(section), 0) + section
    body = b"".join(struct.pack("<2H3I", len(key), 0, 0, zlib.crc32(dex), 1) + key for dex, key in zip(dexes, keys))
    packed = zlib.compress(body)
    return b"pro\0" + version + struct.pack("<B2I", len(dexes), len(body), len(packed)) + packed


class GameplayProfileTest(unittest.TestCase):
    def failures(self, new=None, old=None, method=ZIP_STORED):
        with tempfile.TemporaryDirectory() as directory:
            apk = Path(directory) / "app.apk"
            with ZipFile(apk, "w") as archive:
                archive.writestr("classes.dex", CODE[0])
                archive.writestr("classes2.dex", CODE[1])
                for name, data in zip(gameplay_profile.PROFILES, (new, old)):
                    if data is not None:
                        archive.writestr(name, data, method)
            return check(apk)

    def test_an_apk_needs_both_profiles_made_for_its_own_code(self):
        new, old = profile(b"015\0", CODE), profile(b"010\0", CODE)
        self.assertEqual(self.failures(new, old), [])
        self.assertEqual(len(self.failures()), 2)
        self.assertIn("missing", self.failures(new)[0])
        stale = self.failures(profile(b"015\0", [CODE[0], b"older"]), profile(b"010\0", [CODE[0], b"older"]))
        self.assertEqual(len(stale), 2)
        self.assertTrue(all("classes2.dex" in problem and "classes.dex" not in problem for problem in stale))
        self.assertEqual(len(self.failures(old, new)), 2, "each Android version reads its own layout")
        self.assertEqual(len(self.failures(new, old, ZIP_DEFLATED)), 2)
        self.assertIn("cannot be read", self.failures(new[:40], old)[0])

    def test_rules_follow_packages_which_are_mostly_busy_and_keep_other_classes_apart(self):
        with tempfile.TemporaryDirectory() as directory:
            pc, device = Path(directory) / "pc.txt", Path(directory) / "device.txt"
            pc.write_text("  120   44 %     3       com.openggf.rings.Ring::draw @ 5 (40 bytes)\n"
                          "  121   45       3       com.openggf.rings.Ring$$Lambda/0x00ff::run (4 bytes)\n"
                          "  122   46       1       com.openggf.menu.Page::width (5 bytes)\n"
                          "  123   47       1       org.other.Thing::go (5 bytes)\n")
            device.write_text("HSPLcom/openggf/rings/Spill;->fall()V\nLcom/openggf/menu/Seen;\n"
                              "HPLcom/openggf/rings/Magnet$$ExternalSyntheticLambda3;->run()V\n")
            busy = busy_classes([pc, device])
        classes = {"com/openggf/rings/" + name for name in ("Ring", "Spill", "Magnet", "Unused")}
        classes |= {"com/openggf/menu/" + name for name in ("Page", "Page$$ExternalSyntheticLambda0", "A", "B", "C")}
        classes |= {"org/other/" + name for name in ("Thing", "A", "B", "C")}
        self.assertEqual(list(rules(busy, classes)), [
            "HSPLcom/openggf/menu/Page;->**(**)**",
            "HSPLcom/openggf/menu/Page$$ExternalSynthetic*;->**(**)**",
            "HSPLcom/openggf/rings/*;->**(**)**",
            "HSPLorg/other/Thing;->**(**)**"])

    def test_refresh_includes_initializers_and_preserves_unrelated_package_members(self):
        with tempfile.TemporaryDirectory() as directory:
            log = Path(directory) / "hot"
            log.write_text("[2.4s][info][class,init] 402 Initializing 'com/openggf/menu/Art'(no method) (0x1)\n"
                           "  412  42  1  com.openggf.menu.Draw::run (23 bytes)\n")
            sampled = busy_classes([log])
            self.assertEqual({"com/openggf/menu/Art", "com/openggf/menu/Draw"}, sampled)
            classes = sampled | {"com/openggf/menu/Old", "com/openggf/menu/Unused"}
            saved = gameplay_profile.covered_classes(["HSPLcom/openggf/menu/Old;->**(**)**"], classes)
            refreshed = list(rules(sampled | saved, classes, package_share=1.0))
            self.assertEqual(sampled | saved, gameplay_profile.covered_classes(refreshed, classes))

    def test_samples_require_the_dex_class_in_its_own_package_or_an_exact_rule(self):
        package = "com/openggf/level/"
        outer = package + "Layer"
        inner = outer + "$ProbeCopy"
        child = package + "objects/Layer"
        gone = package + "OldName"
        synthetic = outer + "$$ExternalSyntheticLambda2"
        dex = {outer, inner, child, synthetic}
        sampled = {outer, inner, child, gone}
        exact = list(rules({outer}, dex))
        self.assertEqual([inner, child], gameplay_profile.missing_classes(sampled, dex, exact))
        self.assertEqual({outer, synthetic}, gameplay_profile.covered_classes(exact, dex))
        self.assertEqual([synthetic], gameplay_profile.missing_classes({outer}, dex, exact[:1]))
        wildcard = ["HSPLcom/openggf/level/*;->**(**)**"]
        self.assertEqual([child], gameplay_profile.missing_classes(sampled, dex, wildcard))
        self.assertEqual([], gameplay_profile.missing_classes(sampled, dex, list(rules(sampled, dex))))

    def test_check_with_samples_rejects_missing_hot_code_even_with_matching_dex_checksums(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            apk = root / "game.apk"
            log = root / "compilations"
            log.write_text("  123  42  1  com.openggf.level.Pose::bake (23 bytes)\n")
            with ZipFile(apk, "w") as archive:
                for index, data in enumerate(CODE):
                    archive.writestr("classes.dex" if not index else "classes2.dex", data)
                for name, magic in gameplay_profile.PROFILES.items():
                    archive.writestr(name, profile(magic[4:], CODE))
            source = root / "rules"
            source.write_text("HSPLcom/openggf/level/Other;->**(**)**\n")
            with (patch.object(gameplay_profile, "RULES", source),
                  patch.object(gameplay_profile, "dex_classes", return_value=["com.openggf.level.Pose"]),
                  patch("sys.argv", ["gameplay_profile.py", "check", str(apk), "--samples", str(log)]),
                  patch("sys.stderr") as errors):
                self.assertEqual(1, gameplay_profile.main())
                self.assertIn("level/Pose", str(errors.write.call_args_list))
                source.write_text("HSPLcom/openggf/level/Pose;->other()V\n")
                self.assertEqual(1, gameplay_profile.main())
                source.write_text("HSPLcom/openggf/level/*;->**(**)**\n")
                self.assertEqual(0, gameplay_profile.main())

    def test_the_build_stops_when_the_apk_has_no_profile(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            apk = root / "android/app/build/outputs/apk/releaseMods/app-releaseMods.apk"
            apk.parent.mkdir(parents=True)
            with ZipFile(apk, "w") as archive:
                archive.writestr("classes.dex", CODE[0])
            with (patch.object(build_apk, "ROOT", root), patch.object(build_apk, "OUTPUT", root / "out"),
                  patch.object(build_apk.subprocess, "run"), patch.object(build_apk, "package_engine"),
                  patch.object(build_apk, "bundled_mod_goals", return_value=[]),
                  patch("sys.argv", ["build_apk.py", "--release-mods"])):
                with self.assertRaisesRegex(SystemExit, "baseline.prof is missing"):
                    build_apk.main()


if __name__ == "__main__":
    unittest.main()
