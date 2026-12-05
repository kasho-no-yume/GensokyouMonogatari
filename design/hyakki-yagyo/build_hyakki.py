"""Builds the Hyakki Yagyo (百鬼夜行) model ritual sources.

Outputs (design/hyakki-yagyo/):
  hyakki_yagyo_t{1,2,3}.bbmodel      editable sources (T1/T2/T3, 4/8/8 pedestals)
  hyakki_yagyo_atlas.png             shared 256x256 atlas
  hyakki_yagyo_t{1,2,3}_preview.png  five-view sheets
  hyakki_yagyo_slot_map.png          pedestal numbering
  hyakki_yagyo_lineup.png            same-scale tier comparison
  stats.json                         sizes, slots, selection boxes, self-checks

Run: python design/hyakki-yagyo/build_hyakki.py
"""
from __future__ import annotations

import base64
import io
import json
import math
import sys
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(HERE.parent))

from _bbmodel_kit import (ModelBuilder, add_preview_tool, compute_stats, cube_world_faces, extract_scene_faces, hash2, kf,
                          make_bbmodel_doc, mesh_world_faces, render_5in1_sheet, render_slot_map, render_view)
from _mesh_winding import outward_mesh
import _hyakki_geo as G
from atlas_tiles import build_atlas

NS = "hyakki-yagyo"
IDLE = 6.0
ATLAS_NAME = "hyakki_yagyo_atlas.png"


# ------------------------------------------------------------------ animation
class Anim:
    def __init__(self):
        self.tracks: dict[str, list[dict]] = {}

    def add(self, group, keys):
        if group in self.tracks:
            raise ValueError(f"duplicate track for {group}")
        self.tracks[group] = keys


def sway_track(tag, period, amp_x, amp_z, phase=0.0, lag=0.22, samples=12):
    """Pendulum sway sampled from a sine (linear keys) so the loop seam is exact."""
    n = int(round(IDLE / period * samples))
    out = []
    first = None
    for k in range(n + 1):
        t = IDLE * k / n
        ang = math.tau * (t / period + phase)
        rx = amp_x * math.sin(ang)
        rz = amp_z * math.sin(ang - math.tau * lag)
        if k == 0:
            first = (rx, rz)
        if k == n:
            rx, rz = first
        out.append(kf(NS, "rotation", t, rx, 0.0, rz, f"{tag}/r{k}", "linear"))
    return out


def flicker_track(tag, seed, samples=24, amp=0.13):
    out = []
    for k in range(samples + 1):
        t = IDLE * k / samples
        if k in (0, samples):
            sx = sy = 1.0
        else:
            a = hash2(k, seed, 7) * 2 - 1
            b = hash2(k, seed, 13) - 0.5
            sy = 1.0 + amp * a
            sx = 1.0 - 0.5 * amp * a + 0.05 * b
        out.append(kf(NS, "scale", t, sx, sy, sx, f"{tag}/s{k}", "linear"))
    return out


# ------------------------------------------------------------------ parts
def dais(m, tag, half, c, y0, y1, mat):
    return G.prism(m, tag, G.chamfer_square(half, c), y0, y1, mat, hole=8.0)


def tier_inlay(m, tag, half, c, y, *, core_ring=False, inset=5.0, width=1.2, bars=()):
    outline = G.chamfer_square(half, c)
    G.ring_strip(m, f"{tag}_strip", G.offset_outline(outline, inset), G.offset_outline(outline, inset + width),
                 y, y + 0.5, "gold")
    if core_ring:
        G.ring_strip(m, f"{tag}_core_ring", G.sq(0, 0, 14.5), G.sq(0, 0, 13.0), y, y + 0.5, "gold")
    for i, (x0, z0, x1, z1) in enumerate(bars):
        G.bar(m, f"{tag}_bar_{i}", x0, z0, x1, z1, y, width, 0.5, "gold")


def core_collar(m, y, h):
    G.ring_strip(m, "core_collar", G.sq(0, 0, 11.0), G.sq(0, 0, 8.0), y, y + h, "black")
    G.ring_strip(m, "core_collar_cap", G.sq(0, 0, 11.4), G.sq(0, 0, 8.0), y + h, y + h + 0.6, "gold")


def step(m, name, w, y, z, h=2.5, d=4.0, mat="stone"):
    G.box(m, name, -w / 2, y, z, w / 2, y + h, z + d, mat, faces="sewud")


def path(m, name, half, z0, z1):
    G.box(m, name, -half, 0, z0, half, 1, z1, "stone", top="path", mode="tile", faces="nsewu")


