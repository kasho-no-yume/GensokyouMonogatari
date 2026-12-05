"""针对墙堵楼梯、平台断路和屋面接缝的回归用例。"""

import copy
import unittest

import build_doll_orchestration as build
from architecture import audit_access


class ArchitectureRegressionTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        _, cls.uv = build.build_atlas()
        cls.model, _, clips, cls.routes, cls.roofs = build.build_t4(cls.uv)
        cls.doc = build.make_bbmodel_doc(cls.model, build.ATLAS_FILENAME, "", clips)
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


if __name__ == "__main__":
    unittest.main()
