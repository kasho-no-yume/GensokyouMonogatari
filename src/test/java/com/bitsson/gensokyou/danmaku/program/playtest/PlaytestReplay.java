package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.author.CardProgram;
import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Read-only archived projections and a separate fixed-input re-simulation verifier. */
final class PlaytestReplay {
    record Difference(long tick, String field, String reason) {}
    record Verification(String status, long verifiedTicks, String scope, Difference firstDifference) {}
    private final Path directory;
    private final JsonObject manifest;
    private final JsonObject evidence;
    private final Map<String, PlaytestRecord.Artifact> files = new TreeMap<>();
    private final List<PlaytestRecord.Chunk> chunks;
    private final List<PlaytestRecord.Saved> checkpoints;

    PlaytestReplay(Path root, String id) throws IOException {
        if (id == null || !id.matches("[a-f0-9-]{36}")) throw new Failure("INVALID_PATH", "run UUID required");
        directory = root.resolve(id);
        manifest = PlaytestArchive.json(PlaytestArchive.read(root, id + "/manifest.json"), false);
        boolean modern = "M3_REPLAY".equals(PlaytestJson.string(manifest, "recordingLevel", "M1_DIAGNOSTIC"));
        evidence = modern ? PlaytestJson.child(manifest, "evidence") : null;
        if (modern && PlaytestJson.integer(evidence, "version") != 1)
            throw new Failure("INCOMPATIBLE_RECORDING", "unsupported recording block version");
        chunks = new ArrayList<>(); checkpoints = new ArrayList<>();
        if (modern) {
            for (JsonElement element : evidence.getAsJsonArray("files")) {
                var file = PlaytestJson.GSON.fromJson(element, PlaytestRecord.Artifact.class);
                if (files.put(file.file(), file) != null || file.bytes() < 0 || file.bytes() > PlaytestRecord.MAX_BYTES)
                    throw new Failure("INVALID_RECORDING", "duplicate or invalid artifact index");
            }
            if (files.size() > MAX_RUN_TICKS + 4096 || files.values().stream().mapToLong(PlaytestRecord.Artifact::bytes).sum() > PlaytestRecord.MAX_BYTES)
                throw new Failure("EVIDENCE_BUDGET", "recording index exceeds its budget");
            for (JsonElement value : evidence.getAsJsonArray("chunks")) chunks.add(PlaytestJson.GSON.fromJson(value, PlaytestRecord.Chunk.class));
            for (JsonElement value : evidence.getAsJsonArray("checkpoints")) checkpoints.add(PlaytestJson.GSON.fromJson(value, PlaytestRecord.Saved.class));
        }
    }

    Object summary() {
        var issues = new ArrayList<Map<String, String>>();
        List<JsonObject> images = List.of();
        try { images = captures(); }
        catch (Failure failure) { issues.add(Map.of("code", failure.code(), "field", "captures.jsonl", "reason", failure.getMessage())); }
        var differences = versionDifferences(null);
        return Map.of("manifest", manifest, "viewRole", "DIAGNOSTIC", "projectionReplay", evidence != null,
                "legacyObservationOnly", evidence == null, "checkpoints", checkpoints, "images", images,
                "resimulationCompatible", differences.isEmpty(), "versionDifferences", differences,
                "evidenceIssues", issues);
    }
    private List<String> versionDifferences(CardProgram.Compiled fixture) {
        var differences = new ArrayList<String>();
        if (evidence == null) differences.add("legacy-observation-format");
        else {
            if (PlaytestJson.integer(manifest, "version") != VERSION) differences.add("protocol-version");
            if (!RUNTIME_VERSION.equals(PlaytestJson.string(manifest, "runtimeVersion"))) differences.add("runtime-version");
            if (!PlaytestEvidence.codeHash().equals(PlaytestJson.string(evidence, "codeHash"))) differences.add("runtime-source-fingerprint");
            try {
                var scenario = PlaytestJson.GSON.fromJson(manifest.get("scenario"), Scenario.class);
                var program = fixture == null ? scenario.formalCard().program() : fixture;
                if (!program.definition().hash().equals(PlaytestJson.string(manifest, "programHash"))) differences.add("program-definition");
                if (!manifest.has("nativeFormats")) differences.add("legacy-checkpoint-format");
                else {
                    var recorded = PlaytestJson.child(manifest, "nativeFormats");
                    var expected = PlaytestEvidence.formats(program.definition());
                    for (var key : new TreeSet<>(expected.keySet())) if (!PlaytestJson.tree(expected.get(key)).equals(recorded.get(key)))
                        differences.add("native-format-" + key);
                }
            } catch (IllegalArgumentException failure) { differences.add("program-unavailable"); }
        }
        return List.copyOf(differences);
    }
    JsonObject manifest() { return manifest.deepCopy(); }
    void requireForkCompatibility() {
        var differences = versionDifferences(null);
        if (!differences.isEmpty()) throw new Failure("INCOMPATIBLE_CHECKPOINT", String.join(", ", differences));
    }
    List<PlaytestRecord.Saved> checkpoints() { return List.copyOf(checkpoints); }
    void modern() {
        if (evidence == null) throw new Failure("LEGACY_RECORDING", "this record contains observations and sampled PNGs; tick projections were not recorded");
    }

