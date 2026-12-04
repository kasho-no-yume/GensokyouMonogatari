"""Build Blockbench models, shared texture atlas, preview sheets, slot map,
and 1:1 tier lineup for Kanayamahiko Forge (gensokyou:kanayamahiko_circle).

Tiers & pedestal counts (strictly preserved):
  - T0: Tatara Hearth (8 slots)
  - T1: Twin-Bellows Copper Forge (16 slots)
  - T2: Kanayamahiko Grand Tatara Hall (32 slots: 16 ground + 16 upper gallery)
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

ROOT = Path(__file__).resolve().parent.parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from _bbmodel_kit import (
    TEX_SIZE,
    ModelBuilder,
    build_lineup_and_preview,
    clamp_rgb,
    compute_stats,
    hash2,
    kf,
    make_bbmodel_doc,
    make_sway_track,
    render_5in1_sheet,
    render_slot_map,
)
from _mesh_winding import outward_mesh

OUT_DIR = Path(__file__).resolve().parent
NS = "kanayamahiko_forge"
ATLAS_FILENAME = "kanayamahiko_atlas.png"

# 4x4 grid of 64x64 tiles inside a 256x256 atlas
TILE_GRID = {
    "slate_dark": (0, 0),
    "slate_tile": (1, 0),
    "basalt_hearth": (2, 0),
    "iron_forged": (3, 0),
    "copper_aged": (0, 1),
    "copper_bright": (1, 1),
    "copper_verdigris": (2, 1),
    "gold_trim": (3, 1),
    "timber_charred": (0, 2),
    "timber_warm": (1, 2),
    "roof_tile": (2, 2),
    "bellows_leather": (3, 2),
    "ember_dormant": (0, 3),
    "offering_tray": (1, 3),
    "preview_ore": (2, 3),
    "preview_ingot": (3, 3),
}

UV_MAP: dict[str, tuple[int, int, int, int]] = {
    name: (gx * 64 + 2, gy * 64 + 2, gx * 64 + 62, gy * 64 + 62)
    for name, (gx, gy) in TILE_GRID.items()
}


def build_atlas() -> tuple[np.ndarray, str]:
    arr = np.zeros((TEX_SIZE, TEX_SIZE, 4), dtype=np.uint8)

    def fill_tile(name: str, fn):
        gx, gy = TILE_GRID[name]
        ox, oy = gx * 64, gy * 64
        for ly in range(64):
            for lx in range(64):
                arr[oy + ly, ox + lx] = fn(lx, ly)

    def n2(x: int, y: int, seed: int) -> float:
        return hash2(x, y, seed) - 0.5

    # 0,0 slate_dark: chiseled dark deepslate masonry
    def tx_slate_dark(x, y):
        seam = (y % 16 == 0) or ((x + (y // 16) * 16) % 32 == 0)
        b = 46 + n2(x // 2, y // 2, 11) * 14 + n2(x, y, 13) * 6
        if seam:
            b -= 14
        return clamp_rgb(b * 0.92, b * 0.97, b * 1.12)

    # 1,0 slate_tile: lighter walkable forge flagstones
    def tx_slate_tile(x, y):
        seam = (x % 16 == 0) or (y % 16 == 0)
        bevel = (x % 16 == 1) or (y % 16 == 1)
        b = 72 + n2(x // 2, y // 2, 21) * 12 + n2(x, y, 23) * 6
        if seam:
            b -= 20
        elif bevel:
            b += 9
        return clamp_rgb(b * 0.94, b * 0.98, b * 1.08)

    # 2,0 basalt_hearth: refractory kiln basalt with subtle heat striations
    def tx_basalt_hearth(x, y):
        band = math.sin(y * 0.35 + n2(x // 4, y // 4, 31) * 2.5) * 6
        b = 40 + band + n2(x // 2, y // 2, 33) * 12 + n2(x, y, 37) * 7
        warm = max(0.0, n2(x // 3, y // 3, 39)) * 12
        return clamp_rgb(b + warm, b * 0.96, b * 0.98)

    # 3,0 iron_forged: hammered dark wrought iron
    def tx_iron_forged(x, y):
        hammer = math.sin((x * 0.55) + math.cos(y * 0.55) * 1.6) * 5
        b = 58 + hammer + n2(x // 2, y // 2, 41) * 12 + n2(x, y, 43) * 8
        return clamp_rgb(b * 0.96, b * 0.98, b * 1.04)

    # 0,1 copper_aged: riveted weathered forge copper
    def tx_copper_aged(x, y):
        rivet = (x % 16 in (3, 4) and y % 16 in (3, 4))
        edge = (y < 4 or y > 59)
        v = n2(x // 2, y // 2, 51) * 20 + n2(x, y, 53) * 8
        r, g, b = 176 + v, 96 + v * 0.7, 64 + v * 0.5
        if rivet:
            r, g, b = r + 32, g + 26, b + 18
        elif edge:
            r, g, b = r - 24, g - 16, b - 12
        return clamp_rgb(r, g, b)

    # 1,1 copper_bright: burnished copper trim & bells
    def tx_copper_bright(x, y):
        sheen = math.sin((x + y) * 0.14) * 14
        v = n2(x // 2, y // 2, 61) * 12 + sheen
        return clamp_rgb(218 + v, 134 + v * 0.75, 84 + v * 0.5)

    # 2,1 copper_verdigris: oxidized patina copper for ridges & accents
    def tx_copper_verdigris(x, y):
        v = n2(x // 2, y // 2, 71) * 18 + n2(x, y, 73) * 8
        streak = math.sin(x * 0.3 + y * 0.08) * 7
        return clamp_rgb(78 + v * 0.6, 152 + v + streak, 134 + v * 0.9 + streak)

    # 3,1 gold_trim: sacred Kanayamahiko gilt ornament
    def tx_gold_trim(x, y):
        motif = ((x % 16 in (7, 8)) or (y % 16 in (7, 8))) and ((x // 16 + y // 16) % 2 == 0)
        sheen = math.sin((x - y) * 0.16) * 12
        v = n2(x // 2, y // 2, 81) * 14 + sheen
        r, g, b = 216 + v, 172 + v * 0.85, 72 + v * 0.45
        if motif:
            r, g, b = r - 28, g - 24, b - 14
        return clamp_rgb(r, g, b)

    # 0,2 timber_charred: yakisugi dark cedar pillars & beams
    def tx_timber_charred(x, y):
        grain = math.sin(x * 0.65 + n2(x // 4, y // 8, 91) * 3.0) * 7
        v = grain + n2(x, y // 3, 93) * 10
        return clamp_rgb(64 + v, 46 + v * 0.75, 36 + v * 0.6)

    # 1,2 timber_warm: warm hinoki planks for gallery decking
    def tx_timber_warm(x, y):
        plank = (y % 16 == 0)
        grain = math.sin(x * 0.25 + y * 0.05) * 6 + n2(x // 3, y, 101) * 10
        r, g, b = 128 + grain, 88 + grain * 0.75, 58 + grain * 0.55
        if plank:
            r, g, b = r - 28, g - 22, b - 16
        return clamp_rgb(r, g, b)

    # 2,2 roof_tile: Japanese kawara fluted dark ceramic/copper tiles
    def tx_roof_tile(x, y):
        flute = math.sin(x * math.pi / 4.0) * 14
        row = (y % 12 == 0)
        v = flute + n2(x // 2, y // 2, 111) * 8
        b = 54 + v - (15 if row else 0)
        return clamp_rgb(b * 0.88, b * 0.96, b * 1.12)

    # 3,2 bellows_leather: pleated dark brown bellows hide
    def tx_bellows_leather(x, y):
        pleat = math.sin(y * math.pi / 4.0) * 18
        v = pleat + n2(x // 2, y // 2, 121) * 10
        return clamp_rgb(108 + v, 68 + v * 0.7, 44 + v * 0.5)

    # 0,3 ember_dormant: restrained resting charcoal bed (NOT active roaring flame!)
    def tx_ember_dormant(x, y):
        crack = hash2(x // 4, y // 4, 131)
        coal = 28 + n2(x // 2, y // 2, 133) * 12
        if crack > 0.78:
            # subtle deep red-orange resting coal seam (below emissive roaring threshold)
            t = (crack - 0.78) / 0.22
            return clamp_rgb(125 + 65 * t, 42 + 32 * t, 18 + 8 * t)
        return clamp_rgb(coal + 6, coal * 0.85, coal * 0.82)

    # 1,3 offering_tray: forged iron offering plate with copper border & anvil cross
    def tx_offering_tray(x, y):
        border = (x < 6 or x >= 58 or y < 6 or y >= 58)
        inner_ring = (6 <= x < 9 or 55 <= x < 58 or 6 <= y < 9 or 55 <= y < 58)
        cross = (abs(x - 31.5) < 2.2 and 16 <= y <= 48) or (abs(y - 31.5) < 2.2 and 16 <= x <= 48)
        v = n2(x // 2, y // 2, 141) * 10
        if border:
            return clamp_rgb(174 + v, 98 + v * 0.7, 64 + v * 0.5)
        if inner_ring:
            return clamp_rgb(44 + v, 42 + v, 46 + v)
        if cross:
            return clamp_rgb(126 + v, 88 + v * 0.7, 64 + v * 0.5)
        return clamp_rgb(66 + v, 68 + v, 74 + v)

    # 2,3 preview_ore: raw iron/copper ore chunk for preview offerings
    def tx_preview_ore(x, y):
        vein = hash2(x // 5, y // 5, 151)
        v = n2(x // 2, y // 2, 153) * 14
        if vein > 0.74:
            return clamp_rgb(208 + v, 128 + v * 0.7, 78 + v * 0.5)
        if vein < 0.14:
            return clamp_rgb(218 + v, 182 + v * 0.8, 92 + v * 0.5)
        b = 88 + v
        return clamp_rgb(b * 0.96, b * 0.96, b * 1.02)

    # 3,3 preview_ingot: forged copper/iron bar for preview offerings
    def tx_preview_ingot(x, y):
        bevel = (x < 5 or x > 58 or y < 5 or y > 58)
        sheen = math.sin((x + y * 0.6) * 0.15) * 14
        v = n2(x // 2, y // 2, 161) * 10 + sheen
        r, g, b = 212 + v, 126 + v * 0.7, 74 + v * 0.5
        if bevel:
            r, g, b = r - 30, g - 20, b - 14
        return clamp_rgb(r, g, b)

    fill_tile("slate_dark", tx_slate_dark)
    fill_tile("slate_tile", tx_slate_tile)
    fill_tile("basalt_hearth", tx_basalt_hearth)
    fill_tile("iron_forged", tx_iron_forged)
    fill_tile("copper_aged", tx_copper_aged)
    fill_tile("copper_bright", tx_copper_bright)
    fill_tile("copper_verdigris", tx_copper_verdigris)
    fill_tile("gold_trim", tx_gold_trim)
    fill_tile("timber_charred", tx_timber_charred)
    fill_tile("timber_warm", tx_timber_warm)
    fill_tile("roof_tile", tx_roof_tile)
    fill_tile("bellows_leather", tx_bellows_leather)
    fill_tile("ember_dormant", tx_ember_dormant)
    fill_tile("offering_tray", tx_offering_tray)
    fill_tile("preview_ore", tx_preview_ore)
    fill_tile("preview_ingot", tx_preview_ingot)

    img = Image.fromarray(arr, mode="RGBA")
    img.save(OUT_DIR / ATLAS_FILENAME)
    buf = io.BytesIO()
    img.save(buf, format="PNG")
    b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    return arr, b64


def normalize_doc_meshes(doc: dict) -> dict:
    """Validate and enforce outward face winding on every mesh element."""
    for elem in doc["elements"]:
        if elem.get("type") == "mesh":
            fixed, _report = outward_mesh(elem)
            elem["faces"] = fixed["faces"]
    return doc


# ---------------------------------------------------------------------------
# Reusable forge architectural primitives
# ---------------------------------------------------------------------------

def add_offering_pedestal(
    m: ModelBuilder,
    slot_idx: int,
    pos: tuple[float, float, float],
    base_y: float,
    plate_radius: float = 5.4,
    tier: int = 0,
):
    """Build a sturdy forge offering pedestal & its `slot_i` preview group.

    `pos` = (sx, sy, sz) where `sy` is the item anchor height (~4.5u above tray top).
    """
    sx, sy, sz = pos
    tray_top = sy - 4.5
    ped_h = max(4.0, tray_top - base_y)

    # Pedestal stand (static)
    m.profile_mesh(
        f"ped_stand_{slot_idx}",
        (sx, base_y, sz),
        sides=8,
        rings=[
            (0.0, plate_radius * 0.92),
            (ped_h * 0.25, plate_radius * 0.68),
            (ped_h * 0.78, plate_radius * 0.62),
            (ped_h - 1.6, plate_radius * 0.96),
            (ped_h, plate_radius * 1.02),
        ],
        materials=[
            "slate_dark",
            "basalt_hearth",
            "copper_aged" if tier >= 1 else "iron_forged",
            "copper_bright" if tier >= 2 else "copper_aged",
        ],
        caps=("slate_dark", "offering_tray"),
    )
    # Four corner copper/iron lugs around the tray for clear readability
    lug_r = plate_radius * 0.96
    for k in range(4):
        ang = math.radians(45 + k * 90)
        lx = sx + math.cos(ang) * lug_r
        lz = sz + math.sin(ang) * lug_r
        m.cube(
            f"ped_lug_{slot_idx}_{k}",
            (lx, tray_top - 0.6, lz),
            (1.6, 1.8, 1.6),
            "gold_trim" if tier >= 2 else "copper_aged",
        )

    # Slot group at exact item anchor (holds preview_item_* only; excluded in runtime export)
    m.push_group(f"slot_{slot_idx}", origin=(sx, sy, sz), color=3)
    if slot_idx % 2 == 0:
        # Preview raw ore cluster
        m.cube(
            f"preview_item_ore_a_{slot_idx}",
            (sx - 0.8, sy - 1.4, sz + 0.4),
            (3.4, 3.0, 3.2),
            "preview_ore",
            rotation=(8, 24 + slot_idx * 17, -6),
            origin=(sx, sy, sz),
        )
        m.cube(
            f"preview_item_ore_b_{slot_idx}",
            (sx + 1.3, sy - 1.9, sz - 0.9),
            (2.4, 2.2, 2.4),
            "preview_ore",
            rotation=(-10, -18, 12),
            origin=(sx, sy, sz),
        )
    else:
        # Preview forged ingot pair
        m.cube(
            f"preview_item_ingot_a_{slot_idx}",
            (sx, sy - 2.4, sz - 0.8),
            (5.2, 1.8, 2.2),
            "preview_ingot",
            rotation=(0, 18 + slot_idx * 11, 0),
            origin=(sx, sy, sz),
        )
        m.cube(
            f"preview_item_ingot_b_{slot_idx}",
            (sx + 0.4, sy - 0.8, sz + 0.9),
            (4.8, 1.6, 2.0),
            "copper_bright",
            rotation=(0, -22, 6),
            origin=(sx, sy, sz),
        )
    m.pop_group()


def add_core_altar(m: ModelBuilder, center_xz: tuple[float, float], base_y: float, tier: int):
    """Core interactive focal stone/anvil altar reachable from +Z front."""
    cx, cz = center_xz
    m.profile_mesh(
        "core_anvil_base",
        (cx, base_y, cz),
        sides=8,
        rings=[
            (0.0, 8.2 + tier * 0.8),
            (3.0, 6.2 + tier * 0.6),
            (7.5, 5.4 + tier * 0.5),
            (9.8, 7.6 + tier * 0.8),
            (11.2, 7.8 + tier * 0.8),
        ],
        materials=["slate_dark", "iron_forged", "copper_aged", "gold_trim" if tier >= 1 else "copper_bright"],
        caps=("slate_dark", "iron_forged"),
    )
    # Anvil horn pointing +Z and sacred gilt inlay on top
    m.cube("core_anvil_horn", (cx, base_y + 9.4, cz + 6.5 + tier * 0.5), (4.2, 2.8, 5.5), "iron_forged", "copper_bright")
    m.cube("core_sigil_plate", (cx, base_y + 11.4, cz), (6.0, 0.7, 6.0), "gold_trim" if tier >= 1 else "copper_bright")


def add_bellows_unit(
    m: ModelBuilder,
    tag: str,
    center: tuple[float, float, float],
    yaw_deg: float,
    scale: float = 1.0,
):
    """Japanese tatara box/pleated bellows with animated piston group `bellows_{tag}`."""
    cx, cy, cz = center
    m.push_group(f"bellows_frame_{tag}", origin=(cx, cy, cz), rotation=(0.0, yaw_deg, 0.0))
    # Static hardwood sled & nozzle housing
    m.cube(f"bellows_sled_{tag}", (cx, cy + 1.5 * scale, cz), (11.0 * scale, 3.0 * scale, 15.0 * scale), "timber_charred")
    m.cube(f"bellows_nozzle_{tag}", (cx, cy + 5.5 * scale, cz + 7.2 * scale), (7.5 * scale, 6.0 * scale, 3.2 * scale), "copper_aged")
    m.cube(f"bellows_band_{tag}", (cx, cy + 5.8 * scale, cz + 2.0 * scale), (10.6 * scale, 6.8 * scale, 2.0 * scale), "iron_forged")
    m.pop_group()

    # Animated rear pleated chamber + push handle (slides gently along local Z)
    m.push_group(f"bellows_{tag}", origin=(cx, cy, cz), rotation=(0.0, yaw_deg, 0.0), color=1)
    m.cube(f"bellows_bag_{tag}", (cx, cy + 5.8 * scale, cz - 2.6 * scale), (9.4 * scale, 6.0 * scale, 8.6 * scale), "bellows_leather", "timber_charred")
    m.cube(f"bellows_backplate_{tag}", (cx, cy + 6.0 * scale, cz - 7.4 * scale), (10.4 * scale, 7.2 * scale, 1.8 * scale), "timber_charred", "copper_aged")
    m.cube(f"bellows_rod_{tag}", (cx, cy + 6.0 * scale, cz - 10.5 * scale), (1.8 * scale, 1.8 * scale, 5.2 * scale), "iron_forged")
    m.cube(f"bellows_handle_{tag}", (cx, cy + 6.0 * scale, cz - 13.0 * scale), (7.4 * scale, 2.0 * scale, 1.8 * scale), "timber_warm", "copper_bright")
    m.pop_group()


def make_bellows_track(ns: str, tag: str, length: float, amp: float = 1.8, yaw_deg: float = 0.0, phase_half: bool = False) -> list[dict]:
    """Gentle breathing slide along the bellows' local Z axis."""
    rad = math.radians(yaw_deg)
    dx = math.sin(rad) * amp
    dz = math.cos(rad) * amp
    if phase_half:
        dx, dz = -dx, -dz
    return [
        kf(ns, "position", 0.0, 0.0, 0.0, 0.0, f"{tag}/p0", "catmullrom"),
        kf(ns, "position", length * 0.25, dx, 0.0, dz, f"{tag}/p1", "catmullrom"),
        kf(ns, "position", length * 0.5, 0.0, 0.0, 0.0, f"{tag}/p2", "catmullrom"),
        kf(ns, "position", length * 0.75, -dx, 0.0, -dz, f"{tag}/p3", "catmullrom"),
        kf(ns, "position", length, 0.0, 0.0, 0.0, f"{tag}/p4", "catmullrom"),
    ]


