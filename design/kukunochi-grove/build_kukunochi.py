"""Build the 3-tier standalone Blockbench model progression (free format with continuous meshes)
for `gensokyou:kukunochi_circle` (久久能智神庭):
  - Tier 0: 年轮古桩林坛 (Ancient Ring-Stump Grove, ~4.4 x 4.6 x 3.4 blocks, 4 pedestals)
  - Tier 1: 垂樱木庭祠 (Weeping-Cherry Timber Court, ~7.6 x 7.6 x 6.0 blocks, 8 pedestals)
  - Tier 2: 久久能智御神木殿 (Kukunochi Great Sacred-Tree Sanctuary, ~11.4 x 11.4 x 9.6 blocks, 12 pedestals)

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
NS = "kukunochi_grove"

UV = {
    "tree_ring_disc":  (0,    0,  64,  64),  # 64x64 central giant annual tree-ring heartwood disc
    "dark_oak_bark":   (64,   0,  96,  32),  # 32x32 deep gnarled ancient dark-oak bark
    "cherry_bark":     (96,   0, 128,  32),  # 32x32 purplish-brown cherry-tree bark
    "cherry_plank":    (128,  0, 160,  32),  # 32x32 warm rosy cherry timber planks
    "dark_oak_plank":  (160,  0, 192,  32),  # 32x32 dark polished shrine timber
    "heartwood_top":   (192,  0, 224,  32),  # 32x32 carved stump cross-section rings
    "sakura_canopy":   (224,  0, 256,  32),  # 32x32 lush pink cherry-blossom foliage
    "forest_canopy":   (64,  32,  96,  64),  # 32x32 deep sacred cedar/oak emerald foliage
    "mossy_stone":     (96,  32, 128,  64),  # 32x32 mossy forest stone brick
    "deepslate_trim":  (128, 32, 160,  64),  # 32x32 dark chiseled deepslate path & curb
    "lush_moss":       (160, 32, 192,  64),  # 32x32 forest floor moss & fallen petals
    "hemp_rope":       (192, 32, 224,  64),  # 32x32 braided sacred shimenawa rope
    "shide_paper":     (224, 32, 256,  64),  # 32x32 crisp white folded shide paper
    "purple_banner":   (0,   64,  32,  96),  # 32x32 royal violet shrine wood-spirit banner
    "spirit_lantern":  (32,  64,  64,  96),  # 32x32 pale teal-gold forest spirit lantern
    "amber_sap":       (64,  64,  96,  96),  # 32x32 luminous golden heartwood amber core
    "gold_collar":     (96,  64, 128,  96),  # 32x32 aged brass sacred tree ring/finial
    "axe_diamond":     (128, 64, 160,  96),  # 32x32 preview diamond axe head
    "axe_iron":        (160, 64, 192,  96),  # 32x32 preview iron axe head
    "tool_wood":       (192, 64, 224,  96),  # 32x32 preview wooden handle
    "token_sap":       (224, 64, 256,  96),  # 32x32 preview amber-sap token
    "shingle_roof":    (0,   96,  32, 128),  # 32x32 dark cedar-bark shrine roof shingles
}


def build_atlas() -> Image.Image:
    img = Image.new("RGBA", (TEX_SIZE, TEX_SIZE), (24, 26, 22, 255))
    px = img.load()

    # 0. Giant Tree-Ring Heartwood Disc (0..64, 0..64)
    cx, cy = 31.5, 31.5
    for y in range(64):
        for x in range(64):
            r = math.hypot(x - cx, y - cy) / 32.0
            ang = math.atan2(y - cy, x - cx)
            wobble = math.sin(ang * 5.0) * 0.025 + math.cos(ang * 3.0) * 0.02
            rr = r + wobble
            fine = (hash2(x, y, 7) - 0.5) * 14
            if r < 0.18:
                g = max(0.0, 1.0 - r / 0.18)
                c = (232 + 20 * g, 186 + 50 * g, 84 + 45 * g)
            elif r > 0.86:
                c = (68 + fine, 48 + fine * 0.7, 34 + fine * 0.6)
            else:
                ring = math.sin(rr * 38.0)
                if ring > 0.55:
                    c = (138 + fine, 94 + fine * 0.7, 56 + fine * 0.5)
                else:
                    c = (188 + fine, 146 + fine * 0.8, 96 + fine * 0.6)
            px[x, y] = clamp_rgb(*c)

    def fill_tile(name: str, fn):
        x0, y0, x1, y1 = UV[name]
        for ty in range(y1 - y0):
            for tx in range(x1 - x0):
                px[x0 + tx, y0 + ty] = clamp_rgb(*fn(tx, ty))

    fill_tile("dark_oak_bark", lambda x, y: (
        72 + math.sin(x * 1.1 + y * 0.12) * 14 + (hash2(x, y, 11) - 0.5) * 12,
        52 + math.sin(x * 1.1 + y * 0.12) * 10 + (hash2(x, y, 12) - 0.5) * 10,
        36 + (hash2(x, y, 13) - 0.5) * 8,
    ))

    fill_tile("cherry_bark", lambda x, y: (
        86 + (16 if y % 7 == 0 and (x % 9 < 5) else 0) + (hash2(x, y, 21) - 0.5) * 10,
        52 + (10 if y % 7 == 0 and (x % 9 < 5) else 0) + (hash2(x, y, 22) - 0.5) * 8,
        58 + (hash2(x, y, 23) - 0.5) * 8,
    ))

    fill_tile("cherry_plank", lambda x, y: (
        216 - (20 if y % 8 == 0 else 0) + (hash2(x, y, 31) - 0.5) * 10,
        166 - (16 if y % 8 == 0 else 0) + (hash2(x, y, 32) - 0.5) * 10,
        158 - (14 if y % 8 == 0 else 0) + (hash2(x, y, 33) - 0.5) * 8,
    ))

    fill_tile("dark_oak_plank", lambda x, y: (
        88 - (16 if y % 8 == 0 else 0) + (hash2(x, y, 41) - 0.5) * 10,
        62 - (12 if y % 8 == 0 else 0) + (hash2(x, y, 42) - 0.5) * 8,
        40 - (8 if y % 8 == 0 else 0) + (hash2(x, y, 43) - 0.5) * 6,
    ))

    def heartwood_fn(x, y):
        r = math.hypot(x - 15.5, y - 15.5) / 16.0
        n = (hash2(x, y, 51) - 0.5) * 12
        if r > 0.85:
            return (72 + n, 52 + n, 36 + n)
        ring = 18 if math.sin(r * 24.0) > 0.4 else -10
        return (176 + ring + n, 134 + ring * 0.7 + n, 84 + ring * 0.5 + n)
    fill_tile("heartwood_top", heartwood_fn)

    fill_tile("sakura_canopy", lambda x, y: (
        238 + (hash2(x, y, 61) - 0.5) * 24,
        168 + (hash2(x, y, 62) - 0.5) * 34,
        196 + (hash2(x, y, 63) - 0.5) * 26,
    ))

    fill_tile("forest_canopy", lambda x, y: (
        52 + (hash2(x, y, 71) - 0.5) * 20,
        118 + (hash2(x, y, 72) - 0.5) * 28,
        58 + (hash2(x, y, 73) - 0.5) * 18,
    ))

    def mossy_stone_fn(x, y):
        n = (hash2(x, y, 81) - 0.5) * 16
        if hash2(x // 2, y // 2, 82) > 0.65:
            return (68 + n, 114 + n, 64 + n * 0.7)
        seam = (y in (0, 15, 16, 31)) or (x in (0, 15, 16, 31))
        b = 96 if seam else 132
        return (b + n, b + n, b - 2 + n)
    fill_tile("mossy_stone", mossy_stone_fn)

    fill_tile("deepslate_trim", lambda x, y: (
        62 + (hash2(x, y, 91) - 0.5) * 14,
        66 + (hash2(x, y, 92) - 0.5) * 14,
        74 + (hash2(x, y, 93) - 0.5) * 14,
    ))

    def moss_petals_fn(x, y):
        if hash2(x // 3, y // 3, 101) > 0.85:
            return (242, 184, 206)
        n = (hash2(x, y, 102) - 0.5) * 20
        return (68 + n, 126 + n, 62 + n * 0.7)
    fill_tile("lush_moss", moss_petals_fn)

    fill_tile("hemp_rope", lambda x, y: (
        192 + (16 if (x + y) % 4 < 2 else -14),
        164 + (14 if (x + y) % 4 < 2 else -12),
        108 + (10 if (x + y) % 4 < 2 else -10),
    ))

    fill_tile("shide_paper", lambda x, y: (242, 240, 234))

    def banner_fn(x, y):
        gold = (x in (2, 3, 28, 29)) or (12 <= x <= 19 and 10 <= y <= 18 and (x + y) % 2 == 0)
        if gold:
            return (224, 188, 92)
        n = (hash2(x, y, 111) - 0.5) * 12
        return (116 + n, 64 + n, 156 + n)
    fill_tile("purple_banner", banner_fn)

    def spirit_lan_fn(x, y):
        if x < 3 or x > 28 or y < 3 or y > 28:
            return (64, 48, 36)
        r = math.hypot(x - 15.5, y - 15.5) / 14.0
        g = max(0.0, 1.0 - r * 0.5)
        return (176 + 68 * g, 234 + 20 * g, 212 + 32 * g)
    fill_tile("spirit_lantern", spirit_lan_fn)

    fill_tile("amber_sap", lambda x, y: (242, 186 + (x % 5) * 8, 68 + (y % 4) * 8))
    fill_tile("gold_collar", lambda x, y: (224 + (hash2(x, y, 121) - 0.5) * 14, 182 + (hash2(x, y, 122) - 0.5) * 12, 82))
    fill_tile("axe_diamond", lambda x, y: (82 + (x % 4) * 6, 216 + (y % 4) * 4, 226))
    fill_tile("axe_iron", lambda x, y: (198 + (x % 4) * 4, 202 + (y % 4) * 4, 208))
    fill_tile("tool_wood", lambda x, y: (128 + (y % 4) * 4, 88 + (y % 4) * 3, 52))
    fill_tile("token_sap", lambda x, y: (240, 178 + (x % 5) * 6, 72))

    fill_tile("shingle_roof", lambda x, y: (
        74 - (14 if y % 6 == 0 else 0) + (hash2(x, y, 131) - 0.5) * 12,
        54 - (10 if y % 6 == 0 else 0) + (hash2(x, y, 132) - 0.5) * 10,
        46 - (8 if y % 6 == 0 else 0) + (hash2(x, y, 133) - 0.5) * 8,
    ))

    return img


def add_stump_pedestal(m: ModelBuilder, idx: int, x: float, base_y: float, z: float, ornate: int = 0) -> tuple[float, float, float]:
    """Carved ancient tree-stump pedestal with flared roots & heartwood ring top."""
    m.push_group(f"pedestal_body_{idx}", origin=(x, base_y, z), color=2)
    h_tot = 12.6 if ornate == 0 else (13.6 if ornate == 1 else 14.8)
    bark = "dark_oak_bark" if ornate < 2 else "cherry_bark"
    trim = "cherry_plank" if ornate == 1 else ("gold_collar" if ornate == 2 else "dark_oak_bark")
    m.profile_mesh(
        f"ped_stump_{idx}",
        (x, base_y, z),
        sides=8,
        rings=[
            (0.0, 6.2),
            (2.8, 4.6),
            (h_tot * 0.62, 3.8),
            (h_tot - 2.0, 4.8),
            (h_tot, 5.4),
        ],
        materials=[bark, bark, bark, trim],
        caps=("deepslate_trim", "heartwood_top"),
    )
    if ornate >= 1:
        m.profile_mesh(
            f"ped_rope_{idx}",
            (x, base_y + h_tot * 0.52, z),
            sides=8,
            rings=[(0.0, 4.2), (1.6, 4.2)],
            materials=["hemp_rope"],
            caps=(None, None),
        )
    m.pop_group()
    return (x, base_y + h_tot + 4.2, z)


def add_canopy_cloud(m: ModelBuilder, name: str, cx: float, cy: float, cz: float, rx: float, h: float, mat: str, sides: int = 8):
    m.profile_mesh(
        name,
        (cx, cy, cz),
        sides=sides,
        rings=[
            (0.0, rx * 0.72),
            (h * 0.35, rx),
            (h * 0.75, rx * 0.82),
            (h, rx * 0.35),
        ],
        materials=[mat, mat, mat],
        caps=(mat, mat),
    )


def build_tier_0():
    m = ModelBuilder("kukunochi_tier_0", NS, UV)
    idle_tracks = {}

    m.push_group("static_body", color=0)
    # Octagonal mossy forest-stone plinth
    m.profile_mesh(
        "t0_grove_base",
        (0, 0, 0),
        sides=8,
        rings=[(0.0, 34.0), (3.4, 33.0), (5.8, 30.8)],
        materials=["deepslate_trim", "mossy_stone"],
        caps=("deepslate_trim", "lush_moss"),
    )
    # Central giant tree-ring heartwood disc
    m.profile_mesh(
        "t0_ring_disc",
        (0, 5.8, 0),
        sides=12,
        rings=[(0.0, 12.8), (2.4, 11.8), (3.4, 11.2)],
        materials=["dark_oak_bark", "cherry_plank"],
        caps=(None, "tree_ring_disc"),
    )
    # South timber-framed stone ramp (+Z)
    m.sloped_ramp_mesh("t0_south_ramp", (0, 0, 34.5), width=14.0, length=10.5, h_low=0.8, h_high=5.8, direction="+Z", top_mat="deepslate_trim", side_mat="mossy_stone")

    # Asymmetric NW Gnarled Sacred Tree Trunk with Shimenawa & Cherry Bough
    m.bezier_tube_mesh(
        "t0_nw_trunk",
        (-18.5, 5.8, -17.5),
        (-21.5, 22.0, -20.5),
        (-13.0, 38.0, -16.5),
        radius_start=5.8, radius_mid=4.2, radius_end=2.4,
        segments=7, sides=7, mat="dark_oak_bark", accent_mat="lush_moss", jitter_amp=0.10, cap_ends=True,
    )
    # Shimenawa belt around trunk
    m.profile_mesh("t0_shimenawa", (-19.5, 17.5, -18.8), sides=8, rings=[(0.0, 5.2), (2.2, 5.4)], materials=["hemp_rope"], caps=(None, None))
    # Cherry & forest foliage boughs
    add_canopy_cloud(m, "t0_canopy_a", -13.5, 34.0, -16.5, 11.5, 11.0, "sakura_canopy", 7)
    add_canopy_cloud(m, "t0_canopy_b", -22.0, 30.0, -12.0, 8.2, 8.5, "forest_canopy", 7)

    # NE forest stone lantern post
    m.cube("t0_ne_post", (18.5, 16.0, -16.0), (2.8, 20.5, 2.8), "mossy_stone", "deepslate_trim")
    m.cube("t0_ne_arm", (16.5, 25.0, -14.2), (6.5, 1.8, 2.0), "dark_oak_plank", rotation=(0, -40, 0))
    m.pop_group()

    # 4 pedestals (strict legacy y,z,x: N, W, E, S)
    ped_coords = [(0.0, 5.8, -25.0), (-25.0, 5.8, 0.0), (25.0, 5.8, 0.0), (0.0, 5.8, 25.0)]
    slots = []
    for i, (px, py, pz) in enumerate(ped_coords):
        spos = add_stump_pedestal(m, i, px, py, pz, ornate=0)
        slots.append(spos)
        m.push_group(f"slot_{i}", origin=spos, color=4)
        add_preview_tool(m, "axe", i, spos, "axe_iron" if i % 2 == 0 else "axe_diamond", "tool_wood", "gold_collar")
        m.pop_group()
        idle_tracks[f"slot_{i}"] = make_slot_idle_track(NS, f"t0/slot_{i}", 6.0, bob=1.2, phase_idx=i)

    # Animated decorations
    m.push_group("t0_amber_core", origin=(0.0, 18.5, 0.0), color=5)
    m.crystal_mesh("t0_sap_gem", (0.0, 18.5, 0.0), 3.6, 5.4, "amber_sap", sides=6)
    m.profile_mesh("t0_sap_ring", (0.0, 18.5, 0.0), sides=8, rings=[(-0.8, 6.2), (0.8, 6.2)], materials=["cherry_plank"], caps=(None, None))
    m.pop_group()
    idle_tracks["t0_amber_core"] = make_float_spin_track(NS, "t0/core", 6.0, bob=2.2, spin_deg=360.0)

    m.push_group("t0_lantern_swing", origin=(14.5, 24.2, -12.5), color=3)
    m.cube("t0_lan_cord", (14.5, 22.4, -12.5), (0.5, 3.4, 0.5), "hemp_rope")
    m.cube("t0_lan_body", (14.5, 19.2, -12.5), (3.4, 4.2, 3.4), "spirit_lantern", "dark_oak_bark", "dark_oak_bark")
    m.pop_group()
    idle_tracks["t0_lantern_swing"] = make_sway_track(NS, "t0/lantern", 6.0, amp_x=4.5, amp_z=3.5)

    m.push_group("t0_shide_sway", origin=(-15.5, 17.5, -15.5), color=3)
    for k, (sx, sz) in enumerate([(-17.0, -14.2), (-14.5, -16.8)]):
        m.cube(f"t0_shide_{k}", (sx, 14.8, sz), (1.4, 4.2, 0.5), "shide_paper", rotation=(0, 45, 10))
    m.pop_group()
    idle_tracks["t0_shide_sway"] = make_sway_track(NS, "t0/shide", 6.0, amp_x=5.0, amp_z=3.5, phase_flip=True)

    return m, slots, [{"name": "idle", "length": 6.0, "tracks": idle_tracks}]


def build_tier_1():
    m = ModelBuilder("kukunochi_tier_1", NS, UV)
    idle_tracks = {}

    m.push_group("static_body", color=0)
    # 12-sided mossy timber-framed forest court
    m.profile_mesh(
        "t1_outer_court",
        (0, 0, 0),
        sides=12,
        rings=[(0.0, 57.0), (4.2, 56.0), (7.0, 53.5)],
        materials=["deepslate_trim", "mossy_stone"],
        caps=("deepslate_trim", "lush_moss"),
    )
    m.profile_mesh(
        "t1_inner_deck",
        (0, 7.0, 0),
        sides=10,
        rings=[(0.0, 29.0), (3.0, 28.0)],
        materials=["dark_oak_bark"],
        caps=(None, "cherry_plank"),
    )
    m.profile_mesh(
        "t1_ring_disc",
        (0, 10.0, 0),
        sides=14,
        rings=[(0.0, 14.5), (2.6, 13.2), (3.8, 12.4)],
        materials=["dark_oak_bark", "gold_collar"],
        caps=(None, "tree_ring_disc"),
    )
    # South & West timber ramps
    m.sloped_ramp_mesh("t1_ramp_s", (0, 0, 57.5), width=16.0, length=11.0, h_low=0.8, h_high=7.0, direction="+Z", top_mat="deepslate_trim", side_mat="mossy_stone")
    m.sloped_ramp_mesh("t1_ramp_w", (-57.5, 0, 0), width=14.0, length=10.5, h_low=0.8, h_high=7.0, direction="-X", top_mat="deepslate_trim", side_mat="mossy_stone")

    # Asymmetric NW Grand Sacred Camphor-Cherry Tree (sweeping bough arch, sky-open center)
    m.bezier_tube_mesh(
        "t1_main_trunk",
        (-34.0, 7.0, -30.0),
        (-38.0, 34.0, -36.0),
        (-24.0, 62.0, -32.0),
        radius_start=9.2, radius_mid=6.6, radius_end=3.6,
        segments=8, sides=8, mat="dark_oak_bark", accent_mat="lush_moss", jitter_amp=0.10, cap_ends=True,
    )
    # Buttress roots
    for tag, (rx, rz) in [("a", (-44.0, -24.0)), ("b", (-28.0, -42.0)), ("c", (-24.0, -22.0))]:
        m.bezier_tube_mesh(
            f"t1_root_{tag}",
            (-34.0, 17.0, -30.0),
            ((rx - 34.0) * 0.5, 11.0, (rz - 30.0) * 0.5),
            (rx, 7.0, rz),
            radius_start=3.6, radius_mid=2.8, radius_end=2.0,
            segments=5, sides=6, mat="dark_oak_bark", cap_ends=True,
        )
    # Shimenawa belt on trunk
    m.profile_mesh("t1_shimenawa", (-36.0, 24.0, -33.0), sides=10, rings=[(0.0, 7.6), (2.8, 7.8)], materials=["hemp_rope"], caps=(None, None))
    # Living branch-arch curving to NE Timber Torii-Beam
    m.bezier_tube_mesh(
        "t1_branch_arch",
        (-26.0, 52.0, -34.0),
        (4.0, 68.0, -38.0),
        (34.0, 42.0, -28.0),
        radius_start=3.6, radius_mid=2.8, radius_end=2.2,
        segments=9, sides=6, mat="cherry_bark", accent_mat="sakura_canopy", jitter_amp=0.08,
    )
    # Multi-layered cherry & emerald canopy clouds
    add_canopy_cloud(m, "t1_canopy_1", -24.0, 56.0, -32.0, 19.0, 16.0, "sakura_canopy", 8)
    add_canopy_cloud(m, "t1_canopy_2", -40.0, 48.0, -26.0, 14.0, 13.0, "forest_canopy", 8)
    add_canopy_cloud(m, "t1_canopy_3", -12.0, 62.0, -38.0, 12.5, 11.0, "sakura_canopy", 7)

    # NE Timber Shrine Torii-Beam with purple banner
    m.cube("t1_ne_col_a", (30.0, 25.0, -32.0), (3.4, 36.0, 3.4), "cherry_bark", "gold_collar")
    m.cube("t1_ne_col_b", (40.0, 25.0, -22.0), (3.4, 36.0, 3.4), "cherry_bark", "gold_collar")
    m.cube("t1_ne_lintel", (35.0, 44.0, -27.0), (20.0, 3.0, 4.2), "dark_oak_plank", "shingle_roof", rotation=(0, -45, 0))
    m.cube("t1_ne_cap", (35.0, 47.0, -27.0), (23.0, 2.2, 6.0), "shingle_roof", rotation=(0, -45, 0))
    m.pop_group()

    # 8 pedestals strictly ordered (y, z, x): NW, N, NE, W, E, SW, S, SE
    ped_coords = [
        (-31.0, 7.0, -31.0), (0.0, 7.0, -43.0), (31.0, 7.0, -31.0),
        (-43.0, 7.0, 0.0),                      (43.0, 7.0, 0.0),
        (-31.0, 7.0, 31.0),  (0.0, 7.0, 43.0),  (31.0, 7.0, 31.0),
    ]
    # Note: NW pedestal slightly shifted south-east of giant trunk (-22, 7, -22) so zero overlap with trunk at (-34, -30)
    ped_coords[0] = (-21.0, 7.0, -21.0)
    slots = []
    for i, (px, py, pz) in enumerate(ped_coords):
        spos = add_stump_pedestal(m, i, px, py, pz, ornate=1)
        slots.append(spos)
        m.push_group(f"slot_{i}", origin=spos, color=4)
        if i in (0, 2):
            add_preview_tool(m, "token", i, spos, "token_sap", "tool_wood")
        else:
            add_preview_tool(m, "axe", i, spos, "axe_diamond" if i % 2 == 0 else "axe_iron", "tool_wood", "gold_collar")
        m.pop_group()
        idle_tracks[f"slot_{i}"] = make_slot_idle_track(NS, f"t1/slot_{i}", 8.0, bob=1.4, phase_idx=i)

    # Animated decorations
    m.push_group("t1_amber_core", origin=(0.0, 28.5, 0.0), color=5)
    m.crystal_mesh("t1_sap_gem", (0.0, 28.5, 0.0), 4.8, 7.5, "amber_sap", sides=8)
    m.profile_mesh("t1_sap_halo", (0.0, 28.5, 0.0), sides=10, rings=[(-1.0, 9.0), (1.0, 9.0)], materials=["gold_collar"], caps=(None, None))
    m.pop_group()
    idle_tracks["t1_amber_core"] = make_float_spin_track(NS, "t1/core", 8.0, bob=2.6, spin_deg=360.0)

    m.push_group("t1_leaf_orbit", origin=(0.0, 33.0, 0.0), color=6)
    for k in range(6):
        a = k * math.tau / 6.0
        m.cube(f"t1_leaf_{k}", (math.sin(a) * 17.5, 33.0, math.cos(a) * 17.5), (2.8, 1.2, 4.2), "sakura_canopy" if k % 2 == 0 else "forest_canopy", rotation=(18, math.degrees(a), 16))
    m.pop_group()
    idle_tracks["t1_leaf_orbit"] = make_float_spin_track(NS, "t1/orbit", 8.0, bob=1.8, spin_deg=-360.0, tilt_x=6.0)

    # Hanging purple banner & spirit lantern on NE timber gate
    m.push_group("t1_banner_sway", origin=(35.0, 42.5, -27.0), color=3)
    m.cube("t1_purple_ban", (35.0, 35.0, -27.0), (4.6, 13.0, 0.8), "purple_banner", rotation=(0, -45, 0))
    m.pop_group()
    idle_tracks["t1_banner_sway"] = make_sway_track(NS, "t1/banner", 8.0, amp_x=5.0, amp_z=3.8)

    m.push_group("t1_lantern_ne", origin=(31.0, 42.5, -31.0), color=3)
    m.cube("t1_lan_cord", (31.0, 39.8, -31.0), (0.5, 5.2, 0.5), "hemp_rope")
    m.cube("t1_lan_body", (31.0, 35.6, -31.0), (4.0, 4.8, 4.0), "spirit_lantern", "dark_oak_bark", "dark_oak_bark")
    m.pop_group()
    idle_tracks["t1_lantern_ne"] = make_sway_track(NS, "t1/lan_ne", 8.0, amp_x=4.5, amp_z=3.5, phase_flip=True)

    return m, slots, [{"name": "idle", "length": 8.0, "tracks": idle_tracks}]


def build_tier_2():
    m = ModelBuilder("kukunochi_tier_2", NS, UV)
    idle_tracks = {}

    m.push_group("static_body", color=0)
    # 16-sided ancient forest sanctuary with radial timber/stone terrace
    m.profile_mesh(
        "t2_outer_base",
        (0, 0, 0),
        sides=16,
        rings=[(0.0, 88.0), (5.0, 87.0), (8.0, 84.5)],
        materials=["deepslate_trim", "mossy_stone"],
        caps=("deepslate_trim", "lush_moss"),
    )
    m.profile_mesh(
        "t2_inner_court",
        (0, 8.0, 0),
        sides=12,
        rings=[(0.0, 48.0), (3.8, 47.0), (6.0, 45.5)],
        materials=["dark_oak_bark", "cherry_plank"],
        caps=(None, "lush_moss"),
    )
    m.profile_mesh(
        "t2_ring_disc",
        (0, 14.0, 0),
        sides=16,
        rings=[(0.0, 17.5), (3.0, 16.0), (4.5, 15.0)],
        materials=["dark_oak_bark", "gold_collar"],
        caps=(None, "tree_ring_disc"),
    )
    # 4 sloped stone-and-timber approaches
    for d, (rx, rz) in [("+Z", (0, 88.5)), ("-Z", (0, -88.5)), ("+X", (88.5, 0)), ("-X", (-88.5, 0))]:
        m.sloped_ramp_mesh(f"t2_ramp_out_{d}", (rx, 0, rz), width=18.0, length=12.0, h_low=0.8, h_high=8.0, direction=d, top_mat="deepslate_trim", side_mat="mossy_stone")
    for d, (rx, rz) in [("+Z", (0, 49.0)), ("+X", (49.0, 0)), ("-X", (-49.0, 0))]:
        m.sloped_ramp_mesh(f"t2_ramp_in_{d}", (rx, 8.0, rz), width=15.0, length=10.5, h_low=0.5, h_high=6.0, direction=d, top_mat="cherry_plank", side_mat="dark_oak_bark")

    # South Dark-Oak & Cherry Shrine Gate (+Z)
    m.cube("t2_gate_l", (-14.5, 33.0, 72.0), (4.8, 50.0, 4.8), "dark_oak_bark", "gold_collar", "deepslate_trim")
    m.cube("t2_gate_r", (14.5, 33.0, 72.0), (4.8, 50.0, 4.8), "dark_oak_bark", "gold_collar", "deepslate_trim")
    m.cube("t2_gate_tie", (0.0, 49.0, 72.0), (35.0, 3.0, 3.6), "cherry_plank")
    m.cube("t2_gate_lintel", (0.0, 56.0, 72.0), (42.0, 4.2, 5.4), "dark_oak_plank", "shingle_roof")
    m.cube("t2_gate_roof_f", (0.0, 60.5, 75.5), (46.0, 3.0, 9.2), "shingle_roof", rotation=(20, 0, 0))
    m.cube("t2_gate_roof_b", (0.0, 60.5, 68.5), (46.0, 3.0, 9.2), "shingle_roof", rotation=(-20, 0, 0))

    # Towering Asymmetric NW Great Sacred Mother-Tree (twisted multi-segment trunk + buttress roots)
    m.bezier_tube_mesh(
        "t2_mother_trunk",
        (-48.0, 8.0, -44.0),
        (-54.0, 54.0, -52.0),
        (-30.0, 102.0, -46.0),
        radius_start=14.0, radius_mid=10.2, radius_end=5.4,
        segments=10, sides=8, mat="dark_oak_bark", accent_mat="lush_moss", jitter_amp=0.10, cap_ends=True,
    )
    for tag, (rx, rz) in [("a", (-66.0, -34.0)), ("b", (-40.0, -64.0)), ("c", (-32.0, -34.0)), ("d", (-58.0, -56.0))]:
        m.bezier_tube_mesh(
            f"t2_root_{tag}",
            (-48.0, 24.0, -44.0),
            ((rx - 48.0) * 0.5, 14.0, (rz - 44.0) * 0.5),
            (rx, 8.0, rz),
            radius_start=5.0, radius_mid=3.8, radius_end=2.4,
            segments=6, sides=6, mat="dark_oak_bark", cap_ends=True,
        )
    # Massive braided shimenawa waist-rope on Great Tree
    m.profile_mesh("t2_shimenawa", (-51.0, 34.0, -48.0), sides=12, rings=[(0.0, 12.2), (4.0, 12.6)], materials=["hemp_rope"], caps=(None, None))

    # Sweeping Living Sacred Branch-Arch spanning from NW Mother-Tree to NE Cherry Tree & Bell-Pavilion
    m.bezier_tube_mesh(
        "t2_living_arch",
        (-34.0, 82.0, -48.0),
        (10.0, 114.0, -54.0),
        (52.0, 68.0, -38.0),
        radius_start=5.5, radius_mid=4.2, radius_end=3.4,
        segments=10, sides=8, mat="cherry_bark", accent_mat="sakura_canopy", jitter_amp=0.07,
    )
    # Grand layered cherry-blossom & sacred-cedar crown canopies (framing central skylight!)
    add_canopy_cloud(m, "t2_crown_1", -30.0, 94.0, -46.0, 28.0, 24.0, "sakura_canopy", 9)
    add_canopy_cloud(m, "t2_crown_2", -54.0, 82.0, -38.0, 22.0, 20.0, "forest_canopy", 8)
    add_canopy_cloud(m, "t2_crown_3", -12.0, 104.0, -52.0, 19.0, 16.0, "sakura_canopy", 8)
    add_canopy_cloud(m, "t2_crown_4", 48.0, 74.0, -40.0, 20.0, 18.0, "sakura_canopy", 8)

    # NE Ancient Cherry Tree & Timber Bell-Pavilion
    m.bezier_tube_mesh(
        "t2_ne_cherry_trunk",
        (54.0, 8.0, -40.0),
        (58.0, 38.0, -44.0),
        (48.0, 74.0, -40.0),
        radius_start=8.5, radius_mid=6.0, radius_end=3.4,
        segments=8, sides=7, mat="cherry_bark", accent_mat="lush_moss", jitter_amp=0.09, cap_ends=True,
    )
    # Small timber bell-frame nestled beside NE tree
    m.cube("t2_bell_post_a", (40.0, 26.0, -26.0), (3.2, 36.0, 3.2), "dark_oak_bark")
    m.cube("t2_bell_post_b", (50.0, 26.0, -18.0), (3.2, 36.0, 3.2), "dark_oak_bark")
    m.cube("t2_bell_roof", (45.0, 46.0, -22.0), (19.0, 3.2, 11.0), "shingle_roof", rotation=(14, -38, 0))
    m.pop_group()

    # 12 pedestals strictly ordered (y, z, x):
    #   oNW, oNE, iNW, iN, iNE, iW, iE, iSW, iS, iSE, oSW, oSE
    ped_coords = [
        (-62.0, 8.0, -62.0), (62.0, 8.0, -62.0),
        (-28.0, 14.0, -28.0), (0.0, 14.0, -35.0), (28.0, 14.0, -28.0),
        (-35.0, 14.0, 0.0),                        (35.0, 14.0, 0.0),
        (-28.0, 14.0, 28.0),  (0.0, 14.0, 35.0),   (28.0, 14.0, 28.0),
        (-62.0, 8.0, 62.0),   (62.0, 8.0, 62.0),
    ]
    slots = []
    for i, (px, py, pz) in enumerate(ped_coords):
        orn = 2 if py > 10.0 else 1
        spos = add_stump_pedestal(m, i, px, py, pz, ornate=orn)
        slots.append(spos)
        m.push_group(f"slot_{i}", origin=spos, color=4)
        if i in (0, 1, 10):
            add_preview_tool(m, "token", i, spos, "token_sap", "tool_wood")
        else:
            add_preview_tool(m, "axe", i, spos, "axe_diamond" if orn == 2 else "axe_iron", "tool_wood", "gold_collar")
        m.pop_group()
        idle_tracks[f"slot_{i}"] = make_slot_idle_track(NS, f"t2/slot_{i}", 12.0, bob=1.5, phase_idx=i)

    # Animated decorations
    m.push_group("t2_heartwood_core", origin=(0.0, 44.0, 0.0), color=5)
    m.crystal_mesh("t2_sap_gem", (0.0, 44.0, 0.0), 6.2, 9.8, "amber_sap", sides=8)
    m.profile_mesh("t2_sap_ring", (0.0, 44.0, 0.0), sides=12, rings=[(-1.4, 11.8), (1.4, 11.8)], materials=["gold_collar"], caps=(None, None))
    m.pop_group()
    idle_tracks["t2_heartwood_core"] = make_float_spin_track(NS, "t2/core", 12.0, bob=3.4, spin_deg=360.0)

    m.push_group("t2_leaf_orbit_in", origin=(0.0, 50.0, 0.0), color=6)
    for k in range(6):
        a = k * math.tau / 6.0
        m.cube(f"t2_lorb_in_{k}", (math.sin(a) * 22.0, 50.0, math.cos(a) * 22.0), (3.4, 1.4, 5.2), "sakura_canopy", rotation=(20, math.degrees(a), 16))
    m.pop_group()
    idle_tracks["t2_leaf_orbit_in"] = make_float_spin_track(NS, "t2/orbit_in", 12.0, bob=2.2, spin_deg=360.0, tilt_x=8.0, tilt_z=4.0)

    m.push_group("t2_leaf_orbit_out", origin=(0.0, 58.0, 0.0), color=6)
    for k in range(8):
        a = k * math.tau / 8.0
        m.crystal_mesh(f"t2_lorb_out_{k}", (math.sin(a) * 33.0, 58.0, math.cos(a) * 33.0), 2.2, 3.8, "forest_canopy" if k % 2 == 0 else "amber_sap", sides=6)
    m.pop_group()
    idle_tracks["t2_leaf_orbit_out"] = make_float_spin_track(NS, "t2/orbit_out", 12.0, bob=2.8, spin_deg=-360.0, tilt_x=-6.0, tilt_z=5.0)

    # South gate purple banners & spirit lanterns
    m.push_group("t2_gate_banners", origin=(0.0, 48.0, 72.0), color=3)
    for sx in (-7.5, 0.0, 7.5):
        m.cube(f"t2_gban_{sx}", (sx, 42.0, 72.0), (3.2 if sx == 0 else 2.2, 10.5 if sx == 0 else 7.5, 0.7), "purple_banner" if sx == 0 else "shide_paper")
    m.pop_group()
    idle_tracks["t2_gate_banners"] = make_sway_track(NS, "t2/gban", 12.0, amp_x=5.2, amp_z=3.4)

    for tag, (lx, ly, lz), flip in [("l", (-14.5, 53.0, 75.5), False), ("r", (14.5, 53.0, 75.5), True)]:
        m.push_group(f"t2_gate_lan_{tag}", origin=(lx, ly, lz), color=3)
        m.cube(f"t2_glan_cord_{tag}", (lx, ly - 2.6, lz), (0.6, 5.2, 0.6), "hemp_rope")
        m.cube(f"t2_glan_body_{tag}", (lx, ly - 7.0, lz), (4.4, 5.4, 4.4), "spirit_lantern", "dark_oak_bark", "dark_oak_bark")
        m.pop_group()
        idle_tracks[f"t2_gate_lan_{tag}"] = make_sway_track(NS, f"t2/glan_{tag}", 12.0, amp_x=4.5, amp_z=3.5, phase_flip=flip)

    return m, slots, [{"name": "idle", "length": 12.0, "tracks": idle_tracks}]


def main():
    recipes = {
        "kukunochi_grove": [
            "gensokyou:ritual_core",
            "gensokyou:ritual_stone_0",
            "gensokyou:ritual_stone_0",
            "gensokyou:ritual_pedestal",
            "gensokyou:ritual_pedestal",
            "minecraft:dark_oak_log",
            "minecraft:stone_bricks",
            "minecraft:mossy_cobblestone",
            "minecraft:lantern",
        ],
        "kukunochi_grove_t1": [
            "gensokyou:kukunochi_grove",
            "gensokyou:ritual_stone_1",
            "gensokyou:ritual_stone_1",
            "gensokyou:ritual_pedestal",
            "gensokyou:ritual_pedestal",
            "minecraft:cherry_log",
            "minecraft:deepslate_tiles",
            "gensokyou:spirit_iron",
            "gensokyou:spirit_iron",
        ],
        "kukunochi_grove_t2": [
            "gensokyou:kukunochi_grove_t1",
            "gensokyou:ritual_stone_2",
            "gensokyou:ritual_stone_2",
            "gensokyou:ritual_pedestal",
            "gensokyou:ritual_pedestal",
            "minecraft:cherry_sapling",
            "minecraft:sea_lantern",
            "gensokyou:star_silver",
            "gensokyou:refined_cinnabar",
        ],
    }
    run_ritual_build(
        out_dir=OUT,
        ns=NS,
        prefix="kukunochi",
        atlas_img=build_atlas(),
        tier_builders=[build_tier_0, build_tier_1, build_tier_2],
        tier_short_titles=["Kukunochi T0", "Kukunochi T1", "Kukunochi T2"],
        tier_lineup_titles=[
            "Tier 0: Ancient Ring-Stump Grove (4 slots)",
            "Tier 1: Weeping-Cherry Timber Court (8 slots)",
            "Tier 2: Great Sacred-Tree Sanctuary (12 slots)",
        ],
        slot_map_header="Kukunochi Grove (T0-T2) - Stable Slot Positioning Map (+Z South Front, 16u = 1 block)",
        slot_labels=[
            ["N", "W", "E", "S"],
            ["NW", "N", "NE", "W", "E", "SW", "S", "SE"],
            ["oNW", "oNE", "iNW", "iN", "iNE", "iW", "iE", "iSW", "iS", "iSE", "oSW", "oSE"],
        ],
        pano_label="Kukunochi Grove (T0 -> T2) True 1:1 Scale Progression Lineup",
        recipes=recipes,
        bg_rgb=(22, 26, 24),
        core_color=(238, 186, 76),
        slot_color=(236, 174, 198),
    )


if __name__ == "__main__":
    main()
