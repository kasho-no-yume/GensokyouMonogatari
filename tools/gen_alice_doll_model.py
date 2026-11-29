"""Generate the modular 3.5-head-tall Alice Doll Blockbench model, 7-color textures,
GeckoLib geo/animation exports, and a multi-variant 3D preview sheet.

Usage:
    python tools/gen_alice_doll_model.py
    python tools/gen_alice_doll_model.py --preview
"""

from __future__ import annotations

import argparse
import base64
import io
import json
import math
import uuid
from dataclasses import dataclass
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

from export_reimu_npc import ASSETS, ROOT, animations, geometry

TEX_W = 64
TEX_H = 64

BBMODEL_PATH = ROOT / "bbmodel" / "alice_doll.bbmodel"
GEO_PATH = ASSETS / "geo" / "entity" / "alice_doll.geo.json"
ANIM_PATH = ASSETS / "animations" / "entity" / "alice_doll.animation.json"
TEX_DIR = ASSETS / "textures" / "entity" / "doll"
PREVIEW_PATH = ROOT / "design" / "doll-orchestration" / "doll_model_preview.png"


# ---------------------------------------------------------------------------
# 7-color harmonious doll palettes ("简略洋娃娃风")
# ---------------------------------------------------------------------------
@dataclass(frozen=True)
class DollPalette:
    key: str
    label: str
    dress_main: tuple[int, int, int]
    dress_light: tuple[int, int, int]
    dress_dark: tuple[int, int, int]
    ribbon_main: tuple[int, int, int]
    ribbon_dark: tuple[int, int, int]
    hair_main: tuple[int, int, int]
    hair_light: tuple[int, int, int]
    hair_dark: tuple[int, int, int]
    eye_main: tuple[int, int, int]
    eye_dark: tuple[int, int, int]
    shoe_main: tuple[int, int, int]


PALETTES: list[DollPalette] = [
    DollPalette(
        key="red",
        label="绯红",
        dress_main=(188, 56, 68),
        dress_light=(216, 86, 96),
        dress_dark=(138, 34, 46),
        ribbon_main=(214, 58, 72),
        ribbon_dark=(148, 30, 44),
        hair_main=(236, 206, 128),
        hair_light=(248, 228, 166),
        hair_dark=(196, 158, 86),
        eye_main=(62, 134, 206),
        eye_dark=(34, 74, 136),
        shoe_main=(88, 36, 42),
    ),
    DollPalette(
        key="blue",
        label="苍蓝",
        dress_main=(74, 118, 192),
        dress_light=(108, 150, 218),
        dress_dark=(48, 80, 142),
        ribbon_main=(206, 74, 92),
        ribbon_dark=(148, 42, 60),
        hair_main=(240, 218, 152),
        hair_light=(252, 236, 188),
        hair_dark=(198, 170, 104),
        eye_main=(190, 74, 98),
        eye_dark=(124, 40, 62),
        shoe_main=(44, 54, 88),
    ),
    DollPalette(
        key="gold",
        label="鎏金",
        dress_main=(214, 162, 68),
        dress_light=(236, 192, 102),
        dress_dark=(164, 114, 38),
        ribbon_main=(182, 92, 54),
        ribbon_dark=(128, 58, 30),
        hair_main=(156, 110, 74),
        hair_light=(188, 142, 102),
        hair_dark=(112, 74, 46),
        eye_main=(64, 156, 116),
        eye_dark=(36, 98, 72),
        shoe_main=(96, 62, 36),
    ),
    DollPalette(
        key="green",
        label="翠绿",
        dress_main=(84, 156, 112),
        dress_light=(118, 186, 142),
        dress_dark=(52, 108, 76),
        ribbon_main=(218, 174, 82),
        ribbon_dark=(164, 122, 46),
        hair_main=(212, 192, 142),
        hair_light=(234, 218, 176),
        hair_dark=(168, 146, 98),
        eye_main=(196, 134, 54),
        eye_dark=(132, 82, 28),
        shoe_main=(56, 76, 56),
    ),
    DollPalette(
        key="violet",
        label="紫罗兰",
        dress_main=(134, 96, 182),
        dress_light=(166, 132, 210),
        dress_dark=(92, 62, 134),
        ribbon_main=(192, 104, 158),
        ribbon_dark=(138, 62, 110),
        hair_main=(224, 224, 236),
        hair_light=(244, 244, 252),
        hair_dark=(176, 176, 198),
        eye_main=(146, 86, 198),
        eye_dark=(88, 46, 134),
        shoe_main=(68, 48, 86),
    ),
    DollPalette(
        key="pink",
        label="樱粉",
        dress_main=(222, 136, 160),
        dress_light=(242, 170, 190),
        dress_dark=(174, 92, 118),
        ribbon_main=(196, 78, 112),
        ribbon_dark=(142, 46, 76),
        hair_main=(182, 134, 102),
        hair_light=(212, 168, 136),
        hair_dark=(138, 94, 68),
        eye_main=(188, 84, 128),
        eye_dark=(126, 46, 82),
        shoe_main=(106, 56, 72),
    ),
    DollPalette(
        key="silver",
        label="银白",
        dress_main=(168, 180, 198),
        dress_light=(204, 214, 228),
        dress_dark=(118, 132, 154),
        ribbon_main=(84, 114, 164),
        ribbon_dark=(52, 74, 116),
        hair_main=(62, 68, 88),
        hair_light=(94, 102, 126),
        hair_dark=(38, 42, 58),
        eye_main=(88, 162, 216),
        eye_dark=(48, 102, 152),
        shoe_main=(54, 58, 72),
    ),
]


def stable_uuid(tag: str) -> str:
    return str(uuid.uuid5(uuid.NAMESPACE_DNS, f"gensokyou.alice_doll.{tag}"))


def blend(c1: tuple[int, int, int], c2: tuple[int, int, int], t: float) -> tuple[int, int, int]:
    return tuple(int(round(a * (1 - t) + b * t)) for a, b in zip(c1, c2))


