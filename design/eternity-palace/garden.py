"""Ponds, courier lodges, the compass grove and the long-eared guardhouse."""
from math import atan2, cos, hypot, pi, sin
from random import Random

from drawing import (BEAM, BOARD, BRASS, CEDAR, CYAN, EDGE, GOLD, GRAVEL, HONEY,
                     INK, JADE, LACQUER, LEAF, MOSS, NIGHT, OUTDOORS, PAPER, PINK, RED,
                     SAND, SLATE, STONE, TILE, WATER, box, chest, disc, gate, key,
                     lantern, moon, post, put, rim, roof, shell, span, tower, wheel)


def bamboo(x, z, rng):
    h = rng.randrange(10, 25)
    c = rng.choice((MOSS, JADE, LEAF))
    box(x, 1, z, x, h, z, c)
    for j in range(3, h, 4):
        put(x, j, z, MOSS if c == LEAF else LEAF)
        if j < h-9:
            continue
        dx, dz = rng.choice(((1, 0), (-1, 0), (0, 1), (0, -1)))
        for k in (1, 2, 3):
            put(x+dx*k, j+int(k == 2), z+dz*k, LEAF if k == 2 else MOSS, 'wood_slab', type='top')


def hedge(x1, z1, x2, z2, rng):
    box(x1, 1, z1, x2, 2, z2, MOSS)
    for x in span(x1, x2):
        for z in span(z1, z2):
            if rng.randrange(4) == 0:
                bamboo(x, z, rng)


def path_lamp(x, z):
    box(x-1, 1, z-1, x+1, 1, z+1, STONE, 'brick_slab', type='bottom')
    box(x, 1, z, x, 3, z, SLATE, 'brick')
    put(x, 4, z, HONEY, 'lamp')
    box(x-1, 5, z-1, x+1, 5, z+1, TILE, 'tile_slab', type='bottom')
    put(x, 6, z, BRASS, 'tile_slab', type='bottom')


def moon_garden():
    # Floor and outer limit of each open encounter. Keep a full extra plane clear on five sides.
    OUTDOORS['courtyard'] = [-65, 1, 2, 65, 64, 120]
    OUTDOORS['grove'] = [88, 1, 13, 168, 48, 93]
    box(-67, 0, 0, 67, 0, 122, SAND, 'brick')
    for i, c in enumerate((INK, BRASS, JADE, JADE, GOLD)):
        rim(-67+i, i, 67-i, 122-i, 0, c)
    for x in (-58, 58):
        for z in (9, 113):
            wheel(x, 0, z, 5, CYAN)
    # A pair of long-eared shadows in a moon disc, encircled by waves.
    disc(0, 0, 61, 49, JADE)
    for r in (49, 44, 37):
        wheel(0, 0, 61, r, CYAN if r != 44 else PAPER, 16)
    disc(0, 0, 61, 36, PAPER, 'brick')
    for s in (-1, 1):
        c = LACQUER if s == 1 else SLATE
        for dx in span(-34, 34):
            for dz in span(-34, 34):
                if ((dx-14)**2/100 + (dz-10)**2/144 < 1 or hypot(dx-10, dz+3) < 7.6
                        or hypot(dx-24, dz-11) < 3.6 or hypot(dx-7, dz-19) < 4.1
                        or ((dx-11+.52*(dz+8))/3)**2 + ((dz+16)/11)**2 < 1
                        or ((dx-6+.12*(dz+9))/2.6)**2 + ((dz+16)/10)**2 < 1):
                    put(s*dx, 0, 61+dz, c, 'tile')
        disc(s*7, 0, 57, 1, PINK, 'lamp')
    for x in span(-60, 60):
        for z in span(7, 115):
            d = hypot(x, z-61)
            if 50 < d and (round(d+sin(atan2(x, z-61)*18)*2)%6 == 0):
                put(x, 0, z, GRAVEL, 'brick')
    # The eastern glade is a second, smaller outdoor contact point behind the grove.
    disc(128, 0, 53, 42, MOSS, 'brick')
    for i in range(5):
        disc(128, 0, 53, 40-i*8, JADE if i%2 else LEAF, 'brick', 39-i*8)
    for a in range(0, 360, 45):
        t = a*pi/180
        disc(128+round(35*sin(t)), 0, 53+round(35*cos(t)), 2, HONEY, 'lamp')
    for r in (41, 42):
        rim(128-r, 53-r, 128+r, 53+r, 0, BRASS if r == 41 else BEAM)


