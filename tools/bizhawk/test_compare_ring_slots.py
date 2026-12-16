"""Negative controls for the December 2026 physical ring comparison."""
import contextlib
import gzip
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parent))
try:
    import compare_ring_slots as audit
    from compare_spill_motion import NORMAL, RING_HEADER
finally:
    sys.path.pop(0)


class TestPhysicalRingComparison(unittest.TestCase):
    def setUp(self):
        scratch = tempfile.TemporaryDirectory()
        self.addCleanup(scratch.cleanup)
        self.root = Path(scratch.name)
        self.segment = "s3k/one"
        self.folder = self.root / self.segment
        self.folder.mkdir(parents=True)
        self.movie = self.folder / "test.bk2"
        self.movie.write_bytes(b"movie identity")
        self.meta = self.folder / "metadata.json"
        self.meta.write_text(json.dumps(dict(game="s3k", trace_schema=5, bk2_frame_offset=1,
                                             trace_frame_count=3)))
        with gzip.open(self.folder / "physics.csv.gz", "wt") as out:
            out.write("frame,vblank_counter,gameplay_frame_counter,rings\n0,A,9,0\n1,B,9,0\n2,C,A,1\n")
        self.log = self.root / "log"
        self.rings = self.root / "rings.csv.gz"
        self.source = ("0,9,8,2,,,,,,,,,,\n"
                       f"1,10,9,0,20,44,55,1,-30,256,512,2,132,{NORMAL}\n"
                       f"2,11,9,0,20,45,55,1,-20,512,0,2,132,{NORMAL}\n"
                       f"3,12,10,1,20,45,55,1,-20,512,0,4,132,{NORMAL}\n")
        self.write_capture(self.source)
        self.sample = self.root / "s3k--one~1.csv"
        self.rows = (",".join(audit.HEADER) + "\n0,,,,,,,,,\n0,20,44,55,1,-30,256,512,89,moving\n"
                     "1,,,,,,,,,\n1,20,45,55,1,-20,512,0,89,moving\n"
                     "2,,,,,,,,,\n2,20,45,55,0,0,0,0,89,spark\n3,,,,,,,,,\n")
        self.sample.write_text(self.rows)

    def write_capture(self, rows):
        with gzip.open(self.rings, "wt") as out:
            out.write(RING_HEADER + "\n" + rows)
        self.log.write_text(f"s3k ROM SHA1 {audit.ROM_SHA1['s3k']} BK2 SHA256 {audit.sha256(self.movie)} inputs 4\n"
                            f"Rings SHA256 {audit.sha256(self.rings)}\nCompleted 4 inputs, last mode 0x0C\n")

    def compare(self, expected):
        args = ["compare", self.log, self.rings, self.movie, self.root, self.segment, "--root", self.root]
        out, err = io.StringIO(), io.StringIO()
        with patch.object(sys, "argv", list(map(str, args))), contextlib.redirect_stdout(out), \
                contextlib.redirect_stderr(err):
            self.assertEqual(expected, audit.main(), err.getvalue() or out.getvalue())
        return json.loads(out.getvalue()) if expected != 2 else err.getvalue()

    def test_interrupt_cannot_disappear_behind_a_completed_step(self):
        result = self.compare(0)
        self.assertEqual((3, 2, 1), (result["physical"]["rows"], result["completed"]["rows"],
                                     result["empty_boundary_callbacks"]))
        self.sample.write_text(self.rows.replace("-30,256", "-30,257"))
        result = self.compare(1)
        self.assertEqual([0, 1, 20], result["first"]["physical"]["motion"][:3])
        self.assertNotIn("different_rows", result["completed"])

    def test_unchanged_table_can_match_the_next_interrupt_but_still_fails(self):
        shifted = self.rows.replace("0,20,44,55,1,-30,256,512", "0,20,45,55,1,-20,512,0")
        self.sample.write_text(shifted)
        result = self.compare(1)
        self.assertEqual(1, result["interrupted"]["matches_next_interrupt"])
        self.assertEqual(1, result["physical"]["different_rows"])
        self.assertNotIn("different_rows", result["completed"])
        for change in (shifted.replace("89,moving", "90,moving", 1),
                       shifted.replace("1,20,45", "1,20,46")):
            self.sample.write_text(change)
            self.assertNotIn("matches_next_interrupt", self.compare(1)["interrupted"])
        self.sample.write_text(shifted)
        for original in ("1,10,9,0,", "2,11,9,0,"):
            self.write_capture(self.source.replace(original, original[:-2] + "1,"))
            self.assertNotIn("matches_next_interrupt", self.compare(1)["interrupted"])

    def test_missing_clock_slot_owner_or_stationary_position_fails(self):
        for before, after, kind in [("1,20,45", "1,21,45", "missing_moving"),
                                    ("89,spark", "89,pending", "state"),
                                    ("2,20,45", "2,20,46", "stationary_position")]:
            with self.subTest(kind=kind):
                self.sample.write_text(self.rows.replace(before, after))
                self.assertIn(kind, self.compare(1)["first"]["completed"])
        self.sample.write_text(self.rows)
        self.write_capture(self.source.replace("3,12,10,1,", "3,12,10,0,"))
        self.assertIn("capture_clock_or_count", self.compare(1)["first"]["completed"])

    def test_arm_frame_is_part_of_the_aiz_state_stream(self):
        data = json.loads(self.meta.read_text())
        data.update(trace_profile="aiz_end_to_end")
        self.meta.write_text(json.dumps(data))
        self.write_capture("\n".join(str(i) + row[1:] for i, row in enumerate(
            self.source.splitlines()[1:] + ["3,13,11,1,,,,,,,,,,"])) + "\n")
        self.assertEqual(0, self.compare(0)["first_input"])
        data.update(bk2_frame_offset=0)
        self.meta.write_text(json.dumps(data))
        self.compare(2)

    def test_repeated_prefix_must_agree_and_one_visit_must_finish(self):
        second = self.root / "s3k--one~2.csv"
        prefix = self.rows.split("1,,,,")[0]
        second.write_text(self.rows.splitlines()[0] + "\n")
        self.assertEqual(1, self.compare(0)["visits_without_callbacks"])
        second.write_text(prefix)
        self.assertEqual(2, self.compare(0)["visits"])
        second.write_text(prefix.replace(",44,", ",46,"))
        self.assertIn("repeated playback differs", self.compare(2))
        self.sample.write_text(prefix)
        second.write_text(prefix)
        self.assertIn("observed 1 of 3", self.compare(2))

    def test_malformed_and_duplicate_observations_are_invalid_evidence(self):
        ring = self.rows.splitlines()[2] + "\n"
        for rows in (self.rows.replace(ring, ring * 2), self.rows + "4,,,,,,,,,\n",
                     self.rows + ring.replace("0,20", "3,20"), self.rows.replace("1,,,,,,,,,\n", ""),
                     self.rows.replace("1,20,45", "1,110,45"), self.rows.splitlines()[0] + "\n"):
            with self.subTest(rows=rows):
                self.sample.write_text(rows)
                self.compare(2)
        self.sample.write_text(self.rows)
        self.write_capture(self.source.replace("0,9,8,2,,,,,,,,,,\n", "0,9,8,2,,,,,,,,,,\n" * 2))
        self.compare(2)
        self.write_capture(self.source + self.source.splitlines()[-1] + "\n")
        self.compare(2)

    def test_identity_and_completeness_are_mandatory(self):
        self.movie.write_bytes(b"unrelated")
        self.compare(2)
        self.movie.write_bytes(b"movie identity")
        self.rings.write_bytes(b"substituted")
        self.compare(2)
        self.write_capture(self.source)
        self.log.write_text(self.log.read_text().replace("Completed", "Measured prefix of"))
        self.compare(2)
        self.write_capture(self.source)
        self.log.write_text(self.log.read_text().replace(audit.ROM_SHA1["s3k"], "0" * 40))
        self.compare(2)
