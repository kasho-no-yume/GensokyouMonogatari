"""Offline, reproducible GUI thumbnails of existing ritual meshes and materials."""
import io
import json
import math
from pathlib import Path

import numpy as np
from PIL import Image

SIZE = 64
SUPERSAMPLE = 2
PLANE = "gensokyou:item/model_ritual_thumbnail"


def inventory_model(name, base):
    """Keep the complete OBJ for every non-GUI display context."""
    if base.get("loader") != "neoforge:obj":
        raise ValueError(f"Expected an OBJ inventory model for {name}")
    return {
        "loader": "neoforge:separate_transforms", "gui_light": "front", "base": base,
        "perspectives": {"gui": {
            "parent": PLANE,
            "textures": {
                "thumbnail": f"gensokyou:item/model_ritual_thumbnails/{name}",
                "particle": base["textures"]["particle"],
            },
        }},
    }


def obj_faces(text):
    """Read the textured triangles/quads emitted by ritual runtime exporters."""
    vertices, uvs, faces = [], [], []
    for line in text.splitlines():
        fields = line.partition("#")[0].split()
        if not fields:
            continue
        if fields[0] == "v":
            vertices.append([float(value) for value in fields[1:4]])
        elif fields[0] == "vt":
            uvs.append([float(value) for value in fields[1:3]])
        elif fields[0] == "f":
            if len(fields) not in (4, 5):
                raise ValueError("Inventory OBJ must contain triangles or quads")
            indices = [field.split("/") for field in fields[1:]]
            if any(len(index) < 2 or not index[1] for index in indices):
                raise ValueError("Inventory OBJ has an untextured face")

            def index(value, length):
                number = int(value)
                if number == 0 or not -length <= number <= length:
                    raise ValueError(f"Invalid OBJ index: {value}")
                return number - 1 if number > 0 else length + number

            points = np.asarray([vertices[index(v[0], len(vertices))] for v in indices])
            texture = np.asarray([uvs[index(v[1], len(uvs))] for v in indices])
            faces.append((points, texture))
    if not faces:
        raise ValueError("Inventory OBJ has no textured faces")
    return faces


