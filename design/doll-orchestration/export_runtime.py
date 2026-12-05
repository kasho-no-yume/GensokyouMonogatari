"""Export the delivered doll orchestration models as shared model-ritual layouts."""
import json
import re
import sys
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE.parent))

from _sacrifice_model_export import Exporter, main, surface_voxels


class DollOrchestrationExporter(Exporter):
    # All authored tiers are explicitly named doll_orchestration_t3/t4/t5.
    first_tier = 0
    tiers = (3, 4, 5)

    def source_document(self, tier):
        doc = json.loads((self.here / f"doll_orchestration_t{tier}.bbmodel").read_text(encoding="utf-8"))
        assert len(doc["animations"]) == 1
        idle = doc["animations"][0]
        assert (idle["name"], idle["length"], idle["loop"]) == ("idle", 6.0, "loop")

        circulation = json.loads((self.here / "circulation.json").read_text(encoding="utf-8"))
        assert circulation["model_units_per_block"] == 16
        assert circulation["runtime_collision_verified"] is False
        tier_data = circulation["tiers"][f"T{tier}"]
        self.walkable_elements = set(tier_data["walk_surface_elements"])
        self.walkable_elements.update({
            f"t{tier}_plinth", f"t{tier}_center_inlay" if tier == 3 else f"t{tier}_stage_inlay",
            f"t{tier}_front_stairs", "core_dais", "core_pedestal",
        })
        # Every real workstand is one authored group containing its complete body.
        self.pedestal_elements = {
            element["name"] for element in doc["elements"]
            if re.fullmatch(r"ws_(?:base|stem|tray|knot)_\d+", element["name"])
        }
        assert len(self.pedestal_elements) == 4 * {3: 16, 4: 32, 5: 64}[tier]
        return doc

    def interactive(self, element):
        return element["name"] in self.walkable_elements or element["name"] in self.pedestal_elements

    def interaction_voxels(self, element, faces):
        # This includes upper-storey floors, stair treads and complete workstands.
        return {voxel for points, _ in faces for voxel in surface_voxels(points)}

    def slot_cell(self, tier, slot, point):
        # slot locators sit 20 model units above each stand's floor; the pedestal
        # body starts on that floor and uses the corresponding world block cell.
        return np.floor((point + [8, -20, 8]) / 16).astype(int)


if __name__ == "__main__":
    main(__file__, "doll_orchestration", "doll_orchestration", "doll_orchestration_circle",
         (16, 32, 64), ((13, 14, 10), (19, 18, 14), (23, 22, 19)), DollOrchestrationExporter)
