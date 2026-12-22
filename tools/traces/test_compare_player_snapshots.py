"""Controls for the December 2026 live player comparison. No ROMs or recorded data."""

import gzip
import hashlib
import importlib.util
import struct
import sys
import tempfile
import unittest
from collections import Counter
from pathlib import Path
from unittest.mock import patch


SPEC = importlib.util.spec_from_file_location(
    "compare_player_snapshots", Path(__file__).with_name("compare_player_snapshots.py"))
audit = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(audit)
SUPPORT = importlib.util.spec_from_file_location(
    "player_support_positions", Path(__file__).with_name("player_support_positions.py"))
supports = importlib.util.module_from_spec(SUPPORT)
RANDOM = importlib.util.spec_from_file_location(
    "s3k_random_samples", Path(__file__).with_name("s3k_random_samples.py"))
randoms = importlib.util.module_from_spec(RANDOM)
with patch.dict(sys.modules, {"compare_player_snapshots": audit}):
    SUPPORT.loader.exec_module(supports)
    RANDOM.loader.exec_module(randoms)

LEAD = (1, 11, 12, 13, 14, 65535, 16, 17, 128, 0, 1, 2, 2, 6, 7, 8, 9)
PARTNER = (1, 21, 22, 23, 24, 25, 26, 27, 28, 1, 0, 0, 4, 3, 8, 0, 1)
ABSENT = (0,) * 17


def row(n, lead=LEAD, partner=PARTNER, live_lead=None, live_partner=None):
    return struct.pack(">I68H", n, *lead, *(live_lead or lead), *partner, *(live_partner or partner))


