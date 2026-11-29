"""Build the complete 4-tier standalone Blockbench progression (Bedrock/GeckoLib format)
for `tsukikage_circle` (月影水镜):
  - Tier 0 (1x1): 汲月石钵 (Tsukubai stone water basin with bamboo spout & ladle)
  - Tier 1 (2x2): 映月轩亭 (Square moon-viewing shrine pavilion with circular skylight & wind chime)
  - Tier 2 (3x3): 月影水镜坛 (Octagonal water-mirror altar with torii, giant crescent & astrolabe)
  - Tier 3 (5x5): 广寒天轮仪 (Grand moated lunar sanctuary with vertical mirror, 8-phase wheel & canopy)
  - Lineup: All 4 tiers side-by-side at true 1:1 scale in a single .bbmodel + visual preview sheet.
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
    return str(uuid5(NAMESPACE_URL, f"gensokyou:tsukikage_tiers/{key}"))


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
# 1. Shared 256x256 Pixel-Art Texture Atlas
# =============================================================================

def build_texture_atlas() -> Image.Image:
    img = Image.new("RGBA", (TEX_SIZE, TEX_SIZE), (24, 28, 40, 255))
    px = img.load()

    # Tile 0: Water-Mirror Surface (0..64, 0..64)
    cx, cy = 31.5, 31.5
    for y in range(64):
        for x in range(64):
            dx, dy = x - cx, y - cy
            r = math.hypot(dx, dy) / 32.0
            ripple = math.sin(r * 26.0) * 0.5 + 0.5
            ring_glow = (
                max(0.0, 1.0 - abs(r - 0.52) * 14.0) * 0.25
                + max(0.0, 1.0 - abs(r - 0.78) * 16.0) * 0.18
            )
            mr = math.hypot(x - 31.5, y - 31.5)
            moon_disc = max(0.0, 1.0 - mr / 11.5)
            moon_halo = math.exp(-(mr / 18.0) ** 2) * 0.55
            cr = math.hypot(x - 35.0, y - 28.0)
            crescent_mask = 1.0 if cr > 9.0 else max(0.35, (cr / 9.0) ** 2)

            base_r = 16 + 35 * (1.0 - min(1.0, r)) + 16 * ripple * (1.0 - r * 0.5)
            base_g = 36 + 75 * (1.0 - min(1.0, r)) + 26 * ripple * (1.0 - r * 0.5)
            base_b = 68 + 95 * (1.0 - min(1.0, r)) + 34 * ripple * (1.0 - r * 0.4)
            glow = moon_halo + ring_glow + (moon_disc ** 1.3) * 0.95 * crescent_mask
            rr, gg, bb = base_r + glow * 195, base_g + glow * 215, base_b + glow * 225
            if hash2(x, y, 7) > 0.985 and 0.38 < r < 0.92:
                rr, gg, bb = 225, 245, 255
            px[x, y] = clamp_rgb(rr, gg, bb)

    # Tile 1: Carved Moonlit Slate Side (64..96, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 11) - 0.5) * 14
            mortar = (y in (0, 15, 16, 31)) or (y < 16 and x in (0, 15, 16, 31)) or (y >= 16 and x in (7, 8, 23, 24))
            bevel = (y in (1, 17)) or (y < 16 and x in (1, 17)) or (y >= 16 and x in (9, 25))
            if mortar:
                c = (24 + n * 0.4, 28 + n * 0.4, 40 + n * 0.5)
            elif bevel:
                c = (68 + n, 76 + n, 98 + n)
            else:
                c = (48 + n, 54 + n, 72 + n)
            px[64 + x, y] = clamp_rgb(*c)

    # Tile 2: Carved Moonlit Slate Top (96..128, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 23) - 0.5) * 12
            border = x in (0, 31) or y in (0, 31)
            inner = x in (1, 30) or y in (1, 30)
            ring = abs(math.hypot(x - 15.5, y - 15.5) - 10.5) < 0.85
            if border:
                c = (28, 33, 46)
            elif ring:
                c = (84 + n * 0.5, 96 + n * 0.5, 122 + n * 0.5)
            elif inner:
                c = (68 + n, 76 + n, 98 + n)
            else:
                c = (50 + n, 56 + n, 74 + n)
            px[96 + x, y] = clamp_rgb(*c)

    # Tile 3: Rune-Carved Gold Trim Band (128..160, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 31) - 0.5) * 10
            if y in (0, 1, 30, 31):
                c = (140 + n, 104 + n * 0.8, 42 + n * 0.5)
            elif y in (2, 3, 28, 29):
                c = (232 + n, 198 + n * 0.8, 102 + n * 0.5)
            elif y in (4, 27):
                c = (176 + n, 134 + n * 0.8, 56 + n * 0.5)
            else:
                c = (24 + n * 0.4, 30 + n * 0.4, 50 + n * 0.5)
                if 13 <= y <= 18 and (x % 8) in (3, 4):
                    c = (150, 230, 255)
                elif y in (10, 21) and (x % 8) in (1, 2, 5, 6):
                    c = (206, 170, 82)
            px[128 + x, y] = clamp_rgb(*c)

    # Tile 4: Midnight Indigo Lacquer Wood (160..192, 0..32)
    for y in range(32):
        for x in range(32):
            grain = math.sin(x * 0.9 + hash2(x, y // 4, 41) * 1.5) * 6
            n = (hash2(x, y, 43) - 0.5) * 6
            edge = -10 if x in (0, 31) else (8 if x in (1, 2) else 0)
            c = (28 + grain * 0.5 + n + edge * 0.5, 39 + grain * 0.7 + n + edge * 0.6, 70 + grain + n + edge)
            px[160 + x, y] = clamp_rgb(*c)

    # Tile 5: Antique Moon-Gold Metal (192..224, 0..32)
    for y in range(32):
        for x in range(32):
            sheen = math.sin((x + y) * 0.22) * 16
            n = (hash2(x, y, 53) - 0.5) * 10
            if x in (0, 31) or y in (0, 31):
                c = (132, 96, 38)
            elif x in (1, 2) or y in (1, 2):
                c = (248, 226, 146)
            else:
                c = (212 + sheen + n, 176 + sheen * 0.85 + n, 88 + sheen * 0.5 + n)
            px[192 + x, y] = clamp_rgb(*c)

    # Tile 6: Vermilion Ritual Lacquer & Gold Collar (224..256, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 61) - 0.5) * 8
            if y in (0, 1, 30, 31):
                c = (224 + n, 186 + n, 92 + n)
            elif y in (2, 29):
                c = (112, 26, 30)
            else:
                shade = math.sin(x * 0.25) * 10
                c = (176 + shade + n, 44 + shade * 0.3 + n * 0.5, 48 + shade * 0.3 + n * 0.5)
            px[224 + x, y] = clamp_rgb(*c)

    # Tile 7: Lantern Shoji Firebox (64..96, 32..64)
    for y in range(32):
        for x in range(32):
            frame = x < 3 or x >= 29 or y < 3 or y >= 29 or x in (15, 16) or y in (11, 20)
            if frame:
                n = (hash2(x, y, 71) - 0.5) * 8
                c = (36 + n, 42 + n, 58 + n)
            else:
                d = math.hypot(x - 15.5, y - 15.5) / 14.0
                glow = max(0.0, 1.0 - d * 0.55)
                c = (195 + 58 * glow, 232 + 22 * glow, 240 + 15 * glow)
            px[64 + x, 32 + y] = clamp_rgb(*c)

    # Tile 8: Pagoda Roof Tile Kawara (96..128, 32..64)
    for y in range(32):
        for x in range(32):
            rib = math.sin(x * math.pi / 4.0) * 14
            row_step = -14 if (y % 8 == 0) else (8 if (y % 8 == 1) else 0)
            n = (hash2(x, y, 83) - 0.5) * 8
            c = (32 + rib * 0.5 + row_step * 0.5 + n, 44 + rib * 0.65 + row_step * 0.6 + n, 74 + rib + row_step + n)
            px[96 + x, 32 + y] = clamp_rgb(*c)

    # Tile 9: Luminous Moon Crystal (128..160, 32..64)
    for y in range(32):
        for x in range(32):
            d = math.hypot(x - 15.5, y - 15.5) / 18.0
            facet = ((x + y) // 6 + (x - y) // 8) % 2 * 14
            c = (205 + (1.0 - d) * 48 - facet * 0.5, 240 + (1.0 - d) * 15 - facet * 0.2, 252)
            if x in (0, 31) or y in (0, 31):
                c = (145, 212, 240)
            px[128 + x, 32 + y] = clamp_rgb(*c)

    # Tile 10: Shimenawa Braided Hemp (160..192, 32..64)
    for y in range(32):
        for x in range(32):
            twist = math.sin((x + y * 1.4) * 0.75) * 22
            n = (hash2(x, y, 101) - 0.5) * 12
            c = (196 + twist + n, 168 + twist * 0.85 + n, 106 + twist * 0.6 + n)
            px[160 + x, 32 + y] = clamp_rgb(*c)

    # Tile 11: Sacred White Shide Paper (192..224, 32..64)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 113) - 0.5) * 6
            fold = -12 if y in (10, 21) else (6 if y in (11, 22) else 0)
            border = -16 if (x in (0, 31) or y in (0, 31)) else 0
            c = (242 + fold + border + n, 238 + fold + border + n, 228 + fold + border + n)
            if 13 <= x <= 18 and 4 <= y <= 7:
                c = (188, 52, 54)
            px[192 + x, 32 + y] = clamp_rgb(*c)

    # Tile 12a/b: Lotus Pad & Lotus Blossom (224..256, 32..64)
    for y in range(32):
        for x in range(16):
            n = (hash2(x, y, 127) - 0.5) * 10
            vein = 14 if (abs(x - 8) <= 1 or abs(y - 16) <= 1) else 0
            c = (38 + vein * 0.5 + n, 108 + vein + n, 94 + vein * 0.8 + n)
            px[224 + x, 32 + y] = clamp_rgb(*c)
        for x in range(16):
            t = y / 31.0
            n = (hash2(x, y, 131) - 0.5) * 6
            c = (232 + 20 * (1 - t) + n, 188 + 56 * (1 - t) + n, 208 + 44 * (1 - t) + n)
            px[240 + x, 32 + y] = clamp_rgb(*c)

    # Tile 13: Gold-Inlaid Crescent Blade (0..64, 64..96)
    for y in range(32):
        for x in range(64):
            n = (hash2(x, y, 139) - 0.5) * 8
            if y < 5 or y >= 27:
                sheen = math.sin(x * 0.2) * 14
                c = (228 + sheen + n, 192 + sheen * 0.8 + n, 96 + sheen * 0.4 + n)
            elif y in (5, 26):
                c = (130, 96, 36)
            elif 12 <= y <= 19:
                c = (165 + n, 232 + n, 252)
            else:
                c = (28 + n, 38 + n, 68 + n)
            px[x, 64 + y] = clamp_rgb(*c)

    # Tile 14: Bamboo Culm (64..96, 64..96) — for Tier 0 Tsukubai spout & ladle
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 151) - 0.5) * 10
            node = y in (10, 11, 22, 23)
            node_hi = y in (12, 24)
            grain = math.sin(x * 0.7) * 8
            if node:
                c = (56 + n, 82 + n, 44 + n)
            elif node_hi:
                c = (128 + n, 166 + n, 96 + n)
            else:
                c = (86 + grain * 0.5 + n, 130 + grain * 0.8 + n, 72 + grain * 0.4 + n)
            px[64 + x, 64 + y] = clamp_rgb(*c)

    # Tile 15: Vertical Celestial Water-Mirror (96..160, 64..128) — for Tier 3 Portal Mirror
    for y in range(64):
        for x in range(64):
            dx, dy = x - 31.5, y - 31.5
            r = math.hypot(dx, dy) / 31.0
            ang = math.atan2(dy, dx)
            swirl = math.sin(r * 20.0 - ang * 2.0) * 0.5 + 0.5
            rim = max(0.0, 1.0 - abs(r - 0.88) * 12.0)
            core = math.exp(-(r / 0.45) ** 2)
            rr = 28 + 115 * core + 70 * rim + 24 * swirl * (1.0 - min(1.0, r))
            gg = 68 + 150 * core + 95 * rim + 42 * swirl * (1.0 - min(1.0, r))
            bb = 118 + 135 * core + 100 * rim + 56 * swirl * (1.0 - min(1.0, r))
            if hash2(x, y, 163) > 0.982 and r < 0.85:
                rr, gg, bb = 240, 250, 255
            px[96 + x, 64 + y] = clamp_rgb(rr, gg, bb)

    # Tile 16: Mossy Garden Cobble (160..192, 64..96) — for Tier 0 base
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 173) - 0.5) * 18
            moss = hash2(x // 2, y // 2, 179) > 0.72
            if moss:
                c = (52 + n * 0.6, 86 + n * 0.8, 64 + n * 0.5)
            else:
                c = (64 + n, 70 + n, 82 + n)
            px[160 + x, 64 + y] = clamp_rgb(*c)

    # Tile 17: Moon-Phase Gold Medallion (192..224, 64..96) — for Tier 3 8-phase wheel
    for y in range(32):
        for x in range(32):
            r = math.hypot(x - 15.5, y - 15.5)
            n = (hash2(x, y, 191) - 0.5) * 8
            if r > 12.5:
                c = (212 + n, 174 + n, 84 + n)
            elif r > 10.5:
                c = (132, 96, 36)
            else:
                # Deep indigo disc with glowing pale moon center
                if r < 6.5:
                    c = (200 + n * 0.4, 240 + n * 0.2, 255)
                else:
                    c = (26 + n * 0.4, 34 + n * 0.4, 62 + n * 0.5)
            px[192 + x, 64 + y] = clamp_rgb(*c)

    # Tile 18: Warm Cedar Wood (224..256, 64..96) — for Tier 1 pavilion beams/railings
    for y in range(32):
        for x in range(32):
            grain = math.sin(x * 0.8 + hash2(x, y // 3, 197) * 1.4) * 8
            n = (hash2(x, y, 199) - 0.5) * 6
            c = (94 + grain + n, 64 + grain * 0.7 + n, 46 + grain * 0.5 + n)
            px[224 + x, 64 + y] = clamp_rgb(*c)

    return img


UV = {
    "water":       [0, 0, 64, 64],
    "slate_side":  [64, 0, 96, 32],
    "slate_top":   [96, 0, 128, 32],
    "rune_gold":   [128, 0, 160, 32],
    "lacquer":     [160, 0, 192, 32],
    "gold":        [192, 0, 224, 32],
    "vermilion":   [224, 0, 256, 32],
    "shoji":       [64, 32, 96, 64],
    "roof":        [96, 32, 128, 64],
    "crystal":     [128, 32, 160, 64],
    "shimenawa":   [160, 32, 192, 64],
    "shide":       [192, 32, 224, 64],
    "lotus_pad":   [224, 32, 240, 64],
    "lotus_petal": [240, 32, 256, 64],
    "crescent":    [0, 64, 64, 96],
    "bamboo":      [64, 64, 96, 96],
    "portal":      [96, 64, 160, 128],
    "moss_stone":  [160, 64, 192, 96],
    "medallion":   [192, 64, 224, 96],
    "cedar":       [224, 64, 256, 96],
}


# =============================================================================
# 2. Reusable Bedrock / GeckoLib Model Builder (with optional X offset for lineup)
# =============================================================================

class ModelBuilder:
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

    def cube(self, name: str, center, size, mat="slate_side", top_mat=None, rotation=(0.0, 0.0, 0.0), origin=None):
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
# TIER 0 (1x1x1.2 格): 汲月石钵 — Tsukubai Stone Water Basin & Bamboo Spout
# =============================================================================

def populate_tier_0(m: ModelBuilder):
    m.push_group("tier_0_root", origin=(0, 0, 0))

    # Mossy garden stepping stones base (15x15 footprint)
    m.push_group("garden_base", origin=(0, 0, 0))
    m.cube("pebble_pad_a", (0, 0.75, 0), (14.5, 1.5, 14.5), "moss_stone", "moss_stone")
    m.cube("pebble_pad_b", (-4.8, 1.4, 4.6), (4.6, 1.4, 4.2), "moss_stone", "moss_stone", rotation=(0, 18, 0))
    m.cube("pebble_pad_c", (5.0, 1.2, 4.2), (3.8, 1.2, 3.6), "slate_side", "slate_top", rotation=(0, -24, 0))
    m.cube("pebble_pad_d", (4.8, 1.6, -4.6), (4.2, 1.8, 4.2), "moss_stone", "moss_stone", rotation=(0, 12, 0))
    m.pop_group()

    # Hand-carved octagonal Tsukubai stone basin (centered at (0, 1.5..10.5, 0.8))
    m.push_group("stone_basin", origin=(0, 1.5, 0.8))
    # Pedestal foot
    m.cube("basin_foot_a", (0, 2.5, 0.8), (8.4, 2.2, 8.4), "slate_side", "slate_top", rotation=(0, 0, 0))
    m.cube("basin_foot_b", (0, 2.5, 0.8), (8.4, 2.2, 8.4), "slate_side", "slate_top", rotation=(0, 45, 0))
    # Thick belly of carved stone bowl
    for i in range(8):
        ang = i * 45.0
        rad = math.radians(ang)
        r = 5.0
        m.cube(
            f"bowl_wall_{i}",
            (math.sin(rad) * r, 6.8, 0.8 + math.cos(rad) * r),
            (4.6, 6.8, 1.7),
            "moss_stone" if i % 2 == 0 else "slate_side",
            "slate_top",
            rotation=(0, ang, 0),
        )
    # Subtle antique bronze/gold inlay rim on bowl lip
    for i in range(8):
        ang = i * 45.0
        rad = math.radians(ang)
        r = 5.0
        m.cube(
            f"bowl_rim_{i}",
            (math.sin(rad) * r, 10.35, 0.8 + math.cos(rad) * r),
            (4.7, 0.5, 1.9),
            "gold",
            "gold",
            rotation=(0, ang, 0),
        )
    # Luminous still moon-water inside bowl
    m.cube("bowl_water_a", (0, 9.5, 0.8), (8.6, 0.5, 3.6), "water", "water", rotation=(0, 0, 0))
    m.cube("bowl_water_b", (0, 9.51, 0.8), (8.6, 0.5, 3.6), "water", "water", rotation=(0, 45, 0))
    m.cube("bowl_water_c", (0, 9.52, 0.8), (8.6, 0.5, 3.6), "water", "water", rotation=(0, 90, 0))
    m.cube("bowl_water_d", (0, 9.53, 0.8), (8.6, 0.5, 3.6), "water", "water", rotation=(0, 135, 0))
    m.cube("bowl_water_disc", (0, 9.8, 0.8), (6.4, 0.08, 6.4), "water", "water")
    # Single tiny lotus leaf & bud floating on bowl
    m.cube("tiny_leaf", (-2.0, 9.95, 2.1), (2.2, 0.25, 2.2), "lotus_pad", "lotus_pad", rotation=(0, 28, 0))
    m.cube("tiny_bud", (-2.0, 10.45, 2.1), (0.85, 0.9, 0.85), "lotus_petal", "lotus_petal", rotation=(0, 45, 0))
    m.pop_group()

    # Bamboo water spout (笕 / Kakei) & resting ladle (柄杓 / Hishaku)
    m.push_group("bamboo_spout", origin=(0, 1.5, -5.8))
    m.cube("bamboo_post", (0, 8.8, -5.8), (2.1, 14.6, 2.1), "bamboo", "bamboo")
    m.cube("bamboo_band_low", (0, 5.2, -5.8), (2.3, 0.7, 2.3), "shimenawa", "shimenawa")
    m.cube("bamboo_band_hi", (0, 14.0, -5.8), (2.3, 0.7, 2.3), "shimenawa", "shimenawa")
    # Angled pouring spout projecting over the water mirror
    m.cube("bamboo_pipe", (0, 13.6, -3.1), (1.5, 1.5, 6.4), "bamboo", "bamboo", rotation=(12, 0, 0))
    # Cross-rest bamboo ladle laid across the rim of the stone bowl
    m.cube("ladle_handle", (1.2, 10.9, 3.8), (10.5, 0.65, 0.65), "bamboo", "bamboo", rotation=(0, -14, 0))
    m.cube("ladle_cup", (-3.5, 11.4, 2.6), (2.1, 1.8, 2.1), "bamboo", "bamboo", rotation=(0, -14, 0))
    m.pop_group()

    # Animatable glowing moon-dewdrop falling from bamboo spout!
    m.push_group("moon_drop", origin=(0, 12.2, -0.2))
    m.cube("dew_orb", (0, 11.9, -0.2), (0.95, 1.35, 0.95), "crystal", "crystal", rotation=(0, 45, 0))
    m.pop_group()

    # Humble ground-level stone candle lamp at back-right corner
    m.push_group("mini_lamp", origin=(5.2, 1.5, -4.5))
    m.cube("mini_lamp_base", (5.2, 3.2, -4.5), (3.4, 2.8, 3.4), "slate_side", "slate_top")
    m.cube("mini_lamp_glow", (5.2, 5.8, -4.5), (2.4, 2.6, 2.4), "shoji", "crystal")
    m.cube("mini_lamp_cap", (5.2, 7.6, -4.5), (4.2, 1.1, 4.2), "roof", "roof")
    m.cube("mini_lamp_top", (5.2, 8.5, -4.5), (2.0, 0.8, 2.0), "gold", "gold")
    m.pop_group()

    m.pop_group()


# =============================================================================
# TIER 1 (2x2x3.0 格): 映月轩亭 — Moon-Viewing Pavilion with Skylight Ocular
# =============================================================================

def populate_tier_1(m: ModelBuilder):
    m.push_group("tier_1_root", origin=(0, 0, 0))

    # 2x2 Raised Shrine Deck (32x32 footprint, Y: 0..6)
    m.push_group("pavilion_deck", origin=(0, 0, 0))
    m.cube("deck_stone", (0, 2.0, 0), (31.0, 4.0, 31.0), "slate_side", "slate_top")
    m.cube("deck_trim", (0, 4.3, 0), (32.0, 0.8, 32.0), "rune_gold", "gold")
    # Recessed square bronze-framed water mirror in the pavilion floor
    m.cube("floor_frame_n", (0, 5.1, -9.8), (21.6, 1.6, 2.0), "gold", "gold")
    m.cube("floor_frame_s", (0, 5.1, 9.8), (21.6, 1.6, 2.0), "gold", "gold")
    m.cube("floor_frame_e", (9.8, 5.1, 0), (2.0, 1.6, 17.6), "gold", "gold")
    m.cube("floor_frame_w", (-9.8, 5.1, 0), (2.0, 1.6, 17.6), "gold", "gold")
    m.cube("pavilion_water", (0, 4.9, 0), (18.2, 0.6, 18.2), "water", "water")
    # Front stone step
    m.cube("deck_step", (0, 1.4, 16.4), (10.0, 2.8, 2.4), "slate_side", "slate_top")
    # Low traditional cedar railings (高栏) on left, right, back with gold Giboshi caps
    for side in (-1, 1):
        m.cube(f"rail_side_low_{side}", (side * 14.2, 7.2, 0), (1.1, 1.0, 25.0), "cedar", "cedar")
        m.cube(f"rail_side_hi_{side}", (side * 14.2, 10.2, 0), (1.3, 1.2, 26.2), "vermilion", "gold")
        m.cube(f"rail_post_mid_{side}", (side * 14.2, 7.6, 0), (1.5, 6.2, 1.5), "cedar", "cedar")
        m.cube(f"rail_giboshi_{side}", (side * 14.2, 11.4, 0), (1.8, 1.6, 1.8), "gold", "gold")
    m.cube("rail_back_low", (0, 7.2, -14.2), (25.0, 1.0, 1.1), "cedar", "cedar")
    m.cube("rail_back_hi", (0, 10.2, -14.2), (26.2, 1.2, 1.3), "vermilion", "gold")
    m.pop_group()

    # Four Corner Lacquer Pavilion Columns & Bracket Eaves (Y: 4.5..31)
    m.push_group("pavilion_pillars", origin=(0, 4.5, 0))
    for sx in (-1, 1):
        for sz in (-1, 1):
            px, pz = sx * 12.6, sz * 12.6
            m.cube(f"col_base_{sx}_{sz}", (px, 5.6, pz), (3.8, 2.4, 3.8), "slate_side", "slate_top")
            m.cube(f"col_shaft_{sx}_{sz}", (px, 18.5, pz), (2.6, 24.0, 2.6), "lacquer", "lacquer")
            m.cube(f"col_collar_lo_{sx}_{sz}", (px, 11.0, pz), (3.1, 1.5, 3.1), "vermilion", "gold")
            m.cube(f"col_collar_hi_{sx}_{sz}", (px, 28.5, pz), (3.1, 1.5, 3.1), "vermilion", "gold")
            # Hanging mini shoji corner lantern under eaves
            m.cube(f"eave_lamp_chain_{sx}_{sz}", (sx * 14.8, 28.0, sz * 14.8), (0.5, 2.8, 0.5), "gold", "gold")
            m.cube(f"eave_lamp_{sx}_{sz}", (sx * 14.8, 25.2, sz * 14.8), (2.6, 3.2, 2.6), "shoji", "gold")
    # Upper perimeter lintel beams
    m.cube("beam_n", (0, 30.2, -12.6), (27.8, 2.2, 2.2), "cedar", "cedar")
    m.cube("beam_s", (0, 30.2, 12.6), (27.8, 2.2, 2.2), "cedar", "cedar")
    m.cube("beam_e", (12.6, 30.2, 0), (2.2, 2.2, 23.2), "cedar", "cedar")
    m.cube("beam_w", (-12.6, 30.2, 0), (2.2, 2.2, 23.2), "cedar", "cedar")
    m.pop_group()

    # Sweeping Pagoda Roof with CENTRAL CIRCULAR MOON-OCULUS SKYLIGHT! (Y: 31..46)
    m.push_group("pavilion_roof", origin=(0, 31, 0))
    # Hollow square eaves tier 1 (leaves center open for moonbeam!)
    for side in (-1, 1):
        m.cube(f"roof1_z_{side}", (0, 32.2, side * 14.2), (37.0, 2.0, 8.6), "roof", "roof")
        m.cube(f"roof1_x_{side}", (side * 14.2, 32.2, 0), (8.6, 2.0, 19.8), "roof", "roof")
        m.cube(f"roof2_z_{side}", (0, 35.0, side * 11.4), (30.8, 2.4, 7.6), "roof", "roof")
        m.cube(f"roof2_x_{side}", (side * 11.4, 35.0, 0), (7.6, 2.4, 15.2), "roof", "roof")
        m.cube(f"roof3_z_{side}", (0, 37.8, side * 9.0), (24.0, 2.2, 6.0), "roof", "roof")
        m.cube(f"roof3_x_{side}", (side * 9.0, 37.8, 0), (6.0, 2.2, 12.0), "roof", "roof")
    # Upturned gilded corner eaves ridges
    for sx in (-1, 1):
        for sz in (-1, 1):
            m.cube(
                f"roof_horn_{sx}_{sz}",
                (sx * 18.8, 33.4, sz * 18.8),
                (3.6, 1.3, 3.6),
                "gold",
                "gold",
                rotation=(sz * 18, 0, -sx * 18),
            )
            m.cube(
                f"roof_ridge_{sx}_{sz}",
                (sx * 12.8, 36.6, sz * 12.8),
                (2.2, 1.2, 11.5),
                "gold",
                "gold",
                rotation=(sz * 24, sx * sz * 45, 0),
            )
    # Gilded circular Oculus Moon-Skylight Ring crowning the open roof (Y = 39.8)
    r_oc = 7.4
    for i in range(12):
        ang = i * 30.0
        rad = math.radians(ang)
        m.cube(
            f"oculus_ring_{i}",
            (math.sin(rad) * r_oc, 39.8, math.cos(rad) * r_oc),
            (4.3, 2.2, 1.8),
            "gold",
            "gold",
            rotation=(0, ang, 0),
        )
    m.pop_group()

    # Animatable Suspended Bronze Lunar Wind-Chime & Moonbeam Shaft inside Pavilion
    m.push_group("pavilion_chime", origin=(0, 38.5, 0))
    m.cube("chime_cord", (0, 33.5, 0), (0.6, 10.0, 0.6), "gold", "gold")
    m.cube("chime_bell_top", (0, 27.6, 0), (4.2, 1.8, 4.2), "gold", "gold", rotation=(0, 45, 0))
    m.cube("chime_bell_body", (0, 25.0, 0), (5.0, 3.8, 5.0), "rune_gold", "gold", rotation=(0, 45, 0))
    m.cube("chime_core", (0, 22.0, 0), (2.4, 2.4, 2.4), "crystal", "crystal", rotation=(45, 45, 0))
    # Hanging paper tanzaku strip below bell
    m.cube("chime_tanzaku", (0, 17.5, 0), (1.4, 6.2, 0.35), "shide", "shide")
    # Thin vertical moonlight shaft dropping into the water mirror
    m.cube("moon_ray", (0, 10.5, 0), (0.8, 10.5, 0.8), "crystal", "crystal", rotation=(0, 45, 0))
    m.pop_group()

    m.pop_group()


# =============================================================================
# TIER 2 (3x3x4.5 格): 月影水镜坛 — Octagonal Torii & Giant Crescent Altar
# =============================================================================

def populate_tier_2(m: ModelBuilder):
    m.push_group("tier_2_root", origin=(0, 0, 0))

    # A. Stepped Octagonal Dais
    m.push_group("base_plinth", origin=(0, 0, 0))
    for idx, ry in enumerate((0, 45)):
        m.cube(f"dais_lower_a_{idx}", (0, 2.0, 0), (46.0, 4.0, 19.1), "slate_side", "slate_top", rotation=(0, ry, 0))
        m.cube(f"dais_lower_b_{idx}", (0, 2.0, 0), (19.1, 4.0, 46.0), "slate_side", "slate_top", rotation=(0, ry, 0))
        m.cube(f"dais_upper_a_{idx}", (0, 6.0, 0), (40.0, 4.0, 16.6), "slate_side", "slate_top", rotation=(0, ry, 0))
        m.cube(f"dais_upper_b_{idx}", (0, 6.0, 0), (16.6, 4.0, 40.0), "slate_side", "slate_top", rotation=(0, ry, 0))
    for i in range(8):
        ang = i * 45.0
        rad = math.radians(ang)
        m.cube(f"dais_rune_{i}", (math.sin(rad) * 20.1, 5.8, math.cos(rad) * 20.1), (16.2, 2.0, 0.8), "rune_gold", "gold", rotation=(0, ang, 0))
    for i, ang in enumerate((0, 90, 180, 270)):
        rad = math.radians(ang)
        m.cube(f"step_lo_{i}", (math.sin(rad) * 23.2, 1.5, math.cos(rad) * 23.2), (12.0, 3.0, 3.2), "slate_side", "slate_top", rotation=(0, ang, 0))
        m.cube(f"step_hi_{i}", (math.sin(rad) * 20.6, 4.5, math.cos(rad) * 20.6), (10.4, 3.0, 2.6), "slate_side", "slate_top", rotation=(0, ang, 0))
    m.pop_group()

    # B. Octagonal Water-Mirror Basin & Lotuses
    m.push_group("water_mirror_basin", origin=(0, 8, 0))
    for i in range(8):
        ang = i * 45.0
        rad = math.radians(ang)
        r = 16.5
        m.cube(f"basin_wall_{i}", (math.sin(rad) * r, 10.2, math.cos(rad) * r), (14.6, 4.4, 2.6), "slate_side", "slate_top", rotation=(0, ang, 0))
        m.cube(f"basin_lip_{i}", (math.sin(rad) * (r - 0.2), 12.65, math.cos(rad) * (r - 0.2)), (14.8, 0.65, 3.0), "gold", "gold", rotation=(0, ang, 0))
        vang = ang + 22.5
        vrad = math.radians(vang)
        m.cube(f"basin_clasp_{i}", (math.sin(vrad) * 17.8, 10.8, math.cos(vrad) * 17.8), (2.2, 4.8, 2.2), "gold", "gold", rotation=(0, vang, 0))
    for wi, wry in enumerate((0, 45, 90, 135)):
        m.cube(f"water_surf_{wi}", (0, 11.1 + wi * 0.01, 0), (30.2, 0.7, 12.5), "water", "water", rotation=(0, wry, 0))
    m.cube("water_disc", (0, 11.48, 0), (21.2, 0.08, 21.2), "water", "water")
    for idx, (lx, lz, lrot, has_bloom) in enumerate([(-8.5, 6.8, 15, True), (9.2, 4.5, -25, True), (-5.2, -9.2, 40, False), (7.5, -7.8, 12, True)]):
        m.cube(f"lotus_pad_{idx}", (lx, 11.65, lz), (4.6, 0.35, 4.6), "lotus_pad", "lotus_pad", rotation=(0, lrot, 0))
        if has_bloom:
            for p in range(4):
                pa = lrot + p * 90
                pr = math.radians(pa)
                m.cube(f"lotus_p_{idx}_{p}", (lx + math.sin(pr) * 0.9, 12.45, lz + math.cos(pr) * 0.9), (1.5, 1.5, 0.5), "lotus_petal", "lotus_petal", rotation=(28, pa, 0))
            m.cube(f"lotus_h_{idx}", (lx, 12.5, lz), (1.0, 1.0, 1.0), "crystal", "crystal", rotation=(0, lrot + 45, 0))
    m.pop_group()

    # C. Four Corner Snow-Viewing Stone Lanterns
    m.push_group("corner_toro_lanterns", origin=(0, 4, 0))
    for ci, (cx, cz) in enumerate([(-17.8, -17.8), (17.8, -17.8), (-17.8, 17.8), (17.8, 17.8)]):
        m.cube(f"toro_foot_{ci}", (cx, 5.2, cz), (6.4, 2.4, 6.4), "slate_side", "slate_top")
        m.cube(f"toro_shaft_{ci}", (cx, 11.0, cz), (3.4, 9.4, 3.4), "slate_side", "slate_top")
        m.cube(f"toro_collar_{ci}", (cx, 15.6, cz), (4.4, 1.0, 4.4), "gold", "gold")
        m.cube(f"toro_plat_{ci}", (cx, 16.9, cz), (6.6, 1.8, 6.6), "slate_side", "slate_top")
        m.cube(f"toro_fire_{ci}", (cx, 20.1, cz), (4.6, 4.8, 4.6), "shoji", "crystal")
        for mx in (-2.2, 2.2):
            for mz in (-2.2, 2.2):
                m.cube(f"toro_post_{ci}_{mx}_{mz}", (cx + mx, 20.1, cz + mz), (0.8, 5.0, 0.8), "lacquer", "lacquer")
        m.cube(f"toro_r1_{ci}", (cx, 23.1, cz), (8.8, 1.3, 8.8), "roof", "roof")
        m.cube(f"toro_r2_{ci}", (cx, 24.4, cz), (6.6, 1.3, 6.6), "roof", "roof")
        m.cube(f"toro_r3_{ci}", (cx, 25.5, cz), (4.2, 1.0, 4.2), "roof", "roof")
        for ex, ez in ((-4.2, -4.2), (4.2, -4.2), (-4.2, 4.2), (4.2, 4.2)):
            m.cube(f"toro_ev_{ci}_{ex}_{ez}", (cx + ex, 23.5, cz + ez), (1.8, 0.8, 1.8), "gold", "gold", rotation=(14 if ez > 0 else -14, 0, -14 if ex > 0 else 14))
        m.cube(f"toro_fb_{ci}", (cx, 26.4, cz), (2.0, 0.9, 2.0), "gold", "gold")
        m.cube(f"toro_fo_{ci}", (cx, 27.6, cz), (1.7, 1.7, 1.7), "crystal", "crystal", rotation=(0, 45, 0))
    m.pop_group()

    # D. Torii Shrine Arch & Shimenawa
    arch_z = -13.5
    m.push_group("shrine_arch", origin=(0, 8, arch_z))
    for side in (-1, 1):
        px = side * 15.6
        m.cube(f"p_base_{side}", (px, 9.8, arch_z), (5.4, 3.6, 5.4), "slate_side", "slate_top")
        m.cube(f"p_gfoot_{side}", (px, 12.0, arch_z), (4.6, 1.1, 4.6), "gold", "gold")
        m.cube(f"p_shaft_{side}", (px, 29.0, arch_z), (3.4, 33.5, 3.4), "lacquer", "lacquer")
        for cy in (18.0, 32.5, 43.0):
            m.cube(f"p_col_{side}_{cy}", (px, cy, arch_z), (4.1, 1.9, 4.1), "vermilion", "gold")
        m.cube(f"p_cap_{side}", (px, 46.6, arch_z), (4.4, 1.6, 4.4), "gold", "gold")
        m.cube(f"c_brack_{side}", (px, 40.0, arch_z + 2.4), (1.6, 1.8, 5.2), "gold", "gold")
    m.cube("arch_nuki", (0, 40.0, arch_z), (38.6, 2.2, 2.2), "lacquer", "lacquer")
    for side in (-1, 1):
        m.cube(f"arch_ncap_{side}", (side * 19.6, 40.0, arch_z), (1.2, 2.6, 2.6), "gold", "gold")
    m.cube("plaque_f", (0, 43.0, arch_z + 0.6), (5.8, 6.2, 1.4), "gold", "gold")
    m.cube("plaque_b", (0, 43.0, arch_z + 0.85), (4.2, 4.6, 1.2), "lacquer", "lacquer")
    m.cube("plaque_e", (0, 43.0, arch_z + 1.15), (2.0, 2.0, 0.8), "crystal", "crystal", rotation=(0, 0, 45))
    m.cube("kasagi_m", (0, 46.6, arch_z), (35.6, 2.4, 4.4), "roof", "roof")
    m.cube("kasagi_t", (0, 45.2, arch_z), (34.0, 0.9, 3.2), "vermilion", "gold")
    for side in (-1, 1):
        m.cube(f"kasagi_w_{side}", (side * 20.8, 48.0, arch_z), (8.0, 2.3, 4.6), "roof", "roof", rotation=(0, 0, side * 16.0))
        m.cube(f"kasagi_tip_{side}", (side * 24.6, 49.1, arch_z), (1.7, 2.7, 5.0), "gold", "gold", rotation=(0, 0, side * 18.0))
    for i in range(9):
        u = ((i + 0.5) / 9 - 0.5) * 2.0
        rx = u * 13.5
        ry = 38.4 - (1.0 - u * u) * 1.9
        m.cube(f"shim_{i}", (rx, ry, arch_z + 1.5), (3.3, 2.3 - abs(u) * 0.8, 2.3 - abs(u) * 0.8), "shimenawa", "shimenawa", rotation=(0, 0, math.degrees(math.atan2(3.8 * u, 13.5))))
    m.push_group("shide_sway", origin=(0, 37.5, arch_z + 1.5))
    for si, sx in enumerate((-9.2, -4.6, 0.0, 4.6, 9.2)):
        u = sx / 13.5
        ty = 37.4 - (1.0 - u * u) * 1.9
        m.cube(f"shide_{si}_a", (sx, ty - 1.0, arch_z + 1.6), (1.25, 1.9, 0.35), "shide", "shide", rotation=(0, 0, 14))
        m.cube(f"shide_{si}_b", (sx + 0.5, ty - 2.6, arch_z + 1.6), (1.25, 1.9, 0.35), "shide", "shide", rotation=(0, 0, -14))
        m.cube(f"shide_{si}_c", (sx, ty - 4.1, arch_z + 1.6), (1.05, 1.7, 0.35), "shide", "shide", rotation=(0, 0, 12))
    m.pop_group()
    m.pop_group()

    # E. Giant Gilded Crescent Crown
    c_cy, c_cz, c_r = 50.5, -8.8, 19.8
    m.push_group("crescent_monument", origin=(0, c_cy, c_cz))
    for i in range(15):
        theta_deg = -114.0 + (i / 14.0) * 228.0
        theta = math.radians(theta_deg)
        bell = max(0.0, math.cos(math.radians(theta_deg * 0.78)))
        m.cube(
            f"cres_seg_{i}",
            (math.sin(theta) * c_r, c_cy - math.cos(theta) * c_r, c_cz),
            (5.9, 1.5 + bell * 3.6, 2.0 + bell * 1.2),
            "crescent",
            "gold",
            rotation=(0, 0, theta_deg),
        )
    for side in (-1, 1):
        td = side * 123.0
        tr = math.radians(td)
        m.cube(f"cres_horn_{side}", (math.sin(tr) * (c_r - 0.5), c_cy - math.cos(tr) * (c_r - 0.5), c_cz), (3.2, 1.1, 1.5), "gold", "gold", rotation=(0, 0, td + side * 14))
    m.pop_group()

    # F & G. Dual Armillary Rings + Moon Core
    orb_y = 30.5
    m.push_group("lunar_astrolabe_outer", origin=(0, orb_y, 0), rotation=(24.0, 0.0, -18.0))
    for i in range(12):
        ang = i * 30.0
        rad = math.radians(ang)
        m.cube(f"ro_{i}", (math.sin(rad) * 12.6, orb_y, math.cos(rad) * 12.6), (6.9, 1.1, 1.3), "gold", "gold", rotation=(0, ang, 0))
        if i % 3 == 0:
            m.cube(f"rop_{i}", (math.sin(rad) * 13.6, orb_y, math.cos(rad) * 13.6), (2.0, 2.0, 2.0), "crystal", "crystal", rotation=(0, ang + 45, 0))
    m.pop_group()

    m.push_group("lunar_astrolabe_inner", origin=(0, orb_y, 0), rotation=(-28.0, 0.0, 22.0))
    for i in range(10):
        ang = i * 36.0
        rad = math.radians(ang)
        m.cube(f"ri_{i}", (math.sin(rad) * 9.2, orb_y, math.cos(rad) * 9.2), (6.1, 0.9, 1.0), "rune_gold", "gold", rotation=(0, ang, 0))
    m.pop_group()

    m.push_group("moon_core", origin=(0, orb_y, 0))
    m.cube("mc_a", (0, orb_y, 0), (6.4, 6.4, 6.4), "crystal", "crystal")
    m.cube("mc_b", (0, orb_y, 0), (6.4, 6.4, 6.4), "crystal", "crystal", rotation=(45, 45, 0))
    m.cube("mc_c", (0, orb_y, 0), (6.4, 6.4, 6.4), "crystal", "crystal", rotation=(0, 45, 45))
    for i in range(4):
        ang = i * 90.0 + 45.0
        rad = math.radians(ang)
        m.cube(f"mp_{i}", (math.sin(rad) * 6.2, orb_y + (0.8 if i % 2 == 0 else -0.8), math.cos(rad) * 6.2), (1.2, 3.8, 0.6), "gold", "gold", rotation=(18, ang, 0))
    m.cube("mb_t", (0, orb_y - 7.0, 0), (1.1, 6.5, 1.1), "crystal", "crystal", rotation=(0, 45, 0))
    m.cube("mb_b", (0, orb_y - 13.0, 0), (0.65, 5.2, 0.65), "crystal", "crystal")
    m.pop_group()

    m.pop_group()


# =============================================================================
# TIER 3 (5x5x6.2 格): 广寒天轮仪 — Grand Moated Celestial Moon-Wheel Sanctuary
# =============================================================================

def populate_tier_3(m: ModelBuilder):
    m.push_group("tier_3_root", origin=(0, 0, 0))

    # A. 5x5 Circular Moated Mirror Base + Four Arched Bridges (78x78 footprint, Y: 0..11)
    m.push_group("moat_sanctuary_base", origin=(0, 0, 0))
    # Outer 12-sided stone ring wall (R = 36)
    for i in range(12):
        ang = i * 30.0
        rad = math.radians(ang)
        m.cube(f"outer_curb_{i}", (math.sin(rad) * 35.5, 2.5, math.cos(rad) * 35.5), (19.6, 5.0, 4.4), "slate_side", "slate_top", rotation=(0, ang, 0))
        m.cube(f"outer_gold_{i}", (math.sin(rad) * 35.5, 5.3, math.cos(rad) * 35.5), (19.8, 0.8, 4.8), "rune_gold", "gold", rotation=(0, ang, 0))
    # Continuous Mirror Moat Water (octagonal sheet inscribed inside R=33.5 -> 65.5 x 27.1)
    for wi, wry in enumerate((0, 45, 90, 135)):
        m.cube(f"moat_water_{wi}", (0, 3.8 + wi * 0.01, 0), (65.4, 0.8, 27.0), "water", "water", rotation=(0, wry, 0))
    # Central elevated island dais (R = 16, Y: 0..10)
    for idx, ry in enumerate((0, 45)):
        m.cube(f"island_a_{idx}", (0, 5.0, 0), (31.0, 10.0, 12.8), "slate_side", "slate_top", rotation=(0, ry, 0))
        m.cube(f"island_b_{idx}", (0, 5.0, 0), (12.8, 10.0, 31.0), "slate_side", "slate_top", rotation=(0, ry, 0))
    for i in range(8):
        ang = i * 45.0
        rad = math.radians(ang)
        m.cube(f"island_trim_{i}", (math.sin(rad) * 15.7, 9.5, math.cos(rad) * 15.7), (13.4, 1.6, 1.0), "rune_gold", "gold", rotation=(0, ang, 0))
    # Central reflecting pool inlay on top of island
    m.cube("island_mirror", (0, 10.15, 0), (17.0, 0.25, 17.0), "water", "water", rotation=(0, 45, 0))
    # Four cardinal arched bridges spanning the water moat (N, S, E, W)
    for bi, ang in enumerate((0, 90, 180, 270)):
        rad = math.radians(ang)
        sx, sz = math.sin(rad), math.cos(rad)
        tx, tz = math.cos(rad), -math.sin(rad)  # tangent for bridge rails
        # Bridge deck (3 stepped arch segments from outer curb R=35 to island R=15)
        m.cube(f"bridge_outer_{bi}", (sx * 31.0, 6.2, sz * 31.0), (9.6, 1.8, 9.0), "slate_side", "slate_top", rotation=(12, ang, 0))
        m.cube(f"bridge_mid_{bi}", (sx * 24.5, 7.9, sz * 24.5), (9.6, 1.8, 7.6), "slate_side", "slate_top", rotation=(0, ang, 0))
        m.cube(f"bridge_in_{bi}", (sx * 18.5, 9.0, sz * 18.5), (9.6, 1.8, 7.4), "slate_side", "slate_top", rotation=(-10, ang, 0))
        # Vermilion & gold bridge railings on both sides
        for side in (-1, 1):
            m.cube(f"bridge_rail_{bi}_{side}", (sx * 25.0 + tx * side * 4.5, 10.2, sz * 25.0 + tz * side * 4.5), (1.0, 1.2, 18.5), "vermilion", "gold", rotation=(0, ang, 0))
            m.cube(f"bridge_post_{bi}_{side}", (sx * 33.8 + tx * side * 4.5, 8.6, sz * 33.8 + tz * side * 4.5), (1.8, 6.4, 1.8), "lacquer", "gold", rotation=(0, ang, 0))
            m.cube(f"bridge_orb_{bi}_{side}", (sx * 33.8 + tx * side * 4.5, 12.6, sz * 33.8 + tz * side * 4.5), (2.0, 2.0, 2.0), "gold", "gold", rotation=(0, ang + 45, 0))
    m.pop_group()

    # B. Four Sweeping Diagonal Lotus-Wing Pylons & Hanging Bronze Moon Lamps
    m.push_group("wing_pylons", origin=(0, 5, 0))
    for pi in range(4):
        ang = pi * 90.0 + 45.0
        rad = math.radians(ang)
        sx, sz = math.sin(rad), math.cos(rad)
        # Heavy outer pedestal on moat perimeter (R = 32)
        m.cube(f"pylon_foot_{pi}", (sx * 31.5, 7.5, sz * 31.5), (7.2, 6.5, 7.2), "slate_side", "slate_top", rotation=(0, ang, 0))
        m.cube(f"pylon_collar_{pi}", (sx * 31.5, 11.4, sz * 31.5), (6.0, 1.6, 6.0), "gold", "gold", rotation=(0, ang, 0))
        # Lower inward-sweeping indigo-lacquer wing buttress
        m.cube(f"pylon_arm_lo_{pi}", (sx * 26.8, 22.0, sz * 26.8), (3.8, 23.0, 4.4), "lacquer", "lacquer", rotation=(-20, ang, 0))
        # Upper outward-flaring gilded lotus-petal crest (gives dramatic winged silhouette!)
        m.cube(f"pylon_arm_hi_{pi}", (sx * 25.0, 41.5, sz * 25.0), (3.2, 20.5, 4.0), "crescent", "gold", rotation=(16, ang, 0))
        m.cube(f"pylon_tip_{pi}", (sx * 28.4, 53.0, sz * 28.4), (2.6, 6.5, 2.6), "gold", "gold", rotation=(26, ang, 0))
        # Hanging chained bronze lantern suspended from each wing tip!
        m.cube(f"hang_chain_{pi}", (sx * 29.5, 43.0, sz * 29.5), (0.7, 13.0, 0.7), "gold", "gold")
        m.cube(f"hang_cap_{pi}", (sx * 29.5, 36.2, sz * 29.5), (5.6, 1.4, 5.6), "roof", "gold", rotation=(0, ang, 0))
        m.cube(f"hang_lamp_{pi}", (sx * 29.5, 32.8, sz * 29.5), (3.8, 5.4, 3.8), "shoji", "crystal", rotation=(0, ang, 0))
        m.cube(f"hang_bot_{pi}", (sx * 29.5, 29.5, sz * 29.5), (2.4, 1.4, 2.4), "gold", "gold", rotation=(0, ang, 0))
    m.pop_group()

    # C. Floating Vertical Celestial Water-Mirror Portal (centered at (0, 46, -4), R = 14)
    mirror_y = 46.0
    mirror_z = -4.0
    m.push_group("vertical_mirror", origin=(0, mirror_y, mirror_z))
    # 12-sided gilded frame holding the vertical celestial water-mirror!
    for i in range(12):
        ang = i * 30.0
        rad = math.radians(ang)
        m.cube(
            f"vm_frame_{i}",
            (math.sin(rad) * 14.8, mirror_y + math.cos(rad) * 14.8, mirror_z),
            (8.2, 2.4, 2.6),
            "crescent",
            "gold",
            rotation=(0, 0, -ang),
        )
    # Octagonal vertical shimmering portal surface (inscribed inside R=13.5 -> 26.2 x 10.9)
    for wi, wrz in enumerate((0, 45, 90, 135)):
        m.cube(
            f"vm_portal_{wi}",
            (0, mirror_y, mirror_z + wi * 0.015),
            (26.2, 10.9, 0.7),
            "portal",
            "portal",
            rotation=(0, 0, wrz),
        )
    m.cube("vm_portal_core", (0, mirror_y, mirror_z + 0.42), (18.5, 18.5, 0.12), "portal", "portal")
    m.pop_group()

    # D. Animatable Giant 8-Phase Moon-Wheel Halo (rotating behind the vertical mirror, R = 27.5)
    m.push_group("lunar_wheel", origin=(0, mirror_y, mirror_z - 3.5))
    wheel_z = mirror_z - 3.5
    wheel_r = 27.0
    # Outer slender golden celestial rim
    for i in range(16):
        ang = i * 22.5
        rad = math.radians(ang)
        m.cube(
            f"wheel_rim_{i}",
            (math.sin(rad) * wheel_r, mirror_y + math.cos(rad) * wheel_r, wheel_z),
            (10.8, 1.8, 1.8),
            "gold",
            "gold",
            rotation=(0, 0, -ang),
        )
    # 8 Lunar-Phase Medallions & Radial Golden Spokes
    for i in range(8):
        ang = i * 45.0
        rad = math.radians(ang)
        # Spoke connecting inner halo to outer wheel
        m.cube(
            f"wheel_spoke_{i}",
            (math.sin(rad) * 21.0, mirror_y + math.cos(rad) * 21.0, wheel_z),
            (1.2, 11.5, 1.0),
            "gold",
            "gold",
            rotation=(0, 0, -ang),
        )
        # Medallion disc
        mx = math.sin(rad) * (wheel_r + 1.8)
        my = mirror_y + math.cos(rad) * (wheel_r + 1.8)
        m.cube(f"phase_disc_{i}", (mx, my, wheel_z), (6.4, 6.4, 1.6), "medallion", "gold", rotation=(0, 0, -ang))
        if i % 2 == 0:
            m.cube(f"phase_gem_{i}", (mx, my, wheel_z + 0.7), (2.4, 2.4, 1.0), "crystal", "crystal", rotation=(0, 0, 45))
    m.pop_group()

    # E. Hovering Full-Moon Sanctum Core & Dual Astrolabe Rings in front of Portal (Y = 46, Z = +5)
    core_z = 5.5
    m.push_group("sanctum_ring_a", origin=(0, mirror_y, core_z), rotation=(28.0, 0.0, -24.0))
    for i in range(12):
        ang = i * 30.0
        rad = math.radians(ang)
        m.cube(f"sra_{i}", (math.sin(rad) * 10.8, mirror_y, core_z + math.cos(rad) * 10.8), (5.9, 1.0, 1.1), "gold", "gold", rotation=(0, ang, 0))
    m.pop_group()

    m.push_group("sanctum_ring_b", origin=(0, mirror_y, core_z), rotation=(-32.0, 0.0, 26.0))
    for i in range(10):
        ang = i * 36.0
        rad = math.radians(ang)
        m.cube(f"srb_{i}", (math.sin(rad) * 8.0, mirror_y, core_z + math.cos(rad) * 8.0), (5.3, 0.85, 0.9), "rune_gold", "gold", rotation=(0, ang, 0))
    m.pop_group()

    m.push_group("sanctum_core", origin=(0, mirror_y, core_z))
    m.cube("sc_a", (0, mirror_y, core_z), (5.6, 5.6, 5.6), "crystal", "crystal")
    m.cube("sc_b", (0, mirror_y, core_z), (5.6, 5.6, 5.6), "crystal", "crystal", rotation=(45, 45, 0))
    m.cube("sc_c", (0, mirror_y, core_z), (5.6, 5.6, 5.6), "crystal", "crystal", rotation=(0, 45, 45))
    # Descending silver moonbeam spire linking core down to island mirror
    m.cube("sc_beam", (0, 26.5, 0), (1.3, 32.0, 1.3), "crystal", "crystal", rotation=(0, 45, 0))
    m.pop_group()

    # F. Floating Celestial Canopy Crown (天盖 / Tengai) soaring above at Y = 80..96
    m.push_group("celestial_canopy", origin=(0, 82, 0))
    for i in range(8):
        ang = i * 45.0
        rad = math.radians(ang)
        m.cube(f"canopy_eave_{i}", (math.sin(rad) * 12.0, 82.0, math.cos(rad) * 12.0), (10.5, 2.2, 4.2), "roof", "gold", rotation=(18, ang, 0))
        m.cube(f"canopy_tassel_{i}", (math.sin(rad) * 13.8, 77.5, math.cos(rad) * 13.8), (0.8, 6.2, 0.8), "vermilion", "gold")
    m.cube("canopy_tier2", (0, 85.2, 0), (16.0, 2.6, 16.0), "lacquer", "gold", rotation=(0, 45, 0))
    m.cube("canopy_tier3", (0, 88.2, 0), (10.0, 2.6, 10.0), "gold", "gold", rotation=(0, 0, 0))
    m.cube("canopy_spire", (0, 93.2, 0), (2.4, 7.6, 2.4), "gold", "gold", rotation=(0, 45, 0))
    m.cube("canopy_jewel", (0, 98.0, 0), (3.2, 3.2, 3.2), "crystal", "crystal", rotation=(45, 45, 0))
    m.pop_group()

    m.pop_group()


# =============================================================================
# 3. Export .bbmodel with Built-in GeckoLib Idle Animations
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


def make_animations(tier_name: str, bones: dict) -> list:
    animators = {}
    if "moon_drop" in bones:
        animators[bones["moon_drop"]] = {
            "name": "moon_drop",
            "type": "bone",
            "keyframes": [
                kf("position", 0.0, 0, 0, 0, f"{tier_name}_md0"),
                kf("position", 2.0, 0, -2.2, 0, f"{tier_name}_md1"),
                kf("position", 2.1, 0, 0.3, 0, f"{tier_name}_md2"),
                kf("position", 4.0, 0, 0, 0, f"{tier_name}_md3"),
            ],
        }
    if "pavilion_chime" in bones:
        animators[bones["pavilion_chime"]] = {
            "name": "pavilion_chime",
            "type": "bone",
            "keyframes": [
                kf("rotation", 0.0, 0, 0, 0, f"{tier_name}_pc0"),
                kf("rotation", 2.0, 4, 45, 3, f"{tier_name}_pc1"),
                kf("rotation", 6.0, -4, 135, -3, f"{tier_name}_pc2"),
                kf("rotation", 8.0, 0, 180, 0, f"{tier_name}_pc3"),
            ],
        }
    if "lunar_astrolabe_outer" in bones:
        animators[bones["lunar_astrolabe_outer"]] = {
            "name": "lunar_astrolabe_outer",
            "type": "bone",
            "keyframes": [
                kf("rotation", 0.0, 0, 0, 0, f"{tier_name}_lo0"),
                kf("rotation", 8.0, 0, 360, 0, f"{tier_name}_lo1"),
            ],
        }
    if "lunar_astrolabe_inner" in bones:
        animators[bones["lunar_astrolabe_inner"]] = {
            "name": "lunar_astrolabe_inner",
            "type": "bone",
            "keyframes": [
                kf("rotation", 0.0, 0, 0, 0, f"{tier_name}_li0"),
                kf("rotation", 8.0, 0, -360, 0, f"{tier_name}_li1"),
            ],
        }
    if "moon_core" in bones:
        animators[bones["moon_core"]] = {
            "name": "moon_core",
            "type": "bone",
            "keyframes": [
                kf("position", 0.0, 0, 0, 0, f"{tier_name}_mcp0"),
                kf("position", 4.0, 0, 1.8, 0, f"{tier_name}_mcp1"),
                kf("position", 8.0, 0, 0, 0, f"{tier_name}_mcp2"),
                kf("rotation", 0.0, 0, 0, 0, f"{tier_name}_mcr0"),
                kf("rotation", 8.0, 0, 360, 0, f"{tier_name}_mcr1"),
            ],
        }
    if "shide_sway" in bones:
        animators[bones["shide_sway"]] = {
            "name": "shide_sway",
            "type": "bone",
            "keyframes": [
                kf("rotation", 0.0, 0, 0, 0, f"{tier_name}_sh0"),
                kf("rotation", 2.0, 5, 0, 0, f"{tier_name}_sh1"),
                kf("rotation", 6.0, -5, 0, 0, f"{tier_name}_sh2"),
                kf("rotation", 8.0, 0, 0, 0, f"{tier_name}_sh3"),
            ],
        }
    if "lunar_wheel" in bones:
        animators[bones["lunar_wheel"]] = {
            "name": "lunar_wheel",
            "type": "bone",
            "keyframes": [
                kf("rotation", 0.0, 0, 0, 0, f"{tier_name}_lw0"),
                kf("rotation", 16.0, 0, 0, 360, f"{tier_name}_lw1"),
            ],
        }
    if "sanctum_ring_a" in bones:
        animators[bones["sanctum_ring_a"]] = {
            "name": "sanctum_ring_a",
            "type": "bone",
            "keyframes": [
                kf("rotation", 0.0, 0, 0, 0, f"{tier_name}_sra0"),
                kf("rotation", 8.0, 0, 360, 0, f"{tier_name}_sra1"),
            ],
        }
    if "sanctum_ring_b" in bones:
        animators[bones["sanctum_ring_b"]] = {
            "name": "sanctum_ring_b",
            "type": "bone",
            "keyframes": [
                kf("rotation", 0.0, 0, 0, 0, f"{tier_name}_srb0"),
                kf("rotation", 8.0, 0, -360, 0, f"{tier_name}_srb1"),
            ],
        }
    if "sanctum_core" in bones:
        animators[bones["sanctum_core"]] = {
            "name": "sanctum_core",
            "type": "bone",
            "keyframes": [
                kf("position", 0.0, 0, 0, 0, f"{tier_name}_scp0"),
                kf("position", 4.0, 0, 2.2, 0, f"{tier_name}_scp1"),
                kf("position", 8.0, 0, 0, 0, f"{tier_name}_scp2"),
                kf("rotation", 0.0, 0, 0, 0, f"{tier_name}_scr0"),
                kf("rotation", 8.0, 0, 360, 0, f"{tier_name}_scr1"),
            ],
        }
    if "celestial_canopy" in bones:
        animators[bones["celestial_canopy"]] = {
            "name": "celestial_canopy",
            "type": "bone",
            "keyframes": [
                kf("position", 0.0, 0, 0, 0, f"{tier_name}_cc0"),
                kf("position", 4.0, 0, 1.5, 0, f"{tier_name}_cc1"),
                kf("position", 8.0, 0, 0, 0, f"{tier_name}_cc2"),
            ],
        }

    length = 16.0 if "lunar_wheel" in bones else (4.0 if "moon_drop" in bones and len(animators) == 1 else 8.0)
    return [
        {
            "uuid": uid(f"{tier_name}/anim/idle"),
            "name": "idle",
            "loop": "loop",
            "override": False,
            "length": length,
            "snapping": 24,
            "selected": True,
            "animators": animators,
        }
    ]


def save_bbmodel(filename: str, m: ModelBuilder, png_path: Path, b64: str, visible_box):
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
        "animations": make_animations(m.name, bones),
    }
    p = OUT / filename
    p.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    return p


# =============================================================================
# 4. 3D Preview Renderer (Individual Hero Views + True-Scale Lineup Strip)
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


def render_view(quads, atlas_np, yaw_deg, pitch_deg, w, h, center, span, title=""):
    img = Image.new("RGB", (w, h), (13, 17, 28))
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
        is_glow = (u1, v1) in ((128, 32), (64, 32), (0, 0), (96, 64))
        ndotl = max(0.0, abs(float(np.dot(n, light))))
        shade = 0.92 + 0.16 * ndotl if is_glow else 0.48 + 0.58 * ndotl
        rgb = tuple(max(0, min(255, int(v * shade))) for v in col)
        scr = [(w * 0.5 + cam_x[k] * scale, h * 0.54 - cam_y[k] * scale) for k in range(4)]
        polys.append((float(cam_z.mean()), scr, rgb))

    polys.sort(key=lambda item: item[0])
    for _, scr, rgb in polys:
        draw.polygon(scr, fill=rgb, outline=tuple(max(0, v - 16) for v in rgb))
    if title:
        draw.text((12, 10), title, fill=(220, 232, 248))
    return img


def main():
    atlas = build_texture_atlas()
    png_path = OUT / "tsukikage_atlas.png"
    atlas.save(png_path)
    buf = io.BytesIO()
    atlas.save(buf, format="PNG")
    b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    atlas_np = np.array(atlas)

    specs = [
        ("tsukikage_tier_0", populate_tier_0, [1.5, 1.5, 0], (0, 8, 0), 22.0, "Tier 0 (1x1) - Tsukubai Basin"),
        ("tsukikage_tier_1", populate_tier_1, [2.5, 3.2, 0], (0, 21, 0), 54.0, "Tier 1 (2x2) - Moon Pavilion"),
        ("tsukikage_tier_2", populate_tier_2, [3.5, 5.0, 0], (0, 32, 0), 86.0, "Tier 2 (3x3) - Crescent Altar"),
        ("tsukikage_tier_3", populate_tier_3, [5.5, 6.5, 0], (0, 46, 0), 124.0, "Tier 3 (5x5) - Lunar Sanctuary"),
    ]

    tier_views = []
    for name, fn, vbox, center, span, title in specs:
        m = ModelBuilder(name)
        fn(m)
        p = save_bbmodel(f"{name}.bbmodel", m, png_path, b64, vbox)
        print(f"{name}: {len(m.elements)} cubes -> {p.name}")
        tier_views.append(render_view(collect_world_quads(m), atlas_np, 30, 22, 420, 420, center, span, title))

    # Build true-scale 1:1 Lineup .bbmodel (all 4 tiers side-by-side!)
    lineup = ModelBuilder("tsukikage_lineup")
    offsets = [-96.0, -56.0, -4.0, 74.0]
    for (name, fn, *_), x_off in zip(specs, offsets):
        lineup.x_offset = x_off
        fn(lineup)
    lineup.x_offset = 0.0
    lp = save_bbmodel("tsukikage_lineup.bbmodel", lineup, png_path, b64, [16.0, 6.5, 0])
    print(f"tsukikage_lineup: {len(lineup.elements)} cubes -> {lp.name}")

    # Render lineup panorama + 4 individual closeups into preview_lineup.png
    pano = render_view(collect_world_quads(lineup), atlas_np, 12, 16, 1680, 560, (-2, 42, 0), 115.0, "True 1:1 Scale Progression Lineup (Tier 0 -> Tier 1 -> Tier 2 -> Tier 3)")
    sheet = Image.new("RGB", (1680, 980), (10, 13, 22))
    for i, tv in enumerate(tier_views):
        sheet.paste(tv, (i * 420, 0))
    sheet.paste(pano, (0, 420))
    preview_path = OUT / "preview_lineup.png"
    sheet.save(preview_path)
    print(f"Preview saved: {preview_path}")


if __name__ == "__main__":
    main()
