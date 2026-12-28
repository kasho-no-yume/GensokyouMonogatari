"""隙间渡 · two open, double-sided waygates. Run with python design/sukima-ferry/build_ferry.py."""

import argparse
import base64
import io
import json
import math
import sys
from pathlib import Path

import numpy as np

from ferry_atlas import make_atlas

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from _bbmodel_kit import ModelBuilder, compute_stats, kf, make_bbmodel_doc
from _mesh_winding import outward_mesh

ATLAS = 'sukima_ferry_atlas.png'
PERIOD = 8
TAGS = {-1: 'west', 1: 'east'}
FACES = {-1: 'north', 1: 'south'}


def loft(m, name, rings, material):
    """Bend the kit's capped four-sided profile, keeping its quad topology and UVs."""
    mats = [material] * (len(rings) - 1) if isinstance(material, str) else material
    rings = np.asarray(rings, dtype=float)
    pivot = rings[0].mean(axis=0)
    mesh = m.profile_mesh(name, pivot, 4, [(i, 1) for i in range(len(rings))],
                          mats, (mats[0], mats[-1]))
    for key, (x, index, z) in mesh['vertices'].items():
        section = rings[int(index)]
        if x == z == 0:
            point = section.mean(axis=0)
        else:
            point = section[int(x > 0) if z > 0 else 2 + int(x < 0)]
        mesh['vertices'][key] = (point - pivot).round(4).tolist()
    return mesh


def band(m, name, profile, z, depth, mat, start=0, end=1):
    """A closed strip in XY, optionally confined to a lane across the profile."""
    p = np.asarray(profile, dtype=float).reshape(-1, 2, 2)
    l, r = p[:, 0], p[:, 1]
    a, b = l + (r - l) * start, l + (r - l) * end
    dx, dy = b[0] - a[0]
    tx, ty = p[1].mean(axis=0) - p[0].mean(axis=0)
    if dx * ty < dy * tx:
        a, b = b, a
    front, back = z + depth / 2, z - depth / 2
    rings = [[(*lo, front), (*hi, front), (*hi, back), (*lo, back)] for lo, hi in zip(a, b)]
    return loft(m, name, rings, mat)


def stretched_profile(m, name, center, sides, rings, materials, caps, scale_xz, phase_deg=None,
                      rotation=(0, 0, 0)):
    # Scale after unwrapping: cap UVs must stay in their tile even on the wide landing.
    mesh = m.profile_mesh(name, center, sides, rings, materials, caps, phase_deg, rotation)
    for v in mesh['vertices'].values():
        v[0] = round(v[0] * scale_xz[0], 4)
        v[2] = round(v[2] * scale_xz[1], 4)
    return mesh


def lens(m, name, center, width, height, depth, mat, upright=False, sides=12, pointed=False):
    """Bevel-free inlays. In plan, height is the extent along Z."""
    radius = math.cos(math.pi / sides)
    mesh = stretched_profile(m, name, center, sides, [(-depth / 2, radius), (depth / 2, radius)],
                             [mat], (mat, mat), (width / 2, height / 2), phase_deg=0,
                             rotation=(90, 0, 0) if upright else (0, 0, 0))
    if pointed:
        for v in mesh['vertices'].values():
            v[2] = round(v[2] * (1 - .62 * (2 * v[0] / width) ** 2), 4)


def line(m, name, p, q, width, mat):
    x, y, z = (np.asarray(q) - p)
    center = (np.asarray(q) + p) / 2
    angle = math.degrees(math.atan2(-x, y))
    assert z == 0
    m.cube(name, center, (width, math.hypot(x, y), width), mat, rotation=(0, 0, angle))


def motion(m, tracks, name, vector, channel='rotation', waves=1, lag=0):
    # A small second harmonic slows the return. Wind catches the four knots in succession.
    frames = []
    for i in range(33):
        phase = 2 * math.pi * waves * (i % 32 / 32 - lag / PERIOD)
        gain = .87 * math.sin(phase) + .13 * math.sin(2 * phase)
        values = [round(a * gain, 4) for a in vector]
        frames.append(kf(m.ns, channel, PERIOD * i / 32, *values, f'{name}/{i}'))
    tracks[name] = frames


