# /// script
# requires-python = ">=3.10"
# dependencies = ["nbtlib>=2", "numpy", "numba>=0.60", "pillow>=10.1"]
# ///
"""Render NBT landmark inspection sheets. Quick start: uv run tools/preview_landmark.py tree"""
import argparse
import json
import math
from pathlib import Path
import re
import struct

from PIL import Image, ImageDraw, ImageFont

from export_human_village_common import ROOT
from landmark_raytrace import render
from landmark_scene import load_scene


def standard_views(scene, source):
    lo = scene.origin.tolist()
    mid = [low + (n - 1) // 2 for low, n in zip(lo, scene.grid.shape)]
    views = {name: {'angle': [az, 24]} for name, az in
             [('south-east', 35), ('south-west', -55), ('north-west', 215), ('north-east', 125)]}
    views['top'] = {'angle': [0, 90]}
    for i, angle in enumerate(([102, 13], [0, 90], [-12, 13])):
        axis = 'xyz'[i]
        views['section-' + axis] = {'angle': angle, 'slices': [[axis, lo[i], mid[i]]]}
    if source == 'tree':
        views.update(read_views(ROOT / 'design/magic-forest/tree-views.json'))
    if source == 'scarlet':
        return read_views(ROOT / 'design/scarlet-mansion/views.json')
    if source == 'eientei':
        return read_views(ROOT / 'design/eternity-palace/views.json')
    return views


def read_views(path):
    views = json.loads(path.read_text(encoding='utf-8'))
    if not isinstance(views, dict) or not views:
        raise ValueError(f'{path}: expected a non-empty mapping of camera names to views')
    for name, view in views.items():
        if not re.fullmatch(r'[a-zA-Z0-9_-]+', name) or name.lower() == 'sheet':
            raise ValueError(f'{path}: invalid camera name: {name}')
        if (not isinstance(view, dict) or ('eye' in view) != ('look' in view)
                or ('angle' in view) == ('eye' in view)):
            raise ValueError(f'{name}: specify either angle or eye and look')
    return views


def select_views(args, scene):
    if args.eye or args.angle or args.slice:
        cuts = [(axis, int(lo), int(hi)) for axis, lo, hi in args.slice]
        if args.eye:
            return {'custom': {'eye': args.eye, 'look': args.look, 'fov': args.fov, 'slices': cuts}}
        angle = args.angle or {'x': [90, 0], 'y': [0, 90], 'z': [0, 0]}[cuts[0][0]]
        return {'custom': {'angle': angle, 'slices': cuts}}
    views = read_views(args.cameras) if args.cameras else standard_views(scene, args.source)
    if args.view:
        missing = set(args.view) - views.keys()
        if missing:
            raise ValueError(f'Unknown view {sorted(missing)}. Available: {", ".join(views)}')
        views = {key: views[key] for key in args.view}
    return views


def contact_sheet(views, title, out):
    cols = 4 if len(views) >= 7 else min(3, math.ceil(math.sqrt(len(views))))
    w, h, gap, bar = 432, 324, 12, 35
    paper = Image.new('RGB', (cols * (w + gap) + gap, 50 + math.ceil(len(views)/cols) * (h + bar + gap)),
                      '#182330')
    draw = ImageDraw.Draw(paper)
    font = ImageFont.load_default(size=17)
    detail = ImageFont.load_default(size=14)
    draw.text((gap, 14), f'{title}   /   {len(views)} VIEWS', font=font, fill='#f0f5fa')
    for n, (name, view) in enumerate(views.items()):
        x, y = gap + (n % cols) * (w + gap), 50 + (n // cols) * (h + bar + gap)
        with Image.open(out / f'{name}.png') as im:
            im.thumbnail((w, h), Image.Resampling.LANCZOS)
            paper.paste(im, (x + (w - im.width) // 2, y + (h - im.height) // 2))
        draw.text((x, y+h+7), f'{n+1:02}    {name.upper()}', font=font, fill='#f0f5fa')
        if 'eye' in view:
            caption = 'eye  ' + '  '.join(f'{v:g}' for v in view['eye'])
        elif view.get('slices'):
            caption = '   '.join(f'{a}  {lo} .. {hi}' for a, lo, hi in view['slices'])
        else:
            caption = 'ortho   %g / %g' % tuple(view['angle'])
        draw.text((x+w, y+h+9), caption, font=detail, anchor='ra', fill='#a5c9d7')
    paper.save(out / 'sheet.png')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', nargs='?', default='tree', help='Site (tree/alice/marisa/scarlet/eientei) or a .nbt file')
    parser.add_argument('--colors', type=Path, help='Optional GLC3 .local.bin for a standalone template')
    parser.add_argument('--out', type=Path, help='Output directory (default: build/landmark-previews/<name>)')
    parser.add_argument('--size', type=int, nargs=2, default=(1024, 768), metavar=('WIDTH', 'HEIGHT'))
    parser.add_argument('--aa', type=int, choices=(1, 2, 3), default=2, help='Samples per axis')
    parser.add_argument('--cameras', type=Path, help='Replay a views.json instead of the default cameras')
    parser.add_argument('--view', action='append', help='Render only this named view (repeatable)')
    parser.add_argument('--angle', type=float, nargs=2, metavar=('AZ', 'EL'), help='Orthographic, 0=south, 90=east')
    parser.add_argument('--eye', type=float, nargs=3, metavar=('X', 'Y', 'Z'), help='Perspective eye position')
    parser.add_argument('--look', type=float, nargs=3, metavar=('X', 'Y', 'Z'), help='Perspective target')
    parser.add_argument('--fov', type=float, default=70., help='Vertical field of view in degrees')
    parser.add_argument('--slice', nargs=3, action='append', default=[], metavar=('AXIS', 'MIN', 'MAX'),
                        help='Keep inclusive local coordinates, e.g. --slice y 20 30 (repeatable)')
    args = parser.parse_args()
    if min(args.size) < 1 or bool(args.eye) != bool(args.look) or (args.angle and args.eye):
        parser.error('Use a positive size and either --angle or both --eye and --look')
    if (args.cameras or args.view) and (args.eye or args.angle or args.slice):
        parser.error('Use a named view or a custom camera, not both')
    if any(axis not in ('x', 'y', 'z') for axis, _, _ in args.slice):
        parser.error('Slice axis must be x, y or z')
    name = Path(args.source).stem
    out = args.out or ROOT / 'build/landmark-previews' / name
    if not args.out and (args.eye or args.angle or args.slice or args.cameras or args.view):
        out /= 'detail'
    try:
        scene = load_scene(args.source, args.colors)
        views = select_views(args, scene)
        out.mkdir(parents=True, exist_ok=True)
        for key, view in views.items():
            render(scene, view, tuple(args.size), args.aa).save(out / f'{key}.png')
        saved = out / 'views.json'
        if not args.cameras or saved.resolve() != args.cameras.resolve():
            saved.write_text(json.dumps(views, indent=2) + '\n', encoding='utf-8')
        if len(views) > 1:
            contact_sheet(views, name, out)
        print(out / ('sheet.png' if len(views) > 1 else f'{next(iter(views))}.png'))
    except (OSError, ValueError, struct.error, KeyError, IndexError) as err:
        parser.error(str(err))


if __name__ == '__main__':
    main()
