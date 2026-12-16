"""Synthetic AIZ2-style capture controls. No recording, external tools or gameplay."""
from contextlib import redirect_stderr, redirect_stdout
import hashlib
import importlib.util
import io
import json
from pathlib import Path
import tempfile
import unittest

from PIL import Image

spec = importlib.util.spec_from_file_location("evidence", Path(__file__).with_name("compare_capture_evidence.py"))
evidence = importlib.util.module_from_spec(spec)
spec.loader.exec_module(evidence)


def png(path, value, size=(8, 6), compression=6):
    image = Image.new("RGB", size, "black")
    image.putpixel((0, 0), (value, 0, 0))
    image.save(path, compress_level=compression)
    return hashlib.sha256(path.read_bytes()).hexdigest()


class CaptureEvidence(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.left, self.right = (self.root / name / "capture.json" for name in ("a", "b"))
        for path in (self.left, self.right):
            (path.parent / "frames").mkdir(parents=True)
        self.meta = dict(source="1"*40, build_sha256="2"*64, config_sha256="3"*64,
                         movie_sha256="4"*64, clock="V_int_run_count", boundary="completed")

    def run_case(self, expected=0, error="", *more):
        for path, data in ((self.left, self.a), (self.right, self.b)):
            path.write_text(json.dumps(data), encoding="utf-8")
        stdout, stderr = io.StringIO(), io.StringIO()
        with redirect_stdout(stdout), redirect_stderr(stderr):
            code = evidence.main([self.mode, str(self.left), str(self.right), *self.args, *more])
        self.assertEqual(expected, code, stderr.getvalue())
        self.assertIn(error, stderr.getvalue())
        if code == 1:
            self.assertEqual("", stdout.getvalue())
        else:
            return json.loads(stdout.getvalue())

    def controls(self, count=3):
        self.mode, self.args = "control", []
        def make(path, role, compression):
            (path.parent / "state.csv").write_bytes(b"same production output\n")
            frames = [dict(video_index=i, trace_row=25550+i, tick=26000+i,
                           png_sha256=png(path.parent / "frames" / f"{i:05d}.png",
                                          i % 256, compression=compression)) for i in range(count)]
            return dict(self.meta, role=role, frames=frames, outputs={"state": "state.csv"},
                        clip={"name": f"frames:25550:{25549+count}", "tail_frames": 0})
        self.a = make(self.left, "control", 0)
        self.b = make(self.right, "diagnostic", 9)
        self.b["observations"] = {"mapping": 0x16, "routine": "laugh"}

    def test_observer_preserves_501_decoded_frames_and_declared_state(self):
        self.controls(501)
        self.assertNotEqual(self.a["frames"][0]["png_sha256"], self.b["frames"][0]["png_sha256"])
        result = self.run_case()
        self.assertEqual("declared_outputs_match", result["status"])
        self.assertEqual(501, result["frames"])
        self.assertIn("state", result["outputs_sha256"])

    def test_plausible_observations_cannot_hide_first_pixel_change_or_advancement(self):
        self.controls()
        self.b["frames"][2]["tick"] += 1
        self.run_case(1, "frame 2 row 25552: tick differs")
        self.b["frames"][1]["png_sha256"] = png(self.right.parent / "frames/00001.png", 99)
        self.run_case(1, "frame 1 row 25551: rgba_sha256 differs")

    def test_detection_of_reorder_short_manifest_and_extra_frame(self):
        self.controls()
        self.b["frames"].reverse()
        self.run_case(1, "frame 0: order differs")
        self.b["frames"].reverse()
        png(self.right.parent / "frames/00003.png", 99)
        self.run_case(1, "PNG inventory differs")
        self.b["frames"].pop()
        self.run_case(1, "2 frames, expected 3")

    def test_nonvisual_outputs_and_identity_are_mandatory(self):
        self.controls()
        for key in ("source", "build_sha256", "movie_sha256", "config_sha256", "clock"):
            with self.subTest(key=key):
                self.b[key] = "f"*64
                self.run_case(1, key)
                self.b[key] = self.a[key]
        (self.right.parent / "state.csv").write_bytes(b"different")
        self.run_case(1, "output 'state' differs")
        self.b["outputs"].clear()
        self.run_case(1, "declared outputs differ")

    def samples(self):
        self.mode = "pair"
        self.args = ["--source", self.meta["source"], "--build", self.meta["build_sha256"],
                     "--native-source", "5"*40, "--native-build", "6"*64, "--movie", self.meta["movie_sha256"]]
        claims = dict(self.meta, event="AIZ2 ending", subject="Knuckles")
        self.a = dict(claims, role="native", source="5"*40, build_sha256="6"*64,
                      frames=[dict(completed_frame=26700, tick=0x6826,
                                   png_sha256=png(self.left.parent / "f26700.png", 5, (348, 240)))])
        self.b = dict(claims, role="engine", clip={"name": "frames:25550:26050"},
                      frames=[dict(video_index=208, trace_row=25758, tick=0x6826,
                                   png_sha256=png(self.right.parent / "frames/00208.png", 7, (320, 224)))])

    def test_eight_frame_mispair_and_stale_identity(self):
        self.samples()
        frame = self.b["frames"][0]
        frame["video_index"] = 200
        self.run_case(1, "video index 200 does not show trace row 25758")
        frame.update(trace_row=25750, tick=0x681E,
                     png_sha256=png(self.right.parent / "frames/00200.png", 7, (320, 224)))
        self.run_case(1, "missing or ambiguous V_int_run_count tick")
        self.samples()
        self.b["source"] = "a"*40
        self.run_case(1, "stale engine source")
        self.samples()
        self.b["build_sha256"] = "b"*64
        self.run_case(1, "stale engine build")
        self.samples()
        png(self.right.parent / "frames/00208.png", 66, (320, 224))
        self.run_case(1, "substituted PNG")

    def test_omitted_rows_and_pre_step_are_explicit(self):
        self.samples()
        self.b["clip"] = dict(name="frames:25756:25758", skip_lag_frames=True,
                              frame_rows=[25756, 25758], skipped_lag_rows=[25757])
        self.b["frames"][0].update(video_index=1,
                                   png_sha256=png(self.right.parent / "frames/00001.png", 7))
        self.assertEqual(25758, self.run_case(3)["pairs"][0]["engine"]["trace_row"])
        self.a["boundary"] = "pre-step"
        self.run_case(1, "different boundary")
        self.b["boundary"] = "pre-step"
        self.run_case(1, "input_ordinal")
        self.a["frames"] = [dict(input_ordinal=26699, tick=0x6825,
                                 png_sha256=png(self.left.parent / "f26699.png", 4))]
        self.b["frames"][0]["tick"] = 0x6825
        self.assertEqual(26699, self.run_case(3)["pairs"][0]["native"]["input_ordinal"])
        self.b["clip"]["skipped_lag_rows"] = [25758]
        self.run_case(1, "do not partition")

    def test_reject_ambiguous_ticks_empty_subject_and_invalid_movie(self):
        self.samples()
        self.b["frames"].append(dict(video_index=209, trace_row=25759, tick=0x6826,
                                     png_sha256=png(self.right.parent / "frames/00209.png", 7)))
        self.run_case(1, "ambiguous engine tick")
        self.b["frames"][-1]["tick"] += 1
        self.run_case(1, "unpaired engine images")
        self.a["subject"] = self.b["subject"] = " "
        self.run_case(1, "missing subject")
        self.a["movie_sha256"] = "unknown"
        self.run_case(1, "invalid native movie_sha256")

    def test_same_instant_cannot_reuse_another_control_frame(self):
        self.controls(2)
        # Two consecutive identical pictures can still be independent observations.
        x, y = self.left.parent / "frames/00001.png", self.right.parent / "frames/00001.png"
        self.a["frames"][1]["png_sha256"] = png(x, 0)
        self.b["frames"][1]["png_sha256"] = png(y, 0)
        self.run_case()
        y.unlink()
        y.hardlink_to(self.left.parent / "frames/00000.png")
        self.b["frames"][1]["png_sha256"] = self.a["frames"][0]["png_sha256"]
        self.run_case(1, "reused capture file")

    def test_swapped_named_outputs_and_escaped_frames_are_rejected(self):
        self.controls(1)
        for data in (self.a, self.b):
            data["outputs"]["second"] = "more.csv"
        (self.left.parent / "more.csv").write_bytes((self.left.parent / "state.csv").read_bytes())
        (self.right.parent / "more.csv").hardlink_to(self.left.parent / "state.csv")
        self.run_case(1, "reused capture file")
        (self.right.parent / "more.csv").unlink()
        (self.right.parent / "more.csv").write_bytes((self.left.parent / "state.csv").read_bytes())
        frame = self.right.parent / "frames/00000.png"
        frame.rename(self.root / "previous.png")
        frame.symlink_to(self.root / "previous.png")
        self.run_case(1, "outside capture directory")

    def test_decreasing_clocks_cannot_agree_even_when_both_sides_reverse(self):
        self.controls()
        for data in (self.a, self.b):
            data["frames"][2]["tick"] -= 2
        self.run_case(1, "clock went backwards")
        self.samples()
        self.a["frames"].append(dict(completed_frame=26701, tick=0x6825,
                                     png_sha256=png(self.left.parent / "f26701.png", 3)))
        self.b["frames"].append(dict(video_index=209, trace_row=25759, tick=0x6825,
                                     png_sha256=png(self.right.parent / "frames/00209.png", 5)))
        self.run_case(1, "clock went backwards")

    def test_pair_rejects_other_selected_image_reused_under_different_ordinal(self):
        self.samples()
        self.a["frames"].append(dict(completed_frame=26701, tick=0x6827,
                                     png_sha256=png(self.left.parent / "f26701.png", 3)))
        (self.right.parent / "frames/00209.png").hardlink_to(self.left.parent / "f26700.png")
        self.b["frames"].append(dict(video_index=209, trace_row=25759, tick=0x6827,
                                     png_sha256=self.a["frames"][0]["png_sha256"]))
        self.run_case(1, "reused capture file")

    def test_matching_but_wrong_native_identity_requires_independent_pins(self):
        self.samples()
        self.a["source"] = "a"*40
        self.run_case(1, "stale native source")
        self.samples()
        self.a["build_sha256"] = "b"*64
        self.run_case(1, "stale native build")
        self.samples()
        self.a["movie_sha256"] = self.b["movie_sha256"] = "c"*64
        self.run_case(1, "stale movie")

    def test_signoff_binds_both_originals_and_claim(self):
        self.samples()
        before = {p: p.read_bytes() for p in self.root.rglob("*.png")}
        result = self.run_case(3)
        self.assertEqual("human_review_required", result["status"])
        pair = result["pairs"][0]
        self.assertEqual([348, 240], pair["native"]["size"])
        self.assertEqual([320, 224], pair["engine"]["size"])
        self.assertEqual(208, pair["engine"]["video_index"])
        self.assertEqual(0x6826, pair["native"]["tick"])
        receipt = dict(table_sha256=result["table_sha256"], reviewer="reviewer",
                       all_native_visible=True, all_engine_visible=False)
        path = self.root / "review.json"
        path.write_text(json.dumps(receipt))
        self.run_case(1, "inspect the named subject", "--review", str(path))
        receipt["all_engine_visible"] = True
        path.write_text(json.dumps(receipt))
        signed = self.run_case(0, "", "--review", str(path))
        self.assertEqual("human_attestation_supplied", signed["status"])
        self.a["subject"] = self.b["subject"] = "shield"
        self.run_case(1, "different table", "--review", str(path))
        self.assertEqual(before, {p: p.read_bytes() for p in self.root.rglob("*.png")})


if __name__ == "__main__":
    unittest.main()
