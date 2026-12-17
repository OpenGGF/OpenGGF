"""Synthetic controls for the December CD stage audit. No game or movie data."""

import csv
import importlib.util
import tempfile
import unittest
from pathlib import Path


SPEC = importlib.util.spec_from_file_location(
    "compare_cd_actors", Path(__file__).with_name("compare_cd_actors.py"))
reader = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(reader)


class TestCdActors(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.live = self.root / "live"
        self.native = self.root / "native"
        self.case = "group/stage"
        self.path = self.live / self.case
        self.path.mkdir(parents=True)
        trace = self.native / self.case / "trace"
        trace.mkdir(parents=True)
        self.put("mode", "restore\n", self.live)
        self.put("selection.txt", self.case + "\n", self.live)
        self.put("summary.txt", "stage\n3 2 0 0\n")
        self.events = "CAPTURE\t1\nNEW\t1\t8\tPiece\nVIA\t1\t8\tPiece Block\nTRY\t1\nREQ\t1\t8\tPiece\ttrue\nDONE\t1\n"
        self.put("owners.tsv", self.events)
        # The first native position changes before counter 1 finishes. The ride
        # ends at counter 2, while the player still remembers the old slot.
        self.actor = (1, 123, 4, 5, 6, 65535, 7, 8, 0, 0, 0, 0, 2, 8, 35, 1, 9, 17, 19, 2)
        self.off = (*self.actor[:13], 0, *self.actor[14:])
        with (trace / "physics.csv").open("w", encoding="utf-8", newline="") as stream:
            out = csv.writer(stream)
            out.writerow(["frame", "gameplay_frame_counter", "sidekick_present", *reader.COLUMNS])
            for n, values in enumerate(((1, 122, *self.actor[2:]), self.actor, self.off)):
                out.writerow([n, 1 if n < 2 else 2, 0, *(f"{v:X}" for v in values)])
        self.write_actors()
        self.write_contacts()

    def put(self, name, data, directory=None):
        ((directory or self.path) / name).write_text(data, encoding="utf-8")

    def write_actors(self, span=(0, 1), **changes):
        live = list(self.actor)
        live[14] = 0xFFFF
        for field, value in changes.items():
            live[reader.FIELDS.index(field)] = value
        (self.path / "actors.bin").write_bytes(
            reader.RECORD.pack(*span, *live)
            + reader.RECORD.pack(2, 2, *self.off[:14], 0xFFFF, *self.off[15:]))

    def write_contacts(self, released=False, retained=35):
        (self.path / "contacts.bin").write_bytes(
            reader.CONTACT.pack(35, 35, released) + reader.CONTACT.pack(retained, -1, True))

    def audit(self):
        return reader.audit(self.live, self.native)

    def test_completed_update_uses_last_native_sample_and_live_latch(self):
        result = self.audit()
        self.assertEqual({}, result["differences"])
        for key, expected in dict(updates=2, interrupts=1, riders=1, latch=1, DONE=1).items():
            self.assertEqual(expected, result["counts"][key])

    def test_resume_starts_with_interrupt_and_discard_stops_at_movie_end(self):
        for mode in ("restore", "reuse"):
            self.put("mode", mode, self.live)
            for advance in (0, 1, 5):
                with self.subTest(mode=mode, advance=advance):
                    self.put("advance", str(advance), self.live)
                    length = min(advance, 2)
                    self.put("owners.tsv", self.events.rstrip() + f"\t1\t{length}\n")
                    result = self.audit()
                    self.assertEqual(length, result["counts"]["discarded"])
                    self.assertEqual(advance, result["advance"])
                    self.assertEqual({}, result["differences"])

    def test_rejects_bad_cursor_and_truncated_or_unrequested_advance(self):
        self.put("advance", "2", self.live)
        for suffix in ("", "\t2\t1", "\t1\t1", "\t1\t3"):
            with self.subTest(suffix=suffix), self.assertRaises(ValueError):
                self.put("owners.tsv", self.events.rstrip() + suffix + "\n")
                self.audit()
        self.put("owners.tsv", self.events.split("TRY")[0])
        self.put("mode", "observe", self.live)
        for value in ("123", "-1", "1.0", ""):
            with self.subTest(value=value), self.assertRaisesRegex(ValueError, "invalid advance"):
                self.put("advance", value, self.live)
                self.audit()

    def test_owners_and_restores_refer_to_the_same_dynamic_object(self):
        self.put("advance", "0", self.live)
        complete = self.events.rstrip() + "\t1\t0\n"
        self.put("owners.tsv", complete)
        self.assertEqual(1, self.audit()["counts"]["REQ"])
        for old, replacement in (
            ("VIA\t1\t8", "VIA\t1\t9"),
            ("VIA\t1\t8\tPiece", "VIA\t1\t8\tItem"),
            ("REQ\t1\t8", "REQ\t1\t9"),
            ("REQ\t1\t8\tPiece\ttrue\n", ""),
            ("TRY\t1\n", "TRY\t1\nREQ\t1\t8\tPiece\ttrue\n"),
            ("DONE\t1\t1\t0\n", "DONE\t1\t1\t0\nREQ\t1\t9\tBlock\tfalse\n"),
            ("CAPTURE\t1", "CAPTURE\t1\nCAPTURE\t1"),
        ):
            with self.subTest(replacement=replacement), self.assertRaises(ValueError):
                self.assertIn(old, complete)
                self.put("owners.tsv", complete.replace(old, replacement))
                self.audit()

    def test_serialized_owner_history_includes_periodic_captures(self):
        self.put("owners.tsv", "CAPTURE\t1\nCAPTURE\t53\nCAPTURE\t106\n")
        updates = {n: n + 1 for n in range(1, 108)}
        counts, _ = reader.events(self.path, False, updates, 108, 0)
        self.assertEqual(3, counts["CAPTURE"])
        self.put("owners.tsv", "CAPTURE\t1\nCAPTURE\t53\n")
        with self.assertRaisesRegex(ValueError, "periodic"):
            reader.events(self.path, False, updates, 108, 0)

    def test_released_latch_and_stale_slot_are_distinct(self):
        self.write_contacts(released=True, retained=-1)
        counts = self.audit()["differences"][self.case]["counts"]
        self.assertEqual({"support": 1, "retained_byte": 1}, counts)

    def test_latch_cannot_hide_wrong_active_support_or_one_bit_motion(self):
        self.write_actors(stand_on_obj=37, x_sub=5)
        detail = self.audit()["differences"][self.case]
        self.assertEqual({"motion": 1, "support": 1}, detail["counts"])
        self.assertEqual([1, [("x_sub", 4, 5)]], detail["first"]["motion"])

    def test_slot_and_restore_failures_count_even_when_player_matches(self):
        self.put("owners.tsv", self.events + "SLOT\t2\twrong\nLOST\t1\tPiece\t-\nSHIFT\t1\tBlock\t3\t5\n")
        self.put("summary.txt", "stage\n3 2 0 1\n")
        self.assertEqual({"slots": 1, "LOST": 1, "SHIFT": 1},
                         self.audit()["differences"][self.case]["counts"])

    def test_missing_or_duplicate_selection_and_invalid_movie_paths(self):
        for names in ("", "group/absent", "../stage", self.case + "\n" + self.case):
            with self.subTest(selection=names), self.assertRaises(ValueError):
                self.put("selection.txt", names, self.live)
                self.audit()

    def test_bad_ranges_and_truncated_contacts_are_incomplete(self):
        self.write_actors((1, 1))
        with self.assertRaisesRegex(ValueError, "misaligned"):
            self.audit()
        self.write_actors()
        contacts = self.path / "contacts.bin"
        contacts.write_bytes(contacts.read_bytes()[:-1])
        with self.assertRaises(ValueError):
            self.audit()

    def test_restore_requires_a_complete_trial_but_observing_does_not(self):
        for suffix in ("", "TRY\t1\n", "TRY\t1\nDONE\t2\n"):
            with self.subTest(events=suffix), self.assertRaisesRegex(ValueError, "trials"):
                self.put("owners.tsv", self.events.split("TRY")[0] + suffix)
                self.audit()
        self.put("owners.tsv", self.events.split("TRY")[0])
        self.put("mode", "observe\n", self.live)
        self.assertEqual({}, self.audit()["differences"])


if __name__ == "__main__":
    unittest.main()
