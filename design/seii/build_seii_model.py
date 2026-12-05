"""星移之仪（seii_circle）仪式主体模型生成器 —— 只做 T1 / T3 / T5 三个非连续阶级。

用法（仓库根目录）：
    python design/seii/build_seii_model.py

产物（design/seii/）：
    seii_circle_atlas.png            共享 256×256 图集（由 seii_atlas_tiles.py 的 ASCII 砖拼成）
    seii_circle_t{1,3,5}.bbmodel     三阶可编辑源（各含 idle 循环）
    preview_t{1,3,5}.png             五视图（正视/侧视/俯视 + 空台/满台）
    preview_core_t{1,3,5}.png        玩家视角（含正式视觉中心）
    preview_center_details.png       三阶视觉中心近景
    preview_idle_t{1,3,5}.png        idle 循环在 0/6/12/18 秒的采样并排图
    slot_map.png                     供位编号定位图
    preview_all_tiers_lineup.png     三阶同比例并排
    stats.json                       尺寸 / 面数 / 槽位 / 台格摘要

坐标约定：16 模型单位/格，Y 向上，+Z 为正面；原点 = 核心（anchor）方块底面中心。
核心方块占 x,z∈[-8,8]、y∈[0,16]，由 core_visual 与 core_dial_spin 提供视觉外观；核心正上方留出竖直光柱通道。
"""

import base64
import io
import json
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE.parent))     # design/ ：_bbmodel_kit、_mesh_winding
sys.path.insert(0, str(ROOT / "tools"))  # gen_tex.render

import gen_tex  # noqa: E402
from _bbmodel_kit import (  # noqa: E402
    ModelBuilder,
    add_preview_tool,
    compute_stats,
    cube_world_faces,
    extract_scene_faces,
    kf,
    make_bbmodel_doc,
    mesh_world_faces,
    render_5in1_sheet,
    render_slot_map,
    render_view,
)
from _mesh_winding import outward_mesh  # noqa: E402
from _model_ritual_selection import pedestal_geometry  # noqa: E402

NS = "gensokyou:seii_circle"
PREFIX = "seii_circle"
ATLAS_FILENAME = f"{PREFIX}_atlas.png"
OUT_DIR = HERE
IDLE_LENGTH = 24.0          # idle 循环秒数；各环整圈数都是它的整数分之一
CORE_HALF = 8.0             # 核心方块半宽
BEZEL_OUTER = 12.5          # 核心铜框外半宽
PEDESTAL_HEIGHT = 11.6      # 台体总高（含爪沿）；立在 4 单位高的台基上正好不出一格
PEDESTAL_LOCATOR = 12.6     # 供物 locator 相对台底的高度（盘面 9.7、爪沿顶 11.6）
RING_MATS = ("bronze_dark", "band_ticks", "ring_top", "bronze_dark")  # 底 / 外壁 / 顶 / 内壁

# 图集材质 → (ASCII 砖, 图集左上角 x, y)
TILES = [
    ("bronze", "seii/bronze", 0, 0),
    ("bronze_dark", "seii/bronze_dark", 16, 0),
    ("verdigris", "seii/verdigris", 32, 0),
    ("amethyst", "seii/amethyst", 48, 0),
    ("gold", "seii/gold", 64, 0),
    ("star_top", "seii/star_top", 80, 0),
    ("stone", "seii/stone", 96, 0),
    ("tray_top", "seii/tray_top", 112, 0),
    ("plate_scale", "seii/plate_scale", 128, 0),
    ("plate_inner", "seii/plate_inner", 160, 0),
    ("stone_top", "seii/stone_top", 192, 0),
    ("strips", "seii/strips", 224, 0),
]
STRIP_ROWS = {"band_ticks": 0, "ring_top": 8, "stone_side": 16, "tray_side": 24}


def build_atlas():
    """ASCII 砖 → 256×256 图集，并返回 {材质名: (u0, v0, u1, v1)} 像素矩形。"""
    source, entries = gen_tex.load_data_file(HERE / "seii_atlas_tiles.py")
    rendered = {name: gen_tex.render(pal, rows, source, name) for name, pal, rows in entries}
    atlas = Image.new("RGBA", (256, 256), (0, 0, 0, 255))
    uv = {}
    for material, key, x, y in TILES:
        tile = rendered[key]
        atlas.paste(tile, (x, y))
        uv[material] = (x, y, x + tile.width, y + tile.height)
    sx, sy, sw, _ = uv["strips"]
    for material, row in STRIP_ROWS.items():
        uv[material] = (sx, sy + row, sx + sw, sy + row + 8)
    return atlas, uv


# ---------------------------------------------------------------- 几何小件

def polar(radius, deg):
    """与 profile_mesh 同一角度约定：0° = +Z，向 +X 递增。"""
    rad = math.radians(deg)
    return radius * math.sin(rad), radius * math.cos(rad)


def add_terrace(m, name, sides, a_in, a_out, h, bands, wall):
    """落地台基：闭合截面（带底面），中间留核心/上层台的洞。

    wall = [(高度, 材质), ...]（升序，末项高度 = h）；台面自外缘向内一圈圈收：
    bands = [(内切半径, 材质), ...]，每项是「上一圈到这一圈」那一环带的材质，首项半径 < a_out，末项 = a_in。
    """
    rings = [(0.0, a_in), (0.0, a_out)]
    mats = ["stone"]
    for wy, wmat in wall:
        rings.append((wy, a_out))
        mats.append(wmat)
    for apothem, bmat in bands:
        rings.append((h, apothem))
        mats.append(bmat)
    mats.append("stone")
    m.profile_mesh(name, (0.0, 0.0, 0.0), sides, rings, mats)


