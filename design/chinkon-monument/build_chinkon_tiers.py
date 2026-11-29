"""Build Tiers 2..5 + true-scale 1..5 Lineup (.bbmodel, Bedrock/GeckoLib format)
for `chinkon_hanshou_circle` (镇魂返照之仪), strictly following `model-ritual-design`:
  - Zero coplanar z-fighting (every crossed polygon slab steps thickness by 0.08)
  - 4 walkable, unobstructed pedestal trays (`slot_0`..`slot_3`) on every tier
  - Toggleable `preview_item_*` residual codex placeholders for empty/full verification
  - Seamless `idle` animations on every tier
  - Renders Front / Side / Top / Player-Eye (Empty) / Player-Eye (Full) per tier
"""
import base64
import io
import json
import math
from pathlib import Path
from uuid import NAMESPACE_URL, uuid5

import numpy as np
from PIL import Image, ImageDraw

from build_chinkon import (
    TEX_SIZE,
    UV,
    build_chinkon_model,
    build_texture_atlas,
    collect_world_quads,
    rot_matrix_zyx,
)

OUT = Path(__file__).resolve().parent


def uid(key: str) -> str:
    return str(uuid5(NAMESPACE_URL, f"gensokyou:chinkon_tiers/{key}"))


# =============================================================================
# Reusable Builder (with optional X offset for true-scale lineup)
# =============================================================================

class TierBuilder:
    def __init__(self, name: str, x_offset: float = 0.0):
        self.name = name
        self.x_offset = x_offset
        self.elements = []
        self.outliner = []
        self.group_stack = []
        self._counter = 0

    def push_group(self, name: str, origin=(0.0, 0.0, 0.0), rotation=(0.0, 0.0, 0.0)):
        ox, oy, oz = origin
        g = {
            "name": name,
            "origin": [round(float(ox + self.x_offset), 4), round(float(oy), 4), round(float(oz), 4)],
            "rotation": [round(float(v), 4) for v in rotation],
            "uuid": uid(f"{self.name}/grp/{self._counter}/{name}"),
            "export": True,
            "visibility": True,
            "isOpen": False,
            "children": [],
        }
        self._counter += 1
        if self.group_stack:
            self.group_stack[-1]["children"].append(g)
        else:
            self.outliner.append(g)
        self.group_stack.append(g)
        return g

    def pop_group(self):
        return self.group_stack.pop()

    def cube(self, name: str, center, size, mat="stone_side", top_mat=None, rotation=(0.0, 0.0, 0.0), origin=None):
        cx, cy, cz = center
        cx += self.x_offset
        sx, sy, sz = size
        frm = [round(cx - sx / 2.0, 4), round(cy - sy / 2.0, 4), round(cz - sz / 2.0, 4)]
        to = [round(cx + sx / 2.0, 4), round(cy + sy / 2.0, 4), round(cz + sz / 2.0, 4)]
        if origin is not None:
            org = [round(float(origin[0] + self.x_offset), 4), round(float(origin[1]), 4), round(float(origin[2]), 4)]
        else:
            org = [round(float(cx), 4), round(float(cy), 4), round(float(cz), 4)]
        rot = [round(float(v), 4) for v in rotation]
        self._counter += 1
        u = uid(f"{self.name}/cube/{self._counter}/{name}")
        side_uv = UV[mat]
        up_uv = UV[top_mat or mat]
        faces = {
            f: {"uv": list(up_uv if f in ("up", "down") else side_uv), "texture": 0}
            for f in ("north", "east", "south", "west", "up", "down")
        }
        elem = {
            "name": name,
            "type": "cube",
            "uuid": u,
            "from": frm,
            "to": to,
            "origin": org,
            "rotation": rot,
            "box_uv": False,
            "autouv": 0,
            "export": True,
            "faces": faces,
        }
        self.elements.append(elem)
        self.group_stack[-1]["children"].append(u)
        return elem


# =============================================================================
# Zero-Z-Fighting Geometric Primitives
# =============================================================================

def add_octagon_slab(m: TierBuilder, prefix: str, cx, cy, cz, diameter, height, mat="stone_side", top_mat="stone_top"):
    """True octagon built from 4 crossed rectangles with -0.08 stepped heights -> ZERO z-fighting."""
    short = diameter * math.tan(math.radians(22.5))
    for i, ry in enumerate((0, 90, 45, 135)):
        m.cube(
            f"{prefix}_{i}",
            (cx, cy, cz),
            (diameter, max(0.2, height - i * 0.08), short),
            mat,
            top_mat,
            rotation=(0, ry, 0),
        )


def add_vertical_mirror_disc(m: TierBuilder, prefix: str, cx, cy, cz, diameter, thickness, mat="mirror"):
    """Vertical octagonal mirror disc with stepped Z thickness -> ZERO z-fighting."""
    short = diameter * math.tan(math.radians(22.5))
    for i, rz in enumerate((0, 45, 90, 135)):
        m.cube(
            f"{prefix}_{i}",
            (cx, cy, cz),
            (diameter, short, max(0.2, thickness - i * 0.08)),
            mat,
            mat,
            rotation=(0, 0, rz),
        )
    core_w = diameter * 0.70
    m.cube(f"{prefix}_front", (cx, cy, cz + thickness * 0.5 + 0.08), (core_w, core_w, 0.08), mat, mat)
    m.cube(f"{prefix}_back", (cx, cy, cz - thickness * 0.5 - 0.08), (core_w, core_w, 0.08), mat, mat)


def add_ring(m: TierBuilder, prefix: str, center, radius, seg_w, seg_h, seg_d, n, mat="bronze", plane="xy"):
    """Build a crisp segmented ring in XY (vertical facing Z) or XZ (horizontal)."""
    cx, cy, cz = center
    for i in range(n):
        ang = i * (360.0 / n)
        rad = math.radians(ang)
        if plane == "xy":
            m.cube(
                f"{prefix}_{i}",
                (cx + math.sin(rad) * radius, cy + math.cos(rad) * radius, cz),
                (seg_w, seg_h, seg_d),
                mat,
                mat,
                rotation=(0, 0, -ang),
            )
        else:
            m.cube(
                f"{prefix}_{i}",
                (cx + math.sin(rad) * radius, cy, cz + math.cos(rad) * radius),
                (seg_w, seg_h, seg_d),
                mat,
                mat,
                rotation=(0, ang, 0),
            )


def add_chain(m: TierBuilder, prefix: str, p0, p1, links=10, sag=3.2, thick=1.35):
    for i in range(links):
        t = (i + 0.5) / links
        x = p0[0] + (p1[0] - p0[0]) * t
        y = p0[1] + (p1[1] - p0[1]) * t - 4.0 * sag * t * (1.0 - t)
        z = p0[2] + (p1[2] - p0[2]) * t
        dx = p1[0] - p0[0]
        dy = (p1[1] - p0[1]) - 4.0 * sag * (1.0 - 2.0 * t)
        dz = p1[2] - p0[2]
        seg_len = math.sqrt(dx * dx + dy * dy + dz * dz) / links * 1.18
        yaw = math.degrees(math.atan2(dx, dz))
        pitch = -math.degrees(math.atan2(dy, math.hypot(dx, dz)))
        w, h = (thick, thick * 0.55) if (i % 2 == 0) else (thick * 0.55, thick)
        m.cube(f"{prefix}_lk_{i}", (x, y, z), (w, h, seg_len), "chain", "bronze", rotation=(pitch, yaw, 0.0))


