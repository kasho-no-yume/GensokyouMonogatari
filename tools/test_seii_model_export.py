"""Compare actual Seii runtime OBJ/linear tracks with the authored hierarchy."""
import json
import sys
import unittest
from collections import defaultdict
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "design"))
from _bbmodel_kit import cube_world_faces, mesh_world_faces, rot_matrix_zyx
from _model_ritual_inventory import obj_faces


def interpolate(frames, time, default=0):
    if not frames:
        return np.full(3, default)
    return np.array([np.interp(time, [f[0] for f in frames], [f[axis] for f in frames]) for axis in (1, 2, 3)])


def authored_parts(doc, time):
    elements = {e["uuid"]: e for e in doc["elements"]}
    animators = {a["name"]: a for a in doc["animations"][0]["animators"].values()}
    parts = defaultdict(list)

    def walk(nodes, parents, part):
        for node in nodes:
            if isinstance(node, dict):
                live = dict(node)
                if node["name"] in animators:
                    frames = [[f["time"], *(float(f["data_points"][0][axis]) for axis in "xyz")]
                              for f in animators[node["name"]]["keyframes"] if f["channel"] == "rotation"]
                    if frames:
                        live["rotation"] = interpolate(frames, time).tolist()
                    walk(node["children"], parents + [live], node["name"])
                else:
                    walk(node["children"], parents + [live], part)
            else:
                element = elements[node]
                if not element["name"].startswith("preview_item_"):
                    parts[part].extend((mesh_world_faces if element["type"] == "mesh" else cube_world_faces)(element, parents))
    walk(doc["outliner"], [], "body")
    return parts


class SeiiExportTest(unittest.TestCase):
    def test_actual_bone_meshes_follow_authored_static_axes_and_tilts(self):
        for tier in (1, 3, 5):
            name = "seii_circle" + ("" if tier == 1 else f"_t{tier}")
            source = json.loads((ROOT / f"design/seii/seii_circle_t{tier}.bbmodel").read_text(encoding="utf-8"))
            layout = json.loads((ROOT / f"src/main/resources/data/gensokyou/model_rituals/{name}.json").read_text(encoding="utf-8"))
            folder = ROOT / f"src/main/resources/assets/gensokyou/models/block/{name}"
            meshes = {bone["name"]: obj_faces((folder / (bone["name"] + ".obj")).read_text(encoding="utf-8"))
                      for bone in layout["bones"] if bone["mesh"]}
            for time in (0, .025, 1.5, 6, 6.025, 12, 18, 23.975):
                expected = authored_parts(source, time)
                for bone in layout["bones"]:
                    if not bone["mesh"]:
                        continue
                    part = bone["name"]
                    self.assertEqual(len(expected[part]), len(meshes[part]), (tier, part))
                    actual_points = np.vstack([points for points, _ in meshes[part]]) * 16 - [8, 0, 8]
                    pivot = np.array(bone["pivot"])
                    rotation = interpolate(bone["tracks"].get("rotation"), time)
                    actual_points = (actual_points - pivot) @ rot_matrix_zyx(*rotation).T + pivot
                    wanted = np.vstack([points for points, _ in expected[part]])
                    with self.subTest(tier=tier, part=part, time=time):
                        np.testing.assert_allclose(actual_points, wanted, atol=.005, rtol=0)
                        np.testing.assert_allclose(np.vstack([uv for _, uv in meshes[part]]),
                                                   np.vstack([uv for _, uv in expected[part]]) / 256, atol=1e-6, rtol=0)
                    world = actual_points / 16 + [.5, 0, .5]
                    self.assertTrue(np.all(world >= np.array(layout["bounds"][:3]) - 1e-6))
                    self.assertTrue(np.all(world <= np.array(layout["bounds"][3:]) + 1e-6))

    def test_inventory_is_the_same_model_at_idle_zero(self):
        for tier in (1, 3, 5):
            name = "seii_circle" + ("" if tier == 1 else f"_t{tier}")
            source = json.loads((ROOT / f"design/seii/seii_circle_t{tier}.bbmodel").read_text(encoding="utf-8"))
            parts = authored_parts(source, 0)
            points = np.vstack([p for faces in parts.values() for p, _ in faces])
            scale = max(80, np.ptp(points, axis=0).max() + 16)
            inventory = obj_faces((ROOT / f"src/main/resources/assets/gensokyou/models/block/{name}/inventory.obj").read_text(encoding="utf-8"))
            np.testing.assert_allclose(np.vstack([p for p, _ in inventory]), points / scale + [.5, .04, .5], atol=1e-6, rtol=0)


if __name__ == "__main__":
    unittest.main()
