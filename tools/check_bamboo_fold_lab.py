"""Check the last complete solo and TCP fold trials. Pillow reads the actual observer frames."""
import csv
import math
import re
import statistics
import sys
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageStat

NATIVE = '--native' in sys.argv
LAB = Path(__file__).resolve().parents[1] / ('build/bamboo-fold-native' if NATIVE else 'build/bamboo-fold-lab')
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
        if NATIVE:
            for step in ('AD_THROUGH', 'CB_THROUGH'):
                samples = [row for key, row in rows.items() if re.fullmatch(step + r'-\d+', key)]
                assert samples, (role, step)
                if role == 'beta':
                    assert all(r.count(' peer=') == 1 for r in samples), samples
                else:
                    eyes = [tuple(map(float, r.split('camera=(')[1].split(')')[0].split(','))) for r in samples]
                    assert all(z in (5.5, 517.5) for x, y, z in eyes), eyes
                    xs = [x - (1024 if z > 500 else 0) for x, y, z in eyes]
                    assert all(-1e-5 <= b - a <= .5 for a, b in zip(xs, xs[1:])), xs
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


def timings(rows, key):
    times = sorted(int(r[key]) / 1e6 for r in rows)
    return round(statistics.median(times), 2), round(times[math.ceil(len(times) * .95) - 1], 2)


def metrics(root, saved):
    with (root / 'server/metrics.csv').open(encoding='utf-8') as f:
        ticks = list(csv.DictReader(f))
    frames = {}
    for role in ('alpha', 'beta'):
        with (root / role / 'frame-times.csv').open(encoding='utf-8') as f:
            frames[role] = list(csv.DictReader(f))
    for name in ('WOODS', 'RUN', 'GROVE_LINKED', 'GROVE_STEADY', 'RELEASE'):
        # The steady control and treatment use equal windows. Keep the original 80-tick
        # snapshot of the moving and arrival phases separate, even on a saved world.
        steady = name in ('WOODS', 'GROVE_STEADY')
        count = 240 if steady else 80
        rows = [r for r in ticks if r['step'] == name]
        assert len(rows) > count, name
        tail = rows[-count:]
        loads, generated = (int(tail[-1][k]) - int(rows[-count - 1][k]) for k in ('loads', 'newChunks'))
        print(name, 'last', count, 'ticks, loads/new:', loads, generated, 'medians:',
              {k: round(statistics.median(float(r[k]) for r in tail), 2)
               for k in ('faces', 'tracked', 'playerChunks', 'peerChunks', 'holders', 'sentA', 'sentB')})
        print('server p50/p95 ms, vanilla:', timings(tail, 'tickNs'), 'through Post:', timings(tail, 'postNs'))
        if name in ('WOODS', 'RELEASE'):
            assert all(r['tracked'] == r['playerChunks'] == r['peerChunks'] == r['faces'] == '0' for r in tail), tail[-1]
        if name in ('GROVE_LINKED', 'GROVE_STEADY'):
            assert all(int(r['faces']) >= 2 and int(r['tracked']) > 0 for r in tail), tail[-1]
        if steady and saved:
            assert loads == generated == 0, (name, loads, generated)
            for key in ('holders', 'tracked', 'playerChunks', 'peerChunks'):
                assert len({r[key] for r in tail}) == 1, (name, key)
        for role, readings in frames.items():
            rows = [r for r in readings if r['step'] == name]
            sample = [r for r in rows if int(r['tick']) > int(rows[-1]['tick']) - count]
            print(role, 'frame p50/p95 ms:', timings(sample, 'ns'),
                  'chunks', statistics.median(int(r['chunks']) for r in sample), 'frames', len(sample))
            if steady and saved:
                assert len({r['chunks'] for r in sample}) == 1, (role, name)
    print('peak holders/tickets/watched:', *(max(int(r[key]) for r in ticks) for key in ('holders', 'tracked', 'playerChunks')))


def marker_track(root, shots, steps, source, destination):
    # Camera, not player: during interpolation the camera can still be on the old sheet.
    samples = []
    for name, line in shots.items():
        if name.split('-')[0] not in steps:
            continue
        x, _, z = map(float, line.split('camera=(')[1].split(')')[0].split(','))
        plane, lane = min((source, destination), key=lambda p: abs(p[1] - z))
        assert abs(z - lane) < 1e-5, line
        with Image.open(root / 'alpha/screenshots' / (name + '.png')) as image:
            u, v = image.width // 2, image.height // 2
            rgb = tuple(ImageStat.Stat(image.convert('RGB').crop((u - 10, v - 10, u + 10, v + 10))).median)
        samples.append((name, x - plane, rgb))
    assert any(-.25 <= d < 0 for _, d, _ in samples) and any(0 <= d <= .25 for _, d, _ in samples), steps
    jumps = []
    for a, b in zip(samples, samples[1:]):
        assert -.001 <= b[1] - a[1] <= .5, (a, b)
        delta = max(abs(i - j) for i, j in zip(a[2], b[2]))
        assert delta <= 12, (a, b)
        jumps.append(delta)
    nearest = [min((s for s in samples if (s[1] < 0) == before), key=lambda s: abs(s[1])) for before in (True, False)]
    print(steps[-1], 'frames:', len(samples), 'max adjacent RGB step:', max(jumps),
          'nearest before/after:', [(name, round(d, 3), rgb) for name, d, rgb in nearest])