def pedestal(m, sid, x, y0, z, tall=False):
    """Offering stand: whole body in pedestal_body_<id>, item locator in slot_<id>."""
    m.push_group(f"pedestal_body_{sid}")
    G.box(m, f"ped_base_{sid}", x - 6, y0, z - 6, x + 6, y0 + 2, z + 6, "stone", faces="nsewu")
    G.box(m, f"ped_step_{sid}", x - 5, y0 + 2, z - 5, x + 5, y0 + 4, z + 5, "stone", faces="nsewu")
    post_h = 7.0 if tall else 6.0
    G.lathe(m, f"ped_post_{sid}", (x, y0 + 4, z), 8, [(0, 2.8), (post_h, 2.4)], ["wood_v"])
    by = y0 + (7.0 if tall else 6.4)
    G.lathe(m, f"ped_band_{sid}", (x, by, z), 8, [(0, 3.15), (1.4, 3.15)], ["gold"], cap_top="gold", cap_bottom="gold")
    fy = y0 + 4 + post_h
    G.lathe(m, f"ped_flare_{sid}", (x, fy, z), 4, [(0, 2.2), (1.6, 5.6)], ["black"])
    ty = fy + 1.6
    G.box(m, f"ped_tray_{sid}", x - 7, ty, z - 7, x + 7, ty + 1.4, z + 7, "red", faces="nsewud")
    G.ring_strip(m, f"ped_rim_{sid}", G.sq(x, z, 7.0), G.sq(x, z, 6.0), ty + 1.4, ty + 2.4, "gold")
    for k, (sx, sz) in enumerate(((1, 1), (-1, 1), (-1, -1), (1, -1))):
        cx, cz = x + sx * 6.2, z + sz * 6.2
        G.box(m, f"ped_stud_{sid}_{k}", cx - 0.9, ty + 1.4, cz - 0.9, cx + 0.9, ty + 2.8, cz + 0.9, "gold", faces="nsewu")
    m.pop_group()
    ly = ty + 1.8
    m.push_group(f"slot_{sid}", origin=(x, ly, z))
    add_preview_tool(m, "token", sid, (x, ly, z), "flame", "gold")
    m.pop_group()
    return (x, ly, z)


def stone_lantern(m, anim, idx, x, y0, z, s):
    G.box(m, f"sl_base_{idx}", x - 6 * s, y0, z - 6 * s, x + 6 * s, y0 + 3 * s, z + 6 * s, "lstone", faces="nsewu")
    G.lathe(m, f"sl_post_{idx}", (x, y0 + 3 * s, z), 8, [(0, 2.6 * s), (10 * s, 2.3 * s)], ["lstone"])
    G.box(m, f"sl_platform_{idx}", x - 5 * s, y0 + 13 * s, z - 5 * s, x + 5 * s, y0 + 15 * s, z + 5 * s, "lstone", faces="nsewud")
    for k, (sx, sz) in enumerate(((1, 1), (-1, 1), (-1, -1), (1, -1))):
        cx, cz = x + sx * 2.9 * s, z + sz * 2.9 * s
        G.box(m, f"sl_firepost_{idx}_{k}", cx - 0.9 * s, y0 + 15 * s, cz - 0.9 * s, cx + 0.9 * s, y0 + 21 * s, cz + 0.9 * s,
              "lstone", faces="nsew")
    G.box(m, f"sl_plate_{idx}", x - 4.5 * s, y0 + 21 * s, z - 4.5 * s, x + 4.5 * s, y0 + 22 * s, z + 4.5 * s, "lstone", faces="nsewud")
    G.lathe(m, f"sl_roof_{idx}", (x, y0 + 22 * s, z), 4, [(0, 7.2 * s), (2 * s, 6.2 * s), (5 * s, 2.2 * s)], ["lstone"],
            cap_top="lstone", cap_bottom="lstone")
    for k, (sx, sz) in enumerate(((1, 1), (-1, 1), (-1, -1), (1, -1))):
        cx, cz = x + sx * 6.5 * s, z + sz * 6.5 * s
        G.box(m, f"sl_curl_{idx}_{k}", cx - 0.9 * s, y0 + 22 * s, cz - 0.9 * s, cx + 0.9 * s, y0 + 23.6 * s, cz + 0.9 * s,
              "lstone", faces="nsewud")
    G.lathe(m, f"sl_jewel_{idx}", (x, y0 + 27 * s, z), 6, [(0, 1.2 * s), (1.6 * s, 2.1 * s), (3.6 * s, 1.0 * s)], ["gold"],
            cap_top="gold")
    m.push_group(f"flame_{idx}", origin=(x, y0 + 18 * s, z))
    G.box(m, f"sl_flame_{idx}", x - 2.0 * s, y0 + 15.2 * s, z - 2.0 * s, x + 2.0 * s, y0 + 20.8 * s, z + 2.0 * s, "flame", mode="full")
    m.pop_group()
    anim.add(f"flame_{idx}", flicker_track(f"flame_{idx}", seed=idx * 17 + 3))


