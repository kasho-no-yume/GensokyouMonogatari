"""Export the authored T1-T5 Kami no Megumi layouts and once-only blessing clips."""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from _sacrifice_model_export import Exporter, main


class KamiNoMegumiExporter(Exporter):
    first_tier = 1
    all_clips = True

    def source_document(self, tier):
        document = json.loads(
            (self.here / f"{self.stem}_t{tier}.bbmodel").read_text(encoding="utf-8"))
        assert {clip["name"] for clip in document["animations"]} == {"idle", "blessing"}
        assert all(clip["length"] == (6.0 if clip["name"] == "idle" else 5.0)
                   for clip in document["animations"])
        assert all(clip["loop"] == ("loop" if clip["name"] == "idle" else "once")
                   for clip in document["animations"])
        animated = {animator["name"] for clip in document["animations"]
                    for animator in clip["animators"].values()}
        lifted = []

        def lift_roots(nodes, ancestors=()):
            roots = []
            for node in nodes:
                if not isinstance(node, dict):
                    roots.append(node)
                    continue
                if node["name"] in animated:
                    assert all(not any(parent.get("rotation", (0, 0, 0))) for parent in ancestors), \
                        f"T{tier}/{node['name']} cannot flatten a rotated ancestor"
                    lifted.append(node)
                    continue
                node["children"] = lift_roots(node["children"], ancestors + (node,))
                roots.append(node)
            return roots

        document["outliner"] = lift_roots(document["outliner"]) + lifted
        self.source = document
        return document

    def interactive(self, element):
        name = element["name"]
        return name.startswith(("dais_t",)) or name in {"core_base", "core_seal_disc"}

    def json(self, path, value):
        if "slotOrder" in value:
            count = self.slot_counts[self.levels.index(value["level"])]
            assert value["slotOrder"] == list(range(count))
            expected_bones = {
                clip["name"]: {animator["name"] for animator in clip["animators"].values()}
                for clip in self.source["animations"]
            }
            for clip_name in ("idle", "blessing"):
                clip_bones = value["bones"] if clip_name == "idle" else value["animations"][clip_name]["bones"]
                actual = {bone["name"] for bone in clip_bones}
                assert {f"slot_{slot}" for slot in range(count)} <= actual
                assert {f"slot_{slot}" for slot in range(count)} <= expected_bones[clip_name]

            # The authored model promises an open 3x3 shaft above the anchor for the
            # player throughout the performance. Keep those cells air-only at every tier.
            occupied = {tuple(cell["offset"]) for cell in value["cells"]}
            required = {(0, y, 0) for y in range(1, 9)}
            assert occupied.isdisjoint(required), \
                f"T{value['level']} blocks the player performance shaft: {sorted(occupied & required)}"
            assert required <= {tuple(cell) for cell in value["clearance"]}, \
                f"T{value['level']} does not reserve the player performance shaft"
        super().json(path, value)


if __name__ == "__main__":
    main(__file__, "kami_no_megumi", "kami_no_megumi", "kami_no_megumi_circle",
         (4, 8, 12, 16, 20), ((1, 1, 9),) * 5, KamiNoMegumiExporter)
