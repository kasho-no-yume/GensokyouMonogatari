"""Build the T5 slope study only; never writes game resources or the original model."""
import json
import math
from pathlib import Path
from types import SimpleNamespace

import numpy as np
from PIL import Image, ImageDraw

from build_chinkon import UV, rot_matrix_zyx
from build_chinkon_tiers import collect_filtered_quads, uid

HERE = Path(__file__).resolve().parent
OUT = HERE / "t5-slope-study"


def profile(name, sides, rings, materials, caps=None):
    """Rings are (height, apothem); open profiles get caps, closed ones form an annulus."""
    vertices, faces = {}, {}
    for j, (y, radius) in enumerate(rings):
        for i in range(sides):
            a = (i - .5) * math.tau / sides
            r = radius / math.cos(math.pi / sides)
            vertices[f"v{j:02x}{i:02x}"] = [round(r * math.sin(a), 5), y, round(r * math.cos(a), 5)]

    def face(indices, material, planar=False):
        keys = [f"v{j:02x}{i % sides:02x}" for j, i in indices]
        u0, v0, u1, v1 = UV[material]
        if planar:
            extent = rings[indices[0][0]][1] / math.cos(math.pi / sides)
            uv = [(u0 + (u1-u0)*(x/extent+1)/2, v0 + (v1-v0)*(z/extent+1)/2)
                  for x, _, z in (vertices[k] for k in keys)]
        else:
            uv = [(u0, v1), (u1, v1), (u1, v0), (u0, v0)]
        faces[f"{len(faces):08x}"] = {"vertices": keys, "uv": dict(zip(keys, uv)), "texture": 0}

    for j, material in enumerate(materials):
        k = (j + 1) % len(rings)
        for i in range(sides):
            face([(j, i), (j, i+1), (k, i+1), (k, i)], material)
    if caps:
        for j, material in [(0, caps[0]), (len(rings)-1, caps[1])]:
            for i in range(1, sides-2, 2):
                indices = [(j, k) for k in [0, i, i+1, i+2]]
                face(indices if j else indices[::-1], material, planar=True)
    return dict(type="mesh", name=name, uuid=uid(f"t5_slopes/{name}"), origin=[0, 0, 0],
                rotation=[0, 0, 0], vertices=vertices, faces=faces, shading="flat",
                visibility=True, export=True)


def replace_geometry(doc):
    plans = [
        (("t5_mirror_floor_",), profile("Mirror basin - continuous", 8,
            [(1.4, 99), (2.99, 99)], ["mirror"], ("mirror", "mirror"))),
        (("t5_island_",), profile("Island - bevelled octagon", 8,
            [(0, 56), (8, 56)], ["stone_side"], ("stone_side", "stone_top"))),
        (("t5_curb_", "t5_curbg_"), profile("Plaza - continuous bronze rim", 16,
            [(0, 110.5), (5.8, 110.5), (7.2, 110.9), (7.2, 101.1), (5.8, 101.5), (0, 101.5)],
            ["stone_side", "amethyst_band", "bronze", "amethyst_band", "stone_side", "stone_side"])),
        (("t5_can_1_", "t5_can_2_", "t5_can_3_"), profile("Canopy - continuous sloping roof", 8,
            [(400.25, 46), (405, 46), (412, 33), (416, 33), (424, 20), (429.75, 20)],
            ["crimson", "bronze", "stone_side", "stone_top", "bronze"], ("crimson", "bronze"))),
    ]
    for prefixes, mesh in plans:
        removed = {e["uuid"] for e in doc["elements"] if e["name"].startswith(prefixes)}

        def replace(group):
            children = group["children"]
            hits = [i for i, c in enumerate(children) if isinstance(c, str) and c in removed]
            if hits:
                assert len(hits) == len(removed), prefixes
                children[hits[0]] = mesh["uuid"]
                children[:] = [c for c in children if isinstance(c, dict) or c not in removed]
                return True
            return any(replace(c) for c in children if isinstance(c, dict))

        assert any(replace(group) for group in doc["outliner"]), prefixes
        doc["elements"] = [e for e in doc["elements"] if e["uuid"] not in removed] + [mesh]
        print(f"{mesh['name']}: {len(removed)*6} -> {len(mesh['faces'])} quads")
    doc["meta"]["model_format"] = "free"
    doc["name"] = "chinkon_tier_5_slope_study"


