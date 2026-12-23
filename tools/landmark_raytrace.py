"""CPU renderer: grid traversal skips air, then intersects the actual boxes in each cell."""
import math

import numpy as np
from numba import njit, prange
from PIL import Image


@njit(cache=True)
def _intersect(ox, oy, oz, ix, iy, iz, x0, y0, z0, x1, y1, z1):
    """Ray / box slab test. Return entry, exit, and entering face (west through south)."""
    a, b = (x0 - ox) * ix, (x1 - ox) * ix
    c, d = (y0 - oy) * iy, (y1 - oy) * iy
    e, f = (z0 - oz) * iz, (z1 - oz) * iz
    near, face = min(a, b), int(ix < 0)
    if min(c, d) > near:
        near, face = min(c, d), 2 + int(iy < 0)
    if min(e, f) > near:
        near, face = min(e, f), 4 + int(iz < 0)
    return near, min(max(a, b), max(c, d), max(e, f)), face


@njit(cache=True)
def _trace(ox, oy, oz, dx, dy, dz, grid, offsets, boxes, faces, tiles):
    ix, iy, iz = 1 / (dx or 1e-15), 1 / (dy or 1e-15), 1 / (dz or 1e-15)
    nx, ny, nz = grid.shape
    start, end, _ = _intersect(ox, oy, oz, ix, iy, iz, 0, 0, 0, nx, ny, nz)
    t = max(0., start) + 1e-7
    if end <= t:
        return 0, 0, 0, 0., 0
    x, y, z = math.floor(ox + t * dx), math.floor(oy + t * dy), math.floor(oz + t * dz)
    sx, sy, sz = (1 if ix > 0 else -1), (1 if iy > 0 else -1), (1 if iz > 0 else -1)
    tx, ty, tz = (x + (sx > 0) - ox) * ix, (y + (sy > 0) - oy) * iy, (z + (sz > 0) - oz) * iz
    while 0 <= x < nx and 0 <= y < ny and 0 <= z < nz:
        material = grid[x, y, z]
        if material:
            best = 1e30
            hit = (0, 0, 0, 0., 0)
            for i in range(offsets[material], offsets[material + 1]):
                x0, y0, z0, x1, y1, z1 = boxes[i]
                t, far, face = _intersect(ox - x, oy - y, oz - z, ix, iy, iz, x0, y0, z0, x1, y1, z1)
                if t < 0 or t >= far or t >= best:
                    continue
                a = (ox + t * dx - x - x0) / (x1 - x0)
                b = (oy + t * dy - y - y0) / (y1 - y0)
                c = (oz + t * dz - z - z0) / (z1 - z0)
                if face < 2:
                    u, v = (c if face == 0 else 1 - c), 1 - b
                elif face < 4:
                    u, v = a, (c if face == 3 else 1 - c)
                else:
                    u, v = (a if face == 5 else 1 - a), 1 - b
                tile = faces[i, face]
                col, row = max(0, min(15, int(u * 16))), max(0, min(15, int(v * 16)))
                if tiles[tile, row, col, 3] >= 16:
                    best = t
                    hit = tile, row, col, t, face
            if hit[0]:
                return hit
        if tx <= ty and tx <= tz:
            x += sx
            tx += abs(ix)
        elif ty <= tz:
            y += sy
            ty += abs(iy)
        else:
            z += sz
            tz += abs(iz)
    return 0, 0, 0, 0., 0


def _lighting(grid, opaque, lamps):
    """Diffuse inspection light, softer in enclosed spaces. Sampled just outside each face."""
    solid = opaque[grid]
    sky = ~np.logical_or.accumulate(solid[:, ::-1, :], axis=1)[:, ::-1, :]
    field = np.where(solid, .32, .98).astype(np.float32)
    field[sky] = 1.18
    field = np.pad(field, 5, constant_values=1.18)
    x, y, z = np.ogrid[-5:6, -5:6, -5:6]
    halo = .58 * np.maximum(0, 1 - np.sqrt(x*x + y*y + z*z) / 5) ** 2
    for x, y, z in np.argwhere(lamps[grid]):
        field[x:x+11, y:y+11, z:z+11] += halo
    return np.minimum(field, 1.65)


@njit(cache=True)
def _light(field, x, y, z, face):
    shift = .5 if face % 2 else -.5
    x += 4.5 + (shift if face < 2 else 0)
    y += 4.5 + (shift if 2 <= face < 4 else 0)
    z += 4.5 + (shift if face >= 4 else 0)
    a, b, c = int(x), int(y), int(z)
    u, v, w = x - a, y - b, z - c
    light = 0.
    for i in range(2):
        for j in range(2):
            edge = field[a+i, b+j, c] * (1-w) + field[a+i, b+j, c+1] * w
            light += edge * (u if i else 1-u) * (v if j else 1-v)
    return light * (1.06, .85, .74, 1.27, .90, 1.11)[face]