def make_bob_track(ns: str, tag: str, length: float, amp_y: float = 0.7, sway_y_deg: float = 0.0) -> list[dict]:
    """Subtle vertical thermal float (plus optional gentle non-spinning yaw oscillation)."""
    kfs = [
        kf(ns, "position", 0.0, 0.0, 0.0, 0.0, f"{tag}/p0", "catmullrom"),
        kf(ns, "position", length * 0.5, 0.0, amp_y, 0.0, f"{tag}/p1", "catmullrom"),
        kf(ns, "position", length, 0.0, 0.0, 0.0, f"{tag}/p2", "catmullrom"),
    ]
    if abs(sway_y_deg) > 1e-3:
        kfs.extend([
            kf(ns, "rotation", 0.0, 0.0, -sway_y_deg, 0.0, f"{tag}/r0", "catmullrom"),
            kf(ns, "rotation", length * 0.5, 0.0, sway_y_deg, 0.0, f"{tag}/r1", "catmullrom"),
            kf(ns, "rotation", length, 0.0, -sway_y_deg, 0.0, f"{tag}/r2", "catmullrom"),
        ])
    return kfs


def add_gable_roof_half(
    m: ModelBuilder,
    prefix: str,
    center_z: float,
    span_z: float,
    ridge_y: float,
    eave_x: float,
    slope_deg: float,
    side_sign: float,
    thickness: float = 3.2,
    mat: str = "roof_tile",
    trim_mat: str = "copper_verdigris",
    start_x: float = 0.0,
):
    """Single sloped gable roof wing (left or right of ridge) with copper eave trim.

    `start_x` allows cleanly leaving a central chimney cutout while keeping the exact
    same continuous roof plane and eave line as adjacent front/rear sections.
    """
    rad = math.radians(slope_deg)
    run_x = eave_x - start_x
    slope_len = run_x / math.cos(rad)
    mid_x = side_sign * (start_x + run_x * 0.5)
    mid_y = ridge_y - math.tan(rad) * (start_x + run_x * 0.5)
    rot_z = -side_sign * slope_deg
    m.cube(
        f"{prefix}_deck",
        (mid_x, mid_y, center_z),
        (slope_len + (3.0 if start_x == 0.0 else 1.5), thickness, span_z),
        mat,
        mat,
        "timber_charred",
        rotation=(0.0, 0.0, rot_z),
        origin=(mid_x, mid_y, center_z),
    )
    eave_y = ridge_y - math.tan(rad) * eave_x - 0.6
    m.cube(
        f"{prefix}_eave_trim",
        (side_sign * (eave_x + 1.0), eave_y, center_z),
        (2.4, 2.2, span_z + 1.2),
        trim_mat,
        "copper_bright",
        rotation=(0.0, 0.0, rot_z),
    )