def generate_texture(p: DollPalette) -> Image.Image:
    """Paint a clean 64x64 simplified porcelain-doll texture."""
    img = Image.new("RGBA", (TEX_W, TEX_H), (0, 0, 0, 0))
    px = img.load()

    skin = (252, 232, 216)
    skin_shade = (238, 206, 188)
    blush = (244, 182, 182)
    white = (248, 246, 240)
    cream = (236, 230, 218)
    cream_dark = (208, 198, 184)
    gold = (228, 192, 92)
    gold_light = (248, 224, 140)
    gold_dark = (172, 132, 48)
    eye_white = (252, 252, 255)

    def fill(x0: int, y0: int, x1: int, y1: int, color: tuple[int, int, int, int] | tuple[int, int, int]):
        rgba = color if len(color) == 4 else (*color, 255)
        for y in range(y0, y1):
            for x in range(x0, x1):
                px[x, y] = rgba

    # ------------------------------------------------------------------
    # Region 1 (0,0)-(12,12): Face (12x12 high-readability simplified doll face)
    # ------------------------------------------------------------------
    fill(0, 0, 12, 12, skin)
    # Subtle forehead/chin shading
    fill(0, 0, 12, 2, skin_shade)
    fill(0, 11, 12, 12, skin_shade)
    # Hair bangs hint on very top row
    fill(0, 0, 12, 1, p.hair_dark)
    # Left & right doll eyes (3x3 crisp anime-doll eyes)
    for ex in (2, 7):
        # Upper lash
        fill(ex, 4, ex + 3, 5, p.hair_dark)
        # Iris
        fill(ex, 5, ex + 3, 8, p.eye_main)
        fill(ex + 1, 5, ex + 2, 7, p.eye_dark)
        # Specular highlight
        px[ex, 5] = (*eye_white, 255)
        px[ex + 2, 7] = (*blend(p.eye_main, eye_white, 0.55), 255)
        # Sclera corner
        px[ex if ex == 2 else ex + 2, 7] = (*eye_white, 255)
    # Soft blush
    fill(1, 8, 3, 9, blush)
    fill(9, 8, 11, 9, blush)
    # Tiny gentle smile
    fill(5, 9, 7, 10, (216, 146, 142))

    # ------------------------------------------------------------------
    # Region 2 (12,0)-(24,12): Skin (neck / hands / head sides under hair)
    # ------------------------------------------------------------------
    fill(12, 0, 24, 12, skin)
    fill(12, 0, 24, 2, skin_shade)
    fill(12, 10, 24, 12, skin_shade)

    # ------------------------------------------------------------------
    # Region 3 (24,0)-(44,16): Hair main (with gentle vertical strands & sheen)
    # ------------------------------------------------------------------
    fill(24, 0, 44, 16, p.hair_main)
    for x in range(24, 44):
        if x % 3 == 0:
            fill(x, 0, x + 1, 16, blend(p.hair_main, p.hair_dark, 0.35))
        elif x % 4 == 1:
            fill(x, 2, x + 1, 13, blend(p.hair_main, p.hair_light, 0.45))
    # Horizontal highlight band (halo sheen)
    fill(24, 4, 44, 6, p.hair_light)
    fill(24, 14, 44, 16, p.hair_dark)

    # ------------------------------------------------------------------
    # Region 4 (44,0)-(64,16): Hair tips / bangs (tapered darker tips)
    # ------------------------------------------------------------------
    fill(44, 0, 64, 16, p.hair_main)
    for x in range(44, 64):
        if x % 2 == 0:
            fill(x, 0, x + 1, 16, blend(p.hair_main, p.hair_light, 0.25))
    fill(44, 12, 64, 16, p.hair_dark)
    fill(44, 4, 64, 6, p.hair_light)

    # ------------------------------------------------------------------
    # Region 5 (0,16)-(16,32): Bodice front (dress + white chest inset + gold buttons)
    # ------------------------------------------------------------------
    fill(0, 16, 16, 32, p.dress_main)
    fill(0, 16, 2, 32, p.dress_dark)
    fill(14, 16, 16, 32, p.dress_dark)
    fill(0, 29, 16, 32, p.dress_dark)
    # Cream placket in center
    fill(5, 17, 11, 29, white)
    fill(5, 17, 6, 29, cream_dark)
    fill(10, 17, 11, 29, cream_dark)
    # Tiny gold buttons
    for by in (19, 23, 27):
        fill(7, by, 9, by + 1, gold)
    # Waist sash
    fill(0, 29, 16, 31, p.ribbon_main)

    # ------------------------------------------------------------------
    # Region 6 (16,16)-(32,32): Dress main fabric (skirt & back & sleeves)
    # ------------------------------------------------------------------
    fill(16, 16, 32, 32, p.dress_main)
    for x in range(16, 32, 4):
        fill(x, 16, x + 1, 32, p.dress_dark)
        fill(x + 2, 16, x + 3, 30, p.dress_light)
    # Delicate gold trim near skirt hem
    fill(16, 28, 32, 29, gold)
    fill(16, 29, 32, 32, p.dress_dark)

    # ------------------------------------------------------------------
    # Region 7 (32,16)-(48,32): Ribbon / Hat / Cape accent fabric
    # ------------------------------------------------------------------
    fill(32, 16, 48, 32, p.ribbon_main)
    fill(32, 16, 48, 18, blend(p.ribbon_main, white, 0.25))
    fill(32, 29, 48, 32, p.ribbon_dark)
    for x in range(32, 48, 4):
        fill(x, 18, x + 1, 29, p.ribbon_dark)

    # ------------------------------------------------------------------
    # Region 8 (48,16)-(64,32): Puff sleeve & forearm (dress cuff -> skin hand)
    # ------------------------------------------------------------------
    # Upper puff sleeve (48,16)-(56,24)
    fill(48, 16, 56, 24, p.dress_light)
    fill(48, 16, 56, 18, p.dress_main)
    fill(48, 22, 56, 24, white)
    # Lower arm + hand (56,16)-(64,32)
    fill(56, 16, 64, 24, white)
    fill(56, 23, 64, 24, cream_dark)
    fill(56, 24, 64, 32, skin)
    fill(56, 30, 64, 32, skin_shade)

    # ------------------------------------------------------------------
    # Region 9 (0,32)-(16,48): White stockings + Mary Jane shoes (for legs)
    # ------------------------------------------------------------------
    fill(0, 32, 16, 43, white)
    fill(0, 32, 16, 34, cream)
    for x in range(0, 16, 4):
        fill(x, 32, x + 1, 43, cream)
    # Shoe strap + shoe body
    fill(0, 43, 16, 48, p.shoe_main)
    fill(4, 43, 12, 44, gold)  # tiny buckle highlight
    fill(0, 47, 16, 48, blend(p.shoe_main, (16, 14, 20), 0.45))

    # ------------------------------------------------------------------
    # Region 10 (16,32)-(36,48): Cream lace (apron, frill headband, collar bib, petticoat)
    # ------------------------------------------------------------------
    fill(16, 32, 36, 48, white)
    fill(16, 32, 36, 34, cream)
    fill(16, 45, 36, 48, cream)
    # Scalloped lace edge pattern
    for x in range(16, 36, 2):
        px[x, 46] = (*cream_dark, 255)
        px[x + 1, 47] = (*cream_dark, 255)
    # Delicate theme-color piping near hem
    fill(16, 44, 36, 45, p.ribbon_main)

    # ------------------------------------------------------------------
    # Region 11 (36,32)-(52,48): Cape / Mini-hat trim (dress_dark + gold band)
    # ------------------------------------------------------------------
    fill(36, 32, 52, 48, p.dress_dark)
    fill(36, 32, 52, 36, p.dress_main)
    fill(36, 43, 52, 45, gold)
    fill(36, 45, 52, 48, blend(p.dress_dark, (20, 18, 28), 0.35))

    # ------------------------------------------------------------------
    # Region 12 (52,32)-(64,48): Brass / Gold wind-up key & metallic trim
    # ------------------------------------------------------------------
    fill(52, 32, 64, 48, gold)
    fill(52, 32, 64, 36, gold_light)
    fill(52, 44, 64, 48, gold_dark)
    fill(52, 36, 54, 44, gold_light)
    fill(62, 36, 64, 44, gold_dark)

    # ------------------------------------------------------------------
    # Region 13 (0,48)-(24,64): Apron front detail (white + bow waist + pocket trim)
    # ------------------------------------------------------------------
    fill(0, 48, 24, 64, white)
    fill(0, 48, 24, 50, p.ribbon_main)  # waistband
    fill(0, 48, 2, 64, cream_dark)
    fill(22, 48, 24, 64, cream_dark)
    fill(0, 61, 24, 64, cream)
    for x in range(0, 24, 2):
        px[x, 62] = (*cream_dark, 255)
    fill(2, 60, 22, 61, p.dress_light)

    return img


