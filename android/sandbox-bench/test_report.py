"""Checks for the admission rules and statistics used by the Android sandbox report."""
import unittest

from run import MODES, SCENES, resources, summary, validate


def experiment():
    trials = []
    for scene in SCENES:
        for index, mode in enumerate(MODES):
            samples = [1_000_000 + index * 10_000, 4_000_000, 20_000_000]
            trials.append(dict(round=0, scene=scene, mode=mode, prepareNs=samples, totalNs=samples,
                               commands=123, pixels=456, ops=8, bytes=128 if index else 0,
                               firstNs=100, workerUid=99, workerPid=88, errno=2, hostKiB=2048))
    return dict(header=dict(rounds=1, frames=3, hostUid=12, hostPid=34), trials=trials)


class ReportTests(unittest.TestCase):
    def test_compare_like_for_like_in_milliseconds(self):
        data = experiment()
        data["trials"][1]["totalNs"] = [10, 5_000_000, 20_000_000]
        data["trials"][1]["prepareNs"] = [10, 3_000_000, 18_000_000]
        validate(data)
        prep = list(summary(data, "prepareNs"))[1]
        total = list(summary(data, "totalNs"))[1]
        self.assertEqual((-1, 18, 1), (prep["delta"], prep["p99"], prep["over"]))
        self.assertEqual(-2, prep["tail_delta"])
        self.assertEqual((1, 20, 3), (total["delta"], total["p95"], total["n"]))

    def test_memory_median_uses_pairs_from_the_same_trial(self):
        data = experiment()
        for row, host, worker in zip(data["trials"][1::4], (10, 4, 2), (1, 8, 6)):
            row.update(hostKiB=host * 1024, workerKiB=worker * 1024)
        local, split, *_ = resources(data)
        self.assertEqual((2, 0), (local["combined"], local["worker"]))
        self.assertEqual((11, 6), (split["combined"], split["worker"]))

    def test_reject_unmatched_or_duplicate_trials(self):
        for duplicate in (False, True):
            data = experiment()
            data["trials"].pop()
            if duplicate:
                data["trials"].append(data["trials"][0])
            with self.assertRaises(ValueError):
                validate(data)

    def test_reject_bad_isolation_frame_or_output(self):
        for field, bad in (("workerUid", 12), ("workerPid", 34), ("errno", 0), ("bytes", 0),
                           ("commands", 1), ("pixels", 1), ("ops", 7), ("prepareNs", [1]),
                           ("totalNs", [1, 2, 3])):
            with self.subTest(field=field):
                data = experiment()
                data["trials"][1][field] = bad
                with self.assertRaises(ValueError):
                    validate(data)
