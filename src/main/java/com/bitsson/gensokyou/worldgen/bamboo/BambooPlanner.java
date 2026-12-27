package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.GensokyoLayout.BambooZone;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Axis;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

/** One scan of the actual sampler footprint. Only the seed stream for choosing cuts is retried. */
final class BambooPlanner {
    private static final int LIMIT = GensokyoLayout.ISLAND_RADIUS / 16;
    private static final int[] SIGNS = {-1, 1};
    private static final Axis[] AXES = Axis.values();
    private final GensokyoLayout layout;
    private final Set<Cell> forest = new HashSet<>();
    private final Set<Cell> flat = new HashSet<>();

    record Result(BambooPlan plan, int cells, int eligibleNodes, int attempt, BambooRoutes.Report routes) {
        int directions() { return plan.edges().size() / plan.nodeSizeChunks(); }
    }

    BambooPlanner(GensokyoLayout layout) {
        this.layout = layout;
        for (int x = -LIMIT; x < LIMIT; x++) for (int z = -LIMIT; z < LIMIT; z++) {
            BambooZone zone = layout.bambooZone(x, z);
            if (zone == BambooZone.OUTSIDE) continue;
            var cell = new Cell(x, z);
            forest.add(cell);
            if (zone == BambooZone.INTERIOR) flat.add(cell);
        }
    }

    int forestSize() { return forest.size(); }

    // A single protected or mixed chunk disqualifies all four sides of its entire node.
    Set<Cell> eligibleNodes(int size, List<Set<Cell>> groups) {
        var natural = new HashSet<>(flat);
        groups.forEach(natural::removeAll);
        if (size > 1) {
            var counts = new HashMap<Cell, Integer>();
            for (Cell cell : natural) counts.merge(cell.nodeOrigin(size), 1, Integer::sum);
            natural.removeIf(cell -> counts.getOrDefault(cell, 0) != size * size);
        }
        return natural;
    }

    Result generate(long seed, int size) {
        BambooPlan.checkNodeSize(size);
        var groups = BambooSites.registered();
        var natural = eligibleNodes(size, groups);
        if (natural.isEmpty()) throw new IllegalStateException("No complete bamboo nodes for size " + size);
        var screens = new BambooScreens(size, natural);
        var rng = new SplittableRandom(seed ^ 0x62616D626F6F0003L);
        for (int attempt = 0; attempt < 32; attempt++) {
            var swaps = screens.pair(rng.split());
            if (swaps.isEmpty()) continue;
            var plan = new BambooPlan(size, groups, swaps, true);
            if (!connected(plan)) continue;
            var routes = BambooRoutes.measure(layout, plan);
            if (routes.accepted()) return new Result(plan, forest.size(), natural.size(), attempt, routes);
        }
        throw new IllegalStateException("No connected, sufficiently folded bamboo layout for seed " + seed + ", node size " + size);
    }

    Result verify(BambooPlan plan, int attempt) {
        var protectedCells = new HashSet<Cell>();
        for (var group : plan.groups()) {
            if (group.isEmpty() || !forest.containsAll(group)) throw new IllegalArgumentException("Invalid bamboo group");
            for (Cell cell : group) if (!protectedCells.add(cell)) throw new IllegalArgumentException("Overlapping groups");
        }
        var natural = eligibleNodes(plan.nodeSizeChunks(), plan.groups());
        for (var entry : plan.edges().entrySet()) {
            var edge = entry.getKey();
            var dest = entry.getValue();
            if (!natural.contains(edge.from().nodeOrigin(plan.nodeSizeChunks()))
                    || !plan.neighbor(dest, edge.axis(), -edge.sign()).equals(edge.from()))
                throw new IllegalArgumentException("Invalid bamboo pairing " + edge);
        }
        if (!connected(plan)) throw new IllegalArgumentException("Disconnected bamboo grove");
        var routes = BambooRoutes.measure(layout, plan);
        if (!routes.accepted()) throw new IllegalArgumentException("Bamboo routes do not match this geography");
        return new Result(plan, forest.size(), natural.size(), attempt, routes);
    }

    private boolean connected(BambooPlan plan) {
        var pending = new HashSet<>(forest);
        var queue = new ArrayDeque<Cell>();
        // Westernmost whole/partial column is on the rim. Inverse edges make one flood sufficient.
        Cell start = forest.stream().min(Cell::compareTo).orElseThrow();
        pending.remove(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            Cell cell = queue.removeFirst();
            for (var axis : AXES) for (int sign : SIGNS) {
                Cell next = plan.neighbor(cell, axis, sign);
                if (pending.remove(next)) queue.addLast(next);
            }
        }
        return pending.isEmpty();
    }
}
