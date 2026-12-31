package com.bitsson.gensokyou.danmaku.program.playtest;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestProtocolTest {
    @Test void recordPropertiesMatchTheFrozenSchema() throws Exception {
        var defs = json("danmaku_playtest.schema.json").getAsJsonObject("$defs");
        fields(defs, "input", Input.class); fields(defs, "resolvedBody", Body.class);
        fields(defs, "box", Box.class); fields(defs, "motionProfile", MotionProfile.class);
        fields(defs, "evaluationProfile", Evaluation.class); fields(defs, "scenario", Scenario.class);
        fields(defs, "step", Step.class); fields(defs, "observation", PlaytestSession.Observation.class);
        fields(defs, "frame", Frame.class);
        fields(defs, "fact", PlaytestSession.Fact.class); fields(defs, "contact", PlaytestCollision.Contact.class);
        var evidence = json("danmaku_playtest_evidence.schema.json").getAsJsonObject("$defs");
        fields(evidence, "checkpoint", PlaytestCheckpoint.class); fields(evidence, "state", PlaytestCheckpoint.State.class);
        fields(evidence, "protocol", PlaytestCheckpoint.Protocol.class); fields(evidence, "pending", PlaytestCheckpoint.Pending.class);
        fields(evidence, "checkpointCursor", PlaytestCheckpoint.Cursor.class); fields(evidence, "cursor", PlaytestRecord.Cursor.class);
        fields(evidence, "saved", PlaytestRecord.Saved.class); fields(evidence, "artifact", PlaytestRecord.Artifact.class);
        fields(evidence, "chunk", PlaytestRecord.Chunk.class); fields(evidence, "parent", PlaytestRecord.Parent.class);
        assertEquals(json("danmaku_playtest_strategy.schema.json").getAsJsonObject("properties").keySet(),
                Arrays.stream(PlaytestStrategy.Config.class.getRecordComponents()).map(java.lang.reflect.RecordComponent::getName).collect(Collectors.toSet()));
    }

    @Test void frozenPilotStillNamesTheActualDefinition() throws Exception {
        var pilot = json("danmaku_playtest_pilot.json");
        var card = Scenario.standard(pilot.get("owner").getAsString(), pilot.get("card").getAsInt()).formalCard();
        assertEquals(pilot.get("programHash").getAsString(), card.program().definition().hash());
        assertEquals("NOT_EVALUATED", pilot.get("difficultyVerdict").getAsString());
    }

    @Test void changedMotionParametersLoseTheCalibratedLabel() {
        var standard = MotionProfile.airborne(true);
        var changed = new MotionProfile("different-profile", true, "EXPERIMENTAL", .1F, .98F, .91F, .6, .3, 1.8, 1.62);
        assertEquals("EXPERIMENTAL", PlaytestCalibrationEvidence.status(changed));
        assertNotEquals(PlaytestCalibrationEvidence.parameterHash(standard), PlaytestCalibrationEvidence.parameterHash(changed));
    }

    @Test void matchingLocalCaptureEnablesTheCalibratedLabel() throws Exception {
        var proof = json("danmaku_playtest_calibration_acceptance.json");
        Path trace = Path.of("build/agent-temp/danmaku-playtest/calibration-client/traces").resolve(proof.get("trace").getAsString());
        if (Files.isRegularFile(trace.resolve("client.jsonl")) && Files.isRegularFile(trace.resolve("server.jsonl"))) {
            assertEquals("CALIBRATED_OPEN_AIR_V1", MotionProfile.airborne(true).calibration());
            assertEquals("CALIBRATED_OPEN_AIR_V1", MotionProfile.airborne(false).calibration());
        } else {
            assertEquals("EXPERIMENTAL", MotionProfile.airborne(true).calibration());
        }
    }

    private static JsonObject json(String name) throws Exception {
        return PlaytestJson.parse(Files.readString(Path.of("tools/data").resolve(name), StandardCharsets.UTF_8));
    }
    private static void fields(JsonObject defs, String name, Class<?> record) {
        Set<String> actual = Arrays.stream(record.getRecordComponents()).map(java.lang.reflect.RecordComponent::getName).collect(Collectors.toSet());
        assertEquals(defs.getAsJsonObject(name).getAsJsonObject("properties").keySet(), actual, name);
    }
}
