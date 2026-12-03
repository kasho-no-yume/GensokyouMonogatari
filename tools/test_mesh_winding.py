"""Render-only winding regressions: python -m unittest tools.test_mesh_winding."""
import copy
import json
import sys
import unittest
from collections import Counter, defaultdict
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "design"))
from _bbmodel_kit import cube_world_faces, mesh_world_faces
from _mesh_winding import outward_mesh

MODELS = (
    ("oyamatsumi-shrine", "oyamatsumi", "oyamatsumi_shrine"),
    ("kukunochi-grove", "kukunochi", "kukunochi_grove"),
    ("kayanohime-arbor", "kayanohime", "kayanohime_arbor"),
    ("watatsumi-sanctuary", "watatsumi", "watatsumi_sanctuary"),
    ("haniyasu-kiln", "haniyasu", "haniyasu_kiln"),
    ("zaohua-orrery", "zaohua", "zaohua_orrery"),
    ("nichirin-circle", "nichirin_circle", "nichirin_circle"),
    ("tsukikage-circle", "tsukikage_circle", "tsukikage_circle"),
    ("tsukumogami-mound", "tsukumogami", "tsukumogami_mound"),
)


def tiers(stem):
    return range({"zaohua": 6, "nichirin_circle": 2, "tsukikage_circle": 2}.get(stem, 3))


def mesh(vertices, faces):
    return {"name": "fixture", "type": "mesh", "origin": [0, 0, 0],
            "vertices": vertices, "faces": {
                str(i): {"vertices": keys, "texture": 0,
                         "uv": {k: [j * 7, j * 11] for j, k in enumerate(keys)}}
                for i, keys in enumerate(faces)}}


def cube():
    vertices = {f"v{i}": p for i, p in enumerate((
        [0, 0, 0], [1, 0, 0], [1, 1, 0], [0, 1, 0],
        [0, 0, 1], [1, 0, 1], [1, 1, 1], [0, 1, 1]))}
    return mesh(vertices, [[f"v{i}" for i in face] for face in (
        [1, 0, 3, 2], [4, 5, 6, 7], [5, 1, 2, 6],
        [0, 4, 7, 3], [3, 7, 6, 2], [0, 1, 5, 4])])


def edges(element):
    result = defaultdict(list)
    for face in element["faces"].values():
        keys = face["vertices"]
        for a, b in zip(keys, keys[1:] + keys[:1]):
            result[tuple(sorted((a, b)))].append((a, b))
    return result


def normal(points):
    return np.cross(points[1] - points[0], points[2] - points[0])


def signature(points, uvs):
    # Match the exporters' six-decimal deduplication followed by OBJ %g output.
    rows = tuple(tuple(float("%g" % v) for v in np.round(np.r_[p, uv], 6))
                 for p, uv in zip(points, uvs))
    return min(rows[i:] + rows[:i] for i in range(len(rows)))


def read_obj(path):
    vertices, uvs, faces = [], [], Counter()
    for line in path.read_text(encoding="utf-8").splitlines():
        fields = line.split()
        if not fields:
            continue
        if fields[0] == "v":
            vertices.append([float(v) for v in fields[1:]])
        elif fields[0] == "vt":
            uvs.append([float(v) for v in fields[1:]])
        elif fields[0] == "f":
            indices = [[int(i) - 1 for i in v.split("/")[:2]] for v in fields[1:]]
            faces[signature([vertices[v] for v, _ in indices], [uvs[t] for _, t in indices])] += 1
    return faces


