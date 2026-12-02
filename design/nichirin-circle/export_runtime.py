"""Export Nichirin T0/T1, including its zero-offering starter tier."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from _day_cycle_model_export import main

if __name__ == "__main__":
    main(__file__, "nichirin_circle", ((5, 5, 5), (8, 9, 8)))