    private byte[] checked(String name) throws IOException {
        var expected = files.get(name);
        if (expected == null) throw new Failure("MISSING_BLOCK", "artifact is absent from the recording index");
        byte[] data;
        try { data = PlaytestArchive.read(directory, name); }
        catch (NoSuchFileException failure) { throw new Failure("MISSING_BLOCK", "recording block is missing: " + name); }
        if (data.length != expected.bytes() || !PlaytestEvidence.hash(data).equals(expected.sha256()))
            throw new Failure("CHECKSUM_MISMATCH", "recording block checksum differs: " + name);
        return data;
    }

    void rows(String name, int limit, java.util.function.Consumer<JsonObject> consumer) throws IOException {
        modern();
        int count = 0;
        try (var lines = new String(checked(name), StandardCharsets.UTF_8).lines()) {
            var iterator = lines.iterator();
            while (iterator.hasNext()) {
                if (++count > limit) throw new Failure("EVIDENCE_BUDGET", "recording stream exceeds its row budget: " + name);
                consumer.accept(PlaytestJson.parseRecording(iterator.next()));
            }
        }
    }

    List<Object> availability(long from, long until) {
        var result = new ArrayList<Object>();
        long next = from;
        for (var chunk : chunks) {
            if (chunk.until() < from || chunk.from() > until) continue;
            long start = Math.max(from, chunk.from()), end = Math.min(until, chunk.until());
            if (start > next) result.add(Map.of("from", next, "until", start - 1, "status", "MISSING_BLOCK"));
            String status = "AVAILABLE";
            try { frames(chunk); }
            catch (Failure failure) { status = failure.code(); }
            catch (IOException failure) { status = "MISSING_BLOCK"; }
            result.add(Map.of("from", start, "until", end, "status", status));
            next = end + 1;
        }
        if (next <= until) result.add(Map.of("from", next, "until", until, "status", "MISSING_BLOCK"));
        return result;
    }

