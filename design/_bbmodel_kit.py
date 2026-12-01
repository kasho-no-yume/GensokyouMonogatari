"""Shared Blockbench (free format) model builder, geometry primitives,
seamless idle animation helpers, software preview renderer, slot-map generator,
and 1:1 lineup builder for Gensokyou model rituals.
"""
from __future__ import annotations

import base64
import io
import json
import math
from pathlib import Path
from uuid import NAMESPACE_URL, uuid5

import numpy as np
from PIL import Image, ImageDraw

TEX_SIZE = 256


def make_uid(namespace_prefix: str, key: str) -> str:
    return str(uuid5(NAMESPACE_URL, f"gensokyou:{namespace_prefix}/{key}"))


def clamp_rgb(r: float, g: float, b: float, a: float = 255) -> tuple[int, int, int, int]:
    return (
        max(0, min(255, int(r))),
        max(0, min(255, int(g))),
        max(0, min(255, int(b))),
        max(0, min(255, int(a))),
    )


def hash2(x: int, y: int, seed: int = 0) -> float:
    n = (x * 374761393 + y * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0


def rot_matrix_zyx(rx_deg: float, ry_deg: float, rz_deg: float) -> np.ndarray:
    rx, ry, rz = map(math.radians, (rx_deg, ry_deg, rz_deg))
    cx, sx = math.cos(rx), math.sin(rx)
    cy, sy = math.cos(ry), math.sin(ry)
    cz, sz = math.cos(rz), math.sin(rz)
    mx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]], dtype=float)
    my = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]], dtype=float)
    mz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]], dtype=float)
    return mz @ my @ mx


def kf(ns: str, channel: str, time: float, x: float, y: float, z: float, key: str, interp: str = "linear") -> dict:
    return {
        "channel": channel,
        "data_points": [{"x": str(round(x, 4)), "y": str(round(y, 4)), "z": str(round(z, 4))}],
        "uuid": make_uid(ns, f"kf/{key}"),
        "time": round(time, 4),
        "color": -1,
        "interpolation": interp,
    }


def make_slot_idle_track(ns: str, tag: str, length: float, bob: float = 1.3, phase_idx: int = 0) -> list[dict]:
    """Seamless 360-deg spin + gentle vertical bob for real/preview pedestal items."""
    t_mid = length * 0.5
    sign = 1.0 if phase_idx % 2 == 0 else -1.0
    kfs = [
        kf(ns, "position", 0.0, 0.0, 0.0, 0.0, f"{tag}/p0", "catmullrom"),
        kf(ns, "position", t_mid, 0.0, bob, 0.0, f"{tag}/p1", "catmullrom"),
        kf(ns, "position", length, 0.0, 0.0, 0.0, f"{tag}/p2", "catmullrom"),
        kf(ns, "rotation", 0.0, 0.0, 0.0, 0.0, f"{tag}/r0", "linear"),
        kf(ns, "rotation", length, 0.0, 360.0 * sign, 0.0, f"{tag}/r1", "linear"),
    ]
    return kfs


def make_float_spin_track(
    ns: str, tag: str, length: float, bob: float = 2.4, spin_deg: float = 360.0, tilt_x: float = 0.0, tilt_z: float = 0.0
) -> list[dict]:
    t_q1 = length * 0.25
    t_mid = length * 0.5
    t_q3 = length * 0.75
    kfs = [
        kf(ns, "position", 0.0, 0.0, 0.0, 0.0, f"{tag}/p0", "catmullrom"),
        kf(ns, "position", t_mid, 0.0, bob, 0.0, f"{tag}/p1", "catmullrom"),
        kf(ns, "position", length, 0.0, 0.0, 0.0, f"{tag}/p2", "catmullrom"),
        kf(ns, "rotation", 0.0, tilt_x, 0.0, tilt_z, f"{tag}/r0", "linear"),
        kf(ns, "rotation", t_q1, -tilt_x * 0.5, spin_deg * 0.25, tilt_z * 0.5, f"{tag}/r1", "linear"),
        kf(ns, "rotation", t_mid, -tilt_x, spin_deg * 0.5, -tilt_z, f"{tag}/r2", "linear"),
        kf(ns, "rotation", t_q3, tilt_x * 0.5, spin_deg * 0.75, -tilt_z * 0.5, f"{tag}/r3", "linear"),
        kf(ns, "rotation", length, tilt_x, spin_deg, tilt_z, f"{tag}/r4", "linear"),
    ]
    return kfs


def make_sway_track(
    ns: str, tag: str, length: float, amp_x: float = 4.5, amp_z: float = 3.0, phase_flip: bool = False
) -> list[dict]:
    s = -1.0 if phase_flip else 1.0
    return [
        kf(ns, "rotation", 0.0, amp_x * s, 0.0, 0.0, f"{tag}/r0", "catmullrom"),
        kf(ns, "rotation", length * 0.25, 0.0, 0.0, amp_z * s, f"{tag}/r1", "catmullrom"),
        kf(ns, "rotation", length * 0.5, -amp_x * s, 0.0, 0.0, f"{tag}/r2", "catmullrom"),
        kf(ns, "rotation", length * 0.75, 0.0, 0.0, -amp_z * s, f"{tag}/r3", "catmullrom"),
        kf(ns, "rotation", length, amp_x * s, 0.0, 0.0, f"{tag}/r4", "catmullrom"),
    ]


