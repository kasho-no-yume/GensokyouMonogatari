"""Bounds and contact sheets for 隙间渡. The portal is composited only on the opening study."""

import math
from functools import lru_cache

import numpy as np
from PIL import Image, ImageDraw, ImageEnhance, ImageFilter, ImageFont, ImageOps

from _bbmodel_kit import cube_world_faces, mesh_world_faces, render_view, rot_matrix_zyx


def split_scene(doc):
    elements = {e['uuid']: e for e in doc['elements']}
    animators = doc['animations'][0]['animators']
    still, moving = {}, []

    def visit(node):
        assert not any(node['rotation'])  # All bind transforms are on the elements.
        faces = []
        for child in node['children']:
            if isinstance(child, dict):
                visit(child)
                continue
            e = elements[child]
            fn = cube_world_faces if e['type'] == 'cube' else mesh_world_faces
            faces.extend(fn(e, []))
        if node['uuid'] not in animators:
            still[node['name']] = faces
            return
        keys = animators[node['uuid']]['keyframes']
        values = np.array([[float(k['data_points'][0][axis]) for axis in 'xyz'] for k in keys])
        assert np.array_equal(values[0], values[-1])
        assert np.allclose([k['time'] for k in keys], np.linspace(0, doc['animations'][0]['length'], len(keys)))
        moving.append((faces, np.array(node['origin']), keys[0]['channel'], values))

    for group in doc['outliner']:
        visit(group)
    assert len(moving) == len(animators)
    return still, moving


def pose(scene, phase=None):
    still, moving = scene
    result = [face for faces in still.values() for face in faces]
    for faces, pivot, channel, values in moving:
        if phase is None:
            result.extend(faces)
            continue
        p = phase * (len(values) - 1)
        i = min(int(p), len(values) - 2)
        value = values[i] + (values[i + 1] - values[i]) * (p - i)
        if channel == 'rotation':
            matrix = rot_matrix_zyx(*value)
            result.extend(((v - pivot) @ matrix.T + pivot, uv) for v, uv in faces)
        else:
            result.extend((v + value, uv) for v, uv in faces)
    return result


def swept_bounds(faces, pivot, channel, values):
    points = np.vstack([v for v, _ in faces])
    if channel == 'position':
        return points.min(0) + values.min(0), points.max(0) + values.max(0)
    # Bound sin and cos over each entire linear key interval, including between keys.
    lo, hi = points - pivot, points - pivot
    for axis, a in enumerate(np.deg2rad(np.abs(values).max(0))):
        assert a < math.pi / 2
        if a == 0:
            continue
        pair = [(axis + 1) % 3, (axis + 2) % 3]
        delta = np.maximum(abs(lo[:, pair]), abs(hi[:, pair]))[:, ::-1] * math.sin(a)
        lo[:, pair] = np.minimum(lo[:, pair], lo[:, pair] * math.cos(a)) - delta
        hi[:, pair] = np.maximum(hi[:, pair], hi[:, pair] * math.cos(a)) + delta
    return lo.min(0) + pivot, hi.max(0) + pivot


def measure(doc, tier, stats):
    still, moving = split_scene(doc)
    half = 16 if tier == 3 else 18
    anchor = still['sukima_anchor']
    assert not anchor
    center = next(n['origin'] for n in doc['outliner'] if n['name'] == 'sukima_anchor')
    top = 2 * center[1] - 5
    bounds = [swept_bounds(*part) for part in moving]
    # A full-depth walk-through corridor, including the dangling charms at both entrances.
    def clear(low, high):
        return low[0] >= half or high[0] <= -half or high[1] <= 4.75 or low[1] >= top

    for name, faces in still.items():
        if not all(clear(v.min(0), v.max(0)) for v, _ in faces):
            raise ValueError(f'{name} obstructs the passage')
    assert all(clear(*box) for box in bounds)
    low, high = np.asarray(bounds).min(0)[0], np.asarray(bounds).max(0)[1]
    # Every moving part stays strictly inside the fixed silhouette's outside dimensions.
    assert np.all(low > stats['bbox_min_units']) and np.all(high < stats['bbox_max_units'])
    extent = np.array(stats['bbox_max_units'])
    grid = [2 * math.ceil((extent[i] - 8) / 16) + 1 for i in (0, 2)]
    stats.update(slotOrder=[], portal_origin=center, corridor_xy=[-half, 4.75, half, top],
                 idle_tracks=len(moving),
                 moving_bounds_units=[(np.floor(low * 1000) / 1000).tolist(), (np.ceil(high * 1000) / 1000).tolist()],
                 anim_max_blocks=stats['static_size_blocks'],
                 centered_grid_blocks=[grid[0], math.ceil(extent[1] / 16), grid[1]],
                 clearance_blocks=[math.ceil(d) for d in stats['static_size_blocks']])


