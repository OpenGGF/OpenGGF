"""Keep physical comparisons independent from completed-step diagnostics."""

import importlib.util
import io
import tempfile
import unittest
from pathlib import Path


SPEC = importlib.util.spec_from_file_location(
    'compare_s3k_run_rings', Path(__file__).with_name('compare_s3k_run_rings.py'))
rings = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(rings)


class TestMovingRings(unittest.TestCase):
    @staticmethod
    def samples(rows):
        return rings.cartridge(io.StringIO(rings.HEADER + '\n' + '\n'.join(rows)))

    def test_interrupted_pass_still_fails_the_physical_comparison(self):
        samples = self.samples([
            '0,1,0,0,,,,,,,,,,',
            '1,2,1,0,19,40,70,-40,100,0,512,2,4,108106',
            '2,3,1,0,19,40,70,-40,100,256,512,2,4,108106',
            '3,4,2,1,19,40,70,-40,100,256,512,4,4,108106'])
        motion = '19 40 70 -40 100 256 512'
        polls = iter([dict(poll=i, level=tick, movingRings=state)
                      for i, tick, state in [(1, 1, motion), (2, 1, motion), (3, 2, '')]])
        result = rings.compare(samples, polls, 4)
        self.assertEqual((1, 19), result['input']['first'][0][:2])
        self.assertEqual(1, result['input']['differences'])
        self.assertEqual(2, result['input']['samples'])
        self.assertEqual(dict(samples=1, differences=0, first=[]), result['step'])

    def test_slots_are_not_reassigned_and_duplicate_slots_are_rejected(self):
        sample = '0,1,0,0,19,40,70,-40,100,0,512,2,4,108106'
        polls = iter([dict(poll=0, level=0, movingRings='18 40 70 -40 100 0 512')])
        result = rings.compare(self.samples([sample]), polls, 1)
        self.assertEqual(2, result['step']['differences'])
        with self.assertRaisesRegex(ValueError, 'invalid native slot'):
            list(self.samples([sample, sample]))
        with self.assertRaisesRegex(ValueError, 'invalid engine slot'):
            rings.engine('18 40 70 -40 100 0 512 ' * 2)

    def test_missing_inputs_and_wrong_movie_fail_closed(self):
        with self.assertRaisesRegex(ValueError, 'inconsistent native'):
            list(self.samples(['1,1,0,0,,,,,,,,,,']))
        with tempfile.TemporaryDirectory() as folder:
            movie, log, data = [Path(folder) / key for key in ('movie', 'probe', 'rings')]
            movie.write_bytes(b'original')
            data.write_bytes(b'measurement')
            log.write_text('s3k ROM SHA1 CFBF98C36C776677290A872547AC47C53D2761D6 '
                           f'BK2 SHA256 {rings.sha256(movie)} inputs 1\n'
                           f'Rings SHA256 {rings.sha256(data)}\nCompleted 1 inputs, last mode 0x0C\n')
            self.assertEqual(1, rings.verify_capture(movie, log, data))
            movie.write_bytes(b'changed')
            with self.assertRaisesRegex(ValueError, 'identity'):
                rings.verify_capture(movie, log, data)


if __name__ == '__main__':
    unittest.main()
