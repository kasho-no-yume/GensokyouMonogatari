"""Runtime export of the delivered sun/moon models; source assets stay read-only."""
import argparse
import re
from pathlib import Path

from _sacrifice_model_export import Exporter


class DayCycleExporter(Exporter):
    def source_document(self, tier):
        doc = super().source_document(tier)
        assert len(doc["outliner"]) == 1
        root = doc["outliner"][0]
        assert root["name"] == "root" and root["origin"] == [0, 0, 0]
        assert root.get("rotation", [0, 0, 0]) == [0, 0, 0]
        assert root.get("scale", [1, 1, 1]) == [1, 1, 1]
        # The common exporter expects top-level animated bones. Removing this
        # identity-only wrapper preserves authored pivots and world transforms.
        doc["outliner"] = root["children"]
        return doc

    def interactive(self, element):
        # Keep the traversable base, stairs, core and offering columns solid.
        # Elevated gnomons, arches and crescent decoration reserve clearance only.
        return super().interactive(element) and not any(k in element["name"] for k in (
            "catch_arc", "arc_crest", "sky_rib", "sky_brace", "zenith_", "gnomon_blade", "gnomon_spine",
            "gnomon_gold_spine", "side_crescent", "mirror_gate", "lantern_gem"))

    def offering_owner(self, element, pedestal_id):
        match = re.match(r"pedestal_(\d+)_", element["name"])
        return int(match[1]) if match else pedestal_id


def main(source, family, clearance_sizes):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Check all runtime assets without writing")
    args = parser.parse_args()
    DayCycleExporter(Path(source).resolve().parent, family, family, family,
                     (0, 4), clearance_sizes, args.check).run()