class ModelBuilder:
    def __init__(self, model_name: str, ns: str, uv_map: dict[str, tuple[int, int, int, int]]):
        self.model_name = model_name
        self.ns = ns
        self.uv = uv_map
        self.elements: list[dict] = []
        self.outliner: list = []
        self._stack: list[dict] = []
        self._counter = 0

    def _next_uid(self, tag: str) -> str:
        self._counter += 1
        return make_uid(self.ns, f"{self.model_name}/{tag}/{self._counter}")

    def push_group(self, name: str, origin=(0.0, 0.0, 0.0), rotation=(0.0, 0.0, 0.0), color: int = 0) -> dict:
        g = {
            "name": name,
            "origin": [round(float(v), 4) for v in origin],
            "rotation": [round(float(v), 4) for v in rotation],
            "color": color,
            "uuid": make_uid(self.ns, f"{self.model_name}/group/{name}"),
            "export": True,
            "mirror_uv": False,
            "isOpen": True,
            "locked": False,
            "visibility": True,
            "autouv": 0,
            "children": [],
        }
        if self._stack:
            self._stack[-1]["children"].append(g)
        else:
            self.outliner.append(g)
        self._stack.append(g)
        return g

    def pop_group(self):
        return self._stack.pop()

    def _attach(self, elem: dict):
        self.elements.append(elem)
        if self._stack:
            self._stack[-1]["children"].append(elem["uuid"])
        else:
            self.outliner.append(elem["uuid"])
        return elem

    def cube(
        self,
        name: str,
        center: tuple[float, float, float],
        size: tuple[float, float, float],
        side_mat: str,
        top_mat: str | None = None,
        bottom_mat: str | None = None,
        rotation=(0.0, 0.0, 0.0),
        origin=None,
    ):
        cx, cy, cz = center
        sx, sy, sz = size
        frm = [round(cx - sx / 2, 4), round(cy - sy / 2, 4), round(cz - sz / 2, 4)]
        to = [round(cx + sx / 2, 4), round(cy + sy / 2, 4), round(cz + sz / 2, 4)]
        org = [round(float(v), 4) for v in (origin if origin is not None else center)]
        top_m = top_mat or side_mat
        bot_m = bottom_mat or top_m
        faces = {
            "north": {"uv": list(self.uv[side_mat]), "texture": 0},
            "south": {"uv": list(self.uv[side_mat]), "texture": 0},
            "east":  {"uv": list(self.uv[side_mat]), "texture": 0},
            "west":  {"uv": list(self.uv[side_mat]), "texture": 0},
            "up":    {"uv": list(self.uv[top_m]),    "texture": 0},
            "down":  {"uv": list(self.uv[bot_m]),    "texture": 0},
        }
        elem = {
            "type": "cube",
            "name": name,
            "box_uv": False,
            "rescale": False,
            "locked": False,
            "from": frm,
            "to": to,
            "autouv": 0,
            "color": 0,
            "origin": org,
            "rotation": [round(float(v), 4) for v in rotation],
            "faces": faces,
            "uuid": self._next_uid(name),
            "visibility": True,
            "export": True,
        }
        return self._attach(elem)

    def profile_mesh(
        self,
        name: str,
        center: tuple[float, float, float],
        sides: int,
        rings: list[tuple[float, float]],
        materials: list[str],
        caps: tuple[str | None, str | None] | None = None,
        phase_deg: float | None = None,
        rotation=(0.0, 0.0, 0.0),
        scale_xz=(1.0, 1.0),
    ):
        """Lathed polygonal mesh (plinths, bowls, domes, urns, tree rings, columns)."""
        cx, cy, cz = center
        vertices: dict[str, list[float]] = {}
        faces: dict[str, dict] = {}
        phase = math.radians(phase_deg) if phase_deg is not None else (-math.pi / sides)
        for j, (y, apothem) in enumerate(rings):
            r = apothem / math.cos(math.pi / sides)
            for i in range(sides):
                a = phase + i * math.tau / sides
                vx = round(r * math.sin(a) * scale_xz[0], 4)
                vz = round(r * math.cos(a) * scale_xz[1], 4)
                vertices[f"v{j:02x}{i:02x}"] = [vx, round(float(y), 4), vz]

        def add_face(indices, material: str):
            keys = [f"v{j:02x}{i % sides:02x}" for j, i in indices]
            u0, v0, u1, v1 = self.uv[material]
            uv = [(u0, v1), (u1, v1), (u1, v0), (u0, v0)]
            faces[f"f{len(faces):06x}"] = {
                "vertices": keys,
                "uv": {k: list(pt) for k, pt in zip(keys, uv)},
                "texture": 0,
            }

        n_rings = len(rings)
        for j, mat in enumerate(materials):
            k = (j + 1) % n_rings
            for i in range(sides):
                add_face([(j, i), (j, i + 1), (k, i + 1), (k, i)], mat)

        if caps is not None:
            for idx_ring, mat, is_top in [(0, caps[0], False), (n_rings - 1, caps[1], True)]:
                if mat is None:
                    continue
                y_cap = round(float(rings[idx_ring][0]), 4)
                ckey = f"vc{idx_ring:02x}"
                vertices[ckey] = [0.0, y_cap, 0.0]
                for i in range(0, sides, 2):
                    i1 = (i + 1) % sides
                    i2 = (i + 2) % sides
                    if sides % 2 == 1 and i + 1 == sides - 1:
                        klist = [ckey, f"v{idx_ring:02x}{i:02x}", f"v{idx_ring:02x}{i1:02x}"]
                    else:
                        klist = [ckey, f"v{idx_ring:02x}{i:02x}", f"v{idx_ring:02x}{i1:02x}", f"v{idx_ring:02x}{i2:02x}"]
                    if not is_top:
                        klist = klist[::-1]
                    u0, v0, u1, v1 = self.uv[mat]
                    max_r = max(1e-4, rings[idx_ring][1] / math.cos(math.pi / sides))
                    uv = {
                        k: [
                            round(u0 + (u1 - u0) * (vertices[k][0] / max_r + 1.0) * 0.5, 3),
                            round(v0 + (v1 - v0) * (vertices[k][2] / max_r + 1.0) * 0.5, 3),
                        ]
                        for k in klist
                    }
                    faces[f"f{len(faces):06x}"] = {"vertices": klist, "uv": uv, "texture": 0}

        elem = {
            "type": "mesh",
            "name": name,
            "uuid": self._next_uid(name),
            "origin": [round(float(cx), 4), round(float(cy), 4), round(float(cz), 4)],
            "rotation": [round(float(v), 4) for v in rotation],
            "vertices": vertices,
            "faces": faces,
            "shading": "flat",
            "visibility": True,
            "export": True,
        }
        return self._attach(elem)

    def sloped_ramp_mesh(
        self,
        name: str,
        center: tuple[float, float, float],
        width: float,
        length: float,
        h_low: float,
        h_high: float,
        direction: str = "+Z",
        top_mat: str = "",
        side_mat: str = "",
    ):
        cx, cy, cz = center
        hw, hl = width / 2.0, length / 2.0
        pts = {
            "b0": [-hw, 0.0, -hl],
            "b1": [hw,  0.0, -hl],
            "b2": [hw,  0.0,  hl],
            "b3": [-hw, 0.0,  hl],
            "t0": [-hw, h_high, -hl],
            "t1": [hw,  h_high, -hl],
            "t2": [hw,  h_low,   hl],
            "t3": [-hw, h_low,   hl],
        }
        rot_y = {"+Z": 0.0, "-Z": 180.0, "+X": 90.0, "-X": -90.0}[direction]
        faces = {}

        def fquad(keys, mat):
            u0, v0, u1, v1 = self.uv[mat]
            faces[f"f{len(faces):06x}"] = {
                "vertices": keys,
                "uv": {k: list(pt) for k, pt in zip(keys, [(u0, v1), (u1, v1), (u1, v0), (u0, v0)])},
                "texture": 0,
            }

        fquad(["t3", "t2", "t1", "t0"], top_mat)
        fquad(["b1", "b0", "t0", "t1"], side_mat)
        fquad(["b3", "b2", "t2", "t3"], side_mat)
        fquad(["b2", "b1", "t1", "t2"], side_mat)
        fquad(["b0", "b3", "t3", "t0"], side_mat)
        fquad(["b0", "b1", "b2", "b3"], side_mat)

        elem = {
            "type": "mesh",
            "name": name,
            "uuid": self._next_uid(name),
            "origin": [round(float(cx), 4), round(float(cy), 4), round(float(cz), 4)],
            "rotation": [0.0, rot_y, 0.0],
            "vertices": {k: [round(v, 4) for v in p] for k, p in pts.items()},
            "faces": faces,
            "shading": "flat",
            "visibility": True,
            "export": True,
        }
        return self._attach(elem)

    def bezier_tube_mesh(
        self,
        name: str,
        p_start: tuple[float, float, float],
        p_mid: tuple[float, float, float],
        p_end: tuple[float, float, float],
        radius_start: float,
        radius_mid: float,
        radius_end: float,
        segments: int = 8,
        sides: int = 6,
        mat: str = "",
        accent_mat: str | None = None,
        jitter_amp: float = 0.08,
        seed: int = 11,
        cap_ends: bool = False,
    ):
        """Continuous quadratic Bezier tube (branches, vine arches, kiln arches, wave crests, bridges)."""
        p0 = np.array(p_start, dtype=float)
        p1 = np.array(p_mid, dtype=float)
        p2 = np.array(p_end, dtype=float)
        origin = (p0 + p2) * 0.5
        vertices: dict[str, list[float]] = {}
        faces: dict[str, dict] = {}

        for s in range(segments + 1):
            t = s / segments
            pos = (1 - t) ** 2 * p0 + 2 * (1 - t) * t * p1 + t ** 2 * p2 - origin
            tang = 2 * (1 - t) * (p1 - p0) + 2 * t * (p2 - p1)
            tang = tang / max(1e-5, np.linalg.norm(tang))
            ref = np.array([0.0, 1.0, 0.0]) if abs(tang[1]) < 0.92 else np.array([1.0, 0.0, 0.0])
            u_ax = np.cross(tang, ref)
            u_ax /= np.linalg.norm(u_ax)
            v_ax = np.cross(u_ax, tang)
            rad = (1 - t) ** 2 * radius_start + 2 * (1 - t) * t * radius_mid + t ** 2 * radius_end
            for i in range(sides):
                ang = i * math.tau / sides + s * 0.08
                jit = 1.0 + (hash2(s * 5 + i, sides, seed) - 0.5) * 2.0 * jitter_amp
                pt = pos + (math.cos(ang) * u_ax + math.sin(ang) * v_ax) * (rad * jit)
                vertices[f"v{s:02x}{i:02x}"] = [round(float(v), 4) for v in pt]

        for s in range(segments):
            for i in range(sides):
                m = accent_mat if (accent_mat and (i == 1 and s % 2 == 1)) else mat
                u0, v0, u1, v1 = self.uv[m]
                keys = [
                    f"v{s:02x}{i:02x}",
                    f"v{s:02x}{(i + 1) % sides:02x}",
                    f"v{s + 1:02x}{(i + 1) % sides:02x}",
                    f"v{s + 1:02x}{i:02x}",
                ]
                faces[f"f{len(faces):06x}"] = {
                    "vertices": keys,
                    "uv": {k: list(pt) for k, pt in zip(keys, [(u0, v1), (u1, v1), (u1, v0), (u0, v0)])},
                    "texture": 0,
                }

        if cap_ends:
            for end_s, is_end in [(0, False), (segments, True)]:
                pts_ring = np.array([vertices[f"v{end_s:02x}{i:02x}"] for i in range(sides)])
                ctr_key = f"vc{end_s:02x}"
                vertices[ctr_key] = [round(float(v), 4) for v in pts_ring.mean(axis=0)]
                u0, v0, u1, v1 = self.uv[mat]
                for i in range(sides):
                    i1 = (i + 1) % sides
                    keys = [ctr_key, f"v{end_s:02x}{i:02x}", f"v{end_s:02x}{i1:02x}"]
                    if not is_end:
                        keys = keys[::-1]
                    faces[f"f{len(faces):06x}"] = {
                        "vertices": keys,
                        "uv": {k: list(pt) for k, pt in zip(keys, [((u0 + u1) * 0.5, (v0 + v1) * 0.5), (u0, v1), (u1, v1)])},
                        "texture": 0,
                    }

        elem = {
            "type": "mesh",
            "name": name,
            "uuid": self._next_uid(name),
            "origin": [round(float(v), 4) for v in origin],
            "rotation": [0.0, 0.0, 0.0],
            "vertices": vertices,
            "faces": faces,
            "shading": "flat",
            "visibility": True,
            "export": True,
        }
        return self._attach(elem)

    def spire_mesh(
        self,
        name: str,
        base_center: tuple[float, float, float],
        height: float,
        base_r: float,
        tip_offset: tuple[float, float] = (0.0, 0.0),
        sides: int = 7,
        seed: int = 1,
        mat: str = "",
        cap_mat: str | None = None,
        accent_mat: str | None = None,
        jitter_amp: float = 0.16,
    ):
        cx, cy, cz = base_center
        tx, tz = tip_offset
        rings_spec = [
            (0.0, base_r, 0.0, 0.0),
            (height * 0.34, base_r * 0.85, tx * 0.28, tz * 0.28),
            (height * 0.70, base_r * 0.54, tx * 0.68, tz * 0.68),
            (height, base_r * 0.18, tx, tz),
        ]
        vertices = {}
        for j, (y, r, ox, oz) in enumerate(rings_spec):
            for i in range(sides):
                a = i * math.tau / sides + (j * 0.12)
                jit = 1.0 + (hash2(i + seed * 7, j + seed * 3, 211) - 0.5) * 2.0 * jitter_amp
                vx = round(ox + r * jit * math.sin(a), 4)
                vz = round(oz + r * jit * math.cos(a), 4)
                vertices[f"v{j:02x}{i:02x}"] = [vx, round(y, 4), vz]

        faces = {}
        for j in range(len(rings_spec) - 1):
            for i in range(sides):
                if accent_mat and i == seed % sides and j < 2:
                    m = accent_mat
                elif cap_mat and j == 2 and (i + seed) % 3 == 0:
                    m = cap_mat
                else:
                    m = mat
                u0, v0, u1, v1 = self.uv[m]
                keys = [
                    f"v{j:02x}{i:02x}",
                    f"v{j:02x}{(i + 1) % sides:02x}",
                    f"v{j + 1:02x}{(i + 1) % sides:02x}",
                    f"v{j + 1:02x}{i:02x}",
                ]
                faces[f"f{len(faces):06x}"] = {
                    "vertices": keys,
                    "uv": {k: list(pt) for k, pt in zip(keys, [(u0, v1), (u1, v1), (u1, v0), (u0, v0)])},
                    "texture": 0,
                }
        tip_key = "vtip"
        vertices[tip_key] = [round(tx, 4), round(height + base_r * 0.14, 4), round(tz, 4)]
        u0, v0, u1, v1 = self.uv[cap_mat or mat]
        last_j = len(rings_spec) - 1
        for i in range(sides):
            keys = [f"v{last_j:02x}{i:02x}", f"v{last_j:02x}{(i + 1) % sides:02x}", tip_key]
            faces[f"f{len(faces):06x}"] = {
                "vertices": keys,
                "uv": {k: list(pt) for k, pt in zip(keys, [(u0, v1), (u1, v1), ((u0 + u1) * 0.5, v0)])},
                "texture": 0,
            }

        elem = {
            "type": "mesh",
            "name": name,
            "uuid": self._next_uid(name),
            "origin": [round(float(cx), 4), round(float(cy), 4), round(float(cz), 4)],
            "rotation": [0.0, 0.0, 0.0],
            "vertices": vertices,
            "faces": faces,
            "shading": "flat",
            "visibility": True,
            "export": True,
        }
        return self._attach(elem)

    def crystal_mesh(
        self,
        name: str,
        center: tuple[float, float, float],
        radius: float,
        half_h: float,
        mat: str,
        sides: int = 6,
        rotation=(0.0, 0.0, 0.0),
    ):
        """Double-pointed faceted gem/orb/lantern crystal."""
        cx, cy, cz = center
        vertices = {"vtop": [0.0, round(half_h, 4), 0.0], "vbot": [0.0, round(-half_h, 4), 0.0]}
        for i in range(sides):
            a = i * math.tau / sides
            vertices[f"vm{i:02x}"] = [round(radius * math.sin(a), 4), 0.0, round(radius * math.cos(a), 4)]
        faces = {}
        u0, v0, u1, v1 = self.uv[mat]
        um = (u0 + u1) * 0.5
        for i in range(sides):
            i1 = (i + 1) % sides
            k_up = [f"vm{i:02x}", f"vm{i1:02x}", "vtop"]
            faces[f"f{len(faces):06x}"] = {
                "vertices": k_up,
                "uv": {k: list(pt) for k, pt in zip(k_up, [(u0, v1), (u1, v1), (um, v0)])},
                "texture": 0,
            }
            k_dn = [f"vm{i1:02x}", f"vm{i:02x}", "vbot"]
            faces[f"f{len(faces):06x}"] = {
                "vertices": k_dn,
                "uv": {k: list(pt) for k, pt in zip(k_dn, [(u0, v0), (u1, v0), (um, v1)])},
                "texture": 0,
            }
        elem = {
            "type": "mesh",
            "name": name,
            "uuid": self._next_uid(name),
            "origin": [round(float(cx), 4), round(float(cy), 4), round(float(cz), 4)],
            "rotation": [round(float(v), 4) for v in rotation],
            "vertices": vertices,
            "faces": faces,
            "shading": "flat",
            "visibility": True,
            "export": True,
        }
        return self._attach(elem)


