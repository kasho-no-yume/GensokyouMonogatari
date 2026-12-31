package com.bitsson.gensokyou.danmaku.program.playtest;

import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** A calibrated label requires the accepted local traces, frozen plan, model source and parameters. */
final class PlaytestCalibrationEvidence {
    private static final JsonObject ACCEPTED = load();
    private PlaytestCalibrationEvidence() {}

    static String status(PlaytestTypes.MotionProfile profile) {
        if (ACCEPTED == null) return "EXPERIMENTAL";
        var hashes = ACCEPTED.getAsJsonObject("profileParameterHashes");
        var expected = hashes.get(Boolean.toString(profile.inertia()));
        return expected != null && expected.getAsString().equals(parameterHash(profile))
                ? "CALIBRATED_OPEN_AIR_V1" : "EXPERIMENTAL";
    }

    static String parameterHash(PlaytestTypes.MotionProfile profile) {
        JsonObject parameters = PlaytestJson.tree(profile).getAsJsonObject();
        parameters.remove("calibration");
        return PlaytestJson.digest(parameters);
    }

    static String modelHash() throws java.io.IOException {
        return PlaytestJson.digest(Files.readString(Path.of("src/test/java/com/bitsson/gensokyou/danmaku/program/playtest/PlaytestMotion.java"),
                StandardCharsets.UTF_8).replace("\r\n", "\n"));
    }

    private static JsonObject load() {
        try {
            var proof = PlaytestJson.parse(Files.readString(Path.of("tools/data/danmaku_playtest_calibration_acceptance.json"), StandardCharsets.UTF_8));
            if (!proof.get("accepted").getAsBoolean() || !proof.get("passed").getAsBoolean()
                    || !proof.get("runtimeVersion").getAsString().equals(PlaytestTypes.RUNTIME_VERSION)
                    || !proof.get("modelSourceHash").getAsString().equals(modelHash())) return null;
            var plan = PlaytestJson.parse(Files.readString(Path.of("tools/data/danmaku_playtest_calibration.json"), StandardCharsets.UTF_8));
            if (!proof.get("planHash").getAsString().equals(PlaytestJson.digest(plan))) return null;
            if (!plan.get("minecraft").getAsString().equals(System.getProperty("gensokyou.playtestMinecraft", "unknown"))
                    || !plan.get("neoforge").getAsString().equals(System.getProperty("gensokyou.playtestNeoForge", "unknown"))) return null;
            int cases = plan.getAsJsonArray("cases").size() * plan.getAsJsonArray("inertia").size();
            if (proof.get("caseCount").getAsInt() != cases || proof.get("clientSamples").getAsInt() != cases * plan.get("ticksPerCase").getAsInt()
                    || proof.get("serverSamples").getAsInt() < 1 || proof.get("serverUnmatched").getAsInt() != 0
                    || proof.get("maxPositionError").getAsDouble() > plan.get("positionMaxError").getAsDouble()
                    || proof.get("maxVelocityError").getAsDouble() > plan.get("velocityMaxError").getAsDouble()
                    || proof.get("maxAabbError").getAsDouble() > plan.get("aabbFaceMaxError").getAsDouble()) return null;
            String trace = proof.get("trace").getAsString();
            if (!trace.matches("[a-f0-9-]{36}")) return null;
            Path root = Path.of("build/agent-temp/danmaku-playtest/calibration-client/traces").resolve(trace);
            if (!proof.get("clientTraceHash").getAsString().equals(PlaytestJson.digest(Files.readString(root.resolve("client.jsonl"), StandardCharsets.UTF_8)))
                    || !proof.get("serverTraceHash").getAsString().equals(PlaytestJson.digest(Files.readString(root.resolve("server.jsonl"), StandardCharsets.UTF_8))))
                return null;
            return proof;
        } catch (java.io.IOException | RuntimeException missingOrStale) { return null; }
    }
}