def hanging_lantern(m, anim, idx, x, y, z, s, phase):
    m.push_group(f"lantern_{idx}", origin=(x, y, z))
    G.box(m, f"hl_cord_{idx}", x - 0.3 * s, y - 4 * s, z - 0.3 * s, x + 0.3 * s, y, z + 0.3 * s, "black", faces="nsew")
    G.lathe(m, f"hl_top_{idx}", (x, y - 5.5 * s, z), 8, [(0, 2.6 * s), (1.5 * s, 1.4 * s)], ["black"], cap_top="black")
    G.lathe(m, f"hl_body_{idx}", (x, y - 14.5 * s, z), 8,
            [(0, 2.4 * s), (3 * s, 4.0 * s), (6 * s, 4.0 * s), (9 * s, 2.4 * s)], ["paper"])
    G.lathe(m, f"hl_bottom_{idx}", (x, y - 16 * s, z), 8, [(0, 1.4 * s), (1.5 * s, 2.6 * s)], ["black"], cap_bottom="black")
    G.box(m, f"hl_tassel_{idx}", x - 0.5 * s, y - 19.5 * s, z - 0.5 * s, x + 0.5 * s, y - 16 * s, z + 0.5 * s, "red", faces="nsewud")
    m.pop_group()
    anim.add(f"lantern_{idx}", sway_track(f"lantern_{idx}", 3.0, 5.0, 3.0, phase))


def shide(m, anim, idx, x, y, z, s, phase):
    m.push_group(f"shide_{idx}", origin=(x, y, z))
    G.box(m, f"shide_cord_{idx}", x - 0.25, y - 1.5 * s, z - 0.15, x + 0.25, y, z + 0.15, "black", faces="nsew")
    for k, (dx, ya, yb) in enumerate(((0.0, -5.0, -1.5), (1.2, -8.0, -5.0), (0.0, -11.0, -8.0))):
        G.box(m, f"shide_p{k}_{idx}", x + (dx - 1.5) * s, y + ya * s, z - 0.2, x + (dx + 1.5) * s, y + yb * s, z + 0.2,
              "white", mode="full")
    m.pop_group()
    anim.add(f"shide_{idx}", sway_track(f"shide_{idx}", 2.0, 7.0, 5.0, phase))


def banner(m, anim, idx, x, y0, z, H, W, Hb, side, lantern_s=None, phase=0.0):
    """Oni-mask banner on a pole; ``side`` = +1/-1 puts the cloth on the outer side."""
    G.box(m, f"banner_base_{idx}", x - 2.5, y0, z - 2.5, x + 2.5, y0 + 2.5, z + 2.5, "stone", faces="nsewu")
    G.lathe(m, f"banner_pole_{idx}", (x, y0 + 2.5, z), 6, [(0, 1.6), (H - 2.5, 1.3)], ["wood_v"])
    G.lathe(m, f"banner_finial_{idx}", (x, y0 + H, z), 6, [(0, 1.9), (1.6, 2.7), (3.6, 1.1)], ["gold"], cap_top="gold")
    inner = 12.0 if lantern_s else 4.0
    xa, xb = sorted((x - side * inner, x + side * (2 + W + 3)))
    yb = y0 + H - 3.6
    G.box(m, f"banner_bar_{idx}", xa, yb, z - 0.8, xb, yb + 1.6, z + 0.8, "wood_h")
    bx0, bx1 = sorted((x + side * 2, x + side * (2 + W)))
    m.push_group(f"banner_{idx}", origin=((bx0 + bx1) / 2, yb, z))
    G.box(m, f"banner_cloth_{idx}", bx0, yb - Hb, z - 0.3, bx1, yb, z + 0.3, "black", mode="full",
          overrides={"s": ("banner", "full"), "n": ("banner", "full")})
    m.pop_group()
    anim.add(f"banner_{idx}", sway_track(f"banner_{idx}", IDLE, 4.5, 1.2, phase))
    if lantern_s:
        hanging_lantern(m, anim, f"p{idx}", x - side * (inner - 2.0), yb, z, lantern_s, phase + 0.3)


