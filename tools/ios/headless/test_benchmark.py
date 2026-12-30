"""ROM-free controls for the local headless comparison in #1333."""
import csv
import tempfile
import unittest
from pathlib import Path

import benchmark


class BenchmarkChecks(unittest.TestCase):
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
