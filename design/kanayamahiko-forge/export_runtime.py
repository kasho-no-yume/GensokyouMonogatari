"""Export the delivered Kanayamahiko forge, including both walkable T2 levels."""
import json
import re
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _sacrifice_model_export import Exporter, box_voxels, main, surface_voxels


class ForgeExporter(Exporter):
    def source_document(self, tier):
        doc = json.loads((self.here / f"kanayamahiko_t{tier}.bbmodel").read_text(encoding="utf-8"))
        # The authored offerings are stationary. Keep their meshless locators in idle
        # without rewriting the artist's source or inventing a second animation clock.
        idle = doc["animations"][0]
        for node in doc["outliner"]:
            if isinstance(node, dict) and node["name"].startswith("slot_"):
                idle["animators"][node["uuid"]] = {"name": node["name"], "keyframes": []}
        return doc

    def offering_owner(self, element, pedestal_id):
        match = re.match(r"ped_(?:stand|lug)_(\d+)(?:_|$)", element["name"])
        return int(match[1]) if match else pedestal_id

    def interactive(self, element):
        # Eaves, beams and suspended ornaments reserve space but do not obstruct
        # walking under the pavilion or either ramp. Static columns remain solid.
        return not any(word in element["name"] for word in (
            "roof", "eave", "ridge", "onigawara", "ornament", "horn_l", "horn_r",
            "beam", "brace", "gaku", "jib_arm"))

    def interaction_voxels(self, element, faces):
        points = np.vstack([p for p, _ in faces])
        lower, upper = points.min(axis=0), points.max(axis=0)
        if ("ramp" in element["name"] and "rail" not in element["name"]) or element["name"] == "t0_front_step":
            # All authored ramps rise toward -Z. Fill a 1/8-block staircase under
            # the real slope, never the ramp's whole bounding box (a vertical wall).
            high = points[np.isclose(points[:, 2], lower[2]), 1].max()
            low = points[np.isclose(points[:, 2], upper[2]), 1].max()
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
        if tier != 2:
            return
        # Guard the two authored climbs and the upper U-shaped deck in the actual
        # exported collision, rather than merely checking that a ramp mesh exists.
        for x in (-74, 74):
            heights = []
            for z in range(16, -45, -2):
                vx, vz = int((x + 8) // 2), int((z + 8) // 2)
                height = max(y + 1 for a, y, b in collision if a == vx and b == vz)
                heights.append(height)
            assert all(0 <= b - a <= 2 for a, b in zip(heights, heights[1:])), "Ramp must be climbable without jumping"
            assert heights[0] <= 6 and heights[-1] == 19, "Ramp must join the ground and Y=38 gallery"
        for x, z in ((-58, -56), (58, -56), (0, -60)):
            assert (int((x + 8) // 2), 18, int((z + 8) // 2)) in collision, "Upper gallery requires real support"


if __name__ == "__main__":
    main(__file__, "kanayamahiko", "kanayamahiko_forge", "kanayamahiko_circle", (8, 16, 32),
         ((6, 6, 4), (8, 8, 7), (11, 12, 10)), ForgeExporter)
