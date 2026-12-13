#!/usr/bin/env python3
"""Check unscaled Boss Rush guide panels against test captures using Pillow.

Usage: python3 tools/modding/verify_boss_rush_panels.py target/diagnostics GALLERY.png [...]
Origin: OpenGGF playable-stop and native HUD gallery review, 2026-12-13.

Each panel must match a complete 320x224 or 426x224 PNG under boss-rush-*/
in the capture root. Only decoded RGB is compared. Captions, gaps, alpha,
scene order and capture freshness are outside this check. Use a capture
root from the run being documented. Other gallery layouts are unsupported.
"""

import argparse
import hashlib
import sys
from pathlib import Path

from PIL import Image

WIDTHS = (320, 426)
HEIGHT = 224
GAP = 6
FIRST_Y = 49
ROW_STEP = 273


def index_captures(root):
    captures = {}
    for path in root.glob("boss-rush-*/**/*.png"):
        with Image.open(path, formats=["PNG"]) as image:
            if image.width in WIDTHS and image.height == HEIGHT:
                digest = hashlib.sha256(image.convert("RGB").tobytes()).digest()
                captures[image.width, digest] = path
    if not captures:
        raise ValueError(f"{root}: no 320x224 or 426x224 Boss Rush captures")
    return captures


def verify_row(image, y, captures):
    # A row may alternate widths. Keep every valid boundary so even a
    # matching 320px prefix of a 426px picture cannot hide a missing panel.
    reached = {GAP: 0}
    for left in range(GAP, image.width):
        if left not in reached:
            continue
        for width in WIDTHS:
            right = left + width
            if right + GAP > image.width:
                continue
            pixels = image.crop((left, y, right, y + HEIGHT)).tobytes()
            path = captures.get((width, hashlib.sha256(pixels).digest()))
            if path is None:
                continue
            # Use the digest for lookup only. Compare the original RGB bytes.
            with Image.open(path, formats=["PNG"]) as source:
                if source.convert("RGB").tobytes() == pixels:
                    reached[right + GAP] = reached[left] + 1
    if image.width not in reached:
        raise ValueError(f"no complete RGB match at x={max(reached)}, y={y}")
    return reached[image.width]


def verify(path, captures):
    with Image.open(path, formats=["PNG"]) as source:
        rows, remainder = divmod(source.height - GAP, ROW_STEP)
        if rows < 1 or remainder or source.width < min(WIDTHS) + 2 * GAP:
            raise ValueError(f"unsupported gallery dimensions {source.size}")
        image = source.convert("RGB")
    return sum(verify_row(image, FIRST_Y + i * ROW_STEP, captures) for i in range(rows))


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("capture_root", type=Path)
    parser.add_argument("galleries", type=Path, nargs="+")
    args = parser.parse_args()
    try:
        captures = index_captures(args.capture_root)
    except (OSError, ValueError) as error:
        parser.error(str(error))
    failed = False
    for path in args.galleries:
        try:
            count = verify(path, captures)
            print(f"{path}: matched {count} unscaled RGB panels")
        except (OSError, ValueError) as error:
            print(f"{path}: {error}", file=sys.stderr)
            failed = True
    return int(failed)


if __name__ == "__main__":
    sys.exit(main())