def court(m, high):
    w, d = (50, 23) if high else (40, 17)
    m.push_group('landing')
    for face in FACES:
        stretched_profile(m, 'approach', (0, 0, face * d), 8,
                          [(0, .93), (.45, 1), (1.35, 1), (1.9, .92)],
                          ['ink', 'basalt', 'rim'], ('ink', 'stone'), (19 if high else 15, 6))
        m.cube('step_gilt', (0, 1.94, face * (d + 4.1)), (13, .13, .42), 'gold')
        lens(m, 'waymark', (0, 2.04, face * (d + 3.35)), 4.5, 3.4, .15, 'gilt', sides=4)
    stretched_profile(m, 'cut_stone', (0, 0, 0), 8,
                      [(0, .97), (.6, 1), (1.55, 1), (1.9, .983), (2.35, 1), (2.9, 1), (3.5, .97)],
                      ['ink', 'basalt', 'gold', 'plum', 'stone', 'rim'], ('ink', 'paving'), (w, d))
    m.profile_mesh('lacquer_border', (0, 3.5, 0), 8,
                   [(0, .95), (.16, .95), (.16, .925), (.16, .852), (.16, .84), (0, .84)],
                   ['bronze', 'gold', 'plum', 'gilt', 'bronze', 'ink'], scale_xz=(w, d))
    # Inlaid eye: the pupil on the floor is the accessible core.
    m.pop_group()
    m.push_group('ferry_seal', origin=(0, 3.5, 0))
    for i, (w, d, mat) in enumerate([(43, 17, 'gold'), (39.5, 15, 'ink'), (34, 11, 'lacquer'),
                                     (29, 7.6, 'lilac'), (24, 5.6, 'plum')]):
        lens(m, 'lid', (0, 3.56 + .09 * i, 0), w, d, .15, mat, pointed=True)
    m.profile_mesh('coin', (0, 3.56, 0), 12, [(0, 7.5), (.54, 7.5), (.72, 6.9), (.75, 5.8)],
                   ['bronze', 'gold', 'plum'], ('ink', 'iris'))
    lens(m, 'diamond', (0, 4.36, 0), 7.5, 11.2, .2, 'gilt', sides=4)
    lens(m, 'pupil', (0, 4.5, 0), 4.2, 8.8, .16, 'plum', sides=4)
    lens(m, 'spark', (0, 4.6, 0), 1.5, 4, .16, 'white', sides=4)
    for face in FACES:
        for side in TAGS:
            m.cube('lead', (side * 10.2, 3.65, face * 9), (10, .18, .44), 'gold',
                   rotation=(0, side * face * 19, 0))
            lens(m, 'point', (side * 16, 3.7, face * 7), 3.5, 2, .26, 'gold', sides=4)
        lens(m, 'star', (0, 3.7, face * 11), 3, 5, .25, 'gilt', sides=4)
        if high:
            for side in TAGS:
                m.cube('branch', (side * 16, 3.69, face * 13), (22, .2, .5), 'gold',
                       rotation=(0, side * face * 17, 0))
                lens(m, 'petal', (side * 27.5, 3.69, face * 9.5), 5, 3.5, .24, 'lilac', sides=4)
            lens(m, 'star', (0, 3.7, face * 16), 4.5, 3.2, .26, 'lilac', sides=4)
    m.pop_group()


# Inside and outside edges of the crescent. The upper ends turn up like two pen strokes.
ARC = [(25, 10, 35, 10), (26.5, 20, 33.5, 20), (26, 28, 34, 28),
       (24.8, 35.5, 33.9, 36.5), (21, 42.5, 32, 44.5)]


