package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.gameplay.ProgramCollisionGeometry;
import com.bitsson.gensokyou.danmaku.program.gameplay.ProgramCollisionSweep;
import com.bitsson.gensokyou.danmaku.program.server.DanmakuWorldRuntime.MemberId;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestMarginTest {
    @Test void roundedSphereCornersAndInflatedLaserBoxesUseDifferentDeclaredNorms() {
        var box = new AABB(0, 0, 0, 1, 1, 1); var point = new Vec3(1.2, 1.2, .5);
        assertEquals(Math.sqrt(.08), PlaytestMargin.distance(point, point, box, false), 1e-12);
        assertEquals(.2, PlaytestMargin.distance(point, point, box, true), 1e-12);
        assertTrue(ProgramCollisionGeometry.sphereAabb(point, point, box, .25).isEmpty());
        assertTrue(ProgramCollisionGeometry.rayAabb(point, point, box, .25).isPresent());
        assertEquals(0, PlaytestMargin.distance(new Vec3(-5, .5, .5), new Vec3(5, .5, .5), box, false), 1e-12);
    }

    @Test void measuredSignMatchesProductionNarrowPhaseForFixedRandomAndStationarySegments() {
        var random = new Random(9371); var box = new AABB(-.3, 0, -.3, .3, 1.8, .3);
        for (boolean laser : new boolean[]{false, true}) for (int i = 0; i < 1000; i++) {
            var from = new Vec3(random.nextDouble()*8-4, random.nextDouble()*8-4, random.nextDouble()*8-4);
            var until = i % 5 == 0 ? from : new Vec3(random.nextDouble()*8-4, random.nextDouble()*8-4, random.nextDouble()*8-4);
            double radius = random.nextDouble()*.8;
            double margin = PlaytestMargin.distance(from, until, box, laser)-radius;
            boolean hit = (laser ? ProgramCollisionGeometry.rayAabb(from, until, box, radius)
                    : ProgramCollisionGeometry.sphereAabb(from, until, box, radius)).isPresent();
            if (Math.abs(margin) > 1e-6) assertEquals(margin < 0, hit, laser + ": " + margin);
        }
    }

    @Test void minimumTieBreakIsStableAndKeepsTheExactRecordedSegmentsAndRadius() {
        var box = new AABB(0, 0, 0, 1, 1, 1); var segments = List.of(new ProgramCollisionSweep.Segment(new Vec3(2, 0, 0), new Vec3(2, 1, 0)));
        var a = new PlaytestMargin(); var b = new PlaytestMargin();
        for (long group : new long[]{2, 1}) a.measure(new MemberId(group, 0, 0), "player", box, .4, false, segments);
        for (long group : new long[]{1, 2}) b.measure(new MemberId(group, 0, 0), "player", box, .4, false, segments);
        assertEquals(a.sample(), b.sample()); assertEquals(1, a.sample().minimum().member().group());
        assertEquals(.6, a.sample().minimum().margin(), 1e-12); assertEquals(2, a.sample().evaluatedPairs());
        a.clear(); assertNull(a.sample().minimum()); assertEquals(0, a.sample().evaluatedPairs());
    }

    @Test void warningAndHiddenGatesAreExcludedAndWallClippingIsMeasuredBeforePublication() {
        var d = PlaytestRuntimeTest.diagnostic();
        try (var session = new PlaytestSession(d, PlaytestFixtures.stationary(new com.bitsson.gensokyou.danmaku.program.math.Vec3(0, 1, 0), true, true, 6, 5))) {
            PlaytestRuntimeTest.act(session, "warning", Input.NEUTRAL, 6);
            assertEquals(0, session.lastBoundary().routeMargin().evaluatedPairs());
            PlaytestRuntimeTest.act(session, "active", Input.NEUTRAL, 1);
            assertTrue(session.lastBoundary().routeMargin().minimum().margin() < 0);
            PlaytestRuntimeTest.act(session, "hidden", Input.NEUTRAL, 13);
            assertEquals(0, session.lastBoundary().routeMargin().evaluatedPairs());
        }
        var blocked = new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(), d.motion(), d.evaluation(), d.role(), d.endPolicy(), d.maxTicks(),
                List.of(new Box(-2, 80, 6, 2, 83, 7)));
        try (var session = new PlaytestSession(blocked, PlaytestFixtures.stationary(new com.bitsson.gensokyou.danmaku.program.math.Vec3(0, 1, 0), true, false, 0, 5))) {
            PlaytestRuntimeTest.act(session, "wall", Input.NEUTRAL, 4);
            var margin = session.lastBoundary().routeMargin().minimum();
            assertEquals(6, margin.segments().getFirst().until().z(), 1e-12);
            assertEquals(7.5, margin.margin(), 1e-12); assertEquals(.2, margin.radius(), 1e-12);
        }
    }

    @Test void theDiagnosticMetricStaysOutsidePlayerObservationAndRestoresWithItsBoundary() {
        var fixture = PlaytestFixtures.escape();
        try (var session = new PlaytestSession(PlaytestRuntimeTest.diagnostic(), fixture)) {
            PlaytestRuntimeTest.act(session, "before", Input.NEUTRAL, 10);
            var checkpoint = session.checkpoint();
            try (var restored = PlaytestSession.restore(checkpoint, fixture)) {
                assertEquals(session.lastBoundary().routeMargin(), restored.lastBoundary().routeMargin());
                PlaytestRuntimeTest.act(session, "after", Input.NEUTRAL, 10);
                PlaytestRuntimeTest.act(restored, "after", Input.NEUTRAL, 10);
                assertEquals(session.lastBoundary().routeMargin(), restored.lastBoundary().routeMargin());
            }
            var d = session.scenario(); var restricted = new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(), d.motion(), d.evaluation(), Role.PLAYER_VIEW, d.endPolicy(), d.maxTicks(), d.obstacles());
            try (var player = new PlaytestSession(restricted, fixture)) {
                assertFalse(PlaytestJson.encode(PlaytestObservation.current(player)).contains("routeMargin"));
                assertFalse(PlaytestJson.encode(PlaytestProjection.capture(player)).contains("routeMargin"));
            }
        }
    }
}
