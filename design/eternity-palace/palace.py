"""The long south-facing gallery: apothecary, moon observatory and frozen corridor."""
from math import cos, pi, sin

from drawing import (BEAM, BOARD, BRASS, CEDAR, CYAN, GOLD, HONEY, JADE, LACQUER,
                     LILAC, NIGHT, PAPER, PINK, PLUM, RED, SAND, SLATE, VIOLET, WATER,
                     box, chest, disc, gate, key, lantern, moon, post, put, rim, roof,
                     shell, span, tower, wheel)


def pharmacy():
    # Five medicine drawers. Read the bands of gold on each graduated flask.
    for i, (color, bands) in enumerate(zip((JADE, RED, SAND, PAPER, WATER), (2, 1, 3, 1, 2))):
        x = -139+i*26
        for s in (-1, 1):
            xx = x+s*9
            box(xx-1, 1, -34, xx+1, 6, -26, BEAM)
            box(xx-1, 2, -33, xx+1, 5, -27, BOARD, 'bookshelf')
            lantern(xx, 8, -27)
            post(x+s*6, 0, -27, 10)
        box(x-7, 10, -27, x+7, 10, -27, BEAM)
        box(x-6, 8, -27, x+6, 9, -27, color, 'curtain', facing='south')
        # A visible row of one, two or three luminous graduations across the belly.
        for j in range(10):
            width = 1 if j >= 7 else (2 if j in (0, 6) else 4)
            box(x-width, 3+j, -35, x+width, 3+j, -35, color, 'tile')
        box(x-2, 13, -35, x+2, 13, -35, BRASS, 'tile')
        for n in range(bands):
            box(x-2, 4+n*2, -34, x+2, 4+n*2, -34, GOLD, 'gensokyou:eientei_clue')
        key(x, 0, -24, 'medicine', i, color)
        box(x-4, 0, -23, x+4, 0, -20, color, 'tile')
    # The central flask faces the door; the passage to either side leads behind the shelves.
    for x in (-149, -102, -71, -25):
        chest(x, 1, -36, 'medicine')
    for x in (-112, -60):
        rim(x-4, -17, x+4, -13, 1, CEDAR, 'wood')
        box(x-4, 2, -17, x+4, 2, -13, BOARD, 'wood_slab', type='bottom')
        for i in (-2, 2):
            put(x+i, 3, -15, HONEY, 'lamp')


def observatory():
    # Partition encloses a second room from floor to ceiling, including the door's lintel.
    box(-151, 1, -39, -23, 17, -39, PLUM)
    for x in (-151, -23):
        box(x, 1, -74, x, 17, -39, BEAM)
    for j, x in enumerate((-119, -87, -55)):
        wheel(x, 0, -56, 13, LILAC, 12)
        for a in range(360):
            t = a*pi/180
            for s in (-1, 1):
                put(x+round(10*cos(t)), 10+round(s*6*sin(t)), -56+round(8*sin(t)),
                    BRASS if a%30 else PAPER, 'tile' if a%30 else 'lamp')
        moon(x, 10, -56, 4, PAPER, NIGHT, (j-1)*3, 'gensokyou:eientei_clue')
        key(x, 0, -48, 'stars', j, (CYAN, PINK, LILAC)[j])
        for dx in (-12, 12):
            post(x+dx, 0, -65, 17, PLUM)
            box(x+dx, 3, -65, x+dx, 14, -65, LILAC, 'lamp')
    for x in (-142, -32):
        for z in (-67, -55, -43):
            box(x-3, 1, z, x+3, 7, z, CEDAR, 'bookshelf')
            box(x-4, 8, z, x+4, 8, z, BEAM)
            lantern(x, 10, z, CYAN)
        chest(x, 1, -69, 'stars', 'north')
    gate('observatory', 4, (-87, 0, -39), requires='medicine')
    gate('eirin', 4, (-87, 0, -74), requires='stars')


