"""Export 八方归元 source models to runtime meshes and model-ritual layouts.

Run after build_bafang_guiyuan.py. --check verifies every generated runtime asset
byte-for-byte. The placeholder recipe draft is intentionally not consumed here.
"""
import argparse
import itertools
import json
import math
import re
import sys
from collections import defaultdict
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
RES = ROOT / "src/main/resources"
ASSETS = RES / "assets/gensokyou"
ATLAS = "gensokyou:block/bafang_guiyuan_atlas"
TIERS = (2, 3, 4, 5)
SLOT_COUNTS = {2: 4, 3: 8, 4: 16, 5: 24}
CHECK = False

from build_bafang_guiyuan import cube_world_faces, mesh_world_faces, rot_matrix_zyx
sys.path.insert(0, str(HERE.parent))
from _model_ritual_inventory import export_inventory
from _model_ritual_selection import export_selection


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
    frames = sorted((frame for frame in animator.get("keyframes", []) if frame["channel"] == channel),
                    key=lambda frame: frame["time"])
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
            if a.get("interpolation") != "catmullrom":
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


def runtime_track(animator, channel, period):
    frames = sorted((frame for frame in animator.get("keyframes", []) if frame["channel"] == channel),
                    key=lambda frame: frame["time"])
    if not frames:
        return []
    times = {float(frame["time"]) for frame in frames}
    for a, b in zip(frames, frames[1:]):
        assert a.get("interpolation", "linear") in ("linear", "catmullrom"), "Unsupported keyframe interpolation"
        if a.get("interpolation") == "catmullrom":
            times.update(float(t) for t in np.linspace(a["time"], b["time"], 9)[1:-1])
    if frames[0]["time"] > 0:
        times.add(0.0)
    if frames[-1]["time"] < period:
        times.add(float(period))
    return [[round(t, 7), *[float(value) for value in sample(animator, channel, t)]] for t in sorted(times)]


def box_voxels(lower, upper):
    # The runtime shape grid is 1/8 block; layout boxes use the 0..64 cell convention.
    lo = np.floor((lower + [8, 0, 8]) / 2 + .00001).astype(int)
    hi = np.maximum(lo + 1, np.ceil((upper + [8, 0, 8]) / 2 - .00001).astype(int))
    return itertools.product(*(range(a, b) for a, b in zip(lo, hi)))