def add_upper_terrace(m, name, sides, a_in, a_out, h, bands, wall):
    """叠在台基上的上层台：只建露出来的外壁和台面（底面、内壁被下层与核心铜框遮住）。

    wall 的首项是这层台露出的起点高度，末项高度 = h；bands 含义同 add_terrace。
    """
    rings = [(wy, a_out) for wy, _ in wall]
    mats = [wmat for _, wmat in wall]
    for apothem, bmat in bands:
        rings.append((h, apothem))
        mats.append(bmat)
    m.profile_mesh(name, (0.0, 0.0, 0.0), sides, rings, mats)


def add_core_bezel(m, top_y):
    """核心方块的方形铜框：内半宽 8（贴核心面）、外半宽 12.5，高出所在台面 1 单位。"""
    m.profile_mesh(
        "core_bezel", (0.0, 0.0, 0.0), 4,
        [(0.0, CORE_HALF), (0.0, BEZEL_OUTER), (top_y, BEZEL_OUTER), (top_y, CORE_HALF)],
        ["bronze_dark", "tray_side", "bronze", "bronze_dark"],
    )


def add_visual_core(m, tier, tracks):
    """铜绿星盘与四瓣紫晶冠：刻度盘独立缓转，冠瓣避开上方光柱通道。"""
    crown_radius, crown_y, crystal_h = {
        1: (15.0, 23.0, 4.0),
        3: (16.0, 31.0, 5.5),
        5: (18.0, 43.0, 7.0),
    }[tier]
    base_y = 4.0 if tier == 1 else 12.0
    m.push_group("core_visual")
    m.profile_mesh(
        "core_plinth", (0, 0, 0), 4,
        [(0.0, 7.8), (4.0, 7.8), (6.0, 6.6), (10.5, 6.6), (12.0, 7.8)],
        ["bronze_dark", "bronze", "verdigris", "bronze"], caps=("bronze_dark", "bronze"),
    )
    m.profile_mesh(
        "core_crystal_seat", (0, 0, 0), 8,
        [(12.0, 4.4), (13.0, 4.4), (13.0, 3.1)],
        ["bronze", "gold"], caps=("bronze_dark", "tray_top"),
    )
    m.crystal_mesh("core_lodestar", (0, 13.4, 0), 3.0, 2.6, "amethyst", sides=8)
    for k, deg in enumerate((0, 90, 180, 270)):
        x, z = polar(8.0, deg)
        m.cube(f"core_dial_mark_{k}", (x, 14.25, z), (1.4, 0.5, 2.6),
               "gold", top_mat="star_top", rotation=(0, deg, 0))
    for k, deg in enumerate((45, 135, 225, 315)):
        x, z = polar(crown_radius, deg)
        m.profile_mesh(
            f"core_crown_{k}", (x, 0, z), 8,
            [(base_y, 2.4), (base_y + 2.0, 2.4), (base_y + 5.0, 1.55),
             (crown_y - 3.0, 1.3), (crown_y - 1.0, 2.0), (crown_y, 2.0)],
            ["bronze_dark", "bronze", "verdigris", "bronze", "gold"],
            caps=("bronze_dark", "tray_top"),
        )
        m.crystal_mesh(f"core_crown_gem_{k}", (x, crown_y + crystal_h - 0.8, z),
                       2.0 if tier == 1 else 2.5, crystal_h, "amethyst", sides=6)
        if tier == 5:
            m.cube(f"core_crown_seal_{k}", (x, crown_y - 5.0, z), (3.6, 1.0, 3.6),
                    "gold", top_mat="star_top", rotation=(0, deg, 0))
    m.pop_group()

    # Keep the main core fixed; only the engraved copper star dial rotates.
    m.push_group("core_dial_spin", origin=(0.0, 13.0, 0.0))
    m.profile_mesh(
        "core_star_dial", (0, 0, 0), 16,
        [(12.0, 11.8), (13.0, 11.8), (14.0, 10.5), (14.0, 4.5), (12.0, 4.5)],
        ["band_ticks", "gold", "plate_scale", "bronze_dark", "bronze_dark"],
    )
    m.pop_group()
    tracks["core_dial_spin"] = spin_track(m.model_name, "core_dial_spin", 0.0, 1.0)


