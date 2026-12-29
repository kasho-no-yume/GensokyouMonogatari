package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Axis;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;
import com.bitsson.gensokyou.worldgen.eientei.Eientei;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

/** Reverse flood from dry land beyond the grove. A step is always on the runner's side of a cut. */
public final class BambooExitRoute {
    private static final Axis[] AXES = Axis.values();
    private static final int GATE_X = Eientei.SOUTH_GATE.getX();
    private static final int GATE_Z = Eientei.SOUTH_GATE.getZ();
    private final Map<Cell, Step> steps = new HashMap<>();

    public record Step(Axis axis, int sign, int remaining) {
        public int dx() { return axis == Axis.X ? sign : 0; }
        public int dz() { return axis == Axis.Z ? sign : 0; }
    }

    public BambooExitRoute(GensokyoLayout layout, BambooPlan plan) {
        // Walk the physical footprint once. FIFO + fixed side order also breaks ties between
        // equally close exits identically on clients with different cameras and chunk caches.
        var pending = new ArrayDeque<Cell>();
        var rim = new ArrayDeque<Cell>();
        var forest = new HashSet<Cell>();
        var start = Cell.at(GATE_X, GensokyoLayout.EIENTEI_MAX_Z + 1);
        pending.add(start);
        forest.add(start);
        while (!pending.isEmpty()) {
            var here = pending.removeFirst();
            for (var axis : AXES) for (int sign = -1; sign <= 1; sign += 2) {
                var next = axis.advance(here, sign);
                if (forest.contains(next)) continue;
                int x = next.x() * 16 + 8, z = next.z() * 16 + 8;
                if (GensokyoLayout.inEientei(x, z, 0)) continue;
                if (layout.bambooZone(next.x(), next.z()) != GensokyoLayout.BambooZone.OUTSIDE) {
                    forest.add(next);
                    pending.addLast(next);
                } else if (!steps.containsKey(here) && layout.coastDistance(x, z) >= 32
                        && layout.regionAt(x, z) != GensokyoLayout.Region.BAMBOO && !layout.isMistyLake(x, z)) {
                    steps.put(here, new Step(axis, sign, 1));
                    rim.addLast(here);
                }
            }
        }
        while (!rim.isEmpty()) {
            var here = rim.removeFirst();
            int distance = steps.get(here).remaining + 1;
            for (var axis : AXES) for (int sign = -1; sign <= 1; sign += 2) {
                var next = plan.neighbor(here, axis, sign);
                if (!forest.contains(next) || steps.containsKey(next)) continue;
                steps.put(next, new Step(axis, -sign, distance));
                rim.addLast(next);
            }
        }
        // The approach is inside the protected structure rectangle, outside the actual wall.
        for (int x = (GATE_X - 10) >> 4; x <= (GATE_X + 10) >> 4; x++) {
            for (int z = GensokyoLayout.EIENTEI_MAX_Z >> 4; z >= GATE_Z >> 4; z--) {
                var next = steps.get(new Cell(x, z + 1));
                if (next != null) steps.put(new Cell(x, z), new Step(Axis.Z, 1, next.remaining + 1));
            }
        }
    }

    public static boolean outsideWalls(int x, int z) {
        return !GensokyoLayout.inEientei(x, z, 0) || z > GATE_Z && Math.abs(x - GATE_X) <= 10;
    }

    public Step step(int x, int z) {
        return outsideWalls(x, z) ? steps.get(Cell.at(x, z)) : null;
    }
}
