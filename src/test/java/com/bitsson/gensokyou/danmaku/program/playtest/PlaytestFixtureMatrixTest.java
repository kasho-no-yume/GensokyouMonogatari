package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.author.CardProgram;
import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestFixtureMatrixTest {
    record Command(Input input, int holdTicks) {}
    private static Scenario scenario(boolean inertia, EndPolicy policy) {
        var d = Scenario.standard("rumia", 1);
        return new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(), MotionProfile.airborne(inertia),
                d.evaluation(), Role.DIAGNOSTIC, policy, d.maxTicks(), d.obstacles());
    }
    private static PlaytestSession.Observation run(String label, Scenario s, CardProgram.Compiled fixture, List<Command> commands,
                                                  boolean stationaryController) throws Exception {
        Path root = Path.of("build/agent-temp/danmaku-playtest/tests/fixture-matrix-" + UUID.randomUUID());
        Files.createDirectories(root); String id = UUID.randomUUID().toString();
        PlaytestSession.Observation observation;
        try (var session = new PlaytestSession(s, fixture)) {
            session.priorKnowledge("FAMILIAR_SCORE");
            var record = new PlaytestRecord(root.resolve(id), session);
            for (var command : commands) {
                var o = session.observe();
                Input input = stationaryController ? session.advise(PlaytestStrategy.Config.defaults("stationary", s),
                        o.tick(), o.controlEpoch(), o.observationId(), "").input() : command.input();
                var step = new Step("fixture-" + o.tick(), o.observationId(), o.tick(), o.controlEpoch(), input, command.holdTicks());
                session.step(step); record.request(step); record.flush(session);
                if (session.observe().status() != Status.ACTIVE) break;
            }
            observation = session.observe();
            var history = session.history();
            for (int i = 1; i < history.size(); i++) assertEquals(
                    PlaytestMotion.advance(history.get(i - 1).player(), history.get(i).input(), s.motion()), history.get(i).player());
            assertTrue(history.stream().flatMap(b -> b.events().stream()).noneMatch(e -> e.kind().equals("REJECT")), "fixture must exercise actual threats");
            session.close(); record.flush(session);
            var verified = new PlaytestReplay(root, id).verify(fixture);
            assertEquals("VERIFIED", verified.status(), verified.toString());
            Files.writeString(root.resolve("result.json"), PlaytestJson.encode(Map.of("label", label, "run", id,
                    "scope", "DIAGNOSTIC_FIXTURE_INPUT_REPLAY", "controllerObservation", stationaryController ? "OWN_STATE_ONLY" : "DECLARED_LEGAL_SCRIPT",
                    "scenario", s, "programHash", fixture.definition().hash(), "observation", observation, "verification", verified,
                    "peakLive", history.stream().mapToInt(PlaytestSession.Boundary::liveMembers).max().orElse(0))) + "\n", StandardCharsets.UTF_8);
        }
        return observation;
    }

    @Test void repeatedDisjointFieldHasAStableInArenaEscapeAcrossThreeCyclesAndItsTail() throws Exception {
        var fixture = PlaytestFixtures.permanentEscape();
        for (boolean inertia : new boolean[]{true, false}) {
            var o = run("permanent-escape", scenario(inertia, EndPolicy.CONTINUE), fixture,
                    Collections.nCopies(35, new Command(Input.NEUTRAL, 4)), true);
            assertEquals(280, o.tick()); assertEquals(0, o.contactTicks()); assertEquals(0, o.outOfArenaTicks());
            assertEquals(new Vec3(0, 80, 14), o.player().feet());
        }
    }

    @Test void legalDirectionChangeAndNonTurningControlsProduceDistinctFacts() throws Exception {
        var fixture = PlaytestFixtures.directionalTurn();
        Input right = new Input(0, .5, 0, false, 0, 0), left = new Input(0, -1, 0, false, 0, 0);
        for (boolean inertia : new boolean[]{true, false}) {
            var s = scenario(inertia, EndPolicy.CONTINUE);
            var legal = run("legal-turn", s, fixture, List.of(new Command(right, 12), new Command(left, 20),
                    new Command(Input.NEUTRAL, 20), new Command(Input.NEUTRAL, 20)), false);
            var constant = run("constant-direction", s, fixture, List.of(new Command(right, 12), new Command(right, 20),
                    new Command(Input.NEUTRAL, 20), new Command(Input.NEUTRAL, 20)), false);
            var reference = run("own-state-reference", s, fixture, Collections.nCopies(11, new Command(Input.NEUTRAL, 4)), true);
            assertEquals(88, legal.tick()); assertEquals(0, legal.contactTicks(), legal.toString()); assertEquals(0, legal.outOfArenaTicks());
            assertTrue(constant.contactTicks() > 0); assertTrue(reference.contactTicks() > 0);
            // The known legal script remains evidence even when this own-state reference contacts the field.
        }
    }

    @Test void unannouncedContactPrecedesEveryTestedLegalReactionAndIsNotAControllerSolvabilityClaim() throws Exception {
        for (Input input : List.of(Input.NEUTRAL, new Input(1, 1, 1, true, 18, 18), new Input(-1, -1, -1, false, -18, -18))) {
            var s = scenario(true, EndPolicy.FIRST_CONTACT);
            var o = run("unannounced-before-reaction", s, PlaytestFixtures.unannounced(), List.of(new Command(input, 4)), false);
            assertEquals(Status.FIRST_CONTACT, o.status()); assertEquals(1, o.tick()); assertEquals(1, o.contactTicks());
            assertTrue(o.tick() < s.evaluation().reactionTicks() + 1);
            assertEquals(s.initial().feet(), o.player().feet());
        }
    }
}
