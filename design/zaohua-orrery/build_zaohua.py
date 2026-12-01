"""Build the 6-tier standalone Blockbench model progression (free format with continuous meshes)
for `gensokyou:zaohua_circle` (源初造化之仪 / Primordial Genesis Orrery):
  - Tier 0: 源初刻石星盘 (Genesis Carved Astrolabe, ~5.0 x 5.0 x 3.2 blocks, 8 pedestals)
  - Tier 1: 二重炼成浑天坛 (Dual-Ring Alchemy Armillary, ~8.0 x 8.0 x 5.2 blocks, 16 pedestals)
  - Tier 2: 紫晶三环星象台 (Amethyst Triple-Ring Observatory, ~11.4 x 11.4 x 7.6 blocks, 24 pedestals)
  - Tier 3: 四重奥术创世浑天阁 (Quad-Ring Arcane Genesis Pavilion, ~14.4 x 14.4 x 10.6 blocks, 32 pedestals)
  - Tier 4: 五环太初星穹圣殿 (Pentad Celestial Genesis Sanctuary, ~17.4 x 17.4 x 13.6 blocks, 40 pedestals)
  - Tier 5: 源初造化万象天仪 (Primordial Grand Orrery of Creation, ~20.0 x 20.0 x 16.5 blocks, 48 pedestals)

Strictly preserves legacy pedestal counts (8 / 16 / 24 / 32 / 40 / 48, i.e. 8 + 8*tier),
unique non-anchor block cells per slot, open walkable four-way starways + concentric walkways,
and a wide unobstructed central sky-well above the core for spiraling crafting items & fireworks.
"""
from __future__ import annotations

import base64
import io
import json
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _bbmodel_kit import (
    TEX_SIZE,
    ModelBuilder,
    clamp_rgb,
    compute_stats,
    extract_scene_faces,
    hash2,
    kf,
    make_bbmodel_doc,
    make_float_spin_track,
    make_slot_idle_track,
    make_sway_track,
    make_uid,
    render_5in1_sheet,
    render_view,
)

OUT = Path(__file__).resolve().parent
NS = "zaohua_orrery"
PREFIX = "zaohua"
BG_RGB = (16, 15, 26)

UV: dict[str, tuple[int, int, int, int]] = {
    "genesis_seal":     (0,    0,  64,  64),  # 64x64 central primordial star-circle seal
    "deepslate_tile":   (64,   0,  96,  32),  # 32x32 deep charcoal deepslate brick tile
    "deepslate_carved": (96,   0, 128,  32),  # 32x32 chiseled dark stone rim & relief
    "quartz_marble":    (128,  0, 160,  32),  # 32x32 luminous alabaster quartz slab
    "quartz_pillar":    (160,  0, 192,  32),  # 32x32 fluted white quartz column
    "purpur_brick":     (192,  0, 224,  32),  # 32x32 arcane purpur masonry
    "purpur_pillar":    (224,  0, 256,  32),  # 32x32 ribbed purpur arcane column
    "end_stone_brick":  (64,  32,  96,  64),  # 32x32 pale celestial end-stone brick
    "amethyst_crystal": (96,  32, 128,  64),  # 32x32 faceted amethyst crystal
    "amethyst_glow":    (128, 32, 160,  64),  # 32x32 radiant violet-magenta core energy
    "gold_astrolabe":   (160, 32, 192,  64),  # 32x32 gilded astrolabe brass & degree marks
    "warm_copper":      (192, 32, 224,  64),  # 32x32 forged warm copper bands
    "star_silver":      (224, 32, 256,  64),  # 32x32 cool star-silver celestial alloy
    "sea_lantern":      (0,   64,  32,  96),  # 32x32 pale cyan-white spirit leyline lamp
    "warm_lantern":     (32,  64,  64,  96),  # 32x32 warm amber hanging lantern
    "purple_glass":     (64,  64,  96,  96),  # 32x32 translucent arcane violet-magenta glass
    "cherry_bark":      (96,  64, 128,  96),  # 32x32 eternal-cherry dark reddish bark
    "cherry_blossom":   (128, 64, 160,  96),  # 32x32 soft sakura-pink eternal blossom
    "obsidian_void":    (160, 64, 192,  96),  # 32x32 star-flecked obsidian night stone
    "iron_chain":       (192, 64, 224,  96),  # 32x32 forged iron & bronze chain
    "preview_crystal":  (224, 64, 256,  96),  # 32x32 preview offering crystal / star shard
    "preview_ingot":    (0,   96,  32, 128),  # 32x32 preview offering spirit ingot
}


def build_atlas() -> Image.Image:
    img = Image.new("RGBA", (TEX_SIZE, TEX_SIZE), (18, 16, 28, 255))
    px = img.load()

    # 0. Central Primordial Genesis Seal (64x64)
    cx, cy = 31.5, 31.5
    for y in range(64):
        for x in range(64):
            dx, dy = (x - cx) / 31.5, (y - cy) / 31.5
            r = math.hypot(dx, dy)
            ang = math.atan2(dy, dx)
            n = hash2(x, y, 7)
            star8 = abs(math.cos(ang * 4.0))
            star12 = abs(math.cos(ang * 6.0))
            if r < 0.20:
                g = 1.0 - r / 0.20
                c = (210 + 44 * g, 150 + 88 * g, 255)
            elif abs(r - 0.88) < 0.055 or abs(r - 0.56) < 0.042:
                c = (232 + n * 18, 188 + n * 20, 92 + n * 18)
            elif abs(r - (0.34 + 0.18 * star8)) < 0.036 and r < 0.56:
                c = (196 + n * 28, 122 + n * 24, 246)
            elif abs(r - (0.64 + 0.16 * star12)) < 0.030 and r > 0.56 and r < 0.86:
                c = (164 + n * 24, 226 + n * 18, 240)
            else:
                twinkle = 55 if (hash2(x, y, 71) > 0.965 and r < 0.92) else 0
                c = (32 + 24 * (1 - min(r, 1.0)) + twinkle + n * 10,
                     24 + 16 * (1 - min(r, 1.0)) + twinkle + n * 8,
                     54 + 42 * (1 - min(r, 1.0)) + twinkle + n * 14)
            px[x, y] = clamp_rgb(*c)

    def fill_tile(name: str, fn):
        x0, y0, x1, y1 = UV[name]
        for ty in range(y1 - y0):
            for tx in range(x1 - x0):
                px[x0 + tx, y0 + ty] = clamp_rgb(*fn(tx, ty))

    def deepslate_tile_fn(x, y):
        n = (hash2(x, y, 11) - 0.5) * 14
        mortar = (y in (0, 15, 16, 31)) or (y < 16 and x in (0, 15, 16, 31)) or (y >= 16 and x in (7, 8, 23, 24))
        if mortar:
            return (34 + n * 0.4, 34 + n * 0.4, 46 + n * 0.4)
        return (62 + n, 64 + n, 80 + n)

    fill_tile("deepslate_tile", deepslate_tile_fn)

    def deepslate_carved_fn(x, y):
        n = (hash2(x, y, 19) - 0.5) * 12
        border = min(x, 31 - x, y, 31 - y)
        if border in (0, 1, 5, 6):
            return (48 + n, 48 + n, 64 + n)
        if border in (2, 3):
            return (96 + n, 94 + n, 118 + n)
        if abs(x - 15.5) < 3.5 and abs(y - 15.5) < 3.5:
            return (152 + n, 110 + n, 196 + n)
        return (72 + n, 72 + n, 90 + n)

    fill_tile("deepslate_carved", deepslate_carved_fn)

    fill_tile("quartz_marble", lambda x, y: (
        234 - (18 if (x in (0, 31) or y in (0, 31)) else 0) + (hash2(x, y, 23) - 0.5) * 10,
        230 - (18 if (x in (0, 31) or y in (0, 31)) else 0) + (hash2(x, y, 24) - 0.5) * 10,
        226 - (12 if (x in (0, 31) or y in (0, 31)) else 0) + (hash2(x, y, 25) - 0.5) * 10,
    ))

    fill_tile("quartz_pillar", lambda x, y: (
        224 + math.sin(x * math.pi / 4.0) * 14 - (20 if y in (0, 1, 30, 31) else 0) + (hash2(x, y, 29) - 0.5) * 8,
        220 + math.sin(x * math.pi / 4.0) * 14 - (20 if y in (0, 1, 30, 31) else 0) + (hash2(x, y, 30) - 0.5) * 8,
        218 + math.sin(x * math.pi / 4.0) * 12 - (16 if y in (0, 1, 30, 31) else 0) + (hash2(x, y, 31) - 0.5) * 8,
    ))

    def purpur_brick_fn(x, y):
        n = (hash2(x, y, 37) - 0.5) * 14
        mortar = (y in (0, 15, 16, 31)) or (y < 16 and x in (0, 15, 16, 31)) or (y >= 16 and x in (7, 8, 23, 24))
        if mortar:
            return (116 + n * 0.5, 76 + n * 0.5, 134 + n * 0.5)
        return (166 + n, 118 + n, 182 + n)

    fill_tile("purpur_brick", purpur_brick_fn)

    fill_tile("purpur_pillar", lambda x, y: (
        154 + math.sin(x * math.pi / 4.0) * 16 + (hash2(x, y, 41) - 0.5) * 10,
        106 + math.sin(x * math.pi / 4.0) * 14 + (hash2(x, y, 42) - 0.5) * 10,
        172 + math.sin(x * math.pi / 4.0) * 16 + (hash2(x, y, 43) - 0.5) * 10,
    ))

    def end_stone_fn(x, y):
        n = (hash2(x, y, 47) - 0.5) * 16
        mortar = (y in (0, 15, 16, 31)) or (x in (0, 15, 16, 31))
        if mortar:
            return (176 + n * 0.4, 174 + n * 0.4, 134 + n * 0.4)
        return (222 + n, 220 + n, 174 + n)

    fill_tile("end_stone_brick", end_stone_fn)

    def amethyst_fn(x, y):
        facet = ((x + y * 2) % 12) * 3.5
        n = (hash2(x, y, 53) - 0.5) * 18
        spark = 36 if (x + y) % 11 == 0 else 0
        return (148 + facet + spark + n, 82 + facet * 0.7 + spark + n, 212 + facet * 0.6 + spark + n)

    fill_tile("amethyst_crystal", amethyst_fn)

    def amethyst_glow_fn(x, y):
        d = math.hypot(x - 15.5, y - 15.5) / 22.0
        g = max(0.0, 1.0 - d)
        n = (hash2(x, y, 59) - 0.5) * 12
        return (206 + 48 * g + n, 136 + 98 * g + n, 250 + n * 0.4)

    fill_tile("amethyst_glow", amethyst_glow_fn)

    def gold_fn(x, y):
        tick = -28 if (x % 8 == 0 and y < 8) else 0
        sheen = math.sin((x + y) * 0.22) * 16
        n = (hash2(x, y, 61) - 0.5) * 12
        return (232 + sheen + tick + n, 190 + sheen * 0.8 + tick + n, 86 + sheen * 0.5 + tick + n)

    fill_tile("gold_astrolabe", gold_fn)

    fill_tile("warm_copper", lambda x, y: (
        196 + math.sin(y * 0.35) * 12 + (hash2(x, y, 67) - 0.5) * 14,
        118 + math.sin(y * 0.35) * 10 + (hash2(x, y, 68) - 0.5) * 12,
        78 + (hash2(x, y, 69) - 0.5) * 10,
    ))

    fill_tile("star_silver", lambda x, y: (
        198 + math.sin((x - y) * 0.25) * 16 + (hash2(x, y, 73) - 0.5) * 10,
        214 + math.sin((x - y) * 0.25) * 14 + (hash2(x, y, 74) - 0.5) * 10,
        236 + math.sin((x - y) * 0.25) * 12 + (hash2(x, y, 75) - 0.5) * 10,
    ))

    def sea_lantern_fn(x, y):
        d = math.hypot(x - 15.5, y - 15.5) / 22.0
        g = max(0.0, 1.0 - d * 0.7)
        frame = (x in (0, 1, 30, 31) or y in (0, 1, 30, 31))
        if frame:
            return (126, 174, 178)
        return (176 + 68 * g, 234 + 20 * g, 236 + 18 * g)

    fill_tile("sea_lantern", sea_lantern_fn)

    def warm_lantern_fn(x, y):
        frame = (x in (0, 1, 30, 31) or y in (0, 1, 30, 31))
        if frame:
            return (64, 58, 72)
        d = math.hypot(x - 15.5, y - 15.5) / 18.0
        g = max(0.0, 1.0 - d)
        return (248, 174 + 68 * g, 84 + 92 * g)

    fill_tile("warm_lantern", warm_lantern_fn)

    fill_tile("purple_glass", lambda x, y: (
        166 + (28 if (x + y) % 10 in (0, 1) else 0) + (hash2(x, y, 83) - 0.5) * 14,
        88 + (24 if (x + y) % 10 in (0, 1) else 0) + (hash2(x, y, 84) - 0.5) * 12,
        224 + (18 if (x + y) % 10 in (0, 1) else 0) + (hash2(x, y, 85) - 0.5) * 12,
    ))

    fill_tile("cherry_bark", lambda x, y: (
        78 + math.sin(x * 0.65 + y * 0.15) * 10 + (hash2(x, y, 89) - 0.5) * 12,
        46 + math.sin(x * 0.65) * 6 + (hash2(x, y, 90) - 0.5) * 10,
        58 + (hash2(x, y, 91) - 0.5) * 10,
    ))

    fill_tile("cherry_blossom", lambda x, y: (
        244 + (hash2(x, y, 97) - 0.5) * 16,
        186 + (24 if hash2(x, y, 98) > 0.7 else 0) + (hash2(x, y, 99) - 0.5) * 18,
        216 + (20 if hash2(x, y, 98) > 0.7 else 0) + (hash2(x, y, 100) - 0.5) * 14,
    ))

    def obsidian_void_fn(x, y):
        star = 140 if hash2(x, y, 103) > 0.968 else 0
        n = (hash2(x, y, 104) - 0.5) * 10
        return (28 + star * 0.9 + n, 22 + star * 0.8 + n, 48 + star + n)

    fill_tile("obsidian_void", obsidian_void_fn)

    fill_tile("iron_chain", lambda x, y: (
        94 + (24 if (x + y) % 4 == 0 else -16),
        98 + (24 if (x + y) % 4 == 0 else -16),
        112 + (24 if (x + y) % 4 == 0 else -16),
    ))

    fill_tile("preview_crystal", lambda x, y: (
        228 + (hash2(x, y, 109) - 0.5) * 20,
        142 + (hash2(x, y, 110) - 0.5) * 20,
        255,
    ))

    fill_tile("preview_ingot", lambda x, y: (
        166 + math.sin((x + y) * 0.3) * 24,
        222 + math.sin((x + y) * 0.3) * 18,
        246,
    ))

    return img


