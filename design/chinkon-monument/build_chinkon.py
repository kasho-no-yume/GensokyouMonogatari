"""Build a monument-scale Blockbench (.bbmodel, Bedrock/GeckoLib format) redesign
of `chinkon_hanshou_circle` (镇魂返照之仪) with 4 INTEGRATED pedestal slots
(`slot_0`..`slot_3` locator bones), catenary soul-binding chains, giant Bronze
Mirror of Reflection (返照古镜), hovering open Soul Tome (魂籍), cold soul-flames,
and stardust halo.
"""
import base64
import io
import json
import math
from pathlib import Path
from uuid import NAMESPACE_URL, uuid5

import numpy as np
from PIL import Image, ImageDraw

OUT = Path(__file__).resolve().parent
TEX_SIZE = 256


def uid(key: str) -> str:
    return str(uuid5(NAMESPACE_URL, f"gensokyou:chinkon_monument/{key}"))


def clamp_rgb(r, g, b, a=255):
    return (
        max(0, min(255, int(r))),
        max(0, min(255, int(g))),
        max(0, min(255, int(b))),
        max(0, min(255, int(a))),
    )


def hash2(x, y, seed=0):
    n = (x * 374761393 + y * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0


# =============================================================================
# 1. Custom 256x256 Pixel-Art Texture Atlas (Obsidian / Crimson / Bronze / Soul)
# =============================================================================

def build_texture_atlas() -> Image.Image:
    img = Image.new("RGBA", (TEX_SIZE, TEX_SIZE), (24, 20, 32, 255))
    px = img.load()

    # Tile 0: Amethyst Soul-Seal Floor (0..64, 0..64)
    cx, cy = 31.5, 31.5
    for y in range(64):
        for x in range(64):
            dx, dy = x - cx, y - cy
            r = math.hypot(dx, dy)
            ang = math.atan2(dy, dx)
            n = (hash2(x, y, 5) - 0.5) * 10
            outer_ring = abs(r - 27.5) < 1.3
            inner_ring = abs(r - 17.5) < 1.1
            core_ring = abs(r - 8.5) < 1.0
            spokes = (abs(math.sin(ang * 4.0)) < 0.08) and (8.5 < r < 27.5)
            runes = (abs(r - 22.5) < 1.8) and (math.sin(ang * 12.0) > 0.35)
            if outer_ring or inner_ring:
                c = (196 + n * 0.5, 158 + n * 0.5, 76 + n * 0.4)  # antique bronze seal ring
            elif core_ring or runes:
                c = (168 + n * 0.4, 96 + n * 0.4, 232 + n * 0.3)  # glowing amethyst runes
            elif spokes:
                c = (118 + n * 0.4, 72 + n * 0.4, 158 + n * 0.4)
            else:
                c = (30 + n, 25 + n, 42 + n)
            px[x, y] = clamp_rgb(*c)

    # Tile 1: Obsidian-Slate Carved Stone Side (64..96, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 13) - 0.5) * 12
            mortar = (y in (0, 15, 16, 31)) or (y < 16 and x in (0, 15, 16, 31)) or (y >= 16 and x in (7, 8, 23, 24))
            hi = (y in (1, 17)) or (y < 16 and x in (1, 17)) or (y >= 16 and x in (9, 25))
            if mortar:
                c = (18 + n * 0.4, 15 + n * 0.4, 26 + n * 0.4)
            elif hi:
                c = (60 + n, 52 + n, 76 + n)
            else:
                c = (40 + n, 34 + n, 54 + n)
            px[64 + x, y] = clamp_rgb(*c)

    # Tile 2: Obsidian-Slate Top (96..128, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 19) - 0.5) * 10
            if x in (0, 31) or y in (0, 31):
                c = (22, 18, 32)
            elif x in (1, 30) or y in (1, 30):
                c = (66 + n, 56 + n, 82 + n)
            else:
                c = (44 + n, 38 + n, 58 + n)
            px[96 + x, y] = clamp_rgb(*c)

    # Tile 3: Aged Ritual Bronze (128..160, 0..32)
    for y in range(32):
        for x in range(32):
            sheen = math.sin((x + y) * 0.24) * 16
            n = (hash2(x, y, 29) - 0.5) * 10
            if x in (0, 31) or y in (0, 31):
                c = (94, 68, 28)
            elif x in (1, 2) or y in (1, 2):
                c = (228, 194, 114)
            else:
                c = (182 + sheen + n, 142 + sheen * 0.8 + n, 68 + sheen * 0.4 + n)
            px[128 + x, y] = clamp_rgb(*c)

    # Tile 4: Deep Crimson-Wine Lacquer (160..192, 0..32)
    for y in range(32):
        for x in range(32):
            grain = math.sin(x * 0.7) * 7
            n = (hash2(x, y, 37) - 0.5) * 8
            if x in (0, 31) or y in (0, 31):
                c = (64, 16, 26)
            elif y in (1, 30):
                c = (188, 146, 72)  # gold pinstripe edge
            else:
                c = (128 + grain + n, 30 + grain * 0.3 + n, 44 + grain * 0.4 + n)
            px[160 + x, y] = clamp_rgb(*c)

    # Tile 5: Amethyst Binding Band (192..224, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 47) - 0.5) * 10
            if y < 4 or y >= 28:
                c = (186 + n, 148 + n, 72 + n)
            elif y in (4, 27):
                c = (78, 54, 24)
            else:
                if 12 <= y <= 19 and (x % 8) in (2, 3, 4, 5):
                    c = (184 + n * 0.4, 112 + n * 0.4, 248)
                else:
                    c = (32 + n * 0.4, 24 + n * 0.4, 48 + n * 0.5)
            px[192 + x, y] = clamp_rgb(*c)

    # Tile 6: Cold Soul-Flame Cyan (224..256, 0..32)
    for y in range(32):
        for x in range(32):
            d = math.hypot(x - 15.5, y - 15.5) / 17.0
            n = (hash2(x, y, 59) - 0.5) * 12
            glow = max(0.0, 1.0 - d * 0.65)
            c = (110 + 135 * glow + n * 0.4, 224 + 30 * glow + n * 0.2, 250)
            px[224 + x, y] = clamp_rgb(*c)

    # Tile 7: Hanshou Bronze Mirror Surface (64..128, 32..96) — 64x64 luminous silver-violet mirror!
    for y in range(64):
        for x in range(64):
            dx, dy = x - 31.5, y - 31.5
            r = math.hypot(dx, dy) / 31.0
            ang = math.atan2(dy, dx)
            sheen = math.sin((dx + dy) * 0.14) * 18
            halo = math.exp(-(r / 0.52) ** 2)
            ring = max(0.0, 1.0 - abs(r - 0.84) * 14.0)
            # Subtle 8-trigram / mirror sheen
            rr = 82 + 95 * halo + 55 * ring + sheen * 0.6
            gg = 92 + 125 * halo + 60 * ring + sheen * 0.7
            bb = 132 + 115 * halo + 78 * ring + sheen
            if hash2(x, y, 73) > 0.985 and r < 0.8:
                rr, gg, bb = 235, 248, 255
            px[64 + x, 32 + y] = clamp_rgb(rr, gg, bb)

    # Tile 8: Tome Parchment Page with Ink Script Columns (128..160, 32..64)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 89) - 0.5) * 8
            border = x in (0, 1, 30, 31) or y in (0, 1, 30, 31)
            ink = (4 <= y <= 27) and (x % 5 in (2, 3)) and (hash2(x // 2, y, 97) > 0.35)
            seal = (22 <= x <= 26) and (22 <= y <= 26)
            if border:
                c = (196 + n, 182 + n, 152 + n)
            elif seal:
                c = (168, 42, 48)  # vermilion seal stamp on parchment
            elif ink:
                c = (48 + n * 0.5, 40 + n * 0.5, 62 + n * 0.5)
            else:
                c = (236 + n, 226 + n, 202 + n)
            px[128 + x, 32 + y] = clamp_rgb(*c)

    # Tile 9: Purple Soul Banner with Gold Emblem (160..192, 32..64)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 107) - 0.5) * 8
            gold_edge = x in (0, 1, 30, 31) or y in (0, 1, 29, 30, 31)
            diamond = abs(x - 15.5) + abs(y - 14.5) < 6.5 and abs(x - 15.5) + abs(y - 14.5) > 3.5
            if gold_edge or diamond:
                c = (206 + n, 170 + n, 82 + n)
            else:
                c = (74 + n, 38 + n, 114 + n)
            px[160 + x, 32 + y] = clamp_rgb(*c)

    # Tile 10: Glowing Amethyst Crystal Core (192..224, 32..64)
    for y in range(32):
        for x in range(32):
            d = math.hypot(x - 15.5, y - 15.5) / 18.0
            facet = ((x + y) // 5 + (x - y) // 7) % 2 * 18
            c = (168 + (1 - d) * 62 - facet * 0.4, 86 + (1 - d) * 76 - facet * 0.3, 232 + (1 - d) * 22)
            px[192 + x, 32 + y] = clamp_rgb(*c)

    # Tile 11: Dark Iron-Bronze Chain Metal (224..256, 32..64)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 127) - 0.5) * 14
            hi = (x + y) % 8 < 2
            c = (158 + n, 126 + n, 68 + n) if hi else (88 + n, 68 + n, 40 + n)
            px[224 + x, 32 + y] = clamp_rgb(*c)

    return img


UV = {
    "seal_floor": [0, 0, 64, 64],
    "stone_side": [64, 0, 96, 32],
    "stone_top":  [96, 0, 128, 32],
    "bronze":     [128, 0, 160, 32],
    "crimson":    [160, 0, 192, 32],
    "amethyst_band": [192, 0, 224, 32],
    "soul_flame": [224, 0, 256, 32],
    "mirror":     [64, 32, 128, 96],
    "parchment":  [128, 32, 160, 64],
    "banner":     [160, 32, 192, 64],
    "amethyst":   [192, 32, 224, 64],
    "chain":      [224, 32, 256, 64],
}


# =============================================================================
# 2. Bedrock / GeckoLib Scene Builder
# =============================================================================

class ModelBuilder:
    def __init__(self, name: str):
        self.name = name
        self.elements = []
        self.outliner = []
        self.group_stack = []
        self._counter = 0

    def push_group(self, name: str, origin=(0.0, 0.0, 0.0), rotation=(0.0, 0.0, 0.0)):
        g = {
            "name": name,
            "origin": [round(float(v), 4) for v in origin],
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
        sx, sy, sz = size
        frm = [round(cx - sx / 2.0, 4), round(cy - sy / 2.0, 4), round(cz - sz / 2.0, 4)]
        to = [round(cx + sx / 2.0, 4), round(cy + sy / 2.0, 4), round(cz + sz / 2.0, 4)]
        org = [round(float(v), 4) for v in (origin if origin is not None else center)]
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


def add_chain(m: ModelBuilder, prefix: str, p0, p1, links=10, sag=3.2):
    """Add a sagging catenary bronze soul-chain built from alternating rotated link cubes."""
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
        w, h = (1.35, 0.72) if (i % 2 == 0) else (0.72, 1.35)
        m.cube(
            f"{prefix}_link_{i}",
            (x, y, z),
            (w, h, seg_len),
            "chain",
            "bronze",
            rotation=(pitch, yaw, 0.0),
        )


def build_chinkon_model() -> ModelBuilder:
    m = ModelBuilder("chinkon_hanshou_monument")
    m.push_group("root", origin=(0, 0, 0))

    # -------------------------------------------------------------------------
    # A. Octagonal Obsidian-Slate Soul-Sealing Dais (3x3 = 48x48, Y: 0..7)
    #    Each crossed slab has a distinct thickness (-0.08 step) so NO two top
    #    or bottom faces are ever coplanar -> zero OpenGL z-fighting!
    # -------------------------------------------------------------------------
    m.push_group("base_plinth", origin=(0, 0, 0))
    lo_slabs = [
        ("dais_lo_a_0", (46.0, 3.50, 19.1), 0),
        ("dais_lo_b_0", (19.1, 3.42, 46.0), 0),
        ("dais_lo_a_1", (46.0, 3.34, 19.1), 45),
        ("dais_lo_b_1", (19.1, 3.26, 46.0), 45),
    ]
    for name, sz, ry in lo_slabs:
        m.cube(name, (0, 1.75, 0), sz, "stone_side", "stone_top", rotation=(0, ry, 0))
    hi_slabs = [
        ("dais_hi_a_0", (39.0, 3.00, 16.2), 0),
        ("dais_hi_b_0", (16.2, 2.92, 39.0), 0),
        ("dais_hi_a_1", (39.0, 2.84, 16.2), 45),
        ("dais_hi_b_1", (16.2, 2.76, 39.0), 45),
    ]
    for name, sz, ry in hi_slabs:
        m.cube(name, (0, 5.0, 0), sz, "stone_side", "stone_top", rotation=(0, ry, 0))
    # Amethyst-bronze sealing collar band around upper dais
    for i in range(8):
        ang = i * 45.0
        rad = math.radians(ang)
        m.cube(f"dais_seal_band_{i}", (math.sin(rad) * 19.6, 5.0, math.cos(rad) * 19.6), (15.8, 1.8, 0.8), "amethyst_band", "bronze", rotation=(0, ang, 0))
    # Glowing inlaid purple-and-bronze sealing circle on altar floor (Y = 6.55)
    m.cube("floor_seal_disc", (0, 6.55, 0), (26.0, 0.16, 26.0), "seal_floor", "seal_floor", rotation=(0, 0, 0))
    # Front ritual approach steps (+Z)
    m.cube("front_step_lo", (0, 1.4, 23.0), (12.6, 2.8, 3.0), "stone_side", "stone_top")
    m.cube("front_step_hi", (0, 4.2, 20.4), (10.6, 2.8, 2.6), "stone_side", "stone_top")
    m.pop_group()  # base_plinth

    # -------------------------------------------------------------------------
    # B. FOUR INTEGRATED PEDESTAL TRAYS (镇魂供案) + `slot_0`..`slot_3` LOCATORS!
    #    Positioned at (±16, 0, ±16) — matching 3x3 corner proxy blocks!
    # -------------------------------------------------------------------------
    m.push_group("integrated_pedestals", origin=(0, 0, 0))
    ped_coords = [(-16.0, 16.0), (16.0, 16.0), (16.0, -16.0), (-16.0, -16.0)]
    tome_center = (0.0, 25.5, 2.5)
    for pi, (px, pz) in enumerate(ped_coords):
        m.push_group(f"pedestal_{pi}", origin=(px, 3.5, pz))
        # Carved obsidian-slate flared pedestal column
        m.cube(f"ped_base_{pi}", (px, 5.0, pz), (7.6, 3.0, 7.6), "stone_side", "stone_top")
        m.cube(f"ped_shaft_{pi}", (px, 9.6, pz), (4.6, 6.4, 4.6), "stone_side", "stone_top")
        m.cube(f"ped_crimson_band_{pi}", (px, 11.4, pz), (5.2, 1.6, 5.2), "crimson", "bronze")
        # Bronze offering dish (青铜承盘)
        m.cube(f"ped_dish_lo_{pi}", (px, 13.5, pz), (7.0, 1.4, 7.0), "bronze", "bronze")
        m.cube(f"ped_dish_rim_{pi}", (px, 14.6, pz), (8.2, 1.0, 8.2), "bronze", "bronze", rotation=(0, 45, 0))
        # Glowing amethyst seal seat in center of tray
        m.cube(f"ped_seat_{pi}", (px, 15.1, pz), (4.2, 0.5, 4.2), "amethyst", "amethyst", rotation=(0, 45, 0))
        # 4 upturned bronze lotus-claws cradling the offered item!
        for ci in range(4):
            ca = ci * 90.0 + 45.0
            cr = math.radians(ca)
            m.cube(
                f"ped_claw_{pi}_{ci}",
                (px + math.sin(cr) * 3.8, 16.4, pz + math.cos(cr) * 3.8),
                (1.1, 2.8, 1.1),
                "bronze",
                "bronze",
                rotation=(-22, ca, 0),
            )
        # === NAMED LOCATOR BONE FOR GECKOLIB ITEM RENDERING ===
        # Code reads bone `slot_0`..`slot_3` world transform to render offered ItemStack!
        m.push_group(f"slot_{pi}", origin=(px, 19.6, pz))
        # Small toggleable preview spirit-token so artist sees exact floating item height in Blockbench
        m.cube(
            f"preview_item_{pi}",
            (px, 19.6, pz),
            (2.8, 2.8, 2.8),
            "amethyst" if pi % 2 == 0 else "soul_flame",
            "soul_flame",
            rotation=(45, 45, 0),
        )
        m.pop_group()  # slot_i
        m.pop_group()  # pedestal_i

        # Catenary bronze soul-binding chain linking each pedestal dish up to the floating Tome!
        dx, dz = tome_center[0] - px, tome_center[2] - pz
        dist = math.hypot(dx, dz)
        start_pt = (px + dx / dist * 3.2, 14.8, pz + dz / dist * 3.2)
        end_pt = (tome_center[0] - dx / dist * 5.2, tome_center[1] - 0.6, tome_center[2] - dz / dist * 5.2)
        add_chain(m, f"ped_chain_{pi}", start_pt, end_pt, links=10, sag=2.4)
    m.pop_group()  # integrated_pedestals

    # -------------------------------------------------------------------------
    # C. Four Cold Soul-Flame Brazier Standards & Hanging Banners (N/S/E/W-ish)
    # -------------------------------------------------------------------------
    m.push_group("cold_flame_braziers", origin=(0, 3.5, 0))
    # Flank the left & right sides cleanly so front approach & back mirror stay unobstructed
    lamp_coords = [(-20.5, 4.5), (20.5, 4.5), (-20.5, -5.5), (20.5, -5.5)]
    for li, (lx, lz) in enumerate(lamp_coords):
        h_extra = 6.0 if lz < 0 else 0.0
        top_y = 24.0 + h_extra
        m.cube(f"lamp_foot_{li}", (lx, 5.2, lz), (4.4, 3.4, 4.4), "stone_side", "stone_top")
        m.cube(f"lamp_post_{li}", (lx, 5.2 + (top_y - 5.2) * 0.5, lz), (2.2, top_y - 5.2, 2.2), "crimson", "bronze")
        m.cube(f"lamp_bowl_{li}", (lx, top_y + 0.8, lz), (4.8, 1.8, 4.8), "bronze", "bronze", rotation=(0, 45, 0))
        # Hanging purple soul banner (引魂幡) below rear standards
        if lz < 0:
            side = -1 if lx < 0 else 1
            m.cube(f"banner_arm_{li}", (lx + side * 2.2, top_y - 3.0, lz), (4.2, 0.9, 0.9), "bronze", "bronze")
            m.push_group(f"banner_sway_{li}", origin=(lx + side * 3.6, top_y - 3.2, lz))
            m.cube(f"banner_cloth_{li}", (lx + side * 3.6, top_y - 9.2, lz), (0.5, 11.2, 3.8), "banner", "bronze")
            m.cube(f"banner_tassel_{li}", (lx + side * 3.6, top_y - 15.4, lz), (0.6, 1.4, 3.8), "bronze", "bronze")
            m.pop_group()
        # Animatable cold soul-flame crystal tongue
        m.push_group(f"cold_flame_{li}", origin=(lx, top_y + 1.8, lz))
        m.cube(f"flame_core_{li}", (lx, top_y + 3.4, lz), (2.4, 3.8, 2.4), "soul_flame", "soul_flame", rotation=(0, 45, 0))
        m.cube(f"flame_tip_{li}", (lx, top_y + 5.8, lz), (1.3, 2.4, 1.3), "soul_flame", "soul_flame", rotation=(12, 20, -10))
        m.pop_group()
    m.pop_group()  # cold_flame_braziers

    # -------------------------------------------------------------------------
    # D. Grand Bronze Mirror of Reflection (返照古镜, centered at (0, 44, -10.5))
    # -------------------------------------------------------------------------
    mirror_cy = 44.0
    mirror_cz = -10.5
    mirror_r = 16.8
    m.push_group("hanshou_mirror", origin=(0, 6.5, mirror_cz))
    # Heavy carved mirror stand (镜台) & twin crimson-lacquer support pillars
    m.cube("mirror_pedestal", (0, 9.5, mirror_cz), (26.0, 6.0, 8.2), "stone_side", "stone_top")
    m.cube("mirror_pedestal_trim", (0, 12.8, mirror_cz), (27.2, 1.1, 9.0), "bronze", "bronze")
    for side in (-1, 1):
        m.cube(f"mirror_pillar_{side}", (side * 11.5, 22.5, mirror_cz), (3.4, 21.0, 3.8), "crimson", "bronze")
        m.cube(f"mirror_bracket_{side}", (side * 11.5, 31.8, mirror_cz), (4.6, 2.4, 5.2), "bronze", "bronze")
    # Central bronze mirror stem (镜柄)
    m.cube("mirror_stem", (0, 20.5, mirror_cz), (5.2, 16.0, 4.2), "bronze", "bronze")
    m.cube("mirror_stem_band", (0, 21.0, mirror_cz), (6.0, 3.2, 4.8), "amethyst_band", "bronze")

    # 16-sided ornate outer antique-bronze mirror rim (外镜郭)
    for i in range(16):
        ang = i * 22.5
        rad = math.radians(ang)
        m.cube(
            f"mirror_rim_{i}",
            (math.sin(rad) * mirror_r, mirror_cy + math.cos(rad) * mirror_r, mirror_cz),
            (7.1, 2.8, 3.2),
            "bronze",
            "bronze",
            rotation=(0, 0, -ang),
        )
    # Inner amethyst-inlaid ring (内紫晶郭)
    for i in range(12):
        ang = i * 30.0
        rad = math.radians(ang)
        m.cube(
            f"mirror_in_{i}",
            (math.sin(rad) * 14.3, mirror_cy + math.cos(rad) * 14.3, mirror_cz + 0.3),
            (7.8, 1.2, 2.2),
            "amethyst_band",
            "bronze",
            rotation=(0, 0, -ang),
        )
    # 8 glowing pale-cyan warding studs (镜郭八方辟邪钉)
    for i in range(8):
        ang = i * 45.0
        rad = math.radians(ang)
        m.cube(
            f"mirror_stud_{i}",
            (math.sin(rad) * (mirror_r + 1.5), mirror_cy + math.cos(rad) * (mirror_r + 1.5), mirror_cz + 0.8),
            (2.2, 2.2, 1.8),
            "soul_flame",
            "soul_flame",
            rotation=(0, 0, -ang + 45),
        )
    # Luminous octagonal Bronze Mirror Surface (stepped Z thickness -> zero z-fighting)
    for wi, wrz in enumerate((0, 45, 90, 135)):
        m.cube(
            f"mirror_face_{wi}",
            (0, mirror_cy, mirror_cz),
            (26.8, 11.1, 1.00 - wi * 0.08),
            "mirror",
            "mirror",
            rotation=(0, 0, wrz),
        )
    m.cube("mirror_face_core_front", (0, mirror_cy, mirror_cz + 0.56), (19.0, 19.0, 0.08), "mirror", "mirror")
    m.cube("mirror_face_core_back", (0, mirror_cy, mirror_cz - 0.56), (19.0, 19.0, 0.08), "mirror", "mirror")

    # Top Gilded Soul-Bell Crown (镇魂铃冠, Y = 62..72)
    m.cube("crown_base", (0, 62.8, mirror_cz), (8.2, 2.2, 3.8), "bronze", "bronze")
    m.cube("crown_bell", (0, 66.2, mirror_cz), (5.0, 4.8, 5.0), "bronze", "bronze", rotation=(0, 45, 0))
    m.cube("crown_jewel", (0, 70.4, mirror_cz), (2.8, 2.8, 2.8), "soul_flame", "soul_flame", rotation=(45, 45, 0))
    for side in (-1, 1):
        m.cube(
            f"crown_horn_{side}",
            (side * 6.8, 65.4, mirror_cz),
            (6.4, 1.6, 1.8),
            "bronze",
            "bronze",
            rotation=(0, 0, side * 34),
        )
    # Upper restraining chains anchoring the Mirror Crown down toward the Tome aura
    add_chain(m, "mirror_chain_l", (-13.0, 52.0, mirror_cz + 1.5), (-5.2, 31.5, 2.5), links=9, sag=2.0)
    add_chain(m, "mirror_chain_r", (13.0, 52.0, mirror_cz + 1.5), (5.2, 31.5, 2.5), links=9, sag=2.0)
    m.pop_group()  # hanshou_mirror

    # -------------------------------------------------------------------------
    # E. Hovering Open Tome of Bound Souls (展卷魂籍) + Rising Spirit Orb
    # -------------------------------------------------------------------------
    tx, ty, tz = tome_center
    m.push_group("bound_tome", origin=(tx, ty, tz), rotation=(18.0, 0.0, 0.0))
    # Golden spine
    m.cube("tome_spine", (tx, ty, tz), (1.6, 1.8, 12.2), "bronze", "bronze")
    # Open left & right crimson covers + aged parchment page blocks
    for side in (-1, 1):
        m.cube(
            f"tome_cover_{side}",
            (tx + side * 4.6, ty + 0.5, tz),
            (8.2, 1.1, 12.4),
            "crimson",
            "crimson",
            rotation=(0, 0, side * 14),
        )
        m.cube(
            f"tome_pages_{side}",
            (tx + side * 4.4, ty + 1.3, tz),
            (7.4, 1.0, 11.4),
            "parchment",
            "parchment",
            rotation=(0, 0, side * 14),
        )
    # Rising bound spirit core hovering just above the open pages!
    m.cube("soul_orb_a", (tx, ty + 6.8, tz - 0.5), (4.4, 4.4, 4.4), "amethyst", "amethyst", rotation=(45, 45, 0))
    m.cube("soul_orb_b", (tx, ty + 6.8, tz - 0.5), (3.4, 3.4, 3.4), "soul_flame", "soul_flame", rotation=(0, 45, 45))
    m.pop_group()  # bound_tome

    # -------------------------------------------------------------------------
    # F. Orbiting Stardust Halo (残魂星屑, centered at (0, 35, 1))
    # -------------------------------------------------------------------------
    m.push_group("stardust_ring", origin=(0, 35.0, 1.0), rotation=(14.0, 0.0, -10.0))
    for i in range(8):
        ang = i * 45.0
        rad = math.radians(ang)
        r = 12.5 + (i % 2) * 2.5
        sy = 35.0 + ((i % 3) - 1) * 3.8
        m.cube(
            f"stardust_{i}",
            (math.sin(rad) * r, sy, 1.0 + math.cos(rad) * r),
            (1.6, 1.6, 1.6),
            "soul_flame" if i % 2 == 0 else "amethyst",
            "soul_flame",
            rotation=(45, ang, 45),
        )
    m.pop_group()  # stardust_ring

    m.pop_group()  # root
    return m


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


def export_bbmodel(m: ModelBuilder, atlas: Image.Image) -> Path:
    png_path = OUT / "chinkon_hanshou_atlas.png"
    atlas.save(png_path)
    buf = io.BytesIO()
    atlas.save(buf, format="PNG")
    b64 = base64.b64encode(buf.getvalue()).decode("ascii")

    bones = collect_bone_uuids(m.outliner)
    animators = {
        bones["bound_tome"]: {
            "name": "bound_tome",
            "type": "bone",
            "keyframes": [
                kf("position", 0.0, 0, 0, 0, "bt_p0"),
                kf("position", 3.0, 0, 2.0, 0, "bt_p1"),
                kf("position", 6.0, 0, 0, 0, "bt_p2"),
            ],
        },
        bones["stardust_ring"]: {
            "name": "stardust_ring",
            "type": "bone",
            "keyframes": [
                kf("rotation", 0.0, 0, 0, 0, "sd_r0"),
                kf("rotation", 6.0, 0, 360, 0, "sd_r1"),
            ],
        },
    }
    # Animate all 4 integrated pedestal locator slots (gentle float + spin!)
    for i in range(4):
        animators[bones[f"slot_{i}"]] = {
            "name": f"slot_{i}",
            "type": "bone",
            "keyframes": [
                kf("position", 0.0, 0, 0, 0, f"sl{i}_p0"),
                kf("position", 3.0, 0, 1.4, 0, f"sl{i}_p1"),
                kf("position", 6.0, 0, 0, 0, f"sl{i}_p2"),
                kf("rotation", 0.0, 0, 0, 0, f"sl{i}_r0"),
                kf("rotation", 6.0, 0, 360, 0, f"sl{i}_r1"),
            ],
        }
        animators[bones[f"cold_flame_{i}"]] = {
            "name": f"cold_flame_{i}",
            "type": "bone",
            "keyframes": [
                kf("scale", 0.0, 1.0, 1.0, 1.0, f"cf{i}_s0"),
                kf("scale", 1.5, 0.92, 1.15, 0.92, f"cf{i}_s1"),
                kf("scale", 3.0, 1.05, 0.94, 1.05, f"cf{i}_s2"),
                kf("scale", 4.5, 0.95, 1.12, 0.95, f"cf{i}_s3"),
                kf("scale", 6.0, 1.0, 1.0, 1.0, f"cf{i}_s4"),
            ],
        }
    for bi in (2, 3):
        animators[bones[f"banner_sway_{bi}"]] = {
            "name": f"banner_sway_{bi}",
            "type": "bone",
            "keyframes": [
                kf("rotation", 0.0, 0, 0, 0, f"bn{bi}_r0"),
                kf("rotation", 1.5, 0, 0, 5, f"bn{bi}_r1"),
                kf("rotation", 4.5, 0, 0, -5, f"bn{bi}_r2"),
                kf("rotation", 6.0, 0, 0, 0, f"bn{bi}_r3"),
            ],
        }

    doc = {
        "meta": {"format_version": "4.10", "model_format": "bedrock", "box_uv": False},
        "name": m.name,
        "model_identifier": f"geometry.{m.name}",
        "visible_box": [3.5, 5.0, 0],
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
                "uuid": uid("tex/atlas"),
                "source": "data:image/png;base64," + b64,
            }
        ],
        "animations": [
            {
                "uuid": uid("anim/idle"),
                "name": "idle",
                "loop": "loop",
                "override": False,
                "length": 6.0,
                "snapping": 24,
                "selected": True,
                "animators": animators,
            }
        ],
    }
    bb_path = OUT / "chinkon_hanshou_monument.bbmodel"
    bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    return bb_path


# =============================================================================
# 3. 4-View Visual Verification Renderer
# =============================================================================

def rot_matrix_zyx(rx_deg, ry_deg, rz_deg):
    rx, ry, rz = map(math.radians, (rx_deg, ry_deg, rz_deg))
    cx, sx = math.cos(rx), math.sin(rx)
    cy, sy = math.cos(ry), math.sin(ry)
    cz, sz = math.cos(rz), math.sin(rz)
    Rx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
    Ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    Rz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])
    return Rz @ Ry @ Rx


def collect_world_quads(m: ModelBuilder):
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


def render_view(quads, atlas_np, yaw_deg, pitch_deg, size=480, title=""):
    img = Image.new("RGB", (size, size), (14, 11, 22))
    draw = ImageDraw.Draw(img)
    yaw, pitch = math.radians(yaw_deg), math.radians(pitch_deg)
    cy, sy = math.cos(yaw), math.sin(yaw)
    cp, sp = math.cos(pitch), math.sin(pitch)
    cam_dir = np.array([sy * cp, sp, cy * cp])
    right = np.array([cy, 0.0, -sy])
    up = np.cross(cam_dir, right)
    up /= np.linalg.norm(up)

    center = np.array([0.0, 34.0, 0.0])
    scale = size / 88.0
    light = np.array([0.45, 0.82, 0.52])
    light /= np.linalg.norm(light)

    polys = []
    for pts, uv in quads:
        rel = pts - center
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
        scr = [(size * 0.5 + cam_x[k] * scale, size * 0.54 - cam_y[k] * scale) for k in range(4)]
        polys.append((float(cam_z.mean()), scr, rgb))

    polys.sort(key=lambda item: item[0])
    for _, scr, rgb in polys:
        draw.polygon(scr, fill=rgb, outline=tuple(max(0, v - 16) for v in rgb))
    if title:
        draw.text((12, 10), title, fill=(230, 222, 245))
    return img


def main():
    atlas = build_texture_atlas()
    m = build_chinkon_model()
    bb_path = export_bbmodel(m, atlas)
    quads = collect_world_quads(m)
    atlas_np = np.array(atlas)

    v1 = render_view(quads, atlas_np, 30, 22, title="3/4 Hero View (4 Integrated Pedestals)")
    v2 = render_view(quads, atlas_np, 0, 8, title="Front Elevation")
    v3 = render_view(quads, atlas_np, 90, 8, title="Side Elevation")
    v4 = render_view(quads, atlas_np, 22, 72, title="Top-Down View (Slot Layout)")

    sheet = Image.new("RGB", (960, 960), (10, 8, 16))
    sheet.paste(v1, (0, 0))
    sheet.paste(v2, (480, 0))
    sheet.paste(v3, (0, 480))
    sheet.paste(v4, (480, 480))
    preview_path = OUT / "preview_4view.png"
    sheet.save(preview_path)
    print(f"Elements: {len(m.elements)}")
    print(f"Saved: {bb_path}")
    print(f"Preview: {preview_path}")


if __name__ == "__main__":
    main()
