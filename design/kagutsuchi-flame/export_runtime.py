"""Export delivered free-format meshes, both animations and sparse interaction layouts.

No art is repainted. Run after build_kagutsuchi.py; --check verifies byte-for-byte output.
Visual clearance is separate from world proxies, and picking is separate from collision.
"""
import itertools
import json
import math
import sys
from collections import defaultdict
from pathlib import Path

import numpy as np
from build_kagutsuchi import cube_world_faces, mesh_world_faces, rot_matrix_zyx

HERE = Path(__file__).resolve().parent
RES = HERE.parents[1] / "src/main/resources"
ASSETS = RES / "assets/gensokyou"
ATLAS = "gensokyou:block/kagutsuchi_atlas"
CHECK = "--check" in sys.argv
sys.path.insert(0, str(HERE.parents[1] / "tools"))
from model_ritual_items import recipe as core_recipe
sys.path.insert(0, str(HERE.parent))
from _model_ritual_inventory import export_inventory
from _model_ritual_selection import export_selection
REMOVED = {"t2_outer_ring", "t2_inner_ring", "t3_sun_wheel", "t3_magma_ring", "t3_canopy"}


def write(path, content):
    if isinstance(content, bytes):
        if CHECK:
            assert path.is_file() and path.read_bytes() == content, f"Stale asset: {path}"
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(content)
    else:
        if CHECK:
            assert path.is_file() and path.read_text(encoding="utf-8") == content, f"Stale asset: {path}"
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")


def write_json(path, value):
    write(path, json.dumps(value, ensure_ascii=False, separators=(",", ":"), default=int) + "\n")


def sample(animator, channel, seconds):
    frames = sorted((f for f in animator.get("keyframes", []) if f["channel"] == channel), key=lambda f: f["time"])
    if not frames:
        return np.full(3, 1.0 if channel == "scale" else 0.0)
    a, b = frames[0], frames[-1]
    for first, second in zip(frames, frames[1:]):
        if seconds <= second["time"]:
            a, b = first, second
            break
    t = 0 if a["time"] == b["time"] else np.clip((seconds - a["time"]) / (b["time"] - a["time"]), 0, 1)
    av, bv = (np.array([float(f["data_points"][0][axis]) for axis in "xyz"]) for f in (a, b))
    return av + (bv - av) * t


def moved(points, pivot, animator, seconds):
    rotation = sample(animator, "rotation", seconds)
    scale = sample(animator, "scale", seconds)
    return ((points - pivot) * scale) @ rot_matrix_zyx(*rotation).T + pivot + sample(animator, "position", seconds)


def box_voxels(lower, upper):
    # Same 1/8-block picking grid as the runtime; box data retains the existing 0..64 convention.
    lo = np.floor((lower + [8, 0, 8]) / 2 + .00001).astype(int)
    hi = np.maximum(lo + 1, np.ceil((upper + [8, 0, 8]) / 2 - .00001).astype(int))
    return itertools.product(*(range(a, b) for a, b in zip(lo, hi)))


def surface_voxels(points):
    """Subdivide real triangles instead of filling an element's huge bounding box."""
    result = set()
    pending = [np.array([points[0], points[i], points[i + 1]]) for i in range(1, len(points) - 1)]
    while pending:
        tri = pending.pop()
        edges = [np.linalg.norm(tri[i] - tri[(i + 1) % 3]) for i in range(3)]
        if max(edges) <= 4:
            result.update(box_voxels(tri.min(axis=0), tri.max(axis=0)))
        else:
            i = int(np.argmax(edges))
            a, b, c = tri[i], tri[(i + 1) % 3], tri[(i + 2) % 3]
            mid = (a + b) / 2
            pending.extend((np.array([a, mid, c]), np.array([mid, b, c])))
    return result


