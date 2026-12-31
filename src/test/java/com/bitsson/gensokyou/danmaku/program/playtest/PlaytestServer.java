package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.content.BossProgramCards;
import com.bitsson.gensokyou.danmaku.program.gameplay.BossProgramSettings;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Explicitly launched loopback-only development endpoint; never installed in a game world. */
public final class PlaytestServer implements AutoCloseable {
    public static final String API = "/api/playtest/v1";
    public static final int MAX_SESSIONS = 4;
    public static final int MAX_BODY = 65536;
    public static final int MAX_CAPTURE_BODY = 4 * 1024 * 1024;
    private static final long IDLE_NANOS = TimeUnit.MINUTES.toNanos(30);
    private static final long HUMAN_LEASE_NANOS = TimeUnit.SECONDS.toNanos(2);
    private record Hosted(PlaytestSession session, PlaytestRecord record, long touched) {}
    private final HttpServer server;
    private final java.util.concurrent.ExecutorService executor = Executors.newFixedThreadPool(4);
    private final ScheduledExecutorService reaper = Executors.newSingleThreadScheduledExecutor();
    private final Map<String, Hosted> sessions = new LinkedHashMap<>();
    private static final long VERIFICATION_IDLE_NANOS = TimeUnit.MINUTES.toNanos(2);
    private static final int MAX_VERIFICATIONS = 2;
    private static final class VerificationTask {
        final String run;
        final PlaytestReplay.Verifier verifier;
        volatile long touched = System.nanoTime();
        long previousFrom = -1;
        Object previousResult;
        VerificationTask(String run, PlaytestReplay.Verifier verifier) { this.run = run; this.verifier = verifier; }
    }
    private final Map<String, VerificationTask> verifications = new LinkedHashMap<>();
    private final Path output;
    private final String origin;
    private final String token = UUID.randomUUID().toString();
    private boolean closed;
    private Runnable shutdownRequested;

    public PlaytestServer(int port, String origin, Path output) throws IOException {
        URI allowed;
        try { allowed = URI.create(origin); }
        catch (IllegalArgumentException failure) { throw new Failure("INVALID_ORIGIN", "invalid proxy origin"); }
        if (!"http".equals(allowed.getScheme()) || !("127.0.0.1".equals(allowed.getHost()) || "localhost".equals(allowed.getHost()))
                || allowed.getPort() < 1 || allowed.getPort() > 65535 || allowed.getRawUserInfo() != null || allowed.getRawQuery() != null
                || allowed.getRawFragment() != null || !(allowed.getPath().isEmpty() || allowed.getPath().equals("/")))
            throw new Failure("INVALID_ORIGIN", "explicit loopback HTTP proxy origin required");
        this.origin = "http://" + allowed.getHost() + ":" + allowed.getPort();
        this.output = output.toAbsolutePath().normalize();
        Files.createDirectories(this.output);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.setExecutor(executor);
        server.createContext(API, this::handle);
        server.start();
        reaper.scheduleWithFixedDelay(this::expireIdle, 1, 1, TimeUnit.SECONDS);
    }

    public int port() { return server.getAddress().getPort(); }
    String capability() { return token; }