def moonpost(m, side, high):
    x = side * (35 if high else 30)
    m.push_group(f'{TAGS[side]}_crescent', origin=(x, 4, 0))
    m.profile_mesh('sock', (x, 3.48, 0), 8,
                   [(0, 7.7), (.8, 8.2), (2, 8.2), (2.6, 7.5), (3, 7.5), (4, 6.7),
                    (6.8, 6.15), (7.4, 6.9), (8.35, 6.9), (9.3, 5.6)],
                   ['ink', 'stone', 'rim', 'gold', 'basalt', 'plum', 'bronze', 'gold', 'ink'],
                   ('basalt', 'plum'))
    if high:
        curve = np.array(ARC, dtype=float)
        curve[:, [0, 2]] += 5
        curve[3:, [1, 3]] += 4
        # The roofed gate terminates in the tie beam rather than piercing the tiles.
        curve = np.vstack([curve, (21.5, 51.2, 31, 55), (15.5, 56, 23, 58.5)])
    else:
        curve = np.array(ARC + [(15.5, 48, 27, 51.5), (12.5, 52, 21, 56.5),
                                (9.5, 56.5, 14.9, 59), (5.2, 63, 6.8, 63.8)])
    curve[:, [0, 2]] *= side
    band(m, 'moon_bone', curve, 0, 7, ['plum'] * (len(curve) - 2) + ['gold'])
    band(m, 'spine', curve, 0, 7.7, 'gold', .9, 1.02)
    band(m, 'inside', curve, 0, 7.5, 'gold', -.025, .1)
    band(m, 'back_lacquer', curve[:-1], 0, 5.75, 'plum', 1.012, 1.044)
    band(m, 'back_inlay', curve[:-1], 0, 1.55, 'lacquer', 1.04, 1.061)
    band(m, 'throat', curve[:-1], 0, 4.4, 'lacquer', -.046, -.015)
    band(m, 'violet', curve[:-1], 0, 7.3, 'lacquer', .12, .88)
    band(m, 'moonlight', curve[:-1], 0, 7.58, 'lilac', .25, .42)
    band(m, 'filigree', curve[2:-1], 0, 7.58, 'gilt', .71, .755)
    # A little outward counter-curve behind the knot, tucked in under the lanterns.
    spur = [(x + side * a, y, x + side * b, yy) for a, y, b, yy in
            ([(1, 35, 3, 34), (2, 43, 5.2, 42), (4, 48, 6.1, 48), (6, 53, 6.7, 53)] if high else
             [(1.7, 29, 4, 29), (3, 38, 7, 36), (7, 42, 9, 41), (9, 47, 9.6, 47)])]
    band(m, 'spur', spur, 0, 4.6, ['plum', 'lacquer', 'gold'])
    band(m, 'spur_edge', spur, 0, 5, 'gold', .78, 1.01)
    for y, h, mat in [(13.8, 1.25, 'gold'), (15, .55, 'gilt'), (27.6, 4, 'braid'),
                      (25.4, .54, 'gold'), (29.8, .54, 'gold')]:
        m.cube('tie', (x, y, 0), (10, h, 8.55), mat)
    for face in FACES:
        for y, off, size in [(40.7, -.55, 3.2), (48.4, -5.1, 2)]:
            cy = y + (4 if high else 0)
            lens(m, 'stud', (x + side * off, cy, face * 3.98), size, size * 1.35, .55,
                 'gilt', upright=True, sides=4)
    m.pop_group()


