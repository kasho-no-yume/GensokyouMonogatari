package com.bitsson.gensokyou.danmaku.program.playtest;

import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.net.URI;
import java.net.http.*;
import java.nio.file.Files;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestArchiveApiTest {
    private static JsonObject json(String value) { return JsonParser.parseString(value).getAsJsonObject(); }
    @Test void sessionChurnIsIsolatedAndShutdownSealsBothLiveAndVerifyingPrefixes() throws Exception {
        var run = new PlaytestServerTest.Running();
        String live;
        try (run) {
            var created = run.create(); live = created.get("sessionId").getAsString();
            var o = created.getAsJsonObject("result");
            String previous = null;
            for (int i = 0; i < 9; i++) {
                var next = run.create(); previous = next.get("sessionId").getAsString();
                var action = Map.of("requestId", "same-id", "expectedTick", 0, "controlEpoch", 1,
                        "observationId", next.getAsJsonObject("result").get("observationId"), "input", Map.of("right", 1), "holdTicks", 12);
                assertEquals(409, run.call("POST", "/sessions/"+live+"/step", PlaytestJson.encode(action), true, null).statusCode());
                assertEquals(200, run.call("POST", "/sessions/"+previous+"/step", PlaytestJson.encode(action), true, null).statusCode());
                assertEquals(200, run.call("DELETE", "/sessions/"+previous, null, true, null).statusCode());
                assertEquals(1, run.server.residentSessions());
                assertEquals(o, json(run.call("GET", "/sessions/"+live+"/observation", null, true, null).body()).get("result"));
            }
            assertEquals(200, archive(run, "POST", "/recordings/"+previous+"/verify", "{}").statusCode());
            assertEquals(1, run.server.verificationJobs());
        }
        assertEquals(0, run.server.residentSessions()); assertEquals(0, run.server.verificationJobs());
        var archive = new PlaytestReplay(run.output, live); var manifest = archive.manifest();
        assertEquals("service-stopped", manifest.getAsJsonObject("observation").get("reason").getAsString());
        assertTrue(manifest.getAsJsonObject("evidence").get("sealed").getAsBoolean());
        assertFalse(manifest.get("completeReplay").getAsBoolean());
        assertEquals("INCOMPLETE", archive.verify().status());
    }
    private static HttpResponse<String> archive(PlaytestServerTest.Running run, String method, String path, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + run.server.port() + PlaytestServer.API + path))
                .header("X-Playtest-Token", run.server.capability()).header("X-Playtest-Role", "DIAGNOSTIC")
                .header("Origin", "http://127.0.0.1:8787");
        if (body != null) request.header("Content-Type", "application/json");
        return run.client.send(request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }
    private static JsonObject verify(PlaytestServerTest.Running run, String id) throws Exception {
        var response = archive(run, "POST", "/recordings/" + id + "/verify", "{}");
        assertEquals(200, response.statusCode(), response.body());
        var result = json(response.body()).getAsJsonObject("result");
        while (!result.get("done").getAsBoolean()) {
            response = archive(run, "POST", "/recordings/" + id + "/verification/" + result.get("verificationId").getAsString(),
                    PlaytestJson.encode(Map.of("expectedVerifiedTicks", result.get("verifiedTicks").getAsLong())));
            assertEquals(200, response.statusCode(), response.body()); result = json(response.body()).getAsJsonObject("result");
        }
        return result;
    }

    @Test void closedRunSupportsReadOnlyReplayVerificationAndAnIndependentFork() throws Exception {
        try (var run = new PlaytestServerTest.Running()) {
            var created = run.create(); String id = created.get("sessionId").getAsString();
            var o = created.getAsJsonObject("result");
            var step = Map.of("requestId", "original", "expectedTick", 0, "controlEpoch", 1,
                    "observationId", o.get("observationId").getAsString(), "input", Map.of(), "holdTicks", 8);
            assertEquals(200, run.call("POST", "/sessions/" + id + "/step", PlaytestJson.encode(step), true, null).statusCode());
            var saved = run.call("POST", "/sessions/" + id + "/checkpoint", "{\"expectedTick\":8,\"controlEpoch\":1}", true, null);
            assertEquals(200, saved.statusCode(), saved.body());
            String checkpoint = json(saved.body()).getAsJsonObject("result").get("id").getAsString();
            assertEquals(200, run.call("DELETE", "/sessions/" + id, null, true, null).statusCode());
            var before = PlaytestRecordingTest.hashes(run.output.resolve(id));
            assertEquals(400, run.call("GET", "/recordings/" + id + "/manifest", null, true, null).statusCode());
            var summary = archive(run, "GET", "/recordings/" + id + "/manifest", null);
            assertEquals(200, summary.statusCode(), summary.body());
            assertEquals("DIAGNOSTIC", json(summary.body()).get("viewRole").getAsString());
            assertTrue(json(summary.body()).getAsJsonObject("result").getAsJsonObject("manifest").get("completeReplay").getAsBoolean());
            var frame = archive(run, "GET", "/recordings/" + id + "/frames/8", null);
            assertEquals(200, frame.statusCode(), frame.body());
            assertEquals(8, json(frame.body()).getAsJsonObject("result").get("tick").getAsInt());
            assertEquals("VERIFIED", verify(run, id).get("status").getAsString());
            var fork = archive(run, "POST", "/recordings/" + id + "/fork", PlaytestJson.encode(Map.of("checkpoint", checkpoint, "role", "DIAGNOSTIC")));
            assertEquals(201, fork.statusCode(), fork.body());
            var child = json(fork.body()); String childId = child.get("sessionId").getAsString();
            var observation = child.getAsJsonObject("result");
            assertEquals("PAUSED", observation.get("controller").getAsString());
            assertEquals("REVIEW_CORRECTION", observation.get("priorKnowledge").getAsString());
            var control = run.call("POST", "/sessions/" + childId + "/control", PlaytestJson.encode(Map.of("expectedTick", 8,
                    "controlEpoch", observation.get("controlEpoch").getAsLong(), "controller", "AI")), true, null);
            var current = json(control.body()).getAsJsonObject("result");
            var action = Map.of("requestId", "child", "expectedTick", 8, "controlEpoch", current.get("controlEpoch").getAsLong(),
                    "observationId", current.get("observationId").getAsString(), "input", Map.of("right", 1), "holdTicks", 8);
            assertEquals(200, run.call("POST", "/sessions/" + childId + "/step", PlaytestJson.encode(action), true, null).statusCode());
            run.call("DELETE", "/sessions/" + childId, null, true, null);
            assertEquals(before, PlaytestRecordingTest.hashes(run.output.resolve(id)));
            assertEquals("VERIFIED", verify(run, childId).get("status").getAsString());
            var childManifest = json(archive(run, "GET", "/recordings/" + childId + "/manifest", null).body())
                    .getAsJsonObject("result").getAsJsonObject("manifest");
            var parent = childManifest.getAsJsonObject("evidence").getAsJsonObject("parent");
            assertEquals(id, parent.get("run").getAsString());
            assertEquals(checkpoint, parent.get("checkpoint").getAsString());
            assertEquals(8, parent.get("tick").getAsInt());
            assertEquals("REVIEW_CORRECTION", parent.get("priorKnowledge").getAsString());
            assertEquals("REVIEW_CORRECTION", childManifest.get("priorKnowledge").getAsString());
            assertEquals(404, run.call("POST", "/sessions/" + id + "/step", PlaytestJson.encode(step), true, null).statusCode());
            assertEquals(before, PlaytestRecordingTest.hashes(run.output.resolve(id)));
            assertTrue(Files.readString(run.output.resolve("access.jsonl")).contains("REVIEW_CORRECTION"));
        }
    }

    @Test void verificationBatchesAreBoundedIdempotentReadOnlyAndCancellable() throws Exception {
        try (var run = new PlaytestServerTest.Running()) {
            var created = run.create(); String id = created.get("sessionId").getAsString();
            String observation = created.getAsJsonObject("result").get("observationId").getAsString();
            run.call("POST", "/sessions/" + id + "/step", PlaytestJson.encode(Map.of("requestId", "twenty", "observationId", observation,
                    "expectedTick", 0, "controlEpoch", 1, "input", Map.of(), "holdTicks", 20)), true, null);
            run.call("DELETE", "/sessions/" + id, null, true, null);
            var started = json(archive(run, "POST", "/recordings/" + id + "/verify", "{}").body()).getAsJsonObject("result");
            assertEquals(8, started.get("verifiedTicks").getAsInt()); assertFalse(started.get("done").getAsBoolean());
            String path = "/recordings/" + id + "/verification/" + started.get("verificationId").getAsString();
            assertEquals(8, json(archive(run, "GET", path, null).body()).getAsJsonObject("result").get("verifiedTicks").getAsInt());
            String request = "{\"expectedVerifiedTicks\":8}";
            String advanced = archive(run, "POST", path, request).body();
            assertEquals(16, json(advanced).getAsJsonObject("result").get("verifiedTicks").getAsInt());
            assertEquals(advanced, archive(run, "POST", path, request).body());
            assertEquals(409, archive(run, "POST", path, "{\"expectedVerifiedTicks\":0}").statusCode());
            var cancelled = archive(run, "DELETE", path, null);
            assertEquals("CANCELLED", json(cancelled.body()).getAsJsonObject("result").get("status").getAsString());
            assertEquals(404, archive(run, "GET", path, null).statusCode());
            assertEquals("VERIFIED", verify(run, id).get("status").getAsString());
        }
    }

    @Test void verificationJobsAreQuotaBoundedAndIdleJobsReleaseTheirState() throws Exception {
        try (var run = new PlaytestServerTest.Running()) {
            var created = run.create(); String id = created.get("sessionId").getAsString();
            String observation = created.getAsJsonObject("result").get("observationId").getAsString();
            run.call("POST", "/sessions/" + id + "/step", PlaytestJson.encode(Map.of("requestId", "twenty", "observationId", observation,
                    "expectedTick", 0, "controlEpoch", 1, "input", Map.of(), "holdTicks", 20)), true, null);
            run.call("DELETE", "/sessions/" + id, null, true, null);
            var started = json(archive(run, "POST", "/recordings/" + id + "/verify", "{}").body()).getAsJsonObject("result");
            assertEquals(200, archive(run, "POST", "/recordings/" + id + "/verify", "{}").statusCode());
            assertEquals(429, archive(run, "POST", "/recordings/" + id + "/verify", "{}").statusCode());
            run.server.expireVerifications(System.nanoTime() + java.util.concurrent.TimeUnit.MINUTES.toNanos(3));
            assertEquals(404, archive(run, "GET", "/recordings/" + id + "/verification/" + started.get("verificationId").getAsString(), null).statusCode());
            assertEquals("VERIFIED", verify(run, id).get("status").getAsString());
        }
    }

    @Test void archivedMutationBodiesAndPathsRemainBoundedAndAuthenticated() throws Exception {
        try (var run = new PlaytestServerTest.Running()) {
            String id = run.create().get("sessionId").getAsString();
            assertEquals(401, run.call("POST", "/recordings/" + id + "/fork", "{}", false, null).statusCode());
            assertEquals(400, archive(run, "POST", "/recordings/" + id + "/fork", "{\"checkpoint\":\"../outside\",\"output\":\"elsewhere\"}").statusCode());
            assertEquals(400, archive(run, "GET", "/recordings/" + id + "/frames/9999999", null).statusCode());
            assertEquals(400, archive(run, "POST", "/recordings/" + id + "/verify", "{\"future\":true}").statusCode());
            assertEquals(200, run.call("GET", "/sessions/" + id + "/observation", null, true, null).statusCode());
        }
    }

    @Test void contactInvestigationIsAnExplicitReadOnlyDiagnosticJoinForClosedFormalRuns() throws Exception {
        try (var run = new PlaytestServerTest.Running()) {
            var created = run.create(); String id = created.get("sessionId").getAsString(); var o = created.getAsJsonObject("result");
            for (int i = 0; i < 6; i++) {
                var response = run.call("POST", "/sessions/" + id + "/step", PlaytestJson.encode(Map.of("requestId", "neutral" + i,
                        "expectedTick", o.get("tick").getAsLong(), "controlEpoch", o.get("controlEpoch").getAsLong(),
                        "observationId", o.get("observationId").getAsString(), "input", Map.of(), "holdTicks", 20)), true, null);
                assertEquals(200, response.statusCode(), response.body());
                o = json(response.body()).getAsJsonObject("result").getAsJsonObject("observation");
            }
            run.call("DELETE", "/sessions/" + id, null, true, null);
            var before = PlaytestRecordingTest.hashes(run.output.resolve(id));
            assertEquals(400, run.call("GET", "/recordings/" + id + "/contacts", null, true, null).statusCode());
            var page = archive(run, "GET", "/recordings/" + id + "/contacts/0", null);
            assertEquals(200, page.statusCode(), page.body());
            var events = json(page.body()).getAsJsonObject("result").getAsJsonArray("events"); assertFalse(events.isEmpty());
            String event = events.get(0).getAsJsonObject().get("id").getAsString();
            var response = archive(run, "GET", "/recordings/" + id + "/contact/" + event, null);
            assertEquals(200, response.statusCode(), response.body());
            var detail = json(response.body()).getAsJsonObject("result");
            assertEquals(event, detail.getAsJsonObject("event").get("id").getAsString());
            assertEquals("MATCHED_RECORDED_MAPPING", detail.getAsJsonObject("source").get("status").getAsString());
            assertFalse(detail.getAsJsonArray("inputs").isEmpty());
            assertEquals(400, archive(run, "GET", "/recordings/" + id + "/contact/c99999-0", null).statusCode());
            assertEquals(400, archive(run, "GET", "/recordings/" + id + "/contacts/9999999", null).statusCode());
            assertEquals(before, PlaytestRecordingTest.hashes(run.output.resolve(id)));
        }
    }
}
