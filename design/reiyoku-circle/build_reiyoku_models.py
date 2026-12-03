"""Procedural Blockbench (.bbmodel) & shared atlas generator for Reiyoku Circle (灵浴).

Business ID: gensokyou:reiyoku_circle
Tiers: T1 / T2 / T3 / T4 / T5 (5 tiers, NO T0)
Pedestal slots: 0 / 0 / 0 / 0 / 0 (player stands inside bath zone, NO offering pedestals)
Hard spatial contract:
  - Core at (0, 0, 0) [Blockbench units: x in [-8,8], y in [0,16], z in [-8,8]].
  - Default effective bath zone: horizontal radius <= 3 blocks (48 units) around core,
    player feet block Y in [core Y, core Y + 2] (0..32 units).
  - Bath zone does NOT auto-scale with tier/model; every tier keeps the r<=3 inner pool
    open, walkable, enterable, and keeps core (0,0,0) clickable.
"""
from __future__ import annotations

import base64
import io
import json
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from _bbmodel_kit import (  # noqa: E402
    TEX_SIZE,
    ModelBuilder,
    clamp_rgb,
    compute_stats,
    extract_scene_faces,
    hash2,
    kf,
    make_bbmodel_doc,
    make_float_spin_track,
    make_sway_track,
    make_uid,
    render_view,
)

OUT_DIR = Path(__file__).resolve().parent
NS = "reiyoku_circle"
PREFIX = "reiyoku_circle"
ATLAS_FILENAME = f"{PREFIX}_atlas.png"
BG_RGB = (18, 25, 34)

# 4x4 grid of 64x64 tiles inside 256x256 atlas
TILE_LAYOUT = [
    ("stone_dark",   0, 0),
    ("stone_light",  1, 0),
    ("stone_moss",   2, 0),
    ("wood_hinoki",  3, 0),
    ("wood_dark",    0, 1),
    ("roof_tile",    1, 1),
    ("roof_copper",  2, 1),
    ("bamboo",       3, 1),
    ("water_pool",   0, 2),
    ("water_foam",   1, 2),
    ("noren_blue",   2, 2),
    ("sign_wood",    3, 2),
    ("lantern_glow", 0, 3),
    ("gold_trim",    1, 3),
    ("shimenawa",    2, 3),
    ("spirit_glow",  3, 3),
]

UV_MAP: dict[str, tuple[int, int, int, int]] = {
    name: (gx * 64 + 1, gy * 64 + 1, gx * 64 + 63, gy * 64 + 63)
    for name, gx, gy in TILE_LAYOUT
}