def add_pedestal_slot(m: TierBuilder, idx: int, px, py_base, pz, scale=1.0, slot_prefix="slot"):
    """Sculpted Chinkon Bronze-Lotus Pedestal Tray + `slot_i` locator + toggleable `preview_item_i` codex."""
    s = scale
    m.push_group(f"pedestal_{idx}", origin=(px, py_base, pz))
    m.cube(f"ped_base_{idx}", (px, py_base + 1.8 * s, pz), (8.2 * s, 3.6 * s, 8.2 * s), "stone_side", "stone_top")
    m.cube(f"ped_shaft_{idx}", (px, py_base + 6.4 * s, pz), (4.8 * s, 5.8 * s, 4.8 * s), "stone_side", "stone_top")
    m.cube(f"ped_band_{idx}", (px, py_base + 8.0 * s, pz), (5.5 * s, 1.6 * s, 5.5 * s), "crimson", "bronze")
    # Clear, crisp bronze tray rim (easily readable from player eye level!)
    dish_y = py_base + 10.6 * s
    m.cube(f"ped_dish_{idx}", (px, dish_y, pz), (7.6 * s, 1.5 * s, 7.6 * s), "bronze", "bronze")
    m.cube(f"ped_rim_{idx}", (px, dish_y + 1.1 * s, pz), (8.8 * s, 1.0 * s, 8.8 * s), "bronze", "bronze", rotation=(0, 45, 0))
    m.cube(f"ped_seat_{idx}", (px, dish_y + 1.65 * s, pz), (4.6 * s, 0.5 * s, 4.6 * s), "amethyst", "amethyst", rotation=(0, 45, 0))
    for ci in range(4):
        ca = ci * 90.0 + 45.0
        cr = math.radians(ca)
        m.cube(
            f"ped_claw_{idx}_{ci}",
            (px + math.sin(cr) * 4.1 * s, dish_y + 2.6 * s, pz + math.cos(cr) * 4.1 * s),
            (1.1 * s, 2.4 * s, 1.1 * s),
            "bronze",
            "bronze",
            rotation=(-24, ca, 0),
        )
    # Named locator bone `slot_0`..`slot_3`
    slot_y = dish_y + 6.2 * s
    m.push_group(f"{slot_prefix}_{idx}", origin=(px, slot_y, pz))
    # Preview Residual Codex (crimson cover + parchment pages, skipped by export_runtime.py!)
    m.cube(f"preview_item_{idx}_cover", (px, slot_y, pz), (4.6, 1.0, 6.0), "crimson", "crimson", rotation=(16, 0, 0))
    m.cube(f"preview_item_{idx}_pages", (px, slot_y + 0.55, pz), (4.0, 0.7, 5.2), "parchment", "parchment", rotation=(16, 0, 0))
    m.cube(f"preview_item_{idx}_seal", (px, slot_y + 1.4, pz), (1.4, 1.4, 1.4), "amethyst", "soul_flame", rotation=(45, 45, 0))
    m.pop_group()
    m.pop_group()
    return (px, dish_y + 1.2 * s, pz)


def add_open_tome(m: TierBuilder, prefix: str, cx, cy, cz, scale=1.0):
    s = scale
    m.cube(f"{prefix}_spine", (cx, cy, cz), (1.6 * s, 1.8 * s, 12.2 * s), "bronze", "bronze")
    for side in (-1, 1):
        m.cube(f"{prefix}_cov_{side}", (cx + side * 4.6 * s, cy + 0.5 * s, cz), (8.2 * s, 1.1 * s, 12.4 * s), "crimson", "crimson", rotation=(0, 0, side * 14))
        m.cube(f"{prefix}_pg_{side}", (cx + side * 4.4 * s, cy + 1.3 * s, cz), (7.4 * s, 1.0 * s, 11.4 * s), "parchment", "parchment", rotation=(0, 0, side * 14))
    m.cube(f"{prefix}_orb_a", (cx, cy + 6.5 * s, cz), (4.4 * s, 4.4 * s, 4.4 * s), "amethyst", "amethyst", rotation=(45, 45, 0))
    m.cube(f"{prefix}_orb_b", (cx, cy + 6.5 * s, cz), (3.4 * s, 3.4 * s, 3.4 * s), "soul_flame", "soul_flame", rotation=(0, 45, 45))


# =============================================================================
# TIER 2 (5.5 x 5.5 x 7.5 格, 88x88x120): 四方魂辇龛 — Four-Pillar Canopy Palanquin
#   Walkable open ground floor, suspended giant bronze soul-bell, 4 outer corner pedestals!
# =============================================================================

