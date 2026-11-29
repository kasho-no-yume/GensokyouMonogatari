package com.bitsson.gensokyou.worldgen.forest.dungeon;

import org.junit.jupiter.api.Test;

import static com.bitsson.gensokyou.worldgen.forest.dungeon.TreeBeamTrial.Phase.*;
import static org.junit.jupiter.api.Assertions.*;

class TreeBeamTrialTest {
    @Test void lifecycleStartsWithWarningAndStopsWhenEmpty() {
        assertEquals(DORMANT, TreeBeamTrial.phase(false, 100, 999));
        assertEquals(DORMANT, TreeBeamTrial.phase(true, 100, 99));
        assertEquals(WARNING, TreeBeamTrial.phase(true, 100, 100));
        assertEquals(WARNING, TreeBeamTrial.phase(true, 100, 159));
        assertEquals(LIVE, TreeBeamTrial.phase(true, 100, 160));
        assertEquals(LIVE, TreeBeamTrial.phase(true, 100, 259));
        assertEquals(REST, TreeBeamTrial.phase(true, 100, 260));
        assertEquals(WARNING, TreeBeamTrial.phase(true, 100, 300));
        assertEquals(WARNING, TreeBeamTrial.phase(true, 999, 999));
    }

    @Test void continuousStandingHeightRouteClearsBothLivePlanes() {
        TreeBeamTrial.Run run = new TreeBeamTrial.Run();
        var a = point(-10, 41, -1.7);
        assertFalse(run.step(a, .3, 1.8, LIVE).hit());
        var b = point(-3, 41, -1.7);
        fly(run, a, b, LIVE, false);
        var c = point(1.5, 44.2, 2.2);
        fly(run, b, c, LIVE, false);
        assertTrue(fly(run, c, point(9.5, 44.2, 2.2), LIVE, false).completed());
    }

    @Test void thinBeamsCatchFastMovementBetweenEndpoints() {
        var run = new TreeBeamTrial.Run();
        run.step(point(-10, 41, 2), .3, 1.8, LIVE);
        run.step(point(-6.5, 41, 2), .3, 1.8, LIVE);
        assertTrue(run.step(point(-3.5, 41, 2), .3, 1.8, LIVE).hit());
    }

    @Test void warningAndRestAreNonDamagingAtTheSamePosition() {
        var run = new TreeBeamTrial.Run();
        var onBeam = point(-5, 41, 2);
        assertFalse(run.step(onBeam, .3, 1.8, WARNING).hit());
        assertFalse(run.step(onBeam, .3, 1.8, REST).hit());
        assertTrue(run.step(onBeam, .3, 1.8, LIVE).hit());
    }

    @Test void enteringFromRewardSideNeverArmsRun() {
        var run = new TreeBeamTrial.Run();
        assertFalse(run.step(point(10, 41, 0), .3, 1.8, WARNING).completed());
        assertFalse(run.step(point(11, 41, 0), .3, 1.8, WARNING).completed());
    }

    @Test void observationAndMiddleRecessesKeepTheTrialActiveAndPreserveProgress() {
        assertTrue(TreeBeamTrial.inRoom(point(-10, 41, 5.5), .3, 1.8));
        assertTrue(TreeBeamTrial.inRoom(point(0, 41, 5.5), .3, 1.8));
        assertFalse(TreeBeamTrial.inRoom(point(4, 41, 5.5), .3, 1.8));
        var run = new TreeBeamTrial.Run();
        var a = point(-10, 41, -1.7);
        run.step(a, .3, 1.8, LIVE);
        var b = point(-3, 41, -1.7);
        fly(run, a, b, LIVE, false);
        var recess = point(0, 41, 5.5);
        fly(run, b, recess, LIVE, false);
        var c = point(1.5, 44.2, 2.2);
        fly(run, recess, c, LIVE, false);
        assertTrue(fly(run, c, point(9.5, 44.2, 2.2), LIVE, false).completed());
    }

    @Test void wallAndRoofBypassesInvalidateTheRun() {
        var run = new TreeBeamTrial.Run();
        run.step(point(-10, 41, -1.7), .3, 1.8, WARNING);
        fly(run, point(-10, 41, -1.7), point(-3, 41, -1.7), WARNING, false);
        run.step(point(0, 48, 0), .3, 1.8, WARNING);
        assertFalse(run.step(point(10, 41, 0), .3, 1.8, WARNING).completed());
        assertFalse(TreeBeamTrial.inRoom(point(4, 41, 4.9), .3, 1.8));
        assertFalse(TreeBeamTrial.inRoom(point(0, 46.3, 0), .3, 1.8));
    }

    @Test void reloadOrTeleportCannotKeepAnUnfinishedRun() {
        var run = new TreeBeamTrial.Run();
        run.step(point(-10, 41, -1.7), .3, 1.8, WARNING);
        assertFalse(run.step(point(10, 41, -1.7), .3, 1.8, WARNING).completed());
        run.reset();
        assertFalse(run.step(point(10, 44.2, 2.2), .3, 1.8, WARNING).completed());
    }

    @Test void hitCanRetryFromWestWithoutResettingOtherPlayers() {
        var failed = new TreeBeamTrial.Run();
        failed.step(point(-10, 41, 2), .3, 1.8, LIVE);
        assertTrue(fly(failed, point(-10, 41, 2), point(-3, 41, 2), LIVE, true).hit());
        var west = point(-10, 41, -1.7);
        failed.step(west, .3, 1.8, LIVE);
        fly(failed, west, point(-3, 41, -1.7), LIVE, false);
        fly(failed, point(-3, 41, -1.7), point(1.5, 44.2, 2.2), LIVE, false);
        assertTrue(fly(failed, point(1.5, 44.2, 2.2), point(9.5, 44.2, 2.2), LIVE, false).completed());
        assertFalse(new TreeBeamTrial.Run().step(point(9.5, 44.2, 2.2), .3, 1.8, LIVE).completed());
    }

    @Test void collisionUsesFullBodyAndExactDiagonalSegment() {
        var beam = new TreeBeamTrial.Box(-.1, 1, -.1, .1, 1.2, .1);
        assertTrue(beam.hits(point(-2, 0, 0), point(2, 0, 0), .3, 1.8));
        assertFalse(beam.hits(point(-2, 0, 2), point(2, 0, 2), .3, 1.8));
        assertFalse(beam.hits(point(-2, 0, .8), point(.8, 0, 2), .3, 1.8));
    }

    private static TreeBeamTrial.Point point(double x, double y, double z) {
        return new TreeBeamTrial.Point(x, y, z);
    }

    private static TreeBeamTrial.Step fly(TreeBeamTrial.Run run, TreeBeamTrial.Point a, TreeBeamTrial.Point b,
                                          TreeBeamTrial.Phase phase, boolean stopOnHit) {
        TreeBeamTrial.Step result = null;
        for (int i = 1; i <= 100; i++) {
            double t = i / 100D;
            result = run.step(point(a.x() + (b.x() - a.x()) * t, a.y() + (b.y() - a.y()) * t,
                    a.z() + (b.z() - a.z()) * t), .3, 1.8, phase);
            if (result.hit() && stopOnHit) return result;
            assertFalse(result.hit(), "Safe route touched beam at step " + i);
        }
        return result;
    }
}
