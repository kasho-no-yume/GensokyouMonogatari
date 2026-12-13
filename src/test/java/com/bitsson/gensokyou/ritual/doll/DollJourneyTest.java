package com.bitsson.gensokyou.ritual.doll;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DollJourneyTest {
    @Test void timeCurvePreservesSpeedAcrossTheTransitionAndRoundsPositiveTicksUp() {
        var parameters = DollJourney.INITIAL;
        assertEquals(0, parameters.ticks(0));
        assertEquals(1, parameters.ticks(.01));
        assertEquals(10, parameters.seconds(64));
        assertEquals(70, parameters.seconds(1024));
        assertEquals(240, parameters.seconds(10000));
        double delta = .001;
        assertEquals((parameters.seconds(64) - parameters.seconds(64 - delta)) / delta,
                (parameters.seconds(64 + delta) - parameters.seconds(64)) / delta, .00001);
        assertTrue(parameters.ticks(84_852_814) > parameters.ticks(100_000));
        assertTrue(parameters.seconds(257) - parameters.seconds(256) < parameters.seconds(65) - parameters.seconds(64));
    }

    @Test void onePersistedClockDrivesBothEndsAndAllowsRedirectionFromTheSimulatedPosition() {
        var journey = DollJourney.start(Vec3.ZERO, new Vec3(1024, 0, 0), DollJourney.INITIAL);
        assertEquals(DollJourney.Phase.DEPARTING, journey.phase());
        assertEquals(.32, journey.advance().position().x, 1e-9);
        for (int i = 0; i < 500; i++) journey = journey.advance();
        assertEquals(DollJourney.Phase.SIMULATED, journey.phase());
        var restored = DollJourney.load(journey.save());
        assertEquals(journey, restored);
        var returnTrip = DollJourney.start(restored.position(), Vec3.ZERO, DollJourney.INITIAL);
        assertEquals(restored.position(), returnTrip.position());
        while (restored.remainingTicks() > 10) restored = restored.advance();
        assertEquals(DollJourney.Phase.ARRIVING, restored.phase());
        assertEquals(1020.8, restored.position().x, 1e-9);
        while (restored.remainingTicks() > 0) restored = restored.advance();
        assertEquals(restored.destination(), restored.position());
        assertSame(restored, restored.advance());
    }
}
