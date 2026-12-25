package com.bitsson.gensokyou.worldgen.forest;

import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import static com.bitsson.gensokyou.worldgen.forest.InverseRainSweep.*;
import static org.junit.jupiter.api.Assertions.*;

class InverseRainSweepTest {
    private static final AABB BODY = new AABB(23.2, 24, 10.2, 23.8, 25.8, 10.8);
    private static final AABB BAR = new AABB(23.36, 24.41, 9, 23.64, 24.69, 12);

    @Test void wholeBodyAndMovingBarMeetBetweenTicksButNotOnAnOverlappingDiagonal() {
        assertTrue(touches(BODY.move(-5, 0, 0), BODY.move(4, 0, 0), BAR, BAR.move(-.2, 0, 0)));
        assertTrue(touches(BODY, BODY, BAR.move(1, 0, 0), BAR.move(-1, 0, 0)));
        assertTrue(touches(BODY.move(0, -1.3, 0), BODY.move(0, -1.3, 0), BAR, BAR));
        assertFalse(touches(BODY.move(0, 1, 0), BODY.move(0, 1, 0), BAR, BAR));
        assertFalse(touches(BODY.move(-4, 0, 0), BODY.move(1, 0, 5), BAR, BAR));
        assertFalse(touches(BODY, BODY, BAR.move(0, 0, -2), BAR.move(0, 0, -2)));
    }

    @Test void alternatingPassesLeaveTheDeckAndBothBridgeEndsSafe() {
        assertEquals(BRIDGE, lane(PERIOD - 1));
        assertEquals(SKY, lane(PERIOD));
        assertEquals(BRIDGE, lane(2 * PERIOD));
        for (var lane : values()) {
            assertEquals(lane.start, lane.x(WARNING));
            assertEquals(lane.end, lane.x(WARNING + LIVE - 1));
            assertTrue(lane.x(WARNING + 1) < lane.x(WARNING));
        }
        assertTrue(BRIDGE.end > 20 && BRIDGE.start < 28);
        assertTrue(BRIDGE.y - RADIUS > 24 && BRIDGE.y + RADIUS < 25);
        assertTrue(SKY.y - RADIUS > 26 + 1.8);
    }
}
