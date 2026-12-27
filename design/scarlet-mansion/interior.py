"""The pendulum nave, open side galleries, clockwork, mirror cells and ray gallery."""
from math import atan2, hypot, sin
from random import Random

from drawing import (ASH, BLUE, BRASS, GOLD, ICE, INK, IVORY, LEAF, LIGHT, NIGHT, OAK,
                     PURPLE, RED, ROSE, SLATE, STONE, TEA, WINE, box, chandelier, chest, column,
                     gate, key, put, rim, rose, runner, shell, span, stair)


def parquet(x1, z1, x2, z2, colors, stride=8):
    for x in span(x1, x2):
        for z in span(z1, z2):
            if x % stride == z % stride == 0:
                put(x, 0, z, LIGHT, 'lamp')
            else:
                put(x, 0, z, colors[(x//4 + z//4) % 2], 'wood')


def study():
    parquet(-143, -3, -45, 61, (ASH, SLATE))
    runner(-94, 0, -3, 61)
    # Circulating stacks. Five gilt bookends; the central reading desk carries the clue.
    for x in (-134, -119, -106, -82, -69, -54):
        for z in (4, 24, 46):
            if z == 46 and x >= -82:
                continue
            box(x-1, 1, z, x+1, 16, z+10, TEA, 'bookshelf')
            for h in (1, 6, 11, 16):
                box(x-1, h, z, x+1, h, z+10, OAK, 'wood')
            for zz in (z, z+10):
                column(x, 0, zz, 17)
            chandelier(x, 31, z+5, 10, 3)
    # Five aisles meet a reading gallery behind the shelves, stair at each end.
    box(-141, 9, 57, -47, 9, 61, OAK, 'wood')
    for x in (-141, -48):
        for k in span(1, 9):
            stair(x, k, 47+k, 'south', TEA, 3)
    for x in range(-134, -52, 9):
        put(x, 9, 58, LIGHT, 'lamp')
        box(x, 10, 61, x+6, 15, 61, BRASS, 'bookshelf')
        box(x, 10, 57, x+6, 10, 57, GOLD, 'wood_fence', west='true', east='true')
    for x, z, element, color in ((-134, 38, 2, GOLD), (-119, 18, 0, LEAF), (-106, 38, 3, IVORY),
                                 (-82, 18, 4, 0x599DFF), (-69, 38, 1, RED)):
        box(x-2, 4, z-4, x+2, 11, z-4, color, 'bookshelf')
        rose(x, 8, z-3, 3, color, 5)
        key(x, 0, z, 'elements', element, color)
    for x in (-91, -76, -61):
        box(x-5, 1, 51, x+4, 1, 52, OAK, 'wood')
        for xx in (x-4, x, x+3):
            put(xx, 2, 51, LIGHT, 'lamp')
            stair(xx, 1, 54, 'south', WINE)
    for x, z in ((-139, 3), (-109, 53), (-51, 10)):
        chest(x, 1, z, 'east', 'library')
    chest(-96, 10, 59, 'north', 'library')


def banquet():
    parquet(45, -3, 143, 61, (STONE, IVORY))
    runner(94, 0, -3, 61)
    for x in (67, 121):
        for z in (6, 21, 37, 55):
            column(x, 0, z, 30, INK)
        for side in (-1, 1):
            xx = x+side*10
            box(xx-1, 1, 10, xx+1, 1, 36, TEA, 'wood')
            for z in range(11, 36, 4):
                put(xx, 2, z, LIGHT, 'lamp')
                for s in (-1, 1):
                    put(xx+s, 2, z+1, IVORY, 'tile_slab')
                    stair(xx+3*s, 1, z+1, 'east' if s == 1 else 'west', WINE)
            chandelier(xx, 31, 23, 17, 4)
    # Servants' passage behind the wine wall; enter through heavy curtains.
    for x in (53, 68, 113, 128):
        box(x, 1, 50, x+10, 9, 51, OAK, 'wood')
        for h in (2, 5, 8):
            box(x, h, 50, x+10, h, 50, BRASS, 'bookshelf')
        box(x+2, 1, 56, x+8, 1, 58, TEA, 'wood')
        for xx in (x+3, x+7):
            put(xx, 2, 57, LIGHT, 'lamp')
    for x in (64, 124):
        box(x, 1, 50, x+3, 8, 50, WINE, 'curtain', facing='north')
    for x, z in ((49, 4), (140, 34), (58, 60), (136, 59)):
        chest(x, 1, z, 'north')


def nave_details():
    # Paired textile panels, fluted pilasters and a gilded coffered vault.
    for x in span(-43, 43):
        for z in span(1, 68):
            if (x+5) % 10 == 0 or z % 10 == 0:
                put(x, 36, z, BRASS, 'wood')
                if (x+5) % 10 == 0 and z % 10 == 0:
                    put(x, 35, z, LIGHT, 'lamp')
    for s in (-1, 1):
        for a in (15, 33):
            x = a*s
            box(x-4, 10, 1, x+4, 31, 1, RED, 'wood')
            for i in span(-4, 4):
                box(x+i, 5+abs(i), 1, x+i, 9, 1, WINE, 'wood')
                put(x+i, 4+abs(i), 1, GOLD, 'tile')
            rose(x, 21, 2, 5, ICE, 4)
            for i in (-4, 4):
                box(x+i, 10, 1, x+i, 31, 1, BRASS, 'tile')
        for z in (6, 18, 30, 56):
            column(s*42, 0, z, 36, STONE)
        for z in (12, 24, 62):
            for j in span(-4, 4):
                h = 23 - abs(j)*2
                box(s*43, 5, z+j, s*43, h, z+j, BLUE if j%2 else INK, 'wood')
                put(s*43, h+1, z+j, GOLD, 'tile')
                if j % 2:
                    box(s*43, 8, z+j, s*43, h-1, z+j, LIGHT, 'lamp')
        for z in (8, 18, 28, 37, 49, 60):
            for x in (12, 31):
                box(s*x, 1, z, s*x, 3, z, BRASS, 'wood_fence')
                put(s*x, 4, z, LIGHT, 'lamp')
                put(s*x, 5, z, ROSE, 'tile_slab')
    for j in range(3):
        for s in (-1, 1):
            x = s*(9+6*j)
            box(x, 24, 1, x, 28, 1, LIGHT, 'lamp')


def foyer():
    shell(-44, 0, 44, 69, 0, 37, WINE, OAK)
    for s in (-1, 1):
        x = s*94
        shell(x-50, -4, x+50, 62, 0, 31, WINE, INK)
        # Wide arched cross-axis, directly walkable in either direction.
        for dz in span(-6, 6):
            box(s*44, 1, 43+dz, s*44, 16-abs(dz), 43+dz, None)
            put(s*44, 17-abs(dz), 43+dz, GOLD, 'tile')
        for z in (9, 26, 56):
            column(s*34, 0, z, 37)
        chest(s*39, 1, 6)
    study()
    banquet()
    parquet(-43, 1, 43, 68, (STONE, IVORY))
    for z in span(40, 46):
        for x in span(-94, 94):
            put(x, 0, z, GOLD if z in (40, 46) else WINE, 'wood')
    runner(0, 0, 32, 69, 6)
    box(-8, 22, 1, 8, 22, 12, RED, 'wood')
    for k in span(1, 22):
        z = 35-k
        stair(0, k, z, 'north', RED, 15)
        for x in (-8, 8):
            box(x, 1, z, x, k, z, OAK, 'wood')
            put(x, k+1, z, LIGHT if k % 4 == 0 else BRASS, 'lamp' if k % 4 == 0 else 'tile')
    for x in (-8, 8):
        for z in (3, 11):
            column(x, 0, z, 22)
    chest(0, 1, 16, 'north', 'library')
    for z in (15, 43):
        chandelier(0, 37, z, 7, 6)
    # Short to long, deliberately not left-to-right.
    box(-24, 32, 53, 24, 33, 53, OAK, 'wood')
    for x, h, value in ((-20, 13, 1), (0, 7, 2), (20, 19, 0)):
        box(x, h, 53, x, 36, 53, GOLD, 'gensokyou:scarlet_cog')
        for dx in span(-3, 3):
            for dy in span(-3, 3):
                if hypot(dx, dy) <= 3.3:
                    put(x+dx, h+dy, 53, LIGHT if hypot(dx, dy)<2.4 else BRASS, 'gensokyou:scarlet_clue')
        key(x, 0, 55, 'pendulum', value)
    runner(24, 0, 1, 39, 3)
    nave_details()
    gate('entrance', 3, (0, 0, 69))
    gate('basement', 5, (24, 0, 0), (0, -80, 123))


def clockwork():
    shell(-41, -76, 41, 0, 16, 49, SLATE, INK)
    box(-40, 22, -6, 40, 22, -1, TEA, 'wood')
    box(-40, 28, -75, 40, 28, -67, TEA, 'wood')
    for x in (-27, 27):
        for i in span(1, 6):
            stair(x, 16+i, -13+i, 'south', GOLD, 5)
        for z in (-20, -42, -60):
            column(x, 16, z, 33)
            chandelier(x, 49, z, 13, 6)
        chest(x, 17, -30, 'south', 'clock')
        chest(x, 29, -72, 'south', 'clock')
    for x in range(-35, 36, 7):
        for z in range(-63, -12, 7):
            put(x, 16, z, LIGHT, 'lamp')
    for i in range(5):
        x, y, z = 0, 23+i, -13-i*12
        box(x, 17, z, x, y-1, z, OAK, 'wood')
        for dx in span(-5, 5):
            for dz in span(-5, 5):
                r, a = hypot(dx, dz), atan2(dz, dx)
                if r < 4.5 or r < 5.6 and abs(sin(4*a)) < .6:
                    c = GOLD if r > 3.5 else (BRASS if abs(dx*dz)<2 else OAK)
                    put(x+dx, y, z+dz, c, 'gensokyou:scarlet_cog')
        key(2, y, z, 'gear', i)
    gate('clock', 4, (0, 22, 0))
    shell(-41, -119, 41, -76, 28, 49, WINE, NIGHT)
    gate('gallery', 4, (0, 28, -76), requires='gear')
    # Three parallel colonnades. Match the number of drops to the row, south to north.
    for row, z in enumerate((-86, -97, -108)):
        for lane, x in enumerate((-22, 0, 22)):
            for side in (-7, 7):
                column(x+side, 28, z, 21, INK)
            drops = 1 + (lane+1) % 3
            for i in range(drops):
                xx = x + (2*i - drops+1)*2
                box(xx, 41, z, xx, 48, z, BRASS, 'wood_fence')
                box(xx, 38, z, xx, 40, z, ROSE, 'gensokyou:scarlet_clue')
                put(xx, 37, z, LIGHT, 'gensokyou:scarlet_clue')
            key(x, 28, z, 'mist', row*3+drops-1, ROSE)
            for dx in (-4, 4):
                for dz in (-4, 4):
                    put(x+dx, 28, z+dz, RED, 'lamp')
        for x in (-11, 11):
            box(x, 29, z-3, x, 46, z+3, OAK, 'wood')
    for x in (-37, 37):
        chest(x, 29, -114, 'south', 'clock')


def mirrors():
    shell(-60, 23, 60, 123, -80, -69, NIGHT, SLATE)
    # A perfect maze reflected across both axes around a navigable cross. The corridors are
    # full height so flight and walking see the same maze. Coordinates describe wall segments.
    rng = Random(41)
    passages, distance = set(), {(0, 0): 0}

    def visit(a, b):
        steps = [(1, 0), (0, 1), (-1, 0), (0, -1)]
        rng.shuffle(steps)
        for da, db in steps:
            n = a+da, b+db
            if 0 <= n[0] < 6 and 0 <= n[1] < 5 and n not in distance:
                passages.add((2*a+da, 2*b+db))
                distance[n] = distance[a, b] + 1
                visit(*n)

    visit(0, 0)
    deep = max(distance, key=distance.get)
    reward = max((p for p in distance if p != deep), key=lambda p: sum(p))
    for n, (sx, sz) in enumerate(((-1, -1), (1, -1), (1, 1), (-1, 1))):
        c = (ICE, PURPLE, ROSE, GOLD)[n]
        def wall(i, j):
            x, z = sx*i, 73+sz*j
            box(x, -79, z, x, -70, z, BLUE if (i+j)%9 else INK, 'tile')
            for k in (-79, -71):
                lit = (i+j)%9 == 0
                put(x, k, z, c if lit else ASH, 'lamp' if lit else 'tile')
        for a in range(6):
            for b in range(5):
                i, j = 5+9*a, 4+9*b
                put(sx*(i+4), -80, 73+sz*(j+4), c, 'lamp')
                for k in span(0, 9):
                    if (2*a-1, 2*b) not in passages and (a or b or k not in range(3, 7)):
                        wall(i, j+k)
                    if (2*a, 2*b-1) not in passages:
                        wall(i+k, j)
        for i in span(5, 60):
            wall(i, 49)
        for j in span(4, 49):
            wall(59, j)
        key(sx*(9+deep[0]*9), -80, 73+sz*(8+deep[1]*9), 'mirror', n, c)
        chest(sx*(10+reward[0]*9), -79, 73+sz*(8+reward[1]*9), 'south', 'vault')
    for i in range(-48, 49, 6):
        for s in (-2, 2):
            put(s, -80, 73+i, ICE, 'lamp')
            put(i, -80, 73+s, ICE, 'lamp')
    shell(-10, -17, 10, 23, -80, -72, NIGHT, SLATE)
    gate('rays', 5, (0, -80, 23), requires='mirror')
    for z, gap in ((14, -6), (3, 6), (-8, 0)):
        for x in span(-9, 9):
            for y in (-80, -72):
                safe = abs(x-gap) <= 1
                put(x, y, z, ICE if safe else RED, 'gensokyou:scarlet_gap' if safe else 'gensokyou:scarlet_beam')
    for x in (-7, 7):
        chest(x, -79, -14, 'south', 'vault')


def build():
    mirrors()
    foyer()
    clockwork()
