"""Generator for 八方归元之仪 (gensokyou:bafang_guiyuan_circle) model ritual.

Business contract (from docs/model-ritual-design-briefs.md):
- Business ID : gensokyou:bafang_guiyuan_circle
- Tiers       : T2 / T3 / T4 / T5 (no T0/T1)
- Pedestals   : 4 / 8 / 16 / 24 cumulative Spirit Core cradles
- Role        : Managed Spirit-Core battery bank. Spirit energy lives inside real
                Spirit Cores placed on each pedestal; every cradle must be
                individually reachable, inspectable, and swappable. NOT a single
                fake giant energy crystal, and does not directly infuse players.
- Animations  : `idle` (calm standby loop, does NOT impersonate active throughput)
                + `active` (running convergence loop, requested by user).

Outputs in design/bafang-guiyuan/:
- bafang_guiyuan_atlas.png
- bafang_guiyuan_tier_{2,3,4,5}.bbmodel
- bafang_guiyuan_all_tiers_lineup.bbmodel
- preview_tier_{2,3,4,5}.png
- preview_all_tiers_lineup.png
- preview_active_anim.png
- slot_map.png
- stats.json
- recipes.json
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

HERE = Path(__file__).resolve().parent
DESIGN_ROOT = HERE.parent
if str(DESIGN_ROOT) not in sys.path:
    sys.path.insert(0, str(DESIGN_ROOT))

from _bbmodel_kit import (
    TEX_SIZE,
    ModelBuilder,
    clamp_rgb,
    compute_stats,
    cube_world_faces,
    extract_scene_faces,
    hash2,
    kf,
    make_bbmodel_doc,
    make_slot_idle_track,
    make_uid,
    mesh_world_faces,
    render_view,
    rot_matrix_zyx,
)
from _mesh_winding import outward_mesh

NS = "bafang_guiyuan"
PREFIX = "bafang_guiyuan"
ATLAS_FILENAME = f"{PREFIX}_atlas.png"
TIERS = [2, 3, 4, 5]

# 256x256 shared texture atlas layout (4x4 grid of 64x64 tiles)
UV_MAP: dict[str, tuple[int, int, int, int]] = {
    "slate_dark":     (0,   0,  64,  64),
    "slate_chiseled": (64,  0, 128,  64),
    "slate_step":     (128, 0, 192,  64),
    "quartz_main":    (192, 0, 256,  64),
    "quartz_inlay":   (0,  64,  64, 128),
    "brass_body":     (64, 64, 128, 128),
    "brass_trim":     (128,64, 192, 128),
    "copper_dark":    (192,64, 256, 128),
    "amethyst_deep":  (0, 128,  64, 192),
    "amethyst_glow":  (64,128, 128, 192),
    "violet_busbar":  (128,128,192, 192),
    "socket_plate":   (192,128,256, 192),
    "core_hearth":    (0, 192,  64, 256),
    "preview_shell":  (64,192, 128, 256),
    "preview_core":   (128,192,192, 256),
    "talisman_rune":  (192,192,256, 256),
}


def build_atlas() -> Image.Image:
    """Procedural 256x256 pixel-art atlas: dark slate, quartz, brass, amethyst."""
    img = Image.new("RGBA", (TEX_SIZE, TEX_SIZE), (0, 0, 0, 255))
    px = img.load()

    def fill_tile(key: str, fn):
        x0, y0, x1, y1 = UV_MAP[key]
        w, h = x1 - x0, y1 - y0
        for ly in range(h):
            for lx in range(w):
                px[x0 + lx, y0 + ly] = fn(lx, ly, w, h)

    # 1. Dark slate stone (heavy basaltic foundation)
    def t_slate_dark(x, y, w, h):
        n = hash2(x // 2, y // 2, 11)
        grain = (hash2(x, y, 17) - 0.5) * 10
        border = (x < 2 or y < 2 or x >= w - 2 or y >= h - 2)
        mortar = (y % 16 == 0) or ((x + (y // 16) * 8) % 32 == 0)
        base = 44 + n * 16 + grain
        if border or mortar:
            base -= 14
        return clamp_rgb(base * 0.90, base * 0.94, base * 1.12)

    # 2. Chiseled dark slate with carved geometric octagonal groove
    def t_slate_chiseled(x, y, w, h):
        r, g, b, _ = t_slate_dark(x, y, w, h)
        cx, cy = abs(x - 31.5), abs(y - 31.5)
        oct_d = max(cx, cy, (cx + cy) * 0.7071)
        if 25 <= oct_d <= 28 or 14 <= oct_d <= 16:
            return clamp_rgb(r + 26, g + 26, b + 34)
        if 21 <= oct_d <= 23:
            return clamp_rgb(r - 16, g - 16, b - 14)
        return (r, g, b, 255)

    # 3. Walkable slate deck / ramp tread with crisp slip-lines
    def t_slate_step(x, y, w, h):
        n = hash2(x // 2, y // 2, 29)
        base = 56 + n * 14
        if y % 8 == 0:
            base -= 16
        elif y % 8 == 1:
            base += 10
        if x < 3 or x >= w - 3:
            return clamp_rgb(base + 30, base + 28, base + 22)
        return clamp_rgb(base * 0.94, base * 0.96, base * 1.08)

    # 4. Crisp spiritual quartz / jade-white marble
    def t_quartz_main(x, y, w, h):
        n = hash2(x // 3, y // 3, 41)
        vein = math.sin((x * 0.14 + y * 0.22) + n * 2.2)
        base = 218 + n * 18 + (8 if vein > 0.72 else -6 if vein < -0.78 else 0)
        if x < 2 or y < 2 or x >= w - 2 or y >= h - 2:
            base -= 24
        return clamp_rgb(base * 0.98, base * 0.99, min(255, base * 1.03))

    # 5. Quartz inlaid with violet busbar channel
    def t_quartz_inlay(x, y, w, h):
        r, g, b, _ = t_quartz_main(x, y, w, h)
        dx = abs(x - 31.5)
        if dx < 4.5:
            pulse = 1.0 - dx / 5.0
            return clamp_rgb(168 + 62 * pulse, 118 + 68 * pulse, 238 + 17 * pulse)
        if dx < 7.5:
            return clamp_rgb(186, 152, 86)  # brass edging
        return (r, g, b, 255)

    # 6. Antique brass busbar body
    def t_brass_body(x, y, w, h):
        n = hash2(x // 2, y // 2, 53)
        sheen = math.sin((x + y) * 0.11) * 14
        r = 188 + n * 24 + sheen
        g = 148 + n * 20 + sheen * 0.85
        b = 72 + n * 14 + sheen * 0.4
        if y < 3 or y >= h - 3:
            r, g, b = r * 0.78, g * 0.78, b * 0.78
        return clamp_rgb(r, g, b)

    # 7. Bright gilded brass trim (calibrated markings)
    def t_brass_trim(x, y, w, h):
        n = hash2(x, y, 67)
        tick = (x % 8 == 0 and (y < 14 or y > h - 14))
        r = 228 + (n - 0.5) * 16 - (40 if tick else 0)
        g = 192 + (n - 0.5) * 14 - (35 if tick else 0)
        b = 104 + (n - 0.5) * 12 - (20 if tick else 0)
        return clamp_rgb(r, g, b)

    # 8. Dark bronze / weathered copper structural clamp
    def t_copper_dark(x, y, w, h):
        n = hash2(x // 2, y // 2, 79)
        rivet = ((x % 16 in (3, 4)) and (y % 16 in (3, 4)))
        r = 102 + n * 22 + (36 if rivet else 0)
        g = 82 + n * 18 + (28 if rivet else 0)
        b = 64 + n * 14 + (16 if rivet else 0)
        return clamp_rgb(r, g, b)

    # 9. Deep faceted amethyst crystal
    def t_amethyst_deep(x, y, w, h):
        n = hash2(x // 3, y // 3, 91)
        facet = ((x + y) // 10) % 3
        boost = (-16, 4, 24)[facet]
        return clamp_rgb(122 + boost + n * 18, 62 + boost * 0.7 + n * 12, 184 + boost + n * 22)

    # 10. Luminous amethyst relay crystal (bright emissive look)
    def t_amethyst_glow(x, y, w, h):
        cx, cy = (x - 31.5) / 32.0, (y - 31.5) / 32.0
        dist = math.hypot(cx, cy)
        core = max(0.0, 1.0 - dist * 0.85)
        n = hash2(x // 2, y // 2, 103) * 14
        return clamp_rgb(176 + 74 * core + n, 128 + 92 * core + n, 232 + 23 * core)

    # 11. Violet busbar conduit (dark housing + bright energy line)
    def t_violet_busbar(x, y, w, h):
        dy = abs(y - 31.5)
        if dy < 8:
            c = 1.0 - dy / 8.0
            return clamp_rgb(178 + 68 * c, 134 + 86 * c, 244 + 11 * c)
        if dy < 12:
            return clamp_rgb(206, 170, 92)
        return t_slate_dark(x, y, w, h)

    # 12. Core cradle socket plate (concentric brass & glowing violet contact)
    def t_socket_plate(x, y, w, h):
        d = math.hypot(x - 31.5, y - 31.5)
        if d < 10:
            p = 1.0 - d / 10.0
            return clamp_rgb(188 + 62 * p, 144 + 84 * p, 245 + 10 * p)
        if d < 14:
            return clamp_rgb(218, 180, 96)
        if d < 23:
            ang = math.atan2(y - 31.5, x - 31.5)
            spoke = abs(math.sin(ang * 4)) < 0.22
            if spoke:
                return clamp_rgb(184, 148, 76)
            return clamp_rgb(48, 52, 66)
        if d < 27:
            return clamp_rgb(216, 220, 228)
        return t_slate_dark(x, y, w, h)

    # 13. Central core hearth (bagua-inspired 8-spoke convergence floor)
    def t_core_hearth(x, y, w, h):
        dx, dy = x - 31.5, y - 31.5
        d = math.hypot(dx, dy)
        ang = math.atan2(dy, dx)
        if d < 7:
            return clamp_rgb(236, 206, 124)
        if 17 < d < 20 or 26 < d < 29:
            return clamp_rgb(212, 176, 94)
        if abs(math.sin(ang * 4)) < 0.12 and d < 28:
            return clamp_rgb(176, 132, 238)
        return t_slate_chiseled(x, y, w, h)

    # 14. Preview Spirit Core outer cage (brass/quartz frame for preview item only)
    def t_preview_shell(x, y, w, h):
        if x < 8 or y < 8 or x >= w - 8 or y >= h - 8:
            return clamp_rgb(228, 194, 108)
        return clamp_rgb(232, 236, 244)

    # 15. Preview Spirit Core inner orb (bright cyan-violet spirit core glow)
    def t_preview_core(x, y, w, h):
        d = math.hypot(x - 31.5, y - 31.5) / 32.0
        c = max(0.0, 1.0 - d)
        return clamp_rgb(112 + 128 * c, 214 + 41 * c, 242 + 13 * c)

    # 16. Floating convergence talisman / calibration plate
    def t_talisman_rune(x, y, w, h):
        if x < 5 or y < 5 or x >= w - 5 or y >= h - 5:
            return clamp_rgb(216, 178, 94)
        dx, dy = abs(x - 31.5), abs(y - 31.5)
        if (dx < 3 and dy < 20) or (dy < 3 and dx < 16) or (11 < math.hypot(dx, dy) < 14):
            return clamp_rgb(196, 152, 250)
        return clamp_rgb(228, 232, 240)

    fill_tile("slate_dark", t_slate_dark)
    fill_tile("slate_chiseled", t_slate_chiseled)
    fill_tile("slate_step", t_slate_step)
    fill_tile("quartz_main", t_quartz_main)
    fill_tile("quartz_inlay", t_quartz_inlay)
    fill_tile("brass_body", t_brass_body)
    fill_tile("brass_trim", t_brass_trim)
    fill_tile("copper_dark", t_copper_dark)
    fill_tile("amethyst_deep", t_amethyst_deep)
    fill_tile("amethyst_glow", t_amethyst_glow)
    fill_tile("violet_busbar", t_violet_busbar)
    fill_tile("socket_plate", t_socket_plate)
    fill_tile("core_hearth", t_core_hearth)
    fill_tile("preview_shell", t_preview_shell)
    fill_tile("preview_core", t_preview_core)
    fill_tile("talisman_rune", t_talisman_rune)
    return img


# ---------------------------------------------------------------------------
# Geometry building helpers
# ---------------------------------------------------------------------------

def add_hollow_ring(
    m: ModelBuilder,
    name: str,
    center: tuple[float, float, float],
    r_in: float,
    r_out: float,
    height: float,
    sides: int = 8,
    side_mat: str = "brass_body",
    top_mat: str = "brass_trim",
    bot_mat: str = "copper_dark",
    inner_mat: str = "violet_busbar",
    phase_deg: float | None = None,
    rotation=(0.0, 0.0, 0.0),
):
    """Closed manifold hollow polygonal ring (outward-facing winding)."""
    h2 = height * 0.5
    rings = [(-h2, r_in), (-h2, r_out), (h2, r_out), (h2, r_in)]
    mats = [bot_mat, side_mat, top_mat, inner_mat]
    return m.profile_mesh(
        name,
        center=center,
        sides=sides,
        rings=rings,
        materials=mats,
        caps=None,
        phase_deg=phase_deg,
        rotation=rotation,
    )


def add_core_hearth(m: ModelBuilder, y_deck: float, radius: float = 20.0):
    """Open octagonal terminal frame around the central Core block (0, 0..16, 0).

    Leaves the Core block 100% visible and clickable from all walkable approaches.
    """
    m.profile_mesh(
        "core_hearth_pad",
        center=(0.0, 0.0, 0.0),
        sides=8,
        rings=[(0.0, radius + 3.0), (max(1.5, y_deck * 0.45), radius), (max(2.0, y_deck * 0.5), radius - 2.0)],
        materials=["slate_chiseled", "brass_trim"],
        caps=("slate_dark", "core_hearth"),
    )
    # Four low diagonal brass terminal posts framing the core without blocking clicks
    for i in range(4):
        ang = math.radians(45 + i * 90)
        px = math.sin(ang) * (radius - 3.5)
        pz = math.cos(ang) * (radius - 3.5)
        m.cube(
            f"core_terminal_post_{i}",
            (px, y_deck * 0.5 + 4.5, pz),
            (3.0, 9.0, 3.0),
            side_mat="copper_dark",
            top_mat="brass_trim",
            rotation=(0.0, 45.0, 0.0),
        )
        m.crystal_mesh(
            f"core_terminal_tip_{i}",
            (px, y_deck * 0.5 + 10.6, pz),
            1.4,
            2.1,
            "amethyst_glow",
            sides=6,
        )

    # Compact receiver node at the actual transfer endpoint. It is a visual
    # terminal, not a second Spirit-Core storage slot or a giant battery crystal.
    m.profile_mesh(
        "core_receiver_socket",
        center=(0.0, y_deck, 0.0),
        sides=8,
        rings=[(0.0, 9.0), (1.2, 7.2), (2.2, 6.0)],
        materials=["slate_chiseled", "brass_trim"],
        caps=("slate_dark", "socket_plate"),
    )
    gem_bottom = y_deck + 2.2
    gem_top = 24.0  # meets the lower edge of the currently configured focus sphere
    gem_half_h = max(2.0, (gem_top - gem_bottom) * 0.5)
    gem_center_y = (gem_bottom + gem_top) * 0.5
    gem_radius = max(3.0, radius * 0.18)
    m.crystal_mesh(
        "core_receiver_prism",
        (0.0, gem_center_y, 0.0),
        gem_radius,
        gem_half_h,
        "amethyst_glow",
        sides=6,
    )
    add_hollow_ring(
        m,
        "core_receiver_clamp",
        center=(0.0, gem_center_y, 0.0),
        r_in=gem_radius + 0.5,
        r_out=gem_radius + 1.7,
        height=1.0,
        sides=8,
        side_mat="brass_body",
        top_mat="brass_trim",
        bot_mat="brass_body",
        inner_mat="amethyst_deep",
    )


def add_core_cradle(
    m: ModelBuilder,
    slot_idx: int,
    x: float,
    y_base: float,
    z: float,
    cradle_h: float = 12.0,
    facing_deg: float = 0.0,
) -> tuple[float, float, float]:
    """Build an unmistakable, open-top Spirit Core Cradle (核心座) at (x, y_base, z).

    Returns the real offering/core anchor point (sx, sy, sz) right above the socket.
    """
    # Stepped octagonal dark-stone base + white quartz collar + glowing socket plate
    m.profile_mesh(
        f"cradle_base_{slot_idx}",
        center=(x, y_base, z),
        sides=8,
        rings=[
            (0.0, 8.6),
            (cradle_h * 0.28, 7.6),
            (cradle_h * 0.72, 6.4),
            (cradle_h * 0.88, 7.2),
            (cradle_h, 6.8),
        ],
        materials=["slate_dark", "slate_chiseled", "quartz_main", "brass_trim"],
        caps=("slate_dark", "socket_plate"),
        rotation=(0.0, facing_deg, 0.0),
    )
    # Four open upward brass clamping prongs (never occlude the Spirit Core)
    prong_y = y_base + cradle_h + 2.4
    for p in range(4):
        ang = math.radians(facing_deg + 45 + p * 90)
        px = x + math.sin(ang) * 5.8
        pz = z + math.cos(ang) * 5.8
        m.cube(
            f"cradle_prong_{slot_idx}_{p}",
            (px, prong_y, pz),
            (1.6, 5.2, 2.0),
            side_mat="brass_body",
            top_mat="brass_trim",
            rotation=(0.0, facing_deg + 45 + p * 90, 0.0),
        )
    # Rear busbar terminal lug connecting cradle outward/inward to the busbar track
    return (x, y_base + cradle_h + 5.8, z)


def add_preview_spirit_core(m: ModelBuilder, slot_idx: int, pos: tuple[float, float, float]):
    """Preview-only Spirit Core sitting in `slot_i` (all named `preview_item_*`)."""
    sx, sy, sz = pos
    # Faceted glowing inner core
    m.crystal_mesh(f"preview_item_core_gem_{slot_idx}", (sx, sy, sz), 3.1, 4.1, "preview_core", sides=6)
    # Delicate equatorial brass ring around the preview core
    add_hollow_ring(
        m,
        f"preview_item_core_band_{slot_idx}",
        center=(sx, sy, sz),
        r_in=3.4,
        r_out=4.3,
        height=1.2,
        sides=8,
        side_mat="preview_shell",
        top_mat="brass_trim",
        bot_mat="brass_body",
        inner_mat="preview_core",
    )


def add_busbar_pylon(
    m: ModelBuilder,
    tag: str,
    x: float,
    y_base: float,
    z: float,
    height: float,
    base_r: float,
    yaw_deg: float,
    inward_target: tuple[float, float, float],
    tube_r: float = 2.6,
    add_double_arch: bool = False,
):
    """Tapered octagonal busbar pylon with curved overhead conductor arm."""
    m.profile_mesh(
        f"pylon_body_{tag}",
        center=(x, y_base, z),
        sides=8,
        rings=[
            (0.0, base_r),
            (height * 0.18, base_r * 0.86),
            (height * 0.72, base_r * 0.62),
            (height * 0.88, base_r * 0.76),
            (height, base_r * 0.42),
        ],
        materials=["slate_dark", "slate_chiseled", "quartz_main", "brass_body"],
        caps=("slate_dark", "brass_trim"),
        rotation=(0.0, yaw_deg, 0.0),
    )
    # Vertical amethyst conduit inlay strip on the inward-facing side
    in_x = -math.sin(math.radians(yaw_deg))
    in_z = -math.cos(math.radians(yaw_deg))
    m.cube(
        f"pylon_vein_{tag}",
        (x + in_x * (base_r * 0.68), y_base + height * 0.46, z + in_z * (base_r * 0.68)),
        (2.4, height * 0.56, 2.2),
        side_mat="violet_busbar",
        top_mat="amethyst_glow",
        rotation=(0.0, yaw_deg, 0.0),
    )
    # Finial crystal at top of pylon
    m.crystal_mesh(
        f"pylon_finial_{tag}",
        (x, y_base + height + 5.5, z),
        base_r * 0.34,
        6.2,
        "amethyst_deep",
        sides=6,
    )
    # Overhead curved busbar rib arching toward the central convergence crown
    p0 = (x + in_x * (base_r * 0.35), y_base + height * 0.86, z + in_z * (base_r * 0.35))
    tx, ty, tz = inward_target
    p_mid = ((p0[0] + tx) * 0.5, max(p0[1], ty) + 18.0, (p0[2] + tz) * 0.5)
    m.bezier_tube_mesh(
        f"pylon_arch_{tag}",
        p_start=p0,
        p_mid=p_mid,
        p_end=inward_target,
        radius_start=tube_r * 1.15,
        radius_mid=tube_r,
        radius_end=tube_r * 0.75,
        segments=8,
        sides=6,
        mat="brass_body",
        accent_mat="violet_busbar",
        jitter_amp=0.0,
        cap_ends=True,
    )
    if add_double_arch:
        # Secondary lower quartz-brass bracing rib for T5 grandeur
        p0b = (x + in_x * (base_r * 0.48), y_base + height * 0.56, z + in_z * (base_r * 0.48))
        p2b = (tx * 1.18, ty - 18.0, tz * 1.18)
        pmb = ((p0b[0] + p2b[0]) * 0.5, (p0b[1] + p2b[1]) * 0.5 + 10.0, (p0b[2] + p2b[2]) * 0.5)
        m.bezier_tube_mesh(
            f"pylon_brace_{tag}",
            p_start=p0b,
            p_mid=pmb,
            p_end=p2b,
            radius_start=tube_r * 0.85,
            radius_mid=tube_r * 0.7,
            radius_end=tube_r * 0.6,
            segments=7,
            sides=6,
            mat="quartz_main",
            accent_mat="brass_trim",
            jitter_amp=0.0,
            cap_ends=True,
        )


def add_radial_busbar_track(
    m: ModelBuilder,
    tag: str,
    x0: float,
    z0: float,
    x1: float,
    z1: float,
    y_top: float,
    width: float = 3.2,
    mat: str = "quartz_inlay",
):
    """Flush inlaid floor busbar connecting a cradle to the center or ring."""
    dx, dz = x1 - x0, z1 - z0
    length = math.hypot(dx, dz)
    if length < 1e-3:
        return
    yaw = math.degrees(math.atan2(dx, dz))
    mx, mz = (x0 + x1) * 0.5, (z0 + z1) * 0.5
    m.cube(
        f"track_{tag}",
        (mx, y_top + 0.45, mz),
        (width, 0.9, length),
        side_mat="brass_body",
        top_mat=mat,
        rotation=(0.0, yaw, 0.0),
    )


def add_orbital_prisms(
    m: ModelBuilder,
    group_name: str,
    y: float,
    radius: float,
    count: int,
    prism_r: float = 2.0,
    prism_h: float = 5.4,
):
    """Slim orbiting amethyst phase-relay needles (NOT a giant battery crystal)."""
    m.push_group(group_name, origin=(0.0, y, 0.0))
    for i in range(count):
        ang = i * math.tau / count
        px = math.sin(ang) * radius
        pz = math.cos(ang) * radius
        yaw = math.degrees(ang)
        m.crystal_mesh(
            f"{group_name}_prism_{i}",
            (px, y, pz),
            prism_r,
            prism_h,
            "amethyst_glow" if i % 2 == 0 else "amethyst_deep",
            sides=6,
            rotation=(0.0, yaw, 0.0),
        )
        m.cube(
            f"{group_name}_collar_{i}",
            (px, y, pz),
            (prism_r * 2.2, 1.4, prism_r * 2.2),
            side_mat="brass_trim",
            top_mat="brass_trim",
            rotation=(0.0, yaw, 0.0),
        )
    m.pop_group()


def add_animated_ring(
    m: ModelBuilder,
    group_name: str,
    y: float,
    r_in: float,
    r_out: float,
    height: float,
    sides: int = 8,
    tilt: tuple[float, float, float] = (0.0, 0.0, 0.0),
    n_nodes: int = 4,
    side_mat: str = "brass_body",
    top_mat: str = "brass_trim",
    inner_mat: str = "violet_busbar",
):
    """Floating induction/busbar ring with cardinal calibration tabs."""
    m.push_group(group_name, origin=(0.0, y, 0.0), rotation=tilt)
    add_hollow_ring(
        m,
        f"{group_name}_ring",
        center=(0.0, y, 0.0),
        r_in=r_in,
        r_out=r_out,
        height=height,
        sides=sides,
        side_mat=side_mat,
        top_mat=top_mat,
        bot_mat="copper_dark",
        inner_mat=inner_mat,
    )
    r_mid = (r_in + r_out) * 0.5
    for i in range(n_nodes):
        ang = i * math.tau / n_nodes
        nx = math.sin(ang) * (r_out + 1.4)
        nz = math.cos(ang) * (r_out + 1.4)
        yaw = math.degrees(ang)
        m.cube(
            f"{group_name}_tab_{i}",
            (nx, y, nz),
            (3.2, height + 2.2, 3.0),
            side_mat="quartz_main",
            top_mat="brass_trim",
            rotation=(0.0, yaw, 0.0),
        )
        # Small inward amethyst node
        ix = math.sin(ang) * (r_mid - (r_out - r_in) * 0.45)
        iz = math.cos(ang) * (r_mid - (r_out - r_in) * 0.45)
        m.crystal_mesh(
            f"{group_name}_gem_{i}",
            (ix, y, iz),
            1.4,
            2.4,
            "amethyst_glow",
            sides=6,
        )
    m.pop_group()


# ---------------------------------------------------------------------------
# Animation track builders (`idle` + `active`)
# ---------------------------------------------------------------------------

def make_ring_idle_track(tag: str, length: float, spin_deg: float, bob: float = 1.0, tilt_amp: float = 0.0) -> list[dict]:
    t1, t2, t3 = length * 0.25, length * 0.5, length * 0.75
    kfs = [
        kf(NS, "position", 0.0, 0.0, 0.0, 0.0, f"{tag}/ip0", "catmullrom"),
        kf(NS, "position", t2, 0.0, bob, 0.0, f"{tag}/ip1", "catmullrom"),
        kf(NS, "position", length, 0.0, 0.0, 0.0, f"{tag}/ip2", "catmullrom"),
        kf(NS, "rotation", 0.0, tilt_amp, 0.0, 0.0, f"{tag}/ir0", "linear"),
        kf(NS, "rotation", t1, 0.0, spin_deg * 0.25, tilt_amp, f"{tag}/ir1", "linear"),
        kf(NS, "rotation", t2, -tilt_amp, spin_deg * 0.5, 0.0, f"{tag}/ir2", "linear"),
        kf(NS, "rotation", t3, 0.0, spin_deg * 0.75, -tilt_amp, f"{tag}/ir3", "linear"),
        kf(NS, "rotation", length, tilt_amp, spin_deg, 0.0, f"{tag}/ir4", "linear"),
    ]
    return kfs


def make_ring_active_track(
    tag: str,
    length: float,
    spin_deg: float,
    lift: float = 3.5,
    pulse_y: float = 2.0,
    tilt_amp: float = 8.0,
    scale_amp: float = 1.06,
) -> list[dict]:
    """Energetic running-state convergence track: faster spin, elevated pulse, scale breathe."""
    t1, t2, t3 = length * 0.25, length * 0.5, length * 0.75
    return [
        kf(NS, "position", 0.0, 0.0, lift, 0.0, f"{tag}/ap0", "catmullrom"),
        kf(NS, "position", t1, 0.0, lift + pulse_y, 0.0, f"{tag}/ap1", "catmullrom"),
        kf(NS, "position", t2, 0.0, lift - pulse_y * 0.4, 0.0, f"{tag}/ap2", "catmullrom"),
        kf(NS, "position", t3, 0.0, lift + pulse_y, 0.0, f"{tag}/ap3", "catmullrom"),
        kf(NS, "position", length, 0.0, lift, 0.0, f"{tag}/ap4", "catmullrom"),
        kf(NS, "rotation", 0.0, tilt_amp, 0.0, 0.0, f"{tag}/ar0", "linear"),
        kf(NS, "rotation", t1, 0.0, spin_deg * 0.25, tilt_amp, f"{tag}/ar1", "linear"),
        kf(NS, "rotation", t2, -tilt_amp, spin_deg * 0.5, 0.0, f"{tag}/ar2", "linear"),
        kf(NS, "rotation", t3, 0.0, spin_deg * 0.75, -tilt_amp, f"{tag}/ar3", "linear"),
        kf(NS, "rotation", length, tilt_amp, spin_deg, 0.0, f"{tag}/ar4", "linear"),
        kf(NS, "scale", 0.0, 1.0, 1.0, 1.0, f"{tag}/as0", "catmullrom"),
        kf(NS, "scale", t2, scale_amp, scale_amp, scale_amp, f"{tag}/as1", "catmullrom"),
        kf(NS, "scale", length, 1.0, 1.0, 1.0, f"{tag}/as2", "catmullrom"),
    ]


def make_pylon_rings_tracks(tag: str, idle_len: float, active_len: float) -> tuple[list[dict], list[dict]]:
    idle_kfs = [
        kf(NS, "position", 0.0, 0.0, 0.0, 0.0, f"{tag}/ip0", "catmullrom"),
        kf(NS, "position", idle_len * 0.5, 0.0, 1.4, 0.0, f"{tag}/ip1", "catmullrom"),
        kf(NS, "position", idle_len, 0.0, 0.0, 0.0, f"{tag}/ip2", "catmullrom"),
    ]
    active_kfs = [
        kf(NS, "position", 0.0, 0.0, 3.6, 0.0, f"{tag}/ap0", "catmullrom"),
        kf(NS, "position", active_len * 0.5, 0.0, 6.4, 0.0, f"{tag}/ap1", "catmullrom"),
        kf(NS, "position", active_len, 0.0, 3.6, 0.0, f"{tag}/ap2", "catmullrom"),
        kf(NS, "scale", 0.0, 1.02, 1.02, 1.02, f"{tag}/as0", "catmullrom"),
        kf(NS, "scale", active_len * 0.5, 1.08, 1.08, 1.08, f"{tag}/as1", "catmullrom"),
        kf(NS, "scale", active_len, 1.02, 1.02, 1.02, f"{tag}/as2", "catmullrom"),
    ]
    return idle_kfs, active_kfs


# ---------------------------------------------------------------------------
# Tier 2: 四象汇流座 (4 slots) — ~9.5 x 9.5 x 5.4 blocks
# ---------------------------------------------------------------------------

def build_tier_2():
    m = ModelBuilder(f"{PREFIX}_tier_2", NS, UV_MAP)
    slots: list[tuple[float, float, float]] = []
    slot_labels: list[str] = []

    m.push_group("static_structure", origin=(0.0, 0.0, 0.0))

    # Stepped octagonal plinth (y = 0..6, apothem 66 -> ~8.9 blocks across)
    m.profile_mesh(
        "t2_plinth",
        center=(0.0, 0.0, 0.0),
        sides=8,
        rings=[(0.0, 68.0), (2.5, 66.0), (6.0, 62.0)],
        materials=["slate_dark", "slate_chiseled"],
        caps=("slate_dark", "slate_step"),
    )
    # Recessed quartz-inlaid octagonal busbar ring on deck
    add_hollow_ring(
        m,
        "t2_deck_busbar",
        center=(0.0, 6.6, 0.0),
        r_in=42.0,
        r_out=48.0,
        height=1.2,
        sides=8,
        side_mat="brass_body",
        top_mat="quartz_inlay",
        bot_mat="slate_dark",
        inner_mat="brass_trim",
    )
    # 4 cardinal sloped approach ramps (+Z, -Z, +X, -X) -> effortless walk onto deck
    for d, (rx, rz) in [("+Z", (0.0, 72.0)), ("-Z", (0.0, -72.0)), ("+X", (72.0, 0.0)), ("-X", (-72.0, 0.0))]:
        m.sloped_ramp_mesh(
            f"t2_ramp_{d}",
            center=(rx, 0.0, rz),
            width=22.0,
            length=12.0,
            h_low=0.0,
            h_high=6.0,
            direction=d,
            top_mat="slate_step",
            side_mat="slate_dark",
        )
    add_core_hearth(m, y_deck=6.0, radius=18.0)

    # 4 Core Cradles at intercardinal directions (+Z=South/Front, +X=East) -> keeps cardinal walkways open
    diag_specs = [
        ("SE", 45.0),
        ("NE", 135.0),
        ("NW", 225.0),
        ("SW", 315.0),
    ]
    r_slot = 45.0
    for idx, (lbl, deg) in enumerate(diag_specs):
        ang = math.radians(deg)
        sx, sz = math.sin(ang) * r_slot, math.cos(ang) * r_slot
        anchor = add_core_cradle(m, idx, sx, 6.0, sz, cradle_h=12.0, facing_deg=deg)
        slots.append(anchor)
        slot_labels.append(lbl)
        add_radial_busbar_track(m, f"t2_rad_{idx}", sx * 0.42, sz * 0.42, sx * 0.88, sz * 0.88, 6.0)
        # Curved brass overhead conduit from behind each cradle to the central convergence ring
        bx, bz = math.sin(ang) * 58.0, math.cos(ang) * 58.0
        add_busbar_pylon(
            m,
            tag=f"t2_{idx}",
            x=bx,
            y_base=6.0,
            z=bz,
            height=42.0,
            base_r=6.5,
            yaw_deg=deg,
            inward_target=(math.sin(ang) * 20.0, 56.0, math.cos(ang) * 20.0),
            tube_r=2.1,
        )

    m.pop_group()  # static_structure

    # Animated groups (well above player head height y=32)
    add_animated_ring(
        m, "anim_core_ring_inner", y=56.0, r_in=15.0, r_out=21.0, height=3.8, sides=8, n_nodes=4
    )
    add_orbital_prisms(m, "anim_hub_prisms", y=66.0, radius=11.0, count=4, prism_r=1.8, prism_h=4.6)

    # Preview Spirit Cores inside slot_0..3
    idle_tracks: dict[str, list[dict]] = {
        "anim_core_ring_inner": make_ring_idle_track("t2_ri", 6.0, 360.0, bob=1.1, tilt_amp=2.0),
        "anim_hub_prisms": make_ring_idle_track("t2_hp", 6.0, -360.0, bob=1.5, tilt_amp=0.0),
    }
    active_tracks: dict[str, list[dict]] = {
        "anim_core_ring_inner": make_ring_active_track("t2_ri", 2.0, 360.0, lift=3.2, pulse_y=1.8, tilt_amp=7.0, scale_amp=1.06),
        "anim_hub_prisms": make_ring_active_track("t2_hp", 2.0, -720.0, lift=4.2, pulse_y=2.6, tilt_amp=0.0, scale_amp=1.14),
    }
    for i, pos in enumerate(slots):
        gname = f"slot_{i}"
        m.push_group(gname, origin=pos)
        add_preview_spirit_core(m, i, pos)
        m.pop_group()
        idle_tracks[gname] = make_slot_idle_track(NS, f"t2_s{i}", 6.0, bob=1.0, phase_idx=i)
        active_tracks[gname] = make_slot_idle_track(NS, f"t2_sa{i}", 2.0, bob=1.8, phase_idx=i)

    anims = [
        {"name": "idle", "length": 6.0, "tracks": idle_tracks},
        {"name": "active", "length": 2.0, "tracks": active_tracks},
    ]
    return m, slots, slot_labels, anims


# ---------------------------------------------------------------------------
# Tier 3: 八方归元阵 (8 slots) — ~12.8 x 12.8 x 7.2 blocks
# ---------------------------------------------------------------------------

def build_tier_3():
    m = ModelBuilder(f"{PREFIX}_tier_3", NS, UV_MAP)
    slots: list[tuple[float, float, float]] = []
    slot_labels: list[str] = []

    m.push_group("static_structure", origin=(0.0, 0.0, 0.0))

    # Two-tier octagonal foundation (y = 0..8, apothem 90 -> ~12.2 blocks)
    m.profile_mesh(
        "t3_plinth_outer",
        center=(0.0, 0.0, 0.0),
        sides=8,
        rings=[(0.0, 92.0), (3.5, 90.0), (8.0, 86.0)],
        materials=["slate_dark", "slate_chiseled"],
        caps=("slate_dark", "slate_step"),
    )
    # Continuous octagonal busbar ring linking all 8 cradles
    add_hollow_ring(
        m,
        "t3_deck_busbar",
        center=(0.0, 8.6, 0.0),
        r_in=61.0,
        r_out=69.0,
        height=1.2,
        sides=8,
        side_mat="brass_body",
        top_mat="quartz_inlay",
        bot_mat="slate_dark",
        inner_mat="brass_trim",
    )
    # Inner quartz compass ring
    add_hollow_ring(
        m,
        "t3_inner_ring",
        center=(0.0, 8.4, 0.0),
        r_in=26.0,
        r_out=31.0,
        height=0.8,
        sides=8,
        side_mat="quartz_main",
        top_mat="brass_trim",
        bot_mat="slate_dark",
        inner_mat="quartz_main",
    )
    # 4 cardinal sloped approach ramps (+Z, -Z, +X, -X)
    for d, (rx, rz) in [("+Z", (0.0, 96.0)), ("-Z", (0.0, -96.0)), ("+X", (96.0, 0.0)), ("-X", (-96.0, 0.0))]:
        m.sloped_ramp_mesh(
            f"t3_ramp_{d}",
            center=(rx, 0.0, rz),
            width=24.0,
            length=14.0,
            h_low=0.0,
            h_high=8.0,
            direction=d,
            top_mat="slate_step",
            side_mat="slate_dark",
        )
    add_core_hearth(m, y_deck=8.0, radius=20.0)

    # 8 Core Cradles in true Bagua ring (22.5 + k*45 deg, r=65) -> cardinal ramps stay wide open
    oct_names = ["SSW", "WSW", "WNW", "NNW", "NNE", "ENE", "ESE", "SSE"]
    # Order clockwise starting from +Z/+X side for clean readable numbering
    r_slot = 65.0
    for idx in range(8):
        deg = 22.5 + idx * 45.0
        ang = math.radians(deg)
        sx, sz = math.sin(ang) * r_slot, math.cos(ang) * r_slot
        anchor = add_core_cradle(m, idx, sx, 8.0, sz, cradle_h=12.0, facing_deg=deg)
        slots.append(anchor)
        slot_labels.append(f"B{idx}")
        add_radial_busbar_track(m, f"t3_rad_{idx}", sx * 0.34, sz * 0.34, sx * 0.90, sz * 0.90, 8.0)

    # 4 Diagonal Busbar Pylons at 45, 135, 225, 315 deg (r=84) arching to dual-ring crown
    pylon_positions = []
    for idx in range(4):
        deg = 45.0 + idx * 90.0
        ang = math.radians(deg)
        px, pz = math.sin(ang) * 84.0, math.cos(ang) * 84.0
        pylon_positions.append((px, pz, deg))
        add_busbar_pylon(
            m,
            tag=f"t3_{idx}",
            x=px,
            y_base=8.0,
            z=pz,
            height=64.0,
            base_r=8.0,
            yaw_deg=deg,
            inward_target=(math.sin(ang) * 28.0, 76.0, math.cos(ang) * 28.0),
            tube_r=2.5,
        )

    m.pop_group()  # static_structure

    # Animated groups
    add_animated_ring(
        m, "anim_core_ring_inner", y=74.0, r_in=17.0, r_out=23.0, height=4.0, sides=8, n_nodes=4
    )
    add_animated_ring(
        m, "anim_core_ring_outer", y=84.0, r_in=28.0, r_out=35.0, height=3.8, sides=8,
        tilt=(6.0, 0.0, -4.0), n_nodes=8, side_mat="quartz_main", top_mat="brass_trim", inner_mat="amethyst_glow",
    )
    add_orbital_prisms(m, "anim_hub_prisms", y=94.0, radius=14.0, count=8, prism_r=1.7, prism_h=4.8)

    # Floating conductor collars around the 4 pylons
    m.push_group("anim_pylon_rings", origin=(0.0, 56.0, 0.0))
    for i, (px, pz, deg) in enumerate(pylon_positions):
        add_hollow_ring(
            m, f"t3_pylon_collar_{i}", (px, 56.0, pz), r_in=8.2, r_out=11.0, height=2.6, sides=8,
            side_mat="brass_trim", top_mat="quartz_main", inner_mat="amethyst_glow",
        )
    m.pop_group()

    idle_p, active_p = make_pylon_rings_tracks("t3_pr", 6.0, 2.0)
    idle_tracks = {
        "anim_core_ring_inner": make_ring_idle_track("t3_ri", 6.0, 360.0, bob=1.2, tilt_amp=2.0),
        "anim_core_ring_outer": make_ring_idle_track("t3_ro", 6.0, -360.0, bob=1.4, tilt_amp=5.0),
        "anim_hub_prisms": make_ring_idle_track("t3_hp", 6.0, 360.0, bob=1.6, tilt_amp=0.0),
        "anim_pylon_rings": idle_p,
    }
    active_tracks = {
        "anim_core_ring_inner": make_ring_active_track("t3_ri", 2.0, 360.0, lift=3.5, pulse_y=2.0, tilt_amp=8.0, scale_amp=1.06),
        "anim_core_ring_outer": make_ring_active_track("t3_ro", 2.0, -360.0, lift=4.5, pulse_y=2.2, tilt_amp=13.0, scale_amp=1.08),
        "anim_hub_prisms": make_ring_active_track("t3_hp", 2.0, 720.0, lift=5.0, pulse_y=3.0, tilt_amp=0.0, scale_amp=1.15),
        "anim_pylon_rings": active_p,
    }
    for i, pos in enumerate(slots):
        gname = f"slot_{i}"
        m.push_group(gname, origin=pos)
        add_preview_spirit_core(m, i, pos)
        m.pop_group()
        idle_tracks[gname] = make_slot_idle_track(NS, f"t3_s{i}", 6.0, bob=1.1, phase_idx=i)
        active_tracks[gname] = make_slot_idle_track(NS, f"t3_sa{i}", 2.0, bob=1.9, phase_idx=i)

    anims = [
        {"name": "idle", "length": 6.0, "tracks": idle_tracks},
        {"name": "active", "length": 2.0, "tracks": active_tracks},
    ]
    return m, slots, slot_labels, anims


# ---------------------------------------------------------------------------
# Tier 4: 双环归元殿 (16 slots) — ~15.8 x 15.8 x 9.8 blocks
# ---------------------------------------------------------------------------

def build_tier_4():
    m = ModelBuilder(f"{PREFIX}_tier_4", NS, UV_MAP)
    slots: list[tuple[float, float, float]] = []
    slot_labels: list[str] = []

    m.push_group("static_structure", origin=(0.0, 0.0, 0.0))

    # Inner floor deck (y = 0..6, r = 114)
    m.profile_mesh(
        "t4_base_deck",
        center=(0.0, 0.0, 0.0),
        sides=8,
        rings=[(0.0, 118.0), (3.0, 115.0), (6.0, 112.0)],
        materials=["slate_dark", "slate_chiseled"],
        caps=("slate_dark", "slate_step"),
    )
    # Raised outer amphitheater gallery ring (y = 6..18, r_in=76, r_out=112)
    add_hollow_ring(
        m,
        "t4_outer_gallery",
        center=(0.0, 12.0, 0.0),
        r_in=76.0,
        r_out=112.0,
        height=12.0,
        sides=8,
        side_mat="slate_chiseled",
        top_mat="slate_step",
        bot_mat="slate_dark",
        inner_mat="slate_chiseled",
    )
    # Inner & Outer busbar rings
    add_hollow_ring(
        m,
        "t4_inner_busbar",
        center=(0.0, 6.6, 0.0),
        r_in=52.0,
        r_out=59.0,
        height=1.2,
        sides=8,
        side_mat="brass_body",
        top_mat="quartz_inlay",
        bot_mat="slate_dark",
        inner_mat="brass_trim",
    )
    add_hollow_ring(
        m,
        "t4_outer_busbar",
        center=(0.0, 18.6, 0.0),
        r_in=92.0,
        r_out=100.0,
        height=1.2,
        sides=8,
        side_mat="brass_body",
        top_mat="quartz_inlay",
        bot_mat="slate_dark",
        inner_mat="brass_trim",
    )

    # 4 cardinal exterior ramps (ground y=0 -> outer gallery y=18) AND
    # 4 cardinal interior descending ramps (outer gallery y=18 -> inner deck y=6)
    for d, (ex, ez), (ix, iz), d_in in [
        ("+Z", (0.0, 122.0), (0.0, 72.0), "-Z"),
        ("-Z", (0.0, -122.0), (0.0, -72.0), "+Z"),
        ("+X", (122.0, 0.0), (72.0, 0.0), "-X"),
        ("-X", (-122.0, 0.0), (-72.0, 0.0), "+X"),
    ]:
        m.sloped_ramp_mesh(
            f"t4_ext_ramp_{d}",
            center=(ex, 0.0, ez),
            width=26.0,
            length=22.0,
            h_low=0.0,
            h_high=18.0,
            direction=d,
            top_mat="slate_step",
            side_mat="slate_dark",
        )
        m.sloped_ramp_mesh(
            f"t4_int_ramp_{d}",
            center=(ix, 6.0, iz),
            width=22.0,
            length=18.0,
            h_low=0.0,
            h_high=12.0,
            direction=d_in,
            top_mat="slate_step",
            side_mat="slate_chiseled",
        )

    add_core_hearth(m, y_deck=6.0, radius=20.0)

    # Inner Ring: 8 Core Cradles (slot_0..slot_7) on inner deck y=6, r=55
    for idx in range(8):
        deg = 22.5 + idx * 45.0
        ang = math.radians(deg)
        sx, sz = math.sin(ang) * 55.0, math.cos(ang) * 55.0
        anchor = add_core_cradle(m, idx, sx, 6.0, sz, cradle_h=12.0, facing_deg=deg)
        slots.append(anchor)
        slot_labels.append(f"I{idx}")
        add_radial_busbar_track(m, f"t4_irad_{idx}", sx * 0.36, sz * 0.36, sx * 0.92, sz * 0.92, 6.0)

    # Outer Ring: 8 Core Cradles (slot_8..slot_15) on outer gallery y=18, r=96
    for idx in range(8):
        slot_i = 8 + idx
        deg = 22.5 + idx * 45.0
        ang = math.radians(deg)
        sx, sz = math.sin(ang) * 96.0, math.cos(ang) * 96.0
        anchor = add_core_cradle(m, slot_i, sx, 18.0, sz, cradle_h=12.0, facing_deg=deg)
        slots.append(anchor)
        slot_labels.append(f"O{idx}")

    # 8 Perimeter Busbar Pylons at octagonal corners (22.5 + k*45? Put at 0/45/... Wait: keep 0/90/180/270 ramps clear!)
    # Place 8 pylons at 22.5 + k*45 deg, just behind the outer cradles (r=112)
    pylon_positions = []
    for idx in range(8):
        deg = 22.5 + idx * 45.0
        ang = math.radians(deg)
        px, pz = math.sin(ang) * 110.0, math.cos(ang) * 110.0
        pylon_positions.append((px, pz, deg))
        add_busbar_pylon(
            m,
            tag=f"t4_{idx}",
            x=px,
            y_base=18.0,
            z=pz,
            height=78.0,
            base_r=7.8,
            yaw_deg=deg,
            inward_target=(math.sin(ang) * 34.0, 102.0, math.cos(ang) * 34.0),
            tube_r=2.5,
        )

    m.pop_group()  # static_structure

    # Animated Triple-Ring Convergence Armillary
    add_animated_ring(
        m, "anim_core_ring_inner", y=98.0, r_in=18.0, r_out=25.0, height=4.2, sides=8, n_nodes=4
    )
    add_animated_ring(
        m, "anim_core_ring_mid", y=112.0, r_in=28.0, r_out=35.0, height=4.0, sides=8,
        tilt=(10.0, 0.0, -8.0), n_nodes=8, side_mat="quartz_main", top_mat="brass_trim", inner_mat="violet_busbar",
    )
    add_animated_ring(
        m, "anim_core_ring_outer", y=126.0, r_in=38.0, r_out=46.0, height=4.0, sides=8,
        tilt=(-6.0, 0.0, 8.0), n_nodes=8, side_mat="brass_body", top_mat="brass_trim", inner_mat="amethyst_glow",
    )
    add_orbital_prisms(m, "anim_hub_prisms", y=134.0, radius=18.0, count=8, prism_r=2.0, prism_h=5.6)

    m.push_group("anim_pylon_rings", origin=(0.0, 74.0, 0.0))
    for i, (px, pz, deg) in enumerate(pylon_positions):
        add_hollow_ring(
            m, f"t4_pylon_collar_{i}", (px, 74.0, pz), r_in=7.8, r_out=10.6, height=2.6, sides=8,
            side_mat="brass_trim", top_mat="quartz_main", inner_mat="amethyst_glow",
        )
    m.pop_group()

    idle_p, active_p = make_pylon_rings_tracks("t4_pr", 6.0, 2.0)
    idle_tracks = {
        "anim_core_ring_inner": make_ring_idle_track("t4_ri", 6.0, 360.0, bob=1.2, tilt_amp=2.0),
        "anim_core_ring_mid": make_ring_idle_track("t4_rm", 6.0, -360.0, bob=1.4, tilt_amp=6.0),
        "anim_core_ring_outer": make_ring_idle_track("t4_ro", 6.0, 360.0, bob=1.2, tilt_amp=4.0),
        "anim_hub_prisms": make_ring_idle_track("t4_hp", 6.0, -360.0, bob=1.8, tilt_amp=0.0),
        "anim_pylon_rings": idle_p,
    }
    active_tracks = {
        "anim_core_ring_inner": make_ring_active_track("t4_ri", 2.0, 360.0, lift=3.5, pulse_y=2.0, tilt_amp=8.0, scale_amp=1.06),
        "anim_core_ring_mid": make_ring_active_track("t4_rm", 2.0, -360.0, lift=4.5, pulse_y=2.4, tilt_amp=15.0, scale_amp=1.08),
        "anim_core_ring_outer": make_ring_active_track("t4_ro", 2.0, 360.0, lift=5.0, pulse_y=2.2, tilt_amp=12.0, scale_amp=1.07),
        "anim_hub_prisms": make_ring_active_track("t4_hp", 2.0, -720.0, lift=5.8, pulse_y=3.2, tilt_amp=0.0, scale_amp=1.16),
        "anim_pylon_rings": active_p,
    }
    for i, pos in enumerate(slots):
        gname = f"slot_{i}"
        m.push_group(gname, origin=pos)
        add_preview_spirit_core(m, i, pos)
        m.pop_group()
        idle_tracks[gname] = make_slot_idle_track(NS, f"t4_s{i}", 6.0, bob=1.1, phase_idx=i)
        active_tracks[gname] = make_slot_idle_track(NS, f"t4_sa{i}", 2.0, bob=1.9, phase_idx=i)

    anims = [
        {"name": "idle", "length": 6.0, "tracks": idle_tracks},
        {"name": "active", "length": 2.0, "tracks": active_tracks},
    ]
    return m, slots, slot_labels, anims


# ---------------------------------------------------------------------------
# Tier 5: 万象八方归元圣坛 (24 slots) — ~18.6 x 18.6 x 12.6 blocks
# ---------------------------------------------------------------------------

def build_tier_5():
    m = ModelBuilder(f"{PREFIX}_tier_5", NS, UV_MAP)
    slots: list[tuple[float, float, float]] = []
    slot_labels: list[str] = []

    m.push_group("static_structure", origin=(0.0, 0.0, 0.0))

    # Grand three-tier terraced octagonal amphitheater:
    # Inner Deck y = 4 (r = 0..140 base), Mid Terrace y = 16 (r = 72..140), Outer Gallery y = 28 (r = 108..140)
    m.profile_mesh(
        "t5_base_deck",
        center=(0.0, 0.0, 0.0),
        sides=8,
        rings=[(0.0, 146.0), (2.0, 144.0), (4.0, 140.0)],
        materials=["slate_dark", "slate_chiseled"],
        caps=("slate_dark", "slate_step"),
    )
    add_hollow_ring(
        m,
        "t5_mid_terrace",
        center=(0.0, 10.0, 0.0),
        r_in=72.0,
        r_out=140.0,
        height=12.0,
        sides=8,
        side_mat="slate_chiseled",
        top_mat="slate_step",
        bot_mat="slate_dark",
        inner_mat="slate_chiseled",
    )
    add_hollow_ring(
        m,
        "t5_outer_gallery",
        center=(0.0, 22.0, 0.0),
        r_in=106.0,
        r_out=140.0,
        height=12.0,
        sides=8,
        side_mat="slate_chiseled",
        top_mat="slate_step",
        bot_mat="slate_dark",
        inner_mat="quartz_main",
    )

    # Three concentric quartz-and-brass busbar rings
    for tag, y_b, ri, ro in [
        ("inner", 4.6, 51.0, 58.0),
        ("mid", 16.6, 86.0, 93.0),
        ("outer", 28.6, 120.0, 128.0),
    ]:
        add_hollow_ring(
            m,
            f"t5_{tag}_busbar",
            center=(0.0, y_b, 0.0),
            r_in=ri,
            r_out=ro,
            height=1.2,
            sides=8,
            side_mat="brass_body",
            top_mat="quartz_inlay",
            bot_mat="slate_dark",
            inner_mat="brass_trim",
        )

    # Walkable cardinal grand ramps:
    # Exterior ground y=0 -> Outer Gallery y=28; Outer Gallery y=28 -> Mid Terrace y=16 -> Inner Deck y=4
    for d, sign, axis in [("+Z", 1, "z"), ("-Z", -1, "z"), ("+X", 1, "x"), ("-X", -1, "x")]:
        d_in = {"+Z": "-Z", "-Z": "+Z", "+X": "-X", "-X": "+X"}[d]
        def pt(dist: float) -> tuple[float, float]:
            return (0.0, dist * sign) if axis == "z" else (dist * sign, 0.0)

        ex, ez = pt(151.0)
        m.sloped_ramp_mesh(
            f"t5_ext_ramp_{d}",
            center=(ex, 0.0, ez),
            width=28.0,
            length=26.0,
            h_low=0.0,
            h_high=28.0,
            direction=d,
            top_mat="slate_step",
            side_mat="slate_dark",
        )
        mx, mz = pt(104.0)
        m.sloped_ramp_mesh(
            f"t5_mid_ramp_{d}",
            center=(mx, 16.0, mz),
            width=24.0,
            length=16.0,
            h_low=0.0,
            h_high=12.0,
            direction=d_in,
            top_mat="slate_step",
            side_mat="slate_chiseled",
        )
        ix, iz = pt(69.0)
        m.sloped_ramp_mesh(
            f"t5_int_ramp_{d}",
            center=(ix, 4.0, iz),
            width=22.0,
            length=16.0,
            h_low=0.0,
            h_high=12.0,
            direction=d_in,
            top_mat="slate_step",
            side_mat="slate_chiseled",
        )

    add_core_hearth(m, y_deck=4.0, radius=22.0)

    # Ring A (slot_0..7): Inner Deck y=4, r=54
    for idx in range(8):
        deg = 22.5 + idx * 45.0
        ang = math.radians(deg)
        sx, sz = math.sin(ang) * 54.0, math.cos(ang) * 54.0
        anchor = add_core_cradle(m, idx, sx, 4.0, sz, cradle_h=12.0, facing_deg=deg)
        slots.append(anchor)
        slot_labels.append(f"A{idx}")
        add_radial_busbar_track(m, f"t5_arad_{idx}", sx * 0.40, sz * 0.40, sx * 0.92, sz * 0.92, 4.0)

    # Ring B (slot_8..15): Mid Terrace y=16, r=89
    for idx in range(8):
        slot_i = 8 + idx
        deg = 22.5 + idx * 45.0
        ang = math.radians(deg)
        sx, sz = math.sin(ang) * 89.0, math.cos(ang) * 89.0
        anchor = add_core_cradle(m, slot_i, sx, 16.0, sz, cradle_h=12.0, facing_deg=deg)
        slots.append(anchor)
        slot_labels.append(f"B{idx}")

    # Ring C (slot_16..23): Outer Gallery y=28, r=124
    for idx in range(8):
        slot_i = 16 + idx
        deg = 22.5 + idx * 45.0
        ang = math.radians(deg)
        sx, sz = math.sin(ang) * 124.0, math.cos(ang) * 124.0
        anchor = add_core_cradle(m, slot_i, sx, 28.0, sz, cradle_h=12.0, facing_deg=deg)
        slots.append(anchor)
        slot_labels.append(f"C{idx}")

    # 8 Monumental Octagonal Busbar Towers at outer rim (r=138, 22.5 + k*45 deg) with double arches
    pylon_positions = []
    for idx in range(8):
        deg = 22.5 + idx * 45.0
        ang = math.radians(deg)
        px, pz = math.sin(ang) * 138.0, math.cos(ang) * 138.0
        pylon_positions.append((px, pz, deg))
        add_busbar_pylon(
            m,
            tag=f"t5_{idx}",
            x=px,
            y_base=28.0,
            z=pz,
            height=104.0,
            base_r=9.2,
            yaw_deg=deg,
            inward_target=(math.sin(ang) * 44.0, 134.0, math.cos(ang) * 44.0),
            tube_r=3.0,
            add_double_arch=True,
        )

    m.pop_group()  # static_structure

    # Animated Quad-Ring Celestial Busbar Crown
    add_animated_ring(
        m, "anim_core_ring_inner", y=120.0, r_in=20.0, r_out=28.0, height=4.4, sides=8, n_nodes=4
    )
    add_animated_ring(
        m, "anim_core_ring_mid", y=138.0, r_in=32.0, r_out=40.0, height=4.2, sides=8,
        tilt=(12.0, 0.0, -8.0), n_nodes=8, side_mat="quartz_main", top_mat="brass_trim", inner_mat="violet_busbar",
    )
    add_animated_ring(
        m, "anim_core_ring_outer", y=156.0, r_in=44.0, r_out=53.0, height=4.4, sides=8,
        tilt=(-10.0, 0.0, 12.0), n_nodes=8, side_mat="brass_body", top_mat="brass_trim", inner_mat="amethyst_glow",
    )
    add_animated_ring(
        m, "anim_crown_halo", y=176.0, r_in=26.0, r_out=34.0, height=3.8, sides=8,
        n_nodes=8, side_mat="amethyst_deep", top_mat="brass_trim", inner_mat="amethyst_glow",
    )
    add_orbital_prisms(m, "anim_hub_prisms", y=148.0, radius=20.0, count=8, prism_r=2.3, prism_h=6.6)

    m.push_group("anim_pylon_rings", origin=(0.0, 102.0, 0.0))
    for i, (px, pz, deg) in enumerate(pylon_positions):
        add_hollow_ring(
            m, f"t5_pylon_collar_{i}", (px, 102.0, pz), r_in=9.2, r_out=12.4, height=3.0, sides=8,
            side_mat="brass_trim", top_mat="quartz_main", inner_mat="amethyst_glow",
        )
    m.pop_group()

    idle_p, active_p = make_pylon_rings_tracks("t5_pr", 6.0, 2.0)
    idle_tracks = {
        "anim_core_ring_inner": make_ring_idle_track("t5_ri", 6.0, 360.0, bob=1.3, tilt_amp=2.0),
        "anim_core_ring_mid": make_ring_idle_track("t5_rm", 6.0, -360.0, bob=1.5, tilt_amp=6.0),
        "anim_core_ring_outer": make_ring_idle_track("t5_ro", 6.0, 360.0, bob=1.5, tilt_amp=6.0),
        "anim_crown_halo": make_ring_idle_track("t5_ch", 6.0, -360.0, bob=1.6, tilt_amp=0.0),
        "anim_hub_prisms": make_ring_idle_track("t5_hp", 6.0, 360.0, bob=2.0, tilt_amp=0.0),
        "anim_pylon_rings": idle_p,
    }
    active_tracks = {
        "anim_core_ring_inner": make_ring_active_track("t5_ri", 2.0, 360.0, lift=4.0, pulse_y=2.2, tilt_amp=9.0, scale_amp=1.06),
        "anim_core_ring_mid": make_ring_active_track("t5_rm", 2.0, -360.0, lift=5.0, pulse_y=2.6, tilt_amp=16.0, scale_amp=1.08),
        "anim_core_ring_outer": make_ring_active_track("t5_ro", 2.0, 360.0, lift=5.5, pulse_y=2.6, tilt_amp=16.0, scale_amp=1.08),
        "anim_crown_halo": make_ring_active_track("t5_ch", 2.0, -360.0, lift=6.5, pulse_y=2.8, tilt_amp=6.0, scale_amp=1.10),
        "anim_hub_prisms": make_ring_active_track("t5_hp", 2.0, 720.0, lift=6.2, pulse_y=3.5, tilt_amp=0.0, scale_amp=1.18),
        "anim_pylon_rings": active_p,
    }
    for i, pos in enumerate(slots):
        gname = f"slot_{i}"
        m.push_group(gname, origin=pos)
        add_preview_spirit_core(m, i, pos)
        m.pop_group()
        idle_tracks[gname] = make_slot_idle_track(NS, f"t5_s{i}", 6.0, bob=1.2, phase_idx=i)
        active_tracks[gname] = make_slot_idle_track(NS, f"t5_sa{i}", 2.0, bob=2.0, phase_idx=i)

    anims = [
        {"name": "idle", "length": 6.0, "tracks": idle_tracks},
        {"name": "active", "length": 2.0, "tracks": active_tracks},
    ]
    return m, slots, slot_labels, anims


# ---------------------------------------------------------------------------
# Mesh winding verification + 4-tier preview & slot-map renderers
# ---------------------------------------------------------------------------

def normalize_and_verify_meshes(doc: dict):
    """Normalize winding with _mesh_winding.outward_mesh and verify 0 inward faces remain."""
    checked = 0
    for idx, e in enumerate(doc["elements"]):
        if e["type"] == "mesh":
            fixed, _ = outward_mesh(e)
            doc["elements"][idx] = fixed
            _, check_report = outward_mesh(fixed)
            if check_report.reversed_faces > 0:
                raise AssertionError(f"{doc['name']}/{e['name']}: still has {check_report.reversed_faces} inward faces!")
            checked += 1
    return checked


def sample_channel(animator: dict, channel: str, seconds: float) -> np.ndarray:
    frames = sorted((f for f in animator.get("keyframes", []) if f["channel"] == channel), key=lambda f: f["time"])
    if not frames:
        return np.full(3, 1.0 if channel == "scale" else 0.0)
    idx = 0
    a, b = frames[0], frames[-1]
    for i, (f0, f1) in enumerate(zip(frames, frames[1:])):
        if seconds <= f1["time"]:
            idx, a, b = i, f0, f1
            break
    t = 0.0 if a["time"] == b["time"] else float(np.clip((seconds - a["time"]) / (b["time"] - a["time"]), 0.0, 1.0))
    av = np.array([float(a["data_points"][0][k]) for k in "xyz"])
    bv = np.array([float(b["data_points"][0][k]) for k in "xyz"])
    if len(frames) > 1 and (a["interpolation"] == "catmullrom" or b["interpolation"] == "catmullrom"):
        p0 = np.array([float(frames[max(0, idx - 1)]["data_points"][0][k]) for k in "xyz"])
        p3 = np.array([float(frames[min(len(frames) - 1, idx + 2)]["data_points"][0][k]) for k in "xyz"])
        return 0.5 * (2 * av + (-p0 + bv) * t + (2 * p0 - 5 * av + 4 * bv - p3) * t * t + (-p0 + 3 * av - 3 * bv + p3) * t * t * t)
    return av + (bv - av) * t


def extract_animated_faces(doc: dict, clip_name: str, seconds: float, hide_preview: bool = False):
    elems = {e["uuid"]: e for e in doc["elements"]}
    clip = next(a for a in doc["animations"] if a["name"] == clip_name)
    animators = {a["name"]: a for a in clip["animators"].values()}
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
                    p = pts.copy()
                    for g in reversed(parents):
                        anim = animators.get(g["name"])
                        if anim is not None:
                            pivot = np.array(g["origin"], dtype=float)
                            sc = sample_channel(anim, "scale", seconds)
                            rot = sample_channel(anim, "rotation", seconds)
                            pos = sample_channel(anim, "position", seconds)
                            p = ((p - pivot) * sc) @ rot_matrix_zyx(*rot).T + pivot + pos
                    faces.append((p, uv))

    walk(doc["outliner"], [])
    return faces


def render_5in1_custom(doc: dict, atlas: np.ndarray, stats: dict, title: str, out_path: Path):
    faces_empty = extract_scene_faces(doc, hide_preview=True)
    faces_full = extract_scene_faces(doc, hide_preview=False)
    lo = np.array(stats["bbox_min_units"])
    hi = np.array(stats["bbox_max_units"])
    mid = (lo + hi) * 0.5
    span = float(max(hi - lo) * 1.18)
    bg = (20, 22, 32)

    pw, ph = 420, 420
    v_front = render_view(faces_full, atlas, pw, ph, mid, span, 0, 12, f"{title} | Front (+Z)", bg)
    v_side = render_view(faces_full, atlas, pw, ph, mid, span, 90, 12, f"{title} | Side (+X)", bg)
    v_top = render_view(faces_full, atlas, pw, ph, mid, span * 1.05, 0, 80, f"{title} | Top", bg)
    v_empty = render_view(faces_empty, atlas, pw, ph, mid, span * 1.02, 32, 22, f"{title} | Player View (Empty)", bg)
    v_full = render_view(faces_full, atlas, pw, ph, mid, span * 1.02, 32, 22, f"{title} | Player View (With Cores)", bg)

    sheet = Image.new("RGB", (pw * 3 + 8, ph * 2 + 4), (40, 44, 58))
    sheet.paste(v_front, (0, 0))
    sheet.paste(v_side, (pw + 4, 0))
    sheet.paste(v_top, (pw * 2 + 8, 0))
    sheet.paste(v_empty, (0, ph + 4))
    sheet.paste(v_full, (pw + 4, ph + 4))

    info = Image.new("RGB", (pw, ph), (22, 24, 34))
    d = ImageDraw.Draw(info)
    sx, sy, sz = stats["static_size_blocks"]
    cx, cy, cz = stats["clearance_blocks"]
    lines = [
        f"{title}",
        "-" * 38,
        f"Business ID : gensokyou:bafang_guiyuan_circle",
        f"Static Size : {sx:.1f} x {sz:.1f} x {sy:.1f} blocks",
        f"Clearance   : {cx} x {cz} x {cy} blocks",
        f"Quads       : {stats['total_quads']} (static {stats['static_quads']} / anim {stats['dynamic_quads']})",
        f"Elements    : {stats['mesh_elements']} meshes, {stats['cube_elements']} cubes",
        f"Animations  : idle (6.0s), active (2.0s)",
        f"Core Slots  : {stats['pedestal_count']} (explicit slotOrder)",
    ]
    y = 16
    for line in lines:
        d.text((14, y), line, fill=(218, 228, 248), font_size=13)
        y += 20
    # Show up to 12 slots in 2 columns so 24-slot T5 fits cleanly
    y += 6
    col_x = [14, 214]
    for i, s in enumerate(stats["slots"]):
        col = i // 12
        row = i % 12
        if col < 2:
            d.text(
                (col_x[col], y + row * 16),
                f"s{i:02d}:({s[0]:5.0f},{s[1]:3.0f},{s[2]:5.0f})",
                fill=(196, 186, 232),
                font_size=11,
            )
    sheet.paste(info, (pw * 2 + 8, ph + 4))
    sheet.save(out_path)


def render_slot_map_4tier(all_stats: dict, slot_labels_by_tier: dict[int, list[str]], out_path: Path):
    cw, ch = 440, 440
    sheet = Image.new("RGB", (cw * 2 + 8, ch * 2 + 50), (20, 22, 32))
    ImageDraw.Draw(sheet).text(
        (16, 12),
        "Bafang Guiyuan (bafang_guiyuan_circle) | Slot Locator Map (T2:4 / T3:8 / T4:16 / T5:24) | Core at (0,0)",
        fill=(220, 230, 250),
        font_size=16,
    )
    titles = {
        2: "T2 Four-Way Hub (4 slots)",
        3: "T3 Eight-Way Array (8 slots)",
        4: "T4 Dual-Ring Hall (16 slots)",
        5: "T5 Grand Amphitheater (24 slots)",
    }
    ring_colors = [(232, 184, 86), (176, 134, 242), (118, 216, 232)]

    for idx, t in enumerate(TIERS):
        st = all_stats[f"tier_{t}"]
        tile = Image.new("RGB", (cw, ch), (26, 28, 40))
        d = ImageDraw.Draw(tile)
        ox, oy = cw // 2, ch // 2
        lo_x, _, lo_z = st["bbox_min_units"]
        hi_x, _, hi_z = st["bbox_max_units"]
        max_ext = max(abs(lo_x), abs(hi_x), abs(lo_z), abs(hi_z), 56.0) * 1.18
        sc = (cw * 0.44) / max_ext

        # 1-block grid
        step = 16.0 * sc
        if step >= 7:
            for g in range(-12, 13):
                gx, gy = int(ox + g * step), int(oy + g * step)
                if 0 <= gx < cw:
                    d.line([(gx, 0), (gx, ch)], fill=(38, 42, 56), width=1)
                if 0 <= gy < ch:
                    d.line([(0, gy), (cw, gy)], fill=(38, 42, 56), width=1)

        d.rectangle([ox + lo_x * sc, oy + lo_z * sc, ox + hi_x * sc, oy + hi_z * sc], outline=(136, 156, 204), width=2)
        d.ellipse([ox - 8, oy - 8, ox + 8, oy + 8], fill=(168, 112, 238), outline=(250, 245, 255), width=2)
        d.text((ox - 28, oy - 22), "Core(0,0)", fill=(224, 232, 248), font_size=11)
        d.line([(ox, oy + 14), (ox, ch - 24)], fill=(108, 178, 224), width=2)
        d.text((ox - 28, ch - 20), "+Z Front", fill=(142, 206, 248), font_size=12)

        labels = slot_labels_by_tier[t]
        for si, (sx, sy, sz) in enumerate(st["slots"]):
            px, py = int(ox + sx * sc), int(oy + sz * sc)
            col = ring_colors[min(2, si // 8)]
            r_dot = 9 if len(st["slots"]) >= 16 else 10
            d.ellipse([px - r_dot, py - r_dot, px + r_dot, py + r_dot], fill=col, outline=(255, 248, 224), width=2)
            txt = str(si)
            d.text((px - (6 if si >= 10 else 3), py - 6), txt, fill=(20, 20, 24), font_size=10)
            if len(st["slots"]) <= 16:
                d.text((px + 11, py - 6), labels[si], fill=(236, 228, 200), font_size=10)

        d.text(
            (12, 10),
            f"{titles[t]} [{st['clearance_blocks'][0]}x{st['clearance_blocks'][2]}x{st['clearance_blocks'][1]}]",
            fill=(220, 230, 250),
            font_size=13,
        )
        col_i, row_i = idx % 2, idx // 2
        sheet.paste(tile, (col_i * (cw + 4) + 2, 44 + row_i * (ch + 4)))

    sheet.save(out_path)


def render_lineup_4tier(docs: list[dict], atlas: np.ndarray, atlas_b64: str):
    offsets = [-340.0, -145.0, 90.0, 385.0]
    all_faces = []
    lineup_builder = ModelBuilder(f"{PREFIX}_all_tiers_lineup", NS, {})
    for t, doc, ox in zip(TIERS, docs, offsets):
        all_faces.extend(extract_scene_faces(doc, hide_preview=False, offset=(ox, 0.0, 0.0)))
        g = {
            "name": f"tier_{t}",
            "origin": [ox, 0.0, 0.0],
            "rotation": [0.0, 0.0, 0.0],
            "color": t,
            "uuid": make_uid(NS, f"lineup/tier_{t}"),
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
            nid = make_uid(NS, f"lineup/t{t}/{e['uuid']}")
            remap[e["uuid"]] = nid
            ne["uuid"] = nid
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
                    ng["uuid"] = make_uid(NS, f"lineup/t{t}/g/{n['uuid']}")
                    ng["origin"] = [round(ng["origin"][0] + ox, 4), ng["origin"][1], ng["origin"][2]]
                    ng["children"] = clone_nodes(n.get("children", []))
                    res.append(ng)
                else:
                    res.append(remap[n])
            return res

        g["children"] = clone_nodes(doc["outliner"])
        lineup_builder.outliner.append(g)

    lineup_doc = make_bbmodel_doc(lineup_builder, ATLAS_FILENAME, atlas_b64, [])
    (HERE / f"{PREFIX}_all_tiers_lineup.bbmodel").write_text(
        json.dumps(lineup_doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8"
    )

    pw, ph = 360, 340
    bg = (20, 22, 32)
    labels = [
        "T2 Four-Way Hub (4 slots)",
        "T3 Eight-Way Array (8 slots)",
        "T4 Dual-Ring Hall (16 slots)",
        "T5 Grand Amphitheater (24 slots)",
    ]
    top_row = []
    for doc, lbl in zip(docs, labels):
        f = extract_scene_faces(doc, hide_preview=False)
        pts = np.vstack([p for p, _ in f])
        mid = (pts.min(axis=0) + pts.max(axis=0)) * 0.5
        span = float(max(pts.max(axis=0) - pts.min(axis=0)) * 1.15)
        top_row.append(render_view(f, atlas, pw, ph, mid, span, 28, 20, lbl, bg))

    pano_w = pw * 4 + 12
    pano_h = 460
    pano = render_view(
        all_faces,
        atlas,
        pano_w,
        pano_h,
        center=(25.0, 72.0, 0.0),
        span=380.0,
        yaw_deg=14,
        pitch_deg=16,
        label="Bafang Guiyuan T2 -> T3 -> T4 -> T5 | 1:1 Scale Lineup",
        bg_rgb=bg,
    )
    canvas = Image.new("RGB", (pano_w, ph + pano_h + 4), (40, 44, 58))
    for i, img in enumerate(top_row):
        canvas.paste(img, (i * (pw + 4), 0))
    canvas.paste(pano, (0, ph + 4))
    canvas.save(HERE / "preview_all_tiers_lineup.png")


def render_active_anim_comparison(doc_t5: dict, atlas: np.ndarray, stats_t5: dict, out_path: Path):
    """Compare idle vs active keyframes side by side on T5 so the running animation is clear."""
    lo = np.array(stats_t5["bbox_min_units"])
    hi = np.array(stats_t5["bbox_max_units"])
    mid = (lo + hi) * 0.5 + np.array([0.0, 24.0, 0.0])
    span = float(max(hi - lo) * 0.92)
    bg = (20, 22, 32)
    pw, ph = 420, 420

    panels = [
        ("idle", 0.0, "T5 idle | t = 0.0s (standby base)"),
        ("idle", 3.0, "T5 idle | t = 3.0s (gentle breath)"),
        ("active", 0.5, "T5 active | t = 0.5s (lifted + fast precession)"),
        ("active", 1.0, "T5 active | t = 1.0s (expanded peak convergence)"),
    ]
    sheet = Image.new("RGB", (pw * 2 + 4, ph * 2 + 4), (40, 44, 58))
    for i, (clip, sec, title) in enumerate(panels):
        f = extract_animated_faces(doc_t5, clip, sec, hide_preview=False)
        im = render_view(f, atlas, pw, ph, mid, span, 26, 16, title, bg)
        sheet.paste(im, ((i % 2) * (pw + 4), (i // 2) * (ph + 4)))
    sheet.save(out_path)


def main():
    HERE.mkdir(parents=True, exist_ok=True)
    atlas_img = build_atlas()
    atlas_img.save(HERE / ATLAS_FILENAME)
    buf = io.BytesIO()
    atlas_img.save(buf, format="PNG")
    atlas_b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    atlas_np = np.array(atlas_img)

    builders = {2: build_tier_2, 3: build_tier_3, 4: build_tier_4, 5: build_tier_5}
    titles = {
        2: "Bafang Guiyuan T2 (4 slots)",
        3: "Bafang Guiyuan T3 (8 slots)",
        4: "Bafang Guiyuan T4 (16 slots)",
        5: "Bafang Guiyuan T5 (24 slots)",
    }

    docs = []
    all_stats = {}
    slot_labels_by_tier: dict[int, list[str]] = {}

    for t in TIERS:
        b, slots, slot_labels, anims = builders[t]()
        doc = make_bbmodel_doc(b, ATLAS_FILENAME, atlas_b64, anims)
        checked = normalize_and_verify_meshes(doc)
        bb_path = HERE / f"{PREFIX}_tier_{t}.bbmodel"
        bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

        st = compute_stats(doc, slots)
        # Account for active animation vertical lift (+8 units = 0.5 block) in anim_max_blocks & clearance
        st["anim_max_blocks"] = [
            round(st["static_size_blocks"][0] + 0.6, 2),
            round(st["static_size_blocks"][1] + 0.9, 2),
            round(st["static_size_blocks"][2] + 0.6, 2),
        ]
        st["clearance_blocks"] = [int(math.ceil(v)) for v in st["anim_max_blocks"]]
        st["animations"] = [a["name"] for a in anims]
        st["slot_order"] = [f"slot_{i}" for i in range(len(slots))]
        st["slot_labels"] = slot_labels
        st["meshes_verified_outward"] = checked
        all_stats[f"tier_{t}"] = st
        slot_labels_by_tier[t] = slot_labels

        render_5in1_custom(doc, atlas_np, st, titles[t], HERE / f"preview_tier_{t}.png")
        docs.append(doc)
        print(
            f"[{PREFIX}] T{t}: static={st['static_size_blocks']} blk | clearance={st['clearance_blocks']} blk | "
            f"slots={st['pedestal_count']} | quads={st['total_quads']} "
            f"(static {st['static_quads']} / anim {st['dynamic_quads']}) | meshes_ok={checked}"
        )

    render_slot_map_4tier(all_stats, slot_labels_by_tier, HERE / "slot_map.png")
    render_lineup_4tier(docs, atlas_np, atlas_b64)
    render_active_anim_comparison(docs[-1], atlas_np, all_stats["tier_5"], HERE / "preview_active_anim.png")

    (HERE / "stats.json").write_text(json.dumps(all_stats, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    # Draft recipes placeholder (per hard constraint #6: visual materials do not lock progression; developer verifies)
    recipes = {
        "_note": "Draft core recipe suggestions only; progression & exact item IDs pending developer confirmation.",
        "tier_2": ["待开发核定（≤9格，匹配 T2 进度）"],
        "tier_3": ["待开发核定（≤9格，含 T2 核心升级或匹配 T3 进度）"],
        "tier_4": ["待开发核定（≤9格，含 T3 核心升级或匹配 T4 进度）"],
        "tier_5": ["待开发核定（≤9格，含 T4 核心升级或匹配 T5 进度）"],
    }
    (HERE / "recipes.json").write_text(json.dumps(recipes, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"[{PREFIX}] Done! All assets generated in {HERE}")


if __name__ == "__main__":
    main()
