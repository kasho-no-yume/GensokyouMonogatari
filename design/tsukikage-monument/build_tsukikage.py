"""Build a monument-scale Blockbench (.bbmodel, Bedrock/GeckoLib format) redesign
of `tsukikage_circle` (月影水镜) + custom 256x256 pixel-art texture atlas + 4-view 3D preview.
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
    return str(uuid5(NAMESPACE_URL, f"gensokyou:tsukikage_monument/{key}"))


# =============================================================================
# 1. Procedural Pixel-Art Texture Atlas (256x256)
# =============================================================================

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


def build_texture_atlas() -> Image.Image:
    img = Image.new("RGBA", (TEX_SIZE, TEX_SIZE), (26, 30, 42, 255))
    px = img.load()

    # --- Tile 0: Water-Mirror Surface (0..64, 0..64) ---
    cx, cy = 31.5, 31.5
    for y in range(64):
        for x in range(64):
            dx, dy = x - cx, y - cy
            r = math.hypot(dx, dy) / 32.0
            # Deep indigo-blue edge -> twilight cerulean -> luminous moon reflection center
            ripple = math.sin(r * 26.0) * 0.5 + 0.5
            ring_glow = max(0.0, 1.0 - abs(r - 0.52) * 14.0) * 0.25 + max(0.0, 1.0 - abs(r - 0.78) * 16.0) * 0.18
            # Moon disc reflection slightly offset for poetic composition
            mr = math.hypot(x - 31.5, y - 31.5)
            moon_disc = max(0.0, 1.0 - mr / 11.5)
            moon_halo = math.exp(-(mr / 18.0) ** 2) * 0.55
            # Subtle crescent shadow bite on upper-right of reflection
            cr = math.hypot(x - 35.0, y - 28.0)
            crescent_mask = 1.0 if cr > 9.0 else max(0.35, (cr / 9.0) ** 2)

            base_r = 16 + 35 * (1.0 - min(1.0, r)) + 16 * ripple * (1.0 - r * 0.5)
            base_g = 36 + 75 * (1.0 - min(1.0, r)) + 26 * ripple * (1.0 - r * 0.5)
            base_b = 68 + 95 * (1.0 - min(1.0, r)) + 34 * ripple * (1.0 - r * 0.4)

            glow = moon_halo + ring_glow + (moon_disc ** 1.3) * 0.95 * crescent_mask
            rr = base_r + glow * 195
            gg = base_g + glow * 215
            bb = base_b + glow * 225

            # Tiny starlight glints
            if hash2(x, y, 7) > 0.985 and r > 0.38 and r < 0.92:
                rr, gg, bb = 225, 245, 255
            px[x, y] = clamp_rgb(rr, gg, bb)

    # --- Tile 1: Carved Moonlit Slate Side (64..96, 0..32) ---
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 11) - 0.5) * 14
            # Brick mortar courses
            mortar = (y in (0, 15, 16, 31)) or (y < 16 and x in (0, 15, 16, 31)) or (y >= 16 and x in (7, 8, 23, 24))
            bevel_hi = (y in (1, 17)) or (y < 16 and x in (1, 17)) or (y >= 16 and x in (9, 25))
            if mortar:
                c = (24 + n * 0.4, 28 + n * 0.4, 40 + n * 0.5)
            elif bevel_hi:
                c = (68 + n, 76 + n, 98 + n)
            else:
                c = (48 + n, 54 + n, 72 + n)
            px[64 + x, y] = clamp_rgb(*c)

    # --- Tile 2: Carved Moonlit Slate Top (96..128, 0..32) ---
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 23) - 0.5) * 12
            border = x in (0, 31) or y in (0, 31)
            inner = x in (1, 30) or y in (1, 30)
            dist_c = math.hypot(x - 15.5, y - 15.5)
            ring = abs(dist_c - 10.5) < 0.85
            if border:
                c = (28, 33, 46)
            elif ring:
                c = (84 + n * 0.5, 96 + n * 0.5, 122 + n * 0.5)
            elif inner:
                c = (68 + n, 76 + n, 98 + n)
            else:
                c = (50 + n, 56 + n, 74 + n)
            px[96 + x, y] = clamp_rgb(*c)

    # --- Tile 3: Rune-Carved Gold Trim Band (128..160, 0..32) ---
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
                # Deep indigo recessed band with glowing cyan lunar dots & gold chevrons
                c = (24 + n * 0.4, 30 + n * 0.4, 50 + n * 0.5)
                if 13 <= y <= 18 and (x % 8) in (3, 4):
                    c = (150, 230, 255)
                elif y in (10, 21) and (x % 8) in (1, 2, 5, 6):
                    c = (206, 170, 82)
            px[128 + x, y] = clamp_rgb(*c)

    # --- Tile 4: Midnight Indigo Lacquer Wood (160..192, 0..32) ---
    for y in range(32):
        for x in range(32):
            grain = math.sin(x * 0.9 + hash2(x, y // 4, 41) * 1.5) * 6
            n = (hash2(x, y, 43) - 0.5) * 6
            edge = -10 if x in (0, 31) else (8 if x in (1, 2) else 0)
            c = (28 + grain * 0.5 + n + edge * 0.5, 39 + grain * 0.7 + n + edge * 0.6, 70 + grain + n + edge)
            px[160 + x, y] = clamp_rgb(*c)

    # --- Tile 5: Antique Moon-Gold Metal (192..224, 0..32) ---
    for y in range(32):
        for x in range(32):
            sheen = math.sin((x + y) * 0.22) * 16
            n = (hash2(x, y, 53) - 0.5) * 10
            border = x in (0, 31) or y in (0, 31)
            hi = x in (1, 2) or y in (1, 2)
            if border:
                c = (132, 96, 38)
            elif hi:
                c = (248, 226, 146)
            else:
                c = (212 + sheen + n, 176 + sheen * 0.85 + n, 88 + sheen * 0.5 + n)
            px[192 + x, y] = clamp_rgb(*c)

    # --- Tile 6: Vermilion Ritual Lacquer & Gold Collar (224..256, 0..32) ---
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

    # --- Tile 7: Lantern Shoji Firebox (64..96, 32..64) ---
    for y in range(32):
        for x in range(32):
            frame = x < 3 or x >= 29 or y < 3 or y >= 29 or x in (15, 16) or y in (11, 20)
            if frame:
                n = (hash2(x, y, 71) - 0.5) * 8
                c = (36 + n, 42 + n, 58 + n)
            else:
                d = math.hypot(x - 15.5, y - 15.5) / 14.0
                glow = max(0.0, 1.0 - d * 0.55)
                # Warm-lunar pale gold-cyan lantern light
                c = (195 + 58 * glow, 232 + 22 * glow, 240 + 15 * glow)
            px[64 + x, 32 + y] = clamp_rgb(*c)

    # --- Tile 8: Pagoda Roof Tile Kawara (96..128, 32..64) ---
    for y in range(32):
        for x in range(32):
            rib = math.sin(x * math.pi / 4.0) * 14
            row_step = -14 if (y % 8 == 0) else (8 if (y % 8 == 1) else 0)
            n = (hash2(x, y, 83) - 0.5) * 8
            c = (32 + rib * 0.5 + row_step * 0.5 + n, 44 + rib * 0.65 + row_step * 0.6 + n, 74 + rib + row_step + n)
            px[96 + x, 32 + y] = clamp_rgb(*c)

    # --- Tile 9: Luminous Moon Crystal (128..160, 32..64) ---
    for y in range(32):
        for x in range(32):
            d = math.hypot(x - 15.5, y - 15.5) / 18.0
            facet = ((x + y) // 6 + (x - y) // 8) % 2 * 14
            c = (
                205 + (1.0 - d) * 48 - facet * 0.5,
                240 + (1.0 - d) * 15 - facet * 0.2,
                252,
            )
            if x in (0, 31) or y in (0, 31):
                c = (145, 212, 240)
            px[128 + x, 32 + y] = clamp_rgb(*c)

    # --- Tile 10: Shimenawa Braided Hemp (160..192, 32..64) ---
    for y in range(32):
        for x in range(32):
            twist = math.sin((x + y * 1.4) * 0.75) * 22
            n = (hash2(x, y, 101) - 0.5) * 12
            c = (196 + twist + n, 168 + twist * 0.85 + n, 106 + twist * 0.6 + n)
            px[160 + x, 32 + y] = clamp_rgb(*c)

    # --- Tile 11: Sacred White Shide Paper (192..224, 32..64) ---
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 113) - 0.5) * 6
            fold = -12 if y in (10, 21) else (6 if y in (11, 22) else 0)
            border = -16 if (x in (0, 31) or y in (0, 31)) else 0
            c = (242 + fold + border + n, 238 + fold + border + n, 228 + fold + border + n)
            if 13 <= x <= 18 and 4 <= y <= 7:
                c = (188, 52, 54)  # tiny vermilion shrine seal
            px[192 + x, 32 + y] = clamp_rgb(*c)

    # --- Tile 12a: Lotus Pad (224..240, 32..64) & 12b: Lotus Blossom (240..256, 32..64) ---
    for y in range(32):
        for x in range(16):
            n = (hash2(x, y, 127) - 0.5) * 10
            vein = 14 if (abs(x - 8) <= 1 or abs(y - 16) <= 1) else 0
            c = (38 + vein * 0.5 + n, 108 + vein + n, 94 + vein * 0.8 + n)
            px[224 + x, 32 + y] = clamp_rgb(*c)
        for x in range(16):
            t = y / 31.0
            n = (hash2(x, y, 131) - 0.5) * 6
            # Pale lunar pink-white lotus petal gradient
            c = (232 + 20 * (1 - t) + n, 188 + 56 * (1 - t) + n, 208 + 44 * (1 - t) + n)
            px[240 + x, 32 + y] = clamp_rgb(*c)

    # --- Tile 13: Gold-Inlaid Crescent Blade (0..64, 64..96) ---
    for y in range(32):
        for x in range(64):
            n = (hash2(x, y, 139) - 0.5) * 8
            if y < 5 or y >= 27:
                # Outer gilded bevel
                sheen = math.sin(x * 0.2) * 14
                c = (228 + sheen + n, 192 + sheen * 0.8 + n, 96 + sheen * 0.4 + n)
            elif y in (5, 26):
                c = (130, 96, 36)
            elif 12 <= y <= 19:
                # Luminous cyan-silver lunar vein along center
                c = (165 + n, 232 + n, 252)
            else:
                # Dark celestial indigo inlay
                c = (28 + n, 38 + n, 68 + n)
            px[x, 64 + y] = clamp_rgb(*c)

    return img


# Named UV rectangles [u1, v1, u2, v2]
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
}


# =============================================================================
# 2. Blockbench Bedrock / GeckoLib Scene Builder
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
            "uuid": uid(f"grp/{len(self.outliner)}/{len(self.group_stack)}/{name}/{self._counter}"),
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

    def cube(
        self,
        name: str,
        center,
        size,
        mat="slate_side",
        top_mat=None,
        rotation=(0.0, 0.0, 0.0),
        origin=None,
    ):
        cx, cy, cz = center
        sx, sy, sz = size
        frm = [round(cx - sx / 2.0, 4), round(cy - sy / 2.0, 4), round(cz - sz / 2.0, 4)]
        to = [round(cx + sx / 2.0, 4), round(cy + sy / 2.0, 4), round(cz + sz / 2.0, 4)]
        org = [round(float(v), 4) for v in (origin if origin is not None else center)]
        rot = [round(float(v), 4) for v in rotation]
        self._counter += 1
        u = uid(f"cube/{self._counter}/{name}")
        side_uv = UV[mat]
        up_uv = UV[top_mat or mat]
        faces = {}
        for f in ("north", "east", "south", "west", "up", "down"):
            fuv = up_uv if f in ("up", "down") else side_uv
            faces[f] = {"uv": list(fuv), "texture": 0}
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


def build_tsukikage_model() -> ModelBuilder:
    m = ModelBuilder("tsukikage_grand_mirror")
    m.push_group("root", origin=(0, 0, 0))

    # -------------------------------------------------------------------------
    # A. Stepped Octagonal Foundation Dais (Y: 0 -> 8, 3x3 blocks = 48x48)
    # -------------------------------------------------------------------------
    m.push_group("base_plinth", origin=(0, 0, 0))
    # Lower octagonal tier (Y: 0 -> 4): 2 crossed slabs + 2 45-deg rotated slabs
    for idx, ry in enumerate((0, 45)):
        m.cube(f"dais_lower_a_{idx}", (0, 2.0, 0), (46.0, 4.0, 19.1), "slate_side", "slate_top", rotation=(0, ry, 0))
        m.cube(f"dais_lower_b_{idx}", (0, 2.0, 0), (19.1, 4.0, 46.0), "slate_side", "slate_top", rotation=(0, ry, 0))
    # Upper octagonal tier (Y: 4 -> 8)
    for idx, ry in enumerate((0, 45)):
        m.cube(f"dais_upper_a_{idx}", (0, 6.0, 0), (40.0, 4.0, 16.6), "slate_side", "slate_top", rotation=(0, ry, 0))
        m.cube(f"dais_upper_b_{idx}", (0, 6.0, 0), (16.6, 4.0, 40.0), "slate_side", "slate_top", rotation=(0, ry, 0))
    # Recessed gold-rune trim collar wrapping upper dais (Y: 4.5 -> 6.5)
    for i in range(8):
        ang = i * 45.0
        rad = math.radians(ang)
        r = 20.1
        m.cube(
            f"dais_rune_band_{i}",
            (math.sin(rad) * r, 5.8, math.cos(rad) * r),
            (16.2, 2.0, 0.8),
            "rune_gold",
            "gold",
            rotation=(0, ang, 0),
        )
    # Four cardinal stone steps (front +Z is primary approach; all 4 sides stepped cleanly)
    for i, ang in enumerate((0, 90, 180, 270)):
        rad = math.radians(ang)
        m.cube(
            f"step_low_{i}",
            (math.sin(rad) * 23.2, 1.5, math.cos(rad) * 23.2),
            (12.0, 3.0, 3.2),
            "slate_side",
            "slate_top",
            rotation=(0, ang, 0),
        )
        m.cube(
            f"step_high_{i}",
            (math.sin(rad) * 20.6, 4.5, math.cos(rad) * 20.6),
            (10.4, 3.0, 2.6),
            "slate_side",
            "slate_top",
            rotation=(0, ang, 0),
        )
    m.pop_group()  # base_plinth

    # -------------------------------------------------------------------------
    # B. Octagonal Still Water-Mirror Basin & Floating Lotuses (Y: 8 -> 13)
    # -------------------------------------------------------------------------
    m.push_group("water_mirror_basin", origin=(0, 8, 0))
    # Eight-sided carved coping curb around basin
    for i in range(8):
        ang = i * 45.0
        rad = math.radians(ang)
        r = 16.5
        m.cube(
            f"basin_wall_{i}",
            (math.sin(rad) * r, 10.2, math.cos(rad) * r),
            (14.6, 4.4, 2.6),
            "slate_side",
            "slate_top",
            rotation=(0, ang, 0),
        )
        # Gilded lip trim along inner-top rim
        m.cube(
            f"basin_lip_{i}",
            (math.sin(rad) * (r - 0.2), 12.65, math.cos(rad) * (r - 0.2)),
            (14.8, 0.65, 3.0),
            "gold",
            "gold",
            rotation=(0, ang, 0),
        )
        # Corner gilded clasps at octagon vertices
        vang = ang + 22.5
        vrad = math.radians(vang)
        vr = 17.8
        m.cube(
            f"basin_clasp_{i}",
            (math.sin(vrad) * vr, 10.8, math.cos(vrad) * vr),
            (2.2, 4.8, 2.2),
            "gold",
            "gold",
            rotation=(0, vang, 0),
        )

    # Luminous Still Water-Mirror surface (exact octagon inscribed inside basin walls, Y = 11.2)
    # 4 crossed slabs (30.2 x 12.5) at 0/45/90/135 deg -> crisp octagon with zero corner poke-through
    for wi, wry in enumerate((0, 45, 90, 135)):
        m.cube(
            f"water_surface_{wi}",
            (0, 11.1 + wi * 0.01, 0),
            (30.2, 0.7, 12.5),
            "water",
            "water",
            rotation=(0, wry, 0),
        )
    # Central water-mirror reflection disc (so the full 64x64 moon reflection UV maps cleanly onto center!)
    m.cube("water_reflection_disc", (0, 11.48, 0), (21.2, 0.08, 21.2), "water", "water", rotation=(0, 0, 0))

    # Three poetic floating lotus pads + pale lunar blossoms on the water mirror
    lotuses = [
        (-8.5, 6.8, 15, True),
        (9.2, 4.5, -25, True),
        (-5.2, -9.2, 40, False),
        (7.5, -7.8, 12, True),
    ]
    for idx, (lx, lz, lrot, has_bloom) in enumerate(lotuses):
        m.cube(f"lotus_pad_{idx}", (lx, 11.65, lz), (4.6, 0.35, 4.6), "lotus_pad", "lotus_pad", rotation=(0, lrot, 0))
        if has_bloom:
            for p in range(4):
                pa = lrot + p * 90
                pr = math.radians(pa)
                m.cube(
                    f"lotus_petal_{idx}_{p}",
                    (lx + math.sin(pr) * 0.9, 12.45, lz + math.cos(pr) * 0.9),
                    (1.5, 1.5, 0.5),
                    "lotus_petal",
                    "lotus_petal",
                    rotation=(28, pa, 0),
                )
            m.cube(f"lotus_heart_{idx}", (lx, 12.5, lz), (1.0, 1.0, 1.0), "crystal", "crystal", rotation=(0, lrot + 45, 0))
    m.pop_group()  # water_mirror_basin

    # -------------------------------------------------------------------------
    # C. Four Corner Snow-Viewing Stone Lanterns (雪见石灯笼, Y: 4 -> 28.5)
    # -------------------------------------------------------------------------
    m.push_group("corner_toro_lanterns", origin=(0, 4, 0))
    corners = [(-17.8, -17.8), (17.8, -17.8), (-17.8, 17.8), (17.8, 17.8)]
    for ci, (cx, cz) in enumerate(corners):
        m.push_group(f"toro_{ci}", origin=(cx, 4.0, cz))
        # Stepped pedestal foot
        m.cube(f"toro_foot_{ci}", (cx, 5.2, cz), (6.4, 2.4, 6.4), "slate_side", "slate_top")
        # Slender carved shaft
        m.cube(f"toro_shaft_{ci}", (cx, 11.0, cz), (3.4, 9.4, 3.4), "slate_side", "slate_top")
        # Gold collar ring
        m.cube(f"toro_collar_{ci}", (cx, 15.6, cz), (4.4, 1.0, 4.4), "gold", "gold")
        # Middle platform (中台)
        m.cube(f"toro_platform_{ci}", (cx, 16.9, cz), (6.6, 1.8, 6.6), "slate_side", "slate_top")
        # Glowing Shoji firebox (火袋)
        m.cube(f"toro_firebox_{ci}", (cx, 20.1, cz), (4.6, 4.8, 4.6), "shoji", "crystal")
        # 4 slim corner mullions around firebox
        for mx in (-2.2, 2.2):
            for mz in (-2.2, 2.2):
                m.cube(f"toro_post_{ci}_{mx}_{mz}", (cx + mx, 20.1, cz + mz), (0.8, 5.0, 0.8), "lacquer", "lacquer")
        # Layered Pagoda Roof (笠)
        m.cube(f"toro_roof_1_{ci}", (cx, 23.1, cz), (8.8, 1.3, 8.8), "roof", "roof")
        m.cube(f"toro_roof_2_{ci}", (cx, 24.4, cz), (6.6, 1.3, 6.6), "roof", "roof")
        m.cube(f"toro_roof_3_{ci}", (cx, 25.5, cz), (4.2, 1.0, 4.2), "roof", "roof")
        # 4 upturned corner eaves tips
        for ex, ez in ((-4.2, -4.2), (4.2, -4.2), (-4.2, 4.2), (4.2, 4.2)):
            m.cube(
                f"toro_eave_{ci}_{ex}_{ez}",
                (cx + ex, 23.5, cz + ez),
                (1.8, 0.8, 1.8),
                "gold",
                "gold",
                rotation=(14 if ez > 0 else -14, 0, -14 if ex > 0 else 14),
            )
        # Golden jewel finial (宝珠)
        m.cube(f"toro_finial_base_{ci}", (cx, 26.4, cz), (2.0, 0.9, 2.0), "gold", "gold")
        m.cube(f"toro_finial_orb_{ci}", (cx, 27.6, cz), (1.7, 1.7, 1.7), "crystal", "crystal", rotation=(0, 45, 0))
        m.pop_group()
    m.pop_group()  # corner_toro_lanterns

    # -------------------------------------------------------------------------
    # D. Twin Indigo-Lacquer Shrine Pillars, Torii Arch & Shimenawa (Z = -13.5)
    # -------------------------------------------------------------------------
    arch_z = -13.5
    m.push_group("shrine_arch", origin=(0, 8, arch_z))
    for side in (-1, 1):
        px = side * 15.6
        # Heavy stone base socket (龟腹)
        m.cube(f"pillar_base_{side}", (px, 9.8, arch_z), (5.4, 3.6, 5.4), "slate_side", "slate_top")
        m.cube(f"pillar_gold_foot_{side}", (px, 12.0, arch_z), (4.6, 1.1, 4.6), "gold", "gold")
        # Tall midnight-indigo lacquer shaft
        m.cube(f"pillar_shaft_{side}", (px, 29.0, arch_z), (3.4, 33.5, 3.4), "lacquer", "lacquer")
        # Vermilion ritual collars & gold ferrules
        for cy in (18.0, 32.5, 43.0):
            m.cube(f"pillar_collar_{side}_{cy}", (px, cy, arch_z), (4.1, 1.9, 4.1), "vermilion", "gold")
        # Pillar cap finial
        m.cube(f"pillar_cap_{side}", (px, 46.6, arch_z), (4.4, 1.6, 4.4), "gold", "gold")

    # Lower crossbeam (贯 / Nuki) with projecting ends
    m.cube("arch_nuki", (0, 40.0, arch_z), (38.6, 2.2, 2.2), "lacquer", "lacquer")
    for side in (-1, 1):
        m.cube(f"arch_nuki_cap_{side}", (side * 19.6, 40.0, arch_z), (1.2, 2.6, 2.6), "gold", "gold")
        # Gilded structural mounting brackets connecting Torii pillars forward to the giant crescent!
        m.cube(f"crescent_bracket_{side}", (side * 15.6, 40.0, arch_z + 2.4), (1.6, 1.8, 5.2), "gold", "gold")
    # Center shrine plaque (扁额) on crossbeam
    m.cube("arch_plaque_frame", (0, 43.0, arch_z + 0.6), (5.8, 6.2, 1.4), "gold", "gold")
    m.cube("arch_plaque_face", (0, 43.0, arch_z + 0.85), (4.2, 4.6, 1.2), "lacquer", "lacquer")
    m.cube("arch_plaque_emblem", (0, 43.0, arch_z + 1.15), (2.0, 2.0, 0.8), "crystal", "crystal", rotation=(0, 0, 45))

    # Upper sweeping Kasagi roof lintel (笠木) with upturned wings!
    m.cube("arch_kasagi_mid", (0, 46.6, arch_z), (35.6, 2.4, 4.4), "roof", "roof")
    m.cube("arch_kasagi_trim", (0, 45.2, arch_z), (34.0, 0.9, 3.2), "vermilion", "gold")
    for side in (-1, 1):
        m.cube(
            f"arch_kasagi_wing_{side}",
            (side * 20.8, 48.0, arch_z),
            (8.0, 2.3, 4.6),
            "roof",
            "roof",
            rotation=(0, 0, side * 16.0),
        )
        m.cube(
            f"arch_kasagi_tip_{side}",
            (side * 24.6, 49.1, arch_z),
            (1.7, 2.7, 5.0),
            "gold",
            "gold",
            rotation=(0, 0, side * 18.0),
        )

    # Braided Shimenawa rope hanging in catenary curve across arch (Y: 38.4 -> 36.6 -> 38.4)
    rope_segs = 9
    for i in range(rope_segs):
        t = (i + 0.5) / rope_segs
        u = (t - 0.5) * 2.0  # -1..1
        rx = u * 13.5
        ry = 38.4 - (1.0 - u * u) * 1.9
        thick = 2.3 - abs(u) * 0.8
        slope = math.degrees(math.atan2(3.8 * u, 13.5))
        m.cube(
            f"shimenawa_seg_{i}",
            (rx, ry, arch_z + 1.5),
            (3.3, thick, thick),
            "shimenawa",
            "shimenawa",
            rotation=(0, 0, slope),
        )

    # Animatable Shide (纸垂) zigzag paper talismans hanging cleanly in the open window
    m.push_group("shide_sway", origin=(0, 37.5, arch_z + 1.5))
    for si, sx in enumerate((-9.2, -4.6, 0.0, 4.6, 9.2)):
        u = sx / 13.5
        top_y = 37.4 - (1.0 - u * u) * 1.9
        # 3-step zigzag white paper strips
        m.cube(f"shide_{si}_a", (sx, top_y - 1.0, arch_z + 1.6), (1.25, 1.9, 0.35), "shide", "shide", rotation=(0, 0, 14))
        m.cube(f"shide_{si}_b", (sx + 0.50, top_y - 2.6, arch_z + 1.6), (1.25, 1.9, 0.35), "shide", "shide", rotation=(0, 0, -14))
        m.cube(f"shide_{si}_c", (sx, top_y - 4.1, arch_z + 1.6), (1.05, 1.7, 0.35), "shide", "shide", rotation=(0, 0, 12))
    m.pop_group()  # shide_sway
    m.pop_group()  # shrine_arch

    # -------------------------------------------------------------------------
    # E. Giant Gilded Crescent-Moon Crown Frame (centered at (0, 50.5, -8.8))
    # -------------------------------------------------------------------------
    crescent_cy = 50.5
    crescent_cz = -8.8
    crescent_r = 19.8
    m.push_group("crescent_monument", origin=(0, crescent_cy, crescent_cz))
    # Sweeping 228-degree upward-cradling crescent moon rising majestically above the Torii arch!
    segs = 15
    for i in range(segs):
        t = i / (segs - 1)  # 0..1
        theta_deg = -114.0 + t * 228.0
        theta = math.radians(theta_deg)
        cx = math.sin(theta) * crescent_r
        cy = crescent_cy - math.cos(theta) * crescent_r
        bell = math.cos(math.radians(theta_deg * 0.78))
        radial_h = 1.5 + max(0.0, bell) * 3.6
        depth_z = 2.0 + max(0.0, bell) * 1.2
        seg_len = 5.9
        m.cube(
            f"crescent_seg_{i}",
            (cx, cy, crescent_cz),
            (seg_len, radial_h, depth_z),
            "crescent",
            "gold",
            rotation=(0, 0, theta_deg),
        )
    # Sharp golden horn finials at both tips of the giant crescent
    for side in (-1, 1):
        theta_deg = side * 123.0
        theta = math.radians(theta_deg)
        hx = math.sin(theta) * (crescent_r - 0.5)
        hy = crescent_cy - math.cos(theta) * (crescent_r - 0.5)
        m.cube(
            f"crescent_horn_{side}",
            (hx, hy, crescent_cz),
            (3.2, 1.1, 1.5),
            "gold",
            "gold",
            rotation=(0, 0, theta_deg + side * 14),
        )
    m.pop_group()  # crescent_monument

    # -------------------------------------------------------------------------
    # F. Dual Counter-Rotating Lunar Armillary Rings (centered at (0, 31, 0))
    # -------------------------------------------------------------------------
    orb_y = 30.5
    # Outer ring bone (tilted for graceful 3D astrolabe composition)
    m.push_group("lunar_astrolabe_outer", origin=(0, orb_y, 0), rotation=(24.0, 0.0, -18.0))
    r_out = 12.6
    n_out = 12
    for i in range(n_out):
        ang = i * (360.0 / n_out)
        rad = math.radians(ang)
        m.cube(
            f"ring_out_{i}",
            (math.sin(rad) * r_out, orb_y, math.cos(rad) * r_out),
            (6.9, 1.1, 1.3),
            "gold",
            "gold",
            rotation=(0, ang, 0),
        )
        # 4 glowing lunar-phase pearl medallions at cardinal points of ring
        if i % 3 == 0:
            m.cube(
                f"ring_out_pearl_{i}",
                (math.sin(rad) * (r_out + 1.0), orb_y, math.cos(rad) * (r_out + 1.0)),
                (2.0, 2.0, 2.0),
                "crystal",
                "crystal",
                rotation=(0, ang + 45, 0),
            )
    m.pop_group()  # lunar_astrolabe_outer

    # Inner ring bone (counter-tilted)
    m.push_group("lunar_astrolabe_inner", origin=(0, orb_y, 0), rotation=(-28.0, 0.0, 22.0))
    r_in = 9.2
    n_in = 10
    for i in range(n_in):
        ang = i * (360.0 / n_in)
        rad = math.radians(ang)
        m.cube(
            f"ring_in_{i}",
            (math.sin(rad) * r_in, orb_y, math.cos(rad) * r_in),
            (6.1, 0.9, 1.0),
            "rune_gold",
            "gold",
            rotation=(0, ang, 0),
        )
    m.pop_group()  # lunar_astrolabe_inner

    # -------------------------------------------------------------------------
    # G. Hovering Faceted Moon Core & Orbiting Silver Petals (Y = 30.5)
    # -------------------------------------------------------------------------
    m.push_group("moon_core", origin=(0, orb_y, 0))
    # Stellated faceted lunar crystal orb (3 intersecting rotated cubes)
    m.cube("moon_crystal_a", (0, orb_y, 0), (6.4, 6.4, 6.4), "crystal", "crystal", rotation=(0, 0, 0))
    m.cube("moon_crystal_b", (0, orb_y, 0), (6.4, 6.4, 6.4), "crystal", "crystal", rotation=(45, 45, 0))
    m.cube("moon_crystal_c", (0, orb_y, 0), (6.4, 6.4, 6.4), "crystal", "crystal", rotation=(0, 45, 45))
    # Subtle golden equatorial clasp around orb
    for i in range(4):
        ang = i * 90.0 + 45.0
        rad = math.radians(ang)
        m.cube(
            f"moon_petal_{i}",
            (math.sin(rad) * 6.2, orb_y + (0.8 if i % 2 == 0 else -0.8), math.cos(rad) * 6.2),
            (1.2, 3.8, 0.6),
            "gold",
            "gold",
            rotation=(18, ang, 0),
        )
    # Slender vertical silver-moonlight resonance spire connecting orb to water mirror
    m.cube("moonbeam_needle_top", (0, orb_y - 7.0, 0), (1.1, 6.5, 1.1), "crystal", "crystal", rotation=(0, 45, 0))
    m.cube("moonbeam_needle_bot", (0, orb_y - 13.0, 0), (0.65, 5.2, 0.65), "crystal", "crystal", rotation=(0, 0, 0))
    m.pop_group()  # moon_core

    m.pop_group()  # root
    return m


def build_idle_animation() -> list:
    return [
        {
            "uuid": uid("anim/idle"),
            "name": "animation.tsukikage_grand_mirror.idle",
            "loop": "loop",
            "override": False,
            "length": 8.0,
            "snapping": 24,
            "selected": True,
            "anim_time_update": "",
            "blend_weight": "",
            "start_delay": "",
            "loop_delay": "",
            "animators": {
                uid("grp/0/1/lunar_astrolabe_outer"): {
                    "name": "lunar_astrolabe_outer",
                    "type": "bone",
                    "keyframes": [],
                }
            },
        }
    ]


def export_bbmodel(m: ModelBuilder, atlas: Image.Image) -> Path:
    png_path = OUT / "tsukikage_grand_mirror.png"
    atlas.save(png_path)

    buf = io.BytesIO()
    atlas.save(buf, format="PNG")
    b64 = base64.b64encode(buf.getvalue()).decode("ascii")

    # Find exact bone UUIDs for animations
    bone_uuids = {}

    def walk(nodes):
        for n in nodes:
            if isinstance(n, dict):
                bone_uuids[n["name"]] = n["uuid"]
                walk(n.get("children", []))

    walk(m.outliner)

    def kf(channel, t, x, y, z, key):
        return {
            "channel": channel,
            "data_points": [{"x": str(x), "y": str(y), "z": str(z)}],
            "uuid": uid(key),
            "time": t,
            "color": -1,
            "interpolation": "linear",
        }

    animations = [
        {
            "uuid": uid("anim/idle_v1"),
            "name": "idle",
            "loop": "loop",
            "override": False,
            "length": 8.0,
            "snapping": 24,
            "selected": True,
            "animators": {
                bone_uuids["lunar_astrolabe_outer"]: {
                    "name": "lunar_astrolabe_outer",
                    "type": "bone",
                    "keyframes": [
                        kf("rotation", 0.0, 0, 0, 0, "kf_out_0"),
                        kf("rotation", 8.0, 0, 360, 0, "kf_out_1"),
                    ],
                },
                bone_uuids["lunar_astrolabe_inner"]: {
                    "name": "lunar_astrolabe_inner",
                    "type": "bone",
                    "keyframes": [
                        kf("rotation", 0.0, 0, 0, 0, "kf_in_0"),
                        kf("rotation", 8.0, 0, -360, 0, "kf_in_1"),
                    ],
                },
                bone_uuids["moon_core"]: {
                    "name": "moon_core",
                    "type": "bone",
                    "keyframes": [
                        kf("position", 0.0, 0, 0, 0, "kf_mc_p0"),
                        kf("position", 4.0, 0, 1.8, 0, "kf_mc_p1"),
                        kf("position", 8.0, 0, 0, 0, "kf_mc_p2"),
                        kf("rotation", 0.0, 0, 0, 0, "kf_mc_r0"),
                        kf("rotation", 8.0, 0, 360, 0, "kf_mc_r1"),
                    ],
                },
                bone_uuids["shide_sway"]: {
                    "name": "shide_sway",
                    "type": "bone",
                    "keyframes": [
                        kf("rotation", 0.0, 0, 0, 0, "kf_sh_0"),
                        kf("rotation", 2.0, 5, 0, 0, "kf_sh_1"),
                        kf("rotation", 6.0, -5, 0, 0, "kf_sh_2"),
                        kf("rotation", 8.0, 0, 0, 0, "kf_sh_3"),
                    ],
                },
            },
        }
    ]

    doc = {
        "meta": {
            "format_version": "4.10",
            "model_format": "bedrock",
            "box_uv": False,
        },
        "name": m.name,
        "model_identifier": f"geometry.{m.name}",
        "visible_box": [3.5, 5.0, 0],
        "resolution": {"width": TEX_SIZE, "height": TEX_SIZE},
        "elements": m.elements,
        "outliner": m.outliner,
        "textures": [
            {
                "path": str(png_path),
                "name": "tsukikage_grand_mirror.png",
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
        "animations": animations,
    }

    bb_path = OUT / "tsukikage_grand_mirror.bbmodel"
    bb_path.write_text(json.dumps(doc, ensure_ascii=False, indent=2), encoding="utf-8")
    return bb_path


# =============================================================================
# 3. Lightweight 3D Software Rasterizer for 4-View Visual Verification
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
                # 6 faces of cube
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
                    u1, v1, u2, v2 = e["faces"][fname]["uv"]
                    quads.append((pts, (u1, v1, u2, v2), fname))

    walk(m.outliner, [])
    return quads


def render_view(quads, atlas_np, yaw_deg, pitch_deg, size=480, title=""):
    # Orthographic camera with subtle night-sky backdrop
    img = Image.new("RGB", (size, size), (14, 18, 30))
    draw = ImageDraw.Draw(img)

    yaw = math.radians(yaw_deg)
    pitch = math.radians(pitch_deg)
    cy, sy = math.cos(yaw), math.sin(yaw)
    cp, sp = math.cos(pitch), math.sin(pitch)
    # Camera basis (looking from cam_dir toward origin, +Y up)
    cam_dir = np.array([sy * cp, sp, cy * cp])
    right = np.array([cy, 0.0, -sy])
    up = np.cross(cam_dir, right)
    up /= np.linalg.norm(up)

    center = np.array([0.0, 32.0, 0.0])
    scale = size / 86.0
    light = np.array([0.45, 0.82, 0.52])
    light /= np.linalg.norm(light)

    # Painter's algorithm sorted by depth along cam_dir (furthest first)
    polys = []
    for pts, uv, _ in quads:
        rel = pts - center
        cam_x = rel @ right
        cam_y = rel @ up
        cam_z = rel @ cam_dir
        # Normal for shading
        n = np.cross(pts[1] - pts[0], pts[2] - pts[0])
        nl = np.linalg.norm(n)
        if nl < 1e-6:
            continue
        n /= nl
        # Sample average color from UV region
        u1, v1, u2, v2 = map(int, uv)
        patch = atlas_np[v1:v2, u1:u2, :3]
        col = patch.mean(axis=(0, 1))
        # Emissive boost for crystal, shoji, water
        is_glow = (u1 == 128 and v1 == 32) or (u1 == 64 and v1 == 32) or (u1 == 0 and v1 == 0)
        ndotl = max(0.0, abs(float(np.dot(n, light))))
        shade = 0.92 + 0.16 * ndotl if is_glow else 0.48 + 0.58 * ndotl
        rgb = tuple(max(0, min(255, int(c * shade))) for c in col)
        scr = [(size * 0.5 + cam_x[k] * scale, size * 0.54 - cam_y[k] * scale) for k in range(4)]
        polys.append((float(cam_z.mean()), scr, rgb))

    polys.sort(key=lambda item: item[0])
    for _, scr, rgb in polys:
        draw.polygon(scr, fill=rgb, outline=tuple(max(0, c - 18) for c in rgb))

    if title:
        draw.text((12, 10), title, fill=(215, 228, 245))
    return img


def render_4view(m: ModelBuilder, atlas: Image.Image) -> Path:
    quads = collect_world_quads(m)
    atlas_np = np.array(atlas)
    v1 = render_view(quads, atlas_np, yaw_deg=32, pitch_deg=24, title="3/4 Hero View")
    v2 = render_view(quads, atlas_np, yaw_deg=0, pitch_deg=8, title="Front Elevation")
    v3 = render_view(quads, atlas_np, yaw_deg=90, pitch_deg=8, title="Side Elevation")
    v4 = render_view(quads, atlas_np, yaw_deg=25, pitch_deg=72, title="Top-Down View")

    sheet = Image.new("RGB", (960, 960), (10, 13, 22))
    sheet.paste(v1, (0, 0))
    sheet.paste(v2, (480, 0))
    sheet.paste(v3, (0, 480))
    sheet.paste(v4, (480, 480))
    out_path = OUT / "preview_4view.png"
    sheet.save(out_path)
    return out_path


def main():
    atlas = build_texture_atlas()
    model = build_tsukikage_model()
    bb_path = export_bbmodel(model, atlas)
    preview_path = render_4view(model, atlas)
    print(f"Elements: {len(model.elements)}")
    print(f"Saved: {bb_path}")
    print(f"Preview: {preview_path}")


if __name__ == "__main__":
    main()
