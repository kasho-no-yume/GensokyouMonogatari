package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.OperationNode;
import com.bitsson.gensokyou.danmaku.program.content.BossProgramCards;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

/** Registry-driven one-cycle smoke; target-capture and runtime failures remain per-card evidence. */
class PlaytestRegistrySmokeTest {
    @Test void everyRegisteredCardRunsWithARealSyntheticTarget() throws Exception {
        Path root = Path.of("build/agent-temp/danmaku-playtest/tests/registry-smoke-" + UUID.randomUUID());
        Files.createDirectories(root);
        var decks = BossProgramCards.all();
        int planned = decks.stream().mapToInt(d -> d.cards().size()).sum();
        var rows = new ArrayList<Map<String, Object>>();
        for (var deck : decks) for (var card : deck.cards()) {
            var row = new LinkedHashMap<String, Object>();
            row.put("owner", deck.ownerId()); row.put("card", card.index());
            row.put("programHash", card.program().definition().hash()); row.put("cycleTicks", card.cycleTicks());
            long deadline = ((card.cycleTicks() + 23L) / 24) * 24;
            row.put("deadlineTick", deadline); row.put("scope", "ONE_CYCLE_SMOKE");
            try (var session = new PlaytestSession(Scenario.standard(deck.ownerId(), card.index()))) {
                session.priorKnowledge("FAMILIAR_SCORE");
                row.put("scenario", session.scenario());
                var world = new PlaytestWorld(session.scenario());
                assertTrue(world.players().stream().anyMatch(p -> p.alive() && !p.creative() && !p.spectator()));
                while (session.observe().tick() < deadline && session.observe().status() == Status.ACTIVE)
                    PlaytestRuntimeTest.act(session, "registry-" + session.observe().tick(), Input.NEUTRAL, 20);
                var history = session.history();
                var facts = history.stream().flatMap(b -> b.events().stream()).toList();
                var captures = facts.stream().filter(f -> f.kind().equals("TARGETS")).toList();
                var samples = facts.stream().filter(f -> f.kind().equals("TARGET_SAMPLE")).toList();
                boolean requiresCapture = card.program().definition().nodes().stream().anyMatch(node ->
                        node instanceof OperationNode op && op.operationId().equals("gensokyou:server_capture"));
                var rejects = new TreeMap<String, Long>();
                facts.stream().filter(f -> f.kind().equals("REJECT")).forEach(f -> rejects.merge(f.reason(), 1L, Long::sum));
                row.put("endTick", session.observe().tick()); row.put("terminalStatus", session.observe().status());
                row.put("reason", session.observe().reason()); row.put("requiresCapture", requiresCapture);
                row.put("targetSamples", samples.size()); row.put("captureFacts", captures);
                row.put("emptyTargetCaptures", captures.stream().filter(f -> f.targets().isEmpty()).count());
                row.put("generatedMembers", history.stream().mapToLong(b -> b.sources().generated().publicMembers()
                        + b.sources().generated().personalMembers() + b.sources().generated().unknownMembers()).sum());
                row.put("peakLive", history.stream().mapToInt(PlaytestSession.Boundary::liveMembers).max().orElse(0));
                row.put("contactTicks", session.observe().contactTicks()); row.put("rejects", rejects);
                var invalidReasons = PlaytestEvaluation.rules().getAsJsonArray("invalidRejections").asList().stream().map(e -> e.getAsString()).toList();
                boolean passed = session.observe().tick() == deadline && session.observe().status() == Status.ACTIVE
                        && (!requiresCapture || !captures.isEmpty()) && captures.stream().noneMatch(f -> f.targets().isEmpty())
                        && rejects.keySet().stream().map(s -> s.startsWith("replace-") ? s.substring(8) : s).noneMatch(invalidReasons::contains);
                row.put("status", passed ? "SMOKE_COMPLETE" : "FAILED");
            } catch (Exception | AssertionError failure) {
                row.put("status", "FAILED"); row.put("failure", failure.getClass().getSimpleName() + ":" + failure.getMessage());
            }
            rows.add(row);
            Files.writeString(root.resolve(deck.ownerId() + "_" + card.index() + ".json"), PlaytestJson.encode(row) + "\n", StandardCharsets.UTF_8);
        }
        assertEquals(planned, rows.size());
        long completed = rows.stream().filter(r -> "SMOKE_COMPLETE".equals(r.get("status"))).count();
        var summary = Map.of("scope", "REGISTRY_DISCOVERED_ONE_CYCLE_SMOKE", "planned", planned, "completed", completed,
                "failed", planned - completed, "rows", rows, "codeHash", PlaytestEvidence.codeHash(), "difficultyVerdict", "NOT_EVALUATED");
        Files.writeString(root.resolve("report.json"), PlaytestJson.encode(summary) + "\n", StandardCharsets.UTF_8);
        Files.writeString(Path.of("build/agent-temp/danmaku-playtest/tests/registry-smoke-latest.json"),
                PlaytestJson.encode(Map.of("root", root.toString().replace('\\', '/'), "summary", summary)) + "\n", StandardCharsets.UTF_8);
        assertEquals(planned, completed, () -> PlaytestJson.encode(summary));
    }
}
