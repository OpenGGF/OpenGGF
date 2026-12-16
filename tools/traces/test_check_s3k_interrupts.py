"""Synthetic controls for the native S3K interrupt comparison from the December 2026 audit."""

import contextlib
import gzip
import importlib.util
import io
import json
import tempfile
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location(
    'check_s3k_interrupts', Path(__file__).with_name('check_s3k_interrupts.py'))
tool = importlib.util.module_from_spec(spec)
spec.loader.exec_module(tool)


class InterruptComparisonTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.capture = Path(temporary.name) / 'capture'
        self.saved = Path(temporary.name) / 'renamed'
        self.source = self.capture / 'member'
        self.source.mkdir(parents=True)
        self.saved.mkdir()
        self.meta = dict(game='s3k', trace_schema=5, trace_profile='complete_run', segment_index=1,
                         source_bk2='sample.bk2', bk2_frame_offset=100, trace_frame_count=3,
                         aux_schema_extras=[tool.PARTIAL])
        self.partial = dict(event=tool.PARTIAL, frame=1, partial_frame=0, vint_return_pc=0x24760)
        self.hold = dict(event=tool.HOLD, raw_frame=2, vint_return_pc=0x1AB04)
        for directory in (self.source, self.saved):
            self.write(directory, 'metadata.json', self.meta)
            self.write(directory, 'aux_state.jsonl', self.partial)
            self.write(directory, 'hardware_timing.jsonl', self.hold)
        physics = b'frame,x\n0,5\n1,7\n2,3\n'
        (self.source / 'physics.csv').write_bytes(physics)
        (self.saved / 'physics.csv.gz').write_bytes(gzip.compress(physics))

    @staticmethod
    def write(directory, name, *rows):
        (directory / name).write_bytes(b''.join(json.dumps(row).encode() + b'\n' for row in rows))

    def compare(self):
        self.rows = io.StringIO()
        with contextlib.redirect_stdout(self.rows), contextlib.redirect_stderr(io.StringIO()):
            return tool.compare(self.capture, [self.saved])

    def test_matches_renamed_window_and_preserves_both_clocks(self):
        self.assertTrue(self.compare())
        self.assertIn('partial_object_pass\t1\t101\t0x24760', self.rows.getvalue())
        self.assertIn('s3k_level_loop_module_hold\t2\t102\t0x1AB04', self.rows.getvalue())

    def test_omitted_partial_still_detected_when_capability_removed(self):
        self.write(self.saved, 'aux_state.jsonl')
        with self.assertRaisesRegex(ValueError, 'capability'):
            self.compare()
        self.write(self.saved, 'metadata.json', dict(self.meta, aux_schema_extras=[]))
        self.assertFalse(self.compare())

    def test_detects_missing_and_extra_holds_and_changed_return_address(self):
        self.write(self.saved, 'hardware_timing.jsonl')
        self.assertFalse(self.compare())
        self.write(self.saved, 'hardware_timing.jsonl', dict(self.hold, raw_frame=0), self.hold)
        self.assertFalse(self.compare())
        self.write(self.saved, 'hardware_timing.jsonl', dict(self.hold, vint_return_pc=0x1AB06))
        self.assertFalse(self.compare())

    def test_rejects_duplicate_rows_wrong_window_and_mismatched_physics(self):
        self.write(self.saved, 'aux_state.jsonl', self.partial, self.partial)
        with self.assertRaisesRegex(ValueError, 'unordered'):
            self.compare()
        self.write(self.saved, 'aux_state.jsonl', self.partial)
        for changed in (dict(bk2_frame_offset=101), dict(source_bk2='other.bk2'), dict(segment_index=2)):
            self.write(self.saved, 'metadata.json', dict(self.meta, **changed))
            with self.assertRaisesRegex(ValueError, 'differ'):
                self.compare()
        self.write(self.saved, 'metadata.json', self.meta)
        (self.saved / 'physics.csv.gz').write_bytes(gzip.compress(b'different\n'))
        with self.assertRaisesRegex(ValueError, 'physics'):
            self.compare()


if __name__ == '__main__':
    unittest.main()
