"""Build Blockbench (.bbmodel) source assets, shared 256x256 pixel atlas,
slot map, 5-in-1 inspection sheets, 1:1 tier lineup, and stats.json for:

  Nichirin Circle (日轮天台) — gensokyou:nichirin_circle
  Tiers: T0 (0 pedestals) / T1 (4 pedestals)
  Coordinate system: 16 units = 1 block, anchor (0, 0, 0) at bottom center of core block, +Z front.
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

DESIGN_DIR = Path(__file__).resolve().parent.parent
if str(DESIGN_DIR) not in sys.path:
    sys.path.insert(0, str(DESIGN_DIR))

from _bbmodel_kit import (
    TEX_SIZE,
    ModelBuilder,
    add_preview_tool,
    clamp_rgb,
    compute_stats,
    extract_scene_faces,
    hash2,
    kf,
    make_bbmodel_doc,
    make_float_spin_track,
    make_slot_idle_track,
    make_uid,
    render_5in1_sheet,
    render_view,
)
from _mesh_winding import outward_mesh

OUT_DIR = Path(__file__).resolve().parent
NS = "nichirin_circle"
ATLAS_NAME = "nichirin_circle_atlas.png"


# ---------------------------------------------------------------------------
# 1. Procedural 256x256 Pixel-Art Atlas (4x4 grid of 64x64 material tiles)
# ---------------------------------------------------------------------------
TILE_GRID = [
    ("marble_white",   0, 0),
    ("marble_warm",    1, 0),
    ("sandstone_trim", 2, 0),
    ("stone_shadow",   3, 0),
    ("gold_bright",    0, 1),
    ("gold_deep",      1, 1),
    ("bronze_dial",    2, 1),
    ("bronze_dark",    3, 1),
    ("ivory_carved",   0, 2),
    ("dial_plate",     1, 2),
    ("solar_amber",    2, 2),
    ("solar_core",     3, 2),
    ("wing_gold",      0, 3),
    ("wing_edge",      1, 3),
    ("pedestal_top",   2, 3),
    ("preview_gem",    3, 3),
]

UV_MAP: dict[str, tuple[int, int, int, int]] = {
    name: (gx * 64 + 2, gy * 64 + 2, (gx + 1) * 64 - 2, (gy + 1) * 64 - 2)
    for name, gx, gy in TILE_GRID
}


def generate_atlas() -> tuple[np.ndarray, str]:
    arr = np.zeros((TEX_SIZE, TEX_SIZE, 4), dtype=np.uint8)

    def fill_tile(name: str, fn):
        gx, gy = next((x, y) for n, x, y in TILE_GRID if n == name)
        x0, y0 = gx * 64, gy * 64
        for ly in range(64):
            for lx in range(64):
                arr[y0 + ly, x0 + lx] = fn(lx, ly)

    # Marble white: warm sunlit alabaster with subtle diagonal veins
    def marble_white(x, y):
        n = hash2(x // 2, y // 2, 11)
        vein = math.sin((x * 0.14 + y * 0.09) + hash2(x // 4, y // 4, 17) * 2.5)
        v = 236 + (n - 0.5) * 12 - (8 if abs(vein) < 0.12 else 0)
        border = -10 if (x < 2 or y < 2 or x >= 62 or y >= 62) else 0
        return clamp_rgb(v + 4 + border, v + 1 + border, v - 8 + border)

    # Marble warm: creamy limestone base for steps and tiers
    def marble_warm(x, y):
        n = hash2(x // 2, y // 2, 23)
        seam = -14 if (y % 16 == 0 or (x + (y // 16) * 16) % 32 == 0) else 0
        v = 216 + (n - 0.5) * 14 + seam
        return clamp_rgb(v + 8, v + 2, v - 14)

    # Sandstone trim: warm ochre-beige architectural moulding
    def sandstone_trim(x, y):
        n = hash2(x // 2, y // 2, 31)
        band = 10 if (y in (4, 5, 58, 59)) else (-8 if (y in (6, 57)) else 0)
        v = 194 + (n - 0.5) * 12 + band
        return clamp_rgb(v + 12, v - 2, v - 26)

    # Stone shadow: warm recessed stone for undersides & grooves
    def stone_shadow(x, y):
        n = hash2(x // 2, y // 2, 41)
        v = 138 + (n - 0.5) * 12
        return clamp_rgb(v + 6, v, v - 12)

    # Gold bright: polished solar gold with specular sheen
    def gold_bright(x, y):
        n = hash2(x // 2, y // 2, 53)
        diag = math.sin((x + y) * 0.12) * 16
        rim = 16 if (x < 3 or y < 3) else (-14 if (x >= 61 or y >= 61) else 0)
        return clamp_rgb(242 + diag * 0.5 + rim + (n - 0.5) * 8, 198 + diag * 0.6 + rim, 78 + diag * 0.4 + rim * 0.5)

    # Gold deep: burnished antique gold
    def gold_deep(x, y):
        n = hash2(x // 2, y // 2, 61)
        grain = math.sin(x * 0.25) * 8
        return clamp_rgb(198 + grain + (n - 0.5) * 10, 146 + grain * 0.8, 48 + grain * 0.4)

    # Bronze dial: sundial gnomon & equatorial armillary bronze
    def bronze_dial(x, y):
        n = hash2(x // 2, y // 2, 71)
        notch = 22 if (x % 8 == 0 and 8 < y < 56) else 0
        return clamp_rgb(154 + notch + (n - 0.5) * 10, 114 + notch * 0.8, 66 + notch * 0.5)

    # Bronze dark: deep cast bronze
    def bronze_dark(x, y):
        n = hash2(x // 2, y // 2, 79)
        return clamp_rgb(96 + (n - 0.5) * 10, 72 + (n - 0.5) * 8, 48 + (n - 0.5) * 6)

    # Ivory carved: relief pattern with gold inlay line
    def ivory_carved(x, y):
        n = hash2(x // 2, y // 2, 83)
        inlay = (y in (10, 11, 52, 53)) or (abs(x - 32) < 2 and 12 <= y <= 51)
        if inlay:
            return clamp_rgb(232, 186, 72)
        v = 224 + (n - 0.5) * 10
        return clamp_rgb(v + 6, v + 2, v - 10)

    # Dial plate: concentric sundial engraving on warm alabaster
    def dial_plate(x, y):
        dx, dy = x - 31.5, y - 31.5
        r = math.hypot(dx, dy)
        ang = math.atan2(dy, dx)
        ring = abs(r - 24) < 1.8 or abs(r - 14) < 1.5
        tick = (14 < r < 25) and (abs(math.sin(ang * 6)) < 0.08)
        if ring or tick:
            return clamp_rgb(228, 178, 64)
        n = hash2(x // 2, y // 2, 97)
        v = 226 + (n - 0.5) * 8 - (10 if r > 27 else 0)
        return clamp_rgb(v + 5, v + 1, v - 10)

    # Solar amber: warm translucent-feeling sun amber crystal (emissive range)
    def solar_amber(x, y):
        dx, dy = abs(x - 31.5), abs(y - 31.5)
        dist = (dx + dy) / 64.0
        n = hash2(x // 2, y // 2, 107)
        return clamp_rgb(252 - dist * 16 + (n - 0.5) * 6, 206 - dist * 34, 96 - dist * 24)

    # Solar core: luminous warm-white sun heart
    def solar_core(x, y):
        r = math.hypot(x - 31.5, y - 31.5) / 36.0
        return clamp_rgb(255, 244 - r * 30, 192 - r * 70)

    # Wing gold: feathered sunlit gold foil
    def wing_gold(x, y):
        feather = math.sin((x * 0.35 + y * 0.18)) * 14
        rib = 20 if (abs(x - 32) < 2 or y % 12 == 0) else 0
        return clamp_rgb(246 + rib * 0.3 + feather * 0.4, 210 + rib * 0.4 + feather * 0.5, 114 + rib * 0.5)

    # Wing edge: pale ivory-gold feather tip
    def wing_edge(x, y):
        n = hash2(x // 2, y // 2, 127)
        return clamp_rgb(250 + (n - 0.5) * 6, 236 + (n - 0.5) * 6, 176 + (n - 0.5) * 8)

    # Pedestal top: carved sun dish with golden rim
    def pedestal_top(x, y):
        r = math.hypot(x - 31.5, y - 31.5)
        if 23 <= r <= 28:
            return clamp_rgb(236, 190, 74)
        if r < 10:
            return clamp_rgb(248, 226, 150)
        n = hash2(x // 2, y // 2, 139)
        v = 228 + (n - 0.5) * 10
        return clamp_rgb(v + 4, v, v - 10)

    # Preview gem: distinct warm ruby-amber token for offering slot preview
    def preview_gem(x, y):
        r = math.hypot(x - 31.5, y - 31.5) / 34.0
        return clamp_rgb(244 - r * 20, 132 - r * 24, 64 - r * 14)

    for name, fn in [
        ("marble_white", marble_white),
        ("marble_warm", marble_warm),
        ("sandstone_trim", sandstone_trim),
        ("stone_shadow", stone_shadow),
        ("gold_bright", gold_bright),
        ("gold_deep", gold_deep),
        ("bronze_dial", bronze_dial),
        ("bronze_dark", bronze_dark),
        ("ivory_carved", ivory_carved),
        ("dial_plate", dial_plate),
        ("solar_amber", solar_amber),
        ("solar_core", solar_core),
        ("wing_gold", wing_gold),
        ("wing_edge", wing_edge),
        ("pedestal_top", pedestal_top),
        ("preview_gem", preview_gem),
    ]:
        fill_tile(name, fn)

    img = Image.fromarray(arr, mode="RGBA")
    img.save(OUT_DIR / ATLAS_NAME)
    buf = io.BytesIO()
    img.save(buf, format="PNG")
    b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    return arr, b64


# ---------------------------------------------------------------------------
# 2. Geometry helpers
# ---------------------------------------------------------------------------
def add_ring_band(
    m: ModelBuilder,
    name: str,
    center: tuple[float, float, float],
    radius: float,
    thickness: float,
    height: float,
    sides: int,
    mat: str,
    edge_mat: str | None = None,
    rotation=(0.0, 0.0, 0.0),
):
    """Hollow polygonal ring band built from outward-wound profile rings."""
    r_in = max(0.5, radius - thickness * 0.5)
    r_out = radius + thickness * 0.5
    hh = height * 0.5
    em = edge_mat or mat
    rings = [
        (-hh, r_in),
        (-hh, r_out),
        (hh, r_out),
        (hh, r_in),
    ]
    mats = [em, mat, em, mat]
    m.profile_mesh(name, center, sides, rings, mats, caps=None, rotation=rotation)


def add_sun_wing(
    m: ModelBuilder,
    prefix: str,
    root: tuple[float, float, float],
    side_sign: float,
    scale: float = 1.0,
    tilt_y: float = 12.0,
):
    """Layered golden solar wing built from fanned thin blades (no blocky stacks)."""
    rx, ry, rz = root
    blades = [
        (14.0, 2.8, 0.7,  14.0,  0.0, "wing_gold"),
        (18.5, 3.1, 0.7,  28.0,  3.2, "wing_gold"),
        (16.0, 2.7, 0.65, 44.0,  6.8, "wing_edge"),
        (11.5, 2.2, 0.6,  60.0, 10.0, "wing_edge"),
    ]
    for idx, (length, h, thick, pitch_z, dy, mat) in enumerate(blades):
        blen = length * scale
        bh = h * scale
        bt = thick * scale
        bx = rx + side_sign * (blen * 0.5 + 1.2 * scale)
        by = ry + dy * scale
        m.cube(
            f"{prefix}_feather_{idx}",
            (bx, by, rz),
            (blen, bh, bt),
            mat,
            top_mat="wing_edge",
            bottom_mat="gold_deep",
            rotation=(0.0, tilt_y * side_sign, pitch_z * side_sign),
            origin=(rx, ry + dy * scale * 0.5, rz),
        )
    # Wing shoulder clasp
    m.crystal_mesh(f"{prefix}_clasp", (rx + side_sign * 1.4 * scale, ry + 1.0 * scale, rz), 1.8 * scale, 2.4 * scale, "gold_bright", sides=6)


def add_pedestal(
    m: ModelBuilder,
    idx: int,
    pos: tuple[float, float, float],
    base_y: float,
):
    """Carved marble & gold offering pedestal. `pos` is the offering item center."""
    px, py, pz = pos
    ped_h = py - 5.2 - base_y
    rings = [
        (0.0, 6.4),
        (2.4, 5.4),
        (ped_h * 0.35, 3.6),
        (ped_h * 0.72, 3.9),
        (ped_h - 2.6, 5.6),
        (ped_h, 6.2),
    ]
    mats = ["sandstone_trim", "marble_warm", "ivory_carved", "gold_deep", "marble_white"]
    m.profile_mesh(
        f"pedestal_{idx}_column",
        (px, base_y, pz),
        8,
        rings,
        mats,
        caps=("stone_shadow", "pedestal_top"),
    )
    # Dish rim
    add_ring_band(m, f"pedestal_{idx}_rim", (px, base_y + ped_h + 0.7, pz), 5.6, 1.3, 1.4, 8, "gold_bright", "gold_deep")
    # Four corner sun studs
    for k in range(4):
        ang = k * math.pi * 0.5 + math.pi * 0.25
        m.cube(
            f"pedestal_{idx}_stud_{k}",
            (px + math.cos(ang) * 5.8, base_y + ped_h + 0.6, pz + math.sin(ang) * 5.8),
            (1.2, 1.6, 1.2),
            "gold_bright",
            rotation=(0.0, math.degrees(-ang), 0.0),
        )


def verify_and_fix_winding(doc: dict, label: str) -> int:
    fixed_faces = 0
    for i, elem in enumerate(doc["elements"]):
        if elem["type"] == "mesh":
            fixed_elem, rep = outward_mesh(elem)
            doc["elements"][i] = fixed_elem
            fixed_faces += rep.reversed_faces + rep.repaired_caps
    print(f"  [winding] {label}: normalized {fixed_faces} mesh faces")
    return fixed_faces


# ---------------------------------------------------------------------------
# 3. Tier 0 — 日晷初台 (0 pedestals, ~4.4 x 4.4 x 4.6 blocks)
# ---------------------------------------------------------------------------
def build_tier_0(atlas_b64: str) -> tuple[dict, list[tuple[float, float, float]]]:
    m = ModelBuilder("nichirin_circle_tier_0", NS, UV_MAP)
    slots: list[tuple[float, float, float]] = []

    m.push_group("root", (0, 0, 0))

    # --- Static body ---
    m.push_group("static_body", (0, 0, 0))

    # Two-step octagonal sunlit marble plinth (radius ~33 units = ~4.1 blocks across)
    m.profile_mesh(
        "t0_plinth_base",
        (0, 0, 0),
        8,
        [
            (0.0, 33.0),
            (4.5, 32.0),
            (5.5, 29.0),
            (10.0, 27.5),
            (11.0, 25.0),
        ],
        ["marble_warm", "sandstone_trim", "marble_white", "gold_deep"],
        caps=("stone_shadow", "dial_plate"),
    )

    # Golden sundial inlay ring flush on top of plinth
    add_ring_band(m, "t0_dial_ring_outer", (0, 11.4, 0), 21.5, 1.8, 0.8, 16, "gold_bright", "gold_deep")
    add_ring_band(m, "t0_dial_ring_inner", (0, 11.4, 0), 11.0, 1.4, 0.8, 12, "bronze_dial", "gold_deep")

    # Hour markers around top dial (12 radial brass ticks)
    for k in range(12):
        ang = k * math.tau / 12.0
        r = 16.2
        m.cube(
            f"t0_hour_tick_{k}",
            (math.sin(ang) * r, 11.45, math.cos(ang) * r),
            (1.0, 0.6, 3.2),
            "gold_bright" if k % 3 == 0 else "bronze_dial",
            rotation=(0.0, math.degrees(ang), 0.0),
        )

    # Front (+Z) stepped entrance ramp to core
    m.sloped_ramp_mesh(
        "t0_front_stair",
        (0, 0, 31.5),
        16.0,
        11.0,
        1.2,
        10.8,
        direction="+Z",
        top_mat="marble_white",
        side_mat="sandstone_trim",
    )
    for side in (-1, 1):
        m.cube(
            f"t0_stair_curb_{'e' if side > 0 else 'w'}",
            (side * 9.0, 5.2, 31.0),
            (2.2, 10.4, 11.5),
            "sandstone_trim",
            top_mat="gold_deep",
        )

    # Core sundial altar podium at center (core anchor 0,0,0 reachable from front stair)
    m.profile_mesh(
        "t0_core_altar",
        (0, 11.0, 0),
        8,
        [
            (0.0, 8.2),
            (2.5, 7.2),
            (6.0, 6.2),
            (7.5, 7.4),
            (9.0, 7.0),
        ],
        ["sandstone_trim", "ivory_carved", "gold_deep", "marble_white"],
        caps=("stone_shadow", "dial_plate"),
    )

    # Iconic tilted bronze sundial gnomon rising cleanly out of its north (-Z) plinth
    m.cube(
        "t0_gnomon_base",
        (0, 14.5, -13.5),
        (7.5, 7.0, 8.0),
        "ivory_carved",
        top_mat="gold_deep",
    )
    m.cube(
        "t0_gnomon_blade",
        (0, 32.0, -13.5),
        (2.2, 34.0, 5.0),
        "bronze_dial",
        top_mat="gold_bright",
        rotation=(32.0, 0.0, 0.0),
        origin=(0, 15.5, -13.5),
    )
    m.cube(
        "t0_gnomon_spine",
        (0, 33.0, -13.5),
        (1.2, 36.0, 1.6),
        "gold_bright",
        rotation=(32.0, 0.0, 0.0),
        origin=(0, 15.5, -13.5),
    )

    # Semicircular sunlit catch-arc framing the north sky behind the gnomon
    m.bezier_tube_mesh(
        "t0_catch_arc_west",
        (-22.0, 11.5, -9.0),
        (-21.0, 44.0, -13.5),
        (0.0, 56.0, -11.5),
        2.1,
        1.7,
        1.5,
        segments=10,
        sides=6,
        mat="marble_white",
        accent_mat="gold_bright",
        jitter_amp=0.0,
        cap_ends=True,
    )
    m.bezier_tube_mesh(
        "t0_catch_arc_east",
        (22.0, 11.5, -9.0),
        (21.0, 44.0, -13.5),
        (0.0, 56.0, -11.5),
        2.1,
        1.7,
        1.5,
        segments=10,
        sides=6,
        mat="marble_white",
        accent_mat="gold_bright",
        jitter_amp=0.0,
        cap_ends=True,
    )
    # Crest finial atop the catch-arc
    m.crystal_mesh("t0_arc_crest", (0, 60.5, -11.5), 2.8, 5.2, "gold_bright", sides=6)

    # Four perimeter low sun-ray bollards (leave front +Z clear)
    for k, ang_deg in enumerate((-135, -45, 55, 125)):
        ang = math.radians(ang_deg)
        bx, bz = math.sin(ang) * 26.5, math.cos(ang) * 26.5
        m.profile_mesh(
            f"t0_bollard_{k}",
            (bx, 10.5, bz),
            6,
            [(0.0, 2.8), (8.0, 2.1), (10.5, 2.7), (12.0, 1.6)],
            ["ivory_carved", "gold_deep", "marble_white"],
            caps=("stone_shadow", "gold_bright"),
        )

    m.pop_group()  # static_body

    # --- Animated ornaments (idle: gentle slow astronomical motion) ---
    m.push_group("t0_sun_ring", (0, 39.0, -6.0), rotation=(24.0, 0.0, 0.0))
    add_ring_band(m, "t0_sun_ring_band", (0, 39.0, -6.0), 11.5, 1.2, 1.4, 16, "gold_bright", "bronze_dial")
    for k in range(8):
        ang = k * math.tau / 8.0
        m.cube(
            f"t0_sun_ring_ray_{k}",
            (math.sin(ang) * 13.0, 39.0, -6.0 + math.cos(ang) * 13.0),
            (0.9, 1.0, 2.4),
            "gold_bright",
            rotation=(0.0, math.degrees(ang), 0.0),
        )
    m.pop_group()

    m.push_group("t0_solar_dial", (0, 39.0, -6.0))
    m.crystal_mesh("t0_solar_prism", (0, 39.0, -6.0), 3.2, 4.4, "solar_amber", sides=8)
    m.crystal_mesh("t0_solar_prism_core", (0, 39.0, -6.0), 1.8, 2.4, "solar_core", sides=6)
    m.pop_group()

    m.push_group("t0_wing_left", (-16.5, 36.0, -12.0))
    add_sun_wing(m, "t0_wl", (-16.5, 36.0, -12.0), side_sign=-1.0, scale=0.72, tilt_y=16.0)
    m.pop_group()

    m.push_group("t0_wing_right", (16.5, 36.0, -12.0))
    add_sun_wing(m, "t0_wr", (16.5, 36.0, -12.0), side_sign=1.0, scale=0.72, tilt_y=16.0)
    m.pop_group()

    m.pop_group()  # root

    idle_len = 10.0
    tracks = {
        "t0_sun_ring": [
            kf(NS, "rotation", 0.0, 0.0, 0.0, 0.0, "t0_sr_r0", "linear"),
            kf(NS, "rotation", idle_len, 0.0, 360.0, 0.0, "t0_sr_r1", "linear"),
        ],
        "t0_solar_dial": make_float_spin_track(NS, "t0_sd", idle_len, bob=1.6, spin_deg=-360.0),
        "t0_wing_left": [
            kf(NS, "rotation", 0.0, 0.0, 0.0, 0.0, "t0_wl_0", "catmullrom"),
            kf(NS, "rotation", idle_len * 0.5, 0.0, -5.0, -3.5, "t0_wl_1", "catmullrom"),
            kf(NS, "rotation", idle_len, 0.0, 0.0, 0.0, "t0_wl_2", "catmullrom"),
        ],
        "t0_wing_right": [
            kf(NS, "rotation", 0.0, 0.0, 0.0, 0.0, "t0_wr_0", "catmullrom"),
            kf(NS, "rotation", idle_len * 0.5, 0.0, 5.0, 3.5, "t0_wr_1", "catmullrom"),
            kf(NS, "rotation", idle_len, 0.0, 0.0, 0.0, "t0_wr_2", "catmullrom"),
        ],
    }

    doc = make_bbmodel_doc(m, ATLAS_NAME, atlas_b64, [{"name": "idle", "length": idle_len, "tracks": tracks}])
    verify_and_fix_winding(doc, "Nichirin T0")
    return doc, slots


# ---------------------------------------------------------------------------
# 4. Tier 1 — 曦光日轮天台 (4 pedestals, ~7.6 x 7.6 x 7.4 blocks)
# ---------------------------------------------------------------------------
def build_tier_1(atlas_b64: str) -> tuple[dict, list[tuple[float, float, float]]]:
    m = ModelBuilder("nichirin_circle_tier_1", NS, UV_MAP)

    # 4 offering pedestals at diagonal corners (y=28.0 item center, sitting atop base y=12.0 terrace)
    # Ordered clearly: NW (0), NE (1), SW (2), SE (3)
    slot_coords = [
        (-34.0, 28.0, -34.0),  # slot_0: NW
        ( 34.0, 28.0, -34.0),  # slot_1: NE
        (-34.0, 28.0,  34.0),  # slot_2: SW
        ( 34.0, 28.0,  34.0),  # slot_3: SE
    ]

    m.push_group("root", (0, 0, 0))

    # --- Static body ---
    m.push_group("static_body", (0, 0, 0))

    # Three-step 12-sided terraced sunlit platform (~60u radius -> ~7.5 blocks wide)
    m.profile_mesh(
        "t1_plinth_outer",
        (0, 0, 0),
        12,
        [
            (0.0, 59.0),
            (5.0, 57.5),
            (6.0, 53.5),
            (11.0, 52.0),
            (12.0, 49.5),
        ],
        ["marble_warm", "sandstone_trim", "marble_white", "gold_deep"],
        caps=("stone_shadow", "marble_warm"),
    )

    # Inner elevated dais for core sundial
    m.profile_mesh(
        "t1_plinth_inner",
        (0, 12.0, 0),
        12,
        [
            (0.0, 29.0),
            (4.5, 27.5),
            (5.5, 25.0),
        ],
        ["sandstone_trim", "marble_white"],
        caps=(None, "dial_plate"),
    )

    # Dual concentric golden dial rings
    add_ring_band(m, "t1_outer_walk_ring", (0, 12.4, 0), 43.0, 2.2, 0.8, 24, "gold_deep", "sandstone_trim")
    add_ring_band(m, "t1_inner_dial_ring", (0, 17.9, 0), 21.5, 2.0, 0.9, 16, "gold_bright", "bronze_dial")

    # 12 radial sun-ray paving inlays
    for k in range(12):
        ang = k * math.tau / 12.0
        r = 14.5
        m.cube(
            f"t1_dial_tick_{k}",
            (math.sin(ang) * r, 17.9, math.cos(ang) * r),
            (1.1, 0.7, 5.2),
            "gold_bright" if k % 3 == 0 else "bronze_dial",
            rotation=(0.0, math.degrees(ang), 0.0),
        )

    # Front (+Z) grand stepped approach ramp (ground -> outer terrace -> inner dais)
    m.sloped_ramp_mesh(
        "t1_front_stair_lower",
        (0, 0, 56.5),
        22.0,
        13.0,
        1.2,
        11.8,
        direction="+Z",
        top_mat="marble_white",
        side_mat="sandstone_trim",
    )
    m.sloped_ramp_mesh(
        "t1_front_stair_upper",
        (0, 12.0, 30.5),
        16.0,
        9.0,
        0.6,
        5.5,
        direction="+Z",
        top_mat="marble_white",
        side_mat="sandstone_trim",
    )
    for side in (-1, 1):
        m.cube(
            f"t1_stair_balustrade_{'e' if side > 0 else 'w'}",
            (side * 12.2, 6.2, 56.0),
            (2.8, 12.4, 13.5),
            "ivory_carved",
            top_mat="gold_bright",
        )

    # Core sundial altar at (0, 17.5, 0)
    m.profile_mesh(
        "t1_core_altar",
        (0, 17.5, 0),
        8,
        [
            (0.0, 9.2),
            (2.5, 8.0),
            (7.5, 6.8),
            (9.5, 8.4),
            (11.0, 7.6),
        ],
        ["sandstone_trim", "ivory_carved", "gold_deep", "marble_white"],
        caps=("stone_shadow", "dial_plate"),
    )

    # Three sweeping astronomical sky-ribs (West, East, North — leaving South +Z entrance open)
    rib_angles = (-90.0, 90.0, 180.0)
    for idx, deg in enumerate(rib_angles):
        ang = math.radians(deg)
        sx, sz = math.sin(ang) * 47.0, math.cos(ang) * 47.0
        mx, mz = math.sin(ang) * 44.0, math.cos(ang) * 44.0
        ex, ez = math.sin(ang) * 14.0, math.cos(ang) * 14.0
        # Pier base
        m.profile_mesh(
            f"t1_rib_pier_{idx}",
            (sx, 12.0, sz),
            6,
            [(0.0, 5.2), (9.0, 4.0), (12.0, 4.6)],
            ["ivory_carved", "gold_deep"],
            caps=("stone_shadow", "gold_bright"),
        )
        # Sweeping arch rib rising to open zenith ring
        m.bezier_tube_mesh(
            f"t1_sky_rib_{idx}",
            (sx, 22.0, sz),
            (mx, 78.0, mz),
            (ex, 98.0, ez),
            2.9,
            2.3,
            1.8,
            segments=12,
            sides=6,
            mat="marble_white",
            accent_mat="gold_bright",
            jitter_amp=0.0,
            cap_ends=True,
        )
        # Inner bronze bracing rib
        m.bezier_tube_mesh(
            f"t1_sky_brace_{idx}",
            (sx * 0.88, 20.0, sz * 0.88),
            (mx * 0.78, 66.0, mz * 0.78),
            (ex * 1.15, 86.0, ez * 1.15),
            1.3,
            1.1,
            1.0,
            segments=10,
            sides=6,
            mat="bronze_dial",
            jitter_amp=0.0,
            cap_ends=True,
        )

    # Open zenith halo ring connecting the three ribs (sky remains completely open)
    add_ring_band(m, "t1_zenith_halo", (0, 98.0, 0), 14.5, 2.4, 2.6, 16, "gold_bright", "bronze_dial")

    # North monumental sundial gnomon seated cleanly on inner dais
    m.cube(
        "t1_gnomon_base",
        (0, 20.0, -21.5),
        (8.8, 6.5, 9.0),
        "ivory_carved",
        top_mat="gold_deep",
    )
    m.cube(
        "t1_gnomon_blade",
        (0, 44.0, -21.5),
        (2.8, 48.0, 6.6),
        "bronze_dial",
        top_mat="gold_bright",
        rotation=(28.0, 0.0, 0.0),
        origin=(0, 20.5, -21.5),
    )
    m.cube(
        "t1_gnomon_gold_spine",
        (0, 45.0, -21.5),
        (1.4, 50.0, 2.2),
        "gold_bright",
        rotation=(28.0, 0.0, 0.0),
        origin=(0, 20.5, -21.5),
    )
    # 3D solar crown rays encircling the zenith halo (reads cleanly from front AND side)
    for k in range(12):
        ang = k * math.tau / 12.0
        rlen = 11.0 if k % 2 == 0 else 7.5
        rx = math.sin(ang) * 15.5
        rz = math.cos(ang) * 15.5
        m.cube(
            f"t1_zenith_ray_{k}",
            (rx, 99.5 + rlen * 0.42, rz),
            (1.4, rlen, 1.4),
            "gold_bright" if k % 2 == 0 else "wing_edge",
            rotation=(math.cos(ang) * 26.0, 0.0, -math.sin(ang) * 26.0),
            origin=(rx, 98.5, rz),
        )

    # Four offering pedestals at NW, NE, SW, SE on outer terrace (y=12.0)
    for idx, spos in enumerate(slot_coords):
        add_pedestal(m, idx, spos, base_y=12.0)

    m.pop_group()  # static_body

    # --- Animated ornaments (idle: 12.0s serene celestial turn) ---
    m.push_group("t1_equatorial_ring", (0, 66.0, 0), rotation=(23.5, 0.0, 0.0))
    add_ring_band(m, "t1_eq_band", (0, 66.0, 0), 22.0, 1.8, 2.0, 24, "gold_bright", "bronze_dial")
    for k in range(12):
        ang = k * math.tau / 12.0
        m.cube(
            f"t1_eq_tooth_{k}",
            (math.sin(ang) * 24.0, 66.0, math.cos(ang) * 24.0),
            (1.0, 1.2, 2.8),
            "gold_bright",
            rotation=(0.0, math.degrees(ang), 0.0),
        )
    m.pop_group()

    m.push_group("t1_meridian_ring", (0, 66.0, 0), rotation=(0.0, 0.0, 28.0))
    add_ring_band(m, "t1_mer_band", (0, 66.0, 0), 16.0, 1.3, 1.5, 20, "bronze_dial", "gold_bright")
    m.pop_group()

    m.push_group("t1_solar_core", (0, 66.0, 0))
    m.crystal_mesh("t1_core_amber", (0, 66.0, 0), 5.4, 7.2, "solar_amber", sides=8)
    m.crystal_mesh("t1_core_heart", (0, 66.0, 0), 3.0, 4.2, "solar_core", sides=6)
    add_ring_band(m, "t1_core_halo", (0, 66.0, 0), 9.0, 1.0, 1.1, 16, "gold_bright", "wing_edge")
    m.pop_group()

    # Dual layered golden wings flanking the elevated sanctuary
    m.push_group("t1_wing_west", (-36.0, 54.0, -4.0))
    add_sun_wing(m, "t1_ww_upper", (-36.0, 54.0, -4.0), side_sign=-1.0, scale=1.18, tilt_y=14.0)
    add_sun_wing(m, "t1_ww_lower", (-34.0, 43.0, -2.0), side_sign=-1.0, scale=0.82, tilt_y=22.0)
    m.pop_group()

    m.push_group("t1_wing_east", (36.0, 54.0, -4.0))
    add_sun_wing(m, "t1_we_upper", (36.0, 54.0, -4.0), side_sign=1.0, scale=1.18, tilt_y=14.0)
    add_sun_wing(m, "t1_we_lower", (34.0, 43.0, -2.0), side_sign=1.0, scale=0.82, tilt_y=22.0)
    m.pop_group()

    # Preview offering groups (strictly named slot_0..slot_3, containing preview_item_*)
    for idx, spos in enumerate(slot_coords):
        m.push_group(f"slot_{idx}", spos)
        add_preview_tool(m, "token", idx, spos, "preview_gem", "gold_deep", "solar_core")
        m.pop_group()

    m.pop_group()  # root

    idle_len = 12.0
    tracks = {
        "t1_equatorial_ring": [
            kf(NS, "rotation", 0.0, 0.0, 0.0, 0.0, "t1_eq_0", "linear"),
            kf(NS, "rotation", idle_len, 0.0, 360.0, 0.0, "t1_eq_1", "linear"),
        ],
        "t1_meridian_ring": [
            kf(NS, "rotation", 0.0, 0.0, 0.0, 0.0, "t1_mer_0", "linear"),
            kf(NS, "rotation", idle_len, 0.0, -360.0, 0.0, "t1_mer_1", "linear"),
        ],
        "t1_solar_core": make_float_spin_track(NS, "t1_sc", idle_len, bob=2.2, spin_deg=360.0),
        "t1_wing_west": [
            kf(NS, "rotation", 0.0, 0.0, 0.0, 0.0, "t1_ww_0", "catmullrom"),
            kf(NS, "rotation", idle_len * 0.5, 0.0, -6.0, -4.0, "t1_ww_1", "catmullrom"),
            kf(NS, "rotation", idle_len, 0.0, 0.0, 0.0, "t1_ww_2", "catmullrom"),
        ],
        "t1_wing_east": [
            kf(NS, "rotation", 0.0, 0.0, 0.0, 0.0, "t1_we_0", "catmullrom"),
            kf(NS, "rotation", idle_len * 0.5, 0.0, 6.0, 4.0, "t1_we_1", "catmullrom"),
            kf(NS, "rotation", idle_len, 0.0, 0.0, 0.0, "t1_we_2", "catmullrom"),
        ],
    }
    for idx in range(len(slot_coords)):
        tracks[f"slot_{idx}"] = make_slot_idle_track(NS, f"t1_s{idx}", idle_len, bob=1.2, phase_idx=idx)

    doc = make_bbmodel_doc(m, ATLAS_NAME, atlas_b64, [{"name": "idle", "length": idle_len, "tracks": tracks}])
    verify_and_fix_winding(doc, "Nichirin T1")
    return doc, slot_coords


# ---------------------------------------------------------------------------
# 5. 2-Tier Slot Map & 1:1 Lineup Builders
# ---------------------------------------------------------------------------
def render_slot_map_2tier(all_stats: dict, out_path: Path):
    cw, ch = 440, 440
    sheet = Image.new("RGB", (cw * 2 + 8, ch + 46), (26, 24, 22))
    draw_all = ImageDraw.Draw(sheet)
    draw_all.text((16, 12), "Nichirin Circle (gensokyou:nichirin_circle) | Slot & Footprint Map (T0 / T1)", fill=(248, 232, 186), font_size=16)

    tier_meta = [
        ("tier_0", "T0: Sundial Terrace (0 slots)", []),
        ("tier_1", "T1: Solar Ring Terrace (4 slots)", ["NW", "NE", "SW", "SE"]),
    ]

    for idx, (tkey, title, labels) in enumerate(tier_meta):
        st = all_stats[tkey]
        tile = Image.new("RGB", (cw, ch), (34, 30, 26))
        d = ImageDraw.Draw(tile)
        ox, oy = cw // 2, ch // 2
        lo_x, _, lo_z = st["bbox_min_units"]
        hi_x, _, hi_z = st["bbox_max_units"]
        max_ext = max(abs(lo_x), abs(hi_x), abs(lo_z), abs(hi_z), 44.0) * 1.24
        sc = (cw * 0.44) / max_ext

        step = 16.0 * sc
        for g in range(-8, 9):
            gx, gy = int(ox + g * step), int(oy + g * step)
            if 0 <= gx < cw:
                d.line([(gx, 0), (gx, ch)], fill=(50, 46, 40), width=1)
            if 0 <= gy < ch:
                d.line([(0, gy), (cw, gy)], fill=(50, 46, 40), width=1)

        d.rectangle([ox + lo_x * sc, oy + lo_z * sc, ox + hi_x * sc, oy + hi_z * sc], outline=(232, 192, 92), width=2)
        d.ellipse([ox - 7, oy - 7, ox + 7, oy + 7], fill=(246, 196, 74), outline=(255, 248, 220), width=2)
        d.text((ox - 30, oy - 22), "Core(0,0)", fill=(252, 240, 204), font_size=11)

        d.line([(ox, oy + 14), (ox, ch - 24)], fill=(238, 174, 82), width=2)
        d.text((ox - 30, ch - 22), "+Z Front", fill=(252, 214, 134), font_size=12)

        for si, (sx, sy, sz) in enumerate(st["slots"]):
            px, py = int(ox + sx * sc), int(oy + sz * sc)
            d.ellipse([px - 11, py - 11, px + 11, py + 11], fill=(242, 166, 62), outline=(255, 248, 214), width=2)
            d.text((px - 3, py - 7), str(si), fill=(26, 20, 14), font_size=11)
            d.text((px + 13, py - 7), f"slot_{si} ({labels[si]})", fill=(248, 232, 186), font_size=11)

        if not st["slots"]:
            d.text((16, ch - 46), "No offering pedestals (hard constraint: 0 slots)", fill=(214, 196, 158), font_size=12)

        cb = st["clearance_blocks"]
        d.text((12, 10), f"{title}  [{cb[0]}x{cb[2]}x{cb[1]} blk]", fill=(252, 238, 196), font_size=13)
        sheet.paste(tile, (idx * (cw + 4) + 2, 42))

    sheet.save(out_path)


def build_lineup_2tier(docs: list[dict], atlas: np.ndarray, atlas_b64: str):
    offsets = [-72.0, 56.0]
    all_faces = []
    lineup_builder = ModelBuilder("nichirin_circle_all_tiers_lineup", NS, {})
    for idx, (doc, ox) in enumerate(zip(docs, offsets)):
        all_faces.extend(extract_scene_faces(doc, hide_preview=False, offset=(ox, 0.0, 0.0)))
        g = {
            "name": f"tier_{idx}",
            "origin": [ox, 0.0, 0.0],
            "rotation": [0.0, 0.0, 0.0],
            "color": idx,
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

    lineup_doc = make_bbmodel_doc(lineup_builder, ATLAS_NAME, atlas_b64, [])
    (OUT_DIR / "nichirin_circle_all_tiers_lineup.bbmodel").write_text(
        json.dumps(lineup_doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8"
    )

    bg = (30, 28, 36)
    v_iso = render_view(all_faces, atlas, 960, 460, (0.0, 44.0, 0.0), 175.0, 28.0, 20.0, "Nichirin Circle | T0 & T1 1:1 Lineup (3/4 View)", bg)
    v_front = render_view(all_faces, atlas, 960, 380, (0.0, 44.0, 0.0), 170.0, 0.0, 8.0, "Nichirin Circle | T0 & T1 Front Elevation (+Z)", bg)
    pano = Image.new("RGB", (960, 844), (48, 44, 52))
    pano.paste(v_iso, (0, 0))
    pano.paste(v_front, (0, 464))
    pano.save(OUT_DIR / "lineup_preview.png")


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    atlas, atlas_b64 = generate_atlas()
    bg = (30, 28, 36)

    doc0, slots0 = build_tier_0(atlas_b64)
    doc1, slots1 = build_tier_1(atlas_b64)

    (OUT_DIR / "nichirin_circle_tier_0.bbmodel").write_text(
        json.dumps(doc0, ensure_ascii=False, separators=(",", ":")), encoding="utf-8"
    )
    (OUT_DIR / "nichirin_circle_tier_1.bbmodel").write_text(
        json.dumps(doc1, ensure_ascii=False, separators=(",", ":")), encoding="utf-8"
    )

    stats = {
        "tier_0": compute_stats(doc0, slots0),
        "tier_1": compute_stats(doc1, slots1),
    }
    (OUT_DIR / "stats.json").write_text(json.dumps(stats, ensure_ascii=False, indent=2), encoding="utf-8")

    render_5in1_sheet(doc0, atlas, stats["tier_0"], "Nichirin Circle T0 (0 slots)", OUT_DIR / "preview_tier_0.png", bg)
    render_5in1_sheet(doc1, atlas, stats["tier_1"], "Nichirin Circle T1 (4 slots)", OUT_DIR / "preview_tier_1.png", bg)
    render_slot_map_2tier(stats, OUT_DIR / "slot_map.png")
    build_lineup_2tier([doc0, doc1], atlas, atlas_b64)

    print("Nichirin Circle assets generated successfully:")
    for tk, st in stats.items():
        print(f"  {tk}: size={st['static_size_blocks']} blk, clearance={st['clearance_blocks']}, quads={st['total_quads']} (static {st['static_quads']} / anim {st['dynamic_quads']}), slots={st['pedestal_count']}")


if __name__ == "__main__":
    main()
