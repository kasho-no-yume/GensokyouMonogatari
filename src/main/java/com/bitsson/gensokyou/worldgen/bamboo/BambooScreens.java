package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Axis;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Swap;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

/** Two-node strips, with transverse cuts offset by one node in alternate strips.
 * Every three successive eligible nodes in a row or column include a fold. */
final class BambooScreens {
    private final int size;
    private final int pitch;
    private final Set<Cell> natural;
    private final List<Cell> origins;

    BambooScreens(int size, Set<Cell> natural) {
        this.size = size;
        this.pitch = 2 * size;
        this.natural = natural;
        this.origins = natural.stream().sorted().toList();
    }

    List<Swap> pair(SplittableRandom random) {
        var offset = new Cell(size * random.nextInt(2), size * random.nextInt(2));
        var x = new HashSet<Cell>();
        var z = new HashSet<Cell>();
        var spareX = new ArrayList<Cell>();
        var spareZ = new ArrayList<Cell>();
        var loops = new ArrayList<Cell>();
        for (Cell c : origins) {
            int u = Math.floorMod(c.x() - offset.x(), pitch);
            int v = Math.floorMod(c.z() - offset.z(), pitch);
            if (eligible(Axis.X, c)) {
                if (u == 0) x.add(c);
                else spareX.add(c);
            }
            if (eligible(Axis.Z, c)) {
                if (v == stagger(c, offset)) z.add(c);
                else spareZ.add(c);
            }
            if (u == 0 && v == 0 && stagger(c, offset) != 0 && complete(c)) loops.add(c);
        }
        if (loops.isEmpty()) return List.of();
        Cell a = loops.get(random.nextInt(loops.size())), b = a.offset(pitch, 0);
        // Keep the shortcut, the enclosed row and its ordinary north exit together.
        spareX.remove(a.offset(size, 0));
        spareX.remove(a.offset(size, size));
        spareZ.remove(a);
        spareZ.remove(a.offset(size, 0));

        // Each physical cut contributes two directions. Clipping at sites and the rim leaves
        // a small deficit; top up with whole edges, keeping an even cut count on each axis.
        int cuts = (origins.size() + 1) & ~1;
        int targetX = Math.max((x.size() + 1) & ~1, Math.min(cuts / 2, cuts - z.size()) & ~1);
        if (!fill(x, spareX, targetX, random) || !fill(z, spareZ, cuts - targetX, random)) return List.of();
        var result = new ArrayList<Swap>();
        result.add(new Swap(Axis.X, a, b, pitch));
        // Split transverse runs at every X screen (including the reserved loop).
        if (!pairRuns(Axis.Z, z, x, offset.x(), result, random)) return List.of();
        x.removeAll(List.of(a, b, a.offset(0, size), b.offset(0, size)));
        if (!pairRuns(Axis.X, x, Set.of(), offset.z(), result, random)) return List.of();
        return result;
    }

    private static boolean fill(Set<Cell> selected, List<Cell> spare, int target, SplittableRandom random) {
        int count = target - selected.size();
        if (count < 0 || count > spare.size()) return false;
        Collections.shuffle(spare, random);
        selected.addAll(spare.subList(0, count));
        return true;
    }

    private boolean pairRuns(Axis axis, Set<Cell> selected, Set<Cell> split, int offset,
                             List<Swap> result, SplittableRandom random) {
        var single = new ArrayList<Cell>();
        var wide = new ArrayList<Cell>();
        for (Cell c : origins) {
            if (!selected.remove(c)) continue;
            Cell next = axis.slide(c, size);
            if (Math.floorMod((int) axis.along(c.x(), c.z()) - offset, pitch) == 0
                    && !split.contains(next) && selected.remove(next)) wide.add(c);
            else single.add(c);
        }
        Collections.shuffle(wide, random);
        if ((wide.size() & 1) != 0) {
            Cell last = wide.removeLast();
            single.add(last);
            single.add(axis.slide(last, size));
        }
        Collections.shuffle(single, random);
        for (var runs : List.of(wide, single)) {
            for (int i = 0; i < runs.size(); i += 2) {
                Cell a = runs.get(i), b = runs.get(i + 1);
                if (axis.advance(a, size).equals(b) || axis.advance(b, size).equals(a)) return false;
                result.add(new Swap(axis, a, b, runs == wide ? pitch : size));
            }
        }
        return true;
    }

    private int stagger(Cell cell, Cell offset) {
        return (Math.floorDiv(cell.x() - offset.x(), pitch) & 1) * size;
    }

    private boolean eligible(Axis axis, Cell node) {
        return natural.contains(node) && natural.contains(axis.advance(node, -size));
    }

    private boolean complete(Cell patch) {
        return eligible(Axis.X, patch) && eligible(Axis.X, patch.offset(0, size))
                && eligible(Axis.X, patch.offset(pitch, 0)) && eligible(Axis.X, patch.offset(pitch, size))
                && eligible(Axis.Z, patch) && eligible(Axis.Z, patch.offset(size, 0));
    }
}
