"""Load shipped landmark pieces, local tints and block models into a voxel scene."""
from __future__ import annotations

import gzip
import io
import json
import struct
from dataclasses import dataclass
from functools import cache
from pathlib import Path
from zipfile import ZipFile

import nbtlib
import numpy as np
from PIL import Image

from export_human_village_common import (
    ASSETS, GLC3_MAGIC, LANDMARK_COLORS, STRUCTURES, VANILLA_JAR, _block_rgb,
)

FOREST = STRUCTURES.parent / 'forest_landmarks/layout.json'
FACES = ('west', 'east', 'down', 'up', 'north', 'south')
AIR = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air', 'minecraft:structure_void'}


def emits_light(name):
    # Match MechanismBlocks: action crests glow even though their IDs name the puzzle, not a lamp.
    if name.startswith(('gensokyou:eientei_', 'gensokyou:scarlet_', 'gensokyou:inverse_rain_')):
        return name not in {'gensokyou:scarlet_cog', 'gensokyou:inverse_rain_vein', 'gensokyou:inverse_rain_track',
                            'gensokyou:inverse_rain_cap', 'gensokyou:inverse_rain_steps'}
    return (name in {'gensokyou:forest_watermark', 'gensokyou:forest_guard_seal', 'gensokyou:forest_emitter'}
            or name.endswith(('_lamp', '_lantern', ':lantern', ':glowstone')))


def read_colors(path, size, origin):
    """GLC3 coordinates start at the bounds minimum, not the station's floor."""
    with gzip.open(path, 'rb') as f:
        def unpack(fmt):
            return struct.unpack('>' + fmt, f.read(struct.calcsize('>' + fmt)))

        magic, sx, sy, sz, count = unpack('IHHHH')
        if magic != GLC3_MAGIC or (sx, sy, sz) != tuple(size) or not 1 <= count <= 256:
            raise ValueError(f'{path}: expected GLC3 for {tuple(size)}')
        palette = [unpack('IB')[0] for _ in range(count)]  # authored RGB, before village theme swaps
        names = [None] + [f.read(unpack('H')[0]).decode() for _ in range(unpack('B')[0])]
        count, = unpack('I')
        data = f.read()
    if len(data) != count * 8:
        raise ValueError(f'{path}: invalid GLC3 record count')
    ox, oy, oz = origin
    colors = {}
    for x, y, z, ci, bi in struct.iter_unpack('>HHHBB', data):
        pos = x + ox, y + oy, z + oz
        if (x >= sx or y >= sy or z >= sz or pos in colors
                or not 0 < ci < len(palette) or not 0 < bi < len(names)):
            raise ValueError(f'{path}: invalid GLC3 entry at {pos}')
        colors[pos] = names[bi], palette[ci]
    return colors


def read_fixed_colors(path, world_origin):
    """GLC2 stores the two byte planes of each world section, in Y/Z/X order."""
    with gzip.open(path, 'rb') as f:
        def unpack(fmt):
            return struct.unpack('>' + fmt, f.read(struct.calcsize('>' + fmt)))

        magic, count = unpack('4sH')
        if magic != b'GLC2':
            raise ValueError(f'{path}: expected GLC2')
        palette = unpack(f'{count}I')
        names = [None] + [f.read(unpack('H')[0]).decode() for _ in range(unpack('B')[0])]
        colors = {}
        for _ in range(unpack('I')[0]):
            x, y, z = (16*s-o for s, o in zip(unpack('iii'), world_origin))
            ci, bi = f.read(4096), f.read(4096)
            for j in np.flatnonzero(np.frombuffer(ci, dtype=np.uint8)).tolist():
                colors[x+(j & 15), y+(j >> 8), z+((j >> 4) & 15)] = names[bi[j]], palette[ci[j]]
        return colors


