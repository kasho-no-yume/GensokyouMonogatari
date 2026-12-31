package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.nio.file.*;
import java.util.*;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestInvestigationTest {
    private static JsonObject object(Object value) { return PlaytestJson.tree(value).getAsJsonObject(); }
    private static final class Run implements AutoCloseable {
        final Path root = PlaytestRecordingTest.root();
        final String id = UUID.randomUUID().toString();
        final PlaytestSession session;
        final PlaytestRecord record;
        Run(Evaluation evaluation) throws Exception {
            var d = PlaytestRuntimeTest.diagnostic();
            var scenario = new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(), d.motion(),
                    evaluation, d.role(), d.endPolicy(), d.maxTicks(), d.obstacles());
            session = new PlaytestSession(scenario, PlaytestFixtures.stationary(new Vec3(0, 1, 0), true, false, 0, 5));
            record = new PlaytestRecord(root.resolve(id), session);
        }
        Step act(String id, Input input, int hold) throws Exception {
            var o = session.observe();
            var request = new Step(id, o.observationId(), o.tick(), o.controlEpoch(), input, hold);
            session.step(request); record.request(request); record.flush(session); return request;
        }
        PlaytestInvestigation investigate() throws Exception { return new PlaytestInvestigation(new PlaytestReplay(root, id)); }
        @Override public void close() throws Exception { session.close(); record.flush(session); }
    }

    @Test void rawLaserEventsAreStablePagedAndKeepTheirActualVolumesAfterRemoval() throws Exception {
        var run = new Run(Evaluation.named("diagnostic-v1"));
        try (run) { for (int i = 0; i < 6; i++) run.act("step" + i, Input.NEUTRAL, 20); }
        var before = PlaytestRecordingTest.hashes(run.root.resolve(run.id));
        var first = object(run.investigate().contacts(0)); var second = object(run.investigate().contacts(50));
        assertEquals(50, first.getAsJsonArray("events").size()); assertEquals(50, first.get("nextOffset").getAsInt());
        assertEquals(100, first.get("total").getAsInt()); assertEquals(50, second.getAsJsonArray("events").size());
        assertTrue(second.get("nextOffset").isJsonNull());
        var detail = object(run.investigate().contact("t80"));
        assertEquals("c80-0", detail.getAsJsonObject("event").get("id").getAsString());
        var contact = detail.getAsJsonObject("contact");
        assertEquals(PlaytestJson.tree(run.session.history().get(80).contacts().getFirst()), contact);
        assertEquals(1, contact.getAsJsonArray("segments").size());
        assertEquals("RAY_VS_RADIUS_INFLATED_AABB", detail.get("volume").getAsString());
        assertTrue(contact.get("continued").getAsBoolean());
        assertEquals("UNKNOWN", detail.getAsJsonObject("source").get("classification").getAsString());
        assertTrue(new PlaytestReplay(run.root, run.id).frame(120).getAsJsonObject("projection").getAsJsonArray("members").isEmpty());
        assertEquals(before, PlaytestRecordingTest.hashes(run.root.resolve(run.id)));
    }

    @Test void investigationClipsAtBothEndsAndAtAForkedRecordingStart() {
        assertEquals(new PlaytestInvestigation.Window(-59, 21, 0, 21, 59, 0), PlaytestInvestigation.window(1, 0, 100));
        assertEquals(new PlaytestInvestigation.Window(30, 110, 30, 100, 0, 10), PlaytestInvestigation.window(90, 0, 100));
        assertEquals(new PlaytestInvestigation.Window(25, 105, 80, 100, 55, 5), PlaytestInvestigation.window(85, 80, 100));
        assertEquals(new PlaytestInvestigation.Window(20, 100, 20, 100, 0, 0), PlaytestInvestigation.window(80, 0, 100));
    }

    @Test void actualInputSpansLinkDelayedRequestsAndPreserveControlResetWithoutDuplicateReceipts() throws Exception {
        var run = new Run(Evaluation.named("restricted-v1"));
        try (run) {
            var first = run.act("first", new Input(0, 0, 0, false, .2, 0), 20);
            run.record.request(first); // idempotent HTTP retries are receipts, not additional effective inputs.
            var o = run.session.observe(); run.session.control(o.tick(), o.controlEpoch(), Controller.PAUSED);
            o = run.session.observe(); run.session.control(o.tick(), o.controlEpoch(), Controller.AI);
            run.act("second", new Input(0, 0, 0, false, -.2, 0), 20);
        }
        var detail = object(run.investigate().contact("t24"));
        var inputs = detail.getAsJsonArray("inputs");
        var first = inputs.asList().stream().map(JsonElement::getAsJsonObject)
                .filter(s -> "first".equals(PlaytestJson.string(s.getAsJsonObject("record"), "requestId", ""))).findFirst().orElseThrow();
        assertEquals(5, first.get("from").getAsInt()); assertEquals(24, first.get("until").getAsInt());
        assertEquals(0, first.getAsJsonObject("record").get("observationTick").getAsInt());
        assertEquals(5, first.getAsJsonObject("record").get("effectiveTick").getAsInt());
        var reset = inputs.asList().stream().map(JsonElement::getAsJsonObject).filter(s -> s.get("from").getAsInt() == 25).findFirst().orElseThrow();
        assertEquals(28, reset.get("until").getAsInt());
        assertEquals("CONTROL_RESET_OR_UNATTRIBUTED", reset.getAsJsonObject("record").get("origin").getAsString());
        var second = inputs.asList().stream().map(JsonElement::getAsJsonObject).filter(s -> s.get("from").getAsInt() == 29).findFirst().orElseThrow();
        assertEquals("second", second.getAsJsonObject("record").get("requestId").getAsString());
        assertEquals(29, second.getAsJsonObject("record").get("effectiveTick").getAsInt());
    }

    @Test void missingProjectionIsAWindowGapAndMissingReceiptsNeverBecomeInventedInputOrigins() throws Exception {
        var run = new Run(Evaluation.named("diagnostic-v1"));
        try (run) { for (int i = 0; i < 3; i++) run.act("step" + i, Input.NEUTRAL, 20); }
        var replay = new PlaytestReplay(run.root, run.id);
        var chunk = replay.manifest().getAsJsonObject("evidence").getAsJsonArray("chunks").get(1).getAsJsonObject();
        Files.delete(run.root.resolve(run.id).resolve(chunk.get("file").getAsString()));
        Files.delete(run.root.resolve(run.id).resolve("requests.jsonl"));
        var detail = object(run.investigate().contact("t20"));
        assertTrue(detail.getAsJsonArray("availability").asList().stream().anyMatch(v -> v.getAsJsonObject().get("status").getAsString().equals("MISSING_BLOCK")));
        assertTrue(detail.getAsJsonArray("issues").toString().contains("requests.jsonl"));
        assertFalse(detail.getAsJsonArray("inputs").toString().contains("MATCHED_REQUEST"));
        assertEquals("UNKNOWN_CONTACT", assertThrows(Failure.class, () -> run.investigate().contact("c20-999")).code());
        assertEquals("INVALID_PATH", assertThrows(Failure.class, () -> run.investigate().contact("../outside")).code());
        assertEquals("INVALID_PATH", assertThrows(Failure.class, () -> run.investigate().contacts(MAX_EVENTS + 1)).code());
    }

    @Test void eventAndInputCorruptionStopTheJoinInsteadOfShowingAnUnverifiedInvestigation() throws Exception {
        var run = new Run(Evaluation.named("diagnostic-v1"));
        try (run) { run.act("one", Input.NEUTRAL, 20); }
        Path events = run.root.resolve(run.id).resolve("events.jsonl"); byte[] original = Files.readAllBytes(events);
        Files.writeString(events, "{}\n");
        assertEquals("CHECKSUM_MISMATCH", assertThrows(Failure.class, () -> run.investigate().contacts(0)).code());
        Files.write(events, original); Files.delete(run.root.resolve(run.id).resolve("inputs.jsonl"));
        assertEquals("MISSING_BLOCK", assertThrows(Failure.class, () -> run.investigate().contact("t1")).code());
    }
}
