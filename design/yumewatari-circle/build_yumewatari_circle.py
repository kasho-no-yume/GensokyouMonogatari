"""Build Tier 0, Tier 1, and Tier 2 Blockbench (.bbmodel) sources, shared pixel
atlas, 5-in-1 preview sheets, 1:1 tier lineup, bed-zone + slot map, and stats
for `gensokyou:yumewatari_circle` (梦渡之座).

Key structural invariants:
- 1 block = 16 Blockbench units. Core block occupies (0, 0, 0) -> y in [0, 16].
- Every tier provides a continuous integer-height flat platform top at exact
  y = 16.0 (1.0 block) so players can place full 2x1 vanilla beds at y = 1
  (coreY + 1), with unobstructed headroom to y >= 48 (2.0+ blocks above top).
- Legacy offering slot counts: T0 = 0, T1 = 4, T2 = 8 (stable IDs slot_0..N-1).
- Every tier carries a seamless `idle` loop animating only decorative veils,
  bells, charms, and high-altitude dream rings — never moving the platform or
  real beds.
- No recipe or material cost file is generated here (out of scope for model design).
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
    add_preview_tool,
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
)

OUT_DIR = Path(__file__).resolve().parent
NS = "yumewatari_circle"
PREFIX = "yumewatari_circle"

# 4x4 grid of 64x64 tiles inside 256x256 atlas
UV_MAP: dict[str, tuple[int, int, int, int]] = {
    "wood_dark":     (2,   2,   62,  62),
    "wood_tatami":   (66,  2,   126, 62),
    "wood_warm":     (130, 2,   190, 62),
    "stone_base":    (194, 2,   254, 62),
    "copper_patina": (2,   66,  62,  126),
    "copper_dark":   (66,  66,  126, 126),
    "copper_gold":   (130, 66,  190, 126),
    "veil_lavender": (194, 66,  254, 126),
    "veil_deep":     (2,   130, 62,  190),
    "dream_glow":    (66,  130, 126, 190),
    "mist_water":    (130, 130, 190, 190),
    "lattice_glow":  (194, 130, 254, 190),
    "core_seal":     (2,   194, 62,  254),
    "cushion_plum":  (66,  194, 126, 254),
    "preview_gem":   (130, 194, 190, 254),
    "preview_gold":  (194, 194, 254, 254),
}


def build_atlas() -> Image.Image:
    """Generate a cohesive 256x256 pixel-art texture atlas for Yumewatari Circle."""
    arr = np.zeros((TEX_SIZE, TEX_SIZE, 4), dtype=np.uint8)

    def fill_tile(col: int, row: int, fn):
        ox, oy = col * 64, row * 64
        for y in range(64):
            for x in range(64):
                arr[oy + y, ox + x] = fn(x, y)

    # (0,0) wood_dark: deep walnut/ebony timber with subtle horizontal grain
    def tex_wood_dark(x, y):
        n = hash2(x // 2, y // 4, 11)
        grain = math.sin(y * 0.45 + hash2(x // 4, 0, 13) * 3.0) * 6.0
        seam = -10.0 if (y % 16 == 0) else 0.0
        v = grain + (n - 0.5) * 10.0 + seam
        return clamp_rgb(56 + v, 40 + v * 0.78, 38 + v * 0.75)

    # (1,0) wood_tatami: warm woven sleeping platform mat / cypress deck
    def tex_wood_tatami(x, y):
        border = (x < 3 or x >= 61 or y < 3 or y >= 61)
        if border:
            n = hash2(x, y, 21) * 8.0 - 4.0
            return clamp_rgb(66 + n, 52 + n, 76 + n)  # muted plum-wood tatami edging
        weave = ((x + y) % 4 == 0) * 6.0 - ((x - y) % 4 == 0) * 4.0
        plank = -6.0 if (y % 16 == 0) else 0.0
        n = (hash2(x, y // 2, 23) - 0.5) * 8.0
        v = weave + plank + n
        return clamp_rgb(164 + v, 142 + v * 0.92, 108 + v * 0.8)

    # (2,0) wood_warm: lacquered cedar for railings, pedestals, screen frames
    def tex_wood_warm(x, y):
        n = (hash2(x // 2, y, 31) - 0.5) * 12.0
        grain = math.sin(x * 0.35 + y * 0.08) * 5.0
        return clamp_rgb(108 + n + grain, 64 + (n + grain) * 0.65, 52 + (n + grain) * 0.55)

    # (3,0) stone_base: cool slate plinth stone with chiseled bevel
    def tex_stone_base(x, y):
        bevel = 8.0 if (x < 3 or y < 3) else (-9.0 if (x >= 61 or y >= 61) else 0.0)
        joint = -12.0 if (y == 32 or (x == 32 and y < 32) or (x == 16 and y >= 32)) else 0.0
        n = (hash2(x // 2, y // 2, 41) - 0.5) * 14.0
        v = bevel + joint + n
        return clamp_rgb(76 + v, 80 + v, 94 + v)

    # (0,1) copper_patina: oxidized verdigris roof tiles with scalloped ribbing
    def tex_copper_patina(x, y):
        rib = math.sin(x * math.tau / 16.0) * 9.0
        row_step = -11.0 if (y % 16 == 0) else (6.0 if (y % 16 == 1) else 0.0)
        n = (hash2(x, y, 51) - 0.5) * 12.0
        patina = hash2(x // 4, y // 4, 53) * 16.0
        v = rib + row_step + n
        return clamp_rgb(72 + v * 0.7 - patina * 0.2, 144 + v + patina * 0.5, 134 + v * 0.9 + patina * 0.4)

    # (1,1) copper_dark: deeper verdigris ridge & under-eave trim
    def tex_copper_dark(x, y):
        n = (hash2(x // 2, y // 2, 61) - 0.5) * 12.0
        band = 8.0 if (y % 8 < 2) else 0.0
        return clamp_rgb(48 + n, 96 + n + band, 94 + n + band)

    # (2,1) copper_gold: antique bronze-gold fittings, bells, finials
    def tex_copper_gold(x, y):
        n = (hash2(x, y, 71) - 0.5) * 14.0
        sheen = math.sin((x + y) * 0.16) * 12.0
        return clamp_rgb(196 + n + sheen, 162 + n * 0.8 + sheen * 0.8, 96 + n * 0.5 + sheen * 0.4)

    # (3,1) veil_lavender: soft translucent-feel lilac dream curtain fabric
    def tex_veil_lavender(x, y):
        pleat = math.sin(x * math.tau / 16.0) * 14.0
        grad = (y / 64.0) * 16.0
        thread = (hash2(x, y // 3, 81) - 0.5) * 8.0
        trim = (y >= 58)
        if trim:
            return clamp_rgb(204 + thread, 174 + thread, 132 + thread)
        v = pleat + thread
        return clamp_rgb(176 + v - grad * 0.3, 148 + v * 0.85 - grad * 0.3, 218 + v * 0.9 - grad * 0.15)

    # (0,2) veil_deep: twilight plum curtain folds and tassels
    def tex_veil_deep(x, y):
        pleat = math.sin(x * math.tau / 12.0) * 11.0
        n = (hash2(x, y // 2, 91) - 0.5) * 9.0
        return clamp_rgb(108 + pleat + n, 76 + pleat * 0.8 + n, 152 + pleat + n)

    # (1,2) dream_glow: luminous moonlit lilac crystal & dream seal glow
    def tex_dream_glow(x, y):
        dx, dy = (x - 31.5) / 31.5, (y - 31.5) / 31.5
        d = math.hypot(dx, dy)
        pulse = max(0.0, 1.0 - d * 0.75) * 32.0
        n = (hash2(x // 2, y // 2, 101) - 0.5) * 10.0
        return clamp_rgb(218 + pulse * 0.8 + n, 206 + pulse * 0.9 + n, 250 + pulse * 0.3 + n)

    # (2,2) mist_water: dream canal serene violet-teal shimmer
    def tex_mist_water(x, y):
        wave = math.sin(x * 0.25 + math.sin(y * 0.2) * 2.0) * 12.0
        n = (hash2(x // 2, y // 2, 111) - 0.5) * 10.0
        return clamp_rgb(86 + wave + n, 112 + wave * 0.9 + n, 168 + wave + n)

    # (3,2) lattice_glow: upper clerestory shoji paper softly lit from within
    def tex_lattice_glow(x, y):
        if x % 16 < 2 or y % 16 < 2:
            return clamp_rgb(58, 42, 40)
        n = (hash2(x // 2, y // 2, 121) - 0.5) * 8.0
        return clamp_rgb(214 + n, 198 + n, 236 + n)

    # (0,3) core_seal: ornate circular dream compass inlay for core (0,0,0)
    def tex_core_seal(x, y):
        dx, dy = x - 31.5, y - 31.5
        r = math.hypot(dx, dy)
        ang = math.atan2(dy, dx)
        if 25 <= r <= 29:
            return clamp_rgb(84, 152, 142)  # copper patina outer ring
        if 20 <= r < 25:
            return clamp_rgb(196, 166, 104)  # bronze ring
        if 12 <= r <= 15:
            return clamp_rgb(218, 206, 252)  # glowing crescent ring
        if r < 10:
            # crescent moon motif
            off = math.hypot(dx - 3.5, dy + 1.5)
            if off > 6.5:
                return clamp_rgb(232, 224, 255)
            return clamp_rgb(82, 60, 122)
        spokes = abs(math.sin(ang * 4.0)) < 0.08 and r < 25
        if spokes:
            return clamp_rgb(186, 156, 98)
        n = (hash2(x, y, 131) - 0.5) * 8.0
        return clamp_rgb(76 + n, 60 + n, 104 + n)

    # (1,3) cushion_plum: offering pedestal silk cushion
    def tex_cushion_plum(x, y):
        edge = (x < 6 or x >= 58 or y < 6 or y >= 58)
        if edge:
            return clamp_rgb(192, 160, 96)
        n = (hash2(x, y, 141) - 0.5) * 10.0
        return clamp_rgb(126 + n, 86 + n, 162 + n)

    # (2,3) preview_gem: amethyst dream token preview material
    def tex_preview_gem(x, y):
        n = (hash2(x, y, 151) - 0.5) * 14.0
        return clamp_rgb(206 + n, 164 + n, 248 + n)

    # (3,3) preview_gold: warm gold accent for preview offering
    def tex_preview_gold(x, y):
        n = (hash2(x, y, 161) - 0.5) * 12.0
        return clamp_rgb(232 + n, 200 + n, 122 + n)

    tiles = [
        (0, 0, tex_wood_dark),
        (1, 0, tex_wood_tatami),
        (2, 0, tex_wood_warm),
        (3, 0, tex_stone_base),
        (0, 1, tex_copper_patina),
        (1, 1, tex_copper_dark),
        (2, 1, tex_copper_gold),
        (3, 1, tex_veil_lavender),
        (0, 2, tex_veil_deep),
        (1, 2, tex_dream_glow),
        (2, 2, tex_mist_water),
        (3, 2, tex_lattice_glow),
        (0, 3, tex_core_seal),
        (1, 3, tex_cushion_plum),
        (2, 3, tex_preview_gem),
        (3, 3, tex_preview_gold),
    ]
    for col, row, fn in tiles:
        fill_tile(col, row, fn)

    return Image.fromarray(arr, mode="RGBA")


# ---------------------------------------------------------------------------
# Reusable architectural building blocks
# ---------------------------------------------------------------------------

def add_integer_platform(
    m: ModelBuilder,
    tag: str,
    width_x: float,
    depth_z: float,
    center_x: float = 0.0,
    center_z: float = 0.0,
    with_core_seal: bool = True,
):
    """Build an exact 1-block-tall (y in [0, 16]) flat bed-ready platform.

    Lower stone footing y=[0, 5], timber beam band y=[5, 14], flush tatami deck
    y=[14, 16] so top surface is strictly flat at y = 16.0.
    """
    m.cube(f"{tag}_stone_foot", (center_x, 2.5, center_z), (width_x + 2.0, 5.0, depth_z + 2.0), "stone_base")
    m.cube(f"{tag}_timber_body", (center_x, 9.5, center_z), (width_x, 9.0, depth_z), "wood_dark")
    m.cube(f"{tag}_tatami_deck", (center_x, 15.0, center_z), (width_x - 2.0, 2.0, depth_z - 2.0), "wood_dark", top_mat="wood_tatami")
    # Flush perimeter trim rails (top also at y=16.0, zero protrusion into bed area)
    hw, hd = width_x * 0.5, depth_z * 0.5
    m.cube(f"{tag}_trim_n", (center_x, 15.0, center_z - hd + 0.5), (width_x, 2.0, 1.0), "wood_warm")
    m.cube(f"{tag}_trim_s", (center_x, 15.0, center_z + hd - 0.5), (width_x, 2.0, 1.0), "wood_warm")
    m.cube(f"{tag}_trim_w", (center_x - hw + 0.5, 15.0, center_z), (1.0, 2.0, depth_z - 2.0), "wood_warm")
    m.cube(f"{tag}_trim_e", (center_x + hw - 0.5, 15.0, center_z), (1.0, 2.0, depth_z - 2.0), "wood_warm")

    if with_core_seal:
        # Flush inlaid core indicator at (0, 0, 0), top at y=16.05 (visually clear, walkable)
        m.cube(f"{tag}_core_inlay", (0.0, 15.55, 0.0), (14.0, 1.0, 14.0), "copper_gold", top_mat="core_seal")


def add_pedestal(m: ModelBuilder, idx: int, x: float, z: float, base_y: float = 16.0) -> tuple[float, float, float]:
    """Build an octagonal Japanese offering table (height 12px -> top at base_y+12).

    Returns the floating offering display center (x, base_y + 17.5, z).
    """
    m.profile_mesh(
        f"pedestal_body_{idx}",
        (x, base_y, z),
        sides=8,
        rings=[
            (0.0, 5.4),
            (2.0, 4.8),
            (4.5, 3.2),
            (9.0, 3.6),
            (11.0, 5.6),
            (12.0, 5.8),
        ],
        materials=["stone_base", "wood_dark", "wood_warm", "wood_dark", "copper_patina"],
        caps=("stone_base", "cushion_plum"),
    )
    # Corner bronze studs on rim
    for a_idx in range(4):
        ang = math.radians(45 + a_idx * 90)
        sx = x + math.cos(ang) * 5.0
        sz = z + math.sin(ang) * 5.0
        m.cube(f"pedestal_stud_{idx}_{a_idx}", (sx, base_y + 11.6, sz), (1.4, 1.2, 1.4), "copper_gold")
    return (x, base_y + 17.5, z)


def add_pillar(m: ModelBuilder, tag: str, x: float, z: float, y0: float, y1: float, radius: float = 2.6):
    """Build a timber column with stone base shoe and bronze capital ring."""
    h = y1 - y0
    m.profile_mesh(
        f"{tag}_shoe",
        (x, y0, z),
        sides=8,
        rings=[(0.0, radius + 1.2), (3.0, radius + 0.8), (4.5, radius)],
        materials=["stone_base", "copper_gold"],
        caps=("stone_base", "copper_gold"),
    )
    m.profile_mesh(
        f"{tag}_shaft",
        (x, y0 + 4.0, z),
        sides=8,
        rings=[(0.0, radius), (h - 7.0, radius * 0.94)],
        materials=["wood_dark"],
        caps=(None, None),
    )
    m.profile_mesh(
        f"{tag}_cap",
        (x, y1 - 3.5, z),
        sides=8,
        rings=[(0.0, radius * 0.94), (1.8, radius + 1.1), (3.5, radius + 1.6)],
        materials=["copper_gold", "copper_dark"],
        caps=(None, "wood_dark"),
    )


def add_veil_drape(
    m: ModelBuilder,
    tag: str,
    pivot: tuple[float, float, float],
    width: float,
    drop: float,
    facing_axis: str = "Z",
):
    """Build a multi-panel gently pleated lavender curtain hanging down from world-space pivot."""
    ox, oy, oz = pivot
    panels = 3
    pw = width / panels
    for i in range(panels):
        offset = (i - (panels - 1) * 0.5) * pw
        tilt = (i - 1) * 4.0
        mat = "veil_lavender" if i == 1 else "veil_deep"
        if facing_axis == "Z":
            m.cube(
                f"{tag}_up_{i}",
                (ox + offset, oy - drop * 0.28, oz),
                (pw * 0.96, drop * 0.56, 0.8),
                mat,
                rotation=(4.0, tilt, 0.0),
                origin=(ox + offset, oy, oz),
            )
            m.cube(
                f"{tag}_lo_{i}",
                (ox + offset, oy - drop * 0.76, oz + 0.5),
                (pw * 0.92, drop * 0.46, 0.7),
                "veil_lavender",
                rotation=(-3.0, tilt, 0.0),
                origin=(ox + offset, oy - drop * 0.52, oz),
            )
        else:
            m.cube(
                f"{tag}_up_{i}",
                (ox, oy - drop * 0.28, oz + offset),
                (0.8, drop * 0.56, pw * 0.96),
                mat,
                rotation=(0.0, tilt, 4.0),
                origin=(ox, oy, oz + offset),
            )
            m.cube(
                f"{tag}_lo_{i}",
                (ox + 0.5, oy - drop * 0.76, oz + offset),
                (0.7, drop * 0.46, pw * 0.92),
                "veil_lavender",
                rotation=(0.0, tilt, -3.0),
                origin=(ox, oy - drop * 0.52, oz + offset),
            )
    if facing_axis == "Z":
        m.cube(f"{tag}_rod", (ox, oy - 0.5, oz), (width + 2.0, 1.2, 1.2), "copper_gold")
    else:
        m.cube(f"{tag}_rod", (ox, oy - 0.5, oz), (1.2, 1.2, width + 2.0), "copper_gold")


def add_dream_bell(
    m: ModelBuilder,
    tag: str,
    pivot: tuple[float, float, float],
    cord_len: float = 5.0,
):
    """Build a hanging bronze wind-bell with a lilac tassel under world-space pivot."""
    ox, oy, oz = pivot
    m.cube(f"{tag}_cord", (ox, oy - cord_len * 0.5, oz), (0.6, cord_len, 0.6), "copper_gold")
    by = oy - cord_len
    m.profile_mesh(
        f"{tag}_bell",
        (ox, by - 4.0, oz),
        sides=6,
        rings=[(0.0, 2.2), (1.6, 1.7), (3.4, 1.1), (4.0, 0.7)],
        materials=["copper_gold", "copper_patina", "copper_gold"],
        caps=("copper_dark", "copper_gold"),
    )
    m.cube(f"{tag}_tassel", (ox, by - 6.8, oz), (1.0, 4.2, 1.0), "veil_lavender")


def add_hip_roof(
    m: ModelBuilder,
    tag: str,
    eave_y: float,
    half_x: float,
    half_z: float,
    rise: float,
    ridge_half_x: float = 0.0,
    ridge_half_z: float = 0.0,
    mat_top: str = "copper_patina",
    mat_under: str = "copper_dark",
):
    """Build a continuous 4-slope pitched roof with upturned corner hip beams (no block stairs)."""
    # Continuous sloped roof prism via 4-sided profile_mesh (flat-aligned square/rect)
    # Using rotated quad-slope planes for crisp rectangular hip/gable proportions:
    # Build as a closed lofted mesh with exact rectangular eave -> ridge profile.
    cx, cz = 0.0, 0.0
    # 3 vertical rings for gentle concave Japanese pagoda curve
    rings_def = [
        (0.0, half_x, half_z),
        (rise * 0.42, half_x * 0.62 + ridge_half_x * 0.38, half_z * 0.62 + ridge_half_z * 0.38),
        (rise, max(2.0, ridge_half_x), max(2.0, ridge_half_z)),
    ]
    verts: dict[str, list[float]] = {}
    faces: dict[str, dict] = {}
    corners = [(-1, -1), (1, -1), (1, 1), (-1, 1)]
    for j, (ry, rx, rz) in enumerate(rings_def):
        for i, (sx, sz) in enumerate(corners):
            verts[f"o{j}{i}"] = [round(sx * rx, 4), round(ry, 4), round(sz * rz, 4)]
    # Underside inner ring for solid closed thickness
    thick = 2.6
    for i, (sx, sz) in enumerate(corners):
        verts[f"u{i}"] = [round(sx * (half_x - 2.0), 4), round(-thick, 4), round(sz * (half_z - 2.0), 4)]

    def add_q(keys, mat):
        u0, v0, u1, v1 = m.uv[mat]
        faces[f"f{len(faces):06x}"] = {
            "vertices": keys,
            "uv": {k: list(pt) for k, pt in zip(keys, [(u0, v1), (u1, v1), (u1, v0), (u0, v0)])},
            "texture": 0,
        }

    # Outer sloped roof faces (counter-clockwise outward normal)
    for j in range(len(rings_def) - 1):
        for i in range(4):
            i1 = (i + 1) % 4
            add_q([f"o{j}{i1}", f"o{j}{i}", f"o{j+1}{i}", f"o{j+1}{i1}"], mat_top)
    # Top cap
    add_q(["o23", "o22", "o21", "o20"], mat_under)
    # Eave fascia skirt
    for i in range(4):
        i1 = (i + 1) % 4
        add_q([f"u{i1}", f"u{i}", f"o0{i}", f"o0{i1}"], mat_under)
    # Underside soffit ceiling
    add_q(["u0", "u1", "u2", "u3"], "wood_dark")

    elem = {
        "type": "mesh",
        "name": f"{tag}_roof_shell",
        "uuid": m._next_uid(f"{tag}_roof_shell"),
        "origin": [cx, round(eave_y, 4), cz],
        "rotation": [0.0, 0.0, 0.0],
        "vertices": verts,
        "faces": faces,
        "shading": "flat",
        "visibility": True,
        "export": True,
    }
    m._attach(elem)

    # Upturned curved corner hip ridges (4 bezier tubes)
    for idx, (sx, sz) in enumerate(corners):
        p_top = (sx * max(2.0, ridge_half_x), eave_y + rise + 0.5, sz * max(2.0, ridge_half_z))
        p_mid = (sx * (half_x * 0.72), eave_y + rise * 0.25, sz * (half_z * 0.72))
        p_tip = (sx * (half_x + 4.5), eave_y + 3.2, sz * (half_z + 4.5))
        m.bezier_tube_mesh(
            f"{tag}_hip_ridge_{idx}",
            p_top,
            p_mid,
            p_tip,
            radius_start=1.6,
            radius_mid=1.4,
            radius_end=1.1,
            segments=6,
            sides=6,
            mat="copper_dark",
            accent_mat="copper_gold",
            jitter_amp=0.0,
            cap_ends=True,
        )

    # Main ridge beam
    if ridge_half_x >= ridge_half_z:
        m.cube(f"{tag}_main_ridge", (0.0, eave_y + rise + 1.8, 0.0), (max(6.0, ridge_half_x * 2 + 4.0), 3.2, 3.6), "copper_dark", top_mat="copper_gold")
    else:
        m.cube(f"{tag}_main_ridge", (0.0, eave_y + rise + 1.8, 0.0), (3.6, 3.2, max(6.0, ridge_half_z * 2 + 4.0)), "copper_dark", top_mat="copper_gold")


# ---------------------------------------------------------------------------
# Tier 0: 渡梦榻 (0 pedestals, 5x5 flat bed deck at y=16.0)
# ---------------------------------------------------------------------------

def build_tier_0():
    m = ModelBuilder(f"{PREFIX}_tier_0", NS, UV_MAP)

    # 1. Static integer-height flat platform (5x5 blocks = 80x80 px, top y=16.0)
    m.push_group("static_base")
    add_integer_platform(m, "t0_base", width_x=80.0, depth_z=80.0, with_core_seal=True)
    # Front (+Z) walkable ramp step: 3 blocks wide (48px), z from 40 to 52
    m.sloped_ramp_mesh(
        "t0_front_ramp",
        center=(0.0, 0.0, 46.0),
        width=48.0,
        length=12.0,
        h_low=1.0,
        h_high=16.0,
        direction="+Z",
        top_mat="wood_warm",
        side_mat="stone_base",
    )
    # Low side curb accents on west/east outer edges (flush height y=16.0)
    m.cube("t0_step_cheek_w", (-25.0, 6.0, 46.0), (2.4, 12.0, 12.0), "wood_dark", top_mat="copper_gold")
    m.cube("t0_step_cheek_e", (25.0, 6.0, 46.0), (2.4, 12.0, 12.0), "wood_dark", top_mat="copper_gold")
    m.pop_group()

    # 2. Static north dream screen & slender eaves (strictly along north edge z=-39,
    #    keeping the 5x5 top deck clear for beds)
    m.push_group("static_architecture")
    for idx, px in enumerate((-35.0, -14.0, 14.0, 35.0)):
        add_pillar(m, f"t0_post_{idx}", px, -39.0, 16.0, 54.0, radius=2.0)
    # Upper crossbeam & decorative shoji transom (y=46..54, well above bed level)
    m.cube("t0_lintel_top", (0.0, 52.5, -39.0), (76.0, 3.0, 3.2), "wood_dark", top_mat="copper_gold")
    m.cube("t0_transom_mid", (0.0, 47.0, -39.0), (26.0, 7.0, 1.4), "lattice_glow")
    m.cube("t0_transom_bar", (0.0, 43.0, -39.0), (72.0, 1.8, 2.2), "wood_warm")
    # Sloped copper-patina awning over the north screen (rotated panels, no stair blocks)
    m.cube(
        "t0_eave_front",
        (0.0, 57.5, -35.5),
        (84.0, 2.0, 11.0),
        "copper_patina",
        bottom_mat="copper_dark",
        rotation=(18.0, 0.0, 0.0),
        origin=(0.0, 59.0, -39.0),
    )
    m.cube(
        "t0_eave_back",
        (0.0, 57.5, -42.5),
        (84.0, 2.0, 10.0),
        "copper_patina",
        bottom_mat="copper_dark",
        rotation=(-18.0, 0.0, 0.0),
        origin=(0.0, 59.0, -39.0),
    )
    m.cube("t0_eave_ridge", (0.0, 59.6, -39.0), (88.0, 2.6, 2.8), "copper_dark", top_mat="copper_gold")
    # Low carved corner finials at south corners (outside bed placement zone, at ±40, +40)
    for idx, sx in enumerate((-39.5, 39.5)):
        m.profile_mesh(
            f"t0_south_post_{idx}",
            (sx, 16.0, 39.5),
            sides=6,
            rings=[(0.0, 2.2), (8.0, 1.9), (10.5, 2.6), (13.0, 1.0)],
            materials=["wood_dark", "copper_gold", "dream_glow"],
            caps=("wood_dark", "dream_glow"),
        )
    m.pop_group()

    # 3. Animated decorative drapes, bells, and crescent charm (idle loop)
    p_vw = (-24.5, 51.0, -38.0)
    m.push_group("anim_veil_west", origin=p_vw)
    add_veil_drape(m, "t0_veil_w", p_vw, width=18.0, drop=15.0, facing_axis="Z")
    m.pop_group()

    p_ve = (24.5, 51.0, -38.0)
    m.push_group("anim_veil_east", origin=p_ve)
    add_veil_drape(m, "t0_veil_e", p_ve, width=18.0, drop=15.0, facing_axis="Z")
    m.pop_group()

    p_b0 = (-39.0, 55.5, -35.0)
    m.push_group("anim_bell_0", origin=p_b0)
    add_dream_bell(m, "t0_bell_0", p_b0, cord_len=4.0)
    m.pop_group()

    p_b1 = (39.0, 55.5, -35.0)
    m.push_group("anim_bell_1", origin=p_b1)
    add_dream_bell(m, "t0_bell_1", p_b1, cord_len=4.0)
    m.pop_group()

    p_cr = (0.0, 66.5, -39.0)
    m.push_group("anim_crescent", origin=p_cr)
    m.bezier_tube_mesh(
        "t0_crescent_arc",
        (p_cr[0] - 6.0, p_cr[1] + 2.0, p_cr[2]),
        (p_cr[0], p_cr[1] - 4.5, p_cr[2]),
        (p_cr[0] + 6.0, p_cr[1] + 2.0, p_cr[2]),
        radius_start=0.8,
        radius_mid=1.7,
        radius_end=0.8,
        segments=8,
        sides=6,
        mat="dream_glow",
        accent_mat="copper_gold",
        jitter_amp=0.0,
        cap_ends=True,
    )
    m.crystal_mesh("t0_crescent_gem", (p_cr[0], p_cr[1] + 1.5, p_cr[2]), 1.8, 2.8, "dream_glow", sides=6)
    m.pop_group()

    length = 6.0
    tracks = {
        "anim_veil_west": make_sway_track(NS, "t0_vw", length, amp_x=4.5, amp_z=1.2, phase_flip=False),
        "anim_veil_east": make_sway_track(NS, "t0_ve", length, amp_x=4.5, amp_z=1.2, phase_flip=True),
        "anim_bell_0": make_sway_track(NS, "t0_b0", length, amp_x=5.0, amp_z=4.0, phase_flip=False),
        "anim_bell_1": make_sway_track(NS, "t0_b1", length, amp_x=5.0, amp_z=4.0, phase_flip=True),
        "anim_crescent": make_float_spin_track(NS, "t0_cr", length, bob=1.4, spin_deg=0.0, tilt_x=0.0, tilt_z=4.0),
    }
    anims = [{"name": "idle", "length": length, "tracks": tracks}]
    return m, [], anims


# ---------------------------------------------------------------------------
# Tier 1: 垂幔梦亭 (4 pedestals, 7x7 flat bed deck at y=16.0)
# ---------------------------------------------------------------------------

def build_tier_1():
    m = ModelBuilder(f"{PREFIX}_tier_1", NS, UV_MAP)

    # 1. Static integer-height flat platform (7x7 blocks = 112x112 px, top y=16.0)
    m.push_group("static_base")
    add_integer_platform(m, "t1_base", width_x=112.0, depth_z=112.0, with_core_seal=True)
    # South (+Z) and North (-Z) walkable entry ramps (width 48px = 3 blocks)
    m.sloped_ramp_mesh(
        "t1_ramp_south",
        center=(0.0, 0.0, 62.0),
        width=48.0,
        length=12.0,
        h_low=1.0,
        h_high=16.0,
        direction="+Z",
        top_mat="wood_warm",
        side_mat="stone_base",
    )
    m.sloped_ramp_mesh(
        "t1_ramp_north",
        center=(0.0, 0.0, -62.0),
        width=48.0,
        length=12.0,
        h_low=1.0,
        h_high=16.0,
        direction="-Z",
        top_mat="wood_warm",
        side_mat="stone_base",
    )
    # Decorative low cheek walls flanking the ramps
    for sz in (-62.0, 62.0):
        for sx in (-25.5, 25.5):
            m.cube(f"t1_cheek_{int(sx)}_{int(sz)}", (sx, 6.5, sz), (2.6, 13.0, 12.0), "wood_dark", top_mat="copper_gold")
    m.pop_group()

    # 2. Static pavilion columns, upper beams, hip roof (eave bottom at y=62 -> 46px clear above deck)
    m.push_group("static_architecture")
    corner_coords = [(-53.5, -53.5), (53.5, -53.5), (-53.5, 53.5), (53.5, 53.5)]
    for idx, (px, pz) in enumerate(corner_coords):
        add_pillar(m, f"t1_col_{idx}", px, pz, 16.0, 62.0, radius=2.8)

    # Perimeter upper eaves beams at y=59..62 (completely above standing & bed headroom)
    m.cube("t1_beam_n", (0.0, 60.5, -53.5), (108.0, 3.4, 3.6), "wood_dark", top_mat="copper_gold")
    m.cube("t1_beam_s", (0.0, 60.5, 53.5), (108.0, 3.4, 3.6), "wood_dark", top_mat="copper_gold")
    m.cube("t1_beam_w", (-53.5, 60.5, 0.0), (3.6, 3.4, 104.0), "wood_dark", top_mat="copper_gold")
    m.cube("t1_beam_e", (53.5, 60.5, 0.0), (3.6, 3.4, 104.0), "wood_dark", top_mat="copper_gold")

    # Side lattice balustrades ONLY on west/east outer edges (leaving 3-block center openings)
    for sx in (-54.5, 54.5):
        for sz in (-32.0, 32.0):
            m.cube(f"t1_rail_{int(sx)}_{int(sz)}", (sx, 24.0, sz), (2.0, 2.0, 26.0), "wood_warm")
            m.cube(f"t1_rail_post_{int(sx)}_{int(sz)}", (sx, 20.0, sz), (2.0, 8.0, 2.0), "wood_dark")

    # 4-slope verdigris pavilion roof (eave at y=63, peak at y=86, finial to y=96)
    add_hip_roof(
        m,
        "t1",
        eave_y=63.0,
        half_x=66.0,
        half_z=66.0,
        rise=23.0,
        ridge_half_x=14.0,
        ridge_half_z=4.0,
    )
    # Roof lotus finial
    m.profile_mesh(
        "t1_finial",
        (0.0, 88.5, 0.0),
        sides=8,
        rings=[(0.0, 4.2), (2.5, 2.4), (5.5, 3.2), (8.0, 1.2)],
        materials=["copper_gold", "copper_patina", "dream_glow"],
        caps=("copper_dark", "dream_glow"),
    )
    m.pop_group()

    # 3. Four offering pedestals at exact block centers (±3, 1, ±3) -> (±48, 16, ±48)
    slot_coords_xz = [
        (-48.0, -48.0),  # slot_0: NW
        (48.0, -48.0),   # slot_1: NE
        (-48.0, 48.0),   # slot_2: SW
        (48.0, 48.0),    # slot_3: SE
    ]
    slots: list[tuple[float, float, float]] = []
    m.push_group("static_pedestals")
    for idx, (sx, sz) in enumerate(slot_coords_xz):
        slots.append(add_pedestal(m, idx, sx, sz, base_y=16.0))
    m.pop_group()

    # Preview offering tokens inside slot_i groups
    length = 6.0
    tracks: dict[str, list[dict]] = {}
    for idx, spos in enumerate(slots):
        m.push_group(f"slot_{idx}", origin=spos)
        add_preview_tool(m, "token", idx, spos, "preview_gem", "preview_gold")
        m.pop_group()
        tracks[f"slot_{idx}"] = make_slot_idle_track(NS, f"t1_s{idx}", length, bob=1.1, phase_idx=idx)

    # 4. Animated veils (y=58.8 down to y=48.3 -> >= 32px / 2.0 blocks clear above y=16 deck),
    #    corner wind-bells, and high central dream lantern
    veil_specs = [
        ("anim_veil_n", (0.0, 58.8, -53.5), 42.0, 10.5, "Z", False),
        ("anim_veil_s", (0.0, 58.8, 53.5),  42.0, 10.5, "Z", True),
        ("anim_veil_w", (-53.5, 58.8, 0.0), 42.0, 10.5, "X", False),
        ("anim_veil_e", (53.5, 58.8, 0.0),  42.0, 10.5, "X", True),
    ]
    for gname, orig, w, d, axis, flip in veil_specs:
        m.push_group(gname, origin=orig)
        add_veil_drape(m, gname, orig, width=w, drop=d, facing_axis=axis)
        m.pop_group()
        tracks[gname] = make_sway_track(
            NS, f"t1_{gname}", length,
            amp_x=4.0 if axis == "Z" else 1.2,
            amp_z=1.2 if axis == "Z" else 4.0,
            phase_flip=flip,
        )

    bell_corners = [(-65.0, -65.0), (65.0, -65.0), (-65.0, 65.0), (65.0, 65.0)]
    for idx, (bx, bz) in enumerate(bell_corners):
        gname = f"anim_eave_bell_{idx}"
        orig = (bx, 63.0, bz)
        m.push_group(gname, origin=orig)
        add_dream_bell(m, gname, orig, cord_len=4.5)
        m.pop_group()
        tracks[gname] = make_sway_track(NS, f"t1_eb{idx}", length, amp_x=5.0, amp_z=4.2, phase_flip=(idx % 2 == 1))

    # Central suspended dream lantern high under ceiling (y=50..61)
    p_lan = (0.0, 61.0, 0.0)
    m.push_group("anim_central_lantern", origin=p_lan)
    m.cube("t1_lantern_rod", (p_lan[0], p_lan[1] - 2.5, p_lan[2]), (1.0, 5.0, 1.0), "copper_gold")
    m.profile_mesh(
        "t1_lantern_cap",
        (p_lan[0], p_lan[1] - 6.5, p_lan[2]),
        sides=6,
        rings=[(0.0, 5.6), (1.8, 3.0)],
        materials=["copper_patina"],
        caps=("copper_dark", "copper_gold"),
    )
    m.crystal_mesh("t1_lantern_core", (p_lan[0], p_lan[1] - 9.2, p_lan[2]), 3.4, 3.6, "dream_glow", sides=6)
    m.pop_group()
    tracks["anim_central_lantern"] = make_float_spin_track(NS, "t1_lan", length, bob=1.0, spin_deg=360.0, tilt_x=2.0, tilt_z=2.0)

    anims = [{"name": "idle", "length": length, "tracks": tracks}]
    return m, slots, anims


# ---------------------------------------------------------------------------
# Tier 2: 渡梦寝殿与梦桥 (8 pedestals, 9x9 main flat bed deck + wings + bridge)
# ---------------------------------------------------------------------------

def build_tier_2():
    m = ModelBuilder(f"{PREFIX}_tier_2", NS, UV_MAP)

    # 1. Static integer-height flat platform:
    #    Main hall deck: 9x9 blocks (144x144 px, x/z in [-72, 72], top y=16.0)
    #    East & West veranda wings: x in [-88, -72] & [72, 88], z in [-44, 44], top y=16.0
    m.push_group("static_base")
    add_integer_platform(m, "t2_main", width_x=144.0, depth_z=144.0, with_core_seal=True)
    add_integer_platform(m, "t2_wing_w", width_x=18.0, depth_z=88.0, center_x=-80.0, center_z=0.0, with_core_seal=False)
    add_integer_platform(m, "t2_wing_e", width_x=18.0, depth_z=88.0, center_x=80.0, center_z=0.0, with_core_seal=False)

    # East, West, and North walkable entry ramps
    m.sloped_ramp_mesh("t2_ramp_n", (0.0, 0.0, -79.0), 48.0, 14.0, 1.0, 16.0, "-Z", "wood_warm", "stone_base")
    m.sloped_ramp_mesh("t2_ramp_w", (-95.0, 0.0, 0.0), 32.0, 14.0, 1.0, 16.0, "-X", "wood_warm", "stone_base")
    m.sloped_ramp_mesh("t2_ramp_e", (95.0, 0.0, 0.0), 32.0, 14.0, 1.0, 16.0, "+X", "wood_warm", "stone_base")

    # Front (+Z) Dream-Crossing Bridge ("渡梦桥") spanning shallow glowing mist canal
    # Shallow visual mist canal at z in [74, 96], y in [0, 2.2]
    m.cube("t2_mist_canal", (0.0, 1.0, 85.0), (112.0, 2.0, 22.0), "mist_water")
    m.cube("t2_canal_curb_s", (0.0, 2.0, 97.0), (116.0, 4.0, 2.4), "stone_base")
    # Walkable arched bridge deck (two gentle ramps meeting at a level crest z=86, y=16..18)
    m.sloped_ramp_mesh("t2_bridge_outer", (0.0, 0.0, 95.0), 42.0, 18.0, 1.0, 16.0, "+Z", "wood_warm", "wood_dark")
    m.cube("t2_bridge_deck", (0.0, 15.0, 79.0), (42.0, 2.0, 14.0), "wood_dark", top_mat="wood_warm")
    # Curved verdigris bridge arches on left & right flanks
    for idx, bx in enumerate((-21.5, 21.5)):
        m.bezier_tube_mesh(
            f"t2_bridge_arch_{idx}",
            (bx, 14.0, 72.0),
            (bx, 22.0, 86.0),
            (bx, 4.0, 103.0),
            radius_start=1.6,
            radius_mid=1.8,
            radius_end=1.5,
            segments=8,
            sides=6,
            mat="copper_patina",
            accent_mat="copper_gold",
            jitter_amp=0.0,
            cap_ends=True,
        )
        # Bridge handrail curved parallel
        m.bezier_tube_mesh(
            f"t2_bridge_rail_{idx}",
            (bx, 27.0, 72.0),
            (bx, 31.0, 86.0),
            (bx, 15.0, 103.0),
            radius_start=1.1,
            radius_mid=1.2,
            radius_end=1.1,
            segments=8,
            sides=6,
            mat="wood_warm",
            accent_mat="copper_gold",
            jitter_amp=0.0,
            cap_ends=True,
        )
        # Bridge head lantern posts at z=102
        m.profile_mesh(
            f"t2_bridge_post_{idx}",
            (bx, 0.0, 102.0),
            sides=6,
            rings=[(0.0, 3.0), (20.0, 2.2), (24.0, 3.4), (27.0, 1.4)],
            materials=["stone_base", "wood_dark", "copper_gold"],
            caps=("stone_base", "dream_glow"),
        )
        m.crystal_mesh(f"t2_bridge_orb_{idx}", (bx, 29.5, 102.0), 2.3, 3.0, "dream_glow", sides=6)
    m.pop_group()

    # 2. Static Grand Hall architecture: 12 perimeter columns, double-tier verdigris roofs
    m.push_group("static_architecture")
    hall_pillars = [
        # 4 outer corners of main 9x9 deck
        (-70.0, -70.0), (70.0, -70.0), (-70.0, 70.0), (70.0, 70.0),
        # 4 front/back gate columns
        (-28.0, -70.0), (28.0, -70.0), (-28.0, 70.0), (28.0, 70.0),
        # 4 side columns
        (-70.0, -24.0), (-70.0, 24.0), (70.0, -24.0), (70.0, 24.0),
    ]
    for idx, (px, pz) in enumerate(hall_pillars):
        add_pillar(m, f"t2_col_{idx}", px, pz, 16.0, 66.0, radius=3.0)

    # Outer wing slender corner posts (supporting lower overhang visually)
    for idx, (px, pz) in enumerate([(-86.5, -42.0), (-86.5, 42.0), (86.5, -42.0), (86.5, 42.0)]):
        add_pillar(m, f"t2_wing_col_{idx}", px, pz, 16.0, 62.0, radius=2.2)

    # Main perimeter beams at y=63..66 (50px clear above y=16 deck -> 3+ blocks headroom)
    m.cube("t2_beam_n", (0.0, 64.5, -70.0), (144.0, 3.8, 4.0), "wood_dark", top_mat="copper_gold")
    m.cube("t2_beam_s", (0.0, 64.5, 70.0), (144.0, 3.8, 4.0), "wood_dark", top_mat="copper_gold")
    m.cube("t2_beam_w", (-70.0, 64.5, 0.0), (4.0, 3.8, 140.0), "wood_dark", top_mat="copper_gold")
    m.cube("t2_beam_e", (70.0, 64.5, 0.0), (4.0, 3.8, 140.0), "wood_dark", top_mat="copper_gold")

    # Lower verdigris roof tier (eave y=66, wide sweep covering wings to ±96x, ±84z)
    add_hip_roof(
        m,
        "t2_lower",
        eave_y=66.0,
        half_x=96.0,
        half_z=84.0,
        rise=18.0,
        ridge_half_x=52.0,
        ridge_half_z=44.0,
    )

    # Clerestory glowing shoji lantern story (y=82..94)
    m.cube("t2_clerestory_core", (0.0, 88.0, 0.0), (96.0, 12.0, 80.0), "lattice_glow", top_mat="wood_dark")
    for idx, (cx, cz) in enumerate([(-48.0, -40.0), (48.0, -40.0), (-48.0, 40.0), (48.0, 40.0)]):
        m.cube(f"t2_clere_post_{idx}", (cx, 88.0, cz), (4.0, 13.0, 4.0), "wood_dark", top_mat="copper_gold")

    # Upper grand verdigris roof tier (eave y=94, peak y=120)
    add_hip_roof(
        m,
        "t2_upper",
        eave_y=94.0,
        half_x=66.0,
        half_z=56.0,
        rise=26.0,
        ridge_half_x=24.0,
        ridge_half_z=4.0,
    )
    # Ornate ridge finials (shachihoko / curved bronze horns + central dream pearl)
    for idx, rx in enumerate((-26.0, 26.0)):
        m.bezier_tube_mesh(
            f"t2_ridge_horn_{idx}",
            (rx, 121.0, 0.0),
            (rx * 1.15, 126.0, 0.0),
            (rx * 1.05, 131.0, 0.0),
            radius_start=2.2,
            radius_mid=1.7,
            radius_end=1.0,
            segments=6,
            sides=6,
            mat="copper_gold",
            accent_mat="copper_patina",
            jitter_amp=0.0,
            cap_ends=True,
        )
    m.profile_mesh(
        "t2_top_finial",
        (0.0, 122.0, 0.0),
        sides=8,
        rings=[(0.0, 5.2), (3.0, 3.0), (6.5, 4.2), (10.0, 1.4)],
        materials=["copper_gold", "copper_patina", "dream_glow"],
        caps=("copper_dark", "dream_glow"),
    )
    m.crystal_mesh("t2_top_orb", (0.0, 135.0, 0.0), 3.4, 4.6, "dream_glow", sides=8)
    m.pop_group()

    # 3. Eight offering pedestals at exact integer block centers:
    #    slot_0..3: inner corners (±4, 1, ±4) -> (±64, 16, ±64)
    #    slot_4..7: east/west veranda wings (±5, 1, ±2) -> (±80, 16, ±32)
    slot_coords_xz = [
        (-64.0, -64.0),  # slot_0: NW inner corner
        (64.0, -64.0),   # slot_1: NE inner corner
        (-64.0, 64.0),   # slot_2: SW inner corner
        (64.0, 64.0),    # slot_3: SE inner corner
        (-80.0, -32.0),  # slot_4: West wing north
        (-80.0, 32.0),   # slot_5: West wing south
        (80.0, -32.0),   # slot_6: East wing north
        (80.0, 32.0),    # slot_7: East wing south
    ]
    slots: list[tuple[float, float, float]] = []
    m.push_group("static_pedestals")
    for idx, (sx, sz) in enumerate(slot_coords_xz):
        slots.append(add_pedestal(m, idx, sx, sz, base_y=16.0))
    m.pop_group()

    length = 8.0
    tracks: dict[str, list[dict]] = {}
    for idx, spos in enumerate(slots):
        m.push_group(f"slot_{idx}", origin=spos)
        add_preview_tool(m, "token", idx, spos, "preview_gem", "preview_gold")
        m.pop_group()
        tracks[f"slot_{idx}"] = make_slot_idle_track(NS, f"t2_s{idx}", length, bob=1.2, phase_idx=idx)

    # 4. Animated decorative veils (8 drapes hanging from y=62.5 down to y=49 -> >32px clear above y=16)
    veil_specs = [
        ("anim_veil_0", (-48.0, 62.5, -70.0), 28.0, 13.0, "Z", False),
        ("anim_veil_1", (48.0,  62.5, -70.0), 28.0, 13.0, "Z", True),
        ("anim_veil_2", (-48.0, 62.5, 70.0),  28.0, 13.0, "Z", True),
        ("anim_veil_3", (48.0,  62.5, 70.0),  28.0, 13.0, "Z", False),
        ("anim_veil_4", (-70.0, 62.5, -46.0), 28.0, 13.0, "X", False),
        ("anim_veil_5", (-70.0, 62.5, 46.0),  28.0, 13.0, "X", True),
        ("anim_veil_6", (70.0,  62.5, -46.0), 28.0, 13.0, "X", True),
        ("anim_veil_7", (70.0,  62.5, 46.0),  28.0, 13.0, "X", False),
    ]
    for gname, orig, w, d, axis, flip in veil_specs:
        m.push_group(gname, origin=orig)
        add_veil_drape(m, gname, orig, width=w, drop=d, facing_axis=axis)
        m.pop_group()
        tracks[gname] = make_sway_track(
            NS, f"t2_{gname}", length,
            amp_x=3.8 if axis == "Z" else 1.2,
            amp_z=1.2 if axis == "Z" else 3.8,
            phase_flip=flip,
        )

    # 8 eave bells (4 lower corners + 4 upper corners)
    eave_bells = [
        (-95.0, 66.0, -83.0), (95.0, 66.0, -83.0),
        (-95.0, 66.0, 83.0),  (95.0, 66.0, 83.0),
        (-65.0, 94.0, -55.0), (65.0, 94.0, -55.0),
        (-65.0, 94.0, 55.0),  (65.0, 94.0, 55.0),
    ]
    for idx, (bx, by, bz) in enumerate(eave_bells):
        gname = f"anim_eave_bell_{idx}"
        orig = (bx, by, bz)
        m.push_group(gname, origin=orig)
        add_dream_bell(m, gname, orig, cord_len=4.5)
        m.pop_group()
        tracks[gname] = make_sway_track(NS, f"t2_eb{idx}", length, amp_x=4.8, amp_z=4.0, phase_flip=(idx % 2 == 1))

    # High-altitude suspended Dream-Catcher Canopy Rings inside hall ceiling (y=57..62)
    ro_y = 60.0
    m.push_group("anim_dream_ring_outer", origin=(0.0, ro_y, 0.0))
    for i in range(8):
        ang = i * math.tau / 8.0
        a1 = (i + 1) * math.tau / 8.0
        r = 24.0
        m.bezier_tube_mesh(
            f"t2_outer_seg_{i}",
            (math.cos(ang) * r, ro_y, math.sin(ang) * r),
            (math.cos((ang + a1) * 0.5) * (r + 1.4), ro_y, math.sin((ang + a1) * 0.5) * (r + 1.4)),
            (math.cos(a1) * r, ro_y, math.sin(a1) * r),
            radius_start=1.1,
            radius_mid=1.2,
            radius_end=1.1,
            segments=3,
            sides=6,
            mat="copper_gold",
            accent_mat="dream_glow",
            jitter_amp=0.0,
            cap_ends=False,
        )
    m.pop_group()
    tracks["anim_dream_ring_outer"] = make_float_spin_track(NS, "t2_ro", length, bob=0.8, spin_deg=360.0, tilt_x=2.5, tilt_z=0.0)

    ri_y = 57.0
    m.push_group("anim_dream_ring_inner", origin=(0.0, ri_y, 0.0))
    for i in range(6):
        ang = i * math.tau / 6.0
        a1 = (i + 1) * math.tau / 6.0
        r = 13.0
        m.bezier_tube_mesh(
            f"t2_inner_seg_{i}",
            (math.cos(ang) * r, ri_y, math.sin(ang) * r),
            (math.cos((ang + a1) * 0.5) * (r + 1.0), ri_y, math.sin((ang + a1) * 0.5) * (r + 1.0)),
            (math.cos(a1) * r, ri_y, math.sin(a1) * r),
            radius_start=0.9,
            radius_mid=1.0,
            radius_end=0.9,
            segments=3,
            sides=6,
            mat="dream_glow",
            accent_mat="veil_lavender",
            jitter_amp=0.0,
            cap_ends=False,
        )
    m.crystal_mesh("t2_canopy_heart", (0.0, ri_y - 2.0, 0.0), 3.2, 4.6, "dream_glow", sides=6)
    m.pop_group()
    tracks["anim_dream_ring_inner"] = make_float_spin_track(NS, "t2_ri", length, bob=1.4, spin_deg=-360.0, tilt_x=0.0, tilt_z=3.0)

    # Bridge lantern tassels
    for gname, bx, flip in [("anim_bridge_tassel_l", -21.5, False), ("anim_bridge_tassel_r", 21.5, True)]:
        orig = (bx, 24.0, 104.5)
        m.push_group(gname, origin=orig)
        add_dream_bell(m, gname, orig, cord_len=2.5)
        m.pop_group()
        tracks[gname] = make_sway_track(NS, f"t2_{gname}", length, amp_x=4.5, amp_z=3.0, phase_flip=flip)

    anims = [{"name": "idle", "length": length, "tracks": tracks}]
    return m, slots, anims


# ---------------------------------------------------------------------------
# Custom Bed-Zone + Slot Map renderer
# ---------------------------------------------------------------------------

def render_yumewatari_slot_and_bed_map(
    all_stats: dict,
    bed_zones_units: list[tuple[float, float, float, float]],
    slot_labels: list[list[str]],
    tier_titles: list[str],
    out_path: Path,
):
    """Render top-down map highlighting BOTH offering slots and the exact flat bed-placement deck."""
    cw, ch = 440, 460
    sheet = Image.new("RGB", (cw * 3 + 8, ch + 52), (22, 24, 34))
    draw_all = ImageDraw.Draw(sheet)
    draw_all.text(
        (16, 12),
        "Yumewatari Circle | Offering Slots (0/4/8) & Flat Bed Platform (y=16px -> Beds at coreY+1)",
        fill=(226, 218, 248),
        font_size=15,
    )

    for idx in range(3):
        st = all_stats[f"tier_{idx}"]
        tile = Image.new("RGB", (cw, ch), (26, 28, 40))
        d = ImageDraw.Draw(tile)
        ox, oy = cw // 2, ch // 2 + 6
        lo_x, _, lo_z = st["bbox_min_units"]
        hi_x, _, hi_z = st["bbox_max_units"]
        max_ext = max(abs(lo_x), abs(hi_x), abs(lo_z), abs(hi_z), 56.0) * 1.18
        sc = (cw * 0.43) / max_ext

        # 1-block grid lines
        step = 16.0 * sc
        if step >= 7:
            for g in range(-12, 13):
                gx = int(ox + g * step)
                gy = int(oy + g * step)
                if 0 <= gx < cw:
                    d.line([(gx, 32), (gx, ch - 28)], fill=(40, 44, 58), width=1)
                if 32 <= gy < ch - 28:
                    d.line([(0, gy), (cw, gy)], fill=(40, 44, 58), width=1)

        # Flat bed-placement deck highlight (y=16.0 integer surface)
        bx0, bz0, bx1, bz1 = bed_zones_units[idx]
        d.rectangle(
            [ox + bx0 * sc, oy + bz0 * sc, ox + bx1 * sc, oy + bz1 * sc],
            fill=(54, 48, 78),
            outline=(184, 152, 232),
            width=2,
        )

        # Overall structure static XZ envelope
        d.rectangle(
            [ox + lo_x * sc, oy + lo_z * sc, ox + hi_x * sc, oy + hi_z * sc],
            outline=(118, 178, 170),
            width=2,
        )

        # Core (0,0,0)
        d.ellipse([ox - 7, oy - 7, ox + 7, oy + 7], fill=(182, 136, 246), outline=(250, 245, 255), width=2)
        d.text((ox - 30, oy - 22), "Core(0,0)", fill=(234, 224, 255), font_size=11)

        # +Z Front indicator
        d.line([(ox, oy + 14), (ox, ch - 36)], fill=(120, 194, 186), width=2)
        d.text((ox - 28, ch - 34), "+Z Front", fill=(148, 220, 212), font_size=12)

        # Offering slots
        for si, (sx, sy, sz) in enumerate(st["slots"]):
            px, py = int(ox + sx * sc), int(oy + sz * sc)
            d.ellipse([px - 10, py - 10, px + 10, py + 10], fill=(224, 182, 92), outline=(255, 248, 220), width=2)
            d.text((px - 3, py - 7), str(si), fill=(26, 22, 18), font_size=11)
            d.text((px + 12, py - 7), f"s{si}({slot_labels[idx][si]})", fill=(242, 232, 200), font_size=10)

        d.text(
            (12, 10),
            f"{tier_titles[idx]} [{st['clearance_blocks'][0]}x{st['clearance_blocks'][2]}x{st['clearance_blocks'][1]}]",
            fill=(226, 218, 248),
            font_size=13,
        )
        d.text(
            (12, ch - 18),
            "Purple fill = Flat y=16px Bed Deck | Teal box = XZ Envelope",
            fill=(180, 172, 206),
            font_size=11,
        )
        sheet.paste(tile, (idx * (cw + 4), 46))

    sheet.save(out_path)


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
        "Yumewatari T0 | Daybed Terrace (0 Slots)",
        "Yumewatari T1 | Curtain Pavilion (4 Slots)",
        "Yumewatari T2 | Dream Hall & Bridge (8 Slots)",
    ]
    tier_lineup_titles = [
        "T0 Daybed Terrace (0)",
        "T1 Curtain Pavilion (4)",
        "T2 Dream Hall & Bridge (8)",
    ]
    slot_labels = [
        [],
        ["NW", "NE", "SW", "SE"],
        ["NW", "NE", "SW", "SE", "W-N", "W-S", "E-N", "E-S"],
    ]
    # Exact flat bed-deck extents in Blockbench units (top surface strictly y=16.0)
    bed_zones_units = [
        (-40.0, -40.0, 40.0, 40.0),   # T0: 5x5 blocks
        (-56.0, -56.0, 56.0, 56.0),   # T1: 7x7 blocks (minus 4 corner pedestals)
        (-72.0, -72.0, 72.0, 72.0),   # T2: 9x9 main hall deck (minus 4 corner pedestals)
    ]

    bg_rgb = (20, 22, 32)
    docs = []
    all_stats = {}

    for tier, (fn, title) in enumerate(zip(tier_builders, tier_short_titles)):
        builder, slots, anims = fn()
        doc = make_bbmodel_doc(builder, atlas_filename, atlas_b64, anims)
        bb_path = OUT_DIR / f"{PREFIX}_tier_{tier}.bbmodel"
        bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

        st = compute_stats(doc, slots)
        bx0, bz0, bx1, bz1 = bed_zones_units[tier]
        st["flat_bed_deck_y_units"] = 16.0
        st["flat_bed_deck_y_block"] = 1
        st["flat_bed_deck_xz_units"] = [bx0, bz0, bx1, bz1]
        st["slot_order"] = [f"slot_{i}" for i in range(len(slots))]
        all_stats[f"tier_{tier}"] = st

        render_5in1_sheet(doc, atlas_np, st, title, OUT_DIR / f"preview_tier_{tier}.png", bg_rgb=bg_rgb)
        docs.append(doc)
        print(
            f"[{PREFIX}] Tier {tier}: static={st['static_size_blocks']} blocks | "
            f"clearance={st['clearance_blocks']} | pedestals={st['pedestal_count']} | "
            f"quads={st['total_quads']} (static {st['static_quads']} / anim {st['dynamic_quads']})"
        )

    render_yumewatari_slot_and_bed_map(
        all_stats, bed_zones_units, slot_labels, tier_lineup_titles, OUT_DIR / "slot_map.png"
    )
    build_lineup_and_preview(
        NS,
        PREFIX,
        atlas_filename,
        docs,
        tier_lineup_titles,
        "Yumewatari Circle (gensokyou:yumewatari_circle) | 1:1 Tier Lineup (T0 -> T1 -> T2)",
        atlas_np,
        atlas_b64,
        OUT_DIR,
        bg_rgb=bg_rgb,
    )
    (OUT_DIR / "stats.json").write_text(
        json.dumps(all_stats, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
    )
    print(f"[{PREFIX}] Done! Assets generated in {OUT_DIR}")


if __name__ == "__main__":
    main()