def bow(m, tracks, side, face, high):
    """The silk fans, silver paper and two streaming tails have independent silhouettes."""
    x, y, z = side * (35 if high else 30), 27.6, 5.1 * face
    ident = f'{TAGS[side]}_{FACES[face]}'
    m.push_group(f'knot_{ident}', origin=(x, y, z))
    for sign in (-1, 1):
        loop = [(x + sign * a, y + b, x + sign * c, y + d) for a, b, c, d in
                [(.2, 1, .2, -.8), (3.5, 3.8, 3.8, -1.1), (7.3, 5.7, 7.5, -2.1),
                 (9.4, 5, 9, -1), (9.65, 3.2, 9.45, .65)]]
        band(m, 'loop', loop, z, 1.7, 'silk')
        band(m, 'underfold', loop, z + face * .94, .3, 'fold', .61, .94)
        band(m, 'stitched_hem', loop, z + face * 1.04, .26, 'ivory', .09, .165)
    m.cube('tie', (x, y, z + face), (4.4, 4.25, 2.65), 'fold', 'peony')
    lens(m, 'lock', (x, y, z + face * 2.4), 5.2, 5.3, .9, 'gold', True, 4)
    lens(m, 'cabochon', (x, y, z + face * 3), 3, 3.75, .7, 'iris', True, 4)
    lens(m, 'sparkle', (x, y, z + face * 3.45), 1.4, 1.85, .32, 'white', True, 4)
    name = f'silk_{ident}'
    m.push_group(name, origin=(x, y, z))
    for sign in (-1, 1):
        out = side * sign
        drop = .87 if sign > 0 else .73
        tail = [(x + out * a, y - b * drop, x + out * c, y - d * drop) for a, b, c, d in
                [(.25, .3, 2.7, .45), (1.8, 5, 5.7, 4), (2.35, 10, 6.1, 8),
                 (4.35, 14.6, 6.8, 11.6), (5.3, 16.5, 8.9, 14)]]
        band(m, 'streamer', tail, z + .35 * face, .72, ['fold', 'silk', 'silk', 'peony'])
        band(m, 'selvedge', tail, z + .8 * face, .25, 'gilt', .79, .9)
    lag = .32 * side + .15 * face
    motion(m, tracks, name, (-face * 3, 0, 4.3 * side), lag=lag)
    m.pop_group()
    name = f'windbell_{ident}'
    z = face * 8.5
    m.cube('bell_loop', (x, y - 2.15, face * 7.75), (.85, .85, 1.95), 'gold')
    m.push_group(name, origin=(x, y - 2.15, z))
    m.cube('thread', (x, y - 3.6, z), (.5, 3.1, .5), 'gilt')
    m.profile_mesh('bell', (x, y - 7.6, z), 8, [(0, 1.86), (.5, 1.86), (1.1, 1.46),
                                                (2.7, 1.13), (3.3, .45)],
                   ['gilt', 'bronze', 'gold', 'gilt'], ('ink', 'gold'))
    m.cube('clapper', (x, y - 8.1, z), (.6, 1.55, .6), 'fold')
    m.cube('waybill', (x, y - 12.15, z), (2.65, 7.15, .34), 'rune', 'gold')
    motion(m, tracks, name, (3.4 * face, 0, -7 * side), waves=2, lag=lag + .22)
    m.pop_group()
    m.pop_group()


def crest(m, x, y, z, scale, face):
    """A gold-rimmed eye; the iris is faceted on both approaches."""
    layers = [(19, 9.6, 'gold'), (16.6, 7.8, 'plum'), (14.5, 6.4, 'ivory'),
              (6.5, 6.5, 'iris'), (2.4, 5.8, 'ink')]
    for i, (w, h, mat) in enumerate(layers):
        lens(m, 'eyelid', (x, y, z + face * scale * .55 * i), w * scale, h * scale,
             .68 * scale, mat, True, 12 if i < 4 else 4, i < 3)
    lens(m, 'glint', (x - scale, y + scale, z + face * scale * 2.65),
         1.4 * scale, 1.5 * scale, .45 * scale, 'white', True, 4)


def keystone(m, tracks, high):
    if high:
        for face, label in FACES.items():
            z = face * 17
            m.push_group(f'gable_{label}', origin=(0, 61, z))
            lens(m, 'mount', (0, 61, z - face * .55), 27, 16, 1.55, 'plum', True, 4)
            crest(m, 0, 60.5, z, 1.25, face)
            for sign in TAGS:
                plume = [(sign * a, y, sign * b, h) for a, y, b, h in
                         [(7, 61.8, 8.6, 60), (10.5, 64, 12, 62), (15, 65, 15.7, 64), (18, 67, 18.6, 67.2)]]
                band(m, 'brow', plume, z, 1.1, 'silk')
                band(m, 'brow_edge', plume, z, 1.42, 'gold', 0, .39)
            lens(m, 'forehead', (0, 67, z), 4, 7.7, 1.6, 'gold', True, 4)
            lens(m, 'stone', (0, 67.4, z + face * .92), 2, 4.55, .7, 'lilac', True, 4)
            name = f'drop_{label}'
            m.push_group(name, origin=(0, 55, z))
            m.cube('link', (0, 54, z), (.55, 3, .55), 'gilt')
            m.crystal_mesh('tear', (0, 50.25, z), 1.8, 3.1, 'lilac')
            motion(m, tracks, name, (3, 0, 8 * face))
            m.pop_group()
            m.pop_group()
    else:
        m.push_group('floating_eye', origin=(0, 53.2, 0))
        for face in FACES:
            crest(m, 0, 53.2, face * .32, .95, face)
        m.cube('link', (0, 48.6, 0), (.5, 3, .5), 'gold')
        m.crystal_mesh('tear', (0, 46.1, 0), 1.36, 2.1, 'lilac')
        motion(m, tracks, 'floating_eye', (0, 1, 0), 'position')
        m.pop_group()


