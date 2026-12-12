"""Regression checks for progression and dependency failures in ritual costs."""
import copy
import unittest

from audit_ritual_crafting_sources import audit, graph, layout_node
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

    def test_refinery_materials_fit_the_zero_tier_creation_ritual(self):
        entries = copy.deepcopy(read(MANIFEST))
        entry = next(e for e in entries if e["layout"] == "zaohua_orrery_t1")
        # The eight-item charcoal recipe runs before upgrading the creation core.
        entry["costs"][-1]["ingredient"] = {"item": "gensokyou:spirit_iron"}
        stages, _ = audit(entries)
        self.assertIn("gensokyou:spirit_charcoal", stages[1])
        self.assertIn(layout_node("zaohua_orrery_t1"), stages[1])

    def test_refinery_bootstrap_cycle_is_rejected(self):
        entries = copy.deepcopy(read(MANIFEST))
        entry = next(e for e in entries if e["layout"] == "zaohua_orrery")
        entry["costs"][-1]["ingredient"] = {"item": "gensokyou:spirit_iron"}
        with self.assertRaisesRegex(AssertionError, "zaohua_orrery: gensokyou:spirit_iron"):
            audit(entries)

    def test_creation_routes_use_the_first_layout_with_enough_pedestals(self):
        routes, _ = graph(read(MANIFEST))
        for recipe, layout in (("zaohua_spirit_core_2", "zaohua_orrery"),
                               ("zaohua_spirit_core_3", "zaohua_orrery_t1"),
                               ("zaohua_spirit_core_4", "zaohua_orrery_t2"),
                               ("zaohua_spirit_core_5", "zaohua_orrery_t3")):
            route = next(r for r in routes if r.source == "ritual_recipes/" + recipe)
            self.assertEqual(layout_node(layout), route.requires[0])

    def test_doll_costs_and_high_stones_have_a_complete_production_chain(self):
        stages, _ = audit()
        routes, _ = graph(read(MANIFEST))
        for tier in (3, 4, 5):
            self.assertNotIn(layout_node(f"doll_orchestration_t{tier}"), stages[tier - 1])
            self.assertIn(layout_node(f"doll_orchestration_t{tier}"), stages[tier])
            route = next(r for r in routes if r.source == f"ritual_recipes/zaohua_stone_t{tier}")
            self.assertEqual(layout_node(f"zaohua_orrery_t{tier - 1}"), route.requires[0])
            self.assertIn(f"gensokyou:ritual_stone_{tier}", stages[tier - 1])
        self.assertIn("gensokyou:broken_spell_card_star", stages[1])
        self.assertIn("gensokyou:spellcard_star", stages[1])

    def test_high_tier_bootstrap_cycle_is_rejected(self):
        entries = copy.deepcopy(read(MANIFEST))
        entry = next(e for e in entries if e["layout"] == "zaohua_orrery_t2")
        entry["costs"][-1]["ingredient"] = {"item": "gensokyou:ritual_stone_3"}
        with self.assertRaisesRegex(AssertionError, "doll_orchestration_t3"):
            audit(entries)


if __name__ == "__main__":
    unittest.main()
