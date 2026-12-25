package com.bitsson.gensokyou.worldgen.forest;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Two open strips in rooms.station: the low centre span and the sky south of the eaves. */
public enum InverseRainSweep {
    BRIDGE(27.75, 20.25, 24.55, 9.01, 11.99),
    SKY(42.5, 30.5, 30.65, 10.01, 14.99);

    public static final long OFF = -1;
    public static final int WARNING = 60, LIVE = 40, REST = 40, PERIOD = WARNING + LIVE + REST;
    public static final double RADIUS = .14;
    public final double start, end, y, north, south;

    InverseRainSweep(double start, double end, double y, double north, double south) {
        this.start = start;
        this.end = end;
        this.y = y;
        this.north = north;
        this.south = south;
    }

    public static InverseRainSweep lane(long age) { return (age / PERIOD & 1) == 0 ? BRIDGE : SKY; }

    public double x(double tick) {
        return start + (end - start) * Math.clamp((tick - WARNING) / (LIVE - 1), 0, 1);
    }

    /** The emitter moves along the north rail; both rendering and damage end at the first collider. */
    public AABB beam(BlockGetter level, BlockPos origin, double tick) {
        double x = x(tick);
        var offset = Vec3.atLowerCornerOf(origin);
        var from = offset.add(x, y, north);
        var to = offset.add(x, y, south);
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return new AABB(x - RADIUS, y - RADIUS, north, x + RADIUS, y + RADIUS, hit.getLocation().z - offset.z);
    }

    /** Intersect the six moving half-spaces over one tick. A diagonal near miss must not hit via a union box. */
    static boolean touches(AABB body, AABB nextBody, AABB beam, AABB nextBeam) {
        if (beam.getZsize() < 1e-6 && nextBeam.getZsize() < 1e-6) return false;
        double enter = 0, exit = 1;
        double[] before = gaps(body, beam), after = gaps(nextBody, nextBeam);
        for (int i = 0; i < before.length; i++) {
            if (before[i] > 0 && after[i] > 0) return false;
            if (before[i] > 0) enter = Math.max(enter, before[i] / (before[i] - after[i]));
            if (after[i] > 0) exit = Math.min(exit, before[i] / (before[i] - after[i]));
        }
        return enter <= exit;
    }

    private static double[] gaps(AABB a, AABB b) {
        return new double[]{a.minX - b.maxX, b.minX - a.maxX, a.minY - b.maxY, b.minY - a.maxY,
                a.minZ - b.maxZ, b.minZ - a.maxZ};
    }
}
