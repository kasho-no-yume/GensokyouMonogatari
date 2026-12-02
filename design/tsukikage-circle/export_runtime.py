"""Export Tsukikage T0/T1 without introducing unsupported higher tiers."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _day_cycle_model_export import main

if __name__ == "__main__":
    main(__file__, "tsukikage_circle", ((5, 5, 4), (8, 9, 6)))