# ---------------------------------------------------------------------------
# T0: Tatara Hearth (8 slots)
# ---------------------------------------------------------------------------

def build_t0(atlas_b64: str) -> tuple[dict, list[tuple[float, float, float]], list[str]]:
    m = ModelBuilder("kanayamahiko_t0", NS, UV_MAP)

    # 1. Static masonry plinth & front step
    m.push_group("static_plinth")
    m.profile_mesh(
        "t0_base_oct",
        (0.0, 0.0, 0.0),
        sides=8,
        rings=[(0.0, 37.5), (2.2, 36.2), (4.0, 35.0)],
        materials=["slate_dark", "slate_tile"],
        caps=("slate_dark", "slate_tile"),
    )
    m.sloped_ramp_mesh("t0_front_step", (0.0, 0.0, 34.5), width=20.0, length=8.5, h_low=0.5, h_high=4.0, direction="+Z", top_mat="slate_tile", side_mat="slate_dark")
    # Recessed dormant ember fire channel connecting hearth to core
    m.cube("t0_fire_channel_frame", (0.0, 4.3, -1.0), (10.0, 1.0, 14.0), "slate_dark")
    m.cube("t0_fire_channel_ember", (0.0, 4.6, -1.0), (5.6, 0.7, 11.0), "ember_dormant")
    m.pop_group()

    # 2. Core interactive altar at front center
    m.push_group("static_core")
    add_core_altar(m, (0.0, 6.5), base_y=4.0, tier=0)
    m.pop_group()

    # 3. Central Tatara low furnace body (center slightly back so +Z core is wide open)
    m.push_group("static_furnace")
    fx, fz = 0.0, -10.5
    m.profile_mesh(
        "t0_furnace_body",
        (fx, 4.0, fz),
        sides=8,
        rings=[
            (0.0, 13.8),
            (7.0, 13.0),
            (15.0, 10.6),
            (24.0, 9.2),
            (32.0, 10.2),
            (37.5, 7.6),
            (41.0, 6.8),
        ],
        materials=[
            "slate_dark",
            "basalt_hearth",
            "basalt_hearth",
            "basalt_hearth",
            "copper_aged",
            "iron_forged",
        ],
        caps=("slate_dark", "ember_dormant"),
    )
    # Copper reinforcing bands around belly
    for idx, (hy, hr) in enumerate([(13.5, 11.8), (27.0, 9.9)]):
        m.profile_mesh(
            f"t0_copper_band_{idx}",
            (fx, 4.0 + hy, fz),
            sides=8,
            rings=[(0.0, hr + 0.55), (2.6, hr + 0.55)],
            materials=["copper_bright" if idx == 1 else "copper_aged"],
            caps=("copper_aged", "copper_aged"),
        )
    # Front furnace mouth framing (resting ember inside, iron grate)
    m.cube("t0_mouth_left", (fx - 5.2, 11.5, fz + 11.4), (3.0, 12.0, 4.0), "basalt_hearth", "copper_aged")
    m.cube("t0_mouth_right", (fx + 5.2, 11.5, fz + 11.4), (3.0, 12.0, 4.0), "basalt_hearth", "copper_aged")
    m.cube("t0_mouth_lintel", (fx, 18.2, fz + 11.2), (13.8, 3.2, 4.6), "copper_aged", "copper_bright")
    m.cube("t0_mouth_ember", (fx, 9.5, fz + 10.2), (7.6, 8.2, 2.2), "ember_dormant")
    for gx in (-2.4, 0.0, 2.4):
        m.cube(f"t0_mouth_grate_{gx}", (fx + gx, 11.0, fz + 11.9), (0.9, 10.2, 0.9), "iron_forged")

    # Curved copper blast pipe from bellows to furnace flank
    m.bezier_tube_mesh(
        "t0_blast_pipe",
        p_start=(-16.5, 9.8, -16.0),
        p_mid=(-14.0, 13.5, -11.5),
        p_end=(-9.5, 12.0, -10.5),
        radius_start=2.0,
        radius_mid=1.7,
        radius_end=1.8,
        segments=7,
        sides=6,
        mat="copper_aged",
        accent_mat="copper_bright",
        jitter_amp=0.0,
        cap_ends=True,
    )

    # Timber hammer jib crane on right-rear
    m.cube("t0_jib_post", (18.0, 22.0, -15.5), (3.6, 36.0, 3.6), "timber_charred", "copper_aged")
    m.cube("t0_jib_brace", (15.5, 31.0, -13.0), (2.4, 11.0, 2.4), "timber_charred", rotation=(28, 0, 28))
    m.cube("t0_jib_arm", (13.5, 38.5, -11.5), (12.0, 2.8, 2.8), "timber_charred", "copper_aged", rotation=(0, -35, 0))
    m.pop_group()

    # 4. Animated decorative sub-assemblies (bellows, hanging hammer, chimney cap)
    add_bellows_unit(m, "t0_left", (-20.0, 4.0, -18.5), yaw_deg=55.0, scale=0.88)

    m.push_group("hanging_hammer_0", origin=(9.5, 37.5, -8.2), color=2)
    m.cube("t0_chain_0", (9.5, 33.5, -8.2), (0.9, 7.5, 0.9), "iron_forged")
    m.cube("t0_hammer_handle", (9.5, 29.0, -8.2), (1.3, 6.2, 1.3), "timber_warm", rotation=(0, 20, 12))
    m.cube("t0_hammer_head", (9.5, 26.2, -8.2), (4.8, 2.6, 2.8), "iron_forged", "copper_bright", rotation=(0, 20, 12))
    m.pop_group()

    m.push_group("chimney_cap_0", origin=(fx, 47.0, fz), color=4)
    m.profile_mesh(
        "t0_chimney_hood",
        (fx, 47.0, fz),
        sides=8,
        rings=[(0.0, 9.6), (3.4, 6.8), (6.4, 1.8)],
        materials=["copper_verdigris", "copper_bright"],
        caps=("iron_forged", "gold_trim"),
    )
    m.pop_group()

    # 5. Exactly 8 offering pedestals around the furnace (leaving +Z corridor wide open)
    slots_t0 = [
        (-24.0, 16.5,  21.0),  # slot_0 front-left
        ( 24.0, 16.5,  21.0),  # slot_1 front-right
        (-29.5, 16.5,   4.5),  # slot_2 left-front
        ( 29.5, 16.5,   4.5),  # slot_3 right-front
        (-29.5, 16.5, -11.5),  # slot_4 left-rear
        ( 29.5, 16.5, -11.5),  # slot_5 right-rear
        (-14.5, 16.5, -28.0),  # slot_6 rear-left
        ( 14.5, 16.5, -28.0),  # slot_7 rear-right
    ]
    labels_t0 = ["FL", "FR", "LF", "RF", "LR", "RR", "BL", "BR"]
    for i, p in enumerate(slots_t0):
        add_offering_pedestal(m, i, p, base_y=4.0, plate_radius=5.2, tier=0)

    # Idle animation (6.0s seamless loop, NO active roaring flame)
    length = 6.0
    tracks = {
        "bellows_t0_left": make_bellows_track(NS, "t0_bel", length, amp=1.7, yaw_deg=55.0),
        "hanging_hammer_0": make_sway_track(NS, "t0_ham", length, amp_x=3.5, amp_z=2.4),
        "chimney_cap_0": make_bob_track(NS, "t0_cap", length, amp_y=0.65, sway_y_deg=4.0),
    }
    doc = make_bbmodel_doc(m, ATLAS_FILENAME, atlas_b64, [{"name": "idle", "length": length, "tracks": tracks}])
    return normalize_doc_meshes(doc), slots_t0, labels_t0