# ---------------------------------------------------------------------------
# UV helpers (named regions in 64x64 texture)
# ---------------------------------------------------------------------------
UV_FACE = (0, 0, 12, 12)
UV_SKIN = (12, 0, 24, 12)
UV_HAIR = (24, 0, 44, 16)
UV_HAIR_TIP = (44, 0, 64, 16)
UV_BODICE_FRONT = (0, 16, 16, 32)
UV_DRESS = (16, 16, 32, 32)
UV_RIBBON = (32, 16, 48, 32)
UV_SLEEVE = (48, 16, 56, 24)
UV_FOREARM = (56, 16, 64, 32)
UV_LEG = (0, 32, 16, 48)
UV_LACE = (16, 32, 36, 48)
UV_CAPE = (36, 32, 52, 48)
UV_GOLD = (52, 32, 64, 48)
UV_APRON = (0, 48, 24, 64)


def make_faces(
    default_uv: tuple[float, float, float, float],
    overrides: dict[str, tuple[float, float, float, float]] | None = None,
) -> dict[str, dict]:
    overrides = overrides or {}
    faces = {}
    for side in ("north", "east", "south", "west", "up", "down"):
        uv = list(overrides.get(side, default_uv))
        faces[side] = {"uv": uv, "texture": 0}
    return faces


# ---------------------------------------------------------------------------
# Model Builder (3.5-head-tall modular doll, total height 21.0, head 6.0)
# ---------------------------------------------------------------------------
class ModelBuilder:
    def __init__(self):
        self.elements: list[dict] = []

    def cube(
        self,
        name: str,
        frm: tuple[float, float, float],
        to: tuple[float, float, float],
        uv: tuple[float, float, float, float],
        *,
        origin: tuple[float, float, float] | None = None,
        rotation: tuple[float, float, float] = (0.0, 0.0, 0.0),
        face_overrides: dict[str, tuple[float, float, float, float]] | None = None,
    ) -> str:
        uid = stable_uuid(f"cube.{name}.{len(self.elements)}")
        if origin is None:
            origin = (
                round((frm[0] + to[0]) * 0.5, 4),
                round((frm[1] + to[1]) * 0.5, 4),
                round((frm[2] + to[2]) * 0.5, 4),
            )
        el = {
            "name": name,
            "type": "cube",
            "uuid": uid,
            "from": [round(v, 4) for v in frm],
            "to": [round(v, 4) for v in to],
            "origin": [round(v, 4) for v in origin],
            "rotation": [round(v, 4) for v in rotation],
            "box_uv": False,
            "autouv": 0,
            "export": True,
            "faces": make_faces(uv, face_overrides),
        }
        self.elements.append(el)
        return uid

    def group(
        self,
        name: str,
        origin: tuple[float, float, float],
        children: list,
        *,
        rotation: tuple[float, float, float] = (0.0, 0.0, 0.0),
        visibility: bool = True,
    ) -> dict:
        return {
            "name": name,
            "origin": [round(v, 4) for v in origin],
            "rotation": [round(v, 4) for v in rotation],
            "uuid": stable_uuid(f"group.{name}"),
            "export": True,
            "visibility": visibility,
            "isOpen": False,
            "children": children,
        }


