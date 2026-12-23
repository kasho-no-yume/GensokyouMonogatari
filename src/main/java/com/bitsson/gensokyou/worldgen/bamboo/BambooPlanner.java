package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.GensokyoLayout.BambooZone;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Axis;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Swap;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;

import java.util.ArrayDeque;
import java.util.ArrayList;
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
    private final List<Cell> ordered = new ArrayList<>();

    record Result(BambooPlan plan, int cells, int attempt, BambooRoutes.Report routes) {}

    BambooPlanner(GensokyoLayout layout) {
        this.layout = layout;
        for (int x = -LIMIT; x < LIMIT; x++) for (int z = -LIMIT; z < LIMIT; z++) {
            BambooZone zone = layout.bambooZone(x, z);
            if (zone == BambooZone.OUTSIDE) continue;
            var cell = new Cell(x, z);
            forest.add(cell);
            if (zone == BambooZone.INTERIOR) {
                flat.add(cell);
                ordered.add(cell);
            }
        }
    }

    Result generate(long seed) {
        var groups = BambooSites.registered();
        var rng = new SplittableRandom(seed ^ 0x62616D626F6F0001L);
        for (int attempt = 0; attempt < 32; attempt++) {
            var plan = select(groups, rng.split());
            if (plan == null || !connected(plan)) continue;
            var routes = BambooRoutes.measure(layout, plan);
            if (routes.accepted()) return new Result(plan, forest.size(), attempt, routes);
        }
        throw new IllegalStateException("No connected, sufficiently folded bamboo layout for seed " + seed);
    }

    private BambooPlan select(List<Set<Cell>> groups, SplittableRandom rng) {
        var excluded = new HashSet<Cell>();
        groups.forEach(excluded::addAll);
        var swaps = new ArrayList<Swap>();
        // The first pair joins a row to itself. Protect the entire open-sided loop from later cuts.
        int target = Math.max(2, ordered.size() / 135);
        for (int trial = 0; trial < target * 60 && swaps.size() < target; trial++) {
            boolean loop = swaps.isEmpty();
            Axis axis = loop || rng.nextBoolean() ? Axis.X : Axis.Z;
            Cell a = ordered.get(rng.nextInt(ordered.size()));
            int length = loop ? 3 : rng.nextInt(1, 7);
            Cell b = loop ? a.offset(rng.nextInt(7, 13), 0) : ordered.get(rng.nextInt(ordered.size()));
            if (!available(a, axis, length, excluded) || !available(b, axis, length, excluded)) continue;
            if (loop) {
                boolean clear = true;
                for (int x = a.x(); x <= b.x(); x++) {
                    if (!available(new Cell(x, a.z() - 1), axis, length + 2, excluded)) clear = false;
                }
                if (!clear) continue;
                for (int x = a.x(); x <= b.x(); x++) reserve(new Cell(x, a.z()), axis, length, excluded);
            } else {
                if (Math.max(Math.abs(a.x() - b.x()), Math.abs(a.z() - b.z())) < 12) continue;
                reserve(a, axis, length, excluded);
                reserve(b, axis, length, excluded);
            }
            swaps.add(new Swap(axis, a, b, length));
        }
        return swaps.isEmpty() ? null : new BambooPlan(groups, swaps);
    }

    private boolean available(Cell start, Axis axis, int length, Set<Cell> excluded) {
        for (int i = 0; i < length; i++) {
            Cell right = axis.slide(start, i), left = axis.advance(right, -1);
            if (!flat.contains(left) || !flat.contains(right) || excluded.contains(left) || excluded.contains(right)) return false;
        }
        return true;
    }

    private static void reserve(Cell start, Axis axis, int length, Set<Cell> excluded) {
        for (int i = -3; i < length + 3; i++) for (int j = -4; j <= 3; j++) {
            excluded.add(axis.advance(axis.slide(start, i), j));
        }
    }

    Result verify(BambooPlan plan, int attempt) {
        var protectedCells = new HashSet<Cell>();
        for (var group : plan.groups()) {
            if (group.isEmpty() || !forest.containsAll(group)) throw new IllegalArgumentException("Invalid bamboo group");
            for (Cell cell : group) if (!protectedCells.add(cell)) throw new IllegalArgumentException("Overlapping groups");
        }
        for (var entry : plan.edges().entrySet()) {
            var edge = entry.getKey();
            var dest = entry.getValue();
            if (!flat.contains(edge.from()) || protectedCells.contains(edge.from())
                    || !plan.neighbor(dest, edge.axis(), -edge.sign()).equals(edge.from()))
                throw new IllegalArgumentException("Invalid bamboo pairing " + edge);
        }
        if (!connected(plan)) throw new IllegalArgumentException("Disconnected bamboo grove");
        var routes = BambooRoutes.measure(layout, plan);
        if (!routes.accepted()) throw new IllegalArgumentException("Bamboo routes do not match this geography");
        return new Result(plan, forest.size(), attempt, routes);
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
