"""Five rooms folded under the garden. Each trial has its own reset point at the south seal."""
from math import pi, sin

from drawing import (BEAM, BRASS, CEDAR, CYAN, GOLD, HONEY, INK, JADE, LACQUER, LEAF,
                     LILAC, NIGHT, PAPER, PINK, PLUM, RED, SLATE, WATER,
                     box, chest, disc, gate, key, lantern, moon, post, put, rim, shell,
                     span, wheel)

Y = -32
Z = 60


def bowl(x):
    for i, dx in enumerate((-18, 0, 18)):
        a = x+dx
        disc(a, Y, Z, 8, WATER)
        for j in range(6):
            r = 2+j
            disc(a, Y+6+j, Z, r, GOLD if j in (0, 5) else SLATE, 'tile', r-1)
        disc(a, Y+10, Z, 5, PAPER, 'gensokyou:eientei_clue')
        # Only one stone bowl casts a full moon onto the pool directly beneath it.
        disc(a, Y, Z, 4, PAPER, 'gensokyou:eientei_clue')
        if i != 2:
            disc(a+(-2 if i else 2), Y, Z, 4, WATER)
        key(a, Y, Z+10, 'bowl', i, HONEY)
        wheel(a, Y+26, Z, 8, GOLD)
    for dx in (-18, 18):
        chest(x+dx, Y+1, 43, 'treasure')


def branch(x):
    # Walkable boughs. Three raised reliquaries and a space to explore underneath.
    for j in range(18):
        a = x+round(2*sin(j*.46))
        box(a-1, Y+1+j, Z-1, a+1, Y+1+j, Z+1, BRASS)
    for i, (dx, dz) in enumerate(((-1, 0), (1, 0), (0, -1))):
        for n in range(1, 19):
            a, b = x+dx*n, Z+dz*n
            h = Y+11+n//3
            box(a-1, h-1, b-1, a+1, h, b+1, GOLD)
            if n%4 == 0:
                disc(a, h+2, b, 4, LEAF if n%8 else JADE, 'tile')
                lantern(a, h-3, b, (CYAN, PINK, LILAC)[i])
        h = Y+6+i
        for n in span(1, h-Y):
            box(a-2, Y+n, b+14-n, a+2, Y+n, b+14-n, CEDAR, 'wood_stairs',
                facing='north', shape='straight', half='bottom', waterlogged='false')
        box(a-4, h, b-4, a+4, h, b+13-(h-Y), BEAM)
        box(a-2, Y+1, b-2, a+2, h-1, b+2, BRASS)
        key(a, h, b, 'branch', i, (CYAN, PINK, LILAC)[i])
    for dx in (-18, 18):
        chest(x+dx, Y+1, 66, 'treasure')


def robe(x):
    for z in (74, 60, 46):
        for s in (-1, 1):
            post(x+s*11, Y, z, 16, LACQUER)
            # Floor-to-ceiling partitions, with one pass in the middle.
            box(x+min(s*12, s*29), Y+1, z, x+max(s*12, s*29), Y+25, z, RED)
            for i in range(13, 30):
                h = 4+round(7*abs(sin(i*.54)))
                box(x+s*i, Y+1, z, x+s*i, Y+h, z, HONEY if i%2 else GOLD, 'lamp')
        box(x-11, Y+12, z, x+11, Y+25, z, LACQUER)
        box(x-11, Y+11, z, x+11, Y+11, z, GOLD, 'tile')
        box(x-10, Y, z, x+10, Y, z, RED, 'gensokyou:eientei_robe')
        for dz in (-3, 3):
            box(x-10, Y, z+dz, x+10, Y, z+dz, GOLD, 'tile')
    chest(x-24, Y+1, 54, 'treasure')
    chest(x+24, Y+1, 68, 'treasure')


def dragon(x):
    # A pearl on each of the four seas. Follow the golden spine from tail to head.
    colors = (JADE, PINK, CYAN, LILAC)
    for i, (dx, dz) in enumerate(((-18, 0), (0, -18), (18, 0), (0, 18))):
        a, b = x+dx, Z+dz
        wheel(a, Y, b, 7, colors[i])
        key(a, Y, b, 'dragon', i, colors[i])
        for j in range(-3, 4):
            disc(a, Y+12+j, b, 3-abs(j)//2, colors[i], 'gensokyou:eientei_clue')
    for n in range(240):
        t = n*pi/120
        a, b = x+round(12*sin(t)), Z+round(11*sin(t*2))
        h = Y+7+n//18
        box(a-1, h-1, b-1, a+1, h+1, b+1, JADE, 'tile')
        put(a, h+2, b, GOLD, 'tile')
    for j, i in enumerate((3, 0, 1, 2)):
        disc(x, Y, 68-j*5, 1, colors[i], 'gensokyou:eientei_clue')
    for dx in (-22, 22):
        chest(x+dx, Y+1, 39, 'treasure')


def swallow(x):
    # Five nests. The shadow birds on the screen fly back from the highest perch.
    for i, height in enumerate((2, 4, 1, 5, 3)):
        a = x-22+i*11
        h = Y+height*3+4
        box(a-4, Y+1, 51, a+4, Y+23, 51, LILAC, 'tile')
        for j in span(-4, 4):
            y = h+abs(j)//2
            put(a+j, y, 51, INK, 'tile')
            put(a+j, y-1, 51, PLUM, 'tile')
        for k in range(height):
            put(a, Y+3+3*k, 51, PAPER, 'gensokyou:eientei_clue')
        for k in range(3):
            disc(a, h-3+k, 58, k+1, BRASS if k else GOLD, 'wood', k)
        key(a, Y, 63, 'swallow', i, PINK)
    for dx in (-18, 18):
        chest(x+dx, Y+1, 46, 'treasure')


def build():
    for i, trial in enumerate((bowl, branch, robe, dragon, swallow)):
        x = -132+i*66
        c = (HONEY, CYAN, RED, JADE, PINK)[i]
        shell(x-30, 30, x+30, 90, Y, Y+26, SLATE, NIGHT, PLUM)
        for r in (26, 28):
            rim(x-r, Z-r, x+r, Z+r, Y, c, 'lamp' if r == 26 else 'tile')
        for dx in range(-24, 25, 8):
            for dz in range(-24, 25, 8):
                put(x+dx, Y, Z+dz, HONEY, 'lamp')
            for s in (-1, 1):
                post(x+s*28, Y, Z+dx, 25, BEAM)
                box(x+s*28, Y+5, Z+dx, x+s*28, Y+20, Z+dx, c, 'lamp')
        moon(x, Y+17, 30, 6, c, NIGHT, (2-i)*3)
        wheel(x, Y+26, Z, 22, c, 16)
        trial(x)
        destination = (x+66, Y, 90) if i < 4 else (87, 0, -66)
        gate(('branch', 'robe', 'dragon', 'swallow', 'kaguya')[i], 5,
             (x, Y, 30), destination, trial.__name__)
