package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;

/** The saved cuts are maximal runs in chunk coordinates. Block-space faces and the graph are
 * two read-only views of those runs; no chunk data or entity coordinates are moved by planning. */
public final class BambooPlan {
    public static final int MAX_NODE_SIZE_CHUNKS = 4;
    static final int MAX_CUT_CHUNKS = 2 * MAX_NODE_SIZE_CHUNKS;
    private static final Axis[] AXES = Axis.values();
    private static final int[] SIGNS = {-1, 1};

    static void checkNodeSize(int size) {
        if (size < 1 || size > MAX_NODE_SIZE_CHUNKS) throw new IllegalArgumentException("Invalid bamboo node size: " + size);
    }

    public enum Axis {
        X, Z;
        public double normal(double x, double z) { return this == X ? x : z; }
        public double along(double x, double z) { return this == X ? z : x; }
        Cell advance(Cell c, int amount) { return this == X ? c.offset(amount, 0) : c.offset(0, amount); }
        Cell slide(Cell c, int amount) { return this == X ? c.offset(0, amount) : c.offset(amount, 0); }
    }

    /** a and b are the first positive-side chunks (east/south) at the two cuts. */
    public record Swap(Axis axis, Cell a, Cell b, int length) {
        public Swap {
            if (length < 1 || length > MAX_CUT_CHUNKS || a.equals(b)) throw new IllegalArgumentException("Invalid bamboo swap");
        }
    }

    public record Edge(Cell from, Axis axis, int sign) {}
    public record Point(double x, double z) {
        public Point add(double dx, double dz) { return new Point(x + dx, z + dz); }
        public double distance(Point other) { return Math.hypot(x - other.x, z - other.z); }
    }

    /** A merged, one-way translation. The positive side owns the normal coordinate on the plane. */
    public record Face(Axis axis, int sign, int plane, int low, int high, int dx, int dz, boolean crosscut) {
        public double fraction(double x, double z, double toX, double toZ) {
            double start = axis.normal(x, z), end = axis.normal(toX, toZ);
            if (sign > 0 ? start >= plane || end < plane : start < plane || end >= plane) return Double.POSITIVE_INFINITY;
            double t = (plane - start) / (end - start);
            double along = snap(axis.along(x + (toX - x) * t, z + (toZ - z) * t));
            return covers(along, toX != x) ? t : Double.POSITIVE_INFINITY;
        }

        private boolean covers(double along, boolean movingX) {
            // At a T junction an oblique ray belongs to the continuous X screen on both
            // the outward and return trip. Walking along that screen still crosses Z.
            return along >= low && along < high && !(crosscut && along == low && movingX);
        }

        public Point translate(Point point) { return point.add(dx, dz); }

        public boolean near(double x, double z, int radius) {
            double along = axis.along(x, z);
            double end = Math.max(0, Math.max(low - along, along - high));
            double distance = axis.normal(x, z) - plane;
            return distance * distance + end * end <= radius * radius;
        }
    }

    public record Crossing(int index, Face face, Point hit) {}
    public record Path(List<Crossing> crossings, Point end) {}

    private final int nodeSizeChunks;
    private final boolean staggered;
    private final List<Set<Cell>> groups;
    private final List<Swap> swaps;
    private final Map<Edge, Cell> edges;
    private final List<Face> faces;
    // At a boundary's east/south chunk store the negative face index + 1 (zero = ordinary).
    // Each positive face immediately follows its negative counterpart in save order.
    private final Map<Cell, int[]> cuts = new HashMap<>();
    private final Set<Cell> bins = new HashSet<>();
    private static final int BIN = 8;

    BambooPlan(int nodeSizeChunks, List<Set<Cell>> groups, List<Swap> swaps) {
        this(nodeSizeChunks, groups, swaps, false);
    }

    public BambooPlan(int nodeSizeChunks, List<Set<Cell>> groups, List<Swap> swaps, boolean staggered) {
        checkNodeSize(nodeSizeChunks);
        this.staggered = staggered;
        this.nodeSizeChunks = nodeSizeChunks;
        this.groups = groups.stream().map(Set::copyOf).toList();
        this.swaps = List.copyOf(swaps);
        var table = new HashMap<Edge, Cell>();
        var merged = new ArrayList<Face>();
        var vertices = new HashSet<Cell>();
        for (Swap swap : swaps) {
            if (swap.length % nodeSizeChunks != 0 || !swap.a.equals(swap.a.nodeOrigin(nodeSizeChunks))
                    || !swap.b.equals(swap.b.nodeOrigin(nodeSizeChunks)))
                throw new IllegalArgumentException("Bamboo cut splits a node: " + swap);
            for (Cell from : List.of(swap.a, swap.b)) {
                Cell to = from.equals(swap.a) ? swap.b : swap.a;
                Axis axis = swap.axis;
                for (int offset = 0; offset <= swap.length; offset++) {
                    Cell cross = axis.slide(from, offset);
                    // A shared vertex must have exactly one owner for oblique movement.
                    boolean owns = !staggered || offset < swap.length && (axis == Axis.X || offset > 0);
                    if (owns && !vertices.add(cross)) throw new IllegalArgumentException("Intersecting bamboo cuts at " + cross);
                    if (offset == swap.length) break;
                    cuts.computeIfAbsent(cross, k -> new int[2])[axis.ordinal()] = merged.size() + 1;
                    bins.add(cross.nodeOrigin(BIN));
                    Cell dest = axis.slide(to, offset);
                    for (int sign : SIGNS) {
                        Cell origin = sign > 0 ? axis.advance(cross, -1) : cross;
                        Cell target = sign > 0 ? dest : axis.advance(dest, -1);
                        if (origin.nodeOrigin(nodeSizeChunks).equals(target.nodeOrigin(nodeSizeChunks))
                                || table.put(new Edge(origin, axis, sign), target) != null)
                            throw new IllegalArgumentException("Duplicate or self-paired bamboo edge");
                    }
                }
                int plane = (int) axis.normal(from.x(), from.z()) * 16;
                int low = (int) axis.along(from.x(), from.z()) * 16;
                for (int sign : SIGNS) merged.add(new Face(axis, sign, plane, low, low + 16 * swap.length,
                        16 * (to.x() - from.x()), 16 * (to.z() - from.z()), staggered && axis == Axis.Z));
            }
        }
        edges = Collections.unmodifiableMap(table);
        faces = List.copyOf(merged);
    }