    public static Map<String, Object> capabilities() {
        var cards = BossProgramCards.all().stream().flatMap(deck -> deck.cards().stream().map(card -> Map.of(
                "owner", deck.ownerId(), "index", card.index(), "nameKey", card.nameKey(),
                "cycleTicks", card.cycleTicks(), "programHash", card.program().definition().hash(),
                "maxLifetimeTicks", card.program().definition().bounds().maxLifetimeTicks()))).toList();
        return Map.ofEntries(Map.entry("version", VERSION), Map.entry("runtimeVersion", RUNTIME_VERSION),
                Map.entry("evidenceCodeHash", PlaytestEvidence.codeHash()), Map.entry("matrixBindingVersion", 1),
                Map.entry("bossPaths", BossPath.values()), Map.entry("bossMotionScope", "SYNTHETIC_POSE_ONLY"),
                Map.entry("phase", "M4_SYNTHETIC"), Map.entry("roles", List.of("PLAYER_VIEW", "VISIBLE_ASSIST", "DIAGNOSTIC")),
                Map.entry("syntheticPlayers", Map.of("counts", List.of(1, 2, 5), "scripts", Script.values(), "primary", PLAYER,
                        "ids", java.util.stream.IntStream.range(0, 5).mapToObj(PlaytestTypes::playerId).toList())),
                Map.entry("recording", Map.of("version", 1, "level", "M3_REPLAY", "bytes", PlaytestRecord.MAX_BYTES,
                        "chunkTicks", PlaytestRecord.CHUNK_TICKS, "checkpoints", PlaytestRecord.MAX_CHECKPOINTS, "diagnosticAccessBytes", 4 * 1024 * 1024,
                        "verificationBatchTicks", PlaytestReplay.Verifier.BATCH_TICKS, "verificationJobs", MAX_VERIFICATIONS,
                        "verificationIdleSeconds", TimeUnit.NANOSECONDS.toSeconds(VERIFICATION_IDLE_NANOS))),
                Map.entry("calibration", MotionProfile.airborne(true).calibration()), Map.entry("visualObservationBridge", true),
                Map.entry("cards", cards), Map.entry("motionProfiles", List.of(MotionProfile.airborne(true), MotionProfile.airborne(false))),
                Map.entry("evaluationProfiles", List.of("restricted-v1", "restricted-latency2-v1", "restricted-latency6-v1", "diagnostic-v1", "human-realtime-v1")
                        .stream().map(id -> Map.of("profile", Evaluation.named(id), "minimumDecisionTicks", Evaluation.named(id).minimumDecisionTicks(),
                                "eventInterrupt", false)).toList()),
                Map.entry("renderingNotCovered", PlaytestObservation.MISSING),
                Map.entry("strategies", Map.of("version", 1, "routes", PlaytestStrategy.ROUTES,
                        "adaptive", PlaytestStrategy.ADAPTIVE, "diagnostic", PlaytestStrategy.DIAGNOSTIC, "candidates", PlaytestStrategy.CANDIDATES,
                        "visiblePrimitivesPerSample", PlaytestPerception.MAX_PRIMITIVES,
                        "historySamples", 2, "scope", "OWN_STATE_ROUTE_FOLLOWING_V1 / SAMPLED_VISUAL_PROXY_LINEAR_HISTORY_V1 / DIAGNOSTIC_REVIEWED_PERSONAL_CURRENT_V1")),
                Map.entry("captureAttachmentBytes", MAX_CAPTURE_BODY),
                Map.entry("runtimeLimits", BossProgramSettings.standard().runtime()),
                Map.entry("limits", Map.of("sessions", MAX_SESSIONS, "stepTicks", MAX_STEP_TICKS,
                         "runTicks", MAX_RUN_TICKS, "requests", MAX_REQUESTS, "humanRequests", MAX_HUMAN_REQUESTS, "requestBytes", MAX_BODY)),
                Map.entry("randomization", "program-definition; no extra scene randomization"));
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            try {
                checkRequest(exchange);
                String path = exchange.getRequestURI().getRawPath();
                String method = exchange.getRequestMethod();
                if (path.equals(API + "/capabilities")) {
                    requireMethod(method, "GET"); send(exchange, 200, capabilities()); return;
                }
                if (!token.equals(exchange.getRequestHeaders().getFirst("X-Playtest-Token")))
                    throw new HttpFailure(401, "UNAUTHORIZED", "valid playtest capability required");
                if (path.equals(API + "/shutdown")) {
                    requireMethod(method, "POST"); PlaytestJson.fields(body(exchange));
                    if (shutdownRequested == null) throw new HttpFailure(405, "UNSUPPORTED_OPERATION", "shutdown is only available on the standalone service");
                    send(exchange, 200, Map.of("stopping", true)); shutdownRequested.run(); return;
                }
                if (path.equals(API + "/sessions")) {
                    requireMethod(method, "POST");
                    JsonObject request = body(exchange);
                    var binding = request.has("matrix") ? PlaytestMatrixBinding.parse(PlaytestJson.child(request, "matrix")) : null;
                    String id = create(PlaytestJson.scenario(request), PlaytestJson.string(request, "priorKnowledge", "UNDECLARED"), binding);
                    send(exchange, 201, envelope(id, PlaytestObservation.current(get(id).session()))); return;
                }
                if (path.startsWith(API + "/recordings/")) { recording(exchange, path, method); return; }
                String[] parts = path.substring(API.length()).split("/");
                if (parts.length < 3 || parts.length > 4 || !parts[1].equals("sessions")
                        || !parts[2].matches("[a-f0-9-]{36}"))
                    throw new HttpFailure(404, "NOT_FOUND", "unknown API resource");
                String id = parts[2];
                Hosted hosted = get(id);
                var session = hosted.session();
                JsonObject controlRequest = null;
                if (parts.length == 4 && parts[3].equals("control")) {
                    requireMethod(method, "POST");
                    controlRequest = body(exchange);
                    PlaytestJson.fields(controlRequest, "expectedTick", "controlEpoch", "controller", "reason", "interrupt");
                    long t = PlaytestJson.whole(controlRequest, "expectedTick"), e = PlaytestJson.whole(controlRequest, "controlEpoch");
                    PlaytestJson.enumeration(Controller.class, PlaytestJson.string(controlRequest, "controller"));
                    identifier(PlaytestJson.string(controlRequest, "reason", "explicit-control"));
                    if (PlaytestJson.bool(controlRequest, "interrupt", false)) session.signalControl(t, e);
                }
                synchronized (session) {
                    if (parts.length == 3) {
                        requireMethod(method, "DELETE"); remove(id, hosted);
                        send(exchange, 200, envelope(id, PlaytestObservation.current(session)));
                    } else switch (parts[3]) {
                        case "observation" -> {
                            requireMethod(method, "GET"); send(exchange, 200, envelope(id, PlaytestObservation.current(session)));
                        }
                        case "participants" -> {
                            requireMethod(method, "GET"); session.diagnosticAccess("participants"); hosted.record().flush(session);
                            send(exchange, 200, envelope(id, session.participants()));
                        }
                        case "projection" -> {
                            requireMethod(method, "GET");
                            session.diagnosticAccess("projection"); hosted.record().flush(session);
                            send(exchange, 200, Map.of("sessionId", id, "authorityTick", session.observe().tick(),
                                    "role", session.scenario().role(), "snapshot", session.projection(), "collision", session.diagnosticGeometry()));
                        }
                        case "render" -> {
                            requireMethod(method, "GET");
                            send(exchange, 200, envelope(id, PlaytestProjection.capture(session)));
                        }
                        case "frame" -> {
                            requireMethod(method, "POST");
                            session.confirm(PlaytestJson.frame(body(exchange))); hosted.record().flush(session);
                            send(exchange, 200, envelope(id, PlaytestObservation.current(session)));
                        }
                        case "capture" -> {
                            requireMethod(method, "POST");
                            JsonObject request = body(exchange);
                            PlaytestJson.fields(request, "frameId", "captureHash", "png");
                            var frame = session.frame();
                            if (frame == null || !frame.frameId().equals(PlaytestJson.string(request, "frameId"))
                                    || !frame.captureHash().equals(PlaytestJson.string(request, "captureHash")))
                                throw new Failure("STALE_FRAME", "capture must reference the current confirmed frame");
                            byte[] data = captureBytes(PlaytestJson.string(request, "png"), frame);
                            String file = hosted.record().capture(frame, data); hosted.record().flush(session);
                            send(exchange, 200, envelope(id, Map.of("frame", frame, "file", file)));
                        }
                        case "checkpoint" -> {
                            requireMethod(method, "POST");
                            JsonObject request = body(exchange);
                            PlaytestJson.fields(request, "expectedTick", "controlEpoch");
                            var observed = session.observe();
                            if (PlaytestJson.whole(request, "expectedTick") != observed.tick()
                                    || PlaytestJson.whole(request, "controlEpoch") != observed.controlEpoch())
                                throw new Failure("STALE_OBSERVATION", "checkpoint request is no longer current");
                            session.diagnosticAccess("checkpoint");
                            var saved = hosted.record().checkpoint(session); hosted.record().flush(session);
                            send(exchange, 200, envelope(id, saved));
                        }
                        case "step" -> {
                            requireMethod(method, "POST");
                            Step request = PlaytestJson.step(body(exchange));
                            var result = session.step(request);
                            hosted.record().request(request); hosted.record().flush(session);
                            send(exchange, 200, envelope(id, PlaytestObservation.result(session, result)));
                        }
                        case "advice" -> {
                            requireMethod(method, "POST");
                            JsonObject request = body(exchange);
                            PlaytestJson.fields(request, "strategy", "expectedTick", "controlEpoch", "observationId", "frameId", "perception");
                            var config = PlaytestStrategy.parse(PlaytestJson.child(request, "strategy"), session.scenario());
                            var decision = session.advise(config, PlaytestJson.whole(request, "expectedTick"),
                                    PlaytestJson.whole(request, "controlEpoch"), PlaytestJson.string(request, "observationId"),
                                    PlaytestJson.string(request, "frameId", ""), request.has("perception")
                                            ? PlaytestPerception.parse(PlaytestJson.child(request, "perception")) : null);
                            hosted.record().flush(session);
                            send(exchange, 200, envelope(id, decision));
                        }
                        case "control" -> {
                            requireMethod(method, "POST");
                            JsonObject request = controlRequest;
                            var result = session.control(PlaytestJson.whole(request, "expectedTick"),
                                    PlaytestJson.whole(request, "controlEpoch"),
                                    PlaytestJson.enumeration(Controller.class, PlaytestJson.string(request, "controller")),
                                    PlaytestJson.string(request, "reason", "explicit-control"), PlaytestJson.bool(request, "interrupt", false));
                            hosted.record().request(request); hosted.record().flush(session);
                            send(exchange, 200, envelope(id, PlaytestObservation.current(session, result)));
                        }
                        default -> throw new HttpFailure(404, "NOT_FOUND", "unknown API operation");
                    }
                }
            } catch (HttpFailure failure) {
                send(exchange, failure.status, Map.of("error", Map.of("code", failure.code, "message", failure.getMessage())));
            } catch (Failure failure) {
                int status = failure.code().startsWith("STALE_") || failure.code().startsWith("SESSION_")
                        || failure.code().equals("REQUEST_CONFLICT") ? 409 : 400;
                var error = new LinkedHashMap<String, Object>();
                error.put("error", Map.of("code", failure.code(), "message", failure.getMessage()));
                var current = current(exchange.getRequestURI().getRawPath());
                if (current != null) error.put("current", current);
                send(exchange, status, error);
            } catch (java.io.UncheckedIOException failure) {
                recordingFailure(exchange, failure.getCause());
            } catch (IOException failure) {
                recordingFailure(exchange, failure);
            } catch (RuntimeException failure) {
                invalidate(exchange.getRequestURI().getRawPath(), "service-failure");
                send(exchange, 500, Map.of("error", Map.of("code", "SERVICE_FAILURE", "message", "session stopped after an internal failure")));
            }
        }
    }

    private void recordingFailure(HttpExchange exchange, IOException failure) throws IOException {
        Hosted hosted;
        synchronized (this) { hosted = sessions.remove(sessionId(exchange.getRequestURI().getRawPath())); }
        if (hosted != null) {
            synchronized (hosted.session()) {
                hosted.session().incomplete("recording-budget-or-io-failure");
                hosted.session().close();
                try { hosted.record().flush(hosted.session()); } catch (IOException ignored) { /* Keep the indexed prefix. */ }
            }
        }
        send(exchange, 507, Map.of("error", Map.of("code", "RECORDING_FAILURE", "message", "recording stopped with an incomplete prefix")));
    }

    private void recording(HttpExchange exchange, String path, String method) throws IOException {
        if (!"DIAGNOSTIC".equals(exchange.getRequestHeaders().getFirst("X-Playtest-Role")))
            throw new Failure("ROLE_REQUIRED", "archived evidence requires explicit DIAGNOSTIC viewer provenance");
        String[] parts = path.substring(API.length()).split("/");
        if (parts.length < 4 || parts.length > 5 || !parts[2].matches("[a-f0-9-]{36}"))
            throw new HttpFailure(404, "NOT_FOUND", "unknown recording resource");
        String id = parts[2], operation = parts[3];
        if (parts.length == 5 && !List.of("frames", "images", "verification", "contacts", "contact").contains(operation))
            throw new HttpFailure(404, "NOT_FOUND", "unknown recording resource");
        if (operation.equals("verification")) {
            if (parts.length != 5 || !parts[4].matches("[a-f0-9-]{36}")) throw new Failure("INVALID_PATH", "verification UUID required");
            String key = parts[4]; VerificationTask task;
            synchronized (this) { task = verifications.get(key); }
            if (task == null || !task.run.equals(id)) throw new HttpFailure(404, "UNKNOWN_VERIFICATION", "verification has expired or belongs to another run");
            synchronized (task) {
                task.touched = System.nanoTime();
                Object response;
                if (method.equals("DELETE")) {
                    synchronized (this) { verifications.remove(key); }
                    task.verifier.close(); response = verificationResult(key, task);
                } else if (method.equals("GET")) response = verificationResult(key, task);
                else {
                    requireMethod(method, "POST"); var request = body(exchange); PlaytestJson.fields(request, "expectedVerifiedTicks");
                    long expected = PlaytestJson.whole(request, "expectedVerifiedTicks");
                    if (expected == task.previousFrom) response = task.previousResult;
                    else {
                        if (expected != task.verifier.current().verifiedTicks()) throw new Failure("STALE_VERIFICATION", "verification cursor changed");
                        task.previousFrom = expected; task.verifier.advance();
                        response = task.previousResult = verificationResult(key, task);
                    }
                }
                send(exchange, 200, Map.of("runId", id, "viewRole", "DIAGNOSTIC", "result", response));
            }
            return;
        }
        Hosted live;
        synchronized (this) { live = sessions.get(id); }
        Object lock = live == null ? new Object() : live.session();
        synchronized (lock) {
            if (live != null) live.record().flush(live.session());
            if (!Files.isRegularFile(output.resolve(id).resolve("manifest.json")))
                throw new HttpFailure(404, "UNKNOWN_RECORDING", "recording does not exist");
            var archive = new PlaytestReplay(output, id);
            // Access is recorded beside the runs; viewing or forking never edits the parent evidence.
            archivedAccess(id, operation);
            Object result;
            switch (operation) {
                case "manifest" -> { requireMethod(method, "GET"); result = archive.summary(); }
                case "checkpoints" -> { requireMethod(method, "GET"); result = archive.checkpoints(); }
                case "contacts" -> {
                    requireMethod(method, "GET");
                    if (parts.length == 5 && !parts[4].matches("[0-9]{1,6}")) throw new Failure("INVALID_PATH", "bounded contact offset required");
                    result = new PlaytestInvestigation(archive).contacts(parts.length == 5 ? Integer.parseInt(parts[4]) : 0);
                }
                case "contact" -> {
                    requireMethod(method, "GET");
                    if (parts.length != 5) throw new Failure("INVALID_PATH", "contact id required");
                    result = new PlaytestInvestigation(archive).contact(parts[4]);
                }
                case "frames" -> {
                    requireMethod(method, "GET");
                    if (parts.length != 5 || !parts[4].matches("[0-9]{1,5}")) throw new Failure("INVALID_PATH", "bounded recording tick required");
                    result = archive.frame(Long.parseLong(parts[4]));
                }
                case "images" -> {
                    requireMethod(method, "GET");
                    if (parts.length != 5) throw new Failure("INVALID_PATH", "image hash required");
                    result = archive.image(parts[4]);
                }
                case "verify" -> {
                    requireMethod(method, "POST"); PlaytestJson.fields(body(exchange));
                    String key = startVerification(id, archive);
                    VerificationTask task;
                    synchronized (this) { task = verifications.get(key); }
                    synchronized (task) { task.verifier.advance(); result = verificationResult(key, task); }
                }
                case "fork" -> {
                    requireMethod(method, "POST");
                    JsonObject request = body(exchange); PlaytestJson.fields(request, "checkpoint", "role");
                    String checkpoint = PlaytestJson.string(request, "checkpoint");
                    Role role = PlaytestJson.enumeration(Role.class, PlaytestJson.string(request, "role", "DIAGNOSTIC"));
                    var saved = archive.saved(checkpoint);
                    archive.requireForkCompatibility();
                    var snapshot = archive.checkpoint(checkpoint);
                    var child = PlaytestSession.fork(snapshot, role, snapshot.scenario().formalCard().program());
                    String childId = host(child, new PlaytestRecord.Parent(id, checkpoint, saved.tick(), saved.sha256(), "REVIEW_CORRECTION"));
                    send(exchange, 201, envelope(childId, PlaytestObservation.current(child))); return;
                }
                default -> throw new HttpFailure(404, "NOT_FOUND", "unknown recording operation");
            }
            send(exchange, 200, Map.of("runId", id, "viewRole", "DIAGNOSTIC", "result", result));
        }
    }

    private synchronized String startVerification(String run, PlaytestReplay archive) {
        if (closed) throw new HttpFailure(503, "SERVICE_CLOSED", "service has stopped");
        verifications.entrySet().removeIf(e -> e.getValue().verifier.done());
        if (verifications.size() >= MAX_VERIFICATIONS) throw new HttpFailure(429, "VERIFICATION_BUDGET", "at most two verification jobs");
        String id = UUID.randomUUID().toString();
        verifications.put(id, new VerificationTask(run, archive.verifier(null)));
        return id;
    }
    private static Object verificationResult(String id, VerificationTask task) {
        var result = new LinkedHashMap<String, Object>();
        var state = task.verifier.current();
        result.put("verificationId", id); result.put("status", state.status()); result.put("verifiedTicks", state.verifiedTicks());
        result.put("scope", state.scope()); result.put("firstDifference", state.firstDifference());
        result.put("totalTicks", task.verifier.total()); result.put("done", task.verifier.done());
        return result;
    }

    private synchronized void archivedAccess(String id, String operation) throws IOException {
        Path path = output.resolve("access.jsonl");
        String line = PlaytestJson.encode(Map.of("run", id, "operation", operation, "viewerRole", "DIAGNOSTIC",
                "priorKnowledge", "REVIEW_CORRECTION")) + "\n";
        if (Files.exists(path) && Files.size(path) + line.length() > 4 * 1024 * 1024)
            throw new Failure("ACCESS_BUDGET", "archived diagnostic access journal reached its limit");
        Files.writeString(path, line, StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
    }

    private void checkRequest(HttpExchange exchange) {
        String host = exchange.getRequestHeaders().getFirst("Host");
        if (!("127.0.0.1:" + port()).equals(host) && !("localhost:" + port()).equals(host))
            throw new HttpFailure(403, "HOST_REJECTED", "loopback Host required");
        String requestedOrigin = exchange.getRequestHeaders().getFirst("Origin");
        if (requestedOrigin != null && !origin.equals(requestedOrigin))
            throw new HttpFailure(403, "ORIGIN_REJECTED", "origin is not allowed");
        String path = exchange.getRequestURI().getRawPath();
        if (!path.matches("/api/playtest/v1(?:/[a-zA-Z0-9-]+)*") || exchange.getRequestURI().getRawQuery() != null)
            throw new HttpFailure(400, "INVALID_PATH", "canonical API path required");
    }

    private JsonObject body(HttpExchange exchange) throws IOException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !"application/json".equalsIgnoreCase(contentType.split(";", 2)[0].trim()))
            throw new HttpFailure(415, "CONTENT_TYPE", "application/json required");
        int budget = exchange.getRequestURI().getRawPath().endsWith("/capture") ? MAX_CAPTURE_BODY : MAX_BODY;
        byte[] data = exchange.getRequestBody().readNBytes(budget + 1);
        if (data.length > budget) throw new HttpFailure(413, "REQUEST_TOO_LARGE", "request exceeds operation byte budget");
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(data)).toString();
            return PlaytestJson.parse(text);
        } catch (java.nio.charset.CharacterCodingException failure) {
            throw new HttpFailure(400, "INVALID_JSON", "UTF-8 request required");
        }
    }

    static byte[] captureBytes(String png, Frame frame) {
        String prefix = "data:image/png;base64,";
        if (!png.startsWith(prefix)) throw new Failure("INVALID_CAPTURE", "PNG data URL required");
        byte[] data;
        try { data = java.util.Base64.getDecoder().decode(png.substring(prefix.length())); }
        catch (IllegalArgumentException failure) { throw new Failure("INVALID_CAPTURE", "invalid base64 PNG"); }
        if (data.length < 33 || data.length > 3 * 1024 * 1024
                || java.nio.ByteBuffer.wrap(data).getLong() != 0x89504e470d0a1a0aL
                || java.nio.ByteBuffer.wrap(data, 12, 4).getInt() != 0x49484452
                || java.nio.ByteBuffer.wrap(data, 16, 4).getInt() != frame.width()
                || java.nio.ByteBuffer.wrap(data, 20, 4).getInt() != frame.height())
            throw new Failure("INVALID_CAPTURE", "PNG dimensions do not match the confirmed viewport");
        try {
            String hash = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(data));
            if (!hash.equals(frame.captureHash())) throw new Failure("INVALID_CAPTURE", "PNG hash does not match the confirmed image");
        } catch (java.security.NoSuchAlgorithmException failure) { throw new IllegalStateException(failure); }
        return data;
    }

    private synchronized String create(Scenario scenario, String priorKnowledge, PlaytestMatrixBinding binding) throws IOException {
        var session = new PlaytestSession(scenario);
        try {
            session.priorKnowledge(priorKnowledge);
            if (binding != null) session.bindMatrix(binding);
            return host(session, null);
        }
        catch (IOException | RuntimeException failure) { session.close(); throw failure; }
    }

    private synchronized String host(PlaytestSession session, PlaytestRecord.Parent parent) throws IOException {
        String id = UUID.randomUUID().toString();
        try {
            if (closed) throw new HttpFailure(503, "SERVICE_CLOSED", "service has stopped");
            if (sessions.size() >= MAX_SESSIONS) throw new HttpFailure(429, "SESSION_BUDGET", "at most four active sessions");
            var record = new PlaytestRecord(output.resolve(id), session, parent, PlaytestRecord.MAX_BYTES);
            sessions.put(id, new Hosted(session, record, System.nanoTime()));
        } catch (IOException | RuntimeException failure) { session.close(); throw failure; }
        return id;
    }

    private synchronized Hosted get(String id) {
        Hosted hosted = sessions.get(id);
        if (hosted == null) throw new HttpFailure(404, "UNKNOWN_SESSION", "session does not exist");
        sessions.put(id, new Hosted(hosted.session(), hosted.record(), System.nanoTime()));
        return hosted;
    }

    private Object current(String path) {
        Hosted hosted;
        synchronized (this) { hosted = sessions.get(sessionId(path)); }
        return hosted == null ? null : PlaytestObservation.current(hosted.session());
    }

    private void remove(String id, Hosted hosted) throws IOException {
        synchronized (this) { sessions.remove(id); }
        hosted.session().close(); hosted.record().flush(hosted.session());
    }

    private static String sessionId(String path) {
        String[] parts = path.split("/");
        return parts.length < 6 || !parts[4].equals("sessions") ? "" : parts[5];
    }

    private void invalidate(String path, String reason) {
        Hosted hosted;
        synchronized (this) { hosted = sessions.remove(sessionId(path)); }
        if (hosted != null) sealIncomplete(hosted, reason);
    }

    private void expireIdle() {
        Map<String, Hosted> expired = new LinkedHashMap<>();
        Map<String, Hosted> disconnected;
        synchronized (this) {
            long now = System.nanoTime();
            disconnected = sessions.entrySet().stream().filter(e -> now - e.getValue().touched() >= HUMAN_LEASE_NANOS)
                    .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
            sessions.entrySet().removeIf(entry -> {
                if (now - entry.getValue().touched() < IDLE_NANOS) return false;
                expired.put(entry.getKey(), entry.getValue()); return true;
            });
        }
        expireVerifications(System.nanoTime());
        expired.values().forEach(hosted -> sealIncomplete(hosted, "idle-session-expired"));
        disconnected.forEach((id, hosted) -> {
            synchronized (this) { if (sessions.get(id) != hosted) return; }
            synchronized (hosted.session()) {
                if (expireHumanLease(hosted.session())) {
                    try { hosted.record().flush(hosted.session()); }
                    catch (IOException failure) { invalidate(API + "/sessions/" + id, "recording-failure"); }
                }
            }
        });
    }

    void expireVerifications(long now) {
        var expired = new java.util.ArrayList<VerificationTask>();
        synchronized (this) {
            verifications.entrySet().removeIf(e -> {
                if (now - e.getValue().touched < VERIFICATION_IDLE_NANOS) return false;
                expired.add(e.getValue()); return true;
            });
        }
        expired.forEach(t -> t.verifier.close());
    }

    static boolean expireHumanLease(PlaytestSession session) {
        var o = session.observe();
        if (o.controller() != Controller.HUMAN || o.status() != Status.ACTIVE) return false;
        session.control(o.tick(), o.controlEpoch(), Controller.PAUSED, "human-controller-disconnected", false);
        return true;
    }

    private static void sealIncomplete(Hosted hosted, String reason) {
        synchronized (hosted.session()) {
            if (hosted.session().closed()) return;
            hosted.session().invalidate(reason);
            hosted.session().close();
            try { hosted.record().flush(hosted.session()); } catch (IOException ignored) { /* Prefix remains incomplete. */ }
        }
    }

    synchronized int residentSessions() { return sessions.size(); }
    synchronized int verificationJobs() { return verifications.size(); }

    private static Map<String, Object> envelope(String id, Object value) { return Map.of("sessionId", id, "result", value); }
    private static void requireMethod(String actual, String expected) {
        if (!expected.equals(actual)) throw new HttpFailure(405, "METHOD_NOT_ALLOWED", expected + " required");
    }
    private static void send(HttpExchange exchange, int status, Object value) throws IOException {
        byte[] bytes = (PlaytestJson.encode(value) + "\n").getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    @Override public void close() {
        Map<String, Hosted> remaining;
        java.util.List<VerificationTask> jobs;
        synchronized (this) {
            if (closed) return;
            closed = true; remaining = new LinkedHashMap<>(sessions); sessions.clear();
            jobs = java.util.List.copyOf(verifications.values()); verifications.clear();
        }
        server.stop(0); executor.shutdownNow(); reaper.shutdownNow();
        remaining.values().forEach(hosted -> sealIncomplete(hosted, "service-stopped"));
        jobs.forEach(t -> t.verifier.close());
    }

    public static void main(String[] args) throws Exception {
        int port = 8788;
        String origin = "http://127.0.0.1:8787";
        for (int i = 0; i < args.length; i++) switch (args[i]) {
            case "--port" -> port = Integer.parseInt(args[++i]);
            case "--origin" -> origin = args[++i];
            default -> throw new IllegalArgumentException("unsupported option");
        }
        Path root = Path.of("build/agent-temp/danmaku-playtest");
        var service = new PlaytestServer(port, origin, root.resolve("runs"));
        var stopped = new java.util.concurrent.CountDownLatch(1);
        service.shutdownRequested = stopped::countDown;
        Path connection = root.resolve("service/connection.json");
        try {
            Files.createDirectories(connection.getParent());
            Files.writeString(connection, PlaytestJson.encode(Map.of("version", VERSION,
                    "url", "http://127.0.0.1:" + service.port(), "origin", service.origin,
                    "token", service.capability(), "pid", ProcessHandle.current().pid())) + "\n", StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE_NEW);
        } catch (IOException failure) { service.close(); throw failure; }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            service.close();
            try { Files.deleteIfExists(connection); } catch (IOException ignored) { }
        }, "playtest-shutdown"));
        System.out.println("Playtest M4 SYNTHETIC / " + MotionProfile.airborne(true).calibration() + " at http://127.0.0.1:" + service.port()
                + " pid=" + ProcessHandle.current().pid());
        System.out.println("Connection descriptor: " + connection + " (contains a local capability; do not log its contents)");
        try { stopped.await(); }
        finally { service.close(); Files.deleteIfExists(connection); }
    }

    private static final class HttpFailure extends RuntimeException {
        final int status;
        final String code;
        HttpFailure(int status, String code, String message) { super(message); this.status = status; this.code = code; }
    }
}
