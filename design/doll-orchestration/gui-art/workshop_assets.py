"""Extract review sprites from the existing doll render and local Minecraft client.

No new character painting: dolls are crops of ../doll_model_preview.png.
Vanilla textures are used only by this design prototype.
"""
from pathlib import Path
from zipfile import ZipFile
from io import BytesIO
from PIL import Image, ImageChops, ImageDraw

HERE = Path(__file__).resolve().parent
OUT = HERE / "workshop"
CLIENT = Path.home() / ".gradle/caches/neoformruntime/artifacts/minecraft_1.21.1_client.jar"


def main():
    OUT.mkdir(exist_ok=True)
    sheet = Image.open(HERE.parent / "doll_model_preview.png").convert("RGB")
    dolls = {"red": (1, 1, 219, 278), "blue": (221, 1, 439, 278),
             "violet": (441, 1, 659, 278), "gold": (661, 1, 879, 278),
             "green": (1, 310, 219, 585), "pink": (221, 310, 439, 585)}
    for name, box in dolls.items():
        crop = sheet.crop(box)
        flooded = crop.copy()
        marker = (0, 255, 0)
        for corner in ((0, 0), (crop.width - 1, 0), (0, crop.height - 1), (crop.width - 1, crop.height - 1)):
            ImageDraw.floodfill(flooded, corner, marker, thresh=12)
        alpha = ImageChops.difference(flooded, Image.new("RGB", crop.size, marker)).convert("L").point(lambda v: 255 if v else 0)
        crop = crop.convert("RGBA")
        crop.putalpha(alpha)
        crop = crop.crop(alpha.getbbox())
        crop.thumbnail((128, 248), Image.Resampling.LANCZOS)
        canvas = Image.new("RGBA", (144, 256))
        canvas.paste(crop, ((144 - crop.width) // 2, 252 - crop.height))
        canvas.save(OUT / f"doll-{name}.png", optimize=True)
    textures = {
        "diamond": "item/diamond", "book": "item/book", "bell": "item/bell",
        "clock": "item/clock_00", "log": "block/oak_log", "sand": "block/sand",
        "glass": "block/glass", "string": "item/string", "paper": "item/paper",
        "feather": "item/feather", "redstone": "item/redstone", "iron": "item/iron_ingot",
        "planks": "block/dark_oak_planks", "bench": "block/crafting_table_front",
        "furnace": "block/furnace_front", "furnace-lit": "block/furnace_front_on",
        "stone": "block/stone_bricks", "grass": "block/grass_block_side",
        "compass": "item/compass_16", "chest-atlas": "entity/chest/normal",
    }
    with ZipFile(CLIENT) as jar:
        for name, source in textures.items():
            with Image.open(BytesIO(jar.read(f"assets/minecraft/textures/{source}.png"))) as image:
                image.crop((0, 0, image.width, image.width)).save(OUT / f"{name}.png")
        chest = Image.open(BytesIO(jar.read("assets/minecraft/textures/entity/chest/normal.png"))).convert("RGBA")
        front = Image.new("RGBA", (16, 16))
        front.paste(chest.crop((14, 14, 28, 19)), (1, 1))
        front.paste(chest.crop((14, 34, 28, 44)), (1, 6))
        front.paste(chest.crop((1, 1, 3, 5)), (7, 5))
        front.save(OUT / "chest.png")
    print(f"Extracted six doll renders and {len(textures) + 1} vanilla textures to {OUT}")


if __name__ == "__main__":
    main()
