package com.bitsson.gensokyou.danmaku.program.playtest;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestStrategyApiTest {
    private static JsonObject json(String value) { return PlaytestJson.parseRecording(value); }
    @Test void adviceIsBoundToTheCurrentObservationAndUsesTheOrdinaryDelayedStep() throws Exception {
        try (var run = new PlaytestServerTest.Running()) {
            var created = json(run.call("POST", "/sessions", "{\"version\":1,\"owner\":\"rumia\",\"card\":1,\"role\":\"DIAGNOSTIC\"}", true, null).body());
            String id = created.get("sessionId").getAsString(); var o = created.getAsJsonObject("result");
            var request = Map.of("expectedTick", 0, "controlEpoch", 1, "observationId", o.get("observationId").getAsString(),
                    "strategy", Map.of("version", 1, "kind", "straight", "heading", -90));
            assertEquals(401, run.call("POST", "/sessions/" + id + "/advice", PlaytestJson.encode(request), false, null).statusCode());
            var response = run.call("POST", "/sessions/" + id + "/advice", PlaytestJson.encode(request), true, null);
            assertEquals(200, response.statusCode(), response.body());
            assertEquals(response.body(), run.call("POST", "/sessions/" + id + "/advice", PlaytestJson.encode(request), true, null).body());
            assertEquals(o, json(run.call("GET", "/sessions/" + id + "/observation", null, true, null).body()).get("result"));
            var decision = json(response.body()).getAsJsonObject("result");
            var action = Map.of("requestId", "reference", "expectedTick", 0, "controlEpoch", 1,
                    "observationId", o.get("observationId").getAsString(), "input", decision.get("input"), "holdTicks", decision.get("holdTicks"));
            var stepped = run.call("POST", "/sessions/" + id + "/step", PlaytestJson.encode(action), true, null);
            assertEquals(200, stepped.statusCode(), stepped.body());
            var result = json(stepped.body()).getAsJsonObject("result");
            assertEquals(5, result.get("inputEffectiveTick").getAsInt());
            assertEquals(8, result.getAsJsonObject("observation").get("tick").getAsInt());
            assertEquals(409, run.call("POST", "/sessions/" + id + "/advice", PlaytestJson.encode(request), true, null).statusCode());
            assertEquals(200, run.call("DELETE", "/sessions/" + id, null, true, null).statusCode());
            assertTrue(Files.readString(run.output.resolve(id).resolve("provenance.jsonl")).contains("candidateScores"));
            assertEquals("VERIFIED", new PlaytestReplay(run.output, id).verify().status());
        }
    }

    @Test void playerRoleRequiresACapturedCurrentFrameAndRejectsExtraStrategyFields() throws Exception {
        try (var run = new PlaytestServerTest.Running()) {
            var created = json(run.call("POST", "/sessions", "{\"version\":1,\"owner\":\"rumia\",\"card\":1,\"role\":\"PLAYER_VIEW\"}", true, null).body());
            String id = created.get("sessionId").getAsString(); var o = created.getAsJsonObject("result");
            var request = Map.of("expectedTick", 0, "controlEpoch", 1, "observationId", o.get("observationId").getAsString(),
                    "strategy", Map.of("version", 1, "kind", "stationary"));
            var rejected = run.call("POST", "/sessions/" + id + "/advice", PlaytestJson.encode(request), true, null);
            assertEquals(400, rejected.statusCode());
            assertEquals("FRAME_REQUIRED", json(rejected.body()).getAsJsonObject("error").get("code").getAsString());
            var invalid = json(PlaytestJson.encode(request)); invalid.getAsJsonObject("strategy").addProperty("teleport", true);
            assertEquals(400, run.call("POST", "/sessions/" + id + "/advice", PlaytestJson.encode(invalid), true, null).statusCode());
            assertEquals(0, json(run.call("GET", "/sessions/" + id + "/observation", null, true, null).body()).getAsJsonObject("result").get("tick").getAsInt());
        }
    }

    @Test void personalDiagnosticAdviceRecordsItsReviewedMappingAndSourceCountersWithoutAdvancing() throws Exception {
        try (var run = new PlaytestServerTest.Running()) {
            var created = json(run.call("POST", "/sessions", "{\"version\":1,\"owner\":\"rumia\",\"card\":1,\"role\":\"DIAGNOSTIC\"}", true, null).body());
            String id = created.get("sessionId").getAsString(); var o = created.getAsJsonObject("result");
            var request = Map.of("expectedTick", 0, "controlEpoch", 1, "observationId", o.get("observationId").getAsString(),
                    "strategy", Map.of("version", 1, "kind", "personal_only"));
            var response = run.call("POST", "/sessions/" + id + "/advice", PlaytestJson.encode(request), true, null);
            assertEquals(200, response.statusCode(), response.body());
            assertEquals("DIAGNOSTIC_REVIEWED_PERSONAL_CURRENT_V1", json(response.body()).getAsJsonObject("result").get("scope").getAsString());
            assertEquals(o, json(run.call("GET", "/sessions/" + id + "/observation", null, true, null).body()).get("result"));
            run.call("DELETE", "/sessions/" + id, null, true, null);
            String provenance = Files.readString(run.output.resolve(id).resolve("provenance.jsonl"));
            assertTrue(provenance.contains("sourceMappingHash")); assertTrue(provenance.contains("candidates"));
            var replay = new PlaytestReplay(run.output, id);
            assertTrue(replay.frame(0).getAsJsonObject("boundary").has("sources"));
            assertEquals("VERIFIED", replay.verify().status());
        }
    }
}
