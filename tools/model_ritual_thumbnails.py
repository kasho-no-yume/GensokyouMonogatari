"""Bake/check every registered ritual GUI thumbnail from its existing inventory OBJ."""
import argparse
import json
import sys
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/gensokyou"
sys.path.insert(0, str(ROOT / "design"))
from _model_ritual_inventory import export_inventory


def montage(names, output):
    cell, columns = 168, 8
    sheet = Image.new("RGB", (cell * columns, cell * ((len(names) + columns - 1) // columns)), (36, 39, 46))
    draw = ImageDraw.Draw(sheet)
    for i, name in enumerate(sorted(names)):
        x, y = i % columns * cell, i // columns * cell
        image = Image.open(ASSETS / f"textures/item/model_ritual_thumbnails/{name}.png").convert("RGBA")
        image = image.resize((128, 128), Image.Resampling.NEAREST)
        sheet.paste(image, (x + 20, y + 4), image)
        label = name.replace("_", " ")
        if len(label) > 24:
            split = label.rfind(" ", 0, 24)
            if split > 0:
                label = label[:split] + "\n" + label[split + 1:]
        draw.text((x + 5, y + 134), label, fill=(230, 230, 235))
    output.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(output)
    print(f"Montage: {output.resolve()}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Rebake in memory and compare without writing")
    parser.add_argument("--only", nargs="+", help="Selected layout IDs (default: all selector variants)")
    parser.add_argument("--montage", nargs="?", const="build/model-ritual-thumbnails/montage.png", type=Path,
                        help="Also write a labeled preview sheet (optional output path)")
    args = parser.parse_args()
    if args.check and args.montage:
        parser.error("--check never writes files; use --montage in a generation run")
    selector = json.loads((ASSETS / "models/item/model_ritual_core.json").read_text(encoding="utf-8"))
    variants = {entry["model"].removeprefix("gensokyou:item/") for entry in selector["overrides"]}
    selected = set(args.only) if args.only else variants
    if selected - variants:
        parser.error(f"Unknown layout IDs: {sorted(selected - variants)}")
    faces = 0
    for name in sorted(selected):
        model = json.loads((ASSETS / f"models/item/{name}.json").read_text(encoding="utf-8"))
        base = model["base"] if model.get("loader") == "neoforge:separate_transforms" else model
        text = (ASSETS / base["model"].removeprefix("gensokyou:")).read_text(encoding="utf-8")
        atlas = ASSETS / f"textures/{base['textures']['atlas'].removeprefix('gensokyou:')}.png"
        export_inventory(name, base, text, atlas, ASSETS, args.check)
        faces += sum(line.startswith("f ") for line in text.splitlines())
    print(f"Ritual thumbnails {'PASS' if args.check else 'generated'}: {len(selected)} layouts, "
          f"64x64 RGBA, {faces} OBJ faces -> {2 * len(selected)} GUI quads")
    if args.montage:
        montage(selected, args.montage)


if __name__ == "__main__":
    main()
