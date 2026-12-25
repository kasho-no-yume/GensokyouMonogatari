"""Adapt the approved Nano Banana components to the desktop terminal's logical pixels.

Default: write review assets and a contact sheet under build/doll-gui-art/desktop.
--write-assets: publish the reviewed PNGs and their layout metadata.
--check: verify the published bytes against the original component sources.
Only crops, premultiplied resampling and nine-slice adaptation are performed.
"""
from __future__ import annotations

import argparse
from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont, ImageOps
import cv2
import numpy as np


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "design/doll-orchestration/gui-art/assets/nano"
REVIEW = ROOT / "build/doll-gui-art/desktop"
TARGET = ROOT / "src/main/resources/assets/gensokyou/textures/gui/doll_terminal/desktop"

# name: (source insets L/T/R/B, logical insets L/T/R/B, canonical output size,
#        content safe insets L/T/R/B). The latter also documents header clearance.
SLICES = {
    # Match each panel's actual width. Keep the bows and the entire lower scrollwork
    # in the fixed caps; only a single scanline of the gold rails can grow vertically.
    "frame-library": ((45, 105, 45, 69), (31, 72, 31, 47), (176, 120), (22, 50, 22, 28)),
    "frame-directory": ((45, 104, 45, 71), (27, 63, 27, 43), (158, 107), (22, 42, 22, 28)),
    "frame-settings": ((46, 122, 46, 49), (32, 84, 32, 34), (216, 119), (23, 50, 23, 28)),
    "frame-detail": ((46, 122, 46, 53), (34, 91, 34, 40), (232, 132), (22, 59, 22, 28)),
    "core-tray": ((38, 38, 38, 38), (38, 38, 38, 38), (403, 114), (24, 24, 24, 24)),
    "card-action-rim": ((37, 38, 37, 35), (32, 33, 32, 30), (224, 184), (25, 48, 25, 30)),
    "card-storage-rim": ((37, 38, 37, 35), (32, 33, 32, 30), (224, 184), (25, 48, 25, 30)),
    "card-value": ((37, 38, 37, 35), (23, 25, 23, 24), (166, 120), (20, 40, 20, 24)),
    "button-primary": ((40, 17, 40, 17), (17, 7, 17, 7), (166, 33), (18, 7, 18, 7)),
    "button-new": ((34, 18, 34, 18), (34, 18, 34, 18), (203, 64), (40, 18, 40, 18)),
    **{name: ((34, 24, 34, 24), (12, 9, 12, 9), (152, 36), (14, 8, 14, 8)) for name in
       ("task-button", "task-button-start", "task-button-pause", "task-button-stop", "task-button-selected")},
}
FIXED = {
    "identity": (233, 66), "global-state": (237, 78),
    "tab-task": (120, 62), "tab-editor": (120, 60),
    "stained-glass": (152, 42), "header-drapery": (296, 79), "header-cloth": (127, 24),
    "start": (140, 104), "end": (170, 62),
    "summary-running": (340, 77), "summary-idle": (340, 77), "summary-attention": (340, 77),
    "star-chart": (320, 399), "canvas-paper": (1100, 840), "paper": (170, 58),
    "task-stand-busy": (36, 36), "task-stand-idle": (36, 36),
    "portrait-frame": (44, 44),
    **{f"badge-{name}": (68, 26) for name in ("running", "waiting", "attention", "paused", "completed", "stopped")},
    **{f"medal-{name}": (15, 21) for name in ("gold", "green", "red", "blue", "violet")},
    **{f"glyph-{name}": (27, 29) for name in ("take", "put", "move", "wait", "notify")},
}


def resize(image: Image.Image, size: tuple[int, int]) -> Image.Image:
    return image.convert("RGBa").resize(size, Image.Resampling.LANCZOS).convert("RGBA")


def sliced(image, source_insets, target_insets, size):
    """Resample each source piece once; runtime corners are then drawn 1:1."""
    sl, st, sr, sb = source_insets
    dl, dt, dr, db = target_insets
    sx, sy = (0, sl, image.width - sr, image.width), (0, st, image.height - sb, image.height)
    dx, dy = (0, dl, size[0] - dr, size[0]), (0, dt, size[1] - db, size[1])
    result = Image.new("RGBA", size)
    for row in range(3):
        for col in range(3):
            piece = image.crop((sx[col], sy[row], sx[col + 1], sy[row + 1]))
            result.paste(resize(piece, (dx[col + 1] - dx[col], dy[row + 1] - dy[row])), (dx[col], dy[row]))
    return result


