"""Export the delivered Seii T1/T3/T5 models without changing their source assets.

Flatten each static *_axis parent into the absolute runtime rotation track. Meshes
remain in their neutral basis, so the authored tilt is applied exactly once.
"""
import copy
import json
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _bbmodel_kit import rot_matrix_zyx
from _model_ritual_selection import pedestal_geometry
from _sacrifice_model_export import Exporter, box_voxels, main, moved, sample, surface_voxels


def euler_zyx(matrix):
    """Angles for the runtime's Rz * Ry * Rx convention, away from gimbal lock."""
    y = math.asin(float(np.clip(-matrix[2, 0], -1, 1)))
    assert abs(math.cos(y)) > 1e-6, "Static-axis composition needs a nonsingular Euler basis"
    return np.array([math.atan2(matrix[2, 1], matrix[2, 2]), y,
                     math.atan2(matrix[1, 0], matrix[0, 0])])


def flatten_axes(source):
    doc = copy.deepcopy(source)
    idle = doc["animations"][0]
    animators = {animator["name"]: animator for animator in idle["animators"].values()}
    roots = []
    for node in doc["outliner"]:
        if not isinstance(node, dict) or not node["name"].endswith("_axis"):
            roots.append(node)
            continue
        assert len(node["children"]) == 1
        bone = node["children"][0]
        assert bone["name"].endswith("_spin") and bone["origin"] == node["origin"]
        animator = animators[bone["name"]]
        assert all(frame["channel"] == "rotation" for frame in animator["keyframes"])
        parent = rot_matrix_zyx(*node["rotation"])
        if np.any(node["rotation"]):
            original = copy.deepcopy(animator)
            times = sorted({*np.linspace(0, idle["length"], round(idle["length"] * 20) + 1),
                            *(frame["time"] for frame in original["keyframes"])})
            angles = np.unwrap(np.array([euler_zyx(parent @ rot_matrix_zyx(
                *sample(original, "rotation", t))) for t in times]), axis=0)
            animator["keyframes"] = [
                {"channel": "rotation", "time": float(t), "interpolation": "linear",
                 "data_points": [dict(zip("xyz", np.degrees(rotation).tolist()))]}
                for t, rotation in zip(times, angles)
            ]
            # Check the actual interpolated track between keys, not just the bake samples.
            for t in np.linspace(0, idle["length"], round(idle["length"] * 40) + 1):
                expected = parent @ rot_matrix_zyx(*sample(original, "rotation", t))
                actual = rot_matrix_zyx(*sample(animator, "rotation", t))
                assert np.max(np.abs(expected - actual)) < 1e-4, (bone["name"], t)
        # Existing keys already contain the tilt. Leaving it on the neutral mesh
        # would tilt the ecliptic twice when the runtime applies those keys.
        bone["rotation"] = [0, 0, 0]
        roots.append(bone)
    doc["outliner"] = roots
    return doc


class SeiiExporter(Exporter):
    first_tier = 1
    tiers = (1, 3, 5)

    def source_document(self, tier):
        source = json.loads((self.here / f"seii_circle_t{tier}.bbmodel").read_text(encoding="utf-8"))
        stats = json.loads((self.here / "stats.json").read_text(encoding="utf-8"))[f"T{tier}"]
        geometry = pedestal_geometry(source)
        self.pedestal_cells = []
        for slot, expected in enumerate(stats["pedestal_cells"]):
            points = geometry[slot]
            midpoint = (points.min(axis=0) + points.max(axis=0)) / 2
            cell = np.floor(midpoint).astype(int)
            assert cell.tolist() == expected, f"T{tier}/{slot}: authored pedestal cell changed"
            self.pedestal_cells.append(cell)
        return flatten_axes(source)

    def slot_cell(self, tier, slot, point):
        return self.pedestal_cells[slot]

    def interactive(self, element):
        # The walking terraces and real trays are solid; posts, crystals, crown
        # columns and the rotating rings remain decoration with clearance only.
        return (element["name"] in ("dais", "outer_dais", "inner_terrace")
                or element["name"].startswith(("step_", "pedestal_")))

    def interaction_voxels(self, element, faces):
        points = np.vstack([vertices for vertices, _ in faces])
        ceiling = math.ceil(float(points[:, 1].max()) / 2 - 1e-5)
        return {voxel for vertices, _ in faces for voxel in surface_voxels(vertices)
                if 0 <= voxel[1] < ceiling}

    def add_layout_voxels(self, tier, picking, collision, clearance):
        picking.update(box_voxels(np.array([-8, 0, -8]), np.array([8, 16, 8])))
        collision.update(box_voxels(np.array([-8, 0, -8]), np.array([8, 4, 8])))

    def inventory_faces(self, parts, groups, animators):
        return [(moved(points, np.array(groups[part]["origin"]), animators[part], 0), uv)
                if part in animators else (points, uv)
                for part, faces in parts.items() for points, uv in faces]

    def json(self, path, value):
        if "slotOrder" in value:
            # The existing T5 performance includes a six-block light pillar and
            # its star at y=7.5, above the authored rings.
            if value["level"] == 5:
                value["bounds"][4] = max(value["bounds"][4], 8.5)
            assert value["slotOrder"] == list(range(len(self.pedestal_cells)))
            assert all(slot["cell"] == cell.tolist()
                       for slot, cell in zip(value["slots"], self.pedestal_cells))
            assert all(not cell["collision"] for cell in value["cells"] if cell["offset"][1] >= 2), \
                "Elevated star decorations must not become walls"
        super().json(path, value)


if __name__ == "__main__":
    # Catalysts form unordered recipe pools; all business indices retain the
    # explicitly authored inner-ring-then-outer-ring order, never coordinate sort.
    main(__file__, "seii_circle", "seii_circle", "seii_circle", (4, 12, 20),
         ((9, 9, 5), (15, 15, 6), (19, 19, 9)), SeiiExporter)
