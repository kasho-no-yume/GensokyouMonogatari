"""Reproduce the creative-only Sair model's runtime meshes, layout and item thumbnail."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from _sacrifice_model_export import main


if __name__ == "__main__":
    main(__file__, "sair_energy", "sair_energy", "sair_energy_circle", (0,), ((3, 3, 3),))
