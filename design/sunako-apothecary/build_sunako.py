#!/usr/bin/env python3
"""
少名渡汤仪式（gensokyou:sunako_circle）模型生成器
交付阶级：T1（煎汤石灶，4 供位）、T2（渡汤药亭，4 供位）、T3（少名渡汤阁，8 供位）
单位：16 模型单位 = 1 格，Y 向上，正面 +Z，核心原点 (0, 0, 0)。
"""
from __future__ import annotations

import base64
import io
import json
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from _bbmodel_kit import (
    ModelBuilder,
    build_lineup_and_preview,
    clamp_rgb,
    compute_stats,
    hash2,
    kf,
    make_bbmodel_doc,
    make_sway_track,
    render_5in1_sheet,
    render_slot_map,
)
from _mesh_winding import outward_mesh

OUT_DIR = Path(__file__).resolve().parent
PREFIX = "sunako_apothecary"
NS = "sunako_apothecary"
ATLAS_NAME = f"{PREFIX}_atlas.png"


# ---------------------------------------------------------------------------
# 1. 共享 256x256 程序化像素图集
# ---------------------------------------------------------------------------

UV_MAP: dict[str, tuple[int, int, int, int]] = {
    "slate_dark": (0, 0, 32, 32),
    "slate_mid": (32, 0, 64, 32),
    "slate_trim": (64, 0, 96, 32),
    "broth_deep": (96, 0, 128, 32),
    "broth_glow": (128, 0, 160, 32),
    "wood_dark": (160, 0, 192, 32),
    "wood_mid": (192, 0, 224, 32),
    "wood_plank": (224, 0, 256, 32),
    "wood_cabinet": (0, 32, 32, 64),
    "iron_cauldron": (32, 32, 64, 64),
    "bronze_trim": (64, 32, 96, 64),
    "copper_patina": (96, 32, 128, 64),
    "roof_tile": (128, 32, 160, 64),
    "roof_ridge": (160, 32, 192, 64),
    "paper_warm": (192, 32, 224, 64),
    "paper_tag": (224, 32, 256, 64),
    "cloth_teal": (0, 64, 32, 96),
    "cinnabar_seal": (32, 64, 64, 96),
    "bamboo_green": (64, 64, 96, 96),
    "herb_leaf": (96, 64, 128, 96),
    "plaster_wall": (128, 64, 160, 96),
    "bottle_glass": (160, 64, 192, 96),
    "bottle_cork": (192, 64, 224, 96),
    "plaque_face": (224, 64, 256, 96),
}


def _fill_tile(arr: np.ndarray, key: str, fn) -> None:
    u0, v0, u1, v1 = UV_MAP[key]
    w, h = u1 - u0, v1 - v0
    for y in range(h):
        for x in range(w):
            arr[v0 + y, u0 + x] = fn(x, y, w, h)


