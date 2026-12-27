"""The island, the living and burnt leaders, windfalls and epiphytes."""

import itertools
from math import atan2, ceil, cos, floor, hypot, pi, sin, sqrt
from random import Random


def block(name):
    return (name if ":" in name else "minecraft:" + name), None


def lm(name, rgb):
    return "gensokyou:landmark_" + name, rgb


AIR, WATER = block("air"), block("water[level=0]")
MOSS, LOAM = block("moss_block"), block("gensokyou:forest_humus")
STAR = block("gensokyou:starcrown_log[axis=y]")
BARK = block("spruce_wood[axis=y]")
RIDGE = block("dark_oak_wood[axis=y]")
SAP = block("stripped_spruce_wood[axis=y]")
CHAR = block("blackstone")
HONEY, ICE = lm("lamp", 0xFFBC58), lm("lamp", 0x57FFF2)
GOLD, JADE = lm("tile", 0xE6AA50), lm("tile", 0x42A79D)
HEART = lm("wood", 0xA35D37)
WOOD = (RIDGE, RIDGE, BARK, BARK, BARK, STAR, BARK, BARK, RIDGE)
ASH = (CHAR, RIDGE, block("basalt[axis=y]"), RIDGE, CHAR, BARK, CHAR)
SPLINTER = (SAP, SAP, block("stripped_birch_wood[axis=y]"), lm("wood", 0xFFCE83), SAP)
LEAF, LIGHT, BLOOM, PINK = [
    block(n + "_leaves[persistent=true,distance=1,waterlogged=false]")
    for n in ("gensokyou:starcrown", "azalea", "flowering_azalea", "cherry")
]
FOLIAGE = (LEAF, LIGHT, BLOOM, PINK, MOSS)


def grain(x, y, z):
    n = (x * 34217867 ^ y * 270239 ^ z * 98899) * 2654435761
    return (n ^ (n >> 16)) & 0xFFFF


def box(d, p, q, mat):
    for x in range(p[0], q[0] + 1):
        for y in range(p[1], q[1] + 1):
            for z in range(p[2], q[2] + 1):
                d[x, y, z] = mat


def line(d, a, b, mat):
    """Thin twigs and brass pipes need face contact even on a diagonal."""
    delta = [v - u for u, v in zip(a, b)]
    n = max(map(abs, delta))
    p = list(a)
    d[a] = mat
    for i in range(1, n + 1):
        for j in range(3):
            p[j] = a[j] + round(delta[j] * i / n)
            d[tuple(p)] = mat


def limb(d, nodes, palette=WOOD):
    """Joined tapered capsules. Folds follow each limb, with smaller secondary ridges."""
    for (x0, y0, z0, r0), (x1, y1, z1, r1) in itertools.pairwise(nodes):
        dx, dy, dz = x1 - x0, y1 - y0, z1 - z0
        span = dx * dx + dy * dy + dz * dz
        r = ceil(max(r0, r1) * 1.13)
        for x in range(min(x0, x1) - r, max(x0, x1) + r + 1):
            for z in range(min(z0, z1) - r, max(z0, z1) + r + 1):
                for y in range(min(y0, y1) - r, max(y0, y1) + r + 1):
                    t = min(1, max(0, ((x - x0) * dx + (y - y0) * dy + (z - z0) * dz) / span))
                    a, b, c = x - x0 - t * dx, y - y0 - t * dy, z - z0 - t * dz
                    radius = r0 + t * (r1 - r0)
                    dist = a * a + b * b + c * c
                    if dist > 1.28 * radius * radius:
                        continue
                    angle = (
                        atan2(c, a)
                        if abs(dy) >= max(abs(dx), abs(dz))
                        else atan2(b, c if abs(dx) > abs(dz) else a)
                    )
                    fold = 7 * angle + (x + y + z) * 0.057
                    radius *= 1 + 0.075 * sin(fold) + 0.045 * cos(13 * angle - y * 0.12)
                    if dist <= radius * radius:
                        band = floor(3.6 * sin(fold) + 1.4 * cos(11 * angle + y * 0.1))
                        if (
                            palette is WOOD
                            and band % len(WOOD) == 5
                            and sin(0.18 * y + 0.25 * x + 0.24 * z) < 0.5
                        ):
                            band = 4
                        d[x, y, z] = palette[band % len(palette)]
        if min(r0, r1) < 1.6:
            line(d, (x0, y0, z0), (x1, y1, z1), palette[0])


