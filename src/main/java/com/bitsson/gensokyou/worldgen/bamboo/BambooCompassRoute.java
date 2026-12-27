package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Axis;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Point;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;
import com.bitsson.gensokyou.worldgen.eientei.Eientei;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/** One reverse flood from the south approach. Each bearing lives on the traveller's side of the cut. */
public final class BambooCompassRoute {
    private static final GensokyoLayout.Region BAMBOO = GensokyoLayout.Region.BAMBOO;
    private static final Point GROVE = new Point(BAMBOO.anchorX() + .5, BAMBOO.anchorZ() + .5);
    private static final Point GATE = new Point(Eientei.SOUTH_GATE.getX() + .5, Eientei.SOUTH_GATE.getZ() + .5);
    private static final Point ROAD = new Point(Eientei.APPROACH.getX() + .5, Eientei.APPROACH.getZ() + .5);
    // Two pairs of stone lanterns flank the road, eight blocks apart. Join it in a clear lane.
    private static final Point BETWEEN_LAMPS = ROAD.add(0, -4), BEFORE_LAMPS = ROAD.add(0, 4);
    private static final Cell START = Cell.at(Eientei.APPROACH.getX(), Eientei.APPROACH.getZ());
    public static final BambooCompassRoute ORDINARY = new BambooCompassRoute(Map.of());

    private final Map<Cell, Point> exits;

    private BambooCompassRoute(Map<Cell, Point> exits) {
        this.exits = exits;
    }

    public static BambooCompassRoute build(GensokyoLayout layout, BambooPlan plan) {
        var exits = new HashMap<Cell, Point>();
        var queue = new ArrayDeque<Cell>();
        var axes = Axis.values();
        exits.put(START, ROAD);
        queue.add(START);
        while (!queue.isEmpty()) {
            var here = queue.removeFirst();
            for (Axis axis : axes) for (int sign = -1; sign <= 1; sign += 2) {
                Cell next = plan.neighbor(here, axis, sign);
                if (exits.containsKey(next)) continue;
                // Leave the walled compound out of the graph. Its southernmost row is the approach road.
                if (next.z() < START.z() && GensokyoLayout.inEientei(next.x() * 16, next.z() * 16, 0)) continue;
                var zone = layout.bambooZone(next.x(), next.z());
                if (zone == GensokyoLayout.BambooZone.OUTSIDE || zone == GensokyoLayout.BambooZone.MIXED) continue;

                // The inverse edge has the opposite sign, even if 'here' is kilometres away.
                // Aim through the middle of that edge, clear of both junctions and the exact seam.
                Cell local = axis.advance(next, -sign);
                exits.put(next, new Point(local.x() * 16 + 8, local.z() * 16 + 8));
                queue.addLast(next);
            }
        }
        return new BambooCompassRoute(exits);
    }

    /** Minecraft yaw starts at south; positive item Z rotation turns the upward needle to the left. */
    public float rotation(double x, double z, float yaw, boolean inGrove) {
        var target = target(x, z, inGrove);
        double dx = target.x() - x, dz = target.z() - z;
        if (dx * dx + dz * dz < 1) return 0;
        return yaw + (float) Math.toDegrees(Math.atan2(dx, dz));
    }

    private Point target(double x, double z, boolean inGrove) {
        if (!inGrove) return GROVE;
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!exits.isEmpty() && !GensokyoLayout.inEientei(bx, bz, 0)) {
            // Mixed shore and biome-edge chunks have ordinary edges. Lead inland to join the route.
            return exits.getOrDefault(Cell.at(bx, bz), GROVE);
        }

        // The protected compound and ordinary worlds have no cuts. Skirt the wall to the south road.
        double offset = Math.abs(x - GATE.x());
        if (z >= GATE.z() + 1) {
            if (offset < 5) return GATE;
            return z > ROAD.z() ? BEFORE_LAMPS : BETWEEN_LAMPS;
        }
        boolean beside = offset >= 182;
        if (!beside && z > Eientei.ORIGIN.getZ() - 227) return GATE;
        double lane = x < GATE.x() ? GensokyoLayout.EIENTEI_MIN_X - 8 : GensokyoLayout.EIENTEI_MAX_X + 8;
        return new Point(lane, beside ? ROAD.z() : GensokyoLayout.EIENTEI_MIN_Z - 8);
    }
}