def torii(m, tag, z, y0, px, r, ph, ny, nh, ws, ds, hs, wk, dk, hk, rise):
    """Two-pillar gate: black base sleeves, crimson pillars/nuki/shimaki, black swept kasagi."""
    for sx, sn in ((-1, "l"), (1, "r")):
        x = sx * px
        G.lathe(m, f"{tag}_nemaki_{sn}", (x, y0, z), 8, [(0, r + 1.6), (7, r + 1.6)], ["black"], cap_top="black")
        G.lathe(m, f"{tag}_band_{sn}", (x, y0 + 7, z), 8, [(0, r + 1.9), (1.5, r + 1.9)], ["gold"], cap_top="gold")
        G.lathe(m, f"{tag}_pillar_{sn}", (x, y0, z), 8, [(0, r), (ph * 0.55, r * 0.95), (ph, r * 0.9)], ["red"])
        for s2, wn in ((-1, "a"), (1, "b")):
            wx = x + s2 * (r + 1.4)
            G.box(m, f"{tag}_wedge_{sn}{wn}", wx - 1, y0 + ny - 0.8, z - 2.2, wx + 1, y0 + ny + nh + 0.8, z + 2.2, "gold", faces="nsewud")
    G.box(m, f"{tag}_nuki", -px - 7, y0 + ny, z - 1.6, px + 7, y0 + ny + nh, z + 1.6, "red")
    G.box(m, f"{tag}_gakuzuka", -2, y0 + ny + nh, z - 1.5, 2, y0 + ph, z + 1.5, "red", faces="nsew")
    G.beam(m, f"{tag}_shimaki", [(-ws / 2, y0 + ph, y0 + ph + hs), (ws / 2, y0 + ph, y0 + ph + hs)], z - ds / 2, z + ds / 2, "red")
    st = []
    for t in (-1, -0.9, -0.75, -0.55, -0.3, 0, 0.3, 0.55, 0.75, 0.9, 1):
        off = rise * abs(t) ** 2.6
        st.append((t * wk / 2, y0 + ph + hs + off, y0 + ph + hs + hk + off))
    G.beam(m, f"{tag}_kasagi", st, z - dk / 2, z + dk / 2, "black")


def plaque(m, tag, z, y_lo, y_hi, w):
    G.box(m, f"{tag}_plaque_frame", -w / 2 - 0.8, y_lo, z, w / 2 + 0.8, y_hi, z + 0.9, "gold", faces="nsewud")
    G.box(m, f"{tag}_plaque_board", -w / 2, y_lo + 0.8, z + 0.9, w / 2, y_hi - 0.8, z + 1.7, "black", faces="nsewu")


def oni_mask(m, name, cx, cy, cz, s):
    """Sculpted oni mask facing +Z; back plane at cz, about 23 x 27 units at s=1."""
    def P(x, y, z):
        return (cx + x * s, cy + y * s, cz + z * s)

    G.lathe(m, f"{name}_face", P(0, 0, 0), 8, [(0, 10.5 * s), (1.2 * s, 11.5 * s), (4 * s, 10.5 * s), (6.5 * s, 6 * s)],
            ["gold", "red", "red"], cap_top="red", cap_bottom="black", scale_xz=(1.0, 1.18), rotation=(90, 0, 0))
    for sx, sn in ((-1, "l"), (1, "r")):
        c = P(sx * 4.6, 5.0, 6.3)
        G.box(m, f"{name}_brow_{sn}", c[0] - 3.5 * s, c[1] - 1.1 * s, c[2] - 1.1 * s, c[0] + 3.5 * s, c[1] + 1.1 * s, c[2] + 1.1 * s,
              "black", rotation=(0, 0, sx * 16), origin=c)
        c = P(sx * 4.3, 2.4, 6.5)
        G.box(m, f"{name}_eye_{sn}", c[0] - 2.1 * s, c[1] - 0.9 * s, c[2] - 0.6 * s, c[0] + 2.1 * s, c[1] + 0.9 * s, c[2] + 0.6 * s,
              "flame", mode="full", rotation=(0, 0, sx * 14), origin=c)
        c = P(sx * 3.6, -5.9, 6.6)
        G.box(m, f"{name}_fang_u_{sn}", c[0] - 0.75 * s, c[1] - 1.1 * s, c[2] - 0.6 * s, c[0] + 0.75 * s, c[1] + 1.1 * s, c[2] + 0.6 * s,
              "white", mode="full")
        c = P(sx * 1.7, -7.0, 6.6)
        G.box(m, f"{name}_fang_l_{sn}", c[0] - 0.75 * s, c[1] - 1.0 * s, c[2] - 0.6 * s, c[0] + 0.75 * s, c[1] + 1.0 * s, c[2] + 0.6 * s,
              "white", mode="full")
        G.lathe(m, f"{name}_horn_{sn}", P(sx * 6.4, 10.5, 3.0), 6, [(0, 2.0 * s), (4 * s, 1.5 * s), (9 * s, 0.4 * s)], ["gold"],
                cap_top="gold", rotation=(0, 0, -sx * 22))
    c = P(0, -0.6, 6.9)
    G.box(m, f"{name}_nose", c[0] - 1.3 * s, c[1] - 2.6 * s, c[2] - 1.2 * s, c[0] + 1.3 * s, c[1] + 2.6 * s, c[2] + 1.2 * s, "black")
    c = P(0, -6.4, 6.2)
    G.box(m, f"{name}_mouth", c[0] - 5.5 * s, c[1] - 1.4 * s, c[2] - 0.7 * s, c[0] + 5.5 * s, c[1] + 1.4 * s, c[2] + 0.7 * s, "black")
    c = P(0, 8.2, 6.6)
    G.box(m, f"{name}_mark", c[0] - 1.0 * s, c[1] - 1.0 * s, c[2] - 0.5 * s, c[0] + 1.0 * s, c[1] + 1.0 * s, c[2] + 0.5 * s, "gold", mode="full")


