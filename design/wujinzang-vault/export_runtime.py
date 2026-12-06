"""Export all six delivered vaults and all four clips without changing the sources."""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _sacrifice_model_export import Exporter, main, surface_voxels


class WujinzangExporter(Exporter):
    all_clips = True

    def source_document(self, tier):
        doc = super().source_document(tier)
        assert {a["name"]: a["length"] for a in doc["animations"]} == {
            "idle": 6.0, "opening": 2.4, "active": 4.0, "closing": 2.4}
        def normalize(nodes):
            for node in nodes:
                if isinstance(node, dict):
                    node["name"] = node["name"].lower()
                    normalize(node["children"])
        # Authored L0/L1 labels are valid editor names but invalid resource paths.
        normalize(doc["outliner"])
        for clip in doc["animations"]:
            for animator in clip["animators"].values():
                animator["name"] = animator["name"].lower()
        self.hosts = {}
        for node in doc["outliner"]:
            if isinstance(node, dict) and node["name"].startswith("slot_"):
                point = np.array(node["origin"])
                cell = self.slot_cell(tier, int(node["name"][5:]), point)
                for dy in (1, 2):
                    self.hosts[tuple(cell + [0, dy, 0])] = point
        for clip in doc["animations"]:
            for animator in clip["animators"].values():
                if clip["name"] == "idle" and animator["name"] == "core_orb":
                    # The delivered idle rotates only 90 degrees over a loop.
                    # Keep the source untouched; export one complete revolution
                    # so its textured collar does not jump at the six-second seam.
                    for frame in animator["keyframes"]:
                        if frame["channel"] == "rotation":
                            frame["data_points"][0]["y"] = str(float(frame["data_points"][0]["y"]) * 4)
                if animator["name"].startswith("slot_"):
                    assert all(f["channel"] == "position" and all(
                        float(f["data_points"][0][a]) == 0 for a in "xyz")
                        for f in animator["keyframes"]), "Crystal locators must stay still"
        return doc

    def interactive(self, element):
        # All animated decorations are already excluded by the shared exporter.
        # Static decks, stairs, landings and railings remain walkable. The fine
        # pavilion/crown uprights are decorative: their corner voxels can share
        # a crystal host block even though the actual crystal has clear space.
        return not any(token in element["name"] for token in (
            "eave_", "lintel", "carpet", "inlay", "curb_", "pavilion_post", "crown_"))

    def interaction_voxels(self, element, faces):
        # This is a multi-storey building, including real stairs above three blocks.
        voxels = {v for points, _ in faces for v in surface_voxels(points) if v[1] >= 0}
        if element["name"].startswith("landing_fence_"):
            shared = {v for v in voxels if tuple(k // 8 for k in v) in self.hosts}
            for cell in {tuple(k // 8 for k in v) for v in shared}:
                point = self.hosts[cell]
                lower, upper = point - [6, 11.5, 6], point + [6, 20, 6]
                assert not any(np.all(points.max(axis=0) > lower) and np.all(points.min(axis=0) < upper)
                               for points, _ in faces), "Landing railing intrudes into the actual crystal clearance"
            # Conservative 2u rasterization can claim a few corner voxels of a
            # crystal's integer host. Keep the visible railing and its remaining
            # collision, while the verified clear crystal column owns that host.
            voxels.difference_update(shared)
        return voxels

    def slot_cell(self, tier, slot, point):
        # The real crystal remains one world block above its pedestal BE. Its
        # visual center uses slot_<id>, not the center of the integer host block.
        return np.floor((point - [0, 12, 0] + [8, 0, 8]) / 16).astype(int)

    def json(self, path, value):
        if path.parent.name == "model_rituals":
            seats = {tuple(s["cell"]) for s in value["slots"]}
            crystal_cells = {(x, y + dy, z) for x, y, z in seats for dy in (1, 2)}
            assert len(crystal_cells) == len(seats) * 2 and not seats.intersection(crystal_cells)
            assert not any(c["collision"] for c in value["cells"] if tuple(c["offset"]) in crystal_cells), \
                "A real crystal host may not erase a static wall, deck or stair"
            # An empty collision proxy still occupies a block. Do not place ANY
            # proxy in the actual crystal host or the next block of headroom.
            value["cells"] = [c for c in value["cells"] if tuple(c["offset"]) not in crystal_cells]
            occupied = {tuple(c["offset"]) for c in value["cells"]}
            assert seats <= occupied and not crystal_cells.intersection(occupied)
            # Preserve the published v1 document and its ownership/voucher hash.
            # WujinzangLayoutCompatibility decodes these historical visual AABBs
            # as crystal-only required air; physical geometry remains in cells.
            value["clearance"] = sorted((set(map(tuple, value["clearance"])) | crystal_cells) - occupied)
            # The original real crystal also has a 3.4-block flame and particles.
            for s in value["slots"]:
                value["bounds"][4] = max(value["bounds"][4], s["position"][1] / 16 - .75 + 3.6)
            print(f"{value['id']}: clips=idle/opening/active/closing "
                  f"real-hosts={len(seats)} proxies={len(value['cells'])} "
                  f"published-clearance={len(value['clearance'])} required-air={len(crystal_cells)}")
        super().json(path, value)


if __name__ == "__main__":
    main(__file__, "wujinzang", "wujinzang_vault", "wujinzang_circle",
         (4, 8, 16, 32, 64, 128), ((1, 1, 1),) * 6,
         exporter_type=WujinzangExporter)
