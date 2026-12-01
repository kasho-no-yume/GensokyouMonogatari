"""Build the 3-tier standalone Blockbench model progression (free format with continuous meshes)
for `gensokyou:watatsumi_circle` (绵津见神之藏):
  - Tier 0: 潮汐石池小祠 (Tidal Tidepool Shrine, ~4.6 x 4.6 x 3.2 blocks, 4 pedestals)
  - Tier 1: 海龙栈桥潮祠 (Sea-Dragon Jetty & Reef Shrine, ~7.6 x 7.6 x 5.8 blocks, 4 pedestals)
  - Tier 2: 绵津见龙宫海藏殿 (Watatsumi Dragon-Palace Treasury, ~11.4 x 11.4 x 9.4 blocks, 4 pedestals)

Strictly preserves legacy pedestal counts (4 / 4 / 4 across all 3 tiers!) and canonical (y, z, x) slot order.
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
NS = "watatsumi_sanctuary"

UV = {
    "tide_whirlpool":   (0,    0,  64,  64),  # 64x64 central swirling turquoise tide-whirlpool basin
    "prismarine_brick": (64,   0,  96,  32),  # 32x32 sea-green prismarine brick masonry
    "dark_prismarine":  (96,   0, 128,  32),  # 32x32 deep abyssal dark prismarine
    "oxidized_copper":  (128,  0, 160,  32),  # 32x32 Ryugu-jo oxidized verdigris copper roof
    "warm_copper":      (160,  0, 192,  32),  # 32x32 burnished copper column & finial
    "quartz_marble":    (192,  0, 224,  32),  # 32x32 carved white sea-palace quartz
    "deepslate_tile":   (224,  0, 256,  32),  # 32x32 dark wet reef deepslate tile
    "sea_lantern":      (64,  32,  96,  64),  # 32x32 luminous aqua sea-lantern glow
    "blue_ice_water":   (96,  32, 128,  64),  # 32x32 shimmering tidal blue-ice water channel
    "coral_rose":       (128, 32, 160,  64),  # 32x32 vivid reef pink-coral accent
    "coral_gold":       (160, 32, 192,  64),  # 32x32 sunlit reef gold-coral & palace trim
    "pier_timber":      (192, 32, 224,  64),  # 32x32 salt-weathered dark-oak dock planks
    "reef_stone":       (224, 32, 256,  64),  # 32x32 mossy cobblestone & wet reef rock
    "pearl_core":       (0,   64,  32,  96),  # 32x32 iridescent dragon-pearl / heart of the sea
    "nautilus_shell":   (32,  64,  64,  96),  # 32x32 cream-and-amber fluted shell dish
    "iron_chain":       (64,  64,  96,  96),  # 32x32 dark weathered harbor mooring chain
    "gold_palace":      (96,  64, 128,  96),  # 32x32 gilded Ryugu palace ridge & ornament
    "rod_bobber":       (128, 64, 160,  96),  # 32x32 preview red-white fishing bobber
    "rod_line":         (160, 64, 192,  96),  # 32x32 preview silver fishing line
    "tool_wood":        (192, 64, 224,  96),  # 32x32 preview fishing rod shaft
    "token_pearl":      (224, 64, 256,  96),  # 32x32 preview ocean token crystal
    "foam_crest":       (0,   96,  32, 128),  # 32x32 pale sea-foam wave crest
}


def build_atlas() -> Image.Image:
    img = Image.new("RGBA", (TEX_SIZE, TEX_SIZE), (14, 26, 38, 255))
    px = img.load()

    # 0. Swirling Turquoise Tide-Whirlpool Basin (0..64, 0..64)
    cx, cy = 31.5, 31.5
    for y in range(64):
        for x in range(64):
            r = math.hypot(x - cx, y - cy) / 32.0
            ang = math.atan2(y - cy, x - cx)
            fine = hash2(x, y, 9)
            swirl = math.sin(ang * 3.0 + r * 11.0)
            if r < 0.22:
                g = max(0.0, 1.0 - r / 0.22)
                c = (166 + 80 * g, 242 + 12 * g, 248)
            elif swirl > 0.52 and r < 0.88:
                c = (146 + fine * 35, 228 + fine * 22, 236 + fine * 18)
            elif abs(r - 0.84) < 0.06:
                c = (196 + fine * 18, 214 + fine * 16, 212 + fine * 14)
            else:
                depth_f = 1.0 - r * 0.45
                c = (28 + 48 * depth_f + fine * 14, 118 + 68 * depth_f + fine * 16, 152 + 64 * depth_f + fine * 16)
            px[x, y] = clamp_rgb(*c)

    def fill_tile(name: str, fn):
        x0, y0, x1, y1 = UV[name]
        for ty in range(y1 - y0):
            for tx in range(x1 - x0):
                px[x0 + tx, y0 + ty] = clamp_rgb(*fn(tx, ty))

    def pris_brick_fn(x, y):
        n = (hash2(x, y, 11) - 0.5) * 16
        mortar = (y in (0, 15, 16, 31)) or (y < 16 and x in (0, 15, 16, 31)) or (y >= 16 and x in (7, 8, 23, 24))
        if mortar:
            return (42 + n * 0.4, 96 + n * 0.4, 98 + n * 0.4)
        return (84 + n, 162 + n, 154 + n)
    fill_tile("prismarine_brick", pris_brick_fn)

    fill_tile("dark_prismarine", lambda x, y: (
        38 + (10 if (x + y) % 8 == 0 else 0) + (hash2(x, y, 21) - 0.5) * 12,
        88 + (14 if (x + y) % 8 == 0 else 0) + (hash2(x, y, 22) - 0.5) * 12,
        84 + (12 if (x + y) % 8 == 0 else 0) + (hash2(x, y, 23) - 0.5) * 12,
    ))

    def oxcop_fn(x, y):
        rib = math.sin(x * math.pi / 4.0) * 14
        seam = -16 if y % 8 == 0 else 0
        n = (hash2(x, y, 31) - 0.5) * 12
        return (76 + rib * 0.6 + seam + n, 168 + rib + seam + n, 150 + rib * 0.8 + seam + n)
    fill_tile("oxidized_copper", oxcop_fn)

    fill_tile("warm_copper", lambda x, y: (
        186 + (hash2(x, y, 41) - 0.5) * 16,
        106 + (hash2(x, y, 42) - 0.5) * 14,
        74 + (hash2(x, y, 43) - 0.5) * 12,
    ))

    fill_tile("quartz_marble", lambda x, y: (
        228 - (14 if (x in (0, 31) or y in (0, 31)) else 0) + (hash2(x, y, 51) - 0.5) * 10,
        226 - (14 if (x in (0, 31) or y in (0, 31)) else 0) + (hash2(x, y, 52) - 0.5) * 10,
        218 - (10 if (x in (0, 31) or y in (0, 31)) else 0) + (hash2(x, y, 53) - 0.5) * 10,
    ))

    fill_tile("deepslate_tile", lambda x, y: (
        50 - (10 if (x % 16 == 0 or y % 16 == 0) else 0) + (hash2(x, y, 61) - 0.5) * 12,
        58 - (10 if (x % 16 == 0 or y % 16 == 0) else 0) + (hash2(x, y, 62) - 0.5) * 12,
        70 - (8 if (x % 16 == 0 or y % 16 == 0) else 0) + (hash2(x, y, 63) - 0.5) * 12,
    ))

    def sea_lan_fn(x, y):
        if x < 3 or x > 28 or y < 3 or y > 28:
            return (78, 142, 144)
        r = math.hypot(x - 15.5, y - 15.5) / 14.0
        g = max(0.0, 1.0 - r * 0.55)
        return (174 + 74 * g, 236 + 18 * g, 242 + 12 * g)
    fill_tile("sea_lantern", sea_lan_fn)

    fill_tile("blue_ice_water", lambda x, y: (
        94 + math.sin(x * 0.4 + y * 0.25) * 16 + (hash2(x, y, 71) - 0.5) * 10,
        178 + math.sin(x * 0.4 + y * 0.25) * 18 + (hash2(x, y, 72) - 0.5) * 10,
        232 + math.sin(x * 0.4 + y * 0.25) * 14,
    ))

    fill_tile("coral_rose", lambda x, y: (
        226 + (hash2(x, y, 81) - 0.5) * 26,
        92 + (hash2(x, y, 82) - 0.5) * 22,
        128 + (hash2(x, y, 83) - 0.5) * 22,
    ))

    fill_tile("coral_gold", lambda x, y: (
        238 + (hash2(x, y, 91) - 0.5) * 20,
        192 + (hash2(x, y, 92) - 0.5) * 20,
        66 + (hash2(x, y, 93) - 0.5) * 16,
    ))

    fill_tile("pier_timber", lambda x, y: (
        86 - (18 if y % 8 == 0 else 0) + (hash2(x, y, 101) - 0.5) * 12,
        66 - (14 if y % 8 == 0 else 0) + (hash2(x, y, 102) - 0.5) * 10,
        52 - (10 if y % 8 == 0 else 0) + (hash2(x, y, 103) - 0.5) * 8,
    ))

    def reef_fn(x, y):
        n = (hash2(x, y, 111) - 0.5) * 18
        if hash2(x // 2, y // 2, 112) > 0.72:
            return (64 + n, 128 + n, 114 + n)
        return (94 + n, 104 + n, 112 + n)
    fill_tile("reef_stone", reef_fn)

    fill_tile("pearl_core", lambda x, y: (176 + (x % 5) * 12, 240 + (y % 4) * 3, 246))
    fill_tile("nautilus_shell", lambda x, y: (
        224 - (18 if x % 6 == 0 else 0) + (hash2(x, y, 121) - 0.5) * 10,
        204 - (14 if x % 6 == 0 else 0) + (hash2(x, y, 122) - 0.5) * 10,
        172 - (10 if x % 6 == 0 else 0) + (hash2(x, y, 123) - 0.5) * 8,
    ))
    fill_tile("iron_chain", lambda x, y: (66 + (x % 4) * 8, 76 + (y % 4) * 8, 86))
    fill_tile("gold_palace", lambda x, y: (234 + (hash2(x, y, 131) - 0.5) * 14, 192 + (hash2(x, y, 132) - 0.5) * 12, 74))

    fill_tile("rod_bobber", lambda x, y: (232, 68, 68) if y < 16 else (242, 242, 242))
    fill_tile("rod_line", lambda x, y: (218, 232, 244))
    fill_tile("tool_wood", lambda x, y: (128 + (y % 4) * 4, 88 + (y % 4) * 3, 52))
    fill_tile("token_pearl", lambda x, y: (116, 224 + (x % 5) * 6, 244))
    fill_tile("foam_crest", lambda x, y: (216 + (hash2(x, y, 141) - 0.5) * 16, 242, 246))

    return img


def add_shell_pedestal(m: ModelBuilder, idx: int, x: float, base_y: float, z: float, ornate: int = 0) -> tuple[float, float, float]:
    """Carved prismarine & fluted nautilus-shell pedestal; strictly 4 pedestals per tier."""
    m.push_group(f"pedestal_body_{idx}", origin=(x, base_y, z), color=2)
    h_tot = 12.6 if ornate == 0 else (14.0 if ornate == 1 else 16.0)
    body = "prismarine_brick" if ornate == 0 else ("dark_prismarine" if ornate == 1 else "quartz_marble")
    trim = "nautilus_shell" if ornate < 2 else "gold_palace"
    m.profile_mesh(
        f"ped_shell_{idx}",
        (x, base_y, z),
        sides=8,
        rings=[
            (0.0, 5.8 if ornate < 2 else 7.2),
            (2.8, 4.8 if ornate < 2 else 5.8),
            (h_tot * 0.55, 3.6 if ornate < 2 else 4.4),
            (h_tot - 2.4, 5.6 if ornate < 2 else 6.8),
            (h_tot, 6.2 if ornate < 2 else 7.4),
        ],
        materials=["deepslate_tile", body, body, trim],
        caps=("deepslate_tile", "nautilus_shell"),
    )
    if ornate >= 2:
        m.profile_mesh(
            f"ped_glow_ring_{idx}",
            (x, base_y + h_tot * 0.52, z),
            sides=8,
            rings=[(0.0, 5.2), (2.0, 5.2)],
            materials=["sea_lantern"],
            caps=(None, None),
        )
    m.pop_group()
    return (x, base_y + h_tot + 4.4, z)


def build_tier_0():
    m = ModelBuilder("watatsumi_tier_0", NS, UV)
    idle_tracks = {}

    m.push_group("static_body", color=0)
    # Octagonal reef-stone & prismarine tidepool plinth
    m.profile_mesh(
        "t0_reef_base",
        (0, 0, 0),
        sides=8,
        rings=[(0.0, 35.0), (3.5, 34.0), (6.0, 31.5)],
        materials=["reef_stone", "prismarine_brick"],
        caps=("reef_stone", "blue_ice_water"),
    )
    # Central swirling tide-whirlpool basin
    m.profile_mesh(
        "t0_tide_basin",
        (0, 6.0, 0),
        sides=12,
        rings=[(0.0, 13.5), (2.2, 12.2), (3.4, 11.4)],
        materials=["dark_prismarine", "sea_lantern"],
        caps=(None, "tide_whirlpool"),
    )
    # South weathered pier-plank ramp (+Z)
    m.sloped_ramp_mesh("t0_south_ramp", (0, 0, 35.5), width=14.0, length=10.5, h_low=0.8, h_high=6.0, direction="+Z", top_mat="pier_timber", side_mat="reef_stone")

    # Asymmetric NW Sea-Weathered Reef Spire & Coral Cluster
    m.spire_mesh("t0_nw_reef", (-18.0, 6.0, -18.0), height=28.0, base_r=9.0, tip_offset=(2.5, 1.5), sides=7, seed=5, mat="reef_stone", cap_mat="coral_rose", accent_mat="prismarine_brick")
    m.spire_mesh("t0_nw_coral", (-11.0, 6.0, -23.0), height=14.0, base_r=4.6, tip_offset=(1.2, 1.2), sides=6, seed=8, mat="coral_gold", cap_mat="foam_crest")

    # NE Driftwood Mooring Post & Hanging Nautical Lantern
    m.cube("t0_ne_post", (18.5, 17.5, -16.5), (2.6, 23.0, 2.6), "pier_timber", "warm_copper")
    m.cube("t0_ne_arm", (16.2, 27.5, -14.5), (7.0, 1.8, 2.0), "pier_timber", rotation=(0, -42, 0))
    m.pop_group()

    # Strictly 4 pedestals (N, W, E, S)
    ped_coords = [(0.0, 6.0, -26.0), (-26.0, 6.0, 0.0), (26.0, 6.0, 0.0), (0.0, 6.0, 26.0)]
    slots = []
    for i, (px, py, pz) in enumerate(ped_coords):
        spos = add_shell_pedestal(m, i, px, py, pz, ornate=0)
        slots.append(spos)
        m.push_group(f"slot_{i}", origin=spos, color=4)
        add_preview_tool(m, "rod", i, spos, "rod_bobber", "tool_wood", "rod_line")
        m.pop_group()
        idle_tracks[f"slot_{i}"] = make_slot_idle_track(NS, f"t0/slot_{i}", 6.0, bob=1.3, phase_idx=i)

    # Animated decorations
    m.push_group("t0_pearl_core", origin=(0.0, 19.0, 0.0), color=5)
    m.crystal_mesh("t0_pearl_gem", (0.0, 19.0, 0.0), 3.8, 5.2, "pearl_core", sides=8)
    m.profile_mesh("t0_pearl_ring", (0.0, 19.0, 0.0), sides=8, rings=[(-0.8, 6.5), (0.8, 6.5)], materials=["foam_crest"], caps=(None, None))
    m.pop_group()
    idle_tracks["t0_pearl_core"] = make_float_spin_track(NS, "t0/core", 6.0, bob=2.2, spin_deg=360.0)

    m.push_group("t0_lantern_swing", origin=(14.0, 26.5, -12.5), color=3)
    m.cube("t0_lan_chain", (14.0, 24.4, -12.5), (0.7, 4.0, 0.7), "iron_chain")
    m.cube("t0_lan_body", (14.0, 20.6, -12.5), (3.6, 4.4, 3.6), "sea_lantern", "dark_prismarine", "dark_prismarine")
    m.pop_group()
    idle_tracks["t0_lantern_swing"] = make_sway_track(NS, "t0/lantern", 6.0, amp_x=4.8, amp_z=3.8)

    return m, slots, [{"name": "idle", "length": 6.0, "tracks": idle_tracks}]


def build_tier_1():
    m = ModelBuilder("watatsumi_tier_1", NS, UV)
    idle_tracks = {}

    m.push_group("static_body", color=0)
    # 12-sided dark-prismarine & blue-ice circular harbor-pool
    m.profile_mesh(
        "t1_harbor_base",
        (0, 0, 0),
        sides=12,
        rings=[(0.0, 58.0), (4.5, 57.0), (7.5, 54.5)],
        materials=["deepslate_tile", "dark_prismarine"],
        caps=("deepslate_tile", "blue_ice_water"),
    )
    # Raised inner prismarine island + tide whirlpool
    m.profile_mesh(
        "t1_inner_island",
        (0, 7.5, 0),
        sides=10,
        rings=[(0.0, 26.0), (3.0, 25.0)],
        materials=["prismarine_brick"],
        caps=(None, "quartz_marble"),
    )
    m.profile_mesh(
        "t1_tide_basin",
        (0, 10.5, 0),
        sides=14,
        rings=[(0.0, 15.0), (2.6, 13.6), (3.8, 12.8)],
        materials=["dark_prismarine", "sea_lantern"],
        caps=(None, "tide_whirlpool"),
    )
    # 4 Timber-plank harbor jetties leading from outer rim to the 4 cardinal pedestals & center
    for d, (rx, rz) in [("+Z", (0, 58.5)), ("-Z", (0, -58.5)), ("+X", (58.5, 0)), ("-X", (-58.5, 0))]:
        m.sloped_ramp_mesh(f"t1_ramp_{d}", (rx, 0, rz), width=16.0, length=11.0, h_low=0.8, h_high=7.5, direction=d, top_mat="pier_timber", side_mat="dark_prismarine")
    for tag, (jx, jz), (sx, sz) in [
        ("n", (0, -39.0), (14.0, 28.0)), ("s", (0, 39.0), (14.0, 28.0)),
        ("w", (-39.0, 0), (28.0, 14.0)), ("e", (39.0, 0), (28.0, 14.0)),
    ]:
        m.cube(f"t1_jetty_{tag}", (jx, 8.6, jz), (sx, 2.2, sz), "pier_timber", "pier_timber", "dark_prismarine")

    # Asymmetric NW Oxidized-Copper Marine Shrine Gate & Curved Wave-Reef Arch
    m.cube("t1_nw_col_a", (-38.0, 27.0, -24.0), (4.0, 40.0, 4.0), "pier_timber", "warm_copper")
    m.cube("t1_nw_col_b", (-24.0, 27.0, -38.0), (4.0, 40.0, 4.0), "pier_timber", "warm_copper")
    m.cube("t1_nw_beam", (-31.0, 48.0, -31.0), (26.0, 3.6, 5.2), "dark_prismarine", "oxidized_copper", rotation=(0, 45, 0))
    m.cube("t1_nw_roof_1", (-31.0, 52.8, -31.0), (30.0, 3.2, 9.5), "oxidized_copper", "gold_palace", rotation=(18, 45, 0))
    # Sweeping Sculpted Sea-Wave / Coral Arch from NW Marine Gate to NE Watch-Lantern Mast
    m.bezier_tube_mesh(
        "t1_wave_arch",
        (-22.0, 46.0, -34.0),
        (6.0, 68.0, -38.0),
        (34.0, 42.0, -28.0),
        radius_start=3.6, radius_mid=3.0, radius_end=2.4,
        segments=9, sides=6, mat="prismarine_brick", accent_mat="foam_crest", jitter_amp=0.07,
    )

    # NE Dark-Oak Sea-Lantern Watch Mast & Coral Reef
    m.cube("t1_ne_mast", (34.0, 32.0, -28.0), (3.8, 50.0, 3.8), "pier_timber", "gold_palace")
    m.cube("t1_ne_yard", (32.0, 49.0, -26.0), (18.0, 2.4, 2.4), "pier_timber", rotation=(0, -38, 0))
    m.spire_mesh("t1_ne_reef", (36.0, 7.5, -30.0), height=18.0, base_r=9.0, tip_offset=(-2.0, 1.5), sides=7, seed=13, mat="reef_stone", cap_mat="coral_rose", accent_mat="coral_gold")
    m.spire_mesh("t1_sw_reef", (-34.0, 7.5, 32.0), height=16.0, base_r=8.5, tip_offset=(2.0, -1.5), sides=7, seed=19, mat="reef_stone", cap_mat="coral_gold", accent_mat="prismarine_brick")
    m.pop_group()

    # Strictly 4 pedestals (N, W, E, S) on the 4 cardinal jetties!
    ped_coords = [(0.0, 9.7, -38.0), (-38.0, 9.7, 0.0), (38.0, 9.7, 0.0), (0.0, 9.7, 38.0)]
    slots = []
    for i, (px, py, pz) in enumerate(ped_coords):
        spos = add_shell_pedestal(m, i, px, py, pz, ornate=1)
        slots.append(spos)
        m.push_group(f"slot_{i}", origin=spos, color=4)
        if i == 0:
            add_preview_tool(m, "token", i, spos, "token_pearl", "tool_wood")
        else:
            add_preview_tool(m, "rod", i, spos, "rod_bobber", "tool_wood", "rod_line")
        m.pop_group()
        idle_tracks[f"slot_{i}"] = make_slot_idle_track(NS, f"t1/slot_{i}", 8.0, bob=1.4, phase_idx=i)

    # Animated decorations
    m.push_group("t1_pearl_core", origin=(0.0, 30.0, 0.0), color=5)
    m.crystal_mesh("t1_pearl_gem", (0.0, 30.0, 0.0), 5.0, 7.4, "pearl_core", sides=8)
    m.profile_mesh("t1_pearl_halo", (0.0, 30.0, 0.0), sides=10, rings=[(-1.2, 9.2), (1.2, 9.2)], materials=["gold_palace"], caps=(None, None))
    m.pop_group()
    idle_tracks["t1_pearl_core"] = make_float_spin_track(NS, "t1/core", 8.0, bob=2.6, spin_deg=360.0)

    m.push_group("t1_tide_orbit", origin=(0.0, 34.0, 0.0), color=6)
    for k in range(6):
        a = k * math.tau / 6.0
        m.crystal_mesh(f"t1_shard_{k}", (math.sin(a) * 18.0, 34.0, math.cos(a) * 18.0), 2.2, 3.8, "sea_lantern" if k % 2 == 0 else "coral_rose", sides=6)
    m.pop_group()
    idle_tracks["t1_tide_orbit"] = make_float_spin_track(NS, "t1/orbit", 8.0, bob=1.8, spin_deg=-360.0, tilt_x=7.0)

    for tag, (lx, ly, lz), flip in [("l", (26.5, 48.0, -30.5), False), ("r", (37.5, 48.0, -21.5), True)]:
        m.push_group(f"t1_lantern_{tag}", origin=(lx, ly, lz), color=3)
        m.cube(f"t1_lan_chain_{tag}", (lx, ly - 3.0, lz), (0.7, 6.0, 0.7), "iron_chain")
        m.cube(f"t1_lan_body_{tag}", (lx, ly - 8.2, lz), (4.2, 5.2, 4.2), "sea_lantern", "oxidized_copper", "oxidized_copper")
        m.pop_group()
        idle_tracks[f"t1_lantern_{tag}"] = make_sway_track(NS, f"t1/lan_{tag}", 8.0, amp_x=5.0, amp_z=3.8, phase_flip=flip)

    return m, slots, [{"name": "idle", "length": 8.0, "tracks": idle_tracks}]


def build_tier_2():
    m = ModelBuilder("watatsumi_tier_2", NS, UV)
    idle_tracks = {}

    m.push_group("static_body", color=0)
    # 16-sided Dragon-Palace (Ryugu-jo) stepped deepslate & white-quartz plaza with glowing moat
    m.profile_mesh(
        "t2_outer_sea_plaza",
        (0, 0, 0),
        sides=16,
        rings=[(0.0, 88.0), (5.0, 87.0), (8.0, 84.5)],
        materials=["deepslate_tile", "dark_prismarine"],
        caps=("deepslate_tile", "blue_ice_water"),
    )
    m.profile_mesh(
        "t2_inner_palace_deck",
        (0, 8.0, 0),
        sides=12,
        rings=[(0.0, 46.0), (4.0, 45.0), (6.5, 43.5)],
        materials=["deepslate_tile", "quartz_marble"],
        caps=(None, "quartz_marble"),
    )
    m.profile_mesh(
        "t2_tide_basin",
        (0, 14.5, 0),
        sides=16,
        rings=[(0.0, 18.0), (3.0, 16.5), (4.5, 15.5)],
        materials=["oxidized_copper", "gold_palace"],
        caps=(None, "tide_whirlpool"),
    )
    # 4 arched quartz-and-copper palace bridges crossing the tide moat
    for d, (rx, rz) in [("+Z", (0, 88.5)), ("-Z", (0, -88.5)), ("+X", (88.5, 0)), ("-X", (-88.5, 0))]:
        m.sloped_ramp_mesh(f"t2_ramp_out_{d}", (rx, 0, rz), width=18.0, length=12.0, h_low=0.8, h_high=8.0, direction=d, top_mat="quartz_marble", side_mat="deepslate_tile")
    for d, (bx, bz) in [("+Z", (0, 56.0)), ("-Z", (0, -56.0)), ("+X", (56.0, 0)), ("-X", (-56.0, 0))]:
        m.sloped_ramp_mesh(f"t2_bridge_{d}", (bx, 8.0, bz), width=16.0, length=24.0, h_low=1.0, h_high=6.5, direction=d, top_mat="quartz_marble", side_mat="warm_copper")

    # Iconic South Sea-Torii Dragon Gate (+Z)
    m.cube("t2_torii_l", (-15.0, 35.0, 72.0), (5.0, 54.0, 5.0), "warm_copper", "gold_palace", "deepslate_tile")
    m.cube("t2_torii_r", (15.0, 35.0, 72.0), (5.0, 54.0, 5.0), "warm_copper", "gold_palace", "deepslate_tile")
    m.cube("t2_torii_tie", (0.0, 50.0, 72.0), (36.0, 3.2, 3.8), "pier_timber", "gold_palace")
    m.cube("t2_torii_lintel", (0.0, 59.0, 72.0), (46.0, 4.6, 5.8), "oxidized_copper", "gold_palace")
    m.cube("t2_torii_wing_l", (-25.5, 61.2, 72.0), (9.0, 3.8, 5.4), "oxidized_copper", "gold_palace", rotation=(0, 0, -22))
    m.cube("t2_torii_wing_r", (25.5, 61.2, 72.0), (9.0, 3.8, 5.4), "oxidized_copper", "gold_palace", rotation=(0, 0, 22))

    # Towering Asymmetric NW Ryugu Dragon-Palace Pavilion (2-tier oxidized-copper curved eaves, offset NW!)
    px0, pz0 = -44.0, -44.0
    m.profile_mesh(
        "t2_ryugu_base",
        (px0, 8.0, pz0),
        sides=8,
        rings=[(0.0, 21.0), (10.0, 19.5)],
        materials=["deepslate_tile"],
        caps=("deepslate_tile", "quartz_marble"),
    )
    for k in range(6):
        a = k * math.tau / 6.0
        cx, cz = px0 + math.sin(a) * 16.0, pz0 + math.cos(a) * 16.0
        m.cube(f"t2_ryugu_col_{k}", (cx, 38.0, cz), (3.4, 42.0, 3.4), "warm_copper", "gold_palace")
    m.profile_mesh(
        "t2_ryugu_eave_1",
        (px0, 57.0, pz0),
        sides=10,
        rings=[(0.0, 28.0), (8.0, 19.0), (15.0, 12.0)],
        materials=["oxidized_copper", "gold_palace"],
        caps=("pier_timber", None),
    )
    m.profile_mesh(
        "t2_ryugu_drum",
        (px0, 71.0, pz0),
        sides=8,
        rings=[(0.0, 11.5), (16.0, 11.0)],
        materials=["quartz_marble"],
        caps=(None, None),
    )
    m.profile_mesh(
        "t2_ryugu_eave_2",
        (px0, 86.0, pz0),
        sides=10,
        rings=[(0.0, 21.0), (9.5, 10.5), (19.0, 2.2)],
        materials=["oxidized_copper", "gold_palace"],
        caps=("pier_timber", "sea_lantern"),
    )

    # Soaring Sculpted Tidal-Wave & Coral Arch sweeping from NW Dragon Palace to NE Sea-Lantern Lighthouse Spire
    m.bezier_tube_mesh(
        "t2_dragon_wave_arch",
        (-24.0, 70.0, -46.0),
        (12.0, 104.0, -52.0),
        (50.0, 66.0, -38.0),
        radius_start=5.2, radius_mid=4.2, radius_end=3.6,
        segments=10, sides=8, mat="prismarine_brick", accent_mat="foam_crest", jitter_amp=0.06,
    )

    # NE Sea-Lantern Lighthouse Spire
    m.profile_mesh(
        "t2_ne_lighthouse",
        (50.0, 8.0, -38.0),
        sides=8,
        rings=[(0.0, 14.0), (22.0, 11.0), (46.0, 8.5), (56.0, 9.5)],
        materials=["deepslate_tile", "quartz_marble", "warm_copper"],
        caps=("deepslate_tile", "quartz_marble"),
    )
    m.profile_mesh(
        "t2_ne_beacon_chamber",
        (50.0, 64.0, -38.0),
        sides=8,
        rings=[(0.0, 7.6), (12.0, 7.6)],
        materials=["sea_lantern"],
        caps=(None, None),
    )
    m.profile_mesh(
        "t2_ne_spire_roof",
        (50.0, 76.0, -38.0),
        sides=8,
        rings=[(0.0, 14.5), (10.0, 6.5), (20.0, 1.4)],
        materials=["oxidized_copper", "gold_palace"],
        caps=("pier_timber", "gold_palace"),
    )

    # Coral & reef clusters framing the harbor moat
    for tag, (rx, rz), r, h, cm, sd in [
        ("sw", (-56.0, 42.0), 10.0, 22.0, "coral_rose", 31),
        ("se", (56.0, 42.0), 9.5, 20.0, "coral_gold", 33),
        ("w",  (-66.0, -18.0), 8.5, 17.0, "prismarine_brick", 35),
        ("e",  (64.0, -14.0), 8.5, 16.0, "coral_rose", 37),
    ]:
        m.spire_mesh(f"t2_reef_{tag}", (rx, 8.0, rz), height=h, base_r=r, tip_offset=(2.0, -1.5), sides=7, seed=sd, mat="reef_stone", cap_mat=cm, accent_mat="foam_crest")
    m.pop_group()

    # Strictly 4 grand gilded-shell pedestals (N, W, E, S) on the elevated palace deck!
    ped_coords = [(0.0, 14.5, -34.0), (-34.0, 14.5, 0.0), (34.0, 14.5, 0.0), (0.0, 14.5, 34.0)]
    slots = []
    for i, (px, py, pz) in enumerate(ped_coords):
        spos = add_shell_pedestal(m, i, px, py, pz, ornate=2)
        slots.append(spos)
        m.push_group(f"slot_{i}", origin=spos, color=4)
        if i == 0:
            add_preview_tool(m, "token", i, spos, "token_pearl", "tool_wood")
        else:
            add_preview_tool(m, "rod", i, spos, "rod_bobber", "tool_wood", "rod_line")
        m.pop_group()
        idle_tracks[f"slot_{i}"] = make_slot_idle_track(NS, f"t2/slot_{i}", 12.0, bob=1.6, phase_idx=i)

    # Animated decorations
    m.push_group("t2_pearl_core", origin=(0.0, 46.0, 0.0), color=5)
    m.crystal_mesh("t2_heart_pearl", (0.0, 46.0, 0.0), 6.8, 10.2, "pearl_core", sides=10)
    m.profile_mesh("t2_pearl_crown", (0.0, 46.0, 0.0), sides=12, rings=[(-1.6, 12.4), (1.6, 12.4)], materials=["gold_palace"], caps=(None, None))
    m.pop_group()
    idle_tracks["t2_pearl_core"] = make_float_spin_track(NS, "t2/core", 12.0, bob=3.6, spin_deg=360.0)

    m.push_group("t2_tide_orbit_in", origin=(0.0, 52.0, 0.0), color=6)
    for k in range(6):
        a = k * math.tau / 6.0
        m.crystal_mesh(f"t2_torb_in_{k}", (math.sin(a) * 22.0, 52.0, math.cos(a) * 22.0), 2.6, 4.4, "sea_lantern", sides=6)
    m.pop_group()
    idle_tracks["t2_tide_orbit_in"] = make_float_spin_track(NS, "t2/orbit_in", 12.0, bob=2.4, spin_deg=360.0, tilt_x=8.0, tilt_z=4.0)

    m.push_group("t2_tide_orbit_out", origin=(0.0, 60.0, 0.0), color=6)
    for k in range(8):
        a = k * math.tau / 8.0
        m.cube(f"t2_torb_out_{k}", (math.sin(a) * 34.0, 60.0, math.cos(a) * 34.0), (3.4, 2.2, 5.2), "foam_crest" if k % 2 == 0 else "coral_gold", rotation=(16, math.degrees(a), 18))
    m.pop_group()
    idle_tracks["t2_tide_orbit_out"] = make_float_spin_track(NS, "t2/orbit_out", 12.0, bob=3.0, spin_deg=-360.0, tilt_x=-6.0, tilt_z=5.0)

    # South Sea-Torii swaying golden bells & hanging sea-lanterns
    m.push_group("t2_torii_bell", origin=(0.0, 48.5, 72.0), color=3)
    m.cube("t2_bell_chain", (0.0, 45.8, 72.0), (0.8, 5.2, 0.8), "iron_chain")
    m.profile_mesh("t2_bell_body", (0.0, 38.5, 72.0), sides=8, rings=[(0.0, 3.8), (3.5, 2.8), (5.2, 1.8)], materials=["gold_palace", "gold_palace"], caps=("warm_copper", "gold_palace"))
    m.pop_group()
    idle_tracks["t2_torii_bell"] = make_sway_track(NS, "t2/bell", 12.0, amp_x=5.0, amp_z=3.4)

    for tag, (lx, ly, lz), flip in [("l", (-15.0, 56.0, 75.5), False), ("r", (15.0, 56.0, 75.5), True)]:
        m.push_group(f"t2_torii_lan_{tag}", origin=(lx, ly, lz), color=3)
        m.cube(f"t2_tlan_chain_{tag}", (lx, ly - 3.0, lz), (0.7, 6.0, 0.7), "iron_chain")
        m.cube(f"t2_tlan_body_{tag}", (lx, ly - 8.4, lz), (4.4, 5.4, 4.4), "sea_lantern", "oxidized_copper", "oxidized_copper")
        m.pop_group()
        idle_tracks[f"t2_torii_lan_{tag}"] = make_sway_track(NS, f"t2/tlan_{tag}", 12.0, amp_x=4.6, amp_z=3.6, phase_flip=flip)

    return m, slots, [{"name": "idle", "length": 12.0, "tracks": idle_tracks}]


def main():
    recipes = {
        "watatsumi_sanctuary": [
            "gensokyou:ritual_core",
            "gensokyou:ritual_stone_0",
            "gensokyou:ritual_stone_0",
            "gensokyou:ritual_pedestal",
            "gensokyou:ritual_pedestal",
            "minecraft:prismarine_bricks",
            "minecraft:blue_ice",
            "minecraft:fishing_rod",
            "minecraft:lantern",
        ],
        "watatsumi_sanctuary_t1": [
            "gensokyou:watatsumi_sanctuary",
            "gensokyou:ritual_stone_1",
            "gensokyou:ritual_stone_1",
            "minecraft:dark_prismarine",
            "minecraft:sea_lantern",
            "minecraft:waxed_oxidized_copper",
            "minecraft:chain",
            "gensokyou:spirit_iron",
            "gensokyou:spirit_iron",
        ],
        "watatsumi_sanctuary_t2": [
            "gensokyou:watatsumi_sanctuary_t1",
            "gensokyou:ritual_stone_2",
            "gensokyou:ritual_stone_2",
            "minecraft:quartz_block",
            "minecraft:gold_block",
            "minecraft:sea_lantern",
            "minecraft:waxed_copper_block",
            "gensokyou:star_silver",
            "gensokyou:refined_cinnabar",
        ],
    }
    run_ritual_build(
        out_dir=OUT,
        ns=NS,
        prefix="watatsumi",
        atlas_img=build_atlas(),
        tier_builders=[build_tier_0, build_tier_1, build_tier_2],
        tier_short_titles=["Watatsumi T0", "Watatsumi T1", "Watatsumi T2"],
        tier_lineup_titles=[
            "Tier 0: Tidal Tidepool Shrine (4 slots)",
            "Tier 1: Sea-Dragon Jetty Shrine (4 slots)",
            "Tier 2: Dragon-Palace Treasury (4 slots)",
        ],
        slot_map_header="Watatsumi Sanctuary (T0-T2) - Stable Slot Positioning Map (+Z South Front, 16u = 1 block)",
        slot_labels=[
            ["N", "W", "E", "S"],
            ["N", "W", "E", "S"],
            ["N", "W", "E", "S"],
        ],
        pano_label="Watatsumi Sanctuary (T0 -> T2) True 1:1 Scale Progression Lineup",
        recipes=recipes,
        bg_rgb=(16, 24, 34),
        core_color=(98, 224, 244),
        slot_color=(236, 186, 84),
    )


if __name__ == "__main__":
    main()
