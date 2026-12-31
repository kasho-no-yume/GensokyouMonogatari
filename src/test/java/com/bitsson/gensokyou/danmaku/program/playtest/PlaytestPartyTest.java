package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.author.CardProgram;
import com.bitsson.gensokyou.danmaku.program.author.MemberProgram;
import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import com.bitsson.gensokyou.danmaku.program.ops.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestRuntimeTest.act;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestPartyTest {
    static Companion peer(double x, double z, Script script) {
        return new Companion(new Body(new Vec3(x, 80, z), Vec3.ZERO, 180, 0), script);
    }
    static Scenario party(Role role, Companion... peers) {
        var d = Scenario.standard("rumia", 1);
        return new Scenario(1, d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(), d.motion(), d.evaluation(), role,
                d.endPolicy(), d.maxTicks(), List.of(), BossPath.STATIONARY, List.of(peers));
    }
    static Step joint(PlaytestSession s, String key, int hold, Input... inputs) {
        var o = s.observe();
        return new Step(key, o.observationId(), o.tick(), o.controlEpoch(), Input.NEUTRAL, hold, Controller.AI, "", List.of(inputs));
    }
    private static final Input RIGHT = new Input(0, 1, 0, false, 0, 0);

    @Test void unresolvedCurveIsRemovedAndFlaggedForEveryTarget() {
        var card = new CardProgram("playtest:curve_budget");
        var arena = card.arena("arena", card.targets("players", 64, 5));
        card.fire(arena, MemberProgram.attack("tight", MemberProgram.styled(new Patterns.Point(Vec3.Y, Vec3.Z),
                "sphere", "cyan", .2, 1, .3), new Paths.Arc(Vec3.Z, Vec3.Y, 4, 6), 8).fixedDirection().build(), 0, 31);
        try (var s = new PlaytestSession(party(Role.DIAGNOSTIC, peer(8, 0, Script.HOLD)), card.once())) {
            var result = act(s, "unresolved", Input.NEUTRAL, 4);
            assertEquals(0, result.observation().liveMembers());
            assertEquals(1, result.events().stream().filter(e -> e.kind().equals("REMOVE") && e.reason().equals("collision-curve-budget")).count());
            assertEquals(1, s.history().get(1).routeMargin().unresolvedMembers());
            assertEquals(1, s.history().get(1).companions().getFirst().routeMargin().unresolvedMembers());
            assertTrue(result.contacts().isEmpty());
        }
    }

    @Test void invalidPeerMotionRejectsTheWholeNextBoundary() {
        var falling = new Companion(new Body(new Vec3(8, 64.1, 0), new Vec3(0, -.5, 0), 0, 0), Script.HOLD);
        try (var s = new PlaytestSession(party(Role.DIAGNOSTIC, falling))) {
            var initial = s.lastBoundary();
            var result = act(s, "stop", RIGHT, 4);
            assertEquals(Status.INVALID, result.observation().status()); assertEquals(0, result.advancedTicks());
            assertEquals(initial, s.lastBoundary()); assertEquals(0, s.runtimeSnapshot().runtime().tick());
        }
    }

    @Test void retainedMembersSurviveEveryLoopOfTheMultiplayerLongWindow() {
        var scene = party(Role.DIAGNOSTIC, peer(0, -9, Script.STRAFE_V1));
        try (var s = new PlaytestSession(scene, PlaytestFixtures.permanentEscape())) {
            for (int i = 0; i < 12; i++) act(s, "cycle" + i, Input.NEUTRAL, 20);
            for (int start : List.of(61, 121, 181, 241)) {
                assertEquals(2, s.history().get(start).liveMembers());
                assertEquals(1, s.history().get(start + 40).liveMembers());
            }
            assertEquals(288, s.lastBoundary().companions().getFirst().inArenaTicks());
        }
    }

    @Test void jointInputsAreAtomicDelayedRepeatableAndRestoredAcrossControlChanges() {
        var scene = party(Role.DIAGNOSTIC, peer(0, 9, Script.JOINT), peer(13, 0, Script.VERTICAL_V1),
                peer(-14, 0, Script.STRAFE_V1), peer(0, -14, Script.HOLD));
        try (var s = new PlaytestSession(scene)) {
            var checkpoint = new AtomicReference<PlaytestCheckpoint>();
            s.boundarySink((session, b) -> { if (b.tick() == 2) checkpoint.set(PlaytestCheckpointTest.roundTrip(session.checkpoint())); });
            assertThrows(Failure.class, () -> s.step(joint(s, "missing", 4)));
            assertThrows(Failure.class, () -> s.step(joint(s, "extra", 4, RIGHT, RIGHT)));
            assertEquals(0, s.observe().tick());
            var request = joint(s, "first", 4, RIGHT);
            var result = s.step(request);
            assertEquals(result, s.step(request));
            assertTrue(s.history().get(4).companions().stream().allMatch(p -> p.input().equals(Input.NEUTRAL)));
            var peers = s.lastBoundary().companions();
            assertTrue(peers.get(0).player().feet().x() > 0); assertTrue(peers.get(1).player().feet().y() > 80);
            assertTrue(peers.get(2).player().feet().x() > -14); assertEquals(Vec3.ZERO, peers.get(3).player().velocity());
            assertEquals(5, PlaytestJson.tree(s.participants()).getAsJsonObject().getAsJsonArray("players").size());
            try (var restored = PlaytestSession.restore(checkpoint.get())) {
                assertEquals(result, restored.resumePending()); assertEquals(s.stateDigest(), restored.stateDigest());
            }
            try (var fork = PlaytestSession.fork(checkpoint.get(), Role.DIAGNOSTIC, scene.formalCard().program())) {
                assertFalse(fork.hasPendingAction()); assertEquals(PlaytestParty.neutral(scene), fork.checkpoint().state().companionInputs());
            }
            var stale = joint(s, "later", 4, RIGHT);
            s.control(8, 1, Controller.HUMAN);
            assertEquals("STALE_CONTROL", assertThrows(Failure.class, () -> s.step(stale)).code());
            assertEquals(PlaytestParty.neutral(scene), s.checkpoint().state().companionInputs());
        }
    }

    @Test void restrictedHudAndResultsNeverExposeTheOtherLaserTarget() {
        var laser = PlaytestFixtures.stationary(new Vec3(0, 1, 0), true, false, 0, 3);
        for (var role : List.of(Role.PLAYER_VIEW, Role.VISIBLE_ASSIST)) {
            try (var s = new PlaytestSession(party(role, peer(0, 8, Script.HOLD)), laser)) {
                var f = s.confirm(PlaytestVisualTest.frame(s, "seen"));
                var raw = s.step(new Step("move", f.observationId(), 0, 1, Input.NEUTRAL, 4, Controller.AI, "seen"));
                assertEquals(8, raw.contacts().size()); assertEquals(8, s.lastBoundary().companions().getFirst().contactTicks());
                var filtered = PlaytestJson.tree(PlaytestObservation.result(s, raw)).getAsJsonObject();
                assertEquals(0, filtered.getAsJsonArray("contacts").size());
                assertEquals(0, s.observe().contactTicks()); assertEquals(0, s.observe().hitOpportunities());
                assertFalse(filtered.toString().contains(playerId(1).toString()));
                assertThrows(Failure.class, s::participants);
            }
        }
    }

    @Test void nearestLaserChangesTargetEpisodeAndRecordedCameraWithTheSameMember() throws Exception {
        var scene = party(Role.DIAGNOSTIC, peer(0, 9, Script.JOINT));
        var fixture = PlaytestFixtures.stationary(new Vec3(0, 1, 0), true, false, 0, 4);
        var root = PlaytestRecordingTest.root(); var id = UUID.randomUUID().toString();
        var s = new PlaytestSession(scene, fixture); var record = new PlaytestRecord(root.resolve(id), s);
        try (s) {
            var request = joint(s, "cross", 16, RIGHT);
            var hits = s.step(request).contacts(); record.request(request);
            var first = hits.getFirst(); var last = hits.getLast();
            assertEquals(playerId(1).toString(), first.player()); assertEquals(PLAYER.toString(), last.player());
            assertEquals(first.member(), last.member()); assertNotEquals(first.episode(), last.episode());
            assertEquals(20, s.observe().contactTicks() + s.lastBoundary().companions().getFirst().contactTicks());
            assertEquals(5, s.observe().hitOpportunities() + s.lastBoundary().companions().getFirst().hitOpportunities());
        }
        record.flush(s);
        var archive = new PlaytestReplay(root, id); var verification = archive.verify(fixture);
        assertEquals("VERIFIED", verification.status(), verification.toString());
        var detail = PlaytestJson.tree(new PlaytestInvestigation(archive).contact("c5-0")).getAsJsonObject();
        assertEquals(1, detail.get("playerIndex").getAsInt()); assertEquals(PlaytestJson.tree(RIGHT), detail.get("input"));
        assertEquals(9, detail.getAsJsonObject("player").getAsJsonObject("feet").get("z").getAsDouble());
        assertTrue(detail.getAsJsonObject("observations").getAsJsonArray("frames").isEmpty());
    }

    @Test void formalPilotExpandsSharedGroupsOnceAndPersonalSlotsForEachRosterMember() {
        var peers = List.of(peer(16, 0, Script.HOLD), peer(-16, 0, Script.HOLD), peer(0, -18, Script.HOLD), peer(14, -14, Script.HOLD));
        for (int count : List.of(1, 2, 5)) {
            try (var s = new PlaytestSession(party(Role.DIAGNOSTIC, peers.subList(0, count - 1).toArray(Companion[]::new)))) {
                for (int i = 0; i < 8; i++) act(s, "cycle" + i, Input.NEUTRAL, 20);
                var totals = s.history().stream().map(b -> b.sources().generated()).reduce(PlaytestSources.Counts.ZERO, PlaytestSources.Counts::plus);
                assertEquals(11 * 16, totals.publicMembers()); assertEquals(3 * 2 * count, totals.personalMembers());
                assertEquals(0, totals.unknownMembers());
                assertTrue(s.history().stream().flatMap(b -> b.events().stream()).filter(e -> e.kind().equals("TARGETS"))
                        .allMatch(e -> e.targets().size() == count));
                if (count > 1) assertEquals(count, s.history().stream().flatMap(b -> b.bindings().stream()).map(PlaytestParty.Binding::target).distinct().count());
            }
        }
    }

    @Test void nearerPlayerInterceptsTheOtherSlotAndCanCancelSpawn() {
        var card = new CardProgram("playtest:cross_pressure");
        var targets = card.targets("roster", 64, 5);
        var aimed = card.aimed("shot", targets, 1, Vec3.Y);
        card.fire(aimed, MemberProgram.attack("shot", MemberProgram.styled(new Patterns.Point(Vec3.ZERO, Vec3.Z),
                "sphere", "cyan", .2, 1, .3), new Paths.Linear(Vec3.Z, 18), 10).fixedDirection().build(), 0, 13);
        try (var s = new PlaytestSession(party(Role.DIAGNOSTIC, peer(0, 8, Script.HOLD)), card.once())) {
            var result = act(s, "intercept", Input.NEUTRAL, 4);
            assertEquals(1, result.contacts().size()); assertEquals(playerId(1).toString(), result.contacts().getFirst().player());
            assertEquals(0, result.observation().liveMembers());
            var capture = result.events().stream().filter(e -> e.kind().equals("TARGETS")).findFirst().orElseThrow();
            assertEquals(List.of(playerId(1).toString(), PLAYER.toString()), capture.targets());
        }
        var point = PlaytestFixtures.stationary(new Vec3(0, 1, 9), false, false, 0, 1);
        try (var solo = new PlaytestSession(party(Role.DIAGNOSTIC), point);
             var pair = new PlaytestSession(party(Role.DIAGNOSTIC, peer(0, 9, Script.HOLD)), point)) {
            assertEquals(1, act(solo, "solo", Input.NEUTRAL, 4).observation().liveMembers());
            assertTrue(act(pair, "pair", Input.NEUTRAL, 4).events().stream().anyMatch(e -> e.kind().equals("REJECT") && e.reason().equals("clearance")));
        }
    }

    @Test void httpJointStepAndRosterShareOneObservationAndRejectInvalidCompanionsBeforeMovement() throws Exception {
        try (var run = new PlaytestServerTest.Running()) {
            var create = """
                    {"version":1,"owner":"rumia","card":1,"bossPath":"SWAY_160_V1",
                     "companions":[{"initial":{"feet":{"x":0,"y":80,"z":9}},"script":"JOINT"}]}
                    """;
            var created = PlaytestJson.parse(run.call("POST", "/sessions", create, true, null).body());
            String path = "/sessions/" + created.get("sessionId").getAsString();
            String request = PlaytestJson.encode(Map.of("requestId", "one", "observationId", created.getAsJsonObject("result").get("observationId"),
                    "expectedTick", 0, "controlEpoch", 1, "holdTicks", 4, "input", Map.of(), "companionInputs", List.of(Map.of("right", 1))));
            assertEquals(400, run.call("POST", path+"/step", request.replace("right", "feet"), true, null).statusCode());
            var step = run.call("POST", path+"/step", request, true, null);
            assertEquals(200, step.statusCode(), step.body());
            var roster = PlaytestJson.parse(run.call("GET", path+"/participants", null, true, null).body()).getAsJsonObject("result");
            assertEquals(PlaytestJson.parse(step.body()).getAsJsonObject("result").getAsJsonObject("observation").get("observationId"), roster.get("observationId"));
            assertEquals(8, roster.get("tick").getAsInt()); assertEquals(2, roster.getAsJsonArray("players").size());
            assertThrows(Failure.class, () -> party(Role.DIAGNOSTIC, peer(5,0,Script.HOLD),peer(4,0,Script.HOLD)));
            assertThrows(Failure.class, () -> PlaytestJson.scenario(PlaytestJson.parse(create.replace("\"y\":80", "\"y\":64"))));
        }
    }
}
