package com.bitsson.gensokyou.danmaku.program.playtest;

import com.google.gson.JsonObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Headless diagnostic matrix. Freeze every resolved case before creating the first authority. */
public final class PlaytestPartyMatrix {
    private static final Path ROOT = Path.of("build/agent-temp/danmaku-playtest");
    private static final Path RUNS = ROOT.resolve("runs");
    private record Case(String id, String suite, Scenario scenario, String programHash, long cycleTicks,
                        long lifetimeBound, int deadlineTick, Input input, int holdTicks) {}
    private PlaytestPartyMatrix() {}

    private static List<Case> expand(JsonObject config) {
        if (PlaytestJson.integer(config, "version") != 1 || !"FROZEN".equals(PlaytestJson.string(config, "status")))
            throw new IllegalArgumentException("frozen matrix v1 required");
        var cases = new ArrayList<Case>();
        int hold = PlaytestJson.integer(config, "holdTicks");
        for (var item : config.getAsJsonArray("suites")) {
            var suite = item.getAsJsonObject();
            for (var count : suite.getAsJsonArray("players")) for (var inertia : suite.getAsJsonArray("inertia")) {
                var create = config.getAsJsonObject("scene").deepCopy();
                create.add("owner", suite.get("owner")); create.add("card", suite.get("card")); create.add("inertia", inertia);
                create.add("companions", PlaytestJson.tree(config.getAsJsonArray("companions").asList().subList(0, count.getAsInt() - 1)));
                var scene = PlaytestJson.scenario(create); var card = scene.formalCard();
                String group = PlaytestJson.string(suite, "suite"), hash = PlaytestJson.string(suite, "programHash");
                int deadline = PlaytestJson.integer(suite, "deadlineTick"); long lifetime = card.program().definition().bounds().maxLifetimeTicks();
                String id = scene.owner() + "-" + scene.card() + "-p" + count + "-i" + inertia;
                if (!hash.equals(card.program().definition().hash()) || group.equals("STANDARD") && deadline < 3 * card.cycleTicks() + lifetime
                        || deadline % (hold + scene.evaluation().reactionTicks()) != 0 || deadline >= scene.maxTicks())
                    throw new IllegalArgumentException("frozen definition or horizon differs: " + id);
                cases.add(new Case(id, group, scene, hash, card.cycleTicks(), lifetime, deadline,
                        PlaytestJson.input(PlaytestJson.child(config, "primaryInput")), hold));
            }
        }
        if (cases.stream().map(Case::id).distinct().count() != cases.size()) throw new IllegalArgumentException("duplicate sample");
        return List.copyOf(cases);
    }