# ---------------------------------------------------------------------------
# Concentric ring slot layout (8 pedestals per ring, 8 + 8*tier total)
# Every angle avoids cardinal starways (0, 90, 180, 270 deg) for clear walking!
# ---------------------------------------------------------------------------
RING_RADII = [30.0, 54.0, 78.0, 102.0, 124.0, 146.0]
EVEN_RING_ANGLES = [22.5, 67.5, 112.5, 157.5, 202.5, 247.5, 292.5, 337.5]
ODD_RING_ANGLES = [16.0, 74.0, 106.0, 164.0, 196.0, 254.0, 286.0, 344.0]


def ring_positions(num_rings: int, base_y: float = 0.0, step_y: float = 0.0) -> list[tuple[float, float, float, int]]:
    """Return list of (x, base_surface_y, z, ring_idx) for rings 0..num_rings-1.
    Inner rings can sit slightly higher than outer rings (terraced astrolabe)."""
    pts: list[tuple[float, float, float, int]] = []
    for r_idx in range(num_rings):
        radius = RING_RADII[r_idx]
        angles = EVEN_RING_ANGLES if r_idx % 2 == 0 else ODD_RING_ANGLES
        surf_y = base_y + (num_rings - 1 - r_idx) * step_y
        # Sort each ring in stable canonical (z, x) order so slot IDs are intuitive & reproducible
        ring_coords = []
        for deg in angles:
            rad = math.radians(deg)
            x = round(radius * math.sin(rad), 2)
            z = round(radius * math.cos(rad), 2)
            ring_coords.append((z, x, surf_y, r_idx))
        ring_coords.sort(key=lambda t: (round(t[0], 1), round(t[1], 1)))
        for z, x, sy, ri in ring_coords:
            pts.append((x, sy, z, ri))
    return pts


def verify_slot_cells(slots: list[tuple[float, float, float]], tier: int, expected: int):
    assert len(slots) == expected, f"Tier {tier}: expected {expected} slots, got {len(slots)}"
    seen = {}
    for i, (x, y, z) in enumerate(slots):
        cx = int(math.floor((x + 8.0) / 16.0))
        cy = int(math.floor(y / 16.0))
        cz = int(math.floor((z + 8.0) / 16.0))
        cell = (cx, cy, cz)
        assert cell != (0, 0, 0), f"Tier {tier} slot_{i} occupies anchor cell (0,0,0)"
        assert cell not in seen, f"Tier {tier} slot_{i} collides with slot_{seen[cell]} at cell {cell}"
        seen[cell] = i


# ---------------------------------------------------------------------------
# Reusable architectural primitives for Zaohua Orrery
# ---------------------------------------------------------------------------
def add_pedestal(
    b: ModelBuilder,
    slot_idx: int,
    x: float,
    base_y: float,
    z: float,
    tier: int,
    ring_idx: int,
) -> tuple[float, float, float]:
    """Build a compact, ornate pedestal body (pedestal_body_{i}) + preview item slot position."""
    # Pedestal height stays comfortably waist-high above its local terrace (14..16 units)
    h = 14.5 if tier <= 1 else (15.0 if tier <= 3 else 15.5)
    body_mat = "deepslate_carved" if tier == 0 else (
        "quartz_pillar" if tier == 1 else (
            "purpur_pillar" if tier <= 3 else "obsidian_void"
        )
    )
    trim_mat = "warm_copper" if tier <= 1 else ("gold_astrolabe" if tier != 3 else "star_silver")
    cap_mat = "quartz_marble" if tier <= 1 else ("end_stone_brick" if tier <= 3 else "gold_astrolabe")
    glow_mat = "sea_lantern" if ring_idx % 2 == 0 else "amethyst_glow"

    b.push_group(f"pedestal_body_{slot_idx}", origin=(x, base_y, z))
    b.profile_mesh(
        f"ped_plinth_{slot_idx}",
        (x, base_y, z),
        sides=8,
        rings=[
            (0.0, 4.4),
            (2.4, 4.0),
            (3.6, 2.7),
            (h - 3.4, 2.4),
            (h - 1.6, 4.2),
            (h, 4.5),
        ],
        materials=[body_mat, trim_mat, body_mat, trim_mat, cap_mat],
        caps=("deepslate_tile", glow_mat),
    )
    # Four delicate claw prongs around the offering dish on Tier 2+
    if tier >= 2:
        for k in range(4):
            a = math.radians(45 + k * 90)
            px = x + math.sin(a) * 3.8
            pz = z + math.cos(a) * 3.8
            b.cube(
                f"ped_claw_{slot_idx}_{k}",
                (px, base_y + h + 0.8, pz),
                (1.1, 2.2, 1.1),
                trim_mat,
                rotation=(14.0 * math.cos(a), 0.0, -14.0 * math.sin(a)),
            )
    b.pop_group()
    return (x, base_y + h + 4.4, z)