def add_pedestal(m, slot_id, x, y0, z):
    """一个祭品台：底座 + 立柱 + 托盘 + 四爪，全部归入 pedestal_body_<id>（供导出台体选中框）。

    台体中心对齐 (x, z) 所在方块格的格心（x、z 取 16 的整数倍），总高 11.6。
    """
    m.push_group(f"pedestal_body_{slot_id}")
    m.profile_mesh(
        f"pedestal_{slot_id}_base", (x, y0, z), 8,
        [(0.0, 5.5), (2.2, 5.5), (3.2, 4.0)], ["bronze_dark", "bronze"], caps=("bronze_dark", None),
    )
    m.profile_mesh(
        f"pedestal_{slot_id}_column", (x, y0, z), 8,
        [(3.2, 3.2), (8.0, 2.7)], ["verdigris"],
    )
    m.profile_mesh(
        f"pedestal_{slot_id}_tray", (x, y0, z), 8,
        [(8.0, 2.7), (8.7, 5.8), (10.9, 6.5), (10.9, 5.6), (9.7, 4.6)],
        ["bronze_dark", "tray_side", "gold", "bronze_dark"], caps=(None, "tray_top"),
    )
    for k, (dx, dz) in enumerate(((4.6, 4.6), (-4.6, 4.6), (-4.6, -4.6), (4.6, -4.6))):
        m.cube(f"pedestal_{slot_id}_claw_{k}", (x + dx, y0 + 11.0, z + dz), (1.4, 1.2, 1.4),
               "gold", rotation=(0, 45, 0))
    m.pop_group()
    loc = (x, y0 + PEDESTAL_LOCATOR, z)
    m.push_group(f"slot_{slot_id}", origin=loc)
    add_preview_tool(m, "token", slot_id, loc, "amethyst", "bronze")   # 仅预览，导出时滤除
    m.pop_group()
    return loc


def add_post(m, name, x, y0, z, top_y, ring_top_y):
    """托住地平环的星柱：柱础 + 柱身 + 柱头，环顶上加一颗紫晶。"""
    h = top_y - y0
    m.profile_mesh(f"{name}_foot", (x, y0, z), 6, [(0.0, 3.2), (2.5, 3.2), (4.0, 2.2)],
                   ["bronze_dark", "bronze"], caps=("bronze_dark", None))
    m.profile_mesh(f"{name}_shaft", (x, y0, z), 6, [(4.0, 1.9), (h - 5.0, 1.6)], ["bronze"])
    m.profile_mesh(f"{name}_capital", (x, y0, z), 6, [(h - 5.0, 1.6), (h - 2.5, 2.9), (h, 2.9)],
                   ["bronze_dark", "tray_side"], caps=(None, "bronze"))
    m.crystal_mesh(f"{name}_finial", (x, ring_top_y + 2.6, z), 2.2, 3.6, "amethyst", sides=6)


def add_ring(m, name, center, r_in, r_out, h, sides, mats=RING_MATS):
    """整圈铜环（闭合截面车削）。center 是环底面中心。"""
    m.profile_mesh(name, center, sides, [(0.0, r_in), (0.0, r_out), (h, r_out), (h, r_in)], list(mats))


def add_arc(m, name, center, r_in, r_out, h, a0, a1, n, side_mat, top_mat, bottom_mat):
    """带缺口的弧段：用 n 段方块沿圆周排出来（外缘相接）。center 是弧底面中心。"""
    cx, cy, cz = center
    r_mid = (r_in + r_out) / 2.0
    da = (a1 - a0) / n
    chord = 2.0 * r_out * math.tan(math.radians(da / 2.0))
    for i in range(n):
        deg = a0 + (i + 0.5) * da
        px, pz = polar(r_mid, deg)
        m.cube(f"{name}_{i:02d}", (cx + px, cy + h / 2.0, cz + pz), (chord, h, r_out - r_in),
               side_mat, top_mat=top_mat, bottom_mat=bottom_mat,
               rotation=(0, deg, 0), origin=center)


def add_arrowhead(m, name, center, r_mid, deg, length, radius, mat):
    """弧段前端的箭头晶簇：沿切向（旋转前进方向）伸出。center 在弧段中面上。"""
    cx, cy, cz = center
    px, pz = polar(r_mid, deg)
    tx, tz = math.cos(math.radians(deg)), -math.sin(math.radians(deg))
    m.crystal_mesh(name, (cx + px + tx * length / 2.0, cy, cz + pz + tz * length / 2.0),
                   radius, length / 2.0, mat, sides=6, rotation=(90, deg + 90, 0))


def add_studs(m, name, y, positions, size=2.6):
    """台面上的星钉：薄金片，顶面是四角星。"""
    for i, (x, z) in enumerate(positions):
        m.cube(f"{name}_{i:02d}", (x, y + 0.35, z), (size, 0.7, size), "gold", top_mat="star_top",
               rotation=(0, 17.0 * i, 0))


def add_cluster(m, name, x, y, z, s=1.0):
    """一丛紫晶：一主两副。"""
    m.crystal_mesh(f"{name}_a", (x, y + 6.6 * s, z), 2.6 * s, 8.0 * s, "amethyst", sides=6)
    m.crystal_mesh(f"{name}_b", (x + 3.2 * s, y + 3.4 * s, z + 1.4 * s), 1.7 * s, 4.8 * s, "amethyst",
                   sides=6, rotation=(0, 20, 26))
    m.crystal_mesh(f"{name}_c", (x - 2.8 * s, y + 2.6 * s, z - 1.6 * s), 1.4 * s, 4.0 * s, "amethyst",
                   sides=6, rotation=(20, 0, -24))


def add_step(m, name, deg, r_in, r_out, y0, h, width):
    """两级台之间的踏步石（正对四正方向）。"""
    px, pz = polar((r_in + r_out) / 2.0, deg)
    m.cube(name, (px, y0 + h / 2.0, pz), (width, h, r_out - r_in), "stone", top_mat="stone_top",
           rotation=(0, deg, 0))


