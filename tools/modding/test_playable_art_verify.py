"""Verify complete handoffs without regenerating over the files under review."""
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

try:
    import PIL  # noqa: F401
except ModuleNotFoundError:
    raise unittest.SkipTest('Playable art tests require Pillow')

TOOLS = Path(__file__).resolve().parent / 'playable_art'


class VerifyHandoffTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.sheet = self.root / 'art/mica/sheet'
        self.sheet.mkdir(parents=True)
        colors = [[r, g, 0] for r in (0, 36, 73, 109) for g in (0, 36, 73, 109)]
        (self.sheet / 'palette.yaml').write_text(json.dumps({'colors': colors}))
        animations = ['WALK'] * 32 + ['RUN'] * 16 + (
            'WAIT ROLL SPINDASH PUSH DUCK LOOK_UP SKID STOP SPRING BALANCE HURT DEATH DROWN '
            'GET_AIR HANG HOMING_DIVE').split()
        frames = []
        for index, name in enumerate(animations):
            width, height = (29, 29) if name == 'ROLL' else (3, 39)
            anchor = [14, 14] if name == 'ROLL' else [1, 20]
            frames.append(dict(id=str(index), animation=name, order=index,
                               native_pixels=dict(rows=['1' * width] * height, anchor=anchor)))
        self.recipe = dict(palette='palette.yaml', frames=frames)
        self.path = self.sheet / 'recipe.json'
        self.path.write_text(json.dumps(self.recipe))
        subprocess.run([sys.executable, TOOLS / 'pipeline.py', self.path], check=True)

    def verify(self):
        return subprocess.run([sys.executable, TOOLS / 'verify.py', self.sheet],
                              capture_output=True, text=True)

    def test_no_source_assets_required(self):
        result = self.verify()
        self.assertEqual(0, result.returncode, result.stderr)

    def test_failed_comparison_leaves_local_frames_and_manifest_intact(self):
        self.check_changed_recipe(self.sheet)

    def test_checks_the_separate_production_recipe(self):
        source = self.root / 'production/mica'
        source.mkdir(parents=True)
        self.path.unlink()
        self.recipe['palette'] = '../../art/mica/sheet/palette.yaml'
        self.check_changed_recipe(source)

    def check_changed_recipe(self, source):
        (source / 'original').write_bytes(b'original')
        provenance = {'0': dict(source_asset='original', source_sha256=hashlib.sha256(b'original').hexdigest())}
        (source / 'native-pose-core.json').write_text(json.dumps(dict(frames=provenance)))
        self.recipe['frames'][0]['native_pixels']['rows'][1] = '121'
        (source / 'recipe.json').write_text(json.dumps(self.recipe))
        before = {p: p.read_bytes() for p in self.root.rglob('*') if p.is_file()}
        result = self.verify()
        self.assertNotEqual(0, result.returncode)
        for path, data in before.items():
            self.assertEqual(data, path.read_bytes(), str(path))
        self.assertEqual(set(before), {p for p in self.root.rglob('*') if p.is_file()})
        self.assertIn('Recipe did not reproduce', result.stderr)