def add_slot_bone(b: ModelBuilder, slot_idx: int, pos: tuple[float, float, float], tier: int):
    """Root-level slot_{i} bone with a preview_item_* placeholder (stripped by runtime exporter)."""
    sx, sy, sz = pos
    b.push_group(f"slot_{slot_idx}", origin=(sx, sy, sz))
    if slot_idx % 2 == 0:
        # Faceted primordial crystal / star shard
        b.profile_mesh(
            f"preview_item_crystal_{slot_idx}",
            (sx, sy - 2.6, sz),
            sides=6,
            rings=[(0.0, 0.2), (2.4, 2.1), (5.2, 0.2)],
            materials=["preview_crystal", "amethyst_glow"],
            caps=("amethyst_crystal", "amethyst_glow"),
        )
    else:
        # Tilted spirit-iron / star-silver ingot bar
        b.cube(
            f"preview_item_ingot_{slot_idx}",
            (sx, sy, sz),
            (4.6, 1.8, 2.4),
            "preview_ingot",
            "gold_astrolabe" if tier >= 3 else "star_silver",
            rotation=(12.0, 28.0, -8.0),
        )
    b.pop_group()


def add_terraced_base(
    b: ModelBuilder,
    num_rings: int,
    step_y: float,
    tier: int,
    sides: int,
):
    """Build concentric terraced astrolabe discs + 4 walkable cardinal starway ramps."""
    # Outer radii enclosing each ring of pedestals comfortably
    ring_outer = [40.0, 64.0, 88.0, 112.0, 136.0, 158.0]
    for idx in range(num_rings - 1, -1, -1):
        r_out = ring_outer[idx]
        y_top = (num_rings - 1 - idx) * step_y + 3.0
        y_bot = 0.0 if idx == num_rings - 1 else (num_rings - 2 - idx) * step_y + 1.5
        if idx == 0:
            top_mat = "genesis_seal"
            side_mat = "gold_astrolabe" if tier >= 2 else "deepslate_carved"
        elif idx % 2 == 1:
            top_mat = "quartz_marble" if tier <= 2 else "end_stone_brick"
            side_mat = "deepslate_tile" if tier <= 1 else "purpur_brick"
        else:
            top_mat = "deepslate_tile" if tier <= 2 else "obsidian_void"
            side_mat = "deepslate_carved" if tier <= 2 else "gold_astrolabe"

        b.profile_mesh(
            f"terrace_disc_{idx}",
            (0.0, y_bot, 0.0),
            sides=sides,
            rings=[
                (0.0, r_out + 1.5),
                (max(0.8, (y_top - y_bot) * 0.72), r_out + 0.6),
                (y_top - y_bot, r_out - 0.6),
            ],
            materials=[side_mat, "gold_astrolabe" if (tier >= 2 and idx == 0) else side_mat],
            caps=("deepslate_tile", top_mat),
        )

    # Four cardinal starway ramps so players walk smoothly from outer ground to the central seal
    outer_r = ring_outer[num_rings - 1]
    inner_top = (num_rings - 1) * step_y + 3.0
    ramp_w = 13.0 if tier <= 1 else (15.0 if tier <= 3 else 17.0)
    ramp_top = "quartz_marble" if tier <= 3 else "end_stone_brick"
    ramp_side = "deepslate_carved" if tier <= 1 else "purpur_brick"
    if num_rings == 1:
        # T0: single inviting south approach ramp
        b.sloped_ramp_mesh(
            "south_entry_ramp",
            (0.0, 0.0, outer_r + 4.0),
            width=ramp_w,
            length=10.0,
            h_low=0.3,
            h_high=3.0,
            direction="+Z",
            top_mat=ramp_top,
            side_mat=ramp_side,
        )
    else:
        # Four cardinal starways spanning from outer rim up to inner central platform
        span = outer_r - 16.0
        mid_r = 16.0 + span * 0.5
        for d_name, cx, cz in [
            ("+Z", 0.0, mid_r),
            ("-Z", 0.0, -mid_r),
            ("+X", mid_r, 0.0),
            ("-X", -mid_r, 0.0),
        ]:
            b.sloped_ramp_mesh(
                f"starway_ramp_{d_name}",
                (cx, 0.0, cz),
                width=ramp_w,
                length=span + 6.0,
                h_low=1.6,
                h_high=inner_top + 1.0,
                direction=d_name,
                top_mat=ramp_top,
                side_mat=ramp_side,
            )


def add_ring_loop(
    b: ModelBuilder,
    name: str,
    center: tuple[float, float, float],
    radius: float,
    thickness: float,
    height: float,
    sides: int,
    mat: str,
    tilt=(0.0, 0.0, 0.0),
    accent_mat: str | None = None,
):
    """Build a crisp hollow polygonal astrolabe ring using rotated cube segments (clean silhouette, zero z-fight)."""
    cx, cy, cz = center
    seg_len = 2.0 * radius * math.tan(math.pi / sides) + thickness * 0.35
    b.push_group(name, origin=(cx, cy, cz), rotation=tilt)
    for i in range(sides):
        ang = i * math.tau / sides
        px = cx + radius * math.sin(ang)
        pz = cz + radius * math.cos(ang)
        m = accent_mat if (accent_mat and i % 4 == 0) else mat
        b.cube(
            f"{name}_glow_ring_{i}",
            (px, cy, pz),
            (seg_len, height, thickness),
            m,
            rotation=(0.0, math.degrees(ang), 0.0),
        )
    b.pop_group()


def add_floating_core_crystal(b: ModelBuilder, name: str, y_center: float, scale: float, tier: int):
    """Root-level animated central primordial crystal nucleus."""
    b.push_group(name, origin=(0.0, y_center, 0.0))
    b.profile_mesh(
        f"{name}_prism_glow_ring",
        (0.0, y_center - 5.5 * scale, 0.0),
        sides=8,
        rings=[
            (0.0, 0.2),
            (3.2 * scale, 3.0 * scale),
            (5.5 * scale, 4.2 * scale),
            (7.8 * scale, 3.0 * scale),
            (11.0 * scale, 0.2),
        ],
        materials=["amethyst_crystal", "amethyst_glow", "amethyst_glow", "amethyst_crystal"],
        caps=None,
    )
    if tier >= 2:
        # Four orbiting mini diamond shards around the nucleus
        for k in range(4):
            a = k * math.pi * 0.5
            r = 7.2 * scale
            b.cube(
                f"{name}_shard_glow_ring_{k}",
                (r * math.sin(a), y_center, r * math.cos(a)),
                (1.8 * scale, 3.2 * scale, 1.8 * scale),
                "gold_astrolabe" if k % 2 == 0 else "star_silver",
                rotation=(25.0, math.degrees(a), 25.0),
            )
    b.pop_group()


def add_star_spire_tower(
    b: ModelBuilder,
    tag: str,
    x: float,
    base_y: float,
    z: float,
    height: float,
    base_r: float,
    lean_in: float,
    mat: str,
    trim_mat: str,
    glow_mat: str,
    seed: int = 1,
):
    """Build a dramatic inward-leaning celestial obelisk / star spire with glowing crystal crown."""
    dist = max(1.0, math.hypot(x, z))
    tx = -x / dist * lean_in
    tz = -z / dist * lean_in
    # Base plinth
    b.profile_mesh(
        f"{tag}_plinth",
        (x, base_y, z),
        sides=8,
        rings=[(0.0, base_r * 1.25), (6.0, base_r * 1.05), (9.0, base_r * 0.92)],
        materials=["deepslate_carved", trim_mat],
        caps=("deepslate_tile", trim_mat),
    )
    # Main tapered leaning spire (named with crown so upper half doesn't create a solid wall)
    b.spire_mesh(
        f"{tag}_crown_spire",
        (x, base_y + 8.5, z),
        height=height,
        base_r=base_r * 0.88,
        tip_offset=(tx, tz),
        sides=8,
        seed=seed,
        mat=mat,
        cap_mat=trim_mat,
        accent_mat=glow_mat,
        jitter_amp=0.05,
    )
    # Three gilded/silver structural collar bands along the leaning spire (high readability in dark/night)
    for b_idx, frac in enumerate((0.28, 0.56, 0.80)):
        bx = x + tx * frac
        bz = z + tz * frac
        by = base_y + 8.5 + height * frac
        br = base_r * (0.94 - 0.52 * frac)
        b.profile_mesh(
            f"{tag}_crown_band_{b_idx}",
            (bx, by, bz),
            sides=8,
            rings=[(0.0, br * 1.16), (2.4, br * 1.24), (4.2, br * 1.08)],
            materials=[trim_mat, glow_mat if b_idx == 2 else trim_mat],
            caps=(trim_mat, trim_mat),
        )
    # Crown crystal finial at tip
    b.profile_mesh(
        f"{tag}_crown_finial",
        (x + tx, base_y + 8.5 + height + 1.0, z + tz),
        sides=6,
        rings=[(0.0, 0.4), (3.5, base_r * 0.36), (8.5, 0.2)],
        materials=[glow_mat, "amethyst_glow"],
    )


def add_hanging_lantern(
    b: ModelBuilder,
    group_name: str,
    pivot: tuple[float, float, float],
    chain_len: float,
    lantern_mat: str = "warm_lantern",
):
    """Root-level animated swinging hanging lantern."""
    px, py, pz = pivot
    b.push_group(group_name, origin=(px, py, pz))
    b.cube(f"{group_name}_rope_chain", (px, py - chain_len * 0.5, pz), (1.0, chain_len, 1.0), "iron_chain")
    ly = py - chain_len - 2.6
    b.cube(f"{group_name}_roof_cap", (px, ly + 2.4, pz), (4.2, 1.2, 4.2), "deepslate_carved")
    b.cube(f"{group_name}_bloom_lamp", (px, ly, pz), (3.4, 3.8, 3.4), lantern_mat)
    b.cube(f"{group_name}_eave_base", (px, ly - 2.2, pz), (4.0, 1.0, 4.0), "gold_astrolabe")
    b.pop_group()


