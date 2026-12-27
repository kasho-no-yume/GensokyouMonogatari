"""Shared masonry and interaction marks. Local zero is the grand stair's ground floor."""
from math import cos, hypot, pi, sin

IVORY, STONE, ASH, INK = 0xFFE6C8, 0xCCAAA4, 0x89687B, 0x302439
WINE, RED, ROSE, BLUSH = 0x731D39, 0xC63442, 0xEB5761, 0xFFABA0
SLATE, BLUE, NIGHT, PURPLE = 0x514663, 0x655892, 0x211D42, 0x9F64BC
OAK, TEA, GOLD, BRASS = 0x693644, 0xA65744, 0xFFCE68, 0xCE823E
LIGHT, ICE, LEAF = 0xFFDB97, 0x8EFAFA, 0x347268
VECTOR = {'north': (0, -1), 'south': (0, 1), 'west': (-1, 0), 'east': (1, 0)}
CELLS = {}
CHESTS, GATES, KEYS, ARENAS, CUTS = [], [], [], {}, []


def span(a, b):
    return range(a, b + 1)


def put(x, y, z, rgb, block='brick', **props):
    CELLS[x, y, z] = (block, rgb, tuple(sorted(props.items())))


def box(x1, y1, z1, x2, y2, z2, rgb, block='brick', **props):
    state = block, rgb, tuple(sorted(props.items()))
    for x in span(x1, x2):
        for z in span(z1, z2):
            for y in span(y1, y2):
                if rgb is None:
                    CELLS.pop((x, y, z), None)
                else:
                    CELLS[x, y, z] = state


def rim(x1, z1, x2, z2, y, rgb, block='tile', height=1):
    for z in (z1, z2):
        box(x1, y, z, x2, y+height-1, z, rgb, block)
    for x in (x1, x2):
        box(x, y, z1, x, y+height-1, z2, rgb, block)


def shell(x1, z1, x2, z2, y, top, wall, ceiling):
    if y < 0:
        CUTS.append([x1+1, y+1, z1+1, x2-1, top-1, z2-1])
    box(x1, y, z1, x2, y, z2, STONE)
    rim(x1, z1, x2, z2, y+1, wall, 'brick', top-y-1)
    for h, rgb in [(1, INK), (2, GOLD), (top-y-2, BRASS), (top-y-1, INK)]:
        rim(x1, z1, x2, z2, y+h, rgb)
    box(x1, top, z1, x2, top, z2, ceiling, 'tile')


def stair(x, y, z, facing, rgb=RED, width=1):
    box(x-width//2, y, z, x+width//2, y, z, rgb, 'tile_stairs', facing=facing,
        half='bottom', shape='straight', waterlogged='false')


def chest(x, y, z, facing='south', loot='estate'):
    CHESTS.append(dict(x=x, y=y, z=z, facing=facing, loot=loot))


def key(x, y, z, puzzle, value, rgb=ICE):
    """Diamond foot and a single lamp at hand level. y denotes the supporting floor."""
    for dx, dz in VECTOR.values():
        put(x+dx, y, z+dz, GOLD, 'tile')
    put(x, y+1, z, BRASS, 'wood')
    put(x, y+2, z, rgb, 'gensokyou:scarlet_'+puzzle)
    KEYS.append(dict(x=x, y=y+2, z=z, puzzle=puzzle, value=value))


def gate(name, tier, front, back=None, requires=''):
    """View from +Z to enter; the north face of the other mark always leads out."""
    back = back or front
    GATES.append(dict(name=name, tier=tier, front=front, back=back, requires=requires))
    for x, y, z in dict.fromkeys([front, back]):
        for d in range(-5, 6):
            h = 10 - abs(d)
            for k in span(1, h):
                edge = abs(d) == 5 or k == h
                put(x+d, y+k, z, GOLD if edge else (OAK if d % 2 else WINE), 'wood')
            put(x+d, y+h+1, z, INK, 'tile')
        for h in span(1, 6):
            w = 2 if h == 3 else 1 if h < 5 else 0
            for d in span(-w, w):
                put(x+d, y+h, z, LIGHT if abs(d) == w else ROSE, 'gensokyou:scarlet_seal')


def column(x, y, z, h, color=OAK):
    box(x, y+1, z, x, y+h, z, color, 'wood')
    for i, c in ((1, INK), (2, STONE), (3, GOLD), (h-2, GOLD), (h-1, STONE), (h, INK)):
        box(x-1, y+i, z-1, x+1, y+i, z+1, c, 'tile')
    for k in range(5, h-3, 9):
        put(x, y+k, z, LIGHT, 'lamp')


def rose(x, y, z, radius, color=ROSE, petals=8):
    """Tracery and jewel glass in a full, collision-solid wall."""
    from math import atan2
    for i in span(-radius, radius):
        for j in span(-radius, radius):
            r = hypot(i, j)
            if r > radius+.45:
                continue
            a = atan2(j, i) * petals / 2
            if r > radius-1:
                c = GOLD
            elif r < 1.6 or abs(r - radius*.55) < .45:
                c = LIGHT
            elif abs(sin(a))*r < 1.2:
                c = INK
            else:
                c = color if r < radius*(.49 + .36*abs(sin(a))) else PURPLE
            put(x+i, y+j, z, c, 'tile' if c in (GOLD, INK) else 'lamp')


def chandelier(x, y, z, drop, r):
    box(x, y-drop, z, x, y-1, z, BRASS, 'wood_fence')
    for j in range(8):
        a = pi*j/4
        for i in span(0, r):
            xx, zz = x+round(i*cos(a)), z+round(i*sin(a))
            put(xx, y-drop, zz, GOLD, 'tile_slab', type='top')
        put(xx, y-drop+1, zz, LIGHT, 'lamp')
        put(xx, y-drop-1, zz, ROSE, 'lamp')
    for i in (1, 2):
        put(x, y-drop-i, z, LIGHT, 'lamp')


def runner(x, y, z1, z2, w=4):
    for z in span(z1, z2):
        for i in span(-w, w):
            c = GOLD if abs(i) == w else WINE if abs(i) == w-1 else RED
            put(x+i, y, z, c, 'wood')
        if z % 6 == 0:
            for s in [-w, w]:
                put(x+s, y, z, LIGHT, 'lamp')
