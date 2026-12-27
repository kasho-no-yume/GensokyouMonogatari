package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Axis;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;
import net.minecraft.world.level.ChunkPos;

import java.util.*;

/** A horizontal ray keeps its slope and its grid after each translation. Split a quadrant
 * at the far corner of each cell; each child inherits only the angles that entered it.
 * Distance is measured on the original grid, even for a short loop back to the same cell. */
public final class FoldSight {
    public record Pane(int id, int dx, int dz, double low, double high, Set<ChunkPos> columns) {}

    private final BambooPlan plan;
    private final double x, z, range;
    private final List<List<Pane>> layers = new ArrayList<>();

    private FoldSight(BambooPlan plan, double x, double z, double range) {
        this.plan = plan;
        this.x = x;
        this.z = z;
        this.range = range;
    }

    public static List<List<Pane>> layers(BambooPlan plan, double x, double z, double range) {
        return layers(plan, x, z, range, null);
    }

    // Before the first fold each ray belongs to the camera's own sheet. A column that
    // was in a pane a tick ago may now be here, even if it borders no active cut.
    static List<List<Pane>> layers(BambooPlan plan, double x, double z, double range, Set<ChunkPos> source) {
        var sight = new FoldSight(plan, x, z, range);
        int cx = (int) Math.floor(x) >> 4, cz = (int) Math.floor(z) >> 4;
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) {
            sight.visit(cx, cz, sx, sz, 0, 0, 0, Double.POSITIVE_INFINITY, 0, source);
        }
        return sight.layers;
    }

    private void visit(int cx, int cz, int sx, int sz, int ox, int oz, double min, double max, int depth, Set<ChunkPos> columns) {
        if (columns != null) columns.add(new ChunkPos(cx + (ox >> 4), cz + (oz >> 4)));
        double ax = Math.abs((cx + (sx > 0 ? 1 : 0)) * 16 - x);
        double az = Math.abs((cz + (sz > 0 ? 1 : 0)) * 16 - z);
        double split = ax == 0 ? Double.POSITIVE_INFINITY : az / ax;
        if (min < split && Math.hypot(ax, ax * min) <= range) {
            double end = Math.min(split, max);
            double a = z + sz * ax * min, b = ax == 0 ? z : z + sz * ax * end;
            advance(Axis.X, sx, cx, cz, sx, sz, ox, oz, min, end, depth, columns, a, b);
        }
        if (max > split && Math.hypot(az, az / max) <= range) {
            double start = Math.max(split, min);
            double a = x + sx * az / max, b = az == 0 ? x : x + sx * az / start;
            advance(Axis.Z, sz, cx, cz, sx, sz, ox, oz, start, max, depth, columns, a, b);
        }
    }

    private void advance(Axis axis, int sign, int cx, int cz, int sx, int sz, int ox, int oz,
                         double min, double max, int depth, Set<ChunkPos> columns, double a, double b) {
        int nx = cx + (axis == Axis.X ? sx : 0), nz = cz + (axis == Axis.Z ? sz : 0);
        var positive = new Cell(Math.max(cx, nx) + (ox >> 4), Math.max(cz, nz) + (oz >> 4));
        int id = plan.faceIndex(positive, axis, sign);
        if (id >= 0) {
            var f = plan.faces().get(id);
            if (layers.size() <= depth) layers.add(new ArrayList<>());
            double lo = Math.min(a, b), hi = Math.max(a, b);
            if (lo == hi) { // eye exactly on a negative-going cut
                lo = f.low() - axis.along(ox, oz);
                hi = f.high() - axis.along(ox, oz);
            }
            columns = new HashSet<>();
            layers.get(depth++).add(new Pane(id, ox, oz, lo, hi, columns));
            ox += f.dx();
            oz += f.dz();
        }
        visit(nx, nz, sx, sz, ox, oz, min, max, depth, columns);
    }
}
