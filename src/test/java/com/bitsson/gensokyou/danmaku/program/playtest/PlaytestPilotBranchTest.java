package com.bitsson.gensokyou.danmaku.program.playtest;

import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

/** Frozen formal-card investigation, same-checkpoint control/correction and independent fixed-input repeat. */
class PlaytestPilotBranchTest {
    private static final int END = 128, FORK = 16;
    private static Input input(long tick, boolean correction) {
        return !correction || tick >= 80 ? Input.NEUTRAL : new Input(0, tick < 48 ? 1 : -1, 0, false, 0, 0);
    }
    private static void advance(PlaytestSession session, PlaytestRecord record, long until, boolean correction) throws Exception {
        while (session.observe().tick() < until) {
            var o = session.observe();
            var step = new Step("pilot-" + o.tick(), o.observationId(), o.tick(), o.controlEpoch(), input(o.tick(), correction), 4);
            session.step(step); record.request(step); record.flush(session);
        }
        assertEquals(until, session.observe().tick());
    }
    private static Object receipt(Path root, String id) throws Exception {
        var archive = new PlaytestReplay(root, id);
        var result = archive.verify();
        assertEquals("VERIFIED", result.status(), result.toString());
        var manifest = archive.manifest();
        long total = END - manifest.getAsJsonObject("evidence").get("startTick").getAsLong() + 1;
        assertEquals(total, result.verifiedTicks());
        var value = Map.of("runId", id, "codeHash", PlaytestEvidence.codeHash(), "endTick", END, "deadlineTick", END,
                "verification", Map.of("status", result.status(), "scope", result.scope(), "verifiedTicks", total, "totalTicks", total, "done", true));
        Files.writeString(root.resolve(id + ".verification.json"), PlaytestJson.encode(value) + "\n", StandardCharsets.UTF_8);
        return value;
    }

    @Test void formalPilotBranchesRecomputeFutureAndRetainTheOriginalFailure() throws Exception {
        Path root = Path.of("build/agent-temp/danmaku-playtest/tests/pilot-branch-" + UUID.randomUUID());
        Files.createDirectories(root);
        var scenario = Scenario.standard("rumia", 1);
        String frozen = PlaytestJson.parse(Files.readString(Path.of("tools/data/danmaku_playtest_pilot.json"), StandardCharsets.UTF_8)).get("programHash").getAsString();
        assertEquals(frozen, scenario.formalCard().program().definition().hash());
        String original = UUID.randomUUID().toString();
        PlaytestRecord.Saved saved;
        List<PlaytestSession.Boundary> originalHistory;
        try (var session = new PlaytestSession(scenario)) {
            session.priorKnowledge("FAMILIAR_SCORE"); session.diagnosticAccess("pilot-investigation-original");
            var record = new PlaytestRecord(root.resolve(original), session);
            advance(session, record, FORK, false);
            saved = record.checkpoint(session); record.flush(session);
            advance(session, record, END, false);
            originalHistory = session.history();
            assertTrue(originalHistory.stream().anyMatch(b -> !b.contacts().isEmpty()), "Retain the actual contact problem");
            session.close(); record.flush(session);
        }
        var originalHashes = PlaytestRecordingTest.hashes(root.resolve(original));
        receipt(root, original);
        var checkpoint = new PlaytestReplay(root, original).checkpoint(saved.id());
        var children = new LinkedHashMap<String, String>();
        var histories = new ArrayList<List<PlaytestSession.Boundary>>();
        for (boolean correction : List.of(false, true)) {
            String id = UUID.randomUUID().toString(); children.put(correction ? "correction" : "control", id);
            try (var session = PlaytestSession.fork(checkpoint, Role.DIAGNOSTIC, scenario.formalCard().program())) {
                assertEquals(checkpoint.state().boundary().player(), session.observe().player());
                var record = new PlaytestRecord(root.resolve(id), session,
                        new PlaytestRecord.Parent(original, saved.id(), FORK, saved.sha256(), "REVIEW_CORRECTION"), PlaytestRecord.MAX_BYTES);
                session.control(FORK, session.observe().controlEpoch(), Controller.AI);
                advance(session, record, END, correction);
                histories.add(session.history());
                session.close(); record.flush(session);
            }
            receipt(root, id);
        }
        var control = histories.getFirst(); var corrected = histories.getLast();
        assertEquals(originalHistory.subList(FORK, END + 1), control, "Neutral continuation reproduces the original future");
        var controlSamples = control.stream().flatMap(b -> b.events().stream()).filter(f -> f.kind().equals("TARGET_SAMPLE")).toList();
        var correctedSamples = corrected.stream().flatMap(b -> b.events().stream()).filter(f -> f.kind().equals("TARGET_SAMPLE")).toList();
        assertFalse(controlSamples.isEmpty());
        assertNotEquals(controlSamples, correctedSamples, "Later targets must use the corrected player state");
        assertNotEquals(control.getLast().player(), corrected.getLast().player());
        assertEquals(originalHashes, PlaytestRecordingTest.hashes(root.resolve(original)));
        String repeat = UUID.randomUUID().toString();
        try (var session = new PlaytestSession(scenario)) {
            session.priorKnowledge("FAMILIAR_SCORE"); session.diagnosticAccess("pilot-investigation-original");
            var record = new PlaytestRecord(root.resolve(repeat), session);
            advance(session, record, END, false);
            assertEquals(originalHistory, session.history());
            session.close(); record.flush(session);
        }
        receipt(root, repeat);
        var index = new LinkedHashMap<String, Object>(Map.of("root", root.toString().replace('\\', '/'), "programHash", frozen, "endTick", END,
                "forkTick", FORK, "original", original, "repeat", repeat, "children", children,
                "checkpoint", saved, "originalFilesUnchanged", originalHashes,
                "futureTargetSamplesDiffer", true));
        index.put("difficultyVerdict", "NOT_EVALUATED");
        Files.writeString(root.resolve("index.json"), PlaytestJson.encode(index) + "\n", StandardCharsets.UTF_8);
        Files.writeString(Path.of("build/agent-temp/danmaku-playtest/tests/pilot-branch-latest.json"), PlaytestJson.encode(index) + "\n", StandardCharsets.UTF_8);
    }
}
