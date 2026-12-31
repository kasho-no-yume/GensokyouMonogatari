package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.author.CardProgram;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestRecordingTest {
    @Test void comparisonFingerprintSeparatesCardVersionsFromRuntimeAndEvidenceRules() {
        var sources = new TreeMap<>(Map.of(
                "src/main/java/com/bitsson/gensokyou/danmaku/program/content/RumiaPrograms.java", "card-a",
                "src/main/java/com/bitsson/gensokyou/danmaku/program/server/ProgramSession.java", "runtime-a",
                PlaytestEvaluation.FILE, "rules-a", "@minecraft", "1.21.1"));
        String original = PlaytestEvidence.comparisonHash(sources);
        sources.put("src/main/java/com/bitsson/gensokyou/danmaku/program/content/RumiaPrograms.java", "card-b");
        assertEquals(original, PlaytestEvidence.comparisonHash(sources));
        for (String field : List.of("src/main/java/com/bitsson/gensokyou/danmaku/program/server/ProgramSession.java", PlaytestEvaluation.FILE, "@minecraft")) {
            var changed = new TreeMap<>(sources); changed.put(field, "changed");
            assertNotEquals(original, PlaytestEvidence.comparisonHash(changed), field);
        }
        assertEquals("PROGRAM_DEFINITION_EMBEDDED_V1", PlaytestEvidence.comparisonContext().get("seedSemantics"));
    }

    static Path root() throws IOException {
        Path root = Path.of("build/agent-temp/danmaku-playtest/tests", "recording-" + UUID.randomUUID());
        Files.createDirectories(root); return root;
    }
    private static final class Run implements AutoCloseable {
        final String id = UUID.randomUUID().toString();
        final Path directory;
        final PlaytestSession session;
        final PlaytestRecord record;
        Run(Path root, CardProgram.Compiled fixture) throws IOException {
            directory = root.resolve(id); session = new PlaytestSession(PlaytestRuntimeTest.diagnostic(), fixture);
            record = new PlaytestRecord(directory, session);
        }
        @Override public void close() throws IOException { session.close(); record.flush(session); }
    }

    @Test void semanticCoreBytesAreStableAndAClosedRunReplaysIndependently() throws Exception {
        Path root = root(); var fixture = PlaytestFixtures.aimed();
        var a = new Run(root, fixture); var b = new Run(root, fixture);
        try (a; b) {
            for (int i = 0; i < 5; i++) {
                var input = new Input(0, i < 3 ? 1 : -1, 0, false, .2, 0);
                PlaytestRuntimeTest.act(a.session, "a" + i, input, 20);
                PlaytestRuntimeTest.act(b.session, "b" + i, input, 20);
                a.record.flush(a.session); b.record.flush(b.session);
            }
        }
        var archive = new PlaytestReplay(root, a.id);
        var verified = archive.verify(fixture);
        assertEquals("VERIFIED", verified.status(), verified.toString());
        assertEquals(101, archive.verify(fixture).verifiedTicks());
        var manifest = archive.manifest();
        for (JsonElement element : manifest.getAsJsonObject("evidence").getAsJsonArray("files")) {
            var file = element.getAsJsonObject();
            if (file.get("kind").getAsString().equals("core")) {
                String name = file.get("file").getAsString();
                assertArrayEquals(Files.readAllBytes(a.directory.resolve(name)), Files.readAllBytes(b.directory.resolve(name)), name);
            }
        }
        assertEquals(100, archive.frame(100).get("tick").getAsInt());
    }

    @Test void missingCorruptAndUnsealedEvidenceHaveDistinctOutcomes() throws Exception {
        Path root = root(); var fixture = PlaytestFixtures.aimed(); var run = new Run(root, fixture);
        PlaytestRuntimeTest.act(run.session, "one", Input.NEUTRAL, 20); run.record.flush(run.session);
        assertEquals("INCOMPLETE", new PlaytestReplay(root, run.id).verify(fixture).status());
        run.close();
        var replay = new PlaytestReplay(root, run.id);
        String file = replay.manifest().getAsJsonObject("evidence").getAsJsonArray("chunks").get(0).getAsJsonObject().get("file").getAsString();
        Path block = run.directory.resolve(file); byte[] original = Files.readAllBytes(block);
        Files.write(block, new byte[]{1, 2, 3});
        assertEquals("INVALID", new PlaytestReplay(root, run.id).verify(fixture).status());
        Files.delete(block);
        assertEquals("INCOMPLETE", new PlaytestReplay(root, run.id).verify(fixture).status());
        Files.write(block, original);
        assertEquals("VERIFIED", new PlaytestReplay(root, run.id).verify(fixture).status());
    }

    @Test void independentlyRecomputedDifferencesNameTheTickAndProjectionField() throws Exception {
        Path root = root(); var fixture = PlaytestFixtures.aimed(); var run = new Run(root, fixture);
        try (run) { PlaytestRuntimeTest.act(run.session, "one", Input.NEUTRAL, 20); run.record.flush(run.session); }
        var manifest = new PlaytestReplay(root, run.id).manifest();
        String name = manifest.getAsJsonObject("evidence").getAsJsonArray("chunks").get(0).getAsJsonObject().get("file").getAsString();
        var block = PlaytestArchive.json(Files.readAllBytes(run.directory.resolve(name)), true);
        var row = block.getAsJsonArray("frames").asList().stream().map(JsonElement::getAsJsonObject)
                .filter(r -> !r.getAsJsonObject("projection").getAsJsonArray("members").isEmpty()).findFirst().orElseThrow();
        long tick = row.get("tick").getAsLong();
        row.getAsJsonObject("projection").getAsJsonArray("members").get(0).getAsJsonObject().getAsJsonArray("sample").set(1, new JsonPrimitive(999));
        rewrite(run.directory, name, PlaytestArchive.compress(block));
        var result = new PlaytestReplay(root, run.id).verify(fixture);
        assertEquals("DIFFERENT", result.status()); assertEquals(tick, result.firstDifference().tick());
        assertEquals("projection.members[0].sample[1]", result.firstDifference().field());
    }

    @Test void changedRuntimeKeepsReadOnlyProjectionButRejectsReSimulation() throws Exception {
        Path root = root(); var fixture = PlaytestFixtures.aimed(); var run = new Run(root, fixture);
        try (run) { PlaytestRuntimeTest.act(run.session, "one", Input.NEUTRAL, 8); run.record.flush(run.session); }
        var manifest = new PlaytestReplay(root, run.id).manifest(); manifest.getAsJsonObject("evidence").addProperty("codeHash", "0".repeat(64));
        Files.writeString(run.directory.resolve("manifest.json"), PlaytestJson.encode(manifest), StandardCharsets.UTF_8);
        var archive = new PlaytestReplay(root, run.id);
        assertEquals(8, archive.frame(8).get("tick").getAsInt());
        assertEquals("INCOMPATIBLE", archive.verify(fixture).status());
    }

    @Test void manifestProtocolRuntimeAndProgramVersionsAreCheckedBeforeResimulation() throws Exception {
        Path root = root(); var fixture = PlaytestFixtures.aimed(); var run = new Run(root, fixture);
        try (run) { PlaytestRuntimeTest.act(run.session, "one", Input.NEUTRAL, 8); run.record.flush(run.session); }
        var original = new PlaytestReplay(root, run.id).manifest();
        for (String key : List.of("version", "runtimeVersion", "programHash")) {
            var changed = original.deepCopy();
            if (key.equals("version")) changed.addProperty(key, 2); else changed.addProperty(key, "changed");
            Files.writeString(run.directory.resolve("manifest.json"), PlaytestJson.encode(changed), StandardCharsets.UTF_8);
            var archive = new PlaytestReplay(root, run.id);
            assertEquals(8, archive.frame(8).get("tick").getAsInt());
            var result = archive.verify(fixture);
            assertEquals("INCOMPATIBLE", result.status(), result.toString());
            assertEquals(0, result.verifiedTicks());
        }
    }

    @Test void profileHashesAndInitialCheckpointMustAgreeWithTheManifest() throws Exception {
        Path root = root(); var fixture = PlaytestFixtures.aimed(); var run = new Run(root, fixture);
        try (run) { PlaytestRuntimeTest.act(run.session, "one", Input.NEUTRAL, 8); run.record.flush(run.session); }
        var original = new PlaytestReplay(root, run.id).manifest();
        for (String key : List.of("scenarioHash", "motionHash", "evaluationHash")) {
            var changed = original.deepCopy(); changed.addProperty(key, "0".repeat(64));
            Files.writeString(run.directory.resolve("manifest.json"), PlaytestJson.encode(changed), StandardCharsets.UTF_8);
            var result = new PlaytestReplay(root, run.id).verify(fixture);
            assertEquals("INVALID", result.status(), result.toString());
            assertTrue(result.firstDifference().reason().contains("hashes disagree"));
        }
    }

    @Test void missingMiddleChunkIdentifiesItsTickAndLeavesOtherFramesReadable() throws Exception {
        Path root = root(); var fixture = PlaytestFixtures.aimed(); var run = new Run(root, fixture);
        try (run) {
            for (int i = 0; i < 5; i++) PlaytestRuntimeTest.act(run.session, "one" + i, Input.NEUTRAL, 20);
            run.record.flush(run.session);
        }
        var manifest = new PlaytestReplay(root, run.id).manifest();
        var chunk = manifest.getAsJsonObject("evidence").getAsJsonArray("chunks").get(1).getAsJsonObject();
        long from = chunk.get("from").getAsLong();
        Files.delete(run.directory.resolve(chunk.get("file").getAsString()));
        var archive = new PlaytestReplay(root, run.id);
        assertEquals(100, archive.frame(100).get("tick").getAsLong());
        assertEquals("MISSING_BLOCK", assertThrows(Failure.class, () -> archive.frame(from)).code());
        var result = archive.verify(fixture);
        assertEquals("INCOMPLETE", result.status());
        assertEquals(from, result.firstDifference().tick());
    }

    @Test void missingCaptureIndexIsReportedWithoutPreventingProjectionInspection() throws Exception {
        Path root = root(); var fixture = PlaytestFixtures.escape(); var run = new Run(root, fixture);
        try (run) {
            var o = run.session.observe();
            run.record.capture(new Frame("sample", o.observationId(), 0, 1, o.projectionRevision(), 1, 1, 70, "a".repeat(64)), new byte[]{1});
            run.record.flush(run.session);
        }
        Files.delete(run.directory.resolve("captures.jsonl"));
        var archive = new PlaytestReplay(root, run.id);
        var summary = PlaytestJson.tree(archive.summary()).getAsJsonObject();
        assertTrue(summary.get("projectionReplay").getAsBoolean());
        assertEquals("MISSING_BLOCK", summary.getAsJsonArray("evidenceIssues").get(0).getAsJsonObject().get("code").getAsString());
        assertEquals(0, archive.frame(0).get("tick").getAsInt());
        assertEquals("INCOMPLETE", archive.verify(fixture).status());
    }

    @Test void duplicatedCoreStreamsMustAgreeAndTruncatedChunksAreExplicit() throws Exception {
        Path root = root(); var fixture = PlaytestFixtures.aimed(); var run = new Run(root, fixture);
        try (run) { PlaytestRuntimeTest.act(run.session, "one", Input.NEUTRAL, 20); run.record.flush(run.session); }
        byte[] original = Files.readAllBytes(run.directory.resolve("inputs.jsonl"));
        var lines = new String(original, StandardCharsets.UTF_8).lines().map(PlaytestJson::parseRecording).toList();
        lines.get(4).getAsJsonObject("input").addProperty("right", 1);
        String changed = String.join("\n", lines.stream().map(PlaytestJson::encode).toList()) + "\n";
        rewrite(run.directory, "inputs.jsonl", changed.getBytes(StandardCharsets.UTF_8));
        var difference = new PlaytestReplay(root, run.id).verify(fixture);
        assertEquals("DIFFERENT", difference.status()); assertEquals(4, difference.firstDifference().tick());
        assertEquals("inputs.input.right", difference.firstDifference().field());
        rewrite(run.directory, "inputs.jsonl", original);
        var manifest = new PlaytestReplay(root, run.id).manifest();
        String name = manifest.getAsJsonObject("evidence").getAsJsonArray("chunks").get(0).getAsJsonObject().get("file").getAsString();
        var block = PlaytestArchive.json(Files.readAllBytes(run.directory.resolve(name)), true);
        block.getAsJsonArray("frames").remove(block.getAsJsonArray("frames").size() - 1);
        rewrite(run.directory, name, PlaytestArchive.compress(block));
        assertEquals("INCOMPLETE", new PlaytestReplay(root, run.id).verify(fixture).status());
    }

    @Test void forkCopiesThePastAndRecomputesAimWithoutChangingParentFiles() throws Exception {
        Path root = root(); var fixture = PlaytestFixtures.aimed(); var parent = new Run(root, fixture);
        PlaytestRuntimeTest.act(parent.session, "before", Input.NEUTRAL, 4);
        var saved = parent.record.checkpoint(parent.session); parent.record.flush(parent.session);
        PlaytestRuntimeTest.act(parent.session, "parent-future", Input.NEUTRAL, 20); parent.close();
        Map<String, String> before = hashes(parent.directory);
        var archive = new PlaytestReplay(root, parent.id);
        var checkpoint = archive.checkpoint(saved.id());
        try (var left = PlaytestSession.fork(checkpoint, Role.DIAGNOSTIC, fixture);
             var right = PlaytestSession.fork(checkpoint, Role.DIAGNOSTIC, fixture)) {
            assertEquals("REVIEW_CORRECTION", left.priorKnowledge());
            assertEquals(parent.session.history().get(4).player(), left.observe().player());
            assertEquals(Controller.PAUSED, left.observe().controller());
            assertNotEquals(checkpoint.protocol().scope(), left.checkpoint().protocol().scope());
            left.control(4, left.observe().controlEpoch(), Controller.AI); right.control(4, right.observe().controlEpoch(), Controller.AI);
            String childId = UUID.randomUUID().toString();
            var record = new PlaytestRecord(root.resolve(childId), left,
                    new PlaytestRecord.Parent(parent.id, saved.id(), 4, saved.sha256(), "REVIEW_CORRECTION"), PlaytestRecord.MAX_BYTES);
            PlaytestRuntimeTest.act(left, "left", new Input(0, -1, 0, false, 0, 0), 20);
            PlaytestRuntimeTest.act(right, "right", new Input(0, 1, 0, false, 0, 0), 20);
            var a = left.projection().members().stream().filter(m -> m.id().group() == 2).findFirst().orElseThrow();
            var b = right.projection().members().stream().filter(m -> m.id().group() == 2).findFirst().orElseThrow();
            assertTrue(a.direction().x() < 0); assertTrue(b.direction().x() > 0);
            left.close(); record.flush(left);
            assertEquals("VERIFIED", new PlaytestReplay(root, childId).verify(fixture).status());
        }
        assertEquals(before, hashes(parent.directory));
    }

    @Test void quotaExhaustionRetainsAnExplicitlyIncompleteReadablePrefix() throws Exception {
        Path root = root(); var fixture = PlaytestFixtures.escape(); String id = UUID.randomUUID().toString();
        try (var session = new PlaytestSession(PlaytestRuntimeTest.diagnostic(), fixture)) {
            var record = new PlaytestRecord(root.resolve(id), session, null, 128 * 1024);
            var frame = new Frame("image", session.observe().observationId(), 0, 1, session.observe().projectionRevision(), 10, 10, 70, "a".repeat(64));
            assertThrows(IOException.class, () -> record.capture(frame, new byte[200 * 1024]));
            session.incomplete("record-byte-budget"); record.flush(session);
            var archive = new PlaytestReplay(root, id);
            assertFalse(archive.manifest().get("completeReplay").getAsBoolean());
            assertEquals(0, archive.frame(0).get("tick").getAsInt());
            assertEquals("INCOMPLETE", archive.verify(fixture).status());
        }
    }

    @Test void legacyObservationRecordsRemainIdentifiedAndDoNotGainInventedProjection() throws Exception {
        Path root = root(); String id = UUID.randomUUID().toString(); Files.createDirectory(root.resolve(id));
        Files.writeString(root.resolve(id).resolve("manifest.json"), "{\"version\":1,\"recordingLevel\":\"M2_OBSERVATIONS\",\"completeReplay\":false}", StandardCharsets.UTF_8);
        var archive = new PlaytestReplay(root, id);
        assertEquals("INCOMPATIBLE", archive.verify().status());
        assertEquals("LEGACY_RECORDING", assertThrows(Failure.class, () -> archive.frame(0)).code());
        assertTrue(PlaytestJson.tree(archive.summary()).getAsJsonObject().get("legacyObservationOnly").getAsBoolean());
    }

    @Test void firstContactRunAcceptsItsFinalObservationAttachmentsBeforeClosing() throws Exception {
        Path root = root(); var d = PlaytestRuntimeTest.diagnostic();
        var scenario = new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(), d.motion(),
                d.evaluation(), d.role(), EndPolicy.FIRST_CONTACT, d.maxTicks(), d.obstacles());
        var fixture = PlaytestFixtures.stationary(new com.bitsson.gensokyou.danmaku.program.math.Vec3(1, 1, 14), false, false, 0, 1);
        try (var session = new PlaytestSession(scenario, fixture)) {
            String id = UUID.randomUUID().toString(); var record = new PlaytestRecord(root.resolve(id), session);
            PlaytestRuntimeTest.act(session, "touch", new Input(0, 1, 0, false, 0, 0), 10); record.flush(session);
            assertEquals(Status.FIRST_CONTACT, session.observe().status());
            byte[] png = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jp1sAAAAASUVORK5CYII=");
            var o = session.observe();
            var frame = new Frame("final-contact", o.observationId(), o.tick(), o.controlEpoch(),
                    o.projectionRevision(), 1, 1, 70, PlaytestEvidence.hash(png));
            session.confirm(frame); record.capture(frame, png);
            session.diagnosticAccess("inspect-final-contact"); record.flush(session);
            assertEquals("VERIFIED", new PlaytestReplay(root, id).verify(fixture).status());
            assertTrue(PlaytestJson.tree(new PlaytestReplay(root, id).image(frame.captureHash())).toString().contains(frame.captureHash()));
            session.close(); record.flush(session);
            var before = hashes(root.resolve(id));
            assertThrows(IOException.class, () -> record.request(java.util.Map.of("unexpected", true)));
            assertThrows(IOException.class, () -> record.capture(frame, png));
            assertEquals(before, hashes(root.resolve(id)));
        }
    }

    @Test void closingATickBudgetExhaustedRunPreservesItsIncompleteVerdict() throws Exception {
        Path root = root(); var d = PlaytestRuntimeTest.diagnostic();
        var scenario = new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(), d.motion(),
                d.evaluation(), d.role(), d.endPolicy(), 6, d.obstacles());
        var fixture = PlaytestFixtures.escape();
        try (var session = new PlaytestSession(scenario, fixture)) {
            String id = UUID.randomUUID().toString(); var record = new PlaytestRecord(root.resolve(id), session);
            PlaytestRuntimeTest.act(session, "budget", Input.NEUTRAL, 20);
            session.close(); record.flush(session);
            var archive = new PlaytestReplay(root, id);
            assertEquals(Status.INCOMPLETE, session.observe().status());
            assertFalse(archive.manifest().get("completeReplay").getAsBoolean());
            assertEquals("tick-budget", archive.manifest().getAsJsonObject("observation").get("reason").getAsString());
            assertEquals("INCOMPLETE", archive.verify(fixture).status());
        }
    }

    static Map<String, String> hashes(Path directory) throws IOException {
        var result = new TreeMap<String, String>();
        try (var paths = Files.walk(directory)) {
            for (Path p : paths.filter(Files::isRegularFile).toList()) result.put(directory.relativize(p).toString(), PlaytestEvidence.hash(Files.readAllBytes(p)));
        }
        return result;
    }
    private static void rewrite(Path directory, String file, byte[] data) throws IOException {
        Files.write(directory.resolve(file), data);
        Path path = directory.resolve("manifest.json"); var manifest = PlaytestJson.parseRecording(Files.readString(path, StandardCharsets.UTF_8));
        for (JsonElement element : manifest.getAsJsonObject("evidence").getAsJsonArray("files")) {
            var entry = element.getAsJsonObject();
            if (file.equals(entry.get("file").getAsString())) { entry.addProperty("sha256", PlaytestEvidence.hash(data)); entry.addProperty("bytes", data.length); }
        }
        Files.writeString(path, PlaytestJson.encode(manifest), StandardCharsets.UTF_8);
    }
}