def lantern(m, tracks, side):
    x = side * 50
    name = f'lantern_{TAGS[side]}'
    m.push_group(name, origin=(x, 54, 0))
    m.cube('cord', (x, 50.75, 0), (.74, 7, .74), 'gold')
    m.profile_mesh('lamp', (x, 39, 0), 8,
                   [(-7, 2.9), (-6.2, 3.5), (-5.4, 3.5), (-4.3, 4.45), (4.3, 4.45),
                    (5.65, 3.6), (5.95, 4.8), (6.8, 4.9), (8.25, 2.3), (8.7, 1.6)],
                   ['gold', 'plum', 'silk', 'chochin', 'peony', 'gilt', 'plum', 'lacquer', 'gold'],
                   ('gold', 'gold'))
    for sign in TAGS:
        for face in FACES:
            m.cube('brass_rib', (x + sign * 1.85, 39, face * 4.46), (.25, 8.6, .25), 'bronze')
    m.profile_mesh('fringe', (x, 31.95, 0), 8,
                   [(-11, 1.6), (-10, 1.5), (-4, .72), (-3, .96), (-2, .6), (0, .6)],
                   ['gold', 'silk', 'gilt', 'peony', 'gold'], ('peony', 'gold'))
    motion(m, tracks, name, (5 * side, 0, 3.75 * side), lag=.45 * side + .35)
    m.pop_group()


# Eave profile from gable to corner; the tiled pitches meet over the centre beam.
EAVE = [(0, 61), (6, 60.4), (13, 58.2), (22, 56), (32, 55.6),
        (41, 56.15), (48, 58), (53, 60.8), (56, 64.25)]


def canopy(m):
    m.push_group('tiled_canopy', origin=(0, 57, 0))
    curve = [(-x, y) for x, y in EAVE[:0:-1]] + EAVE

    def rail(name, height, thickness, depth, material, trim=0):
        section = curve[trim:len(curve) - trim]
        band(m, name, [(x, y + height, x, y + height - thickness) for x, y in section],
             0, depth, material)

    rail('tie_beam', -1.9, 3.7, 10, 'beam', 1)
    rail('beam_gilt', -5.3, .7, 10.5, 'gold', 1)
    rail('soffit', -.65, 1.8, 27, 'plum')
    rail('fascia', 0, 1.3, 33, 'gold')
    rail('fascia_shadow', -1.3, .7, 32, 'beam')
    for face in FACES:
        for a, b, lo, hi in [(0, 7.5, 10, 4.25), (7.5, 16.65, 4.25, .65)]:
            s, t = sorted(((a * face, lo), (b * face, hi)))
            loft(m, 'eave_tiles', [[(x, y + h, z) for z, h in
                                    [(t[0], t[1]), (t[0], -.05), (s[0], -.05), (s[0], s[1])]]
                                   for x, y in curve], 'roof')
        for sign in TAGS:
            for x, y in EAVE[1:-1]:
                m.cube('rafter', (sign * x, y - 2.45, face * 11), (1.5, 1.5, 8.5), 'beam', 'bronze')
                m.cube('rafter_cap', (sign * x, y - 2.45, face * 15.4), (1.65, 1.65, .65), 'gilt')
            for x, y in (EAVE[3], EAVE[6]):
                for a, b, lo, hi in [(0, 7.5, 10, 4.25), (7.5, 16.65, 4.25, .65)]:
                    m.cube('hip', (sign * x, y + (lo + hi) / 2, face * (a + b) / 2),
                           (1.85, 1.12, math.hypot(b - a, hi - lo) + .17), 'lacquer', 'plum',
                           rotation=(face * math.degrees(math.atan2(lo - hi, b - a)), 0, 0))
                lens(m, 'tile_end', (sign * x, y + .38, face * 16.85),
                     2.45, 2.45, .83, 'gold', upright=True, sides=8)
    rail('ridge', 11.45, 2.9, 4, 'plum')
    rail('ridge_inlay', 11.62, .7, 4.15, 'gold')
    for side in TAGS:
        x = 35 * side
        m.cube('corbel', (x, 51, 0), (8, 4, 12), 'plum', 'gold')
        m.cube('bracket', (x, 53.35, 0), (12, 2.35, 17), 'beam', 'gold')
        m.cube('joint', (x, 49.1, 0), (5.5, 3.5, 9), 'gold')
        line(m, 'brace', (x, 48, 0), (side * 45, 54, 0), 2.1, 'beam')
        m.cube('beam_tip', (50 * side, 56.24, 0), (2.2, 5.4, 11), 'gold')
        m.cube('ridge_end', (side * 54.55, 74.1, 0), (2.8, 4.2, 4.45), 'gold')
        m.crystal_mesh('ridge_jewel', (side * 54.6, 77.15, 0), 1.26, 2.35, 'lilac')
    m.pop_group()


