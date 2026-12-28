"""Shared T3 / T4 swatches. The atlas is local to the Blockbench project."""

import sys
from pathlib import Path

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'tools'))
from gen_tex import render


GRAIN = [
    '22332212',
    '21222222',
    '12221233',
    '22212222',
    '32222112',
    '23322222',
    '22211222',
    '12122221',
]
SATIN = [
    '12343221',
    '12333221',
    '12332221',
    '13332211',
    '13322211',
    '12322210',
    '12322211',
    '12332221',
]
METAL = [
    '33444322',
    '23343221',
    '23332221',
    '23322221',
    '33222212',
    '32222122',
    '22221223',
    '22112233',
]
TILE = [
    '2222233122222221',
    '3222222122233221',
    '2223312122222221',
    '2222222132222221',
    '2212222133222121',
    '2122222122222211',
    '2222221122222221',
    '1111111111111111',
    '2221222222312222',
    '2321222233312223',
    '3321322222212222',
    '2221222222212222',
    '2221222122212332',
    '2121222221212222',
    '2221222222112222',
    '1111111111111111',
]
KAWARA = [
    '2232123212321232',
    '2232123212321232',
    '2132123212221232',
    '2121122112211221',
    '1232123212321232',
    '1232122212321232',
    '1232123212321232',
    '1221122112211221',
    '1232123212321232',
    '1232123212321222',
    '1232123212321232',
    '1221122112211221',
    '1232123212321232',
    '1232123212221232',
    '1232123212321232',
    '1221122112211221',
]
PAPER = [
    '12222221',
    '13333331',
    '13300331',
    '13033031',
    '13300331',
    '13333331',
    '13000031',
    '13303331',
    '13300331',
    '13330331',
    '13000031',
    '13300331',
    '13333331',
    '13000031',
    '13000031',
    '12222221',
]
LAMP = [
    '01111110',
    '12333321',
    '13344331',
    '13444431',
    '13433431',
    '13311331',
    '13144131',
    '11422411',
]
LAMP += LAMP[::-1]
BROCADE = [
    '01222210',
    '13222231',
    '12322321',
    '12233221',
    '12322321',
    '13233231',
    '12222221',
    '01222210',
]

# Ink, wisteria lacquer, cinnabar silk, brass and rice paper.
SWATCHES = {
    'ink':      (GRAIN, '0a0914 131022 1c172d 241f35'),
    'plum':     (GRAIN, '1a102a 2a1b45 36235a 402a66'),
    'lacquer':  (SATIN, '20142e 352049 5a3583 75459a 9962b8'),
    'iris':     (SATIN, '451458 7429a5 ab52dc d787fa f0caff'),
    'lilac':    (METAL, '8334cb bc73ed e8aeff ffd8ff fff6ff'),
    'gold':     (METAL, '854225 b66532 e9a64d f8c66c ffe09c'),
    'gilt':     (GRAIN, 'af6124 f4b458 ffda83 fff0b6'),
    'bronze':   (METAL, '42212b 62312d 934d34 b2673c d78c4a'),
    'silk':     (SATIN, '6f1339 ad153e df2347 f44255 ff7467'),
    'fold':     (SATIN, '500e30 780e2d 9f0f36 be143e eb3052'),
    'peony':    (GRAIN, 'ad193e e02b46 f94e59 ff7976'),
    'beam':     (GRAIN, '450e28 78162f 9d2337 b32d3d'),
    'ivory':    (GRAIN, 'ba8091 edbeaa ffe2bd fff2d6'),
    'white':    (GRAIN, 'ffcff3 ffe6fa fff3ff ffffff'),
    'rune':     (PAPER, 'bc3043 c68e65 fbc587 fff0cc'),
    'chochin':  (LAMP, '8f2433 e44a56 ff9766 ffd787 fff3ba'),
    'basalt':   (GRAIN, '201e30 33304a 413d58 4a4866'),
    'stone':    (GRAIN, '312d46 524d6d 625e7c 716d8c'),
    'rim':      (GRAIN, '423d58 77718c 9089a6 a59fbc'),
    'paving':   (TILE, '1e1a2c 383250 494263 514969'),
    'roof':     (KAWARA, '180f28 281e40 443464 5d497d'),
    'braid':    (BROCADE, '4b193a 9d213f d43651 ffc36f'),
}


def make_atlas():
    atlas = Image.new('RGBA', (256, 256))
    uv = {}
    for i, (name, (art, colors)) in enumerate(SWATCHES.items()):
        palette = {str(k): tuple(bytes.fromhex(rgb)) for k, rgb in enumerate(colors.split())}
        tile = render(palette, art, Path(__file__), name)
        if name == 'roof':
            tile = tile.transpose(Image.Transpose.TRANSPOSE)
        # Extra UV space for the tiled pavement; keep face edges inside the swatch.
        x, y = 2 + 24 * (i % 8), 2 + 24 * (i // 8)
        if name == 'paving':
            x, y = 2, 80
            carpet = Image.new('RGBA', (128, 64))
            for u in range(0, carpet.width, tile.width):
                for v in range(0, carpet.height, tile.height):
                    carpet.paste(tile, (u, v))
            tile = carpet
        atlas.paste(tile, (x, y))
        uv[name] = (x + .1, y + .1, x + tile.width - .1, y + tile.height - .1)
    return atlas, uv