def populate_tier_2(m: TierBuilder, prefix=""):
    m.push_group(f"{prefix}tier_2_root", origin=(0, 0, 0))

    # Ground plinth with four cardinal walkable approaches (84x84, Y: 0..6)
    m.push_group(f"{prefix}base_plinth", origin=(0, 0, 0))
    add_octagon_slab(m, f"{prefix}t2_lo", 0, 1.8, 0, 82.0, 3.6, "stone_side", "stone_top")
    add_octagon_slab(m, f"{prefix}t2_hi", 0, 4.8, 0, 70.0, 2.8, "stone_side", "stone_top")
    for i in range(8):
        ang = i * 45.0
        rad = math.radians(ang)
        m.cube(f"{prefix}t2_band_{i}", (math.sin(rad) * 35.3, 4.8, math.cos(rad) * 35.3), (28.5, 1.8, 0.9), "amethyst_band", "bronze", rotation=(0, ang, 0))
    m.cube(f"{prefix}t2_seal", (0, 6.28, 0), (38.0, 0.16, 38.0), "seal_floor", "seal_floor")
    # 4 cardinal stone steps (+Z south front)
    for i, ang in enumerate((0, 90, 180, 270)):
        rad = math.radians(ang)
        m.cube(f"{prefix}t2_st_lo_{i}", (math.sin(rad) * 41.2, 1.5, math.cos(rad) * 41.2), (16.0, 3.0, 3.6), "stone_side", "stone_top", rotation=(0, ang, 0))
        m.cube(f"{prefix}t2_st_hi_{i}", (math.sin(rad) * 36.8, 4.3, math.cos(rad) * 36.8), (13.6, 2.8, 3.0), "stone_side", "stone_top", rotation=(0, ang, 0))
    m.pop_group()

    # 4 Integrated Pedestal Trays (`slot_0`..`slot_3`) at (±28, 3.6, ±28) — walkable & unobstructed!
    m.push_group(f"{prefix}integrated_pedestals", origin=(0, 0, 0))
    ped_coords = [(-28.0, 28.0), (28.0, 28.0), (28.0, -28.0), (-28.0, -28.0)]
    tome_y = 32.0
    for pi, (px, pz) in enumerate(ped_coords):
        dish_pt = add_pedestal_slot(m, pi, px, 3.6, pz, scale=1.05, slot_prefix=f"{prefix}slot")
        dx, dz = -px, -pz
        d = math.hypot(dx, dz)
        add_chain(m, f"{prefix}t2_ch_{pi}", (px + dx / d * 4.0, dish_pt[1], pz + dz / d * 4.0), (dx / d * -6.5, tome_y - 1.0, dz / d * -6.5), links=11, sag=3.0)
    m.pop_group()

    # Four Tall Crimson-Lacquer Canopy Pillars & Double-Eaved Pagoda Pavilion (Y: 6..120)
    m.push_group(f"{prefix}pavilion_frame", origin=(0, 6, 0))
    for sx in (-1, 1):
        for sz in (-1, 1):
            px, pz = sx * 21.0, sz * 21.0
            m.cube(f"{prefix}t2_pbase_{sx}_{sz}", (px, 9.0, pz), (7.6, 6.0, 7.6), "stone_side", "stone_top")
            m.cube(f"{prefix}t2_pshaft_{sx}_{sz}", (px, 38.0, pz), (4.6, 54.0, 4.6), "crimson", "bronze")
            for cy in (20.0, 42.0, 62.0):
                m.cube(f"{prefix}t2_pcol_{sx}_{sz}_{cy}", (px, cy, pz), (5.6, 2.2, 5.6), "bronze", "bronze")
            # Corner cold soul-flame lantern bracket at mid-height
            m.cube(f"{prefix}t2_larm_{sx}_{sz}", (sx * 26.5, 48.0, sz * 26.5), (1.4, 1.4, 8.0), "bronze", "bronze", rotation=(0, math.degrees(math.atan2(sx, sz)), 0))
            m.cube(f"{prefix}t2_lflame_{sx}_{sz}", (sx * 29.0, 44.5, sz * 29.0), (3.6, 5.4, 3.6), "soul_flame", "soul_flame", rotation=(0, 45, 0))
            # Hanging purple soul banner under lower eave
            m.push_group(f"{prefix}t2_banner_{sx}_{sz}", origin=(sx * 28.0, 63.0, sz * 18.0))
            m.cube(f"{prefix}t2_bcloth_{sx}_{sz}", (sx * 28.0, 54.0, sz * 18.0), (0.8, 16.0, 4.6), "banner", "bronze")
            m.cube(f"{prefix}t2_btass_{sx}_{sz}", (sx * 28.0, 45.2, sz * 18.0), (1.0, 1.8, 4.6), "bronze", "bronze")
            m.pop_group()

    # Cross lintels (open below Y=62 so player walks right under!)
    for side in (-1, 1):
        m.cube(f"{prefix}t2_beam_z_{side}", (0, 64.0, side * 21.0), (48.0, 3.4, 3.4), "crimson", "bronze")
        m.cube(f"{prefix}t2_beam_x_{side}", (side * 21.0, 64.0, 0), (3.4, 3.4, 48.0), "crimson", "bronze")

    # Double-Tier Sweeping Purple-Obsidian Pagoda Canopy (Y: 66..118)
    for y, w, h, mat in [
        (68.5, 68.0, 3.6, "stone_side"),
        (72.5, 58.0, 3.6, "crimson"),
        (76.5, 52.0, 3.2, "bronze"),
        (83.0, 48.0, 9.5, "stone_side"),
        (89.5, 58.0, 3.6, "stone_side"),
        (93.5, 44.0, 3.8, "crimson"),
        (97.5, 32.0, 3.8, "stone_side"),
        (101.5, 20.0, 3.8, "bronze"),
    ]:
        m.cube(f"{prefix}t2_roof_{y}", (0, y, 0), (w, h, w), mat, "stone_top" if mat == "stone_side" else mat)
    # Sweeping upturned bronze corner eaves on both tiers
    for ty, dist_e in ((70.5, 35.5), (91.5, 30.5)):
        for sx in (-1, 1):
            for sz in (-1, 1):
                m.cube(f"{prefix}t2_eave_{ty}_{sx}_{sz}", (sx * dist_e, ty + 1.5, sz * dist_e), (7.5, 2.0, 7.5), "bronze", "bronze", rotation=(sz * 18, 0, -sx * 18))
    # Top Cold-Flame Finial Spire (Y: 103..120)
    m.cube(f"{prefix}t2_spire_b", (0, 107.0, 0), (6.0, 7.5, 6.0), "bronze", "bronze", rotation=(0, 45, 0))
    m.cube(f"{prefix}t2_spire_o", (0, 114.5, 0), (5.5, 7.5, 5.5), "soul_flame", "soul_flame", rotation=(0, 45, 0))
    m.pop_group()

    # Suspended Giant Bronze Soul-Bell (倒悬镇魂大钟) hanging from canopy ceiling!
    m.push_group(f"{prefix}t2_soul_bell", origin=(0, 68.0, 0))
    m.cube(f"{prefix}t2_bell_rod", (0, 62.0, 0), (2.2, 12.0, 2.2), "bronze", "bronze")
    add_octagon_slab(m, f"{prefix}t2_bell_top", 0, 54.0, 0, 16.0, 5.0, "bronze", "bronze")
    add_octagon_slab(m, f"{prefix}t2_bell_mid", 0, 48.0, 0, 21.0, 7.0, "amethyst_band", "bronze")
    add_octagon_slab(m, f"{prefix}t2_bell_lip", 0, 42.5, 0, 25.0, 4.2, "bronze", "bronze")
    m.cube(f"{prefix}t2_bell_clapper", (0, 39.2, 0), (4.2, 4.2, 4.2), "soul_flame", "soul_flame", rotation=(45, 45, 0))
    m.pop_group()

    # Central Floating Open Soul Tome + Twin Small Reflecting Mirrors
    m.push_group(f"{prefix}t2_bound_tome", origin=(0, tome_y, 0))
    add_open_tome(m, f"{prefix}t2_tome", 0, tome_y - 3.0, 0, scale=1.15)
    m.pop_group()

    m.pop_group()


# =============================================================================
# TIER 3 (8.5 x 8.5 x 12.5 格, 136x136x200): 八极锁魂塔 — Fractured Floating Pagoda
#   4 open wing terraces for walkable pedestals + mid-air split pillars + counter-rotating mirror rings!
# =============================================================================

