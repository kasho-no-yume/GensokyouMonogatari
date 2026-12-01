"""Build the 3-tier standalone Blockbench model progression (free format with continuous meshes)
for `gensokyou:haniyasu_circle` (埴山姬神之壤):
  - Tier 0: 陶瓮露窑坛 (Earthen Kiln Hearth, ~4.4 x 4.5 x 3.1 blocks, 4 pedestals)
  - Tier 1: 登窑梯田陶坊 (Climbing-Kiln Terraced Workshop, ~7.4 x 7.4 x 5.6 blocks, 8 pedestals)
  - Tier 2: 埴山姬大登窑神殿 (Haniyamahime Grand Climbing-Kiln Terrace, ~11.0 x 11.0 x 9.0 blocks, 12 pedestals)

Strictly preserves legacy pedestal counts (4 / 8 / 12) and canonical (y, z, x) slot order.
"""
from __future__ import annotations

import math
import sys
from pathlib import Path
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _bbmodel_kit import (
    TEX_SIZE,
    ModelBuilder,
    add_preview_tool,
    clamp_rgb,
    hash2,
    make_float_spin_track,
    make_slot_idle_track,
    make_sway_track,
    run_ritual_build,
)

OUT = Path(__file__).resolve().parent
NS = "haniyasu_kiln"

UV = {
    "clay_wheel":       (0,    0,  64,  64),  # 64x64 central potter's wheel & leyline basin
    "rammed_earth":     (64,   0,  96,  32),  # 32x32 warm stratified rammed earth
    "mud_brick":        (96,   0, 128,  32),  # 32x32 hand-pressed mud brick masonry
    "terracotta":       (128,  0, 160,  32),  # 32x32 fired sienna terracotta
    "glazed_vermilion": (160,  0, 192,  32),  # 32x32 kiln-glazed vermilion pottery
    "glazed_celadon":   (192,  0, 224,  32),  # 32x32 cool jade-celadon glazed pottery
    "wet_clay":         (224,  0, 256,  32),  # 32x32 smooth blue-grey potter's clay
    "kiln_ember":       (64,  32,  96,  64),  # 32x32 glowing orange-gold kiln hearth
    "ash_plaster":      (96,  32, 128,  64),  # 32x32 cream lime-ash plaster trim
    "tuff_base":        (128, 32, 160,  64),  # 32x32 dark volcanic tuff retaining stone
    "timber_beam":      (160, 32, 192,  64),  # 32x32 weathered kiln-shed cedar timber
    "tile_roof":        (192, 32, 224,  64),  # 32x32 ribbed terracotta roof tiles
    "lantern_warm":     (224, 32, 256,  64),  # 32x32 warm amber ceramic lantern glass
    "dry_fern":         (0,   64,  32,  96),  # 32x32 earthy sage potted fern
    "hemp_rope":        (32,  64,  64,  96),  # 32x32 braided straw rope
    "shide_paper":      (64,  64,  96,  96),  # 32x32 folded white paper talisman
    "gold_seal":        (96,  64, 128,  96),  # 32x32 gilded kiln-crest inlay
    "shovel_diamond":   (128, 64, 160,  96),  # 32x32 preview diamond shovel blade
    "shovel_iron":      (160, 64, 192,  96),  # 32x32 preview iron shovel blade
    "tool_wood":        (192, 64, 224,  96),  # 32x32 preview wooden handle
    "token_amber":      (224, 64, 256,  96),  # 32x32 preview token crystal
    "mud_top":          (0,   96,  32, 128),  # 32x32 packed earth floor top
    "terracotta_top":   (32,  96,  64, 128),  # 32x32 carved terracotta paver top
}


