"""Offline poll comparison must not seek across a mismatching input."""

import importlib.util
import io
import json
import tempfile
import unittest
from pathlib import Path


SPEC = importlib.util.spec_from_file_location(
    'compare_s3k_run_polls', Path(__file__).with_name('compare_s3k_run_polls.py'))
polls = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(polls)


class MoviePollComparisonTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.run_dir = Path(temp.name)
        run = dict(game='s3k', trace_schema=5, source_bk2='test.bk2')
        members = []
        for i, name in enumerate(('a', 'b')):
            member = dict(dir=name, kind='level', trace_profile='complete_run',
                          bk2_frame_offset=100 + i * 2, trace_frame_count=1)
            members.append(member)
            folder = self.run_dir / name
            folder.mkdir()
            (folder / 'metadata.json').write_text(json.dumps(dict(run, **member, segment_index=i)))
            columns = ','.join('player_' + key for key in polls.FIELDS.values())
            (folder / 'physics.csv').write_text(
                f'frame,vblank_counter,rings,player_present,sidekick_present,{columns}\n'
                '0,0004,5,1,0,10,20,FF00,0,0,0080,0100,0,1,0\n')
        (self.run_dir / 'run_manifest.json').write_text(json.dumps(dict(run, segments=members)))
        keys = list(polls.FIELDS)
        columns = keys + ['partner' + key[0].upper() + key[1:] for key in keys]
        self.header = 'poll,next,sourcePending,postPending,paused,vint,rings,' + ','.join(columns) + '\n'
        sample = ',false,false,false,65540,5,16,32,-256,0,0,128,256,0,1,0' + ',' * 10 + '\n'
        self.log = ('100,101' + sample + '101,101' + sample.replace('false', 'true', 1)
                    + '102,103' + sample + '103,103' + sample)

    def compare(self, body):
        return polls.compare(self.run_dir, io.StringIO(self.header + body))

    def test_one_bit_fraction_drift_is_reported_on_its_own_input(self):
        self.assertEqual(dict(rows=2, player=2, sidekick=0, handoffs=1, paused=0), self.compare(self.log))
        with self.assertRaisesRegex(ValueError, 'input 100 xSub'):
            self.compare(self.log.replace(',128,', ',129,', 1))

    def test_missing_handoff_duplicate_poll_and_truncated_ending_fail(self):
        lines = self.log.splitlines(keepends=True)
        for body in (lines[:1] + lines[2:], lines[:1] + lines, lines[:-1], lines + lines[-1:]):
            with self.subTest(body=body), self.assertRaises(ValueError):
                self.compare(''.join(body))

    def test_pending_load_preserves_clock_coverage(self):
        with self.assertRaisesRegex(ValueError, 'input 100 interrupt counter'):
            self.compare(self.log.replace('false,false,false,65540', 'true,false,false,5', 1))


if __name__ == '__main__':
    unittest.main()
