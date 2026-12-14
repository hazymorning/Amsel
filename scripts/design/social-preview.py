#!/usr/bin/env python3
"""Draws docs/design/social-preview.png, the picture a shared link to the repository shows; needs fonttools,
uharfbuzz and resvg-py. GitHub takes it only by hand: Settings, Social preview.

The README header's name, call and scene, centred: WhatsApp shows only the middle square of a link's picture.
"""
import importlib.util
import pathlib
import sys

import resvg_py

_spec = importlib.util.spec_from_file_location("readme_header", pathlib.Path(__file__).with_name("readme-header.py"))
header = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(header)

OUT = header.ROOT / "docs/design/social-preview.png"
W, H = 1280, 640  # GitHub's size for the sharpest display
NAME_SIZE, NAME_TOP = 116, 84  # the name's size and the top of its capitals
SCENE_X, SCENE_Y, SCENE_SCALE = 640, 458, 1.08  # the disc's middle
# Low hills in the palest moss carry the scene out to both edges: crest x, crest y, radius.
HILLS = ((200, 578, 480), (1100, 584, 440))


def words(theme, name_face, call_face):
    """The name over the call, centred, the call as wide as the name, as in the header."""
    width = name_face.ink(header.NAME, NAME_SIZE, header.NAME_TRACKING)
    call_size = 100 * width / call_face.ink(header.CALL, 100)
    name_base = NAME_TOP + name_face.cap * NAME_SIZE
    call_base = name_base + header.NAME_TO_CALL * NAME_SIZE / header.NAME_SIZE + call_face.cap * call_size
    left = (W - width) / 2
    return (name_face.outline(header.NAME, NAME_SIZE, left, name_base, theme["ink"], header.NAME_TRACKING)
            + call_face.outline(header.CALL, call_size, left, call_base, theme["soft"]))


def preview(theme, name_face, call_face):
    hills = "".join(f'<circle cx="{x}" cy="{y + r}" r="{r}" fill="{theme["tree"][0]}"/>' for x, y, r in HILLS)
    scene = f'<g transform="translate({SCENE_X} {SCENE_Y}) scale({SCENE_SCALE})">{header.scene(theme, 0, 0)}</g>'
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" width="{W}" height="{H}">'
            f'<rect width="{W}" height="{H}" fill="{theme["field"]}"/>{hills}{scene}'
            f'{words(theme, name_face, call_face)}</svg>')


def main() -> int:
    svg = preview(header.THEMES["light"], header.Face(header.NAME_FACE), header.Face(header.CALL_FACE))
    OUT.write_bytes(bytes(resvg_py.svg_to_bytes(svg_string=svg, width=W, height=H)))
    print(f"wrote {OUT.relative_to(header.ROOT)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