def build_bbmodel(textures: dict[str, Image.Image]) -> dict:
    b = ModelBuilder()

    # ------------------------------------------------------------------
    # LEGS (Y: 0.0 ~ 6.5) — slender porcelain doll legs with stockings & shoes
    # ------------------------------------------------------------------
    right_leg = b.group(
        "right_leg",
        (-1.05, 6.5, 0.0),
        [
            b.cube("right_leg_main", (-1.95, 0.0, -0.9), (-0.15, 6.5, 0.9), UV_LEG),
        ],
    )
    left_leg = b.group(
        "left_leg",
        (1.05, 6.5, 0.0),
        [
            b.cube("left_leg_main", (0.15, 0.0, -0.9), (1.95, 6.5, 0.9), UV_LEG),
        ],
    )

    # ------------------------------------------------------------------
    # SKIRT (Y: 4.4 ~ 10.2) — bell-shaped Victorian doll skirt + cream petticoat
    # ------------------------------------------------------------------
    skirt = b.group(
        "skirt",
        (0.0, 10.0, 0.0),
        [
            b.cube("skirt_upper", (-2.6, 7.6, -2.0), (2.6, 10.2, 2.0), UV_DRESS),
            b.cube("skirt_lower", (-3.5, 5.0, -2.7), (3.5, 7.8, 2.7), UV_DRESS),
            b.cube("skirt_petticoat", (-3.1, 4.35, -2.35), (3.1, 5.15, 2.35), UV_LACE),
        ],
    )

    # ------------------------------------------------------------------
    # ARMS (pivoted at shoulder Y=14.0) + held item locator bones
    # ------------------------------------------------------------------
    right_hand_item = b.group("right_hand_item", (-2.85, 8.6, -0.5), [])
    right_arm = b.group(
        "right_arm",
        (-2.8, 14.0, 0.0),
        [
            b.cube("right_puff_sleeve", (-3.85, 12.1, -1.05), (-1.85, 14.35, 1.05), UV_SLEEVE),
            b.cube("right_forearm", (-3.55, 8.3, -0.75), (-2.15, 12.2, 0.75), UV_FOREARM),
            right_hand_item,
        ],
    )

    left_hand_item = b.group("left_hand_item", (2.85, 8.6, -0.5), [])
    left_arm = b.group(
        "left_arm",
        (2.8, 14.0, 0.0),
        [
            b.cube("left_puff_sleeve", (1.85, 12.1, -1.05), (3.85, 14.35, 1.05), UV_SLEEVE),
            b.cube("left_forearm", (2.15, 8.3, -0.75), (3.55, 12.2, 0.75), UV_FOREARM),
            left_hand_item,
        ],
    )

    # ------------------------------------------------------------------
    # COLLAR / CHEST ACCESSORIES (3-choose-1, safe zone around neckline/shoulders)
    # ------------------------------------------------------------------
    collar_bow = b.group(
        "collar_bow",
        (0.0, 13.8, -1.6),
        [
            b.cube("cbow_center", (-0.5, 13.3, -1.95), (0.5, 14.1, -1.45), UV_RIBBON),
            b.cube(
                "cbow_left",
                (0.3, 13.2, -1.95),
                (1.65, 14.2, -1.5),
                UV_RIBBON,
                origin=(0.3, 13.7, -1.7),
                rotation=(0.0, 0.0, 10.0),
            ),
            b.cube(
                "cbow_right",
                (-1.65, 13.2, -1.95),
                (-0.3, 14.2, -1.5),
                UV_RIBBON,
                origin=(-0.3, 13.7, -1.7),
                rotation=(0.0, 0.0, -10.0),
            ),
            b.cube(
                "cbow_tail_l",
                (0.15, 11.7, -1.85),
                (0.85, 13.4, -1.55),
                UV_RIBBON,
                origin=(0.45, 13.4, -1.7),
                rotation=(0.0, 0.0, -8.0),
            ),
            b.cube(
                "cbow_tail_r",
                (-0.85, 11.7, -1.85),
                (-0.15, 13.4, -1.55),
                UV_RIBBON,
                origin=(-0.45, 13.4, -1.7),
                rotation=(0.0, 0.0, 8.0),
            ),
        ],
        visibility=True,
    )

    collar_cape = b.group(
        "collar_cape",
        (0.0, 14.4, 0.0),
        [
            # Short Victorian capelet sitting cleanly over upper shoulders & back
            b.cube("cape_back", (-3.1, 11.2, 1.35), (3.1, 14.6, 2.15), UV_CAPE),
            b.cube("cape_left", (2.15, 12.1, -1.4), (3.4, 14.65, 1.65), UV_CAPE),
            b.cube("cape_right", (-3.4, 12.1, -1.4), (-2.15, 14.65, 1.65), UV_CAPE),
            b.cube("cape_front_l", (0.55, 12.3, -1.85), (2.45, 14.55, -1.2), UV_CAPE),
            b.cube("cape_front_r", (-2.45, 12.3, -1.85), (-0.55, 14.55, -1.2), UV_CAPE),
            b.cube("cape_clasp", (-0.6, 13.6, -2.05), (0.6, 14.3, -1.55), UV_GOLD),
        ],
        visibility=False,
    )

    collar_bib = b.group(
        "collar_bib",
        (0.0, 14.4, 0.0),
        [
            # Clean cream sailor/lace collar
            b.cube("bib_front", (-2.15, 12.6, -1.75), (2.15, 14.65, -1.3), UV_LACE),
            b.cube("bib_back", (-2.35, 12.4, 1.3), (2.35, 14.65, 1.85), UV_LACE),
            b.cube("bib_shoulder_l", (1.35, 14.2, -1.65), (2.5, 14.8, 1.65), UV_LACE),
            b.cube("bib_shoulder_r", (-2.5, 14.2, -1.65), (-1.35, 14.8, 1.65), UV_LACE),
            b.cube("bib_tie", (-0.4, 12.1, -1.9), (0.4, 13.7, -1.65), UV_RIBBON),
        ],
        visibility=False,
    )

    # ------------------------------------------------------------------
    # WAIST / BACK ACCESSORIES (3-choose-1, safe zone outside skirt)
    # ------------------------------------------------------------------
    waist_apron = b.group(
        "waist_apron",
        (0.0, 10.0, 0.0),
        [
            b.cube("apron_waistband", (-2.75, 9.65, -2.15), (2.75, 10.35, 2.15), UV_LACE),
            b.cube(
                "apron_skirt",
                (-2.55, 5.15, -2.62),
                (2.55, 9.8, -2.05),
                UV_APRON,
                origin=(0.0, 9.8, -2.2),
                rotation=(10.5, 0.0, 0.0),
            ),
        ],
        visibility=True,
    )

    waist_back_bow = b.group(
        "waist_back_bow",
        (0.0, 9.9, 2.1),
        [
            b.cube("bbow_knot", (-0.75, 9.25, 1.9), (0.75, 10.45, 2.8), UV_RIBBON),
            b.cube(
                "bbow_wing_l",
                (0.5, 9.1, 2.0),
                (2.65, 10.7, 2.9),
                UV_RIBBON,
                origin=(0.6, 9.9, 2.4),
                rotation=(0.0, -14.0, 12.0),
            ),
            b.cube(
                "bbow_wing_r",
                (-2.65, 9.1, 2.0),
                (-0.5, 10.7, 2.9),
                UV_RIBBON,
                origin=(-0.6, 9.9, 2.4),
                rotation=(0.0, 14.0, -12.0),
            ),
            b.cube(
                "bbow_streamer_l",
                (0.25, 5.6, 2.45),
                (1.25, 9.4, 2.95),
                UV_RIBBON,
                origin=(0.75, 9.4, 2.7),
                rotation=(14.0, 0.0, -8.0),
            ),
            b.cube(
                "bbow_streamer_r",
                (-1.25, 5.6, 2.45),
                (-0.25, 9.4, 2.95),
                UV_RIBBON,
                origin=(-0.75, 9.4, 2.7),
                rotation=(14.0, 0.0, 8.0),
            ),
        ],
        visibility=False,
    )

    waist_windup = b.group(
        "waist_windup",
        (0.0, 11.4, 2.2),
        [
            # Classic porcelain-doll brass wind-up key (clears long hair cleanly)
            b.cube("windup_shaft", (-0.4, 11.0, 1.5), (0.4, 11.8, 3.85), UV_GOLD),
            b.cube("windup_hub", (-0.65, 10.75, 3.65), (0.65, 12.05, 4.3), UV_GOLD),
            # Upper & lower key bows (clean hollow-feel ring bars)
            b.cube("windup_top_bar", (-1.55, 12.55, 3.75), (1.55, 13.2, 4.2), UV_GOLD),
            b.cube("windup_top_l", (0.95, 11.75, 3.75), (1.55, 12.7, 4.2), UV_GOLD),
            b.cube("windup_top_r", (-1.55, 11.75, 3.75), (-0.95, 12.7, 4.2), UV_GOLD),
            b.cube("windup_bot_bar", (-1.55, 9.6, 3.75), (1.55, 10.25, 4.2), UV_GOLD),
            b.cube("windup_bot_l", (0.95, 10.1, 3.75), (1.55, 11.05, 4.2), UV_GOLD),
            b.cube("windup_bot_r", (-1.55, 10.1, 3.75), (-0.95, 11.05, 4.2), UV_GOLD),
        ],
        visibility=False,
    )

    # ------------------------------------------------------------------
    # HAIR STYLES (3-choose-1, back/sides only; universal bangs live on head)
    # ------------------------------------------------------------------
    hair_long = b.group(
        "hair_long",
        (0.0, 20.4, 2.8),
        [
            b.cube("hlong_upper", (-3.25, 15.0, 2.25), (3.25, 20.9, 3.4), UV_HAIR),
            b.cube(
                "hlong_lower",
                (-3.4, 10.2, 2.35),
                (3.4, 15.4, 3.45),
                UV_HAIR_TIP,
                origin=(0.0, 15.2, 2.9),
                rotation=(7.0, 0.0, 0.0),
            ),
            b.cube("hlong_side_l", (2.55, 14.8, -1.6), (3.3, 20.8, 2.8), UV_HAIR),
            b.cube("hlong_side_r", (-3.3, 14.8, -1.6), (-2.55, 20.8, 2.8), UV_HAIR),
        ],
        visibility=True,
    )

    twintail_left = b.group(
        "twintail_left",
        (3.2, 19.3, 1.5),
        [
            b.cube("tt_tie_l", (2.85, 18.85, 0.95), (3.75, 19.75, 1.95), UV_RIBBON),
            b.cube(
                "tt_l_upper",
                (3.05, 14.6, 0.8),
                (4.65, 19.4, 2.4),
                UV_HAIR,
                origin=(3.3, 19.3, 1.5),
                rotation=(6.0, 0.0, -14.0),
            ),
            b.cube(
                "tt_l_tip",
                (3.6, 11.2, 1.15),
                (5.05, 15.2, 2.65),
                UV_HAIR_TIP,
                origin=(4.3, 15.0, 1.8),
                rotation=(10.0, 0.0, -10.0),
            ),
        ],
    )
    twintail_right = b.group(
        "twintail_right",
        (-3.2, 19.3, 1.5),
        [
            b.cube("tt_tie_r", (-3.75, 18.85, 0.95), (-2.85, 19.75, 1.95), UV_RIBBON),
            b.cube(
                "tt_r_upper",
                (-4.65, 14.6, 0.8),
                (-3.05, 19.4, 2.4),
                UV_HAIR,
                origin=(-3.3, 19.3, 1.5),
                rotation=(6.0, 0.0, 14.0),
            ),
            b.cube(
                "tt_r_tip",
                (-5.05, 11.2, 1.15),
                (-3.6, 15.2, 2.65),
                UV_HAIR_TIP,
                origin=(-4.3, 15.0, 1.8),
                rotation=(10.0, 0.0, 10.0),
            ),
        ],
    )
    hair_twintails = b.group(
        "hair_twintails",
        (0.0, 19.3, 1.5),
        [
            b.cube("tt_back_cap", (-3.15, 15.4, 2.35), (3.15, 20.8, 3.3), UV_HAIR),
            b.cube("tt_side_l", (2.6, 15.8, -1.4), (3.25, 20.8, 2.6), UV_HAIR),
            b.cube("tt_side_r", (-3.25, 15.8, -1.4), (-2.6, 20.8, 2.6), UV_HAIR),
            twintail_left,
            twintail_right,
        ],
        visibility=False,
    )

    hair_bob = b.group(
        "hair_bob",
        (0.0, 18.0, 0.0),
        [
            b.cube("bob_back", (-3.3, 14.8, 2.15), (3.3, 20.9, 3.45), UV_HAIR),
            b.cube("bob_side_l", (2.55, 14.7, -2.0), (3.4, 20.8, 2.85), UV_HAIR),
            b.cube("bob_side_r", (-3.4, 14.7, -2.0), (-2.55, 20.8, 2.85), UV_HAIR),
            # Slightly curled-in lower hem
            b.cube("bob_curl_l", (2.3, 14.3, -1.6), (3.25, 15.1, 2.75), UV_HAIR_TIP),
            b.cube("bob_curl_r", (-3.25, 14.3, -1.6), (-2.3, 15.1, 2.75), UV_HAIR_TIP),
        ],
        visibility=False,
    )

    # ------------------------------------------------------------------
    # HEADWEAR (4-choose-1, crown safe zone above Y=20.9)
    # ------------------------------------------------------------------
    headwear_ribbon = b.group(
        "headwear_ribbon",
        (0.0, 21.1, -0.3),
        [
            # Classic Shanghai doll headband + crisp top bow
            b.cube("hr_band_top", (-3.3, 20.95, -0.9), (3.3, 21.55, 0.35), UV_RIBBON),
            b.cube("hr_band_l", (3.05, 18.6, -0.8), (3.55, 21.2, 0.25), UV_RIBBON),
            b.cube("hr_band_r", (-3.55, 18.6, -0.8), (-3.05, 21.2, 0.25), UV_RIBBON),
            b.cube("hr_knot", (-0.65, 21.35, -1.0), (0.65, 22.35, 0.4), UV_RIBBON),
            b.cube(
                "hr_wing_l",
                (0.45, 21.45, -0.95),
                (3.15, 23.15, 0.35),
                UV_RIBBON,
                origin=(0.55, 21.85, -0.3),
                rotation=(0.0, 0.0, 14.0),
            ),
            b.cube(
                "hr_wing_r",
                (-3.15, 21.45, -0.95),
                (-0.45, 23.15, 0.35),
                UV_RIBBON,
                origin=(-0.55, 21.85, -0.3),
                rotation=(0.0, 0.0, -14.0),
            ),
        ],
        visibility=True,
    )

    headwear_frill = b.group(
        "headwear_frill",
        (0.0, 21.1, -0.2),
        [
            # Cream Victorian maid lace headband
            b.cube("hf_base", (-3.45, 20.95, -1.15), (3.45, 21.9, 0.55), UV_LACE),
            b.cube("hf_crest", (-2.5, 21.85, -0.95), (2.5, 22.65, 0.35), UV_LACE),
            b.cube("hf_side_l", (3.05, 18.4, -1.05), (3.7, 21.4, 0.45), UV_LACE),
            b.cube("hf_side_r", (-3.7, 18.4, -1.05), (-3.05, 21.4, 0.45), UV_LACE),
            b.cube("hf_ribbon_l", (3.25, 18.6, -0.75), (3.9, 19.6, 0.15), UV_RIBBON),
            b.cube("hf_ribbon_r", (-3.9, 18.6, -0.75), (-3.25, 19.6, 0.15), UV_RIBBON),
        ],
        visibility=False,
    )

    headwear_hat = b.group(
        "headwear_hat",
        (0.8, 21.2, -0.2),
        [
            # Tilted miniature doll bonnet / top hat
            b.cube("hat_brim", (-1.55, 20.95, -2.55), (3.15, 21.5, 2.15), UV_CAPE),
            b.cube("hat_crown", (-0.85, 21.45, -1.85), (2.45, 23.85, 1.45), UV_CAPE),
            b.cube("hat_band", (-0.95, 21.48, -1.95), (2.55, 22.25, 1.55), UV_RIBBON),
            b.cube("hat_bow", (1.95, 21.55, -1.45), (2.85, 22.55, -0.35), UV_LACE),
        ],
        rotation=(4.0, 0.0, -11.0),
        visibility=False,
    )

    headwear_twin_bows = b.group(
        "headwear_twin_bows",
        (0.0, 20.9, -0.2),
        [
            # Symmetrical pair of dainty side ribbons
            b.cube(
                "htb_l1",
                (2.45, 20.6, -1.1),
                (4.15, 22.1, 0.2),
                UV_RIBBON,
                origin=(2.8, 21.2, -0.4),
                rotation=(0.0, 12.0, 22.0),
            ),
            b.cube(
                "htb_l2",
                (2.75, 19.6, -0.7),
                (3.65, 20.9, -0.1),
                UV_RIBBON,
                origin=(3.1, 20.8, -0.4),
                rotation=(0.0, 0.0, -10.0),
            ),
            b.cube(
                "htb_r1",
                (-4.15, 20.6, -1.1),
                (-2.45, 22.1, 0.2),
                UV_RIBBON,
                origin=(-2.8, 21.2, -0.4),
                rotation=(0.0, -12.0, -22.0),
            ),
            b.cube(
                "htb_r2",
                (-3.65, 19.6, -0.7),
                (-2.75, 20.9, -0.1),
                UV_RIBBON,
                origin=(-3.1, 20.8, -0.4),
                rotation=(0.0, 0.0, 10.0),
            ),
        ],
        visibility=False,
    )

    # ------------------------------------------------------------------
    # HEAD (6x6x6 at Y: 15.0 ~ 21.0)
    # ------------------------------------------------------------------
    head = b.group(
        "head",
        (0.0, 15.0, 0.0),
        [
            b.cube(
                "head_core",
                (-3.0, 15.0, -3.0),
                (3.0, 21.0, 3.0),
                UV_HAIR,
                face_overrides={
                    "north": UV_FACE,
                    "down": UV_SKIN,
                },
            ),
            # Universal front bangs + side locks so every hairstyle frames the face cleanly
            b.cube("bangs_top", (-3.2, 20.55, -3.25), (3.2, 21.25, 3.2), UV_HAIR),
            b.cube("bangs_front", (-3.15, 19.05, -3.35), (3.15, 20.9, -2.75), UV_HAIR_TIP),
            b.cube("bangs_lock_l", (2.45, 16.2, -3.25), (3.25, 19.3, -2.3), UV_HAIR_TIP),
            b.cube("bangs_lock_r", (-3.25, 16.2, -3.25), (-2.45, 19.3, -2.3), UV_HAIR_TIP),
            hair_long,
            hair_twintails,
            hair_bob,
            headwear_ribbon,
            headwear_frill,
            headwear_hat,
            headwear_twin_bows,
        ],
    )

    # ------------------------------------------------------------------
    # BODY (Y: 9.8 ~ 15.2)
    # ------------------------------------------------------------------
    body = b.group(
        "body",
        (0.0, 9.8, 0.0),
        [
            b.cube(
                "torso",
                (-2.2, 9.8, -1.5),
                (2.2, 14.6, 1.5),
                UV_DRESS,
                face_overrides={"north": UV_BODICE_FRONT},
            ),
            b.cube("collar_trim", (-1.95, 14.1, -1.6), (1.95, 14.75, 1.6), UV_LACE),
            b.cube("neck", (-0.85, 14.55, -0.85), (0.85, 15.25, 0.85), UV_SKIN),
            skirt,
            collar_bow,
            collar_cape,
            collar_bib,
            waist_apron,
            waist_back_bow,
            waist_windup,
            right_arm,
            left_arm,
            head,
        ],
    )

    root = b.group("root", (0.0, 0.0, 0.0), [body, right_leg, left_leg])

    # ------------------------------------------------------------------
    # ANIMATIONS (Blockbench 5.0 format -> exported via export_reimu_npc)
    # ------------------------------------------------------------------
    def kf(time: float, channel: str, x: float, y: float, z: float, interp: str = "catmullrom") -> dict:
        return {
            "channel": channel,
            "data_points": [{"x": str(x), "y": str(y), "z": str(z)}],
            "uuid": stable_uuid(f"kf.{channel}.{time}.{x}.{y}.{z}"),
            "time": time,
            "color": -1,
            "interpolation": interp,
        }

    def make_anim(name: str, length: float, loop: str, bone_tracks: dict[str, list[dict]]) -> dict:
        animators = {}
        for bone_name, frames in bone_tracks.items():
            gid = stable_uuid(f"group.{bone_name}")
            animators[gid] = {
                "name": bone_name,
                "type": "bone",
                "keyframes": frames,
            }
        return {
            "uuid": stable_uuid(f"anim.{name}"),
            "name": name,
            "loop": loop,
            "override": False,
            "length": length,
            "snapping": 24,
            "animators": animators,
        }

    anims = [
        # 1. idle_sit: sitting peacefully on the ritual pedestal, legs swinging gently
        make_anim(
            "idle_sit",
            2.4,
            "loop",
            {
                "root": [
                    kf(0.0, "position", 0, -4.8, 0),
                    kf(1.2, "position", 0, -4.65, 0),
                    kf(2.4, "position", 0, -4.8, 0),
                ],
                "body": [
                    kf(0.0, "rotation", 3, 0, 0),
                    kf(1.2, "rotation", 5, 0, 0),
                    kf(2.4, "rotation", 3, 0, 0),
                ],
                "head": [
                    kf(0.0, "rotation", 2, 0, -3),
                    kf(1.2, "rotation", -1, 0, 3),
                    kf(2.4, "rotation", 2, 0, -3),
                ],
                "skirt": [
                    kf(0.0, "rotation", 18, 0, 0),
                    kf(2.4, "rotation", 18, 0, 0),
                ],
                "waist_apron": [
                    kf(0.0, "rotation", 16, 0, 0),
                    kf(2.4, "rotation", 16, 0, 0),
                ],
                "right_leg": [
                    kf(0.0, "rotation", 76, -4, 0),
                    kf(1.2, "rotation", 84, -4, 0),
                    kf(2.4, "rotation", 76, -4, 0),
                ],
                "left_leg": [
                    kf(0.0, "rotation", 84, 4, 0),
                    kf(1.2, "rotation", 76, 4, 0),
                    kf(2.4, "rotation", 84, 4, 0),
                ],
                "right_arm": [
                    kf(0.0, "rotation", 14, 0, 10),
                    kf(1.2, "rotation", 18, 0, 12),
                    kf(2.4, "rotation", 14, 0, 10),
                ],
                "left_arm": [
                    kf(0.0, "rotation", 14, 0, -10),
                    kf(1.2, "rotation", 18, 0, -12),
                    kf(2.4, "rotation", 14, 0, -10),
                ],
                "twintail_left": [
                    kf(0.0, "rotation", 0, 0, -2),
                    kf(1.2, "rotation", 0, 0, 2),
                    kf(2.4, "rotation", 0, 0, -2),
                ],
                "twintail_right": [
                    kf(0.0, "rotation", 0, 0, 2),
                    kf(1.2, "rotation", 0, 0, -2),
                    kf(2.4, "rotation", 0, 0, 2),
                ],
            },
        ),
        # 2. fly: graceful floating forward motion
        make_anim(
            "fly",
            1.6,
            "loop",
            {
                "root": [
                    kf(0.0, "position", 0, 0.0, 0),
                    kf(0.8, "position", 0, 1.1, 0),
                    kf(1.6, "position", 0, 0.0, 0),
                ],
                "body": [
                    kf(0.0, "rotation", -10, 0, 0),
                    kf(0.8, "rotation", -14, 0, 0),
                    kf(1.6, "rotation", -10, 0, 0),
                ],
                "head": [
                    kf(0.0, "rotation", 8, 0, 0),
                    kf(0.8, "rotation", 11, 0, 0),
                    kf(1.6, "rotation", 8, 0, 0),
                ],
                "skirt": [
                    kf(0.0, "rotation", -8, 0, 0),
                    kf(0.8, "rotation", -13, 0, 0),
                    kf(1.6, "rotation", -8, 0, 0),
                ],
                "right_leg": [
                    kf(0.0, "rotation", -18, 0, 2),
                    kf(0.8, "rotation", -28, 0, 2),
                    kf(1.6, "rotation", -18, 0, 2),
                ],
                "left_leg": [
                    kf(0.0, "rotation", -28, 0, -2),
                    kf(0.8, "rotation", -18, 0, -2),
                    kf(1.6, "rotation", -28, 0, -2),
                ],
                "right_arm": [
                    kf(0.0, "rotation", -12, 0, 22),
                    kf(0.8, "rotation", -18, 0, 28),
                    kf(1.6, "rotation", -12, 0, 22),
                ],
                "left_arm": [
                    kf(0.0, "rotation", -12, 0, -22),
                    kf(0.8, "rotation", -18, 0, -28),
                    kf(1.6, "rotation", -12, 0, -22),
                ],
                "hair_long": [
                    kf(0.0, "rotation", -12, 0, 0),
                    kf(0.8, "rotation", -18, 0, 0),
                    kf(1.6, "rotation", -12, 0, 0),
                ],
                "twintail_left": [
                    kf(0.0, "rotation", -14, 0, -8),
                    kf(0.8, "rotation", -22, 0, -12),
                    kf(1.6, "rotation", -14, 0, -8),
                ],
                "twintail_right": [
                    kf(0.0, "rotation", -14, 0, 8),
                    kf(0.8, "rotation", -22, 0, 12),
                    kf(1.6, "rotation", -14, 0, 8),
                ],
                "waist_windup": [
                    kf(0.0, "rotation", 0, 0, 0, "linear"),
                    kf(1.6, "rotation", 0, 0, 360, "linear"),
                ],
            },
        ),
        # 3. work_swing: brisk right-arm swing for mining/interacting/attacking
        make_anim(
            "work_swing",
            0.5,
            "once",
            {
                "body": [
                    kf(0.0, "rotation", 0, 0, 0),
                    kf(0.15, "rotation", 6, -12, 0),
                    kf(0.32, "rotation", -10, 14, 0),
                    kf(0.5, "rotation", 0, 0, 0),
                ],
                "right_arm": [
                    kf(0.0, "rotation", 0, 0, 12),
                    kf(0.15, "rotation", 115, 0, 18),
                    kf(0.32, "rotation", 35, 0, 8),
                    kf(0.5, "rotation", 0, 0, 12),
                ],
                "left_arm": [
                    kf(0.0, "rotation", 0, 0, -12),
                    kf(0.15, "rotation", -18, 0, -20),
                    kf(0.5, "rotation", 0, 0, -12),
                ],
            },
        ),
        # 4. cooldown: resting slumped on pedestal after defeat
        make_anim(
            "cooldown",
            2.0,
            "loop",
            {
                "root": [
                    kf(0.0, "position", 0, -5.0, 0),
                    kf(2.0, "position", 0, -5.0, 0),
                ],
                "body": [
                    kf(0.0, "rotation", -12, 0, 0),
                    kf(1.0, "rotation", -15, 0, 0),
                    kf(2.0, "rotation", -12, 0, 0),
                ],
                "head": [
                    kf(0.0, "rotation", -22, 0, 4),
                    kf(1.0, "rotation", -26, 0, 4),
                    kf(2.0, "rotation", -22, 0, 4),
                ],
                "skirt": [kf(0.0, "rotation", 18, 0, 0)],
                "waist_apron": [kf(0.0, "rotation", 16, 0, 0)],
                "right_leg": [kf(0.0, "rotation", 82, -8, 0)],
                "left_leg": [kf(0.0, "rotation", 82, 8, 0)],
                "right_arm": [kf(0.0, "rotation", 8, 0, 6)],
                "left_arm": [kf(0.0, "rotation", 8, 0, -6)],
            },
        ),
    ]

    texture_entries = []
    for idx, p in enumerate(PALETTES):
        buf = io.BytesIO()
        textures[p.key].save(buf, format="PNG")
        tex_b64 = base64.b64encode(buf.getvalue()).decode("ascii")
        texture_entries.append(
            {
                "path": f"alice_doll_{p.key}.png",
                "name": f"alice_doll_{p.key}.png",
                "folder": "entity/doll",
                "namespace": "gensokyou",
                "id": str(idx),
                "width": TEX_W,
                "height": TEX_H,
                "uv_width": TEX_W,
                "uv_height": TEX_H,
                "mode": "bitmap",
                "saved": True,
                "uuid": stable_uuid(f"texture.{p.key}"),
                "source": f"data:image/png;base64,{tex_b64}",
            }
        )

    return {
        "meta": {
            "format_version": "5.0",
            "model_format": "bedrock",
            "box_uv": False,
        },
        "name": "alice_doll",
        "model_identifier": "alice_doll",
        "visible_box": [1.5, 2.0, 0],
        "resolution": {"width": TEX_W, "height": TEX_H},
        "elements": b.elements,
        "outliner": [root],
        "textures": texture_entries,
        "animations": anims,
    }


