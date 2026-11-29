"""Build the approved additive, walkable doll workshop; no Java dependencies.

Usage: python design/doll-orchestration/gen_doll_orchestration.py
All geometry is checked before the resource pattern is written.
"""

from __future__ import annotations

import json
from collections import Counter, deque
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/data/gensokyou/rituals/doll_orchestration_circle.json"
HERE = Path(__file__).resolve().parent
PALETTE = {
    "C": "gensokyou:ritual_core",
    "P": "#gensokyou:ritual_pedestals",
    "3": "#gensokyou:ritual_stones_3_plus",
    "4": "#gensokyou:ritual_stones_4_plus",
    "5": "#gensokyou:ritual_stones_5_plus",
    "f": "minecraft:polished_tuff",
    "b": "minecraft:tuff_bricks",
    "s": "minecraft:smooth_stone",
    "d": "minecraft:polished_deepslate",
    "w": "minecraft:calcite",
    "q": "minecraft:smooth_quartz",
    "j": "minecraft:quartz_bricks",
    "o": "minecraft:stripped_dark_oak_log",
    "i": "minecraft:stripped_birch_log",
    "p": "minecraft:dark_oak_planks",
    "r": "minecraft:dark_prismarine_stairs",
    "e": "minecraft:dark_prismarine_slab",
    "k": "minecraft:warped_planks",
    "t": "minecraft:waxed_cut_copper",
    "u": "minecraft:waxed_cut_copper_stairs",
    "h": "minecraft:chain",
    "l": "minecraft:lantern",
    "L": "minecraft:sea_lantern",
    "v": "minecraft:quartz_pillar",
    "R": "minecraft:red_terracotta",
    "B": "minecraft:blue_terracotta",
    **{"STUVWXY"[i]: f"minecraft:{color}_stained_glass" for i, color in enumerate(
        ("red", "orange", "yellow", "green", "light_blue", "blue", "purple")
    )},
}
RAINBOW = list("STUVWXY")
CELLS: dict[tuple[int, int, int], tuple[str, str | None]] = {}
OWNERS: dict[tuple[int, int, int], int] = {}
SNAPSHOTS: dict[int, dict] = {}
TIER = 3
DIRECTIONS = ("north", "east", "south", "west")
NEIGHBORS = ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1))


def place(x, y, z, key, facing=None):
    pos, value = (x, y, z), (key, facing)
    if pos in CELLS:
        if CELLS[pos] != value:
            raise AssertionError(f"Tier {TIER} collision at {pos}: {CELLS[pos]} / {value}")
        return
    CELLS[pos] = value
    OWNERS[pos] = TIER


def extend_floor(x, y, z, key):
    if (x, y, z) not in CELLS:
        place(x, y, z, key)


def wing(u, y, depth, key, facing=None):
    """A north/south-oriented local wing, repeated in all four directions."""
    for turn in range(4):
        x, z = u, depth
        for _ in range(turn):
            x, z = -z, x
        orientation = DIRECTIONS[(DIRECTIONS.index(facing) + turn) % 4] if facing else None
        place(x, y, z, key, orientation)


def wing_floor(u, y, depth, key):
    for turn in range(4):
        x, z = u, depth
        for _ in range(turn):
            x, z = -z, x
        extend_floor(x, y, z, key)


def corners(x, y, z, key):
    for sx in (-1, 1):
        for sz in (-1, 1):
            place(sx * x, y, sz * z, key)


def material(x, z):
    a, b = sorted((abs(x), abs(z)))
    if a == 0:
        return "s"
    if a == b and b <= 4:
        return "t" if b in (1, 3) else "j"
    return "f" if (a + b) % 3 else "s"


