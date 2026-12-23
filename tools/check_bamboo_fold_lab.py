"""Check the last complete solo and TCP fold trials. Pillow reads the actual observer frames."""
import csv
import math
import re
import statistics
import sys
from pathlib import Path

from PIL import Image, ImageDraw

LAB = Path(__file__).resolve().parents[1] / 'build/bamboo-fold-lab'
FLIGHT = LAB / 'flight'


def reports(path):
    lines = path.read_text(encoding='utf-8').splitlines()
    assert lines[-1] == 'DONE', f'Incomplete run: {path}'
    return {line.split()[0]: line for line in lines[:-1]}


def walk():
    for role in ('solo', 'server'):
        rows = reports(LAB / role / 'observations.txt')
        assert 'marker=Block{minecraft:torch}' in rows['PLACE'] and 'marker=Block{minecraft:air}' in rows['REMOVE']
        assert 'wallD=Block{minecraft:lime_concrete}' in rows['PUSH'] and 'wallD=Block{minecraft:air}' in rows['BREAK']
        assert 'wallB=Block{minecraft:blue_concrete}' in rows['PASS_HIDDEN']
        for step, x in [('PUSH', 15.7), ('PASS_HIDDEN', 1041), ('AD_BACK', 15), ('CB_BACK', 1039)]:
            assert math.isclose(float(rows[step].split('A=(')[1].split(',')[0]), x, abs_tol=1e-6), rows[step]
    for role in ('solo', 'alpha', 'beta'):
        path = LAB / role
        rows = reports(path / ('client.txt' if role == 'solo' else 'observations.txt'))
        for step in ('HIDDEN', 'TRY_HIDDEN'):
            assert 'local=MISS remote=MISS' in rows[step], rows[step]
        if role != 'beta':
            assert 'remote=1040, 81, 517/west' in rows['VISIBLE']
        else:
            assert 'remote=13, 81, 7/east' in rows['STRAFE']
        assert 'Raycast too far' not in (path / 'logs/latest.log').read_text(encoding='utf-8')
    print('PASS solo + TCP: both walls, both picks, marker and return')


def unfolded(row):
    return float(row['x']) - (1024 if float(row['z']) > 500 else 0)


def frames(role):
    path = FLIGHT / role
    rows = reports(path / 'observations.txt')
    samples = [key for key in rows if re.fullmatch(r'(FAST|HIGH|FAST_BACK)-\d+', key)]
    sheet = Image.new('RGB', (8 * 124, math.ceil(len(samples) / 8) * 192))
    labels = ImageDraw.Draw(sheet)
    missing = []
    ids = set()
    tracks = {}
    for i, name in enumerate(samples):
        with Image.open(path / 'screenshots' / (name + '.png')) as image:
            cx, cy = image.width // 2, image.height // 2
            # Both actors face one another on the lane axis. The head is silhouetted against
            # the sky above the horizon; the lane, shadows and markers are outside this sample.
            head = image.crop((cx - 6, cy - 12, cx + 6, cy + 1)).convert('L')
            if sum(head.histogram()[:110]) < 10:
                missing.append(name)
            x, y = i % 8 * 124, i // 8 * 192
            sheet.paste(image.crop((cx - 90, cy - 50, cx + 90, cy + 215)).resize((120, 176)), (x, y + 15))
            labels.text((x, y), name, fill='white')
        if role == 'beta':
            assert rows[name].count(' peer=') == 1, rows[name]
            ids.add(rows[name].split(' peer=')[1].split('@')[0])
            x, y, z = map(float, rows[name].split('@(')[1].rstrip(')').split(', '))
            step = name.split('-')[0]
            assert z in (5.5, 517.5) and y == (384 if step == 'HIGH' else 81), rows[name]
            tracks.setdefault(step, []).append(x - (1024 if z > 500 else 0))
    sheet.save(path / 'cross.png')
    counts = {s: sum(n.startswith(s + '-') for n in samples) for s in ('FAST', 'FAST_BACK', 'HIGH')}
    assert min(counts.values()) > 0 and not missing and len(ids) <= 1, (role, counts, missing, ids)
    for step, positions in tracks.items():
        if step == 'FAST_BACK':
            positions.reverse()
        assert positions[0] < 16 < positions[-1] and all(a <= b + 1e-5 for a, b in zip(positions, positions[1:])), positions
    print('PASS', role, counts, 'missing=0', 'peer=' + ','.join(ids) if ids else '')


