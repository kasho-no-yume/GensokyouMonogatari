package com.bitsson.gensokyou.danmaku.program.playtest;

import com.google.gson.JsonObject;
import java.util.List;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Provenance only. Matrix metadata cannot set positions, advance time or change run quotas. */
record PlaytestMatrixBinding(int version, String batchId, String configHash, String evaluationHash,
                             String planHash, String caseId, String suite, long deadlineTick) {
    PlaytestMatrixBinding {
        identifier(caseId);
        if (version != 1 || batchId == null || !batchId.matches("[a-f0-9-]{36}")
                || !List.of("SMOKE", "STANDARD").contains(suite) || deadlineTick < 1 || deadlineTick >= MAX_RUN_TICKS)
            throw new Failure("INVALID_MATRIX_BINDING", "bounded matrix case metadata required");
        for (String hash : List.of(configHash, evaluationHash, planHash))
            if (!hash.matches("[a-f0-9]{64}")) throw new Failure("INVALID_MATRIX_BINDING", "matrix hashes must be SHA-256");
    }
    static PlaytestMatrixBinding parse(JsonObject object) {
        PlaytestJson.fields(object, "version", "batchId", "configHash", "evaluationHash", "planHash", "caseId", "suite", "deadlineTick");
        return new PlaytestMatrixBinding(PlaytestJson.integer(object, "version"), PlaytestJson.string(object, "batchId"),
                PlaytestJson.string(object, "configHash"), PlaytestJson.string(object, "evaluationHash"), PlaytestJson.string(object, "planHash"),
                PlaytestJson.string(object, "caseId"), PlaytestJson.string(object, "suite"), PlaytestJson.whole(object, "deadlineTick"));
    }
}
