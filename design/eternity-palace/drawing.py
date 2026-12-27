"""Eientei. North is -Z; heights are relative to the top row of the garden paving."""
from math import cos, hypot, pi, sin

INK, SLATE, TILE, EDGE = 0x232238, 0x354056, 0x465C70, 0x668B96
BEAM, CEDAR, RED, LACQUER = 0x492B39, 0x8F493A, 0xC34937, 0x792439
BOARD, HONEY, PAPER, GOLD, BRASS = 0xB97850, 0xFBB66D, 0xFFF2CB, 0xFFDA77, 0xC78C47
JADE, CYAN, WATER, MOSS, LEAF = 0x36837A, 0x98FFEA, 0x377695, 0x568463, 0x9CBF68
STONE, GRAVEL, SAND = 0x82777E, 0xB6B4A8, 0xE4D9B1
LILAC, PINK, VIOLET, PLUM, NIGHT = 0xCFA6FF, 0xFF9CBD, 0x785596, 0x603668, 0x2A294D
DIR = ((1, 0), (-1, 0), (0, 1), (0, -1))
CELLS, ARENAS, OUTDOORS = {}, {}, {}
GATES, KEYS, CHESTS, CUTS = [], [], [], []


def span(a, b):
    return range(a, b+1)


def put(x, y, z, rgb, block='wood', **props):
    CELLS[x, y, z] = block, rgb, tuple(sorted(props.items()))


def box(x1, y1, z1, x2, y2, z2, rgb, block='wood', **props):
    state = block, rgb, tuple(sorted(props.items()))
    for x in span(x1, x2):
        for z in span(z1, z2):
            for y in span(y1, y2):
                if rgb is None:
                    CELLS.pop((x, y, z), None)
                else:
                    CELLS[x, y, z] = state


def rim(x1, z1, x2, z2, y, rgb, block='tile', h=1):
    for z in (z1, z2):
        box(x1, y, z, x2, y+h-1, z, rgb, block)
    for x in (x1, x2):
        box(x, y, z1, x, y+h-1, z2, rgb, block)


def shell(x1, z1, x2, z2, y, top, wall=PAPER, floor=BOARD, ceiling=BEAM):
    if y < 0:
        CUTS.append([x1+1, y+1, z1+1, x2-1, top-1, z2-1])
    box(x1, y, z1, x2, y, z2, floor)
    rim(x1, z1, x2, z2, y+1, wall, 'brick', top-y-1)
    for i, c in ((1, BEAM), (2, CEDAR), (top-y-3, BRASS), (top-y-2, RED), (top-y-1, BEAM)):
        rim(x1, z1, x2, z2, y+i, c, 'wood')
    box(x1, top, z1, x2, top, z2, ceiling)


def disc(x, y, z, r, c, block='tile', inner=0, vertical=False):
    for i in span(-r, r):
        for j in span(-r, r):
            if inner-.5 <= hypot(i, j) < r+.5:
                put(x+i, y+j if vertical else y, z if vertical else z+j, c, block)


def moon(x, y, z, r, light=PAPER, shade=NIGHT, shift=0, lit_block='lamp'):
    """Lunar inlay in a solid wall; positive shift casts a shadow from the east."""
    disc(x, y, z, r+1, GOLD, vertical=True)
    for i in span(-r, r):
        for j in span(-r, r):
            if hypot(i, j) <= r+.5:
                lit = not shift or hypot(i-shift, j-1) > r+.3
                put(x+i, y+j, z, light if lit else shade, lit_block if lit else 'tile')


def wheel(x, y, z, r, color, n=8):
    disc(x, y, z, r, GOLD, inner=r)
    disc(x, y, z, r-2, color, inner=r-2)
    for i in range(n):
        a = 2*pi*i/n
        disc(x+round((r-1)*cos(a)), y, z+round((r-1)*sin(a)), 1, color, 'lamp')


def post(x, y, z, h, c=RED):
    box(x, y+1, z, x, y+h, z, c)
    put(x, y+1, z, STONE, 'brick')
    for i in (2, h-2):
        put(x, y+i, z, GOLD, 'tile')
    for dx, dz in DIR:
        put(x+dx, y+h-1, z+dz, CEDAR)


def lantern(x, y, z, c=HONEY, block='lamp'):
    for dy in (-1, 1):
        put(x, y+dy, z, BEAM, 'wood_slab', type='top' if dy < 0 else 'bottom')
    put(x, y, z, c, block)


