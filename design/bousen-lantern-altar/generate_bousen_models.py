"""Procedural Blockbench (.bbmodel) generator, shared 256x256 pixel-art atlas,
winding verifier, strict candle-clearance validator, dual-clip (idle + active)
animator, 5-in-1 preview renderer, slot map, and 1:1 lineup builder for:

    忘川灯坛 (bousen_circle) — Tiers T1 (16), T2 (32), T3 (64)

Hard constraints enforced by assertions:
- Cumulative candle pedestal counts: T1=16, T2=32, T3=64.
- Every pedestal is centered on an integer world block (bx, bz), has a strictly
  integer top height H * 16.0 units with a completely flat horizontal cap, and
  ZERO model geometry (static or animated) encroaches on the open candle column
  above it.
- Both `idle` and `active` seamless looping animation clips are exported per tier;
  pedestals and core base remain completely stationary in all animations.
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

DESIGN_ROOT = Path(__file__).resolve().parent.parent
if str(DESIGN_ROOT) not in sys.path:
    sys.path.insert(0, str(DESIGN_ROOT))

from _bbmodel_kit import (
    TEX_SIZE,
    ModelBuilder,
    clamp_rgb,
    compute_stats,
    cube_world_faces,
    extract_scene_faces,
    hash2,
    kf,
    make_bbmodel_doc,
    make_uid,
    mesh_world_faces,
    render_view,
)
from _mesh_winding import outward_mesh

OUT_DIR = Path(__file__).resolve().parent
NS = "bousen_circle"
PREFIX = "bousen_circle"
ATLAS_FILENAME = f"{PREFIX}_atlas.png"

# 4x4 grid of 64x64 tiles inside 256x256 atlas
TILE = 64
MATERIAL_GRID = [
    "weathered_stone", "moss_stone", "carved_stone", "dark_slate",
    "dark_lacquer", "bridge_plank", "verdigris_bronze", "pale_gold",
    "soul_jade", "soul_glow", "river_water", "shide_paper",
    "roof_tile", "stone_lantern_glow", "candle_wax", "candle_flame",
]

UV_MAP: dict[str, tuple[int, int, int, int]] = {}
for _idx, _name in enumerate(MATERIAL_GRID):
    _gx = (_idx % 4) * TILE
    _gy = (_idx // 4) * TILE
    UV_MAP[_name] = (_gx + 2, _gy + 2, _gx + TILE - 2, _gy + TILE - 2)


# ---------------------------------------------------------------------------
# 256x256 Shared Pixel-Art Atlas
# ---------------------------------------------------------------------------
def build_atlas() -> Image.Image:
    img = Image.new("RGBA", (TEX_SIZE, TEX_SIZE), (0, 0, 0, 255))
    px = img.load()

    def fill_tile(name: str, fn):
        idx = MATERIAL_GRID.index(name)
        ox = (idx % 4) * TILE
        oy = (idx // 4) * TILE
        for y in range(TILE):
            for x in range(TILE):
                px[ox + x, oy + y] = fn(x, y)

    # 1. Weathered riverbank stone
    def t_weathered_stone(x, y):
        n = hash2(x // 2, y // 2, 11)
        grain = hash2(x, y, 17)
        seam = (y % 16 == 0) or ((x + (y // 16) * 8) % 24 == 0)
        base = 104 + (n - 0.5) * 26 + (grain - 0.5) * 12
        if seam:
            base -= 22
        return clamp_rgb(base - 4, base + 2, base + 8)

    # 2. Wet mossy riverbank stone
    def t_moss_stone(x, y):
        n = hash2(x // 2, y // 2, 23)
        moss = hash2(x // 3, y // 3, 29)
        seam = (y % 16 == 0) or ((x + (y // 16) * 10) % 22 == 0)
        base = 82 + (n - 0.5) * 24
        if seam:
            base -= 18
        if moss > 0.56 or y > 48:
            return clamp_rgb(base - 24, base + 14, base - 4)
        return clamp_rgb(base - 6, base + 2, base + 6)

    # 3. Carved flat candlestick stone top (subtle lotus/frame border)
    def t_carved_stone(x, y):
        n = hash2(x // 2, y // 2, 31)
        base = 128 + (n - 0.5) * 18
        dx, dy = abs(x - 31.5), abs(y - 31.5)
        border = (26 <= max(dx, dy) <= 29) or (14 <= max(dx, dy) <= 16)
        ring = abs(math.hypot(dx, dy) - 10.5) < 1.3
        if border:
            base -= 20
        elif ring:
            base += 14
        return clamp_rgb(base - 3, base + 3, base + 9)

    # 4. Dark basalt/slate trim
    def t_dark_slate(x, y):
        n = hash2(x // 2, y // 2, 37)
        stripe = 4 if (y % 8 == 0) else 0
        base = 52 + (n - 0.5) * 16 - stripe
        return clamp_rgb(base - 2, base + 2, base + 8)

    # 5. Dark lacquered cedar wood
    def t_dark_lacquer(x, y):
        grain = math.sin(x * 0.45 + hash2(x // 4, y // 8, 41) * 3.0) * 6
        n = hash2(x, y // 3, 43)
        r = 56 + grain + (n - 0.5) * 12
        g = 40 + grain * 0.8 + (n - 0.5) * 10
        b = 38 + grain * 0.7 + (n - 0.5) * 10
        return clamp_rgb(r, g, b)

    # 6. Weathered river bridge planks
    def t_bridge_plank(x, y):
        plank_seam = (y % 12 == 0)
        nail = (y % 12 in (3, 9)) and (x in (6, 58))
        n = hash2(x // 2, y // 12, 47)
        grain = (hash2(x, y // 2, 53) - 0.5) * 14
        r = 96 + (n - 0.5) * 20 + grain
        g = 78 + (n - 0.5) * 16 + grain * 0.8
        b = 64 + (n - 0.5) * 12 + grain * 0.6
        if plank_seam:
            r, g, b = r - 30, g - 26, b - 22
        if nail:
            r, g, b = 46, 52, 54
        return clamp_rgb(r, g, b)

    # 7. Verdigris aged bronze
    def t_verdigris_bronze(x, y):
        patina = hash2(x // 3, y // 3, 59)
        n = hash2(x, y, 61)
        if patina > 0.44:
            return clamp_rgb(68 + n * 18, 128 + n * 24, 118 + n * 22)
        return clamp_rgb(76 + n * 16, 86 + n * 16, 66 + n * 14)

    # 8. Pale muted gold trim
    def t_pale_gold(x, y):
        n = hash2(x // 2, y // 2, 67)
        band = 10 if (y % 16 in (1, 2, 14)) else 0
        return clamp_rgb(208 + (n - 0.5) * 24 + band, 180 + (n - 0.5) * 22 + band, 108 + (n - 0.5) * 18)

    # 9. Soul jade stone
    def t_soul_jade(x, y):
        vein = math.sin((x + y) * 0.22 + hash2(x // 4, y // 4, 71) * 4.0)
        n = hash2(x, y, 73)
        boost = 24 if vein > 0.6 else 0
        return clamp_rgb(48 + boost * 0.5 + n * 12, 142 + boost + n * 18, 148 + boost + n * 18)

    # 10. Soul cyan-white emissive glow (matches renderer emissive check g>210, b>220)
    def t_soul_glow(x, y):
        d = math.hypot(x - 31.5, y - 31.5) / 44.0
        n = hash2(x // 2, y // 2, 79)
        g = 236 - d * 24 + (n - 0.5) * 10
        b = 246 - d * 18 + (n - 0.5) * 8
        r = 166 - d * 36 + (n - 0.5) * 10
        return clamp_rgb(r, max(214, g), max(224, b))

    # 11. Sanzu river dark water
    def t_river_water(x, y):
        wave = math.sin(x * 0.24 + math.sin(y * 0.18) * 1.5)
        n = hash2(x // 2, y // 2, 83)
        hi = 22 if wave > 0.72 else 0
        return clamp_rgb(20 + hi * 0.6 + n * 8, 52 + hi + n * 14, 76 + hi * 1.2 + n * 16)

    # 12. Shide washi paper (pale cool ivory with faint gold border)
    def t_shide_paper(x, y):
        n = hash2(x, y, 89)
        edge = (x < 4 or x >= 60 or y < 4 or y >= 60)
        if edge:
            return clamp_rgb(192, 178, 128)
        return clamp_rgb(224 + (n - 0.5) * 12, 232 + (n - 0.5) * 10, 234 + (n - 0.5) * 10)

    # 13. Dark slate-blue Japanese roof tiles
    def t_roof_tile(x, y):
        col = x % 12
        row = y % 16
        n = hash2(x // 2, y // 2, 97)
        ridge = 14 if col in (0, 1) else (-12 if col == 6 else 0)
        lip = -16 if row == 15 else (8 if row == 0 else 0)
        base = 56 + ridge + lip + (n - 0.5) * 12
        return clamp_rgb(base - 4, base + 4, base + 14)

    # 14. Stone lantern shoji lattice glow (warm pale gold + dark wooden lattice)
    def t_stone_lantern_glow(x, y):
        grid = (x in (0, 1, 2, 31, 32, 61, 62, 63)) or (y in (0, 1, 2, 21, 42, 61, 62, 63))
        if grid:
            return clamp_rgb(56, 46, 42)
        d = math.hypot(x - 31.5, y - 31.5) / 40.0
        return clamp_rgb(242 - d * 14, 212 - d * 20, 132 - d * 18)

    # 15. Preview candle ivory wax
    def t_candle_wax(x, y):
        n = hash2(x, y, 101)
        drip = 10 if (y < 14 and (x // 6) % 2 == 0) else 0
        return clamp_rgb(236 + drip + (n - 0.5) * 10, 226 + drip + (n - 0.5) * 10, 200 + (n - 0.5) * 12)

    # 16. Preview candle flame (emissive warm gold: r>225, g>170, b<165)
    def t_candle_flame(x, y):
        return clamp_rgb(252, 214, 108)

    generators = {
        "weathered_stone": t_weathered_stone,
        "moss_stone": t_moss_stone,
        "carved_stone": t_carved_stone,
        "dark_slate": t_dark_slate,
        "dark_lacquer": t_dark_lacquer,
        "bridge_plank": t_bridge_plank,
        "verdigris_bronze": t_verdigris_bronze,
        "pale_gold": t_pale_gold,
        "soul_jade": t_soul_jade,
        "soul_glow": t_soul_glow,
        "river_water": t_river_water,
        "shide_paper": t_shide_paper,
        "roof_tile": t_roof_tile,
        "stone_lantern_glow": t_stone_lantern_glow,
        "candle_wax": t_candle_wax,
        "candle_flame": t_candle_flame,
    }
    for name, fn in generators.items():
        fill_tile(name, fn)

    return img


# ---------------------------------------------------------------------------
# Pedestal Coordinate Specifications (bx, H, bz) — strictly sorted by (H, bz, bx)
# ---------------------------------------------------------------------------
def get_pedestal_specs(tier: int) -> list[tuple[int, int, int]]:
    """Return sorted list of (bx, H, bz) where H >= 1 is integer block top height."""
    pts: list[tuple[int, int, int]] = []
    if tier == 1:
        # 16 pedestals: 8 at H=1 (inner horseshoe), 8 at H=2 (outer elevated terrace)
        for bx in (-2, 2):
            for bz in (-1, 0, 1):
                pts.append((bx, 1, bz))
        for bx in (-1, 1):
            pts.append((bx, 1, -2))
        for bx in (-3, -1, 1, 3):
            pts.append((bx, 2, -3))
        for bx in (-3, 3):
            for bz in (-1, 1):
                pts.append((bx, 2, bz))
    elif tier == 2:
        # 32 pedestals: 8 at H=1, 12 at H=2, 12 at H=3
        for bx in (-2, 2):
            for bz in (-1, 0, 1):
                pts.append((bx, 1, bz))
        for bx in (-1, 1):
            pts.append((bx, 1, -2))
        # H=2 (12)
        for bx in (-3, 3):
            for bz in (-2, -1, 1, 2):
                pts.append((bx, 2, bz))
        for bx in (-2, -1, 1, 2):
            pts.append((bx, 2, -3))
        # H=3 (12)
        for bx in (-4, 4):
            for bz in (-3, -1, 1, 3):
                pts.append((bx, 3, bz))
        for bx in (-3, -1, 1, 3):
            pts.append((bx, 3, -4))
    elif tier == 3:
        # 64 pedestals: 8 at H=1, 14 at H=2, 20 at H=3, 22 at H=4
        for bx in (-2, 2):
            for bz in (-1, 0, 1):
                pts.append((bx, 1, bz))
        for bx in (-1, 1):
            pts.append((bx, 1, -2))
        # H=2 (14)
        for bx in (-3, 3):
            for bz in (-2, -1, 1, 2, 3):
                pts.append((bx, 2, bz))
        for bx in (-2, -1, 1, 2):
            pts.append((bx, 2, -3))
        # H=3 (20)
        for bx in (-4, 4):
            for bz in (-3, -2, -1, 1, 2, 3):
                pts.append((bx, 3, bz))
        for bx in (-3, -2, -1, 1, 2, 3):
            pts.append((bx, 3, -4))
        for bx in (-2, 2):
            pts.append((bx, 3, 4))
        # H=4 (22)
        for bx in (-5, 5):
            for bz in (-4, -3, -2, -1, 1, 2, 3):
                pts.append((bx, 4, bz))
        for bx in (-4, -3, -2, -1, 1, 2, 3, 4):
            pts.append((bx, 4, -5))
    else:
        raise ValueError(f"Unsupported tier {tier}")

    # Deterministic logical order: (H, bz, bx)
    pts.sort(key=lambda t: (t[1], t[2], t[0]))
    return pts


# ---------------------------------------------------------------------------
# Reusable Architectural Primitives
# ---------------------------------------------------------------------------
def add_core_shrine_pedestal(m: ModelBuilder, tier: int):
    """Center core altar at (0, 0, 0), kept compact within y <= 16 so core menu is reachable."""
    m.push_group("core_pedestal", origin=(0, 0, 0))
    m.profile_mesh(
        "core_plinth",
        (0, 0, 0),
        sides=8,
        rings=[(0.0, 9.2), (3.5, 8.8), (5.0, 7.2), (11.5, 6.2), (13.5, 7.6), (15.5, 7.6)],
        materials=["dark_slate", "weathered_stone", "dark_slate", "pale_gold", "carved_stone"],
        caps=("dark_slate", "carved_stone"),
    )
    # Four corner jade inlays around the core body
    for ang_deg in (45, 135, 225, 315):
        a = math.radians(ang_deg)
        m.cube(
            f"core_inlay_{ang_deg}",
            (math.sin(a) * 6.5, 8.2, math.cos(a) * 6.5),
            (1.6, 5.4, 1.6),
            "soul_jade",
            top_mat="pale_gold",
            rotation=(0, ang_deg, 0),
        )
    if tier >= 2:
        # Subtle floor ring inlay at y=0.6 around core
        m.profile_mesh(
            "core_floor_ring",
            (0, 0, 0),
            sides=8,
            rings=[(0.2, 13.5), (1.0, 13.0)],
            materials=["pale_gold"],
            caps=(None, "dark_slate"),
        )
    m.pop_group()


def add_candle_pedestal(m: ModelBuilder, idx: int, bx: int, h_blocks: int, bz: int):
    """Build a strictly integer-height, flat-topped stone candle pedestal at (bx, H, bz).
    Top surface sits at EXACTLY y = h_blocks * 16.0 with zero upward protrusions.
    """
    cx = bx * 16.0
    cz = bz * 16.0
    top_y = h_blocks * 16.0

    m.push_group(f"candle_pedestal_{idx}", origin=(cx, 0.0, cz))
    # Supporting terraced stone plinth from y=0 to top_y - 16 (if h_blocks >= 2)
    if h_blocks >= 2:
        sub_h = (h_blocks - 1) * 16.0
        m.cube(
            f"ped_{idx}_terrace_base",
            (cx, sub_h * 0.5, cz),
            (15.6, sub_h, 15.6),
            "moss_stone" if h_blocks == 2 else "weathered_stone",
            top_mat="weathered_stone",
            bottom_mat="dark_slate",
        )
        m.cube(
            f"ped_{idx}_terrace_trim",
            (cx, sub_h - 1.2, cz),
            (16.0, 2.4, 16.0),
            "dark_slate",
            top_mat="weathered_stone",
        )

    # Top 1-block candle stand section: [top_y - 16.0, top_y]
    y0 = top_y - 16.0
    # Base plinth of the candle stand (Stepped design)
    m.cube(
        f"ped_{idx}_foot_base",
        (cx, y0 + 1.0, cz),
        (15.0, 2.0, 15.0),
        "dark_slate",
        top_mat="weathered_stone",
    )
    m.cube(
        f"ped_{idx}_foot_top",
        (cx, y0 + 3.0, cz),
        (12.0, 2.0, 12.0),
        "weathered_stone",
        top_mat="dark_slate",
    )
    # Tapered octagonal stone shaft (Increased complexity)
    m.profile_mesh(
        f"ped_{idx}_shaft",
        (cx, y0 + 4.0, cz),
        sides=8,
        rings=[(0.0, 4.0), (3.0, 3.0), (6.0, 3.0), (9.0, 4.0)],
        materials=["weathered_stone", "weathered_stone", "verdigris_bronze"],
        caps=("dark_slate", None),
    )
    # Subtle pale-gold collar right beneath the flat cap
    m.cube(
        f"ped_{idx}_collar",
        (cx, top_y - 3.2, cz),
        (12.8, 1.4, 12.8),
        "pale_gold",
    )
    # STRICTLY FLAT HORIZONTAL CAP ending at EXACT y = top_y (no rim above top_y!)
    m.cube(
        f"ped_{idx}_flat_cap",
        (cx, top_y - 1.25, cz),
        (14.4, 2.5, 14.4),
        "weathered_stone",
        top_mat="carved_stone",
        bottom_mat="dark_slate",
    )
    m.pop_group()

    # Logical slot group + hideable preview candle resting on y = top_y
    m.push_group(f"slot_{idx}", origin=(cx, top_y, cz))
    # Preview candle body (height 8.0u) + wick + warm gold flame (only preview_item_*)
    m.cube(
        f"preview_item_candle_wax_{idx}",
        (cx, top_y + 4.0, cz),
        (2.8, 8.0, 2.8),
        "candle_wax",
        top_mat="candle_wax",
    )
    m.cube(
        f"preview_item_candle_wick_{idx}",
        (cx, top_y + 8.6, cz),
        (0.6, 1.2, 0.6),
        "dark_slate",
    )
    m.crystal_mesh(
        f"preview_item_candle_flame_{idx}",
        (cx, top_y + 10.6, cz),
        radius=1.15,
        half_h=1.7,
        mat="candle_flame",
        sides=6,
    )
    m.pop_group()


def add_shide_tassel(m: ModelBuilder, group_name: str, anchor: tuple[float, float, float], length: float = 9.0):
    """Animated hanging paper tassel (shide) pivoted at anchor."""
    ax, ay, az = anchor
    m.push_group(group_name, origin=(ax, ay, az))
    seg = length / 3.0
    m.cube(f"{group_name}_s0", (ax, ay - seg * 0.5, az), (2.2, seg, 0.6), "shide_paper")
    m.cube(f"{group_name}_s1", (ax + 0.7, ay - seg * 1.45, az), (2.4, seg, 0.6), "shide_paper")
    m.cube(f"{group_name}_s2", (ax - 0.5, ay - seg * 2.4, az), (2.0, seg * 1.1, 0.6), "shide_paper")
    m.pop_group()


def add_hanging_lantern(
    m: ModelBuilder,
    group_name: str,
    anchor: tuple[float, float, float],
    chain_len: float = 6.0,
    glow_mat: str = "soul_glow",
):
    """Animated hanging bronze/paper lantern pivoted at top hook anchor."""
    ax, ay, az = anchor
    m.push_group(group_name, origin=(ax, ay, az))
    m.cube(f"{group_name}_chain", (ax, ay - chain_len * 0.5, az), (0.8, chain_len, 0.8), "verdigris_bronze")
    ly = ay - chain_len
    m.profile_mesh(
        f"{group_name}_cap",
        (ax, ly - 2.0, az),
        sides=6,
        rings=[(0.0, 4.4), (2.0, 1.6)],
        materials=["verdigris_bronze"],
        caps=("dark_slate", "pale_gold"),
    )
    m.profile_mesh(
        f"{group_name}_body",
        (ax, ly - 9.0, az),
        sides=6,
        rings=[(0.0, 2.4), (2.0, 3.3), (5.5, 3.3), (7.0, 2.4)],
        materials=["shide_paper", glow_mat, "shide_paper"],
        caps=("verdigris_bronze", "verdigris_bronze"),
    )
    m.cube(f"{group_name}_tassel", (ax, ly - 11.4, az), (1.2, 4.4, 1.2), "pale_gold")
    m.pop_group()


def add_lantern_pole(
    m: ModelBuilder,
    name: str,
    base_pos: tuple[float, float, float],
    height: float,
    arm_dir: tuple[float, float],
    lantern_group: str,
    glow_mat: str = "soul_glow",
):
    """Static curved bronze lantern post with outward arm + animated hanging lantern."""
    bx, by, bz = base_pos
    dx, dz = arm_dir
    m.push_group(f"pole_{name}", origin=(bx, by, bz))
    m.cube(f"{name}_foot", (bx, by + 2.5, bz), (6.0, 5.0, 6.0), "dark_slate", top_mat="weathered_stone")
    m.cube(f"{name}_post", (bx, by + height * 0.5, bz), (2.6, height, 2.6), "dark_lacquer")
    m.cube(f"{name}_collar", (bx, by + height - 3.0, bz), (4.2, 2.0, 4.2), "verdigris_bronze")
    # Curved arm pointing away from pedestals
    p0 = (bx, by + height - 2.0, bz)
    p1 = (bx + dx * 6.5, by + height + 5.0, bz + dz * 6.5)
    p2 = (bx + dx * 12.0, by + height + 1.0, bz + dz * 12.0)
    m.bezier_tube_mesh(
        f"{name}_arm",
        p0, p1, p2,
        radius_start=1.3, radius_mid=1.0, radius_end=0.8,
        segments=6, sides=6,
        mat="verdigris_bronze", accent_mat="pale_gold",
        jitter_amp=0.0, cap_ends=True,
    )
    m.pop_group()
    add_hanging_lantern(m, lantern_group, p2, chain_len=5.0, glow_mat=glow_mat)


def add_soul_wheel(
    m: ModelBuilder,
    group_name: str,
    center: tuple[float, float, float],
    radius: float,
    beads: int,
    tilt_x: float = 0.0,
):
    """Animated vertical bronze & soul-jade halo wheel facing +Z, rotating around Z."""
    cx, cy, cz = center
    m.push_group(group_name, origin=(cx, cy, cz), rotation=(tilt_x, 0.0, 0.0))
    # Ring built from 12 angled rim segments around Z axis
    segs = max(12, beads * 2)
    seg_len = (2.0 * math.pi * radius / segs) * 1.08
    for i in range(segs):
        ang = i * math.tau / segs
        px = cx + math.cos(ang) * radius
        py = cy + math.sin(ang) * radius
        rot_z = math.degrees(ang)
        m.cube(
            f"{group_name}_rim_{i}",
            (px, py, cz),
            (2.0, seg_len, 2.0),
            "verdigris_bronze" if i % 2 == 0 else "pale_gold",
            rotation=(0.0, 0.0, rot_z),
        )
    # Spokes + soul-glow crystals
    for i in range(beads):
        ang = i * math.tau / beads
        sx = cx + math.cos(ang) * (radius * 0.5)
        sy = cy + math.sin(ang) * (radius * 0.5)
        m.cube(
            f"{group_name}_spoke_{i}",
            (sx, sy, cz),
            (radius * 0.92, 1.2, 1.2),
            "pale_gold",
            rotation=(0.0, 0.0, math.degrees(ang)),
        )
        bx = cx + math.cos(ang) * (radius + 2.4)
        by = cy + math.sin(ang) * (radius + 2.4)
        m.crystal_mesh(
            f"{group_name}_bead_{i}",
            (bx, by, cz),
            radius=2.1,
            half_h=3.2,
            mat="soul_glow" if i % 2 == 0 else "soul_jade",
            sides=6,
            rotation=(0.0, 0.0, math.degrees(ang) - 90.0),
        )
    # Hub gem
    m.crystal_mesh(f"{group_name}_hub", (cx, cy, cz), radius=3.2, half_h=3.2, mat="soul_glow", sides=8)
    m.pop_group()


def add_river_lantern_boat(m: ModelBuilder, group_name: str, pos: tuple[float, float, float], yaw: float = 0.0):
    """Animated miniature Sanzu paper lantern boat floating on river canal."""
    bx, by, bz = pos
    m.push_group(group_name, origin=(bx, by, bz), rotation=(0.0, yaw, 0.0))
    m.profile_mesh(
        f"{group_name}_hull",
        (bx, by, bz),
        sides=6,
        rings=[(0.0, 3.2), (2.2, 4.6)],
        materials=["dark_lacquer"],
        caps=("dark_lacquer", "bridge_plank"),
        scale_xz=(0.72, 1.45),
    )
    m.cube(f"{group_name}_lantern", (bx, by + 4.4, bz), (3.4, 4.4, 3.4), "stone_lantern_glow", top_mat="pale_gold")
    m.cube(f"{group_name}_roof", (bx, by + 7.1, bz), (4.6, 1.0, 4.6), "verdigris_bronze")
    m.pop_group()


def add_stone_lantern_tower(
    m: ModelBuilder,
    name: str,
    base_pos: tuple[float, float, float],
    height: float,
    lantern_group: str,
    outward_dir: tuple[float, float],
):
    """Grand Japanese stone lantern tower for T3 four corners."""
    bx, by, bz = base_pos
    m.push_group(f"tower_{name}", origin=(bx, by, bz))
    m.profile_mesh(
        f"{name}_base",
        (bx, by, bz),
        sides=8,
        rings=[(0.0, 10.0), (5.0, 9.4), (9.0, 7.0), (height - 22.0, 5.6), (height - 17.0, 8.2)],
        materials=["moss_stone", "weathered_stone", "weathered_stone", "dark_slate"],
        caps=("dark_slate", "carved_stone"),
    )
    # Firebox (hibukuro)
    fy = by + height - 17.0
    m.cube(f"{name}_firebox", (bx, fy + 6.0, bz), (10.4, 12.0, 10.4), "stone_lantern_glow", top_mat="dark_slate")
    # Corner pillars around firebox
    for sx in (-5.2, 5.2):
        for sz in (-5.2, 5.2):
            m.cube(f"{name}_fpillar_{sx}_{sz}", (bx + sx, fy + 6.0, bz + sz), (1.8, 12.6, 1.8), "dark_slate")
    # Swept eaves roof
    ry = fy + 12.0
    m.profile_mesh(
        f"{name}_roof",
        (bx, ry, bz),
        sides=8,
        rings=[(0.0, 13.0), (3.5, 11.2), (8.5, 5.2), (12.0, 1.6)],
        materials=["roof_tile", "roof_tile", "verdigris_bronze"],
        caps=("dark_lacquer", "pale_gold"),
    )
    m.crystal_mesh(f"{name}_finial", (bx, ry + 14.5, bz), radius=1.8, half_h=2.8, mat="pale_gold", sides=6)
    m.pop_group()

    # Hanging lantern tucked under outer corner eave
    dx, dz = outward_dir
    anchor = (bx + dx * 10.5, ry - 0.5, bz + dz * 10.5)
    add_hanging_lantern(m, lantern_group, anchor, chain_len=4.0, glow_mat="soul_glow")


def add_bridged_entry(m: ModelBuilder, tier: int, z_start: float, z_end: float):
    """Front (+Z) walkway / arched bridge leading to core (0,0) with low walkable profile."""
    m.push_group("front_walkway", origin=(0, 0, (z_start + z_end) * 0.5))
    length = z_end - z_start
    if tier == 1:
        # Low stone approach steps from z=+4.5 to z=+1.2
        m.cube("t1_step_outer", (0, 1.5, 56.0), (26.0, 3.0, 18.0), "weathered_stone", top_mat="carved_stone")
        m.cube("t1_step_inner", (0, 2.5, 36.0), (24.0, 5.0, 24.0), "weathered_stone", top_mat="carved_stone")
        # Low stone curb posts flanking entrance
        for sx in (-13.0, 13.0):
            m.cube(f"t1_curb_{sx}", (sx, 5.5, 60.0), (4.0, 11.0, 4.0), "dark_slate", top_mat="pale_gold")
    else:
        # Dark river channel crossing + arched timber bridge
        chan_w = 166.0 if tier == 2 else 224.0
        chan_z = 60.0 if tier == 2 else 86.0
        m.cube("sanzu_canal_water", (0, 2.6, chan_z), (chan_w, 2.2, 32.0), "river_water")
        # Bridge deck (gentle 3-segment arch)
        deck_w = 24.0 if tier == 2 else 28.0
        segs = 5
        for i in range(segs):
            t0 = i / segs
            t1 = (i + 1) / segs
            tm = (t0 + t1) * 0.5
            z_seg = z_start + tm * length
            arch_y = 4.5 + math.sin(tm * math.pi) * (4.0 if tier == 2 else 6.0)
            m.cube(
                f"bridge_deck_{i}",
                (0, arch_y, z_seg),
                (deck_w, 2.6, length / segs + 1.5),
                "dark_lacquer",
                top_mat="bridge_plank",
            )
            # Side rails
            for sx in (-deck_w * 0.5 + 1.2, deck_w * 0.5 - 1.2):
                m.cube(f"bridge_rail_{i}_{sx}", (sx, arch_y + 5.0, z_seg), (1.8, 1.8, length / segs + 1.0), "dark_lacquer")
        # Newel posts with bronze finials at bridge ends
        for z_post in (z_start + 3.0, z_end - 3.0):
            for sx in (-deck_w * 0.5 + 1.2, deck_w * 0.5 - 1.2):
                m.cube(f"bridge_post_{z_post}_{sx}", (sx, 9.0, z_post), (3.2, 16.0, 3.2), "dark_lacquer", top_mat="pale_gold")
                m.crystal_mesh(f"bridge_giboshi_{z_post}_{sx}", (sx, 18.4, z_post), radius=1.9, half_h=2.0, mat="verdigris_bronze", sides=6)
    m.pop_group()


# ---------------------------------------------------------------------------
# Animation Helpers (Dual Clips: `idle` + `active`)
# ---------------------------------------------------------------------------
def make_shide_tracks(ns: str, group: str, length: float, amp: float, phase: float) -> list[dict]:
    kfs = []
    steps = 4
    for s in range(steps + 1):
        t = length * (s / steps)
        ang = (s / steps) * math.tau + phase
        rx = amp * math.sin(ang)
        rz = amp * 0.55 * math.cos(ang)
        kfs.append(kf(ns, "rotation", t, rx, 0.0, rz, f"{group}/r{s}", "catmullrom"))
    return kfs


def make_lantern_tracks(
    ns: str, group: str, length: float, sway_deg: float, bob: float, phase: float, spin_deg: float = 0.0
) -> list[dict]:
    kfs = []
    steps = 4
    for s in range(steps + 1):
        t = length * (s / steps)
        ang = (s / steps) * math.tau + phase
        rx = sway_deg * math.sin(ang)
        rz = sway_deg * 0.8 * math.cos(ang)
        ry = spin_deg * (s / steps)
        py = bob * (0.5 - 0.5 * math.cos(ang))
        kfs.append(kf(ns, "rotation", t, rx, ry, rz, f"{group}/r{s}", "linear" if spin_deg else "catmullrom"))
        if abs(bob) > 1e-4:
            kfs.append(kf(ns, "position", t, 0.0, py, 0.0, f"{group}/p{s}", "catmullrom"))
    return kfs


def make_wheel_tracks(
    ns: str, group: str, length: float, spin_z: float, bob: float
) -> list[dict]:
    kfs = [
        kf(ns, "rotation", 0.0, 0.0, 0.0, 0.0, f"{group}/r0", "linear"),
        kf(ns, "rotation", length * 0.5, 0.0, 0.0, spin_z * 0.5, f"{group}/r1", "linear"),
        kf(ns, "rotation", length, 0.0, 0.0, spin_z, f"{group}/r2", "linear"),
        kf(ns, "position", 0.0, 0.0, 0.0, 0.0, f"{group}/p0", "catmullrom"),
        kf(ns, "position", length * 0.5, 0.0, bob, 0.0, f"{group}/p1", "catmullrom"),
        kf(ns, "position", length, 0.0, 0.0, 0.0, f"{group}/p2", "catmullrom"),
    ]
    return kfs


def make_boat_tracks(ns: str, group: str, length: float, bob: float, roll_deg: float, phase: float) -> list[dict]:
    kfs = []
    steps = 4
    for s in range(steps + 1):
        t = length * (s / steps)
        ang = (s / steps) * math.tau + phase
        kfs.append(kf(ns, "position", t, 0.0, bob * math.sin(ang), 0.0, f"{group}/p{s}", "catmullrom"))
        kfs.append(kf(ns, "rotation", t, roll_deg * math.cos(ang), 0.0, roll_deg * 0.7 * math.sin(ang), f"{group}/r{s}", "catmullrom"))
    return kfs


# ---------------------------------------------------------------------------
# Tier Builders (T1, T2, T3)
# ---------------------------------------------------------------------------
def build_tier(tier: int):
    model_name = f"{PREFIX}_tier_{tier}"
    m = ModelBuilder(model_name, NS, UV_MAP)
    specs = get_pedestal_specs(tier)
    slots_world: list[tuple[float, float, float]] = []

    idle_tracks: dict[str, list[dict]] = {}
    active_tracks: dict[str, list[dict]] = {}
    IDLE_LEN = 6.0
    ACTIVE_LEN = 4.0

    # --- 1. Riverbank Base Plinth & Walkable Terraces ---
    m.push_group("static_base", origin=(0, 0, 0))
    if tier == 1:
        # 9x9 riverbank base (-72..+72)
        m.cube("t1_plinth_main", (0, 2.0, -4.0), (138.0, 4.0, 128.0), "moss_stone", top_mat="weathered_stone", bottom_mat="dark_slate")
        m.cube("t1_inner_court", (0, 3.5, 0.0), (54.0, 3.0, 54.0), "weathered_stone", top_mat="carved_stone")
        # Low side step ledges for reaching H=2 pedestals
        for sx in (-48.0, 48.0):
            m.cube(f"t1_side_walk_{sx}", (sx, 6.0, 0.0), (14.0, 12.0, 18.0), "weathered_stone", top_mat="bridge_plank")
    elif tier == 2:
        # 11x11 riverbank terrace (-88..+88)
        m.cube("t2_plinth_main", (0, 2.0, -8.0), (168.0, 4.0, 152.0), "moss_stone", top_mat="weathered_stone", bottom_mat="dark_slate")
        m.cube("t2_inner_court", (0, 3.5, 0.0), (58.0, 3.0, 58.0), "weathered_stone", top_mat="carved_stone")
        # Side staircase walkways along z=0 (x=+-3, +-4) so player can walk up to H=2 & H=3
        for sgn in (-1, 1):
            m.cube(f"t2_stair_1_{sgn}", (sgn * 48.0, 8.0, 0.0), (16.0, 16.0, 16.0), "weathered_stone", top_mat="bridge_plank")
            m.cube(f"t2_stair_2_{sgn}", (sgn * 64.0, 16.0, 0.0), (16.0, 32.0, 16.0), "weathered_stone", top_mat="bridge_plank")
        # Center back stair along x=0
        m.cube("t2_back_stair_1", (0, 8.0, -48.0), (16.0, 16.0, 16.0), "weathered_stone", top_mat="bridge_plank")
        m.cube("t2_back_stair_2", (0, 16.0, -64.0), (16.0, 32.0, 16.0), "weathered_stone", top_mat="bridge_plank")
    elif tier == 3:
        # 15x15 grand riverbank sanctuary (-120..+120)
        m.cube("t3_plinth_main", (0, 2.0, -8.0), (228.0, 4.0, 212.0), "moss_stone", top_mat="weathered_stone", bottom_mat="dark_slate")
        m.cube("t3_inner_court", (0, 3.5, 0.0), (62.0, 3.0, 62.0), "weathered_stone", top_mat="carved_stone")
        # Side grand stairways along z=0 climbing H=1 -> H=2 -> H=3
        for sgn in (-1, 1):
            m.cube(f"t3_stair_1_{sgn}", (sgn * 48.0, 8.0, 0.0), (16.0, 16.0, 16.0), "weathered_stone", top_mat="bridge_plank")
            m.cube(f"t3_stair_2_{sgn}", (sgn * 64.0, 16.0, 0.0), (16.0, 32.0, 16.0), "weathered_stone", top_mat="bridge_plank")
            m.cube(f"t3_stair_3_{sgn}", (sgn * 80.0, 24.0, 0.0), (16.0, 48.0, 16.0), "weathered_stone", top_mat="bridge_plank")
        # Back grand center stairway along x=0
        m.cube("t3_back_stair_1", (0, 8.0, -48.0), (16.0, 16.0, 16.0), "weathered_stone", top_mat="bridge_plank")
        m.cube("t3_back_stair_2", (0, 16.0, -64.0), (16.0, 32.0, 16.0), "weathered_stone", top_mat="bridge_plank")
        m.cube("t3_back_stair_3", (0, 24.0, -80.0), (16.0, 48.0, 16.0), "weathered_stone", top_mat="bridge_plank")
    m.pop_group()

    # --- 2. Front Approach / Bridge ---
    if tier == 1:
        add_bridged_entry(m, 1, 20.0, 66.0)
    elif tier == 2:
        add_bridged_entry(m, 2, 22.0, 84.0)
    else:
        add_bridged_entry(m, 3, 24.0, 112.0)

    # --- 3. Central Core Pedestal ---
    add_core_shrine_pedestal(m, tier)

    # --- 4. All Integer-Height Flat-Topped Candle Pedestals ---
    for idx, (bx, h_blocks, bz) in enumerate(specs):
        add_candle_pedestal(m, idx, bx, h_blocks, bz)
        slots_world.append((bx * 16.0, h_blocks * 16.0, bz * 16.0))

    # --- 5. Tier-Specific Monumental Architecture & Animated Ornaments ---
    # Strictly positioned outside every pedestal's vertical column!
    if tier == 1:
        # Back Torii-style Stone Vigil Gate at z = -66 (x in [-40, 40]), well behind z = -48 (bz=-3) pedestals
        gz = -66.0
        m.push_group("t1_vigil_gate", origin=(0, 0, gz))
        for sx in (-34.0, 34.0):
            m.cube(f"gate_base_{sx}", (sx, 5.0, gz), (10.0, 10.0, 10.0), "dark_slate")
            m.cube(f"gate_col_{sx}", (sx, 36.0, gz), (6.5, 62.0, 6.5), "dark_lacquer")
            m.cube(f"gate_ring_{sx}", (sx, 58.0, gz), (8.2, 2.6, 8.2), "verdigris_bronze")
        # Lower tie beam & upper curved kasagi lintel (kept thin in Z so z >= -58 never touches bz=-3)
        m.cube("gate_nuki", (0, 56.0, gz), (80.0, 4.2, 4.4), "dark_lacquer", top_mat="pale_gold")
        m.cube("gate_kasagi", (0, 67.0, gz), (92.0, 5.5, 7.6), "dark_slate", top_mat="roof_tile")
        m.cube("gate_tablet", (0, 61.5, gz + 0.5), (10.0, 11.0, 2.4), "soul_jade", top_mat="pale_gold")
        m.pop_group()

        # 3 animated shide tassels under the gate
        for i, sx in enumerate((-18.0, 0.0, 18.0)):
            g = f"shide_t1_{i}"
            add_shide_tassel(m, g, (sx, 53.8, gz), length=9.5)
            idle_tracks[g] = make_shide_tracks(NS, g, IDLE_LEN, 4.5, i * 1.1)
            active_tracks[g] = make_shide_tracks(NS, g, ACTIVE_LEN, 12.0, i * 1.1)

        # Small floating soul wheel above the vigil gate
        wg = "soul_wheel_t1"
        add_soul_wheel(m, wg, (0.0, 84.0, gz), radius=10.0, beads=4)
        idle_tracks[wg] = make_wheel_tracks(NS, wg, IDLE_LEN, 0.0, 1.8)
        active_tracks[wg] = make_wheel_tracks(NS, wg, ACTIVE_LEN, 360.0, 3.2)

        # 4 outer corner bronze lantern poles (arms point outward away from pedestals)
        poles = [
            ("nw", (-64.0, 4.0, -32.0), 48.0, (-1.0, 0.0)),
            ("ne", (64.0, 4.0, -32.0), 48.0, (1.0, 0.0)),
            ("sw", (-64.0, 4.0, 34.0), 42.0, (-1.0, 0.2)),
            ("se", (64.0, 4.0, 34.0), 42.0, (1.0, 0.2)),
        ]
        for idx_p, (pname, bpos, ph, adir) in enumerate(poles):
            lg = f"hanging_lantern_t1_{pname}"
            add_lantern_pole(m, f"t1_{pname}", bpos, ph, adir, lg)
            idle_tracks[lg] = make_lantern_tracks(NS, lg, IDLE_LEN, 3.2, 0.0, idx_p * 0.9)
            active_tracks[lg] = make_lantern_tracks(NS, lg, ACTIVE_LEN, 8.5, 1.4, idx_p * 0.9)

    elif tier == 2:
        # Back 3-bay Sanzu Vigil Gatehouse at z = -82 (eaves overhang rearward to -Z, front <= -73, clear of bz=-4 at -64+-8)
        gz = -82.0
        m.push_group("t2_vigil_pavilion", origin=(0, 0, gz))
        # Stone podium under gatehouse
        m.cube("t2_gate_podium", (0, 24.0, gz - 2.0), (118.0, 48.0, 16.0), "weathered_stone", top_mat="dark_slate")
        for sx in (-48.0, -18.0, 18.0, 48.0):
            m.cube(f"t2_col_{sx}", (sx, 74.0, gz), (6.5, 54.0, 6.5), "dark_lacquer")
            m.cube(f"t2_cap_{sx}", (sx, 99.0, gz), (9.0, 3.0, 9.0), "verdigris_bronze")
        m.cube("t2_beam_main", (0, 96.0, gz), (112.0, 5.0, 6.0), "dark_lacquer", top_mat="pale_gold")
        m.cube("t2_plaque", (0, 90.0, gz + 1.5), (16.0, 12.0, 3.0), "soul_jade", top_mat="pale_gold")
        # Sloped tiled roof shifted slightly to -Z so front eave ends at z = -73.0 (safely behind bz=-4 max z=-72)
        m.profile_mesh(
            "t2_gate_roof",
            (0, 100.0, gz - 3.0),
            sides=4,
            rings=[(0.0, 11.0), (7.0, 8.0), (14.0, 3.5), (16.5, 1.2)],
            materials=["roof_tile", "roof_tile", "verdigris_bronze"],
            caps=("dark_lacquer", "pale_gold"),
            phase_deg=45.0,
            scale_xz=(5.6, 1.05),
        )
        m.pop_group()

        # 5 shide tassels hanging under gatehouse
        for i, sx in enumerate((-34.0, -10.0, 0.0, 10.0, 34.0)):
            g = f"shide_t2_{i}"
            add_shide_tassel(m, g, (sx, 93.4, gz), length=10.5)
            idle_tracks[g] = make_shide_tracks(NS, g, IDLE_LEN, 4.8, i * 0.8)
            active_tracks[g] = make_shide_tracks(NS, g, ACTIVE_LEN, 13.0, i * 0.8)

        # Grand Soul Lantern Wheel hovering above the gatehouse
        wg = "soul_wheel_t2"
        add_soul_wheel(m, wg, (0.0, 136.0, gz), radius=17.0, beads=6)
        idle_tracks[wg] = make_wheel_tracks(NS, wg, IDLE_LEN, 0.0, 2.4)
        active_tracks[wg] = make_wheel_tracks(NS, wg, ACTIVE_LEN, 360.0, 4.2)

        # 4 tall bronze lantern poles flanking the flanks at x = +-82
        poles = [
            ("nw", (-82.0, 4.0, -34.0), 68.0, (-1.0, 0.0)),
            ("ne", (82.0, 4.0, -34.0), 68.0, (1.0, 0.0)),
            ("sw", (-82.0, 4.0, 34.0), 58.0, (-1.0, 0.2)),
            ("se", (82.0, 4.0, 34.0), 58.0, (1.0, 0.2)),
        ]
        for idx_p, (pname, bpos, ph, adir) in enumerate(poles):
            lg = f"hanging_lantern_t2_{pname}"
            add_lantern_pole(m, f"t2_{pname}", bpos, ph, adir, lg)
            idle_tracks[lg] = make_lantern_tracks(NS, lg, IDLE_LEN, 3.5, 0.0, idx_p * 1.0)
            active_tracks[lg] = make_lantern_tracks(NS, lg, ACTIVE_LEN, 9.5, 1.8, idx_p * 1.0)

        # 2 floating river lantern boats in front canal
        for idx_b, (bname, bpos, byaw) in enumerate([
            ("left", (-46.0, 3.8, 60.0), 18.0),
            ("right", (46.0, 3.8, 60.0), -18.0),
        ]):
            bg = f"river_boat_t2_{bname}"
            add_river_lantern_boat(m, bg, bpos, byaw)
            idle_tracks[bg] = make_boat_tracks(NS, bg, IDLE_LEN, 0.6, 2.2, idx_b * 1.6)
            active_tracks[bg] = make_boat_tracks(NS, bg, ACTIVE_LEN, 1.6, 5.5, idx_b * 1.6)

    elif tier == 3:
        # Grand Double-Eave Sanzu Ferry Shrine Gate at z = -104 (bz=-5 pedestals end at z=-88, clear gap of 16u!)
        gz = -104.0
        m.push_group("t3_grand_shrine_gate", origin=(0, 0, gz))
        # Monumental stone foundation
        m.cube("t3_gate_podium", (0, 32.0, gz - 3.0), (168.0, 64.0, 20.0), "weathered_stone", top_mat="dark_slate")
        # 6 lacquer pillars (lower story)
        for sx in (-72.0, -42.0, -18.0, 18.0, 42.0, 72.0):
            m.cube(f"t3_col_lo_{sx}", (sx, 92.0, gz), (7.5, 58.0, 7.5), "dark_lacquer")
            m.cube(f"t3_cap_lo_{sx}", (sx, 119.0, gz), (10.5, 3.5, 10.5), "verdigris_bronze")
        m.cube("t3_beam_lo", (0, 116.0, gz), (158.0, 5.5, 7.0), "dark_lacquer", top_mat="pale_gold")
        # Lower eave roof (front edge stays <= -90)
        m.profile_mesh(
            "t3_roof_lo",
            (0, 121.0, gz - 4.0),
            sides=4,
            rings=[(0.0, 13.0), (8.0, 9.5), (14.0, 5.5)],
            materials=["roof_tile", "roof_tile"],
            caps=("dark_lacquer", "dark_slate"),
            phase_deg=45.0,
            scale_xz=(6.5, 1.0),
        )
        # Upper lantern pavilion story
        for sx in (-36.0, -14.0, 14.0, 36.0):
            m.cube(f"t3_col_hi_{sx}", (sx, 150.0, gz - 2.0), (6.0, 34.0, 6.0), "dark_lacquer")
        m.cube("t3_upper_sanctum", (0, 150.0, gz - 2.0), (54.0, 24.0, 12.0), "stone_lantern_glow", top_mat="pale_gold")
        m.profile_mesh(
            "t3_roof_hi",
            (0, 166.0, gz - 3.0),
            sides=4,
            rings=[(0.0, 11.5), (7.5, 8.0), (15.0, 3.2), (18.0, 1.0)],
            materials=["roof_tile", "roof_tile", "verdigris_bronze"],
            caps=("dark_lacquer", "pale_gold"),
            phase_deg=45.0,
            scale_xz=(4.4, 1.0),
        )
        m.pop_group()

        # 6 shide tassels along lower beam
        for i, sx in enumerate((-56.0, -30.0, -9.0, 9.0, 30.0, 56.0)):
            g = f"shide_t3_{i}"
            add_shide_tassel(m, g, (sx, 113.0, gz), length=12.0)
            idle_tracks[g] = make_shide_tracks(NS, g, IDLE_LEN, 5.0, i * 0.7)
            active_tracks[g] = make_shide_tracks(NS, g, ACTIVE_LEN, 14.0, i * 0.7)

        # Counter-rotating Dual Soul Wheels hovering above the grand shrine gate
        w_out = "soul_wheel_outer_t3"
        w_in = "soul_wheel_inner_t3"
        add_soul_wheel(m, w_out, (0.0, 212.0, gz - 2.0), radius=26.0, beads=8)
        add_soul_wheel(m, w_in, (0.0, 212.0, gz + 3.0), radius=15.0, beads=6)
        idle_tracks[w_out] = make_wheel_tracks(NS, w_out, IDLE_LEN, 0.0, 2.5)
        idle_tracks[w_in] = make_wheel_tracks(NS, w_in, IDLE_LEN, 0.0, -2.0)
        active_tracks[w_out] = make_wheel_tracks(NS, w_out, ACTIVE_LEN, 360.0, 4.5)
        active_tracks[w_in] = make_wheel_tracks(NS, w_in, ACTIVE_LEN, -360.0, -3.5)

        # 4 Monumental Corner Stone Lantern Towers (outside all 64 pedestals)
        towers = [
            ("nw", (-104.0, 4.0, -96.0), 96.0, (-0.7, -0.7)),
            ("ne", (104.0, 4.0, -96.0), 96.0, (0.7, -0.7)),
            ("sw", (-104.0, 4.0, 84.0), 82.0, (-0.7, 0.7)),
            ("se", (104.0, 4.0, 84.0), 82.0, (0.7, 0.7)),
        ]
        for idx_t, (tname, tpos, th, odir) in enumerate(towers):
            lg = f"hanging_lantern_t3_tower_{tname}"
            add_stone_lantern_tower(m, f"t3_{tname}", tpos, th, lg, odir)
            idle_tracks[lg] = make_lantern_tracks(NS, lg, IDLE_LEN, 3.4, 0.0, idx_t * 1.1)
            active_tracks[lg] = make_lantern_tracks(NS, lg, ACTIVE_LEN, 9.5, 2.0, idx_t * 1.1)

        # 4 Flank Bronze Lantern Poles at x = +-108
        poles = [
            ("w1", (-108.0, 4.0, -36.0), 74.0, (-1.0, 0.0)),
            ("e1", (108.0, 4.0, -36.0), 74.0, (1.0, 0.0)),
            ("w2", (-108.0, 4.0, 26.0), 68.0, (-1.0, 0.0)),
            ("e2", (108.0, 4.0, 26.0), 68.0, (1.0, 0.0)),
        ]
        for idx_p, (pname, bpos, ph, adir) in enumerate(poles):
            lg = f"hanging_lantern_t3_pole_{pname}"
            add_lantern_pole(m, f"t3_{pname}", bpos, ph, adir, lg)
            idle_tracks[lg] = make_lantern_tracks(NS, lg, IDLE_LEN, 3.6, 0.0, idx_p * 0.8)
            active_tracks[lg] = make_lantern_tracks(NS, lg, ACTIVE_LEN, 10.0, 1.8, idx_p * 0.8)

        # 4 Floating Sanzu River Lantern Boats in front canal
        boats = [
            ("l1", (-72.0, 3.8, 86.0), 16.0),
            ("l2", (-40.0, 3.8, 88.0), -12.0),
            ("r1", (40.0, 3.8, 88.0), 12.0),
            ("r2", (72.0, 3.8, 86.0), -16.0),
        ]
        for idx_b, (bname, bpos, byaw) in enumerate(boats):
            bg = f"river_boat_t3_{bname}"
            add_river_lantern_boat(m, bg, bpos, byaw)
            idle_tracks[bg] = make_boat_tracks(NS, bg, IDLE_LEN, 0.7, 2.5, idx_b * 1.2)
            active_tracks[bg] = make_boat_tracks(NS, bg, ACTIVE_LEN, 1.9, 6.2, idx_b * 1.2)

    # --- 6. Normalize winding on EVERY mesh element from source ---
    fixed_meshes = 0
    repaired_caps = 0
    for i, elem in enumerate(m.elements):
        if elem["type"] == "mesh":
            norm_elem, rep = outward_mesh(elem)
            m.elements[i] = norm_elem
            fixed_meshes += rep.reversed_faces
            repaired_caps += rep.repaired_caps
            # Idempotency check
            _, rep2 = outward_mesh(norm_elem)
            assert rep2.reversed_faces == 0 and rep2.repaired_caps == 0, f"Winding not idempotent for {elem['name']}"

    animations = [
        {"name": "idle", "length": IDLE_LEN, "tracks": idle_tracks},
        {"name": "active", "length": ACTIVE_LEN, "tracks": active_tracks},
    ]
    return m, specs, slots_world, animations, fixed_meshes, repaired_caps


# ---------------------------------------------------------------------------
# Strict Geometric Validation (Integer Height, Flat Cap, Zero Overhead Obstruction)
# ---------------------------------------------------------------------------
def validate_tier_geometry(tier: int, doc: dict, specs: list[tuple[int, int, int]]):
    expected_counts = {1: 16, 2: 32, 3: 64}
    assert len(specs) == expected_counts[tier], f"T{tier} expected {expected_counts[tier]} pedestals, got {len(specs)}"

    # Unique (bx, bz) and never on core (0, 0)
    xz_set = {(bx, bz) for bx, _, bz in specs}
    assert len(xz_set) == len(specs), f"T{tier} has duplicate pedestal XZ coordinates!"
    assert (0, 0) not in xz_set, f"T{tier} pedestal overlaps core (0, 0)!"

    # Verify both animations exist and never touch any pedestal or core
    anim_names = {a["name"] for a in doc["animations"]}
    assert {"idle", "active"}.issubset(anim_names), f"T{tier} missing idle/active clips: {anim_names}"
    for anim in doc["animations"]:
        for an in anim["animators"].values():
            gname = an["name"]
            assert not gname.startswith("candle_pedestal_") and not gname.startswith("slot_") and gname != "core_pedestal", (
                f"T{tier} clip {anim['name']} illegally animates static pedestal/core group {gname}"
            )

    # Check every non-preview element's world AABB against every candle's open column
    elems = {e["uuid"]: e for e in doc["elements"]}
    elem_aabbs: list[tuple[str, np.ndarray, np.ndarray]] = []

    def walk(nodes, parents):
        for n in nodes:
            if isinstance(n, dict):
                walk(n.get("children", []), parents + [n])
            elif n in elems:
                e = elems[n]
                if e["name"].startswith("preview_item_"):
                    continue
                fset = mesh_world_faces(e, parents) if e["type"] == "mesh" else cube_world_faces(e, parents)
                pts = np.vstack([p for p, _ in fset])
                elem_aabbs.append((e["name"], pts.min(axis=0), pts.max(axis=0)))

    walk(doc["outliner"], [])

    for idx, (bx, h_blocks, bz) in enumerate(specs):
        assert isinstance(h_blocks, int) and h_blocks >= 1, f"T{tier} slot_{idx} non-integer height {h_blocks}"
        top_y = h_blocks * 16.0
        cx, cz = bx * 16.0, bz * 16.0

        # Verify flat cap top surface is EXACTLY top_y
        cap_matches = [a for a in elem_aabbs if a[0] == f"ped_{idx}_flat_cap"]
        assert len(cap_matches) == 1, f"T{tier} missing flat cap for slot_{idx}"
        _, clo, chi = cap_matches[0]
        assert abs(chi[1] - top_y) < 1e-4, f"T{tier} slot_{idx} cap top {chi[1]} != {top_y}"

        # Verify ZERO obstruction in the open column above the pedestal:
        # X in [cx - 7.4, cx + 7.4], Z in [cz - 7.4, cz + 7.4], Y > top_y + 0.05 (all the way to sky!)
        col_lo = np.array([cx - 7.4, top_y + 0.05, cz - 7.4])
        col_hi = np.array([cx + 7.4, 9999.0, cz + 7.4])
        for ename, elo, ehi in elem_aabbs:
            if np.all(ehi > col_lo) and np.all(elo < col_hi):
                raise AssertionError(
                    f"T{tier} candle slot_{idx} at ({bx}, H={h_blocks}, {bz}) obstructed by '{ename}' "
                    f"AABB [{elo.round(2)} .. {ehi.round(2)}] vs candle column [{col_lo.round(2)} ..]"
                )


# ---------------------------------------------------------------------------
# Custom High-Density Previews (5-in-1 Sheet, Slot Map, 1:1 Lineup)
# ---------------------------------------------------------------------------
def render_bousen_5in1(doc: dict, atlas: np.ndarray, stats: dict, tier: int, specs: list[tuple[int, int, int]], out_path: Path):
    bg_rgb = (16, 22, 30)
    faces_empty = extract_scene_faces(doc, hide_preview=True)
    faces_full = extract_scene_faces(doc, hide_preview=False)
    lo = np.array(stats["bbox_min_units"])
    hi = np.array(stats["bbox_max_units"])
    mid = (lo + hi) * 0.5 + np.array([0.0, 4.0, 0.0])
    span = float(max(hi - lo) * 1.28)

    pw, ph = 460, 460
    title = f"Bousen T{tier} ({len(specs)} Candles)"
    v_front = render_view(faces_full, atlas, pw, ph, mid, span, 0, 10, f"{title} | Front (+Z)", bg_rgb)
    v_side = render_view(faces_full, atlas, pw, ph, mid, span, 90, 10, f"{title} | Side (+X)", bg_rgb)
    v_top = render_view(faces_full, atlas, pw, ph, mid, span * 1.02, 0, 80, f"{title} | Top", bg_rgb)
    v_empty = render_view(faces_empty, atlas, pw, ph, mid, span * 1.04, 30, 24, f"{title} | Empty Flat Pedestals", bg_rgb)
    v_full = render_view(faces_full, atlas, pw, ph, mid, span * 1.04, 30, 24, f"{title} | Preview Candles Lit", bg_rgb)

    sheet = Image.new("RGB", (pw * 3 + 8, ph * 2 + 4), (36, 46, 58))
    sheet.paste(v_front, (0, 0))
    sheet.paste(v_side, (pw + 4, 0))
    sheet.paste(v_top, (pw * 2 + 8, 0))
    sheet.paste(v_empty, (0, ph + 4))
    sheet.paste(v_full, (pw + 4, ph + 4))

    info = Image.new("RGB", (pw, ph), (20, 26, 34))
    d = ImageDraw.Draw(info)
    sx, sy, sz = stats["static_size_blocks"]
    cx, cy, cz = stats["clearance_blocks"]
    height_counts: dict[int, int] = {}
    for _, h, _ in specs:
        height_counts[h] = height_counts.get(h, 0) + 1
    tier_dist = ", ".join(f"H={h}:{c}" for h, c in sorted(height_counts.items()))

    lines = [
        f"Bousen Lantern Altar - Tier {tier}",
        "=" * 40,
        f"Business ID : gensokyou:bousen_circle",
        f"Static Size : {sx:.1f} x {sz:.1f} x {sy:.1f} blocks",
        f"Clearance   : {cx} x {cz} x {cy} blocks",
        f"Quads       : {stats['total_quads']} (static {stats['static_quads']} / anim {stats['dynamic_quads']})",
        f"Elements    : {stats['mesh_elements']} meshes, {stats['cube_elements']} cubes",
        f"Animations  : idle (6.0s), active (4.0s)",
        f"Candles     : {len(specs)} integer-height flat pedestals",
        f"Height Dist : {tier_dist}",
        "Top Cap     : Flat 14.4u at exact y = H*16u",
        "Overhead    : 100% open sky column verified",
        "Slot Order  : deterministic (H, bz, bx)",
        "-" * 40,
        "Height Layers (block top Y):",
    ]
    for h in sorted(height_counts):
        subset = [i for i, (_, hh, _) in enumerate(specs) if hh == h]
        lines.append(f"  H={h} ({h*16:2d}u): slot_{subset[0]}..slot_{subset[-1]} ({len(subset)} pcs)")

    y = 20
    for line in lines:
        d.text((18, y), line, fill=(214, 232, 246), font_size=14)
        y += 23
    sheet.paste(info, (pw * 2 + 8, ph + 4))
    sheet.save(out_path)


def render_bousen_slot_map(all_specs: dict[int, list[tuple[int, int, int]]], all_stats: dict[str, dict], out_path: Path):
    cw, ch = 520, 520
    sheet = Image.new("RGB", (cw * 3 + 8, ch + 56), (18, 24, 32))
    draw_all = ImageDraw.Draw(sheet)
    draw_all.text(
        (16, 12),
        "Bousen Lantern Altar (bousen_circle) - Stable Candle Slot Map (Color = Integer Height H, Order = H,z,x)",
        fill=(218, 236, 248),
        font_size=15,
    )
    height_colors = {
        1: (106, 206, 198),  # H=1 Soul Cyan
        2: (226, 192, 92),   # H=2 Pale Gold
        3: (232, 138, 86),   # H=3 Warm Amber
        4: (192, 122, 236),  # H=4 Violet Glow
    }
    # Legend
    lx = 16
    for h, col in height_colors.items():
        draw_all.rectangle([lx, 34, lx + 14, 48], fill=col, outline=(240, 244, 248))
        draw_all.text((lx + 18, 34), f"H={h} ({h*16}u)", fill=(200, 218, 234), font_size=12)
        lx += 108

    for idx, tier in enumerate((1, 2, 3)):
        st = all_stats[f"tier_{tier}"]
        specs = all_specs[tier]
        tile = Image.new("RGB", (cw, ch), (24, 30, 40))
        d = ImageDraw.Draw(tile)
        ox, oy = cw // 2, ch // 2
        max_blk = {1: 5.2, 2: 6.2, 3: 8.2}[tier]
        sc = (cw * 0.44) / (max_blk * 16.0)

        # 1-block grid
        step = 16.0 * sc
        for g in range(-8, 9):
            gx = int(ox + g * step)
            gy = int(oy + g * step)
            if 0 <= gx < cw:
                d.line([(gx, 0), (gx, ch)], fill=(38, 46, 58), width=1)
            if 0 <= gy < ch:
                d.line([(0, gy), (cw, gy)], fill=(38, 46, 58), width=1)

        lo_x, _, lo_z = st["bbox_min_units"]
        hi_x, _, hi_z = st["bbox_max_units"]
        d.rectangle([ox + lo_x * sc, oy + lo_z * sc, ox + hi_x * sc, oy + hi_z * sc], outline=(120, 154, 188), width=2)

        # Core marker
        d.ellipse([ox - 9, oy - 9, ox + 9, oy + 9], fill=(78, 178, 178), outline=(240, 250, 255), width=2)
        d.text((ox - 24, oy - 24), "Core(0,0)", fill=(224, 244, 250), font_size=11)
        d.line([(ox, oy + 14), (ox, ch - 24)], fill=(104, 176, 224), width=2)
        d.text((ox - 28, ch - 20), "+Z Front", fill=(142, 206, 248), font_size=12)

        rad = 12 if tier < 3 else 10
        fsize = 11 if tier < 3 else 9
        for si, (bx, h, bz) in enumerate(specs):
            px = int(ox + bx * 16.0 * sc)
            py = int(oy + bz * 16.0 * sc)
            col = height_colors[h]
            d.ellipse([px - rad, py - rad, px + rad, py + rad], fill=col, outline=(248, 248, 244), width=1)
            txt = str(si)
            d.text((px - (5 if si >= 10 else 3), py - 6), txt, fill=(18, 20, 24), font_size=fsize)

        d.text(
            (12, 10),
            f"Tier {tier} - {len(specs)} Candles | Clearance {st['clearance_blocks'][0]}x{st['clearance_blocks'][2]}x{st['clearance_blocks'][1]}",
            fill=(220, 238, 250),
            font_size=13,
        )
        sheet.paste(tile, (idx * (cw + 4), 54))

    sheet.save(out_path)


def build_bousen_lineup(docs: list[dict], atlas: np.ndarray, atlas_b64: str):
    bg_rgb = (16, 22, 30)
    offsets = [-240.0, -50.0, 200.0]
    all_faces = []
    lineup_builder = ModelBuilder(f"{PREFIX}_all_tiers_lineup", NS, {})

    for idx, (tier, doc, ox) in enumerate(zip((1, 2, 3), docs, offsets)):
        all_faces.extend(extract_scene_faces(doc, hide_preview=False, offset=(ox, 0.0, 0.0)))
        g = {
            "name": f"tier_{tier}",
            "origin": [ox, 0.0, 0.0],
            "rotation": [0.0, 0.0, 0.0],
            "color": idx,
            "uuid": make_uid(NS, f"lineup/tier_{tier}"),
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
            new_id = make_uid(NS, f"lineup/t{tier}/{e['uuid']}")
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
                    ng["uuid"] = make_uid(NS, f"lineup/t{tier}/g/{n['uuid']}")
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

    pw, ph = 460, 380
    titles = [
        "Tier 1 - Riverbank Vigil (16 Candles)",
        "Tier 2 - Ferry Gatehouse (32 Candles)",
        "Tier 3 - Sanzu Thousand-Lantern Shrine (64 Candles)",
    ]
    top_row = []
    for doc, title in zip(docs, titles):
        f = extract_scene_faces(doc, hide_preview=False)
        pts = np.vstack([p for p, _ in f])
        mid = (pts.min(axis=0) + pts.max(axis=0)) * 0.5 + np.array([0.0, 4.0, 0.0])
        span = float(max(pts.max(axis=0) - pts.min(axis=0)) * 1.28)
        top_row.append(render_view(f, atlas, pw, ph, mid, span, 28, 22, title, bg_rgb))

    pano_w = pw * 3 + 8
    pano_h = 520
    pano = render_view(
        all_faces,
        atlas,
        pano_w,
        pano_h,
        center=(-10.0, 96.0, -10.0),
        span=390.0,
        yaw_deg=18,
        pitch_deg=18,
        label="Bousen Lantern Altar (T1 / T2 / T3) - 1:1 Scale Lineup",
        bg_rgb=bg_rgb,
    )
    canvas = Image.new("RGB", (pano_w, ph + pano_h + 4), (36, 46, 58))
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

    docs = []
    all_stats = {}
    all_specs = {}

    for tier in (1, 2, 3):
        b, specs, slots_world, anims, fixed_meshes, repaired_caps = build_tier(tier)
        doc = make_bbmodel_doc(b, ATLAS_FILENAME, atlas_b64, anims)
        validate_tier_geometry(tier, doc, specs)

        bb_path = OUT_DIR / f"{PREFIX}_tier_{tier}.bbmodel"
        bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

        st = compute_stats(doc, slots_world)
        st["tier"] = tier
        st["animations"] = [{"name": a["name"], "length_sec": a["length"], "animated_bones": len(a["tracks"])} for a in anims]
        st["pedestal_grid_specs"] = [{"slot": f"slot_{i}", "bx": bx, "top_y_blocks": h, "bz": bz} for i, (bx, h, bz) in enumerate(specs)]
        st["winding_fixed_faces"] = fixed_meshes
        st["winding_repaired_caps"] = repaired_caps
        st["overhead_clearance_verified"] = True

        all_stats[f"tier_{tier}"] = st
        all_specs[tier] = specs
        docs.append(doc)

        render_bousen_5in1(doc, atlas_np, st, tier, specs, OUT_DIR / f"preview_tier_{tier}.png")
        print(
            f"[bousen_circle] T{tier}: size={st['static_size_blocks']} blk | clearance={st['clearance_blocks']} | "
            f"candles={len(specs)} | quads={st['total_quads']} (static {st['static_quads']} / anim {st['dynamic_quads']}) | "
            f"clips=[idle, active] | overhead_clear=PASS"
        )

    render_bousen_slot_map(all_specs, all_stats, OUT_DIR / "slot_map.png")
    build_bousen_lineup(docs, atlas_np, atlas_b64)
    (OUT_DIR / "stats.json").write_text(json.dumps(all_stats, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"[bousen_circle] All assets generated and verified in {OUT_DIR}")


if __name__ == "__main__":
    main()