def add_south_gate(
    b: ModelBuilder,
    tag: str,
    z_pos: float,
    base_y: float,
    half_span: float,
    pillar_h: float,
    tier: int,
):
    """Grand south entrance gate (Torii / Twin Pylons) framing the +Z approach starway."""
    p_mat = "purpur_pillar" if tier <= 3 else "quartz_pillar"
    roof_mat = "purpur_brick" if tier <= 3 else "obsidian_void"
    trim_mat = "gold_astrolabe"
    for side_s, sx in (("l", -half_span), ("r", half_span)):
        b.profile_mesh(
            f"{tag}_pillar_{side_s}",
            (sx, base_y, z_pos),
            sides=8,
            rings=[
                (0.0, 5.2),
                (5.0, 4.4),
                (7.0, 3.4),
                (pillar_h - 4.0, 3.0),
                (pillar_h, 4.6),
            ],
            materials=["deepslate_carved", trim_mat, p_mat, trim_mat],
            caps=("deepslate_tile", trim_mat),
        )
    # Crossbeam & upswept dual-eave roof (named roof/eave so players walk cleanly underneath)
    beam_y = base_y + pillar_h
    b.cube(f"{tag}_eave_beam", (0.0, beam_y + 1.5, z_pos), (half_span * 2.35, 3.2, 5.4), trim_mat, "gold_astrolabe")
    b.cube(f"{tag}_roof_main", (0.0, beam_y + 5.2, z_pos), (half_span * 2.65, 3.6, 8.6), roof_mat, trim_mat)
    if tier >= 4:
        b.cube(f"{tag}_roof_upper", (0.0, beam_y + 9.2, z_pos), (half_span * 2.1, 3.0, 6.4), "purpur_brick", trim_mat)
        # Upswept wing tips
        for side_s, sgn in (("l", -1.0), ("r", 1.0)):
            b.cube(
                f"{tag}_eave_tip_{side_s}",
                (sgn * (half_span * 1.38), beam_y + 7.2, z_pos),
                (6.5, 2.2, 7.2),
                trim_mat,
                rotation=(0.0, 0.0, sgn * 18.0),
            )


def add_eternal_cherry_tree(
    b: ModelBuilder,
    tag: str,
    base_pos: tuple[float, float, float],
    scale: float,
):
    """Asymmetric leaning Eternal Cherry-Wood spirit tree reaching inward over the sanctuary (T4/T5)."""
    bx, by, bz = base_pos
    # Curved Bezier trunk leaning inward toward the center
    dist = max(1.0, math.hypot(bx, bz))
    ix, iz = -bx / dist, -bz / dist
    p0 = (bx, by, bz)
    p1 = (bx + ix * 14.0 * scale, by + 34.0 * scale, bz + iz * 14.0 * scale)
    p2 = (bx + ix * 38.0 * scale, by + 64.0 * scale, bz + iz * 38.0 * scale)
    b.bezier_tube_mesh(
        f"{tag}_trunk_arch",
        p0, p1, p2,
        radius_start=5.5 * scale,
        radius_mid=3.6 * scale,
        radius_end=1.8 * scale,
        segments=10,
        sides=7,
        mat="cherry_bark",
        accent_mat="amethyst_crystal",
        jitter_amp=0.07,
        seed=42,
        cap_ends=True,
    )
    # Secondary sweeping bough
    p1b = (bx + ix * 20.0 * scale - iz * 14.0 * scale, by + 44.0 * scale, bz + iz * 20.0 * scale + ix * 14.0 * scale)
    p2b = (bx + ix * 44.0 * scale - iz * 22.0 * scale, by + 56.0 * scale, bz + iz * 44.0 * scale + ix * 22.0 * scale)
    b.bezier_tube_mesh(
        f"{tag}_bough_arch",
        p1, p1b, p2b,
        radius_start=3.0 * scale,
        radius_mid=2.1 * scale,
        radius_end=1.2 * scale,
        segments=8,
        sides=6,
        mat="cherry_bark",
        jitter_amp=0.06,
        seed=51,
        cap_ends=True,
    )
    # Soft layered sakura blossom clouds (named canopy/bloom so no solid wall collision)
    clouds = [
        (p2[0], p2[1] + 2.0, p2[2], 14.0 * scale, 7.0 * scale),
        (p2[0] - ix * 10.0 * scale + iz * 8.0 * scale, p2[1] - 4.0, p2[2] - iz * 10.0 * scale - ix * 8.0 * scale, 11.0 * scale, 6.0 * scale),
        (p2b[0], p2b[1] + 2.0, p2b[2], 12.5 * scale, 6.5 * scale),
    ]
    for idx, (cx, cy, cz, rad, ht) in enumerate(clouds):
        b.profile_mesh(
            f"{tag}_canopy_bloom_{idx}",
            (cx, cy - ht * 0.4, cz),
            sides=9,
            rings=[
                (0.0, rad * 0.55),
                (ht * 0.45, rad),
                (ht * 0.85, rad * 0.72),
                (ht, rad * 0.25),
            ],
            materials=["cherry_blossom", "cherry_blossom", "amethyst_glow"],
            caps=("cherry_blossom", "cherry_blossom"),
        )


def make_anim_doc(tier: int, length: float, tracks: dict) -> list[dict]:
    return [{"name": "idle", "length": length, "tracks": tracks}]


def register_anim(tracks: dict, b: ModelBuilder, bone_name: str, keyframes: list[dict]):
    assert any(isinstance(n, dict) and n["name"] == bone_name for n in b.outliner), (
        f"Animated bone {bone_name} must be a root bone in outliner"
    )
    tracks[bone_name] = keyframes


# ---------------------------------------------------------------------------
# Tier 0: 源初刻石星盘 (8 pedestals, ~5.0 x 5.0 x 3.2 blocks, idle 6s)
# ---------------------------------------------------------------------------
def build_tier_0():
    b = ModelBuilder(f"{PREFIX}_tier_0", NS, UV)
    length = 6.0
    b.push_group("static_body")
    add_terraced_base(b, num_rings=1, step_y=0.0, tier=0, sides=8)
    # Central low quartz socket pedestal around anchor (0,0,0)
    b.profile_mesh(
        "core_socket_base",
        (0.0, 3.0, 0.0),
        sides=8,
        rings=[(0.0, 9.5), (3.5, 8.2), (6.5, 6.4)],
        materials=["deepslate_carved", "warm_copper"],
        caps=("deepslate_tile", "genesis_seal"),
    )
    # Asymmetric NW bronze astrolabe arc arm (iconic silhouette anchor)
    b.bezier_tube_mesh(
        "nw_astrolabe_arch",
        (-28.0, 3.0, -24.0),
        (-36.0, 30.0, -28.0),
        (-14.0, 44.0, -12.0),
        radius_start=2.8,
        radius_mid=2.0,
        radius_end=1.3,
        segments=8,
        sides=6,
        mat="warm_copper",
        accent_mat="gold_astrolabe",
        jitter_amp=0.03,
        cap_ends=True,
    )
    b.profile_mesh(
        "nw_tip_crown",
        (-14.0, 42.5, -12.0),
        sides=6,
        rings=[(0.0, 0.3), (2.2, 2.0), (4.6, 0.3)],
        materials=["amethyst_crystal", "amethyst_glow"],
    )
    # Asymmetric NE iron-post for hanging warm lantern
    b.cube("ne_lantern_post", (27.0, 20.0, -24.0), (2.8, 34.0, 2.8), "deepslate_carved", "warm_copper")
    b.cube("ne_lantern_arm_eave", (23.0, 36.0, -21.0), (10.0, 2.0, 2.2), "warm_copper", rotation=(0.0, -32.0, 0.0))

    raw_slots = ring_positions(1, base_y=3.0, step_y=0.0)
    slots = []
    for i, (x, sy, z, ri) in enumerate(raw_slots):
        slots.append(add_pedestal(b, i, x, sy, z, tier=0, ring_idx=ri))
    b.pop_group()

    verify_slot_cells(slots, tier=0, expected=8)

    # Animated root bones
    add_floating_core_crystal(b, "t0_core_crystal", y_center=21.0, scale=1.0, tier=0)
    add_ring_loop(b, "t0_copper_ring", (0.0, 21.0, 0.0), radius=12.5, thickness=1.5, height=2.0, sides=12, mat="warm_copper", tilt=(18.0, 0.0, -12.0), accent_mat="gold_astrolabe")
    add_hanging_lantern(b, "t0_lantern_swing", (19.5, 35.0, -18.5), chain_len=5.5, lantern_mat="warm_lantern")
    for i, pos in enumerate(slots):
        add_slot_bone(b, i, pos, tier=0)

    animators = {}
    register_anim(animators, b, "t0_core_crystal", make_float_spin_track(NS, "t0/core", length, bob=2.2, spin_deg=360.0))
    register_anim(animators, b, "t0_copper_ring", make_float_spin_track(NS, "t0/ring", length, bob=1.4, spin_deg=-360.0, tilt_x=18.0, tilt_z=-12.0))
    register_anim(animators, b, "t0_lantern_swing", make_sway_track(NS, "t0/lan", length, amp_x=4.5, amp_z=3.0))
    for i in range(len(slots)):
        register_anim(animators, b, f"slot_{i}", make_slot_idle_track(NS, f"t0/s{i}", length, bob=1.3, phase_idx=i))

    return b, slots, make_anim_doc(0, length, animators)


