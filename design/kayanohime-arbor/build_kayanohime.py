"""Build the 3-tier standalone Blockbench model progression (free format with continuous meshes)
for `gensokyou:kaya_no_hime_circle` (草野姬神花亭):
  - Tier 0: 苔石花棚小亭 (Mossy Flower Trellis Bower, ~4.4 x 4.5 x 3.2 blocks, 4 pedestals)
  - Tier 1: 百花藤廊花亭 (Wisteria Vine-Pergola Pavilion, ~7.4 x 7.5 x 5.6 blocks, 8 pedestals)
  - Tier 2: 草野姬四季百花园殿 (Kayanohime Four-Seasons Floral Sanctuary, ~11.0 x 11.0 x 9.0 blocks, 12 pedestals)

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
NS = "kayanohime_arbor"

UV = {
    "dew_mandala":    (0,    0,  64,  64),  # 64x64 central blooming lotus-dew garden basin
    "moss_stone":     (64,   0,  96,  32),  # 32x32 mossy carved garden stone
    "lush_moss":      (96,   0, 128,  32),  # 32x32 velvety emerald moss turf
    "rooted_soil":    (128,  0, 160,  32),  # 32x32 rich loamy garden soil with roots
    "oak_bark":       (160,  0, 192,  32),  # 32x32 warm sunlit oak timber pillar
    "oak_plank":      (192,  0, 224,  32),  # 32x32 smooth honey-oak garden deck
    "vine_trellis":   (224,  0, 256,  32),  # 32x32 leafy ivy & vine foliage
    "flower_pink":    (64,  32,  96,  64),  # 32x32 pink sakura/tulip blossom cluster
    "flower_blue":    (96,  32, 128,  64),  # 32x32 cornflower & azure-bluet cluster
    "flower_gold":    (128, 32, 160,  64),  # 32x32 dandelion & marigold blossom cluster
    "flower_violet":  (160, 32, 192,  64),  # 32x32 allium & wisteria blossom cluster
    "flower_white":   (192, 32, 224,  64),  # 32x32 lily-of-the-valley & daisy cluster
    "lantern_honey":  (224, 32, 256,  64),  # 32x32 warm honey-glow garden lantern
    "petal_stream":   (0,   64,  32,  96),  # 32x32 clear garden brook with floating petals
    "pale_limestone": (32,  64,  64,  96),  # 32x32 carved pale garden coping stone
    "shide_ribbon":   (64,  64,  96,  96),  # 32x32 crisp cream/blossom garden ribbon
    "dew_crystal":    (96,  64, 128,  96),  # 32x32 luminous emerald-mint dew crystal
    "hoe_diamond":    (128, 64, 160,  96),  # 32x32 preview diamond hoe head
    "hoe_iron":       (160, 64, 192,  96),  # 32x32 preview iron hoe head
    "tool_wood":      (192, 64, 224,  96),  # 32x32 preview wooden handle
    "token_bloom":    (224, 64, 256,  96),  # 32x32 preview nectar/flower token
    "moss_roof":      (0,   96,  32, 128),  # 32x32 living moss & flower thatched roof
    "gold_trim":      (32,  96,  64, 128),  # 32x32 warm brass garden filigree
}


def build_atlas() -> Image.Image:
    img = Image.new("RGBA", (TEX_SIZE, TEX_SIZE), (22, 34, 26, 255))
    px = img.load()

    # 0. Central Lotus-Dew Floral Basin (0..64, 0..64)
    cx, cy = 31.5, 31.5
    for y in range(64):
        for x in range(64):
            r = math.hypot(x - cx, y - cy) / 32.0
            ang = math.atan2(y - cy, x - cx)
            fine = hash2(x, y, 5)
            petal = math.cos(ang * 8.0) * 0.14 + 0.54
            if r < 0.22:
                g = max(0.0, 1.0 - r / 0.22)
                c = (242, 222 + 28 * g, 126 + 75 * g)
            elif abs(r - petal) < 0.10:
                c = (232 + fine * 20, 146 + fine * 28, 178 + fine * 22)
            elif r < petal:
                c = (84 + fine * 22, 168 + fine * 24, 122 + fine * 20)
            elif abs(r - 0.84) < 0.07:
                c = (196 + fine * 18, 198 + fine * 16, 178 + fine * 14)
            else:
                c = (64 + fine * 20, 126 + fine * 22, 74 + fine * 16)
            px[x, y] = clamp_rgb(*c)

    def fill_tile(name: str, fn):
        x0, y0, x1, y1 = UV[name]
        for ty in range(y1 - y0):
            for tx in range(x1 - x0):
                px[x0 + tx, y0 + ty] = clamp_rgb(*fn(tx, ty))

    def moss_stone_fn(x, y):
        n = (hash2(x, y, 11) - 0.5) * 16
        mossy = y < 9 or hash2(x // 2, y // 2, 12) > 0.68
        if mossy:
            return (76 + n, 126 + n, 66 + n * 0.7)
        seam = (y in (0, 15, 16, 31)) or (x in (0, 15, 16, 31))
        b = 112 if seam else 148
        return (b + n, b + 2 + n, b - 4 + n)
    fill_tile("moss_stone", moss_stone_fn)

    fill_tile("lush_moss", lambda x, y: (
        74 + (hash2(x, y, 21) - 0.5) * 20,
        142 + (hash2(x, y, 22) - 0.5) * 28,
        66 + (hash2(x, y, 23) - 0.5) * 16,
    ))

    fill_tile("rooted_soil", lambda x, y: (
        104 + (22 if (x + y * 2) % 9 == 0 else 0) + (hash2(x, y, 31) - 0.5) * 16,
        76 + (16 if (x + y * 2) % 9 == 0 else 0) + (hash2(x, y, 32) - 0.5) * 14,
        52 + (hash2(x, y, 33) - 0.5) * 10,
    ))

    fill_tile("oak_bark", lambda x, y: (
        118 + math.sin(x * 0.9) * 12 + (hash2(x, y, 41) - 0.5) * 12,
        84 + math.sin(x * 0.9) * 8 + (hash2(x, y, 42) - 0.5) * 10,
        52 + (hash2(x, y, 43) - 0.5) * 8,
    ))

    fill_tile("oak_plank", lambda x, y: (
        166 - (22 if y % 8 == 0 else 0) + (hash2(x, y, 51) - 0.5) * 10,
        128 - (18 if y % 8 == 0 else 0) + (hash2(x, y, 52) - 0.5) * 10,
        82 - (12 if y % 8 == 0 else 0) + (hash2(x, y, 53) - 0.5) * 8,
    ))

    fill_tile("vine_trellis", lambda x, y: (
        62 + (hash2(x, y, 61) - 0.5) * 18,
        136 + (hash2(x, y, 62) - 0.5) * 30,
        64 + (hash2(x, y, 63) - 0.5) * 16,
    ))

    def flower_tile(r, g, b, seed):
        def fn(x, y):
            cell = hash2(x // 4, y // 4, seed)
            fine = (hash2(x, y, seed + 1) - 0.5) * 18
            if cell > 0.36:
                return (r + fine, g + fine, b + fine)
            return (64 + fine * 0.6, 128 + fine * 0.8, 58 + fine * 0.6)
        return fn

    fill_tile("flower_pink", flower_tile(238, 134, 174, 70))
    fill_tile("flower_blue", flower_tile(98, 152, 238, 75))
    fill_tile("flower_gold", flower_tile(244, 206, 76, 80))
    fill_tile("flower_violet", flower_tile(184, 122, 232, 85))
    fill_tile("flower_white", flower_tile(242, 242, 232, 90))

    def lantern_fn(x, y):
        if x < 3 or x > 28 or y < 3 or y > 28:
            return (96, 68, 42)
        r = math.hypot(x - 15.5, y - 15.5) / 14.0
        g = max(0.0, 1.0 - r * 0.55)
        return (248, 224 + 24 * g, 124 + 54 * g)
    fill_tile("lantern_honey", lantern_fn)

    def stream_fn(x, y):
        petal = hash2(x // 3, y // 3, 98) > 0.84
        if petal:
            return (244, 178, 202)
        wave = math.sin(x * 0.5 + y * 0.3) * 14
        return (78 + wave, 168 + wave, 188 + wave * 0.8)
    fill_tile("petal_stream", stream_fn)

    fill_tile("pale_limestone", lambda x, y: (
        204 + (hash2(x, y, 101) - 0.5) * 12,
        202 + (hash2(x, y, 102) - 0.5) * 12,
        186 + (hash2(x, y, 103) - 0.5) * 10,
    ))

    fill_tile("shide_ribbon", lambda x, y: (
        246, 228 + (hash2(x, y, 111) - 0.5) * 12, 236
    ))

    fill_tile("dew_crystal", lambda x, y: (
        118 + (x % 5) * 8, 232 + (y % 4) * 5, 176 + (x % 4) * 8
    ))

    fill_tile("hoe_diamond", lambda x, y: (82 + (x % 4) * 6, 218 + (y % 4) * 4, 226))
    fill_tile("hoe_iron", lambda x, y: (200 + (x % 4) * 4, 204 + (y % 4) * 4, 210))
    fill_tile("tool_wood", lambda x, y: (132 + (y % 4) * 4, 92 + (y % 4) * 3, 56))
    fill_tile("token_bloom", lambda x, y: (242, 152 + (x % 5) * 6, 198))

    def moss_roof_fn(x, y):
        blossom = hash2(x // 3, y // 3, 125) > 0.80
        if blossom:
            return (236, 148, 184) if (x + y) % 2 == 0 else (242, 212, 92)
        n = (hash2(x, y, 126) - 0.5) * 20
        return (68 + n, 134 + n, 64 + n * 0.7)
    fill_tile("moss_roof", moss_roof_fn)

    fill_tile("gold_trim", lambda x, y: (224 + (hash2(x, y, 131) - 0.5) * 14, 186 + (hash2(x, y, 132) - 0.5) * 12, 86))

    return img


def add_floral_pedestal(m: ModelBuilder, idx: int, x: float, base_y: float, z: float, flower_mat: str, ornate: int = 0) -> tuple[float, float, float]:
    m.push_group(f"pedestal_body_{idx}", origin=(x, base_y, z), color=2)
    h_tot = 12.6 if ornate == 0 else (13.6 if ornate == 1 else 14.6)
    trim = "pale_limestone" if ornate == 0 else ("oak_plank" if ornate == 1 else "gold_trim")
    m.profile_mesh(
        f"ped_floral_{idx}",
        (x, base_y, z),
        sides=8,
        rings=[
            (0.0, 5.2),
            (2.4, 4.4),
            (h_tot * 0.55, 3.2),
            (h_tot - 2.2, 5.2),
            (h_tot, 5.6),
        ],
        materials=["moss_stone", "oak_bark", "vine_trellis", trim],
        caps=("moss_stone", "lush_moss"),
    )
    # Small floral collar tuft on one side
    m.cube(f"ped_bloom_{idx}", (x + 3.4, base_y + h_tot - 2.2, z + 1.4), (2.4, 2.4, 2.4), flower_mat, rotation=(12, 24, 10))
    m.pop_group()
    return (x, base_y + h_tot + 4.2, z)


def add_flower_cluster(m: ModelBuilder, name: str, x: float, y: float, z: float, r: float, h: float, mat: str, seed: int = 1):
    m.spire_mesh(name, (x, y, z), height=h, base_r=r, tip_offset=(0.6, -0.4), sides=6, seed=seed, mat="vine_trellis", cap_mat=mat, accent_mat=mat, jitter_amp=0.14)


def build_tier_0():
    m = ModelBuilder("kayanohime_tier_0", NS, UV)
    idle_tracks = {}

    m.push_group("static_body", color=0)
    # Octagonal mossy garden terrace
    m.profile_mesh(
        "t0_garden_base",
        (0, 0, 0),
        sides=8,
        rings=[(0.0, 33.5), (3.4, 32.5), (5.8, 30.2)],
        materials=["moss_stone", "rooted_soil"],
        caps=("moss_stone", "lush_moss"),
    )
    # Central blooming dew mandala basin
    m.profile_mesh(
        "t0_dew_basin",
        (0, 5.8, 0),
        sides=12,
        rings=[(0.0, 12.2), (2.2, 11.0), (3.2, 10.4)],
        materials=["pale_limestone", "moss_stone"],
        caps=(None, "dew_mandala"),
    )
    # South oak-plank stepping ramp (+Z)
    m.sloped_ramp_mesh("t0_south_ramp", (0, 0, 34.0), width=14.0, length=10.5, h_low=0.8, h_high=5.8, direction="+Z", top_mat="oak_plank", side_mat="moss_stone")

    # Asymmetric NW curved oak flower-trellis arch
    m.bezier_tube_mesh(
        "t0_nw_trellis_arch",
        (-22.0, 5.8, -8.0),
        (-22.0, 38.0, -22.0),
        (-6.0, 32.0, -24.0),
        radius_start=2.4, radius_mid=2.2, radius_end=2.0,
        segments=8, sides=6, mat="oak_bark", accent_mat="vine_trellis", jitter_amp=0.06, cap_ends=True,
    )
    # Moss & blossom roof canopy perched asymmetrically on NW trellis
    m.profile_mesh(
        "t0_nw_canopy",
        (-16.5, 32.5, -18.5),
        sides=7,
        rings=[(0.0, 12.5), (5.5, 8.2), (9.5, 2.5)],
        materials=["moss_roof", "flower_pink"],
        caps=("oak_plank", "flower_gold"),
    )
    add_flower_cluster(m, "t0_fl_nw", -20.0, 5.8, -16.0, 4.5, 6.8, "flower_pink", 2)
    add_flower_cluster(m, "t0_fl_ne", 17.5, 5.8, -16.5, 4.2, 6.0, "flower_blue", 5)
    add_flower_cluster(m, "t0_fl_sw", -17.0, 5.8, 16.5, 3.8, 5.2, "flower_gold", 8)

    # NE rustic garden lantern post
    m.cube("t0_ne_post", (18.5, 16.5, -16.0), (2.4, 21.5, 2.4), "oak_bark")
    m.cube("t0_ne_arm", (16.5, 25.8, -14.2), (6.5, 1.8, 1.8), "oak_bark", rotation=(0, -40, 0))
    m.pop_group()

    # 4 pedestals (strict legacy y,z,x: N, W, E, S)
    ped_coords = [(0.0, 5.8, -25.0), (-25.0, 5.8, 0.0), (25.0, 5.8, 0.0), (0.0, 5.8, 25.0)]
    f_mats = ["flower_pink", "flower_blue", "flower_gold", "flower_white"]
    slots = []
    for i, (px, py, pz) in enumerate(ped_coords):
        spos = add_floral_pedestal(m, i, px, py, pz, f_mats[i], ornate=0)
        slots.append(spos)
        m.push_group(f"slot_{i}", origin=spos, color=4)
        add_preview_tool(m, "hoe", i, spos, "hoe_iron" if i % 2 == 0 else "hoe_diamond", "tool_wood")
        m.pop_group()
        idle_tracks[f"slot_{i}"] = make_slot_idle_track(NS, f"t0/slot_{i}", 6.0, bob=1.2, phase_idx=i)

    # Animated decorations
    m.push_group("t0_bloom_core", origin=(0.0, 18.5, 0.0), color=5)
    m.crystal_mesh("t0_dew_gem", (0.0, 18.5, 0.0), 3.4, 5.2, "dew_crystal", sides=6)
    for k in range(4):
        a = k * math.tau / 4.0
        m.cube(f"t0_petal_{k}", (math.sin(a) * 5.2, 18.0, math.cos(a) * 5.2), (2.4, 0.9, 3.6), "flower_pink", rotation=(24, math.degrees(a), 0))
    m.pop_group()
    idle_tracks["t0_bloom_core"] = make_float_spin_track(NS, "t0/core", 6.0, bob=2.2, spin_deg=360.0)

    m.push_group("t0_lantern_swing", origin=(14.5, 25.0, -12.5), color=3)
    m.cube("t0_lan_cord", (14.5, 23.2, -12.5), (0.5, 3.4, 0.5), "vine_trellis")
    m.cube("t0_lan_body", (14.5, 20.0, -12.5), (3.4, 4.2, 3.4), "lantern_honey", "oak_bark", "oak_bark")
    m.pop_group()
    idle_tracks["t0_lantern_swing"] = make_sway_track(NS, "t0/lantern", 6.0, amp_x=4.5, amp_z=3.5)

    m.push_group("t0_vine_drape", origin=(-15.0, 30.0, -18.0), color=3)
    for k, (vx, vz) in enumerate([(-18.0, -16.0), (-14.0, -21.0), (-11.0, -17.0)]):
        m.cube(f"t0_vine_{k}", (vx, 25.5, vz), (1.4, 8.5, 1.4), "flower_violet" if k == 1 else "vine_trellis")
    m.pop_group()
    idle_tracks["t0_vine_drape"] = make_sway_track(NS, "t0/vine", 6.0, amp_x=5.0, amp_z=4.0, phase_flip=True)

    return m, slots, [{"name": "idle", "length": 6.0, "tracks": idle_tracks}]


def build_tier_1():
    m = ModelBuilder("kayanohime_tier_1", NS, UV)
    idle_tracks = {}

    m.push_group("static_body", color=0)
    # 12-sided mossy garden terrace + inner raised flower court
    m.profile_mesh(
        "t1_outer_bed",
        (0, 0, 0),
        sides=12,
        rings=[(0.0, 56.0), (4.2, 55.0), (7.0, 52.5)],
        materials=["moss_stone", "rooted_soil"],
        caps=("moss_stone", "lush_moss"),
    )
    m.profile_mesh(
        "t1_inner_court",
        (0, 7.0, 0),
        sides=10,
        rings=[(0.0, 28.0), (3.0, 27.0)],
        materials=["pale_limestone"],
        caps=(None, "oak_plank"),
    )
    m.profile_mesh(
        "t1_dew_basin",
        (0, 10.0, 0),
        sides=14,
        rings=[(0.0, 14.0), (2.4, 12.6), (3.6, 11.8)],
        materials=["pale_limestone", "gold_trim"],
        caps=(None, "dew_mandala"),
    )
    # South & East timber boardwalk ramps
    m.sloped_ramp_mesh("t1_ramp_s", (0, 0, 56.5), width=16.0, length=11.0, h_low=0.8, h_high=7.0, direction="+Z", top_mat="oak_plank", side_mat="moss_stone")
    m.sloped_ramp_mesh("t1_ramp_e", (56.5, 0, 0), width=14.0, length=10.5, h_low=0.8, h_high=7.0, direction="+X", top_mat="oak_plank", side_mat="moss_stone")

    # Asymmetric NW Curved-Eave Flower Gazebo (offset to NW so central sky stays wide open!)
    gx, gz = -28.0, -28.0
    for k in range(5):
        a = k * math.tau / 5.0 + 0.3
        px, pz = gx + math.sin(a) * 14.5, gz + math.cos(a) * 14.5
        m.cube(f"t1_gaz_col_{k}", (px, 26.0, pz), (2.8, 38.0, 2.8), "oak_bark")
    m.profile_mesh(
        "t1_gaz_roof_lo",
        (gx, 44.0, gz),
        sides=8,
        rings=[(0.0, 22.0), (7.0, 15.0), (13.0, 9.5)],
        materials=["moss_roof", "flower_pink"],
        caps=("oak_plank", None),
    )
    m.profile_mesh(
        "t1_gaz_roof_hi",
        (gx, 56.0, gz),
        sides=8,
        rings=[(0.0, 12.5), (8.5, 5.5), (14.0, 1.5)],
        materials=["moss_roof", "flower_violet"],
        caps=(None, "gold_trim"),
    )

    # Sweeping living wisteria-vine pergola arch from NW Gazebo to NE Flower Bell-Post
    m.bezier_tube_mesh(
        "t1_vine_arch",
        (-16.0, 44.0, -30.0),
        (8.0, 62.0, -34.0),
        (32.0, 38.0, -26.0),
        radius_start=2.8, radius_mid=2.6, radius_end=2.4,
        segments=9, sides=6, mat="oak_bark", accent_mat="flower_violet", jitter_amp=0.07,
    )
    # NE Trellis Flower Tower
    m.cube("t1_ne_post_a", (30.0, 23.0, -30.0), (3.0, 32.0, 3.0), "oak_bark")
    m.cube("t1_ne_post_b", (38.0, 23.0, -22.0), (3.0, 32.0, 3.0), "oak_bark")
    m.cube("t1_ne_lintel", (34.0, 39.5, -26.0), (16.0, 2.6, 4.0), "oak_bark", "moss_roof", rotation=(0, -45, 0))

    # Seasonal flower beds around garden rim
    for tag, (fx, fz), r, h, fm, sd in [
        ("nw", (-40.0, -14.0), 6.0, 9.5, "flower_pink", 11),
        ("ne", (38.0, -14.0), 5.8, 8.8, "flower_blue", 13),
        ("sw", (-36.0, 20.0), 5.6, 8.5, "flower_gold", 15),
        ("se", (34.0, 22.0), 5.8, 8.2, "flower_violet", 17),
        ("n",  (10.0, -44.0), 5.2, 7.6, "flower_white", 19),
    ]:
        add_flower_cluster(m, f"t1_bed_{tag}", fx, 7.0, fz, r, h, fm, sd)
    m.pop_group()

    # 8 pedestals strictly ordered (y, z, x): NW, N, NE, W, E, SW, SE, S
    ped_coords = [
        (-34.0, 7.0, -34.0), (0.0, 7.0, -42.0), (34.0, 7.0, -34.0),
        (-42.0, 7.0, 0.0),                      (42.0, 7.0, 0.0),
        (-34.0, 7.0, 34.0),  (34.0, 7.0, 34.0), (0.0, 7.0, 42.0),
    ]
    # Note: strictly check y,z,x order for T1!
    # Legacy T1: [(-3,0,-3), (0,0,-3), (3,0,-3), (-3,0,0), (3,0,0), (-3,0,3), (0,0,3), (3,0,3)]
    # So index 5=SW(-34,34), index 6=S(0,42), index 7=SE(34,34)! Let's place them in exact (y,z,x) order!
    ped_coords = [
        (-32.0, 7.0, -32.0), (0.0, 7.0, -42.0), (32.0, 7.0, -32.0),
        (-42.0, 7.0, 0.0),                      (42.0, 7.0, 0.0),
        (-32.0, 7.0, 32.0),  (0.0, 7.0, 42.0),  (32.0, 7.0, 32.0),
    ]
    f_cycle = ["flower_pink", "flower_blue", "flower_violet", "flower_gold", "flower_white", "flower_pink", "flower_blue", "flower_gold"]
    slots = []
    for i, (px, py, pz) in enumerate(ped_coords):
        spos = add_floral_pedestal(m, i, px, py, pz, f_cycle[i], ornate=1)
        slots.append(spos)
        m.push_group(f"slot_{i}", origin=spos, color=4)
        if i in (0, 2):
            add_preview_tool(m, "token", i, spos, "token_bloom", "tool_wood")
        else:
            add_preview_tool(m, "hoe", i, spos, "hoe_diamond" if i % 2 == 0 else "hoe_iron", "tool_wood")
        m.pop_group()
        idle_tracks[f"slot_{i}"] = make_slot_idle_track(NS, f"t1/slot_{i}", 8.0, bob=1.4, phase_idx=i)

    # Animated decorations
    m.push_group("t1_bloom_core", origin=(0.0, 28.0, 0.0), color=5)
    m.crystal_mesh("t1_dew_gem", (0.0, 28.0, 0.0), 4.6, 7.2, "dew_crystal", sides=8)
    for k in range(6):
        a = k * math.tau / 6.0
        m.cube(f"t1_lotus_p_{k}", (math.sin(a) * 7.2, 27.2, math.cos(a) * 7.2), (2.8, 1.0, 4.6), "flower_pink" if k % 2 == 0 else "flower_gold", rotation=(26, math.degrees(a), 0))
    m.pop_group()
    idle_tracks["t1_bloom_core"] = make_float_spin_track(NS, "t1/core", 8.0, bob=2.6, spin_deg=360.0)

    m.push_group("t1_petal_orbit", origin=(0.0, 32.0, 0.0), color=6)
    for k in range(6):
        a = k * math.tau / 6.0
        m.crystal_mesh(f"t1_p_orb_{k}", (math.sin(a) * 17.0, 32.0, math.cos(a) * 17.0), 2.0, 3.2, f_cycle[k], sides=5)
    m.pop_group()
    idle_tracks["t1_petal_orbit"] = make_float_spin_track(NS, "t1/orbit", 8.0, bob=1.8, spin_deg=-360.0, tilt_x=6.0)

    for tag, (lx, ly, lz), flip in [("l", (31.0, 38.0, -29.0), False), ("r", (37.0, 38.0, -23.0), True)]:
        m.push_group(f"t1_lantern_{tag}", origin=(lx, ly, lz), color=3)
        m.cube(f"t1_lan_cord_{tag}", (lx, ly - 2.4, lz), (0.5, 4.8, 0.5), "vine_trellis")
        m.cube(f"t1_lan_body_{tag}", (lx, ly - 6.2, lz), (3.8, 4.8, 3.8), "lantern_honey", "oak_bark", "oak_bark")
        m.pop_group()
        idle_tracks[f"t1_lantern_{tag}"] = make_sway_track(NS, f"t1/lan_{tag}", 8.0, amp_x=4.8, amp_z=3.8, phase_flip=flip)

    m.push_group("t1_wisteria_sway", origin=(8.0, 56.0, -34.0), color=3)
    for k, ox in enumerate((-8.0, 0.0, 8.0)):
        m.cube(f"t1_wist_{k}", (8.0 + ox, 48.0, -34.0), (2.2, 13.0, 2.2), "flower_violet" if k != 1 else "flower_pink")
    m.pop_group()
    idle_tracks["t1_wisteria_sway"] = make_sway_track(NS, "t1/wist", 8.0, amp_x=5.2, amp_z=3.6)

    return m, slots, [{"name": "idle", "length": 8.0, "tracks": idle_tracks}]


def build_tier_2():
    m = ModelBuilder("kayanohime_tier_2", NS, UV)
    idle_tracks = {}

    m.push_group("static_body", color=0)
    # 16-sided botanical garden plaza with petal-stream ring & elevated inner flower terrace
    m.profile_mesh(
        "t2_outer_plaza",
        (0, 0, 0),
        sides=16,
        rings=[(0.0, 85.0), (4.8, 84.0), (7.5, 81.5)],
        materials=["moss_stone", "rooted_soil"],
        caps=("moss_stone", "lush_moss"),
    )
    m.profile_mesh(
        "t2_petal_moat",
        (0, 7.5, 0),
        sides=16,
        rings=[(0.0, 62.0), (1.2, 61.0)],
        materials=["pale_limestone"],
        caps=(None, "petal_stream"),
    )
    m.profile_mesh(
        "t2_inner_island",
        (0, 7.5, 0),
        sides=12,
        rings=[(0.0, 44.0), (3.8, 43.0), (6.0, 41.5)],
        materials=["moss_stone", "pale_limestone"],
        caps=(None, "lush_moss"),
    )
    m.profile_mesh(
        "t2_dew_basin",
        (0, 13.5, 0),
        sides=16,
        rings=[(0.0, 16.5), (2.8, 15.0), (4.2, 14.0)],
        materials=["pale_limestone", "gold_trim"],
        caps=(None, "dew_mandala"),
    )

    # 4 arched wooden garden footbridges over the petal stream
    for d, (rx, rz) in [("+Z", (0, 85.5)), ("-Z", (0, -85.5)), ("+X", (85.5, 0)), ("-X", (-85.5, 0))]:
        m.sloped_ramp_mesh(f"t2_ramp_out_{d}", (rx, 0, rz), width=18.0, length=12.0, h_low=0.8, h_high=7.5, direction=d, top_mat="oak_plank", side_mat="moss_stone")
    for d, (bx, bz) in [("+Z", (0, 52.0)), ("-Z", (0, -52.0)), ("+X", (52.0, 0)), ("-X", (-52.0, 0))]:
        m.sloped_ramp_mesh(f"t2_bridge_{d}", (bx, 7.5, bz), width=16.0, length=21.0, h_low=1.2, h_high=6.0, direction=d, top_mat="oak_plank", side_mat="oak_bark")

    # South Blossom-Draped Wooden Garden Gate (+Z)
    m.cube("t2_gate_l", (-14.0, 31.0, 70.0), (4.4, 47.0, 4.4), "oak_bark", "gold_trim", "moss_stone")
    m.cube("t2_gate_r", (14.0, 31.0, 70.0), (4.4, 47.0, 4.4), "oak_bark", "gold_trim", "moss_stone")
    m.cube("t2_gate_beam", (0.0, 51.0, 70.0), (38.0, 4.0, 5.2), "oak_bark", "moss_roof")
    m.cube("t2_gate_roof_f", (0.0, 55.6, 73.2), (43.0, 2.8, 8.8), "moss_roof", "flower_pink", rotation=(18, 0, 0))
    m.cube("t2_gate_roof_b", (0.0, 55.6, 66.8), (43.0, 2.8, 8.8), "moss_roof", "flower_gold", rotation=(-18, 0, 0))

    # Towering Asymmetric NW Two-Tier Floral Veranda Pavilion (leaving center skylight wide open!)
    gx, gz = -42.0, -42.0
    for k in range(6):
        a = k * math.tau / 6.0
        px, pz = gx + math.sin(a) * 18.0, gz + math.cos(a) * 18.0
        m.cube(f"t2_pav_col_{k}", (px, 34.0, pz), (3.4, 53.0, 3.4), "oak_bark", "gold_trim")
    m.profile_mesh(
        "t2_pav_eave_1",
        (gx, 56.0, gz),
        sides=10,
        rings=[(0.0, 28.0), (8.5, 20.0), (15.0, 13.0)],
        materials=["moss_roof", "flower_pink"],
        caps=("oak_plank", None),
    )
    m.profile_mesh(
        "t2_pav_drum",
        (gx, 70.0, gz),
        sides=8,
        rings=[(0.0, 12.0), (16.0, 11.5)],
        materials=["oak_plank"],
        caps=(None, None),
    )
    m.profile_mesh(
        "t2_pav_eave_2",
        (gx, 85.0, gz),
        sides=10,
        rings=[(0.0, 21.0), (9.0, 11.0), (18.0, 2.0)],
        materials=["moss_roof", "flower_violet"],
        caps=("oak_plank", "gold_trim"),
    )

    # Sweeping Living Vine & Blossom Arch from NW Grand Pavilion to NE Hanging-Garden Tower
    m.bezier_tube_mesh(
        "t2_grand_vine_arch",
        (-24.0, 68.0, -44.0),
        (12.0, 98.0, -48.0),
        (46.0, 60.0, -34.0),
        radius_start=4.2, radius_mid=3.6, radius_end=3.8,
        segments=10, sides=8, mat="oak_bark", accent_mat="flower_violet", jitter_amp=0.06,
    )

    # NE Terraced Hanging-Garden Flower Tower
    m.profile_mesh(
        "t2_ne_tower",
        (46.0, 7.5, -34.0),
        sides=8,
        rings=[(0.0, 15.0), (18.0, 13.0), (36.0, 11.0), (52.0, 12.5)],
        materials=["moss_stone", "oak_bark", "vine_trellis"],
        caps=("moss_stone", "lush_moss"),
    )
    m.profile_mesh(
        "t2_ne_canopy",
        (46.0, 60.0, -34.0),
        sides=8,
        rings=[(0.0, 19.0), (9.0, 10.5), (16.5, 2.0)],
        materials=["moss_roof", "flower_blue"],
        caps=("oak_plank", "gold_trim"),
    )

    # Four-season lush flower mounds around perimeter
    for tag, (fx, fz), r, h, fm, sd in [
        ("nw", (-64.0, -18.0), 8.0, 13.0, "flower_pink", 21),
        ("ne", (62.0, -14.0), 7.5, 12.0, "flower_blue", 23),
        ("sw", (-62.0, 24.0), 7.5, 11.5, "flower_gold", 25),
        ("se", (60.0, 24.0), 7.5, 11.5, "flower_violet", 27),
        ("n1", (-12.0, -68.0), 6.8, 10.5, "flower_white", 29),
        ("n2", (18.0, -66.0), 6.8, 10.5, "flower_pink", 31),
    ]:
        add_flower_cluster(m, f"t2_garden_{tag}", fx, 7.5, fz, r, h, fm, sd)
    m.pop_group()

    # 12 pedestals strictly ordered (y, z, x):
    #   oNW, oNE, iNW, iN, iNE, iW, iE, iSW, iS, iSE, oSW, oSE
    ped_coords = [
        (-56.0, 7.5, -56.0), (56.0, 7.5, -56.0),
        (-28.0, 13.5, -28.0), (0.0, 13.5, -34.0), (28.0, 13.5, -28.0),
        (-34.0, 13.5, 0.0),                        (34.0, 13.5, 0.0),
        (-28.0, 13.5, 28.0),  (0.0, 13.5, 34.0),   (28.0, 13.5, 28.0),
        (-56.0, 7.5, 56.0),   (56.0, 7.5, 56.0),
    ]
    f_cycle = [
        "flower_pink", "flower_blue",
        "flower_violet", "flower_white", "flower_gold",
        "flower_pink", "flower_blue",
        "flower_gold", "flower_white", "flower_violet",
        "flower_gold", "flower_pink",
    ]
    slots = []
    for i, (px, py, pz) in enumerate(ped_coords):
        orn = 2 if py > 10.0 else 1
        spos = add_floral_pedestal(m, i, px, py, pz, f_cycle[i], ornate=orn)
        slots.append(spos)
        m.push_group(f"slot_{i}", origin=spos, color=4)
        if i in (0, 1, 10):
            add_preview_tool(m, "token", i, spos, "token_bloom", "tool_wood")
        else:
            add_preview_tool(m, "hoe", i, spos, "hoe_diamond" if orn == 2 else "hoe_iron", "tool_wood")
        m.pop_group()
        idle_tracks[f"slot_{i}"] = make_slot_idle_track(NS, f"t2/slot_{i}", 12.0, bob=1.5, phase_idx=i)

    # Animated decorations
    m.push_group("t2_bloom_core", origin=(0.0, 42.0, 0.0), color=5)
    m.crystal_mesh("t2_dew_gem", (0.0, 42.0, 0.0), 6.2, 9.6, "dew_crystal", sides=8)
    for k in range(8):
        a = k * math.tau / 8.0
        m.cube(f"t2_lotus_{k}", (math.sin(a) * 10.2, 41.0, math.cos(a) * 10.2), (3.4, 1.2, 5.8), "flower_pink" if k % 2 == 0 else "flower_gold", rotation=(28, math.degrees(a), 0))
    m.pop_group()
    idle_tracks["t2_bloom_core"] = make_float_spin_track(NS, "t2/core", 12.0, bob=3.4, spin_deg=360.0)

    m.push_group("t2_petal_orbit_in", origin=(0.0, 48.0, 0.0), color=6)
    for k in range(6):
        a = k * math.tau / 6.0
        m.crystal_mesh(f"t2_porb_in_{k}", (math.sin(a) * 21.0, 48.0, math.cos(a) * 21.0), 2.4, 3.8, f_cycle[k], sides=6)
    m.pop_group()
    idle_tracks["t2_petal_orbit_in"] = make_float_spin_track(NS, "t2/orbit_in", 12.0, bob=2.2, spin_deg=360.0, tilt_x=8.0, tilt_z=4.0)

    m.push_group("t2_petal_orbit_out", origin=(0.0, 56.0, 0.0), color=6)
    for k in range(8):
        a = k * math.tau / 8.0
        m.cube(f"t2_porb_out_{k}", (math.sin(a) * 32.0, 56.0, math.cos(a) * 32.0), (3.2, 1.4, 4.4), f_cycle[(k + 2) % len(f_cycle)], rotation=(18, math.degrees(a), 20))
    m.pop_group()
    idle_tracks["t2_petal_orbit_out"] = make_float_spin_track(NS, "t2/orbit_out", 12.0, bob=2.8, spin_deg=-360.0, tilt_x=-6.0, tilt_z=5.0)

    # Gate ribbons & dual hanging garden lanterns
    m.push_group("t2_gate_ribbons", origin=(0.0, 49.0, 70.0), color=3)
    for sx in (-6.5, 0.0, 6.5):
        m.cube(f"t2_rib_{sx}", (sx, 45.2, 70.0), (1.8, 6.5, 0.6), "shide_ribbon", rotation=(0, 0, 10 if sx >= 0 else -10))
    m.pop_group()
    idle_tracks["t2_gate_ribbons"] = make_sway_track(NS, "t2/ribbon", 12.0, amp_x=5.5, amp_z=3.5)

    for tag, (lx, ly, lz), flip in [("l", (-14.0, 49.0, 73.5), False), ("r", (14.0, 49.0, 73.5), True)]:
        m.push_group(f"t2_gate_lan_{tag}", origin=(lx, ly, lz), color=3)
        m.cube(f"t2_glan_cord_{tag}", (lx, ly - 2.5, lz), (0.5, 5.0, 0.5), "vine_trellis")
        m.cube(f"t2_glan_body_{tag}", (lx, ly - 6.8, lz), (4.2, 5.2, 4.2), "lantern_honey", "oak_bark", "oak_bark")
        m.pop_group()
        idle_tracks[f"t2_gate_lan_{tag}"] = make_sway_track(NS, f"t2/glan_{tag}", 12.0, amp_x=4.5, amp_z=3.5, phase_flip=flip)

    m.push_group("t2_arch_wisteria", origin=(12.0, 88.0, -48.0), color=3)
    for k, ox in enumerate((-12.0, -4.0, 4.0, 12.0)):
        m.cube(f"t2_awist_{k}", (12.0 + ox, 76.0, -48.0), (2.4, 18.0, 2.4), "flower_violet" if k % 2 == 0 else "flower_pink")
    m.pop_group()
    idle_tracks["t2_arch_wisteria"] = make_sway_track(NS, "t2/awist", 12.0, amp_x=5.0, amp_z=3.5, phase_flip=True)

    return m, slots, [{"name": "idle", "length": 12.0, "tracks": idle_tracks}]


def main():
    recipes = {
        "kayanohime_arbor": [
            "gensokyou:ritual_core",
            "gensokyou:ritual_stone_0",
            "gensokyou:ritual_stone_0",
            "gensokyou:ritual_pedestal",
            "gensokyou:ritual_pedestal",
            "minecraft:moss_block",
            "minecraft:oak_log",
            "minecraft:poppy",
            "minecraft:lantern",
        ],
        "kayanohime_arbor_t1": [
            "gensokyou:kayanohime_arbor",
            "gensokyou:ritual_stone_1",
            "gensokyou:ritual_stone_1",
            "gensokyou:ritual_pedestal",
            "gensokyou:ritual_pedestal",
            "minecraft:moss_block",
            "minecraft:cornflower",
            "gensokyou:spirit_iron",
            "gensokyou:spirit_iron",
        ],
        "kayanohime_arbor_t2": [
            "gensokyou:kayanohime_arbor_t1",
            "gensokyou:ritual_stone_2",
            "gensokyou:ritual_stone_2",
            "gensokyou:ritual_pedestal",
            "gensokyou:ritual_pedestal",
            "minecraft:flowering_azalea",
            "minecraft:lily_of_the_valley",
            "gensokyou:star_silver",
            "gensokyou:refined_cinnabar",
        ],
    }
    run_ritual_build(
        out_dir=OUT,
        ns=NS,
        prefix="kayanohime",
        atlas_img=build_atlas(),
        tier_builders=[build_tier_0, build_tier_1, build_tier_2],
        tier_short_titles=["Kayanohime T0", "Kayanohime T1", "Kayanohime T2"],
        tier_lineup_titles=[
            "Tier 0: Mossy Flower Bower (4 slots)",
            "Tier 1: Wisteria Pergola Pavilion (8 slots)",
            "Tier 2: Four-Seasons Floral Sanctuary (12 slots)",
        ],
        slot_map_header="Kayanohime Arbor (T0-T2) - Stable Slot Positioning Map (+Z South Front, 16u = 1 block)",
        slot_labels=[
            ["N", "W", "E", "S"],
            ["NW", "N", "NE", "W", "E", "SW", "S", "SE"],
            ["oNW", "oNE", "iNW", "iN", "iNE", "iW", "iE", "iSW", "iS", "iSE", "oSW", "oSE"],
        ],
        pano_label="Kayanohime Arbor (T0 -> T2) True 1:1 Scale Progression Lineup",
        recipes=recipes,
        bg_rgb=(20, 30, 26),
        core_color=(112, 224, 158),
        slot_color=(238, 156, 188),
    )


if __name__ == "__main__":
    main()
