#!/usr/bin/env python3
"""Lays out docs/design/readme/screens-{light,dark}.webp, four screenshots each; needs pillow.

    scripts/design/readme-screens.py LIGHT1 LIGHT2 LIGHT3 LIGHT4 DARK1 DARK2 DARK3 DARK4

Each screenshot is a phone's whole screen, all of one size.
"""
import math
import pathlib
import sys

from PIL import Image, ImageChops, ImageDraw, ImageFilter

from readme_card import CORNER, FIELD, INK, W, corners

ROOT = pathlib.Path(__file__).resolve().parents[2]
OUT = ROOT / "docs/design/readme"

MARGIN, GAP = 60, 30
SCALE, SUPERSAMPLE = 2, 4
SCREEN_CORNER_OF_WIDTH = 0.095
# By day the large cover shadow of Elevation.kt (drop, blur, spread, alpha), at night none.
SHADES = {"light": ((1, 2, 0, 0.05), (24, 48, -24, 0.38)), "dark": ()}
HAIRLINE, UMBER = 0.08, "#3C3018"  # HAIRLINE_ALPHA in ui/theme/Color.kt


def rgb(colour):
    return tuple(int(colour[i:i + 2], 16) for i in (1, 3, 5))


def cubic(p0, p1, p2, p3, steps=40):
    return [tuple((1 - t) ** 3 * a + 3 * (1 - t) ** 2 * t * b + 3 * (1 - t) * t * t * c + t ** 3 * d
                  for a, b, c, d in zip(p0, p1, p2, p3)) for t in (i / steps for i in range(steps + 1))]


def outline(w, h, radius, steps=40):
    points = []
    for into, (cx, cy, r, start, end), out in corners(w, h, radius):
        turn = [start + (end - start) * i / steps for i in range(steps + 1)]
        points += cubic(*into) + [(cx + r * math.cos(t), cy + r * math.sin(t)) for t in turn] + cubic(*out)
    return points


def mask(size, box, radius):
    x, y, w, h = box
    big = Image.new("L", (size[0] * SUPERSAMPLE, size[1] * SUPERSAMPLE), 0)
    ImageDraw.Draw(big).polygon([((x + px) * SUPERSAMPLE, (y + py) * SUPERSAMPLE) for px, py in outline(w, h, radius)],
                                fill=255)
    return big.reduce(SUPERSAMPLE)


def layer(size, colour, alpha):
    out = Image.new("RGBA", size, rgb(colour) + (0,))
    out.putalpha(alpha)
    return out


def screens(theme, shots):
    width, height = Image.open(shots[0]).size
    s = (W - 2 * MARGIN - (len(shots) - 1) * GAP) / len(shots)
    size = (W * SCALE, round((s * height / width + 2 * MARGIN) * SCALE))
    canvas = layer(size, FIELD[theme], mask(size, (0, 0, *size), CORNER * SCALE))
    for i, shot in enumerate(shots):
        x, y = round((MARGIN + i * (s + GAP)) * SCALE), MARGIN * SCALE
        w, h = round(s * SCALE), round(s * height / width * SCALE)
        box = (x, y, w, h)
        radius = SCREEN_CORNER_OF_WIDTH * w
        for drop, blur, spread, alpha in SHADES[theme]:
            drop, blur, spread = drop * SCALE, blur * SCALE, spread * SCALE
            shade = mask(size, (x - spread, y - spread + drop, w + 2 * spread, h + 2 * spread), radius + spread)
            canvas.alpha_composite(layer(size, UMBER, shade.filter(ImageFilter.GaussianBlur(blur / 2)).point(
                lambda v, k=alpha: round(v * k))))
        picture = Image.new("RGBA", size, (0, 0, 0, 0))
        picture.paste(Image.open(shot).convert("RGBA").resize((w, h), Image.LANCZOS), (x, y))
        edge = mask(size, box, radius)
        picture.putalpha(ImageChops.multiply(picture.getchannel("A"), edge))
        canvas.alpha_composite(picture)
        t = 0.75 * SCALE
        inside = mask(size, (x + t, y + t, w - 2 * t, h - 2 * t), radius - t)
        canvas.alpha_composite(layer(size, INK[theme], ImageChops.subtract(edge, inside).point(
            lambda v: round(v * HAIRLINE))))
    return canvas


def main(args) -> int:
    if len(args) != 8:
        print(__doc__)
        return 2
    for theme, shots in (("light", args[:4]), ("dark", args[4:])):
        screens(theme, shots).save(OUT / f"screens-{theme}.webp", quality=90, method=6)
    print("wrote the screens, light and dark")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