# ---------------------------------------------------------------------------
# T1: Twin-Bellows Copper Forge (16 slots)
# ---------------------------------------------------------------------------

def build_t1(atlas_b64: str) -> tuple[dict, list[tuple[float, float, float]], list[str]]:
    m = ModelBuilder("kanayamahiko_t1", NS, UV_MAP)

    # 1. Two-step octagonal slate plinth + front ramp
    m.push_group("static_plinth")
    m.profile_mesh(
        "t1_plinth_lower",
        (0.0, 0.0, 0.0),
        sides=8,
        rings=[(0.0, 60.0), (4.0, 58.8)],
        materials=["slate_dark"],
        caps=("slate_dark", "slate_tile"),
    )
    m.profile_mesh(
        "t1_plinth_upper",
        (0.0, 4.0, 0.0),
        sides=8,
        rings=[(0.0, 38.0), (4.0, 36.8)],
        materials=["slate_dark"],
        caps=("slate_dark", "slate_tile"),
    )
    m.sloped_ramp_mesh("t1_front_ramp_outer", (0.0, 0.0, 54.0), width=26.0, length=12.0, h_low=0.5, h_high=4.0, direction="+Z", top_mat="slate_tile", side_mat="slate_dark")
    m.sloped_ramp_mesh("t1_front_ramp_inner", (0.0, 4.0, 34.0), width=20.0, length=9.5, h_low=0.5, h_high=4.0, direction="+Z", top_mat="slate_tile", side_mat="slate_dark")
    # Decorative recessed dormant heat channels under floor
    m.cube("t1_heat_channel_c", (0.0, 8.2, -1.0), (9.0, 0.8, 16.0), "ember_dormant")
    m.cube("t1_heat_channel_l", (-16.0, 8.2, -10.0), (14.0, 0.8, 4.0), "ember_dormant")
    m.cube("t1_heat_channel_r", ( 16.0, 8.2, -10.0), (14.0, 0.8, 4.0), "ember_dormant")
    m.pop_group()

    # 2. Core interactive altar
    m.push_group("static_core")
    add_core_altar(m, (0.0, 9.0), base_y=8.0, tier=1)
    m.pop_group()

    # 3. Tall copper-hooped central blast furnace
    m.push_group("static_furnace")
    fx, fz = 0.0, -11.0
    m.profile_mesh(
        "t1_furnace_shaft",
        (fx, 8.0, fz),
        sides=8,
        rings=[
            (0.0, 17.0),
            (10.0, 16.2),
            (22.0, 13.5),
            (36.0, 11.4),
            (48.0, 12.2),
            (58.0, 9.0),
            (72.0, 7.6),
        ],
        materials=[
            "slate_dark",
            "basalt_hearth",
            "basalt_hearth",
            "copper_aged",
            "basalt_hearth",
            "iron_forged",
        ],
        caps=("slate_dark", "ember_dormant"),
    )
    # Three riveted copper bands
    for idx, (hy, hr) in enumerate([(14.0, 15.6), (29.0, 12.8), (47.0, 12.4)]):
        m.profile_mesh(
            f"t1_copper_hoop_{idx}",
            (fx, 8.0 + hy, fz),
            sides=8,
            rings=[(0.0, hr + 0.65), (3.2, hr + 0.65)],
            materials=["copper_bright" if idx == 2 else "copper_aged"],
            caps=("copper_aged", "copper_aged"),
        )
    # Four basalt buttress ribs on diagonals
    for k, ang_deg in enumerate((45, 135, 225, 315)):
        ang = math.radians(ang_deg)
        bx = fx + math.cos(ang) * 16.5
        bz = fz + math.sin(ang) * 16.5
        m.cube(
            f"t1_buttress_{k}",
            (bx, 22.0, bz),
            (3.6, 26.0, 3.6),
            "slate_dark",
            "copper_aged",
            rotation=(0.0, -ang_deg, 10.0),
        )
    # Furnace front hearth arch (dormant coal bed)
    m.cube("t1_mouth_l", (fx - 6.4, 17.5, fz + 14.5), (3.4, 15.0, 4.8), "basalt_hearth", "copper_aged")
    m.cube("t1_mouth_r", (fx + 6.4, 17.5, fz + 14.5), (3.4, 15.0, 4.8), "basalt_hearth", "copper_aged")
    m.cube("t1_mouth_lintel", (fx, 26.0, fz + 14.5), (16.8, 3.6, 5.4), "copper_aged", "gold_trim")
    m.cube("t1_mouth_ember", (fx, 15.0, fz + 13.0), (9.4, 10.8, 2.4), "ember_dormant")
    for gx in (-3.0, -1.0, 1.0, 3.0):
        m.cube(f"t1_grate_{gx}", (fx + gx, 16.8, fz + 15.0), (0.85, 13.0, 0.85), "iron_forged")

    # Twin curved copper blast pipes from rear bellows into furnace flanks
    for side, tag in [(-1.0, "left"), (1.0, "right")]:
        m.bezier_tube_mesh(
            f"t1_blast_pipe_{tag}",
            p_start=(side * 24.0, 14.2, -23.0),
            p_mid=(side * 21.0, 21.5, -13.0),
            p_end=(side * 12.5, 19.5, -11.0),
            radius_start=2.3,
            radius_mid=2.0,
            radius_end=2.1,
            segments=8,
            sides=6,
            mat="copper_aged",
            accent_mat="copper_bright",
            jitter_amp=0.0,
            cap_ends=True,
        )
    m.pop_group()

    # 4. Japanese Kirizuma (gable) smithy pavilion roof over 4 timber columns
    m.push_group("static_pavilion")
    col_coords = [(-34.0, 22.0), (34.0, 22.0), (-34.0, -24.0), (34.0, -24.0)]
    for idx, (px, pz) in enumerate(col_coords):
        m.cube(f"t1_col_foot_{idx}", (px, 10.5, pz), (6.2, 5.0, 6.2), "slate_dark", "copper_aged")
        m.cube(f"t1_col_shaft_{idx}", (px, 32.5, pz), (4.6, 40.0, 4.6), "timber_charred", "copper_aged")
        # Diagonal knee brace inward
        sx_in = -1.0 if px > 0 else 1.0
        m.cube(
            f"t1_col_brace_{idx}",
            (px + sx_in * 4.5, 47.0, pz),
            (2.8, 12.0, 2.8),
            "timber_charred",
            rotation=(0.0, 0.0, -sx_in * 36.0),
        )
    # Longitudinal & tie beams
    m.cube("t1_beam_left", (-34.0, 52.0, -1.0), (4.8, 4.2, 54.0), "timber_charred", "copper_aged")
    m.cube("t1_beam_right", (34.0, 52.0, -1.0), (4.8, 4.2, 54.0), "timber_charred", "copper_aged")
    m.cube("t1_beam_front", (0.0, 52.0, 22.0), (74.0, 4.2, 4.4), "timber_charred", "gold_trim")
    m.cube("t1_beam_rear", (0.0, 52.0, -24.0), (74.0, 4.2, 4.4), "timber_charred", "copper_aged")

    # Split gable roof wings with continuous roof plane around central chimney cutout
    for side_sign, stag in [(-1.0, "l"), (1.0, "r")]:
        add_gable_roof_half(m, f"t1_roof_f_{stag}", center_z=15.0, span_z=30.0, ridge_y=70.0, eave_x=45.0, slope_deg=24.0, side_sign=side_sign)
        add_gable_roof_half(m, f"t1_roof_b_{stag}", center_z=-26.5, span_z=15.0, ridge_y=70.0, eave_x=45.0, slope_deg=24.0, side_sign=side_sign)
        # Continuous side roof flanking chimney cutout (start_x=11.0 clears chimney shaft)
        add_gable_roof_half(m, f"t1_roof_m_{stag}", center_z=-9.5, span_z=20.0, ridge_y=70.0, eave_x=45.0, slope_deg=24.0, side_sign=side_sign, start_x=11.0)

    # Ridge beam & verdigris/gold onigawara end ornaments
    m.cube("t1_ridge_front", (0.0, 71.2, 16.5), (4.6, 3.8, 28.0), "copper_verdigris", "gold_trim")
    m.cube("t1_ridge_back", (0.0, 71.2, -24.0), (4.6, 3.8, 22.0), "copper_verdigris", "gold_trim")
    m.cube("t1_onigawara_f", (0.0, 73.5, 30.5), (5.8, 6.2, 3.4), "gold_trim", "copper_bright")
    m.cube("t1_onigawara_b", (0.0, 73.5, -35.0), (5.8, 6.2, 3.4), "gold_trim", "copper_bright")
    m.pop_group()

    # 5. Animated decorative units (twin bellows + hanging smithing tools + chimney damper)
    add_bellows_unit(m, "t1_left", (-27.0, 8.0, -28.0), yaw_deg=42.0, scale=1.0)
    add_bellows_unit(m, "t1_right", (27.0, 8.0, -28.0), yaw_deg=-42.0, scale=1.0)

    for side, tag in [(-1.0, "left"), (1.0, "right")]:
        hx = side * 34.0
        m.push_group(f"crane_hook_{tag}", origin=(hx, 49.5, 22.0), color=2)
        m.cube(f"t1_chain_{tag}", (hx, 45.0, 22.0), (1.0, 8.5, 1.0), "iron_forged")
        m.profile_mesh(
            f"t1_bell_{tag}",
            (hx, 37.0, 22.0),
            sides=6,
            rings=[(0.0, 3.2), (2.2, 2.6), (4.5, 1.6)],
            materials=["copper_verdigris", "copper_bright"],
            caps=("iron_forged", "gold_trim"),
        )
        m.cube(f"t1_talisman_{tag}", (hx, 34.2, 22.0), (1.8, 3.6, 0.7), "gold_trim")
        m.pop_group()

    m.push_group("damper_finial", origin=(fx, 81.0, fz), color=4)
    m.profile_mesh(
        "t1_chimney_hood",
        (fx, 81.0, fz),
        sides=8,
        rings=[(0.0, 11.4), (4.2, 7.6), (8.2, 2.2)],
        materials=["copper_verdigris", "copper_bright"],
        caps=("iron_forged", "gold_trim"),
    )
    m.cube("t1_chimney_finial", (fx, 90.8, fz), (2.2, 4.4, 2.2), "gold_trim")
    m.pop_group()

    # 6. Exactly 16 offering pedestals (6 inner hearth arc + 10 outer wing benches)
    slots_t1 = [
        # Inner arc (on upper plinth Y=8, tray top Y=18, anchor sy=22.5)
        (-22.0, 22.5,  15.0),  # slot_0
        ( 22.0, 22.5,  15.0),  # slot_1
        (-25.5, 22.5,  -1.0),  # slot_2
        ( 25.5, 22.5,  -1.0),  # slot_3
        (-13.5, 22.5, -34.0),  # slot_4
        ( 13.5, 22.5, -34.0),  # slot_5
        # Outer left & right wing benches (on lower plinth Y=4, tray top Y=14, anchor sy=18.5)
        (-44.0, 18.5,  32.0),  # slot_6
        ( 44.0, 18.5,  32.0),  # slot_7
        (-49.0, 18.5,  16.0),  # slot_8
        ( 49.0, 18.5,  16.0),  # slot_9
        (-49.0, 18.5,   0.0),  # slot_10
        ( 49.0, 18.5,   0.0),  # slot_11
        (-49.0, 18.5, -16.0),  # slot_12
        ( 49.0, 18.5, -16.0),  # slot_13
        (-42.0, 18.5, -32.0),  # slot_14
        ( 42.0, 18.5, -32.0),  # slot_15
    ]
    labels_t1 = [
        "IL1", "IR1", "IL2", "IR2", "IBL", "IBR",
        "OL1", "OR1", "OL2", "OR2", "OL3", "OR3", "OL4", "OR4", "OL5", "OR5",
    ]
    for i, p in enumerate(slots_t1):
        base_y = 8.0 if i < 6 else 4.0
        add_offering_pedestal(m, i, p, base_y=base_y, plate_radius=5.2, tier=1)

    length = 6.0
    tracks = {
        "bellows_t1_left": make_bellows_track(NS, "t1_bl", length, amp=2.1, yaw_deg=42.0, phase_half=False),
        "bellows_t1_right": make_bellows_track(NS, "t1_br", length, amp=2.1, yaw_deg=-42.0, phase_half=True),
        "crane_hook_left": make_sway_track(NS, "t1_cl", length, amp_x=3.4, amp_z=2.6, phase_flip=False),
        "crane_hook_right": make_sway_track(NS, "t1_cr", length, amp_x=3.4, amp_z=2.6, phase_flip=True),
        "damper_finial": make_bob_track(NS, "t1_cap", length, amp_y=0.85, sway_y_deg=5.5),
    }
    doc = make_bbmodel_doc(m, ATLAS_FILENAME, atlas_b64, [{"name": "idle", "length": length, "tracks": tracks}])
    return normalize_doc_meshes(doc), slots_t1, labels_t1


