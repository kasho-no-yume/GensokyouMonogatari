"""Build the 3-tier standalone Blockbench model progression (free format with continuous meshes)
for `gensokyou:oyamatsumi_circle` (大山祇神之座):
  - Tier 0: 磐座露坛 (Iwakura Outcrop, ~4.4 x 4.4 x 3.2 blocks, 4 pedestals)
  - Tier 1: 矿脉岩窟祠 (Vein Grotto Shrine, ~7.4 x 7.2 x 5.8 blocks, 8 pedestals)
  - Tier 2: 大山祇灵峰岩殿 (Oyamatsumi Grand Cavern Sanctuary, ~11.2 x 11.0 x 9.2 blocks, 12 pedestals)

Every tier strictly preserves the legacy multiblock's pedestal count and canonical (y, z, x) slot order:
  - Tier 0: 4 pedestals (`slot_0`..`slot_3`)
  - Tier 1: 8 pedestals (`slot_0`..`slot_7`)
  - Tier 2: 12 pedestals (`slot_0`..`slot_11`)

Each tier includes a seamless looping `idle` animation.
Preview offering placeholders are named `preview_item_*` so runtime exporters strip them cleanly.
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
    return str(uuid5(NAMESPACE_URL, f"gensokyou:oyamatsumi_shrine/{key}"))


def clamp_rgb(r, g, b, a=255):
    return (
        max(0, min(255, int(r))),
        max(0, min(255, int(g))),
        max(0, min(255, int(b))),
        max(0, min(255, int(a))),
    )


def hash2(x: int, y: int, seed: int = 0) -> float:
    n = (x * 374761393 + y * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0


# =============================================================================
# 1. Shared 256x256 Pixel-Art Texture Atlas (Mountain Deepslate, Layered Tuff,
#    Mossy Stone, Calcite Trim, Rich Ore Veins, Amethyst/Cinnabar/Star-Silver
#    Crystals, Aged Bronze, Shrine Cedar, Shimenawa & Shide, Miner Lantern)
# =============================================================================

UV = {
    "vein_pool":        (0,    0,  64,  64),  # 64x64 central mineral leyline basin
    "deepslate_wall":   (64,   0,  96,  32),  # 32x32 chiseled dark deepslate masonry
    "deepslate_top":    (96,   0, 128,  32),  # 32x32 carved deepslate slab top
    "tuff_cliff":       (128,  0, 160,  32),  # 32x32 stratified mountain tuff cliff
    "mossy_rock":       (160,  0, 192,  32),  # 32x32 damp mossy mountain boulder
    "calcite_trim":     (192,  0, 224,  32),  # 32x32 pale carved calcite step/trim
    "forged_bronze":    (224,  0, 256,  32),  # 32x32 aged shrine bronze & rivets
    "ore_copper":       (64,  32,  96,  64),  # 32x32 deepslate with raw copper veins
    "ore_iron_cinn":    (96,  32, 128,  64),  # 32x32 deepslate with spirit-iron & cinnabar
    "ore_lapis":        (128, 32, 160,  64),  # 32x32 deepslate with deep lapis flecks
    "amethyst":         (160, 32, 192,  64),  # 32x32 faceted luminous amethyst crystal
    "star_silver":      (192, 32, 224,  64),  # 32x32 pale astral silver-blue crystal
    "cinnabar":         (224, 32, 256,  64),  # 32x32 rich vermilion cinnabar crystal
    "dark_cedar":       (0,   64,  32,  96),  # 32x32 weathered dark shrine cedar wood
    "hemp_rope":        (32,  64,  64,  96),  # 32x32 braided shimenawa straw rope
    "shide_paper":      (64,  64,  96,  96),  # 32x32 crisp folded white shide paper
    "lantern_glow":     (96,  64, 128,  96),  # 32x32 warm golden miner lantern glass
    "waterfall":        (128, 64, 160,  96),  # 32x32 mineral spring mist cascade
    "pick_diamond":     (160, 64, 192,  96),  # 32x32 preview diamond pickaxe head
    "pick_iron":        (192, 64, 224,  96),  # 32x32 preview iron/spirit-iron head
    "pick_wood":        (224, 64, 256,  96),  # 32x32 preview wooden handle / oak
    "torii_stone":      (0,   96,  32, 128),  # 32x32 weathered granite torii stone
    "moss_cap":         (32,  96,  64, 128),  # 32x32 lush highland moss carpet
    "gold_inlay":       (64,  96,  96, 128),  # 32x32 gilded copper shrine trim
}


def build_texture_atlas() -> Image.Image:
    img = Image.new("RGBA", (TEX_SIZE, TEX_SIZE), (26, 28, 32, 255))
    px = img.load()

    # 0. Central Mineral Leyline Basin (0..64, 0..64)
    cx, cy = 31.5, 31.5
    for y in range(64):
        for x in range(64):
            r = math.hypot(x - cx, y - cy) / 32.0
            ang = math.atan2(y - cy, x - cx)
            cell = hash2(x // 3, y // 3, 1)
            fine = hash2(x, y, 2)
            vein_a = abs(math.sin(ang * 4.0 + r * 6.5) * 0.5 + (cell - 0.5) * 0.4) < 0.14
            ring = abs(r - 0.62) < 0.07 or abs(r - 0.30) < 0.06
            core = r < 0.24
            if core:
                g = max(0.0, 1.0 - r / 0.24)
                c = (155 + 80 * g, 118 + 95 * g, 235 + 20 * g)
            elif ring or (vein_a and r < 0.88):
                if (x + y) % 5 < 2:
                    c = (182 + fine * 45, 96 + fine * 40, 232)
                else:
                    c = (212 + fine * 35, 168 + fine * 30, 92)
            else:
                base = 34 + cell * 16 + fine * 8
                c = (base * 0.92, base * 0.96, base * 1.12)
            px[x, y] = clamp_rgb(*c)

    # 1. Deepslate Masonry Wall (64..96, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 11) - 0.5) * 14
            mortar = (y in (0, 15, 16, 31)) or (y < 16 and x in (0, 15, 16, 31)) or (y >= 16 and x in (7, 8, 23, 24))
            hi = (y in (1, 17)) or (y < 16 and x in (1, 17)) or (y >= 16 and x in (9, 25))
            if mortar:
                c = (26 + n * 0.4, 28 + n * 0.4, 34 + n * 0.4)
            elif hi:
                c = (74 + n, 78 + n, 88 + n)
            else:
                c = (52 + n, 55 + n, 63 + n)
            px[64 + x, y] = clamp_rgb(*c)

    # 2. Carved Deepslate Top (96..128, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 13) - 0.5) * 12
            border = (x < 2 or x >= 30 or y < 2 or y >= 30)
            inlay = (x in (5, 26) and 5 <= y <= 26) or (y in (5, 26) and 5 <= x <= 26)
            if inlay:
                c = (94 + n, 92 + n, 108 + n)
            elif border:
                c = (34 + n * 0.5, 36 + n * 0.5, 43 + n * 0.5)
            else:
                c = (60 + n, 64 + n, 72 + n)
            px[96 + x, y] = clamp_rgb(*c)

    # 3. Stratified Mountain Tuff Cliff (128..160, 0..32)
    for y in range(32):
        for x in range(32):
            strata = math.sin(y * 0.55 + math.sin(x * 0.25) * 1.4) * 14
            n = (hash2(x, y, 17) - 0.5) * 18
            b = 88 + strata + n
            px[128 + x, y] = clamp_rgb(b * 0.96, b * 0.98, b * 0.92)

    # 4. Mossy Mountain Boulder (160..192, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 19) - 0.5) * 16
            patch = hash2(x // 3, y // 3, 23)
            if (y < 10 and patch > 0.35) or patch > 0.64:
                c = (64 + n, 104 + n * 1.1, 56 + n * 0.8)
            else:
                b = 82 + n
                c = (b * 0.94, b * 0.97, b * 0.95)
            px[160 + x, y] = clamp_rgb(*c)

    # 5. Pale Carved Calcite Trim (192..224, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 29) - 0.5) * 14
            seam = (y in (0, 15, 31)) or (x in (0, 31))
            b = 186 + n if seam else 218 + n
            px[192 + x, y] = clamp_rgb(b, b * 0.98, b * 0.93)

    # 6. Aged Shrine Bronze (224..256, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 31) - 0.5) * 14
            rivet = (x in (4, 27) and y in (4, 27))
            patina = hash2(x // 4, y // 4, 37) > 0.78
            if rivet:
                c = (212 + n, 168 + n, 98)
            elif patina:
                c = (78 + n, 134 + n, 118 + n)
            else:
                c = (158 + n, 112 + n * 0.8, 66 + n * 0.6)
            px[224 + x, y] = clamp_rgb(*c)

    # 7. Copper Ore Vein in Deepslate (64..96, 32..64)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 41) - 0.5) * 14
            d = abs((x - y * 0.85) - 3 + math.sin(y * 0.35) * 3.0)
            if d < 2.2:
                c = (214 + n, 122 + n, 76 + n * 0.6)
            elif d < 3.6 and hash2(x, y, 43) > 0.45:
                c = (94 + n, 154 + n, 128 + n)
            else:
                c = (54 + n, 57 + n, 65 + n)
            px[64 + x, 32 + y] = clamp_rgb(*c)

    # 8. Spirit-Iron & Cinnabar Ore Vein (96..128, 32..64)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 47) - 0.5) * 14
            p = hash2(x // 3, y // 3, 53)
            if p > 0.78:
                c = (224 + n, 68 + n * 0.5, 56 + n * 0.5)  # cinnabar red
            elif p > 0.60:
                c = (176 + n, 192 + n, 212 + n)  # spirit-iron glint
            else:
                c = (52 + n, 54 + n, 62 + n)
            px[96 + x, 32 + y] = clamp_rgb(*c)

    # 9. Lapis Ore Vein (128..160, 32..64)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 59) - 0.5) * 14
            p = hash2(x // 3, y // 3, 61)
            if p > 0.66:
                c = (46 + n * 0.5, 88 + n, 198 + n)
            else:
                c = (54 + n, 58 + n, 68 + n)
            px[128 + x, 32 + y] = clamp_rgb(*c)

    # 10. Faceted Amethyst Crystal (160..192, 32..64)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 67) - 0.5) * 14
            ridge = abs((x - 16) + (y - 16) * 0.35) < 2.2 or y < 5
            if ridge:
                c = (226 + n, 174 + n, 252)
            else:
                grad = 1.0 - y / 38.0
                c = (132 + 54 * grad + n, 68 + 48 * grad + n, 198 + 42 * grad + n)
            px[160 + x, 32 + y] = clamp_rgb(*c)

    # 11. Star-Silver Crystal (192..224, 32..64)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 71) - 0.5) * 12
            ridge = abs(x - 16) < 2.0 or y < 6
            if ridge:
                c = (232 + n, 244 + n, 255)
            else:
                grad = 1.0 - y / 40.0
                c = (158 + 52 * grad + n, 188 + 46 * grad + n, 224 + 28 * grad + n)
            px[192 + x, 32 + y] = clamp_rgb(*c)

    # 12. Cinnabar Crystal (224..256, 32..64)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 73) - 0.5) * 12
            ridge = abs(x - 16) < 2.0 or y < 5
            if ridge:
                c = (255, 138 + n, 108 + n)
            else:
                grad = 1.0 - y / 36.0
                c = (182 + 58 * grad + n, 42 + 34 * grad + n, 38 + 26 * grad + n)
            px[224 + x, 32 + y] = clamp_rgb(*c)

    # 13. Weathered Dark Shrine Cedar (0..32, 64..96)
    for y in range(32):
        for x in range(32):
            grain = math.sin(x * 0.9 + hash2(x // 2, y // 4, 79) * 2.5) * 10
            n = (hash2(x, y, 83) - 0.5) * 10
            c = (78 + grain + n, 54 + grain * 0.7 + n, 39 + grain * 0.5 + n)
            px[x, 64 + y] = clamp_rgb(*c)

    # 14. Braided Shimenawa Rope (32..64, 64..96)
    for y in range(32):
        for x in range(32):
            twist = math.sin((x + y) * 0.65) * 18
            n = (hash2(x, y, 89) - 0.5) * 12
            c = (184 + twist + n, 152 + twist * 0.8 + n, 94 + twist * 0.6 + n)
            px[32 + x, 64 + y] = clamp_rgb(*c)

    # 15. Crisp White Shide Paper (64..96, 64..96)
    for y in range(32):
        for x in range(32):
            fold = 12 if ((x + y) // 8) % 2 == 0 else -8
            n = (hash2(x, y, 97) - 0.5) * 8
            b = 236 + fold + n
            px[64 + x, 64 + y] = clamp_rgb(b, b * 0.99, b * 0.96)

    # 16. Warm Miner Lantern Glow (96..128, 64..96)
    for y in range(32):
        for x in range(32):
            frame = (x < 3 or x >= 29 or y < 3 or y >= 29 or x in (15, 16))
            if frame:
                c = (44, 42, 48)
            else:
                dist = math.hypot(x - 15.5, y - 15.5) / 14.0
                g = max(0.0, 1.0 - dist * 0.65)
                c = (255, 188 + 56 * g, 84 + 92 * g)
            px[96 + x, 64 + y] = clamp_rgb(*c)

    # 17. Mineral Spring Waterfall (128..160, 64..96)
    for y in range(32):
        for x in range(32):
            streak = math.sin(x * 1.1 + y * 0.25) * 24
            foam = hash2(x // 2, y // 4, 101) > 0.72
            if foam:
                c = (218, 240, 248)
            else:
                c = (94 + streak * 0.6, 168 + streak * 0.8, 206 + streak * 0.6)
            px[128 + x, 64 + y] = clamp_rgb(*c)

    # 18. Preview Diamond Pickaxe Head (160..192, 64..96)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 103) - 0.5) * 14
            edge = (x < 3 or x >= 29 or y < 3 or y >= 29)
            c = (52, 168, 174) if edge else (92 + n, 226 + n, 218 + n)
            px[160 + x, 64 + y] = clamp_rgb(*c)

    # 19. Preview Iron Pickaxe Head (192..224, 64..96)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 107) - 0.5) * 14
            edge = (x < 3 or x >= 29 or y < 3 or y >= 29)
            c = (132, 138, 148) if edge else (206 + n, 212 + n, 222 + n)
            px[192 + x, 64 + y] = clamp_rgb(*c)

    # 20. Preview Wooden Handle (224..256, 64..96)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 109) - 0.5) * 14
            c = (146 + n, 104 + n * 0.8, 62 + n * 0.6)
            px[224 + x, 64 + y] = clamp_rgb(*c)

    # 21. Weathered Granite Torii Stone (0..32, 96..128)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 113) - 0.5) * 20
            b = 128 + n
            px[x, 96 + y] = clamp_rgb(b * 0.98, b * 0.97, b * 0.94)

    # 22. Highland Moss Carpet (32..64, 96..128)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 127) - 0.5) * 18
            px[32 + x, 96 + y] = clamp_rgb(72 + n, 118 + n, 58 + n * 0.7)

    # 23. Gilded Shrine Trim (64..96, 96..128)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 131) - 0.5) * 14
            hi = (y in (3, 4, 27, 28))
            c = (242 + n, 204 + n, 112 + n) if hi else (202 + n, 158 + n, 76 + n)
            px[64 + x, 96 + y] = clamp_rgb(*c)

    return img


# =============================================================================
# 2. Blockbench `free` Model Builder (Continuous Meshes + Rotated Cubes)
# =============================================================================

def rot_matrix_zyx(rx_deg: float, ry_deg: float, rz_deg: float) -> np.ndarray:
    rx, ry, rz = map(math.radians, (rx_deg, ry_deg, rz_deg))
    cx, sx = math.cos(rx), math.sin(rx)
    cy, sy = math.cos(ry), math.sin(ry)
    cz, sz = math.cos(rz), math.sin(rz)
    Rx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]], dtype=float)
    Ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]], dtype=float)
    Rz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]], dtype=float)
    return Rz @ Ry @ Rx


def kf(channel: str, time: float, x: float, y: float, z: float, key: str, interp: str = "linear") -> dict:
    return {
        "channel": channel,
        "data_points": [{"x": str(round(x, 4)), "y": str(round(y, 4)), "z": str(round(z, 4))}],
        "uuid": uid(f"kf/{key}"),
        "time": round(time, 4),
        "color": -1,
        "interpolation": interp,
    }


class ModelBuilder:
    def __init__(self, model_name: str):
        self.model_name = model_name
        self.elements: list[dict] = []
        self.outliner: list = []
        self._stack: list[dict] = []
        self._counter = 0

    def _next_uid(self, tag: str) -> str:
        self._counter += 1
        return uid(f"{self.model_name}/{tag}/{self._counter}")

    def push_group(self, name: str, origin=(0.0, 0.0, 0.0), rotation=(0.0, 0.0, 0.0), color: int = 0) -> dict:
        g = {
            "name": name,
            "origin": [round(float(v), 4) for v in origin],
            "rotation": [round(float(v), 4) for v in rotation],
            "color": color,
            "uuid": uid(f"{self.model_name}/group/{name}"),
            "export": True,
            "mirror_uv": False,
            "isOpen": True,
            "locked": False,
            "visibility": True,
            "autouv": 0,
            "children": [],
        }
        if self._stack:
            self._stack[-1]["children"].append(g)
        else:
            self.outliner.append(g)
        self._stack.append(g)
        return g

    def pop_group(self):
        return self._stack.pop()

    def _attach(self, elem: dict):
        self.elements.append(elem)
        if self._stack:
            self._stack[-1]["children"].append(elem["uuid"])
        else:
            self.outliner.append(elem["uuid"])
        return elem

    def cube(
        self,
        name: str,
        center: tuple[float, float, float],
        size: tuple[float, float, float],
        side_mat: str,
        top_mat: str | None = None,
        bottom_mat: str | None = None,
        rotation=(0.0, 0.0, 0.0),
        origin=None,
    ):
        cx, cy, cz = center
        sx, sy, sz = size
        frm = [round(cx - sx / 2, 4), round(cy - sy / 2, 4), round(cz - sz / 2, 4)]
        to = [round(cx + sx / 2, 4), round(cy + sy / 2, 4), round(cz + sz / 2, 4)]
        org = [round(float(v), 4) for v in (origin if origin is not None else center)]
        top_m = top_mat or side_mat
        bot_m = bottom_mat or top_m
        faces = {
            "north": {"uv": list(UV[side_mat]), "texture": 0},
            "south": {"uv": list(UV[side_mat]), "texture": 0},
            "east":  {"uv": list(UV[side_mat]), "texture": 0},
            "west":  {"uv": list(UV[side_mat]), "texture": 0},
            "up":    {"uv": list(UV[top_m]),    "texture": 0},
            "down":  {"uv": list(UV[bot_m]),    "texture": 0},
        }
        elem = {
            "type": "cube",
            "name": name,
            "box_uv": False,
            "rescale": False,
            "locked": False,
            "from": frm,
            "to": to,
            "autouv": 0,
            "color": 0,
            "origin": org,
            "rotation": [round(float(v), 4) for v in rotation],
            "faces": faces,
            "uuid": self._next_uid(name),
            "visibility": True,
            "export": True,
        }
        return self._attach(elem)

    def profile_mesh(
        self,
        name: str,
        center: tuple[float, float, float],
        sides: int,
        rings: list[tuple[float, float]],
        materials: list[str],
        caps: tuple[str | None, str | None] | None = None,
        phase_deg: float | None = None,
        rotation=(0.0, 0.0, 0.0),
        scale_xz=(1.0, 1.0),
    ):
        cx, cy, cz = center
        vertices: dict[str, list[float]] = {}
        faces: dict[str, dict] = {}
        phase = math.radians(phase_deg) if phase_deg is not None else (-math.pi / sides)
        for j, (y, apothem) in enumerate(rings):
            r = apothem / math.cos(math.pi / sides)
            for i in range(sides):
                a = phase + i * math.tau / sides
                vx = round(r * math.sin(a) * scale_xz[0], 4)
                vz = round(r * math.cos(a) * scale_xz[1], 4)
                vertices[f"v{j:02x}{i:02x}"] = [vx, round(float(y), 4), vz]

        def add_face(indices, material: str):
            keys = [f"v{j:02x}{i % sides:02x}" for j, i in indices]
            u0, v0, u1, v1 = UV[material]
            uv = [(u0, v1), (u1, v1), (u1, v0), (u0, v0)]
            faces[f"f{len(faces):06x}"] = {
                "vertices": keys,
                "uv": {k: list(pt) for k, pt in zip(keys, uv)},
                "texture": 0,
            }

        n_rings = len(rings)
        for j, mat in enumerate(materials):
            k = (j + 1) % n_rings
            for i in range(sides):
                add_face([(j, i), (j, i + 1), (k, i + 1), (k, i)], mat)

        if caps is not None:
            for idx_ring, mat, is_top in [(0, caps[0], False), (n_rings - 1, caps[1], True)]:
                if mat is None:
                    continue
                y_cap = round(float(rings[idx_ring][0]), 4)
                ckey = f"vc{idx_ring:02x}"
                vertices[ckey] = [0.0, y_cap, 0.0]
                for i in range(0, sides, 2):
                    i1 = (i + 1) % sides
                    i2 = (i + 2) % sides
                    if sides % 2 == 1 and i + 1 == sides - 1:
                        klist = [ckey, f"v{idx_ring:02x}{i:02x}", f"v{idx_ring:02x}{i1:02x}"]
                    else:
                        klist = [ckey, f"v{idx_ring:02x}{i:02x}", f"v{idx_ring:02x}{i1:02x}", f"v{idx_ring:02x}{i2:02x}"]
                    if not is_top:
                        klist = klist[::-1]
                    u0, v0, u1, v1 = UV[mat]
                    max_r = max(1e-4, rings[idx_ring][1] / math.cos(math.pi / sides))
                    uv = {
                        k: [
                            round(u0 + (u1 - u0) * (vertices[k][0] / max_r + 1.0) * 0.5, 3),
                            round(v0 + (v1 - v0) * (vertices[k][2] / max_r + 1.0) * 0.5, 3),
                        ]
                        for k in klist
                    }
                    faces[f"f{len(faces):06x}"] = {"vertices": klist, "uv": uv, "texture": 0}

        elem = {
            "type": "mesh",
            "name": name,
            "uuid": self._next_uid(name),
            "origin": [round(float(cx), 4), round(float(cy), 4), round(float(cz), 4)],
            "rotation": [round(float(v), 4) for v in rotation],
            "vertices": vertices,
            "faces": faces,
            "shading": "flat",
            "visibility": True,
            "export": True,
        }
        return self._attach(elem)

    def rock_spire_mesh(
        self,
        name: str,
        base_center: tuple[float, float, float],
        height: float,
        base_r: float,
        tip_offset: tuple[float, float] = (0.0, 0.0),
        sides: int = 7,
        seed: int = 1,
        mat: str = "tuff_cliff",
        moss_mat: str = "mossy_rock",
        vein_mat: str = "ore_copper",
    ):
        cx, cy, cz = base_center
        tx, tz = tip_offset
        rings_spec = [
            (0.0, base_r, 0.0, 0.0),
            (height * 0.34, base_r * 0.88, tx * 0.28, tz * 0.28),
            (height * 0.70, base_r * 0.56, tx * 0.68, tz * 0.68),
            (height, base_r * 0.16, tx, tz),
        ]
        vertices = {}
        for j, (y, r, ox, oz) in enumerate(rings_spec):
            for i in range(sides):
                a = i * math.tau / sides + (j * 0.14)
                jitter = 0.82 + hash2(i + seed * 7, j + seed * 3, 211) * 0.36
                vx = round(ox + r * jitter * math.sin(a), 4)
                vz = round(oz + r * jitter * math.cos(a), 4)
                vertices[f"v{j:02x}{i:02x}"] = [vx, round(y, 4), vz]

        faces = {}
        for j in range(len(rings_spec) - 1):
            for i in range(sides):
                if i == seed % sides and j < 2:
                    m = vein_mat
                elif j == 2 and (i + seed) % 3 == 0:
                    m = moss_mat
                else:
                    m = mat
                u0, v0, u1, v1 = UV[m]
                keys = [
                    f"v{j:02x}{i:02x}",
                    f"v{j:02x}{(i + 1) % sides:02x}",
                    f"v{j + 1:02x}{(i + 1) % sides:02x}",
                    f"v{j + 1:02x}{i:02x}",
                ]
                faces[f"f{len(faces):06x}"] = {
                    "vertices": keys,
                    "uv": {k: list(pt) for k, pt in zip(keys, [(u0, v1), (u1, v1), (u1, v0), (u0, v0)])},
                    "texture": 0,
                }
        tip_key = "vtip"
        vertices[tip_key] = [round(tx, 4), round(height + base_r * 0.14, 4), round(tz, 4)]
        u0, v0, u1, v1 = UV[moss_mat]
        last_j = len(rings_spec) - 1
        for i in range(sides):
            keys = [f"v{last_j:02x}{i:02x}", f"v{last_j:02x}{(i + 1) % sides:02x}", tip_key]
            faces[f"f{len(faces):06x}"] = {
                "vertices": keys,
                "uv": {k: list(pt) for k, pt in zip(keys, [(u0, v1), (u1, v1), ((u0 + u1) * 0.5, v0)])},
                "texture": 0,
            }

        elem = {
            "type": "mesh",
            "name": name,
            "uuid": self._next_uid(name),
            "origin": [round(float(cx), 4), round(float(cy), 4), round(float(cz), 4)],
            "rotation": [0.0, 0.0, 0.0],
            "vertices": vertices,
            "faces": faces,
            "shading": "flat",
            "visibility": True,
            "export": True,
        }
        return self._attach(elem)

    def sloped_ramp_mesh(
        self,
        name: str,
        center: tuple[float, float, float],
        width: float,
        length: float,
        h_low: float,
        h_high: float,
        direction: str = "+Z",
        top_mat: str = "calcite_trim",
        side_mat: str = "deepslate_wall",
    ):
        cx, cy, cz = center
        hw, hl = width / 2.0, length / 2.0
        pts = {
            "b0": [-hw, 0.0, -hl],
            "b1": [hw,  0.0, -hl],
            "b2": [hw,  0.0,  hl],
            "b3": [-hw, 0.0,  hl],
            "t0": [-hw, h_high, -hl],
            "t1": [hw,  h_high, -hl],
            "t2": [hw,  h_low,   hl],
            "t3": [-hw, h_low,   hl],
        }
        rot_y = {"+Z": 0.0, "-Z": 180.0, "+X": 90.0, "-X": -90.0}[direction]
        faces = {}

        def fquad(keys, mat):
            u0, v0, u1, v1 = UV[mat]
            faces[f"f{len(faces):06x}"] = {
                "vertices": keys,
                "uv": {k: list(pt) for k, pt in zip(keys, [(u0, v1), (u1, v1), (u1, v0), (u0, v0)])},
                "texture": 0,
            }

        fquad(["t3", "t2", "t1", "t0"], top_mat)
        fquad(["b1", "b0", "t0", "t1"], side_mat)
        fquad(["b3", "b2", "t2", "t3"], side_mat)
        fquad(["b2", "b1", "t1", "t2"], side_mat)
        fquad(["b0", "b3", "t3", "t0"], side_mat)
        fquad(["b0", "b1", "b2", "b3"], side_mat)

        elem = {
            "type": "mesh",
            "name": name,
            "uuid": self._next_uid(name),
            "origin": [round(float(cx), 4), round(float(cy), 4), round(float(cz), 4)],
            "rotation": [0.0, rot_y, 0.0],
            "vertices": {k: [round(v, 4) for v in p] for k, p in pts.items()},
            "faces": faces,
            "shading": "flat",
            "visibility": True,
            "export": True,
        }
        return self._attach(elem)

    def rock_arch_mesh(
        self,
        name: str,
        p_start: tuple[float, float, float],
        p_mid: tuple[float, float, float],
        p_end: tuple[float, float, float],
        radius_start: float,
        radius_mid: float,
        radius_end: float,
        segments: int = 8,
        sides: int = 6,
        mat: str = "tuff_cliff",
        vein_mat: str = "ore_lapis",
    ):
        """Continuous curved mountain rock arch spanning asymmetrically between two peaks."""
        p0 = np.array(p_start, dtype=float)
        p1 = np.array(p_mid, dtype=float)
        p2 = np.array(p_end, dtype=float)
        origin = (p0 + p2) * 0.5
        vertices = {}
        faces = {}

        for s in range(segments + 1):
            t = s / segments
            pos = (1 - t) ** 2 * p0 + 2 * (1 - t) * t * p1 + t ** 2 * p2 - origin
            tang = 2 * (1 - t) * (p1 - p0) + 2 * t * (p2 - p1)
            tang = tang / max(1e-5, np.linalg.norm(tang))
            ref = np.array([0.0, 1.0, 0.0]) if abs(tang[1]) < 0.92 else np.array([1.0, 0.0, 0.0])
            u_ax = np.cross(tang, ref)
            u_ax /= np.linalg.norm(u_ax)
            v_ax = np.cross(u_ax, tang)
            rad = (1 - t) ** 2 * radius_start + 2 * (1 - t) * t * radius_mid + t ** 2 * radius_end
            for i in range(sides):
                ang = i * math.tau / sides + s * 0.12
                jitter = 0.88 + hash2(s * 5 + i, sides, 307) * 0.24
                pt = pos + (math.cos(ang) * u_ax + math.sin(ang) * v_ax) * (rad * jitter)
                vertices[f"v{s:02x}{i:02x}"] = [round(float(v), 4) for v in pt]

        for s in range(segments):
            for i in range(sides):
                m = vein_mat if (i == 1 and s in (2, 3, 5, 6)) else ("mossy_rock" if i == 4 else mat)
                u0, v0, u1, v1 = UV[m]
                keys = [
                    f"v{s:02x}{i:02x}",
                    f"v{s:02x}{(i + 1) % sides:02x}",
                    f"v{s + 1:02x}{(i + 1) % sides:02x}",
                    f"v{s + 1:02x}{i:02x}",
                ]
                faces[f"f{len(faces):06x}"] = {
                    "vertices": keys,
                    "uv": {k: list(pt) for k, pt in zip(keys, [(u0, v1), (u1, v1), (u1, v0), (u0, v0)])},
                    "texture": 0,
                }

        elem = {
            "type": "mesh",
            "name": name,
            "uuid": self._next_uid(name),
            "origin": [round(float(v), 4) for v in origin],
            "rotation": [0.0, 0.0, 0.0],
            "vertices": vertices,
            "faces": faces,
            "shading": "flat",
            "visibility": True,
            "export": True,
        }
        return self._attach(elem)


# =============================================================================
# 3. Reusable Sculptural Sub-Assemblies (Mineral Anvil Pedestals, Crystal
#    Clusters, Shimenawa + Shide, Miner Lanterns, Stone Torii)
# =============================================================================

def add_anvil_pedestal(
    m: ModelBuilder,
    idx: int,
    pos: tuple[float, float, float],
    scale: float = 1.0,
    style: str = "stone",
    preview_kind: str = "diamond",
):
    """Add a sculpted mountain-stone offering anvil pedestal + `slot_{idx}` bone
    carrying a strippable `preview_item_{idx}` pickaxe/mineral placeholder."""
    px, py, pz = pos
    s = scale
    # Sculpted octagonal flared stone pedestal with bronze/calcite collar
    rings = [
        (0.0,     5.8 * s),
        (2.4 * s, 5.2 * s),
        (6.4 * s, 3.6 * s),
        (9.2 * s, 5.6 * s),
        (11.0 * s, 6.0 * s),
        (11.0 * s, 4.4 * s),
        (9.6 * s, 4.0 * s),
    ]
    if style == "grand":
        mats = ["deepslate_wall", "forged_bronze", "calcite_trim", "gold_inlay", "forged_bronze", "deepslate_top"]
        top_cap = "vein_pool"
    elif style == "inner":
        mats = ["mossy_rock", "deepslate_wall", "calcite_trim", "forged_bronze", "deepslate_wall", "deepslate_top"]
        top_cap = "deepslate_top"
    else:
        mats = ["deepslate_wall", "tuff_cliff", "deepslate_wall", "forged_bronze", "calcite_trim", "deepslate_top"]
        top_cap = "deepslate_top"

    m.push_group(f"pedestal_body_{idx}", origin=(px, py, pz))
    m.profile_mesh(
        f"pedestal_anvil_{idx}",
        (px, py, pz),
        sides=8,
        rings=rings,
        materials=mats,
        caps=("deepslate_top", top_cap),
    )
    # Four corner bronze clasps on grand/standard pedestals
    if style in ("grand", "standard"):
        for c in range(4):
            a = math.radians(c * 90 + 45)
            m.cube(
                f"pedestal_clasp_{idx}_{c}",
                (px + math.sin(a) * 5.2 * s, py + 9.4 * s, pz + math.cos(a) * 5.2 * s),
                (1.5 * s, 3.4 * s, 1.5 * s),
                "gold_inlay" if style == "grand" else "forged_bronze",
                "forged_bronze",
                rotation=(0, c * 90 + 45, 0),
            )
    m.pop_group()

    # Offering display slot center (strictly >= 3.6u clearance above rim)
    slot_y = py + 15.2 * s
    m.push_group(f"slot_{idx}", origin=(px, slot_y, pz))
    if preview_kind in ("diamond", "iron"):
        head_mat = "pick_diamond" if preview_kind == "diamond" else "pick_iron"
        # Stylized pickaxe placeholder (clearly recognizable, strippable)
        m.cube(
            f"preview_item_{idx}_handle",
            (px, slot_y - 0.6 * s, pz),
            (1.1 * s, 6.2 * s, 1.1 * s),
            "pick_wood",
            "pick_wood",
            rotation=(0, 35, -28),
            origin=(px, slot_y, pz),
        )
        m.cube(
            f"preview_item_{idx}_head",
            (px + 1.4 * s, slot_y + 2.2 * s, pz),
            (6.2 * s, 1.4 * s, 1.3 * s),
            head_mat,
            head_mat,
            rotation=(0, 35, -28),
            origin=(px, slot_y, pz),
        )
    else:
        # Mineral / token crystal placeholder
        mat_tok = "amethyst" if preview_kind == "amethyst" else "cinnabar"
        m.profile_mesh(
            f"preview_item_{idx}_token",
            (px, slot_y - 2.6 * s, pz),
            sides=6,
            rings=[(0.0, 0.4 * s), (2.4 * s, 2.3 * s), (5.2 * s, 0.3 * s)],
            materials=[mat_tok, mat_tok],
            caps=None,
        )
    m.pop_group()
    return (round(px, 2), round(slot_y, 2), round(pz, 2))


def add_crystal_cluster(
    m: ModelBuilder,
    prefix: str,
    base: tuple[float, float, float],
    scale: float = 1.0,
    mat: str = "amethyst",
    count: int = 4,
    seed: int = 1,
):
    bx, by, bz = base
    for i in range(count):
        ang = i * math.tau / count + seed * 0.7
        tilt_x = math.cos(ang) * (14 + (i % 2) * 10)
        tilt_z = -math.sin(ang) * (14 + (i % 2) * 10)
        h = (9.5 + (i % 3) * 3.8) * scale
        r = (2.1 + (i % 2) * 0.7) * scale
        ox = math.sin(ang) * 1.8 * scale
        oz = math.cos(ang) * 1.8 * scale
        m.profile_mesh(
            f"{prefix}_{i}",
            (bx + ox, by, bz + oz),
            sides=5,
            rings=[(0.0, r), (h * 0.68, r * 0.82), (h, 0.2 * scale)],
            materials=[mat, mat],
            caps=(mat, None),
            rotation=(tilt_x, 0.0, tilt_z),
        )


def add_hanging_lantern(m: ModelBuilder, group_name: str, pivot: tuple[float, float, float], chain_len: float = 5.5, scale: float = 1.0):
    px, py, pz = pivot
    m.push_group(group_name, origin=(px, py, pz))
    m.cube(f"{group_name}_chain", (px, py - chain_len * 0.5, pz), (0.9 * scale, chain_len, 0.9 * scale), "forged_bronze")
    body_y = py - chain_len - 7.0 * scale
    m.profile_mesh(
        f"{group_name}_body",
        (px, body_y, pz),
        sides=6,
        rings=[(0.0, 2.0 * scale), (1.4 * scale, 3.4 * scale), (5.4 * scale, 3.4 * scale), (7.0 * scale, 2.2 * scale)],
        materials=["forged_bronze", "lantern_glow", "forged_bronze"],
        caps=("forged_bronze", "forged_bronze"),
    )
    m.pop_group()


def add_shide_tassels(m: ModelBuilder, group_name: str, pivot: tuple[float, float, float], span: float, count: int = 3, scale: float = 1.0, axis: str = "x"):
    px, py, pz = pivot
    m.push_group(group_name, origin=(px, py, pz))
    for i in range(count):
        t = 0.0 if count == 1 else (i / (count - 1) - 0.5) * span
        dx = t if axis == "x" else 0.0
        dz = t if axis == "z" else 0.0
        m.cube(f"{group_name}_top_{i}", (px + dx, py - 2.2 * scale, pz + dz), (1.8 * scale, 3.6 * scale, 0.5 * scale), "shide_paper")
        m.cube(f"{group_name}_bot_{i}", (px + dx + 0.6 * scale, py - 5.2 * scale, pz + dz), (1.8 * scale, 3.2 * scale, 0.5 * scale), "shide_paper", rotation=(0, 0, -12))
    m.pop_group()


# =============================================================================
# 4. Tier Builders (T0 -> T2)
# =============================================================================

def build_tier_0():
    """Tier 0: 磐座露坛 (~4.4 x 4.4 x 3.2 blocks, 4 pedestals)"""
    m = ModelBuilder("oyamatsumi_tier_0")
    m.push_group("root", origin=(0, 0, 0))

    m.push_group("static_body", origin=(0, 0, 0))
    # Octagonal sloped mountain deepslate plinth
    m.profile_mesh(
        "t0_plinth",
        (0, 0, 0),
        sides=8,
        rings=[(0.0, 34.0), (4.0, 32.5), (5.5, 30.0)],
        materials=["deepslate_wall", "calcite_trim"],
        caps=("deepslate_top", "deepslate_top"),
    )
    # Central recessed mineral leyline basin
    m.profile_mesh(
        "t0_basin",
        (0, 5.5, 0),
        sides=8,
        rings=[(0.0, 14.5), (3.8, 15.2), (5.4, 13.5), (5.4, 10.0), (2.2, 8.8)],
        materials=["deepslate_wall", "forged_bronze", "calcite_trim", "deepslate_wall"],
        caps=("deepslate_top", "vein_pool"),
    )
    # South (+Z) sloped calcite access ramp
    m.sloped_ramp_mesh("t0_south_steps", (0, 0, 34.5), width=13.0, length=7.5, h_low=0.8, h_high=5.5, direction="+Z")

    # Asymmetric Sacred Iwakura Rock Spire (North-West side) + embedded amethyst cluster
    m.rock_spire_mesh(
        "t0_iwakura_nw",
        (-16.5, 5.5, -14.5),
        height=40.0,
        base_r=11.0,
        tip_offset=(3.5, 2.5),
        sides=7,
        seed=5,
        mat="tuff_cliff",
        moss_mat="mossy_rock",
        vein_mat="ore_copper",
    )
    # Companion low mossy boulder (South-West edge)
    m.rock_spire_mesh(
        "t0_boulder_sw",
        (-21.0, 5.5, 13.0),
        height=13.0,
        base_r=6.8,
        tip_offset=(1.5, -1.0),
        sides=6,
        seed=9,
        mat="mossy_rock",
        moss_mat="moss_cap",
        vein_mat="ore_iron_cinn",
    )
    add_crystal_cluster(m, "t0_nw_amethyst", (-11.0, 14.0, -9.5), scale=0.85, mat="amethyst", count=3, seed=2)

    # Shimenawa rope snugly wrapped around the Iwakura boulder mid-waist
    m.profile_mesh(
        "t0_shimenawa",
        (-15.5, 16.0, -13.8),
        sides=8,
        rings=[(0.0, 7.6), (1.8, 8.3), (3.6, 7.5)],
        materials=["hemp_rope", "hemp_rope"],
        caps=(None, None),
        rotation=(3, 0, -5),
    )

    # Asymmetric North-East Wooden Miner Lantern Post
    m.cube("t0_post_vert", (17.5, 20.5, -15.5), (2.6, 30.0, 2.6), "dark_cedar", "forged_bronze")
    m.cube("t0_post_arm", (13.8, 34.0, -13.2), (10.5, 2.2, 2.2), "dark_cedar", "forged_bronze", rotation=(0, 30, 0))
    m.cube("t0_post_brace", (15.5, 29.8, -14.3), (2.0, 7.5, 2.0), "dark_cedar", rotation=(0, 30, 42))
    m.pop_group()  # static_body

    # 4 Pedestals in strict canonical (y, z, x) order: N, W, E, S
    ped_coords = [
        (0.0, 5.5, -26.5),   # slot_0: North
        (-26.5, 5.5, 0.0),   # slot_1: West
        (26.5, 5.5, 0.0),    # slot_2: East
        (0.0, 5.5, 26.5),    # slot_3: South
    ]
    slots = []
    kinds = ["diamond", "iron", "amethyst", "iron"]
    for i, (px, py, pz) in enumerate(ped_coords):
        slots.append(add_anvil_pedestal(m, i, (px, py, pz), scale=0.88, style="standard", preview_kind=kinds[i]))

    # Animated decorations
    add_hanging_lantern(m, "t0_lantern_swing", (10.5, 33.2, -11.2), chain_len=4.5, scale=0.9)
    add_shide_tassels(m, "t0_shide_sway", (-9.8, 16.5, -9.2), span=4.6, count=2, scale=0.82, axis="x")

    # Central hovering mineral crystal core
    m.push_group("t0_ore_core", origin=(0.0, 18.5, 0.0))
    m.profile_mesh(
        "t0_core_gem",
        (0.0, 14.0, 0.0),
        sides=6,
        rings=[(0.0, 0.4), (4.5, 4.0), (9.5, 0.3)],
        materials=["amethyst", "star_silver"],
        caps=None,
    )
    m.pop_group()

    m.pop_group()  # root

    # Seamless 6.0s idle animation
    idle_tracks = {
        "t0_ore_core": [
            kf("position", 0.0, 0, 0, 0, "t0_oc_p0"),
            kf("position", 3.0, 0, 2.0, 0, "t0_oc_p1"),
            kf("position", 6.0, 0, 0, 0, "t0_oc_p2"),
            kf("rotation", 0.0, 0, 0, 0, "t0_oc_r0"),
            kf("rotation", 6.0, 0, 360, 0, "t0_oc_r1"),
        ],
        "t0_lantern_swing": [
            kf("rotation", 0.0, 0, 0, -4.0, "t0_ls_0"),
            kf("rotation", 3.0, 0, 0, 4.0, "t0_ls_1"),
            kf("rotation", 6.0, 0, 0, -4.0, "t0_ls_2"),
        ],
        "t0_shide_sway": [
            kf("rotation", 0.0, -4.5, 0, 0, "t0_sh_0"),
            kf("rotation", 3.0, 4.5, 0, 0, "t0_sh_1"),
            kf("rotation", 6.0, -4.5, 0, 0, "t0_sh_2"),
        ],
    }
    for i in range(4):
        idle_tracks[f"slot_{i}"] = [
            kf("position", 0.0, 0, 0, 0, f"t0_s{i}_p0"),
            kf("position", 3.0, 0, 1.2, 0, f"t0_s{i}_p1"),
            kf("position", 6.0, 0, 0, 0, f"t0_s{i}_p2"),
            kf("rotation", 0.0, 0, 0, 0, f"t0_s{i}_r0"),
            kf("rotation", 6.0, 0, 360, 0, f"t0_s{i}_r1"),
        ]

    return m, slots, [{"name": "idle", "length": 6.0, "tracks": idle_tracks}]


def build_tier_1():
    """Tier 1: 矿脉岩窟祠 (~7.4 x 7.2 x 5.8 blocks, 8 pedestals)"""
    m = ModelBuilder("oyamatsumi_tier_1")
    m.push_group("root", origin=(0, 0, 0))

    m.push_group("static_body", origin=(0, 0, 0))
    # Two-tier 12-sided sloped mountain foundation
    m.profile_mesh(
        "t1_outer_plinth",
        (0, 0, 0),
        sides=12,
        rings=[(0.0, 56.0), (5.0, 54.0), (7.0, 51.0)],
        materials=["deepslate_wall", "calcite_trim"],
        caps=("deepslate_top", "deepslate_top"),
    )
    # Inner raised sanctuary terrace
    m.profile_mesh(
        "t1_inner_terrace",
        (0, 7.0, 0),
        sides=12,
        rings=[(0.0, 26.0), (3.5, 24.0)],
        materials=["ore_copper"],
        caps=("deepslate_top", "deepslate_top"),
    )
    # Central bronze-rimmed leyline well
    m.profile_mesh(
        "t1_central_well",
        (0, 10.5, 0),
        sides=8,
        rings=[(0.0, 16.5), (4.5, 17.5), (7.0, 15.0), (7.0, 11.5), (2.5, 10.0)],
        materials=["deepslate_wall", "forged_bronze", "gold_inlay", "deepslate_wall"],
        caps=("deepslate_top", "vein_pool"),
    )
    # 4 Mineral vein channels radiating along cardinal axes
    for idx, (dx, dz) in enumerate([(0, -1), (-1, 0), (1, 0), (0, 1)]):
        m.cube(
            f"t1_vein_ch_{idx}",
            (dx * 36.0, 7.4, dz * 36.0),
            (3.6 if dx == 0 else 24.0, 1.4, 24.0 if dx == 0 else 3.6),
            "ore_iron_cinn",
            "ore_iron_cinn",
        )
    # South (+Z) sloped access steps + stone lantern posts
    m.sloped_ramp_mesh("t1_south_steps", (0, 0, 57.0), width=18.0, length=10.5, h_low=1.0, h_high=7.0, direction="+Z")
    for side in (-1, 1):
        m.cube(f"t1_gate_post_{side}", (side * 11.2, 11.0, 56.0), (3.0, 14.0, 3.0), "torii_stone", "calcite_trim")
        m.cube(f"t1_gate_lamp_{side}", (side * 11.2, 19.8, 56.0), (3.6, 3.6, 3.6), "lantern_glow", "forged_bronze")

    # Asymmetric Semi-Open Grotto Backdrop: Towering NW & NE Peaks framing an open inner cavern
    # All 8 pedestals (including slot_0 at N, slot_1 at NW, slot_2 at NE) have generous clearance!
    m.rock_spire_mesh(
        "t1_grotto_peak_nw",
        (-42.0, 7.0, -38.0),
        height=78.0,
        base_r=15.0,
        tip_offset=(12.0, 9.0),
        sides=7,
        seed=13,
        mat="tuff_cliff",
        moss_mat="mossy_rock",
        vein_mat="ore_copper",
    )
    m.rock_spire_mesh(
        "t1_grotto_peak_ne",
        (42.0, 7.0, -34.0),
        height=60.0,
        base_r=14.0,
        tip_offset=(-10.0, 8.0),
        sides=7,
        seed=23,
        mat="tuff_cliff",
        moss_mat="moss_cap",
        vein_mat="ore_iron_cinn",
    )
    # Overhanging natural rock arch bridging NW and NE peaks high above slot_0 (y > 54u)
    m.rock_arch_mesh(
        "t1_grotto_arch",
        (-36.0, 56.0, -34.0),
        (0.0, 76.0, -46.0),
        (36.0, 48.0, -30.0),
        radius_start=8.2,
        radius_mid=7.2,
        radius_end=7.4,
        segments=9,
        sides=7,
        mat="tuff_cliff",
        vein_mat="ore_lapis",
    )
    # Embedded crystal clusters perched on the grotto cliff shoulders (well clear of slot_1/slot_2)
    add_crystal_cluster(m, "t1_cryst_nw", (-34.0, 32.0, -31.0), scale=1.15, mat="amethyst", count=4, seed=4)
    add_crystal_cluster(m, "t1_cryst_ne", (35.0, 26.0, -27.0), scale=1.05, mat="cinnabar", count=3, seed=7)

    # Asymmetric Shrine Timber Eave Beam & Shimenawa tucked high under the grotto arch
    m.cube("t1_eave_beam", (0.0, 58.0, -40.0), (50.0, 3.6, 4.0), "dark_cedar", "forged_bronze")
    m.cube("t1_shimenawa_bar", (0.0, 54.5, -39.2), (42.0, 3.4, 3.4), "hemp_rope", "hemp_rope")

    # Small South-West weathered miner cairn for visual balance
    m.rock_spire_mesh(
        "t1_cairn_sw",
        (-42.0, 7.0, 28.0),
        height=20.0,
        base_r=7.2,
        tip_offset=(2.0, -1.5),
        sides=6,
        seed=31,
        mat="mossy_rock",
        moss_mat="moss_cap",
        vein_mat="ore_copper",
    )
    m.pop_group()  # static_body

    # 8 Pedestals in strict canonical (y, z, x) order:
    #   slot_0: N (0, -3)
    #   slot_1: NW (-2, -2)
    #   slot_2: NE (2, -2)
    #   slot_3: W (-3, 0)
    #   slot_4: E (3, 0)
    #   slot_5: SW (-2, 2)
    #   slot_6: SE (2, 2)
    #   slot_7: S (0, 3)
    ped_specs = [
        ((0.0,   7.0, -43.0), "standard", "diamond"),  # slot_0: N
        ((-25.5, 7.0, -25.5), "inner",    "amethyst"), # slot_1: NW
        ((25.5,  7.0, -25.5), "inner",    "cinnabar"), # slot_2: NE
        ((-44.0, 7.0,   0.0), "standard", "iron"),     # slot_3: W
        ((44.0,  7.0,   0.0), "standard", "diamond"),  # slot_4: E
        ((-25.5, 7.0,  25.5), "inner",    "iron"),     # slot_5: SW
        ((25.5,  7.0,  25.5), "inner",    "amethyst"), # slot_6: SE
        ((0.0,   7.0,  44.0), "standard", "diamond"),  # slot_7: S
    ]
    slots = []
    for i, (pos, style, kind) in enumerate(ped_specs):
        sc = 0.86 if style == "inner" else 0.94
        slots.append(add_anvil_pedestal(m, i, pos, scale=sc, style=style, preview_kind=kind))

    # Animated decorations
    add_hanging_lantern(m, "t1_lantern_l", (-18.0, 56.0, -39.0), chain_len=7.0, scale=1.0)
    add_hanging_lantern(m, "t1_lantern_r", (18.0, 56.0, -39.0), chain_len=7.0, scale=1.0)
    add_shide_tassels(m, "t1_shide_sway", (0.0, 53.0, -38.2), span=26.0, count=3, scale=1.0, axis="x")

    # Central hovering amethyst octahedron core
    m.push_group("t1_ore_core", origin=(0.0, 30.0, 0.0))
    m.profile_mesh(
        "t1_core_crystal",
        (0.0, 23.0, 0.0),
        sides=6,
        rings=[(0.0, 0.4), (7.0, 5.8), (14.5, 0.4)],
        materials=["amethyst", "star_silver"],
        caps=None,
    )
    m.pop_group()

    # Orbiting mineral shard ring (4 small floating crystals)
    m.push_group("t1_shard_orbit", origin=(0.0, 32.0, 0.0))
    for k in range(4):
        ang = k * math.tau / 4 + math.pi / 4
        sx, sz = math.sin(ang) * 14.5, math.cos(ang) * 14.5
        mat_s = "cinnabar" if k % 2 == 0 else "star_silver"
        m.profile_mesh(
            f"t1_shard_{k}",
            (sx, 29.0, sz),
            sides=4,
            rings=[(0.0, 0.3), (3.0, 2.0), (6.0, 0.3)],
            materials=[mat_s, mat_s],
            caps=None,
            rotation=(12, k * 90, -10),
        )
    m.pop_group()

    m.pop_group()  # root

    # Seamless 8.0s idle animation
    idle_tracks = {
        "t1_ore_core": [
            kf("position", 0.0, 0, 0, 0, "t1_oc_p0"),
            kf("position", 4.0, 0, 2.8, 0, "t1_oc_p1"),
            kf("position", 8.0, 0, 0, 0, "t1_oc_p2"),
            kf("rotation", 0.0, 0, 0, 0, "t1_oc_r0"),
            kf("rotation", 8.0, 0, 360, 0, "t1_oc_r1"),
        ],
        "t1_shard_orbit": [
            kf("rotation", 0.0, 6.0, 0, 0, "t1_so_r0"),
            kf("rotation", 4.0, -6.0, -180, 0, "t1_so_r1"),
            kf("rotation", 8.0, 6.0, -360, 0, "t1_so_r2"),
            kf("position", 0.0, 0, 0, 0, "t1_so_p0"),
            kf("position", 4.0, 0, 1.8, 0, "t1_so_p1"),
            kf("position", 8.0, 0, 0, 0, "t1_so_p2"),
        ],
        "t1_lantern_l": [
            kf("rotation", 0.0, 0, 0, -4.5, "t1_ll_0"),
            kf("rotation", 4.0, 0, 0, 4.5, "t1_ll_1"),
            kf("rotation", 8.0, 0, 0, -4.5, "t1_ll_2"),
        ],
        "t1_lantern_r": [
            kf("rotation", 0.0, 0, 0, 4.5, "t1_lr_0"),
            kf("rotation", 4.0, 0, 0, -4.5, "t1_lr_1"),
            kf("rotation", 8.0, 0, 0, 4.5, "t1_lr_2"),
        ],
        "t1_shide_sway": [
            kf("rotation", 0.0, -5.0, 0, 0, "t1_sh_0"),
            kf("rotation", 4.0, 5.0, 0, 0, "t1_sh_1"),
            kf("rotation", 8.0, -5.0, 0, 0, "t1_sh_2"),
        ],
    }
    for i in range(8):
        idle_tracks[f"slot_{i}"] = [
            kf("position", 0.0, 0, 0, 0, f"t1_s{i}_p0"),
            kf("position", 4.0, 0, 1.4, 0, f"t1_s{i}_p1"),
            kf("position", 8.0, 0, 0, 0, f"t1_s{i}_p2"),
            kf("rotation", 0.0, 0, 0, 0, f"t1_s{i}_r0"),
            kf("rotation", 8.0, 0, 360, 0, f"t1_s{i}_r1"),
        ]

    return m, slots, [{"name": "idle", "length": 8.0, "tracks": idle_tracks}]


def build_tier_2():
    """Tier 2: 大山祇灵峰岩殿 (~11.2 x 11.0 x 9.2 blocks, 12 pedestals)"""
    m = ModelBuilder("oyamatsumi_tier_2")
    m.push_group("root", origin=(0, 0, 0))

    m.push_group("static_body", origin=(0, 0, 0))
    # 16-sided monumental stratified sanctuary plaza with recessed ore-vein ring
    m.profile_mesh(
        "t2_plaza_base",
        (0, 0, 0),
        sides=16,
        rings=[
            (0.0, 86.0),
            (6.0, 84.5),
            (8.5, 85.0),
            (8.5, 76.0),
            (5.5, 75.0),
            (5.5, 62.0),
            (8.5, 60.0),
        ],
        materials=["deepslate_wall", "calcite_trim", "forged_bronze", "deepslate_wall", "ore_lapis", "deepslate_wall"],
        caps=("deepslate_top", "deepslate_top"),
    )
    # Central raised 12-sided Iwakura main altar
    m.profile_mesh(
        "t2_central_altar",
        (0, 8.5, 0),
        sides=12,
        rings=[
            (0.0, 28.0),
            (5.0, 26.0),
            (10.0, 21.5),
            (14.0, 23.0),
            (15.5, 19.5),
            (15.5, 15.0),
            (9.5, 13.0),
        ],
        materials=["deepslate_wall", "ore_iron_cinn", "forged_bronze", "gold_inlay", "calcite_trim", "deepslate_wall"],
        caps=("deepslate_top", "vein_pool"),
    )
    # 4 Walkable sloped stone bridges spanning the outer mineral channel
    for d in ("+Z", "-Z", "+X", "-X"):
        bx = 73.0 if d == "+X" else (-73.0 if d == "-X" else 0.0)
        bz = 73.0 if d == "+Z" else (-73.0 if d == "-Z" else 0.0)
        m.sloped_ramp_mesh(f"t2_bridge_{d}", (bx, 0.0, bz), width=20.0, length=26.0, h_low=1.2, h_high=8.5, direction=d)
        # Low stone curb rails
        for side in (-1, 1):
            if d in ("+Z", "-Z"):
                rx, rz, sz = side * 10.8, bz, (2.2, 4.6, 22.0)
            else:
                rx, rz, sz = bx, side * 10.8, (22.0, 4.6, 2.2)
            m.cube(f"t2_rail_{d}_{side}", (rx, 9.8, rz), sz, "torii_stone", "calcite_trim")

    # Grand South (+Z) Weathered Stone Myojin Torii Gate — centered cleanly between slot_10 and slot_11!
    tz = 58.0
    for side in (-1, 1):
        m.profile_mesh(
            f"t2_torii_base_{side}",
            (side * 22.0, 8.5, tz),
            sides=8,
            rings=[(0.0, 6.2), (8.5, 4.8)],
            materials=["deepslate_wall"],
            caps=("deepslate_top", "forged_bronze"),
        )
        m.cube(
            f"t2_torii_col_{side}",
            (side * 22.0, 40.0, tz),
            (5.8, 60.0, 5.8),
            "torii_stone",
            "calcite_trim",
            rotation=(0, 0, -side * 2.5),
        )
    m.cube("t2_torii_nuki", (0.0, 57.0, tz), (58.0, 4.4, 4.2), "torii_stone", "forged_bronze")
    m.cube("t2_torii_kasagi_mid", (0.0, 69.0, tz), (60.0, 5.6, 6.8), "deepslate_wall", "gold_inlay")
    for side in (-1, 1):
        m.cube(
            f"t2_torii_wing_{side}",
            (side * 35.0, 71.8, tz),
            (16.0, 4.8, 6.4),
            "deepslate_wall",
            "gold_inlay",
            rotation=(0, 0, side * 16),
        )
    # Central bronze mountain-god tablet & thick shimenawa
    m.cube("t2_torii_tablet", (0.0, 63.0, tz + 1.0), (8.5, 11.0, 2.6), "forged_bronze", "gold_inlay")
    m.cube("t2_torii_rope", (0.0, 54.0, tz + 1.6), (42.0, 3.8, 3.8), "hemp_rope", "hemp_rope")

    # Monumental Asymmetric Mountain Landscape:
    # 1. Towering North-West Sovereign Peak (~9.2 blocks tall, pushed outward for wide walkway around slot_2)
    m.rock_spire_mesh(
        "t2_peak_nw_main",
        (-58.0, 8.5, -52.0),
        height=134.0,
        base_r=23.5,
        tip_offset=(14.0, 12.0),
        sides=7,
        seed=41,
        mat="tuff_cliff",
        moss_mat="mossy_rock",
        vein_mat="ore_copper",
    )
    m.rock_spire_mesh(
        "t2_peak_nw_shoulder",
        (-70.0, 8.5, -24.0),
        height=74.0,
        base_r=15.5,
        tip_offset=(6.0, -4.0),
        sides=6,
        seed=43,
        mat="deepslate_wall",
        moss_mat="moss_cap",
        vein_mat="ore_iron_cinn",
    )
    # 2. North-East Crystal Peak with Mineral Spring Waterfall pouring into outer ore channel
    m.rock_spire_mesh(
        "t2_peak_ne_main",
        (56.0, 8.5, -48.0),
        height=104.0,
        base_r=21.5,
        tip_offset=(-12.0, 10.0),
        sides=7,
        seed=47,
        mat="tuff_cliff",
        moss_mat="mossy_rock",
        vein_mat="ore_lapis",
    )
    # Sloped mineral waterfall cascading from NE peak into the plaza ore channel (clear of slot_3!)
    m.cube(
        "t2_waterfall_upper",
        (49.0, 44.0, -41.0),
        (9.0, 56.0, 3.0),
        "waterfall",
        "waterfall",
        rotation=(12, -40, -6),
    )
    m.cube(
        "t2_waterfall_splash",
        (45.0, 10.5, -36.0),
        (12.0, 4.2, 12.0),
        "waterfall",
        "waterfall",
        rotation=(0, 35, 0),
    )

    # 3. Sweeping Natural Mountain Rock Arch bridging NW & NE peaks behind the central oculus
    m.rock_arch_mesh(
        "t2_grand_rock_arch",
        (-50.0, 96.0, -44.0),
        (0.0, 124.0, -58.0),
        (48.0, 80.0, -40.0),
        radius_start=14.0,
        radius_mid=10.5,
        radius_end=11.5,
        segments=10,
        sides=7,
        mat="tuff_cliff",
        vein_mat="ore_lapis",
    )

    # Rich crystal formations embedded in the mountain walls
    add_crystal_cluster(m, "t2_cryst_nw", (-44.0, 44.0, -40.0), scale=1.65, mat="amethyst", count=5, seed=11)
    add_crystal_cluster(m, "t2_cryst_ne", (44.0, 38.0, -38.0), scale=1.55, mat="star_silver", count=4, seed=15)
    add_crystal_cluster(m, "t2_cryst_n", (-16.0, 14.0, -58.0), scale=1.25, mat="cinnabar", count=4, seed=19)

    # 4. Asymmetric South-West Shrine Wayside Lantern Shrine & Rock Outcrop
    m.rock_spire_mesh(
        "t2_outcrop_sw",
        (-56.0, 8.5, 42.0),
        height=44.0,
        base_r=14.0,
        tip_offset=(5.0, -4.0),
        sides=6,
        seed=53,
        mat="mossy_rock",
        moss_mat="moss_cap",
        vein_mat="ore_copper",
    )
    # Timber crane beam jutting from SW outcrop to hold a hanging miner lantern
    m.cube("t2_crane_sw", (-46.0, 42.0, 34.0), (18.0, 2.8, 2.8), "dark_cedar", "forged_bronze", rotation=(0, -38, 10))
    # East flank carved stone monolith pillar
    m.profile_mesh(
        "t2_monolith_se",
        (56.0, 8.5, 40.0),
        sides=6,
        rings=[(0.0, 9.0), (14.0, 7.2), (38.0, 5.4), (44.0, 6.8)],
        materials=["deepslate_wall", "torii_stone", "gold_inlay"],
        caps=("deepslate_top", "calcite_trim"),
    )
    m.cube("t2_crane_ne", (42.0, 56.0, -32.0), (16.0, 2.8, 2.8), "dark_cedar", "forged_bronze", rotation=(0, 42, -8))
    m.pop_group()  # static_body

    # 12 Pedestals in strict canonical (y, z, x) order:
    #   slot_0:  Outer N  (0, -7)
    #   slot_1:  Inner N  (0, -3)
    #   slot_2:  Inner NW (-2, -2)
    #   slot_3:  Inner NE (2, -2)
    #   slot_4:  Outer W  (-7, 0)
    #   slot_5:  Inner W  (-3, 0)
    #   slot_6:  Inner E  (3, 0)
    #   slot_7:  Outer E  (7, 0)
    #   slot_8:  Inner SW (-2, 2)
    #   slot_9:  Inner SE (2, 2)
    #   slot_10: Inner S  (0, 3)
    #   slot_11: Outer S  (0, 7)
    ped_specs = [
        ((0.0,   8.5, -74.0), "grand",    "diamond"),  # slot_0: Outer N
        ((0.0,   8.5, -42.0), "standard", "iron"),     # slot_1: Inner N
        ((-30.0, 8.5, -30.0), "inner",    "amethyst"), # slot_2: Inner NW
        ((30.0,  8.5, -30.0), "inner",    "cinnabar"), # slot_3: Inner NE
        ((-74.0, 8.5,   0.0), "grand",    "diamond"),  # slot_4: Outer W
        ((-42.0, 8.5,   0.0), "standard", "iron"),     # slot_5: Inner W
        ((42.0,  8.5,   0.0), "standard", "iron"),     # slot_6: Inner E
        ((74.0,  8.5,   0.0), "grand",    "diamond"),  # slot_7: Outer E
        ((-30.0, 8.5,  30.0), "inner",    "cinnabar"), # slot_8: Inner SW
        ((30.0,  8.5,  30.0), "inner",    "amethyst"), # slot_9: Inner SE
        ((0.0,   8.5,  42.0), "standard", "iron"),     # slot_10: Inner S
        ((0.0,   8.5,  74.0), "grand",    "diamond"),  # slot_11: Outer S
    ]
    slots = []
    for i, (pos, style, kind) in enumerate(ped_specs):
        sc = 1.08 if style == "grand" else (0.94 if style == "standard" else 0.88)
        slots.append(add_anvil_pedestal(m, i, pos, scale=sc, style=style, preview_kind=kind))

    # Animated decorations
    add_shide_tassels(m, "t2_torii_shide", (0.0, 52.0, tz + 2.2), span=30.0, count=4, scale=1.25, axis="x")
    add_hanging_lantern(m, "t2_lantern_sw", (-40.0, 41.5, 29.0), chain_len=7.5, scale=1.15)
    add_hanging_lantern(m, "t2_lantern_ne", (36.5, 55.0, -27.0), chain_len=8.0, scale=1.15)

    # Central Sovereign Star-Silver & Amethyst Core
    m.push_group("t2_ore_core", origin=(0.0, 44.0, 0.0))
    m.profile_mesh(
        "t2_core_gem_main",
        (0.0, 34.0, 0.0),
        sides=8,
        rings=[(0.0, 0.5), (9.5, 8.2), (19.5, 0.5)],
        materials=["star_silver", "amethyst"],
        caps=None,
    )
    m.pop_group()

    # Inner tilted orbiting crystal ring (6 amethyst & star-silver shards)
    m.push_group("t2_inner_orbit", origin=(0.0, 46.0, 0.0))
    for k in range(6):
        ang = k * math.tau / 6
        rx, rz = math.sin(ang) * 20.0, math.cos(ang) * 20.0
        ry = 44.0 + math.sin(ang * 2) * 3.0
        mat_k = "amethyst" if k % 2 == 0 else "star_silver"
        m.profile_mesh(
            f"t2_in_shard_{k}",
            (rx, ry, rz),
            sides=4,
            rings=[(0.0, 0.3), (3.6, 2.4), (7.5, 0.3)],
            materials=[mat_k, mat_k],
            caps=None,
            rotation=(18, k * 60, -14),
        )
    m.pop_group()

    # Outer counter-rotating ore & cinnabar constellation (6 larger faceted stones)
    m.push_group("t2_outer_orbit", origin=(0.0, 54.0, 0.0))
    for k in range(6):
        ang = k * math.tau / 6 + math.pi / 6
        rx, rz = math.sin(ang) * 33.0, math.cos(ang) * 33.0
        ry = 51.0 + math.cos(ang * 3) * 4.5
        mat_k = ["cinnabar", "ore_lapis", "gold_inlay"][k % 3]
        m.profile_mesh(
            f"t2_out_shard_{k}",
            (rx, ry, rz),
            sides=5,
            rings=[(0.0, 0.4), (4.2, 3.0), (8.4, 0.4)],
            materials=[mat_k, mat_k],
            caps=None,
            rotation=(-15, k * 60, 20),
        )
    m.pop_group()

    m.pop_group()  # root

    # Seamless 12.0s idle animation
    idle_tracks = {
        "t2_ore_core": [
            kf("position", 0.0, 0, 0, 0, "t2_oc_p0"),
            kf("position", 6.0, 0, 3.6, 0, "t2_oc_p1"),
            kf("position", 12.0, 0, 0, 0, "t2_oc_p2"),
            kf("rotation", 0.0, 0, 0, 0, "t2_oc_r0"),
            kf("rotation", 12.0, 0, 360, 0, "t2_oc_r1"),
        ],
        "t2_inner_orbit": [
            kf("rotation", 0.0, 8.0, 0, -5.0, "t2_io_r0"),
            kf("rotation", 6.0, -8.0, 180, 5.0, "t2_io_r1"),
            kf("rotation", 12.0, 8.0, 360, -5.0, "t2_io_r2"),
        ],
        "t2_outer_orbit": [
            kf("rotation", 0.0, -6.0, 0, 6.0, "t2_oo_r0"),
            kf("rotation", 6.0, 6.0, -180, -6.0, "t2_oo_r1"),
            kf("rotation", 12.0, -6.0, -360, 6.0, "t2_oo_r2"),
            kf("position", 0.0, 0, 0, 0, "t2_oo_p0"),
            kf("position", 6.0, 0, 2.4, 0, "t2_oo_p1"),
            kf("position", 12.0, 0, 0, 0, "t2_oo_p2"),
        ],
        "t2_torii_shide": [
            kf("rotation", 0.0, -5.5, 0, 0, "t2_sh_0"),
            kf("rotation", 6.0, 5.5, 0, 0, "t2_sh_1"),
            kf("rotation", 12.0, -5.5, 0, 0, "t2_sh_2"),
        ],
        "t2_lantern_sw": [
            kf("rotation", 0.0, 0, 0, -4.5, "t2_lsw_0"),
            kf("rotation", 6.0, 0, 0, 4.5, "t2_lsw_1"),
            kf("rotation", 12.0, 0, 0, -4.5, "t2_lsw_2"),
        ],
        "t2_lantern_ne": [
            kf("rotation", 0.0, 0, 0, 4.5, "t2_lne_0"),
            kf("rotation", 6.0, 0, 0, -4.5, "t2_lne_1"),
            kf("rotation", 12.0, 0, 0, 4.5, "t2_lne_2"),
        ],
    }
    for i in range(12):
        idle_tracks[f"slot_{i}"] = [
            kf("position", 0.0, 0, 0, 0, f"t2_s{i}_p0"),
            kf("position", 6.0, 0, 1.5, 0, f"t2_s{i}_p1"),
            kf("position", 12.0, 0, 0, 0, f"t2_s{i}_p2"),
            kf("rotation", 0.0, 0, 0, 0, f"t2_s{i}_r0"),
            kf("rotation", 12.0, 0, 360, 0, f"t2_s{i}_r1"),
        ]

    return m, slots, [{"name": "idle", "length": 12.0, "tracks": idle_tracks}]


# =============================================================================
# 5. Serialization, Software Renderer, 5-in-1 Sheets, Slot Map & Lineup
# =============================================================================

def make_bbmodel_doc(builder: ModelBuilder, atlas_b64: str, animations: list[dict]) -> dict:
    group_uuids: dict[str, str] = {}

    def collect_groups(nodes):
        for n in nodes:
            if isinstance(n, dict):
                group_uuids[n["name"]] = n["uuid"]
                collect_groups(n.get("children", []))

    collect_groups(builder.outliner)

    anim_list = []
    for anim in animations:
        animators = {}
        for gname, kfs in anim["tracks"].items():
            guuid = group_uuids[gname]
            animators[guuid] = {"name": gname, "type": "bone", "keyframes": kfs}
        anim_list.append(
            {
                "uuid": uid(f"{builder.model_name}/anim/{anim['name']}"),
                "name": anim["name"],
                "loop": "loop",
                "override": False,
                "length": anim["length"],
                "snapping": 24,
                "selected": anim["name"] == "idle",
                "saved": True,
                "animators": animators,
            }
        )

    return {
        "meta": {"format_version": "4.10", "model_format": "free", "box_uv": False},
        "name": builder.model_name,
        "model_identifier": builder.model_name,
        "visible_box": [1, 1, 0],
        "variable_placeholders": "",
        "resolution": {"width": TEX_SIZE, "height": TEX_SIZE},
        "elements": builder.elements,
        "outliner": builder.outliner,
        "textures": [
            {
                "path": "oyamatsumi_atlas.png",
                "name": "oyamatsumi_atlas.png",
                "folder": "",
                "namespace": "gensokyou",
                "id": "0",
                "particle": True,
                "render_mode": "default",
                "visible": True,
                "mode": "bitmap",
                "saved": True,
                "uuid": uid("atlas_texture"),
                "source": f"data:image/png;base64,{atlas_b64}",
            }
        ],
        "animations": anim_list,
    }


def cube_world_faces(elem: dict, parents: list[dict]) -> list[tuple[np.ndarray, np.ndarray]]:
    x0, y0, z0 = elem["from"]
    x1, y1, z1 = elem["to"]
    face_verts = {
        "south": np.array([[x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1]], dtype=float),
        "north": np.array([[x1, y0, z0], [x0, y0, z0], [x0, y1, z0], [x1, y1, z0]], dtype=float),
        "east":  np.array([[x1, y0, z1], [x1, y0, z0], [x1, y1, z0], [x1, y1, z1]], dtype=float),
        "west":  np.array([[x0, y0, z0], [x0, y0, z1], [x0, y1, z1], [x0, y1, z0]], dtype=float),
        "up":    np.array([[x0, y1, z1], [x1, y1, z1], [x1, y1, z0], [x0, y1, z0]], dtype=float),
        "down":  np.array([[x0, y0, z0], [x1, y0, z0], [x1, y0, z1], [x0, y0, z1]], dtype=float),
    }
    transforms = [elem] + list(reversed(parents))
    out = []
    for fname, pts in face_verts.items():
        if fname not in elem["faces"]:
            continue
        u0, v0, u1, v1 = elem["faces"][fname]["uv"]
        p = pts.copy()
        for t in transforms:
            rot = t.get("rotation", [0, 0, 0])
            if any(rot):
                o = np.array(t["origin"], dtype=float)
                p = (p - o) @ rot_matrix_zyx(*rot).T + o
        uv = np.array([(u0, v1), (u1, v1), (u1, v0), (u0, v0)], dtype=float)
        out.append((p, uv))
    return out


def mesh_world_faces(elem: dict, parents: list[dict]) -> list[tuple[np.ndarray, np.ndarray]]:
    verts = elem["vertices"]
    origin = np.array(elem["origin"], dtype=float)
    transforms = [elem] + list(reversed(parents))
    out = []
    for f in elem["faces"].values():
        keys = f["vertices"]
        if len(keys) < 3:
            continue
        p = np.array([verts[k] for k in keys], dtype=float) + origin
        for t in transforms:
            rot = t.get("rotation", [0, 0, 0])
            if any(rot):
                o = np.array(t["origin"], dtype=float)
                p = (p - o) @ rot_matrix_zyx(*rot).T + o
        uv = np.array([f["uv"][k] for k in keys], dtype=float)
        out.append((p, uv))
    return out


def extract_scene_faces(doc: dict, hide_preview: bool = False, offset=(0.0, 0.0, 0.0)):
    elems = {e["uuid"]: e for e in doc["elements"]}
    off = np.array(offset, dtype=float)
    faces = []

    def walk(nodes, parents):
        for n in nodes:
            if isinstance(n, dict):
                walk(n.get("children", []), parents + [n])
            elif n in elems:
                e = elems[n]
                if hide_preview and e["name"].startswith("preview_item_"):
                    continue
                fset = mesh_world_faces(e, parents) if e["type"] == "mesh" else cube_world_faces(e, parents)
                for pts, uv in fset:
                    faces.append((pts + off, uv))

    walk(doc["outliner"], [])
    return faces


def render_view(faces, atlas: np.ndarray, w: int, h: int, center, span: float, yaw_deg: float, pitch_deg: float, label: str):
    yaw, pitch = map(math.radians, (yaw_deg, pitch_deg))
    right = np.array([math.cos(yaw), 0.0, -math.sin(yaw)])
    forward = np.array([math.sin(yaw) * math.cos(pitch), math.sin(pitch), math.cos(yaw) * math.cos(pitch)])
    up = np.cross(forward, right)
    light_key = np.array([0.42, 0.80, 0.42])
    light_fill = np.array([-0.45, 0.30, -0.45])
    ctr = np.array(center, dtype=float)

    # Cool alpine dusk slate backdrop
    canvas = np.full((h, w, 3), [22, 26, 34], dtype=np.uint8)
    depth = np.full((h, w), -np.inf)

    scale = h / span
    for pts, uv in faces:
        normal = np.cross(pts[1] - pts[0], pts[2] - pts[0])
        length = np.linalg.norm(normal)
        if length < 1e-6 or normal @ forward <= 0:
            continue
        n_unit = normal / length
        shade = 0.50 + 0.42 * max(0.0, float(n_unit @ light_key)) + 0.14 * max(0.0, float(n_unit @ light_fill))
        rel = pts - ctr
        screen = np.column_stack((w * 0.5 + (rel @ right) * scale, h * 0.5 - (rel @ up) * scale, rel @ forward))
        tris = ([0, 1, 2],) if len(pts) == 3 else ([0, 1, 2], [0, 2, 3])
        for ids in tris:
            a, b, c = screen[ids]
            x0 = max(0, int(math.floor(min(a[0], b[0], c[0]))))
            y0 = max(0, int(math.floor(min(a[1], b[1], c[1]))))
            x1 = min(w, int(math.ceil(max(a[0], b[0], c[0]))))
            y1 = min(h, int(math.ceil(max(a[1], b[1], c[1]))))
            if x1 <= x0 or y1 <= y0:
                continue
            ab, ac = b - a, c - a
            det = ab[0] * ac[1] - ab[1] * ac[0]
            if abs(det) < 1e-7:
                continue
            yy, xx = np.ogrid[y0:y1, x0:x1]
            dx, dy = xx + 0.5 - a[0], yy + 0.5 - a[1]
            s = (dx * ac[1] - dy * ac[0]) / det
            t = (ab[0] * dy - ab[1] * dx) / det
            z = a[2] + s * ab[2] + t * ac[2]
            layer = depth[y0:y1, x0:x1]
            mask = (s >= -1e-6) & (t >= -1e-6) & (s + t <= 1.0 + 1e-6) & (z > layer)
            if not np.any(mask):
                continue
            ua, ub, uc = uv[ids]
            samples = (ua + s[mask, None] * (ub - ua) + t[mask, None] * (uc - ua)).astype(int).clip(0, TEX_SIZE - 1)
            colors = atlas[samples[:, 1], samples[:, 0]]
            vis = colors[:, 3] >= 128
            if not np.any(vis):
                continue
            mask[mask] = vis
            layer[mask] = z[mask]
            rgb = colors[vis, :3].astype(float)
            # Subtle emissive boost for warm lantern glass & bright crystal facets
            emissive = ((rgb[:, 0] > 220) & (rgb[:, 1] > 165) & (rgb[:, 2] < 160)) | ((rgb[:, 0] > 190) & (rgb[:, 2] > 220))
            factor = np.where(emissive, np.maximum(shade, 0.94), shade)[:, None]
            canvas[y0:y1, x0:x1][mask] = np.clip(rgb * factor, 0, 255).astype(np.uint8)

    img = Image.fromarray(canvas)
    ImageDraw.Draw(img).text((12, 10), label, fill=(214, 230, 248), font_size=15)
    return img


def compute_stats(doc: dict, slots: list[tuple[float, float, float]]) -> dict:
    elems = {e["uuid"]: e for e in doc["elements"]}
    anim_bones = set()
    for anim in doc["animations"]:
        for a in anim["animators"].values():
            anim_bones.add(a["name"])

    static_quads = 0
    dynamic_quads = 0
    mesh_count = 0
    cube_count = 0
    all_pts = []

    def walk(nodes, parents, in_anim: bool):
        nonlocal static_quads, dynamic_quads, mesh_count, cube_count
        for n in nodes:
            if isinstance(n, dict):
                walk(n.get("children", []), parents + [n], in_anim or (n["name"] in anim_bones))
            elif n in elems:
                e = elems[n]
                if e["name"].startswith("preview_item_"):
                    continue
                if e["type"] == "mesh":
                    mesh_count += 1
                    fset = mesh_world_faces(e, parents)
                else:
                    cube_count += 1
                    fset = cube_world_faces(e, parents)
                if in_anim:
                    dynamic_quads += len(fset)
                else:
                    static_quads += len(fset)
                for pts, _ in fset:
                    all_pts.append(pts)

    walk(doc["outliner"], [], False)
    pts_arr = np.vstack(all_pts)
    lo = pts_arr.min(axis=0)
    hi = pts_arr.max(axis=0)
    size_blocks = (hi - lo) / 16.0
    anim_margin = np.array([0.4, 0.6, 0.4])
    max_env = size_blocks + anim_margin
    clearance = [int(math.ceil(v)) for v in max_env]
    return {
        "static_quads": static_quads,
        "dynamic_quads": dynamic_quads,
        "total_quads": static_quads + dynamic_quads,
        "mesh_elements": mesh_count,
        "cube_elements": cube_count,
        "pedestal_count": len(slots),
        "bbox_min_units": [round(float(v), 2) for v in lo],
        "bbox_max_units": [round(float(v), 2) for v in hi],
        "static_size_blocks": [round(float(v), 2) for v in size_blocks],
        "anim_max_blocks": [round(float(v), 2) for v in max_env],
        "clearance_blocks": clearance,
        "slots": [[round(float(v), 2) for v in s] for s in slots],
    }


def render_5in1_sheet(doc: dict, atlas: np.ndarray, stats: dict, title: str, out_path: Path):
    faces_empty = extract_scene_faces(doc, hide_preview=True)
    faces_full = extract_scene_faces(doc, hide_preview=False)
    lo = np.array(stats["bbox_min_units"])
    hi = np.array(stats["bbox_max_units"])
    mid = (lo + hi) * 0.5
    span = float(max(hi - lo) * 1.18)

    pw, ph = 420, 420
    v_front = render_view(faces_full, atlas, pw, ph, mid, span, 0, 10, f"{title} | Front (+Z)")
    v_side = render_view(faces_full, atlas, pw, ph, mid, span, 90, 10, f"{title} | Side (+X)")
    v_top = render_view(faces_full, atlas, pw, ph, mid, span * 1.05, 0, 78, f"{title} | Top")
    v_empty = render_view(faces_empty, atlas, pw, ph, mid, span * 1.02, 32, 22, f"{title} | Player View (Empty)")
    v_full = render_view(faces_full, atlas, pw, ph, mid, span * 1.02, 32, 22, f"{title} | Player View (Full Offerings)")

    sheet = Image.new("RGB", (pw * 3 + 8, ph * 2 + 4), (42, 48, 60))
    sheet.paste(v_front, (0, 0))
    sheet.paste(v_side, (pw + 4, 0))
    sheet.paste(v_top, (pw * 2 + 8, 0))
    sheet.paste(v_empty, (0, ph + 4))
    sheet.paste(v_full, (pw + 4, ph + 4))

    info = Image.new("RGB", (pw, ph), (24, 28, 36))
    d = ImageDraw.Draw(info)
    sx, sy, sz = stats["static_size_blocks"]
    cx, cy, cz = stats["clearance_blocks"]
    lines = [
        f"{title}",
        "-" * 36,
        f"Static Size : {sx:.1f} x {sz:.1f} x {sy:.1f} blocks",
        f"Clearance   : {cx} x {cz} x {cy} blocks",
        f"Quads       : {stats['total_quads']} (static {stats['static_quads']} / anim {stats['dynamic_quads']})",
        f"Elements    : {stats['mesh_elements']} meshes, {stats['cube_elements']} cubes",
        f"Animations  : idle (seamless loop)",
        f"Pedestals   : {stats['pedestal_count']} (strict legacy y,z,x order)",
    ]
    for i, s in enumerate(stats["slots"]):
        lines.append(f"  slot_{i:2d}: ({s[0]:5.1f}, {s[1]:4.1f}, {s[2]:5.1f})")
    y = 18
    step_y = 20 if len(stats["slots"]) > 8 else 24
    for line in lines:
        d.text((14, y), line, fill=(214, 230, 248), font_size=13 if len(stats["slots"]) > 8 else 14)
        y += step_y
    sheet.paste(info, (pw * 2 + 8, ph + 4))
    sheet.save(out_path)


def render_slot_map(all_stats: dict, out_path: Path):
    """Render top-down numbered slot positioning diagram for all 3 tiers."""
    cw, ch = 420, 420
    sheet = Image.new("RGB", (cw * 3 + 8, ch + 46), (22, 26, 34))
    draw_all = ImageDraw.Draw(sheet)
    draw_all.text(
        (16, 12),
        "Oyamatsumi Shrine (T0-T2) - Stable Slot Positioning Map (+Z South Front, 16u = 1 block)",
        fill=(214, 230, 248),
        font_size=16,
    )

    names = [
        "T0: Iwakura Outcrop (4 slots)",
        "T1: Vein Grotto Shrine (8 slots)",
        "T2: Grand Cavern Sanctuary (12 slots)",
    ]
    slot_labels = [
        ["N", "W", "E", "S"],
        ["N", "NW", "NE", "W", "E", "SW", "SE", "S"],
        ["oN", "iN", "NW", "NE", "oW", "iW", "iE", "oE", "SW", "SE", "iS", "oS"],
    ]
    for idx in range(3):
        st = all_stats[f"tier_{idx}"]
        tile = Image.new("RGB", (cw, ch), (28, 32, 42))
        d = ImageDraw.Draw(tile)
        ox, oy = cw // 2, ch // 2
        lo_x, _, lo_z = st["bbox_min_units"]
        hi_x, _, hi_z = st["bbox_max_units"]
        max_ext = max(abs(lo_x), abs(hi_x), abs(lo_z), abs(hi_z), 48.0) * 1.22
        sc = (cw * 0.44) / max_ext

        step = 16.0 * sc
        if step >= 8:
            for g in range(-10, 11):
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
        d.ellipse([ox - 7, oy - 7, ox + 7, oy + 7], fill=(168, 112, 238), outline=(238, 224, 255), width=2)
        d.text((ox - 30, oy - 22), "Core(0,0)", fill=(214, 230, 248), font_size=11)

        d.line([(ox, oy + 14), (ox, ch - 24)], fill=(108, 178, 224), width=2)
        d.text((ox - 28, ch - 22), "+Z Front", fill=(142, 206, 248), font_size=12)

        for si, (sx, sy, sz) in enumerate(st["slots"]):
            px, py = int(ox + sx * sc), int(oy + sz * sc)
            d.ellipse([px - 10, py - 10, px + 10, py + 10], fill=(224, 174, 78), outline=(255, 245, 210), width=2)
            txt = str(si)
            d.text((px - (6 if si >= 10 else 3), py - 7), txt, fill=(24, 22, 18), font_size=11)
            d.text((px + 12, py - 7), f"s{si}({slot_labels[idx][si]})", fill=(238, 226, 188), font_size=10)

        d.text(
            (12, 10),
            f"{names[idx]} [{st['clearance_blocks'][0]}x{st['clearance_blocks'][2]}x{st['clearance_blocks'][1]}]",
            fill=(214, 230, 248),
            font_size=13,
        )
        sheet.paste(tile, (idx * (cw + 4), 42))

    sheet.save(out_path)


def build_lineup_and_preview(docs: list[dict], atlas: np.ndarray, atlas_b64: str):
    offsets = [-175.0, -50.0, 125.0]
    all_faces = []
    lineup_builder = ModelBuilder("oyamatsumi_all_tiers_lineup")
    for idx, (doc, ox) in enumerate(zip(docs, offsets)):
        all_faces.extend(extract_scene_faces(doc, hide_preview=False, offset=(ox, 0.0, 0.0)))
        g = {
            "name": f"tier_{idx}",
            "origin": [ox, 0.0, 0.0],
            "rotation": [0.0, 0.0, 0.0],
            "color": idx,
            "uuid": uid(f"lineup/tier_{idx}"),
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
            new_id = uid(f"lineup/t{idx}/{e['uuid']}")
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
                    ng["uuid"] = uid(f"lineup/t{idx}/g/{n['uuid']}")
                    ng["origin"] = [round(ng["origin"][0] + ox, 4), ng["origin"][1], ng["origin"][2]]
                    ng["children"] = clone_nodes(n.get("children", []))
                    res.append(ng)
                else:
                    res.append(remap[n])
            return res

        g["children"] = clone_nodes(doc["outliner"])
        lineup_builder.outliner.append(g)

    lineup_doc = make_bbmodel_doc(lineup_builder, atlas_b64, [])
    (OUT / "oyamatsumi_all_tiers_lineup.bbmodel").write_text(
        json.dumps(lineup_doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8"
    )

    pw, ph = 420, 360
    top_row = []
    titles = [
        "Tier 0: Iwakura Outcrop (4 slots)",
        "Tier 1: Vein Grotto Shrine (8 slots)",
        "Tier 2: Grand Cavern Sanctuary (12 slots)",
    ]
    for idx, doc in enumerate(docs):
        f = extract_scene_faces(doc, hide_preview=False)
        pts = np.vstack([p for p, _ in f])
        mid = (pts.min(axis=0) + pts.max(axis=0)) * 0.5
        span = float(max(pts.max(axis=0) - pts.min(axis=0)) * 1.15)
        top_row.append(render_view(f, atlas, pw, ph, mid, span, 28, 20, titles[idx]))

    pano_w = pw * 3 + 8
    pano_h = 480
    pano = render_view(
        all_faces,
        atlas,
        pano_w,
        pano_h,
        center=(-5.0, 68.0, 0.0),
        span=245.0,
        yaw_deg=18,
        pitch_deg=16,
        label="Oyamatsumi Shrine (T0 -> T2) True 1:1 Scale Progression Lineup",
    )

    canvas = Image.new("RGB", (pano_w, ph + pano_h + 4), (42, 48, 60))
    for i, img in enumerate(top_row):
        canvas.paste(img, (i * (pw + 4), 0))
    canvas.paste(pano, (0, ph + 4))
    canvas.save(OUT / "preview_all_tiers_lineup.png")


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    atlas_img = build_texture_atlas()
    atlas_path = OUT / "oyamatsumi_atlas.png"
    atlas_img.save(atlas_path)
    buf = io.BytesIO()
    atlas_img.save(buf, format="PNG")
    atlas_b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    atlas_np = np.array(atlas_img)

    builders = [build_tier_0, build_tier_1, build_tier_2]
    titles = ["Oyamatsumi T0", "Oyamatsumi T1", "Oyamatsumi T2"]
    docs = []
    all_stats = {}

    for tier, (fn, title) in enumerate(zip(builders, titles)):
        b, slots, anims = fn()
        doc = make_bbmodel_doc(b, atlas_b64, anims)
        bb_path = OUT / f"oyamatsumi_tier_{tier}.bbmodel"
        bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        st = compute_stats(doc, slots)
        all_stats[f"tier_{tier}"] = st
        render_5in1_sheet(doc, atlas_np, st, title, OUT / f"preview_tier_{tier}.png")
        docs.append(doc)
        print(
            f"Tier {tier}: {st['static_size_blocks']} blocks | clearance {st['clearance_blocks']} | "
            f"pedestals={st['pedestal_count']} | quads={st['total_quads']} "
            f"(static {st['static_quads']} / anim {st['dynamic_quads']})"
        )

    render_slot_map(all_stats, OUT / "slot_map.png")
    build_lineup_and_preview(docs, atlas_np, atlas_b64)
    (OUT / "stats.json").write_text(json.dumps(all_stats, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    # Survival shapeless crafting recipes (<= 9 slots each, strictly ascending progression)
    recipes = {
        "oyamatsumi_shrine": [
            "gensokyou:ritual_core",
            "gensokyou:ritual_stone_0",
            "gensokyou:ritual_stone_0",
            "gensokyou:ritual_pedestal",
            "gensokyou:ritual_pedestal",
            "minecraft:deepslate",
            "minecraft:deepslate",
            "minecraft:raw_iron_block",
            "minecraft:lantern",
        ],
        "oyamatsumi_shrine_t1": [
            "gensokyou:oyamatsumi_shrine",
            "gensokyou:ritual_stone_1",
            "gensokyou:ritual_stone_1",
            "gensokyou:ritual_pedestal",
            "gensokyou:ritual_pedestal",
            "minecraft:amethyst_block",
            "minecraft:waxed_copper_block",
            "gensokyou:spirit_iron",
            "gensokyou:spirit_iron",
        ],
        "oyamatsumi_shrine_t2": [
            "gensokyou:oyamatsumi_shrine_t1",
            "gensokyou:ritual_stone_2",
            "gensokyou:ritual_stone_2",
            "gensokyou:ritual_pedestal",
            "gensokyou:ritual_pedestal",
            "minecraft:lapis_block",
            "minecraft:calcite",
            "gensokyou:star_silver",
            "gensokyou:refined_cinnabar",
        ],
    }
    (OUT / "recipes.json").write_text(json.dumps(recipes, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print("Done! All Oyamatsumi Shrine model assets and previews generated.")


if __name__ == "__main__":
    main()