def add_fate_markers(m, name, r_mid, top_y, angles, gem_every=2):
    """命轨环上的星标：金片 + 间隔紫晶。"""
    for i, deg in enumerate(angles):
        px, pz = polar(r_mid, deg)
        m.cube(f"{name}_star_{i}", (px, top_y + 0.6, pz), (3.4, 1.2, 3.4), "gold", top_mat="star_top",
               rotation=(0, deg, 0))
        if i % gem_every == 0:
            m.crystal_mesh(f"{name}_gem_{i}", (px, top_y + 1.2 + 2.4, pz), 1.5, 2.8, "amethyst", sides=6)


# ---------------------------------------------------------------- 动画轨道

def push_spin(m, name, center, yaw, tilt):
    """两层骨骼：外层定偏航（倾斜方向），内层绕自身轴转（rz=倾角、ry 由轨道驱动）。"""
    m.push_group(f"{name}_axis", origin=center, rotation=(0, yaw, 0))
    m.push_group(f"{name}_spin", origin=center, rotation=(0, 0, tilt))


def pop_spin(m):
    m.pop_group()
    m.pop_group()


def locator_tracks(model_name, count):
    return {
        f"slot_{i}": [
            kf(NS, "position", 0.0, 0, 0, 0, f"{model_name}/slot_{i}/p0"),
            kf(NS, "position", IDLE_LENGTH, 0, 0, 0, f"{model_name}/slot_{i}/p1"),
        ]
        for i in range(count)
    }


def spin_track(model_name, name, tilt, turns):
    return [
        kf(NS, "rotation", 0.0, 0, 0, tilt, f"{model_name}/{name}/r0"),
        kf(NS, "rotation", IDLE_LENGTH, 0, 360.0 * turns, tilt, f"{model_name}/{name}/r1"),
    ]


def stepped_track(model_name, name, steps, hold, move):
    """走一格、停一下的步进旋转（命轨重排）：一个循环正好转完一圈。"""
    tracks = []
    for i in range(steps):
        angle = 360.0 * i / steps
        tracks.append(kf(NS, "rotation", i * (hold + move), 0, angle, 0, f"{model_name}/{name}/s{i}a"))
        tracks.append(kf(NS, "rotation", i * (hold + move) + hold, 0, angle, 0, f"{model_name}/{name}/s{i}b"))
    tracks.append(kf(NS, "rotation", steps * (hold + move), 0, 360.0, 0, f"{model_name}/{name}/send"))
    return tracks


# ---------------------------------------------------------------- 浑天星环

def add_armillary(m, cfg, tracks):
    """核心上方的浑天结构：固定地平环 + 四星柱 + 黄道弧 + 内环（+ 斜环 + 命轨环）。

    所有环都套在互不相交的半径壳层上，绕自身轴或竖直轴转，动画包络不超出静态包围盒；
    没有任何构件越过核心正上方的光柱通道。
    """
    cy = cfg["center_y"]
    hr_in, hr_out = cfg["horizon"]
    for k, deg in enumerate((0, 90, 180, 270)):
        px, pz = polar(cfg["post_r"], deg)
        add_post(m, f"post_{k}", px, cfg["post_y0"], pz, cy - 2.0, cy + 2.0)
    add_ring(m, "horizon_ring", (0, cy - 2.0, 0), hr_in, hr_out, 4.0, cfg["horizon_sides"])
    add_studs(m, "horizon_stud", cy + 2.0, [polar(cfg["post_r"], d) for d in cfg["horizon_studs"]], size=3.0)

    e_in, e_out, e_tilt, e_turns, e_yaw = cfg["ecliptic"]
    push_spin(m, "ecliptic", (0, cy, 0), e_yaw, e_tilt)
    add_arc(m, "ecliptic_arc", (0, cy - 1.5, 0), e_in, e_out, 3.0, 0, 300, 20,
            "band_ticks", "ring_top", "bronze_dark")
    add_arrowhead(m, "ecliptic_arrow", (0, cy, 0), (e_in + e_out) / 2.0, 300, 6.5, 1.6, "gold")
    pop_spin(m)
    tracks["ecliptic_spin"] = spin_track(m.model_name, "ecliptic", e_tilt, e_turns)

    if "ring_b" in cfg:
        b_in, b_out, b_tilt, b_turns, b_yaw = cfg["ring_b"]
        push_spin(m, "ring_b", (0, cy, 0), b_yaw, b_tilt)
        add_ring(m, "ring_b_band", (0, cy - 1.25, 0), b_in, b_out, 2.5, 28)
        add_studs(m, "ring_b_stud", cy + 1.25, [polar((b_in + b_out) / 2.0, d) for d in (30, 150, 250)], size=2.4)
        px, pz = polar((b_in + b_out) / 2.0, 330)
        m.crystal_mesh("ring_b_star", (px, cy + 1.25 + 1.9, pz), 1.5, 2.6, "amethyst", sides=6)
        pop_spin(m)
        tracks["ring_b_spin"] = spin_track(m.model_name, "ring_b", b_tilt, b_turns)

    i_in, i_out, i_turns = cfg["inner"]
    push_spin(m, "inner", (0, cy, 0), 0, 0)
    add_ring(m, "inner_ring", (0, cy - 1.25, 0), i_in, i_out, 2.5, 20)
    px, pz = polar((i_in + i_out) / 2.0, 40)
    m.crystal_mesh("inner_star", (px, cy + 1.25 + 1.8, pz), 1.5, 2.6, "amethyst", sides=6)
    pop_spin(m)
    tracks["inner_spin"] = spin_track(m.model_name, "inner", 0, i_turns)

    if "fate" in cfg:
        f_in, f_out, f_y = cfg["fate"]
        push_spin(m, "fate", (0, f_y, 0), 0, 0)
        add_ring(m, "fate_ring", (0, f_y, 0), f_in, f_out, 2.0, 40)
        add_fate_markers(m, "fate", (f_in + f_out) / 2.0, f_y + 2.0, cfg["fate_marks"])
        pop_spin(m)
        tracks["fate_spin"] = stepped_track(m.model_name, "fate", 12, 1.5, 0.5)