# ---------------------------------------------------------------------------
# T2: Kanayamahiko Grand Tatara Hall (32 slots: 16 ground + 16 upper gallery)
# ---------------------------------------------------------------------------

def build_t2(atlas_b64: str) -> tuple[dict, list[tuple[float, float, float]], list[str]]:
    m = ModelBuilder("kanayamahiko_t2", NS, UV_MAP)

    # 1. Grand foundation plinth + front approach ramp + twin side ramps up to 2nd-floor gallery
    m.push_group("static_plinth")
    # Main ground platform (Y=0..8)
    m.cube("t2_base_core", (0.0, 4.0, -4.0), (156.0, 8.0, 152.0), "slate_dark", "slate_tile")
    m.cube("t2_base_front_apron", (0.0, 3.0, 74.0), (68.0, 6.0, 16.0), "slate_dark", "slate_tile")
    # Chamfered outer stone trim along perimeter
    for sx in (-78.0, 78.0):
        m.cube(f"t2_curb_x_{sx}", (sx, 4.2, -4.0), (4.0, 8.4, 154.0), "slate_dark", "copper_aged")
    m.cube("t2_curb_back", (0.0, 4.2, -80.0), (160.0, 8.4, 4.0), "slate_dark", "copper_aged")

    # Wide front ceremonial approach ramp (+Z -> core)
    m.sloped_ramp_mesh("t2_front_ramp", (0.0, 0.0, 84.0), width=36.0, length=14.0, h_low=0.5, h_high=8.0, direction="+Z", top_mat="slate_tile", side_mat="slate_dark")
    # Recessed dormant ember runnel leading from grand furnace to core
    m.cube("t2_runnel_frame", (0.0, 8.2, 0.0), (12.0, 0.8, 22.0), "slate_dark")
    m.cube("t2_runnel_ember", (0.0, 8.5, 0.0), (6.8, 0.6, 18.0), "ember_dormant")

    # Twin smooth side ramps ascending from ground (Y=8, Z=18) to upper gallery (Y=38, Z=-46)
    for side, stag in [(-1.0, "west"), (1.0, "east")]:
        rx = side * 74.0
        m.sloped_ramp_mesh(
            f"t2_gallery_ramp_{stag}",
            (rx, 8.0, -14.0),
            width=16.0,
            length=64.0,
            h_low=0.5,
            h_high=30.0,
            direction="+Z",
            top_mat="timber_warm",
            side_mat="slate_dark",
        )
        # Landing block at top of ramp connecting seamlessly into upper gallery
        m.cube(f"t2_ramp_landing_{stag}", (rx, 23.0, -56.0), (18.0, 30.0, 22.0), "slate_dark", "timber_warm")
        # Low outer guard rail flush along ramp slope (+Z low -> -Z high)
        m.cube(f"t2_ramp_rail_{stag}", (rx + side * 7.6, 26.8, -14.0), (1.8, 3.2, 68.0), "copper_aged", "timber_charred", rotation=(25.1, 0.0, 0.0))
    m.pop_group()

    # 2. Core interactive altar on open front plaza (reachable directly from +Z)
    m.push_group("static_core")
    add_core_altar(m, (0.0, 14.0), base_y=8.0, tier=2)
    # Ceremonial low stone lanterns flanking the core approach
    for side in (-1.0, 1.0):
        m.cube(f"t2_approach_post_{side}", (side * 20.0, 14.0, 66.0), (4.6, 12.0, 4.6), "slate_dark", "copper_aged")
        m.cube(f"t2_approach_cap_{side}", (side * 20.0, 21.0, 66.0), (6.8, 2.4, 6.8), "copper_verdigris", "gold_trim")
    m.pop_group()

    # 3. Grand two-story ten-sided Tatara blast furnace (Y=8..122)
    m.push_group("static_furnace")
    fx, fz = 0.0, -12.0
    m.profile_mesh(
        "t2_grand_furnace",
        (fx, 8.0, fz),
        sides=10,
        rings=[
            (0.0, 22.5),
            (14.0, 21.2),
            (30.0, 18.0),
            (48.0, 15.6),
            (66.0, 16.4),
            (84.0, 13.0),
            (102.0, 10.4),
            (114.0, 9.2),
        ],
        materials=[
            "slate_dark",
            "basalt_hearth",
            "basalt_hearth",
            "copper_aged",
            "basalt_hearth",
            "iron_forged",
            "basalt_hearth",
        ],
        caps=("slate_dark", "ember_dormant"),
    )
    # Five heavy riveted copper hoops
    for idx, (hy, hr) in enumerate([(15.0, 20.8), (32.0, 17.8), (50.0, 15.8), (68.0, 16.2), (92.0, 11.8)]):
        m.profile_mesh(
            f"t2_hoop_{idx}",
            (fx, 8.0 + hy, fz),
            sides=10,
            rings=[(0.0, hr + 0.8), (3.8, hr + 0.8)],
            materials=["gold_trim" if idx == 2 else ("copper_bright" if idx in (1, 3) else "copper_aged")],
            caps=("copper_aged", "copper_aged"),
        )
    # Grand furnace front hearth arch & gilt name plaque
    m.cube("t2_mouth_l", (fx - 8.2, 20.5, fz + 19.0), (4.6, 21.0, 6.0), "basalt_hearth", "copper_aged")
    m.cube("t2_mouth_r", (fx + 8.2, 20.5, fz + 19.0), (4.6, 21.0, 6.0), "basalt_hearth", "copper_aged")
    m.cube("t2_mouth_lintel", (fx, 32.5, fz + 19.2), (22.0, 4.6, 7.0), "copper_aged", "gold_trim")
    m.cube("t2_mouth_plaque", (fx, 43.0, fz + 17.8), (11.0, 13.5, 2.2), "timber_charred", "gold_trim")
    m.cube("t2_mouth_ember", (fx, 18.0, fz + 17.2), (12.0, 14.5, 2.8), "ember_dormant")
    for gx in (-4.2, -2.1, 0.0, 2.1, 4.2):
        m.cube(f"t2_grate_{gx}", (fx + gx, 19.5, fz + 19.8), (1.0, 17.5, 1.0), "iron_forged")

    # Four curved copper blast pipes (2 lower + 2 upper)
    for side, stag in [(-1.0, "w"), (1.0, "e")]:
        m.bezier_tube_mesh(
            f"t2_pipe_low_{stag}",
            p_start=(side * 31.0, 14.5, -42.0),
            p_mid=(side * 28.0, 23.0, -24.0),
            p_end=(side * 18.0, 22.0, -14.0),
            radius_start=2.6,
            radius_mid=2.2,
            radius_end=2.4,
            segments=8,
            sides=6,
            mat="copper_aged",
            accent_mat="copper_bright",
            jitter_amp=0.0,
            cap_ends=True,
        )
        m.bezier_tube_mesh(
            f"t2_pipe_high_{stag}",
            p_start=(side * 30.0, 44.5, -14.0),
            p_mid=(side * 24.0, 50.5, -12.0),
            p_end=(side * 15.5, 48.0, -12.0),
            radius_start=2.2,
            radius_mid=2.0,
            radius_end=2.1,
            segments=7,
            sides=6,
            mat="copper_bright",
            accent_mat="gold_trim",
            jitter_amp=0.0,
            cap_ends=True,
        )
    m.pop_group()

    # 4. Second-floor U-shaped walkable gallery (Y=36..38, open +Z atrium)
    m.push_group("static_gallery")
    # West & East gallery decks (X = ±38..±66, Z = -68..42)
    m.cube("t2_deck_west", (-52.0, 36.5, -13.0), (28.0, 3.0, 110.0), "timber_charred", "timber_warm")
    m.cube("t2_deck_east", ( 52.0, 36.5, -13.0), (28.0, 3.0, 110.0), "timber_charred", "timber_warm")
    # Rear gallery bridge deck (X = -38..38, Z = -68..-44)
    m.cube("t2_deck_rear", (0.0, 36.5, -56.0), (76.0, 3.0, 24.0), "timber_charred", "timber_warm")
    # Supporting gallery columns on ground floor (clear of all 16 ground pedestals)
    support_pts = [
        (-63.0, 36.0), (63.0, 36.0),
        (-63.0,  0.0), (63.0,  0.0),
        (-63.0,-38.0), (63.0,-38.0),
        (-40.0,-64.0), (40.0,-64.0),
        (-40.0, 36.0), (40.0, 36.0),
        (-40.0,-38.0), (40.0,-38.0),
    ]
    for idx, (px, pz) in enumerate(support_pts):
        m.cube(f"t2_gcol_base_{idx}", (px, 10.5, pz), (5.8, 5.0, 5.8), "slate_dark", "copper_aged")
        m.cube(f"t2_gcol_shaft_{idx}", (px, 23.0, pz), (4.2, 24.0, 4.2), "timber_charred")
    # Low outer copper-and-timber railing on gallery outer edges (leaves ramp landing open at Z=-66..-46)
    for side, stag in [(-1.0, "w"), (1.0, "e")]:
        m.cube(f"t2_rail_outer_{stag}", (side * 65.0, 43.0, 2.0), (2.0, 2.2, 80.0), "copper_aged", "timber_charred")
        m.cube(f"t2_rail_front_{stag}", (side * 52.0, 43.0, 41.0), (26.0, 2.2, 2.0), "copper_aged", "gold_trim")
    m.cube("t2_rail_rear", (0.0, 43.0, -67.0), (130.0, 2.2, 2.0), "copper_aged", "timber_charred")

    # Lower side eaves sheltering ground outer benches (pure visual overhang at Y=43..50)
    for side_sign, stag in [(-1.0, "w"), (1.0, "e")]:
        m.cube(
            f"t2_lower_eave_{stag}",
            (side_sign * 71.0, 41.0, 28.0),
            (14.0, 2.6, 36.0),
            "roof_tile",
            "roof_tile",
            "timber_charred",
            rotation=(0.0, 0.0, -side_sign * 18.0),
        )
    m.pop_group()

    # 5. Grand upper sanctuary columns & double-tiered Irimoya-inspired roof (Y=82..112)
    m.push_group("static_upper_roof")
    upper_cols = [
        (-62.0, 36.0), (62.0, 36.0),
        (-62.0,  0.0), (62.0,  0.0),
        (-62.0,-38.0), (62.0,-38.0),
        (-62.0,-64.0), (62.0,-64.0),
    ]
    for idx, (px, pz) in enumerate(upper_cols):
        m.cube(f"t2_ucol_{idx}", (px, 61.0, pz), (4.8, 46.0, 4.8), "timber_charred", "copper_aged")
        m.cube(f"t2_ucol_cap_{idx}", (px, 83.5, pz), (7.0, 3.2, 7.0), "copper_aged", "gold_trim")
    # Upper perimeter tie beams
    m.cube("t2_ubeam_w", (-62.0, 84.5, -14.0), (5.2, 5.0, 108.0), "timber_charred", "copper_aged")
    m.cube("t2_ubeam_e", ( 62.0, 84.5, -14.0), (5.2, 5.0, 108.0), "timber_charred", "copper_aged")
    m.cube("t2_ubeam_f", (  0.0, 84.5,  36.0), (130.0, 5.2, 5.0), "timber_charred", "gold_trim")
    m.cube("t2_ubeam_b", (  0.0, 84.5, -64.0), (130.0, 5.2, 5.0), "timber_charred", "copper_aged")

    # Sacred gilt header plaque ("Kanayama") centered on front beam
    m.cube("t2_gaku_frame", (0.0, 84.5, 39.2), (24.0, 11.5, 2.6), "timber_charred", "gold_trim")
    m.cube("t2_gaku_inlay", (0.0, 84.5, 40.3), (18.5, 7.0, 1.0), "gold_trim", "copper_bright")

    # Cantilever hammer gantry beams extending inward from upper front columns
    for side, stag in [(-1.0, "l"), (1.0, "r")]:
        m.cube(f"t2_gantry_beam_{stag}", (side * 48.0, 80.0, 22.0), (26.0, 3.4, 3.4), "timber_charred", "copper_aged")

    # Main high pitched gable roof with continuous eave line and clean central chimney cutout
    for side_sign, stag in [(-1.0, "l"), (1.0, "r")]:
        add_gable_roof_half(m, f"t2_roof_f_{stag}", center_z=24.0, span_z=44.0, ridge_y=111.0, eave_x=74.0, slope_deg=22.0, side_sign=side_sign, thickness=3.8)
        add_gable_roof_half(m, f"t2_roof_b_{stag}", center_z=-49.0, span_z=46.0, ridge_y=111.0, eave_x=74.0, slope_deg=22.0, side_sign=side_sign, thickness=3.8)
        # Continuous side roof flanking chimney cutout (start_x=14.0 clears chimney shaft)
        add_gable_roof_half(m, f"t2_roof_m_{stag}", center_z=-12.0, span_z=29.0, ridge_y=111.0, eave_x=74.0, slope_deg=22.0, side_sign=side_sign, thickness=3.8, start_x=14.0)

    # Grand verdigris ridge beams & gilt chigi/shachihoko-style forge finials
    m.cube("t2_ridge_f", (0.0, 113.0, 23.0), (5.8, 4.8, 46.0), "copper_verdigris", "gold_trim")
    m.cube("t2_ridge_b", (0.0, 113.0, -48.0), (5.8, 4.8, 50.0), "copper_verdigris", "gold_trim")
    for z_end, tag in [(46.5, "f"), (-73.5, "b")]:
        m.cube(f"t2_ornament_{tag}", (0.0, 116.5, z_end), (7.5, 9.0, 4.5), "gold_trim", "copper_bright")
        m.cube(f"t2_horn_l_{tag}", (-4.2, 121.0, z_end), (2.4, 7.5, 2.4), "gold_trim", rotation=(0.0, 0.0, 24.0))
        m.cube(f"t2_horn_r_{tag}", ( 4.2, 121.0, z_end), (2.4, 7.5, 2.4), "gold_trim", rotation=(0.0, 0.0, -24.0))
    m.pop_group()

    # 6. Animated decorative units (4 bellows + 2 hammer gantries + 3 shide bells + chimney damper)
    add_bellows_unit(m, "t2_west_lower", (-34.0, 8.0, -46.0), yaw_deg=35.0, scale=1.05)
    add_bellows_unit(m, "t2_east_lower", ( 34.0, 8.0, -46.0), yaw_deg=-35.0, scale=1.05)
    add_bellows_unit(m, "t2_west_upper", (-30.0, 38.0, -14.0), yaw_deg=85.0, scale=0.88)
    add_bellows_unit(m, "t2_east_upper", ( 30.0, 38.0, -14.0), yaw_deg=-85.0, scale=0.88)

    for side, stag in [(-1.0, "left"), (1.0, "right")]:
        gx = side * 38.0
        m.push_group(f"hammer_gantry_{stag}", origin=(gx, 78.5, 22.0), color=2)
        m.cube(f"t2_hchain_{stag}", (gx, 72.5, 22.0), (1.2, 12.0, 1.2), "iron_forged")
        m.cube(f"t2_hblock_{stag}", (gx, 64.5, 22.0), (5.5, 5.0, 8.5), "iron_forged", "copper_bright")
        m.cube(f"t2_hband_{stag}", (gx, 64.5, 22.0), (6.0, 2.0, 3.0), "gold_trim")
        m.pop_group()

    for sx, stag in [(-24.0, "left"), (0.0, "center"), (24.0, "right")]:
        m.push_group(f"shide_banner_{stag}", origin=(sx, 81.0, 37.5), color=5)
        m.cube(f"t2_scord_{stag}", (sx, 77.5, 37.5), (0.9, 6.5, 0.9), "copper_bright")
        m.profile_mesh(
            f"t2_sbell_{stag}",
            (sx, 71.0, 37.5),
            sides=6,
            rings=[(0.0, 3.4), (2.4, 2.8), (4.8, 1.6)],
            materials=["copper_verdigris", "gold_trim"],
            caps=("iron_forged", "gold_trim"),
        )
        m.cube(f"t2_splaque_{stag}", (sx, 67.2, 37.5), (2.4, 4.8, 0.8), "gold_trim")
        m.pop_group()

    m.push_group("chimney_damper", origin=(fx, 123.5, fz), color=4)
    m.profile_mesh(
        "t2_chimney_tower_cap",
        (fx, 123.5, fz),
        sides=10,
        rings=[(0.0, 14.5), (4.5, 10.2), (9.5, 3.2)],
        materials=["copper_verdigris", "gold_trim"],
        caps=("iron_forged", "gold_trim"),
    )
    m.cube("t2_chimney_spire", (fx, 135.5, fz), (2.6, 6.5, 2.6), "gold_trim", "copper_bright")
    m.pop_group()

    # 7. Exactly 32 offering pedestals (16 ground Y=8 -> sy=20.5 + 16 upper gallery Y=38 -> sy=54.5)
    slots_t2 = [
        # Ground floor: 6 inner hearth ring + 10 ground wing benches (16 total)
        (-24.0, 20.5,  24.0),  # slot_0
        ( 24.0, 20.5,  24.0),  # slot_1
        (-30.0, 20.5,   6.0),  # slot_2
        ( 30.0, 20.5,   6.0),  # slot_3
        (-30.0, 20.5, -12.0),  # slot_4
        ( 30.0, 20.5, -12.0),  # slot_5
        (-52.0, 20.5,  42.0),  # slot_6
        ( 52.0, 20.5,  42.0),  # slot_7
        (-54.0, 20.5,  24.0),  # slot_8
        ( 54.0, 20.5,  24.0),  # slot_9
        (-54.0, 20.5,   6.0),  # slot_10
        ( 54.0, 20.5,   6.0),  # slot_11
        (-54.0, 20.5, -12.0),  # slot_12
        ( 54.0, 20.5, -12.0),  # slot_13
        (-52.0, 20.5, -30.0),  # slot_14
        ( 52.0, 20.5, -30.0),  # slot_15
        # Upper gallery (Y=38 deck -> tray top Y=50, anchor sy=54.5): 5 West + 5 East + 6 Rear (16 total)
        (-46.0, 54.5,  34.0),  # slot_16
        ( 46.0, 54.5,  34.0),  # slot_17
        (-46.0, 54.5,  16.0),  # slot_18
        ( 46.0, 54.5,  16.0),  # slot_19
        (-46.0, 54.5,  -2.0),  # slot_20
        ( 46.0, 54.5,  -2.0),  # slot_21
        (-46.0, 54.5, -20.0),  # slot_22
        ( 46.0, 54.5, -20.0),  # slot_23
        (-46.0, 54.5, -38.0),  # slot_24
        ( 46.0, 54.5, -38.0),  # slot_25
        (-40.0, 54.5, -54.0),  # slot_26
        (-24.0, 54.5, -54.0),  # slot_27
        ( -8.0, 54.5, -54.0),  # slot_28
        (  8.0, 54.5, -54.0),  # slot_29
        ( 24.0, 54.5, -54.0),  # slot_30
        ( 40.0, 54.5, -54.0),  # slot_31
    ]
    labels_t2 = [
        "G0", "G1", "G2", "G3", "G4", "G5",
        "GL1", "GR1", "GL2", "GR2", "GL3", "GR3", "GL4", "GR4", "GL5", "GR5",
        "UL1", "UR1", "UL2", "UR2", "UL3", "UR3", "UL4", "UR4", "UL5", "UR5",
        "UB1", "UB2", "UB3", "UB4", "UB5", "UB6",
    ]
    for i, p in enumerate(slots_t2):
        base_y = 8.0 if i < 16 else 38.0
        add_offering_pedestal(m, i, p, base_y=base_y, plate_radius=5.2, tier=2)

    length = 8.0
    tracks = {
        "bellows_t2_west_lower": make_bellows_track(NS, "t2_bwl", length, amp=2.3, yaw_deg=35.0, phase_half=False),
        "bellows_t2_east_lower": make_bellows_track(NS, "t2_bel", length, amp=2.3, yaw_deg=-35.0, phase_half=True),
        "bellows_t2_west_upper": make_bellows_track(NS, "t2_bwu", length, amp=1.9, yaw_deg=85.0, phase_half=True),
        "bellows_t2_east_upper": make_bellows_track(NS, "t2_beu", length, amp=1.9, yaw_deg=-85.0, phase_half=False),
        "hammer_gantry_left": make_sway_track(NS, "t2_hgl", length, amp_x=2.8, amp_z=2.0, phase_flip=False),
        "hammer_gantry_right": make_sway_track(NS, "t2_hgr", length, amp_x=2.8, amp_z=2.0, phase_flip=True),
        "shide_banner_left": make_sway_track(NS, "t2_sbl", length, amp_x=4.0, amp_z=2.6, phase_flip=False),
        "shide_banner_center": make_sway_track(NS, "t2_sbc", length, amp_x=3.2, amp_z=3.0, phase_flip=True),
        "shide_banner_right": make_sway_track(NS, "t2_sbr", length, amp_x=4.0, amp_z=2.6, phase_flip=False),
        "chimney_damper": make_bob_track(NS, "t2_cap", length, amp_y=1.0, sway_y_deg=5.0),
    }
    doc = make_bbmodel_doc(m, ATLAS_FILENAME, atlas_b64, [{"name": "idle", "length": length, "tracks": tracks}])
    return normalize_doc_meshes(doc), slots_t2, labels_t2


