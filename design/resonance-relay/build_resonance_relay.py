"""Procedural Blockbench (free format) model generator for
万象共鸣之仪 (gensokyou:resonance_relay) — Arcane Magic Spire Edition (T2 / T3 / T4 / T5).

Hard constraints (docs/model-ritual-design-briefs.md):
- Business ID: gensokyou:resonance_relay
- Tiers: T2, T3, T4, T5 ONLY (no T0/T1)
- Pedestals: 0 / 0 / 0 / 0 (no offering dishes, no spirit-core battery slots)
- Function: Zero-buffer wireless spirit routing tower; GUI configures input/output links.
- Aesthetic: Mystical Gensokyo / Arcane Magic Tower — carved night-stone & moon-marble
  masonry, tiered curved eaves, pointed gothic-fantasy arch galleries, floating runestones,
  crescent resonance horns, glowing arcane astrolabe rings, and an open-blooming amethyst
  lotus crown (NOT an industrial steel radio pylon).
- Direction cues:
  * Lower Intake: verdigris eaves, jade-cyan mana arches & ground runestone ring
  * Mid Conduit: hollow arched stone galleries, floating orbit shards & tilted rune halos
  * Upper Emission: golden-amethyst blooming lotus petals, crescent horns & grand zenith crystal
- Beam clearance: Open arched core gallery & wide open-top lotus crown for unobstructed beams.
- Scale: Tall spire silhouette; T2 ~18b, T3 ~30b, T4 ~45b, T5 ~60b.
- Animations: Seamless looping `idle` + seamless looping `active` (running state).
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
    clamp_rgb,
    compute_stats,
    extract_scene_faces,
    hash2,
    kf,
    make_bbmodel_doc,
    render_view,
    rot_matrix_zyx,
)
from _mesh_winding import outward_mesh

OUT = Path(__file__).resolve().parent
NS = "resonance_relay"
PREFIX = "resonance_relay"
BG_RGB = (16, 17, 28)

# ---------------------------------------------------------------------------
# 256x256 Arcane Magic Tower Shared Atlas (4x4 grid of 64x64 swatches)
# ---------------------------------------------------------------------------
ATLAS_TILES = [
    ("night_stone", 0, 0),
    ("carved_indigo", 1, 0),
    ("moon_marble", 2, 0),
    ("obsidian_rune", 3, 0),
    ("verdigris_eave", 0, 1),
    ("jade_intake", 1, 1),
    ("intake_mana", 2, 1),
    ("arcane_slate", 3, 1),
    ("antique_gold", 0, 2),
    ("star_silver", 1, 2),
    ("amethyst_deep", 2, 2),
    ("amethyst_glow", 3, 2),
    ("arcane_violet", 0, 3),
    ("starlight_core", 1, 3),
    ("rune_lectern", 2, 3),
    ("star_tapestry", 3, 3),
]

UV_MAP: dict[str, tuple[int, int, int, int]] = {}
for _name, _gx, _gy in ATLAS_TILES:
    _u0 = _gx * 64 + 2
    _v0 = _gy * 64 + 2
    UV_MAP[_name] = (_u0, _v0, _u0 + 60, _v0 + 60)


def build_atlas() -> Image.Image:
    img = Image.new("RGBA", (TEX_SIZE, TEX_SIZE), (18, 19, 30, 255))
    px = img.load()

    def fill_tile(gx: int, gy: int, fn):
        x0, y0 = gx * 64, gy * 64
        for ly in range(64):
            for lx in range(64):
                px[x0 + lx, y0 + ly] = fn(lx, ly)

    # (0,0) night_stone: deep twilight blue-indigo dressed masonry
    def tex_night_stone(x, y):
        n = (hash2(x // 2, y // 2, 11) - 0.5) * 14
        mortar = (y % 16 == 0) or ((x + (y // 16) * 16) % 32 == 0)
        hi = 7 if (y % 16 == 1) else 0
        base = (42, 44, 68) if not mortar else (26, 27, 44)
        return clamp_rgb(base[0] + n + hi, base[1] + n + hi, base[2] + n + hi * 1.2)

    # (1,0) carved_indigo: fluted twilight temple stone with faint gold inlay lines
    def tex_carved_indigo(x, y):
        flute = math.sin(x * math.pi / 6.0) * 7
        n = (hash2(x // 2, y // 2, 23) - 0.5) * 10
        if y in (6, 7, 56, 57):
            return clamp_rgb(192 + n, 162 + n, 92 + n)  # gold frieze
        return clamp_rgb(56 + flute + n, 54 + flute + n, 86 + flute + n)

    # (2,0) moon_marble: luminous pale alabaster / moonstone trim
    def tex_moon_marble(x, y):
        vein = math.sin((x * 0.12 + y * 0.08) + hash2(x // 4, y // 4, 31) * 1.4) * 10
        n = (hash2(x // 2, y // 2, 37) - 0.5) * 8
        edge = 10 if (x in (2, 3, 60, 61) or y in (2, 3, 60, 61)) else 0
        return clamp_rgb(206 + vein + n + edge, 208 + vein + n + edge, 224 + vein * 0.8 + n + edge)

    # (3,0) obsidian_rune: deep mystical black-violet stone with inlaid glowing sigil ring
    def tex_obsidian_rune(x, y):
        dx, dy = x - 31.5, y - 31.5
        r = math.hypot(dx, dy)
        ang = math.atan2(dy, dx)
        n = (hash2(x // 2, y // 2, 41) - 0.5) * 10
        if abs(r - 22.0) < 1.6 or (abs(r - 13.0) < 1.3 and int((ang + math.pi) * 6 / math.pi) % 2 == 0):
            return clamp_rgb(168 + n, 118 + n, 246 + n)
        return clamp_rgb(28 + n, 24 + n, 46 + n)

    # (0,1) verdigris_eave: mystical temple roof tiles in weathered jade-verdigris
    def tex_verdigris_eave(x, y):
        tile_x = (x + (y // 12) * 6) % 12
        tile_y = y % 12
        n = (hash2(x // 2, y // 2, 53) - 0.5) * 16
        ridge = 14 if tile_y in (1, 2) else (-16 if tile_y == 0 else 0)
        seam = -14 if tile_x == 0 else 0
        return clamp_rgb(64 + n + ridge + seam, 148 + n + ridge + seam, 142 + n + ridge + seam)

    # (1,1) jade_intake: carved celadon-jade spirit stone (INTAKE signature)
    def tex_jade_intake(x, y):
        swirl = math.sin(x * 0.14) * math.cos(y * 0.14) * 12
        n = (hash2(x // 2, y // 2, 61) - 0.5) * 12
        if x in (5, 58) or y in (5, 58):
            return clamp_rgb(174, 232, 220)
        return clamp_rgb(82 + swirl + n, 186 + swirl + n, 174 + swirl + n)

    # (2,1) intake_mana: ethereal aqua-emerald intake mana glow
    def tex_intake_mana(x, y):
        d = min(1.0, math.hypot((x - 31.5) / 31.5, (y - 31.5) / 31.5))
        k = 1.0 - d * 0.48
        n = (hash2(x // 2, y // 2, 67) - 0.5) * 10
        return clamp_rgb(84 * k + 34 + n, 232 * k + 20 + n, 224 * k + 24 + n)

    # (3,1) arcane_slate: deep plum-slate masonry with faint starlight mortar
    def tex_arcane_slate(x, y):
        n = (hash2(x // 2, y // 2, 71) - 0.5) * 14
        mortar = (y % 16 == 0) or ((x + (y // 16) * 16) % 32 == 0)
        if mortar:
            return clamp_rgb(74 + n, 58 + n, 108 + n)
        return clamp_rgb(62 + n, 48 + n, 92 + n)

    # (0,2) antique_gold: ornate enchanted gold filigree
    def tex_antique_gold(x, y):
        sheen = math.cos((x - y) * 0.15) * 18
        n = (hash2(x // 2, y // 2, 83) - 0.5) * 10
        trim = -20 if (y in (5, 58) or x in (5, 58)) else 0
        return clamp_rgb(236 + sheen + n + trim, 194 + sheen * 0.85 + n + trim, 94 + sheen * 0.45 + n + trim)

    # (1,2) star_silver: cool celestial silver-platinum metal
    def tex_star_silver(x, y):
        sheen = math.sin((x + y) * 0.18) * 16
        n = (hash2(x // 2, y // 2, 89) - 0.5) * 8
        return clamp_rgb(186 + sheen + n, 198 + sheen + n, 224 + sheen * 0.8 + n)

    # (2,2) amethyst_deep: deep magical amethyst crystal facets
    def tex_amethyst_deep(x, y):
        facet = ((x + y * 2) // 11) % 3
        delta = (-16, 4, 20)[facet]
        n = (hash2(x // 2, y // 2, 97) - 0.5) * 10
        return clamp_rgb(134 + delta + n, 68 + delta * 0.7 + n, 218 + delta + n)

    # (3,2) amethyst_glow: radiant lavender-rose crystal
    def tex_amethyst_glow(x, y):
        diag = math.sin((x - y) * 0.20) * 16
        n = (hash2(x // 2, y // 2, 101) - 0.5) * 8
        return clamp_rgb(206 + diag + n, 136 + diag + n, 252 + diag * 0.4 + n)

    # (0,3) arcane_violet: vivid magenta-violet emission spell light
    def tex_arcane_violet(x, y):
        d = min(1.0, math.hypot((x - 31.5) / 31.5, (y - 31.5) / 31.5))
        k = 1.0 - d * 0.38
        n = (hash2(x // 2, y // 2, 107) - 0.5) * 10
        return clamp_rgb(214 * k + 38 + n, 92 * k + 32 + n, 250 * k + 5 + n)

    # (1,3) starlight_core: incandescent pearl-violet star core
    def tex_starlight_core(x, y):
        d = min(1.0, math.hypot((x - 31.5) / 31.5, (y - 31.5) / 31.5))
        k = 1.0 - d * 0.25
        return clamp_rgb(246 * k + 9, 228 * k + 22, 255)

    # (2,3) rune_lectern: magic astrolabe lectern face (aqua intake base -> violet star emit top)
    def tex_rune_lectern(x, y):
        if x < 5 or x > 58 or y < 5 or y > 58:
            return clamp_rgb(218, 176, 86)  # gold filigree frame
        dx, dy = x - 31.5, y - 31.5
        r = math.hypot(dx, dy)
        # Star & crescent flow glyph
        if abs(r - 19.0) < 1.6:
            return clamp_rgb(218, 178, 90)
        if abs(dx) < 2.2 and 12 <= y <= 52:
            return clamp_rgb(232, 172, 255) if y < 32 else clamp_rgb(96, 232, 224)
        if abs(y - (16 + abs(dx))) < 2.0 and y <= 32:
            return clamp_rgb(236, 186, 255)
        return clamp_rgb(30, 26, 52)

    # (3,3) star_tapestry: deep indigo-violet mystical banner with gold star motif
    def tex_star_tapestry(x, y):
        if x < 6 or x > 57 or y < 4 or y > 59:
            return clamp_rgb(220, 178, 86)
        dx, dy = abs(x - 31.5), abs(y - 31.5)
        if dx + dy < 10.0 or (dx < 2.0 and dy < 18.0) or (dy < 2.0 and dx < 18.0):
            return clamp_rgb(242, 214, 138)
        n = (hash2(x // 2, y // 2, 113) - 0.5) * 10
        return clamp_rgb(66 + n, 38 + n, 108 + n)

    fns = {
        "night_stone": tex_night_stone,
        "carved_indigo": tex_carved_indigo,
        "moon_marble": tex_moon_marble,
        "obsidian_rune": tex_obsidian_rune,
        "verdigris_eave": tex_verdigris_eave,
        "jade_intake": tex_jade_intake,
        "intake_mana": tex_intake_mana,
        "arcane_slate": tex_arcane_slate,
        "antique_gold": tex_antique_gold,
        "star_silver": tex_star_silver,
        "amethyst_deep": tex_amethyst_deep,
        "amethyst_glow": tex_amethyst_glow,
        "arcane_violet": tex_arcane_violet,
        "starlight_core": tex_starlight_core,
        "rune_lectern": tex_rune_lectern,
        "star_tapestry": tex_star_tapestry,
    }
    for name, gx, gy in ATLAS_TILES:
        fill_tile(gx, gy, fns[name])
    return img


# ---------------------------------------------------------------------------
# Arcane Architecture Primitives (Curved Masonry, Eaves, Arches, Runestones)
# ---------------------------------------------------------------------------
def add_arcane_halo(
    b: ModelBuilder,
    prefix: str,
    y_center: float,
    radius: float,
    thickness_r: float,
    height: float,
    sides: int,
    mat: str,
    accent_mat: str | None = None,
    gem_mat: str | None = None,
    gem_every: int = 0,
    tilt_x: float = 0.0,
    tilt_z: float = 0.0,
):
    """Floating enchanted astrolabe / rune halo centered at (0, y_center, 0)."""
    rot_m = rot_matrix_zyx(tilt_x, 0.0, tilt_z)
    seg_len = 2.0 * radius * math.tan(math.pi / sides) * 1.03
    for i in range(sides):
        ang = i * math.tau / sides
        local_p = np.array([radius * math.sin(ang), 0.0, radius * math.cos(ang)])
        world_p = rot_m @ local_p + np.array([0.0, y_center, 0.0])
        yaw_deg = math.degrees(ang)
        seg_mat = accent_mat if (accent_mat and i % 2 == 1) else mat
        b.cube(
            f"{prefix}_seg_{i}",
            (float(world_p[0]), float(world_p[1]), float(world_p[2])),
            (seg_len, height, thickness_r),
            seg_mat,
            rotation=(tilt_x, yaw_deg, tilt_z),
        )
        if gem_mat and gem_every > 0 and i % gem_every == 0:
            gp_local = np.array([(radius + thickness_r * 0.85) * math.sin(ang), 0.0, (radius + thickness_r * 0.85) * math.cos(ang)])
            gp_world = rot_m @ gp_local + np.array([0.0, y_center, 0.0])
            b.crystal_mesh(
                f"{prefix}_gem_{i}",
                (float(gp_world[0]), float(gp_world[1]), float(gp_world[2])),
                radius=max(2.2, thickness_r * 0.85),
                half_h=max(4.4, height * 1.25),
                mat=gem_mat,
                sides=4,
                rotation=(tilt_x, yaw_deg, tilt_z),
            )


def add_magic_eave_collar(
    b: ModelBuilder,
    name: str,
    y_base: float,
    inner_r: float,
    outer_r: float,
    height: float,
    sides: int,
    roof_mat: str,
    trim_mat: str,
    under_mat: str = "night_stone",
    upturn_corners: bool = True,
):
    """Curved fantasy/Eastern-gothic flaring roof eave around a hollow tower collar."""
    # Hollow polygonal skirt built as radial sloped wedges so the central beam stays 100% open!
    seg_w_out = 2.0 * outer_r * math.tan(math.pi / sides) * 1.06
    mid_r = (inner_r + outer_r) * 0.5
    slope_len = math.hypot(outer_r - inner_r, height)
    pitch_deg = math.degrees(math.atan2(height, max(1.0, outer_r - inner_r)))
    for i in range(sides):
        ang_deg = i * 360.0 / sides
        a = math.radians(ang_deg)
        s, c = math.sin(a), math.cos(a)
        b.cube(
            f"{name}_tile_{i}",
            (mid_r * s, y_base + height * 0.5, mid_r * c),
            (seg_w_out * 0.88, max(2.4, height * 0.22), slope_len),
            roof_mat,
            bottom_mat=under_mat,
            rotation=(pitch_deg, ang_deg, 0.0),
        )
        # Decorative upturned corner ridge / finial
        if upturn_corners and i % (1 if sides <= 8 else 2) == 0:
            ca = math.radians(ang_deg + 180.0 / sides)
            sc, cc = math.sin(ca), math.cos(ca)
            p0 = (inner_r * sc, y_base + height * 0.88, inner_r * cc)
            p1 = (mid_r * 1.04 * sc, y_base + height * 0.22, mid_r * 1.04 * cc)
            p2 = ((outer_r + 5.0) * sc, y_base + height * 0.42, (outer_r + 5.0) * cc)
            b.bezier_tube_mesh(
                f"{name}_ridge_{i}",
                p0,
                p1,
                p2,
                radius_start=max(1.8, height * 0.14),
                radius_mid=max(1.6, height * 0.12),
                radius_end=max(1.2, height * 0.09),
                segments=4,
                sides=5,
                mat=trim_mat,
                jitter_amp=0.0,
                cap_ends=True,
            )


def add_sanctum_foundation(
    b: ModelBuilder,
    tier: int,
    sides: int,
    outer_r: float,
    plinth_h: float,
    steps: int,
    ramp_w: float,
    ramp_len: float,
):
    """Stepped mystical stone sanctuary platform with glowing rune circle inlay."""
    rings = []
    mats = []
    cur_y = 0.0
    step_h = plinth_h / steps
    for s in range(steps):
        r_cur = outer_r * (1.0 - s * 0.13)
        r_bev = r_cur * 0.94
        rings.append((cur_y, r_cur))
        rings.append((cur_y + step_h * 0.78, r_cur))
        rings.append((cur_y + step_h, r_bev))
        mats.append("night_stone" if s % 2 == 0 else "carved_indigo")
        mats.append("jade_intake" if s == 0 else ("antique_gold" if s == steps - 1 else "moon_marble"))
        if s < steps - 1:
            mats.append("night_stone")
        cur_y += step_h
    b.profile_mesh(
        f"t{tier}_sanctum_base",
        (0.0, 0.0, 0.0),
        sides=sides,
        rings=rings,
        materials=mats,
        caps=("night_stone", "obsidian_rune"),
    )

    # Walkable stone stairs/ramps (+Z always; 4-way for T3-T5)
    dirs = ["+Z"] if tier == 2 else ["+Z", "-Z", "+X", "-X"]
    for d in dirs:
        offset = outer_r + ramp_len * 0.34
        cx = offset if d == "+X" else (-offset if d == "-X" else 0.0)
        cz = offset if d == "+Z" else (-offset if d == "-Z" else 0.0)
        b.sloped_ramp_mesh(
            f"t{tier}_stair_{d}",
            (cx, 0.0, cz),
            width=ramp_w,
            length=ramp_len,
            h_low=0.0,
            h_high=plinth_h,
            direction=d,
            top_mat="moon_marble" if d == "+Z" else "carved_indigo",
            side_mat="night_stone",
        )

    # Four narrow landings bridge the core-room floor to the high end of each ramp.
    # Keep these as individual paths: a full circular terrace overlaps the core-room
    # platform and hides the actual gaps without matching the four approaches.
    if tier >= 3:
        room_edge = outer_r * (1.0 - 0.13 * (steps - 1)) * 0.94
        ramp_inner_edge = outer_r - ramp_len * 0.16
        bridge_start = room_edge - 1.5
        bridge_end = ramp_inner_edge + 1.5
        bridge_length = bridge_end - bridge_start
        bridge_center = (bridge_start + bridge_end) / 2.0
        bridge_directions = (
            ("south", (0.0, plinth_h - 1.0, bridge_center), (ramp_w, 2.0, bridge_length)),
            ("north", (0.0, plinth_h - 1.0, -bridge_center), (ramp_w, 2.0, bridge_length)),
            ("east", (bridge_center, plinth_h - 1.0, 0.0), (bridge_length, 2.0, ramp_w)),
            ("west", (-bridge_center, plinth_h - 1.0, 0.0), (bridge_length, 2.0, ramp_w)),
        )
        for direction, center, size in bridge_directions:
            b.cube(
                f"t{tier}_ramp_landing_{direction}", center, size,
                side_mat="night_stone", top_mat="moon_marble", bottom_mat="night_stone",
            )


def add_arcane_lectern_core(b: ModelBuilder, tier: int, plinth_h: float):
    """Visible lectern stands on the plinth top; the business core remains at anchor (0, 0, 0)."""
    b.profile_mesh(
        f"t{tier}_core_altar",
        (0.0, plinth_h, 0.0),
        sides=8,
        rings=[
            (0.0, 12.5),
            (6.0, 10.6),
            (15.0, 8.2),
            (21.0, 9.8),
            (24.0, 7.8),
        ],
        materials=["night_stone", "obsidian_rune", "antique_gold", "arcane_slate"],
        caps=("night_stone", "obsidian_rune"),
    )
    # South-facing (+Z) arcane astrolabe lectern
    b.cube(
        f"t{tier}_lectern_pillar",
        (0.0, plinth_h + 11.5, 11.5),
        (9.5, 14.0, 5.8),
        "carved_indigo",
        top_mat="antique_gold",
    )
    b.cube(
        f"t{tier}_lectern_tablet",
        (0.0, plinth_h + 16.5, 14.5),
        (8.8, 8.8, 1.5),
        "rune_lectern",
        rotation=(-26.0, 0.0, 0.0),
    )
    # Small intake (aqua) -> emit (violet) crystal studs on lectern
    b.crystal_mesh(f"t{tier}_lectern_in_gem", (0.0, plinth_h + 7.2, 15.2), 2.0, 2.8, "intake_mana", sides=4)
    b.crystal_mesh(f"t{tier}_lectern_out_gem", (0.0, plinth_h + 22.8, 12.2), 2.2, 3.2, "arcane_violet", sides=4)


def add_core_astrolabe_dial(b: ModelBuilder, tier: int, plinth_h: float) -> str:
    """Small floating star dial that rotates independently above the lectern face."""
    name = f"t{tier}_core_astrolabe"
    dial_y, dial_z = plinth_h + 21.9, 16.8
    b.push_group(name, origin=(0.0, dial_y, dial_z), color=7)
    b.profile_mesh(
        f"{name}_dial",
        (0.0, dial_y, dial_z),
        sides=12,
        rings=[(-0.2, 2.0), (0.1, 2.0), (0.1, 1.65), (0.45, 1.3)],
        materials=["antique_gold", "star_silver", "arcane_violet"],
        caps=("antique_gold", "rune_lectern"),
    )
    add_arcane_halo(
        b, f"{name}_rim", dial_y + 0.5, 1.55, 0.12, 0.22, 12,
        "star_silver", accent_mat="antique_gold",
    )
    b.pop_group()
    return name


def add_intake_monolith_ring(
    b: ModelBuilder,
    tier: int,
    count: int,
    ring_r: float,
    y_base: float,
    height: float,
    rad: float,
    phase_deg: float = 0.0,
):
    """Circle of leaning carved jade-and-verdigris intake runestone monoliths + mana arches."""
    for i in range(count):
        ang_deg = phase_deg + i * 360.0 / count
        a = math.radians(ang_deg)
        s, c = math.sin(a), math.cos(a)
        # Skip exact +Z path so player has clean walkway to core lectern
        if abs(s) < 0.20 and c > 0.85:
            continue
        # Graceful inward-leaning runestone obelisk
        b.spire_mesh(
            f"t{tier}_intake_monolith_{i}",
            (ring_r * s, y_base, ring_r * c),
            height=height,
            base_r=rad,
            tip_offset=(-rad * 1.15 * s, -rad * 1.15 * c),
            sides=6,
            seed=tier * 17 + i,
            mat="night_stone",
            cap_mat="jade_intake",
            accent_mat="intake_mana",
            jitter_amp=0.05,
        )
        # Glowing aqua intake crystal floating just above each monolith tip
        b.crystal_mesh(
            f"t{tier}_intake_gem_{i}",
            ((ring_r - rad * 1.15) * s, y_base + height + 5.5, (ring_r - rad * 1.15) * c),
            radius=max(2.2, rad * 0.42),
            half_h=max(4.5, rad * 0.85),
            mat="intake_mana",
            sides=4,
        )


def add_gothic_flying_arches(
    b: ModelBuilder,
    tier: int,
    count: int,
    r_foot: float,
    y_foot: float,
    r_attach: float,
    y_attach: float,
    arch_bulge: float,
    rad_base: float,
    rad_top: float,
    phase_deg: float = 45.0,
    mat: str = "carved_indigo",
    trim: str = "antique_gold",
):
    """Sweeping gothic-fantasy stone flying arches with moonstone piers & gold crests."""
    for i in range(count):
        ang = math.radians(phase_deg + i * 360.0 / count)
        s, c = math.sin(ang), math.cos(ang)
        # Ornate outer buttress pinnacle
        b.profile_mesh(
            f"t{tier}_arch_pier_{i}",
            (r_foot * s, 0.0, r_foot * c),
            sides=6,
            rings=[
                (0.0, rad_base * 1.65),
                (y_foot * 0.7, rad_base * 1.35),
                (y_foot + 10.0, rad_base * 1.15),
                (y_foot + 26.0, rad_base * 0.35),
            ],
            materials=["night_stone", "moon_marble", "verdigris_eave"],
            caps=("night_stone", "antique_gold"),
        )
        # Sweeping arched stone rib
        p0 = (r_foot * s, y_foot, r_foot * c)
        p2 = (r_attach * s, y_attach, r_attach * c)
        p1 = (
            ((r_foot + r_attach) * 0.5 + arch_bulge) * s,
            y_foot + (y_attach - y_foot) * 0.68,
            ((r_foot + r_attach) * 0.5 + arch_bulge) * c,
        )
        b.bezier_tube_mesh(
            f"t{tier}_flying_arch_{i}",
            p0,
            p1,
            p2,
            radius_start=rad_base,
            radius_mid=(rad_base + rad_top) * 0.58,
            radius_end=rad_top,
            segments=9,
            sides=6,
            mat=mat,
            accent_mat=trim,
            jitter_amp=0.0,
            cap_ends=True,
        )


def add_arcane_tower_stories(
    b: ModelBuilder,
    tier: int,
    stories: list[dict],
):
    """Build multi-story carved stone magic tower with arched open galleries & flaring eaves.

    Each story alternates:
    - Carved polygonal masonry drums / collars with arched window colonnades
    - Wide hollow interior so central beam & rising mana rings shine right through the arches
    - Flaring verdigris (lower) -> purple-gold (upper) mystical eaves between stories
    """
    for s_idx, st in enumerate(stories):
        y0 = st["y0"]
        y1 = st["y1"]
        r0 = st["r0"]
        r1 = st["r1"]
        cols = st["cols"]
        col_r = st["col_r"]
        eave_r = st["eave_r"]
        eave_h = st["eave_h"]
        eave_mat = st["eave_mat"]
        trim_mat = st["trim_mat"]
        wall_mat = st["wall_mat"]
        phase = 180.0 / cols

        # Lower carved stone cornice band (hollow ring so center is open)
        add_arcane_halo(
            b,
            f"t{tier}_story_cornice_{s_idx}",
            y0,
            r0 * 1.03,
            thickness_r=max(4.0, col_r * 1.35),
            height=max(5.5, col_r * 1.7),
            sides=max(8, cols * 2),
            mat="moon_marble" if s_idx % 2 == 0 else "night_stone",
            accent_mat=trim_mat,
        )

        # Arched stone gallery columns + pointed gothic arches between adjacent columns
        for c_idx in range(cols):
            ang0 = math.radians(phase + c_idx * 360.0 / cols)
            ang1 = math.radians(phase + ((c_idx + 1) % cols) * 360.0 / cols)
            s0, c0 = math.sin(ang0), math.cos(ang0)
            s1, c1 = math.sin(ang1), math.cos(ang1)

            # Curved tapering stone pilaster (slight graceful inward curve)
            p_bot = (r0 * s0, y0, r0 * c0)
            p_top = (r1 * s0, y1, r1 * c0)
            r_mid = (r0 + r1) * 0.48
            p_mid = (r_mid * s0, (y0 + y1) * 0.5, r_mid * c0)
            b.bezier_tube_mesh(
                f"t{tier}_st{s_idx}_pilaster_{c_idx}",
                p_bot,
                p_mid,
                p_top,
                radius_start=col_r * 1.15,
                radius_mid=col_r * 0.96,
                radius_end=col_r * 0.92,
                segments=4,
                sides=6,
                mat=wall_mat,
                accent_mat="moon_marble" if s_idx % 2 == 0 else "antique_gold",
                jitter_amp=0.0,
                cap_ends=True,
            )

            # Pointed gothic arch lintel spanning between column c_idx and c_idx+1 near top of story
            y_arch_start = y0 + (y1 - y0) * 0.66
            y_arch_apex = y1 - 2.0
            r_arch = r0 * 0.34 + r1 * 0.66
            ang_mid = math.radians(phase + (c_idx + 0.5) * 360.0 / cols)
            sm, cm = math.sin(ang_mid), math.cos(ang_mid)
            apex = (r_arch * 1.02 * sm, y_arch_apex, r_arch * 1.02 * cm)

            # Left half-arch & right half-arch meeting at pointed gothic apex
            q_left = (r_arch * s0, y_arch_start, r_arch * c0)
            q_right = (r_arch * s1, y_arch_start, r_arch * c1)
            ctrl_l = ((q_left[0] + apex[0]) * 0.5, y_arch_apex - 1.5, (q_left[2] + apex[2]) * 0.5)
            ctrl_r = ((q_right[0] + apex[0]) * 0.5, y_arch_apex - 1.5, (q_right[2] + apex[2]) * 0.5)
            b.bezier_tube_mesh(
                f"t{tier}_st{s_idx}_archL_{c_idx}",
                q_left,
                ctrl_l,
                apex,
                radius_start=col_r * 0.58,
                radius_mid=col_r * 0.54,
                radius_end=col_r * 0.46,
                segments=4,
                sides=5,
                mat="moon_marble" if s_idx % 2 == 1 else "carved_indigo",
                jitter_amp=0.0,
                cap_ends=True,
            )
            b.bezier_tube_mesh(
                f"t{tier}_st{s_idx}_archR_{c_idx}",
                q_right,
                ctrl_r,
                apex,
                radius_start=col_r * 0.58,
                radius_mid=col_r * 0.54,
                radius_end=col_r * 0.46,
                segments=4,
                sides=5,
                mat="moon_marble" if s_idx % 2 == 1 else "carved_indigo",
                jitter_amp=0.0,
                cap_ends=True,
            )

            # Hanging arcane star-tapestry banner on alternating bays (pure fantasy tower charm!)
            if st.get("tapestries", False) and c_idx % 2 == 0 and not (s_idx == 0 and abs(sm) < 0.25 and cm > 0.8):
                b.cube(
                    f"t{tier}_st{s_idx}_banner_{c_idx}",
                    (r_arch * 1.06 * sm, y0 + (y1 - y0) * 0.44, r_arch * 1.06 * cm),
                    (max(5.5, col_r * 1.65), (y1 - y0) * 0.46, 1.4),
                    "star_tapestry",
                    rotation=(0.0, math.degrees(ang_mid), 0.0),
                )

        # Sweeping fantasy roof eave crowning the top of each story
        add_magic_eave_collar(
            b,
            f"t{tier}_eave_{s_idx}",
            y_base=y1 - eave_h * 0.25,
            inner_r=r1 * 0.92,
            outer_r=eave_r,
            height=eave_h,
            sides=max(8, cols * 2),
            roof_mat=eave_mat,
            trim_mat=trim_mat,
            under_mat="night_stone",
            upturn_corners=True,
        )


def add_crescent_resonance_horns(
    b: ModelBuilder,
    tier: int,
    y_base: float,
    mount_r: float,
    count: int,
    arm_out: float,
    horn_h: float,
    bar_r: float,
    phase_deg: float = 0.0,
    mat: str = "antique_gold",
    crystal_mat: str = "amethyst_glow",
):
    """Curved crescent-moon resonance horns radiating from tower stories (replaces boxy forks)."""
    for i in range(count):
        ang_deg = phase_deg + i * 360.0 / count
        a = math.radians(ang_deg)
        s, c = math.sin(a), math.cos(a)
        # Graceful sweeping S-curve gold horn cradling a suspended amethyst prism
        p0 = (mount_r * s, y_base, mount_r * c)
        p1 = ((mount_r + arm_out * 1.15) * s, y_base + horn_h * 0.22, (mount_r + arm_out * 1.15) * c)
        p2 = ((mount_r + arm_out * 0.72) * s, y_base + horn_h, (mount_r + arm_out * 0.72) * c)
        b.bezier_tube_mesh(
            f"t{tier}_horn_{int(y_base)}_{i}",
            p0,
            p1,
            p2,
            radius_start=bar_r * 1.15,
            radius_mid=bar_r * 0.85,
            radius_end=bar_r * 0.36,
            segments=7,
            sides=6,
            mat=mat,
            accent_mat="star_silver",
            jitter_amp=0.0,
            cap_ends=True,
        )
        # Lower counter-curve tail for classic crescent silhouette
        p_tail = ((mount_r + arm_out * 0.65) * s, y_base - horn_h * 0.24, (mount_r + arm_out * 0.65) * c)
        b.bezier_tube_mesh(
            f"t{tier}_horn_tail_{int(y_base)}_{i}",
            p0,
            ((mount_r + arm_out * 0.8) * s, y_base - horn_h * 0.06, (mount_r + arm_out * 0.8) * c),
            p_tail,
            radius_start=bar_r * 0.82,
            radius_mid=bar_r * 0.58,
            radius_end=bar_r * 0.26,
            segments=4,
            sides=5,
            mat=mat,
            jitter_amp=0.0,
            cap_ends=True,
        )
        # Suspended resonant amethyst gem cradled in the crescent curve
        b.crystal_mesh(
            f"t{tier}_horn_gem_{int(y_base)}_{i}",
            ((mount_r + arm_out * 0.78) * s, y_base + horn_h * 0.48, (mount_r + arm_out * 0.78) * c),
            radius=bar_r * 1.25,
            half_h=horn_h * 0.26,
            mat=crystal_mat,
            sides=6,
        )


def add_arcane_lotus_crown(
    b: ModelBuilder,
    tier: int,
    y_base: float,
    y_top: float,
    base_r: float,
    rib_count: int,
    rib_r: float,
):
    """Open-blooming gothic-lotus arcane spire crown — curving amethyst & gold petals."""
    crown_h = y_top - y_base
    # Ornate gilded crown ring
    add_arcane_halo(
        b,
        f"t{tier}_crown_base_ring",
        y_base,
        base_r * 1.15,
        thickness_r=max(3.6, rib_r * 1.25),
        height=max(5.0, rib_r * 1.65),
        sides=max(8, rib_count * 2),
        mat="antique_gold",
        accent_mat="moon_marble",
        gem_mat="arcane_violet",
        gem_every=2,
    )

    # Tall S-curved blooming lotus ribs ringing the wide open zenith beam aperture
    for i in range(rib_count):
        ang = math.radians(i * 360.0 / rib_count)
        s, c = math.sin(ang), math.cos(ang)
        r_swell = base_r * 1.42
        r_tip = base_r * 0.88  # blooms gracefully upward & slightly out at tip, wide open sky channel
        p0 = (base_r * s, y_base, base_r * c)
        p1 = (r_swell * s, y_base + crown_h * 0.44, r_swell * c)
        p2 = (r_tip * s, y_top - 6.0, r_tip * c)
        b.bezier_tube_mesh(
            f"t{tier}_crown_rib_{i}",
            p0,
            p1,
            p2,
            radius_start=rib_r * 1.15,
            radius_mid=rib_r * 0.86,
            radius_end=max(1.4, rib_r * 0.36),
            segments=7,
            sides=6,
            mat="antique_gold" if i % 2 == 0 else "amethyst_deep",
            accent_mat="amethyst_glow",
            jitter_amp=0.0,
            cap_ends=True,
        )
        # Starlight crystal tip finial
        b.crystal_mesh(
            f"t{tier}_crown_finial_{i}",
            (r_tip * s, y_top - 2.0, r_tip * c),
            radius=max(2.0, rib_r * 0.62),
            half_h=max(5.0, crown_h * 0.085),
            mat="arcane_violet" if i % 2 == 0 else "starlight_core",
            sides=4,
        )


# ---------------------------------------------------------------------------
# Magical Animation Tracks (Seamless `idle` + Seamless `active`)
# ---------------------------------------------------------------------------
def make_halo_tracks(
    ns: str,
    tag: str,
    idle_len: float,
    active_len: float,
    sign: float,
    idle_turns: int = 1,
    active_turns: int = 2,
    wobble_deg: float = 5.0,
) -> tuple[list[dict], list[dict]]:
    idle_kfs = [
        kf(ns, "rotation", 0.0, 0.0, 0.0, 0.0, f"{tag}/i_r0", "linear"),
        kf(ns, "rotation", idle_len, 0.0, 360.0 * idle_turns * sign, 0.0, f"{tag}/i_r1", "linear"),
    ]
    w = wobble_deg
    active_kfs = [
        kf(ns, "rotation", 0.0, w, 0.0, 0.0, f"{tag}/a_r0", "linear"),
        kf(ns, "rotation", active_len * 0.25, 0.0, 90.0 * active_turns * sign, w, f"{tag}/a_r1", "linear"),
        kf(ns, "rotation", active_len * 0.50, -w, 180.0 * active_turns * sign, 0.0, f"{tag}/a_r2", "linear"),
        kf(ns, "rotation", active_len * 0.75, 0.0, 270.0 * active_turns * sign, -w, f"{tag}/a_r3", "linear"),
        kf(ns, "rotation", active_len, w, 360.0 * active_turns * sign, 0.0, f"{tag}/a_r4", "linear"),
    ]
    return idle_kfs, active_kfs


def make_orbit_shard_tracks(
    ns: str,
    tag: str,
    idle_len: float,
    active_len: float,
    sign: float,
    idle_bob: float = 3.0,
    active_lift: float = 12.0,
) -> tuple[list[dict], list[dict]]:
    """Floating runestones/crystals orbiting the tower: calm hover in idle, elevated swirl in active."""
    idle_kfs = [
        kf(ns, "position", 0.0, 0.0, 0.0, 0.0, f"{tag}/i_p0", "catmullrom"),
        kf(ns, "position", idle_len * 0.5, 0.0, idle_bob, 0.0, f"{tag}/i_p1", "catmullrom"),
        kf(ns, "position", idle_len, 0.0, 0.0, 0.0, f"{tag}/i_p2", "catmullrom"),
        kf(ns, "rotation", 0.0, 0.0, 0.0, 0.0, f"{tag}/i_r0", "linear"),
        kf(ns, "rotation", idle_len, 0.0, 360.0 * sign, 0.0, f"{tag}/i_r1", "linear"),
    ]
    active_kfs = [
        kf(ns, "position", 0.0, 0.0, active_lift * 0.6, 0.0, f"{tag}/a_p0", "catmullrom"),
        kf(ns, "position", active_len * 0.5, 0.0, active_lift, 0.0, f"{tag}/a_p1", "catmullrom"),
        kf(ns, "position", active_len, 0.0, active_lift * 0.6, 0.0, f"{tag}/a_p2", "catmullrom"),
        kf(ns, "rotation", 0.0, 0.0, 0.0, 0.0, f"{tag}/a_r0", "linear"),
        kf(ns, "rotation", active_len, 0.0, 720.0 * sign, 0.0, f"{tag}/a_r1", "linear"),
    ]
    return idle_kfs, active_kfs


def make_mana_wave_tracks(
    ns: str,
    tag: str,
    idle_len: float,
    active_len: float,
    rise_units: float,
    phase_frac: float,
) -> tuple[list[dict], list[dict]]:
    """Ascending mana spell-rings through the hollow arched galleries during `active`."""
    idle_kfs = [
        kf(ns, "position", 0.0, 0.0, 0.0, 0.0, f"{tag}/i_p0", "catmullrom"),
        kf(ns, "position", idle_len * 0.5, 0.0, 1.8, 0.0, f"{tag}/i_p1", "catmullrom"),
        kf(ns, "position", idle_len, 0.0, 0.0, 0.0, f"{tag}/i_p2", "catmullrom"),
    ]
    steps = 8
    active_kfs = []
    for k in range(steps + 1):
        t = active_len * (k / steps)
        u = ((k / steps) - phase_frac) % 1.0
        lift = rise_units * (0.5 - 0.5 * math.cos(u * math.tau))
        sc = 1.0 + 0.20 * math.sin(u * math.pi)
        active_kfs.append(kf(ns, "position", t, 0.0, lift, 0.0, f"{tag}/a_p{k}", "linear"))
        active_kfs.append(kf(ns, "scale", t, sc, 1.0 + 0.24 * math.sin(u * math.pi), sc, f"{tag}/a_s{k}", "linear"))
    active_kfs.append(kf(ns, "rotation", 0.0, 0.0, 0.0, 0.0, f"{tag}/a_r0", "linear"))
    active_kfs.append(kf(ns, "rotation", active_len, 0.0, 360.0, 0.0, f"{tag}/a_r1", "linear"))
    return idle_kfs, active_kfs


def make_lotus_petal_tracks(
    ns: str,
    tag: str,
    idle_len: float,
    active_len: float,
    ang_deg: float,
    bloom_deg: float = 28.0,
) -> tuple[list[dict], list[dict]]:
    """Arcane lotus petals around upper spire: folded bud in idle, wide bloom in active."""
    a = math.radians(ang_deg)
    rx_open = bloom_deg * math.cos(a)
    rz_open = -bloom_deg * math.sin(a)
    rx_idle = 2.5 * math.cos(a)
    rz_idle = -2.5 * math.sin(a)
    idle_kfs = [
        kf(ns, "rotation", 0.0, 0.0, 0.0, 0.0, f"{tag}/i_r0", "catmullrom"),
        kf(ns, "rotation", idle_len * 0.5, rx_idle, 0.0, rz_idle, f"{tag}/i_r1", "catmullrom"),
        kf(ns, "rotation", idle_len, 0.0, 0.0, 0.0, f"{tag}/i_r2", "catmullrom"),
    ]
    active_kfs = [
        kf(ns, "rotation", 0.0, rx_open * 0.78, 0.0, rz_open * 0.78, f"{tag}/a_r0", "catmullrom"),
        kf(ns, "rotation", active_len * 0.5, rx_open * 1.18, 0.0, rz_open * 1.18, f"{tag}/a_r1", "catmullrom"),
        kf(ns, "rotation", active_len, rx_open * 0.78, 0.0, rz_open * 0.78, f"{tag}/a_r2", "catmullrom"),
    ]
    return idle_kfs, active_kfs


def make_zenith_crystal_tracks(
    ns: str,
    tag: str,
    idle_len: float,
    active_len: float,
    idle_bob: float = 2.8,
    active_bob: float = 8.0,
) -> tuple[list[dict], list[dict]]:
    idle_kfs = [
        kf(ns, "position", 0.0, 0.0, 0.0, 0.0, f"{tag}/i_p0", "catmullrom"),
        kf(ns, "position", idle_len * 0.5, 0.0, idle_bob, 0.0, f"{tag}/i_p1", "catmullrom"),
        kf(ns, "position", idle_len, 0.0, 0.0, 0.0, f"{tag}/i_p2", "catmullrom"),
        kf(ns, "rotation", 0.0, 0.0, 0.0, 0.0, f"{tag}/i_r0", "linear"),
        kf(ns, "rotation", idle_len, 0.0, 360.0, 0.0, f"{tag}/i_r1", "linear"),
    ]
    active_kfs = [
        kf(ns, "position", 0.0, 0.0, 3.0, 0.0, f"{tag}/a_p0", "catmullrom"),
        kf(ns, "position", active_len * 0.25, 0.0, 3.0 + active_bob, 0.0, f"{tag}/a_p1", "catmullrom"),
        kf(ns, "position", active_len * 0.50, 0.0, 3.0, 0.0, f"{tag}/a_p2", "catmullrom"),
        kf(ns, "position", active_len * 0.75, 0.0, 3.0 + active_bob, 0.0, f"{tag}/a_p3", "catmullrom"),
        kf(ns, "position", active_len, 0.0, 3.0, 0.0, f"{tag}/a_p4", "catmullrom"),
        kf(ns, "rotation", 0.0, 0.0, 0.0, 0.0, f"{tag}/a_r0", "linear"),
        kf(ns, "rotation", active_len, 0.0, 720.0, 0.0, f"{tag}/a_r1", "linear"),
        kf(ns, "scale", 0.0, 1.06, 1.06, 1.06, f"{tag}/a_s0", "catmullrom"),
        kf(ns, "scale", active_len * 0.5, 1.24, 1.30, 1.24, f"{tag}/a_s1", "catmullrom"),
        kf(ns, "scale", active_len, 1.06, 1.06, 1.06, f"{tag}/a_s2", "catmullrom"),
    ]
    return idle_kfs, active_kfs


# ---------------------------------------------------------------------------
# Tier Specifications (T2 ~18b, T3 ~30b, T4 ~45b, T5 ~60b)
# ---------------------------------------------------------------------------
TIER_CONFIGS = {
    2: {
        "short_title": "T2 Arcane Resonance Spire (~18b | 0 slots)",
        "lineup_title": "T2 Arcane Spire (18b)",
        "idle_len": 8.0,
        "active_len": 4.0,
        "base_sides": 8,
        "base_r": 48.0,
        "plinth_h": 28.0,
        "plinth_steps": 2,
        "ramp_w": 22.0,
        "ramp_len": 24.0,
        "monoliths": (6, 40.0, 22.0, 44.0, 5.2, 30.0),
        "arches": [],
        "stories": [
            {"y0": 26.0, "y1": 112.0, "r0": 32.0, "r1": 25.0, "cols": 6, "col_r": 4.4, "eave_r": 42.0, "eave_h": 18.0,
             "eave_mat": "verdigris_eave", "trim_mat": "jade_intake", "wall_mat": "night_stone", "tapestries": False},
            {"y0": 112.0, "y1": 200.0, "r0": 24.0, "r1": 18.0, "cols": 6, "col_r": 3.6, "eave_r": 32.0, "eave_h": 16.0,
             "eave_mat": "arcane_slate", "trim_mat": "antique_gold", "wall_mat": "carved_indigo", "tapestries": True},
        ],
        "horns": [
            (130.0, 24.0, 4, 45.0, 18.0, 38.0, 2.8, "antique_gold", "amethyst_glow"),
        ],
        "halos": [
            (126.0, 44.0, 3.2, 4.4, 12, "antique_gold", "jade_intake", "intake_mana", 4, 8.0, 0.0, 1.0, 1, 2, 5.0),
            (194.0, 34.0, 3.0, 4.0, 12, "antique_gold", "amethyst_deep", "arcane_violet", 3, -14.0, 8.0, -1.0, 1, 3, 8.0),
        ],
        "orbit_shards": [
            (156.0, 36.0, 4, 3.2, 8.5, "amethyst_glow", 1.0),
        ],
        "mana_waves": [
            (76.0, 14.0, 26.0),
            (154.0, 11.0, 26.0),
        ],
        "lotus_petals": (196.0, 20.0, 6, 30.0, 8.5, 26.0),
        "crown": (200.0, 286.0, 17.5, 6, 3.2),
        "zenith_y": 246.0,
        "zenith_r": (8.5, 18.0),
        "crown_halos": [(264.0, 16.0, 2.4, 3.2, 1.0)],
    },
    3: {
        "short_title": "T3 Starlit Sanctum Spire (~30b | 0 slots)",
        "lineup_title": "T3 Starlit Spire (30b)",
        "idle_len": 10.0,
        "active_len": 4.0,
        "base_sides": 12,
        "base_r": 68.0,
        "plinth_h": 40.0,
        "plinth_steps": 2,
        "ramp_w": 26.0,
        "ramp_len": 32.0,
        "monoliths": (8, 56.0, 32.0, 60.0, 6.4, 22.5),
        "arches": [
            (4, 60.0, 34.0, 38.0, 160.0, 20.0, 5.6, 3.6, 45.0, "carved_indigo", "jade_intake"),
        ],
        "stories": [
            {"y0": 38.0, "y1": 144.0, "r0": 44.0, "r1": 36.0, "cols": 6, "col_r": 5.4, "eave_r": 58.0, "eave_h": 24.0,
             "eave_mat": "verdigris_eave", "trim_mat": "jade_intake", "wall_mat": "night_stone", "tapestries": False},
            {"y0": 144.0, "y1": 250.0, "r0": 35.0, "r1": 27.0, "cols": 6, "col_r": 4.6, "eave_r": 46.0, "eave_h": 20.0,
             "eave_mat": "arcane_slate", "trim_mat": "antique_gold", "wall_mat": "carved_indigo", "tapestries": True},
            {"y0": 250.0, "y1": 350.0, "r0": 26.0, "r1": 20.0, "cols": 6, "col_r": 3.8, "eave_r": 36.0, "eave_h": 18.0,
             "eave_mat": "amethyst_deep", "trim_mat": "antique_gold", "wall_mat": "arcane_slate", "tapestries": True},
        ],
        "horns": [
            (176.0, 33.0, 4, 0.0, 22.0, 52.0, 3.4, "antique_gold", "amethyst_glow"),
            (278.0, 24.0, 4, 45.0, 18.0, 44.0, 3.0, "star_silver", "arcane_violet"),
        ],
        "halos": [
            (152.0, 62.0, 4.0, 5.2, 16, "jade_intake", "antique_gold", "intake_mana", 4, 6.0, 0.0, 1.0, 1, 2, 5.0),
            (248.0, 50.0, 3.8, 5.0, 16, "antique_gold", "star_silver", "amethyst_glow", 4, -14.0, 8.0, -1.0, 1, 3, 7.0),
            (336.0, 40.0, 3.4, 4.6, 12, "antique_gold", "amethyst_deep", "arcane_violet", 3, 14.0, -10.0, 1.0, 1, 3, 10.0),
        ],
        "orbit_shards": [
            (204.0, 48.0, 6, 3.8, 10.5, "amethyst_deep", 1.0),
            (304.0, 36.0, 4, 3.4, 9.5, "arcane_violet", -1.0),
        ],
        "mana_waves": [
            (94.0, 19.0, 34.0),
            (196.0, 16.0, 36.0),
            (296.0, 13.0, 34.0),
        ],
        "lotus_petals": (342.0, 24.0, 6, 44.0, 11.0, 28.0),
        "crown": (350.0, 476.0, 21.0, 6, 4.0),
        "zenith_y": 414.0,
        "zenith_r": (10.5, 24.0),
        "crown_halos": [(442.0, 20.0, 2.8, 3.8, -1.0)],
    },
    4: {
        "short_title": "T4 Celestial Arcane Tower (~45b | 0 slots)",
        "lineup_title": "T4 Celestial Tower (45b)",
        "idle_len": 12.0,
        "active_len": 4.0,
        "base_sides": 12,
        "base_r": 92.0,
        "plinth_h": 54.0,
        "plinth_steps": 3,
        "ramp_w": 32.0,
        "ramp_len": 40.0,
        "monoliths": (8, 78.0, 42.0, 82.0, 7.6, 22.5),
        "arches": [
            (4, 84.0, 46.0, 50.0, 244.0, 28.0, 7.2, 4.4, 45.0, "carved_indigo", "antique_gold"),
            (4, 70.0, 48.0, 42.0, 158.0, 18.0, 5.6, 3.6, 0.0, "night_stone", "jade_intake"),
        ],
        "stories": [
            {"y0": 50.0, "y1": 178.0, "r0": 60.0, "r1": 49.0, "cols": 8, "col_r": 6.4, "eave_r": 76.0, "eave_h": 30.0,
             "eave_mat": "verdigris_eave", "trim_mat": "jade_intake", "wall_mat": "night_stone", "tapestries": False},
            {"y0": 178.0, "y1": 308.0, "r0": 48.0, "r1": 38.0, "cols": 8, "col_r": 5.4, "eave_r": 62.0, "eave_h": 26.0,
             "eave_mat": "arcane_slate", "trim_mat": "antique_gold", "wall_mat": "carved_indigo", "tapestries": True},
            {"y0": 308.0, "y1": 434.0, "r0": 37.0, "r1": 29.0, "cols": 6, "col_r": 4.8, "eave_r": 48.0, "eave_h": 22.0,
             "eave_mat": "arcane_slate", "trim_mat": "star_silver", "wall_mat": "carved_indigo", "tapestries": True},
            {"y0": 434.0, "y1": 550.0, "r0": 28.0, "r1": 22.0, "cols": 6, "col_r": 4.2, "eave_r": 38.0, "eave_h": 20.0,
             "eave_mat": "amethyst_deep", "trim_mat": "antique_gold", "wall_mat": "arcane_slate", "tapestries": True},
        ],
        "horns": [
            (226.0, 44.0, 4, 0.0, 26.0, 64.0, 4.2, "antique_gold", "amethyst_glow"),
            (366.0, 34.0, 6, 30.0, 22.0, 56.0, 3.6, "star_silver", "arcane_violet"),
        ],
        "halos": [
            (194.0, 82.0, 4.8, 6.4, 16, "jade_intake", "antique_gold", "intake_mana", 4, 6.0, 0.0, 1.0, 1, 2, 5.0),
            (318.0, 68.0, 4.4, 5.8, 16, "antique_gold", "star_silver", "amethyst_glow", 4, -15.0, 8.0, -1.0, 1, 2, 7.0),
            (436.0, 56.0, 4.0, 5.4, 16, "antique_gold", "amethyst_deep", "arcane_violet", 4, 16.0, -12.0, 1.0, 1, 3, 9.0),
            (532.0, 44.0, 3.6, 5.0, 12, "amethyst_glow", "antique_gold", "starlight_core", 3, -18.0, 10.0, -1.0, 1, 3, 12.0),
        ],
        "orbit_shards": [
            (256.0, 62.0, 6, 4.6, 13.0, "amethyst_deep", 1.0),
            (388.0, 50.0, 6, 4.2, 12.0, "amethyst_glow", -1.0),
            (494.0, 38.0, 6, 3.6, 10.5, "arcane_violet", 1.0),
        ],
        "mana_waves": [
            (126.0, 26.0, 40.0),
            (254.0, 21.0, 42.0),
            (382.0, 18.0, 40.0),
            (494.0, 14.0, 38.0),
        ],
        "lotus_petals": (538.0, 28.0, 8, 56.0, 12.5, 28.0),
        "crown": (550.0, 718.0, 24.0, 6, 4.6),
        "zenith_y": 632.0,
        "zenith_r": (12.5, 30.0),
        "crown_halos": [
            (614.0, 30.0, 3.2, 4.4, 1.0),
            (674.0, 22.0, 2.8, 3.8, -1.0),
        ],
    },
    5: {
        "short_title": "T5 Grand Wanxiang Arcane Spire (~60b | 0 slots)",
        "lineup_title": "T5 Grand Spire (60b)",
        "idle_len": 14.0,
        "active_len": 4.0,
        "base_sides": 16,
        "base_r": 120.0,
        "plinth_h": 68.0,
        "plinth_steps": 4,
        "ramp_w": 38.0,
        "ramp_len": 48.0,
        "monoliths": (12, 102.0, 52.0, 104.0, 9.0, 15.0),
        "arches": [
            (8, 108.0, 56.0, 64.0, 326.0, 36.0, 8.6, 5.2, 22.5, "carved_indigo", "antique_gold"),
            (4, 92.0, 60.0, 54.0, 214.0, 22.0, 6.6, 4.2, 45.0, "night_stone", "jade_intake"),
        ],
        "stories": [
            {"y0": 64.0, "y1": 208.0, "r0": 78.0, "r1": 64.0, "cols": 8, "col_r": 7.6, "eave_r": 98.0, "eave_h": 36.0,
             "eave_mat": "verdigris_eave", "trim_mat": "jade_intake", "wall_mat": "night_stone", "tapestries": False},
            {"y0": 208.0, "y1": 350.0, "r0": 62.0, "r1": 51.0, "cols": 8, "col_r": 6.6, "eave_r": 80.0, "eave_h": 32.0,
             "eave_mat": "verdigris_eave", "trim_mat": "antique_gold", "wall_mat": "carved_indigo", "tapestries": True},
            {"y0": 350.0, "y1": 490.0, "r0": 49.0, "r1": 40.0, "cols": 8, "col_r": 5.8, "eave_r": 64.0, "eave_h": 28.0,
             "eave_mat": "arcane_slate", "trim_mat": "antique_gold", "wall_mat": "carved_indigo", "tapestries": True},
            {"y0": 490.0, "y1": 624.0, "r0": 38.0, "r1": 31.0, "cols": 6, "col_r": 5.2, "eave_r": 50.0, "eave_h": 24.0,
             "eave_mat": "arcane_slate", "trim_mat": "star_silver", "wall_mat": "arcane_slate", "tapestries": True},
            {"y0": 624.0, "y1": 748.0, "r0": 30.0, "r1": 24.0, "cols": 6, "col_r": 4.6, "eave_r": 42.0, "eave_h": 22.0,
             "eave_mat": "amethyst_deep", "trim_mat": "antique_gold", "wall_mat": "arcane_slate", "tapestries": True},
        ],
        "horns": [
            (274.0, 58.0, 4, 0.0, 32.0, 82.0, 5.0, "antique_gold", "amethyst_glow"),
            (422.0, 46.0, 6, 30.0, 28.0, 74.0, 4.4, "antique_gold", "arcane_violet"),
            (562.0, 36.0, 6, 0.0, 24.0, 64.0, 4.0, "star_silver", "starlight_core"),
        ],
        "halos": [
            (224.0, 108.0, 5.8, 7.6, 20, "jade_intake", "antique_gold", "intake_mana", 4, 6.0, 0.0, 1.0, 1, 2, 4.5),
            (360.0, 92.0, 5.2, 7.0, 20, "antique_gold", "star_silver", "amethyst_deep", 5, -16.0, 0.0, -1.0, 1, 2, 7.0),
            (496.0, 76.0, 4.8, 6.4, 16, "antique_gold", "amethyst_glow", "arcane_violet", 4, 18.0, 12.0, 1.0, 1, 3, 9.0),
            (624.0, 62.0, 4.4, 5.8, 16, "star_silver", "amethyst_deep", "arcane_violet", 4, -20.0, -12.0, -1.0, 1, 3, 11.0),
            (726.0, 48.0, 4.0, 5.4, 16, "amethyst_glow", "antique_gold", "starlight_core", 4, 14.0, -14.0, 1.0, 1, 4, 13.0),
        ],
        "orbit_shards": [
            (296.0, 82.0, 8, 5.2, 15.0, "jade_intake", 1.0),
            (442.0, 66.0, 8, 4.8, 14.0, "amethyst_deep", -1.0),
            (580.0, 52.0, 6, 4.4, 13.0, "amethyst_glow", 1.0),
            (694.0, 40.0, 6, 3.8, 11.5, "arcane_violet", -1.0),
        ],
        "mana_waves": [
            (156.0, 32.0, 48.0),
            (296.0, 27.0, 48.0),
            (436.0, 23.0, 48.0),
            (572.0, 19.0, 46.0),
            (696.0, 15.0, 44.0),
        ],
        "lotus_petals": (734.0, 32.0, 8, 72.0, 15.0, 30.0),
        "crown": (748.0, 944.0, 28.0, 6, 5.4),
        "zenith_y": 846.0,
        "zenith_r": (16.0, 38.0),
        "crown_halos": [
            (818.0, 38.0, 3.8, 5.2, 1.0),
            (894.0, 27.0, 3.2, 4.4, -1.0),
        ],
    },
}


def build_tier(tier: int) -> tuple[ModelBuilder, list, list[dict]]:
    cfg = TIER_CONFIGS[tier]
    b = ModelBuilder(f"{PREFIX}_tier_{tier}", NS, UV_MAP)
    idle_tracks: dict[str, list[dict]] = {}
    active_tracks: dict[str, list[dict]] = {}
    idle_len = cfg["idle_len"]
    active_len = cfg["active_len"]

    # ---------------- 1. STATIC BODY ----------------
    b.push_group("static_body", origin=(0.0, 0.0, 0.0), color=0)

    # Stepped sanctuary foundation + stairs
    add_sanctum_foundation(
        b,
        tier,
        cfg["base_sides"],
        cfg["base_r"],
        cfg["plinth_h"],
        cfg["plinth_steps"],
        cfg["ramp_w"],
        cfg["ramp_len"],
    )

    # The block anchor stays at (0, 0, 0); the visible lectern sits on the plinth.
    add_arcane_lectern_core(b, tier, cfg["plinth_h"])

    # Ring of carved jade-verdigris intake runestone monoliths around lower sanctum
    mcnt, mr, my, mh, mrad, mph = cfg["monoliths"]
    add_intake_monolith_ring(b, tier, mcnt, mr, my, mh, mrad, mph)

    # Sweeping gothic flying arches
    for idx_a, arch in enumerate(cfg["arches"]):
        cnt, rf, yf, ra, ya, bulge, rb, rt, ph, m1, m2 = arch
        add_gothic_flying_arches(b, tier * 10 + idx_a, cnt, rf, yf, ra, ya, bulge, rb, rt, ph, m1, m2)

    # Multi-story arched masonry tower + flaring mystical eaves
    add_arcane_tower_stories(b, tier, cfg["stories"])

    # Radiating crescent resonance horns
    for h_idx, (hy, mr_h, hcnt, hph, aout, hh, br, hmat, cmat) in enumerate(cfg["horns"]):
        add_crescent_resonance_horns(b, tier, hy, mr_h, hcnt, aout, hh, br, hph, hmat, cmat)

    # Open-blooming lotus crown at tower summit
    cy0, cy1, cr, ccnt, crad = cfg["crown"]
    add_arcane_lotus_crown(b, tier, cy0, cy1, cr, ccnt, crad)

    b.pop_group()  # end static_body

    # ---------------- 2. ANIMATED BONES (all root-level) ----------------

    # 2a. A small celestial dial turns above the core lectern in both states.
    gname = add_core_astrolabe_dial(b, tier, cfg["plinth_h"])
    it, at = make_halo_tracks(
        NS, gname, idle_len, active_len,
        -1.0 if tier % 2 == 0 else 1.0,
        idle_turns=1, active_turns=3, wobble_deg=0.0,
    )
    idle_tracks[gname] = it
    active_tracks[gname] = at

    # 2b. Tilted floating arcane astrolabe / rune halos
    for r_idx, rspec in enumerate(cfg["halos"]):
        ry, rrad, rthk, rh, rsides, m1, m2, gm, ge, tx, tz, sgn, iturns, aturns, wob = rspec
        gname = f"t{tier}_rune_halo_{r_idx}"
        b.push_group(gname, origin=(0.0, ry, 0.0), color=2)
        add_arcane_halo(b, gname, ry, rrad, rthk, rh, rsides, m1, m2, gm, ge, tx, tz)
        b.pop_group()
        it, at = make_halo_tracks(NS, gname, idle_len, active_len, sgn, iturns, aturns, wob)
        idle_tracks[gname] = it
        active_tracks[gname] = at

    # 2c. Floating orbiting runestones & crystal shards around tower stories
    for o_idx, (oy, orad, ocnt, sr, shh, smat, osgn) in enumerate(cfg["orbit_shards"]):
        gname = f"t{tier}_orbit_shards_{o_idx}"
        b.push_group(gname, origin=(0.0, oy, 0.0), color=3)
        for k in range(ocnt):
            ang = math.radians(k * 360.0 / ocnt + o_idx * 25.0)
            y_off = math.sin(k * 1.7) * 8.0
            px = orad * math.sin(ang)
            pz = orad * math.cos(ang)
            b.crystal_mesh(
                f"{gname}_shard_{k}",
                (px, oy + y_off, pz),
                radius=sr,
                half_h=shh,
                mat=smat if k % 2 == 0 else "moon_marble",
                sides=5,
                rotation=(10.0 * (1 if k % 2 == 0 else -1), math.degrees(ang), 8.0),
            )
        b.pop_group()
        it, at = make_orbit_shard_tracks(NS, gname, idle_len, active_len, osgn, idle_bob=3.0 + o_idx * 0.6, active_lift=10.0 + tier * 2.0)
        idle_tracks[gname] = it
        active_tracks[gname] = at

    # 2d. Ascending mana wave spell-rings along hollow central beam axis
    n_waves = len(cfg["mana_waves"])
    for w_idx, (wy, wrad, wrise) in enumerate(cfg["mana_waves"]):
        gname = f"t{tier}_mana_wave_{w_idx}"
        b.push_group(gname, origin=(0.0, wy, 0.0), color=5)
        w_mat = "intake_mana" if w_idx == 0 else ("starlight_core" if w_idx == n_waves - 1 else "arcane_violet")
        add_arcane_halo(
            b,
            gname,
            wy,
            wrad,
            thickness_r=max(2.2, wrad * 0.14),
            height=max(2.6, wrad * 0.16),
            sides=8,
            mat=w_mat,
            accent_mat="starlight_core",
        )
        b.pop_group()
        it, at = make_mana_wave_tracks(NS, gname, idle_len, active_len, wrise, w_idx / max(1, n_waves))
        idle_tracks[gname] = it
        active_tracks[gname] = at

    # 2e. Blooming golden-amethyst arcane lotus petals around upper crown
    ly, lr, lcnt, llen, lw, lbloom = cfg["lotus_petals"]
    for l_idx in range(lcnt):
        ang_deg = (180.0 / lcnt) + l_idx * 360.0 / lcnt
        a = math.radians(ang_deg)
        hx = lr * math.sin(a)
        hz = lr * math.cos(a)
        gname = f"t{tier}_lotus_petal_{l_idx}"
        b.push_group(gname, origin=(hx, ly, hz), color=4)
        # Tapered faceted crystal-and-gold petal leaf (via double-pointed crystal + gold spine)
        b.crystal_mesh(
            f"{gname}_leaf",
            (hx + math.sin(a) * 3.5, ly + llen * 0.48, hz + math.cos(a) * 3.5),
            radius=lw * 0.56,
            half_h=llen * 0.52,
            mat="amethyst_glow" if l_idx % 2 == 0 else "antique_gold",
            sides=4,
            rotation=(-14.0, ang_deg, 0.0),
        )
        b.crystal_mesh(
            f"{gname}_vein",
            (hx + math.sin(a) * 1.6, ly + llen * 0.50, hz + math.cos(a) * 1.6),
            radius=lw * 0.28,
            half_h=llen * 0.42,
            mat="arcane_violet",
            sides=4,
            rotation=(-14.0, ang_deg, 0.0),
        )
        b.pop_group()
        it, at = make_lotus_petal_tracks(NS, gname, idle_len, active_len, ang_deg, lbloom)
        idle_tracks[gname] = it
        active_tracks[gname] = at

    # 2f. Grand suspended zenith crystal at tower summit
    z_y = cfg["zenith_y"]
    z_r, z_hh = cfg["zenith_r"]
    g_cry = f"t{tier}_crown_crystal"
    b.push_group(g_cry, origin=(0.0, z_y, 0.0), color=6)
    b.crystal_mesh(f"{g_cry}_core", (0.0, z_y, 0.0), radius=z_r, half_h=z_hh, mat="amethyst_glow", sides=6)
    b.crystal_mesh(
        f"{g_cry}_aura",
        (0.0, z_y, 0.0),
        radius=z_r * 1.32,
        half_h=z_hh * 0.42,
        mat="arcane_violet",
        sides=4,
        rotation=(0.0, 45.0, 0.0),
    )
    b.crystal_mesh(f"{g_cry}_heart", (0.0, z_y, 0.0), radius=z_r * 0.52, half_h=z_hh * 1.15, mat="starlight_core", sides=4)
    b.pop_group()
    it, at = make_zenith_crystal_tracks(NS, g_cry, idle_len, active_len, idle_bob=2.6 + tier * 0.5, active_bob=5.5 + tier * 1.4)
    idle_tracks[g_cry] = it
    active_tracks[g_cry] = at

    # 2g. Zenith starlight halos
    for h_idx, (hy, hrad, hthk, hh, hsgn) in enumerate(cfg["crown_halos"]):
        gname = f"t{tier}_crown_halo_{h_idx}"
        b.push_group(gname, origin=(0.0, hy, 0.0), color=6)
        add_arcane_halo(
            b,
            gname,
            hy,
            hrad,
            thickness_r=hthk,
            height=hh,
            sides=12,
            mat="antique_gold" if h_idx == 0 else "arcane_violet",
            accent_mat="starlight_core",
            gem_mat="amethyst_glow",
            gem_every=3,
        )
        b.pop_group()
        it, at = make_halo_tracks(NS, gname, idle_len, active_len, hsgn, 1, 3, 6.0)
        idle_tracks[gname] = it
        active_tracks[gname] = at

    # Verify & normalize outward winding of every mesh element
    for elem in b.elements:
        if elem.get("type") == "mesh":
            norm_elem, _ = outward_mesh(elem)
            elem["faces"] = norm_elem["faces"]

    animations = [
        {"name": "idle", "length": idle_len, "tracks": idle_tracks},
        {"name": "active", "length": active_len, "tracks": active_tracks},
    ]
    return b, [], animations


# ---------------------------------------------------------------------------
# Animation Snapshot Evaluation (for Active-state preview rendering)
# ---------------------------------------------------------------------------
def sample_anim_doc_at(doc: dict, anim_name: str, time_s: float) -> dict:
    cloned = json.loads(json.dumps(doc))
    anim = next((a for a in cloned.get("animations", []) if a["name"] == anim_name), None)
    if anim is None:
        return cloned

    def eval_channel(kfs: list[dict], ch: str, default: tuple[float, float, float]):
        pts = sorted([k for k in kfs if k["channel"] == ch], key=lambda k: k["time"])
        if not pts:
            return default
        if time_s <= pts[0]["time"]:
            dp = pts[0]["data_points"][0]
            return (float(dp["x"]), float(dp["y"]), float(dp["z"]))
        for a, b in zip(pts, pts[1:]):
            if a["time"] <= time_s <= b["time"]:
                dt = max(1e-6, b["time"] - a["time"])
                u = (time_s - a["time"]) / dt
                da, db = a["data_points"][0], b["data_points"][0]
                return (
                    float(da["x"]) * (1 - u) + float(db["x"]) * u,
                    float(da["y"]) * (1 - u) + float(db["y"]) * u,
                    float(da["z"]) * (1 - u) + float(db["z"]) * u,
                )
        dp = pts[-1]["data_points"][0]
        return (float(dp["x"]), float(dp["y"]), float(dp["z"]))

    animators = anim.get("animators", {})
    elem_by_id = {e["uuid"]: e for e in cloned["elements"]}

    for node in cloned["outliner"]:
        if not isinstance(node, dict):
            continue
        tr = animators.get(node["uuid"])
        if not tr:
            continue
        kfs = tr.get("keyframes", [])
        pos = eval_channel(kfs, "position", (0.0, 0.0, 0.0))
        rot = eval_channel(kfs, "rotation", (0.0, 0.0, 0.0))
        node["rotation"] = [
            node["rotation"][0] + rot[0],
            node["rotation"][1] + rot[1],
            node["rotation"][2] + rot[2],
        ]
        if any(abs(v) > 1e-4 for v in pos):
            node["origin"] = [
                node["origin"][0] + pos[0],
                node["origin"][1] + pos[1],
                node["origin"][2] + pos[2],
            ]
            for cid in node.get("children", []):
                if isinstance(cid, str) and cid in elem_by_id:
                    e = elem_by_id[cid]
                    e["origin"] = [e["origin"][0] + pos[0], e["origin"][1] + pos[1], e["origin"][2] + pos[2]]
                    if e["type"] == "cube":
                        e["from"] = [e["from"][0] + pos[0], e["from"][1] + pos[1], e["from"][2] + pos[2]]
                        e["to"] = [e["to"][0] + pos[0], e["to"][1] + pos[1], e["to"][2] + pos[2]]
    return cloned


# ---------------------------------------------------------------------------
# Tall-Tower Preview Sheets, Layout Map & 4-Tier 1:1 Lineup
# ---------------------------------------------------------------------------
def render_tower_sheet(doc: dict, atlas: np.ndarray, stats: dict, tier: int, title: str, out_path: Path):
    faces_idle = extract_scene_faces(doc, hide_preview=False)
    doc_active = sample_anim_doc_at(doc, "active", 2.0)
    faces_active = extract_scene_faces(doc_active, hide_preview=False)

    lo = np.array(stats["bbox_min_units"])
    hi = np.array(stats["bbox_max_units"])
    mid = (lo + hi) * 0.5
    h_span = float(hi[1] - lo[1])
    w_span = float(max(hi[0] - lo[0], hi[2] - lo[2]))
    span_tall = max(h_span * 1.12, w_span * 1.45)

    pw, ph = 360, 520
    v_front = render_view(faces_idle, atlas, pw, ph, mid, span_tall, 0, 6, f"T{tier} | Front (+Z)", BG_RGB)
    v_side = render_view(faces_idle, atlas, pw, ph, mid, span_tall, 90, 6, f"T{tier} | Side (+X)", BG_RGB)
    v_iso_idle = render_view(faces_idle, atlas, pw, ph, mid, span_tall * 1.04, 34, 16, f"T{tier} | Idle Pose", BG_RGB)
    v_iso_active = render_view(faces_active, atlas, pw, ph, mid, span_tall * 1.04, 34, 16, f"T{tier} | Active Pose (t=2s)", BG_RGB)

    bw, bh = 360, 340
    v_top = render_view(faces_idle, atlas, bw, bh, mid, w_span * 1.35, 0, 82, f"T{tier} | Top (Open Beam Channel)", BG_RGB)
    base_mid = np.array([0.0, 26.0 + tier * 5.0, 8.0])
    v_base = render_view(faces_idle, atlas, bw, bh, base_mid, max(98.0, TIER_CONFIGS[tier]["base_r"] * 1.75), 22, 22, f"T{tier} | Sanctum Base & Lectern (+Z)", BG_RGB)

    info = Image.new("RGB", (bw * 2 + 4, bh), (20, 22, 34))
    d = ImageDraw.Draw(info)
    sx, sy, sz = stats["static_size_blocks"]
    cx, cy, cz = stats["clearance_blocks"]
    anim_bones = [n["name"] for n in doc["outliner"] if isinstance(n, dict) and n["name"] != "static_body"]
    bone_chunks = [", ".join(anim_bones[i : i + 4]) for i in range(0, len(anim_bones), 4)]
    lines = [
        f"{title}",
        "-" * 58,
        f"Business ID   : gensokyou:resonance_relay (Tier {tier})",
        f"Pedestals     : 0 (zero-buffer router, no core/battery slot)",
        f"Static Size   : {sx:.2f} x {sz:.2f} x {sy:.2f} blocks (W x D x H)",
        f"Clearance     : {cx} x {cz} x {cy} blocks",
        f"Quads / Faces : {stats['total_quads']} (static {stats['static_quads']} / anim {stats['dynamic_quads']})",
        f"Elements      : {stats['mesh_elements']} meshes, {stats['cube_elements']} cubes",
        f"Animations    : idle ({TIER_CONFIGS[tier]['idle_len']}s loop) + active ({TIER_CONFIGS[tier]['active_len']}s loop)",
        f"Anim Bones({len(anim_bones):2d}): {bone_chunks[0] if bone_chunks else 'none'}",
    ]
    for ch_line in bone_chunks[1:]:
        lines.append(f"                {ch_line}")
    lines.extend([
        "Direction Cue : Lower Jade/Verdigris Monoliths = Intake | Upper Lotus Crown = Emit",
        "Beam Channel  : Hollow arched gallery & open lotus zenith crown",
    ])
    y = 14
    step_y = 18 if len(lines) > 14 else 21
    for line in lines:
        if line:
            d.text((14, y), line, fill=(218, 232, 250), font_size=12 if len(lines) > 14 else 13)
            y += step_y

    total_w = pw * 4 + 12
    total_h = ph + bh + 4
    sheet = Image.new("RGB", (total_w, total_h), (40, 42, 60))
    sheet.paste(v_front, (0, 0))
    sheet.paste(v_side, (pw + 4, 0))
    sheet.paste(v_iso_idle, ((pw + 4) * 2, 0))
    sheet.paste(v_iso_active, ((pw + 4) * 3, 0))
    sheet.paste(v_top, (0, ph + 4))
    sheet.paste(v_base, (bw + 4, ph + 4))
    sheet.paste(info, ((bw + 4) * 2, ph + 4))
    sheet.save(out_path)


def render_4tier_layout_map(all_stats: dict, out_path: Path):
    cw, ch = 360, 380
    sheet = Image.new("RGB", (cw * 4 + 12, ch + 48), (18, 20, 32))
    draw_all = ImageDraw.Draw(sheet)
    draw_all.text(
        (16, 14),
        "Wanxiang Arcane Resonance Spire (gensokyou:resonance_relay) - T2..T5 Anchor & Beam Map (0 Pedestals)",
        fill=(220, 234, 252),
        font_size=16,
    )
    for idx, tier in enumerate((2, 3, 4, 5)):
        st = all_stats[f"tier_{tier}"]
        tile = Image.new("RGB", (cw, ch), (24, 26, 40))
        d = ImageDraw.Draw(tile)
        ox, oy = cw // 2, ch // 2 + 8
        lo_x, _, lo_z = st["bbox_min_units"]
        hi_x, _, hi_z = st["bbox_max_units"]
        max_ext = max(abs(lo_x), abs(hi_x), abs(lo_z), abs(hi_z), 56.0) * 1.25
        sc = (cw * 0.43) / max_ext

        step = 16.0 * sc
        if step >= 7:
            for g in range(-12, 13):
                gx = int(ox + g * step)
                gy = int(oy + g * step)
                if 0 <= gx < cw:
                    d.line([(gx, 34), (gx, ch)], fill=(38, 42, 60), width=1)
                if 34 <= gy < ch:
                    d.line([(0, gy), (cw, gy)], fill=(38, 42, 60), width=1)

        d.rectangle([ox + lo_x * sc, oy + lo_z * sc, ox + hi_x * sc, oy + hi_z * sc], outline=(148, 174, 228), width=2)
        in_r = TIER_CONFIGS[tier]["monoliths"][1] * sc
        d.ellipse([ox - in_r, oy - in_r, ox + in_r, oy + in_r], outline=(84, 218, 206), width=2)
        bm_r = max(10.0, TIER_CONFIGS[tier]["crown"][2] * 0.85 * sc)
        d.ellipse([ox - bm_r, oy - bm_r, ox + bm_r, oy + bm_r], outline=(212, 122, 252), width=2)
        d.ellipse([ox - 6, oy - 6, ox + 6, oy + 6], fill=(182, 118, 248), outline=(255, 246, 255), width=2)
        d.line([(ox, oy + 10), (ox, ch - 26)], fill=(104, 214, 232), width=2)
        d.text((ox - 54, ch - 22), "+Z Lectern / Front", fill=(142, 228, 244), font_size=12)

        sx, sy, sz = st["static_size_blocks"]
        d.text((12, 10), f"T{tier} | {sx:.1f}x{sz:.1f}x{sy:.1f}b | 0 slots", fill=(224, 236, 252), font_size=13)
        d.text((12, 28), "Jade=Intake Monoliths | Violet=Beam Axis", fill=(172, 188, 220), font_size=11)
        sheet.paste(tile, (idx * (cw + 4), 44))
    sheet.save(out_path)


def build_4tier_lineup(docs: dict[int, dict], atlas: np.ndarray, atlas_b64: str):
    offsets = {2: -350.0, 3: -165.0, 4: 75.0, 5: 380.0}
    all_faces = []
    lineup_builder = ModelBuilder(f"{PREFIX}_all_tiers_lineup", NS, {})

    for tier in (2, 3, 4, 5):
        doc = docs[tier]
        ox = offsets[tier]
        all_faces.extend(extract_scene_faces(doc, hide_preview=False, offset=(ox, 0.0, 0.0)))
        g = {
            "name": f"tier_{tier}",
            "origin": [ox, 0.0, 0.0],
            "rotation": [0.0, 0.0, 0.0],
            "color": tier,
            "uuid": f"lineup-tier-{tier}",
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
            new_id = f"l{tier}_{e['uuid']}"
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
                    ng["uuid"] = f"l{tier}_g_{n['uuid']}"
                    ng["origin"] = [round(ng["origin"][0] + ox, 4), ng["origin"][1], ng["origin"][2]]
                    ng["children"] = clone_nodes(n.get("children", []))
                    res.append(ng)
                else:
                    res.append(remap[n])
            return res

        g["children"] = clone_nodes(doc["outliner"])
        lineup_builder.outliner.append(g)

    lineup_doc = make_bbmodel_doc(lineup_builder, f"{PREFIX}_atlas.png", atlas_b64, [])
    (OUT / f"{PREFIX}_all_tiers_lineup.bbmodel").write_text(
        json.dumps(lineup_doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8"
    )

    pw, ph = 340, 440
    top_row = []
    for tier in (2, 3, 4, 5):
        f = extract_scene_faces(docs[tier], hide_preview=False)
        pts = np.vstack([p for p, _ in f])
        mid = (pts.min(axis=0) + pts.max(axis=0)) * 0.5
        span = float(max(pts.max(axis=0) - pts.min(axis=0)) * 1.12)
        top_row.append(render_view(f, atlas, pw, ph, mid, span, 28, 16, TIER_CONFIGS[tier]["lineup_title"], BG_RGB))

    pano_w = pw * 4 + 12
    pano_h = 680
    pano = render_view(
        all_faces,
        atlas,
        pano_w,
        pano_h,
        center=(25.0, 470.0, 0.0),
        span=1060.0,
        yaw_deg=14,
        pitch_deg=10,
        label="Wanxiang Arcane Resonance Spire - 1:1 Scale Lineup (T2: 18b | T3: 30b | T4: 45b | T5: 60b)",
        bg_rgb=BG_RGB,
    )
    canvas = Image.new("RGB", (pano_w, ph + pano_h + 4), (40, 42, 60))
    for i, img in enumerate(top_row):
        canvas.paste(img, (i * (pw + 4), 0))
    canvas.paste(pano, (0, ph + 4))
    canvas.save(OUT / "preview_all_tiers_lineup.png")


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    atlas_img = build_atlas()
    atlas_filename = f"{PREFIX}_atlas.png"
    atlas_img.save(OUT / atlas_filename)
    buf = io.BytesIO()
    atlas_img.save(buf, format="PNG")
    atlas_b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    atlas_np = np.array(atlas_img)

    docs: dict[int, dict] = {}
    all_stats: dict[str, dict] = {}

    for tier in (2, 3, 4, 5):
        b, slots, anims = build_tier(tier)
        doc = make_bbmodel_doc(b, atlas_filename, atlas_b64, anims)
        bb_path = OUT / f"{PREFIX}_tier_{tier}.bbmodel"
        bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

        st = compute_stats(doc, slots)
        doc_active = sample_anim_doc_at(doc, "active", 2.0)
        st_active = compute_stats(doc_active, slots)
        st["active_envelope_blocks"] = st_active["static_size_blocks"]
        st["animations"] = [a["name"] for a in doc["animations"]]
        all_stats[f"tier_{tier}"] = st

        render_tower_sheet(doc, atlas_np, st, tier, TIER_CONFIGS[tier]["short_title"], OUT / f"preview_tier_{tier}.png")
        docs[tier] = doc
        sx, sy, sz = st["static_size_blocks"]
        print(
            f"[{PREFIX}] T{tier}: {sx:.2f}x{sz:.2f}x{sy:.2f} blocks | clearance {st['clearance_blocks']} | "
            f"pedestals={st['pedestal_count']} | quads={st['total_quads']} "
            f"(static {st['static_quads']} / anim {st['dynamic_quads']}) | anims={st['animations']}"
        )

    render_4tier_layout_map(all_stats, OUT / "layout_map.png")
    build_4tier_lineup(docs, atlas_np, atlas_b64)
    (OUT / "stats.json").write_text(json.dumps(all_stats, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"[{PREFIX}] Done! All T2-T5 Arcane Spire assets generated in {OUT}")


if __name__ == "__main__":
    main()