def build_atlas() -> Image.Image:
    img = Image.new("RGBA", (TEX_SIZE, TEX_SIZE), (36, 28, 24, 255))
    px = img.load()

    # 0. Central Potter's Wheel & Clay Leyline Basin (0..64, 0..64)
    cx, cy = 31.5, 31.5
    for y in range(64):
        for x in range(64):
            r = math.hypot(x - cx, y - cy) / 32.0
            ang = math.atan2(y - cy, x - cx)
            fine = hash2(x, y, 3)
            spiral = abs(math.sin(r * 14.0 - ang * 2.0)) < 0.16
            ring = abs(r - 0.72) < 0.06 or abs(r - 0.36) < 0.05
            if r < 0.22:
                g = max(0.0, 1.0 - r / 0.22)
                c = (232 + 22 * g, 154 + 68 * g, 64 + 42 * g)
            elif ring:
                c = (196 + fine * 22, 102 + fine * 18, 66 + fine * 12)
            elif spiral and r < 0.88:
                c = (158 + fine * 20, 134 + fine * 16, 118 + fine * 14)
            else:
                base = 114 + fine * 14 - r * 18
                c = (base * 0.98, base * 0.90, base * 0.84)
            px[x, y] = clamp_rgb(*c)

    def fill_tile(name: str, fn):
        x0, y0, x1, y1 = UV[name]
        for ty in range(y1 - y0):
            for tx in range(x1 - x0):
                px[x0 + tx, y0 + ty] = clamp_rgb(*fn(tx, ty))

    # Rammed earth horizontal strata
    fill_tile("rammed_earth", lambda x, y: (
        142 + math.sin(y * 0.55) * 18 + (hash2(x, y, 10) - 0.5) * 14,
        104 + math.sin(y * 0.55 + 0.3) * 14 + (hash2(x, y, 11) - 0.5) * 12,
        74 + math.sin(y * 0.55) * 10 + (hash2(x, y, 12) - 0.5) * 10,
    ))

    # Mud bricks
    def mud_brick_fn(x, y):
        n = (hash2(x, y, 21) - 0.5) * 14
        mortar = (y in (0, 15, 16, 31)) or (y < 16 and x in (0, 15, 16, 31)) or (y >= 16 and x in (7, 8, 23, 24))
        if mortar:
            return (78 + n * 0.4, 62 + n * 0.4, 52 + n * 0.4)
        straw = hash2(x, y, 23) > 0.94
        if straw:
            return (176, 152, 108)
        return (126 + n, 98 + n * 0.8, 78 + n * 0.7)
    fill_tile("mud_brick", mud_brick_fn)

    # Terracotta
    def terra_fn(x, y):
        n = (hash2(x, y, 31) - 0.5) * 14
        band = 10 if y in (2, 3, 28, 29) else 0
        return (168 + n + band, 88 + n * 0.7 + band * 0.5, 62 + n * 0.5)
    fill_tile("terracotta", terra_fn)

    # Glazed vermilion
    fill_tile("glazed_vermilion", lambda x, y: (
        192 + (24 if (x + y) % 16 < 3 else 0) + (hash2(x, y, 41) - 0.5) * 10,
        68 + (16 if (x + y) % 16 < 3 else 0) + (hash2(x, y, 42) - 0.5) * 8,
        52 + (hash2(x, y, 43) - 0.5) * 8,
    ))

    # Glazed celadon
    fill_tile("glazed_celadon", lambda x, y: (
        118 + (22 if (x + y) % 16 < 3 else 0) + (hash2(x, y, 51) - 0.5) * 10,
        166 + (22 if (x + y) % 16 < 3 else 0) + (hash2(x, y, 52) - 0.5) * 10,
        148 + (18 if (x + y) % 16 < 3 else 0) + (hash2(x, y, 53) - 0.5) * 10,
    ))

    # Wet clay
    fill_tile("wet_clay", lambda x, y: (
        148 + (hash2(x, y, 61) - 0.5) * 12,
        152 + (hash2(x, y, 62) - 0.5) * 12,
        162 + (hash2(x, y, 63) - 0.5) * 12,
    ))

    # Kiln ember
    def ember_fn(x, y):
        r = math.hypot(x - 15.5, y - 15.5) / 16.0
        g = max(0.0, 1.0 - r * 0.85)
        n = hash2(x, y, 71) * 28
        return (215 + 40 * g, 96 + 110 * g + n * 0.5, 28 + 40 * g)
    fill_tile("kiln_ember", ember_fn)

    # Ash plaster
    fill_tile("ash_plaster", lambda x, y: (
        214 + (hash2(x, y, 81) - 0.5) * 12,
        204 + (hash2(x, y, 82) - 0.5) * 12,
        186 + (hash2(x, y, 83) - 0.5) * 10,
    ))

    # Tuff base
    fill_tile("tuff_base", lambda x, y: (
        78 + (hash2(x, y, 91) - 0.5) * 18,
        76 + (hash2(x, y, 92) - 0.5) * 18,
        72 + (hash2(x, y, 93) - 0.5) * 16,
    ))

    # Timber beam
    fill_tile("timber_beam", lambda x, y: (
        92 + math.sin(y * 0.7) * 8 + (hash2(x, y, 101) - 0.5) * 10,
        62 + math.sin(y * 0.7) * 6 + (hash2(x, y, 102) - 0.5) * 8,
        42 + (hash2(x, y, 103) - 0.5) * 6,
    ))

    # Ribbed terracotta tile roof
    def roof_fn(x, y):
        rib = math.sin(x * math.pi / 4.0) * 18
        seam = -20 if y % 8 == 0 else 0
        n = (hash2(x, y, 111) - 0.5) * 10
        return (156 + rib + seam + n, 76 + rib * 0.5 + seam * 0.6 + n * 0.6, 54 + rib * 0.3 + seam * 0.5)
    fill_tile("tile_roof", roof_fn)

    # Warm ceramic lantern
    def lantern_fn(x, y):
        border = x < 3 or x > 28 or y < 3 or y > 28
        if border:
            return (86, 54, 38)
        r = math.hypot(x - 15.5, y - 15.5) / 14.0
        g = max(0.0, 1.0 - r * 0.55)
        return (248, 198 + 40 * g, 104 + 55 * g)
    fill_tile("lantern_warm", lantern_fn)

    # Dry fern
    fill_tile("dry_fern", lambda x, y: (
        86 + (hash2(x, y, 121) - 0.5) * 20,
        124 + (hash2(x, y, 122) - 0.5) * 26,
        76 + (hash2(x, y, 123) - 0.5) * 16,
    ))

    # Hemp rope
    fill_tile("hemp_rope", lambda x, y: (
        186 + (16 if (x + y) % 4 < 2 else -14),
        158 + (14 if (x + y) % 4 < 2 else -12),
        104 + (10 if (x + y) % 4 < 2 else -10),
    ))

    # Shide paper
    fill_tile("shide_paper", lambda x, y: (
        238 + (hash2(x, y, 131) - 0.5) * 8,
        236 + (hash2(x, y, 132) - 0.5) * 8,
        228 + (hash2(x, y, 133) - 0.5) * 8,
    ))

    # Gold seal
    fill_tile("gold_seal", lambda x, y: (
        222 + (hash2(x, y, 141) - 0.5) * 16,
        178 + (hash2(x, y, 142) - 0.5) * 16,
        74 + (hash2(x, y, 143) - 0.5) * 12,
    ))

    # Preview tools & tokens
    fill_tile("shovel_diamond", lambda x, y: (86 + (x % 4) * 6, 214 + (y % 4) * 4, 224))
    fill_tile("shovel_iron", lambda x, y: (196 + (x % 4) * 4, 200 + (y % 4) * 4, 206))
    fill_tile("tool_wood", lambda x, y: (128 + (y % 4) * 4, 88 + (y % 4) * 3, 52))
    fill_tile("token_amber", lambda x, y: (234, 168 + (x % 5) * 5, 68))

    # Floor tops
    fill_tile("mud_top", lambda x, y: (
        128 + (hash2(x, y, 151) - 0.5) * 16,
        102 + (hash2(x, y, 152) - 0.5) * 14,
        78 + (hash2(x, y, 153) - 0.5) * 12,
    ))
    fill_tile("terracotta_top", lambda x, y: (
        162 + (12 if (x in (0, 31) or y in (0, 31)) else 0) + (hash2(x, y, 161) - 0.5) * 12,
        94 + (8 if (x in (0, 31) or y in (0, 31)) else 0) + (hash2(x, y, 162) - 0.5) * 10,
        66 + (hash2(x, y, 163) - 0.5) * 8,
    ))

    return img


