"""Export the Kaggle task-page skin and matching color states."""
from __future__ import annotations

import argparse
from pathlib import Path

import cv2
import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageOps


HERE = Path(__file__).resolve().parent
SOURCE = HERE / "raw" / "task-skin.webp"
OUT = HERE / "assets" / "nano"


def extract(sheet):
    rgb = np.asarray(sheet).astype(np.int16)
    red, green, blue = rgb.transpose(2, 0, 1)
    excess = blue - np.maximum(red, green)
    foreground = (excess < 28).astype(np.uint8)
    _, labels, regions, _ = cv2.connectedComponentsWithStats(foreground)
    candidates = sorted(regions[1:], key=lambda box: box[cv2.CC_STAT_AREA], reverse=True)[:2]
    if len(candidates) != 2 or min(box[cv2.CC_STAT_AREA] for box in candidates) < 10_000:
        raise ValueError("Expected two separate objects against a cobalt background")
    alpha = np.clip((40 - excess) * 255 / 32, 0, 255).astype(np.uint8)
    for x, y, w, h, _ in sorted(candidates, key=lambda box: box[1]):
        bounds = np.s_[y:y + h, x:x + w]
        plate_rgb = rgb[bounds].astype(np.uint8)
        plate_alpha = alpha[bounds].copy()
        # Cobalt in painted highlights can key out tiny spots in the solid rim.
        # Keep the exterior antialiasing, and restore those spots inside the silhouette.
        solid = (plate_alpha > 127).astype(np.uint8)
        solid = cv2.morphologyEx(solid, cv2.MORPH_CLOSE, np.ones((7, 7), dtype=np.uint8))
        contours, _ = cv2.findContours(solid, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
        silhouette = cv2.drawContours(np.zeros_like(solid), [max(contours, key=cv2.contourArea)], -1, 1, -1)
        interior = cv2.erode(silhouette, np.ones((3, 3), dtype=np.uint8)).astype(bool)
        repair = (interior & (plate_alpha < 225)).astype(np.uint8)
        plate_rgb = cv2.inpaint(plate_rgb, repair, 3, cv2.INPAINT_TELEA)
        plate_alpha[interior] = 255
        image = Image.fromarray(plate_rgb).convert("RGBA")
        image.putalpha(Image.fromarray(plate_alpha))
        yield image


def tint(image, inset, shadow, highlight, strength):
    """Tint the enamel across the whole face while retaining its painted metal rim."""
    x, y = inset
    mask = Image.new("L", image.size)
    ImageDraw.Draw(mask).rounded_rectangle((x, y, image.width - x - 1, image.height - y - 1),
                                           radius=min(x, y), fill=strength)
    mask = mask.filter(ImageFilter.GaussianBlur(2))
    luminance = ImageOps.grayscale(image)
    enamel = ImageOps.colorize(luminance, shadow, highlight, blackpoint=85, whitepoint=250)
    result = Image.composite(enamel, image.convert("RGB"), mask)
    result.putalpha(image.getchannel("A"))
    return result


def resized(image, size):
    return image.convert("RGBa").resize(size, Image.Resampling.LANCZOS).convert("RGBA")


def export(check):
    with Image.open(SOURCE) as image:
        button, tile = extract(image.convert("RGB"))
    if button.width < 2.5 * button.height or not .83 < tile.width / tile.height < 1.2:
        raise ValueError(f"Unexpected button/tile proportions: {button.size}, {tile.size}")
    button = resized(button, (384, 96))
    tile = resized(tile, (128, 128))
    images = {
        "task-button.png": button,
        "task-button-selected.png": tint(button, (14, 11), "#755589", "#ebd6f5", 247),
        "task-button-start.png": tint(button, (14, 11), "#427356", "#ddf0db", 232),
        "task-button-pause.png": tint(button, (14, 11), "#97653a", "#ffe3aa", 224),
        "task-button-stop.png": tint(button, (14, 11), "#aa5750", "#f9cfc4", 240),
        "task-stand-idle.png": tile,
        "task-stand-busy.png": tint(tile, (8, 8), "#255d42", "#88c9a2", 255),
    }
    for name, image in images.items():
        path = OUT / name
        if check:
            with Image.open(path) as existing:
                if ImageChops.difference(image, existing.convert("RGBA")).getbbox(alpha_only=False):
                    raise SystemExit(f"Stale task skin: {path}")
        else:
            image.save(path, optimize=True)
    print(f"{'Verified' if check else 'Exported'} {len(images)} task skin assets")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    export(parser.parse_args().check)