def local_cells(voxels):
    cells = defaultdict(set)
    for v in voxels:
        cell = tuple(int(k // 8) for k in v)
        cells[cell].add(tuple(int(k % 8) for k in v))
    return cells


def merge_boxes(voxels):
    """Greedy exact union of voxel rows; avoids thousands of redundant runtime boxes."""
    todo, result = set(voxels), []
    while todo:
        x, y, z = min(todo)
        X = x + 1
        while (X, y, z) in todo:
            X += 1
        Z = z + 1
        while Z < 8 and all((i, y, Z) in todo for i in range(x, X)):
            Z += 1
        Y = y + 1
        while Y < 8 and all((i, Y, k) in todo for i in range(x, X) for k in range(z, Z)):
            Y += 1
        todo.difference_update(itertools.product(range(x, X), range(y, Y), range(z, Z)))
        result.append([k * 8 for k in (x, y, z, X, Y, Z)])
    return result


def export(tier):
    name = "kagutsuchi_hearth" + (f"_t{tier}" if tier else "")
    doc = json.loads((HERE / f"kagutsuchi_tier_{tier}.bbmodel").read_text(encoding="utf-8"))
    elements = {e["uuid"]: e for e in doc["elements"]}
    animations = {a["name"]: a for a in doc["animations"]}
    animators = {n: {a["name"]: a for a in anim["animators"].values()} for n, anim in animations.items()}
    animated = set().union(*(a.keys() for a in animators.values()))
    groups, parts = {}, defaultdict(list)
    picking, collision, clearance = set(), set(), set()
    all_bounds = []

    def reserve(points):
        lo = np.floor((points.min(axis=0) + [8, 0, 8]) / 16).astype(int)
        hi = np.floor((points.max(axis=0) + [8, 0, 8]) / 16).astype(int)
        clearance.update(itertools.product(*(range(a, b + 1) for a, b in zip(lo, hi))))
        all_bounds.append(points)

    def walk(node, parents, part):
        if isinstance(node, dict):
            assert node["name"] not in REMOVED, "Removed upper assembly returned"
            groups[node["name"]] = node
            if node["name"] in animated:
                assert part == "body", "Nested animated transforms require a hierarchical exporter"
                part = node["name"]
            for child in node["children"]:
                walk(child, parents + [node], part)
            return
        element = elements[node]
        if element["name"].startswith("preview_item_"):
            return
        faces = (mesh_world_faces if element["type"] == "mesh" else cube_world_faces)(element, parents)
        parts[part].extend(faces)
        vertices = np.vstack([p for p, _ in faces])
        reserve(vertices)
        # Decoration never gains a solid world volume just because it animates.
        static = part == "body"
        reachable = static or any(k in part for k in ("lantern", "shide", "censer", "lotus"))
        if reachable:
            for points, _ in faces:
                voxels = surface_voxels(points)
                picking.update(voxels)
                if static and not any(k in element["name"] for k in ("roof", "glow", "fire", "lava_fall")):
                    collision.update(voxels)
        if part in animated:
            pivot = np.array(groups[part]["origin"])
            for state, anim in animations.items():
                animator = animators[state].get(part, {})
                for seconds in np.linspace(0, anim["length"], 49):
                    points = moved(vertices, pivot, animator, seconds)
                    reserve(points)
                    if reachable:
                        # Moving small ornaments are clickable, but have no walking collision.
                        picking.update(box_voxels(points.min(axis=0), points.max(axis=0)))

    for node in doc["outliner"]:
        walk(node, [], "body")
    assert animated.isdisjoint(REMOVED)
    slots = []
    slot_voxels = {}
    for i in range(4):
        point = np.array(groups[f"slot_{i}"]["origin"])
        cell = np.floor((point + [8, 0, 8]) / 16).astype(int)
        slots.append({"id": i, "position": point.tolist(), "cell": cell.tolist()})
        swept = set()
        for state, anim in animations.items():
            for seconds in np.linspace(0, anim["length"], 25):
                center = point + sample(animators[state][f"slot_{i}"], "position", seconds)
                swept.update(box_voxels(center - [5.5, 4, 5.5], center + [5.5, 5, 5.5]))
        slot_voxels[i] = local_cells(swept)
        picking.update(swept)
    picking.update(box_voxels(np.array([-4, 0, -4]), np.array([4, 2, 4])))
    hit_cells, solid_cells = local_cells(picking), local_cells(collision)
    for s in slots:
        hit_cells.setdefault(tuple(s["cell"]), set()).update(itertools.product(range(2, 6), range(0, 2), range(2, 6)))
    cells = []
    for cell, voxels in sorted(hit_cells.items()):
        candidates = [i for i in range(4) if cell in slot_voxels[i]]
        assert len(candidates) <= 1, "Two real offering slots cannot share an interaction cell"
        slot = candidates[0] if candidates else -1
        for s in slots:
            if tuple(s["cell"]) == cell:
                slot = s["id"]
        cells.append({"offset": cell, "slot": slot, "boxes": merge_boxes(voxels),
                      "collision": merge_boxes(solid_cells.get(cell, set()))})
    clearance.difference_update(hit_cells)
    folder = ASSETS / "models/block" / name

    def obj(part, faces, inventory=False):
        vertices, uvs, rows = {}, {}, []
        scale = max(80, max(p[1] for pts, _ in faces for p in pts) + 8) if inventory else 16
        for points, tex in faces:
            face = []
            for point, uv in zip(points / scale + [.5, .04 if inventory else 0, .5], tex):
                vi = vertices.setdefault(tuple(np.round(point, 6)), len(vertices) + 1)
                ti = uvs.setdefault(tuple(np.round(uv / 256, 6)), len(uvs) + 1)
                face.append(f"{vi}/{ti}")
            rows.append("f " + " ".join(face))
        text = "mtllib hearth.mtl\n" + "\n".join("v %g %g %g" % p for p in vertices)
        text += "\n" + "\n".join("vt %g %g" % t for t in uvs) + "\nusemtl hearth\n" + "\n".join(rows) + "\n"
        write(folder / f"{part}.obj", text)
        target = ASSETS / f"models/item/{name}.json" if inventory else folder / f"{part}.json"
        model = {"parent": "minecraft:block/block", "loader": "neoforge:obj",
                 "model": f"gensokyou:models/block/{name}/{part}.obj", "automatic_culling": False,
                 "textures": {"particle": ATLAS, "atlas": ATLAS}}
        if inventory:
            export_inventory(name, model, text, HERE / "kagutsuchi_atlas.png", ASSETS, CHECK)
        else:
            write_json(target, model)

    write(folder / "hearth.mtl", "newmtl hearth\nKd 1 1 1\nmap_Kd #atlas\n")
    for part, faces in parts.items():
        obj(part, faces)
    obj("inventory", sum(parts.values(), []), True)

    def bones(state):
        result = []
        for part in dict.fromkeys([*parts, *animators[state]]):
            tracks = defaultdict(list)
            for frame in animators[state].get(part, {}).get("keyframes", []):
                assert frame["interpolation"] == "linear"
                tracks[frame["channel"]].append([frame["time"]] + [float(frame["data_points"][0][a]) for a in "xyz"])
            result.append({"name": part, "pivot": groups[part]["origin"] if part != "body" else [0, 0, 0],
                           "mesh": part in parts, "tracks": dict(tracks)})
        return result

    points = np.vstack(all_bounds) / 16 + [.5, 0, .5]
    lo, hi = points.min(axis=0) - .25, points.max(axis=0) + .25
    data = {"version": 1, "id": f"gensokyou:{name}", "pattern": "gensokyou:kagutsuchi_flame_circle",
            "level": tier, "anchor": "gensokyou:kagutsuchi_hearth", "blockFamily": "gensokyou:kagutsuchi_hearth", "atlas": ATLAS,
            "period": animations["idle"]["length"], "slotOrder": [0, 1, 2, 3],
            "slots": slots, "bones": bones("idle"), "animations": {
                "burning": {"period": animations["burning"]["length"], "bones": bones("burning")}},
            "bounds": lo.tolist() + hi.tolist(), "cells": cells, "clearance": sorted(clearance)}
    write_json(RES / f"data/gensokyou/model_rituals/{name}.json", data)
    export_selection(doc, data, ASSETS, write_json)
    print(f"T{tier}: {sum(len(v) for v in parts.values())} faces, {len(cells)} proxies, "
          f"{len(clearance)} clearance-only cells, {len(parts)} meshes")


if __name__ == "__main__":
    write(ASSETS / "textures/block/kagutsuchi_atlas.png", (HERE / "kagutsuchi_atlas.png").read_bytes())
    for tier in range(4):
        export(tier)
    for name, ingredients in json.loads((HERE / "recipes.json").read_text(encoding="utf-8")).items():
        assert len(ingredients) <= 9
        write_json(RES / f"data/gensokyou/recipe/{name}.json", core_recipe(name, ingredients))
    for role in ("", "_part", "_tray", "_pedestal"):
        write_json(ASSETS / f"blockstates/kagutsuchi_hearth{role}.json", {
            "multipart": [{"apply": {"model": "gensokyou:block/chinkon_monument/empty"}}]})
