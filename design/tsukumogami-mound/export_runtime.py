"""Export Tsukumogami T0-T2 without changing the delivered editable sources."""
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _sacrifice_model_export import Exporter, main


class TsukumogamiExporter(Exporter):
    def source_document(self, tier):
        doc = super().source_document(tier)
        idle = doc["animations"][0]
        # ResourceLocation paths are lowercase, including authored L/R bones.
        for animator in idle["animators"].values():
            animator["name"] = animator["name"].lower()
        animated = {a["name"] for a in idle["animators"].values()}
        roots = []

        def promote(node):
            if isinstance(node, dict):
                node["name"] = node["name"].lower()
            if not isinstance(node, dict) or node["name"] not in {"static_body", "anim_decor", "offering_slots"}:
                roots.append(node)
                return
            # Only identity organizational wrappers may be removed. Geometry and
            # animated pivots stay in the authored world coordinate system.
            assert not any(node.get("rotation", [0, 0, 0])), node["name"]
            assert node.get("scale", [1, 1, 1]) == [1, 1, 1], node["name"]
            for child in node["children"]:
                promote(child)

        for root in doc["outliner"]:
            promote(root)
        assert animated <= {n["name"] for n in roots if isinstance(n, dict)}, "Animated bones must be roots"
        # A mesh-free locator keeps the business effect independent of the old
        # structure template. Coordinates are the delivered central furnace rim.
        name = "burn_origin"
        roots.append({"name": name, "origin": [0, (21.5, 30.5, 44.5)[tier], 0], "children": []})
        idle["animators"][name] = {"name": name, "keyframes": []}
        doc["outliner"] = roots
        return doc

    def interactive(self, element):
        # Upper wooden roofs, cantilever beams, poles and overhanging sculpture
        # remain visual; the platforms, furnace and trays are still reachable.
        return super().interactive(element) and not any(
            token in element["name"] for token in ("beam", "pole", "_cap", "_arm", "_conduit")
        )

    def offering_owner(self, element, pedestal_id):
        match = re.match(r"pedestal_(\d+)_(?!conduit)", element["name"])
        return int(match[1]) if match else None

    def json(self, path, value):
        if path.parent.name == "model_rituals":
            # Include the entire rising smoke and its billboard radius in the
            # render bounds, independently of the model/idle envelope.
            tier = value["level"]
            origin = (21.5, 30.5, 44.5)[tier] / 16
            radius = .5 * 1.3 * (1 + .25 * tier)
            value["bounds"][4] = max(value["bounds"][4], origin + 2.4 + radius)
        super().json(path, value)


if __name__ == "__main__":
    main(__file__, "tsukumogami", "tsukumogami_mound", "tsukumogami_no_tsuka",
         (4, 8, 12), ((5, 6, 4), (9, 9, 6), (12, 12, 8)),
         exporter_type=TsukumogamiExporter)
