package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.author.CardProgram;
import com.bitsson.gensokyou.danmaku.program.author.MemberProgram;
import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import com.bitsson.gensokyou.danmaku.program.ops.*;
import org.junit.jupiter.api.Test;
import java.util.List;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestRuntimeTest.act;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestBossPathTest {
    private static Scenario moving(double x) {
        return PlaytestJson.scenario(PlaytestJson.parse("""
                {"version":1,"owner":"rumia","card":1,"bossPath":"SWAY_160_V1","evaluation":"diagnostic-v1",
                 "initial":{"feet":{"x":%s,"y":80,"z":0}}}
                """.formatted(x)));
    }

    @Test void aMovingOwnerDoesNotGiveBlindRoutesHiddenCoordinates() {
        for (var role : List.of(Role.PLAYER_VIEW, Role.VISIBLE_ASSIST)) {
            var scene = PlaytestJson.scenario(PlaytestJson.parse("""
                    {"version":1,"owner":"rumia","card":1,"bossPath":"SWAY_160_V1","role":"%s"}
                    """.formatted(role)));
            try (var s = new PlaytestSession(scene)) {
                var first = s.confirm(PlaytestVisualTest.frame(s, "first"));
                s.step(new Step("start", first.observationId(), 0, 1, Input.NEUTRAL, 20, Controller.AI, "first"));
                var frame = s.confirm(PlaytestVisualTest.frame(s, "moved"));
                assertNotEquals(scene.boss(), s.lastBoundary().bossPose().frame().origin());
                var route = PlaytestStrategy.Config.defaults("orbit", scene);
                var own = PlaytestStrategy.Own.current(scene, s.observe());
                assertEquals(PlaytestStrategy.decide(route, own), s.advise(route, 24, 1, frame.observationId(), frame.frameId()));
                assertFalse(PlaytestJson.tree(PlaytestObservation.current(s)).getAsJsonObject().has("bossPose"));
                assertTrue(PlaytestJson.encode(s.audit().getLast()).contains("INITIAL_ANCHOR"));
            }
        }
    }

    @Test void movingCenterCrossesStationaryBodyAndRestoresAtTurn() {
        var scene = moving(-30);
        try (var s = new PlaytestSession(scene); var twin = new PlaytestSession(scene)) {
            for (int i = 0; i < 2; i++) {
                act(s, "s" + i, Input.NEUTRAL, 20); act(twin, "t" + i, Input.NEUTRAL, 20);
            }
            assertEquals(s.history(), twin.history());
            assertEquals(13, s.observe().inArenaTicks());
            assertEquals(27, s.observe().outOfArenaTicks());
            var packet = PlaytestJson.tree(PlaytestProjection.capture(s)).getAsJsonObject();
            assertEquals(6, packet.getAsJsonObject("scene").getAsJsonArray("boss").get(0).getAsDouble());
            try (var restored = PlaytestSession.restore(s.checkpoint())) {
                for (int i = 0; i < 6; i++) {
                    act(s, "after" + i, Input.NEUTRAL, 20); act(restored, "copy" + i, Input.NEUTRAL, 20);
                    assertEquals(s.lastBoundary(), restored.lastBoundary());
                    assertEquals(s.stateDigest(), restored.stateDigest());
                }
                assertEquals(scene.boss(), restored.lastBoundary().bossPose().frame().origin());
                assertTrue(s.history().stream().allMatch(b -> b.player().feet().equals(scene.initial().feet())
                        && b.player().velocity().equals(Vec3.ZERO)));
                assertTrue(s.observe().inArena());
            }
        }
        assertThrows(Failure.class, () -> PlaytestJson.scenario(PlaytestJson.parse(
                "{\"version\":1,\"owner\":\"rumia\",\"card\":1,\"bossPath\":\"unknown\"}")));
    }

    @Test void freshOwnerSampleAndAttachedGroupDoNotDragWorldSnapshot() {
        var card = new CardProgram("playtest:motion_bindings");
        var targets = card.targets("players", 64, 1);
        var member = MemberProgram.attack("point", MemberProgram.styled(new Patterns.Point(Vec3.ZERO, Vec3.Z),
                "sphere", "cyan", .15, 1, .25), new Paths.Hold(), 60).fixedDirection().build();
        card.fire(card.arena("locked", targets), member, 0, 1);
        card.fireAttached(card.aimedMoving("attached", targets, 0, Vec3.ZERO, new Paths.Linear(Vec3.X, .2),
                new Transforms.Compose(List.of())), member, 0, 2);
        card.at(12, c -> c.fire(c.arena("later", targets), member, 0, 3));
        try (var s = new PlaytestSession(moving(-14), card.once())) {
            act(s, "start", Input.NEUTRAL, 5);
            var first = s.projection().members().stream().sorted(java.util.Comparator.comparingLong(m -> m.id().group())).toList();
            assertEquals(2, first.size());
            assertEquals(s.history().get(1).bossPose().frame().origin(), first.getFirst().position());
            act(s, "later", Input.NEUTRAL, 14);
            var next = s.projection().members().stream().sorted(java.util.Comparator.comparingLong(m -> m.id().group())).toList();
            assertEquals(3, next.size());
            assertEquals(first.getFirst().position(), next.getFirst().position());
            assertEquals(2.8, next.get(1).position().subtract(first.get(1).position()).length(), 1e-8);
            assertEquals(s.history().get(13).bossPose().frame().origin(), next.getLast().position());
        }
    }
}