# ---------------------------------------------------------------------------
# Tier 1: 二重炼成浑天坛 (16 pedestals, ~8.0 x 8.0 x 5.2 blocks, idle 8s)
# ---------------------------------------------------------------------------
def build_tier_1():
    b = ModelBuilder(f"{PREFIX}_tier_1", NS, UV)
    length = 8.0
    b.push_group("static_body")
    add_terraced_base(b, num_rings=2, step_y=3.0, tier=1, sides=12)
    b.profile_mesh(
        "core_socket_base",
        (0.0, 6.0, 0.0),
        sides=12,
        rings=[(0.0, 11.0), (4.0, 9.2), (7.5, 7.2)],
        materials=["quartz_pillar", "gold_astrolabe"],
        caps=("deepslate_tile", "genesis_seal"),
    )
    # NW copper-banded amethyst sundial spire
    add_star_spire_tower(b, "t1_nw_sundial", -46.0, 3.0, -46.0, height=58.0, base_r=6.8, lean_in=9.0, mat="quartz_pillar", trim_mat="warm_copper", glow_mat="amethyst_crystal", seed=11)
    # SE asymmetric measuring arc + lantern post
    b.bezier_tube_mesh(
        "t1_se_arc_arch",
        (48.0, 3.0, 44.0),
        (56.0, 42.0, 48.0),
        (26.0, 64.0, 24.0),
        radius_start=3.4,
        radius_mid=2.5,
        radius_end=1.6,
        segments=9,
        sides=6,
        mat="warm_copper",
        accent_mat="gold_astrolabe",
        jitter_amp=0.03,
        cap_ends=True,
    )
    # NE & SW low corner sea-lantern beacons
    for tag, bx, bz in (("ne", 48.0, -44.0), ("sw", -48.0, 44.0)):
        b.profile_mesh(
            f"t1_beacon_{tag}",
            (bx, 3.0, bz),
            sides=8,
            rings=[(0.0, 4.6), (12.0, 3.4), (16.0, 4.2)],
            materials=["deepslate_carved", "warm_copper"],
            caps=("deepslate_tile", "sea_lantern"),
        )
        b.cube(f"t1_beacon_lamp_{tag}", (bx, 22.0, bz), (4.2, 5.2, 4.2), "sea_lantern")

    raw_slots = ring_positions(2, base_y=3.0, step_y=3.0)
    slots = []
    for i, (x, sy, z, ri) in enumerate(raw_slots):
        slots.append(add_pedestal(b, i, x, sy, z, tier=1, ring_idx=ri))
    b.pop_group()

    verify_slot_cells(slots, tier=1, expected=16)

    add_floating_core_crystal(b, "t1_core_crystal", y_center=26.0, scale=1.2, tier=1)
    add_ring_loop(b, "t1_ring_inner", (0.0, 26.0, 0.0), radius=15.0, thickness=1.6, height=2.2, sides=16, mat="gold_astrolabe", tilt=(24.0, 0.0, 14.0), accent_mat="amethyst_glow")
    add_ring_loop(b, "t1_ring_outer", (0.0, 26.0, 0.0), radius=20.0, thickness=1.8, height=2.4, sides=16, mat="warm_copper", tilt=(-22.0, 0.0, 18.0), accent_mat="sea_lantern")
    add_hanging_lantern(b, "t1_se_lantern", (26.0, 62.5, 24.0), chain_len=8.0, lantern_mat="sea_lantern")
    for i, pos in enumerate(slots):
        add_slot_bone(b, i, pos, tier=1)

    animators = {}
    register_anim(animators, b, "t1_core_crystal", make_float_spin_track(NS, "t1/core", length, bob=2.5, spin_deg=360.0))
    register_anim(animators, b, "t1_ring_inner", make_float_spin_track(NS, "t1/ri", length, bob=1.6, spin_deg=360.0, tilt_x=24.0, tilt_z=14.0))
    register_anim(animators, b, "t1_ring_outer", make_float_spin_track(NS, "t1/ro", length, bob=1.2, spin_deg=-360.0, tilt_x=-22.0, tilt_z=18.0))
    register_anim(animators, b, "t1_se_lantern", make_sway_track(NS, "t1/lan", length, amp_x=4.0, amp_z=3.0))
    for i in range(len(slots)):
        register_anim(animators, b, f"slot_{i}", make_slot_idle_track(NS, f"t1/s{i}", length, bob=1.4, phase_idx=i))

    return b, slots, make_anim_doc(1, length, animators)


# ---------------------------------------------------------------------------
# Tier 2: 紫晶三环星象台 (24 pedestals, ~11.4 x 11.4 x 7.6 blocks, idle 10s)
# ---------------------------------------------------------------------------
def build_tier_2():
    b = ModelBuilder(f"{PREFIX}_tier_2", NS, UV)
    length = 10.0
    b.push_group("static_body")
    add_terraced_base(b, num_rings=3, step_y=2.8, tier=2, sides=12)
    b.profile_mesh(
        "core_socket_base",
        (0.0, 8.6, 0.0),
        sides=12,
        rings=[(0.0, 12.0), (4.5, 10.0), (8.0, 8.0)],
        materials=["purpur_pillar", "gold_astrolabe"],
        caps=("deepslate_tile", "genesis_seal"),
    )
    # South twin-pylon purpur & gold entrance gate
    add_south_gate(b, "t2_south_gate", z_pos=86.0, base_y=3.0, half_span=15.0, pillar_h=44.0, tier=2)

    # Diagonal SW-NE sweeping Bezier purpur-gold sky arches (wide open sky-well at center!)
    for tag, sx, sz, ex, ez in (
        ("sw", -72.0, 62.0, -24.0, 22.0),
        ("ne", 72.0, -62.0, 24.0, -22.0),
    ):
        b.bezier_tube_mesh(
            f"t2_sky_arch_{tag}",
            (sx, 3.0, sz),
            (sx * 0.92, 82.0, sz * 0.92),
            (ex, 108.0, ez),
            radius_start=4.8,
            radius_mid=3.6,
            radius_end=2.4,
            segments=10,
            sides=7,
            mat="purpur_brick",
            accent_mat="gold_astrolabe",
            jitter_amp=0.03,
            cap_ends=True,
        )

    # NW amethyst observatory spire
    add_star_spire_tower(b, "t2_nw_spire", -66.0, 3.0, -66.0, height=84.0, base_r=8.2, lean_in=14.0, mat="purpur_pillar", trim_mat="gold_astrolabe", glow_mat="amethyst_crystal", seed=21)
    # SE companion shorter spire
    add_star_spire_tower(b, "t2_se_spire", 66.0, 3.0, 60.0, height=58.0, base_r=6.8, lean_in=10.0, mat="end_stone_brick", trim_mat="gold_astrolabe", glow_mat="sea_lantern", seed=22)

    raw_slots = ring_positions(3, base_y=3.0, step_y=2.8)
    slots = []
    for i, (x, sy, z, ri) in enumerate(raw_slots):
        slots.append(add_pedestal(b, i, x, sy, z, tier=2, ring_idx=ri))
    b.pop_group()

    verify_slot_cells(slots, tier=2, expected=24)

    add_floating_core_crystal(b, "t2_core_crystal", y_center=34.0, scale=1.4, tier=2)
    add_ring_loop(b, "t2_ring_inner", (0.0, 34.0, 0.0), radius=19.0, thickness=1.9, height=2.6, sides=16, mat="gold_astrolabe", tilt=(26.0, 0.0, -18.0), accent_mat="amethyst_glow")
    add_ring_loop(b, "t2_ring_outer", (0.0, 34.0, 0.0), radius=25.5, thickness=2.1, height=2.8, sides=18, mat="purpur_brick", tilt=(-22.0, 0.0, 24.0), accent_mat="gold_astrolabe")
    add_hanging_lantern(b, "t2_gate_chime", (0.0, 46.5, 86.0), chain_len=7.5, lantern_mat="amethyst_glow")
    for i, pos in enumerate(slots):
        add_slot_bone(b, i, pos, tier=2)

    animators = {}
    register_anim(animators, b, "t2_core_crystal", make_float_spin_track(NS, "t2/core", length, bob=2.8, spin_deg=360.0))
    register_anim(animators, b, "t2_ring_inner", make_float_spin_track(NS, "t2/ri", length, bob=1.8, spin_deg=360.0, tilt_x=26.0, tilt_z=-18.0))
    register_anim(animators, b, "t2_ring_outer", make_float_spin_track(NS, "t2/ro", length, bob=1.4, spin_deg=-360.0, tilt_x=-22.0, tilt_z=24.0))
    register_anim(animators, b, "t2_gate_chime", make_sway_track(NS, "t2/chime", length, amp_x=4.5, amp_z=3.5))
    for i in range(len(slots)):
        register_anim(animators, b, f"slot_{i}", make_slot_idle_track(NS, f"t2/s{i}", length, bob=1.5, phase_idx=i))

    return b, slots, make_anim_doc(2, length, animators)


