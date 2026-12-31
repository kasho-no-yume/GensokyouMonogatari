package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.author.CardProgram;
import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicReference;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestCheckpointTest {
    static PlaytestCheckpoint roundTrip(PlaytestCheckpoint checkpoint) {
        return PlaytestJson.GSON.fromJson(PlaytestJson.encode(checkpoint), PlaytestCheckpoint.class);
    }
    private static void same(PlaytestSession a, PlaytestSession b) {
        assertEquals(a.observe().tick(), b.observe().tick());
        assertEquals(a.observe().player(), b.observe().player());
        assertEquals(a.stateDigest(), b.stateDigest());
        assertEquals(PlaytestJson.encode(PlaytestEvidence.projection(a)), PlaytestJson.encode(PlaytestEvidence.projection(b)));
    }

    @Test void ordinaryAndLoopBoundariesRestoreTheFirstAuthoritativeFrameAndFuture() {
        var fixture = PlaytestFixtures.aimed();
        for (int boundary : new int[]{0, 20, 60, 61, 80}) {
            try (var original = new PlaytestSession(PlaytestRuntimeTest.diagnostic(), fixture)) {
                for (int i = 0; i < boundary; i++) PlaytestRuntimeTest.act(original, "before-" + i, Input.NEUTRAL, 1);
                try (var restored = PlaytestSession.restore(roundTrip(original.checkpoint()), fixture)) {
                    same(original, restored);
                    for (int i = 0; i < 3; i++) {
                        var first = PlaytestRuntimeTest.act(original, "after-" + i, new Input(0, 1, 0, false, 0, 0), 8);
                        var second = PlaytestRuntimeTest.act(restored, "after-" + i, new Input(0, 1, 0, false, 0, 0), 8);
                        assertEquals(first, second); same(original, restored);
                    }
                }
            }
        }
    }

    @Test void delayedInputCheckpointResumesItsQueueAndEntireOriginalReceipt() {
        var fixture = PlaytestFixtures.aimed();
        var saved = new AtomicReference<PlaytestCheckpoint>();
        try (var original = new PlaytestSession(Scenario.standard("rumia", 1), fixture)) {
            original.boundarySink((s, b) -> { if (b.tick() == 2) saved.set(roundTrip(s.checkpoint())); });
            var result = PlaytestRuntimeTest.act(original, "delayed", new Input(0, 1, 0, false, .2, 0), 8);
            try (var restored = PlaytestSession.restore(saved.get(), fixture)) {
                assertEquals(2, restored.observe().tick());
                assertEquals(Input.NEUTRAL, restored.observe().input());
                assertTrue(restored.hasPendingAction());
                assertEquals(result, restored.resumePending());
                same(original, restored);
            }
        }
    }

    @Test void laserEpisodeAndClippedLengthSurviveAMidActionCheckpoint() {
        var fixture = PlaytestFixtures.stationary(new Vec3(0, 1, 5), true, false, 0, 7);
        var saved = new AtomicReference<PlaytestCheckpoint>();
        try (var original = new PlaytestSession(PlaytestRuntimeTest.diagnostic(), fixture)) {
            original.boundarySink((s, b) -> { if (b.tick() == 8) saved.set(roundTrip(s.checkpoint())); });
            var result = PlaytestRuntimeTest.act(original, "laser", Input.NEUTRAL, 20);
            assertFalse(saved.get().state().collisions().episodes().isEmpty());
            assertFalse(saved.get().state().collisions().beams().isEmpty());
            try (var restored = PlaytestSession.restore(saved.get(), fixture)) {
                assertEquals(result, restored.resumePending()); same(original, restored);
                assertEquals(20, restored.observe().contactTicks());
            }
        }
    }

    @Test void humanControlAndIdempotencyReceiptsArePartOfTheCheckpoint() {
        var fixture = PlaytestFixtures.escape();
        try (var original = new PlaytestSession(PlaytestRuntimeTest.diagnostic(), fixture)) {
            var o = original.control(0, 1, Controller.HUMAN);
            var request = new Step("human", o.observationId(), 0, o.controlEpoch(), Input.NEUTRAL, 1, Controller.HUMAN, "");
            var result = original.step(request);
            try (var restored = PlaytestSession.restore(roundTrip(original.checkpoint()), fixture)) {
                assertEquals(Controller.HUMAN, restored.observe().controller());
                assertEquals(result, restored.step(request));
                same(original, restored);
            }
        }
    }

    @Test void corruptOrChangedProgramCheckpointsAreExplicitlyIncompatible() {
        try (var original = new PlaytestSession(PlaytestRuntimeTest.diagnostic())) {
            var tree = PlaytestJson.tree(original.checkpoint()).getAsJsonObject();
            tree.addProperty("codeHash", "0".repeat(64));
            var incompatible = PlaytestJson.GSON.fromJson(tree, PlaytestCheckpoint.class);
            assertEquals("INCOMPATIBLE_CHECKPOINT", assertThrows(Failure.class, () -> PlaytestSession.restore(incompatible)).code());
        }
    }

    @Test void independentSessionsHaveTheSameSemanticDigestWithoutSharingObservationIds() {
        try (var a = new PlaytestSession(PlaytestRuntimeTest.diagnostic());
             var b = new PlaytestSession(PlaytestRuntimeTest.diagnostic())) {
            PlaytestRuntimeTest.act(a, "a", Input.NEUTRAL, 20);
            PlaytestRuntimeTest.act(b, "b", Input.NEUTRAL, 20);
            assertNotEquals(a.observe().observationId(), b.observe().observationId());
            assertEquals(a.stateDigest(), b.stateDigest());
        }
    }

    @Test void frozenFormalPilotRestoresAtItsLoopBoundaryWithContactAndBeamCaches() {
        try (var original = new PlaytestSession(Scenario.standard("rumia", 1))) {
            for (int i = 0; i < 8; i++) PlaytestRuntimeTest.act(original, "pilot-" + i, Input.NEUTRAL, 20);
            assertEquals(192, original.observe().tick());
            try (var restored = PlaytestSession.restore(roundTrip(original.checkpoint()))) {
                same(original, restored);
                assertEquals(PlaytestRuntimeTest.act(original, "next", Input.NEUTRAL, 20),
                        PlaytestRuntimeTest.act(restored, "next", Input.NEUTRAL, 20));
                same(original, restored);
            }
        }
    }
}
