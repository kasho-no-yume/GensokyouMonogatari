"""Reproducibly export the authored Reiyoku T1-T5 models to runtime layouts."""
import argparse
import itertools
import json
import sys
from collections import defaultdict
from pathlib import Path

import numpy as np
from PIL import Image

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE.parent))

from _bbmodel_kit import cube_world_faces, mesh_world_faces, rot_matrix_zyx  # noqa: E402
from _mesh_winding import outward_mesh  # noqa: E402
from _model_ritual_inventory import export_inventory  # noqa: E402
from _sacrifice_model_export import box_voxels, local_cells, merge_boxes, moved, sample, surface_voxels  # noqa: E402

RES = ROOT / "src/main/resources"
ASSETS = RES / "assets/gensokyou"
ATLAS = "gensokyou:block/reiyoku_circle_atlas"
TIERS = (1, 2, 3, 4, 5)
CHECK = False


def write(path, content):
    data = content if isinstance(content, bytes) else content.encode("utf-8")
    if CHECK:
        actual = path.read_bytes() if isinstance(content, bytes) else path.read_text(encoding="utf-8")
        expected = data if isinstance(content, bytes) else content
        assert actual == expected, f"Stale asset: {path}"
    else:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)


def write_json(path, value):
    write(path, json.dumps(value, ensure_ascii=False, separators=(",", ":")) + "\n")


