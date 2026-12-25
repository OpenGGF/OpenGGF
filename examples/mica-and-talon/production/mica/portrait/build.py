#!/usr/bin/env python3
"""Purpose: Build MICA's solo and both layers of the MICA and TALON team portrait.
Inputs: native rows and shared palettes, pinned save mappings/Misc.kos (review only).
Origin: MICA design lane, 2026-11-08. Run from repository root; no Java.
"""
import argparse, importlib.util, json
from pathlib import Path
from PIL import Image, ImageDraw
HERE=Path(__file__).resolve().parent
ART=HERE.parent
ROOT=HERE.parents[4]
def load(name,path):
 s=importlib.util.spec_from_file_location(name,path);m=importlib.util.module_from_spec(s);s.loader.exec_module(m);return m
r=load('round5',ART/'wave3/round5.py');b=r.b


def kos(path):
 data=path.read_bytes();pos=0;bits=0;left=0;out=bytearray()
 def byte():
  nonlocal pos
  v=data[pos];pos+=1;return v
 def refill():
  nonlocal bits,left
  bits=byte()|byte()<<8;left=16
 def bit():
  nonlocal bits,left
  v=bits&1;bits>>=1;left-=1
  if left==0:refill()
  return v
 refill()
 while True:
  if bit():out.append(byte());continue
  if bit():
   lo=byte();hi=byte();distance=8192-(((hi&248)<<5)|lo);count=hi&7
   if count:count+=2
   else:
    count=byte()+1
    if count==1:break
    if count==2:continue
  else:
   count=2+2*bit()+bit();distance=256-byte()
  for _ in range(count):out.append(out[-distance] if distance<=len(out) else 0)
 return bytes(out)


def pixels(source, frame):
    # Keep full-width rows. The two native solo pieces narrow below the waist.
    width, height = frame['dimensions']
    rows = source['rows']
    if (source['native_dimensions'] != [width, height] or len(rows) != height
            or any(len(row) != width for row in rows)):
        raise ValueError('Portrait requires full-width rows at the recorded size')
    return ''.join(rows)


def team_layers(source, team):
    # One drawing, one origin and two private sets of 15 opaque colours.
    grid = pixels(source, team)
    symbols = ''.join(layer['symbols'] for layer in team['layers'])
    if (len(team['layers']) != 2 or any(len(layer['symbols']) != 15 for layer in team['layers'])
            or len(set(symbols)) != 30 or '.' in symbols or set(grid) - set(symbols + '.')):
        raise ValueError('Team portrait requires two distinct palette alphabets')
    layers = []
    for layer in team['layers']:
        palette = json.loads((HERE / layer['palette']).read_text())['colors']
        sprite = b.indexed(tuple(team['dimensions']), palette)
        indices = {c: i for i, c in enumerate(layer['symbols'], 1)}
        sprite.putdata([indices.get(c, 0) for c in grid])
        layers.append(sprite)
    return layers


def install(sprite, frame, path, check):
    x, y = frame['hotspot']
    binding = f"{frame.get('bank', 'portrait')} {frame['id']} {path.name} {x} {y}"
    if binding not in path.with_name('s3k-frames.txt').read_text().splitlines():
        raise SystemExit(f'{path.name} binding disagrees with portrait.yaml')
    if check:
        with Image.open(path) as installed:
            if (installed.mode != 'P' or installed.size != sprite.size
                    or installed.info.get('transparency') != 0
                    or installed.getpalette()[:48] != sprite.getpalette()[:48]
                    or installed.tobytes() != sprite.tobytes()):
                raise SystemExit(f'Rebuild {path.name} with this script')
    else:
        sprite.save(path, bits=4, transparency=0)
    print(f'{path.name} {sprite.size}, hotspot {(x, y)}, 16 colours')


def sheets(dest, sprite, solo, layers, team, native_pair, native_solo):
    dest.mkdir(parents=True, exist_ok=True)
    sheet = Image.new('RGB', (192, 192), '#969696')

    def place(image, x, y):
        rgba = image.convert('RGBA')
        sheet.paste(rgba, (x, y), rgba)

    x, y = team['hotspot']
    for layer in reversed(layers):
        place(layer, 48 - x, 48 - y)
    x, y = solo['hotspot']
    place(sprite, 48 - x, 144 - y)
    place(native_pair, 96, 0)
    place(native_solo, 96, 96)
    for i, label in enumerate(('MICA + TALON', 'Sonic + Tails', 'MICA', 'Sonic')):
        ImageDraw.Draw(sheet).text((48 + i % 2 * 96, 64 + i // 2 * 96), label, anchor='mm', fill='black')
    for scale in (1, 4):
        sheet.resize((sheet.width * scale, sheet.height * scale), Image.Resampling.NEAREST).save(
            dest / f'portrait-{scale}x.png')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='check the installed PNGs without writing them')
    parser.add_argument('--review', type=Path, help='write optional comparison sheets outside the mod')
    parser.add_argument('--skdisasm', type=Path, default=ROOT / 'docs/skdisasm')
    args = parser.parse_args()
    manifest = json.loads((HERE / 'portrait.yaml').read_text())
    sources = json.loads((HERE / 'native-pose.json').read_text())['images']
    solo, = manifest['frames']
    sprite = b.indexed(tuple(solo['dimensions']))
    sprite.putdata([int(c, 16) for c in pixels(sources['portrait'], solo)])
    install(sprite, solo, HERE / solo['file'], args.check)
    team = manifest['team']
    layers = team_layers(sources['team'], team)
    for image, layer in zip(layers, team['layers'], strict=True):
        install(image, team, HERE / layer['file'], args.check)
    if args.review:
        menu = args.skdisasm.resolve() / 'General/Save Menu'
        maps = r.mapping(menu / 'Map - Save Screen General.asm', 'Map_SaveScreen_')
        raw = kos(menu / 'Kosinski Art/Misc.kos')
        colors = b.pal(menu / 'Palettes/Chars.bin')
        sheets(args.review, sprite, solo, layers, team, b.native(maps[4][1], raw, colors),
               b.native(maps[5][1], raw, colors))


if __name__ == '__main__':
    main()
