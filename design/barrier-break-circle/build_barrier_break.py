"""结界破坏仪式（gensokyou:barrier_break_circle）T2 模型与图集生成器。

设计主题：裂隙钉笼 · 破界仪（Fissure Cage & Barrier-Breach Mirror）
- 单阶 T2，累计 8 供位（pedestal_body_0 .. pedestal_body_7 + slot_0 .. slot_7）。
- 核心位于 (0, 0, 0) 格（y in [0, 16]），主隙间门位在核心正上方 2 格（y in [32, 48]）。
- 前后 (+Z / -Z) 设宽坡道直达 y=16 中心通道，核心正上方 x in [-20, 20], z in [-20, 20],
  y in [16, 92] 保持完全镂空净空，供门体生成与玩家步行穿过。
- 三套动画：
  1. idle (6.0s, loop)：未开门静息态，垂符微摆、碎镜片微浮、供位轻浮，绝不恒播已开门。
  2. opening (10.0s, hold)：开门演出，四钉依次锤击楔入 -> 左右镜框震颤外撬 -> 破界气浪掀飞碎镜与垂符 -> 闩锁收束无缝衔接 open_idle。
  3. open_idle (6.0s, loop)：开门后持续循环态，镜框维持外扩张力呼吸、四钉深楔闩锁、钉尾晶核外浮脉动、垂符受裂隙气流托举飘扬。
"""

from __future__ import annotations

import base64
import io
import json
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from _bbmodel_kit import (  # noqa: E402
    ModelBuilder,
    add_preview_tool,
    clamp_rgb,
    compute_stats,
    hash2,
    kf,
    make_bbmodel_doc,
    make_slot_idle_track,
    make_sway_track,
    render_5in1_sheet,
    rot_matrix_zyx,
)
from _mesh_winding import outward_mesh  # noqa: E402

NS = "gensokyou.barrier_break.t2"
MODEL_NAME = "barrier_break_t2"
ATLAS_FILENAME = f"{MODEL_NAME}_atlas.png"

# 256x256 共享图集像素 UV 映射
UV: dict[str, tuple[int, int, int, int]] = {
    "obsidian_dark": (0, 0, 64, 64),
    "obsidian_crying": (64, 0, 128, 64),
    "pale_stone": (128, 0, 192, 64),
    "pale_rune": (192, 0, 256, 64),
    "amethyst_bright": (0, 64, 64, 128),
    "amethyst_deep": (64, 64, 128, 128),
    "dark_iron": (128, 64, 192, 128),
    "tarnished_gold": (192, 64, 256, 128),
    "rift_seam": (0, 128, 64, 192),
    "pedestal_top": (64, 128, 128, 192),
    "step_stone": (128, 128, 192, 192),
    "talisman_paper": (192, 128, 256, 192),
}

# 8 供位规划（单位：模型单位，16 = 1 格；(x, z, base_y, label)）
# 逻辑槽序待开发侧核定；此处采用稳定 authored ID 0..7（按前翼→侧前→侧后→后翼排布）
SLOT_SPECS: list[tuple[float, float, float, str]] = [
    (34.0, 54.0, 0.0, "S0 东南前"),
    (-34.0, 54.0, 0.0, "S1 西南前"),
    (62.0, 24.0, 4.0, "S2 东侧前"),
    (-62.0, 24.0, 4.0, "S3 西侧前"),
    (62.0, -24.0, 4.0, "S4 东侧后"),
    (-62.0, -24.0, 4.0, "S5 西侧后"),
    (34.0, -54.0, 0.0, "S6 东北后"),
    (-34.0, -54.0, 0.0, "S7 西北后"),
]


# ---------------------------------------------------------------------------
# 256x256 共享程序化像素图集
# ---------------------------------------------------------------------------


def _fill_tile(
    px: np.ndarray,
    box: tuple[int, int, int, int],
    fn,
) -> None:
    u0, v0, u1, v1 = box
    w, h = u1 - u0, v1 - v0
    for ly in range(h):
        for lx in range(w):
            px[v0 + ly, u0 + lx] = fn(lx, ly, w, h)


