"""Geometry helpers for the Hyakki Yagyo model ritual.

Conventions: 16 model units = 1 block, Y up, +Z front, origin at the core block's
bottom centre.  Every helper emits one Blockbench "mesh" element through
``ModelBuilder._attach`` with outward (counter-clockwise seen from outside) winding
and texel density of 1 px per model unit against 16x16 atlas tiles.

Faces are addressed as n/s/e/w/u/d (-Z/+Z/+X/-X/+Y/-Y).  ``MeshAcc.quad`` takes
A = bottom-left, B = bottom-right, C = top-right, D = top-left as seen from the
front of the face, so the normal is (B-A) x (C-A).
"""
from __future__ import annotations

import math

TILE = 16.0


def _dist(a, b) -> float:
    return math.sqrt((a[0] - b[0]) ** 2 + (a[1] - b[1]) ** 2 + (a[2] - b[2]) ** 2)


def _lerp(a, b, t):
    return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))


def crop(rect, w, h, ou=0.0, ov=0.0):
    """Sub-rectangle of a material tile that keeps 1 px per unit (clamped to the tile)."""
    u0, v0, u1, v1 = rect
    tw, th = u1 - u0, v1 - v0
    cw = min(max(w, 1.0), tw)
    ch = min(max(h, 1.0), th)
    ou = min(max(ou, 0.0), tw - cw)
    ov = min(max(ov, 0.0), th - ch)
    return (u0 + ou, v0 + ov, u0 + ou + cw, v0 + ov + ch)


class MeshAcc:
    """Accumulates vertices/faces for a single mesh element (position-welded)."""

    def __init__(self, m, name, origin=(0.0, 0.0, 0.0), rotation=(0.0, 0.0, 0.0)):
        self.m = m
        self.name = name
        self.origin = tuple(float(v) for v in origin)
        self.rotation = tuple(float(v) for v in rotation)
        self.verts: dict[str, list[float]] = {}
        self.faces: dict[str, dict] = {}
        self._idx: dict[tuple, str] = {}
        self._n = 0

    def v(self, p) -> str:
        key = (round(p[0], 3), round(p[1], 3), round(p[2], 3))
        k = self._idx.get(key)
        if k is None:
            k = f"v{self._n:05x}"
            self._n += 1
            self._idx[key] = k
            self.verts[k] = [
                round(p[0] - self.origin[0], 4),
                round(p[1] - self.origin[1], 4),
                round(p[2] - self.origin[2], 4),
            ]
        return k

    def face(self, pts, uvs):
        keys = [self.v(p) for p in pts]
        if len(set(keys)) < 3:
            return
        self.faces[f"f{len(self.faces):06x}"] = {
            "vertices": keys,
            "uv": {k: [round(float(u), 3), round(float(v), 3)] for k, (u, v) in zip(keys, uvs)},
            "texture": 0,
        }

    def quad(self, A, B, C, D, rect, mode="fit", ou=0.0, ov=0.0):
        """A bottom-left, B bottom-right, C top-right, D top-left (seen from the front)."""
        w = _dist(A, B)
        h = _dist(A, D)
        if mode == "full":
            u0, v0, u1, v1 = rect
            self.face([A, B, C, D], [(u0, v1), (u1, v1), (u1, v0), (u0, v0)])
        elif mode == "fit":
            u0, v0, u1, v1 = crop(rect, w, h, ou, ov)
            self.face([A, B, C, D], [(u0, v1), (u1, v1), (u1, v0), (u0, v0)])
        else:  # "tile": repeat the tile every TILE units
            nu = max(1, math.ceil(w / TILE - 1e-6))
            nv = max(1, math.ceil(h / TILE - 1e-6))
            u0, v0, _, _ = rect

            def P(s, t):
                return _lerp(_lerp(A, B, s), _lerp(D, C, s), t)

            for i in range(nu):
                for j in range(nv):
                    s0, s1 = i / nu, (i + 1) / nu
                    t0, t1 = j / nv, (j + 1) / nv
                    ua, ub = u0 + min(s0 * w, TILE), u0 + min(s1 * w, TILE)
                    va, vb = v0 + min(t0 * h, TILE), v0 + min(t1 * h, TILE)
                    self.face(
                        [P(s0, t0), P(s1, t0), P(s1, t1), P(s0, t1)],
                        [(ua, vb), (ub, vb), (ub, va), (ua, va)],
                    )

    def emit(self):
        elem = {
            "type": "mesh",
            "name": self.name,
            "uuid": self.m._next_uid(self.name),
            "origin": [round(v, 4) for v in self.origin],
            "rotation": [round(v, 4) for v in self.rotation],
            "vertices": self.verts,
            "faces": self.faces,
            "shading": "flat",
            "visibility": True,
            "export": True,
        }
        return self.m._attach(elem)