def add_kiln_pedestal(m: ModelBuilder, idx: int, x: float, base_y: float, z: float, ornate: int = 0) -> tuple[float, float, float]:
    """Chamfered terracotta & mud-brick pottery pedestal; returns item display center >= 3.8u above dish."""
    m.push_group(f"pedestal_body_{idx}", origin=(x, base_y, z), color=2)
    h_tot = 12.5 if ornate == 0 else (13.5 if ornate == 1 else 14.5)
    trim = "ash_plaster" if ornate == 0 else ("glazed_celadon" if ornate == 1 else "gold_seal")
    body = "mud_brick" if ornate == 0 else "terracotta"
    m.profile_mesh(
        f"ped_urn_{idx}",
        (x, base_y, z),
        sides=8,
        rings=[
            (0.0, 5.4),
            (2.2, 4.6),
            (h_tot * 0.52, 3.6),
            (h_tot - 2.4, 5.2),
            (h_tot, 5.8),
        ],
        materials=["tuff_base", body, body, trim],
        caps=("tuff_base", "terracotta_top"),
    )
    if ornate >= 2:
        m.profile_mesh(
            f"ped_collar_{idx}",
            (x, base_y + h_tot - 1.2, z),
            sides=8,
            rings=[(0.0, 6.2), (1.4, 6.0)],
            materials=["glazed_vermilion"],
            caps=(None, None),
        )
    m.pop_group()
    return (x, base_y + h_tot + 4.2, z)


def add_amphora(m: ModelBuilder, name: str, x: float, y: float, z: float, scale: float = 1.0, glaze: str = "glazed_celadon"):
    m.profile_mesh(
        name,
        (x, y, z),
        sides=8,
        rings=[
            (0.0, 2.2 * scale),
            (2.4 * scale, 4.0 * scale),
            (5.8 * scale, 4.2 * scale),
            (8.2 * scale, 2.2 * scale),
            (10.0 * scale, 2.8 * scale),
        ],
        materials=["terracotta", glaze, glaze, "ash_plaster"],
        caps=("terracotta", "wet_clay"),
    )


def add_beehive_kiln(m: ModelBuilder, name: str, x: float, y: float, z: float, radius: float, height: float, flue_h: float, facing_angle: float = 40.0):
    """Curved earthen beehive kiln dome with glowing ember firebox & tapered flue."""
    m.profile_mesh(
        f"{name}_dome",
        (x, y, z),
        sides=10,
        rings=[
            (0.0, radius * 1.06),
            (height * 0.28, radius),
            (height * 0.60, radius * 0.82),
            (height * 0.85, radius * 0.50),
            (height, radius * 0.24),
        ],
        materials=["tuff_base", "rammed_earth", "mud_brick", "terracotta"],
        caps=("tuff_base", "terracotta_top"),
    )
    # Tapered flue chimney
    m.profile_mesh(
        f"{name}_flue",
        (x, y + height - 1.0, z),
        sides=8,
        rings=[(0.0, radius * 0.28), (flue_h * 0.7, radius * 0.22), (flue_h, radius * 0.27)],
        materials=["terracotta", "ash_plaster"],
        caps=(None, "kiln_ember"),
    )
    # Firebox mouth facing toward plaza center
    ang = math.radians(facing_angle)
    fx = x + math.sin(ang) * (radius * 0.82)
    fz = z + math.cos(ang) * (radius * 0.82)
    m.cube(f"{name}_mouth_frame", (fx, y + height * 0.25, fz), (radius * 0.55, height * 0.44, 3.2), "mud_brick", "terracotta", rotation=(0, facing_angle, 0))
    m.cube(f"{name}_mouth_ember", (fx + math.sin(ang) * 0.6, y + height * 0.23, fz + math.cos(ang) * 0.6), (radius * 0.36, height * 0.30, 2.4), "kiln_ember", rotation=(0, facing_angle, 0))


