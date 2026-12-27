# /// script
# requires-python = ">=3.10"
# dependencies = ["nbtlib>=2", "pillow>=10.1"]
# ///
"""Build the isolated Inverse Rain Court. Coordinates in the drawings are site-local."""

import gzip
import io
import json
import sys
from collections import defaultdict
from functools import cache
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[2]))
from grove import draw_grove
from rooms import draw_rooms

from tools.export_human_village_common import VillageBuilder, encode_glc3
from tools.struct_compile import _build_nbt, _parse_state, nbtlib

LOW = (-56, -12, -44)
HIGH = (56, 103, 44)
SIZE = tuple(b - a + 1 for a, b in zip(LOW, HIGH))
BASE = HERE / "inverse_rain.nbt"


def save_json(name, obj):
    (HERE / name).write_text(json.dumps(obj, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def save_template(path, cells, whole=False):
    origin = tuple(map(min, zip(*cells)))
    doc, _ = _build_nbt(path.stem, cells)
    if whole:
        # Pad the header, not the terrain. The viewer and GLC3 both start at LOW.
        delta = [v - lo for v, lo in zip(origin, LOW)]
        for block in doc["blocks"]:
            for i, d in enumerate(delta):
                if d:
                    block["pos"][i] = nbtlib.Int(block["pos"][i] + d)
        doc["size"] = nbtlib.List[nbtlib.Int](SIZE)
    stream = io.BytesIO()
    nbtlib.File(doc).write(stream)
    # Receipts pin the compressed bytes. Keep identical NBT when local zlib versions differ.
    raw = stream.getvalue()
    if not path.exists() or gzip.decompress(path.read_bytes()) != raw:
        path.write_bytes(gzip.compress(raw, mtime=0))
    return origin


def export(drawing):
    art = VillageBuilder(*SIZE)
    groups = defaultdict(dict)
    cells = {}
    parse = cache(_parse_state)
    for pos, (state, rgb) in drawing.items():
        if not all(lo <= v <= hi for lo, v, hi in zip(LOW, pos, HIGH)):
            raise ValueError(f"Outside site: {pos} {state}")
        cells[pos] = state
        groups[tuple(v // 32 for v in pos)][pos] = state
        if rgb is not None:
            name, props = parse(state)
            art.set(
                *(v - lo for v, lo in zip(pos, LOW)), name.removeprefix("gensokyou:landmark_"), rgb, **props
            )
    BASE.with_suffix(".local.bin").write_bytes(gzip.compress(gzip.decompress(encode_glc3(art, tint_qualified=True)), mtime=0))
    save_template(BASE, cells, whole=True)
    folder = HERE / "forest" / "inverse_rain"
    folder.mkdir(parents=True, exist_ok=True)
    pieces = []
    for index, part in sorted(groups.items()):
        name = "b_" + "_".join(str(n + 2) for n in index)
        x, y, z = save_template(folder / f"{name}.nbt", part)
        pieces.append({"template": "gensokyou:forest/inverse_rain/" + name, "x": x, "y": y, "z": z})
    save_json("layout.json", {"id": "tree", "bounds": LOW + HIGH, "pieces": pieces})
    print(f"{len(cells):,} cells, {len(art.cells):,} tinted, {len(pieces)} pieces: {BASE}")


def cameras():
    # Author local coordinates even for the cut planes. Translate only at the viewer boundary.
    views = {
        name: {"angle": [az, el]}
        for name, az, el in [
            ("south", 6, 13),
            ("shop-bearing", 54, 11),
            ("west", -65, 24),
            ("north", 167, 22),
            ("top", 0, 90),
        ]
    }
    views["section"] = {"angle": [-8, 9], "slices": [["z", -44, 0]]}
    views["roots"] = {"angle": [67, 67], "slices": [["y", -12, -5], ["x", -42, -10]]}
    views["garden"] = {"angle": [26, 49], "slices": [["y", 56, 76]]}
    for name, eye, look, fov in [
        ("approach", (-14, 3.62, 49), (-10, 6, 29), 68),
        ("fallen-bough", (-9, 2.62, 30), (-3, 4, 15), 74),
        ("heart", (0.5, 2.62, 12.5), (0, 9, -4), 79),
        ("rainwell", (0.5, 3.62, 4.5), (1, 26, -3), 90),
        ("cisterns", (-21.5, -6.38, 8.5), (-28, -6, -1), 78),
        ("gauge", (-22.5, -6.38, 0.5), (-27, -6.6, 0.5), 74),
        ("crossing", (15.5, 27.62, 10.5), (35, 29, 10), 69),
        ("observatory", (34.5, 27.62, 11.5), (38, 28, 5), 79),
        ("overlook", (-3.5, 46.62, 3.5), (1, 24, -2), 86),
        ("flower", (16.5, 64.62, 8.5), (16, 66, -3), 70),
        ("sunward", (23.5, 67.5, 7.5), (15, 64, -2), 76),
        ("bridge-side", (24.5, 32.5, 29.5), (29, 26, 7), 64),
        ("wellspring", (5.5, 4.62, 9.5), (-1, 7, -5), 79),
        ("fungi", (-23.5, -6.38, -7.5), (-18, -6, 1), 78),
        ("under-crown", (6.5, 71, 14.5), (14, 66, -2), 70),
        ("fork", (2, 61, 43), (-12, 65, 0), 79),
    ]:
        views[name] = {"eye": eye, "look": look, "fov": fov}
    for view in views.values():
        for key in ("eye", "look"):
            if key in view:
                view[key] = [round(v - lo, 2) for v, lo in zip(view[key], LOW)]
        for cut in view.get("slices", []):
            lo = LOW["xyz".index(cut[0])]
            cut[1] -= lo
            cut[2] -= lo
    save_json("views.json", views)


if __name__ == "__main__":
    drawing = {}
    draw_grove(drawing)
    anchors = draw_rooms(drawing)
    export(drawing)
    save_json("anchors.json", anchors)
    cameras()
