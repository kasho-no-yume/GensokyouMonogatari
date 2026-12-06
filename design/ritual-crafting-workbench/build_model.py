"""Build the editable 3x3 ritual workbench and reproducible runtime OBJ assets."""
import argparse
import base64
import io
import json
import sys
from collections import defaultdict
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE.parent))
sys.path.insert(0, str(ROOT / "tools"))
from _bbmodel_kit import (ModelBuilder, make_bbmodel_doc, compute_stats, extract_scene_faces,
                         render_view, cube_world_faces, mesh_world_faces, kf)
from _mesh_winding import outward_mesh
from gen_tex import load_data_file, render

NAME = "ritual_crafting_workbench"
ASSETS = ROOT / "src/main/resources/assets/gensokyou"
ATLAS = f"gensokyou:block/{NAME}_atlas"


def atlas():
    image = Image.new("RGBA", (256, 256), (48, 32, 43, 255))
    source, entries = load_data_file(ROOT / "tools/textures/ritual_workbench.py")
    uv = {}
    for n, (name, palette, rows) in enumerate(entries):
        x, y = n % 8 * 32, n // 8 * 32
        image.paste(render(palette, rows, source, name), (x, y))
        uv[name.removeprefix("block/ritual_workbench_")] = (x, y, x + 16, y + 16)
    return image, uv


def build(uv):
    m = ModelBuilder(NAME, "ritual-workbench", uv)
    m.push_group("frame")
    # Continuous chamfered outline, with a thin bronze reveal around the wood.
    m.profile_mesh("chamfered_desk", (0, 10.5, 0), 8,
                   [(0, 20.7), (1.0, 22.7), (3.0, 22.7), (3.65, 21.8)],
                   ["wood", "wood", "brass"], caps=("wood", "wood"),
                   phase_deg=22.5, scale_xz=(1, .96))
    for x in (-17.5, 17.5):
        for z in (-16, 16):
            m.cube(f"leg_{x}_{z}", (x, 5.6, z), (3.6, 11.2, 3.6), "wood")
            m.cube(f"foot_{x}_{z}", (x, 1.0, z), (5, 2, 5), "wood", "brass")
            m.cube(f"ferrule_{x}_{z}", (x, 3.0, z), (3.9, 1.2, 3.9), "brass")
        m.cube(f"side_stretcher_{x}", (x, 4.6, 0), (2.3, 2.2, 32), "wood")
        m.cube(f"rear_upright_{x}", (x, 20.2, -18.2), (2.6, 15.2, 2.6), "wood")
        m.cube(f"post_cap_{x}", (x, 28, -18.2), (4.2, 1.4, 4.2), "brass")
    m.cube("rear_stretcher", (0, 5.2, -16), (35, 2.4, 2.4), "wood")
    m.cube("scroll_rail", (0, 26.8, -18.2), (42, 2.2, 2.8), "wood", "brass")
    m.cube("rail_inlay", (0, 26.85, -16.72), (38, .65, .2), "brass")
    # The inset echoes the real 9x9 crafting surface; all 81 cells remain readable.
    m.cube("stone_inset", (0, 14.3, 2.5), (31, 1.25, 31), "stone")
    for i in range(10):
        p = -13.5 + i * 3
        m.cube(f"matrix_x_{i}", (p, 14.97, 3), (.12, .08, 27.12), "ink")
        m.cube(f"matrix_z_{i}", (0, 14.97, p + 3), (27.12, .08, .12), "ink")
    for x, z in ((-15.25, -12.75), (15.25, -12.75), (-15.25, 17.75), (15.25, 17.75)):
        m.cube(f"inset_corner_{x}_{z}", (x, 15.03, z), (.9, .15, .9), "brass")
    # Small fixed seals keep the broad array legible from the player's view.
    for x, z in ((0, 3), (-9, -6), (9, -6), (-9, 12), (9, 12)):
        m.cube(f"array_seal_{x}_{z}", (x, 15.07, z), (1.5, .1, 1.5), "rose",
               rotation=(0, 45, 0))
    m.cube("front_ruler", (0, 14.5, 20.0), (25, .5, .6), "brass")
    for i in range(13):
        m.cube(f"ruler_mark_{i}", (-12 + i * 2, 14.8, 20), (.12, .1, .75 if i % 3 == 0 else .4), "ink")
    # Scrolls sit in the side wings rather than covering recipe cells.
    for i, z in enumerate((-5, 0, 5)):
        m.profile_mesh(f"rolled_scroll_{i}", (-19.2, 15.5, z), 8,
                       [(-3.7, 1.0), (3.7, 1.0)], ["paper"], caps=("wood", "wood"),
                       rotation=(90, 0, 0))
        m.cube(f"scroll_tie_{i}", (-19.2, 15.5, z), (2.1, 2.1, .5), "rose")
    m.profile_mesh("ink_stone", (19.1, 14.25, 5), 8,
                   [(0, 2.15), (1.2, 2.15), (1.35, 1.6)], ["ink", "brass"], caps=("ink", "ink"))
    m.cube("brush", (18.9, 15.9, 11), (.55, .55, 8.5), "wood", "brass", rotation=(0, -18, 0))
    m.cube("brush_tip", (17.55, 15.9, 15.0), (.8, .65, 1.6), "ink", rotation=(0, -18, 0))
    m.pop_group()
    tracks = {}
    for i, x in enumerate((-10.5, 0, 10.5)):
        name = f"charm_{i}"
        m.push_group(name, origin=(x, 25.4, -17.9))
        m.cube(f"hanging_paper_{i}", (x, 21.7, -17.9), (4.8, 7.4, .16), "talisman")
        m.cube(f"paper_pin_{i}", (x, 25.4, -17.9), (1.3, .7, .6), "brass")
        m.pop_group()
        tracks[name] = [kf(m.ns, "rotation", t, a, 0, 0, f"{name}_{n}")
                        for n, (t, a) in enumerate(((0, 0), (1.5, 5 if i % 2 == 0 else -4),
                                                   (3, 0), (4.5, -5 if i % 2 == 0 else 4), (6, 0)))]
    return m, [{"name": "idle", "length": 6, "tracks": tracks}]


