#!/usr/bin/env python3
"""Builds the static fonts of docs/DESIGN.md, "Type"; needs fonttools.

The source is upstream Commissioner 1.012, pinned by hash, for its tabular figures.
"""
import hashlib
import io
import pathlib
import sys
import urllib.request

from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

ROOT = pathlib.Path(__file__).resolve().parents[2]
FONTS = ROOT / "app/src/main/res/font"
LICENCE = ROOT / "app/src/main/assets/licences/OFL-Commissioner.txt"
UPSTREAM = "https://raw.githubusercontent.com/kosbarts/Commissioner/master"
SOURCE = f"{UPSTREAM}/fonts/variable/Commissioner%5BFLAR,VOLM,slnt,wght%5D.ttf"
SHA256 = "866b403dd8ab4168858e1e8fca6485eea5c3ea7b99f7342039d083f28d561912"

OUTPUTS = (
    [(f"commissioner_{weight}.ttf", weight, 0) for weight in (400, 440, 500, 520, 560, 600, 700)]
    + [(f"commissioner_title_{weight}.ttf", weight, 25) for weight in (650, 700)]
)

LATIN_AND_LATIN_EXT = (
    "U+0000-00FF,U+0131,U+0152-0153,U+02BB-02BC,U+02C6,U+02DA,U+02DC,U+0304,U+0308,U+0329,"
    "U+2000-206F,U+20AC,U+2122,U+2190-2193,U+2212,U+2215,U+FEFF,U+FFFD,"
    "U+0100-02BA,U+02BD-02C5,U+02C7-02CC,U+02CE-02D7,U+02DD-02FF,U+1E00-1E9F,U+1EF2-1EFF,U+2020,"
    "U+20A0-20AB,U+20AD-20C0,U+2113"
)

# German and the typography Amsel's strings use.
REQUIRED = "ÄÖÜäöüß„“”‚‘’–—…·×−↓↑ 0123456789"


def fetch(url: str) -> bytes:
    with urllib.request.urlopen(url, timeout=60) as response:
        return response.read()


def build(source: bytes, weight: int, flare: int, out: pathlib.Path) -> None:
    axes = {"wght": weight, "FLAR": flare, "VOLM": 0, "slnt": 0}
    font = instancer.instantiateVariableFont(TTFont(io.BytesIO(source)), axes)
    options = subset.Options()
    options.layout_features = ["*"]
    options.name_IDs = ["*"]
    options.notdef_outline = True
    options.hinting = False
    sub = subset.Subsetter(options)
    sub.populate(unicodes=subset.parse_unicodes(LATIN_AND_LATIN_EXT))
    sub.subset(font)
    cmap = font.getBestCmap()
    missing = [c for c in REQUIRED if ord(c) not in cmap]
    if missing:
        sys.exit(f"{out.name} lacks {''.join(missing)}")
    font.save(out)
    print(f"wrote {out.relative_to(ROOT)} ({out.stat().st_size // 1024} KB)")


def main() -> int:
    source = fetch(SOURCE)
    if hashlib.sha256(source).hexdigest() != SHA256:
        sys.exit("Commissioner: unexpected hash")
    for old in FONTS.glob("*.ttf"):
        old.unlink()
    for file, weight, flare in OUTPUTS:
        build(source, weight, flare, FONTS / file)
    LICENCE.write_bytes(fetch(f"{UPSTREAM}/OFL.txt"))
    print(f"wrote {LICENCE.relative_to(ROOT)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
