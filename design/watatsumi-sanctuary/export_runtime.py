"""Export Watatsumi T0–T2; all three tiers have exactly four offerings."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _sacrifice_model_export import main

if __name__ == "__main__":
    main(__file__, "watatsumi", "watatsumi_sanctuary", "watatsumi_circle", (4, 4, 4),
         ((5, 6, 3), (9, 9, 5), (13, 13, 8)))
