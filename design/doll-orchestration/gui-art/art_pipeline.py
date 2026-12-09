"""Prepare genpic requests and export illustrated GUI sprites (Pillow postprocessing only)."""
from __future__ import annotations

import argparse
import base64
import importlib.util
import json
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageStat

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parents[2]
BUILD = PROJECT / "build" / "doll-gui-art"
CONFIG = json.loads((HERE / "generation.json").read_text(encoding="utf-8"))
NAMES = tuple(CONFIG["requests"])


def save_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def prepare():
    """Draw only layout guides; diffusion supplies all painted material and ornament."""
    BUILD.mkdir(parents=True, exist_ok=True)
    spec = importlib.util.spec_from_file_location("genpic_client", PROJECT / "tools" / "genpic_client.py")
    client = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(client)
    reference = (HERE / CONFIG["reference"]).resolve()
    for name, request in CONFIG["requests"].items():
        draft = Image.new("RGB", tuple(request["size"]), "#292533")
        draw = ImageDraw.Draw(draft)
        if name == "components":
            colors = ["#f3edf3", "#f6f1f6", "#306b69", "#51416f", "#f6eee6", "#51416f"]
            for box, color in zip(CONFIG["components"].values(), colors):
                x0, y0, x1, y1 = box
                draw.rectangle((x0, y0, x1 - 1, y1 - 1), fill=color)
                draw.rectangle((x0 + 10, y0 + 10, x1 - 11, y1 - 11), outline="#ceae78", width=2)
        elif name == "icons":
            draft.paste("#f3edf3", (0, 0, *draft.size))
            for index in range(1, 4):
                draw.line((index * 256, 0, index * 256, 1024), fill="#d7cfdc", width=1)
                draw.line((0, index * 256, 1024, index * 256), fill="#d7cfdc", width=1)
        draft_path = BUILD / f"{name}-guide.png"
        draft.save(draft_path)
        prompt = (HERE / request["prompt"]).read_text(encoding="utf-8").strip()
        workflow = client.build_workflow(prompt, request["seed"], *request["size"],
                                         steps=CONFIG["steps"], cfg=CONFIG["cfg"], n_images=2)
        payload = client.build_payload(workflow, [draft_path, reference])
        payload["policy"] = {"executionTimeout": 600000, "ttl": 3600000}
        save_json(BUILD / "requests" / f"{name}.json", payload)
        print(f"prepared {name}: {request['size']}, {len(json.dumps(payload)) / 1e6:.2f} MB, seed {request['seed']}")


def accept_result(name, job):
    if job.get("status") != "COMPLETED":
        raise ValueError(f"Job is not completed: {job.get('status')}")
    images = (job.get("output") or {}).get("images") or []
    if not images:
        raise ValueError("Completed job contains no image")
    data = base64.b64decode(images[0]["data"], validate=True)
    raw_dir = HERE / "raw"
    raw_dir.mkdir(exist_ok=True)
    path = raw_dir / f"{name}.png"
    # Decode and validate before replacing an earlier generation.
    from io import BytesIO
    image = Image.open(BytesIO(data)).convert("RGB")
    image.load()
    if list(image.size) != CONFIG["requests"][name]["size"]:
        raise ValueError(f"Unexpected image size: {image.size}")
    if max(ImageStat.Stat(image).stddev) < 3:
        raise ValueError("Generation is nearly uniform; inspect before accepting")
    path.write_bytes(data)
    metadata = {key: job.get(key) for key in ("id", "status", "workerId", "delayTime", "executionTime")}
    metadata["seed"] = CONFIG["requests"][name]["seed"]
    metadata["size"] = list(image.size)
    metadata["warnings"] = (job.get("output") or {}).get("errors") or []
    save_json(raw_dir / f"{name}.json", metadata)
    print(f"received {name}: {len(data)} bytes, job {job.get('id')}", flush=True)
    return metadata