def render_t2_layered_slot_map(
    all_stats: dict,
    slot_labels: list[list[str]],
    out_path: Path,
):
    """Render a clear 3-tier slot map highlighting T2's 2-level (ground vs upper) pedestals."""
    cw, ch = 460, 460
    sheet = Image.new("RGB", (cw * 3 + 8, ch + 52), (22, 26, 34))
    draw_all = ImageDraw.Draw(sheet)
    draw_all.text(
        (16, 14),
        "Kanayamahiko Forge (kanayamahiko_circle) | Slot Layout: T0 (8) / T1 (16) / T2 (32: 16 Ground + 16 Upper)",
        fill=(224, 236, 248),
        font_size=15,
    )
    tier_names = [
        "T0: Tatara Hearth (8 slots)",
        "T1: Twin-Bellows Forge (16 slots)",
        "T2: Grand Tatara Hall (32 slots)",
    ]

    for idx in range(3):
        st = all_stats[f"tier_{idx}"]
        tile = Image.new("RGB", (cw, ch), (28, 32, 42))
        d = ImageDraw.Draw(tile)
        ox, oy = cw // 2, ch // 2
        lo_x, _, lo_z = st["bbox_min_units"]
        hi_x, _, hi_z = st["bbox_max_units"]
        max_ext = max(abs(lo_x), abs(hi_x), abs(lo_z), abs(hi_z), 44.0) * 1.18
        sc = (cw * 0.44) / max_ext

        step = 16.0 * sc
        if step >= 7:
            for g in range(-12, 13):
                gx = int(ox + g * step)
                gy = int(oy + g * step)
                if 0 <= gx < cw:
                    d.line([(gx, 0), (gx, ch)], fill=(40, 46, 58), width=1)
                if 0 <= gy < ch:
                    d.line([(0, gy), (cw, gy)], fill=(40, 46, 58), width=1)

        d.rectangle(
            [ox + lo_x * sc, oy + lo_z * sc, ox + hi_x * sc, oy + hi_z * sc],
            outline=(146, 168, 214),
            width=2,
        )
        # Core marker
        d.ellipse([ox - 7, oy - 7, ox + 7, oy + 7], fill=(214, 118, 68), outline=(255, 240, 220), width=2)
        d.text((ox - 28, oy - 22), "Core(0,0)", fill=(238, 216, 198), font_size=11)

        # +Z Front arrow
        d.line([(ox, oy + 14), (ox, ch - 26)], fill=(108, 178, 224), width=2)
        d.text((ox - 28, ch - 22), "+Z Front", fill=(142, 206, 248), font_size=12)

        # Draw pedestals (color-coded by floor for T2)
        for si, (sx, sy, sz) in enumerate(st["slots"]):
            px, py = int(ox + sx * sc), int(oy + sz * sc)
            is_upper = (idx == 2 and si >= 16)
            fill_c = (102, 196, 182) if is_upper else (228, 164, 74)
            r = 8 if idx == 2 else 10
            d.ellipse([px - r, py - r, px + r, py + r], fill=fill_c, outline=(255, 246, 224), width=2)
            txt = str(si)
            d.text((px - (5 if si >= 10 else 3), py - 6), txt, fill=(20, 20, 22), font_size=10)
            if idx < 2:
                d.text((px + r + 3, py - 6), slot_labels[idx][si], fill=(238, 226, 188), font_size=10)

        if idx == 2:
            d.ellipse([12, 32, 23, 43], fill=(228, 164, 74), outline=(255, 246, 224), width=1)
            d.text((28, 32), "0-15: Ground (Y=20.5)", fill=(238, 226, 188), font_size=11)
            d.ellipse([178, 32, 189, 43], fill=(102, 196, 182), outline=(255, 246, 224), width=1)
            d.text((194, 32), "16-31: Upper (Y=54.5, ramps X=+-74)", fill=(184, 236, 226), font_size=11)

        d.text(
            (12, 10),
            f"{tier_names[idx]} [{st['clearance_blocks'][0]}x{st['clearance_blocks'][2]}x{st['clearance_blocks'][1]}]",
            fill=(224, 236, 248),
            font_size=13,
        )
        sheet.paste(tile, (idx * (cw + 4), 48))

    sheet.save(out_path)


