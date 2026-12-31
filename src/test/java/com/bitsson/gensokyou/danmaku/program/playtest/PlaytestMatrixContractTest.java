package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.ClockAnchors;
import com.bitsson.gensokyou.danmaku.program.ProgramBudgetReport;
import com.bitsson.gensokyou.danmaku.program.author.StandardProgramOperations;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestMatrixContractTest {
    @Test void frozenWindowCoversThreeFormalCyclesAndTheConservativeDescendantTail() throws Exception {
        var config = PlaytestJson.parseRecording(Files.readString(Path.of("tools/data/danmaku_playtest_matrix.json"), StandardCharsets.UTF_8));
        var pilot = config.getAsJsonObject("pilot");
        var s = Scenario.standard(pilot.get("owner").getAsString(), pilot.get("card").getAsInt());
        var card = s.formalCard(); var definition = card.program().definition();
        assertEquals(pilot.get("programHash").getAsString(), definition.hash());
        var nominal = ProgramBudgetReport.inspect(definition, StandardProgramOperations.registry(),
                new ClockAnchors(0, 0, null, null), 0, card.cycleTicks(), 10000);
        long tail = definition.bounds().maxLifetimeTicks();
        assertTrue(nominal.batches().stream().allMatch(b -> b.endExclusive() - b.birthTick() <= tail));
        var windows = config.getAsJsonObject("windows");
        assertTrue(windows.get("standardTicks").getAsLong() >= windows.get("minimumCycles").getAsInt() * card.cycleTicks() + tail);
        assertTrue(windows.get("smokeTicks").getAsLong() < card.cycleTicks());
        assertEquals(.35, PlaytestCollision.NEAR_MISS_BAND); assertEquals(1, PlaytestEvaluation.EPISODE_GAP);
        Path contexts = Path.of("build/agent-temp/danmaku-playtest/m3/matrix-20261230/native-contexts");
        Files.createDirectories(contexts);
        Files.writeString(contexts.resolve(UUID.randomUUID() + ".json"), PlaytestJson.encode(PlaytestServer.capabilities()) + "\n", StandardCharsets.UTF_8);
    }

    @Test void matrixBindingIsProvenanceAndDoesNotChangeAuthorityOrEffectiveInputs() {
        var s = Scenario.standard("rumia", 1); var fixture = PlaytestFixtures.aimed();
        try (var plain = new PlaytestSession(s, fixture); var bound = new PlaytestSession(s, fixture)) {
            var binding = new PlaytestMatrixBinding(1, UUID.randomUUID().toString(), "a".repeat(64), "b".repeat(64),
                    "c".repeat(64), "standard-primary-orbit", "STANDARD", 720);
            bound.bindMatrix(binding);
            assertEquals(0, bound.observe().tick()); assertEquals(plain.stateDigest(), bound.stateDigest());
            assertTrue(PlaytestJson.encode(bound.checkpoint().protocol()).contains("MATRIX_CASE"));
            for (int i = 0; i < 3; i++) {
                PlaytestRuntimeTest.act(plain, "same-" + i, new Input(0, .5, 0, false, 0, 0), 4);
                PlaytestRuntimeTest.act(bound, "same-" + i, new Input(0, .5, 0, false, 0, 0), 4);
                assertEquals(plain.stateDigest(), bound.stateDigest());
            }
            assertEquals("INVALID_MATRIX_BINDING", assertThrows(Failure.class, () -> bound.bindMatrix(binding)).code());
        }
    }

    @Test void invalidMatrixMetadataIsRejectedBeforeARecordingIsCreatedAndValidBindingIsArchived() throws Exception {
        try (var run = new PlaytestServerTest.Running()) {
            var request = PlaytestJson.parse("{\"version\":1,\"owner\":\"rumia\",\"card\":1,\"role\":\"DIAGNOSTIC\"}");
            var binding = PlaytestJson.tree(new PlaytestMatrixBinding(1, UUID.randomUUID().toString(), "a".repeat(64), "b".repeat(64),
                    "c".repeat(64), "smoke-smoke-stationary", "SMOKE", 128)).getAsJsonObject();
            binding.addProperty("position", 100); request.add("matrix", binding);
            var invalid = run.call("POST", "/sessions", PlaytestJson.encode(request), true, null);
            assertEquals(400, invalid.statusCode());
            try (var files = Files.list(run.output)) { assertEquals(0, files.count()); }
            binding.remove("position");
            var response = run.call("POST", "/sessions", PlaytestJson.encode(request), true, null);
            assertEquals(201, response.statusCode(), response.body());
            var created = PlaytestJson.parseRecording(response.body()); String id = created.get("sessionId").getAsString();
            assertEquals(0, created.getAsJsonObject("result").get("tick").getAsInt());
            run.call("DELETE", "/sessions/" + id, null, true, null);
            var archive = new PlaytestReplay(run.output, id);
            assertTrue(Files.readString(run.output.resolve(id).resolve("provenance.jsonl"), StandardCharsets.UTF_8).contains("MATRIX_CASE"));
            assertEquals("VERIFIED", archive.verify().status());
        }
    }
}
