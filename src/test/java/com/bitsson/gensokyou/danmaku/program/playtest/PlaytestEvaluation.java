package com.bitsson.gensokyou.danmaku.program.playtest;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Frozen measurement rules; changes require a new evidence profile, independently of card outcomes. */
final class PlaytestEvaluation {
    static final String FILE = "tools/data/danmaku_playtest_evaluation.json";
    private static final JsonObject RULES = load();
    static final double NEAR_MISS_BAND = PlaytestJson.number(RULES, "nearMissBand", .35);
    static final int EPISODE_GAP = PlaytestJson.integer(RULES, "episodeMaximumContactGapTicks");
    static final double LOCAL_RADIUS = PlaytestJson.number(RULES, "localRadius", 2);
    static final double ARENA_RADIUS = PlaytestJson.number(RULES, "arenaRadius", 32);
    private PlaytestEvaluation() {}
    static JsonObject rules() { return RULES.deepCopy(); }
    private static JsonObject load() {
        try {
            var rules = PlaytestJson.parseRecording(Files.readString(Path.of(FILE), StandardCharsets.UTF_8));
            if (PlaytestJson.integer(rules, "version") != 1 || !PlaytestJson.string(rules, "id").equals("geometric-evidence-v1")
                    || PlaytestJson.number(rules, "nearMissBand", -1) != .35
                    || PlaytestJson.integer(rules, "episodeMaximumContactGapTicks") != 1
                    || PlaytestJson.number(rules, "localRadius", -1) != 2 || PlaytestJson.number(rules, "arenaRadius", -1) != 32)
                throw new Failure("INVALID_EVALUATION_RULES", "v1 geometry rules differ from their frozen contract");
            return rules;
        } catch (IOException failure) { throw new IllegalStateException("frozen evaluation rules unavailable", failure); }
    }
}