def obj(faces, inventory=False):
    vertices, uvs, rows = {}, {}, []
    origin = np.array([.5, -14.35 / 64, .5]) if inventory else np.array([.5, 0, .5])
    for points, tex in faces:
        face = []
        for point, uv in zip(points / (64 if inventory else 16) + origin, tex):
            vi = vertices.setdefault(tuple(np.round(point, 6)), len(vertices) + 1)
            ti = uvs.setdefault(tuple(np.round(uv / 256, 6)), len(uvs) + 1)
            face.append(f"{vi}/{ti}")
        rows.append("f " + " ".join(face))
    return ("mtllib workbench.mtl\n" + "\n".join("v %g %g %g" % p for p in vertices)
            + "\n" + "\n".join("vt %g %g" % p for p in uvs)
            + "\nusemtl workbench\n" + "\n".join(rows) + "\n")


def runtime(doc):
    elements = {e["uuid"]: e for e in doc["elements"]}
    parts = defaultdict(list)

    def walk(node, parents, part):
        if isinstance(node, dict):
            part = node["name"] if node["name"].startswith("charm_") else part
            for child in node["children"]:
                walk(child, parents + [node], part)
        else:
            element = elements[node]
            if element["type"] == "mesh":
                element, _ = outward_mesh(element)
                faces = mesh_world_faces(element, parents)
            else:
                faces = cube_world_faces(element, parents)
            parts[part].extend(faces)
    for node in doc["outliner"]:
        walk(node, [], "body")
    return parts


