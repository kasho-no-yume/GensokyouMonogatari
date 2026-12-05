"""Export the resonance-relay source models to runtime meshes and model-ritual layouts.

Run after build_resonance_relay.py. --check verifies byte-for-byte reproducibility.
The model exporter deliberately does not author crafting recipes.
"""
import itertools
import json
import sys
from collections import defaultdict
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from _bbmodel_kit import cube_world_faces, mesh_world_faces, rot_matrix_zyx
from _model_ritual_inventory import export_inventory

RES = HERE.parents[1] / "src/main/resources"
ASSETS = RES / "assets/gensokyou"
ATLAS = "gensokyou:block/resonance_relay_atlas"
CHECK = "--check" in sys.argv
TIERS = (2, 3, 4, 5)
WALKABLE_NAMES = ("sanctum_base", "ramp_landing_", "stair_", "core_altar", "lectern_", "arch_pier_")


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
    if seconds <= frames[0]["time"]:
        return np.array([float(frames[0]["data_points"][0][axis]) for axis in "xyz"])
    if seconds >= frames[-1]["time"]:
        return np.array([float(frames[-1]["data_points"][0][axis]) for axis in "xyz"])

    for index, (a, b) in enumerate(zip(frames, frames[1:])):
        if seconds <= b["time"]:
            span = b["time"] - a["time"]
            t = 0.0 if span == 0 else (seconds - a["time"]) / span
            av = np.array([float(a["data_points"][0][axis]) for axis in "xyz"])
            bv = np.array([float(b["data_points"][0][axis]) for axis in "xyz"])
            if a["interpolation"] != "catmullrom":
                return av + (bv - av) * t
            before = frames[max(0, index - 1)]
            after = frames[min(len(frames) - 1, index + 2)]
            p0 = np.array([float(before["data_points"][0][axis]) for axis in "xyz"])
            p3 = np.array([float(after["data_points"][0][axis]) for axis in "xyz"])
            t2, t3 = t * t, t * t * t
            return 0.5 * ((2 * av) + (-p0 + bv) * t + (2 * p0 - 5 * av + 4 * bv - p3) * t2
                          + (-p0 + 3 * av - 3 * bv + p3) * t3)
    raise AssertionError(f"No animation segment for {channel} at {seconds}")


def moved(points, pivot, animator, seconds):
    rotation = sample(animator, "rotation", seconds)
    scale = sample(animator, "scale", seconds)
    return ((points - pivot) * scale) @ rot_matrix_zyx(*rotation).T + pivot + sample(animator, "position", seconds)


def box_voxels(lower, upper):
    # The runtime shape grid is 1/8 block; model-ritual cell boxes use 0..64 units.
    lo = np.floor((lower + [8, 0, 8]) / 2 + .00001).astype(int)
    hi = np.maximum(lo + 1, np.ceil((upper + [8, 0, 8]) / 2 - .00001).astype(int))
    return itertools.product(*(range(a, b) for a, b in zip(lo, hi)))


def surface_voxels(points):
    """Subdivide real triangles instead of filling an element's full bounding box."""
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


def runtime_tracks(animator, channel, period):
    frames = sorted((f for f in animator.get("keyframes", []) if f["channel"] == channel), key=lambda f: f["time"])
    if not frames:
        return []
    times = {float(frame["time"]) for frame in frames}
    for a, b in zip(frames, frames[1:]):
        if a["interpolation"] == "catmullrom":
            times.update(float(t) for t in np.linspace(a["time"], b["time"], 9)[1:-1])
    if frames[0]["time"] > 0:
        times.add(0.0)
    if frames[-1]["time"] < period:
        times.add(float(period))
    return [[round(t, 7), *[float(v) for v in sample(animator, channel, t)]] for t in sorted(times)]


