#!/usr/bin/env python3
"""Build both master title textures from the README logo (December 2026).

Run from the repository root with Python 3, Pillow and rsvg-convert. The game
uses only the PNGs. TitleScreenArt draws the smooth layers in the corner.
TitleStarfield uses the separate pixel sprites and speed lines.
"""
from copy import deepcopy
from io import BytesIO
from math import cos, sin, pi
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET

from PIL import Image, ImageFilter

SOURCE = Path("docs/assets/brand/openggf-logo-animated.svg")
OUTPUT = Path("src/main/resources/titlescreen")
BLUE, DARK, SKY = (47, 107, 255), (12, 50, 164), (90, 193, 255)
WHITE, ICE = (255, 255, 255), (161, 208, 255)
GOLD, AMBER, LIGHT = (255, 216, 31), (255, 137, 11), (255, 246, 135)


def raster(svg, w, h):
    svg.attrib.update(width=str(w), height=str(h), xmlns="http://www.w3.org/2000/svg")
    data = subprocess.run(["rsvg-convert"], input=ET.tostring(svg), stdout=subprocess.PIPE, check=True)
    return Image.open(BytesIO(data.stdout)).convert("RGBA")


def header(source):
    """The four layers share a texture with gutters to keep their mip levels apart."""
    svg = ET.Element("svg")
    svg.append(source.find("defs"))

    def layer(x, y, left, top):
        return ET.SubElement(svg, "g", transform=f"translate({x},{y}) scale(.3125) translate({-left},{-top})")

    letters = ET.SubElement(layer(8, 4, 128, 112), "g", mask="url(#o-hollow)")
    shadow = deepcopy(source.find(".//*[@id='shadow']/path[@mask]"))
    del shadow.attrib["mask"]
    shadow.set("transform", "translate(11,16)")
    letters.extend((shadow, source.find(".//*[@id='letters']")))
    quills(layer(632, 16, 0, 80), source)
    tail(layer(752, 16, 1952, 0), source, 0)
    tail(layer(872, 32, 1872, 176), source, 1)

    image = raster(svg, 1048, 168)
    # Carry blue into transparent texels so filtering never adds a black fringe.
    image.paste((*BLUE, 0), mask=image.getchannel("A").point(lambda a: 255 if a == 0 else 0))
    return image


def pixels(svg, w, h, palette=None):
    """Sample on a hard pixel grid with one-pixel highlights and shadows."""
    image = raster(svg, w * 7, h * 7).resize((w, h), Image.Resampling.NEAREST)
    for y in range(h):
        for x in range(w):
            r, g, b, a = image.getpixel((x, y))
            if a < 128:
                image.putpixel((x, y), (0, 0, 0, 0))
            else:
                colour = (WHITE if b > 172 else GOLD) if r > 150 else (BLUE if g > 75 else DARK)
                image.putpixel((x, y), colour)
    base = image.copy()
    for y in range(1, h - 1):
        for x in range(w):
            here = base.getpixel((x, y))[:3]
            above = base.getpixel((x, y-1))
            below = base.getpixel((x, y+1))
            if here == GOLD and below[:3] in (BLUE, DARK):
                image.putpixel((x, y), AMBER)
            elif here == GOLD and above[:3] == BLUE:
                image.putpixel((x, y), LIGHT)
            elif here == WHITE and below[:3] in (BLUE, DARK):
                image.putpixel((x, y), ICE)
            elif here == BLUE and not above[3] and below[:3] == BLUE:
                image.putpixel((x, y), SKY)
    if palette:
        for y in range(h):
            for x in range(w):
                colour = image.getpixel((x, y))[:3]
                if colour in palette:
                    image.putpixel((x, y), palette[colour])
    return image


