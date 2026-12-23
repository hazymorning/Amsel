#!/usr/bin/env python3
"""Draws docs/design/readme/header-{light,dark}.svg; needs fonttools and uharfbuzz.

GitHub shows a README's images without CSS or fonts, so the letters are outlines. The bird is read
from the app icon (res/drawable/ic_launcher_foreground.xml), so the two never differ.
"""
import pathlib
import re
import sys

import uharfbuzz as hb
from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont

from readme_card import CORNER, FIELD, INK, W, corners

ROOT = pathlib.Path(__file__).resolve().parents[2]
ICON = ROOT / "app/src/main/res/drawable/ic_launcher_foreground.xml"
FONTS = ROOT / "app/src/main/res/font"
OUT = ROOT / "docs/design/readme"

H = 450
MARGIN = 100
# The blackbird's warning call, as NABU writes it.
NAME, CALL = "Amsel", "pli-pli-pli-pli-pli"
# As the app's screen titles and its body text (Type.kt).
NAME_FACE, NAME_SIZE, NAME_TRACKING = "commissioner_title_650.ttf", 127, -0.015
CALL_FACE = "commissioner_440.ttf"
NAME_TO_CALL = 42
DISC = 150
BIRD_SCALE, BIRD_HEAD = 4.4, (46.5, 62.0)

# soft is Secondary in ui/theme/Color.kt; the tree is tints of Moss.
THEMES = {
    "light": {"field": FIELD["light"], "disc": "#F7F6F2", "ink": INK["light"], "soft": "#66665E",
              "tree": ("#D3DAC4", "#B8C5A2", "#C7D1B5")},
    "dark": {"field": FIELD["dark"], "disc": "#E6E5DE", "ink": INK["dark"], "soft": "#9A998F",
             "tree": ("#2B3425", "#34402C", "#3B4832")},
}


def n(value):
    return f"{value:.2f}".rstrip("0").rstrip(".")


class Face:
    def __init__(self, name):
        path = FONTS / name
        font = TTFont(str(path))
        self.glyphs, self.order, self.upm = font.getGlyphSet(), font.getGlyphOrder(), font["head"].unitsPerEm
        self.cap = font["OS/2"].sCapHeight / self.upm
        self.shaper = hb.Font(hb.Face(path.read_bytes()))

    def _run(self, text, tracking):
        buffer = hb.Buffer()
        buffer.add_str(text)
        buffer.guess_segment_properties()
        hb.shape(self.shaper, buffer, {"kern": True})
        x = 0.0
        for info, pos in zip(buffer.glyph_infos, buffer.glyph_positions):
            name = self.order[info.codepoint]
            bounds = BoundsPen(self.glyphs)
            self.glyphs[name].draw(bounds)
            yield name, x + pos.x_offset, bounds.bounds
            x += pos.x_advance + tracking * self.upm

    def ink_width(self, text, size, tracking=0.0):
        inked = [(x, b) for _, x, b in self._run(text, tracking) if b]
        return (inked[-1][0] + inked[-1][1][2] - inked[0][0] - inked[0][1][0]) * size / self.upm

    def outline(self, text, size, left, baseline, fill, tracking=0.0):
        k = size / self.upm
        run = list(self._run(text, tracking))
        start = next(x + b[0] for _, x, b in run if b)
        parts = []
        for name, x, _ in run:
            pen = SVGPathPen(self.glyphs, ntos=n)
            self.glyphs[name].draw(TransformPen(pen, (k, 0, 0, -k, left + (x - start) * k, baseline)))
            parts.append(pen.getCommands())
        return f'<path fill="{fill}" d="{"".join(parts)}"/>'


def smooth_rect(w, h, radius):
    def at(point):
        return f"{n(point[0])},{n(point[1])}"

    path = ""
    for into, (_, _, r, _, _), out in corners(w, h, radius):
        path += f"L{at(into[0])}C{at(into[1])} {at(into[2])} {at(into[3])}A{n(r)},{n(r)} 0 0 1 {at(out[0])}"
        path += f"C{at(out[1])} {at(out[2])} {at(out[3])}"
    return f"M{at(out[3])}{path}Z"


def bird(head_x, head_y):
    layers = re.findall(r'fillColor="#FF([0-9A-F]{6})"\s+android:fillType="evenOdd"\s+android:pathData="([^"]+)"',
                        ICON.read_text())
    paths = "".join(f'<path fill="#{colour}" fill-rule="evenodd" d="{data}"/>' for colour, data in layers)
    return (f'<g transform="translate({n(head_x)} {n(head_y)}) scale({-BIRD_SCALE} {BIRD_SCALE}) '
            f'translate({-BIRD_HEAD[0]} {-BIRD_HEAD[1]})">{paths}</g>')


def scene(theme, cx, cy):
    back, behind, front = theme["tree"]
    return (f'<circle cx="{cx}" cy="{cy}" r="{DISC}" fill="{theme["disc"]}"/>'
            f'<circle cx="{cx - 164}" cy="{cy + 290}" r="150" fill="{back}"/>'
            f'<circle cx="{cx + 161}" cy="{cy + 255}" r="175" fill="{behind}"/>'
            + bird(cx + 6, cy - 12)
            + f'<circle cx="{cx + 1}" cy="{cy + 270}" r="200" fill="{front}"/>')


def header(theme, name_face, call_face):
    art = scene(theme, W - MARGIN - DISC, MARGIN + DISC)
    call_size = 100 * name_face.ink_width(NAME, NAME_SIZE, NAME_TRACKING) / call_face.ink_width(CALL, 100)
    name_cap, call_cap = name_face.cap * NAME_SIZE, call_face.cap * call_size
    top = (H - name_cap - NAME_TO_CALL - call_cap) / 2
    words = (name_face.outline(NAME, NAME_SIZE, MARGIN, top + name_cap, theme["ink"], NAME_TRACKING)
             + call_face.outline(CALL, call_size, MARGIN, top + name_cap + NAME_TO_CALL + call_cap,
                                 theme["soft"]))
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" width="{W}" height="{H}" role="img" '
            f'aria-label="{NAME}. {CALL}">'
            f'<defs><clipPath id="card"><path d="{smooth_rect(W, H, CORNER)}"/></clipPath></defs>'
            f'<g clip-path="url(#card)"><rect width="{W}" height="{H}" fill="{theme["field"]}"/>{art}{words}</g>'
            "</svg>\n")


def main() -> int:
    name_face, call_face = Face(NAME_FACE), Face(CALL_FACE)
    OUT.mkdir(parents=True, exist_ok=True)
    for name, theme in THEMES.items():
        (OUT / f"header-{name}.svg").write_text(header(theme, name_face, call_face))
    print("wrote the header, light and dark")
    return 0


if __name__ == "__main__":
    sys.exit(main())
