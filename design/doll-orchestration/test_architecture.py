"""针对墙堵楼梯、平台断路和屋面接缝的回归用例。"""

import copy
import math
import unittest

import numpy as np

import build_doll_orchestration as build
from architecture import audit_access


class ArchitectureRegressionTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        _, cls.uv = build.build_atlas()
        cls.model, _, clips, cls.routes, cls.roofs = build.build_t4(cls.uv)
        cls.doc = build.make_bbmodel_doc(cls.model, build.ATLAS_FILENAME, "", clips)
        model_t5, _, clips_t5, _, _ = build.build_t5(cls.uv)
        cls.doc_t5 = build.make_bbmodel_doc(model_t5, build.ATLAS_FILENAME, "", clips_t5)
        cls.entry = next(r for r in cls.routes if r["name"] == "t4_stair_west/floor_2_bridge")

    def test_wall_in_stair_entry_is_rejected(self):
        obstacle = build.ModelBuilder("blocked", "blocked", self.uv)
        wall = obstacle.cube("regression_blocking_wall", (-120.0, 80.0, 0.0), (4.0, 32.0, 32.0), "plaster_cream")
        doc = dict(self.doc, elements=self.doc["elements"] + [wall], outliner=self.doc["outliner"] + [wall["uuid"]])
        with self.assertRaisesRegex(AssertionError, "regression_blocking_wall"):
            audit_access(doc, [self.entry], self.roofs)

    def test_missing_access_bridge_is_rejected(self):
        doc = dict(self.doc, elements=[e for e in self.doc["elements"] if e["name"] != "t4_stair_west_bridge_1"])
        with self.assertRaisesRegex(AssertionError, "unsupported"):
            audit_access(doc, [self.entry], self.roofs)

    def test_roof_to_drum_gap_is_rejected(self):
        doc = copy.deepcopy(self.doc)
        drum = next(e for e in doc["elements"] if e["name"] == "t4_roof_clerestory")
        drum["origin"][1] += 4.0
        with self.assertRaisesRegex(AssertionError, "drum seam vertex missing"):
            audit_access(doc, [], self.roofs)

    def test_upper_gallery_floors_use_single_continuous_meshes(self):
        for doc, floor_names in (
            (self.doc, ("t4_l2",)),
            (self.doc_t5, ("t5_l2", "t5_l3")),
        ):
            for floor_name in floor_names:
                with self.subTest(floor=floor_name):
                    deck_name = f"{floor_name}_deck_continuous"
                    decks = [e for e in doc["elements"] if e["name"].startswith(f"{floor_name}_deck_")]
                    self.assertEqual([e["name"] for e in decks], [deck_name])
                    self.assertEqual(decks[0]["type"], "mesh")
                    self.assertTrue(decks[0]["faces"])

    def test_bridge_meshes_stop_at_gallery_and_landing_edges(self):
        for doc, bridge_name, angle, expected_inner, expected_outer in (
            (self.doc, "t4_stair_west_bridge_1", -90.0, 110.0, 138.0),
            (self.doc_t5, "t5_stair_west_bridge_1", -90.0, 126.0, 152.0),
        ):
            with self.subTest(bridge=bridge_name):
                bridge = next(e for e in doc["elements"] if e["name"] == bridge_name)
                ray = np.array([math.sin(math.radians(angle)), -math.cos(math.radians(angle))])
                projections = [np.dot(np.array(vertex)[[0, 2]], ray)
                               for vertex in bridge["vertices"].values()]
                self.assertAlmostEqual(min(projections), expected_inner, places=3)
                self.assertAlmostEqual(max(projections), expected_outer, places=3)

    def test_stair_treads_end_at_landing_boundaries(self):
        for doc, flight_limits in (
            (self.doc, {0: (-138.0, -102.0)}),
            (self.doc_t5, {0: (-138.0, -102.0), 1: (-78.0, -54.0)}),
        ):
            for flight, expected in flight_limits.items():
                treads = [e for e in doc["elements"]
                          if e["name"].startswith(f"t{'4' if doc is self.doc else '5'}_stair_west_flight_{flight}_tread_")]
                angles = [math.degrees(math.atan2(vertex[0], -vertex[2]))
                          for tread in treads for vertex in tread["vertices"].values()]
                with self.subTest(flight=flight, tier="T4" if doc is self.doc else "T5"):
                    self.assertEqual(len(treads), 7)
                    self.assertAlmostEqual(min(angles), expected[0], places=3)
                    self.assertAlmostEqual(max(angles), expected[1], places=3)


if __name__ == "__main__":
    unittest.main()
