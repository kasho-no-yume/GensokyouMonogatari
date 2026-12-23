package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Point;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Offline acceptance flights. No player state or runtime counters enter the routing decision. */
public final class BambooRoutes {
    private static final GensokyoLayout.Region GROVE = GensokyoLayout.Region.BAMBOO;
    private static final Point ANCHOR = new Point(GROVE.landmarkX(), GROVE.landmarkZ());
    private static final double EPSILON = 1e-7;

    private BambooRoutes() {}

    public record Flight(boolean inbound, double bearing, Point origin, double length, List<Integer> faces,
                         Point end, Point expected, Point firstExit, boolean landmark) {
        boolean diverted() {
            return inbound ? !landmark : firstExit == null || firstExit.distance(expected) > 16;
        }
    }

    public record Report(int missedIn, int missedOut, List<Flight> flights) {
        boolean accepted() { return missedIn >= 17 && missedOut >= 17; }
    }

    static Report measure(GensokyoLayout layout, BambooPlan plan) {
        var landmark = plan.groups().stream().filter(g -> g.contains(Cell.at(GROVE.landmarkX(), GROVE.landmarkZ())))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Missing bamboo anchor"));
        var flights = new ArrayList<Flight>(64);
        int in = 0, out = 0;
        for (int i = 0; i < 32; i++) {
            double angle = i * 11.25;
            double dx = Math.cos(Math.toRadians(angle)), dz = Math.sin(Math.toRadians(angle));
            if (Math.abs(dx) < EPSILON) dx = 0;
            if (Math.abs(dz) < EPSILON) dz = 0;
            var control = new Survey(layout, landmark);
            control.scan(ANCHOR, dx, dz, 2 * GensokyoLayout.ISLAND_RADIUS, true);
            var edge = control.exit;
            if (edge == null) throw new IllegalArgumentException("Unbounded bamboo region");
            var inbound = fly(layout, plan, landmark, edge, ANCHOR, (angle + 180) % 360, true);
            var outbound = fly(layout, plan, landmark, ANCHOR, edge, angle, false);
            flights.add(inbound);
            flights.add(outbound);
            if (inbound.diverted()) in++;
            if (outbound.diverted()) out++;
        }
        return new Report(in, out, List.copyOf(flights));
    }

    private static Flight fly(GensokyoLayout layout, BambooPlan plan, Set<Cell> landmark,
                              Point origin, Point target, double bearing, boolean inbound) {
        double dx = target.x() - origin.x(), dz = target.z() - origin.z(), length = Math.hypot(dx, dz);
        var path = plan.trace(origin, dx, dz);
        var survey = new Survey(layout, landmark);
        var sequence = new ArrayList<Integer>();
        Point from = origin;
        for (var crossing : path.crossings()) {
            survey.scan(from, dx / length, dz / length, from.distance(crossing.hit()), false);
            sequence.add(plan.faces().indexOf(crossing.face()));
            from = crossing.face().translate(crossing.hit());
        }
        survey.scan(from, dx / length, dz / length, from.distance(path.end()), true);
        if (plan.trace(path.end(), -dx, -dz).end().distance(origin) > EPSILON)
            throw new IllegalArgumentException("Irreversible bamboo route at " + origin);
        return new Flight(inbound, bearing, origin, length, List.copyOf(sequence), path.end(), target, survey.exit, survey.hit);
    }

    // Visit every intersected noise-biome quart, even when the ray only clips its corner. At an
    // entry boundary sample into the direction of travel, at a seam resume on the translated side.
    private static final class Survey {
        private final GensokyoLayout layout;
        private final Set<Cell> landmark;
        private Point exit;
        private boolean hit;

        Survey(GensokyoLayout layout, Set<Cell> landmark) { this.layout = layout; this.landmark = landmark; }

        void scan(Point origin, double dx, double dz, double length, boolean includeEnd) {
            for (double t = 0; t < length - EPSILON || includeEnd && t <= length + EPSILON;) {
                int x = (int) Math.floor(origin.x() + dx * (t + EPSILON)) & ~3;
                int z = (int) Math.floor(origin.z() + dz * (t + EPSILON)) & ~3;
                if (exit == null && layout.regionAt(x, z) != GROVE) exit = origin.add(dx * t, dz * t);
                if (!hit && landmark.contains(Cell.at(x, z))) hit = true;
                if (exit != null && hit) return;
                double tx = dx == 0 ? Double.POSITIVE_INFINITY : (x + (dx > 0 ? 4 : 0) - origin.x()) / dx;
                double tz = dz == 0 ? Double.POSITIVE_INFINITY : (z + (dz > 0 ? 4 : 0) - origin.z()) / dz;
                t = Math.min(tx, tz);
            }
        }
    }
}
