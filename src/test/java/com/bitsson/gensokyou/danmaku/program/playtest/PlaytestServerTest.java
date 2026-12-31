package com.bitsson.gensokyou.danmaku.program.playtest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestServerTest {
    private static final String ORIGIN = "http://127.0.0.1:8787";
    private static final String CREATE = "{\"version\":1,\"owner\":\"rumia\",\"card\":1,\"evaluation\":\"diagnostic-v1\"}";

    static final class Running implements AutoCloseable {
        final Path output;
        final PlaytestServer server;
        final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        Running() throws Exception {
            output = Path.of("build/agent-temp/danmaku-playtest/tests", UUID.randomUUID().toString());
            server = new PlaytestServer(0, ORIGIN, output);
        }
        HttpResponse<String> call(String method, String path, String body, boolean auth, String origin) throws Exception {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + PlaytestServer.API + path))
                    .timeout(Duration.ofSeconds(15));
            if (origin != null) request.header("Origin", origin);
            if (auth) request.header("X-Playtest-Token", server.capability());
            if (body != null) request.header("Content-Type", "application/json");
            request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
        JsonObject create() throws Exception {
            var response = call("POST", "/sessions", CREATE, true, ORIGIN);
            assertEquals(201, response.statusCode(), response.body());
            return JsonParser.parseString(response.body()).getAsJsonObject();
        }
        @Override public void close() { client.close(); server.close(); }
    }

    @Test void realHttpCreateStepRetryObserveProjectionAndClose() throws Exception {
        try (var run = new Running()) {
            var created = run.create();
            String id = created.get("sessionId").getAsString();
            var o = created.getAsJsonObject("result");
            String request = PlaytestJson.encode(Map.of("requestId", "one", "observationId", o.get("observationId").getAsString(),
                    "expectedTick", 0, "controlEpoch", 1, "holdTicks", 4, "input", Map.of("right", 1)));
            var step = run.call("POST", "/sessions/" + id + "/step", request, true, ORIGIN);
            assertEquals(200, step.statusCode(), step.body());
            assertEquals(step.body(), run.call("POST", "/sessions/" + id + "/step", request, true, ORIGIN).body());
            var observation = run.call("GET", "/sessions/" + id + "/observation", null, true, ORIGIN);
            assertEquals(4, JsonParser.parseString(observation.body()).getAsJsonObject().getAsJsonObject("result").get("tick").getAsLong());
            var projection = run.call("GET", "/sessions/" + id + "/projection", null, true, ORIGIN);
            assertEquals(200, projection.statusCode(), projection.body());
            assertEquals(4, JsonParser.parseString(projection.body()).getAsJsonObject().get("authorityTick").getAsLong());
            assertEquals(200, run.call("DELETE", "/sessions/" + id, null, true, ORIGIN).statusCode());
            assertEquals(404, run.call("GET", "/sessions/" + id + "/observation", null, true, ORIGIN).statusCode());
            String manifest = Files.readString(run.output.resolve(id).resolve("manifest.json"));
            assertFalse(manifest.contains(run.server.capability()));
            assertTrue(JsonParser.parseString(manifest).getAsJsonObject().get("completeReplay").getAsBoolean());
            assertEquals(5, Files.readAllLines(run.output.resolve(id).resolve("boundaries.jsonl")).size());
        }
    }

    @Test void authOriginBodyQuotaAndUnknownFieldsAreRejectedBeforeMutating() throws Exception {
        try (var run = new Running()) {
            assertEquals(401, run.call("POST", "/sessions", CREATE, false, ORIGIN).statusCode());
            assertEquals(403, run.call("POST", "/sessions", CREATE, true, "https://example.com").statusCode());
            assertEquals(413, run.call("POST", "/sessions", " ".repeat(PlaytestServer.MAX_BODY + 1), true, ORIGIN).statusCode());
            assertEquals(400, run.call("POST", "/sessions", CREATE.replace("}", ",\"output\":\"../../escape\"}"), true, ORIGIN).statusCode());
            assertEquals(400, run.call("POST", "/sessions", CREATE.replace("rumia", "not_registered"), true, ORIGIN).statusCode());
            assertEquals(400, run.call("POST", "/sessions", CREATE.replace("}", ",\"role\":\"UNKNOWN\"}"), true, ORIGIN).statusCode());
            try (var files = Files.list(run.output)) { assertEquals(0, files.count()); }
        }
    }

    @Test void staleActionReturnsCurrentObservationAndNeverAdvances() throws Exception {
        try (var run = new Running()) {
            String id = run.create().get("sessionId").getAsString();
            var response = run.call("POST", "/sessions/" + id + "/step", PlaytestJson.encode(Map.of(
                    "requestId", "stale", "observationId", "other-session:1:0", "expectedTick", 0,
                    "controlEpoch", 1, "holdTicks", 4, "input", Map.of())), true, ORIGIN);
            assertEquals(409, response.statusCode(), response.body());
            assertEquals(0, JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonObject("current").get("tick").getAsLong());
        }
    }

    @Test void sessionBudgetReleasesAfterClose() throws Exception {
        try (var run = new Running()) {
            String first = "";
            for (int i = 0; i < PlaytestServer.MAX_SESSIONS; i++) {
                String id = run.create().get("sessionId").getAsString();
                if (i == 0) first = id;
            }
            assertEquals(429, run.call("POST", "/sessions", CREATE, true, ORIGIN).statusCode());
            assertEquals(200, run.call("DELETE", "/sessions/" + first, null, true, ORIGIN).statusCode());
            run.create();
        }
    }

    @Test void hostileHostAndEncodedPathAreRejected() throws Exception {
        try (var run = new Running(); var socket = new java.net.Socket("127.0.0.1", run.server.port())) {
            socket.setSoTimeout(5000);
            socket.getOutputStream().write(("GET " + PlaytestServer.API + "/capabilities HTTP/1.1\r\n"
                    + "Host: evil.example\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            String response = new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(response.startsWith("HTTP/1.1 403"));
            assertEquals(400, run.call("GET", "/sessions/%2e%2e", null, true, ORIGIN).statusCode());
        }
    }

    @Test void capabilitiesDescribeActualPhaseWithoutLeakingCapability() throws Exception {
        try (var run = new Running()) {
            var response = run.call("GET", "/capabilities", null, false, ORIGIN);
            assertEquals(200, response.statusCode(), response.body());
            var data = JsonParser.parseString(response.body()).getAsJsonObject();
            assertEquals("M4_SYNTHETIC", data.get("phase").getAsString());
            assertTrue(data.get("visualObservationBridge").getAsBoolean());
            assertFalse(response.body().contains(run.server.capability()));
            Path pilot = Path.of("build/agent-temp/danmaku-playtest/m0/pilot.json");
            Files.createDirectories(pilot.getParent());
            Files.writeString(pilot, PlaytestJson.encode(Map.of("scenario", Scenario.standard("rumia", 1),
                    "programHash", Scenario.standard("rumia", 1).formalCard().program().definition().hash(),
                    "runtimeVersion", RUNTIME_VERSION)) + "\n", StandardCharsets.UTF_8);
        }
    }

    @Test void concurrentActionsFromOneObservationOnlyAdvanceOnce() throws Exception {
        try (var run = new Running()) {
            var created = run.create();
            String id = created.get("sessionId").getAsString();
            String observed = created.getAsJsonObject("result").get("observationId").getAsString();
            var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
            try {
                var futures = java.util.stream.IntStream.range(0, 2).mapToObj(index -> pool.submit(() ->
                        run.call("POST", "/sessions/" + id + "/step", PlaytestJson.encode(Map.of(
                                "requestId", "race-" + index, "observationId", observed, "expectedTick", 0,
                                "controlEpoch", 1, "input", Map.of(), "holdTicks", 4)), true, ORIGIN).statusCode())).toList();
                var codes = new java.util.ArrayList<Integer>();
                for (var result : futures) codes.add(result.get());
                codes.sort(Integer::compareTo);
                assertEquals(java.util.List.of(200, 409), codes);
                var response = run.call("GET", "/sessions/" + id + "/observation", null, true, ORIGIN);
                assertEquals(4, JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonObject("result").get("tick").getAsLong());
            } finally { pool.shutdownNow(); }
        }
    }

    @Test void restartedServiceRejectsThePreviousCapabilityAndIdentity() throws Exception {
        String oldToken;
        String oldId;
        try (var first = new Running()) {
            oldToken = first.server.capability();
            oldId = first.create().get("sessionId").getAsString();
        }
        try (var second = new Running()) {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + second.server.port() + PlaytestServer.API + "/sessions/" + oldId + "/observation"))
                    .header("X-Playtest-Token", oldToken).GET().build();
            assertEquals(401, second.client.send(request, HttpResponse.BodyHandlers.ofString()).statusCode());
            assertEquals(404, second.call("GET", "/sessions/" + oldId + "/observation", null, true, ORIGIN).statusCode());
        }
    }

    @Test void visualHttpSurfaceRequiresAConfirmedFrameAndCannotReadDiagnostics() throws Exception {
        try (var run=new Running()) {
            String create="{\"version\":1,\"owner\":\"rumia\",\"card\":1,\"role\":\"PLAYER_VIEW\",\"priorKnowledge\":\"FAMILIAR_SCORE\"}";
            var created=JsonParser.parseString(run.call("POST","/sessions",create,true,ORIGIN).body()).getAsJsonObject();
            String id=created.get("sessionId").getAsString(),path="/sessions/"+id;
            var o=created.getAsJsonObject("result");
            assertFalse(o.has("liveMembers"));assertFalse(o.has("aabb"));
            var rejected=run.call("GET",path+"/projection",null,true,ORIGIN);
            assertEquals(400,rejected.statusCode());assertFalse(rejected.body().contains("members"));
            assertEquals(200,run.call("GET",path+"/render",null,true,ORIGIN).statusCode());
            var action=new java.util.LinkedHashMap<String,Object>(Map.of("requestId","visual","observationId",o.get("observationId").getAsString(),
                    "expectedTick",0,"controlEpoch",1,"input",Map.of(),"holdTicks",4));
            assertEquals(400,run.call("POST",path+"/step",PlaytestJson.encode(action),true,ORIGIN).statusCode());
            String frame=PlaytestJson.encode(Map.of("frameId","captured","observationId",o.get("observationId").getAsString(),
                    "expectedTick",0,"controlEpoch",1,"projectionRevision",o.get("projectionRevision").getAsLong(),
                    "width",960,"height",540,"fov",70,"captureHash","a".repeat(64)));
            assertEquals(200,run.call("POST",path+"/frame",frame,true,ORIGIN).statusCode());
            action.put("frameId","captured");
            var advanced=run.call("POST",path+"/step",PlaytestJson.encode(action),true,ORIGIN);
            assertEquals(200,advanced.statusCode(),advanced.body());
            var result=JsonParser.parseString(advanced.body()).getAsJsonObject().getAsJsonObject("result");
            assertEquals(8,result.getAsJsonObject("observation").get("tick").getAsInt());
            assertFalse(result.has("events"));
            assertEquals(409,run.call("POST",path+"/frame",frame,true,ORIGIN).statusCode());
            run.call("DELETE",path,null,true,ORIGIN);
            String manifest=Files.readString(run.output.resolve(id).resolve("manifest.json"));
            assertTrue(manifest.contains("FAMILIAR_SCORE"));assertTrue(manifest.contains("M3_REPLAY"));
            assertTrue(Files.readString(run.output.resolve(id).resolve("provenance.jsonl")).contains("CAPTURED_FRAME"));
        }
    }

    @Test void onlyTheCurrentMatchingPngCanBeAttachedInsideTheRun() throws Exception {
        try (var run=new Running()) {
            var created=run.create();String id=created.get("sessionId").getAsString(),path="/sessions/"+id;
            var o=created.getAsJsonObject("result");
            var bytes=new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(1,1,java.awt.image.BufferedImage.TYPE_INT_ARGB),"png",bytes);
            byte[] png=bytes.toByteArray();
            String hash=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(png));
            var frame=new Frame("png",o.get("observationId").getAsString(),0,1,o.get("projectionRevision").getAsLong(),1,1,70,hash);
            assertEquals(200,run.call("POST",path+"/frame",PlaytestJson.encode(frame),true,ORIGIN).statusCode());
            var attachment=new java.util.LinkedHashMap<String,Object>(Map.of("frameId","png","captureHash",hash,
                    "png","data:image/png;base64,"+java.util.Base64.getEncoder().encodeToString(png)));
            attachment.put("output","../../outside");
            assertEquals(400,run.call("POST",path+"/capture",PlaytestJson.encode(attachment),true,ORIGIN).statusCode());
            attachment.remove("output");
            assertEquals(200,run.call("POST",path+"/capture",PlaytestJson.encode(attachment),true,ORIGIN).statusCode());
            assertArrayEquals(png,Files.readAllBytes(run.output.resolve(id).resolve("captures/"+hash+".png")));
            attachment.put("png","data:image/png;base64,"+java.util.Base64.getEncoder().encodeToString(new byte[33]));
            assertEquals(400,run.call("POST",path+"/capture",PlaytestJson.encode(attachment),true,ORIGIN).statusCode());
            assertEquals(0,JsonParser.parseString(run.call("GET",path+"/observation",null,true,ORIGIN).body()).getAsJsonObject().getAsJsonObject("result").get("tick").getAsInt());
        }
    }
}
