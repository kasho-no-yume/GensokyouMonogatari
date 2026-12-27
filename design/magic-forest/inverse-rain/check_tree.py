# /// script
# requires-python = ">=3.10"
# dependencies = ["nbtlib>=2", "pillow>=10.1", "numpy"]
# ///
"""Inspect the saved deliverable without importing or regenerating the drawing."""

import json
import sys
from collections import Counter, deque
from math import dist, floor
from pathlib import Path

import nbtlib

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[2] / "tools"))
from landmark_scene import read_colors

AIR, WATER = "minecraft:air", "minecraft:water"
SIDES = ((1, 0), (-1, 0), (0, 1), (0, -1))


def read_json(name):
    return json.loads((HERE / name).read_text(encoding="utf-8"))


def read_template(path, offset, target, expected_size=None):
    root = nbtlib.load(path)
    assert int(root["DataVersion"]) == 3955 and not root["entities"], path
    size = tuple(map(int, root["size"]))
    if expected_size:
        assert size == expected_size, (path, size)
    else:
        assert all(0 < v <= 32 for v in size), (path, size)
    palette = [
        (str(p["Name"]), tuple(sorted((k, str(v)) for k, v in p.get("Properties", {}).items())))
        for p in root["palette"]
    ]
    for cell in root["blocks"]:
        xyz = tuple(map(int, cell["pos"]))
        assert all(0 <= v < n for v, n in zip(xyz, size)), (path, xyz, size)
        p = tuple(v + o for v, o in zip(xyz, offset))
        assert p not in target, ("overlap", path, p)
        target[p] = palette[int(cell["state"])]


def assemble():
    manifest = read_json("layout.json")
    lo, hi = manifest["bounds"][:3], manifest["bounds"][3:]
    assert lo == [-56, -12, -44] and hi == [56, 103, 44] and manifest["id"] == "tree"
    size = tuple(b - a + 1 for a, b in zip(lo, hi))
    pieces = manifest["pieces"]
    assert 0 < len(pieces) <= 128
    whole, merged = {}, {}
    read_template(HERE / "inverse_rain.nbt", lo, whole, size)
    used = set()
    for part in pieces:
        key = part["template"]
        assert key.startswith("gensokyou:forest/inverse_rain/")
        path = HERE / (key.split(":")[1] + ".nbt")
        assert path not in used
        used.add(path)
        read_template(path, tuple(part[a] for a in "xyz"), merged)
    assert used == set((HERE / "forest/inverse_rain").glob("*.nbt")), "orphaned/missing pieces"
    assert whole == merged, "preview and pieces differ (including states and explicit air)"
    colors = read_colors(HERE / "inverse_rain.local.bin", size, lo)
    assert set(colors) == {p for p, (name, _) in whole.items()
                           if name.startswith(("gensokyou:landmark_", "gensokyou:inverse_rain_"))
                           and name != "gensokyou:inverse_rain_track"}
    assert all(whole[p][0] == name for p, (name, rgb) in colors.items()), "tint ID mismatch"
    for p, (name, props) in whole.items():
        assert not name.startswith("gensokyou:forest_") or name == "gensokyou:forest_humus", (
            "legacy controller",
            p,
        )
        if name.endswith("_leaves"):
            assert dict(props).get("persistent") == "true", ("decaying leaves", p)
    print(
        f"PASS {len(pieces)} pieces == whole ({len(whole):,} cells); {len(colors):,} tints, {len({v[1] for v in colors.values()})} RGB"
    )
    return {p: name for p, (name, _) in whole.items() if name != AIR}, colors


def support(name):
    return (
        name is not None
        and name != WATER
        and not name.endswith(("_fence", "_curtain", "_shoji", "_lantern", "_slab", ":chain", "_bud"))
    )


def hydraulics(cells, anchors, colors):
    for (x, y, z), name in cells.items():
        if name == WATER:
            for q in [(x + dx, y, z + dz) for dx, dz in SIDES] + [(x, y - 1, z)]:
                wall = cells.get(q)
                assert wall == WATER or (support(wall) and not wall.endswith(("_stairs", "_leaves"))), (
                    "leak",
                    q,
                    wall,
                )
    for g in anchors["gauges"]:
        x0, y0, z0, x1, y1, z1 = g["basin"]
        # The meter's five posts displace only the upper row; the lower bed stays flooded.
        posts = g["target"][0] - 1
        assert all(
            cells.get((x, y, z)) == WATER
            for x in range(x0, x1 + 1)
            for y in range(y0, y1 + 1)
            for z in range(z0, z1 + 1)
            if x != posts or y < y1
        ), g
        for key, part in (("target", "mark"), ("float", "float")):
            x, y, z = g[key]
            for h in range(-8, -5):
                assert cells[x, h, z] == "gensokyou:inverse_rain_" + (part if y == h else "track")
    print("PASS sealed beds and banks, 3 gauge/float pairs")


