package com.bitsson.gensokyou.danmaku.program.playtest;

import org.junit.jupiter.api.Test;

import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestJsonTest {
    @Test void defaultsAreExplicitInResolvedScenario() {
        var scenario = PlaytestJson.scenario(PlaytestJson.parse("{\"version\":1,\"owner\":\"rumia\",\"card\":1}"));
        assertEquals(Scenario.standard("rumia", 1), scenario);
        assertEquals(MotionProfile.airborne(true).calibration(), scenario.motion().calibration());
        assertEquals(4, scenario.evaluation().reactionTicks());
    }

    @Test void invalidTypesFractionsNaNUnknownFieldsAndDuplicateKeysAreRejected() {
        for (String value : new String[]{
                "{\"version\":1,\"owner\":\"rumia\",\"card\":1.5}",
                "{\"version\":1,\"owner\":\"rumia\",\"card\":\"1\"}",
                "{\"version\":1,\"owner\":\"rumia\",\"card\":1,\"groundTop\":1e999}",
                "{\"version\":1,\"owner\":\"rumia\",\"card\":1,\"output\":\"../../bad\"}",
                "{\"version\":1,\"version\":2,\"owner\":\"rumia\",\"card\":1}",
                "{version:1,owner:'rumia',card:1}",
                "{\"version\":1,\"owner\":\"rumia\",\"card\":1} {}"}) {
            assertThrows(Failure.class, () -> PlaytestJson.scenario(PlaytestJson.parse(value)), value);
        }
    }

    @Test void actionCannotTeleportOrSmuggleUnknownInput() {
        String prefix = "{\"requestId\":\"r1\",\"observationId\":\"1:0\",\"expectedTick\":0,\"controlEpoch\":1,\"holdTicks\":4,";
        assertThrows(Failure.class, () -> PlaytestJson.step(PlaytestJson.parse(prefix + "\"input\":{\"position\":[0,0,0]}}")));
        var step = PlaytestJson.step(PlaytestJson.parse(prefix + "\"input\":{\"right\":1}}"));
        assertEquals(1, step.input().right());
        assertEquals(0, step.input().forward());
    }

    @Test void canonicalEncodingSortsObjectFields() {
        assertEquals("{\"a\":1,\"b\":2}", PlaytestJson.encode(PlaytestJson.parse("{\"b\":2,\"a\":1}")));
    }

    @Test void directReferenceInputsUseTheSameSemanticZeroAsJsonAndReplay() {
        var input = new Input(-0.0, -0.0, -0.0, false, -0.0, -0.0);
        assertEquals(Input.NEUTRAL, input);
        assertEquals(PlaytestJson.encode(Input.NEUTRAL), PlaytestJson.encode(input));
        assertEquals(input, PlaytestJson.GSON.fromJson(PlaytestJson.parseRecording(PlaytestJson.encode(input)), Input.class));
    }
}
