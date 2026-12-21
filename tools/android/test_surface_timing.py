"""Run with python3 -m unittest discover -s tools/android -p test_surface_timing.py."""

import unittest

from surface_timing import measure, select_layer


class SurfaceTimingTest(unittest.TestCase):
    def test_uses_actual_presentations_in_the_requested_suffix(self):
        lines = ["16666666", "1 1000000 2", "3 100000000 4", "5 116000000 6",
                 "7 116000000 8", "9 150000000 10", "11 9223372036854775807 12", "0 0 0"]
        result = measure(lines, 4)
        self.assertEqual(4, result["samples"])
        self.assertEqual(3, result["distinct"])
        self.assertEqual(40, result["pictures_per_second"])
        self.assertEqual(34, result["gap_p95_ms"])

    def test_does_not_count_a_missing_timestamp_as_a_hitch(self):
        result = measure(["16666666", "1 1 1", "2 9223372036854775807 3",
                          "4 100000000 5", "6 116000000 7"], 100)
        self.assertEqual(2, result["samples"])
        self.assertEqual(16, result["gap_max_ms"])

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