def cell_of(x, y0, z):
    """台体所在的方块格（相对 anchor）：格心在 16 的整数倍上，y 取台体中点所在的一格。"""
    return (math.floor(x / 16.0 + 0.5 + 1e-9), math.floor((y0 + PEDESTAL_HEIGHT / 2.0) / 16.0 + 1e-9),
            math.floor(z / 16.0 + 0.5 + 1e-9))


def finish(m, slots, cells, tracks):
    clips = [{"name": "idle", "length": IDLE_LENGTH, "tracks": {**locator_tracks(m.model_name, len(slots)), **tracks}}]
    return m, slots, clips, cells


# ---------------------------------------------------------------- 三阶

def build_t1(uv):
    m = ModelBuilder(f"{PREFIX}_t1", NS, uv)
    tracks = {}
    add_terrace(m, "dais", 16, 11.5, 60, 4,
                [(52, "stone_top"), (34, "plate_scale"), (11.5, "plate_inner")],
                [(4, "stone_side")])
    add_core_bezel(m, 5)
    slots, cells = [], []
    for i, (x, z) in enumerate(((32, 32), (-32, 32), (-32, -32), (32, -32))):
        slots.append(add_pedestal(m, i, x, 4, z))
        cells.append(cell_of(x, 4, z))
    for k, (x, z) in enumerate(((52, 0), (0, 52), (-52, 0), (0, -52))):
        add_cluster(m, f"cluster_{k}", x, 4, z, s=0.7)
    add_studs(m, "plate_stud", 4, [polar(44, d) for d in (22.5, 67.5, 112.5, 157.5, 202.5, 247.5, 292.5, 337.5)])
    add_studs(m, "plate_stud_cardinal", 4, [polar(26, d) for d in (0, 90, 180, 270)])
    add_armillary(m, {
        "center_y": 48, "horizon": (35, 41), "horizon_sides": 24, "horizon_studs": (45, 135, 225, 315),
        "post_r": 38, "post_y0": 4,
        "ecliptic": (26, 30, 23.5, 1, 0),
        "inner": (16, 19, -2),
    }, tracks)
    add_visual_core(m, 1, tracks)
    return finish(m, slots, cells, tracks)


def build_t3(uv):
    m = ModelBuilder(f"{PREFIX}_t3", NS, uv)
    tracks = {}
    add_terrace(m, "outer_dais", 16, 58, 104, 4,
                [(96, "stone_top"), (78, "plate_scale"), (58, "plate_inner")],
                [(4, "stone_side")])
    add_upper_terrace(m, "inner_terrace", 16, 11.5, 60, 12,
                      [(53, "stone_top"), (36, "plate_scale"), (11.5, "plate_inner")],
                      [(4, "stone_side"), (8, "stone_side"), (12, "band_ticks")])
    add_core_bezel(m, 13)
    slots, cells = [], []
    inner = ((32, 32), (-32, 32), (-32, -32), (32, -32))
    outer = ((80, 32), (32, 80), (-32, 80), (-80, 32), (-80, -32), (-32, -80), (32, -80), (80, -32))
    for i, (x, z) in enumerate(inner):
        slots.append(add_pedestal(m, i, x, 12, z))
        cells.append(cell_of(x, 12, z))
    for j, (x, z) in enumerate(outer):
        slots.append(add_pedestal(m, 4 + j, x, 4, z))
        cells.append(cell_of(x, 4, z))
    for k, deg in enumerate((0, 90, 180, 270)):
        add_step(m, f"step_{k}", deg, 60, 68, 4, 4, 20)
    for k, (x, z) in enumerate(((64, 64), (-64, 64), (-64, -64), (64, -64))):
        add_cluster(m, f"cluster_{k}", x, 4, z, s=1.0)
    add_studs(m, "outer_stud", 4, [polar(72, d) for d in (22.5, 67.5, 112.5, 157.5, 202.5, 247.5, 292.5, 337.5)])
    add_studs(m, "outer_stud_cardinal", 4, [polar(84, d) for d in (0, 90, 180, 270)])
    add_studs(m, "inner_stud", 12, [polar(40, d) for d in (22.5, 67.5, 112.5, 157.5, 202.5, 247.5, 292.5, 337.5)])
    add_studs(m, "inner_stud_core", 12, [polar(23, d) for d in (0, 90, 180, 270)])
    add_armillary(m, {
        "center_y": 68, "horizon": (45, 52), "horizon_sides": 32,
        "horizon_studs": (22.5, 67.5, 112.5, 157.5, 202.5, 247.5, 292.5, 337.5),
        "post_r": 48, "post_y0": 12,
        "ecliptic": (32, 36, 23.5, 1, 0),
        "inner": (20, 23, -2),
        "fate": (56, 63, 56), "fate_marks": (10, 70, 135, 190, 260, 320),
    }, tracks)
    add_visual_core(m, 3, tracks)
    return finish(m, slots, cells, tracks)


