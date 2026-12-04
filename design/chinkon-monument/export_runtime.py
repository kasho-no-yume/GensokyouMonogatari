"""Reproducible T1-T5 meshes, authored idle tracks and sparse model layouts (16 units/block)."""
import itertools
import json
import math
import shutil
import sys
from collections import defaultdict
from pathlib import Path
from types import SimpleNamespace

import numpy as np
from build_chinkon import collect_world_quads, rot_matrix_zyx

HERE = Path(__file__).resolve().parent
RES = HERE.parents[1] / 'src/main/resources'
ASSETS = RES / 'assets/gensokyou'
ATLAS = 'gensokyou:block/chinkon_hanshou_atlas'
CHECK = '--check' in sys.argv
sys.path.insert(0, str(HERE.parents[1] / 'tools'))
from model_ritual_items import recipe as core_recipe
sys.path.insert(0, str(HERE.parent))
from _model_ritual_inventory import export_inventory
from _model_ritual_selection import export_selection


def write_text(path, text):
    if CHECK:
        if not path.is_file() or path.read_text(encoding='utf-8') != text:
            raise ValueError(f'Stale generated asset: {path}')
    else:
        path.write_text(text, encoding='utf-8')


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    write_text(path, json.dumps(data, ensure_ascii=False, separators=(',', ':'), default=int) + '\n')


