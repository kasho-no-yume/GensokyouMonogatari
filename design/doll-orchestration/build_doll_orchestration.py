#!/usr/bin/env python3
"""
七色人形操演阵 (gensokyou:doll_orchestration_circle) 模型生成器。

真实业务阶级与累计工位数（硬约束）：
- T3: 爱丽丝提线工房 (16 工位，单层马蹄形舞台)
- T4: 魔导傀儡剧场   (32 工位，16 一层池座 + 16 二层包厢回廊，双侧楼梯连通)
- T5: 七色大歌剧院   (64 工位，16 一层池座 + 24 二层包厢 + 24 三层画廊，两级双楼梯连通)

坐标系约定：16 模型单位 = 1 方块，Y 向上，+Z 为正面（南侧主入口），核心 Anchor 位于 (0, 0, 0)。
每个工位台体归入 `pedestal_body_<id>` 组，真实供物定位器归入 `slot_<id>` 组（静止零位移轨道）。
"""

from __future__ import annotations

import base64
import argparse
import io
import json
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

ROOT_DESIGN = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT_DESIGN))

from _bbmodel_kit import (
    ModelBuilder,
    build_lineup_and_preview,
    clamp_rgb,
    compute_stats,
    extract_scene_faces,
    hash2,
    kf,
    make_bbmodel_doc,
    make_sway_track,
    render_5in1_sheet,
    render_slot_map,
    render_view,
)
from _mesh_winding import outward_mesh
from architecture import add_connected_roof, add_stair_wing, audit_access, circle_route

OUT_DIR = Path(__file__).resolve().parent
NS = "doll_orchestration"
ATLAS_FILENAME = "doll_orchestration_atlas.png"
IDLE_LEN = 6.0

# 七色材质名（仅作为剧场视觉点缀，不限制任何工位任务种类）
SEVEN_SILKS = [
    "silk_red",
    "silk_orange",
    "silk_yellow",
    "silk_green",
    "silk_cyan",
    "silk_blue",
    "silk_violet",
]


# ---------------------------------------------------------------------------
# 1. 共享图集生成 (256x256 RGBA, 8x8 格，每格 32x32，UV 留 1px 边距防渗色)
# ---------------------------------------------------------------------------