    List<JsonObject> frames(PlaytestRecord.Chunk chunk) throws IOException {
        JsonObject block = PlaytestArchive.json(checked(chunk.file()), true);
        if (PlaytestJson.integer(block, "version") != 1) throw new Failure("INCOMPATIBLE_RECORDING", "unsupported projection block");
        var result = block.getAsJsonArray("frames").asList().stream().map(JsonElement::getAsJsonObject).toList();
        if (result.size() != chunk.count() || result.size() > PlaytestRecord.CHUNK_TICKS || result.isEmpty()
                || chunk.until() - chunk.from() + 1 != result.size()) throw new Failure("MISSING_BLOCK", "projection block is truncated");
        for (int i = 0; i < result.size(); i++) if (PlaytestJson.whole(result.get(i), "tick") != chunk.from() + i)
            throw new Failure("MISSING_BLOCK", "projection block contains a tick gap");
        return result;
    }
    JsonObject frame(long tick) throws IOException {
        modern();
        if (tick < PlaytestJson.whole(evidence, "startTick") || tick > PlaytestJson.whole(evidence, "endTick"))
            throw new Failure("MISSING_FRAME", "tick is outside the recorded prefix");
        for (var chunk : chunks) if (tick >= chunk.from() && tick <= chunk.until())
            return frames(chunk).get(Math.toIntExact(tick - chunk.from())).deepCopy();
        throw new Failure("MISSING_FRAME", "no recorded projection at this tick");
    }
    PlaytestRecord.Saved saved(String id) {
        modern();
        return checkpoints.stream().filter(c -> c.id().equals(id)).findFirst()
                .orElseThrow(() -> new Failure("UNKNOWN_CHECKPOINT", "checkpoint is not in this recording"));
    }
    PlaytestCheckpoint checkpoint(String id) throws IOException {
        var ref = saved(id);
        byte[] data = checked(ref.file());
        if (!ref.sha256().equals(PlaytestEvidence.hash(data))) throw new Failure("CHECKSUM_MISMATCH", "checkpoint reference checksum differs");
        var block = PlaytestArchive.json(data, true);
        var encoded = PlaytestJson.child(block, "checkpoint");
        if (PlaytestJson.integer(encoded, "version") != PlaytestCheckpoint.FORMAT
                || !RUNTIME_VERSION.equals(PlaytestJson.string(encoded, "runtimeVersion")))
            throw new Failure("INCOMPATIBLE_CHECKPOINT", "unsupported checkpoint/runtime version");
        var value = PlaytestJson.GSON.fromJson(encoded, PlaytestCheckpoint.class);
        if (ref.tick() != value.cursor().tick() || !PlaytestJson.tree(ref.cursor()).equals(block.get("cursor")))
            throw new Failure("INVALID_CHECKPOINT", "checkpoint and recorder cursors disagree");
        return value;
    }

    Verification verify() { return verify(null); }
    Verification verify(CardProgram.Compiled fixture) {
        try (var verifier = verifier(fixture)) {
            while (!verifier.done()) verifier.advance();
            return verifier.current();
        }
    }
    Verifier verifier(CardProgram.Compiled fixture) { return new Verifier(fixture); }

