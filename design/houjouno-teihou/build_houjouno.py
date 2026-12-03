"""Build script for Houjouno Teihou (丰穰神的献礼 / gensokyou:houjouno_teihou_circle)
model ritual across Tiers T0 (4 slots), T1 (8 slots), and T2 (12 slots).

Generates:
  - houjouno_atlas.png (256x256 shared procedural pixel-art atlas)
  - houjouno_tier_0.bbmodel, houjouno_tier_1.bbmodel, houjouno_tier_2.bbmodel
  - houjouno_all_tiers_lineup.bbmodel
  - preview_tier_0.png, preview_tier_1.png, preview_tier_2.png
  - preview_all_tiers_lineup.png
  - slot_map.png
  - stats.json

Does NOT author recipes or material costs (per model-ritual-design skill).
"""
from __future__ import annotations

import base64
import io
import json
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from _bbmodel_kit import (  # noqa: E402
    TEX_SIZE,
    ModelBuilder,
    build_lineup_and_preview,
    clamp_rgb,
    compute_stats,
    hash2,
    kf,
    make_bbmodel_doc,
    make_float_spin_track,
    make_slot_idle_track,
    make_sway_track,
    render_5in1_sheet,
    render_slot_map,
)

OUT_DIR = Path(__file__).resolve().parent
NS = "houjouno_teihou"
PREFIX = "houjouno"
BG_RGB = (24, 24, 28)

# ---------------------------------------------------------------------------
# 256x256 Shared Procedural Pixel Atlas (4x4 tiles, each 64x64)
# ---------------------------------------------------------------------------
TILE_NAMES = [
    ["soil_rich", "soil_side", "stone_base", "cedar_dark"],
    ["cedar_warm", "bamboo_weave", "thatch_gold", "rice_gold"],
    ["straw_rope", "shide_paper", "lacquer_red", "brass_bell"],
    ["moss_green", "core_stone", "core_ember", "seed_preview"],
]

UV_MAP: dict[str, tuple[int, int, int, int]] = {}
for _r, _row in enumerate(TILE_NAMES):
    for _c, _name in enumerate(_row):
        # Inset by 1px to avoid bleeding across atlas borders
        UV_MAP[_name] = (_c * 64 + 1, _r * 64 + 1, (_c + 1) * 64 - 1, (_r + 1) * 64 - 1)


def _paint_tile(img: np.ndarray, tile_x: int, tile_y: int, fn):
    x0, y0 = tile_x * 64, tile_y * 64
    for ly in range(64):
        for lx in range(64):
            img[y0 + ly, x0 + lx] = fn(lx, ly)


