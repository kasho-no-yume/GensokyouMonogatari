"""Build Blockbench (.bbmodel) source assets, shared 256x256 pixel atlas,
slot map, 5-in-1 inspection sheets, 1:1 tier lineup, and stats.json for:

  Tsukikage Circle (月影水镜) — gensokyou:tsukikage_circle
  Tiers: T0 (0 pedestals) / T1 (4 pedestals) [current business tiers]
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
    make_sway_track,
    make_uid,
    render_5in1_sheet,
    render_view,
)
from _mesh_winding import outward_mesh

OUT_DIR = Path(__file__).resolve().parent
NS = "tsukikage_circle"
ATLAS_NAME = "tsukikage_circle_atlas.png"


# ---------------------------------------------------------------------------
# 1. Procedural 256x256 Pixel-Art Atlas (4x4 grid of 64x64 material tiles)
# ---------------------------------------------------------------------------
TILE_GRID = [
    ("moonstone_pale",  0, 0),
    ("slate_blue",      1, 0),
    ("slate_dark",      2, 0),
    ("basin_bed",       3, 0),
    ("water_mirror",    0, 1),
    ("water_deep",      1, 1),
    ("ripple_silver",   2, 1),
    ("moon_glow",       3, 1),
    ("silver_frame",    0, 2),
    ("silver_dark",     1, 2),
    ("mirror_bronze",   2, 2),
    ("phase_dial",      3, 2),
    ("lotus_stone",     0, 3),
    ("lantern_frost",   1, 3),
    ("pedestal_mirror", 2, 3),
    ("preview_pearl",   3, 3),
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

    # Moonstone pale: cool moonlight-washed white-grey jade stone
    def moonstone_pale(x, y):
        n = hash2(x // 2, y // 2, 13)
        vein = math.sin(x * 0.12 - y * 0.11 + hash2(x // 4, y // 4, 19) * 2.2)
        v = 214 + (n - 0.5) * 10 - (8 if abs(vein) < 0.14 else 0)
        return clamp_rgb(v - 6, v + 2, v + 14)

    # Slate blue: serene cool blue-grey carved basin stone
    def slate_blue(x, y):
        n = hash2(x // 2, y // 2, 29)
        seam = -12 if (y % 16 == 0 or (x + (y // 16) * 16) % 32 == 0) else 0
        v = 112 + (n - 0.5) * 12 + seam
        return clamp_rgb(v - 10, v + 2, v + 18)

    # Slate dark: deep twilight basalt-slate for outer base & shadow
    def slate_dark(x, y):
        n = hash2(x // 2, y // 2, 37)
        v = 68 + (n - 0.5) * 10
        return clamp_rgb(v - 6, v + 2, v + 14)

    # Basin bed: very deep indigo-slate under clear water
    def basin_bed(x, y):
        n = hash2(x // 2, y // 2, 43)
        v = 44 + (n - 0.5) * 8
        return clamp_rgb(v - 6, v + 4, v + 20)

    # Water mirror: clear tranquil still water with subtle concentric moonlight reflection
    def water_mirror(x, y):
        dx, dy = x - 31.5, y - 31.5
        r = math.hypot(dx, dy)
        ring = math.sin(r * 0.55) * 10
        glint = 22 if (abs(r - 12) < 1.3 or abs(r - 23) < 1.2) else 0
        n = hash2(x // 2, y // 2, 59)
        return clamp_rgb(76 + glint + ring * 0.4 + (n - 0.5) * 6, 128 + glint + ring * 0.7, 178 + glint * 0.8 + ring)

    # Water deep: outer pool calm dark mirror water
    def water_deep(x, y):
        wave = math.sin(x * 0.18 + y * 0.12) * 7
        n = hash2(x // 2, y // 2, 67)
        return clamp_rgb(48 + wave * 0.4 + (n - 0.5) * 6, 86 + wave * 0.7, 134 + wave)

    # Ripple silver: bright cool cyan-silver luminous water ripple ring (triggers subtle emissive)
    def ripple_silver(x, y):
        n = hash2(x // 2, y // 2, 73)
        return clamp_rgb(206 + (n - 0.5) * 8, 234 + (n - 0.5) * 6, 250)

    # Moon glow: serene pale moonlight orb / reflection
    def moon_glow(x, y):
        r = math.hypot(x - 31.5, y - 31.5) / 36.0
        return clamp_rgb(224 - r * 26, 242 - r * 18, 255 - r * 6)

    # Silver frame: brushed antique moon-silver mirror frame
    def silver_frame(x, y):
        n = hash2(x // 2, y // 2, 89)
        sheen = math.sin((x - y) * 0.14) * 14
        rim = 14 if (x < 3 or y < 3) else (-12 if (x >= 61 or y >= 61) else 0)
        return clamp_rgb(194 + sheen * 0.7 + rim + (n - 0.5) * 8, 206 + sheen * 0.8 + rim, 224 + sheen * 0.9 + rim)

    # Silver dark: tarnished cool pewter-silver recess
    def silver_dark(x, y):
        n = hash2(x // 2, y // 2, 101)
        return clamp_rgb(126 + (n - 0.5) * 10, 138 + (n - 0.5) * 10, 158 + (n - 0.5) * 10)

    # Mirror bronze: ancient cool white-bronze mirror backing
    def mirror_bronze(x, y):
        n = hash2(x // 2, y // 2, 109)
        scroll = 14 if ((x + y) % 12 < 2 or abs(x - 32) < 2) else 0
        return clamp_rgb(142 + scroll + (n - 0.5) * 8, 154 + scroll, 166 + scroll)

    # Phase dial: moon phase ring inlay on pale moonstone
    def phase_dial(x, y):
        dx, dy = x - 31.5, y - 31.5
        r = math.hypot(dx, dy)
        ang = math.atan2(dy, dx)
        ring = abs(r - 24) < 1.6 or abs(r - 15) < 1.3
        dot = (abs(r - 19.5) < 2.2) and (abs(math.sin(ang * 4)) < 0.14)
        if ring or dot:
            return clamp_rgb(210, 228, 248)
        n = hash2(x // 2, y // 2, 113)
        v = 96 + (n - 0.5) * 8
        return clamp_rgb(v - 8, v + 4, v + 22)

    # Lotus stone: carved moonstone with silver border
    def lotus_stone(x, y):
        n = hash2(x // 2, y // 2, 131)
        inlay = (y in (8, 9, 54, 55))
        if inlay:
            return clamp_rgb(198, 214, 236)
        v = 166 + (n - 0.5) * 10
        return clamp_rgb(v - 6, v + 4, v + 18)

    # Lantern frost: soft frosty cyan-white lamp glass
    def lantern_frost(x, y):
        r = math.hypot(x - 31.5, y - 31.5) / 34.0
        return clamp_rgb(194 - r * 24, 232 - r * 20, 250 - r * 12)

    # Pedestal mirror: miniature still-water offering dish with silver rim
    def pedestal_mirror(x, y):
        r = math.hypot(x - 31.5, y - 31.5)
        if 23 <= r <= 28:
            return clamp_rgb(206, 218, 236)
        if r < 9:
            return clamp_rgb(156, 204, 238)
        n = hash2(x // 2, y // 2, 149)
        return clamp_rgb(72 + (n - 0.5) * 8, 122 + (n - 0.5) * 8, 172 + (n - 0.5) * 8)

    # Preview pearl: pale moon-pearl token for offering slot preview
    def preview_pearl(x, y):
        r = math.hypot(x - 31.5, y - 31.5) / 34.0
        return clamp_rgb(218 - r * 28, 234 - r * 20, 252 - r * 10)

    for name, fn in [
        ("moonstone_pale", moonstone_pale),
        ("slate_blue", slate_blue),
        ("slate_dark", slate_dark),
        ("basin_bed", basin_bed),
        ("water_mirror", water_mirror),
        ("water_deep", water_deep),
        ("ripple_silver", ripple_silver),
        ("moon_glow", moon_glow),
        ("silver_frame", silver_frame),
        ("silver_dark", silver_dark),
        ("mirror_bronze", mirror_bronze),
        ("phase_dial", phase_dial),
        ("lotus_stone", lotus_stone),
        ("lantern_frost", lantern_frost),
        ("pedestal_mirror", pedestal_mirror),
        ("preview_pearl", preview_pearl),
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


def add_crescent_arc(
    m: ModelBuilder,
    name: str,
    center: tuple[float, float, float],
    radius: float,
    thick_mid: float,
    thick_tip: float,
    start_deg: float,
    end_deg: float,
    mat: str,
    accent_mat: str | None = None,
    plane: str = "XY",
):
    """Smooth crescent horn / mirror arch using two joined Bezier arcs."""
    cx, cy, cz = center
    mid_deg = (start_deg + end_deg) * 0.5
    def pt(deg: float, rad: float):
        a = math.radians(deg)
        if plane == "XY":
            return (cx + math.cos(a) * rad, cy + math.sin(a) * rad, cz)
        return (cx + math.sin(a) * rad, cy, cz + math.cos(a) * rad)

    p0 = pt(start_deg, radius)
    pm = pt(mid_deg, radius)
    p1 = pt(end_deg, radius)
    # Control points pushed outward to approximate circular arc
    half_span = math.radians(abs(end_deg - start_deg) * 0.25)
    ctrl_r = radius / max(0.5, math.cos(half_span))
    c0 = pt((start_deg + mid_deg) * 0.5, ctrl_r)
    c1 = pt((mid_deg + end_deg) * 0.5, ctrl_r)

    m.bezier_tube_mesh(f"{name}_a", p0, c0, pm, thick_tip, (thick_tip + thick_mid) * 0.55, thick_mid, segments=8, sides=6, mat=mat, accent_mat=accent_mat, jitter_amp=0.0, cap_ends=True)
    m.bezier_tube_mesh(f"{name}_b", pm, c1, p1, thick_mid, (thick_tip + thick_mid) * 0.55, thick_tip, segments=8, sides=6, mat=mat, accent_mat=accent_mat, jitter_amp=0.0, cap_ends=True)


def add_floating_water_pedestal(
    m: ModelBuilder,
    idx: int,
    pos: tuple[float, float, float],
    basin_y: float,
):
    """Lotus-rimmed moonstone offering pedestal rising from the still-water basin."""
    px, py, pz = pos
    ped_h = py - 5.2 - basin_y
    rings = [
        (0.0, 6.8),
        (2.0, 5.8),
        (ped_h * 0.35, 3.8),
        (ped_h * 0.72, 4.4),
        (ped_h - 2.2, 6.4),
        (ped_h, 6.8),
    ]
    mats = ["slate_dark", "slate_blue", "lotus_stone", "silver_dark", "moonstone_pale"]
    m.profile_mesh(
        f"pedestal_{idx}_lotus_base",
        (px, basin_y, pz),
        8,
        rings,
        mats,
        caps=("slate_dark", "pedestal_mirror"),
    )
    # Delicate silver mirror rim
    add_ring_band(m, f"pedestal_{idx}_silver_rim", (px, basin_y + ped_h + 0.6, pz), 6.2, 1.1, 1.3, 8, "silver_frame", "silver_dark")
    # Four moon-petal accents
    for k in range(4):
        ang = k * math.pi * 0.5
        m.cube(
            f"pedestal_{idx}_petal_{k}",
            (px + math.sin(ang) * 6.5, basin_y + ped_h - 0.6, pz + math.cos(ang) * 6.5),
            (2.2, 1.4, 1.1),
            "moonstone_pale",
            top_mat="silver_frame",
            rotation=(18.0, math.degrees(ang), 0.0),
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
# 3. Tier 0 — 映月浅镜盘 (0 pedestals, ~4.4 x 4.4 x 3.8 blocks)
# ---------------------------------------------------------------------------
def build_tier_0(atlas_b64: str) -> tuple[dict, list[tuple[float, float, float]]]:
    m = ModelBuilder("tsukikage_circle_tier_0", NS, UV_MAP)
    slots: list[tuple[float, float, float]] = []

    m.push_group("root", (0, 0, 0))

    # --- Static body ---
    m.push_group("static_body", (0, 0, 0))

    # Low tranquil 12-sided stone water basin (~34u radius -> ~4.25 blocks across)
    m.profile_mesh(
        "t0_basin_outer",
        (0, 0, 0),
        12,
        [
            (0.0, 34.0),
            (4.0, 33.2),
            (6.5, 31.8),
            (8.5, 32.6),
            (9.5, 31.2),
        ],
        ["slate_dark", "slate_blue", "moonstone_pale", "silver_dark"],
        caps=("slate_dark", "basin_bed"),
    )

    # Raised basin lip ring framing the still water
    add_ring_band(m, "t0_basin_lip", (0, 10.6, 0), 30.2, 3.0, 2.4, 12, "moonstone_pale", "silver_frame")

    # Mirror-still water surface disc clearly visible above basin floor (y=9.6..10.1)
    m.profile_mesh(
        "t0_water_surface",
        (0, 9.6, 0),
        16,
        [(0.0, 28.8), (0.5, 28.8)],
        ["water_deep"],
        caps=(None, "water_mirror"),
    )

    # Eight tiny silver moon-phase studs around basin lip
    for k in range(8):
        ang = k * math.tau / 8.0
        r = 30.2
        m.cube(
            f"t0_phase_stud_{k}",
            (math.sin(ang) * r, 12.1, math.cos(ang) * r),
            (1.6, 0.9, 1.6),
            "silver_frame" if k % 2 == 0 else "moon_glow",
            rotation=(0.0, math.degrees(ang), 0.0),
        )

    # Front (+Z) serene moonstone stepping bridge into core seat
    m.sloped_ramp_mesh(
        "t0_front_step",
        (0, 0, 35.0),
        14.0,
        9.0,
        1.0,
        10.6,
        direction="+Z",
        top_mat="moonstone_pale",
        side_mat="slate_blue",
    )
    m.cube(
        "t0_bridge_slab",
        (0, 10.4, 19.5),
        (11.0, 2.0, 22.0),
        "slate_blue",
        top_mat="moonstone_pale",
    )
    for side in (-1, 1):
        m.cube(
            f"t0_bridge_trim_{'e' if side > 0 else 'w'}",
            (side * 5.8, 11.0, 19.5),
            (0.9, 1.4, 22.0),
            "silver_frame",
        )

    # Central core reflection dais (low, unobtrusive, core anchor 0,0,0 reachable from front bridge)
    m.profile_mesh(
        "t0_core_seat",
        (0, 9.6, 0),
        8,
        [
            (0.0, 8.8),
            (2.2, 7.6),
            (4.2, 8.2),
            (5.2, 7.4),
        ],
        ["slate_blue", "silver_dark", "moonstone_pale"],
        caps=("slate_dark", "phase_dial"),
    )

    # Iconic North (-Z) semi-submerged antique silver crescent mirror arch seated into twin piers
    for side in (-1, 1):
        m.profile_mesh(
            f"t0_mirror_pier_{'e' if side > 0 else 'w'}",
            (side * 21.0, 9.4, -14.5),
            6,
            [(0.0, 4.0), (6.5, 3.2), (9.0, 3.6)],
            ["slate_blue", "silver_dark"],
            caps=("slate_dark", "silver_frame"),
        )
    # Outer silver crescent arch seated directly into the two piers
    add_crescent_arc(
        m,
        "t0_mirror_arch_outer",
        (0.0, 25.0, -14.5),
        22.5,
        2.1,
        1.4,
        -24.0,
        204.0,
        mat="silver_frame",
        accent_mat="moonstone_pale",
        plane="XY",
    )
    # Inner dark-bronze ancient mirror rim
    add_crescent_arc(
        m,
        "t0_mirror_arch_inner",
        (0.0, 25.0, -14.5),
        18.2,
        1.1,
        0.9,
        -18.0,
        198.0,
        mat="mirror_bronze",
        plane="XY",
    )

    # Two low frost-glow corner moon lanterns on East/West basin rim
    for side in (-1, 1):
        lx, lz = side * 27.5, 8.5
        m.profile_mesh(
            f"t0_lantern_base_{'e' if side > 0 else 'w'}",
            (lx, 11.4, lz),
            6,
            [(0.0, 2.6), (6.0, 1.9), (7.5, 2.5)],
            ["slate_blue", "silver_dark"],
            caps=("slate_dark", "silver_frame"),
        )
        m.crystal_mesh(f"t0_lantern_gem_{'e' if side > 0 else 'w'}", (lx, 21.4, lz), 1.8, 2.6, "lantern_frost", sides=6)

    m.pop_group()  # static_body

    # --- Animated ornaments (idle: serene ripple & gentle moon sway, 10.0s loop) ---
    m.push_group("t0_ripple_inner", (0, 10.3, 0))
    add_ring_band(m, "t0_rip_in_band", (0, 10.3, 0), 13.5, 0.8, 0.35, 20, "ripple_silver", "moon_glow")
    m.pop_group()

    m.push_group("t0_ripple_outer", (0, 10.28, 0))
    add_ring_band(m, "t0_rip_out_band", (0, 10.28, 0), 22.5, 0.75, 0.3, 24, "ripple_silver", "water_mirror")
    m.pop_group()

    # Hanging silver crescent ornament inside north mirror arch
    m.push_group("t0_moon_crescent", (0, 45.0, -14.5))
    m.cube("t0_moon_cord", (0, 41.0, -14.5), (0.6, 8.0, 0.6), "silver_frame")
    add_crescent_arc(m, "t0_moon_pendant", (0.0, 32.5, -14.5), 6.2, 1.4, 0.55, 130.0, 310.0, mat="moon_glow", accent_mat="silver_frame", plane="XY")
    m.crystal_mesh("t0_moon_drop", (0.0, 32.5, -14.5), 1.8, 2.4, "moon_glow", sides=6)
    m.pop_group()

    # Subtle moonlight reflection shimmer on water surface
    m.push_group("t0_reflection_glint", (0, 10.22, -9.5))
    m.profile_mesh(
        "t0_reflect_disc",
        (0, 10.22, -9.5),
        12,
        [(0.0, 4.6), (0.25, 4.6)],
        ["ripple_silver"],
        caps=(None, "moon_glow"),
    )
    m.pop_group()

    m.pop_group()  # root

    idle_len = 10.0
    tracks = {
        "t0_ripple_inner": [
            kf(NS, "scale", 0.0, 0.96, 1.0, 0.96, "t0_ri_s0", "catmullrom"),
            kf(NS, "scale", idle_len * 0.5, 1.05, 1.0, 1.05, "t0_ri_s1", "catmullrom"),
            kf(NS, "scale", idle_len, 0.96, 1.0, 0.96, "t0_ri_s2", "catmullrom"),
            kf(NS, "position", 0.0, 0.0, 0.0, 0.0, "t0_ri_p0", "catmullrom"),
            kf(NS, "position", idle_len * 0.5, 0.0, 0.25, 0.0, "t0_ri_p1", "catmullrom"),
            kf(NS, "position", idle_len, 0.0, 0.0, 0.0, "t0_ri_p2", "catmullrom"),
        ],
        "t0_ripple_outer": [
            kf(NS, "scale", 0.0, 1.03, 1.0, 1.03, "t0_ro_s0", "catmullrom"),
            kf(NS, "scale", idle_len * 0.5, 0.97, 1.0, 0.97, "t0_ro_s1", "catmullrom"),
            kf(NS, "scale", idle_len, 1.03, 1.0, 1.03, "t0_ro_s2", "catmullrom"),
        ],
        "t0_moon_crescent": make_sway_track(NS, "t0_mc", idle_len, amp_x=2.2, amp_z=3.6),
        "t0_reflection_glint": [
            kf(NS, "scale", 0.0, 0.92, 1.0, 0.92, "t0_rg_0", "catmullrom"),
            kf(NS, "scale", idle_len * 0.5, 1.08, 1.0, 1.08, "t0_rg_1", "catmullrom"),
            kf(NS, "scale", idle_len, 0.92, 1.0, 0.92, "t0_rg_2", "catmullrom"),
        ],
    }

    doc = make_bbmodel_doc(m, ATLAS_NAME, atlas_b64, [{"name": "idle", "length": idle_len, "tracks": tracks}])
    verify_and_fix_winding(doc, "Tsukikage T0")
    return doc, slots


# ---------------------------------------------------------------------------
# 4. Tier 1 — 澄泓月影水镜 (4 pedestals, ~7.6 x 7.6 x 6.2 blocks)
# ---------------------------------------------------------------------------
def build_tier_1(atlas_b64: str) -> tuple[dict, list[tuple[float, float, float]]]:
    m = ModelBuilder("tsukikage_circle_tier_1", NS, UV_MAP)

    # 4 floating lotus water-mirror pedestals at diagonals (NW, NE, SW, SE)
    # Offering item center y=24.0, rising from basin floor y=8.5
    slot_coords = [
        (-33.0, 24.0, -33.0),  # slot_0: NW
        ( 33.0, 24.0, -33.0),  # slot_1: NE
        (-33.0, 24.0,  33.0),  # slot_2: SW
        ( 33.0, 24.0,  33.0),  # slot_3: SE
    ]

    m.push_group("root", (0, 0, 0))

    # --- Static body ---
    m.push_group("static_body", (0, 0, 0))

    # Grand 16-sided stepped twilight-slate outer basin (~59u radius -> ~7.4 blocks wide)
    m.profile_mesh(
        "t1_outer_basin",
        (0, 0, 0),
        16,
        [
            (0.0, 59.0),
            (4.5, 57.6),
            (6.5, 55.2),
            (9.5, 56.0),
            (10.8, 54.4),
        ],
        ["slate_dark", "slate_blue", "moonstone_pale", "silver_dark"],
        caps=("slate_dark", "basin_bed"),
    )

    # Walkable outer moonstone rim ring
    add_ring_band(m, "t1_outer_rim", (0, 11.8, 0), 52.8, 4.6, 2.6, 16, "moonstone_pale", "silver_frame")

    # Outer still-water surface clearly visible above basin bed (y=10.9..11.35)
    m.profile_mesh(
        "t1_outer_water",
        (0, 10.9, 0),
        20,
        [(0.0, 50.6), (0.45, 50.6)],
        ["water_deep"],
        caps=(None, "water_deep"),
    )

    # Inner elevated mirror-water basin (gentle 2-tier water mirror cascade)
    m.profile_mesh(
        "t1_inner_basin",
        (0, 10.9, 0),
        16,
        [
            (0.0, 27.5),
            (2.2, 26.2),
            (3.4, 26.8),
        ],
        ["slate_blue", "silver_frame"],
        caps=(None, "water_mirror"),
    )
    add_ring_band(m, "t1_inner_rim", (0, 14.4, 0), 26.2, 2.0, 1.4, 16, "silver_frame", "moonstone_pale")

    # Front (+Z) grand stepped stone bridge into core seat
    m.sloped_ramp_mesh(
        "t1_front_stair",
        (0, 0, 59.5),
        20.0,
        11.0,
        1.0,
        12.4,
        direction="+Z",
        top_mat="moonstone_pale",
        side_mat="slate_blue",
    )
    m.cube(
        "t1_front_bridge",
        (0, 12.2, 34.0),
        (14.0, 2.2, 42.0),
        "slate_blue",
        top_mat="moonstone_pale",
    )
    m.sloped_ramp_mesh(
        "t1_inner_step",
        (0, 12.8, 23.5),
        12.0,
        6.5,
        0.5,
        2.4,
        direction="+Z",
        top_mat="moonstone_pale",
        side_mat="silver_dark",
    )
    for side in (-1, 1):
        m.cube(
            f"t1_front_rail_{'e' if side > 0 else 'w'}",
            (side * 7.4, 13.4, 36.0),
            (1.1, 1.6, 36.0),
            "silver_frame",
        )

    # Four diagonal stepping stone walkways cleanly joining outer rim to each floating pedestal
    for idx, (sx, _, sz) in enumerate(slot_coords):
        ang = math.atan2(sx, sz)
        # Walk slab from pedestal outward to inner edge of outer rim (no overhang)
        wx, wz = sx * 1.07, sz * 1.07
        m.cube(
            f"t1_ped_walk_{idx}",
            (wx, 11.7, wz),
            (7.5, 1.8, 13.0),
            "slate_blue",
            top_mat="moonstone_pale",
            rotation=(0.0, math.degrees(ang), 0.0),
        )
        # Short inner stepping stone toward inner basin
        ix, iz = sx * 0.72, sz * 0.72
        m.cube(
            f"t1_ped_step_in_{idx}",
            (ix, 11.7, iz),
            (6.5, 1.8, 12.0),
            "lotus_stone",
            top_mat="moonstone_pale",
            rotation=(0.0, math.degrees(ang), 0.0),
        )

    # Central core reflection dais (y=14.1..20.1, core anchor 0,0,0 reachable from front bridge)
    m.profile_mesh(
        "t1_core_seat",
        (0, 14.1, 0),
        8,
        [
            (0.0, 9.6),
            (2.2, 8.2),
            (4.8, 8.8),
            (6.0, 7.8),
        ],
        ["slate_blue", "silver_dark", "moonstone_pale"],
        caps=("slate_dark", "phase_dial"),
    )

    # Monumental North (-Z) Twin-Arc Ancient Moon-Mirror Gate
    for side in (-1, 1):
        # Twin stepped pillars rising out of the north pool
        m.profile_mesh(
            f"t1_gate_pillar_{'e' if side > 0 else 'w'}",
            (side * 34.0, 10.5, -24.0),
            8,
            [(0.0, 5.4), (10.0, 4.2), (14.5, 4.8), (17.5, 3.8)],
            ["slate_blue", "lotus_stone", "silver_dark"],
            caps=("slate_dark", "silver_frame"),
        )
        # Side crescent water-spill ornament on East/West rim
        m.profile_mesh(
            f"t1_side_lantern_pier_{'e' if side > 0 else 'w'}",
            (side * 51.5, 12.8, 0.0),
            6,
            [(0.0, 3.6), (11.0, 2.6), (13.0, 3.2)],
            ["slate_blue", "silver_dark"],
            caps=("slate_dark", "silver_frame"),
        )
        m.crystal_mesh(
            f"t1_side_lantern_gem_{'e' if side > 0 else 'w'}",
            (side * 51.5, 29.0, 0.0),
            2.4,
            3.6,
            "lantern_frost",
            sides=6,
        )
        add_crescent_arc(
            m,
            f"t1_side_crescent_{'e' if side > 0 else 'w'}",
            (side * 51.5, 29.0, 0.0),
            6.8,
            1.1,
            0.5,
            -60.0 if side > 0 else 120.0,
            60.0 if side > 0 else 240.0,
            mat="silver_frame",
            plane="XY",
        )

    # Outer monumental silver mirror gate arch seated solidly into the twin pillars
    add_crescent_arc(
        m,
        "t1_mirror_gate_outer_w",
        (0.0, 46.0, -24.0),
        36.0,
        2.6,
        1.5,
        104.0,
        216.0,
        mat="silver_frame",
        accent_mat="moonstone_pale",
        plane="XY",
    )
    add_crescent_arc(
        m,
        "t1_mirror_gate_outer_e",
        (0.0, 46.0, -24.0),
        36.0,
        2.6,
        1.5,
        -36.0,
        76.0,
        mat="silver_frame",
        accent_mat="moonstone_pale",
        plane="XY",
    )
    # Inner bronze cloud-mirror ring
    add_crescent_arc(
        m,
        "t1_mirror_gate_inner",
        (0.0, 46.0, -24.0),
        27.8,
        1.5,
        1.0,
        -24.0,
        204.0,
        mat="mirror_bronze",
        accent_mat="silver_frame",
        plane="XY",
    )
    # Two graceful flanking curved buttresses anchoring north mirror gate into outer rim
    for side in (-1, 1):
        m.bezier_tube_mesh(
            f"t1_gate_buttress_{'e' if side > 0 else 'w'}",
            (side * 49.0, 12.8, -18.0),
            (side * 44.0, 38.0, -22.0),
            (side * 32.0, 54.0, -24.0),
            2.2,
            1.6,
            1.2,
            segments=10,
            sides=6,
            mat="lotus_stone",
            accent_mat="silver_frame",
            jitter_amp=0.0,
            cap_ends=True,
        )

    # Four floating lotus pedestals
    for idx, spos in enumerate(slot_coords):
        add_floating_water_pedestal(m, idx, spos, basin_y=10.8)

    m.pop_group()  # static_body

    # --- Animated ornaments (idle: 12.0s tranquil ripples, phase dial, suspended mirror) ---
    m.push_group("t1_ripple_ring_0", (0, 14.55, 0))
    add_ring_band(m, "t1_rip0", (0, 14.55, 0), 15.5, 0.8, 0.35, 24, "ripple_silver", "moon_glow")
    m.pop_group()

    m.push_group("t1_ripple_ring_1", (0, 11.52, 0))
    add_ring_band(m, "t1_rip1", (0, 11.52, 0), 34.0, 0.85, 0.35, 28, "ripple_silver", "water_mirror")
    m.pop_group()

    m.push_group("t1_ripple_ring_2", (0, 11.5, 0))
    add_ring_band(m, "t1_rip2", (0, 11.5, 0), 44.5, 0.8, 0.3, 32, "ripple_silver", "water_deep")
    m.pop_group()

    # Slow rotating moon-phase silver刻度环 hovering just above inner water mirror
    m.push_group("t1_moon_phase_ring", (0, 15.5, 0))
    add_ring_band(m, "t1_phase_band", (0, 15.5, 0), 21.5, 1.0, 0.55, 24, "silver_frame", "ripple_silver")
    for k in range(8):
        ang = k * math.tau / 8.0
        m.crystal_mesh(
            f"t1_phase_pip_{k}",
            (math.sin(ang) * 21.5, 16.1, math.cos(ang) * 21.5),
            1.1 if k % 2 == 0 else 0.8,
            1.3 if k % 2 == 0 else 0.9,
            "moon_glow" if k % 2 == 0 else "silver_frame",
            sides=6,
        )
    m.pop_group()

    # Suspended inner silver mirror ring inside the north moon gate
    m.push_group("t1_mirror_frame_inner", (0, 50.0, -24.0))
    add_ring_band(m, "t1_susp_ring", (0, 50.0, -24.0), 15.5, 1.4, 1.6, 20, "silver_frame", "moon_glow", rotation=(90.0, 0.0, 0.0))
    add_crescent_arc(m, "t1_susp_crescent", (0.0, 50.0, -24.0), 11.2, 1.5, 0.6, 135.0, 315.0, mat="moon_glow", accent_mat="silver_frame", plane="XY")
    m.pop_group()

    # Floating tranquil moon pearl orb at center of the north mirror gate
    m.push_group("t1_moon_orb", (0, 50.0, -24.0))
    m.crystal_mesh("t1_orb_outer", (0, 50.0, -24.0), 4.2, 5.2, "lantern_frost", sides=8)
    m.crystal_mesh("t1_orb_core", (0, 50.0, -24.0), 2.4, 3.0, "moon_glow", sides=6)
    m.pop_group()

    # Preview offering groups (strictly named slot_0..slot_3, containing preview_item_*)
    for idx, spos in enumerate(slot_coords):
        m.push_group(f"slot_{idx}", spos)
        add_preview_tool(m, "token", idx, spos, "preview_pearl", "silver_dark", "moon_glow")
        m.pop_group()

    m.pop_group()  # root

    idle_len = 12.0
    tracks = {
        "t1_ripple_ring_0": [
            kf(NS, "scale", 0.0, 0.96, 1.0, 0.96, "t1_r0_s0", "catmullrom"),
            kf(NS, "scale", idle_len * 0.5, 1.05, 1.0, 1.05, "t1_r0_s1", "catmullrom"),
            kf(NS, "scale", idle_len, 0.96, 1.0, 0.96, "t1_r0_s2", "catmullrom"),
        ],
        "t1_ripple_ring_1": [
            kf(NS, "scale", 0.0, 1.03, 1.0, 1.03, "t1_r1_s0", "catmullrom"),
            kf(NS, "scale", idle_len * 0.5, 0.97, 1.0, 0.97, "t1_r1_s1", "catmullrom"),
            kf(NS, "scale", idle_len, 1.03, 1.0, 1.03, "t1_r1_s2", "catmullrom"),
        ],
        "t1_ripple_ring_2": [
            kf(NS, "scale", 0.0, 0.98, 1.0, 0.98, "t1_r2_s0", "catmullrom"),
            kf(NS, "scale", idle_len * 0.5, 1.03, 1.0, 1.03, "t1_r2_s1", "catmullrom"),
            kf(NS, "scale", idle_len, 0.98, 1.0, 0.98, "t1_r2_s2", "catmullrom"),
        ],
        "t1_moon_phase_ring": [
            kf(NS, "rotation", 0.0, 0.0, 0.0, 0.0, "t1_mp_0", "linear"),
            kf(NS, "rotation", idle_len, 0.0, -360.0, 0.0, "t1_mp_1", "linear"),
        ],
        "t1_mirror_frame_inner": make_sway_track(NS, "t1_mf", idle_len, amp_x=2.8, amp_z=3.8),
        "t1_moon_orb": make_float_spin_track(NS, "t1_mo", idle_len, bob=1.8, spin_deg=360.0),
    }
    for idx in range(len(slot_coords)):
        tracks[f"slot_{idx}"] = make_slot_idle_track(NS, f"t1_s{idx}", idle_len, bob=1.1, phase_idx=idx)

    doc = make_bbmodel_doc(m, ATLAS_NAME, atlas_b64, [{"name": "idle", "length": idle_len, "tracks": tracks}])
    verify_and_fix_winding(doc, "Tsukikage T1")
    return doc, slot_coords


# ---------------------------------------------------------------------------
# 5. 2-Tier Slot Map & 1:1 Lineup Builders
# ---------------------------------------------------------------------------
def render_slot_map_2tier(all_stats: dict, out_path: Path):
    cw, ch = 440, 440
    sheet = Image.new("RGB", (cw * 2 + 8, ch + 46), (16, 22, 34))
    draw_all = ImageDraw.Draw(sheet)
    draw_all.text((16, 12), "Tsukikage Circle (gensokyou:tsukikage_circle) | Slot & Footprint Map (T0 / T1)", fill=(208, 230, 252), font_size=16)

    tier_meta = [
        ("tier_0", "T0: Shallow Moon Basin (0 slots)", []),
        ("tier_1", "T1: Mirror-Water Sanctuary (4 slots)", ["NW", "NE", "SW", "SE"]),
    ]

    for idx, (tkey, title, labels) in enumerate(tier_meta):
        st = all_stats[tkey]
        tile = Image.new("RGB", (cw, ch), (22, 30, 44))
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
                d.line([(gx, 0), (gx, ch)], fill=(34, 46, 66), width=1)
            if 0 <= gy < ch:
                d.line([(0, gy), (cw, gy)], fill=(34, 46, 66), width=1)

        d.rectangle([ox + lo_x * sc, oy + lo_z * sc, ox + hi_x * sc, oy + hi_z * sc], outline=(136, 186, 236), width=2)
        d.ellipse([ox - 7, oy - 7, ox + 7, oy + 7], fill=(168, 214, 252), outline=(240, 248, 255), width=2)
        d.text((ox - 30, oy - 22), "Core(0,0)", fill=(214, 236, 255), font_size=11)

        d.line([(ox, oy + 14), (ox, ch - 24)], fill=(124, 192, 242), width=2)
        d.text((ox - 30, ch - 22), "+Z Front", fill=(162, 218, 255), font_size=12)

        for si, (sx, sy, sz) in enumerate(st["slots"]):
            px, py = int(ox + sx * sc), int(oy + sz * sc)
            d.ellipse([px - 11, py - 11, px + 11, py + 11], fill=(138, 198, 244), outline=(242, 250, 255), width=2)
            d.text((px - 3, py - 7), str(si), fill=(18, 26, 40), font_size=11)
            d.text((px + 13, py - 7), f"slot_{si} ({labels[si]})", fill=(208, 232, 252), font_size=11)

        if not st["slots"]:
            d.text((16, ch - 46), "No offering pedestals (hard constraint: 0 slots)", fill=(164, 194, 224), font_size=12)

        cb = st["clearance_blocks"]
        d.text((12, 10), f"{title}  [{cb[0]}x{cb[2]}x{cb[1]} blk]", fill=(216, 236, 255), font_size=13)
        sheet.paste(tile, (idx * (cw + 4) + 2, 42))

    sheet.save(out_path)


def build_lineup_2tier(docs: list[dict], atlas: np.ndarray, atlas_b64: str):
    offsets = [-72.0, 56.0]
    all_faces = []
    lineup_builder = ModelBuilder("tsukikage_circle_all_tiers_lineup", NS, {})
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
    (OUT_DIR / "tsukikage_circle_all_tiers_lineup.bbmodel").write_text(
        json.dumps(lineup_doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8"
    )

    bg = (16, 22, 34)
    v_iso = render_view(all_faces, atlas, 960, 460, (0.0, 36.0, 0.0), 175.0, 28.0, 20.0, "Tsukikage Circle | T0 & T1 1:1 Lineup (3/4 View)", bg)
    v_front = render_view(all_faces, atlas, 960, 380, (0.0, 36.0, 0.0), 170.0, 0.0, 8.0, "Tsukikage Circle | T0 & T1 Front Elevation (+Z)", bg)
    pano = Image.new("RGB", (960, 844), (30, 40, 56))
    pano.paste(v_iso, (0, 0))
    pano.paste(v_front, (0, 464))
    pano.save(OUT_DIR / "lineup_preview.png")


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    atlas, atlas_b64 = generate_atlas()
    bg = (16, 22, 34)

    doc0, slots0 = build_tier_0(atlas_b64)
    doc1, slots1 = build_tier_1(atlas_b64)

    (OUT_DIR / "tsukikage_circle_tier_0.bbmodel").write_text(
        json.dumps(doc0, ensure_ascii=False, separators=(",", ":")), encoding="utf-8"
    )
    (OUT_DIR / "tsukikage_circle_tier_1.bbmodel").write_text(
        json.dumps(doc1, ensure_ascii=False, separators=(",", ":")), encoding="utf-8"
    )

    stats = {
        "tier_0": compute_stats(doc0, slots0),
        "tier_1": compute_stats(doc1, slots1),
    }
    (OUT_DIR / "stats.json").write_text(json.dumps(stats, ensure_ascii=False, indent=2), encoding="utf-8")

    render_5in1_sheet(doc0, atlas, stats["tier_0"], "Tsukikage Circle T0 (0 slots)", OUT_DIR / "preview_tier_0.png", bg)
    render_5in1_sheet(doc1, atlas, stats["tier_1"], "Tsukikage Circle T1 (4 slots)", OUT_DIR / "preview_tier_1.png", bg)
    render_slot_map_2tier(stats, OUT_DIR / "slot_map.png")
    build_lineup_2tier([doc0, doc1], atlas, atlas_b64)

    print("Tsukikage Circle assets generated successfully:")
    for tk, st in stats.items():
        print(f"  {tk}: size={st['static_size_blocks']} blk, clearance={st['clearance_blocks']}, quads={st['total_quads']} (static {st['static_quads']} / anim {st['dynamic_quads']}), slots={st['pedestal_count']}")


if __name__ == "__main__":
    main()