def connected(cells, start):
    left = {p for p, m in cells.items() if m != WATER}
    todo = deque([start])
    left.remove(start)
    while todo:
        x, y, z = todo.popleft()
        for p in ((x + 1, y, z), (x - 1, y, z), (x, y + 1, z), (x, y - 1, z), (x, y, z + 1), (x, y, z - 1)):
            if p in left:
                left.remove(p)
                todo.append(p)
    assert not left, ("detached", len(left), min(left))
    print("PASS one six-connected structure (water excluded)")


def walk(cells, start, allowed):
    def clear(x, y, z):
        return (x, y, z) not in cells and (x, y + 1, z) not in cells

    def stand(x, y, z):
        return clear(x, y, z) and support(cells.get((x, y - 1, z)))

    assert stand(*start), start
    queue, steps = deque([start]), {start: 0}
    while queue:
        x, y, z = queue.popleft()
        for dx, dz in SIDES:
            for dy in (0, -1, 1):
                q = x + dx, y + dy, z + dz
                if q in steps or not allowed(*q) or not stand(*q):
                    continue
                if dy > 0 and (x, y + 2, z) in cells or dy < 0 and (q[0], y + 1, q[2]) in cells:
                    continue
                steps[q] = steps[x, y, z] + 1
                queue.append(q)
    return steps


def routes(cells, a):
    feet = {k: tuple(v) for k, v in a["feet"].items()}
    steps = walk(cells, feet["entrance"], lambda x, y, z: True)
    missing = {k: p for k, p in feet.items() if p not in steps}
    assert not missing, ("unreachable", missing, "max y", max(y for x, y, z in steps))
    for door, side in [("root_down", 1), ("root_up", -1)]:
        inside = walk(
            cells, feet[door], lambda x, y, z, side=side: x <= -10 and y <= 1 and (x <= -22 or z * side >= 5)
        )
        assert feet["gate_1"] in inside, ("blocked stair", door)
    branch = walk(cells, feet["bridge"], lambda x, y, z: x >= 14 and z >= 6 and 22 <= y <= 27)
    assert feet["telescope"] in branch, "bridge blocked"
    back = walk(cells, feet["archive"], lambda x, y, z: z <= 7 and 24 <= y <= 31)
    assert feet["trial_entry"] in back, "station return blocked"
    print(
        "PASS",
        len(feet),
        "grounded anchors; both grotto stairs and both station approaches",
        {k: steps[feet[k]] for k in ("heart", "gate_1", "telescope", "flower")},
    )
    controls = {"gate_0": "wheel", "gate_1": "wheel", "gate_2": "wheel", "bridge_calibration": "bridge",
                "telescope": "lens", "archive": "archive", "flower": "flower"}
    for key, point in a["interact"].items():
        assert cells[tuple(point)] == "gensokyou:inverse_rain_" + controls[key], key
        x, y, z = feet[key]
        eye = x + 0.5, y + 1.62, z + 0.5
        center = [u + 0.5 for u in point]
        assert dist(eye, center) < 4.5 and tuple(point) in cells, ("reach", key)
        for t in range(41):
            p = tuple(floor(u + (v - u) * t / 40) for u, v in zip(eye, center))
            assert p not in cells or p == tuple(point), ("interaction obscured", key, p)
    x0, y0, z0, x1, y1, z1 = a["volumes"]["flight"]
    assert not any(x0 <= x <= x1 and y0 <= y <= y1 and z0 <= z <= z1 for x, y, z in cells), (
        "flight shaft obstructed"
    )
    for name in ("gate_low", "gate_high"):
        x0, y0, z0, x1, y1, z1 = a["volumes"][name]
        assert any(x0 <= x <= x1 and y0 <= y <= y1 and z0 <= z <= z1 for x, y, z in steps), name
    # Flight should reach the court from the open well; the solid flower sits off axis.
    x, y, z = feet["return"]
    assert cells[x, y-1, z] == "gensokyou:inverse_rain_return"
    for key in ("trial_entry", "rest_1", "rest_2", "guard_near", "guard_far"):
        u, h, v = feet[key]
        assert cells[u, h-1, v] == "gensokyou:inverse_rain_" + ("sentry" if key.startswith("guard") else "rest")
    assert all((u, v, z) not in cells for u in range(x + 1) for v in range(y, y + 2)), "blocked crown landing"
    print("PASS", len(a["interact"]), "interaction sightlines; open shaft and two trial sections")


if __name__ == "__main__":
    cells, colors = assemble()
    a = read_json("anchors.json")
    print("Blocks:", len(cells), "IDs:", len(Counter(cells.values())))
    connected(cells, (-12, 0, 41))
    hydraulics(cells, a, colors)
    routes(cells, a)