def render_thumbnail(text, atlas_bytes, *, flip_v=False):
    faces = obj_faces(text)
    atlas = np.asarray(Image.open(io.BytesIO(atlas_bytes)).convert("RGBA"))
    height, width = atlas.shape[:2]
    # Authored fronts are +Z; use the same front/right overview for all tiers.
    yaw, pitch = map(math.radians, (35, 25))
    right = np.array([math.cos(yaw), 0, -math.sin(yaw)])
    forward = np.array([math.sin(yaw) * math.cos(pitch), math.sin(pitch), math.cos(yaw) * math.cos(pitch)])
    up = np.cross(forward, right)
    basis = np.array([right, up, forward])
    all_points = np.concatenate([points for points, _ in faces]) @ basis.T
    lo, hi = all_points[:, :2].min(axis=0), all_points[:, :2].max(axis=0)
    span = float(max(hi - lo))
    if not math.isfinite(span) or span <= 0:
        raise ValueError("Inventory OBJ has no finite visual extent")
    center = (lo + hi) / 2
    side = SIZE * SUPERSAMPLE
    scale = (SIZE - 4) * SUPERSAMPLE / span
    depth = np.full((side, side), -np.inf)
    canvas = np.zeros((side, side, 4), dtype=float)  # premultiplied RGBA
    light = np.array([.42, .80, .42])
    triangles = []
    for points, uv in faces:
        normal = np.cross(points[1] - points[0], points[2] - points[0])
        length = np.linalg.norm(normal)
        if length < 1e-12 or normal @ forward <= 0:
            continue
        shade = min(1., .58 + .42 * max(0., float(normal @ light / length)))
        projected = points @ basis.T
        projected[:, 0] = side / 2 + (projected[:, 0] - center[0]) * scale
        projected[:, 1] = side / 2 - (projected[:, 1] - center[1]) * scale
        for ids in ((0, 1, 2),) if len(points) == 3 else ((0, 1, 2), (0, 2, 3)):
            triangles.append((projected[list(ids)], uv[list(ids)], shade))

    def raster(triangle, transparent):
        points, uv, shade = triangle
        a, b, c = points
        x0, y0 = np.maximum(0, np.floor(points[:, :2].min(axis=0))).astype(int)
        x1, y1 = np.minimum(side, np.ceil(points[:, :2].max(axis=0))).astype(int)
        if x1 <= x0 or y1 <= y0:
            return
        ab, ac = b - a, c - a
        det = ab[0] * ac[1] - ab[1] * ac[0]
        if abs(det) < 1e-12:
            return
        yy, xx = np.ogrid[y0:y1, x0:x1]
        dx, dy = xx + .5 - a[0], yy + .5 - a[1]
        s, t = (dx * ac[1] - dy * ac[0]) / det, (ab[0] * dy - ab[1] * dx) / det
        z = a[2] + s * ab[2] + t * ac[2]
        zbuffer = depth[y0:y1, x0:x1]
        mask = (s >= 0) & (t >= 0) & (s + t <= 1) & (z > zbuffer + 1e-10)
        if not np.any(mask):
            return
        samples = uv[0] + s[mask, None] * (uv[1] - uv[0]) + t[mask, None] * (uv[2] - uv[0])
        if flip_v:
            samples[:, 1] = 1 - samples[:, 1]
        texels = np.floor(samples * [width, height]).astype(int)
        texels = np.clip(texels, [0, 0], [width - 1, height - 1])
        colors = atlas[texels[:, 1], texels[:, 0]].astype(float) / 255
        visible = (colors[:, 3] > 0) & (colors[:, 3] < 1) if transparent else colors[:, 3] == 1
        mask[mask] = visible
        if not np.any(mask):
            return
        colors = colors[visible]
        alpha = colors[:, 3:4]
        source = np.concatenate((colors[:, :3] * shade * alpha, alpha), axis=1)
        target = canvas[y0:y1, x0:x1]
        target[mask] = source + target[mask] * (1 - alpha)
        if not transparent:
            zbuffer[mask] = z[mask]

    for triangle in triangles:
        raster(triangle, False)
    if np.any((atlas[:, :, 3] > 0) & (atlas[:, :, 3] < 255)):
        for triangle in sorted(triangles, key=lambda tri: tri[0][:, 2].mean()):
            raster(triangle, True)
    if not np.any(canvas[:, :, 3]):
        raise ValueError("Inventory OBJ rendered an empty thumbnail; check face winding")
    alpha = canvas[:, :, 3:4]
    rgb = np.divide(canvas[:, :, :3], alpha, out=np.zeros_like(canvas[:, :, :3]), where=alpha > 0)
    rgba = np.concatenate((rgb, alpha), axis=2)
    image = Image.fromarray(np.round(np.clip(rgba, 0, 1) * 255).astype(np.uint8))
    image = image.convert("RGBa").resize((SIZE, SIZE), Image.Resampling.LANCZOS).convert("RGBA")
    image.putalpha(image.getchannel("A").point(lambda value: 255 if value >= 128 else 0))
    output = io.BytesIO()
    image.save(output, format="PNG", optimize=False)
    return output.getvalue()


def export_inventory(name, base, text, atlas, assets, check=False, *, writer=None):
    """Export/check both the GUI wrapper and PNG from current mesh/atlas inputs."""
    atlas_bytes = atlas if isinstance(atlas, bytes) else Path(atlas).read_bytes()
    files = {
        assets / f"models/item/{name}.json": json.dumps(inventory_model(name, base), ensure_ascii=False, separators=(",", ":")) + "\n",
        assets / f"textures/item/model_ritual_thumbnails/{name}.png": render_thumbnail(text, atlas_bytes, flip_v=base.get("flip_v", False)),
    }
    for path, content in files.items():
        if writer is not None:
            writer(path, content)
            continue
        data = content if isinstance(content, bytes) else content.encode("utf-8")
        if check:
            actual = path.read_bytes() if path.is_file() else None
            if actual is not None and isinstance(content, str):
                actual = actual.replace(b"\r\n", b"\n")
            if actual != data:
                raise ValueError(f"Stale ritual inventory asset: {path}")
        elif not path.is_file() or path.read_bytes() != data:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
