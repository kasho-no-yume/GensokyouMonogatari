"""Build script for Shujou Yoroku (众生余录 / gensokyou:shujou_yoroku_circle)
model ritual across Tiers T0 (4 slots), T1 (8 slots), and T2 (12 slots).

Generates:
  - shujou_yoroku_atlas.png (256x256 shared procedural pixel-art atlas)
  - shujou_yoroku_tier_0.bbmodel, shujou_yoroku_tier_1.bbmodel, shujou_yoroku_tier_2.bbmodel
  - shujou_yoroku_all_tiers_lineup.bbmodel
  - preview_tier_0.png, preview_tier_1.png, preview_tier_2.png
  - preview_all_tiers_lineup.png
  - slot_map.png
  - stats.json

Does NOT author recipes or material costs (per model-ritual-design skill).
"""
from __future__ import annotations

import argparse
import base64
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
NS = "shujou_yoroku"
PREFIX = "shujou_yoroku"
BG_RGB = (20, 19, 28)

# ---------------------------------------------------------------------------
# 256x256 Shared Procedural Pixel Atlas (4x4 tiles, each 64x64)
# ---------------------------------------------------------------------------
TILE_NAMES = [
    ["quartz_base", "quartz_trim", "wood_dark", "wood_warm"],
    ["brass_trim", "slate_roof", "stele_stone", "bookshelf_row"],
    ["violet_crystal", "violet_glow", "core_mirror", "lantern_pane"],
    ["parchment", "book_cover", "book_spine", "carpet_violet"],
]

UV_MAP: dict[str, tuple[int, int, int, int]] = {}
for _r, _row in enumerate(TILE_NAMES):
    for _c, _name in enumerate(_row):
        UV_MAP[_name] = (_c * 64 + 1, _r * 64 + 1, (_c + 1) * 64 - 1, (_r + 1) * 64 - 1)


def _paint_tile(img: np.ndarray, tile_x: int, tile_y: int, fn):
    x0, y0 = tile_x * 64, tile_y * 64
    for ly in range(64):
        for lx in range(64):
            img[y0 + ly, x0 + lx] = fn(lx, ly)