def add_preview_tool(
    m: ModelBuilder,
    tool_kind: str,
    slot_idx: int,
    pos: tuple[float, float, float],
    head_mat: str,
    handle_mat: str,
    accent_mat: str | None = None,
):
    """Build a clearly recognizable preview offering inside `slot_i` (all named `preview_item_*`)."""
    sx, sy, sz = pos
    if tool_kind == "shovel":
        m.cube(f"preview_item_shovel_handle_{slot_idx}", (sx, sy - 1.0, sz), (1.1, 7.6, 1.1), handle_mat, rotation=(0, 22, 18), origin=(sx, sy, sz))
        m.cube(f"preview_item_shovel_blade_{slot_idx}", (sx - 1.3, sy + 3.0, sz), (3.2, 3.8, 0.9), head_mat, rotation=(0, 22, 18), origin=(sx, sy, sz))
    elif tool_kind == "hoe":
        m.cube(f"preview_item_hoe_handle_{slot_idx}", (sx, sy - 0.8, sz), (1.1, 7.8, 1.1), handle_mat, rotation=(0, 20, 16), origin=(sx, sy, sz))
        m.cube(f"preview_item_hoe_blade_{slot_idx}", (sx + 1.4, sy + 2.7, sz), (4.2, 1.4, 1.0), head_mat, rotation=(0, 20, 16), origin=(sx, sy, sz))
        m.cube(f"preview_item_hoe_tip_{slot_idx}", (sx + 3.1, sy + 1.8, sz), (1.2, 1.8, 1.0), head_mat, rotation=(0, 20, 16), origin=(sx, sy, sz))
    elif tool_kind == "axe":
        m.cube(f"preview_item_axe_handle_{slot_idx}", (sx, sy - 0.6, sz), (1.1, 8.0, 1.1), handle_mat, rotation=(0, 24, 15), origin=(sx, sy, sz))
        m.cube(f"preview_item_axe_head_{slot_idx}", (sx + 1.4, sy + 2.2, sz), (3.4, 3.6, 1.2), head_mat, rotation=(0, 24, 15), origin=(sx, sy, sz))
        m.cube(f"preview_item_axe_edge_{slot_idx}", (sx + 2.7, sy + 1.8, sz), (1.0, 4.2, 0.9), accent_mat or head_mat, rotation=(0, 24, 15), origin=(sx, sy, sz))
    elif tool_kind == "rod":
        m.cube(f"preview_item_rod_shaft_{slot_idx}", (sx - 0.8, sy + 0.2, sz), (1.0, 8.8, 1.0), handle_mat, rotation=(0, 18, -26), origin=(sx, sy, sz))
        m.cube(f"preview_item_rod_line_{slot_idx}", (sx + 2.0, sy + 1.2, sz), (0.5, 4.6, 0.5), accent_mat or head_mat, rotation=(0, 18, 0), origin=(sx, sy, sz))
        m.cube(f"preview_item_rod_bobber_{slot_idx}", (sx + 2.0, sy - 1.2, sz), (1.7, 1.7, 1.7), head_mat, rotation=(0, 18, 0), origin=(sx, sy, sz))
    elif tool_kind == "token":
        m.crystal_mesh(f"preview_item_token_{slot_idx}", (sx, sy + 0.4, sz), 2.3, 3.1, head_mat, sides=6)


