"""Procedural Blockbench (.bbmodel) designer & preview generator for
Tsukumogami-no-Tsuka (付丧之冢 / gensokyou:tsukumogami_no_tsuka).

Tiers & strict pedestal counts:
  - Tier 0:  4 pedestals (slot_0 .. slot_3)  | ~4.8 x 4.8 blocks
  - Tier 1:  8 pedestals (slot_0 .. slot_7)  | ~7.8 x 7.8 blocks
  - Tier 2: 12 pedestals (slot_0 .. slot_11) | ~11.2 x 11.2 blocks

Design invariants:
  - Single central ash/incineration brazier above core (0,0,0) with open
    vertical flue for active-state fire & black smoke (serial burning, never
    implying parallel burning per pedestal).
  - Cracked pottery jars, weathered anvil silhouette, buried vinyl-disc reliefs,
    kintsugi gold seams are purely sculptural (no extra container functionality).
  - Idle animation is strictly non-working: gentle phase-offset sway on paper
    ofuda/tanzaku tags, hanging bronze bells, and hanging lantern frames; NO
    permanent fire or smoke in idle.
  - All pedestals are reachable on foot with clear walkways and front (+Z) entry.
  - No recipes.json emitted (model design does not author recipes or costs).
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

DESIGN_DIR = Path(__file__).resolve().parent.parent
if str(DESIGN_DIR) not in sys.path:
    sys.path.insert(0, str(DESIGN_DIR))

from _bbmodel_kit import (  # noqa: E402
    TEX_SIZE,
    ModelBuilder,
    build_lineup_and_preview,
    clamp_rgb,
    compute_stats,
    hash2,
    kf,
    make_bbmodel_doc,
    make_slot_idle_track,
    make_sway_track,
    render_5in1_sheet,
    render_slot_map,
)

OUT_DIR = Path(__file__).resolve().parent
NS = "tsukumogami_mound"
PREFIX = "tsukumogami"

# ---------------------------------------------------------------------------
# 1. Shared 256x256 Pixel-Art Material Atlas (4x4 grid of 64x64 tiles)
# ---------------------------------------------------------------------------
TILE = 64

MAT_SLOTS = {
    # Row 0: Stones & Kintsugi
    "weathered_stone": (0, 0),
    "kintsugi_stone":  (1, 0),
    "dark_slate":      (2, 0),
    "mossy_stone":     (3, 0),
    # Row 1: Woods & Roofs
    "charred_wood":    (0, 1),
    "aged_cedar":      (1, 1),
    "roof_tile":       (2, 1),
    "shimenawa_rope":  (3, 1),
    # Row 2: Pottery, Ash, Iron, Disc
    "terracotta":      (0, 2),
    "cracked_pottery": (1, 2),
    "cold_ash":        (2, 2),
    "weathered_iron":  (3, 2),
    # Row 3: Accents & Offerings
    "kintsugi_gold":   (0, 3),
    "ofuda_paper":     (1, 3),
    "vinyl_disc":      (2, 3),
    "vermilion_seal":  (3, 3),
}

UV_MAP: dict[str, tuple[int, int, int, int]] = {
    name: (col * TILE + 1, row * TILE + 1, (col + 1) * TILE - 1, (row + 1) * TILE - 1)
    for name, (col, row) in MAT_SLOTS.items()
}


def build_atlas() -> Image.Image:
    arr = np.zeros((TEX_SIZE, TEX_SIZE, 4), dtype=np.uint8)

    def paint_tile(name: str, fn):
        col, row = MAT_SLOTS[name]
        x0, y0 = col * TILE, row * TILE
        for ly in range(TILE):
            for lx in range(TILE):
                arr[y0 + ly, x0 + lx] = fn(lx, ly)

    # weathered_stone: warm-cool ancient grave stone with masonry joints
    def f_stone(x, y):
        n = hash2(x // 2, y // 2, 11) * 20 + hash2(x, y, 17) * 10
        base = 96 + n
        seam = (y % 16 == 0) or ((x + (y // 16) * 12) % 24 == 0)
        if seam:
            base -= 22
        return clamp_rgb(base, base - 2, base - 5)

    # kintsugi_stone: dark ancient stone traversed by diagonal golden lacquer seams
    def f_kintsugi_stone(x, y):
        n = hash2(x // 2, y // 2, 23) * 18 + hash2(x, y, 29) * 8
        base = 82 + n
        # Organic jagged diagonal crack
        wobble = math.sin(x * 0.22) * 3.2 + math.cos(y * 0.19) * 2.4
        d1 = abs((x - y) + wobble)
        d2 = abs((x + y * 0.7 - 52) - wobble * 0.8)
        if d1 < 1.9 or d2 < 1.5:
            g = hash2(x, y, 31) * 24
            return clamp_rgb(208 + g, 166 + g * 0.8, 66 + g * 0.3)
        if d1 < 3.1 or d2 < 2.6:
            return clamp_rgb(base - 24, base - 24, base - 22)
        return clamp_rgb(base, base - 3, base - 7)

    # dark_slate: deep basalt/slate trim
    def f_slate(x, y):
        n = hash2(x // 2, y // 2, 41) * 14 + hash2(x, y, 43) * 8
        b = 50 + n
        if y % 12 == 0:
            b -= 10
        return clamp_rgb(b, b + 2, b + 6)

    # mossy_stone: weathered stone with subtle dried moss patches
    def f_moss(x, y):
        n = hash2(x // 2, y // 2, 53) * 18
        m = hash2(x // 4, y // 4, 59)
        if m > 0.56 and y < 44:
            return clamp_rgb(66 + n * 0.7, 90 + n, 58 + n * 0.5)
        b = 88 + n
        return clamp_rgb(b, b - 1, b - 4)

    # charred_wood: deep smoked yakisugi timber
    def f_charred(x, y):
        grain = math.sin((x + hash2(x // 3, y // 6, 71) * 4) * 0.45) * 9
        n = hash2(x, y // 2, 73) * 10
        r = 56 + grain + n
        g = 42 + grain * 0.8 + n * 0.7
        b = 34 + grain * 0.6 + n * 0.5
        if x % 16 == 0:
            r -= 12
            g -= 10
            b -= 8
        return clamp_rgb(r, g, b)

    # aged_cedar: warm dark brown weathered wood
    def f_cedar(x, y):
        grain = math.sin((y + hash2(x // 6, y // 2, 83) * 3) * 0.5) * 11
        n = hash2(x // 2, y, 89) * 10
        return clamp_rgb(98 + grain + n, 68 + grain * 0.8 + n * 0.7, 46 + grain * 0.5 + n * 0.4)

    # roof_tile: dark gray-blue kawara clay tiles with horizontal ridges
    def f_roof(x, y):
        ridge = math.sin(x * 0.52) * 12
        tier = (y % 12) < 2
        n = hash2(x, y, 97) * 8
        b = 54 + ridge + n - (14 if tier else 0)
        return clamp_rgb(b - 2, b + 1, b + 8)

    # shimenawa_rope: braided straw rope
    def f_rope(x, y):
        twist = math.sin((x + y * 1.4) * 0.55) * 18
        n = hash2(x, y, 101) * 12
        return clamp_rgb(168 + twist + n, 144 + twist * 0.8 + n, 92 + twist * 0.5 + n * 0.5)

    # terracotta: warm unglazed earthen pottery
    def f_terra(x, y):
        band = math.sin(y * 0.35) * 7
        n = hash2(x // 2, y // 2, 107) * 14 + hash2(x, y, 109) * 8
        return clamp_rgb(154 + band + n, 86 + band * 0.6 + n * 0.6, 58 + n * 0.5)

    # cracked_pottery: terracotta with kintsugi gold crack & dark soot smudge
    def f_cracked_pot(x, y):
        n = hash2(x // 2, y // 2, 113) * 14
        wob = math.sin(y * 0.25) * 3.0
        d = abs((x - 32) + wob)
        if d < 1.6:
            return clamp_rgb(212 + n * 0.7, 170 + n * 0.5, 68)
        soot = max(0.0, (y - 38) * 1.4)
        return clamp_rgb(148 + n - soot, 82 + n * 0.6 - soot * 0.7, 56 + n * 0.4 - soot * 0.5)

    # cold_ash: cooled hearth ash & dark charcoal flecks (NO bright fire in idle!)
    def f_ash(x, y):
        n = hash2(x // 2, y // 2, 127) * 26 + hash2(x, y, 131) * 12
        fleck = hash2(x // 3, y // 3, 137)
        if fleck > 0.82:
            # Dark charcoal lump
            return clamp_rgb(36 + n * 0.3, 34 + n * 0.3, 36 + n * 0.3)
        b = 68 + n
        return clamp_rgb(b, b - 2, b - 4)

    # weathered_iron: old forged anvil iron with subtle rust patina
    def f_iron(x, y):
        n = hash2(x // 2, y // 2, 149) * 16 + hash2(x, y, 151) * 8
        rust = hash2(x // 5, y // 5, 157)
        if rust > 0.74:
            return clamp_rgb(92 + n * 0.6, 60 + n * 0.4, 46 + n * 0.3)
        b = 58 + n
        return clamp_rgb(b + 2, b + 3, b + 6)

    # kintsugi_gold: antique brushed gold lacquer / tarnished bronze trim
    def f_gold(x, y):
        brush = math.sin(x * 0.3 + y * 0.15) * 12
        n = hash2(x, y, 163) * 14
        return clamp_rgb(198 + brush + n, 156 + brush * 0.8 + n * 0.7, 64 + n * 0.4)

    # ofuda_paper: cream washi paper with subtle ink brush strokes & red top band
    def f_ofuda(x, y):
        n = hash2(x, y, 173) * 10
        if 4 <= y <= 10 and 10 <= x <= 54:
            return clamp_rgb(176 + n * 0.5, 48 + n * 0.3, 42 + n * 0.3)
        # Vertical brush calligraphy hint
        if 26 <= x <= 38 and 16 <= y <= 54 and ((y // 5) % 2 == 0 or hash2(x // 2, y // 3, 179) > 0.58):
            return clamp_rgb(56 + n, 52 + n, 50 + n)
        return clamp_rgb(228 - n, 218 - n, 194 - n)

    # vinyl_disc: glossy black vinyl with fine concentric groove sheen
    def f_vinyl(x, y):
        dx, dy = x - 32, y - 32
        r = math.hypot(dx, dy)
        if r < 9.5:
            return clamp_rgb(168, 54, 44)  # Center red-ochre record label
        if r < 11.2:
            return clamp_rgb(206, 166, 74)  # Gold label rim
        groove = math.sin(r * 1.9) * 10
        sheen = max(0.0, math.cos(math.atan2(dy, dx) * 2.0 - 0.8)) * 18
        b = 26 + groove * 0.5 + sheen
        return clamp_rgb(b, b + 1, b + 4)

    # vermilion_seal: muted shrine lacquer red for small ritual seals/cords
    def f_seal(x, y):
        n = hash2(x // 2, y // 2, 191) * 12
        return clamp_rgb(164 + n, 48 + n * 0.4, 40 + n * 0.4)

    painters = {
        "weathered_stone": f_stone,
        "kintsugi_stone":  f_kintsugi_stone,
        "dark_slate":      f_slate,
        "mossy_stone":     f_moss,
        "charred_wood":    f_charred,
        "aged_cedar":      f_cedar,
        "roof_tile":       f_roof,
        "shimenawa_rope":  f_rope,
        "terracotta":      f_terra,
        "cracked_pottery": f_cracked_pot,
        "cold_ash":        f_ash,
        "weathered_iron":  f_iron,
        "kintsugi_gold":   f_gold,
        "ofuda_paper":     f_ofuda,
        "vinyl_disc":      f_vinyl,
        "vermilion_seal":  f_seal,
    }
    for name, fn in painters.items():
        paint_tile(name, fn)
    return Image.fromarray(arr, mode="RGBA")


# ---------------------------------------------------------------------------
# 2. Reusable Sculptural Primitives (Pottery, Anvil, Discs, Pedestals, Brazier)
# ---------------------------------------------------------------------------
def add_preview_fuel(m: ModelBuilder, slot_idx: int, pos: tuple[float, float, float]):
    """Alternate recognizable preview fuel items: vinyl record disc & painted pottery sherd.
    All elements are named `preview_item_*` so runtime exporters strip them cleanly.
    """
    sx, sy, sz = pos
    if slot_idx % 2 == 0:
        # Tilted vinyl disc (octagon/12-gon flat platter + center label)
        m.profile_mesh(
            f"preview_item_vinyl_disc_{slot_idx}",
            (sx, sy + 2.2, sz),
            sides=12,
            rings=[(-0.35, 3.6), (0.35, 3.6)],
            materials=["vinyl_disc"],
            caps=("vinyl_disc", "vinyl_disc"),
            rotation=(52.0, (slot_idx * 37) % 360, 14.0),
        )
        m.profile_mesh(
            f"preview_item_vinyl_label_{slot_idx}",
            (sx, sy + 2.2, sz),
            sides=8,
            rings=[(-0.45, 1.3), (0.45, 1.3)],
            materials=["vermilion_seal"],
            caps=("vermilion_seal", "vermilion_seal"),
            rotation=(52.0, (slot_idx * 37) % 360, 14.0),
        )
    else:
        # Cracked pottery sherd with kintsugi gold seam
        rot = (18.0, (slot_idx * 53) % 360, -24.0)
        m.cube(
            f"preview_item_sherd_body_{slot_idx}",
            (sx, sy + 2.1, sz),
            (4.8, 5.4, 0.9),
            "cracked_pottery",
            "terracotta",
            "terracotta",
            rotation=rot,
            origin=(sx, sy + 2.1, sz),
        )
        m.cube(
            f"preview_item_sherd_lip_{slot_idx}",
            (sx + 1.1, sy + 4.3, sz),
            (3.2, 1.4, 1.1),
            "kintsugi_gold",
            "terracotta",
            "cracked_pottery",
            rotation=rot,
            origin=(sx, sy + 2.1, sz),
        )


def add_pedestal_stand(
    m: ModelBuilder,
    idx: int,
    base_pos: tuple[float, float, float],
    height: float,
    style: str = "stone",
    core_dir_xz: tuple[float, float] = (0.0, 0.0),
) -> tuple[float, float, float]:
    """Build a static offering pedestal + return exact item anchor (x, y, z) in BB units."""
    bx, by, bz = base_pos
    if style == "stone":
        # Chamfered octagonal stone offering stand with gold rim & dish
        m.profile_mesh(
            f"pedestal_{idx}_base",
            (bx, by, bz),
            sides=8,
            rings=[
                (0.0, 5.6),
                (2.2, 5.2),
                (3.0, 3.8),
                (height - 3.6, 3.4),
                (height - 2.0, 5.4),
                (height - 0.6, 5.6),
                (height, 4.9),
            ],
            materials=[
                "dark_slate",
                "kintsugi_stone",
                "weathered_stone",
                "kintsugi_stone",
                "kintsugi_gold",
                "dark_slate",
            ],
            caps=("dark_slate", "weathered_stone"),
        )
    else:
        # Timber & gold-banded offering table (outer ring / elevated tier)
        m.profile_mesh(
            f"pedestal_{idx}_plinth",
            (bx, by, bz),
            sides=8,
            rings=[(0.0, 6.0), (2.4, 5.4), (3.4, 4.2)],
            materials=["dark_slate", "kintsugi_stone"],
            caps=("dark_slate", "kintsugi_stone"),
        )
        # 4 angled charred wood legs
        for lx, lz in [(-3.0, -3.0), (3.0, -3.0), (3.0, 3.0), (-3.0, 3.0)]:
            m.cube(
                f"pedestal_{idx}_leg",
                (bx + lx, by + 3.0 + (height - 5.5) * 0.5, bz + lz),
                (1.6, height - 5.0, 1.6),
                "charred_wood",
            )
        # Offering tray top with gold band
        m.profile_mesh(
            f"pedestal_{idx}_tray",
            (bx, by + height - 2.6, bz),
            sides=8,
            rings=[(0.0, 5.4), (1.2, 6.1), (2.2, 6.1), (2.6, 5.2)],
            materials=["aged_cedar", "kintsugi_gold", "charred_wood"],
            caps=("aged_cedar", "dark_slate"),
        )

    # Subtle kintsugi conduit bar on floor pointing toward central brazier
    # (visual cue: all pedestals feed the single central brazier serially)
    dx, dz = core_dir_xz
    dist = math.hypot(dx, dz)
    if dist > 12.0:
        ux, uz = dx / dist, dz / dist
        conduit_len = min(dist - 14.0, 18.0)
        if conduit_len > 3.0:
            mx = bx + ux * (5.2 + conduit_len * 0.5)
            mz = bz + uz * (5.2 + conduit_len * 0.5)
            yaw = math.degrees(math.atan2(ux, uz))
            m.cube(
                f"pedestal_{idx}_conduit",
                (mx, by + 0.45, mz),
                (1.6, 0.9, conduit_len),
                "kintsugi_gold",
                "kintsugi_gold",
                "dark_slate",
                rotation=(0.0, yaw, 0.0),
                origin=(mx, by + 0.45, mz),
            )

    anchor = (bx, by + height + 1.8, bz)
    return anchor


def add_central_brazier(m: ModelBuilder, base_y: float, scale: float, tier: int):
    """Single central ash/incineration brazier centered at (0, base_y, 0).
    Open straight upward to give fire & black smoke unobstructed clearance.
    """
    # Core pedestal plinth (clickable core region)
    r_base = 8.5 * scale
    r_neck = 6.2 * scale
    r_bowl = 9.8 * scale
    h_bowl = 15.0 * scale

    m.profile_mesh(
        f"core_brazier_t{tier}",
        (0.0, base_y, 0.0),
        sides=8,
        rings=[
            (0.0, r_base),
            (3.0 * scale, r_base * 0.92),
            (5.5 * scale, r_neck),
            (9.5 * scale, r_neck * 0.95),
            (12.2 * scale, r_bowl),
            (h_bowl, r_bowl * 1.04),
            (h_bowl + 1.2, r_bowl * 0.88),
        ],
        materials=[
            "dark_slate",
            "kintsugi_stone",
            "kintsugi_stone",
            "kintsugi_gold",
            "dark_slate",
            "kintsugi_gold",
        ],
        caps=("dark_slate", None),
    )
    # Recessed cold ash bed inside the brazier (top face open to sky)
    m.profile_mesh(
        f"core_ash_bed_t{tier}",
        (0.0, base_y + h_bowl - 2.6, 0.0),
        sides=8,
        rings=[
            (0.0, r_bowl * 0.78),
            (1.6, r_bowl * 0.82),
            (2.8, r_bowl * 0.48),
        ],
        materials=["cold_ash", "cold_ash"],
        caps=(None, "cold_ash"),
    )
    # Four decorative iron/gold lugs around the brazier rim
    for i in range(4):
        ang = math.radians(45 + i * 90)
        lx = math.sin(ang) * (r_bowl * 1.02)
        lz = math.cos(ang) * (r_bowl * 1.02)
        m.cube(
            f"core_brazier_lug_{i}",
            (lx, base_y + h_bowl - 1.5, lz),
            (2.2 * scale, 4.2 * scale, 2.2 * scale),
            "weathered_iron",
            "kintsugi_gold",
            rotation=(0.0, 45 + i * 90, 0.0),
            origin=(lx, base_y + h_bowl - 1.5, lz),
        )


def add_cracked_pottery_jar(
    m: ModelBuilder,
    name: str,
    pos: tuple[float, float, float],
    scale: float = 1.0,
    tilt: tuple[float, float, float] = (0.0, 0.0, 0.0),
):
    """Purely sculptural cracked pottery urn/jar (no container function)."""
    m.profile_mesh(
        name,
        pos,
        sides=8,
        rings=[
            (0.0, 3.6 * scale),
            (2.6 * scale, 5.6 * scale),
            (6.4 * scale, 6.0 * scale),
            (9.8 * scale, 4.4 * scale),
            (11.4 * scale, 3.0 * scale),
            (12.6 * scale, 3.8 * scale),
        ],
        materials=[
            "terracotta",
            "cracked_pottery",
            "cracked_pottery",
            "terracotta",
            "kintsugi_gold",
        ],
        caps=("terracotta", "cold_ash"),
        rotation=tilt,
    )


def add_weathered_anvil_prop(
    m: ModelBuilder,
    name: str,
    pos: tuple[float, float, float],
    yaw: float = 0.0,
    scale: float = 1.0,
):
    """Purely sculptural weathered blacksmith anvil (tsukumogami relic, no GUI)."""
    px, py, pz = pos
    m.push_group(name, origin=(px, py, pz), rotation=(0.0, yaw, 0.0))
    m.cube(f"{name}_base", (px, py + 1.8 * scale, pz), (10.5 * scale, 3.6 * scale, 7.2 * scale), "weathered_iron")
    m.cube(f"{name}_waist", (px, py + 5.2 * scale, pz), (6.4 * scale, 3.6 * scale, 4.6 * scale), "weathered_iron")
    m.cube(
        f"{name}_face",
        (px - 0.6 * scale, py + 8.6 * scale, pz),
        (11.8 * scale, 3.4 * scale, 6.2 * scale),
        "weathered_iron",
        "kintsugi_stone",
    )
    # Horn tip
    m.cube(
        f"{name}_horn",
        (px + 6.8 * scale, py + 8.8 * scale, pz),
        (4.4 * scale, 2.2 * scale, 3.4 * scale),
        "weathered_iron",
        "kintsugi_gold",
        rotation=(0.0, 0.0, -8.0),
        origin=(px + 5.2 * scale, py + 8.6 * scale, pz),
    )
    m.pop_group()


def add_memorial_stele(
    m: ModelBuilder,
    name: str,
    pos: tuple[float, float, float],
    height: float,
    width: float,
    yaw: float = 0.0,
    lean_z: float = 0.0,
):
    """Weathered stone memorial stele with kintsugi fracture & chipped top."""
    px, py, pz = pos
    m.push_group(name, origin=(px, py, pz), rotation=(0.0, yaw, lean_z))
    m.profile_mesh(
        f"{name}_foot",
        (px, py, pz),
        sides=6,
        rings=[(0.0, width * 0.72), (3.6, width * 0.62)],
        materials=["dark_slate"],
        caps=("dark_slate", "weathered_stone"),
    )
    m.cube(
        f"{name}_shaft",
        (px, py + 3.2 + height * 0.45, pz),
        (width, height * 0.9, width * 0.46),
        "kintsugi_stone",
        "mossy_stone",
    )
    # Diagonal kintsugi gold collar band
    m.cube(
        f"{name}_seam",
        (px, py + height * 0.56, pz),
        (width + 0.6, 1.5, width * 0.52),
        "kintsugi_gold",
        rotation=(0.0, 0.0, 12.0),
        origin=(px, py + height * 0.56, pz),
    )
    # Beveled cap stone
    m.cube(
        f"{name}_cap",
        (px - 0.6, py + 3.2 + height * 0.94, pz),
        (width * 0.84, 3.4, width * 0.42),
        "mossy_stone",
        "weathered_stone",
        rotation=(0.0, 0.0, -9.0),
        origin=(px, py + 3.2 + height * 0.94, pz),
    )
    m.pop_group()


def add_hanging_ofuda_cluster(
    m: ModelBuilder,
    group_name: str,
    pivot: tuple[float, float, float],
    drop_len: float = 9.0,
    with_bell: bool = False,
):
    """Animated hanging paper ofuda/tanzaku + optional small bronze bell."""
    px, py, pz = pivot
    m.push_group(group_name, origin=(px, py, pz))
    # Cord
    m.cube(f"{group_name}_cord", (px, py - 1.4, pz), (0.6, 2.8, 0.6), "vermilion_seal")
    # Main paper strip
    m.cube(
        f"{group_name}_paper_a",
        (px, py - 2.6 - drop_len * 0.48, pz),
        (2.4, drop_len, 0.35),
        "ofuda_paper",
        "vermilion_seal",
        "ofuda_paper",
    )
    # Secondary staggered paper slip
    m.cube(
        f"{group_name}_paper_b",
        (px + 1.1, py - 2.4 - drop_len * 0.36, pz + 0.5),
        (1.6, drop_len * 0.68, 0.3),
        "ofuda_paper",
        rotation=(0.0, 24.0, -6.0),
        origin=(px, py - 2.4, pz),
    )
    if with_bell:
        m.profile_mesh(
            f"{group_name}_bell",
            (px, py - 3.6 - drop_len, pz),
            sides=8,
            rings=[(0.0, 1.9), (1.4, 1.6), (2.6, 1.1)],
            materials=["kintsugi_gold", "kintsugi_gold"],
            caps=("dark_slate", "kintsugi_gold"),
        )
    m.pop_group()


def add_gabled_roof(
    m: ModelBuilder,
    name: str,
    center_xz: tuple[float, float],
    width: float,
    half_depth: float,
    base_y: float,
    ridge_h: float,
    eave_thick: float = 1.8,
    ridge_mat: str = "kintsugi_gold",
):
    """True double-sloped Japanese gabled roof (kirizuma) with front (+Z) and back (-Z) tile slopes,
    dark timber fascia, ridge beam, and subtle upturned gold end-finials (onigawara).
    """
    cx, cz = center_xz
    # Front slope (+Z): high at ridge (cz), slopes down toward +Z (cz + half_depth)
    m.sloped_ramp_mesh(
        f"{name}_front",
        (cx, base_y, cz + half_depth * 0.5),
        width=width,
        length=half_depth,
        h_low=eave_thick,
        h_high=ridge_h,
        direction="+Z",
        top_mat="roof_tile",
        side_mat="aged_cedar",
    )
    # Back slope (-Z): high at ridge (cz), slopes down toward -Z (cz - half_depth)
    m.sloped_ramp_mesh(
        f"{name}_back",
        (cx, base_y, cz - half_depth * 0.5),
        width=width,
        length=half_depth,
        h_low=eave_thick,
        h_high=ridge_h,
        direction="-Z",
        top_mat="roof_tile",
        side_mat="aged_cedar",
    )
    # Ridge beam & gold cresting
    m.cube(
        f"{name}_ridge",
        (cx, base_y + ridge_h + 1.1, cz),
        (width + 3.0, 2.4, 3.2),
        "roof_tile",
        ridge_mat,
        "charred_wood",
    )
    # Subtle upturned end-finials (onigawara)
    for sign, tag in [(-1.0, "L"), (1.0, "R")]:
        fx = cx + sign * (width * 0.5 + 1.6)
        m.cube(
            f"{name}_finial_{tag}",
            (fx, base_y + ridge_h + 2.4, cz),
            (2.8, 4.2, 3.6),
            ridge_mat,
            "roof_tile",
            rotation=(0.0, 0.0, -sign * 14.0),
            origin=(fx, base_y + ridge_h + 1.2, cz),
        )


def add_stone_lantern_post(
    m: ModelBuilder,
    name: str,
    pos: tuple[float, float, float],
    height: float,
    hook_dir_xz: tuple[float, float],
    anim_group_name: str,
):
    """Weathered stone lantern pillar with an animated hanging empty iron lantern frame."""
    px, py, pz = pos
    m.profile_mesh(
        f"{name}_pillar",
        (px, py, pz),
        sides=6,
        rings=[
            (0.0, 4.6),
            (3.2, 4.2),
            (5.0, 2.8),
            (height - 4.0, 2.5),
            (height, 3.8),
            (height + 2.2, 1.6),
        ],
        materials=["dark_slate", "weathered_stone", "kintsugi_stone", "roof_tile", "mossy_stone"],
        caps=("dark_slate", "mossy_stone"),
    )
    ux, uz = hook_dir_xz
    norm = max(1e-4, math.hypot(ux, uz))
    ux, uz = ux / norm, uz / norm
    arm_end = (px + ux * 9.0, py + height - 3.0, pz + uz * 9.0)
    m.bezier_tube_mesh(
        f"{name}_arm",
        (px + ux * 2.0, py + height - 6.0, pz + uz * 2.0),
        (px + ux * 5.8, py + height - 1.2, pz + uz * 5.8),
        arm_end,
        radius_start=1.1,
        radius_mid=0.9,
        radius_end=0.7,
        segments=5,
        sides=6,
        mat="charred_wood",
        cap_ends=True,
    )
    # Animated empty iron lantern cage (no permanent fire in idle!)
    ax, ay, az = arm_end
    m.push_group(anim_group_name, origin=(ax, ay, az))
    m.cube(f"{anim_group_name}_chain", (ax, ay - 2.0, az), (0.6, 4.0, 0.6), "weathered_iron")
    m.profile_mesh(
        f"{anim_group_name}_cap",
        (ax, ay - 5.2, az),
        sides=6,
        rings=[(0.0, 3.6), (1.8, 1.2)],
        materials=["weathered_iron"],
        caps=("dark_slate", "kintsugi_gold"),
    )
    for i in range(4):
        ang = math.radians(45 + i * 90)
        m.cube(
            f"{anim_group_name}_bar_{i}",
            (ax + math.sin(ang) * 2.4, ay - 7.8, az + math.cos(ang) * 2.4),
            (0.6, 5.2, 0.6),
            "weathered_iron",
        )
    m.profile_mesh(
        f"{anim_group_name}_pan",
        (ax, ay - 11.0, az),
        sides=6,
        rings=[(0.0, 2.8), (1.0, 3.2)],
        materials=["weathered_iron"],
        caps=("weathered_iron", "cold_ash"),
    )
    # Hanging paper slip beneath lantern
    m.cube(f"{anim_group_name}_tag", (ax, ay - 14.4, az), (1.6, 5.8, 0.3), "ofuda_paper")
    m.pop_group()


# ---------------------------------------------------------------------------
# 3. Tier 0 Builder: 残器小冢 (4 pedestals, ~4.8 x 4.8 blocks)
# ---------------------------------------------------------------------------
def build_tier_0():
    m = ModelBuilder(f"{PREFIX}_tier_0", NS, UV_MAP)
    slots: list[tuple[float, float, float]] = []
    tracks: dict[str, list[dict]] = {}
    anim_len = 6.0

    # --- Static Body ---
    m.push_group("static_body")

    # Chamfered octagonal low mound plinth (~4.6 x 4.6 blocks = 74 units diameter)
    m.profile_mesh(
        "mound_plinth_t0",
        (0.0, 0.0, 0.0),
        sides=8,
        rings=[
            (0.0, 36.0),
            (3.2, 35.0),
            (5.2, 32.0),
            (6.0, 31.2),
        ],
        materials=["dark_slate", "kintsugi_stone", "weathered_stone"],
        caps=("dark_slate", "weathered_stone"),
    )
    # Inner hearth stone ring
    m.profile_mesh(
        "inner_hearth_pad_t0",
        (0.0, 6.0, 0.0),
        sides=8,
        rings=[(0.0, 15.0), (1.6, 13.8)],
        materials=["kintsugi_stone"],
        caps=(None, "dark_slate"),
    )
    # Front (+Z) walkable stone ramp/steps
    m.sloped_ramp_mesh(
        "front_ramp_t0",
        (0.0, 0.0, 36.5),
        width=20.0,
        length=10.0,
        h_low=1.0,
        h_high=6.0,
        direction="+Z",
        top_mat="weathered_stone",
        side_mat="dark_slate",
    )

    # Single central incineration brazier (open top for flame & black smoke)
    add_central_brazier(m, base_y=7.6, scale=0.88, tier=0)

    # Asymmetric tsukumogami relics (purely sculptural, no container function)
    # Back-left weathered memorial stele
    add_memorial_stele(m, "relic_stele_t0", (-11.0, 6.0, -25.0), height=30.0, width=9.0, yaw=12.0, lean_z=4.5)
    # Bent charred wood pole rising behind stele to hang animated ofuda
    m.bezier_tube_mesh(
        "ofuda_pole_t0",
        (-22.0, 6.0, -18.0),
        (-23.5, 29.0, -20.5),
        (-6.0, 39.0, -20.0),
        radius_start=1.8,
        radius_mid=1.4,
        radius_end=1.0,
        segments=7,
        sides=6,
        mat="charred_wood",
        cap_ends=True,
    )
    # Back-right tilted cracked pottery jar & buried disc relief
    add_cracked_pottery_jar(m, "relic_jar_main_t0", (17.5, 5.8, -22.0), scale=1.05, tilt=(18.0, -25.0, -22.0))
    add_cracked_pottery_jar(m, "relic_jar_small_t0", (25.0, 4.5, -13.0), scale=0.68, tilt=(56.0, 40.0, 18.0))
    # Half-buried decorative vinyl disc slab on left mound rim
    m.profile_mesh(
        "relic_buried_disc_t0",
        (-25.5, 6.8, 12.0),
        sides=10,
        rings=[(-0.6, 5.2), (0.6, 5.2)],
        materials=["vinyl_disc"],
        caps=("vinyl_disc", "vinyl_disc"),
        rotation=(64.0, 32.0, 12.0),
    )

    # 4 Pedestals (strictly 4 for T0), slightly organic asymmetric heights
    ped_specs = [
        (-20.0, 6.0,  16.0, 11.5, "stone"),   # slot_0: front-left
        ( 20.0, 6.0,  16.0, 12.5, "stone"),   # slot_1: front-right
        (-22.0, 6.0, -10.0, 13.0, "wood"),    # slot_2: back-left
        ( 22.0, 6.0, -10.0, 12.0, "wood"),    # slot_3: back-right
    ]
    for i, (px, py, pz, ph, stype) in enumerate(ped_specs):
        anchor = add_pedestal_stand(m, i, (px, py, pz), ph, style=stype, core_dir_xz=(-px, -pz))
        slots.append(anchor)

    m.pop_group()  # static_body

    # --- Animated Decor (strictly non-working idle) ---
    m.push_group("anim_decor")
    add_hanging_ofuda_cluster(m, "anim_ofuda_t0_a", (-14.0, 36.2, -20.2), drop_len=9.5, with_bell=True)
    tracks["anim_ofuda_t0_a"] = make_sway_track(NS, "t0_ofuda_a", anim_len, amp_x=5.0, amp_z=3.8, phase_flip=False)

    add_hanging_ofuda_cluster(m, "anim_ofuda_t0_b", (-6.2, 38.6, -20.0), drop_len=8.2, with_bell=False)
    tracks["anim_ofuda_t0_b"] = make_sway_track(NS, "t0_ofuda_b", anim_len, amp_x=6.2, amp_z=4.2, phase_flip=True)

    # Small paper charm tied near the cracked jar
    add_hanging_ofuda_cluster(m, "anim_jar_tag_t0", (14.5, 19.5, -21.5), drop_len=5.8, with_bell=False)
    tracks["anim_jar_tag_t0"] = make_sway_track(NS, "t0_jar_tag", anim_len, amp_x=4.0, amp_z=5.0, phase_flip=False)
    m.pop_group()

    # --- Offering Slot Anchors & Preview Items ---
    m.push_group("offering_slots")
    for i, anchor in enumerate(slots):
        gname = f"slot_{i}"
        m.push_group(gname, origin=anchor)
        add_preview_fuel(m, i, anchor)
        m.pop_group()
        tracks[gname] = make_slot_idle_track(NS, f"t0_slot_{i}", anim_len, bob=1.1, phase_idx=i)
    m.pop_group()

    return m, slots, [{"name": "idle", "length": anim_len, "tracks": tracks}]


# ---------------------------------------------------------------------------
# 4. Tier 1 Builder: 器灵供养坛 (8 pedestals, ~7.8 x 7.8 blocks)
# ---------------------------------------------------------------------------
def build_tier_1():
    m = ModelBuilder(f"{PREFIX}_tier_1", NS, UV_MAP)
    slots: list[tuple[float, float, float]] = []
    tracks: dict[str, list[dict]] = {}
    anim_len = 6.0

    # --- Static Body ---
    m.push_group("static_body")

    # Lower broad chamfered stone terrace (~7.6 x 7.6 blocks = 122 units diameter)
    m.profile_mesh(
        "mound_lower_terrace_t1",
        (0.0, 0.0, 0.0),
        sides=8,
        rings=[
            (0.0, 59.0),
            (4.5, 57.5),
            (7.5, 53.5),
            (8.0, 52.5),
        ],
        materials=["dark_slate", "kintsugi_stone", "weathered_stone"],
        caps=("dark_slate", "weathered_stone"),
    )
    # Upper inner dais (+6 units above lower terrace -> Y = 14)
    m.profile_mesh(
        "mound_inner_dais_t1",
        (0.0, 8.0, 0.0),
        sides=8,
        rings=[
            (0.0, 32.0),
            (3.2, 30.8),
            (5.5, 28.5),
            (6.0, 27.8),
        ],
        materials=["dark_slate", "kintsugi_gold", "kintsugi_stone"],
        caps=(None, "dark_slate"),
    )

    # Walkable ramps: Front (+Z) main entry + inner step + East/West side approaches
    m.sloped_ramp_mesh("front_outer_ramp_t1", (0.0, 0.0, 57.0), 26.0, 13.0, 1.0, 8.0, "+Z", "weathered_stone", "dark_slate")
    m.sloped_ramp_mesh("front_inner_ramp_t1", (0.0, 8.0, 33.5), 18.0, 11.0, 0.5, 6.0, "+Z", "kintsugi_stone", "dark_slate")
    m.sloped_ramp_mesh("east_ramp_t1", (56.5, 0.0, 0.0), 16.0, 11.0, 1.0, 8.0, "+X", "weathered_stone", "dark_slate")
    m.sloped_ramp_mesh("west_ramp_t1", (-56.5, 0.0, 0.0), 16.0, 11.0, 1.0, 8.0, "-X", "weathered_stone", "dark_slate")

    # Single central incineration brazier on inner dais (open sky above!)
    add_central_brazier(m, base_y=14.0, scale=1.08, tier=1)

    # Back semi-open memorial timber frame / single-eave pavilion screen (ONLY on -Z arc, never over core flue)
    # Two stout charred wood pillars at back-left and back-right
    for side, px, ph in [("L", -30.0, 58.0), ("R", 30.0, 54.0)]:
        m.profile_mesh(
            f"pavilion_pillar_{side}_t1",
            (px, 8.0, -34.0),
            sides=8,
            rings=[(0.0, 4.4), (4.0, 3.6), (ph - 4.0, 3.1), (ph, 3.8)],
            materials=["dark_slate", "charred_wood", "kintsugi_gold"],
            caps=("dark_slate", "charred_wood"),
        )
    # Crossbeam & curved upper ridge beam
    m.cube("pavilion_tie_beam_t1", (0.0, 52.0, -34.0), (68.0, 4.2, 4.4), "charred_wood", "aged_cedar")
    m.bezier_tube_mesh(
        "pavilion_shimenawa_t1",
        (-28.0, 50.5, -31.0),
        (0.0, 44.5, -29.5),
        (28.0, 50.5, -31.0),
        radius_start=1.3,
        radius_mid=2.5,
        radius_end=1.3,
        segments=10,
        sides=6,
        mat="shimenawa_rope",
        accent_mat="vermilion_seal",
        cap_ends=True,
    )
    # Sloped double-eave gabled roof overhanging ONLY back (-Z <= -20), keeping center Z=0 completely open
    add_gabled_roof(
        m,
        "pavilion_roof_t1",
        center_xz=(0.0, -34.0),
        width=78.0,
        half_depth=13.5,
        base_y=60.0,
        ridge_h=11.5,
        eave_thick=1.8,
        ridge_mat="kintsugi_gold",
    )

    # Sculptural relics (no container function)
    # Weathered blacksmith anvil on front-left outer corner
    add_weathered_anvil_prop(m, "relic_anvil_t1", (-36.0, 8.0, 35.0), yaw=28.0, scale=1.05)
    # Stacked cracked pottery jars on back-right
    add_cracked_pottery_jar(m, "relic_jar_big_t1", (38.0, 8.0, -28.0), scale=1.25, tilt=(10.0, -20.0, -14.0))
    add_cracked_pottery_jar(m, "relic_jar_mid_t1", (46.0, 8.0, -14.0), scale=0.82, tilt=(64.0, 35.0, 10.0))
    add_cracked_pottery_jar(m, "relic_jar_left_t1", (-44.0, 8.0, -24.0), scale=0.95, tilt=(-14.0, 15.0, 24.0))
    # Memorial stele behind central axis
    add_memorial_stele(m, "relic_stele_center_t1", (-4.0, 8.0, -37.0), height=36.0, width=11.0, yaw=-6.0, lean_z=2.5)
    # Giant half-buried vinyl disc stone carving on front-right corner
    m.profile_mesh(
        "relic_disc_relief_t1",
        (36.0, 11.0, 34.0),
        sides=12,
        rings=[(-0.9, 7.6), (0.9, 7.6)],
        materials=["vinyl_disc"],
        caps=("vinyl_disc", "vinyl_disc"),
        rotation=(58.0, -38.0, 15.0),
    )

    # 8 Pedestals (strictly 8 for T1): 4 inner dais + 4 outer staggered terrace
    ped_specs = [
        # Inner ring on dais (Y = 14.0)
        (-19.0, 14.0,  15.0, 12.0, "stone"),  # slot_0
        ( 19.0, 14.0,  15.0, 12.0, "stone"),  # slot_1
        (-20.0, 14.0, -15.0, 12.5, "stone"),  # slot_2
        ( 20.0, 14.0, -15.0, 12.5, "stone"),  # slot_3
        # Outer ring on lower terrace (Y = 8.0), staggered Z for clear sightlines & walkways
        (-42.0,  8.0,  24.0, 15.0, "wood"),   # slot_4
        ( 42.0,  8.0,  24.0, 15.0, "wood"),   # slot_5
        (-43.0,  8.0, -24.0, 15.5, "wood"),   # slot_6
        ( 43.0,  8.0, -24.0, 15.5, "wood"),   # slot_7
    ]
    for i, (px, py, pz, ph, stype) in enumerate(ped_specs):
        anchor = add_pedestal_stand(m, i, (px, py, pz), ph, style=stype, core_dir_xz=(-px, -pz))
        slots.append(anchor)

    m.pop_group()  # static_body

    # --- Animated Decor ---
    m.push_group("anim_decor")
    hang_pts = [
        ("anim_ofuda_t1_0", (-21.0, 48.2, -30.5), 11.0, True,  False),
        ("anim_ofuda_t1_1", ( -7.0, 45.2, -29.8),  9.5, False, True),
        ("anim_ofuda_t1_2", (  7.0, 45.2, -29.8),  9.5, False, False),
        ("anim_ofuda_t1_3", ( 21.0, 48.2, -30.5), 11.0, True,  True),
    ]
    for gname, pt, dlen, bell, flip in hang_pts:
        add_hanging_ofuda_cluster(m, gname, pt, drop_len=dlen, with_bell=bell)
        tracks[gname] = make_sway_track(NS, gname, anim_len, amp_x=5.2, amp_z=3.6, phase_flip=flip)
    m.pop_group()

    # --- Offering Slots ---
    m.push_group("offering_slots")
    for i, anchor in enumerate(slots):
        gname = f"slot_{i}"
        m.push_group(gname, origin=anchor)
        add_preview_fuel(m, i, anchor)
        m.pop_group()
        tracks[gname] = make_slot_idle_track(NS, f"t1_slot_{i}", anim_len, bob=1.2, phase_idx=i)
    m.pop_group()

    return m, slots, [{"name": "idle", "length": anim_len, "tracks": tracks}]


# ---------------------------------------------------------------------------
# 5. Tier 2 Builder: 百器金缮大冢 (12 pedestals, ~11.2 x 11.2 blocks)
# ---------------------------------------------------------------------------
def build_tier_2():
    m = ModelBuilder(f"{PREFIX}_tier_2", NS, UV_MAP)
    slots: list[tuple[float, float, float]] = []
    tracks: dict[str, list[dict]] = {}
    anim_len = 8.0

    # --- Static Body ---
    m.push_group("static_body")

    # 3-Tiered Grand Chamfered Stone Mound (~11.0 x 11.0 blocks = 176 units diameter)
    # Tier A: Outer foundation (Y = 0..8)
    m.profile_mesh(
        "mound_outer_base_t2",
        (0.0, 0.0, 0.0),
        sides=12,
        rings=[
            (0.0, 86.0),
            (5.0, 84.0),
            (7.5, 80.5),
            (8.0, 79.5),
        ],
        materials=["dark_slate", "kintsugi_stone", "weathered_stone"],
        caps=("dark_slate", "weathered_stone"),
    )
    # Tier B: Middle gallery terrace (Y = 8..16)
    m.profile_mesh(
        "mound_mid_gallery_t2",
        (0.0, 8.0, 0.0),
        sides=12,
        rings=[
            (0.0, 68.0),
            (4.5, 66.5),
            (7.5, 63.5),
            (8.0, 62.5),
        ],
        materials=["kintsugi_stone", "kintsugi_gold", "weathered_stone"],
        caps=(None, "weathered_stone"),
    )
    # Tier C: Inner sanctum dais (Y = 16..24)
    m.profile_mesh(
        "mound_inner_sanctum_t2",
        (0.0, 16.0, 0.0),
        sides=8,
        rings=[
            (0.0, 36.0),
            (4.0, 34.5),
            (7.2, 32.0),
            (8.0, 31.2),
        ],
        materials=["dark_slate", "kintsugi_gold", "kintsugi_stone"],
        caps=(None, "dark_slate"),
    )

    # Walkable ramps connecting ground -> outer -> mid -> inner sanctum
    m.sloped_ramp_mesh("front_ramp_outer_t2", (0.0, 0.0, 83.0), 32.0, 15.0, 1.0, 8.0, "+Z", "weathered_stone", "dark_slate")
    m.sloped_ramp_mesh("front_ramp_mid_t2",   (0.0, 8.0, 65.5), 26.0, 13.0, 0.5, 8.0, "+Z", "kintsugi_stone",  "dark_slate")
    m.sloped_ramp_mesh("front_ramp_inner_t2", (0.0, 16.0, 37.0), 20.0, 13.0, 0.5, 8.0, "+Z", "kintsugi_stone", "dark_slate")
    # East & West side stairs to middle gallery
    m.sloped_ramp_mesh("east_ramp_outer_t2", (82.0, 0.0, 0.0), 20.0, 13.0, 1.0, 8.0, "+X", "weathered_stone", "dark_slate")
    m.sloped_ramp_mesh("east_ramp_mid_t2",   (65.5, 8.0, 0.0), 18.0, 12.0, 0.5, 8.0, "+X", "kintsugi_stone",  "dark_slate")
    m.sloped_ramp_mesh("west_ramp_outer_t2", (-82.0, 0.0, 0.0), 20.0, 13.0, 1.0, 8.0, "-X", "weathered_stone", "dark_slate")
    m.sloped_ramp_mesh("west_ramp_mid_t2",   (-65.5, 8.0, 0.0), 18.0, 12.0, 0.5, 8.0, "-X", "kintsugi_stone",  "dark_slate")

    # Single grand central incineration brazier on inner sanctum (Y = 24, open sky flue!)
    add_central_brazier(m, base_y=24.0, scale=1.32, tier=2)
    # 4 low gold-inlaid hearth corner buttresses around the brazier
    for i in range(4):
        ang = math.radians(i * 90)
        bx, bz = math.sin(ang) * 16.0, math.cos(ang) * 16.0
        m.cube(
            f"brazier_buttress_{i}_t2",
            (bx, 28.0, bz),
            (3.6, 8.0, 3.6),
            "kintsugi_stone",
            "kintsugi_gold",
            rotation=(0.0, i * 90, 0.0),
            origin=(bx, 28.0, bz),
        )

    # Grand asymmetric semi-circular back memorial gallery & double-eave sanctuary (-Z arc ONLY!)
    # Keeps center X=0, Z=0 completely open to the sky for black smoke & fire column
    pillar_specs = [
        ("BL_outer", -56.0, -34.0, 62.0),
        ("BL_inner", -28.0, -54.0, 82.0),
        ("BR_inner",  28.0, -54.0, 76.0),
        ("BR_outer",  56.0, -34.0, 58.0),
    ]
    for pname, px, pz, ph in pillar_specs:
        m.profile_mesh(
            f"sanctuary_pillar_{pname}_t2",
            (px, 16.0, pz),
            sides=8,
            rings=[(0.0, 5.2), (4.5, 4.2), (ph - 5.0, 3.5), (ph, 4.4)],
            materials=["dark_slate", "charred_wood", "kintsugi_gold"],
            caps=("dark_slate", "charred_wood"),
        )

    # Curved beams linking the back sanctuary pillars
    m.bezier_tube_mesh(
        "sanctuary_beam_left_t2",
        (-56.0, 68.0, -34.0),
        (-44.0, 75.0, -48.0),
        (-28.0, 82.0, -54.0),
        2.2, 2.4, 2.2, segments=6, sides=6, mat="charred_wood", accent_mat="kintsugi_gold", cap_ends=True,
    )
    m.bezier_tube_mesh(
        "sanctuary_beam_center_t2",
        (-28.0, 84.0, -54.0),
        (0.0, 89.0, -58.0),
        (28.0, 80.0, -54.0),
        2.5, 2.8, 2.5, segments=8, sides=6, mat="charred_wood", accent_mat="kintsugi_gold", cap_ends=True,
    )
    m.bezier_tube_mesh(
        "sanctuary_beam_right_t2",
        (28.0, 78.0, -54.0),
        (44.0, 71.0, -48.0),
        (56.0, 64.0, -34.0),
        2.2, 2.4, 2.2, segments=6, sides=6, mat="charred_wood", accent_mat="kintsugi_gold", cap_ends=True,
    )

    # Double-eave asymmetric gabled roofs on the back arc (Z <= -36, clear of core flue!)
    add_gabled_roof(
        m,
        "sanctuary_roof_center_lower_t2",
        center_xz=(0.0, -54.0),
        width=74.0,
        half_depth=15.0,
        base_y=86.0,
        ridge_h=12.0,
        eave_thick=2.0,
        ridge_mat="aged_cedar",
    )
    add_gabled_roof(
        m,
        "sanctuary_roof_center_upper_t2",
        center_xz=(-3.0, -55.0),
        width=52.0,
        half_depth=11.0,
        base_y=99.0,
        ridge_h=11.0,
        eave_thick=1.8,
        ridge_mat="kintsugi_gold",
    )

    # Flanking wing gabled eaves (asymmetric heights for ancient shrine silhouette)
    add_gabled_roof(
        m,
        "sanctuary_roof_wing_L_t2",
        center_xz=(-48.0, -39.0),
        width=36.0,
        half_depth=11.5,
        base_y=74.0,
        ridge_h=9.5,
        eave_thick=1.8,
        ridge_mat="kintsugi_gold",
    )
    add_gabled_roof(
        m,
        "sanctuary_roof_wing_R_t2",
        center_xz=(48.0, -39.0),
        width=36.0,
        half_depth=11.5,
        base_y=70.0,
        ridge_h=9.5,
        eave_thick=1.8,
        ridge_mat="kintsugi_gold",
    )

    # Grand shimenawa rope across the central sanctuary span
    m.bezier_tube_mesh(
        "sanctuary_shimenawa_t2",
        (-28.0, 76.0, -50.0),
        (0.0, 67.0, -48.0),
        (28.0, 74.0, -50.0),
        1.6, 3.2, 1.6, segments=10, sides=6, mat="shimenawa_rope", accent_mat="vermilion_seal", cap_ends=True,
    )

    # Two cantilevered curved timber beams reaching forward along the flue perimeter (never blocking center)
    m.bezier_tube_mesh(
        "cantilever_beam_L_t2",
        (-28.0, 82.0, -52.0),
        (-30.0, 88.0, -34.0),
        (-26.0, 84.0, -18.0),
        1.8, 1.5, 1.1, segments=6, sides=6, mat="charred_wood", cap_ends=True,
    )
    m.bezier_tube_mesh(
        "cantilever_beam_R_t2",
        (28.0, 78.0, -52.0),
        (30.0, 84.0, -34.0),
        (26.0, 80.0, -18.0),
        1.8, 1.5, 1.1, segments=6, sides=6, mat="charred_wood", cap_ends=True,
    )

    # Sculptural tsukumogami relics around the grand mound (purely decorative)
    add_memorial_stele(m, "relic_stele_main_t2", (0.0, 16.0, -58.0), height=46.0, width=14.0, yaw=0.0, lean_z=1.5)
    add_memorial_stele(m, "relic_stele_west_t2", (-66.0, 8.0, -24.0), height=32.0, width=10.0, yaw=36.0, lean_z=-5.0)
    add_weathered_anvil_prop(m, "relic_anvil_t2", (-48.0, 16.0, 42.0), yaw=34.0, scale=1.22)

    # Pottery mound clusters on outer ledges
    add_cracked_pottery_jar(m, "relic_jar_e1_t2", (54.0, 16.0, -28.0), scale=1.4, tilt=(8.0, -15.0, -10.0))
    add_cracked_pottery_jar(m, "relic_jar_e2_t2", (63.0, 8.0, -16.0), scale=1.05, tilt=(58.0, 28.0, 12.0))
    add_cracked_pottery_jar(m, "relic_jar_e3_t2", (48.0, 16.0, 42.0), scale=1.18, tilt=(-16.0, 40.0, 22.0))
    add_cracked_pottery_jar(m, "relic_jar_w1_t2", (-60.0, 8.0, 28.0), scale=1.15, tilt=(22.0, -35.0, -18.0))
    add_cracked_pottery_jar(m, "relic_jar_w2_t2", (-52.0, 16.0, -32.0), scale=1.0, tilt=(62.0, -20.0, 8.0))

    # Giant buried vinyl disc reliefs at front flanks
    m.profile_mesh(
        "relic_disc_front_R_t2",
        (58.0, 12.0, 44.0),
        sides=12,
        rings=[(-1.1, 9.5), (1.1, 9.5)],
        materials=["vinyl_disc"],
        caps=("vinyl_disc", "vinyl_disc"),
        rotation=(62.0, -42.0, 14.0),
    )
    m.profile_mesh(
        "relic_disc_back_L_t2",
        (-40.0, 20.0, -56.0),
        sides=12,
        rings=[(-1.0, 8.2), (1.0, 8.2)],
        materials=["vinyl_disc"],
        caps=("vinyl_disc", "vinyl_disc"),
        rotation=(74.0, 18.0, -10.0),
    )

    # 12 Pedestals (strictly 12 for T2):
    #   4 inner sanctum (Y=24) + 8 middle gallery arc (Y=16), all reachable via ramps
    ped_specs = [
        # Inner sanctum ring (4 pedestals, Y=24)
        (-21.0, 24.0,  18.0, 12.5, "stone"),  # slot_0
        ( 21.0, 24.0,  18.0, 12.5, "stone"),  # slot_1
        (-21.0, 24.0, -18.0, 13.0, "stone"),  # slot_2
        ( 21.0, 24.0, -18.0, 13.0, "stone"),  # slot_3
        # Middle gallery ring (8 pedestals, Y=16, leaving +Z & +-X stairs clear & staggered Z)
        (-30.0, 16.0,  50.0, 14.5, "wood"),   # slot_4  (front-left gallery)
        ( 30.0, 16.0,  50.0, 14.5, "wood"),   # slot_5  (front-right gallery)
        (-54.0, 16.0,  28.0, 15.0, "wood"),   # slot_6  (west-front gallery)
        ( 54.0, 16.0,  28.0, 15.0, "wood"),   # slot_7  (east-front gallery)
        (-54.0, 16.0, -28.0, 15.0, "wood"),   # slot_8  (west-back gallery)
        ( 54.0, 16.0, -28.0, 15.0, "wood"),   # slot_9  (east-back gallery)
        (-29.0, 16.0, -48.0, 15.5, "stone"),  # slot_10 (back-left sanctuary)
        ( 29.0, 16.0, -48.0, 15.5, "stone"),  # slot_11 (back-right sanctuary)
    ]
    for i, (px, py, pz, ph, stype) in enumerate(ped_specs):
        anchor = add_pedestal_stand(m, i, (px, py, pz), ph, style=stype, core_dir_xz=(-px, -pz))
        slots.append(anchor)

    m.pop_group()  # static_body

    # --- Animated Decor (paper tags, bells, empty lantern cages; no permanent fire/smoke) ---
    m.push_group("anim_decor")
    # Two front flanking stone lantern pillars with swaying empty lantern cages
    add_stone_lantern_post(m, "front_lantern_L_t2", (-45.0, 8.0, 58.0), height=44.0, hook_dir_xz=(0.8, -0.5), anim_group_name="anim_lantern_L_t2")
    tracks["anim_lantern_L_t2"] = make_sway_track(NS, "t2_lan_L", anim_len, amp_x=4.0, amp_z=3.0, phase_flip=False)

    add_stone_lantern_post(m, "front_lantern_R_t2", (45.0, 8.0, 58.0), height=44.0, hook_dir_xz=(-0.8, -0.5), anim_group_name="anim_lantern_R_t2")
    tracks["anim_lantern_R_t2"] = make_sway_track(NS, "t2_lan_R", anim_len, amp_x=4.0, amp_z=3.0, phase_flip=True)

    # 6 Hanging ofuda / bronze bell clusters under back sanctuary & cantilevers
    hang_pts = [
        ("anim_ofuda_t2_0", (-44.0, 67.0, -41.0), 12.0, True,  False),
        ("anim_ofuda_t2_1", (-16.0, 69.5, -48.5), 11.5, False, True),
        ("anim_ofuda_t2_2", (  0.0, 67.0, -48.0), 13.5, True,  False),
        ("anim_ofuda_t2_3", ( 16.0, 69.0, -48.5), 11.5, False, True),
        ("anim_ofuda_t2_4", ( 44.0, 63.5, -41.0), 12.0, True,  True),
        ("anim_ofuda_t2_5", (-26.0, 83.2, -18.0), 13.0, True,  False),
        ("anim_ofuda_t2_6", ( 26.0, 79.2, -18.0), 13.0, True,  True),
    ]
    for gname, pt, dlen, bell, flip in hang_pts:
        add_hanging_ofuda_cluster(m, gname, pt, drop_len=dlen, with_bell=bell)
        tracks[gname] = make_sway_track(NS, gname, anim_len, amp_x=5.0, amp_z=3.8, phase_flip=flip)
    m.pop_group()

    # --- Offering Slots ---
    m.push_group("offering_slots")
    for i, anchor in enumerate(slots):
        gname = f"slot_{i}"
        m.push_group(gname, origin=anchor)
        add_preview_fuel(m, i, anchor)
        m.pop_group()
        tracks[gname] = make_slot_idle_track(NS, f"t2_slot_{i}", anim_len, bob=1.3, phase_idx=i)
    m.pop_group()

    return m, slots, [{"name": "idle", "length": anim_len, "tracks": tracks}]


# ---------------------------------------------------------------------------
# 6. Main Entry: Generate BBModels, Atlas, Previews, Slot Map, Stats (no recipes)
# ---------------------------------------------------------------------------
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
        "Tsukumogami Mound T0 (4 Slots)",
        "Tsukumogami Mound T1 (8 Slots)",
        "Tsukumogami Mound T2 (12 Slots)",
    ]
    tier_lineup_titles = [
        "T0: Relic Mound (4)",
        "T1: Spirit Dais (8)",
        "T2: Kintsugi Grand Mound (12)",
    ]
    slot_labels = [
        ["FL", "FR", "BL", "BR"],
        ["In-FL", "In-FR", "In-BL", "In-BR", "Out-FL", "Out-FR", "Out-BL", "Out-BR"],
        [
            "In-FL", "In-FR", "In-BL", "In-BR",
            "Gal-FL", "Gal-FR", "Gal-WF", "Gal-EF",
            "Gal-WB", "Gal-EB", "Gal-BL", "Gal-BR",
        ],
    ]
    bg_rgb = (24, 22, 26)

    docs = []
    all_stats = {}
    for tier, (fn, title) in enumerate(zip(tier_builders, tier_short_titles)):
        b, slots, anims = fn()
        doc = make_bbmodel_doc(b, atlas_filename, atlas_b64, anims)
        bb_path = OUT_DIR / f"{PREFIX}_tier_{tier}.bbmodel"
        bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

        st = compute_stats(doc, slots)
        all_stats[f"tier_{tier}"] = st
        render_5in1_sheet(doc, atlas_np, st, title, OUT_DIR / f"preview_tier_{tier}.png", bg_rgb=bg_rgb)
        docs.append(doc)
        print(
            f"[{PREFIX}] Tier {tier}: {st['static_size_blocks']} blocks | clearance {st['clearance_blocks']} | "
            f"pedestals={st['pedestal_count']} | quads={st['total_quads']} "
            f"(static {st['static_quads']} / anim {st['dynamic_quads']})"
        )

    render_slot_map(
        "Tsukumogami-no-Tsuka (gensokyou:tsukumogami_no_tsuka) | Slot IDs & Reachable Layout (T0:4 / T1:8 / T2:12)",
        tier_lineup_titles,
        slot_labels,
        all_stats,
        OUT_DIR / "slot_map.png",
        core_color=(188, 128, 56),
        slot_color=(212, 168, 72),
    )
    build_lineup_and_preview(
        NS,
        PREFIX,
        atlas_filename,
        docs,
        tier_lineup_titles,
        "Tsukumogami-no-Tsuka | 1:1 Scale Lineup (T0 -> T1 -> T2)",
        atlas_np,
        atlas_b64,
        OUT_DIR,
        bg_rgb=bg_rgb,
    )
    (OUT_DIR / "stats.json").write_text(json.dumps(all_stats, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"[{PREFIX}] Done! Assets generated in {OUT_DIR}")


if __name__ == "__main__":
    main()