def populate_tier_3(m: TierBuilder, prefix=""):
    m.push_group(f"{prefix}tier_3_root", origin=(0, 0, 0))

    # Octagonal Cloister Base (128x128, Y: 0..8)
    m.push_group(f"{prefix}base_plinth", origin=(0, 0, 0))
    add_octagon_slab(m, f"{prefix}t3_lo", 0, 2.2, 0, 126.0, 4.4, "stone_side", "stone_top")
    add_octagon_slab(m, f"{prefix}t3_hi", 0, 6.2, 0, 108.0, 3.6, "stone_side", "stone_top")
    for i in range(8):
        ang = i * 45.0
        rad = math.radians(ang)
        m.cube(f"{prefix}t3_band_{i}", (math.sin(rad) * 54.4, 6.2, math.cos(rad) * 54.4), (44.0, 2.2, 1.2), "amethyst_band", "bronze", rotation=(0, ang, 0))
    m.cube(f"{prefix}t3_seal", (0, 8.12, 0), (58.0, 0.2, 58.0), "seal_floor", "seal_floor")
    # South main ceremonial staircase (+Z)
    m.cube(f"{prefix}t3_st1", (0, 1.5, 64.0), (24.0, 3.0, 4.5), "stone_side", "stone_top")
    m.cube(f"{prefix}t3_st2", (0, 4.5, 59.5), (20.0, 3.0, 4.5), "stone_side", "stone_top")
    m.cube(f"{prefix}t3_st3", (0, 7.0, 55.2), (16.0, 2.2, 4.0), "stone_side", "stone_top")
    m.pop_group()

    # 4 Integrated Pedestal Trays (`slot_0`..`slot_3`) on the 4 wide corner wings (±38, 4.4, ±38)
    m.push_group(f"{prefix}integrated_pedestals", origin=(0, 0, 0))
    ped_coords = [(-38.0, 38.0), (38.0, 38.0), (38.0, -38.0), (-38.0, -38.0)]
    for pi, (px, pz) in enumerate(ped_coords):
        dish_pt = add_pedestal_slot(m, pi, px, 4.4, pz, scale=1.15, slot_prefix=f"{prefix}slot")
        dx, dz = -px, -pz
        d = math.hypot(dx, dz)
        add_chain(m, f"{prefix}t3_ch_{pi}", (px + dx / d * 4.5, dish_pt[1], pz + dz / d * 4.5), (dx / d * -11.0, 62.0, dz / d * -11.0), links=14, sag=5.5, thick=1.7)
    m.pop_group()

    # 4 Fractured Floating Obsidian Monolith Pillars (split mid-air between Y=58 and Y=76!)
    m.push_group(f"{prefix}fractured_tower", origin=(0, 8, 0))
    for pi in range(4):
        ang = pi * 90.0 + 45.0
        rad = math.radians(ang)
        sx, sz = math.sin(rad), math.cos(rad)
        # Lower grounded pillar segment (Y: 8..58)
        m.cube(f"{prefix}t3_pl_base_{pi}", (sx * 34.0, 12.0, sz * 34.0), (12.0, 8.0, 12.0), "stone_side", "stone_top", rotation=(0, ang, 0))
        m.cube(f"{prefix}t3_pl_lo_{pi}", (sx * 31.0, 36.0, sz * 31.0), (8.2, 44.0, 8.2), "stone_side", "stone_top", rotation=(-7, ang, 0))
        m.cube(f"{prefix}t3_pl_cap_lo_{pi}", (sx * 28.5, 58.0, sz * 28.5), (9.6, 3.0, 9.6), "bronze", "bronze", rotation=(0, ang, 0))
        # Floating glowing amethyst fracture gap (Y: 66)
        m.cube(f"{prefix}t3_gap_gem_{pi}", (sx * 27.2, 66.5, sz * 27.2), (4.6, 7.0, 4.6), "amethyst", "soul_flame", rotation=(0, ang + 45, 0))
        # Upper floating monolith spire segment (Y: 76..148)
        m.cube(f"{prefix}t3_pl_hi_{pi}", (sx * 24.5, 110.0, sz * 24.5), (7.2, 66.0, 7.2), "crimson", "bronze", rotation=(-5, ang, 0))
        m.cube(f"{prefix}t3_pl_band_{pi}", (sx * 24.5, 112.0, sz * 24.5), (8.6, 5.0, 8.6), "amethyst_band", "bronze", rotation=(0, ang, 0))
        m.cube(f"{prefix}t3_pl_flame_{pi}", (sx * 21.5, 149.0, sz * 21.5), (5.0, 9.0, 5.0), "soul_flame", "soul_flame", rotation=(0, ang + 45, 0))
    # Floating Crown Pagoda Roof & Finial Spire (Y: 146..200)
    add_octagon_slab(m, f"{prefix}t3_crown_1", 0, 152.0, 0, 56.0, 5.0, "stone_side", "stone_top")
    add_octagon_slab(m, f"{prefix}t3_crown_2", 0, 160.0, 0, 42.0, 5.5, "crimson", "bronze")
    add_octagon_slab(m, f"{prefix}t3_crown_3", 0, 168.0, 0, 28.0, 5.5, "bronze", "bronze")
    m.cube(f"{prefix}t3_spire", (0, 182.0, 0), (5.5, 24.0, 5.5), "bronze", "bronze", rotation=(0, 45, 0))
    m.cube(f"{prefix}t3_spire_gem", (0, 196.5, 0), (6.5, 9.5, 6.5), "soul_flame", "soul_flame", rotation=(0, 45, 0))
    m.pop_group()

    # Central Floating Amethyst Sealing Obelisk + Dual Counter-Rotating Bronze Mirror Rings (Y = 76)
    m.push_group(f"{prefix}t3_ring_outer", origin=(0, 82.0, 0), rotation=(22.0, 0.0, -16.0))
    add_ring(m, f"{prefix}t3_ro", (0, 82.0, 0), 34.0, 15.0, 3.2, 3.6, 16, "bronze", plane="xz")
    for i in range(4):
        rad = math.radians(i * 90.0)
        m.cube(f"{prefix}t3_ro_g_{i}", (math.sin(rad) * 37.0, 82.0, math.cos(rad) * 37.0), (4.5, 4.5, 4.5), "soul_flame", "soul_flame", rotation=(45, i * 90, 0))
    m.pop_group()

    m.push_group(f"{prefix}t3_ring_inner", origin=(0, 82.0, 0), rotation=(-26.0, 0.0, 20.0))
    add_ring(m, f"{prefix}t3_ri", (0, 82.0, 0), 25.0, 12.2, 2.6, 2.8, 14, "amethyst_band", plane="xz")
    m.pop_group()

    m.push_group(f"{prefix}t3_core_stele", origin=(0, 82.0, 0))
    m.cube(f"{prefix}t3_stele_body", (0, 82.0, 0), (11.0, 34.0, 11.0), "amethyst", "soul_flame", rotation=(0, 45, 0))
    m.cube(f"{prefix}t3_stele_cap_t", (0, 102.0, 0), (7.0, 9.0, 7.0), "soul_flame", "soul_flame", rotation=(0, 45, 0))
    m.cube(f"{prefix}t3_stele_cap_b", (0, 62.0, 0), (7.0, 9.0, 7.0), "soul_flame", "soul_flame", rotation=(0, 45, 0))
    # Central readable open Tome on low ground plinth right below the floating stele
    add_open_tome(m, f"{prefix}t3_tome", 0, 18.0, 0, scale=1.2)
    m.pop_group()

    m.pop_group()


# =============================================================================
# TIER 4 (11 x 11 x 18.5 格, 176x176x296): 幽冥双阙星仪 — Twin Gate Towers & Grand Armillary
#   Walkable central Spirit Avenue between East & West Gate Towers + 4 roadside pedestals + Giant Sky Astrolabe!
# =============================================================================

