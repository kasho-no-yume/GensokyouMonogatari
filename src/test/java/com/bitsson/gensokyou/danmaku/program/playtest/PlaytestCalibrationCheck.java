package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Replays measured keyboard inputs without correcting the model at each observed frame. */
public final class PlaytestCalibrationCheck {
    public record CaseReport(String name, int clientSamples, int serverSamples, int serverUnmatched,
                              double maxPositionError, double maxVelocityError, double maxAabbError,
                              int sprintMismatches, boolean passed) {}
    private PlaytestCalibrationCheck() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 0) throw new IllegalArgumentException("this check uses the isolated calibration directory");
        Path root = Path.of("build/agent-temp/danmaku-playtest/calibration-client");
        var latest = PlaytestJson.parse(Files.readString(root.resolve("latest.json"), StandardCharsets.UTF_8));
        if (!latest.get("complete").getAsBoolean()) throw new IllegalStateException("capture is incomplete");
        String id = latest.get("traceDirectory").getAsString();
        if (!id.matches("[a-f0-9-]{36}")) throw new IllegalStateException("invalid capture identity");
        Path trace = root.resolve("traces").resolve(id);
        var plan = PlaytestJson.parse(Files.readString(Path.of("tools/data/danmaku_playtest_calibration.json"), StandardCharsets.UTF_8));
        Map<String, List<JsonObject>> clients = rows(trace.resolve("client.jsonl"));
        Map<String, List<JsonObject>> servers = rows(trace.resolve("server.jsonl"));
        var reports = new ArrayList<CaseReport>();
        var unmatchedExamples = new ArrayList<Object>();
        for (var name : plan.getAsJsonArray("cases")) for (var inertiaValue : plan.getAsJsonArray("inertia")) {
            boolean inertia = inertiaValue.getAsBoolean();
            String key = name.getAsString() + ":inertia-" + inertia;
            var client = clients.getOrDefault(key, List.of());
            var server = servers.getOrDefault(key, List.of());
            double positionError = 0, velocityError = 0, aabbError = 0;
            int sprintErrors = 0;
            Body model = client.isEmpty() ? null : body(client.getFirst().getAsJsonObject("before"));
            for (int i = 0; i < client.size(); i++) {
                var sample = client.get(i);
                if (sample.get("step").getAsInt() != i) throw new IllegalStateException("missing client tick in " + key);
                var after = sample.getAsJsonObject("after");
                if (after.get("creative").getAsBoolean() || after.get("spectator").getAsBoolean()
                        || !after.get("flying").getAsBoolean()) throw new IllegalStateException("invalid survival flight capture");
                if (Math.abs(after.get("flyingSpeed").getAsDouble() - .05) > 1e-7)
                    throw new IllegalStateException("capture uses a non-default flight speed");
                model = PlaytestMotion.advance(model, input(sample.getAsJsonObject("input")), MotionProfile.airborne(inertia));
                Body actual = body(after);
                positionError = Math.max(positionError, model.feet().subtract(actual.feet()).length());
                velocityError = Math.max(velocityError, model.velocity().subtract(actual.velocity()).length());
                aabbError = Math.max(aabbError, boxError(new Box(model.box(MotionProfile.airborne(inertia))), after.getAsJsonObject("aabb")));
                if (model.sprinting() != actual.sprinting()) sprintErrors++;
            }
            int unmatched = 0;
            int window = plan.get("serverAlignmentWindowTicks").getAsInt();
            for (var sample : server) {
                long time = sample.get("gameTime").getAsLong();
                var actual = sample.getAsJsonObject("body");
                double best = Double.POSITIVE_INFINITY;
                for (var candidate : client) {
                    if (Math.abs(candidate.get("gameTime").getAsLong() - time) > window) continue;
                    for (String boundary : List.of("before", "after")) {
                        var state = candidate.getAsJsonObject(boundary);
                        best = Math.min(best, boxError(box(state.getAsJsonObject("aabb")), actual.getAsJsonObject("aabb")));
                    }
                }
                if (best > plan.get("aabbFaceMaxError").getAsDouble()) {
                    unmatched++;
                    if (unmatchedExamples.size() < 20) unmatchedExamples.add(Map.of("case", key, "gameTime", time,
                            "body", actual, "bestError", Double.isFinite(best) ? best : -1));
                }
            }
            boolean passed = client.size() == plan.get("ticksPerCase").getAsInt() && !server.isEmpty() && unmatched == 0
                    && positionError <= plan.get("positionMaxError").getAsDouble()
                    && velocityError <= plan.get("velocityMaxError").getAsDouble()
                    && aabbError <= plan.get("aabbFaceMaxError").getAsDouble() && sprintErrors == 0;
            reports.add(new CaseReport(key, client.size(), server.size(), unmatched, positionError, velocityError, aabbError, sprintErrors, passed));
        }
        boolean passed = reports.stream().allMatch(CaseReport::passed);
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("version", VERSION); report.put("runtimeVersion", RUNTIME_VERSION);
        report.put("trace", id); report.put("planHash", PlaytestJson.digest(plan));
        report.put("modelSourceHash", PlaytestCalibrationEvidence.modelHash());
        report.put("profileParameterHashes", Map.of("true", PlaytestCalibrationEvidence.parameterHash(MotionProfile.airborne(true)),
                "false", PlaytestCalibrationEvidence.parameterHash(MotionProfile.airborne(false))));
        report.put("clientTraceHash", PlaytestJson.digest(Files.readString(trace.resolve("client.jsonl"), StandardCharsets.UTF_8)));
        report.put("serverTraceHash", PlaytestJson.digest(Files.readString(trace.resolve("server.jsonl"), StandardCharsets.UTF_8)));
        report.put("passed", passed); report.put("profileStatus", MotionProfile.airborne(true).calibration());
        report.put("cases", reports); report.put("serverUnmatchedExamples", unmatchedExamples);
        Path out = root.resolve("analysis").resolve(id + ".json");
        Files.createDirectories(out.getParent());
        Files.writeString(out, PlaytestJson.encode(report) + "\n", StandardCharsets.UTF_8);
        reports.forEach(value -> System.out.printf(java.util.Locale.ROOT,
                "%s pos=%.8f vel=%.8f aabb=%.8f serverUnmatched=%d pass=%s%n", value.name(),
                value.maxPositionError(), value.maxVelocityError(), value.maxAabbError(), value.serverUnmatched(), value.passed()));
        System.out.println("Calibration report: " + out + " passed=" + passed);
        if (!passed) throw new IllegalStateException("motion/sample calibration does not meet the frozen plan");
    }

    private static Map<String, List<JsonObject>> rows(Path path) throws Exception {
        Map<String, List<JsonObject>> result = new LinkedHashMap<>();
        try (var lines = Files.lines(path, StandardCharsets.UTF_8)) {
            lines.forEach(line -> {
                JsonObject row = PlaytestJson.parse(line);
                result.computeIfAbsent(row.get("case").getAsString(), ignored -> new ArrayList<>()).add(row);
            });
        }
        return result;
    }
    private static Input input(JsonObject value) {
        return new Input(value.get("forward").getAsDouble(), value.get("right").getAsDouble(), value.get("up").getAsDouble(),
                value.get("sprint").getAsBoolean(), value.get("yawRate").getAsDouble(), value.get("pitchRate").getAsDouble());
    }
    private static Body body(JsonObject value) {
        return new Body(vec(value.getAsJsonObject("feet")), vec(value.getAsJsonObject("velocity")),
                value.get("yaw").getAsDouble(), value.get("pitch").getAsDouble(), value.get("sprinting").getAsBoolean());
    }
    private static Vec3 vec(JsonObject value) {
        return new Vec3(value.get("x").getAsDouble(), value.get("y").getAsDouble(), value.get("z").getAsDouble());
    }
    private static Box box(JsonObject value) {
        return new Box(value.get("minX").getAsDouble(), value.get("minY").getAsDouble(), value.get("minZ").getAsDouble(),
                value.get("maxX").getAsDouble(), value.get("maxY").getAsDouble(), value.get("maxZ").getAsDouble());
    }
    private static double boxError(Box expected, JsonObject value) {
        Box actual = box(value);
        return Math.max(Math.max(Math.max(Math.abs(expected.minX() - actual.minX()), Math.abs(expected.minY() - actual.minY())),
                        Math.max(Math.abs(expected.minZ() - actual.minZ()), Math.abs(expected.maxX() - actual.maxX()))),
                Math.max(Math.abs(expected.maxY() - actual.maxY()), Math.abs(expected.maxZ() - actual.maxZ())));
    }
}