# ------------------------------------------------------------------ tiers
def _diag_bars(d_inner, start=14.5):
    e = d_inner / 2
    return [(sx * start, sz * start, sx * e, sz * e) for sx in (-1, 1) for sz in (-1, 1)]


def build_t1(uv):
    """T1 夜行鸟居: 7-block chamfered dais, one torii on its front edge, 4 pedestals."""
    m = ModelBuilder("hyakki_yagyo_t1", NS, uv)
    anim = Anim()
    top = 8
    dais(m, "dais", 56, 24, 0, top, "stone")
    tier_inlay(m, "inlay", 56, 24, top, core_ring=True, inset=5.0,
               bars=[(sx * 14.5, sz * 14.5, sx * 25.5, sz * 25.5) for sx in (-1, 1) for sz in (-1, 1)])
    core_collar(m, top, 3)
    slots = [pedestal(m, i, x, top, z) for i, (x, z) in enumerate(((32, 32), (-32, 32), (-32, -32), (32, -32)))]
    stone_lantern(m, anim, 0, -43.5, top, 0, 0.85)
    stone_lantern(m, anim, 1, 43.5, top, 0, 0.85)
    torii(m, "torii", 48, top, 20, 3, 52, 38, 4, 54, 7, 5, 62, 9, 6, 6)
    plaque(m, "torii", 48 + 1.5, top + 42 + 1, top + 52 - 1, 7)
    hanging_lantern(m, anim, 0, -12, top + 38, 48, 0.9, 0.0)
    hanging_lantern(m, anim, 1, 12, top + 38, 48, 0.9, 0.35)
    banner(m, anim, 0, -40, 0, -62, 58, 14, 42, -1, phase=0.1)
    banner(m, anim, 1, 40, 0, -62, 58, 14, 42, 1, phase=0.55)
    return m, slots, anim


def build_t2(uv):
    """T2 百鬼山道: two-tier dais, approach path, crested torii, 8 pedestals, 5 stone lanterns."""
    m = ModelBuilder("hyakki_yagyo_t2", NS, uv)
    anim = Anim()
    dais(m, "dais_lower", 72, 24, 0, 5, "stone")
    dais(m, "dais_upper", 40, 16, 5, 10, "stone_hi")
    tier_inlay(m, "inlay_upper", 40, 16, 10, core_ring=True, inset=4.0, bars=_diag_bars(64 - 4 * math.sqrt(2)))
    bars = []
    for sx in (-1, 1):
        for sz in (-1, 1):
            bars.append((sx * 32, sz * 31, sx * 32, sz * 57.5))
            bars.append((sx * 31, sz * 32, sx * 57.5, sz * 32))
    tier_inlay(m, "inlay_lower", 72, 24, 5, inset=5.0, bars=bars)
    core_collar(m, 10, 3)
    step(m, "step_lower", 40, 0, 72)
    step(m, "step_upper", 32, 5, 40)
    path(m, "path", 20, 72, 104)
    order = ((32, 64), (-32, 64), (-64, 32), (-64, -32), (-32, -64), (32, -64), (64, -32), (64, 32))
    slots = [pedestal(m, i, x, 5, z) for i, (x, z) in enumerate(order)]
    for i, (x, y0, z, s) in enumerate(((-30, 0, 80, 1.0), (30, 0, 80, 1.0), (-60, 5, 0, 1.0), (60, 5, 0, 1.0), (0, 5, -60, 1.0))):
        stone_lantern(m, anim, i, x, y0, z, s)
    torii(m, "torii", 96, 0, 28, 4, 74, 56, 5, 76, 9, 6, 88, 11, 7, 8)
    oni_mask(m, "torii_crest", 0, 68.5, 96 + 5, 0.62)
    hanging_lantern(m, anim, 0, -17, 56, 96, 1.1, 0.0)
    hanging_lantern(m, anim, 1, 17, 56, 96, 1.1, 0.4)
    shide(m, anim, 0, -8, 56, 97.6, 1.0, 0.15)
    shide(m, anim, 1, 8, 56, 97.6, 1.0, 0.6)
    for i, (x, z) in enumerate(((-64, 64), (64, 64), (-64, -64), (64, -64))):
        banner(m, anim, i, x, 0, z, 76, 16, 48, 1 if x > 0 else -1, lantern_s=1.0, phase=0.13 * i)
    return m, slots, anim