BG = (20, 17, 33)
GOLD = '#f4ca83'
SILVER = '#ebe3fe'
MUTED = '#b5abc9'
LINE = '#66516b'


@lru_cache(None)
def font(size, title=False):
    for path in (('simkai.ttf', 'msyh.ttc') if title else ('msyh.ttc', 'simsun.ttc')) + (
            'NotoSerifCJK-Regular.ttc', 'NotoSansCJK-Regular.ttc'):
        try:
            return ImageFont.truetype(path, size)
        except OSError:
            pass
    raise OSError('Install a CJK font (KaiTi, Microsoft YaHei, or Noto CJK) to render the sheets')


def board(size, title, legend):
    w, h = size
    img = ImageOps.colorize(Image.radial_gradient('L').resize(size), '#34263f', '#131220')
    draw = ImageDraw.Draw(img)
    draw.text((62, 58), title, GOLD, font(54, True), anchor='lm')
    draw.text((w - 65, 60), legend, SILVER, font(24), anchor='rm')
    draw.line((60, 112, w - 60, 112), LINE, 2)
    for x in (60, w - 60):
        draw.polygon([(x - 7, 112), (x, 108), (x + 7, 112), (x, 116)], GOLD)
    return img


def view(img, faces, atlas, box, center, scale, yaw, pitch, aa=2, shadow=False):
    x, y, w, h = box
    raw = render_view(faces, atlas, w * aa, h * aa, center, h / scale, yaw, pitch, '', BG)
    # Key out the flat preview background before downsampling the silhouette.
    mask = np.any(np.asarray(raw) != BG, axis=2)
    raw = ImageEnhance.Brightness(raw).enhance(1.09)
    raw.putalpha(Image.fromarray(mask))
    if shadow:
        bottom = y + h / 2 + center[1] * scale * math.cos(math.radians(pitch))
        shade = Image.new('L', (w, h))
        r = scale * 7
        ImageDraw.Draw(shade).ellipse((w * .07, bottom - y - r, w * .93, bottom - y + r), 200)
        img.paste('#090714', (x, y, x + w, y + h), shade.filter(ImageFilter.GaussianBlur(r * .63)))
    raw = raw.resize((w, h), Image.Resampling.LANCZOS)
    img.paste(raw, (x, y), raw)


