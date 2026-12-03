"""GUI icon coverage and raster regressions: python -m unittest tools.test_model_ritual_thumbnails."""
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/gensokyou"
sys.path.insert(0, str(ROOT / "design"))
from _model_ritual_inventory import SIZE, export_inventory, obj_faces, render_thumbnail


def png(color):
    stream = io.BytesIO()
    Image.new("RGBA", (4, 4), color).save(stream, format="PNG")
    return stream.getvalue()


TRIANGLE = "v 0 0 0\nv 1 0 0\nv 0 1 0\nvt 0 0\nvt 1 0\nvt 0 1\nf 1/1 2/2 3/3\n"


class ThumbnailTest(unittest.TestCase):
    def test_every_layout_has_a_two_quad_gui_and_the_original_obj_base(self):
        plane = json.loads((ASSETS / "models/item/model_ritual_thumbnail.json").read_text(encoding="utf-8"))
        self.assertEqual(2, sum(len(element["faces"]) for element in plane["elements"]))
        self.assertEqual("front", plane["gui_light"])
        self.assertFalse(plane["elements"][0]["shade"])
        self.assertNotEqual("minecraft:item/generated", plane.get("parent"), "alpha silhouettes must not create side quads")
        selector = json.loads((ASSETS / "models/item/model_ritual_core.json").read_text(encoding="utf-8"))
        variants = {entry["model"].removeprefix("gensokyou:item/") for entry in selector["overrides"]}
        layouts = {path.stem for path in (ROOT / "src/main/resources/data/gensokyou/model_rituals").glob("*.json")}
        self.assertEqual(layouts, variants, "every runtime layout must have an inventory variant")
        for name in sorted(variants):
            with self.subTest(layout=name):
                model = json.loads((ASSETS / f"models/item/{name}.json").read_text(encoding="utf-8"))
                self.assertEqual("neoforge:separate_transforms", model["loader"])
                self.assertEqual({"gui"}, set(model["perspectives"]), "hand, dropped and fixed contexts retain the 3D base")
                base, gui = model["base"], model["perspectives"]["gui"]
                self.assertEqual("neoforge:obj", base["loader"])
                self.assertEqual("minecraft:block/block", base["parent"])
                self.assertTrue((ASSETS / base["model"].removeprefix("gensokyou:")).is_file())
                self.assertEqual("gensokyou:item/model_ritual_thumbnail", gui["parent"])
                self.assertEqual(f"gensokyou:item/model_ritual_thumbnails/{name}", gui["textures"]["thumbnail"])
                image = Image.open(ASSETS / f"textures/item/model_ritual_thumbnails/{name}.png")
                self.assertEqual((SIZE, SIZE), image.size)
                self.assertEqual("RGBA", image.mode)
                self.assertEqual({0, 255}, set(np.unique(np.asarray(image)[:, :, 3])))
                bounds = image.getbbox()
                self.assertIsNotNone(bounds)
                self.assertGreater(bounds[0], 0)
                self.assertGreater(bounds[1], 0)
                self.assertLess(bounds[2], SIZE)
                self.assertLess(bounds[3], SIZE)

    def test_projection_uses_existing_texture_and_transparent_background(self):
        output = render_thumbnail(TRIANGLE, png((240, 40, 20, 255)))
        self.assertEqual(output, render_thumbnail(TRIANGLE, png((240, 40, 20, 255))))
        image = np.asarray(Image.open(io.BytesIO(output)))
        visible = image[image[:, :, 3] == 255]
        self.assertGreater(len(visible), 100)
        self.assertTrue(np.all(visible[:, 0] > visible[:, 1]))
        self.assertEqual(0, image[0, 0, 3])

    def test_opaque_front_occludes_the_back_regardless_of_face_order(self):
        vertices = "v 0 0 0\nv 1 0 0\nv 0 1 0\nv 0 0 -0.2\nv 1 0 -0.2\nv 0 1 -0.2\nvt 0 0\nvt 1 0\n"
        front, back = "f 1/1 2/1 3/1\n", "f 4/2 5/2 6/2\n"
        atlas = Image.new("RGBA", (2, 1), (255, 0, 0, 255))
        atlas.putpixel((1, 0), (0, 0, 255, 255))
        stream = io.BytesIO()
        atlas.save(stream, format="PNG")
        self.assertEqual(render_thumbnail(vertices + front + back, stream.getvalue()),
                         render_thumbnail(vertices + back + front, stream.getvalue()))

    def test_check_rejects_stale_png_without_writing(self):
        with tempfile.TemporaryDirectory() as directory:
            assets = Path(directory)
            base = {"loader": "neoforge:obj", "textures": {"particle": "gensokyou:block/test"}}
            atlas = png((200, 100, 50, 255))
            export_inventory("fixture", base, TRIANGLE, atlas, assets)
            export_inventory("fixture", base, TRIANGLE, atlas, assets, check=True)
            texture = assets / "textures/item/model_ritual_thumbnails/fixture.png"
            texture.write_bytes(b"stale")
            with self.assertRaisesRegex(ValueError, "Stale ritual inventory asset"):
                export_inventory("fixture", base, TRIANGLE, atlas, assets, check=True)
            self.assertEqual(b"stale", texture.read_bytes())

    def test_exporter_writer_preserves_its_dry_run_contract(self):
        with tempfile.TemporaryDirectory() as directory:
            assets, emitted = Path(directory), {}
            export_inventory("fixture", {"loader": "neoforge:obj", "textures": {"particle": "gensokyou:block/test"}},
                             TRIANGLE, png((200, 100, 50, 255)), assets, writer=lambda path, content: emitted.update({path: content}))
            self.assertEqual(2, len(emitted))
            self.assertEqual([], list(assets.iterdir()), "dry-run writers must control every output")
            self.assertEqual({str, bytes}, {type(content) for content in emitted.values()})

    def test_untextured_or_empty_meshes_fail_explicitly(self):
        with self.assertRaisesRegex(ValueError, "no textured faces"):
            obj_faces("v 0 0 0\n")
        with self.assertRaisesRegex(ValueError, "untextured"):
            obj_faces("v 0 0 0\nf 1 1 1\n")


if __name__ == "__main__":
    unittest.main()
