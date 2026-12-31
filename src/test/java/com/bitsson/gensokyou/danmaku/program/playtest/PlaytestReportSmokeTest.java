package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.author.CardProgram;
import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

/** Short, independently verified measurement samples; kept separate from the frozen 34-case matrix. */
class PlaytestReportSmokeTest {
    private static Map<String, Object> run(Path root, String label, Scenario scenario, CardProgram.Compiled program, Input first) throws Exception {
        String id = UUID.randomUUID().toString(); PlaytestSession.Boundary minimum;
        try (var session = new PlaytestSession(scenario, program)) {
            session.priorKnowledge("FAMILIAR_SCORE"); session.diagnosticAccess("report-margin-smoke");
            var record = new PlaytestRecord(root.resolve(id), session);
            while (session.observe().tick() < 128) {
                var o = session.observe();
                int hold = 4;
                var step = new Step("smoke-" + o.tick(), o.observationId(), o.tick(), o.controlEpoch(), o.tick() < 8 ? first : Input.NEUTRAL, hold);
                session.step(step); record.request(step); record.flush(session);
            }
            minimum = session.history().stream().filter(b -> b.routeMargin().minimum() != null)
                    .min(Comparator.comparingDouble(b -> b.routeMargin().minimum().margin())).orElseThrow();
            if (label.equals("safe")) assertEquals(11.6, minimum.routeMargin().minimum().margin(), 1e-10);
            if (label.equals("wall")) assertEquals(7.5, minimum.routeMargin().minimum().margin(), 1e-10);
            if (label.equals("contact")) assertTrue(minimum.routeMargin().minimum().margin() < 0);
            session.close(); record.flush(session);
        }
        var archive = new PlaytestReplay(root, id); var verified = archive.verify(program);
        assertEquals("VERIFIED", verified.status(), verified.toString());
        var receipt = Map.of("runId", id, "codeHash", PlaytestEvidence.codeHash(), "endTick", 128, "deadlineTick", 128,
                "verification", Map.of("status", verified.status(), "scope", verified.scope(), "verifiedTicks", verified.verifiedTicks(), "totalTicks", 129, "done", true));
        Files.writeString(root.resolve(id + ".verification.json"), PlaytestJson.encode(receipt) + "\n", StandardCharsets.UTF_8);
        return Map.of("label", label, "runId", id, "deadlineTick", 128, "minimumTick", minimum.tick(), "minimum", minimum.routeMargin().minimum());
    }

    @Test void fourShortRecordedSamplesProvePositiveNegativeClippedAndFormalCardMeasurements() throws Exception {
        Path root = Path.of("build/agent-temp/danmaku-playtest/tests/report-smoke-" + UUID.randomUUID()); Files.createDirectories(root);
        var d = PlaytestRuntimeTest.diagnostic();
        var blocked = new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(), d.motion(), d.evaluation(), d.role(), d.endPolicy(), d.maxTicks(), List.of(new Box(-2, 80, 6, 2, 83, 7)));
        var samples = List.of(run(root, "safe", d, PlaytestFixtures.escape(), Input.NEUTRAL),
                run(root, "contact", d, PlaytestFixtures.stationary(new Vec3(1, 1, 14), false, false, 0, 1), new Input(0, 1, 0, false, 0, 0)),
                run(root, "wall", blocked, PlaytestFixtures.stationary(new Vec3(0, 1, 0), true, false, 0, 5), Input.NEUTRAL),
                run(root, "formal", Scenario.standard("rumia", 1), Scenario.standard("rumia", 1).formalCard().program(), Input.NEUTRAL));
        var index = Map.of("scope", "DIAGNOSTIC_MEASUREMENT_SMOKE", "root", root.toString().replace('\\', '/'), "samples", samples);
        Files.writeString(root.resolve("index.json"), PlaytestJson.encode(index) + "\n", StandardCharsets.UTF_8);
        Files.writeString(Path.of("build/agent-temp/danmaku-playtest/tests/report-smoke-latest.json"), PlaytestJson.encode(index) + "\n", StandardCharsets.UTF_8);
    }
}