def clear_connected_glyph_backdrop(image):
    """Remove the JPEG paper field while retaining enclosed paper-colored details."""
    rgba = np.asarray(image.convert("RGBA"), dtype=np.uint8).copy()
    rgb = rgba[:, :, :3].astype(np.int16)
    corners = np.concatenate((rgb[:3, :3].reshape(-1, 3), rgb[:3, -3:].reshape(-1, 3),
                              rgb[-3:, :3].reshape(-1, 3), rgb[-3:, -3:].reshape(-1, 3)))
    background = np.median(corners, axis=0)
    distance = np.max(np.abs(rgb - background), axis=2).astype(np.uint8)
    _, labels = cv2.connectedComponents((distance <= 78).astype(np.uint8), connectivity=8)
    edge_labels = {int(label) for label in np.unique(np.concatenate((labels[0], labels[-1], labels[:, 0], labels[:, -1]))) if label > 0}
    backdrop = np.isin(labels, list(edge_labels))
    rgba[:, :, 3] = np.where(backdrop, np.clip((distance.astype(np.int16) - 24) * 255 // 54, 0, 255), 255).astype(np.uint8)
    return Image.fromarray(rgba)


def export(check=False, write_assets=False):
    files, images, entries = {}, {}, {}
    source_manifest = json.loads((SOURCE / "manifest.json").read_text(encoding="utf-8"))["assets"]

    def add(name, image, source_path, crop=None, insets=(0, 0, 0, 0), safe=(0, 0, 0, 0), source_insets=None):
        data = BytesIO()
        image.save(data, format="PNG", optimize=True)
        files[name + ".png"] = data.getvalue()
        images[name] = image
        entry = {
            "source": source_path.relative_to(ROOT).as_posix(),
            "sourceSha256": sha256(source_path.read_bytes()).hexdigest(),
            "size": list(image.size), "slices": list(insets), "contentInsets": list(safe),
            "sha256": sha256(data.getvalue()).hexdigest(),
        }
        if crop is not None:
            entry["crop"] = list(crop)
        if source_insets is not None:
            entry["sourceSlices"] = list(source_insets)
        original = source_manifest.get(source_path.name)
        if original:
            entry["atlasCrop"] = original.get("crop")
        entries[name] = entry

    def source(name):
        path = SOURCE / (name + ".png")
        if not path.exists():
            path = SOURCE / (name + ".webp")
        return path, Image.open(path).convert("RGBA")

    for name, (src, dst, size, safe) in SLICES.items():
        path, image = source(name)
        add(name, sliced(image, src, dst, size), path, insets=dst, safe=safe, source_insets=src)
    for name, size in FIXED.items():
        path, image = source(name)
        if name.startswith("glyph-"):
            image = clear_connected_glyph_backdrop(image)
        if name == "canvas-paper":
            image = ImageOps.fit(image.convert("RGBa"), size, Image.Resampling.LANCZOS).convert("RGBA")
        else:
            image = resize(image, size)
        add(name, image, path)

    quill = SOURCE.parent / "icon-quill.webp"
    with Image.open(quill) as image:
        add("tab-quill", ImageOps.contain(image.convert("RGBA"), (24, 23), Image.Resampling.LANCZOS), quill)

    # Separate tied corners from the straight lower columns. The central swag
    # repeats horizontally; only the vertical straight column pieces stretch.
    path, stage = source("stage")
    for name, crop, size in (
        ("stage-left-top", (0, 0, 176, 324), (106, 194)),
        ("stage-right-top", (352, 0, 528, 324), (106, 194)),
        ("stage-left-column", (0, 324, 176, 325), (106, 1)),
        ("stage-right-column", (352, 324, 528, 325), (106, 1)),
        ("stage-left-bottom", (0, 325, 176, 344), (106, 11)),
        ("stage-right-bottom", (352, 325, 528, 344), (106, 11)),
        ("stage-swag", (176, 0, 352, 64), (106, 38)),
    ):
        add(name, resize(stage.crop(crop), size), path, crop=crop)

    manifest = {"version": 1, "referenceViewport": [1920, 1080],
                "processing": "Approved components; per-piece premultiplied Lanczos; 1:1 logical corners; standard alpha blend at runtime.",
                "assets": entries}
    files["manifest.json"] = (json.dumps(manifest, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
    if check:
        stale = [name for name, data in files.items() if not (TARGET / name).exists() or (TARGET / name).read_bytes() != data]
        if stale:
            raise SystemExit("Stale desktop terminal assets: " + ", ".join(stale))
        print(f"Verified {len(images)} desktop terminal PNGs and slice metadata")
        return

    destination = TARGET if write_assets else REVIEW / "assets"
    destination.mkdir(parents=True, exist_ok=True)
    for name, data in files.items():
        (destination / name).write_bytes(data)
    REVIEW.mkdir(parents=True, exist_ok=True)
    sheet = Image.new("RGB", (1200, ((len(images) + 3) // 4) * 196), "#e9e1d2")
    draw = ImageDraw.Draw(sheet)
    font = ImageFont.truetype("C:/Windows/Fonts/arial.ttf", 14) if Path("C:/Windows/Fonts/arial.ttf").exists() else ImageFont.load_default()
    for index, (name, image) in enumerate(images.items()):
        tile = ImageOps.contain(image.convert("RGBa"), (284, 158), Image.Resampling.LANCZOS).convert("RGBA")
        x, y = index % 4 * 300, index // 4 * 196
        sheet.paste(tile, (x + (300 - tile.width) // 2, y + 4), tile)
        draw.text((x + 8, y + 166), f"{name}  {image.width}x{image.height}", fill="#503c29", font=font)
    sheet.save(REVIEW / "components.png")
    print(f"Exported {len(images)} desktop terminal PNGs to {destination}")
    print(f"Review: {REVIEW / 'components.png'}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--check", action="store_true")
    group.add_argument("--write-assets", action="store_true")
    args = parser.parse_args()
    export(args.check, args.write_assets)
