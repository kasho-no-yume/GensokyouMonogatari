"""All detail stays in the floor, walls and vault, outside the clear flight volumes."""
from math import atan2, cos, hypot, pi, sin, sqrt
from drawing import (ARENAS, ASH, BLUE, BLUSH, BRASS, CELLS, GOLD, ICE, INK, IVORY, LEAF, LIGHT,
                     NIGHT, OAK, PURPLE, RED, ROSE, SLATE, STONE, WINE, gate, put, shell, span)

GEMS = (0xF74270, 0xFF8A34, 0xFFEB5E, 0x8FE470, ICE, 0x6090FF, 0xB282F4, 0xF770CE)


def inlay(name, dx, dz, w, d):
    r, a = hypot(dx, dz), atan2(dz, dx)
    edge = min(w-abs(dx), d-abs(dz))
    if edge in (2, 5):
        return GOLD, 'tile'
    if edge == 3:
        return WINE, 'tile'
    light = (dx % 9 == 0 and dz % 9 == 0)
    if name == 'patchouli':
        # Five interlocking circles and the two rings of a brass armillary sphere.
        c = BLUE if (dx//6 + dz//6) % 2 else SLATE
        for i, ink in enumerate((LEAF, RED, GOLD, IVORY, ICE)):
            t = i*2*pi/5
            if abs(hypot(dx-13*sin(t), dz+13*cos(t))-19) < .65:
                return ink, 'lamp'
        if abs(r-36) < .8 or abs(r-34) < .55 or abs(r-7) < .6:
            c = GOLD
        elif 8 < r < 33 and abs(sin(5*a))*r < 2:
            c = PURPLE
    elif name == 'sakuya':
        c = IVORY if (dx//5 + dz//5) % 2 else ASH
        if r < 39:
            c = SLATE if int((a+pi)*6/pi) % 2 else INK
        if abs(r-38) < 1 or abs(r-30) < .6 or r < 3:
            c = GOLD
        if 31 < r < 37 and abs(sin(6*a)) < .25:
            return ICE, 'lamp'
        if (-26 < dz <= 0 and abs(dx) <= 1) or (dx >= 0 and dx < 24 and abs(dz-dx) <= 1):
            c = IVORY
    elif name == 'remilia':
        c = WINE if (abs(dx)+abs(dz)) % 16 < 8 else 0x571E39
        if abs(r-40) < 1 or abs(r-37) < .6 or abs(r-11) < .75:
            c = GOLD
        elif abs(r - (22 + 12*cos(6*a))) < .95:
            return BLUSH, 'lamp'
        elif r < 22 + 12*cos(6*a):
            c = RED
    else:
        c = (WINE, 0xA12742, RED, 0x991135)[int((r+2*sin(a*7))/3) % 4]
        ray = abs(sin(4*a))
        if abs(r-42) < .6 or abs(r-8) < .7:
            c = GOLD
        elif 10 < r < 40 and ray < .5*(1-abs(r-25)/15):
            c = GEMS[round(4*a/pi) % 8]
        elif abs(r-49) < .65 and abs(sin(16*a)) < .5:
            return ROSE, 'lamp'
    return (LIGHT, 'lamp') if light else (c, 'tile')


def bay(name, i, h, height):
    """A double pointed arch, with a different interior for each hall."""
    u = abs((i+6) % 12 - 6)
    k = (h-3) % 20
    if name in ('remilia', 'flandre'):
        if h < 6:
            return (GOLD if h in (1, 5) else INK, 'tile')
        if name == 'flandre' and h < 32 and u < 5-abs(h-18)/3:
            return (GEMS[(i//12) % 8] if u < 1 else PURPLE, 'lamp' if u < 2 else 'tile')
        if (i*73+h*37+i*h*5) % 163 == 7:
            return IVORY, 'lamp'
        if name == 'remilia' and h < 10+int(3*cos(i*.32)+2*sin(i*.71)):
            return SLATE, 'brick'
        return (NIGHT if h > height//2 else 0x382447, 'tile')
    if u == 6 or h < 3 or h >= height-2 or k == 0:
        return (GOLD if k == 0 else OAK, 'wood')
    if u == 5 or k == 19-u:
        return (BRASS if u else LIGHT, 'tile' if u else 'lamp')
    if k > 19-u:
        return WINE, 'wood'
    if name == 'patchouli':
        if k % 6 == 1:
            return (LIGHT, 'lamp') if u == 0 else (INK, 'wood')
        return (0xE68377, 0xCA8DDD, 0xECB975, 0x8ACDC7)[(i//12+h//7) % 4], 'bookshelf'
    if u == 0 or k in (6, 13):
        return INK, 'tile'
    if u + abs(k-10) == 4:
        return ICE, 'lamp'
    return (STONE if u > 2 else BLUE, 'brick')


def dome(x, y, z, radius):
    """A continuous double-faced vault. Join even the steep outermost two rings."""
    def rise(r):
        return round(32*sqrt(max(0, 1-(r/radius)**2)))

    for i in span(-radius, radius):
        for j in span(-radius, radius):
            r = hypot(i, j)
            if r >= radius:
                continue
            h = rise(r)
            rib = abs(sin(8*atan2(j, i))) * r < 6
            for k in span(rise(r+1), h):
                c = GOLD if rib or k in (8, 23, 30) else RED if int(r/3)%2 else WINE
                put(x+i, y+k, z+j, c, 'tile')
            # Replace the flat cap with an artificial night sky, below the tiled outer skin.
            if rise(r+1):
                CELLS.pop((x+i, y, z+j), None)
            star = (i*123+j*59+i*j) % 97 == 1
            put(x+i, y+rise(r+1), z+j, LIGHT if star else NIGHT, 'lamp' if star else 'tile')


def arena(name, x, y, z, w, d, h):
    top = y+h+1
    ARENAS[name] = [x-w+1, y+1, z-d+1, x+w-1, top-1, z+d-1]
    shell(x-w, z-d, x+w, z+d, y, top, INK, NIGHT)
    for dx in span(1-w, w-1):
        for dz in span(1-d, d-1):
            put(x+dx, y, z+dz, *inlay(name, dx, dz, w, d))
            r = hypot(dx, dz)
            if name == 'flandre':
                if ((dx*109 + dz*43 + dx*dz) % 113 < 2 or abs(r-36) < .39
                        or abs(r-26-12*cos(8*atan2(dz, dx))) < .55):
                    put(x+dx, top, z+dz, GEMS[round(atan2(dz, dx)*4/pi)%8], 'lamp')
            elif dx % 12 == 0 or dz % 12 == 0:
                lit = dx % 12 == dz % 12 == 0
                put(x+dx, top, z+dz, LIGHT if lit else BRASS, 'lamp' if lit else 'wood')
    for k in span(1, h):
        for sign in (-1, 1):
            for i in span(-w, w):
                put(x+i, y+k, z+sign*d, *bay(name, i, k, h))
            for i in span(-d, d):
                put(x+sign*w, y+k, z+i, *bay(name, i, k, h))
    if name == 'remilia':
        dome(x, top, z, 51)
        for i in span(-22, 22):
            for j in span(-22, 22):
                r = hypot(i, j)
                if r < 18:
                    c = BLUSH if r > 16 else (ROSE if (i*7+j*9)%19 < 4 else RED)
                    put(x+i, y+26+j, z-d, c, 'lamp')
                elif abs(r-20) < .55:
                    put(x+i, y+26+j, z-d, ROSE, 'lamp')
        gate(name, 4, (0, 28, -119), (x, y, z+d), 'mist')
    elif name == 'flandre':
        # The forbidden door with four nested gilded frames above the blood sea.
        for i in span(-21, 21):
            for k in span(1, 55-abs(i)//2):
                edge = min(21-abs(i), 55-abs(i)//2-k)
                c = GOLD if edge in (0, 3, 6, 9) else NIGHT if i else RED
                if abs(i)+abs(k-24) in (6, 7, 11) or not i:
                    put(x+i, y+k, z-d, ROSE, 'lamp')
                else:
                    put(x+i, y+k, z-d, c, 'wood')
        gate(name, 5, (x, y, z+d), requires='beam')
    else:
        gate(name, 3, (x, y, z+d), requires='elements' if x < 0 else 'pendulum')


def build():
    arena('patchouli', -94, 0, -57, 49, 53, 47)
    arena('sakuya', 94, 0, -57, 49, 53, 47)
    arena('remilia', 0, 74, -81, 54, 54, 45)
    arena('flandre', 0, -80, -77, 60, 60, 61)
