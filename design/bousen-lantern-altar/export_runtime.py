"""Export Bousen's authored altar meshes, layouts and dual animation clips."""
import argparse
import itertools
import json
import sys
from collections import defaultdict
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE.parent))

from _bbmodel_kit import ModelBuilder, cube_world_faces, mesh_world_faces
from _mesh_winding import outward_mesh
from _model_ritual_inventory import export_inventory
from _model_ritual_selection import export_selection
from _sacrifice_model_export import box_voxels, local_cells, merge_boxes, moved, sample, surface_voxels

TIERS = (1, 2, 3)
SLOT_COUNTS = {1: 16, 2: 32, 3: 64}
ATLAS = "gensokyou:block/bousen_circle_atlas"
RES = ROOT / "src/main/resources"
ASSETS = RES / "assets/gensokyou"
CHECK = False


def write(path, content):
    data = content if isinstance(content, bytes) else content.encode("utf-8")
    if CHECK:
        actual = path.read_bytes() if isinstance(content, bytes) else path.read_text(encoding="utf-8")
        assert path.is_file() and actual == content, f"Stale asset: {path}"
    else:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)


def write_json(path, value):
    write(path, json.dumps(value, ensure_ascii=False, separators=(",", ":")) + "\n")


def runtime_track(animator, channel, period):
    frames = sorted((frame for frame in animator.get("keyframes", []) if frame["channel"] == channel),
                    key=lambda frame: frame["time"])
    if not frames:
        return []
    times = {float(frame["time"]) for frame in frames}
    if any(frame.get("interpolation") == "catmullrom" for frame in frames):
        times.update(float(t) for t in np.linspace(0, period, round(period * 20) + 1))
    if frames[0]["time"] > 0:
        times.add(0.0)
    if frames[-1]["time"] < period:
        times.add(float(period))
    return [[float(t), *[float(value) for value in sample(animator, channel, t)]] for t in sorted(times)]


def pedestal_layout_faces(element, parents, faces):
    """Keep the published v1 interaction profile separate from redesigned stonework."""
    name = element["name"]
    if name.endswith("_foot_top"):
        return []
    if not name.endswith(("_foot_base", "_shaft")):
        return faces
    proxy = ModelBuilder("bousen_v1_collision", "bousen_circle", {"stone": (0, 0, 16, 16)})
    cx, cy, cz = element["origin"]
    if name.endswith("_foot_base"):
        legacy = proxy.cube(name, (cx, cy + 1, cz), (13.6, 4.0, 13.6), "stone")
        return cube_world_faces(legacy, parents)
    legacy = proxy.profile_mesh(name, (cx, cy, cz), sides=8,
                                rings=[(0.0, 5.2), (2.0, 4.2), (6.5, 4.2), (8.5, 5.8)],
                                materials=["stone"] * 3, caps=("stone", None))
    return mesh_world_faces(outward_mesh(legacy)[0], parents)


