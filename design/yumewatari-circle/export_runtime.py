"""Reproducible model-runtime export for Yumewatari Circle tiers 0–2.

The model's one-block sleeping deck needs continuous support in the anchor
collision shape so vanilla beds can be placed at coreY + 1.
"""
import sys
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))

from _sacrifice_model_export import Exporter, box_voxels, local_cells, main


class YumewatariExporter(Exporter):
    def interactive(self, element):
        return super().interactive(element) and not any(
            name in element["name"] for name in ("mist", "water", "canal")
        )

    def interaction_voxels(self, element, faces):
        voxels = super().interaction_voxels(element, faces)
        # Rasterizing a horizontal face at y=16 creates voxels ABOVE the deck.
        # Even a 1/8-block skin occupies a whole world cell, forcing BedItem to
        # place beds at coreY+2. Keep the deck, its flush inlay and ramps below
        # that boundary; genuine columns, rails and offering tables stay solid.
        if max(point[1] for points, _ in faces for point in points) <= 16.05 + 1e-6:
            voxels = {v for v in voxels if v[1] < 8}
        return voxels

    def add_layout_voxels(self, tier, picking, collision, clearance):
        # The authored flat bed deck spans +/-40/56/72 model units. Convert
        # the full 1-block-high platform into the anchor's walkable collision.
        radius = (40, 56, 72)[tier]
        support = set(box_voxels(
            np.array([-radius, 0, -radius], dtype=float),
            np.array([radius, 16, radius], dtype=float),
        ))
        picking.update(support)
        collision.update(support)
        # A supported deck alone is insufficient: no proxy may occupy the beds'
        # block layer inside the perimeter columns/rails, even with empty collision.
        inner_radius = tier + 1
        bed_cells = {(x, 1, z)
                     for x in range(-inner_radius, inner_radius + 1)
                     for z in range(-inner_radius, inner_radius + 1)}
        assert bed_cells.isdisjoint(local_cells(picking)), "Picking proxies obstruct the sleeping deck"
        assert bed_cells.isdisjoint(local_cells(collision)), "Collision extends above the sleeping deck"


def main_export():
    main(
        __file__,
        stem="yumewatari_circle",
        family="yumewatari_circle",
        pattern="yumewatari_circle",
        slot_counts=(0, 4, 8),
        clearance_sizes=((6, 7, 6), (10, 10, 7), (14, 13, 10)),
        exporter_type=YumewatariExporter,
    )


if __name__ == "__main__":
    main_export()