    public static void main(String[] args) throws IOException {
        var config = PlaytestJson.parse(Files.readString(Path.of("tools/data/danmaku_playtest_party.json"), StandardCharsets.UTF_8));
        String batch = UUID.randomUUID().toString(); Path output = ROOT.resolve("m4").resolve(batch);
        Files.createDirectories(output); Files.createDirectories(RUNS);
        var cases = expand(config);
        String evalHash = PlaytestJson.digest(PlaytestEvaluation.rules()), configHash = PlaytestJson.digest(config);
        var plan = Map.of("cases", cases, "config", config, "configHash", configHash, "evaluationHash", evalHash,
                "codeHash", PlaytestEvidence.codeHash(), "runtimeVersion", RUNTIME_VERSION, "recordBytes", PlaytestRecord.MAX_BYTES);
        String planHash = PlaytestJson.digest(plan);
        Files.writeString(output.resolve("plan.json"), PlaytestJson.encode(plan) + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        System.out.println("Party matrix " + batch + " plan " + planHash);
        var rows = new ArrayList<Map<String, Object>>();
        report(output, cases, rows, planHash);
        for (var c : cases) {
            var row = new LinkedHashMap<String, Object>(); row.put("caseId", c.id()); row.put("suite", c.suite());
            row.put("deadlineTick", c.deadlineTick()); row.put("completion", "INVALID");
            try {
                execute(c, row, new PlaytestMatrixBinding(1, batch, configHash, evalHash, planHash, c.id(), c.suite(), c.deadlineTick()),
                        PlaytestJson.string(config, "priorKnowledge"));
            } catch (Exception failure) { row.put("failure", failure.getClass().getSimpleName() + ": " + failure.getMessage()); }
            rows.add(row); report(output, cases, rows, planHash);
            System.out.println(c.id() + " " + row.get("completion") + " " + row.get("run") + " " + row.getOrDefault("failure", ""));
        }
        if (rows.stream().anyMatch(row -> !"COMPLETED".equals(row.get("completion"))))
            throw new IllegalStateException("matrix has incomplete or invalid samples; see " + output);
    }

    private static void execute(Case c, Map<String, Object> row, PlaytestMatrixBinding binding, String prior) throws IOException {
        String run = UUID.randomUUID().toString(); row.put("run", run);
        var s = new PlaytestSession(c.scenario()); var metrics = new PlaytestMetrics(c.cycleTicks());
        PlaytestRecord record = null;
        try {
            s.measure(metrics); s.priorKnowledge(prior); s.bindMatrix(binding);
            record = new PlaytestRecord(RUNS.resolve(run), s);
            while (s.observe().status() == Status.ACTIVE && s.observe().tick() < c.deadlineTick()) {
                var o = s.observe(); var action = new Step("matrix-" + o.tick(), o.observationId(), o.tick(), o.controlEpoch(), c.input(), c.holdTicks());
                try { s.step(action); record.request(action); }
                catch (UncheckedIOException | IOException failure) {
                    s.incomplete(failure instanceof UncheckedIOException u ? u.getCause().getMessage() : failure.getMessage());
                    break;
                }
            }
        } catch (RuntimeException failure) {
            s.invalidate("matrix-execution-failure");
            row.put("failure", failure.getClass().getSimpleName() + ": " + failure.getMessage());
        } finally {
            s.close();
            row.put("performance", metrics.report());
            if (record != null) record.flush(s);
        }
        var end = s.observe(); row.put("endTick", end.tick()); row.put("terminalStatus", end.status()); row.put("reason", end.reason());
        row.put("calibration", end.calibration()); row.put("programHash", s.programHash());
        long bytes = 0;
        try (var files = Files.walk(record.directory())) {
            for (var file : files.filter(Files::isRegularFile).toList()) bytes += Files.size(file);
        }
        row.put("recordBytes", bytes);
        var history = s.history(); var rejects = new TreeMap<String, Integer>(); int commits = 0;
        var totals = PlaytestSources.Counts.ZERO;
        for (var b : history) {
            totals = totals.plus(b.sources().generated());
            for (var fact : b.events()) {
                if (fact.kind().equals("REJECT")) rejects.merge(fact.reason(), 1, Integer::sum);
                if (fact.kind().equals("COMMIT")) commits++;
            }
        }
        row.put("generated", totals); row.put("commits", commits); row.put("rejections", rejects);
        var players = new ArrayList<Object>();
        for (int i = 0; i <= c.scenario().companions().size(); i++) players.add(player(history, i, s.programHash()));
        row.put("players", players);
        var rules = PlaytestEvaluation.rules(); var safety = rules.getAsJsonObject("safetyReview");
        int cancelled = rejects.getOrDefault(safety.get("reason").getAsString(), 0);
        int attempts = commits + rejects.values().stream().mapToInt(v -> v).sum();
        boolean review = cancelled >= safety.get("minimumCancelledBatches").getAsInt()
                && cancelled >= attempts * safety.get("fractionAtLeast").getAsDouble();
        var invalid = rules.getAsJsonArray("invalidRejections").asList().stream().map(e -> e.getAsString()).toList();
        boolean rejected = rejects.keySet().stream().map(r -> r.replaceFirst("^replace-", "")).anyMatch(invalid::contains);
        row.put("safety", review ? "REVIEW" : "MEASURED");
        var verification = new PlaytestReplay(RUNS, run).verify(); row.put("verification", verification);
        String status = end.status() == Status.INCOMPLETE ? "INCOMPLETE" : rejected || end.status() == Status.INVALID ? "INVALID"
                : end.tick() != c.deadlineTick() ? "INCOMPLETE" : verification.status().equals("VERIFIED") ? "COMPLETED" : "INVALID";
        row.put("completion", status);
    }

    private static Object player(List<PlaytestSession.Boundary> history, int index, String programHash) {
        var mapping = PlaytestSources.reviewed(programHash); String id = playerId(index).toString();
        int outside = 0, touched = 0, opportunities = 0, episodes = 0, cross = 0, unknown = 0;
        String firstCross = ""; var counts = PlaytestSources.Counts.ZERO;
        for (var b : history) {
            if (b.tick() == 0) continue;
            if (!(index == 0 ? b.inArena() : b.companions().get(index - 1).inArena())) outside++;
            boolean hit = false;
            for (int j = 0; j < b.contacts().size(); j++) {
                var c = b.contacts().get(j);
                if (!c.player().equals(id) || !c.kind().equals("CONTACT")) continue;
                hit = true; if (c.hitOpportunity()) opportunities++; if (!c.continued()) episodes++;
                var source = PlaytestSources.classify(mapping, c.tags()); counts = counts.add(source);
                if (source != PlaytestSources.Source.PERSONAL || b.companions().isEmpty()) continue;
                var target = b.bindings().stream().filter(g -> g.group() == c.member().group()).findFirst();
                if (target.isEmpty()) unknown++;
                else if (!target.get().target().toString().equals(id)) {
                    cross++; if (firstCross.isEmpty()) firstCross = "c" + b.tick() + "-" + j;
                }
            }
            if (hit) touched++;
        }
        return Map.of("id", id, "outOfArenaTicks", outside, "contactTicks", touched, "episodes", episodes,
                "hitOpportunities", opportunities, "contacts", counts, "otherSlotContacts", cross,
                "firstOtherSlotContact", firstCross, "unresolvedPersonalTargets", unknown);
    }

    private static void report(Path output, List<Case> cases, List<Map<String, Object>> rows, String hash) throws IOException {
        var counts = new TreeMap<String, Integer>();
        for (String key : List.of("COMPLETED", "INVALID", "INCOMPLETE")) counts.put(key, (int)rows.stream().filter(r -> key.equals(r.get("completion"))).count());
        counts.put("MISSING", cases.size() - rows.size()); counts.put("PLANNED", cases.size());
        var report = Map.of("version", 1, "scope", "SYNTHETIC_DIAGNOSTIC", "planHash", hash, "counts", counts, "rows", rows,
                "missing", cases.subList(rows.size(), cases.size()).stream().map(Case::id).toList(), "difficultyVerdict", "NOT_EVALUATED",
                "java", System.getProperty("java.version"), "maxHeapBytes", Runtime.getRuntime().maxMemory());
        PlaytestArchive.atomic(output.resolve("report.json"), (PlaytestJson.encode(report) + "\n").getBytes(StandardCharsets.UTF_8));
        var md = new StringBuilder("# 合成多人矩阵 · 诊断运行\n\n").append(counts).append("\n\n计划 `").append(hash)
                .append("`。试点为 1/2/5 人 × 惯性开关；高负载卡仅抽 5 人惯性开的一轮 smoke。每卡使用定义内同一随机实现。\n\n")
                .append("耗时为各阶段累计毫秒：advance 扣除碰撞回调、碰撞回调（含净距）、wire/replica 投影。堆为每次投影后采样的 JVM 已用峰值，包含驻留对象。记录含检查点。游戏整帧、真实联网和难度另行验收。\n\n")
                .append("|样本|状态|tick|存活峰值|跨轮峰值|运行 ms|碰撞 ms|投影 ms|堆 MiB|记录 MiB|拒绝 / 终止|\n|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---|\n");
        for (var row : rows) {
            var m = PlaytestJson.tree(row.getOrDefault("performance", Map.of())).getAsJsonObject();
            md.append("|[").append(row.get("caseId")).append("](/preview/index.html?mode=replay&run=").append(row.get("run")).append(")|")
                    .append(row.get("completion")).append('|').append(row.get("endTick")).append('|').append(m.get("peakLive")).append('|').append(m.get("peakRetained"));
            for (var key : List.of("runtimeNanos", "collisionNanos", "projectionNanos", "peakSampledHeapBytes")) md.append('|').append(m.has(key)
                    ? String.format(Locale.ROOT, "%.2f", m.get(key).getAsLong() / (key.endsWith("Nanos") ? 1e6 : 1048576.0)) : "—");
            md.append('|').append(String.format(Locale.ROOT, "%.2f", (long)row.getOrDefault("recordBytes", 0L) / 1048576.0))
                    .append('|').append(row.get("rejections")).append(' ').append(row.getOrDefault("failure", row.get("reason"))).append("|\n");
        }
        PlaytestArchive.atomic(output.resolve("report.md"), md.toString().getBytes(StandardCharsets.UTF_8));
    }
}
