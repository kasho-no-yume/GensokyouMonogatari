"""Editable suspended-bell study. Run with Python 3; no external packages."""
import base64
import json
import math
import uuid
from pathlib import Path

HERE = Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / 'src/main/resources/assets/gensokyou/textures/block'
textures, parts, groups = [], [], []


def uid(name):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, 'gensokyou:bell/' + name))


def material(name):
    data = (ASSETS / (name + '.png')).read_bytes()
    textures.append(dict(name=name + '.png', uuid=uid(name), id=str(len(textures)),
                         source='data:image/png;base64,' + base64.b64encode(data).decode(),
                         mode='bitmap', saved=True))
    return len(textures) - 1


stone, wood, bronze, gold, jade, silk = map(material, ['ritual_stone_0', 'sacred_wood',
    'ritual_fitting_seat_1', 'ritual_fitting_copper', 'ritual_fitting_jewel_2', 'ritual_fitting_seat_4'])


def group(name, pivot):
    groups.append(dict(name=name, uuid=uid(name), origin=pivot, children=[], isOpen=False))


def add(part):
    part['uuid'] = uid(str(len(parts)) + part['name'])
    groups[-1]['children'].append(part['uuid'])
    parts.append(part)


def box(name, center, size, mat, rotation=(0, 0, 0)):
    lo = [a-b/2 for a, b in zip(center, size)]
    hi = [a+b/2 for a, b in zip(center, size)]
    faces = {k: dict(uv=[0, 0, min(16, w), min(16, h)], texture=mat)
             for k, w, h in [('north', size[0], size[1]), ('south', size[0], size[1]),
                             ('east', size[2], size[1]), ('west', size[2], size[1]),
                             ('up', size[0], size[2]), ('down', size[0], size[2])]}
    add({'type': 'cube', 'name': name, 'from': lo, 'to': hi, 'origin': center,
         'faces': faces, 'rotation': rotation, 'box_uv': False})


group('01 · 石础与木架', [0, 0, 0])
for sign in [-1, 1]:
    x = sign*24
    box('船形长础', [x, 1.5, 0], [10, 3, 28], stone)
    box('柱座', [x, 4, 0], [8, 2, 11], bronze)
    box('立柱', [x, 23, 0], [5, 38, 5], wood)
    for z in [-1, 1]:
        box('前后斜撑', [x, 10, z*5.8], [3, 17, 3], wood, [-z*32, 0, 0])
    box('托肘', [sign*20.5, 38, 0], [3, 12, 4], wood, [0, 0, sign*42])
    box('柱箍', [x, 33, 0], [5.5, 1.5, 5.5], gold)
box('承重梁', [0, 43, 0], [62, 5, 6], wood)
box('压梁', [0, 46, 0], [52, 1.6, 7], bronze)
for s in [-1, 1]:
    box('微挑的梁端', [s*28, 46.8, 0], [9, 1.6, 7], bronze, [0, 0, s*10])
    box('铜包头', [s*30.5, 43, 0], [1.4, 5.2, 6.2], gold)

group('02 · 钟体（绕吊点摆动）', [0, 40, 0])
for s in [-1, 1]:
    box('钮耳', [s*1.8, 37.6, 0], [1.4, 5, 2], gold)
box('穿销', [0, 40, 0], [6, 2, 2], bronze)
# Revolve the outer profile, turn under the lip, then return up the cavity.
profile = [(1.8,36, gold),(4,35,bronze),(6.6,33,bronze),(7.5,31,gold),
           (7.6,30,bronze),(8.1,25,bronze),(8.5,19,gold),(8.6,18.3,bronze),
           (9.3,14,bronze),(10.7,12.2,gold),(10.9,11,gold),(9.6,11,bronze),
           (8.4,14,bronze),(6.6,30,bronze),(2,33,bronze)]
n = 16
verts, faces = {}, {}
for j, (r, y, mat) in enumerate(profile):
    for i in range(n):
        a = (i+.5)*math.tau/n
        verts[f'{j}_{i}'] = [round(r*math.cos(a), 4), y, round(r*math.sin(a), 4)]
for j, (_, y, mat) in enumerate(profile[:-1]):
    for i in range(n):
        k = (i+1)%n
        ids = [f'{j}_{i}', f'{j}_{k}', f'{j+1}_{k}', f'{j+1}_{i}']
        h = max(1, abs(profile[j+1][1]-y))
        faces[f'f{j}_{i}'] = dict(vertices=ids, uv=dict(zip(ids, [[0,0],[4,0],[4,h],[0,h]])), texture=mat)
for j, reverse in [(0,True),(len(profile)-1,False)]:
    ids = [f'{j}_{i}' for i in (reversed(range(n)) if reverse else range(n))]
    middle = f'center{j}'
    verts[middle] = [0,profile[j][1],0]
    for i in range(n):
        tri = [middle,ids[i],ids[(i+1)%n]]
        faces[f'cap{j}_{i}'] = dict(vertices=tri, uv={k:[8+verts[k][0],8+verts[k][2]] for k in tri}, texture=bronze)
add(dict(type='mesh', name='折面青铜 · 空腔与外翻钟唇', origin=[0,0,0], vertices=verts, faces=faces))
for s in [-1,1]:
    box('撞座', [0, 21.5, s*8.3], [4.3,4.3,.7], gold, [0,0,45])
    box('撞座芯', [0, 21.5, s*8.75], [2.4,2.4,.5], bronze, [0,0,45])
    for x in [-3,0,3]:
        for y in [27,29]:
            box('乳钉', [x,y,s*(7.6-abs(x)*.20)], [1,1,1.3], gold)

group('03 · 撞木与悬索', [0, 42, 19])
box('出挑悬臂', [0,44,13], [3,3,30], wood)
for z in [15,25]:
    box('悬索', [0,32.8,z], [.8,20.5,.8], gold)
    box('索箍', [0,21.5,z], [4.4,4.4,1.2], silk)
box('悬撞木', [0,21.5,20], [4,4,16], wood)
group('04 · 镇魂结', [-27,41,0])
box('结绳', [-28,38,0], [.7,6,.7], gold)
box('结心', [-28,34,0], [2.5,2.5,1.3], jade, [0,0,45])
for s in [-1,1]:
    box('垂穗', [-28+s*.95,30+s*.65,0], [1.2,6,1], silk, [0,0,s*9])

model = dict(meta=dict(format_version='4.10', model_format='free', box_uv=False),
             name='镇魂梵钟', resolution=dict(width=16,height=16), elements=parts,
             outliner=groups, textures=textures)
(HERE/'chinkon-bell.bbmodel').write_text(json.dumps(model, ensure_ascii=False, separators=(',',':')), encoding='utf8')