class ReviewHandler(SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=str(HERE.parent), **kwargs)

    def do_GET(self):
        path = urlsplit(self.path).path
        if path.startswith("/api/payload/"):
            name = path.removeprefix("/api/payload/")
            if name not in NAMES:
                self.send_error(404)
                return
            data = (BUILD / "requests" / f"{name}.json").read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
            return
        super().do_GET()

    def do_POST(self):
        name = urlsplit(self.path).path.removeprefix("/api/result/")
        if not self.path.startswith("/api/result/") or name not in NAMES:
            self.send_error(404)
            return
        length = int(self.headers.get("Content-Length", 0))
        if not 0 < length <= 20000000:
            self.send_error(413)
            return
        try:
            value = accept_result(name, json.loads(self.rfile.read(length)))
        except (ValueError, KeyError, OSError) as error:
            self.send_error(400, str(error))
            return
        data = json.dumps(value).encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)


def export_frame(source, target, margin=64):
    """Pack the eight original border crops into a transparent 3x3 frame texture."""
    frame = Image.new("RGBA", (margin * 3, margin * 3))
    xs = [0, (source.width - margin) // 2, source.width - margin]
    ys = [0, (source.height - margin) // 2, source.height - margin]
    for row, y in enumerate(ys):
        for col, x in enumerate(xs):
            if row == col == 1:
                continue
            crop = source.crop((x, y, x + margin, y + margin))
            frame.paste(crop, (col * margin, row * margin))
    frame.save(target, optimize=True)


def remove_icon_ground(image):
    """Remove the connected pale sheet ground while retaining enclosed painted whites."""
    filled = image.copy()
    marker = (0, 255, 0)
    for corner in ((0, 0), (image.width - 1, 0), (0, image.height - 1), (image.width - 1, image.height - 1)):
        if filled.getpixel(corner) != marker:
            ImageDraw.floodfill(filled, corner, marker, thresh=44)
    difference = ImageChops.difference(filled, Image.new("RGB", image.size, marker))
    alpha = difference.convert("L").point(lambda value: 255 if value else 0)
    alpha = alpha.filter(ImageFilter.MinFilter(3))
    image = image.convert("RGBA")
    image.putalpha(alpha)
    return image


def extract():
    out = HERE / "assets"
    out.mkdir(exist_ok=True)
    scene = Image.open(HERE / "raw" / "scenery.png").convert("RGB")
    scene.save(out / "scenery.webp", quality=92, method=6)
    sheet = Image.open(HERE / "raw" / "components.png").convert("RGB")
    for name, box in CONFIG.get("crops", CONFIG["components"]).items():
        component = sheet.crop(box)
        component.save(out / f"{name}.webp", quality=94, method=6)
        if name in ("panel", "canvas"):
            export_frame(component, out / f"{name}-frame.png")
            component.crop((64, 64, component.width - 64, component.height - 64)).save(
                out / f"{name}-paper.webp", quality=93, method=6)
    icons = Image.open(HERE / "raw" / "icons.png").convert("RGB")
    for index, name in enumerate(CONFIG["icons"]):
        x, y = index % 4 * 256, index // 4 * 256
        crop = remove_icon_ground(icons.crop((x + 16, y + 16, x + 240, y + 240)))
        size = 128 if name in ("doll", "crest") else 64
        crop = crop.convert("RGBa").resize((size, size), Image.Resampling.LANCZOS).convert("RGBA")
        crop.save(out / f"icon-{name}.webp", quality=95, method=6)
    print(f"exported {len(list(out.iterdir()))} illustrated assets to {out}")


def check():
    missing = [name for name in NAMES if not (HERE / "raw" / f"{name}.png").is_file()]
    if missing:
        raise SystemExit("Missing generations: " + ", ".join(missing))
    for name in NAMES:
        with Image.open(HERE / "raw" / f"{name}.png") as image:
            assert list(image.size) == CONFIG["requests"][name]["size"], name
            assert max(ImageStat.Stat(image.convert("RGB")).stddev) >= 3, name
    assert all((HERE / "assets" / f"icon-{name}.webp").is_file() for name in CONFIG["icons"])
    print("PASS: all source dimensions, generation variance and sixteen exported icons")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=("prepare", "serve", "extract", "check"))
    parser.add_argument("--port", type=int, default=8794)
    args = parser.parse_args()
    if args.command == "serve":
        print(f"Doll GUI review and local artifact bridge: http://127.0.0.1:{args.port}/gui-redesign.html", flush=True)
        ThreadingHTTPServer(("127.0.0.1", args.port), ReviewHandler).serve_forever()
    else:
        {"prepare": prepare, "extract": extract, "check": check}[args.command]()
