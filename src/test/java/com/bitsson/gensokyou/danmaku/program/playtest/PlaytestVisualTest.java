package com.bitsson.gensokyou.danmaku.program.playtest;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestVisualTest {
    static Scenario visual(Role role, String evaluation) {
        var d = Scenario.standard("rumia", 1);
        return new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(), d.motion(),
                Evaluation.named(evaluation), role, d.endPolicy(), d.maxTicks(), List.of());
    }
    static Frame frame(PlaytestSession session, String id) {
        var o = session.observe();
        return new Frame(id, o.observationId(), o.tick(), o.controlEpoch(), o.projectionRevision(), 960, 540, 70, "a".repeat(64));
    }
    static Step action(PlaytestSession session, String id, Frame f, int hold, Controller controller) {
        var o = session.observe();
        return new Step(id, o.observationId(), o.tick(), o.controlEpoch(), new Input(0, 1, 0, false, 1, 0), hold, controller, f.frameId());
    }

    @Test void frameHandshakeRejectsOtherSessionsOldBoundariesAndRevisionsWithoutAdvancing() {
        try (var a = new PlaytestSession(visual(Role.PLAYER_VIEW,"restricted-v1"), PlaytestFixtures.escape());
             var b = new PlaytestSession(visual(Role.PLAYER_VIEW,"restricted-v1"), PlaytestFixtures.escape())) {
            Frame first = frame(a,"first");
            assertEquals("STALE_FRAME", assertThrows(Failure.class, () -> b.confirm(first)).code());
            var wrong = new Frame("wrong",first.observationId(),0,1,first.projectionRevision()+1,960,540,70,"b".repeat(64));
            assertEquals("STALE_FRAME", assertThrows(Failure.class, () -> a.confirm(wrong)).code());
            assertEquals(0,a.observe().tick());
            a.confirm(first);
            var result = a.step(action(a,"advance",first,4,Controller.AI));
            assertEquals(5,result.inputEffectiveTick()); assertEquals(8,result.advancedTicks());
            assertEquals("STALE_FRAME", assertThrows(Failure.class, () -> a.confirm(first)).code());
            assertEquals("FRAME_REQUIRED", assertThrows(Failure.class, () -> a.step(action(a,"unconfirmed",first,4,Controller.AI))).code());
            assertEquals(8,a.observe().tick());
        }
    }

    @Test void restrictedSurfacesHaveAnExactAllowlistAndNoGlobalOrFutureFacts() {
        try (var session = new PlaytestSession(visual(Role.PLAYER_VIEW,"restricted-v1"),PlaytestFixtures.aimed())) {
            var f=frame(session,"image"); session.confirm(f);
            var result=session.step(action(session,"move",f,20,Controller.AI));
            JsonObject observation=PlaytestJson.tree(PlaytestObservation.current(session)).getAsJsonObject();
            assertFalse(observation.has("liveMembers")); assertFalse(observation.has("aabb"));
            assertTrue(observation.getAsJsonArray("directionHints").isEmpty());
            String response=PlaytestJson.encode(PlaytestObservation.result(session,result));
            for (String key:List.of("events","birthTick","source","aimLocal","members","targets","tags","segments","radius","NEAR_MISS"))
                assertFalse(response.contains("\""+key+"\""),key);
            assertEquals("ROLE_REQUIRED",assertThrows(Failure.class,()->session.diagnosticAccess("projection")).code());
            assertEquals(24,session.observe().tick());
        }
    }

    @Test void visualRetriesRemainIdenticalEvenAfterAFrameWasConfirmedAtTheReturnedBoundary() {
        try (var session=new PlaytestSession(visual(Role.PLAYER_VIEW,"restricted-v1"),PlaytestFixtures.escape())) {
            var f=frame(session,"before"); session.confirm(f);
            var request=action(session,"retry",f,4,Controller.AI);
            var result=session.step(request);
            String original=PlaytestJson.encode(PlaytestObservation.result(session,result));
            session.confirm(frame(session,"after"));
            assertEquals(original,PlaytestJson.encode(PlaytestObservation.result(session,session.step(request))));
        }
    }

    @Test void humanTakeoverNeutralizesPriorInputAndUsesADistinctOneTickProfile() {
        try (var session=new PlaytestSession(visual(Role.PLAYER_VIEW,"restricted-v1"),PlaytestFixtures.escape())) {
            var f=frame(session,"ai"); session.confirm(f);
            session.step(action(session,"ai-move",f,4,Controller.AI));
            var before=session.observe();
            session.signalControl(before.tick(),before.controlEpoch());
            var human=session.control(before.tick(),before.controlEpoch(),Controller.HUMAN,"human-takeover",true);
            assertEquals(Input.NEUTRAL,human.input());
            assertEquals("human-realtime-v1",human.activeEvaluation());
            assertEquals("STALE_CONTROL",assertThrows(Failure.class,()->session.step(new Step("old",before.observationId(),before.tick(),before.controlEpoch(),Input.NEUTRAL,4))).code());
            var hf=frame(session,"human"); session.confirm(hf);
            assertEquals("INVALID_ACTION",assertThrows(Failure.class,()->session.step(action(session,"too-long",hf,4,Controller.HUMAN))).code());
            var advanced=session.step(action(session,"human-one",hf,1,Controller.HUMAN));
            assertEquals(1,advanced.advancedTicks()); assertEquals(9,advanced.inputEffectiveTick());
            var returned=session.control(9,human.controlEpoch(),Controller.AI,"return-to-ai",false);
            assertEquals(Input.NEUTRAL,returned.input()); assertEquals("restricted-v1",returned.activeEvaluation());
            assertTrue(session.audit().stream().anyMatch(e->PlaytestJson.encode(e).contains("human-takeover")));
        }
    }

    @Test void transferSignalPreventsOldActionsFromStartingAndCancelsTheirRemainder() {
        try (var session=new PlaytestSession(PlaytestRuntimeTest.diagnostic(),PlaytestFixtures.escape())) {
            session.signalControl(0,1);
            assertEquals("CONTROL_PENDING",assertThrows(Failure.class,()->PlaytestRuntimeTest.act(session,"old",Input.NEUTRAL,20)).code());
            assertEquals(0,session.observe().tick());
            session.control(0,1,Controller.PAUSED,"human-focus-lost",true);
            assertEquals(Input.NEUTRAL,session.observe().input());
        }
    }

    @Test void latencySensitivityIsExplicitAndEarlyInterruptCannotBeSmuggledIntoAnAction() {
        for (int latency:List.of(2,4,6)) {
            String id=latency==4 ? "restricted-v1" : "restricted-latency"+latency+"-v1";
            try (var session=new PlaytestSession(visual(Role.PLAYER_VIEW,id),PlaytestFixtures.escape())) {
                assertEquals(4,session.scenario().evaluation().minimumDecisionTicks());
                var f=frame(session,"f"+latency);session.confirm(f);
                var result=session.step(action(session,"s"+latency,f,4,Controller.AI));
                assertEquals(latency+1,result.inputEffectiveTick());assertEquals(latency+4,result.advancedTicks());
                assertEquals(id,result.observation().activeEvaluation());
            }
        }
        var invalid=PlaytestJson.tree(Map.of("requestId","event","observationId","o","expectedTick",0,"controlEpoch",1,
                "holdTicks",4,"input",Map.of(),"eventInterrupt",true)).getAsJsonObject();
        assertEquals("UNKNOWN_FIELD",assertThrows(Failure.class,()->PlaytestJson.step(invalid)).code());
    }

    @Test void renderTransportHasOnlyCurrentProjectionAndDiagnosticAccessIsAudited() {
        try (var session=new PlaytestSession(PlaytestRuntimeTest.diagnostic(),PlaytestFixtures.aimed())) {
            PlaytestRuntimeTest.act(session,"current",Input.NEUTRAL,20);
            var packet=PlaytestJson.tree(PlaytestProjection.capture(session)).getAsJsonObject();
            assertEquals(20,packet.get("authorityTick").getAsLong());
            assertEquals(session.observe().projectionRevision(),packet.get("projectionRevision").getAsLong());
            assertFalse(packet.getAsJsonArray("members").isEmpty());
            for (var value:packet.getAsJsonArray("members")) assertEquals(20,value.getAsJsonObject().getAsJsonArray("sample").get(0).getAsInt());
            assertFalse(packet.has("events"));assertFalse(packet.has("checkpoints"));
            session.diagnosticAccess("free-camera");
            assertTrue(PlaytestJson.encode(session.audit()).contains("DIAGNOSTIC_ACCESS"));
        }
    }

    @Test void viewportAndUnimplementedHintsAreExplicit() {
        assertThrows(Failure.class,()->new Frame("f","o",0,1,0,4000,540,70,"a".repeat(64)));
        assertThrows(Failure.class,()->new Frame("f","o",0,1,0,960,540,120,"a".repeat(64)));
        assertTrue(PlaytestObservation.MISSING.contains("audio-cues"));
        assertTrue(PlaytestObservation.MISSING.contains("boss-model-occlusion"));
    }

    @Test void renderedHumanFramesAreNeverAcceptedAsAiVisualEvidence() {
        try (var session=new PlaytestSession(visual(Role.PLAYER_VIEW,"restricted-v1"),PlaytestFixtures.escape())) {
            var o=session.observe();
            var initialRendered=new Frame("human",o.observationId(),0,1,o.projectionRevision(),960,540,70,"","RENDERED_HUMAN");
            assertEquals("INVALID_FRAME",assertThrows(Failure.class,()->session.confirm(initialRendered)).code());
            var h=session.control(0,1,Controller.HUMAN);
            var rendered=new Frame("human",h.observationId(),0,h.controlEpoch(),h.projectionRevision(),960,540,70,"","RENDERED_HUMAN");
            session.confirm(rendered);
            var result=session.step(action(session,"real-time",rendered,1,Controller.HUMAN));
            assertEquals(1,result.advancedTicks());
            assertTrue(PlaytestJson.encode(session.audit()).contains("HUMAN_RENDERED_FRAME"));
            var a=session.control(1,h.controlEpoch(),Controller.AI);
            assertEquals("FRAME_REQUIRED",assertThrows(Failure.class,()->session.step(new Step("no-png",a.observationId(),1,a.controlEpoch(),Input.NEUTRAL,4,Controller.AI,"human"))).code());
        }
    }

    @Test void disconnectedHumanLeasePausesAndClearsInputWithoutAdvancingTheAuthority() {
        try (var session=new PlaytestSession(PlaytestRuntimeTest.diagnostic(),PlaytestFixtures.escape())) {
            session.control(0,1,Controller.HUMAN);
            var o=session.observe();
            session.step(new Step("held",o.observationId(),o.tick(),o.controlEpoch(),new Input(1,0,0,false,0,0),1,Controller.HUMAN,""));
            assertTrue(PlaytestServer.expireHumanLease(session));
            var paused=session.observe();
            assertEquals(1,paused.tick());assertEquals(Status.PAUSED,paused.status());
            assertEquals(Input.NEUTRAL,paused.input());assertEquals("human-controller-disconnected",paused.reason());
            assertFalse(PlaytestServer.expireHumanLease(session));
        }
    }
}