def export(tier):
    name = "bousen_circle" if tier == 1 else f"bousen_circle_t{tier}"
    source = HERE / f"bousen_circle_tier_{tier}.bbmodel"
    doc = json.loads(source.read_text(encoding="utf-8"))
    stats = json.loads((HERE / "stats.json").read_text(encoding="utf-8"))[f"tier_{tier}"]
    elements = {element["uuid"]: element for element in doc["elements"]}
    animations = {animation["name"]: animation for animation in doc["animations"]}
    assert set(animations) == {"idle", "active"}, f"T{tier} must have idle and active clips"
    animators = {state: {animator["name"]: animator for animator in animation["animators"].values()}
                 for state, animation in animations.items()}
    animated = set().union(*(entry.keys() for entry in animators.values()))
    groups, parts = {}, defaultdict(list)
    picking, collision, clearance = set(), set(), set()
    winding_reports = []
    all_bounds = []

    def reserve(points):
        all_bounds.append(points)
        lower = np.floor((points.min(axis=0) + [8, 0, 8]) / 16).astype(int)
        upper = np.floor((points.max(axis=0) + [8, 0, 8]) / 16).astype(int)
        clearance.update(itertools.product(*(range(a, b + 1) for a, b in zip(lower, upper))))

    def walk(node, parents, part, area):
        if isinstance(node, dict):
            groups[node["name"]] = node
            if not parents:
                area = node["name"]
            if node["name"] in animated:
                assert part == "body", "Nested animated transforms require a hierarchical exporter"
                assert not parents, f"Animated bone {node['name']} must be a root group"
                part = node["name"]
            for child in node["children"]:
                walk(child, parents + [node], part, area)
            return

        element = elements[node]
        if element["name"].startswith("preview_item_"):
            return
        raw_faces = (mesh_world_faces if element["type"] == "mesh" else cube_world_faces)(element, parents)
        if element["type"] == "mesh":
            render_element, report = outward_mesh(element)
            winding_reports.append(report)
            parts[part].extend(mesh_world_faces(render_element, parents))
        else:
            parts[part].extend(raw_faces)
        vertices = np.vstack([points for points, _ in raw_faces])
        reserve(vertices)
        if part != "body":
            pivot = np.array(groups[part]["origin"], dtype=float)
            for state, animation in animations.items():
                animator = animators[state].get(part, {})
                for seconds in np.linspace(0, animation["length"], 97):
                    reserve(moved(vertices, pivot, animator, seconds))
            return

        walkable = area in ("static_base", "front_walkway", "core_pedestal") or area.startswith("candle_pedestal_")
        if not walkable:
            return
        layout_faces = (pedestal_layout_faces(element, parents, raw_faces)
                        if area.startswith("candle_pedestal_") else raw_faces)
        exposed = {voxel for points, _ in layout_faces for voxel in surface_voxels(points)}
        picking.update(exposed)
        collision.update(exposed)

    for node in doc["outliner"]:
        walk(node, [], "body", "")

    slot_ids = list(range(SLOT_COUNTS[tier]))
    slot_groups = {group for group in groups if group.startswith("slot_")}
    assert slot_groups == {f"slot_{slot}" for slot in slot_ids}, f"T{tier} has unexpected slot locators"
    specs = stats["pedestal_grid_specs"]
    assert len(specs) == SLOT_COUNTS[tier]
    slots, host_cells = [], set()
    for spec in specs:
        slot_id = int(spec["slot"].removeprefix("slot_"))
        assert slot_id in slot_ids
        bx, top_y, bz = int(spec["bx"]), int(spec["top_y_blocks"]), int(spec["bz"])
        point = np.array(groups[f"slot_{slot_id}"]["origin"], dtype=float)
        assert np.allclose(point, [bx * 16, top_y * 16, bz * 16]), f"slot_{slot_id} locator disagrees with host grid"
        # A real candle is placed at (bx,H,bz); the model pedestal proxy occupies the support cell below it.
        cell = [bx, top_y - 1, bz]
        host = (bx, top_y, bz)
        host_cells.add(host)
        slots.append({"id": slot_id, "position": point.tolist(), "cell": cell})
        for state, animation in animations.items():
            animator = animators[state].get(f"slot_{slot_id}", {})
            for seconds in np.linspace(0, animation["length"], 25):
                center = point + sample(animator, "position", seconds)
                lower, upper = center - [5.5, 4, 5.5], center + [5.5, 7, 5.5]
                reserve(np.array([lower, upper]))

    # Keep the real candle cell open and unconstrained, but give its support block a top face
    # in the final 1/8-block slice so vanilla CandleItem support checks see a sturdy surface.
    picking = {v for v in picking if (v[0] // 8, v[1] // 8, v[2] // 8) not in host_cells}
    collision = {v for v in collision if (v[0] // 8, v[1] // 8, v[2] // 8) not in host_cells}
    for slot in slots:
        x, y, z = slot["cell"]
        top = {(x * 8 + ix, y * 8 + 7, z * 8 + iz) for ix in range(8) for iz in range(8)}
        picking.update(top)
        collision.update(top)

    # The core remains clickable even when the surrounding plinth is visual-only in a future revision.
    picking.update(box_voxels(np.array([-6, 0, -6]), np.array([6, 16, 6])))
    hit_cells, solid_cells = local_cells(picking), local_cells(collision)
    slot_by_cell = {tuple(slot["cell"]): slot["id"] for slot in slots}
    cells = []
    for cell, voxels in sorted(hit_cells.items()):
        owner = slot_by_cell.get(cell, -1)
        item = {"offset": cell, "slot": owner, "boxes": merge_boxes(voxels),
                "collision": merge_boxes(solid_cells.get(cell, set()))}
        cells.append(item)
    assert len(slot_by_cell) == SLOT_COUNTS[tier]
    for slot in slots:
        cell = tuple(slot["cell"])
        assert cell in hit_cells, f"T{tier}: support cell missing for slot {slot['id']}"
        assert next(item for item in cells if tuple(item["offset"]) == cell)["slot"] == slot["id"]
    assert not host_cells.intersection(hit_cells), f"T{tier}: a proxy blocks a real candle cell"
    clearance.difference_update(hit_cells)
    clearance.difference_update(host_cells)

    folder = ASSETS / "models/block" / name

    def obj(part, faces, inventory=False):
        vertices, uvs, rows = {}, {}, []
        extent = np.vstack([points for points, _ in faces])
        scale = max(80, np.ptp(extent, axis=0).max() + 16) if inventory else 16
        for points, texture in faces:
            face = []
            for point, uv in zip(points / scale + [.5, .04 if inventory else 0, .5], texture):
                vertex_id = vertices.setdefault(tuple(np.round(point, 6)), len(vertices) + 1)
                uv_id = uvs.setdefault(tuple(np.round(uv / 256, 6)), len(uvs) + 1)
                face.append(f"{vertex_id}/{uv_id}")
            rows.append("f " + " ".join(face))
        text = "mtllib bousen_circle.mtl\n" + "\n".join("v %g %g %g" % point for point in vertices)
        text += "\n" + "\n".join("vt %g %g" % uv for uv in uvs)
        text += "\nusemtl bousen_circle\n" + "\n".join(rows) + "\n"
        write(folder / f"{part}.obj", text)
        target = ASSETS / f"models/item/{name}.json" if inventory else folder / f"{part}.json"
        model = {"parent": "minecraft:block/block", "loader": "neoforge:obj",
                 "model": f"gensokyou:models/block/{name}/{part}.obj", "automatic_culling": False,
                 "textures": {"particle": ATLAS, "atlas": ATLAS}}
        if inventory:
            export_inventory(name, model, text, HERE / "bousen_circle_atlas.png", ASSETS, CHECK)
        else:
            write_json(target, model)

    write(folder / "bousen_circle.mtl", "newmtl bousen_circle\nKd 1 1 1\nmap_Kd #atlas\n")
    for part, faces in parts.items():
        obj(part, faces)
    obj("inventory", sum(parts.values(), []), True)

    def bones(state):
        period = animations[state]["length"]
        state_animators = animators[state]
        result = []
        for part in dict.fromkeys([*parts, *state_animators, *(f"slot_{slot}" for slot in slot_ids)]):
            animator = state_animators.get(part, {})
            tracks = {channel: track for channel in ("position", "rotation", "scale")
                      if (track := runtime_track(animator, channel, period))}
            result.append({"name": part, "pivot": groups[part]["origin"] if part != "body" else [0, 0, 0],
                           "mesh": part in parts, "tracks": tracks})
        return result

    points = np.vstack(all_bounds) / 16 + [.5, 0, .5]
    lower, upper = points.min(axis=0) - .25, points.max(axis=0) + .25
    layout = {"version": 1, "id": f"gensokyou:{name}", "pattern": "gensokyou:bousen_circle",
              "level": tier, "anchor": "gensokyou:bousen_circle", "blockFamily": "gensokyou:bousen_circle",
              "atlas": ATLAS, "period": animations["idle"]["length"], "slotOrder": slot_ids, "slots": slots,
              "bones": bones("idle"),
              "animations": {"active": {"period": animations["active"]["length"], "bones": bones("active")}},
              "bounds": lower.tolist() + upper.tolist(), "cells": cells, "clearance": sorted(clearance)}
    write_json(RES / f"data/gensokyou/model_rituals/{name}.json", layout)
    export_selection(doc, layout, ASSETS, write_json)
    print(f"T{tier}: slots={len(slots)} order={slot_ids[0]}..{slot_ids[-1]}, clips=idle/active, "
          f"faces={sum(len(value) for value in parts.values())}, "
          f"winding-flips={sum(report.reversed_faces for report in winding_reports)}, "
          f"proxies={len(cells)} clearance={len(clearance)} bounds={np.round(lower, 3).tolist()}..{np.round(upper, 3).tolist()}")


def main():
    global CHECK
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Compare generated assets without writing")
    CHECK = parser.parse_args().check
    write(ASSETS / "textures/block/bousen_circle_atlas.png", (HERE / "bousen_circle_atlas.png").read_bytes())
    for tier in TIERS:
        export(tier)
    empty = {"multipart": [{"apply": {"model": "gensokyou:block/bousen_circle/empty"}}]}
    write_json(ASSETS / "models/block/bousen_circle/empty.json", {"textures": {"particle": ATLAS}, "elements": []})
    for role in ("", "_part", "_tray", "_pedestal"):
        write_json(ASSETS / f"blockstates/bousen_circle{role}.json", empty)


if __name__ == "__main__":
    main()
