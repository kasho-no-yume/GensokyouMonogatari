package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Axis;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Point;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;
import com.bitsson.gensokyou.worldgen.eientei.Eientei;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BambooCompassRouteTest {
    private static final GensokyoLayout.Region GROVE = GensokyoLayout.Region.BAMBOO;
    private static final Point GATE = new Point(Eientei.SOUTH_GATE.getX() + .5, Eientei.SOUTH_GATE.getZ() + .5);

    @Test void jadeNeedleTracksTheGroveRelativeToTheHolder() {
        var compass = BambooCompassRoute.ORDINARY;
        double x = GROVE.anchorX() + .5, z = GROVE.anchorZ() + .5;
        assertEquals(0, compass.rotation(x, z - 100, 0, false));
        assertEquals(90, compass.rotation(x - 100, z, 0, false)); // East is left when facing south.
        assertEquals(-90, compass.rotation(x + 100, z, 0, false));
        assertEquals(0, compass.rotation(x - 100, z, -90, false));
        assertEquals(0, compass.rotation(x, z + 100, -180, false));
    }

    @Test void westwardCutWinsOverAnEastwardPhysicalDestinationOnlyInsideTheGrove() {
        var layout = new GensokyoLayout(424242);
        var near = Cell.at(Eientei.APPROACH.getX(), Eientei.APPROACH.getZ() + 64);
        var far = near.offset(-32, 0);
        var plan = new BambooPlan(1, List.of(), List.of(new BambooPlan.Swap(Axis.X, near, far, 1)));
        var compass = BambooCompassRoute.build(layout, plan);
        var start = new Point(far.x() * 16 + 8, far.z() * 16 + 8);
        assertTrue(compass.rotation(start.x(), start.z(), 0, false) > 0);
        assertEquals(-90, compass.rotation(start.x(), start.z(), 0, true));
        assertEquals(1, follow(layout, plan, compass, start));
    }

    @ParameterizedTest
    @CsvSource({"424242,1", "987654321,2", "424242,3", "987654321,4"})
    void followTheNeedleFromEverySurveyBearingThroughTheSyncedCuts(long seed, int size) {
        var layout = new GensokyoLayout(seed);
        var result = new BambooPlanner(layout).generate(seed, size);
        // The client receives the saved swaps and geography, not the planner's landmark groups.
        var plan = new BambooPlan(size, List.of(), result.plan().swaps(), result.plan().staggered());
        var compass = BambooCompassRoute.build(layout, plan);
        int foldedTrips = 0;
        for (var flight : result.routes().flights()) {
            if (!flight.inbound()) continue;
            double bearing = Math.toRadians(flight.bearing());
            Point outside = flight.origin().add(-32 * Math.cos(bearing), -32 * Math.sin(bearing));
            if (follow(layout, plan, compass, outside) > 0) foldedTrips++;
        }
        assertTrue(foldedTrips > 0, "Expected a route through a real fold");
        // Approaching along the southernmost chunk row must clear the lanterns on both sides.
        for (int side : new int[]{-1, 1}) assertEquals(0, follow(layout, plan, compass, GATE.add(side * 40, 20)));
    }

    @Test void ordinaryWorldSkirtsTheWallsAndApproachesFromTheSouth() {
        var layout = new GensokyoLayout(424242);
        var plan = new BambooPlan(1, List.of(), List.of());
        for (var start : List.of(GATE.add(0, -600), GATE.add(-300, -100), GATE.add(300, -100), GATE.add(0, 100))) {
            assertEquals(0, follow(layout, plan, BambooCompassRoute.ORDINARY, start));
        }
    }

    // Walk using only the on-screen angle. Actual movement, including crossing a cut, uses the game tracer.
    private static int follow(GensokyoLayout layout, BambooPlan plan, BambooCompassRoute compass, Point start) {
        Point at = start;
        int folds = 0;
        for (int i = 0; i < 8192; i++) {
            boolean inside = layout.regionAt((int) Math.floor(at.x()), (int) Math.floor(at.z())) == GROVE;
            double angle = Math.toRadians(compass.rotation(at.x(), at.z(), 0, inside));
            var step = plan.trace(at, Math.sin(angle), Math.cos(angle));
            folds += step.crossings().size();
            at = step.end();
            if (at.distance(GATE) < 1) return folds;
            double lateral = Math.abs(at.x() - GATE.x()), south = at.z() - GATE.z();
            if (lateral < 183 && at.z() >= GROVE.landmarkZ() - 227 && south <= .5) {
                fail("Directed through the compound wall at " + at + " from " + start);
            }
            if (Math.abs(lateral - 7) < .8 && (Math.abs(south - 12) < .8 || Math.abs(south - 20) < .8)) {
                fail("Directed through a gate lantern at " + at + " from " + start);
            }
        }
        return fail("Failed to reach the south gate from " + start + ", ended at " + at);
    }
}
