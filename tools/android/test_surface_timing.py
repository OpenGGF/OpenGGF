"""Run with python3 -m unittest discover -s tools/android -p test_surface_timing.py."""

import unittest

from surface_timing import cadence_stats, measure, select_layer


class SurfaceTimingTest(unittest.TestCase):
    def test_cadence_keeps_order_and_counts_a_paired_late_interval_only_once(self):
        # The short intervals either side of 25 ms can both balance it.
        # A subsequent 33 ms gap stands alone even though it is also late.
        intervals = [16, 8, 25, 8, 17, 33, 16, 17]
        now = 1_000_000
        lines = ["8333333", f"1 {now} 1"]
        for gap in intervals:
            now += gap * 1_000_000
            lines.append(f"1 {now} 1")
        self.assertNotIn("cadence_sequences", measure(lines))
        result = measure(lines, cadence=True)
        self.assertEqual({"intervals": 8, "short": 2, "long": 2, "uneven": 4}, result["cadence_60hz"])
        self.assertEqual({"episodes": 2, "longest": 3, "first_interval": 1, "paired_long": 1},
                         result["cadence_sequences"])
        # Recompute within the selected window. Do not borrow a short gap
        # outside it to classify the first or last interval.
        self.assertEqual(0, measure(lines, limit=4, cadence=True)["cadence_sequences"]["paired_long"])
        for gaps in ([], [16_666_667]):
            self.assertIsNone(cadence_stats(gaps)[1]["first_interval"])
        self.assertEqual(0, cadence_stats([25_000_000, 16_000_000, 8_000_000])[1]["paired_long"])

    def test_pairs_readiness_and_presentation_for_the_same_pictures(self):
        # The first 25/8 ms pair appears only at display. The next two
        # readiness intervals are uneven but both presentations are on time.
        times = [(50, 20), (75, 36), (83, 53), (100, 61), (116, 86),
                 (141, 111), (149, 119), (166, 136)]
        lines = ["8333333", *(f"0 {d * 10**6} {r * 10**6}" for d, r in times)]
        self.assertNotIn("cadence_pairs", measure(lines))
        pairs = measure(lines, cadence=True)["cadence_pairs"]
        self.assertEqual(dict(both_within=1, ready_only=2, display_only=2,
                              both_uneven=2, uncertain=0), pairs)
        # A backwards fence, then a fence later than the presentation.
        # Do not bridge either interval or pair a missing time with a neighbour.
        lines.extend(["0 183000000 133000000", "0 200000000 202000000", "0 216000000 204000000"])
        tail = measure(lines, cadence=True, limit=4)["cadence_pairs"]
        self.assertEqual(3, tail["uncertain"])
        self.assertEqual(3, sum(tail.values()))

    def test_uses_actual_presentations_in_the_requested_suffix(self):
        lines = ["16666666", "1 1000000 2", "3 100000000 4", "5 116000000 6",
                 "7 116000000 8", "9 150000000 10", "11 9223372036854775807 12", "0 0 0"]
        result = measure(lines, 4)
        self.assertEqual(4, result["samples"])
        self.assertEqual(3, result["distinct"])
        self.assertEqual(40, result["pictures_per_second"])
        self.assertEqual(34, result["gap_p95_ms"])

    def test_average_sixty_can_hide_uneven_intervals_and_ambiguous_buffers(self):
        # Both submissions for the first picture are ambiguous even though
        # the suffix keeps only one. A missing fence has no measurable wait.
        frames = ["0 1000000 1", "1 1000000 1000", "2 9333333 8333333",
                  "3 34333333 32333333", "4 51000000 0"]
        result = measure(["8333333", *frames], limit=4, cadence=True)
        self.assertEqual(60, result["pictures_per_second"])
        self.assertEqual(0, result["gaps_over_25_ms"])
        self.assertEqual({"intervals": 3, "uneven": 2, "short": 1, "long": 1}, result["cadence_60hz"])
        self.assertEqual({"samples": 2, "p50": 1, "p95": 2}, result["ready_to_display_ms"])
        self.assertEqual(dict(both_within=0, ready_only=0, display_only=0,
                              both_uneven=1, uncertain=2), result["cadence_pairs"])

    def test_event_window_counts_whole_intervals_and_excludes_neighbouring_hitches(self):
        times = [1, 70, 95, 95, 125, 141, 201]
        lines = ["16666667"] + [f"0 {stamp * 1000000} 0" for stamp in times]
        result = measure(lines, window_ns=(70000000, 141000000))
        self.assertEqual(5, result["samples"])
        self.assertEqual(4, result["distinct"])
        self.assertAlmostEqual(3000 / 71, result["pictures_per_second"])
        self.assertEqual(30, result["gap_max_ms"])
        self.assertEqual(1, result["gaps_over_25_ms"])

    def test_joins_overlapping_histories_before_applying_a_window_or_limit(self):
        frames = ["1 10000000 2", "3 21000000 4", "5 38000000 6", "7 38000000 8",
                  "9 73000000 10", "11 90000000 12", "13 101000000 14"]
        period = ["16666667"]
        first = period + frames[:4] + ["9 9223372036854775807 10"]
        later = [period + frames[1:5], period + frames[2:]]
        for options in ({"window_ns": (10000000, 90000000)}, {"limit": 4}):
            with self.subTest(options=options):
                expected = measure(period + frames, stages=True, **options)
                self.assertEqual(expected, measure(first, following=later, stages=True, **options))
                self.assertEqual(1, expected["gaps_over_25_ms"])

    def test_refuses_a_false_join_or_a_single_shared_presentation(self):
        first = ["16666667", "1 10 2", "3 20 4", "5 30 6", "7 30 8"]
        for later in (["16666667", "9 40 10"], first,
                      ["16666667", "5 30 6", "7 30 8", "9 40 10"],
                      ["16666667", "3 20 4", "7 30 8", "9 40 10"],
                      ["16666667", "3 20 4", "5 30 6", "7 30 9", "9 40 10"],
                      ["8333333", "3 20 4", "5 30 6", "7 30 8", "9 40 10"]):
            with self.subTest(later=later), self.assertRaises(ValueError):
                measure(first, following=[later])

    def test_does_not_silently_shorten_a_window_when_history_is_missing(self):
        lines = ["16666667", "1 10 1", "2 0 3", "4 30 5", "6 40 7", "8 50 9"]
        for bounds in ((10, 50), (30, 51), (40, 30), (31, 49)):
            with self.subTest(bounds=bounds), self.assertRaises(ValueError):
                measure(lines, window_ns=bounds)

    def test_classifies_only_long_presentations_and_counts_each_once(self):
        # The 25 ms desired interval at the third picture is exactly on the threshold.
        frames = [(1, 10, 7), (32, 41, 38), (57, 73, 70), (77, 105, 91), (106, 120, 117)]
        lines = ["16666667"] + [" ".join(str(t * 1000000) for t in row) for row in frames]
        result = measure(lines, stages=True)
        self.assertEqual(3, result["gaps_over_25_ms"])
        self.assertEqual({"desired": 1, "ready": 1, "display": 1, "uncertain": 0}, result["stages"])
        self.assertEqual(0, measure(lines, 2, stages=True)["gaps_over_25_ms"])

    def test_does_not_guess_when_a_fence_is_missing_or_a_presentation_is_shared(self):
        lines = ["16666667", "1 10000000 5", "2 10000000 6", "4 40000000 9",
                 "5 70000000 9223372036854775807", "6 110000000 7", "0 145000000 8"]
        result = measure(lines, 5, stages=True)
        self.assertEqual(4, result["gaps_over_25_ms"])
        self.assertEqual(4, result["stages"]["uncertain"])

    def test_does_not_count_a_missing_timestamp_as_a_hitch(self):
        result = measure(["16666666", "1 1 1", "2 9223372036854775807 3",
                          "4 100000000 5", "6 116000000 7"], 100)
        self.assertEqual(2, result["samples"])
        self.assertEqual(16, result["gap_max_ms"])

    def test_reads_layer_names_wrapped_by_android_15(self):
        view = "SurfaceView[com.openggf.android/com.openggf.android.MainActivity]@0"
        self.assertEqual(f"{view}(BLAST)#122358", select_layer([
            f"RequestedLayerState{{Background for {view}#122359 parentId=122357 z=-2147483648}}",
            f"RequestedLayerState{{{view}#122357 parentId=122356 relativeParentId=122352 z=-2}}",
            f"RequestedLayerState{{{view}(BLAST)#122358 parentId=122357}}"], "com.openggf.android"))

    def test_ignores_background_and_refuses_ambiguous_or_empty_histories(self):
        view = "SurfaceView[com.openggf.android.dev/com.openggf.android.MainActivity]"
        layers = ["Background for " + view, view, view + "(BLAST)#0"]
        self.assertEqual(layers[-1], select_layer(layers, "com.openggf.android.dev"))
        with self.assertRaises(ValueError):
            select_layer(layers + [view + "(BLAST)#1"], "com.openggf.android.dev")
        with self.assertRaises(ValueError):
            measure(["16666666", "0 0 0"], 100)
        with self.assertRaises(ValueError):
            measure(["16666666", "1 2 3", "4 1 6"], 100)