def box(m, name, x0, y0, z0, x1, y1, z1, side, top=None, bottom=None, *, mode="fit",
        faces="nsewud", rotation=(0.0, 0.0, 0.0), origin=None, ou=0.0, ov=0.0, overrides=None):
    """Axis-aligned box; ``rotation`` is applied about ``origin`` (default: box centre)."""
    top = top or side
    bottom = bottom or top
    if origin is None:
        origin = ((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2)
    acc = MeshAcc(m, name, origin, rotation)
    quads = {
        "s": ((x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1), side),
        "n": ((x1, y0, z0), (x0, y0, z0), (x0, y1, z0), (x1, y1, z0), side),
        "e": ((x1, y0, z1), (x1, y0, z0), (x1, y1, z0), (x1, y1, z1), side),
        "w": ((x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0), side),
        "u": ((x0, y1, z1), (x1, y1, z1), (x1, y1, z0), (x0, y1, z0), top),
        "d": ((x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1), bottom),
    }
    for f in faces:
        A, B, C, D, mat = quads[f]
        md = mode
        if overrides and f in overrides:
            mat, md = overrides[f]
        acc.quad(A, B, C, D, m.uv[mat], md, ou, ov)
    return acc.emit()


def lathe(m, name, center, sides, rings, mats, *, cap_top=None, cap_bottom=None, phase_deg=None,
          scale_xz=(1.0, 1.0), rotation=(0.0, 0.0, 0.0), origin=None, closed=False):
    """Polygonal lathe. ``rings`` = [(height above centre, apothem), ...] ascending for outer walls."""
    cx, cy, cz = center
    acc = MeshAcc(m, name, origin if origin is not None else center, rotation)
    phase = math.radians(phase_deg) if phase_deg is not None else -math.pi / sides
    n = len(rings)
    pts = []
    for (y, ap) in rings:
        r = ap / math.cos(math.pi / sides)
        ring = []
        for i in range(sides):
            a = phase + i * math.tau / sides
            ring.append((cx + r * math.sin(a) * scale_xz[0], cy + y, cz + r * math.cos(a) * scale_xz[1]))
        pts.append(ring)
    segs = n if closed else n - 1
    lens = [
        math.hypot(rings[(j + 1) % n][0] - rings[j][0], rings[(j + 1) % n][1] - rings[j][1])
        for j in range(segs)
    ]
    for j in range(segs):
        k = (j + 1) % n
        rect = m.uv[mats[j] if len(mats) == segs else mats[min(j, len(mats) - 1)]]
        vo = sum(lens[j + 1:])  # top segment starts at the top of the tile
        for i in range(sides):
            i2 = (i + 1) % sides
            A, B, C, D = pts[j][i], pts[j][i2], pts[k][i2], pts[k][i]
            w = max(_dist(A, B), _dist(D, C))
            h = max(_dist(A, D), _dist(B, C))
            u0, v0, u1, v1 = crop(rect, w, h, 0.0, vo)
            acc.face([A, B, C, D], [(u0, v1), (u1, v1), (u1, v0), (u0, v0)])

    def cap(ring_idx, mat, top):
        rect = m.uv[mat]
        ring = pts[ring_idx]
        c = (cx, cy + rings[ring_idx][0], cz)
        rmax = max(_dist(c, p) for p in ring)
        k = min(1.0, 8.0 / max(rmax, 1e-6))

        def uv(p):
            return (rect[0] + 8.0 + (p[0] - cx) * k, rect[1] + 8.0 + (p[2] - cz) * k)

        if sides % 2 == 0 and sides >= 6:
            for i in range(0, sides, 2):
                q = [c, ring[i], ring[(i + 1) % sides], ring[(i + 2) % sides]]
                if not top:
                    q = q[::-1]
                acc.face(q, [uv(p) for p in q])
        else:
            for i in range(sides):
                q = [c, ring[i], ring[(i + 1) % sides]]
                if not top:
                    q = q[::-1]
                acc.face(q, [uv(p) for p in q])

    if cap_top:
        cap(n - 1, cap_top, True)
    if cap_bottom:
        cap(0, cap_bottom, False)
    return acc.emit()


# ---------------------------------------------------------------- outlines
def chamfer_square(half, c):
    """Chamfered square, counter-clockwise seen from above (theta from +Z towards +X)."""
    a = half - c
    return [(-a, half), (a, half), (half, a), (half, -a), (a, -half), (-a, -half), (-half, -a), (-half, a)]


def sq(cx, cz, half):
    return [(cx - half, cz + half), (cx + half, cz + half), (cx + half, cz - half), (cx - half, cz - half)]


def offset_outline(outline, inset):
    """Inward offset of a convex counter-clockwise outline."""
    n = len(outline)
    lines = []
    for i in range(n):
        p0, p1 = outline[i], outline[(i + 1) % n]
        ax, az = p1[0] - p0[0], p1[1] - p0[1]
        L = math.hypot(ax, az)
        nx, nz = az / L, -ax / L  # inward normal
        lines.append((nx, nz, nx * p0[0] + nz * p0[1] + inset))
    out = []
    for i in range(n):
        (a0, a1, ac), (b0, b1, bc) = lines[i - 1], lines[i]
        det = a0 * b1 - a1 * b0
        out.append(((ac * b1 - a1 * bc) / det, (a0 * bc - ac * b0) / det))
    return out


def clip_halfplane(poly, nx, nz, c):
    """Keep the part of a convex polygon where nx*x + nz*z >= c."""
    if not poly:
        return []
    out = []
    n = len(poly)
    for k in range(n):
        cur, prev = poly[k], poly[k - 1]
        fc = nx * cur[0] + nz * cur[1] - c
        fp = nx * prev[0] + nz * prev[1] - c
        if fc >= 0:
            if fp < 0:
                t = fp / (fp - fc)
                out.append((prev[0] + (cur[0] - prev[0]) * t, prev[1] + (cur[1] - prev[1]) * t))
            out.append(cur)
        elif fp >= 0:
            t = fp / (fp - fc)
            out.append((prev[0] + (cur[0] - prev[0]) * t, prev[1] + (cur[1] - prev[1]) * t))
    return out


def _poly_area(poly):
    s = 0.0
    for i in range(len(poly)):
        a, b = poly[i], poly[(i + 1) % len(poly)]
        s += a[0] * b[1] - b[0] * a[1]
    return abs(s) * 0.5


def tile_poly(acc, poly, y, rect, cell=TILE, grid0=8.0):
    """Horizontal tiled surface: grid cells clipped to a convex outline; UV = world x/z."""
    u0, v0, _, _ = rect
    xs = [p[0] for p in poly]
    zs = [p[1] for p in poly]
    i0 = math.floor((min(xs) - grid0) / cell)
    i1 = math.ceil((max(xs) - grid0) / cell)
    j0 = math.floor((min(zs) - grid0) / cell)
    j1 = math.ceil((max(zs) - grid0) / cell)
    for i in range(i0, i1):
        for j in range(j0, j1):
            xa, za = grid0 + i * cell, grid0 + j * cell
            cellpoly = [(xa, za), (xa, za + cell), (xa + cell, za + cell), (xa + cell, za)]
            clipped = cellpoly
            for e in range(len(poly)):
                p0, p1 = poly[e], poly[(e + 1) % len(poly)]
                ax, az = p1[0] - p0[0], p1[1] - p0[1]
                # inside of a CCW edge: az*(x-p0x) - ax*(z-p0z) >= 0
                clipped = clip_halfplane(clipped, az, -ax, az * p0[0] - ax * p0[1])
                if len(clipped) < 3:
                    break
            if len(clipped) < 3 or _poly_area(clipped) < 1e-3:
                continue
            for k in range(1, len(clipped) - 1):
                tri = [clipped[0], clipped[k], clipped[k + 1]]
                acc.face(
                    [(p[0], y, p[1]) for p in tri],
                    [(u0 + (p[0] - xa), v0 + (p[1] - za)) for p in tri],
                )


def _wall_params(p0, p1, cell, grid0):
    L = math.hypot(p1[0] - p0[0], p1[1] - p0[1])
    ts = {0.0, 1.0}
    for axis in (0, 1):
        d = p1[axis] - p0[axis]
        if abs(d) < 1e-9:
            continue
        lo, hi = sorted((p0[axis], p1[axis]))
        k0 = math.ceil((lo - grid0) / cell - 1e-9)
        k1 = math.floor((hi - grid0) / cell + 1e-9)
        for k in range(k0, k1 + 1):
            g = grid0 + k * cell
            if lo + 1e-6 < g < hi - 1e-6:
                ts.add((g - p0[axis]) / d)
    out = []
    for t in sorted(ts):
        if not out or t - out[-1] > 1e-6:
            out.append(t)
    out[-1] = 1.0
    return out, L


def wall(acc, p0, p1, y0, y1, rect, cell=TILE, grid0=8.0):
    """Vertical wall along p0->p1 (outward for a CCW outline), split at grid crossings."""
    ts, L = _wall_params(p0, p1, cell, grid0)
    u0, _, _, v1 = rect
    h = min(y1 - y0, TILE)
    va, vb = v1 - h, v1
    for a, b in zip(ts, ts[1:]):
        ax, az = p0[0] + (p1[0] - p0[0]) * a, p0[1] + (p1[1] - p0[1]) * a
        bx, bz = p0[0] + (p1[0] - p0[0]) * b, p0[1] + (p1[1] - p0[1]) * b
        ua, ub = u0 + min(a * L, TILE), u0 + min(b * L, TILE)
        acc.face(
            [(ax, y0, az), (bx, y0, bz), (bx, y1, bz), (ax, y1, az)],
            [(ua, vb), (ub, vb), (ub, va), (ua, va)],
        )


def split_around_hole(outline, h):
    """Four convex pieces of a convex outline minus the central square hole [-h, h]^2."""
    front = clip_halfplane(outline, 0, 1, h)
    back = clip_halfplane(outline, 0, -1, h)
    right = clip_halfplane(clip_halfplane(clip_halfplane(outline, 1, 0, h), 0, 1, -h), 0, -1, -h)
    left = clip_halfplane(clip_halfplane(clip_halfplane(outline, -1, 0, h), 0, 1, -h), 0, -1, -h)
    return [p for p in (front, back, right, left) if len(p) >= 3]


def prism(m, name, outline, y0, y1, mat, *, hole=None):
    """Tiled platform tier: top surface (+ optional square hole) and walls, no bottom."""
    acc = MeshAcc(m, name)
    polys = [outline] if hole is None else split_around_hole(outline, hole)
    for poly in polys:
        tile_poly(acc, poly, y1, m.uv[mat])
    n = len(outline)
    for i in range(n):
        wall(acc, outline[i], outline[(i + 1) % n], y0, y1, m.uv[mat])
    return acc.emit()


def ring_strip(m, name, outer, inner, y0, y1, mat, *, top=None, bottom=True):
    """Closed ring between two CCW outlines with the same vertex count (mitred corners)."""
    acc = MeshAcc(m, name)
    n = len(outer)
    for i in range(n):
        j = (i + 1) % n
        o0, o1, i0, i1 = outer[i], outer[j], inner[i], inner[j]
        acc.quad((o0[0], y1, o0[1]), (o1[0], y1, o1[1]), (i1[0], y1, i1[1]), (i0[0], y1, i0[1]), m.uv[top or mat])
        acc.quad((o0[0], y0, o0[1]), (o1[0], y0, o1[1]), (o1[0], y1, o1[1]), (o0[0], y1, o0[1]), m.uv[mat])
        acc.quad((i1[0], y0, i1[1]), (i0[0], y0, i0[1]), (i0[0], y1, i0[1]), (i1[0], y1, i1[1]), m.uv[mat])
        if bottom:
            acc.quad((i0[0], y0, i0[1]), (i1[0], y0, i1[1]), (o1[0], y0, o1[1]), (o0[0], y0, o0[1]), m.uv[mat])
    return acc.emit()


def bar(m, name, x0, z0, x1, z1, y, width, height, mat, *, faces="nsewu"):
    """Thin inlay bar along (x0,z0)->(x1,z1) lying on a surface at height y."""
    L = math.hypot(x1 - x0, z1 - z0)
    ox, oz = (x0 + x1) / 2, (z0 + z1) / 2
    phi = math.degrees(math.atan2(-(z1 - z0), x1 - x0))
    return box(m, name, ox - L / 2, y, oz - width / 2, ox + L / 2, y + height, oz + width / 2, mat,
               faces=faces, rotation=(0.0, phi, 0.0), origin=(ox, y, oz))


def beam(m, name, stations, z0, z1, mat, *, top=None, bottom=None):
    """Beam swept along X; ``stations`` = [(x, y_bottom, y_top), ...] (rising ends = curved lintel)."""
    acc = MeshAcc(m, name)
    for (xa, yba, yta), (xb, ybb, ytb) in zip(stations, stations[1:]):
        acc.quad((xa, yba, z1), (xb, ybb, z1), (xb, ytb, z1), (xa, yta, z1), m.uv[mat])
        acc.quad((xb, ybb, z0), (xa, yba, z0), (xa, yta, z0), (xb, ytb, z0), m.uv[mat])
        acc.quad((xa, yta, z1), (xb, ytb, z1), (xb, ytb, z0), (xa, yta, z0), m.uv[top or mat])
        acc.quad((xa, yba, z0), (xb, ybb, z0), (xb, ybb, z1), (xa, yba, z1), m.uv[bottom or mat])
    xa, yba, yta = stations[0]
    acc.quad((xa, yba, z0), (xa, yba, z1), (xa, yta, z1), (xa, yta, z0), m.uv[mat])
    xb, ybb, ytb = stations[-1]
    acc.quad((xb, ybb, z1), (xb, ybb, z0), (xb, ytb, z0), (xb, ytb, z1), m.uv[mat])
    return acc.emit()
