"""Behavioural checks on tiny rendered frame logs. No ROMs, JVM or GPU needed."""
import csv
import hashlib
import io
import json
from pathlib import Path
import tempfile
import unittest
import zipfile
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
            ("jdk.MethodTrace", 1510, "main", 18000, "test.reset", []),
            ("jdk.MethodTrace", 19500, "main", 500, "test.between", []),
            ("jdk.ObjectAllocationSample", 1500, "main", 2097152, "byte[]", []),
            ("jdk.ExecutionSample", 1450, "main", 0, "", ["test.outside:7"]),
            ("jdk.ExecutionSample", 1650, "worker", 0, "", ["test.other:8"]),
            ("jdk.ExecutionSample", 19499, "main", 0, "", ["test.inside:9"]),
            ("jdk.ExecutionSample", 19510, "main", 0, "", ["test.next:10"]),
            ("jdk.FileRead", 1400, "main", 1_600_000, "Example.class", ["test.read:12"]),
            ("jdk.FileWrite", 19_000, "main", 2_000_000, "log.txt", ["test.log:1"]),
            ("jdk.FileRead", 1450, "main", 50_000, "gap.jar", []),
            ("jdk.FileRead", 1650, "worker", 5_000_000, "background.jar", []),
        ]
        with patch.object(sweep, "jfr_events", return_value=events), patch("sys.stdout", new_callable=io.StringIO) as out:
            sweep.cmd_attribute(args)
        text = out.getvalue()
        self.assertIn("== frame 1: 18.0 ms, 0 KB allocated, 1 samples", text)
        self.assertIn("1  test.reset  [0.018 ms]", text)
        self.assertIn("-1  test.between", text)
        self.assertIn("2048 KB  byte[]", text)
        self.assertIn("test.inside", text)
        self.assertIn("jdk.FileRead 1.500 ms  Example.class  <- test.read:12", text)
        self.assertIn("jdk.FileWrite 0.500 ms  log.txt", text)
        self.assertNotIn("gap.jar", text)
        self.assertNotIn("background.jar", text)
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

    def test_separates_jumps_cost_and_pacing_with_missing_final_interval(self):
        rows = [frame(0), frame(1, work_ns=19_000_000, thread_ns=3_000_000, buffer_bytes=150_000,
                               unpack_bytes=150_000, upload_ns=2_000_000, upload_max_ns=1_990_000),
                frame(2, start_ns=54_000_000, work_ns=18_000_000)]
        run, events = report.observations(dict(id="route", kind="route"), dict(repeat=1), rows, 1, True)
        self.assertEqual(1, run["steady"]["uneven"])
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
        self.assertIn("between", hits[1]["flags"])
        self.assertNotIn("cadence", hits[1]["flags"])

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
        rows[-1]["trace_index"] = "21"
        capture(self.root, rows)
        with self.assertRaises(ValueError):
            suite.checked_frames(path, 61)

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

    def test_packaged_run_uses_the_current_launcher_jar_without_loose_classes(self):
        manifest = self.root / "openggf-artifact.properties"
        manifest.write_text("finalName=OpenGGF-0.8.prerelease")
        jar = self.root / "OpenGGF-0.8.prerelease-jar-with-dependencies.jar"
        with zipfile.ZipFile(jar, "w") as archive:
            archive.writestr("version.properties", "app.commit=abcdef123\napp.dirty=true\n")
        [case] = suite.cases("openings", "^s2-ehz1-open$", 4)
        package = suite.packaged_jar(self.root, "abcdef1234", dirty=True)
        cmd = sweep.java_command(dict(case, jar=package), self.root / "frames.csv", None, None)
        self.assertEqual(str(jar), cmd[cmd.index("-cp") + 1])
        with self.assertRaisesRegex(ValueError, "rebuild"):
            suite.packaged_jar(self.root, "0123456789", dirty=True)
        with self.assertRaisesRegex(ValueError, "rebuild"):
            suite.packaged_jar(self.root, "abcdef1234", dirty=False)
        with zipfile.ZipFile(jar, "w") as archive:
            archive.writestr("version.properties", "app.commit=abcdef123\r\napp.dirty=false\r\n")
        self.assertEqual(jar, suite.packaged_jar(self.root, "abcdef1234", dirty=False))
        with self.assertRaisesRegex(ValueError, "rebuild"):
            suite.packaged_jar(self.root, "abcdef1234", dirty=True)
        with zipfile.ZipFile(jar, "w") as archive:
            archive.writestr("version.properties", "app.commit=abcdef123\napp.dirty=false\napp.dirty=true\n")
        with self.assertRaisesRegex(ValueError, "rebuild"):
            suite.packaged_jar(self.root, "abcdef1234", dirty=False)
        manifest.write_text("finalName=../another-build")
        with self.assertRaisesRegex(ValueError, "artifact name"):
            suite.packaged_jar(self.root, "abcdef1234", dirty=True)

    def test_reports_keep_package_identity_and_require_an_explicit_crossover(self):
        frames = [frame(i) for i in range(4)]
        self.batch(frames, frames)
        loose = report.analyse([self.root], self.root / "loose", 0)
        with self.assertRaisesRegex(ValueError, "compare-packaging"):
            report.comparison(loose, loose, io.StringIO(), compare_packaging=True)
        path = self.root / "suite.json"
        batch = json.loads(path.read_text())
        batch["jar_sha256"] = None
        suite.write_json(path, batch)
        with self.assertRaisesRegex(ValueError, "checksum"):
            report.read_batch(self.root)
        batch["jar_sha256"] = "b" * 64
        suite.write_json(path, batch)
        packed = report.analyse([self.root], self.root / "packed", 0)
        self.assertEqual(batch["jar_sha256"], packed["settings"]["jar_sha256"])
        with self.assertRaisesRegex(ValueError, "compare-packaging"):
            report.comparison(loose, packed, io.StringIO())
        self.assertEqual(0, report.comparison(loose, packed, io.StringIO(), compare_packaging=True))
        packed["cases"][0]["runs"][0]["drive_sha256"] = "changed"
        self.assertEqual(1, report.comparison(loose, packed, io.StringIO(), compare_packaging=True))
        packed["settings"]["revision"] = "different"
        with self.assertRaisesRegex(ValueError, "same revision"):
            report.comparison(loose, packed, io.StringIO(), compare_packaging=True)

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

    def transition_batch(self, name, *runs, case_id="s2-ehz1-open", **settings):
        directory = self.root / name
        directory.mkdir()
        data = dict(version=1, revision="abcd", dirty=False, audio=True, rewind=True, paced=False, java="test", limit=None,
                    repeat=len(runs), completed=True, cases=suite.cases("openings", f"^{case_id}$", 4),
                    runs=[dict(capture(directory, r, i + 1, case_id), cartridge="test", movie_sha256=None)
                          for i, r in enumerate(runs)])
        data.update(settings)
        suite.write_json(directory / "suite.json", data)
        return directory

    def test_transition_comparison_preserves_both_package_identities(self):
        rows = [frame(i) for i in range(4)]
        loose = self.transition_batch("classes", rows)
        packed = self.transition_batch("jar", rows, jar_sha256="a" * 64)
        updated = self.transition_batch("update", rows, jar_sha256="b" * 64, revision="fedc")
        with self.assertRaisesRegex(ValueError, "compare-packaging"):
            transitions.compare([loose], [packed])
        with self.assertRaisesRegex(ValueError, "same revision"):
            transitions.compare([loose], [updated], compare_packaging=True)
        pairs, _ = transitions.compare([packed], [updated])
        self.assertEqual("b" * 64, pairs[0]["after_jar_sha256"])
        out = self.root / "changes"
        transitions.write([packed], [loose], out, compare_packaging=True)
        with (out / "runs.csv").open() as stream:
            row = next(csv.DictReader(stream))
        self.assertEqual("a" * 64, row["before_jar_sha256"])
        self.assertEqual("", row["after_jar_sha256"])

    def test_transition_batches_cannot_reverse_the_comparison_or_mix_jars(self):
        rows = [frame(i) for i in range(4)]
        loose = self.transition_batch("classes", rows)
        jar = self.transition_batch("jar", rows, jar_sha256="a" * 64)
        second = "s2-ehz2-open"
        more_loose = self.transition_batch("more-classes", rows, case_id=second)
        more_jar = self.transition_batch("more-jar", rows, case_id=second, jar_sha256="a" * 64)
        different = self.transition_batch("different", rows, case_id=second, jar_sha256="b" * 64)
        pairs, _ = transitions.compare([loose, more_loose], [jar, more_jar], compare_packaging=True)
        self.assertEqual(2, len(pairs))
        with self.assertRaisesRegex(ValueError, "one package"):
            transitions.compare([loose, more_jar], [jar, more_loose], compare_packaging=True)
        with self.assertRaisesRegex(ValueError, "one package"):
            transitions.compare([loose, more_loose], [jar, different], compare_packaging=True)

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