def build_tier_0():
    m = ModelBuilder("haniyasu_tier_0", NS, UV)
    idle_tracks = {}

    m.push_group("static_body", color=0)
    # Octagonal rammed-earth plinth
    m.profile_mesh(
        "t0_plinth",
        (0, 0, 0),
        sides=8,
        rings=[(0.0, 33.5), (3.5, 32.5), (6.0, 30.0)],
        materials=["tuff_base", "rammed_earth"],
        caps=("tuff_base", "mud_top"),
    )
    # Central potter's wheel leyline basin
    m.profile_mesh(
        "t0_center_wheel",
        (0, 6.0, 0),
        sides=12,
        rings=[(0.0, 12.5), (2.4, 11.2), (3.4, 10.6)],
        materials=["terracotta", "ash_plaster"],
        caps=(None, "clay_wheel"),
    )
    # Gentle south terracotta ramp (+Z)
    m.sloped_ramp_mesh("t0_south_ramp", (0, 0, 34.0), width=14.0, length=10.5, h_low=0.8, h_high=6.0, direction="+Z", top_mat="terracotta_top", side_mat="mud_brick")

    # Asymmetric NW beehive clay kiln
    add_beehive_kiln(m, "t0_nw_kiln", -16.5, 6.0, -16.5, radius=10.5, height=22.0, flue_h=12.0, facing_angle=45.0)
    # Flanking earthen clay mound & fern pot
    m.spire_mesh("t0_w_clay_mound", (-23.5, 6.0, -7.5), height=11.0, base_r=6.0, tip_offset=(1.2, -0.8), sides=7, seed=4, mat="wet_clay", cap_mat="dry_fern")

    # Asymmetric NE wooden drying rack & glazed pottery
    m.cube("t0_rack_post_a", (14.0, 16.5, -18.5), (2.4, 21.0, 2.4), "timber_beam", rotation=(0, -25, 0))
    m.cube("t0_rack_post_b", (21.0, 16.5, -13.0), (2.4, 21.0, 2.4), "timber_beam", rotation=(0, -25, 0))
    m.cube("t0_rack_beam", (17.5, 25.5, -15.8), (12.0, 2.2, 2.8), "timber_beam", "tile_roof", rotation=(0, -25, 0))
    m.cube("t0_rack_awning", (17.5, 28.2, -15.8), (14.0, 1.8, 7.5), "tile_roof", rotation=(18, -25, 0))
    add_amphora(m, "t0_amphora_celadon", 16.0, 6.0, -15.0, scale=0.85, glaze="glazed_celadon")
    add_amphora(m, "t0_amphora_vermilion", 21.0, 6.0, -11.0, scale=0.65, glaze="glazed_vermilion")
    m.pop_group()

    # 4 pedestals (strict legacy y,z,x: N, W, E, S)
    ped_coords = [(0.0, 6.0, -24.5), (-24.5, 6.0, 0.0), (24.5, 6.0, 0.0), (0.0, 6.0, 24.5)]
    slots = []
    for i, (px, py, pz) in enumerate(ped_coords):
        spos = add_kiln_pedestal(m, i, px, py, pz, ornate=0)
        slots.append(spos)
        m.push_group(f"slot_{i}", origin=spos, color=4)
        add_preview_tool(m, "shovel", i, spos, "shovel_iron" if i % 2 == 0 else "shovel_diamond", "tool_wood")
        m.pop_group()
        idle_tracks[f"slot_{i}"] = make_slot_idle_track(NS, f"t0/slot_{i}", 6.0, bob=1.2, phase_idx=i)

    # Animated decorations
    m.push_group("t0_clay_core", origin=(0.0, 18.0, 0.0), color=5)
    m.crystal_mesh("t0_core_gem", (0.0, 18.0, 0.0), 3.6, 5.2, "token_amber", sides=6)
    m.profile_mesh("t0_core_ring", (0.0, 18.0, 0.0), sides=8, rings=[(-0.8, 6.2), (0.8, 6.2)], materials=["glazed_celadon"], caps=(None, None))
    m.pop_group()
    idle_tracks["t0_clay_core"] = make_float_spin_track(NS, "t0/core", 6.0, bob=2.0, spin_deg=360.0)

    m.push_group("t0_lantern_swing", origin=(17.5, 24.5, -15.8), color=3)
    m.cube("t0_lantern_cord", (17.5, 22.8, -15.8), (0.6, 3.2, 0.6), "hemp_rope")
    m.cube("t0_lantern_body", (17.5, 19.6, -15.8), (3.4, 4.2, 3.4), "lantern_warm", "terracotta", "terracotta")
    m.pop_group()
    idle_tracks["t0_lantern_swing"] = make_sway_track(NS, "t0/lantern", 6.0, amp_x=4.5, amp_z=3.5)

    return m, slots, [{"name": "idle", "length": 6.0, "tracks": idle_tracks}]


