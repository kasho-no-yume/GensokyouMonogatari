"""Build the compact, zero-offering Sair reactor and its editable idle animation."""
import argparse
import base64
import io
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE.parent))
sys.path.insert(0, str(ROOT / "tools"))
from _bbmodel_kit import ModelBuilder, compute_stats, kf, make_bbmodel_doc, render_5in1_sheet
from gen_tex import load_data_file, render


def build():
    source, tiles = load_data_file(ROOT / "tools/textures/sair_energy.py")
    atlas = Image.new("RGBA", (256, 256), (20, 25, 34, 255))
    uv = {}
    for index, (name, palette, rows) in enumerate(tiles):
        tile = render(palette, rows, source, name)
        assert tile.size == (16, 16)
        x = index * 32
        atlas.paste(tile, (x, 0))
        uv[name.removeprefix("block/sair_energy_")] = (x + .5, .5, x + 15.5, 15.5)

    m = ModelBuilder("sair_energy_tier_0", "sair_energy/t0", uv)
    m.push_group("reactor_base")
    m.profile_mesh("bedrock_plinth", (0, 0, 0), 8,
                   [(0, 17), (2, 19), (5, 19), (6, 17)],
                   ["bedrock", "bedrock", "metal"], caps=("bedrock", "metal"))
    m.profile_mesh("containment_socket", (0, 6, 0), 8,
                   [(0, 10), (2, 12), (4, 9)], ["edge", "metal"], caps=("metal", "metal"))
    m.cube("front_status_panel", (0, 6.5, 16), (12, 7, 1), "panel")
    for side in (-1, 1):
        m.cube(f"warning_band_{side}", (side * 12, 6.1, 14), (7, 1, 3), "warning")
        m.cube(f"conduit_x_{side}", (side * 12, 6.2, 0), (10, .8, 1.5), "crystal")
        m.cube(f"conduit_z_{side}", (0, 6.2, side * 12), (1.5, .8, 10), "crystal")
    for x in (-13, 13):
        for z in (-10, 10):
            tag = f"{x}_{z}"
            m.cube(f"foot_{tag}", (x, 7, z), (6, 4, 6), "edge")
            m.cube(f"containment_post_{tag}", (x, 15, z), (3, 16, 3), "metal", "edge")
            m.cube(f"post_light_{tag}", (x, 16, z + (1.6 if z > 0 else -1.6)),
                   (1, 9, .5), "crystal")
            m.cube(f"post_cap_{tag}", (x, 24, z), (5, 2, 5), "edge")
    m.pop_group()

    m.push_group("energy_core", origin=(0, 23, 0))
    m.crystal_mesh("suspended_energy", (0, 23, 0), 6, 12, "crystal", sides=6)
    m.profile_mesh("crystal_collar", (0, 23, 0), 6,
                   [(-1.2, 5.5), (1.2, 5.5)], ["edge"], caps=("edge", "edge"))
    m.pop_group()

    period = 6.0
    track = [kf(m.ns, "position", t, 0, y, 0, f"float/{i}")
             for i, (t, y) in enumerate(((0, 0), (1.5, 1.5), (3, 0), (4.5, -1.5), (6, 0)))]
    clips = [{"name": "idle", "length": period, "tracks": {"energy_core": track}}]
    buffer = io.BytesIO()
    atlas.save(buffer, format="PNG")
    doc = make_bbmodel_doc(m, "sair_energy_atlas.png", base64.b64encode(buffer.getvalue()).decode("ascii"), clips)
    return doc, atlas, buffer.getvalue()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    doc, atlas, atlas_bytes = build()
    stats = compute_stats(doc, [])
    outputs = {
        HERE / "sair_energy_tier_0.bbmodel": json.dumps(doc, ensure_ascii=False, separators=(",", ":")).encode("utf-8"),
        HERE / "sair_energy_atlas.png": atlas_bytes,
        HERE / "stats.json": (json.dumps(stats, ensure_ascii=False, indent=2) + "\n").encode("utf-8"),
    }
    for path, data in outputs.items():
        if args.check:
            assert path.read_bytes() == data, f"Stale model source: {path}"
        else:
            path.write_bytes(data)
    if not args.check:
        render_5in1_sheet(doc, np.array(atlas), stats, "SAIR ENERGY / T0 / CREATIVE / 0 SLOTS", HERE / "preview.png")
    print(f"Sair source {'PASS' if args.check else 'generated'}: T0, slots=[], idle=6s, elements={len(doc['elements'])}")


if __name__ == "__main__":
    main()