def make_bbmodel_doc(builder: ModelBuilder, atlas_filename: str, atlas_b64: str, animations: list[dict]) -> dict:
    group_uuids: dict[str, str] = {}

    def collect_groups(nodes):
        for n in nodes:
            if isinstance(n, dict):
                group_uuids[n["name"]] = n["uuid"]
                collect_groups(n.get("children", []))

    collect_groups(builder.outliner)

    anim_list = []
    for anim in animations:
        animators = {}
        for gname, kfs in anim["tracks"].items():
            guuid = group_uuids[gname]
            animators[guuid] = {"name": gname, "type": "bone", "keyframes": kfs}
        anim_list.append(
            {
                "uuid": make_uid(builder.ns, f"{builder.model_name}/anim/{anim['name']}"),
                "name": anim["name"],
                "loop": "loop",
                "override": False,
                "length": anim["length"],
                "snapping": 24,
                "selected": anim["name"] == "idle",
                "saved": True,
                "animators": animators,
            }
        )

    return {
        "meta": {"format_version": "4.10", "model_format": "free", "box_uv": False},
        "name": builder.model_name,
        "model_identifier": builder.model_name,
        "visible_box": [1, 1, 0],
        "variable_placeholders": "",
        "resolution": {"width": TEX_SIZE, "height": TEX_SIZE},
        "elements": builder.elements,
        "outliner": builder.outliner,
        "textures": [
            {
                "path": atlas_filename,
                "name": atlas_filename,
                "folder": "",
                "namespace": "gensokyou",
                "id": "0",
                "particle": True,
                "render_mode": "default",
                "visible": True,
                "mode": "bitmap",
                "saved": True,
                "uuid": make_uid(builder.ns, "atlas_texture"),
                "source": f"data:image/png;base64,{atlas_b64}",
            }
        ],
        "animations": anim_list,
    }


