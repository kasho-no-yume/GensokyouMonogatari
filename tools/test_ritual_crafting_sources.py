"""Regression checks for progression and dependency failures in ritual costs."""
import copy
import unittest

from audit_ritual_crafting_sources import audit
from ritual_workbench_recipes import MANIFEST, read


class RitualCraftingSourcesTest(unittest.TestCase):
    def test_all_low_tier_cores_and_stone_chain_are_reachable(self):
        stages, _ = audit()
        self.assertNotIn("gensokyou:ritual_stone_1", stages[0])
        self.assertIn("gensokyou:ritual_stone_1", stages[1])
        self.assertNotIn("gensokyou:ritual_stone_2", stages[1])
        self.assertIn("gensokyou:ritual_stone_2", stages[2])

    def test_tier_zero_cannot_require_nether_material(self):
        entries = copy.deepcopy(read(MANIFEST))
        entry = next(e for e in entries if e["layout"] == "kagutsuchi_hearth")
        entry["costs"][-1]["ingredient"] = {"item": "minecraft:quartz"}
        with self.assertRaisesRegex(AssertionError, "kagutsuchi_hearth: minecraft:quartz"):
            audit(entries)

    def test_tier_one_cannot_require_end_material(self):
        entries = copy.deepcopy(read(MANIFEST))
        entry = next(e for e in entries if e["layout"] == "nichirin_circle_t1")
        entry["costs"][-1]["ingredient"] = {"item": "minecraft:end_rod"}
        with self.assertRaisesRegex(AssertionError, "nichirin_circle_t1: minecraft:end_rod"):
            audit(entries)

    def test_refinery_bootstrap_cycle_is_rejected(self):
        entries = copy.deepcopy(read(MANIFEST))
        entry = next(e for e in entries if e["layout"] == "zaohua_orrery_t1")
        # Spirit iron needs spirit charcoal, whose recipe needs this very ritual.
        entry["costs"][-1]["ingredient"] = {"item": "gensokyou:spirit_iron"}
        with self.assertRaisesRegex(AssertionError, "zaohua_orrery_t1: gensokyou:spirit_iron"):
            audit(entries)


if __name__ == "__main__":
    unittest.main()
