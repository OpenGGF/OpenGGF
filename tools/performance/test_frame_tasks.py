"""Regression tests for the opt-in Linux frame sampler. No GPU required."""
from array import array
from types import SimpleNamespace
import subprocess
import sys
import unittest
from unittest.mock import patch

import frame_tasks as tasks


class TaskSamples(unittest.TestCase):
    def test_linux_stat_excludes_children_and_allows_spaces_and_parentheses(self):
        stat = b"201 (java ) main) S 10 11 12 13 14 15 42 99 3 123"
        self.assertEqual((18, 5, 2, 42, 3), tasks.counters(stat, b"18 5 2\n"))
        with self.assertRaises(ValueError):
            tasks.counters(stat, b"0 0")

    def test_uses_only_reads_entirely_inside_work_and_allows_duplicate_names(self):
        rows = [dict(start_ns=0, epoch_us=1_000, work_ns=2_000_000),
                dict(start_ns=16_700_000, epoch_us=17_700, work_ns=400_000)]
        samples = array("Q", (
            1_098_000, 1_140_000, 5, 100, 1, 1, 0,  # starts inside margin
            1_200_000, 1_210_000, 8, 180, 1, 1, 2,
            1_610_000, 1_620_000, 12, 190, 2, 4, 3,
            2_890_000, 2_901_000, 18, 197, 4, 8, 9,  # ends inside margin
            4_200_000, 4_210_000, 19, 198, 4, 9, 10))  # between updates
        observed = {"12": ("java", samples), "13": ("java", samples)}
        data = tasks.window(observed, rows, 0)
        result = tasks.summarize(data, rows[0], 0)
        self.assertEqual(["12", "13"], [t["tid"] for t in result])
        self.assertEqual(dict(name="java", tid="12", samples=2, begin_ns=200_000, end_ns=620_000,
                              max_gap_ns=420_000, cpu_ns=4, runnable_ns=10, slices=1, minor=3, major=1), result[0])
        with self.assertRaisesRegex(ValueError, "disagree"):
            tasks.window(observed, [rows[0], dict(rows[1], epoch_us=21_000)], 0)
        with self.assertRaisesRegex(ValueError, "no task sample pair"):
            tasks.window(observed, rows, 1)
        with self.assertRaisesRegex(ValueError, "missing measured"):
            tasks.window(observed, rows, 2)
        with self.assertRaisesRegex(ValueError, "does not match"):
            tasks.summarize(data, rows[1], 1)
        data["tasks"][0]["readings"][1][-1] = 0
        with self.assertRaisesRegex(ValueError, "backwards"):
            tasks.summarize(data, rows[0], 0)

    @unittest.skipUnless(sys.platform.startswith("linux"), "Linux task counters")
    def test_window_defaults_and_invalid_settings(self):
        args = SimpleNamespace(task_frame=16520, task_delay=None, task_name=None, paced=True, timeout=600)
        self.assertEqual(274, tasks.settings(args, 1)["delay"])
        args.paced = False
        self.assertEqual(0, tasks.settings(args, 1)["delay"])
        with self.assertRaises(ValueError):
            tasks.settings(args, 2)
        args.task_delay = args.timeout
        with self.assertRaises(ValueError):
            tasks.settings(args, 1)
        args.task_frame = None
        with self.assertRaises(ValueError):
            tasks.settings(args, 1)
        args.task_delay = None
        self.assertIsNone(tasks.settings(args, 2))

    def test_terminates_child_on_timeout_or_reader_error(self):
        with patch.object(subprocess, "Popen") as launch, patch.object(tasks, "collect") as read:
            child = launch.return_value.__enter__.return_value
            for exc in (subprocess.TimeoutExpired("java", 1), OSError("unavailable")):
                read.side_effect = exc
                with self.assertRaises(type(exc)):
                    tasks.measure(["java"], {}, 1)
                child.kill.assert_called_once()
                child.kill.reset_mock()