def cube_world_faces(elem: dict, parents: list[dict]) -> list[tuple[np.ndarray, np.ndarray]]:
    x0, y0, z0 = elem["from"]
    x1, y1, z1 = elem["to"]
    face_verts = {
        "south": np.array([[x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1]], dtype=float),
        "north": np.array([[x1, y0, z0], [x0, y0, z0], [x0, y1, z0], [x1, y1, z0]], dtype=float),
        "east":  np.array([[x1, y0, z1], [x1, y0, z0], [x1, y1, z0], [x1, y1, z1]], dtype=float),
        "west":  np.array([[x0, y0, z0], [x0, y0, z1], [x0, y1, z1], [x0, y1, z0]], dtype=float),
        "up":    np.array([[x0, y1, z1], [x1, y1, z1], [x1, y1, z0], [x0, y1, z0]], dtype=float),
        "down":  np.array([[x0, y0, z0], [x1, y0, z0], [x1, y0, z1], [x0, y0, z1]], dtype=float),
    }
    transforms = [elem] + list(reversed(parents))
    out = []
    for fname, pts in face_verts.items():
        if fname not in elem["faces"]:
            continue
        u0, v0, u1, v1 = elem["faces"][fname]["uv"]
        p = pts.copy()
        for t in transforms:
            rot = t.get("rotation", [0, 0, 0])
            if any(rot):
                o = np.array(t["origin"], dtype=float)
                p = (p - o) @ rot_matrix_zyx(*rot).T + o
        uv = np.array([(u0, v1), (u1, v1), (u1, v0), (u0, v0)], dtype=float)
        out.append((p, uv))
    return out