def populate_tier_4(m: TierBuilder, prefix=""):
    m.push_group(f"{prefix}tier_4_root", origin=(0, 0, 0))

    # Central Walkable Spirit Avenue & Ceremonial Court (Y: 0..6, open N-S corridor!)
    m.push_group(f"{prefix}spirit_avenue", origin=(0, 0, 0))
    m.cube(f"{prefix}t4_road", (0, 2.0, 0), (54.0, 4.0, 148.0), "stone_side", "stone_top")
    m.cube(f"{prefix}t4_road_inlay", (0, 4.15, 0), (16.0, 0.25, 138.0), "amethyst_band", "amethyst_band")
    add_octagon_slab(m, f"{prefix}t4_court", 0, 3.0, -6.0, 86.0, 6.0, "stone_side", "stone_top")
    m.cube(f"{prefix}t4_seal", (0, 6.15, -6.0), (52.0, 0.2, 52.0), "seal_floor", "seal_floor")
    # Central low soul-tome focal lectern in the middle of the walkable court (marks core interaction!)
    add_open_tome(m, f"{prefix}t4_tome", 0, 15.0, -6.0, scale=1.25)
    m.pop_group()

    # 4 Integrated Pedestal Trays (`slot_0`..`slot_3`) flanking the walkable avenue!
    m.push_group(f"{prefix}integrated_pedestals", origin=(0, 0, 0))
    ped_coords = [(-34.0, 44.0), (34.0, 44.0), (42.0, -28.0), (-42.0, -28.0)]
    for pi, (px, pz) in enumerate(ped_coords):
        dish_pt = add_pedestal_slot(m, pi, px, 4.0, pz, scale=1.2, slot_prefix=f"{prefix}slot")
        add_chain(m, f"{prefix}t4_ch_{pi}", dish_pt, (px * 0.25, 142.0, pz * 0.25 - 6.0), links=16, sag=9.0, thick=2.0)
    m.pop_group()

    # Twin Monumental Gate Towers (东阙 / 西阙, at X = ±64, Z = -6, Y: 0..176)
    m.push_group(f"{prefix}twin_gate_towers", origin=(0, 0, -6))
    for side in (-1, 1):
        gx = side * 66.0
        # Heavy stone citadel base
        m.cube(f"{prefix}t4_gbase_{side}", (gx, 14.0, -6.0), (38.0, 28.0, 44.0), "stone_side", "stone_top")
        m.cube(f"{prefix}t4_gtrim_{side}", (gx, 29.0, -6.0), (41.0, 3.2, 47.0), "amethyst_band", "bronze")
        # Tall twin crimson-and-obsidian tower shaft
        m.cube(f"{prefix}t4_gshaft_{side}", (gx, 78.0, -6.0), (26.0, 96.0, 30.0), "stone_side", "stone_top")
        for wy in (52.0, 82.0, 112.0):
            m.cube(f"{prefix}t4_gband_{side}_{wy}", (gx, wy, -6.0), (29.0, 4.2, 33.0), "crimson", "bronze")
        # Hanging huge purple banners facing the central avenue
        m.push_group(f"{prefix}t4_banner_{side}", origin=(gx - side * 15.0, 108.0, -6.0))
        m.cube(f"{prefix}t4_bcloth_{side}", (gx - side * 15.0, 82.0, -6.0), (1.2, 48.0, 12.0), "banner", "bronze")
        m.cube(f"{prefix}t4_btass_{side}", (gx - side * 15.0, 56.5, -6.0), (1.6, 3.5, 12.5), "bronze", "bronze")
        m.pop_group()
        # Sweeping Twin-Eave Gatehouse Roof (Y: 126..170)
        m.cube(f"{prefix}t4_gr1_{side}", (gx, 130.0, -6.0), (48.0, 5.5, 52.0), "stone_side", "stone_top")
        m.cube(f"{prefix}t4_gr2_{side}", (gx, 137.0, -6.0), (38.0, 6.0, 42.0), "crimson", "bronze")
        m.cube(f"{prefix}t4_gr3_{side}", (gx, 144.0, -6.0), (28.0, 5.5, 32.0), "stone_side", "stone_top")
        m.cube(f"{prefix}t4_gflame_{side}", (gx, 160.0, -6.0), (9.0, 18.0, 9.0), "soul_flame", "soul_flame", rotation=(0, 45, 0))
        # High arched bronze sky-bridge arms curving inward toward the Giant Sky Astrolabe!
        m.cube(f"{prefix}t4_skyarm_{side}", (gx - side * 26.0, 148.0, -6.0), (34.0, 5.5, 8.0), "bronze", "bronze", rotation=(0, 0, side * 24))
    m.pop_group()

    # Giant Triple-Axis Floating Sky Armillary & Grand Mirror (Y = 196, spanning Y: 120..294!)
    ay = 196.0
    az = -6.0
    m.push_group(f"{prefix}t4_astro_outer", origin=(0, ay, az), rotation=(18.0, 0.0, -14.0))
    add_ring(m, f"{prefix}t4_ao", (0, ay, az), 68.0, 23.0, 4.8, 5.2, 20, "bronze", plane="xy")
    for i in range(8):
        rad = math.radians(i * 45.0)
        m.cube(f"{prefix}t4_ao_g_{i}", (math.sin(rad) * 73.0, ay + math.cos(rad) * 73.0, az), (7.5, 7.5, 5.0), "soul_flame" if i % 2 == 0 else "amethyst", "soul_flame", rotation=(0, 0, -i * 45 + 45))
    m.pop_group()

    m.push_group(f"{prefix}t4_astro_mid", origin=(0, ay, az), rotation=(-24.0, 18.0, 20.0))
    add_ring(m, f"{prefix}t4_am", (0, ay, az), 54.0, 20.0, 4.0, 4.2, 18, "amethyst_band", plane="xz")
    m.pop_group()

    # Central Floating Grand Bronze Mirror & Stardust Pillar descending to ground court
    m.push_group(f"{prefix}t4_sky_mirror", origin=(0, ay, az))
    add_ring(m, f"{prefix}t4_mr_rim", (0, ay, az), 34.0, 15.0, 4.5, 5.0, 16, "bronze", plane="xy")
    add_vertical_mirror_disc(m, f"{prefix}t4_mr_disc", 0, ay, az, 62.0, 2.2, "mirror")
    # Vertical luminous stardust beam dropping from Sky Mirror down into the central court!
    m.cube(f"{prefix}t4_beam_hi", (0, 112.0, az), (4.2, 108.0, 4.2), "soul_flame", "soul_flame", rotation=(0, 45, 0))
    m.cube(f"{prefix}t4_beam_in", (0, 112.0, az), (6.5, 96.0, 6.5), "amethyst", "amethyst", rotation=(0, 0, 0))
    # Crown spire at very top (Y = 270..295)
    m.cube(f"{prefix}t4_top_spire", (0, 276.0, az), (6.5, 22.0, 6.5), "bronze", "bronze", rotation=(0, 45, 0))
    m.cube(f"{prefix}t4_top_gem", (0, 291.0, az), (8.0, 10.0, 8.0), "soul_flame", "soul_flame", rotation=(45, 45, 0))
    m.pop_group()

    m.pop_group()


# =============================================================================
# TIER 5 (14.5 x 14.5 x 28.5 格, 232x232x456): 诸神返照大结界殿 — Grand Floating Sanctum
#   14-block Star-Mirror Plaza + 4 Bridges + 4 Ground Pedestals + 4 Obelisk Beacons
#   + Dual Floating Ring Cloisters + Colossal Celestial Mirror Gate + Imperial Canopy!
# =============================================================================

