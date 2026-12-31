package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import org.junit.jupiter.api.Test;
import java.util.List;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestReactiveTest {
    private static PlaytestPerception.Primitive ball(double z) {
        return new PlaytestPerception.Primitive("observed-one", "body", new Vec3(0, 80.9, z), .2, Vec3.ZERO, 0);
    }
    private static PlaytestPerception.Visible visible(double now, double before) {
        return new PlaytestPerception.Visible(1, PlaytestPerception.VISIBILITY,
                new PlaytestPerception.Sample(8, "current", List.of(ball(now))),
                new PlaytestPerception.Sample(0, "previous", List.of(ball(before))));
    }
    private static PlaytestStrategy.Own own(Scenario s) {
        return new PlaytestStrategy.Own(8, s.initial(), Input.NEUTRAL, s.initial(), s.boss(), s.motion(),
                s.evaluation(), s.groundTop(), s.obstacles());
    }
    private static Frame confirm(PlaytestSession session, String id) {
        var o = session.observe();
        var frame = new Frame(id, o.observationId(), o.tick(), o.controlEpoch(), o.projectionRevision(), 1, 1, 70, "a".repeat(64));
        session.confirm(frame); return frame;
    }

    @Test void sampledVelocityChangesTheDecisionAndStableHistoryRepeatsExactly() {
        var s = Scenario.standard("rumia", 1);
        var config = PlaytestStrategy.Config.defaults("visible_reactive", s);
        var approaching = PlaytestStrategy.decide(config, own(s), visible(10, 6));
        var receding = PlaytestStrategy.decide(config, own(s), visible(10, 14));
        assertNotEquals(0, approaching.selected());
        assertEquals(0, receding.selected());
        assertEquals(approaching, PlaytestStrategy.decide(config, own(s), visible(10, 6)));
        assertTrue(approaching.candidates().get(approaching.selected()).score() < approaching.candidates().getFirst().score());
        assertEquals("SAMPLED_VISUAL_PROXY_LINEAR_HISTORY_V1", approaching.scope());
    }

    @Test void localStrategyUsesAdaptiveInputWithinTheDeclaredRegionWhenSuchACandidateExists() {
        for (boolean inertia : new boolean[]{true, false}) {
            var d = Scenario.standard("rumia", 1);
            var s = new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(), MotionProfile.airborne(inertia),
                    d.evaluation(), d.role(), d.endPolicy(), d.maxTicks(), d.obstacles());
            var config = PlaytestStrategy.Config.defaults("local_2m", s);
            var decision = PlaytestStrategy.decide(config, own(s), visible(8, 4));
            assertNotEquals(0, decision.selected());
            var selected = decision.candidates().get(decision.selected());
            assertTrue(selected.maxLocalDistance() <= 2, selected.toString());
            assertTrue(Math.abs(decision.input().forward()) <= 1 && Math.abs(decision.input().right()) <= 1 && Math.abs(decision.input().up()) <= 1);
        }
    }

    @Test void localAdaptiveAdviceExecutesEveryDelayedBoundaryUsingOnlyBoundedInputs() {
        for (boolean inertia : new boolean[]{true, false}) {
            var d = Scenario.standard("rumia", 1);
            var s = new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(), MotionProfile.airborne(inertia),
                    d.evaluation(), Role.VISIBLE_ASSIST, d.endPolicy(), d.maxTicks(), d.obstacles());
            try (var session = new PlaytestSession(s, PlaytestFixtures.escape())) {
                confirm(session, "previous"); var o = session.observe();
                session.step(new Step("wait", o.observationId(), 0, 1, Input.NEUTRAL, 4, Controller.AI, "previous"));
                confirm(session, "current"); o = session.observe();
                var advice = session.advise(PlaytestStrategy.Config.defaults("local_2m", s), 8, 1, o.observationId(), "current", visible(8, 4));
                assertNotEquals(0, advice.selected());
                var after = session.step(new Step("adapt", o.observationId(), 8, 1, advice.input(), advice.holdTicks(), Controller.AI, "current"));
                assertEquals(13, after.inputEffectiveTick()); assertEquals(8, after.advancedTicks());
                var history = session.history();
                for (int i = 1; i < history.size(); i++) {
                    assertEquals(PlaytestMotion.advance(history.get(i - 1).player(), history.get(i).input(), s.motion()), history.get(i).player());
                    assertTrue(history.get(i).localArea().distance() <= 2); assertTrue(history.get(i).inArena());
                }
                assertNull(session.lastBoundary().localArea().firstExitTick());
                assertTrue(PlaytestJson.encode(session.audit()).contains("candidates"));
            }
        }
    }

    @Test void localFeasibilityTakesPriorityOverAvoidingAnUnavoidableVisibleContact() {
        var s = Scenario.standard("rumia", 1);
        var threat = new PlaytestPerception.Primitive("enclosure", "body", s.initial().feet().add(Vec3.Y.multiply(.9)), 2, Vec3.ZERO, 0);
        var visible = new PlaytestPerception.Visible(1, PlaytestPerception.VISIBILITY,
                new PlaytestPerception.Sample(8, "current", List.of(threat)), null);
        var decision = PlaytestStrategy.decide(PlaytestStrategy.Config.defaults("local_2m", s), own(s), visible);
        assertTrue(decision.candidates().stream().anyMatch(c -> !c.withinLocal()));
        assertTrue(decision.candidates().get(decision.selected()).withinLocal());
        assertTrue(decision.candidates().get(decision.selected()).visualMargin() < 0, "a contact is not permission to escape the local test");
        var moving = new Body(s.initial().feet(), new Vec3(2, 0, 0), 180, 0);
        var own = new PlaytestStrategy.Own(8, moving, Input.NEUTRAL, s.initial(), s.boss(), s.motion(), s.evaluation(), s.groundTop(), s.obstacles());
        var unavoidable = PlaytestStrategy.decide(PlaytestStrategy.Config.defaults("local_2m", s), own, visible);
        assertTrue(unavoidable.candidates().stream().noneMatch(PlaytestStrategy.Candidate::withinLocal));
        assertEquals("PREDICTED_LOCAL_EXIT", unavoidable.candidates().get(unavoidable.selected()).reason());
    }

    @Test void unseenMembersNeverEnterTheTypedControllerAndBeamEndpointsUseOnlyRecordedHistory() {
        var s = Scenario.standard("rumia", 1);
        var empty = new PlaytestPerception.Visible(1, PlaytestPerception.VISIBILITY,
                new PlaytestPerception.Sample(8, "empty", List.of()), null);
        var d = PlaytestStrategy.decide(PlaytestStrategy.Config.defaults("visible_reactive", s), own(s), empty);
        assertEquals(0, d.selected());
        assertTrue(d.candidates().stream().allMatch(c -> c.visualMargin() == null));
        var before = new PlaytestPerception.Primitive("beam", "beam", new Vec3(0, 80, 0), .2, Vec3.Z, 10);
        var now = new PlaytestPerception.Primitive("beam", "beam", new Vec3(1, 80, 0), .2, Vec3.X, 12);
        var history = new PlaytestPerception.Visible(1, PlaytestPerception.VISIBILITY,
                new PlaytestPerception.Sample(8, "current", List.of(now)), new PlaytestPerception.Sample(0, "previous", List.of(before)));
        var estimate = PlaytestPerception.estimates(history).getFirst();
        assertEquals(new Vec3(.125, 0, 0), estimate.velocity());
        assertEquals(new Vec3(13. / 8, 0, -10. / 8), estimate.endVelocity());
        assertTrue(estimate.historyMatched());
    }

    @Test void localExitIsRecordedAtTheFirstActualBoundaryAndSurvivesCheckpointAndReentry() {
        var s = Scenario.standard("rumia", 1); var fixture = PlaytestFixtures.escape();
        try (var session = new PlaytestSession(s, fixture)) {
            PlaytestRuntimeTest.act(session, "out", new Input(0, 1, 0, false, 0, 0), 20);
            Long exit = session.lastBoundary().localArea().firstExitTick();
            assertNotNull(exit); assertTrue(session.observe().inArena());
            var first = session.history().stream().filter(b -> b.localArea().firstExitTick() != null).findFirst().orElseThrow();
            assertEquals(exit.longValue(), first.tick()); assertTrue(first.localArea().distance() > 2);
            assertTrue(session.history().stream().filter(b -> b.tick() < exit).allMatch(b -> b.localArea().distance() <= 2));
            try (var restored = PlaytestSession.restore(session.checkpoint(), fixture)) {
                assertEquals(session.lastBoundary().localArea(), restored.lastBoundary().localArea());
                PlaytestRuntimeTest.act(restored, "return", new Input(0, -1, 0, false, 0, 0), 20);
                assertEquals(exit, restored.lastBoundary().localArea().firstExitTick());
                assertTrue(restored.observe().inArena());
            }
        }
    }

    @Test void adaptiveAdviceRequiresTheVisibleRoleAndCapturedSameSessionHistory() {
        var d = Scenario.standard("rumia", 1);
        var s = new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(), d.motion(), d.evaluation(),
                Role.VISIBLE_ASSIST, d.endPolicy(), d.maxTicks(), d.obstacles());
        var config = PlaytestStrategy.Config.defaults("visible_reactive", s);
        try (var session = new PlaytestSession(s, PlaytestFixtures.escape())) {
            confirm(session, "previous"); var o = session.observe();
            session.step(new Step("wait", o.observationId(), 0, o.controlEpoch(), Input.NEUTRAL, 4, Controller.AI, "previous"));
            confirm(session, "current"); var current = session.observe();
            var perception = visible(10, 6);
            assertDoesNotThrow(() -> session.advise(config, 8, current.controlEpoch(), current.observationId(), "current", perception));
            var foreign = new PlaytestPerception.Visible(1, PlaytestPerception.VISIBILITY, perception.current(),
                    new PlaytestPerception.Sample(0, "other-session", List.of(ball(6))));
            int count = session.audit().size();
            assertEquals("STALE_FRAME", assertThrows(Failure.class, () -> session.advise(config, 8, current.controlEpoch(),
                    current.observationId(), "current", foreign)).code());
            assertEquals(current, session.observe()); assertEquals(count, session.audit().size());
        }
        try (var session = new PlaytestSession(d, PlaytestFixtures.escape())) {
            var o = session.observe();
            assertEquals("ROLE_REQUIRED", assertThrows(Failure.class, () -> session.advise(config, o.tick(), o.controlEpoch(), o.observationId(), "", visible(10, 6))).code());
        }
    }

    @Test void futureFieldsUnknownSourcesAndOversizedSamplesAreRejected() {
        var p = PlaytestJson.tree(visible(10, 6)).getAsJsonObject();
        var primitive = p.getAsJsonObject("current").getAsJsonArray("primitives").get(0).getAsJsonObject();
        primitive.addProperty("futureTick", 20);
        assertEquals("UNKNOWN_FIELD", assertThrows(Failure.class, () -> PlaytestPerception.parse(p)).code());
        assertEquals("CONTROLLER_OBSERVATION_BUDGET", assertThrows(Failure.class, () -> new PlaytestPerception.Sample(0, "large",
                java.util.Collections.nCopies(129, ball(10)))).code());
        assertEquals("INVALID_PERCEPTION", assertThrows(Failure.class, () -> new PlaytestPerception.Sample(0, "duplicates", List.of(ball(10), ball(11)))).code());
        assertThrows(Failure.class, () -> new PlaytestPerception.Visible(1, PlaytestPerception.VISIBILITY,
                new PlaytestPerception.Sample(0, "current", List.of()), new PlaytestPerception.Sample(8, "future", List.of())));
    }

    @Test void browserVectorPayloadAcceptsCurrentBeamWarningsAndRejectsNonfiniteCoordinates() {
        String prefix = "{\"version\":1,\"visibility\":\"GPU_NEAREST_FRAGMENT_PROXY_V1\",\"current\":{\"tick\":8,\"frameId\":\"current\",\"primitives\":[";
        var visible = PlaytestPerception.parse(PlaytestJson.parse(prefix + "{\"token\":\"\",\"kind\":\"beam-warning\",\"position\":[0,80,8],\"direction\":[0,0,1],\"beamLength\":4,\"visualHalf\":0.1}]}}"));
        assertEquals(new Vec3(0, 80, 12), visible.current().primitives().getFirst().end());
        assertEquals("INVALID_INPUT", assertThrows(Failure.class, () -> PlaytestPerception.parse(PlaytestJson.parse(prefix
                + "{\"token\":\"x\",\"kind\":\"body\",\"position\":[1e999,80,8]}]}}"))).code());
    }
}
