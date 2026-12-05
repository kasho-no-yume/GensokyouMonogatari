"""Export the delivered T2 barrier model, its three clips and walkable portal passage.

The editable model and atlas remain read-only. --check compares every runtime asset.
"""
import json
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from _sacrifice_model_export import Exporter, box_voxels, main, surface_voxels


class BarrierBreakExporter(Exporter):
    first_tier = 2
    all_clips = True

    def source_document(self, tier):
        doc = json.loads((self.here / "barrier_break_t2.bbmodel").read_text(encoding="utf-8"))
        clips = {clip["name"]: clip for clip in doc["animations"]}
        assert set(clips) == {"idle", "opening", "open_idle"}
        for name, length, loop in (("idle", 6, "loop"), ("opening", 10, "hold"), ("open_idle", 6, "loop")):
            assert clips[name]["length"] == length and clips[name]["loop"] == loop
        elements = {element["uuid"]: element for element in doc["elements"]}
        self.static_names = set()

        def collect(nodes, area=""):
            for node in nodes:
                if isinstance(node, dict):
                    collect(node["children"], area or node["name"])
                elif area in {"core_anchor", "static_foundation", "shattered_mirror_frame",
                              "barrier_stake_bases", "fissure_cage_ribs"} or area.startswith("pedestal_body_"):
                    self.static_names.add(elements[node]["name"])

        collect(doc["outliner"])
        return doc

    def interactive(self, element):
        return element["name"] in self.static_names

    def interaction_voxels(self, element, faces):
        name = element["name"]
        # Solid deck and ramps are authored below, avoiding surface samples above
        # y=16 that would allocate a proxy in the portal's walking passage.
        if name.startswith(("center_deck_", "center_bridge_", "ramp_", "core_")):
            return set()
        return {voxel for points, _ in faces for voxel in surface_voxels(points)}

    def add_layout_voxels(self, tier, picking, collision, clearance):
        def solid(lower, upper):
            voxels = set(box_voxels(np.array(lower, dtype=float), np.array(upper, dtype=float)))
            picking.update(voxels)
            collision.update(voxels)

        solid((-28, 0, -24), (28, 16, 24))
        # Two-unit slices give 1/8-block steps, below a player's step height.
        # The low foundation meets both ramps at y=4 without a hollow lip.
        for z in range(-74, 74, 2):
            distance = max(abs(z), abs(z + 2))
            if distance <= 24:
                continue
            height = max(4, 2 * round(8 * (74 - distance) / 50))
            solid((-18, 0, z), (18, height, z + 2))
        # Reserve the portal and standing space while leaving it free of proxies.
        clearance.update((0, y, 0) for y in range(1, 8))

    def json(self, path, value):
        if "slotOrder" in value:
            assert value["slotOrder"] == list(range(8))
            occupied = {tuple(cell["offset"]) for cell in value["cells"]}
            shaft = {(0, y, 0) for y in range(1, 8)}
            assert occupied.isdisjoint(shaft), f"Proxy blocks the real portal: {occupied & shaft}"
            assert shaft <= {tuple(cell) for cell in value["clearance"]}
            clips = {"idle": {"bones": value["bones"]}, **value["animations"]}
            assert set(clips) == {"idle", "opening", "open_idle"}
            for name, clip in clips.items():
                assert {f"slot_{slot}" for slot in range(8)} <= {bone["name"] for bone in clip["bones"]}, name
            # Existing portal burst effects reach beyond the physical stonework.
            value["bounds"] = [min(value["bounds"][0], -16), min(value["bounds"][1], -1),
                               min(value["bounds"][2], -16), max(value["bounds"][3], 17),
                               max(value["bounds"][4], 40), max(value["bounds"][5], 17)]
        super().json(path, value)


if __name__ == "__main__":
    main(__file__, "barrier_break_t2", "barrier_break_circle", "barrier_break_circle",
         (8,), ((11, 11, 9),), BarrierBreakExporter)