def ground_three():
    footprint = {(x, z) for x in range(-4, 5) for z in range(-4, 5)}
    for turn in range(4):
        for u in range(-4, 5):
            for depth in range(5, 13):
                x, z = u, depth
                for _ in range(turn):
                    x, z = -z, x
                footprint.add((x, z))
    for x, z in sorted(footprint):
        place(x, -2, z, "d" if max(abs(x), abs(z)) in (4, 12) else "b")
        place(x, -1, z, material(x, z))
    place(0, 0, 0, "C")
    # Core interfaces and the open courtyard remain absent from the pattern.
    for x, z in ((3, 3), (4, 4)):
        for y in range(3):
            corners(x, y, z, "3" if y == 0 else "o")

    for u in (-2, 2):
        for depth in (7, 9):
            wing(u, 0, depth, "P")
    for u in (-4, 4):
        for depth in range(5, 12):
            for y in range(5):
                if y in (1, 2) and depth in (6, 7, 9, 10):
                    color = (6, 7, 9, 10).index(depth) * 2 + y - 1
                    key = RAINBOW[color % 7]
                elif depth in (5, 8, 11):
                    key = "3" if y == 0 else "o"
                elif y == 0:
                    key = "j"
                elif y == 3:
                    key = "i"
                else:
                    key = "w"
                wing(u, y, depth, key)
            wing(u, 5, depth, "r", "west" if u > 0 else "east")
            wing(u + (1 if u > 0 else -1), 4, depth, "e")

    # Rear facade leaves a three-wide doorway on the axial entrance.
    for u in range(-3, 4):
        for y in range(4):
            if abs(u) <= 1 and y <= 2:
                continue
            wing(u, y, 11, "R" if y == 1 else "w")
    # Independent entrance porticos remain in place after both upgrades.
    for u in (-3, 3):
        for y in range(6):
            wing(u, y, 12, "3" if y == 0 else "v")
    for u in range(-4, 5):
        wing(u, 6, 12, "p")
        wing(u, 7, 12, "e" if abs(u) >= 2 else "k")
    for u in (-2, 2):
        wing(u, 0, 12, "l")  # Default standing lantern, on a solid floor.
        wing(u, 5, 12, "h")
    # Modest courtyard lighting, away from the four axial paths.
    corners(3, 3, 3, "L")


def upper_four():
    # New side stair foundations; the old courtyard floor is never replaced.
    for u in (*range(-6, -4), *range(5, 7)):
        for depth in range(0, 4):
            for y in (-2, -1):
                wing_floor(u, y, depth, "b" if y == -2 else "s")
        for depth in range(1, 4):
            for y in range(0, depth - 1):
                wing(u, y, depth, "b")
            wing(u, depth - 1, depth, "u", "south")

    # Outer ground entrance extension: no solid square around the whole building.
    for u in range(-4, 5):
        for depth in (13, 14):
            for y in (-2, -1):
                wing_floor(u, y, depth, "b" if y == -2 else "s")

    # A supported balcony around an open 7x7 courtyard.
    for x in range(-5, 6):
        for z in range(-5, 6):
            radius, side = max(abs(x), abs(z)), min(abs(x), abs(z))
            if radius >= 4 and not (radius == 5 and side <= 3):
                extend_floor(x, 3, z, "p")
    # Only the inner edge has a waist-high kerb; stairs and wing entrances stay open.
    for u in range(-2, 3):
        wing(u, 4, 4, "t")

    for u in range(-3, 4):
        for depth in range(5, 12):
            if depth in (5, 6) and abs(u) >= 1:
                continue  # Open stairwell above the ground-floor side stairs.
            wing_floor(u, 3, depth, "p")
    for u in (-2, 2):
        for depth in (7, 9):
            wing(u, 4, depth, "P")
    for u in (-3, 3):
        for depth in range(5, 12):
            for y in range(4, 8):
                if depth in (5, 6) and y in (4, 5):
                    continue  # Headroom at the stairwell's upper turn.
                if depth in (5, 8, 11):
                    key = "4" if y == 4 else "v"
                elif y in (5, 6):
                    key = RAINBOW[((6, 7, 9, 10).index(depth) * 2 + y - 5) % 7]
                else:
                    key = "i" if y == 7 else "j"
                wing(u, y, depth, key)
    for u in range(-2, 3):
        for y in range(4, 8):
            if abs(u) <= 1 and y < 6:
                continue
            wing(u, y, 11, "B" if y == 6 else "w")

    # Steep gable roofs: permanent lower eaves are left intact.
    for depth in range(5, 13):
        for u in range(-4, 5):
            if u == 0:
                wing(u, 11, depth, "k")
            else:
                height = 12 - abs(u)
                wing(u, height, depth, "r", "west" if u > 0 else "east")
    # Gable infill connects every sloping course to the wall and ridge.
    for depth in (5, 11):
        for u in range(-2, 3):
            for y in range(8, min(11, 12 - abs(u))):
                wing(u, y, depth, "w" if u else "v")


