package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import org.junit.jupiter.api.Test;
import java.util.List;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestStrategyTest {
    private static Scenario scenario(Vec3 feet, boolean inertia, String evaluation) {
        var d = Scenario.standard("rumia", 1);
        return new Scenario(d.version(), d.owner(), d.card(), new Body(feet, Vec3.ZERO, 180, 0), d.boss(), d.groundTop(),
                MotionProfile.airborne(inertia), Evaluation.named(evaluation), Role.DIAGNOSTIC, d.endPolicy(), d.maxTicks(), List.of());
    }
    private static PlaytestStrategy.Config config(Scenario s, String kind, String fields) {
        return PlaytestStrategy.parse(PlaytestJson.parse("{\"version\":1,\"kind\":\"" + kind + "\"" + fields + "}"), s);
    }
    private static void run(PlaytestSession session, PlaytestStrategy.Config c, int decisions) {
        for (int i = 0; i < decisions; i++) {
            var o = session.observe();
            var advice = session.advise(c, o.tick(), o.controlEpoch(), o.observationId(), "");
            assertEquals(PlaytestStrategy.CANDIDATES, advice.candidates().size());
            assertEquals(o, session.observe(), "advice cannot move the player or authority");
            PlaytestRuntimeTest.act(session, "route-" + o.tick(), advice.input(), advice.holdTicks());
        }
        var h = session.history();
        for (int i = 1; i < h.size(); i++) assertEquals(
                PlaytestMotion.advance(h.get(i - 1).player(), h.get(i).input(), session.scenario().motion()), h.get(i).player());
    }

    @Test void allRoutesUseOnlyBoundedInputsWithStableCandidateTieBreaks() {
        var s = scenario(new Vec3(0, 80, 14), true, "restricted-v1");
        try (var session = new PlaytestSession(s, PlaytestFixtures.escape())) {
            var own = PlaytestStrategy.Own.current(s, session.observe());
            for (String kind : PlaytestStrategy.ROUTES) {
                var c = PlaytestStrategy.Config.defaults(kind, s);
                var a = PlaytestStrategy.decide(c, own);
                assertEquals(a, PlaytestStrategy.decide(c, own));
                assertEquals(PlaytestStrategy.CANDIDATES, a.candidates().size());
                assertTrue(a.candidates().stream().allMatch(v -> Math.abs(v.input().yawRate()) <= 18));
            }
            assertEquals(0, PlaytestStrategy.decide(PlaytestStrategy.Config.defaults("stationary", s), own).selected());
        }
    }

    @Test void fixedPositionsSupportAllSixAxesBothInertiaModesAndNonzeroInitialVelocity() {
        for (boolean inertia : new boolean[]{true, false}) for (Vec3 offset : List.of(Vec3.X, Vec3.Y, Vec3.Z,
                Vec3.X.multiply(-1), Vec3.Y.multiply(-1), Vec3.Z.multiply(-1))) {
            var s = scenario(new Vec3(0, 80, 0).add(offset.multiply(8)), inertia, "restricted-v1");
            try (var session = new PlaytestSession(s, PlaytestFixtures.escape())) {
                run(session, PlaytestStrategy.Config.defaults("stationary", s), 8);
                assertEquals(s.initial().feet(), session.observe().player().feet());
                assertTrue(session.observe().inArena());
            }
        }
        var d = scenario(new Vec3(0, 80, 14), true, "restricted-v1");
        var moving = new Scenario(d.version(), d.owner(), d.card(), new Body(d.initial().feet(), new Vec3(.2, .05, 0), 180, 0),
                d.boss(), d.groundTop(), d.motion(), d.evaluation(), d.role(), d.endPolicy(), d.maxTicks(), d.obstacles());
        try (var session = new PlaytestSession(moving, PlaytestFixtures.escape())) {
            run(session, PlaytestStrategy.Config.defaults("stationary", moving), 20);
            assertTrue(session.observe().player().feet().subtract(moving.initial().feet()).length() < .8);
        }
    }

    @Test void straightHeadingAndSprintAreRealInputsAndLeavingTheArenaIsRecorded() {
        var s = scenario(new Vec3(0, 80, 14), true, "restricted-v1");
        try (var normal = new PlaytestSession(s, PlaytestFixtures.escape()); var sprint = new PlaytestSession(s, PlaytestFixtures.escape())) {
            run(normal, config(s, "straight", ",\"heading\":-90,\"speed\":0.25"), 24);
            run(sprint, config(s, "straight", ",\"heading\":-90,\"speed\":0.7,\"sprint\":true"), 24);
            assertTrue(normal.observe().player().feet().x() > 32);
            assertTrue(sprint.observe().player().feet().x() > normal.observe().player().feet().x());
            assertTrue(normal.observe().outOfArenaTicks() > 0);
            assertFalse(normal.observe().inArena());
            assertTrue(sprint.history().stream().anyMatch(b -> b.player().sprinting()));
        }
    }

    @Test void orbitTracksRequestedRadiusHeightPhaseAndDirectionWithoutTeleporting() {
        for (boolean inertia : new boolean[]{true, false}) for (int direction : new int[]{-1, 1}) {
            var s = scenario(new Vec3(6, 83, 0), inertia, "restricted-v1");
            try (var session = new PlaytestSession(s, PlaytestFixtures.escape())) {
                var c = config(s, "orbit", ",\"radius\":6,\"height\":3,\"phase\":90,\"direction\":" + direction);
                run(session, c, 30);
                var p = session.observe().player().feet();
                assertEquals(6, Math.hypot(p.x(), p.z()), 1.2);
                assertEquals(83, p.y(), .4);
                var target = PlaytestStrategy.target(c, PlaytestStrategy.Own.current(s, session.observe()), session.observe().tick());
                assertTrue(p.subtract(target).length() < 1.5, p + " / " + target);
            }
        }
    }

    @Test void continuousAndOscillatingVerticalAndRadialRoutesAreMeasuredFromExecutedInputs() {
        var s = scenario(new Vec3(0, 80, 14), true, "restricted-v1");
        for (String kind : List.of("vertical", "radial")) try (var session = new PlaytestSession(s, PlaytestFixtures.escape())) {
            run(session, config(s, kind, ",\"amplitude\":3,\"period\":96"), 24);
            assertTrue(session.history().stream().anyMatch(b -> b.player().feet().subtract(s.initial().feet()).length() > 2));
            assertTrue(session.history().stream().allMatch(PlaytestSession.Boundary::inArena));
            assertTrue(session.observe().player().feet().subtract(s.initial().feet()).length() < 1.5);
        }
        try (var session = new PlaytestSession(s, PlaytestFixtures.escape())) {
            run(session, config(s, "vertical", ",\"period\":0,\"speed\":0.15,\"direction\":-1"), 8);
            assertTrue(session.observe().player().feet().y() < 74);
        }
    }

    @Test void bossBackApproachesAlongTheOrbitThenStaysBehindTheDeclaredBossForward() {
        var s = scenario(new Vec3(0, 80, 4), true, "restricted-v1");
        try (var session = new PlaytestSession(s, PlaytestFixtures.escape())) {
            run(session, config(s, "boss_back", ",\"radius\":4,\"speed\":0.25"), 24);
            assertEquals(-4, session.observe().player().feet().z(), .6);
            assertEquals(0, session.observe().player().feet().x(), .6);
            assertTrue(session.history().stream().allMatch(b -> Math.hypot(b.player().feet().x(), b.player().feet().z()) > 2.5));
            assertTrue(session.history().stream().allMatch(PlaytestSession.Boundary::inArena));
        }
    }

    @Test void invalidStrategyFieldsAndProfileHoldAreRejectedWithoutAdvancing() {
        var s = scenario(new Vec3(0, 80, 14), true, "restricted-v1");
        for (String fields : List.of(",\"radius\":-1", ",\"direction\":0", ",\"speed\":2", ",\"feet\":{}"))
            assertThrows(Failure.class, () -> config(s, "orbit", fields));
        try (var session = new PlaytestSession(s, PlaytestFixtures.escape())) {
            var c = config(s, "orbit", ",\"holdTicks\":1");
            var o = session.observe();
            assertThrows(Failure.class, () -> session.advise(c, o.tick(), o.controlEpoch(), o.observationId(), ""));
            assertEquals(o, session.observe());
            assertTrue(session.audit().isEmpty());
        }
    }
}