def build_t5(uv):
    m = ModelBuilder(f"{PREFIX}_t5", NS, uv)
    tracks = {}
    add_terrace(m, "outer_dais", 16, 90, 144, 4,
                [(134, "stone_top"), (120, "plate_scale"), (90, "plate_inner")],
                [(4, "stone_side")])
    add_upper_terrace(m, "inner_terrace", 16, 11.5, 92, 12,
                      [(86, "stone_top"), (70, "plate_scale"), (40, "plate_inner"), (11.5, "plate_scale")],
                      [(4, "stone_side"), (8, "stone_side"), (12, "band_ticks")])
    add_core_bezel(m, 13)
    slots, cells = [], []
    inner = ((64, 32), (32, 64), (-32, 64), (-64, 32), (-64, -32), (-32, -64), (32, -64), (64, -32))
    outer = ((112, 48), (80, 96), (48, 112), (-48, 112), (-80, 96), (-112, 48),
             (-112, -48), (-80, -96), (-48, -112), (48, -112), (80, -96), (112, -48))
    for i, (x, z) in enumerate(inner):
        slots.append(add_pedestal(m, i, x, 12, z))
        cells.append(cell_of(x, 12, z))
    for j, (x, z) in enumerate(outer):
        slots.append(add_pedestal(m, 8 + j, x, 4, z))
        cells.append(cell_of(x, 4, z))
    for k, deg in enumerate((0, 90, 180, 270)):
        add_step(m, f"step_{k}", deg, 92, 100, 4, 4, 24)
    for k, deg in enumerate((22.5, 67.5, 112.5, 157.5, 202.5, 247.5, 292.5, 337.5)):
        px, pz = polar(84, deg)
        big = k % 2 == 0
        m.spire_mesh(f"spire_{k}", (px, 12, pz), 24 if big else 14, 3.2 if big else 2.3,
                     tip_offset=(1.2, -0.8) if big else (-0.8, 1.0), sides=8, seed=3 + k,
                     mat="amethyst", cap_mat="bronze_dark")
        if big:
            m.crystal_mesh(f"spire_{k}_shard", (px + 3.4, 12 + 2.6, pz - 2.6), 1.5, 4.2, "amethyst", sides=6,
                           rotation=(16, 0, -20))
    for k, (x, z) in enumerate(((56, 56), (-56, 56), (-56, -56), (56, -56))):
        add_cluster(m, f"cluster_{k}", x, 12, z, s=1.2)
    add_studs(m, "outer_stud", 4, [polar(112, d) for d in (37, 58.5, 127, 148.5, 217, 238.5, 307, 328.5)])
    add_studs(m, "outer_stud_cardinal", 4, [polar(124, d) for d in (0, 90, 180, 270)])
    add_studs(m, "inner_stud", 12, [polar(80, d) for d in (0, 90, 180, 270)])
    add_studs(m, "inner_stud_mid", 12, [polar(50, d) for d in (22.5, 67.5, 112.5, 157.5, 202.5, 247.5, 292.5, 337.5)])
    add_studs(m, "inner_stud_core", 12, [polar(20, d) for d in (45, 135, 225, 315)])
    add_armillary(m, {
        "center_y": 100, "horizon": (57, 65), "horizon_sides": 32,
        "horizon_studs": (22.5, 67.5, 112.5, 157.5, 202.5, 247.5, 292.5, 337.5),
        "post_r": 60, "post_y0": 12,
        "ecliptic": (42, 47.5, 23.5, 1, 0),
        "ring_b": (33, 38, 35, -1, 90),
        "inner": (23, 28, 2),
        "fate": (70, 78, 60), "fate_marks": (0, 40, 95, 150, 185, 240, 300),
    }, tracks)
    add_visual_core(m, 5, tracks)
    return finish(m, slots, cells, tracks)


# ---------------------------------------------------------------- 输出与校验

def check_winding(doc):
    """新网格逐个过绕序体检：返回需要翻面的构件。"""
    bad = []
    for element in doc["elements"]:
        if element["type"] != "mesh":
            continue
        _, report = outward_mesh(element)
        if report.reversed_faces:
            bad.append((element["name"], report.reversed_faces, report.input_faces))
    return bad


def animated_faces(doc, time):
    """按 idle 的 rotation 轨道采样某一时刻的全部面（预览件除外）。"""
    elements = {e["uuid"]: e for e in doc["elements"]}
    tracks = {}
    for anim in doc["animations"]:
        if anim["name"] != "idle":
            continue
        for animator in anim["animators"].values():
            for frame in animator["keyframes"]:
                if frame["channel"] == "rotation":
                    tracks.setdefault(animator["name"], []).append((frame["time"], frame["data_points"][0]))

    def rotation_at(name):
        frames = sorted(tracks.get(name, []), key=lambda item: item[0])
        if not frames:
            return None
        if time <= frames[0][0]:
            return [float(frames[0][1][axis]) for axis in "xyz"]
        for (t0, p0), (t1, p1) in zip(frames, frames[1:]):
            if t0 <= time <= t1:
                k = 0.0 if t1 == t0 else (time - t0) / (t1 - t0)
                return [float(p0[axis]) + (float(p1[axis]) - float(p0[axis])) * k for axis in "xyz"]
        return [float(frames[-1][1][axis]) for axis in "xyz"]

    def live(parents):
        out = []
        for parent in parents:
            rot = rotation_at(parent["name"])
            out.append({**parent, "rotation": rot} if rot is not None else parent)
        return out

    faces = []

    def walk(nodes, parents):
        for node in nodes:
            if isinstance(node, dict):
                walk(node.get("children", []), parents + [node])
            elif node in elements:
                element = elements[node]
                if element["name"].startswith("preview_item_"):
                    continue
                world = cube_world_faces if element["type"] == "cube" else mesh_world_faces
                faces.extend(world(element, live(parents)))

    walk(doc["outliner"], [])
    return faces