    /** Each request does at most eight complete authority boundaries; no worker runs between requests. */
    final class Verifier implements AutoCloseable {
        static final int BATCH_TICKS = 8;
        private final CardProgram.Compiled fixture;
        private final Map<String, List<String>> streams = new TreeMap<>();
        private PlaytestSession session;
        private List<JsonObject> currentFrames = List.of();
        private int chunkIndex, frameIndex;
        private long verified, tick = -1, expected, initialTick, total;
        private Verification outcome = new Verification("RUNNING", 0, "FIXED_EFFECTIVE_INPUTS", null);
        private boolean initialized;
        Verifier(CardProgram.Compiled fixture) { this.fixture = fixture; }
        synchronized boolean done() { return !outcome.status().equals("RUNNING"); }
        synchronized Verification current() { return outcome; }
        synchronized long total() { return total; }
        private void initialize() throws IOException {
            modern();
            expected = PlaytestJson.whole(evidence, "startTick"); initialTick = expected;
            total = PlaytestJson.whole(evidence, "endTick") - expected + 1;
            tick = initialTick;
            if (expected < 0 || total < 1 || total > MAX_RUN_TICKS + 1L || expected + total > MAX_RUN_TICKS + 1L)
                throw new Failure("INVALID_RECORDING", "invalid recording boundary count");
            for (var file : files.values()) {
                tick = chunks.stream().filter(c -> c.file().equals(file.file())).mapToLong(PlaytestRecord.Chunk::from).findFirst().orElse(initialTick);
                checked(file.file());
            }
            tick = initialTick;
            var differences = versionDifferences(fixture);
            if (!differences.isEmpty()) throw new Failure("INCOMPATIBLE_CHECKPOINT", String.join(", ", differences));
            var scenario = PlaytestJson.child(manifest, "scenario");
            if (!scenario.equals(PlaytestArchive.json(checked("scenario.json"), false))
                    || !PlaytestJson.digest(scenario).equals(PlaytestJson.string(manifest, "scenarioHash"))
                    || !PlaytestJson.digest(scenario.get("motion")).equals(PlaytestJson.string(manifest, "motionHash"))
                    || !PlaytestJson.digest(scenario.get("evaluation")).equals(PlaytestJson.string(manifest, "evaluationHash")))
                throw new Failure("INVALID_RECORDING", "scenario/profile manifest and core hashes disagree");
            for (String name : List.of("boundaries", "inputs", "events", "states")) {
                var lines = new String(checked(name + ".jsonl"), StandardCharsets.UTF_8).lines().limit(MAX_RUN_TICKS + 2L).toList();
                if (lines.size() != total) throw new Failure("MISSING_BLOCK", name + " stream length differs from its declared prefix");
                streams.put(name, lines);
            }
            if (checkpoints.isEmpty()) throw new Failure("MISSING_BLOCK", "initial checkpoint is missing");
            var initial = checkpoint(checkpoints.getFirst().id());
            if (initial.cursor().tick() != initialTick) throw new Failure("INVALID_CHECKPOINT", "initial recording cursor disagrees");
            if (!initial.scenario().equals(PlaytestJson.GSON.fromJson(scenario, Scenario.class))
                    || !initial.programHash().equals(PlaytestJson.string(manifest, "programHash")))
                throw new Failure("INVALID_CHECKPOINT", "initial checkpoint and recording scenario disagree");
            session = fixture == null ? PlaytestSession.restore(initial) : PlaytestSession.restore(initial, fixture);
            initialized = true;
        }
        synchronized Verification advance() {
            if (done()) return outcome;
            try {
                if (!initialized) initialize();
                for (int count = 0; count < BATCH_TICKS && verified < total; count++) {
                    tick = expected;
                    if (frameIndex >= currentFrames.size()) {
                        if (chunkIndex >= chunks.size() || chunks.get(chunkIndex).from() != expected)
                            throw new Failure("MISSING_BLOCK", "projection block is missing at tick " + expected);
                        currentFrames = frames(chunks.get(chunkIndex++)); frameIndex = 0;
                    }
                    var row = currentFrames.get(frameIndex++); tick = PlaytestJson.whole(row, "tick");
                    var boundary = PlaytestJson.GSON.fromJson(row.get("boundary"), PlaytestSession.Boundary.class);
                    int index = Math.toIntExact(verified);
                    String field = difference(line("boundaries", index), row.get("boundary"), "boundaries");
                    if (field == null) field = difference(line("inputs", index), PlaytestJson.tree(boundary.inputs()), "inputs");
                    if (field == null) field = difference(line("events", index), PlaytestJson.tree(Map.of("tick", tick, "facts", boundary.events(), "contacts", boundary.contacts())), "events");
                    if (field == null) field = difference(line("states", index), row.get("state"), "states");
                    if (field != null) return finish(result("DIFFERENT", verified, tick, field, "core streams disagree"));
                    if (tick != initialTick) session.replayBoundary(boundary);
                    field = difference(row.get("boundary"), PlaytestJson.tree(session.lastBoundary()), "boundary");
                    if (field == null) field = difference(row.get("projection"), PlaytestJson.tree(PlaytestEvidence.projection(session)), "projection");
                    if (field == null) field = difference(row.get("state"), PlaytestJson.tree(Map.of("tick", tick, "digest", session.stateDigest())), "state");
                    if (field != null) return finish(result("DIFFERENT", verified, tick, field, "fixed-input re-simulation differs"));
                    verified++; expected++;
                }
                if (verified == total) {
                    if (frameIndex < currentFrames.size() || chunkIndex < chunks.size()) throw new Failure("INVALID_RECORDING", "extra projection frames after the declared end");
                    return finish(new Verification(manifest.get("completeReplay").getAsBoolean() ? "VERIFIED" : "INCOMPLETE", verified, "FIXED_EFFECTIVE_INPUTS", null));
                }
                outcome = new Verification("RUNNING", verified, "FIXED_EFFECTIVE_INPUTS", null);
                return outcome;
            } catch (Failure failure) {
                String status = failure.code().startsWith("INCOMPATIBLE") || failure.code().equals("LEGACY_RECORDING") ? "INCOMPATIBLE"
                        : failure.code().startsWith("MISSING") ? "INCOMPLETE" : "INVALID";
                return finish(result(status, verified, tick, failure.code(), failure.getMessage()));
            } catch (IOException | IllegalArgumentException | IllegalStateException | JsonParseException | NullPointerException failure) {
                return finish(result("INVALID", verified, tick, "recording", "recording cannot be decoded: " + failure.getClass().getSimpleName()));
            }
        }
        private JsonObject line(String name, int index) { return PlaytestJson.parseRecording(streams.get(name).get(index)); }
        private Verification finish(Verification result) {
            outcome = result;
            if (session != null) { session.close(); session = null; }
            streams.clear(); currentFrames = List.of();
            return outcome;
        }
        @Override public synchronized void close() { if (!done()) finish(result("CANCELLED", verified, tick, "verification", "verification cancelled or expired")); }
    }
    private static Verification result(String status, long count, long tick, String field, String reason) {
        return new Verification(status, count, "FIXED_EFFECTIVE_INPUTS", new Difference(tick, field, reason));
    }
    static String difference(JsonElement expected, JsonElement actual, String path) {
        if (Objects.equals(expected, actual)) return null;
        if (expected != null && actual != null && expected.isJsonObject() && actual.isJsonObject()) {
            var keys = new TreeSet<>(expected.getAsJsonObject().keySet()); keys.addAll(actual.getAsJsonObject().keySet());
            for (String key : keys) {
                String result = difference(expected.getAsJsonObject().get(key), actual.getAsJsonObject().get(key), path + "." + key);
                if (result != null) return result;
            }
        } else if (expected != null && actual != null && expected.isJsonArray() && actual.isJsonArray()) {
            var a = expected.getAsJsonArray(); var b = actual.getAsJsonArray();
            if (a.size() != b.size()) return path + ".length";
            for (int i = 0; i < a.size(); i++) { String result = difference(a.get(i), b.get(i), path + "[" + i + "]"); if (result != null) return result; }
        }
        return path;
    }