def roof(x, y, z, w, d, rise, color=TILE, courses=None):
    """Swept, hipped tile roof. The last courses steepen into a gold-capped ridge."""
    depth = min(w, d) if courses is None else courses
    curl = min(4, 1+w//18, 1+d//18)
    run = min(13, w, d)
    for i in span(0, depth):
        a, b = w-i, d-i
        h = round(rise*(i/depth)**1.55)
        # The broad ridge of an irimoya sits on the long axis.
        for swap in (False, True):
            length, half = (b, a) if swap else (a, b)
            for t in span(-length, length):
                corner = length-abs(t)
                up = round(curl * max(0, 1-(corner+i*.52)/run)**2)
                for sign in (-1, 1):
                    xx, zz = (x+sign*half, z+t) if swap else (x+t, z+sign*half)
                    yy = y+h+up
                    c = EDGE if corner < 2 or i == 0 else SLATE if (t%5 == 0 or i == 1) else color
                    put(xx, yy, zz, c, 'tile')
                    if corner == 0 or i == depth:
                        put(xx, yy+1, zz, GOLD if corner == 0 and i < 3 else EDGE, 'tile_slab', type='bottom')
                    if i == 0:
                        put(xx, yy-1, zz, GOLD if abs(t)%6 == 0 else INK, 'tile')
                    elif i == 2:
                        put(xx, yy-1, zz, RED if t%2 else BRASS)
    a, b = w-depth, d-depth
    if not min(a, b):
        box(x-a, y+rise+1, z-b, x+a, y+rise+2, z+b, SLATE, 'tile')
        box(x-a, y+rise+3, z-b, x+a, y+rise+3, z+b, BRASS, 'tile_slab', type='bottom')
        for s in (-1, 1):
            xx, zz = x+s*a, z+s*b
            box(xx, y+rise+3, zz, xx, y+rise+4, zz, GOLD, 'tile')


def tower(x, y, z, r, stories):
    for i in range(stories):
        w = r-2*i
        h = y+15*i
        rim(x-w, z-w, x+w, z+w, h, PAPER, 'brick', 11)
        for k in (0, 2, 8, 10):
            rim(x-w, z-w, x+w, z+w, h+k, BEAM if k%10 == 0 else RED, 'wood')
        for s in (-1, 1):
            for t in span(-w, w):
                for xx, zz in ((x+t, z+s*w), (x+s*w, z+t)):
                    if t%4 == 0 or abs(t) == w:
                        box(xx, h+1, zz, xx, h+10, zz, LACQUER)
                    elif t%2:
                        box(xx, h+4, zz, xx, h+6, zz, HONEY, 'lamp')
        for dx in (-w, w):
            for dz in (-w, w):
                lantern(x+dx+2*(1 if dx > 0 else -1), h+8, z+dz)
        roof(x, h+11, z, w+5, w+5, 6, courses=7 if i < stories-1 else None)
    h = y+stories*15+2
    for k in range(11):
        a = 1 if k in (2, 4, 6) else 0
        box(x-a, h+k, z-a, x+a, h+k, z+a, GOLD if k%2 == 0 else BRASS, 'tile')


def chest(x, y, z, loot='caravan', facing='south'):
    CHESTS.append(dict(x=x, y=y, z=z, facing=facing, loot=loot))


def key(x, y, z, puzzle, value, color):
    """The interactive object always has a four-point gold foot and a luminous core."""
    for dx, dz in DIR:
        put(x+dx, y, z+dz, GOLD, 'tile')
    put(x, y+1, z, LACQUER)
    put(x, y+2, z, color, 'gensokyou:eientei_'+puzzle)
    put(x, y+3, z, GOLD, 'tile_slab', type='bottom')
    KEYS.append(dict(x=x, y=y+2, z=z, puzzle=puzzle, value=value))


def gate(name, tier, front, back=None, requires=''):
    """Both faces are solid. A transfer at the front always lands three blocks north."""
    back = back or front
    GATES.append(dict(name=name, tier=tier, front=front, back=back, requires=requires))


def paint_gate(g):
    c = {3: CYAN, 4: LILAC, 5: PINK}[g['tier']]
    for x, y, z in dict.fromkeys((g['front'], g['back'])):
        box(x-6, y+1, z, x+6, y+9, z, BEAM)
        for i in span(-5, 5):
            box(x+i, y+1, z, x+i, y+8, z, RED if i%2 else LACQUER)
            for j in (1, 7, 9):
                put(x+i, y+j, z, GOLD, 'tile')
        for j, w in enumerate((0, 1, 2, 1, 0), 1):
            box(x-w, y+j, z, x+w, y+j, z, PAPER if j == 3 else c, 'gensokyou:eientei_seal')
        for k in (-5, 5):
            box(x+k, y+2, z, x+k, y+6, z, c, 'lamp')
