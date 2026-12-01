"""Export the delivered Kaya-no-Hime T0–T2 models; preserve authored slots."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _sacrifice_model_export import main

if __name__ == "__main__":
    main(__file__, "kayanohime", "kayanohime_arbor", "kaya_no_hime_circle", (4, 8, 12),
         ((5, 5, 4), (8, 8, 5), (12, 12, 8)))
