"""Build the 4-tier standalone Blockbench model progression (free format with continuous meshes)
for `gensokyou:kagutsuchi_flame_circle` (迦具土炎祭):
  - Tier 0: 薪火地炉 (Hearth of First Flame, ~4.2 x 4.2 x 3.8 blocks)
  - Tier 1: 锻焰火祠 (Forged Copper Fire Shrine, ~7.2 x 7.0 x 6.8 blocks)
  - Tier 2: 熔脉焚天炉 (Magma-Vein Furnace & Blade, ~10.8 x 10.6 x 11.2 blocks)
  - Tier 3: 迦具土神炎殿 (Sanctuary of Kagutsuchi's Solar Flame, ~14.6 x 14.4 x 17.5 blocks)

Every tier strictly preserves 4 offering pedestals (`slot_0`..`slot_3`) mapped to the
canonical (y, z, x) order of the legacy multiblock: North, West, East, South.
Each tier includes two seamless looping animations: `idle` and `burning`.
Preview fuel placeholders are named `preview_item_*` so runtime exporters strip them cleanly.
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
    return str(uuid5(NAMESPACE_URL, f"gensokyou:kagutsuchi_flame/{key}"))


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
# 1. Shared 256x256 Pixel-Art Texture Atlas (Volcanic Basalt, Forged Copper,
#    Magma Veins, Vermilion Lacquer, Glowing Flame, Shide Paper, Blade Steel)
# =============================================================================

# UV regions in 256x256 pixel coordinates: (u0, v0, u1, v1)
UV = {
    "hearth_coal":    (0,   0,  64,  64),   # 64x64 glowing charcoal & ember bed
    "basalt_side":    (64,  0,  96,  32),   # 32x32 dark volcanic basalt masonry
    "basalt_top":     (96,  0, 128,  32),   # 32x32 carved basalt cap stone
    "magma_vein":     (128, 0, 160,  32),   # 32x32 cracked basalt with molten lava veins
    "copper":         (160, 0, 192,  32),   # 32x32 forged red copper with rivets
    "copper_gold":    (192, 0, 224,  32),   # 32x32 scorched gold / gilded bronze
    "verdigris":      (224, 0, 256,  32),   # 32x32 aged oxidized bronze/copper patina
    "vermilion":      (64, 32,  96,  64),   # 32x32 shrine vermilion lacquered wood
    "dark_timber":    (96, 32, 128,  64),   # 32x32 charred dark cedar beam
    "flame_core":     (128, 32, 160, 64),   # 32x32 incandescent orange-gold flame
    "flame_tip":      (160, 32, 192, 64),   # 32x32 crimson-amber flame outer tongue
    "obsidian_rune":  (192, 32, 224, 64),   # 32x32 crying obsidian with ember/violet rune
    "shide_paper":    (224, 32, 256, 64),   # 32x32 crisp white shide paper & hemp rope
    "hemp_rope":      (0,  64,  32,  96),   # 32x32 braided shimenawa straw rope
    "blade_steel":    (32, 64,  64,  96),   # 32x32 forged divine blade steel + gold fuller
    "volcanic_rock":  (64, 64,  96,  96),   # 32x32 rough jagged volcanic cliff rock
    "copper_roof":    (96, 64, 128,  96),   # 32x32 ribbed forged copper roof tiles
    "fuel_log_side":  (128, 64, 160, 96),   # 32x32 preview oak log bark
    "fuel_log_top":   (160, 64, 192, 96),   # 32x32 preview oak log rings
    "fuel_coal":      (192, 64, 224, 96),   # 32x32 preview coal block
    "ash_stone":      (224, 64, 256, 96),   # 32x32 light ash-dusted stone steps
}


def build_texture_atlas() -> Image.Image:
    img = Image.new("RGBA", (TEX_SIZE, TEX_SIZE), (26, 22, 24, 255))
    px = img.load()

    # 0. Hearth Coal & Ember Bed (0..64, 0..64)
    cx, cy = 31.5, 31.5
    for y in range(64):
        for x in range(64):
            r = math.hypot(x - cx, y - cy) / 32.0
            cell = hash2(x // 4, y // 4, 1)
            fine = hash2(x, y, 2)
            crack = (abs(math.sin((x + cell * 5) * 0.45) * math.cos((y - cell * 4) * 0.45)) < 0.22)
            heat = max(0.0, 1.0 - r * 0.85)
            if crack or (heat > 0.55 and fine > 0.58):
                glow = min(1.0, heat * 0.9 + fine * 0.35)
                rr = 175 + 80 * glow
                gg = 52 + 150 * (glow ** 1.4)
                bb = 14 + 55 * (glow ** 2.2)
            else:
                base = 24 + cell * 18 + fine * 10
                rr = base + heat * 36
                gg = base * 0.88 + heat * 12
                bb = base * 0.86
            px[x, y] = clamp_rgb(rr, gg, bb)

    # 1. Volcanic Basalt Masonry (64..96, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 11) - 0.5) * 14
            mortar = (y in (0, 15, 16, 31)) or (y < 16 and x in (0, 15, 16, 31)) or (y >= 16 and x in (7, 8, 23, 24))
            hi = (y in (1, 17)) or (y < 16 and x in (1, 17)) or (y >= 16 and x in (9, 25))
            if mortar:
                c = (24 + n * 0.4, 21 + n * 0.4, 24 + n * 0.4)
            elif hi:
                c = (66 + n, 59 + n, 63 + n)
            else:
                c = (47 + n, 42 + n, 46 + n)
            px[64 + x, y] = clamp_rgb(*c)

    # 2. Carved Basalt Cap Stone (96..128, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 13) - 0.5) * 12
            border = (x < 2 or x >= 30 or y < 2 or y >= 30)
            inlay = (x in (5, 26) and 5 <= y <= 26) or (y in (5, 26) and 5 <= x <= 26)
            if inlay:
                c = (94 + n, 60 + n * 0.6, 42 + n * 0.5)
            elif border:
                c = (34 + n * 0.5, 30 + n * 0.5, 33 + n * 0.5)
            else:
                c = (58 + n, 52 + n, 56 + n)
            px[96 + x, y] = clamp_rgb(*c)

    # 3. Magma Vein Basalt (128..160, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 17) - 0.5) * 12
            d1 = abs((x - y) + math.sin(y * 0.35) * 3.2)
            d2 = abs((x + y - 31) + math.cos(x * 0.3) * 2.8)
            d = min(d1, d2)
            if d < 1.3:
                c = (255, 198 + n, 72)
            elif d < 2.8:
                c = (232 + n, 92 + n, 24)
            elif d < 4.2:
                c = (128 + n, 42 + n * 0.5, 24)
            else:
                c = (42 + n, 36 + n, 39 + n)
            px[128 + x, y] = clamp_rgb(*c)

    # 4. Forged Red Copper (160..192, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 19) - 0.5) * 14
            hammer = math.sin(x * 0.8) * math.cos(y * 0.8) * 7
            rivet = (x in (4, 27) and y in (4, 27))
            trim = (y in (0, 1, 30, 31))
            if rivet:
                c = (238, 168, 118)
            elif trim:
                c = (132 + n * 0.5, 68 + n * 0.5, 42 + n * 0.5)
            else:
                c = (188 + n + hammer, 102 + n * 0.8 + hammer * 0.7, 62 + n * 0.6)
            px[160 + x, y] = clamp_rgb(*c)

    # 5. Scorched Gold / Gilded Bronze (192..224, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 23) - 0.5) * 12
            band = (y in (0, 31) or x in (0, 31))
            shine = max(0.0, 1.0 - abs(x - y) / 14.0) * 28
            if band:
                c = (150 + n, 108 + n, 40 + n)
            else:
                c = (224 + n + shine * 0.6, 174 + n + shine * 0.7, 74 + n * 0.5 + shine * 0.4)
            px[192 + x, y] = clamp_rgb(*c)

    # 6. Aged Oxidized Bronze Patina (224..256, 0..32)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 29) - 0.5) * 16
            fleck = hash2(x // 2, y // 2, 31)
            if fleck > 0.72:
                c = (144 + n, 94 + n, 64 + n)
            else:
                c = (72 + n, 128 + n, 114 + n)
            px[224 + x, y] = clamp_rgb(*c)

    # 7. Shrine Vermilion Lacquered Wood (64..96, 32..64)
    for y in range(32):
        for x in range(32):
            grain = math.sin(x * 0.6 + hash2(x, y // 4, 37) * 2.0) * 7
            n = (hash2(x, y, 41) - 0.5) * 8
            edge = (x in (0, 31) or y in (0, 31))
            if edge:
                c = (118 + n, 28 + n * 0.4, 22 + n * 0.4)
            else:
                c = (176 + grain + n, 44 + grain * 0.4 + n * 0.5, 34 + n * 0.4)
            px[64 + x, 32 + y] = clamp_rgb(*c)

    # 8. Charred Dark Cedar Beam (96..128, 32..64)
    for y in range(32):
        for x in range(32):
            grain = math.sin(y * 0.55 + hash2(x // 4, y, 43) * 2.2) * 6
            n = (hash2(x, y, 47) - 0.5) * 8
            px[96 + x, 32 + y] = clamp_rgb(56 + grain + n, 36 + grain * 0.7 + n, 30 + n)

    # 9. Flame Core (128..160, 32..64)
    for y in range(32):
        for x in range(32):
            t = y / 31.0
            w = math.sin(x * 0.55 + y * 0.35) * 0.14
            n = (hash2(x, y, 53) - 0.5) * 14
            v = max(0.0, min(1.0, 1.0 - t * 0.72 + w))
            rr = 255
            gg = 110 + 138 * v + n * 0.5
            bb = 24 + 145 * (v ** 2.1)
            px[128 + x, 32 + y] = clamp_rgb(rr, gg, bb)

    # 10. Flame Tip Crimson-Amber (160..192, 32..64)
    for y in range(32):
        for x in range(32):
            t = y / 31.0
            n = (hash2(x, y, 59) - 0.5) * 14
            rr = 228 + 27 * (1 - t) + n * 0.5
            gg = 48 + 92 * (1 - t) + n * 0.4
            bb = 18 + 20 * (1 - t)
            px[160 + x, 32 + y] = clamp_rgb(rr, gg, bb)

    # 11. Crying Obsidian / Rune Stone (192..224, 32..64)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 61) - 0.5) * 12
            rune = (abs(x - 15.5) + abs(y - 15.5) in (9, 10)) or (x in (15, 16) and 7 <= y <= 24)
            if rune:
                c = (182 + n, 76 + n, 232 + n)
            else:
                c = (32 + n, 22 + n, 44 + n)
            px[192 + x, 32 + y] = clamp_rgb(*c)

    # 12. White Shide Paper (224..256, 32..64)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 67) - 0.5) * 8
            fold = -18 if (y in (10, 21) or x in (0, 31)) else 0
            px[224 + x, 32 + y] = clamp_rgb(242 + n + fold, 235 + n + fold, 222 + n + fold)

    # 13. Braided Hemp Shimenawa Rope (0..32, 64..96)
    for y in range(32):
        for x in range(32):
            twist = math.sin((x + y * 1.4) * 0.75) * 16
            n = (hash2(x, y, 71) - 0.5) * 10
            px[x, 64 + y] = clamp_rgb(184 + twist + n, 154 + twist * 0.85 + n, 102 + twist * 0.6 + n)

    # 14. Divine Blade Steel (32..64, 64..96)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 73) - 0.5) * 8
            fuller = (14 <= x <= 17)
            edge = (x < 4 or x >= 28)
            if fuller:
                c = (232 + n, 152 + n, 52 + n)
            elif edge:
                c = (224 + n, 230 + n, 238 + n)
            else:
                c = (154 + n, 164 + n, 178 + n)
            px[32 + x, 64 + y] = clamp_rgb(*c)

    # 15. Rough Volcanic Cliff Rock (64..96, 64..96)
    for y in range(32):
        for x in range(32):
            block = (hash2(x // 4, y // 4, 79) - 0.5) * 20
            fine = (hash2(x, y, 83) - 0.5) * 14
            v = 40 + block + fine
            px[64 + x, 64 + y] = clamp_rgb(v + 4, v, v + 3)

    # 16. Ribbed Copper Roof Tiles (96..128, 64..96)
    for y in range(32):
        for x in range(32):
            rib = (x % 6 == 0)
            seam = (y % 8 == 0)
            n = (hash2(x, y, 89) - 0.5) * 12
            patina = 18 if hash2(x // 3, y // 3, 97) > 0.78 else 0
            if rib:
                c = (206 + n - patina, 124 + n + patina * 0.6, 74 + n + patina * 0.5)
            elif seam:
                c = (104 + n, 54 + n, 38 + n)
            else:
                c = (160 + n - patina * 1.1, 88 + n + patina * 0.7, 56 + n + patina * 0.6)
            px[96 + x, 64 + y] = clamp_rgb(*c)

    # 17. Preview Fuel: Oak Log Side (128..160, 64..96)
    for y in range(32):
        for x in range(32):
            bark = math.sin(x * 0.9 + hash2(x, y // 3, 101) * 2.5) * 14
            n = (hash2(x, y, 103) - 0.5) * 10
            px[128 + x, 64 + y] = clamp_rgb(108 + bark + n, 82 + bark * 0.8 + n, 52 + bark * 0.6 + n)

    # 18. Preview Fuel: Oak Log Top (160..192, 64..96)
    for y in range(32):
        for x in range(32):
            r = math.hypot(x - 15.5, y - 15.5)
            if r > 13.5:
                c = (94, 70, 44)
            else:
                ring = math.sin(r * 1.7) * 14
                c = (176 + ring, 142 + ring * 0.85, 92 + ring * 0.7)
            px[160 + x, 64 + y] = clamp_rgb(*c)

    # 19. Preview Fuel: Coal Block (192..224, 64..96)
    for y in range(32):
        for x in range(32):
            facet = (hash2(x // 4, y // 4, 107) - 0.5) * 18
            n = (hash2(x, y, 109) - 0.5) * 10
            v = 26 + facet + n
            px[192 + x, 64 + y] = clamp_rgb(v, v, v + 4)

    # 20. Ash-Dusted Stone Steps (224..256, 64..96)
    for y in range(32):
        for x in range(32):
            n = (hash2(x, y, 113) - 0.5) * 14
            line = -16 if (y in (0, 16) or x in (0, 31)) else 0
            px[224 + x, 64 + y] = clamp_rgb(84 + n + line, 77 + n + line, 76 + n + line)

    return img


# =============================================================================
# 2. Blockbench `free` Model Builder (Cubes + Continuous Meshes + Dual Animations)
# =============================================================================

def rot_matrix_zyx(rx_deg: float, ry_deg: float, rz_deg: float) -> np.ndarray:
    rx, ry, rz = map(math.radians, (rx_deg, ry_deg, rz_deg))
    cx, sx = math.cos(rx), math.sin(rx)
    cy, sy = math.cos(ry), math.sin(ry)
    cz, sz = math.cos(rz), math.sin(rz)
    Rx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
    Ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    Rz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])
    return Rz @ Ry @ Rx


def kf(channel: str, t: float, x: float, y: float, z: float, key: str) -> dict:
    return {
        "channel": channel,
        "data_points": [{"x": str(round(x, 4)), "y": str(round(y, 4)), "z": str(round(z, 4))}],
        "uuid": uid(key),
        "time": round(t, 4),
        "color": -1,
        "interpolation": "linear",
    }


class ModelBuilder:
    def __init__(self, name: str):
        self.name = name
        self.elements: list[dict] = []
        self.outliner: list = []
        self._stack: list[dict] = []
        self._id_counter = 0

    def _next_uid(self, tag: str) -> str:
        self._id_counter += 1
        return uid(f"{self.name}/{tag}/{self._id_counter}")

    def push_group(self, name: str, origin=(0.0, 0.0, 0.0), rotation=(0.0, 0.0, 0.0)):
        g = {
            "name": name,
            "origin": [round(float(v), 4) for v in origin],
            "rotation": [round(float(v), 4) for v in rotation],
            "color": 0,
            "uuid": uid(f"{self.name}/group/{name}"),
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
        caps: tuple[str, str] | None = None,
        phase_deg: float | None = None,
        rotation=(0.0, 0.0, 0.0),
        scale_xz=(1.0, 1.0),
    ):
        """Build a continuous polygonal loft/frustum/annulus mesh with outward normals.
        `rings` is a list of (y_local, apothem) tuples.
        If `caps` is None, wraps the last ring back to the first ring (closed annulus/rim).
        If `caps` is (bottom_mat, top_mat), builds open profile with bottom & top polygon caps.
        """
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

        def add_face(indices, material: str, planar: bool = False):
            keys = [f"v{j:02x}{i % sides:02x}" for j, i in indices]
            u0, v0, u1, v1 = UV[material]
            if planar:
                max_r = max(
                    1e-4,
                    max(math.hypot(vertices[k][0], vertices[k][2]) for k in keys),
                )
                uv = [
                    (
                        round(u0 + (u1 - u0) * (vertices[k][0] / max_r + 1.0) * 0.5, 3),
                        round(v0 + (v1 - v0) * (vertices[k][2] / max_r + 1.0) * 0.5, 3),
                    )
                    for k in keys
                ]
            else:
                uv = [(u0, v1), (u1, v1), (u1, v0), (u0, v0)]
            faces[f"f{len(faces):06x}"] = {
                "vertices": keys,
                "uv": {k: list(pt) for k, pt in zip(keys, uv)},
                "texture": 0,
            }

        # Side quads: CCW from outside -> (j, i), (j, i+1), (k, i+1), (k, i)
        n_rings = len(rings)
        for j, mat in enumerate(materials):
            k = (j + 1) % n_rings
            for i in range(sides):
                add_face([(j, i), (j, i + 1), (k, i + 1), (k, i)], mat)

        if caps is not None:
            # Bottom cap (normal -Y) and top cap (normal +Y) via quad/triangle fan from center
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
                        # Last triangle -> degenerate quad or 3-vertex face
                        klist = [ckey, f"v{idx_ring:02x}{i:02x}", f"v{idx_ring:02x}{i1:02x}"]
                    else:
                        klist = [
                            ckey,
                            f"v{idx_ring:02x}{i:02x}",
                            f"v{idx_ring:02x}{i1:02x}",
                            f"v{idx_ring:02x}{i2:02x}",
                        ]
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
        sides: int = 6,
        seed: int = 1,
        mat: str = "volcanic_rock",
        vein_mat: str = "magma_vein",
    ):
        """Continuous jagged volcanic rock spire mesh with asymmetric lean and glowing seam."""
        cx, cy, cz = base_center
        tx, tz = tip_offset
        rings_spec = [
            (0.0, base_r, 0.0, 0.0),
            (height * 0.35, base_r * 0.86, tx * 0.25, tz * 0.25),
            (height * 0.72, base_r * 0.52, tx * 0.68, tz * 0.68),
            (height, base_r * 0.14, tx, tz),
        ]
        vertices = {}
        for j, (y, r, ox, oz) in enumerate(rings_spec):
            for i in range(sides):
                a = i * math.tau / sides + (j * 0.12)
                jitter = 0.82 + hash2(i + seed * 7, j + seed * 3, 211) * 0.36
                vx = round(ox + r * jitter * math.sin(a), 4)
                vz = round(oz + r * jitter * math.cos(a), 4)
                vertices[f"v{j:02x}{i:02x}"] = [vx, round(y, 4), vz]

        faces = {}
        for j in range(len(rings_spec) - 1):
            for i in range(sides):
                m = vein_mat if (i == seed % sides and j < 2) else mat
                u0, v0, u1, v1 = UV[m]
                keys = [f"v{j:02x}{i:02x}", f"v{j:02x}{(i+1)%sides:02x}",
                        f"v{j+1:02x}{(i+1)%sides:02x}", f"v{j+1:02x}{i:02x}"]
                faces[f"f{len(faces):06x}"] = {
                    "vertices": keys,
                    "uv": {k: list(pt) for k, pt in zip(keys, [(u0, v1), (u1, v1), (u1, v0), (u0, v0)])},
                    "texture": 0,
                }
        # Top cap
        tip_key = "vtip"
        vertices[tip_key] = [round(tx, 4), round(height + base_r * 0.12, 4), round(tz, 4)]
        u0, v0, u1, v1 = UV[mat]
        last_j = len(rings_spec) - 1
        for i in range(sides):
            keys = [f"v{last_j:02x}{i:02x}", f"v{last_j:02x}{(i+1)%sides:02x}", tip_key]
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
        top_mat: str = "ash_stone",
        side_mat: str = "basalt_side",
    ):
        """Continuous sloped ramp/stair prism (no jagged stacked cubes)."""
        cx, cy, cz = center
        hw, hl = width / 2.0, length / 2.0
        # Local coordinates before orientation: high end at -Z, low end at +Z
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

        # Top slope (+Y/+Z outward)
        fquad(["t3", "t2", "t1", "t0"], top_mat)
        # Back high face (-Z outward)
        fquad(["b1", "b0", "t0", "t1"], side_mat)
        # Front low face (+Z outward)
        fquad(["b3", "b2", "t2", "t3"], side_mat)
        # Right face (+X outward)
        fquad(["b2", "b1", "t1", "t2"], side_mat)
        # Left face (-X outward)
        fquad(["b0", "b3", "t3", "t0"], side_mat)
        # Bottom (-Y outward)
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


# =============================================================================
# 3. Reusable Sculptural Sub-Assemblies (Brazier Pedestals, Divine Blade,
#    Shimenawa + Shide, Flame Tongues, Torii Gate)
# =============================================================================

def add_brazier_pedestal(
    m: ModelBuilder,
    idx: int,
    pos: tuple[float, float, float],
    scale: float = 1.0,
    tier: int = 0,
    fuel_kind: str = "log",
):
    """Add a sculpted copper-and-basalt offering brazier with continuous octagonal bowl
    and a `slot_{idx}` bone holding a strippable `preview_item_{idx}` fuel placeholder."""
    px, py, pz = pos
    s = scale
    # Sculpted continuous flared octagonal pedestal + rimmed brazier bowl
    rings = [
        (0.0, 5.2 * s),
        (2.4 * s, 4.6 * s),
        (4.2 * s, 3.0 * s),
        (10.8 * s, 2.7 * s),
        (13.2 * s, 5.4 * s),
        (15.2 * s, 6.2 * s),
        (15.8 * s, 5.5 * s),
        (14.0 * s, 4.2 * s),
    ]
    mats = [
        "basalt_side",
        "copper",
        "basalt_side",
        "magma_vein" if tier >= 1 else "basalt_side",
        "copper",
        "copper_gold" if tier >= 2 else "copper",
        "hearth_coal",
    ]
    m.profile_mesh(
        f"pedestal_body_{idx}",
        (px, py, pz),
        sides=8,
        rings=rings,
        materials=mats,
        caps=("basalt_top", "hearth_coal"),
    )
    # 4 corner copper claws gripping the bowl rim
    for ci in range(4):
        ang = math.radians(ci * 90 + 45)
        r = 5.9 * s
        m.cube(
            f"pedestal_claw_{idx}_{ci}",
            (px + math.sin(ang) * r, py + 15.6 * s, pz + math.cos(ang) * r),
            (1.6 * s, 2.8 * s, 1.6 * s),
            "copper_gold" if tier >= 2 else "copper",
            rotation=(0, ci * 90 + 45, 16),
        )

    # Slot bone positioned cleanly above the bowl (>= 3 units clearance from rim)
    slot_y = round(py + 19.6 * s, 3)
    m.push_group(f"slot_{idx}", origin=(px, slot_y, pz))
    if fuel_kind == "coal":
        m.cube(
            f"preview_item_{idx}",
            (px, slot_y, pz),
            (6.0, 6.0, 6.0),
            "fuel_coal",
            "fuel_coal",
            rotation=(0, 18 * idx, 0),
        )
    else:
        m.cube(
            f"preview_item_{idx}",
            (px, slot_y, pz),
            (5.8, 6.4, 5.8),
            "fuel_log_side",
            "fuel_log_top",
            rotation=(0, 22 * idx, 0),
        )
    m.pop_group()
    return (px, slot_y, pz)


def add_divine_blade(
    m: ModelBuilder,
    name: str,
    origin: tuple[float, float, float],
    length: float,
    tilt: tuple[float, float, float],
):
    """Ame-no-Ohabari (天之尾羽张) — the fire-slaying divine sword embedded in volcanic rock."""
    ox, oy, oz = origin
    m.push_group(name, origin=origin, rotation=tilt)
    # Tapered diamond-section blade via continuous 4-sided profile mesh
    blade_rings = [
        (0.0, 1.4),
        (length * 0.15, 2.2),
        (length * 0.78, 2.6),
        (length * 0.92, 2.0),
        (length, 0.35),
    ]
    m.profile_mesh(
        f"{name}_blade",
        (ox, oy, oz),
        sides=4,
        rings=blade_rings,
        materials=["blade_steel", "blade_steel", "blade_steel", "blade_steel"],
        caps=("blade_steel", "flame_core"),
        phase_deg=0.0,
        scale_xz=(1.25, 0.42),
    )
    # Gilded tsuba (handguard) at top of exposed blade (sword thrust tip-down into altar)
    gy = oy + length * 0.78
    m.profile_mesh(
        f"{name}_guard",
        (ox, gy, oz),
        sides=8,
        rings=[(0.0, 5.6), (1.8, 6.0), (2.6, 4.8)],
        materials=["copper_gold", "copper"],
        caps=("copper", "copper_gold"),
    )
    # Vermilion-wrapped hilt + pommel
    hilt_h = length * 0.28
    m.cube(f"{name}_hilt", (ox, gy + 2.6 + hilt_h * 0.5, oz), (2.4, hilt_h, 2.0), "vermilion", "copper_gold")
    m.cube(f"{name}_pommel", (ox, gy + 2.6 + hilt_h + 1.6, oz), (3.4, 3.2, 3.4), "copper_gold", "flame_core", rotation=(0, 45, 0))
    m.pop_group()


def add_shide_tassel(m: ModelBuilder, name: str, top_pos: tuple[float, float, float], scale: float = 1.0):
    """Zigzag white shide paper strip hanging under a shimenawa rope."""
    x, y, z = top_pos
    s = scale
    m.cube(f"{name}_a", (x, y - 1.6 * s, z), (2.2 * s, 3.2 * s, 0.45 * s), "shide_paper", rotation=(0, 0, 14))
    m.cube(f"{name}_b", (x + 0.7 * s, y - 4.2 * s, z), (2.2 * s, 3.0 * s, 0.45 * s), "shide_paper", rotation=(0, 0, -16))
    m.cube(f"{name}_c", (x, y - 6.6 * s, z), (2.0 * s, 2.8 * s, 0.45 * s), "shide_paper", rotation=(0, 0, 14))


def add_flame_cluster(
    m: ModelBuilder,
    group_name: str,
    center: tuple[float, float, float],
    radius: float,
    height: float,
    count: int = 5,
):
    """Animated cluster of sculpted diamond flame tongues (continuous 4-sided pyramids)."""
    cx, cy, cz = center
    m.push_group(group_name, origin=center)
    for i in range(count):
        ang = i * math.tau / count + 0.3
        r = 0.0 if i == 0 else radius
        h = height if i == 0 else height * (0.68 + 0.16 * (i % 2))
        w = (height * 0.24) if i == 0 else (height * 0.17)
        fx = cx + math.sin(ang) * r
        fz = cz + math.cos(ang) * r
        m.profile_mesh(
            f"{group_name}_t{i}",
            (fx, cy, fz),
            sides=4,
            rings=[(0.0, w * 0.75), (h * 0.38, w), (h, 0.15)],
            materials=["flame_core", "flame_tip"],
            caps=("flame_core", "flame_tip"),
            phase_deg=i * 25.0,
        )
    m.pop_group()


def add_flame_wheel(
    m: ModelBuilder,
    group_name: str,
    center: tuple[float, float, float],
    radius: float,
    thickness: float,
    spokes: int = 8,
    vertical: bool = False,
    tilt=(0.0, 0.0, 0.0),
):
    """Continuous polygonal forged-copper / gilded fire wheel with outward flame fins."""
    cx, cy, cz = center
    m.push_group(group_name, origin=center, rotation=tilt)
    sides = max(12, spokes * 2)
    r_out = radius + thickness * 0.5
    r_in = radius - thickness * 0.5
    hh = thickness * 0.45
    rot = (90.0, 0.0, 0.0) if vertical else (0.0, 0.0, 0.0)
    m.profile_mesh(
        f"{group_name}_rim",
        center,
        sides=sides,
        rings=[(-hh, r_out), (hh, r_out), (hh, r_in), (-hh, r_in)],
        materials=["copper_gold", "copper", "copper_gold", "copper"],
        caps=None,
        rotation=rot,
    )
    # Flame fin ornaments around the rim
    for i in range(spokes):
        ang = i * math.tau / spokes
        if vertical:
            fx = cx + math.sin(ang) * (r_out + thickness * 0.85)
            fy = cy + math.cos(ang) * (r_out + thickness * 0.85)
            fz = cz
            frot = (0.0, 0.0, -math.degrees(ang))
        else:
            fx = cx + math.sin(ang) * (r_out + thickness * 0.85)
            fy = cy
            fz = cz + math.cos(ang) * (r_out + thickness * 0.85)
            frot = (0.0, math.degrees(ang), 0.0)
        m.cube(
            f"{group_name}_fin_{i}",
            (fx, fy, fz),
            (thickness * 0.9, thickness * 1.65, thickness * 0.55),
            "flame_core" if i % 2 == 0 else "copper_gold",
            "flame_tip",
            rotation=frot,
        )
    m.pop_group()


# =============================================================================
# 4. Tier 0 ~ Tier 3 Builders
# =============================================================================

def build_tier_0():
    """Tier 0: 薪火地炉 (~4.2 x 4.2 x 3.8 blocks)"""
    m = ModelBuilder("kagutsuchi_tier_0")
    m.push_group("root", origin=(0, 0, 0))

    # Static body
    m.push_group("static_body", origin=(0, 0, 0))
    # Continuous sloped octagonal volcanic hearth plinth with sunken charcoal bowl
    m.profile_mesh(
        "t0_hearth_base",
        (0, 0, 0),
        sides=8,
        rings=[(0.0, 29.0), (5.0, 27.5), (9.5, 22.0), (11.5, 22.6), (11.5, 16.2), (7.5, 14.0)],
        materials=["basalt_side", "basalt_side", "copper", "copper_gold", "hearth_coal"],
        caps=("basalt_top", "hearth_coal"),
    )
    # Glowing lava channels radiating to the 4 pedestals
    for idx, (dx, dz, ang) in enumerate([(0, -1, 0), (-1, 0, 90), (1, 0, 90), (0, 1, 0)]):
        m.cube(
            f"t0_lava_channel_{idx}",
            (dx * 21.0, 4.6, dz * 21.0),
            (3.6 if dx == 0 else 14.0, 2.2, 14.0 if dx == 0 else 3.6),
            "magma_vein",
            "magma_vein",
        )
    # South (+Z) sloped stone access step
    m.sloped_ramp_mesh("t0_south_step", (0, 0, 31.0), width=14.0, length=8.0, h_low=1.0, h_high=5.0, direction="+Z")

    # Asymmetric sculptural details:
    # 1. Leaning volcanic stele behind hearth (North-East offset, cleanly separated from NW lantern)
    m.rock_spire_mesh("t0_stele_rock", (9.5, 5.0, -19.5), height=36.0, base_r=7.6, tip_offset=(-2.0, 1.8), sides=6, seed=3)
    m.cube("t0_stele_emblem", (8.2, 25.0, -13.5), (4.6, 5.8, 1.4), "copper_gold", "flame_core", rotation=(-6, -14, 0))
    # 2. Asymmetric rough protective boulders on East-South
    m.rock_spire_mesh("t0_boulder_se", (19.5, 0.0, 17.5), height=14.0, base_r=6.8, tip_offset=(-1.5, -1.0), sides=5, seed=7)
    # 3. Crooked vermilion lantern pole on North-West
    m.cube("t0_pole_vert", (-20.0, 18.0, -17.0), (2.6, 36.0, 2.6), "vermilion", "copper")
    m.cube("t0_pole_arm", (-15.5, 34.5, -13.5), (12.0, 2.2, 2.2), "vermilion", "copper", rotation=(0, -32, -8))
    # 4. Small wooden gohei (御币) ritual wand on South-West
    m.cube("t0_gohei_staff", (-19.5, 11.5, 18.0), (1.6, 20.0, 1.6), "dark_timber", "copper_gold", rotation=(5, 0, 6))
    add_shide_tassel(m, "t0_gohei_shide", (-18.8, 21.0, 18.5), scale=0.85)
    m.pop_group()  # static_body

    # 4 Pedestals in canonical order: N, W, E, S
    ped_coords = [
        (0.0, 0.0, -29.0),
        (-29.0, 0.0, 0.0),
        (29.0, 0.0, 0.0),
        (0.0, 0.0, 29.0),
    ]
    slots = []
    for i, (px, py, pz) in enumerate(ped_coords):
        slots.append(add_brazier_pedestal(m, i, (px, py, pz), scale=0.88, tier=0, fuel_kind="log" if i % 2 == 0 else "coal"))

    # Animated parts
    # Hanging copper lantern (sways gently)
    m.push_group("t0_lantern_swing", origin=(-11.5, 33.5, -10.5))
    m.cube("t0_lantern_chain", (-11.5, 30.8, -10.5), (0.9, 5.2, 0.9), "copper")
    m.profile_mesh(
        "t0_lantern_body",
        (-11.5, 22.5, -10.5),
        sides=6,
        rings=[(0.0, 2.0), (1.6, 3.6), (5.4, 3.6), (7.0, 2.2)],
        materials=["copper", "flame_core", "copper_gold"],
        caps=("copper", "copper_gold"),
    )
    m.pop_group()

    # Central hovering flame spirit
    m.push_group("t0_flame_core", origin=(0.0, 18.0, 0.0))
    m.profile_mesh(
        "t0_flame_gem",
        (0.0, 14.0, 0.0),
        sides=6,
        rings=[(0.0, 0.4), (3.8, 4.2), (9.5, 0.3)],
        materials=["flame_core", "flame_tip"],
        caps=None,
    )
    m.pop_group()

    # Hearth fire tongues (subtle in idle, roaring in burning)
    add_flame_cluster(m, "t0_fire_tongues", (0.0, 8.2, 0.0), radius=7.5, height=11.0, count=5)

    m.pop_group()  # root

    # Animations: idle (6s) + burning (3s)
    idle_tracks = {
        "t0_flame_core": [
            kf("position", 0.0, 0, 0, 0, "t0i_fc_p0"),
            kf("position", 3.0, 0, 2.2, 0, "t0i_fc_p1"),
            kf("position", 6.0, 0, 0, 0, "t0i_fc_p2"),
            kf("rotation", 0.0, 0, 0, 0, "t0i_fc_r0"),
            kf("rotation", 6.0, 0, 360, 0, "t0i_fc_r1"),
        ],
        "t0_lantern_swing": [
            kf("rotation", 0.0, 0, 0, -3.5, "t0i_ls_0"),
            kf("rotation", 3.0, 0, 0, 3.5, "t0i_ls_1"),
            kf("rotation", 6.0, 0, 0, -3.5, "t0i_ls_2"),
        ],
        "t0_fire_tongues": [
            kf("scale", 0.0, 0.65, 0.55, 0.65, "t0i_ft_0"),
            kf("scale", 3.0, 0.72, 0.68, 0.72, "t0i_ft_1"),
            kf("scale", 6.0, 0.65, 0.55, 0.65, "t0i_ft_2"),
        ],
    }
    burn_tracks = {
        "t0_flame_core": [
            kf("position", 0.0, 0, 2.5, 0, "t0b_fc_p0"),
            kf("position", 1.5, 0, 6.2, 0, "t0b_fc_p1"),
            kf("position", 3.0, 0, 2.5, 0, "t0b_fc_p2"),
            kf("rotation", 0.0, 0, 0, 0, "t0b_fc_r0"),
            kf("rotation", 3.0, 0, 720, 0, "t0b_fc_r1"),
            kf("scale", 0.0, 1.15, 1.2, 1.15, "t0b_fc_s0"),
            kf("scale", 1.5, 1.35, 1.48, 1.35, "t0b_fc_s1"),
            kf("scale", 3.0, 1.15, 1.2, 1.15, "t0b_fc_s2"),
        ],
        "t0_lantern_swing": [
            kf("rotation", 0.0, 0, 0, -7.5, "t0b_ls_0"),
            kf("rotation", 1.5, 0, 0, 7.5, "t0b_ls_1"),
            kf("rotation", 3.0, 0, 0, -7.5, "t0b_ls_2"),
        ],
        "t0_fire_tongues": [
            kf("scale", 0.0, 1.0, 1.1, 1.0, "t0b_ft_0"),
            kf("scale", 0.75, 1.15, 1.48, 1.15, "t0b_ft_1"),
            kf("scale", 1.5, 1.05, 1.25, 1.05, "t0b_ft_2"),
            kf("scale", 2.25, 1.18, 1.55, 1.18, "t0b_ft_3"),
            kf("scale", 3.0, 1.0, 1.1, 1.0, "t0b_ft_4"),
            kf("rotation", 0.0, 0, 0, 0, "t0b_ft_r0"),
            kf("rotation", 3.0, 0, 360, 0, "t0b_ft_r1"),
        ],
    }
    for i in range(4):
        idle_tracks[f"slot_{i}"] = [
            kf("position", 0.0, 0, 0, 0, f"t0i_s{i}_p0"),
            kf("position", 3.0, 0, 1.4, 0, f"t0i_s{i}_p1"),
            kf("position", 6.0, 0, 0, 0, f"t0i_s{i}_p2"),
            kf("rotation", 0.0, 0, 0, 0, f"t0i_s{i}_r0"),
            kf("rotation", 6.0, 0, 360, 0, f"t0i_s{i}_r1"),
        ]
        burn_tracks[f"slot_{i}"] = [
            kf("position", 0.0, 0, 0.8, 0, f"t0b_s{i}_p0"),
            kf("position", 1.5, 0, 2.4, 0, f"t0b_s{i}_p1"),
            kf("position", 3.0, 0, 0.8, 0, f"t0b_s{i}_p2"),
            kf("rotation", 0.0, 0, 0, 0, f"t0b_s{i}_r0"),
            kf("rotation", 3.0, 0, 360, 0, f"t0b_s{i}_r1"),
        ]

    animations = [
        {"name": "idle", "length": 6.0, "tracks": idle_tracks},
        {"name": "burning", "length": 3.0, "tracks": burn_tracks},
    ]
    return m, slots, animations


def build_tier_1():
    """Tier 1: 锻焰火祠 (~7.2 x 7.0 x 6.8 blocks)"""
    m = ModelBuilder("kagutsuchi_tier_1")
    m.push_group("root", origin=(0, 0, 0))

    m.push_group("static_body", origin=(0, 0, 0))
    # Two-tier sloped octagonal volcanic sanctuary base
    m.profile_mesh(
        "t1_outer_plinth",
        (0, 0, 0),
        sides=8,
        rings=[(0.0, 52.0), (5.5, 50.0), (7.0, 46.0)],
        materials=["basalt_side", "copper"],
        caps=("basalt_top", "basalt_top"),
    )
    # Central sunken forged-copper crucible cauldron
    m.profile_mesh(
        "t1_crucible",
        (0, 7.0, 0),
        sides=12,
        rings=[(0.0, 24.0), (4.5, 25.5), (10.5, 21.5), (13.0, 23.0), (13.0, 17.5), (6.0, 14.5)],
        materials=["basalt_side", "copper", "copper_gold", "copper", "hearth_coal"],
        caps=("basalt_top", "hearth_coal"),
    )
    # Four lava feed channels from pedestals to crucible
    for idx, (dx, dz) in enumerate([(0, -1), (-1, 0), (1, 0), (0, 1)]):
        m.cube(
            f"t1_lava_ch_{idx}",
            (dx * 34.0, 7.4, dz * 34.0),
            (4.4 if dx == 0 else 22.0, 1.8, 22.0 if dx == 0 else 4.4),
            "magma_vein",
            "magma_vein",
        )
    # South (+Z) sloped access steps + vermilion handrail posts
    m.sloped_ramp_mesh("t1_south_steps", (0, 0, 54.0), width=18.0, length=10.0, h_low=0.8, h_high=7.0, direction="+Z")
    for side in (-1, 1):
        m.cube(f"t1_step_post_{side}", (side * 10.5, 9.5, 55.5), (2.4, 15.0, 2.4), "vermilion", "copper_gold")

    # 4 slanted vermilion-and-copper shrine columns supporting the open-oculus copper roof
    col_r = 29.0
    for i in range(4):
        ang = math.radians(i * 90 + 45)
        cx, cz = math.sin(ang) * col_r, math.cos(ang) * col_r
        m.profile_mesh(
            f"t1_col_base_{i}",
            (cx, 7.0, cz),
            sides=6,
            rings=[(0.0, 5.0), (5.5, 3.8)],
            materials=["basalt_side"],
            caps=("basalt_top", "copper"),
        )
        m.cube(f"t1_col_{i}", (cx, 38.0, cz), (4.6, 56.0, 4.6), "vermilion", "copper_gold")
        m.cube(f"t1_col_band_{i}", (cx, 54.0, cz), (5.6, 3.2, 5.6), "copper_gold", "copper")
        # Diagonal timber strut toward roof ring
        m.cube(
            f"t1_strut_{i}",
            (cx * 0.84, 62.0, cz * 0.84),
            (3.0, 14.0, 3.0),
            "dark_timber",
            "copper",
            rotation=(math.cos(ang) * 26, 0, -math.sin(ang) * 26),
        )

    # Continuous sloped octagonal copper pavilion roof with open central smoke oculus!
    m.profile_mesh(
        "t1_copper_roof",
        (0, 64.0, 0),
        sides=8,
        rings=[
            (0.0, 44.0),
            (3.0, 45.2),
            (11.0, 33.5),
            (22.0, 20.5),
            (27.0, 14.5),
            (27.0, 10.5),
            (21.0, 13.5),
            (3.0, 38.0),
        ],
        materials=[
            "vermilion",
            "copper_roof",
            "copper_roof",
            "copper_gold",
            "copper_gold",
            "dark_timber",
            "dark_timber",
            "vermilion",
        ],
        caps=None,
    )
    # 8 upturned gilded eaves fins at roof corners
    for i in range(8):
        ang = math.radians(i * 45 + 22.5)
        rx, rz = math.sin(ang) * 47.0, math.cos(ang) * 47.0
        m.cube(
            f"t1_eave_fin_{i}",
            (rx, 68.5, rz),
            (2.8, 3.6, 9.5),
            "copper_gold",
            "copper_gold",
            rotation=(-20, math.degrees(ang), 0),
        )

    # Asymmetric sculptural storytelling elements:
    # 1. Split volcanic rock screen on North-Back (-Z)
    m.rock_spire_mesh("t1_north_rock_l", (-12.0, 7.0, -40.0), height=44.0, base_r=10.5, tip_offset=(3.5, 2.0), sides=6, seed=11)
    m.rock_spire_mesh("t1_north_rock_r", (9.5, 7.0, -41.5), height=32.0, base_r=8.5, tip_offset=(-2.5, 1.5), sides=6, seed=14)
    # 2. Forged copper bellows flue chimney on West-North (-X, -Z)
    m.profile_mesh(
        "t1_flue_stack",
        (-42.0, 7.0, -18.0),
        sides=6,
        rings=[(0.0, 7.5), (14.0, 6.2), (38.0, 4.6), (42.0, 6.0), (42.0, 3.6), (35.0, 3.2)],
        materials=["basalt_side", "copper", "copper_gold", "copper", "hearth_coal"],
        caps=("basalt_top", "hearth_coal"),
    )
    m.cube("t1_flue_pipe", (-30.0, 18.0, -12.0), (24.0, 4.4, 4.4), "copper", "copper_gold", rotation=(0, -24, 10))
    # 3. Tall vermilion eternal lantern on East-South (+X, +Z)
    m.cube("t1_lantern_post", (38.0, 26.0, 30.0), (3.2, 38.0, 3.2), "vermilion", "copper_gold")
    m.profile_mesh(
        "t1_lantern_cap",
        (38.0, 45.0, 30.0),
        sides=6,
        rings=[(0.0, 6.8), (3.8, 2.0)],
        materials=["copper_roof"],
        caps=("dark_timber", "copper_gold"),
    )
    m.cube("t1_lantern_core", (38.0, 41.5, 30.0), (4.8, 6.2, 4.8), "flame_core", "flame_tip")
    # 4. Shimenawa braided rope across the south entrance lintel
    m.profile_mesh(
        "t1_shimenawa",
        (0.0, 58.0, 28.5),
        sides=8,
        rings=[(-18.0, 1.4), (-8.0, 2.8), (0.0, 3.4), (8.0, 2.8), (18.0, 1.4)],
        materials=["hemp_rope", "hemp_rope", "hemp_rope", "hemp_rope"],
        caps=("hemp_rope", "hemp_rope"),
        rotation=(0.0, 0.0, 90.0),
    )
    m.pop_group()  # static_body

    # 4 Pedestals outside columns, easy waist-height reach (~1.2 blocks)
    ped_coords = [
        (0.0, 4.0, -45.5),
        (-45.5, 4.0, 0.0),
        (45.5, 4.0, 0.0),
        (0.0, 4.0, 45.5),
    ]
    slots = []
    for i, (px, py, pz) in enumerate(ped_coords):
        slots.append(add_brazier_pedestal(m, i, (px, py, pz), scale=0.95, tier=1, fuel_kind="log" if i % 2 == 0 else "coal"))

    # Animated parts
    add_flame_wheel(m, "t1_fire_ring", (0.0, 38.0, 0.0), radius=15.0, thickness=2.6, spokes=8, vertical=False)
    m.push_group("t1_flame_orb", origin=(0.0, 38.0, 0.0))
    m.profile_mesh(
        "t1_orb_mesh",
        (0.0, 32.0, 0.0),
        sides=8,
        rings=[(0.0, 0.4), (4.5, 6.0), (9.0, 5.2), (13.0, 0.4)],
        materials=["flame_core", "flame_core", "flame_tip"],
        caps=None,
    )
    m.pop_group()
    add_flame_cluster(m, "t1_blaze_crown", (0.0, 14.5, 0.0), radius=11.0, height=16.0, count=6)

    # Swaying shide papers under the south shimenawa
    m.push_group("t1_shide_sway", origin=(0.0, 56.0, 28.5))
    for sx in (-10.0, 0.0, 10.0):
        add_shide_tassel(m, f"t1_shide_{int(sx)}", (sx, 55.5, 28.5), scale=1.0)
    m.pop_group()

    m.pop_group()  # root

    idle_tracks = {
        "t1_fire_ring": [
            kf("rotation", 0.0, 6, 0, 0, "t1i_fr_0"),
            kf("rotation", 8.0, 6, 360, 0, "t1i_fr_1"),
        ],
        "t1_flame_orb": [
            kf("position", 0.0, 0, 0, 0, "t1i_fo_p0"),
            kf("position", 4.0, 0, 2.8, 0, "t1i_fo_p1"),
            kf("position", 8.0, 0, 0, 0, "t1i_fo_p2"),
            kf("rotation", 0.0, 0, 0, 0, "t1i_fo_r0"),
            kf("rotation", 8.0, 0, -360, 0, "t1i_fo_r1"),
        ],
        "t1_blaze_crown": [
            kf("scale", 0.0, 0.7, 0.58, 0.7, "t1i_bc_0"),
            kf("scale", 4.0, 0.78, 0.72, 0.78, "t1i_bc_1"),
            kf("scale", 8.0, 0.7, 0.58, 0.7, "t1i_bc_2"),
        ],
        "t1_shide_sway": [
            kf("rotation", 0.0, -3.5, 0, 0, "t1i_sh_0"),
            kf("rotation", 4.0, 4.5, 0, 0, "t1i_sh_1"),
            kf("rotation", 8.0, -3.5, 0, 0, "t1i_sh_2"),
        ],
    }
    burn_tracks = {
        "t1_fire_ring": [
            kf("rotation", 0.0, 14, 0, 0, "t1b_fr_0"),
            kf("rotation", 1.5, -14, 360, 0, "t1b_fr_1"),
            kf("rotation", 3.0, 14, 720, 0, "t1b_fr_2"),
            kf("position", 0.0, 0, 2.0, 0, "t1b_fr_p0"),
            kf("position", 1.5, 0, 5.5, 0, "t1b_fr_p1"),
            kf("position", 3.0, 0, 2.0, 0, "t1b_fr_p2"),
        ],
        "t1_flame_orb": [
            kf("position", 0.0, 0, 3.0, 0, "t1b_fo_p0"),
            kf("position", 1.5, 0, 7.5, 0, "t1b_fo_p1"),
            kf("position", 3.0, 0, 3.0, 0, "t1b_fo_p2"),
            kf("scale", 0.0, 1.2, 1.25, 1.2, "t1b_fo_s0"),
            kf("scale", 1.5, 1.45, 1.55, 1.45, "t1b_fo_s1"),
            kf("scale", 3.0, 1.2, 1.25, 1.2, "t1b_fo_s2"),
        ],
        "t1_blaze_crown": [
            kf("scale", 0.0, 1.05, 1.15, 1.05, "t1b_bc_0"),
            kf("scale", 1.5, 1.22, 1.65, 1.22, "t1b_bc_1"),
            kf("scale", 3.0, 1.05, 1.15, 1.05, "t1b_bc_2"),
            kf("rotation", 0.0, 0, 0, 0, "t1b_bc_r0"),
            kf("rotation", 3.0, 0, 360, 0, "t1b_bc_r1"),
        ],
        "t1_shide_sway": [
            kf("rotation", 0.0, -8.0, 0, 0, "t1b_sh_0"),
            kf("rotation", 1.5, 10.0, 0, 0, "t1b_sh_1"),
            kf("rotation", 3.0, -8.0, 0, 0, "t1b_sh_2"),
        ],
    }
    for i in range(4):
        idle_tracks[f"slot_{i}"] = [
            kf("position", 0.0, 0, 0, 0, f"t1i_s{i}_p0"),
            kf("position", 4.0, 0, 1.6, 0, f"t1i_s{i}_p1"),
            kf("position", 8.0, 0, 0, 0, f"t1i_s{i}_p2"),
            kf("rotation", 0.0, 0, 0, 0, f"t1i_s{i}_r0"),
            kf("rotation", 8.0, 0, 360, 0, f"t1i_s{i}_r1"),
        ]
        burn_tracks[f"slot_{i}"] = [
            kf("position", 0.0, 0, 1.0, 0, f"t1b_s{i}_p0"),
            kf("position", 1.5, 0, 2.8, 0, f"t1b_s{i}_p1"),
            kf("position", 3.0, 0, 1.0, 0, f"t1b_s{i}_p2"),
            kf("rotation", 0.0, 0, 0, 0, f"t1b_s{i}_r0"),
            kf("rotation", 3.0, 0, 360, 0, f"t1b_s{i}_r1"),
        ]

    animations = [
        {"name": "idle", "length": 8.0, "tracks": idle_tracks},
        {"name": "burning", "length": 3.0, "tracks": burn_tracks},
    ]
    return m, slots, animations


def build_tier_2():
    """Tier 2: 熔脉焚天炉 (~10.8 x 10.6 x 11.2 blocks)"""
    m = ModelBuilder("kagutsuchi_tier_2")
    m.push_group("root", origin=(0, 0, 0))

    m.push_group("static_body", origin=(0, 0, 0))
    # 12-sided bevelled volcanic stone main terrace + continuous outer magma moat & bronze rim
    m.profile_mesh(
        "t2_outer_rim",
        (0, 0, 0),
        sides=12,
        rings=[(0.0, 81.0), (6.5, 79.5), (9.0, 80.5), (9.0, 72.0), (5.0, 71.0), (5.0, 62.0), (8.0, 60.0)],
        materials=["basalt_side", "verdigris", "copper_gold", "copper", "magma_vein", "basalt_side"],
        caps=("basalt_top", "basalt_top"),
    )
    # Central raised magma-vein island & monumental bronze furnace tower
    m.profile_mesh(
        "t2_furnace_core",
        (0, 8.0, 0),
        sides=8,
        rings=[
            (0.0, 36.0),
            (6.0, 33.0),
            (18.0, 25.0),
            (30.0, 28.5),
            (36.0, 31.5),
            (38.0, 26.0),
            (22.0, 20.0),
        ],
        materials=["basalt_side", "magma_vein", "copper", "obsidian_rune", "copper_gold", "hearth_coal"],
        caps=("basalt_top", "hearth_coal"),
    )
    # 4 sloped stone bridges across the magma moat (fully walkable on foot)
    for d in ("+Z", "-Z", "+X", "-X"):
        bx = 72.0 if d == "+X" else (-72.0 if d == "-X" else 0.0)
        bz = 72.0 if d == "+Z" else (-72.0 if d == "-Z" else 0.0)
        m.sloped_ramp_mesh(f"t2_bridge_{d}", (bx, 0.0, bz), width=18.0, length=24.0, h_low=1.2, h_high=8.0, direction=d)

    # 6 angled buttress ribs clasping the central furnace
    for i in range(6):
        ang = math.radians(i * 60 + 30)
        rx, rz = math.sin(ang) * 34.0, math.cos(ang) * 34.0
        m.cube(
            f"t2_rib_{i}",
            (rx, 30.0, rz),
            (5.5, 44.0, 8.5),
            "copper" if i % 2 == 0 else "verdigris",
            "copper_gold",
            rotation=(-18, math.degrees(ang), 0),
        )

    # Asymmetric Hero Storytelling:
    # 1. Giant Volcanic Cliff Spire on North-West split by the Divine Fire-Slaying Blade (天之尾羽张)
    #    Positioned clearly outside the rotating dual flame rings so zero collision occurs during animation!
    m.rock_spire_mesh("t2_cliff_nw", (-44.0, 8.0, -38.0), height=72.0, base_r=17.0, tip_offset=(5.0, 4.0), sides=7, seed=21)
    add_divine_blade(m, "t2_ohabari_blade", (-42.0, 34.0, -36.0), length=88.0, tilt=(-8.0, -32.0, 14.0))
    # 2. Secondary jagged magma spire on South-East
    m.rock_spire_mesh("t2_cliff_se", (46.0, 8.0, 32.0), height=46.0, base_r=13.0, tip_offset=(-5.0, -4.0), sides=6, seed=29)
    # 3. Asymmetric Vermilion Torii-Style Arch on North-East + Hanging Censer Arm
    m.cube("t2_ne_pillar_a", (30.0, 42.0, -46.0), (5.2, 68.0, 5.2), "vermilion", "copper_gold")
    m.cube("t2_ne_pillar_b", (50.0, 38.0, -26.0), (5.2, 60.0, 5.2), "vermilion", "copper_gold")
    m.cube("t2_ne_lintel", (40.0, 72.0, -36.0), (36.0, 5.2, 6.2), "vermilion", "copper_gold", rotation=(0, -45, -8))
    m.cube("t2_ne_tiebeam", (40.0, 60.0, -36.0), (30.0, 3.6, 3.8), "dark_timber", "copper", rotation=(0, -45, 0))
    # 4. South-West flame watch-lantern
    m.cube("t2_sw_pillar", (-48.0, 28.0, 42.0), (4.5, 42.0, 4.5), "basalt_side", "copper_gold")
    m.profile_mesh(
        "t2_sw_roof",
        (-48.0, 52.0, 42.0),
        sides=6,
        rings=[(0.0, 10.5), (5.5, 2.5)],
        materials=["copper_roof"],
        caps=("dark_timber", "copper_gold"),
    )
    m.cube("t2_sw_glow", (-48.0, 48.0, 42.0), (6.0, 8.0, 6.0), "flame_core", "flame_tip")
    m.pop_group()  # static_body

    # 4 Pedestals positioned cleanly beside the 4 walkable bridges
    ped_coords = [
        (0.0, 6.5, -52.0),
        (-52.0, 6.5, 0.0),
        (52.0, 6.5, 0.0),
        (0.0, 6.5, 52.0),
    ]
    slots = []
    for i, (px, py, pz) in enumerate(ped_coords):
        slots.append(add_brazier_pedestal(m, i, (px, py, pz), scale=1.05, tier=2, fuel_kind="log" if i % 2 == 0 else "coal"))

    # Animated parts
    # 8 bronze lotus petals around the furnace crown (breathe open when burning)
    m.push_group("t2_lotus_petals", origin=(0.0, 46.0, 0.0))
    for i in range(8):
        ang = math.radians(i * 45)
        px, pz = math.sin(ang) * 28.5, math.cos(ang) * 28.5
        m.cube(
            f"t2_petal_{i}",
            (px, 53.0, pz),
            (11.0, 18.0, 2.6),
            "copper_gold" if i % 2 == 0 else "copper",
            "flame_tip",
            rotation=(-24, math.degrees(ang), 0),
        )
    m.pop_group()

    # Central suspended magma core crystal
    m.push_group("t2_magma_core", origin=(0.0, 96.0, 0.0))
    m.profile_mesh(
        "t2_core_gem",
        (0.0, 84.0, 0.0),
        sides=8,
        rings=[(0.0, 0.6), (8.0, 10.5), (16.0, 10.5), (24.0, 0.6)],
        materials=["flame_core", "obsidian_rune", "flame_tip"],
        caps=None,
    )
    m.pop_group()

    # Central rising fire plume
    add_flame_cluster(m, "t2_fire_plume", (0.0, 42.0, 0.0), radius=14.0, height=30.0, count=7)

    # Hanging bronze censer under the NE arch
    m.push_group("t2_censer", origin=(40.0, 58.0, -36.0))
    m.cube("t2_censer_chain", (40.0, 50.0, -36.0), (1.4, 16.0, 1.4), "copper")
    m.profile_mesh(
        "t2_censer_bowl",
        (40.0, 35.0, -36.0),
        sides=8,
        rings=[(0.0, 3.0), (3.5, 7.2), (7.5, 6.2), (9.5, 2.5)],
        materials=["copper", "flame_core", "copper_gold"],
        caps=("copper", "copper_gold"),
    )
    m.pop_group()

    m.pop_group()  # root

    idle_tracks = {
        "t2_magma_core": [
            kf("position", 0.0, 0, 0, 0, "t2i_mc_p0"),
            kf("position", 5.0, 0, 4.0, 0, "t2i_mc_p1"),
            kf("position", 10.0, 0, 0, 0, "t2i_mc_p2"),
            kf("rotation", 0.0, 0, 0, 0, "t2i_mc_r0"),
            kf("rotation", 10.0, 0, 360, 0, "t2i_mc_r1"),
        ],
        "t2_lotus_petals": [
            kf("scale", 0.0, 1.0, 1.0, 1.0, "t2i_lp_0"),
            kf("scale", 5.0, 1.04, 1.02, 1.04, "t2i_lp_1"),
            kf("scale", 10.0, 1.0, 1.0, 1.0, "t2i_lp_2"),
        ],
        "t2_fire_plume": [
            kf("scale", 0.0, 0.72, 0.62, 0.72, "t2i_fp_0"),
            kf("scale", 5.0, 0.8, 0.76, 0.8, "t2i_fp_1"),
            kf("scale", 10.0, 0.72, 0.62, 0.72, "t2i_fp_2"),
        ],
        "t2_censer": [
            kf("rotation", 0.0, -3.5, 0, 3.5, "t2i_ce_0"),
            kf("rotation", 5.0, 3.5, 0, -3.5, "t2i_ce_1"),
            kf("rotation", 10.0, -3.5, 0, 3.5, "t2i_ce_2"),
        ],
    }
    burn_tracks = {
        "t2_magma_core": [
            kf("position", 0.0, 0, 3.0, 0, "t2b_mc_p0"),
            kf("position", 1.75, 0, 9.0, 0, "t2b_mc_p1"),
            kf("position", 3.5, 0, 3.0, 0, "t2b_mc_p2"),
            kf("scale", 0.0, 1.18, 1.22, 1.18, "t2b_mc_s0"),
            kf("scale", 1.75, 1.4, 1.5, 1.4, "t2b_mc_s1"),
            kf("scale", 3.5, 1.18, 1.22, 1.18, "t2b_mc_s2"),
        ],
        "t2_lotus_petals": [
            kf("scale", 0.0, 1.08, 1.04, 1.08, "t2b_lp_0"),
            kf("scale", 1.75, 1.22, 1.12, 1.22, "t2b_lp_1"),
            kf("scale", 3.5, 1.08, 1.04, 1.08, "t2b_lp_2"),
        ],
        "t2_fire_plume": [
            kf("scale", 0.0, 1.05, 1.2, 1.05, "t2b_fp_0"),
            kf("scale", 1.75, 1.25, 1.65, 1.25, "t2b_fp_1"),
            kf("scale", 3.5, 1.05, 1.2, 1.05, "t2b_fp_2"),
            kf("rotation", 0.0, 0, 0, 0, "t2b_fp_r0"),
            kf("rotation", 3.5, 0, 360, 0, "t2b_fp_r1"),
        ],
        "t2_censer": [
            kf("rotation", 0.0, -8.0, 0, 8.0, "t2b_ce_0"),
            kf("rotation", 1.75, 8.0, 0, -8.0, "t2b_ce_1"),
            kf("rotation", 3.5, -8.0, 0, 8.0, "t2b_ce_2"),
        ],
    }
    for i in range(4):
        idle_tracks[f"slot_{i}"] = [
            kf("position", 0.0, 0, 0, 0, f"t2i_s{i}_p0"),
            kf("position", 5.0, 0, 1.8, 0, f"t2i_s{i}_p1"),
            kf("position", 10.0, 0, 0, 0, f"t2i_s{i}_p2"),
            kf("rotation", 0.0, 0, 0, 0, f"t2i_s{i}_r0"),
            kf("rotation", 10.0, 0, 360, 0, f"t2i_s{i}_r1"),
        ]
        burn_tracks[f"slot_{i}"] = [
            kf("position", 0.0, 0, 1.0, 0, f"t2b_s{i}_p0"),
            kf("position", 1.75, 0, 3.0, 0, f"t2b_s{i}_p1"),
            kf("position", 3.5, 0, 1.0, 0, f"t2b_s{i}_p2"),
            kf("rotation", 0.0, 0, 0, 0, f"t2b_s{i}_r0"),
            kf("rotation", 3.5, 0, 360, 0, f"t2b_s{i}_r1"),
        ]

    animations = [
        {"name": "idle", "length": 10.0, "tracks": idle_tracks},
        {"name": "burning", "length": 3.5, "tracks": burn_tracks},
    ]
    return m, slots, animations


def build_tier_3():
    """Tier 3: 迦具土神炎殿 (~14.6 x 14.4 x 17.5 blocks)"""
    m = ModelBuilder("kagutsuchi_tier_3")
    m.push_group("root", origin=(0, 0, 0))

    m.push_group("static_body", origin=(0, 0, 0))
    # 16-sided grand volcanic magma-sea plaza with continuous bronze & obsidian rim
    m.profile_mesh(
        "t3_plaza_rim",
        (0, 0, 0),
        sides=16,
        rings=[
            (0.0, 112.0),
            (6.5, 110.5),
            (9.5, 111.5),
            (9.5, 102.0),
            (4.5, 101.0),
            (4.5, 86.0),
            (9.5, 84.0),
        ],
        materials=["basalt_side", "obsidian_rune", "copper_gold", "verdigris", "magma_vein", "basalt_side"],
        caps=("basalt_top", "basalt_top"),
    )
    # Central divine island + monumental six-sided cauldron altar
    m.profile_mesh(
        "t3_central_cauldron",
        (0, 9.5, 0),
        sides=12,
        rings=[
            (0.0, 46.0),
            (7.0, 42.0),
            (18.0, 31.0),
            (32.0, 36.0),
            (40.0, 41.0),
            (43.0, 35.0),
            (25.0, 26.0),
        ],
        materials=["basalt_side", "magma_vein", "copper", "obsidian_rune", "copper_gold", "hearth_coal"],
        caps=("basalt_top", "hearth_coal"),
    )
    # 4 walkable vermilion-railed sloped stone bridges leading to the central island
    for d in ("+Z", "-Z", "+X", "-X"):
        bx = 98.0 if d == "+X" else (-98.0 if d == "-X" else 0.0)
        bz = 98.0 if d == "+Z" else (-98.0 if d == "-Z" else 0.0)
        m.sloped_ramp_mesh(f"t3_bridge_{d}", (bx, 0.0, bz), width=22.0, length=32.0, h_low=1.4, h_high=9.5, direction=d)
        # Vermilion bridge side rails
        for side in (-1, 1):
            if d in ("+Z", "-Z"):
                rx, rz = side * 12.0, bz
                sz = (2.2, 6.0, 28.0)
            else:
                rx, rz = bx, side * 12.0
                sz = (28.0, 6.0, 2.2)
            m.cube(f"t3_rail_{d}_{side}", (rx, 11.5, rz), sz, "vermilion", "copper_gold")

    # Grand South (+Z) Myojin Torii Gate — unmistakable frontal ritual anchor!
    tz = 88.0
    for side in (-1, 1):
        m.profile_mesh(
            f"t3_torii_base_{side}",
            (side * 30.0, 9.5, tz),
            sides=8,
            rings=[(0.0, 7.5), (12.0, 5.8)],
            materials=["basalt_side"],
            caps=("basalt_top", "copper"),
        )
        m.cube(f"t3_torii_col_{side}", (side * 30.0, 54.0, tz), (7.6, 86.0, 7.6), "vermilion", "copper_gold", rotation=(0, 0, -side * 3.0))
    # Lower tie beam (nuki) & upper curved kasagi with upturned eaves
    m.cube("t3_torii_nuki", (0.0, 78.0, tz), (76.0, 5.8, 5.6), "vermilion", "copper_gold")
    m.cube("t3_torii_kasagi_mid", (0.0, 94.0, tz), (78.0, 7.2, 8.6), "dark_timber", "copper_gold")
    for side in (-1, 1):
        m.cube(
            f"t3_torii_wing_{side}",
            (side * 46.0, 97.5, tz),
            (22.0, 6.2, 8.4),
            "dark_timber",
            "copper_gold",
            rotation=(0, 0, side * 18),
        )
    # Central gilded fire-god tablet (扁额)
    m.cube("t3_torii_tablet", (0.0, 86.0, tz + 1.2), (10.5, 14.5, 3.2), "copper_gold", "flame_core")

    # 4 corner monumental beacon towers (slanted basalt+copper pylons framing the Torii cleanly)
    beacon_specs = [
        (-66.0, -64.0, 128.0),
        (66.0, -64.0, 116.0),
        (72.0, 48.0, 96.0),
        (-72.0, 48.0, 96.0),
    ]
    for bi, (bx, bz, bh) in enumerate(beacon_specs):
        m.profile_mesh(
            f"t3_beacon_{bi}",
            (bx, 9.5, bz),
            sides=6,
            rings=[(0.0, 11.5), (bh * 0.25, 8.5), (bh * 0.85, 6.2), (bh, 8.0)],
            materials=["basalt_side", "copper" if bi < 2 else "verdigris", "copper_gold"],
            caps=("basalt_top", "hearth_coal"),
        )
        # Sloped copper mini-canopy on the two front beacons
        if bi >= 2:
            m.profile_mesh(
                f"t3_beacon_roof_{bi}",
                (bx, bh + 18.0, bz),
                sides=6,
                rings=[(0.0, 14.5), (7.5, 3.0)],
                materials=["copper_roof"],
                caps=("dark_timber", "copper_gold"),
            )
            m.cube(f"t3_beacon_fire_{bi}", (bx, bh + 13.0, bz), (7.5, 10.0, 7.5), "flame_core", "flame_tip")
        else:
            m.cube(f"t3_beacon_fire_{bi}", (bx, bh + 14.5, bz), (9.0, 12.0, 9.0), "flame_core", "flame_tip", rotation=(0, 45, 0))

    # Asymmetric Mythic Landscape:
    # 1. Towering North-West Volcanic Peak + Giant Embedded Ame-no-Ohabari Divine Sword
    #    Positioned clearly outside the solar wheel & ember orbit sweep!
    m.rock_spire_mesh("t3_peak_nw", (-64.0, 9.5, -56.0), height=118.0, base_r=24.0, tip_offset=(6.0, 5.0), sides=7, seed=41)
    add_divine_blade(m, "t3_ohabari_grand", (-62.0, 58.0, -54.0), length=124.0, tilt=(-6.0, -34.0, 16.0))
    # 2. North-East Asymmetric Lava Waterfall Cliff pouring magma toward the central cauldron
    m.rock_spire_mesh("t3_peak_ne", (52.0, 9.5, -44.0), height=92.0, base_r=22.0, tip_offset=(-12.0, 8.0), sides=7, seed=47)
    m.cube(
        "t3_lava_fall",
        (36.0, 44.0, -30.0),
        (8.5, 64.0, 4.2),
        "flame_core",
        "flame_tip",
        rotation=(22.0, -40.0, 28.0),
    )
    m.pop_group()  # static_body

    # 4 Grand Ceremonial Brazier Pedestals at the 4 island approaches
    ped_coords = [
        (0.0, 8.5, -62.0),
        (-62.0, 8.5, 0.0),
        (62.0, 8.5, 0.0),
        (0.0, 8.5, 62.0),
    ]
    slots = []
    for i, (px, py, pz) in enumerate(ped_coords):
        slots.append(add_brazier_pedestal(m, i, (px, py, pz), scale=1.15, tier=3, fuel_kind="log" if i % 2 == 0 else "coal"))

    # Animated parts
    # The upper gimbal and canopy are intentionally removed. Keep the free ember orbit.
    m.push_group("t3_ember_orbit", origin=(0.0, 146.0, -6.0))
    for i in range(8):
        ang = i * math.tau / 8.0
        r = 68.0
        ey = 146.0 + math.sin(ang * 2) * 14.0
        m.cube(
            f"t3_ember_{i}",
            (math.sin(ang) * r, ey, -6.0 + math.cos(ang) * r),
            (4.8, 4.8, 4.8),
            "flame_core" if i % 2 == 0 else "obsidian_rune",
            "flame_tip",
            rotation=(45, math.degrees(ang), 45),
        )
    m.pop_group()

    # 5. Central Solar Flare Core inside the cauldron & sun wheel
    add_flame_cluster(m, "t3_solar_flare", (0.0, 48.0, 0.0), radius=18.0, height=58.0, count=7)

    # 6. Swaying shide under the Grand Torii
    m.push_group("t3_torii_shide", origin=(0.0, 75.0, tz))
    for sx in (-16.0, 0.0, 16.0):
        add_shide_tassel(m, f"t3_shide_{int(sx)}", (sx, 74.5, tz), scale=1.35)
    m.pop_group()

    m.pop_group()  # root

    idle_tracks = {
        "t3_ember_orbit": [
            kf("rotation", 0.0, 0, 0, 0, "t3i_eo_0"),
            kf("rotation", 14.0, 0, 360, 0, "t3i_eo_1"),
        ],
        "t3_solar_flare": [
            kf("scale", 0.0, 0.72, 0.65, 0.72, "t3i_sf_0"),
            kf("scale", 7.0, 0.82, 0.78, 0.82, "t3i_sf_1"),
            kf("scale", 14.0, 0.72, 0.65, 0.72, "t3i_sf_2"),
        ],
        "t3_torii_shide": [
            kf("rotation", 0.0, -3.5, 0, 0, "t3i_ts_0"),
            kf("rotation", 7.0, 4.0, 0, 0, "t3i_ts_1"),
            kf("rotation", 14.0, -3.5, 0, 0, "t3i_ts_2"),
        ],
    }
    burn_tracks = {
        "t3_ember_orbit": [
            kf("rotation", 0.0, 0, 0, 0, "t3b_eo_0"),
            kf("rotation", 4.0, 0, 720, 0, "t3b_eo_1"),
            kf("position", 0.0, 0, 3.0, 0, "t3b_eo_p0"),
            kf("position", 2.0, 0, 9.0, 0, "t3b_eo_p1"),
            kf("position", 4.0, 0, 3.0, 0, "t3b_eo_p2"),
        ],
        "t3_solar_flare": [
            kf("scale", 0.0, 1.05, 1.15, 1.05, "t3b_sf_0"),
            kf("scale", 2.0, 1.28, 1.55, 1.28, "t3b_sf_1"),
            kf("scale", 4.0, 1.05, 1.15, 1.05, "t3b_sf_2"),
            kf("rotation", 0.0, 0, 0, 0, "t3b_sf_r0"),
            kf("rotation", 4.0, 0, 360, 0, "t3b_sf_r1"),
        ],
        "t3_torii_shide": [
            kf("rotation", 0.0, -9.0, 0, 0, "t3b_ts_0"),
            kf("rotation", 2.0, 11.0, 0, 0, "t3b_ts_1"),
            kf("rotation", 4.0, -9.0, 0, 0, "t3b_ts_2"),
        ],
    }
    for i in range(4):
        idle_tracks[f"slot_{i}"] = [
            kf("position", 0.0, 0, 0, 0, f"t3i_s{i}_p0"),
            kf("position", 7.0, 0, 1.8, 0, f"t3i_s{i}_p1"),
            kf("position", 14.0, 0, 0, 0, f"t3i_s{i}_p2"),
            kf("rotation", 0.0, 0, 0, 0, f"t3i_s{i}_r0"),
            kf("rotation", 14.0, 0, 360, 0, f"t3i_s{i}_r1"),
        ]
        burn_tracks[f"slot_{i}"] = [
            kf("position", 0.0, 0, 1.2, 0, f"t3b_s{i}_p0"),
            kf("position", 2.0, 0, 3.2, 0, f"t3b_s{i}_p1"),
            kf("position", 4.0, 0, 1.2, 0, f"t3b_s{i}_p2"),
            kf("rotation", 0.0, 0, 0, 0, f"t3b_s{i}_r0"),
            kf("rotation", 4.0, 0, 360, 0, f"t3b_s{i}_r1"),
        ]

    animations = [
        {"name": "idle", "length": 14.0, "tracks": idle_tracks},
        {"name": "burning", "length": 4.0, "tracks": burn_tracks},
    ]
    return m, slots, animations


# =============================================================================
# 5. Blockbench Serialization & Dual-Geometry (Cube + Mesh) Software Renderer
# =============================================================================

def collect_bone_uuids(outliner) -> dict[str, str]:
    found = {}

    def walk(nodes):
        for n in nodes:
            if isinstance(n, dict):
                found[n["name"]] = n["uuid"]
                walk(n.get("children", []))

    walk(outliner)
    return found


def make_bbmodel_doc(m: ModelBuilder, atlas_b64: str, animations: list[dict]) -> dict:
    bones = collect_bone_uuids(m.outliner)
    anim_list = []
    for anim in animations:
        animators = {}
        for bname, kfs in anim["tracks"].items():
            if bname not in bones:
                continue
            animators[bones[bname]] = {
                "name": bname,
                "type": "bone",
                "keyframes": kfs,
            }
        anim_list.append(
            {
                "uuid": uid(f"{m.name}/anim/{anim['name']}"),
                "name": anim["name"],
                "loop": "loop",
                "override": False,
                "length": anim["length"],
                "snapping": 24,
                "selected": anim["name"] == "idle",
                "animators": animators,
            }
        )
    return {
        "meta": {"format_version": "4.10", "model_format": "free", "box_uv": False},
        "name": m.name,
        "model_identifier": m.name,
        "visible_box": [1, 1, 0],
        "variable_placeholders": "",
        "variable_placeholder_buttons": [],
        "timeline_setups": [],
        "unhandled_root_fields": {},
        "resolution": {"width": TEX_SIZE, "height": TEX_SIZE},
        "elements": m.elements,
        "outliner": m.outliner,
        "textures": [
            {
                "path": "kagutsuchi_atlas.png",
                "name": "kagutsuchi_atlas.png",
                "folder": "block",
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
    light_key = np.array([0.38, 0.80, 0.46])
    light_warm = np.array([-0.4, 0.25, -0.5])
    ctr = np.array(center, dtype=float)

    # Dark volcanic twilight backdrop
    canvas = np.full((h, w, 3), [24, 18, 22], dtype=np.uint8)
    depth = np.full((h, w), -np.inf)

    scale = h / span
    for pts, uv in faces:
        normal = np.cross(pts[1] - pts[0], pts[2] - pts[0])
        length = np.linalg.norm(normal)
        if length < 1e-6 or normal @ forward <= 0:
            continue
        n_unit = normal / length
        shade = 0.52 + 0.42 * max(0.0, float(n_unit @ light_key)) + 0.12 * max(0.0, float(n_unit @ light_warm))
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
            # Subtle emissive boost for glowing flame/magma pixels (high R, warm)
            rgb = colors[vis, :3].astype(float)
            emissive = (rgb[:, 0] > 215) & (rgb[:, 1] > 80) & (rgb[:, 2] < 120)
            factor = np.where(emissive, np.maximum(shade, 0.96), shade)[:, None]
            canvas[y0:y1, x0:x1][mask] = np.clip(rgb * factor, 0, 255).astype(np.uint8)

    img = Image.fromarray(canvas)
    ImageDraw.Draw(img).text((12, 10), label, fill=(255, 224, 186), font_size=15)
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
    # Conservative animation envelope margin
    anim_margin = np.array([0.4, 0.8, 0.4])
    max_env = size_blocks + anim_margin
    clearance = [int(math.ceil(v)) for v in max_env]
    return {
        "static_quads": static_quads,
        "dynamic_quads": dynamic_quads,
        "total_quads": static_quads + dynamic_quads,
        "mesh_elements": mesh_count,
        "cube_elements": cube_count,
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
    v_front = render_view(faces_full, atlas, pw, ph, mid, span, 0, 8, f"{title} | Front (+Z)")
    v_side = render_view(faces_full, atlas, pw, ph, mid, span, 90, 8, f"{title} | Side (+X)")
    v_top = render_view(faces_full, atlas, pw, ph, mid, span * 1.05, 0, 78, f"{title} | Top")
    v_empty = render_view(faces_empty, atlas, pw, ph, mid, span * 1.02, 32, 22, f"{title} | Player View (Empty)")
    v_full = render_view(faces_full, atlas, pw, ph, mid, span * 1.02, 32, 22, f"{title} | Player View (Full Fuel)")

    sheet = Image.new("RGB", (pw * 3 + 8, ph * 2 + 4), (58, 38, 34))
    sheet.paste(v_front, (0, 0))
    sheet.paste(v_side, (pw + 4, 0))
    sheet.paste(v_top, (pw * 2 + 8, 0))
    sheet.paste(v_empty, (0, ph + 4))
    sheet.paste(v_full, (pw + 4, ph + 4))

    # Info panel in bottom-right tile
    info = Image.new("RGB", (pw, ph), (28, 20, 24))
    d = ImageDraw.Draw(info)
    sx, sy, sz = stats["static_size_blocks"]
    cx, cy, cz = stats["clearance_blocks"]
    lines = [
        f"{title}",
        "-" * 34,
        f"Static Size : {sx:.1f} x {sz:.1f} x {sy:.1f} blocks",
        f"Clearance   : {cx} x {cz} x {cy} blocks",
        f"Quads       : {stats['total_quads']} (static {stats['static_quads']} / anim {stats['dynamic_quads']})",
        f"Elements    : {stats['mesh_elements']} meshes, {stats['cube_elements']} cubes",
        f"Animations  : idle + burning (loop)",
        "Pedestals (canonical N, W, E, S):",
    ]
    for i, s in enumerate(stats["slots"]):
        lines.append(f"  slot_{i}: ({s[0]:.1f}, {s[1]:.1f}, {s[2]:.1f})")
    y = 26
    for line in lines:
        d.text((18, y), line, fill=(246, 218, 186), font_size=15)
        y += 26
    sheet.paste(info, (pw * 2 + 8, ph + 4))
    sheet.save(out_path)


def render_slot_map(all_stats: dict, out_path: Path):
    """Render top-down numbered slot positioning diagram for all 4 tiers."""
    cw, ch = 360, 360
    sheet = Image.new("RGB", (cw * 4 + 12, ch + 46), (26, 20, 24))
    draw_all = ImageDraw.Draw(sheet)
    draw_all.text((16, 12), "Kagutsuchi Flame (T0-T3) - Stable Slot Positioning Map (+Z South Front, 16u = 1 block)", fill=(255, 224, 186), font_size=16)

    names = ["T0: Hearth", "T1: Fire Shrine", "T2: Magma Furnace", "T3: Solar Sanctuary"]
    for idx in range(4):
        st = all_stats[f"tier_{idx}"]
        tile = Image.new("RGB", (cw, ch), (32, 24, 28))
        d = ImageDraw.Draw(tile)
        ox, oy = cw // 2, ch // 2
        lo_x, _, lo_z = st["bbox_min_units"]
        hi_x, _, hi_z = st["bbox_max_units"]
        max_ext = max(abs(lo_x), abs(hi_x), abs(lo_z), abs(hi_z), 48.0) * 1.25
        sc = (cw * 0.44) / max_ext

        # 1-block grid
        step = 16.0 * sc
        if step >= 8:
            for g in range(-12, 13):
                gx = int(ox + g * step)
                gy = int(oy + g * step)
                if 0 <= gx < cw:
                    d.line([(gx, 0), (gx, ch)], fill=(46, 36, 40), width=1)
                if 0 <= gy < ch:
                    d.line([(0, gy), (cw, gy)], fill=(46, 36, 40), width=1)

        # Static footprint box
        d.rectangle(
            [ox + lo_x * sc, oy + lo_z * sc, ox + hi_x * sc, oy + hi_z * sc],
            outline=(198, 114, 68),
            width=2,
        )
        # Anchor (0,0,0)
        d.ellipse([ox - 7, oy - 7, ox + 7, oy + 7], fill=(255, 146, 44), outline=(255, 232, 180), width=2)
        d.text((ox - 34, oy - 22), "Core(0,0)", fill=(255, 210, 150), font_size=11)

        # +Z Front arrow
        d.line([(ox, oy + 14), (ox, ch - 24)], fill=(210, 82, 54), width=2)
        d.text((ox - 28, ch - 22), "+Z Front", fill=(240, 128, 96), font_size=12)

        # 4 Slots
        labels = ["N", "W", "E", "S"]
        for si, (sx, sy, sz) in enumerate(st["slots"]):
            px, py = int(ox + sx * sc), int(oy + sz * sc)
            d.ellipse([px - 10, py - 10, px + 10, py + 10], fill=(230, 168, 56), outline=(255, 245, 210), width=2)
            d.text((px - 4, py - 7), str(si), fill=(30, 18, 12), font_size=12)
            d.text((px + 12, py - 8), f"s{si}({labels[si]})", fill=(255, 236, 188), font_size=11)

        d.text((12, 10), f"{names[idx]} ({st['clearance_blocks'][0]}x{st['clearance_blocks'][2]}x{st['clearance_blocks'][1]})", fill=(255, 224, 186), font_size=14)
        sheet.paste(tile, (idx * (cw + 4), 42))

    sheet.save(out_path)


def build_lineup_and_preview(docs: list[dict], atlas: np.ndarray, atlas_b64: str):
    # X offsets for true 1:1 scale side-by-side lineup
    offsets = [-240.0, -135.0, 20.0, 245.0]
    all_faces = []
    lineup_builder = ModelBuilder("kagutsuchi_all_tiers_lineup")
    for idx, (doc, ox) in enumerate(zip(docs, offsets)):
        all_faces.extend(extract_scene_faces(doc, hide_preview=False, offset=(ox, 0.0, 0.0)))
        # Embed each tier under a shifted root group for Blockbench inspection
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
        # Deep-copy shifted elements with fresh UUIDs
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
    (OUT / "kagutsuchi_all_tiers_lineup.bbmodel").write_text(
        json.dumps(lineup_doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8"
    )

    # Render 1:1 lineup panorama + 4 individual closeups on top row
    pw, ph = 380, 340
    top_row = []
    titles = ["Tier 0: Hearth", "Tier 1: Fire Shrine", "Tier 2: Magma Furnace", "Tier 3: Solar Sanctuary"]
    for idx, doc in enumerate(docs):
        f = extract_scene_faces(doc, hide_preview=False)
        pts = np.vstack([p for p, _ in f])
        mid = (pts.min(axis=0) + pts.max(axis=0)) * 0.5
        span = float(max(pts.max(axis=0) - pts.min(axis=0)) * 1.15)
        top_row.append(render_view(f, atlas, pw, ph, mid, span, 28, 20, titles[idx]))

    pano_w = pw * 4 + 12
    pano_h = 520
    pano = render_view(
        all_faces,
        atlas,
        pano_w,
        pano_h,
        center=(25.0, 120.0, 0.0),
        span=335.0,
        yaw_deg=18,
        pitch_deg=14,
        label="Kagutsuchi Flame (T0 -> T3) True 1:1 Scale Progression Lineup",
    )

    canvas = Image.new("RGB", (pano_w, ph + pano_h + 4), (58, 38, 34))
    for i, img in enumerate(top_row):
        canvas.paste(img, (i * (pw + 4), 0))
    canvas.paste(pano, (0, ph + 4))
    canvas.save(OUT / "preview_all_tiers_lineup.png")


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    atlas_path = OUT / "kagutsuchi_atlas.png"
    # Geometry edits must not repaint the delivered, shared atlas.
    atlas_img = Image.open(atlas_path).convert("RGBA")

    buf = io.BytesIO()
    atlas_img.save(buf, format="PNG")
    atlas_b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    atlas_np = np.array(atlas_img.convert("RGBA"))

    builders = [
        (0, "Tier 0 - Hearth of First Flame", build_tier_0),
        (1, "Tier 1 - Forged Copper Fire Shrine", build_tier_1),
        (2, "Tier 2 - Magma-Vein Furnace & Blade", build_tier_2),
        (3, "Tier 3 - Sanctuary of Solar Flame", build_tier_3),
    ]

    docs = []
    all_stats = {}
    for tier, title, fn in builders:
        m, slots, animations = fn()
        doc = make_bbmodel_doc(m, atlas_b64, animations)
        bb_path = OUT / f"kagutsuchi_tier_{tier}.bbmodel"
        bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        st = compute_stats(doc, slots)
        all_stats[f"tier_{tier}"] = st
        render_5in1_sheet(doc, atlas_np, st, title, OUT / f"preview_tier_{tier}.png")
        docs.append(doc)
        print(
            f"Tier {tier}: {st['static_size_blocks']} blocks | clearance {st['clearance_blocks']} "
            f"| quads={st['total_quads']} (static={st['static_quads']}, anim={st['dynamic_quads']}) "
            f"| meshes={st['mesh_elements']}, cubes={st['cube_elements']}"
        )

    render_slot_map(all_stats, OUT / "slot_map.png")
    build_lineup_and_preview(docs, atlas_np, atlas_b64)
    (OUT / "stats.json").write_text(json.dumps(all_stats, indent=2, ensure_ascii=False), encoding="utf-8")
    print("Done! Outputs written to:", OUT)


if __name__ == "__main__":
    main()