def tuft(d, x, y, z, rx, ry, rz, leaf, seed=0):
    """Layered, scalloped fans with uneven trailing edges."""
    for u in range(-rx, rx + 1):
        for v in range(-rz, rz + 1):
            a = atan2(v, u)
            f = 1 - 0.11 * (1 + cos(5 * a + seed)) - 0.045 * (1 + sin(9 * a + x))
            q = 1 - ((u / rx) ** 2 + (v / rz) ** 2) / f**2
            if q < 0:
                continue
            h = round(ry * sqrt(q))
            noise = grain(x + u, y, z + v)
            base = y + round(0.55 * cos((x + u) * 0.6) + 0.5 * sin((z + v) * 0.66)) if ry >= 3 else y
            lo, hi = base - h, base + h
            if h >= 3 and noise % 8 == 0:
                lo -= 1
            for j in range(lo, hi + 1):
                p = (x + u, j, z + v)
                if d.get(p, AIR) == AIR or d[p] in FOLIAGE:
                    d[p] = BLOOM if leaf == LIGHT and j == hi and noise % 6 == 0 else leaf


def drape(d, x, y, z, length, blossom=False):
    """Tapered sprays hang from existing bark or leaves, with a pearl at the tip."""
    if d.get((x, y, z), AIR) == AIR:
        return
    for j in range(1, length + 1):
        p = x, y - j, z
        if d.get(p, AIR) != AIR:
            return
        if blossom and j > length // 2:
            if j == length:
                d[p] = lm("lantern[hanging=true]", 0xFFCCF6)
            else:
                t = (j - length // 2 - 1) * 3 // (length - length // 2 - 1)
                d[p] = (lm("brick", 0x9557AA), lm("brick", 0xCA89D8), lm("lamp", 0xFFBDF2))[t]
        elif j < length // 2:
            d[p] = LEAF if j % 3 else LIGHT
        elif j == length:
            d[p] = lm("lantern[hanging=true]", 0x75FFF5)
        else:
            d[p] = lm("wood_fence", 0x497456)


def crown(d, x, y, z, radius, seed):
    """One branch-end canopy: a dark core, sunward plates and blossom outrunners."""
    rng = Random(seed)
    tuft(d, x, y, z, radius, 4, round(radius * 0.83), LEAF, seed)
    for i in range(7):
        a = i * 2 * pi / 7 + seed
        h = rng.randint(-3, 3)
        u, v = round(0.68 * radius * cos(a)), round(0.57 * radius * sin(a))
        r = round(radius * rng.uniform(0.49, 0.74))
        limb(d, [(x, y - 1, z, 2), (x + u, y + h, z + v, 1)])
        tuft(d, x + u, y + h, z + v, r, 3, r, (LEAF, LEAF, LIGHT, LEAF, BLOOM, LEAF, LIGHT)[i], i)
        if i in (0, 2, 4, 5):
            tuft(d, x + u, y + h + 2, z + v, r - 1, 2, r - 1, LIGHT if i != 4 else PINK, seed + i)
        for _ in range(7):
            xx, zz = x + u + rng.randint(-r, r), z + v + rng.randint(-r, r)
            for yy in range(y + h - 5, y + h + 3):
                if d.get((xx, yy, zz)) in FOLIAGE:
                    drape(d, xx, yy, zz, rng.randint(3, 11), rng.random() < 0.46)
                    break
    tuft(d, x - 1, y + 3, z, round(radius * 0.8), 3, round(radius * 0.72), LIGHT, seed)


def mushroom(d, x, y, z, height, r, colors, light='gensokyou:landmark_lamp'):
    top = y + height
    for u in range(-r, r + 1):
        for v in range(-r, r + 1):
            q = hypot(u, v) / r
            if q > 1.02 + 0.08 * sin(5 * atan2(v, u)):
                continue
            h = round(r * 0.45 * (1 - q * q))
            if q <= 0.27:
                box(d, (x + u, y, z + v), (x + u, top + h - 1, z + v), lm("wood", colors[2]))
            if r >= 2:
                gill = colors[2] if int(atan2(u, v) * 5) % 2 else colors[1]
                d[x + u, top - 1, z + v] = (light, gill) if grain(x + u, y, z + v) % 9 == 0 else lm("wood", gill)
            box(d, (x + u, top, z + v), (x + u, top + h, z + v), lm("tile", colors[int(q > 0.79)]))
            if grain(x + u, top, z + v) % 8 == 0 and q < 0.85:
                d[x + u, top + h, z + v] = light, colors[2]


RUST = (0xC65234, 0xEF923E, 0xFFDF9A)
LILAC = (0x654593, 0xB993E2, 0xFFCAEE)
BLUE = (0x186E86, 0x4ECDD6, 0xA9FFE9)


def ground(d):
    rng = Random(1458)
    for x in range(-55, 56):
        for z in range(-43, 44):
            a = atan2(z, x)
            q = hypot(x / 52, z / 41) + 0.041 * sin(5 * a) + 0.037 * cos(9 * a)
            if q > 1 and not (-18 <= x <= -5 and 31 <= z <= 42):
                continue
            hill = (
                2.5
                + 1.5 * sin(x * 0.19 + z * 0.11)
                + 1.5 * sin(z * 0.25 - x * 0.075)
                + 0.72 * cos(z * 0.45 + x * 0.53)
            )
            surface = round(hill * min(1, max(0, (1 - q) * 4)) * min(1, max(0, (hypot(x, z) - 12) / 7)))
            if z > 11 and abs(x + 0.5 * (z - 12)) < 7:
                surface = 0
            if ((x + 25) / 17) ** 2 + (z / 19) ** 2 < 1:
                surface = max(surface, 2)
            for y in range(-2, surface):
                d[x, y, z] = block("tuff") if y < surface - 2 else LOAM
            d[x, surface, z] = MOSS if cos(x * 0.44) + sin(z * 0.33) + rng.random() > 0.32 else LOAM
            if q > 0.55 and rng.random() < 0.045 and (abs(x + 0.5 * (z - 12)) > 8 or z < 0):
                tuft(d, x, surface + 1, z, rng.randint(1, 3), 1, 2, rng.choice([LEAF, LIGHT, BLOOM]))
    # Three spreading buttresses, one high root arch and partially buried runners.
    for nodes in [
        [(-16, 18, 1, 6), (-23, 11, 10, 5), (-31, 9, 18, 3.7), (-39, 4, 21, 3), (-48, 0, 18, 1)],
        [(-30, 8, 17, 3), (-33, 6, 25, 2), (-28, 1, 31, 1)],
        [(-17, 20, -4, 6), (-30, 9, -8, 5), (-39, 5, -15, 3), (-48, 1, -12, 1.5)],
        [(-33, 7, -10, 3), (-45, 3, -4, 1.8), (-51, 0, -5, 1)],
        [(-10, 12, -12, 6), (-16, 8, -23, 4), (-25, 4, -27, 3), (-29, 1, -34, 1)],
        [(0, 19, -15, 6), (5, 10, -24, 5), (14, 3, -32, 3), (21, 0, -33, 1)],
        [(4, 9, -24, 4), (-1, 5, -32, 3), (-9, 2, -37, 1.2)],
        [(16, 23, -3, 5), (25, 13, -13, 5), (34, 7, -17, 3), (37, 1, -26, 2)],
        [(22, 11, -10, 4), (33, 8, -9, 3), (44, 3, -15, 2), (49, 0, -11, 1)],
        [(15, 14, 5, 6), (22, 12, 16, 4), (32, 7, 21, 3), (38, 1, 17, 1.5)],
        [(16, 19, 7, 5), (15, 11, 17, 4), (20, 5, 23, 3), (17, 1, 33, 1.5)],
        [(16, 9, 19, 3), (10, 5, 23, 2), (6, 1, 31, 1.1)],
        [(-13, 11, 7, 5), (-15, 7, 18, 4), (-23, 4, 25, 3), (-21, 1, 33, 1.5)],
    ]:
        limb(d, nodes)


def leaders(d):
    # The heart is the space *between* the leaders. Leave the south seam open to the sky.
    for nodes in [
        [
            (-16, 1, 0, 10),
            (-17, 14, -1, 8),
            (-15, 26, -6, 7),
            (-13, 37, -6, 6),
            (-17, 50, -4, 6),
            (-24, 63, -2, 5),
        ],
        [(17, 1, 1, 10), (19, 13, -2, 8), (15, 26, -6, 7), (13, 40, -4, 7), (18, 52, -7, 6), (16, 57, -6, 5)],
        [
            (-2, 1, -18, 9),
            (2, 13, -18, 8),
            (-2, 27, -16, 6),
            (-8, 38, -14, 6),
            (-4, 51, -16, 5),
            (4, 65, -18, 5),
        ],
        [(-11, 2, 12, 6), (-14, 14, 10, 5), (-19, 24, 4, 4), (-16, 33, -3, 4)],
        [(13, 1, 13, 6), (16, 12, 10, 4), (20, 20, 4, 4), (17, 31, -3, 4)],
        [(-15, 9, -1, 5), (-17, 16, -11, 4), (-10, 23, -17, 4), (0, 28, -17, 5)],
        [(17, 6, -2, 6), (14, 18, -12, 5), (5, 22, -17, 4), (-2, 30, -17, 4)],
        [(-16, 31, -8, 5), (-6, 44, -14, 4), (5, 49, -16, 4), (15, 55, -9, 5)],
        [(-17, 46, -2, 4), (-14, 54, 5, 3), (-7, 58, 9, 3), (6, 58, 9, 3.5), (16, 57, 1, 4)],
        [(15, 33, 1, 4), (21, 43, 12, 3), (17, 53, 14, 2), (10, 60, 9, 3)],
        [(16, 14, 4, 5), (23, 17, 6, 4), (30, 20, 9, 4), (37, 23, 8, 3), (43, 23, 11, 1.5)],
        [(16, 26, -5, 4), (23, 25, -4, 3), (34, 23, 2, 3), (38, 24, 8, 3)],
    ]:
        limb(d, nodes)
    # Charred lightning fork with a warm split core and staggered torn edges.
    for nodes in [
        [(-17, 49, -4, 5), (-26, 62, -3, 5.5), (-25, 73, -4, 4.4), (-29, 82, -6, 2.7), (-28, 91, -5, 1)],
        [(-23, 60, -3, 4), (-33, 67, 0, 3.5), (-38, 77, 3, 2), (-37, 82, 4, 1)],
        [(-34, 68, 0, 2.5), (-42, 71, -4, 1.6), (-48, 78, -7, 0.65)],
        [(-25, 63, -5, 4), (-20, 73, -9, 3), (-22, 81, -11, 1.7), (-19, 85, -13, 0.8)],
        [(-26, 73, -4, 3), (-32, 80, -11, 2), (-38, 84, -13, 0.85)],
        [(-17, 37, 0, 4), (-24, 45, 6, 3), (-34, 48, 7, 2.7), (-40, 55, 10, 1.2), (-40, 61, 9, 0.8)],
        [(-34, 48, 7, 2), (-43, 49, 5, 1.5), (-48, 54, 3, 0.7)],
        [(-25, 46, 6, 2.5), (-28, 52, 12, 1.7), (-27, 60, 14, 0.8)],
    ]:
        limb(d, nodes, ASH)
    for nodes in [
        [(-16, 48, -1, 2), (-22, 60, 0, 2), (-25, 65, 1, 2.2), (-24, 71, 0, 1.7), (-25, 80, -1, 0.65)],
        [(-26, 70, -2, 2), (-28, 74, 0, 1), (-30, 79, 1, 0.55)],
        [(-36, 75, 3, 1.5), (-34, 82, 5, 0.6)],
        [(-29, 81, -6, 2), (-31, 88, -7, 0.7)],
        [(-18, 45, 2, 1.8), (-23, 47, 7, 1.5), (-31, 51, 9, 0.7)],
    ]:
        limb(d, nodes, SPLINTER)
    # Three layers of crown. Keep a clear opening over the flower.
    for nodes in [
        [(4, 63, -18, 5), (8, 76, -20, 4), (18, 84, -19, 3), (18, 93, -12, 2), (15, 97, -9, 1)],
        [(6, 69, -18, 4), (0, 80, -16, 3), (-11, 86, -13, 2), (-18, 87, -9, 1)],
        [(17, 84, -19, 3), (25, 91, -17, 2), (32, 92, -9, 1)],
        [(15, 56, -7, 5), (27, 59, -16, 5), (32, 75, -12, 4), (31, 83, -3, 3), (38, 87, 5, 1)],
        [(31, 75, -11, 3), (40, 81, -16, 2), (43, 84, -20, 1)],
        [(28, 63, -12, 4), (37, 69, -5, 3), (40, 77, 5, 2), (43, 78, 12, 1)],
        [(18, 52, 1, 4), (28, 58, 8, 3), (33, 67, 14, 3), (29, 76, 20, 1)],
        [(15, 41, -9, 4), (24, 47, -16, 3), (37, 49, -21, 2), (43, 54, -20, 1)],
        [(-8, 40, -14, 4), (-17, 47, -20, 3), (-26, 48, -22, 2), (-35, 56, -18, 1)],
        [(-15, 17, 6, 4), (-26, 25, 9, 3), (-32, 27, 16, 2), (-39, 34, 17, 1)],
        [(16, 33, -2, 4), (25, 37, 5, 2.5), (32, 40, 7, 1)],
    ]:
        limb(d, nodes)
    for i, group in enumerate(
        [
            (16, 96, -10, 15),
            (32, 92, -10, 12),
            (-5, 86, -15, 14),
            (-17, 86, -9, 9),
            (38, 87, 5, 11),
            (42, 84, -20, 10),
            (43, 78, 12, 9),
            (29, 76, 20, 11),
            (39, 53, -20, 11),
            (-33, 55, -18, 10),
            (-38, 34, 17, 10),
            (31, 40, 7, 8),
        ]
    ):
        crown(d, *group, 100 + i)


def fall(d):
    for nodes in [
        [(-7, 6, 23, 4), (-19, 6, 24, 4), (-31, 4, 30, 3), (-39, 2, 28, 1)],
        [(-21, 5, 25, 3), (-24, 8, 31, 2), (-29, 10, 32, 1)],
        [(-1, 5, 20, 3), (7, 4, 24, 2), (10, 2, 31, 1)],
    ]:
        limb(d, nodes)
    for i, (x, y, z) in enumerate([(-29, 10, 32), (-37, 3, 29), (-23, 5, 28), (9, 3, 30)]):
        tuft(d, x, y, z, 7, 3, 6, BLOOM if i % 2 else LEAF)
    # Cross-cut at the entrance shows traces of annual growth; rings weather away inside.
    for z in range(12, 39):
        cx = round(-0.5 * (z - 12))
        for x in range(cx - 11, cx + 12):
            for y in range(17):
                u, v = (x - cx) * 0.86, y - 5
                a = atan2(v, u)
                r = hypot(u, v) + 0.39 * sin(5 * a + z * 0.09) + 0.22 * sin(9 * a)
                end = round(34 + 1.25 * sin(a * 3) + 0.85 * cos(a * 7) + 0.6 * sin(r))
                if z > end or r > 8.2 + 0.55 * cos(4 * a + z * 0.22):
                    continue
                if r < 3.7 or (abs(x - cx) <= 3 and y <= 5):
                    d[x, y, z] = AIR if y else HEART
                elif r > 7.1:
                    d[x, y, z] = MOSS if v > 5 and sin(x + z * 0.5) > -0.45 else WOOD[floor(a * 5) % len(WOOD)]
                elif z >= end - 1:
                    d[x, y, z] = lm("wood", (0xB56835, 0xFFC66E, 0xDB9250, 0x935234)[floor(2 * r) % 4])
                else:
                    d[x, y, z] = SAP if int(5 * a + z * 0.05) % 4 == 0 else BARK
    for x, y, z, h, r in [
        (-16, 9, 29, 2, 4),
        (-5, 9, 25, 3, 3),
        (-6, 10, 25, 5, 2),
        (-2, 7, 31, 2, 3),
        (-19, 1, 35, 3, 3),
    ]:
        mushroom(d, x, y, z, h, r, RUST)
    for x, z in [(-13, 33), (-8, 34), (-7, 27), (-3, 21), (-8, 19)]:
        for y in range(6, 15):
            if d.get((x, y, z), AIR) != AIR:
                drape(d, x, y, z, 3)
                break


def draw_grove(d):
    ground(d)
    leaders(d)
    # Moss runs in bands along upward-facing roots, with small colonies on the wetter side.
    for (x, y, z), mat in list(d.items()):
        if not 1 <= y < 19 or hypot(x, z) < 18 or mat not in WOOD or d.get((x, y + 1, z), AIR) != AIR:
            continue
        patch = sin(x * 0.32 + z * 0.2) + cos(z * 0.5 - y * 0.25) + 0.45 * sin(x * 1.19 + z)
        if patch > 1.08:
            d[x, y, z] = MOSS
            if patch > 1.72 and grain(x, y, z) % 4 == 0:
                d[x, y + 1, z] = BLOOM if y < 7 else LEAF
    for x, z in [
        (-28, 17),
        (-35, 22),
        (27, 21),
        (22, -11),
        (-36, -11),
        (-24, -24),
        (5, -28),
        (20, 23),
        (-24, 12),
        (-18, -23),
    ]:
        for y in range(14, 0, -1):
            if d.get((x, y, z), AIR) not in (AIR, *FOLIAGE[0:4]):
                mushroom(d, x, y, z, 2, 2, LILAC if z < 0 else RUST)
                break
    fall(d)
