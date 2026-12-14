"""Summarize one VillageLifeProbe CSV without third-party packages."""
import csv
import statistics
import sys
from pathlib import Path


def percentile(values, fraction):
    values = sorted(values)
    return values[min(len(values)-1, round((len(values)-1)*fraction))]


def check_walk(samples, last_exit, enabled):
    duration = sum(int(row['interval_ns']) for row in samples) / 1e9
    if not 59.9 <= duration <= 60.1 or not last_exit:
        raise SystemExit('Expected a 60 s walk followed by an exit sample.')
    if any(row['dimension'] != 'gensokyou:gensokyo' or row['day_time'] != '6000' for row in samples):
        raise SystemExit('Dimension or time changed during the walk.')
    limits = {'residents': 96, 'sites': 256, 'route_cache': 384, 'scan_positions': 4096,
              'animals': 12, 'micro': 48, 'sounds': 4}
    for name, limit in limits.items():
        if max(int(row[name]) for row in samples) > limit:
            raise SystemExit(f'{name} exceeded {limit}')
    for field in ('animals', 'micro', 'sounds', 'scheduled'):
        if any(int(row[field]) for row in samples) != enabled:
            raise SystemExit(f'Unexpected {field} activity with enabled={enabled}')
    fields = ('residents','sites','scan_pending','site_routes','route_cache','animals','micro','sounds','scheduled')
    print('exit:', ' '.join(f'{k}={last_exit[k]}' for k in fields))
    if any(int(last_exit[k]) for k in fields):
        raise SystemExit('Village state remained after leaving the sample area.')
    route = [(row['x'],row['y'],row['z'],row['chunks']) for row in samples]
    return [p for i,p in enumerate(route) if not i or p != route[i-1]]


def main(path):
    with path.open(encoding='utf-8', newline='') as file:
        rows = list(csv.DictReader(file))
    if not rows:
        raise SystemExit('No profile frames found.')
    groups = {}
    exits = {}
    scripted = any(row.get('phase') in ('warmup','walk','exit') for row in rows)
    for row in rows:
        key = tuple(row[k] for k in ('animals_enabled','micro_enabled','audio_enabled'))
        if scripted and row['phase'] == 'exit':
            exits[key] = row
        if scripted and (row['phase'] != 'walk' or int(row['interval_ns']) == 0):
            continue
        groups.setdefault(key,[]).append(row)
    if scripted and set(groups) != {('true',)*3, ('false',)*3}:
        raise SystemExit('Expected one enabled and one disabled walk.')
    routes = []
    for key, samples in sorted(groups.items()):
        ms = [int(row['frame_ns'])/1_000_000 for row in samples]
        last = samples[-1]
        duration = (sum(int(row['interval_ns']) for row in samples)/1e9 if scripted else
                    (int(last['wall_ms'])-int(samples[0]['wall_ms']))/1000)
        print(f'\nsettings animals/micro/audio={"/".join(key)} frames={len(ms)} duration_s={duration:.3f}')
        print(f'frame_ms median={statistics.median(ms):.3f} p95={percentile(ms,.95):.3f}')
        if scripted:
            intervals = [int(row['interval_ns'])/1_000_000 for row in samples]
            print(f'interval_ms median={statistics.median(intervals):.3f} p95={percentile(intervals,.95):.3f}')
        print('volume master={:.2f} ambient={:.2f}'.format(
            float(last['master_volume']),float(last['ambient_volume'])))
        for field in ('residents','drawn_residents','sites','site_routes','route_cache',
                      'animals','micro','sounds','scheduled','drawn_animals','drawn_micro','invalid_landings'):
            peak = max(int(row[field]) for row in samples)
            print(f'{field}: peak={peak} last={last[field]}')
        print('scan: positions_peak={} pending_last={}'.format(
            max(int(row['scan_positions']) for row in samples),last['scan_pending']))
        if scripted:
            routes.append(check_walk(samples, exits.get(key), key[0]=='true'))
    if scripted:
        if routes[0] != routes[1] or len(routes[0]) < 2:
            raise SystemExit('Position or loaded chunk count differs between walks.')
        print(f'\nMatched {len(routes[0])} steps with {routes[0][0][3]} loaded chunks.')


if __name__ == '__main__':
    if len(sys.argv) != 2:
        raise SystemExit('Usage: python tools/analyze_village_life_profile.py <frames.csv>')
    main(Path(sys.argv[1]))
