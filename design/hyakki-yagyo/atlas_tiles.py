"""ASCII tile data for the Hyakki Yagyo shared 256x256 atlas.

All tiles are hand-drawn ASCII (16x16 unless noted), 1 px = 1 model unit, packed on a
16 px grid.  Colours stay outside the preview renderer's "emissive" ranges except the
lantern paper / flame tiles, which are meant to glow.
"""
from __future__ import annotations

import numpy as np
from PIL import Image

SIZE = 256
BACKGROUND = (14, 13, 20, 255)

# ------------------------------------------------------------------ templates
PAVER = [
    "lllllllllllllllk",
    "lbbbbbbbbbbbbbdk",
    "lbbdbbbbbblbbbdk",
    "lbbbbbbbbbbbbbdk",
    "lbbbbblbbbbbbbdk",
    "lbbbbbbbbbbdbbdk",
    "lbbbbbbbbbbbbbdk",
    "lbdbbbbbbbbbbbdk",
    "lbbbbbbbbblbbbdk",
    "lbbbbbbdbbbbbbdk",
    "lbbbbbbbbbbbbbdk",
    "lbbblbbbbbbdbbdk",
    "lbbbbbbbbbbbbbdk",
    "lbbbbbbbbbdbbbdk",
    "lddddddddddddddk",
    "kkkkkkkkkkkkkkkk",
]

LSTONE = [
    "lbbhlbbbbbbbbbdb",
    "lbhbbbbbbdbbbbbd",
    "lbbbbbdbbbbbblbd",
    "lbbdbbbbbbbhbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbblbbbbbbbbd",
    "lbdbbbbbbbdbbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbdbbbblbbd",
    "lbbbbbbbbbbbbbbd",
    "lbblbbbbbbbbbbbd",
    "lbbbbbbbbbdbbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbmMbbbbbbd",
    "ldbbbbmMMbbbbbdd",
    "kddmmmmMmmmmmddk",
]

WOOD_V = [
    "bbdbblbbdbbbblbd",
    "bbdbblbbdbbbblbd",
    "bbdbbbbbdbbbblbd",
    "bbdbblbbdbbblbbd",
    "bbdbblbbdbkbblbd",
    "bbdbblbbdbkkblbd",
    "bbdbblbbdbkkblbd",
    "bddbblbbdbkbblbd",
    "bbdbblbbdbbblbbd",
    "bbdbblbbdbbbblbd",
    "bbdbblbbdbbbblbd",
    "bbdbbbbbdbbbblbd",
    "bbdbblbbdbbbblbd",
    "bbdbblbbdbbblbbd",
    "bddbblbbdbbbblbd",
    "bbdbblbbdbbbblbd",
]

RED = [
    "bbblbbbbbbdbbbbb",
    "bbblbbbbbbdbbbbb",
    "bbblbbbbbbdbbbdb",
    "bbhlbbbbbbdbbbbb",
    "bbhlbbbbbbdbbbbb",
    "bbblbbbbbbdbbbbb",
    "bbblbbbbbbdbbbbb",
    "bbblbbbbbbdbbbdb",
    "bbblbbbbbbdbbbbb",
    "bbblbbbbbbdbbbbb",
    "bbblbbbbbbdbbbbb",
    "bbhlbbbbbbdbbbbb",
    "bbblbbbbbbdbbbdb",
    "bbblbbbbbbdbbbbb",
    "bbblbbbbbbdbbbbb",
    "bbblbbbbbbdbbbbb",
]

BLACK = [
    "bbbbbbbbbbdbbbbb",
    "bbbbbbbbbbdbbbbb",
    "bbbllbbbbbdbbbbb",
    "bbbllbbbbbdbbbbb",
    "bbbhllbbbbdbbbbb",
    "bbbllbbbbbdbbbbb",
    "bbbllbbbbbdbbbbb",
    "bbbbbbbbbbdbbbbb",
    "bbbbbbbbbbdbbbdb",
    "bbbbbbbbbbdbbbbb",
    "bbbbbbbbbbdbbbbb",
    "bbbbbbbbbbdbbbbb",
    "bbbbbbbbbbdbbbdb",
    "bbbbbbbbbbdbbbbb",
    "bbbbbbbbbbdbbbbb",
    "bbbbbbbbbbdbbbbb",
]