# ---------------------------------------------------------------------------
# Tier 3: 四重奥术创世浑天阁 (32 pedestals, ~14.4 x 14.4 x 10.6 blocks, idle 12s)
# ---------------------------------------------------------------------------
def build_tier_3():
    b = ModelBuilder(f"{PREFIX}_tier_3", NS, UV)
    length = 12.0
    b.push_group("static_body")
    add_terraced_base(b, num_rings=4, step_y=2.5, tier=3, sides=16)
    b.profile_mesh(
        "core_socket_base",
        (0.0, 10.5, 0.0),
        sides=16,
        rings=[(0.0, 13.0), (5.0, 11.0), (9.0, 8.8)],
        materials=["obsidian_void", "star_silver"],
        caps=("deepslate_tile", "genesis_seal"),
    )
    add_south_gate(b, "t3_south_gate", z_pos=110.0, base_y=3.0, half_span=17.0, pillar_h=52.0, tier=3)

    # Asymmetric triad of tall obsidian-purpur star spires (NW tallest, NE & SW flanking)
    add_star_spire_tower(b, "t3_nw_grand_spire", -82.0, 3.0, -82.0, height=134.0, base_r=10.5, lean_in=20.0, mat="obsidian_void", trim_mat="gold_astrolabe", glow_mat="amethyst_glow", seed=31)
    add_star_spire_tower(b, "t3_ne_spire", 84.0, 3.0, -76.0, height=96.0, base_r=8.5, lean_in=15.0, mat="purpur_pillar", trim_mat="star_silver", glow_mat="sea_lantern", seed=32)
    add_star_spire_tower(b, "t3_sw_spire", -84.0, 3.0, 76.0, height=88.0, base_r=8.2, lean_in=14.0, mat="purpur_pillar", trim_mat="gold_astrolabe", glow_mat="amethyst_crystal", seed=33)

    # Three sweeping celestial energy ribs grounded solidly at spire plinths up to the wide open central crown
    for tag, sx, sz in (("nw", -82.0, -82.0), ("ne", 84.0, -76.0), ("sw", -84.0, 76.0)):
        dist = math.hypot(sx, sz)
        ex, ez = sx / dist * 34.0, sz / dist * 34.0
        b.bezier_tube_mesh(
            f"t3_rib_arch_{tag}",
            (sx * 0.96, 3.0, sz * 0.96),
            (sx * 0.78, 108.0, sz * 0.78),
            (ex, 134.0, ez),
            radius_start=4.2,
            radius_mid=3.2,
            radius_end=2.2,
            segments=10,
            sides=7,
            mat="star_silver",
            accent_mat="gold_astrolabe",
            jitter_amp=0.03,
            cap_ends=True,
        )

    raw_slots = ring_positions(4, base_y=3.0, step_y=2.5)
    slots = []
    for i, (x, sy, z, ri) in enumerate(raw_slots):
        slots.append(add_pedestal(b, i, x, sy, z, tier=3, ring_idx=ri))
    b.pop_group()

    verify_slot_cells(slots, tier=3, expected=32)

    add_floating_core_crystal(b, "t3_core_crystal", y_center=44.0, scale=1.6, tier=3)
    add_ring_loop(b, "t3_ring_a", (0.0, 44.0, 0.0), radius=22.0, thickness=2.0, height=2.8, sides=18, mat="star_silver", tilt=(28.0, 0.0, -20.0), accent_mat="amethyst_glow")
    add_ring_loop(b, "t3_ring_b", (0.0, 44.0, 0.0), radius=29.5, thickness=2.2, height=3.0, sides=20, mat="gold_astrolabe", tilt=(-24.0, 0.0, 26.0), accent_mat="purple_glass")
    add_ring_loop(b, "t3_sky_crown", (0.0, 134.0, 0.0), radius=36.0, thickness=2.8, height=4.0, sides=24, mat="gold_astrolabe", tilt=(6.0, 0.0, -4.0), accent_mat="amethyst_glow")
    add_hanging_lantern(b, "t3_gate_lan_l", (-9.0, 54.0, 110.0), chain_len=8.0, lantern_mat="sea_lantern")
    add_hanging_lantern(b, "t3_gate_lan_r", (9.0, 54.0, 110.0), chain_len=8.0, lantern_mat="sea_lantern")
    for i, pos in enumerate(slots):
        add_slot_bone(b, i, pos, tier=3)

    animators = {}
    register_anim(animators, b, "t3_core_crystal", make_float_spin_track(NS, "t3/core", length, bob=3.0, spin_deg=360.0))
    register_anim(animators, b, "t3_ring_a", make_float_spin_track(NS, "t3/ra", length, bob=2.0, spin_deg=360.0, tilt_x=28.0, tilt_z=-20.0))
    register_anim(animators, b, "t3_ring_b", make_float_spin_track(NS, "t3/rb", length, bob=1.6, spin_deg=-360.0, tilt_x=-24.0, tilt_z=26.0))
    register_anim(animators, b, "t3_sky_crown", make_float_spin_track(NS, "t3/crown", length, bob=2.4, spin_deg=360.0, tilt_x=6.0, tilt_z=-4.0))
    register_anim(animators, b, "t3_gate_lan_l", make_sway_track(NS, "t3/ll", length, amp_x=4.0, amp_z=2.8))
    register_anim(animators, b, "t3_gate_lan_r", make_sway_track(NS, "t3/lr", length, amp_x=4.0, amp_z=2.8, phase_flip=True))
    for i in range(len(slots)):
        register_anim(animators, b, f"slot_{i}", make_slot_idle_track(NS, f"t3/s{i}", length, bob=1.5, phase_idx=i))

    return b, slots, make_anim_doc(3, length, animators)


# ---------------------------------------------------------------------------
# Tier 4: 五环太初星穹圣殿 (40 pedestals, ~17.4 x 17.4 x 13.6 blocks, idle 14s)
# ---------------------------------------------------------------------------
def build_tier_4():
    b = ModelBuilder(f"{PREFIX}_tier_4", NS, UV)
    length = 14.0
    b.push_group("static_body")
    add_terraced_base(b, num_rings=5, step_y=2.4, tier=4, sides=16)
    b.profile_mesh(
        "core_socket_base",
        (0.0, 12.6, 0.0),
        sides=16,
        rings=[(0.0, 14.5), (5.5, 12.2), (10.0, 9.6)],
        materials=["obsidian_void", "gold_astrolabe"],
        caps=("deepslate_tile", "genesis_seal"),
    )
    add_south_gate(b, "t4_south_gate", z_pos=134.0, base_y=3.0, half_span=20.0, pillar_h=60.0, tier=4)

    # Outer broken colonnade arcs on NW & NE quadrants
    for q_idx, deg in enumerate([130, 152, 208, 230]):
        rad = math.radians(deg)
        px, pz = 132.0 * math.sin(rad), 132.0 * math.cos(rad)
        b.profile_mesh(
            f"t4_colonnade_{q_idx}",
            (px, 3.0, pz),
            sides=8,
            rings=[(0.0, 5.0), (5.0, 4.0), (48.0, 3.6), (52.0, 4.8)],
            materials=["deepslate_carved", "quartz_pillar", "gold_astrolabe"],
            caps=("deepslate_tile", "amethyst_glow"),
        )

    # West tall star-calendar tower & NW grand obelisk
    add_star_spire_tower(b, "t4_nw_spire", -98.0, 3.0, -96.0, height=168.0, base_r=11.5, lean_in=24.0, mat="obsidian_void", trim_mat="gold_astrolabe", glow_mat="amethyst_glow", seed=41)
    add_star_spire_tower(b, "t4_ne_spire", 98.0, 3.0, -96.0, height=132.0, base_r=9.8, lean_in=18.0, mat="purpur_pillar", trim_mat="star_silver", glow_mat="sea_lantern", seed=42)
    add_star_spire_tower(b, "t4_sw_spire", -102.0, 3.0, 88.0, height=118.0, base_r=9.2, lean_in=16.0, mat="end_stone_brick", trim_mat="gold_astrolabe", glow_mat="amethyst_crystal", seed=43)

    # East asymmetric Eternal Cherry-Wood spirit tree leaning gracefully over the sanctuary
    add_eternal_cherry_tree(b, "t4_eternal_cherry", (102.0, 3.0, 76.0), scale=1.35)

    # Four soaring golden sky-arches grounded on corner stone abutments framing a wide 5.5-block zenith oculus
    for tag, sx, sz in (("nw", -98.0, -96.0), ("ne", 98.0, -96.0), ("sw", -102.0, 88.0), ("se", 96.0, 88.0)):
        dist = math.hypot(sx, sz)
        ex, ez = sx / dist * 42.0, sz / dist * 42.0
        b.profile_mesh(
            f"t4_arch_foot_{tag}",
            (sx * 0.96, 3.0, sz * 0.96),
            sides=8,
            rings=[(0.0, 6.2), (8.0, 5.2), (12.0, 4.4)],
            materials=["deepslate_carved", "gold_astrolabe"],
            caps=("deepslate_tile", "gold_astrolabe"),
        )
        b.bezier_tube_mesh(
            f"t4_sky_arch_{tag}",
            (sx * 0.96, 8.0, sz * 0.96),
            (sx * 0.74, 144.0, sz * 0.74),
            (ex, 174.0, ez),
            radius_start=4.8,
            radius_mid=3.6,
            radius_end=2.5,
            segments=10,
            sides=7,
            mat="gold_astrolabe",
            accent_mat="purple_glass",
            jitter_amp=0.03,
            cap_ends=True,
        )

    raw_slots = ring_positions(5, base_y=3.0, step_y=2.4)
    slots = []
    for i, (x, sy, z, ri) in enumerate(raw_slots):
        slots.append(add_pedestal(b, i, x, sy, z, tier=4, ring_idx=ri))
    b.pop_group()

    verify_slot_cells(slots, tier=4, expected=40)

    add_floating_core_crystal(b, "t4_core_crystal", y_center=52.0, scale=1.8, tier=4)
    add_ring_loop(b, "t4_ring_a", (0.0, 52.0, 0.0), radius=26.0, thickness=2.2, height=3.0, sides=20, mat="star_silver", tilt=(28.0, 0.0, -22.0), accent_mat="amethyst_glow")
    add_ring_loop(b, "t4_ring_b", (0.0, 52.0, 0.0), radius=35.0, thickness=2.4, height=3.2, sides=24, mat="gold_astrolabe", tilt=(-25.0, 0.0, 28.0), accent_mat="purple_glass")
    add_ring_loop(b, "t4_zodiac_wheel", (0.0, 174.0, 0.0), radius=46.0, thickness=3.4, height=4.6, sides=24, mat="gold_astrolabe", tilt=(10.0, 0.0, -8.0), accent_mat="amethyst_glow")
    add_hanging_lantern(b, "t4_gate_bell", (0.0, 61.5, 134.0), chain_len=9.0, lantern_mat="amethyst_glow")
    for i, pos in enumerate(slots):
        add_slot_bone(b, i, pos, tier=4)

    animators = {}
    register_anim(animators, b, "t4_core_crystal", make_float_spin_track(NS, "t4/core", length, bob=3.4, spin_deg=360.0))
    register_anim(animators, b, "t4_ring_a", make_float_spin_track(NS, "t4/ra", length, bob=2.2, spin_deg=360.0, tilt_x=28.0, tilt_z=-22.0))
    register_anim(animators, b, "t4_ring_b", make_float_spin_track(NS, "t4/rb", length, bob=1.8, spin_deg=-360.0, tilt_x=-25.0, tilt_z=28.0))
    register_anim(animators, b, "t4_zodiac_wheel", make_float_spin_track(NS, "t4/zodiac", length, bob=2.8, spin_deg=360.0, tilt_x=10.0, tilt_z=-8.0))
    register_anim(animators, b, "t4_gate_bell", make_sway_track(NS, "t4/bell", length, amp_x=4.5, amp_z=3.0))
    for i in range(len(slots)):
        register_anim(animators, b, f"slot_{i}", make_slot_idle_track(NS, f"t4/s{i}", length, bob=1.6, phase_idx=i))

    return b, slots, make_anim_doc(4, length, animators)


