"""Export Sunako's delivered T1-T3 apothecaries without changing the sources."""
import json
import re
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _sacrifice_model_export import Exporter, box_voxels, main, surface_voxels


class SunakoExporter(Exporter):
    first_tier = 1

    def source_document(self, tier):
        doc = json.loads((self.here / f"sunako_apothecary_t{tier}.bbmodel").read_text(encoding="utf-8"))
        animated = {a["name"] for a in doc["animations"][0]["animators"].values()}
        promoted = []

        def promote(children, parents):
            retained = []
            for node in children:
                if isinstance(node, dict):
                    if parents and node["name"] in animated:
                        # These two authored pivots sit inside static, unrotated
                        # groups. Their coordinates are already model-global.
                        assert all(p["name"] not in animated and not any(p.get("rotation", [0, 0, 0]))
                                   for p in parents), "Cannot flatten an animated or rotated ancestor"
                        promoted.append(node)
                        continue
                    node["children"] = promote(node["children"], parents + [node])
                retained.append(node)
            return retained

        doc["outliner"] = promote(doc["outliner"], []) + promoted
        return doc

    def offering_owner(self, element, pedestal_id):
        match = re.match(r"pedestal_(?:body|rim|base|leg|tray|ring)_(\d+)(?:_|$)", element["name"])
        return int(match[1]) if match else pedestal_id

    def interactive(self, element):
        return not any(word in element["name"] for word in (
            "roof", "eave", "_ridge", "beam", "brace", "bracket", "rafter",
            "water_sheet", "broth_surface", "upper_core", "_bamboo_", "_spout_"))

    def interaction_voxels(self, element, faces):
        points = np.vstack([p for p, _ in faces])
        lower, upper = points.min(axis=0), points.max(axis=0)
        if element["name"].endswith("front_step") or "ramp" in element["name"]:
            high = points[np.isclose(points[:, 2], lower[2]), 1].max()
            low = points[np.isclose(points[:, 2], upper[2]), 1].max()
            assert high >= low and upper[2] > lower[2], "Front ramps must rise toward -Z"
            result = set()
            for x, _, z in box_voxels(lower, np.array([upper[0], lower[1] + 1, upper[2]])):
                model_z = 2 * z - 8 + 1
                height = low + (high - low) * np.clip((upper[2] - model_z) / (upper[2] - lower[2]), 0, 1)
                result.update((x, y, z) for y in range(int(np.floor(lower[1] / 2)), int(np.ceil(height / 2))))
            return result
        if element["type"] == "cube" and not any(element.get("rotation", [0, 0, 0])):
            return set(box_voxels(lower, upper))
        return {v for points, _ in faces for v in surface_voxels(points) if v[1] >= 0}

    def add_layout_voxels(self, tier, picking, collision, clearance):
        def height_at(x, z):
            vx, vz = int((x + 8) // 2), int((z + 8) // 2)
            return max(y + 1 for a, y, b in collision if a == vx and b == vz)

        start, end = {1: (50, 30), 2: (78, 36), 3: (102, 46)}[tier]
        heights = [height_at(0, z) for z in range(start, end - 1, -2)]
        assert all(b - a <= 2 for a, b in zip(heights, heights[1:])), "Front path must be climbable"
        if tier == 3:
            for side in (-1, 1):
                heights = [height_at(side * x, -4) for x in range(36, 61, 2)]
                assert max(heights) - min(heights) <= 2, "Side bridges must join the wing decks"
                for x in range(36, 61, 2):
                    vx = int((side * x + 8) // 2)
                    assert not any((vx, y, z) in collision for y in range(7, 21) for z in range(-3, 2)), \
                        "The rear half of each short bridge needs player headroom"


if __name__ == "__main__":
    main(__file__, "sunako_apothecary", "sunako_apothecary", "sunako_circle", (4, 4, 8),
         ((6, 7, 5), (10, 10, 7), (13, 13, 10)), SunakoExporter)