GOLD = [
    "llllllllllllllld",
    "lbbbbbbbbbbbbbbd",
    "lbhbbbbbbbbbbdbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbbbbbdbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbhbbbbbbbbbbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbhbbbbbbbbbbdbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbbbbbdbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbhbbbbbbbbbbbbd",
    "lddddddddddddddd",
    "dddddddddddddddd",
]

FLAME = [
    "rroooooooooooorr",
    "roooooooooooooor",
    "rooyyyyyyyyyyoor",
    "royyyyyyyyyyyyor",
    "oyyyyyyyyyyyyyyo",
    "oyyyywwwwwwyyyyo",
    "oyyywwwwwwwwyyyo",
    "oyyywwwwwwwwyyyo",
    "oyyywwwwwwwwyyyo",
    "oyyywwwwwwwwyyyo",
    "oyyyywwwwwwyyyyo",
    "oyyyyyyyyyyyyyyo",
    "royyyyyyyyyyyyor",
    "rooyyyyyyyyyyoor",
    "roooooooooooooor",
    "rroooooooooooorr",
]

PAPER = [
    "oooooooooooooooo",
    "oooooooooooooooo",
    "yyyyyyyyyyyyyyyy",
    "rrrrrrrrrrrrrrrr",
    "yyyyyyyyyyyyyyyy",
    "yyyyyyyyyyyyyyyy",
    "wwwwwwwwwwwwwwww",
    "rrrrrrrrrrrrrrrr",
    "wwwwwwwwwwwwwwww",
    "yyyyyyyyyyyyyyyy",
    "yyyyyyyyyyyyyyyy",
    "rrrrrrrrrrrrrrrr",
    "yyyyyyyyyyyyyyyy",
    "oooooooooooooooo",
    "oooooooooooooooo",
    "oooooooooooooooo",
]

WHITE = [
    "llllllllllllllld",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbbbbbbbbbd",
    "lbbbbbbbbbbbbbbd",
    "lddddddddddddddd",
    "dddddddddddddddd",
]

# 16 x 48 oni-mask banner: gold hem, black mask with gold outline and glowing eyes,
# three gold lozenges, tasselled hem.
BANNER = [
    "GGGGGGGGGGGGGGGG",
    "gggggggggggggggg",
    "kkkkkkkkkkkkkkkk",
    "rrrrrrrrrrrrrrrr",
    "...G........G...",
    "...gG......Gg...",
    "...ggG....Ggg...",
    "..rgggG..Ggggr..",
    "..rrgggGGgggrr..",
    "..rgkkkkkkkkgr..",
    "..rgkkyykkykgr..",
    ".rgkyykkkkyykgr.",
    ".rgkkkkggkkkkgr.",
    ".rgkkkggggkkkgr.",
    ".rgkkkkkkkkkkgr.",
    ".rgkwkkwwkkwkgr.",
    ".rgkkkkwwkkkkgr.",
    "..rgkkkkkkkkgr..",
    "..rggkkkkkkgrr..",
    "...rggkkkkgrr...",
    "gggggggggggggggg",
    "kkkkkkkkkkkkkkkk",
    "rrggrrrrrrrrgrrr",
    "rrgrrrrGGrrrrgrr",
    "rrgrrrGggGrrrgrr",
    "rrgrrGggggGrrgrr",
    "rrgrrrGggGrrrgrr",
    "rrgrrrrGGrrrrgrr",
    "rrgrrrrrrrrrgrrr",
    "rrgrrrrGGrrrrgrr",
    "rrgrrrGggGrrrgrr",
    "rrgrrGggggGrrgrr",
    "rrgrrrGggGrrrgrr",
    "rrgrrrrGGrrrrgrr",
    "rrgrrrrrrrrrgrrr",
    "rrgrrrrGGrrrrgrr",
    "rrgrrrGggGrrrgrr",
    "rrgrrGggggGrrgrr",
    "rrgrrrGggGrrrgrr",
    "rrgrrrrGGrrrrgrr",
    "rrgrrrrrrrrrgrrr",
    "gggggggggggggggg",
    "kkkkkkkkkkkkkkkk",
    "gkgkgkgkgkgkgkgk",
    "gkgkgkgkgkgkgkgk",
    "kgkgkgkgkgkgkgkg",
    "kgkgkgkgkgkgkgkg",
    "gkgkgkgkgkgkgkgk",
]

