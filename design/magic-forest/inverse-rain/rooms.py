"""Player-scale drawing: the waterworks below the tree, canopy trails and survey house."""

import itertools
from collections import deque
from math import atan2, ceil, cos, hypot, pi, sin

from grove import (
    AIR,
    BARK,
    BLOOM,
    BLUE,
    GOLD,
    HEART,
    HONEY,
    ICE,
    JADE,
    LEAF,
    LIGHT,
    LILAC,
    LOAM,
    MOSS,
    PINK,
    RIDGE,
    RUST,
    STAR,
    WATER,
    block,
    box,
    drape,
    grain,
    limb,
    line,
    lm,
    mushroom,
    tuft,
)

PLANK, BEAM = lm("wood", 0xB07B51), lm("wood", 0x5C3830)
COPPER = block("waxed_weathered_cut_copper")
ROCK, SLATE = block("tuff"), block("deepslate_tiles")
RIM = lm("brick", 0x567B81)
CORD = lm("wood_fence", 0x51382A)
TRACK = block("gensokyou:inverse_rain_track")
WALK = (PLANK, HEART, lm("wood", 0xC48B53), lm("wood", 0xAA6C3C))
PATH = (block("packed_mud"), lm("brick", 0xAD8859), block("mud_bricks"), block("packed_mud"))


def lantern(d, x, y, z, hue=0xFFB550):
    d[x, y, z] = lm("lantern[hanging=false]", hue)


def post(d, x, y, z, tall=2):
    box(d, (x, y, z), (x, y + tall - 1, z), BEAM)
    d[x, y + tall - 1, z] = GOLD
    lantern(d, x, y + tall, z)


def trail(d, points, width, materials=WALK, clearance=4, stairs=False):
    """Project a round-ended path onto the local terrain. Each bend owns its nearest treads."""
    floor = {}
    r = ceil(width)
    for (x, y, z), (u, v, w) in itertools.pairwise(points):
        dx, dy, dz = u - x, v - y, w - z
        for i in range(min(x, u) - r, max(x, u) + r + 1):
            for k in range(min(z, w) - r, max(z, w) + r + 1):
                t = max(0, min(1, ((i - x) * dx + (k - z) * dz) / (dx * dx + dz * dz)))
                dist = hypot(i - x - dx * t, k - z - dz * t)
                if dist > width or (i, k) in floor and floor[i, k][0] < dist:
                    continue
                floor[i, k] = dist, round(y + t * dy)
    for (x, z), (dist, y) in floor.items():
        mat = materials[grain(x, y, z) % len(materials)]
        if stairs:
            for dx, dz, face in [(0, -1, "north"), (0, 1, "south"), (1, 0, "east"), (-1, 0, "west")]:
                if (
                    floor.get((x - dx, z - dz), (0, y))[1] == y - 1
                    and floor.get((x + dx, z + dz), (0, y - 1))[1] >= y
                ):
                    mat = lm(
                        f"wood_stairs[facing={face},half=bottom,shape=straight,waterlogged=false]", 0xBD8A56
                    )
                    break
        if dist > width - 0.29 and grain(x, y, z) % 6 == 0:
            mat = HONEY if materials == WALK else ICE
        d[x, y, z] = mat
        if d.get((x, y - 1, z), AIR) == AIR:
            d[x, y - 1, z] = BARK if materials == WALK else ROCK
        box(d, (x, y + 1, z), (x, y + clearance, z), AIR)