def populate_tier_5(m: TierBuilder, prefix=""):
    m.push_group(f"{prefix}tier_5_root", origin=(0, 0, 0))

    # A. Colossal Sunken Star-Mirror Plaza & 4 Cardinal Walkable Bridges (224x224, Y: 0..10)
    m.push_group(f"{prefix}sanctum_plaza", origin=(0, 0, 0))
    # Outer 16-sided obsidian perimeter curb (R = 108)
    for i in range(16):
        ang = i * 22.5
        rad = math.radians(ang)
        m.cube(f"{prefix}t5_curb_{i}", (math.sin(rad) * 106.0, 3.0, math.cos(rad) * 106.0), (44.0, 6.0, 9.0), "stone_side", "stone_top", rotation=(0, ang, 0))
        m.cube(f"{prefix}t5_curbg_{i}", (math.sin(rad) * 106.0, 6.5, math.cos(rad) * 106.0), (44.5, 1.4, 9.8), "amethyst_band", "bronze", rotation=(0, ang, 0))
    # Mirror-floor star plaza (stepped octagon, zero z-fighting!)
    add_octagon_slab(m, f"{prefix}t5_mirror_floor", 0, 2.2, 0, 198.0, 1.6, "mirror", "mirror")
    # Elevated central octagonal sanctum island (diameter 112, Y: 0..8)
    add_octagon_slab(m, f"{prefix}t5_island", 0, 4.0, 0, 112.0, 8.0, "stone_side", "stone_top")
    m.cube(f"{prefix}t5_seal", (0, 8.2, 0), (74.0, 0.25, 74.0), "seal_floor", "seal_floor")
    # Four grand cardinal walkable bridges crossing from outer curb to central island
    for bi, ang in enumerate((0, 90, 180, 270)):
        rad = math.radians(ang)
        sx, sz = math.sin(rad), math.cos(rad)
        tx, tz = math.cos(rad), -math.sin(rad)
        m.cube(f"{prefix}t5_br_{bi}", (sx * 80.0, 6.5, sz * 80.0), (22.0, 3.0, 52.0), "stone_side", "stone_top", rotation=(0, ang, 0))
        for side in (-1, 1):
            m.cube(f"{prefix}t5_br_rail_{bi}_{side}", (sx * 80.0 + tx * side * 10.5, 10.5, sz * 80.0 + tz * side * 10.5), (2.0, 2.4, 52.0), "crimson", "bronze", rotation=(0, ang, 0))
            m.cube(f"{prefix}t5_br_post_{bi}_{side}", (sx * 102.0 + tx * side * 10.5, 11.0, sz * 102.0 + tz * side * 10.5), (3.6, 12.0, 3.6), "bronze", "bronze", rotation=(0, ang, 0))
    # Central low walkable soul-reading altar at island heart
    add_open_tome(m, f"{prefix}t5_tome", 0, 16.0, 0, scale=1.4)
    m.pop_group()

    # B. 4 Integrated Grand Ceremonial Pedestals (`slot_0`..`slot_3`) at (±42, 8.0, ±42) — walkable!
    m.push_group(f"{prefix}integrated_pedestals", origin=(0, 0, 0))
    ped_coords = [(-42.0, 42.0), (42.0, 42.0), (42.0, -42.0), (-42.0, -42.0)]
    for pi, (px, pz) in enumerate(ped_coords):
        dish_pt = add_pedestal_slot(m, pi, px, 8.0, pz, scale=1.25, slot_prefix=f"{prefix}slot")
        add_chain(m, f"{prefix}t5_ch_{pi}", dish_pt, (px * 0.35, 185.0, pz * 0.35), links=18, sag=14.0, thick=2.4)
    m.pop_group()

    # C. Four Towering Sky-Splitting Obsidian Obelisk Beacons (R = 96, Y: 0..225)
    m.push_group(f"{prefix}obelisk_beacons", origin=(0, 0, 0))
    for oi in range(4):
        ang = oi * 90.0 + 45.0
        rad = math.radians(ang)
        sx, sz = math.sin(rad), math.cos(rad)
        ox, oz = sx * 94.0, sz * 94.0
        m.cube(f"{prefix}t5_ob_base_{oi}", (ox, 16.0, oz), (26.0, 32.0, 26.0), "stone_side", "stone_top", rotation=(0, ang, 0))
        m.cube(f"{prefix}t5_ob_mid_{oi}", (ox, 92.0, oz), (16.0, 126.0, 16.0), "stone_side", "stone_top", rotation=(0, ang, 0))
        for by in (52.0, 96.0, 140.0):
            m.cube(f"{prefix}t5_ob_band_{oi}_{by}", (ox, by, oz), (19.0, 5.0, 19.0), "crimson", "bronze", rotation=(0, ang, 0))
        # Floating upper obelisk crown & giant cold-flame beacon
        m.cube(f"{prefix}t5_ob_top_{oi}", (ox, 178.0, oz), (12.0, 36.0, 12.0), "amethyst_band", "bronze", rotation=(0, ang, 0))
        m.cube(f"{prefix}t5_ob_fl_{oi}", (ox, 212.0, oz), (12.0, 26.0, 12.0), "soul_flame", "soul_flame", rotation=(0, ang + 45, 0))
        # Colossal sky-chain anchoring obelisk beacon to the floating upper sanctum ring!
        add_chain(m, f"{prefix}t5_ob_ch_{oi}", (sx * 88.0, 196.0, sz * 88.0), (sx * 64.0, 248.0, sz * 64.0), links=10, sag=8.0, thick=2.6)
    m.pop_group()

    # D. Floating Broken Stone Cloister Ring (Y = 160, slowly orbiting!)
    m.push_group(f"{prefix}t5_floating_cloister", origin=(0, 165.0, 0))
    for i in range(8):
        ang = i * 45.0 + 22.5
        rad = math.radians(ang)
        m.cube(f"{prefix}t5_arc_{i}", (math.sin(rad) * 78.0, 165.0 + (i % 2) * 8.0, math.cos(rad) * 78.0), (38.0, 8.0, 12.0), "stone_side", "stone_top", rotation=(0, ang, 0))
        m.cube(f"{prefix}t5_arc_g_{i}", (math.sin(rad) * 78.0, 170.5 + (i % 2) * 8.0, math.cos(rad) * 78.0), (39.0, 2.2, 13.0), "bronze", "bronze", rotation=(0, ang, 0))
    m.pop_group()

    # E. Colossal Celestial Mirror Portal & Triple Rotating Star-Wheel (Y = 278, diameter ~10 blocks!)
    my = 278.0
    m.push_group(f"{prefix}t5_star_wheel", origin=(0, my, 0))
    add_ring(m, f"{prefix}t5_sw_out", (0, my, -6.0), 104.0, 34.0, 6.5, 6.5, 20, "bronze", plane="xy")
    for i in range(12):
        rad = math.radians(i * 30.0)
        # Radial spokes + 12 soul-star medallions
        m.cube(f"{prefix}t5_sw_sp_{i}", (math.sin(rad) * 86.0, my + math.cos(rad) * 86.0, -6.0), (3.5, 34.0, 3.0), "bronze", "bronze", rotation=(0, 0, -i * 30))
        m.cube(f"{prefix}t5_sw_st_{i}", (math.sin(rad) * 110.0, my + math.cos(rad) * 110.0, -6.0), (11.0, 11.0, 6.0), "soul_flame" if i % 2 == 0 else "amethyst", "soul_flame", rotation=(0, 0, -i * 30 + 45))
    m.pop_group()

    m.push_group(f"{prefix}t5_celestial_mirror", origin=(0, my, 0))
    add_ring(m, f"{prefix}t5_cm_rim", (0, my, 0), 68.0, 23.0, 7.5, 8.0, 20, "bronze", plane="xy")
    add_ring(m, f"{prefix}t5_cm_in", (0, my, 0), 60.0, 22.0, 4.0, 6.0, 18, "amethyst_band", plane="xy")
    add_vertical_mirror_disc(m, f"{prefix}t5_cm_disc", 0, my, 0, 116.0, 3.6, "mirror")
    # Towering stardust pillar linking the Colossal Mirror straight down to the ground court!
    m.cube(f"{prefix}t5_skybeam_in", (0, 125.0, 0), (6.5, 195.0, 6.5), "soul_flame", "soul_flame", rotation=(0, 45, 0))
    m.cube(f"{prefix}t5_skybeam_out", (0, 125.0, 0), (10.0, 175.0, 10.0), "amethyst", "amethyst")
    m.pop_group()

    # F. Floating Imperial Triple-Tier Canopy Crown (诸神紫金天盖, Y = 398..456)
    m.push_group(f"{prefix}t5_imperial_canopy", origin=(0, 408.0, 0))
    add_octagon_slab(m, f"{prefix}t5_can_1", 0, 404.0, 0, 92.0, 7.5, "crimson", "bronze")
    add_octagon_slab(m, f"{prefix}t5_can_2", 0, 415.0, 0, 66.0, 7.5, "stone_side", "stone_top")
    add_octagon_slab(m, f"{prefix}t5_can_3", 0, 426.0, 0, 40.0, 7.5, "bronze", "bronze")
    for i in range(8):
        rad = math.radians(i * 45.0)
        m.cube(f"{prefix}t5_tass_{i}", (math.sin(rad) * 44.0, 390.0, math.cos(rad) * 44.0), (2.4, 22.0, 2.4), "crimson", "bronze")
    m.cube(f"{prefix}t5_finial_rod", (0, 440.0, 0), (6.5, 22.0, 6.5), "bronze", "bronze", rotation=(0, 45, 0))
    m.cube(f"{prefix}t5_finial_gem", (0, 453.0, 0), (10.5, 12.0, 10.5), "soul_flame", "soul_flame", rotation=(45, 45, 0))
    m.pop_group()

    m.pop_group()