def mesh_world_faces(elem: dict, parents: list[dict]) -> list[tuple[np.ndarray, np.ndarray]]:
    verts = elem["vertices"]
    origin = np.array(elem["origin"], dtype=float)
    transforms = [elem] + list(reversed(parents))
    out = []
    for f in elem["faces"].values():
        keys = f["vertices"]
        if len(keys) < 3:
            continue
        p = np.array([verts[k] for k in keys], dtype=float) + origin
        for t in transforms:
            rot = t.get("rotation", [0, 0, 0])
            if any(rot):
                o = np.array(t["origin"], dtype=float)
                p = (p - o) @ rot_matrix_zyx(*rot).T + o
        uv = np.array([f["uv"][k] for k in keys], dtype=float)
        out.append((p, uv))
    return out


def extract_scene_faces(doc: dict, hide_preview: bool = False, offset=(0.0, 0.0, 0.0)):
    elems = {e["uuid"]: e for e in doc["elements"]}
    off = np.array(offset, dtype=float)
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
                    faces.append((pts + off, uv))

    walk(doc["outliner"], [])
    return faces


def render_view(
    faces,
    atlas: np.ndarray,
    w: int,
    h: int,
    center,
    span: float,
    yaw_deg: float,
    pitch_deg: float,
    label: str,
    bg_rgb=(22, 26, 34),
):
    yaw, pitch = map(math.radians, (yaw_deg, pitch_deg))
    right = np.array([math.cos(yaw), 0.0, -math.sin(yaw)])
    forward = np.array([math.sin(yaw) * math.cos(pitch), math.sin(pitch), math.cos(yaw) * math.cos(pitch)])
    up = np.cross(forward, right)
    light_key = np.array([0.42, 0.80, 0.42])
    light_fill = np.array([-0.45, 0.30, -0.45])
    ctr = np.array(center, dtype=float)

    canvas = np.full((h, w, 3), bg_rgb, dtype=np.uint8)
    depth = np.full((h, w), -np.inf)

    scale = h / span
    for pts, uv in faces:
        normal = np.cross(pts[1] - pts[0], pts[2] - pts[0])
        length = np.linalg.norm(normal)
        if length < 1e-6 or normal @ forward <= 0:
            continue
        n_unit = normal / length
        shade = 0.50 + 0.42 * max(0.0, float(n_unit @ light_key)) + 0.14 * max(0.0, float(n_unit @ light_fill))
        rel = pts - ctr
        screen = np.column_stack((w * 0.5 + (rel @ right) * scale, h * 0.5 - (rel @ up) * scale, rel @ forward))
        tris = ([0, 1, 2],) if len(pts) == 3 else ([0, 1, 2], [0, 2, 3])
        for ids in tris:
            a, b, c = screen[ids]
            x0 = max(0, int(math.floor(min(a[0], b[0], c[0]))))
            y0 = max(0, int(math.floor(min(a[1], b[1], c[1]))))
            x1 = min(w, int(math.ceil(max(a[0], b[0], c[0]))))
            y1 = min(h, int(math.ceil(max(a[1], b[1], c[1]))))
            if x1 <= x0 or y1 <= y0:
                continue
            ab, ac = b - a, c - a
            det = ab[0] * ac[1] - ab[1] * ac[0]
            if abs(det) < 1e-7:
                continue
            yy, xx = np.ogrid[y0:y1, x0:x1]
            dx, dy = xx + 0.5 - a[0], yy + 0.5 - a[1]
            s = (dx * ac[1] - dy * ac[0]) / det
            t = (ab[0] * dy - ab[1] * dx) / det
            z = a[2] + s * ab[2] + t * ac[2]
            layer = depth[y0:y1, x0:x1]
            mask = (s >= -1e-6) & (t >= -1e-6) & (s + t <= 1.0 + 1e-6) & (z > layer)
            if not np.any(mask):
                continue
            ua, ub, uc = uv[ids]
            samples = (ua + s[mask, None] * (ub - ua) + t[mask, None] * (uc - ua)).astype(int).clip(0, TEX_SIZE - 1)
            colors = atlas[samples[:, 1], samples[:, 0]]
            vis = colors[:, 3] >= 128
            if not np.any(vis):
                continue
            mask[mask] = vis
            layer[mask] = z[mask]
            rgb = colors[vis, :3].astype(float)
            emissive = (
                ((rgb[:, 0] > 225) & (rgb[:, 1] > 170) & (rgb[:, 2] < 165))
                | ((rgb[:, 1] > 210) & (rgb[:, 2] > 220))
                | ((rgb[:, 0] > 230) & (rgb[:, 1] > 110) & (rgb[:, 2] < 90))
            )
            factor = np.where(emissive, np.maximum(shade, 0.93), shade)[:, None]
            canvas[y0:y1, x0:x1][mask] = np.clip(rgb * factor, 0, 255).astype(np.uint8)

    img = Image.fromarray(canvas)
    ImageDraw.Draw(img).text((12, 10), label, fill=(224, 236, 248), font_size=15)
    return img


def compute_stats(doc: dict, slots: list[tuple[float, float, float]]) -> dict:
    elems = {e["uuid"]: e for e in doc["elements"]}
    anim_bones = set()
    for anim in doc["animations"]:
        for a in anim["animators"].values():
            anim_bones.add(a["name"])

    static_quads = 0
    dynamic_quads = 0
    mesh_count = 0
    cube_count = 0
    all_pts = []

    def walk(nodes, parents, in_anim: bool):
        nonlocal static_quads, dynamic_quads, mesh_count, cube_count
        for n in nodes:
            if isinstance(n, dict):
                walk(n.get("children", []), parents + [n], in_anim or (n["name"] in anim_bones))
            elif n in elems:
                e = elems[n]
                if e["name"].startswith("preview_item_"):
                    continue
                if e["type"] == "mesh":
                    mesh_count += 1
                    fset = mesh_world_faces(e, parents)
                else:
                    cube_count += 1
                    fset = cube_world_faces(e, parents)
                if in_anim:
                    dynamic_quads += len(fset)
                else:
                    static_quads += len(fset)
                for pts, _ in fset:
                    all_pts.append(pts)

    walk(doc["outliner"], [], False)
    pts_arr = np.vstack(all_pts)
    lo = pts_arr.min(axis=0)
    hi = pts_arr.max(axis=0)
    size_blocks = (hi - lo) / 16.0
    anim_margin = np.array([0.4, 0.6, 0.4])
    max_env = size_blocks + anim_margin
    clearance = [int(math.ceil(v)) for v in max_env]
    return {
        "static_quads": static_quads,
        "dynamic_quads": dynamic_quads,
        "total_quads": static_quads + dynamic_quads,
        "mesh_elements": mesh_count,
        "cube_elements": cube_count,
        "pedestal_count": len(slots),
        "bbox_min_units": [round(float(v), 2) for v in lo],
        "bbox_max_units": [round(float(v), 2) for v in hi],
        "static_size_blocks": [round(float(v), 2) for v in size_blocks],
        "anim_max_blocks": [round(float(v), 2) for v in max_env],
        "clearance_blocks": clearance,
        "slots": [[round(float(v), 2) for v in s] for s in slots],
    }