def towers_five():
    # Two ground-level short corridors approach each corner tower.
    for x in range(5, 12):
        for z in range(10, 13):
            for a, b in ((x, z), (z, x)):
                for y in (-2, -1):
                    for sx in (-1, 1):
                        for sz in (-1, 1):
                            extend_floor(sx * a, y, sz * b, "b" if y == -2 else "f")
    for x in range(11, 18):
        for z in range(11, 18):
            for y in (-2, -1, 4):
                if y == 4 and x in (14, 15) and z in range(12, 16):
                    continue  # Open two-wide internal stairwell.
                corners(x, y, z, "p" if y == 4 else ("b" if y == -2 else material(x, z)))

    # Pedestal pairs leave a central three-wide working aisle.
    for x in (12, 16):
        for z in (13, 15):
            for y in (0, 5):
                corners(x, y, z, "P")

    for x in range(11, 18):
        for z in range(11, 18):
            if x not in (11, 17) and z not in (11, 17):
                continue
            for y in range(10):
                # Doorways toward the two connecting wings, both downstairs and upstairs.
                door = ((x == 11 and 12 <= z <= 14) or (z == 11 and 12 <= x <= 14))
                if door and y in (0, 1, 2, 5, 6):
                    continue
                if y == 4:
                    continue  # Floor/structural beam already placed.
                corner = x in (11, 17) and z in (11, 17)
                if corner:
                    key = "5" if y in (0, 5) else "o"
                elif y in (3, 9):
                    key = "i"
                elif y in (1, 2, 6, 7):
                    key = RAINBOW[((x + z - 23) * 2 + (y % 5) - 1) % 7]
                else:
                    key = "j" if y in (0, 5) else "w"
                corners(x, y, z, key)

    # Upper bridges are at y=4: one step above the existing y=3 balcony.
    for x in range(4, 12):
        for z in (12, 13):
            for a, b in ((x, z), (z, x)):
                corners(a, 4, b, "p")
    # Vertical piers support the new bridges, with gaps for ground-level doors.
    for x, z in ((7, 12), (12, 7), (9, 12), (12, 9)):
        for y in range(4):
            corners(x, y, z, "5" if y == 0 else "v")
        for y in (-2, -1):
            for sx in (-1, 1):
                for sz in (-1, 1):
                    extend_floor(sx * x, y, sz * z, "b")
    # Short transverse links avoid the original y=4..5 side eaves at depth 11.
    for u in range(-2, 3):
        for depth in (12, 13):
            wing_floor(u, 3, depth, "p")
    for u in (-3, 3):
        wing(u, 4, 12, "v")  # Same retained portico pillar.
        wing(u, 4, 13, "p")

    # Interior stairs use the tower's centre aisle, along its outer wall.
    for x in (14, 15):
        for z in range(12, 17):
            step = z - 12
            for y in range(step):
                corners(x, y, z, "b")
            if step < 4:
                for sx in (-1, 1):
                    for sz in (-1, 1):
                        place(sx * x, step, sz * z, "u", "south" if sz > 0 else "north")
            # Last step is part of the upper floor. Cut no holes through old tiers.

    # Hipped roofs have only surface courses, rather than filled pyramids.
    for radius in range(4, -1, -1):
        y = 14 - radius
        for x in range(14 - radius, 15 + radius):
            for z in range(14 - radius, 15 + radius):
                if max(abs(x - 14), abs(z - 14)) != radius:
                    continue
                corners(x, y, z, "k" if radius % 2 else "t")
        # Four radial rafters join successive eave courses face-to-face.
        if radius > 1:
            for dx, dz in ((radius - 1, 0), (1 - radius, 0), (0, radius - 1), (0, 1 - radius)):
                corners(14 + dx, y, 14 + dz, "o")
        elif radius == 1:
            corners(14, y, 14, "o")
    corners(14, 15, 14, "v")
    corners(14, 16, 14, "L")