class SnapshotTest(unittest.TestCase):
    def setUp(self):
        workspace = tempfile.TemporaryDirectory()
        self.addCleanup(workspace.cleanup)
        root = Path(workspace.name)
        self.data = root / "visits"
        self.traces = root / "traces"
        self.file = self.fixture("s3k/act")

    def fixture(self, name):
        (self.traces / name).mkdir(parents=True)
        (self.traces / name / "metadata.json").write_text("{}")
        (self.data / name).mkdir(parents=True)
        return self.data / name / "first.bin"

    def test_slot_history_keeps_airborne_and_synthetic_values_and_breaks_on_gaps(self):
        zero = (*LEAD[:14], 0, *LEAD[15:])
        live_ride = (*LEAD[:13], 8, 19, *LEAD[15:])
        self.file.write_bytes(row(2, zero, ABSENT) + row(3, zero, ABSENT)
                              + row(5, zero, ABSENT) + row(6, zero, PARTNER, live_ride))
        absent = audit.ABSENT_SLOT
        self.file.with_suffix(".bin.slots").write_bytes(
            b"".join(audit.SLOTS.pack(f, p, q) for f, p, q in
                     [(2, 10, absent), (3, 10, absent), (5, 10, absent), (6, -1, -2)]))
        stats = Counter()
        self.assertEqual(list(supports.slot_history(self.data, stats)), [
            ("s3k/act", 1, 2, 3, 0, 10, 0, 0, 0),
            ("s3k/act", 1, 5, 5, 0, 10, 0, 0, 0),
            ("s3k/act", 1, 6, 6, 0, -1, 19, 0, 1),
            ("s3k/act", 2, 6, 6, 8, -2, 8, 0, 0)])
        self.assertEqual(stats, {"paired": 5, "recorded_zero_live_positive": 3})

    def test_slot_history_checks_each_visit_before_deduplicating(self):
        self.file.write_bytes(row(7))
        second = self.file.with_name("again.bin")
        second.write_bytes(row(7))
        sample = audit.SLOTS.pack(7, 5, 8)
        self.file.with_suffix(".bin.slots").write_bytes(sample)
        with self.assertRaisesRegex(ValueError, "missing slot"):
            list(supports.slot_history(self.data, Counter()))
        for data, reason in [(sample[:-1], "length"), (sample * 2, "length"),
                             (audit.SLOTS.pack(8, 5, 8), "row differs"),
                             (audit.SLOTS.pack(7, -32768, 8), "presence"),
                             (audit.SLOTS.pack(7, 4, 8), "conflicting slot")]:
            second.with_suffix(".bin.slots").write_bytes(data)
            with self.assertRaisesRegex(ValueError, reason):
                list(supports.slot_history(self.data, Counter()))
        second.with_suffix(".bin.slots").write_bytes(sample)
        self.assertEqual(len(list(supports.slot_history(self.data, Counter()))), 2)

    def test_random_steps_skip_holes_and_missing_live_generators(self):
        self.assertEqual(randoms.distance(0xABCD0000, 0x8010B493), 1)
        self.assertEqual(randoms.distance(0, 0x8010B493), 1)
        self.assertIsNone(randoms.distance(0x8010B493, 0))
        observed = {0: (0, {}), 1: (0, {}), 3: (41, {}), 4: (-1, {}), 5: (0, {})}
        result = randoms.compare_seeds({0: 0, 1: 0x8010B493, 2: 41, 3: 41, 4: 42, 5: 0}, observed)
        self.assertEqual(result["adjacent_steps"], {"1/0": 1})
        self.assertEqual(result["paired"], 4)
        self.assertEqual(result["unavailable"], 1)
        self.assertEqual(result["step_difference_examples"], [[1, 1, 0]])

    def test_seed_spans_require_neighbours_and_never_bridge_a_missing_sample(self):
        expected = dict.fromkeys(range(13), 0)
        observed = {f: (int(f in {0, 2, 4, 5, 7, 9, 10, 12}), {})
                    for f in expected if f != 6}
        observed[8] = (-1, {})
        result = randoms.compare_seeds(expected, observed)
        self.assertEqual(result["different"], 8)
        # Only row 2 has matching samples on both sides. Rows 5, 7
        # and 12 have no observation on which to claim recovery.
        self.assertEqual(result["spans"], dict(count=6, isolated=1, next_row_agrees=3,
                                               longest=[[4, 5], [9, 10], [0, 0], [2, 2], [7, 7]]))
        self.assertEqual(randoms.compare_seeds({}, {})["spans"]["longest"], [])

    def test_random_reader_pairs_subtype_and_coordinates_separately_from_slots(self):
        self.file.write_bytes(row(8))
        self.file.with_name("first.bin.rng").write_bytes(randoms.SEED.pack(8, 0xFFFFFFFF))
        self.file.with_name("first.bin.capsule.tsv").write_text(
            "8\t5\tCapsuleAnimal\t4\t-1\t12\n8\t6\tCapsuleAnimal\t2\t9\t10\n")
        aux = self.traces / "s3k/act/aux_state.jsonl.gz"
        with gzip.open(aux, "wt") as out:
            out.write('{"frame":8,"event":"air_countdown_state","owner":"p1","rng_seed":"0xFFFFFFFF"}\n')
            for slot, subtype, x, y in [(4, 0, 9, 10), (5, 4, 65535, 12), (7, 2, 9, 10), (8, 4, 65535, 12)]:
                out.write('{"frame":8,"event":"object_state","object_code":"0x000868B6",'
                          f'"slot":{slot},"subtype":"{subtype}","x":"{x}","y":"{y}"}}\n')
        report, = randoms.report(self.data, self.traces)
        self.assertEqual(report["random"]["different"], 0)
        self.assertEqual(report["animals"]["phases"]["orbit"],
                         {"same_slot": 1, "different_slot": 1, "no_match": 2})
        self.assertEqual(report["animals"]["counts"]["unpaired_live_on_native_rows"], 0)

    def test_random_callers_need_a_complete_chain_inside_one_visit(self):
        a = randoms.next_seed(0)
        b = randoms.next_seed(a)
        encounter = {4: 0, 5: b, 6: b, 7: a, 9: 0}
        self.file.write_bytes(b"".join(row(i) for i in encounter))
        self.file.with_suffix(".bin.rng").write_bytes(
            b"".join(randoms.SEED.pack(i, seed) for i, seed in encounter.items()))
        self.file.with_suffix(".bin.capsule.tsv").write_text("")
        log = self.file.with_suffix(".bin.draws.tsv")
        # Two draws and then none. A load to an earlier value cannot be
        # explained by a call on the other generator. Row 8 is absent.
        log.write_text(f"5\tgame\t0\t{a}\tA.spawn\n5\tgame\t{a}\t{b}\tB.step\n"
                       f"7\tother\t0\t{a}\tC.probe\n")
        aux = self.traces / "s3k/act/aux_state.jsonl.gz"
        with gzip.open(aux, "wt") as out:
            for i, seed in {4: 0, 5: a, 6: b, 7: b, 9: 0}.items():
                out.write(f'{{"frame":{i},"event":"air_countdown_state","owner":"p1","rng_seed":"{seed}"}}\n')
        report, = randoms.report(self.data, self.traces, draws=True)
        checked = report["draws"]
        self.assertEqual((checked["verified"], checked["interrupted"]), (2, 1))
        self.assertEqual([(d["row"], d["callers"]) for d in checked["differences"]],
                         [(5, ["A.spawn", "B.step"]), (6, []), (7, None)])
        # Same end, same number of valid calls, wrong starting seed.
        # Both low-word-zero states reseed to the same value.
        log.write_text(f"5\tgame\t65536\t{a}\tA.spawn\n5\tgame\t{a}\t{b}\tB.step\n")
        report, = randoms.report(self.data, self.traces, draws=True)
        self.assertIsNone(report["draws"]["differences"][0]["callers"])

    def test_random_draw_reader_rejects_a_bad_step_and_an_unobserved_row(self):
        self.file.write_bytes(row(4))
        self.file.with_suffix(".bin.rng").write_bytes(randoms.SEED.pack(4, 0))
        for data in ("4\tgame\t1\t1\tA.spawn\n", f"3\tgame\t0\t{randoms.next_seed(0)}\tB.step\n"):
            self.file.with_suffix(".bin.draws.tsv").write_text(data)
            with self.assertRaisesRegex(ValueError, "Invalid draw"):
                randoms.draw_intervals(self.file.parent, {}, {})

    def test_random_visits_reject_truncation_wrong_indices_and_disagreeing_repeats(self):
        for name in ("first", "second"):
            (self.file.parent / (name + ".bin")).write_bytes(row(8))
            (self.file.parent / (name + ".bin.rng")).write_bytes(randoms.SEED.pack(8, 20))
            (self.file.parent / (name + ".bin.capsule.tsv")).write_text("")
        self.assertEqual(randoms.visits(self.file.parent), {8: (20, {})})
        for data in (b"", randoms.SEED.pack(7, 20), randoms.SEED.pack(8, 21)):
            self.file.with_name("second.bin.rng").write_bytes(data)
            with self.assertRaises(ValueError):
                randoms.visits(self.file.parent)

    def test_start_list_excludes_special_stages_and_s1_presentation_bridges(self):
        root = "s1/runs/route/"
        self.fixture(root + "act")
        self.fixture(root + "bridge")
        (self.traces / root / "run_manifest.json").write_text(
            '{"segments": [{"dir": "act"}, {"dir": "bridge"}], '
            '"transitions": [{"to_segment": 1, "entry_kind": "stage_exit"}]}')
        self.fixture("s3k/runs/route/special")
        (self.traces / "s3k/runs/route/special/metadata.json").write_text(
            '{"trace_profile":"s3k_special_stage"}')
        self.fixture("s3k/runs/route/bonus")
        (self.traces / "s3k/runs/route/bonus/metadata.json").write_text(
            '{"trace_profile":"s3k_bonus_stage"}')
        self.fixture("scd/runs/route/stage")
        self.assertEqual(list(audit.independent_starts(self.traces)),
                         ["s1/runs/route/act", "s3k/runs/route/bonus"])

    def test_native_encoding_and_unique_keys(self):
        self.file.write_bytes(row(9))
        self.file.with_name("prefix.bin").write_bytes(row(9))
        canonical = (b"s3k/act\0" + struct.pack(">I", 2)
                     + struct.pack(">IB10H", 9, 0, 11, 13, 12, 14, 65535, 16, 17, 128, 0, 1)
                     + struct.pack(">IB10H", 9, 1, 21, 23, 22, 24, 25, 26, 27, 28, 1, 0))
        digest = hashlib.sha256(canonical).hexdigest()
        counts, reference, engine = audit.compare(self.data, self.traces, expected_digest=digest)
        self.assertEqual((reference, engine), (digest, digest))
        self.assertEqual((counts["lead"], counts["partner"]), (1, 1))
        self.file.write_bytes(row(10))
        with self.assertRaisesRegex(ValueError, "digest"):
            audit.compare(self.data, self.traces, expected_digest=digest)

    def test_one_bit_change_and_missing_actor(self):
        for argument, state in (("live_lead", LEAD), ("live_partner", PARTNER)):
            for word in (*range(11), 12, 13, 15, 16):
                with self.subTest(actor=argument, word=word):
                    changed = list(state)
                    changed[word] ^= 1
                    self.file.write_bytes(row(3, **{argument: changed}))
                    with self.assertRaisesRegex(ValueError, "row 3"):
                        audit.compare(self.data, self.traces)

    def test_derived_label_and_cached_collision_mode_have_different_meanings(self):
        cached = list(LEAD)
        cached[11] = 0
        self.file.write_bytes(row(1, live_lead=cached))
        self.assertEqual(audit.compare(self.data, self.traces)[0]["different_cached_mode"], 1)
        self.file.write_bytes(row(1, lead=cached))
        with self.assertRaisesRegex(ValueError, "recorded ground mode"):
            audit.compare(self.data, self.traces)

    def test_repeat_disagrees_even_when_both_sides_changed(self):
        self.file.write_bytes(row(1))
        self.file.with_name("again.bin").write_bytes(row(1, lead=PARTNER))
        with self.assertRaisesRegex(ValueError, "Conflicting"):
            audit.compare(self.data, self.traces)

    def test_empty_slots_must_be_accounted_for(self):
        self.file.write_bytes(row(1))
        s1 = self.fixture("s1/act")
        s1.write_bytes(row(4, partner=ABSENT, live_lead=ABSENT))
        with self.assertRaisesRegex(ValueError, "Empty S1 lead"):
            audit.compare(self.data, self.traces)
        counts, _, _ = audit.compare(self.data, self.traces, empty_leads=1)
        self.assertEqual((counts["lead"], counts["empty_s1_leads"]), (1, 1))

    def test_supports_use_the_riders_slot_on_each_side_at_the_same_row(self):
        lead, partner = list(LEAD), list(PARTNER)
        lead[13] |= 8
        partner[13] |= 8
        live = list(lead)
        live[14] = 12
        self.file.write_bytes(row(6, lead, partner, live))
        slots = self.data.parent / "reports"
        slots.mkdir()
        (slots / "slot-occupancy-a.txt").write_text(
            "# probe\n# source: file:///root/src/test/resources/traces/s3k/act/ game=s3k\n"
            "f6 (2 slots): ...\n    rom: 7=0x00000019 8=0x00000020\n"
            "    eng: 7=0x03(Other @3,4 spawn=3,4) 8=0x01(Pole @3,4 spawn=3,4)"
            " 12=0x01(Lift @3,7 spawn=3,2)\n")
        with gzip.open(self.traces / "s3k/act/aux_state.jsonl.gz", "wt") as stream:
            stream.write('{"frame":6,"event":"object_near","slot":7,"type":"0x19","x":"0x03","y":"0x09"}\n')
            stream.write('{"frame":5,"event":"object_near","slot":8,"type":"0x20","x":"0x03","y":"0x04"}\n')
        counts = Counter()
        self.assertEqual(list(supports.paired(self.data, self.traces, slots, counts)),
                         [("s3k/act", 6, 1, 7, 12, "0x19", "Lift", 3, 9, 3, 7, -1, 3, 7,
                           3, 7, "parent", "unobserved")])
        self.assertEqual(counts["supported"], 2)
        self.assertEqual(counts["different_position"], 1)
        self.assertEqual(counts["same_position"], 0)

    def test_interaction_follows_slot_reuse_separately_from_the_ride(self):
        lead, partner = list(LEAD), list(PARTNER)
        lead[13] |= 8
        partner[13] |= 8
        live = list(partner)
        live[14] = 65535
        self.file.write_bytes(row(5, lead, partner, live_partner=live))
        path = self.file.with_name("first.bin.interactions.tsv")
        data = ("5\t1\t7\t7\tLog\tLog\tBlock\t11\t12\tfalse\tfalse\ttrue\tfalse\n"
                "5\t2\t-1\t18\t-\tBar\tBar\t8\t9\tfalse\ttrue\tfalse\ttrue\n")
        path.write_text(data * 2)
        with gzip.open(self.traces / "s3k/act/aux_state.jsonl.gz", "wt") as stream:
            stream.write('{"frame":5,"event":"object_state","slot":7,"type":"0x74","x":11,"y":12}\n')
            stream.write('{"frame":5,"event":"object_state","slot":8,"type":"0x43","x":8,"y":9}\n')
        counts = Counter()
        first, second = supports.interactions(self.data, self.traces, counts)
        self.assertEqual(len(first), len(supports.INTERACTION_COLUMNS))
        self.assertEqual(first[6:9], ("Log", "Log", "Block"))
        self.assertEqual(second[3:6], (8, "-1", "18"))
        self.assertEqual(counts, {"standing": 2, "no_ride_slot": 1, "same_origin": 2})
        for changed, reason in [(data.splitlines(True)[0], "missing interaction"),
                                (data.replace("\t-1", "\t3"), "disagrees with actor"),
                                (data + data.replace("Block", "Log"), "conflicting interaction")]:
            path.write_text(changed)
            with self.assertRaisesRegex(ValueError, reason):
                list(supports.interactions(self.data, self.traces, Counter()))

    def test_support_captures_keep_the_actual_piece_and_reject_missing_or_wrong_slots(self):
        self.file.touch()
        path = self.file.with_name("first.bin.supports.tsv")
        rides = {(10, 2): (33, 16)}
        value = "10\t2\t16\tDeck\t24\t36\t1\t24\t44\n"
        path.write_text(value * 2)
        self.assertEqual(supports.captured_supports(self.file.parent, rides),
                         {(10, 2): ("Deck", 24, 44, 1, 24, 36)})
        for sample, why in (("", "missing"), (value.replace("16", "17"), "inconsistent"),
                            (value + value.replace("44", "45"), "conflicting")):
            path.write_text(sample)
            with self.assertRaisesRegex(ValueError, why):
                supports.captured_supports(self.file.parent, rides)

    def test_solid_offset_is_independent_of_the_original_position_and_the_slot(self):
        self.file.touch()
        path = self.file.with_name("first.bin.supports.tsv")
        rides = {(12, 1): (25, 26)}
        row = "12\t1\t26\tSpring\t70\t80\t-1\t70\t80\t60\t90\tsolid\treused:Block\n"
        path.write_text(row)
        points = {}
        raw = supports.captured_supports(self.file.parent, rides, points)
        self.assertEqual(raw[12, 1], ("Spring", 70, 80, -1, 70, 80))
        self.assertEqual(points[12, 1], (60, 90, "solid", "reused:Block"))
        for number, why in ((9, "conflicting"), (10, "conflicting"), (12, "conflicting")):
            fields = row.rstrip().split("\t")
            fields[number] = "1"
            path.write_text(row + "\t".join(fields) + "\n")
            with self.assertRaisesRegex(ValueError, why):
                supports.captured_supports(self.file.parent, rides)
        path.write_text(row.rsplit("\t", 1)[0])
        with self.assertRaisesRegex(ValueError, "malformed"):
            supports.captured_supports(self.file.parent, rides)

    def test_support_report_rejects_an_ambiguous_owner_and_lost_contact(self):
        report = self.data / "a.txt"
        report.write_text("f16 (1 slots): ...\n    eng: 9=0x21(A @1,2 spawn=1,2)\n")
        other = self.data / "b.txt"
        other.write_text("f16 (1 slots): ...\n    eng: 9=0x21(B @1,2 spawn=1,2)\n")
        with self.assertRaisesRegex(ValueError, "conflicting owner"):
            supports.live_owners((report, other), {(16, 1): (9, 9)})
        mismatched = list(LEAD)
        mismatched[13] ^= 8
        self.file.write_bytes(row(1, live_lead=mismatched))
        with self.assertRaisesRegex(ValueError, "support bit"):
            supports.supported(self.file.parent, Counter())

    def test_actor_csv_separates_reader_changes_from_live_changes_and_missing_updates(self):
        path = self.traces / "s3k/act/physics.csv.gz"
        header = ["frame", "gameplay_frame_counter"]
        header += [f"{actor}_{field}" for actor in ("player", "sidekick")
                   for field in audit.ACTOR_COLUMNS]

        def entry(frame, tick, partner):
            return ",".join(f"{number:X}" for number in (frame, tick, *LEAD, *partner)) + "\n"

        with gzip.open(path, "wt") as stream:
            stream.write(",".join(header) + "\n")
            stream.write(entry(0, 4, PARTNER))
            stream.write(entry(1, 4, PARTNER))
            stream.write(entry(2, 5, ABSENT))
            stream.write(entry(3, 6, ABSENT))
        ref = (*LEAD[:2], LEAD[2] + 1, *LEAD[3:])
        live = (*PARTNER[:-1], 3)
        self.file.write_bytes(row(0, lead=ref, live_lead=LEAD, live_partner=live)
                              + row(3, partner=ABSENT, live_partner=PARTNER))
        [(name, data)] = audit.actor_report(self.data, self.traces)
        self.assertEqual(name, "s3k/act")
        self.assertEqual(data["counts"]["observed"], 2)
        self.assertEqual(data["counts"]["unobserved_player"], 2)
        self.assertEqual(data["counts"]["unobserved_sidekick"], 1)
        self.assertEqual(data["counts"]["new_counter"], 1)
        self.assertEqual(data["counts"]["held_counter"], 1)
        self.assertEqual(data["counts"]["player_matches_previous"], 2)
        self.assertEqual(data["counts"]["sidekick_matches_previous"], 1)
        self.assertEqual(data["first_unmatched_gap"], {})
        self.assertEqual(data["differences"], {
            "reader_player_x_sub": 1, "engine_sidekick_mapping_frame": 1, "engine_sidekick_present": 1})
        self.assertEqual(data["first"]["reader_player_x_sub"], [0, 12, 13])
        self.file.write_bytes(row(0, live_lead=ref, live_partner=ABSENT) + row(3, partner=ABSENT))
        [(name, changed)] = audit.actor_report(self.data, self.traces)
        self.assertEqual(changed["counts"]["player_matches_next"], 2)
        self.assertEqual(changed["counts"]["sidekick_matches_neither"], 1)
        self.assertEqual(changed["first_unmatched_gap"], {"sidekick": 1})
        self.file.write_bytes(row(4))
        with self.assertRaisesRegex(ValueError, "out-of-range"):
            list(audit.actor_report(self.data, self.traces))

    def cd_stage(self, lead=LEAD):
        name = "scd/level"
        visits = self.fixture(name)
        place = self.traces / name
        (place / "metadata.json").write_text('{"trace_profile":"scd_stage","trace_frame_count":3}')
        with gzip.open(place / "physics.csv.gz", "wt") as stream:
            fields = ",".join("player_" + field for field in audit.ACTOR_COLUMNS)
            stream.write(f"frame,gameplay_frame_counter,sidekick_present,{fields}\n")
            for index, counter in enumerate((0xffff, 0xffff, 0)):
                state = list(lead)
                if index == 0:
                    state[1] += 1
                stream.write(",".join(f"{value:x}" for value in (index, counter, 0, *state)) + "\n")
        self.cd_slots(visits, ((1, lead[14]), (2, lead[14])))
        return visits

    def cd_slots(self, path, samples):
        path.with_suffix(".bin.slots").write_bytes(b"".join(
            audit.SLOTS.pack(frame, slot, audit.ABSENT_SLOT) for frame, slot in samples))

    def test_cd_checks_the_stored_byte_after_the_platform_retires(self):
        visit = self.cd_stage()
        released = (*LEAD[:14], 0xffff, *LEAD[15:])
        visit.write_bytes(row(1, LEAD, ABSENT, released) + row(2, partner=ABSENT))
        totals, _ = audit.compare_cd(self.data, self.traces)
        self.assertEqual(totals["retained_without_ride"], 1)
        for bad in (-2, -1, 0, 99):
            self.cd_slots(visit, ((1, bad), (2, LEAD[14])))
            with self.assertRaisesRegex(ValueError, "interaction slot differs"):
                audit.compare_cd(self.data, self.traces)
        visit.with_suffix(".bin.slots").unlink()
        with self.assertRaisesRegex(ValueError, "missing slot file"):
            audit.compare_cd(self.data, self.traces)

    def test_cd_requires_both_active_contacts(self):
        standing = (*LEAD[:13], 8, *LEAD[14:])
        visit = self.cd_stage(standing)
        second = row(2, standing, ABSENT)
        for bad in (0xffff, 0, 91):
            ride = (*standing[:14], bad, *standing[15:])
            visit.write_bytes(row(1, standing, ABSENT, ride) + second)
            with self.assertRaisesRegex(ValueError, "live stand_on_obj differs"):
                audit.compare_cd(self.data, self.traces)
        visit.write_bytes(row(1, standing, ABSENT) + second)
        self.cd_slots(visit, ((1, 92), (2, standing[14])))
        with self.assertRaisesRegex(ValueError, "interaction slot differs"):
            audit.compare_cd(self.data, self.traces)

    def test_cd_cleared_byte_is_distinct_from_a_synthetic_surface(self):
        clear = (*LEAD[:14], 0, *LEAD[15:])
        visit = self.cd_stage(clear)
        absent = (*LEAD[:14], 0xffff, *LEAD[15:])
        visit.write_bytes(row(1, clear, ABSENT, absent) + row(2, clear, ABSENT, absent))
        self.cd_slots(visit, ((1, -1), (2, 0)))
        totals, _ = audit.compare_cd(self.data, self.traces)
        self.assertEqual(totals["retained_without_ride"], 0)
        self.cd_slots(visit, ((1, -2), (2, 0)))
        with self.assertRaisesRegex(ValueError, "interaction slot differs"):
            audit.compare_cd(self.data, self.traces)

    def test_cd_uses_only_the_completed_sample_and_checks_fractions_on_both_sides(self):
        visit = self.cd_stage()
        complete = row(1, partner=ABSENT) + row(2, partner=ABSENT)
        visit.write_bytes(complete)
        totals, digest = audit.compare_cd(self.data, self.traces)
        self.assertEqual(totals, {"recordings": 1, "lead": 2, "interrupted": 1, "movement_changed_during_step": 1})
        with self.assertRaisesRegex(ValueError, "selection or values"):
            audit.compare_cd(self.data, self.traces, digest[::-1])
        changed = list(LEAD)
        changed[2] += 1
        for side, recorded in (("live", LEAD), ("recorded", changed)):
            visit.write_bytes(row(1, recorded, ABSENT, changed) + row(2, partner=ABSENT))
            with self.assertRaisesRegex(ValueError, side + " x_sub differs"):
                audit.compare_cd(self.data, self.traces)

    def test_cd_rejects_missing_invented_and_interrupted_samples(self):
        visit = self.cd_stage()
        second = row(2, partner=ABSENT)
        for frames, why in (((1,), "Missing completed"), ((0, 1, 2), "selection"),
                            ((1, 2, 3), "selection"), ((1, 2), "partner")):
            self.cd_slots(visit, [(f, LEAD[14]) for f in frames])
            visit.write_bytes(b"".join(row(f, partner=ABSENT) for f in frames))
            if why == "partner":
                visit.write_bytes(row(1, live_partner=ABSENT) + second)
            with self.assertRaisesRegex(ValueError, why):
                audit.compare_cd(self.data, self.traces)

    def test_raw_counters_preserve_each_visit_and_do_not_move_a_lagged_sample(self):
        with gzip.open(self.traces / "s3k/act/physics.csv.gz", "wt") as stream:
            stream.write("frame,gameplay_frame_counter,vblank_counter,rings\n"
                         "0000,0001,00ff,000a\n0001,0001,0100,000b\n")
        self.file.write_bytes(row(0) + row(1))
        counters = audit.CLOCK.pack(0, 65537, 255, 11, 9) + audit.CLOCK.pack(1, 1, 256, 11, 9)
        path = self.file.with_suffix(".bin.counters")
        path.write_bytes(counters)
        self.file.with_name("other.bin").write_bytes(row(0))
        self.file.with_name("other.bin.counters").write_bytes(audit.CLOCK.pack(0, 1, 255, 10, 9))
        report = dict(audit.counter_report(self.data, self.traces))["s3k/act"]
        self.assertEqual(report["first"], {"rings": (0, 10, 11)})
        self.assertEqual(report["counts"]["inconsistent_rows"], 1)
        self.assertEqual(report["counts"]["gameplay_frame_counter_equal"], 3)
        self.assertEqual(report["counts"]["life_count_omitted"], 3)
        path.write_bytes(counters[:-1])
        with self.assertRaisesRegex(ValueError, "truncated"):
            list(audit.counter_report(self.data, self.traces))
        path.write_bytes(audit.ROW.pack(1) + counters[4:])
        with self.assertRaisesRegex(ValueError, "actor row"):
            list(audit.counter_report(self.data, self.traces))

    def test_missing_visit_and_truncation(self):
        with self.assertRaisesRegex(ValueError, "No paired"):
            audit.compare(self.data, self.traces)
        self.file.write_bytes(row(3)[:-1])
        with self.assertRaisesRegex(ValueError, "truncated"):
            audit.compare(self.data, self.traces)