def make_gate(tier, uv, atlas_b64):
    high = tier == 4
    name = f'sukima_ferry_tier_{tier}'
    m = ModelBuilder(name, f'gensokyou:{name}', uv)
    tracks = {}
    court(m, high)
    m.push_group('sukima_anchor', origin=(0, 25.5 if high else 23.5, 0))
    m.pop_group()
    for side in TAGS:
        moonpost(m, side, high)
        for face in FACES:
            bow(m, tracks, side, face, high)
        if high:
            lantern(m, tracks, side)
    if high:
        canopy(m)
    keystone(m, tracks, high)
    tiles = np.asarray(list(uv.values()))
    for elem in m.elements:
        if elem['type'] == 'mesh':
            _, report = outward_mesh(elem)
            if report.reversed_faces or report.repaired_caps or report.open_components:
                raise ValueError(report)
            for face in elem['faces'].values():
                coords = np.array(list(face['uv'].values()))
                if not np.any((tiles[:, :2] <= coords.min(0) + .001).all(1)
                              & (tiles[:, 2:] >= coords.max(0) - .001).all(1)):
                    raise ValueError(f"Off-tile UV in {elem['name']}: {coords}")
    clips = [{'name': 'idle', 'length': PERIOD, 'tracks': tracks}]
    return make_bbmodel_doc(m, ATLAS, atlas_b64, clips)


def main():
    from presentation import animate, draw_sheets, measure

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--animate', action='store_true', help='Also render an eight-second idle preview')
    args = parser.parse_args()
    atlas, uv = make_atlas()
    buf = io.BytesIO()
    atlas.save(buf, format='PNG')
    (HERE / ATLAS).write_bytes(buf.getvalue())
    embedded = base64.b64encode(buf.getvalue()).decode('ascii')
    docs, results = {}, {}
    for tier in (3, 4):
        doc = make_gate(tier, uv, embedded)
        stats = compute_stats(doc, [])
        measure(doc, tier, stats)
        (HERE / f"{doc['name']}.bbmodel").write_text(
            json.dumps(doc, ensure_ascii=False, separators=(',', ':')), encoding='utf-8')
        print(f"T{tier}: {stats['total_quads']} quads; {stats['anim_max_blocks']} blocks")
        docs[tier] = doc
        results[tier] = stats
    (HERE / 'stats.json').write_text(json.dumps(results, indent=2) + '\n', encoding='utf-8')
    draw_sheets(HERE, docs, np.asarray(atlas), results)
    if args.animate:
        animate(HERE, docs, np.asarray(atlas), results)


if __name__ == '__main__':
    main()
