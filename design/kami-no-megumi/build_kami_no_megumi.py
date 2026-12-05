"""
八百万神恩 (gensokyou:kami_no_megumi_circle) 五阶 (T1-T5) 模型仪式生成器。

特点：
- 真实业务阶级：T1 / T2 / T3 / T4 / T5
- 累计供位数：4 / 8 / 12 / 16 / 20（严格与业务一致）
- 中央净空契约：核心正上方 Y+1..Y+8 (模型 Y=16..144) 保留直通苍穹的降神天井，
  核心坐标 (0,0,0) 顶面 Y=12 可踩踏、正面 (+Z) 参道石阶完全畅通，绝不钉死玩家。
- 祭品台选中框契约：每个祭品台静态台体归入独立组 `pedestal_body_<id>`，
  供物 locator 独立为 `slot_<id>`，预览假供物统一命名 `preview_item_*`。
- 双动画：
  1. `idle` (6.0s, loop="loop"): 纸垂、紫金神幡、悬灯微风轻摆，神镜柔息，供物缓浮。
  2. `blessing` (5.0s, loop="once"): 玩家进阶/洗练那一刻的 5 秒神恩降临特效演出——
     神镜升浮聚焦、神龛朱金御扉敞开、纸垂神幡受神风扬起、神恩光符自基坛暗槽升腾绽放并回隐。
"""

from __future__ import annotations

import base64
import io
import json
import math
import sys
from pathlib import Path
from typing import Any

import numpy as np
from PIL import Image, ImageDraw

DESIGN_DIR = Path(__file__).resolve().parents[1]
if str(DESIGN_DIR) not in sys.path:
    sys.path.insert(0, str(DESIGN_DIR))

from _bbmodel_kit import (
    ModelBuilder,
    add_preview_tool,
    build_lineup_and_preview,
    clamp_rgb,
    compute_stats,
    extract_scene_faces,
    hash2,
    kf,
    make_bbmodel_doc,
    make_slot_idle_track,
    make_sway_track,
    render_5in1_sheet,
    render_slot_map,
    render_view,
    rot_matrix_zyx,
)
from _mesh_winding import outward_mesh

NS = "gensokyou.kami_no_megumi"
OUT_DIR = Path(__file__).resolve().parent
ATLAS_FILENAME = "kami_no_megumi_atlas.png"
BG_RGB = (20, 22, 34)

# =============================================================================
# 1. 共享 256x256 像素风图集 (4x4 = 16 个 64x64 材质块)
# =============================================================================

UV: dict[str, tuple[int, int, int, int]] = {
    "stone_white": (0, 0, 64, 64),
    "stone_trim": (64, 0, 128, 64),
    "stone_step": (128, 0, 192, 64),
    "wood_dark": (192, 0, 256, 64),
    "lacquer_red": (0, 64, 64, 128),
    "lacquer_dark": (64, 64, 128, 128),
    "roof_slate": (128, 64, 192, 128),
    "gold_metal": (192, 64, 256, 128),
    "violet_silk": (0, 128, 64, 192),
    "shide_paper": (64, 128, 128, 192),
    "shimenawa": (128, 128, 192, 192),
    "mirror_face": (192, 128, 256, 192),
    "core_seal": (0, 192, 64, 256),
    "lantern_glow": (64, 192, 128, 256),
    "blessing_aura": (128, 192, 192, 256),
    "pedestal_dish": (192, 192, 256, 256),
}


def _fill_tile(
    arr: np.ndarray,
    uv_rect: tuple[int, int, int, int],
    fn,
) -> None:
    u0, v0, u1, v1 = uv_rect
    w, h = u1 - u0, v1 - v0
    for y in range(h):
        for x in range(w):
            arr[v0 + y, u0 + x] = fn(x, y, w, h)