def scene(doc):
    model = SimpleNamespace(elements=[e for e in doc["elements"] if e["type"] == "cube"], outliner=[])
    meshes = {e["uuid"]: e for e in doc["elements"] if e["type"] == "mesh"}
    faces = []

    def visit(nodes, parents):
        result = []
        for node in nodes:
            if isinstance(node, dict):
                result.append(dict(node, children=visit(node["children"], parents + [node])))
            elif node in meshes:
                mesh = meshes[node]
                for f in mesh["faces"].values():
                    keys = f["vertices"]
                    pts = np.array([mesh["vertices"][k] for k in keys]) + mesh["origin"]
                    for g in reversed(parents):
                        o = np.array(g["origin"])
                        pts = (pts-o) @ rot_matrix_zyx(*g["rotation"]).T + o
                    faces.append((pts, np.array([f["uv"][k] for k in keys])))
            else:
                result.append(node)
        return result

    model.outliner = visit(doc["outliner"], [])
    for pts, (u0, v0, u1, v1) in collect_filtered_quads(model, hide_preview=True):
        faces.append((pts, np.array([(u0, v1), (u1, v1), (u1, v0), (u0, v0)])))
    return faces


def render(faces, atlas, view, label):
    w, h, center, span, yaw, pitch = view
    yaw, pitch = map(math.radians, (yaw, pitch))
    right = np.array([math.cos(yaw), 0, -math.sin(yaw)])
    forward = np.array([math.sin(yaw)*math.cos(pitch), math.sin(pitch), math.cos(yaw)*math.cos(pitch)])
    up = np.cross(forward, right)
    light = np.array([.36, .83, .42])
    canvas = np.full((h, w, 3), [27, 23, 40], dtype=np.uint8)
    depth = np.full((h, w), -np.inf)
    for pts, uv in faces:
        normal = np.cross(pts[1]-pts[0], pts[2]-pts[0])
        length = np.linalg.norm(normal)
        if length < 1e-6 or normal @ forward <= 0:
            continue
        shade = .59 + .41 * max(0, normal @ light / length)
        rel = pts - center
        screen = np.column_stack((w/2 + rel @ right * h/span, h/2 - rel @ up * h/span, rel @ forward))
        for ids in ([0, 1, 2], [0, 2, 3]):
            a, b, c = screen[ids]
            x0, y0 = np.maximum(0, np.floor(np.min([a, b, c], axis=0)[:2])).astype(int)
            x1, y1 = np.minimum([w, h], np.ceil(np.max([a, b, c], axis=0)[:2])).astype(int)
            if x1 <= x0 or y1 <= y0:
                continue
            ab, ac = b-a, c-a
            det = ab[0]*ac[1]-ab[1]*ac[0]
            if abs(det) < 1e-7:
                continue
            y, x = np.ogrid[y0:y1, x0:x1]
            dx, dy = x+.5-a[0], y+.5-a[1]
            s = (dx*ac[1]-dy*ac[0])/det
            t = (ab[0]*dy-ab[1]*dx)/det
            z = a[2]+s*ab[2]+t*ac[2]
            layer = depth[y0:y1, x0:x1]
            mask = (s >= -1e-7) & (t >= -1e-7) & (s+t <= 1+1e-7) & (z > layer)
            ua, ub, uc = uv[ids]
            samples = (ua + s[mask, None]*(ub-ua) + t[mask, None]*(uc-ua)).astype(int).clip(0, 255)
            colors = atlas[samples[:, 1], samples[:, 0]]
            visible = colors[:, 3] >= 128
            mask[mask] = visible
            layer[mask] = z[mask]
            canvas[y0:y1, x0:x1][mask] = (colors[visible, :3]*shade).astype(np.uint8)
    image = Image.fromarray(canvas)
    ImageDraw.Draw(image).text((14, 12), label, fill=(243, 223, 255), font_size=16)
    return image


def main():
    source = (HERE / "chinkon_tier_5.bbmodel").read_text(encoding="utf-8")
    before, after = json.loads(source), json.loads(source)
    replace_geometry(after)
    assert after["animations"] == before["animations"]
    a, b = scene(before), scene(after)
    print(f"World geometry (no display placeholders): {len(a)} -> {len(b)} quads")
    atlas = np.array(Image.open(HERE / "chinkon_hanshou_atlas.png").convert("RGBA"))
    OUT.mkdir(exist_ok=True)
    (OUT / "chinkon_tier_5_slopes.bbmodel").write_text(json.dumps(after, separators=(",", ":")), encoding="utf-8")
    for name, view in [
        ("overview", (500, 550, (0, 224, 0), 505, 24, 10)),
        ("base", (500, 365, (0, 16, 0), 176, 26, 34)),
        ("canopy", (500, 295, (0, 413, 0), 92, 24, 9)),
    ]:
        w, h = view[:2]
        image = Image.new("RGB", (2*w+4, h), (70, 59, 86))
        image.paste(render(a, atlas, view, "BEFORE / current T5"), (0, 0))
        image.paste(render(b, atlas, view, "AFTER / continuous mesh"), (w+4, 0))
        image.save(OUT / f"{name}.png")


if __name__ == "__main__":
    main()