def ground_coverage(root, shots, fog):
    # In this horizontal Y=80 lane the bottom 40% sees ground within 20 blocks, well
    # inside the 28-block mist limit. A missing side column leaves a wedge of solid fog.
    holes = {}
    for name in shots:
        if name.split('-')[0] not in ('THROUGH', 'APPROACH', 'AT_FACE', 'ACROSS'):
            continue
        with Image.open(root / 'alpha/screenshots' / (name + '.png')) as frame:
            floor = frame.crop((0, frame.height * 3 // 5, frame.width, frame.height)).convert('RGB')
            diff = ImageChops.difference(floor, Image.new('RGB', floor.size, fog))
            holes[name] = diff.convert('L').histogram()[0]
    print('undergrowth ground check:', len(holes), 'frames, peak fog pixels:', max(holes.values()))
    assert max(holes.values()) == 0, {k: n for k, n in holes.items() if n}


def mist(root, shots, source, destination):
    colors = {}
    for name in ('SAME_EIGHT', 'FOLD_EIGHT', 'APPROACH', 'AT_FACE', 'ACROSS', 'CANOPY', 'CROWN_THROUGH', 'ABOVE', 'ROOF', 'OUTSIDE'):
        with Image.open(root / 'alpha/screenshots' / (name + '.png')) as frame:
            image = frame.convert('RGB')
            x, y = image.width // 2, image.height // 2
            colors[name] = tuple(ImageStat.Stat(image.crop((x - 10, y - 10, x + 10, y + 10))).median)
            deviation = max(ImageStat.Stat(image).stddev)
            if name == 'ABOVE':
                assert deviation < 2, (name, deviation)
            if name in ('ROOF', 'OUTSIDE'):
                assert deviation > 5, (name, deviation)
    print('marker RGB:', colors)
    near, across = colors['SAME_EIGHT'], colors['FOLD_EIGHT']
    assert near[1] - near[0] > 20 and near[1] - near[2] > 30, near
    assert max(abs(a - b) for a, b in zip(near, across)) <= 6, (near, across)
    assert math.dist(colors['CANOPY'], colors['ABOVE']) < .7 * math.dist(across, colors['ABOVE']), colors
    assert math.dist(colors['CROWN_THROUGH'], colors['ABOVE']) > math.dist(colors['CANOPY'], colors['ABOVE'])
    marker_track(root, shots, ('FOLD_EIGHT', 'APPROACH', 'AT_FACE', 'ACROSS'), source, destination)
    marker_track(root, shots, ('CANOPY', 'CROWN_THROUGH'), source, destination)
    ground_coverage(root, shots, colors['ABOVE'])
    assert 'markers=3' in shots['ROOF_SCALE'], shots['ROOF_SCALE']
    with Image.open(root / 'alpha/screenshots/ROOF_SCALE.png') as frame:
        image = frame.convert('RGB')
        x, y = image.width // 2, image.height // 2
        # 70-degree vertical field of view with the 1.1x flight modifier, facing east.
        def patch(dx, dz):
            u = x + round(y * dz / dx / math.tan(math.radians(77 / 2)))
            return tuple(ImageStat.Stat(image.crop((u - 4, y - 4, u + 4, y + 4))).median)
        close, mid, far, fog = patch(7, -3), patch(18, 0), patch(31, 13), patch(31, 19)
        print('roof near/buffer/forest/background:', close, mid, far, fog)
        assert close[1] - close[2] > 50 and math.dist(close, fog) > math.dist(mid, fog) + 20, (close, mid)
        assert math.dist(mid, fog) > 15 and math.dist(far, fog) < 4, (mid, far, fog)


def grove():
    root = LAB / 'grove'
    server = reports(root / 'server/observations.txt')
    paths = (root / 'server/paths.txt').read_text(encoding='utf-8').splitlines()
    point = r'Point\[x=([\d.-]+), z=([\d.-]+)\]'
    (x, z), (u, v), (sx, sz), (nx, nz) = [tuple(map(float, p)) for p in re.findall(point, paths[0])]
    routes = {line.split()[0]: line for line in paths[1:]}
    ids = {name: list(map(int, re.findall(r'Crossing\[index=(\d+)', line))) for name, line in routes.items()}
    assert not ids['ORDINARY'] and ids['KNOWN'] == [0] and len(ids['RUN']) >= 3 and len(ids['DIAGONAL']) == 2 and len(ids['CORNER']) == 1, ids
    print('saved routes:', ids)

    def end(name):
        a, b = map(float, re.search('end=' + point, routes[name]).groups())
        return a, 112, b

    before, after = (x - 1, 80, z), (u + 1, 80, v)
    expected = {'ORDINARY': end('ORDINARY'), 'RUN': end('RUN'), 'THROUGH': after, 'BACK': before,
                'KNOWN': end('KNOWN'), 'KNOWN_BACK': tuple(map(float, server['KNOWN_START'].split('A=(')[1].split(')')[0].split(','))),
                'APPROACH': (x - .25, 80, z), 'AT_FACE': (u, 80, v), 'ACROSS': (u + .25, 80, v),
                'CROWN_THROUGH': (u + 1, 98, v),
                'REPLAY': after, 'REVERSE': before, 'PEER_THROUGH': after, 'PEER_BACK': before,
                'FLY': (u + 2.75, 384, v), 'FLY_BACK': (x - 12.25, 384, z), 'BELOW': (u + 2.75, 27, v),
                'SOUTH_THROUGH': (nx, 80, nz + 1), 'SOUTH_BACK': (sx, 80, sz - 1),
                'DOUBLE': (x - 1, 112, z + 7), 'SPLIT': end('DIAGONAL'), 'TURN': (x - 1, 112, z + 7),
                'CORNER': (x - 1, 112, z + 7.5)}
    log = (root / 'server/logs/debug.log').read_text(encoding='utf-8', errors='replace')
    layout = re.search(r'Bamboo folds (SAVED|NEW): .*', log)
    assert layout and ('--replay' not in sys.argv or layout[1] == 'SAVED'), 'Expected saved fold table for --replay'
    print(layout[0])
    players = dict(re.findall(r'(Fold[AB])\[.*?logged in with entity id (\d+)', log))
    for role, actor in [('alpha', 'A'), ('beta', 'B')]:
        shots = reports(root / role / 'observations.txt')
        for step, pos in expected.items():
            if step.startswith('PEER_') != (actor == 'B'):
                continue
            actual = tuple(map(float, server[step].split(actor + '=(')[1].split(')')[0].split(',')))
            predicted = tuple(map(float, shots[step].split('(')[1].split(')')[0].split(',')))
            assert math.dist(actual, pos) < 1e-5 and 'flying=true' in server[step], server[step]
            assert math.dist(predicted, pos) < 1e-5, shots[step]
        if NATIVE:
            pattern = r'Bamboo crossing side=\w+ player=' + players['Fold' + actor] + r' .*?faces=\[([\d, ]+)\] .*?actual=(\([^)]*\))'
            journal = (root / role / 'logs/debug.log').read_text(encoding='utf-8', errors='replace')
            crossings = re.findall(pattern, log)
            assert re.findall(pattern, journal) == crossings, (role, crossings, re.findall(pattern, journal))
            groups = [list(map(int, s.split(','))) for s, _ in crossings]
            a, b = ids['THROUGH'][0], ids['SOUTH'][0]
            pair = [[a], [a ^ 3]]
            diag = ids['DIAGONAL']
            back = [i ^ 3 for i in reversed(diag)]
            if actor == 'A':
                route = [[i] for i in ids['RUN']] + pair * 2 + [[a], [a]] + pair + [
                    [a], diag, back, [diag[0]], [diag[1]], back, ids['CORNER'], [ids['CORNER'][0] ^ 3],
                    [b], [b ^ 3], [0], [3]]
                assert groups == route, (groups, route)
                for step, face in [('GROVE_LINKED', a), ('GROVE_STEADY', a), ('SOUTH', b), ('KNOWN_START', 0), ('KNOWN', 3)]:
                    assert f'face={face} ready=true' in shots[step], shots[step]
                    assert f'probe={face} ready=true' in server[step], server[step]
            else:
                assert groups == pair, groups
            print(role, 'accepted crossing packets', len(groups))
    if NATIVE:
        released = re.findall(r'Bamboo observer disconnected: tickets (\d+) -> (\d+)', log)
        assert len(released) == 2 and int(released[0][1]) > 0 and released[1][1] == '0', released
        print('logout tickets:', released)
    metrics(root, layout[1] == 'SAVED')
    mist(root, reports(root / 'alpha/observations.txt'), (x, z), (u, v))
    print('PASS grove: face 0, ordinary, multi-cut, replay, ceiling, tunnel, oblique, corner, north/south, release, steady and mist')


if __name__ == '__main__' and '--walk' in sys.argv:
    walk()
elif __name__ == '__main__' and '--grove' in sys.argv:
    grove()
elif __name__ == '__main__':
    walk()
    for observer in ('alpha', 'beta'):
        frames(observer)
    reports(FLIGHT / 'server/observations.txt')
    for observer in ('alpha', 'server'):
        loading(observer)
