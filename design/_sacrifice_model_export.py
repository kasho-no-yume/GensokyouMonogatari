"""Reproducible runtime export for the four delivered resource-sacrifice models.

Source models and atlases are read-only. Authored slot IDs, including the terraced
Haniyasu order, are never inferred by sorting world coordinates. Only accessible
static surfaces allocate proxies; ornament sweeps reserve clearance instead.
"""
import argparse
import itertools
import json
from collections import defaultdict
from pathlib import Path

import numpy as np
from _bbmodel_kit import cube_world_faces, mesh_world_faces, rot_matrix_zyx
from _mesh_winding import outward_mesh
from _model_ritual_inventory import export_inventory
from _model_ritual_selection import export_selection


def sample(animator, channel, seconds):
    frames = sorted((f for f in animator.get("keyframes", []) if f["channel"] == channel), key=lambda f: f["time"])
    if not frames:
        return np.full(3, 1.0 if channel == "scale" else 0.0)
    index = 0
    a, b = frames[0], frames[-1]
    for index, (first, second) in enumerate(zip(frames, frames[1:])):
        if seconds <= second["time"]:
            a, b = first, second
            break
    else:
        if len(frames) > 1:
            index, a, b = len(frames) - 2, frames[-2], frames[-1]
    t = 0 if a["time"] == b["time"] else np.clip((seconds - a["time"]) / (b["time"] - a["time"]), 0, 1)
    av, bv = (np.array([float(f["data_points"][0][axis]) for axis in "xyz"]) for f in (a, b))
    assert a["interpolation"] in ("linear", "catmullrom") and b["interpolation"] in ("linear", "catmullrom")
    if len(frames) > 1 and (a["interpolation"] == "catmullrom" or b["interpolation"] == "catmullrom"):
        before, after = frames[max(0, index - 1)], frames[min(len(frames) - 1, index + 2)]
        p0, p3 = (np.array([float(f["data_points"][0][axis]) for axis in "xyz"]) for f in (before, after))
        return .5 * (2 * av + (-p0 + bv) * t + (2*p0 - 5*av + 4*bv - p3) * t*t
                     + (-p0 + 3*av - 3*bv + p3) * t*t*t)
    return av + (bv - av) * t


def moved(points, pivot, animator, seconds):
    return ((points - pivot) * sample(animator, "scale", seconds)) @ rot_matrix_zyx(
        *sample(animator, "rotation", seconds)).T + pivot + sample(animator, "position", seconds)


def box_voxels(lower, upper):
    lo = np.floor((lower + [8, 0, 8]) / 2 + .00001).astype(int)
    hi = np.maximum(lo + 1, np.ceil((upper + [8, 0, 8]) / 2 - .00001).astype(int))
    return itertools.product(*(range(a, b) for a, b in zip(lo, hi)))


def surface_voxels(points):
    """Rasterize triangles rather than filling the AABB of an arch or a tree."""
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