def export(tier):
    name = 'chinkon_monument' if tier == 1 else f'chinkon_monument_t{tier}'
    source = 'chinkon_hanshou_monument.bbmodel' if tier == 1 else f'chinkon_tier_{tier}.bbmodel'
    model = json.loads((HERE / source).read_text(encoding='utf-8'))
    folder = ASSETS / 'models/block' / name
    folder.mkdir(parents=True, exist_ok=True)
    animation = model['animations'][0]
    animators = {a['name']: a for a in animation['animators'].values()}
    elements = {e['uuid']: e for e in model['elements']}
    parts, shapes, groups = defaultdict(list), defaultdict(set), {}

    def sample(animator, channel, seconds):
        frames = sorted((f for f in animator['keyframes'] if f['channel'] == channel), key=lambda f: f['time'])
        default = 1.0 if channel == 'scale' else 0.0
        if not frames:
            return np.full(3, default)
        a, b = frames[0], frames[-1]
        for first, second in zip(frames, frames[1:]):
            if seconds <= second['time']:
                a, b = first, second
                break
        t = 0 if a['time'] == b['time'] else np.clip((seconds - a['time']) / (b['time'] - a['time']), 0, 1)
        av = np.array([float(a['data_points'][0][axis]) for axis in 'xyz'])
        bv = np.array([float(b['data_points'][0][axis]) for axis in 'xyz'])
        return av + (bv - av) * t

    def hitbox(lower, upper):
        lower = np.floor((lower + [8, 0, 8]) * 4 + .00001).astype(int)
        upper = np.ceil((upper + [8, 0, 8]) * 4 - .00001).astype(int)
        for cell in itertools.product(*(range(a // 64, (b - 1) // 64 + 1) for a, b in zip(lower, upper))):
            start = np.array(cell) * 64
            shapes[cell].add(tuple(np.maximum(lower - start, 0)) + tuple(np.minimum(upper - start, 64)))

    def walk(node, chain, part):
        if isinstance(node, dict):
            groups[node['name']] = node
            for child in node['children']:
                walk(child, [node] + chain, node['name'] if node['name'] in animators else part)
            return
        element = elements[node]
        if element['name'].startswith('preview_item_'):
            return
        tree = node
        for group in chain:
            tree = dict(group, children=[tree])
        parts[part].extend(collect_world_quads(SimpleNamespace(elements=[element], outliner=[tree])))
        lo, hi = np.array(element['from']), np.array(element['to'])
        rotated = any(any(k['rotation']) for k in [element] + chain)
        cuts = [np.linspace(a, b, max(1, math.ceil(d / 5)) + 1 if rotated else 2)
                for a, b, d in zip(lo, hi, hi - lo)]
        for edges in itertools.product(*(zip(v[:-1], v[1:]) for v in cuts)):
            points = np.array(list(itertools.product(*edges)))
            for transform in [element] + chain:
                pivot = np.array(transform['origin'])
                points = (points - pivot) @ rot_matrix_zyx(*transform['rotation']).T + pivot
            hitbox(points.min(axis=0), points.max(axis=0))
            # Swept sparse picking/collision volume also covers authored idle motion, never the full tower box.
            if part in animators:
                pivot = np.array(groups[part]['origin'])
                for seconds in np.linspace(0, animation['length'], 25):
                    rotation = sample(animators[part], 'rotation', seconds)
                    scale = sample(animators[part], 'scale', seconds)
                    translation = sample(animators[part], 'position', seconds)
                    moved = ((points - pivot) * scale) @ rot_matrix_zyx(*rotation).T + pivot + translation
                    hitbox(moved.min(axis=0), moved.max(axis=0))

    for group in model['outliner']:
        walk(group, [], 'body')
    slots = []
    for i in range(4):
        point = np.array(groups[f'slot_{i}']['origin'])
        cell = np.floor((point + [8, 0, 8]) / 16).astype(int)
        slots.append({'id': i, 'position': point.tolist(), 'cell': cell.tolist()})
        # The real display stack remains clickable even when the tray lies in the cell below.
        hitbox(point - [5, 3, 5], point + [5, 4, 5])
    shapes.setdefault((0, 0, 0), set()).add((0, 0, 0, 64, 8, 64))

    def obj(part, quads, item=False):
        vertices, uvs, faces = {}, {}, []
        scale = max(80, max(p[1] for q, _ in quads for p in q) + 8) if item else 16
        for points, (u0, v0, u1, v1) in quads:
            points = points / scale + ([.5, .04, .5] if item else [.5, 0, .5])
            face = []
            for point, uv in zip(points, [(u0, v1), (u1, v1), (u1, v0), (u0, v0)]):
                vi = vertices.setdefault(tuple(np.round(point, 6)), len(vertices) + 1)
                ui = uvs.setdefault((uv[0] / 256, uv[1] / 256), len(uvs) + 1)
                face.append(f'{vi}/{ui}')
            faces.append('f ' + ' '.join(face))
        text = 'mtllib monument.mtl\n' + '\n'.join('v %g %g %g' % v for v in vertices)
        text += '\n' + '\n'.join('vt %g %g' % uv for uv in uvs) + '\nusemtl monument\n' + '\n'.join(faces) + '\n'
        write_text(folder / (part + '.obj'), text)
        target = ASSETS / f'models/item/{name}.json' if item else folder / (part + '.json')
        base = dict(parent='minecraft:block/block', loader='neoforge:obj',
                    model=f'gensokyou:models/block/{name}/{part}.obj', automatic_culling=False,
                    textures={'particle': ATLAS, 'atlas': ATLAS})
        if item:
            export_inventory(name, base, text, HERE / 'chinkon_hanshou_atlas.png', ASSETS, CHECK)
        else:
            write_json(target, base)

    write_text(folder / 'monument.mtl', 'newmtl monument\nKd 1 1 1\nmap_Kd #atlas\n')
    for part, quads in parts.items():
        obj(part, quads)
    obj('inventory', sum(parts.values(), []), True)
    bones = []
    for part in dict.fromkeys([*parts, *animators]):
        tracks = defaultdict(list)
        for frame in animators.get(part, {}).get('keyframes', []):
            assert frame['interpolation'] == 'linear', 'Add the interpolation evaluator before exporting new track types'
            tracks[frame['channel']].append([frame['time']] + [float(frame['data_points'][0][axis]) for axis in 'xyz'])
        bones.append({'name': part, 'pivot': groups[part]['origin'] if part != 'body' else [0, 0, 0],
                      'mesh': part in parts, 'tracks': dict(tracks)})
    cells = []
    for cell, boxes in sorted(shapes.items()):
        candidates = []
        for slot in slots:
            p = np.array(slot['position']) / 16 + [.5, 0, .5]
            near = np.all(p >= np.array(cell) - [.45, .35, .45]) and np.all(p <= np.array(cell) + [1.45, 1.4, 1.45])
            if near:
                candidates.append((np.linalg.norm(p - np.array(cell) - .5), slot['id']))
        slot_id = min(candidates)[1] if candidates else -1
        cells.append({'offset': cell, 'boxes': sorted(boxes), 'slot': slot_id})
    # Canonical old y,z,x slot sequence maps explicitly to authored slot_3,2,0,1.
    data = {'version': 1, 'id': f'gensokyou:{name}', 'pattern': 'gensokyou:chinkon_hanshou_circle',
            'level': tier, 'period': animation['length'], 'slotOrder': [3, 2, 0, 1],
            'slots': slots, 'bones': bones, 'cells': cells}
    write_json(RES / f'data/gensokyou/model_rituals/{name}.json', data)
    export_selection(model, data, ASSETS, write_json)
    print(f'T{tier}: {sum(len(q) for q in parts.values()) // 6} cubes, {len(cells)} sparse cells, {len(parts)} meshes, {len(bones) - len(parts)} locators')


if __name__ == '__main__':
    target_atlas = ASSETS / 'textures/block/chinkon_hanshou_atlas.png'
    if CHECK:
        assert target_atlas.read_bytes() == (HERE / 'chinkon_hanshou_atlas.png').read_bytes(), 'Stale atlas'
    else:
        shutil.copyfile(HERE / 'chinkon_hanshou_atlas.png', target_atlas)
    for tier in range(1, 6):
        export(tier)
    recipes = json.loads((HERE / 'recipes.json').read_text(encoding='utf-8'))
    for name, ingredients in recipes.items():
        assert len(ingredients) <= 9
        write_json(RES / f'data/gensokyou/recipe/{name}.json', core_recipe(name, ingredients))
    empty = 'gensokyou:block/chinkon_monument/empty'
    write_json(ASSETS / 'models/block/chinkon_monument/empty.json', dict(textures={'particle': ATLAS}, elements=[]))
    for name in ('chinkon_monument', 'chinkon_monument_part', 'chinkon_monument_tray', 'chinkon_monument_pedestal'):
        write_json(ASSETS / f'blockstates/{name}.json', {'multipart': [{'apply': {'model': empty}}]})
