"""ROM-free controls for the local headless comparison in #1333."""
import csv
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import benchmark
import private_benchmark


class BenchmarkChecks(unittest.TestCase):
    def test_private_image_requires_local_opt_in_and_exact_revision(self):
        with tempfile.TemporaryDirectory() as folder:
            image = Path(folder) / "input.bin"
            with patch.dict(os.environ, {"GITHUB_ACTIONS": "true"}):
                with self.assertRaisesRegex(ValueError, "outside CI"):
                    private_benchmark.private_image(image)  # Must stop before opening the path.
            with image.open("wb") as stream:
                stream.truncate(0x100000)
            with patch.dict(os.environ, {"GITHUB_ACTIONS": "", "CI": ""}):
                with self.assertRaisesRegex(ValueError, "REV01"):
                    private_benchmark.private_image(image)

    def test_synthetic_control_fails_on_accepted_or_inaccessible_media(self):
        for status in (0, 1, 3, 4, 6):
            with self.subTest(status=status), self.assertRaisesRegex(RuntimeError, "wrong-revision"):
                private_benchmark.reject_synthetic(lambda path, rewind: (None, status))

    def test_container_report_must_match_case_heap_and_completion(self):
        with tempfile.TemporaryDirectory() as temp:
            folder = Path(temp)
            row = ["LEVEL", *["0"] * (len(benchmark.FIELDS) - 1)]
            with (folder / "s2-off-false.csv").open("w", newline="") as stream:
                writer = csv.writer(stream)
                writer.writerows([benchmark.FIELDS, row])
            report = ("HEADLESS bootNs=10 s2-off-false frames=1 persistence=pass pcmPackets=0 "
                      "nonzeroSamples=0 limitBytes=201326592 medianMs=1 p99Ms=1 peakBytes=1024 "
                      "rewind=off mostHistory=0")

            def read(result):
                return benchmark.read_result(folder, "simulator", "s2", False, 1, 192, result.split())

            rows, sample = read(report)
            self.assertEqual([row], rows)
            self.assertNotIn("rssMiB", sample)  # simctl is a separate process.
            for old, new in (("s2-off-false", "s2-off-true"), ("frames=1", "frames=0"),
                             ("pass", "failed"), ("201326592", "536870912"), ("pcmPackets=0", "pcmPackets=1")):
                with self.subTest(change=new), self.assertRaises((ValueError, RuntimeError)):
                    read(report.replace(old, new))

    def test_first_different_field_uses_one_based_frame(self):
        row = ["LEVEL", *["0"] * (len(benchmark.FIELDS) - 1)]
        changed = list(row)
        changed[benchmark.FIELDS.index("rng")] = "57"
        with self.assertRaisesRegex(ValueError, "s1 diverged at frame 2: rng 0 -> 57"):
            benchmark.compare([row, row, row], [row, changed, changed], "s1")

    def test_incomplete_runs_cannot_match(self):
        with tempfile.TemporaryDirectory() as output:
            path = Path(output) / "states.csv"
            with path.open("w", newline="") as stream:
                writer = csv.writer(stream)
                writer.writerow(benchmark.FIELDS)
                writer.writerow(["LEVEL", *["0"] * (len(benchmark.FIELDS) - 1)])
            with self.assertRaisesRegex(ValueError, "Expected 2 complete rows"):
                benchmark.read_rows(path, 2)
            with path.open("a") as stream:
                stream.write("LEVEL,0,0\n")
            with self.assertRaisesRegex(ValueError, "complete rows"):
                benchmark.read_rows(path, 2)

    def test_long_run_exception_cannot_hide_a_failed_restore(self):
        sample = dict(game="s1", frames=3600, rewind=True, restore="no-controller", history=609)
        benchmark.check_rewind(sample, "GHZ1")
        for change in (dict(game="s2"), dict(frames=120), dict(restore="failed-from-clock-99"),
                       dict(history=0), dict(restore="restored-row-3598-retained-600"),
                       dict(restore="restored-row-3596-retained-0"),
                       dict(restore="restored-row-3596-retained-640")):
            with self.subTest(change=change), self.assertRaises(ValueError):
                benchmark.check_rewind({**sample, **change}, "control")
