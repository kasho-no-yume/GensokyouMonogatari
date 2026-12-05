#!/usr/bin/env python3
"""
无尽藏仪式（gensokyou:wujinzang_circle）T0–T5 模型生成器
意象：东方奇幻重楼藏宝阁《须弥多宝藏阁》（原多方块多环叠垒的 Pro Max 进化）

硬约束核对：
- 业务 ID：gensokyou:wujinzang_circle，阶级 T0–T5，累计供位数严格 4 / 8 / 16 / 32 / 64 / 128
- 每座台柱归属独立组 pedestal_body_<id>，便于导出单盒完整选中框；slot_<id> 独立挂接
- 台柱顶面无假晶体，且正上方 >= 2.0 格（32 模型单位）绝对零侵入净空（脚本内置断言）
- 4 套动画：idle (6.0s) / opening (2.4s) / active (4.0s) / closing (2.4s)
- 全部 mesh 经 _mesh_winding.outward_mesh 校验，保证零反转、零敞口
"""

from __future__ import annotations

import base64
import io
import json
import math
import sys
from pathlib import Path
from typing import Dict, List, Tuple

import numpy as np
from PIL import Image, ImageDraw, ImageFont

DESIGN_ROOT = Path(__file__).resolve().parents[1]
OUT_DIR = Path(__file__).resolve().parent
if str(DESIGN_ROOT) not in sys.path:
    sys.path.insert(0, str(DESIGN_ROOT))

from _bbmodel_kit import (
    ModelBuilder,
    build_lineup_and_preview,
    clamp_rgb,
    compute_stats,
    extract_scene_faces,
    hash2,
    kf,
    make_bbmodel_doc,
    render_5in1_sheet,
    render_slot_map,
    render_view,
    rot_matrix_zyx,
)
from _mesh_winding import outward_mesh

# =============================================================================
# 1. 256x256 共享贴图图集（青金鎏金 · 象牙白玉 · 天青琉璃 · 绯朱宫漆 · 暖金琥珀）
# =============================================================================
TILE = 32  # 8x8 tiles on 256x256

ATLAS_SLOTS = [
    ("lapis_brick", 0, 0),       # 青金黛蓝雕纹砖（建筑主体/殿基）
    ("lapis_dark", 1, 0),        # 深邃青金玄石（底边/影面）
    ("lapis_trim", 2, 0),        # 青金描金回纹檐带
    ("gold_carved", 3, 0),       # 赤金浮雕斗拱/飞檐主金
    ("gold_bright", 4, 0),       # 亮金包边/宝刹/莲瓣
    ("bronze_dark", 5, 0),       # 暗古铜金（链环/榫卯）
    ("jade_white", 6, 0),        # 温润象牙白玉（台柱/玉阶）
    ("jade_carved", 7, 0),       # 白玉雕莲纹（台座/栏杆）
    ("glaze_teal", 0, 1),        # 天青碧琉璃（屏扇/花窗）
    ("glaze_lattice", 1, 1),     # 金框天青琉璃窗棂
    ("glaze_glow", 2, 1),        # 璀璨天青灵光（符牌心/星核）
    ("amber_lantern", 3, 1),     # 暖金琥珀宫灯面
    ("vermilion_lacquer", 4, 1), # 绯朱宫廷大漆（内饰柱/流苏）
    ("vermilion_gold", 5, 1),    # 绯朱描金彩绘（内饰檐楣/藻井）
    ("carpet_royal", 6, 1),      # 宫廷青金赤金锦缎地毯（内饰地板）
    ("talisman_jade", 7, 1),     # 浮空金篆玉简/藏宝符牌
]