def overview(doc, image, stats):
    faces = extract_scene_faces(doc)
    lo, hi = np.array(stats["bbox_min_units"]), np.array(stats["bbox_max_units"])
    center, span = (lo + hi) / 2, float(max(hi - lo) * 1.18)
    sheet = Image.new("RGB", (1268, 844), (42, 48, 60))
    for n, (label, yaw, pitch) in enumerate((("Front (+Z)", 0, 10), ("Side (+X)", 90, 10),
                                            ("Top", 0, 88), ("Player view", 32, 22), ("Rear view", 210, 20))):
        view = render_view(faces, np.array(image), 420, 420, center, span, yaw, pitch, f"Ritual Workbench | {label}")
        sheet.paste(view, ((n % 3) * 424, (n // 3) * 424))
    panel = Image.new("RGB", (420, 420), (24, 28, 36))
    draw = ImageDraw.Draw(panel)
    lines = ["Ritual Workshop", "3 x 3 footprint / +Z front", "Model: 2.84 x 2.72 x 1.79 blocks",
             "Occupied: 9 lower + 3 rear upper cells", "One inventory: 81 inputs + 1 result",
             "Idle: paper sway / 6 seconds", "560 faces: 524 static / 36 animated",
             "Dark wood / pale stone / brass / rose ink", "Editable source: ritual_crafting_workbench.bbmodel"]
    for n, line in enumerate(lines):
        draw.text((14, 20 + n * 28), line, fill=(214, 230, 248), font_size=13)
    sheet.paste(panel, (848, 424))
    sheet.save(HERE / "overview.png")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()

    def write(path, value):
        data = value if isinstance(value, bytes) else value.encode("utf-8")
        if args.check:
            actual = path.read_bytes() if isinstance(value, bytes) else path.read_text(encoding="utf-8")
            assert actual == value, f"Stale asset: {path}"
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)

    def js(path, value):
        write(path, json.dumps(value, ensure_ascii=False, separators=(",", ":")) + "\n")

    image, uv = atlas()
    buffer = io.BytesIO()
    image.save(buffer, format="PNG")
    atlas_bytes = buffer.getvalue()
    m, clips = build(uv)
    doc = make_bbmodel_doc(m, f"{NAME}_atlas.png", base64.b64encode(atlas_bytes).decode("ascii"), clips)
    js(HERE / f"{NAME}.bbmodel", doc)
    write(HERE / f"{NAME}_atlas.png", atlas_bytes)
    write(ASSETS / f"textures/block/{NAME}_atlas.png", atlas_bytes)
    stats = compute_stats(doc, [])
    # All animated paper stays inside the taller and wider static rack/desk hull.
    stats["anim_max_blocks"] = stats["static_size_blocks"]
    stats["clearance_blocks"] = [3, 2, 3]
    stats["occupied_cells"] = 12
    js(HERE / "stats.json", stats)
    parts = runtime(doc)
    folder = ASSETS / f"models/block/{NAME}"
    write(folder / "workbench.mtl", "newmtl workbench\nKd 1 1 1\nmap_Kd #atlas\n")
    for part, faces in {**parts, "inventory": sum(parts.values(), [])}.items():
        write(folder / f"{part}.obj", obj(faces, part == "inventory"))
        model = {"parent": "minecraft:block/block", "loader": "neoforge:obj",
                 "model": f"gensokyou:models/block/{NAME}/{part}.obj", "automatic_culling": False,
                 "textures": {"particle": ATLAS, "atlas": ATLAS}}
        if part == "inventory":
            model["display"] = {"gui": {"rotation": [30, 225, 0], "translation": [0, 6, 0], "scale": [.9] * 3},
                                 "ground": {"translation": [0, 3, 0], "scale": [.65] * 3},
                                 "fixed": {"rotation": [0, 180, 0], "scale": [1.1] * 3}}
            js(ASSETS / f"models/item/{NAME}.json", model)
        else:
            js(folder / f"{part}.json", model)
    js(ASSETS / f"models/block/{NAME}.json", {"parent": f"gensokyou:block/{NAME}/body"})
    js(folder / "empty.json", {"textures": {"particle": ATLAS}, "elements": []})
    js(ASSETS / f"blockstates/{NAME}.json", {"variants": {
        f"facing={facing}": {"model": f"gensokyou:block/{NAME}/body", "y": angle}
        for facing, angle in (("south", 0), ("west", 90), ("north", 180), ("east", 270))}})
    js(ASSETS / f"blockstates/{NAME}_part.json", {
        "multipart": [{"apply": {"model": f"gensokyou:block/{NAME}/empty"}}]})
    if not args.check:
        overview(doc, image, stats)
    print(f"{NAME}: {len(doc['elements'])} elements; {sum(len(v) for v in parts.values())} faces; idle=6s; reproducible={args.check}")


if __name__ == "__main__":
    main()