def load_blocks(source, colors_path=None):
    """Combine a standalone NBT or the exact pieces of a site in one coordinate space."""
    source = str(source)
    standalone = source.lower().endswith('.nbt')
    fixed = {'scarlet': 'scarlet_mansion', 'eientei': 'eientei'}.get(source)
    if standalone:
        path = Path(source)
        template = nbtlib.load(path)
        pieces = [(path, (0, 0, 0))]
        origin = (0, 0, 0)
        size = tuple(map(int, template['size']))
        if colors_path is None:
            sibling = path.with_suffix('.local.bin')
            if path.resolve().is_relative_to(STRUCTURES):
                sibling = LANDMARK_COLORS / sibling.resolve().relative_to(STRUCTURES)
            if sibling.exists():
                colors_path = sibling
    elif fixed:
        layout = json.loads((STRUCTURES.parent / fixed / 'layout.json').read_text(encoding='utf-8'))
        origin, size, tile = layout['minimum'], layout['size'], layout['tile']
        pieces = [(STRUCTURES / f'{source}/m_{i}_{j}.nbt', (origin[0]+i*tile, origin[1], origin[2]+j*tile))
                  for i in range(size[0]//tile) for j in range(size[2]//tile)]
        colors_path = colors_path or LANDMARK_COLORS / f'{fixed}.bin'
    else:
        sites = {s['id']: s for s in json.loads(FOREST.read_text(encoding='utf-8'))['sites']}
        if source not in sites:
            raise ValueError(f'Expected a .nbt path or a forest site: {", ".join(sites)}')
        site = sites[source]
        origin = tuple(site['bounds'][:3])
        size = tuple(hi - lo + 1 for lo, hi in zip(origin, site['bounds'][3:]))
        pieces = [(STRUCTURES / (p['template'].split(':')[1] + '.nbt'), (p['x'], p['y'], p['z']))
                  for p in site['pieces']]
        colors_path = colors_path or LANDMARK_COLORS / 'forest' / f'{source}.local.bin'

    if fixed:
        colors = read_fixed_colors(colors_path, layout['origin'])
    else:
        colors = read_colors(colors_path, size, origin) if colors_path else {}
    grid = np.zeros(size, dtype=np.int32)
    states = {}
    ox, oy, oz = origin
    for path, (px, py, pz) in pieces:
        if not standalone:
            template = nbtlib.load(path)
        palette = [(str(s['Name']), tuple((k, str(v)) for k, v in s.get('Properties', {}).items()))
                   for s in template['palette']]
        for block in template['blocks']:
            x, y, z = block['pos']
            pos = int(x) + px, int(y) + py, int(z) + pz
            index = pos[0] - ox, pos[1] - oy, pos[2] - oz
            if min(index) < 0 or grid[index] != 0:
                raise ValueError(f'{path}: overlapping or out-of-bounds block at {pos}')
            name, props = palette[int(block['state'])]
            if name in AIR:
                grid[index] = -1  # reject overlaps with explicit air too
                continue
            expected, rgb = colors.pop(pos, (None, None))
            if fixed and expected != name:
                raise ValueError(f'{path}: mismatched GLC2 tint at {pos}')
            key = name, props, rgb if name == expected else None
            grid[index] = states.setdefault(key, len(states) + 1)
    if fixed:
        if colors:
            raise ValueError(f'Unmatched GLC2 tint at {next(iter(colors))}')
        for c in layout['chests']:
            index = tuple(c[a]-lo for a, lo in zip('xyz', origin))
            if grid[index] != 0:
                raise ValueError(f'Chest overlaps masonry at {c}')
            grid[index] = states.setdefault(('minecraft:chest', (('facing', c['facing']),), None), len(states)+1)
    grid[grid < 0] = 0
    print(f'{source}: {len(pieces)} NBT, {np.count_nonzero(grid):,} blocks, {len(states)} materials')
    return np.array(origin), grid, list(states)


def resource_id(name):
    return name.split(':', 1) if ':' in name else ('minecraft', name)


def block_models(state, props):
    """Resolve common variants and multipart joins. Pick the first weighted alternative."""
    def matches(conditions):
        if 'OR' in conditions:
            return any(map(matches, conditions['OR']))
        if 'AND' in conditions:
            return all(map(matches, conditions['AND']))
        return all(props.get(k, 'false') in v.split('|') for k, v in conditions.items())

    for key, variant in state.get('variants', {}).items():
        if matches(dict(pair.split('=') for pair in key.split(',') if pair)):
            yield variant
            return
    for part in state.get('multipart', []):
        if matches(part.get('when', {})):
            yield part['apply']


def rotation(x, y):
    # Minecraft blockstate rotation: first pitch down, then turn clockwise from north.
    mat = np.eye(3, dtype=int)
    for _ in range(x // 90):
        mat = mat[[0, 2, 1]] * np.array([[1], [1], [-1]])
    for _ in range(y // 90):
        mat = mat[[2, 1, 0]] * np.array([[-1], [1], [1]])
    return mat


@dataclass
class Scene:
    origin: np.ndarray
    grid: np.ndarray        # material ID per block; 0 is air
    offsets: np.ndarray     # offsets[i]:offsets[i+1] is the list of boxes for material i
    boxes: np.ndarray
    faces: np.ndarray       # texture index per box face
    tiles: np.ndarray
    lamps: np.ndarray
    opaque: np.ndarray


def load_scene(source, colors_path=None):
    origin, grid, states = load_blocks(source, colors_path)
    vanilla = ZipFile(VANILLA_JAR) if VANILLA_JAR.is_file() else None
    fallback = set()
    missing = set()

    @cache
    def resource(group, name, ext='.json'):
        namespace, path = resource_id(name)
        rel = f'{group}/{path}{ext}'
        try:
            if namespace == 'minecraft' and vanilla:
                data = vanilla.read('assets/minecraft/' + rel)
            else:
                data = (ASSETS.parent / namespace / rel).read_bytes()
        except (FileNotFoundError, KeyError):
            return None
        return json.loads(data) if ext == '.json' else Image.open(io.BytesIO(data)).convert('RGBA')

    @cache
    def model(name):
        doc = resource('models', name) or {}
        elements, textures = model(doc['parent']) if 'parent' in doc else ([], {})
        return doc.get('elements', elements), textures | doc.get('textures', {})

    tiles = [np.zeros((16, 16, 4), dtype=np.uint8)]

    @cache
    def tile(texture, uv, tint):
        image = resource('textures', texture, '.png') if texture else None
        if image is None:
            if texture:
                missing.add(texture)
            image = Image.new('RGBA', (16, 16), 'white')
        # First animation frame; preserve pixel edges for close-up views.
        image = image.crop((0, 0, image.width, image.width)).resize((16, 16), Image.Resampling.NEAREST)
        if uv:
            u, v, s, t = uv
            image = image.crop((min(u, s), min(v, t), max(u, s), max(v, t)))
            if s < u:
                image = image.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
            if t < v:
                image = image.transpose(Image.Transpose.FLIP_TOP_BOTTOM)
            image = image.resize((16, 16), Image.Resampling.NEAREST)
        rgba = np.array(image)
        if tint is not None:
            rgba[:, :, :3] = rgba[:, :, :3] * (np.array(tint) / 255)
        tiles.append(rgba)
        return len(tiles) - 1

    offsets, boxes, faces = [0, 0], [], []
    lamps, opaque = [False], [False]
    try:
        for name, props, rgb in states:
            defaults = dict(facing='north', axis='y', mark='1', type='bottom', shape='straight',
                            half='lower' if name.endswith('_door') else 'bottom', hinge='left')
            variants = block_models(resource('blockstates', name) or {}, defaults | dict(props))
            tint = _block_rgb(name, rgb, 0, None) if rgb is not None else None
            full = False
            for variant in variants:
                v = variant[0] if isinstance(variant, list) else variant
                mat = rotation(v.get('x', 0), v.get('y', 0))
                elements, textures = model(v['model'])
                for element in elements:
                    corners = (np.array([element['from'], element['to']]) / 16 - .5) @ mat.T + .5
                    lo, hi = corners.min(axis=0), corners.max(axis=0)
                    if np.any(hi - lo < 1e-6):  # flat crossed sprites
                        continue
                    ids = [0] * 6
                    for direction, face in element['faces'].items():
                        tex = face['texture']
                        while tex.startswith('#'):
                            tex = textures.get(tex[1:], '')
                        i = FACES.index(direction)
                        normal = mat[:, i // 2] * (1 if i % 2 else -1)
                        axis = int(np.argmax(abs(normal)))
                        ids[2 * axis + int(normal[axis] > 0)] = tile(
                            tex, tuple(face.get('uv', ())), tint if 'tintindex' in face else None)
                    boxes.append((*lo, *hi))
                    faces.append(ids)
                    full |= bool(np.all(lo == 0) and np.all(hi == 1))
            if name == 'minecraft:water':
                boxes.append((0, 0, 0, 1, 8/9, 1))
                faces.append([tile('minecraft:block/water_still', (), (65, 134, 215))] * 6)
            elif len(boxes) == offsets[-1]:
                fallback.add(name)
                boxes.append((0, 0, 0, 1, 1, 1))
                faces.append([tile('', (), _block_rgb(name, rgb, 0, None))] * 6)
                full = True
            lamps.append(emits_light(name))
            opaque.append(full)
            offsets.append(len(boxes))
    finally:
        if vanilla:
            vanilla.close()
    if fallback:
        print('Proxy cubes:', ', '.join(sorted(fallback)))
    if missing:
        print('Untextured:', ', '.join(sorted(missing)))
    return Scene(origin, grid, np.array(offsets), np.array(boxes), np.array(faces), np.array(tiles),
                 np.array(lamps), np.array(opaque))
