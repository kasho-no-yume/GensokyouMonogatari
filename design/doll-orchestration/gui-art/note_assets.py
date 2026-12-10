"""Derive pen-free note materials from workshop-paper.png with source-image patches."""
from pathlib import Path

from PIL import Image, ImageChops, ImageFilter, ImageOps


HERE = Path(__file__).resolve().parent
OUT = HERE / "assets"


def export():
    source = Image.open(HERE.parent / "workshop-paper.png").convert("RGB")
    # Replace the pen and its shadow with the intact opposite paper corner.
    mask = Image.new("L", source.size)
    mask.paste(255, (350, 278, source.width, source.height))
    mask = mask.filter(ImageFilter.GaussianBlur(9))
    repaired = Image.composite(ImageOps.mirror(source), source, mask)

    # The source's blue cloth is outside the cream sheet and red ribbon.
    red, _, blue = repaired.split()
    cloth = ImageChops.subtract(blue, red).point(lambda value: min(255, max(0, (value - 5) * 24)))
    paper = repaired.convert("RGBA")
    paper.putalpha(ImageOps.invert(cloth))
    paper.crop((8, 4, 504, 504)).save(OUT / "note-sheet.png", optimize=True)

    # Reuse a quiet paper strip on task rows and a real weave behind the core pool.
    repaired.crop((40, 98, 468, 278)).save(OUT / "note-paper.webp", quality=94, method=6)
    source.crop((0, 118, 12, 286)).save(OUT / "workshop-cloth.webp", quality=95, method=6)
    print("Exported note-sheet.png, note-paper.webp and workshop-cloth.webp")


if __name__ == "__main__":
    export()