def verify(doc, cells):
    """交接前自检：台体选中框、核心格仅含视觉中心、光柱通道、动画最大包络。"""
    problems = []
    boxes = {}
    y_overflow_max = 0.0
    geometry = pedestal_geometry(doc)
    if sorted(geometry) != list(range(len(cells))):
        problems.append(f"pedestal ids {sorted(geometry)} != slots {list(range(len(cells)))}")
    for slot, pts in geometry.items():
        lo, hi = pts.min(axis=0), pts.max(axis=0)
        boxes[slot] = [round(float(v), 4) for v in np.r_[lo, hi]]
        cx, cy, cz = cells[slot]
        if lo[0] < cx - 1e-6 or hi[0] > cx + 1 + 1e-6 or lo[2] < cz - 1e-6 or hi[2] > cz + 1 + 1e-6:
            problems.append(f"pedestal {slot} box {boxes[slot]} leaves cell {(cx, cy, cz)} in x/z")
        if not cy - 1e-6 <= (lo[1] + hi[1]) / 2.0 <= cy + 1 + 1e-6:
            problems.append(f"pedestal {slot} centre y outside cell {(cx, cy, cz)}")
        y_overflow = max(0.0, cy - float(lo[1]), float(hi[1]) - (cy + 1))
        y_overflow_max = max(y_overflow_max, y_overflow)
    lo = np.full(3, 1e9)
    hi = np.full(3, -1e9)
    pillar_min = 1e9
    core_hits = 0
    core_nodes = [node for node in doc["outliner"]
                  if isinstance(node, dict) and node["name"] in {"core_visual", "core_dial_spin"}]
    if {node["name"] for node in core_nodes} != {"core_visual", "core_dial_spin"}:
        problems.append(f"expected core_visual and core_dial_spin groups, got {[node['name'] for node in core_nodes]}")
    core_doc = {**doc, "outliner": core_nodes}
    body_doc = {**doc, "outliner": [node for node in doc["outliner"] if node not in core_nodes]}
    core_faces = extract_scene_faces(core_doc, hide_preview=True)
    core_pts = np.vstack([pts for pts, _ in core_faces]) if core_faces else np.zeros((1, 3))
    steps = 48
    for step in range(steps + 1):
        body_faces = animated_faces(body_doc, IDLE_LENGTH * step / steps)
        for index, (pts, _) in enumerate(core_faces + body_faces):
            lo = np.minimum(lo, pts.min(axis=0))
            hi = np.maximum(hi, pts.max(axis=0))
            samples = np.vstack([pts, pts.mean(axis=0)])
            inside = ((np.abs(samples[:, 0]) < 7.99) & (np.abs(samples[:, 2]) < 7.99)
                      & (samples[:, 1] > 0.01) & (samples[:, 1] < 15.99))
            if index >= len(core_faces):
                core_hits += int(inside.sum())
            above = samples[:, 1] > 16.01
            if above.any():
                pillar_min = min(pillar_min, float(np.hypot(samples[above, 0], samples[above, 2]).min()))
    if core_hits:
        problems.append(f"{core_hits} non-core sample points inside the core cell")
    if pillar_min < 11.3:
        problems.append(f"pillar channel min radius {pillar_min:.2f} < 11.3")
    return {
        "pedestal_selection_bounds": boxes,
        "pedestal_y_overflow_blocks_max": round(y_overflow_max, 4),
        "anim_envelope_min_units": [round(float(v), 2) for v in lo],
        "anim_envelope_max_units": [round(float(v), 2) for v in hi],
        "pillar_channel_min_radius": round(pillar_min, 2),
        "visual_core_bounds_units": [round(float(v), 2) for v in np.r_[core_pts.min(axis=0), core_pts.max(axis=0)]],
        "core_cell_hits": core_hits,
        "problems": problems,
    }


def render_core_view(doc, atlas_np, title, out_path):
    """玩家视角预览：直接使用正式视觉中心与预览供物。"""
    scene = extract_scene_faces(doc, hide_preview=False)
    pts = np.vstack([p for p, _ in scene])
    mid = (pts.min(axis=0) + pts.max(axis=0)) * 0.5
    span = float(max(pts.max(axis=0) - pts.min(axis=0)) * 1.08)
    render_view(scene, atlas_np, 900, 720, mid, span, 32, 20,
                f"{title} | Player view (visual core + preview offerings)").save(out_path)


