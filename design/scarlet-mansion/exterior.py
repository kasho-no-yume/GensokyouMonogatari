"""South parade court, carriage gate, ribbed roofs, lantern spires and the stopped clock."""
from math import atan2, cos, hypot, pi, sin

from drawing import (ASH, BLUE, BRASS, GOLD, ICE, INK, IVORY, LEAF, LIGHT, NIGHT, OAK, RED, ROSE,
                     SLATE, STONE, TEA, WINE, box, chest, column, put, rim, rose, runner, span)


def spire(x, z, y, r, h):
    # Octagonal belfry on moulded string courses, flared eaves and a gold lance.
    for k in span(0, h):
        radius = r + int(k in (1, h//2, h-1, h))
        for i in span(-radius, radius):
            for j in span(-radius, radius):
                edge = max(abs(i), abs(j), (abs(i)+abs(j))*.7)
                if not radius-1 < edge <= radius:
                    continue
                c = WINE if edge < radius else RED
                if k in (0, h, h//2):
                    c = INK
                elif k in (1, h-1, h//2+1):
                    c = GOLD
                elif min(abs(i), abs(j)) <= r//5 and 3 < k % (h//2) < h//2-2:
                    c = LIGHT if k % 4 else OAK
                elif abs(i) == abs(j) or min(abs(i), abs(j)) == r//5+1:
                    c = STONE
                put(x+i, y+k, z+j, c, 'lamp' if c == LIGHT else 'brick')
    for k in span(0, r*3):
        radius = round((r+1)*(1-k/(r*3))**1.35)
        for i in span(-radius, radius):
            for j in span(-radius, radius):
                a = max(abs(i), abs(j), (abs(i)+abs(j))*.7)
                if a > radius or a < radius-1 and k:
                    continue
                c = BRASS if (i == 0 or j == 0) else (SLATE if k%5 else INK)
                put(x+i, y+h+k+1, z+j, c, 'tile')
    peak = y+h+3*r+2
    box(x, peak-1, z, x, peak+5, z, GOLD, 'tile')
    box(x-1, peak+2, z, x+1, peak+2, z, GOLD, 'tile')
    put(x, peak+3, z, LIGHT, 'lamp')


def lancet(x, z, y, h, side=False):
    for i in span(-4, 4):
        top = h - abs(i)*2
        for k in span(0, top+1):
            c = LIGHT if k > h//2 else 0xFF9666
            if abs(i) == 4 or k == top or k == 0:
                c = STONE
            elif not i or k % 5 == 0 or k == top-1:
                c = INK
            elif abs(i) == 3:
                c = ROSE
            put(x if side else x+i, y+k, z+i if side else z, c, 'lamp' if c in (LIGHT, ROSE, 0xFF9666) else 'brick')


def roof(x1, z1, x2, z2, y, rise):
    for i in span(0, rise):
        a, b, c, d = x1+i, z1+i, x2-i, z2-i
        rim(a, b, c, d, y+i, INK if i%6 == 0 else (WINE if i%3 else RED))
        rim(a+1, b+1, c-1, d-1, y+i, SLATE)
        for x in (a, c):
            for z in (b, d):
                put(x, y+i, z, GOLD, 'tile')
        if i == rise:
            box(a, y+i, b, c, y+i, d, SLATE, 'tile')
            rim(a, b, c, d, y+i+1, BRASS)


def clock():
    # The clock sits forward of the red moon drum. Three layers keep its hands legible at the gate.
    rim(-27, -25, 27, 4, 50, RED, 'brick', 44)
    for y in (50, 53, 88, 91, 94):
        rim(-28, -26, 28, 5, y, GOLD if y in (53, 88) else INK)
    for s in (-1, 1):
        for z in (-19, -4):
            lancet(s*27, z, 57, 27, True)
        for x in (20, 25):
            box(s*x, 50, 4, s*x+1, 94, 6, STONE)
        spire(s*24, 2, 89, 5, 15)
    for i in span(-17, 17):
        for j in span(-17, 17):
            r = hypot(i, j)
            if r > 17.5:
                continue
            c = LIGHT
            if r > 16.5 or 14 < r <= 15:
                c = INK
            elif r > 15 or abs(r-10) < .55:
                c = GOLD
            elif 10 < r <= 14 and abs(sin(6*atan2(j, i))) < .28:
                c = WINE
            put(i, 71+j, 6, c, 'lamp' if c == LIGHT else 'tile')
    for n, a in ((9, 5*pi/6), (13, pi/6)):
        for k in range(n):
            x, y = round(k*cos(a)), 71+round(k*sin(a))
            box(x-1, y, 7, x+1, y+1, 7, INK, 'tile')
    box(-1, 70, 8, 1, 72, 8, GOLD, 'tile')
    roof(-28, -26, 28, 5, 95, 11)
    spire(0, -10, 106, 10, 26)


def moon_drum():
    # A second skin hides the edges of the artificial sky when seen from the estate.
    for s in (-1, 1):
        for i in range(-48, 49, 12):
            for side in (True, False):
                x, z = (s*56, -81+i) if side else (i, -81+s*56)
                if not side and s == 1 and abs(x) <= 24:
                    continue
                for j in span(-6, 6):
                    a, b = (x, z+j) if side else (x+j, z)
                    box(a, 74, b, a, 119, b, WINE if abs(j) < 6 else STONE)
                    for y in (76, 84, 112, 117):
                        put(a, y, b, GOLD if y in (84, 112) else INK, 'tile')
                    if abs(j) == 6:
                        box(a, 120, b, a, 124, b, STONE)
                        put(a, 125, b, GOLD, 'tile_slab')
                lancet(x, z, 86, 24, side)
                rose_x, rose_z = (x+s, z) if side else (x, z+s)
                if not side:
                    rose(rose_x, 80, rose_z, 3, ROSE, 4)
                for j in span(-6, 6):
                    a, b = (x+s, z+j) if side else (x+j, z+s)
                    put(a, 115-abs(j), b, GOLD, 'tile')
    for y in (72, 73, 118, 120):
        rim(-57, -138, 57, -24, y, GOLD if y in (73, 118) else INK)


def lantern_roof(x, z, y):
    # Ribbed roof lanterns over the ballroom and the great library.
    rim(x-18, z-21, x+18, z+21, y, RED, 'brick', 10)
    for s in (-1, 1):
        for i in (-12, 0, 12):
            rose(x+i, y+5, z+s*21, 4, ICE if x > 0 else ROSE, 6)
            box(x+s*18, y+2, z+i-2, x+s*18, y+7, z+i+2, LIGHT, 'lamp')
        for j in (-25, 25):
            spire(x+s*24, z+j, y, 3, 11)
    roof(x-20, z-23, x+20, z+23, y+10, 10)
    for i in span(-9, 9):
        box(x+i, y+30-abs(i), z-12, x+i, y+30-abs(i), z+12, SLATE if i else GOLD, 'tile')
    for s in (-1, 1):
        for j in span(1, 9):
            box(x-j, y+30-j, z+12*s, x+j, y+30-j, z+12*s, WINE)
        rose(x, y+24, z+12*s, 3, ROSE, 4)


def facade():
    # Central load-bearing drum under the moon hall, between the two great wings.
    for x in (-44, 44):
        box(x, 1, -133, x, 73, -1, WINE)
    box(-44, 1, -133, 44, 73, -133, WINE)
    box(-44, 50, -1, 44, 73, -1, WINE)
    for y in (12, 34, 56):
        for i in range(-36, 37, 12):
            lancet(i, -134, y-5, 16)
    for y in (73, 75, 117, 120):
        rim(-55, -136, 55, -26, y, INK if y in (73, 117) else GOLD)
    moon_drum()
    for s in (-1, 1):
        x = s*94
        roof(x-51, -112, x+51, -3, 49, 19)
        lantern_roof(x, -57, 69)
        roof(x-52, -3, x+52, 64, 32, 13)
        for j in range(-36, 37, 12):
            for k in range(13):
                put(x+j, 32+k, 64-k, BRASS, 'tile')
            for k in range(19):
                put(x+j, 49+k, -3-k, BRASS, 'tile')
                put(x+51*s-k*s, 49+k, -57+j, BRASS, 'tile')
        for j in (-28, 28):
            box(x+j-2, 46, 22, x+j+2, 54, 26, WINE)
            box(x+j-3, 54, 21, x+j+3, 55, 27, INK, 'tile')
            rim(x+j-2, 22, x+j+2, 26, 56, GOLD)
        for z in (-128, -34):
            spire(48*s, z, 120, 6, 16)
        for z in (-104, -22, 47):
            spire(150*s, z, 0, 6, 52 if z < 0 else 41)
        for z in range(-95, -14, 12):
            lancet(s*144, z, 5, 19, True)
            lancet(s*144, z, 26, 19, True)
        for z in range(1, 43, 12):
            lancet(s*145, z, 4, 24, True)
        for i in range(-36, 37, 12):
            lancet(x+i, -111, 9, 27)
            lancet(x+i, 62, 4, 23)
            # Deep buttresses and a covered walk in front of each wing.
            column(x+i, 0, 68, 17, STONE)
            box(x+i, 17, 63, x+i, 17, 68, BRASS, 'tile')
            for k in span(-6, 6):
                put(x+i+k, 17-abs(k), 68, GOLD, 'tile')
        box(x-42, 18, 63, x+42, 18, 69, SLATE, 'tile')
        box(x-42, 19, 68, x+42, 19, 69, GOLD, 'tile_slab')
        for i in (49, 139):
            spire(i*s, 69, 0, 6, 51 if i == 49 else 39)
        for i in (60, 94, 128):
            # Little dormers rise out of the slope, not a continuous flat roof.
            box(i*s-5, 33, 58, i*s+5, 39, 61, WINE)
            rose(i*s, 37, 62, 3, ICE, 4)
            for k in span(-6, 6):
                box(i*s+k, 44-abs(k), 53, i*s+k, 44-abs(k), 63, INK, 'tile')
        for xx in (22, 35):
            lancet(xx*s, 69, 5, 26)
            column(xx*s, 0, 75, 32, IVORY)
            box(xx*s-1, 32, 69, xx*s+1, 33, 75, STONE)
        spire(s*36, 33, 41, 6, 29)
    roof(-45, 0, 45, 71, 38, 15)
    # Proscenium, broken pediment and rose glass above the entrance seal.
    for s in (-1, 1):
        for x in (8, 11):
            column(s*x, 0, 73, 15, STONE)
        for j in range(14):
            box(j*s, 23-j//2, 70, j*s, 23-j//2, 76, INK, 'tile')
            put(j*s, 22-j//2, 76, GOLD, 'tile')
    rose(0, 30, 69, 9, ROSE, 12)
    clock()


def garden(x, z):
    # Parterres with inset roses surrounding a faceted, blue-glass fountain.
    for i in span(-23, 23):
        for j in span(-19, 19):
            r = hypot(i, j)
            if r < 9:
                put(x+i, 1, z+j, STONE if r >= 8 else BLUE, 'brick' if r >= 8 else 'tile')
                if r < 7.2 and abs(i*j) < 2:
                    put(x+i, 2, z+j, ICE, 'lamp')
            if min(abs(i), abs(j)) > 3 and r > 13:
                edge = min(23-abs(i), 19-abs(j), abs(i)-4, abs(j)-4)
                c = LEAF if edge < 2 else 0x255158
                put(x+i, 1, z+j, c, 'wood')
                if edge == 0 or (abs(i)+abs(j)) % 6 == 0:
                    put(x+i, 2, z+j, LEAF if not edge else ROSE, 'wood' if edge == 0 else 'tile_slab')
    column(x, 1, z, 7, STONE)
    for k in span(0, 5):
        for s in (-1, 1):
            put(x+s*k, 10-k*k//4, z, ICE, 'lamp')
            put(x, 10-k*k//4, z+s*k, ICE, 'lamp')


def grounds():
    for x in span(-168, 167):
        for z in span(-148, 139):
            c = ASH if (x//6+z//6) % 2 else STONE
            put(x, 0, z, c)
    runner(0, 0, 69, 139, 7)
    for h, c in ((1, INK), (2, RED), (3, WINE), (4, WINE), (5, WINE), (6, GOLD), (7, INK)):
        rim(-162, -141, 162, 127, h, c, 'brick')
    box(-10, 1, 127, 10, 7, 127, None)
    for s in (-1, 1):
        for z in (-138, 125):
            spire(s*159, z, 0, 5, 16)
        for i in (15, 25):
            spire(s*i, 125, 0, 5, 25 if i == 15 else 14)
        for x in (57, 116):
            garden(s*x, 97)
        for x in (16, 87, 149):
            for z in (83, 96, 109):
                column(s*x, 0, z, 6)
                box(s*x-1, 7, z-1, s*x+1, 8, z+1, LIGHT, 'lamp')
                box(s*x-1, 9, z-1, s*x+1, 9, z+1, SLATE, 'tile_slab')
        for x in (37, 81, 109, 137):
            for z in (76, 118):
                box(s*x, 1, z, s*x, 12, z, OAK, 'wood')
                for k in range(12):
                    r = (13-k)//4
                    box(s*x-r, 4+k, z-r, s*x+r, 4+k, z+r, LEAF if k%3 else 0x255158, 'wood')
        chest(s*83, 1, 66, 'south')
        chest(s*149, 1, -117, 'north', 'library')
        chest(s*154, 1, 115, 'west' if s == 1 else 'east')
        # Hasty, mismatched crate barricades. The surviving passage alternates left and right.
        for i in range(-2, 4):
            x, z = s*i*3, 99+s*8
            high = 1+(i+2)%3
            for k in range(high):
                box(x-1, 1+3*k, z-1, x+1, 3+3*k, z+1, TEA if (i+k)%2 else OAK, 'wood')
                box(x, 1+3*k, z+1, x, 3+3*k, z+1, BRASS, 'tile')
            put(x, 3*high+1, z, LIGHT, 'lamp')
    for x in span(-12, 12):
        y = 20-abs(x)
        box(x, y, 123, x, y+3, 128, RED)
        box(x, y+4, 122, x, y+4, 129, SLATE, 'tile')
        put(x, y, 129, GOLD, 'tile')
    rose(0, 20, 129, 4, ROSE, 6)