def surface_voxels(points):
    """Subdivide actual triangles rather than filling each element's full bounds."""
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
    for voxel in voxels:
        cell = tuple(int(axis // 8) for axis in voxel)
        cells[cell].add(tuple(int(axis % 8) for axis in voxel))
    return cells


def merge_boxes(voxels):
    """Greedy exact union of voxel rows, avoiding thousands of redundant boxes."""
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
        result.append([axis * 8 for axis in (x, y, z, X, Y, Z)])
    return result


def export(tier):
    name = f"bafang_guiyuan_t{tier}"
    doc = json.loads((HERE / f"bafang_guiyuan_tier_{tier}.bbmodel").read_text(encoding="utf-8"))
    elements = {element["uuid"]: element for element in doc["elements"]}
    animations = {animation["name"]: animation for animation in doc["animations"]}
    assert set(animations) == {"idle", "active"}, f"T{tier} must contain exactly idle and active clips"
    animators = {state: {animator["name"]: animator for animator in animation["animators"].values()}
                 for state, animation in animations.items()}
    animated = set().union(*(state_animators.keys() for state_animators in animators.values()))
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
        vertices = np.vstack([points for points, _ in faces])
        reserve(vertices)

        # Walkable decks, access ramps, seat frames and pylons get real hit/collision
        # surfaces. Suspended arches and animated ornaments are visual-only.
        element_name = element["name"].lower()
        accessible = part == "body" and any(token in element_name for token in (
            "plinth", "deck", "gallery", "ramp", "pylon_body", "core_hearth",
            "core_terminal_post", "cradle"))
        solid = part == "body" and any(token in element_name for token in (
            "plinth", "deck", "gallery", "ramp", "pylon_body", "core_hearth",
            "core_terminal_post", "cradle_base"))
        if accessible:
            for points, _ in faces:
                voxels = surface_voxels(points)
                picking.update(voxels)
                if solid:
                    collision.update(voxels)

        if part in animated:
            pivot = np.array(groups[part]["origin"], dtype=float)
            for animation in animations.values():
                animator = animators[animation["name"]].get(part, {})
                for seconds in np.linspace(0, animation["length"], 97):
                    reserve(moved(vertices, pivot, animator, seconds))

    for node in doc["outliner"]:
        walk(node, [], "body")

    slot_ids = sorted(int(match.group(1)) for group_name in groups
                      if (match := re.fullmatch(r"slot_(\d+)", group_name)))
    assert slot_ids == list(range(SLOT_COUNTS[tier])), f"T{tier} authored slots differ: {slot_ids}"
    slots, slot_voxels = [], {}
    for slot_id in slot_ids:
        group_name = f"slot_{slot_id}"
        point = np.array(groups[group_name]["origin"], dtype=float)
        cell = np.floor((point + [8, 0, 8]) / 16).astype(int)
        slots.append({"id": slot_id, "position": point.tolist(), "cell": cell.tolist()})
        swept = set()
        for state, animation in animations.items():
            animator = animators[state].get(group_name)
            assert animator is not None, f"T{tier} {state} clip is missing the slot_{slot_id} locator"
            for seconds in np.linspace(0, animation["length"], 25):
                center = point + sample(animator, "position", seconds)
                lower, upper = center - [5.5, 4, 5.5], center + [5.5, 7, 5.5]
                reserve(np.array([lower, upper]))
                swept.update(box_voxels(lower, upper))
        slot_voxels[slot_id] = local_cells(swept)
        picking.update(swept)

    # Keep the anchor directly clickable from all four open approach directions.
    picking.update(box_voxels(np.array([-6, 0, -6]), np.array([6, 16, 6])))
    hit_cells, solid_cells = local_cells(picking), local_cells(collision)
    cells = []
    for cell, voxels in sorted(hit_cells.items()):
        candidates = [slot_id for slot_id in slot_ids if cell in slot_voxels[slot_id]]
        assert len(candidates) <= 1, f"T{tier}: two real slots share interaction cell {cell}"
        slot = candidates[0] if candidates else -1
        for definition in slots:
            if tuple(definition["cell"]) == cell:
                assert slot in (-1, definition["id"]), f"T{tier}: pedestal cell overlaps another slot"
                slot = definition["id"]
        cells.append({"offset": cell, "slot": slot, "boxes": merge_boxes(voxels),
                      "collision": merge_boxes(solid_cells.get(cell, set()))})
    clearance.difference_update(hit_cells)

    folder = ASSETS / "models/block" / name

    def obj(part, faces, inventory=False):
        vertices, uvs, rows = {}, {}, []
        scale = max(80, max(point[1] for points, _ in faces for point in points) + 8) if inventory else 16
        for points, texture in faces:
            face = []
            for point, uv in zip(points / scale + [.5, .04 if inventory else 0, .5], texture):
                vertex_id = vertices.setdefault(tuple(np.round(point, 6)), len(vertices) + 1)
                uv_id = uvs.setdefault(tuple(np.round(uv / 256, 6)), len(uvs) + 1)
                face.append(f"{vertex_id}/{uv_id}")
            rows.append("f " + " ".join(face))
        text = "mtllib bafang_guiyuan.mtl\n" + "\n".join("v %g %g %g" % point for point in vertices)
        text += "\n" + "\n".join("vt %g %g" % uv for uv in uvs)
        text += "\nusemtl bafang_guiyuan\n" + "\n".join(rows) + "\n"
        write(folder / f"{part}.obj", text)
        target = ASSETS / f"models/item/{name}.json" if inventory else folder / f"{part}.json"
        model = {"parent": "minecraft:block/block", "loader": "neoforge:obj",
                 "model": f"gensokyou:models/block/{name}/{part}.obj", "automatic_culling": False,
                 "textures": {"particle": ATLAS, "atlas": ATLAS}}
        if inventory:
            export_inventory(name, model, text, HERE / "bafang_guiyuan_atlas.png", ASSETS, CHECK)
        else:
            write_json(target, model)

    write(folder / "bafang_guiyuan.mtl", "newmtl bafang_guiyuan\nKd 1 1 1\nmap_Kd #atlas\n")
    for part, faces in parts.items():
        obj(part, faces)
    obj("inventory", sum(parts.values(), []), True)

    def bones(state):
        period = animations[state]["length"]
        state_animators = animators[state]
        result = []
        for part in dict.fromkeys([*parts, *state_animators]):
            animator = state_animators.get(part, {})
            tracks = {}
            for channel in ("position", "rotation", "scale"):
                values = runtime_track(animator, channel, period)
                if values:
                    tracks[channel] = values
            result.append({"name": part, "pivot": groups[part]["origin"] if part != "body" else [0, 0, 0],
                           "mesh": part in parts, "tracks": tracks})
        return result

    points = np.vstack(all_bounds) / 16 + [.5, 0, .5]
    lower, upper = points.min(axis=0) - .25, points.max(axis=0) + .25
    # Keep the delivered maximum animation envelope even where sampled geometry
    # happens to be slightly narrower than the design clearance measurement.
    expected_size = np.array(json.loads((HERE / "stats.json").read_text(encoding="utf-8"))
                             [f"tier_{tier}"]["anim_max_blocks"], dtype=float)
    lower = np.minimum(lower, np.array([.5 - expected_size[0] / 2, lower[1], .5 - expected_size[2] / 2]))
    upper = np.maximum(upper, np.array([.5 + expected_size[0] / 2, lower[1] + expected_size[1],
                                        .5 + expected_size[2] / 2]))
    data = {"version": 1, "id": f"gensokyou:{name}", "pattern": "gensokyou:bafang_guiyuan_circle",
            "level": tier, "anchor": "gensokyou:bafang_guiyuan", "blockFamily": "gensokyou:bafang_guiyuan",
            "atlas": ATLAS, "period": animations["idle"]["length"],
            # Keep logical indices aligned with the authored slot_0..slot_N numbering.
            "slotOrder": slot_ids, "slots": slots, "bones": bones("idle"),
            "animations": {"active": {"period": animations["active"]["length"], "bones": bones("active")}},
            "bounds": lower.tolist() + upper.tolist(), "cells": cells, "clearance": sorted(clearance)}
    write_json(RES / f"data/gensokyou/model_rituals/{name}.json", data)
    export_selection(doc, data, ASSETS, write_json)
    print(f"T{tier}: slots={SLOT_COUNTS[tier]} slotOrder={slot_ids}, clips=idle/active, "
          f"faces={sum(len(value) for value in parts.values())}, proxies={len(cells)}, "
          f"clearance={len(clearance)}, bounds={np.round(lower, 3).tolist()}..{np.round(upper, 3).tolist()}")


def main():
    global CHECK
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    CHECK = parser.parse_args().check
    write(ASSETS / "textures/block/bafang_guiyuan_atlas.png", (HERE / "bafang_guiyuan_atlas.png").read_bytes())
    for tier in TIERS:
        export(tier)
    empty = {"multipart": [{"apply": {"model": "gensokyou:block/chinkon_monument/empty"}}]}
    for role in ("", "_part", "_tray", "_pedestal"):
        write_json(ASSETS / f"blockstates/bafang_guiyuan{role}.json", empty)


if __name__ == "__main__":
    main()
