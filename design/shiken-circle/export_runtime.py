"""Export the delivered Shiken T1-T3 models, keeping the original forging business."""
import json
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _model_ritual_selection import pedestal_owner
from _sacrifice_model_export import Exporter, box_voxels, main, surface_voxels


class ShikenExporter(Exporter):
    first_tier = 1

    def source_document(self, tier):
        return json.loads((self.here / f"shiken_circle_t{tier}.bbmodel").read_text(encoding="utf-8"))

    def offering_owner(self, element, pedestal_id):
        return pedestal_owner(element, [])

    def interactive(self, element):
        return not any(word in element["name"] for word in (
            "roof", "eave", "ridge", "beam", "bracket", "canopy", "finial"))

    def interaction_voxels(self, element, faces):
        points = np.vstack([p for p, _ in faces])
        lower, upper = points.min(axis=0), points.max(axis=0)
        if element["name"].startswith("ramp_"):
            axis = 0 if "x" in element["name"] else 2
            low_side = points[np.isclose(points[:, axis], lower[axis]), 1].max()
            high_side = points[np.isclose(points[:, axis], upper[axis]), 1].max()
            result = set()
            for x, _, z in box_voxels(lower, np.array([upper[0], lower[1] + 1, upper[2]])):
                coordinate = 2 * (x if axis == 0 else z) - 8 + 1
                fraction = np.clip((coordinate - lower[axis]) / (upper[axis] - lower[axis]), 0, 1)
                height = low_side + (high_side - low_side) * fraction
                result.update((x, y, z) for y in range(max(0, int(np.floor(lower[1] / 2))), int(np.ceil(height / 2))))
            return result
        if element["type"] == "cube" and not any(element.get("rotation", [0, 0, 0])):
            return {v for v in box_voxels(lower, upper) if v[1] >= 0}
        return {v for points, _ in faces for v in surface_voxels(points) if v[1] >= 0}


if __name__ == "__main__":
    # Slot IDs stay authored 0..3. OmoikaneMerge sorts enchantment levels inside
    # each enchantment pool; physical desk coordinates never reorder the books.
    main(__file__, "shiken_circle", "shiken_circle", "shiken_circle", (4, 4, 4),
         ((7, 7, 4), (11, 11, 7), (15, 15, 11)), ShikenExporter)
