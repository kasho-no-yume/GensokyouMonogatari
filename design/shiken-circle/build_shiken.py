# -*- coding: utf-8 -*-
"""
思兼神封 (shiken_circle) 模型仪式三阶生成器 (T1 / T2 / T3)
- 业务 ID: shiken_circle (非 omoikane_circle)
- 阶级: T1 / T2 / T3，累计供位数: 4 / 4 / 4 (slot_0 ~ slot_3)
- 主题演进:
    T1 思兼议事书案 (6.5x6.5 格)
    T2 思兼藏卷封殿 (10.0x10.0 格)
    T3 思兼智神封印殿 (13.5x13.5 格)
- 严格禁止书轮/万向节自转环；核心额外槽保持净空；四供位稳定编号。
"""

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
ATLAS_FILENAME = "shiken_circle_atlas.png"
NS_BASE = "gensokyou:shiken_circle"

# ---------------------------------------------------------------------------
# 1. 共享 256x256 RGBA 程序化像素图集 (4x4 网格，每格 64x64)
# ---------------------------------------------------------------------------
TILE_NAMES = [
    ["stone_base", "stone_slate", "wood_dark", "wood_oak"],
    ["wood_trim", "bronze", "verdigris", "gold_trim"],
    ["indigo_cloth", "lapis_rune", "paper_scroll", "vermilion_seal"],
    ["book_shelf", "book_pages", "tray_indigo", "core_mat"],
]


def build_uv_map():
    uv = {}
    for row, cols in enumerate(TILE_NAMES):
        for col, name in enumerate(cols):
            u0 = col * 64 + 1
            v0 = row * 64 + 1
            uv[name] = (u0, v0, u0 + 62, v0 + 62)
    return uv


def _fill_tile(arr, row, col, fn):
    x0, y0 = col * 64, row * 64
    for ly in range(64):
        for lx in range(64):
            arr[y0 + ly, x0 + lx] = fn(lx, ly)


