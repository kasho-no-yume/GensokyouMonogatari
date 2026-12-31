package com.bitsson.gensokyou.danmaku.program.playtest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.*;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Bounded M3 journal. Semantic core streams are separate from protocol receipts and image attachments. */
final class PlaytestRecord {
    static final long MAX_BYTES = 64L * 1024 * 1024;
    static final int CHUNK_TICKS = 40, MAX_CHECKPOINTS = 512;
    record Artifact(String file, String sha256, long bytes, String kind) {}
    record Chunk(String file, long from, long until, int count) {}
    record Cursor(long boundaries, long inputs, long events, long states, long projections, long auditEntries) {}
    record Saved(String id, long tick, String file, String sha256, Cursor cursor) {}
    record Parent(String run, String checkpoint, long tick, String checkpointHash, String priorKnowledge) {}
    private final Path directory;
    private final String schemaHash;
    private final long byteLimit, startTick;
    private final Parent parent;
    private final Map<String, Artifact> artifacts = new TreeMap<>();
    private final Map<String, MessageDigest> streams = new HashMap<>();
    private final List<Chunk> chunks = new ArrayList<>();
    private final List<Saved> checkpoints = new ArrayList<>();
    private final List<Object> buffer = new ArrayList<>();
    private long boundaries, auditEntries, bytes, lastTick;
    private int savedFrameImages;
    private boolean dirty, failed, sealed, closed;

    PlaytestRecord(Path directory, PlaytestSession session) throws IOException { this(directory, session, null, MAX_BYTES); }
    PlaytestRecord(Path directory, PlaytestSession session, Parent parent, long byteLimit) throws IOException {
        this.directory = directory; this.parent = parent; this.byteLimit = byteLimit;
        startTick = session.observe().tick(); lastTick = startTick - 1;
        schemaHash = PlaytestJson.digest(PlaytestJson.parse(Files.readString(Path.of("tools/data/danmaku_playtest.schema.json"), StandardCharsets.UTF_8)));
        Files.createDirectory(directory);
        write("scenario.json", PlaytestJson.encode(session.scenario()).getBytes(StandardCharsets.UTF_8), false, "core");
        boundary(session, session.lastBoundary());
        checkpoint(session);
        flush(session);
        session.boundarySink((s, b) -> {
            try {
                boundary(s, b);
                if ((b.tick() - startTick) % CHUNK_TICKS == 0) checkpoint(s);
            } catch (IOException failure) { failed = true; throw new UncheckedIOException(failure); }
        });
    }

    Path directory() { return directory; }
    void request(Object request) throws IOException {
        line("requests.jsonl", Map.of("kind", "PROTOCOL_REQUEST", "request", request), "provenance");
    }
    private Cursor cursor() { return new Cursor(boundaries, boundaries, boundaries, boundaries, boundaries, auditEntries); }

    private void boundary(PlaytestSession session, PlaytestSession.Boundary boundary) throws IOException {
        if (boundary.tick() != lastTick + 1) throw new IOException("record-boundary-gap");
        var state = Map.of("tick", boundary.tick(), "digest", session.stateDigest());
        line("boundaries.jsonl", boundary, "core");
        line("inputs.jsonl", boundary.inputs(), "core");
        line("events.jsonl", Map.of("tick", boundary.tick(), "facts", boundary.events(), "contacts", boundary.contacts()), "core");
        line("states.jsonl", state, "core");
        buffer.add(Map.of("tick", boundary.tick(), "boundary", boundary, "state", state,
                "projection", PlaytestEvidence.projection(session)));
        lastTick = boundary.tick(); boundaries++; dirty = true;
        if (buffer.size() == CHUNK_TICKS) flushChunk();
    }

    Saved checkpoint(PlaytestSession session) throws IOException {
        if (checkpoints.size() >= MAX_CHECKPOINTS) throw new Failure("CHECKPOINT_BUDGET", "at most 512 saved checkpoints per run");
        flushChunk();
        String id = String.format(Locale.ROOT, "c%08d-%04d", session.observe().tick(), checkpoints.size());
        String file = "states/" + id + ".json.gz";
        byte[] data = PlaytestArchive.compress(Map.of("checkpoint", session.checkpoint(), "cursor", cursor()));
        write(file, data, false, "checkpoint");
        var saved = new Saved(id, session.observe().tick(), file, PlaytestEvidence.hash(data), cursor());
        checkpoints.add(saved);
        return saved;
    }

    String capture(Frame frame, byte[] data) throws IOException {
        String file = "captures/" + frame.captureHash() + ".png";
        if (!Files.exists(directory.resolve(file))) write(file, data, false, "image");
        line("captures.jsonl", Map.of("frame", frame, "file", file), "provenance");
        savedFrameImages++;
        return file;
    }