def export(tier):
    name = f"resonance_relay_t{tier}"
    doc = json.loads((HERE / f"resonance_relay_tier_{tier}.bbmodel").read_text(encoding="utf-8"))
    elements = {e["uuid"]: e for e in doc["elements"]}
    animations = {a["name"]: a for a in doc["animations"]}
    assert set(animations) == {"idle", "active"}, f"Expected idle and active clips in T{tier}"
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
        static = part == "body"
        accessible = static and any(key in element["name"] for key in WALKABLE_NAMES)
        solid = static and accessible
        if accessible:
            for points, _ in faces:
                voxels = surface_voxels(points)
                picking.update(voxels)
                if solid:
                    collision.update(voxels)
        if part in animated:
            pivot = np.array(groups[part]["origin"])
            for anim in animations.values():
                animator = animators[anim["name"]].get(part, {})
                for seconds in np.linspace(0, anim["length"], 97):
                    reserve(moved(vertices, pivot, animator, seconds))

    for node in doc["outliner"]:
        walk(node, [], "body")

    # Accessible lectern/steps plus a generous anchor click prism (Y=0..2 blocks).
    picking.update(box_voxels(np.array([-8, 0, -8]), np.array([8, 32, 8])))
    hit_cells, solid_cells = local_cells(picking), local_cells(collision)
    cells = [{"offset": cell, "slot": -1, "boxes": merge_boxes(voxels),
              "collision": merge_boxes(solid_cells.get(cell, set()))}
             for cell, voxels in sorted(hit_cells.items())]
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
        text = "mtllib resonance_relay.mtl\n" + "\n".join("v %g %g %g" % p for p in vertices)
        text += "\n" + "\n".join("vt %g %g" % t for t in uvs) + "\nusemtl resonance_relay\n" + "\n".join(rows) + "\n"
        write(folder / f"{part}.obj", text)
        target = ASSETS / f"models/item/{name}.json" if inventory else folder / f"{part}.json"
        model = {"parent": "minecraft:block/block", "loader": "neoforge:obj",
                 "model": f"gensokyou:models/block/{name}/{part}.obj", "automatic_culling": False,
                 "textures": {"particle": ATLAS, "atlas": ATLAS}}
        if inventory:
            export_inventory(name, model, text, HERE / "resonance_relay_atlas.png", ASSETS, CHECK)
        else:
            write_json(target, model)

    write(folder / "resonance_relay.mtl", "newmtl resonance_relay\nKd 1 1 1\nmap_Kd #atlas\n")
    for part, faces in parts.items():
        obj(part, faces)
    obj("inventory", sum(parts.values(), []), True)

    def bones(state):
        result = []
        period = animations[state]["length"]
        state_animators = animators[state]
        for part in dict.fromkeys([*parts, *state_animators]):
            tracks = {}
            animator = state_animators.get(part, {})
            for channel in ("position", "rotation", "scale"):
                values = runtime_tracks(animator, channel, period)
                if values:
                    tracks[channel] = values
            result.append({"name": part, "pivot": groups[part]["origin"] if part != "body" else [0, 0, 0],
                           "mesh": part in parts, "tracks": tracks})
        return result

    points = np.vstack(all_bounds) / 16 + [.5, 0, .5]
    lo, hi = points.min(axis=0) - .25, points.max(axis=0) + .25
    data = {"version": 1, "id": f"gensokyou:{name}", "pattern": "gensokyou:resonance_relay",
            "level": tier, "anchor": "gensokyou:resonance_relay", "blockFamily": "gensokyou:resonance_relay",
            "atlas": ATLAS, "period": animations["idle"]["length"], "slotOrder": [], "slots": [],
            "bones": bones("idle"), "animations": {
                "active": {"period": animations["active"]["length"], "bones": bones("active")}},
            "bounds": lo.tolist() + hi.tolist(), "cells": cells, "clearance": sorted(clearance)}
    write_json(RES / f"data/gensokyou/model_rituals/{name}.json", data)
    print(f"T{tier}: {sum(len(v) for v in parts.values())} faces, {len(cells)} proxies, "
          f"{len(clearance)} clearance-only cells, {len(parts)} meshes, clips=idle/active, slots=0")


def main():
    write(ASSETS / "textures/block/resonance_relay_atlas.png",
          (HERE / "resonance_relay_atlas.png").read_bytes())
    for tier in TIERS:
        export(tier)
    for role in ("", "_part", "_tray", "_pedestal"):
        write_json(ASSETS / f"blockstates/resonance_relay{role}.json", {
            "multipart": [{"apply": {"model": "gensokyou:block/chinkon_monument/empty"}}]})


if __name__ == "__main__":
    main()