def letter(parent, source, parts):
    # Both end letters are subpaths of the word. Separate them before drawing
    # so the overlapping neighbours never leave clipped edges.
    outline, white, gold = source.find(".//*[@id='letters']")
    for path in (source.find(".//*[@id='shadow']/path[@mask]"), outline, white, gold):
        copy = deepcopy(path)
        if path.get("mask"):
            copy.set("transform", "translate(11,16)")
            del copy.attrib["mask"]
        start = 7 if path is gold else 0
        subpaths = path.get("d").split("M")[1:]
        copy.set("d", "".join("M" + p for i, p in enumerate(subpaths, start) if i in parts))
        if copy.get("d"):
            parent.append(copy)


def quills(parent, source):
    shadow, colour = (deepcopy(p) for p in source.findall(".//path[@class='quill0 static-quill']"))
    shadow.set("transform", "translate(11,16)")
    parent.extend((shadow, colour))


def tail(parent, source, index):
    shadow, edge, colour = (deepcopy(p) for p in source.findall(f".//*[@class='tail{index}']"))
    shadow.set("transform", "translate(11,16) " + shadow.get("transform"))
    parent.extend((shadow, edge, colour))


def comet(source, tilt):
    svg = ET.Element("svg", viewBox="-39.5 77 616 484")
    svg.append(source.find("defs"))
    group = ET.SubElement(svg, "g", transform=f"rotate({tilt} 334.5 319)")
    quills(group, source)
    letter(ET.SubElement(svg, "g", mask="url(#o-hollow)"), source, {0, 1})
    return pixels(svg, 28, 22)


def super_comet(source, tilt, palette):
    """Keep the hollow white letter, with three swept-up tips above its rim."""
    svg = ET.Element("svg", viewBox="-61.5 -33 616 616")
    svg.append(source.find("defs"))
    group = ET.SubElement(svg, "g", transform=f"translate(334.5,319) scale(22) rotate({tilt})")
    crest = ("M 4,-5 C 3,-10 -3,-9 -1.5,-14.5 Q -7,-12 -5,-8 "
             "Q -10,-9 -8.5,-13.5 C -13,-11 -12,-7 -9,-4.5 "
             "Q -13,-5 -14,-9 C -17,-5 -14,0 -6,1 Z")
    ET.SubElement(group, "path", d=crest, fill="#0c32a4", transform="translate(-.7,1)")
    ET.SubElement(group, "path", d=crest, fill="#2f6bff")
    letter(ET.SubElement(svg, "g", mask="url(#o-hollow)"), source, {0, 1})
    return pixels(svg, 28, 28, palette)


def wind_strip(atlas, x, rest, bent, tips):
    """One still pose, then a gust passing from the upper tip to the lower one.

    Sample only the end of each quill from the tilted drawing. The rim, roots
    and the rest of the silhouette stay identical in all four poses.
    """
    atlas.paste(rest, (x, 0))
    for box in tips:
        x += rest.width
        atlas.paste(rest, (x, 0))
        atlas.paste(bent.crop(box), (x + box[0], box[1]))


def wing(angle):
    """One plump, three-feathered wing. Mirror it at the other shoulder in game."""
    svg = ET.Element("svg", viewBox="-20 -16 24 32")
    group = ET.SubElement(svg, "g", transform=f"rotate({angle} -2 0)")
    plume = ("M 0,1 Q 0,-4 -6,-4 Q -12,-4 -15,-8 Q -16,-3 -10,-1 "
             "L -14,-2 Q -13,3 -7,2 L -10,4 C -8,7 -1,6 0,1 Z")
    ET.SubElement(group, "path", d=plume, fill="white", stroke="#0c32a4",
                  **{"stroke-width": "2.5", "stroke-linejoin": "round", "paint-order": "stroke"})
    ET.SubElement(group, "path", fill="#2f6bff",
                  d="M-12,-2 Q-8,-1 -5,-2 Q-8,1 -12,-1 Z M-9,2 Q-6,1 -4,1 Q-6,3 -9,3 Z")
    return pixels(svg, 18, 24, {DARK: (58, 57, 134), BLUE: (124, 151, 224), ICE: (189, 222, 255)})


