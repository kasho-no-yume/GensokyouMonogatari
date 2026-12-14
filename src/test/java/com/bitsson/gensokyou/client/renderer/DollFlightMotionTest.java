package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.network.DollFlightPayload.Sample;
import com.bitsson.gensokyou.network.DollFlightPayload.View;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DollFlightMotionTest {
    private final UUID doll = UUID.randomUUID();
    private final DollFlightMotion motion = new DollFlightMotion();

    private void send(int tick, double x, float yaw, boolean hover) {
        motion.accept(900_000L + tick, new Sample(doll, null, new Vec3(x, 70, 0), tick, yaw, hover, View.BODY));
    }

    @Test void lateAndBatchedPacketsStillMoveOnEveryFrameWithoutOverrunningTheLedger() {
        double last = 0;
        for (int frame = 0; frame < 300; frame++) {
            int tick = frame / 3;
            // Every third update arrives in the same frame as its successor.
            if (frame % 3 == 0 && tick % 3 != 1) {
                if (tick % 3 == 2) send(tick - 1, (tick - 1) * .75, 90, false);
                send(tick, tick * .75, 90, false);
            }
            double x = motion.position(frame / 3.0).x;
            if (frame > 12) assertEquals(.25, x - last, .045, "frame " + frame);
            assertTrue(x <= motion.latest().position().x);
            last = x;
        }
        assertEquals(motion.latest().position(), motion.position(110));
        assertEquals(motion.latest().position(), motion.position(120));
    }

    @Test void skippedWorkshopTurnsSpreadOneStepAcrossSeveralTicks() {
        double last = 0;
        for (int frame = 0; frame < 80; frame++) {
            if (frame % 8 == 0) send(frame / 4, frame / 8, 0, false);
            double x = motion.position(frame / 4.0).x;
            if (frame > 16) assertEquals(.125, x - last, .025);
            last = x;
        }
    }

    @Test void longPauseHoldsThenTurnsByTheShortArcAndRejectsOldPositions() {
        send(0, 0, 170, false);
        motion.position(0);
        send(1, 1, 170, false);
        send(2, 2, 170, true);
        assertEquals(2, motion.position(6).x);
        assertTrue(motion.hovering());
        assertEquals(2, motion.position(500).x);
        send(501, 1, -170, false);
        send(499, 100, 0, false);
        assertEquals(2, motion.position(501).x);
        assertEquals(1.5, motion.position(501.5).x, .1);
        assertFalse(motion.hovering());
        assertEquals(190, motion.yaw(), .01);
        assertEquals(1, motion.position(504).x);
    }
}