def heart(d):
    # A dark bottom and three submerged runnels mark the upward current. Clear the banks first.
    for x in range(-14, 15):
        for z in range(-13, 14):
            q = hypot(x, (z + 1) * 1.16)
            a = atan2(z + 1, x)
            rim = 8.35 + 0.74 * sin(a * 3) + 0.58 * cos(a * 5)
            if q > rim + 3.4:
                continue
            box(d, (x, 1, z), (x, 5, z), AIR)
            if q > rim:
                d[x, 0, z] = MOSS if grain(x, 0, z) % 3 else LOAM
                d[x, -1, z] = ROCK
                d[x, -2, z] = SLATE
                continue
            bed = -2 if q > rim - 1 else -3
            d[x, bed, z] = ICE if cos(3 * a + q * 0.92) > 0.79 else block("dark_prismarine")
            box(d, (x, bed + 1, z), (x, 0, z), WATER)
    # Exposed heartwood crosses the spring at its shallowest edge.
    trail(d, [(-12, 0, 41), (-10, 0, 32), (-6, 0, 24), (-3, 0, 18), (0, 0, 12)], 1.75, PATH)
    trail(d, [(-11, 0, 9), (-6, 0, 10), (0, 0, 11), (6, 0, 10), (10, 0, 9)], 1.85, PATH)
    trail(d, [(-11, 0, -10), (-11, 0, -3), (-11, 0, 4), (-11, 0, 9)], 1.45, PATH)
    for x, z in [(-15, 38), (-6, 31), (-8, 22), (3, 14), (-7, 10), (7, 12)]:
        post(d, x, 1, z, 2)
        d[x, 0, z] = BEAM
    for x, z, h, r, kind in [
        (-9, 6, 3, 3, BLUE),
        (-8, -8, 3, 3, BLUE),
        (7, -7, 4, 3, LILAC),
        (10, 6, 3, 2, RUST),
        (-6, -10, 5, 2, LILAC),
        (4, -10, 5, 3, BLUE),
    ]:
        mushroom(d, x, 0, z, h, r, kind)
    # Twisting luminous reed clusters rise in the shallows; there is no fake solid rain column.
    for x, z, h in [(-6, 0, 3), (5, -2, 4), (-4, -5, 6), (6, 2, 2), (-5, 3, 1), (2, -6, 3)]:
        for dx, dz, n in [(0, 0, h), (1, 0, max(1, h - 3)), (0, 1, 1)]:
            box(d, (x + dx, -2, z + dz), (x + dx, n - 1, z + dz), block("dark_prismarine"))
            d[x + dx, n, z + dz] = lm("tile", 0x246478) if dx or dz else ICE
            if not (dx or dz):
                lantern(d, x, n + 1, z, 0x8CFFF2)
    for x, z, h in [(-8, -3, 3), (8, -5, 3), (-5, -9, 2), (8, 3, 3)]:
        tuft(d, x, h, z, 3, 2, 3, LEAF)
    # Strands of turquoise dew hang along the back of the spring.
    for x, z in [(-8, -5), (-7, -8), (-6, -9), (-3, -10), (1, -9), (4, -10), (8, -6), (9, -3)]:
        for y in range(12, 24):
            if d.get((x, y, z), AIR) != AIR:
                drape(d, x, y, z, 4 + grain(x, y, z) % 6)
                break