def build_atlas() -> Image.Image:
    arr = np.zeros((256, 256, 4), dtype=np.uint8)
    arr[:, :, 3] = 255

    # 玄石深色（台基侧面，带横砌石纹）
    def slate_dark(x, y, w, h):
        n = (hash2(x, y, 1) - 0.5) * 16
        seam = -14 if (y % 8 == 0 or ((x + (y // 8) * 7) % 16 == 0)) else 0
        return clamp_rgb(44 + n + seam, 50 + n + seam, 56 + n + seam)

    # 玄石铺面（青灰石板，细腻颗粒与交错缝）
    def slate_mid(x, y, w, h):
        n = (hash2(x, y, 2) - 0.5) * 14
        seam = -12 if (x % 16 == 0 or y % 16 == 0) else 0
        moss = 6 if hash2(x // 2, y // 2, 22) > 0.86 else 0
        return clamp_rgb(66 + n + seam - moss // 2, 74 + n + seam + moss, 80 + n + seam)

    # 雕石亮缘
    def slate_trim(x, y, w, h):
        n = (hash2(x, y, 3) - 0.5) * 12
        edge = 10 if (x in (0, w - 1) or y in (0, h - 1)) else 0
        return clamp_rgb(96 + n + edge, 104 + n + edge, 108 + n + edge)

    # 深汤青水（三途川药汤）
    def broth_deep(x, y, w, h):
        wave = math.sin(x * 0.45 + y * 0.2) * 8 + (hash2(x, y, 4) - 0.5) * 10
        return clamp_rgb(26 + wave * 0.4, 96 + wave, 104 + wave)

    # 浅汤青水（微光水面与药波）
    def broth_glow(x, y, w, h):
        r = math.hypot(x - 15.5, y - 15.5)
        ring = 14 if abs((r % 6.0) - 3.0) < 0.7 else 0
        n = (hash2(x, y, 5) - 0.5) * 12
        return clamp_rgb(58 + n + ring * 0.6, 152 + n + ring, 154 + n + ring)

    # 深桧漆木
    def wood_dark(x, y, w, h):
        grain = math.sin(x * 0.9 + hash2(x, y // 4, 6) * 2.0) * 7
        n = (hash2(x, y, 6) - 0.5) * 8
        return clamp_rgb(62 + grain + n, 40 + grain * 0.7 + n, 30 + grain * 0.5 + n)

    # 暖褐木作
    def wood_mid(x, y, w, h):
        grain = math.sin(x * 0.75 + hash2(x, y // 3, 7) * 1.8) * 8
        n = (hash2(x, y, 7) - 0.5) * 9
        return clamp_rgb(104 + grain + n, 68 + grain * 0.7 + n, 44 + grain * 0.5 + n)

    # 桥面木板（横缝）
    def wood_plank(x, y, w, h):
        seam = -18 if y % 6 == 0 else (6 if y % 6 == 1 else 0)
        grain = (hash2(x // 2, y, 8) - 0.5) * 12
        return clamp_rgb(122 + seam + grain, 84 + seam * 0.8 + grain, 56 + seam * 0.6 + grain)

    # 百子药柜抽屉面（4x4 小抽屉 + 铜拉手）
    def wood_cabinet(x, y, w, h):
        gx, gy = x % 8, y % 8
        if gx == 0 or gy == 0:
            return clamp_rgb(38, 24, 18)
        if gx in (3, 4) and gy in (4, 5):
            return clamp_rgb(196, 156, 76)  # 铜拉手
        if gy == 2 and gx in (2, 3, 4, 5):
            return clamp_rgb(218, 206, 178)  # 白色小药签贴纸
        n = (hash2(x, y, 9) - 0.5) * 10
        return clamp_rgb(84 + n, 52 + n, 34 + n)

    # 锻铁药锅
    def iron_cauldron(x, y, w, h):
        n = (hash2(x, y, 10) - 0.5) * 14
        hammer = 6 if hash2(x // 2, y // 2, 101) > 0.78 else 0
        return clamp_rgb(40 + n + hammer, 43 + n + hammer, 48 + n + hammer)

    # 温润青铜金
    def bronze_trim(x, y, w, h):
        sheen = math.sin((x + y) * 0.35) * 12
        n = (hash2(x, y, 11) - 0.5) * 10
        return clamp_rgb(186 + sheen + n, 146 + sheen * 0.8 + n, 74 + sheen * 0.5 + n)

    # 铜绿旧铜
    def copper_patina(x, y, w, h):
        n = (hash2(x, y, 12) - 0.5) * 16
        pat = 14 if hash2(x // 2, y // 2, 122) > 0.65 else 0
        return clamp_rgb(74 + n - pat // 2, 128 + n + pat, 118 + n + pat // 2)

    # 青灰筒瓦
    def roof_tile(x, y, w, h):
        rib = math.sin((x % 6) / 6.0 * math.pi) * 18 - 8
        lap = -12 if y % 8 == 0 else 0
        n = (hash2(x, y, 13) - 0.5) * 8
        return clamp_rgb(56 + rib + lap + n, 68 + rib + lap + n, 76 + rib + lap + n)

    # 屋脊深瓦
    def roof_ridge(x, y, w, h):
        n = (hash2(x, y, 14) - 0.5) * 10
        hi = 10 if y in (2, 3) else 0
        return clamp_rgb(42 + n + hi, 50 + n + hi, 56 + n + hi)

    # 暖白和纸灯笼
    def paper_warm(x, y, w, h):
        if x in (0, w - 1) or y in (0, h - 1) or x == w // 2 or y % 10 == 0:
            return clamp_rgb(70, 44, 28)  # 细木格
        glow = max(0.0, 1.0 - math.hypot(x - 15.5, y - 15.5) / 18.0) * 18
        n = (hash2(x, y, 15) - 0.5) * 6
        return clamp_rgb(236 + glow + n, 214 + glow * 0.8 + n, 162 + glow * 0.5 + n)

    # 药签木札（浅木+竖行墨迹+朱印）
    def paper_tag(x, y, w, h):
        if x in (0, w - 1) or y in (0, h - 1):
            return clamp_rgb(138, 102, 64)
        if 20 <= y <= 26 and 12 <= x <= 19:
            return clamp_rgb(184, 52, 42)  # 朱印
        if 5 <= y <= 17 and x in (14, 15, 16) and (y % 3 != 0):
            return clamp_rgb(44, 38, 36)  # 墨字
        n = (hash2(x, y, 16) - 0.5) * 8
        return clamp_rgb(220 + n, 198 + n, 154 + n)

    # 靛青暖帘
    def cloth_teal(x, y, w, h):
        weave = 4 if ((x + y) % 2 == 0) else -4
        n = (hash2(x, y, 17) - 0.5) * 8
        # 中央简易药葫芦纹
        d1 = math.hypot(x - 15.5, y - 12.0)
        d2 = math.hypot(x - 15.5, y - 20.0)
        if abs(d1 - 3.5) < 0.9 or abs(d2 - 5.2) < 0.9:
            return clamp_rgb(214, 206, 184)
        return clamp_rgb(38 + weave + n, 86 + weave + n, 94 + weave + n)

    # 朱砂赤漆
    def cinnabar_seal(x, y, w, h):
        n = (hash2(x, y, 18) - 0.5) * 12
        return clamp_rgb(176 + n, 48 + n * 0.5, 38 + n * 0.5)

    # 青竹筒
    def bamboo_green(x, y, w, h):
        node = -20 if y % 12 == 0 else (12 if y % 12 == 1 else 0)
        rib = math.sin(x * 0.6) * 6
        n = (hash2(x, y, 19) - 0.5) * 8
        return clamp_rgb(92 + node + rib + n, 128 + node + rib + n, 68 + node + rib + n)

    # 干草药束
    def herb_leaf(x, y, w, h):
        n = (hash2(x, y, 20) - 0.5) * 20
        stem = 18 if (x % 5 == 0 and y % 2 == 0) else 0
        return clamp_rgb(66 + n + stem, 96 + n + stem // 2, 52 + n)

    # 暖灰白漆喰墙
    def plaster_wall(x, y, w, h):
        if x in (0, 1, w - 2, w - 1) or y in (0, 1, h - 2, h - 1):
            return clamp_rgb(76, 50, 34)
        n = (hash2(x, y, 21) - 0.5) * 8
        return clamp_rgb(214 + n, 208 + n, 194 + n)

    # 预览药瓶青白琉璃
    def bottle_glass(x, y, w, h):
        hi = 26 if (4 <= x <= 9 and 4 <= y <= 24) else 0
        n = (hash2(x, y, 22) - 0.5) * 8
        return clamp_rgb(142 + hi + n, 206 + hi + n, 204 + hi + n)

    # 预览药瓶木塞
    def bottle_cork(x, y, w, h):
        n = (hash2(x, y, 23) - 0.5) * 14
        return clamp_rgb(154 + n, 114 + n, 72 + n)

    # 黑底金纹匾额（中央朱砂药葫芦纹 + 两侧金色云纹边框，避免像素汉字镜像）
    def plaque_face(x, y, w, h):
        if x in (0, 1, w - 2, w - 1) or y in (0, 1, h - 2, h - 1):
            return clamp_rgb(184, 144, 72)
        if (x in (3, w - 4) and 3 <= y <= h - 4) or (y in (3, h - 4) and 3 <= x <= w - 4):
            return clamp_rgb(122, 92, 46)
        # 中央药葫芦金边朱芯纹
        d_top = math.hypot(x - 15.5, y - 11.5)
        d_bot = math.hypot(x - 15.5, y - 19.5)
        if d_top < 3.4 or d_bot < 4.8:
            if d_top < 2.2 or d_bot < 3.4:
                return clamp_rgb(184, 52, 42)
            return clamp_rgb(226, 188, 92)
        # 两侧对称金色横波纹
        if y in (12, 19) and (6 <= x <= 9 or 22 <= x <= 25):
            return clamp_rgb(212, 174, 86)
        if y == 15 and (5 <= x <= 8 or 23 <= x <= 26):
            return clamp_rgb(212, 174, 86)
        n = (hash2(x, y, 24) - 0.5) * 6
        return clamp_rgb(32 + n, 28 + n, 26 + n)

    generators = {
        "slate_dark": slate_dark,
        "slate_mid": slate_mid,
        "slate_trim": slate_trim,
        "broth_deep": broth_deep,
        "broth_glow": broth_glow,
        "wood_dark": wood_dark,
        "wood_mid": wood_mid,
        "wood_plank": wood_plank,
        "wood_cabinet": wood_cabinet,
        "iron_cauldron": iron_cauldron,
        "bronze_trim": bronze_trim,
        "copper_patina": copper_patina,
        "roof_tile": roof_tile,
        "roof_ridge": roof_ridge,
        "paper_warm": paper_warm,
        "paper_tag": paper_tag,
        "cloth_teal": cloth_teal,
        "cinnabar_seal": cinnabar_seal,
        "bamboo_green": bamboo_green,
        "herb_leaf": herb_leaf,
        "plaster_wall": plaster_wall,
        "bottle_glass": bottle_glass,
        "bottle_cork": bottle_cork,
        "plaque_face": plaque_face,
    }
    for k, fn in generators.items():
        _fill_tile(arr, k, fn)

    return Image.fromarray(arr, mode="RGBA")


# ---------------------------------------------------------------------------
# 2. 公共构件与动画辅助
# ---------------------------------------------------------------------------

def add_preview_bottle(m: ModelBuilder, slot_idx: int, pos: tuple[float, float, float]) -> None:
    """在当前 slot_<id> 组内添加预览假药瓶（命名 preview_item_*，空盘自动隐藏）。"""
    x, y, z = pos
    # 瓶底与瓶腹（含汤青色三途川水）
    m.profile_mesh(
        f"preview_item_bottle_body_{slot_idx}",
        (x, y, z),
        sides=8,
        rings=[
            (0.0, 2.2),
            (0.8, 2.8),
            (3.6, 2.8),
            (5.0, 1.3),
            (6.4, 1.3),
            (6.8, 1.6),
        ],
        materials=[
            "broth_glow",
            "broth_glow",
            "bottle_glass",
            "bottle_glass",
            "bottle_glass",
        ],
        caps=("broth_deep", "bottle_glass"),
    )
    # 红绳系颈
    m.profile_mesh(
        f"preview_item_bottle_cord_{slot_idx}",
        (x, y + 5.2, z),
        sides=8,
        rings=[(0.0, 1.55), (0.65, 1.55)],
        materials=["cinnabar_seal"],
        caps=("cinnabar_seal", "cinnabar_seal"),
    )
    # 木塞
    m.profile_mesh(
        f"preview_item_bottle_cork_{slot_idx}",
        (x, y + 6.7, z),
        sides=6,
        rings=[(0.0, 0.95), (1.3, 1.15)],
        materials=["bottle_cork"],
        caps=("bottle_cork", "bottle_cork"),
    )


def add_bottle_pedestal(
    m: ModelBuilder,
    idx: int,
    x: float,
    base_y: float,
    z: float,
    height: float = 11.0,
    style: str = "stone",
) -> tuple[float, float, float]:
    """构建实体药瓶供台（静态），返回其顶面供瓶 locator 坐标。"""
    if style == "stone":
        # 玄石底座 + 收腰石柱 + 铜沿托盘
        m.profile_mesh(
            f"pedestal_body_{idx}",
            (x, base_y, z),
            sides=8,
            rings=[
                (0.0, 5.2),
                (2.0, 4.6),
                (3.0, 3.2),
                (height - 2.6, 3.2),
                (height - 1.4, 4.8),
                (height, 4.8),
            ],
            materials=[
                "slate_dark",
                "slate_trim",
                "slate_mid",
                "slate_trim",
                "bronze_trim",
            ],
            caps=("slate_dark", "slate_mid"),
        )
        # 铜盘浅凹边圈
        m.profile_mesh(
            f"pedestal_rim_{idx}",
            (x, base_y + height, z),
            sides=8,
            rings=[(0.0, 4.6), (0.7, 4.9), (0.7, 3.9), (0.0, 3.9)],
            materials=["bronze_trim", "bronze_trim", "bronze_trim", "bronze_trim"],
        )
        return (x, base_y + height + 0.1, z)

    # wood_tier 风格（用于 T2/T3 高阶木石瓶架）
    m.profile_mesh(
        f"pedestal_base_{idx}",
        (x, base_y, z),
        sides=8,
        rings=[(0.0, 5.6), (2.4, 5.0), (3.2, 4.0)],
        materials=["slate_dark", "slate_trim"],
        caps=("slate_dark", "slate_mid"),
    )
    # 四根细木脚
    for sx in (-2.5, 2.5):
        for sz in (-2.5, 2.5):
            m.cube(
                f"pedestal_leg_{idx}_{sx}_{sz}",
                (x + sx, base_y + 3.0 + (height - 5.0) * 0.5, z + sz),
                (1.5, height - 4.8, 1.5),
                "wood_dark",
                "wood_dark",
            )
    # 托盘与朱红镶边
    m.cube(
        f"pedestal_tray_{idx}",
        (x, base_y + height - 1.0, z),
        (9.2, 2.0, 9.2),
        "wood_mid",
        "wood_plank",
        "wood_dark",
    )
    m.profile_mesh(
        f"pedestal_ring_{idx}",
        (x, base_y + height, z),
        sides=8,
        rings=[(0.0, 4.2), (0.8, 4.4), (0.8, 3.5), (0.0, 3.5)],
        materials=["bronze_trim", "bronze_trim", "cinnabar_seal", "bronze_trim"],
    )
    return (x, base_y + height + 0.1, z)


def add_cauldron(
    m: ModelBuilder,
    center_y: float,
    radius: float,
    height: float,
    lid_group_name: str,
    prefix: str = "core",
) -> None:
    """构建中央渡汤药锅（静态锅体 + 平静药汤面）与独立锅盖动画组。"""
    # 三足铜脚
    for i in range(3):
        ang = math.radians(i * 120 + 30)
        fx = math.cos(ang) * (radius * 0.68)
        fz = math.sin(ang) * (radius * 0.68)
        m.profile_mesh(
            f"{prefix}_foot_{i}",
            (fx, center_y, fz),
            sides=6,
            rings=[(0.0, 2.0), (2.2, 1.6), (4.2, 2.4)],
            materials=["iron_cauldron", "bronze_trim"],
            caps=("iron_cauldron", "bronze_trim"),
        )

    # 锅身（12 边圆润锻铁药锅，带中腹青铜箍与收口）
    h0 = center_y + 2.8
    m.profile_mesh(
        f"{prefix}_cauldron_body",
        (0.0, h0, 0.0),
        sides=12,
        rings=[
            (0.0, radius * 0.58),
            (height * 0.22, radius * 0.96),
            (height * 0.45, radius * 1.04),
            (height * 0.56, radius * 1.06),
            (height * 0.80, radius * 0.90),
            (height * 0.94, radius * 0.82),
            (height, radius * 0.96),
        ],
        materials=[
            "iron_cauldron",
            "iron_cauldron",
            "bronze_trim",
            "iron_cauldron",
            "iron_cauldron",
            "bronze_trim",
        ],
        caps=("iron_cauldron", "broth_deep"),
    )

    # 平静的汤青药液面（微低于锅沿）
    m.profile_mesh(
        f"{prefix}_broth_surface",
        (0.0, h0 + height - 0.6, 0.0),
        sides=12,
        rings=[(0.0, radius * 0.78), (0.35, radius * 0.78)],
        materials=["broth_glow"],
        caps=("broth_deep", "broth_glow"),
    )

    # 两侧双铜耳
    for sx in (-1, 1):
        m.cube(
            f"{prefix}_ear_{sx}",
            (sx * (radius * 1.02), h0 + height * 0.78, 0.0),
            (2.4, 3.2, 3.6),
            "bronze_trim",
            "bronze_trim",
        )

    # 锅盖动画组（略偏半掩，露出半月汤青药面，idle 时轻缓呼吸）
    lid_y = h0 + height + 0.5
    m.push_group(lid_group_name, origin=(0.0, lid_y, -radius * 0.35), rotation=(-8.0, 0.0, 4.0))
    m.profile_mesh(
        f"{prefix}_lid_dome",
        (0.0, lid_y, -radius * 0.18),
        sides=12,
        rings=[
            (0.0, radius * 0.84),
            (1.2, radius * 0.86),
            (2.6, radius * 0.58),
            (3.4, radius * 0.24),
        ],
        materials=["wood_dark", "bronze_trim", "wood_mid"],
        caps=("wood_dark", "bronze_trim"),
    )
    # 锅盖木桥形提手
    m.cube(
        f"{prefix}_lid_handle",
        (0.0, lid_y + 4.0, -radius * 0.18),
        (radius * 0.55, 1.4, 1.8),
        "bronze_trim",
        "bronze_trim",
    )
    m.pop_group()


def add_hanging_tag(
    m: ModelBuilder,
    group_name: str,
    pivot: tuple[float, float, float],
    length: float = 7.0,
    width: float = 2.8,
) -> None:
    """挂于梁下或挑臂的木质药签（独立动画组）。"""
    px, py, pz = pivot
    m.push_group(group_name, origin=pivot)
    m.cube(f"{group_name}_cord", (px, py - 1.4, pz), (0.6, 2.8, 0.6), "cinnabar_seal", "cinnabar_seal")
    m.cube(
        f"{group_name}_board",
        (px, py - 2.6 - length * 0.5, pz),
        (width, length, 0.7),
        "paper_tag",
        "wood_mid",
    )
    m.pop_group()


def add_lantern(
    m: ModelBuilder,
    group_name: str,
    pivot: tuple[float, float, float],
    scale: float = 1.0,
) -> None:
    """檐下悬挂的和纸药灯（独立动画组）。"""
    px, py, pz = pivot
    m.push_group(group_name, origin=pivot)
    m.cube(f"{group_name}_chain", (px, py - 2.0 * scale, pz), (0.7, 4.0 * scale, 0.7), "iron_cauldron", "iron_cauldron")
    m.profile_mesh(
        f"{group_name}_cap_top",
        (px, py - 4.0 * scale, pz),
        sides=8,
        rings=[(0.0, 2.4 * scale), (1.0 * scale, 3.6 * scale)],
        materials=["wood_dark"],
        caps=("wood_dark", "wood_dark"),
    )
    m.profile_mesh(
        f"{group_name}_body",
        (px, py - 11.0 * scale, pz),
        sides=8,
        rings=[
            (0.0, 2.6 * scale),
            (1.6 * scale, 3.4 * scale),
            (5.4 * scale, 3.4 * scale),
            (7.0 * scale, 2.6 * scale),
        ],
        materials=["paper_warm", "paper_warm", "paper_warm"],
        caps=("wood_dark", "wood_dark"),
    )
    m.cube(f"{group_name}_tassel", (px, py - 12.6 * scale, pz), (1.0 * scale, 2.6 * scale, 1.0 * scale), "cinnabar_seal", "cinnabar_seal")
    m.pop_group()


def add_medicine_cabinet(
    m: ModelBuilder,
    prefix: str,
    center: tuple[float, float, float],
    width: float,
    height: float,
    depth: float,
    rot_y: float = 0.0,
) -> None:
    """和风百子药柜（纯静态视觉件，不构成额外库存容器）。"""
    cx, cy, cz = center
    m.push_group(f"{prefix}_cabinet", origin=(cx, cy, cz), rotation=(0.0, rot_y, 0.0))
    # 柜体与抽屉正面
    m.cube(
        f"{prefix}_body",
        (cx, cy + height * 0.5, cz),
        (width, height, depth),
        "wood_cabinet",
        "wood_dark",
        "wood_dark",
    )
    # 顶部翘檐木顶盖
    m.cube(
        f"{prefix}_top",
        (cx, cy + height + 1.0, cz),
        (width + 3.2, 2.0, depth + 2.6),
        "wood_dark",
        "wood_mid",
    )
    # 两侧深木包柱
    for sx in (-1, 1):
        m.cube(
            f"{prefix}_pillar_{sx}",
            (cx + sx * (width * 0.5 + 0.5), cy + height * 0.5, cz),
            (1.8, height + 0.8, depth + 0.8),
            "wood_dark",
            "wood_dark",
        )
    # 底座石脚
    m.cube(
        f"{prefix}_base",
        (cx, cy + 1.2, cz),
        (width + 1.4, 2.4, depth + 1.2),
        "slate_dark",
        "slate_trim",
    )
    m.pop_group()


def add_shishi_odoshi(
    m: ModelBuilder,
    group_name: str,
    base_pos: tuple[float, float, float],
    scale: float = 1.0,
) -> None:
    """竹制添水（惊鹿）：静态木支架 + 缓慢点头的摇竹筒。"""
    bx, by, bz = base_pos
    # 静态石盆与木叉支架
    m.profile_mesh(
        f"{group_name}_basin",
        (bx, by, bz),
        sides=8,
        rings=[(0.0, 5.2 * scale), (2.2 * scale, 5.6 * scale), (3.4 * scale, 5.2 * scale)],
        materials=["slate_dark", "slate_trim"],
        caps=("slate_dark", "broth_deep"),
    )
    for sz in (-2.6 * scale, 2.6 * scale):
        m.cube(
            f"{group_name}_post_{sz:.1f}",
            (bx, by + 5.5 * scale, bz + sz),
            (1.6 * scale, 8.6 * scale, 1.6 * scale),
            "wood_dark",
            "wood_dark",
        )
    # 引水立竹管
    m.profile_mesh(
        f"{group_name}_spout_post",
        (bx + 6.5 * scale, by, bz),
        sides=8,
        rings=[(0.0, 1.6 * scale), (12.0 * scale, 1.4 * scale)],
        materials=["bamboo_green"],
        caps=("bamboo_green", "bamboo_green"),
    )
    m.cube(
        f"{group_name}_spout_arm",
        (bx + 4.0 * scale, by + 11.4 * scale, bz),
        (5.6 * scale, 1.4 * scale, 1.4 * scale),
        "bamboo_green",
        "bamboo_green",
        rotation=(0.0, 0.0, 16.0),
    )

    # 动态摇竹筒
    pivot = (bx, by + 8.6 * scale, bz)
    m.push_group(group_name, origin=pivot)
    m.cube(
        f"{group_name}_rocker",
        (bx, by + 8.6 * scale, bz),
        (11.5 * scale, 1.8 * scale, 1.8 * scale),
        "bamboo_green",
        "bamboo_green",
        rotation=(0.0, 0.0, -14.0),
    )
    m.pop_group()


def add_noren(
    m: ModelBuilder,
    group_name: str,
    pivot: tuple[float, float, float],
    width: float = 7.0,
    height: float = 9.0,
) -> None:
    """檐下靛青药铺暖帘单片（独立动画组）。"""
    px, py, pz = pivot
    m.push_group(group_name, origin=pivot)
    m.cube(
        f"{group_name}_cloth",
        (px, py - height * 0.5, pz),
        (width, height, 0.8),
        "cloth_teal",
        "cloth_teal",
    )
    m.pop_group()


def make_breath_lid_track(ns: str, tag: str, length: float, lift: float = 0.45, tilt: float = 1.8) -> list[dict]:
    """锅盖极轻柔呼吸微动（温和待机，不表现沸腾工作态）。"""
    t0, t1, t2, t3, t4 = 0.0, length * 0.25, length * 0.5, length * 0.75, length
    return [
        kf(ns, "position", t0, 0.0, 0.0, 0.0, f"{tag}/p0", "catmullrom"),
        kf(ns, "position", t1, 0.0, lift * 0.7, 0.0, f"{tag}/p1", "catmullrom"),
        kf(ns, "position", t2, 0.0, lift, 0.0, f"{tag}/p2", "catmullrom"),
        kf(ns, "position", t3, 0.0, lift * 0.35, 0.0, f"{tag}/p3", "catmullrom"),
        kf(ns, "position", t4, 0.0, 0.0, 0.0, f"{tag}/p4", "catmullrom"),
        kf(ns, "rotation", t0, 0.0, 0.0, 0.0, f"{tag}/r0", "catmullrom"),
        kf(ns, "rotation", t1, -tilt, 0.0, tilt * 0.5, f"{tag}/r1", "catmullrom"),
        kf(ns, "rotation", t2, 0.0, 0.0, -tilt * 0.6, f"{tag}/r2", "catmullrom"),
        kf(ns, "rotation", t3, tilt * 0.7, 0.0, 0.0, f"{tag}/r3", "catmullrom"),
        kf(ns, "rotation", t4, 0.0, 0.0, 0.0, f"{tag}/r4", "catmullrom"),
    ]


def make_shishi_track(ns: str, tag: str, length: float) -> list[dict]:
    """添水竹筒慢节奏悠然俯仰。"""
    return [
        kf(ns, "rotation", 0.0, 0.0, 0.0, 0.0, f"{tag}/r0", "linear"),
        kf(ns, "rotation", length * 0.55, 0.0, 0.0, -4.0, f"{tag}/r1", "linear"),
        kf(ns, "rotation", length * 0.68, 0.0, 0.0, 22.0, f"{tag}/r2", "linear"),
        kf(ns, "rotation", length * 0.78, 0.0, 0.0, 18.0, f"{tag}/r3", "linear"),
        kf(ns, "rotation", length * 0.90, 0.0, 0.0, -2.0, f"{tag}/r4", "linear"),
        kf(ns, "rotation", length, 0.0, 0.0, 0.0, f"{tag}/r5", "linear"),
    ]


def make_static_slot_tracks(ns: str, slot_count: int, length: float) -> dict[str, list[dict]]:
    """供瓶位置完全稳定：零位移轨道，确保每个 clip 均保留全部 slot_<id> locator。"""
    tracks: dict[str, list[dict]] = {}
    for i in range(slot_count):
        tracks[f"slot_{i}"] = [
            kf(ns, "position", 0.0, 0.0, 0.0, 0.0, f"slot_{i}/p0"),
            kf(ns, "position", length, 0.0, 0.0, 0.0, f"slot_{i}/p1"),
        ]
    return tracks


# ---------------------------------------------------------------------------
# 3. T1 · 煎汤石灶（4 供位，约 6.4 x 6.2 x 4.0 格）
# ---------------------------------------------------------------------------

def build_t1() -> tuple[ModelBuilder, list[tuple[float, float, float]], list[dict]]:
    m = ModelBuilder(f"{PREFIX}_t1", f"{NS}_t1", UV_MAP)
    duration = 6.0

    # --- 静态主体 ---
    m.push_group("static_base")
    # 八角切角玄石台坪（宽约 5.6 格）
    m.profile_mesh(
        "t1_plinth",
        (0.0, 0.0, 0.0),
        sides=8,
        rings=[
            (0.0, 44.0),
            (3.0, 44.0),
            (4.5, 40.5),
            (6.0, 40.5),
        ],
        materials=["slate_dark", "slate_trim", "slate_mid"],
        caps=("slate_dark", "slate_mid"),
        phase_deg=22.5,
    )
    # 正面（+Z）石阶踏步，直入中央核心
    m.sloped_ramp_mesh(
        "t1_front_step",
        (0.0, 0.0, 46.5),
        width=26.0,
        length=10.0,
        h_low=1.5,
        h_high=6.0,
        direction="+Z",
        top_mat="slate_mid",
        side_mat="slate_dark",
    )
    # 中心玄石炉座（核心锚点 0,0,0）
    m.profile_mesh(
        "t1_hearth_ring",
        (0.0, 6.0, 0.0),
        sides=12,
        rings=[
            (0.0, 17.0),
            (2.4, 16.0),
            (3.6, 14.5),
        ],
        materials=["slate_dark", "slate_trim"],
        caps=("slate_dark", "slate_mid"),
    )
    # 后偏左：不对称深木悬臂药架（-X, -Z 侧）
    m.cube("t1_post_main", (-22.0, 32.0, -24.0), (5.0, 52.0, 5.0), "wood_dark", "wood_dark")
    m.profile_mesh(
        "t1_post_base",
        (-22.0, 6.0, -24.0),
        sides=8,
        rings=[(0.0, 5.2), (3.5, 4.4)],
        materials=["slate_trim"],
        caps=("slate_dark", "slate_trim"),
    )
    # 挑梁向右上方斜伸至药锅后上方（不遮挡核心上方净空）
    m.cube(
        "t1_cantilever_beam",
        (-6.0, 54.0, -20.0),
        (38.0, 4.2, 4.2),
        "wood_dark",
        "wood_mid",
        rotation=(0.0, -10.0, 6.0),
    )
    # 斜撑木肘
    m.cube(
        "t1_brace",
        (-14.0, 44.0, -22.5),
        (16.0, 3.0, 3.0),
        "wood_mid",
        "wood_mid",
        rotation=(0.0, -10.0, 42.0),
    )
    # 挑梁端头小瓦檐雨搭（斜面板）
    m.cube(
        "t1_mini_eave_f",
        (-6.0, 59.5, -16.0),
        (42.0, 1.8, 12.0),
        "roof_tile",
        "roof_tile",
        "wood_mid",
        rotation=(22.0, -10.0, 6.0),
    )
    m.cube(
        "t1_mini_eave_b",
        (-6.0, 59.5, -24.5),
        (42.0, 1.8, 12.0),
        "roof_tile",
        "roof_tile",
        "wood_mid",
        rotation=(-22.0, -10.0, 6.0),
    )
    m.cube(
        "t1_mini_ridge",
        (-6.0, 62.2, -20.2),
        (44.0, 2.4, 2.8),
        "roof_ridge",
        "roof_ridge",
        rotation=(0.0, -10.0, 6.0),
    )

    # 后偏右：低矮药臼与小型木药匣（+X, -Z 侧，营造自然不对称）
    m.profile_mesh(
        "t1_mortar",
        (18.0, 6.0, -24.0),
        sides=8,
        rings=[(0.0, 4.6), (2.2, 3.8), (6.4, 5.2), (7.6, 5.4), (7.6, 4.0), (3.6, 3.2)],
        materials=["slate_dark", "slate_mid", "slate_trim", "slate_trim", "slate_dark"],
        caps=("slate_dark", "slate_dark"),
    )
    m.cube("t1_pestle", (19.0, 13.0, -23.0), (1.8, 9.5, 1.8), "wood_mid", "wood_mid", rotation=(18.0, 10.0, -24.0))
    m.cube("t1_herb_box", (4.0, 9.5, -27.0), (13.0, 7.0, 8.0), "wood_cabinet", "wood_mid", "wood_dark", rotation=(0.0, -8.0, 0.0))

    # 4 座药瓶供台（固定在石坪四周，留出正面宽阔操作通道）
    pedestal_xz = [
        (-28.0, 22.0),   # slot_0 左前
        (28.0, 22.0),    # slot_1 右前
        (-30.0, -8.0),   # slot_2 左后
        (30.0, -8.0),    # slot_3 右后
    ]
    slots: list[tuple[float, float, float]] = []
    for i, (px, pz) in enumerate(pedestal_xz):
        slot_pos = add_bottle_pedestal(m, i, px, 6.0, pz, height=11.0, style="stone")
        slots.append(slot_pos)

    m.pop_group()  # static_base

    # --- 核心药锅 + 锅盖动画组 ---
    m.push_group("core_cauldron_group")
    add_cauldron(m, center_y=9.2, radius=11.5, height=13.0, lid_group_name="lid_pivot", prefix="t1")
    m.pop_group()

    # --- 动画装饰（药签 + 草药束） ---
    add_hanging_tag(m, "tag_0", (-12.0, 52.0, -21.0), length=7.5, width=2.8)
    add_hanging_tag(m, "tag_1", (-2.0, 53.0, -19.2), length=8.0, width=2.8)
    add_hanging_tag(m, "tag_2", (7.0, 54.0, -17.5), length=7.0, width=2.6)

    # 干草药悬束
    m.push_group("herb_bundle", origin=(-17.5, 51.0, -22.0))
    m.cube("herb_cord", (-17.5, 49.0, -22.0), (0.8, 4.0, 0.8), "cinnabar_seal", "cinnabar_seal")
    m.profile_mesh(
        "herb_tuft",
        (-17.5, 40.5, -22.0),
        sides=6,
        rings=[(0.0, 3.6), (3.2, 2.8), (7.0, 1.4)],
        materials=["herb_leaf", "herb_leaf"],
        caps=("herb_leaf", "cinnabar_seal"),
    )
    m.pop_group()

    # --- 真实供位 locator 组 + 预览假药瓶 ---
    for i, pos in enumerate(slots):
        m.push_group(f"slot_{i}", origin=pos)
        add_preview_bottle(m, i, pos)
        m.pop_group()

    # --- idle 动画轨道 ---
    tracks = make_static_slot_tracks(m.ns, len(slots), duration)
    tracks["lid_pivot"] = make_breath_lid_track(m.ns, "lid", duration, lift=0.4, tilt=1.6)
    tracks["tag_0"] = make_sway_track(m.ns, "tag_0", duration, amp_x=4.5, amp_z=3.0, phase_flip=False)
    tracks["tag_1"] = make_sway_track(m.ns, "tag_1", duration, amp_x=3.5, amp_z=4.2, phase_flip=True)
    tracks["tag_2"] = make_sway_track(m.ns, "tag_2", duration, amp_x=5.0, amp_z=2.5, phase_flip=False)
    tracks["herb_bundle"] = make_sway_track(m.ns, "herb", duration, amp_x=2.8, amp_z=2.2, phase_flip=True)

    clips = [{"name": "idle", "length": duration, "tracks": tracks}]
    return m, slots, clips


# ---------------------------------------------------------------------------
# 4. T2 · 渡汤药亭（4 供位，约 9.8 x 9.4 x 6.0 格）
# ---------------------------------------------------------------------------

def build_t2() -> tuple[ModelBuilder, list[tuple[float, float, float]], list[dict]]:
    m = ModelBuilder(f"{PREFIX}_t2", f"{NS}_t2", UV_MAP)
    duration = 8.0

    # --- 静态主体 ---
    m.push_group("static_structure")
    # 下层玄石护岸水池底座（约 9.4 x 9.0 格）
    m.profile_mesh(
        "t2_outer_bank",
        (0.0, 0.0, 0.0),
        sides=8,
        rings=[
            (0.0, 70.0),
            (4.0, 70.0),
            (5.5, 67.0),
        ],
        materials=["slate_dark", "slate_trim"],
        caps=("slate_dark", "broth_deep"),
        phase_deg=22.5,
    )
    # 池内平静汤青水带
    m.profile_mesh(
        "t2_water_sheet",
        (0.0, 5.2, 0.0),
        sides=8,
        rings=[(0.0, 62.0), (0.6, 62.0)],
        materials=["broth_glow"],
        caps=("broth_deep", "broth_glow"),
        phase_deg=22.5,
    )
    # 中央高出水面一阶的玄石药亭岛坪
    m.profile_mesh(
        "t2_inner_island",
        (0.0, 5.5, -2.0),
        sides=8,
        rings=[
            (0.0, 52.0),
            (3.5, 50.0),
            (4.5, 48.0),
        ],
        materials=["slate_dark", "slate_trim"],
        caps=("slate_dark", "slate_mid"),
        phase_deg=22.5,
    )

    # 正面（+Z）深木渡汤小桥（跨过前侧水带直通核心）
    m.cube("t2_bridge_deck", (0.0, 9.6, 56.0), (26.0, 2.4, 24.0), "wood_dark", "wood_plank", "wood_dark")
    m.sloped_ramp_mesh(
        "t2_bridge_ramp_front",
        (0.0, 0.0, 73.5),
        width=26.0,
        length=12.0,
        h_low=1.2,
        h_high=10.8,
        direction="+Z",
        top_mat="wood_plank",
        side_mat="wood_dark",
    )
    for sx in (-12.2, 12.2):
        m.cube(f"t2_bridge_rail_{sx}", (sx, 16.5, 56.0), (1.8, 2.0, 24.0), "wood_mid", "wood_mid")
        for pz in (46.0, 66.0):
            m.cube(f"t2_bridge_post_{sx}_{pz}", (sx, 14.5, pz), (2.6, 10.5, 2.6), "wood_dark", "bronze_trim")

    # 中心三阶石坛（核心 0,0,0）
    m.profile_mesh(
        "t2_core_dais",
        (0.0, 10.0, 0.0),
        sides=12,
        rings=[(0.0, 20.0), (2.5, 18.5), (4.0, 17.0)],
        materials=["slate_dark", "slate_trim"],
        caps=("slate_dark", "slate_mid"),
    )

    # 药亭四根主立柱（略偏后方，正面完全敞开方便交互）
    pillar_coords = [
        (-36.0, 20.0),
        (36.0, 20.0),
        (-36.0, -34.0),
        (36.0, -34.0),
    ]
    for idx, (px, pz) in enumerate(pillar_coords):
        m.profile_mesh(
            f"t2_pillar_stone_{idx}",
            (px, 10.0, pz),
            sides=8,
            rings=[(0.0, 4.6), (3.2, 3.8)],
            materials=["slate_trim"],
            caps=("slate_dark", "slate_trim"),
        )
        m.cube(f"t2_pillar_{idx}", (px, 38.0, pz), (4.8, 52.0, 4.8), "wood_dark", "wood_dark")
        # 斗拱托块
        m.cube(f"t2_bracket_{idx}", (px, 62.5, pz), (8.0, 3.0, 8.0), "wood_mid", "wood_mid")

    # 亭架横梁
    m.cube("t2_beam_f", (0.0, 64.5, 20.0), (80.0, 4.0, 4.2), "wood_dark", "wood_mid")
    m.cube("t2_beam_b", (0.0, 64.5, -34.0), (80.0, 4.0, 4.2), "wood_dark", "wood_mid")
    m.cube("t2_beam_l", (-36.0, 64.5, -7.0), (4.2, 4.0, 62.0), "wood_dark", "wood_mid")
    m.cube("t2_beam_r", (36.0, 64.5, -7.0), (4.2, 4.0, 62.0), "wood_dark", "wood_mid")

    # 歇山式斜坡青瓦亭顶（四面旋转瓦板，非对称挑檐：前檐略高敞开，后檐深垂护药柜）
    roof_cz = -7.0
    roof_y = 75.5
    # 前后主坡
    m.cube("t2_roof_front", (0.0, roof_y, roof_cz + 19.0), (96.0, 2.4, 38.0), "roof_tile", "roof_tile", "wood_mid", rotation=(28.0, 0.0, 0.0))
    m.cube("t2_roof_back", (0.0, roof_y, roof_cz - 19.0), (96.0, 2.4, 38.0), "roof_tile", "roof_tile", "wood_mid", rotation=(-28.0, 0.0, 0.0))
    # 左右侧檐翼
    m.cube("t2_roof_left", (-47.0, roof_y - 3.0, roof_cz), (22.0, 2.2, 72.0), "roof_tile", "roof_tile", "wood_mid", rotation=(0.0, 0.0, 22.0))
    m.cube("t2_roof_right", (47.0, roof_y - 3.0, roof_cz), (22.0, 2.2, 72.0), "roof_tile", "roof_tile", "wood_mid", rotation=(0.0, 0.0, -22.0))
    # 正脊 + 铜葫芦宝顶
    m.cube("t2_roof_ridge", (0.0, roof_y + 9.5, roof_cz), (86.0, 4.0, 4.6), "roof_ridge", "roof_ridge")
    for sx in (-43.0, 43.0):
        m.cube(f"t2_ridge_end_{sx}", (sx, roof_y + 11.2, roof_cz), (3.4, 5.5, 5.2), "bronze_trim", "bronze_trim")
    # 屋脊中央青铜小葫芦顶饰
    m.profile_mesh(
        "t2_gourd_finial",
        (0.0, roof_y + 11.5, roof_cz),
        sides=8,
        rings=[(0.0, 3.2), (2.4, 4.0), (5.2, 2.0), (7.6, 3.0), (10.2, 1.2), (12.0, 0.4)],
        materials=["bronze_trim", "bronze_trim", "copper_patina", "bronze_trim", "bronze_trim"],
        caps=("bronze_trim", "bronze_trim"),
    )

    # 后侧左侧（-X, -Z）：和风百子药柜（静态装饰）
    add_medicine_cabinet(m, "t2_left", center=(-14.0, 10.0, -34.0), width=32.0, height=30.0, depth=10.0, rot_y=0.0)
    # 药柜旁悬木药架与药罐
    m.cube("t2_herb_shelf", (18.0, 26.0, -34.0), (22.0, 2.2, 8.0), "wood_mid", "wood_plank")
    for j, jx in enumerate((12.0, 18.5, 24.5)):
        m.profile_mesh(
            f"t2_jar_{j}",
            (jx, 27.1, -34.0),
            sides=8,
            rings=[(0.0, 2.2), (2.2, 2.8), (4.6, 2.2), (5.6, 1.5)],
            materials=["copper_patina" if j == 1 else "slate_trim", "slate_trim", "bronze_trim"],
            caps=("slate_dark", "wood_dark"),
        )

    # 正面檐下横匾（黑底金字）
    m.cube("t2_plaque", (0.0, 58.0, 21.8), (20.0, 8.0, 1.6), "plaque_face", "wood_dark")

    # 右侧（+X 侧）竹制添水静态与动态部件（靠池外缘，与瓶座留出舒适间距）
    add_shishi_odoshi(m, "shishi_odoshi", base_pos=(52.0, 5.5, 4.0), scale=1.12)

    # 4 座木石药瓶供台（与 T1 槽数一致，保持清晰动线）
    pedestal_xz = [
        (-40.0, 34.0),   # slot_0 左前桥畔
        (40.0, 34.0),    # slot_1 右前水畔
        (-39.0, -14.0),  # slot_2 左药柜侧
        (39.0, -14.0),   # slot_3 右竹泉侧
    ]
    slots: list[tuple[float, float, float]] = []
    for i, (px, pz) in enumerate(pedestal_xz):
        slot_pos = add_bottle_pedestal(m, i, px, 10.0, pz, height=12.0, style="wood")
        slots.append(slot_pos)

    m.pop_group()  # static_structure

    # --- 核心渡汤主锅 + 锅盖动画 ---
    m.push_group("core_cauldron_group")
    add_cauldron(m, center_y=13.8, radius=13.5, height=15.0, lid_group_name="lid_pivot", prefix="t2")
    m.pop_group()

    # --- 动画装饰 ---
    # 悬吊铜杓（锅侧上方轻摇）
    m.push_group("ladle_pivot", origin=(14.0, 62.0, -4.0))
    m.cube("t2_ladle_chain", (14.0, 52.0, -4.0), (0.8, 20.0, 0.8), "iron_cauldron", "iron_cauldron")
    m.cube("t2_ladle_rod", (11.5, 40.0, -4.0), (1.2, 12.0, 1.2), "wood_mid", "wood_mid", rotation=(0.0, 0.0, -25.0))
    m.profile_mesh(
        "t2_ladle_cup",
        (8.5, 34.0, -4.0),
        sides=8,
        rings=[(0.0, 2.0), (1.8, 3.0), (2.4, 2.8)],
        materials=["bronze_trim", "bronze_trim"],
        caps=("bronze_trim", "broth_glow"),
    )
    m.pop_group()

    # 左右檐下和纸药灯
    add_lantern(m, "lantern_l", (-30.0, 62.5, 22.0), scale=1.05)
    add_lantern(m, "lantern_r", (30.0, 62.5, 22.0), scale=1.05)

    # 后檐靛青药铺暖帘 3 片
    add_noren(m, "noren_0", (-22.0, 62.5, 19.5), width=8.5, height=9.5)
    add_noren(m, "noren_1", (22.0, 62.5, 19.5), width=8.5, height=9.5)
    add_hanging_tag(m, "tag_0", (-36.0, 62.0, 4.0), length=8.5, width=3.0)

    # --- 真实供位 locator + 预览药瓶 ---
    for i, pos in enumerate(slots):
        m.push_group(f"slot_{i}", origin=pos)
        add_preview_bottle(m, i, pos)
        m.pop_group()

    # --- idle 动画轨道 ---
    tracks = make_static_slot_tracks(m.ns, len(slots), duration)
    tracks["lid_pivot"] = make_breath_lid_track(m.ns, "lid", duration, lift=0.5, tilt=1.8)
    tracks["ladle_pivot"] = make_sway_track(m.ns, "ladle", duration, amp_x=2.2, amp_z=3.0, phase_flip=False)
    tracks["lantern_l"] = make_sway_track(m.ns, "lantern_l", duration, amp_x=3.5, amp_z=2.8, phase_flip=False)
    tracks["lantern_r"] = make_sway_track(m.ns, "lantern_r", duration, amp_x=3.2, amp_z=3.6, phase_flip=True)
    tracks["noren_0"] = make_sway_track(m.ns, "noren_0", duration, amp_x=5.0, amp_z=1.0, phase_flip=False)
    tracks["noren_1"] = make_sway_track(m.ns, "noren_1", duration, amp_x=4.6, amp_z=1.0, phase_flip=True)
    tracks["tag_0"] = make_sway_track(m.ns, "tag_0", duration, amp_x=4.0, amp_z=3.5, phase_flip=False)
    tracks["shishi_odoshi"] = make_shishi_track(m.ns, "shishi", duration)

    clips = [{"name": "idle", "length": duration, "tracks": tracks}]
    return m, slots, clips


# ---------------------------------------------------------------------------
# 5. T3 · 少名渡汤阁（8 供位，约 13.2 x 12.6 x 8.4 格）
# ---------------------------------------------------------------------------

def build_t3() -> tuple[ModelBuilder, list[tuple[float, float, float]], list[dict]]:
    m = ModelBuilder(f"{PREFIX}_t3", f"{NS}_t3", UV_MAP)
    duration = 8.0

    # --- 静态主体 ---
    m.push_group("static_structure")
    # 宏阔八角玄石渡汤水庭外围（约 12.6 x 12.2 格）
    m.profile_mesh(
        "t3_outer_pool",
        (0.0, 0.0, 0.0),
        sides=8,
        rings=[
            (0.0, 96.0),
            (4.5, 96.0),
            (6.0, 92.0),
        ],
        materials=["slate_dark", "slate_trim"],
        caps=("slate_dark", "broth_deep"),
        phase_deg=22.5,
    )
    # 汤青色渡汤泉池水面
    m.profile_mesh(
        "t3_water_sheet",
        (0.0, 5.6, 0.0),
        sides=8,
        rings=[(0.0, 86.0), (0.6, 86.0)],
        materials=["broth_glow"],
        caps=("broth_deep", "broth_glow"),
        phase_deg=22.5,
    )
    # 中央玄石高台（主阁底座）
    m.profile_mesh(
        "t3_main_island",
        (0.0, 6.0, -6.0),
        sides=8,
        rings=[
            (0.0, 62.0),
            (4.5, 60.0),
            (6.0, 57.5),
        ],
        materials=["slate_dark", "slate_trim"],
        caps=("slate_dark", "slate_mid"),
        phase_deg=22.5,
    )
    # 左右双翼廊台（承托外翼 4 座药瓶供位与药柜/引泉台）
    for sx in (-1, 1):
        m.cube(f"t3_wing_deck_{sx}", (sx * 72.0, 9.0, -14.0), (36.0, 6.0, 68.0), "slate_dark", "slate_mid", "slate_dark")
        m.cube(f"t3_wing_trim_{sx}", (sx * 72.0, 12.4, -14.0), (37.5, 1.2, 69.5), "slate_trim", "slate_mid")
        # 连接中央高台与双翼的短木桥
        m.cube(f"t3_side_bridge_{sx}", (sx * 54.0, 11.4, -4.0), (14.0, 2.2, 20.0), "wood_dark", "wood_plank")

    # 正面（+Z）主拱木桥（宽敞直入核心）
    m.cube("t3_front_bridge_mid", (0.0, 11.4, 72.0), (32.0, 2.6, 32.0), "wood_dark", "wood_plank")
    m.sloped_ramp_mesh(
        "t3_front_ramp",
        (0.0, 0.0, 95.0),
        width=32.0,
        length=16.0,
        h_low=1.4,
        h_high=12.7,
        direction="+Z",
        top_mat="wood_plank",
        side_mat="wood_dark",
    )
    for sx in (-15.0, 15.0):
        m.cube(f"t3_bridge_rail_{sx}", (sx, 19.0, 72.0), (2.0, 2.2, 32.0), "cinnabar_seal", "wood_mid")
        for pz in (58.0, 72.0, 86.0):
            m.cube(f"t3_bridge_post_{sx}_{pz}", (sx, 16.5, pz), (3.0, 12.0, 3.0), "wood_dark", "bronze_trim")

    # 中心莲座石坛（核心锚点 0,0,0）
    m.profile_mesh(
        "t3_core_dais",
        (0.0, 12.0, 0.0),
        sides=12,
        rings=[(0.0, 23.0), (2.4, 21.5), (4.6, 19.5), (5.5, 19.5)],
        materials=["slate_dark", "slate_trim", "bronze_trim"],
        caps=("slate_dark", "slate_mid"),
    )

    # --- 重檐主阁立柱与大梁 ---
    main_pillars = [
        (-42.0, 24.0),
        (42.0, 24.0),
        (-42.0, -44.0),
        (42.0, -44.0),
    ]
    for idx, (px, pz) in enumerate(main_pillars):
        m.profile_mesh(
            f"t3_pillar_stone_{idx}",
            (px, 12.0, pz),
            sides=8,
            rings=[(0.0, 5.4), (3.8, 4.4)],
            materials=["slate_trim"],
            caps=("slate_dark", "slate_trim"),
        )
        m.cube(f"t3_pillar_low_{idx}", (px, 44.0, pz), (5.6, 60.0, 5.6), "wood_dark", "wood_dark")
        m.cube(f"t3_bracket_low_{idx}", (px, 73.0, pz), (9.5, 3.4, 9.5), "wood_mid", "wood_mid")

    # 下檐大梁
    m.cube("t3_beam_f", (0.0, 75.5, 24.0), (94.0, 4.6, 4.8), "wood_dark", "wood_mid")
    m.cube("t3_beam_b", (0.0, 75.5, -44.0), (94.0, 4.6, 4.8), "wood_dark", "wood_mid")
    m.cube("t3_beam_l", (-42.0, 75.5, -10.0), (4.8, 4.6, 76.0), "wood_dark", "wood_mid")
    m.cube("t3_beam_r", (42.0, 75.5, -10.0), (4.8, 4.6, 76.0), "wood_dark", "wood_mid")

    # 下层重檐裙瓦（四面起翘斜檐，留出中间上阁采光）
    low_eave_y = 83.5
    m.cube("t3_low_eave_f", (0.0, low_eave_y, 26.0), (118.0, 2.4, 28.0), "roof_tile", "roof_tile", "wood_mid", rotation=(26.0, 0.0, 0.0))
    m.cube("t3_low_eave_b", (0.0, low_eave_y, -46.0), (118.0, 2.4, 28.0), "roof_tile", "roof_tile", "wood_mid", rotation=(-26.0, 0.0, 0.0))
    m.cube("t3_low_eave_l", (-52.0, low_eave_y, -10.0), (26.0, 2.4, 88.0), "roof_tile", "roof_tile", "wood_mid", rotation=(0.0, 0.0, 24.0))
    m.cube("t3_low_eave_r", (52.0, low_eave_y, -10.0), (26.0, 2.4, 88.0), "roof_tile", "roof_tile", "wood_mid", rotation=(0.0, 0.0, -24.0))

    # 上层阁楼（收窄于后半区 -Z 偏心，错落华丽）
    upper_cz = -14.0
    m.cube("t3_upper_core", (0.0, 96.0, upper_cz), (58.0, 22.0, 44.0), "plaster_wall", "wood_dark")
    # 上层朱漆观汤木栏
    m.cube("t3_upper_balcony", (0.0, 86.0, upper_cz + 24.5), (66.0, 2.2, 8.0), "wood_dark", "wood_plank")
    m.cube("t3_upper_rail", (0.0, 92.5, upper_cz + 27.5), (66.0, 1.8, 1.8), "cinnabar_seal", "cinnabar_seal")
    for rx in (-30.0, -15.0, 0.0, 15.0, 30.0):
        m.cube(f"t3_upper_post_{rx}", (rx, 89.5, upper_cz + 27.5), (1.8, 6.5, 1.8), "wood_dark", "bronze_trim")

    # 上层重檐大屋顶
    top_y = 112.0
    m.cube("t3_top_roof_f", (0.0, top_y, upper_cz + 15.0), (84.0, 2.4, 34.0), "roof_tile", "roof_tile", "wood_mid", rotation=(30.0, 0.0, 0.0))
    m.cube("t3_top_roof_b", (0.0, top_y, upper_cz - 15.0), (84.0, 2.4, 34.0), "roof_tile", "roof_tile", "wood_mid", rotation=(-30.0, 0.0, 0.0))
    m.cube("t3_top_roof_l", (-40.0, top_y - 2.0, upper_cz), (20.0, 2.2, 60.0), "roof_tile", "roof_tile", "wood_mid", rotation=(0.0, 0.0, 24.0))
    m.cube("t3_top_roof_r", (40.0, top_y - 2.0, upper_cz), (20.0, 2.2, 60.0), "roof_tile", "roof_tile", "wood_mid", rotation=(0.0, 0.0, -24.0))
    m.cube("t3_top_ridge", (0.0, top_y + 8.5, upper_cz), (74.0, 4.4, 5.0), "roof_ridge", "roof_ridge")
    for sx in (-37.0, 37.0):
        m.cube(f"t3_top_ridge_end_{sx}", (sx, top_y + 10.6, upper_cz), (4.0, 6.5, 5.6), "bronze_trim", "bronze_trim")
    # 阁顶大青铜葫芦宝顶
    m.profile_mesh(
        "t3_gourd_finial",
        (0.0, top_y + 10.8, upper_cz),
        sides=10,
        rings=[(0.0, 4.2), (3.0, 5.4), (6.5, 2.6), (9.8, 3.8), (13.0, 1.4), (15.5, 0.5)],
        materials=["bronze_trim", "bronze_trim", "copper_patina", "bronze_trim", "bronze_trim"],
        caps=("bronze_trim", "bronze_trim"),
    )

    # 正面大匾额
    m.cube("t3_plaque", (0.0, 68.5, 26.2), (28.0, 10.5, 2.0), "plaque_face", "wood_dark")

    # --- 左翼（-X 侧）：双层百子药柜与药廊屋檐 ---
    add_medicine_cabinet(m, "t3_cab_back", center=(-16.0, 12.0, -45.0), width=36.0, height=36.0, depth=10.0, rot_y=0.0)
    add_medicine_cabinet(m, "t3_cab_wing", center=(-82.0, 12.5, -16.0), width=32.0, height=28.0, depth=9.5, rot_y=90.0)
    # 左翼挑檐亭顶
    for pz in (-40.0, 10.0):
        m.cube(f"t3_lwing_post_{pz}", (-84.0, 36.0, pz), (4.4, 46.0, 4.4), "wood_dark", "wood_dark")
    m.cube("t3_lwing_roof", (-78.0, 58.0, -15.0), (26.0, 2.2, 66.0), "roof_tile", "roof_tile", "wood_mid", rotation=(0.0, 0.0, 20.0))

    # --- 右翼（+X 侧）：高位药泉石缸 + 折节引泉竹槽 + 石灯笼 + 添水 ---
    # 高位药泉石缸（后右角）
    m.profile_mesh(
        "t3_spring_vat",
        (82.0, 12.5, -26.0),
        sides=10,
        rings=[(0.0, 10.5), (4.0, 11.5), (14.0, 12.2), (17.5, 11.0), (19.0, 12.0)],
        materials=["slate_dark", "slate_mid", "copper_patina", "bronze_trim"],
        caps=("slate_dark", "broth_glow"),
    )
    # 折节引泉竹槽（三段斜接竹筒 + 铜箍，零绕序翻转，水流自然落入中央汤池边缘）
    m.cube(
        "t3_bamboo_chute_a",
        (73.5, 27.5, -21.0),
        (12.0, 2.4, 2.4),
        "bamboo_green",
        "bamboo_green",
        rotation=(0.0, 26.0, 18.0),
    )
    m.cube(
        "t3_bamboo_joint_a",
        (68.2, 25.0, -18.5),
        (2.4, 3.0, 3.0),
        "copper_patina",
        "bronze_trim",
        rotation=(0.0, 26.0, 0.0),
    )
    m.cube(
        "t3_bamboo_chute_b",
        (64.0, 22.0, -15.5),
        (11.5, 2.2, 2.2),
        "bamboo_green",
        "bamboo_green",
        rotation=(0.0, 42.0, 24.0),
    )
    m.cube(
        "t3_bamboo_prop",
        (68.2, 18.5, -18.5),
        (1.8, 12.5, 1.8),
        "wood_dark",
        "wood_dark",
    )
    # 右翼石灯笼（中后外侧）
    m.profile_mesh(
        "t3_stone_lantern",
        (84.0, 12.5, -5.0),
        sides=8,
        rings=[
            (0.0, 5.2), (3.0, 4.2), (12.0, 3.0), (14.5, 5.4),
            (20.0, 4.4), (22.0, 7.2), (26.0, 2.0),
        ],
        materials=["slate_dark", "slate_mid", "slate_trim", "paper_warm", "slate_trim", "slate_dark"],
        caps=("slate_dark", "slate_trim"),
    )
    # 右翼前畔竹添水（错开瓶座 slot_5，留出充足观景与通行空间）
    add_shishi_odoshi(m, "shishi_odoshi", base_pos=(79.0, 12.5, 14.0), scale=1.0)

    # 后侧右侧高架草药架
    add_medicine_cabinet(m, "t3_cab_back_r", center=(20.0, 12.0, -45.0), width=28.0, height=32.0, depth=10.0, rot_y=0.0)

    # --- 8 座药瓶供台（内环 4 座 + 双翼廊道 4 座） ---
    pedestal_specs = [
        (-41.0, 38.0, 12.0, "wood"),   # slot_0 内环左前
        (41.0, 38.0, 12.0, "wood"),    # slot_1 内环右前
        (-46.0, -24.0, 12.0, "wood"),  # slot_2 内环左后
        (46.0, -24.0, 12.0, "wood"),   # slot_3 内环右后
        (-72.0, 12.0, 12.5, "stone"),  # slot_4 左翼前廊
        (68.0, 2.0, 12.5, "stone"),    # slot_5 右翼泉廊（宽敞居中，不与添水/灯笼打架）
        (-68.0, -42.0, 12.5, "stone"), # slot_6 左后药廊
        (68.0, -42.0, 12.5, "stone"),  # slot_7 右后泉廊
    ]
    slots: list[tuple[float, float, float]] = []
    for i, (px, pz, by, st) in enumerate(pedestal_specs):
        slot_pos = add_bottle_pedestal(m, i, px, by, pz, height=12.0, style=st)
        slots.append(slot_pos)

    m.pop_group()  # static_structure

    # --- 核心八瓣青铜大药鼎 + 锅盖动画 ---
    m.push_group("core_cauldron_group")
    add_cauldron(m, center_y=17.2, radius=15.5, height=17.0, lid_group_name="lid_pivot", prefix="t3")
    m.pop_group()

    # --- 动画装饰 ---
    # 悬垂青铜香药吊架（主阁梁下，核心高处，不遮挡操作视野）
    m.push_group("censer_pivot", origin=(0.0, 74.0, -10.0))
    m.cube("t3_censer_chain", (0.0, 64.0, -10.0), (1.0, 20.0, 1.0), "iron_cauldron", "iron_cauldron")
    m.profile_mesh(
        "t3_censer_bowl",
        (0.0, 50.0, -10.0),
        sides=8,
        rings=[(0.0, 2.2), (2.0, 5.2), (4.5, 6.0), (6.0, 4.0)],
        materials=["bronze_trim", "copper_patina", "bronze_trim"],
        caps=("bronze_trim", "bronze_trim"),
    )
    m.pop_group()

    # 四角檐下和纸药灯
    add_lantern(m, "lantern_fl", (-36.0, 73.5, 26.5), scale=1.15)
    add_lantern(m, "lantern_fr", (36.0, 73.5, 26.5), scale=1.15)
    add_lantern(m, "lantern_bl", (-38.0, 73.5, -46.5), scale=1.05)
    add_lantern(m, "lantern_br", (38.0, 73.5, -46.5), scale=1.05)

    # 左翼药签风铃 3 枚
    add_hanging_tag(m, "chime_0", (-72.0, 55.0, -28.0), length=8.5, width=3.0)
    add_hanging_tag(m, "chime_1", (-72.0, 55.0, -14.0), length=9.0, width=3.0)
    add_hanging_tag(m, "chime_2", (-72.0, 55.0, 0.0), length=8.0, width=2.8)

    # 正面檐下靛青暖帘 3 片
    add_noren(m, "noren_0", (-24.0, 73.0, 23.5), width=9.0, height=10.5)
    add_noren(m, "noren_1", (24.0, 73.0, 23.5), width=9.0, height=10.5)

    # --- 真实供位 locator + 预览药瓶 ---
    for i, pos in enumerate(slots):
        m.push_group(f"slot_{i}", origin=pos)
        add_preview_bottle(m, i, pos)
        m.pop_group()

    # --- idle 动画轨道 ---
    tracks = make_static_slot_tracks(m.ns, len(slots), duration)
    tracks["lid_pivot"] = make_breath_lid_track(m.ns, "lid", duration, lift=0.55, tilt=1.8)
    tracks["censer_pivot"] = make_sway_track(m.ns, "censer", duration, amp_x=2.0, amp_z=2.4, phase_flip=False)
    tracks["lantern_fl"] = make_sway_track(m.ns, "lfl", duration, amp_x=3.2, amp_z=2.6, phase_flip=False)
    tracks["lantern_fr"] = make_sway_track(m.ns, "lfr", duration, amp_x=3.0, amp_z=3.4, phase_flip=True)
    tracks["lantern_bl"] = make_sway_track(m.ns, "lbl", duration, amp_x=2.6, amp_z=3.0, phase_flip=True)
    tracks["lantern_br"] = make_sway_track(m.ns, "lbr", duration, amp_x=3.4, amp_z=2.4, phase_flip=False)
    tracks["chime_0"] = make_sway_track(m.ns, "ch0", duration, amp_x=4.5, amp_z=3.2, phase_flip=False)
    tracks["chime_1"] = make_sway_track(m.ns, "ch1", duration, amp_x=3.6, amp_z=4.4, phase_flip=True)
    tracks["chime_2"] = make_sway_track(m.ns, "ch2", duration, amp_x=4.8, amp_z=2.8, phase_flip=False)
    tracks["noren_0"] = make_sway_track(m.ns, "nr0", duration, amp_x=4.5, amp_z=1.0, phase_flip=False)
    tracks["noren_1"] = make_sway_track(m.ns, "nr1", duration, amp_x=4.2, amp_z=1.0, phase_flip=True)
    tracks["shishi_odoshi"] = make_shishi_track(m.ns, "shishi", duration)

    clips = [{"name": "idle", "length": duration, "tracks": tracks}]
    return m, slots, clips


# ---------------------------------------------------------------------------
# 6. 绕序自检与导出流程
# ---------------------------------------------------------------------------

def audit_winding(doc: dict, tier_label: str) -> dict:
    """用 _mesh_winding.outward_mesh 检查所有非预览 mesh 绕序健康度。"""
    mesh_count = 0
    reversed_total = 0
    repaired_caps_total = 0
    errors: list[str] = []
    for elem in doc.get("elements", []):
        if elem.get("type") != "mesh":
            continue
        mesh_count += 1
        try:
            _, rep = outward_mesh(elem)
            reversed_total += rep.reversed_faces
            repaired_caps_total += rep.repaired_caps
        except Exception as exc:
            errors.append(f"{elem.get('name')}: {exc}")
    summary = {
        "tier": tier_label,
        "meshes": mesh_count,
        "reversed_faces": reversed_total,
        "repaired_caps": repaired_caps_total,
        "errors": errors,
    }
    print(f"[winding] {tier_label}: meshes={mesh_count}, reversed={reversed_total}, repaired_caps={repaired_caps_total}, errors={len(errors)}")
    for e in errors:
        print(f"  WARN: {e}")
    return summary


def main() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    atlas_img = build_atlas()
    atlas_path = OUT_DIR / ATLAS_NAME
    atlas_img.save(atlas_path)
    atlas_np = np.array(atlas_img)

    buf = io.BytesIO()
    atlas_img.save(buf, format="PNG")
    atlas_b64 = base64.b64encode(buf.getvalue()).decode("ascii")

    specs = [
        ("t1", "T1 Stone Hearth (4 slots)", "T1 Hearth (4)", build_t1),
        ("t2", "T2 Herb Pavilion (4 slots)", "T2 Pavilion (4)", build_t2),
        ("t3", "T3 Grand Bathhouse Pavilion (8 slots)", "T3 Grand Pavilion (8)", build_t3),
    ]

    docs: list[dict] = []
    all_stats_indexed: dict[str, dict] = {}
    stats_by_tier: dict[str, dict] = {}
    winding_reports: list[dict] = []
    slot_labels: list[list[str]] = []

    for idx, (tier_key, title, short_title, builder_fn) in enumerate(specs):
        m, slots, clips = builder_fn()
        doc = make_bbmodel_doc(m, ATLAS_NAME, atlas_b64, clips)
        bb_path = OUT_DIR / f"{PREFIX}_{tier_key}.bbmodel"
        bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

        stats = compute_stats(doc, slots)
        winding_reports.append(audit_winding(doc, tier_key.upper()))
        render_5in1_sheet(doc, atlas_np, stats, f"Sunako Apothecary - {title}", OUT_DIR / f"{PREFIX}_{tier_key}_preview.png")

        docs.append(doc)
        all_stats_indexed[f"tier_{idx}"] = stats
        stats_by_tier[tier_key] = stats
        slot_labels.append([f"S{i}" for i in range(len(slots))])
        print(
            f"[build] {tier_key.upper()}: quads={stats['total_quads']} (static={stats['static_quads']}/anim={stats['dynamic_quads']}), "
            f"blocks={stats['static_size_blocks']}, slots={len(slots)}"
        )

    # 槽位编号图（显式标注 T1/T2/T3）
    render_slot_map(
        header="Sunako Apothecary (sunako_circle) - T1 / T2 / T3 Slot Map (Core at 0,0,0)",
        tier_names=[s[1] for s in specs],
        slot_labels=slot_labels,
        all_stats=all_stats_indexed,
        out_path=OUT_DIR / f"{PREFIX}_slot_map.png",
        core_color=(76, 178, 176),
        slot_color=(224, 174, 78),
    )

    # 同比例三阶并排图
    build_lineup_and_preview(
        ns=f"{NS}_lineup",
        prefix=PREFIX,
        atlas_filename=ATLAS_NAME,
        docs=docs,
        tier_titles=[s[2] for s in specs],
        pano_label="Sunako Apothecary (sunako_circle) - T1 / T2 / T3 Lineup",
        atlas=atlas_np,
        atlas_b64=atlas_b64,
        out_dir=OUT_DIR,
    )

    summary = {
        "business_id": "gensokyou:sunako_circle",
        "model_family": PREFIX,
        "tiers": stats_by_tier,
        "winding_audit": winding_reports,
    }
    (OUT_DIR / "stats.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
    print("[done] All sunako_apothecary assets generated.")


if __name__ == "__main__":
    main()