# =============================================================================
# Export .bbmodel with Seamless Idle Animations
# =============================================================================

def collect_bone_uuids(outliner):
    found = {}

    def walk(nodes):
        for n in nodes:
            if isinstance(n, dict):
                found[n["name"]] = n["uuid"]
                walk(n.get("children", []))

    walk(outliner)
    return found


def kf(channel, t, x, y, z, key):
    return {
        "channel": channel,
        "data_points": [{"x": str(x), "y": str(y), "z": str(z)}],
        "uuid": uid(key),
        "time": t,
        "color": -1,
        "interpolation": "linear",
    }


def make_idle_anim(tag: str, bones: dict, length: float = 8.0):
    animators = {}
    # Animate any slot_0..3 (or prefixed) bones: gentle float + spin
    for bname, buuid in bones.items():
        if bname.endswith(("slot_0", "slot_1", "slot_2", "slot_3")):
            animators[buuid] = {
                "name": bname,
                "type": "bone",
                "keyframes": [
                    kf("position", 0.0, 0, 0, 0, f"{tag}_{bname}_p0"),
                    kf("position", length * 0.5, 0, 1.6, 0, f"{tag}_{bname}_p1"),
                    kf("position", length, 0, 0, 0, f"{tag}_{bname}_p2"),
                    kf("rotation", 0.0, 0, 0, 0, f"{tag}_{bname}_r0"),
                    kf("rotation", length, 0, 360, 0, f"{tag}_{bname}_r1"),
                ],
            }
        elif bname.endswith(("t2_bound_tome", "t3_core_stele", "t5_imperial_canopy")):
            amp = 2.5 if "canopy" not in bname else 4.0
            animators[buuid] = {
                "name": bname,
                "type": "bone",
                "keyframes": [
                    kf("position", 0.0, 0, 0, 0, f"{tag}_{bname}_p0"),
                    kf("position", length * 0.5, 0, amp, 0, f"{tag}_{bname}_p1"),
                    kf("position", length, 0, 0, 0, f"{tag}_{bname}_p2"),
                ],
            }
        elif bname.endswith("t2_soul_bell"):
            animators[buuid] = {
                "name": bname,
                "type": "bone",
                "keyframes": [
                    kf("rotation", 0.0, 0, 0, 0, f"{tag}_{bname}_0"),
                    kf("rotation", length * 0.25, 0, 0, 3.5, f"{tag}_{bname}_1"),
                    kf("rotation", length * 0.75, 0, 0, -3.5, f"{tag}_{bname}_2"),
                    kf("rotation", length, 0, 0, 0, f"{tag}_{bname}_3"),
                ],
            }
        elif bname.endswith(("t3_ring_outer", "t4_astro_mid", "t5_floating_cloister")):
            animators[buuid] = {
                "name": bname,
                "type": "bone",
                "keyframes": [
                    kf("rotation", 0.0, 0, 0, 0, f"{tag}_{bname}_0"),
                    kf("rotation", length, 0, 360, 0, f"{tag}_{bname}_1"),
                ],
            }
        elif bname.endswith("t3_ring_inner"):
            animators[buuid] = {
                "name": bname,
                "type": "bone",
                "keyframes": [
                    kf("rotation", 0.0, 0, 0, 0, f"{tag}_{bname}_0"),
                    kf("rotation", length, 0, -360, 0, f"{tag}_{bname}_1"),
                ],
            }
        elif bname.endswith(("t4_astro_outer", "t5_star_wheel")):
            animators[buuid] = {
                "name": bname,
                "type": "bone",
                "keyframes": [
                    kf("rotation", 0.0, 0, 0, 0, f"{tag}_{bname}_0"),
                    kf("rotation", length, 0, 0, 360, f"{tag}_{bname}_1"),
                ],
            }
        elif "banner_" in bname:
            animators[buuid] = {
                "name": bname,
                "type": "bone",
                "keyframes": [
                    kf("rotation", 0.0, 0, 0, 0, f"{tag}_{bname}_0"),
                    kf("rotation", length * 0.25, 0, 0, 4.5, f"{tag}_{bname}_1"),
                    kf("rotation", length * 0.75, 0, 0, -4.5, f"{tag}_{bname}_2"),
                    kf("rotation", length, 0, 0, 0, f"{tag}_{bname}_3"),
                ],
            }
    return [
        {
            "uuid": uid(f"{tag}/anim/idle"),
            "name": "idle",
            "loop": "loop",
            "override": False,
            "length": length,
            "snapping": 24,
            "selected": True,
            "animators": animators,
        }
    ]


def save_bbmodel(filename: str, m, png_path: Path, b64: str, visible_box, anim_len=8.0):
    bones = collect_bone_uuids(m.outliner)
    doc = {
        "meta": {"format_version": "4.10", "model_format": "bedrock", "box_uv": False},
        "name": m.name,
        "model_identifier": f"geometry.{m.name}",
        "visible_box": visible_box,
        "resolution": {"width": TEX_SIZE, "height": TEX_SIZE},
        "elements": m.elements,
        "outliner": m.outliner,
        "textures": [
            {
                "path": str(png_path),
                "name": png_path.name,
                "folder": "block",
                "namespace": "gensokyou",
                "id": "0",
                "width": TEX_SIZE,
                "height": TEX_SIZE,
                "uv_width": TEX_SIZE,
                "uv_height": TEX_SIZE,
                "mode": "bitmap",
                "saved": True,
                "uuid": uid(f"{m.name}/tex"),
                "source": "data:image/png;base64," + b64,
            }
        ],
        "animations": make_idle_anim(m.name, bones, length=anim_len),
    }
    p = OUT / filename
    p.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    return p


# =============================================================================
# Visual Verification Renderer (Front / Side / Top / Player-Eye Empty & Full)
# =============================================================================

def collect_filtered_quads(m, hide_preview=False):
    elem_map = {e["uuid"]: e for e in m.elements}
    quads = []

    def transform_pts(pts, origin, rot):
        R = rot_matrix_zyx(*rot)
        o = np.array(origin, dtype=float)
        return (pts - o) @ R.T + o

    def walk(nodes, chain):
        for n in nodes:
            if isinstance(n, dict):
                walk(n.get("children", []), chain + [(n["origin"], n["rotation"])])
            else:
                e = elem_map[n]
                if hide_preview and e["name"].startswith("preview_item_"):
                    continue
                x0, y0, z0 = e["from"]
                x1, y1, z1 = e["to"]
                face_defs = [
                    ("south", [(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)]),
                    ("north", [(x1, y0, z0), (x0, y0, z0), (x0, y1, z0), (x1, y1, z0)]),
                    ("east",  [(x1, y0, z1), (x1, y0, z0), (x1, y1, z0), (x1, y1, z1)]),
                    ("west",  [(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)]),
                    ("up",    [(x0, y1, z1), (x1, y1, z1), (x1, y1, z0), (x0, y1, z0)]),
                    ("down",  [(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)]),
                ]
                for fname, corners in face_defs:
                    pts = np.array(corners, dtype=float)
                    pts = transform_pts(pts, e["origin"], e["rotation"])
                    for go, gr in reversed(chain):
                        pts = transform_pts(pts, go, gr)
                    quads.append((pts, tuple(e["faces"][fname]["uv"])))

    walk(m.outliner, [])
    return quads


