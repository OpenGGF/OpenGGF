#!/usr/bin/env python3
"""Purpose: verify native frame palette, alpha, geometry and handoff contracts.
Inputs: art root containing frames.yaml, palette.yaml and a local or production recipe.
Origin: 2026-11-08 original-character mod W7; deliberately avoids Java/ROM builds.
"""
import argparse
import hashlib
import json
import tempfile
from collections import Counter
from pathlib import Path
from PIL import Image
from pipeline import LEVELS, build, remove_background


def verify(root):
    manifest=json.loads((root/'frames.yaml').read_text())
    palette=json.loads((root/'palette.yaml').read_text())['colors']
    expected=sum(palette,[])
    source = root
    if not (root/'recipe.json').is_file() and root.name == 'sheet' and root.parent.parent.name == 'art':
        source = root.parents[2]/'production'/root.parent.name
    core_path = source/'native-pose-core.json'
    core = json.loads(core_path.read_text())['frames'] if core_path.exists() else {}
    assert all(v in LEVELS for c in palette for v in c)
    ids=set()
    counts=Counter()
    for f in manifest['frames']:
        assert f['id'] not in ids, f['id']
        ids.add(f['id'])
        im=Image.open(root/f['file'])
        assert im.mode=='P' and im.info['transparency']==0, f['id']
        assert im.getpalette()[:48]==expected, f['id']
        data=tuple(im.get_flattened_data() if hasattr(im,'get_flattened_data') else im.getdata())
        assert max(data)<16 and (any(data) or f['id']=='variant-blank'), f['id']
        assert set(im.convert('RGBA').getchannel('A').get_flattened_data() if hasattr(im,'get_flattened_data') else im.convert('RGBA').getchannel('A').getdata()) <= {0,255}
        provenance = core.get(f['id'], {})
        if 'alias' in provenance:
            provenance = core[provenance['alias']]
        # Historical sheets use uniform ink. Native-style reductions may use
        # selective material-shadow contours instead (recorded in provenance).
        boundary = []
        for y in range(im.height):
            for x in range(im.width):
                if im.getpixel((x,y)) and any(not (0<=a<im.width and 0<=b<im.height) or im.getpixel((a,b))==0 for a,b in ((x-1,y),(x+1,y),(x,y-1),(x,y+1))):
                    boundary.append(im.getpixel((x,y)))
                    if provenance.get('outline_mode') != 'material':
                        assert im.getpixel((x,y))==1,(f['id'],x,y)
        if provenance.get('outline_mode') == 'material':
            assert len(set(boundary))>1, (f['id'],'uniform sticker contour')
            assert boundary.count(1)<len(boundary)/2, (f['id'],'dominant ink contour')
        if 'source_asset' in provenance:
            assert hashlib.sha256((source/provenance['source_asset']).read_bytes()).hexdigest()==provenance['source_sha256'], f['id']
        if 'native_size' in provenance:
            geometry=provenance.get('geometry_reference',provenance['reference'])
            assert list(im.size)==geometry['size'], f['id']
            assert f['hotspot']==geometry['hotspot'], f['id']
        elif f['animation'] in ('WAIT','WALK') and f['angle_set']=='flat':
            assert (im.height in ((39,40) if f['animation']=='WAIT' else (39,))
                    and im.height-f['hotspot'][1]==19),f['id']
        if f['animation']=='ROLL' and 'native_size' not in provenance:
            assert im.size==(29,29) and f['hotspot']==[14,14],f['id']
        counts[f['animation']]+=1
    assert counts['WALK']==32 and counts['RUN']==16
    required={'WAIT','WALK','RUN','ROLL','SPINDASH','PUSH','DUCK','LOOK_UP','SKID','STOP','SPRING','BALANCE','HURT','DEATH','DROWN','GET_AIR','HANG'}
    strikes = {'HOMING_DIVE', 'HOMING_DIVE_FORWARD', 'HOMING_DIVE_FORWARD_UP',
               'HOMING_DIVE_UP', 'HOMING_DIVE_FORWARD_DOWN', 'HOMING_DIVE_DOWN'}
    assert required <= set(counts) <= required | strikes | {'NATIVE_POSE'}
    assert strikes & set(counts)
    # Flood-fill removal must not erase an enclosed eye-white pixel of same colour.
    test=Image.new('RGBA',(5,5),'white')
    for x,y in ((1,1),(2,1),(3,1),(1,2),(3,2),(1,3),(2,3),(3,3)):
        test.putpixel((x,y),(0,0,0,255))
    keyed=remove_background(test,[255,255,255])
    assert keyed.getpixel((0,0))[3]==0 and keyed.getpixel((2,2))[3]==255
    def hashes(directory):
        return {p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in (directory/'frames').glob('*.png')}
    before = hashes(root)
    with tempfile.TemporaryDirectory() as directory:
        rebuilt = Path(directory)
        build(source/'recipe.json', output=rebuilt)
        after = hashes(rebuilt)
        changed = sorted(name for name in before.keys() | after.keys() if before.get(name) != after.get(name))
        assert not changed, f'Recipe did not reproduce committed frames byte-for-byte: {changed}'
    assert len(before)==len(ids),'Stale frame files'
    print('PASS: palette, binary alpha, ink outline, geometry, core coverage, key removal, deterministic rebuild')
    print(dict(sorted(counts.items())))


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('root',type=Path)
    verify(p.parse_args().root.resolve())
