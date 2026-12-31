package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import com.bitsson.gensokyou.danmaku.program.network.ProgramRenderView;
import com.bitsson.gensokyou.danmaku.program.ops.CollisionProfile;
import com.bitsson.gensokyou.danmaku.program.server.DanmakuWorldRuntime;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Exact, definition-bound source reviews. Target slot, color and tag substrings never imply a class. */
final class PlaytestSources {
    static final String FILE = "tools/data/danmaku_playtest_sources.json";
    enum Source { PUBLIC, PERSONAL, UNKNOWN }
    record Rule(String tag, Source source, String evidence, String rationale) {
        Rule {
            if (tag == null || tag.isBlank() || source == null || source == Source.UNKNOWN
                    || evidence == null || evidence.isBlank() || rationale == null || rationale.isBlank())
                throw new Failure("INVALID_SOURCE_MAPPING", "exact tag and source review evidence required");
        }
    }
    record Mapping(String id, String programHash, String review, List<Rule> rules) {
        Mapping {
            identifier(id);
            if (programHash == null || !programHash.matches("[a-f0-9]{64}") || !"SOURCE_REVIEWED".equals(review))
                throw new Failure("INVALID_SOURCE_MAPPING", "reviewed definition hash required");
            rules = List.copyOf(rules);
            if (rules.isEmpty() || rules.size() > 128 || rules.stream().map(Rule::tag).distinct().count() != rules.size())
                throw new Failure("INVALID_SOURCE_MAPPING", "bounded unique tag rules required");
        }
        Source classify(Collection<String> tags) {
            var matches = EnumSet.noneOf(Source.class);
            for (var rule : rules) if (tags.contains(rule.tag())) matches.add(rule.source());
            return matches.size() == 1 ? matches.iterator().next() : Source.UNKNOWN;
        }
    }
    record Counts(long publicMembers, long personalMembers, long unknownMembers) {
        static final Counts ZERO = new Counts(0, 0, 0);
        long total() { return publicMembers + personalMembers + unknownMembers; }
        Counts plus(Counts other) {
            return new Counts(publicMembers + other.publicMembers, personalMembers + other.personalMembers, unknownMembers + other.unknownMembers);
        }
        Counts add(Source source) {
            return plus(switch (source) {
                case PUBLIC -> new Counts(1, 0, 0);
                case PERSONAL -> new Counts(0, 1, 0);
                case UNKNOWN -> new Counts(0, 0, 1);
            });
        }
    }
    /** Per-completed-boundary counters; raw contact members are distinct from contact ticks and episodes. */
    record Measurement(String mappingId, String mappingHash, Counts generated, Counts rawContacts) {}
    private PlaytestSources() {}

    private static final class Reviews {
        static final Map<String, Mapping> ALL = load();
        private static Map<String, Mapping> load() {
            try {
                var root = PlaytestJson.parseRecording(Files.readString(Path.of(FILE), StandardCharsets.UTF_8));
                PlaytestJson.fields(root, "version", "mappings");
                if (PlaytestJson.integer(root, "version") != 1 || !root.has("mappings") || !root.get("mappings").isJsonArray())
                    throw new Failure("INVALID_SOURCE_MAPPING", "source mapping version 1 required");
                var result = new TreeMap<String, Mapping>();
                for (var item : root.getAsJsonArray("mappings")) {
                    var object = item.getAsJsonObject();
                    PlaytestJson.fields(object, "id", "programHash", "review", "rules");
                    for (var rule : object.getAsJsonArray("rules")) PlaytestJson.fields(rule.getAsJsonObject(), "tag", "source", "evidence", "rationale");
                    var mapping = PlaytestJson.GSON.fromJson(object, Mapping.class);
                    if (result.put(mapping.programHash(), mapping) != null)
                        throw new Failure("INVALID_SOURCE_MAPPING", "duplicate reviewed definition hash");
                }
                return Map.copyOf(result);
            } catch (IOException failure) { throw new IllegalStateException("source reviews unavailable", failure); }
        }
    }
    static Mapping reviewed(String programHash) { return Reviews.ALL.get(programHash); }
    static Source classify(Mapping mapping, Collection<String> tags) { return mapping == null ? Source.UNKNOWN : mapping.classify(tags); }
    static Measurement measure(Mapping mapping, List<DanmakuWorldRuntime.Event> events, List<PlaytestCollision.Contact> contacts) {
        Counts generated = Counts.ZERO, touched = Counts.ZERO;
        for (var event : events) if (event.kind() == DanmakuWorldRuntime.Kind.COMMIT) {
            // Atomic replacement lists removed parents in event.members(); count the committed children instead.
            var plans = !event.children().isEmpty() ? event.children() : event.plan() == null ? List.<com.bitsson.gensokyou.danmaku.program.server.EmissionPlan>of() : List.of(event.plan());
            if (plans.isEmpty()) generated = generated.plus(new Counts(0, 0, event.members().size()));
            else for (var plan : plans) for (var member : plan.members()) generated = generated.add(classify(mapping, member.tags()));
        }
        for (var contact : contacts) if (contact.kind().equals("CONTACT")) touched = touched.add(classify(mapping, contact.tags()));
        return new Measurement(mapping == null ? "UNMAPPED" : mapping.id(), mapping == null ? "" : PlaytestJson.digest(mapping), generated, touched);
    }
    static List<PlaytestPerception.Estimate> personal(Mapping mapping, ProgramRenderView.Snapshot view, DanmakuWorldRuntime runtime) {
        if (mapping == null) throw new Failure("SOURCE_MAPPING_REQUIRED", "personal-only control requires a reviewed mapping for this definition hash");
        var result = new ArrayList<PlaytestPerception.Estimate>();
        for (var member : view.members().stream().sorted(Comparator.comparing(m -> PlaytestJson.encode(m.id()))).toList()) {
            var current = runtime.member(member.id()).orElse(null);
            if (current == null || !member.damaging() || mapping.classify(current.template().tags()) != Source.PERSONAL) continue;
            if (result.size() >= PlaytestPerception.MAX_PRIMITIVES)
                throw new Failure("CONTROLLER_OBSERVATION_BUDGET", "reference controller supports at most 128 personal threats");
            boolean beam = member.collisionProfile() instanceof CollisionProfile.Laser;
            var primitive = new PlaytestPerception.Primitive(PlaytestJson.digest(member.id()), beam ? "beam" : "body", member.position(),
                    member.style().visualRadius() * member.sizeMultiplier(), beam ? member.direction() : Vec3.ZERO, beam ? member.beamLength() : 0);
            Vec3 velocity = runtime.state(member.id(), runtime.tick()).velocity();
            result.add(new PlaytestPerception.Estimate(primitive, velocity, velocity, false));
        }
        return List.copyOf(result);
    }
}