def generate_atlas():
    arr = np.zeros((256, 256, 4), dtype=np.uint8)

    # (0,0) stone_base: 青灰石阶
    def t_stone_base(x, y):
        n = hash2(x // 2, y // 2, 11)
        grain = hash2(x, y, 17)
        seam = (y % 16 == 0) or ((x + (y // 16) * 16) % 32 == 0)
        base = 114 + int((n - 0.5) * 18 + (grain - 0.5) * 10)
        if seam:
            base -= 22
        return clamp_rgb(base - 4, base, base + 8)

    # (0,1) stone_slate: 墨青碑石
    def t_stone_slate(x, y):
        n = hash2(x // 2, y // 2, 23)
        vein = math.sin((x * 0.25 + y * 0.12) + n * 1.4)
        base = 62 + int((n - 0.5) * 14 + vein * 6)
        border = (x < 3 or x >= 61 or y < 3 or y >= 61)
        if border:
            base += 14
        return clamp_rgb(base - 6, base + 2, base + 14)

    # (0,2) wood_dark: 深栗古木
    def t_wood_dark(x, y):
        band = math.sin(x * 0.45 + hash2(x // 3, y // 8, 31) * 2.5)
        n = hash2(x, y // 2, 37)
        r = 68 + int(band * 7 + (n - 0.5) * 10)
        g = 43 + int(band * 5 + (n - 0.5) * 8)
        b = 30 + int(band * 3 + (n - 0.5) * 6)
        if x % 16 == 0:
            r -= 12
            g -= 8
            b -= 6
        return clamp_rgb(r, g, b)

    # (0,3) wood_oak: 温润案木
    def t_wood_oak(x, y):
        band = math.sin(y * 0.35 + hash2(x // 8, y // 3, 41) * 2.2)
        n = hash2(x // 2, y, 43)
        r = 128 + int(band * 9 + (n - 0.5) * 12)
        g = 89 + int(band * 7 + (n - 0.5) * 9)
        b = 54 + int(band * 5 + (n - 0.5) * 7)
        return clamp_rgb(r, g, b)

    # (1,0) wood_trim: 雕花木框
    def t_wood_trim(x, y):
        edge = min(x, 63 - x, y, 63 - y)
        n = hash2(x, y, 53)
        if edge in (2, 3):
            return clamp_rgb(188 + int((n - 0.5) * 16), 152 + int((n - 0.5) * 14), 84)
        if edge < 6:
            return clamp_rgb(56 + int((n - 0.5) * 10), 34, 24)
        # 中心菱形回纹
        cx, cy = abs(x - 31.5), abs(y - 31.5)
        if abs((cx + cy) - 18) < 1.5 or abs((cx + cy) - 10) < 1.3:
            return clamp_rgb(104, 70, 44)
        return clamp_rgb(80 + int((n - 0.5) * 10), 50 + int((n - 0.5) * 8), 34)

    # (1,1) bronze: 旧青铜
    def t_bronze(x, y):
        n = hash2(x // 2, y // 2, 61)
        patina = hash2(x // 4, y // 4, 67)
        r = 126 + int((n - 0.5) * 20)
        g = 102 + int((n - 0.5) * 16)
        b = 64 + int((n - 0.5) * 12)
        if patina > 0.78:
            r -= 32
            g += 22
            b += 26
        # 角落铆钉
        if (x in (5, 58) and y in (5, 58)):
            r += 34
            g += 28
            b += 14
        return clamp_rgb(r, g, b)

    # (1,2) verdigris: 铜绿瓦/饰
    def t_verdigris(x, y):
        rib = math.sin(x * math.pi / 4.0)  # 瓦楞感
        n = hash2(x // 2, y // 2, 71)
        rust = hash2(x // 5, y // 5, 73)
        r = 72 + int(rib * 12 + (n - 0.5) * 14)
        g = 148 + int(rib * 16 + (n - 0.5) * 16)
        b = 134 + int(rib * 14 + (n - 0.5) * 14)
        if y % 16 == 0:
            r -= 16
            g -= 22
            b -= 18
        if rust > 0.84:
            r += 26
            g -= 18
            b -= 24
        return clamp_rgb(r, g, b)

    # (1,3) gold_trim: 鎏金嵌线
    def t_gold_trim(x, y):
        n = hash2(x // 2, y // 2, 79)
        sheen = math.sin((x + y) * 0.16) * 16
        return clamp_rgb(
            218 + int(sheen + (n - 0.5) * 14),
            178 + int(sheen * 0.8 + (n - 0.5) * 12),
            84 + int(sheen * 0.4 + (n - 0.5) * 10),
        )

    # (2,0) indigo_cloth: 靛青织锦
    def t_indigo_cloth(x, y):
        weave = ((x + y) % 2) * 5
        n = hash2(x, y, 83)
        edge = min(x, 63 - x, y, 63 - y)
        if edge in (3, 4):
            return clamp_rgb(206, 170, 88)
        # 细微云雷暗纹
        pat = ((x % 16 in (2, 13)) and (2 <= y % 16 <= 13)) or (
            (y % 16 in (2, 13)) and (2 <= x % 16 <= 13)
        )
        add = 12 if pat else 0
        return clamp_rgb(
            28 + weave + add + int((n - 0.5) * 8),
            48 + weave + add + int((n - 0.5) * 10),
            98 + weave + add + int((n - 0.5) * 12),
        )

    # (2,1) lapis_rune: 青金石符石
    def t_lapis_rune(x, y):
        n = hash2(x // 2, y // 2, 89)
        fleck = hash2(x, y, 97)
        r = 24 + int((n - 0.5) * 14)
        g = 56 + int((n - 0.5) * 18)
        b = 148 + int((n - 0.5) * 26)
        if fleck > 0.94:
            return clamp_rgb(228, 198, 102)
        # 发光靛青几何符线
        cx, cy = abs(x - 31.5), abs(y - 31.5)
        ring = abs(max(cx, cy) - 21) < 1.5 or abs(cx + cy - 22) < 1.4
        cross = (cx < 1.5 and cy < 15) or (cy < 1.5 and cx < 15)
        if ring or cross:
            return clamp_rgb(104, 198, 248)
        return clamp_rgb(r, g, b)

    # (2,2) paper_scroll: 宣纸卷轴
    def t_paper_scroll(x, y):
        n = hash2(x, y, 101)
        r = 232 + int((n - 0.5) * 12)
        g = 220 + int((n - 0.5) * 12)
        b = 192 + int((n - 0.5) * 14)
        # 红栏线
        if y in (6, 57) or x in (6, 57):
            return clamp_rgb(184, 72, 62)
        # 竖行墨字感
        if 11 <= x <= 52 and 11 <= y <= 52 and (x % 7 in (0, 1)):
            ink = hash2(x // 2, y // 2, 107)
            if ink > 0.42:
                return clamp_rgb(54, 48, 44)
        return clamp_rgb(r, g, b)

    # (2,3) vermilion_seal: 朱砂神印
    def t_vermilion_seal(x, y):
        n = hash2(x, y, 113)
        edge = min(x, 63 - x, y, 63 - y)
        if edge < 4:
            return clamp_rgb(176 + int((n - 0.5) * 12), 42, 34)
        # 篆书方印纹（非对称对称结合的印章笔画）
        gx, gy = (x - 4) // 6, (y - 4) // 6
        in_border = (edge in (6, 7))
        stroke = (
            in_border
            or (gx in (2, 4, 6) and 1 <= gy <= 7 and (gy != 4 or gx == 4))
            or (gy in (2, 5, 7) and 1 <= gx <= 7 and (gx != 3 or gy == 2))
        )
        if stroke and edge >= 6:
            return clamp_rgb(246, 224, 186)
        return clamp_rgb(196 + int((n - 0.5) * 14), 48 + int((n - 0.5) * 10), 38 + int((n - 0.5) * 8))

    # (3,0) book_shelf: 装饰古籍书脊
    def t_book_shelf(x, y):
        # 上下木隔板
        if y < 6 or y >= 58 or 29 <= y <= 34:
            return t_wood_dark(x, y)
        spine_idx = x // 8
        lx = x % 8
        if lx == 0:
            return clamp_rgb(26, 20, 18)
        palette = [
            (46, 74, 128),   # 靛蓝
            (132, 64, 52),   # 绛红
            (62, 108, 96),   # 青绿
            (116, 88, 56),   # 棕褐
            (54, 62, 104),   # 藏青
            (142, 114, 72),  # 杏黄
            (78, 96, 82),    # 灰绿
            (92, 54, 74),    # 藕荷
        ]
        pr, pg, pb = palette[(spine_idx + (y // 32) * 3) % len(palette)]
        # 书脊白色签条
        if 10 <= (y % 32) <= 20 and 2 <= lx <= 5:
            return clamp_rgb(228, 218, 194)
        # 书脊装订金线
        if (y % 32) in (7, 25):
            return clamp_rgb(196, 162, 86)
        n = hash2(x, y, 127)
        return clamp_rgb(pr + int((n - 0.5) * 14), pg + int((n - 0.5) * 12), pb + int((n - 0.5) * 12))

    # (3,1) book_pages: 古籍书页切口
    def t_book_pages(x, y):
        line = (y % 3 == 0)
        n = hash2(x, y, 131)
        base = 218 - (18 if line else 0) + int((n - 0.5) * 10)
        return clamp_rgb(base + 8, base, base - 22)

    # (3,2) tray_indigo: 供盘托面
    def t_tray_indigo(x, y):
        edge = min(x, 63 - x, y, 63 - y)
        if edge < 4:
            return t_verdigris(x, y)
        if edge in (4, 5, 9):
            return clamp_rgb(212, 174, 84)
        cx, cy = abs(x - 31.5), abs(y - 31.5)
        if abs(cx + cy - 16) < 1.6:
            return clamp_rgb(92, 176, 224)
        return t_indigo_cloth(x, y)

    # (3,3) core_mat: 核心案心封布
    def t_core_mat(x, y):
        edge = min(x, 63 - x, y, 63 - y)
        if edge < 4:
            return clamp_rgb(212, 172, 82)
        cx, cy = abs(x - 31.5), abs(y - 31.5)
        # 中央朱砂方印框提示核心额外槽区域
        if 10 <= max(cx, cy) <= 13:
            return clamp_rgb(198, 54, 42)
        if abs(cx + cy - 24) < 1.5:
            return clamp_rgb(104, 192, 240)
        return t_indigo_cloth(x, y)

    generators = [
        [t_stone_base, t_stone_slate, t_wood_dark, t_wood_oak],
        [t_wood_trim, t_bronze, t_verdigris, t_gold_trim],
        [t_indigo_cloth, t_lapis_rune, t_paper_scroll, t_vermilion_seal],
        [t_book_shelf, t_book_pages, t_tray_indigo, t_core_mat],
    ]
    for r in range(4):
        for c in range(4):
            _fill_tile(arr, r, c, generators[r][c])

    return Image.fromarray(arr, mode="RGBA")


# ---------------------------------------------------------------------------
# 2. 复用构件辅助函数（书几、卷轴、符幡、悬纸、飞檐屋面、预览假供物）
# ---------------------------------------------------------------------------

def add_preview_enchanted_book(m, slot_idx, pos):
    """在 slot_<id> 组内创建一本微斜打开的附魔书假供物 (preview_item_*)，不算真实槽位。"""
    x, y, z = pos
    # 下封面
    m.cube(
        f"preview_item_book_base_{slot_idx}",
        (x, y + 1.0, z),
        (7.5, 1.0, 9.5),
        "indigo_cloth",
        "indigo_cloth",
        "gold_trim",
        rotation=(0, 12 if slot_idx % 2 == 0 else -12, 0),
    )
    # 书页
    m.cube(
        f"preview_item_book_pages_{slot_idx}",
        (x, y + 2.4, z),
        (6.6, 2.0, 8.6),
        "book_pages",
        "paper_scroll",
        "book_pages",
        rotation=(0, 12 if slot_idx % 2 == 0 else -12, 0),
    )
    # 鎏金书扣
    m.cube(
        f"preview_item_book_clasp_{slot_idx}",
        (x, y + 3.6, z),
        (2.4, 0.7, 3.2),
        "lapis_rune",
        "vermilion_seal",
        "gold_trim",
        rotation=(0, 12 if slot_idx % 2 == 0 else -12, 0),
    )


def add_slot_pedestal(m, slot_idx, x, base_y, z, tier=1, yaw_deg=0.0):
    """
    构建单个实体供盘（书几/司书台/执卷小亭台）并创建对应 slot_<id> locator 组。
    返回供物放置点 (x, top_y, z)。
    """
    if tier == 1:
        # T1: 雕花古木矮书几
        h = 11.0
        m.cube(f"desk_{slot_idx}_plinth", (x, base_y + 1.5, z), (16, 3, 16), "stone_slate", "stone_base", rotation=(0, yaw_deg, 0))
        m.cube(f"desk_{slot_idx}_body", (x, base_y + 5.5, z), (12.5, 6.0, 12.5), "wood_dark", "wood_oak", rotation=(0, yaw_deg, 0))
        # 四角铜绿包脚
        for sx in (-6.0, 6.0):
            for sz in (-6.0, 6.0):
                m.cube(f"desk_{slot_idx}_leg_{sx}_{sz}", (x + sx, base_y + 5.0, z + sz), (2.2, 8.0, 2.2), "wood_trim", "verdigris")
        # 案面与靛青托盘
        m.cube(f"desk_{slot_idx}_top", (x, base_y + 9.5, z), (16.5, 2.0, 16.5), "wood_trim", "tray_indigo", "wood_dark", rotation=(0, yaw_deg, 0))
        m.cube(f"desk_{slot_idx}_rim_f", (x, base_y + 10.8, z), (13.0, 0.7, 13.0), "gold_trim", "tray_indigo", rotation=(0, yaw_deg, 0))
        slot_pos = (x, base_y + h, z)

    elif tier == 2:
        # T2: 司书案台（带台下卷轴匣与铜绿翘角）
        h = 15.0
        m.profile_mesh(
            f"desk_{slot_idx}_base",
            (x, base_y, z),
            sides=8,
            rings=[(0.0, 11.5), (3.5, 10.2), (4.5, 9.2)],
            materials=["stone_base", "stone_slate"],
            caps=("stone_base", "stone_slate"),
        )
        m.cube(f"desk_{slot_idx}_cabinet", (x, base_y + 8.5, z), (14.0, 8.0, 14.0), "wood_trim", "wood_oak", "wood_dark")
        # 台侧装饰卷轴束
        m.cube(f"desk_{slot_idx}_scrolls", (x, base_y + 7.5, z), (15.2, 4.2, 10.0), "book_shelf", "wood_dark")
        # 案面
        m.cube(f"desk_{slot_idx}_top", (x, base_y + 13.5, z), (18.5, 2.4, 18.5), "wood_trim", "tray_indigo", "wood_dark")
        # 四角铜绿饰耳
        for sx in (-8.8, 8.8):
            for sz in (-8.8, 8.8):
                m.cube(f"desk_{slot_idx}_ear_{sx}_{sz}", (x + sx, base_y + 14.6, z + sz), (2.4, 1.8, 2.4), "verdigris", "gold_trim")
        slot_pos = (x, base_y + h, z)

    else:
        # T3: 四方执卷亭台（高台+立柱+铜绿小华盖，朝向中心与外侧均留足操作净空）
        h = 16.0
        m.profile_mesh(
            f"desk_{slot_idx}_base",
            (x, base_y, z),
            sides=8,
            rings=[(0.0, 13.5), (3.5, 12.2), (5.5, 10.8)],
            materials=["stone_base", "stone_slate"],
            caps=("stone_base", "stone_slate"),
        )
        m.cube(f"desk_{slot_idx}_cabinet", (x, base_y + 9.5, z), (15.5, 8.5, 15.5), "wood_trim", "wood_oak", "wood_dark")
        m.cube(f"desk_{slot_idx}_lapis_band", (x, base_y + 9.5, z), (16.1, 2.2, 16.1), "lapis_rune", "lapis_rune")
        m.cube(f"desk_{slot_idx}_top", (x, base_y + 14.8, z), (19.5, 2.4, 19.5), "wood_trim", "tray_indigo", "wood_dark")
        # 两根外侧角柱撑起小华盖（放在远离中心的两个外角，保持内侧与正面完全敞开方便拿取）
        sx_out = 1 if x >= 0 else -1
        sz_out = 1 if z >= 0 else -1
        post_offsets = [
            (sx_out * 9.0, sz_out * 9.0),
            (sx_out * 9.0, -sz_out * 7.5),
            (-sx_out * 7.5, sz_out * 9.0),
        ]
        for idx_p, (px, pz) in enumerate(post_offsets):
            m.cube(f"desk_{slot_idx}_post_{idx_p}", (x + px, base_y + 28.0, z + pz), (2.6, 36.0, 2.6), "wood_dark", "gold_trim")
            m.cube(f"desk_{slot_idx}_post_cap_{idx_p}", (x + px, base_y + 46.5, z + pz), (3.8, 2.0, 3.8), "verdigris", "gold_trim")
        # 执卷小亭铜绿攒尖华盖（高在 Y+47 处，距盘面 31 单位 ≈ 2 格净空，绝不挡供物与视线）
        m.profile_mesh(
            f"desk_{slot_idx}_canopy",
            (x + sx_out * 1.0, base_y + 46.5, z + sz_out * 1.0),
            sides=4,
            rings=[(0.0, 14.5), (3.2, 11.2), (8.2, 5.2), (11.5, 1.4)],
            materials=["verdigris", "verdigris", "bronze"],
            caps=("wood_dark", "gold_trim"),
            phase_deg=45.0,
        )
        m.cube(f"desk_{slot_idx}_finial", (x + sx_out * 1.0, base_y + 59.5, z + sz_out * 1.0), (2.6, 3.4, 2.6), "gold_trim", "gold_trim")
        slot_pos = (x, base_y + h, z)

    # 注册独立 slot_<id> locator 组（仅含预览假供物，便于空满对比）
    m.push_group(f"slot_{slot_idx}", origin=slot_pos)
    add_preview_enchanted_book(m, slot_idx, slot_pos)
    m.pop_group()
    return slot_pos


def add_hanging_banner(m, name, anchor, width, length, cloth_mat="indigo_cloth", accent_mat="gold_trim"):
    """创建一个以顶部 anchor 为枢轴的垂挂符幡组，供 idle 轻摆。"""
    ax, ay, az = anchor
    m.push_group(name, origin=anchor)
    m.cube(f"{name}_rod", (ax, ay - 0.8, az), (width + 2.2, 1.4, 1.4), "bronze", "gold_trim")
    m.cube(f"{name}_cloth", (ax, ay - 1.5 - length * 0.5, az), (width, length, 0.9), cloth_mat, cloth_mat)
    m.cube(f"{name}_seal", (ax, ay - 1.5 - length * 0.35, az), (width * 0.65, width * 0.65, 1.2), "vermilion_seal", "vermilion_seal")
    m.cube(f"{name}_weight", (ax, ay - 1.5 - length - 1.0, az), (width + 1.0, 1.8, 1.5), accent_mat, accent_mat)
    m.pop_group()


def add_floating_slip(m, name, pos, yaw_deg=0.0, tilt_deg=14.0, scale=1.0):
    """创建一枚悬停的宣纸札记/封印符签（用于缓慢呼吸起伏，非圆周旋转）。"""
    x, y, z = pos
    m.push_group(name, origin=pos)
    m.cube(
        f"{name}_paper",
        (x, y, z),
        (5.2 * scale, 7.6 * scale, 0.6),
        "paper_scroll",
        "paper_scroll",
        rotation=(tilt_deg, yaw_deg, 4.0),
    )
    m.cube(
        f"{name}_stamp",
        (x, y - 1.2 * scale, z),
        (2.0 * scale, 2.0 * scale, 0.85),
        "vermilion_seal",
        "vermilion_seal",
        rotation=(tilt_deg, yaw_deg, 4.0),
    )
    m.pop_group()


def add_lantern_pillar(m, name, x, base_y, z, height=24.0):
    """青铜/石材启智灯柱。"""
    m.profile_mesh(
        f"{name}_base",
        (x, base_y, z),
        sides=6,
        rings=[(0.0, 4.6), (3.0, 3.6)],
        materials=["stone_slate"],
        caps=("stone_base", "stone_slate"),
    )
    shaft_h = max(8.0, height - 11.0)
    m.cube(f"{name}_shaft", (x, base_y + 3.0 + shaft_h * 0.5, z), (3.4, shaft_h, 3.4), "wood_dark", "bronze")
    ly = base_y + 3.0 + shaft_h
    m.cube(f"{name}_cage", (x, ly + 3.0, z), (5.8, 5.4, 5.8), "lapis_rune", "lapis_rune")
    for sx in (-2.7, 2.7):
        for sz in (-2.7, 2.7):
            m.cube(f"{name}_bar_{sx}_{sz}", (x + sx, ly + 3.0, z + sz), (0.9, 6.0, 0.9), "bronze", "gold_trim")
    m.profile_mesh(
        f"{name}_roof",
        (x, ly + 5.8, z),
        sides=4,
        rings=[(0.0, 5.6), (2.8, 2.2), (4.2, 0.8)],
        materials=["verdigris", "gold_trim"],
        caps=("wood_dark", "gold_trim"),
        phase_deg=45.0,
    )


def make_breath_track(ns, tag, duration, amp_y=1.8, phase=0.0, tilt_amp=2.5):
    """生成无缝呼吸起伏轨迹（无自转环）。"""
    steps = 8
    frames = []
    for i in range(steps + 1):
        t = round(duration * i / steps, 3)
        ang = 2.0 * math.pi * (i / steps) + phase
        dy = round(math.sin(ang) * amp_y, 3)
        rx = round(math.cos(ang) * tilt_amp, 3)
        frames.append(kf(ns, "position", t, 0.0, dy, 0.0, f"{tag}/p{i}", interp="catmullrom"))
        if tilt_amp > 0:
            frames.append(kf(ns, "rotation", t, rx, 0.0, 0.0, f"{tag}/r{i}", interp="catmullrom"))
    return frames


def make_slot_zero_tracks(ns, count, duration):
    tracks = {}
    for i in range(count):
        tracks[f"slot_{i}"] = [
            kf(ns, "position", 0.0, 0.0, 0.0, 0.0, f"slot_{i}/p0"),
            kf(ns, "position", duration, 0.0, 0.0, 0.0, f"slot_{i}/p1"),
        ]
    return tracks


# ---------------------------------------------------------------------------
# 3. T1: 思兼议事书案 (约 6.5 x 6.5 格, 高 ~3.8 格)
# ---------------------------------------------------------------------------
def build_t1(uv):
    ns = f"{NS_BASE}/t1"
    m = ModelBuilder("shiken_circle_t1", ns, uv)

    m.push_group("static_body", origin=(0, 0, 0))
    # 八角收坡青石矮基座 (半径 50 模型单位 ≈ 6.25 格直径)
    m.profile_mesh(
        "base_octagon",
        (0, 0, 0),
        sides=8,
        rings=[(0.0, 50.0), (3.2, 48.0), (5.5, 44.5)],
        materials=["stone_base", "stone_slate"],
        caps=("stone_base", "wood_dark"),
    )
    # 案堂中央镶木地坪与青金石连线
    m.cube("floor_inlay_x", (0, 5.8, 0), (62.0, 0.7, 3.0), "verdigris", "lapis_rune")
    m.cube("floor_inlay_z", (0, 5.8, 0), (3.0, 0.7, 52.0), "verdigris", "lapis_rune")
    # 正面 (+Z) 石阶坡道
    m.sloped_ramp_mesh("ramp_front", (0, 0, 49.5), width=22.0, length=11.0, h_low=0.6, h_high=5.5, direction="+Z", top_mat="stone_base", side_mat="stone_slate")

    # 中央核心议事书案 (Y=5.5 起，案面在 Y=17.5，留出核心额外槽净空)
    m.profile_mesh(
        "core_plinth",
        (0, 5.5, 0),
        sides=8,
        rings=[(0.0, 15.5), (2.5, 13.5), (8.5, 11.5), (10.5, 14.5)],
        materials=["stone_slate", "wood_dark", "wood_trim"],
        caps=("stone_slate", "wood_oak"),
    )
    m.cube("core_tabletop", (0, 16.8, 0), (24.0, 1.8, 19.0), "wood_trim", "core_mat", "wood_dark")
    # 案面展开卷轴的两端轴杆
    m.cube("core_scroll_rod_l", (-9.5, 18.2, 0), (1.6, 1.6, 14.5), "bronze", "gold_trim")
    m.cube("core_scroll_rod_r", (9.5, 18.2, 0), (1.6, 1.6, 14.5), "bronze", "gold_trim")
    # 案前青铜镇纸与朱砂印泥小盒
    m.cube("core_inkbox", (6.5, 18.4, 6.5), (3.2, 1.5, 3.2), "bronze", "vermilion_seal")

    # 案后三折智神木屏风 (位于 Z=-17 处，不遮挡核心槽)
    m.cube("screen_center_frame", (0, 31.0, -19.5), (26.0, 34.0, 2.6), "wood_trim", "wood_dark")
    m.cube("screen_center_panel", (0, 31.5, -19.0), (21.0, 28.0, 2.0), "indigo_cloth", "indigo_cloth")
    m.cube("screen_center_seal", (0, 35.0, -18.2), (10.0, 10.0, 1.4), "vermilion_seal", "vermilion_seal")
    m.cube("screen_center_lapis", (0, 22.5, -18.3), (14.0, 4.5, 1.3), "lapis_rune", "lapis_rune")
    # 屏风顶部铜绿小檐
    m.cube("screen_eave_mid", (0, 49.2, -19.5), (31.0, 2.4, 7.2), "verdigris", "verdigris", "wood_dark", rotation=(10, 0, 0))
    m.cube("screen_ridge", (0, 51.0, -19.5), (32.5, 1.8, 2.2), "gold_trim", "gold_trim")
    # 左右微折翼屏
    for side, sgn in (("l", -1), ("r", 1)):
        px = sgn * 20.5
        pz = -15.2
        ry = -sgn * 24.0
        m.cube(f"screen_wing_{side}", (px, 28.5, pz), (16.5, 29.0, 2.4), "wood_trim", "wood_dark", rotation=(0, ry, 0))
        m.cube(f"screen_wing_cloth_{side}", (px, 29.0, pz + 0.3), (12.5, 23.0, 2.0), "book_shelf", "wood_dark", rotation=(0, ry, 0))
        m.cube(f"screen_wing_cap_{side}", (px, 44.0, pz), (18.5, 2.0, 5.2), "verdigris", "verdigris", rotation=(8, ry, 0))
        # 屏风外侧青铜挂杆（挂动态宣纸封条）
        m.cube(f"banner_arm_{side}", (sgn * 29.5, 42.0, -11.5), (6.0, 1.5, 1.5), "bronze", "gold_trim")

    # 基座前侧两座矮启智石灯
    add_lantern_pillar(m, "lantern_fl", -36.0, 5.5, 34.0, height=20.0)
    add_lantern_pillar(m, "lantern_fr", 36.0, 5.5, 34.0, height=20.0)
    m.pop_group()

    # 四个供位（书几），按顺时针稳定编号 slot_0..slot_3
    slot_coords_xz = [(-29.0, -24.0), (29.0, -24.0), (29.0, 22.0), (-29.0, 22.0)]
    slots = []
    for idx, (sx, sz) in enumerate(slot_coords_xz):
        slots.append(add_slot_pedestal(m, idx, sx, 5.5, sz, tier=1))

    # 动态装饰：两幅宣纸垂挂封条 + 两枚悬浮批注札记
    add_hanging_banner(m, "scroll_banner_l", (-31.5, 41.5, -11.5), width=4.6, length=18.0, cloth_mat="paper_scroll")
    add_hanging_banner(m, "scroll_banner_r", (31.5, 41.5, -11.5), width=4.6, length=18.0, cloth_mat="paper_scroll")
    add_floating_slip(m, "slip_l", (-16.5, 29.5, 4.0), yaw_deg=22.0, tilt_deg=12.0, scale=0.9)
    add_floating_slip(m, "slip_r", (16.5, 31.0, 4.0), yaw_deg=-22.0, tilt_deg=12.0, scale=0.9)

    duration = 8.0
    tracks = make_slot_zero_tracks(ns, len(slots), duration)
    tracks["scroll_banner_l"] = make_sway_track(ns, "banner_l", duration, amp_x=4.0, amp_z=2.0, phase_flip=False)
    tracks["scroll_banner_r"] = make_sway_track(ns, "banner_r", duration, amp_x=4.0, amp_z=2.0, phase_flip=True)
    tracks["slip_l"] = make_breath_track(ns, "slip_l", duration, amp_y=1.6, phase=0.0, tilt_amp=3.0)
    tracks["slip_r"] = make_breath_track(ns, "slip_r", duration, amp_y=1.6, phase=math.pi, tilt_amp=3.0)

    clips = [{"name": "idle", "length": duration, "tracks": tracks}]
    return m, slots, clips


# ---------------------------------------------------------------------------
# 4. T2: 思兼藏卷封殿 (约 10.0 x 10.0 格, 高 ~6.4 格)
# ---------------------------------------------------------------------------
def build_t2(uv):
    ns = f"{NS_BASE}/t2"
    m = ModelBuilder("shiken_circle_t2", ns, uv)

    m.push_group("static_body", origin=(0, 0, 0))
    # 双层八角青石台基 (半径 78 ≈ 9.75 格，加阶梯约 10.5 格)
    m.profile_mesh(
        "base_tier_1",
        (0, 0, 0),
        sides=8,
        rings=[(0.0, 78.0), (4.5, 75.5), (6.0, 70.0)],
        materials=["stone_base", "stone_slate"],
        caps=("stone_base", "stone_base"),
    )
    m.profile_mesh(
        "base_tier_2",
        (0, 6.0, 0),
        sides=8,
        rings=[(0.0, 66.0), (4.5, 63.5), (6.0, 61.0)],
        materials=["stone_slate", "wood_dark"],
        caps=("stone_slate", "wood_dark"),
    )
    # 三向宽石阶坡道 (+Z, +X, -X)
    m.sloped_ramp_mesh("ramp_z", (0, 0, 74.0), width=26.0, length=18.0, h_low=0.8, h_high=12.0, direction="+Z", top_mat="stone_base", side_mat="stone_slate")
    m.sloped_ramp_mesh("ramp_xp", (74.0, 0, 0), width=20.0, length=18.0, h_low=0.8, h_high=12.0, direction="+X", top_mat="stone_base", side_mat="stone_slate")
    m.sloped_ramp_mesh("ramp_xn", (-74.0, 0, 0), width=20.0, length=18.0, h_low=0.8, h_high=12.0, direction="-X", top_mat="stone_base", side_mat="stone_slate")

    # 地面铜绿与青金石连线（四向导引至核心）
    m.cube("line_diag_1", (0, 12.3, 0), (96.0, 0.7, 3.2), "verdigris", "lapis_rune", rotation=(0, 45, 0))
    m.cube("line_diag_2", (0, 12.3, 0), (96.0, 0.7, 3.2), "verdigris", "lapis_rune", rotation=(0, -45, 0))

    # 中央核心「思兼封案」(坛面 Y=12.0，案面 Y=27.0)
    m.profile_mesh(
        "core_pedestal",
        (0, 12.0, 0),
        sides=8,
        rings=[(0.0, 21.0), (3.5, 19.0), (10.0, 15.5), (13.0, 18.5)],
        materials=["stone_slate", "wood_dark", "lapis_rune"],
        caps=("stone_slate", "wood_oak"),
    )
    m.cube("core_table", (0, 26.2, 0), (28.0, 2.2, 22.0), "wood_trim", "core_mat", "wood_dark")
    m.cube("core_scroll_l", (-11.2, 27.9, 0), (1.8, 1.8, 16.5), "bronze", "gold_trim")
    m.cube("core_scroll_r", (11.2, 27.9, 0), (1.8, 1.8, 16.5), "bronze", "gold_trim")
    m.cube("core_seal_box", (8.0, 28.1, 7.2), (3.8, 1.8, 3.8), "bronze", "vermilion_seal")

    # 后方三开间「藏卷木阁屏廊」(Z = -34 ~ -54，半围合建筑感，完全不采用书轮)
    # 主立柱 4 根
    pillar_xs = [-42.0, -18.0, 18.0, 42.0]
    for i, px in enumerate(pillar_xs):
        pz = -44.0 if abs(px) < 30 else -38.0
        m.profile_mesh(
            f"hall_pbase_{i}",
            (px, 12.0, pz),
            sides=8,
            rings=[(0.0, 5.2), (3.5, 4.0)],
            materials=["stone_slate"],
            caps=("stone_base", "stone_slate"),
        )
        m.cube(f"hall_pillar_{i}", (px, 43.0, pz), (5.2, 58.0, 5.2), "wood_dark", "wood_dark")
        m.cube(f"hall_cap_{i}", (px, 72.5, pz), (7.6, 3.2, 7.6), "wood_trim", "gold_trim")

    # 横梁与斗拱层
    m.cube("hall_beam_mid", (0, 71.0, -44.0), (42.0, 4.2, 5.2), "wood_trim", "wood_dark")
    m.cube("hall_beam_l", (-30.0, 69.0, -41.0), (26.0, 3.8, 4.8), "wood_trim", "wood_dark", rotation=(0, -14, 0))
    m.cube("hall_beam_r", (30.0, 69.0, -41.0), (26.0, 3.8, 4.8), "wood_trim", "wood_dark", rotation=(0, 14, 0))

    # 居中高大「封书碑屏」(置于 Z=-43，屏顶挂宝盖，前悬动态方印挂牌)
    m.cube("stele_base", (0, 17.0, -43.0), (28.0, 10.0, 8.0), "stone_slate", "wood_dark")
    m.cube("stele_body", (0, 44.0, -43.5), (24.0, 46.0, 4.2), "wood_trim", "stone_slate")
    m.cube("stele_inlay", (0, 44.5, -42.6), (18.5, 38.0, 3.2), "indigo_cloth", "indigo_cloth")
    m.cube("stele_lapis_top", (0, 59.0, -41.8), (15.0, 5.5, 1.8), "lapis_rune", "lapis_rune")
    m.cube("stele_lapis_bot", (0, 29.0, -41.8), (15.0, 5.5, 1.8), "lapis_rune", "lapis_rune")
    # 悬印挑梁
    m.cube("seal_bracket", (0, 63.5, -36.5), (4.0, 3.2, 12.0), "bronze", "gold_trim")

    # 左右侧高处装饰藏卷书阁（置于两侧开间高处，视觉清楚区分于四座可交互供盘）
    for side, sgn in (("l", -1), ("r", 1)):
        bx = sgn * 30.0
        bz = -41.0
        ry = -sgn * 14.0
        m.cube(f"shelf_cab_{side}", (bx, 42.0, bz), (20.0, 42.0, 5.0), "wood_trim", "wood_dark", rotation=(0, ry, 0))
        m.cube(f"shelf_books_{side}", (bx, 43.0, bz + 0.6), (16.5, 34.0, 4.5), "book_shelf", "wood_dark", rotation=(0, ry, 0))

    # 藏卷屏廊铜绿起翘歇山屋顶（用旋转斜坡面构建连续屋檐，非方块堆叠）
    m.cube("roof_mid_f", (0, 81.5, -34.5), (54.0, 2.8, 22.0), "verdigris", "verdigris", "wood_dark", rotation=(24, 0, 0))
    m.cube("roof_mid_b", (0, 81.5, -53.5), (54.0, 2.8, 22.0), "verdigris", "verdigris", "wood_dark", rotation=(-24, 0, 0))
    m.cube("roof_mid_ridge", (0, 87.8, -44.0), (56.0, 4.2, 4.2), "bronze", "gold_trim")
    # 屋脊两端翘吻
    for sgn in (-1, 1):
        m.cube(f"roof_horn_{sgn}", (sgn * 28.5, 90.8, -44.0), (3.8, 6.2, 3.8), "gold_trim", "gold_trim", rotation=(0, 0, -sgn * 18))
    # 屋顶中央鎏金智神宝顶
    m.profile_mesh(
        "roof_finial",
        (0, 89.8, -44.0),
        sides=8,
        rings=[(0.0, 4.8), (3.5, 2.8), (7.5, 4.2), (11.8, 0.8)],
        materials=["bronze", "lapis_rune", "gold_trim"],
        caps=("bronze", "gold_trim"),
    )
    # 左右翼檐（微向下收坡起翘）
    for side, sgn in (("l", -1), ("r", 1)):
        m.cube(f"roof_wing_f_{side}", (sgn * 38.0, 75.0, -32.5), (28.0, 2.4, 18.0), "verdigris", "verdigris", "wood_dark", rotation=(22, -sgn * 14, sgn * 8))
        m.cube(f"roof_wing_b_{side}", (sgn * 38.0, 75.0, -49.5), (28.0, 2.4, 18.0), "verdigris", "verdigris", "wood_dark", rotation=(-22, -sgn * 14, sgn * 8))

    # 前侧两座镇卷灯柱
    add_lantern_pillar(m, "lantern_fl", -52.0, 12.0, 44.0, height=28.0)
    add_lantern_pillar(m, "lantern_fr", 52.0, 12.0, 44.0, height=28.0)
    m.pop_group()

    # 四个供位（司书案台），分布于核心四周舒适可达的扇区
    slot_coords_xz = [(-40.0, -18.0), (40.0, -18.0), (38.0, 32.0), (-38.0, 32.0)]
    slots = []
    for idx, (sx, sz) in enumerate(slot_coords_xz):
        slots.append(add_slot_pedestal(m, idx, sx, 12.0, sz, tier=2))

    # 动态装饰：
    # 1. 碑屏前悬垂的方形「朱砂神印挂牌」（轻柔垂摆）
    m.push_group("hanging_seal_tablet", origin=(0, 62.0, -32.0))
    m.cube("tablet_cord_l", (-4.5, 56.5, -32.0), (1.0, 11.0, 1.0), "gold_trim", "gold_trim")
    m.cube("tablet_cord_r", (4.5, 56.5, -32.0), (1.0, 11.0, 1.0), "gold_trim", "gold_trim")
    m.cube("tablet_frame", (0, 45.0, -32.0), (15.5, 15.5, 3.0), "bronze", "gold_trim")
    m.cube("tablet_face", (0, 45.0, -31.2), (12.0, 12.0, 2.6), "vermilion_seal", "vermilion_seal")
    m.pop_group()

    # 2. 檐下四条靛青符幡
    add_hanging_banner(m, "eave_banner_1", (-48.0, 71.0, -25.0), width=5.4, length=24.0, cloth_mat="indigo_cloth")
    add_hanging_banner(m, "eave_banner_2", (-24.0, 74.0, -26.0), width=5.4, length=22.0, cloth_mat="paper_scroll")
    add_hanging_banner(m, "eave_banner_3", (24.0, 74.0, -26.0), width=5.4, length=22.0, cloth_mat="paper_scroll")
    add_hanging_banner(m, "eave_banner_4", (48.0, 71.0, -25.0), width=5.4, length=24.0, cloth_mat="indigo_cloth")

    # 3. 案侧四枚悬浮宣纸札记
    add_floating_slip(m, "slip_1", (-21.0, 38.0, 10.0), yaw_deg=26.0, tilt_deg=10.0, scale=1.05)
    add_floating_slip(m, "slip_2", (21.0, 39.5, 10.0), yaw_deg=-26.0, tilt_deg=10.0, scale=1.05)
    add_floating_slip(m, "slip_3", (-22.0, 43.0, -14.0), yaw_deg=-18.0, tilt_deg=12.0, scale=0.95)
    add_floating_slip(m, "slip_4", (22.0, 41.5, -14.0), yaw_deg=18.0, tilt_deg=12.0, scale=0.95)

    duration = 8.0
    tracks = make_slot_zero_tracks(ns, len(slots), duration)
    tracks["hanging_seal_tablet"] = make_sway_track(ns, "seal_tab", duration, amp_x=2.6, amp_z=1.2, phase_flip=False)
    tracks["eave_banner_1"] = make_sway_track(ns, "eb1", duration, amp_x=4.2, amp_z=2.0, phase_flip=False)
    tracks["eave_banner_2"] = make_sway_track(ns, "eb2", duration, amp_x=3.5, amp_z=1.8, phase_flip=True)
    tracks["eave_banner_3"] = make_sway_track(ns, "eb3", duration, amp_x=3.5, amp_z=1.8, phase_flip=False)
    tracks["eave_banner_4"] = make_sway_track(ns, "eb4", duration, amp_x=4.2, amp_z=2.0, phase_flip=True)
    for idx_s, ph in enumerate((0.0, 1.6, 3.1, 4.7), start=1):
        tracks[f"slip_{idx_s}"] = make_breath_track(ns, f"t2_slip_{idx_s}", duration, amp_y=1.9, phase=ph, tilt_amp=2.8)

    clips = [{"name": "idle", "length": duration, "tracks": tracks}]
    return m, slots, clips


# ---------------------------------------------------------------------------
# 5. T3: 思兼智神封印殿 (约 13.5 x 13.5 格, 高 ~9.5 格)
# ---------------------------------------------------------------------------
def build_t3(uv):
    ns = f"{NS_BASE}/t3"
    m = ModelBuilder("shiken_circle_t3", ns, uv)

    m.push_group("static_body", origin=(0, 0, 0))
    # 三级八角收坡青石大坛 (半径 106 ≈ 13.25 格，加四向阶梯约 14.5 格)
    m.profile_mesh(
        "altar_step_1",
        (0, 0, 0),
        sides=8,
        rings=[(0.0, 106.0), (4.5, 103.5), (6.0, 96.0)],
        materials=["stone_base", "stone_slate"],
        caps=("stone_base", "stone_base"),
    )
    m.profile_mesh(
        "altar_step_2",
        (0, 6.0, 0),
        sides=8,
        rings=[(0.0, 94.0), (4.5, 91.5), (6.0, 85.0)],
        materials=["stone_slate", "stone_base"],
        caps=("stone_slate", "stone_slate"),
    )
    m.profile_mesh(
        "altar_step_3",
        (0, 12.0, 0),
        sides=8,
        rings=[(0.0, 83.0), (4.5, 81.0), (6.0, 79.0)],
        materials=["stone_slate", "wood_dark"],
        caps=("stone_slate", "wood_dark"),
    )
    # 四向宽石阶坡道 (+Z, -Z, +X, -X)
    m.sloped_ramp_mesh("ramp_zp", (0, 0, 100.0), width=30.0, length=24.0, h_low=1.0, h_high=18.0, direction="+Z", top_mat="stone_base", side_mat="stone_slate")
    m.sloped_ramp_mesh("ramp_zn", (0, 0, -100.0), width=26.0, length=24.0, h_low=1.0, h_high=18.0, direction="-Z", top_mat="stone_base", side_mat="stone_slate")
    m.sloped_ramp_mesh("ramp_xp", (100.0, 0, 0), width=26.0, length=24.0, h_low=1.0, h_high=18.0, direction="+X", top_mat="stone_base", side_mat="stone_slate")
    m.sloped_ramp_mesh("ramp_xn", (-100.0, 0, 0), width=26.0, length=24.0, h_low=1.0, h_high=18.0, direction="-X", top_mat="stone_base", side_mat="stone_slate")

    # 坛面青金石篆脉与中心八角铜绿框
    m.profile_mesh(
        "floor_seal_ring",
        (0, 18.0, 0),
        sides=8,
        rings=[(0.0, 38.0), (0.8, 38.0), (0.8, 34.0), (0.0, 34.0)],
        materials=["verdigris", "lapis_rune", "verdigris", "wood_dark"],
    )
    for ang in (45, -45):
        m.cube(f"floor_ray_{ang}", (0, 18.3, 0), (144.0, 0.7, 3.6), "verdigris", "lapis_rune", rotation=(0, ang, 0))

    # 坛缘八角斜边低矮望柱与铜绿栏杆（四向阶梯口完全敞开，严丝合缝贴合八角坛面）
    for idx_b, (bx, bz, ry) in enumerate([
        (-57.0, 57.0, 45), (57.0, 57.0, -45), (57.0, -57.0, 45), (-57.0, -57.0, -45)
    ]):
        m.cube(f"balustrade_rail_{idx_b}", (bx, 24.5, bz), (26.0, 2.2, 2.6), "verdigris", "gold_trim", rotation=(0, ry, 0))
        m.cube(f"balustrade_base_{idx_b}", (bx, 20.0, bz), (26.0, 4.0, 3.2), "stone_slate", "stone_base", rotation=(0, ry, 0))

    # 中央核心「大议事封台」(坛面 Y=18.0，案面 Y=35.0)
    m.profile_mesh(
        "core_grand_base",
        (0, 18.0, 0),
        sides=8,
        rings=[(0.0, 24.0), (4.0, 21.5), (11.5, 17.5), (15.0, 21.0)],
        materials=["stone_slate", "wood_dark", "lapis_rune"],
        caps=("stone_slate", "wood_oak"),
    )
    m.cube("core_grand_top", (0, 34.2, 0), (32.0, 2.4, 26.0), "wood_trim", "core_mat", "wood_dark")
    m.cube("core_scroll_l", (-12.8, 36.1, 0), (2.0, 2.0, 19.0), "bronze", "gold_trim")
    m.cube("core_scroll_r", (12.8, 36.1, 0), (2.0, 2.0, 19.0), "bronze", "gold_trim")
    m.cube("core_vermilion_box", (9.5, 36.3, 8.8), (4.2, 2.0, 4.2), "bronze", "vermilion_seal")

    # 巍峨「思兼重檐神阁」半环抱殿架（后方 Z=-58 与左右侧翼，正面完全敞开，突出中央悬印）
    # 六根高大丹木/深木殿柱
    main_pillars = [
        (-56.0, -34.0, 82.0), (-30.0, -56.0, 96.0), (-12.0, -60.0, 96.0),
        (12.0, -60.0, 96.0), (30.0, -56.0, 96.0), (56.0, -34.0, 82.0),
    ]
    for i, (px, pz, ph) in enumerate(main_pillars):
        m.profile_mesh(
            f"temple_pbase_{i}",
            (px, 18.0, pz),
            sides=8,
            rings=[(0.0, 6.2), (4.5, 4.8)],
            materials=["stone_slate"],
            caps=("stone_base", "stone_slate"),
        )
        m.cube(f"temple_pillar_{i}", (px, 18.0 + ph * 0.5, pz), (6.0, ph, 6.0), "wood_dark", "wood_dark")
        m.cube(f"temple_pcollar_{i}", (px, 18.0 + ph - 4.0, pz), (8.2, 3.2, 8.2), "verdigris", "gold_trim")

    # 后殿中央高耸「智神敕封碑壁」(Z=-60)
    m.cube("grand_stele_frame", (0, 64.0, -60.0), (36.0, 78.0, 5.2), "wood_trim", "stone_slate")
    m.cube("grand_stele_cloth", (0, 65.0, -58.8), (28.0, 66.0, 3.8), "indigo_cloth", "indigo_cloth")
    m.cube("grand_stele_seal", (0, 74.0, -57.2), (16.0, 16.0, 2.2), "vermilion_seal", "vermilion_seal")
    m.cube("grand_stele_lapis", (0, 44.0, -57.5), (22.0, 8.0, 2.0), "lapis_rune", "lapis_rune")

    # 两侧「万卷书阁塔架」（纯高处背景装饰，清晰位于后殿翼间）
    for side, sgn in (("l", -1), ("r", 1)):
        sx = sgn * 43.0
        sz = -45.0
        ry = -sgn * 34.0
        m.cube(f"archive_tower_{side}", (sx, 56.0, sz), (24.0, 64.0, 6.5), "wood_trim", "wood_dark", rotation=(0, ry, 0))
        m.cube(f"archive_books_{side}", (sx, 57.0, sz + 1.0), (19.5, 54.0, 5.8), "book_shelf", "wood_dark", rotation=(0, ry, 0))

    # 下层翼檐（覆盖左右万卷阁）
    for side, sgn in (("l", -1), ("r", 1)):
        m.cube(f"lower_eave_f_{side}", (sgn * 47.0, 96.0, -37.0), (38.0, 2.8, 22.0), "verdigris", "verdigris", "wood_dark", rotation=(22, -sgn * 32, sgn * 7))
        m.cube(f"lower_eave_b_{side}", (sgn * 47.0, 96.0, -55.0), (38.0, 2.8, 22.0), "verdigris", "verdigris", "wood_dark", rotation=(-22, -sgn * 32, sgn * 7))

    # 上层重檐歇山大屋顶（高耸庄严，跨居中殿）
    m.cube("upper_beam", (0, 112.0, -58.0), (68.0, 5.2, 6.5), "wood_trim", "gold_trim")
    m.cube("upper_roof_f", (0, 125.0, -44.0), (76.0, 3.2, 32.0), "verdigris", "verdigris", "wood_dark", rotation=(26, 0, 0))
    m.cube("upper_roof_b", (0, 125.0, -72.0), (76.0, 3.2, 32.0), "verdigris", "verdigris", "wood_dark", rotation=(-26, 0, 0))
    m.cube("upper_ridge", (0, 134.0, -58.0), (78.0, 5.0, 5.0), "bronze", "gold_trim")
    # 大脊双翘吻
    for sgn in (-1, 1):
        m.cube(f"upper_horn_{sgn}", (sgn * 39.5, 138.0, -58.0), (4.8, 8.5, 4.8), "gold_trim", "gold_trim", rotation=(0, 0, -sgn * 20))
    # 重檐鎏金宝顶（总高约 152 模型单位 = 9.5 格）
    m.profile_mesh(
        "upper_finial",
        (0, 136.5, -58.0),
        sides=8,
        rings=[(0.0, 6.2), (4.0, 3.6), (9.5, 5.4), (15.5, 0.9)],
        materials=["bronze", "lapis_rune", "gold_trim"],
        caps=("bronze", "gold_trim"),
    )

    # 两道悬印挑拱：从后殿柱顶优雅前伸至核心上方，作为智神方印的视觉建筑呼应（不压住核心）
    for side, sgn in (("l", -1), ("r", 1)):
        m.bezier_tube_mesh(
            f"arch_arm_{side}",
            p_start=(sgn * 14.0, 108.0, -56.0),
            p_mid=(sgn * 12.0, 122.0, -26.0),
            p_end=(sgn * 6.0, 114.0, -6.0),
            radius_start=2.8,
            radius_mid=2.2,
            radius_end=1.6,
            segments=8,
            sides=6,
            mat="bronze",
            accent_mat="gold_trim",
            jitter_amp=0.0,
            cap_ends=True,
        )

    # 前坛启智灯柱与青金石晶簇
    add_lantern_pillar(m, "lantern_fl", -68.0, 18.0, 48.0, height=34.0)
    add_lantern_pillar(m, "lantern_fr", 68.0, 18.0, 48.0, height=34.0)
    m.crystal_mesh("lapis_crystal_l", (-52.0, 26.0, 58.0), radius=4.2, half_h=8.5, mat="lapis_rune", sides=6, rotation=(8, 12, -14))
    m.crystal_mesh("lapis_crystal_r", (52.0, 26.0, 58.0), radius=4.2, half_h=8.5, mat="lapis_rune", sides=6, rotation=(8, -12, 14))
    m.pop_group()

    # 四个供位（四方执卷亭台），置于大坛四角内侧
    slot_coords_xz = [(-56.0, -24.0), (56.0, -24.0), (50.0, 44.0), (-50.0, 44.0)]
    slots = []
    for idx, (sx, sz) in enumerate(slot_coords_xz):
        slots.append(add_slot_pedestal(m, idx, sx, 18.0, sz, tier=3))

    # 核心正上方：立体巨型「思兼智神方印」（Y = 78 ~ 112，距案面 43 单位 ≈ 2.7 格净空，绝无书轮！）
    m.push_group("grand_wisdom_seal", origin=(0, 92.0, 0))
    # 印面（朱砂发光封印底面，朝向核心封案）
    m.cube("seal_face_bottom", (0, 79.0, 0), (22.0, 2.4, 22.0), "vermilion_seal", "vermilion_seal", "vermilion_seal")
    # 印身（厚重青铜+靛青符石腰带）
    m.cube("seal_body_lower", (0, 84.5, 0), (24.5, 8.8, 24.5), "bronze", "gold_trim", "bronze")
    m.cube("seal_body_lapis", (0, 84.5, 0), (25.4, 3.6, 25.4), "lapis_rune", "lapis_rune")
    # 印肩收坡
    m.profile_mesh(
        "seal_shoulder",
        (0, 88.9, 0),
        sides=4,
        rings=[(0.0, 12.2), (4.5, 9.0), (6.5, 6.2)],
        materials=["verdigris", "gold_trim"],
        caps=("bronze", "gold_trim"),
        phase_deg=45.0,
    )
    # 印钮：交叠双拱青铜云桥（用 bezier_tube_mesh 弯出优雅印钮）
    m.bezier_tube_mesh(
        "seal_knob_x",
        p_start=(-7.5, 94.5, 0),
        p_mid=(0, 111.0, 0),
        p_end=(7.5, 94.5, 0),
        radius_start=2.4,
        radius_mid=2.8,
        radius_end=2.4,
        segments=8,
        sides=6,
        mat="gold_trim",
        accent_mat="bronze",
        jitter_amp=0.0,
        cap_ends=True,
    )
    m.bezier_tube_mesh(
        "seal_knob_z",
        p_start=(0, 94.5, -7.5),
        p_mid=(0, 111.0, 0),
        p_end=(0, 94.5, 7.5),
        radius_start=2.4,
        radius_mid=2.8,
        radius_end=2.4,
        segments=8,
        sides=6,
        mat="bronze",
        accent_mat="gold_trim",
        jitter_amp=0.0,
        cap_ends=True,
    )
    m.crystal_mesh("seal_knob_gem", (0, 102.5, 0), radius=3.0, half_h=5.2, mat="lapis_rune", sides=6)
    m.pop_group()

    # 方印四角律动开合的「四象印翼/封印坠片」（呼应印章律动开合，无自转环）
    wing_specs = [
        ("seal_wing_fl", (-15.0, 84.0, 15.0), (-1, 1)),
        ("seal_wing_fr", (15.0, 84.0, 15.0), (1, 1)),
        ("seal_wing_br", (15.0, 84.0, -15.0), (1, -1)),
        ("seal_wing_bl", (-15.0, 84.0, -15.0), (-1, -1)),
    ]
    for wname, (wx, wy, wz), (sx, sz) in wing_specs:
        m.push_group(wname, origin=(wx, wy, wz))
        ry = 45.0 if (sx * sz < 0) else -45.0
        m.cube(f"{wname}_plate", (wx, wy, wz), (7.5, 13.0, 1.8), "wood_trim", "gold_trim", rotation=(0, ry, 0))
        m.cube(f"{wname}_rune", (wx, wy, wz), (5.2, 9.2, 2.2), "vermilion_seal", "vermilion_seal", rotation=(0, ry, 0))
        m.cube(f"{wname}_tassel", (wx, wy - 10.5, wz), (2.4, 8.5, 1.4), "indigo_cloth", "gold_trim", rotation=(0, ry, 0))
        m.pop_group()

    # 重檐下四条长靛青符幡 + 四枚殿内悬停宣纸札记
    add_hanging_banner(m, "grand_banner_1", (-60.0, 88.0, -24.0), width=6.0, length=28.0, cloth_mat="indigo_cloth")
    add_hanging_banner(m, "grand_banner_2", (-32.0, 112.0, -34.0), width=6.2, length=30.0, cloth_mat="paper_scroll")
    add_hanging_banner(m, "grand_banner_3", (32.0, 112.0, -34.0), width=6.2, length=30.0, cloth_mat="paper_scroll")
    add_hanging_banner(m, "grand_banner_4", (60.0, 88.0, -24.0), width=6.0, length=28.0, cloth_mat="indigo_cloth")

    add_floating_slip(m, "slip_1", (-28.0, 50.0, 14.0), yaw_deg=24.0, tilt_deg=10.0, scale=1.15)
    add_floating_slip(m, "slip_2", (28.0, 52.0, 14.0), yaw_deg=-24.0, tilt_deg=10.0, scale=1.15)
    add_floating_slip(m, "slip_3", (-32.0, 56.0, -24.0), yaw_deg=-16.0, tilt_deg=10.0, scale=1.1)
    add_floating_slip(m, "slip_4", (32.0, 54.0, -24.0), yaw_deg=16.0, tilt_deg=10.0, scale=1.1)

    duration = 8.0
    tracks = make_slot_zero_tracks(ns, len(slots), duration)
    # 智神方印：庄严缓慢呼吸（垂直 ±2.2 单位，保持端正不自转）
    tracks["grand_wisdom_seal"] = make_breath_track(ns, "grand_seal", duration, amp_y=2.2, phase=0.0, tilt_amp=0.0)
    # 四角封印翼片：随神印呼吸微微外扩/收拢（律动开合）
    steps = 8
    for wname, _, (sx, sz) in wing_specs:
        wframes = []
        for i in range(steps + 1):
            t = round(duration * i / steps, 3)
            ang = 2.0 * math.pi * (i / steps)
            spread = round((0.5 - 0.5 * math.cos(ang)) * 2.8, 3)
            dy = round(math.sin(ang) * 2.2, 3)
            wframes.append(kf(ns, "position", t, sx * spread, dy, sz * spread, f"{wname}/p{i}", interp="catmullrom"))
        tracks[wname] = wframes

    tracks["grand_banner_1"] = make_sway_track(ns, "gb1", duration, amp_x=4.5, amp_z=2.2, phase_flip=False)
    tracks["grand_banner_2"] = make_sway_track(ns, "gb2", duration, amp_x=3.8, amp_z=1.8, phase_flip=True)
    tracks["grand_banner_3"] = make_sway_track(ns, "gb3", duration, amp_x=3.8, amp_z=1.8, phase_flip=False)
    tracks["grand_banner_4"] = make_sway_track(ns, "gb4", duration, amp_x=4.5, amp_z=2.2, phase_flip=True)
    for idx_s, ph in enumerate((0.0, 1.5, 3.1, 4.7), start=1):
        tracks[f"slip_{idx_s}"] = make_breath_track(ns, f"t3_slip_{idx_s}", duration, amp_y=2.2, phase=ph, tilt_amp=2.6)

    clips = [{"name": "idle", "length": duration, "tracks": tracks}]
    return m, slots, clips


# ---------------------------------------------------------------------------
# 6. 主构建与绕序规范化自检
# ---------------------------------------------------------------------------
def normalize_and_check_winding(doc, tier_label):
    mesh_count = 0
    fixed_faces = 0
    repaired_total = 0
    new_elements = []
    for el in doc.get("elements", []):
        if el.get("type") == "mesh":
            mesh_count += 1
            fixed_el, rep = outward_mesh(el)
            fixed_faces += rep.reversed_faces
            repaired_total += rep.repaired_caps
            new_elements.append(fixed_el)
        else:
            new_elements.append(el)
    doc["elements"] = new_elements

    # 复检一次确保残余 reversed_faces == 0
    residual_reversed = 0
    for el in doc.get("elements", []):
        if el.get("type") == "mesh":
            _, rep2 = outward_mesh(el)
            residual_reversed += rep2.reversed_faces

    return {
        "tier": tier_label,
        "meshes": mesh_count,
        "fixed_on_build": fixed_faces,
        "repaired_caps": repaired_total,
        "residual_reversed": residual_reversed,
    }


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    uv = build_uv_map()
    atlas_img = generate_atlas()
    atlas_path = OUT_DIR / ATLAS_FILENAME
    atlas_img.save(atlas_path)
    buf = io.BytesIO()
    atlas_img.save(buf, format="PNG")
    atlas_b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    atlas_np = np.array(atlas_img)

    tiers = [
        ("t1", "T1 Shiken Council Desk (4 slots)", "T1 Shiken Desk", build_t1),
        ("t2", "T2 Shiken Archive Hall (4 slots)", "T2 Archive Hall", build_t2),
        ("t3", "T3 Shiken Wisdom Seal Temple (4 slots)", "T3 Wisdom Temple", build_t3),
    ]

    docs = []
    all_stats_by_idx = {}
    summary = {"business_id": "shiken_circle", "tiers": {}, "winding_check": []}
    slot_labels = []

    for idx, (tk, title, short_title, builder_fn) in enumerate(tiers):
        m, slots, clips = builder_fn(uv)
        doc = make_bbmodel_doc(m, ATLAS_FILENAME, atlas_b64, clips)
        wrep = normalize_and_check_winding(doc, tk.upper())

        bb_path = OUT_DIR / f"shiken_circle_{tk}.bbmodel"
        bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

        stats = compute_stats(doc, slots)
        render_5in1_sheet(doc, atlas_np, stats, title, OUT_DIR / f"shiken_circle_{tk}_preview.png")

        summary["winding_check"].append(wrep)
        summary["tiers"][tk] = stats
        all_stats_by_idx[f"tier_{idx}"] = stats
        docs.append(doc)
        slot_labels.append([f"slot_{i}" for i in range(len(slots))])

    # 三阶稳定编号供位定位图
    render_slot_map(
        "shiken_circle T1-T3 Slot Map (stable IDs slot_0~slot_3; logical slotOrder TBD by dev)",
        [t[2] for t in tiers],
        slot_labels,
        all_stats_by_idx,
        OUT_DIR / "shiken_circle_slot_map.png",
        core_color=(104, 152, 232),
        slot_color=(216, 168, 76),
    )

    # 三阶同比例并排对比图
    build_lineup_and_preview(
        NS_BASE,
        "shiken_circle",
        ATLAS_FILENAME,
        docs,
        [t[2] for t in tiers],
        "shiken_circle T1 / T2 / T3 Scale Lineup",
        atlas_np,
        atlas_b64,
        OUT_DIR,
    )

    (OUT_DIR / "stats.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8"
    )

    print("BUILD OK: shiken_circle T1/T2/T3")
    for tk in ("t1", "t2", "t3"):
        st = summary["tiers"][tk]
        print(
            f"  {tk.upper()}: quads={st['total_quads']} (static={st['static_quads']}, anim={st['dynamic_quads']}), "
            f"size_blocks={st['static_size_blocks']}, slots={st['pedestal_count']}"
        )
    for wr in summary["winding_check"]:
        print(
            f"  WINDING {wr['tier']}: meshes={wr['meshes']}, fixed={wr['fixed_on_build']}, "
            f"residual_reversed={wr['residual_reversed']}, repaired_caps={wr['repaired_caps']}"
        )


if __name__ == "__main__":
    main()