def pond():
    # A dry landscape: concentric tile ripples and koi, crossed by a stepped vermilion bridge.
    for x in span(-177, -85):
        for z in span(3, 108):
            r = hypot((x+131)*1.16, z-57)+3*sin(z*.22)+2*cos(x*.18)
            if r < 50:
                c = STONE if r > 47 else WATER if int(r)%6 else EDGE
                put(x, 0, z, c, 'tile')
    for x, z, r in ((-150, 29, 9), (-105, 74, 7), (-148, 87, 6), (-111, 33, 5)):
        disc(x, 0, z, r+4, EDGE, 'tile', r+3)
        disc(x, 0, z, r, MOSS, 'brick')
        for i in range(4):
            disc(x-2+i//2, 1+i, z-2, 4-i, SLATE if i < 3 else LEAF, 'brick')
        path_lamp(x+3, z+2)
    for x, z in ((-132, 39), (-122, 83), (-161, 67), (-102, 44)):
        for n in range(-5, 6):
            a = 1 if abs(n) < 4 else 0 if n < 5 else 2
            box(x+n, 0, z-a, x+n, 0, z+a, PAPER if n in (1, 2, -4) else RED, 'tile')
    for x in span(-173, -85):
        d = abs(x+129)
        h = max(0, min(6, (42-d)//4))
        box(x, h, 54, x, h, 60, BOARD)
        for z in (53, 61):
            box(x, h, z, x, h+1, z, RED)
            if d%8 == 0:
                box(x, 1, z, x, h+2, z, LACQUER)
                put(x, h+3, z, HONEY, 'lamp')
    chest(-129, 1, 57, 'medicine')
    chest(-161, 1, 18)
    chest(-143, 1, 89)


def storehouse(x, z, apothecary):
    # Through-plan lodges, with a walk behind the screens, a packing mezzanine and stairs.
    shell(x-29, z-24, x+29, z+24, 0, 13, PAPER, BOARD)
    for s in (-1, 1):
        box(x+s*29, 1, z-4, x+s*29, 8, z+4, None)
        box(x-4, 1, z+s*24, x+4, 8, z+s*24, None)
        box(x-4, 6, z+s*24, x+4, 8, z+s*24, JADE if apothecary else RED, 'curtain', facing='south')
        for i in range(-24, 25, 8):
            post(x+i, 0, z+s*26, 13)
            lantern(x+i, 7, z+s*27)
            if abs(i) > 4:
                box(x+i-2, 4, z+s*24, x+i+2, 9, z+s*24, PAPER, 'shoji', east='true', west='true')
                box(x+i, 1, z+s*24, x+i, 12, z+s*24, BEAM)
        box(x+12*s, 1, z-23, x+12*s, 6, z-3, CEDAR, 'bookshelf')
        box(x+12*s, 1, z+6, x+12*s, 6, z+18, CEDAR, 'bookshelf')
        for i in (-18, -8, 8, 18):
            lantern(x+8*s, 8, z+i)
            box(x+8*s, 10, z+i, x+8*s, 12, z+i, BRASS, 'wood_fence')
        for j in range(3):
            xx = x+s*(16+4*j)
            box(xx-1, 1, z+4, xx+1, j+2, z+8, CEDAR)
            box(xx-1, j+3, z+4, xx+1, j+3, z+8, BRASS, 'wood_slab', type='bottom')
    for j in range(7):
        box(x+19, 1+j, z-2-j, x+23, 1+j, z-2-j, BOARD, 'wood_stairs',
            facing='north', half='bottom', shape='straight', waterlogged='false')
    box(x+13, 7, z-23, x+28, 7, z-9, CEDAR)
    for i in (-17, -9, 10, 17):
        box(x-8, 1, z+i, x-3, 1, z+i+2, BOARD)
        for j in (-8, -5):
            put(x+j, 2, z+i+1, CYAN if apothecary else HONEY, 'lamp')
    roof(x, 14, z, 34, 29, 11)
    chest(x-18, 1, z+20)
    chest(x+25, 8, z-20, 'medicine')
    chest(x-18, 1, z-18, 'medicine' if apothecary else 'caravan')


def grove(rng):
    # Four way-stations. Count the hanging gold lights: east, north, west, south.
    for s in (-1, 1):
        hedge(s*90-2, 162, s*90+2, 214, rng)
        for a, b, c, d in ((12, 163, 43, 167), (55, 163, 87, 166), (10, 173, 14, 183),
                           (24, 175, 67, 178), (73, 171, 76, 195), (30, 183, 34, 197),
                           (10, 192, 20, 195), (46, 194, 50, 204), (56, 199, 76, 202),
                           (12, 211, 37, 214), (45, 212, 87, 215)):
            hedge(*((a, b, c, d) if s == 1 else (-c, b, -a, d)), rng)
        for x, z in ((81, 168), (39, 196), (68, 207)):
            chest(s*x, 1, z)
        for x, z in ((21, 181), (38, 171), (37, 202), (62, 193), (6, 214)):
            path_lamp(s*x, z)
    wheel(0, 0, 188, 11, JADE)
    for i in span(-7, 7):
        put(i, 0, 188, BEAM)
        put(0, 0, 188+i, RED if i < 0 else INK, 'gensokyou:eientei_clue')
    for i in range(4):
        for s in (-1, 1):
            put(s*i, 0, 180+i, RED, 'gensokyou:eientei_clue')
    for i, (x, z, count) in enumerate(((0, 167, 2), (55, 187, 1), (0, 205, 4), (-55, 187, 3))):
        for s in (-1, 1):
            post(x+s*5, 0, z-2, 9, LACQUER)
        box(x-6, 9, z-2, x+6, 9, z-2, BEAM)
        for j in range(count):
            lantern(x-count+1+j*2, 7, z-2, block='gensokyou:eientei_clue')
        roof(x, 10, z-2, 7, 3, 2)
        key(x, 0, z, 'compass', i, CYAN)


def guardhouse():
    shell(-36, 128, 36, 158, 0, 13, SAND)
    for z, correct in ((151, 10), (143, -10), (135, 0)):
        box(-35, 1, z, 35, 12, z, BEAM)
        for x in (-10, 0, 10):
            box(x-2, 1, z, x+2, 5, z, None)
            box(x-2, 6, z, x+2, 6, z, RED)
            for s in (-1, 1):
                h = 11 if x == correct or s == (1 if x < 0 else -1) else 9
                box(x+2*s, 7, z, x+2*s, h, z, PINK, 'gensokyou:eientei_ears')
                box(x+3*s, 7, z, x+3*s, h, z, PAPER, 'gensokyou:eientei_ears')
                box(x+3*s, 1, z, x+3*s, 5, z, CEDAR)
        for s in (-1, 1):
            moon(24*s, 6, z, 4, HONEY, SLATE, s*3)
    for s in (-1, 1):
        for z in (147, 139):
            box(20*s, 1, z-2, 20*s, 5, z+2, JADE, 'curtain', facing='east')
            chest(30*s, 1, z)
        for j in range(7):
            post(s*(6+j*5), 0, 160, 13)
    roof(0, 14, 143, 41, 18, 9)
    gate('entrance', 3, (0, 0, 158), requires='compass')
    gate('courtyard', 3, (0, 0, 128), requires='ears')


def build():
    rng = Random(8015)
    box(-194, 0, -236, 189, 0, 243, MOSS, 'brick')
    box(-182, 0, -227, 182, 0, 218, GRAVEL, 'brick')
    for j, color in enumerate((STONE, BEAM, PAPER, PAPER, PAPER, PAPER, BEAM, TILE)):
        rim(-182, -227, 182, 218, j+1, color, 'brick' if j < 6 else 'tile')
    for i in (0, 1, 2):
        rim(-183+i, -228+i, 183-i, 219-i, 8+i%2, SLATE)
    for x in range(-168, 169, 12):
        for z in (-227, 218):
            box(x, 1, z, x, 7, z, CEDAR)
    # A grove around the compound, with two narrow passages behind the storehouses.
    for s in (-1, 1):
        for x, z in ((161, 211), (159, 111), (115, 206), (95, 135), (177, 40), (174, -47)):
            hedge(x*s-4, z-6, x*s+4, z+6, rng)
        for z in range(-199, 199, 12):
            for _ in range(3):
                bamboo(s*rng.randint(185, 186), z+rng.randrange(9), rng)
        for x in range(28, 179, 6):
            bamboo(s*x, rng.randrange(222, 233), rng)
            bamboo(s*x, -231, rng)
        for a, z in ((169, 202), (175, -215)):
            box(s*a-9, 1, z-9, s*a+9, 8, z+9, STONE, 'brick')
            tower(s*a, 9, z, 9, 2)
        chest(175*s, 1, -141, 'stars')
        chest(83*s, 1, -219, 'stars')
        chest(106*s, 1, 109)
        storehouse(131*s, 155, s < 0)
        # Covered promenades around the entire forecourt.
        for j in range(2):
            x = s*(71+j*10)
            for z in range(2, 158, 12):
                post(x, 0, z, 9)
                lantern(x, 6, z+1)
            box(x, 8, -2, x, 9, 157, BEAM)
        box(s*76-6, 0, -2, s*76+6, 0, 157, BOARD)
        roof(s*76, 10, 78, 8, 81, 4)
    box(-9, 1, 217, 9, 10, 219, None)
    box(-10, 0, 215, 10, 0, 243, GRAVEL, 'brick')
    for s in (-1, 1):
        for z in (213, 223):
            for x in (9, 17):
                post(x*s, 0, z, 15)
            lantern(6*s, 10, z)
            box(-20, 12, z, 20, 14, z, LACQUER)
        for z in (230, 238):
            path_lamp(7*s, z)
    roof(0, 15, 218, 26, 11, 5)
    tower(0, 20, 218, 10, 1)
    moon(0, 24, 228, 3, PAPER, NIGHT, 3)
    grove(rng)
    guardhouse()
    pond()
    moon_garden()