def render_5in1_sheet(
    doc: dict, atlas: np.ndarray, stats: dict, title: str, out_path: Path, bg_rgb=(22, 26, 34)
):
    faces_empty = extract_scene_faces(doc, hide_preview=True)
    faces_full = extract_scene_faces(doc, hide_preview=False)
    lo = np.array(stats["bbox_min_units"])
    hi = np.array(stats["bbox_max_units"])
    mid = (lo + hi) * 0.5
    span = float(max(hi - lo) * 1.18)

    pw, ph = 420, 420
    v_front = render_view(faces_full, atlas, pw, ph, mid, span, 0, 10, f"{title} | Front (+Z)", bg_rgb)
    v_side = render_view(faces_full, atlas, pw, ph, mid, span, 90, 10, f"{title} | Side (+X)", bg_rgb)
    v_top = render_view(faces_full, atlas, pw, ph, mid, span * 1.05, 0, 78, f"{title} | Top", bg_rgb)
    v_empty = render_view(faces_empty, atlas, pw, ph, mid, span * 1.02, 32, 22, f"{title} | Player View (Empty)", bg_rgb)
    v_full = render_view(faces_full, atlas, pw, ph, mid, span * 1.02, 32, 22, f"{title} | Player View (Full Offerings)", bg_rgb)

    sheet = Image.new("RGB", (pw * 3 + 8, ph * 2 + 4), (42, 48, 60))
    sheet.paste(v_front, (0, 0))
    sheet.paste(v_side, (pw + 4, 0))
    sheet.paste(v_top, (pw * 2 + 8, 0))
    sheet.paste(v_empty, (0, ph + 4))
    sheet.paste(v_full, (pw + 4, ph + 4))

    info = Image.new("RGB", (pw, ph), (24, 28, 36))
    d = ImageDraw.Draw(info)
    sx, sy, sz = stats["static_size_blocks"]
    cx, cy, cz = stats["clearance_blocks"]
    lines = [
        f"{title}",
        "-" * 36,
        f"Static Size : {sx:.1f} x {sz:.1f} x {sy:.1f} blocks",
        f"Clearance   : {cx} x {cz} x {cy} blocks",
        f"Quads       : {stats['total_quads']} (static {stats['static_quads']} / anim {stats['dynamic_quads']})",
        f"Elements    : {stats['mesh_elements']} meshes, {stats['cube_elements']} cubes",
        "Animations  : idle (seamless loop)",
        f"Pedestals   : {stats['pedestal_count']} (strict legacy y,z,x order)",
    ]
    for i, s in enumerate(stats["slots"]):
        lines.append(f"  slot_{i:2d}: ({s[0]:5.1f}, {s[1]:4.1f}, {s[2]:5.1f})")
    y = 18
    step_y = 20 if len(stats["slots"]) > 8 else 24
    for line in lines:
        d.text((14, y), line, fill=(214, 230, 248), font_size=13 if len(stats["slots"]) > 8 else 14)
        y += step_y
    sheet.paste(info, (pw * 2 + 8, ph + 4))
    sheet.save(out_path)


def render_slot_map(
    header: str,
    tier_names: list[str],
    slot_labels: list[list[str]],
    all_stats: dict,
    out_path: Path,
    core_color=(168, 112, 238),
    slot_color=(224, 174, 78),
):
    cw, ch = 420, 420
    sheet = Image.new("RGB", (cw * 3 + 8, ch + 46), (22, 26, 34))
    draw_all = ImageDraw.Draw(sheet)
    draw_all.text((16, 12), header, fill=(214, 230, 248), font_size=16)

    for idx in range(3):
        st = all_stats[f"tier_{idx}"]
        tile = Image.new("RGB", (cw, ch), (28, 32, 42))
        d = ImageDraw.Draw(tile)
        ox, oy = cw // 2, ch // 2
        lo_x, _, lo_z = st["bbox_min_units"]
        hi_x, _, hi_z = st["bbox_max_units"]
        max_ext = max(abs(lo_x), abs(hi_x), abs(lo_z), abs(hi_z), 48.0) * 1.22
        sc = (cw * 0.44) / max_ext

        step = 16.0 * sc
        if step >= 8:
            for g in range(-10, 11):
                gx = int(ox + g * step)
                gy = int(oy + g * step)
                if 0 <= gx < cw:
                    d.line([(gx, 0), (gx, ch)], fill=(40, 46, 58), width=1)
                if 0 <= gy < ch:
                    d.line([(0, gy), (cw, gy)], fill=(40, 46, 58), width=1)

        d.rectangle(
            [ox + lo_x * sc, oy + lo_z * sc, ox + hi_x * sc, oy + hi_z * sc],
            outline=(146, 168, 214),
            width=2,
        )
        d.ellipse([ox - 7, oy - 7, ox + 7, oy + 7], fill=core_color, outline=(245, 240, 255), width=2)
        d.text((ox - 30, oy - 22), "Core(0,0)", fill=(214, 230, 248), font_size=11)

        d.line([(ox, oy + 14), (ox, ch - 24)], fill=(108, 178, 224), width=2)
        d.text((ox - 28, ch - 22), "+Z Front", fill=(142, 206, 248), font_size=12)

        for si, (sx, sy, sz) in enumerate(st["slots"]):
            px, py = int(ox + sx * sc), int(oy + sz * sc)
            d.ellipse([px - 10, py - 10, px + 10, py + 10], fill=slot_color, outline=(255, 245, 210), width=2)
            txt = str(si)
            d.text((px - (6 if si >= 10 else 3), py - 7), txt, fill=(24, 22, 18), font_size=11)
            d.text((px + 12, py - 7), f"s{si}({slot_labels[idx][si]})", fill=(238, 226, 188), font_size=10)

        d.text(
            (12, 10),
            f"{tier_names[idx]} [{st['clearance_blocks'][0]}x{st['clearance_blocks'][2]}x{st['clearance_blocks'][1]}]",
            fill=(214, 230, 248),
            font_size=13,
        )
        sheet.paste(tile, (idx * (cw + 4), 42))

    sheet.save(out_path)