# ---------------------------------------------------------------------------
# Procedural 256x256 pixel-art shared atlas
# ---------------------------------------------------------------------------
def build_atlas() -> Image.Image:
    img = Image.new("RGBA", (TEX_SIZE, TEX_SIZE), (0, 0, 0, 255))
    px = img.load()

    def fill_tile(gx: int, gy: int, fn):
        x0, y0 = gx * 64, gy * 64
        for ly in range(64):
            for lx in range(64):
                px[x0 + lx, y0 + ly] = fn(lx, ly)

    # (0,0) stone_dark: wet volcanic/onsen slate stone
    def t_stone_dark(x, y):
        bx, by = x // 4, y // 4
        n = hash2(bx, by, 11)
        n2 = hash2(x // 2, y // 2, 17)
        seam = (y % 16 == 0) or ((x + (y // 16) * 8) % 24 == 0)
        base = 56 + n * 18 + n2 * 8 - (14 if seam else 0)
        return clamp_rgb(base * 0.90, base * 0.98, base * 1.12)

    # (1,0) stone_light: carved pale river stone
    def t_stone_light(x, y):
        n = hash2(x // 3, y // 3, 23)
        n2 = hash2(x // 2, y // 2, 29)
        border = (x < 3 or x > 60 or y < 3 or y > 60)
        base = 128 + n * 24 + n2 * 10 - (18 if border else 0)
        return clamp_rgb(base * 0.94, base * 1.00, base * 1.05)

    # (2,0) stone_moss: mossy mountain rock
    def t_stone_moss(x, y):
        n = hash2(x // 4, y // 4, 37)
        moss = hash2(x // 6, y // 6, 41) + (0.28 if y < 22 else 0.0)
        if moss > 0.72:
            g = 94 + n * 34
            return clamp_rgb(g * 0.62, g * 1.05, g * 0.58)
        base = 68 + n * 22
        return clamp_rgb(base * 0.88, base * 0.94, base * 1.02)

    # (3,0) wood_hinoki: warm Japanese cypress planks
    def t_wood_hinoki(x, y):
        plank = (y % 16 == 0)
        grain = math.sin(x * 0.25 + hash2(x // 8, y // 4, 53) * 2.0) * 8
        n = hash2(x // 4, y // 2, 59) * 12
        r = 186 + grain + n - (28 if plank else 0)
        g = 144 + grain * 0.8 + n * 0.8 - (22 if plank else 0)
        b = 98 + grain * 0.5 + n * 0.5 - (16 if plank else 0)
        return clamp_rgb(r, g, b)

    # (0,1) wood_dark: dark aged cedar/lacquered timber
    def t_wood_dark(x, y):
        grain = math.sin(y * 0.35 + hash2(x // 4, y // 8, 67) * 2.5) * 6
        n = hash2(x // 3, y // 3, 71) * 10
        seam = (x % 16 == 0)
        r = 74 + grain + n - (14 if seam else 0)
        g = 52 + grain * 0.7 + n * 0.7 - (10 if seam else 0)
        b = 42 + grain * 0.5 + n * 0.5 - (8 if seam else 0)
        return clamp_rgb(r, g, b)

    # (1,1) roof_tile: deep indigo-slate ribbed kawara tiles
    def t_roof_tile(x, y):
        rib = math.sin(x * math.tau / 12.0) * 14
        row = (y % 16 < 2)
        n = hash2(x // 3, y // 3, 79) * 8
        base = 52 + rib + n - (14 if row else 0)
        return clamp_rgb(base * 0.82, base * 0.94, base * 1.18)

    # (2,1) roof_copper: verdigris patina copper ridge/trim
    def t_roof_copper(x, y):
        n = hash2(x // 4, y // 4, 83) * 22
        stripe = 10 if (y % 16 < 3) else 0
        return clamp_rgb(72 + n * 0.6 + stripe, 148 + n + stripe, 134 + n * 0.9 + stripe)

    # (3,1) bamboo: green bamboo stalks with nodes
    def t_bamboo(x, y):
        stalk = math.sin(x * math.tau / 16.0) * 14
        node = (y % 20 in (9, 10))
        n = hash2(x // 2, y // 4, 89) * 8
        if node:
            return clamp_rgb(138 + n, 152 + n, 86 + n)
        return clamp_rgb(84 + stalk * 0.7 + n, 142 + stalk + n, 76 + stalk * 0.6 + n)

    # (0,2) water_pool: serene translucent-look spirit spring water
    def t_water_pool(x, y):
        w1 = math.sin(x * 0.24 + y * 0.14) * 12
        w2 = math.cos(x * 0.16 - y * 0.26) * 10
        shimmer = 22 if (w1 + w2 > 16) else 0
        return clamp_rgb(66 + w1 * 0.5 + shimmer, 178 + w2 + shimmer, 214 + shimmer * 0.8)

    # (1,2) water_foam: bright aqua cascade / spirit ripple
    def t_water_foam(x, y):
        streak = math.sin(x * 0.45 + hash2(x // 4, y // 8, 97) * 2.0) * 16
        foam = 28 if ((x + y * 2) % 14 < 4) else 0
        return clamp_rgb(154 + foam + streak * 0.4, 228 + foam * 0.5, 244)

    # (2,2) noren_blue: indigo bath curtain with white wave crest
    def t_noren_blue(x, y):
        weave = (x + y) % 2 * 5
        # stylized white wave/steam motif near center
        dx, dy = (x - 32) / 18.0, (y - 34) / 18.0
        dist = math.hypot(dx, dy)
        ring = 0.72 < dist < 0.94
        wave = abs((y - 46) - math.sin(x * 0.32) * 3.5) < 1.8
        if ring or wave or y < 5:
            return clamp_rgb(232 - weave, 238 - weave, 244 - weave)
        return clamp_rgb(42 + weave, 78 + weave, 132 + weave)

    # (3,2) sign_wood: hinoki bath plaque with red stamp
    def t_sign_wood(x, y):
        border = (x < 5 or x > 58 or y < 5 or y > 58)
        if border:
            return clamp_rgb(78, 54, 40)
        # stylized vermilion stamp circle + brush strokes
        dx, dy = x - 32, y - 32
        if dx * dx + dy * dy < 15 * 15 and (abs(dx) < 3 or abs(dy) < 3 or abs(abs(dx) - 8) < 2):
            return clamp_rgb(188, 52, 48)
        n = hash2(x // 4, y // 2, 103) * 10
        return clamp_rgb(212 + n, 178 + n * 0.8, 132 + n * 0.6)

    # (0,3) lantern_glow: warm glowing washi lantern (emissive in preview)
    def t_lantern_glow(x, y):
        bar = (y % 16 == 0) or (x < 4 or x > 59)
        if bar:
            return clamp_rgb(82, 56, 38)
        glow = 1.0 - min(1.0, math.hypot(x - 32, y - 32) / 48.0) * 0.14
        return clamp_rgb(252 * glow, 214 * glow, 128 * glow)

    # (1,3) gold_trim: warm brushed gilt bronze
    def t_gold_trim(x, y):
        n = hash2(x // 3, y // 3, 109) * 14
        band = 14 if (y % 16 < 3) else 0
        return clamp_rgb(228 + n * 0.6 + band, 186 + n * 0.5 + band, 92 + n * 0.3)

    # (2,3) shimenawa: woven hemp rope & white shide paper
    def t_shimenawa(x, y):
        twist = math.sin((x + y) * 0.45) * 14
        return clamp_rgb(222 + twist, 210 + twist, 176 + twist)

    # (3,3) spirit_glow: luminous cyan-white spirit ring/dew (emissive in preview)
    def t_spirit_glow(x, y):
        d = math.hypot(x - 32, y - 32) / 36.0
        pulse = max(0.0, 1.0 - d * 0.35)
        return clamp_rgb(168 + 64 * pulse, 236 + 18 * pulse, 252)

    builders = [
        (0, 0, t_stone_dark), (1, 0, t_stone_light), (2, 0, t_stone_moss), (3, 0, t_wood_hinoki),
        (0, 1, t_wood_dark),  (1, 1, t_roof_tile),   (2, 1, t_roof_copper),(3, 1, t_bamboo),
        (0, 2, t_water_pool), (1, 2, t_water_foam),  (2, 2, t_noren_blue), (3, 2, t_sign_wood),
        (0, 3, t_lantern_glow),(1, 3, t_gold_trim),  (2, 3, t_shimenawa),  (3, 3, t_spirit_glow),
    ]
    for gx, gy, fn in builders:
        fill_tile(gx, gy, fn)
    return img


# ---------------------------------------------------------------------------
# Custom architectural mesh primitives (continuous slopes, curved eaves, rings)
# ---------------------------------------------------------------------------
def add_ring_mesh(
    m: ModelBuilder,
    name: str,
    center: tuple[float, float, float],
    r_inner: float,
    r_outer: float,
    thickness: float,
    sides: int,
    mat: str,
    edge_mat: str | None = None,
    rotation=(0.0, 0.0, 0.0),
):
    """Hollow polygonal ring (for water ripples, spirit halos, pool rims)."""
    cx, cy, cz = center
    ht = thickness * 0.5
    verts: dict[str, list[float]] = {}
    faces: dict[str, dict] = {}
    emat = edge_mat or mat

    for i in range(sides):
        a = i * math.tau / sides
        sa, ca = math.sin(a), math.cos(a)
        verts[f"ti{i:02x}"] = [round(r_inner * sa, 4), round(ht, 4), round(r_inner * ca, 4)]
        verts[f"to{i:02x}"] = [round(r_outer * sa, 4), round(ht, 4), round(r_outer * ca, 4)]
        verts[f"bi{i:02x}"] = [round(r_inner * sa, 4), round(-ht, 4), round(r_inner * ca, 4)]
        verts[f"bo{i:02x}"] = [round(r_outer * sa, 4), round(-ht, 4), round(r_outer * ca, 4)]

    def fquad(keys, material):
        u0, v0, u1, v1 = m.uv[material]
        faces[f"f{len(faces):06x}"] = {
            "vertices": keys,
            "uv": {k: list(pt) for k, pt in zip(keys, [(u0, v1), (u1, v1), (u1, v0), (u0, v0)])},
            "texture": 0,
        }

    for i in range(sides):
        i1 = (i + 1) % sides
        # top
        fquad([f"to{i:02x}", f"to{i1:02x}", f"ti{i1:02x}", f"ti{i:02x}"], mat)
        # bottom
        fquad([f"bi{i:02x}", f"bi{i1:02x}", f"bo{i1:02x}", f"bo{i:02x}"], mat)
        # outer wall
        fquad([f"bo{i:02x}", f"bo{i1:02x}", f"to{i1:02x}", f"to{i:02x}"], emat)
        # inner wall
        fquad([f"ti{i:02x}", f"ti{i1:02x}", f"bi{i1:02x}", f"bi{i:02x}"], emat)

    elem = {
        "type": "mesh",
        "name": name,
        "uuid": m._next_uid(name),
        "origin": [round(float(cx), 4), round(float(cy), 4), round(float(cz), 4)],
        "rotation": [round(float(v), 4) for v in rotation],
        "vertices": verts,
        "faces": faces,
        "shading": "flat",
        "visibility": True,
        "export": True,
    }
    return m._attach(elem)


def add_curved_roof(
    m: ModelBuilder,
    name: str,
    center: tuple[float, float, float],
    width_x: float,
    depth_z: float,
    height: float,
    eave_flare: float = 10.0,
    eave_lift: float = 4.5,
    ridge_ratio: float = 0.55,
    tile_mat: str = "roof_tile",
    trim_mat: str = "roof_copper",
    under_mat: str = "wood_dark",
    gold_ornament: bool = False,
    rotation=(0.0, 0.0, 0.0),
):
    """Curved Japanese hip-and-gable (irimoya) continuous mesh roof with upturned eaves."""
    cx, cy, cz = center
    hx, hz = width_x * 0.5, depth_z * 0.5
    rx = hx * ridge_ratio
    mx = hx * 0.78
    mz = hz * 0.55
    ox = hx + eave_flare
    oz = hz + eave_flare * 0.9

    # 3 vertical levels: ridge (top), mid-slope (concave curve), outer eave (upturned)
    verts = {
        # Ridge line (2 points along X)
        "rL": [-rx, height, 0.0],
        "rR": [rx,  height, 0.0],
        # Mid-slope ring (4 corners)
        "mFL": [-mx, height * 0.42,  mz],
        "mFR": [mx,  height * 0.42,  mz],
        "mBR": [mx,  height * 0.42, -mz],
        "mBL": [-mx, height * 0.42, -mz],
        # Outer eave ring (4 corners, corners lifted for upturned silhouette)
        "eFL": [-ox, eave_lift,  oz],
        "eFR": [ox,  eave_lift,  oz],
        "eBR": [ox,  eave_lift, -oz],
        "eBL": [-ox, eave_lift, -oz],
        # Eave midpoints (lower than corners -> authentic curved swoop!)
        "eF":  [0.0, 0.0,  oz * 0.94],
        "eB":  [0.0, 0.0, -oz * 0.94],
        "eL":  [-ox * 0.95, 1.0, 0.0],
        "eR":  [ox * 0.95,  1.0, 0.0],
        # Underside inner ceiling ring
        "uFL": [-hx * 0.88, -2.5,  hz * 0.88],
        "uFR": [hx * 0.88,  -2.5,  hz * 0.88],
        "uBR": [hx * 0.88,  -2.5, -hz * 0.88],
        "uBL": [-hx * 0.88, -2.5, -hz * 0.88],
    }
    faces: dict[str, dict] = {}

    def fpoly(keys, mat):
        u0, v0, u1, v1 = m.uv[mat]
        uvs = [(u0, v1), (u1, v1), (u1, v0), (u0, v0)][: len(keys)]
        faces[f"f{len(faces):06x}"] = {
            "vertices": keys,
            "uv": {k: list(pt) for k, pt in zip(keys, uvs)},
            "texture": 0,
        }

    # Upper slopes (ridge to mid)
    fpoly(["mFL", "mFR", "rR", "rL"], tile_mat)
    fpoly(["mBR", "mBL", "rL", "rR"], tile_mat)
    fpoly(["mBL", "mFL", "rL"], tile_mat)
    fpoly(["mFR", "mBR", "rR"], tile_mat)

    # Lower flared slopes (mid to curved eave)
    fpoly(["eFL", "eF", "mFR", "mFL"], tile_mat)
    fpoly(["eF", "eFR", "mFR"], tile_mat)
    fpoly(["eBR", "eB", "mBL", "mBR"], tile_mat)
    fpoly(["eB", "eBL", "mBL"], tile_mat)
    fpoly(["eBL", "eL", "mFL", "mBL"], tile_mat)
    fpoly(["eL", "eFL", "mFL"], tile_mat)
    fpoly(["eFR", "eR", "mBR", "mFR"], tile_mat)
    fpoly(["eR", "eBR", "mBR"], tile_mat)

    # Underside soffit (dark wood)
    fpoly(["eF", "eFL", "uFL", "uFR"], under_mat)
    fpoly(["eFR", "eF", "uFR"], under_mat)
    fpoly(["eB", "eBR", "uBR", "uBL"], under_mat)
    fpoly(["eBL", "eB", "uBL"], under_mat)
    fpoly(["eL", "eBL", "uBL", "uFL"], under_mat)
    fpoly(["eFL", "eL", "uFL"], under_mat)
    fpoly(["eR", "eFR", "uFR", "uBR"], under_mat)
    fpoly(["eBR", "eR", "uBR"], under_mat)
    fpoly(["uFL", "uBL", "uBR", "uFR"], under_mat)

    elem = {
        "type": "mesh",
        "name": name,
        "uuid": m._next_uid(name),
        "origin": [round(float(cx), 4), round(float(cy), 4), round(float(cz), 4)],
        "rotation": [round(float(v), 4) for v in rotation],
        "vertices": {k: [round(v, 4) for v in p] for k, p in verts.items()},
        "faces": faces,
        "shading": "flat",
        "visibility": True,
        "export": True,
    }
    m._attach(elem)

    # Ridge beam & optional gilded end ornaments (chibi / shachihoko silhouette)
    m.cube(
        f"{name}_ridge",
        (cx, cy + height + 1.4, cz),
        (rx * 2.08, 3.2, 3.6),
        trim_mat,
        top_mat=gold_ornament and "gold_trim" or trim_mat,
        rotation=rotation,
        origin=(cx, cy, cz),
    )
    if gold_ornament:
        for side, sx in (("L", -rx - 1.5), ("R", rx + 1.5)):
            m.cube(
                f"{name}_finial_{side}",
                (cx + sx, cy + height + 4.4, cz),
                (3.2, 5.2, 3.2),
                "gold_trim",
                rotation=(0.0, rotation[1], 14.0 if sx < 0 else -14.0),
                origin=(cx + sx, cy + height + 2.0, cz),
            )


def add_stone_lantern(m: ModelBuilder, tag: str, pos: tuple[float, float, float], scale: float = 1.0):
    """Traditional octagonal stone onsen lantern (Toro)."""
    x, y, z = pos
    s = scale
    # Base & shaft
    m.profile_mesh(
        f"{tag}_base",
        (x, y, z),
        sides=8,
        rings=[(0.0, 5.8 * s), (3.5 * s, 5.0 * s), (5.5 * s, 3.0 * s), (15.0 * s, 2.6 * s), (17.5 * s, 4.8 * s)],
        materials=["stone_dark", "stone_light", "stone_light", "stone_dark"],
        caps=("stone_dark", "stone_light"),
    )
    # Glowing firebox
    m.profile_mesh(
        f"{tag}_firebox",
        (x, y + 17.5 * s, z),
        sides=6,
        rings=[(0.0, 3.5 * s), (6.5 * s, 3.5 * s)],
        materials=["lantern_glow"],
        caps=("stone_dark", "stone_dark"),
    )
    # Flared roof cap + jewel finial
    m.profile_mesh(
        f"{tag}_cap",
        (x, y + 23.5 * s, z),
        sides=8,
        rings=[(0.0, 7.6 * s), (2.2 * s, 6.4 * s), (6.2 * s, 2.2 * s), (8.2 * s, 1.4 * s), (9.8 * s, 0.3 * s)],
        materials=["stone_moss", "stone_dark", "stone_light", "stone_light"],
        caps=("stone_dark", "stone_light"),
    )


def add_bamboo_spout(
    m: ModelBuilder,
    tag: str,
    start: tuple[float, float, float],
    end: tuple[float, float, float],
    drop_y: float,
    radius: float = 2.0,
):
    """Angled bamboo spring spout (Kakehi) + vertical flowing water stream."""
    mid = ((start[0] + end[0]) * 0.5, (start[1] + end[1]) * 0.5 + 1.2, (start[2] + end[2]) * 0.5)
    m.bezier_tube_mesh(
        f"{tag}_pipe",
        start,
        mid,
        end,
        radius_start=radius * 1.15,
        radius_mid=radius,
        radius_end=radius * 0.92,
        segments=6,
        sides=6,
        mat="bamboo",
        jitter_amp=0.02,
        cap_ends=True,
    )
    # Support post beneath spout
    sup_x = start[0] * 0.4 + end[0] * 0.6
    sup_z = start[2] * 0.4 + end[2] * 0.6
    sup_y = start[1] * 0.4 + end[1] * 0.6
    m.cube(
        f"{tag}_support",
        (sup_x, sup_y * 0.5, sup_z),
        (2.4, sup_y, 2.4),
        "wood_dark",
    )
    # Falling water stream (visual)
    stream_mid = (end[0] * 0.92, (end[1] + drop_y) * 0.5 + 1.5, end[2] * 0.92)
    stream_end = (end[0] * 0.84, drop_y, end[2] * 0.84)
    m.bezier_tube_mesh(
        f"{tag}_stream",
        end,
        stream_mid,
        stream_end,
        radius_start=radius * 0.55,
        radius_mid=radius * 0.62,
        radius_end=radius * 0.95,
        segments=5,
        sides=6,
        mat="water_foam",
        jitter_amp=0.04,
        cap_ends=False,
    )


def add_rock_cluster(
    m: ModelBuilder,
    tag: str,
    rocks: list[tuple[float, float, float, float, float, float, float, int]],
):
    """Natural asymmetric cluster of mossy onsen boulders.
    Each tuple: (x, y, z, height, base_r, tip_dx, tip_dz, seed).
    """
    for idx, (x, y, z, h, br, tdx, tdz, seed) in enumerate(rocks):
        m.spire_mesh(
            f"{tag}_rock_{idx}",
            (x, y, z),
            height=h,
            base_r=br,
            tip_offset=(tdx, tdz),
            sides=6,
            seed=seed,
            mat="stone_dark" if idx % 2 == 0 else "stone_moss",
            cap_mat="stone_moss",
            accent_mat="stone_light",
            jitter_amp=0.14,
        )


def add_arched_bridge(
    m: ModelBuilder,
    tag: str,
    center_z: float,
    width: float,
    length: float,
    base_y: float,
    arch_h: float,
):
    """Curved wooden footbridge spanning along Z (+Z entrance -> inner pool)."""
    segs = 6
    z0 = center_z - length * 0.5
    dz = length / segs
    for i in range(segs):
        t0 = i / segs
        t1 = (i + 1) / segs
        tm = (t0 + t1) * 0.5
        y0 = base_y + math.sin(t0 * math.pi) * arch_h
        y1 = base_y + math.sin(t1 * math.pi) * arch_h
        ym = (y0 + y1) * 0.5
        slope_deg = math.degrees(math.atan2(y1 - y0, dz))
        zm = z0 + (i + 0.5) * dz
        m.cube(
            f"{tag}_plank_{i}",
            (0.0, ym, zm),
            (width, 2.4, dz + 1.2),
            "wood_dark",
            top_mat="wood_hinoki",
            rotation=(-slope_deg, 0.0, 0.0),
        )
        # Side handrail posts at ends & mid
        if i in (0, 2, 3, segs - 1):
            for sx in (-width * 0.46, width * 0.46):
                m.cube(f"{tag}_post_{i}_{int(sx)}", (sx, ym + 5.8, zm), (2.2, 11.5, 2.2), "wood_dark", top_mat="gold_trim")
    # Curved top rail tubes on both sides
    for side, sx in (("L", -width * 0.46), ("R", width * 0.46)):
        m.bezier_tube_mesh(
            f"{tag}_rail_{side}",
            (sx, base_y + 10.5, center_z - length * 0.46),
            (sx, base_y + 10.5 + arch_h * 1.45, center_z),
            (sx, base_y + 10.5, center_z + length * 0.46),
            radius_start=1.1,
            radius_mid=1.2,
            radius_end=1.1,
            segments=6,
            sides=6,
            mat="wood_dark",
            jitter_amp=0.0,
            cap_ends=True,
        )


def add_core_spring_plinth(m: ModelBuilder, style: str = "simple"):
    """Low octagonal spring-eye collar around (0,0,0) leaving core block (y=0..16) exposed & clickable."""
    if style == "simple":
        add_ring_mesh(m, "core_spring_collar", (0.0, 5.4, 0.0), 8.4, 12.2, 10.8, 8, "stone_light", "stone_dark")
    else:
        add_ring_mesh(m, "core_spring_collar", (0.0, 5.6, 0.0), 8.4, 12.6, 11.2, 8, "stone_light", "stone_dark")
        add_ring_mesh(m, "core_spring_gold_rim", (0.0, 11.4, 0.0), 8.8, 11.6, 0.9, 8, "gold_trim", "roof_copper")
        for a_deg in (45, 135, 225, 315):
            a = math.radians(a_deg)
            m.cube(
                f"core_ornament_{a_deg}",
                (math.sin(a) * 12.4, 6.2, math.cos(a) * 12.4),
                (2.6, 3.2, 2.6),
                "roof_copper",
                top_mat="gold_trim",
                rotation=(0.0, a_deg, 0.0),
            )


def add_segmented_outer_curb(m: ModelBuilder, tag: str, radius: float, height: float, segs: int = 16, gap_deg: float = 16.0):
    """Segmented outer stone curb leaving a clean opening at +Z for the arched entrance bridge."""
    for i in range(segs):
        ang_deg = i * (360.0 / segs)
        if ang_deg <= gap_deg or ang_deg >= 360.0 - gap_deg:
            continue
        a = math.radians(ang_deg)
        sx = math.sin(a) * radius
        sz = math.cos(a) * radius
        seg_w = (math.tau * radius / segs) * 1.12
        m.cube(
            f"{tag}_{i}",
            (sx, height * 0.5, sz),
            (seg_w, height, 7.5),
            "stone_dark",
            top_mat="stone_light",
            rotation=(0.0, ang_deg, 0.0),
        )


def add_inner_bath_pool(m: ModelBuilder, pool_r: float = 46.0, rim_h: float = 10.5, ornate: bool = False):
    """Guaranteed walkable inner bath pool (r <= 48u / 3 blocks) with wide +Z entrance."""
    # Walkable stone floor at y = 0..3.0 (player feet Y = core Y)
    m.profile_mesh(
        "inner_pool_floor",
        (0.0, 0.0, 0.0),
        sides=12,
        rings=[(0.0, pool_r + 3.0), (3.0, pool_r + 2.0)],
        materials=["stone_dark"],
        caps=("stone_dark", "stone_dark"),
    )
    # Segmented natural stone rim around the pool, leaving wide +Z entrance gap (angle -28..+28 deg)
    segs = 12
    for i in range(segs):
        ang_deg = i * (360.0 / segs)
        # 0 deg is +Z front entrance; leave -30..+30 open for steps/bridge
        if ang_deg <= 25.0 or ang_deg >= 335.0:
            continue
        a = math.radians(ang_deg)
        r_mid = pool_r + 2.5
        sx = math.sin(a) * r_mid
        sz = math.cos(a) * r_mid
        seg_w = (math.tau * r_mid / segs) * 1.12
        h = rim_h + (1.5 if (i % 2 == 0 and not ornate) else 0.0)
        m.cube(
            f"pool_rim_{i}",
            (sx, h * 0.5, sz),
            (seg_w, h, 8.0),
            "stone_dark",
            top_mat="stone_light" if ornate else ("stone_moss" if i % 3 == 0 else "stone_light"),
            rotation=(0.0, ang_deg, 0.0),
        )

    # Wide +Z entrance stepping stones / gentle slope into the pool
    m.sloped_ramp_mesh(
        "pool_entry_ramp_in",
        (0.0, 2.5, pool_r - 2.0),
        width=28.0,
        length=14.0,
        h_low=1.0,
        h_high=6.5,
        direction="-Z",
        top_mat="wood_hinoki" if ornate else "stone_light",
        side_mat="stone_dark",
    )
    m.sloped_ramp_mesh(
        "pool_entry_ramp_out",
        (0.0, 0.0, pool_r + 10.0),
        width=30.0,
        length=12.0,
        h_low=1.0,
        h_high=9.0,
        direction="+Z",
        top_mat="wood_hinoki" if ornate else "stone_light",
        side_mat="stone_dark",
    )


def add_visual_pool_water(m: ModelBuilder, pool_r: float = 45.0, water_y: float = 9.2):
    """Visual-only water surface inside inner pool (no walking collision)."""
    m.profile_mesh(
        "visual_inner_water_surface",
        (0.0, water_y, 0.0),
        sides=12,
        rings=[(0.0, pool_r), (1.0, pool_r)],
        materials=["water_pool"],
        caps=(None, "water_pool"),
    )


def add_hanging_lantern_group(
    m: ModelBuilder,
    group_name: str,
    pivot: tuple[float, float, float],
    scale: float = 1.0,
    tracks: dict | None = None,
    length: float = 6.0,
    phase_flip: bool = False,
):
    px, py, pz = pivot
    m.push_group(group_name, origin=(px, py, pz))
    m.cube(f"{group_name}_cord", (px, py - 2.5 * scale, pz), (1.0, 5.0 * scale, 1.0), "wood_dark")
    m.profile_mesh(
        f"{group_name}_body",
        (px, py - 11.5 * scale, pz),
        sides=8,
        rings=[
            (0.0, 2.2 * scale),
            (1.6 * scale, 4.2 * scale),
            (5.4 * scale, 4.2 * scale),
            (7.0 * scale, 2.2 * scale),
        ],
        materials=["wood_dark", "lantern_glow", "wood_dark"],
        caps=("wood_dark", "wood_dark"),
    )
    m.cube(f"{group_name}_tassel", (px, py - 14.0 * scale, pz), (1.2 * scale, 4.5 * scale, 1.2 * scale), "gold_trim")
    m.pop_group()
    if tracks is not None:
        tracks[group_name] = make_sway_track(NS, group_name, length, amp_x=4.0, amp_z=3.0, phase_flip=phase_flip)


def add_hanging_noren_group(
    m: ModelBuilder,
    group_name: str,
    pivot: tuple[float, float, float],
    width: float,
    height: float,
    rotation_y: float = 0.0,
    tracks: dict | None = None,
    length: float = 6.0,
    phase_flip: bool = False,
):
    px, py, pz = pivot
    m.push_group(group_name, origin=(px, py, pz), rotation=(0.0, rotation_y, 0.0))
    # Split into 3 traditional curtain panels
    panel_w = width / 3.0 - 1.2
    for idx, ox in enumerate((-width / 3.0, 0.0, width / 3.0)):
        m.cube(
            f"{group_name}_panel_{idx}",
            (px + ox, py - height * 0.5, pz),
            (panel_w, height, 0.9),
            "noren_blue",
        )
    m.pop_group()
    if tracks is not None:
        tracks[group_name] = make_sway_track(NS, group_name, length, amp_x=5.0, amp_z=1.5, phase_flip=phase_flip)


def add_hanging_sign_group(
    m: ModelBuilder,
    group_name: str,
    pivot: tuple[float, float, float],
    size: tuple[float, float, float] = (8.0, 10.0, 1.4),
    rotation_y: float = 0.0,
    tracks: dict | None = None,
    length: float = 6.0,
    phase_flip: bool = False,
):
    px, py, pz = pivot
    sx, sy, sz = size
    m.push_group(group_name, origin=(px, py, pz), rotation=(0.0, rotation_y, 0.0))
    m.cube(f"{group_name}_cord", (px, py - 1.5, pz), (1.0, 3.0, 1.0), "shimenawa")
    m.cube(f"{group_name}_board", (px, py - 3.0 - sy * 0.5, pz), (sx, sy, sz), "sign_wood")
    m.pop_group()
    if tracks is not None:
        tracks[group_name] = make_sway_track(NS, group_name, length, amp_x=4.5, amp_z=2.5, phase_flip=phase_flip)


def make_water_ring_track(tag: str, length: float, bob: float = 0.5, spin_deg: float = 360.0) -> list[dict]:
    return [
        kf(NS, "position", 0.0, 0.0, 0.0, 0.0, f"{tag}/p0", "catmullrom"),
        kf(NS, "position", length * 0.5, 0.0, bob, 0.0, f"{tag}/p1", "catmullrom"),
        kf(NS, "position", length, 0.0, 0.0, 0.0, f"{tag}/p2", "catmullrom"),
        kf(NS, "rotation", 0.0, 0.0, 0.0, 0.0, f"{tag}/r0", "linear"),
        kf(NS, "rotation", length, 0.0, spin_deg, 0.0, f"{tag}/r1", "linear"),
    ]


# ---------------------------------------------------------------------------
# Tier 1: 野泉石汤 (Wild Spirit Spring) ~ 6.8 x 6.8 x 3.8 blocks
# ---------------------------------------------------------------------------
def build_tier_1():
    m = ModelBuilder(f"{PREFIX}_tier_1", NS, UV_MAP)
    tracks: dict[str, list[dict]] = {}
    length = 6.0

    m.push_group("static_body")
    add_inner_bath_pool(m, pool_r=44.0, rim_h=10.5, ornate=False)
    add_core_spring_plinth(m, style="simple")

    # Asymmetric mossy rock cluster at back-left (-X, -Z)
    add_rock_cluster(
        m,
        "t1_rocks",
        [
            (-32.0, 2.0, -40.0, 34.0, 15.0, 4.0, 3.0, 3),
            (-16.0, 2.0, -46.0, 24.0, 12.0, -3.0, 4.0, 7),
            (-44.0, 2.0, -24.0, 20.0, 11.0, 3.0, 2.0, 11),
            (36.0,  2.0, -36.0, 18.0, 10.0, -2.0, 3.0, 15),
        ],
    )
    # Bamboo water spout feeding the pool from back-left rocks
    add_bamboo_spout(m, "t1_spout", (-30.0, 28.0, -42.0), (-16.0, 18.0, -26.0), drop_y=9.5, radius=1.9)

    # Low stone lantern at front-right
    add_stone_lantern(m, "t1_lantern", (42.0, 2.0, 24.0), scale=0.95)

    # Wooden plaque stand at back-right (+X, -Z)
    m.cube("t1_sign_post", (38.0, 20.0, -18.0), (3.2, 40.0, 3.2), "wood_dark")
    m.cube("t1_sign_arm", (31.0, 37.5, -18.0), (16.0, 2.6, 2.6), "wood_dark")
    m.cube("t1_sign_cap", (33.0, 41.0, -18.0), (18.0, 2.0, 8.0), "roof_tile", rotation=(0.0, 0.0, 12.0))

    # Small hinoki bath bucket + ladle prop on rim (+X)
    m.profile_mesh(
        "t1_bucket",
        (46.0, 10.5, 2.0),
        sides=8,
        rings=[(0.0, 4.4), (5.5, 5.2)],
        materials=["wood_hinoki"],
        caps=("wood_dark", "water_pool"),
    )
    m.pop_group()

    # Visual-only pool water
    m.push_group("visual_water")
    add_visual_pool_water(m, pool_r=43.5, water_y=9.2)
    m.pop_group()

    # Animated idle decorations
    m.push_group("anim_water_ring_inner", origin=(0.0, 10.4, 0.0))
    add_ring_mesh(m, "t1_ripple_ring", (0.0, 10.4, 0.0), 17.0, 23.0, 0.8, 12, "water_foam", "water_pool")
    m.pop_group()
    tracks["anim_water_ring_inner"] = make_water_ring_track("t1_ripple", length, bob=0.35, spin_deg=360.0)

    add_hanging_sign_group(
        m,
        "anim_sway_sign",
        pivot=(26.0, 36.5, -18.0),
        size=(8.5, 11.0, 1.4),
        rotation_y=-18.0,
        tracks=tracks,
        length=length,
    )

    anims = [{"name": "idle", "length": length, "tracks": tracks}]
    return m, [], anims


# ---------------------------------------------------------------------------
# Tier 2: 竹篱汤亭 (Bamboo-Fenced Bath Pavilion) ~ 9.6 x 9.6 x 5.8 blocks
# ---------------------------------------------------------------------------
def build_tier_2():
    m = ModelBuilder(f"{PREFIX}_tier_2", NS, UV_MAP)
    tracks: dict[str, list[dict]] = {}
    length = 6.0

    m.push_group("static_body")
    add_inner_bath_pool(m, pool_r=45.0, rim_h=11.0, ornate=False)
    add_core_spring_plinth(m, style="simple")

    # Outer hinoki deck terrace wrapping the back & sides (leaving r<=48 pool open)
    m.cube("t2_deck_back", (0.0, 3.0, -58.0), (118.0, 6.0, 28.0), "wood_dark", top_mat="wood_hinoki")
    m.cube("t2_deck_left", (-58.0, 3.0, -4.0), (24.0, 6.0, 96.0), "wood_dark", top_mat="wood_hinoki")
    m.cube("t2_deck_right", (58.0, 3.0, -8.0), (22.0, 6.0, 88.0), "wood_dark", top_mat="wood_hinoki")

    # Bamboo privacy fence panels with dark-timber top rails (asymmetric openings on +Z & -X)
    for x in (-42, -14, 14, 42):
        m.cube(f"t2_fence_back_{x}", (x, 19.0, -70.0), (28.0, 26.0, 2.6), "bamboo")
        m.cube(f"t2_fpost_back_{x}", (x - 14, 21.0, -70.0), (3.0, 30.0, 3.0), "wood_dark")
    m.cube("t2_fpost_back_end", (56.0, 21.0, -70.0), (3.0, 30.0, 3.0), "wood_dark")
    m.cube("t2_frail_back", (0.0, 33.0, -70.0), (116.0, 2.8, 3.8), "wood_dark")
    for z in (-50, -24, 18):
        m.cube(f"t2_fence_left_{z}", (-68.0, 18.0, z), (2.6, 24.0, 26.0), "bamboo")
        m.cube(f"t2_fpost_left_{z}", (-68.0, 20.0, z - 12), (3.0, 28.0, 3.0), "wood_dark")
    m.cube("t2_frail_left_b", (-68.0, 31.0, -37.0), (3.8, 2.8, 54.0), "wood_dark")
    m.cube("t2_frail_left_f", (-68.0, 31.0, 18.0), (3.8, 2.8, 28.0), "wood_dark")
    for z in (-46, -18, 10):
        m.cube(f"t2_fence_right_{z}", (67.0, 18.0, z), (2.6, 24.0, 28.0), "bamboo")
        m.cube(f"t2_fpost_right_{z}", (67.0, 20.0, z - 14), (3.0, 28.0, 3.0), "wood_dark")
    m.cube("t2_frail_right", (67.0, 31.0, -18.0), (3.8, 2.8, 86.0), "wood_dark")

    # Offset timber pavilion shelter at back (-Z, slightly shifted +X for asymmetry)
    pav_x, pav_z = 8.0, -56.0
    for px, pz in [(-34, -10), (34, -10), (-34, 10), (34, 10)]:
        m.cube(f"t2_post_{px}_{pz}", (pav_x + px, 35.0, pav_z + pz), (4.6, 58.0, 4.6), "wood_dark")
    m.cube("t2_beam_f", (pav_x, 62.0, pav_z + 10.0), (74.0, 4.2, 4.2), "wood_dark")
    m.cube("t2_beam_b", (pav_x, 62.0, pav_z - 10.0), (74.0, 4.2, 4.2), "wood_dark")
    add_curved_roof(
        m,
        "t2_pav_roof",
        (pav_x, 64.0, pav_z),
        width_x=76.0,
        depth_z=32.0,
        height=24.0,
        eave_flare=11.0,
        eave_lift=4.0,
        tile_mat="roof_tile",
        trim_mat="roof_copper",
    )

    # Double-tier mossy rock cascade & bamboo spout on left (-X, -Z)
    add_rock_cluster(
        m,
        "t2_rocks",
        [
            (-52.0, 5.0, -48.0, 46.0, 17.0, 5.0, 4.0, 5),
            (-42.0, 5.0, -58.0, 36.0, 15.0, 3.0, 5.0, 9),
            (-58.0, 5.0, -28.0, 28.0, 13.0, 4.0, 2.0, 13),
            (-36.0, 3.0, -40.0, 20.0, 11.0, 2.0, 3.0, 19),
        ],
    )
    add_bamboo_spout(m, "t2_spout_hi", (-52.0, 42.0, -46.0), (-38.0, 31.0, -34.0), drop_y=21.0, radius=2.0)
    add_bamboo_spout(m, "t2_spout_lo", (-38.0, 22.0, -34.0), (-22.0, 15.0, -24.0), drop_y=9.5, radius=2.1)

    # Entrance wooden torii-style low gate frame on +Z
    for sx in (-24.0, 24.0):
        m.cube(f"t2_gate_post_{int(sx)}", (sx, 24.0, 56.0), (4.2, 48.0, 4.2), "wood_dark")
    m.cube("t2_gate_lintel", (0.0, 46.0, 56.0), (58.0, 4.2, 4.6), "wood_dark", top_mat="roof_copper")
    m.cube("t2_gate_cap", (0.0, 50.0, 56.0), (62.0, 2.6, 8.0), "roof_tile")

    # Two asymmetric stone lanterns
    add_stone_lantern(m, "t2_lantern_r", (54.0, 6.0, 34.0), scale=1.05)
    add_stone_lantern(m, "t2_lantern_l", (-52.0, 6.0, 40.0), scale=0.92)
    m.pop_group()

    m.push_group("visual_water")
    add_visual_pool_water(m, pool_r=44.5, water_y=9.4)
    m.pop_group()

    # Animated elements
    m.push_group("anim_water_ring_inner", origin=(0.0, 10.6, 0.0))
    add_ring_mesh(m, "t2_ripple_in", (0.0, 10.6, 0.0), 16.0, 22.5, 0.8, 12, "water_foam", "water_pool")
    m.pop_group()
    tracks["anim_water_ring_inner"] = make_water_ring_track("t2_rin", length, bob=0.4, spin_deg=360.0)

    add_hanging_noren_group(m, "anim_sway_noren", (0.0, 44.0, 56.0), width=40.0, height=13.0, tracks=tracks, length=length)
    add_hanging_lantern_group(m, "anim_sway_lantern_l", (pav_x - 28.0, 60.0, pav_z + 11.0), 0.95, tracks, length, False)
    add_hanging_lantern_group(m, "anim_sway_lantern_r", (pav_x + 28.0, 60.0, pav_z + 11.0), 0.95, tracks, length, True)
    add_hanging_sign_group(m, "anim_sway_sign", (pav_x, 60.0, pav_z + 11.0), (10.0, 12.0, 1.5), 0.0, tracks, length, True)

    anims = [{"name": "idle", "length": length, "tracks": tracks}]
    return m, [], anims


# ---------------------------------------------------------------------------
# Tier 3: 溪廊温泉馆 (Stream-Veranda Onsen Pavilion) ~ 12.6 x 12.6 x 8.2 blocks
# ---------------------------------------------------------------------------
def build_tier_3():
    m = ModelBuilder(f"{PREFIX}_tier_3", NS, UV_MAP)
    tracks: dict[str, list[dict]] = {}
    length = 6.0

    m.push_group("static_body")
    add_inner_bath_pool(m, pool_r=46.0, rim_h=11.0, ornate=True)
    add_core_spring_plinth(m, style="ornate")

    # Outer shallow mirror-water moat border on front-east, L-shaped elevated hinoki veranda on north & west
    # North veranda (back)
    m.cube("t3_veranda_n", (-8.0, 6.0, -72.0), (154.0, 12.0, 38.0), "stone_dark", top_mat="wood_hinoki")
    # West veranda (left)
    m.cube("t3_veranda_w", (-72.0, 6.0, -2.0), (38.0, 12.0, 128.0), "stone_dark", top_mat="wood_hinoki")
    # Southeast viewing deck projecting asymmetrically
    m.cube("t3_deck_se", (64.0, 4.5, 42.0), (42.0, 9.0, 46.0), "stone_dark", top_mat="wood_hinoki")
    # Steps connecting west veranda down to inner pool edge
    m.sloped_ramp_mesh("t3_step_w", (-50.0, 2.0, 0.0), 22.0, 12.0, 2.0, 10.0, "+X", "wood_hinoki", "stone_dark")

    # Main bathhouse hall on north veranda (-Z)
    hall_x, hall_z = -4.0, -74.0
    for px in (-56, -20, 20, 56):
        for pz in (-15, 15):
            m.cube(f"t3_hall_col_{px}_{pz}", (hall_x + px, 42.0, hall_z + pz), (5.2, 60.0, 5.2), "wood_dark")
    # Back lattice wall
    m.cube("t3_hall_wall_b", (hall_x, 40.0, hall_z - 15.0), (112.0, 52.0, 3.0), "wood_dark", top_mat="wood_hinoki")
    m.cube("t3_hall_window_glow", (hall_x, 42.0, hall_z - 13.0), (88.0, 24.0, 1.2), "lantern_glow")
    m.cube("t3_hall_beam", (hall_x, 70.0, hall_z + 15.0), (120.0, 5.0, 5.0), "wood_dark")
    add_curved_roof(
        m,
        "t3_hall_roof",
        (hall_x, 73.0, hall_z),
        width_x=122.0,
        depth_z=44.0,
        height=36.0,
        eave_flare=14.0,
        eave_lift=5.5,
        tile_mat="roof_tile",
        trim_mat="roof_copper",
        gold_ornament=True,
    )

    # West covered gallery wing (-X)
    wing_x, wing_z = -74.0, 8.0
    for pz in (-36, 0, 36):
        for px in (-14, 14):
            m.cube(f"t3_wing_col_{px}_{pz}", (wing_x + px, 38.0, wing_z + pz), (4.6, 52.0, 4.6), "wood_dark")
    add_curved_roof(
        m,
        "t3_wing_roof",
        (wing_x, 64.0, wing_z),
        width_x=86.0,
        depth_z=34.0,
        height=24.0,
        eave_flare=10.0,
        eave_lift=4.0,
        tile_mat="roof_tile",
        trim_mat="roof_copper",
        rotation=(0.0, 90.0, 0.0),
    )

    # East rockery waterfall & stepped spring channel (+X, -Z)
    add_rock_cluster(
        m,
        "t3_rocks_east",
        [
            (66.0, 2.0, -34.0, 62.0, 20.0, -6.0, 4.0, 4),
            (76.0, 2.0, -10.0, 48.0, 18.0, -5.0, 2.0, 8),
            (58.0, 2.0, -50.0, 42.0, 16.0, -4.0, 5.0, 12),
            (64.0, 2.0, 8.0,   30.0, 14.0, -4.0, -2.0, 16),
        ],
    )
    add_bamboo_spout(m, "t3_spout_1", (64.0, 48.0, -28.0), (48.0, 34.0, -16.0), drop_y=22.0, radius=2.2)
    add_bamboo_spout(m, "t3_spout_2", (50.0, 24.0, -16.0), (34.0, 16.0, -8.0), drop_y=9.5, radius=2.3)

    # South entrance gatehouse (+Z)
    for sx in (-28.0, 28.0):
        m.cube(f"t3_gate_col_{int(sx)}", (sx, 30.0, 74.0), (5.0, 60.0, 5.0), "wood_dark")
    m.cube("t3_gate_beam", (0.0, 56.0, 74.0), (66.0, 5.0, 5.0), "wood_dark")
    # Shimenawa rope beam
    m.bezier_tube_mesh(
        "t3_shimenawa",
        (-24.0, 52.0, 76.5),
        (0.0, 48.0, 77.5),
        (24.0, 52.0, 76.5),
        radius_start=1.6,
        radius_mid=2.8,
        radius_end=1.6,
        segments=8,
        sides=6,
        mat="shimenawa",
        jitter_amp=0.05,
        cap_ends=True,
    )
    add_curved_roof(
        m,
        "t3_gate_roof",
        (0.0, 60.0, 74.0),
        width_x=68.0,
        depth_z=24.0,
        height=20.0,
        eave_flare=10.0,
        eave_lift=4.0,
        tile_mat="roof_tile",
        trim_mat="roof_copper",
    )

    # Stone lanterns
    add_stone_lantern(m, "t3_lan_se", (74.0, 9.0, 54.0), 1.1)
    add_stone_lantern(m, "t3_lan_sw", (-52.0, 12.0, 58.0), 1.05)
    add_stone_lantern(m, "t3_lan_ne", (52.0, 12.0, -58.0), 1.0)
    m.pop_group()

    m.push_group("visual_water")
    add_visual_pool_water(m, pool_r=45.5, water_y=9.5)
    m.pop_group()

    # Animated idle decorations
    m.push_group("anim_water_ring_inner", origin=(0.0, 10.6, 0.0))
    add_ring_mesh(m, "t3_ripple_in", (0.0, 10.6, 0.0), 16.0, 21.5, 0.8, 12, "water_foam", "water_pool")
    m.pop_group()
    tracks["anim_water_ring_inner"] = make_water_ring_track("t3_rin", length, bob=0.4, spin_deg=360.0)

    m.push_group("anim_water_ring_outer", origin=(0.0, 10.4, 0.0))
    add_ring_mesh(m, "t3_ripple_out", (0.0, 10.4, 0.0), 32.0, 36.5, 0.7, 16, "spirit_glow", "water_pool")
    m.pop_group()
    tracks["anim_water_ring_outer"] = make_water_ring_track("t3_rout", length, bob=-0.35, spin_deg=-360.0)

    add_hanging_noren_group(m, "anim_sway_noren", (0.0, 53.0, 74.0), width=46.0, height=15.0, tracks=tracks, length=length)
    add_hanging_lantern_group(m, "anim_sway_lan_hl", (hall_x - 42.0, 68.0, hall_z + 18.0), 1.05, tracks, length, False)
    add_hanging_lantern_group(m, "anim_sway_lan_hr", (hall_x + 42.0, 68.0, hall_z + 18.0), 1.05, tracks, length, True)
    add_hanging_lantern_group(m, "anim_sway_lan_w", (wing_x + 17.0, 60.0, wing_z + 14.0), 1.0, tracks, length, False)
    add_hanging_sign_group(m, "anim_sway_sign", (hall_x, 68.0, hall_z + 18.0), (11.0, 13.0, 1.5), 0.0, tracks, length, True)

    anims = [{"name": "idle", "length": length, "tracks": tracks}]
    return m, [], anims


# ---------------------------------------------------------------------------
# Tier 4: 重檐灵汤殿 (Double-Eaved Spirit Bathhouse) ~ 15.2 x 15.2 x 11.4 blocks
# ---------------------------------------------------------------------------
def build_tier_4():
    m = ModelBuilder(f"{PREFIX}_tier_4", NS, UV_MAP)
    tracks: dict[str, list[dict]] = {}
    length = 8.0

    m.push_group("static_body")
    add_inner_bath_pool(m, pool_r=47.0, rim_h=11.0, ornate=True)
    add_core_spring_plinth(m, style="ornate")

    # Outer shallow mirror basin base (r=48..96) & stone retaining curb
    m.profile_mesh(
        "t4_outer_basin_floor",
        (0.0, 0.0, 0.0),
        sides=12,
        rings=[(0.0, 102.0), (2.2, 100.0)],
        materials=["stone_dark"],
        caps=("stone_dark", "stone_dark"),
    )
    add_segmented_outer_curb(m, "t4_outer_curb", radius=99.5, height=11.0, segs=16, gap_deg=18.0)

    # Front arched wooden bridge crossing outer mirror basin into inner pool (+Z)
    add_arched_bridge(m, "t4_bridge", center_z=76.0, width=30.0, length=46.0, base_y=5.0, arch_h=7.5)

    # Grand back platform (-Z) supporting double-eaved main bathhouse
    m.cube("t4_main_deck", (0.0, 7.0, -86.0), (168.0, 14.0, 48.0), "stone_dark", top_mat="wood_hinoki")

    # Lower story of double-eaved hall
    hx, hz = 0.0, -86.0
    for px in (-64, -22, 22, 64):
        for pz in (-18, 18):
            m.cube(f"t4_lo_col_{px}_{pz}", (hx + px, 46.0, hz + pz), (5.8, 64.0, 5.8), "wood_dark", top_mat="gold_trim")
    m.cube("t4_lo_wall", (hx, 44.0, hz - 18.0), (128.0, 56.0, 3.6), "wood_dark")
    m.cube("t4_lo_glow", (hx, 44.0, hz - 15.8), (104.0, 28.0, 1.4), "lantern_glow")
    add_curved_roof(
        m,
        "t4_roof_lower",
        (hx, 78.0, hz),
        width_x=140.0,
        depth_z=50.0,
        height=24.0,
        eave_flare=15.0,
        eave_lift=5.5,
        tile_mat="roof_tile",
        trim_mat="roof_copper",
    )

    # Upper story of double-eaved hall
    for px in (-40, 0, 40):
        for pz in (-12, 12):
            if px == 0 and pz == 12:
                continue
            m.cube(f"t4_hi_col_{px}_{pz}", (hx + px, 114.0, hz + pz), (4.8, 40.0, 4.8), "wood_dark")
    m.cube("t4_hi_core", (hx, 114.0, hz - 2.0), (74.0, 34.0, 18.0), "wood_dark")
    m.cube("t4_hi_glow", (hx, 115.0, hz + 7.5), (56.0, 18.0, 1.2), "lantern_glow")
    add_curved_roof(
        m,
        "t4_roof_upper",
        (hx, 134.0, hz),
        width_x=96.0,
        depth_z=36.0,
        height=38.0,
        eave_flare=15.0,
        eave_lift=6.5,
        tile_mat="roof_tile",
        trim_mat="roof_copper",
        gold_ornament=True,
    )

    # Asymmetric right octagonal moon-viewing bath gazebo (+X, slightly +Z)
    gx, gz = 84.0, 14.0
    m.profile_mesh(
        "t4_gazebo_deck",
        (gx, 0.0, gz),
        sides=8,
        rings=[(0.0, 28.0), (11.0, 27.0)],
        materials=["stone_dark"],
        caps=("stone_dark", "wood_hinoki"),
    )
    for i in range(6):
        a = i * math.tau / 6.0
        m.cube(
            f"t4_gaz_col_{i}",
            (gx + math.sin(a) * 21.0, 38.0, gz + math.cos(a) * 21.0),
            (4.0, 54.0, 4.0),
            "wood_dark",
        )
    # Conical curved octagonal roof
    m.profile_mesh(
        "t4_gaz_roof",
        (gx, 64.0, gz),
        sides=8,
        rings=[(0.0, 35.0), (5.0, 26.0), (15.0, 15.0), (26.0, 5.0), (32.0, 1.2)],
        materials=["roof_copper", "roof_tile", "roof_tile", "gold_trim"],
        caps=("wood_dark", "gold_trim"),
    )
    # Walkway connecting gazebo to inner pool rim
    m.cube("t4_gaz_walk", (57.0, 6.0, 12.0), (24.0, 8.0, 18.0), "stone_dark", top_mat="wood_hinoki")

    # Asymmetric left 3-tier waterfall mountain & stone aqueduct (-X)
    add_rock_cluster(
        m,
        "t4_rocks_west",
        [
            (-86.0, 2.0, -34.0, 92.0, 26.0, 8.0, 4.0, 2),
            (-94.0, 2.0, 2.0,   72.0, 22.0, 6.0, -3.0, 6),
            (-76.0, 2.0, -58.0, 64.0, 20.0, 5.0, 5.0, 10),
            (-80.0, 2.0, 30.0,  46.0, 18.0, 5.0, -4.0, 14),
            (-64.0, 2.0, -14.0, 34.0, 15.0, 4.0, 2.0, 18),
        ],
    )
    add_bamboo_spout(m, "t4_spout_hi", (-82.0, 74.0, -28.0), (-62.0, 54.0, -16.0), drop_y=36.0, radius=2.4)
    add_bamboo_spout(m, "t4_spout_mid", (-64.0, 38.0, -16.0), (-46.0, 26.0, -8.0), drop_y=15.0, radius=2.5)
    add_bamboo_spout(m, "t4_spout_lo", (-48.0, 18.0, -8.0), (-30.0, 13.0, -4.0), drop_y=9.5, radius=2.4)

    # Front gate pillars framing the bridge (+Z)
    for sx in (-26.0, 26.0):
        m.cube(f"t4_fpost_{int(sx)}", (sx, 32.0, 100.0), (5.4, 64.0, 5.4), "wood_dark", top_mat="gold_trim")
    m.cube("t4_fbeam", (0.0, 60.0, 100.0), (68.0, 5.2, 5.2), "wood_dark")
    add_curved_roof(
        m,
        "t4_fgate_roof",
        (0.0, 65.0, 100.0),
        width_x=72.0,
        depth_z=24.0,
        height=22.0,
        eave_flare=11.0,
        eave_lift=4.5,
        tile_mat="roof_tile",
        trim_mat="roof_copper",
        gold_ornament=True,
    )

    # Lanterns around outer court
    add_stone_lantern(m, "t4_lan_fl", (-46.0, 11.0, 88.0), 1.15)
    add_stone_lantern(m, "t4_lan_fr", (46.0, 11.0, 88.0), 1.15)
    add_stone_lantern(m, "t4_lan_br", (72.0, 14.0, -56.0), 1.1)
    m.pop_group()

    # Visual-only water (inner pool + outer mirror court)
    m.push_group("visual_water")
    add_visual_pool_water(m, pool_r=46.5, water_y=9.5)
    add_ring_mesh(m, "visual_outer_mirror_water", (0.0, 6.2, 0.0), 49.0, 96.0, 1.0, 12, "water_pool", "water_pool")
    m.pop_group()

    # Animated elements
    m.push_group("anim_water_ring_inner", origin=(0.0, 10.6, 0.0))
    add_ring_mesh(m, "t4_ripple_in", (0.0, 10.6, 0.0), 16.0, 21.5, 0.8, 12, "water_foam", "water_pool")
    m.pop_group()
    tracks["anim_water_ring_inner"] = make_water_ring_track("t4_rin", length, bob=0.4, spin_deg=360.0)

    # High overhead spirit-water halo (Y = 92u = 5.75 blocks high, completely clear of player headroom!)
    m.push_group("anim_sky_ring", origin=(0.0, 92.0, 0.0))
    add_ring_mesh(m, "t4_sky_halo", (0.0, 92.0, 0.0), 34.0, 39.5, 2.2, 16, "spirit_glow", "water_foam")
    m.pop_group()
    tracks["anim_sky_ring"] = make_float_spin_track(NS, "t4_sky", length, bob=2.2, spin_deg=-360.0, tilt_x=6.0, tilt_z=4.0)

    add_hanging_noren_group(m, "anim_sway_noren", (0.0, 57.0, 100.0), width=46.0, height=16.0, tracks=tracks, length=length)
    add_hanging_lantern_group(m, "anim_sway_lan_hl", (hx - 54.0, 74.0, hz + 22.0), 1.15, tracks, length, False)
    add_hanging_lantern_group(m, "anim_sway_lan_hr", (hx + 54.0, 74.0, hz + 22.0), 1.15, tracks, length, True)
    add_hanging_lantern_group(m, "anim_sway_lan_gz", (gx - 18.0, 62.0, gz + 12.0), 1.05, tracks, length, False)
    add_hanging_sign_group(m, "anim_sway_sign", (hx, 74.0, hz + 22.0), (12.0, 14.0, 1.6), 0.0, tracks, length, True)

    anims = [{"name": "idle", "length": length, "tracks": tracks}]
    return m, [], anims


# ---------------------------------------------------------------------------
# Tier 5: 秘境天泉御汤宫 (Celestial Spirit Spring Sanctuary) ~ 18.8 x 18.8 x 15.2 blocks
# ---------------------------------------------------------------------------
def build_tier_5():
    m = ModelBuilder(f"{PREFIX}_tier_5", NS, UV_MAP)
    tracks: dict[str, list[dict]] = {}
    length = 8.0

    m.push_group("static_body")
    add_inner_bath_pool(m, pool_r=48.0, rim_h=11.5, ornate=True)
    add_core_spring_plinth(m, style="ornate")

    # Grand outer mirror-water sanctuary terrace (r=48..126)
    m.profile_mesh(
        "t5_outer_basin_floor",
        (0.0, 0.0, 0.0),
        sides=16,
        rings=[(0.0, 132.0), (2.4, 130.0)],
        materials=["stone_dark"],
        caps=("stone_dark", "stone_dark"),
    )
    add_segmented_outer_curb(m, "t5_outer_curb", radius=128.5, height=12.0, segs=18, gap_deg=16.0)

    # Front grand arched bridge (+Z) across mirror water
    add_arched_bridge(m, "t5_bridge_front", center_z=86.0, width=34.0, length=66.0, base_y=5.5, arch_h=10.5)

    # Grand imperial gatehouse (+Z entrance)
    for sx in (-34.0, -18.0, 18.0, 34.0):
        m.cube(f"t5_gate_col_{int(sx)}", (sx, 38.0, 122.0), (5.6, 76.0, 5.6), "wood_dark", top_mat="gold_trim")
    m.cube("t5_gate_beam", (0.0, 72.0, 122.0), (84.0, 6.0, 6.0), "wood_dark")
    m.bezier_tube_mesh(
        "t5_gate_shimenawa",
        (-28.0, 66.0, 125.5),
        (0.0, 60.0, 127.0),
        (28.0, 66.0, 125.5),
        radius_start=2.0,
        radius_mid=3.6,
        radius_end=2.0,
        segments=8,
        sides=6,
        mat="shimenawa",
        jitter_amp=0.05,
        cap_ends=True,
    )
    add_curved_roof(
        m,
        "t5_gate_roof",
        (0.0, 78.0, 122.0),
        width_x=90.0,
        depth_z=28.0,
        height=28.0,
        eave_flare=14.0,
        eave_lift=5.5,
        tile_mat="roof_tile",
        trim_mat="roof_copper",
        gold_ornament=True,
    )

    # Three-tiered grand sanctuary palace at back (-Z)
    px, pz = 0.0, -108.0
    m.cube("t5_palace_plinth", (px, 9.0, pz), (206.0, 18.0, 56.0), "stone_dark", top_mat="wood_hinoki")
    # Flanking curved gallery arms embracing the pool
    for side, sx, rot_y in (("L", -100.0, 28.0), ("R", 100.0, -28.0)):
        m.cube(f"t5_wing_deck_{side}", (sx, 8.0, -68.0), (52.0, 16.0, 28.0), "stone_dark", top_mat="wood_hinoki", rotation=(0.0, rot_y, 0.0))
        m.cube(f"t5_wing_col_{side}1", (sx - 12.0, 42.0, -64.0), (4.6, 56.0, 4.6), "wood_dark")
        m.cube(f"t5_wing_col_{side}2", (sx + 12.0, 42.0, -72.0), (4.6, 56.0, 4.6), "wood_dark")
        add_curved_roof(
            m,
            f"t5_wing_roof_{side}",
            (sx, 70.0, -68.0),
            width_x=58.0,
            depth_z=30.0,
            height=22.0,
            eave_flare=10.0,
            eave_lift=4.0,
            tile_mat="roof_tile",
            trim_mat="roof_copper",
            rotation=(0.0, rot_y, 0.0),
        )

    # Palace Story 1
    for cx in (-76, -30, 30, 76):
        for cz in (-20, 20):
            m.cube(f"t5_s1_col_{cx}_{cz}", (px + cx, 50.0, pz + cz), (6.4, 68.0, 6.4), "wood_dark", top_mat="gold_trim")
    m.cube("t5_s1_wall", (px, 50.0, pz - 18.0), (156.0, 62.0, 4.0), "wood_dark")
    m.cube("t5_s1_glow", (px, 50.0, pz - 15.5), (128.0, 30.0, 1.5), "lantern_glow")
    add_curved_roof(
        m,
        "t5_roof_s1",
        (px, 84.0, pz),
        width_x=172.0,
        depth_z=56.0,
        height=26.0,
        eave_flare=17.0,
        eave_lift=6.0,
        tile_mat="roof_tile",
        trim_mat="roof_copper",
    )

    # Palace Story 2
    for cx in (-50, 0, 50):
        for cz in (-14, 14):
            if cx == 0 and cz == 14:
                continue
            m.cube(f"t5_s2_col_{cx}_{cz}", (px + cx, 124.0, pz + cz), (5.4, 46.0, 5.4), "wood_dark")
    m.cube("t5_s2_core", (px, 124.0, pz - 2.0), (96.0, 40.0, 22.0), "wood_dark")
    m.cube("t5_s2_glow", (px, 125.0, pz + 9.5), (76.0, 20.0, 1.4), "lantern_glow")
    add_curved_roof(
        m,
        "t5_roof_s2",
        (px, 148.0, pz),
        width_x=124.0,
        depth_z=42.0,
        height=26.0,
        eave_flare=16.0,
        eave_lift=6.5,
        tile_mat="roof_tile",
        trim_mat="roof_copper",
    )

    # Palace Story 3 (Celestial Pavilion crown)
    m.cube("t5_s3_core", (px, 184.0, pz), (56.0, 30.0, 22.0), "wood_dark")
    m.cube("t5_s3_glow", (px, 185.0, pz + 11.4), (42.0, 16.0, 1.2), "lantern_glow")
    add_curved_roof(
        m,
        "t5_roof_s3",
        (px, 200.0, pz),
        width_x=78.0,
        depth_z=34.0,
        height=38.0,
        eave_flare=15.0,
        eave_lift=7.5,
        tile_mat="roof_tile",
        trim_mat="roof_copper",
        gold_ornament=True,
    )
    # Central gilded lotus spire atop palace
    m.profile_mesh(
        "t5_palace_spire",
        (px, 240.0, pz),
        sides=8,
        rings=[(0.0, 5.5), (4.0, 3.2), (10.0, 4.2), (16.0, 1.4), (22.0, 0.3)],
        materials=["gold_trim", "roof_copper", "gold_trim", "gold_trim"],
        caps=("gold_trim", "gold_trim"),
    )

    # Left (-X) dramatic soaring spirit-spring crag & elevated aqueduct cascade
    add_rock_cluster(
        m,
        "t5_crags_west",
        [
            (-114.0, 2.0, -18.0, 146.0, 32.0, 14.0, 4.0, 1),
            (-122.0, 2.0, 24.0,  112.0, 26.0, 10.0, -6.0, 5),
            (-100.0, 2.0, 56.0,  76.0,  22.0, 8.0, -8.0, 9),
            (-96.0,  2.0, -48.0, 88.0,  24.0, 8.0, 6.0, 13),
            (-82.0,  2.0, 8.0,   52.0,  18.0, 6.0, 2.0, 17),
        ],
    )
    # Arched stone aqueduct channel bringing celestial water from crag into inner pool
    m.bezier_tube_mesh(
        "t5_aqueduct_arch",
        (-104.0, 92.0, -8.0),
        (-74.0, 74.0, -4.0),
        (-44.0, 38.0, -2.0),
        radius_start=4.8,
        radius_mid=4.2,
        radius_end=3.6,
        segments=8,
        sides=6,
        mat="stone_light",
        accent_mat="stone_moss",
        jitter_amp=0.04,
        cap_ends=True,
    )
    add_bamboo_spout(m, "t5_spout_hi", (-102.0, 96.0, -8.0), (-74.0, 76.0, -4.0), drop_y=52.0, radius=2.6)
    add_bamboo_spout(m, "t5_spout_mid", (-74.0, 54.0, -4.0), (-50.0, 34.0, -2.0), drop_y=18.0, radius=2.7)
    add_bamboo_spout(m, "t5_spout_lo", (-52.0, 22.0, -2.0), (-30.0, 14.0, 0.0), drop_y=9.5, radius=2.6)

    # Right (+X) cantilevered hexagonal two-tier viewing water-pavilion + zigzag boardwalk
    vx, vz = 104.0, 24.0
    m.profile_mesh(
        "t5_water_pav_base",
        (vx, 0.0, vz),
        sides=6,
        rings=[(0.0, 34.0), (12.0, 32.0)],
        materials=["stone_dark"],
        caps=("stone_dark", "wood_hinoki"),
    )
    for i in range(6):
        a = i * math.tau / 6.0
        m.cube(
            f"t5_wpav_col_{i}",
            (vx + math.sin(a) * 26.0, 44.0, vz + math.cos(a) * 26.0),
            (4.6, 64.0, 4.6),
            "wood_dark",
            top_mat="gold_trim",
        )
    # Lower hex eave
    m.profile_mesh(
        "t5_wpav_roof_lo",
        (vx, 74.0, vz),
        sides=6,
        rings=[(0.0, 44.0), (6.0, 34.0), (16.0, 22.0)],
        materials=["roof_copper", "roof_tile"],
        caps=("wood_dark", "roof_tile"),
    )
    # Upper hex lantern pavilion
    m.profile_mesh(
        "t5_wpav_upper",
        (vx, 90.0, vz),
        sides=6,
        rings=[(0.0, 17.0), (20.0, 17.0)],
        materials=["lantern_glow"],
        caps=("wood_dark", "wood_dark"),
    )
    m.profile_mesh(
        "t5_wpav_roof_hi",
        (vx, 110.0, vz),
        sides=6,
        rings=[(0.0, 32.0), (5.0, 24.0), (16.0, 12.0), (26.0, 3.0), (34.0, 0.4)],
        materials=["roof_copper", "roof_tile", "roof_tile", "gold_trim"],
        caps=("wood_dark", "gold_trim"),
    )
    # Zigzag boardwalk linking right pavilion to inner pool
    m.cube("t5_boardwalk_1", (74.0, 6.5, 22.0), (32.0, 7.0, 18.0), "wood_dark", top_mat="wood_hinoki")
    m.cube("t5_boardwalk_2", (56.0, 6.5, 10.0), (22.0, 7.0, 20.0), "wood_dark", top_mat="wood_hinoki", rotation=(0.0, -25.0, 0.0))

    # Perimeter stone lanterns
    for tag, lx, ly, lz in [
        ("t5_lan_fl", -56.0, 12.0, 112.0),
        ("t5_lan_fr", 56.0, 12.0, 112.0),
        ("t5_lan_se", 98.0, 12.0, 82.0),
        ("t5_lan_sw", -72.0, 12.0, 86.0),
    ]:
        add_stone_lantern(m, tag, (lx, ly, lz), 1.2)
    m.pop_group()

    # Visual-only water (inner pool + grand outer mirror court)
    m.push_group("visual_water")
    add_visual_pool_water(m, pool_r=47.5, water_y=9.6)
    add_ring_mesh(m, "visual_outer_mirror_water", (0.0, 6.5, 0.0), 50.0, 124.0, 1.0, 16, "water_pool", "water_pool")
    m.pop_group()

    # Animated idle elements
    m.push_group("anim_water_ring_inner", origin=(0.0, 10.8, 0.0))
    add_ring_mesh(m, "t5_ripple_in", (0.0, 10.8, 0.0), 16.0, 22.0, 0.8, 12, "water_foam", "water_pool")
    m.pop_group()
    tracks["anim_water_ring_inner"] = make_water_ring_track("t5_rin", length, bob=0.4, spin_deg=360.0)

    m.push_group("anim_water_ring_outer", origin=(0.0, 10.6, 0.0))
    add_ring_mesh(m, "t5_ripple_out", (0.0, 10.6, 0.0), 33.0, 38.0, 0.8, 16, "spirit_glow", "water_pool")
    m.pop_group()
    tracks["anim_water_ring_outer"] = make_water_ring_track("t5_rout", length, bob=-0.35, spin_deg=-360.0)

    # Dual celestial spirit-water halos high above the bath (Y = 108u & 134u, totally clear!)
    m.push_group("anim_sky_ring_lo", origin=(0.0, 108.0, 0.0))
    add_ring_mesh(m, "t5_sky_halo_lo", (0.0, 108.0, 0.0), 42.0, 48.0, 2.4, 16, "spirit_glow", "water_foam")
    m.pop_group()
    tracks["anim_sky_ring_lo"] = make_float_spin_track(NS, "t5_skylo", length, bob=2.5, spin_deg=360.0, tilt_x=7.0, tilt_z=-5.0)

    m.push_group("anim_sky_ring_hi", origin=(0.0, 134.0, 0.0))
    add_ring_mesh(m, "t5_sky_halo_hi", (0.0, 134.0, 0.0), 26.0, 31.0, 2.0, 16, "gold_trim", "spirit_glow")
    m.pop_group()
    tracks["anim_sky_ring_hi"] = make_float_spin_track(NS, "t5_skyhi", length, bob=-2.2, spin_deg=-360.0, tilt_x=-8.0, tilt_z=6.0)

    # Floating celestial spirit-dew crystals around upper halo
    for i in range(4):
        a = math.radians(45 + i * 90)
        dx, dy, dz = math.sin(a) * 52.0, 118.0 + (i % 2) * 8.0, math.cos(a) * 52.0
        gname = f"anim_dew_{i}"
        m.push_group(gname, origin=(dx, dy, dz))
        m.crystal_mesh(f"t5_dew_gem_{i}", (dx, dy, dz), radius=4.2, half_h=7.5, mat="spirit_glow", sides=6)
        m.pop_group()
        tracks[gname] = make_float_spin_track(
            NS, gname, length, bob=3.0 if i % 2 == 0 else -3.0, spin_deg=360.0 if i % 2 == 0 else -360.0
        )

    add_hanging_noren_group(m, "anim_sway_noren", (0.0, 68.0, 122.0), width=54.0, height=18.0, tracks=tracks, length=length)
    add_hanging_lantern_group(m, "anim_sway_lan_pl", (px - 66.0, 80.0, pz + 24.0), 1.25, tracks, length, False)
    add_hanging_lantern_group(m, "anim_sway_lan_pr", (px + 66.0, 80.0, pz + 24.0), 1.25, tracks, length, True)
    add_hanging_lantern_group(m, "anim_sway_lan_wp", (vx - 22.0, 72.0, vz + 14.0), 1.15, tracks, length, False)
    add_hanging_sign_group(m, "anim_sway_sign", (px, 80.0, pz + 24.0), (14.0, 16.0, 1.8), 0.0, tracks, length, True)

    anims = [{"name": "idle", "length": length, "tracks": tracks}]
    return m, [], anims


# ---------------------------------------------------------------------------
# 5-tier preview sheets, bath-zone spatial map, and 1:1 lineup
# ---------------------------------------------------------------------------
def render_tier_sheet(doc: dict, atlas: np.ndarray, stats: dict, title: str, out_path: Path):
    faces = extract_scene_faces(doc, hide_preview=True)
    lo = np.array(stats["bbox_min_units"])
    hi = np.array(stats["bbox_max_units"])
    mid = (lo + hi) * 0.5
    span = float(max(hi - lo) * 1.16)

    pw, ph = 420, 420
    v_front = render_view(faces, atlas, pw, ph, mid, span, 0, 12, f"{title} | Front (+Z)", BG_RGB)
    v_side = render_view(faces, atlas, pw, ph, mid, span, 90, 12, f"{title} | Side (+X)", BG_RGB)
    v_top = render_view(faces, atlas, pw, ph, mid, span * 1.05, 0, 78, f"{title} | Top", BG_RGB)
    v_p1 = render_view(faces, atlas, pw, ph, mid, span * 1.02, 32, 22, f"{title} | 3/4 Hero (+X/+Z)", BG_RGB)
    v_p2 = render_view(faces, atlas, pw, ph, mid, span * 1.02, -38, 22, f"{title} | 3/4 Back-Left (-X/+Z)", BG_RGB)

    sheet = Image.new("RGB", (pw * 3 + 8, ph * 2 + 4), (36, 44, 56))
    sheet.paste(v_front, (0, 0))
    sheet.paste(v_side, (pw + 4, 0))
    sheet.paste(v_top, (pw * 2 + 8, 0))
    sheet.paste(v_p1, (0, ph + 4))
    sheet.paste(v_p2, (pw + 4, ph + 4))

    info = Image.new("RGB", (pw, ph), (20, 26, 36))
    d = ImageDraw.Draw(info)
    sx, sy, sz = stats["static_size_blocks"]
    cx, cy, cz = stats["clearance_blocks"]
    lines = [
        title,
        "-" * 38,
        "Business ID : gensokyou:reiyoku_circle",
        f"Static Size : {sx:.1f} x {sz:.1f} x {sy:.1f} blocks (X x Z x Y)",
        f"Clearance   : {cx} x {cz} x {cy} blocks",
        f"Quads       : {stats['total_quads']} (static {stats['static_quads']} / anim {stats['dynamic_quads']})",
        f"Elements    : {stats['mesh_elements']} meshes, {stats['cube_elements']} cubes",
        "Pedestals   : 0 (NO offering slots)",
        "Animations  : idle (seamless loop)",
        "",
        "Hard Bath-Zone Contract (all tiers):",
        "  - Core at (0,0,0), exposed & clickable",
        "  - Effective bath radius <= 3 blocks (48u)",
        "  - Player feet Y in [core Y, core Y + 2]",
        "  - Inner pool open & walkable, +Z entry",
        "  - Water surface = visual only (no solid)",
    ]
    y = 18
    for line in lines:
        d.text((14, y), line, fill=(214, 234, 248), font_size=14)
        y += 22
    sheet.paste(info, (pw * 2 + 8, ph + 4))
    sheet.save(out_path)


def render_bath_zone_map(all_stats: dict, out_path: Path):
    """5-tier top-down spatial map showing outer footprint, core (0,0), r<=3 effective bath zone, and +Z entry."""
    cw, ch = 360, 380
    sheet = Image.new("RGB", (cw * 5 + 16, ch + 54), (18, 24, 34))
    draw_all = ImageDraw.Draw(sheet)
    draw_all.text(
        (16, 14),
        "Reiyoku Circle (gensokyou:reiyoku_circle) | T1-T5 Bath-Zone & Access Map (0 Pedestals, Fixed r<=3 Bath Zone)",
        fill=(216, 238, 250),
        font_size=17,
    )

    tiers = [1, 2, 3, 4, 5]
    names = ["T1 Wild Spring", "T2 Bamboo Pavilion", "T3 Stream Onsen", "T4 Double-Eave Hall", "T5 Celestial Sanctuary"]
    for idx, (t, name) in enumerate(zip(tiers, names)):
        st = all_stats[f"tier_{t}"]
        tile = Image.new("RGB", (cw, ch), (24, 30, 42))
        d = ImageDraw.Draw(tile)
        ox, oy = cw // 2, ch // 2 + 6
        lo_x, _, lo_z = st["bbox_min_units"]
        hi_x, _, hi_z = st["bbox_max_units"]
        max_ext = max(abs(lo_x), abs(hi_x), abs(lo_z), abs(hi_z), 64.0) * 1.18
        sc = (cw * 0.44) / max_ext

        # 1-block grid
        step = 16.0 * sc
        if step >= 6:
            for g in range(-12, 13):
                gx = int(ox + g * step)
                gy = int(oy + g * step)
                if 0 <= gx < cw:
                    d.line([(gx, 32), (gx, ch)], fill=(36, 44, 58), width=1)
                if 32 <= gy < ch:
                    d.line([(0, gy), (cw, gy)], fill=(36, 44, 58), width=1)

        # Model outer XZ envelope
        d.rectangle(
            [ox + lo_x * sc, oy + lo_z * sc, ox + hi_x * sc, oy + hi_z * sc],
            outline=(140, 170, 214),
            width=2,
        )

        # Fixed r <= 3 blocks (48u) effective bath zone circle
        r3 = 48.0 * sc
        d.ellipse(
            [ox - r3, oy - r3, ox + r3, oy + r3],
            fill=(32, 92, 128),
            outline=(118, 224, 248),
            width=2,
        )

        # +Z main entry arrow
        d.line([(ox, oy + r3 * 0.7), (ox, ch - 24)], fill=(244, 206, 112), width=3)
        d.text((ox - 34, ch - 20), "+Z Entry", fill=(248, 214, 128), font_size=12)

        # Core (0, 0)
        d.ellipse([ox - 7, oy - 7, ox + 7, oy + 7], fill=(168, 240, 255), outline=(255, 255, 255), width=2)
        d.text((ox - 34, oy - 22), "Core(0,0)", fill=(240, 248, 255), font_size=11)
        d.text((ox - 36, oy + 12), "r<=3 Bath", fill=(182, 240, 255), font_size=11)

        cl = st["clearance_blocks"]
        d.text((10, 8), f"{name} [{cl[0]}x{cl[2]}x{cl[1]}b]", fill=(220, 236, 250), font_size=13)
        sheet.paste(tile, (idx * (cw + 4), 48))

    sheet.save(out_path)


def build_5tier_lineup(docs: list[dict], atlas: np.ndarray, atlas_b64: str):
    """Build 1:1 scale 5-tier lineup .bbmodel and panoramic preview PNG."""
    # Place T1..T5 side by side along X with generous spacing based on widths
    offsets = [-460.0, -295.0, -90.0, 155.0, 460.0]
    all_faces = []
    lineup_builder = ModelBuilder(f"{PREFIX}_all_tiers_lineup", NS, {})

    for idx, (doc, ox) in enumerate(zip(docs, offsets)):
        tier_num = idx + 1
        all_faces.extend(extract_scene_faces(doc, hide_preview=True, offset=(ox, 0.0, 0.0)))
        g = {
            "name": f"tier_{tier_num}",
            "origin": [ox, 0.0, 0.0],
            "rotation": [0.0, 0.0, 0.0],
            "color": idx,
            "uuid": make_uid(NS, f"lineup/tier_{tier_num}"),
            "export": True,
            "mirror_uv": False,
            "isOpen": False,
            "locked": False,
            "visibility": True,
            "autouv": 0,
            "children": [],
        }
        remap = {}
        for e in doc["elements"]:
            ne = json.loads(json.dumps(e))
            new_id = make_uid(NS, f"lineup/t{tier_num}/{e['uuid']}")
            remap[e["uuid"]] = new_id
            ne["uuid"] = new_id
            ne["origin"] = [round(ne["origin"][0] + ox, 4), ne["origin"][1], ne["origin"][2]]
            if ne["type"] == "cube":
                ne["from"] = [round(ne["from"][0] + ox, 4), ne["from"][1], ne["from"][2]]
                ne["to"] = [round(ne["to"][0] + ox, 4), ne["to"][1], ne["to"][2]]
            lineup_builder.elements.append(ne)

        def clone_nodes(nodes):
            res = []
            for n in nodes:
                if isinstance(n, dict):
                    ng = json.loads(json.dumps(n))
                    ng["uuid"] = make_uid(NS, f"lineup/t{tier_num}/g/{n['uuid']}")
                    ng["origin"] = [round(ng["origin"][0] + ox, 4), ng["origin"][1], ng["origin"][2]]
                    ng["children"] = clone_nodes(n.get("children", []))
                    res.append(ng)
                else:
                    res.append(remap[n])
            return res

        g["children"] = clone_nodes(doc["outliner"])
        lineup_builder.outliner.append(g)

    lineup_doc = make_bbmodel_doc(lineup_builder, ATLAS_FILENAME, atlas_b64, [])
    (OUT_DIR / f"{PREFIX}_all_tiers_lineup.bbmodel").write_text(
        json.dumps(lineup_doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8"
    )

    pw, ph = 360, 320
    titles = [
        "T1 Wild Spirit Spring",
        "T2 Bamboo Bath Pavilion",
        "T3 Stream Onsen Pavilion",
        "T4 Double-Eaved Bathhouse",
        "T5 Celestial Sanctuary",
    ]
    top_row = []
    for doc, title in zip(docs, titles):
        f = extract_scene_faces(doc, hide_preview=True)
        pts = np.vstack([p for p, _ in f])
        mid = (pts.min(axis=0) + pts.max(axis=0)) * 0.5
        span = float(max(pts.max(axis=0) - pts.min(axis=0)) * 1.15)
        top_row.append(render_view(f, atlas, pw, ph, mid, span, 28, 20, title, BG_RGB))

    pano_w = pw * 5 + 16
    pano_h = 500
    pano = render_view(
        all_faces,
        atlas,
        pano_w,
        pano_h,
        center=(10.0, 88.0, 0.0),
        span=460.0,
        yaw_deg=14,
        pitch_deg=16,
        label="Reiyoku Circle (gensokyou:reiyoku_circle) | T1 -> T5 1:1 Scale Lineup",
        bg_rgb=BG_RGB,
    )

    canvas = Image.new("RGB", (pano_w, ph + pano_h + 4), (36, 44, 56))
    for i, img in enumerate(top_row):
        canvas.paste(img, (i * (pw + 4), 0))
    canvas.paste(pano, (0, ph + 4))
    canvas.save(OUT_DIR / "preview_all_tiers_lineup.png")


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    atlas_img = build_atlas()
    atlas_img.save(OUT_DIR / ATLAS_FILENAME)
    buf = io.BytesIO()
    atlas_img.save(buf, format="PNG")
    atlas_b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    atlas_np = np.array(atlas_img)

    tier_specs = [
        (1, build_tier_1, "Reiyoku T1 - Wild Spirit Spring"),
        (2, build_tier_2, "Reiyoku T2 - Bamboo Bath Pavilion"),
        (3, build_tier_3, "Reiyoku T3 - Stream Onsen Pavilion"),
        (4, build_tier_4, "Reiyoku T4 - Double-Eaved Bathhouse"),
        (5, build_tier_5, "Reiyoku T5 - Celestial Sanctuary"),
    ]

    docs = []
    all_stats = {}
    for tier, fn, title in tier_specs:
        b, slots, anims = fn()
        doc = make_bbmodel_doc(b, ATLAS_FILENAME, atlas_b64, anims)
        bb_path = OUT_DIR / f"{PREFIX}_tier_{tier}.bbmodel"
        bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        st = compute_stats(doc, slots)
        st["bath_zone_radius_blocks"] = 3
        st["bath_zone_feet_y_offset"] = [0, 2]
        st["slot_order"] = []
        all_stats[f"tier_{tier}"] = st
        render_tier_sheet(doc, atlas_np, st, title, OUT_DIR / f"preview_tier_{tier}.png")
        docs.append(doc)
        print(
            f"[reiyoku] Tier {tier}: {st['static_size_blocks']} blocks | clearance {st['clearance_blocks']} | "
            f"pedestals={st['pedestal_count']} | quads={st['total_quads']} "
            f"(static {st['static_quads']} / anim {st['dynamic_quads']})"
        )

    render_bath_zone_map(all_stats, OUT_DIR / "bath_zone_map.png")
    build_5tier_lineup(docs, atlas_np, atlas_b64)
    (OUT_DIR / "stats.json").write_text(json.dumps(all_stats, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"[reiyoku] Done! All T1-T5 assets generated in {OUT_DIR}")


if __name__ == "__main__":
    main()