def connected(cells):
    seen = {(0, 0, 0)}
    queue = deque(seen)
    while queue:
        x, y, z = queue.popleft()
        for dx, dy, dz in NEIGHBORS:
            pos = (x + dx, y + dy, z + dz)
            if pos in cells and pos not in seen:
                seen.add(pos)
                queue.append(pos)
    missing = set(cells) - seen
    assert not missing, f"Disconnected blocks ({len(missing)}): {sorted(missing)[:8]}"


def walkability(cells):
    """Conservative two-block player volume; stairs count as full blocks.

    Grounded nodes only; climbing requires free headroom at both ends.
    Slabs are not used as mandatory walking surfaces in this design.
    """
    candidates = {(x, y + 1, z) for x, y, z in cells}
    stands = {p for p in candidates if p not in cells and (p[0], p[1] + 1, p[2]) not in cells}
    ground = {p for p in stands if p[1] == 0}
    entrances = {p for p in ground if p[0] == 0 and p[2] > 0}
    start = max(entrances, key=lambda p: p[2])
    seen, queue = {start}, deque([start])
    while queue:
        x, y, z = queue.popleft()
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            for dy in (0, 1, -1):
                nxt = (x + dx, y + dy, z + dz)
                if nxt not in stands or nxt in seen:
                    continue
                if dy == 1 and (x, y + 2, z) in cells:
                    continue
                if dy == -1 and (nxt[0], y + 1, nxt[2]) in cells:
                    continue
                seen.add(nxt)
                queue.append(nxt)
    core_sides = {(1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1)}
    assert core_sides <= seen, "Core approach is blocked"
    blocked = []
    for (x, y, z), (key, _) in cells.items():
        if key != "P":
            continue
        sides = {(x + dx, y, z + dz) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))}
        if not sides & seen:
            blocked.append((x, y, z))
        assert (x, y + 1, z) not in cells and (x, y + 2, z) not in cells, f"Covered pedestal {(x,y,z)}"
    assert not blocked, (
        f"Unreachable pedestal approaches: {blocked[:12]}; "
        f"reachable tower nodes: {sorted(p for p in seen if 8 <= p[0] <= 14 and 8 <= p[2] <= 14)}"
    )
    if any(key == "5" for key, _ in cells.values()):
        # The bridges must connect upstairs directly, independently of the tower stairs.
        high_seen, high_queue = {(1, 4, 7)}, deque([(1, 4, 7)])
        while high_queue:
            x, y, z = high_queue.popleft()
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                for dy in (0, 1, -1):
                    nxt = (x + dx, y + dy, z + dz)
                    if nxt[1] < 4 or nxt not in stands or nxt in high_seen:
                        continue
                    if dy == 1 and (x, y + 2, z) in cells:
                        continue
                    if dy == -1 and (nxt[0], y + 1, nxt[2]) in cells:
                        continue
                    high_seen.add(nxt)
                    high_queue.append(nxt)
        for (x, y, z), (key, _) in cells.items():
            if key == "P" and y >= 4:
                sides = {(x + dx, y, z + dz) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))}
                assert sides & high_seen, f"Upper bridge cannot reach {(x,y,z)} without going downstairs"
    return len(seen)


def canonical_entries(cells):
    entries = []
    covered = {}
    for (x, y, z), (key, facing) in sorted(cells.items(), key=lambda item: (item[0][1], item[0][2], item[0][0])):
        if x < 0 or z < 0 or (z == 0 and x > 0):
            continue
        entry = [key, x, y, z] + ([facing] if facing else [])
        entries.append(entry)
        if x == z == 0:
            orbit = [(0, y, 0, facing)]
        elif x == 0:
            orbit = []
            for turn in range(4):
                a, b = 0, z
                for _ in range(turn):
                    a, b = -b, a
                f = DIRECTIONS[(DIRECTIONS.index(facing) + turn) % 4] if facing else None
                orbit.append((a, y, b, f))
        else:
            orbit = []
            for sx in (-1, 1):
                for sz in (-1, 1):
                    f = facing
                    if sx < 0 and f in ("east", "west"):
                        f = "west" if f == "east" else "east"
                    if sz < 0 and f in ("north", "south"):
                        f = "south" if f == "north" else "north"
                    orbit.append((sx * x, y, sz * z, f))
        for a, b, c, f in orbit:
            pos = (a, b, c)
            assert pos not in covered, f"Duplicate orbit {pos}"
            assert cells.get(pos) == (key, f), f"Symmetry mismatch {pos}: {cells.get(pos)} / {(key,f)}"
            covered[pos] = (key, f)
    assert covered == cells, "Canonical expansion lost blocks"
    return entries