def build_atlas() -> Image.Image:
    arr = np.zeros((TEX_SIZE, TEX_SIZE, 4), dtype=np.uint8)

    # (0,0) quartz_base: pale ivory-moonstone quartz blocks with subtle mortar & mica
    def quartz_base(x, y):
        n = hash2(x // 2, y // 2, 11)
        vein = math.sin((x * 0.14 + y * 0.09) + n * 1.4) * 5.0
        seam = -16.0 if (y % 32 == 0 or ((x + (y // 32) * 16) % 32 == 0)) else 0.0
        bevel = 7.0 if (y % 32 == 1) else 0.0
        v = 224 + vein + (n - 0.5) * 10 + seam + bevel
        return clamp_rgb(v + 3, v + 1, v + 6)

    # (1,0) quartz_trim: carved pale quartz with recessed violet-grey meander band
    def quartz_trim(x, y):
        n = hash2(x // 2, y // 2, 23)
        band = 18 <= y <= 45
        edge = y in (16, 17, 46, 47)
        motif = band and ((x % 16 in (3, 12)) or (y in (22, 41) and (x % 16) in range(3, 13)))
        if edge:
            return clamp_rgb(176 + n * 8, 170 + n * 8, 190 + n * 8)
        if motif:
            return clamp_rgb(154 + n * 10, 142 + n * 10, 178 + n * 10)
        base = 232 if not band else 214
        return clamp_rgb(base + (n - 0.5) * 8, base - 2 + (n - 0.5) * 8, base + 5 + (n - 0.5) * 8)

    # (2,0) wood_dark: deep walnut / ebony scholarly timber with crisp vertical grain
    def wood_dark(x, y):
        grain = math.sin(x * 0.55 + hash2(x // 4, y // 8, 31) * 2.2) * 7.0
        plank = -12.0 if (x % 16 == 0) else 0.0
        n = hash2(x // 2, y // 3, 37)
        r = 66 + grain + plank + (n - 0.5) * 10
        g = 46 + grain * 0.75 + plank * 0.8 + (n - 0.5) * 8
        b = 40 + grain * 0.6 + plank * 0.7 + (n - 0.5) * 8
        return clamp_rgb(r, g, b)

    # (3,0) wood_warm: warm rosewood / mahogany for lectern surfaces & paneling
    def wood_warm(x, y):
        grain = math.sin(x * 0.45 + hash2(x // 4, y // 6, 43) * 1.9) * 8.0
        border = -14.0 if (x < 3 or x > 60 or y < 3 or y > 60) else 0.0
        n = hash2(x // 2, y // 2, 47)
        r = 114 + grain + border + (n - 0.5) * 12
        g = 72 + grain * 0.7 + border * 0.8 + (n - 0.5) * 9
        b = 54 + grain * 0.5 + border * 0.6 + (n - 0.5) * 8
        return clamp_rgb(r, g, b)

    # (0,1) brass_trim: antique scholarly gold-brass with beveled specular ridge
    def brass_trim(x, y):
        n = hash2(x // 2, y // 2, 53)
        ridge = math.sin(y * math.pi / 32.0) * 24.0
        rivet = 24.0 if ((x % 16 == 8) and (y % 16 == 8)) else 0.0
        r = 198 + ridge + rivet + (n - 0.5) * 14
        g = 160 + ridge * 0.85 + rivet * 0.8 + (n - 0.5) * 12
        b = 84 + ridge * 0.45 + rivet * 0.4 + (n - 0.5) * 10
        return clamp_rgb(r, g, b)

    # (1,1) slate_roof: deep indigo-violet slate roof tiles with overlapping scallop courses
    def slate_roof(x, y):
        row = y // 12
        ly = y % 12
        lx = (x + (row % 2) * 8) % 16
        n = hash2(x // 2, row, 59)
        shadow = -18.0 if ly >= 10 else (8.0 if ly <= 1 else 0.0)
        seam = -14.0 if lx == 0 else 0.0
        r = 62 + shadow + seam + (n - 0.5) * 10
        g = 58 + shadow + seam + (n - 0.5) * 10
        b = 86 + shadow * 0.9 + seam + (n - 0.5) * 12
        return clamp_rgb(r, g, b)

    # (2,1) stele_stone: dark slate-basalt monument stone inlaid with faint lavender runes
    def stele_stone(x, y):
        n = hash2(x // 2, y // 2, 67)
        frame = (x in (4, 5, 58, 59) and 4 <= y <= 59) or (y in (4, 5, 58, 59) and 4 <= x <= 59)
        rune = (
            12 <= x <= 51
            and 12 <= y <= 51
            and (y % 8 in (2, 3))
            and hash2(x // 3, y // 8, 71) > 0.46
        )
        if frame:
            return clamp_rgb(138, 124, 158)
        if rune:
            return clamp_rgb(186, 148, 232)
        base = 76 + (n - 0.5) * 14
        return clamp_rgb(base - 2, base - 4, base + 10)

    # (3,1) bookshelf_row: decorative archive wall of colorful bound codex spines
    def bookshelf_row(x, y):
        shelf = y % 21
        if shelf in (0, 1, 20):
            return clamp_rgb(62, 42, 34)
        if shelf in (2, 3):
            return clamp_rgb(38, 26, 26)
        book_idx = (x // 6) + (y // 21) * 11
        bx = x % 6
        if bx == 0:
            return clamp_rgb(34, 24, 28)
        pal = [
            (118, 56, 134),
            (62, 74, 126),
            (132, 54, 62),
            (58, 96, 86),
            (146, 108, 58),
            (92, 62, 122),
        ]
        br, bg, bb = pal[book_idx % len(pal)]
        band = shelf in (7, 15)
        if band:
            return clamp_rgb(206, 174, 96)
        shade = 10.0 if bx in (2, 3) else -8.0
        n = (hash2(x, y, 79) - 0.5) * 10
        return clamp_rgb(br + shade + n, bg + shade + n, bb + shade + n)

    # (0,2) violet_crystal: faceted amethyst-violet crystal with crisp diagonal sheen
    def violet_crystal(x, y):
        diag = math.sin((x + y) * 0.19) * 18.0
        facet = 20.0 if ((x - y) % 24 < 6) else 0.0
        n = hash2(x // 2, y // 2, 83)
        r = 148 + diag + facet + (n - 0.5) * 14
        g = 86 + diag * 0.6 + facet * 0.7 + (n - 0.5) * 10
        b = 216 + diag * 0.8 + facet * 0.5 + (n - 0.5) * 14
        return clamp_rgb(r, g, b)

    # (1,2) violet_glow: luminous lavender-violet spirit light (emissive-bright)
    def violet_glow(x, y):
        dx = (x - 31.5) / 31.5
        dy = (y - 31.5) / 31.5
        d = math.sqrt(dx * dx + dy * dy)
        pulse = max(0.0, 1.0 - d * 0.72)
        r = 198 + pulse * 52
        g = 152 + pulse * 86
        b = 242 + pulse * 13
        return clamp_rgb(r, g, b)

    # (2,2) core_mirror: central recording mirror with concentric gold-violet astrolabe rings
    def core_mirror(x, y):
        dx = x - 31.5
        dy = y - 31.5
        d = math.sqrt(dx * dx + dy * dy)
        ang = math.atan2(dy, dx)
        if abs(d - 28.0) < 2.2 or abs(d - 18.0) < 1.5 or abs(d - 9.0) < 1.4:
            return clamp_rgb(226, 188, 108)
        if d < 7.5:
            return clamp_rgb(232, 198, 255)
        spoke = abs(math.sin(ang * 4.0)) < 0.08 and 9.0 < d < 28.0
        if spoke:
            return clamp_rgb(212, 168, 246)
        n = hash2(x // 2, y // 2, 97)
        t = max(0.0, 1.0 - d / 32.0)
        return clamp_rgb(86 + t * 92 + n * 8, 54 + t * 62 + n * 6, 148 + t * 88 + n * 10)

    # (3,2) lantern_pane: warm lavender-ivory glowing lantern glass framed by dark lattice
    def lantern_pane(x, y):
        if x < 4 or x > 59 or y < 4 or y > 59 or x in (31, 32) or y in (31, 32):
            return clamp_rgb(66, 48, 44)
        dx = (x - 31.5) / 28.0
        dy = (y - 31.5) / 28.0
        t = max(0.0, 1.0 - math.sqrt(dx * dx + dy * dy) * 0.75)
        return clamp_rgb(214 + t * 38, 178 + t * 62, 246 + t * 9)

    # (0,3) parchment: aged cream manuscript page with delicate ink script & violet seal marks
    def parchment(x, y):
        n = hash2(x // 2, y // 2, 101)
        margin = x < 6 or x > 57 or y < 6 or y > 57
        line = (not margin) and (y % 6 in (2, 3)) and (hash2(x // 2, y // 6, 103) > 0.34)
        seal = (42 <= x <= 51) and (42 <= y <= 51) and ((x - 46.5) ** 2 + (y - 46.5) ** 2 < 18.0)
        if seal:
            return clamp_rgb(154, 96, 196)
        if line:
            return clamp_rgb(102, 86, 76)
        r = 236 + (n - 0.5) * 12
        g = 224 + (n - 0.5) * 12
        b = 196 + (n - 0.5) * 14
        return clamp_rgb(r, g, b)

    # (1,3) book_cover: royal plum-violet leather codex cover with gilt corner filigree
    def book_cover(x, y):
        n = hash2(x // 2, y // 2, 107)
        gilt_frame = (x in (5, 6, 57, 58) and 5 <= y <= 58) or (y in (5, 6, 57, 58) and 5 <= x <= 58)
        emblem = ((x - 31.5) ** 2 + (y - 31.5) ** 2) < 95.0 and ((x - 31.5) ** 2 + (y - 31.5) ** 2) > 48.0
        if gilt_frame or emblem:
            return clamp_rgb(224, 186, 98)
        return clamp_rgb(92 + (n - 0.5) * 12, 48 + (n - 0.5) * 10, 122 + (n - 0.5) * 14)

    # (2,3) book_spine: gilded codex spine with raised bands
    def book_spine(x, y):
        n = hash2(x // 2, y // 2, 113)
        band = y in (12, 13, 14, 31, 32, 33, 50, 51, 52)
        if band:
            return clamp_rgb(220, 180, 92)
        return clamp_rgb(76 + (n - 0.5) * 10, 38 + (n - 0.5) * 8, 102 + (n - 0.5) * 12)

    # (3,3) carpet_violet: woven deep-violet archive runner with gold border trim
    def carpet_violet(x, y):
        n = hash2(x, y, 127)
        gold_edge = x in (4, 5, 58, 59) or y in (4, 5, 58, 59)
        diamond = ((x + y) % 16 == 0) or ((x - y) % 16 == 0)
        if gold_edge:
            return clamp_rgb(208, 172, 92)
        if diamond:
            return clamp_rgb(112, 68, 148)
        return clamp_rgb(84 + (n - 0.5) * 12, 48 + (n - 0.5) * 10, 118 + (n - 0.5) * 14)

    fns = [
        [quartz_base, quartz_trim, wood_dark, wood_warm],
        [brass_trim, slate_roof, stele_stone, bookshelf_row],
        [violet_crystal, violet_glow, core_mirror, lantern_pane],
        [parchment, book_cover, book_spine, carpet_violet],
    ]
    for r, row in enumerate(fns):
        for c, fn in enumerate(row):
            _paint_tile(arr, c, r, fn)
    return Image.fromarray(arr, mode="RGBA")


# ---------------------------------------------------------------------------
# Reusable Architectural & Book Helpers
# ---------------------------------------------------------------------------
def add_preview_tome(m: ModelBuilder, slot_idx: int, pos: tuple[float, float, float], yaw_deg: float):
    """Build a clearly recognizable preview Bestiary Codex (众生典籍) inside `slot_i`.
    All elements are named `preview_item_*` so runtime export strips them cleanly.
    """
    sx, sy, sz = pos
    # Slightly opened slanted codex hovering cleanly above the lectern tray
    m.cube(
        f"preview_item_tome_spine_{slot_idx}",
        (sx, sy - 0.8, sz),
        (2.0, 1.4, 7.2),
        "book_spine",
        "brass_trim",
        "book_spine",
        rotation=(0.0, yaw_deg, 0.0),
        origin=(sx, sy, sz),
    )
    m.cube(
        f"preview_item_tome_cover_l_{slot_idx}",
        (sx - 2.6, sy - 0.1, sz),
        (4.6, 0.9, 7.4),
        "book_cover",
        "book_cover",
        "book_cover",
        rotation=(0.0, yaw_deg, -18.0),
        origin=(sx, sy, sz),
    )
    m.cube(
        f"preview_item_tome_cover_r_{slot_idx}",
        (sx + 2.6, sy - 0.1, sz),
        (4.6, 0.9, 7.4),
        "book_cover",
        "book_cover",
        "book_cover",
        rotation=(0.0, yaw_deg, 18.0),
        origin=(sx, sy, sz),
    )
    m.cube(
        f"preview_item_tome_pages_l_{slot_idx}",
        (sx - 2.4, sy + 0.65, sz),
        (4.1, 0.85, 6.6),
        "parchment",
        "parchment",
        "parchment",
        rotation=(0.0, yaw_deg, -15.0),
        origin=(sx, sy, sz),
    )
    m.cube(
        f"preview_item_tome_pages_r_{slot_idx}",
        (sx + 2.4, sy + 0.65, sz),
        (4.1, 0.85, 6.6),
        "parchment",
        "parchment",
        "parchment",
        rotation=(0.0, yaw_deg, 15.0),
        origin=(sx, sy, sz),
    )
    # Small violet spirit mote hovering over the open pages
    m.crystal_mesh(
        f"preview_item_tome_mote_{slot_idx}",
        (sx, sy + 3.2, sz),
        1.15,
        1.65,
        "violet_glow",
        sides=6,
    )


def add_lectern(
    m: ModelBuilder,
    tag: str,
    base_x: float,
    base_y: float,
    base_z: float,
    yaw_deg: float,
    height: float = 14.0,
    ornate: bool = False,
) -> tuple[float, float, float]:
    """Build a scholarly wooden/brass reading lectern oriented toward `yaw_deg`.
    Returns the exact slot anchor `(sx, sy, sz)` for real/preview Bestiary placement.
    """
    m.push_group(f"lectern_{tag}", origin=(base_x, base_y, base_z), rotation=(0.0, yaw_deg, 0.0))
    # Stepped quartz & brass foot
    m.profile_mesh(
        f"lectern_foot_{tag}",
        (base_x, base_y, base_z),
        sides=8,
        rings=[
            (0.0, 5.4),
            (2.2, 5.0),
            (3.4, 3.6),
        ],
        materials=["quartz_trim", "brass_trim"],
        caps=(None, "wood_dark"),
    )
    # Tapered walnut pedestal column
    col_h = height - 4.2
    m.cube(
        f"lectern_post_{tag}",
        (base_x, base_y + 3.2 + col_h * 0.5, base_z),
        (4.0, col_h, 4.0),
        "wood_dark",
        "brass_trim",
        "wood_dark",
    )
    # Brass collar ring
    m.cube(
        f"lectern_collar_{tag}",
        (base_x, base_y + height - 2.6, base_z),
        (5.4, 1.5, 5.4),
        "brass_trim",
    )
    if ornate:
        # Side scroll brackets
        for side in (-1.0, 1.0):
            m.cube(
                f"lectern_bracket_{tag}_{int(side + 2)}",
                (base_x + side * 3.2, base_y + height - 4.8, base_z),
                (1.4, 4.2, 2.2),
                "brass_trim",
                rotation=(0.0, 0.0, side * 16.0),
            )
    # Tilted book cradle (slanted gently toward the reader / outer edge)
    tray_y = base_y + height
    m.cube(
        f"lectern_tray_{tag}",
        (base_x, tray_y, base_z),
        (11.6, 1.6, 9.4),
        "wood_dark",
        "wood_warm",
        "wood_dark",
        rotation=(-14.0, 0.0, 0.0),
        origin=(base_x, tray_y, base_z),
    )
    # Brass book-stop lip along lower edge
    m.cube(
        f"lectern_lip_{tag}",
        (base_x, tray_y + 0.1, base_z + 4.3),
        (11.8, 1.8, 1.1),
        "brass_trim",
        rotation=(-14.0, 0.0, 0.0),
        origin=(base_x, tray_y, base_z),
    )
    # Inlaid violet crystal strip at top edge of desk
    m.cube(
        f"lectern_inlay_{tag}",
        (base_x, tray_y + 1.5, base_z - 3.6),
        (8.6, 0.7, 1.0),
        "violet_glow",
        rotation=(-14.0, 0.0, 0.0),
        origin=(base_x, tray_y, base_z),
    )
    m.pop_group()
    return (base_x, tray_y + 5.8, base_z)


def add_core_mirror_plinth(m: ModelBuilder, top_y: float, radius: float = 11.5, tall: bool = False):
    """Central recording mirror altar — completely open overhead for the violet drop beam."""
    base_y = top_y - (10.0 if tall else 6.0)
    rings = [
        (0.0, radius + 3.0),
        (2.4, radius + 2.0),
        (4.2, radius + 0.4),
        (top_y - base_y - 1.2, radius - 0.6),
        (top_y - base_y, radius - 1.4),
    ]
    m.profile_mesh(
        "core_plinth_body",
        (0.0, base_y, 0.0),
        sides=8,
        rings=rings,
        materials=["quartz_base", "brass_trim", "quartz_trim", "brass_trim"],
        caps=(None, "core_mirror"),
    )
    # Four low corner brass pins framing the mirror (never blocking overhead beam)
    for i in range(4):
        a = math.radians(45 + i * 90)
        px = (radius + 0.2) * math.sin(a)
        pz = (radius + 0.2) * math.cos(a)
        m.cube(
            f"core_corner_pin_{i}",
            (px, top_y + 1.4, pz),
            (2.0, 3.2, 2.0),
            "brass_trim",
            "violet_glow",
            "brass_trim",
        )


def add_engraved_stele(
    m: ModelBuilder,
    tag: str,
    cx: float,
    base_y: float,
    cz: float,
    width: float,
    height: float,
    depth: float,
    yaw_deg: float = 0.0,
):
    """Scholarly carved stone chronicle stele with brass cap & violet crystal finial."""
    m.push_group(f"stele_{tag}", origin=(cx, base_y, cz), rotation=(0.0, yaw_deg, 0.0))
    # Quartz plinth
    m.cube(f"stele_base_{tag}", (cx, base_y + 2.5, cz), (width + 4.0, 5.0, depth + 3.2), "quartz_trim", "quartz_base")
    # Main dark engraved slab
    m.cube(f"stele_slab_{tag}", (cx, base_y + 5.0 + height * 0.5, cz), (width, height, depth), "stele_stone", "brass_trim")
    # Side walnut framing pilasters
    for side in (-1.0, 1.0):
        m.cube(
            f"stele_frame_{tag}_{int(side + 2)}",
            (cx + side * (width * 0.5 + 1.0), base_y + 5.0 + height * 0.5, cz),
            (2.2, height + 2.0, depth + 1.2),
            "wood_dark",
            "brass_trim",
        )
    # Sloped pitched slate cap
    cap_y = base_y + 5.0 + height + 1.2
    m.cube(f"stele_cornice_{tag}", (cx, cap_y, cz), (width + 6.4, 2.4, depth + 4.4), "brass_trim", "slate_roof")
    m.cube(f"stele_crown_{tag}", (cx, cap_y + 2.4, cz), (width + 2.4, 2.6, depth + 2.0), "slate_roof")
    # Small violet spirit crystal crest
    m.crystal_mesh(f"stele_finial_{tag}", (cx, cap_y + 6.0, cz), 2.1, 3.0, "violet_crystal", sides=6)
    m.pop_group()


def add_ring_segments(
    m: ModelBuilder,
    tag: str,
    center: tuple[float, float, float],
    radius: float,
    count: int,
    seg_w: float,
    seg_h: float,
    seg_t: float,
    mat: str,
    accent_mat: str | None = None,
):
    """Build a crisp hollow polygon ring of rotated bars (never blocks center)."""
    cx, cy, cz = center
    for i in range(count):
        a = i * math.tau / count
        x = cx + radius * math.sin(a)
        z = cz + radius * math.cos(a)
        mat_use = accent_mat if (accent_mat and i % 2 == 1) else mat
        m.cube(
            f"{tag}_seg_{i}",
            (x, cy, z),
            (seg_w, seg_h, seg_t),
            mat_use,
            rotation=(0.0, math.degrees(a), 0.0),
        )


def add_floating_page_tag(
    m: ModelBuilder,
    tag: str,
    pos: tuple[float, float, float],
    yaw_deg: float,
    tilt_x: float = 16.0,
    scale: float = 1.0,
):
    """Decorative parchment folio / page bookmark with brass clasp & violet crystal dot."""
    px, py, pz = pos
    m.cube(
        f"{tag}_page",
        (px, py, pz),
        (5.4 * scale, 7.2 * scale, 0.7 * scale),
        "parchment",
        "brass_trim",
        "brass_trim",
        rotation=(tilt_x, yaw_deg, 0.0),
    )
    m.cube(
        f"{tag}_clasp",
        (px, py + 3.6 * scale, pz),
        (5.8 * scale, 1.0 * scale, 1.1 * scale),
        "brass_trim",
        rotation=(tilt_x, yaw_deg, 0.0),
    )
    m.cube(
        f"{tag}_gem",
        (px, py - 3.9 * scale, pz),
        (1.6 * scale, 1.6 * scale, 1.1 * scale),
        "violet_glow",
        rotation=(tilt_x, yaw_deg, 45.0),
    )


def add_curved_eave_canopy_segment(
    m: ModelBuilder,
    tag: str,
    radius: float,
    y_eave: float,
    angle_deg: float,
    arc_width: float,
    depth: float,
):
    """One open-sky slate roof eave wing perched at `radius` facing inward, leaving a wide open center."""
    a = math.radians(angle_deg)
    cx = radius * math.sin(a)
    cz = radius * math.cos(a)
    m.push_group(f"eave_{tag}", origin=(cx, y_eave, cz), rotation=(0.0, angle_deg, 0.0))
    # Under-beam in dark walnut
    m.cube(f"eave_beam_{tag}", (cx, y_eave - 1.4, cz), (arc_width - 2.0, 2.8, 3.6), "wood_dark", "brass_trim")
    # Sloped main slate roof panel (sloping gently outward)
    m.cube(
        f"eave_roof_{tag}",
        (cx, y_eave + 2.4, cz),
        (arc_width, 2.2, depth),
        "slate_roof",
        "slate_roof",
        "wood_warm",
        rotation=(16.0, 0.0, 0.0),
        origin=(cx, y_eave + 2.4, cz),
    )
    # Upper brass ridge trim
    m.cube(
        f"eave_ridge_{tag}",
        (cx, y_eave + 4.4, cz - depth * 0.34),
        (arc_width + 2.2, 1.8, 2.4),
        "brass_trim",
    )
    # Upturned outer corner ornaments
    for side in (-1.0, 1.0):
        m.cube(
            f"eave_tip_{tag}_{int(side + 2)}",
            (cx + side * (arc_width * 0.5 + 1.0), y_eave + 2.8, cz + depth * 0.42),
            (3.2, 2.2, 3.2),
            "brass_trim",
            rotation=(-12.0, 0.0, side * 18.0),
        )
    m.pop_group()


def add_hanging_lantern(m: ModelBuilder, tag: str, anchor: tuple[float, float, float], chain_h: float = 8.0):
    """Hanging violet-gold archive lantern suspended beneath an eave or bracket."""
    ax, ay, az = anchor
    m.cube(f"{tag}_chain", (ax, ay - chain_h * 0.5, az), (1.0, chain_h, 1.0), "brass_trim")
    ly = ay - chain_h - 3.0
    m.cube(f"{tag}_cap", (ax, ly + 3.2, az), (5.6, 1.4, 5.6), "brass_trim")
    m.cube(f"{tag}_body", (ax, ly, az), (4.4, 5.2, 4.4), "lantern_pane")
    m.cube(f"{tag}_foot", (ax, ly - 3.0, az), (5.0, 1.2, 5.0), "brass_trim")
    m.crystal_mesh(f"{tag}_tassel", (ax, ly - 5.2, az), 1.2, 1.9, "violet_glow", sides=6)


# ---------------------------------------------------------------------------
# TIER 0: 众生抄录台 (4 slots, ~4.5 x 4.5 x 4.0 blocks)
# ---------------------------------------------------------------------------
def build_tier_0(atlas_b64: str) -> tuple[dict, list[tuple[float, float, float]], list[str]]:
    m = ModelBuilder(f"{PREFIX}_tier_0", NS, UV_MAP)
    slots: list[tuple[float, float, float]] = []
    slot_labels = ["NW", "NE", "SW", "SE"]

    m.push_group("static_structure")
    # Octagonal two-step quartz & walnut podium (outer width ~70u = 4.38 blocks)
    m.profile_mesh(
        "t0_base_plinth",
        (0.0, 0.0, 0.0),
        sides=8,
        rings=[
            (0.0, 35.0),
            (3.0, 34.0),
            (4.0, 31.0),
            (8.0, 30.0),
        ],
        materials=["quartz_base", "brass_trim", "quartz_trim"],
        caps=(None, "quartz_base"),
    )
    # Recessed violet archive carpet inset on podium top
    m.profile_mesh(
        "t0_carpet_inlay",
        (0.0, 8.0, 0.0),
        sides=8,
        rings=[(0.0, 23.0), (0.6, 22.5)],
        materials=["brass_trim"],
        caps=(None, "carpet_violet"),
    )
    # Front (+Z) smooth sloped quartz entry ramp
    m.sloped_ramp_mesh(
        "t0_front_ramp",
        (0.0, 0.0, 34.0),
        width=18.0,
        length=12.0,
        h_low=1.0,
        h_high=8.0,
        direction="+Z",
        top_mat="quartz_base",
        side_mat="quartz_trim",
    )
    # Low flanking curb blocks snug against the octagonal plinth edge
    for side in (-1.0, 1.0):
        m.cube(f"t0_ramp_curb_{int(side + 2)}", (side * 10.2, 4.5, 31.0), (2.4, 9.0, 6.0), "quartz_trim", "brass_trim")

    # Central core recording mirror plinth (open overhead for violet beam)
    add_core_mirror_plinth(m, top_y=13.5, radius=9.5, tall=False)

    # Rear (-Z) scholarly carved chronicle stele (adds distinctive asymmetrical silhouette)
    add_engraved_stele(m, "t0_rear", 0.0, 8.0, -24.0, width=14.0, height=25.0, depth=4.5, yaw_deg=0.0)

    # 4 Reading Lecterns at NW, NE, SW, SE (strict order 0..3)
    t0_angles = [
        (-135.0, 135.0),  # 0: NW (-X, -Z) facing center
        (135.0, -135.0),  # 1: NE (+X, -Z)
        (-45.0, 45.0),    # 2: SW (-X, +Z)
        (45.0, -45.0),    # 3: SE (+X, +Z)
    ]
    lectern_r = 22.5
    slot_yaws = []
    for i, (pos_deg, _) in enumerate(t0_angles):
        a = math.radians(pos_deg)
        lx = lectern_r * math.sin(a)
        lz = lectern_r * math.cos(a)
        face_yaw = pos_deg  # faces outward toward approaching player
        slot_pos = add_lectern(m, f"t0_{i}", lx, 8.0, lz, yaw_deg=face_yaw, height=13.0, ornate=False)
        slots.append(slot_pos)
        slot_yaws.append(face_yaw)
    m.pop_group()  # static_structure

    # Animated decorative group (idle only; leaves center beam channel open)
    m.push_group("anim_t0_ring", origin=(0.0, 40.0, 0.0))
    add_ring_segments(m, "t0_brass_ring", (0.0, 40.0, 0.0), radius=14.5, count=12, seg_w=7.8, seg_h=1.3, seg_t=1.4, mat="brass_trim")
    for i in range(4):
        a = math.radians(i * 90.0)
        px = 16.5 * math.sin(a)
        pz = 16.5 * math.cos(a)
        add_floating_page_tag(m, f"t0_tag_{i}", (px, 40.5, pz), yaw_deg=i * 90.0, tilt_x=18.0, scale=0.72)
    m.pop_group()

    # Pedestal slot groups (exact locator anchors + preview Bestiary tomes)
    m.push_group("pedestal_slots")
    for i, (pos, syaw) in enumerate(zip(slots, slot_yaws)):
        m.push_group(f"slot_{i}", origin=pos)
        add_preview_tome(m, i, pos, yaw_deg=syaw)
        m.pop_group()
    m.pop_group()

    # Seamless 6.0s idle animation
    length = 6.0
    tracks = {
        "anim_t0_ring": make_float_spin_track(NS, "t0_ring", length, bob=2.2, spin_deg=360.0, tilt_x=3.5, tilt_z=2.5),
    }
    for i in range(len(slots)):
        tracks[f"slot_{i}"] = make_slot_idle_track(NS, f"t0_slot_{i}", length, bob=1.2, phase_idx=i)

    doc = make_bbmodel_doc(m, f"{PREFIX}_atlas.png", atlas_b64, [{"name": "idle", "length": length, "tracks": tracks}])
    return doc, slots, slot_labels


# ---------------------------------------------------------------------------
# TIER 1: 博物典籍阁 (8 slots, ~7.6 x 7.6 x 6.6 blocks)
# ---------------------------------------------------------------------------
def build_tier_1(atlas_b64: str) -> tuple[dict, list[tuple[float, float, float]], list[str]]:
    m = ModelBuilder(f"{PREFIX}_tier_1", NS, UV_MAP)
    slots: list[tuple[float, float, float]] = []
    slot_labels = ["W-F", "E-F", "W-MF", "E-MF", "W-MB", "E-MB", "W-B", "E-B"]

    m.push_group("static_structure")
    # 12-sided stepped quartz & dark-wood grand terrace (~114u = 7.1 blocks diameter)
    m.profile_mesh(
        "t1_base_terrace",
        (0.0, 0.0, 0.0),
        sides=12,
        rings=[
            (0.0, 57.0),
            (3.5, 56.0),
            (5.0, 52.0),
            (10.0, 51.0),
        ],
        materials=["quartz_base", "brass_trim", "quartz_trim"],
        caps=(None, "quartz_base"),
    )
    # Inner raised carpet ring around the central recording mirror
    m.profile_mesh(
        "t1_inner_carpet",
        (0.0, 10.0, 0.0),
        sides=12,
        rings=[(0.0, 34.0), (1.0, 33.2)],
        materials=["brass_trim"],
        caps=(None, "carpet_violet"),
    )
    # Violet spirit channel inlays radiating N/S/E/W
    for rot in (0.0, 90.0):
        m.cube(f"t1_channel_{int(rot)}", (0.0, 10.4, 0.0), (2.4, 0.9, 92.0), "violet_glow", rotation=(0.0, rot, 0.0))

    # Front (+Z) main sloped ramp + East/West side ramps for comfortable player flow
    m.sloped_ramp_mesh(
        "t1_ramp_front",
        (0.0, 0.0, 55.5),
        width=22.0,
        length=14.0,
        h_low=1.0,
        h_high=10.0,
        direction="+Z",
        top_mat="quartz_base",
        side_mat="quartz_trim",
    )
    for side, dname in [(-1.0, "-X"), (1.0, "+X")]:
        m.sloped_ramp_mesh(
            f"t1_ramp_{dname}",
            (side * 55.5, 0.0, 0.0),
            width=16.0,
            length=12.0,
            h_low=1.0,
            h_high=10.0,
            direction=dname,
            top_mat="quartz_base",
            side_mat="quartz_trim",
        )

    # Central recording mirror altar (tall, crisp, open overhead)
    add_core_mirror_plinth(m, top_y=18.0, radius=12.0, tall=True)

    # 4 Tall Walnut & Brass Pavilion Pillars at diagonals supporting segmented open-sky eaves
    pillar_r = 47.0
    eave_y = 66.0
    for i, ang_deg in enumerate([-135.0, 135.0, -45.0, 45.0]):
        a = math.radians(ang_deg)
        px = pillar_r * math.sin(a)
        pz = pillar_r * math.cos(a)
        # Quartz pillar footing
        m.profile_mesh(
            f"t1_pillar_foot_{i}",
            (px, 10.0, pz),
            sides=8,
            rings=[(0.0, 5.2), (4.0, 4.4)],
            materials=["quartz_trim"],
            caps=(None, "brass_trim"),
        )
        # Main column shaft
        m.cube(f"t1_pillar_shaft_{i}", (px, 14.0 + 26.0, pz), (5.6, 52.0, 5.6), "wood_dark", "brass_trim")
        # Decorative brass bands
        for by in (24.0, 44.0, 62.0):
            m.cube(f"t1_pillar_band_{i}_{int(by)}", (px, by, pz), (6.8, 1.8, 6.8), "brass_trim")
        # Segmented curved slate eave wing (leaves >4.5-block open sky skylight above center)
        add_curved_eave_canopy_segment(m, f"t1_{i}", radius=48.5, y_eave=eave_y, angle_deg=ang_deg, arc_width=32.0, depth=18.0)

    # Connecting curved tie-beams between diagonal pillars along the outer perimeter
    for i, (a0, a1) in enumerate([(-135, -45), (45, 135)]):
        p0 = (pillar_r * math.sin(math.radians(a0)), 62.0, pillar_r * math.cos(math.radians(a0)))
        p2 = (pillar_r * math.sin(math.radians(a1)), 62.0, pillar_r * math.cos(math.radians(a1)))
        pm = ((p0[0] + p2[0]) * 0.54, 67.5, (p0[2] + p2[2]) * 0.54)
        m.bezier_tube_mesh(
            f"t1_side_arch_{i}",
            p0,
            pm,
            p2,
            2.2,
            2.6,
            2.2,
            segments=8,
            sides=6,
            mat="wood_dark",
            accent_mat="brass_trim",
            jitter_amp=0.0,
        )

    # Rear (-Z) Archive Codex Cabinet + Vertical Chronicle Book-Wheel Frame
    m.push_group("t1_rear_archive", origin=(0.0, 10.0, -45.0))
    # Decorative tripartite bookshelf wall (purely visual backdrop, distinct from lecterns)
    m.cube("t1_cabinet_base", (0.0, 12.5, -46.0), (38.0, 5.0, 8.0), "quartz_trim", "wood_dark")
    m.cube("t1_cabinet_body", (0.0, 29.0, -46.5), (34.0, 28.0, 6.2), "bookshelf_row", "wood_dark", "wood_dark")
    m.cube("t1_cabinet_back", (0.0, 29.0, -49.2), (36.0, 30.0, 2.0), "wood_dark", "brass_trim")
    m.cube("t1_cabinet_cornice", (0.0, 44.2, -46.0), (39.0, 2.8, 9.0), "brass_trim", "slate_roof")
    # Twin vertical brass-capped wheel stanchions rising behind the cabinet
    for side in (-1.0, 1.0):
        m.cube(f"t1_wheel_post_{int(side + 2)}", (side * 15.0, 61.0, -46.0), (3.4, 34.0, 3.4), "wood_dark", "brass_trim")
    m.pop_group()

    # 8 Reading Lecterns arranged symmetrically left/right in a clear walkable gallery
    # Paired front-to-back so numbering 0..7 is intuitive and well spaced (>=26u apart)
    t1_slot_specs = [
        (-28.0, 38.0, 10.0, 14.0),   # 0: W-F
        (28.0, 38.0, 10.0, 14.0),    # 1: E-F
        (-66.0, 38.0, 10.0, 14.0),   # 2: W-MF
        (66.0, 38.0, 10.0, 14.0),    # 3: E-MF
        (-112.0, 38.0, 10.0, 16.5),  # 4: W-MB (slightly elevated)
        (112.0, 38.0, 10.0, 16.5),   # 5: E-MB
        (-150.0, 36.0, 10.0, 16.5),  # 6: W-B
        (150.0, 36.0, 10.0, 16.5),   # 7: E-B
    ]
    slot_yaws = []
    for i, (ang_deg, rad, by, lh) in enumerate(t1_slot_specs):
        a = math.radians(ang_deg)
        lx = rad * math.sin(a)
        lz = rad * math.cos(a)
        slot_pos = add_lectern(m, f"t1_{i}", lx, by, lz, yaw_deg=ang_deg, height=lh, ornate=(i >= 4))
        slots.append(slot_pos)
        slot_yaws.append(ang_deg)
    m.pop_group()  # static_structure

    # Animated decorative groups (all outside central vertical light-beam shaft)
    # 1. Rear vertical rotating Book-Wheel (翻页书轮)
    wheel_ctr = (0.0, 68.0, -45.5)
    m.push_group("anim_t1_book_wheel", origin=wheel_ctr)
    # Hub & vertical wheel rim in X-Y plane
    m.cube("t1_wheel_hub", wheel_ctr, (4.8, 4.8, 5.2), "brass_trim")
    m.crystal_mesh("t1_wheel_core_gem", (wheel_ctr[0], wheel_ctr[1], wheel_ctr[2] + 3.0), 2.4, 3.2, "violet_glow", sides=6)
    wheel_r = 16.0
    for i in range(6):
        a = i * math.tau / 6.0
        wx = wheel_ctr[0] + wheel_r * math.cos(a)
        wy = wheel_ctr[1] + wheel_r * math.sin(a)
        # Spoke
        m.cube(
            f"t1_wheel_spoke_{i}",
            (wheel_ctr[0] + wheel_r * 0.5 * math.cos(a), wheel_ctr[1] + wheel_r * 0.5 * math.sin(a), wheel_ctr[2]),
            (wheel_r, 1.4, 1.4),
            "brass_trim",
            rotation=(0.0, 0.0, math.degrees(a)),
        )
        # Mounted folio page leaf
        m.cube(
            f"t1_wheel_page_{i}",
            (wx, wy, wheel_ctr[2] + 0.6),
            (5.4, 7.0, 0.9),
            "parchment",
            "brass_trim",
            "brass_trim",
            rotation=(0.0, 0.0, math.degrees(a) + 90.0),
        )
    m.pop_group()

    # 2. Inner overhead astrolabe recording ring (hollow, leaves skylight open)
    m.push_group("anim_t1_inner_ring", origin=(0.0, 56.0, 0.0))
    add_ring_segments(m, "t1_in_ring", (0.0, 56.0, 0.0), radius=24.0, count=12, seg_w=12.8, seg_h=1.5, seg_t=1.6, mat="brass_trim", accent_mat="violet_crystal")
    for i in range(4):
        a = math.radians(i * 90.0 + 45.0)
        add_floating_page_tag(m, f"t1_in_tag_{i}", (26.0 * math.sin(a), 56.0, 26.0 * math.cos(a)), yaw_deg=i * 90.0 + 45.0, scale=0.82)
    m.pop_group()

    # 3. Outer counter-rotating halo ring
    m.push_group("anim_t1_outer_ring", origin=(0.0, 74.0, 0.0))
    add_ring_segments(m, "t1_out_ring", (0.0, 74.0, 0.0), radius=34.0, count=16, seg_w=13.5, seg_h=1.6, seg_t=1.8, mat="brass_trim")
    m.pop_group()

    # 4. Four gently swaying hanging lanterns under the diagonal eaves
    for i, ang_deg in enumerate([-135.0, 135.0, -45.0, 45.0]):
        a = math.radians(ang_deg)
        anchor = (39.0 * math.sin(a), eave_y - 2.0, 39.0 * math.cos(a))
        m.push_group(f"anim_t1_lantern_{i}", origin=anchor)
        add_hanging_lantern(m, f"t1_lnt_{i}", anchor, chain_h=7.0)
        m.pop_group()

    # Pedestal slots
    m.push_group("pedestal_slots")
    for i, (pos, syaw) in enumerate(zip(slots, slot_yaws)):
        m.push_group(f"slot_{i}", origin=pos)
        add_preview_tome(m, i, pos, yaw_deg=syaw)
        m.pop_group()
    m.pop_group()

    # Seamless 8.0s idle animation
    length = 8.0
    tracks = {
        "anim_t1_book_wheel": [
            kf(NS, "rotation", 0.0, 0.0, 0.0, 0.0, "t1_bw/r0", "linear"),
            kf(NS, "rotation", length, 0.0, 0.0, 360.0, "t1_bw/r1", "linear"),
        ],
        "anim_t1_inner_ring": make_float_spin_track(NS, "t1_in_ring", length, bob=2.4, spin_deg=360.0, tilt_x=3.0, tilt_z=2.0),
        "anim_t1_outer_ring": make_float_spin_track(NS, "t1_out_ring", length, bob=-1.8, spin_deg=-360.0, tilt_x=2.0, tilt_z=-2.5),
    }
    for i in range(4):
        tracks[f"anim_t1_lantern_{i}"] = make_sway_track(NS, f"t1_lnt_{i}", length, amp_x=4.2, amp_z=3.0, phase_flip=(i % 2 == 1))
    for i in range(len(slots)):
        tracks[f"slot_{i}"] = make_slot_idle_track(NS, f"t1_slot_{i}", length, bob=1.3, phase_idx=i)

    doc = make_bbmodel_doc(m, f"{PREFIX}_atlas.png", atlas_b64, [{"name": "idle", "length": length, "tracks": tracks}])
    return doc, slots, slot_labels


# ---------------------------------------------------------------------------
# TIER 2: 万象余录殿 (12 slots, ~11.2 x 11.2 x 9.6 blocks)
# ---------------------------------------------------------------------------
def build_tier_2(atlas_b64: str) -> tuple[dict, list[tuple[float, float, float]], list[str]]:
    m = ModelBuilder(f"{PREFIX}_tier_2", NS, UV_MAP)
    slots: list[tuple[float, float, float]] = []
    slot_labels = [
        "NW", "NE", "SW", "SE",
        "WF", "EF", "W1", "E1",
        "W2", "E2", "WB", "EB",
    ]

    m.push_group("static_structure")
    # 16-sided monumental stepped quartz plaza (~170u = 10.6 blocks wide)
    m.profile_mesh(
        "t2_outer_plaza",
        (0.0, 0.0, 0.0),
        sides=16,
        rings=[
            (0.0, 85.0),
            (4.0, 84.0),
            (6.0, 80.0),
            (12.0, 79.0),
        ],
        materials=["quartz_base", "brass_trim", "quartz_trim"],
        caps=(None, "quartz_base"),
    )
    # Raised outer gallery ring (step up to Y=16 on perimeter, central court stays at Y=12)
    # Constructed as 12 architectural terrace arcs leaving wide openings at +Z and ±X ramps
    # Plus a unified inner circular violet-carpeted sanctuary court
    m.profile_mesh(
        "t2_inner_court",
        (0.0, 12.0, 0.0),
        sides=16,
        rings=[(0.0, 52.0), (1.0, 51.2)],
        materials=["brass_trim"],
        caps=(None, "carpet_violet"),
    )
    # Eight radial violet spirit conduits inlaid in the plaza floor
    for i in range(4):
        m.cube(f"t2_conduit_{i}", (0.0, 12.4, 0.0), (2.2, 0.9, 148.0), "violet_glow", rotation=(0.0, i * 45.0, 0.0))

    # Three ceremonial entry ramps (+Z grand stair, +X and -X side stairs)
    m.sloped_ramp_mesh(
        "t2_ramp_front",
        (0.0, 0.0, 83.0),
        width=28.0,
        length=18.0,
        h_low=1.0,
        h_high=12.0,
        direction="+Z",
        top_mat="quartz_base",
        side_mat="quartz_trim",
    )
    for side in (-1.0, 1.0):
        m.cube(f"t2_front_balustrade_{int(side + 2)}", (side * 15.6, 6.2, 81.0), (3.0, 12.4, 12.0), "quartz_trim", "brass_trim")
        m.crystal_mesh(f"t2_front_post_gem_{int(side + 2)}", (side * 15.6, 15.6, 85.0), 2.0, 2.8, "violet_crystal", sides=6)

    for side, dname in [(-1.0, "-X"), (1.0, "+X")]:
        m.sloped_ramp_mesh(
            f"t2_ramp_{dname}",
            (side * 83.0, 0.0, 0.0),
            width=20.0,
            length=16.0,
            h_low=1.0,
            h_high=12.0,
            direction=dname,
            top_mat="quartz_base",
            side_mat="quartz_trim",
        )

    # Central Grand Recording Mirror Altar (wide drop-collection apron, totally open overhead)
    add_core_mirror_plinth(m, top_y=21.0, radius=14.5, tall=True)

    # 6 Monumental Hall Columns around the outer perimeter supporting 6 tiered slate eave wings
    # Placed at angles that never obstruct the 12 lecterns or 3 ramps
    col_angles = [-150.0, -90.0, -30.0, 30.0, 90.0, 150.0]
    # Shift ±90 off the ±X ramps: use 6 clean angles avoiding 0, ±90, 180
    col_angles = [-152.0, -112.0, -68.0, -28.0, 28.0, 68.0, 112.0, 152.0]
    col_r = 74.0
    eave_y_low = 74.0
    eave_y_high = 94.0

    for i, ang_deg in enumerate(col_angles):
        a = math.radians(ang_deg)
        px = col_r * math.sin(a)
        pz = col_r * math.cos(a)
        m.profile_mesh(
            f"t2_col_foot_{i}",
            (px, 12.0, pz),
            sides=8,
            rings=[(0.0, 5.8), (5.0, 4.8)],
            materials=["quartz_trim"],
            caps=(None, "brass_trim"),
        )
        m.cube(f"t2_col_shaft_{i}", (px, 17.0 + 38.0, pz), (6.2, 76.0, 6.2), "wood_dark", "brass_trim")
        for by in (30.0, 54.0, 76.0, 91.0):
            m.cube(f"t2_col_band_{i}_{int(by)}", (px, by, pz), (7.6, 2.0, 7.6), "brass_trim")

    # Double-tier open-sky roof canopy wings (6 broad wings forming a grand open-center oculus >6 blocks wide)
    wing_angles = [-132.0, -48.0, 48.0, 132.0]
    for i, ang_deg in enumerate(wing_angles):
        add_curved_eave_canopy_segment(m, f"t2_low_{i}", radius=75.0, y_eave=eave_y_low, angle_deg=ang_deg, arc_width=44.0, depth=20.0)
        add_curved_eave_canopy_segment(m, f"t2_high_{i}", radius=66.0, y_eave=eave_y_high, angle_deg=ang_deg, arc_width=36.0, depth=17.0)

    # Sweeping Bezier timber arches linking the upper colonnade around the open oculus
    for i in range(len(col_angles)):
        a0 = col_angles[i]
        a1 = col_angles[(i + 1) % len(col_angles)]
        # Skip front grand entrance arch low beam so +Z entry feels soaring & welcoming
        p0 = (col_r * math.sin(math.radians(a0)), 88.0, col_r * math.cos(math.radians(a0)))
        p2 = (col_r * math.sin(math.radians(a1)), 88.0, col_r * math.cos(math.radians(a1)))
        mid_ang = math.radians((a0 + a1) * 0.5) if abs(a1 - a0) < 180 else math.pi
        pm = (col_r * 1.03 * math.sin(mid_ang), 98.0, col_r * 1.03 * math.cos(mid_ang))
        m.bezier_tube_mesh(
            f"t2_upper_arch_{i}",
            p0,
            pm,
            p2,
            2.4,
            3.0,
            2.4,
            segments=8,
            sides=6,
            mat="wood_dark",
            accent_mat="brass_trim",
            jitter_amp=0.0,
        )

    # Rear (-Z) Monumental Grand Chronicle Stele + Twin Archive Wall Cabinets
    add_engraved_stele(m, "t2_grand_rear", 0.0, 12.0, -73.0, width=24.0, height=58.0, depth=7.0, yaw_deg=0.0)
    for side in (-1.0, 1.0):
        ang = side * 158.0
        a = math.radians(ang)
        cx, cz = 72.0 * math.sin(a), 72.0 * math.cos(a)
        m.push_group(f"t2_side_cabinet_{int(side + 2)}", origin=(cx, 12.0, cz), rotation=(0.0, ang, 0.0))
        m.cube(f"t2_cab_base_{int(side + 2)}", (cx, 15.0, cz), (22.0, 6.0, 7.0), "quartz_trim", "wood_dark")
        m.cube(f"t2_cab_books_{int(side + 2)}", (cx, 35.0, cz), (19.0, 34.0, 5.6), "bookshelf_row", "wood_dark")
        m.cube(f"t2_cab_top_{int(side + 2)}", (cx, 53.5, cz), (23.0, 3.0, 8.2), "brass_trim", "slate_roof")
        m.pop_group()

    # 12 Reading Lecterns:
    #   Inner ring: 4 ornate lecterns (slots 0..3) at radius 38u on inner sanctuary court (Y=12)
    #   Outer ring: 8 ornate lecterns (slots 4..11) at radius 61u on stepped plinths (Y=16)
    inner_specs = [
        (-135.0, 38.0, 12.0, 14.5),  # 0: In-NW
        (135.0, 38.0, 12.0, 14.5),   # 1: In-NE
        (-45.0, 38.0, 12.0, 14.5),   # 2: In-SW
        (45.0, 38.0, 12.0, 14.5),    # 3: In-SE
    ]
    outer_specs = [
        (-24.0, 60.0, 15.0, 16.0),   # 4: Out-WF
        (24.0, 60.0, 15.0, 16.0),    # 5: Out-EF
        (-64.0, 61.0, 15.0, 16.0),   # 6: Out-WMF
        (64.0, 61.0, 15.0, 16.0),    # 7: Out-EMF
        (-114.0, 61.0, 15.0, 16.0),  # 8: Out-WMB
        (114.0, 61.0, 15.0, 16.0),   # 9: Out-EMB
        (-148.0, 58.0, 15.0, 16.0),  # 10: Out-WB
        (148.0, 58.0, 15.0, 16.0),   # 11: Out-EB
    ]
    slot_yaws = []
    for i, (ang_deg, rad, by, lh) in enumerate(inner_specs + outer_specs):
        a = math.radians(ang_deg)
        lx = rad * math.sin(a)
        lz = rad * math.cos(a)
        if i >= 4:
            # Individual stepped quartz dais under each outer-ring lectern
            m.profile_mesh(
                f"t2_outer_dais_{i}",
                (lx, 12.0, lz),
                sides=8,
                rings=[(0.0, 8.6), (3.0, 8.0)],
                materials=["quartz_trim"],
                caps=(None, "quartz_base"),
            )
        slot_pos = add_lectern(m, f"t2_{i}", lx, by, lz, yaw_deg=ang_deg, height=lh, ornate=True)
        slots.append(slot_pos)
        slot_yaws.append(ang_deg)
    m.pop_group()  # static_structure

    # Animated decorative assemblies (all framing the open central light beam, never blocking it)
    # 1. Grand Tilted Celestial Folio Wheel (天穹翻页书轮)
    m.push_group("anim_t2_folio_wheel", origin=(0.0, 114.0, 0.0), rotation=(10.0, 0.0, 6.0))
    add_ring_segments(m, "t2_folio_rim_in", (0.0, 114.0, 0.0), radius=46.0, count=20, seg_w=14.6, seg_h=1.8, seg_t=2.0, mat="brass_trim")
    add_ring_segments(m, "t2_folio_rim_out", (0.0, 114.0, 0.0), radius=54.0, count=20, seg_w=17.0, seg_h=1.5, seg_t=1.6, mat="violet_crystal", accent_mat="brass_trim")
    for i in range(12):
        a = i * math.tau / 12.0
        px = 50.0 * math.sin(a)
        pz = 50.0 * math.cos(a)
        add_floating_page_tag(m, f"t2_folio_{i}", (px, 114.5, pz), yaw_deg=math.degrees(a), tilt_x=22.0, scale=1.05)
    m.pop_group()

    # 2. Four swaying hanging lanterns under the lower roof wings
    for i, ang_deg in enumerate(wing_angles):
        a = math.radians(ang_deg)
        anchor = (63.0 * math.sin(a), eave_y_low - 2.0, 63.0 * math.cos(a))
        m.push_group(f"anim_t2_pendant_{i}", origin=anchor)
        add_hanging_lantern(m, f"t2_lnt_{i}", anchor, chain_h=9.0)
        m.pop_group()

    # 3. Floating chronicle gem above the rear grand stele
    stele_gem_pos = (0.0, 92.0, -73.0)
    m.push_group("anim_t2_stele_gem", origin=stele_gem_pos)
    m.crystal_mesh("t2_stele_core_gem", stele_gem_pos, 4.5, 7.2, "violet_glow", sides=8)
    add_ring_segments(m, "t2_stele_halo", stele_gem_pos, radius=8.2, count=8, seg_w=6.4, seg_h=1.2, seg_t=1.2, mat="brass_trim")
    m.pop_group()

    # Pedestal slots
    m.push_group("pedestal_slots")
    for i, (pos, syaw) in enumerate(zip(slots, slot_yaws)):
        m.push_group(f"slot_{i}", origin=pos)
        add_preview_tome(m, i, pos, yaw_deg=syaw)
        m.pop_group()
    m.pop_group()

    # Seamless 10.0s idle animation
    length = 10.0
    tracks = {
        "anim_t2_folio_wheel": make_float_spin_track(NS, "t2_folio", length, bob=2.8, spin_deg=360.0, tilt_x=10.0, tilt_z=6.0),
        "anim_t2_stele_gem": make_float_spin_track(NS, "t2_stele_gem", length, bob=3.0, spin_deg=360.0, tilt_x=0.0, tilt_z=0.0),
    }
    for i in range(4):
        tracks[f"anim_t2_pendant_{i}"] = make_sway_track(NS, f"t2_lnt_{i}", length, amp_x=4.5, amp_z=3.2, phase_flip=(i % 2 == 1))
    for i in range(len(slots)):
        tracks[f"slot_{i}"] = make_slot_idle_track(NS, f"t2_slot_{i}", length, bob=1.4, phase_idx=i)

    doc = make_bbmodel_doc(m, f"{PREFIX}_atlas.png", atlas_b64, [{"name": "idle", "length": length, "tracks": tracks}])
    return doc, slots, slot_labels


# ---------------------------------------------------------------------------
# Main Build Entry
# ---------------------------------------------------------------------------
def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reuse-atlas", action="store_true", help="Rebuild geometry and previews using the delivered atlas unchanged")
    args = parser.parse_args()
    atlas_path = OUT_DIR / f"{PREFIX}_atlas.png"
    if args.reuse_atlas:
        atlas_img = Image.open(atlas_path).convert("RGBA")
        atlas_bytes = atlas_path.read_bytes()
    else:
        atlas_img = build_atlas()
        atlas_img.save(atlas_path)
        atlas_bytes = atlas_path.read_bytes()
    atlas_np = np.array(atlas_img)

    atlas_b64 = base64.b64encode(atlas_bytes).decode("ascii")

    builders = [
        (0, "Shujou Yoroku T0 - Scholar's Lectern Circle (4 slots)", build_tier_0),
        (1, "Shujou Yoroku T1 - Archive Pavilion & Book Wheel (8 slots)", build_tier_1),
        (2, "Shujou Yoroku T2 - Grand Hall of Living Chronicles (12 slots)", build_tier_2),
    ]

    docs = []
    all_stats = {}
    all_labels = []
    tier_names = [
        "T0: Lectern Circle (4 slots)",
        "T1: Archive Pavilion (8 slots)",
        "T2: Living Chronicles Hall (12 slots)",
    ]

    for tier, title, fn in builders:
        doc, slots, labels = fn(atlas_b64)
        docs.append(doc)
        all_labels.append(labels)

        bb_path = OUT_DIR / f"{PREFIX}_tier_{tier}.bbmodel"
        bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

        st = compute_stats(doc, slots)
        all_stats[f"tier_{tier}"] = st
        render_5in1_sheet(doc, atlas_np, st, title, OUT_DIR / f"preview_tier_{tier}.png", bg_rgb=BG_RGB)
        print(
            f"[T{tier}] slots={st['pedestal_count']} "
            f"size={st['static_size_blocks']} clearance={st['clearance_blocks']} "
            f"quads={st['total_quads']} (static={st['static_quads']}, anim={st['dynamic_quads']})"
        )

    (OUT_DIR / "stats.json").write_text(json.dumps(all_stats, indent=2, ensure_ascii=False), encoding="utf-8")

    render_slot_map(
        header="Shujou Yoroku (gensokyou:shujou_yoroku_circle) - Stable Pedestal Slot Layout (T0:4 / T1:8 / T2:12)",
        tier_names=tier_names,
        slot_labels=all_labels,
        all_stats=all_stats,
        out_path=OUT_DIR / "slot_map.png",
        core_color=(172, 114, 242),
        slot_color=(226, 184, 96),
    )

    build_lineup_and_preview(
        ns=NS,
        prefix=PREFIX,
        atlas_filename=f"{PREFIX}_atlas.png",
        docs=docs,
        tier_titles=[
            "T0: Lectern Circle (4 slots)",
            "T1: Archive Pavilion (8 slots)",
            "T2: Living Chronicles Hall (12 slots)",
        ],
        pano_label="Shujou Yoroku | 1:1 Scale Tier Progression (T0 -> T1 -> T2)",
        atlas=atlas_np,
        atlas_b64=atlas_b64,
        out_dir=OUT_DIR,
        bg_rgb=BG_RGB,
    )
    print(f"Done! Outputs saved under {OUT_DIR}")


if __name__ == "__main__":
    main()