def render_center_details(docs, atlas_np, out_path):
    """同尺度中心近景，便于核对台面衔接与高阶冠瓣。"""
    sheet = Image.new("RGB", (1448, 560), (22, 26, 34))
    for index, (tier, doc) in enumerate(zip((1, 3, 5), docs)):
        core_nodes = [node for node in doc["outliner"]
                      if isinstance(node, dict) and node["name"] in {"core_visual", "core_dial_spin"}]
        scene = extract_scene_faces({**doc, "outliner": core_nodes}, hide_preview=True)
        frame = render_view(scene, atlas_np, 480, 560, (0, 27, 0), 82, 32, 25,
                            f"T{tier} | Star dial + amethyst crown")
        sheet.paste(frame, (index * 484, 0))
    sheet.save(out_path)


def render_idle_strip(doc, atlas_np, title, out_path, times=(0.0, 6.0, 12.0, 18.0)):
    """把 idle 循环按几个时刻采样成并排小图（静态五视图只画 t=0，这张用来看轨道）。"""
    frames = []
    for t in times:
        faces = animated_faces(doc, t)
        pts = np.vstack([p for p, _ in faces])
        mid = (pts.min(axis=0) + pts.max(axis=0)) * 0.5
        span = float(max(pts.max(axis=0) - pts.min(axis=0)) * 1.08)
        frames.append(render_view(faces, atlas_np, 420, 420, mid, span, 30, 24, f"{title} | idle t={t:.0f}s"))
    sheet = Image.new("RGB", (424 * len(frames) - 4, 420), (22, 26, 34))
    for i, frame in enumerate(frames):
        sheet.paste(frame, (i * 424, 0))
    sheet.save(out_path)


def render_lineup(docs, titles, atlas_np, out_path):
    widths = []
    for doc in docs:
        pts = np.vstack([p for p, _ in extract_scene_faces(doc, hide_preview=False)])
        widths.append(float(pts[:, 0].max() - pts[:, 0].min()))
    gap = 28.0
    total = sum(widths) + gap * (len(docs) - 1)
    cursor = -total / 2.0
    scene = []
    for doc, width in zip(docs, widths):
        scene.extend(extract_scene_faces(doc, hide_preview=False, offset=(cursor + width / 2.0, 0.0, 0.0)))
        cursor += width + gap
    pts = np.vstack([p for p, _ in scene])
    mid = (pts.min(axis=0) + pts.max(axis=0)) * 0.5
    width = float(pts[:, 0].max() - pts[:, 0].min())
    render_view(scene, atlas_np, 1500, 560, mid, width * 560.0 / 1500.0 * 1.3, 0, 18,
                " / ".join(titles)).save(out_path)


def main():
    atlas, uv = build_atlas()
    atlas.save(OUT_DIR / ATLAS_FILENAME)
    buf = io.BytesIO()
    atlas.save(buf, format="PNG")
    atlas_b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    atlas_np = np.array(atlas)

    tiers = [(1, build_t1), (3, build_t3), (5, build_t5)]
    docs, all_stats, slot_labels, summary = [], {}, [], {}
    for index, (tier, builder_fn) in enumerate(tiers):
        m, slots, clips, cells = builder_fn(uv)
        doc = make_bbmodel_doc(m, ATLAS_FILENAME, atlas_b64, clips)
        (OUT_DIR / f"{PREFIX}_t{tier}.bbmodel").write_text(
            json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        stats = compute_stats(doc, slots)
        render_5in1_sheet(doc, atlas_np, stats, f"{PREFIX} T{tier}", OUT_DIR / f"preview_t{tier}.png")
        render_core_view(doc, atlas_np, f"T{tier}", OUT_DIR / f"preview_core_t{tier}.png")
        render_idle_strip(doc, atlas_np, f"T{tier}", OUT_DIR / f"preview_idle_t{tier}.png")
        bad = check_winding(doc)
        checks = verify(doc, cells)
        docs.append(doc)
        all_stats[f"tier_{index}"] = stats
        slot_labels.append([f"{cx},{cy},{cz}" for cx, cy, cz in cells])
        summary[f"T{tier}"] = {
            "model": m.model_name,
            "slots": len(slots),
            "slotOrder": list(range(len(slots))),
            "pedestal_cells": cells,
            "locators": [[round(v, 2) for v in s] for s in slots],
            "clips": [c["name"] for c in clips],
            "idle_length": IDLE_LENGTH,
            "static_size_blocks": stats["static_size_blocks"],
            "bbox_min_units": stats["bbox_min_units"],
            "bbox_max_units": stats["bbox_max_units"],
            "quads": stats["total_quads"],
            "winding_reversed": bad,
            "checks": checks,
        }
        print(f"T{tier}: slots={len(slots)} quads={stats['total_quads']} "
              f"static_blocks={stats['static_size_blocks']} winding_reversed={len(bad)} "
              f"pillar_r={checks['pillar_channel_min_radius']} problems={checks['problems']}")

    render_slot_map("seii_circle slot map (number = authored ID, label = pedestal cell x,y,z; index order T1/T3/T5)",
                    ["T1 (4)", "T3 (12)", "T5 (20)"], slot_labels, all_stats, OUT_DIR / "slot_map.png")
    render_lineup(docs, ["T1", "T3", "T5"], atlas_np, OUT_DIR / "preview_all_tiers_lineup.png")
    render_center_details(docs, atlas_np, OUT_DIR / "preview_center_details.png")
    (OUT_DIR / "stats.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
    print("done:", OUT_DIR)


if __name__ == "__main__":
    main()