def build_lineup_and_preview(
    ns: str,
    prefix: str,
    atlas_filename: str,
    docs: list[dict],
    tier_titles: list[str],
    pano_label: str,
    atlas: np.ndarray,
    atlas_b64: str,
    out_dir: Path,
    bg_rgb=(22, 26, 34),
):
    offsets = [-175.0, -50.0, 125.0]
    all_faces = []
    lineup_builder = ModelBuilder(f"{prefix}_all_tiers_lineup", ns, {})
    for idx, (doc, ox) in enumerate(zip(docs, offsets)):
        all_faces.extend(extract_scene_faces(doc, hide_preview=False, offset=(ox, 0.0, 0.0)))
        g = {
            "name": f"tier_{idx}",
            "origin": [ox, 0.0, 0.0],
            "rotation": [0.0, 0.0, 0.0],
            "color": idx,
            "uuid": make_uid(ns, f"lineup/tier_{idx}"),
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
            new_id = make_uid(ns, f"lineup/t{idx}/{e['uuid']}")
            remap[e["uuid"]] = new_id
            ne["uuid"] = new_id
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
                    ng["uuid"] = make_uid(ns, f"lineup/t{idx}/g/{n['uuid']}")
                    ng["origin"] = [round(ng["origin"][0] + ox, 4), ng["origin"][1], ng["origin"][2]]
                    ng["children"] = clone_nodes(n.get("children", []))
                    res.append(ng)
                else:
                    res.append(remap[n])
            return res

        g["children"] = clone_nodes(doc["outliner"])
        lineup_builder.outliner.append(g)

    lineup_doc = make_bbmodel_doc(lineup_builder, atlas_filename, atlas_b64, [])
    (out_dir / f"{prefix}_all_tiers_lineup.bbmodel").write_text(
        json.dumps(lineup_doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8"
    )

    pw, ph = 420, 360
    top_row = []
    for idx, doc in enumerate(docs):
        f = extract_scene_faces(doc, hide_preview=False)
        pts = np.vstack([p for p, _ in f])
        mid = (pts.min(axis=0) + pts.max(axis=0)) * 0.5
        span = float(max(pts.max(axis=0) - pts.min(axis=0)) * 1.15)
        top_row.append(render_view(f, atlas, pw, ph, mid, span, 28, 20, tier_titles[idx], bg_rgb))

    pano_w = pw * 3 + 8
    pano_h = 480
    pano = render_view(
        all_faces,
        atlas,
        pano_w,
        pano_h,
        center=(-5.0, 66.0, 0.0),
        span=250.0,
        yaw_deg=18,
        pitch_deg=16,
        label=pano_label,
        bg_rgb=bg_rgb,
    )

    canvas = Image.new("RGB", (pano_w, ph + pano_h + 4), (42, 48, 60))
    for i, img in enumerate(top_row):
        canvas.paste(img, (i * (pw + 4), 0))
    canvas.paste(pano, (0, ph + 4))
    canvas.save(out_dir / "preview_all_tiers_lineup.png")


def run_ritual_build(
    out_dir: Path,
    ns: str,
    prefix: str,
    atlas_img: Image.Image,
    tier_builders: list,
    tier_short_titles: list[str],
    tier_lineup_titles: list[str],
    slot_map_header: str,
    slot_labels: list[list[str]],
    pano_label: str,
    recipes: dict[str, list[str]],
    bg_rgb=(22, 26, 34),
    core_color=(168, 112, 238),
    slot_color=(224, 174, 78),
):
    out_dir.mkdir(parents=True, exist_ok=True)
    atlas_filename = f"{prefix}_atlas.png"
    atlas_img.save(out_dir / atlas_filename)
    buf = io.BytesIO()
    atlas_img.save(buf, format="PNG")
    atlas_b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    atlas_np = np.array(atlas_img)

    docs = []
    all_stats = {}
    for tier, (fn, title) in enumerate(zip(tier_builders, tier_short_titles)):
        b, slots, anims = fn()
        doc = make_bbmodel_doc(b, atlas_filename, atlas_b64, anims)
        bb_path = out_dir / f"{prefix}_tier_{tier}.bbmodel"
        bb_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        st = compute_stats(doc, slots)
        all_stats[f"tier_{tier}"] = st
        render_5in1_sheet(doc, atlas_np, st, title, out_dir / f"preview_tier_{tier}.png", bg_rgb)
        docs.append(doc)
        print(
            f"[{prefix}] Tier {tier}: {st['static_size_blocks']} blocks | clearance {st['clearance_blocks']} | "
            f"pedestals={st['pedestal_count']} | quads={st['total_quads']} "
            f"(static {st['static_quads']} / anim {st['dynamic_quads']})"
        )

    render_slot_map(slot_map_header, tier_lineup_titles, slot_labels, all_stats, out_dir / "slot_map.png", core_color, slot_color)
    build_lineup_and_preview(ns, prefix, atlas_filename, docs, tier_lineup_titles, pano_label, atlas_np, atlas_b64, out_dir, bg_rgb)
    (out_dir / "stats.json").write_text(json.dumps(all_stats, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    (out_dir / "recipes.json").write_text(json.dumps(recipes, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"[{prefix}] Done! All assets generated in {out_dir}")
