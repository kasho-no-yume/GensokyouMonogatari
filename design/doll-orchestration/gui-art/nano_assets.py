"""Crop the user's text-free Nano Banana atlas without repainting its surfaces.

Crop, clean isolated alpha speckles, mask frame interiors, and prepare card rims.
Original source artwork is never changed. Run --check to verify all exports.
Dependencies: Pillow, numpy, opencv-python-headless (connected alpha components).
"""
from __future__ import annotations

import argparse
from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path

import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageOps


HERE = Path(__file__).resolve().parent
SOURCE = HERE / "nano banana"
OUT = HERE / "assets" / "nano"
REVIEW = HERE.parents[2] / "build" / "doll-gui-art" / "nano"

# Coordinates refer to the user's 1448 x 1086 text-free atlas, not the first atlas.
CROPS = {
    "identity.png": (5, 5, 277, 90),
    "global-state.png": (1164, 5, 1441, 96),
    "tab-task.png": (279, 29, 404, 94),
    "tab-editor.png": (403, 29, 534, 94),
    "stained-glass.png": (537, 0, 862, 90),
    "header-drapery.png": (862, 12, 1158, 91),
    "header-cloth.webp": (946, 49, 1073, 73),
    "frame-library.png": (8, 121, 266, 296),
    "frame-directory.png": (7, 296, 266, 472),
    "frame-settings.png": (1128, 124, 1440, 296),
    "frame-detail.png": (1129, 297, 1439, 473),
    "stage.png": (268, 129, 796, 473),
    "rainbow-valance.png": (797, 129, 1128, 235),
    "paper.webp": (57, 203, 227, 261),
    "button-new.png": (872, 354, 1075, 418),
    "search.png": (818, 416, 1120, 469),
    "card-action.png": (257, 485, 518, 724),
    "card-storage.png": (745, 484, 1010, 725),
    "card-value.png": (517, 485, 746, 645),
    "start.png": (22, 514, 246, 681),
    "end.png": (1017, 581, 1194, 646),
    "summary-running.png": (5, 743, 269, 851),
    "summary-idle.png": (266, 743, 522, 851),
    "summary-attention.png": (524, 746, 789, 850),
    "button-primary.png": (8, 904, 257, 982),
    "button.png": (267, 889, 384, 945),
    "button-stop.png": (422, 946, 574, 998),
    "portrait-frame.png": (1057, 786, 1114, 844),
    "core-tray.png": (1037, 746, 1440, 860),
    "spool.png": (1013, 508, 1087, 570),
    "badge-attention.png": (742, 889, 863, 945),
    "badge-running.png": (857, 889, 962, 945),
    "badge-waiting.png": (955, 889, 1069, 945),
    "badge-stopped.png": (739, 945, 853, 997),
    "badge-completed.png": (848, 945, 961, 998),
    "badge-paused.png": (956, 945, 1068, 998),
}
FRAME_INSETS = {
    "portrait-frame.png": (9, 7, 9, 9),
    "core-tray.png": (18, 19, 18, 18),
}


def clean_alpha(image):
    """Remove detached semi-transparent backdrop flecks, retain painted edges."""
    image = image.convert("RGBA")
    alpha = np.asarray(image.getchannel("A"))
    _, labels, stats, _ = cv2.connectedComponentsWithStats((alpha > 110).astype(np.uint8))
    keep = np.flatnonzero(stats[:, cv2.CC_STAT_AREA] >= 22)
    keep = keep[keep != 0]
    supported = np.isin(labels, keep).astype(np.uint8)
    supported = cv2.dilate(supported, np.ones((3, 3), dtype=np.uint8))
    image.putalpha(Image.fromarray(alpha * supported))
    return image


def encode(image, filename):
    buffer = BytesIO()
    if filename.endswith(".webp"):
        image.save(buffer, format="WEBP", quality=94, method=6)
    else:
        image.save(buffer, format="PNG", optimize=True)
    return buffer.getvalue()