def build_tier_1():
    m = ModelBuilder("haniyasu_tier_1", NS, UV)
    idle_tracks = {}

    m.push_group("static_body", color=0)
    # 2-tier stepped terrace (12-sided lower + 8-sided upper) echoing legacy y=-1 / y=0
    m.profile_mesh(
        "t1_lower_terrace",
        (0, 0, 0),
        sides=12,
        rings=[(0.0, 56.0), (4.5, 55.0), (7.5, 52.5)],
        materials=["tuff_base", "rammed_earth"],
        caps=("tuff_base", "mud_top"),
    )
    m.profile_mesh(
        "t1_upper_terrace",
        (0, 7.5, 0),
        sides=8,
        rings=[(0.0, 34.0), (4.0, 33.0), (6.5, 31.5)],
        materials=["mud_brick", "terracotta"],
        caps=(None, "terracotta_top"),
    )
    # Central spirit potter's wheel
    m.profile_mesh(
        "t1_center_wheel",
        (0, 14.0, 0),
        sides=14,
        rings=[(0.0, 14.5), (2.6, 13.0), (3.8, 12.2)],
        materials=["terracotta", "gold_seal"],
        caps=(None, "clay_wheel"),
    )
    # South & East ramps
    m.sloped_ramp_mesh("t1_ramp_s_lo", (0, 0, 56.5), width=16.0, length=11.0, h_low=0.8, h_high=7.5, direction="+Z", top_mat="terracotta_top", side_mat="mud_brick")
    m.sloped_ramp_mesh("t1_ramp_s_hi", (0, 7.5, 34.5), width=13.0, length=9.5, h_low=0.5, h_high=6.5, direction="+Z", top_mat="terracotta_top", side_mat="mud_brick")
    m.sloped_ramp_mesh("t1_ramp_e_lo", (56.5, 0, 0), width=14.0, length=10.0, h_low=0.8, h_high=7.5, direction="+X", top_mat="terracotta_top", side_mat="mud_brick")

    # Asymmetric NW-to-N 2-chamber Climbing Kiln (Noborigama)
    add_beehive_kiln(m, "t1_kiln_lower", -34.0, 7.5, -24.0, radius=13.0, height=26.0, flue_h=8.0, facing_angle=55.0)
    add_beehive_kiln(m, "t1_kiln_upper", -22.0, 14.0, -34.0, radius=15.0, height=34.0, flue_h=24.0, facing_angle=25.0)
    # Curved terracotta kiln-arch connecting NW kiln to NE drying workshop
    m.bezier_tube_mesh(
        "t1_kiln_flue_arch",
        (-16.0, 36.0, -34.0),
        (4.0, 52.0, -36.0),
        (28.0, 34.0, -28.0),
        radius_start=3.4, radius_mid=2.8, radius_end=3.0,
        segments=8, sides=6, mat="terracotta", accent_mat="ash_plaster", jitter_amp=0.05,
    )

    # NE pottery drying shed with sloped tiled awning & stacked amphorae
    for tag, (px, pz) in [("a", (24.0, -34.0)), ("b", (38.0, -24.0)), ("c", (32.0, -14.0))]:
        m.cube(f"t1_shed_post_{tag}", (px, 23.5, pz), (3.0, 32.0, 3.0), "timber_beam")
    m.cube("t1_shed_roof", (31.0, 41.0, -25.0), (24.0, 2.6, 18.0), "tile_roof", rotation=(16, -32, 0))
    add_amphora(m, "t1_jar_1", 29.0, 7.5, -26.0, scale=1.25, glaze="glazed_celadon")
    add_amphora(m, "t1_jar_2", 36.0, 7.5, -20.0, scale=1.05, glaze="glazed_vermilion")
    add_amphora(m, "t1_jar_3", 23.0, 7.5, -29.0, scale=0.85, glaze="glazed_celadon")
    # SW earthen retaining mound & fern cluster
    m.spire_mesh("t1_sw_mound", (-34.0, 7.5, 26.0), height=16.0, base_r=9.0, tip_offset=(2.0, -1.5), sides=7, seed=9, mat="rammed_earth", cap_mat="dry_fern")
    m.pop_group()

    # 8 pedestals strictly ordered (y, z, x): 4 lower outer cardinal, then 4 upper inner cardinal
    ped_coords = [
        (0.0, 7.5, -44.0), (-44.0, 7.5, 0.0), (44.0, 7.5, 0.0), (0.0, 7.5, 44.0),
        (0.0, 14.0, -23.5), (-23.5, 14.0, 0.0), (23.5, 14.0, 0.0), (0.0, 14.0, 23.5),
    ]
    slots = []
    for i, (px, py, pz) in enumerate(ped_coords):
        spos = add_kiln_pedestal(m, i, px, py, pz, ornate=1 if i >= 4 else 0)
        slots.append(spos)
        m.push_group(f"slot_{i}", origin=spos, color=4)
        if i in (0, 3):
            add_preview_tool(m, "token", i, spos, "token_amber", "tool_wood")
        else:
            add_preview_tool(m, "shovel", i, spos, "shovel_diamond" if i >= 4 else "shovel_iron", "tool_wood")
        m.pop_group()
        idle_tracks[f"slot_{i}"] = make_slot_idle_track(NS, f"t1/slot_{i}", 8.0, bob=1.4, phase_idx=i)

    # Animated decorations
    m.push_group("t1_clay_core", origin=(0.0, 29.0, 0.0), color=5)
    m.crystal_mesh("t1_core_gem", (0.0, 29.0, 0.0), 4.6, 7.0, "token_amber", sides=8)
    m.profile_mesh("t1_core_halo", (0.0, 29.0, 0.0), sides=10, rings=[(-1.0, 8.8), (1.0, 8.8)], materials=["gold_seal"], caps=(None, None))
    m.pop_group()
    idle_tracks["t1_clay_core"] = make_float_spin_track(NS, "t1/core", 8.0, bob=2.6, spin_deg=360.0)

    m.push_group("t1_tablet_orbit", origin=(0.0, 32.0, 0.0), color=6)
    for k in range(4):
        ang = k * math.tau / 4.0
        ox, oz = math.sin(ang) * 16.5, math.cos(ang) * 16.5
        m.cube(f"t1_orbit_tab_{k}", (ox, 32.0, oz), (3.4, 5.0, 1.4), "glazed_celadon" if k % 2 == 0 else "glazed_vermilion", "gold_seal", rotation=(0, math.degrees(ang), 12))
    m.pop_group()
    idle_tracks["t1_tablet_orbit"] = make_float_spin_track(NS, "t1/orbit", 8.0, bob=1.8, spin_deg=-360.0, tilt_x=6.0)

    for tag, (lx, ly, lz), flip in [("l", (25.0, 36.0, -28.0), False), ("r", (35.0, 35.0, -19.0), True)]:
        m.push_group(f"t1_lantern_{tag}", origin=(lx, ly, lz), color=3)
        m.cube(f"t1_lan_cord_{tag}", (lx, ly - 2.2, lz), (0.6, 4.4, 0.6), "hemp_rope")
        m.cube(f"t1_lan_body_{tag}", (lx, ly - 6.0, lz), (3.8, 4.8, 3.8), "lantern_warm", "terracotta", "terracotta")
        m.pop_group()
        idle_tracks[f"t1_lantern_{tag}"] = make_sway_track(NS, f"t1/lan_{tag}", 8.0, amp_x=4.8, amp_z=3.8, phase_flip=flip)

    return m, slots, [{"name": "idle", "length": 8.0, "tracks": idle_tracks}]


