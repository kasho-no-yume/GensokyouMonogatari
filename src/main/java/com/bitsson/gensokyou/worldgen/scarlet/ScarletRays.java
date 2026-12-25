package com.bitsson.gensokyou.worldgen.scarlet;

import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeBeamTrial.Box;
import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeBeamTrial.Point;

import java.util.ArrayList;
import java.util.List;

/** The red bars drawn by the client are also the swept hit volumes on the server. */
public final class ScarletRays {
    private static final int[] PLANES = {14, 3, -8};
    private static final int[] GAPS = {-6, 6, 0};
    public static final List<Box> BARS = bars();
    private ScarletRays() {}

    private static List<Box> bars() {
        List<Box> bars = new ArrayList<>();
        for (int i = 0; i < PLANES.length; i++) {
            double z = PLANES[i] + .5;
            for (double y = -78.7; y < -72; y += .8) {
                bars.add(new Box(-9, y-.065, z-.08, GAPS[i]-1, y+.065, z+.08));
                bars.add(new Box(GAPS[i]+2, y-.065, z-.08, 10, y+.065, z+.08));
            }
        }
        return List.copyOf(bars);
    }

    enum Result { MOVING, RETRY, CLEAR }

    static final class Run {
        private Point last;
        private int crossed;

        Result step(Point p, double radius, double height) {
            if (last == null && p.z() < 16) return Result.RETRY;
            if (last != null) {
                double dx = last.x()-p.x(), dy = last.y()-p.y(), dz = last.z()-p.z();
                if (dx*dx + dy*dy + dz*dz > 16) return Result.RETRY;
                for (Box bar : BARS) {
                    if (bar.hits(last, p, radius, height)) return Result.RETRY;
                }
                if (crossed < PLANES.length && p.z() < PLANES[crossed]+.5) crossed++;
            }
            last = p;
            return crossed == PLANES.length && p.z() < -10 ? Result.CLEAR : Result.MOVING;
        }
    }
}
