"""Compare gameplay sprites and optionally the full Sonic 1 Green Hill Act 3 picture.

Inputs are GPGX lossless PNGs, VRAM, CRAM and end-of-update RAM named by replay
row, plus 320x224 OpenGGF full and tiles-only lossless PNGs and a states.csv.
Native PNGs include GPGX's overscan. The RAM snapshots start at $D000 and append
the prepared SAT at offset $2000; the published SAT is at VRAM $F800. Engine
states.csv begins with row, x, y, yspeed, gspeed, camera_x, camera_y, with the
row in decimal and the state values in hexadecimal. Requires Pillow and NumPy.
Origin: 2026-12-03 GHZ3 matched-section audit, adapted from its sprite_audit.py.
"""

import argparse
from collections import Counter
import csv
from pathlib import Path

import numpy as np
from PIL import Image


SCORE = np.s_[6:22, 13:122]


CATEGORIES = (
    "Sonic", "Eggman ship", "Eggman face", "Eggman exhaust", "Chain and ball",
    "Explosion", "Capsule", "Other sprite",
)


def image(path):
    return np.asarray(Image.open(path).convert('RGB'))


def quantize(rgb, step):
    c = np.rint(rgb / step).astype(np.uint16)
    return (c[..., 0] << 6) | (c[..., 1] << 3) | c[..., 2]


def native_category(tile, x):
    if 0x780 <= tile < 0x797:
        return 1
    if (0x6CA <= tile < 0x780 or 0x7D4 <= tile <= 0x7D8) and x < 125:
        return 9
    if 0x400 <= tile < 0x46C:
        start = tile - 0x400
        if start in {0xA, 0xC, 0x10, 0x1C, 0x28, 0x2C}:
            return 2
        if start in {0x2D, 0x31}:
            return 4
        return 3
    if tile in {0x52A, 0x52D, 0x539}:
        return 4
    if tile in {0x380, 0x46C, 0x470, 0x3AA, 0x3B3, 0x3BC, 0x3C5, 0x3CE}:
        return 5
    if 0x5A0 <= tile < 0x600:
        return 6
    if 0x49D <= tile <= 0x4EC:
        return 7
    return 8


def read_native(stem, endian):
    vram = np.fromfile(stem.with_suffix('.vram'), np.uint8)
    cram = np.fromfile(stem.with_suffix('.cram'), np.uint8)
    if endian == 'little':
        vram = vram.reshape(-1, 2)[:, ::-1].ravel()
        cram = cram.reshape(-1, 2)[:, ::-1].ravel()
    cram = cram.view('>u2')
    colors = ((cram >> 1) & 7) << 6 | ((cram >> 5) & 7) << 3 | ((cram >> 9) & 7)
    sat = vram[0xF800:0xFA80].view('>u2').reshape(80, 4)
    patterns = np.stack((vram >> 4, vram & 15), axis=1).reshape(2048, 8, 8)
    return sat, colors, patterns


def decode(stem, endian, image_q):
    sat, colors, patterns = read_native(stem, endian)
    visible = np.zeros((224, 320), dtype=np.uint8)
    # SAT links run front to back. Only count a sprite as displayed where
    # its opaque pattern color equals the actual output pixel.
    visited = set()
    i = 0
    while i not in visited and i < 80:
        visited.add(i)
        yw, size_link, attr, xw = (int(v) for v in sat[i])
        x, y = (xw & 511) - 128, (yw & 511) - 128
        w, h = ((size_link >> 10) & 3) + 1, ((size_link >> 8) & 3) + 1
        tile = attr & 2047
        cat = native_category(tile, x)
        if x < 320 and x + w * 8 > 0 and y < 224 and y + h * 8 > 0:
            indices = patterns[(tile + np.arange(w * h)) % 2048]
            piece = indices.reshape(w, h, 8, 8).transpose(1, 2, 0, 3).reshape(h * 8, w * 8)
            if attr & 0x800:
                piece = piece[:, ::-1]
            if attr & 0x1000:
                piece = piece[::-1]
            x1, y1, x2, y2 = max(x, 0), max(y, 0), min(x + w*8, 320), min(y + h*8, 224)
            piece = piece[y1 - y:y2 - y, x1 - x:x2 - x]
            rgb = colors[((attr >> 9) & 0x30) + piece]
            window = np.s_[y1:y2, x1:x2]
            opaque = piece != 0
            visible[window][opaque & (visible[window] == 0) & (image_q[window] == rgb)] = cat
        i = size_link & 127
    return visible


