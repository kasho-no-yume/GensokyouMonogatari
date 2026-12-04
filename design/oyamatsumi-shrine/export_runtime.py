"""Export the delivered Oyamatsumi meshes; --check never writes or repaints assets.

Slot IDs follow the authored 4/8/12-slot contract, not a spatial re-sort.
Only accessible static surfaces become proxies. Ornament sweeps reserve clearance
without creating block entities; offering locators share the model's idle clock.
"""
import itertools
import json
import sys
from collections import defaultdict
from pathlib import Path

import numpy as np
from build_oyamatsumi import cube_world_faces, mesh_world_faces, rot_matrix_zyx

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from _mesh_winding import outward_mesh
from _model_ritual_inventory import export_inventory
from _model_ritual_selection import export_selection

RES = HERE.parents[1] / "src/main/resources"
ASSETS = RES / "assets/gensokyou"
ATLAS = "gensokyou:block/oyamatsumi_atlas"
FAMILY = "oyamatsumi_shrine"
CHECK = "--check" in sys.argv


def write(path, content):
    data = content if isinstance(content, bytes) else content.encode("utf-8")
    if CHECK:
        actual = path.read_bytes() if isinstance(content, bytes) else path.read_text(encoding="utf-8")
        assert actual == content, f"Stale asset: {path}"
    else:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)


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
    return ((points - pivot) * sample(animator, "scale", seconds)) @ rot_matrix_zyx(
        *sample(animator, "rotation", seconds)).T + pivot + sample(animator, "position", seconds)


def box_voxels(lower, upper):
    lo = np.floor((lower + [8, 0, 8]) / 2 + .00001).astype(int)
    hi = np.maximum(lo + 1, np.ceil((upper + [8, 0, 8]) / 2 - .00001).astype(int))
    return itertools.product(*(range(a, b) for a, b in zip(lo, hi)))


