"""Compile the palace into chunk-aligned pieces, a GLC2 tint map and one gameplay plan."""
import argparse
from collections import defaultdict, deque
import gzip
import json
from pathlib import Path
import sys

import garden
import halls
import palace
import trials
from drawing import ARENAS, CELLS, CHESTS, CUTS, DIR, GATES, KEYS, OUTDOORS, paint_gate, span

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'tools'))
from export_landmark_sample import RESOURCES, block_id, colors, structure

ORIGIN = 1650, 80, 2300
MIN = -194, -32, -236
SIZE = 384, 160, 480
TILE = 48
DATA = RESOURCES / 'data/gensokyou'
ASSETS = RESOURCES / 'assets/gensokyou'
FULL = {'brick', 'tile', 'wood', 'lamp', 'bookshelf', 'gensokyou:eientei_seal'}


def block(x, y, z):
    return CELLS.get((x, y, z), (None,))[0]


def verify():
    for area, (x1, y1, z1, x2, y2, z2) in (ARENAS | OUTDOORS).items():
        indoor = area in ARENAS
        assert not indoor or min(x2-x1, z2-z1) >= 120 and y2-y1 >= 54
        for x in span(x1-1, x2+1):
            for z in span(z1-1, z2+1):
                assert block(x, y1-1, z) in FULL, (area, 'floor', x, z)
                if indoor:
                    assert block(x, y2+1, z) in FULL, (area, 'roof', x, z)
                    if x in (x1-1, x2+1) or z in (z1-1, z2+1):
                        for y in span(y1, y2):
                            assert block(x, y, z) in FULL, (area, 'wall', x, y, z)
        margin = int(not indoor)
        for x, y, z in CELLS:
            if x1-margin <= x <= x2+margin and z1-margin <= z <= z2+margin and y1 <= y <= y2+margin:
                raise AssertionError((area, 'obstruction', x, y, z))
        for c in CHESTS:
            assert not (x1-1 <= c['x'] <= x2+1 and z1-1 <= c['z'] <= z2+1 and y1 <= c['y'] <= y2+1), c
    for g in GATES:
        for side, step in (('front', 1), ('back', -1)):
            x, y, z = g[side]
            for h, width in enumerate((0, 1, 2, 1, 0), 1):
                for dx in span(-width, width):
                    assert block(x+dx, y+h, z) == 'gensokyou:eientei_seal', (g, dx, h)
            for i in (1, 2, 3):
                p = z+step*i
                assert block(x, y, p) in FULL and not block(x, y+1, p) and not block(x, y+2, p), (g, p)
    for k in KEYS:
        assert block(k['x'], k['y'], k['z']) == 'gensokyou:eientei_'+k['puzzle'], k
    positions = set()
    for c in CHESTS:
        x, y, z = c['x'], c['y'], c['z']
        assert block(x, y-1, z) in FULL and not block(x, y, z) and not block(x, y+1, z), c
        assert (x, y, z) not in positions and all((x+i, y, z+j) not in positions for i, j in DIR), c
        positions.add((x, y, z))


def routes():
    # Two blocks of standing room, stair steps or a one-block jump. Add portals in story
    # order: a disconnected control behind its own lock must fail even if the final graph connects.
    solid = {p for p, (b, _, _) in CELLS.items() if b != 'curtain'}
    solid.update((c['x'], c['y'], c['z']) for c in CHESTS)

    def clear(x, y, z):
        return (x, y-1, z) in solid and (x, y, z) not in solid and (x, y+1, z) not in solid

    def adjacent(point):
        x, y, z = point['x'], point['y']-int('puzzle' in point), point['z']
        return any((x+i, y, z+j) in visited for i, j in DIR)

    visited = set()
    start = (0, 1, 238)
    for g in GATES + [None]:
        queue = deque([start])
        while queue:
            p = queue.popleft()
            if p in visited:
                continue
            visited.add(p)
            x, y, z = p
            assert clear(x, y, z), p
            for i, j in DIR:
                for h in (0, 1, -1):
                    nxt = x+i, y+h, z+j
                    if nxt in visited:
                        break
                    extra = (x, y+2, z) if h > 0 else (x+i, y+1, z+j)
                    if clear(*nxt) and (not h or extra not in solid):
                        queue.append(nxt)
                        break
        if g:
            x, y, z = g['front']
            assert (x, y+1, z+3) in visited, ('unreachable gate', g)
            for key in KEYS:
                if key['puzzle'] == g['requires']:
                    assert adjacent(key), ('blocked by own lock', key)
            x, y, z = g['back']
            start = x, y+1, z-3
            if g['name'] != 'courtyard':  # the forecourt is open to the sky
                assert start not in visited, ('leaking gate', g)
    for point in KEYS + CHESTS:
        assert adjacent(point), ('isolated', point)
    print(f'{len(visited):,} reachable positions')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    garden.build()
    halls.build()
    palace.build()
    trials.build()
    for gate in GATES:
        paint_gate(gate)
    verify()
    routes()
    for suffix in {v[0] for v in CELLS.values()}:
        name = block_id(suffix).removeprefix('gensokyou:')
        assert (ASSETS / f'blockstates/{name}.json').is_file(), name

    def emit(path, raw, binary=True):
        if args.check:
            actual = gzip.decompress(path.read_bytes()) if binary else path.read_bytes().replace(b'\r\n', b'\n')
            if actual != raw:
                raise SystemExit(f'Stale asset: {path}')
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(gzip.compress(raw, compresslevel=6, mtime=0) if binary else raw)

    parts = defaultdict(dict)
    for (x, y, z), state in CELLS.items():
        dx, dy, dz = x-MIN[0], y-MIN[1], z-MIN[2]
        assert 0 <= dx < SIZE[0] and 0 <= dy < SIZE[1] and 0 <= dz < SIZE[2], (x, y, z)
        parts[dx//TILE, dz//TILE][dx%TILE, dy, dz%TILE] = state
    assert len(parts) == SIZE[0]*SIZE[2]//(TILE*TILE)
    for (i, j), cells in sorted(parts.items()):
        emit(DATA / f'structure/eientei/m_{i}_{j}.nbt', structure(cells, 3955, (TILE, SIZE[1], TILE)))
    raw = colors(CELLS, ORIGIN)
    assert len(raw) < 4096*8192
    emit(ASSETS / 'landmark/eientei.bin', raw)
    layout = dict(origin=ORIGIN, minimum=MIN, size=SIZE, tile=TILE, excavations=CUTS,
                  arenas=ARENAS, outdoors=OUTDOORS, gates=GATES, keys=KEYS, chests=CHESTS)
    emit(DATA / 'eientei/layout.json', (json.dumps(layout, indent=2)+'\n').encode('utf-8'), False)
    print(f'{len(CELLS):,} blocks in {len(parts)} pieces, {len(raw):,} GLC2 bytes, '
          f'{len(CHESTS)} chests, {len(KEYS)} keys, {len(GATES)} gates')


if __name__ == '__main__':
    main()