def build_tier_2():
    m = ModelBuilder("haniyasu_tier_2", NS, UV)
    idle_tracks = {}

    m.push_group("static_body", color=0)
    # 3-tier grand terracotta & rammed-earth terraced plaza (16 -> 12 -> 8 sides)
    m.profile_mesh(
        "t2_outer_terrace",
        (0, 0, 0),
        sides=16,
        rings=[(0.0, 84.0), (5.0, 83.0), (8.0, 80.5)],
        materials=["tuff_base", "rammed_earth"],
        caps=("tuff_base", "mud_top"),
    )
    m.profile_mesh(
        "t2_mid_terrace",
        (0, 8.0, 0),
        sides=12,
        rings=[(0.0, 58.0), (4.5, 57.0), (7.5, 55.0)],
        materials=["mud_brick", "terracotta"],
        caps=(None, "mud_top"),
    )
    m.profile_mesh(
        "t2_inner_terrace",
        (0, 15.5, 0),
        sides=8,
        rings=[(0.0, 34.0), (4.0, 33.0), (6.5, 31.5)],
        materials=["terracotta", "ash_plaster"],
        caps=(None, "terracotta_top"),
    )
    # Central royal potter's wheel basin
    m.profile_mesh(
        "t2_center_wheel",
        (0, 22.0, 0),
        sides=16,
        rings=[(0.0, 16.0), (3.0, 14.5), (4.5, 13.5)],
        materials=["glazed_vermilion", "gold_seal"],
        caps=(None, "clay_wheel"),
    )
    # 4-way sloped earthen walkways
    for d, (rx, rz) in [("+Z", (0, 84.5)), ("-Z", (0, -84.5)), ("+X", (84.5, 0)), ("-X", (-84.5, 0))]:
        m.sloped_ramp_mesh(f"t2_ramp_out_{d}", (rx, 0, rz), width=18.0, length=12.0, h_low=0.8, h_high=8.0, direction=d, top_mat="terracotta_top", side_mat="mud_brick")
    for d, (rx, rz) in [("+Z", (0, 58.5)), ("+X", (58.5, 0)), ("-X", (-58.5, 0))]:
        m.sloped_ramp_mesh(f"t2_ramp_mid_{d}", (rx, 8.0, rz), width=15.0, length=10.0, h_low=0.5, h_high=7.5, direction=d, top_mat="terracotta_top", side_mat="terracotta")
    m.sloped_ramp_mesh("t2_ramp_in_s", (0, 15.5, 34.5), width=14.0, length=9.5, h_low=0.5, h_high=6.5, direction="+Z", top_mat="terracotta_top", side_mat="terracotta")

    # Iconic South Terracotta Gateway Arch (+Z, between outer ramp and mid south pedestal)
    m.cube("t2_gate_post_l", (-13.5, 31.0, 68.0), (4.8, 46.0, 4.8), "terracotta", "gold_seal", "tuff_base")
    m.cube("t2_gate_post_r", (13.5, 31.0, 68.0), (4.8, 46.0, 4.8), "terracotta", "gold_seal", "tuff_base")
    m.cube("t2_gate_lintel", (0.0, 50.5, 68.0), (36.0, 4.2, 5.6), "timber_beam", "gold_seal")
    m.cube("t2_gate_roof_f", (0.0, 55.2, 71.2), (41.0, 3.0, 8.5), "tile_roof", rotation=(20, 0, 0))
    m.cube("t2_gate_roof_b", (0.0, 55.2, 64.8), (41.0, 3.0, 8.5), "tile_roof", rotation=(-20, 0, 0))

    # Towering Asymmetric NW Royal Climbing Kiln (3 stepped chambers + tall flue)
    add_beehive_kiln(m, "t2_kiln_c1", -52.0, 8.0, -30.0, radius=14.0, height=28.0, flue_h=10.0, facing_angle=62.0)
    add_beehive_kiln(m, "t2_kiln_c2", -40.0, 15.5, -46.0, radius=17.0, height=40.0, flue_h=14.0, facing_angle=42.0)
    add_beehive_kiln(m, "t2_kiln_main", -24.0, 22.0, -56.0, radius=19.0, height=54.0, flue_h=44.0, facing_angle=22.0)

    # Sweeping curved terracotta aqueduct/kiln arch from NW Great Kiln to NE Glaze Cistern Tower
    m.bezier_tube_mesh(
        "t2_grand_arch",
        (-16.0, 68.0, -54.0),
        (14.0, 96.0, -52.0),
        (48.0, 56.0, -34.0),
        radius_start=5.0, radius_mid=4.2, radius_end=4.5,
        segments=10, sides=8, mat="terracotta", accent_mat="gold_seal", jitter_amp=0.04,
    )

    # NE Celadon Glaze Cistern & Royal Pottery Pavilion
    m.profile_mesh(
        "t2_ne_tower",
        (48.0, 8.0, -34.0),
        sides=10,
        rings=[(0.0, 16.0), (14.0, 14.5), (32.0, 12.0), (46.0, 13.5), (50.0, 10.0)],
        materials=["tuff_base", "mud_brick", "ash_plaster", "glazed_celadon"],
        caps=("tuff_base", "tile_roof"),
    )
    m.profile_mesh(
        "t2_ne_tower_roof",
        (48.0, 58.0, -34.0),
        sides=10,
        rings=[(0.0, 18.5), (9.0, 11.0), (18.0, 3.0)],
        materials=["tile_roof", "glazed_vermilion"],
        caps=(None, "gold_seal"),
    )
    add_amphora(m, "t2_royal_urn_1", 34.0, 15.5, -36.0, scale=1.55, glaze="glazed_celadon")
    add_amphora(m, "t2_royal_urn_2", 44.0, 8.0, -18.0, scale=1.35, glaze="glazed_vermilion")
    add_amphora(m, "t2_royal_urn_3", -38.0, 15.5, 32.0, scale=1.25, glaze="glazed_celadon")
    # SW & SE retaining clay-cliff accents
    m.spire_mesh("t2_sw_terrace_rock", (-54.0, 8.0, 34.0), height=24.0, base_r=11.0, tip_offset=(2.5, -2.0), sides=7, seed=17, mat="rammed_earth", cap_mat="dry_fern")
    m.pop_group()

    # 12 pedestals strictly ordered (y, z, x):
    #   4 lowest outer diagonal (y=8.0) -> 4 mid cardinal (y=15.5) -> 4 upper inner cardinal (y=22.0)
    ped_coords = [
        (-56.0, 8.0, -56.0), (56.0, 8.0, -56.0), (-56.0, 8.0, 56.0), (56.0, 8.0, 56.0),
        (0.0, 15.5, -45.0), (-45.0, 15.5, 0.0), (45.0, 15.5, 0.0), (0.0, 15.5, 45.0),
        (0.0, 22.0, -24.0), (-24.0, 22.0, 0.0), (24.0, 22.0, 0.0), (0.0, 22.0, 24.0),
    ]
    slots = []
    for i, (px, py, pz) in enumerate(ped_coords):
        orn = 0 if i < 4 else (1 if i < 8 else 2)
        spos = add_kiln_pedestal(m, i, px, py, pz, ornate=orn)
        slots.append(spos)
        m.push_group(f"slot_{i}", origin=spos, color=4)
        if i in (0, 1, 2):
            add_preview_tool(m, "token", i, spos, "token_amber", "tool_wood")
        else:
            add_preview_tool(m, "shovel", i, spos, "shovel_diamond" if i >= 4 else "shovel_iron", "tool_wood")
        m.pop_group()
        idle_tracks[f"slot_{i}"] = make_slot_idle_track(NS, f"t2/slot_{i}", 12.0, bob=1.5, phase_idx=i)

    # Animated decorations
    m.push_group("t2_clay_core", origin=(0.0, 44.0, 0.0), color=5)
    m.crystal_mesh("t2_core_gem", (0.0, 44.0, 0.0), 6.0, 9.5, "token_amber", sides=8)
    m.profile_mesh("t2_core_band", (0.0, 44.0, 0.0), sides=12, rings=[(-1.4, 11.5), (1.4, 11.5)], materials=["gold_seal"], caps=(None, None))
    m.pop_group()
    idle_tracks["t2_clay_core"] = make_float_spin_track(NS, "t2/core", 12.0, bob=3.4, spin_deg=360.0)

    m.push_group("t2_orbit_in", origin=(0.0, 48.0, 0.0), color=6)
    for k in range(6):
        ang = k * math.tau / 6.0
        ox, oz = math.sin(ang) * 20.5, math.cos(ang) * 20.5
        m.cube(f"t2_orb_in_{k}", (ox, 48.0, oz), (3.8, 5.8, 1.5), "glazed_celadon", "gold_seal", rotation=(0, math.degrees(ang), 14))
    m.pop_group()
    idle_tracks["t2_orbit_in"] = make_float_spin_track(NS, "t2/orbit_in", 12.0, bob=2.2, spin_deg=360.0, tilt_x=8.0, tilt_z=4.0)

    m.push_group("t2_orbit_out", origin=(0.0, 56.0, 0.0), color=6)
    for k in range(6):
        ang = k * math.tau / 6.0 + math.pi / 6.0
        ox, oz = math.sin(ang) * 31.0, math.cos(ang) * 31.0
        m.crystal_mesh(f"t2_orb_out_{k}", (ox, 56.0, oz), 2.4, 4.2, "glazed_vermilion" if k % 2 == 0 else "kiln_ember", sides=6)
    m.pop_group()
    idle_tracks["t2_orbit_out"] = make_float_spin_track(NS, "t2/orbit_out", 12.0, bob=2.8, spin_deg=-360.0, tilt_x=-6.0, tilt_z=5.0)

    # Gate shide & dual hanging lanterns
    m.push_group("t2_gate_shide", origin=(0.0, 48.0, 68.0), color=3)
    for sx in (-6.0, 0.0, 6.0):
        m.cube(f"t2_shide_{sx}", (sx, 45.2, 68.0), (1.8, 4.8, 0.6), "shide_paper", rotation=(0, 0, 12 if sx >= 0 else -12))
    m.pop_group()
    idle_tracks["t2_gate_shide"] = make_sway_track(NS, "t2/shide", 12.0, amp_x=5.5, amp_z=3.0)

    for tag, (lx, ly, lz), flip in [("l", (-13.5, 48.0, 71.5), False), ("r", (13.5, 48.0, 71.5), True)]:
        m.push_group(f"t2_gate_lan_{tag}", origin=(lx, ly, lz), color=3)
        m.cube(f"t2_glan_cord_{tag}", (lx, ly - 2.4, lz), (0.6, 4.8, 0.6), "hemp_rope")
        m.cube(f"t2_glan_body_{tag}", (lx, ly - 6.6, lz), (4.2, 5.2, 4.2), "lantern_warm", "terracotta", "terracotta")
        m.pop_group()
        idle_tracks[f"t2_gate_lan_{tag}"] = make_sway_track(NS, f"t2/glan_{tag}", 12.0, amp_x=4.5, amp_z=3.5, phase_flip=flip)

    return m, slots, [{"name": "idle", "length": 12.0, "tracks": idle_tracks}]


