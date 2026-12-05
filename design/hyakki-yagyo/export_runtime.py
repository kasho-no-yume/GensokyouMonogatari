"""Export Hyakki Yagyo T1-T3 without changing its delivered model or summons.

Authored seats are unordered recipe pools, so logical order is authored 0..N-1.
Only the stonework, gate pillars, banner poles and complete pedestals collide.
The central shaft stays free for the existing boss anchor and skyward pillar.
"""
import json
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from _sacrifice_model_export import Exporter, box_voxels, main, surface_voxels


class HyakkiYagyoExporter(Exporter):
    first_tier = 1

    def source_document(self, tier):
        doc = json.loads((self.here / f"hyakki_yagyo_t{tier}.bbmodel").read_text(encoding="utf-8"))
        assert len(doc["animations"]) == 1
        idle = doc["animations"][0]
        assert (idle["name"], idle["length"], idle["loop"]) == ("idle", 6, "loop")
        return doc

    def interactive(self, element):
        name = element["name"]
        return name.startswith(("ped_", "sl_", "banner_base_", "banner_pole_", "mask_plinth_",
                                "core_collar", "step_", "path")) or any(
            marker in name for marker in ("_nemaki_", "_pillar_", "_band_"))

    def interaction_voxels(self, element, faces):
        points = np.vstack([points for points, _ in faces])
        if element["type"] == "cube" and not any(element.get("rotation", [0, 0, 0])):
            return set(box_voxels(points.min(axis=0), points.max(axis=0)))
        voxels = {voxel for points, _ in faces for voxel in surface_voxels(points)}
        if element["name"].startswith("core_collar"):
            # Triangle AABBs at an annular corner otherwise spill into its
            # explicitly authored [-8,8] empty square at the third tier.
            voxels = {voxel for voxel in voxels if not (0 <= voxel[0] < 8 and 0 <= voxel[2] < 8)}
        return voxels

    def add_layout_voxels(self, tier, picking, collision, clearance):
        # Fill each chamfered foundation, rather than leaving only its sampled
        # shell. Two-model-unit voxels keep each terrace climb below step height.
        terraces = {
            1: ((56, 24, 0, 8),),
            2: ((72, 24, 0, 5), (40, 16, 5, 10)),
            3: ((88, 24, 0, 5), (56, 24, 5, 10), (40, 16, 10, 15)),
        }
        for half, chamfer, bottom, top in terraces[tier]:
            for voxel in box_voxels(np.array([-half, bottom, -half]), np.array([half, top, half])):
                x, _, z = voxel
                px, pz = abs(2 * x - 7), abs(2 * z - 7)
                if (px < 8 and pz < 8) or px + pz > 2 * half - chamfer:
                    continue
                picking.add(voxel)
                collision.add(voxel)
        # The original floating core crystal is rendered by the existing BER.
        # Give its in-cell body a real click target without a floating collider
        # or a proxy above the anchor that would make clearY skip the spawn.
        picking.update(box_voxels(np.array([-5, 5, -5]), np.array([5, 16, 5])))
        clearance.update((0, y, 0) for y in range(1, 25))

    def json(self, path, value):
        if "slotOrder" in value:
            tier = value["level"]
            count = 4 if tier == 1 else 8
            assert value["slotOrder"] == list(range(count))
            occupied = {tuple(cell["offset"]) for cell in value["cells"]}
            shaft = {(0, y, 0) for y in range(1, 25)}
            assert occupied.isdisjoint(shaft), f"Proxy obstructs the boss/beam shaft: {occupied & shaft}"
            assert shaft <= {tuple(cell) for cell in value["clearance"]}
            # The renderer unions its dynamic world-height summon FX bounds;
            # this persisted box also covers the normal burst and model motion.
            value["bounds"] = [min(value["bounds"][0], -24), min(value["bounds"][1], -1),
                               min(value["bounds"][2], -24), max(value["bounds"][3], 25),
                               max(value["bounds"][4], 40), max(value["bounds"][5], 25)]
        super().json(path, value)


if __name__ == "__main__":
    main(__file__, "hyakki_yagyo", "hyakki_yagyo", "hyakki_yagyo_circle", (4, 8, 8),
         ((9, 9, 6), (13, 15, 7), (15, 19, 8)), HyakkiYagyoExporter)