class WindingTest(unittest.TestCase):
    def assert_consistent(self, element):
        for edge, rows in edges(element).items():
            self.assertLessEqual(len(rows), 2, edge)
            if len(rows) == 2:
                self.assertEqual(rows[0], rows[1][::-1], edge)

    def assert_cube_outward(self, element):
        center = np.mean(list(element["vertices"].values()), axis=0)
        for face in element["faces"].values():
            points = np.array([element["vertices"][k] for k in face["vertices"]])
            self.assertGreater(np.dot(normal(points), points.mean(axis=0) - center), 0)

    def test_outward_cube_is_unchanged(self):
        source = cube()
        result, report = outward_mesh(source)
        self.assertEqual(source, result)
        self.assertEqual(0, report.reversed_faces)
        self.assertEqual(0, report.open_components)

    def test_inverted_and_mixed_faces_preserve_uvs_and_input(self):
        for inverted in ([0, 1, 2, 3, 4, 5], [1, 4]):
            source = cube()
            for i in inverted:
                source["faces"][str(i)]["vertices"].reverse()
            before = copy.deepcopy(source)
            result, report = outward_mesh(source)
            self.assertEqual(before, source)
            self.assertEqual(len(inverted), report.reversed_faces)
            self.assert_consistent(result)
            self.assert_cube_outward(result)
            for key, face in result["faces"].items():
                self.assertEqual(source["faces"][key]["uv"], face["uv"])
            self.assertEqual(result, outward_mesh(result)[0])

    def test_open_shell_is_not_capped(self):
        source = cube()
        del source["faces"]["4"]
        for face in source["faces"].values():
            face["vertices"].reverse()
        result, report = outward_mesh(source)
        self.assertEqual(5, len(result["faces"]))
        self.assertEqual(1, report.open_components)
        self.assertEqual(4, sum(len(v) == 1 for v in edges(result).values()))
        self.assert_cube_outward(result)

    def test_disconnected_shells_are_oriented_independently(self):
        source = cube()
        second = cube()
        source["vertices"].update({"b" + k: [p[0] + 3, p[1], p[2]]
                                   for k, p in second["vertices"].items()})
        for key, face in second["faces"].items():
            source["faces"]["b" + key] = {
                **face, "vertices": ["b" + k for k in reversed(face["vertices"])],
                "uv": {"b" + k: uv for k, uv in face["uv"].items()}}
        result, report = outward_mesh(source)
        self.assertEqual(2, report.components)
        self.assertEqual(6, report.reversed_faces)
        self.assert_consistent(result)

    def test_inner_tube_walls_keep_inward_radial_normals(self):
        vertices = {}
        for ring, radius, y in ((0, 2, 0), (1, 2, 2), (2, 1, 2), (3, 1, 0)):
            for i in range(8):
                angle = i * np.pi / 4
                vertices[f"r{ring}_{i}"] = [radius * np.sin(angle), y, radius * np.cos(angle)]
        faces = [[f"r{r}_{i}", f"r{r}_{(i+1)%8}", f"r{(r+1)%4}_{(i+1)%8}", f"r{(r+1)%4}_{i}"]
                 for r in range(4) for i in range(8)]
        source = mesh(vertices, faces)
        result, report = outward_mesh(source)
        self.assertEqual(1, report.components)
        self.assert_consistent(result)
        for face in result["faces"].values():
            keys = face["vertices"]
            if all(k.startswith("r2_") or k.startswith("r3_") for k in keys):
                points = np.array([vertices[k] for k in keys])
                radial = points.mean(axis=0) * [1, 0, 1]
                self.assertLess(np.dot(normal(points), radial), 0)

    def test_odd_cap_repair_has_no_overlapping_sector(self):
        vertices = {f"r{r}_{i}": [np.sin(i * np.pi * 2 / 5), r, np.cos(i * np.pi * 2 / 5)]
                    for r in range(2) for i in range(5)}
        vertices["vc0"] = [0, 0, 0]
        faces = [[f"r0_{i}", f"r0_{(i+1)%5}", f"r1_{(i+1)%5}", f"r1_{i}"] for i in range(5)]
        faces += [["vc0", f"r0_{i}", f"r0_{(i+1)%5}", f"r0_{(i+2)%5}"] for i in range(0, 5, 2)]
        source = mesh(vertices, faces)
        # Shared cap UVs must agree, as in the authored lathe primitive.
        for face in source["faces"].values():
            face["uv"] = {k: [vertices[k][0] + 1, vertices[k][2] + 1] for k in face["vertices"]}
        result, report = outward_mesh(source)
        self.assertEqual(1, report.repaired_caps)
        self.assertEqual(10, report.output_faces)
        self.assert_consistent(result)
        area = 0
        for face in result["faces"].values():
            if "vc0" in face["vertices"]:
                self.assertEqual(3, len(face["vertices"]))
                points = np.array([vertices[k] for k in face["vertices"]])
                area += np.linalg.norm(normal(points)) / 2
                for key, uv in face["uv"].items():
                    self.assertEqual([vertices[key][0] + 1, vertices[key][2] + 1], uv)
        self.assertAlmostEqual(5 * np.sin(2 * np.pi / 5) / 2, area)

    def test_ambiguous_sheet_fails_instead_of_guessing(self):
        source = mesh({"a": [0, 0, 0], "b": [1, 0, 0], "c": [0, 0, 1]}, [["a", "b", "c"]])
        with self.assertRaisesRegex(ValueError, "explicit front-side contract"):
            outward_mesh(source)

    def test_unrecognized_nonmanifold_mesh_fails_closed(self):
        source = cube()
        source["faces"]["duplicate"] = copy.deepcopy(source["faces"]["0"])
        with self.assertRaisesRegex(ValueError, "Unresolved non-manifold"):
            outward_mesh(source)

    def test_all_delivered_meshes_are_nonmutating_consistent_and_idempotent(self):
        for directory, stem, _ in MODELS:
            for tier in tiers(stem):
                doc = json.loads((ROOT / "design" / directory / f"{stem}_tier_{tier}.bbmodel").read_text(encoding="utf-8"))
                for element in doc["elements"]:
                    if element["type"] != "mesh" or element["name"].startswith("preview_item_"):
                        continue
                    with self.subTest(model=stem, tier=tier, mesh=element["name"]):
                        before = copy.deepcopy(element)
                        result, _ = outward_mesh(element)
                        self.assertEqual(before, element)
                        self.assertEqual(before["vertices"], result["vertices"])
                        self.assert_consistent(result)
                        again, report = outward_mesh(result)
                        self.assertEqual(result, again)
                        self.assertEqual(0, report.reversed_faces)
                        self.assertEqual(0, report.repaired_caps)

    def test_all_exported_bones_and_inventory_use_corrected_faces_and_uvs(self):
        for directory, stem, family in MODELS:
            for tier in tiers(stem):
                name = family + (f"_t{tier}" if tier else "")
                doc = json.loads((ROOT / "design" / directory / f"{stem}_tier_{tier}.bbmodel").read_text(encoding="utf-8"))
                elements = {e["uuid"]: e for e in doc["elements"]}
                animated = {a["name"] for a in doc["animations"][0]["animators"].values()}
                parts = defaultdict(list)

                def walk(node, parents, part):
                    if isinstance(node, dict):
                        if node["name"] in animated:
                            part = node["name"].lower() if stem == "tsukumogami" else node["name"]
                        for child in node["children"]:
                            walk(child, parents + [node], part)
                    else:
                        element = elements[node]
                        if element["name"].startswith("preview_item_"):
                            return
                        if element["type"] == "mesh":
                            parts[part].extend(mesh_world_faces(outward_mesh(element)[0], parents))
                        else:
                            parts[part].extend(cube_world_faces(element, parents))

                for node in doc["outliner"]:
                    walk(node, [], "body")
                parts["inventory"] = sum(parts.values(), [])
                for part, faces in parts.items():
                    with self.subTest(layout=name, part=part):
                        scale = max(80, np.ptp(np.vstack([p for p, _ in faces]), axis=0).max() + 16) if part == "inventory" else 16
                        offset = [.5, .04 if part == "inventory" else 0, .5]
                        expected = Counter(signature(p / scale + offset, uv / 256) for p, uv in faces)
                        path = ROOT / f"src/main/resources/assets/gensokyou/models/block/{name}/{part}.obj"
                        self.assertEqual(expected, read_obj(path))


if __name__ == "__main__":
    unittest.main()