def stillness():
    # The same pendulum in five successive instants, fixed over a river of frozen time.
    for j in range(5):
        x, angle = 35+j*26, (2-j)*.48
        wheel(x, 0, -40, 12, LILAC, 12)
        for dx in (-10, 10):
            post(x+dx, 0, -40, 17, PLUM)
        for h in range(12):
            xx, y = x+round(h*sin(angle)), 17-round(h*cos(angle))
            put(xx, y, -40, GOLD, 'tile')
        disc(xx, y, -40, 2, GOLD, vertical=True)
        disc(xx, y, -40, 1, CYAN, 'lamp', vertical=True)
        for k in range(j+1):
            put(x+2*k-j, 0, -26, PAPER, 'lamp')
        for z in (-57, -15):
            box(x-5, 1, z, x+5, 8, z, VIOLET)
            moon(x, 5, z, 3, LILAC, NIGHT, j-2)
    for x, z in ((35, -60), (139, -60), (61, -13), (113, -13)):
        chest(x, 1, z, 'stars')
    gate('stillness', 5, (87, 0, -63), (-132, -32, 90), 'eirin')


def build():
    # Cut back the outer galleries of the north halls where the long gallery joins them.
    box(-153, 1, -63, 153, 17, -10, None)
    box(-151, 1, -73, -23, 17, -64, None)
    shell(-153, -63, 153, -10, 0, 18)
    box(-150, 1, -63, -24, 17, -63, None)
    box(-151, 18, -73, -23, 18, -63, NIGHT)
    box(-150, 0, -73, -24, 0, -63, BOARD)
    for x in range(-144, 145, 12):
        for z in (-46, -19):
            box(x, 0, z-6, x, 0, z+5, CEDAR)
            put(x, 0, z, HONEY, 'lamp')
        box(x, 16, -62, x, 17, -11, BEAM)
        for z in (-55, -32, -18):
            box(x, 13, z, x, 16, z, BRASS, 'wood_fence')
            lantern(x, 12, z, LILAC if x >= 0 else HONEY)
        # South-facing colonnade and glowing paper windows.
        post(x, 0, -6, 17)
        box(x-4, 4, -10, x+4, 12, -10, PAPER, 'lamp')
        for dx in (-4, 0, 4):
            box(x+dx, 4, -10, x+dx, 12, -10, CEDAR)
        for dy in (4, 9, 12):
            box(x-4, dy, -10, x+4, dy, -10, BEAM)
        lantern(x+6, 12, -6, HONEY)
        box(x+6, 14, -6, x+6, 17, -6, BRASS, 'wood_fence')
    box(0, 1, -6, 0, 16, -6, None)
    box(-153, 16, -6, 153, 17, -6, RED)
    # The crossroads under the pagoda, with an hourglass against the rear wall.
    for s in (-1, 1):
        for z in (-52, -31, -15):
            post(s*13, 0, z, 17)
            box(s*13, 3, z, s*13, 13, z, LILAC, 'lamp')
        for j in range(15):
            a = abs(j-7)
            box(-a, 2+j, -63, a, 2+j, -63, NIGHT, 'tile')
            put(s*a, 2+j, -63, GOLD, 'lamp')
    for x in span(-146, 146):
        for z in (-21, -16):
            put(x, 0, z, LILAC if x > 0 else JADE, 'tile')
            if x%6 == 0:
                put(x, 0, z, PAPER, 'lamp')
    wheel(0, 0, -40, 15, LILAC)
    gate('mist', 4, (0, 0, -10), requires='ears')
    pharmacy()
    observatory()
    stillness()
    roof(0, 19, -34, 161, 31, 12)
    tower(0, 28, -36, 19, 5)
    # Central moon gable and two sentinel turrets.
    for i in span(-26, 26):
        h = 39-abs(i)*3//5
        box(i, 18, -7, i, h, -7, PAPER if i%5 else LACQUER)
        box(i, h, -14, i, h+1, -3, SLATE, 'tile')
        put(i, h+1, -3, GOLD, 'tile')
    moon(0, 28, -7, 7, LILAC, PLUM, -6)
    for s in (-1, 1):
        tower(s*146, 27, -38, 12, 2)