# ---------------------------------------------------------------------------
# Software 3D preview renderer (for visual QA of proportions & combinations)
# ---------------------------------------------------------------------------
def rot_matrix_zyx(rx_deg: float, ry_deg: float, rz_deg: float) -> np.ndarray:
    rx, ry, rz = math.radians(rx_deg), math.radians(ry_deg), math.radians(rz_deg)
    cx, sx = math.cos(rx), math.sin(rx)
    cy, sy = math.cos(ry), math.sin(ry)
    cz, sz = math.cos(rz), math.sin(rz)
    mx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]], dtype=np.float64)
    my = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]], dtype=np.float64)
    mz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]], dtype=np.float64)
    return mz @ my @ mx


def render_variant_preview(
    project: dict,
    tex_img: Image.Image,
    enabled_groups: set[str],
    yaw_deg: float = 24.0,
    pitch_deg: float = -10.0,
    pose: str = "stand",
    width: int = 240,
    height: int = 300,
) -> Image.Image:
    """Render a clean textured Z-buffered orthographic view of one doll configuration."""
    tex = np.asarray(tex_img.convert("RGBA"), dtype=np.float64)
    elements = {e["uuid"]: e for e in project["elements"]}

    # Optional simple pose overrides for previewing sit/fly
    pose_rot: dict[str, tuple[float, float, float]] = {}
    pose_off: dict[str, tuple[float, float, float]] = {}
    if pose == "sit":
        pose_off["root"] = (0.0, -3.5, 0.0)
        pose_rot["skirt"] = (18.0, 0.0, 0.0)
        pose_rot["waist_apron"] = (16.0, 0.0, 0.0)
        pose_rot["right_leg"] = (78.0, -4.0, 0.0)
        pose_rot["left_leg"] = (82.0, 4.0, 0.0)
        pose_rot["right_arm"] = (15.0, 0.0, 12.0)
        pose_rot["left_arm"] = (15.0, 0.0, -12.0)
    elif pose == "fly":
        pose_rot["body"] = (-12.0, 0.0, 0.0)
        pose_rot["head"] = (10.0, 0.0, 0.0)
        pose_rot["right_leg"] = (-22.0, 0.0, 2.0)
        pose_rot["left_leg"] = (-28.0, 0.0, -2.0)
        pose_rot["right_arm"] = (-16.0, 0.0, 26.0)
        pose_rot["left_arm"] = (-16.0, 0.0, -26.0)

    optional_prefixes = ("hair_", "headwear_", "collar_", "waist_")
    quads: list[tuple[np.ndarray, np.ndarray, tuple[float, float, float, float]]] = []

    def transform_pts(pts: np.ndarray, origin: np.ndarray, rot: tuple[float, float, float]) -> np.ndarray:
        if any(rot):
            m = rot_matrix_zyx(*rot)
            return (pts - origin) @ m.T + origin
        return pts

    def collect(group: dict, chain: list[tuple[np.ndarray, tuple[float, float, float], np.ndarray]]):
        gname = group["name"]
        if any(gname.startswith(pref) for pref in optional_prefixes) and gname not in enabled_groups:
            return
        g_orig = np.array(group["origin"], dtype=np.float64)
        base_rot = tuple(group.get("rotation", (0.0, 0.0, 0.0)))
        add_rot = pose_rot.get(gname, (0.0, 0.0, 0.0))
        tot_rot = (base_rot[0] + add_rot[0], base_rot[1] + add_rot[1], base_rot[2] + add_rot[2])
        off = np.array(pose_off.get(gname, (0.0, 0.0, 0.0)), dtype=np.float64)
        new_chain = chain + [(g_orig, tot_rot, off)]

        for ch in group["children"]:
            if isinstance(ch, dict):
                collect(ch, new_chain)
            else:
                el = elements[ch]
                x0, y0, z0 = el["from"]
                x1, y1, z1 = el["to"]
                e_orig = np.array(el["origin"], dtype=np.float64)
                e_rot = tuple(el.get("rotation", (0.0, 0.0, 0.0)))

                face_defs = {
                    "north": ([(x1, y1, z0), (x0, y1, z0), (x0, y0, z0), (x1, y0, z0)], (0, 0, -1)),
                    "south": ([(x0, y1, z1), (x1, y1, z1), (x1, y0, z1), (x0, y0, z1)], (0, 0, 1)),
                    "east": ([(x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)], (1, 0, 0)),
                    "west": ([(x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)], (-1, 0, 0)),
                    "up": ([(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)], (0, 1, 0)),
                    "down": ([(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)], (0, -1, 0)),
                }
                for fname, (verts, nrm) in face_defs.items():
                    f = el["faces"].get(fname)
                    if not f or f.get("texture") is None:
                        continue
                    pts = np.array(verts, dtype=np.float64)
                    normal = np.array(nrm, dtype=np.float64)
                    pts = transform_pts(pts, e_orig, e_rot)
                    if any(e_rot):
                        normal = normal @ rot_matrix_zyx(*e_rot).T
                    for o, r, t_off in reversed(new_chain):
                        pts = transform_pts(pts, o, r) + t_off
                        if any(r):
                            normal = normal @ rot_matrix_zyx(*r).T
                    quads.append((pts, normal, tuple(f["uv"])))

    for g in project["outliner"]:
        collect(g, [])

    # Camera transform: front is -Z, so rotate by (180 + yaw) around Y to look at -Z
    cam_m = rot_matrix_zyx(pitch_deg, 180.0 + yaw_deg, 0.0)
    light_dir = np.array([0.35, 0.72, 0.60], dtype=np.float64)
    light_dir /= np.linalg.norm(light_dir)

    color_buf = np.full((height, width, 3), 245, dtype=np.uint8)
    z_buf = np.full((height, width), -1e9, dtype=np.float64)

    scale = height / 28.0
    cx = width * 0.5
    cy = height * 0.87

    uv_corners = [(0.0, 0.0), (1.0, 0.0), (1.0, 1.0), (0.0, 1.0)]

    for pts, nrm, (u0, v0, u1, v1) in quads:
        c_pts = pts @ cam_m.T
        c_nrm = nrm @ cam_m.T
        if c_nrm[2] <= 0.0:
            continue
        ndotl = max(0.0, float(np.dot(c_nrm, light_dir)))
        shade = 0.68 + 0.34 * ndotl

        sx = cx + c_pts[:, 0] * scale
        sy = cy - c_pts[:, 1] * scale
        sz = c_pts[:, 2]

        for tri in ((0, 1, 2), (0, 2, 3)):
            i0, i1, i2 = tri
            x0, y0, z0 = sx[i0], sy[i0], sz[i0]
            x1, y1, z1 = sx[i1], sy[i1], sz[i1]
            x2, y2, z2 = sx[i2], sy[i2], sz[i2]

            min_x = max(0, int(math.floor(min(x0, x1, x2))))
            max_x = min(width - 1, int(math.ceil(max(x0, x1, x2))))
            min_y = max(0, int(math.floor(min(y0, y1, y2))))
            max_y = min(height - 1, int(math.ceil(max(y0, y1, y2))))
            if min_x > max_x or min_y > max_y:
                continue

            denom = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2)
            if abs(denom) < 1e-8:
                continue

            gx = np.arange(min_x, max_x + 1, dtype=np.float64) + 0.5
            gy = np.arange(min_y, max_y + 1, dtype=np.float64) + 0.5
            px_grid, py_grid = np.meshgrid(gx, gy)

            w0 = ((y1 - y2) * (px_grid - x2) + (x2 - x1) * (py_grid - y2)) / denom
            w1 = ((y2 - y0) * (px_grid - x2) + (x0 - x2) * (py_grid - y2)) / denom
            w2 = 1.0 - w0 - w1

            inside = (w0 >= -1e-4) & (w1 >= -1e-4) & (w2 >= -1e-4)
            if not np.any(inside):
                continue

            z_interp = w0 * z0 + w1 * z1 + w2 * z2
            sub_z = z_buf[min_y : max_y + 1, min_x : max_x + 1]
            mask = inside & (z_interp > sub_z)
            if not np.any(mask):
                continue

            au0, av0 = uv_corners[i0]
            au1, av1 = uv_corners[i1]
            au2, av2 = uv_corners[i2]
            tu = u0 + (w0 * au0 + w1 * au1 + w2 * au2) * (u1 - u0)
            tv = v0 + (w0 * av0 + w1 * av1 + w2 * av2) * (v1 - v0)

            tx = np.clip(np.floor(tu[mask]).astype(int), 0, TEX_W - 1)
            ty = np.clip(np.floor(tv[mask]).astype(int), 0, TEX_H - 1)
            sampled = tex[ty, tx]
            rgb = np.clip(sampled[:, :3] * shade, 0, 255).astype(np.uint8)

            sub_z[mask] = z_interp[mask]
            sub_c = color_buf[min_y : max_y + 1, min_x : max_x + 1]
            sub_c[mask] = rgb

    return Image.fromarray(color_buf, mode="RGB")


