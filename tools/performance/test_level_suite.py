"""Behavioural checks on tiny rendered frame logs. No ROMs, JVM or GPU needed."""
import csv
import hashlib
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import level_report as report
import level_suite as suite
import level_sweep as sweep
import level_transitions as transitions


def frame(index, **values):
    row = dict.fromkeys(sweep.BASE_ROUTE | sweep.DETAIL_COLUMNS, "0")
    row.update(frame=index, start_ns=index * 20_000_000, work_ns=1_000_000, thread_ns=800_000,
               step_ns=500_000, step_cpu_ns=400_000, paint_ns=400_000, mode="LEVEL", level_tick=index,
               has_player=1, main_x=100+index, player_x=100+index, texture_bytes=16,
               upload_ns=1_000, upload_max_ns=1_000, upload_calls=1, draw_calls=6)
    row.update(values)
    return {k: str(row[k]) for k in ["frame", *sorted(row.keys() - {"frame"})]}


def capture(directory, rows, repeat=1, name="s2-ehz1-open"):
    stem = f"{name}-r{repeat}"
    dest = directory / (stem + ".csv")
    with dest.open("w", newline="") as stream:
        writer = csv.DictWriter(stream, fieldnames=list(rows[0]))
        writer.writeheader()
        writer.writerows(rows)
    return dict(id=name, name=stem, repeat=repeat, status="ok", frames=len(rows),
                renderer="test", module="Sonic2GameModule", sha256=suite.sha256(dest),
                state_sha256=hashlib.sha256(suite.state_bytes(rows)).hexdigest())