# ---------------------------------------------------------------------------
# Tier 5: 源初造化万象天仪 (48 pedestals, ~20.0 x 20.0 x 16.5 blocks, idle 16s)
# ---------------------------------------------------------------------------
def build_tier_5():
    b = ModelBuilder(f"{PREFIX}_tier_5", NS, UV)
    length = 16.0
    b.push_group("static_body")
    add_terraced_base(b, num_rings=6, step_y=2.2, tier=5, sides=20)
    b.profile_mesh(
        "core_socket_base",
        (0.0, 14.0, 0.0),
        sides=20,
        rings=[(0.0, 16.0), (6.0, 13.5), (11.0, 10.6)],
        materials=["obsidian_void", "gold_astrolabe"],
        caps=("deepslate_tile", "genesis_seal"),
    )

    # Grand South Twin-Pylon Heaven Gate
    add_south_gate(b, "t5_south_gate", z_pos=156.0, base_y=3.0, half_span=23.0, pillar_h=68.0, tier=5)

    # Asymmetric Five-Pivot Celestial Towers
    # 1. NW Sovereign Star-Pivot Tower (tallest landmark, ~16 blocks)
    add_star_spire_tower(b, "t5_nw_sovereign", -114.0, 3.0, -112.0, height=212.0, base_r=13.0, lean_in=28.0, mat="obsidian_void", trim_mat="gold_astrolabe", glow_mat="amethyst_glow", seed=51)
    # 2. NE Dual-Column Star-Bell Tower
    add_star_spire_tower(b, "t5_ne_belltower", 114.0, 3.0, -112.0, height=166.0, base_r=11.0, lean_in=22.0, mat="purpur_pillar", trim_mat="star_silver", glow_mat="sea_lantern", seed=52)
    # 3. SW Leaning Obsidian Astrolabe Tower
    add_star_spire_tower(b, "t5_sw_astrolabe", -118.0, 3.0, 102.0, height=148.0, base_r=10.5, lean_in=20.0, mat="obsidian_void", trim_mat="star_silver", glow_mat="purple_glass", seed=53)
    # 4. N Axial Sentinel Obelisk
    add_star_spire_tower(b, "t5_n_sentinel", 0.0, 3.0, -156.0, height=136.0, base_r=9.8, lean_in=16.0, mat="quartz_pillar", trim_mat="gold_astrolabe", glow_mat="amethyst_crystal", seed=54)
    # 5. SE Grand Eternal Cherry-Wood World-Branch sweeping into the sanctuary
    add_eternal_cherry_tree(b, "t5_eternal_cherry", (118.0, 3.0, 96.0), scale=1.75)

    # Six soaring celestial dome ribs grounded on outer perimeter abutments framing a massive 7-block open sky-oculus
    rib_angles = [35, 95, 145, 215, 265, 325]
    for idx, deg in enumerate(rib_angles):
        rad = math.radians(deg)
        sx, sz = 152.0 * math.sin(rad), 152.0 * math.cos(rad)
        ex, ez = 54.0 * math.sin(rad), 54.0 * math.cos(rad)
        b.profile_mesh(
            f"t5_rib_foot_{idx}",
            (sx, 3.0, sz),
            sides=8,
            rings=[(0.0, 6.8), (10.0, 5.6), (14.0, 4.8)],
            materials=["obsidian_void", "gold_astrolabe"],
            caps=("deepslate_tile", "gold_astrolabe"),
        )
        b.bezier_tube_mesh(
            f"t5_dome_rib_arch_{idx}",
            (sx, 10.0, sz),
            (sx * 0.74, 176.0, sz * 0.74),
            (ex, 212.0, ez),
            radius_start=5.2,
            radius_mid=3.8,
            radius_end=2.8,
            segments=10,
            sides=7,
            mat="gold_astrolabe" if idx % 2 == 0 else "purpur_brick",
            accent_mat="star_silver",
            jitter_amp=0.03,
            cap_ends=True,
        )

    raw_slots = ring_positions(6, base_y=3.0, step_y=2.2)
    slots = []
    for i, (x, sy, z, ri) in enumerate(raw_slots):
        slots.append(add_pedestal(b, i, x, sy, z, tier=5, ring_idx=ri))
    b.pop_group()

    verify_slot_cells(slots, tier=5, expected=48)

    # Animated celestial machinery (all root bones)
    add_floating_core_crystal(b, "t5_core_crystal", y_center=62.0, scale=2.1, tier=5)
    add_ring_loop(b, "t5_inner_armillary", (0.0, 62.0, 0.0), radius=30.0, thickness=2.4, height=3.4, sides=24, mat="star_silver", tilt=(30.0, 0.0, -24.0), accent_mat="amethyst_glow")
    add_ring_loop(b, "t5_mid_armillary", (0.0, 62.0, 0.0), radius=42.0, thickness=2.8, height=3.8, sides=24, mat="gold_astrolabe", tilt=(-26.0, 0.0, 30.0), accent_mat="purple_glass")
    add_ring_loop(b, "t5_grand_zodiac_outer", (0.0, 212.0, 0.0), radius=60.0, thickness=4.0, height=5.4, sides=28, mat="gold_astrolabe", tilt=(8.0, 0.0, -6.0), accent_mat="amethyst_glow")
    add_ring_loop(b, "t5_grand_zodiac_inner", (0.0, 212.0, 0.0), radius=48.0, thickness=3.0, height=4.0, sides=24, mat="star_silver", tilt=(-10.0, 0.0, 8.0), accent_mat="sea_lantern")
    add_hanging_lantern(b, "t5_gate_bell", (0.0, 69.5, 156.0), chain_len=10.5, lantern_mat="amethyst_glow")
    add_hanging_lantern(b, "t5_gate_lan_l", (-12.5, 69.5, 156.0), chain_len=8.0, lantern_mat="sea_lantern")
    add_hanging_lantern(b, "t5_gate_lan_r", (12.5, 69.5, 156.0), chain_len=8.0, lantern_mat="sea_lantern")
    for i, pos in enumerate(slots):
        add_slot_bone(b, i, pos, tier=5)

    animators = {}
    register_anim(animators, b, "t5_core_crystal", make_float_spin_track(NS, "t5/core", length, bob=3.8, spin_deg=360.0))
    register_anim(animators, b, "t5_inner_armillary", make_float_spin_track(NS, "t5/ia", length, bob=2.4, spin_deg=360.0, tilt_x=30.0, tilt_z=-24.0))
    register_anim(animators, b, "t5_mid_armillary", make_float_spin_track(NS, "t5/ma", length, bob=2.0, spin_deg=-360.0, tilt_x=-26.0, tilt_z=30.0))
    register_anim(animators, b, "t5_grand_zodiac_outer", make_float_spin_track(NS, "t5/zo", length, bob=3.2, spin_deg=360.0, tilt_x=8.0, tilt_z=-6.0))
    register_anim(animators, b, "t5_grand_zodiac_inner", make_float_spin_track(NS, "t5/zi", length, bob=2.6, spin_deg=-360.0, tilt_x=-10.0, tilt_z=8.0))
    register_anim(animators, b, "t5_gate_bell", make_sway_track(NS, "t5/bell", length, amp_x=4.2, amp_z=2.8))
    register_anim(animators, b, "t5_gate_lan_l", make_sway_track(NS, "t5/ll", length, amp_x=4.5, amp_z=3.0))
    register_anim(animators, b, "t5_gate_lan_r", make_sway_track(NS, "t5/lr", length, amp_x=4.5, amp_z=3.0, phase_flip=True))
    for i in range(len(slots)):
        register_anim(animators, b, f"slot_{i}", make_slot_idle_track(NS, f"t5/s{i}", length, bob=1.6, phase_idx=i))

    return b, slots, make_anim_doc(5, length, animators)


# ---------------------------------------------------------------------------
# 6-Tier Slot Map (2x3 grid) and 6-Tier Lineup Builder + Preview
# ---------------------------------------------------------------------------
def draw_text(draw: ImageDraw.ImageDraw, xy: tuple[int, int], text: str, fill, font_size: int = 13):
    try:
        font = ImageFont.truetype("arial.ttf", font_size)
    except Exception:
        font = ImageFont.load_default()
    draw.text(xy, text, fill=fill, font=font)