def export(check=False):
    atlas_path = SOURCE / "图集无文字.png"
    atlas = Image.open(atlas_path).convert("RGBA")
    editor = Image.open(SOURCE / "操形.jpeg").convert("RGBA")
    assert atlas.size == (1448, 1086), "Recalibrate crops if the user changes atlas dimensions"
    assert editor.size == (1152, 864)
    files, crops, images = {}, {}, {}

    def add(name, box, *, source=atlas, alpha=True):
        image = source.crop(box)
        if alpha:
            image = clean_alpha(image)
        if name in FRAME_INSETS:
            left, top, right, bottom = FRAME_INSETS[name]
            mask = image.getchannel("A")
            ImageDraw.Draw(mask).rectangle((left, top, image.width - right, image.height - bottom), fill=0)
            image.putalpha(mask)
        files[name] = encode(image, name)
        images[name] = image
        crops[name] = {"source": "图集无文字.png" if source is atlas else "操形.jpeg", "crop": box}
        if name in FRAME_INSETS:
            crops[name]["frame_insets"] = FRAME_INSETS[name]

    for name, box in CROPS.items():
        add(name, box, alpha=not name.endswith(".webp"))

    # Replace the painted gems with matching pieces of straight rim. The UI
    # supplies square ports, independently of the card's height or exit count.
    for kind in ("action", "storage"):
        source_name = f"card-{kind}.png"
        name = f"card-{kind}-rim.png"
        rim = images[source_name].copy()
        patches = []
        for top, bottom in ((0, 35), (204, rim.height)):
            box = (151, top, 191, bottom)
            paste_at = (109, top)
            rim.paste(rim.crop(box), paste_at)
            patches.append({"crop": box, "paste_at": paste_at})
        files[name] = encode(rim, name)
        images[name] = rim
        crops[name] = {**crops[source_name], "rim_patches": patches}

    # Unoccupied pieces of the mockup provide its parchment and star-chart motifs.
    chart = editor.crop((270, 411, 490, 685))
    mask = Image.new("L", chart.size)
    ImageDraw.Draw(mask).rectangle((22, 24, chart.width - 23, chart.height - 25), fill=210)
    chart.putalpha(mask.filter(ImageFilter.GaussianBlur(15)))
    files["star-chart.png"] = encode(chart, "star-chart.png")
    images["star-chart.png"] = chart
    crops["star-chart.png"] = {"source": "操形.jpeg", "crop": [270, 411, 490, 685], "edge_feather": 15}
    add("canvas-paper.webp", (302, 628, 530, 755), source=editor, alpha=False)
    # The mockup's five illustrated work symbols contain no labels or numbers.
    for kind, box in {
        "take": (39, 239, 68, 270),
        "put": (38, 297, 68, 327),
        "move": (38, 354, 68, 386),
        "wait": (38, 412, 68, 444),
        "notify": (38, 470, 68, 503),
    }.items():
        add(f"glyph-{kind}.webp", box, source=editor, alpha=False)

    for index, color in enumerate(["red", "blue", "green", "violet", "gold"]):
        x = 1074 + index * 47
        add(f"medal-{color}.png", (x, 885, x + 46, 947))
    for index, color in enumerate(["red", "orange", "gold", "green", "cyan", "violet", "white"]):
        x = 1218 + index * 30
        add(f"gem-{color}.png", (x, 950, x + 30, 998))

    manifest = {
        "source_size": list(atlas.size),
        "atlas": "图集无文字.png",
        "sources": {p.name: sha256(p.read_bytes()).hexdigest() for p in [atlas_path, SOURCE / "操形.jpeg", SOURCE / "任务.jpeg"]},
        "processing": "Crop the user-cleaned atlas; remove disconnected alpha speckles; mask dynamic portrait/frame interiors; splice straight card rims from the same artwork for live ports.",
        "assets": {name: {**crops[name], "size": list(images[name].size), "sha256": sha256(data).hexdigest()}
                   for name, data in files.items()},
    }
    files["manifest.json"] = (json.dumps(manifest, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
    if check:
        stale = [name for name, data in files.items() if not (OUT / name).exists() or (OUT / name).read_bytes() != data]
        if stale:
            raise SystemExit("Stale Nano assets: " + ", ".join(stale))
        print(f"Verified {len(images)} extracted assets and source hashes")
        return
    OUT.mkdir(parents=True, exist_ok=True)
    for name, data in files.items():
        (OUT / name).write_bytes(data)
    REVIEW.mkdir(parents=True, exist_ok=True)
    tiles = Image.new("RGB", (1040, ((len(images) + 3) // 4) * 180), "#ddd3c6")
    draw = ImageDraw.Draw(tiles)
    for index, (name, image) in enumerate(images.items()):
        thumb = ImageOps.contain(image.convert("RGBa"), (242, 145), Image.Resampling.LANCZOS).convert("RGBA")
        x, y = index % 4 * 260, index // 4 * 180
        tiles.paste(thumb, (x + (260 - thumb.width) // 2, y + 5), thumb)
        draw.text((x + 8, y + 155), name, fill="#4a3b2d")
    tiles.save(REVIEW / "extracted-contact-sheet.png")
    print(f"Exported {len(images)} user-cleaned atlas crops to {OUT}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    export(parser.parse_args().check)
