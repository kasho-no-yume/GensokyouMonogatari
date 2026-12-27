"""Bind the hand-drawn mechanism faces. Caches and movable dial bars have their own state models."""
import argparse
import json
from pathlib import Path

from PIL import Image

from gen_tex import ASSETS as TEXTURES, render
from textures.mechanisms import PAL, TEXES

ASSETS = TEXTURES.parent
HAND_BOUND = {'forest_water_dial', 'forest_dial_inlay', 'forest_main_reward', 'forest_side_reward', 'forest_cache_open'}


def bindings():
    faces = {face: {'texture': '#all', 'cullface': face, 'tintindex': 0}
             for face in ('down', 'up', 'north', 'south', 'west', 'east')}
    yield 'models/block/mechanism_inlay', {
        'parent': 'minecraft:block/block', 'textures': {'particle': '#all'},
        'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': faces}],
    }
    for path in TEXES:
        name = path.removeprefix('block/')
        if name in HAND_BOUND:
            continue
        model = 'gensokyou:' + path
        fixed = name.startswith('forest_') or name == 'inverse_rain_track'
        yield 'blockstates/' + name, {'variants': {'': {'model': model}}}
        yield 'models/' + path, {
            'parent': 'minecraft:block/cube_all' if fixed else 'gensokyou:block/mechanism_inlay',
            'textures': {'all': model},
        }

    # Keep the standard stair collision and UV rotations for the two growing shelves.
    states = (ASSETS / 'blockstates/landmark_tile_stairs.json').read_text(encoding='utf-8')
    yield 'blockstates/inverse_rain_steps', json.loads(states.replace('landmark_tile_stairs', 'inverse_rain_steps'))
    for shape in ('', '_inner', '_outer'):
        base = ASSETS / f'models/block/landmark_tile_stairs{shape}.json'
        model = json.loads(base.read_text(encoding='utf-8'))
        model['textures'] = {face: 'gensokyou:block/inverse_rain_cap' for face in ('particle', 'bottom', 'side', 'top')}
        yield 'models/block/inverse_rain_steps' + shape, model


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    seen = set()
    for name, rows in TEXES.items():
        art = render(PAL, rows, 'mechanisms.py', name)
        assert art.size == (16, 16) and art.getchannel('A').getextrema() == (255, 255), name
        assert art.tobytes() not in seen, 'Duplicate relief: ' + name
        seen.add(art.tobytes())
        with Image.open(TEXTURES / (name + '.png')) as shipped:
            assert shipped.convert('RGBA').tobytes() == art.tobytes(), 'Stale texture: ' + name
    for path, data in bindings():
        target = ASSETS / (path + '.json')
        if args.check:
            assert json.loads(target.read_text(encoding='utf-8')) == data, 'Stale ' + path
        else:
            target.write_text(json.dumps(data, indent=2) + '\n', encoding='utf-8')
    print(f'{len(seen)} distinct opaque faces; mechanism models and blockstates OK')