    public int nodeSizeChunks() { return nodeSizeChunks; }
    public boolean staggered() { return staggered; }
    public List<Set<Cell>> groups() { return groups; }
    public List<Swap> swaps() { return swaps; }
    public Map<Edge, Cell> edges() { return edges; }
    public List<Face> faces() { return faces; }
    public Cell neighbor(Cell from, Axis axis, int sign) {
        return edges.getOrDefault(new Edge(from, axis, sign), axis.advance(from, sign));
    }

    public int faceIndex(Cell positive, Axis axis, int sign) {
        int[] pair = cuts.get(positive);
        if (pair == null || pair[axis.ordinal()] == 0) return -1;
        return pair[axis.ordinal()] - (sign < 0 ? 1 : 0);
    }

    /** Walk only ordinary neighbors in range. Stop at the first folded boundary, since the
     * physical area beyond it is hidden. A wide face can be reached by multiple nodes. */
    public void forEachExit(double x, double z, int radius, IntConsumer exit) {
        Cell start = chunk(x, z).nodeOrigin(nodeSizeChunks);
        if (!hasCuts(x, z, radius)) return;
        var seen = new HashSet<Cell>();
        var queue = new ArrayDeque<Cell>();
        seen.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            Cell cell = queue.removeFirst();
            for (Axis axis : AXES) for (int sign : SIGNS) {
                Cell next = axis.advance(cell, sign * nodeSizeChunks);
                int index = faceIndex(sign < 0 ? cell : next, axis, sign);
                if (index >= 0) {
                    Face face = faces.get(index);
                    if (face.near(x, z, radius) && (axis.normal(x, z) < face.plane) == (sign > 0)) exit.accept(index);
                    // An exact diagonal through a south corner belongs to the X segment
                    // starting there. The Z screen blocks the ordinary flood into that row.
                    if (axis == Axis.Z && sign > 0) {
                        collectCorner(next, x, z, radius, exit);
                        collectCorner(next.offset(nodeSizeChunks, 0), x, z, radius, exit);
                    }
                } else if (seen.add(next)) {
                    double dx = Math.max(0, Math.max(next.x() * 16 - x, x - (next.x() + nodeSizeChunks) * 16));
                    double dz = Math.max(0, Math.max(next.z() * 16 - z, z - (next.z() + nodeSizeChunks) * 16));
                    if (dx * dx + dz * dz <= radius * radius) queue.addLast(next);
                }
            }
        }
    }

    private void collectCorner(Cell vertex, double x, double z, int radius, IntConsumer exit) {
        int id = faceIndex(vertex, Axis.X, x < vertex.x() * 16 ? 1 : -1);
        if (id >= 0 && faces.get(id).near(x, z, radius)) exit.accept(id);
    }

    private boolean hasCuts(double x, double z, int radius) {
        Cell low = chunk(x - radius - 1, z - radius - 1).nodeOrigin(BIN);
        Cell high = chunk(x + radius, z + radius);
        for (int u = low.x(); u <= high.x(); u += BIN) for (int v = low.z(); v <= high.z(); v += BIN) {
            if (bins.contains(new Cell(u, v))) return true;
        }
        return false;
    }

    private static Cell chunk(double x, double z) {
        return Cell.at((int) Math.floor(x), (int) Math.floor(z));
    }

    private static double snap(double value) {
        return Math.abs(value - Math.rint(value)) < 1e-9 ? Math.rint(value) : value;
    }

    /** Translations are whole chunks. Traverse the original grid once, looking up each
     * boundary on the current sheet. Keeping t on the original ray avoids drift and t=0 retries. */
    public Path trace(Point start, double dx, double dz) {
        var steps = new ArrayList<Crossing>();
        Point end = start.add(dx, dz);
        Cell from = chunk(start.x, start.z), to = chunk(end.x, end.z);
        int cx = from.x(), cz = from.z(), ox = 0, oz = 0;
        int sx = dx > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        while (cx != to.x() || cz != to.z()) {
            int px = (dx > 0 ? cx + 1 : cx) * 16, pz = (dz > 0 ? cz + 1 : cz) * 16;
            double tx = cx == to.x() ? Double.POSITIVE_INFINITY : (px - start.x) / dx;
            double tz = cz == to.z() ? Double.POSITIVE_INFINITY : (pz - start.z) / dz;
            Axis axis = tx <= tz ? Axis.X : Axis.Z;
            double x = (axis == Axis.X ? px : snap(start.x + tz * dx)) + ox;
            double z = (axis == Axis.Z ? pz : snap(start.z + tx * dz)) + oz;
            if (axis == Axis.X) cx += sx;
            else cz += sz;
            int index = faceIndex(chunk(x, z), axis, axis == Axis.X ? sx : sz);
            if (index < 0) continue;
            Face face = faces.get(index);
            if (!face.covers(axis.along(x, z), dx != 0)) continue;
            steps.add(new Crossing(index, face, new Point(x, z)));
            ox += face.dx;
            oz += face.dz;
        }
        return new Path(List.copyOf(steps), end.add(ox, oz));
    }
}
