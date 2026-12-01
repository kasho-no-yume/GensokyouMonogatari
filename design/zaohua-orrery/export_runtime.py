"""Export Zaohua Orrery T0-T5 (8 / 16 / 24 / 32 / 40 / 48 pedestals) to runtime model ritual assets."""
import argparse
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _sacrifice_model_export import Exporter

SLOT_COUNTS = (8, 16, 24, 32, 40, 48)
CLEARANCE_SIZES = (
    (6, 7, 4),
    (9, 9, 6),
    (12, 12, 8),
    (15, 15, 11),
    (18, 18, 13),
    (21, 21, 16),
)


class ZaohuaExporter(Exporter):
    def __init__(self, here, check, dry_run=False):
        super().__init__(here, "zaohua", "zaohua_orrery", "zaohua_circle", SLOT_COUNTS, CLEARANCE_SIZES, check)
        self.dry_run = dry_run

    def write(self, path, content):
        if self.dry_run:
            return
        super().write(path, content)

    def run(self):
        self.write(self.assets / f"textures/block/{self.stem}_atlas.png", (self.here / f"{self.stem}_atlas.png").read_bytes())
        for tier in range(len(self.slot_counts)):
            self.export(tier)
        self.json(self.assets / f"models/block/{self.family}/empty.json", {"textures": {"particle": self.atlas}, "elements": []})
        for role in ("", "_part", "_tray", "_pedestal"):
            self.json(self.assets / f"blockstates/{self.family}{role}.json", {
                "multipart": [{"apply": {"model": f"gensokyou:block/{self.family}/empty"}}]})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Compare every generated asset byte-for-byte without writing")
    parser.add_argument("--dry-run", action="store_true", help="Validate all 6 tiers through the full export pipeline without writing")
    args = parser.parse_args()
    ZaohuaExporter(Path(__file__).resolve().parent, args.check, args.dry_run).run()


if __name__ == "__main__":
    main()