def build_atlas() -> Tuple[Image.Image, Dict[str, Tuple[int, int, int, int]]]:
    img = Image.new("RGBA", (256, 256), (20, 26, 40, 255))
    px = img.load()
    uv: Dict[str, Tuple[int, int, int, int]] = {}

    def set_px(tx: int, ty: int, x: int, y: int, rgba: Tuple[int, int, int, int]):
        px[tx * TILE + x, ty * TILE + y] = clamp_rgb(*rgba)

    for name, tx, ty in ATLAS_SLOTS:
        uv[name] = (tx * TILE, ty * TILE, (tx + 1) * TILE, (ty + 1) * TILE)
        for y in range(TILE):
            for x in range(TILE):
                n = (hash2(x + tx * 37, y + ty * 53, seed=19) - 0.5) * 14
                n2 = (hash2(x // 2 + tx * 11, y // 2 + ty * 29, seed=7) - 0.5) * 10
                border = (x == 0 or y == 0 or x == TILE - 1 or y == TILE - 1)
                inner_b = (x == 1 or y == 1 or x == TILE - 2 or y == TILE - 2)

                if name == "lapis_brick":
                    # 青金黛蓝砌砖 + 微金粉星点
                    r, g, b = 34 + n * 0.6, 54 + n * 0.8, 88 + n
                    if y in (0, 15, 16, 31) or ((y < 16 and x in (0, 15)) or (y >= 16 and x in (7, 23))):
                        r, g, b = r - 12, g - 16, b - 22
                    elif hash2(x, y, seed=99) > 0.965:
                        r, g, b = 212, 174, 82  # 青金石天然金星
                    set_px(tx, ty, x, y, (r, g, b, 255))

                elif name == "lapis_dark":
                    r, g, b = 20 + n * 0.4, 31 + n * 0.6, 52 + n * 0.8
                    if border:
                        r, g, b = 36, 52, 82
                    set_px(tx, ty, x, y, (r, g, b, 255))

                elif name == "lapis_trim":
                    # 青金底 + 上下赤金回纹带
                    r, g, b = 32 + n * 0.5, 50 + n * 0.7, 84 + n * 0.9
                    if y in (1, 2, 29, 30):
                        r, g, b = 228 + n * 0.5, 180 + n * 0.4, 72
                    elif y in (5, 26) and (x % 4 != 0):
                        r, g, b = 196, 148, 56
                    elif 12 <= y <= 19 and ((x % 8) in (2, 3, 4, 5)) and (y in (12, 19) or (x % 8) in (2, 5)):
                        r, g, b = 214, 168, 66
                    set_px(tx, ty, x, y, (r, g, b, 255))

                elif name == "gold_carved":
                    # 赤金浮雕，有古建筑鎏金质感
                    r, g, b = 218 + n + n2 * 0.5, 168 + n * 0.8, 62 + n * 0.4
                    if border:
                        r, g, b = 152, 108, 34
                    elif inner_b:
                        r, g, b = 246, 212, 114
                    elif (x in (8, 23) or y in (8, 23)) and (4 <= x <= 27 and 4 <= y <= 27):
                        r, g, b = 178, 128, 42
                    set_px(tx, ty, x, y, (r, g, b, 255))

                elif name == "gold_bright":
                    # 亮金包边与莲瓣高光
                    grad = 1.0 - abs(y - 12) / 24.0
                    r = 232 + grad * 22 + n * 0.5
                    g = 188 + grad * 30 + n * 0.5
                    b = 82 + grad * 48 + n * 0.3
                    if border:
                        r, g, b = 182, 134, 44
                    set_px(tx, ty, x, y, (r, g, b, 255))

                elif name == "bronze_dark":
                    r, g, b = 112 + n * 0.7, 82 + n * 0.6, 36 + n * 0.4
                    if (x + y) % 4 == 0:
                        r, g, b = r + 26, g + 20, b + 10
                    set_px(tx, ty, x, y, (r, g, b, 255))

                elif name == "jade_white":
                    # 温润象牙白玉，微暖米白
                    r, g, b = 234 + n * 0.5 + n2 * 0.4, 228 + n * 0.5, 214 + n * 0.5
                    if border:
                        r, g, b = 198, 190, 174
                    elif (x + y * 2) % 19 == 0:
                        r, g, b = 244, 240, 232
                    set_px(tx, ty, x, y, (r, g, b, 255))

                elif name == "jade_carved":
                    # 白玉莲瓣雕纹 + 金丝嵌边
                    r, g, b = 228 + n * 0.4, 222 + n * 0.4, 206 + n * 0.4
                    if y in (0, 1, 30, 31):
                        r, g, b = 216, 170, 66
                    elif abs(x - 15.5) + abs(y - 15.5) in (9, 10):
                        r, g, b = 188, 178, 158
                    elif abs(x - 15.5) + abs(y - 15.5) < 6:
                        r, g, b = 244, 240, 228
                    set_px(tx, ty, x, y, (r, g, b, 255))

                elif name == "glaze_teal":
                    # 天青碧琉璃
                    diag = math.sin((x + y) * 0.25) * 14
                    r, g, b = 46 + diag + n * 0.6, 194 + diag + n * 0.8, 190 + diag + n * 0.8
                    if border:
                        r, g, b = 26, 118, 126
                    set_px(tx, ty, x, y, (r, g, b, 255))

                elif name == "glaze_lattice":
                    # 赤金窗棂 + 天青琉璃芯
                    is_frame = (
                        x < 3 or x >= 29 or y < 3 or y >= 29
                        or x in (15, 16) or y in (15, 16)
                        or abs(abs(x - 15.5) - abs(y - 15.5)) < 1.2
                    )
                    if is_frame:
                        r, g, b = 216 + n * 0.5, 166 + n * 0.4, 60
                    else:
                        d = math.hypot(x - 15.5, y - 15.5)
                        glow = max(0.0, 1.0 - d / 18.0) * 48
                        r, g, b = 52 + glow + n * 0.4, 204 + glow * 0.8 + n * 0.5, 204 + glow * 0.8
                    set_px(tx, ty, x, y, (r, g, b, 255))

                elif name == "glaze_glow":
                    d = math.hypot(x - 15.5, y - 15.5)
                    g_fac = max(0.0, 1.0 - d / 20.0)
                    r, g, b = 110 + g_fac * 135, 232 + g_fac * 23, 228 + g_fac * 27
                    set_px(tx, ty, x, y, (r, g, b, 255))

                elif name == "amber_lantern":
                    # 暖金琥珀宫灯 + 上下金框
                    if y < 3 or y >= 29 or x < 2 or x >= 30:
                        r, g, b = 198, 146, 46
                    else:
                        d = math.hypot((x - 15.5) * 1.1, y - 15.5)
                        glow = max(0.0, 1.0 - d / 16.0)
                        r, g, b = 255, 166 + glow * 82, 54 + glow * 130
                    set_px(tx, ty, x, y, (r, g, b, 255))

                elif name == "vermilion_lacquer":
                    # 绯朱宫廷大漆
                    r, g, b = 178 + n * 0.7, 44 + n * 0.4, 44 + n * 0.4
                    if border:
                        r, g, b = 128, 28, 28
                    elif y in (2, 29):
                        r, g, b = 224, 174, 68
                    set_px(tx, ty, x, y, (r, g, b, 255))

                elif name == "vermilion_gold":
                    # 绯朱描金彩绘（藻井/内饰梁楣）
                    r, g, b = 164 + n * 0.5, 38 + n * 0.3, 42 + n * 0.3
                    if y in (0, 1, 2, 29, 30, 31) or x in (0, 1, 30, 31):
                        r, g, b = 226 + n * 0.4, 178 + n * 0.3, 66
                    elif abs(x - 15.5) + abs(y - 15.5) in (7, 8, 12):
                        r, g, b = 238, 194, 84
                    elif abs(x - 15.5) + abs(y - 15.5) < 5:
                        r, g, b = 56, 200, 196  # 藻井嵌碧玉心
                    set_px(tx, ty, x, y, (r, g, b, 255))

                elif name == "carpet_royal":
                    # 富丽堂皇的内饰锦缎地毯（青金底 + 绯朱内框 + 赤金花纹）
                    if x < 2 or x >= 30 or y < 2 or y >= 30:
                        r, g, b = 228, 180, 68
                    elif x < 5 or x >= 27 or y < 5 or y >= 27:
                        r, g, b = 168 + n * 0.5, 42 + n * 0.3, 46 + n * 0.3
                    elif x == 5 or x == 26 or y == 5 or y == 26:
                        r, g, b = 242, 206, 102
                    else:
                        r, g, b = 30 + n * 0.5, 48 + n * 0.7, 82 + n * 0.8
                        if abs(x - 15.5) + abs(y - 15.5) in (6, 7):
                            r, g, b = 224, 174, 68
                        elif abs(x - 15.5) + abs(y - 15.5) < 4:
                            r, g, b = 192, 54, 54
                    set_px(tx, ty, x, y, (r, g, b, 255))

                elif name == "talisman_jade":
                    # 浮空金篆玉简/藏宝符牌
                    if x < 3 or x >= 29 or y < 3 or y >= 29:
                        r, g, b = 234, 186, 72
                    elif x == 3 or x == 28 or y == 3 or y == 28:
                        r, g, b = 166, 118, 36
                    else:
                        r, g, b = 34, 152, 156
                        # 金篆灵符刻纹
                        if (x in (14, 15, 16, 17) and 7 <= y <= 24) or (
                            y in (8, 14, 20) and 8 <= x <= 23
                        ) or (y in (11, 17, 23) and x in (9, 10, 21, 22)):
                            r, g, b = 250, 224, 134
                    set_px(tx, ty, x, y, (r, g, b, 255))

    return img, uv


# =============================================================================
# 2. 逐阶环层与供位布局表（严格 4 / 8 / 16 / 32 / 64 / 128）
# =============================================================================
# 单位：16 模型单位 = 1 格
U = 16.0
FLOOR_STEP = 76.0  # 每层高差 4.75 格，保证连垂灯流苏下沿也距下层台柱顶 >=2.4 格净空
BASE_Y = 6.0       # 底层殿面高度 0.375 格

# T2 起进入真正的叠层楼阁：楼层之间用一条连续的内环螺旋梯串起，
# 而不是让玩家只能飞行。模型单位仍按 16 单位/格；楼梯宽 0.75 格，
# 24 级跨越 4.75 格，步高约 0.2 格，作为模型与运行碰撞导出的共同基准。
STAIR_ARC_DEG = 270.0
STAIR_STEPS = 24
STAIR_WIDTH = 12.0
STAIR_RAIL_HEIGHT = 18.0
STAIR_START_ANGLE = 0.0
LANDING_WIDTH = 24.0
FENCE_HEIGHT = 18.0

# 每层规格字典：
#   y_floor: 楼面高度 (model units)
#   r_inner, r_outer: 环廊内外径 (blocks)
#   ring_sides: 环廊多边形边数（偶数，防奇数封盖问题）
#   pedestal_spec: (sector_angles_deg, radial_offsets_blk, height_offsets_u, base_r_blk)
#       四重对称展开：共 4 * len(sector_angles_deg) 台
#   eave_wings: 本层是否有可展开琉璃翼扇
#   suspended: 是否由金链悬吊（无刚性斜撑）
#   tablets: 浮空符牌数（四重对称倍数）
TIER_SPECS = {
    0: {
        "name": "初藏玉匣坛",
        "en": "wujinzang_tier_0",
        "expected_slots": 4,
        "core_lotus_scale": 0.72,
        "crown_y": 66.0,
        "crown_r": 2.4,
        "crown_style": "pavilion_small",
        "layers": [
            {
                "y_floor": BASE_Y,
                "r_inner": 0.0,
                "r_outer": 2.65,
                "sides": 8,
                "ped_angles": [45.0],
                "ped_r_base": 1.92,
                "ped_r_off": [0.0],
                "ped_h_off": [0.0],
                "eave_wings": True,
                "wing_count": 4,
                "suspended": False,
                "tablets": 4,
                "interior_lamp": False,
                "stair": False,
            }
        ],
    },
    1: {
        "name": "紫金八角藏亭",
        "en": "wujinzang_tier_1",
        "expected_slots": 8,
        "core_lotus_scale": 0.85,
        "crown_y": 76.0,
        "crown_r": 3.8,
        "crown_style": "pavilion_mid",
        "layers": [
            {
                "y_floor": BASE_Y,
                "r_inner": 0.0,
                "r_outer": 4.15,
                "sides": 8,
                # 内环 4 台（45°）+ 外环 4 台（22.5° 错位略高），打破呆板单圈
                "ped_angles": [45.0, 20.0],
                "ped_r_base": 2.70,
                "ped_r_off": [-0.62, +0.72],
                "ped_h_off": [0.0, 4.0],
                "eave_wings": True,
                "wing_count": 8,
                "suspended": False,
                "tablets": 8,
                "interior_lamp": True,
                "stair": False,
            }
        ],
    },
    2: {
        "name": "重檐多宝亭",
        "en": "wujinzang_tier_2",
        "expected_slots": 16,
        "core_lotus_scale": 0.95,
        "crown_y": BASE_Y + FLOOR_STEP + 72.0,
        "crown_r": 3.9,
        "crown_style": "pagoda_mid",
        "layers": [
            {
                "y_floor": BASE_Y,
                "r_inner": 0.0,
                "r_outer": 5.45,
                "sides": 12,
                "ped_angles": [25.0, 65.0],
                "ped_r_base": 4.30,
                "ped_r_off": [-0.35, +0.42],
                "ped_h_off": [0.0, 4.0],
                "eave_wings": True,
                "wing_count": 8,
                "suspended": False,
                "tablets": 8,
                "interior_lamp": False,
                "stair": True,
            },
            {
                "y_floor": BASE_Y + FLOOR_STEP,
                "r_inner": 2.25,
                "r_outer": 4.35,
                "sides": 12,
                "ped_angles": [18.0, 72.0],
                "ped_r_base": 3.35,
                "ped_r_off": [+0.38, -0.32],
                "ped_h_off": [4.0, 0.0],
                "eave_wings": True,
                "wing_count": 8,
                "suspended": False,
                "tablets": 8,
                "interior_lamp": True,
                "stair": False,
            },
        ],
    },
    3: {
        "name": "三叠藏珍楼",
        "en": "wujinzang_tier_3",
        "expected_slots": 32,
        "core_lotus_scale": 1.05,
        "crown_y": BASE_Y + 2 * FLOOR_STEP + 72.0,
        "crown_r": 4.2,
        "crown_style": "pagoda_high",
        "layers": [
            {
                "y_floor": BASE_Y,
                "r_inner": 0.0,
                "r_outer": 6.95,
                "sides": 16,
                "ped_angles": [18.0, 45.0, 72.0],
                "ped_r_base": 5.75,
                "ped_r_off": [-0.42, +0.52, -0.42],
                "ped_h_off": [0.0, 4.0, 0.0],
                "eave_wings": True,
                "wing_count": 8,
                "suspended": False,
                "tablets": 8,
                "interior_lamp": False,
                "stair": True,
            },
            {
                "y_floor": BASE_Y + FLOOR_STEP,
                "r_inner": 3.65,
                "r_outer": 6.05,
                "sides": 16,
                "ped_angles": [22.0, 45.0, 68.0],
                "ped_r_base": 4.90,
                "ped_r_off": [+0.45, -0.42, +0.45],
                "ped_h_off": [4.0, 0.0, 4.0],
                "eave_wings": True,
                "wing_count": 8,
                "suspended": False,
                "tablets": 8,
                "interior_lamp": True,
                "stair": True,
            },
            {
                "y_floor": BASE_Y + 2 * FLOOR_STEP,
                "r_inner": 2.45,
                "r_outer": 4.55,
                "sides": 12,
                "ped_angles": [24.0, 66.0],
                "ped_r_base": 3.55,
                "ped_r_off": [-0.30, +0.36],
                "ped_h_off": [0.0, 4.0],
                "eave_wings": True,
                "wing_count": 8,
                "suspended": False,
                "tablets": 8,
                "interior_lamp": True,
                "stair": False,
            },
        ],
    },
    4: {
        "name": "重楼叠环宝阁",
        "en": "wujinzang_tier_4",
        "expected_slots": 64,
        "core_lotus_scale": 1.15,
        "crown_y": BASE_Y + 3 * FLOOR_STEP + 72.0,
        "crown_r": 5.2,
        "crown_style": "pagoda_grand",
        "layers": [
            {
                "y_floor": BASE_Y,
                "r_inner": 0.0,
                "r_outer": 8.45,
                "sides": 16,
                "ped_angles": [15.0, 34.0, 56.0, 75.0],
                "ped_r_base": 7.15,
                "ped_r_off": [-0.52, +0.55, +0.55, -0.52],
                "ped_h_off": [0.0, 4.0, 4.0, 0.0],
                "eave_wings": True,
                "wing_count": 8,
                "suspended": False,
                "tablets": 8,
                "interior_lamp": False,
                "stair": True,
            },
            {
                "y_floor": BASE_Y + FLOOR_STEP,
                "r_inner": 4.80,
                "r_outer": 7.35,
                "sides": 16,
                "ped_angles": [16.0, 36.0, 54.0, 74.0],
                "ped_r_base": 6.10,
                "ped_r_off": [+0.48, -0.48, -0.48, +0.48],
                "ped_h_off": [4.0, 0.0, 0.0, 4.0],
                "eave_wings": True,
                "wing_count": 8,
                "suspended": False,
                "tablets": 8,
                "interior_lamp": True,
                "stair": True,
            },
            {
                # 三层束腰内收
                "y_floor": BASE_Y + 2 * FLOOR_STEP,
                "r_inner": 3.75,
                "r_outer": 6.15,
                "sides": 16,
                "ped_angles": [15.0, 35.0, 55.0, 75.0],
                "ped_r_base": 4.98,
                "ped_r_off": [-0.42, +0.46, +0.46, -0.42],
                "ped_h_off": [0.0, 4.0, 4.0, 0.0],
                "eave_wings": True,
                "wing_count": 8,
                "suspended": False,
                "tablets": 8,
                "interior_lamp": True,
                "stair": False,
            },
            {
                # 四层大挑檐外展 + 悬链与三层呼应
                "y_floor": BASE_Y + 3 * FLOOR_STEP,
                "r_inner": 4.85,
                "r_outer": 7.55,
                "sides": 16,
                "ped_angles": [14.0, 34.0, 56.0, 76.0],
                "ped_r_base": 6.25,
                "ped_r_off": [+0.50, -0.46, -0.46, +0.50],
                "ped_h_off": [4.0, 0.0, 0.0, 4.0],
                "eave_wings": True,
                "wing_count": 8,
                "suspended": True,
                "tablets": 8,
                "interior_lamp": True,
                "stair": False,
            },
        ],
    },
    5: {
        "name": "无尽须弥大宝阁",
        "en": "wujinzang_tier_5",
        "expected_slots": 128,
        "core_lotus_scale": 1.25,
        "crown_y": BASE_Y + 5 * FLOOR_STEP + 72.0,
        "crown_r": 4.4,
        "crown_style": "pagoda_supreme",
        "layers": [
            {
                # L1 底层广殿环：24 台
                "y_floor": BASE_Y,
                "r_inner": 0.0,
                "r_outer": 10.10,
                "sides": 16,
                "ped_angles": [12.0, 25.0, 38.0, 52.0, 65.0, 78.0],
                "ped_r_base": 8.75,
                "ped_r_off": [-0.55, +0.58, -0.48, -0.48, +0.58, -0.55],
                "ped_h_off": [0.0, 4.0, 0.0, 0.0, 4.0, 0.0],
                "eave_wings": True,
                "wing_count": 8,
                "suspended": False,
                "tablets": 8,
                "interior_lamp": False,
                "stair": True,
            },
            {
                # L2 二层琉璃廊环：24 台
                "y_floor": BASE_Y + FLOOR_STEP,
                "r_inner": 6.25,
                "r_outer": 9.05,
                "sides": 16,
                "ped_angles": [13.0, 26.0, 39.0, 51.0, 64.0, 77.0],
                "ped_r_base": 7.65,
                "ped_r_off": [+0.55, -0.52, +0.52, +0.52, -0.52, +0.55],
                "ped_h_off": [4.0, 0.0, 4.0, 4.0, 0.0, 4.0],
                "eave_wings": True,
                "wing_count": 8,
                "suspended": False,
                "tablets": 8,
                "interior_lamp": True,
                "stair": True,
            },
            {
                # L3 三层束腰玉环：24 台
                "y_floor": BASE_Y + 2 * FLOOR_STEP,
                "r_inner": 4.95,
                "r_outer": 7.65,
                "sides": 16,
                "ped_angles": [12.0, 25.0, 38.0, 52.0, 65.0, 78.0],
                "ped_r_base": 6.30,
                "ped_r_off": [-0.52, +0.52, -0.48, -0.48, +0.52, -0.52],
                "ped_h_off": [0.0, 4.0, 0.0, 0.0, 4.0, 0.0],
                "eave_wings": True,
                "wing_count": 8,
                "suspended": False,
                "tablets": 8,
                "interior_lamp": True,
                "stair": False,
            },
            {
                # L4 四层大挑檐舒翼环：28 台
                "y_floor": BASE_Y + 3 * FLOOR_STEP,
                "r_inner": 6.75,
                "r_outer": 9.75,
                "sides": 16,
                "ped_angles": [11.0, 22.0, 33.5, 45.0, 56.5, 68.0, 79.0],
                "ped_r_base": 8.25,
                "ped_r_off": [-0.55, +0.58, -0.52, +0.62, -0.52, +0.58, -0.55],
                "ped_h_off": [0.0, 4.0, 0.0, 4.0, 0.0, 4.0, 0.0],
                "eave_wings": True,
                "wing_count": 8,
                "suspended": False,
                "tablets": 8,
                "interior_lamp": True,
                "stair": False,
            },
            {
                # L5 五层悬链浮空环：16 台
                "y_floor": BASE_Y + 4 * FLOOR_STEP,
                "r_inner": 4.35,
                "r_outer": 6.85,
                "sides": 16,
                "ped_angles": [15.0, 35.0, 55.0, 75.0],
                "ped_r_base": 5.60,
                "ped_r_off": [+0.48, -0.46, -0.46, +0.48],
                "ped_h_off": [4.0, 0.0, 0.0, 4.0],
                "eave_wings": True,
                "wing_count": 8,
                "suspended": True,
                "tablets": 8,
                "interior_lamp": True,
                "stair": False,
            },
            {
                # L6 六层云冠顶环：12 台
                "y_floor": BASE_Y + 5 * FLOOR_STEP,
                "r_inner": 2.95,
                "r_outer": 5.15,
                "sides": 12,
                "ped_angles": [18.0, 45.0, 72.0],
                "ped_r_base": 4.08,
                "ped_r_off": [-0.36, +0.42, -0.36],
                "ped_h_off": [0.0, 4.0, 0.0],
                "eave_wings": True,
                "wing_count": 8,
                "suspended": True,
                "tablets": 8,
                "interior_lamp": True,
                "stair": False,
            },
        ],
    },
}


# =============================================================================
# 3. 建筑构件生成器（外观华丽 + 内饰富丽堂皇 + 净空安全）
# =============================================================================
def add_ring_deck(
    m: ModelBuilder,
    layer_idx: int,
    y_floor: float,
    r_inner_blk: float,
    r_outer_blk: float,
    sides: int,
    include_inner_rail: bool = True,
):
    """构建单层环廊楼板（底层实心大殿锦缎地坪，高层中空环形回廊带内壁描金装饰）。"""
    r_out = r_outer_blk * U
    r_in = r_inner_blk * U
    phase = 180.0 / sides  # 平边对齐正轴

    if r_in <= 0.1:
        # 底层实心大殿多边形基台（阶梯双层基座）
        m.profile_mesh(
            f"L{layer_idx}_base_plinth",
            (0.0, 0.0, 0.0),
            sides,
            [
                (0.0, r_out + 5.0),
                (2.5, r_out + 4.0),
                (3.0, r_out + 1.5),
                (y_floor, r_out),
            ],
            ["lapis_dark", "gold_carved", "lapis_trim"],
            caps=("lapis_dark", "lapis_brick"),
            phase_deg=phase,
        )
        # 内饰富丽锦缎御道地毯（十字御道 + 中心八角锦毯）
        carpet_r = max(18.0, r_out * 0.52)
        m.profile_mesh(
            f"L{layer_idx}_royal_carpet",
            (0.0, y_floor, 0.0),
            8,
            [(0.0, carpet_r), (0.6, carpet_r - 1.2)],
            ["gold_bright"],
            caps=("lapis_dark", "carpet_royal"),
            phase_deg=22.5,
        )
        # 四向正轴绯朱赤金御道条（通向大殿入口与核心）
        for q in range(4):
            ang = q * 90.0
            rad = math.radians(ang)
            road_len = max(12.0, r_out - 14.0)
            cx = math.sin(rad) * (road_len * 0.5 + 8.0)
            cz = math.cos(rad) * (road_len * 0.5 + 8.0)
            sx, sz = (14.0, road_len) if q % 2 == 0 else (road_len, 14.0)
            m.cube(
                f"L{layer_idx}_carpet_arm_{q}",
                (cx, y_floor + 0.35, cz),
                (sx, 0.7, sz),
                "gold_carved",
                top_mat="carpet_royal",
                bottom_mat="lapis_dark",
            )
        # 底层外圈描金玉石护沿（仅留出正轴入口，高 2.5 单位不碍行走）
        for q in range(4):
            for sub in (-1, 1):
                ang = q * 90.0 + 45.0 + sub * 18.0
                rad = math.radians(ang)
                rx = math.sin(rad) * (r_out - 2.2)
                rz = math.cos(rad) * (r_out - 2.2)
                m.cube(
                    f"L{layer_idx}_curb_{q}_{sub}",
                    (rx, y_floor + 1.5, rz),
                    (18.0, 3.0, 3.2),
                    "jade_carved",
                    top_mat="gold_bright",
                    rotation=(0.0, ang, 0.0),
                )
    else:
        # 高层中空环形回廊（带外檐、内壁朱金彩绘、底部藻井金边，闭合剖面）
        thick = 8.0
        y0 = y_floor - thick
        # 闭合环剖面：外底 -> 外顶 -> 内顶 -> 内底（逆时针确保法线朝外）
        rings = [
            (y0 + 1.2, r_out + 2.5),  # 0: 外底挑沿
            (y_floor, r_out),          # 1: 外顶边
            (y_floor, r_in),           # 2: 内顶边
            (y0, r_in + 1.2),          # 3: 内底边（略斜收）
            (y0, r_out - 2.5),         # 4: 底面外缘
        ]
        mats = [
            "lapis_trim",       # 0->1 外侧面
            "carpet_royal",     # 1->2 环廊顶面（铺锦绣地纹）
            "vermilion_gold",   # 2->3 面向中庭的绯朱描金内楣（内饰华丽！）
            "vermilion_lacquer",# 3->4 底部彩绘藻井
            "gold_carved",      # 4->0 外底金檐
        ]
        m.profile_mesh(
            f"L{layer_idx}_hollow_ring",
            (0.0, 0.0, 0.0),
            sides,
            rings,
            mats,
            caps=None,
            phase_deg=phase,
        )
        # T2+ 改用可在楼梯落脚口断开的分段高栏杆；低阶保留旧式连续玉栏。
        if include_inner_rail:
            m.profile_mesh(
                f"L{layer_idx}_inner_rail",
                (0.0, y_floor, 0.0),
                sides,
                [
                    (0.0, r_in + 1.8),
                    (4.0, r_in + 1.8),
                    (4.0, r_in + 0.2),
                    (0.0, r_in + 0.2),
                ],
                ["jade_carved", "gold_bright", "vermilion_gold", "gold_carved"],
                caps=None,
                phase_deg=phase,
            )


def _angle_distance_deg(a: float, b: float) -> float:
    """返回两个角度的最短圆周距离。"""
    return abs((a - b + 180.0) % 360.0 - 180.0)


def _near_any_angle(angle: float, openings: List[float], half_width: float) -> bool:
    return any(_angle_distance_deg(angle, opening) <= half_width for opening in openings)


def _choose_landing_phase(layers: List[dict]) -> float:
    """将楼梯出口对准各层供位间的空隙，给加宽走廊围栏留足净距。"""
    constraints = []
    rail_offset = LANDING_WIDTH * 0.5 - 1.5
    for layer in layers[1:]:
        target_r = min(
            layer["r_outer"] * U - LANDING_WIDTH,
            layer["r_inner"] * U + 6.0,
        )
        rail_half_angle = math.degrees(math.atan2(rail_offset, max(1.0, target_r)))
        for pedestal_angle in layer["ped_angles"]:
            constraints.append((pedestal_angle % 90.0, rail_half_angle))
    if not constraints:
        return STAIR_START_ANGLE

    candidates = [i * 0.5 for i in range(180)]
    return max(
        candidates,
        key=lambda candidate: min(
            _angle_distance_deg(candidate, pedestal_angle) - rail_half_angle
            for pedestal_angle, rail_half_angle in constraints
        ),
    )


def _add_fence_segment(
    m: ModelBuilder,
    name: str,
    radius: float,
    angle_a: float,
    angle_b: float,
    y: float,
    material: str,
):
    """沿圆周添加一段水平扶手，局部 X 轴沿切线。"""
    mid = (angle_a + angle_b) * 0.5
    mid_rad = math.radians(mid)
    span_angle = math.radians(angle_b - angle_a)
    chord = max(2.0, 2.0 * radius * math.sin(abs(span_angle) * 0.5) * 0.92)
    rad = math.radians(mid)
    cx = math.sin(rad) * radius
    cz = math.cos(rad) * radius
    m.cube(
        name,
        (cx, y, cz),
        (chord, 2.6, 2.6),
        material,
        top_mat="gold_bright",
        bottom_mat="jade_carved",
        rotation=(0.0, mid, 0.0),
    )


def add_spiral_stairs_and_rails(
    m: ModelBuilder,
    tier: int,
    layers: List[dict],
):
    """给 T2+ 的多层藏阁补上连续螺旋梯、加宽落脚廊与每层围栏。

    楼梯每跨 270°，后一跨从前一跨的落脚角继续，因而不会出现“每层
    都有楼梯但楼梯彼此不接”的装饰性断路。楼层连接廊宽 24 单位，
    两侧加扶栏；楼梯外侧扶手在廊口范围内中断，避免挡住横向出入口。
    运行导出器可据此生成简化碰撞和栏杆碰撞。
    """
    assert tier >= 2
    if len(layers) < 2:
        return

    # 楼梯沿所有楼层共同的中庭净空盘旋，避免穿过各层外圈供位；
    # 每层以加宽廊道直接接入内环步廊，并保留核心莲座周边净空。
    inner_radii = [layer["r_inner"] * U for layer in layers if layer["r_inner"] > 0.5]
    central_void_r = min(inner_radii) if inner_radii else 0.0
    stair_center_r = max(24.0, central_void_r - (STAIR_WIDTH + 6.0))
    stair_radii = [stair_center_r] * (len(layers) - 1)
    landing_phase = _choose_landing_phase(layers)
    stair_starts = [landing_phase + i * STAIR_ARC_DEG for i in range(len(stair_radii))]
    stair_ends = [start + STAIR_ARC_DEG for start in stair_starts]

    # 每一层的楼梯落脚角：底层是第一跨的起点，中间层是连续转折点，
    # 顶层是最后一跨的终点。内侧围栏在这里留出明显的门洞。
    floor_landings: List[float] = [stair_starts[0]]
    floor_landings.extend(stair_starts[1:])
    floor_landings.append(stair_ends[-1])

    for seg_idx, (lower, upper, stair_r, start, end) in enumerate(
        zip(layers[:-1], layers[1:], stair_radii, stair_starts, stair_ends)
    ):
        y0 = lower["y_floor"]
        y1 = upper["y_floor"]
        rise = (y1 - y0) / STAIR_STEPS
        arc_step = 2.0 * math.pi * max(stair_r, 1.0) * (STAIR_ARC_DEG / 360.0) / STAIR_STEPS
        tread_depth = max(8.0, min(16.0, arc_step * 0.92))
        step_thickness = max(4.6, rise + 1.4)

        # 实心递增踏步：每一级向下延伸到前一级高度，避免只做“浮空薄片”。
        for step_idx in range(STAIR_STEPS):
            t = (step_idx + 0.5) / STAIR_STEPS
            angle = start + STAIR_ARC_DEG * t
            rad = math.radians(angle)
            x = math.sin(rad) * stair_r
            z = math.cos(rad) * stair_r
            top_y = y0 + rise * (step_idx + 1)
            m.cube(
                f"spiral_stair_{seg_idx}_{step_idx}",
                (x, top_y - step_thickness * 0.5, z),
                (STAIR_WIDTH, step_thickness, tread_depth),
                "jade_white",
                top_mat="carpet_royal",
                bottom_mat="lapis_dark",
                rotation=(0.0, angle, 0.0),
            )

        # 两侧连续扶手：立柱随踏步上升，切线扶手段保留环形轮廓。
        # 在上层连接廊对应的外侧留出完整出口；中间层也为下一跨的入口
        # 延续同一个开口，避免扶手挡在走廊正前方。
        post_indices = list(range(STAIR_STEPS + 1))
        for side in (-1, 1):
            side_r = stair_r + side * (STAIR_WIDTH * 0.5 + 1.5)
            rail_openings = []
            if side > 0:
                if seg_idx > 0:
                    rail_openings.append(floor_landings[seg_idx])
                rail_openings.append(floor_landings[seg_idx + 1])
            rail_gap_half_angle = math.degrees(math.atan2(LANDING_WIDTH * 0.5, max(1.0, side_r)))
            for pi, step_idx in enumerate(post_indices):
                t = step_idx / STAIR_STEPS
                angle = start + STAIR_ARC_DEG * t
                if _near_any_angle(angle, rail_openings, rail_gap_half_angle):
                    continue
                rad = math.radians(angle)
                x = math.sin(rad) * side_r
                z = math.cos(rad) * side_r
                y_top = y0 + rise * step_idx
                m.cube(
                    f"spiral_handrail_post_{seg_idx}_{side}_{pi}",
                    (x, y_top + STAIR_RAIL_HEIGHT * 0.5, z),
                    (2.2, STAIR_RAIL_HEIGHT, 2.2),
                    "jade_carved",
                    top_mat="gold_bright",
                    bottom_mat="jade_carved",
                    rotation=(0.0, angle, 0.0),
                )

            for pi in range(len(post_indices) - 1):
                a_idx = post_indices[pi]
                b_idx = post_indices[pi + 1]
                ta = a_idx / STAIR_STEPS
                tb = b_idx / STAIR_STEPS
                angle_a = start + STAIR_ARC_DEG * ta
                angle_b = start + STAIR_ARC_DEG * tb
                mid_t = (ta + tb) * 0.5
                mid_angle = start + STAIR_ARC_DEG * mid_t
                if side > 0 and _near_any_angle(mid_angle, rail_openings, rail_gap_half_angle):
                    continue
                ra = math.radians(angle_a)
                rb = math.radians(angle_b)
                xa, za = math.sin(ra) * side_r, math.cos(ra) * side_r
                xb, zb = math.sin(rb) * side_r, math.cos(rb) * side_r
                length = math.hypot(xb - xa, zb - za) * 0.96
                m.cube(
                    f"spiral_handrail_{seg_idx}_{side}_{pi}",
                    ((xa + xb) * 0.5, y0 + rise * mid_t + STAIR_RAIL_HEIGHT, (za + zb) * 0.5),
                    (max(4.0, length), 2.4, 2.4),
                    "gold_carved",
                    top_mat="gold_bright",
                    bottom_mat="jade_carved",
                    rotation=(0.0, mid_angle, 0.0),
                )

    # 每个高层的楼梯落脚口以加宽径向走廊接入环廊；底层是实心殿面。
    for floor_idx in range(1, len(layers)):
        y_floor = layers[floor_idx]["y_floor"]
        stair_r = stair_radii[floor_idx - 1]
        landing_angle = floor_landings[floor_idx]
        target_r = min(
            layers[floor_idx]["r_outer"] * U - STAIR_WIDTH,
            layers[floor_idx]["r_inner"] * U + 6.0,
        )
        span = max(2.0, target_r - stair_r + 4.0)
        center_r = (stair_r + target_r) * 0.5
        rad = math.radians(landing_angle)
        m.cube(
            f"spiral_landing_{floor_idx}",
            (math.sin(rad) * center_r, y_floor - 1.0, math.cos(rad) * center_r),
            (LANDING_WIDTH, 2.0, span),
            "jade_white",
            top_mat="carpet_royal",
            bottom_mat="lapis_dark",
            rotation=(0.0, landing_angle, 0.0),
        )

        # 加宽廊道两侧扶栏，沿径向延伸；短立柱支撑栏杆且不封住两端。
        rail_lateral = LANDING_WIDTH * 0.5 - 1.5
        rail_start = stair_r - 2.0
        rail_end = target_r
        rail_length = max(4.0, rail_end - rail_start)
        for side in (-1, 1):
            lateral = side * rail_lateral
            side_x = math.cos(rad) * lateral
            side_z = -math.sin(rad) * lateral
            for post_idx in range(max(1, math.ceil(rail_length / 14.0)) + 1):
                t = post_idx / max(1, math.ceil(rail_length / 14.0))
                post_r = rail_start + rail_length * t
                m.cube(
                    f"landing_fence_post_{floor_idx}_{side}_{post_idx}",
                    (math.sin(rad) * post_r + side_x, y_floor + FENCE_HEIGHT * 0.5, math.cos(rad) * post_r + side_z),
                    (2.4, FENCE_HEIGHT, 2.4),
                    "jade_carved",
                    top_mat="gold_bright",
                    bottom_mat="jade_carved",
                    rotation=(0.0, landing_angle, 0.0),
                )
            m.cube(
                f"landing_fence_rail_{floor_idx}_{side}",
                (math.sin(rad) * (rail_start + rail_end) * 0.5 + side_x,
                 y_floor + FENCE_HEIGHT,
                 math.cos(rad) * (rail_start + rail_end) * 0.5 + side_z),
                (2.8, 2.8, rail_length),
                "gold_carved",
                top_mat="gold_bright",
                bottom_mat="jade_carved",
                rotation=(0.0, landing_angle, 0.0),
            )

    # 每层外沿围栏；底层保留四向白玉入口坡道的门洞。
    for layer_idx, layer in enumerate(layers):
        y_floor = layer["y_floor"]
        n = max(12, layer["sides"])
        delta = 360.0 / n
        outer_r = layer["r_outer"] * U + 4.0
        outer_openings = [0.0, 90.0, 180.0, 270.0] if layer_idx == 0 else []

        for k in range(n):
            angle = k * delta
            rad = math.radians(angle)
            if not _near_any_angle(angle, outer_openings, delta * 0.72):
                m.cube(
                    f"L{layer_idx}_outer_fence_post_{k}",
                    (math.sin(rad) * outer_r, y_floor + FENCE_HEIGHT * 0.5, math.cos(rad) * outer_r),
                    (3.0, FENCE_HEIGHT, 3.0),
                    "jade_carved",
                    top_mat="gold_bright",
                    bottom_mat="jade_carved",
                    rotation=(0.0, angle, 0.0),
                )
            for sub in range(4):
                a = angle + delta * sub / 4.0
                b = angle + delta * (sub + 1) / 4.0
                mid_angle = (a + b) * 0.5
                if not _near_any_angle(mid_angle, outer_openings, delta * 0.72):
                    _add_fence_segment(
                        m,
                        f"L{layer_idx}_outer_fence_{k}_{sub}",
                        outer_r,
                        a,
                        b,
                        y_floor + FENCE_HEIGHT,
                        "gold_carved",
                    )

        # 内沿围栏贴中庭开口布置；每层楼梯转折处留出栏杆门洞。
        if layer["r_inner"] > 0.5:
            inner_r = layer["r_inner"] * U - 10.0
            inner_openings = [floor_landings[layer_idx]]
            for k in range(n):
                angle = k * delta
                rad = math.radians(angle)
                if not _near_any_angle(angle, inner_openings, delta * 0.72):
                    m.cube(
                        f"L{layer_idx}_inner_fence_post_{k}",
                        (math.sin(rad) * inner_r, y_floor + FENCE_HEIGHT * 0.5, math.cos(rad) * inner_r),
                        (2.8, FENCE_HEIGHT, 2.8),
                        "jade_carved",
                        top_mat="gold_bright",
                        bottom_mat="jade_carved",
                        rotation=(0.0, angle, 0.0),
                    )
                for sub in range(4):
                    a = angle + delta * sub / 4.0
                    b = angle + delta * (sub + 1) / 4.0
                    mid_angle = (a + b) * 0.5
                    if not _near_any_angle(mid_angle, inner_openings, delta * 0.72):
                        _add_fence_segment(
                            m,
                            f"L{layer_idx}_inner_fence_{k}_{sub}",
                            inner_r,
                            a,
                            b,
                            y_floor + FENCE_HEIGHT,
                            "gold_carved",
                        )


def add_corner_eaves_and_pillars(
    m: ModelBuilder,
    layer_idx: int,
    spec: dict,
    prev_spec: dict | None,
    anim_groups: dict,
):
    """添加四向/八向翘角飞檐、层间飞拱/悬链、以及可动琉璃翼扇与垂灯。"""
    y_floor = spec["y_floor"]
    r_out = spec["r_outer"] * U
    r_in = spec["r_inner"] * U

    # 1. 层间连接结构：低/中层用朱金斜飞拱，高层用悬吊鎏金链
    if prev_spec is not None:
        y_prev = prev_spec["y_floor"]
        r_prev_out = prev_spec["r_outer"] * U
        if not spec["suspended"]:
            # 四向正轴（0°, 90°, 180°, 270°）朱金双柱+斜飞拱（正好避开扇区内全部台柱！）
            for q in range(4):
                ang = q * 90.0
                rad = math.radians(ang)
                sx, sz = math.sin(rad), math.cos(rad)
                tx, tz = math.cos(rad), -math.sin(rad)

                # 两侧对称双飞拱柱，留出中央通气门廊
                for side in (-1, 1):
                    lat = side * 12.0
                    # 下端在 prev 层外侧偏内，上端托住本层外檐下方
                    r_bot = min(r_prev_out - 4.0, max(24.0, r_out - 6.0))
                    r_top = max(r_in + 6.0, r_out - 6.0)
                    p_bot = (sx * r_bot + tx * lat, y_prev + 2.0, sz * r_bot + tz * lat)
                    p_top = (sx * r_top + tx * lat, y_floor - 7.0, sz * r_top + tz * lat)

                    # 用倾斜方梁+描金斗拱实现干净、零绕序风险的斜飞拱
                    dx, dy, dz = p_top[0] - p_bot[0], p_top[1] - p_bot[1], p_top[2] - p_bot[2]
                    horiz = math.hypot(dx, dz)
                    length = math.hypot(horiz, dy)
                    mid = ((p_bot[0] + p_top[0]) * 0.5, (p_bot[1] + p_top[1]) * 0.5, (p_bot[2] + p_top[2]) * 0.5)
                    # 俯仰角（相对竖直）
                    pitch = math.degrees(math.atan2(horiz, dy))
                    yaw = math.degrees(math.atan2(dx, dz)) if horiz > 1e-3 else ang

                    m.cube(
                        f"L{layer_idx}_arch_beam_{q}_{side}",
                        mid,
                        (4.2, length, 4.8),
                        "vermilion_lacquer",
                        top_mat="gold_carved",
                        bottom_mat="gold_carved",
                        rotation=(pitch, yaw, 0.0),
                    )
                    # 拱顶鎏金斗拱托块
                    m.cube(
                        f"L{layer_idx}_bracket_{q}_{side}",
                        (p_top[0], p_top[1] - 1.0, p_top[2]),
                        (7.5, 4.5, 8.5),
                        "gold_carved",
                        top_mat="gold_bright",
                        rotation=(0.0, ang, 0.0),
                    )
                # 正轴门楣（绯朱描金横匾，悬于上层楼板底面，不挡走道）
                r_lintel = max(r_in + 6.0, r_out - 5.0)
                m.cube(
                    f"L{layer_idx}_portal_lintel_{q}",
                    (sx * r_lintel, y_floor - 11.0, sz * r_lintel),
                    (28.0, 5.5, 4.2),
                    "vermilion_gold",
                    top_mat="gold_bright",
                    rotation=(0.0, ang, 0.0),
                )
        else:
            # 悬链浮空环：八向鎏金长链从本层底部斜拉至下层外檐（极富奇幻仙阁感）
            for k in range(8):
                ang = k * 45.0
                rad = math.radians(ang)
                sx, sz = math.sin(rad), math.cos(rad)
                r_top = r_out - 2.0
                r_bot = min(r_prev_out - 2.0, r_out + 18.0)
                p_top = (sx * r_top, y_floor - 7.5, sz * r_top)
                p_bot = (sx * r_bot, y_prev + 2.0, sz * r_bot)
                dx, dy, dz = p_top[0] - p_bot[0], p_top[1] - p_bot[1], p_top[2] - p_bot[2]
                length = math.hypot(math.hypot(dx, dz), dy)
                links = 7
                for li in range(links):
                    t = (li + 0.5) / links
                    lx = p_bot[0] + dx * t
                    ly = p_bot[1] + dy * t
                    lz = p_bot[2] + dz * t
                    m.cube(
                        f"L{layer_idx}_chain_{k}_{li}",
                        (lx, ly, lz),
                        (2.4, length / links * 0.78, 2.4),
                        "gold_bright" if li % 2 == 0 else "bronze_dark",
                        top_mat="gold_bright",
                        rotation=(0.0, ang + (45.0 if li % 2 else 0.0), 0.0),
                    )

    # 2. 四向正轴登阁白玉坡道（低中层给玩家清晰动线意象，避开所有台柱）
    if spec.get("stair") and prev_spec is None:
        # 底层四向正轴入口白玉御阶（从地面平稳过渡到殿面）
        for q, direction in enumerate(["+Z", "+X", "-Z", "-X"]):
            ang = q * 90.0
            rad = math.radians(ang)
            rx = math.sin(rad) * (r_out + 6.5)
            rz = math.cos(rad) * (r_out + 6.5)
            m.sloped_ramp_mesh(
                f"L{layer_idx}_entry_ramp_{q}",
                (rx, 0.0, rz),
                width=18.0,
                length=13.0,
                h_low=0.6,
                h_high=y_floor,
                direction=direction,
                top_mat="jade_white",
                side_mat="gold_carved",
            )

    # 3. 静态八向飞檐翘角（华丽宫殿剪影）
    eave_n = spec["wing_count"]
    for k in range(eave_n):
        ang = k * (360.0 / eave_n)
        rad = math.radians(ang)
        sx, sz = math.sin(rad), math.cos(rad)
        # 外挑翘角飞檐翼（在楼板外缘向外延伸，绝不侵入任何台柱上方）
        r_eave = r_out + 5.5
        m.cube(
            f"L{layer_idx}_eave_horn_{k}",
            (sx * r_eave, y_floor - 1.5, sz * r_eave),
            (6.5, 2.6, 15.0),
            "gold_carved",
            top_mat="gold_bright",
            rotation=(-18.0, ang, 0.0),
        )
        m.cube(
            f"L{layer_idx}_eave_tip_{k}",
            (sx * (r_eave + 6.2), y_floor + 1.8, sz * (r_eave + 6.2)),
            (4.2, 2.2, 7.5),
            "gold_bright",
            top_mat="gold_bright",
            rotation=(-36.0, ang, 0.0),
        )

    # 4. 可动装饰 A：鎏金琉璃翼扇（idle 收贴于环廊外沿下方，active 大幅向上外展绽放！）
    if spec["eave_wings"]:
        for k in range(eave_n):
            ang = k * (360.0 / eave_n) + (180.0 / eave_n)  # 与翘角交错
            rad = math.radians(ang)
            sx, sz = math.sin(rad), math.cos(rad)
            pivot = (sx * (r_out + 1.5), y_floor - 3.5, sz * (r_out + 1.5))
            gname = f"wing_L{layer_idx}_{k}"
            m.push_group(gname, origin=pivot, rotation=(0.0, ang, 0.0))
            # 翼扇主屏（天青琉璃窗棂 + 鎏金框，idle 向下收贴檐边，active 大幅上翻展开如金莲绽放！）
            wing_w = min(28.0, max(13.0, (2 * math.pi * r_out / eave_n) * 0.56))
            m.cube(
                f"{gname}_pane",
                (pivot[0], pivot[1] - 3.5, pivot[2] + 9.5),
                (wing_w, 2.0, 18.0),
                "gold_carved",
                top_mat="glaze_lattice",
                bottom_mat="vermilion_gold",
                rotation=(32.0, 0.0, 0.0),
                origin=pivot,
            )
            m.cube(
                f"{gname}_crest",
                (pivot[0], pivot[1] - 9.0, pivot[2] + 19.5),
                (wing_w * 0.72, 2.4, 5.5),
                "gold_bright",
                top_mat="gold_bright",
                rotation=(32.0, 0.0, 0.0),
                origin=pivot,
            )
            m.pop_group()
            anim_groups["wings"].append((gname, layer_idx, k, ang))

    # 5. 可动装饰 B：檐角垂挂暖金琥珀宫灯 + 绯朱流苏
    for k in range(eave_n):
        ang = k * (360.0 / eave_n)
        rad = math.radians(ang)
        sx, sz = math.sin(rad), math.cos(rad)
        pivot = (sx * (r_out + 9.0), y_floor - 2.5, sz * (r_out + 9.0))
        gname = f"lantern_L{layer_idx}_{k}"
        m.push_group(gname, origin=pivot, rotation=(0.0, ang, 0.0))
        # 吊绳
        m.cube(
            f"{gname}_cord",
            (pivot[0], pivot[1] - 3.0, pivot[2]),
            (1.1, 6.0, 1.1),
            "gold_bright",
        )
        # 琥珀宫灯本体
        m.cube(
            f"{gname}_body",
            (pivot[0], pivot[1] - 8.5, pivot[2]),
            (4.8, 6.2, 4.8),
            "amber_lantern",
            top_mat="gold_carved",
            bottom_mat="gold_carved",
        )
        # 绯朱流苏
        m.cube(
            f"{gname}_tassel",
            (pivot[0], pivot[1] - 14.2, pivot[2]),
            (1.6, 5.5, 1.6),
            "vermilion_lacquer",
            top_mat="gold_bright",
        )
        m.pop_group()
        anim_groups["lanterns"].append((gname, layer_idx, k, ang))

    # 6. 可动装饰 C：浮空金篆玉简/藏宝符牌（位于环廊外侧安全空域，active 时大幅外扩+起伏穿梭！）
    tab_n = spec["tablets"]
    for k in range(tab_n):
        ang = k * (360.0 / tab_n) + (180.0 / tab_n)
        rad = math.radians(ang)
        sx, sz = math.sin(rad), math.cos(rad)
        r_tab = r_out + 18.0
        pivot = (sx * r_tab, y_floor + 4.0, sz * r_tab)
        gname = f"tablet_L{layer_idx}_{k}"
        m.push_group(gname, origin=pivot, rotation=(0.0, ang, 0.0))
        # 竖立金篆玉简（放大版，远景极具辨识度）
        m.cube(
            f"{gname}_slate",
            (pivot[0], pivot[1], pivot[2]),
            (7.2, 16.0, 1.8),
            "gold_carved",
            top_mat="gold_bright",
            bottom_mat="gold_bright",
        )
        m.cube(
            f"{gname}_face",
            (pivot[0], pivot[1], pivot[2] + 0.1),
            (5.8, 13.4, 2.2),
            "talisman_jade",
            top_mat="glaze_glow",
        )
        m.pop_group()
        anim_groups["tablets"].append((gname, layer_idx, k, ang))

    # 7. 内饰华丽度：中庭大宫灯与朱金彩幡（悬于高层内环梁下，绝不碰外侧台柱）
    if spec.get("interior_lamp") and r_in >= 24.0:
        for q in range(4):
            ang = q * 90.0 + 45.0
            rad = math.radians(ang)
            sx, sz = math.sin(rad), math.cos(rad)
            pivot = (sx * (r_in + 3.0), y_floor - 7.5, sz * (r_in + 3.0))
            gname = f"banner_L{layer_idx}_{q}"
            m.push_group(gname, origin=pivot, rotation=(0.0, ang, 0.0))
            # 宫廷绯朱描金垂幡
            m.cube(
                f"{gname}_cloth",
                (pivot[0], pivot[1] - 9.0, pivot[2]),
                (5.4, 16.0, 1.2),
                "vermilion_gold",
                top_mat="gold_bright",
                bottom_mat="gold_bright",
            )
            # 垂幡底端琥珀小灯
            m.cube(
                f"{gname}_orb",
                (pivot[0], pivot[1] - 18.5, pivot[2]),
                (3.6, 3.6, 3.6),
                "amber_lantern",
                top_mat="gold_bright",
            )
            m.pop_group()
            anim_groups["banners"].append((gname, layer_idx, q, ang))


def add_core_lotus_vault(m: ModelBuilder, scale: float, anim_groups: dict):
    """底层中央核心玉座 + 8瓣可开合鎏金莲花封匣 + 中枢光核（内饰视觉焦点）。"""
    # 中心八角双层白玉莲台（紧贴核心底部 y=0..8）
    m.profile_mesh(
        "core_jade_dais",
        (0.0, BASE_Y, 0.0),
        8,
        [
            (0.0, 15.5 * scale),
            (2.2, 13.5 * scale),
            (3.0, 11.2 * scale),
        ],
        ["gold_carved", "jade_carved"],
        caps=("lapis_dark", "carpet_royal"),
        phase_deg=22.5,
    )

    # 8 片可开合的鎏金莲瓣（idle 合拢成宝匣，active 彻底绽放！）
    petal_y = BASE_Y + 3.0
    petal_r = 9.5 * scale
    for k in range(8):
        ang = k * 45.0
        rad = math.radians(ang)
        pivot = (math.sin(rad) * petal_r, petal_y, math.cos(rad) * petal_r)
        gname = f"lotus_petal_{k}"
        m.push_group(gname, origin=pivot, rotation=(0.0, ang, 0.0))
        # 莲瓣主体（外鎏金、内嵌天青琉璃）
        m.cube(
            f"{gname}_outer",
            (pivot[0], pivot[1] + 6.5 * scale, pivot[2]),
            (5.4 * scale, 13.0 * scale, 1.6),
            "gold_bright",
            top_mat="gold_bright",
            bottom_mat="gold_carved",
        )
        m.cube(
            f"{gname}_inner",
            (pivot[0], pivot[1] + 6.0 * scale, pivot[2] - 0.6),
            (3.6 * scale, 9.5 * scale, 1.0),
            "glaze_glow",
            top_mat="glaze_glow",
        )
        m.pop_group()
        anim_groups["lotus"].append((gname, k))

    # 中枢灵核（idle 隐于莲匣内，active 升起旋转发光！）
    orb_pivot = (0.0, BASE_Y + 10.5 * scale, 0.0)
    m.push_group("core_orb", origin=orb_pivot)
    m.crystal_mesh(
        "core_orb_crystal",
        orb_pivot,
        radius=4.6 * scale,
        half_h=6.8 * scale,
        mat="glaze_glow",
        sides=8,
    )
    m.profile_mesh(
        "core_orb_collar",
        orb_pivot,
        8,
        [(-1.2, 6.2 * scale), (1.2, 6.2 * scale), (1.2, 5.0 * scale), (-1.2, 5.0 * scale)],
        ["gold_bright", "gold_carved", "gold_bright", "gold_carved"],
        caps=None,
    )
    m.pop_group()
    anim_groups["core_orb"] = True


def add_crown_finial(m: ModelBuilder, tier: int, spec: dict, anim_groups: dict):
    """顶冠攒尖金顶宝刹（T0–T5 逐阶华丽升级，active 时整体悬跃拔升！）。"""
    cy = spec["crown_y"]
    cr = spec["crown_r"] * U
    style = spec["crown_style"]

    # 1. 静态承托结构（T0/T1/T2/T3 四向正轴朱金柱；T4/T5 顶冠与最上层以四向鎏金长链相连，绝不侵占台柱净空）
    last_layer = spec["layers"][-1]
    last_y = last_layer["y_floor"]
    last_r_out = last_layer["r_outer"] * U
    if tier in (0, 1):
        pillar_r = cr - 4.0
        for q in range(4):
            ang = q * 90.0
            rad = math.radians(ang)
            px, pz = math.sin(rad) * pillar_r, math.cos(rad) * pillar_r
            if tier == 0:
                m.cube(
                    f"pavilion_post_{q}",
                    (px, (BASE_Y + cy - 6.0) * 0.5, pz),
                    (3.2, cy - BASE_Y - 6.0, 3.2),
                    "vermilion_lacquer",
                    top_mat="gold_carved",
                )
            else:
                for side in (-1, 1):
                    tx, tz = math.cos(rad) * side * 9.0, -math.sin(rad) * side * 9.0
                    m.cube(
                        f"pavilion_post_{q}_{side}",
                        (px + tx, (BASE_Y + cy - 6.0) * 0.5, pz + tz),
                        (3.4, cy - BASE_Y - 6.0, 3.4),
                        "vermilion_lacquer",
                        top_mat="gold_carved",
                    )
    elif tier in (2, 3):
        # 正轴四向朱金柱承托顶冠（正轴无台柱，留宽门廊）
        pillar_r = min(last_r_out - 5.0, cr - 2.0)
        for q in range(4):
            ang = q * 90.0
            rad = math.radians(ang)
            sx, sz = math.sin(rad), math.cos(rad)
            tx, tz = math.cos(rad), -math.sin(rad)
            for side in (-1, 1):
                px = sx * pillar_r + tx * side * 8.5
                pz = sz * pillar_r + tz * side * 8.5
                m.cube(
                    f"crown_post_{q}_{side}",
                    (px, (last_y + cy - 5.0) * 0.5, pz),
                    (3.4, cy - 5.0 - last_y, 3.4),
                    "vermilion_lacquer",
                    top_mat="gold_carved",
                )
    else:
        # T4/T5 正轴四向双鎏金悬链将顶冠与最上层温柔相连
        for q in range(4):
            ang = q * 90.0
            rad = math.radians(ang)
            sx, sz = math.sin(rad), math.cos(rad)
            r_bot = last_r_out - 4.0
            r_top = cr - 1.0
            p_bot = (sx * r_bot, last_y + 2.0, sz * r_bot)
            p_top = (sx * r_top, cy - 5.0, sz * r_top)
            dx, dy, dz = p_top[0] - p_bot[0], p_top[1] - p_bot[1], p_top[2] - p_bot[2]
            length = math.hypot(math.hypot(dx, dz), dy)
            links = 7
            for li in range(links):
                t = (li + 0.5) / links
                m.cube(
                    f"crown_chain_{q}_{li}",
                    (p_bot[0] + dx * t, p_bot[1] + dy * t, p_bot[2] + dz * t),
                    (2.4, length / links * 0.78, 2.4),
                    "gold_bright" if li % 2 == 0 else "bronze_dark",
                    top_mat="gold_bright",
                    rotation=(0.0, ang + (45.0 if li % 2 else 0.0), 0.0),
                )

    # 2. 静态中空屋檐环底框（位于最高层台柱上方 >= 3.2 格，绝对安全）
    m.profile_mesh(
        "crown_eave_ring",
        (0.0, cy, 0.0),
        8,
        [
            (-5.0, cr + 6.0),
            (0.0, cr + 2.0),
            (8.0, cr * 0.62),
            (8.0, cr * 0.38),
            (-5.0, cr * 0.45),
        ],
        ["gold_carved", "lapis_brick", "gold_bright", "vermilion_gold", "vermilion_lacquer"],
        caps=None,
        phase_deg=22.5,
    )
    # 顶冠八向翘角飞檐
    for k in range(8):
        ang = k * 45.0
        rad = math.radians(ang)
        sx, sz = math.sin(rad), math.cos(rad)
        m.cube(
            f"crown_horn_{k}",
            (sx * (cr + 8.0), cy - 1.0, sz * (cr + 8.0)),
            (5.5, 2.4, 14.0),
            "gold_bright",
            top_mat="gold_bright",
            rotation=(-22.0, ang, 0.0),
        )

    # 3. 可动顶冠攒尖宝刹（active 态拔升悬跃 + 庄严慢旋！）
    finial_pivot = (0.0, cy + 8.0, 0.0)
    m.push_group("crown_finial", origin=finial_pivot)
    top_h = 26.0 + tier * 7.0
    base_r = cr * 0.48
    # 攒尖鎏金宝盖
    m.profile_mesh(
        "crown_spire_roof",
        finial_pivot,
        8,
        [
            (0.0, base_r),
            (top_h * 0.35, base_r * 0.62),
            (top_h * 0.68, base_r * 0.28),
            (top_h * 0.82, 4.0),
            (top_h, 1.8),
        ],
        ["lapis_trim", "gold_carved", "gold_bright", "gold_bright"],
        caps=("vermilion_gold", "gold_bright"),
        phase_deg=22.5,
    )
    # 宝刹顶珠（天青灵珠 + 鎏金托）
    m.crystal_mesh(
        "crown_orb",
        (0.0, finial_pivot[1] + top_h + 7.5, 0.0),
        radius=4.5 + tier * 0.5,
        half_h=7.5 + tier * 0.8,
        mat="glaze_glow",
        sides=8,
    )
    # 高阶增加重檐宝盖小环
    if style in ("pagoda_high", "pagoda_grand", "pagoda_supreme"):
        m.profile_mesh(
            "crown_upper_canopy",
            (0.0, finial_pivot[1] + top_h * 0.45, 0.0),
            8,
            [
                (0.0, base_r * 0.88),
                (5.0, base_r * 0.55),
                (5.0, base_r * 0.38),
                (0.0, base_r * 0.55),
            ],
            ["gold_bright", "lapis_brick", "gold_carved", "vermilion_gold"],
            caps=None,
            phase_deg=22.5,
        )
    m.pop_group()
    anim_groups["crown_finial"] = True


def add_pedestal(
    m: ModelBuilder,
    slot_id: int,
    x: float,
    y_base: float,
    z: float,
    h_off: float,
    ang_deg: float,
) -> Tuple[Tuple[float, float, float], float]:
    """
    构建单座象牙白玉鎏金承晶台柱，全部台体归属 pedestal_body_<id>。
    顶面平坦、无假晶体；返回 (slot_locator_pos, top_surface_y)。
    """
    g_body = f"pedestal_body_{slot_id}"
    m.push_group(g_body, origin=(x, y_base, z))

    # 台座微高差台阶（用于打破平面呆板感）
    if h_off > 0.5:
        m.profile_mesh(
            f"ped_{slot_id}_step",
            (x, y_base, z),
            8,
            [(0.0, 7.6), (h_off, 6.8)],
            ["lapis_trim"],
            caps=("lapis_dark", "gold_carved"),
            phase_deg=22.5,
        )

    py = y_base + h_off
    # 台柱一体闭合八棱雕塑（底座 -> 束腰玉柱 -> 莲瓣承托 -> 平顶承晶盘）
    m.profile_mesh(
        f"ped_{slot_id}_column",
        (x, py, z),
        8,
        [
            (0.0, 6.2),   # 青金鎏金底座
            (3.2, 5.2),
            (4.2, 3.4),   # 象牙白玉柱身
            (10.8, 3.6),
            (12.2, 5.8),  # 赤金莲瓣承托
            (14.0, 5.6),  # 承晶盘顶沿
        ],
        ["lapis_trim", "gold_carved", "jade_white", "jade_carved", "gold_bright"],
        caps=("lapis_dark", "jade_carved"),
        phase_deg=22.5,
    )
    top_y = py + 14.0
    m.pop_group()

    # 真实供物 locator 组（独立于台体，顶面上方 +12 单位即 0.75 格）
    loc_pos = (round(x, 3), round(top_y + 12.0, 3), round(z, 3))
    m.push_group(f"slot_{slot_id}", origin=loc_pos)
    m.pop_group()

    return loc_pos, top_y


# =============================================================================
# 4. 四态动画构建（idle 6.0s / opening 2.4s / active 4.0s / closing 2.4s）
# =============================================================================
def build_animations(
    ns: str,
    slot_count: int,
    anim_groups: dict,
) -> List[dict]:
    IDLE_T = 6.0
    OPEN_T = 2.4
    ACT_T = 4.0
    CLOSE_T = 2.4

    def init_tracks(duration: float) -> Dict[str, List[dict]]:
        # 所有 clip 必须保留全部 slot_<id> locator 的零位移轨道
        tracks: Dict[str, List[dict]] = {}
        for i in range(slot_count):
            tracks[f"slot_{i}"] = [
                kf(ns, "position", 0.0, 0.0, 0.0, 0.0, f"slot_{i}/{duration}/p0"),
                kf(ns, "position", duration, 0.0, 0.0, 0.0, f"slot_{i}/{duration}/p1"),
            ]
        return tracks

    t_idle = init_tracks(IDLE_T)
    t_open = init_tracks(OPEN_T)
    t_act = init_tracks(ACT_T)
    t_close = init_tracks(CLOSE_T)

    # 1) 中心金莲封匣 8 瓣（idle 闭合 -28° -> active 盛开 +42° 并节律脉动）
    for gname, k in anim_groups["lotus"]:
        # idle: 闭合微呼吸
        t_idle[gname] = [
            kf(ns, "rotation", 0.0, -28.0, 0.0, 0.0, f"{gname}/id0", "catmullrom"),
            kf(ns, "rotation", 3.0, -25.5, 0.0, 0.0, f"{gname}/id1", "catmullrom"),
            kf(ns, "rotation", IDLE_T, -28.0, 0.0, 0.0, f"{gname}/id2", "catmullrom"),
        ]
        # opening: 蓄力微收 -> 弹开过冲 -> 稳定到 active(t=0) = +40°
        t_open[gname] = [
            kf(ns, "rotation", 0.0, -28.0, 0.0, 0.0, f"{gname}/op0", "linear"),
            kf(ns, "rotation", 0.45, -33.0, 0.0, 0.0, f"{gname}/op1", "catmullrom"),
            kf(ns, "rotation", 1.55, 52.0, 0.0, 0.0, f"{gname}/op2", "catmullrom"),
            kf(ns, "rotation", OPEN_T, 40.0, 0.0, 0.0, f"{gname}/op3", "linear"),
        ]
        # active: 盛开脉动（奇偶瓣交错节奏）
        amp = 8.0 if k % 2 == 0 else -8.0
        t_act[gname] = [
            kf(ns, "rotation", 0.0, 40.0, 0.0, 0.0, f"{gname}/ac0", "catmullrom"),
            kf(ns, "rotation", 1.0, 40.0 + amp, 0.0, 0.0, f"{gname}/ac1", "catmullrom"),
            kf(ns, "rotation", 2.0, 40.0, 0.0, 0.0, f"{gname}/ac2", "catmullrom"),
            kf(ns, "rotation", 3.0, 40.0 - amp, 0.0, 0.0, f"{gname}/ac3", "catmullrom"),
            kf(ns, "rotation", ACT_T, 40.0, 0.0, 0.0, f"{gname}/ac4", "catmullrom"),
        ]
        # closing: 缓缓合瓣归位
        t_close[gname] = [
            kf(ns, "rotation", 0.0, 40.0, 0.0, 0.0, f"{gname}/cl0", "linear"),
            kf(ns, "rotation", 1.3, 18.0, 0.0, 0.0, f"{gname}/cl1", "catmullrom"),
            kf(ns, "rotation", CLOSE_T, -28.0, 0.0, 0.0, f"{gname}/cl2", "linear"),
        ]

    # 2) 核心光核 core_orb（idle 隐于匣内 -> active 拔升 +15 单位高速旋转呼吸）
    if anim_groups.get("core_orb"):
        t_idle["core_orb"] = [
            kf(ns, "position", 0.0, 0.0, 0.0, 0.0, "orb/id_p0", "catmullrom"),
            kf(ns, "position", 3.0, 0.0, 1.2, 0.0, "orb/id_p1", "catmullrom"),
            kf(ns, "position", IDLE_T, 0.0, 0.0, 0.0, "orb/id_p2", "catmullrom"),
            kf(ns, "rotation", 0.0, 0.0, 0.0, 0.0, "orb/id_r0", "linear"),
            kf(ns, "rotation", IDLE_T, 0.0, 90.0, 0.0, "orb/id_r1", "linear"),
        ]
        t_open["core_orb"] = [
            kf(ns, "position", 0.0, 0.0, 0.0, 0.0, "orb/op_p0", "linear"),
            kf(ns, "position", 0.5, 0.0, -1.5, 0.0, "orb/op_p1", "catmullrom"),
            kf(ns, "position", 1.7, 0.0, 18.0, 0.0, "orb/op_p2", "catmullrom"),
            kf(ns, "position", OPEN_T, 0.0, 15.0, 0.0, "orb/op_p3", "linear"),
            kf(ns, "rotation", 0.0, 0.0, 0.0, 0.0, "orb/op_r0", "linear"),
            kf(ns, "rotation", OPEN_T, 0.0, 180.0, 0.0, "orb/op_r1", "linear"),
        ]
        t_act["core_orb"] = [
            kf(ns, "position", 0.0, 0.0, 15.0, 0.0, "orb/ac_p0", "catmullrom"),
            kf(ns, "position", 1.0, 0.0, 19.5, 0.0, "orb/ac_p1", "catmullrom"),
            kf(ns, "position", 2.0, 0.0, 15.0, 0.0, "orb/ac_p2", "catmullrom"),
            kf(ns, "position", 3.0, 0.0, 11.5, 0.0, "orb/ac_p3", "catmullrom"),
            kf(ns, "position", ACT_T, 0.0, 15.0, 0.0, "orb/ac_p4", "catmullrom"),
            kf(ns, "rotation", 0.0, 0.0, 180.0, 0.0, "orb/ac_r0", "linear"),
            kf(ns, "rotation", ACT_T, 0.0, 540.0, 0.0, "orb/ac_r1", "linear"),
        ]
        t_close["core_orb"] = [
            kf(ns, "position", 0.0, 0.0, 15.0, 0.0, "orb/cl_p0", "linear"),
            kf(ns, "position", 1.1, 0.0, 6.0, 0.0, "orb/cl_p1", "catmullrom"),
            kf(ns, "position", CLOSE_T, 0.0, 0.0, 0.0, "orb/cl_p2", "linear"),
            kf(ns, "rotation", 0.0, 0.0, 180.0, 0.0, "orb/cl_r0", "linear"),
            kf(ns, "rotation", CLOSE_T, 0.0, 0.0, 0.0, "orb/cl_r1", "linear"),
        ]

    # 3) 各层飞檐鎏金琉璃翼扇（逐层波浪展开 + 灵气潮汐鼓动！）
    max_layer = max([item[1] for item in anim_groups["wings"]], default=0)
    for gname, layer_idx, k, ang in anim_groups["wings"]:
        # idle: 收贴下垂（局部 rot_x = 0），极微弱呼吸
        t_idle[gname] = [
            kf(ns, "rotation", 0.0, 0.0, ang, 0.0, f"{gname}/id0", "catmullrom"),
            kf(ns, "rotation", 3.0, -2.0, ang, 0.0, f"{gname}/id1", "catmullrom"),
            kf(ns, "rotation", IDLE_T, 0.0, ang, 0.0, f"{gname}/id2", "catmullrom"),
        ]
        # active 相位波（自下而上的灵气潮汐，从下垂收贴大幅向上外翻 80° 绽放！）
        phase = (layer_idx * 0.55 + (k % 2) * 0.35) % ACT_T
        def wing_act_rx(t: float) -> float:
            return -74.0 + 18.0 * math.sin(2.0 * math.pi * (t - phase) / ACT_T)

        rx0 = wing_act_rx(0.0)
        # opening: 自下而上逐层延迟翻开！
        d_open = min(0.65, layer_idx * 0.12)
        t_open[gname] = [
            kf(ns, "rotation", 0.0, 0.0, ang, 0.0, f"{gname}/op0", "linear"),
            kf(ns, "rotation", max(0.15, d_open), 4.0, ang, 0.0, f"{gname}/op1", "catmullrom"),
            kf(ns, "rotation", min(OPEN_T - 0.35, d_open + 1.1), rx0 - 12.0, ang, 0.0, f"{gname}/op2", "catmullrom"),
            kf(ns, "rotation", OPEN_T, rx0, ang, 0.0, f"{gname}/op3", "linear"),
        ]
        # active: 8 关键帧平滑波形
        steps = 8
        t_act[gname] = [
            kf(ns, "rotation", ACT_T * s / steps, wing_act_rx(ACT_T * s / steps), ang, 0.0, f"{gname}/ac{s}", "catmullrom")
            for s in range(steps + 1)
        ]
        # closing: 由顶至底逐层合拢！
        d_close = min(0.65, (max_layer - layer_idx) * 0.12)
        t_close[gname] = [
            kf(ns, "rotation", 0.0, rx0, ang, 0.0, f"{gname}/cl0", "linear"),
            kf(ns, "rotation", max(0.2, d_close), rx0 * 0.85, ang, 0.0, f"{gname}/cl1", "catmullrom"),
            kf(ns, "rotation", min(CLOSE_T - 0.2, d_close + 1.25), 3.0, ang, 0.0, f"{gname}/cl2", "catmullrom"),
            kf(ns, "rotation", CLOSE_T, 0.0, ang, 0.0, f"{gname}/cl3", "linear"),
        ]

    # 4) 浮空金篆玉简/符牌（idle 沉静缩隐 -> active 大幅径向外扩 + 潮汐高升 + 翻转亮面检索！）
    for gname, layer_idx, k, ang in anim_groups["tablets"]:
        phase = (layer_idx * 0.5 + k * 0.4) % ACT_T
        sign = 1.0 if k % 2 == 0 else -1.0
        rad = math.radians(ang)
        sx, sz = math.sin(rad), math.cos(rad)

        def tab_y(t: float) -> float:
            return 22.0 + 12.0 * math.sin(2.0 * math.pi * (t - phase) / ACT_T)

        def tab_r_push(t: float) -> float:
            return 14.0 + 5.0 * math.cos(2.0 * math.pi * (t - phase) / ACT_T)

        def tab_ry(t: float) -> float:
            return ang + sign * 360.0 * (t / ACT_T)

        y0 = tab_y(0.0)
        rp0 = tab_r_push(0.0)
        t_idle[gname] = [
            kf(ns, "position", 0.0, 0.0, -6.0, 0.0, f"{gname}/id_p0", "catmullrom"),
            kf(ns, "position", 3.0, 0.0, -4.5, 0.0, f"{gname}/id_p1", "catmullrom"),
            kf(ns, "position", IDLE_T, 0.0, -6.0, 0.0, f"{gname}/id_p2", "catmullrom"),
            kf(ns, "scale", 0.0, 0.55, 0.55, 0.55, f"{gname}/id_s0", "linear"),
            kf(ns, "scale", IDLE_T, 0.55, 0.55, 0.55, f"{gname}/id_s1", "linear"),
            kf(ns, "rotation", 0.0, 0.0, ang, 0.0, f"{gname}/id_r0", "linear"),
            kf(ns, "rotation", IDLE_T, 0.0, ang, 0.0, f"{gname}/id_r1", "linear"),
        ]
        d_open = min(0.6, layer_idx * 0.1)
        t_open[gname] = [
            kf(ns, "position", 0.0, 0.0, -6.0, 0.0, f"{gname}/op_p0", "linear"),
            kf(ns, "position", max(0.2, d_open), 0.0, -7.0, 0.0, f"{gname}/op_p1", "catmullrom"),
            kf(ns, "position", min(OPEN_T - 0.3, d_open + 1.2), sx * (rp0 + 4.0), y0 + 7.0, sz * (rp0 + 4.0), f"{gname}/op_p2", "catmullrom"),
            kf(ns, "position", OPEN_T, sx * rp0, y0, sz * rp0, f"{gname}/op_p3", "linear"),
            kf(ns, "scale", 0.0, 0.55, 0.55, 0.55, f"{gname}/op_s0", "linear"),
            kf(ns, "scale", OPEN_T, 1.32, 1.32, 1.32, f"{gname}/op_s1", "linear"),
            kf(ns, "rotation", 0.0, 0.0, ang, 0.0, f"{gname}/op_r0", "linear"),
            kf(ns, "rotation", OPEN_T, 0.0, ang, 0.0, f"{gname}/op_r1", "linear"),
        ]
        steps = 8
        t_act[gname] = (
            [
                kf(
                    ns,
                    "position",
                    ACT_T * s / steps,
                    sx * tab_r_push(ACT_T * s / steps),
                    tab_y(ACT_T * s / steps),
                    sz * tab_r_push(ACT_T * s / steps),
                    f"{gname}/ac_p{s}",
                    "catmullrom",
                )
                for s in range(steps + 1)
            ]
            + [
                kf(ns, "scale", 0.0, 1.32, 1.32, 1.32, f"{gname}/ac_s0", "linear"),
                kf(ns, "scale", ACT_T, 1.32, 1.32, 1.32, f"{gname}/ac_s1", "linear"),
            ]
            + [
                kf(ns, "rotation", 0.0, 0.0, tab_ry(0.0), 0.0, f"{gname}/ac_r0", "linear"),
                kf(ns, "rotation", ACT_T, 0.0, tab_ry(ACT_T), 0.0, f"{gname}/ac_r1", "linear"),
            ]
        )
        t_close[gname] = [
            kf(ns, "position", 0.0, sx * rp0, y0, sz * rp0, f"{gname}/cl_p0", "linear"),
            kf(ns, "position", 1.2, sx * (rp0 * 0.4), 5.0, sz * (rp0 * 0.4), f"{gname}/cl_p1", "catmullrom"),
            kf(ns, "position", CLOSE_T, 0.0, -6.0, 0.0, f"{gname}/cl_p2", "linear"),
            kf(ns, "scale", 0.0, 1.32, 1.32, 1.32, f"{gname}/cl_s0", "linear"),
            kf(ns, "scale", CLOSE_T, 0.55, 0.55, 0.55, f"{gname}/cl_s1", "linear"),
            kf(ns, "rotation", 0.0, 0.0, ang, 0.0, f"{gname}/cl_r0", "linear"),
            kf(ns, "rotation", CLOSE_T, 0.0, ang, 0.0, f"{gname}/cl_r1", "linear"),
        ]

    # 5) 檐角垂灯与流苏（idle 微风轻摆 -> active 上升气流大幅外扬！）
    for gname, layer_idx, k, ang in anim_groups["lanterns"]:
        s_dir = 1.0 if (k + layer_idx) % 2 == 0 else -1.0
        t_idle[gname] = [
            kf(ns, "rotation", 0.0, 0.0, ang, 0.0, f"{gname}/id0", "catmullrom"),
            kf(ns, "rotation", 1.5, 3.5 * s_dir, ang, 2.5 * s_dir, f"{gname}/id1", "catmullrom"),
            kf(ns, "rotation", 3.0, 0.0, ang, 0.0, f"{gname}/id2", "catmullrom"),
            kf(ns, "rotation", 4.5, -3.5 * s_dir, ang, -2.5 * s_dir, f"{gname}/id3", "catmullrom"),
            kf(ns, "rotation", IDLE_T, 0.0, ang, 0.0, f"{gname}/id4", "catmullrom"),
        ]
        t_open[gname] = [
            kf(ns, "rotation", 0.0, 0.0, ang, 0.0, f"{gname}/op0", "linear"),
            kf(ns, "rotation", OPEN_T, -24.0, ang, 0.0, f"{gname}/op1", "catmullrom"),
        ]
        t_act[gname] = [
            kf(ns, "rotation", 0.0, -24.0, ang, 0.0, f"{gname}/ac0", "catmullrom"),
            kf(ns, "rotation", 1.0, -32.0, ang, 8.0 * s_dir, f"{gname}/ac1", "catmullrom"),
            kf(ns, "rotation", 2.0, -22.0, ang, 0.0, f"{gname}/ac2", "catmullrom"),
            kf(ns, "rotation", 3.0, -32.0, ang, -8.0 * s_dir, f"{gname}/ac3", "catmullrom"),
            kf(ns, "rotation", ACT_T, -24.0, ang, 0.0, f"{gname}/ac4", "catmullrom"),
        ]
        t_close[gname] = [
            kf(ns, "rotation", 0.0, -24.0, ang, 0.0, f"{gname}/cl0", "linear"),
            kf(ns, "rotation", 1.6, 5.0, ang, 0.0, f"{gname}/cl1", "catmullrom"),
            kf(ns, "rotation", CLOSE_T, 0.0, ang, 0.0, f"{gname}/cl2", "linear"),
        ]

    # 6) 内饰中庭垂幡（idle 微拂 -> active 猎猎飞扬）
    for gname, layer_idx, q, ang in anim_groups["banners"]:
        t_idle[gname] = [
            kf(ns, "rotation", 0.0, 0.0, ang, 0.0, f"{gname}/id0", "catmullrom"),
            kf(ns, "rotation", 3.0, 3.0, ang, 0.0, f"{gname}/id1", "catmullrom"),
            kf(ns, "rotation", IDLE_T, 0.0, ang, 0.0, f"{gname}/id2", "catmullrom"),
        ]
        t_open[gname] = [
            kf(ns, "rotation", 0.0, 0.0, ang, 0.0, f"{gname}/op0", "linear"),
            kf(ns, "rotation", OPEN_T, 18.0, ang, 0.0, f"{gname}/op1", "catmullrom"),
        ]
        t_act[gname] = [
            kf(ns, "rotation", 0.0, 18.0, ang, 0.0, f"{gname}/ac0", "catmullrom"),
            kf(ns, "rotation", 1.0, 26.0, ang, 5.0, f"{gname}/ac1", "catmullrom"),
            kf(ns, "rotation", 2.0, 16.0, ang, 0.0, f"{gname}/ac2", "catmullrom"),
            kf(ns, "rotation", 3.0, 26.0, ang, -5.0, f"{gname}/ac3", "catmullrom"),
            kf(ns, "rotation", ACT_T, 18.0, ang, 0.0, f"{gname}/ac4", "catmullrom"),
        ]
        t_close[gname] = [
            kf(ns, "rotation", 0.0, 18.0, ang, 0.0, f"{gname}/cl0", "linear"),
            kf(ns, "rotation", CLOSE_T, 0.0, ang, 0.0, f"{gname}/cl1", "catmullrom"),
        ]

    # 7) 顶冠宝刹（idle 安稳微息 -> active 拔升 +28 单位悬跃脉动 + 庄严慢旋！）
    if anim_groups.get("crown_finial"):
        t_idle["crown_finial"] = [
            kf(ns, "position", 0.0, 0.0, 0.0, 0.0, "cr/id_p0", "catmullrom"),
            kf(ns, "position", 3.0, 0.0, 1.0, 0.0, "cr/id_p1", "catmullrom"),
            kf(ns, "position", IDLE_T, 0.0, 0.0, 0.0, "cr/id_p2", "catmullrom"),
            kf(ns, "rotation", 0.0, 0.0, 0.0, 0.0, "cr/id_r0", "linear"),
            kf(ns, "rotation", IDLE_T, 0.0, 0.0, 0.0, "cr/id_r1", "linear"),
        ]
        t_open["crown_finial"] = [
            kf(ns, "position", 0.0, 0.0, 0.0, 0.0, "cr/op_p0", "linear"),
            kf(ns, "position", 0.5, 0.0, -2.2, 0.0, "cr/op_p1", "catmullrom"),
            kf(ns, "position", 1.8, 0.0, 34.0, 0.0, "cr/op_p2", "catmullrom"),
            kf(ns, "position", OPEN_T, 0.0, 28.0, 0.0, "cr/op_p3", "linear"),
            kf(ns, "rotation", 0.0, 0.0, 0.0, 0.0, "cr/op_r0", "linear"),
            kf(ns, "rotation", OPEN_T, 0.0, 45.0, 0.0, "cr/op_r1", "linear"),
        ]
        t_act["crown_finial"] = [
            kf(ns, "position", 0.0, 0.0, 28.0, 0.0, "cr/ac_p0", "catmullrom"),
            kf(ns, "position", 1.0, 0.0, 36.0, 0.0, "cr/ac_p1", "catmullrom"),
            kf(ns, "position", 2.0, 0.0, 28.0, 0.0, "cr/ac_p2", "catmullrom"),
            kf(ns, "position", 3.0, 0.0, 22.0, 0.0, "cr/ac_p3", "catmullrom"),
            kf(ns, "position", ACT_T, 0.0, 28.0, 0.0, "cr/ac_p4", "catmullrom"),
            kf(ns, "rotation", 0.0, 0.0, 45.0, 0.0, "cr/ac_r0", "linear"),
            kf(ns, "rotation", ACT_T, 0.0, 405.0, 0.0, "cr/ac_r1", "linear"),
        ]
        t_close["crown_finial"] = [
            kf(ns, "position", 0.0, 0.0, 28.0, 0.0, "cr/cl_p0", "linear"),
            kf(ns, "position", 0.9, 0.0, 8.0, 0.0, "cr/cl_p1", "catmullrom"),
            kf(ns, "position", CLOSE_T, 0.0, 0.0, 0.0, "cr/cl_p2", "linear"),
            kf(ns, "rotation", 0.0, 0.0, 45.0, 0.0, "cr/cl_r0", "linear"),
            kf(ns, "rotation", CLOSE_T, 0.0, 0.0, 0.0, "cr/cl_r1", "linear"),
        ]

    return [
        {"name": "idle", "length": IDLE_T, "tracks": t_idle},
        {"name": "opening", "length": OPEN_T, "tracks": t_open},
        {"name": "active", "length": ACT_T, "tracks": t_act},
        {"name": "closing", "length": CLOSE_T, "tracks": t_close},
    ]


# =============================================================================
# 5. 单阶总装 + 净空/绕序自动校验
# =============================================================================
def build_tier(tier: int, uv: Dict[str, Tuple[int, int, int, int]]):
    spec = TIER_SPECS[tier]
    ns = f"wujinzang_t{tier}"
    m = ModelBuilder(spec["en"], ns, uv)

    anim_groups = {
        "lotus": [],
        "wings": [],
        "lanterns": [],
        "tablets": [],
        "banners": [],
        "core_orb": False,
        "crown_finial": False,
    }

    # 1. 中央核心玉座 + 金莲封匣
    add_core_lotus_vault(m, spec["core_lotus_scale"], anim_groups)

    # 2. 逐层环廊 + 台柱
    slots: List[Tuple[float, float, float]] = []
    pedestal_tops: List[Tuple[int, float, float, float]] = []  # (slot_id, x, top_y, z)
    slot_id = 0

    layers = spec["layers"]
    for li, lspec in enumerate(layers):
        add_ring_deck(
            m,
            li,
            lspec["y_floor"],
            lspec["r_inner"],
            lspec["r_outer"],
            lspec["sides"],
            include_inner_rail=tier < 2,
        )
        add_corner_eaves_and_pillars(
            m,
            li,
            lspec,
            layers[li - 1] if li > 0 else None,
            anim_groups,
        )

        # 四重对称展开每层错落台柱
        for q in range(4):
            base_deg = q * 90.0
            for a_off, r_off, h_off in zip(
                lspec["ped_angles"], lspec["ped_r_off"], lspec["ped_h_off"]
            ):
                ang = base_deg + a_off
                rad = math.radians(ang)
                r_u = (lspec["ped_r_base"] + r_off) * U
                px = math.sin(rad) * r_u
                pz = math.cos(rad) * r_u
                loc_pos, top_y = add_pedestal(m, slot_id, px, lspec["y_floor"], pz, h_off, ang)
                slots.append(loc_pos)
                pedestal_tops.append((slot_id, px, top_y, pz))
                slot_id += 1

    assert len(slots) == spec["expected_slots"], (
        f"T{tier} slot count mismatch: {len(slots)} != {spec['expected_slots']}"
    )

    # T2 起为多层楼阁补上真正连续的步行竖向交通与楼层围栏。
    if tier >= 2:
        add_spiral_stairs_and_rails(m, tier, layers)

    # 3. 顶冠攒尖金顶宝刹
    add_crown_finial(m, tier, spec, anim_groups)

    # 4. 四态动画
    clips = build_animations(ns, len(slots), anim_groups)
    return m, slots, clips, pedestal_tops


def verify_winding_and_clearance(
    tier: int,
    doc: dict,
    pedestal_tops: List[Tuple[int, float, float, float]],
) -> dict:
    """校验全模型零反转/零敞口，以及每座台柱正上方 >=2 格（32 单位）零侵入净空。"""
    # A. 绕序检查
    mesh_count = 0
    total_reversed = 0
    total_open = 0
    total_repaired_caps = 0
    for el in doc["elements"]:
        if el.get("type") == "mesh":
            mesh_count += 1
            _, rep = outward_mesh(el)
            total_reversed += rep.reversed_faces
            total_open += rep.open_components
            total_repaired_caps += rep.repaired_caps
            if rep.reversed_faces > 0 or rep.open_components > 0:
                raise AssertionError(
                    f"T{tier} mesh winding issue on {el.get('name')}: "
                    f"reversed={rep.reversed_faces}, open={rep.open_components}"
                )

    # B. 台柱正上方 >=2 格净空检查（排除台柱自身，检查其余全部静态元素面顶点/包围盒）
    faces = extract_scene_faces(doc, hide_preview=True)
    # 收集每个面的 AABB
    face_aabbs = []
    for verts, _ in faces:
        xs = [v[0] for v in verts]
        ys = [v[1] for v in verts]
        zs = [v[2] for v in verts]
        face_aabbs.append((min(xs), max(xs), min(ys), max(ys), min(zs), max(zs)))

    clr_r = 5.5   # 净空检测半宽（覆盖台盘宽度）
    clr_h = 32.0  # 2.0 格 = 32 模型单位
    intrusions = 0
    for sid, px, top_y, pz in pedestal_tops:
        y_lo = top_y + 0.5
        y_hi = top_y + clr_h
        for x0, x1, y0, y1, z0, z1 in face_aabbs:
            if y1 <= y_lo or y0 >= y_hi:
                continue
            if x1 <= px - clr_r or x0 >= px + clr_r:
                continue
            if z1 <= pz - clr_r or z0 >= pz + clr_r:
                continue
            intrusions += 1
            raise AssertionError(
                f"T{tier} clearance intrusion above pedestal {sid} at ({px:.1f},{top_y:.1f},{pz:.1f}): "
                f"face AABB=({x0:.1f}..{x1:.1f}, {y0:.1f}..{y1:.1f}, {z0:.1f}..{z1:.1f})"
            )

    return {
        "meshes_checked": mesh_count,
        "reversed_faces": total_reversed,
        "open_components": total_open,
        "repaired_caps": total_repaired_caps,
        "clearance_intrusions": intrusions,
    }


# =============================================================================
# 6. 动静对比渲染器（采样 active 关键姿态，直观核对 idle vs active 反差与内饰）
# =============================================================================
def sample_doc_at_clip(doc: dict, clip_name: str, sample_t: float) -> dict:
    """将指定 clip 在 sample_t 时刻的组变换烘焙到 doc 副本中，用于静态预览对比。"""
    import copy

    out = copy.deepcopy(doc)
    anim = next(a for a in out["animations"] if a["name"] == clip_name)
    animators = anim["animators"]

    # 建立 group name -> animator 映射
    by_name = {}
    for _, ad in animators.items():
        by_name[ad["name"]] = ad["keyframes"]

    def interp_channel(kfs, ch: str, default):
        pts = sorted(
            [k for k in kfs if k["channel"] == ch],
            key=lambda k: float(k["time"]),
        )
        if not pts:
            return default
        if sample_t <= float(pts[0]["time"]):
            dp = pts[0]["data_points"][0]
            return (float(dp["x"]), float(dp["y"]), float(dp["z"]))
        if sample_t >= float(pts[-1]["time"]):
            dp = pts[-1]["data_points"][0]
            return (float(dp["x"]), float(dp["y"]), float(dp["z"]))
        for i in range(len(pts) - 1):
            t0, t1 = float(pts[i]["time"]), float(pts[i + 1]["time"])
            if t0 <= sample_t <= t1:
                f = (sample_t - t0) / max(1e-6, t1 - t0)
                d0, d1 = pts[i]["data_points"][0], pts[i + 1]["data_points"][0]
                return (
                    float(d0["x"]) + (float(d1["x"]) - float(d0["x"])) * f,
                    float(d0["y"]) + (float(d1["y"]) - float(d0["y"])) * f,
                    float(d0["z"]) + (float(d1["z"]) - float(d0["z"])) * f,
                )
        return default

    # 建立 element uuid -> element
    el_map = {e["uuid"]: e for e in out["elements"]}

    def transform_element(el: dict, pivot, pos_off, rot_deg, scale_xyz):
        ox, oy, oz = pivot
        tx, ty, tz = pos_off
        sx, sy, sz = scale_xyz
        R = rot_matrix_zyx(rot_deg[0], rot_deg[1], rot_deg[2])

        def xform_pt(p):
            v = np.array([
                (p[0] - ox) * sx,
                (p[1] - oy) * sy,
                (p[2] - oz) * sz,
            ])
            v2 = R @ v
            return [float(v2[0] + ox + tx), float(v2[1] + oy + ty), float(v2[2] + oz + tz)]

        if el.get("type") == "mesh":
            for vid, vp in list(el["vertices"].items()):
                el["vertices"][vid] = xform_pt(vp)
        else:
            # cube: 先把自身转为绝对变换（仅简单叠加外层组变换）
            # 把 8 个角点变为 mesh 或近似平移旋转
            el_rot = el.get("rotation", [0.0, 0.0, 0.0])
            el_ori = el.get("origin", [(el["from"][0] + el["to"][0]) * 0.5,
                                       (el["from"][1] + el["to"][1]) * 0.5,
                                       (el["from"][2] + el["to"][2]) * 0.5])
            # 直接在 out 中对 cube 应用平移与组旋转（若组无复杂嵌套，转成 mesh 最精确）
            f0, t0 = el["from"], el["to"]
            corners = [
                [f0[0], f0[1], f0[2]], [t0[0], f0[1], f0[2]],
                [t0[0], t0[1], f0[2]], [f0[0], t0[1], f0[2]],
                [f0[0], f0[1], t0[2]], [t0[0], f0[1], t0[2]],
                [t0[0], t0[1], t0[2]], [f0[0], t0[1], t0[2]],
            ]
            R_el = rot_matrix_zyx(el_rot[0], el_rot[1], el_rot[2])
            ox0, oy0, oz0 = el_ori
            world_c = []
            for c in corners:
                v = R_el @ np.array([c[0] - ox0, c[1] - oy0, c[2] - oz0]) + np.array([ox0, oy0, oz0])
                world_c.append(xform_pt(v))
            # 替换成 mesh 以便 extract_scene_faces 精准渲染
            faces_spec = [
                ("north", [1, 0, 3, 2]),
                ("south", [4, 5, 6, 7]),
                ("west", [0, 4, 7, 3]),
                ("east", [5, 1, 2, 6]),
                ("up", [3, 7, 6, 2]),
                ("down", [4, 0, 1, 5]),
            ]
            verts_dict = {f"v{i}": world_c[i] for i in range(8)}
            faces_dict = {}
            for fn, idxs in faces_spec:
                uv_rect = el["faces"][fn]["uv"]
                u0, v0, u1, v1 = uv_rect
                faces_dict[fn] = {
                    "uv": {
                        f"v{idxs[0]}": [u0, v1],
                        f"v{idxs[1]}": [u1, v1],
                        f"v{idxs[2]}": [u1, v0],
                        f"v{idxs[3]}": [u0, v0],
                    },
                    "vertices": [f"v{i}" for i in idxs],
                    "texture": 0,
                }
            el["type"] = "mesh"
            el["vertices"] = verts_dict
            el["faces"] = faces_dict
            el["origin"] = [0.0, 0.0, 0.0]
            el["rotation"] = [0.0, 0.0, 0.0]
            el.pop("from", None)
            el.pop("to", None)

    for node in out["outliner"]:
        if not isinstance(node, dict):
            continue
        gname = node["name"]
        if gname not in by_name:
            continue
        kfs = by_name[gname]
        pivot = node.get("origin", [0.0, 0.0, 0.0])
        base_rot = node.get("rotation", [0.0, 0.0, 0.0])
        pos_off = interp_channel(kfs, "position", (0.0, 0.0, 0.0))
        rot_deg = interp_channel(kfs, "rotation", tuple(base_rot))
        scale_xyz = interp_channel(kfs, "scale", (1.0, 1.0, 1.0))
        for ch in node.get("children", []):
            if isinstance(ch, str) and ch in el_map:
                transform_element(el_map[ch], pivot, pos_off, rot_deg, scale_xyz)
        node["rotation"] = [0.0, 0.0, 0.0]

    return out


def render_anim_and_interior_sheet(doc_t5: dict, atlas_arr: np.ndarray, out_path: Path):
    """渲染 T5 的 idle vs active 动静对比 + 中庭内饰俯/仰视角 4 联图。"""
    doc_idle = sample_doc_at_clip(doc_t5, "idle", 0.0)
    doc_act = sample_doc_at_clip(doc_t5, "active", 1.0)

    faces_idle = extract_scene_faces(doc_idle, hide_preview=True)
    faces_act = extract_scene_faces(doc_act, hide_preview=True)

    bg = (16, 20, 30)
    im1 = render_view(faces_idle, atlas_arr, 640, 540, (0.0, 240.0, 0.0), 540.0, 35.0, 18.0, "T5 idle (Sealed Vault)", bg_rgb=bg)
    im2 = render_view(faces_act, atlas_arr, 640, 540, (0.0, 255.0, 0.0), 580.0, 35.0, 18.0, "T5 active t=1.0s (Unsealed Resonance)", bg_rgb=bg)
    im3 = render_view(faces_act, atlas_arr, 640, 540, (0.0, 35.0, 0.0), 150.0, 38.0, 30.0, "T5 Hall Interior & Bloomed Lotus Core", bg_rgb=bg)
    im4 = render_view(faces_act, atlas_arr, 640, 540, (0.0, 240.0, 0.0), 440.0, 0.0, 68.0, "T5 Top-Down Staggered Multi-Ring Plan", bg_rgb=bg)

    sheet = Image.new("RGB", (1280, 1080), bg)
    sheet.paste(im1, (0, 0))
    sheet.paste(im2, (640, 0))
    sheet.paste(im3, (0, 540))
    sheet.paste(im4, (640, 540))
    sheet.save(out_path)


# =============================================================================
# 7. 主入口：生成全部资产并校验
# =============================================================================
def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    atlas_img, uv = build_atlas()
    atlas_filename = "wujinzang_atlas.png"
    atlas_img.save(OUT_DIR / atlas_filename)

    buf = io.BytesIO()
    atlas_img.save(buf, format="PNG")
    atlas_b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    atlas_arr = np.array(atlas_img)

    docs = []
    all_stats = {}
    tier_titles = []
    slot_labels = []
    summary_report = {}

    for tier in range(6):
        m, slots, clips, ped_tops = build_tier(tier, uv)
        doc = make_bbmodel_doc(m, atlas_filename, atlas_b64, clips)

        # 校验绕序与 >=2 格净空
        check_res = verify_winding_and_clearance(tier, doc, ped_tops)

        # 写出 .bbmodel
        bb_path = OUT_DIR / f"wujinzang_tier_{tier}.bbmodel"
        bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

        stats = compute_stats(doc, slots)
        stats["winding_and_clearance"] = check_res
        stats["clips"] = {c["name"]: c["length"] for c in clips}
        all_stats[f"tier_{tier}"] = stats

        en_titles = [
            "T0 Jade Casket Dais",
            "T1 Octagonal Vault Pavilion",
            "T2 Double-Eave Treasure Pavilion",
            "T3 Triple-Tier Vault Tower",
            "T4 Multi-Ring Grand Pavilion",
            "T5 Sumeru Supreme Treasure Vault",
        ]
        title = f"{en_titles[tier]} ({len(slots)} slots)"
        tier_titles.append(title)
        slot_labels.append([f"{i}" for i in range(len(slots))])

        # 单阶 5 合 1 预览图
        render_5in1_sheet(
            doc,
            atlas_arr,
            stats,
            title,
            OUT_DIR / f"preview_tier_{tier}.png",
            bg_rgb=(16, 20, 30),
        )
        docs.append(doc)
        summary_report[f"T{tier}"] = {
            "name": TIER_SPECS[tier]["name"],
            "slots": len(slots),
            "faces": stats.get("faces", stats.get("total_faces")),
            "size_blocks": stats.get("size_blocks"),
            "winding_and_clearance": check_res,
        }
        print(
            f"[OK] T{tier} {TIER_SPECS[tier]['name']}: slots={len(slots)}, "
            f"size={stats.get('size_blocks')}, meshes={check_res['meshes_checked']}, "
            f"rev={check_res['reversed_faces']}, open={check_res['open_components']}, "
            f"clr_intrusions={check_res['clearance_intrusions']}"
        )

    # 全阶供位编号定位图（T0–T2 与 T3–T5 分两张，确保 6 阶全部清晰可见）
    render_slot_map(
        "Wujinzang Ritual T0-T2 Slot Map (4 / 8 / 16)",
        tier_titles[:3],
        slot_labels[:3],
        {f"tier_{i}": all_stats[f"tier_{i}"] for i in range(3)},
        OUT_DIR / "slot_map_t0_t2.png",
        core_color=(62, 208, 198),
        slot_color=(236, 190, 82),
    )
    render_slot_map(
        "Wujinzang Ritual T3-T5 Slot Map (32 / 64 / 128)",
        tier_titles[3:],
        slot_labels[3:],
        {f"tier_{i}": all_stats[f"tier_{i + 3}"] for i in range(3)},
        OUT_DIR / "slot_map_t3_t5.png",
        core_color=(62, 208, 198),
        slot_color=(236, 190, 82),
    )

    # 全阶并排对比
    build_lineup_and_preview(
        "wujinzang_lineup",
        "wujinzang",
        atlas_filename,
        docs,
        tier_titles,
        "Wujinzang Ritual T0-T5 Scale Lineup (Sumeru Treasure Vault)",
        atlas_arr,
        atlas_b64,
        OUT_DIR,
        bg_rgb=(16, 20, 30),
    )

    # T5 动静对比与内饰特写图
    render_anim_and_interior_sheet(docs[5], atlas_arr, OUT_DIR / "anim_compare_t5.png")

    # 保存统计 JSON
    (OUT_DIR / "stats.json").write_text(
        json.dumps(all_stats, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    print("[DONE] All T0–T5 models, atlas, previews, and assertions completed.")


if __name__ == "__main__":
    main()