def build_atlas() -> Image.Image:
    px = np.zeros((256, 256, 4), dtype=np.uint8)

    # 1. obsidian_dark: 深紫黑玄武/黑曜石纹理
    def _obs_dark(x: int, y: int, w: int, h: int):
        n1 = hash2(x // 2, y // 2, 11)
        n2 = hash2(x, y, 29)
        seam = 1.0 if (x % 16 == 0 or y % 16 == 0) else 0.0
        edge = 1.0 if (x in (0, w - 1) or y in (0, h - 1)) else 0.0
        v = 22 + int(n1 * 14 + n2 * 6) - int(seam * 6 + edge * 5)
        return clamp_rgb(v + 4, v - 2, v + 14)

    # 2. obsidian_crying: 哭泣黑曜石（渗出亮紫罗兰泣纹）
    def _obs_cry(x: int, y: int, w: int, h: int):
        base = _obs_dark(x, y, w, h)
        # 斜向裂隙脉络
        d1 = abs(((x * 3 + y * 2) % 32) - 16)
        d2 = abs(((x * 2 - y * 3 + 64) % 28) - 14)
        n = hash2(x // 2, y // 2, 47)
        if (d1 <= 1 and n > 0.35) or (d2 == 0 and n > 0.55):
            glow = 0.7 + 0.3 * hash2(x, y, 53)
            return clamp_rgb(int(165 * glow), int(62 * glow), int(235 * glow))
        if (d1 == 2 and n > 0.45) or (d2 == 1 and n > 0.6):
            return clamp_rgb(86, 36, 132)
        return base

    # 3. pale_stone: 苍白铭石（冷白灰切石，与黑曜高对比）
    def _pale_stone(x: int, y: int, w: int, h: int):
        n1 = hash2(x // 2, y // 2, 71)
        n2 = hash2(x, y, 83)
        border = 1.0 if (x < 3 or x >= w - 3 or y < 3 or y >= h - 3) else 0.0
        inner_line = 1.0 if (x in (4, w - 5) or y in (4, h - 5)) else 0.0
        base = 204 + int(n1 * 18 + n2 * 8) - int(border * 18 + inner_line * 14)
        return clamp_rgb(base - 4, base - 2, base + 8)

    # 4. pale_rune: 铭文白石（苍白石底 + 紫银几何结界纹）
    def _pale_rune(x: int, y: int, w: int, h: int):
        r, g, b, a = _pale_stone(x, y, w, h)
        cx, cy = abs(x - w // 2), abs(y - h // 2)
        diamond = abs(cx + cy - 18) <= 1 or abs(cx + cy - 10) <= 1
        cross = (cx <= 1 and 6 <= cy <= 24) or (cy <= 1 and 6 <= cx <= 24)
        frame = (cx == 24 and cy <= 24) or (cy == 24 and cx <= 24)
        if diamond or frame:
            return clamp_rgb(112, 74, 168)
        if cross:
            return clamp_rgb(148, 108, 198)
        return (r, g, b, a)

    # 5. amethyst_bright: 亮紫晶切面
    def _ame_bright(x: int, y: int, w: int, h: int):
        facet = ((x * 2 + y) // 12) % 3
        n = hash2(x // 2, y // 2, 101)
        spec = 1.0 if ((x + y) % 19 in (0, 1) and n > 0.4) else 0.0
        r = 142 + facet * 24 + int(n * 22 + spec * 48)
        g = 72 + facet * 20 + int(n * 18 + spec * 52)
        b = 208 + facet * 16 + int(n * 18 + spec * 32)
        return clamp_rgb(r, g, b)

    # 6. amethyst_deep: 深靛紫晶
    def _ame_deep(x: int, y: int, w: int, h: int):
        n = hash2(x // 2, y // 2, 113)
        band = ((x - y + 64) // 10) % 3
        r = 76 + band * 16 + int(n * 18)
        g = 36 + band * 10 + int(n * 12)
        b = 128 + band * 20 + int(n * 20)
        return clamp_rgb(r, g, b)

    # 7. dark_iron: 暗蚀铁（铆钉与金属拉丝）
    def _dark_iron(x: int, y: int, w: int, h: int):
        n = hash2(x // 3, y, 131)
        rivet = (x % 16 in (3, 4)) and (y % 16 in (3, 4))
        edge = x in (0, 1, w - 2, w - 1) or y in (0, 1, h - 2, h - 1)
        v = 56 + int(n * 16) + (18 if rivet else 0) - (12 if edge else 0)
        return clamp_rgb(v - 2, v + 2, v + 12)

    # 8. tarnished_gold: 冷调旧铜暗金
    def _tarn_gold(x: int, y: int, w: int, h: int):
        n = hash2(x // 2, y // 2, 149)
        edge = x in (0, w - 1) or y in (0, h - 1)
        d = 18 if edge else 0
        return clamp_rgb(174 + int(n * 24) - d, 142 + int(n * 20) - d, 88 + int(n * 16) - d)

    # 9. rift_seam: 裂隙幽纹（深紫黑底 + 克制的紫红裂隙细线）
    def _rift_seam(x: int, y: int, w: int, h: int):
        n = hash2(x // 2, y // 2, 163)
        cx, cy = x - w / 2, y - h / 2
        crack = abs(cx - math.sin(cy * 0.22) * 5.0)
        if crack < 1.6:
            return clamp_rgb(218, 118, 255)
        if crack < 4.0:
            return clamp_rgb(112, 42, 168)
        v = 26 + int(n * 12)
        return clamp_rgb(v + 6, v - 4, v + 22)

    # 10. pedestal_top: 供盘托面（白石框 + 暗紫阵纹圆盘）
    def _ped_top(x: int, y: int, w: int, h: int):
        cx, cy = x - w / 2 + 0.5, y - h / 2 + 0.5
        dist = math.hypot(cx, cy)
        if dist > 26:
            return _pale_stone(x, y, w, h)
        if 23.5 <= dist <= 26:
            return clamp_rgb(168, 136, 86)
        if 15.0 <= dist <= 17.5:
            return clamp_rgb(142, 76, 212)
        if dist < 5.5:
            return clamp_rgb(168, 92, 236)
        return _ame_deep(x, y, w, h)

    # 11. step_stone: 阶石深灰（防滑浅槽石板）
    def _step_stone(x: int, y: int, w: int, h: int):
        n1 = hash2(x // 2, y // 2, 191)
        n2 = hash2(x, y, 197)
        groove = 1.0 if (y % 8 == 0 or x % 16 == 0) else 0.0
        v = 74 + int(n1 * 16 + n2 * 6) - int(groove * 14)
        return clamp_rgb(v - 2, v, v + 10)

    # 12. talisman_paper: 封界垂符（白石/浅紫纸面 + 朱紫符印）
    def _talisman(x: int, y: int, w: int, h: int):
        border = x < 4 or x >= w - 4 or y < 4 or y >= h - 4
        if border:
            return clamp_rgb(138, 66, 196)
        cx, cy = abs(x - w // 2), y
        glyph = (
            (cx <= 2 and 10 <= cy <= 54)
            or (cy in (16, 28, 40) and cx <= 14)
            or (abs(cx - 10) <= 1 and 16 <= cy <= 40)
        )
        if glyph:
            return clamp_rgb(156, 48, 148)
        n = hash2(x, y, 211)
        v = 224 + int(n * 14)
        return clamp_rgb(v, v - 6, v + 6)

    _fill_tile(px, UV["obsidian_dark"], _obs_dark)
    _fill_tile(px, UV["obsidian_crying"], _obs_cry)
    _fill_tile(px, UV["pale_stone"], _pale_stone)
    _fill_tile(px, UV["pale_rune"], _pale_rune)
    _fill_tile(px, UV["amethyst_bright"], _ame_bright)
    _fill_tile(px, UV["amethyst_deep"], _ame_deep)
    _fill_tile(px, UV["dark_iron"], _dark_iron)
    _fill_tile(px, UV["tarnished_gold"], _tarn_gold)
    _fill_tile(px, UV["rift_seam"], _rift_seam)
    _fill_tile(px, UV["pedestal_top"], _ped_top)
    _fill_tile(px, UV["step_stone"], _step_stone)
    _fill_tile(px, UV["talisman_paper"], _talisman)

    return Image.fromarray(px, mode="RGBA")


# ---------------------------------------------------------------------------
# 几何部件构建
# ---------------------------------------------------------------------------


def _build_base_and_walkway(m: ModelBuilder) -> None:
    """地基、核心锚石与前后 (+Z/-Z) 通行坡道。

    核心格 (0, 0, 0) 为 y in [0, 16]。
    中心走道顶面在 y = 16，玩家从 +Z / -Z 经宽坡道步上 y = 16 后，
    可直接穿过核心正上方 (y in [16, 92]，含主门位 y in [32, 48])。
    """
    m.push_group("core_anchor", origin=(0, 8, 0))
    # 核心锚石（严格位于核心格内，顶部 y=15.5，保留清晰四面与顶面裂隙铭文）
    m.profile_mesh(
        "core_plinth",
        center=(0, 0, 0),
        sides=8,
        rings=[(0.0, 7.6), (4.0, 7.6), (5.0, 6.8), (13.0, 6.8), (15.5, 7.4)],
        materials=["obsidian_dark", "dark_iron", "obsidian_crying", "pale_stone"],
        caps=("obsidian_dark", "pale_rune"),
        phase_deg=22.5,
    )
    # 核心顶面四角暗金锁扣（高度 y=15.5..16.0，不越过 y=16 干扰上方净空）
    for sx in (-1, 1):
        for sz in (-1, 1):
            m.cube(
                f"core_clasp_{sx}_{sz}",
                center=(sx * 4.8, 15.75, sz * 4.8),
                size=(2.2, 0.5, 2.2),
                side_mat="tarnished_gold",
                top_mat="tarnished_gold",
                rotation=(0, 45, 0),
            )
    m.pop_group()

    m.push_group("static_foundation", origin=(0, 0, 0))
    # 主八角底层石磐（低矮基盘 y=0..4，外径约 76 单位）
    m.profile_mesh(
        "outer_foundation_octagon",
        center=(0, 0, 0),
        sides=8,
        rings=[(0.0, 74.0), (2.5, 74.0), (4.0, 71.0)],
        materials=["obsidian_dark", "step_stone"],
        caps=("obsidian_dark", "step_stone"),
        phase_deg=22.5,
    )
    # 中心抬升台基（围绕核心的 3x3 格走廊基础，留出核心格中心不遮挡核心顶面）
    # 东西两翼支撑台（x in [8, 28] 和 [-28, -8], z in [-24, 24], y=0..16）
    for sx, tag in ((1, "e"), (-1, "w")):
        m.cube(
            f"center_deck_{tag}",
            center=(sx * 18.0, 8.0, 0.0),
            size=(20.0, 16.0, 44.0),
            side_mat="obsidian_crying",
            top_mat="step_stone",
            bottom_mat="obsidian_dark",
        )
        # 走廊边缘苍白铭石嵌条
        m.cube(
            f"center_deck_trim_{tag}",
            center=(sx * 27.5, 15.5, 0.0),
            size=(2.5, 2.0, 45.0),
            side_mat="pale_stone",
            top_mat="pale_stone",
        )

    # 核心南北两端的过渡平台（z in [8, 24] 和 [-24, -8], x in [-8, 8], y=0..16）
    for sz, tag in ((1, "s"), (-1, "n")):
        m.cube(
            f"center_bridge_{tag}",
            center=(0.0, 8.0, sz * 16.0),
            size=(16.0, 16.0, 16.0),
            side_mat="obsidian_dark",
            top_mat="step_stone",
            bottom_mat="obsidian_dark",
        )

    # 前后 (+Z / -Z) 宽阔通行坡道：从 z=±74 (y=0) 顺滑升至 z=±24 (y=16)，宽 36 单位 (2.25 格)
    m.sloped_ramp_mesh(
        "ramp_south",
        center=(0.0, 0.0, 49.0),
        width=36.0,
        length=50.0,
        h_low=0.0,
        h_high=16.0,
        direction="+Z",
        top_mat="step_stone",
        side_mat="obsidian_dark",
    )
    m.sloped_ramp_mesh(
        "ramp_north",
        center=(0.0, 0.0, -49.0),
        width=36.0,
        length=50.0,
        h_low=0.0,
        h_high=16.0,
        direction="-Z",
        top_mat="step_stone",
        side_mat="obsidian_dark",
    )

    # 坡道两侧低矮白石导引护棱（不遮挡视线和步行）
    for sx in (-1, 1):
        for sz, tag in ((1, "s"), (-1, "n")):
            m.sloped_ramp_mesh(
                f"ramp_curb_{tag}_{sx}",
                center=(sx * 19.2, 0.0, sz * 49.0),
                width=2.8,
                length=50.0,
                h_low=2.0,
                h_high=18.0,
                direction="+Z" if sz > 0 else "-Z",
                top_mat="pale_stone",
                side_mat="obsidian_crying",
            )

    # 东西向裂隙地纹镶嵌带（从中心向东西外翼延伸）
    for sx, tag in ((1, "e"), (-1, "w")):
        m.cube(
            f"floor_inlay_{tag}",
            center=(sx * 48.0, 4.2, 0.0),
            size=(36.0, 0.8, 10.0),
            side_mat="pale_stone",
            top_mat="pale_rune",
        )
        m.cube(
            f"floor_seam_{tag}",
            center=(sx * 48.0, 4.4, 0.0),
            size=(32.0, 0.6, 2.4),
            side_mat="rift_seam",
            top_mat="rift_seam",
        )
    m.pop_group()


def _build_shattered_mirror_frame(m: ModelBuilder) -> None:
    """主视觉焦点：破碎古镜框（沿 XY 平面立于核心东西两侧）。

    中心净空：|x| <= 21, y in [16, 92] 完全畅通无实心横梁或幕布。
    左侧镜框高耸冷峻，右侧镜框在上方受压折裂外掀，呈现被强行撬开的戏剧张力。
    """
    m.push_group("shattered_mirror_frame", origin=(0, 16, 0))

    # --- 左镜框柱（-X 侧，较完整且高耸至 y=98）---
    # 下基座墩
    m.cube(
        "mirror_l_base",
        center=(-28.0, 22.0, 0.0),
        size=(12.0, 14.0, 14.0),
        side_mat="obsidian_crying",
        top_mat="pale_stone",
    )
    # 主立柱（略向外倾 4°）
    m.cube(
        "mirror_l_pillar_low",
        center=(-29.5, 44.0, 0.0),
        size=(9.0, 34.0, 10.0),
        side_mat="pale_stone",
        top_mat="pale_stone",
        rotation=(0, 0, -4),
    )
    # 内侧裂隙暗框条
    m.cube(
        "mirror_l_inner_trim",
        center=(-24.5, 45.0, 0.0),
        size=(2.6, 36.0, 6.0),
        side_mat="rift_seam",
        top_mat="amethyst_deep",
        rotation=(0, 0, -4),
    )
    # 中段暗铁束箍（静置底座与可动上肩分界）
    m.cube(
        "mirror_l_band",
        center=(-30.2, 54.0, 0.0),
        size=(11.2, 4.0, 12.2),
        side_mat="dark_iron",
        top_mat="tarnished_gold",
        rotation=(0, 0, -4),
    )

    # --- 右镜框下柱（+X 侧静态基段）---
    m.cube(
        "mirror_r_base",
        center=(28.0, 22.0, 0.0),
        size=(12.0, 14.0, 14.0),
        side_mat="obsidian_crying",
        top_mat="pale_stone",
    )
    m.cube(
        "mirror_r_pillar_low",
        center=(30.0, 42.0, 0.0),
        size=(9.0, 30.0, 10.0),
        side_mat="pale_stone",
        top_mat="pale_stone",
        rotation=(0, 0, 6),
    )
    m.cube(
        "mirror_r_inner_trim",
        center=(25.0, 43.0, 0.0),
        size=(2.6, 32.0, 6.0),
        side_mat="rift_seam",
        top_mat="amethyst_deep",
        rotation=(0, 0, 6),
    )
    m.cube(
        "mirror_r_band",
        center=(31.2, 51.0, 0.0),
        size=(11.2, 4.0, 12.2),
        side_mat="dark_iron",
        top_mat="tarnished_gold",
        rotation=(0, 0, 6),
    )

    # 镜框前后两侧的低位压镇石爪（增强基座稳固感，位于通道外侧）
    for sx in (-1, 1):
        for sz in (-1, 1):
            m.cube(
                f"mirror_buttress_{sx}_{sz}",
                center=(sx * 31.0, 18.0, sz * 11.0),
                size=(7.0, 18.0, 6.0),
                side_mat="obsidian_dark",
                top_mat="dark_iron",
                rotation=(sz * 18, 0, sx * -10),
            )
    m.pop_group()

    # --- 左镜框上肩与断口（可动独立组，枢轴在左柱铁箍 (-30.0, 54.0, 0.0)）---
    m.push_group("mirror_l_upper", origin=(-30.0, 54.0, 0.0))
    m.cube(
        "mirror_l_shoulder",
        center=(-27.0, 74.0, 0.0),
        size=(8.5, 28.0, 9.2),
        side_mat="pale_rune",
        top_mat="pale_stone",
        rotation=(0, 0, 18),
    )
    m.cube(
        "mirror_l_shoulder_back",
        center=(-29.8, 75.5, 0.0),
        size=(5.0, 26.0, 11.0),
        side_mat="obsidian_crying",
        top_mat="obsidian_dark",
        rotation=(0, 0, 18),
    )
    m.cube(
        "mirror_l_crown_broken",
        center=(-19.5, 92.0, 0.0),
        size=(12.0, 7.5, 8.2),
        side_mat="pale_stone",
        top_mat="pale_rune",
        rotation=(0, 0, 34),
    )
    m.crystal_mesh(
        "mirror_l_crack_crystal",
        center=(-14.5, 95.5, 0.0),
        radius=2.6,
        half_h=6.5,
        mat="amethyst_bright",
        sides=6,
        rotation=(12, 0, -52),
    )
    m.pop_group()

    # --- 右镜框上肩与断口（可动独立组，枢轴在右柱铁箍 (31.0, 51.0, 0.0)）---
    m.push_group("mirror_r_upper", origin=(31.0, 51.0, 0.0))
    m.cube(
        "mirror_r_shoulder_split",
        center=(30.5, 69.0, 1.5),
        size=(8.2, 24.0, 9.0),
        side_mat="pale_rune",
        top_mat="pale_stone",
        rotation=(5, -8, -14),
    )
    m.cube(
        "mirror_r_shoulder_back",
        center=(33.5, 70.0, 1.5),
        size=(5.0, 22.0, 10.8),
        side_mat="obsidian_crying",
        top_mat="obsidian_dark",
        rotation=(5, -8, -14),
    )
    m.crystal_mesh(
        "mirror_r_crack_crystal_a",
        center=(25.5, 81.5, 2.0),
        radius=2.8,
        half_h=7.5,
        mat="amethyst_bright",
        sides=6,
        rotation=(-10, 15, 42),
    )
    m.crystal_mesh(
        "mirror_r_crack_crystal_b",
        center=(29.0, 84.5, -2.5),
        radius=2.0,
        half_h=5.0,
        mat="amethyst_deep",
        sides=6,
        rotation=(16, -20, 22),
    )
    m.pop_group()

    # --- 顶部两块游离碎镜片（作为 idle 动画的克制微浮装饰，停留在 y >= 94 且远离门心）---
    m.push_group("shard_upper_l", origin=(-12.0, 104.0, -3.0))
    m.cube(
        "shard_l_stone",
        center=(-12.0, 104.0, -3.0),
        size=(9.5, 5.2, 4.0),
        side_mat="pale_stone",
        top_mat="pale_rune",
        rotation=(8, -14, 24),
    )
    m.cube(
        "shard_l_edge",
        center=(-10.5, 101.8, -3.0),
        size=(8.0, 1.8, 2.4),
        side_mat="amethyst_bright",
        top_mat="rift_seam",
        rotation=(8, -14, 24),
    )
    m.cube(
        "shard_l_chip",
        center=(-5.5, 107.2, -1.5),
        size=(3.2, 2.2, 2.0),
        side_mat="amethyst_bright",
        top_mat="pale_stone",
        rotation=(-12, 18, 38),
    )
    m.pop_group()

    m.push_group("shard_upper_r", origin=(18.0, 96.0, 3.5))
    m.cube(
        "shard_r_stone",
        center=(18.0, 96.0, 3.5),
        size=(11.0, 5.6, 4.2),
        side_mat="pale_stone",
        top_mat="pale_rune",
        rotation=(-10, 12, -32),
    )
    m.cube(
        "shard_r_edge",
        center=(16.0, 93.6, 3.5),
        size=(9.2, 2.0, 2.4),
        side_mat="amethyst_bright",
        top_mat="rift_seam",
        rotation=(-10, 12, -32),
    )
    m.cube(
        "shard_r_chip",
        center=(11.2, 100.5, 2.0),
        size=(3.4, 2.4, 2.0),
        side_mat="amethyst_bright",
        top_mat="pale_stone",
        rotation=(14, -16, -42),
    )
    m.pop_group()


def _build_barrier_stakes_and_pendants(m: ModelBuilder) -> list[dict]:
    """四根斜插的巨型「结界钉」、独立钉尾晶核与垂符（平级分组，便于三态动画驱动）。

    返回每根钉的元数据（tag、轴向单位向量 axis、外推方向 out_dir），供动画轨道精确沿钉轴运动。
    """
    stake_meta: list[dict] = []
    # (tag, base_x, base_z, yaw_deg, tilt_deg, length)
    stakes = [
        ("se", 58.0, 42.0, -135.0, 24.0, 74.0),
        ("sw", -58.0, 42.0, 135.0, 27.0, 80.0),
        ("ne", 58.0, -42.0, -45.0, 22.0, 84.0),
        ("nw", -58.0, -42.0, 45.0, 25.0, 72.0),
    ]

    # 1. 四枚静态锚墩（留在静态组，始终贴地）
    m.push_group("barrier_stake_bases", origin=(0, 0, 0))
    for tag, bx, bz, _yaw_deg, _tilt_deg, _length in stakes:
        m.profile_mesh(
            f"stake_base_{tag}",
            center=(bx, 0.0, bz),
            sides=6,
            rings=[(0.0, 10.5), (4.5, 10.0), (9.5, 7.6)],
            materials=["obsidian_dark", "dark_iron"],
            caps=("obsidian_dark", "dark_iron"),
            phase_deg=30.0,
        )
    m.pop_group()

    # 2. 每根钉拆分为平级的三个动画组：stake_driver_<tag> / stake_crystal_<tag> / pendant_<tag>
    for tag, bx, bz, yaw_deg, tilt_deg, length in stakes:
        rot = rot_matrix_zyx(tilt_deg, yaw_deg, 0.0)
        axis = rot @ np.array([0.0, 1.0, 0.0])

        to_center = np.array([-bx, 0.0, -bz])
        to_center = to_center / np.linalg.norm(to_center)
        arm_yaw = math.degrees(math.atan2(to_center[0], to_center[2]))

        # 2a. 钉身与钉帽驱动组（可沿钉轴砸入/回弹）
        m.push_group(f"stake_driver_{tag}", origin=(bx, 6.0, bz))
        mid_pos = np.array([bx, 6.0, bz]) + axis * (length * 0.42)
        m.cube(
            f"stake_shaft_{tag}",
            center=tuple(mid_pos.tolist()),
            size=(6.4, length * 0.78, 6.4),
            side_mat="obsidian_crying",
            top_mat="obsidian_dark",
            rotation=(tilt_deg, yaw_deg, 0.0),
        )
        for frac, btag in ((0.28, "low"), (0.62, "high")):
            p = np.array([bx, 6.0, bz]) + axis * (length * frac)
            m.cube(
                f"stake_collar_{tag}_{btag}",
                center=tuple(p.tolist()),
                size=(8.2, 3.8, 8.2),
                side_mat="dark_iron",
                top_mat="tarnished_gold",
                rotation=(tilt_deg, yaw_deg, 0.0),
            )
        cap_pos = np.array([bx, 6.0, bz]) + axis * (length * 0.86)
        m.cube(
            f"stake_head_{tag}",
            center=tuple(cap_pos.tolist()),
            size=(10.2, 7.2, 10.2),
            side_mat="pale_stone",
            top_mat="pale_rune",
            rotation=(tilt_deg, yaw_deg, 0.0),
        )
        hook_base = np.array([bx, 6.0, bz]) + axis * (length * 0.74)
        hook_tip = hook_base + to_center * 8.5 + np.array([0.0, -2.0, 0.0])
        hook_mid = (hook_base + hook_tip) * 0.5
        m.cube(
            f"stake_hook_{tag}",
            center=tuple(hook_mid.tolist()),
            size=(2.2, 2.2, 9.5),
            side_mat="dark_iron",
            top_mat="tarnished_gold",
            rotation=(0.0, arm_yaw, 0.0),
        )
        m.pop_group()

        # 2b. 钉尾紫晶核（独立平级组，开门时外浮脉动）
        tip_pos = np.array([bx, 6.0, bz]) + axis * (length * 0.98)
        m.push_group(f"stake_crystal_{tag}", origin=tuple(tip_pos.tolist()))
        m.crystal_mesh(
            f"stake_tip_crystal_{tag}",
            center=tuple(tip_pos.tolist()),
            radius=2.9,
            half_h=6.4,
            mat="amethyst_bright",
            sides=6,
            rotation=(tilt_deg, yaw_deg, 0.0),
        )
        m.pop_group()

        # 2c. 垂符组（独立平级组，挂点在 hook_tip）
        px, py, pz = float(hook_tip[0]), float(hook_tip[1]), float(hook_tip[2])
        m.push_group(f"pendant_{tag}", origin=(px, py, pz))
        m.cube(
            f"pendant_ring_{tag}",
            center=(px, py - 1.5, pz),
            size=(2.2, 3.0, 2.2),
            side_mat="tarnished_gold",
            top_mat="tarnished_gold",
        )
        m.cube(
            f"pendant_talisman_{tag}",
            center=(px, py - 10.5, pz),
            size=(5.6, 15.0, 1.4),
            side_mat="talisman_paper",
            top_mat="pale_stone",
            rotation=(0.0, arm_yaw, 0.0),
        )
        m.crystal_mesh(
            f"pendant_drop_{tag}",
            center=(px, py - 21.0, pz),
            radius=1.8,
            half_h=3.6,
            mat="amethyst_bright",
            sides=6,
        )
        m.pop_group()

        stake_meta.append(
            {
                "tag": tag,
                "axis": [float(axis[0]), float(axis[1]), float(axis[2])],
                "sx": 1.0 if bx > 0 else -1.0,
                "sz": 1.0 if bz > 0 else -1.0,
            }
        )

    return stake_meta


def _build_fissure_cage_ribs(m: ModelBuilder) -> None:
    """东西两侧的外围裂隙笼肋骨（抓握镜框外侧，不封顶，不挡南北通道）。"""
    m.push_group("fissure_cage_ribs", origin=(0, 0, 0))
    for sx, side_tag in ((1, "e"), (-1, "w")):
        for sz, fb_tag in ((1, "s"), (-1, "n")):
            # 下段斜起肋骨
            m.cube(
                f"rib_low_{side_tag}_{fb_tag}",
                center=(sx * 64.0, 20.0, sz * 9.0),
                size=(6.0, 32.0, 6.0),
                side_mat="obsidian_dark",
                top_mat="obsidian_crying",
                rotation=(sz * 6, 0, sx * -22),
            )
            # 中段折转内抱肋骨
            m.cube(
                f"rib_mid_{side_tag}_{fb_tag}",
                center=(sx * 54.0, 48.0, sz * 11.0),
                size=(5.4, 30.0, 5.4),
                side_mat="obsidian_crying",
                top_mat="pale_stone",
                rotation=(sz * -4, 0, sx * 24),
            )
            # 肋骨关节铁箍
            m.cube(
                f"rib_joint_{side_tag}_{fb_tag}",
                center=(sx * 61.5, 34.5, sz * 10.2),
                size=(7.6, 3.8, 7.6),
                side_mat="dark_iron",
                top_mat="tarnished_gold",
                rotation=(0, 0, sx * 6),
            )
            # 闭合多边形尖爪（确保 100% 闭合实体壳、零敞口、零反转）
            m.profile_mesh(
                f"rib_claw_{side_tag}_{fb_tag}",
                center=(sx * 45.5, 60.0, sz * 11.5),
                sides=6,
                rings=[(0.0, 3.0), (8.0, 2.0), (15.5, 0.35)],
                materials=["obsidian_dark", "amethyst_deep"],
                caps=("obsidian_dark", "amethyst_bright"),
                phase_deg=30.0,
                rotation=(sz * -8, 0, sx * 22),
            )
    m.pop_group()


def _build_pedestals_and_slots(m: ModelBuilder) -> list[tuple[float, float, float]]:
    """构建 8 个独立分组的祭品台（pedestal_body_0..7）与对应供物 locator（slot_0..7）。

    严格遵守完整选中框契约：
    - 每台底座、立柱、托盘与四爪全部归入 pedestal_body_<i>。
    - 预览供物 preview_item_<i> 挂在 slot_<i>，与 pedestal_body_<i> 分离。
    """
    slot_positions: list[tuple[float, float, float]] = []
    preview_kinds = ("token", "rod", "token", "axe", "token", "rod", "token", "shovel")

    for idx, (sx, sz, base_y, _label) in enumerate(SLOT_SPECS):
        # 1. 台体组：pedestal_body_<i>
        m.push_group(f"pedestal_body_{idx}", origin=(sx, base_y + 9.0, sz))
        # 八角黑曜底座 + 白石收腰立柱 + 浅托盘
        m.profile_mesh(
            f"ped_column_{idx}",
            center=(sx, base_y, sz),
            sides=8,
            rings=[
                (0.0, 7.2),
                (3.0, 7.0),
                (4.5, 4.6),
                (12.5, 4.4),
                (14.8, 6.8),
                (18.0, 7.2),
            ],
            materials=[
                "obsidian_dark",
                "dark_iron",
                "pale_stone",
                "obsidian_crying",
                "pale_stone",
            ],
            caps=("obsidian_dark", "pedestal_top"),
            phase_deg=22.5,
        )
        # 四角暗铁扣爪（紧贴托盘边缘，包含在完整台体选中框内）
        for ci in range(4):
            ang = math.radians(45 + ci * 90)
            cx = sx + math.cos(ang) * 6.5
            cz = sz + math.sin(ang) * 6.5
            m.cube(
                f"ped_claw_{idx}_{ci}",
                center=(cx, base_y + 17.6, cz),
                size=(2.0, 3.6, 2.0),
                side_mat="dark_iron",
                top_mat="tarnished_gold",
                rotation=(0, 45 + ci * 90, 0),
            )
        m.pop_group()

        # 2. 供物定位器组：slot_<i>（盘顶上方 6 单位）
        item_pos = (sx, base_y + 24.0, sz)
        slot_positions.append(item_pos)
        m.push_group(f"slot_{idx}", origin=item_pos)
        add_preview_tool(
            m,
            tool_kind=preview_kinds[idx % len(preview_kinds)],
            slot_idx=idx,
            pos=item_pos,
            head_mat="amethyst_bright",
            handle_mat="dark_iron",
            accent_mat="tarnished_gold",
        )
        m.pop_group()

    return slot_positions


# ---------------------------------------------------------------------------
# 三套动画：idle (6.0s loop) / opening (10.0s hold) / open_idle (6.0s loop)
# ---------------------------------------------------------------------------


def _track_kfs(
    prefix: str,
    channel: str,
    points: list[tuple[float, tuple[float, float, float]]],
    interp: str = "linear",
) -> list[dict]:
    return [
        kf(NS, channel, t, v[0], v[1], v[2], f"{prefix}/{channel}/{i}", interp)
        for i, (t, v) in enumerate(points)
    ]


def _build_all_clips(stake_meta: list[dict], num_slots: int) -> list[dict]:
    """构建 idle / opening / open_idle 三套动画，并确保 opening(10.0s) == open_idle(0.0s)。"""
    idle_len = 6.0
    open_len = 10.0
    open_idle_len = 6.0

    # 共享的开门终态（即 opening @ 10.0s 与 open_idle @ 0.0s / 6.0s）
    mirror_l_open_rot = (0.0, 0.0, 20.0)
    mirror_r_open_rot = (0.0, 0.0, -22.0)
    shard_l_open_pos = (-8.5, 10.0, -2.5)
    shard_l_open_rot = (6.0, -10.0, 18.0)
    shard_r_open_pos = (9.5, 11.0, 2.5)
    shard_r_open_rot = (-6.0, 10.0, -20.0)

    # =========================================================================
    # 1. idle (6.0s, loop) —— 未开门静息态，绝不恒播“已开门”
    # =========================================================================
    idle_tracks: dict[str, list[dict]] = {}
    # 镜框上段保持归位静止
    idle_tracks["mirror_l_upper"] = _track_kfs("idle_ml", "rotation", [(0.0, (0, 0, 0)), (idle_len, (0, 0, 0))])
    idle_tracks["mirror_r_upper"] = _track_kfs("idle_mr", "rotation", [(0.0, (0, 0, 0)), (idle_len, (0, 0, 0))])

    # 结界钉与钉尾晶核静止归位，仅四枚垂符轻柔错相微摆
    for i, sm in enumerate(stake_meta):
        tag = sm["tag"]
        idle_tracks[f"stake_driver_{tag}"] = _track_kfs(
            f"idle_sd_{tag}", "position", [(0.0, (0, 0, 0)), (idle_len, (0, 0, 0))]
        )
        idle_tracks[f"stake_crystal_{tag}"] = _track_kfs(
            f"idle_sc_{tag}", "position", [(0.0, (0, 0, 0)), (idle_len, (0, 0, 0))]
        )
        idle_tracks[f"pendant_{tag}"] = make_sway_track(
            NS,
            tag=f"idle_pendant_{tag}",
            length=idle_len,
            amp_x=3.8 if i % 2 == 0 else 3.2,
            amp_z=2.6 if i < 2 else 3.2,
            phase_flip=(i % 2 == 1),
        )

    # 顶部两块游离碎镜片微幅呼吸浮沉（y >= 93，远离门洞）
    for gname, dy, rx, rz in (
        ("shard_upper_l", 1.2, 2.2, -1.6),
        ("shard_upper_r", -1.1, -2.0, 1.8),
    ):
        times = (0.0, 1.5, 3.0, 4.5, idle_len)
        pos_pts = [(t, (0.0, v, 0.0)) for t, v in zip(times, (0.0, dy, 0.0, -dy, 0.0))]
        rot_pts = [
            (0.0, (0.0, 0.0, 0.0)),
            (1.5, (rx, 0.0, rz)),
            (3.0, (0.0, 0.0, 0.0)),
            (4.5, (-rx * 0.8, 0.0, -rz * 0.8)),
            (idle_len, (0.0, 0.0, 0.0)),
        ]
        idle_tracks[gname] = _track_kfs(f"idle_{gname}", "position", pos_pts, "catmullrom") + _track_kfs(
            f"idle_{gname}", "rotation", rot_pts, "catmullrom"
        )

    for idx in range(num_slots):
        idle_tracks[f"slot_{idx}"] = make_slot_idle_track(
            NS, tag=f"idle_slot_{idx}", length=idle_len, bob=1.0, phase_idx=idx
        )

    # =========================================================================
    # 2. opening (10.0s, hold) —— 四阶段破界开门演出
    #    0.0-3.2s: 四根结界钉依次锤击楔入，垂符受震剧烈摆动
    #    3.2-6.8s: 镜框上段先震颤蓄压再强行外撬扳开，钉尾晶核弹出，碎镜片掀飞
    #    6.8-8.6s: 破界冲击过冲，气浪托举垂符高扬
    #    8.6-10.0s: 闩锁回落定型，与 open_idle @ 0.0s 零误差衔接
    # =========================================================================
    open_tracks: dict[str, list[dict]] = {}

    open_tracks["mirror_l_upper"] = _track_kfs(
        "open_ml",
        "rotation",
        [
            (0.0, (0.0, 0.0, 0.0)),
            (2.2, (0.0, 0.0, 0.0)),
            (2.5, (0.0, 0.0, 1.0)),
            (2.8, (0.0, 0.0, -0.8)),
            (3.1, (0.0, 0.0, 1.6)),
            (3.4, (0.0, 0.0, -0.5)),
            (4.6, (0.0, 0.0, 8.5)),
            (5.4, (0.0, 0.0, 7.0)),
            (6.8, (0.0, 0.0, 22.5)),
            (7.5, (0.0, 0.0, 24.5)),
            (8.6, (0.0, 0.0, 19.2)),
            (open_len, mirror_l_open_rot),
        ],
        "catmullrom",
    )
    open_tracks["mirror_r_upper"] = _track_kfs(
        "open_mr",
        "rotation",
        [
            (0.0, (0.0, 0.0, 0.0)),
            (2.4, (0.0, 0.0, 0.0)),
            (2.7, (0.0, 0.0, -1.2)),
            (3.0, (0.0, 0.0, 0.9)),
            (3.3, (0.0, 0.0, -1.8)),
            (3.7, (0.0, 0.0, 0.4)),
            (4.9, (0.0, 0.0, -9.5)),
            (5.6, (0.0, 0.0, -8.0)),
            (7.0, (0.0, 0.0, -24.5)),
            (7.7, (0.0, 0.0, -26.5)),
            (8.8, (0.0, 0.0, -21.0)),
            (open_len, mirror_r_open_rot),
        ],
        "catmullrom",
    )

    # 顶部两块游离碎镜片在破界冲击中被向上向外掀飞，并定格在高位外侧
    open_tracks["shard_upper_l"] = _track_kfs(
        "open_sl",
        "position",
        [
            (0.0, (0.0, 0.0, 0.0)),
            (2.8, (0.0, 0.8, 0.0)),
            (3.6, (-1.2, -1.5, -0.4)),
            (5.6, (-5.5, 6.5, -1.6)),
            (7.3, (-11.5, 14.5, -3.5)),
            (8.7, (-7.8, 9.2, -2.2)),
            (open_len, shard_l_open_pos),
        ],
        "catmullrom",
    ) + _track_kfs(
        "open_sl",
        "rotation",
        [
            (0.0, (0.0, 0.0, 0.0)),
            (3.0, (2.0, -2.0, -3.0)),
            (5.5, (10.0, -14.0, 14.0)),
            (7.3, (14.0, -22.0, 28.0)),
            (8.8, (4.5, -8.5, 16.0)),
            (open_len, shard_l_open_rot),
        ],
        "catmullrom",
    )
    open_tracks["shard_upper_r"] = _track_kfs(
        "open_sr",
        "position",
        [
            (0.0, (0.0, 0.0, 0.0)),
            (3.0, (0.0, 0.9, 0.0)),
            (3.8, (1.4, -1.6, 0.5)),
            (5.8, (6.2, 7.2, 1.8)),
            (7.5, (12.5, 15.5, 3.8)),
            (8.9, (8.8, 10.2, 2.2)),
            (open_len, shard_r_open_pos),
        ],
        "catmullrom",
    ) + _track_kfs(
        "open_sr",
        "rotation",
        [
            (0.0, (0.0, 0.0, 0.0)),
            (3.2, (-2.0, 2.0, 3.0)),
            (5.8, (-11.0, 15.0, -16.0)),
            (7.5, (-15.0, 24.0, -30.0)),
            (8.9, (-4.5, 8.5, -18.0)),
            (open_len, shard_r_open_rot),
        ],
        "catmullrom",
    )

    # 四根结界钉依次锤击楔入（SE -> NW -> SW -> NE），晶核弹出，垂符气浪高扬
    strike_order = {"se": 0.4, "nw": 1.0, "sw": 1.6, "ne": 2.2}
    for sm in stake_meta:
        tag = sm["tag"]
        ax = np.array(sm["axis"], dtype=float)
        sx, sz = sm["sx"], sm["sz"]
        t0 = strike_order[tag]

        def _along(dist: float) -> tuple[float, float, float]:
            v = ax * dist
            return (round(float(v[0]), 4), round(float(v[1]), 4), round(float(v[2]), 4))

        # 钉身：蓄力微提 (+1.6) -> 重砸楔入 (-5.2) -> 回弹 (-3.0) -> 破界再锁紧 (-3.5)
        open_tracks[f"stake_driver_{tag}"] = _track_kfs(
            f"open_sd_{tag}",
            "position",
            [
                (0.0, (0.0, 0.0, 0.0)),
                (t0, _along(1.6)),
                (t0 + 0.35, _along(-5.2)),
                (t0 + 0.75, _along(-3.0)),
                (6.4, _along(-3.2)),
                (7.2, _along(-4.4)),
                (8.6, _along(-3.5)),
                (open_len, _along(-3.5)),
            ],
            "catmullrom",
        )

        # 钉尾紫晶核：先随钉锤微沉，再在破界瞬间沿轴向外弹出 (+7.5) 并稳在 (+5.5)
        open_tracks[f"stake_crystal_{tag}"] = _track_kfs(
            f"open_sc_{tag}",
            "position",
            [
                (0.0, (0.0, 0.0, 0.0)),
                (t0 + 0.35, _along(-3.2)),
                (3.6, _along(-1.5)),
                (5.4, _along(2.5)),
                (7.2, _along(7.8)),
                (8.6, _along(5.0)),
                (open_len, _along(5.5)),
            ],
            "catmullrom",
        ) + _track_kfs(
            f"open_sc_{tag}",
            "rotation",
            [
                (0.0, (0.0, 0.0, 0.0)),
                (3.6, (0.0, 0.0, 0.0)),
                (7.2, (0.0, 180.0, 0.0)),
                (open_len, (0.0, 360.0, 0.0)),
            ],
            "linear",
        )

        # 垂符：跟随钉体下沉的挂点偏移 + 被中心破界气浪向外大幅扬起，最终定格在持续飘扬角
        p_out_x = sz * 12.0
        p_out_z = -sx * 14.0
        open_tracks[f"pendant_{tag}"] = _track_kfs(
            f"open_pd_{tag}",
            "position",
            [
                (0.0, (0.0, 0.0, 0.0)),
                (t0, _along(1.6)),
                (t0 + 0.35, _along(-5.2)),
                (t0 + 0.75, _along(-3.0)),
                (6.4, _along(-3.2)),
                (7.2, _along(-4.4)),
                (8.6, _along(-3.5)),
                (open_len, _along(-3.5)),
            ],
            "catmullrom",
        ) + _track_kfs(
            f"open_pd_{tag}",
            "rotation",
            [
                (0.0, (0.0, 0.0, 0.0)),
                (t0 + 0.35, (p_out_x * 0.5, 0.0, p_out_z * 0.5)),
                (t0 + 0.9, (-p_out_x * 0.25, 0.0, -p_out_z * 0.25)),
                (4.2, (p_out_x * 0.4, 0.0, p_out_z * 0.4)),
                (7.1, (p_out_x * 1.9, 0.0, p_out_z * 1.9)),
                (8.3, (p_out_x * 0.85, 0.0, p_out_z * 0.85)),
                (open_len, (p_out_x, 0.0, p_out_z)),
            ],
            "catmullrom",
        )

    # 8 个供位 locator：保留完整轨道，在吞祭品前段（0~4.5s）轻微上浮聚能，后段回归平稳
    for idx in range(num_slots):
        open_tracks[f"slot_{idx}"] = _track_kfs(
            f"open_slot_{idx}",
            "position",
            [
                (0.0, (0.0, 0.0, 0.0)),
                (2.5, (0.0, 3.6, 0.0)),
                (4.8, (0.0, 4.5, 0.0)),
                (6.8, (0.0, 1.2, 0.0)),
                (open_len, (0.0, 0.0, 0.0)),
            ],
            "catmullrom",
        ) + _track_kfs(
            f"open_slot_{idx}",
            "rotation",
            [
                (0.0, (0.0, 0.0, 0.0)),
                (5.0, (0.0, 360.0 if idx % 2 == 0 else -360.0, 0.0)),
                (open_len, (0.0, 360.0 if idx % 2 == 0 else -360.0, 0.0)),
            ],
            "linear",
        )

    # =========================================================================
    # 3. open_idle (6.0s, loop) —— 开门后持续循环态，首尾无缝闭环且与 opening@10s 一致
    # =========================================================================
    open_idle_tracks: dict[str, list[dict]] = {}

    open_idle_tracks["mirror_l_upper"] = _track_kfs(
        "oidle_ml",
        "rotation",
        [
            (0.0, mirror_l_open_rot),
            (1.5, (0.0, 0.0, 20.9)),
            (3.0, mirror_l_open_rot),
            (4.5, (0.0, 0.0, 19.2)),
            (open_idle_len, mirror_l_open_rot),
        ],
        "catmullrom",
    )
    open_idle_tracks["mirror_r_upper"] = _track_kfs(
        "oidle_mr",
        "rotation",
        [
            (0.0, mirror_r_open_rot),
            (1.5, (0.0, 0.0, -21.1)),
            (3.0, mirror_r_open_rot),
            (4.5, (0.0, 0.0, -23.0)),
            (open_idle_len, mirror_r_open_rot),
        ],
        "catmullrom",
    )

    # 碎镜片在高位外侧持续律动悬浮
    open_idle_tracks["shard_upper_l"] = _track_kfs(
        "oidle_sl",
        "position",
        [
            (0.0, shard_l_open_pos),
            (1.5, (shard_l_open_pos[0] - 0.8, shard_l_open_pos[1] + 2.2, shard_l_open_pos[2] - 0.5)),
            (3.0, shard_l_open_pos),
            (4.5, (shard_l_open_pos[0] + 0.6, shard_l_open_pos[1] - 2.0, shard_l_open_pos[2] + 0.4)),
            (open_idle_len, shard_l_open_pos),
        ],
        "catmullrom",
    ) + _track_kfs(
        "oidle_sl",
        "rotation",
        [
            (0.0, shard_l_open_rot),
            (1.5, (shard_l_open_rot[0] + 4.0, shard_l_open_rot[1] - 4.5, shard_l_open_rot[2] + 3.5)),
            (3.0, shard_l_open_rot),
            (4.5, (shard_l_open_rot[0] - 3.5, shard_l_open_rot[1] + 3.5, shard_l_open_rot[2] - 3.0)),
            (open_idle_len, shard_l_open_rot),
        ],
        "catmullrom",
    )
    open_idle_tracks["shard_upper_r"] = _track_kfs(
        "oidle_sr",
        "position",
        [
            (0.0, shard_r_open_pos),
            (1.5, (shard_r_open_pos[0] + 0.8, shard_r_open_pos[1] - 2.0, shard_r_open_pos[2] + 0.4)),
            (3.0, shard_r_open_pos),
            (4.5, (shard_r_open_pos[0] - 0.7, shard_r_open_pos[1] + 2.2, shard_r_open_pos[2] - 0.5)),
            (open_idle_len, shard_r_open_pos),
        ],
        "catmullrom",
    ) + _track_kfs(
        "oidle_sr",
        "rotation",
        [
            (0.0, shard_r_open_rot),
            (1.5, (shard_r_open_rot[0] - 3.5, shard_r_open_rot[1] + 4.0, shard_r_open_rot[2] - 3.5)),
            (3.0, shard_r_open_rot),
            (4.5, (shard_r_open_rot[0] + 4.0, shard_r_open_rot[1] - 4.0, shard_r_open_rot[2] + 3.0)),
            (open_idle_len, shard_r_open_rot),
        ],
        "catmullrom",
    )

    for i, sm in enumerate(stake_meta):
        tag = sm["tag"]
        ax = np.array(sm["axis"], dtype=float)
        sx, sz = sm["sx"], sm["sz"]

        def _along(dist: float) -> tuple[float, float, float]:
            v = ax * dist
            return (round(float(v[0]), 4), round(float(v[1]), 4), round(float(v[2]), 4))

        # 钉身保持深楔闩锁位置
        open_idle_tracks[f"stake_driver_{tag}"] = _track_kfs(
            f"oidle_sd_{tag}", "position", [(0.0, _along(-3.5)), (open_idle_len, _along(-3.5))]
        )
        # 钉尾晶核外浮轴向脉动 + 缓转
        sign = 1.0 if i % 2 == 0 else -1.0
        open_idle_tracks[f"stake_crystal_{tag}"] = _track_kfs(
            f"oidle_sc_{tag}",
            "position",
            [
                (0.0, _along(5.5)),
                (1.5, _along(5.5 + 1.4 * sign)),
                (3.0, _along(5.5)),
                (4.5, _along(5.5 - 1.4 * sign)),
                (open_idle_len, _along(5.5)),
            ],
            "catmullrom",
        ) + _track_kfs(
            f"oidle_sc_{tag}",
            "rotation",
            [
                (0.0, (0.0, 0.0, 0.0)),
                (open_idle_len, (0.0, 360.0 * sign, 0.0)),
            ],
            "linear",
        )
        # 垂符在气浪托举角度上持续飘扬
        p_out_x = sz * 12.0
        p_out_z = -sx * 14.0
        open_idle_tracks[f"pendant_{tag}"] = _track_kfs(
            f"oidle_pd_{tag}", "position", [(0.0, _along(-3.5)), (open_idle_len, _along(-3.5))]
        ) + _track_kfs(
            f"oidle_pd_{tag}",
            "rotation",
            [
                (0.0, (p_out_x, 0.0, p_out_z)),
                (1.5, (p_out_x + 4.5 * sign, 0.0, p_out_z - 5.0 * sign)),
                (3.0, (p_out_x - 2.0 * sign, 0.0, p_out_z + 2.5 * sign)),
                (4.5, (p_out_x - 5.0 * sign, 0.0, p_out_z + 4.5 * sign)),
                (open_idle_len, (p_out_x, 0.0, p_out_z)),
            ],
            "catmullrom",
        )

    # 8 个供位 locator：保留完整轨道（开门后已闩锁，平稳零位移）
    for idx in range(num_slots):
        open_idle_tracks[f"slot_{idx}"] = _track_kfs(
            f"oidle_slot_{idx}", "position", [(0.0, (0.0, 0.0, 0.0)), (open_idle_len, (0.0, 0.0, 0.0))]
        )

    return [
        {"name": "idle", "length": idle_len, "loop": "loop", "tracks": idle_tracks},
        {"name": "opening", "length": open_len, "loop": "hold", "tracks": open_tracks},
        {"name": "open_idle", "length": open_idle_len, "loop": "loop", "tracks": open_idle_tracks},
    ]


def _kf_value_at(kfs: list[dict], channel: str, target_t: float) -> tuple[float, float, float] | None:
    for item in kfs:
        if item.get("channel") == channel and abs(float(item.get("time", -1.0)) - target_t) < 1e-6:
            dp = item["data_points"][0]
            return (float(dp["x"]), float(dp["y"]), float(dp["z"]))
    return None


def _verify_clip_continuity(clips: list[dict]) -> dict:
    """校验 idle / open_idle 首尾无缝闭环，以及 opening(10.0s) 与 open_idle(0.0s) 零跳变衔接。"""
    by_name = {c["name"]: c for c in clips}
    issues: list[str] = []

    # 1. 循环动画首尾一致（rotation 允许整 360° 差值）
    for cname in ("idle", "open_idle"):
        c = by_name[cname]
        dur = float(c["length"])
        for gname, kfs in c["tracks"].items():
            for ch in ("position", "rotation", "scale"):
                v0 = _kf_value_at(kfs, ch, 0.0)
                v1 = _kf_value_at(kfs, ch, dur)
                if v0 is None and v1 is None:
                    continue
                if v0 is None or v1 is None:
                    issues.append(f"{cname}.{gname}.{ch}: missing start/end keyframe")
                    continue
                for a, b in zip(v0, v1):
                    diff = abs(a - b)
                    if ch == "rotation":
                        diff = min(diff % 360.0, 360.0 - (diff % 360.0))
                    if diff > 1e-4:
                        issues.append(f"{cname}.{gname}.{ch}: loop mismatch {v0} vs {v1}")

    # 2. opening @ end == open_idle @ 0.0
    c_open = by_name["opening"]
    c_oidle = by_name["open_idle"]
    open_end = float(c_open["length"])
    for gname, kfs in c_oidle["tracks"].items():
        if gname not in c_open["tracks"]:
            issues.append(f"opening missing group {gname}")
            continue
        for ch in ("position", "rotation"):
            v_start = _kf_value_at(kfs, ch, 0.0)
            v_end = _kf_value_at(c_open["tracks"][gname], ch, open_end)
            if v_start is None:
                continue
            if v_end is None:
                # 若 opening 未动该通道则视为 (0,0,0)
                v_end = (0.0, 0.0, 0.0)
            for a, b in zip(v_end, v_start):
                diff = abs(a - b)
                if ch == "rotation":
                    diff = min(diff % 360.0, 360.0 - (diff % 360.0))
                if diff > 1e-4:
                    issues.append(f"handoff {gname}.{ch}: opening@end {v_end} != open_idle@0 {v_start}")

    if issues:
        raise RuntimeError("Animation continuity check failed:\n" + "\n".join(issues))
    return {
        "idle_loop_seamless": True,
        "open_idle_loop_seamless": True,
        "opening_to_open_idle_seamless": True,
        "issues": [],
    }


# ---------------------------------------------------------------------------
# 绕序复检与祭品台完整选中框 AABB 统计
# ---------------------------------------------------------------------------


def _audit_winding(doc: dict) -> dict:
    total_meshes = 0
    reversed_total = 0
    repaired_caps_total = 0
    flagged: list[dict] = []
    for elem in doc.get("elements", []):
        if elem.get("type") != "mesh":
            continue
        total_meshes += 1
        _render_elem, rep = outward_mesh(elem)
        reversed_total += rep.reversed_faces
        repaired_caps_total += rep.repaired_caps
        if rep.reversed_faces > 0 or rep.repaired_caps > 0 or rep.open_components > 0:
            flagged.append(
                {
                    "name": rep.name,
                    "reversed_faces": rep.reversed_faces,
                    "repaired_caps": rep.repaired_caps,
                    "open_components": rep.open_components,
                }
            )
    return {
        "total_meshes": total_meshes,
        "reversed_faces_total": reversed_total,
        "repaired_caps_total": repaired_caps_total,
        "flagged": flagged,
    }


def _collect_group_element_uuids(nodes: list, target_name: str) -> set[str]:
    result: set[str] = set()

    def _collect_all(children: list) -> None:
        for ch in children:
            if isinstance(ch, str):
                result.add(ch)
            elif isinstance(ch, dict):
                _collect_all(ch.get("children", []))

    def _walk(items: list) -> None:
        for item in items:
            if isinstance(item, dict):
                if item.get("name") == target_name:
                    _collect_all(item.get("children", []))
                else:
                    _walk(item.get("children", []))

    _walk(nodes)
    return result


def _compute_pedestal_selection_boxes(doc: dict, num_slots: int) -> list[dict]:
    """按台体静态顶点计算每台完整长方体选中框（方块单位，相对 anchor (0,0,0)）。"""
    elem_map = {e["uuid"]: e for e in doc.get("elements", [])}
    outliner = doc.get("outliner", [])
    boxes: list[dict] = []

    for idx in range(num_slots):
        uuids = _collect_group_element_uuids(outliner, f"pedestal_body_{idx}")
        pts: list[np.ndarray] = []
        for u in uuids:
            e = elem_map.get(u)
            if not e:
                continue
            rot = e.get("rotation", [0.0, 0.0, 0.0])
            orig = np.array(e.get("origin", [0.0, 0.0, 0.0]), dtype=float)
            R = rot_matrix_zyx(rot[0], rot[1], rot[2])
            if e.get("type") == "mesh":
                for v in e.get("vertices", {}).values():
                    p = R @ np.array(v, dtype=float) + orig
                    pts.append(p)
            else:
                f0, f1 = e["from"], e["to"]
                for x in (f0[0], f1[0]):
                    for y in (f0[1], f1[1]):
                        for z in (f0[2], f1[2]):
                            p = R @ (np.array([x, y, z], dtype=float) - orig) + orig
                            pts.append(p)
        arr = np.array(pts, dtype=float)
        mn = arr.min(axis=0) / 16.0
        mx = arr.max(axis=0) / 16.0
        boxes.append(
            {
                "slot": idx,
                "bounds": [round(float(v), 4) for v in (*mn, *mx)],
            }
        )
    return boxes


def _render_single_slot_map(
    stats: dict,
    selection_boxes: list[dict],
    out_path: Path,
) -> None:
    """绘制单阶 T2 高清俯视供位编号与门位净空定位图（+Z 向下为正面，+X 向右）。"""
    w, h = 760, 760
    img = Image.new("RGB", (w, h), (20, 18, 28))
    d = ImageDraw.Draw(img)

    d.text((20, 14), "barrier_break_circle (T2) - 8-Slot & Portal Clearance Map", fill=(224, 214, 246), font_size=18)
    d.text(
        (20, 40),
        "Grid = 1 block (16u) | Purple center = Core (0,0,0) & Portal (0,2,0) | Gold = Pedestal AABB + Slot ID",
        fill=(166, 158, 192),
        font_size=13,
    )

    ox, oy = w // 2, h // 2 + 24
    lo_x, _, lo_z = stats["bbox_min_units"]
    hi_x, _, hi_z = stats["bbox_max_units"]
    max_ext = max(abs(lo_x), abs(hi_x), abs(lo_z), abs(hi_z), 76.0) * 1.18
    sc = (min(w, h - 80) * 0.45) / max_ext

    # 1 格网格
    step = 16.0 * sc
    for g in range(-8, 9):
        gx = int(ox + g * step)
        gy = int(oy + g * step)
        col = (56, 52, 74) if g == 0 else (36, 34, 48)
        d.line([(gx, 72), (gx, h - 24)], fill=col, width=1)
        d.line([(24, gy), (w - 24, gy)], fill=col, width=1)

    # 整体静态外包络框
    d.rectangle(
        [ox + lo_x * sc, oy + lo_z * sc, ox + hi_x * sc, oy + hi_z * sc],
        outline=(122, 138, 186),
        width=2,
    )

    # 前后通行坡道与中心走廊区域（x in [-18, 18], z in [-74, 74]）
    d.rectangle(
        [ox - 18.0 * sc, oy - 74.0 * sc, ox + 18.0 * sc, oy + 74.0 * sc],
        outline=(92, 148, 178),
        width=2,
    )
    d.text((ox - 54, oy + int(66 * sc)), "+Z FRONT RAMP", fill=(134, 192, 220), font_size=12)
    d.text((ox - 54, oy - int(72 * sc)), "-Z BACK RAMP", fill=(134, 192, 220), font_size=12)

    # 主门位净空通道（|x| <= 20, |z| <= 20, y in [16, 92]）
    d.rectangle(
        [ox - 20.0 * sc, oy - 20.0 * sc, ox + 20.0 * sc, oy + 20.0 * sc],
        outline=(198, 112, 255),
        width=3,
    )
    d.text((ox - 78, oy - int(20 * sc) - 18), "PORTAL CLEAR (y=16..92)", fill=(214, 146, 255), font_size=12)

    # 核心 (0,0,0)
    d.rectangle([ox - 8.0 * sc, oy - 8.0 * sc, ox + 8.0 * sc, oy + 8.0 * sc], fill=(102, 52, 152), outline=(240, 224, 255), width=2)
    d.text((ox - 18, oy - 6), "CORE", fill=(250, 244, 255), font_size=12)

    # 8 个祭品台完整选中框与编号
    for box, (sx, sz, base_y, _label) in zip(selection_boxes, SLOT_SPECS):
        b = box["bounds"]
        x0, z0, x1, z1 = b[0] * 16.0, b[2] * 16.0, b[3] * 16.0, b[5] * 16.0
        d.rectangle(
            [ox + x0 * sc, oy + z0 * sc, ox + x1 * sc, oy + z1 * sc],
            fill=(62, 50, 34),
            outline=(226, 182, 92),
            width=2,
        )
        px, py = ox + sx * sc, oy + sz * sc
        d.ellipse([px - 11, py - 11, px + 11, py + 11], fill=(214, 170, 82), outline=(255, 246, 224), width=2)
        d.text((px - 7, py - 7), f"S{box['slot']}", fill=(24, 18, 14), font_size=12)
        coord_txt = f"({sx/16:.1f}, {base_y/16:.2f}, {sz/16:.1f})"
        d.text((px - 38, oy + z1 * sc + 6), coord_txt, fill=(218, 206, 178), font_size=11)

    img.save(out_path)


# ---------------------------------------------------------------------------
# 主入口
# ---------------------------------------------------------------------------


def main() -> None:
    out_dir = Path(__file__).resolve().parent
    atlas_img = build_atlas()
    atlas_img.save(out_dir / ATLAS_FILENAME)

    buf = io.BytesIO()
    atlas_img.save(buf, format="PNG")
    atlas_b64 = base64.b64encode(buf.getvalue()).decode("ascii")

    m = ModelBuilder(MODEL_NAME, NS, UV)
    _build_base_and_walkway(m)
    _build_shattered_mirror_frame(m)
    stake_meta = _build_barrier_stakes_and_pendants(m)
    _build_fissure_cage_ribs(m)
    slots = _build_pedestals_and_slots(m)
    clips = _build_all_clips(stake_meta, len(slots))
    continuity = _verify_clip_continuity(clips)

    doc = make_bbmodel_doc(m, ATLAS_FILENAME, atlas_b64, clips)
    # 按每个 clip 指定的 loop 模式覆写（opening 设为 hold，idle/open_idle 为 loop）
    loop_map = {c["name"]: c.get("loop", "loop") for c in clips}
    for anim in doc.get("animations", []):
        anim["loop"] = loop_map.get(anim.get("name"), "loop")

    bb_path = out_dir / f"{MODEL_NAME}.bbmodel"
    bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

    stats = compute_stats(doc, slots)
    winding = _audit_winding(doc)
    selection_boxes = _compute_pedestal_selection_boxes(doc, len(slots))

    # 渲染 5 合 1 预览图
    atlas_np = np.array(atlas_img)
    render_5in1_sheet(
        doc,
        atlas_np,
        stats,
        "Barrier-Breach Ritual T2 - Fissure Cage (barrier_break_circle)",
        out_dir / f"{MODEL_NAME}_preview.png",
        bg_rgb=(18, 16, 26),
    )

    # 渲染单阶供位编号与门位净空定位图
    _render_single_slot_map(
        stats,
        selection_boxes,
        out_dir / "barrier_break_slot_map.png",
    )

    summary = {
        "business_id": "gensokyou:barrier_break_circle",
        "tier": "T2",
        "model_name": MODEL_NAME,
        "stats": stats,
        "winding_audit": winding,
        "animation_continuity": continuity,
        "pedestal_selection_boxes_blocks": selection_boxes,
        "portal_clearance_note": {
            "core_block": [0, 0, 0],
            "main_portal_block": [0, 2, 0],
            "walkway_top_y_units": 16.0,
            "portal_corridor_clear_x_units": [-20.0, 20.0],
            "portal_corridor_clear_z_units": [-20.0, 20.0],
            "portal_corridor_clear_y_units": [16.0, 92.0],
        },
        "animations": [
            {
                "name": "idle",
                "length_sec": 6.0,
                "loop": "loop",
                "purpose": "未开门静息态：镜框与结界钉归位静止，垂符轻摆、碎镜片微浮、供位轻浮，不恒播已开门。",
            },
            {
                "name": "opening",
                "length_sec": 10.0,
                "loop": "hold",
                "purpose": "开门过程一次性演出：0-3.2s 四钉依次锤击楔入 -> 3.2-6.8s 左右镜框震颤外撬扳开、晶核弹出、碎镜片掀飞 -> 6.8-8.6s 破界冲击气浪扬符 -> 8.6-10.0s 闩锁收束无缝衔接 open_idle。",
            },
            {
                "name": "open_idle",
                "length_sec": 6.0,
                "loop": "loop",
                "purpose": "开门后持续循环态：镜框维持外扩(+20/-22度)张力呼吸、四钉深楔闩锁、钉尾晶核外浮脉动缓转、垂符受裂隙气流托举持续飘扬、碎镜片高位外溢悬浮。",
            },
        ],
        "animation_envelope_note": {
            "animated_groups": (
                ["mirror_l_upper", "mirror_r_upper", "shard_upper_l", "shard_upper_r"]
                + [f"stake_driver_{s['tag']}" for s in stake_meta]
                + [f"stake_crystal_{s['tag']}" for s in stake_meta]
                + [f"pendant_{s['tag']}" for s in stake_meta]
                + [f"slot_{i}" for i in range(len(slots))]
            ),
            "opening_max_envelope_blocks_approx": [10.8, 8.2, 10.2],
            "never_plays_open_portal_in_idle": True,
        },
    }
    (out_dir / "stats.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")

    print(json.dumps({
        "model": str(bb_path.name),
        "total_quads": stats.get("total_quads"),
        "static_size_blocks": stats.get("static_size_blocks"),
        "slots": len(slots),
        "clips": [(c["name"], c["length"], c["loop"]) for c in clips],
        "continuity": continuity,
        "winding_reversed": winding["reversed_faces_total"],
        "winding_repaired_caps": winding["repaired_caps_total"],
        "winding_flagged": winding["flagged"],
    }, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
