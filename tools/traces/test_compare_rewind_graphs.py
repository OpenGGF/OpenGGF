"""Synthetic controls for the December 2026 rewind inventory audit."""

import csv
import importlib.util
import io
import tempfile
import unittest
from pathlib import Path


SPEC = importlib.util.spec_from_file_location(
    "compare_rewind_graphs", Path(__file__).with_name("compare_rewind_graphs.py"))
reader = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(reader)


class TestRewindInventory(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        (self.root / "wanted.txt").write_text("Child\nOther\nParent\n")
        (self.root / "declarations.tsv").write_text(
            "Child\tTestChild\tabsent\t\nOther\tTestOther\tpresent\tpkg.TestOther\n"
            "Parent\tTestOwner#check\tpresent\tpkg.TestOwner\n")
        self.entries = reader.inventory(self.root)
        self.selection = self.root / "starts.txt"
        self.selection.write_text("s1/first\ns1/other\n")
        (self.root / "restored-1.tsv").write_text(
            "dynamic\tChild\tmatch\tChild\tpkg.TestElsewhere#ride\n"
            "layout\tParent\tmatch\tParent\tpkg.TestOwner#check\n"
            "layout\tOther\tmatch\tOther\tunattributed\n"
            "dynamic\tChild\tlost\t-\tpkg.TestElsewhere#second\n")
        self.first = self.root / "trial-1.tsv"
        self.first.write_text(
            "START\t0\tsrc/test/resources/traces/s1/first\tforce\n"
            "FIRST\t1\tParent\t\nFIRST\t1\tChild\t\nTRY\t1\t-\t2\n"
            "NEW\t1\tParent\t6\tLAYOUT\t6\nLOST\t1\tChild\t7\tDYNAMIC\t-1\nDONE\t1\t-\t2\n")
        self.other = self.root / "trial-2.tsv"
        self.other.write_text("START\t0\ts1/other\tforce\n")

    def read(self):
        return reader.trials(self.root, self.selection, self.entries, "force")

    def test_separate_missing_citations_other_tests_and_lost_actors(self):
        out = io.StringIO()
        results, totals = self.read()
        reader.report(self.entries, *reader.observations(self.root), results, out)
        report = {r["object"]: r for r in csv.DictReader(io.StringIO(out.getvalue()), delimiter="\t")}
        self.assertEqual(1, totals["DONE"])
        self.assertEqual("1", report["Parent"]["cited_caller"])
        self.assertEqual("absent", report["Child"]["class_check"])
        self.assertEqual("pkg.TestElsewhere#ride", report["Child"]["callers"])
        self.assertEqual("lost", report["Child"]["suite_issues"])
        self.assertEqual("1", report["Child"]["LOST"])
        self.assertEqual("0", report["Other"]["cited_caller"])
        self.assertEqual("0", report["Other"]["FIRST"])

    def test_surplus_live_actor_and_saved_retirement_are_distinct(self):
        original = self.first.read_text()
        self.first.write_text(original.replace("DONE\t1\t-\t2", "EXTRA\t1\tOther\t8\nDONE\t1\t-\t3"))
        results, totals = self.read()
        self.assertEqual(1, results["Other"]["EXTRA"])
        self.assertEqual(1, totals["EXTRA"])
        self.first.write_text(original.replace("DONE\t1\t-\t2", "DONE\t1\t-\t1"))
        with self.assertRaisesRegex(ValueError, "Short capture"):
            self.read()
        self.first.write_text(self.first.read_text().replace("LOST\t1\tChild\t7", "OMITTED\t1\tChild\tnull"))
        self.assertEqual(1, self.read()[1]["OMITTED"])

    def test_duplicate_visit_cannot_cover_missing_recording(self):
        self.other.write_text("START\t0\ts1/first\tforce\n")
        with self.assertRaisesRegex(ValueError, "visits"):
            self.read()

    def test_reject_partial_or_mixed_runs(self):
        original = self.first.read_text()
        for replacement in (original.replace("force", "normal"),
                            original.split("DONE")[0],
                            original.replace("TRY\t1\t-\t2", "TRY\t1\t-\t3"),
                            original.replace("LAYOUT\t6", "LAYOUT\t9")):
            with self.subTest(trial=replacement), self.assertRaises(ValueError):
                self.first.write_text(replacement)
                self.read()

    def test_reject_incomplete_inventory(self):
        (self.root / "wanted.txt").write_text("Parent\n")
        with self.assertRaisesRegex(ValueError, "Wanted"):
            reader.inventory(self.root)
        with self.assertRaisesRegex(ValueError, "selection"):
            self.read()