def build_t3(uv):
    """T3 百鬼夜行·大祭: three-tier dais, torii tunnel, oni-mask monument, 8 pedestals."""
    m = ModelBuilder("hyakki_yagyo_t3", NS, uv)
    anim = Anim()
    dais(m, "dais_lower", 88, 24, 0, 5, "stone")
    dais(m, "dais_mid", 56, 24, 5, 10, "stone_hi")
    dais(m, "dais_inner", 40, 16, 10, 15, "path")
    tier_inlay(m, "inlay_inner", 40, 16, 15, core_ring=True, inset=4.0, bars=_diag_bars(64 - 4 * math.sqrt(2)))
    mid_bars = _diag_bars(88 - 4 * math.sqrt(2), 33.5)
    mid_bars += [(0, 44, 0, 52), (0, -40, 0, -52), (40, 0, 52, 0), (-40, 0, -52, 0)]
    tier_inlay(m, "inlay_mid", 56, 24, 10, inset=4.0, bars=mid_bars)
    low_bars = []
    for sx in (-1, 1):
        for sz in (-1, 1):
            low_bars.append((sx * 48, sz * 39, sx * 48, sz * 73.5))
            low_bars.append((sx * 39, sz * 48, sx * 73.5, sz * 48))
    tier_inlay(m, "inlay_lower", 88, 24, 5, inset=5.0, bars=low_bars)
    core_collar(m, 15, 2)
    step(m, "step_lower", 44, 0, 88)
    step(m, "step_mid", 36, 5, 56)
    step(m, "step_inner", 28, 10, 40)
    path(m, "path", 22, 88, 132)
    order = ((48, 80), (-48, 80), (-80, 48), (-80, -48), (-48, -80), (48, -80), (80, -48), (80, 48))
    slots = [pedestal(m, i, x, 5, z, tall=True) for i, (x, z) in enumerate(order)]
    lanterns = [(-48, 0, 96, 1.0), (48, 0, 96, 1.0), (-48, 0, 116, 1.0), (48, 0, 116, 1.0),
                (-62, 5, 62, 1.15), (62, 5, 62, 1.15), (-62, 5, -62, 1.15), (62, 5, -62, 1.15),
                (-75, 5, 0, 1.15), (75, 5, 0, 1.15)]
    for i, (x, y0, z, s) in enumerate(lanterns):
        stone_lantern(m, anim, i, x, y0, z, s)
    torii(m, "torii_a", 106, 0, 32, 4.5, 86, 66, 6, 88, 10, 7, 102, 12, 8, 10)
    oni_mask(m, "torii_a_crest", 0, 75, 106 + 5, 0.85)
    torii(m, "torii_b", 126, 0, 32, 4.5, 86, 66, 6, 88, 10, 7, 102, 12, 8, 10)
    plaque(m, "torii_b", 126 + 1.5, 72 + 1, 86 - 1, 9)
    for k, (z, zf) in enumerate(((106, 107.6), (126, 127.6))):
        hanging_lantern(m, anim, 2 * k, -20, 66, z, 1.3, 0.2 * k)
        hanging_lantern(m, anim, 2 * k + 1, 20, 66, z, 1.3, 0.2 * k + 0.45)
        shide(m, anim, 2 * k, -9, 66, zf, 1.1, 0.3 * k)
        shide(m, anim, 2 * k + 1, 9, 66, zf, 1.1, 0.3 * k + 0.5)
    for i, (x, z) in enumerate(((-80, 80), (80, 80), (-80, -80), (80, -80))):
        banner(m, anim, i, x, 0, z, 96, 20, 60, 1 if x > 0 else -1, lantern_s=1.2, phase=0.17 * i)
    G.box(m, "mask_plinth_a", -28, 0, -108, 28, 6, -92, "stone", faces="nsewu")
    G.box(m, "mask_plinth_b", -24, 6, -106, 24, 10, -94, "stone_hi", faces="nsewu")
    oni_mask(m, "oni_monument", 0, 37, -96, 2.0)
    return m, slots, anim


