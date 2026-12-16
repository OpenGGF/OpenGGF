"""Synthetic negative controls for check.py. No ROM, reference or capture is needed."""
import unittest

from check import differences, parse


class TestServiceCoverage(unittest.TestCase):
    def setUp(self):
        self.events = ["input 0,1,4", "opening 1| a b", "opening 2|", "input 2,2,0"]
        self.lines = ["1 9 0 0 0 false false| c d", "2 9 0 0 0 true true|"]
        self.inputs = [(0, 1, 4), (2, 2, 0)]

    def groups(self):
        return parse(self.events, self.lines, self.inputs, 2, 3)

    def test_opening_and_last_silent_service_are_required(self):
        opening = self.events.pop(1)
        with self.assertRaisesRegex(ValueError, "opening"):
            self.groups()
        self.events.insert(1, opening)
        self.lines.pop()
        with self.assertRaisesRegex(ValueError, "incomplete active"):
            self.groups()

    def test_opening_holds_must_be_silent(self):
        self.events[2] += " a"
        with self.assertRaisesRegex(ValueError, "non-silent"):
            self.groups()

    def test_duplicate_group_cannot_cover_a_missing_service(self):
        self.lines[1] = self.lines[0]
        with self.assertRaisesRegex(ValueError, "duplicate"):
            self.groups()

    def test_dropped_request_fails_even_with_equal_output(self):
        self.events.pop()
        with self.assertRaisesRegex(ValueError, "dropped"):
            self.groups()

    def test_same_count_swapped_writes_are_unequal(self):
        expected = [["a", "b"], ["c", "d"], []]
        self.assertEqual([], differences(self.groups(), expected))
        self.events[1] = "opening 1| b a"
        self.lines[0] = self.lines[0].replace("c d", "d c")
        self.assertEqual([0, 1], differences(self.groups(), expected))


if __name__ == "__main__":
    unittest.main()
