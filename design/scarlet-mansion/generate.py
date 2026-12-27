"""Export the mansion in 3x3-chunk tiles, plus its GLC2 tints and shared interaction plan."""
import argparse
from collections import defaultdict, deque
import gzip
import json
from pathlib import Path
import sys

import arenas
import exterior
import interior
from drawing import ARENAS, CELLS, CHESTS, CUTS, GATES, KEYS, VECTOR, span

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'tools'))
from export_landmark_sample import RESOURCES, block_id, colors, structure

ORIGIN = 2200, 96, -1100
MIN = -168, -80, -148
SIZE = 336, 256, 288
TILE = 48
DATA = RESOURCES / 'data/gensokyou'
STRUCTURES = DATA / 'structure/scarlet'
ASSETS = RESOURCES / 'assets/gensokyou'
FULL = {'brick', 'wood', 'tile', 'lamp', 'bookshelf', 'gensokyou:scarlet_seal'}


def block(x, y, z):
    return CELLS.get((x, y, z), (None,))[0]


def check_geometry():
    for name, (x1, y1, z1, x2, y2, z2) in ARENAS.items():
        assert x2-x1 >= 96 and z2-z1 >= 96 and y2-y1 >= 44
        roof = {}
        for x in span(x1, x2):
            for z in span(z1, z2):
                assert block(x, y1-1, z) in FULL, (name, 'floor', x, z)
                if name == 'remilia':
                    # Each column's continuous first roof span must meet both previous columns.
                    # A vertical ray alone misses horizontal gaps on the steep part of a dome.
                    bottom = next((y for y in span(y2+1, y2+33) if block(x, y, z) in FULL), None)
                    assert bottom is not None, (name, 'dome', x, z)
                    top = bottom
                    while block(x, top+1, z) in FULL:
                        top += 1
                    for neighbor in ((x-1, z), (x, z-1)):
                        if neighbor in roof:
                            low, high = roof[neighbor]
                            assert low <= top and bottom <= high, ('dome gap', x, z, neighbor)
                    roof[x, z] = bottom, top
                else:
                    assert block(x, y2+1, z) in FULL, (name, 'ceiling', x, z)
        for y in span(y1, y2):
            for x in span(x1, x2):
                for z in (z1-1, z2+1):
                    assert block(x, y, z) in FULL, (name, 'wall', x, y, z)
            for z in span(z1, z2):
                for x in (x1-1, x2+1):
                    assert block(x, y, z) in FULL, (name, 'wall', x, y, z)
        assert not any(x1 <= x <= x2 and z1 <= z <= z2 and y1 <= y <= y2 for x, y, z in CELLS), name
    for g in GATES:
        for side, step in [('front', 1), ('back', -1)]:
            x, y, z = g[side]
            for h, width in enumerate((1, 1, 2, 1, 0, 0), 1):
                for dx in span(-width, width):
                    assert block(x+dx, y+h, z) == 'gensokyou:scarlet_seal', (g, dx, h)
            for dz in (1, 2, 3):
                p = z+step*dz
                assert block(x, y, p) in FULL and not block(x, y+1, p) and not block(x, y+2, p), (g, p)
    for k in KEYS:
        assert block(k['x'], k['y'], k['z']) == 'gensokyou:scarlet_'+k['puzzle'], k
    for c in CHESTS:
        x, y, z = c['x'], c['y'], c['z']
        assert not block(x, y, z) and not block(x, y+1, z) and block(x, y-1, z) in FULL, c
        assert any(not block(x+i, y, z+j) and not block(x+i, y+1, z+j)
                   and block(x+i, y-1, z+j) in FULL for i, j in VECTOR.values()), c


def check_routes():
    """Two-block-high walker, with only the authored cog-to-cog jumps and seal transfers."""
    occupied = {(x, y, z) for (x, y, z), (b, _, _) in CELLS.items() if b != 'curtain'}
    occupied.update((c['x'], c['y'], c['z']) for c in CHESTS)
    edges = defaultdict(list)
    for g in GATES:
        x, y, z = g['front']
        a = x, y+1, z+3
        x, y, z = g['back']
        b = x, y+1, z-3
        edges[a].append(b)
        edges[b].append(a)
    for i in range(5):
        z, y = -6 - i*12, 23+i
        for dz in range(3):
            assert all((0, y+h, z-dz) not in occupied for h in (1, 2, 3))
        edges[0, y, z].append((0, y+1, z-2))

    def stand(p):
        x, y, z = p
        return (x, y-1, z) in occupied and p not in occupied and (x, y+1, z) not in occupied

    visited, queue = set(), deque([(0, 1, 136)])
    while queue:
        pos = queue.popleft()
        if pos in visited:
            continue
        assert stand(pos), pos
        visited.add(pos)
        queue.extend(edges.get(pos, ()))
        x, y, z = pos
        for dx, dz in VECTOR.values():
            for h in (0, 1, -1):
                to = x+dx, y+h, z+dz
                if to in visited:
                    break
                clearance = (x, y+2, z) if h > 0 else (x+dx, y+1, z+dz)
                if stand(to) and (not h or clearance not in occupied):
                    queue.append(to)
                    break
    assert edges.keys() <= visited, edges.keys() - visited
    for point in CHESTS + KEYS:
        x, y, z = point['x'], point['y'] - int('puzzle' in point), point['z']
        assert any((x+i, y, z+j) in visited for i, j in VECTOR.values()), ('isolated', point)
    print(f'Walking network: {len(visited):,} reachable positions')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    exterior.grounds()
    interior.build()
    arenas.build()
    exterior.facade()
    check_geometry()
    if args.check:
        check_routes()
    for suffix in {v[0] for v in CELLS.values()}:
        name = block_id(suffix).removeprefix('gensokyou:')
        assert (ASSETS / f'blockstates/{name}.json').is_file(), name

    def emit(path, raw, binary=True):
        if args.check:
            actual = gzip.decompress(path.read_bytes()) if binary else path.read_bytes().replace(b'\r\n', b'\n')
            if raw != actual:
                raise SystemExit(f'Stale asset: {path}')
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(gzip.compress(raw, compresslevel=6, mtime=0) if binary else raw)

    parts = defaultdict(dict)
    for (x, y, z), state in CELLS.items():
        dx, dy, dz = x-MIN[0], y-MIN[1], z-MIN[2]
        assert 0 <= dx < SIZE[0] and 0 <= dy < SIZE[1] and 0 <= dz < SIZE[2], (x, y, z)
        parts[dx//TILE, dz//TILE][dx%TILE, dy, dz%TILE] = state
    assert len(parts) == 42
    for (i, j), cells in sorted(parts.items()):
        emit(STRUCTURES / f'm_{i}_{j}.nbt', structure(cells, 3955, (TILE, SIZE[1], TILE)))
    raw = colors(dict(sorted(CELLS.items())), ORIGIN)
    assert len(raw) < 4096*8192  # LandmarkColors section budget
    emit(ASSETS / 'landmark/scarlet_mansion.bin', raw)
    layout = dict(origin=ORIGIN, minimum=MIN, size=SIZE, tile=TILE, excavations=CUTS,
                  arenas=ARENAS, gates=GATES, keys=KEYS, chests=CHESTS)
    emit(DATA / 'scarlet_mansion/layout.json', (json.dumps(layout, indent=2)+'\n').encode('utf-8'), False)
    print(f'{len(CELLS):,} blocks in {len(parts)} pieces, {len(raw):,} GLC2 bytes, '
          f'{len(CHESTS)} chests, {len(KEYS)} keys, {len(GATES)} gates, {len(ARENAS)} sealed halls')


if __name__ == '__main__':
    main()