def main():
    atlas, atlas_b64 = build_atlas()

    docs = []
    all_stats = {}
    all_labels = []
    builders = [
        (0, "kanayamahiko_t0", "T0: Tatara Hearth (8 slots)", build_t0),
        (1, "kanayamahiko_t1", "T1: Twin-Bellows Copper Forge (16 slots)", build_t1),
        (2, "kanayamahiko_t2", "T2: Kanayamahiko Grand Tatara Hall (32 slots)", build_t2),
    ]

    for idx, fname, title, fn in builders:
        doc, slots, labels = fn(atlas_b64)
        (OUT_DIR / f"{fname}.bbmodel").write_text(
            json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8"
        )
        stats = compute_stats(doc, slots)
        stats["slot_order"] = [f"slot_{i}" for i in range(len(slots))]
        all_stats[f"tier_{idx}"] = stats
        docs.append(doc)
        all_labels.append(labels)
        render_5in1_sheet(doc, atlas, stats, title, OUT_DIR / f"preview_t{idx}.png", bg_rgb=(24, 22, 26))
        print(
            f"[T{idx}] {fname}.bbmodel: {stats['pedestal_count']} slots, "
            f"static={stats['static_size_blocks']} blks, clearance={stats['clearance_blocks']}, "
            f"quads={stats['total_quads']} (static {stats['static_quads']} / anim {stats['dynamic_quads']})"
        )

    (OUT_DIR / "stats.json").write_text(json.dumps(all_stats, indent=2, ensure_ascii=False), encoding="utf-8")
    render_t2_layered_slot_map(all_stats, all_labels, OUT_DIR / "slot_map.png")
    build_lineup_and_preview(
        ns=NS,
        prefix="kanayamahiko",
        atlas_filename=ATLAS_FILENAME,
        docs=docs,
        tier_titles=[
            "T0: Tatara Hearth (8 slots)",
            "T1: Twin-Bellows Forge (16 slots)",
            "T2: Grand Tatara Hall (32 slots)",
        ],
        pano_label="Kanayamahiko Forge (kanayamahiko_circle) | 1:1 Scale Lineup T0 -> T1 -> T2",
        atlas=atlas,
        atlas_b64=atlas_b64,
        out_dir=OUT_DIR,
        bg_rgb=(24, 22, 26),
    )
    print("Done! All assets written to:", OUT_DIR)


if __name__ == "__main__":
    main()