def aperture(img, root, x, y, w, h):
    """Use the project's eye field for scale reference, never in the idle model or atlas."""
    path = root / 'src/main/resources/assets/gensokyou/textures/entity/sukima_portal.png'
    field = Image.open(path).convert('RGB').resize((w, h), Image.Resampling.LANCZOS)
    field = ImageEnhance.Brightness(field).enhance(1.28)
    shape = [(0, -1), (-.17, -.89), (-.49, -.76), (-.71, -.56), (-.87, -.32),
             (-.99, -.07), (-.96, .23), (-.79, .53), (-.51, .77), (-.19, .9)]
    shape += [(-u, -v) for u, v in shape]
    mask = Image.new('L', (w, h))
    ImageDraw.Draw(mask).polygon([((u + 1) * w / 2, (v + 1) * h / 2) for u, v in shape], 255)
    outer = Image.new('L', (w + 140, h + 140))
    outer.paste(mask, (70, 70))
    for color, blur, inset in [('#9b47e7', 29, 0), ('#632599', 1.5, 0), ('#fa99ff', 1, 4), ('#bc39d0', 0, 7)]:
        glow = outer.resize((outer.width - inset * 2, outer.height - inset * 2)).filter(ImageFilter.GaussianBlur(blur))
        a, b = x - glow.width // 2, y - glow.height // 2
        img.paste(color, (a, b, a + glow.width, b + glow.height), glow)
    img.paste(field.resize((w - 18, h - 18)), (x - w // 2 + 9, y - h // 2 + 9), mask.resize((w - 18, h - 18)))


def comparison(here, scenes, atlas, results, opening=False, phase=None):
    animated = phase is not None
    pitch, yaw = (6, 0) if opening else (16, 18)
    title = '隙间渡'
    legend = '隙间开启  /  效果示意' if opening else '灵力传送仪式  /  同比例对照'
    if animated:
        legend = '待机循环  /  8 秒'
    img = board((1880, 1040), title, legend)
    draw = ImageDraw.Draw(img)
    for t, x, w, name in [(3, 426, 840, '系铃'), (4, 1350, 1050, '引灯')]:
        faces = pose(scenes[t], phase)
        box = (x - w // 2, 120, w, 810)
        view(img, faces, atlas, box, (0, 36, 0), 8.45, yaw, pitch, 1 if animated else 2, True)
        if opening:
            cy = results[t]['portal_origin'][1]
            y = round(525 + (36 - cy) * 8.45 * math.cos(math.radians(pitch)))
            aperture(img, here.parents[1], x, y, 208 if t == 3 else 244, round((2 * cy - 10) * 8.4))
        draw.text((x, 947), f'T{t}   ·   {name}', GOLD, font(36, True), anchor='mm')
        width, height, depth = results[t]['anim_max_blocks']
        draw.text((x, 994), f'{width:g} × {depth:g} × {height:g} 格   /   宽 × 深 × 高', MUTED, font(19), anchor='mm')
    return img


def details(tier, faces, atlas):
    img = board((1920, 1060), f'隙间渡   T{tier}', '系铃' if tier == 3 else '引灯')
    draw = ImageDraw.Draw(img)
    h = 32 if tier == 3 else 40
    views = [((22, 124, 950, 882), 10.6, 23, 22, '正面斜视'),
             ((990, 134, 516, 396), 5.9, 0, 0, '正面  +Z'),
             ((1520, 134, 386, 396), 5.8, 90, 0, '侧面'),
             ((990, 586, 440, 398), 5, 0, 90, '俯视'),
             ((1450, 586, 456, 398), 5, 198, 13, '背面斜视')]
    for box, scale, yaw, pitch, label in views:
        x, y, w, height = box
        view(img, faces, atlas, box, (0, h, 0), scale * (1 if tier == 3 else .73), yaw, pitch,
             shadow=yaw == 23)
        draw.text((x + w / 2, y + height + 20), label, MUTED, font(21), anchor='mm')
    return img


def anchors(scenes, atlas, results):
    img = board((1760, 870), '隙间渡   定位图', '俯视  /  正面朝 +Z  /  16 单位 = 1 格')
    draw = ImageDraw.Draw(img)
    for t, x in [(3, 425), (4, 1290)]:
        base = scenes[t][0]
        faces = base['landing'] + base['ferry_seal']
        y, scale = 426, 8
        view(img, faces, atlas, (x - 424, y - 244, 848, 488), (0, 0, 0), scale, 0, 90)
        half = results[t]['corridor_xy'][2] * scale
        cy = results[t]['portal_origin'][1]
        draw.text((x, 160), f'T{t}     /     0 供位     /     slotOrder  [ ]', SILVER, font(22), anchor='mm')
        for side in (-1, 1):
            cx = x + side * (30 if t == 3 else 35) * scale
            draw.regular_polygon((cx, y, 68), 8, rotation=0, fill='#231c38', outline=GOLD, width=3)
            draw.text((cx, y), '门柱', GOLD, font(20), anchor='mm')
            draw.line((x - half, y, x + half, y), '#fe85ff', 5)
            draw.line((x, y + side * 75, x, y + side * 197), '#98f9e3', 4)
            draw.polygon([(x, y + side * 210), (x - 10, y + side * 188), (x + 10, y + side * 188)], '#98f9e3')
        draw.ellipse((x - 56, y - 56, x + 56, y + 56), outline=GOLD, width=3)
        draw.text((x, 710), f'隙间中心  (0, {cy:g}, 0)    /    门面  Z = 0', '#feacf4', font(22), anchor='mm')
        draw.text((x, 763), '中央眼印  ·  核心交互区', GOLD, font(21), anchor='mm')
        draw.text((x, 808), f'双向通道  ·  净宽 {half * 2 / scale / 16:g} 格', '#98f9e3', font(21), anchor='mm')
    return img


def draw_sheets(here, docs, atlas, results):
    scenes = {t: split_scene(doc) for t, doc in docs.items()}
    for t, scene in scenes.items():
        details(t, pose(scene), atlas).save(here / f't{t}.png')
    comparison(here, scenes, atlas, results).save(here / 'overview.png')
    comparison(here, scenes, atlas, results, opening=True).save(here / 'opening.png')
    anchors(scenes, atlas, results).save(here / 'anchors.png')


def animate(here, docs, atlas, results):
    scenes = {t: split_scene(doc) for t, doc in docs.items()}
    frames = [comparison(here, scenes, atlas, results, phase=i / 80).resize((1128, 624), Image.Resampling.LANCZOS)
              for i in range(80)]
    frames[0].save(here / 'idle.webp', save_all=True, append_images=frames[1:], duration=100, loop=0,
                   lossless=True, method=4)
