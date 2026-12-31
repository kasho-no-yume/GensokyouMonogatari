package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.ProgramDefinition;
import com.bitsson.gensokyou.danmaku.program.OperationNode;
import com.bitsson.gensokyou.danmaku.program.author.StandardProgramOperations;
import com.bitsson.gensokyou.danmaku.program.gameplay.BossProgramSettings;
import com.bitsson.gensokyou.danmaku.program.ops.OperationLibrary;
import com.bitsson.gensokyou.danmaku.program.ops.Paths;
import com.bitsson.gensokyou.danmaku.program.server.DanmakuWorldRuntime;
import com.bitsson.gensokyou.danmaku.program.server.EmissionPlan;
import com.bitsson.gensokyou.danmaku.program.server.ProgramSession;
import com.bitsson.gensokyou.danmaku.program.server.ProgramSessionCodec;
import com.google.gson.JsonElement;
import java.io.IOException;
import java.lang.reflect.Array;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Stable semantic encoding: unordered maps/sets are sorted, program definitions are identified by hash. */
final class PlaytestEvidence {
    private PlaytestEvidence() {}
    static Object stable(Object value) { return stable(value, new IdentityHashMap<>()); }
    private static Object stable(Object value, IdentityHashMap<EmissionPlan, String> plans) {
        if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean) return value;
        if (value instanceof Enum<?> e) return e.name();
        if (value instanceof UUID id) return id.toString();
        if (value instanceof ProgramDefinition d) return Map.of("definitionHash", d.hash());
        if (value instanceof Paths.Segments path) return stable(OperationLibrary.PathSpec.segments(path.segments(), path.tail()), plans);
        // Every member carries its whole immutable batch. Hash it once per boundary, independent of object sharing.
        if (value instanceof EmissionPlan plan) return Map.of("planHash", plans.computeIfAbsent(plan,
                p -> PlaytestJson.digest(recordFields(p, plans))));
        if (value instanceof JsonElement) return value;
        if (value instanceof Map<?, ?> map) return map.entrySet().stream()
                .map(e -> Arrays.asList(stable(e.getKey(), plans), stable(e.getValue(), plans)))
                .sorted(Comparator.comparing(e -> PlaytestJson.encode(e.getFirst()))).toList();
        if (value instanceof Set<?> set) return set.stream().map(v -> stable(v, plans))
                .sorted(Comparator.comparing(PlaytestJson::encode)).toList();
        if (value instanceof Collection<?> list) return list.stream().map(v -> stable(v, plans)).toList();
        if (value.getClass().isArray()) {
            var result = new ArrayList<>();
            for (int i = 0; i < Array.getLength(value); i++) result.add(stable(Array.get(value, i), plans));
            return result;
        }
        if (value instanceof Record record) return recordFields(record, plans);
        throw new IllegalArgumentException("unsupported evidence value: " + value.getClass().getName());
    }
    private static Object recordFields(Record value, IdentityHashMap<EmissionPlan, String> plans) {
        var result = new TreeMap<String, Object>();
        result.put("@type", value.getClass().getName());
        try {
            for (var field : value.getClass().getRecordComponents()) {
                var accessor = field.getAccessor(); accessor.setAccessible(true);
                result.put(field.getName(), stable(accessor.invoke(value), plans));
            }
        } catch (ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
        return result;
    }
    static String digest(Object value) { return PlaytestJson.digest(stable(value)); }
    static Object projection(PlaytestSession session) {
        var value = PlaytestJson.tree(PlaytestProjection.capture(session)).getAsJsonObject();
        value.remove("observationId");
        value.remove("controlEpoch");
        value.remove("role");
        return value;
    }
    static String codeHash() { return Version.HASH; }
    static Map<String, Object> formats(ProgramDefinition definition) {
        var operations = definition.nodes().stream().filter(OperationNode.class::isInstance).map(OperationNode.class::cast)
                .map(op -> op.operationId() + "@" + op.schemaVersion()).distinct().sorted().toList();
        return Map.of("definition", definition.schemaVersion(), "operations", operations, "session", Version.SESSION,
                "checkpoint", PlaytestCheckpoint.FORMAT);
    }
    // Read the version word after the magic from an actual native encode; the codec owns the payload.
    private static int currentSessionFormat() {
        var world = new PlaytestWorld(PlaytestTypes.Scenario.standard("probe", 1));
        var runtime = new DanmakuWorldRuntime(PlaytestTypes.DIMENSION, BossProgramSettings.standard().runtime(), world);
        runtime.advance(0);
        var empty = new ProgramSession.Snapshot(runtime.checkpoint(), 1, List.of());
        return java.nio.ByteBuffer.wrap(ProgramSessionCodec.encode(empty, StandardProgramOperations.limits())).getInt(4);
    }
    static Map<String, Object> comparisonContext() {
        return Map.of("version", 1, "runtimeHash", Version.COMPARISON_HASH,
                "runtimeScope", "NATIVE_SOURCES_EXCLUDING_CONTENT_V1",
                "seedSemantics", "PROGRAM_DEFINITION_EMBEDDED_V1",
                "evaluationRulesHash", Version.ENTRIES.get(PlaytestEvaluation.FILE));
    }
    static String comparisonHash(Map<String, String> entries) {
        var runtime = new TreeMap<>(entries);
        runtime.keySet().removeIf(path -> path.startsWith("src/main/java/com/bitsson/gensokyou/danmaku/program/content/"));
        return PlaytestJson.digest(runtime);
    }
    private static final class Version {
        static final int SESSION = currentSessionFormat();
        static final Map<String, String> ENTRIES = fingerprint();
        static final String HASH = PlaytestJson.digest(ENTRIES);
        static final String COMPARISON_HASH = comparisonHash(ENTRIES);
        private static Map<String, String> fingerprint() {
            var entries = new TreeMap<String, String>();
            entries.put("@minecraft", System.getProperty("gensokyou.playtestMinecraft", "unreported"));
            entries.put("@neoforge", System.getProperty("gensokyou.playtestNeoForge", "unreported"));
            for (String file : List.of(PlaytestSources.FILE, PlaytestEvaluation.FILE)) {
                try { entries.put(file, hash(Files.readAllBytes(Path.of(file)))); }
                catch (IOException failure) { throw new IllegalStateException("evidence rules fingerprint unavailable", failure); }
            }
            for (String name : List.of("src/main/java/com/bitsson/gensokyou/danmaku/program",
                    "src/test/java/com/bitsson/gensokyou/danmaku/program/playtest")) {
                try (var paths = Files.walk(Path.of(name))) {
                    for (Path path : paths.filter(p -> p.toString().endsWith(".java") && !p.getFileName().toString().endsWith("Test.java")).sorted().toList())
                        entries.put(path.toString().replace('\\', '/'), hash(Files.readAllBytes(path)));
                } catch (IOException failure) { throw new IllegalStateException("evidence source fingerprint unavailable", failure); }
            }
            return Collections.unmodifiableMap(entries);
        }
    }
    static String hash(byte[] bytes) {
        try { return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (java.security.NoSuchAlgorithmException failure) { throw new IllegalStateException(failure); }
    }
}
