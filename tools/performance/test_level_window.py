"""Check the live Android title-card measurement against hand-timed swaps."""

import unittest

from level_window import measure


def row(update_count, start, work, swaps, **overrides):
    result = dict(mode="LEVEL", svc=update_count, pic=1, swapCount=swaps,
                  measured=1, start=start * 1_000_000, work=work * 1_000_000, discard=0)
    return {**result, **overrides}


class LevelWindowTest(unittest.TestCase):
    def test_uses_completion_deltas_and_counts_shared_and_unpresented_updates(self):
        rows = [row(80, 0, 1, 1, mode="TITLE_SCREEN"), row(4, 1, 1, 2, measured=0),
                row(2, 2, 8, 3), row(1, 12, 4, 3, pic=0),
                row(2, 19, 11, 4), row(1, 34, 6, 5, discard=500_000),
                row(2, 40, 60, 6, discard=500_000)]
        result = measure(rows, 5, 11)
        self.assertEqual((6, 10, 2), (result["first"], result["last"], result["intervals"]))
        self.assertAlmostEqual(2 / .030, result["picturesPerSecond"])
        self.assertAlmostEqual(4 / .030, result["updatesPerSecond"])
        self.assertEqual((20, 20, .5), (result["p95GapMs"], result["maxGapMs"], result["discardedMs"]))

    def test_rejects_invalid_or_incomplete_spans(self):
        first, last = row(1, 0, 5, 1), row(1, 5, 5, 2)
        for changes in (dict(swapCount=3), dict(start=0), dict(measured=0), dict(mode="PAUSE")):
            with self.subTest(changes=changes), self.assertRaises(ValueError):
                measure([first, {**last, **changes}], 1, 2)
        with self.assertRaisesRegex(ValueError, "incomplete"):
            measure([first, last], 1, 3)
