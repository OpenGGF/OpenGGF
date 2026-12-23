"""Controls for the Android 12 Angel Island compositor measurements."""

import unittest

from android_present import PENDING, display_gaps, match_update, read_history


class AndroidPresentTest(unittest.TestCase):
    def test_unreported_buffers_never_inflate_a_gap(self):
        _, records = read_history(["10", "0 0 0", "1 10 3", "2 20 4", f"3 {PENDING} 5",
                                   "4 50 6", "5 0 7", "6 80 8", "7 95 9"])
        self.assertEqual([10, 15], display_gaps(records))

    def test_match_uses_actual_times_and_the_first_swap_covering_the_update(self):
        period = 10_000_000
        frames = []
        records = []
        for i in range(1, 61):
            start = i * period
            frames.append(dict(start=start, work=1000, swap=100, pic=1, services=2 * i))
            frames.append(dict(start=start + 2000, work=10, swap=0, pic=0, services=2 * i))
            # Two refreshes late at 36. An unrelated, longer stall at 50.
            late = (2 if i >= 36 else 0) + (8 if i >= 50 else 0)
            records.append((start + 950, start + (1 + late) * period))

        history = records[-40:]
        event = match_update(period, history, frames, 71)
        self.assertEqual((70, 72, 30.0), (event["earlierUpdate"], event["through"], event["presentGapMs"]))
        self.assertEqual(10.0, event["desiredGapMs"])
        with self.assertRaisesRegex(ValueError, "predecessor"):
            match_update(period, history, frames, 41)
        desired, actual = history[15]
        history[15] = desired, PENDING
        with self.assertRaisesRegex(ValueError, "presentation time"):
            match_update(period, history, frames, 71)
        history[15] = desired + period // 2, actual
        with self.assertRaisesRegex(ValueError, "disagree"):
            match_update(period, history, frames, 71)