def surface_voxels(points):
    """Rasterize actual triangles, never fill a mountain/arch's enclosing AABB."""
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
        cells[tuple(int(k // 8) for k in v)].add(tuple(int(k % 8) for k in v))
    return cells


def merge_boxes(voxels):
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
    name = FAMILY + (f"_t{tier}" if tier else "")
    doc = json.loads((HERE / f"oyamatsumi_tier_{tier}.bbmodel").read_text(encoding="utf-8"))
    elements = {e["uuid"]: e for e in doc["elements"]}
    assert len(doc["animations"]) == 1 and doc["animations"][0]["name"] == "idle"
    idle = doc["animations"][0]
    animators = {a["name"]: a for a in idle["animators"].values()}
    groups, parts = {}, defaultdict(list)
    picking, collision, clearance = set(), set(), set()
    pedestal_voxels = defaultdict(set)
    all_bounds = []
    winding_reports = []

    def reserve(points):
        all_bounds.append(points)
        lo = np.floor((points.min(axis=0) + [8, 0, 8]) / 16).astype(int)
        hi = np.floor((points.max(axis=0) + [8, 0, 8]) / 16).astype(int)
        clearance.update(itertools.product(*(range(a, b + 1) for a, b in zip(lo, hi))))

    def walk(node, parents, part, pedestal_id=None):
        if isinstance(node, dict):
            groups[node["name"]] = node
            if node["name"] in animators:
                assert part == "body", "Nested animated transforms need a hierarchical exporter"
                part = node["name"]
            if node["name"].startswith("pedestal_body_"):
                pedestal_id = int(node["name"].removeprefix("pedestal_body_"))
            for child in node["children"]:
                walk(child, parents + [node], part, pedestal_id)
            return
        element = elements[node]
        if element["name"].startswith("preview_item_"):
            return
        faces = (mesh_world_faces if element["type"] == "mesh" else cube_world_faces)(element, parents)
        if element["type"] == "mesh":
            render_element, report = outward_mesh(element)
            winding_reports.append(report)
            parts[part].extend(mesh_world_faces(render_element, parents))
        else:
            parts[part].extend(faces)
        # Keep the original polygon fans for layout rasterization/fingerprints.
        vertices = np.vstack([p for p, _ in faces])
        reserve(vertices)
        if part != "body":
            for seconds in np.linspace(0, idle["length"], 97):
                reserve(moved(vertices, np.array(groups[part]["origin"]), animators[part], seconds))
            return  # Animated ornaments never allocate picking/collision proxies.
        # High arches, crystals, water, hanging beams and ropes are visual/clearance only.
        decorative = any(k in element["name"] for k in (
            "arch", "cryst", "amethyst", "waterfall", "eave", "shimenawa", "crane"))
        if decorative:
            return
        for points, _ in faces:
            voxels = surface_voxels(points)
            # Keep accessible bases, paths and offering rims; no high-air proxy shell.
            accessible = {v for v in voxels if 0 <= v[1] < 16}
            picking.update(accessible)
            collision.update(accessible)
            if pedestal_id is not None:
                pedestal_voxels[pedestal_id].update(accessible)

    for node in doc["outliner"]:
        walk(node, [], "body")
    count = (4, 8, 12)[tier]
    assert {n for n in groups if n.startswith("slot_")} == {f"slot_{i}" for i in range(count)}
    slots, slot_cells = [], {}
    for i in range(count):
        point = np.array(groups[f"slot_{i}"]["origin"])
        cell = np.floor((point + [8, 0, 8]) / 16).astype(int)
        assert any(cell), "A real pedestal may not replace the anchor"
        slots.append({"id": i, "position": point.tolist(), "cell": cell.tolist()})
        swept = set(pedestal_voxels[i])
        assert f"slot_{i}" in animators
        for seconds in np.linspace(0, idle["length"], 49):
            center = point + sample(animators[f"slot_{i}"], "position", seconds)
            lower, upper = center - [5.5, 4, 5.5], center + [5.5, 5, 5.5]
            swept.update(box_voxels(lower, upper))
            reserve(np.array([lower, upper]))
        slot_cells[i] = local_cells(swept)
        picking.update(swept)
    picking.update(box_voxels(np.array([-4, 0, -4]), np.array([4, 2, 4])))
    hit_cells, solid_cells = local_cells(picking), local_cells(collision)
    cells = []
    for cell, voxels in sorted(hit_cells.items()):
        candidates = [i for i in range(count) if cell in slot_cells[i]]
        assert len(candidates) <= 1, f"Offering endpoints overlap at {cell}: {candidates}"
        cells.append({"offset": cell, "slot": candidates[0] if candidates else -1,
                      "boxes": merge_boxes(voxels), "collision": merge_boxes(solid_cells.get(cell, set()))})
    for slot in slots:
        assert tuple(slot["cell"]) in hit_cells

    # The delivered minimum clearance includes circulation and ornament sweep padding.
    width, height = ((5, 4), (8, 7), (12, 10))[tier]
    start = -(width // 2)
    clearance.update(itertools.product(range(start, start + width), range(height), range(start, start + width)))
    points = np.vstack(all_bounds) / 16 + [.5, 0, .5]
    lo, hi = points.min(axis=0) - .25, points.max(axis=0) + .25
    # Active KIND_SACRIFICE keeps RitualCoreRenderer's existing 48-block FX box;
    # these bounds describe the idle model and real offerings only.
    clearance.difference_update(hit_cells)
    folder = ASSETS / "models/block" / name

    def obj(part, faces, inventory=False):
        vertices, uvs, rows = {}, {}, []
        extent = np.vstack([p for p, _ in faces])
        scale = max(80, np.ptp(extent, axis=0).max() + 16) if inventory else 16
        for points, tex in faces:
            face = []
            for point, uv in zip(points / scale + [.5, .04 if inventory else 0, .5], tex):
                vi = vertices.setdefault(tuple(np.round(point, 6)), len(vertices) + 1)
                ti = uvs.setdefault(tuple(np.round(uv / 256, 6)), len(uvs) + 1)
                face.append(f"{vi}/{ti}")
            rows.append("f " + " ".join(face))
        text = "mtllib shrine.mtl\n" + "\n".join("v %g %g %g" % p for p in vertices)
        text += "\n" + "\n".join("vt %g %g" % t for t in uvs) + "\nusemtl shrine\n" + "\n".join(rows) + "\n"
        write(folder / f"{part}.obj", text)
        target = ASSETS / f"models/item/{name}.json" if inventory else folder / f"{part}.json"
        model = {"parent": "minecraft:block/block", "loader": "neoforge:obj",
                 "model": f"gensokyou:models/block/{name}/{part}.obj", "automatic_culling": False,
                 "textures": {"particle": ATLAS, "atlas": ATLAS}}
        if inventory:
            export_inventory(name, model, text, HERE / "oyamatsumi_atlas.png", ASSETS, CHECK)
        else:
            write_json(target, model)

    write(folder / "shrine.mtl", "newmtl shrine\nKd 1 1 1\nmap_Kd #atlas\n")
    for part, faces in parts.items():
        obj(part, faces)
    obj("inventory", sum(parts.values(), []), True)
    bones = []
    for part in dict.fromkeys([*parts, *animators]):
        tracks = defaultdict(list)
        for frame in animators.get(part, {}).get("keyframes", []):
            assert frame["interpolation"] == "linear"
            tracks[frame["channel"]].append([frame["time"]] + [float(frame["data_points"][0][a]) for a in "xyz"])
        bones.append({"name": part, "pivot": groups[part]["origin"] if part != "body" else [0, 0, 0],
                      "mesh": part in parts, "tracks": dict(tracks)})
    data = {"version": 1, "id": f"gensokyou:{name}", "pattern": "gensokyou:oyamatsumi_circle",
            "level": tier, "anchor": f"gensokyou:{FAMILY}", "blockFamily": f"gensokyou:{FAMILY}", "atlas": ATLAS,
            "period": idle["length"], "slotOrder": list(range(count)), "slots": slots, "bones": bones,
            "bounds": lo.tolist() + hi.tolist(), "cells": cells, "clearance": sorted(clearance)}
    write_json(RES / f"data/gensokyou/model_rituals/{name}.json", data)
    export_selection(doc, data, ASSETS, write_json)
    print(f"T{tier} {name}/v1: slots={count} order={data['slotOrder']} idle={idle['length']}s, "
          f"faces={sum(len(v) for v in parts.values())}, "
          f"winding-flips={sum(r.reversed_faces for r in winding_reports)}, "
          f"cap-repairs={sum(r.repaired_caps for r in winding_reports)}, proxies={len(cells)}, "
          f"clearance-only={len(clearance)}, bounds={np.round(data['bounds'], 3).tolist()}")


if __name__ == "__main__":
    write(ASSETS / "textures/block/oyamatsumi_atlas.png", (HERE / "oyamatsumi_atlas.png").read_bytes())
    for tier in range(3):
        export(tier)
    # Recipes and the shared-item selector have one owner: tools/model_ritual_items.py.
    write_json(ASSETS / f"models/block/{FAMILY}/empty.json", {"textures": {"particle": ATLAS}, "elements": []})
    for role in ("", "_part", "_tray", "_pedestal"):
        write_json(ASSETS / f"blockstates/{FAMILY}{role}.json", {
            "multipart": [{"apply": {"model": f"gensokyou:block/{FAMILY}/empty"}}]})
