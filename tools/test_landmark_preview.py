"""End-to-end geometry checks using tiny NBT/GLC3 pairs from the existing exporter."""
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from export_human_village_common import VillageBuilder, encode_glc3, encode_structure_nbt
from landmark_raytrace import render
from landmark_scene import load_scene


class LandmarkPreviewTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.path = Path(folder.name) / 'test.nbt'
        self.building = VillageBuilder(3, 1, 3)
        self.building.set(1, 0, 0, 'wood', 0x0000FF)  # north, behind the low red wall
        self.building.set(1, 0, 2, 'wood_slab', 0xFF0000, type='bottom')
        self.building.set(2, 0, 1, 'brick', 0x00FF00)  # east
        self.building.set(0, 0, 1, 'brick')  # keep occupied bounds centred on (1, 0, 1)
        self.path.write_bytes(encode_structure_nbt(self.building))
        self.path.with_suffix('.local.bin').write_bytes(encode_glc3(self.building))

    def test_eye_height_and_cut_change_which_surface_occludes_the_target(self):
        scene = load_scene(self.path)

        def center(y, cuts=()):
            view = {'eye': [1.5, y, 4], 'look': [1.5, y, 0], 'slices': cuts}
            return render(scene, view, (51, 51), aa=1).getpixel((25, 25))

        self.assertGreater(center(.25)[0], 80)
        self.assertGreater(center(.75)[2], 80)
        self.assertGreater(center(.25, [('z', 0, 1)])[2], 80)
        with self.assertRaisesRegex(ValueError, 'inside block'):
            render(scene, {'eye': [1.5, .25, 2.5], 'look': [1.5, .25, 0]}, (51, 51))

    def test_plan_has_north_up_and_east_right(self):
        image = render(load_scene(self.path), {'angle': [0, 90]}, (101, 101), aa=1)
        for pos, channel in [((50, 20), 2), ((50, 80), 0), ((80, 50), 1)]:
            rgb = image.getpixel(pos)
            self.assertGreater(rgb[channel], 80)
            self.assertEqual(sum(rgb), rgb[channel])

    def test_replaced_block_does_not_inherit_old_tint(self):
        self.building.set(1, 0, 0, 'brick')
        self.path.write_bytes(encode_structure_nbt(self.building))
        image = render(load_scene(self.path), {'angle': [0, 90]}, (101, 101), aa=1)
        r, g, b = image.getpixel((50, 20))
        self.assertEqual((r, g), (g, b))


if __name__ == '__main__':
    unittest.main()