def validate_snapshot(tier):
    snapshot = dict(CELLS)
    connected(snapshot)
    walk_nodes = walkability(snapshot)
    expected = {3: 16, 4: 32, 5: 64}[tier]
    assert sum(key == "P" for key, _ in snapshot.values()) == expected
    assert snapshot[(0, 0, 0)] == ("C", None)
    reserved = {(0, 1, 0), (0, 0, 1), (0, 0, -1), (1, 0, 0), (-1, 0, 0)}
    reserved |= {(x, 1, z) for x in (-2, 2) for z in (-2, 2)}
    assert not reserved & snapshot.keys(), "Core extension space occupied"
    width = max(max(abs(x), abs(z)) for x, _, z in snapshot) * 2 + 1
    assert width <= {3: 25, 4: 29, 5: 37}[tier], (tier, width)
    assert len(snapshot) <= {3: 2000, 4: 3000, 5: 4800}[tier], (tier, len(snapshot))
    stone_count = sum(key in ("3", "4", "5") for key, _ in snapshot.values())
    assert stone_count / len(snapshot) <= 0.3
    # Every occupied ground column is founded on an unbroken two-block base.
    ground_columns = {(x, z) for x, y, z in snapshot if y in (-2, -1)}
    for x, z in ground_columns:
        assert (x, -2, z) in snapshot and (x, -1, z) in snapshot
    canonical_entries(snapshot)
    SNAPSHOTS[tier] = snapshot
    return {
        "tier": tier,
        "blocks": len(snapshot),
        "limit": {3: 2000, 4: 3000, 5: 4800}[tier],
        "width": width,
        "bounds": [[min(p[i] for p in snapshot), max(p[i] for p in snapshot)] for i in range(3)],
        "pedestals": expected,
        "pedestal_heights": dict(sorted(Counter(y for (_, y, _), (key, _) in snapshot.items() if key == "P").items())),
        "stone_blocks": stone_count,
        "stone_fraction": round(stone_count / len(snapshot), 4),
        "reachable_standing_positions": walk_nodes,
        "checks": ["additive", "symmetry", "connected_blocks", "continuous_foundations", "core_access", "all_pedestal_access", "pedestal_headroom", "upper_bridge_access" if tier == 5 else "tier_walkways"],
        "height_counts": dict(sorted(Counter(y for _, y, _ in snapshot).items())),
    }


def main():
    global TIER
    assert all(len(key) == 1 for key in PALETTE), "Pattern palette keys must be single characters"
    reports = []
    for tier, builder in ((3, ground_three), (4, upper_four), (5, towers_five)):
        TIER = tier
        builder()
        reports.append(validate_snapshot(tier))
        print(f"Tier {tier}: {reports[-1]['blocks']} blocks, {reports[-1]['width']} wide, {reports[-1]['pedestals']} pedestals; checks passed")
    pattern = {"id": "gensokyou:doll_orchestration_circle", "anchorKey": "C", "tiers": [3, 4, 5], "palette": PALETTE, "levels": []}
    previous = {}
    for tier, snapshot in SNAPSHOTS.items():
        assert all(snapshot.get(p) == v for p, v in previous.items()), "Upgrade altered a previous block"
        delta = {p: v for p, v in snapshot.items() if p not in previous}
        pattern["levels"].append({"level": tier, "adds": canonical_entries(delta)})
        previous = snapshot
    OUT.write_text(json.dumps(pattern, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    (HERE / "audit.json").write_text(json.dumps(reports, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    (HERE / "geometry.js").write_text("window.DOLL_PATTERN = " + json.dumps(pattern, separators=(",", ":")) + ";\n", encoding="utf-8")
    print("Wrote pattern and design audit.")


if __name__ == "__main__":
    main()
