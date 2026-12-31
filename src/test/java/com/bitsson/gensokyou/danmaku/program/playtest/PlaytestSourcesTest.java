package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.author.BossProgramController;
import com.bitsson.gensokyou.danmaku.program.author.CardProgram;
import com.bitsson.gensokyou.danmaku.program.author.MemberProgram;
import com.bitsson.gensokyou.danmaku.program.gameplay.BossProgramSettings;
import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import com.bitsson.gensokyou.danmaku.program.network.ProgramRenderView;
import com.bitsson.gensokyou.danmaku.program.ops.*;
import com.bitsson.gensokyou.danmaku.program.server.*;
import org.junit.jupiter.api.Test;
import java.util.List;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestSourcesTest {
    private static PlaytestSources.Mapping mapping(String hash) {
        return new PlaytestSources.Mapping("test-reviewed", hash, "SOURCE_REVIEWED", List.of(
                new PlaytestSources.Rule("shared", PlaytestSources.Source.PUBLIC, "fixture#shared", "One shared group"),
                new PlaytestSources.Rule("individual", PlaytestSources.Source.PERSONAL, "fixture#individual", "One per target slot")));
    }

    @Test void reviewsAreExactDefinitionBoundAndConflictingOrUnmappedSourcesRemainUnknown() {
        var pilot = Scenario.standard("rumia", 1).formalCard().program();
        var reviewed = PlaytestSources.reviewed(pilot.definition().hash());
        assertNotNull(reviewed);
        assertEquals(PlaytestSources.Source.PUBLIC, reviewed.classify(List.of("moonWeb", "style-only")));
        assertEquals(PlaytestSources.Source.PERSONAL, reviewed.classify(List.of("moonCross")));
        for (var tags : List.of(List.of("moonWeb", "moonCross"), List.of("moonWeb-extra"), List.<String>of()))
            assertEquals(PlaytestSources.Source.UNKNOWN, reviewed.classify(tags));
        assertNull(PlaytestSources.reviewed("0".repeat(64)));
        assertEquals(PlaytestSources.Source.UNKNOWN, PlaytestSources.classify(null, List.of("moonCross")));
        assertTrue(reviewed.rules().stream().allMatch(r -> !r.evidence().isBlank() && !r.rationale().isBlank()));
    }

    @Test void actualBirthsAndRawContactsAreCountedByReviewedSourceIncludingUnmappedFixtures() {
        try (var session = new PlaytestSession(Scenario.standard("rumia", 1))) {
            for (int i = 0; i < 10; i++) PlaytestRuntimeTest.act(session, "count-" + i, Input.NEUTRAL, 20);
            var generated = session.history().stream().map(b -> b.sources().generated()).reduce(PlaytestSources.Counts.ZERO, PlaytestSources.Counts::plus);
            var contacts = session.history().stream().map(b -> b.sources().rawContacts()).reduce(PlaytestSources.Counts.ZERO, PlaytestSources.Counts::plus);
            assertTrue(generated.publicMembers() > 0); assertTrue(generated.personalMembers() > 0); assertEquals(0, generated.unknownMembers());
            assertEquals(session.history().stream().flatMap(b -> b.events().stream()).filter(e -> e.kind().equals("COMMIT")).mapToLong(e -> e.members().size()).sum(), generated.total());
            assertEquals(session.history().stream().flatMap(b -> b.contacts().stream()).filter(c -> c.kind().equals("CONTACT")).count(), contacts.total());
            assertTrue(contacts.total() > 0); assertEquals(0, contacts.unknownMembers());
            try (var restored = PlaytestSession.restore(session.checkpoint())) {
                assertEquals(session.lastBoundary().sources(), restored.lastBoundary().sources());
                PlaytestRuntimeTest.act(session, "next", Input.NEUTRAL, 4);
                PlaytestRuntimeTest.act(restored, "next", Input.NEUTRAL, 4);
                assertEquals(session.lastBoundary().sources(), restored.lastBoundary().sources());
                assertEquals(session.stateDigest(), restored.stateDigest());
            }
        }
        try (var session = new PlaytestSession(PlaytestRuntimeTest.diagnostic(),
                PlaytestFixtures.stationary(new Vec3(0, 1, 0), true, false, 0, 1))) {
            PlaytestRuntimeTest.act(session, "unknown", Input.NEUTRAL, 4);
            var generated = session.history().stream().map(b -> b.sources().generated()).reduce(PlaytestSources.Counts.ZERO, PlaytestSources.Counts::plus);
            assertEquals(1, generated.unknownMembers()); assertEquals(1, generated.total());
            assertEquals("UNMAPPED", session.lastBoundary().sources().mappingId());
            assertTrue(session.lastBoundary().sources().rawContacts().unknownMembers() > 0);
        }
    }

    @Test void personalAdapterFiltersCurrentMembersByReviewedTagsAndNeverChangesTheWorld() {
        var s = PlaytestRuntimeTest.diagnostic();
        var card = new CardProgram("playtest:mixed-sources").clearance(0);
        var targets = card.targets("players", 64, 1);
        int n = 0;
        for (String tag : List.of("shared", "individual", "unreviewed")) {
            card.fire(card.arena(tag, targets), MemberProgram.attack(tag, MemberProgram.styled(new Patterns.Point(new Vec3(2 * n++, 1, 4), Vec3.Z),
                    "sphere", "blue", .2, 1, .3, tag), new Paths.Linear(Vec3.Z, .2), 40).fixedDirection().build(), 0, n);
        }
        var compiled = card.once(); var world = new PlaytestWorld(s);
        var runtime = new DanmakuWorldRuntime(DIMENSION, BossProgramSettings.standard().runtime(), world);
        var program = new ProgramSession(runtime, compiled.execution()); runtime.advance(0);
        try (var controller = new BossProgramController(program, OWNER)) {
            controller.card(compiled, 1); program.advance(1, BossProgramSettings.standard().maxEvents());
            var checkpoint = program.checkpoint(); var review = mapping(compiled.definition().hash());
            var members = checkpoint.runtime().groups().stream().flatMap(g -> g.members().stream()).map(m -> {
                var current = runtime.state(m.id(), runtime.tick());
                return new ProgramRenderView.Member(m.id(), current.position(), Vec3.Z, m.template().style(), true, true,
                        1, 1, 1, m.plan().program().collisionProfile(), 0, 0, m.plan().program().lifetimeTicks());
            }).toList();
            assertEquals(3, members.size());
            var view = new ProgramRenderView.Snapshot(1, runtime.revision(), 1, members, List.of(), List.of(), List.of());
            var threats = PlaytestSources.personal(review, view, runtime);
            assertEquals(1, threats.size()); assertEquals(new Vec3(0, 0, .2), threats.getFirst().velocity());
            assertEquals(checkpoint, program.checkpoint());
            assertEquals("SOURCE_MAPPING_REQUIRED", assertThrows(Failure.class, () -> PlaytestSources.personal(null, view, runtime)).code());
            assertEquals(3, PlaytestSources.measure(review, runtime.drainEvents(), List.of()).generated().total());
        }
    }

    @Test void personalAdviceIsDiagnosticOnlyAndDoesNotLeakSourceLabelsIntoPlayerObservations() {
        var d = Scenario.standard("rumia", 1);
        for (Role role : List.of(Role.PLAYER_VIEW, Role.VISIBLE_ASSIST)) {
            var s = new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(), d.motion(), d.evaluation(), role,
                    d.endPolicy(), d.maxTicks(), d.obstacles());
            try (var session = new PlaytestSession(s)) {
                var o = session.observe(); var config = PlaytestStrategy.Config.defaults("personal_only", s);
                session.confirm(new Frame("sample", o.observationId(), 0, 1, o.projectionRevision(), 1, 1, 70, "a".repeat(64)));
                int audit = session.audit().size();
                assertEquals("ROLE_REQUIRED", assertThrows(Failure.class, () -> session.advise(config, 0, 1, o.observationId(), "sample")).code());
                assertEquals(o, session.observe()); assertEquals(audit, session.audit().size());
                String json = PlaytestJson.encode(PlaytestObservation.current(session));
                for (String forbidden : List.of("moonWeb", "moonCross", "sourceMapping", "rawContacts", "personalMembers")) assertFalse(json.contains(forbidden));
            }
        }
        try (var session = new PlaytestSession(d)) {
            var o = session.observe(); var config = PlaytestStrategy.Config.defaults("personal_only", d);
            var advice = session.advise(config, 0, 1, o.observationId(), "");
            assertEquals("DIAGNOSTIC_REVIEWED_PERSONAL_CURRENT_V1", advice.scope());
            assertEquals(o, session.observe()); assertTrue(PlaytestJson.encode(session.audit()).contains("REVIEWED_PERSONAL_LABEL_FILTER"));
        }
        try (var session = new PlaytestSession(d, PlaytestFixtures.escape())) {
            var o = session.observe();
            assertEquals("SOURCE_MAPPING_REQUIRED", assertThrows(Failure.class, () -> session.advise(
                    PlaytestStrategy.Config.defaults("personal_only", d), 0, 1, o.observationId(), "")).code());
            assertTrue(session.audit().isEmpty()); assertEquals(o, session.observe());
        }
    }
}
