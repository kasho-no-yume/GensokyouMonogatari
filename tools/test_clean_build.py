"""Exercise cleanup only inside an isolated build directory."""
import contextlib
import io
import json
import os
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from tools import clean_build


class CleanBuildTest(unittest.TestCase):
    NOW = 1_780_000_000
    CUTOFF = NOW - 72 * 3600

    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.build = Path(temp.name).resolve() / "build"
        self.build.mkdir()
        self.flags = self.build / ".cleanup-flags.json"

    def file(self, name, modified=CUTOFF, text="sample"):
        path = self.build / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")
        os.utime(path, (modified, modified))
        return path

    def cli(self, *args):
        with patch.object(clean_build, "BUILD", self.build), patch("time.time", return_value=self.NOW), \
                contextlib.redirect_stdout(io.StringIO()) as output:
            clean_build.main(list(map(str, args)))
        return output.getvalue()

    def test_first_import_is_once_and_manual_protection_survives_registration(self):
        expired = self.file("obsolete.png")
        keep = self.file("keep.png")
        jar = self.file("libs/mod.jar")
        self.cli("--init")
        self.assertEqual(json.loads(self.flags.read_text(encoding="utf-8")), {"obsolete.png": True, "keep.png": True})
        unknown = self.file("unmarked.png")
        with self.assertRaises(ValueError):
            self.cli("--init")
        self.cli("--mark", "false", keep)
        self.cli("--mark", "true", keep)
        before = self.flags.read_bytes()
        self.assertIn("obsolete.png", self.cli("--verbose"))
        self.assertEqual(before, self.flags.read_bytes())
        self.assertTrue(expired.exists())
        self.cli("--apply")
        self.assertFalse(expired.exists())
        self.assertTrue(all(p.exists() for p in (jar, keep, unknown)))
        self.assertEqual(json.loads(self.flags.read_text(encoding="utf-8")), {"keep.png": False})

    def test_independent_worlds_use_newest_nested_change_including_directories(self):
        old = self.file("test/saves/old/level.dat")
        fresh = self.file("test/saves/fresh/level.dat")
        region = self.file("test/saves/fresh/region/part.mca", self.CUTOFF + 1)
        touched = self.file("test/saves/touched/level.dat")
        for path in (old.parent, fresh.parent, region.parent):
            os.utime(path, (self.CUTOFF, self.CUTOFF))
        os.utime(touched.parent, (self.NOW, self.NOW))
        self.cli("--init")
        self.cli("--apply")
        self.assertFalse(old.parent.exists())
        self.assertTrue(all(p.exists() for p in (fresh, region, touched)))

    def test_requires_completed_log_pair_and_ages_both_files(self):
        done = self.file("agent-logs/done.log")
        exit_file = self.file("agent-logs/done.log.exit", text="1\n")
        active = self.file("agent-logs/active.log")
        recent = self.file("agent-logs/recent.log")
        recent_exit = self.file("agent-logs/recent.log.exit", self.NOW, "0")
        self.cli("--mark", "true", done, recent, active)
        self.cli("--apply")
        self.assertFalse(done.exists() or exit_file.exists())
        self.assertTrue(all(p.exists() for p in (active, recent, recent_exit)))

    def test_invalid_or_overlapping_flags_fail_before_deletion(self):
        keep = self.file("keep")
        for bad in ({"../outside": True}, {"libs/mod.jar": True}, {"other": "true"},
                    {"task": True, "task/reference": False}):
            with self.subTest(bad=bad):
                self.flags.write_text(json.dumps({"keep": True, **bad}), encoding="utf-8")
                with self.assertRaises(ValueError):
                    self.cli("--apply")
                self.assertTrue(keep.exists())

    def test_never_follows_linked_ancestor(self):
        outside = self.file("../outside/example").resolve()
        link = self.build / "linked"
        if os.name == "nt":
            # A junction exercises Windows reparse points without symlink privileges.
            subprocess.run(["cmd", "/d", "/c", "mklink", "/J", link, outside.parent], check=True, capture_output=True)
        else:
            link.symlink_to(outside.parent, target_is_directory=True)
        self.cli("--mark", "true", link / "example")
        self.cli("--apply")
        self.assertTrue(outside.exists())
