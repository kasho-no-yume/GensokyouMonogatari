package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestRuntimeTest {
    static Scenario diagnostic() {
        var base = Scenario.standard("rumia", 1);
        return new Scenario(base.version(), base.owner(), base.card(), base.initial(), base.boss(), base.groundTop(),
                base.motion(), Evaluation.named("diagnostic-v1"), Role.DIAGNOSTIC, base.endPolicy(), base.maxTicks(), List.of());
    }

    static PlaytestSession.Result act(PlaytestSession session, String id, Input input, int ticks) {
        var o = session.observe();
        return session.step(new Step(id, o.observationId(), o.tick(), o.controlEpoch(), input, ticks));
    }

    @Test void formalCardUsesRealDefinitionAndObservingDoesNotAdvance() {
        try (var session = new PlaytestSession(Scenario.standard("rumia", 1))) {
            assertEquals(Scenario.standard("rumia", 1).formalCard().program().definition().hash(), session.programHash());
            var before = session.observe();
            for (int i = 0; i < 10; i++) assertEquals(before, session.observe());
            var result = act(session, "formal", Input.NEUTRAL, 4);
            assertEquals(8, result.observation().tick());
            assertFalse(session.history().isEmpty());
            assertEquals(session.scenario().motion().calibration(), result.observation().calibration());
        }
    }

    @Test void reactionWindowKeepsPreviousInputAndAdvancesEveryBoundary() {
        try (var session = new PlaytestSession(Scenario.standard("rumia", 1), PlaytestFixtures.escape())) {
            var result = act(session, "reaction", new Input(0, 1, 0, false, 0, 0), 4);
            assertEquals(5, result.inputEffectiveTick());
            assertEquals(8, result.advancedTicks());
            assertEquals(9, session.history().size());
            for (int t = 1; t <= 4; t++) assertEquals(session.scenario().initial().feet(), session.history().get(t).player().feet());
            assertTrue(session.history().get(5).player().feet().x() > 0);
        }
    }

    @Test void movedPlayerChangesLaterAimButNeverRetargetsLockedBullets() {
        try (var left = new PlaytestSession(diagnostic(), PlaytestFixtures.aimed());
             var right = new PlaytestSession(diagnostic(), PlaytestFixtures.aimed())) {
            act(left, "l1", new Input(0, -1, 0, false, 0, 0), 8);
            act(right, "r1", new Input(0, 1, 0, false, 0, 0), 8);
            var locked = right.projection().members().getFirst().direction();
            act(left, "l2", new Input(0, -1, 0, false, 0, 0), 12);
            act(right, "r2", new Input(0, -1, 0, false, 0, 0), 12);
            var leftNew = left.projection().members().stream().filter(m -> m.id().group() == 2).findFirst().orElseThrow();
            var rightNew = right.projection().members().stream().filter(m -> m.id().group() == 2).findFirst().orElseThrow();
            assertTrue(leftNew.direction().x() < 0);
            assertTrue(rightNew.direction().x() > 0);
            assertEquals(locked, right.projection().members().stream().filter(m -> m.id().group() == 1).findFirst().orElseThrow().direction());
            assertTrue(right.history().stream().flatMap(b -> b.events().stream()).anyMatch(e -> e.kind().equals("TARGET_SAMPLE")));
        }
    }

    @Test void retriesAreIdempotentAndBadRequestsDoNotPartiallyAdvance() {
        try (var session = new PlaytestSession(diagnostic(), PlaytestFixtures.aimed())) {
            var o = session.observe();
            var request = new Step("request", o.observationId(), o.tick(), o.controlEpoch(), Input.NEUTRAL, 4);
            var first = session.step(request);
            assertEquals(first, session.step(request));
            assertEquals(4, session.observe().tick());
            assertEquals("REQUEST_CONFLICT", assertThrows(Failure.class, () -> session.step(new Step("request",
                    o.observationId(), 0, 1, Input.NEUTRAL, 8))).code());
            assertEquals("STALE_OBSERVATION", assertThrows(Failure.class, () -> session.step(new Step("stale",
                    o.observationId(), 0, 1, Input.NEUTRAL, 4))).code());
            assertEquals(4, session.observe().tick());
        }
    }

    @Test void pauseAndResumeInvalidateOldControlWithoutAdvancing() {
        try (var session = new PlaytestSession(diagnostic(), PlaytestFixtures.escape())) {
            var old = session.observe();
            var paused = session.control(0, 1, Controller.PAUSED);
            assertEquals(Status.PAUSED, paused.status());
            var resumed = session.control(0, paused.controlEpoch(), Controller.AI);
            assertTrue(resumed.controlEpoch() > old.controlEpoch());
            assertEquals("STALE_CONTROL", assertThrows(Failure.class, () -> session.step(new Step("old",
                    old.observationId(), 0, 1, Input.NEUTRAL, 4))).code());
            assertEquals(0, session.observe().tick());
        }
    }

    @Test void deterministicInputsHaveIdenticalFactsBodyAndProjection() {
        try (var a = new PlaytestSession(diagnostic(), PlaytestFixtures.aimed());
             var b = new PlaytestSession(diagnostic(), PlaytestFixtures.aimed())) {
            for (int i = 0; i < 12; i++) {
                var input = new Input(0, i < 6 ? 1 : -1, .1, false, .2, 0);
                var first = act(a, "a" + i, input, 8);
                var second = act(b, "b" + i, input, 8);
                assertEquals(first.observation().player(), second.observation().player());
                assertEquals(first.observation().tick(), second.observation().tick());
                assertEquals(first.events(), second.events());
                assertEquals(first.contacts(), second.contacts());
                assertEquals(first.inputEffectiveTick(), second.inputEffectiveTick());
                assertEquals(a.projection(), b.projection());
            }
            assertEquals(a.history(), b.history());
        }
    }

    @Test void observationsAreBoundToOneSessionEvenAtTheSameTick() {
        try (var a = new PlaytestSession(diagnostic(), PlaytestFixtures.escape());
             var b = new PlaytestSession(diagnostic(), PlaytestFixtures.escape())) {
            var other = a.observe();
            assertEquals("STALE_OBSERVATION", assertThrows(Failure.class, () -> b.step(new Step("cross-session",
                    other.observationId(), 0, 1, Input.NEUTRAL, 4))).code());
            assertEquals(0, b.observe().tick());
        }
    }

    @Test void cycleBoundaryRetainsOldMembers() {
        try (var session = new PlaytestSession(diagnostic(), PlaytestFixtures.aimed())) {
            for (int i = 0; i < 4; i++) act(session, "move" + i, new Input(0, 1, 0, false, 0, 0), 20);
            var snapshot = session.runtimeSnapshot();
            assertTrue(snapshot.runtime().groups().stream().flatMap(g -> g.members().stream()).anyMatch(m -> m.plan().birthTick() < 61));
            assertTrue(snapshot.runtime().groups().stream().flatMap(g -> g.members().stream()).anyMatch(m -> m.plan().birthTick() >= 61));
        }
    }

    @Test void leavingArenaIsMeasuredRatherThanClamped() {
        try (var session = new PlaytestSession(diagnostic(), PlaytestFixtures.escape())) {
            for (int i = 0; i < 8; i++) act(session, "out" + i, new Input(0, 1, 0, true, 0, 0), 10);
            assertTrue(session.observe().player().feet().x() > 32);
            assertFalse(session.observe().inArena());
            assertTrue(session.observe().outOfArenaTicks() > 0);
        }
    }

    @Test void tickBudgetEndsAtACompletedBoundaryAndRejectsFurtherWork() {
        var d = diagnostic();
        var limited = new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(),
                d.motion(), d.evaluation(), d.role(), d.endPolicy(), 6, List.of());
        try (var session = new PlaytestSession(limited, PlaytestFixtures.escape())) {
            var result = act(session, "limit", Input.NEUTRAL, 10);
            assertEquals(6, result.observation().tick());
            assertEquals(Status.INCOMPLETE, result.observation().status());
            assertEquals("SESSION_NOT_ACTIVE", assertThrows(Failure.class, () -> act(session, "after", Input.NEUTRAL, 1)).code());
        }
    }

    @Test void requestBudgetStopsWithoutAdvancingAnExtraBoundary() {
        try (var session = new PlaytestSession(diagnostic(), PlaytestFixtures.escape())) {
            for (int i = 0; i < MAX_REQUESTS; i++) act(session, "request-" + i, Input.NEUTRAL, 1);
            assertEquals("RUN_BUDGET", assertThrows(Failure.class, () -> act(session, "over", Input.NEUTRAL, 1)).code());
            assertEquals(MAX_REQUESTS, session.observe().tick());
            assertEquals(Status.INCOMPLETE, session.observe().status());
        }
    }

    @Test void visualRoleRequiresACurrentCapturedFrameBeforeStepping() {
        var d = diagnostic();
        var visual = new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(), d.motion(),
                d.evaluation(), Role.PLAYER_VIEW, d.endPolicy(), d.maxTicks(), List.of());
        try (var session = new PlaytestSession(visual, PlaytestFixtures.escape())) {
            assertEquals("FRAME_REQUIRED", assertThrows(Failure.class, () -> act(session, "no-frame", Input.NEUTRAL, 4)).code());
            assertEquals(0, session.observe().tick());
        }
    }

    @Test void unsupportedGroundMovementIsMarkedInvalidNotSimulatedAsAir() {
        var d = diagnostic();
        var low = new Scenario(d.version(), d.owner(), d.card(), new Body(new Vec3(0, 64.01, 14), Vec3.ZERO, 0, 0),
                d.boss(), d.groundTop(), d.motion(), d.evaluation(), d.role(), d.endPolicy(), d.maxTicks(), List.of());
        try (var session = new PlaytestSession(low, PlaytestFixtures.escape())) {
            var result = act(session, "ground", new Input(0, 0, -1, false, 0, 0), 1);
            assertEquals(Status.INVALID, result.observation().status());
            assertEquals(0, result.observation().tick());
            assertEquals(low.initial().feet(), result.observation().player().feet());
        }
    }
}