# ------------------------------------------------------------------ palettes
PAL_STONE = {"k": (14, 13, 20), "d": (26, 25, 34), "b": (36, 35, 46), "l": (52, 50, 66)}
PAL_STONE_HI = {"k": (18, 17, 26), "d": (34, 33, 44), "b": (48, 46, 60), "l": (66, 63, 80)}
PAL_PATH = {"k": (22, 26, 24), "d": (48, 50, 52), "b": (66, 67, 70), "l": (86, 87, 90)}
PAL_LSTONE = {
    "k": (40, 42, 44), "d": (60, 62, 64), "b": (82, 84, 86), "l": (104, 106, 106),
    "h": (126, 128, 126), "m": (62, 88, 64), "M": (84, 110, 74),
}
PAL_WOOD = {"k": (16, 9, 7), "d": (30, 17, 13), "b": (44, 26, 19), "l": (60, 36, 25)}
PAL_RED = {"k": (70, 12, 20), "d": (104, 18, 28), "b": (142, 26, 36), "l": (176, 40, 46), "h": (208, 70, 62)}
PAL_BLACK = {"k": (10, 9, 14), "d": (18, 17, 24), "b": (26, 25, 34), "l": (40, 38, 50), "h": (58, 56, 72)}
PAL_GOLD = {"k": (104, 70, 20), "d": (156, 108, 34), "b": (202, 154, 54), "l": (220, 180, 80), "h": (225, 196, 104)}
PAL_FLAME = {"r": (206, 92, 36), "o": (255, 176, 64), "y": (255, 214, 110), "w": (255, 238, 160)}
PAL_WHITE = {"k": (150, 146, 140), "d": (188, 184, 176), "b": (214, 208, 198), "l": (232, 226, 214)}
PAL_BANNER = {
    ".": (122, 18, 28), "k": (18, 9, 13), "r": (122, 18, 28), "R": (160, 30, 38), "g": (206, 158, 56),
    "G": (225, 196, 104), "w": (236, 228, 210), "y": (255, 214, 110),
}

TILES = {
    "stone": (PAL_STONE, PAVER),
    "stone_hi": (PAL_STONE_HI, PAVER),
    "path": (PAL_PATH, PAVER),
    "lstone": (PAL_LSTONE, LSTONE),
    "wood_v": (PAL_WOOD, WOOD_V),
    "wood_h": (PAL_WOOD, WOOD_V),  # rotated 90 degrees when baked
    "red": (PAL_RED, RED),
    "black": (PAL_BLACK, BLACK),
    "gold": (PAL_GOLD, GOLD),
    "flame": (PAL_FLAME, FLAME),
    "paper": (PAL_FLAME, PAPER),
    "white": (PAL_WHITE, WHITE),
    "banner": (PAL_BANNER, BANNER),
}

# top-left pixel of each tile on the 256x256 sheet
LAYOUT = {
    "stone": (0, 0),
    "stone_hi": (16, 0),
    "path": (32, 0),
    "lstone": (48, 0),
    "wood_v": (64, 0),
    "wood_h": (80, 0),
    "red": (96, 0),
    "black": (112, 0),
    "gold": (128, 0),
    "flame": (144, 0),
    "paper": (160, 0),
    "white": (176, 0),
    "banner": (0, 16),
}


def _bake(name, pal, tex):
    h = len(tex)
    w = len(tex[0])
    for y, row in enumerate(tex):
        if len(row) != w:
            raise ValueError(f"{name}: row {y} has {len(row)} chars, expected {w}")
    arr = np.zeros((h, w, 4), dtype=np.uint8)
    for y, row in enumerate(tex):
        for x, ch in enumerate(row):
            if ch not in pal:
                raise ValueError(f"{name}: unknown palette char {ch!r} at row {y} col {x}")
            arr[y, x, :3] = pal[ch]
            arr[y, x, 3] = 255
    if name == "wood_h":
        arr = np.rot90(arr, k=1).copy()
    return arr


def build_atlas():
    """Returns (PIL RGBA atlas, {material: (u0, v0, u1, v1)} in pixels)."""
    sheet = np.zeros((SIZE, SIZE, 4), dtype=np.uint8)
    sheet[:, :] = BACKGROUND
    uv = {}
    for name, (pal, tex) in TILES.items():
        arr = _bake(name, pal, tex)
        x, y = LAYOUT[name]
        h, w = arr.shape[:2]
        sheet[y:y + h, x:x + w] = arr
        uv[name] = (x, y, x + w, y + h)
    return Image.fromarray(sheet, "RGBA"), uv