def lodestone(d):
    """A rising seed in a split heartwood cradle hanging off the north leader."""
    for side in (-1, 1):
        limb(
            d,
            [
                (side * 5, 22, -13, 2.3),
                (side * 4, 17, -9, 1.7),
                (side * 3, 13, -6, 1.2),
                (side * 4, 9, -5, 1),
                (side * 2, 6, -5, 0.85),
                (0, 5, -5, 0.7),
            ],
            (RIDGE, BARK, BARK),
        )
        # Inlaid lines continue down both horns into the brass cup.
        for a, b in [((4, 13), (5, 10)), ((5, 10), (4, 8)), ((4, 8), (2, 6)), ((2, 6), (0, 5))]:
            line(d, (side * a[0], a[1], -4), (side * b[0], b[1], -4), GOLD)
        tuft(d, side * 4, 15, -7, 3, 2, 3, BLOOM)
        for u, length in [(3, 4), (5, 6), (6, 3)]:
            drape(d, side * u, 15, -6, length)
        for y in (7, 10, 13):
            x = side * (3 if y == 7 else 5 if y == 10 else 4)
            d[x, y, -4] = HONEY
    for y, r in enumerate([0.45, 1.45, 2.1, 2.15, 1.58, 1.1, 0.6, 0.4], 6):
        for x in range(-2, 3):
            for v in range(-2, 3):
                if hypot(x, v) <= r:
                    shade = (0x1F7F99, 0x37C9CB, 0x7CF6E3, 0xCCFFF0)[min(3, (y - 6) // 2 + int(x == -1))]
                    d[x, y, v - 5] = lm("lamp" if x == -1 or y >= 11 else "brick", shade)
    box(d, (0, 3, -5), (0, 5, -5), CORD)
    d[0, 2, -5] = lm("lantern[hanging=true]", 0x6BFFEC)


def waymarks(d):
    # Split a single inlaid stem at the shore. Surveyors follow brass; water flows west.
    for x in range(-10, 11):
        z = 11 if abs(x) < 4 else 10 if abs(x) < 8 else 9
        d[x, 0, z] = (ICE if x < 0 else HONEY) if abs(x) in (4, 8) else (
            "gensokyou:inverse_rain_vein", JADE[1] if x < 0 else GOLD[1])
    d[0, 0, 11] = COPPER
    for side in (-1, 1):
        x = side * 7
        box(d, (x, 1, 12), (x, 4, 12), RIDGE)
        box(d, (x - 1, 4, 12), (x + 1, 4, 12), BEAM)
        d[x, 5, 12] = lm("tile_slab[type=bottom]", 0x487078)
        d[x, 3, 12] = "gensokyou:inverse_rain_signal", ICE[1] if side < 0 else HONEY[1]
        d[x + side, 3, 12] = lm("curtain[facing=south]", 0x43DCC9 if side < 0 else 0xFFB34D)
    for z in (8, 10):
        d[-12, 1, z] = ICE
    # Stand on the threshold under the tilted measuring arm, looking straight down into the grotto.
    box(d, (-13, 2, 7), (-13, 3, 7), BEAM)
    box(d, (-13, 3, 8), (-13, 3, 10), COPPER)
    d[-13, 2, 10] = lm("lantern[hanging=true]", 0x7AFFEB)
    for x in (-13, -14, -15, -16, -17, -18, -19, -20, -21):
        d[x, x + 12, 8] = ICE if x % 3 == 0 else ("gensokyou:inverse_rain_vein", JADE[1])
    for path in (LOWER, UPPER):
        for x, y, z in path[1:-1]:
            if d[x, y, z][0] == "gensokyou:landmark_wood":
                d[x, y, z] = GOLD if path is LOWER else JADE


GATES = (7, 0, -7)


def grotto(d):
    # A ribbed stone skin separates the cavern from the surface pond and local terrain.
    for x in range(-42, -8):
        for z in range(-18, 19):
            q = hypot((x + 25) / 16, z / 17) + 0.037 * sin(z * 1.4 + x * 0.8)
            if q > 1:
                continue
            roof = round(1 - 5 * q**4 + 0.6 * sin(x * 0.7) + 0.4 * cos(z * 1.6))
            for y in range(-12, 3):
                if q < 0.88 and -9 < y < roof:
                    d[x, y, z] = AIR
                elif y <= roof + 1 or y <= -9 or q >= 0.88:
                    d[x, y, z] = (
                        MOSS
                        if y == -9 and cos(x * 0.5 + z) > 0.35
                        else (ROCK, SLATE, ROCK, block("deepslate"))[grain(x // 2, y // 2, z // 2) % 4]
                    )
    for z in (-12, -5, 4, 12):
        limb(d, [(-37, -8, z, 1.9), (-34, -3, z, 1.6), (-29, 0, z + 1, 2), (-24, 2, z + 2, 1.5)])
    for x, z, h, r, kind in [
        (-18, 2, 4, 4, BLUE),
        (-18, -6, 3, 3, LILAC),
        (-21, -11, 4, 3, BLUE),
        (-21, 12, 3, 3, LILAC),
        (-32, 10, 4, 3, LILAC),
        (-33, -8, 4, 3, BLUE),
        (-36, 2, 5, 4, BLUE),
        (-16, 5, 3, 2, LILAC),
        (-24, -13, 2, 2, RUST),
    ]:
        glow = "gensokyou:inverse_rain_gill" if kind == BLUE else "gensokyou:landmark_lamp"
        mushroom(d, x, -9, z, h, r, kind, glow)
    for x, z in [(-20, 1), (-22, -4), (-23, 10), (-19, -9), (-28, 10), (-29, -11), (-32, 4), (-34, -3)]:
        for y in range(-5, 3):
            if d.get((x, y, z), AIR) != AIR:
                drape(d, x, y, z, 3, True)
                break
    for j, z in enumerate(GATES):
        # Basins and their individual brass-rimmed meters. Painted notches show the target;
        # the offset gold float shows current water. The handwheel faces east onto the walk.
        box(d, (-32, -11, z - 3), (-26, -9, z + 3), RIM)
        box(d, (-31, -10, z - 2), (-27, -9, z + 2), WATER)
        for x in (-32, -26):
            for dz in (-3, 3):
                box(d, (x, -9, z + dz), (x, -7, z + dz), SLATE)
                d[x, -7, z + dz] = ICE
        for dz in (-2, 2):
            box(d, (-28, -9, z + dz), (-28, -4, z + dz), RIDGE)
            d[-28, -5, z + dz] = GOLD
        box(d, (-28, -4, z - 2), (-28, -4, z + 2), COPPER)
        box(d, (-28, -9, z - 1), (-28, -5, z + 1), SLATE)
        for index in range(3):
            d[-27, -8 + index, z - 1] = ("gensokyou:inverse_rain_mark", ICE[1]) if index == (1, 0, 2)[j] else TRACK
            d[-27, -8 + index, z + 1] = ("gensokyou:inverse_rain_float", GOLD[1]) if index == 2 - j else TRACK
        d[-26, -8, z] = BEAM
        d[-26, -7, z] = "gensokyou:inverse_rain_wheel", 0xFFCB77
        for dz in (-1, 1):
            d[-26, -8, z + dz] = lm("brick_slab[type=bottom]", 0xE59B45)
        for k in range(-2, 3):
            d[-30, -11, z + k] = ICE if not k else ("gensokyou:inverse_rain_vein", JADE[1])
    box(d, (-32, -6, -10), (-32, -6, 10), COPPER)
    for z in GATES:
        box(d, (-32, -8, z), (-32, -5, z), GOLD)
    trail(d, [(-10, 0, 9), (-13, -1, 9), (-21, -9, 9), (-24, -9, 9)], 1.45, stairs=True)
    trail(d, [(-10, 0, -10), (-13, -1, -10), (-21, -9, -10), (-24, -9, -10)], 1.45, stairs=True)
    trail(d, [(-24, -9, 9), (-24, -9, -10)], 1.6, (SLATE, SLATE, RIM))
    for z in range(-9, 10):
        d[-23, -9, z] = RIM if z % 7 else ICE
    for z in (-10, 9):
        for x, y in [(-13, -1), (-17, -5), (-21, -9)]:
            d[x, y + 1, z + (2 if z < 0 else -2)] = ICE
    for z in (-4, 3):
        d[-22, -9, z] = "gensokyou:inverse_rain_vein", JADE[1]
        lantern(d, -22, -8, z, 0x9AFFFF)


# Nodes are top surfaces, not player feet. Gaps between knots allow a pause between climbs.
LOWER = [
    (10, 0, 9),
    (12, 3, 4),
    (12, 5, -2),
    (10, 7, -7),
    (5, 10, -11),
    (-3, 12, -11),
    (-9, 15, -9),
    (-11, 18, -4),
    (-11, 20, 3),
    (-7, 22, 9),
    (-2, 23, 11),
    (6, 23, 12),
    (11, 24, 11),
    (15, 25, 10),
]
UPPER = [
    (15, 25, 10),
    (12, 27, 4),
    (11, 29, -4),
    (8, 32, -10),
    (2, 35, -12),
    (-6, 37, -10),
    (-10, 39, -6),
    (-9, 41, 2),
    (-7, 43, 7),
    (0, 46, 10),
    (7, 48, 10),
    (12, 50, 5),
    (13, 53, -2),
    (10, 55, -8),
    (4, 57, -11),
    (-4, 59, -10),
    (-9, 60, -5),
    (-9, 61, 2),
    (-6, 62, 7),
    (2, 62, 10),
    (8, 62, 9),
]
RETURN = [(34, 25, 5), (31, 25, 2), (27, 26, -2), (21, 28, -3), (15, 29, -4), (11, 29, -4)]


def ascent(d):
    for path in (LOWER, UPPER, RETURN):
        limb(d, [(x, y - 2, z, 2.35 + 0.44 * sin(x + z)) for x, y, z in path])
    # The two spans are cantilevered off the living leaders on both sides.
    for nodes in [
        [(-14, 14, 8, 3), (-7, 18, 10, 2), (0, 21, 11, 2.4), (9, 20, 12, 2), (16, 13, 12, 3)],
        [(-15, 35, -2, 3), (-9, 38, 7, 2.5), (1, 44, 11, 2), (8, 45, 11, 3), (18, 41, 10, 3)],
        [(-8, 52, -14, 3), (-10, 57, -4, 2), (-8, 59, 5, 2)],
    ]:
        limb(d, nodes)
    for index, (x, y, z, r) in enumerate(
        [
            (-10, 10, -10, 4),
            (-11, 15, 0, 4),
            (-12, 19, 5, 5),
            (6, 20, 13, 3),
            (11, 26, -2, 5),
            (-7, 34, -9, 5),
            (-11, 40, 4, 5),
            (-5, 44, 9, 4),
            (3, 47, 11, 5),
            (13, 50, 3, 4),
            (-8, 58, 1, 5),
        ]
    ):
        mushroom(d, x, y - 4, z, 4, r, (BLUE, RUST, LILAC)[index % 3])
    for x, y, z in [
        (-14, 23, 9),
        (-12, 39, 1),
        (-13, 47, 8),
        (11, 38, 3),
        (18, 32, 1),
        (-13, 10, 10),
        (-5, 22, 11),
        (6, 23, 12),
        (-4, 45, 9),
        (7, 48, 10),
        (3, 61, 10),
        (10, 13, -7),
    ]:
        if d.get((x, y, z), AIR) != AIR:
            tuft(d, x, y, z, 4, 2, 4, BLOOM if x < 0 else LEAF)
    for x, y, z in LOWER[3:] + UPPER[1:]:
        for dx, dz in [(-1, 0), (1, 1), (0, -1)]:
            for h in range(6, 0, -1):
                if d.get((x + dx, y - h, z + dz), AIR) != AIR:
                    drape(d, x + dx, y - h, z + dz, 3 + grain(x + dx, y, z + dz) % 6, dx == 0)
                    break
    # A second turn overlaps the first in plan. Carve the levels independently.
    for path in (LOWER, UPPER[:10], UPPER[9:], RETURN):
        trail(d, path, 1.82, stairs=True)


def station(d):
    # Sway bridge with hanging lanterns, anchored chains and two independent approaches.
    for x in range(15, 33):
        a = (x - 15) / 17
        y = 25 - round(2 * sin(pi * a))
        box(d, (x, y + 1, 8), (x, y + 5, 12), AIR)
        box(d, (x, y, 8), (x, y, 12), PLANK if x % 3 else HEART)
        box(d, (x, y - 1, 8), (x, y - 1, 12), BEAM if x % 4 == 0 else lm("wood_slab[type=top]", 0x835345))
        for z in (8, 12):
            d[x, y + 1, z] = lm("wood_fence[west=true,east=true]", 0x886344)
            cy = y + 2 + round(3 * (1 - sin(pi * a)))
            if x % 4 == 0 or x in (15, 31):
                box(d, (x, y, z), (x, cy, z), RIDGE)
                d[x, cy, z] = GOLD
                lantern(d, x, cy + 1, z)
                d[x, y - 2, z] = lm("lantern[hanging=true]", 0xFFB442)
            else:
                d[x, cy, z] = lm("wood_fence[east=true,west=true]", 0x503329)
                box(d, (x, y + 2, z), (x, cy - 1, z), CORD)
    for x in range(30, 45):
        for z in range(16):
            if hypot((x - 37) / 8.5, (z - 7) / 9.5) > 1.05:
                continue
            box(d, (x, 26, z), (x, 33, z), AIR)
            d[x, 25, z] = PLANK if (x + z) % 5 else HEART
            d[x, 24, z] = BEAM
            if z in (0, 15) or x == 44:
                d[x, 26, z] = lm(
                    "wood_fence[east=true,west=true]" if x != 44 else "wood_fence[north=true,south=true]",
                    0x7D5434,
                )
    for z in (2, 8):
        for x in (34, 42):
            line(d, (37, 21, 7), (x, 24, z), RIDGE)
            box(d, (x, 24, z), (x, 30, z), RIDGE)
            d[x, 26, z] = COPPER
            d[x, 29, z] = GOLD
        box(d, (34, 30, z), (42, 30, z), BEAM)
        for h in range(1, 4):
            box(d, (34 + h, 30 + h, z), (42 - h, 30 + h, z), HEART)
            d[38, 30 + h, z] = HONEY if h != 3 else GOLD
    for z in range(1, 10):
        for x in range(32, 45):
            k = abs(x - 38)
            y = 34 - (k * 3 + 1) // 4
            d[x, y, z] = lm("tile", 0x317574 if z % 3 else 0x498B7F)
            d[x, y - 1, z] = BEAM
            if k == 0 or z in (1, 9):
                d[x, y + 1, z] = lm("tile_slab[type=bottom]", 0xD09146 if k == 0 else 0x5FA097)
    for z in range(3, 8):
        for x in (34, 42):
            d[x, 26, z] = PLANK
            d[x, 30, z] = BEAM
            if z == 5:
                box(d, (x, 27, z), (x, 29, z), RIDGE)
    box(d, (35, 26, 2), (41, 29, 2), HEART)
    box(d, (37, 27, 2), (39, 28, 2), lm("shoji[east=true,west=true]", 0xFFCE79))
    box(d, (40, 26, 3), (41, 28, 3), lm("bookshelf", 0xBC7A49))
    box(d, (36, 26, 4), (39, 26, 4), BEAM)
    d[36, 27, 4] = block("cartography_table")
    d[37, 27, 4] = lm("wood_slab[type=bottom]", 0xFFE2A1)
    lantern(d, 39, 27, 4)
    for x in (35, 36, 40, 41):
        d[x, 29, 8] = lm("curtain[facing=south]", 0x357573)
        d[x, 26, 8] = HEART
    for x in (34, 42):
        d[x, 28, 9] = lm("lantern[hanging=true]", 0xFFC957)
        d[x, 29, 9] = CORD
        d[x, 30, 9] = BEAM
    # Brass sighting tube and the second, upright triangulation frame at the bridge head.
    box(d, (39, 26, 12), (39, 27, 12), RIDGE)
    box(d, (37, 28, 12), (43, 28, 12), COPPER)
    for x in (38, 41, 43):
        d[x, 28, 12] = GOLD
    for y, z in [(29, 12), (27, 12), (28, 11), (28, 13)]:
        d[43, y, z] = GOLD
    d[44, 28, 12] = ICE
    for z in (6, 12):
        post(d, 32, 26, z, 3)
    box(d, (32, 29, 6), (32, 29, 12), BEAM)
    d[32, 28, 9] = "gensokyou:inverse_rain_signal", HONEY[1]
    d[32, 27, 12] = "gensokyou:inverse_rain_bridge", 0xFFCD88
    d[39, 27, 12] = "gensokyou:inverse_rain_lens", 0xFFE2A1
    for x in (32, 38):
        d[x, 28, 12] = "gensokyou:inverse_rain_echo", GOLD[1]
    for x, z in [(33, 13), (41, 9), (42, 10), (40, 5)]:
        d[x, 26, z] = lm("bookshelf", 0x95603B)
    # An archive pedestal, not a v1 cache block entity.
    d[40, 26, 6] = COPPER
    d[40, 27, 6] = "gensokyou:inverse_rain_archive", 0xFFE2A1


def flower(d):
    # Three overlapping fans with soft changes of elevation around the perimeter.
    for x in range(-3, 37):
        for z in range(-21, 16):
            u, v = x - 16, z + 3
            a = atan2(v, u)
            q = hypot(u / 17, v / 14) / (1 + 0.12 * sin(3 * a) + 0.06 * cos(7 * a))
            if q > 1.04 or (x < 5 and -7 < z < 7):
                continue
            y = 62 + (int(2 * (q - 0.66) / 0.4) if q > 0.66 and z < 6 else 0)
            vein = abs(sin(4 * a + q * 0.85))
            mat = MOSS if q > 0.62 + 0.14 * vein else lm("wood", 0x8A8453 if vein > 0.6 else 0xB6A36B)
            if vein < 0.17 or abs(q - 0.57) < 0.031:
                mat = GOLD if q < 0.6 else JADE
            if q < 0.4:
                mat = lm("brick", 0x466A6A) if vein > 0.2 else JADE
            if q > 0.86:
                mat = (LEAF, LIGHT, BLOOM)[grain(x, y, z) % 3]
            depth = round(1 + 4 * (1 - q))
            box(d, (x, y - depth, z), (x, y - 1, z), BARK if sin(8 * a) < 0 else STAR)
            d[x, y, z] = mat
            if q > 0.92 and grain(x, y, z) % 12 == 0:
                drape(d, x, y - depth, z, 6 + grain(x, y, z) % 7, True)
    for x, z, r in [(3, -11, 3), (9, -15, 4), (24, -14, 3), (31, -2, 3), (26, 7, 2), (6, 5, 2)]:
        tuft(d, x, 64, z, r, 2, r, BLOOM)
        tuft(d, x, 65, z, r - 1, 1, r - 1, PINK)
    for x, z in [(8, -9), (22, -11), (26, 1), (10, 4)]:
        d[x, 63, z] = GOLD
        lantern(d, x, 64, z, 0xFFCBE2)
    # A crown of outward-curling sepals around a taller, closed corolla. The gap faces south.
    for j in range(7):
        a = -pi / 2 + j * 2 * pi / 7
        for h, (r, w) in enumerate([(1, 1.45), (2.1, 1.52), (3, 1.4), (3.85, 1.18), (4.55, 0.85), (5, 0.45)]):
            for x in range(-5, 6):
                for z in range(-5, 6):
                    along, across = x * cos(a) + z * sin(a), abs(z * cos(a) - x * sin(a))
                    if abs(along - r) < 0.94 and across < w and (z < 3 or abs(x) > 1):
                        palette = (0x236356, 0x459470, 0x843C73, 0xCD5892, 0xF18EB5, 0xFFCEE0)
                        d[x + 16, 63 + h, z - 3] = lm("brick" if across > 0.55 else "wood", palette[h])
        if j in (1, 2, 5, 6):
            x, z = 16 + round(4 * cos(a)), -3 + round(4 * sin(a))
            d[x, 67, z] = ("gensokyou:inverse_rain_signal", 0xFFB1D1) if z == -2 else lm("lamp", 0xFFB1D1)
    for h, r in enumerate((1.2, 1.6, 1.8, 2.15, 2.4, 2.25, 1.7, 1.2, 0.5)):
        for u in range(-2, 3):
            for v in range(-2, 3):
                if hypot(u, v) <= r:
                    shade = (
                        0x398060,
                        0x529B65,
                        0xC44C83,
                        0xC44C83,
                        0xE2699E,
                        0xFF91B5,
                        0xFFB2CE,
                        0xFFEBD3,
                        0xFFD675,
                    )[h]
                    d[16 + u, 63 + h, v - 3] = lm("lamp" if h > 6 or u == 0 and h > 2 else "wood", shade)
    d[16, 63, 0] = GOLD
    d[16, 64, 0] = "gensokyou:inverse_rain_flower", 0xFFADC5
    d[6, 62, 0] = "gensokyou:inverse_rain_return", 0xA9FFE9


def prune(d):
    """A scalloped leaf or cut bark sliver can become an island after carving a passage."""
    solid = {p for p, m in d.items() if m not in (AIR, WATER)}
    todo = deque([(-12, 0, 41)])
    solid.remove(todo[0])
    while todo:
        x, y, z = todo.popleft()
        for p in ((x + 1, y, z), (x - 1, y, z), (x, y + 1, z), (x, y - 1, z), (x, y, z + 1), (x, y, z - 1)):
            if p in solid:
                solid.remove(p)
                todo.append(p)
    if len(solid) > 24:
        raise ValueError(f"Detached structure: {len(solid)} cells near {min(solid)}")
    print(f"Pruned {len(solid)} edge voxels")
    for p in solid:
        d[p] = AIR


def draw_rooms(d):
    heart(d)
    grotto(d)
    lodestone(d)
    ascent(d)
    station(d)
    flower(d)
    waymarks(d)
    anchors = {
        "version": "inverse_rain_v2",
        "coordinates": "site-local xyz, inclusive boxes; feet are air cells above support",
        "feet": {
            "entrance": (-12, 1, 41),
            "heart": (0, 1, 12),
            "root_down": (-11, 1, 9),
            "root_up": (-11, 1, -10),
            **{f"gate_{i}": (-24, -8, z) for i, z in enumerate(GATES)},
            "lower_rest": (-11, 19, -4),
            "bridge": (15, 26, 10),
            "bridge_calibration": (32, 26, 10),
            "telescope": (39, 26, 10),
            "archive": (38, 26, 6),
            "station_return": (30, 26, 1),
            "guard_near": (33, 26, 8),
            "guard_far": (42, 26, 13),
            "trial_entry": (11, 30, -4),
            "rest_1": (-6, 38, -10),
            "rest_2": (12, 51, 5),
            "trial_exit": (8, 63, 9),
            "flower": (16, 63, 2),
            "guardian": (21, 63, 3),
            "return": (6, 63, 0),
        },
        "interact": {
            **{f"gate_{i}": (-26, -7, z) for i, z in enumerate(GATES)},
            "bridge_calibration": (32, 27, 12),
            "telescope": (39, 27, 12),
            "archive": (40, 27, 6),
            "flower": (16, 64, 0),
        },
        "gauges": [
            {
                "z": z,
                "target": (-27, -8 + target, z - 1),
                "float": (-27, -8 + 2 - i, z + 1),
                "basin": [-31, -10, z - 2, -27, -9, z + 2],
            }
            for i, (z, target) in enumerate(zip(GATES, (1, 0, 2)))
        ],
        "volumes": {
            "grotto": [-39, -11, -14, -12, 1, 14],
            "station": [15, 21, -4, 45, 38, 16],
            "flight": [-2, 1, -2, 2, 69, 2],
            "gate_low": [-13, 36, -14, 13, 37, 14],
            "gate_high": [-14, 49, -14, 15, 50, 14],
            "arena": [3, 62, -17, 33, 78, 12],
        },
        "fx": {
            "spring": (0, 1, 0),
            "seed": (0, 9, -5),
            "rain_top": (0, 68, 0),
            "bud": (16, 71, -3),
            "bearing": (0, 75, 0),
        },
    }
    for key in ("trial_entry", "rest_1", "rest_2"):
        x, y, z = anchors["feet"][key]
        d[x, y-1, z] = "gensokyou:inverse_rain_rest", 0x8AF7EF
    for key in ("guard_near", "guard_far"):
        x, y, z = anchors["feet"][key]
        d[x, y-1, z] = "gensokyou:inverse_rain_sentry", 0xFF9373
    prune(d)
    return anchors