    private List<JsonObject> captures() {
        try {
            Path path = directory.resolve("captures.jsonl");
            if (!Files.exists(path) && (evidence == null || !files.containsKey("captures.jsonl"))) return List.of();
            byte[] data = evidence == null ? PlaytestArchive.read(directory, "captures.jsonl") : checked("captures.jsonl");
            return new String(data, StandardCharsets.UTF_8).lines().limit(MAX_RUN_TICKS)
                    .map(PlaytestJson::parseRecording).toList();
        } catch (IOException failure) { throw new Failure("MISSING_BLOCK", "capture index is unavailable"); }
    }
    Object image(String hash) throws IOException {
        if (!hash.matches("[a-f0-9]{64}")) throw new Failure("INVALID_PATH", "image hash required");
        String name = "captures/" + hash + ".png";
        if (captures().stream().noneMatch(c -> name.equals(PlaytestJson.string(c, "file"))))
            throw new Failure("MISSING_FRAME", "image is not indexed by this run");
        byte[] data = evidence == null ? PlaytestArchive.read(directory, name) : checked(name);
        if (data.length > PlaytestServer.MAX_CAPTURE_BODY || !hash.equals(PlaytestEvidence.hash(data)))
            throw new Failure("CHECKSUM_MISMATCH", "image hash differs from its frame attachment");
        return Map.of("hash", hash, "png", "data:image/png;base64," + Base64.getEncoder().encodeToString(data));
    }
}