TIERS = (
    ("t1", "T1 Night Torii", build_t1, 32.0, ("FR", "FL", "BL", "BR")),
    ("t2", "T2 Hyakki Mountain Path", build_t2, 48.0, ("FR", "FL", "L-F", "L-B", "BL", "BR", "R-B", "R-F")),
    ("t3", "T3 Night Parade Grand Rite", build_t3, 64.0, ("FR", "FL", "L-F", "L-B", "BL", "BR", "R-B", "R-F")),
)


# ------------------------------------------------------------------ checks
def _group_points(doc):
    elems = {e["uuid"]: e for e in doc["elements"]}
    out: dict[str, list[np.ndarray]] = {}

    def walk(nodes, parents, gname):
        for n in nodes:
            if isinstance(n, dict):
                walk(n.get("children", []), parents + [n], n["name"])
            elif n in elems:
                e = elems[n]
                if e["name"].startswith("preview_item_"):
                    continue
                fset = mesh_world_faces(e, parents) if e["type"] == "mesh" else cube_world_faces(e, parents)
                for pts, _ in fset:
                    out.setdefault(gname, []).append(pts)

    walk(doc["outliner"], [], "")
    return out


def run_checks(doc, key, n_slots, clear_r):
    res: dict = {"winding": {"meshes": 0, "faces": 0, "reversed": 0, "repaired_caps": 0, "open_components": 0, "errors": []},
                 "issues": []}
    seen: set[str] = set()
    for g in doc["outliner"]:
        if isinstance(g, dict):
            if g["name"] in seen:
                res["issues"].append(f"duplicate group name {g['name']}")
            seen.add(g["name"])
    for e in doc["elements"]:
        if e["type"] != "mesh":
            continue
        w = res["winding"]
        w["meshes"] += 1
        try:
            _, rep = outward_mesh(e)
            w["faces"] += rep.input_faces
            w["reversed"] += rep.reversed_faces
            w["repaired_caps"] += rep.repaired_caps
            w["open_components"] += rep.open_components
            if rep.reversed_faces:
                res["issues"].append(f"winding: {e['name']} has {rep.reversed_faces} reversed faces")
        except ValueError as ex:
            w["errors"].append(f"{e['name']}: {ex}")
            res["issues"].append(f"winding: {e['name']} not orientable ({ex})")

    faces = extract_scene_faces(doc, hide_preview=True)
    bad_core = bad_pillar = bad_spawn = 0
    grid = np.array([(i / 5, j / 5) for i in range(6) for j in range(6 - i)])
    for pts, _ in faces:
        for tri in ([0, 1, 2], [0, 2, 3]) if len(pts) == 4 else ([0, 1, 2],):
            a, b, c = pts[tri[0]], pts[tri[1]], pts[tri[2]]
            for s, t in grid:
                p = a + s * (b - a) + t * (c - a)
                if abs(p[0]) < 7.99 and abs(p[2]) < 7.99 and 0.01 < p[1] < 15.99:
                    bad_core += 1
                if p[1] > 16.01 and math.hypot(p[0], p[2]) < 7.99:
                    bad_pillar += 1
                if p[1] > 20.01 and math.hypot(p[0], p[2]) < clear_r:
                    bad_spawn += 1
    res["core_cell_samples"] = bad_core
    res["pillar_column_samples"] = bad_pillar
    res["spawn_cylinder_samples"] = bad_spawn
    res["spawn_cylinder_radius"] = clear_r
    if bad_core or bad_pillar or bad_spawn:
        res["issues"].append(f"clearance: core={bad_core} pillar={bad_pillar} spawn={bad_spawn}")

    gp = _group_points(doc)
    peds = {}
    for sid in range(n_slots):
        pts = np.vstack(gp.get(f"pedestal_body_{sid}", [np.zeros((1, 3))]))
        lo, hi = pts.min(axis=0), pts.max(axis=0)
        peds[sid] = [round(float(v), 3) for v in (*lo, *hi)]
        cx, cz = (lo[0] + hi[0]) / 2, (lo[2] + hi[2]) / 2
        if not (lo[0] >= cx - 8 and hi[0] <= cx + 8 and lo[2] >= cz - 8 and hi[2] <= cz + 8):
            res["issues"].append(f"pedestal {sid}: body leaves its block cell")
        if abs(cx - round(cx / 16) * 16) > 1e-6 or abs(cz - round(cz / 16) * 16) > 1e-6:
            res["issues"].append(f"pedestal {sid}: not centred on a block cell")
    res["pedestal_selection_bounds"] = peds

    seams = 0
    for clip in doc["animations"]:
        for a in clip["animators"].values():
            for channel in ("position", "rotation", "scale"):
                ks = sorted((k for k in a["keyframes"] if k["channel"] == channel), key=lambda k: k["time"])
                if not ks:
                    continue
                if abs(ks[0]["time"]) > 1e-6 or abs(ks[-1]["time"] - clip["length"]) > 1e-6:
                    seams += 1
                if ks[0]["data_points"] != ks[-1]["data_points"]:
                    seams += 1
    res["loop_seam_mismatches"] = seams
    if seams:
        res["issues"].append(f"idle: {seams} tracks do not close the loop")
    return res