def propeller(source, phase):
    svg = ET.Element("svg", viewBox="-400 -188 800 640")
    # Project opposite white-tipped tails onto a tilted disc. The F goes
    # between the two blades, so only the nearer one can cross its face.
    for angle in (phase + pi, phase):
        c, s = cos(angle + .91), sin(angle + .91)
        blade = ET.SubElement(svg, "g", transform=(
            f"matrix({c} {.48*s+.08*c} {-s} {.48*c-.08*s} 0 0) translate(-2028,-326)"))
        tail(blade, source, 0)
        if angle != phase:
            body = ET.SubElement(svg, "g", transform="translate(0,205) rotate(5) translate(-1908,-319)")
            letter(body, source, {9})
    return pixels(svg, 40, 32)


def space(atlas):
    # A tileable, stepped indigo sky. The stars use a white head and a
    # stepped alpha ramp so a single tinted quad can stretch to any speed.
    shades = [(3, 4, 20), (5, 7, 29), (8, 12, 42), (13, 16, 55), (23, 20, 71)]
    for x in range(96):
        t = x * 2 * pi / 96
        for y in range(32):
            band = y + 4 * sin(t) + 1.5 * sin(2*t + y * .4) + .7 * sin(5*t + y)
            depth = 4.25 - abs(band - 14) / 3.6 + .36 * sin(3*t + y*1.8)
            atlas.putpixel((592 + x, y), shades[max(0, min(4, int(depth)))])
    for x in range(24):
        atlas.putpixel((688 + x, 0), (*WHITE, (255, 196, 130, 82, 50, 25)[x // 4]))
    for i, alpha in enumerate((70, 160, 215, 255, 215, 160, 70)):
        atlas.putpixel((688 + i, 5), (*WHITE, alpha))
        atlas.putpixel((691, 2 + i), (*WHITE, alpha))


def export():
    logo = ET.fromstring(SOURCE.read_text().replace(' xmlns="http://www.w3.org/2000/svg"', ""))
    header(logo).save(OUTPUT / "openggf-logo.png")
    atlas = Image.new("RGBA", (1062, 32))
    for i in range(12):
        atlas.paste(propeller(logo, i * pi / 12), (40 * i, 0))
    wind_strip(atlas, 480, comet(logo, 12), comet(logo, 9),
               [(3, 1, 9, 5), (3, 5, 8, 10), (2, 10, 7, 16)])
    space(atlas)
    # White quills take the full vertex colour, including the white flashes.
    gold = {BLUE: (255, 226, 17), DARK: AMBER, SKY: LIGHT, ICE: (255, 188, 48)}
    hyper = {BLUE: WHITE, DARK: (117, 102, 255), SKY: (218, 244, 255)}
    for x, palette in ((712, gold), (950, hyper)):
        wind_strip(atlas, x, super_comet(logo, 0, palette), super_comet(logo, -4, palette),
                   [(12, 1, 17, 6), (5, 2, 10, 7), (1, 7, 5, 10)])
    # The untinted face fits below the glint and is shared by every pose.
    clear = (0, 0, 0, 0)
    rim = super_comet(logo, 0, {BLUE: clear, DARK: clear, SKY: clear, ICE: (115, 181, 255)})
    rim = rim.crop((10, 8, 26, 24))
    atlas.paste(rim, (688, 10))
    # A one-pixel bevel keeps the ring readable even on white frames.
    bevel = rim.getchannel("A").filter(ImageFilter.MaxFilter(3))
    for i in range(4):
        atlas.paste((*ICE, 255), (950 + 28 * i + 10, 8), bevel)
    for i, angle in enumerate((31, 19, 3, -15, -36, -57, -72)):
        atlas.paste(wing(angle), (824 + 18 * i, 0))
    atlas.save(OUTPUT / "openggf-flight.png")


if __name__ == "__main__":
    export()
