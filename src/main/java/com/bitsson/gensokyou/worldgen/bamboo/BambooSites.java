package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Continuous footprints are wider than vegetation clearance. Coordinates here are inclusive. */
public final class BambooSites {
    public static final int CLEARANCE = 80;
    private static final int BUFFER = 16;

    private BambooSites() {}

    public record Cell(int x, int z) implements Comparable<Cell> {
        public static Cell at(int x, int z) { return new Cell(x >> 4, z >> 4); }
        public Cell offset(int dx, int dz) { return new Cell(x + dx, z + dz); }

        @Override public int compareTo(Cell other) {
            return x == other.x ? Integer.compare(z, other.z) : Integer.compare(x, other.x);
        }
    }

    public record Footprint(int minX, int minZ, int maxX, int maxZ) {
        public Footprint {
            if (minX > maxX || minZ > maxZ) throw new IllegalArgumentException("Empty bamboo site");
        }
    }

    static List<Set<Cell>> registered() {
        var anchor = GensokyoLayout.Region.BAMBOO;
        int x = anchor.landmarkX(), z = anchor.landmarkZ();
        return group(List.of(new Footprint(x - CLEARANCE, z - CLEARANCE, x + CLEARANCE, z + CLEARANCE)));
    }

    // Register each building, yard, path and full gate width separately. Keep the union (not its
    // bounding rectangle), including the forest apron. The planner leaves the outer rim ordinary too.
    static List<Set<Cell>> group(List<Footprint> parts) {
        var groups = new ArrayList<Set<Cell>>();
        for (Footprint part : parts) {
            var cells = new TreeSet<Cell>();
            for (int x = (part.minX - BUFFER) >> 4; x <= (part.maxX + BUFFER) >> 4; x++) {
                for (int z = (part.minZ - BUFFER) >> 4; z <= (part.maxZ + BUFFER) >> 4; z++) cells.add(new Cell(x, z));
            }
            for (var it = groups.iterator(); it.hasNext();) {
                var other = it.next();
                if (!Collections.disjoint(cells, other)) {
                    cells.addAll(other);
                    it.remove();
                }
            }
            groups.add(Collections.unmodifiableSortedSet(cells));
        }
        groups.sort(java.util.Comparator.comparing(g -> g.iterator().next()));
        return List.copyOf(groups);
    }
}
