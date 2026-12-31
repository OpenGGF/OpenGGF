"""Regression cases for project-scoped compute reports."""
import gzip
import json
from pathlib import Path
import tempfile
import unittest

from report_compute import jobs, report, timestamp


def job(**extra):
    return {'time': 100., 'cwd': '/checkout/task', 'label': 'mvn', 'agent': {'thread': 'private'},
            'hold_seconds': 60., 'wait_seconds': 3600., 'exit_code': 0, **extra}


class ComputeReportTest(unittest.TestCase):
    def test_checkout_boundaries_agent_tags_time_and_overlapping_archives(self):
        with tempfile.TemporaryDirectory() as tmp:
            current = Path(tmp, 'telemetry.jsonl')
            old = Path(tmp, 'archive.jsonl.gz')
            rows = [job(id='a'), job(id='b', cwd='/checkout-other'), job(id='c', agent=None),
                    job(id='d', time=101.), job(id='e', label='other'), job(id='f', cwd='/tasks/a')]
            current.write_text(''.join(json.dumps(row) + '\n' for row in rows))
            with gzip.open(old, 'wt') as archive:
                print(json.dumps(rows[0]), file=archive)
                print(json.dumps(job(id='g', time=99.)), file=archive)
            roots = [Path('/checkout'), Path('/tasks')]
            selected = jobs([old, current], roots, agents_only=True, label='mvn',
                            since=timestamp('1970-01-01T00:01:40'), until=timestamp('1970-01-01T01:01:41+01:00'))
            self.assertEqual(['a', 'f'], [r['id'] for r in selected])
            self.assertEqual(6, report(jobs([old, current], roots))['jobs'])

    def test_label_prefix_groups_variants_without_exposing_names(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp, 'input.jsonl')
            labels = ['route private', 'route private 2', 'Route private', 'router', 'other route ', None]
            path.write_text(''.join(json.dumps(job(label=s)) + '\n' for s in labels))
            data = report(jobs([path], [Path('/checkout')], label_prefix='route ',
                               until=timestamp('1970-01-01T00:01:41Z')))
            self.assertEqual(2, data['jobs'])
            self.assertNotIn('private', json.dumps(data))

    def test_missing_usage_and_unobserved_wait_stay_visible(self):
        data = report([job(exit_code=1, cores=2, mem=2**30, usage={
            'avg_cores': 2.5, 'wall_seconds': 36, 'peak_rss': 2 * 2**30
        }, wait_reasons={'Live memory headroom': 900, 'Reserved CPU capacity · Live memory headroom': 900}),
                       job(usage=None, wait_seconds=1.)])
        self.assertEqual(2, data['jobs'])
        self.assertEqual(1, data['nonzero_exits'])
        self.assertEqual(1, data['sampled_cpu_jobs'])
        self.assertEqual(.025, data['cpu_core_hours'])
        self.assertEqual(1, data['sampled_jobs_with_cpu_budget'])
        self.assertEqual(1, data['jobs_averaging_above_reserved_cores'])
        self.assertEqual(1, data['hours_in_waits_above_ten_minutes'])
        self.assertEqual(2, data['p95_peak_rss_gib'])
        self.assertEqual(1, data['sampled_memory_jobs'])
        self.assertEqual(1, data['jobs_above_reserved_memory'])
        self.assertEqual(1, data['waits_at_least_one_hour'])
        self.assertEqual({'cpu_and_memory': .25, 'memory': .25, 'unclassified': .5},
                         data['queue_hours_by_reason'])
        self.assertIsNone(report([])['cpu_core_hours'])
        self.assertIsNone(report([])['p95_wait_seconds'])

    def test_memory_groups_keep_estimates_separate_and_missing_samples_visible(self):
        gib = 2**30
        rows = [job(cores=3, mem=3 * gib, estimate=12, usage={'peak_rss': gib}),
                job(cores=3, mem=3 * gib, estimate=90),
                job(cores=3, mem=3 * gib, estimate=90, usage={'peak_rss': 3 * gib}),
                job(cores=3, mem=3 * gib, estimate=90, usage={'peak_rss': 4 * gib}),
                job(cores=3, mem=3 * gib, estimate=90, usage={'peak_rss': 5 * gib}),
                job(cores=2, mem=3 * gib, estimate=90),
                job(cores=3, mem=4 * gib, estimate=90), job()]
        data = report(iter(rows), memory_by_request=True)
        groups = data.pop('memory_by_request')
        self.assertEqual(report(rows), data)
        self.assertEqual(5, len(groups))
        self.assertEqual({'cores': 3, 'memory_bytes': 3 * gib, 'estimate_seconds': 90,
                          'jobs': 4, 'sampled_peak_rss_jobs': 3, 'p50_peak_rss_gib': 4.,
                          'p95_peak_rss_gib': 4., 'jobs_above_reserved_memory': 2}, groups[0])
        unknown = next(g for g in groups if g['memory_bytes'] is None)
        self.assertIsNone(unknown['jobs_above_reserved_memory'])
        self.assertIsNone(unknown['p95_peak_rss_gib'])
        self.assertNotIn('private', json.dumps(groups))

    def test_elapsed_queue_time_merges_nested_and_overlapping_intervals(self):
        # Unordered waits span [0, 5400] and [7200, 9000]. A job right on
        # either threshold should stay out of the short-job count.
        data = report([job(time=5430, hold_seconds=30),
                       job(time=1802, wait_seconds=600, hold_seconds=2),
                       job(time=9002, wait_seconds=1800, hold_seconds=2, exit_code=1),
                       job(time=3660)])
        self.assertEqual(2.667, data['queued_job_hours'])
        self.assertEqual(2, data['estimated_clock_hours_with_waiters'])
        self.assertEqual({'jobs': 1, 'nonzero_exits': 1, 'queued_job_hours': .5, 'admitted_job_hours': .001},
                         data['wait_over_10m_run_under_30s'])
        self.assertEqual(0, report([])['estimated_clock_hours_with_waiters'])

    def test_polling_overshoot_is_clamped_per_job_and_names_never_appear(self):
        data = report([job(wait_reasons={'Draining for aged waiter': 1801, 'Live CPU usage': 1801}),
                       job(wait_reasons={'Exclusive job private Live CPU usage has priority': 1800,
                                         'Sampling CPU': 1800})])
        self.assertEqual({'cpu': .5, 'older_waiter': .5, 'exclusive': .5, 'other': .5, 'unclassified': 0.},
                         data['queue_hours_by_reason'])
        self.assertNotIn('private', json.dumps(data))

    def test_bad_line_does_not_silently_drop_the_rest_of_a_file(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp, 'input.jsonl')
            path.write_text(json.dumps(job()) + '\n{private')
            with self.assertRaisesRegex(ValueError, 'Invalid telemetry in input.jsonl at line 2'):
                report(jobs([path], [Path('/checkout')]))
