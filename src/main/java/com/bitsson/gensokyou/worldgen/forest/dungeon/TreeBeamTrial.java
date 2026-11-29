package com.bitsson.gensokyou.worldgen.forest.dungeon;

import java.util.ArrayList;
import java.util.List;

/** Registry-free authority shared by server damage, traversal checks, and the client renderer. */
public final class TreeBeamTrial {
    public static final int WARNING_TICKS = 60;
    public static final int EMITTER_CHARGE_TICKS = 20;
    public static final int LIVE_TICKS = 100;
    public static final int REST_TICKS = 40;
    public static final int CYCLE_TICKS = WARNING_TICKS + LIVE_TICKS + REST_TICKS;
    public static final double FIRST_PLANE = -5;
    public static final double SECOND_PLANE = 4;
    public static final List<Box> BEAMS = beams();

    public enum Phase { DORMANT, WARNING, LIVE, REST }

    public record Point(double x, double y, double z) {
        double distanceSquared(Point other) {
            double dx = x - other.x, dy = y - other.y, dz = z - other.z;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        /** Segment against a Minkowski-expanded beam, including the player's complete hitbox. */
        public boolean hits(Point from, Point to, double halfWidth, double height) {
            double[] a = {from.x, from.y, from.z};
            double[] b = {to.x, to.y, to.z};
            double[] lo = {minX - halfWidth, minY - height, minZ - halfWidth};
            double[] hi = {maxX + halfWidth, maxY, maxZ + halfWidth};
            double enter = 0, exit = 1;
            for (int axis = 0; axis < 3; axis++) {
                double delta = b[axis] - a[axis];
                if (Math.abs(delta) < 1.0E-9) {
                    if (a[axis] < lo[axis] || a[axis] > hi[axis]) return false;
                } else {
                    double t0 = (lo[axis] - a[axis]) / delta;
                    double t1 = (hi[axis] - a[axis]) / delta;
                    enter = Math.max(enter, Math.min(t0, t1));
                    exit = Math.min(exit, Math.max(t0, t1));
                    if (enter > exit) return false;
                }
            }
            return true;
        }
    }

    private TreeBeamTrial() {}

    public static Phase phase(boolean active, long epoch, long now) {
        if (!active || now < epoch) return Phase.DORMANT;
        long t = (now - epoch) % CYCLE_TICKS;
        if (t < WARNING_TICKS) return Phase.WARNING;
        return t < WARNING_TICKS + LIVE_TICKS ? Phase.LIVE : Phase.REST;
    }

    public static boolean inRoom(Point feet, double halfWidth, double height) {
        return containsBody(feet, halfWidth, height, -12, 15, 48, 5)
                // The physical template's western observation and middle retreat recesses.
                || containsBody(feet, halfWidth, height, -11, -8, 46, 6)
                || containsBody(feet, halfWidth, height, -1, 2, 46, 6);
    }

    private static boolean containsBody(Point feet, double halfWidth, double height,
                                        double minX, double maxX, double maxY, double maxZ) {
        return feet.x - halfWidth >= minX && feet.x + halfWidth <= maxX
                && feet.y >= 40 && feet.y + height <= maxY
                && feet.z - halfWidth >= -4 && feet.z + halfWidth <= maxZ;
    }

    private static List<Box> beams() {
        List<Box> result = new ArrayList<>();
        for (int plane = 0; plane < 2; plane++) {
            double x = plane == 0 ? FIRST_PLANE : SECOND_PLANE;
            for (int row = 0; row < 10; row++) {
                double y = 40.20 + row * .85;
                boolean window = plane == 0 ? y < 43.4 : y > 43.7 && y < 47.7;
                if (window) {
                    double left = plane == 0 ? -3.2 : .8;
                    double right = plane == 0 ? -.2 : 3.8;
                    result.add(new Box(x - .08, y - .08, -4, x + .08, y + .08, left));
                    result.add(new Box(x - .08, y - .08, right, x + .08, y + .08, 5));
                } else {
                    result.add(new Box(x - .08, y - .08, -4, x + .08, y + .08, 5));
                }
            }
        }
        return List.copyOf(result);
    }

    public record Step(boolean hit, boolean completed) {}

    /** A run is deliberately transient: leaving the tunnel or reloading requires a new west entry. */
    public static final class Run {
        private Point previous;
        private int stage = -1;
        private double previousWidth, previousHeight;

        public Step step(Point feet, double halfWidth, double height, Phase phase) {
            if (!inRoom(feet, halfWidth, height) || !Double.isFinite(feet.x + feet.y + feet.z)) {
                reset();
                return new Step(false, false);
            }
            Point from = previous == null ? feet : previous;
            boolean discontinuous = previous != null && from.distanceSquared(feet) > 16;
            double sweepWidth = Math.max(halfWidth, previousWidth);
            double sweepHeight = Math.max(height, previousHeight);
            boolean hit = phase == Phase.LIVE && BEAMS.stream().anyMatch(b -> b.hits(from, feet, sweepWidth, sweepHeight));
            if (discontinuous || hit) stage = -1;
            if (feet.x <= -9 && !hit) stage = 0;
            if (!discontinuous && !hit && previous != null) {
                if (stage >= 1 && feet.x < FIRST_PLANE) stage = 0;
                else if (stage >= 2 && feet.x < SECOND_PLANE) stage = 1;
                if (stage == 0 && from.x < FIRST_PLANE && feet.x >= FIRST_PLANE) stage = 1;
                if (stage == 1 && from.x < SECOND_PLANE && feet.x >= SECOND_PLANE) stage = 2;
            }
            previous = feet;
            previousWidth = halfWidth;
            previousHeight = height;
            return new Step(hit, !hit && stage == 2 && feet.x >= 9);
        }

        public void reset() {
            previous = null;
            stage = -1;
            previousWidth = previousHeight = 0;
        }
    }
}