def build_atlas() -> tuple[Image.Image, dict[str, tuple[int, int, int, int]]]:
    img = Image.new("RGBA", (256, 256), (0, 0, 0, 255))
    px = np.zeros((256, 256, 4), dtype=np.uint8)
    uv: dict[str, tuple[int, int, int, int]] = {}

    def tile_box(col: int, row: int) -> tuple[int, int, int, int]:
        x0, y0 = col * 32, row * 32
        return (x0, y0, x0 + 32, y0 + 32)

    def register(name: str, col: int, row: int, fn) -> None:
        x0, y0, x1, y1 = tile_box(col, row)
        for dy in range(32):
            for dx in range(32):
                r, g, b, a = fn(dx, dy)
                px[y0 + dy, x0 + dx] = (r, g, b, a)
        uv[name] = (x0 + 1, y0 + 1, x1 - 1, y1 - 1)

    # 灰泥白墙（柔和温润象牙白，避免斑驳噪点）
    def tex_plaster(x: int, y: int):
        n = (hash2(x, y, 1) - 0.5) * 5.5
        grain = math.sin(y * 0.35 + x * 0.12) * 2.0
        return clamp_rgb(245 + n + grain, 239 + n + grain, 228 + n + grain)

    # 欧式白墙胡桃木嵌框壁板
    def tex_plaster_panel(x: int, y: int):
        r, g, b, _ = tex_plaster(x, y)
        outer = (x < 2 or x > 29 or y < 2 or y > 29)
        molding = (x in (5, 26) and 5 <= y <= 26) or (y in (5, 26) and 5 <= x <= 26)
        if outer:
            return clamp_rgb(94, 62, 42)
        if molding:
            return clamp_rgb(r - 22, g - 24, b - 26)
        return (r, g, b, 255)

    # 深胡桃木
    def tex_walnut_dark(x: int, y: int):
        streak = math.sin(y * 0.55 + hash2(x // 2, y // 4, 3) * 3.0) * 10
        n = (hash2(x, y, 4) - 0.5) * 12
        plank = -12 if (x % 16 == 0) else 0
        return clamp_rgb(84 + streak + n + plank, 54 + streak * 0.7 + n + plank, 36 + streak * 0.5 + n + plank)

    # 暖胡桃木线脚
    def tex_walnut_trim(x: int, y: int):
        streak = math.sin(x * 0.6 + hash2(x // 4, y // 2, 5) * 2.5) * 9
        n = (hash2(x, y, 6) - 0.5) * 10
        bevel = 14 if y < 3 else (-14 if y > 28 else 0)
        return clamp_rgb(118 + streak + n + bevel, 78 + streak * 0.7 + n + bevel, 50 + streak * 0.5 + n + bevel)

    # 剧场橡木拼花地板
    def tex_oak_floor(x: int, y: int):
        plank_id = y // 8
        seam_x = (x + plank_id * 11) % 32 == 0
        seam_y = (y % 8 == 0)
        tone = (hash2(plank_id, 1, 7) - 0.5) * 18
        grain = math.sin(x * 0.35 + plank_id * 1.7) * 6 + (hash2(x, y, 8) - 0.5) * 8
        seam = -26 if (seam_x or seam_y) else 0
        return clamp_rgb(168 + tone + grain + seam, 126 + tone * 0.8 + grain + seam, 84 + tone * 0.6 + grain + seam)

    # 蓝绿青铜瓦顶（爱丽丝洋馆特色）
    def tex_teal_roof(x: int, y: int):
        row = y // 8
        col_off = (row % 2) * 4
        lx = (x + col_off) % 8
        ly = y % 8
        shingle_var = (hash2((x + col_off) // 8, row, 10) - 0.5) * 18
        edge = -24 if (ly == 7 or lx == 0) else (12 if ly == 0 else 0)
        patina = (hash2(x, y, 11) - 0.5) * 10
        return clamp_rgb(44 + shingle_var + edge + patina, 122 + shingle_var + edge + patina, 124 + shingle_var + edge + patina)

    # 深蓝绿屋脊瓦
    def tex_teal_ridge(x: int, y: int):
        rib = 14 if (x % 6 in (0, 1)) else -8
        n = (hash2(x, y, 12) - 0.5) * 10
        return clamp_rgb(32 + rib + n, 94 + rib + n, 102 + rib + n)

    # 暖金黄铜
    def tex_brass_gold(x: int, y: int):
        sheen = math.sin((x + y) * 0.22) * 16
        n = (hash2(x, y, 13) - 0.5) * 10
        rivet = -22 if (x in (3, 28) and y in (3, 28)) else 0
        return clamp_rgb(218 + sheen + n + rivet, 178 + sheen * 0.85 + n + rivet, 88 + sheen * 0.5 + n + rivet)

    # 暗古铜
    def tex_brass_dark(x: int, y: int):
        sheen = math.sin((x - y) * 0.2) * 12
        n = (hash2(x, y, 14) - 0.5) * 10
        return clamp_rgb(138 + sheen + n, 108 + sheen * 0.8 + n, 56 + sheen * 0.5 + n)

    # 剧场深酒红天鹅绒（帷幕/工位台垫）
    def tex_velvet_crimson(x: int, y: int):
        fold = math.sin(x * 0.55) * 18
        n = (hash2(x, y, 15) - 0.5) * 8
        trim = 36 if y in (29, 30) else 0
        if y in (29, 30):
            return clamp_rgb(212 + n, 174 + n, 82 + n)
        return clamp_rgb(142 + fold + n + trim, 32 + fold * 0.35 + n, 44 + fold * 0.4 + n)

    # 深宝蓝丝绒（工位台垫内衬）
    def tex_velvet_navy(x: int, y: int):
        fold = math.sin((x + y) * 0.3) * 10
        n = (hash2(x, y, 16) - 0.5) * 8
        border = (x in (2, 3, 28, 29) or y in (2, 3, 28, 29))
        if border:
            return clamp_rgb(216 + n, 178 + n, 86 + n)
        return clamp_rgb(38 + fold + n, 58 + fold + n, 112 + fold + n)

    # 暖米石基
    def tex_stone_base(x: int, y: int):
        bx = x // 16
        by = y // 8
        seam = (y % 8 == 0) or ((x + (by % 2) * 8) % 16 == 0)
        tone = (hash2(bx, by, 17) - 0.5) * 14
        n = (hash2(x, y, 18) - 0.5) * 12
        d = -26 if seam else 0
        return clamp_rgb(206 + tone + n + d, 198 + tone + n + d, 184 + tone + n + d)

    # 石阶踏面
    def tex_stone_step(x: int, y: int):
        stripe = -14 if (y % 8 == 7) else (8 if y % 8 == 0 else 0)
        n = (hash2(x, y, 19) - 0.5) * 10
        return clamp_rgb(220 + stripe + n, 214 + stripe + n, 202 + stripe + n)

    # 洋馆暖光格窗
    def tex_window_warm(x: int, y: int):
        frame = (x < 3 or x > 28 or y < 3 or y > 28 or x in (15, 16) or y in (15, 16))
        if frame:
            return clamp_rgb(78, 52, 36)
        glow = 18 * math.exp(-((x - 16) ** 2 + (y - 16) ** 2) / 180.0)
        n = (hash2(x, y, 20) - 0.5) * 8
        return clamp_rgb(248 + n, 216 + glow * 0.6 + n, 132 + glow + n)

    # 魔导乐谱羊皮纸
    def tex_parchment(x: int, y: int):
        n = (hash2(x, y, 21) - 0.5) * 10
        line = -42 if (y in (7, 11, 15, 19, 23) and 4 <= x <= 27) else 0
        note = -65 if (y in (9, 13, 17, 21) and x in (8, 13, 19, 24)) else 0
        return clamp_rgb(242 + n + line + note, 228 + n + line + note, 192 + n + line + note)

    # 魔导棱镜微光（核心徽记/吊灯心）
    def tex_magic_prism(x: int, y: int):
        t = (x + y) / 64.0
        r = 180 + 65 * math.sin(t * 6.283 + 0.0)
        g = 180 + 65 * math.sin(t * 6.283 + 2.09)
        b = 200 + 50 * math.sin(t * 6.283 + 4.18)
        return clamp_rgb(r, g, b)

    # 七色丝线绕轴纹理工厂
    def make_silk_tex(base_rgb: tuple[int, int, int], seed: int):
        br, bg, bb = base_rgb

        def _fn(x: int, y: int):
            thread = math.sin(y * 1.6 + (x % 3) * 0.3) * 18
            sheen = math.sin(x * 0.25) * 16
            n = (hash2(x, y, seed) - 0.5) * 8
            return clamp_rgb(br + thread + sheen + n, bg + thread + sheen + n, bb + thread + sheen + n)

        return _fn

    # 预览指令偶令牌木色
    def tex_preview_doll(x: int, y: int):
        n = (hash2(x, y, 40) - 0.5) * 10
        ribbon = (12 <= y <= 18)
        if ribbon:
            return clamp_rgb(212 + n, 64 + n, 82 + n)
        return clamp_rgb(244 + n, 232 + n, 206 + n)

    register("plaster_cream", 0, 0, tex_plaster)
    register("plaster_panel", 1, 0, tex_plaster_panel)
    register("walnut_dark", 2, 0, tex_walnut_dark)
    register("walnut_trim", 3, 0, tex_walnut_trim)
    register("oak_floor", 4, 0, tex_oak_floor)
    register("teal_roof", 5, 0, tex_teal_roof)
    register("teal_roof_ridge", 6, 0, tex_teal_ridge)
    register("brass_gold", 7, 0, tex_brass_gold)

    register("brass_dark", 0, 1, tex_brass_dark)
    register("velvet_crimson", 1, 1, tex_velvet_crimson)
    register("velvet_navy", 2, 1, tex_velvet_navy)
    register("stone_base", 3, 1, tex_stone_base)
    register("stone_step", 4, 1, tex_stone_step)
    register("window_warm", 5, 1, tex_window_warm)
    register("parchment", 6, 1, tex_parchment)
    register("magic_prism", 7, 1, tex_magic_prism)

    silk_palette = [
        ("silk_red", (214, 62, 68)),
        ("silk_orange", (232, 134, 52)),
        ("silk_yellow", (236, 206, 68)),
        ("silk_green", (66, 178, 96)),
        ("silk_cyan", (58, 192, 198)),
        ("silk_blue", (68, 112, 214)),
        ("silk_violet", (152, 86, 206)),
    ]
    for idx, (sname, rgb) in enumerate(silk_palette):
        register(sname, idx, 2, make_silk_tex(rgb, 30 + idx))

    register("preview_doll", 7, 2, tex_preview_doll)

    img = Image.fromarray(px, mode="RGBA")
    return img, uv


# ---------------------------------------------------------------------------
# 2. 通用建筑与工位构件辅助函数
# ---------------------------------------------------------------------------

def arc_pos(radius: float, deg: float) -> tuple[float, float]:
    """0° 为北 (-Z)，+90° 为东 (+X)，-90° 为西 (-X)，±180° 为南 (+Z 入口)。"""
    rad = math.radians(deg)
    return (radius * math.sin(rad), -radius * math.cos(rad))


def add_workstation(
    m: ModelBuilder,
    slot_id: int,
    x: float,
    floor_y: float,
    z: float,
    face_deg: float,
    accent_silk: str,
) -> tuple[float, float, float]:
    """
    构建单个真实人形工位台：
    - 台体完整归入 `pedestal_body_<slot_id>`（底座 + 立柱 + 金边八角托盘 + 侧丝结），
      不含远伸装饰与预览假物，导出单一完整长方体选中框。
    - 真实供物 locator 归入 `slot_<slot_id>`，位于盘顶上方 2 单位，另挂 `preview_item_<slot_id>`
      供五视图“满盘”对比（运行导出自动忽略）。
    返回 (x, slot_y, z) 作为定位坐标。
    """
    body_group = f"pedestal_body_{slot_id}"
    m.push_group(body_group, origin=(x, floor_y, z))

    # 切角石木底座 (y: 0..4)
    m.profile_mesh(
        f"ws_base_{slot_id}",
        (x, floor_y, z),
        sides=8,
        rings=[(0.0, 6.4), (2.2, 6.0), (4.0, 4.8)],
        materials=["stone_base", "walnut_dark"],
        caps=("stone_base", "walnut_dark"),
        phase_deg=22.5,
    )
    # 细腰车削胡桃木立柱 (y: 4..14)
    m.profile_mesh(
        f"ws_stem_{slot_id}",
        (x, floor_y + 4.0, z),
        sides=8,
        rings=[(0.0, 3.6), (2.5, 2.4), (5.5, 2.8), (8.0, 2.4), (10.0, 4.4)],
        materials=["walnut_dark", "walnut_trim", "walnut_dark", "brass_dark"],
        caps=("walnut_dark", "brass_dark"),
        phase_deg=22.5,
    )
    # 八角金边丝绒托盘 (y: 14..18)
    m.profile_mesh(
        f"ws_tray_{slot_id}",
        (x, floor_y + 14.0, z),
        sides=8,
        rings=[(0.0, 5.2), (2.0, 6.8), (4.0, 6.6)],
        materials=["brass_gold", "walnut_trim"],
        caps=("brass_dark", "velvet_navy"),
        phase_deg=22.5,
    )
    # 台侧精致小丝结标牌（不超出托盘外径，仅作工位工艺细节，不限定任务类型）
    rad = math.radians(face_deg)
    bx = x + 5.9 * math.sin(rad)
    bz = z - 5.9 * math.cos(rad)
    m.cube(
        f"ws_knot_{slot_id}",
        (bx, floor_y + 15.6, bz),
        (3.2, 2.0, 1.4),
        accent_silk,
        top_mat="brass_gold",
        bottom_mat="brass_dark",
        rotation=(0.0, -face_deg, 0.0),
    )
    m.pop_group()

    # 真实供物 locator 组（单独分组，静止零位移轨道）
    slot_y = floor_y + 20.0
    m.push_group(f"slot_{slot_id}", origin=(x, slot_y, z))
    # 预览用微缩人形剪影令牌（严格命名 preview_item_*，运行导出和 stats 自动排除）
    m.cube(
        f"preview_item_{slot_id}_body",
        (x, floor_y + 21.2, z),
        (3.6, 5.6, 2.4),
        "preview_doll",
        top_mat="brass_gold",
        bottom_mat="walnut_trim",
        rotation=(0.0, -face_deg, 0.0),
    )
    m.cube(
        f"preview_item_{slot_id}_head",
        (x, floor_y + 25.4, z),
        (2.8, 2.8, 2.8),
        "plaster_cream",
        top_mat=accent_silk,
        bottom_mat="plaster_cream",
        rotation=(0.0, -face_deg, 0.0),
    )
    m.pop_group()

    return (x, slot_y, z)


def add_core_lectern(m: ModelBuilder, tier: int, floor_y: float = 8.0) -> None:
    """中央操偶师指挥谱台（核心 Anchor (0,0,0) 正上方，正面 +Z 敞开可达）。"""
    m.push_group("core_lectern", origin=(0.0, floor_y, 0.0))

    # 中心八角礼台踏板
    base_r = {3: 15.0, 4: 18.0, 5: 22.0}[tier]
    m.profile_mesh(
        "core_dais",
        (0.0, floor_y, 0.0),
        sides=8,
        rings=[(0.0, base_r), (3.5, base_r - 1.5)],
        materials=["walnut_trim"],
        caps=("walnut_dark", "velvet_crimson"),
        phase_deg=22.5,
    )
    # 指挥台柱座
    m.profile_mesh(
        "core_pedestal",
        (0.0, floor_y + 3.5, -2.0),
        sides=8,
        rings=[(0.0, 7.2), (4.0, 5.0), (11.0, 5.4), (15.0, 7.6)],
        materials=["walnut_dark", "plaster_panel", "brass_gold"],
        caps=("walnut_dark", "walnut_trim"),
        phase_deg=22.5,
    )
    # 倾斜谱面与打开的魔导操演乐谱（面朝 +Z 玩家入口）
    m.cube(
        "core_desk_board",
        (0.0, floor_y + 20.0, -2.0),
        (15.0, 2.0, 11.0),
        "walnut_trim",
        top_mat="velvet_crimson",
        bottom_mat="walnut_dark",
        rotation=(22.0, 0.0, 0.0),
    )
    m.cube(
        "core_score_left",
        (-3.2, floor_y + 21.3, -1.6),
        (5.6, 0.8, 7.6),
        "parchment",
        top_mat="parchment",
        bottom_mat="walnut_dark",
        rotation=(22.0, 0.0, 4.0),
    )
    m.cube(
        "core_score_right",
        (3.2, floor_y + 21.3, -1.6),
        (5.6, 0.8, 7.6),
        "parchment",
        top_mat="parchment",
        bottom_mat="walnut_dark",
        rotation=(22.0, 0.0, -4.0),
    )
    # 后侧七色分线琴弦弓架（高阶更华丽）
    arch_h = {3: 14.0, 4: 18.0, 5: 22.0}[tier]
    for sx in (-6.5, 6.5):
        m.cube(
            f"core_harp_post_{'l' if sx < 0 else 'r'}",
            (sx, floor_y + 18.0 + arch_h * 0.5, -7.0),
            (1.8, arch_h, 1.8),
            "brass_gold",
            top_mat="brass_gold",
            bottom_mat="brass_dark",
        )
    m.cube(
        "core_harp_bar",
        (0.0, floor_y + 18.0 + arch_h, -7.0),
        (16.0, 2.0, 2.2),
        "brass_gold",
        top_mat="teal_roof_ridge",
        bottom_mat="brass_dark",
    )
    # 七根七色微小分线丝轴
    for i, silk in enumerate(SEVEN_SILKS):
        px = -5.4 + i * 1.8
        m.cube(
            f"core_silk_pin_{i}",
            (px, floor_y + 18.0 + arch_h * 0.52, -7.0),
            (0.7, arch_h - 3.0, 0.7),
            silk,
            top_mat="brass_gold",
            bottom_mat="brass_dark",
        )
    if tier >= 4:
        # 指挥台两侧暖黄小台灯
        for side, sx in (("l", -10.5), ("r", 10.5)):
            m.profile_mesh(
                f"core_lamp_stem_{side}",
                (sx, floor_y + 3.5, -3.0),
                sides=6,
                rings=[(0.0, 2.4), (10.0, 1.4), (14.0, 2.2)],
                materials=["brass_dark", "brass_gold"],
                caps=("brass_dark", "brass_gold"),
            )
            m.cube(
                f"core_lamp_glow_{side}",
                (sx, floor_y + 20.0, -3.0),
                (3.6, 4.4, 3.6),
                "window_warm",
                top_mat="teal_roof_ridge",
                bottom_mat="brass_gold",
            )
    if tier == 5:
        # T5 增设指挥台顶徽记光棱
        m.profile_mesh(
            "core_crest_prism",
            (0.0, floor_y + 19.5 + arch_h, -7.0),
            sides=6,
            rings=[(0.0, 0.6), (3.5, 3.2), (7.0, 0.6)],
            materials=["magic_prism", "magic_prism"],
            caps=("brass_gold", "brass_gold"),
        )

    m.pop_group()


def add_column(
    m: ModelBuilder,
    name: str,
    x: float,
    y0: float,
    z: float,
    height: float,
    radius: float = 4.2,
    plaster: bool = True,
) -> None:
    """欧式白墙胡桃木转角柱（底座 + 柱身 + 柱头）。"""
    m.profile_mesh(
        f"{name}_base",
        (x, y0, z),
        sides=8,
        rings=[(0.0, radius * 1.32), (3.5, radius * 1.18), (6.0, radius)],
        materials=["stone_base", "walnut_dark"],
        caps=("stone_base", "walnut_dark"),
        phase_deg=22.5,
    )
    shaft_h = max(8.0, height - 12.0)
    m.profile_mesh(
        f"{name}_shaft",
        (x, y0 + 6.0, z),
        sides=8,
        rings=[(0.0, radius), (shaft_h, radius * 0.94)],
        materials=["plaster_cream" if plaster else "walnut_dark"],
        caps=("walnut_dark", "walnut_dark"),
        phase_deg=22.5,
    )
    m.profile_mesh(
        f"{name}_cap",
        (x, y0 + 6.0 + shaft_h, z),
        sides=8,
        rings=[(0.0, radius * 0.94), (3.0, radius * 1.25), (6.0, radius * 1.38)],
        materials=["walnut_trim", "brass_gold"],
        caps=("walnut_dark", "walnut_trim"),
        phase_deg=22.5,
    )


def add_arc_balcony_ring(
    m: ModelBuilder,
    prefix: str,
    y_top: float,
    thickness: float,
    r_inner: float,
    r_outer: float,
    deg_start: float,
    deg_end: float,
    segments: int,
    rail_gap_ranges: list[tuple[float, float]],
    add_inner_rail: bool = True,
    add_outer_rail: bool = True,
) -> None:
    """
    用平滑分段扇形块构建环形马蹄回廊楼板、内沿黄铜栏杆与外沿栏杆（楼梯口自动让位）。
    """
    step = (deg_end - deg_start) / segments
    mid_r = 0.5 * (r_inner + r_outer)
    radial_w = r_outer - r_inner

    def in_gap(deg: float) -> bool:
        return any(a <= deg <= b for a, b in rail_gap_ranges)

    for i in range(segments):
        d0 = deg_start + i * step
        d1 = d0 + step
        dm = 0.5 * (d0 + d1)
        chord_outer = 2.0 * r_outer * math.sin(math.radians(abs(step) * 0.52)) + 2.0
        cx, cz = arc_pos(mid_r, dm)

        # 楼板主段
        m.cube(
            f"{prefix}_deck_{i}",
            (cx, y_top - thickness * 0.5, cz),
            (chord_outer, thickness, radial_w),
            "walnut_dark",
            top_mat="oak_floor",
            bottom_mat="plaster_panel",
            rotation=(0.0, -dm, 0.0),
        )
        # 内沿装饰檐线
        ix, iz = arc_pos(r_inner + 1.2, dm)
        chord_in = 2.0 * r_inner * math.sin(math.radians(abs(step) * 0.52)) + 1.6
        m.cube(
            f"{prefix}_in_trim_{i}",
            (ix, y_top - thickness * 0.5 - 1.2, iz),
            (chord_in, thickness + 2.4, 2.8),
            "brass_gold",
            top_mat="walnut_trim",
            bottom_mat="brass_dark",
            rotation=(0.0, -dm, 0.0),
        )

        # 内侧护栏（始终连续，保障走廊不跌落）
        if add_inner_rail:
            rx, rz = arc_pos(r_inner + 2.0, dm)
            m.cube(
                f"{prefix}_in_rail_top_{i}",
                (rx, y_top + 11.5, rz),
                (chord_in, 2.0, 2.2),
                "walnut_trim",
                top_mat="brass_gold",
                bottom_mat="walnut_dark",
                rotation=(0.0, -dm, 0.0),
            )
            m.cube(
                f"{prefix}_in_rail_mid_{i}",
                (rx, y_top + 6.0, rz),
                (chord_in, 1.4, 1.4),
                "brass_gold",
                top_mat="brass_gold",
                bottom_mat="brass_dark",
                rotation=(0.0, -dm, 0.0),
            )
            px, pz = arc_pos(r_inner + 2.0, d0)
            m.cube(
                f"{prefix}_in_post_{i}",
                (px, y_top + 6.0, pz),
                (2.2, 12.0, 2.2),
                "walnut_dark",
                top_mat="brass_gold",
                bottom_mat="walnut_dark",
                rotation=(0.0, -d0, 0.0),
            )

        # 外侧栏杆（楼梯出口处自动让位！）
        if add_outer_rail and not in_gap(dm):
            ox, oz = arc_pos(r_outer - 2.0, dm)
            m.cube(
                f"{prefix}_out_rail_{i}",
                (ox, y_top + 11.5, oz),
                (chord_outer * 0.96, 2.2, 2.4),
                "walnut_trim",
                top_mat="brass_gold",
                bottom_mat="walnut_dark",
                rotation=(0.0, -dm, 0.0),
            )
            if i % 2 == 0:
                opx, opz = arc_pos(r_outer - 2.0, d0)
                m.cube(
                    f"{prefix}_out_post_{i}",
                    (opx, y_top + 6.0, opz),
                    (2.6, 12.0, 2.6),
                    "walnut_dark",
                    top_mat="brass_gold",
                    bottom_mat="walnut_dark",
                    rotation=(0.0, -d0, 0.0),
                )


def add_spool_rack(
    m: ModelBuilder,
    tracks: dict[str, list[dict]],
    prefix: str,
    center: tuple[float, float, float],
    yaw_deg: float,
    scale: float = 1.0,
    phase_offset: int = 0,
) -> None:
    """
    一组七色绕线轴架：静态黄铜支架 + 7 只可独立往复卷线的七色线轴。
    绝非万向节自转，而是模拟织机/操偶丝线轻柔往复张弛。
    """
    cx, cy, cz = center
    rad = math.radians(yaw_deg)
    cos_y, sin_y = math.cos(rad), math.sin(rad)

    def local_to_world(lx: float, ly: float, lz: float) -> tuple[float, float, float]:
        wx = cx + lx * cos_y + lz * sin_y
        wz = cz - lx * sin_y + lz * cos_y
        return (wx, cy + ly, wz)

    rack_w = 48.0 * scale
    # 静态横梁与两端吊杆
    m.push_group(f"{prefix}_frame", origin=center)
    m.cube(
        f"{prefix}_rod",
        center,
        (rack_w + 6.0 * scale, 1.8 * scale, 1.8 * scale),
        "brass_dark",
        top_mat="brass_gold",
        bottom_mat="brass_dark",
        rotation=(0.0, yaw_deg, 0.0),
    )
    for tag, sx in (("l", -rack_w * 0.5), ("r", rack_w * 0.5)):
        px, py, pz = local_to_world(sx, 5.5 * scale, 0.0)
        m.cube(
            f"{prefix}_hanger_{tag}",
            (px, py, pz),
            (2.2 * scale, 11.0 * scale, 2.2 * scale),
            "brass_gold",
            top_mat="brass_gold",
            bottom_mat="brass_dark",
            rotation=(0.0, yaw_deg, 0.0),
        )
    m.pop_group()

    # 7 只独立七色线轴
    spacing = (rack_w - 6.0 * scale) / 6.0
    for i, silk in enumerate(SEVEN_SILKS):
        lx = -0.5 * (rack_w - 6.0 * scale) + i * spacing
        sx, sy, sz = local_to_world(lx, 0.0, 0.0)
        gname = f"{prefix}_spool_{i}"
        m.push_group(gname, origin=(sx, sy, sz))
        # 丝线卷筒
        m.cube(
            f"{gname}_core",
            (sx, sy, sz),
            (4.4 * scale, 5.4 * scale, 5.4 * scale),
            silk,
            top_mat=silk,
            bottom_mat=silk,
            rotation=(0.0, yaw_deg, 0.0),
        )
        # 左右木质线轴挡板
        for side, dl in (("a", -2.5 * scale), ("b", 2.5 * scale)):
            fx, fy, fz = local_to_world(lx + dl, 0.0, 0.0)
            m.cube(
                f"{gname}_flange_{side}",
                (fx, fy, fz),
                (0.9 * scale, 7.0 * scale, 7.0 * scale),
                "walnut_trim",
                top_mat="brass_gold",
                bottom_mat="walnut_dark",
                rotation=(0.0, yaw_deg, 0.0),
            )
        m.pop_group()

        # 轻柔往复卷绕动画（6.0s 周期无缝循环）
        amp = 22.0 if (i + phase_offset) % 2 == 0 else -22.0
        shift = ((i + phase_offset) % 7) * 0.25
        # 构造 0, 1.5, 3.0, 4.5, 6.0 的平滑往复（围绕局部轴）
        kfs = []
        for idx_t, t in enumerate((0.0, 1.5, 3.0, 4.5, 6.0)):
            val = amp * math.sin(2.0 * math.pi * (t / IDLE_LEN) + shift)
            if idx_t in (0, 4):
                val = amp * math.sin(shift)
            kfs.append(kf(NS, "rotation", t, val * cos_y, 0.0, -val * sin_y, f"{gname}/r{idx_t}", "catmullrom"))
        tracks[gname] = kfs


def add_marionette_cross(
    m: ModelBuilder,
    tracks: dict[str, list[dict]],
    name: str,
    anchor: tuple[float, float, float],
    silk_mat: str,
    scale: float = 1.0,
    phase_flip: bool = False,
) -> None:
    """
    悬吊式傀儡操偶十字木架（爱丽丝操演阵的灵魂动态装饰）：
    高悬于中庭穹梁下方，带 4 根极细彩丝垂穗，idle 时如轻风拂过般优雅倾摆。
    """
    ax, ay, az = anchor
    m.push_group(name, origin=anchor)
    # 悬吊细绳
    m.cube(
        f"{name}_cord",
        (ax, ay - 4.0 * scale, az),
        (0.7 * scale, 8.0 * scale, 0.7 * scale),
        "brass_gold",
        top_mat="brass_gold",
        bottom_mat="brass_gold",
    )
    # 十字木柄横纵两臂
    m.cube(
        f"{name}_bar_x",
        (ax, ay - 8.5 * scale, az),
        (12.0 * scale, 1.4 * scale, 1.6 * scale),
        "walnut_trim",
        top_mat="brass_gold",
        bottom_mat="walnut_dark",
    )
    m.cube(
        f"{name}_bar_z",
        (ax, ay - 8.5 * scale, az),
        (1.6 * scale, 1.4 * scale, 12.0 * scale),
        "walnut_trim",
        top_mat="brass_gold",
        bottom_mat="walnut_dark",
    )
    # 四端下垂七色细丝流苏（短而轻盈，绝不向下侵入工位净空）
    for idx, (dx, dz) in enumerate(((-5.2, 0.0), (5.2, 0.0), (0.0, -5.2), (0.0, 5.2))):
        m.cube(
            f"{name}_tassel_{idx}",
            (ax + dx * scale, ay - 13.0 * scale, az + dz * scale),
            (0.65 * scale, 8.2 * scale, 0.65 * scale),
            silk_mat,
            top_mat="brass_gold",
            bottom_mat=silk_mat,
        )
    m.pop_group()

    tracks[name] = make_sway_track(
        NS, name, IDLE_LEN, amp_x=6.5, amp_z=4.5, phase_flip=phase_flip
    )


def add_theater_lantern(
    m: ModelBuilder,
    tracks: dict[str, list[dict]],
    name: str,
    anchor: tuple[float, float, float],
    phase_flip: bool = False,
) -> None:
    """欧式洋馆垂吊暖灯。"""
    ax, ay, az = anchor
    m.push_group(name, origin=anchor)
    m.cube(f"{name}_chain", (ax, ay - 4.5, az), (0.8, 9.0, 0.8), "brass_dark")
    m.profile_mesh(
        f"{name}_cap",
        (ax, ay - 11.0, az),
        sides=6,
        rings=[(0.0, 3.4), (2.4, 1.4)],
        materials=["teal_roof_ridge"],
        caps=("brass_gold", "brass_gold"),
    )
    m.cube(
        f"{name}_glass",
        (ax, ay - 13.8, az),
        (4.2, 5.2, 4.2),
        "window_warm",
        top_mat="brass_gold",
        bottom_mat="brass_dark",
    )
    m.pop_group()
    tracks[name] = make_sway_track(NS, name, IDLE_LEN, amp_x=3.2, amp_z=2.6, phase_flip=phase_flip)


def add_wall_bay(
    m: ModelBuilder,
    name: str,
    radius: float,
    deg0: float,
    deg1: float,
    y0: float,
    height: float,
    with_window: bool = True,
    with_curtain: bool = False,
    openings: tuple[float, ...] = (),
) -> None:
    """在弧形外立面之间建立白墙木构墙段 + 暖黄洋馆拱窗 + 可选红丝绒剧场帷幕。"""
    for opening in openings:
        lo, hi = max(deg0, opening - 10.0), min(deg1, opening + 10.0)
        if lo >= hi:
            continue
        for tag, a0, a1 in (("left", deg0, lo), ("right", hi, deg1)):
            if a1 - a0 > 0.1:
                add_wall_bay(m, f"{name}_{tag}", radius, a0, a1, y0, height,
                             with_window, with_curtain)
        if height > 39.0:
            add_wall_bay(m, f"{name}_door_head", radius, lo, hi, y0 + 38.0,
                         height - 38.0, False, False)
        return
    dm = 0.5 * (deg0 + deg1)
    span_deg = abs(deg1 - deg0)
    width = 2.0 * radius * math.sin(math.radians(span_deg * 0.5)) - 2.0
    chord_radius = radius * math.cos(math.radians(span_deg * 0.5))
    cx, cz = arc_pos(chord_radius, dm)

    # 下部实墙裙板
    dado_h = min(14.0, height * 0.3)
    m.cube(
        f"{name}_dado",
        (cx, y0 + dado_h * 0.5, cz),
        (width, dado_h, 4.2),
        "plaster_panel",
        top_mat="walnut_trim",
        bottom_mat="stone_base",
        rotation=(0.0, -dm, 0.0),
    )
    # 上部白墙主面
    upper_h = height - dado_h
    m.cube(
        f"{name}_wall",
        (cx, y0 + dado_h + upper_h * 0.5, cz),
        (width, upper_h, 3.2),
        "plaster_cream",
        top_mat="walnut_dark",
        bottom_mat="walnut_trim",
        rotation=(0.0, -dm, 0.0),
    )
    # 欧式半木构深胡桃木中腰线
    m.cube(
        f"{name}_belt",
        (cx, y0 + dado_h + 1.0, cz),
        (width + 1.2, 2.4, 4.6),
        "walnut_dark",
        top_mat="walnut_trim",
        bottom_mat="walnut_dark",
        rotation=(0.0, -dm, 0.0),
    )
    # 顶横梁
    m.cube(
        f"{name}_lintel",
        (cx, y0 + height - 2.2, cz),
        (width + 3.0, 4.4, 5.2),
        "walnut_dark",
        top_mat="walnut_trim",
        bottom_mat="walnut_dark",
        rotation=(0.0, -dm, 0.0),
    )
    if with_window and width >= 18.0:
        wx, wz = arc_pos(chord_radius - 1.2, dm)
        win_w = min(width * 0.48, 16.0)
        win_h = min(upper_h * 0.62, 24.0)
        m.cube(
            f"{name}_win",
            (wx, y0 + dado_h + upper_h * 0.5, wz),
            (win_w, win_h, 2.0),
            "window_warm",
            top_mat="walnut_trim",
            bottom_mat="walnut_trim",
            rotation=(0.0, -dm, 0.0),
        )
    if with_curtain:
        vx, vz = arc_pos(chord_radius - 2.8, dm)
        m.cube(
            f"{name}_valance",
            (vx, y0 + height - 6.5, vz),
            (width * 0.92, 6.0, 2.2),
            "velvet_crimson",
            top_mat="brass_gold",
            bottom_mat="velvet_crimson",
            rotation=(0.0, -dm, 0.0),
        )


def add_static_slot_tracks(tracks: dict[str, list[dict]], slot_count: int) -> None:
    """所有真实供物 locator 保留零位移轨道（静止立于工位台上，不旋转晃动人形）。"""
    for i in range(slot_count):
        tracks[f"slot_{i}"] = [
            kf(NS, "position", 0.0, 0.0, 0.0, 0.0, f"slot_{i}/p0"),
            kf(NS, "position", IDLE_LEN, 0.0, 0.0, 0.0, f"slot_{i}/p1"),
        ]


# ---------------------------------------------------------------------------
# 3. T3：爱丽丝提线工房 (16 工位，占地 ~12x12 格)
# ---------------------------------------------------------------------------

def build_t3(uv: dict[str, tuple[int, int, int, int]]):
    m = ModelBuilder("doll_orchestration_t3", f"{NS}_t3", uv)
    tracks: dict[str, list[dict]] = {}
    slots: list[tuple[float, float, float]] = []

    # 1. 地基台座（八角切角白石地基 + 橡木舞台地板）
    m.push_group("stage_base", origin=(0.0, 0.0, 0.0))
    m.profile_mesh(
        "t3_plinth",
        (0.0, 0.0, 0.0),
        sides=8,
        rings=[(0.0, 92.0), (5.0, 90.0), (8.0, 86.0)],
        materials=["stone_base", "walnut_trim"],
        caps=("stone_base", "oak_floor"),
        phase_deg=22.5,
    )
    # 舞台中央镶嵌纹饰环
    m.profile_mesh(
        "t3_center_inlay",
        (0.0, 8.0, 0.0),
        sides=8,
        rings=[(0.0, 42.0), (0.6, 41.5)],
        materials=["brass_gold"],
        caps=("oak_floor", "oak_floor"),
        phase_deg=22.5,
    )
    # 南侧（+Z）主入口宽石阶（3 格宽 = 48 单位）
    m.sloped_ramp_mesh(
        "t3_front_stairs",
        (0.0, 0.0, 96.0),
        width=48.0,
        length=18.0,
        h_low=1.5,
        h_high=8.0,
        direction="+Z",
        top_mat="stone_step",
        side_mat="stone_base",
    )
    # 入口两侧低矮迎宾柱墩
    for side, sx in (("l", -26.0), ("r", 26.0)):
        m.cube(
            f"t3_entry_pier_{side}",
            (sx, 7.0, 92.0),
            (6.0, 14.0, 6.0),
            "stone_base",
            top_mat="brass_gold",
            bottom_mat="stone_base",
        )
    m.pop_group()

    # 2. 中央操偶师指挥案台
    add_core_lectern(m, tier=3, floor_y=8.0)

    # 3. 16 个真实人形工位（单层马蹄形舞台，R=66，跨 -148°..+148°，正面入口大开口）
    for i in range(16):
        deg = -148.0 + i * (296.0 / 15.0)
        wx, wz = arc_pos(66.0, deg)
        # 朝向中央舞台
        face_deg = deg + 180.0
        slots.append(add_workstation(m, i, wx, 8.0, wz, face_deg, SEVEN_SILKS[i % 7]))

    # 4. 北侧与东西两翼半围合白墙木构柱廊 + 蓝绿铜瓦半亭屋顶
    m.push_group("atelier_shell", origin=(0.0, 8.0, 0.0))
    col_degs = [-120.0, -72.0, -24.0, 24.0, 72.0, 120.0]
    col_r = 84.0
    eave_y = 76.0
    for idx, deg in enumerate(col_degs):
        cx, cz = arc_pos(col_r, deg)
        add_column(m, f"t3_col_{idx}", cx, 8.0, cz, height=eave_y - 8.0, radius=4.0, plaster=True)
    # 柱间欧式半高白墙与暖窗（后半圈 -120°..+120°）
    for idx in range(len(col_degs) - 1):
        add_wall_bay(
            m,
            f"t3_bay_{idx}",
            radius=col_r + 1.0,
            deg0=col_degs[idx],
            deg1=col_degs[idx + 1],
            y0=8.0,
            height=eave_y - 8.0,
            with_window=True,
            with_curtain=(idx in (1, 2, 3)),
        )
    # 连续的多边形坡屋面，从檐口共边过渡到采光鼓座与尖顶。
    t3_roof = add_connected_roof(
        m, "t3_roof", eave_y, outer_radius=96.0, inner_radius=44.0,
        angle_limit=135.0, sides=8, drum_height=12.0,
        crown_rings=[(0.0, 44.0), (12.0, 30.0), (24.0, 8.0), (30.0, 1.4)],
    )
    # 北侧山墙主横梁（用于挂七色线轴）
    m.cube(
        "t3_north_beam",
        (0.0, eave_y - 2.0, -56.0),
        (76.0, 4.2, 4.8),
        "walnut_dark",
        top_mat="brass_gold",
        bottom_mat="walnut_trim",
    )
    m.pop_group()

    # 5. 动态装饰：北梁七色绕线轴架 + 6 枚中庭傀儡操偶十字木架 + 2 盏入口暖灯
    add_spool_rack(m, tracks, "t3_main_spools", (0.0, eave_y - 10.0, -54.0), yaw_deg=0.0, scale=1.05, phase_offset=0)
    for i in range(6):
        deg = -100.0 + i * 40.0
        mx, mz = arc_pos(38.0, deg)
        add_marionette_cross(
            m,
            tracks,
            f"t3_cross_{i}",
            (mx, eave_y + 10.0, mz),
            SEVEN_SILKS[i % 7],
            scale=0.95,
            phase_flip=(i % 2 == 1),
        )
    for side, deg in (("l", -116.0), ("r", 116.0)):
        lx, lz = arc_pos(74.0, deg)
        add_theater_lantern(m, tracks, f"t3_lantern_{side}", (lx, eave_y - 2.0, lz), phase_flip=(side == "r"))

    add_static_slot_tracks(tracks, len(slots))
    clips = [{"name": "idle", "length": IDLE_LEN, "tracks": tracks}]
    t3_access = [circle_route("t3/complete_ground_aisle", 50.0, -148.0, 148.0, 8.0)]
    return m, slots, clips, t3_access, [t3_roof]


# ---------------------------------------------------------------------------
# 4. T4：魔导傀儡剧场 (32 工位：一层 16 + 二层 16，双侧楼梯连通，占地约 18x17 格)
# ---------------------------------------------------------------------------

def build_t4(uv: dict[str, tuple[int, int, int, int]]):
    m = ModelBuilder("doll_orchestration_t4", f"{NS}_t4", uv)
    tracks: dict[str, list[dict]] = {}
    slots: list[tuple[float, float, float]] = []

    y1 = 8.0
    y2 = 64.0  # 一层到二层高差 56 单位 = 3.5 格（底层净空 3 格不碰头）
    eave_y = 128.0

    # 1. 剧场底座与南向宽门廊石阶
    m.push_group("stage_base", origin=(0.0, 0.0, 0.0))
    m.profile_mesh(
        "t4_plinth",
        (0.0, 0.0, 0.0),
        sides=8,
        rings=[(0.0, 132.0), (5.0, 130.0), (8.0, 126.0)],
        materials=["stone_base", "walnut_trim"],
        caps=("stone_base", "oak_floor"),
        phase_deg=22.5,
    )
    m.profile_mesh(
        "t4_stage_inlay",
        (0.0, y1, 0.0),
        sides=8,
        rings=[(0.0, 48.0), (0.6, 47.2)],
        materials=["brass_gold"],
        caps=("oak_floor", "oak_floor"),
        phase_deg=22.5,
    )
    m.sloped_ramp_mesh(
        "t4_front_stairs",
        (0.0, 0.0, 128.0),
        width=64.0,
        length=20.0,
        h_low=1.5,
        h_high=8.0,
        direction="+Z",
        top_mat="stone_step",
        side_mat="stone_base",
    )
    # 入口双门柱与小蓝绿门檐
    for side, sx in (("l", -34.0), ("r", 34.0)):
        add_column(m, f"t4_portico_col_{side}", sx, y1, 114.0, height=52.0, radius=4.2, plaster=True)
    m.cube(
        "t4_portico_lintel",
        (0.0, y1 + 54.0, 114.0),
        (78.0, 5.5, 10.0),
        "walnut_dark",
        top_mat="teal_roof_ridge",
        bottom_mat="brass_gold",
    )
    m.cube(
        "t4_portico_roof",
        (0.0, y1 + 61.0, 115.0),
        (84.0, 4.0, 22.0),
        "teal_roof",
        top_mat="teal_roof",
        bottom_mat="walnut_dark",
        rotation=(18.0, 0.0, 0.0),
    )
    m.pop_group()

    # 2. 中央操偶大师指挥台
    add_core_lectern(m, tier=4, floor_y=y1)

    # 3. 一层池座 16 工位 (slot_0..15, R=64, -145°..+145°)
    for i in range(16):
        deg = -145.0 + i * (290.0 / 15.0)
        wx, wz = arc_pos(64.0, deg)
        slots.append(add_workstation(m, i, wx, y1, wz, deg + 180.0, SEVEN_SILKS[i % 7]))

    # 4. 二层包厢回廊 (Y=64) 与左右双侧可达宽楼梯
    m.push_group("balcony_l2", origin=(0.0, y2, 0.0))
    # 楼梯在东西 ±90° 通过水平桥道汇入二层，外侧栏杆对应让位。
    add_arc_balcony_ring(
        m,
        "t4_l2",
        y_top=y2,
        thickness=6.0,
        r_inner=78.0,
        r_outer=114.0,
        deg_start=-142.0,
        deg_end=142.0,
        segments=24,
        rail_gap_ranges=[(-108.0, -72.0), (72.0, 108.0)],
        add_inner_rail=True,
        add_outer_rail=True,
    )
    # 回廊内圈支撑柱（避开一层工位）
    for idx, deg in enumerate((-135.0, -90.0, -45.0, 0.0, 45.0, 90.0, 135.0)):
        px, pz = arc_pos(94.0, deg)
        add_column(m, f"t4_l2_undercol_{idx}", px, y1, pz, height=y2 - y1 - 6.0, radius=3.4, plaster=False)
    m.pop_group()

    # 东西两翼弧形楼梯稍后与转向平台、墙洞和桥道成套建立。

    # 5. 二层包厢 16 工位 (slot_16..31, R=106，±90° 入廊口避让工位)
    t4_l2_angles = ([-125.0 + i * 15.0 for i in range(2)]
                    + [-70.0 + i * (140.0 / 11.0) for i in range(12)]
                    + [110.0 + i * 15.0 for i in range(2)])
    for j, deg in enumerate(t4_l2_angles):
        wx, wz = arc_pos(106.0, deg)
        slots.append(add_workstation(m, 16 + j, wx, y2, wz, deg + 180.0, SEVEN_SILKS[(16 + j) % 7]))

    # 6. 剧场双层白墙外立面 + 蓝绿青铜瓦大屋顶
    m.push_group("theater_shell", origin=(0.0, y1, 0.0))
    wall_degs = [-135.0, -90.0, -45.0, 0.0, 45.0, 90.0, 135.0]
    wall_r = 124.0
    for idx, deg in enumerate(wall_degs):
        if abs(abs(deg) - 90.0) < 1.0:  # 楼梯门洞处不设墙柱
            continue
        front = abs(deg) == 135.0
        column_r = 112.0 if front else wall_r
        cx, cz = arc_pos(column_r, deg)
        add_column(m, f"t4_wall_col_{idx}", cx, y1, cz,
                   height=eave_y - y1 + (4.3 if front else 0.0), radius=4.6, plaster=True)
    # 一层外墙保留原来的后半四段，前侧开放。
    for idx in (1, 2, 3, 4):
        add_wall_bay(
            m, f"t4_l1_wall_{idx}", wall_r + 1.0, wall_degs[idx], wall_degs[idx + 1],
            y0=y1, height=y2 - y1 - 4.0, with_window=True, with_curtain=False,
        )
    # 二层剧场包厢外墙与深红天鹅绒帷幕（避开楼梯登入口）
    for idx in (1, 2, 3, 4):
        add_wall_bay(
            m, f"t4_l2_wall_{idx}", wall_r + 1.0, wall_degs[idx], wall_degs[idx + 1],
            y0=y2, height=eave_y - y2, with_window=True, with_curtain=True,
            openings=(-90.0, 90.0),
        )
    t4_roof = add_connected_roof(
        m, "t4_roof", eave_y, outer_radius=132.0, inner_radius=56.0,
        angle_limit=135.0, sides=8, drum_height=14.0,
        crown_rings=[(0.0, 56.0), (18.0, 32.0), (32.0, 8.0), (42.0, 1.5)],
    )
    m.pop_group()

    t4_access = []
    for side, sign in (("west", -1), ("east", 1)):
        t4_access.extend(add_stair_wing(m, f"t4_stair_{side}", sign, 132.0,
                                        [y1, y2], [80.0, 90.0]))
        t4_access.append(circle_route(f"t4_stair_{side}/ground_approach", 80.0,
                                      sign * 180.0, sign * 150.0, y1))
        t4_access.append(circle_route(f"t4_stair_{side}/upper_gallery_aisle", 90.0,
                                      sign * 90.0, sign * 136.0, y2))

    # 7. 动态装饰：左右双排 14 只七色线轴 + 8 枚中庭傀儡操偶十字木架 + 4 盏剧场暖灯
    add_spool_rack(m, tracks, "t4_spools_w", (-36.0, eave_y - 4.0, -64.0), yaw_deg=24.0, scale=1.0, phase_offset=0)
    add_spool_rack(m, tracks, "t4_spools_e", (36.0, eave_y - 4.0, -64.0), yaw_deg=-24.0, scale=1.0, phase_offset=3)
    for i in range(8):
        deg = -126.0 + i * 36.0
        mx, mz = arc_pos(46.0, deg)
        add_marionette_cross(
            m, tracks, f"t4_cross_{i}", (mx, eave_y + 12.0, mz),
            SEVEN_SILKS[i % 7], scale=1.05, phase_flip=(i % 2 == 1),
        )
    for i, deg in enumerate((-120.0, -40.0, 40.0, 120.0)):
        lx, lz = arc_pos(78.0, deg)
        add_theater_lantern(m, tracks, f"t4_lantern_{i}", (lx, eave_y - 6.0, lz), phase_flip=(i % 2 == 1))

    add_static_slot_tracks(tracks, len(slots))
    clips = [{"name": "idle", "length": IDLE_LEN, "tracks": tracks}]
    t4_access.append(circle_route("t4/complete_upper_gallery", 90.0, -136.0, 136.0, y2))
    t4_access.append(circle_route("t4/complete_ground_aisle", 80.0, -150.0, 150.0, y1))
    return m, slots, clips, t4_access, [t4_roof]


# ---------------------------------------------------------------------------
# 5. T5：七色大歌剧院 (64 工位：16 一层 + 24 二层 + 24 三层，外梯适度放宽)
# ---------------------------------------------------------------------------

def build_t5(uv: dict[str, tuple[int, int, int, int]]):
    m = ModelBuilder("doll_orchestration_t5", f"{NS}_t5", uv)
    tracks: dict[str, list[dict]] = {}
    slots: list[tuple[float, float, float]] = []

    y1 = 8.0
    y2 = 64.0   # 二层包厢 (+56 单位 = 3.5 格)
    y3 = 120.0  # 三层画廊 (+56 单位 = 3.5 格)
    eave_y = 186.0

    # 1. 保留歌剧院基台与南向正门楼；外侧弧梯为通行适度扩展轮廓。
    m.push_group("stage_base", origin=(0.0, 0.0, 0.0))
    m.profile_mesh(
        "t5_plinth",
        (0.0, 0.0, 0.0),
        sides=8,
        rings=[(0.0, 146.0), (5.0, 144.0), (8.0, 140.0)],
        materials=["stone_base", "walnut_trim"],
        caps=("stone_base", "oak_floor"),
        phase_deg=22.5,
    )
    m.profile_mesh(
        "t5_stage_inlay",
        (0.0, y1, 0.0),
        sides=8,
        rings=[(0.0, 50.0), (0.6, 49.0)],
        materials=["brass_gold"],
        caps=("oak_floor", "oak_floor"),
        phase_deg=22.5,
    )
    # 南侧 5 格宽仪仗石阶
    m.sloped_ramp_mesh(
        "t5_front_stairs",
        (0.0, 0.0, 148.0),
        width=76.0,
        length=18.0,
        h_low=1.5,
        h_high=8.0,
        direction="+Z",
        top_mat="stone_step",
        side_mat="stone_base",
    )
    # 歌剧院南正门四柱门楼 + 爱丽丝三角山花与七色魔导徽记
    for idx, sx in enumerate((-42.0, -20.0, 20.0, 42.0)):
        add_column(m, f"t5_facade_col_{idx}", sx, y1, 134.0, height=62.0, radius=4.2, plaster=True)
    m.cube(
        "t5_facade_entablature",
        (0.0, y1 + 65.0, 134.0),
        (96.0, 7.0, 12.0),
        "plaster_panel",
        top_mat="brass_gold",
        bottom_mat="walnut_dark",
    )
    # 门楼三角山花与蓝绿斜檐
    for side, sx, rz in (("l", -25.0, 22.0), ("r", 25.0, -22.0)):
        m.cube(
            f"t5_pediment_roof_{side}",
            (sx, y1 + 78.5, 134.0),
            (55.0, 4.4, 18.0),
            "teal_roof",
            top_mat="teal_roof",
            bottom_mat="walnut_dark",
            rotation=(0.0, 0.0, rz),
        )
    m.profile_mesh(
        "t5_pediment_crest",
        (0.0, y1 + 73.5, 139.0),
        sides=6,
        rings=[(0.0, 1.0), (5.0, 6.0), (10.0, 1.0)],
        materials=["magic_prism", "magic_prism"],
        caps=("brass_gold", "brass_gold"),
    )
    m.pop_group()

    # 2. 中央七色大指挥台
    add_core_lectern(m, tier=5, floor_y=y1)

    # 3. 一层池座 16 工位 (slot_0..15, R=64, -145°..+145°)
    for i in range(16):
        deg = -145.0 + i * (290.0 / 15.0)
        wx, wz = arc_pos(64.0, deg)
        slots.append(add_workstation(m, i, wx, y1, wz, deg + 180.0, SEVEN_SILKS[i % 7]))

    # 4. 二层贵族包厢回廊 (Y=64) + 东西两侧一层→二层宽体楼梯
    m.push_group("balcony_l2", origin=(0.0, y2, 0.0))
    add_arc_balcony_ring(
        m,
        "t5_l2",
        y_top=y2,
        thickness=6.0,
        r_inner=80.0,
        r_outer=130.0,
        deg_start=-146.0,
        deg_end=146.0,
        segments=28,
        rail_gap_ranges=[(-108.0, -72.0), (72.0, 108.0)],
        add_inner_rail=True,
        add_outer_rail=True,
    )
    for idx, deg in enumerate((-140.0, -100.0, -60.0, -20.0, 20.0, 60.0, 100.0, 140.0)):
        px, pz = arc_pos(94.0, deg)
        add_column(m, f"t5_l2_undercol_{idx}", px, y1, pz, height=y2 - y1 - 6.0, radius=3.5, plaster=False)
    m.pop_group()

    # 5. 二层贵族包厢 24 工位；楼梯门洞处留出两道无工位径向通道。
    t5_l2_angles = ([-142.0 + i * (34.0 / 3.0) for i in range(4)]
                    + [-72.0 + i * (144.0 / 15.0) for i in range(16)]
                    + [108.0 + i * (34.0 / 3.0) for i in range(4)])
    for j, deg in enumerate(t5_l2_angles):
        wx, wz = arc_pos(120.0, deg)
        slots.append(add_workstation(m, 16 + j, wx, y2, wz, deg + 180.0, SEVEN_SILKS[(16 + j) % 7]))

    # 6. 三层天穹操偶画廊 (Y=120) + 西北/东北二层→三层双侧宽体楼梯
    m.push_group("balcony_l3", origin=(0.0, y3, 0.0))
    add_arc_balcony_ring(
        m,
        "t5_l3",
        y_top=y3,
        thickness=6.0,
        r_inner=96.0,
        r_outer=140.0,
        deg_start=-146.0,
        deg_end=146.0,
        segments=28,
        rail_gap_ranges=[(-54.0, -30.0), (30.0, 54.0)],
        add_inner_rail=True,
        add_outer_rail=True,
    )
    for idx, deg in enumerate((-140.0, -100.0, -60.0, -20.0, 20.0, 60.0, 100.0, 140.0)):
        px, pz = arc_pos(108.0, deg)
        add_column(m, f"t5_l3_undercol_{idx}", px, y2, pz, height=y3 - y2 - 6.0, radius=3.5, plaster=False)
    m.pop_group()

    t5_access = []
    for side, sign in (("west", -1), ("east", 1)):
        t5_access.extend(add_stair_wing(m, f"t5_stair_{side}", sign, 164.0,
                                        [y1, y2, y3], [80.0, 92.0, 108.0]))
        t5_access.append(circle_route(f"t5_stair_{side}/ground_approach", 80.0,
                                      sign * 180.0, sign * 150.0, y1))
        t5_access.append(circle_route(f"t5_stair_{side}/second_floor_aisle", 92.0,
                                      sign * 90.0, sign * 140.0, y2))
        t5_access.append(circle_route(f"t5_stair_{side}/third_floor_aisle", 108.0,
                                      sign * 42.0, sign * 140.0, y3))

    # 7. 三层天穹画廊；双侧楼梯门洞对应处避让工位，其余 24 台按原槽 ID 保持。
    t5_l3_angles = ([-142.0 + i * (85.0 / 8.0) for i in range(9)]
                    + [-27.0 + i * (54.0 / 5.0) for i in range(6)]
                    + [57.0 + i * (85.0 / 8.0) for i in range(9)])
    for k, deg in enumerate(t5_l3_angles):
        wx, wz = arc_pos(126.0, deg)
        slots.append(add_workstation(m, 40 + k, wx, y3, wz, deg + 180.0, SEVEN_SILKS[(40 + k) % 7]))

    # 8. 歌剧院三段式宏伟外立面 + 共边蓝绿铜瓦大穹顶与采光灯楼
    m.push_group("opera_shell", origin=(0.0, y1, 0.0))
    wall_degs = [-140.0, -105.0, -70.0, -35.0, 0.0, 35.0, 70.0, 105.0, 140.0]
    wall_r = 142.0
    for idx, deg in enumerate(wall_degs):
        column_deg = math.copysign(135.0, deg) if abs(deg) == 140.0 else deg
        cx, cz = arc_pos(wall_r, column_deg)
        add_column(m, f"t5_outer_col_{idx}", cx, y1, cz, height=eave_y - y1, radius=4.8, plaster=True)
    # 后半弧三层外墙与暖光拱窗 + 红丝绒歌剧大幕
    for idx in (2, 3, 4, 5):
        add_wall_bay(m, f"t5_w1_{idx}", wall_r + 1.0, wall_degs[idx], wall_degs[idx + 1], y1, y2 - y1 - 4.0, True, False)
        add_wall_bay(m, f"t5_w2_{idx}", wall_r + 1.0, wall_degs[idx], wall_degs[idx + 1], y2, y3 - y2 - 4.0, True, True, openings=(-90.0, 90.0))
        add_wall_bay(m, f"t5_w3_{idx}", wall_r + 1.0, wall_degs[idx], wall_degs[idx + 1], y3, eave_y - y3, True, True, openings=(-42.0, 42.0))

    t5_roof = add_connected_roof(
        m, "t5_roof", eave_y, outer_radius=160.0, inner_radius=82.0,
        angle_limit=135.0, sides=8, drum_height=14.0,
        crown_rings=[(0.0, 82.0), (14.0, 68.0), (26.0, 44.0), (34.0, 18.0),
                     (44.0, 16.0), (56.0, 4.0), (66.0, 1.2)],
        crown_materials=["teal_roof", "teal_roof", "teal_roof_ridge", "window_warm", "teal_roof", "brass_gold"],
    )
    m.pop_group()

    # 9. 动态装饰：7 组放射状七色大型织机线轴架 + 12 枚傀儡操偶十字吊架 + 中央歌剧院七色华盖主吊灯
    for g_idx in range(7):
        deg = -108.0 + g_idx * 36.0
        sx, sz = arc_pos(80.0, deg)
        add_spool_rack(
            m, tracks, f"t5_spool_rack_{g_idx}", (sx, eave_y - 2.0, sz),
            yaw_deg=-deg, scale=0.88, phase_offset=g_idx,
        )

    for i in range(12):
        deg = -132.0 + i * 24.0
        mx, mz = arc_pos(54.0, deg)
        add_marionette_cross(
            m, tracks, f"t5_cross_{i}", (mx, eave_y - 10.0, mz),
            SEVEN_SILKS[i % 7], scale=1.1, phase_flip=(i % 2 == 1),
        )

    # 中央歌剧院七色丝绸华盖主吊灯（高悬于 Y=190，柔和呼吸起伏，不搞万向节旋转）
    ch_name = "t5_grand_chandelier"
    ch_y = eave_y + 10.0
    m.push_group(ch_name, origin=(0.0, ch_y, -10.0))
    m.cube("t5_ch_rod", (0.0, ch_y + 12.0, -10.0), (2.4, 24.0, 2.4), "brass_gold")
    m.profile_mesh(
        "t5_ch_canopy",
        (0.0, ch_y - 4.0, -10.0),
        sides=12,
        rings=[(0.0, 26.0), (6.0, 18.0), (10.0, 4.0)],
        materials=["velvet_crimson", "brass_gold"],
        caps=("brass_gold", "brass_gold"),
        phase_deg=15.0,
    )
    m.profile_mesh(
        "t5_ch_core",
        (0.0, ch_y - 16.0, -10.0),
        sides=6,
        rings=[(0.0, 1.4), (6.0, 7.2), (12.0, 1.4)],
        materials=["magic_prism", "magic_prism"],
        caps=("brass_gold", "brass_gold"),
    )
    # 7 盏七色棱镜垂灯绕吊灯一圈
    for i, silk in enumerate(SEVEN_SILKS):
        ang = math.radians(i * (360.0 / 7.0))
        lx = 22.0 * math.sin(ang)
        lz = -10.0 - 22.0 * math.cos(ang)
        m.cube(f"t5_ch_drop_{i}", (lx, ch_y - 9.0, lz), (1.0, 10.0, 1.0), silk)
        m.cube(f"t5_ch_orb_{i}", (lx, ch_y - 15.5, lz), (3.8, 4.6, 3.8), "window_warm", top_mat=silk, bottom_mat="brass_gold")
    m.pop_group()

    tracks[ch_name] = [
        kf(NS, "position", 0.0, 0.0, 0.0, 0.0, f"{ch_name}/p0", "catmullrom"),
        kf(NS, "position", 1.5, 0.0, 1.6, 0.0, f"{ch_name}/p1", "catmullrom"),
        kf(NS, "position", 3.0, 0.0, 0.0, 0.0, f"{ch_name}/p2", "catmullrom"),
        kf(NS, "position", 4.5, 0.0, -1.6, 0.0, f"{ch_name}/p3", "catmullrom"),
        kf(NS, "position", 6.0, 0.0, 0.0, 0.0, f"{ch_name}/p4", "catmullrom"),
    ]

    add_static_slot_tracks(tracks, len(slots))
    clips = [{"name": "idle", "length": IDLE_LEN, "tracks": tracks}]
    t5_access.append(circle_route("t5/complete_second_gallery", 92.0, -140.0, 140.0, y2))
    t5_access.append(circle_route("t5/complete_third_gallery", 108.0, -140.0, 140.0, y3))
    t5_access.append(circle_route("t5/complete_ground_aisle", 80.0, -150.0, 150.0, y1))
    return m, slots, clips, t5_access, [t5_roof]


# ---------------------------------------------------------------------------
# 6. 质量断言与绕序检查
# ---------------------------------------------------------------------------

def audit_doc(tier_label: str, doc: dict, slots: list[tuple[float, float, float]], expected_slots: int) -> dict:
    assert len(slots) == expected_slots, f"{tier_label}: expected {expected_slots} slots, got {len(slots)}"

    # 1. 检查所有 mesh 绕序
    mesh_count = 0
    reversed_total = 0
    repaired_total = 0
    open_total = 0
    for el in doc["elements"]:
        if el.get("type") == "mesh":
            mesh_count += 1
            _, rep = outward_mesh(el)
            reversed_total += rep.reversed_faces
            repaired_total += rep.repaired_caps
            open_total += rep.open_components

    assert reversed_total == 0, f"{tier_label}: reversed_faces={reversed_total}"
    assert repaired_total == 0, f"{tier_label}: repaired_caps={repaired_total}"
    assert open_total == 0, f"{tier_label}: open_components={open_total}"

    # 2. 递归遍历 outliner 检查 pedestal_body_<id> 与 slot_<id> 双射
    group_by_uuid: dict[str, str] = {}
    group_children_count: dict[str, int] = {}

    def walk_outliner(nodes: list) -> None:
        for node in nodes:
            if isinstance(node, dict) and "uuid" in node and "name" in node:
                group_by_uuid[node["uuid"]] = node["name"]
                children = node.get("children", [])
                group_children_count[node["name"]] = len(children)
                walk_outliner(children)

    walk_outliner(doc.get("outliner", []))
    group_names = set(group_by_uuid.values())
    for i in range(expected_slots):
        assert f"pedestal_body_{i}" in group_names, f"{tier_label}: missing pedestal_body_{i}"
        assert group_children_count.get(f"pedestal_body_{i}", 0) > 0, f"{tier_label}: empty pedestal_body_{i}"
        assert f"slot_{i}" in group_names, f"{tier_label}: missing slot_{i}"

    # 3. 检查同层工位最小中心距 ≥ 20 单位（防串台）
    min_dist = 1e9
    for i in range(len(slots)):
        for j in range(i + 1, len(slots)):
            if abs(slots[i][1] - slots[j][1]) < 8.0:
                d = math.hypot(slots[i][0] - slots[j][0], slots[i][2] - slots[j][2])
                if d < min_dist:
                    min_dist = d
    assert min_dist >= 20.0, f"{tier_label}: slots too close ({min_dist:.2f} < 20.0)"

    # 4. 检查动画轨道引用合法且首尾帧无缝
    for anim in doc.get("animations", []):
        for g_uuid, anim_obj in anim.get("animators", {}).items():
            assert g_uuid in group_by_uuid, f"{tier_label}: animator references unknown uuid {g_uuid}"
            by_ch: dict[str, list[dict]] = {}
            for k in anim_obj.get("keyframes", []):
                by_ch.setdefault(k["channel"], []).append(k)
            for ch, klist in by_ch.items():
                klist.sort(key=lambda item: float(item["time"]))
                if len(klist) >= 2:
                    dp0 = klist[0]["data_points"][0]
                    dp1 = klist[-1]["data_points"][0]
                    for axis in ("x", "y", "z"):
                        v0, v1 = float(dp0[axis]), float(dp1[axis])
                        assert abs(v0 - v1) < 1e-4, (
                            f"{tier_label}: non-seamless loop in {group_by_uuid[g_uuid]}.{ch}.{axis}: {v0} vs {v1}"
                        )

    return {
        "mesh_elements": mesh_count,
        "reversed_faces": reversed_total,
        "repaired_caps": repaired_total,
        "open_components": open_total,
        "min_same_floor_slot_spacing_units": round(min_dist, 2),
        "pedestal_body_bijection": True,
        "idle_loop_seamless": True,
    }


def render_interior_closeup(doc: dict, atlas_np: np.ndarray, title: str, out_path: Path, center, span, yaw=22.0, pitch=18.0) -> None:
    """补充近景内饰与楼梯/工位可读性特写图。"""
    faces = extract_scene_faces(doc, hide_preview=False)
    img = render_view(faces, atlas_np, 960, 640, center=center, span=span, yaw_deg=yaw, pitch_deg=pitch, label=title)
    img.save(out_path)


def render_floor_slot_map(
    tier_slots: dict[str, list[tuple[float, float, float]]],
    tier_routes: dict[str, list[dict]],
    out_path: Path,
) -> None:
    """
    分楼层高清供位编号与动线图（解决高阶多层俯视投影叠字问题）：
    6 个子面板分别展示 T3-1F(16), T4-1F(16), T4-2F(16), T5-1F(16), T5-2F(24), T5-3F(24)。
    """
    panels = [
        ("T3 - 1F Stage (16 slots: 0..15)", tier_slots["T3"], 0, 16, 105.0, []),
        ("T4 - 1F Stage (16 slots: 0..15)", tier_slots["T4"], 0, 16, 155.0, [(-66, 114, "Stair W UP"), (66, 114, "Stair E UP")]),
        ("T4 - 2F Balcony (16 slots: 16..31)", tier_slots["T4"], 16, 32, 155.0, [(-132, 0, "Entry W"), (132, 0, "Entry E")]),
        ("T5 - 1F Stage (16 slots: 0..15)", tier_slots["T5"], 0, 16, 190.0, [(-82, 142, "L1->2 W"), (82, 142, "L1->2 E")]),
        ("T5 - 2F Boxes (24 slots: 16..39)", tier_slots["T5"], 16, 40, 190.0, [(-164, 0, "In L2 W"), (164, 0, "In L2 E")]),
        ("T5 - 3F Gallery (24 slots: 40..63)", tier_slots["T5"], 40, 64, 190.0, [(-110, -122, "In L3 W"), (110, -122, "In L3 E")]),
    ]

    pw, ph = 520, 480
    cols, rows = 3, 2
    header_h = 56
    img = Image.new("RGB", (pw * cols, header_h + ph * rows), (20, 24, 32))
    draw = ImageDraw.Draw(img)

    draw.text((24, 18), "doll_orchestration_circle - Floor-by-Floor Slot ID & Stair Access Map (+Z Front, 16u = 1 block)", fill=(235, 240, 248))

    for idx, (title, slots, s0, s1, max_r, stairs) in enumerate(panels):
        c = idx % cols
        r = idx // cols
        ox = c * pw
        oy = header_h + r * ph

        draw.rectangle([ox + 8, oy + 8, ox + pw - 8, oy + ph - 8], fill=(28, 33, 44), outline=(66, 78, 98), width=2)
        draw.text((ox + 22, oy + 20), title, fill=(242, 214, 132))

        cx = ox + pw // 2
        cy = oy + ph // 2 + 12
        scale = 185.0 / max_r

        # 坐标网格十字线与 +Z 入口箭头
        draw.line([(cx - 195, cy), (cx + 195, cy)], fill=(48, 56, 72), width=1)
        draw.line([(cx, cy - 185), (cx, cy + 185)], fill=(48, 56, 72), width=1)
        draw.text((cx - 28, oy + ph - 30), "+Z Front", fill=(120, 198, 214))

        # 核心指挥台标记
        draw.ellipse([cx - 8, cy - 8, cx + 8, cy + 8], fill=(64, 164, 168), outline=(235, 245, 248), width=2)
        draw.text((cx + 11, cy - 6), "Core(0,0)", fill=(154, 224, 228))

        # 直接使用净空核验的 authored 路线，平台与曲线楼梯不再只画一个近似矩形。
        tier = title.split(" - ")[0]
        floor_y = slots[s0][1] - 20.0
        for access in tier_routes[tier]:
            points = access["points"]
            for p0, p1 in zip(points[:-1], points[1:]):
                if abs(p0[1] - floor_y) < 0.1 or abs(p1[1] - floor_y) < 0.1:
                    draw.line([(cx + p0[0] * scale, cy + p0[2] * scale),
                               (cx + p1[0] * scale, cy + p1[2] * scale)],
                              fill=(86, 170, 177), width=3)

        # 楼梯位置标记
        for sx, sz, slabel in stairs:
            px = int(cx + sx * scale)
            py = int(cy + sz * scale)
            draw.rectangle([px - 18, py - 10, px + 18, py + 10], fill=(96, 68, 46), outline=(228, 186, 98), width=2)
            draw.text((px - 22, py + 13), slabel, fill=(232, 196, 118))

        # 工位圆点与清晰编号
        for sid in range(s0, s1):
            x, y, z = slots[sid]
            px = int(cx + x * scale)
            py = int(cy + z * scale)
            draw.ellipse([px - 11, py - 11, px + 11, py + 11], fill=(224, 174, 78), outline=(255, 248, 230), width=2)
            txt = str(sid)
            tx = px - (3 if len(txt) == 1 else 6)
            draw.text((tx, py - 5), txt, fill=(18, 20, 26))

    img.save(out_path)


# ---------------------------------------------------------------------------
# 7. 主流程（按真实业务阶级 T3 / T4 / T5 分别调用单项接口，不生成配方）
# ---------------------------------------------------------------------------

def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="仅核验源模型可复现、通行净空与屋顶接缝，不改写资产")
    args = parser.parse_args()
    OUT_DIR.mkdir(parents=True, exist_ok=True)

    atlas_img, uv = build_atlas()
    atlas_path = OUT_DIR / ATLAS_FILENAME
    if not args.check:
        atlas_img.save(atlas_path)
    atlas_np = np.array(atlas_img)

    buf = io.BytesIO()
    atlas_img.save(buf, format="PNG")
    atlas_b64 = base64.b64encode(buf.getvalue()).decode("ascii")

    specs = [
        ("T3", "doll_orchestration_t3", "T3 Alice Marionette Atelier (16 slots)", 16, build_t3),
        ("T4", "doll_orchestration_t4", "T4 Arcane Puppet Theater (32 slots)", 32, build_t4),
        ("T5", "doll_orchestration_t5", "T5 Seven-Color Grand Opera (64 slots)", 64, build_t5),
    ]

    docs: list[dict] = []
    tier_titles: list[str] = []
    slot_labels: list[list[str]] = []
    all_stats_for_map: dict[str, dict] = {}
    tier_slots_map: dict[str, list[tuple[float, float, float]]] = {}
    tier_routes_map: dict[str, list[dict]] = {}
    summary: dict[str, dict] = {}
    circulation = {"model_units_per_block": 16, "runtime_collision_verified": False, "tiers": {}}

    for idx, (tier_tag, file_stem, title, expected_slots, builder_fn) in enumerate(specs):
        m, slots, clips, routes, roof_specs = builder_fn(uv)
        doc = make_bbmodel_doc(m, ATLAS_FILENAME, atlas_b64, clips)
        audit = audit_doc(tier_tag, doc, slots, expected_slots)
        audit["architecture"] = audit_access(doc, routes, roof_specs)

        bb_path = OUT_DIR / f"{file_stem}.bbmodel"
        if args.check:
            assert json.loads(bb_path.read_text(encoding="utf-8")) == doc, f"{tier_tag}: source model is stale"
        else:
            bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

        stats = compute_stats(doc, slots)
        stats["tier"] = tier_tag
        stats["audit"] = audit

        if not args.check:
            render_5in1_sheet(doc, atlas_np, stats, title, OUT_DIR / f"preview_{tier_tag.lower()}.png")

        circulation["tiers"][tier_tag] = {
            "routes": routes, "roof_seams": roof_specs,
            "walk_surface_elements": [e["name"] for e in doc["elements"] if
                                      any(s in e["name"] for s in ("_tread_", "_landing_", "_bridge_", "_deck_"))
                                      and not any(s in e["name"] for s in ("rail", "pier", "side"))],
            "collision_export_note": "台基/楼板/踏步/平台/桥道单独导出简化行走碰撞；屋顶、灯具、线轴和预览人形不占整格。保留半格踏阶及 circulation 路线净空；此文件不是已接入的运行碰撞。",
        }

        docs.append(doc)
        tier_titles.append(title)
        slot_labels.append([f"{i}" for i in range(expected_slots)])
        all_stats_for_map[f"tier_{idx}"] = stats
        tier_slots_map[tier_tag] = slots
        tier_routes_map[tier_tag] = routes
        summary[tier_tag] = stats

        print(
            f"[{tier_tag}] slots={expected_slots} quads={stats.get('total_quads')} "
            f"size_blocks={stats.get('static_size_blocks')} "
            f"min_spacing={audit['min_same_floor_slot_spacing_units']}u "
            f"winding_ok=(rev={audit['reversed_faces']},cap={audit['repaired_caps']},open={audit['open_components']})"
        )

    if args.check:
        assert np.array_equal(np.array(Image.open(atlas_path).convert("RGBA")), atlas_np), "atlas is stale"
        assert json.loads((OUT_DIR / "stats.json").read_text(encoding="utf-8")) == json.loads(json.dumps(summary)), "stats are stale"
        assert json.loads((OUT_DIR / "circulation.json").read_text(encoding="utf-8")) == circulation, "circulation is stale"
        print("Source assets, slot IDs, idle loops, player clearance and roof seams verified.")
        return

    (OUT_DIR / "circulation.json").write_text(json.dumps(circulation, ensure_ascii=False, indent=2), encoding="utf-8")

    # 共享并排器使用固定的旧小模型间距；只平移副本来适配本组建筑，避免三座楼互相穿插。
    lineup_docs = []
    lineup_faces = []
    cursor = 0.0
    for doc, fixed_offset in zip(docs, (-175.0, -50.0, 125.0)):
        faces = extract_scene_faces(doc, hide_preview=False)
        points = np.vstack([p for p, _ in faces])
        target_offset = cursor - float(points[:, 0].min())
        shift = target_offset - fixed_offset
        shifted = json.loads(json.dumps(doc))
        for element in shifted["elements"]:
            element["origin"][0] += shift
            if element["type"] == "cube":
                element["from"][0] += shift
                element["to"][0] += shift

        def shift_groups(nodes):
            for node in nodes:
                if isinstance(node, dict):
                    node["origin"][0] += shift
                    shift_groups(node.get("children", []))

        shift_groups(shifted["outliner"])
        lineup_docs.append(shifted)
        lineup_faces.extend(extract_scene_faces(doc, hide_preview=False, offset=(target_offset, 0, 0)))
        cursor += float(np.ptp(points[:, 0])) + 48.0

    # 三阶同比例并排对比图与并排源文件
    build_lineup_and_preview(
        ns=f"{NS}_lineup",
        prefix="doll_orchestration",
        atlas_filename=ATLAS_FILENAME,
        docs=lineup_docs,
        tier_titles=tier_titles,
        pano_label="doll_orchestration_circle T3 / T4 / T5 Lineup (16 / 32 / 64 slots)",
        atlas=atlas_np,
        atlas_b64=atlas_b64,
        out_dir=OUT_DIR,
    )
    points = np.vstack([p for p, _ in lineup_faces])
    low, high = points.min(axis=0), points.max(axis=0)
    width, height, depth = high - low
    # 保留既有上排三阶单图；下排用实际建筑范围重新取景，不裁掉 T5 灯楼。
    span = float(max(height + depth * 0.28 + width * 0.09, width * 480 / 1268) * 1.08)
    pano = render_view(lineup_faces, atlas_np, 1268, 480, center=tuple((low + high) / 2), span=span,
                       yaw_deg=18.0, pitch_deg=16.0, label="doll_orchestration_circle T3 / T4 / T5 - same scale")
    lineup_path = OUT_DIR / "preview_all_tiers_lineup.png"
    with Image.open(lineup_path) as source:
        canvas = source.copy()
    canvas.paste(pano, (0, 364))
    canvas.save(lineup_path)

    # 稳定编号供位定位图（标准总览 + 分楼层高清动线图）
    render_slot_map(
        header="doll_orchestration_circle Slot Map - T3(16) / T4(32) / T5(64)",
        tier_names=tier_titles,
        slot_labels=slot_labels,
        all_stats=all_stats_for_map,
        out_path=OUT_DIR / "slot_map.png",
        core_color=(72, 168, 174),
        slot_color=(226, 178, 76),
    )
    render_floor_slot_map(tier_slots_map, tier_routes_map, OUT_DIR / "slot_map_floors.png")

    # 定点验收图：东翼楼梯侧向剖看与屋面俯视，避免总览把门洞、踏步和接缝缩成几个像素。
    review = Image.new("RGB", (1920, 640), (22, 26, 34))
    for panel, tier_index in enumerate((1, 2)):
        doc = docs[tier_index]
        cutaway = dict(doc, elements=[e for e in doc["elements"] if "_roof" not in e["name"]])
        faces = [(v, uv) for v, uv in extract_scene_faces(cutaway, hide_preview=True)
                 if np.mean(np.array(v)[:, 0]) > 45.0]
        img = render_view(faces, atlas_np, 640, 640,
                          center=(82.0 if panel == 0 else 105.0, 64.0 if panel == 0 else 87.0, 6.0),
                          span=205.0 if panel == 0 else 270.0,
                          yaw_deg=65.0, pitch_deg=26.0,
                          label=f"T{tier_index + 3} East stair / landing / gallery (cutaway)")
        review.paste(img, (panel * 640, 0))
    roof_doc = dict(docs[2], elements=[e for e in docs[2]["elements"] if e["name"].startswith("t5_roof")])
    img = render_view(extract_scene_faces(roof_doc, hide_preview=True), atlas_np, 640, 640,
                      center=(0.0, 225.0, 0.0), span=350.0, yaw_deg=18.0, pitch_deg=62.0,
                      label="T5 continuous roof / shared clerestory seams")
    review.paste(img, (1280, 0))
    review.save(OUT_DIR / "preview_architecture.png")

    # 额外输出 T5 歌剧院内饰与分层回廊特写图
    render_interior_closeup(
        docs[2],
        atlas_np,
        "T5 Seven-Color Grand Opera - Interior 3-Tier Galleries & Lectern",
        OUT_DIR / "preview_t5_interior.png",
        center=(0.0, 96.0, -10.0),
        span=220.0,
        yaw=24.0,
        pitch=16.0,
    )

    (OUT_DIR / "stats.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    print("All assets generated successfully in:", OUT_DIR)


if __name__ == "__main__":
    main()