@njit(parallel=True, cache=True)
def _render(image, eye, forward, right, up, perspective, grid, offsets, boxes, faces, tiles, field):
    height, width, _ = image.shape
    for row in prange(height):
        v = height / 2 - row - .5
        sky = (218. + row / height * 26, 228. + row / height * 18, 238. + row / height * 9)
        for col in range(width):
            u = col + .5 - width / 2
            x, y, z = u * right[0] + v * up[0], u * right[1] + v * up[1], u * right[2] + v * up[2]
            ox, oy, oz = eye
            dx, dy, dz = forward
            if perspective:
                dx, dy, dz = dx + x, dy + y, dz + z
            else:
                ox, oy, oz = ox + x, oy + y, oz + z
            tile, a, b, t, face = _trace(ox, oy, oz, dx, dy, dz, grid, offsets, boxes, faces, tiles)
            if not tile:
                for i in range(3):
                    image[row, col, i] = sky[i]
                continue
            light = _light(field, ox + t*dx, oy + t*dy, oz + t*dz, face)
            haze = min(.23, t * .0036) if perspective else 0.
            for i in range(3):
                rgb = tiles[tile, a, b, i] * light
                if rgb > 210:  # retain texture detail on bright lamps and pale roof tiles
                    rgb = 210 + 45 * (rgb - 210) / (rgb - 165)
                image[row, col, i] = rgb * (1 - haze) + sky[i] * haze


def camera(grid, origin, view, width, height):
    """A perspective eye/target pair or an orthographic angle auto-fit to occupied cells."""
    if 'eye' in view:
        eye = np.asarray(view['eye'], dtype=float) - origin
        forward = np.asarray(view['look'], dtype=float) - origin - eye
        if not np.isfinite([eye, forward]).all() or not np.linalg.norm(forward) or not 1 <= view.get('fov', 70) < 180:
            raise ValueError('Use distinct eye and look coordinates and a vertical FOV in [1, 180)')
        forward /= np.linalg.norm(forward)
        right = np.cross(forward, (0, 1, 0))
        right = right / np.linalg.norm(right) if np.linalg.norm(right) else np.array([1., 0., 0.])
        up = np.cross(right, forward)
        scale = 2 * math.tan(math.radians(view.get('fov', 70)) / 2) / height
    else:
        az, el = np.radians(view['angle'])
        if not np.isfinite([az, el]).all():
            raise ValueError('Expected finite camera angles')
        forward = -np.array([np.sin(az) * np.cos(el), np.sin(el), np.cos(az) * np.cos(el)])
        right = np.array([np.cos(az), 0., -np.sin(az)])
        up = np.cross(right, forward)
        basis = np.stack((right, up, forward))
        projected = (np.argwhere(grid) + .5) @ basis.T
        lo, hi = projected.min(axis=0), projected.max(axis=0)
        span = hi - lo + np.abs(basis).sum(axis=1)
        scale = 1.10 * max(span[0] / width, span[1] / height)
        eye = ((lo + hi) / 2) @ basis - (span[2] / 2 + 1) * forward
    return eye, forward, right * scale, up * scale, 'eye' in view


def render(scene, view, size, aa=2):
    start = scene.origin.copy()
    end = start + scene.grid.shape
    for axis, lo, hi in view.get('slices', []):
        i = ('x', 'y', 'z').index(axis)
        start[i], end[i] = max(start[i], lo), min(end[i], hi + 1)
    if np.any(start >= end):
        raise ValueError(f'Slice outside scene: {view}')
    region = tuple(slice(a, b) for a, b in zip(start - scene.origin, end - scene.origin))
    grid = np.ascontiguousarray(scene.grid[region])
    if not grid.any():
        raise ValueError(f'No blocks in slice: {view}')
    width, height = size[0] * aa, size[1] * aa
    pose = camera(grid, start, view, width, height)
    eye = pose[0]
    if 'eye' in view and np.all(eye >= 0) and np.all(eye < grid.shape):
        cell = eye.astype(int)
        material = grid[tuple(cell)]
        for box in scene.boxes[scene.offsets[material]:scene.offsets[material + 1]]:
            if np.all(eye - cell > box[:3]) and np.all(eye - cell < box[3:]):
                raise ValueError(f'Camera inside block at {(start + cell).tolist()}')
    image = np.empty((height, width, 3), dtype=np.uint8)
    field = _lighting(grid, scene.opaque, scene.lamps)
    _render(image, *pose, grid, scene.offsets, scene.boxes, scene.faces, scene.tiles, field)
    return Image.fromarray(image).resize(size, Image.Resampling.LANCZOS)
