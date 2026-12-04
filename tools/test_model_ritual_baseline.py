"""Baseline acceptance must allow absent previews without weakening source/runtime checks."""
import contextlib
import io
import hashlib
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from tools import check_model_ritual_baseline as baseline


class ModelRitualBaselineTest(unittest.TestCase):
    def test_gui_revision_requires_the_exact_frozen_obj_and_wrapper(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            name = "src/main/resources/assets/gensokyou/models/item/example.json"
            path = root / name
            path.parent.mkdir(parents=True)
            base = {"parent": "minecraft:block/block", "loader": "neoforge:obj", "model": "gensokyou:models/block/example/inventory.obj",
                    "textures": {"particle": "gensokyou:block/example_atlas"}}
            frozen = hashlib.sha256((json.dumps(base, separators=(",", ":")) + "\r\n").encode("utf-8")).hexdigest()
            model = {"loader": "neoforge:separate_transforms", "gui_light": "front", "base": base,
                     "perspectives": {"gui": {"parent": "gensokyou:item/model_ritual_thumbnail",
                                             "textures": {"thumbnail": "gensokyou:item/model_ritual_thumbnails/example",
                                                          "particle": "gensokyou:block/example_atlas"}}}}
            path.write_text(json.dumps(model), encoding="utf-8")
            with patch.object(baseline, "ROOT", root):
                self.assertTrue(baseline.gui_thumbnail_revision(name, frozen, "changed"))
                base["model"] = "gensokyou:models/block/example/changed.obj"
                path.write_text(json.dumps(model), encoding="utf-8")
                self.assertFalse(baseline.gui_thumbnail_revision(name, frozen, "changed"))
                base["model"] = "gensokyou:models/block/example/inventory.obj"
                model["perspectives"]["fixed"] = model["perspectives"]["gui"]
                path.write_text(json.dumps(model), encoding="utf-8")
                self.assertFalse(baseline.gui_thumbnail_revision(name, frozen, "changed"))

    def test_exporter_revision_does_not_accept_other_future_changes(self):
        for name, (frozen, approved) in baseline.GUI_EXPORTER_REVISIONS.items():
            self.assertTrue(baseline.gui_thumbnail_revision(name, frozen, approved))
            self.assertFalse(baseline.gui_thumbnail_revision(name, frozen, "other change"))
            self.assertFalse(baseline.gui_thumbnail_revision(name, "different baseline", approved))

    def test_selection_export_only_accepts_two_additive_lines_and_preserves_the_frozen_exporter(self):
        for name, (frozen, approved) in baseline.GUI_EXPORTER_REVISIONS.items():
            text = (baseline.ROOT / name).read_text(encoding="utf-8")
            current = hashlib.sha256(text.encode("utf-8")).hexdigest()
            self.assertTrue(baseline.gui_thumbnail_revision(name, frozen, current))
            with tempfile.TemporaryDirectory() as directory:
                root = Path(directory); path = root / name
                path.parent.mkdir(parents=True)
                changed = text + "# unrelated future edit\n"
                path.write_text(changed, encoding="utf-8")
                digest = hashlib.sha256(changed.encode("utf-8")).hexdigest()
                with patch.object(baseline, "ROOT", root):
                    self.assertFalse(baseline.gui_thumbnail_revision(name, frozen, digest))

    def check(self, expected, actual):
        # Exercise the command's exit behavior without touching frozen assets.
        with tempfile.TemporaryDirectory() as directory:
            snapshot = Path(directory) / "assets.json"
            snapshot.write_text(json.dumps({"files": expected}), encoding="utf-8")
            output = io.StringIO()
            with patch.object(baseline, "BASELINE", snapshot), \
                    patch.object(baseline, "assets", return_value=actual), \
                    patch("sys.argv", ["check_model_ritual_baseline.py", "--check"]), \
                    contextlib.redirect_stdout(output):
                baseline.main()
            return output.getvalue()

    def test_absent_generated_design_previews_pass_without_changing_snapshot(self):
        previews = (
            "design/chinkon-monument/preview_4view.png",
            "design/kagutsuchi-flame/preview_tier_0.png",
            "design/kagutsuchi-flame/slot_map.png",
            "design/example/layout_map.png",
            "design/chinkon-monument/chinkon_all_tiers_lineup.bbmodel",
        )
        expected = {name: "frozen" for name in previews}
        result = self.check(expected, {})
        self.assertIn("PASS: 0 frozen files unchanged", result)
        self.assertIn("5 optional design previews absent", result)
        self.assertEqual(dict.fromkeys(previews, "frozen"), expected)

    def test_missing_runtime_assets_and_design_sources_still_fail(self):
        required = (
            "src/main/resources/data/gensokyou/model_rituals/example.json",
            "src/main/resources/assets/gensokyou/models/block/example/body.obj",
            "src/main/resources/assets/gensokyou/textures/block/preview.png",
            "src/main/resources/assets/gensokyou/models/block/example_lineup.bbmodel",
            "design/example/example_tier_0.bbmodel",
            "design/example/example_atlas.png",
            "design/example/preview_helper.py",
            "design/example/recipes.json",
        )
        with self.assertRaises(SystemExit) as error:
            self.check(dict.fromkeys(required, "frozen"), {})
        for name in required:
            self.assertIn(f"{name}: missing", str(error.exception))

    def test_present_previews_still_fail_on_hash_changes(self):
        name = "design/example/preview_tier_0.png"
        with self.assertRaises(SystemExit) as error:
            self.check({name: "frozen"}, {name: "changed"})
        self.assertIn(f"{name}: changed", str(error.exception))

    def test_present_previews_are_counted_as_checked_files(self):
        name = "design/example/slot_map.png"
        result = self.check({name: "frozen"}, {name: "frozen"})
        self.assertIn("PASS: 1 frozen files unchanged", result)
        self.assertIn("0 optional design previews absent", result)


if __name__ == "__main__":
    unittest.main()