def render_preview_sheet(project: dict, textures: dict[str, Image.Image]) -> Image.Image:
    """Create a 2-row QA sheet showing 7 mix-and-match dolls + back/sit/fly views."""
    cards = [
        ("red", {"hair_long", "headwear_ribbon", "collar_bow", "waist_apron"}, 24, -8, "stand", "Red: Long+Ribbon+Bow+Apron"),
        ("blue", {"hair_twintails", "headwear_frill", "collar_bib", "waist_back_bow"}, 28, -8, "stand", "Blue: Twin+Frill+Bib+BackBow"),
        ("violet", {"hair_bob", "headwear_hat", "collar_cape", "waist_windup"}, 24, -8, "stand", "Violet: Bob+Hat+Cape+Windup"),
        ("gold", {"hair_long", "headwear_twin_bows", "collar_cape", "waist_apron"}, 24, -8, "stand", "Gold: Long+TwinBows+Cape+Apron"),
        ("green", {"hair_twintails", "headwear_hat", "collar_bow", "waist_apron"}, -26, -8, "fly", "Green (Fly): Twin+Hat+Bow"),
        ("pink", {"hair_bob", "headwear_frill", "collar_bib", "waist_apron"}, 22, -12, "sit", "Pink (Sit): Bob+Frill+Bib"),
        ("silver", {"hair_long", "headwear_ribbon", "collar_cape", "waist_windup"}, 155, -8, "stand", "Silver (Back): Windup+Cape"),
        ("blue", {"hair_twintails", "headwear_twin_bows", "collar_bow", "waist_back_bow"}, 158, -8, "stand", "Blue (Back): BackBow+Twintails"),
    ]
    cw, ch = 220, 280
    cols, rows = 4, 2
    sheet = Image.new("RGB", (cw * cols, (ch + 28) * rows), (235, 232, 226))
    draw = ImageDraw.Draw(sheet)

    for idx, (color, groups, yaw, pitch, pose, title) in enumerate(cards):
        r, c = divmod(idx, cols)
        x, y = c * cw, r * (ch + 28)
        tile = render_variant_preview(project, textures[color], groups, yaw_deg=yaw, pitch_deg=pitch, pose=pose, width=cw, height=ch)
        sheet.paste(tile, (x, y))
        draw.rectangle([x, y + ch, x + cw - 1, y + ch + 27], fill=(42, 40, 48))
        draw.text((x + 8, y + ch + 8), title, fill=(240, 238, 232))
        draw.rectangle([x, y, x + cw - 1, y + ch + 27], outline=(190, 186, 178))

    return sheet


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--preview", action="store_true", help="Also render 3D multi-variant preview PNG")
    args = parser.parse_args()

    TEX_DIR.mkdir(parents=True, exist_ok=True)
    textures: dict[str, Image.Image] = {}
    for p in PALETTES:
        img = generate_texture(p)
        textures[p.key] = img
        out_tex = TEX_DIR / f"alice_doll_{p.key}.png"
        img.save(out_tex)
        print(f"Wrote {out_tex.relative_to(ROOT)}")

    project = build_bbmodel(textures)
    BBMODEL_PATH.parent.mkdir(parents=True, exist_ok=True)
    BBMODEL_PATH.write_text(json.dumps(project, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"Wrote {BBMODEL_PATH.relative_to(ROOT)}")

    geo_data = geometry(project, "alice_doll")
    GEO_PATH.parent.mkdir(parents=True, exist_ok=True)
    GEO_PATH.write_text(json.dumps(geo_data, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote {GEO_PATH.relative_to(ROOT)}")

    anim_data = animations(project, "alice_doll")
    ANIM_PATH.parent.mkdir(parents=True, exist_ok=True)
    ANIM_PATH.write_text(json.dumps(anim_data, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote {ANIM_PATH.relative_to(ROOT)}")

    if args.preview:
        PREVIEW_PATH.parent.mkdir(parents=True, exist_ok=True)
        sheet = render_preview_sheet(project, textures)
        sheet.save(PREVIEW_PATH)
        print(f"Wrote {PREVIEW_PATH.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