def loading(role):
    steps = {}
    with (FLIGHT / role / 'loading.txt').open(encoding='utf-8') as f:
        for row in csv.DictReader(f, delimiter=' '):
            steps.setdefault(row['step'], []).append(row)
    for step, speed, duration in [('FAST', 2.5, 6), ('FAST_BACK', -2.5, 6), ('HIGH', 2.5, 6),
                                  ('COLD', .75, 260), ('COLD_FAST', 2.5, 78), ('RETURN', -.75, 8)]:
        rows = steps[step]
        if role == 'alpha':
            assert len(rows) > duration
            for a, b in zip(rows[:duration], rows[1:]):
                assert math.isclose(unfolded(b) - unfolded(a), speed, abs_tol=1e-6), (a, b)
        else:
            assert all((float(r['x']) < 16) == (float(r['z']) < 500) for r in rows), step
        end = rows[-1]
        expected = {'RETURN': 12.75, 'FAST_BACK': 3.75}.get(step, 1042.75)
        assert float(end['x']) == expected and end['flying'] == 'true', end
        assert float(end['y']) == (384 if step == 'HIGH' else 81), end
    for prefix in ('', 'ENTITY_'):
        delay, recovery = steps[prefix + 'DELAY'], steps[prefix + 'RECOVER']
        assert all(float(r['x']) <= 12 and float(r['z']) == 5.5 for r in delay), delay[-1]
        assert all(float(r['x']) == 12 and r['ADReady'] == 'false' for r in delay[90:105]), delay[90]
        if role == 'alpha':
            if prefix:
                assert all(r['D'] == r['deferred'] == 'true' and r['peer'] == 'false' for r in delay[90:110]), delay[90]
                assert delay[110]['peer'] == 'true'
            else:
                assert all(r['reading'] == r['D'] == r['ADReady'] == 'false' for r in delay[:110])
                assert delay[110]['reading'] == 'true'
        assert delay[-1]['ADReady'] == 'true' and float(recovery[-1]['x']) == 1042 and float(recovery[-1]['z']) == 517.5
        print('PASS', role, prefix + 'DELAY', 'hold at', delay[-1]['x'], 'ready tick',
              next(r['tick'] for r in delay if r['ADReady'] == 'true'), 'recovered', recovery[-1]['x'])
    for step in ('COLD', 'COLD_FAST', 'DELAY', 'LEAVE'):
        sample = steps[step][-1 if step == 'LEAVE' else 0]
        for key in (('C', 'D') if role == 'alpha' else ('DFull', 'DWatched')):
            assert sample[key] == 'false', sample
        assert sample['ADReady'] == 'false'
    print('PASS', role, 'flight, cold approaches and release')


def grove():
    root = LAB / 'grove'
    server = reports(root / 'server/observations.txt')
    for role in ('alpha', 'beta'):
        reports(root / role / 'observations.txt')
    for step, expected in {
        'THROUGH': (2353, 80, 2615.5), 'BACK': (2159, 80, 2615.5),
        'REPLAY': (2353, 80, 2615.5), 'REVERSE': (2159, 80, 2615.5),
        'FLY': (2354.75, 384, 2615.5), 'FLY_BACK': (2147.75, 384, 2615.5),
        'BELOW': (2354.75, 27, 2615.5), 'SOUTH_THROUGH': (2408.5, 80, 1601),
        'SOUTH_BACK': (1928.5, 80, 2303),
    }.items():
        actual = tuple(map(float, server[step].split('A=(')[1].split(')')[0].split(',')))
        assert math.dist(actual, expected) < 1e-5 and 'flying=true' in server[step], server[step]
    assert ' faces=0 ' in server['RELEASE'], server['RELEASE']
    with (root / 'server/metrics.csv').open(encoding='utf-8') as f:
        ticks = list(csv.DictReader(f))
    for name in ('WOODS', 'GROVE_LINKED', 'RELEASE'):
        tail = [r for r in ticks if r['step'] == name][-80:]
        print(name, 'server last 80 ticks, medians:', {k: statistics.median(float(r[k]) for r in tail)
              for k in ('faces', 'tracked', 'playerChunks', 'sentA', 'sentB', 'avgTickNs')})
        for role in ('alpha', 'beta'):
            with (root / role / 'frame-times.csv').open(encoding='utf-8') as f:
                rows = [r for r in csv.DictReader(f) if r['step'] == name]
            times = sorted(float(r['ns']) / 1e6 for r in rows if int(r['tick']) > int(rows[-1]['tick']) - 80)
            print(role, 'frame ms p50/p95', round(statistics.median(times), 2), round(times[int(len(times) * .95)], 2))
    print('PASS grove: return, replay, above ceiling, tunnel, north/south and release')


if __name__ == '__main__' and '--grove' in sys.argv:
    grove()
elif __name__ == '__main__':
    walk()
    for observer in ('alpha', 'beta'):
        frames(observer)
    reports(FLIGHT / 'server/observations.txt')
    for observer in ('alpha', 'server'):
        loading(observer)
