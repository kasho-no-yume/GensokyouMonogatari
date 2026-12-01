"""Export Haniyasu T0–T2, retaining the authored outer-to-inner terrace order."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _sacrifice_model_export import main

if __name__ == "__main__":
    main(__file__, "haniyasu", "haniyasu_kiln", "haniyasu_circle", (4, 8, 12),
         ((5, 5, 4), (8, 8, 6), (12, 12, 9)))