def make_atlas() -> Image.Image:
    arr = np.zeros((256, 256, 4), dtype=np.uint8)

    # 1. stone_white: 温润白石块（微青灰砖缝与细腻凿痕）
    def tx_stone_white(x, y, w, h):
        n = hash2(x // 2, y // 2, 11) * 14 - 7
        n2 = hash2(x, y, 29) * 6 - 3
        brick_y = y % 16
        row = y // 16
        brick_x = (x + (row % 2) * 16) % 32
        mortar = (brick_y == 0) or (brick_x == 0)
        if mortar:
            return clamp_rgb(176 + n, 178 + n, 186 + n)
        bevel = 8 if brick_y == 1 or brick_x == 1 else (-6 if brick_y == 15 else 0)
        base = 224 + n + n2 + bevel
        return clamp_rgb(base, base + 1, base + 6)

    # 2. stone_trim: 雕纹白玉石沿边（带浅浮雕金灰回纹）
    def tx_stone_trim(x, y, w, h):
        n = hash2(x // 2, y // 2, 41) * 8 - 4
        if y < 6 or y >= h - 6:
            return clamp_rgb(236 + n, 234 + n, 228 + n)
        if y in (6, h - 7):
            return clamp_rgb(168 + n, 166 + n, 174 + n)
        # 几何神道回纹
        px, py = x % 16, (y - 8) % 16
        motif = (
            (py in (2, 13) and 2 <= px <= 13)
            or (px in (2, 13) and 2 <= py <= 13)
            or (py in (6, 9) and 5 <= px <= 10)
        )
        if motif:
            return clamp_rgb(192 + n, 188 + n, 198 + n)
        return clamp_rgb(218 + n, 218 + n, 224 + n)

    # 3. stone_step: 参道踏步石（横向条纹与磨损高光）
    def tx_stone_step(x, y, w, h):
        n = hash2(x // 2, y // 2, 53) * 10 - 5
        stripe = 10 if (y % 8 == 0) else (-8 if (y % 8 == 7) else 0)
        center_wear = max(0.0, 1.0 - abs(x - w / 2) / (w * 0.45)) * 10
        b = 204 + n + stripe + center_wear
        return clamp_rgb(b, b + 1, b + 5)

    # 4. wood_dark: 深桧木/神社柱木（竖向细腻木纹）
    def tx_wood_dark(x, y, w, h):
        grain = math.sin(x * 0.65 + hash2(x // 4, y // 8, 71) * 2.4) * 9
        n = hash2(x, y // 3, 73) * 10 - 5
        plank = -14 if (x % 16 == 0) else 0
        r = 78 + grain + n + plank
        g = 52 + grain * 0.7 + n * 0.8 + plank
        b = 42 + grain * 0.5 + n * 0.6 + plank
        return clamp_rgb(r, g, b)

    # 5. lacquer_red: 神道朱红漆木（沉稳丹红 + 细腻漆光）
    def tx_lacquer_red(x, y, w, h):
        n = hash2(x // 2, y // 2, 83) * 8 - 4
        sheen = math.sin((y / h) * math.pi) * 14
        trim = -22 if (y < 3 or y >= h - 3) else 0
        return clamp_rgb(178 + sheen + n + trim, 42 + sheen * 0.35 + n * 0.5, 38 + n * 0.4)

    # 6. lacquer_dark: 黑漆木（带微紫冷黑与金边细线）
    def tx_lacquer_dark(x, y, w, h):
        n = hash2(x // 2, y // 2, 97) * 6 - 3
        if y in (4, h - 5):
            return clamp_rgb(198, 162, 74)
        sheen = math.sin((y / h) * math.pi) * 8
        return clamp_rgb(38 + sheen + n, 34 + sheen + n, 46 + sheen + n)

    # 7. roof_slate: 黛青瓦檐（清晰瓦垄与叠瓦横线）
    def tx_roof_slate(x, y, w, h):
        n = hash2(x // 2, y // 2, 107) * 8 - 4
        rib = math.sin((x / 8.0) * math.pi * 2) * 14
        tile_row = -16 if (y % 12 == 0) else (8 if y % 12 == 1 else 0)
        return clamp_rgb(56 + rib * 0.6 + tile_row + n, 68 + rib * 0.7 + tile_row + n, 92 + rib + tile_row + n)

    # 8. gold_metal: 鎏金錺金具（亮金高光 + 暖铜暗面）
    def tx_gold_metal(x, y, w, h):
        n = hash2(x // 2, y // 2, 113) * 10 - 5
        diag = math.sin((x + y) * 0.14) * 18
        border = -24 if (x < 3 or x >= w - 3 or y < 3 or y >= h - 3) else 0
        return clamp_rgb(232 + diag + n + border, 190 + diag * 0.85 + n + border, 76 + diag * 0.4 + n)

    # 9. violet_silk: 紫宸锦绸（尊贵深紫 + 金线暗花与金边）
    def tx_violet_silk(x, y, w, h):
        n = hash2(x, y, 127) * 8 - 4
        if x < 4 or x >= w - 4 or y < 4 or y >= h - 4:
            return clamp_rgb(222 + n, 182 + n, 78 + n)
        dx, dy = abs((x % 16) - 8), abs((y % 16) - 8)
        diamond = (dx + dy == 5)
        if diamond:
            return clamp_rgb(164 + n, 118 + n, 206 + n)
        fold = math.sin(x * 0.35) * 10
        return clamp_rgb(92 + fold + n, 48 + fold * 0.6 + n, 136 + fold + n)

    # 10. shide_paper: 洁白折纸垂（素白宣纸 + 微青折痕）
    def tx_shide_paper(x, y, w, h):
        n = hash2(x, y, 137) * 5 - 2.5
        crease = -14 if (abs(x - y) < 2 or abs(x + y - 64) < 2) else 0
        edge = -10 if (x < 2 or x >= w - 2 or y < 2 or y >= h - 2) else 0
        v = 244 + n + crease + edge
        return clamp_rgb(v, v + 1, min(255, v + 5))

    # 11. shimenawa: 编织稻草注连绳（斜纹麻编）
    def tx_shimenawa(x, y, w, h):
        n = hash2(x, y, 149) * 12 - 6
        twist = math.sin((x * 0.55 + y * 0.45)) * 18
        fiber = hash2(x // 3, y, 151) * 10 - 5
        return clamp_rgb(196 + twist + n + fiber, 168 + twist * 0.8 + n, 102 + twist * 0.5 + n)

    # 12. mirror_face: 神镜银青镜面（同心神辉 + 斜向反光）
    def tx_mirror_face(x, y, w, h):
        cx, cy = x - w / 2 + 0.5, y - h / 2 + 0.5
        r = math.hypot(cx, cy) / (w * 0.5)
        n = hash2(x, y, 163) * 6 - 3
        if r > 0.88:
            return clamp_rgb(226 + n, 186 + n, 76 + n)
        glint = max(0.0, 1.0 - abs((cx + cy) / (w * 0.45))) * 34
        ring = 14 if (abs(r - 0.55) < 0.05 or abs(r - 0.25) < 0.04) else 0
        return clamp_rgb(184 + glint + ring + n, 218 + glint + ring + n, 236 + glint + ring + n)

    # 13. core_seal: 核心八百万神纹玉盘（深紫金底 + 八芒神纹）
    def tx_core_seal(x, y, w, h):
        cx, cy = x - w / 2 + 0.5, y - h / 2 + 0.5
        r = math.hypot(cx, cy) / (w * 0.5)
        ang = math.atan2(cy, cx)
        n = hash2(x, y, 173) * 6 - 3
        petal = 0.5 + 0.5 * math.cos(ang * 8)
        if abs(r - 0.88) < 0.06 or abs(r - 0.46) < 0.05:
            return clamp_rgb(236 + n, 198 + n, 86 + n)
        if r < 0.22:
            return clamp_rgb(245 + n, 224 + n, 148 + n)
        if abs(r - (0.52 + 0.26 * petal)) < 0.06:
            return clamp_rgb(218 + n, 174 + n, 248 + n)
        return clamp_rgb(66 + n, 38 + n, 108 + n)

    # 14. lantern_glow: 暖光和纸神灯（深木窗格 + 柔和烛光）
    def tx_lantern_glow(x, y, w, h):
        if x < 5 or x >= w - 5 or y < 5 or y >= h - 5 or abs(x - w // 2) <= 1 or abs(y - h // 2) <= 1:
            return clamp_rgb(62, 42, 34)
        cx, cy = (x - w / 2) / (w * 0.5), (y - h / 2) / (h * 0.5)
        glow = max(0.0, 1.0 - math.hypot(cx, cy) * 0.7) * 32
        return clamp_rgb(246, 212 + glow * 0.8, 128 + glow)

    # 15. blessing_aura: 升阶/洗练神恩光符（璀璨紫金圣辉）
    def tx_blessing_aura(x, y, w, h):
        cx, cy = abs(x - w / 2 + 0.5) / (w * 0.5), abs(y - h / 2 + 0.5) / (h * 0.5)
        core = max(0.0, 1.0 - max(cx, cy))
        # 居中符纹光柱
        if cx < 0.22 and cy < 0.85:
            return clamp_rgb(255, 240, 170)
        if abs(cx - 0.42) < 0.07 or abs(cy - 0.42) < 0.07:
            return clamp_rgb(246, 206, 98)
        return clamp_rgb(166 + core * 70, 108 + core * 95, 248)

    # 16. pedestal_dish: 祭品台紫金玉盘面（深紫底 + 金圈）
    def tx_pedestal_dish(x, y, w, h):
        cx, cy = x - w / 2 + 0.5, y - h / 2 + 0.5
        r = math.hypot(cx, cy) / (w * 0.5)
        n = hash2(x, y, 191) * 6 - 3
        if 0.74 < r < 0.92:
            return clamp_rgb(228 + n, 188 + n, 78 + n)
        if r <= 0.74:
            glow = (1.0 - r / 0.74) * 28
            return clamp_rgb(88 + glow + n, 48 + glow * 0.7 + n, 134 + glow + n)
        return clamp_rgb(212 + n, 212 + n, 218 + n)

    tiles = [
        ("stone_white", tx_stone_white),
        ("stone_trim", tx_stone_trim),
        ("stone_step", tx_stone_step),
        ("wood_dark", tx_wood_dark),
        ("lacquer_red", tx_lacquer_red),
        ("lacquer_dark", tx_lacquer_dark),
        ("roof_slate", tx_roof_slate),
        ("gold_metal", tx_gold_metal),
        ("violet_silk", tx_violet_silk),
        ("shide_paper", tx_shide_paper),
        ("shimenawa", tx_shimenawa),
        ("mirror_face", tx_mirror_face),
        ("core_seal", tx_core_seal),
        ("lantern_glow", tx_lantern_glow),
        ("blessing_aura", tx_blessing_aura),
        ("pedestal_dish", tx_pedestal_dish),
    ]
    for name, fn in tiles:
        _fill_tile(arr, UV[name], fn)

    return Image.fromarray(arr, mode="RGBA")


# =============================================================================
# 2. 复用建筑构件与仪式组件
# =============================================================================


def add_core_altar(m: ModelBuilder, tier: int) -> None:
    """核心神座：位于原点 (0,0,0)，顶面最高 Y=12（< 16），确保核心上方 Y+1..Y+8 绝对净空。"""
    m.push_group("core_altar", origin=(0, 0, 0))
    # 八角白石主座（底 Y=0，顶 Y=10）
    m.profile_mesh(
        "core_base",
        center=(0, 0, 0),
        sides=8,
        rings=[(0.0, 11.5), (3.5, 11.0), (5.0, 9.6), (9.5, 9.2), (10.5, 8.2)],
        materials=["stone_trim", "stone_white", "stone_trim", "gold_metal"],
        caps=("stone_white", "core_seal"),
        phase_deg=22.5,
    )
    # 顶面神纹玉盘（Y=10.5..12.0）
    m.profile_mesh(
        "core_seal_disc",
        center=(0, 10.5, 0),
        sides=8,
        rings=[(0.0, 7.6), (1.5, 7.2)],
        materials=["gold_metal"],
        caps=(None, "core_seal"),
        phase_deg=22.5,
    )
    # 高阶核心四周嵌金角饰（仍保持 Y <= 12）
    if tier >= 2:
        for i in range(4):
            ang = math.radians(45 + i * 90)
            cx, cz = math.cos(ang) * 10.8, math.sin(ang) * 10.8
            m.cube(
                f"core_corner_{i}",
                center=(cx, 5.5, cz),
                size=(3.2, 11.0, 3.2),
                side_mat="lacquer_red" if tier >= 3 else "wood_dark",
                top_mat="gold_metal",
                rotation=(0, 45, 0),
            )
    m.pop_group()


def add_pedestal(
    m: ModelBuilder,
    slot_id: int,
    x: float,
    y_base: float,
    z: float,
    tier: int,
    preview_kind: str = "token",
) -> tuple[float, float, float]:
    """
    构建单座祭品台：
    - 台体全部归入 `pedestal_body_<slot_id>`（满足完整长方体选中框契约）
    - 供物定位器归入 `slot_<slot_id>`，附 `preview_item_<slot_id>` 假供物
    返回供物 locator 中心坐标 (x, slot_y, z)。
    """
    col_h = 13.0 if tier <= 2 else (14.5 if tier <= 4 else 16.0)
    dish_y = y_base + col_h

    m.push_group(f"pedestal_body_{slot_id}", origin=(x, y_base, z))
    # 白石底座 + 收腰八角柱 + 承盘
    m.profile_mesh(
        f"ped_{slot_id}_shaft",
        center=(x, y_base, z),
        sides=8,
        rings=[
            (0.0, 7.2),
            (2.8, 6.8),
            (4.2, 4.6),
            (col_h - 3.6, 4.0),
            (col_h - 1.6, 6.8),
            (col_h, 7.6),
        ],
        materials=[
            "stone_trim",
            "stone_white",
            "lacquer_red" if tier >= 3 else "wood_dark",
            "gold_metal" if tier >= 2 else "stone_trim",
            "stone_trim",
        ],
        caps=("stone_white", "pedestal_dish"),
        phase_deg=22.5,
    )
    # 托盘外沿金饰与四角小爪（高阶更精致）
    m.profile_mesh(
        f"ped_{slot_id}_rim",
        center=(x, dish_y, z),
        sides=8,
        rings=[(0.0, 7.6), (1.4, 7.9), (1.4, 6.6), (0.3, 6.4)],
        materials=["gold_metal", "gold_metal", "violet_silk"],
        caps=(None, None),
        phase_deg=22.5,
    )
    if tier >= 3:
        for k in range(4):
            ang = math.radians(k * 90 + 45)
            kx = x + math.cos(ang) * 7.4
            kz = z + math.sin(ang) * 7.4
            m.cube(
                f"ped_{slot_id}_claw_{k}",
                center=(kx, dish_y + 1.2, kz),
                size=(1.8, 2.8, 1.8),
                side_mat="gold_metal",
                top_mat="gold_metal",
                rotation=(0, 45, 0),
            )
    m.pop_group()

    # 供物 locator 组（严格与台体分离）
    slot_y = dish_y + 6.5
    m.push_group(f"slot_{slot_id}", origin=(x, slot_y, z))
    add_preview_tool(
        m,
        preview_kind,
        slot_id,
        (x, slot_y, z),
        head_mat="gold_metal" if slot_id % 2 == 0 else "mirror_face",
        handle_mat="lacquer_red",
        accent_mat="violet_silk",
    )
    m.pop_group()
    return (x, slot_y, z)


def add_shide(
    m: ModelBuilder,
    group_name: str,
    pivot: tuple[float, float, float],
    scale: float = 1.0,
    yaw_deg: float = 0.0,
) -> None:
    """折纸状神道纸垂（之字形 3 段交错薄片，挂在独立动画组）。"""
    px, py, pz = pivot
    m.push_group(group_name, origin=pivot)
    segs = [
        (0.0, -2.0 * scale, 0.0, 2.6 * scale, 3.8 * scale, 0.7 * scale, 0.0, 12.0),
        (-0.8 * scale, -5.0 * scale, 0.0, 3.2 * scale, 4.0 * scale, 0.7 * scale, 0.0, -16.0),
        (0.8 * scale, -8.2 * scale, 0.0, 3.6 * scale, 4.2 * scale, 0.7 * scale, 0.0, 15.0),
    ]
    rad = math.radians(yaw_deg)
    ca, sa = math.cos(rad), math.sin(rad)
    for idx, (ox, oy, oz, sx, sy, sz, rx, rz) in enumerate(segs):
        rx_p = ox * ca - oz * sa
        rz_p = ox * sa + oz * ca
        m.cube(
            f"{group_name}_s{idx}",
            center=(px + rx_p, py + oy, pz + rz_p),
            size=(sx, sy, sz),
            side_mat="shide_paper",
            top_mat="shide_paper",
            rotation=(rx, yaw_deg, rz),
        )
    m.pop_group()


def add_sacred_mirror(
    m: ModelBuilder,
    group_name: str,
    center: tuple[float, float, float],
    radius: float,
    yaw_deg: float = 0.0,
    with_halo: bool = False,
) -> None:
    """八咫神镜（鎏金花边镜框 + 银青镜面 + 顶宝珠，独立动画组）。"""
    cx, cy, cz = center
    m.push_group(group_name, origin=center)
    # 镜面圆盘（立置，绕 X 轴转 90° 让轴向朝 +Z，再按 yaw_deg 转向）
    m.profile_mesh(
        f"{group_name}_disc",
        center=center,
        sides=12,
        rings=[(-1.4, radius * 0.96), (-0.8, radius * 1.08), (0.8, radius * 1.08), (1.4, radius * 0.94)],
        materials=["gold_metal", "gold_metal", "gold_metal"],
        caps=("lacquer_dark", "mirror_face"),
        rotation=(90.0, yaw_deg, 0.0),
    )
    # 镜框八方位鎏金花瓣/日芒饰片
    if with_halo:
        rad_y = math.radians(yaw_deg)
        ca, sa = math.cos(rad_y), math.sin(rad_y)
        for i in range(8):
            a = math.radians(i * 45)
            lx = math.cos(a) * (radius * 1.24)
            ly = math.sin(a) * (radius * 1.24)
            wx = cx + lx * ca
            wz = cz + lx * sa
            m.cube(
                f"{group_name}_ray_{i}",
                center=(wx, cy + ly, wz),
                size=(radius * 0.24, radius * 0.42, 1.4),
                side_mat="gold_metal",
                top_mat="gold_metal",
                rotation=(0, yaw_deg, math.degrees(a) - 90),
            )
    # 镜顶宝珠
    m.crystal_mesh(
        f"{group_name}_jewel",
        center=(cx, cy + radius * 1.22, cz),
        radius=radius * 0.20,
        half_h=radius * 0.30,
        mat="gold_metal",
        sides=6,
    )
    m.pop_group()


def add_banner(
    m: ModelBuilder,
    group_name: str,
    pivot: tuple[float, float, float],
    width: float,
    height: float,
    yaw_deg: float = 0.0,
) -> None:
    """紫宸神幡（金横梁 + 紫绸垂旗 + 下摆金穗）。"""
    px, py, pz = pivot
    m.push_group(group_name, origin=pivot)
    m.cube(
        f"{group_name}_bar",
        center=(px, py, pz),
        size=(width + 2.4, 1.4, 1.4),
        side_mat="gold_metal",
        top_mat="gold_metal",
        rotation=(0, yaw_deg, 0),
    )
    m.cube(
        f"{group_name}_cloth",
        center=(px, py - height * 0.5 - 0.6, pz),
        size=(width, height, 0.9),
        side_mat="violet_silk",
        top_mat="gold_metal",
        rotation=(0, yaw_deg, 0),
    )
    # 下摆金穗
    rad = math.radians(yaw_deg)
    ca, sa = math.cos(rad), math.sin(rad)
    for k, frac in enumerate((-0.34, 0.0, 0.34)):
        ox = frac * width
        m.cube(
            f"{group_name}_tassel_{k}",
            center=(px + ox * ca, py - height - 2.6, pz + ox * sa),
            size=(1.1, 3.6, 1.1),
            side_mat="gold_metal",
            top_mat="gold_metal",
            rotation=(0, yaw_deg, 0),
        )
    m.pop_group()


def add_stone_lantern(
    m: ModelBuilder,
    name: str,
    x: float,
    y_base: float,
    z: float,
    scale: float = 1.0,
) -> None:
    """神社石灯笼（静态座 + 暖光灯室 + 攒尖石顶）。"""
    h = 22.0 * scale
    m.profile_mesh(
        f"{name}_pillar",
        center=(x, y_base, z),
        sides=6,
        rings=[
            (0.0, 5.2 * scale),
            (2.8 * scale, 4.6 * scale),
            (4.0 * scale, 2.8 * scale),
            (h * 0.55, 2.5 * scale),
            (h * 0.62, 4.8 * scale),
        ],
        materials=["stone_trim", "stone_white", "stone_white", "stone_trim"],
        caps=("stone_white", "stone_trim"),
    )
    m.cube(
        f"{name}_lamp",
        center=(x, y_base + h * 0.76, z),
        size=(5.2 * scale, 6.2 * scale, 5.2 * scale),
        side_mat="lantern_glow",
        top_mat="wood_dark",
    )
    m.profile_mesh(
        f"{name}_roof",
        center=(x, y_base + h * 0.90, z),
        sides=6,
        rings=[(0.0, 6.8 * scale), (3.4 * scale, 3.2 * scale), (5.2 * scale, 1.0 * scale)],
        materials=["roof_slate", "gold_metal"],
        caps=("stone_trim", "gold_metal"),
    )


def add_torii_gate(
    m: ModelBuilder,
    name: str,
    cx: float,
    y_base: float,
    cz: float,
    span_x: float,
    height: float,
    red: bool = True,
    with_shimenawa: bool = True,
    shide_groups: list[str] | None = None,
) -> None:
    """北侧 (-Z) 神社神明鸟居 / 神门背架（绝不跨越中央核心正上方）。"""
    pillar_mat = "lacquer_red" if red else "wood_dark"
    half = span_x * 0.5
    p_r = max(2.6, span_x * 0.055)

    for side, sx in (("l", -half), ("r", half)):
        # 石础
        m.profile_mesh(
            f"{name}_base_{side}",
            center=(cx + sx, y_base, cz),
            sides=8,
            rings=[(0.0, p_r * 1.45), (5.0, p_r * 1.25), (6.5, p_r * 1.08)],
            materials=["stone_trim", "lacquer_dark"],
            caps=("stone_white", "lacquer_dark"),
            phase_deg=22.5,
        )
        # 主柱
        m.profile_mesh(
            f"{name}_col_{side}",
            center=(cx + sx, y_base + 6.0, cz),
            sides=8,
            rings=[(0.0, p_r), (height - 6.0, p_r * 0.92)],
            materials=[pillar_mat],
            caps=(None, "gold_metal"),
            phase_deg=22.5,
        )

    # 贯（下横梁）
    nuki_y = y_base + height * 0.80
    m.cube(
        f"{name}_nuki",
        center=(cx, nuki_y, cz),
        size=(span_x + p_r * 5.2, p_r * 1.2, p_r * 1.15),
        side_mat=pillar_mat,
        top_mat="gold_metal",
    )
    # 岛木（上横梁）
    kasagi_y = y_base + height
    m.cube(
        f"{name}_shimaki",
        center=(cx, kasagi_y - p_r * 0.65, cz),
        size=(span_x + p_r * 7.0, p_r * 1.2, p_r * 1.7),
        side_mat=pillar_mat,
        top_mat="lacquer_dark",
    )
    # 笠木（微翘黑漆顶梁，两端斜翘构件）
    m.cube(
        f"{name}_kasagi_mid",
        center=(cx, kasagi_y + p_r * 0.45, cz),
        size=(span_x + p_r * 5.0, p_r * 1.25, p_r * 2.1),
        side_mat="lacquer_dark",
        top_mat="lacquer_dark",
    )
    for side, sgn in (("l", -1), ("r", 1)):
        m.cube(
            f"{name}_kasagi_tip_{side}",
            center=(cx + sgn * (half + p_r * 3.6), kasagi_y + p_r * 1.15, cz),
            size=(p_r * 4.4, p_r * 1.15, p_r * 2.15),
            side_mat="lacquer_dark",
            top_mat="gold_metal",
            rotation=(0, 0, sgn * 11.0),
        )
    # 额束（中央金匾）
    m.cube(
        f"{name}_plaque",
        center=(cx, (nuki_y + kasagi_y) * 0.5, cz + p_r * 0.4),
        size=(p_r * 2.6, (kasagi_y - nuki_y) * 0.78, p_r * 0.9),
        side_mat="lacquer_dark",
        top_mat="gold_metal",
    )
    m.cube(
        f"{name}_plaque_gold",
        center=(cx, (nuki_y + kasagi_y) * 0.5, cz + p_r * 0.92),
        size=(p_r * 1.6, (kasagi_y - nuki_y) * 0.54, 0.7),
        side_mat="gold_metal",
        top_mat="gold_metal",
    )

    # 悬垂注连绳 + 纸垂
    if with_shimenawa:
        rope_y = nuki_y - p_r * 0.9
        rope_elem = m.bezier_tube_mesh(
            f"{name}_shimenawa",
            p_start=(cx - half + p_r * 0.4, rope_y, cz + p_r * 0.8),
            p_mid=(cx, rope_y - max(5.5, span_x * 0.11), cz + p_r * 1.2),
            p_end=(cx + half - p_r * 0.4, rope_y, cz + p_r * 0.8),
            radius_start=1.3,
            radius_mid=max(2.6, span_x * 0.042),
            radius_end=1.3,
            segments=10,
            sides=6,
            mat="shimenawa",
            jitter_amp=0.05,
            seed=23,
            cap_ends=True,
        )
        fixed_rope, _ = outward_mesh(rope_elem)
        rope_elem["faces"] = fixed_rope["faces"]
        if shide_groups:
            n_shide = len(shide_groups)
            for idx, gname in enumerate(shide_groups):
                t = (idx + 1) / (n_shide + 1)
                # 二次贝塞尔曲线上位置
                sx = (1 - t) ** 2 * (cx - half + p_r * 0.4) + 2 * (1 - t) * t * cx + t**2 * (cx + half - p_r * 0.4)
                sy = (
                    (1 - t) ** 2 * rope_y
                    + 2 * (1 - t) * t * (rope_y - max(5.5, span_x * 0.11))
                    + t**2 * rope_y
                )
                sz = cz + p_r * 1.15
                add_shide(m, gname, (sx, sy - 1.2, sz), scale=0.9 + 0.12 * (1 - abs(t - 0.5) * 2))


def add_wing_corridor(
    m: ModelBuilder,
    side: str,
    x_inner: float,
    z_center: float,
    y_base: float,
    depth_x: float,
    length_z: float,
    col_h: float,
    tier: int,
    swing_groups: list[str],
) -> None:
    """
    东西翼廊（仅在左右两侧，绝不侵入中央天井）：
    - 朱红立柱 + 檐梁 + 真实斜坡青瓦屋檐 (`sloped_ramp_mesh`) + 檐下悬灯/纸垂。
    """
    sgn = -1 if side == "l" else 1
    cx = sgn * (x_inner + depth_x * 0.5)
    n_cols = 3 if length_z < 80 else 4
    zs = [z_center - length_z * 0.42 + i * (length_z * 0.84 / (n_cols - 1)) for i in range(n_cols)]

    # 翼廊立柱（内外双排）
    for ci, cz in enumerate(zs):
        for row, rx in (("in", sgn * (x_inner + 3.2)), ("out", sgn * (x_inner + depth_x - 3.2))):
            m.profile_mesh(
                f"wing_{side}_col_{row}_{ci}",
                center=(rx, y_base, cz),
                sides=8,
                rings=[(0.0, 3.2), (3.5, 2.8), (col_h, 2.5)],
                materials=["stone_trim", "lacquer_red"],
                caps=("stone_white", "gold_metal"),
                phase_deg=22.5,
            )

    # 檐梁与楣板
    m.cube(
        f"wing_{side}_beam",
        center=(cx, y_base + col_h, z_center),
        size=(depth_x + 4.0, 3.6, length_z + 4.0),
        side_mat="lacquer_dark",
        top_mat="wood_dark",
    )

    # 斜坡青瓦屋檐（内低外高或外低内高：向中央庭院微倾，形成传统回廊屋面）
    low_dir = "+X" if side == "l" else "-X"
    m.sloped_ramp_mesh(
        f"wing_{side}_roof",
        center=(cx, y_base + col_h + 1.8, z_center),
        width=length_z + 10.0,
        length=depth_x + 12.0,
        h_low=2.6,
        h_high=11.5 if tier < 5 else 14.5,
        direction=low_dir,
        top_mat="roof_slate",
        side_mat="lacquer_dark",
    )
    # 屋脊金饰
    ridge_x = sgn * (x_inner + depth_x + 4.5)
    m.cube(
        f"wing_{side}_ridge",
        center=(ridge_x, y_base + col_h + (14.0 if tier < 5 else 17.0), z_center),
        size=(3.2, 3.2, length_z + 11.0),
        side_mat="gold_metal",
        top_mat="gold_metal",
    )

    # 檐下悬灯/风铃（动态组）
    for idx, gname in enumerate(swing_groups):
        frac = (idx + 0.5) / len(swing_groups) - 0.5
        lz = z_center + frac * (length_z * 0.72)
        lx = sgn * (x_inner - 1.5)
        ly = y_base + col_h - 1.0
        m.push_group(gname, origin=(lx, ly, lz))
        m.cube(f"{gname}_cord", center=(lx, ly - 3.0, lz), size=(0.8, 6.0, 0.8), side_mat="gold_metal")
        m.cube(f"{gname}_body", center=(lx, ly - 8.2, lz), size=(4.4, 5.4, 4.4), side_mat="lantern_glow", top_mat="lacquer_dark")
        m.cube(f"{gname}_cap", center=(lx, ly - 11.6, lz), size=(2.0, 2.2, 2.0), side_mat="gold_metal")
        m.pop_group()


def add_blessing_fx(
    m: ModelBuilder,
    tier: int,
    ring_radius: float,
    y_hide: float,
    num_petals: int,
) -> list[str]:
    """
    为 5.0 秒 `blessing`（进阶/洗练）特效动画构建神恩光符/光羽机关：
    - 静态位置完全藏于白石基坛内部 (Y=0.8..7.2 < top_y=8.0)，静态预览与 idle 时不可见；
    - 全部布置在半径 `ring_radius >= 28` 处（绝不侵入中央玩家净空柱！）；
    - blessing 5 秒演出时破土升腾并放大绽放，5.0s 回隐。
    返回所有光符组名列表。
    """
    groups: list[str] = []
    for i in range(num_petals):
        ang = math.radians(i * (360.0 / num_petals) + 22.5)
        px = math.cos(ang) * ring_radius
        pz = math.sin(ang) * ring_radius
        gname = f"blessing_sigil_{i}"
        groups.append(gname)
        m.push_group(gname, origin=(px, y_hide, pz))
        # 静态尺寸紧凑藏于基坛内 (center y=3.8, half_h=3.0 => Y in [0.8, 6.8])
        m.crystal_mesh(
            f"{gname}_core",
            center=(px, y_hide, pz),
            radius=1.5 + 0.12 * tier,
            half_h=3.0,
            mat="blessing_aura",
            sides=6,
            rotation=(0, math.degrees(-ang), 0),
        )
        m.cube(
            f"{gname}_frame",
            center=(px, y_hide, pz),
            size=(0.9, 4.6, 2.4),
            side_mat="gold_metal",
            top_mat="gold_metal",
            rotation=(0, math.degrees(-ang), 0),
        )
        m.pop_group()
    return groups


# =============================================================================
# 3. 阶梯式主基坛与参道
# =============================================================================


def add_tiered_dais(
    m: ModelBuilder,
    tier: int,
    outer_r: float,
    step_h: float = 4.0,
) -> float:
    """
    构建八角多层白石圣坛基座 + 正面 (+Z) 参道斜坡台阶。
    注意：基坛顶面高度始终控制在 Y=8.0（半格高，方便玩家直接走上坛面，
    且核心 Y=0..12 稳坐其上，不影响 Y+1..Y+8 净空）。
    """
    top_y = 8.0
    # 外层低台 (Y=0..4)
    m.profile_mesh(
        f"dais_t{tier}_low",
        center=(0, 0, 0),
        sides=8,
        rings=[(0.0, outer_r), (step_h, outer_r - 1.4)],
        materials=["stone_trim"],
        caps=("stone_white", "stone_white"),
        phase_deg=22.5,
    )
    # 内层主坛 (Y=4..8)
    inner_r = outer_r * 0.74
    m.profile_mesh(
        f"dais_t{tier}_high",
        center=(0, step_h, 0),
        sides=8,
        rings=[(0.0, inner_r), (step_h, inner_r - 1.2)],
        materials=["stone_trim"],
        caps=(None, "stone_white"),
        phase_deg=22.5,
    )
    # 坛面紫金神道参道铺石（从 +Z 边缘直达核心，Y=7.6..8.4）
    m.cube(
        f"dais_t{tier}_carpet",
        center=(0, top_y - 0.1, outer_r * 0.44),
        size=(16.0 if tier <= 2 else 20.0, 0.8, outer_r * 0.72),
        side_mat="gold_metal",
        top_mat="violet_silk",
    )
    # 正面 (+Z) 参道斜坡台阶
    ramp_w = 20.0 if tier <= 2 else (26.0 if tier <= 4 else 32.0)
    m.sloped_ramp_mesh(
        f"dais_t{tier}_ramp_outer",
        center=(0, 0, outer_r + 5.5),
        width=ramp_w,
        length=14.0,
        h_low=0.6,
        h_high=step_h,
        direction="+Z",
        top_mat="stone_step",
        side_mat="stone_trim",
    )
    m.sloped_ramp_mesh(
        f"dais_t{tier}_ramp_inner",
        center=(0, step_h, inner_r + 3.5),
        width=ramp_w - 4.0,
        length=10.0,
        h_low=0.4,
        h_high=step_h,
        direction="+Z",
        top_mat="stone_step",
        side_mat="stone_trim",
    )
    return top_y


# =============================================================================
# 4. 动画构建：idle (6.0s 循环) + blessing (5.0s 单次进阶/洗练特效)
# =============================================================================


def build_clips(
    ns: str,
    slot_count: int,
    sway_groups: list[str],
    mirror_groups: list[tuple[str, float]],
    door_groups: list[tuple[str, int]],
    blessing_sigils: list[str],
    gohei_groups: list[tuple[str, int]],
    tier: int,
) -> list[dict[str, Any]]:
    """
    生成两个动画：
    - idle (6.0s): 柔和神风轻摆纸垂/神幡/悬灯，神镜微息，供物 locator 柔浮，blessing 光符隐匿。
    - blessing (5.0s): 5 秒进阶/洗练特效动画（启幕 -> 汇聚 -> 灌顶高潮 -> 收束归位）。
    """
    idle_len = 6.0
    bless_len = 5.0

    idle_tracks: dict[str, list[dict]] = {}
    bless_tracks: dict[str, list[dict]] = {}

    # 1. 全部真实供位 locator (两个 clip 都必须包含！)
    for i in range(slot_count):
        idle_tracks[f"slot_{i}"] = make_slot_idle_track(ns, f"slot_{i}", idle_len, bob=1.2, phase_idx=i)
        # blessing 期间供物共振微升再回落
        bless_tracks[f"slot_{i}"] = [
            kf(ns, "position", 0.0, 0, 0, 0, f"b/slot_{i}/p0"),
            kf(ns, "position", 1.2, 0, 1.5, 0, f"b/slot_{i}/p1", "catmullrom"),
            kf(ns, "position", 2.8, 0, 4.2, 0, f"b/slot_{i}/p2", "catmullrom"),
            kf(ns, "position", 4.0, 0, 1.2, 0, f"b/slot_{i}/p3", "catmullrom"),
            kf(ns, "position", bless_len, 0, 0, 0, f"b/slot_{i}/p4"),
            kf(ns, "rotation", 0.0, 0, 0, 0, f"b/slot_{i}/r0"),
            kf(ns, "rotation", 2.8, 0, 360 if i % 2 == 0 else -360, 0, f"b/slot_{i}/r1"),
            kf(ns, "rotation", bless_len, 0, 720 if i % 2 == 0 else -720, 0, f"b/slot_{i}/r2"),
        ]

    # 2. 纸垂、神幡、檐下悬灯
    for idx, gname in enumerate(sway_groups):
        idle_tracks[gname] = make_sway_track(
            ns,
            f"idle/{gname}",
            idle_len,
            amp_x=3.8 + (idx % 3) * 0.9,
            amp_z=2.6 + (idx % 2) * 1.1,
            phase_flip=(idx % 2 == 1),
        )
        # blessing: 神风鼓荡，向外剧烈扬起后高频振颤，最后余风回摆
        sgn = 1 if idx % 2 == 0 else -1
        bless_tracks[gname] = [
            kf(ns, "rotation", 0.0, 0, 0, 0, f"b/{gname}/r0"),
            kf(ns, "rotation", 0.7, 18.0, 0, sgn * 10.0, f"b/{gname}/r1", "catmullrom"),
            kf(ns, "rotation", 1.6, 26.0, 0, -sgn * 14.0, f"b/{gname}/r2", "catmullrom"),
            kf(ns, "rotation", 2.6, 30.0, 0, sgn * 16.0, f"b/{gname}/r3", "catmullrom"),
            kf(ns, "rotation", 3.5, 16.0, 0, -sgn * 8.0, f"b/{gname}/r4", "catmullrom"),
            kf(ns, "rotation", 4.3, -5.0, 0, sgn * 3.0, f"b/{gname}/r5", "catmullrom"),
            kf(ns, "rotation", bless_len, 0, 0, 0, f"b/{gname}/r6"),
        ]

    # 3. 神镜（主镜 + 副镜）
    for m_idx, (gname, lift_h) in enumerate(mirror_groups):
        idle_tracks[gname] = [
            kf(ns, "position", 0.0, 0, 0, 0, f"i/{gname}/p0"),
            kf(ns, "position", 3.0, 0, 1.4, 0, f"i/{gname}/p1", "catmullrom"),
            kf(ns, "position", idle_len, 0, 0, 0, f"i/{gname}/p2"),
            kf(ns, "rotation", 0.0, 0, 0, 0, f"i/{gname}/r0"),
            kf(ns, "rotation", 3.0, 2.5, 0, 0, f"i/{gname}/r1", "catmullrom"),
            kf(ns, "rotation", idle_len, 0, 0, 0, f"i/{gname}/r2"),
        ]
        # blessing: 升浮 + 前倾俯照中央玩家 + 高潮金芒脉动
        bless_tracks[gname] = [
            kf(ns, "position", 0.0, 0, 0, 0, f"b/{gname}/p0"),
            kf(ns, "position", 0.9, 0, lift_h * 0.75, 2.5, f"b/{gname}/p1", "catmullrom"),
            kf(ns, "position", 2.5, 0, lift_h, 4.0, f"b/{gname}/p2", "catmullrom"),
            kf(ns, "position", 3.5, 0, lift_h * 0.9, 3.2, f"b/{gname}/p3", "catmullrom"),
            kf(ns, "position", bless_len, 0, 0, 0, f"b/{gname}/p4"),
            kf(ns, "rotation", 0.0, 0, 0, 0, f"b/{gname}/r0"),
            kf(ns, "rotation", 1.0, 14.0, 0, 0, f"b/{gname}/r1", "catmullrom"),
            kf(ns, "rotation", 2.8, 18.0, 0, 0, f"b/{gname}/r2", "catmullrom"),
            kf(ns, "rotation", 3.8, 8.0, 0, 0, f"b/{gname}/r3", "catmullrom"),
            kf(ns, "rotation", bless_len, 0, 0, 0, f"b/{gname}/r4"),
            kf(ns, "scale", 0.0, 1.0, 1.0, 1.0, f"b/{gname}/s0"),
            kf(ns, "scale", 2.2, 1.12, 1.12, 1.12, f"b/{gname}/s1", "catmullrom"),
            kf(ns, "scale", 2.9, 1.22, 1.22, 1.22, f"b/{gname}/s2", "catmullrom"),
            kf(ns, "scale", 3.8, 1.06, 1.06, 1.06, f"b/{gname}/s3", "catmullrom"),
            kf(ns, "scale", bless_len, 1.0, 1.0, 1.0, f"b/{gname}/s4"),
        ]

    # 4. 神龛朱金御扉（T3-T5：平时微闭，blessing 时庄严外敞）
    for gname, sgn in door_groups:
        idle_tracks[gname] = [
            kf(ns, "rotation", 0.0, 0, 0, 0, f"i/{gname}/r0"),
            kf(ns, "rotation", idle_len, 0, 0, 0, f"i/{gname}/r1"),
        ]
        bless_tracks[gname] = [
            kf(ns, "rotation", 0.0, 0, 0, 0, f"b/{gname}/r0"),
            kf(ns, "rotation", 0.8, 0, sgn * 68.0, 0, f"b/{gname}/r1", "catmullrom"),
            kf(ns, "rotation", 3.4, 0, sgn * 78.0, 0, f"b/{gname}/r2", "catmullrom"),
            kf(ns, "rotation", 4.6, 0, sgn * 10.0, 0, f"b/{gname}/r3", "catmullrom"),
            kf(ns, "rotation", bless_len, 0, 0, 0, f"b/{gname}/r4"),
        ]

    # 5. 御币仪杖（blessing 时向中央举起致敬）
    for gname, sgn in gohei_groups:
        idle_tracks[gname] = [
            kf(ns, "rotation", 0.0, 0, 0, 0, f"i/{gname}/r0"),
            kf(ns, "rotation", 3.0, 0, 0, sgn * 2.0, f"i/{gname}/r1", "catmullrom"),
            kf(ns, "rotation", idle_len, 0, 0, 0, f"i/{gname}/r2"),
        ]
        bless_tracks[gname] = [
            kf(ns, "position", 0.0, 0, 0, 0, f"b/{gname}/p0"),
            kf(ns, "position", 1.2, 0, 6.0, 0, f"b/{gname}/p1", "catmullrom"),
            kf(ns, "position", 3.2, 0, 8.0, 0, f"b/{gname}/p2", "catmullrom"),
            kf(ns, "position", bless_len, 0, 0, 0, f"b/{gname}/p3"),
            kf(ns, "rotation", 0.0, 0, 0, 0, f"b/{gname}/r0"),
            kf(ns, "rotation", 1.2, 0, 0, -sgn * 22.0, f"b/{gname}/r1", "catmullrom"),
            kf(ns, "rotation", 3.2, 0, 0, -sgn * 26.0, f"b/{gname}/r2", "catmullrom"),
            kf(ns, "rotation", bless_len, 0, 0, 0, f"b/{gname}/r3"),
        ]

    # 6. 神恩光符（idle 时隐匿在基坛内；blessing 5 秒内破土升腾、环绕外圈绽放再回隐）
    rise_h = 30.0 + tier * 9.0
    for idx, gname in enumerate(blessing_sigils):
        idle_tracks[gname] = [
            kf(ns, "scale", 0.0, 0.02, 0.02, 0.02, f"i/{gname}/s0"),
            kf(ns, "scale", idle_len, 0.02, 0.02, 0.02, f"i/{gname}/s1"),
            kf(ns, "position", 0.0, 0, 0, 0, f"i/{gname}/p0"),
            kf(ns, "position", idle_len, 0, 0, 0, f"i/{gname}/p1"),
        ]
        stagger = (idx % 4) * 0.12
        bless_tracks[gname] = [
            kf(ns, "scale", 0.0, 0.02, 0.02, 0.02, f"b/{gname}/s0"),
            kf(ns, "scale", 0.55 + stagger, 1.35, 1.85, 1.35, f"b/{gname}/s1", "catmullrom"),
            kf(ns, "scale", 2.6, 1.75, 2.55, 1.75, f"b/{gname}/s2", "catmullrom"),
            kf(ns, "scale", 3.7, 1.25, 1.75, 1.25, f"b/{gname}/s3", "catmullrom"),
            kf(ns, "scale", 4.6, 0.05, 0.05, 0.05, f"b/{gname}/s4", "catmullrom"),
            kf(ns, "scale", bless_len, 0.02, 0.02, 0.02, f"b/{gname}/s5"),
            kf(ns, "position", 0.0, 0, 0, 0, f"b/{gname}/p0"),
            kf(ns, "position", 1.1 + stagger, 0, rise_h * 0.58, 0, f"b/{gname}/p1", "catmullrom"),
            kf(ns, "position", 2.8, 0, rise_h + (idx % 2) * 8.0, 0, f"b/{gname}/p2", "catmullrom"),
            kf(ns, "position", 4.0, 0, rise_h * 0.35, 0, f"b/{gname}/p3", "catmullrom"),
            kf(ns, "position", bless_len, 0, 0, 0, f"b/{gname}/p4"),
            kf(ns, "rotation", 0.0, 0, 0, 0, f"b/{gname}/r0"),
            kf(ns, "rotation", 2.6, 0, 180.0 if idx % 2 == 0 else -180.0, 0, f"b/{gname}/r1", "catmullrom"),
            kf(ns, "rotation", bless_len, 0, 360.0 if idx % 2 == 0 else -360.0, 0, f"b/{gname}/r2"),
        ]

    return [
        {"name": "idle", "length": idle_len, "tracks": idle_tracks},
        {"name": "blessing", "length": bless_len, "tracks": bless_tracks},
    ]


# =============================================================================
# 5. 五阶 (T1-T5) 独立构建器
# =============================================================================


def _add_gohei_staff(m: ModelBuilder, gname: str, x: float, y_base: float, z: float, height: float) -> None:
    m.push_group(gname, origin=(x, y_base, z))
    m.profile_mesh(
        f"{gname}_pole",
        center=(x, y_base, z),
        sides=6,
        rings=[(0.0, 1.5), (height, 1.1)],
        materials=["lacquer_red"],
        caps=("gold_metal", "gold_metal"),
    )
    # 顶端双折御币纸垂
    for sgn in (-1, 1):
        m.cube(
            f"{gname}_paper_{sgn}",
            center=(x + sgn * 2.4, y_base + height - 2.6, z),
            size=(3.4, 5.2, 0.8),
            side_mat="shide_paper",
            top_mat="shide_paper",
            rotation=(0, 0, sgn * 18.0),
        )
    m.pop_group()


def _add_sanctum_doors(
    m: ModelBuilder,
    z_back: float,
    y_base: float,
    half_open_x: float,
    door_w: float,
    door_h: float,
) -> list[tuple[str, int]]:
    """北侧御座神龛的左右朱金御扉（静态呈庄重半敞 32° 护于神镜两翼，不遮挡主神镜；blessing 时向外大开）。"""
    doors: list[tuple[str, int]] = []
    for side, sgn in (("l", -1), ("r", 1)):
        gname = f"wing_door_{side}"
        pivot_x = sgn * half_open_x
        m.push_group(gname, origin=(pivot_x, y_base, z_back), rotation=(0.0, sgn * 32.0, 0.0))
        door_cx = pivot_x - sgn * (door_w * 0.5)
        m.cube(
            f"{gname}_panel",
            center=(door_cx, y_base + door_h * 0.5, z_back),
            size=(door_w, door_h, 2.2),
            side_mat="lacquer_red",
            top_mat="gold_metal",
        )
        m.cube(
            f"{gname}_trim",
            center=(door_cx, y_base + door_h * 0.5, z_back + 1.2),
            size=(door_w * 0.68, door_h * 0.72, 0.8),
            side_mat="gold_metal",
            top_mat="gold_metal",
        )
        m.pop_group()
        doors.append((gname, sgn))
    return doors


def build_tier(tier: int) -> tuple[ModelBuilder, list[tuple[float, float, float]], list[dict[str, Any]]]:
    assert tier in (1, 2, 3, 4, 5)
    model_name = f"kami_no_megumi_t{tier}"
    m = ModelBuilder(model_name, f"{NS}.t{tier}", UV)

    sway_groups: list[str] = []
    mirror_groups: list[tuple[str, float]] = []
    door_groups: list[tuple[str, int]] = []
    gohei_groups: list[tuple[str, int]] = []
    slots: list[tuple[float, float, float]] = []

    # 占地半径（模型单位，16 = 1 格）
    dais_radii = {1: 48.0, 2: 68.0, 3: 88.0, 4: 106.0, 5: 126.0}
    outer_r = dais_radii[tier]

    # 1. 圣坛基座与核心神座
    m.push_group("static_structure", origin=(0, 0, 0))
    top_y = add_tiered_dais(m, tier, outer_r)
    m.pop_group()
    add_core_altar(m, tier)

    # 2. 北侧 (-Z) 主祭殿/神门/神镜与纸垂
    m.push_group("sanctum_backdrop", origin=(0, 0, 0))
    if tier == 1:
        # T1: 简约桧木双柱注连架 + 小神镜 + 3 纸垂
        shides = [f"shide_main_{i}" for i in range(3)]
        add_torii_gate(m, "t1_gate", 0, top_y, -34.0, span_x=38.0, height=40.0, red=False, shide_groups=shides)
        sway_groups.extend(shides)
        add_sacred_mirror(m, "mirror_main", (0, top_y + 22.0, -32.0), radius=7.5, with_halo=False)
        mirror_groups.append(("mirror_main", 7.0))
        _add_gohei_staff(m, "gohei_l", -22.0, top_y, -26.0, 18.0)
        _add_gohei_staff(m, "gohei_r", 22.0, top_y, -26.0, 18.0)
        gohei_groups.extend([("gohei_l", -1), ("gohei_r", 1)])

    elif tier == 2:
        # T2: 朱红神明鸟居 + 紫宸神幡×2 + 主神镜 + 参道双石灯笼
        shides = [f"shide_main_{i}" for i in range(3)]
        add_torii_gate(m, "t2_gate", 0, top_y, -48.0, span_x=52.0, height=52.0, red=True, shide_groups=shides)
        sway_groups.extend(shides)
        add_sacred_mirror(m, "mirror_main", (0, top_y + 28.0, -45.0), radius=10.0, with_halo=True)
        mirror_groups.append(("mirror_main", 9.0))
        for sgn, side in ((-1, "l"), (1, "r")):
            bname = f"banner_{side}"
            add_banner(m, bname, (sgn * 34.0, top_y + 42.0, -40.0), width=7.5, height=22.0, yaw_deg=-sgn * 18.0)
            sway_groups.append(bname)
            # 幡柱
            m.profile_mesh(
                f"bpost_{side}",
                center=(sgn * 34.0, top_y, -40.0),
                sides=6,
                rings=[(0.0, 2.4), (44.0, 1.8)],
                materials=["wood_dark"],
                caps=("stone_trim", "gold_metal"),
            )
            add_stone_lantern(m, f"lantern_front_{side}", sgn * 32.0, 4.0, 48.0, scale=0.95)
            _add_gohei_staff(m, f"gohei_{side}", sgn * 24.0, top_y, -34.0, 22.0)
            gohei_groups.append((f"gohei_{side}", sgn))

    elif tier == 3:
        # T3: 三阶玉石高坛 + 御座神龛（带可开合朱金双扉）+ 东西青瓦翼廊 + 大八咫镜
        shides = [f"shide_main_{i}" for i in range(5)]
        add_torii_gate(m, "t3_gate", 0, top_y, -64.0, span_x=66.0, height=64.0, red=True, shide_groups=shides)
        sway_groups.extend(shides)
        # 御座神龛后台基
        m.cube("t3_shrine_dais", center=(0, top_y + 4.0, -68.0), size=(44.0, 8.0, 16.0), side_mat="stone_trim", top_mat="violet_silk")
        add_sacred_mirror(m, "mirror_main", (0, top_y + 35.0, -61.0), radius=12.5, with_halo=True)
        mirror_groups.append(("mirror_main", 11.0))
        door_groups.extend(_add_sanctum_doors(m, -57.0, top_y + 8.0, 24.0, 14.0, 32.0))
        for sgn, side in ((-1, "l"), (1, "r")):
            swing = [f"wing_{side}_lamp_0", f"wing_{side}_lamp_1"]
            add_wing_corridor(m, side, x_inner=56.0, z_center=-8.0, y_base=4.0, depth_x=22.0, length_z=68.0, col_h=38.0, tier=3, swing_groups=swing)
            sway_groups.extend(swing)
            bname = f"banner_{side}"
            add_banner(m, bname, (sgn * 44.0, top_y + 52.0, -54.0), width=9.0, height=26.0, yaw_deg=-sgn * 22.0)
            sway_groups.append(bname)
            m.profile_mesh(
                f"bpost_{side}",
                center=(sgn * 44.0, top_y, -54.0),
                sides=6,
                rings=[(0.0, 2.8), (54.0, 2.0)],
                materials=["lacquer_red"],
                caps=("stone_trim", "gold_metal"),
            )
            add_stone_lantern(m, f"lantern_front_{side}", sgn * 36.0, 4.0, 62.0, scale=1.05)
            _add_gohei_staff(m, f"gohei_{side}", sgn * 28.0, top_y, -46.0, 26.0)
            gohei_groups.append((f"gohei_{side}", sgn))

    elif tier == 4:
        # T4: 八百万神庭：宏伟神门背屏 + 三面神镜（主+左右副镜）+ 加长青瓦翼廊 + 四隅灯柱
        shides = [f"shide_main_{i}" for i in range(5)]
        add_torii_gate(m, "t4_gate", 0, top_y, -78.0, span_x=80.0, height=78.0, red=True, shide_groups=shides)
        sway_groups.extend(shides)
        m.cube("t4_shrine_dais", center=(0, top_y + 5.0, -82.0), size=(58.0, 10.0, 20.0), side_mat="stone_trim", top_mat="violet_silk")
        add_sacred_mirror(m, "mirror_main", (0, top_y + 43.0, -74.0), radius=15.0, with_halo=True)
        mirror_groups.append(("mirror_main", 13.0))
        door_groups.extend(_add_sanctum_doors(m, -69.0, top_y + 10.0, 28.0, 16.5, 38.0))
        for sgn, side in ((-1, "l"), (1, "r")):
            # 左右副镜
            mname = f"mirror_side_{side}"
            add_sacred_mirror(m, mname, (sgn * 40.0, top_y + 34.0, -68.0), radius=8.5, yaw_deg=-sgn * 26.0, with_halo=False)
            mirror_groups.append((mname, 9.0))
            swing = [f"wing_{side}_lamp_{k}" for k in range(3)]
            add_wing_corridor(m, side, x_inner=70.0, z_center=-6.0, y_base=4.0, depth_x=24.0, length_z=92.0, col_h=44.0, tier=4, swing_groups=swing)
            sway_groups.extend(swing)
            bname = f"banner_{side}"
            add_banner(m, bname, (sgn * 56.0, top_y + 62.0, -64.0), width=10.5, height=30.0, yaw_deg=-sgn * 24.0)
            sway_groups.append(bname)
            m.profile_mesh(
                f"bpost_{side}",
                center=(sgn * 56.0, top_y, -64.0),
                sides=8,
                rings=[(0.0, 3.2), (65.0, 2.4)],
                materials=["lacquer_red"],
                caps=("stone_trim", "gold_metal"),
            )
            add_stone_lantern(m, f"lantern_front_{side}", sgn * 42.0, 4.0, 78.0, scale=1.15)
            add_stone_lantern(m, f"lantern_mid_{side}", sgn * 62.0, 4.0, 56.0, scale=1.0)
            _add_gohei_staff(m, f"gohei_{side}", sgn * 32.0, top_y, -56.0, 30.0)
            gohei_groups.append((f"gohei_{side}", sgn))

    else:
        # T5: 高天原降神殿：双层飞檐御殿主屏 + 巨型八咫镜 + 日月副镜 + 双层翼廊角楼 + 迎神双柱
        shides = [f"shide_main_{i}" for i in range(7)]
        add_torii_gate(m, "t5_gate", 0, top_y, -94.0, span_x=96.0, height=94.0, red=True, shide_groups=shides)
        sway_groups.extend(shides)
        # 北侧二层飞檐神顶（稳稳坐落在主神门与后撑柱之上，远离中央天井）
        for sgn, side in ((-1, "l"), (1, "r")):
            m.profile_mesh(
                f"t5_back_col_{side}",
                center=(sgn * 44.0, top_y, -108.0),
                sides=8,
                rings=[(0.0, 4.6), (89.0, 3.8)],
                materials=["lacquer_red"],
                caps=("stone_trim", "gold_metal"),
                phase_deg=22.5,
            )
            m.cube(
                f"t5_back_tie_{side}",
                center=(sgn * 44.0, top_y + 88.0, -101.0),
                size=(5.2, 5.2, 16.0),
                side_mat="lacquer_dark",
                top_mat="gold_metal",
            )
        m.sloped_ramp_mesh(
            "t5_back_roof",
            center=(0, top_y + 90.0, -100.0),
            width=112.0,
            length=28.0,
            h_low=3.6,
            h_high=18.0,
            direction="+Z",
            top_mat="roof_slate",
            side_mat="lacquer_dark",
        )
        m.cube("t5_back_ridge", center=(0, top_y + 109.0, -112.0), size=(116.0, 4.2, 4.2), side_mat="gold_metal", top_mat="gold_metal")
        m.cube("t5_shrine_dais", center=(0, top_y + 6.0, -98.0), size=(74.0, 12.0, 22.0), side_mat="stone_trim", top_mat="violet_silk")

        add_sacred_mirror(m, "mirror_main", (0, top_y + 52.0, -88.0), radius=18.5, with_halo=True)
        mirror_groups.append(("mirror_main", 16.0))
        door_groups.extend(_add_sanctum_doors(m, -83.0, top_y + 12.0, 34.0, 19.0, 46.0))

        for sgn, side in ((-1, "l"), (1, "r")):
            # 左右日月副镜
            mname = f"mirror_side_{side}"
            add_sacred_mirror(m, mname, (sgn * 48.0, top_y + 40.0, -82.0), radius=10.5, yaw_deg=-sgn * 28.0, with_halo=True)
            mirror_groups.append((mname, 11.0))
            # 东西翼廊
            swing = [f"wing_{side}_lamp_{k}" for k in range(3)]
            add_wing_corridor(m, side, x_inner=84.0, z_center=-6.0, y_base=4.0, depth_x=28.0, length_z=116.0, col_h=52.0, tier=5, swing_groups=swing)
            sway_groups.extend(swing)
            # 南端角楼顶饰（左右前翼高塔，形成宏大殿宇轮廓）
            m.profile_mesh(
                f"t5_tower_{side}",
                center=(sgn * 98.0, 4.0, 62.0),
                sides=8,
                rings=[(0.0, 14.0), (52.0, 12.0), (56.0, 18.0), (70.0, 6.0), (76.0, 1.5)],
                materials=["lacquer_red", "lacquer_dark", "roof_slate", "gold_metal"],
                caps=("stone_white", "gold_metal"),
                phase_deg=22.5,
            )
            # 紫宸高幡（每侧两面）
            for bi, (bx, bz, bh) in enumerate(((sgn * 66.0, -78.0, 74.0), (sgn * 54.0, 88.0, 60.0))):
                bname = f"banner_{side}_{bi}"
                add_banner(m, bname, (bx, top_y + bh, bz), width=11.0, height=32.0, yaw_deg=-sgn * (24.0 if bi == 0 else -18.0))
                sway_groups.append(bname)
                m.profile_mesh(
                    f"bpost_{side}_{bi}",
                    center=(bx, 4.0 if bi == 1 else top_y, bz),
                    sides=8,
                    rings=[(0.0, 3.6), (bh + (4.0 if bi == 1 else 2.0), 2.5)],
                    materials=["lacquer_red"],
                    caps=("stone_trim", "gold_metal"),
                )
            add_stone_lantern(m, f"lantern_front_{side}", sgn * 38.0, 4.0, 102.0, scale=1.25)
            add_stone_lantern(m, f"lantern_mid_{side}", sgn * 72.0, 4.0, 72.0, scale=1.1)
            _add_gohei_staff(m, f"gohei_{side}", sgn * 36.0, top_y, -68.0, 34.0)
            gohei_groups.append((f"gohei_{side}", sgn))
    m.pop_group()

    # 3. 祭品台布局（严格匹配累计供位数：T1=4, T2=8, T3=12, T4=16, T5=20）
    # 所有供位坐标避开中央核心半径 >= 26，避开正面 (+Z) 参道 |x| < 16，间距 >= 32
    pedestal_specs: dict[int, list[tuple[float, float, float]]] = {
        1: [
            # 4 座：环绕内坛四角
            (28.0, top_y, 18.0),
            (30.0, top_y, -16.0),
            (-30.0, top_y, -16.0),
            (-28.0, top_y, 18.0),
        ],
        2: [
            # 8 座：内坛 4 + 外侧翼 4
            (28.0, top_y, 18.0),
            (32.0, top_y, -16.0),
            (-32.0, top_y, -16.0),
            (-28.0, top_y, 18.0),
            (50.0, 4.0, 26.0),
            (52.0, 4.0, -8.0),
            (-52.0, 4.0, -8.0),
            (-50.0, 4.0, 26.0),
        ],
        3: [
            # 12 座：内坛 4 + 中庭弧 4 + 外庭前侧 4
            (30.0, top_y, 20.0),
            (34.0, top_y, -18.0),
            (-34.0, top_y, -18.0),
            (-30.0, top_y, 20.0),
            (46.0, top_y, 38.0),
            (46.0, top_y, -38.0),
            (-46.0, top_y, -38.0),
            (-46.0, top_y, 38.0),
            (42.0, 4.0, 60.0),
            (48.0, 4.0, 2.0),
            (-48.0, 4.0, 2.0),
            (-42.0, 4.0, 60.0),
        ],
        4: [
            # 16 座：内坛 4 + 中环 6 + 外环 6
            (30.0, top_y, 20.0),
            (34.0, top_y, -20.0),
            (-34.0, top_y, -20.0),
            (-30.0, top_y, 20.0),
            (52.0, top_y, 36.0),
            (56.0, top_y, 0.0),
            (52.0, top_y, -38.0),
            (-52.0, top_y, -38.0),
            (-56.0, top_y, 0.0),
            (-52.0, top_y, 36.0),
            (32.0, 4.0, 64.0),
            (60.0, 4.0, 62.0),
            (36.0, top_y, -56.0),
            (-36.0, top_y, -56.0),
            (-60.0, 4.0, 62.0),
            (-32.0, 4.0, 64.0),
        ],
        5: [
            # 20 座：内坛 4 + 中环 8 + 外庭 8（动线宽裕，无任何重合）
            (32.0, top_y, 20.0),
            (34.0, top_y, -20.0),
            (-34.0, top_y, -20.0),
            (-32.0, top_y, 20.0),
            (56.0, top_y, 40.0),
            (62.0, top_y, 12.0),
            (62.0, top_y, -20.0),
            (54.0, top_y, -50.0),
            (-54.0, top_y, -50.0),
            (-62.0, top_y, -20.0),
            (-62.0, top_y, 12.0),
            (-56.0, top_y, 40.0),
            (32.0, top_y, 68.0),
            (64.0, 4.0, 74.0),
            (76.0, 4.0, 36.0),
            (76.0, 4.0, -36.0),
            (-76.0, 4.0, -36.0),
            (-76.0, 4.0, 36.0),
            (-64.0, 4.0, 74.0),
            (-32.0, top_y, 68.0),
        ],
    }

    preview_cycle = ("token", "rod", "token", "axe")
    for idx, (px, py, pz) in enumerate(pedestal_specs[tier]):
        slot_pos = add_pedestal(m, idx, px, py, pz, tier, preview_kind=preview_cycle[idx % len(preview_cycle)])
        slots.append(slot_pos)

    # 4. 5 秒 blessing 演出专用神恩光符机关（半径 >= 28，静息完全藏于基坛 Y=0.8..6.8 内部）
    sigil_r = 28.0 if tier <= 2 else (34.0 if tier <= 4 else 40.0)
    sigil_n = 4 if tier == 1 else (6 if tier <= 3 else 8)
    blessing_sigils = add_blessing_fx(m, tier, ring_radius=sigil_r, y_hide=3.8, num_petals=sigil_n)

    # 5. 双动画（idle 6.0s + blessing 5.0s）
    clips = build_clips(
        m.ns,
        slot_count=len(slots),
        sway_groups=sway_groups,
        mirror_groups=mirror_groups,
        door_groups=door_groups,
        blessing_sigils=blessing_sigils,
        gohei_groups=gohei_groups,
        tier=tier,
    )
    return m, slots, clips


# =============================================================================
# 6. 动画关键帧采样渲染（用于生成 5 秒 blessing 演出分镜预览图）
# =============================================================================


def _eval_track(kfs: list[dict], channel: str, t: float) -> tuple[float, float, float]:
    pts = [k for k in kfs if k["channel"] == channel]
    default = (1.0, 1.0, 1.0) if channel == "scale" else (0.0, 0.0, 0.0)
    if not pts:
        return default
    pts.sort(key=lambda k: k["time"])
    if t <= pts[0]["time"]:
        dp = pts[0]["data_points"][0]
        return float(dp["x"]), float(dp["y"]), float(dp["z"])
    if t >= pts[-1]["time"]:
        dp = pts[-1]["data_points"][0]
        return float(dp["x"]), float(dp["y"]), float(dp["z"])
    for a, b in zip(pts, pts[1:]):
        if a["time"] <= t <= b["time"]:
            u = (t - a["time"]) / max(1e-6, b["time"] - a["time"])
            da, db = a["data_points"][0], b["data_points"][0]
            return (
                float(da["x"]) + (float(db["x"]) - float(da["x"])) * u,
                float(da["y"]) + (float(db["y"]) - float(da["y"])) * u,
                float(da["z"]) + (float(db["z"]) - float(da["z"])) * u,
            )
    return default


def _sample_animated_doc(doc: dict, anim_name: str, t: float) -> dict:
    """将指定动画在时间 t 的骨骼变换烘焙到临时副本的网格/立方体上，用于静态光栅分镜预览。"""
    import copy

    sampled = copy.deepcopy(doc)
    anim = next(a for a in sampled["animations"] if a["name"] == anim_name)
    animators = anim["animators"]

    elem_by_uuid = {e["uuid"]: e for e in sampled["elements"]}

    def apply_node(node: Any, parent_mat: np.ndarray, parent_trans: np.ndarray) -> None:
        if isinstance(node, str):
            e = elem_by_uuid.get(node)
            if not e:
                return
            if e.get("type") == "mesh":
                for k, v in e["vertices"].items():
                    p = np.array(v, dtype=float)
                    p2 = parent_mat @ p + parent_trans
                    e["vertices"][k] = [float(p2[0]), float(p2[1]), float(p2[2])]
            else:
                # 立方体按 8 顶点转为近似旋转平移（仅用于分镜可视化）
                f = np.array(e["from"], dtype=float)
                t_ = np.array(e["to"], dtype=float)
                c = (f + t_) * 0.5
                half = (t_ - f) * 0.5
                # 估算局部缩放
                sx = np.linalg.norm(parent_mat[:, 0])
                sy = np.linalg.norm(parent_mat[:, 1])
                sz = np.linalg.norm(parent_mat[:, 2])
                c2 = parent_mat @ c + parent_trans
                half2 = np.array([half[0] * sx, half[1] * sy, half[2] * sz])
                e["from"] = [float(c2[0] - half2[0]), float(c2[1] - half2[1]), float(c2[2] - half2[2])]
                e["to"] = [float(c2[0] + half2[0]), float(c2[1] + half2[1]), float(c2[2] + half2[2])]
                if "origin" in e:
                    o2 = parent_mat @ np.array(e["origin"], dtype=float) + parent_trans
                    e["origin"] = [float(o2[0]), float(o2[1]), float(o2[2])]
            return

        guuid = node["uuid"]
        origin = np.array(node.get("origin", [0, 0, 0]), dtype=float)
        kfs = animators.get(guuid, {}).get("keyframes", [])
        px, py, pz = _eval_track(kfs, "position", t)
        rx, ry, rz = _eval_track(kfs, "rotation", t)
        sx, sy, sz = _eval_track(kfs, "scale", t)

        # 局部变换: p' = R * S * (p - origin) + origin + pos
        local_m = rot_matrix_zyx(rx, ry, rz) @ np.diag([sx, sy, sz])
        local_t = origin + np.array([px, py, pz], dtype=float) - local_m @ origin

        new_m = parent_mat @ local_m
        new_t = parent_mat @ local_t + parent_trans
        for child in node.get("children", []):
            apply_node(child, new_m, new_t)

    I = np.eye(3, dtype=float)
    Z = np.zeros(3, dtype=float)
    for root in sampled["outliner"]:
        apply_node(root, I, Z)
    return sampled


def render_blessing_storyboard(doc: dict, atlas: np.ndarray, out_path: Path) -> None:
    times = [
        (0.0, "t=0.0s Rest / Start"),
        (1.0, "t=1.0s Doors Open & Sigils Rise"),
        (2.4, "t=2.4s Divine Convergence"),
        (3.0, "t=3.0s Blessing Zenith"),
        (4.4, "t=4.4s Graceful Return"),
    ]
    w, h = 420, 380
    sheet = Image.new("RGB", (w * len(times), h + 42), BG_RGB)
    draw = ImageDraw.Draw(sheet)
    draw.text((16, 12), "Kami no Megumi T5 -- blessing (5.0s Ascension / Reforge FX Storyboard)", fill=(242, 224, 152))

    for idx, (t, label) in enumerate(times):
        sdoc = _sample_animated_doc(doc, "blessing", t)
        faces = extract_scene_faces(sdoc, hide_preview=False)
        img = render_view(faces, atlas, w, h, center=(0, 48, -10), span=235, yaw_deg=32, pitch_deg=24, label=label, bg_rgb=BG_RGB)
        sheet.paste(img, (idx * w, 42))
    sheet.save(out_path)


def render_5tier_slot_map(
    tier_titles: list[str],
    all_stats: dict[str, dict],
    out_path: Path,
) -> None:
    """绘制 T1-T5 全部 5 阶的完整供位编号俯视图（5 格并排，纯 ASCII 零乱码）。"""
    pw, ph = 360, 390
    header_h = 44
    img = Image.new("RGB", (pw * 5, ph + header_h), (20, 22, 32))
    draw = ImageDraw.Draw(img)
    draw.text(
        (16, 14),
        "Kami no Megumi (kami_no_megumi_circle) T1-T5 Pedestal Slot Map  |  +Z Front (Down)  |  slotOrder TBD by Dev",
        fill=(235, 225, 190),
    )

    for idx, title in enumerate(tier_titles):
        st = all_stats[f"tier_{idx}"]
        x0 = idx * pw
        y0 = header_h
        draw.rectangle([x0 + 4, y0 + 4, x0 + pw - 5, y0 + ph - 5], fill=(26, 29, 42), outline=(66, 74, 102))
        size_b = st["static_size_blocks"]
        draw.text((x0 + 14, y0 + 12), f"{title}", fill=(240, 238, 248))
        draw.text(
            (x0 + 14, y0 + 28),
            f"Size: {size_b[0]:.1f}x{size_b[2]:.1f}x{size_b[1]:.1f} blk | {st['pedestal_count']} slots",
            fill=(165, 178, 206),
        )

        cx = x0 + pw // 2
        cy = y0 + 210
        span_u = max(110.0, max(abs(st["bbox_min_units"][0]), abs(st["bbox_max_units"][0]), abs(st["bbox_min_units"][2]), abs(st["bbox_max_units"][2])) * 1.15)
        scale = 132.0 / span_u

        # 网格与中央玩家净空圆 (R=20 模型单位 = 1.25 格半径)
        r_clear = int(20.0 * scale)
        draw.ellipse([cx - r_clear, cy - r_clear, cx + r_clear, cy + r_clear], outline=(110, 180, 255), width=2)

        # +Z 正面参道指示线
        draw.line([(cx, cy), (cx, y0 + ph - 32)], fill=(96, 176, 232), width=2)
        draw.text((cx - 28, y0 + ph - 26), "+Z Front", fill=(120, 198, 248))

        # 核心原点
        draw.ellipse([cx - 6, cy - 6, cx + 6, cy + 6], fill=(168, 112, 238), outline=(255, 255, 255))
        draw.text((cx - 24, cy - 20), "Core(0,0)", fill=(224, 198, 255))

        # 逐槽绘制
        for sid, (sx, sy, sz) in enumerate(st["slots"]):
            px = int(cx + sx * scale)
            py = int(cy + sz * scale)
            draw.ellipse([px - 9, py - 9, px + 9, py + 9], fill=(232, 188, 76), outline=(255, 248, 210))
            tx = px - (6 if sid >= 10 else 3)
            draw.text((tx, py - 5), str(sid), fill=(24, 20, 18))

    img.save(out_path)


# =============================================================================
# 7. 绕序复检与主流程
# =============================================================================


def check_mesh_winding(doc: dict) -> dict[str, int]:
    total_meshes = 0
    reversed_faces = 0
    repaired_caps = 0
    errors = 0
    for elem in doc["elements"]:
        if elem.get("type") == "mesh":
            total_meshes += 1
            try:
                _, rep = outward_mesh(elem)
                reversed_faces += rep.reversed_faces
                repaired_caps += rep.repaired_caps
            except Exception as exc:
                errors += 1
                print(f"  [WARN] winding check failed on {elem.get('name')}: {exc}")
    return {
        "total_meshes": total_meshes,
        "reversed_faces": reversed_faces,
        "repaired_caps": repaired_caps,
        "errors": errors,
    }


def main() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    atlas_img = make_atlas()
    atlas_path = OUT_DIR / ATLAS_FILENAME
    atlas_img.save(atlas_path)
    atlas_np = np.array(atlas_img)

    buf = io.BytesIO()
    atlas_img.save(buf, format="PNG")
    atlas_b64 = base64.b64encode(buf.getvalue()).decode("ascii")

    tier_titles = [
        "T1 Shrine Dais (4 slots)",
        "T2 Mirror Court (8 slots)",
        "T3 Shishin Sanctuary (12 slots)",
        "T4 Yaoyorozu Precinct (16 slots)",
        "T5 Takamagahara Sanctum (20 slots)",
    ]
    docs: list[dict] = []
    all_stats: dict[str, dict] = {}
    slot_labels: list[list[str]] = []
    summary: dict[str, Any] = {}

    for idx, tier in enumerate((1, 2, 3, 4, 5)):
        m, slots, clips = build_tier(tier)
        doc = make_bbmodel_doc(m, ATLAS_FILENAME, atlas_b64, clips)
        # 将 blessing 动画标记为单次播放 (loop="once")
        for anim in doc["animations"]:
            if anim["name"] == "blessing":
                anim["loop"] = "once"

        bb_path = OUT_DIR / f"kami_no_megumi_t{tier}.bbmodel"
        bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

        stats = compute_stats(doc, slots)
        winding = check_mesh_winding(doc)
        stats["winding"] = winding
        all_stats[f"tier_{idx}"] = stats
        summary[f"T{tier}"] = {
            "file": bb_path.name,
            "slots": len(slots),
            "total_quads": stats["total_quads"],
            "static_quads": stats["static_quads"],
            "dynamic_quads": stats["dynamic_quads"],
            "static_size_blocks": stats["static_size_blocks"],
            "bbox_min_units": stats["bbox_min_units"],
            "bbox_max_units": stats["bbox_max_units"],
            "winding": winding,
            "clips": [{"name": a["name"], "length": a["length"], "loop": a["loop"]} for a in doc["animations"]],
        }
        slot_labels.append([f"S{i}" for i in range(len(slots))])
        docs.append(doc)

        render_5in1_sheet(
            doc,
            atlas_np,
            stats,
            f"Kami no Megumi {tier_titles[idx]}",
            OUT_DIR / f"preview_t{tier}.png",
            bg_rgb=BG_RGB,
        )
        print(
            f"[T{tier}] slots={len(slots):2d} quads={stats['total_quads']:4d} "
            f"(static={stats['static_quads']}, dyn={stats['dynamic_quads']}) "
            f"size={stats['static_size_blocks']} winding={winding}"
        )

    # 五阶并排对比与完整 5 阶槽位定位图
    build_lineup_and_preview(
        NS,
        "kami_no_megumi",
        ATLAS_FILENAME,
        docs,
        tier_titles,
        "Kami no Megumi (kami_no_megumi_circle) T1-T5 Progression Lineup",
        atlas_np,
        atlas_b64,
        OUT_DIR,
        bg_rgb=BG_RGB,
    )
    render_5tier_slot_map(tier_titles, all_stats, OUT_DIR / "slot_map.png")

    # 额外渲染 T5 的 5 秒 blessing 演出分镜图
    render_blessing_storyboard(docs[-1], atlas_np, OUT_DIR / "blessing_storyboard_t5.png")

    (OUT_DIR / "stats.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
    print("Done! Generated all 5 tiers, atlas, previews, slot map, lineup, and blessing storyboard.")


if __name__ == "__main__":
    main()