    private void flushChunk() throws IOException {
        if (buffer.isEmpty() || !dirty) return;
        long from = lastTick - buffer.size() + 1;
        String file = String.format(Locale.ROOT, "projection/%08d.json.gz", from);
        write(file, PlaytestArchive.compress(Map.of("version", 1, "frames", buffer)), false, "core");
        var chunk = new Chunk(file, from, lastTick, buffer.size());
        if (!chunks.isEmpty() && chunks.getLast().file().equals(file)) chunks.set(chunks.size() - 1, chunk);
        else chunks.add(chunk);
        dirty = false;
        if (buffer.size() == CHUNK_TICKS) buffer.clear();
    }

    void flush(PlaytestSession session) throws IOException {
        var audit = session.audit();
        if (!failed) {
            for (; auditEntries < audit.size(); auditEntries++) line("provenance.jsonl", audit.get((int)auditEntries), "provenance");
            flushChunk();
        }
        var observation = session.observe();
        sealed = session.closed() || observation.status() == Status.FIRST_CONTACT;
        var manifest = new LinkedHashMap<String, Object>();
        manifest.put("version", VERSION); manifest.put("runtimeVersion", RUNTIME_VERSION); manifest.put("schemaHash", schemaHash);
        manifest.put("nativeFormats", session.formats());
        manifest.put("recordingLevel", "M3_REPLAY"); manifest.put("completeReplay", sealed && !failed && lastTick == observation.tick()
                && observation.status() != Status.INVALID && observation.status() != Status.INCOMPLETE);
        var missing = new ArrayList<String>();
        if (!sealed) missing.add("unsealed-recording");
        if (failed) missing.add("recording-failure");
        if (lastTick != observation.tick()) missing.add("incomplete-boundary-stream");
        if (observation.status() == Status.INVALID || observation.status() == Status.INCOMPLETE) missing.add(observation.reason());
        if (session.scenario().motion().calibration().equals("EXPERIMENTAL")) missing.add("in-game-motion-calibration");
        manifest.put("missing", missing);
        manifest.put("programHash", session.programHash()); manifest.put("scenarioHash", PlaytestJson.digest(session.scenario()));
        manifest.put("motionHash", PlaytestJson.digest(session.scenario().motion())); manifest.put("evaluationHash", PlaytestJson.digest(session.scenario().evaluation()));
        manifest.put("scenario", session.scenario()); manifest.put("observation", observation);
        manifest.put("priorKnowledge", session.priorKnowledge()); manifest.put("renderingNotCovered", PlaytestObservation.MISSING);
        manifest.put("capturedFrames", audit.stream().filter(e -> e instanceof Map<?, ?> m && "CAPTURED_FRAME".equals(m.get("kind"))).count());
        manifest.put("savedFrameImages", savedFrameImages);
        var evidence = new LinkedHashMap<String, Object>();
        evidence.put("version", 1); evidence.put("codeHash", PlaytestEvidence.codeHash()); evidence.put("sealed", sealed);
        evidence.put("comparisonContext", PlaytestEvidence.comparisonContext());
        evidence.put("startTick", startTick); evidence.put("endTick", lastTick); evidence.put("cursor", cursor());
        evidence.put("files", List.copyOf(artifacts.values())); evidence.put("chunks", List.copyOf(chunks));
        evidence.put("checkpoints", List.copyOf(checkpoints)); evidence.put("parent", parent);
        evidence.put("verificationScope", "FIXED_EFFECTIVE_INPUTS");
        evidence.put("imageCoverage", "SAMPLED_ATTACHMENTS");
        manifest.put("evidence", evidence);
        write("manifest.json", (PlaytestJson.encode(manifest) + "\n").getBytes(StandardCharsets.UTF_8), false, "manifest");
        closed = session.closed();
    }

    private void line(String file, Object value, String kind) throws IOException {
        write(file, (PlaytestJson.encode(value) + "\n").getBytes(StandardCharsets.UTF_8), true, kind);
    }
    private void write(String name, byte[] data, boolean append, String kind) throws IOException {
        if (closed && !name.equals("manifest.json")) throw new IOException("recording-sealed");
        Path path = directory.resolve(name);
        long previous = Files.exists(path) ? Files.size(path) : 0;
        long next = bytes - (append ? 0 : previous) + data.length;
        long reserve = kind.equals("manifest") ? 0 : Math.min(512 * 1024, byteLimit / 4);
        if (next > byteLimit - reserve) { failed = true; throw new IOException("record-byte-budget"); }
        Files.createDirectories(path.getParent());
        if (append) Files.write(path, data, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        else PlaytestArchive.atomic(path, data);
        bytes = next;
        if (!kind.equals("manifest")) {
            MessageDigest digest;
            try { digest = streams.computeIfAbsent(name, key -> {
                try { return MessageDigest.getInstance("SHA-256"); }
                catch (java.security.NoSuchAlgorithmException failure) { throw new IllegalStateException(failure); }
            }); } catch (RuntimeException failure) { throw new IOException(failure); }
            if (!append) digest.reset();
            digest.update(data);
            try { artifacts.put(name, new Artifact(name, HexFormat.of().formatHex(((MessageDigest)digest.clone()).digest()), append ? previous + data.length : data.length, kind)); }
            catch (CloneNotSupportedException failure) { throw new IOException("digest provider cannot snapshot a journal", failure); }
        }
    }
}
