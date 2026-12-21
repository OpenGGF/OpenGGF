#!/usr/bin/env python3
"""Render an example's original card composition (Python 3 + Pillow).

Each recipe lives next to its mod and names its own source material for the
palette and scene. Sprites keep their exact pixels at integer scale.
"""
import argparse
import json
import re
import runpy
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
WIDTH, HEIGHT = 124, 76
FONT_SOURCE = ROOT / "src/main/java/com/openggf/graphics/MenuGlyphs.java"
HUB_COLUMNS = [0, 1, 3, 5, 6]


def load_face():
    """Read the hub's authored capitals and expand them as MenuGlyphs.fullRow does."""
    masks = re.findall(r"""glyph\('([A-Z0-9.& ]|\\')', "([0-9A-F]+)"\);""", FONT_SOURCE.read_text())
    face = {}
    for character, mask in masks:
        points = {(x + stroke, y) for y, bits in enumerate(bytes.fromhex(mask))
                  for i, x in enumerate(HUB_COLUMNS) if bits & (16 >> i) for stroke in (0, 1)}
        if points:
            left = min(x for x, _ in points)
            face[character[-1]] = (max(x for x, _ in points) - left + 2,
                               sorted((x - left, y) for x, y in points))
    face[" "] = (4, [])
    return face


def wordmark(draw, face, lines, palette, top):
    for line, scale, ink in lines:
        width = sum(face[c][0] for c in line) * scale - scale
        if width > WIDTH - 8:
            raise ValueError(f"Wordmark too wide: {line}")
        left = (WIDTH - width) // 2
        for shadow in (True, False):
            x = left + int(shadow)
            for c in line:
                advance, points = face[c]
                for sx, sy in points:
                    y = top + sy * scale + int(shadow) * 2
                    color = palette["shadow"] if shadow else palette[ink]
                    draw.rectangle((x + sx * scale, y, x + (sx + 1) * scale - 1, y + scale - 1), color)
                x += advance * scale
        top += 7 * scale + 5


def text_sprite(path, name):
    """Read the mod's shipped TextArt palette and sprite rows."""
    colors = {}
    rows = []
    mode = ""
    for line in path.read_text().splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        if line == "palette" or line.startswith("sprite "):
            if rows:
                break
            mode = line
        elif mode == "palette":
            key, rgb, *opacity = line.split()
            colors[key] = tuple(bytes.fromhex(rgb)) + (int(opacity[0]) if opacity else 255,)
        elif mode == "sprite " + name:
            rows.append(line)
    if not rows:
        raise ValueError(f"{name} not found in {path}")
    image = Image.new("RGBA", (max(map(len, rows)), len(rows)))
    for y, row in enumerate(rows):
        for x, symbol in enumerate(row):
            image.putpixel((x, y), colors[symbol])
    return image


def composition(mod, spec):
    palette = spec["palette"]
    im = Image.new("RGB", (WIDTH, HEIGHT), palette["background"])
    if crop := spec.get("clover_valley"):
        terrain = runpy.run_path(str(mod / "tools/generate_clover_valley.py"))
        fg, bg = terrain["render"](*terrain["build_cells"]())
        x, y = crop
        for row in range(32, HEIGHT):
            for col in range(WIDTH):
                ink = fg[y + row - 32][x + col]
                word = terrain["LINE2"][ink] if ink else terrain["LINE3"][bg[y + row - 32][x + col]]
                im.putpixel((col, row), terrain["rgb"](word))
    draw = ImageDraw.Draw(im)
    for rect in spec.get("rectangles", []):
        *bounds, key = rect
        draw.rectangle(bounds, palette[key])
    for polygon in spec.get("polygons", []):
        *points, key = polygon
        draw.polygon([tuple(point) for point in points], palette[key])
    for ellipse in spec.get("ellipses", []):
        *bounds, key = ellipse
        draw.ellipse(bounds, palette[key])
    for line in spec.get("lines", []):
        *points, key, width = line
        draw.line([tuple(point) for point in points], fill=palette[key], width=width)
    for sprite in spec.get("images", []):
        source = mod / sprite["source"]
        if "name" in sprite:
            image = text_sprite(source, sprite["name"])
        else:
            with Image.open(source) as png:
                image = png.convert("RGBA")
            image = image.crop(image.getbbox())
        scale = sprite.get("scale", 1)
        if scale != 1:
            image = image.resize((image.width * scale, image.height * scale), Image.Resampling.NEAREST)
        im.paste(image, tuple(sprite["at"]), image)
    if sprite := spec.get("sprite"):
        source = (mod / sprite["source"]).read_text()
        pixels = re.findall(r'"([.kwYFf]{16})"', source)
        if len(pixels) != 13:
            raise ValueError("The watering-can source sprite changed shape")
        ox, oy = sprite["at"]
        for y, row in enumerate(pixels):
            for x, value in enumerate(row):
                if value != ".":
                    draw.rectangle((ox + x * 2, oy + y * 2, ox + x * 2 + 1, oy + y * 2 + 1),
                                   sprite["colors"][value])
    wordmark(draw, load_face(), spec["wordmark"], palette, spec["top"])
    return im


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mod", type=Path, help="mod folder containing card-art.json")
    args = parser.parse_args()
    mod = args.mod.resolve()
    spec = json.loads((mod / "card-art.json").read_text())
    output = mod / "src/main/resources" / spec["output"]
    output.parent.mkdir(parents=True, exist_ok=True)
    composition(mod, spec).save(output, optimize=True)
    print(output.relative_to(ROOT))


if __name__ == "__main__":
    main()