# ------------------------------------------------------------------ output
def build_clip(slots, anim):
    tracks = {
        f"slot_{i}": [kf(NS, "position", t, 0, 0, 0, f"slot_{i}/p{j}") for j, t in enumerate((0.0, IDLE))]
        for i in range(len(slots))
    }
    tracks.update(anim.tracks)
    return [{"name": "idle", "length": IDLE, "tracks": tracks}]


def main():
    out = HERE
    atlas_img, uv = build_atlas()
    atlas_img.save(out / ATLAS_NAME)
    buf = io.BytesIO()
    atlas_img.save(buf, format="PNG")
    b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    atlas_np = np.array(atlas_img)

    all_stats: dict[str, dict] = {}
    report: dict = {"namespace": NS, "units_per_block": 16, "front": "+Z", "origin": "core block bottom centre",
                    "idle_seconds": IDLE, "atlas": ATLAS_NAME, "tiers": {}}
    docs = []
    for idx, (key, title, fn, clear_r, labels) in enumerate(TIERS):
        m, slots, anim = fn(uv)
        doc = make_bbmodel_doc(m, ATLAS_NAME, b64, build_clip(slots, anim))
        (out / f"hyakki_yagyo_{key}.bbmodel").write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        stats = compute_stats(doc, slots)
        render_5in1_sheet(doc, atlas_np, stats, f"hyakki_yagyo_{key} | {title}", out / f"hyakki_yagyo_{key}_preview.png")
        checks = run_checks(doc, key, len(slots), clear_r)
        all_stats[f"tier_{idx}"] = stats
        docs.append(doc)
        report["tiers"][key] = {"title": title, "model": m.model_name, "stats": stats, "checks": checks,
                                "animated_groups": sorted(anim.tracks)}
        w = checks["winding"]
        print(f"{key}: {stats['total_quads']} quads, size {stats['static_size_blocks']} blocks, slots {len(slots)}, "
              f"meshes {w['meshes']} faces {w['faces']} reversed {w['reversed']} open {w['open_components']} "
              f"errors {len(w['errors'])}; issues {checks['issues'] or 'none'}")

    render_slot_map("Hyakki Yagyo | pedestal numbering (authored slot_<id>, top view, +Z front)",
                    [t[1] for t in TIERS], [list(t[4]) for t in TIERS], all_stats, out / "hyakki_yagyo_slot_map.png")

    offsets = (-174.0, 0.0, 220.0)
    faces = []
    for doc, ox in zip(docs, offsets):
        faces += extract_scene_faces(doc, hide_preview=True, offset=(ox, 0.0, 0.0))
    lo = np.vstack([f[0] for f in faces]).min(axis=0)
    hi = np.vstack([f[0] for f in faces]).max(axis=0)
    vw, vh = 1500, 620
    span = max((hi[0] - lo[0]) / (vw / vh), hi[1] - lo[1]) * 1.06
    view = render_view(faces, atlas_np, vw, vh, (lo + hi) / 2, float(span), 0, 12,
                       "Hyakki Yagyo | T1 / T2 / T3 at the same scale (front +Z)", bg_rgb=(22, 26, 34))
    view.save(out / "hyakki_yagyo_lineup.png")

    (out / "stats.json").write_text(json.dumps(report, ensure_ascii=False, indent=1), encoding="utf-8")
    print("atlas:", out / ATLAS_NAME)


if __name__ == "__main__":
    main()
