package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The saved cuts are maximal runs in chunk coordinates. Block-space faces and the graph are
 * two read-only views of those runs; no chunk data or entity coordinates are moved by planning. */
public final class BambooPlan {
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
            if (length < 1 || length > 6 || a.equals(b)) throw new IllegalArgumentException("Invalid bamboo swap");
        }
    }

    public record Edge(Cell from, Axis axis, int sign) {}
    public record Point(double x, double z) {
        public Point add(double dx, double dz) { return new Point(x + dx, z + dz); }
        public double distance(Point other) { return Math.hypot(x - other.x, z - other.z); }
    }

    /** A merged, one-way translation. The positive side owns the normal coordinate on the plane. */
    public record Face(Axis axis, int sign, int plane, int low, int high, int dx, int dz) {
        public double fraction(double x, double z, double toX, double toZ) {
            double start = axis.normal(x, z), end = axis.normal(toX, toZ);
            if (sign > 0 ? start >= plane || end < plane : start < plane || end >= plane) return Double.POSITIVE_INFINITY;
            double t = (plane - start) / (end - start);
            double along = axis.along(x + (toX - x) * t, z + (toZ - z) * t);
            if (Math.abs(along - Math.rint(along)) < 1e-9) along = Math.rint(along);
            return along >= low && along < high ? t : Double.POSITIVE_INFINITY;
        }

        public Point translate(Point point) { return point.add(dx, dz); }
    }

    public record Crossing(Face face, Point hit) {}
    public record Path(List<Crossing> crossings, Point end) {}

    private final List<Set<Cell>> groups;
    private final List<Swap> swaps;
    private final Map<Edge, Cell> edges;
    private final List<Face> faces;

    BambooPlan(List<Set<Cell>> groups, List<Swap> swaps) {
        this.groups = groups.stream().map(Set::copyOf).toList();
        this.swaps = List.copyOf(swaps);
        var table = new HashMap<Edge, Cell>();
        var merged = new ArrayList<Face>();
        var vertices = new HashSet<Cell>();
        for (Swap swap : swaps) {
            for (Cell from : List.of(swap.a, swap.b)) {
                Cell to = from.equals(swap.a) ? swap.b : swap.a;
                Axis axis = swap.axis;
                for (int offset = 0; offset <= swap.length; offset++) {
                    Cell cross = axis.slide(from, offset);
                    if (!vertices.add(cross)) throw new IllegalArgumentException("Intersecting bamboo cuts at " + cross);
                    if (offset == swap.length) break;
                    Cell dest = axis.slide(to, offset);
                    for (int sign : new int[]{-1, 1}) {
                        Cell origin = sign > 0 ? axis.advance(cross, -1) : cross;
                        Cell target = sign > 0 ? dest : axis.advance(dest, -1);
                        if (origin.equals(target) || table.put(new Edge(origin, axis, sign), target) != null)
                            throw new IllegalArgumentException("Duplicate or self-paired bamboo edge");
                    }
                }
                int plane = (int) axis.normal(from.x(), from.z()) * 16;
                int low = (int) axis.along(from.x(), from.z()) * 16;
                for (int sign : new int[]{-1, 1}) merged.add(new Face(axis, sign, plane, low, low + 16 * swap.length,
                        16 * (to.x() - from.x()), 16 * (to.z() - from.z())));
            }
        }
        edges = Map.copyOf(table);
        faces = List.copyOf(merged);
    }

    public List<Set<Cell>> groups() { return groups; }
    public List<Swap> swaps() { return swaps; }
    public Map<Edge, Cell> edges() { return edges; }
    public List<Face> faces() { return faces; }
    public Cell neighbor(Cell from, Axis axis, int sign) {
        return edges.getOrDefault(new Edge(from, axis, sign), axis.advance(from, sign));
    }

    /** Translate the remaining segment, preserving its full length and tangential offset. */
    public Path trace(Point start, double dx, double dz) {
        var steps = new ArrayList<Crossing>();
        Point end = start.add(dx, dz);
        int budget = 2 + (int) Math.ceil((Math.abs(dx) + Math.abs(dz)) / 16);
        while (true) {
            Face first = null;
            double nearest = Double.POSITIVE_INFINITY;
            for (var face : faces) {
                double t = face.fraction(start.x, start.z, end.x, end.z);
                // The translated hit lies on the other cut. Only an independent move can cross at t=0.
                if (t == 0 && !steps.isEmpty()) continue;
                if (t < nearest) { first = face; nearest = t; }
            }
            if (first == null) return new Path(List.copyOf(steps), end);
            if (steps.size() >= budget) throw new IllegalStateException("Bamboo crossing did not advance");
            Point hit = new Point(first.axis == Axis.X ? first.plane : start.x + nearest * (end.x - start.x),
                    first.axis == Axis.Z ? first.plane : start.z + nearest * (end.z - start.z));
            steps.add(new Crossing(first, hit));
            start = first.translate(hit);
            end = first.translate(end);
        }
    }
}
