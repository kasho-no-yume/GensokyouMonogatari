"""The two great halls. Everything visible in the fighting volume is flush inlay."""
from math import atan2, cos, hypot, pi, sin

from drawing import (ARENAS, BEAM, BOARD, BRASS, CEDAR, CYAN, GOLD, HONEY, INK,
                     LACQUER, NIGHT, PAPER, PINK, PLUM, RED, SLATE, TILE,
                     VIOLET, box, disc, lantern, moon, put, rim, roof, shell, span, wheel)


def medal(x, y, z, radius, royal):
    """Five overlapping flower petals / an astrolabe with three inclined orbits."""
    color = PINK if royal else CYAN
    disc(x, y, z, radius, NIGHT)
    wheel(x, y, z, radius, color, 20 if royal else 12)
    for i in span(-radius+3, radius-3):
        for j in span(-radius+3, radius-3):
            d = hypot(i, j)
            if d > radius-3:
                continue
            if royal:
                t = cos(5*atan2(i, j))
                r = (.59+.29*t)*radius
                if abs(d-r) <= .7:
                    put(x+i, y, z+j, PINK, 'lamp')
                elif d < r:
                    put(x+i, y, z+j, PLUM if d > r*.78 else VIOLET, 'tile')
            else:
                for a in (0, pi/3, -pi/3):
                    b = hypot(i*cos(a)+j*sin(a), 2.7*(j*cos(a)-i*sin(a)))
                    if abs(b-.86*radius) < .8:
                        put(x+i, y, z+j, CYAN if a else GOLD, 'lamp')
    disc(x, y, z, radius//5, GOLD, 'tile')
    disc(x, y, z, radius//5-1, PAPER, 'lamp')


def great_hall(cx, cz, r, high, royal):
    name, glow, dark = ('kaguya', PINK, PLUM) if royal else ('eirin', CYAN, SLATE)
    x1, x2, z1, z2 = cx-r, cx+r, cz-r, cz+r
    ARENAS[name] = [x1+1, 1, z1+1, x2-1, high-1, z2-1]
    shell(x1, z1, x2, z2, 0, high, dark, BOARD, NIGHT)
    # Floors: woven borders, a clock dial and a quiet lattice of flush ground lights.
    for y in (0, high):
        for i, c in ((1, BEAM), (2, GOLD), (3, dark), (4, dark), (5, BRASS), (9, dark), (10, GOLD)):
            rim(x1+i, z1+i, x2-i, z2-i, y, c)
        for i in range(-48, 49, 12):
            box(cx+i, y, z1+11, cx+i, y, z2-11, CEDAR if not y else dark)
            box(x1+11, y, cz+i, x2-11, y, cz+i, CEDAR if not y else dark)
        medal(cx, y, cz, (r-16 if y else r//2), royal)
        if not y:
            wheel(cx, y, cz, r-15, glow, 24)
        for dx in range(-r+6, r, 10):
            for dz in range(-r+6, r, 10):
                put(cx+dx, y, cz+dz, HONEY if not y else PAPER, 'lamp')
    # Interrupted courses of shutters and light screens. No open panes at any height.
    for level in range(0, high-10, 14):
        for y, c in ((3, BEAM), (4, BRASS), (12, CEDAR), (13, BEAM)):
            rim(x1, z1, x2, z2, level+y, c, 'wood')
        for i in span(-r+1, r-1):
            for x, z in ((cx+i, z1), (cx+i, z2), (x1, cz+i), (x2, cz+i)):
                if abs(i)%14 in (6, 7, 8):
                    box(x, level+1, z, x, level+14, z, RED if i%2 else LACQUER)
                    put(x, level+11, z, GOLD, 'tile')
                elif level != 0 or abs(i)%14 < 5:
                    for j in span(5, 11):
                        lit = i%3 != 0 and j != 8
                        put(x, level+j, z, (glow if j > 9 else PAPER) if lit else dark, 'lamp' if lit else 'wood')
    # Backdrop, facing the incoming player: moonrise over five mountains / an eclipse and epicycles.
    h = high//2
    box(cx-35, 3, z1, cx+35, high-3, z1, NIGHT, 'tile')
    moon(cx, h+4, z1, h-10, PAPER if royal else CYAN, NIGHT, 0 if royal else -12)
    for a in range(360):
        t = a*pi/180
        put(cx+round((h-5)*cos(t)), h+4+round((h-5)*sin(t)), z1, GOLD, 'tile')
        if not royal:
            for s in (-1, 1):
                put(cx+round(32*cos(t)), h+4+round(8*sin(t)+s*12*cos(t)), z1, GOLD, 'lamp')
    if royal:
        for i in span(-35, 35):
            for j, c in enumerate((VIOLET, PLUM, LACQUER)):
                height = round(17-j*4+cos(i*.24+j*3)*4+sin(i*.5)*2)
                box(cx+i, 3, z1, cx+i, height, z1, c, 'tile')
                put(cx+i, height+1, z1, PINK if j == 0 else BRASS, 'lamp')
    for s in (-1, 1):
        box(cx+s*36, 3, z1, cx+s*36, high-3, z1, GOLD, 'tile')
        for j in range(3):
            moon(cx+s*(r-13), 11+16*j, z1, 6, glow, dark, (j-1)*s*4)
    # Wrapped galleries, projecting eaves, red brackets, gold finials and raised ridge lantern.
    for side in (-1, 1):
        for i in range(-r+3, r, 10):
            for dx, dz, nx, nz in ((side*(r+3), i, side, 0), (i, side*(r+3), 0, side)):
                x, z = cx+dx, cz+dz
                box(x-1, 1, z-1, x+1, high, z+1, LACQUER)
                box(x+nx, 2, z+nz, x+nx, high-2, z+nz, RED)
                for k in range(13, high, 14):
                    box(x-2, k-2, z-2, x+2, k-2, z+2, BRASS)
                    lantern(x+nx*3, k-3, z+nz*3, glow)
    for k in range(14, high, 14):
        for j, c in enumerate((BRASS, TILE, SLATE, INK)):
            a = r+8-j
            rim(cx-a, cz-a, cx+a, cz+a, k+j//2, c)
        rim(x1-4, z1-4, x2+4, z2+4, k, BEAM, 'wood', 2)
    # Long irimoya crown. Recessing the upper roof breaks up the square mass below.
    roof(cx, high+1, cz, r+10, r+10, 10, TILE, 24)
    a = r-14
    rim(cx-a, cz-a, cx+a, cz+a, high+9, PAPER, 'brick', 10)
    for s in (-1, 1):
        for i in range(-a, a+1, 5):
            for x, z in ((cx+i, cz+s*a), (cx+s*a, cz+i)):
                box(x, high+10, z, x, high+19, z, RED)
                put(x, high+15, z, glow, 'lamp')
        moon(cx, high+14, cz+s*a, 4, glow, dark, -3)
    roof(cx, high+19, cz, a+9, a+3, 17, SLATE if royal else TILE)
    # Suspended gable on both long faces.
    for s in (-1, 1):
        z = cz+s*(r+5)
        for i in span(-23, 23):
            top = high+13-abs(i)//2
            box(cx+i, high-1, z, cx+i, top, z, PAPER if i%4 else CEDAR)
            box(cx+i, top, z-4, cx+i, top+1, z+4, SLATE, 'tile')
            put(cx+i, top+1, z+s*4, GOLD, 'tile')
        moon(cx, high+5, z, 4, glow, dark, 3)


def build():
    great_hall(-87, -137, 63, 56, False)
    great_hall(87, -137, 71, 70, True)