def render_view(quads, atlas_np, yaw_deg, pitch_deg, w, h, center, span, title=""):
    img = Image.new("RGB", (w, h), (14, 11, 22))
    draw = ImageDraw.Draw(img)
    yaw, pitch = math.radians(yaw_deg), math.radians(pitch_deg)
    cy, sy = math.cos(yaw), math.sin(yaw)
    cp, sp = math.cos(pitch), math.sin(pitch)
    cam_dir = np.array([sy * cp, sp, cy * cp])
    right = np.array([cy, 0.0, -sy])
    up = np.cross(cam_dir, right)
    up /= np.linalg.norm(up)

    c = np.array(center, dtype=float)
    scale = min(w, h) / span
    light = np.array([0.45, 0.82, 0.52])
    light /= np.linalg.norm(light)

    polys = []
    for pts, uv in quads:
        rel = pts - c
        cam_x, cam_y, cam_z = rel @ right, rel @ up, rel @ cam_dir
        n = np.cross(pts[1] - pts[0], pts[2] - pts[0])
        nl = np.linalg.norm(n)
        if nl < 1e-6:
            continue
        n /= nl
        u1, v1, u2, v2 = map(int, uv)
        col = atlas_np[v1:v2, u1:u2, :3].mean(axis=(0, 1))
        is_glow = (u1, v1) in ((224, 0), (192, 32), (64, 32))
        ndotl = max(0.0, abs(float(np.dot(n, light))))
        shade = 0.90 + 0.16 * ndotl if is_glow else 0.48 + 0.58 * ndotl
        rgb = tuple(max(0, min(255, int(v * shade))) for v in col)
        scr = [(w * 0.5 + cam_x[k] * scale, h * 0.54 - cam_y[k] * scale) for k in range(4)]
        polys.append((float(cam_z.mean()), scr, rgb))

    polys.sort(key=lambda item: item[0])
    for _, scr, rgb in polys:
        draw.polygon(scr, fill=rgb, outline=tuple(max(0, v - 16) for v in rgb))
    if title:
        draw.text((12, 10), title, fill=(230, 222, 245))
    return img


def render_tier_sheet(m, atlas_np, filename, center, span, eye_center, eye_span, label):
    q_full = collect_filtered_quads(m, hide_preview=False)
    q_empty = collect_filtered_quads(m, hide_preview=True)
    # 5-panel verification sheet: Front, Side, Top, Player-Eye (Empty), Player-Eye (Full)
    v_front = render_view(q_full, atlas_np, 0, 6, 420, 420, center, span, f"{label} - Front (+Z)")
    v_side  = render_view(q_full, atlas_np, 90, 6, 420, 420, center, span, f"{label} - Side (+X)")
    v_top   = render_view(q_full, atlas_np, 0, 82, 420, 420, (0, center[1] * 0.4, 0), span * 0.92, f"{label} - Top-Down")
    v_emp   = render_view(q_empty, atlas_np, 24, 10, 630, 420, eye_center, eye_span, f"{label} - Player Eye (Empty Slots)")
    v_full  = render_view(q_full, atlas_np, 24, 10, 630, 420, eye_center, eye_span, f"{label} - Player Eye (Full w/ Codex)")

    sheet = Image.new("RGB", (1260, 840), (10, 8, 16))
    sheet.paste(v_front, (0, 0))
    sheet.paste(v_side, (420, 0))
    sheet.paste(v_top, (840, 0))
    sheet.paste(v_emp, (0, 420))
    sheet.paste(v_full, (630, 420))
    out_p = OUT / filename
    sheet.save(out_p)
    return out_p


def main():
    png_path = OUT / "chinkon_hanshou_atlas.png"
    atlas = build_texture_atlas()
    atlas.save(png_path)
    buf = io.BytesIO()
    atlas.save(buf, format="PNG")
    b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    atlas_np = np.array(atlas)

    specs = [
        ("chinkon_tier_2", populate_tier_2, [6.0, 8.0, 0], 8.0, (0, 56, 0), 140.0, (0, 22, 10), 86.0, "Tier 2 (5.5x5.5x7.5)"),
        ("chinkon_tier_3", populate_tier_3, [9.0, 13.0, 0], 10.0, (0, 96, 0), 220.0, (0, 26, 16), 110.0, "Tier 3 (8.5x8.5x12.5)"),
        ("chinkon_tier_4", populate_tier_4, [12.0, 19.0, 0], 12.0, (0, 144, 0), 316.0, (0, 28, 20), 128.0, "Tier 4 (11x11x18.5)"),
        ("chinkon_tier_5", populate_tier_5, [15.0, 29.0, 0], 16.0, (0, 224, 0), 476.0, (0, 30, 20), 148.0, "Tier 5 (14.5x14.5x28.5)"),
    ]

    for name, fn, vbox, alen, center, span, eye_c, eye_s, label in specs:
        m = TierBuilder(name)
        fn(m)
        bb = save_bbmodel(f"{name}.bbmodel", m, png_path, b64, vbox, anim_len=alen)
        pv = render_tier_sheet(m, atlas_np, f"preview_{name.replace('chinkon_', '')}.png", center, span, eye_c, eye_s, label)
        print(f"{name}: {len(m.elements)} cubes -> {bb.name} | {pv.name}")

    # Build true-scale 1:1 Lineup (Tiers 1..5 side by side!)
    lineup = TierBuilder("chinkon_all_tiers_lineup")
    # Include Tier 1 shifted left
    t1 = build_chinkon_model()
    x1 = -280.0
    for e in t1.elements:
        e["from"][0] += x1
        e["to"][0] += x1
        e["origin"][0] += x1
    def shift_outliner(nodes, dx):
        for n in nodes:
            if isinstance(n, dict):
                n["origin"][0] += dx
                shift_outliner(n.get("children", []), dx)
    shift_outliner(t1.outliner, x1)
    lineup.elements.extend(t1.elements)
    lineup.outliner.extend(t1.outliner)

    for (name, fn, *_), x_off, pfx in zip(specs, [-200.0, -90.0, 68.0, 288.0], ["t2_", "t3_", "t4_", "t5_"]):
        lineup.x_offset = x_off
        fn(lineup, prefix=pfx)
    lineup.x_offset = 0.0
    lp = save_bbmodel("chinkon_all_tiers_lineup.bbmodel", lineup, png_path, b64, [48.0, 30.0, 0], anim_len=12.0)
    print(f"chinkon_all_tiers_lineup: {len(lineup.elements)} cubes -> {lp.name}")

    # Render panoramic 1:1 lineup sheet
    q_all = collect_filtered_quads(lineup, hide_preview=False)
    pano = render_view(q_all, atlas_np, 8, 12, 1800, 760, (25, 200, 0), 500.0, "Chinkon Hanshou 1:1 Scale Lineup: Tier 1 -> Tier 2 -> Tier 3 -> Tier 4 -> Tier 5")
    pano.save(OUT / "preview_all_tiers_lineup.png")
    print("Saved: preview_all_tiers_lineup.png")


if __name__ == "__main__":
    main()