class Levels(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)

    def test_attribution_uses_only_the_matching_work_interval(self):
        from types import SimpleNamespace
        path = self.root / "frames.csv"
        path.write_text("frame,epoch_us,wall_ms,alloc_kb\n0,1000,0.45,0\n1,1500,18,0\n2,19510,1,0\n")
        args = SimpleNamespace(csv=path, warmup=0, threshold=16, jfr="test.jfr", thread="main",
                               top=2, depth=3, trace_limit=5, output=None)
        events = [
            ("jdk.GCPhasePause", 1450, "VM Thread", 130_000, "begin", []),
            ("jdk.GCPhasePause", 19490, "VM Thread", 35_000, "end", []),
            ("jdk.GCPhasePause", 19500, "VM Thread", 9_000, "gap", []),
            ("jdk.ClassLoad", 1510, "main", 300_000, "test.Base", ["com.openggf.Example.init:12"]),
            ("jdk.ClassLoad", 1580, "main", 80_000, "test.Child", []),
            ("jdk.ClassLoad", 1510, "worker", 100_000, "test.other", []),
            ("jdk.ClassLoad", 19500, "main", 2_000, "test.outside", []),
            ("jdk.MethodTrace", 1510, "main", 18000, "test.reset", []),
            ("jdk.MethodTrace", 19500, "main", 500, "test.between", []),
            ("jdk.ObjectAllocationSample", 1500, "main", 2097152, "byte[]", []),
            ("jdk.ExecutionSample", 1450, "main", 0, "", ["test.outside:7"]),
            ("jdk.ExecutionSample", 1650, "worker", 0, "", ["test.other:8"]),
            ("jdk.ExecutionSample", 19499, "main", 0, "", ["test.inside:9"]),
            ("jdk.ExecutionSample", 19510, "main", 0, "", ["test.next:10"]),
        ]
        with patch.object(sweep, "jfr_events", return_value=events), patch("sys.stdout", new_callable=io.StringIO) as out:
            sweep.cmd_attribute(args)
        text = out.getvalue()
        self.assertIn("== frame 1: 18.0 ms, 0 KB allocated, 1 samples", text)
        self.assertIn("GC pause overlap 0.090 ms", text)
        self.assertIn("2 class loads", text)
        self.assertIn("0.300 ms  test.Base  <- com.openggf.Example.init:12", text)
        self.assertIn("1  test.reset  [0.018 ms]", text)
        self.assertIn("-1  test.between", text)
        self.assertIn("2048 KB  byte[]", text)
        self.assertIn("test.inside", text)
        self.assertNotIn("test.outside", text)
        self.assertNotIn("test.next", text)
        self.assertNotIn("test.other", text)

    def batch(self, *runs, completed=True):
        rows = [capture(self.root, r, i+1) for i, r in enumerate(runs)]
        data = dict(version=1, revision="abcd", dirty=False, audio=True, rewind=True, paced=False, java="test",
                    limit=None, repeat=2, completed=completed, cases=suite.cases("openings", "^s2-ehz1-open$", 4),
                    runs=rows)
        suite.write_json(self.root / "suite.json", data)

    def analyse(self, name="report", warmup=1):
        return report.analyse([self.root], self.root / name, warmup)["cases"][0]

    def test_shards_reassemble_the_same_selection_and_require_every_part(self):
        cases = suite.cases("openings", "^s2-(ehz|htz|dez)", 60)
        self.assertGreater(len(cases), 4)
        parts = []
        for spec in ("2/3", "1/3", "3/3"):
            batch, shard = suite.shard(cases, spec)
            parts.append(dict(cases=batch, shard=shard))
        self.assertCountEqual(cases, [c for p in parts for c in p["cases"]])
        report.check_shards(parts)
        with self.assertRaisesRegex(ValueError, "missing shard 2/3"):
            report.check_shards(parts[1:])
        with self.assertRaisesRegex(ValueError, "duplicate shard"):
            report.check_shards(parts + parts[:1])
        parts[0]["cases"][0]["frames"] += 1
        with self.assertRaisesRegex(ValueError, "planned workload"):
            report.check_shards(parts)
        for bad in ("2of3", "1/0", "0/3", "4/3", "1/100"):
            with self.assertRaises(ValueError):
                suite.shard(cases, bad)

    def test_catalogue_resolves_independent_inputs_and_all_cd_stages(self):
        all_cases = suite.cases("all", ".", 1200)
        cases = {c["id"]: c for c in all_cases}
        self.assertEqual(len(cases), len(all_cases))
        with suite.STAGES.open() as f:
            cd = {row["stage"] for row in csv.DictReader((line for line in f if not line.startswith("#")),
                                                         delimiter="\t")}
        self.assertEqual(cd, {c["zone"] for c in all_cases if c["id"].startswith("scd-r")})
        for case in all_cases:
            if case["kind"] != "opening":
                self.assertTrue(Path(case["path"]).exists(), case)
        self.assertEqual("knuckles", cases["kis2-ehz1-open"]["main"])
        self.assertEqual("knuckles", cases["s3k-ssz2-open"]["main"])
        jumps = suite.cases("openings", ".", 240, jump=True)
        self.assertTrue(all("--jump" in c["extra"] and "--enter" not in c["extra"] for c in jumps))
        self.assertIn("s2-ehz1-jump", {c["id"] for c in jumps})
        self.assertNotIn("s2-special_stage", cases)
        self.assertEqual(["--enter", "SPECIAL_STAGE"], cases["s2-special-open"]["extra"])
        with self.assertRaises(ValueError):
            suite.cases("routes", "no-such-case", 10)

    def test_compares_all_art_cells_and_reports_first_one_based_difference(self):
        rows = [frame(0), frame(1)]
        expected = (suite.ART_HEADER + "\nLEVEL,0,0,0,100,0,0,0,0,0,0,0,0,0\n"
                    "LEVEL,0,0,1,101,0,0,0,0,0,0,0,0,0\n").encode()
        self.assertEqual(expected, suite.state_bytes(rows))
        self.assertIsNone(suite.state_check(rows, expected))
        for k in suite.STATE:
            changed = [rows[0], dict(rows[1], **{k: "different"})]
            self.assertEqual(f"frame 2: {k}", suite.state_check(changed, expected))
        self.assertEqual("missing player", suite.state_check([frame(0), frame(1, has_player=0)], expected))
        self.assertIn("length", suite.state_check(rows[:1], expected))
        with self.assertRaises(ValueError):
            suite.state_check(rows, b"wrong\n")

    def test_frame_order_boundaries_and_completeness(self):
        path = self.root / "s2-ehz1-open-r1.csv"
        for bad in [frame(0), frame(1, work_ns=0), frame(1, start_ns=999), frame(1, texture_bytes=-4),
                    frame(1, main_x=""), frame(1, alloc_kb="NaN"), frame(1, step_ns=920_000),
                    frame(1, upload_max_ns=8000), frame(1, has_player=2), frame(1, finish_ns=1_000_000)]:
            with self.subTest(row=bad):
                capture(self.root, [frame(0), bad])
                with self.assertRaises(ValueError):
                    suite.checked_frames(path, 2)
        capture(self.root, [frame(0)])
        with self.assertRaises(ValueError):
            suite.checked_frames(path, 2)
        path.write_text(path.read_text().replace("frame,", "mode,", 1))
        with self.assertRaises(ValueError):
            suite.checked_frames(path, 1)

    def test_selected_uploads_must_match_measured_calls_and_sources(self):
        frames = [frame(0), frame(1, texture_bytes=0, buffer_bytes=16, unpack_bytes=16,
                                   upload_calls=2, upload_ns=1500)]
        header = "GL_UPLOAD " + suite.GL_COLUMNS + "\n"
        log = header + "GL_UPLOAD 1,0,buffer,16,0,0,500,0\nGL_UPLOAD 1,1,unpack,16,2,2,1000,8192\n"
        self.assertEqual(log.replace("GL_UPLOAD ", ""), suite.upload_csv(log, 1, frames))
        for bad in (log.replace("1,1,", "1,0,"), log.replace("unpack", "texture"),
                    log.replace("8192", "-1"), log.replace("1000", "900"),
                    log.replace("16,2", "8,2"), header, ""):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                suite.upload_csv(bad, 1, frames)
        for wrong in (None, -1, 0, 2):
            with self.assertRaises(ValueError):
                suite.upload_csv(log, wrong, frames)
        empty = frame(0, upload_calls=0, texture_bytes=0, upload_ns=0, upload_max_ns=0)
        self.assertEqual(suite.GL_COLUMNS + "\n", suite.upload_csv(header, 0, [empty]))

    def test_upload_report_labels_frame_zero_and_rejects_an_edited_sidecar(self):
        samples = [frame(i) for i in range(4)]
        self.batch(samples, samples)
        path = self.root / "suite.json"
        data = json.loads(path.read_text())
        data["gpu_frame"] = 0
        for item in data["runs"]:
            log = self.root / (item["name"] + ".uploads.csv")
            log.write_text(suite.GL_COLUMNS + "\n0,0,texture,16,2,2,1000,6000\n")
            item["uploads_sha256"] = suite.sha256(log)
        suite.write_json(path, data)
        result = self.analyse()
        self.assertEqual(result["status"], "matched")
        self.assertEqual(result["runs"][0]["uploads"][0]["gl_span_ns"], "6000")
        log.write_text("unrelated capture")
        damaged = self.analyse("edited")
        self.assertEqual(damaged["status"], "incomplete")
        self.assertIn("upload log checksum changed", damaged["errors"][0])

    def test_task_report_checks_sample_identity_checksum_and_diagnostic_settings(self):
        samples = [frame(i, epoch_us=20_000 * i) for i in range(4)]
        self.batch(samples, samples)
        path = self.root / "suite.json"
        data = json.loads(path.read_text())
        data["tasks"] = dict(frame=0, delay=0, names="java")
        counts = {"7": ("java", [120000, 121000, 3, 0, 1, 2, 0, 840000, 841000, 8, 0, 2, 3, 4])}
        for item in data["runs"]:
            log = self.root / (item["name"] + ".tasks.json")
            suite.write_json(log, suite.frame_tasks.window(counts, samples, 0))
            item["tasks_sha256"] = suite.sha256(log)
        suite.write_json(path, data)
        result = self.analyse()
        self.assertEqual(result["status"], "matched")
        self.assertEqual(result["runs"][1]["tasks"][0]["major"], 4)
        log.write_text("{}")
        damaged = self.analyse("changed")
        self.assertEqual(damaged["status"], "incomplete")
        self.assertIn("checksum changed", damaged["errors"][0])
        del data["tasks"]
        suite.write_json(path, data)
        self.assertIn("unlabelled task diagnostic", self.analyse("hidden")["errors"][0])

    def test_separates_jumps_cost_and_pacing_with_missing_final_interval(self):
        rows = [frame(0), frame(1, work_ns=19_000_000, thread_ns=3_000_000, buffer_bytes=150_000,
                               unpack_bytes=150_000, upload_ns=2_000_000, upload_max_ns=1_990_000),
                frame(2, start_ns=54_000_000, work_ns=18_000_000)]
        run, events = report.observations(dict(id="route", kind="route"), dict(repeat=1), rows, 1, True)
        self.assertEqual(1, run["steady"]["uneven"])
        self.assertEqual({"episodes": 1, "longest": 1, "first_interval": 0, "paired_long": 0},
                         run["steady"]["cadence_sequences"])
        self.assertEqual(2, run["steady"]["longest_over60"])
        self.assertEqual(1, run["steady"]["intervals"])
        _, first, last = events
        self.assertEqual(34, first["next_start_ms"])
        self.assertEqual(15, first["between_ms"])
        self.assertEqual({"work", "thread", "cadence", "upload", "client", "buffer", "unpack"}, set(first["flags"].split()))
        self.assertEqual(150_016, first["client_bytes"])
        self.assertNotIn("next_start_ms", last)
        self.assertEqual(20, run["cold"]["next_start_ms"]["max"])
        self.assertEqual(1, run["cold"]["uneven"])
        unpaced, hits = report.observations(dict(id="route", kind="route"), dict(repeat=2), rows, 1, False)
        self.assertIsNone(unpaced["steady"]["uneven"])
        self.assertNotIn("cadence_sequences", unpaced["steady"])
        self.assertIn("between", hits[1]["flags"])
        self.assertNotIn("cadence", hits[1]["flags"])

    def test_work_and_the_gap_to_the_next_measured_step_can_have_different_scenes(self):
        rows = [frame(0), frame(1, work_ns=18_000_000), frame(2, start_ns=71_000_000, act=1)]
        for row, trace_index in zip(rows, (10, 11, 143)):
            row["measured_frame"] = row.pop("frame")
            row.update(trace_index=str(trace_index), trace_x=row["player_x"], trace_y="0", frame_ms="1")

        def matches(paced):
            events = []
            for run in (1, 2):
                _, hits = report.observations(dict(id="trace", kind="trace"), dict(repeat=run), rows, 0, paced)
                events.extend(hits)
            return {m["signal"]: m for m in report.recurring(events) if m["frame"] == 1}

        found = matches(False)
        self.assertEqual("level", found["work"]["scene"])
        self.assertEqual("trace-gap", found["between"]["scene"])
        self.assertEqual(131, found["between"]["unlogged_to_next"])
        self.assertEqual("trace-gap", matches(True)["cadence"]["scene"])
        rows[2]["trace_index"] = "12"
        self.assertEqual("change", matches(False)["between"]["scene"])
        rows[2]["act"] = "0"
        self.assertEqual("level", matches(False)["between"]["scene"])

    def test_reports_transition_then_quarantines_title_demo(self):
        rows = [frame(0), frame(1), frame(2, level_tick=0), frame(3, mode="TITLE_CARD"),
                frame(4, mode="TITLE_CARD"), frame(5, mode="TITLE_SCREEN"), frame(6), frame(7)]
        self.assertEqual(["initial", "level", "change", "change", "other", "change", "after-title", "after-title"],
                         list(report.scenes(rows)))
        for row in rows:
            row["main_x"] = "100"
        run, _ = report.observations(dict(id="demo", kind="route"), dict(repeat=1), rows, 0, False)
        self.assertEqual(1, run["progress"]["level_cells"])
        self.assertEqual(0, run["progress"]["longest_still_in_level"])

    def test_level_coverage_separates_acts_and_vertical_motion(self):
        rows = [frame(0), frame(1, main_x=15), frame(2, main_x=15, main_y=16),
                frame(3, main_x=16), frame(4, act=1, main_x=320),
                frame(5, act=1, main_x=15), frame(6, act=1, main_x=96, has_player=0),
                frame(7, mode="TITLE_SCREEN"), frame(8, main_x=160)]
        run, _ = report.observations(dict(id="tour", kind="route"), dict(repeat=1), rows, 3, False)
        self.assertEqual(4, run["progress"]["level_cells"])
        self.assertEqual([dict(zone="0", act="0", frames=3, cells=3, columns=2),
                          dict(zone="0", act="1", frames=1, cells=1, columns=1)],
                         run["progress"]["level_areas"])

    def test_repeat_requires_a_second_matched_run_and_correct_window(self):
        early = [frame(i, work_ns=18_000_000 if i in {0, 1, 2} else 1_000_000) for i in range(4)]
        late = [frame(i, work_ns=17_000_000 if i == 3 else 1_000_000) for i in range(4)]
        self.batch(early, late)
        c = self.analyse()
        self.assertEqual("matched", c["status"])
        self.assertEqual({"work": 1, "between": 1}, c["recurring"])
        self.assertEqual({"level": 1}, c["by_scene"])
        self.assertEqual(17, c["repeated_work_ms"])
        self.assertEqual(1, c["examples"][0]["frame"])
        self.assertEqual(1, c["examples"][0]["run"])
        self.assertEqual(18, c["examples"][0]["work_ms"])
        self.assertEqual(.4, c["examples"][0]["step_cpu_ms"])
        self.assertEqual([[1, 20], [2, 20]], c["runs"][0]["peaks"]["gap"])
        self.assertEqual([], self.analyse("last", warmup=3)["runs"][0]["peaks"]["gap"])
        self.assertEqual([1, 18], c["runs"][0]["peaks"]["work"][0])
        self.assertEqual(2, c["runs"][0]["steady"]["over60"])
        self.assertEqual(1, c["runs"][0]["cold"]["over60"])
        self.assertNotIn("/*REPORT*/", (self.root / "report/index.html").read_text())
        self.assertIsNone(self.analyse("short", warmup=600)["runs"][0]["steady"])
        late[3]["rng"] = "1"
        self.batch(early, late)
        result = self.analyse("drift")
        self.assertEqual("different", result["status"])
        self.assertFalse(result["recurring"])

    def test_incomplete_corrupt_or_reused_logs_cannot_compete(self):
        rows = [frame(i) for i in range(4)]
        self.batch(rows, completed=False)
        c = self.analyse()
        self.assertEqual("incomplete", c["status"])
        self.assertIn("missing run", c["errors"][0])
        self.batch(rows, rows)
        (self.root / "s2-ehz1-open-r2.csv").write_text("old data")
        self.assertIn("checksum", self.analyse("tampered")["errors"][0])
        with self.assertRaises(FileExistsError):
            self.analyse()
        with self.assertRaises(ValueError):
            report.analyse([self.root, self.root], self.root / "double", 1)

    def test_trace_allows_non_gameplay_rows_but_flags_off_route(self):
        rows = []
        for i in range(61):
            r = frame(i, start_ns=40_000_000+i*20_000_000)
            r["measured_frame"] = r.pop("frame")
            r["trace_index"] = str(20 + i*2)
            r["trace_x"], r["trace_y"], r["frame_ms"] = "300", "0", "1.0"
            rows.append({k: r[k] for k in ["measured_frame", *sorted(r.keys() - {"measured_frame"})]})
        capture(self.root, rows)
        path = self.root / "s2-ehz1-open-r1.csv"
        data = suite.checked_frames(path, 61)
        r, _ = report.observations(dict(id="trace", kind="trace"), dict(repeat=1), data, 0, False)
        self.assertEqual(0, r["progress"]["diverged_at"])
        self.assertEqual(40, r["initial_offset_ms"])
        self.assertGreater(r["progress"]["level_cells"], 1)
        self.assertEqual(60, r["progress"]["unlogged_rows_between_steps"])
        self.assertEqual(0, r["progress"]["exact_positions"])
        rows[0]["trace_x"] = rows[0]["player_x"]
        rows[1]["trace_x"] = str(int(rows[1]["player_x"]) + 1)
        r, _ = report.observations(dict(id="trace", kind="trace"), dict(repeat=1), rows, 0, False)
        self.assertEqual(1, r["progress"]["exact_positions"])
        self.assertGreater(r["progress"]["on_route_pct"], 0)
        # Keep the position at the event, even when the overall run is repeatable.
        rows[2]["trace_y"] = "-16"
        rows[2]["trace_x"] = rows[2]["player_x"]
        rows[3]["trace_y"] = "17"
        rows[3]["trace_x"] = rows[3]["player_x"]
        rows[4]["has_player"] = "0"
        _, events = report.observations(dict(id="trace", kind="trace"), dict(repeat=1), rows, 0, False)
        self.assertEqual(["exact", "near", "near", "off", "absent"], [e["trace_position"] for e in events[:5]])
        self.assertEqual((-1, 16, -17), (events[1]["trace_dx"], events[2]["trace_dy"], events[3]["trace_dy"]))
        self.assertNotIn("trace_dx", events[4])
        first = list(report.recurring([events[3], dict(events[3], run=2)]))[0]
        self.assertEqual(("off", -17), (first["trace_position"], first["trace_dy"]))
        rows[-1]["trace_index"] = "21"
        capture(self.root, rows)
        with self.assertRaises(ValueError):
            suite.checked_frames(path, 61)

    def test_transfer_totals_separate_buffer_reads_and_reveal_savings_at_the_same_peak(self):
        cold = frame(0, texture_bytes=8192)
        peak = frame(1, texture_bytes=0, buffer_bytes=4096, unpack_bytes=4096, upload_calls=2)
        idle = frame(3, texture_bytes=0, upload_calls=0, upload_ns=0, upload_max_ns=0, draw_calls=0)
        old = [cold, peak, frame(2, texture_bytes=1024), idle]
        new = [cold, peak, frame(2, texture_bytes=32, upload_calls=3), idle]
        self.batch(old, old)
        before = report.analyse([self.root], self.root / "before", 1)
        self.batch(new, new)
        after = report.analyse([self.root], self.root / "after", 1)
        run = before["cases"][0]["runs"][0]
        self.assertEqual(8192, run["cold"]["client_bytes_total"])
        self.assertEqual(5120, run["steady"]["client_bytes_total"])
        self.assertEqual(4096, run["steady"]["unpack_bytes_total"])
        self.assertEqual(12, run["steady"]["draw_calls_total"])
        out = io.StringIO()
        self.assertEqual(0, report.comparison(before, after, out))
        self.assertIn("client_kib_max,4.0,4.0,4.0,4.0,overlap", out.getvalue())
        self.assertIn("client_bytes_total,5120,5120,4128,4128,lower", out.getvalue())
        self.assertIn("upload_calls_total,3,3,5,5,higher", out.getvalue())

        # A missing count in an older file cannot stand in for zero.
        del run["steady"]["client_bytes_total"]
        out = io.StringIO()
        self.assertEqual(0, report.comparison(before, after, out))
        self.assertNotIn("client_bytes_total", out.getvalue())
        self.assertIn("upload_calls_total", out.getvalue())

    def test_compare_blocks_changed_state_and_reports_disjoint_ranges(self):
        a = [frame(i) for i in range(4)]
        b = [frame(i, work_ns=2_000_000) for i in range(4)]
        self.batch(a, a)
        left = report.analyse([self.root], self.root / "base", 0)
        self.batch(b, b)
        right = report.analyse([self.root], self.root / "new", 0)
        csv_out = io.StringIO()
        self.assertEqual(0, report.comparison(left, right, csv_out))
        self.assertIn("work_ms_p99,1.0,1.0,2.0,2.0,higher", csv_out.getvalue())
        right["settings"]["class_loads"] = True
        with self.assertRaises(ValueError):
            report.comparison(left, right, csv_out)
        del right["settings"]["class_loads"]
        right["settings"]["gpu_frame"] = 0
        with self.assertRaises(ValueError):
            report.comparison(left, right, csv_out)
        del right["settings"]["gpu_frame"]
        right["settings"]["tasks"] = dict(frame=0, delay=0, names="java")
        with self.assertRaises(ValueError):
            report.comparison(left, right, csv_out)
        del right["settings"]["tasks"]
        right["cases"][0]["runs"][0]["drive_sha256"] = "other-input"
        self.assertEqual(1, report.comparison(left, right, csv_out))
        self.assertIn("different workload", csv_out.getvalue())
        right["settings"]["method_trace"] = "example.Class::reload"
        with self.assertRaises(ValueError):
            report.comparison(left, right, csv_out)
        right["settings"]["method_trace"] = None
        right["settings"]["paced"] = True
        with self.assertRaises(ValueError):
            report.comparison(left, right, csv_out)

    def test_existing_benchmark_clock_and_fixed_rate_surface(self):
        p = self.root / "timing.csv"
        p.write_text("frame,ns,workNs,rollingFps\n1,0,4000000,60\n2,30000000,3000000,60\n")
        steady = report.timing(p, 0)["steady"]
        self.assertEqual([1], steady["long_gap_after"])
        self.assertEqual(1, steady["intervals"])
        self.assertEqual(1, steady["uneven"])
        self.assertEqual(26, steady["between_ms"]["max"])
        self.assertFalse(steady["over60_frames"])
        p.write_text("frame,ns,workNs\n1,0,4\n3,1,5\n")
        with self.assertRaises(ValueError):
            report.timing(p, 0)
        a = ["8333333", "1 3 2", "4 6 5", "10 30000008 12"]
        b = ["8333333", *a[2:], "30000010 30000015 30000013"]
        p.write_text(json.dumps(a) + "\n" + json.dumps(b))
        self.assertEqual(1, report.surface(p)["stages"]["display"])
        b[0] = "16666667"
        p.write_text(json.dumps(a) + "\n" + json.dumps(b))
        with self.assertRaises(ValueError):
            report.surface(p)
        variable = report.surface(p, allow_refresh_changes=True)
        self.assertIsNone(variable["period_ms"])
        self.assertEqual(1, variable["history_period_changes"])
        self.assertEqual(3, variable["cadence_60hz"]["intervals"])
        b[2] = "10 30000008 11"
        p.write_text(json.dumps(a) + "\n" + json.dumps(b))
        with self.assertRaisesRegex(ValueError, "identical"):
            report.surface(p, allow_refresh_changes=True)

    def transition_batch(self, name, *runs, **settings):
        directory = self.root / name
        directory.mkdir()
        data = dict(version=1, revision="abcd", dirty=False, audio=True, rewind=True, paced=False, java="test", limit=None,
                    repeat=len(runs), completed=True, cases=suite.cases("openings", "^s2-ehz1-open$", 4),
                    runs=[dict(capture(directory, r, i + 1), cartridge="test", movie_sha256=None)
                          for i, r in enumerate(runs)])
        data.update(settings)
        suite.write_json(directory / "suite.json", data)
        return directory

    def test_compares_all_transitions_and_catches_cost_moved_one_frame_earlier(self):
        old = [frame(0, level_tick=50), frame(1, work_ns=19_000_000),
               frame(2), frame(3, mode="TITLE_CARD")]
        new = [frame(0, level_tick=50, work_ns=19_000_000), frame(1),
               frame(2, texture_bytes=64), frame(3, mode="TITLE_CARD")]
        a = self.transition_batch("old", old)
        b = self.transition_batch("new", new, revision="fedc", dirty=True)
        out = self.root / "compared"
        transitions.write([a], [b], out, 1)
        with (out / "changes.csv").open() as stream:
            reload, title = csv.DictReader(stream)
        self.assertEqual(("LEVEL", "LEVEL", "1"), tuple(reload[k] for k in ("previous_mode", "mode", "frame")))
        self.assertEqual("1000000", reload["after_work_ns"])
        self.assertEqual("19000000", reload["after_other_peak_ns"])
        self.assertEqual(reload["before_window_work_ns"], reload["after_window_work_ns"])
        self.assertEqual("1", reload["after_window_misses"])
        self.assertEqual("TITLE_CARD", title["mode"])
        self.assertEqual("", title["before_next_start_ns"])
        self.assertEqual("3", title["window_last"])
        with (out / "runs.csv").open() as stream:
            run = next(csv.DictReader(stream))
            self.assertEqual("1", run["texture_bytes_changed_frames"])
            self.assertEqual(("abcd", "fedc", "True"), tuple(run[k] for k in (
                "before_revision", "after_revision", "after_dirty")))
        with self.assertRaises(FileExistsError):
            transitions.write([a], [b], out)

    def test_rejects_unmatched_controls_even_outside_transition_windows(self):
        rows = [frame(i) for i in range(4)]
        a = self.transition_batch("control", rows, rows)
        for key in ("rng", "has_player"):
            changed = [*rows[:-1], frame(3, **{key: 1 if key == "rng" else 0})]
            b = self.transition_batch(key, rows, changed)
            with self.assertRaisesRegex(ValueError, "repeat 2"):
                transitions.compare([a], [b])
        for option, value in (("jfr", True), ("gpu_frame", 0), ("tasks", {}), ("completed", False), ("rewind", False)):
            b = self.transition_batch(option, rows, rows, **{option: value})
            with self.assertRaises(ValueError):
                transitions.compare([a], [b])
        with self.assertRaisesRegex(ValueError, "duplicate"):
            transitions.compare([a, a], [a])
        (a / "s2-ehz1-open-r2.csv").write_text("replaced")
        with self.assertRaisesRegex(ValueError, "checksum"):
            transitions.compare([a], [a])

    def test_no_demo_transitions_after_title_and_no_silent_loss_of_empty_cases(self):
        rows = [frame(0, mode="TITLE_SCREEN"), frame(1), frame(2), frame(3, mode="TITLE_CARD")]
        a = self.transition_batch("control", rows)
        pairs, events = transitions.compare([a], [a])
        self.assertEqual([], events)
        self.assertEqual(0, pairs[0]["changes"])

    def test_special_stage_host_state_does_not_identify_the_actual_layout(self):
        rows = [frame(i, mode="SPECIAL_STAGE") for i in range(4)]
        directory = self.transition_batch("stages", rows)
        manifest = directory / "suite.json"
        data = json.loads(manifest.read_text())
        data["cases"][0]["extra"] = ["--enter", "SPECIAL_STAGE", "--special-layout", "3"]
        for layout in (None, "2"):
            if layout is not None:
                data["runs"][0]["special_layout"] = layout
            suite.write_json(manifest, data)
            with self.assertRaisesRegex(ValueError, "layout"):
                transitions.compare([directory], [directory])
        data["runs"][0]["special_layout"] = "3"
        suite.write_json(manifest, data)
        pairs, _ = transitions.compare([directory], [directory])
        self.assertEqual(1, len(pairs))

    def test_identical_states_do_not_hide_a_changed_recording_or_trace_cursor(self):
        rows = []
        for i in range(4):
            row = frame(i, act=i // 2)
            row.update(measured_frame=row.pop("frame"), trace_index=str(10 + i * 2),
                       trace_x="100", trace_y="0", frame_ms="1")
            rows.append({"measured_frame": row.pop("measured_frame"), **row})

        def trace(name, movie):
            directory = self.transition_batch(name, rows)
            manifest = directory / "suite.json"
            data = json.loads(manifest.read_text())
            data["cases"][0]["kind"] = "trace"
            data["runs"][0]["movie_sha256"] = movie * 64
            suite.write_json(manifest, data)
            return directory

        a = trace("reference", "a")
        _, changes = transitions.compare([a], [a], 0)
        self.assertEqual("14", changes[0]["trace_index"])
        self.assertEqual("", changes[0]["before_other_peak_ns"])
        with self.assertRaisesRegex(ValueError, "inputs"):
            transitions.compare([a], [trace("other_movie", "b")])
        rows[0]["trace_index"] = "11"
        with self.assertRaisesRegex(ValueError, "inputs"):
            transitions.compare([a], [trace("other_rows", "a")])

    def test_device_recording_excludes_old_frames_and_replays_without_a_phone(self):
        p = self.root / "history.jsonl"
        frames = [f"0 {n * 16000000} 0" for n in range(1, 10)]
        dumps = iter([["16666667", *frames[i:i+5]] for i in (0, 2, 4)])
        with patch("surface_timing.device_reader", return_value=dumps.__next__) as source, \
                patch("surface_timing.time") as clock:
            clock.monotonic.side_effect = [0, .6, 1.2]
            live = report.surface(p, serial="test", package="test.app", seconds=1)
            source.assert_called_once_with("test", "test.app")
            self.assertEqual(4, live["cadence_60hz"]["intervals"])
        self.assertEqual([80000000, 144000000], live["window_ns"])
        self.assertEqual(live, report.surface(p, live["window_ns"]))
        self.assertEqual(8, report.surface(p)["cadence_60hz"]["intervals"])
        with patch("surface_timing.device_reader"):
            with self.assertRaises(FileExistsError):
                report.surface(p, serial="test")


if __name__ == "__main__":
    unittest.main()