class Exporter:
    first_tier = 0
    tiers = None
    all_clips = False

    def __init__(self, here, stem, family, pattern, slot_counts, clearance_sizes, check):
        self.here, self.stem, self.family, self.pattern = here, stem, family, pattern
        self.slot_counts, self.clearance_sizes, self.check = slot_counts, clearance_sizes, check
        self.levels = self.tiers or tuple(range(self.first_tier, self.first_tier + len(slot_counts)))
        self.res = here.parents[1] / "src/main/resources"
        self.assets = self.res / "assets/gensokyou"
        self.atlas = f"gensokyou:block/{stem}_atlas"

    def write(self, path, content):
        data = content if isinstance(content, bytes) else content.encode("utf-8")
        if self.check:
            # Git may check text assets out with native CRLF; binary atlases stay exact.
            actual = path.read_bytes() if isinstance(content, bytes) else path.read_text(encoding="utf-8")
            assert actual == content, f"Stale asset: {path}"
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)

    def json(self, path, value):
        self.write(path, json.dumps(value, ensure_ascii=False, separators=(",", ":"), default=int) + "\n")

    def source_document(self, tier):
        return json.loads((self.here / f"{self.stem}_tier_{tier}.bbmodel").read_text(encoding="utf-8"))

    @staticmethod
    def render_mesh(element):
        """Render-only repairs; layout sampling continues to use the source mesh."""
        return outward_mesh(element)

    def interactive(self, element):
        return not any(k in element["name"] for k in (
            "arch", "crown", "canopy", "roof", "eave", "shimenawa", "rope", "bloom", "glow_ring"))

    def offering_owner(self, element, pedestal_id):
        return pedestal_id

    def interaction_voxels(self, element, faces):
        return {v for points, _ in faces for v in surface_voxels(points) if 0 <= v[1] < 24}

    def add_layout_voxels(self, tier, picking, collision, clearance):
        """Hook for model-specific walkable support or other authored occupancy."""

    def slot_cell(self, tier, slot, point):
        return np.floor((point + [8, 0, 8]) / 16).astype(int)

    def inventory_faces(self, parts, groups, animators):
        return sum(parts.values(), [])

    def export(self, tier):
        name = self.family + (f"_t{tier}" if tier != self.first_tier else "")
        doc = self.source_document(tier)
        elements = {e["uuid"]: e for e in doc["elements"]}
        clips = {clip["name"]: clip for clip in doc["animations"]}
        assert "idle" in clips and (self.all_clips or len(clips) == 1)
        if not self.all_clips:
            clips = {"idle": clips["idle"]}
        idle = clips["idle"]
        animators = {state: {a["name"]: a for a in clip["animators"].values()}
                     for state, clip in clips.items()}
        animated = set().union(*(state_animators.keys() for state_animators in animators.values()))
        groups, parts = {}, defaultdict(list)
        picking, collision, clearance = set(), set(), set()
        pedestal_voxels, all_bounds = defaultdict(set), []
        winding_reports = []

        def reserve(points):
            all_bounds.append(points)
            lo = np.floor((points.min(axis=0) + [8, 0, 8]) / 16).astype(int)
            hi = np.floor((points.max(axis=0) + [8, 0, 8]) / 16).astype(int)
            clearance.update(itertools.product(*(range(a, b + 1) for a, b in zip(lo, hi))))

        def walk(node, parents, part, pedestal_id=None):
            if isinstance(node, dict):
                assert node["name"] not in groups, f"Duplicate bone: {node['name']}"
                groups[node["name"]] = node
                if node["name"] in animated:
                    assert part == "body", "Nested animation requires a hierarchical exporter"
                    assert node in doc["outliner"], "Animated locators must be root bones"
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
                render_element, report = self.render_mesh(element)
                winding_reports.append(report)
                parts[part].extend(mesh_world_faces(render_element, parents))
            else:
                parts[part].extend(faces)
            # Keep the original polygon fans for layout rasterization/fingerprints.
            vertices = np.vstack([p for p, _ in faces])
            reserve(vertices)
            if part != "body":
                for state, clip in clips.items():
                    animator = animators[state].get(part, {})
                    for seconds in np.linspace(0, clip["length"], 97):
                        reserve(moved(vertices, np.array(groups[part]["origin"]), animator, seconds))
                return
            # High crowns, vine/wave arches, hanging decoration and roofs are not solid walls.
            if not self.interactive(element):
                return
            owner = self.offering_owner(element, pedestal_id)
            accessible = self.interaction_voxels(element, faces)
            picking.update(accessible)
            collision.update(accessible)
            if owner is not None:
                pedestal_voxels[owner].update(accessible)

        for node in doc["outliner"]:
            walk(node, [], "body")
        count = self.slot_counts[self.levels.index(tier)]
        assert {n for n in groups if n.startswith("slot_")} == {f"slot_{i}" for i in range(count)}
        slots, slot_cells = [], {}
        for i in range(count):
            point = np.array(groups[f"slot_{i}"]["origin"])
            cell = self.slot_cell(tier, i, point)
            assert any(cell), "A pedestal may not replace the anchor"
            slots.append({"id": i, "position": point.tolist(), "cell": cell.tolist()})
            swept = set(pedestal_voxels[i])
            assert all(f"slot_{i}" in state_animators for state_animators in animators.values())
            for state, clip in clips.items():
                animator = animators[state].get(f"slot_{i}")
                assert animator is not None, f"{name}/{state} is missing slot_{i} locator"
                for seconds in np.linspace(0, clip["length"], 49):
                    center = point + sample(animator, "position", seconds)
                    lower, upper = center - [5.5, 4, 5.5], center + [5.5, 5, 5.5]
                    swept.update(box_voxels(lower, upper))
                    reserve(np.array([lower, upper]))
            slot_cells[i] = local_cells(swept)
            picking.update(swept)
        picking.update(box_voxels(np.array([-4, 0, -4]), np.array([4, 2, 4])))
        self.add_layout_voxels(tier, picking, collision, clearance)
        hit_cells, solid_cells = local_cells(picking), local_cells(collision)
        cells = []
        for cell, voxels in sorted(hit_cells.items()):
            candidates = [i for i in range(count) if cell in slot_cells[i]]
            owner = next((s["id"] for s in slots if tuple(s["cell"]) == cell), -1)
            value = {"offset": cell, "slot": owner if owner >= 0 else (candidates[0] if len(candidates) == 1 else -1),
                     "boxes": merge_boxes(voxels), "collision": merge_boxes(solid_cells.get(cell, set()))}
            if len(candidates) > 1:
                claimed = set()
                for i in candidates:
                    region = slot_cells[i][cell]
                    assert not claimed.intersection(region), f"Physically overlapping offerings: {cell}/{candidates}"
                    claimed.update(region)
                value["offeringHits"] = [{"slot": i, "boxes": merge_boxes(slot_cells[i][cell])} for i in candidates]
            cells.append(value)
        assert len({tuple(s["cell"]) for s in slots}) == count
        for slot in slots:
            assert tuple(slot["cell"]) in hit_cells
            own_cell = next(c for c in cells if tuple(c["offset"]) == tuple(slot["cell"]))
            assert own_cell["slot"] == slot["id"], "A real pedestal cannot also serve a different offering"
        width, depth, height = self.clearance_sizes[self.levels.index(tier)]
        clearance.update(itertools.product(range(-(width // 2), -(width // 2) + width), range(height),
                                           range(-(depth // 2), -(depth // 2) + depth)))
        points = np.vstack(all_bounds) / 16 + [.5, 0, .5]
        lo, hi = points.min(axis=0) - .25, points.max(axis=0) + .25
        clearance.difference_update(hit_cells)
        folder = self.assets / "models/block" / name

        def obj(part, faces, inventory=False):
            vertices, uvs, rows = {}, {}, []
            extent = np.vstack([p for p, _ in faces])
            scale = max(80, np.ptp(extent, axis=0).max() + 16) if inventory else 16
            for face_points, tex in faces:
                face = []
                for point, uv in zip(face_points / scale + [.5, .04 if inventory else 0, .5], tex):
                    vi = vertices.setdefault(tuple(np.round(point, 6)), len(vertices) + 1)
                    ti = uvs.setdefault(tuple(np.round(uv / 256, 6)), len(uvs) + 1)
                    face.append(f"{vi}/{ti}")
                rows.append("f " + " ".join(face))
            text = "mtllib ritual.mtl\n" + "\n".join("v %g %g %g" % p for p in vertices)
            text += "\n" + "\n".join("vt %g %g" % t for t in uvs) + "\nusemtl ritual\n" + "\n".join(rows) + "\n"
            self.write(folder / f"{part}.obj", text)
            target = self.assets / f"models/item/{name}.json" if inventory else folder / f"{part}.json"
            model = {"parent": "minecraft:block/block", "loader": "neoforge:obj",
                     "model": f"gensokyou:models/block/{name}/{part}.obj", "automatic_culling": False,
                     "textures": {"particle": self.atlas, "atlas": self.atlas}}
            if inventory:
                export_inventory(name, model, text, self.here / f"{self.stem}_atlas.png", self.assets,
                                 self.check, writer=self.write)
            else:
                self.json(target, model)

        self.write(folder / "ritual.mtl", "newmtl ritual\nKd 1 1 1\nmap_Kd #atlas\n")
        for part, faces in parts.items():
            obj(part, faces)
        obj("inventory", self.inventory_faces(parts, groups, animators["idle"]), True)

        def bones(state):
            clip = clips[state]
            state_animators = animators[state]
            result = []
            for part in dict.fromkeys([*parts, *state_animators]):
                tracks = defaultdict(list)
                animator = state_animators.get(part, {})
                for channel in dict.fromkeys(f["channel"] for f in animator.get("keyframes", [])):
                    frames = [f for f in animator["keyframes"] if f["channel"] == channel]
                    # Runtime tracks are linear. Bake authored smooth curves at 20 Hz,
                    # including every original key, rather than silently dropping interpolation.
                    times = {f["time"] for f in frames}
                    if any(f["interpolation"] == "catmullrom" for f in frames):
                        times.update(np.linspace(0, clip["length"],
                                                 round(clip["length"] * 20) + 1).tolist())
                    tracks[channel] = [[float(t)] + sample(animator, channel, t).tolist()
                                       for t in sorted(times)]
                result.append({"name": part,
                               "pivot": groups[part]["origin"] if part != "body" else [0, 0, 0],
                               "mesh": part in parts, "tracks": dict(tracks)})
            return result
        data = {"version": 1, "id": f"gensokyou:{name}", "pattern": f"gensokyou:{self.pattern}",
                 "level": tier, "anchor": f"gensokyou:{self.family}", "blockFamily": f"gensokyou:{self.family}",
                 "atlas": self.atlas, "period": idle["length"], "slotOrder": list(range(count)), "slots": slots,
                 "bones": bones("idle")}
        if len(clips) > 1:
            data["animations"] = {state: {"period": clip["length"], "bones": bones(state)}
                                  for state, clip in clips.items() if state != "idle"}
        data.update({"bounds": lo.tolist() + hi.tolist(), "cells": cells,
                     "clearance": sorted(clearance)})
        self.json(self.res / f"data/gensokyou/model_rituals/{name}.json", data)
        export_selection(doc, data, self.assets, self.json)
        print(f"{name}/v1: slots={count} order={data['slotOrder']} idle={idle['length']}s "
              f"faces={sum(len(v) for v in parts.values())} "
              f"winding-flips={sum(r.reversed_faces for r in winding_reports)} "
              f"cap-repairs={sum(r.repaired_caps for r in winding_reports)} "
              f"proxies={len(cells)} clearance={len(clearance)} "
              f"bounds={np.round(data['bounds'], 3).tolist()}")

    def run(self):
        self.write(self.assets / f"textures/block/{self.stem}_atlas.png", (self.here / f"{self.stem}_atlas.png").read_bytes())
        for tier in self.levels:
            self.export(tier)
        self.json(self.assets / f"models/block/{self.family}/empty.json", {"textures": {"particle": self.atlas}, "elements": []})
        for role in ("", "_part", "_tray", "_pedestal"):
            self.json(self.assets / f"blockstates/{self.family}{role}.json", {
                "multipart": [{"apply": {"model": f"gensokyou:block/{self.family}/empty"}}]})


def main(source, stem, family, pattern, slot_counts, clearance_sizes, exporter_type=Exporter):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Compare every generated asset byte-for-byte without writing")
    args = parser.parse_args()
    exporter_type(Path(source).resolve().parent, stem, family, pattern, slot_counts, clearance_sizes, args.check).run()