def build_atlas() -> Image.Image:
    arr = np.zeros((TEX_SIZE, TEX_SIZE, 4), dtype=np.uint8)

    # (0,0) soil_rich: dark loamy farmland with gentle furrow lines
    def soil_rich(x, y):
        n = hash2(x // 2, y // 2, 11)
        furrow = math.sin(y * math.tau / 16.0) * 10.0
        pebble = 12.0 if hash2(x, y, 17) > 0.94 else 0.0
        r = 78 + furrow + (n - 0.5) * 18 + pebble
        g = 56 + furrow * 0.7 + (n - 0.5) * 14 + pebble * 0.8
        b = 38 + furrow * 0.4 + (n - 0.5) * 10 + pebble * 0.6
        return clamp_rgb(r, g, b)

    # (1,0) soil_side: compacted earth embankment with stone flecks
    def soil_side(x, y):
        n = hash2(x // 2, y // 2, 23)
        band = -8 if (y % 16 in (0, 1)) else 0
        moss = 1.0 if y < 7 + int(hash2(x // 3, 0, 29) * 5) else 0.0
        if moss:
            return clamp_rgb(86 + n * 24, 118 + n * 26, 60 + n * 16)
        r = 104 + band + (n - 0.5) * 20
        g = 78 + band + (n - 0.5) * 16
        b = 54 + band + (n - 0.5) * 12
        return clamp_rgb(r, g, b)

    # (2,0) stone_base: warm fieldstone masonry with subtle mossy mortar
    def stone_base(x, y):
        row = y // 16
        ox = (row % 2) * 16
        bx, by = (x + ox) % 32, y % 16
        mortar = (bx == 0 or by == 0)
        n = hash2(x // 2, y // 2, 31)
        block_tint = (hash2((x + ox) // 32, row, 37) - 0.5) * 18
        if mortar:
            return clamp_rgb(76 + n * 12, 82 + n * 14, 72 + n * 10)
        r = 128 + block_tint + (n - 0.5) * 16
        g = 126 + block_tint + (n - 0.5) * 15
        b = 118 + block_tint + (n - 0.5) * 14
        return clamp_rgb(r, g, b)

    # (3,0) cedar_dark: charred dark yakisugi cedar timber
    def cedar_dark(x, y):
        grain = math.sin(x * 0.65 + hash2(x // 4, y // 8, 41) * 2.5) * 8
        seam = -16 if x % 16 == 0 else 0
        n = hash2(x, y // 2, 43)
        return clamp_rgb(68 + grain + seam + n * 10, 46 + grain * 0.7 + seam + n * 8, 34 + grain * 0.5 + seam + n * 6)

    # (0,1) cedar_warm: warm hinoki/cedar joinery planks
    def cedar_warm(x, y):
        grain = math.sin(y * 0.55 + hash2(x // 8, y // 3, 53) * 2.2) * 9
        seam = -18 if y % 16 == 0 else 0
        n = hash2(x // 2, y, 59)
        return clamp_rgb(156 + grain + seam + n * 14, 112 + grain * 0.8 + seam + n * 12, 68 + grain * 0.5 + seam + n * 9)

    # (1,1) bamboo_weave: woven winnowing tray / seed basket
    def bamboo_weave(x, y):
        u, v = (x // 4), (y // 4)
        over = (u + v) % 2 == 0
        edge = (x % 4 == 0) or (y % 4 == 0)
        n = hash2(x // 2, y // 2, 61)
        base = (196, 158, 94) if over else (168, 130, 74)
        d = -22 if edge else (n - 0.5) * 16
        return clamp_rgb(base[0] + d, base[1] + d * 0.85, base[2] + d * 0.7)

    # (2,1) thatch_gold: layered golden straw / kaya roof thatch
    def thatch_gold(x, y):
        tier_edge = -24 if (y % 16 in (14, 15)) else (10 if y % 16 == 0 else 0)
        stalk = (hash2(x // 2, y // 8, 67) - 0.5) * 28
        fine = (hash2(x, y // 3, 71) - 0.5) * 16
        r = 192 + tier_edge + stalk + fine
        g = 152 + tier_edge * 0.9 + stalk * 0.85 + fine * 0.8
        b = 76 + tier_edge * 0.5 + stalk * 0.5 + fine * 0.5
        return clamp_rgb(r, g, b)

    # (3,1) rice_gold: plump golden rice ears (rich harvest gold)
    def rice_gold(x, y):
        gx, gy = x % 6, y % 8
        grain_hi = 22 if (1 <= gx <= 4 and 1 <= gy <= 5) else -18
        n = hash2(x // 3, y // 4, 73)
        r = 232 + grain_hi + (n - 0.5) * 18
        g = 190 + grain_hi * 0.85 + (n - 0.5) * 16
        b = 68 + grain_hi * 0.4 + (n - 0.5) * 14
        return clamp_rgb(r, g, b)

    # (0,2) straw_rope: twisted shimenawa hemp rope
    def straw_rope(x, y):
        twist = math.sin((x + y * 1.4) * math.tau / 16.0)
        strand = 18 * twist
        n = hash2(x, y, 79)
        return clamp_rgb(198 + strand + (n - 0.5) * 16, 166 + strand * 0.85 + (n - 0.5) * 14, 102 + strand * 0.6 + (n - 0.5) * 12)

    # (1,2) shide_paper: crisp ceremonial white paper zigzag
    def shide_paper(x, y):
        fold = -14 if (y % 16 == 0) else 0
        border = -12 if (x < 2 or x > 61) else 0
        n = hash2(x // 2, y // 2, 83)
        v = 242 + fold + border + (n - 0.5) * 8
        return clamp_rgb(v, v - 4, v - 12)

    # (2,2) lacquer_red: vermilion shrine lacquer with subtle sheen
    def lacquer_red(x, y):
        border = 24 if (y < 3 or y > 60) else 0
        n = hash2(x // 2, y // 2, 89)
        if border:
            return clamp_rgb(218 + n * 16, 174 + n * 14, 72 + n * 10)
        return clamp_rgb(174 + (n - 0.5) * 14, 44 + (n - 0.5) * 10, 34 + (n - 0.5) * 8)

    # (3,2) brass_bell: burnished harvest bronze/brass bell
    def brass_bell(x, y):
        spec = 26 * math.exp(-((x - 24) ** 2) / 140.0)
        band = -26 if (28 <= y <= 33) else 0
        n = hash2(x // 2, y // 2, 97)
        return clamp_rgb(222 + spec + band + n * 10, 178 + spec * 0.85 + band + n * 8, 74 + spec * 0.4 + band * 0.5 + n * 6)

    # (0,3) moss_green: lush paddy moss & leaves
    def moss_green(x, y):
        n = hash2(x // 2, y // 2, 101)
        vein = 14 if ((x + y) % 11 == 0) else 0
        return clamp_rgb(76 + vein + n * 24, 134 + vein + n * 28, 62 + vein * 0.5 + n * 16)

    # (1,3) core_stone: carved harvest shrine core pedestal
    def core_stone(x, y):
        dx, dy = abs(x - 31.5), abs(y - 31.5)
        ring = 18.0 <= math.hypot(dx, dy) <= 22.0
        border = (x < 4 or x > 59 or y < 4 or y > 59)
        n = hash2(x // 2, y // 2, 107)
        if ring or border:
            return clamp_rgb(216 + n * 14, 176 + n * 12, 86 + n * 10)
        return clamp_rgb(112 + n * 16, 106 + n * 14, 96 + n * 12)

    # (2,3) core_ember: warm amber harvest aura gem (triggers emissive preview)
    def core_ember(x, y):
        d = math.hypot(x - 31.5, y - 31.5) / 32.0
        glow = max(0.0, 1.0 - d * 0.65)
        n = hash2(x // 2, y // 2, 109)
        return clamp_rgb(232 + glow * 22 + n * 6, 182 + glow * 40 + n * 6, 68 + glow * 45)

    # (3,3) seed_preview: golden-green seed pouch / grain preview token
    def seed_preview(x, y):
        n = hash2(x // 2, y // 2, 113)
        band = (26 <= y <= 34)
        if band:
            return clamp_rgb(236, 198, 92)
        return clamp_rgb(122 + n * 24, 178 + n * 26, 86 + n * 16)

    painters = [
        [soil_rich, soil_side, stone_base, cedar_dark],
        [cedar_warm, bamboo_weave, thatch_gold, rice_gold],
        [straw_rope, shide_paper, lacquer_red, brass_bell],
        [moss_green, core_stone, core_ember, seed_preview],
    ]
    for r in range(4):
        for c in range(4):
            _paint_tile(arr, c, r, painters[r][c])

    return Image.fromarray(arr, mode="RGBA")


# ---------------------------------------------------------------------------
# Reusable Architectural & Harvest Sub-Assemblies
# ---------------------------------------------------------------------------
def add_core_altar(m: ModelBuilder, y_base: float, ornate_level: int = 0):
    """Central ritual core at (0, y_base, 0) — always reachable, low profile."""
    m.push_group("core_altar", origin=(0.0, y_base, 0.0))
    # Octagonal carved plinth
    m.profile_mesh(
        "core_plinth",
        (0.0, y_base, 0.0),
        sides=8,
        rings=[
            (0.0, 10.2),
            (3.0, 9.6),
            (4.2, 8.2),
            (10.5, 7.6),
            (12.2, 8.8),
            (13.5, 8.2),
        ],
        materials=["stone_base", "cedar_dark", "core_stone", "brass_bell", "core_stone"],
        caps=(None, "core_stone"),
    )
    # Warm harvest amber inlay recessed on top
    m.profile_mesh(
        "core_focus_inlay",
        (0.0, y_base + 13.5, 0.0),
        sides=8,
        rings=[(0.0, 5.2), (1.2, 4.4)],
        materials=["brass_bell"],
        caps=(None, "core_ember"),
    )
    if ornate_level >= 1:
        # Four brass corner studs around plinth
        for deg in (45, 135, 225, 315):
            rad = math.radians(deg)
            m.cube(
                f"core_stud_{deg}",
                (math.sin(rad) * 8.6, y_base + 6.5, math.cos(rad) * 8.6),
                (2.0, 5.0, 2.0),
                "brass_bell",
                rotation=(0.0, deg, 0.0),
            )
    if ornate_level >= 2:
        # Lacquer collar accents
        for deg in (0, 90, 180, 270):
            rad = math.radians(deg)
            m.cube(
                f"core_lacquer_trim_{deg}",
                (math.sin(rad) * 9.5, y_base + 11.4, math.cos(rad) * 9.5),
                (3.4, 2.2, 1.4),
                "lacquer_red",
                "brass_bell",
                rotation=(0.0, deg, 0.0),
            )
    m.pop_group()


def add_seed_tray_pedestal(
    m: ModelBuilder,
    slot_idx: int,
    pos: tuple[float, float, float],
    style: str = "box",
    tracks: dict[str, list[dict]] | None = None,
    anim_len: float = 6.0,
) -> tuple[float, float, float]:
    """Build a real seed offering tray/pedestal with an open top and preview seed token.

    Returns the exact item display anchor (sx, sy, sz) in model units (16u = 1 block).
    """
    px, py, pz = pos
    # Static pedestal housing (open top for seed display & crop drop clearance)
    m.push_group(f"pedestal_base_{slot_idx}", origin=(px, py, pz))
    if style == "box":
        # T0 / inner rustic cedar seed box with bamboo tray lining
        m.cube(f"ped_foot_{slot_idx}", (px, py + 2.5, pz), (12.4, 5.0, 12.4), "cedar_dark", "cedar_warm")
        m.cube(f"ped_body_{slot_idx}", (px, py + 6.5, pz), (11.2, 3.2, 11.2), "cedar_warm", "bamboo_weave")
        # Low raised wooden rim around open tray
        for rname, dx, dz, sx, sz in [
            ("n", 0, -5.2, 11.8, 1.4),
            ("s", 0, 5.2, 11.8, 1.4),
            ("w", -5.2, 0, 1.4, 9.0),
            ("e", 5.2, 0, 1.4, 9.0),
        ]:
            m.cube(f"ped_rim_{slot_idx}_{rname}", (px + dx, py + 8.6, pz + dz), (sx, 1.8, sz), "cedar_dark", "cedar_warm")
        tray_top = py + 8.4
    elif style == "basket":
        # T1/T2 outer woven winnowing basket on sturdy wooden trestle
        m.profile_mesh(
            f"ped_stand_{slot_idx}",
            (px, py, pz),
            sides=8,
            rings=[(0.0, 5.8), (5.5, 4.6), (8.2, 7.6), (9.8, 8.2)],
            materials=["cedar_dark", "cedar_warm", "bamboo_weave"],
            caps=(None, "bamboo_weave"),
        )
        m.profile_mesh(
            f"ped_rim_ring_{slot_idx}",
            (px, py + 9.4, pz),
            sides=8,
            rings=[(0.0, 8.4), (1.8, 8.6), (1.8, 7.2), (0.2, 7.0)],
            materials=["cedar_dark", "cedar_warm", "cedar_dark"],
            caps=None,
        )
        tray_top = py + 9.8
    else:
        # "lacquer": T2 inner ceremonial lacquer & brass seed tray
        m.profile_mesh(
            f"ped_lacquer_{slot_idx}",
            (px, py, pz),
            sides=8,
            rings=[(0.0, 7.0), (2.4, 6.4), (7.6, 5.6), (9.2, 7.8), (10.6, 8.2)],
            materials=["stone_base", "cedar_dark", "lacquer_red", "brass_bell"],
            caps=(None, "bamboo_weave"),
        )
        tray_top = py + 10.6
    m.pop_group()

    # Real slot anchor & preview seed bundle (stripped on runtime export via `preview_item_*`)
    anchor = (px, tray_top + 5.2, pz)
    m.push_group(f"slot_{slot_idx}", origin=anchor)
    # Preview seed pouch + two tiny sprouts (clearly a preview token, never replaces real input)
    m.crystal_mesh(f"preview_item_seed_{slot_idx}", anchor, 2.2, 2.8, "seed_preview", sides=6)
    m.cube(
        f"preview_item_sprout_a_{slot_idx}",
        (anchor[0] - 0.9, anchor[1] + 2.6, anchor[2]),
        (1.6, 1.4, 0.7),
        "moss_green",
        rotation=(0.0, 20.0, 32.0),
    )
    m.cube(
        f"preview_item_sprout_b_{slot_idx}",
        (anchor[0] + 0.9, anchor[1] + 2.4, anchor[2]),
        (1.6, 1.4, 0.7),
        "rice_gold",
        rotation=(0.0, -25.0, -28.0),
    )
    m.pop_group()
    if tracks is not None:
        tracks[f"slot_{slot_idx}"] = make_slot_idle_track(NS, f"slot_{slot_idx}", anim_len, bob=1.1, phase_idx=slot_idx)
    return anchor


def add_hanging_bell(
    m: ModelBuilder,
    tag: str,
    pivot: tuple[float, float, float],
    scale: float,
    tracks: dict[str, list[dict]],
    anim_len: float,
    phase_flip: bool = False,
):
    """Animated hanging bronze harvest bell (suzu) with tassel."""
    px, py, pz = pivot
    m.push_group(tag, origin=pivot)
    # Cord
    m.cube(f"{tag}_cord", (px, py - 2.2 * scale, pz), (1.0 * scale, 4.4 * scale, 1.0 * scale), "straw_rope")
    # Bell body (lathed sphere-bell)
    m.profile_mesh(
        f"{tag}_body",
        (px, py - 9.2 * scale, pz),
        sides=8,
        rings=[
            (0.0, 2.2 * scale),
            (1.6 * scale, 3.6 * scale),
            (3.6 * scale, 3.8 * scale),
            (5.2 * scale, 2.4 * scale),
            (6.0 * scale, 1.2 * scale),
        ],
        materials=["brass_bell", "brass_bell", "brass_bell", "lacquer_red"],
        caps=("cedar_dark", "brass_bell"),
    )
    # Red & gold tassel below bell
    m.cube(f"{tag}_tassel", (px, py - 11.4 * scale, pz), (1.6 * scale, 3.8 * scale, 1.6 * scale), "lacquer_red", "brass_bell")
    m.pop_group()
    tracks[tag] = make_sway_track(NS, tag, anim_len, amp_x=5.0, amp_z=3.5, phase_flip=phase_flip)


def add_hanging_shide(
    m: ModelBuilder,
    tag: str,
    pivot: tuple[float, float, float],
    scale: float,
    tracks: dict[str, list[dict]],
    anim_len: float,
    phase_flip: bool = False,
    yaw_deg: float = 0.0,
):
    """Animated paper shide zigzag hanging from shimenawa."""
    px, py, pz = pivot
    m.push_group(tag, origin=pivot, rotation=(0.0, yaw_deg, 0.0))
    m.cube(f"{tag}_seg1", (px, py - 2.2 * scale, pz), (2.4 * scale, 4.0 * scale, 0.5), "shide_paper", rotation=(0, 0, 14))
    m.cube(f"{tag}_seg2", (px + 1.0 * scale, py - 5.2 * scale, pz), (2.4 * scale, 4.0 * scale, 0.5), "shide_paper", rotation=(0, 0, -16))
    m.cube(f"{tag}_seg3", (px - 0.2 * scale, py - 8.2 * scale, pz), (2.2 * scale, 3.6 * scale, 0.5), "shide_paper", rotation=(0, 0, 12))
    m.pop_group()
    tracks[tag] = make_sway_track(NS, tag, anim_len, amp_x=6.5, amp_z=4.0, phase_flip=phase_flip)


def add_hanging_rice_sheaf(
    m: ModelBuilder,
    tag: str,
    pivot: tuple[float, float, float],
    scale: float,
    tracks: dict[str, list[dict]],
    anim_len: float,
    phase_flip: bool = False,
):
    """Animated hanging golden rice sheaf (harvest decoration, away from slots)."""
    px, py, pz = pivot
    m.push_group(tag, origin=pivot)
    # Tied upper stem + red tie band
    m.profile_mesh(
        f"{tag}_sheaf",
        (px, py - 11.5 * scale, pz),
        sides=8,
        rings=[
            (0.0, 3.8 * scale),
            (3.2 * scale, 4.2 * scale),
            (7.2 * scale, 2.2 * scale),
            (9.0 * scale, 1.8 * scale),
            (11.5 * scale, 2.4 * scale),
        ],
        materials=["rice_gold", "rice_gold", "lacquer_red", "straw_rope"],
        caps=("rice_gold", "straw_rope"),
    )
    m.pop_group()
    tracks[tag] = make_sway_track(NS, tag, anim_len, amp_x=3.8, amp_z=2.8, phase_flip=phase_flip)


def add_static_rice_bundle(m: ModelBuilder, name: str, base: tuple[float, float, float], scale: float = 1.0, tilt=(12.0, 0.0, -8.0)):
    """Static stacked rice sheaf resting on the ground/terrace as harvest decor."""
    bx, by, bz = base
    m.profile_mesh(
        name,
        (bx, by, bz),
        sides=8,
        rings=[
            (0.0, 4.4 * scale),
            (4.5 * scale, 3.4 * scale),
            (7.2 * scale, 2.6 * scale),
            (8.6 * scale, 3.0 * scale),
            (13.0 * scale, 4.8 * scale),
            (15.5 * scale, 2.2 * scale),
        ],
        materials=["thatch_gold", "thatch_gold", "lacquer_red", "rice_gold", "rice_gold"],
        caps=("thatch_gold", "rice_gold"),
        rotation=tilt,
    )


def add_shimenawa_span(
    m: ModelBuilder,
    tag: str,
    p_start: tuple[float, float, float],
    p_end: tuple[float, float, float],
    sag: float,
    r_ends: float,
    r_mid: float,
    n_shide: int,
    n_bells: int,
    tracks: dict[str, list[dict]],
    anim_len: float,
    scale: float = 1.0,
):
    """Curved shimenawa straw rope with hanging shide and brass harvest bells."""
    p_mid = (
        (p_start[0] + p_end[0]) * 0.5,
        (p_start[1] + p_end[1]) * 0.5 - sag,
        (p_start[2] + p_end[2]) * 0.5,
    )
    m.bezier_tube_mesh(
        f"{tag}_rope",
        p_start,
        p_mid,
        p_end,
        radius_start=r_ends,
        radius_mid=r_mid,
        radius_end=r_ends,
        segments=10,
        sides=8,
        mat="straw_rope",
        accent_mat="thatch_gold",
        jitter_amp=0.05,
        seed=19,
        cap_ends=True,
    )

    def eval_bez(t: float) -> tuple[float, float, float]:
        a = (1 - t) ** 2
        b = 2 * (1 - t) * t
        c = t ** 2
        return (
            a * p_start[0] + b * p_mid[0] + c * p_end[0],
            a * p_start[1] + b * p_mid[1] + c * p_end[1],
            a * p_start[2] + b * p_mid[2] + c * p_end[2],
        )

    for i in range(n_shide):
        t = (i + 1) / (n_shide + 1)
        pt = eval_bez(t)
        rad_t = (1 - t) ** 2 * r_ends + 2 * (1 - t) * t * r_mid + t ** 2 * r_ends
        add_hanging_shide(
            m,
            f"{tag}_shide_{i}",
            (pt[0], pt[1] - rad_t * 0.7, pt[2]),
            scale=scale * 0.85,
            tracks=tracks,
            anim_len=anim_len,
            phase_flip=(i % 2 == 1),
        )

    for i in range(n_bells):
        t = 0.5 if n_bells == 1 else (0.22 + 0.56 * i / (n_bells - 1))
        pt = eval_bez(t)
        rad_t = (1 - t) ** 2 * r_ends + 2 * (1 - t) * t * r_mid + t ** 2 * r_ends
        add_hanging_bell(
            m,
            f"{tag}_bell_{i}",
            (pt[0], pt[1] - rad_t * 0.85, pt[2]),
            scale=scale,
            tracks=tracks,
            anim_len=anim_len,
            phase_flip=(i % 2 == 0),
        )


def add_gabled_thatch_roof(
    m: ModelBuilder,
    tag: str,
    center: tuple[float, float, float],
    span_x: float,
    depth_z: float,
    rise_y: float,
    thickness: float = 3.2,
    ornate: bool = False,
):
    """Pitched Japanese thatched gable roof using rotated roof planes + ridge pole."""
    cx, cy, cz = center
    half_z = depth_z * 0.5
    slope_len = math.hypot(half_z, rise_y) + 2.5
    slope_deg = math.degrees(math.atan2(rise_y, half_z))

    m.push_group(tag, origin=center)
    # Front (+Z) and back (-Z) pitched thatch slopes
    m.cube(
        f"{tag}_slope_front",
        (cx, cy + rise_y * 0.5, cz + half_z * 0.5),
        (span_x, thickness, slope_len),
        "thatch_gold",
        "thatch_gold",
        "cedar_dark",
        rotation=(slope_deg, 0.0, 0.0),
    )
    m.cube(
        f"{tag}_slope_back",
        (cx, cy + rise_y * 0.5, cz - half_z * 0.5),
        (span_x, thickness, slope_len),
        "thatch_gold",
        "thatch_gold",
        "cedar_dark",
        rotation=(-slope_deg, 0.0, 0.0),
    )
    # Gable triangular infill panels (stepped cedar boards)
    for side_s, sx in [("w", -span_x * 0.44), ("e", span_x * 0.44)]:
        m.cube(
            f"{tag}_gable_low_{side_s}",
            (cx + sx, cy + rise_y * 0.28, cz),
            (2.2, rise_y * 0.55, depth_z * 0.66),
            "cedar_warm",
            "cedar_dark",
        )
        m.cube(
            f"{tag}_gable_hi_{side_s}",
            (cx + sx, cy + rise_y * 0.68, cz),
            (2.2, rise_y * 0.36, depth_z * 0.32),
            "cedar_warm",
            "cedar_dark",
        )
    # Main ridge beam
    ridge_y = cy + rise_y + thickness * 0.55
    m.cube(
        f"{tag}_ridge",
        (cx, ridge_y, cz),
        (span_x + 6.0, 3.8, 4.4),
        "cedar_dark",
        "lacquer_red" if ornate else "cedar_dark",
    )
    # End caps on ridge
    for sx in (-1, 1):
        m.cube(
            f"{tag}_ridge_cap_{sx}",
            (cx + sx * (span_x * 0.5 + 3.2), ridge_y, cz),
            (2.0, 4.4, 5.0),
            "brass_bell",
        )
    if ornate:
        # Katsuogi (horizontal harvest billets along ridge)
        for i in range(-2, 3):
            m.cube(
                f"{tag}_katsuogi_{i}",
                (cx + i * (span_x * 0.17), ridge_y + 2.8, cz),
                (3.0, 2.8, 8.2),
                "cedar_dark",
                "brass_bell",
            )
        # Chigi (crossed gable finials at both ends)
        for sx in (-1, 1):
            ex = cx + sx * (span_x * 0.43)
            m.cube(
                f"{tag}_chigi_a_{sx}",
                (ex, ridge_y + 4.5, cz),
                (2.2, 13.0, 2.2),
                "lacquer_red",
                "brass_bell",
                rotation=(28.0, 0.0, 0.0),
            )
            m.cube(
                f"{tag}_chigi_b_{sx}",
                (ex, ridge_y + 4.5, cz),
                (2.2, 13.0, 2.2),
                "lacquer_red",
                "brass_bell",
                rotation=(-28.0, 0.0, 0.0),
            )
    m.pop_group()


# ---------------------------------------------------------------------------
# Tier 0: 田畔种匣坛 (4 slots, ~4.6 x 4.6 x 3.8 blocks)
# ---------------------------------------------------------------------------
def build_tier_0():
    m = ModelBuilder(f"{PREFIX}_tier_0", NS, UV_MAP)
    anim_len = 6.0
    tracks: dict[str, list[dict]] = {}

    m.push_group("static_structure", origin=(0.0, 0.0, 0.0))
    # Octagonal stone & soil field mound
    m.profile_mesh(
        "t0_base_mound",
        (0.0, 0.0, 0.0),
        sides=8,
        rings=[
            (0.0, 36.5),
            (3.2, 35.0),
            (4.8, 32.5),
            (6.0, 31.8),
        ],
        materials=["stone_base", "soil_side", "cedar_dark"],
        caps=(None, "soil_rich"),
    )
    # Front (+Z) stepping stone slab for easy player approach
    m.sloped_ramp_mesh(
        "t0_front_step",
        (0.0, 0.0, 35.5),
        width=18.0,
        length=10.0,
        h_low=1.0,
        h_high=5.8,
        direction="+Z",
        top_mat="stone_base",
        side_mat="soil_side",
    )
    # Asymmetric rustic wooden rice-drying rack (hasaki) on the north (-Z) edge
    m.push_group("t0_north_rack", origin=(0.0, 6.0, -24.0))
    m.cube("t0_post_w", (-20.0, 26.0, -24.0), (3.4, 42.0, 3.4), "cedar_dark", "cedar_warm", rotation=(0, 0, -4.0))
    m.cube("t0_post_e", (20.0, 27.0, -22.5), (3.4, 44.0, 3.4), "cedar_dark", "cedar_warm", rotation=(0, 0, 3.5))
    # Diagonal A-frame braces behind posts
    m.cube("t0_brace_w", (-20.0, 17.0, -29.0), (2.4, 24.0, 2.4), "cedar_warm", rotation=(24.0, 0, 0))
    m.cube("t0_brace_e", (20.0, 17.5, -27.5), (2.4, 25.0, 2.4), "cedar_warm", rotation=(24.0, 0, 0))
    # Top crossbeam + small weather-cap board
    m.cube("t0_beam_top", (0.0, 45.5, -23.2), (50.0, 3.4, 3.8), "cedar_dark", "lacquer_red")
    m.cube("t0_beam_cap", (0.0, 48.2, -23.2), (54.0, 2.2, 7.6), "thatch_gold", "thatch_gold", "cedar_dark")
    # Static rice sheaf leaning asymmetrically by east post
    add_static_rice_bundle(m, "t0_sheaf_east", (25.5, 6.0, -16.0), scale=0.85, tilt=(10.0, -18.0, -12.0))
    # Small moss rock cluster on west edge
    m.cube("t0_moss_rock", (-26.5, 7.8, -14.0), (7.5, 3.8, 6.5), "stone_base", "moss_green", rotation=(0, 22, 0))
    m.pop_group()

    add_core_altar(m, y_base=6.0, ornate_level=0)
    m.pop_group()

    # Animated shimenawa + bell + shide hanging from north rack
    m.push_group("animated_decor", origin=(0.0, 0.0, 0.0))
    add_shimenawa_span(
        m,
        "t0_shimenawa",
        p_start=(-19.5, 43.0, -23.5),
        p_end=(19.5, 43.2, -22.2),
        sag=6.5,
        r_ends=1.6,
        r_mid=3.2,
        n_shide=3,
        n_bells=1,
        tracks=tracks,
        anim_len=anim_len,
        scale=0.85,
    )
    add_hanging_rice_sheaf(m, "t0_hang_sheaf_w", (-23.0, 44.0, -23.5), 0.72, tracks, anim_len, phase_flip=False)
    add_hanging_rice_sheaf(m, "t0_hang_sheaf_e", (23.0, 44.0, -22.5), 0.72, tracks, anim_len, phase_flip=True)
    m.pop_group()

    # 4 seed offering pedestals (clear of north rack & front step)
    slot_coords = [
        (-21.0, 6.0, -10.0),  # slot_0: NW
        (21.0, 6.0, -10.0),   # slot_1: NE
        (-21.0, 6.0, 18.0),   # slot_2: SW
        (21.0, 6.0, 18.0),    # slot_3: SE
    ]
    slots = [add_seed_tray_pedestal(m, i, p, style="box", tracks=tracks, anim_len=anim_len) for i, p in enumerate(slot_coords)]
    anims = [{"name": "idle", "length": anim_len, "tracks": tracks}]
    return m, slots, anims


# ---------------------------------------------------------------------------
# Tier 1: 稻穗注连棚 (8 slots, ~7.4 x 7.4 x 5.8 blocks)
# ---------------------------------------------------------------------------
def build_tier_1():
    m = ModelBuilder(f"{PREFIX}_tier_1", NS, UV_MAP)
    anim_len = 6.0
    tracks: dict[str, list[dict]] = {}

    m.push_group("static_structure", origin=(0.0, 0.0, 0.0))
    # Two-tier terraced octagonal farm sanctuary
    m.profile_mesh(
        "t1_outer_terrace",
        (0.0, 0.0, 0.0),
        sides=8,
        rings=[
            (0.0, 58.0),
            (4.5, 56.5),
            (7.5, 54.5),
            (8.5, 54.0),
        ],
        materials=["stone_base", "soil_side", "cedar_dark"],
        caps=(None, "soil_rich"),
    )
    m.profile_mesh(
        "t1_inner_court",
        (0.0, 8.5, 0.0),
        sides=8,
        rings=[
            (0.0, 36.0),
            (3.0, 35.0),
            (4.0, 34.0),
        ],
        materials=["stone_base", "cedar_warm"],
        caps=(None, "stone_base"),
    )
    # South (+Z) broad ramp into court
    m.sloped_ramp_mesh(
        "t1_south_ramp",
        (0.0, 0.0, 50.0),
        width=22.0,
        length=22.0,
        h_low=1.0,
        h_high=12.4,
        direction="+Z",
        top_mat="cedar_warm",
        side_mat="stone_base",
    )
    # Low timber field border posts around perimeter (open on +Z, +X, -X walkways)
    for deg in (22.5, 67.5, 112.5, 157.5, 202.5, 247.5, 292.5, 337.5):
        rad = math.radians(deg)
        px, pz = math.sin(rad) * 53.0, math.cos(rad) * 53.0
        if pz > 42.0 and abs(px) < 16.0:
            continue
        m.cube(f"t1_border_post_{int(deg)}", (px, 12.5, pz), (3.4, 9.0, 3.4), "cedar_dark", "brass_bell")

    # North (-Z) open thatched harvest pavilion canopy (keeps all 8 slots unblocked)
    m.push_group("t1_north_pavilion", origin=(0.0, 8.5, -36.0))
    for sx, sz in [(-28.0, -30.0), (28.0, -30.0), (-28.0, -48.0), (28.0, -48.0)]:
        m.cube(f"t1_pillar_{int(sx)}_{int(sz)}", (sx, 36.5, sz), (4.6, 56.0, 4.6), "cedar_dark", "lacquer_red")
        m.cube(f"t1_pillar_base_{int(sx)}_{int(sz)}", (sx, 11.0, sz), (7.2, 5.0, 7.2), "stone_base", "stone_base")
    # Front & side beams
    m.cube("t1_eave_beam_f", (0.0, 62.5, -30.0), (66.0, 4.2, 4.4), "cedar_dark", "lacquer_red")
    m.cube("t1_eave_beam_b", (0.0, 62.5, -48.0), (66.0, 4.2, 4.4), "cedar_dark", "cedar_warm")
    for sx in (-28.0, 28.0):
        m.cube(f"t1_tie_beam_{int(sx)}", (sx, 62.5, -39.0), (4.2, 4.2, 22.0), "cedar_dark", "cedar_warm")
    # Pitched thatched gable roof
    add_gabled_thatch_roof(
        m,
        "t1_thatch_roof",
        center=(0.0, 65.0, -39.0),
        span_x=74.0,
        depth_z=34.0,
        rise_y=21.0,
        thickness=3.6,
        ornate=False,
    )
    # Side harvest wing beams curving outward to hold hanging rice sheaves
    m.bezier_tube_mesh("t1_wing_w", (-28.0, 58.0, -30.0), (-42.0, 62.0, -24.0), (-50.0, 56.0, -16.0), 2.4, 2.0, 1.5, 8, 6, "cedar_dark", "lacquer_red", cap_ends=True)
    m.bezier_tube_mesh("t1_wing_e", (28.0, 58.0, -30.0), (42.0, 62.0, -24.0), (50.0, 56.0, -16.0), 2.4, 2.0, 1.5, 8, 6, "cedar_dark", "lacquer_red", cap_ends=True)
    # Decorative stacked rice sheaves in north corners (clear of pedestals)
    add_static_rice_bundle(m, "t1_stack_w", (-36.0, 8.5, -38.0), scale=1.0, tilt=(8.0, 15.0, 10.0))
    add_static_rice_bundle(m, "t1_stack_e", (36.0, 8.5, -38.0), scale=1.0, tilt=(8.0, -15.0, -10.0))
    m.pop_group()

    add_core_altar(m, y_base=12.5, ornate_level=1)
    m.pop_group()

    # Animated shimenawa, 3 brass bells, 5 shide, and hanging rice sheaves
    m.push_group("animated_decor", origin=(0.0, 0.0, 0.0))
    add_shimenawa_span(
        m,
        "t1_shimenawa",
        p_start=(-27.5, 59.5, -29.5),
        p_end=(27.5, 59.5, -29.5),
        sag=9.0,
        r_ends=2.2,
        r_mid=4.4,
        n_shide=5,
        n_bells=3,
        tracks=tracks,
        anim_len=anim_len,
        scale=1.0,
    )
    add_hanging_rice_sheaf(m, "t1_hang_sheaf_w", (-49.0, 55.5, -16.0), 0.95, tracks, anim_len, phase_flip=False)
    add_hanging_rice_sheaf(m, "t1_hang_sheaf_e", (49.0, 55.5, -16.0), 0.95, tracks, anim_len, phase_flip=True)
    m.pop_group()

    # 8 seed offering pedestals: 4 inner court boxes + 4 outer terrace baskets
    inner_slots = [
        (-22.0, 12.5, -16.0),  # slot_0: Inner NW
        (22.0, 12.5, -16.0),   # slot_1: Inner NE
        (-22.0, 12.5, 18.0),   # slot_2: Inner SW
        (22.0, 12.5, 18.0),    # slot_3: Inner SE
    ]
    outer_slots = [
        (-44.0, 8.5, -6.0),    # slot_4: Outer W
        (44.0, 8.5, -6.0),     # slot_5: Outer E
        (-36.0, 8.5, 34.0),    # slot_6: Outer SW
        (36.0, 8.5, 34.0),     # slot_7: Outer SE
    ]
    slots = []
    for i, p in enumerate(inner_slots):
        slots.append(add_seed_tray_pedestal(m, i, p, style="box", tracks=tracks, anim_len=anim_len))
    for i, p in enumerate(outer_slots, start=4):
        slots.append(add_seed_tray_pedestal(m, i, p, style="basket", tracks=tracks, anim_len=anim_len))

    anims = [{"name": "idle", "length": anim_len, "tracks": tracks}]
    return m, slots, anims


# ---------------------------------------------------------------------------
# Tier 2: 丰穰高床谷仓神亭 (12 slots, ~10.6 x 10.6 x 8.8 blocks)
# ---------------------------------------------------------------------------
def build_tier_2():
    m = ModelBuilder(f"{PREFIX}_tier_2", NS, UV_MAP)
    anim_len = 8.0
    tracks: dict[str, list[dict]] = {}

    m.push_group("static_structure", origin=(0.0, 0.0, 0.0))
    # Grand 12-sided terraced paddy sanctuary
    m.profile_mesh(
        "t2_outer_terrace",
        (0.0, 0.0, 0.0),
        sides=12,
        rings=[
            (0.0, 84.0),
            (5.0, 82.0),
            (9.0, 79.5),
            (10.5, 78.5),
        ],
        materials=["stone_base", "soil_side", "cedar_dark"],
        caps=(None, "soil_rich"),
    )
    m.profile_mesh(
        "t2_mid_ring",
        (0.0, 10.5, 0.0),
        sides=12,
        rings=[
            (0.0, 52.0),
            (3.5, 50.5),
            (5.0, 49.5),
        ],
        materials=["stone_base", "cedar_warm"],
        caps=(None, "stone_base"),
    )
    # Three-way approach ramps (+Z main bridge, -X and +X side ramps)
    m.sloped_ramp_mesh("t2_ramp_south", (0.0, 0.0, 68.0), width=26.0, length=34.0, h_low=1.0, h_high=15.4, direction="+Z", top_mat="cedar_warm", side_mat="stone_base")
    m.sloped_ramp_mesh("t2_ramp_west", (-68.0, 0.0, 0.0), width=20.0, length=32.0, h_low=1.0, h_high=15.4, direction="-X", top_mat="cedar_warm", side_mat="stone_base")
    m.sloped_ramp_mesh("t2_ramp_east", (68.0, 0.0, 0.0), width=20.0, length=32.0, h_low=1.0, h_high=15.4, direction="+X", top_mat="cedar_warm", side_mat="stone_base")

    # Vermilion & brass lantern-pillars framing the perimeter entrances
    for lx, lz in [(-18.0, 78.0), (18.0, 78.0), (-78.0, -14.0), (-78.0, 14.0), (78.0, -14.0), (78.0, 14.0)]:
        m.cube(f"t2_gate_post_{int(lx)}_{int(lz)}", (lx, 21.0, lz), (4.6, 22.0, 4.6), "lacquer_red", "brass_bell")
        m.crystal_mesh(f"t2_gate_orb_{int(lx)}_{int(lz)}", (lx, 35.0, lz), 2.8, 3.4, "core_ember", sides=6)

    # Raised-floor sacred granary (Takayuka Azekura) on the north (-Z) terrace
    m.push_group("t2_sacred_granary", origin=(0.0, 10.5, -56.0))
    # 6 tall stilt pillars lifting granary floor high so ground stays airy
    stilt_xs = (-38.0, 0.0, 38.0)
    stilt_zs = (-42.0, -68.0)
    for sx in stilt_xs:
        for sz in stilt_zs:
            m.cube(f"t2_stilt_{int(sx)}_{int(sz)}", (sx, 32.0, sz), (5.8, 44.0, 5.8), "cedar_dark", "brass_bell")
            m.cube(f"t2_stilt_base_{int(sx)}_{int(sz)}", (sx, 13.0, sz), (9.2, 5.5, 9.2), "stone_base")
            # Rat-guard disc (nezumi-gaeshi) classic feature of Japanese rice granaries!
            m.profile_mesh(
                f"t2_ratguard_{int(sx)}_{int(sz)}",
                (sx, 48.0, sz),
                sides=8,
                rings=[(0.0, 4.4), (1.8, 7.6), (3.0, 7.6), (3.8, 4.4)],
                materials=["cedar_warm", "brass_bell", "cedar_warm"],
                caps=None,
            )
    # Raised verandah deck & balustrades
    m.cube("t2_granary_deck", (0.0, 54.5, -55.0), (92.0, 4.6, 40.0), "cedar_dark", "cedar_warm")
    m.cube("t2_balustrade_f", (0.0, 61.5, -36.5), (90.0, 2.2, 2.2), "lacquer_red", "brass_bell")
    for rx in (-42.0, -21.0, 0.0, 21.0, 42.0):
        m.cube(f"t2_bal_post_{int(rx)}", (rx, 59.0, -36.5), (2.4, 7.0, 2.4), "lacquer_red", "brass_bell")

    # Granary log-wall chamber (Azekura timber cabin)
    m.cube("t2_granary_body", (0.0, 72.0, -56.0), (72.0, 31.0, 28.0), "cedar_warm", "cedar_dark")
    # Decorative timber corner ribs & golden doors facing +Z
    for sx in (-36.5, 36.5):
        m.cube(f"t2_granary_corner_{int(sx)}", (sx, 72.0, -42.5), (4.4, 32.0, 4.4), "cedar_dark", "brass_bell")
        m.cube(f"t2_granary_corner_b_{int(sx)}", (sx, 72.0, -69.5), (4.4, 32.0, 4.4), "cedar_dark", "brass_bell")
    m.cube("t2_granary_door_frame", (0.0, 71.0, -41.5), (22.0, 24.0, 2.4), "lacquer_red", "brass_bell")
    m.cube("t2_granary_door_l", (-5.0, 70.5, -41.0), (9.0, 20.0, 1.8), "cedar_dark", "brass_bell")
    m.cube("t2_granary_door_r", (5.0, 70.5, -41.0), (9.0, 20.0, 1.8), "cedar_dark", "brass_bell")
    m.cube("t2_door_emblem", (0.0, 73.0, -40.0), (5.4, 5.4, 1.4), "brass_bell", "core_ember", rotation=(0, 0, 45))

    # Grand ornate pitched thatch roof with chigi & katsuogi
    add_gabled_thatch_roof(
        m,
        "t2_granary_roof",
        center=(0.0, 88.0, -56.0),
        span_x=108.0,
        depth_z=52.0,
        rise_y=36.0,
        thickness=4.4,
        ornate=True,
    )

    # Sweeping curved harvest wing arches flanking east & west of the granary
    m.bezier_tube_mesh("t2_wing_arch_w", (-44.0, 56.0, -40.0), (-68.0, 68.0, -28.0), (-74.0, 52.0, -12.0), 3.4, 2.8, 2.0, 10, 8, "lacquer_red", "brass_bell", cap_ends=True)
    m.bezier_tube_mesh("t2_wing_arch_e", (44.0, 56.0, -40.0), (68.0, 68.0, -28.0), (74.0, 52.0, -12.0), 3.4, 2.8, 2.0, 10, 8, "lacquer_red", "brass_bell", cap_ends=True)

    # Stacked harvest sheaves under granary wings (clear of all slots)
    add_static_rice_bundle(m, "t2_sheaf_nw", (-50.0, 10.5, -54.0), scale=1.15, tilt=(6.0, 20.0, 10.0))
    add_static_rice_bundle(m, "t2_sheaf_ne", (50.0, 10.5, -54.0), scale=1.15, tilt=(6.0, -20.0, -10.0))
    m.pop_group()

    add_core_altar(m, y_base=15.5, ornate_level=2)
    m.pop_group()

    # Animated decor: main shimenawa + 5 bells + 7 shide + hanging sheaves + high golden harvest halo
    m.push_group("animated_decor", origin=(0.0, 0.0, 0.0))
    add_shimenawa_span(
        m,
        "t2_shimenawa_main",
        p_start=(-42.0, 83.0, -39.0),
        p_end=(42.0, 83.0, -39.0),
        sag=11.5,
        r_ends=2.6,
        r_mid=5.4,
        n_shide=7,
        n_bells=5,
        tracks=tracks,
        anim_len=anim_len,
        scale=1.1,
    )
    add_hanging_rice_sheaf(m, "t2_hang_sheaf_w1", (-62.0, 64.0, -26.0), 1.05, tracks, anim_len, phase_flip=False)
    add_hanging_rice_sheaf(m, "t2_hang_sheaf_w2", (-73.5, 51.0, -12.0), 0.95, tracks, anim_len, phase_flip=True)
    add_hanging_rice_sheaf(m, "t2_hang_sheaf_e1", (62.0, 64.0, -26.0), 1.05, tracks, anim_len, phase_flip=True)
    add_hanging_rice_sheaf(m, "t2_hang_sheaf_e2", (73.5, 51.0, -12.0), 0.95, tracks, anim_len, phase_flip=False)

    # High overhead golden harvest halo (Y=76u, ~3.8 blocks clear above core, framed against dark stilt shadow)
    halo_ctr = (0.0, 76.0, 0.0)
    m.push_group("t2_harvest_halo", origin=halo_ctr)
    m.profile_mesh(
        "t2_halo_ring",
        halo_ctr,
        sides=12,
        rings=[(-1.8, 17.0), (1.8, 17.0), (1.8, 13.8), (-1.8, 13.8)],
        materials=["brass_bell", "rice_gold", "brass_bell"],
        caps=None,
    )
    for k in range(6):
        ang = k * math.tau / 6.0
        hx, hz = math.sin(ang) * 21.5, math.cos(ang) * 21.5
        m.crystal_mesh(
            f"t2_halo_grain_{k}",
            (hx, halo_ctr[1], hz),
            2.4,
            4.8,
            "rice_gold" if k % 2 == 0 else "core_ember",
            sides=6,
            rotation=(0.0, math.degrees(ang), 65.0),
        )
    m.pop_group()
    tracks["t2_harvest_halo"] = make_float_spin_track(NS, "t2_harvest_halo", anim_len, bob=2.2, spin_deg=360.0, tilt_x=3.5, tilt_z=2.5)
    m.pop_group()

    # 12 seed offering pedestals: 4 inner court lacquer trays + 8 outer terrace woven baskets
    inner_slots = [
        (-28.0, 15.5, -20.0),  # slot_0: Inner NW
        (28.0, 15.5, -20.0),   # slot_1: Inner NE
        (-28.0, 15.5, 22.0),   # slot_2: Inner SW
        (28.0, 15.5, 22.0),    # slot_3: Inner SE
    ]
    outer_slots = [
        (-54.0, 10.5, -34.0),  # slot_4: Outer WNW
        (54.0, 10.5, -34.0),   # slot_5: Outer ENE
        (-64.0, 10.5, 24.0),   # slot_6: Outer WSW
        (64.0, 10.5, 24.0),    # slot_7: Outer ESE
        (-46.0, 10.5, 48.0),   # slot_8: Outer SW
        (46.0, 10.5, 48.0),    # slot_9: Outer SE
        (-26.0, 10.5, 60.0),   # slot_10: Outer SSW
        (26.0, 10.5, 60.0),    # slot_11: Outer SSE
    ]
    slots = []
    for i, p in enumerate(inner_slots):
        slots.append(add_seed_tray_pedestal(m, i, p, style="lacquer", tracks=tracks, anim_len=anim_len))
    for i, p in enumerate(outer_slots, start=4):
        slots.append(add_seed_tray_pedestal(m, i, p, style="basket", tracks=tracks, anim_len=anim_len))

    anims = [{"name": "idle", "length": anim_len, "tracks": tracks}]
    return m, slots, anims


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    atlas_img = build_atlas()
    atlas_filename = f"{PREFIX}_atlas.png"
    atlas_img.save(OUT_DIR / atlas_filename)
    buf = io.BytesIO()
    atlas_img.save(buf, format="PNG")
    atlas_b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    atlas_np = np.array(atlas_img)

    tier_builders = [build_tier_0, build_tier_1, build_tier_2]
    tier_short_titles = [
        "Houjouno T0 - Field Seed Altar (4 slots)",
        "Houjouno T1 - Shimenawa Harvest Arbor (8 slots)",
        "Houjouno T2 - Takayuka Granary Shrine (12 slots)",
    ]
    tier_lineup_titles = [
        "T0 Field Seed Altar (4)",
        "T1 Harvest Arbor (8)",
        "T2 Granary Shrine (12)",
    ]
    slot_labels = [
        ["NW", "NE", "SW", "SE"],
        ["INW", "INE", "ISW", "ISE", "OW", "OE", "OSW", "OSE"],
        ["INW", "INE", "ISW", "ISE", "WNW", "ENE", "WSW", "ESE", "SW", "SE", "SSW", "SSE"],
    ]

    docs = []
    all_stats = {}
    for tier, (fn, title) in enumerate(zip(tier_builders, tier_short_titles)):
        b, slots, anims = fn()
        doc = make_bbmodel_doc(b, atlas_filename, atlas_b64, anims)
        bb_path = OUT_DIR / f"{PREFIX}_tier_{tier}.bbmodel"
        bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        st = compute_stats(doc, slots)
        all_stats[f"tier_{tier}"] = st
        render_5in1_sheet(doc, atlas_np, st, title, OUT_DIR / f"preview_tier_{tier}.png", BG_RGB)
        docs.append(doc)
        print(
            f"[{PREFIX}] Tier {tier}: {st['static_size_blocks']} blocks | clearance {st['clearance_blocks']} | "
            f"pedestals={st['pedestal_count']} | quads={st['total_quads']} "
            f"(static {st['static_quads']} / anim {st['dynamic_quads']})"
        )

    render_slot_map(
        "Houjouno Teihou (gensokyou:houjouno_teihou_circle) - Stable Slot Map (T0:4 / T1:8 / T2:12)",
        tier_lineup_titles,
        slot_labels,
        all_stats,
        OUT_DIR / "slot_map.png",
        core_color=(232, 182, 74),
        slot_color=(142, 198, 96),
    )
    build_lineup_and_preview(
        NS,
        PREFIX,
        atlas_filename,
        docs,
        tier_lineup_titles,
        "Houjouno Teihou - 1:1 Scale Lineup (T0 -> T1 -> T2)",
        atlas_np,
        atlas_b64,
        OUT_DIR,
        BG_RGB,
    )
    (OUT_DIR / "stats.json").write_text(json.dumps(all_stats, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"[{PREFIX}] Done! Assets generated in {OUT_DIR}")


if __name__ == "__main__":
    main()
