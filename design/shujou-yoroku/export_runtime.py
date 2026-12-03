"""Export the delivered Shujou Yoroku T0-T2 models and their real book locators."""
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _sacrifice_model_export import Exporter, main


class ShujouExporter(Exporter):
    def source_document(self, tier):
        doc = super().source_document(tier)
        self.floors, self.ramps = {}, {}
        roots = []
        # Identity wrappers organize the editable model; runtime bones are flat.
        for node in doc["outliner"]:
            if isinstance(node, dict) and node["name"] in {"static_structure", "pedestal_slots"}:
                assert not any(node.get("rotation", [0, 0, 0]))
                assert node.get("scale", [1, 1, 1]) == [1, 1, 1]
                roots.extend(node["children"])
            else:
                roots.append(node)
        doc["outliner"] = roots
        animated = {a["name"] for a in doc["animations"][0]["animators"].values()}
        assert animated <= {n["name"] for n in roots if isinstance(n, dict)}
        if tier == 2:
            assert not animated.intersection({"anim_t2_mid_ring", "anim_t2_crown_ring"})
            assert not any(e["name"].startswith(("t2_mid_", "t2_crown_")) for e in doc["elements"])
        return doc

    def interactive(self, element):
        # High beams and the upper rear monument frame the room without walls.
        return super().interactive(element) and not any(token in element["name"] for token in (
            "beam", "rafter", "cabinet", "stele_cap"))

    def offering_owner(self, element, pedestal_id):
        match = re.match(r"lectern_[a-z_]+_t[012]_(\d+)(?:_|$)", element["name"])
        return int(match[1]) if match else None

    def interaction_voxels(self, element, faces):
        voxels = super().interaction_voxels(element, faces)
        name = element["name"]
        is_ramp = "ramp" in name
        is_floor = any(token in name for token in ("base_plinth", "base_terrace", "outer_plaza", "inner_court", "outer_dais"))
        if is_ramp or is_floor:
            columns = self.ramps if is_ramp else self.floors
            for x, y, z in voxels:
                columns[x, z] = max(columns.get((x, z), -1), y)
            return set()
        return voxels

    def add_layout_voxels(self, tier, picking, collision, clearance):
        # Solid low decks, with authored ramps replacing the deck at approaches.
        columns = self.floors | self.ramps
        support = {(x, y, z) for (x, z), top in columns.items() for y in range(top + 1)}
        picking.update(support)
        collision.update(support)
        for x, z in self.ramps:
            for dx, dz in ((1, 0), (0, 1)):
                if (x + dx, z + dz) in self.ramps:
                    assert abs(columns[x, z] - columns[x + dx, z + dz]) <= 4

    def json(self, path, value):
        if path.parent.name == "model_rituals":
            # The original purple settlement pillar is 48 blocks tall. It affects
            # rendering only, without reserving an equally tall world column.
            value["bounds"][4] = max(value["bounds"][4], 48.0)
        super().json(path, value)


if __name__ == "__main__":
    main(__file__, "shujou_yoroku", "shujou_yoroku", "shujou_yoroku_circle",
         (4, 8, 12), ((5, 6, 4), (9, 8, 6), (12, 12, 9)), exporter_type=ShujouExporter)