def render_6tier_slot_map(titles: list[str], all_slots: list[list[tuple[float, float, float]]], out_path: Path):
    cw, ch = 400, 400
    cols, rows = 3, 2
    sheet = Image.new("RGB", (cw * cols + 16, ch * rows + 56), (18, 17, 28))
    draw = ImageDraw.Draw(sheet)
    draw_text(
        draw,
        (16, 12),
        "ZAOHUA ORRERY (gensokyou:zaohua_circle) — T0~T5 Pedestal Slot Map (8 / 16 / 24 / 32 / 40 / 48)",
        (240, 232, 255),
        font_size=16,
    )
    ring_colors = [
        (236, 186, 86),
        (146, 224, 240),
        (212, 138, 246),
        (158, 238, 168),
        (246, 164, 196),
        (252, 224, 146),
    ]
    for tier in range(6):
        r = tier // cols
        c = tier % cols
        tile = Image.new("RGB", (cw, ch), (24, 22, 36))
        td = ImageDraw.Draw(tile)
        slots = all_slots[tier]
        max_extent = max(48.0, max(max(abs(p[0]), abs(p[2])) for p in slots) + 22.0)
        scale = (cw * 0.42) / max_extent
        cx, cy = cw // 2, ch // 2 + 12

        # Grid & concentric ring guides
        for k in range(tier + 1):
            rr = int(RING_RADII[k] * scale)
            td.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], outline=(58, 54, 82), width=1)
        # Cardinal starways
        td.line([(cx, 38), (cx, ch - 14)], fill=(48, 46, 72), width=1)
        td.line([(16, cy), (cw - 16, cy)], fill=(48, 46, 72), width=1)
        draw_text(td, (cx - 10, ch - 20), "+Z S", (170, 166, 200), font_size=11)
        draw_text(td, (cx - 10, 34), "-Z N", (170, 166, 200), font_size=11)

        # Core anchor
        td.ellipse([cx - 8, cy - 8, cx + 8, cy + 8], fill=(182, 118, 246), outline=(255, 255, 255))

        for i, (sx, sy, sz) in enumerate(slots):
            px = int(cx + sx * scale)
            py = int(cy + sz * scale)
            col = ring_colors[min(5, i // 8)]
            rad = 9 if tier <= 2 else (7 if tier <= 4 else 6)
            td.ellipse([px - rad, py - rad, px + rad, py + rad], fill=col, outline=(255, 255, 255))
            draw_text(td, (px - (5 if i >= 10 else 3), py - 5), str(i), (16, 14, 24), font_size=9 if tier >= 3 else 11)

        draw_text(td, (10, 8), titles[tier], (238, 230, 252), font_size=13)
        sheet.paste(tile, (c * (cw + 4) + 4, r * (ch + 4) + 48))

    sheet.save(out_path)


def build_6tier_lineup(docs: list[dict], titles: list[str], atlas_np: np.ndarray, atlas_b64: str):
    # True 1:1 scale X-offsets so all 6 tiers stand side-by-side without overlapping
    offsets = [-520.0, -405.0, -245.0, -35.0, 225.0, 535.0]
    all_faces = []
    lineup_builder = ModelBuilder(f"{PREFIX}_all_tiers_lineup", NS, {})
    for idx, (doc, ox) in enumerate(zip(docs, offsets)):
        all_faces.extend(extract_scene_faces(doc, hide_preview=False, offset=(ox, 0.0, 0.0)))
        g = {
            "name": f"tier_{idx}",
            "origin": [ox, 0.0, 0.0],
            "rotation": [0.0, 0.0, 0.0],
            "color": idx % 8,
            "uuid": make_uid(NS, f"lineup/tier_{idx}"),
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
            new_id = make_uid(NS, f"lineup/t{idx}/{e['uuid']}")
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
                    ng["uuid"] = make_uid(NS, f"lineup/t{idx}/g/{n['uuid']}")
                    ng["origin"] = [round(ng["origin"][0] + ox, 4), ng["origin"][1], ng["origin"][2]]
                    ng["children"] = clone_nodes(n.get("children", []))
                    res.append(ng)
                else:
                    res.append(remap[n])
            return res

        g["children"] = clone_nodes(doc["outliner"])
        lineup_builder.outliner.append(g)

    lineup_doc = make_bbmodel_doc(lineup_builder, f"{PREFIX}_atlas.png", atlas_b64, [])
    (OUT / f"{PREFIX}_all_tiers_lineup.bbmodel").write_text(
        json.dumps(lineup_doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8"
    )

    pw, ph = 420, 340
    tiles = []
    for idx, doc in enumerate(docs):
        f = extract_scene_faces(doc, hide_preview=False)
        pts = np.vstack([p for p, _ in f])
        mid = (pts.min(axis=0) + pts.max(axis=0)) * 0.5
        span = float(max(pts.max(axis=0) - pts.min(axis=0)) * 1.15)
        tiles.append(render_view(f, atlas_np, pw, ph, mid, span, 28, 22, titles[idx], BG_RGB))

    pano_w = pw * 3 + 8
    pano_h = 460
    pano = render_view(
        all_faces,
        atlas_np,
        pano_w,
        pano_h,
        center=(15.0, 96.0, 0.0),
        span=760.0,
        yaw_deg=14,
        pitch_deg=18,
        label="ZAOHUA ORRERY T0-T5 | True 1:1 Scale Progression (8 / 16 / 24 / 32 / 40 / 48 Pedestals)",
        bg_rgb=BG_RGB,
    )

    canvas = Image.new("RGB", (pano_w, ph * 2 + pano_h + 12), (38, 36, 54))
    for idx, tile in enumerate(tiles):
        r, c = idx // 3, idx % 3
        canvas.paste(tile, (c * (pw + 4), r * (ph + 4)))
    canvas.paste(pano, (0, ph * 2 + 8))
    canvas.save(OUT / "preview_all_tiers_lineup.png")


RECIPES: dict[str, list[str]] = {
    "gensokyou:zaohua_orrery": [
        "gensokyou:ritual_core",
        "gensokyou:ritual_stone_0",
        "gensokyou:ritual_stone_0",
        "gensokyou:ritual_pedestal",
        "gensokyou:ritual_pedestal",
        "minecraft:deepslate_bricks",
        "minecraft:chiseled_stone_bricks",
        "minecraft:lantern",
        "minecraft:copper_block",
    ],
    "gensokyou:zaohua_orrery_t1": [
        "gensokyou:zaohua_orrery",
        "gensokyou:ritual_stone_1",
        "gensokyou:ritual_stone_1",
        "gensokyou:ritual_pedestal",
        "gensokyou:ritual_pedestal",
        "minecraft:quartz_block",
        "minecraft:sea_lantern",
        "gensokyou:spirit_iron",
        "gensokyou:spirit_iron",
    ],
    "gensokyou:zaohua_orrery_t2": [
        "gensokyou:zaohua_orrery_t1",
        "gensokyou:ritual_stone_2",
        "gensokyou:ritual_stone_2",
        "gensokyou:ritual_pedestal",
        "gensokyou:ritual_pedestal",
        "minecraft:purpur_block",
        "minecraft:end_stone_bricks",
        "minecraft:amethyst_block",
        "gensokyou:refined_cinnabar",
    ],
    "gensokyou:zaohua_orrery_t3": [
        "gensokyou:zaohua_orrery_t2",
        "gensokyou:ritual_stone_3",
        "gensokyou:ritual_stone_3",
        "gensokyou:ritual_pedestal",
        "gensokyou:ritual_pedestal",
        "minecraft:obsidian",
        "minecraft:gold_block",
        "gensokyou:star_silver",
        "gensokyou:broken_spell_card_star",
    ],
    "gensokyou:zaohua_orrery_t4": [
        "gensokyou:zaohua_orrery_t3",
        "gensokyou:ritual_stone_4",
        "gensokyou:ritual_stone_4",
        "gensokyou:ritual_pedestal",
        "gensokyou:ritual_pedestal",
        "minecraft:cherry_log",
        "gensokyou:star_silver",
        "gensokyou:spellcard_star",
        "gensokyou:magic_wood",
    ],
    "gensokyou:zaohua_orrery_t5": [
        "gensokyou:zaohua_orrery_t4",
        "gensokyou:ritual_stone_5",
        "gensokyou:ritual_stone_5",
        "gensokyou:ritual_pedestal",
        "gensokyou:ritual_pedestal",
        "gensokyou:eternal_wood",
        "gensokyou:spellcard_star",
        "gensokyou:dragon_scale",
        "gensokyou:tide_crystal",
    ],
}


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    atlas_img = build_atlas()
    atlas_filename = f"{PREFIX}_atlas.png"
    atlas_img.save(OUT / atlas_filename)
    buf = io.BytesIO()
    atlas_img.save(buf, format="PNG")
    atlas_b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    atlas_np = np.array(atlas_img)

    builders = [
        (build_tier_0, "T0 Genesis Astrolabe (8 slots)", "T0 Genesis Astrolabe (8)"),
        (build_tier_1, "T1 Dual-Ring Armillary (16 slots)", "T1 Dual-Ring Armillary (16)"),
        (build_tier_2, "T2 Amethyst Observatory (24 slots)", "T2 Amethyst Observatory (24)"),
        (build_tier_3, "T3 Arcane Genesis Pavilion (32 slots)", "T3 Arcane Pavilion (32)"),
        (build_tier_4, "T4 Celestial Sanctuary (40 slots)", "T4 Celestial Sanctuary (40)"),
        (build_tier_5, "T5 Grand Orrery of Creation (48 slots)", "T5 Grand Orrery (48)"),
    ]

    docs = []
    all_slots = []
    all_stats = {}
    lineup_titles = []
    for tier, (fn, short_title, lineup_title) in enumerate(builders):
        b, slots, anims = fn()
        doc = make_bbmodel_doc(b, atlas_filename, atlas_b64, anims)
        bb_path = OUT / f"{PREFIX}_tier_{tier}.bbmodel"
        bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        st = compute_stats(doc, slots)
        all_stats[f"tier_{tier}"] = st
        render_5in1_sheet(doc, atlas_np, st, short_title, OUT / f"preview_tier_{tier}.png", BG_RGB)
        docs.append(doc)
        all_slots.append(slots)
        lineup_titles.append(lineup_title)
        print(
            f"[{PREFIX}] Tier {tier}: {st['static_size_blocks']} blocks | clearance {st['clearance_blocks']} | "
            f"pedestals={st['pedestal_count']} | quads={st['total_quads']} "
            f"(static {st['static_quads']} / anim {st['dynamic_quads']})"
        )

    render_6tier_slot_map(lineup_titles, all_slots, OUT / "slot_map.png")
    build_6tier_lineup(docs, lineup_titles, atlas_np, atlas_b64)
    (OUT / "stats.json").write_text(json.dumps(all_stats, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    (OUT / "recipes.json").write_text(json.dumps(RECIPES, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"[{PREFIX}] Done! All 6 tiers generated in {OUT}")


if __name__ == "__main__":
    main()
