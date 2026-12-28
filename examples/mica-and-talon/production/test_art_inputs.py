"""Exercise the production scripts with copies of the shipped art, without native captures."""
import json
from pathlib import Path
import runpy
import shutil
import subprocess
import sys
import tempfile
import unittest

from PIL import Image

PROJECT = Path(__file__).resolve().parents[1]


class ArtInputs(unittest.TestCase):
    def test_ending_uses_the_calling_games_approved_rows(self):
        ending = PROJECT / 'production/mica/endings'
        builder = runpy.run_path(str(ending / 's1/build.py'))
        name = 'float-54.png'
        frame = json.loads((ending / 's2/native-pose.json').read_text())['frames'][name]
        result = builder['native_pose'](Image.new('P', frame['dimensions']), name, ending / 's2')
        self.assertEqual(bytes(int(c, 16) for row in frame['rows'] for c in row), result.tobytes())

    def test_continue_rebuild_writes_the_manifest_targets(self):
        with tempfile.TemporaryDirectory() as directory:
            project = Path(directory)
            scripts = project / 'production/mica/continue'
            shutil.copytree(PROJECT / 'production/mica/continue', scripts)
            art = project / 'art/mica'
            (art / 'sheet').mkdir(parents=True)
            (art / 'continue').mkdir()
            shutil.copy(PROJECT / 'art/mica/sheet/palette.yaml', art / 'sheet')
            rebuild = runpy.run_path(str(scripts / 'native_pose.py'))['rebuild']
            surface = rebuild('s3k')
            self.assertTrue(surface['frames'])
            for frame in surface['frames']:
                output = (scripts / frame['file']).resolve()
                self.assertEqual((art / 'continue').resolve(), output.parent)
                with Image.open(output) as image:
                    self.assertEqual(frame['dimensions'], list(image.size))

    def test_wink_uses_the_indexed_art_with_the_production_contract(self):
        subprocess.run([sys.executable, str(PROJECT / 'production/mica/titles/s3k_wink_continuity.py')],
                       check=True)


if __name__ == '__main__':
    unittest.main()
