"""Export the delivered Kukunochi T0–T2 models without rebuilding their sources."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _sacrifice_model_export import main

if __name__ == "__main__":
    main(__file__, "kukunochi", "kukunochi_grove", "kukunochi_circle", (4, 8, 12),
         ((5, 6, 4), (8, 8, 6), (13, 13, 9)))
