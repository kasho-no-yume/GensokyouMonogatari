"""Export both traversable gates, retaining the empty eye locator."""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from _sacrifice_model_export import Exporter, box_voxels, main


class FerryExporter(Exporter):
    first_tier = 3

    def source_document(self, tier):
        doc = super().source_document(tier)
        anchor = next(g for g in doc['outliner'] if g['name'] == 'sukima_anchor')
        idle = next(clip for clip in doc['animations'] if clip['name'] == 'idle')
        # Silk and bells are nested for editing. Their static parents have identity transforms.
        animated = set(idle['animators'])
        for parent in list(doc['outliner']):
            for child in list(parent['children']):
                if isinstance(child, dict) and child['uuid'] in animated:
                    assert not any(parent['rotation']) and parent['uuid'] not in animated
                    parent['children'].remove(child)
                    doc['outliner'].append(child)
        idle['animators'][anchor['uuid']] = {'name': anchor['name'], 'keyframes': []}
        return doc

    def interactive(self, element):
        return False  # Authored solid volumes below; bells and ribbons are decoration.

    def add_layout_voxels(self, tier, picking, collision, clearance):
        def box(x1, y1, z1, x2, y2, z2):
            collision.update(box_voxels(np.array([x1, y1, z1]), np.array([x2, y2, z2])))

        w, d, step, post = (40, 17, 15, 30) if tier == 3 else (50, 23, 19, 35)
        box(-step, 0, -d - 6, step, 2, d + 6)
        box(-w, 0, -d * .45, w, 4, d * .45)
        box(-w * .75, 0, -d * .8, w * .75, 4, d * .8)
        box(-w * .45, 0, -d, w * .45, 4, d)
        box(-7.5, 4, -7.5, 7.5, 6, 7.5)
        for side in (-1, 1):
            x = side * post
            box(x - 8, 4, -8, x + 8, 12, 8)
            box(x - 5, 12, -5, x + 5, 36, 5)
            x -= side * 4
            box(x - 5, 36, -4, x + 5, 44, 4)
        picking.update(collision)

if __name__ == '__main__':
    main(__file__, 'sukima_ferry', 'sukima_ferry', 'sukima_ferry', (0, 0),
         ((5, 3, 4), (7, 5, 5)), FerryExporter)
