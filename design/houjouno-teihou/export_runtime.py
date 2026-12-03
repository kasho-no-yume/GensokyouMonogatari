"""Export the delivered Houjouno T0-T2 models; editable sources stay read-only."""
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _sacrifice_model_export import Exporter, main


class HoujounoExporter(Exporter):
    def source_document(self, tier):
        doc = super().source_document(tier)
        self.floors, self.ramps, self.tray_surfaces = {}, {}, set()
        roots = []
        # These two identity wrappers are organizational, not animated parents.
        # Promote their children so every animated bone keeps its authored pivot.
        for node in doc["outliner"]:
            if isinstance(node, dict) and node["name"] in {"static_structure", "animated_decor"}:
                assert not any(node.get("rotation", [0, 0, 0]))
                assert node.get("scale", [1, 1, 1]) == [1, 1, 1]
                roots.extend(node["children"])
            else:
                roots.append(node)
        animated = {a["name"] for a in doc["animations"][0]["animators"].values()}
        assert animated <= {n["name"] for n in roots if isinstance(n, dict)}
        self.slot_centers = {int(n["name"][5:]): n["origin"] for n in roots
                             if isinstance(n, dict) and n["name"].startswith("slot_")}
        doc["outliner"] = roots
        return doc

    @staticmethod
    def render_mesh(element):
        if element["name"] == "t2_halo_ring":
            # The delivered profile has outer/top/inner walls but no underside.
            # Reflect the top annulus onto the existing lower rims, keeping the
            # center open and reusing its gold UVs. Never change layout geometry.
            vertices = element["vertices"]
            bottom, top = min(p[1] for p in vertices.values()), max(p[1] for p in vertices.values())
            faces = dict(element["faces"])
            if not any(all(vertices[k][1] == bottom for k in f["vertices"]) for f in faces.values()):
                lower = {(p[0], p[2]): k for k, p in vertices.items() if p[1] == bottom}
                upper = [f for f in faces.values() if all(vertices[k][1] == top for k in f["vertices"])]
                assert len(lower) == 24 and len(upper) == 12, "Unexpected harvest halo profile"
                for i, face in enumerate(upper):
                    remap = {k: lower[vertices[k][0], vertices[k][2]] for k in face["vertices"]}
                    faces[f"underside_{i:02d}"] = {
                        **face, "vertices": [remap[k] for k in reversed(face["vertices"])],
                        "uv": {remap[k]: list(uv) for k, uv in face["uv"].items()}}
                element = {**element, "faces": faces}
        return Exporter.render_mesh(element)

    def interactive(self, element):
        # The high granary, wings and hanging ornaments are visual, not walls.
        return super().interactive(element) and not any(token in element["name"] for token in (
            "beam", "wing", "ratguard", "balustrade", "bal_post", "gate_orb"))

    def offering_owner(self, element, pedestal_id):
        # Authored pedestal_base_* groups contain static tray geometry. The
        # slot_* groups are mesh-free locators after stripping preview seeds.
        match = re.match(r"ped_(?:foot|body|rim|stand|lacquer|rim_ring)_(\d+)(?:_|$)", element["name"])
        return int(match[1]) if match else None

    def interaction_voxels(self, element, faces):
        voxels = super().interaction_voxels(element, faces)
        name = element["name"]
        is_ramp = "ramp" in name or name == "t0_front_step"
        is_floor = any(token in name for token in ("base_mound", "outer_terrace", "inner_court", "mid_ring"))
        if is_ramp or is_floor:
            columns = self.ramps if is_ramp else self.floors
            for x, y, z in voxels:
                columns[x, z] = max(columns.get((x, z), -1), y)
            return set()
        owner = self.offering_owner(element, None)
        if owner is not None:
            self.tray_surfaces.update(voxels)
            # Adjacent T1 trays have a narrow real gap. Conservative 2u surface
            # rasterization expands both rims into the same voxel. Partition
            # only this picking halo by the nearest authored locator, retaining
            # the full collision surface and never reordering business slots.
            def nearest(v):
                x, z = v[0] * 2 - 7, v[2] * 2 - 7
                return min(self.slot_centers, key=lambda i: (
                    (self.slot_centers[i][0] - x) ** 2 + (self.slot_centers[i][2] - z) ** 2, i))
            return {v for v in voxels if nearest(v) == owner}
        return voxels

    def add_layout_voxels(self, tier, picking, collision, clearance):
        # Fill the low platforms instead of making hollow surface shells. Along
        # the authored approaches the ramp replaces (not stacks on) the terrace:
        # otherwise T2's 10.5u outer edge would require jumping onto the ramp.
        columns = self.floors | self.ramps
        support = {(x, y, z) for (x, z), top in columns.items() for y in range(top + 1)}
        picking.update(support)
        collision.update(support)
        picking.update(self.tray_surfaces)
        collision.update(self.tray_surfaces)
        # Every approach is a traversable 1/8-block staircase, not a full wall.
        for x, z in self.ramps:
            for dx, dz in ((1, 0), (0, 1)):
                if (x + dx, z + dz) in self.ramps:
                    assert abs(columns[x, z] - columns[x + dx, z + dz]) <= 4

    def json(self, path, value):
        if path.parent.name == "model_rituals":
            # The original harvest burst is a 48-block pillar, not an idle clip.
            # This changes only the render envelope; it does not reserve a 48m
            # column of world cells or introduce another business animation.
            value["bounds"][4] = max(value["bounds"][4], 48.0)
        super().json(path, value)


if __name__ == "__main__":
    main(__file__, "houjouno", "houjouno_teihou", "houjouno_teihou_circle",
         (4, 8, 12), ((5, 6, 4), (8, 8, 7), (11, 11, 10)),
         exporter_type=HoujounoExporter)
