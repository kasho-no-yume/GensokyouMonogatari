package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestRuntimeTest.*;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestCollisionTest {
    @Test void stationarySphereContactsFullBodyAndIsRemoved() {
        try (var session = new PlaytestSession(diagnostic(),
                PlaytestFixtures.stationary(new Vec3(1, 1, 14), false, false, 0, 1))) {
            var result = act(session, "contact", new Input(0, 1, 0, false, 0, 0), 10);
            assertEquals(1, result.contacts().stream().filter(c -> c.kind().equals("CONTACT")).count());
            assertEquals(1, result.observation().contactTicks());
            assertEquals(0, result.observation().liveMembers());
            assertTrue(result.events().stream().anyMatch(e -> e.kind().equals("REMOVE") && e.reason().equals("entity-hit")));
            assertEquals(.1, result.contacts().getFirst().radius(), 1e-12);
            assertEquals(80, result.contacts().getFirst().targetBox().minY());
        }
    }

    @Test void expandedBoxCornerDoesNotBecomeASphereHit() {
        var input = new Input(1, 0, 0, false, 0, 0);
        Body end = diagnostic().initial();
        for (int i = 0; i < 10; i++) end = PlaytestMotion.advance(end, input, diagnostic().motion());
        try (var session = new PlaytestSession(diagnostic(),
                PlaytestFixtures.stationary(new Vec3(.39, 1.89, end.feet().z() + .39), false, false, 0, 1))) {
            var result = act(session, "corner", input, 10);
            assertEquals(0, result.observation().contactTicks());
            assertTrue(result.contacts().stream().anyMatch(c -> c.kind().equals("NEAR_MISS")));
            assertEquals(1, result.observation().liveMembers());
        }
    }

    @Test void warningsAreHarmlessUntilBirth() {
        try (var session = new PlaytestSession(diagnostic(),
                PlaytestFixtures.stationary(new Vec3(1, 1, 14), false, false, 6, 1))) {
            var before = act(session, "warning", Input.NEUTRAL, 6);
            assertEquals(0, before.observation().contactTicks());
            assertFalse(session.projection().warnings().isEmpty());
            var born = act(session, "birth", new Input(0, 1, 0, false, 0, 0), 10);
            assertEquals(1, born.observation().contactTicks());
        }
    }

    @Test void hiddenLaserIsVisibleButDoesNotCollideAndContactEpisodesResume() {
        try (var session = new PlaytestSession(diagnostic(),
                PlaytestFixtures.stationary(new Vec3(0, 1, 0), true, true, 0, 5))) {
            act(session, "active", Input.NEUTRAL, 10);
            assertEquals(10, session.observe().contactTicks());
            assertEquals(2, session.observe().hitOpportunities());
            act(session, "hidden", Input.NEUTRAL, 10);
            assertEquals(10, session.observe().contactTicks());
            var hidden = session.projection().members().getFirst();
            assertTrue(hidden.visible());
            assertFalse(hidden.damaging());
            assertTrue(hidden.alpha() > 0 && hidden.alpha() < 1);
            var visible = act(session, "again", Input.NEUTRAL, 10);
            assertEquals(20, session.observe().contactTicks());
            assertEquals(4, session.observe().hitOpportunities());
            var first = visible.contacts().stream().filter(c -> c.kind().equals("CONTACT")).findFirst().orElseThrow();
            assertFalse(first.continued());
            assertEquals(2, first.episode());
            assertEquals(.2, first.radius(), 1e-12);
        }
    }

    @Test void laserWallClipControlsCollisionAndReplicaBeamLength() {
        var d = diagnostic();
        var blocked = new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(),
                d.motion(), d.evaluation(), d.role(), d.endPolicy(), d.maxTicks(),
                List.of(new Box(-2, 80, 6, 2, 83, 7)));
        try (var session = new PlaytestSession(blocked,
                PlaytestFixtures.stationary(new Vec3(0, 1, 0), true, false, 0, 1))) {
            act(session, "clip", Input.NEUTRAL, 4);
            assertEquals(0, session.observe().contactTicks());
            assertEquals(6, session.projection().members().getFirst().beamLength(), 1e-9);
        }
    }

    @Test void ordinaryShotsAreRemovedAtWallsUsingProductionSphereSweep() {
        var d = diagnostic();
        var blocked = new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(),
                d.motion(), d.evaluation(), d.role(), d.endPolicy(), d.maxTicks(),
                List.of(new Box(-2, 79, 6, 2, 83, 7)));
        try (var session = new PlaytestSession(blocked, PlaytestFixtures.aimed())) {
            act(session, "wall1", Input.NEUTRAL, 20);
            act(session, "wall2", Input.NEUTRAL, 20);
            assertEquals(0, session.observe().contactTicks());
            assertTrue(session.history().stream().flatMap(b -> b.events().stream())
                    .anyMatch(e -> e.kind().equals("REMOVE") && e.reason().equals("block-hit")));
        }
    }

    @Test void firstContactStopsAfterACompletedBoundary() {
        var d = diagnostic();
        var first = new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(),
                d.motion(), d.evaluation(), d.role(), EndPolicy.FIRST_CONTACT, d.maxTicks(), List.of());
        try (var session = new PlaytestSession(first,
                PlaytestFixtures.stationary(new Vec3(1, 1, 14), false, false, 0, 1))) {
            var result = act(session, "stop", new Input(0, 1, 0, false, 0, 0), 20);
            assertEquals(Status.FIRST_CONTACT, result.observation().status());
            assertEquals(5, result.advancedTicks());
            assertEquals(5, result.observation().tick());
        }
    }

    @Test void birthInsidePlayerIsActuallyRejectedRatherThanCountedAsSuccessfulDodging() {
        try (var session = new PlaytestSession(diagnostic(),
                PlaytestFixtures.stationary(new Vec3(0, 1, 14), false, false, 0, 1))) {
            var result = act(session, "rejected", Input.NEUTRAL, 1);
            assertEquals(0, result.observation().liveMembers());
            assertTrue(result.events().stream().anyMatch(e -> e.kind().equals("REJECT") && e.reason().equals("clearance")));
        }
    }

    @Test void badFixtureAndKnownLegalRouteHaveDifferentMeasuredOutcomes() {
        try (var bad = new PlaytestSession(diagnostic(), PlaytestFixtures.unannounced());
             var turn = new PlaytestSession(diagnostic(), PlaytestFixtures.turning())) {
            assertEquals(1, act(bad, "bad", Input.NEUTRAL, 1).observation().contactTicks());
            act(turn, "leave", new Input(0, -1, 0, false, 0, 0), 15);
            act(turn, "brake", new Input(0, 1, 0, false, 0, 0), 10);
            act(turn, "away", new Input(0, -1, 0, false, 0, 0), 20);
            act(turn, "rest", Input.NEUTRAL, 15);
            assertEquals(0, turn.observe().contactTicks());
            assertTrue(turn.observe().inArena());
        }
    }

    @Test void curvedMemberPositionsComeFromReplicaInsteadOfAChord() {
        try (var session = new PlaytestSession(diagnostic(), PlaytestFixtures.curve())) {
            act(session, "curve1", Input.NEUTRAL, 4);
            var a = session.projection().members().getFirst();
            act(session, "curve2", Input.NEUTRAL, 4);
            var b = session.projection().members().getFirst();
            assertNotEquals(a.direction(), b.direction());
            assertNotEquals(a.position(), b.position());
        }
    }
}