def linked_entries(table):
    entries = []
    slot = 0
    seen = set()
    while slot < 80 and slot not in seen:
        seen.add(slot)
        entry = table[8 * slot:8 * slot + 8]
        entries.append(entry)
        slot = entry[3] & 0x7F
    return entries


def compare(native, engine, rows, endian, full_picture=False):
    with (native / "frames.csv").open() as stream:
        native_states = {int(row["row"]): row for row in csv.DictReader(stream)}
    with (engine / "states.csv").open() as stream:
        engine_states = {int(row[0]): [int(value, 16) for value in row[1:7]]
                         for row in csv.reader(stream)}
    for row in rows:
        state = native_states[row]
        next_state = native_states[row + 1]
        if (state["lag"] != "0" or next_state["lag"] != "0"
                or int(next_state["movie"]) != int(state["movie"]) + 1):
            raise ValueError(f"Nonconsecutive native pictures at row {row}")
        keys = ("x", "y", "yspeed", "gspeed", "camera_x", "camera_y")
        if engine_states[row] != [int(state[key], 16) for key in keys]:
            raise ValueError(f"RAM and engine state do not register at row {row}")

        stem = native / f"{row + 1:05}"
        published_table = stem.with_suffix(".vram").read_bytes()[0xF800:0xFA80]
        if endian == "little":
            published_table = np.frombuffer(published_table, dtype=np.uint8).reshape(-1, 2)[:, ::-1].tobytes()
        prepared_table = (native / f"{row:05}.ram").read_bytes()[0x2000:0x2280]
        if linked_entries(published_table) != linked_entries(prepared_table):
            raise ValueError(f"Published SAT does not match prior object pass at row {row}")

        native_rgb = image(stem.with_suffix(".png"))[8:232, 14:334]
        engine_rgb = image(engine / "full" / f"{row:05}.png")
        if native_rgb.shape != (224, 320, 3) or engine_rgb.shape != native_rgb.shape:
            raise ValueError(f"Unexpected active picture dimensions at row {row}")
        native_colors = quantize(native_rgb, 34)
        engine_colors = quantize(engine_rgb, 255 / 7)
        tile_colors = quantize(image(engine / "tiles" / f"{row:05}.png"), 255 / 7)
        native_visible = decode(stem, endian, native_colors)
        native_visible[SCORE] = 0  # Same SCORE exclusion as the original audit.
        native_mask = (native_visible != 0) & (native_visible != 9)
        engine_mask = (engine_colors != tile_colors) & (native_visible != 9)
        engine_mask[SCORE] = False
        engine_mask[22:54, 13:104] = False  # Time/rings.
        engine_mask[199:224, 10:67] = False  # Lives.
        different = engine_colors != native_colors

        result = {
            "row": row,
            "native_movie_frame": int(next_state["movie"]),
            "sprite_pixels_differing": int(np.count_nonzero(different & (native_mask | engine_mask))),
            "native_mask_pixels_differing": int(np.count_nonzero(different & native_mask)),
            "engine_pixels_outside_native_sprites": int(np.count_nonzero(
                different & engine_mask & (native_visible == 0))),
        }
        for category, name in enumerate(CATEGORIES, start=1):
            result[name] = int(np.count_nonzero(different & (native_visible == category)))
        if full_picture:
            different[SCORE] = False
            result["full_picture_pixels_differing"] = int(np.count_nonzero(different))
        yield result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("native", type=Path)
    parser.add_argument("engine", type=Path)
    parser.add_argument("--first", required=True, type=int)
    parser.add_argument("--last", required=True, type=int, help="Last row, inclusive")
    parser.add_argument("--vram-endian", choices=("big", "little"), required=True)
    parser.add_argument("--full-picture", action="store_true",
                        help="Also compare the complete picture with only SCORE masked; exit 1 on differences")
    parser.add_argument("--out", required=True, type=Path)
    args = parser.parse_args()
    if args.first > args.last:
        parser.error("first row must precede or equal last row")

    results = list(compare(args.native, args.engine, range(args.first, args.last + 1),
                           args.vram_endian, args.full_picture))
    differing_rows = Counter(key for result in results for key, count in result.items()
                             if count and key not in ("row", "native_movie_frame"))
    with args.out.open("w") as stream:
        writer = csv.DictWriter(stream, fieldnames=list(results[0]))
        writer.writeheader()
        writer.writerows(results)
    for key in list(results[0])[2:]:
        print(f"{key}: {differing_rows[key]}/{len(results)} rows")
    return int(differing_rows["full_picture_pixels_differing"] > 0)


if __name__ == "__main__":
    raise SystemExit(main())
