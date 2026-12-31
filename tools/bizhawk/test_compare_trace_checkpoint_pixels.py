"""Checkpoint selection, including real frame numbers across a lag gap."""
import gzip
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from unittest.mock import patch

from PIL import Image

import compare_trace_checkpoint_pixels as checkpoints


class CheckpointSelectionTest(unittest.TestCase):
    def test_regular_surveys_fit_one_command_and_irregular_surveys_stay_bounded(self):
        with patch.object(checkpoints.subprocess, 'run') as run:
            checkpoints.extract('engine.mkv', [], Path('.'))
            run.assert_not_called()
            checkpoints.extract('engine.mkv', range(0, 180_000, 10), Path('.'))
            self.assertEqual(1, run.call_count)
            run.reset_mock()
            frames = [3 * i + i % 2 for i in range(4_000)]
            checkpoints.extract('engine.mkv', frames, Path('.'))
            self.assertGreater(run.call_count, 1)
            selected = 0
            for call in run.call_args_list:
                cmd = call.args[0]
                self.assertLess(len(cmd[cmd.index('-vf') + 1]), 25_000)
                selected += int(cmd[cmd.index('-frames:v') + 1])
            self.assertEqual(len(frames), selected)

    @unittest.skipUnless(shutil.which('ffmpeg'), 'requires FFmpeg')
    def test_lag_duplicates_and_sparse_rows_keep_their_frame_numbers(self):
        with tempfile.TemporaryDirectory(suffix='-survey-100%') as temp:
            root = Path(temp)
            movie = root / 'test.mkv'
            # A lossless eight-pixel square with the frame number in its red channel.
            subprocess.run(['ffmpeg', '-loglevel', 'error', '-f', 'rawvideo', '-pix_fmt', 'bgr0',
                            '-s', '8x8', '-r', '60', '-i', '-', '-c:v', 'ffv1', '-threads:v', '1', str(movie)],
                           input=b''.join(bytes((0, 0, n, 0)) * 64 for n in range(170)), check=True)
            with gzip.open(root / 'physics.csv.gz', 'wt') as data:
                data.write('lag_counter\n')
                for n in range(180):
                    data.write('0001\n' if n in (5, 34, 81) else '0000\n')
            rows = [176, 3, 3, 5, *range(0, 137, 2), 150]
            mapping = checkpoints.row_map(root, rows)
            self.assertIsNone(mapping[5])
            self.assertIsNone(mapping[34])
            self.assertEqual(147, mapping[150])
            expected = {n - sum(gap < n for gap in (5, 34, 81))
                        for n in rows if n not in (5, 34, 81) and n <= 150}
            with patch.object(checkpoints.subprocess, 'run', wraps=subprocess.run) as run:
                checkpoints.extract(movie, [mapping[row] for row in rows if mapping[row] is not None], root)
            self.assertEqual(1, run.call_count)
            files = sorted(root.glob('n*.png'))
            self.assertEqual(sorted(expected), [int(path.stem[1:]) for path in files])
            for path in files:
                with Image.open(path) as image:
                    self.assertEqual((int(path.stem[1:]), 0, 0), image.convert('RGB').getpixel((0, 0)))