def main():
    recipes = {
        "haniyasu_kiln": [
            "gensokyou:ritual_core",
            "gensokyou:ritual_stone_0",
            "gensokyou:ritual_stone_0",
            "gensokyou:ritual_pedestal",
            "gensokyou:ritual_pedestal",
            "minecraft:mud_bricks",
            "minecraft:mud_bricks",
            "minecraft:clay",
            "minecraft:lantern",
        ],
        "haniyasu_kiln_t1": [
            "gensokyou:haniyasu_kiln",
            "gensokyou:ritual_stone_1",
            "gensokyou:ritual_stone_1",
            "gensokyou:ritual_pedestal",
            "gensokyou:ritual_pedestal",
            "minecraft:terracotta",
            "minecraft:packed_mud",
            "gensokyou:spirit_iron",
            "gensokyou:spirit_iron",
        ],
        "haniyasu_kiln_t2": [
            "gensokyou:haniyasu_kiln_t1",
            "gensokyou:ritual_stone_2",
            "gensokyou:ritual_stone_2",
            "gensokyou:ritual_pedestal",
            "gensokyou:ritual_pedestal",
            "minecraft:dripstone_block",
            "minecraft:calcite",
            "gensokyou:star_silver",
            "gensokyou:refined_cinnabar",
        ],
    }
    run_ritual_build(
        out_dir=OUT,
        ns=NS,
        prefix="haniyasu",
        atlas_img=build_atlas(),
        tier_builders=[build_tier_0, build_tier_1, build_tier_2],
        tier_short_titles=["Haniyasu T0", "Haniyasu T1", "Haniyasu T2"],
        tier_lineup_titles=[
            "Tier 0: Earthen Kiln Hearth (4 slots)",
            "Tier 1: Climbing-Kiln Workshop (8 slots)",
            "Tier 2: Grand Climbing-Kiln Terrace (12 slots)",
        ],
        slot_map_header="Haniyasu Kiln (T0-T2) - Stable Slot Positioning Map (+Z South Front, 16u = 1 block)",
        slot_labels=[
            ["N", "W", "E", "S"],
            ["oN", "oW", "oE", "oS", "iN", "iW", "iE", "iS"],
            ["oNW", "oNE", "oSW", "oSE", "mN", "mW", "mE", "mS", "iN", "iW", "iE", "iS"],
        ],
        pano_label="Haniyasu Kiln (T0 -> T2) True 1:1 Scale Progression Lineup",
        recipes=recipes,
        bg_rgb=(28, 24, 22),
        core_color=(226, 152, 68),
        slot_color=(218, 128, 82),
    )


if __name__ == "__main__":
    main()