def runtime_atlas():
    """Keep the authored atlas intact; soften only its two water swatches in runtime output."""
    image = Image.open(HERE / "reiyoku_circle_atlas.png").convert("RGBA")
    alpha = image.getchannel("A")
    for x0, x1, opacity in ((0, 64, 178), (64, 128, 210)):
        tile_alpha = alpha.crop((x0, 128, x1, 192)).point(lambda value: value * opacity // 255)
        alpha.paste(tile_alpha, (x0, 128))
    image.putalpha(alpha)
    from io import BytesIO
    output = BytesIO()
    image.save(output, format="PNG", optimize=False)
    return output.getvalue()


def export(tier):
    name = "reiyoku_circle" if tier == 1 else f"reiyoku_circle_t{tier}"
    source = HERE / f"reiyoku_circle_tier_{tier}.bbmodel"
    doc = json.loads(source.read_text(encoding="utf-8"))
    assert len(doc["animations"]) == 1 and doc["animations"][0]["name"] == "idle"
    idle = doc["animations"][0]
    animators = {animator["name"]: animator for animator in idle["animators"].values()}
    elements = {element["uuid"]: element for element in doc["elements"]}
    groups, parts = {}, defaultdict(list)
    picking, collision, clearance, all_bounds = set(), set(), set(), []
    winding = []

    def reserve(points):
        points = np.asarray(points, dtype=float)
        all_bounds.append(points)
        lo = np.floor((points.min(axis=0) + [8, 0, 8]) / 16).astype(int)
        hi = np.floor((points.max(axis=0) + [8, 0, 8]) / 16).astype(int)
        clearance.update(itertools.product(*(range(a, b + 1) for a, b in zip(lo, hi))))

    def walk(node, parents, part, area):
        if isinstance(node, dict):
            groups[node["name"]] = node
            if not parents:
                area = node["name"]
            if node["name"] in animators:
                assert part == "body" and not parents, "Animated groups must be root bones"
                part = node["name"]
            elif area == "visual_water":
                part = "visual_water"
            for child in node["children"]:
                walk(child, parents + [node], part, area)
            return

        element = elements[node]
        if element["name"].startswith("preview_item_"):
            return
        faces_fn = mesh_world_faces if element["type"] == "mesh" else cube_world_faces
        raw_faces = faces_fn(element, parents)
        if element["type"] == "mesh":
            render_element, report = outward_mesh(element)
            winding.append(report)
            parts[part].extend(mesh_world_faces(render_element, parents))
        else:
            parts[part].extend(raw_faces)

        vertices = np.vstack([points for points, _ in raw_faces])
        reserve(vertices)
        if part != "body":
            animator = animators.get(part, {})
            pivot = np.asarray(groups[part]["origin"], dtype=float)
            for seconds in np.linspace(0, idle["length"], 97):
                reserve(moved(vertices, pivot, animator, seconds))
            return

        # The group is visual-only. It has a translucent mesh but never creates a proxy.
        if area == "visual_water" or any(token in element["name"] for token in
                ("arch", "crown", "canopy", "roof", "eave", "shimenawa", "rope", "bloom", "glow_ring")):
            return
        exposed = {voxel for points, _ in raw_faces for voxel in surface_voxels(points)}
        picking.update(exposed)
        collision.update(exposed)

    for node in doc["outliner"]:
        walk(node, [], "body", "")

    # Preserve the delivered walkable bath: model rims and low ornaments may still
    # exist visually, but no proxy above the floor may occupy the fixed r<=3 zone.
    def in_bath_ceiling(voxel):
        x, y, z = (int(value // 8) for value in voxel)
        return y > 0 and x * x + z * z <= 9

    picking = {voxel for voxel in picking if not in_bath_ceiling(voxel)}
    collision = {voxel for voxel in collision if not in_bath_ceiling(voxel)}
    # The center remains targetable, while its collision is only the thin bath-floor
    # support. This keeps the core operable without putting a full-height pillar in
    # the player's standing column.
    collision = {voxel for voxel in collision
                 if voxel[1] < 2 or (voxel[0] // 8, voxel[2] // 8) != (0, 0)}

    # Keep the center cell targetable even when the authored collar has only a thin top face.
    picking.update(box_voxels(np.array([-4, 0, -4]), np.array([4, 16, 4])))
    hit_cells, solid_cells = local_cells(picking), local_cells(collision)
    cells = []
    for cell, voxels in sorted(hit_cells.items()):
        cells.append({"offset": cell, "slot": -1, "boxes": merge_boxes(voxels),
                      "collision": merge_boxes(solid_cells.get(cell, set()))})
    assert not any(y > 0 and x*x + z*z <= 9 for x, y, z in hit_cells), \
        f"T{tier}: model proxy blocks the fixed bath ceiling"
    for x in range(-3, 4):
        for z in range(-3, 4):
            if x*x + z*z > 9:
                continue
            assert (x, 0, z) in solid_cells, f"T{tier}: missing walkable floor at {(x, z)}"
    assert all(voxel[1] < 2 for voxel in solid_cells.get((0, 0, 0), set())), \
        f"T{tier}: anchor collision rises above the floor support"
    clearance.difference_update(hit_cells)

    folder = ASSETS / "models/block" / name

    def obj(part, faces, inventory=False):
        vertices, uvs, rows = {}, {}, []
        extent = np.vstack([points for points, _ in faces])
        scale = max(80, np.ptp(extent, axis=0).max() + 16) if inventory else 16
        for points, texture in faces:
            face = []
            for point, uv in zip(points / scale + [.5, .04 if inventory else 0, .5], texture):
                vertex = vertices.setdefault(tuple(np.round(point, 6)), len(vertices) + 1)
                texcoord = uvs.setdefault(tuple(np.round(uv / 256, 6)), len(uvs) + 1)
                face.append(f"{vertex}/{texcoord}")
            rows.append("f " + " ".join(face))
        text = "mtllib reiyoku_circle.mtl\n" + "\n".join("v %g %g %g" % p for p in vertices)
        text += "\n" + "\n".join("vt %g %g" % uv for uv in uvs)
        text += "\nusemtl reiyoku_circle\n" + "\n".join(rows) + "\n"
        write(folder / f"{part}.obj", text)
        target = ASSETS / f"models/item/{name}.json" if inventory else folder / f"{part}.json"
        model = {"parent": "minecraft:block/block", "loader": "neoforge:obj",
                 "model": f"gensokyou:models/block/{name}/{part}.obj", "automatic_culling": False,
                 "textures": {"particle": ATLAS, "atlas": ATLAS}}
        if inventory:
            export_inventory(name, model, text, runtime_atlas(), ASSETS, CHECK)
        else:
            write_json(target, model)

    write(folder / "reiyoku_circle.mtl", "newmtl reiyoku_circle\nKd 1 1 1\nmap_Kd #atlas\n")
    for part, faces in parts.items():
        obj(part, faces)
    obj("inventory", sum(parts.values(), []), True)

    bones = []
    for part in dict.fromkeys([*parts, *animators]):
        animator = animators.get(part, {})
        tracks = {}
        for channel in dict.fromkeys(frame["channel"] for frame in animator.get("keyframes", [])):
            frames = [frame for frame in animator["keyframes"] if frame["channel"] == channel]
            times = {float(frame["time"]) for frame in frames}
            if any(frame.get("interpolation") == "catmullrom" for frame in frames):
                times.update(float(time) for time in np.linspace(0, idle["length"], round(idle["length"] * 20) + 1))
            tracks[channel] = [[float(time), *sample(animator, channel, time).tolist()] for time in sorted(times)]
        bones.append({"name": part, "pivot": groups[part]["origin"] if part != "body" else [0, 0, 0],
                      "mesh": part in parts, "tracks": tracks})

    points = np.vstack(all_bounds) / 16 + [.5, 0, .5]
    lower, upper = points.min(axis=0) - .25, points.max(axis=0) + .25
    layout = {"version": 1, "id": f"gensokyou:{name}", "pattern": "gensokyou:reiyoku_circle",
              "level": tier, "anchor": "gensokyou:reiyoku_circle", "blockFamily": "gensokyou:reiyoku_circle",
              "atlas": ATLAS, "period": idle["length"], "slotOrder": [], "slots": [], "bones": bones,
              "bounds": lower.tolist() + upper.tolist(), "cells": cells, "clearance": sorted(clearance)}
    write_json(RES / f"data/gensokyou/model_rituals/{name}.json", layout)
    print(f"T{tier}: slots=0 clips=idle/{idle['length']}s meshes={len(parts)} faces={sum(map(len, parts.values()))} "
          f"winding-flips={sum(report.reversed_faces for report in winding)} "
          f"proxies={len(cells)} clearance={len(clearance)} "
          f"bounds={np.round(lower, 3).tolist()}..{np.round(upper, 3).tolist()}")


def main():
    global CHECK
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Compare generated assets without writing")
    CHECK = parser.parse_args().check
    write(ASSETS / "textures/block/reiyoku_circle_atlas.png", runtime_atlas())
    for tier in TIERS:
        export(tier)
    write_json(ASSETS / "models/block/reiyoku_circle/empty.json", {"textures": {"particle": ATLAS}, "elements": []})
    for role in ("", "_part", "_tray", "_pedestal"):
        write_json(ASSETS / f"blockstates/reiyoku_circle{role}.json", {
            "multipart": [{"apply": {"model": "gensokyou:block/reiyoku_circle/empty"}}]})


if __name__ == "__main__":
    main()
