package com.bitsson.gensokyou.danmaku.program.playtest;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Read-only joins of indexed evidence. No restored runtime, inferred radius or invented observations. */
final class PlaytestInvestigation {
    static final int PAGE_SIZE = 50, BEFORE = 60, AFTER = 20;
    record Event(String id, long tick, int index, Object member, String player, String profile,
                 long episode, boolean continued, boolean hitOpportunity) {}
    record Window(long requestedFrom, long requestedUntil, long from, long until, long clippedBefore, long clippedAfter) {}
    private final PlaytestReplay replay;
    private final JsonObject manifest;
    private final long start, end;
    private final List<Object> issues = new ArrayList<>();

    PlaytestInvestigation(PlaytestReplay replay) {
        replay.modern(); this.replay = replay; manifest = replay.manifest();
        var evidence = PlaytestJson.child(manifest, "evidence");
        start = PlaytestJson.whole(evidence, "startTick"); end = PlaytestJson.whole(evidence, "endTick");
        if (start < 0 || end < start || end > MAX_RUN_TICKS) throw new Failure("INVALID_RECORDING", "invalid investigation boundaries");
    }

    static Window window(long tick, long start, long end) {
        long from = Math.max(start, tick - BEFORE), until = Math.min(end, tick + AFTER);
        return new Window(tick - BEFORE, tick + AFTER, from, until, from - (tick - BEFORE), tick + AFTER - until);
    }

    private void core(String file, Consumer<JsonObject> consumer) throws IOException {
        long[] next = {start};
        replay.rows(file, MAX_RUN_TICKS + 1, row -> {
            if (PlaytestJson.whole(row, "tick") != next[0]++ || next[0] > end + 1)
                throw new Failure("MISSING_BLOCK", "non-contiguous core stream: " + file);
            consumer.accept(row);
        });
        if (next[0] != end + 1) throw new Failure("MISSING_BLOCK", "truncated core stream: " + file);
    }

    private static Event event(long tick, int index, PlaytestCollision.Contact contact) {
        return new Event("c" + tick + "-" + index, tick, index, contact.member(), contact.player(), contact.profile(),
                contact.episode(), contact.continued(), contact.hitOpportunity());
    }

    Object contacts(int offset) throws IOException {
        if (offset < 0 || offset > MAX_EVENTS) throw new Failure("INVALID_PATH", "bounded contact offset required");
        var page = new ArrayList<Event>(); int[] count = {0};
        core("events.jsonl", row -> {
            long tick = PlaytestJson.whole(row, "tick"); var contacts = row.getAsJsonArray("contacts");
            for (int i = 0; i < contacts.size(); i++) {
                var contact = PlaytestJson.GSON.fromJson(contacts.get(i), PlaytestCollision.Contact.class);
                if (!contact.kind().equals("CONTACT")) continue;
                if (contact.tick() != tick) throw new Failure("INVALID_RECORDING", "contact and completed boundary disagree");
                if (count[0] >= offset && page.size() < PAGE_SIZE) page.add(event(tick, i, contact));
                if (++count[0] > MAX_EVENTS) throw new Failure("EVIDENCE_BUDGET", "contact event budget exceeded");
            }
        });
        var result = new LinkedHashMap<String, Object>();
        result.put("events", page); result.put("total", count[0]); result.put("offset", offset);
        result.put("nextOffset", offset + page.size() < count[0] ? offset + page.size() : null);
        return result;
    }

    Object contact(String selector) throws IOException {
        if (!selector.matches("c[0-9]{1,5}-[0-9]{1,6}|t[0-9]{1,5}"))
            throw new Failure("INVALID_PATH", "contact id or contact tick required");
        String[] parts = selector.substring(1).split("-");
        long tick = Long.parseLong(parts[0]); int index = parts.length == 1 ? -1 : Integer.parseInt(parts[1]);
        PlaytestCollision.Contact[] selected = {null}; Event[] ref = {null}; JsonObject[] eventRow = {null};
        core("events.jsonl", row -> {
            if (PlaytestJson.whole(row, "tick") != tick) return;
            var contacts = row.getAsJsonArray("contacts");
            for (int i = 0; i < contacts.size(); i++) {
                var c = PlaytestJson.GSON.fromJson(contacts.get(i), PlaytestCollision.Contact.class);
                if (c.kind().equals("CONTACT") && (index == i || index == -1 && c.player().equals(PLAYER.toString()))) {
                    if (c.tick() != tick) throw new Failure("INVALID_RECORDING", "contact and completed boundary disagree");
                    selected[0] = c; ref[0] = event(tick, i, c); eventRow[0] = row; break;
                }
            }
        });
        if (selected[0] == null) throw new Failure("UNKNOWN_CONTACT", "contact is absent from the recorded prefix");
        var contact = selected[0]; var window = window(tick, start, end);
        var boundaries = new ArrayList<PlaytestSession.Boundary>();
        var trace = new ArrayDeque<Object>(); int[] traceCount = {0};
        core("boundaries.jsonl", row -> {
            long t = PlaytestJson.whole(row, "tick");
            if (t == tick && (!Objects.equals(row.get("contacts"), eventRow[0].get("contacts"))
                    || !Objects.equals(row.get("events"), eventRow[0].get("facts"))))
                throw new Failure("INVALID_RECORDING", "contact boundary and event stream disagree");
            if (t >= window.from() && t <= window.until()) boundaries.add(PlaytestJson.GSON.fromJson(row, PlaytestSession.Boundary.class));
            if (t <= tick) for (var value : row.getAsJsonArray("events")) {
                var fact = PlaytestJson.GSON.fromJson(value, PlaytestSession.Fact.class);
                if (fact.group() == contact.member().group() && (fact.members().isEmpty() || fact.members().contains(contact.member()))) {
                    traceCount[0]++;
                    if (trace.size() == 64) trace.removeFirst();
                    trace.add(Map.of("boundaryTick", t, "fact", fact));
                }
            }
        });
        var boundary = boundaries.stream().filter(b -> b.tick() == tick).findFirst().orElseThrow();
        var audit = optional("provenance.jsonl"); var requests = optional("requests.jsonl");
        int playerIndex = boundary.playerIndex(contact.player());
        var peer = playerIndex == 0 ? null : boundary.companions().get(playerIndex - 1);
        var inputs = inputs(boundaries, audit, requests, playerIndex);
        core("inputs.jsonl", row -> {
            long t = PlaytestJson.whole(row, "tick");
            if (t >= window.from() && t <= window.until() && !Objects.equals(row,
                    PlaytestJson.tree(boundaries.get(Math.toIntExact(t - window.from())).inputs())))
                throw new Failure("INVALID_RECORDING", "input and boundary stream disagree");
        });
        var result = new LinkedHashMap<String, Object>();
        result.put("version", 1); result.put("event", ref[0]); result.put("contact", contact); result.put("window", window);
        result.put("playerIndex", playerIndex);
        result.put("player", peer == null ? boundary.player() : peer.player());
        result.put("input", peer == null ? boundary.input() : peer.input()); result.put("inputs", inputs);
        result.put("source", source(contact, boundary)); result.put("sourceTrace", List.copyOf(trace));
        result.put("sourceTraceTotal", traceCount[0]);
        result.put("sampling", "PLAYER_AABB_AT_T_MEMBER_SWEEP_T_TO_T_PLUS_1");
        result.put("volume", contact.profile().equals("LASER") ? "RAY_VS_RADIUS_INFLATED_AABB" : "SWEPT_SPHERE_VS_AABB");
        result.put("availability", replay.availability(window.from(), window.until()));
        result.put("observations", observations(peer == null ? audit : List.of(), contact, window)); result.put("issues", issues);
        result.put("reference", Map.of("file", "events.jsonl", "tick", tick, "field", "contacts[" + ref[0].index() + "]"));
        return result;
    }

    private List<JsonObject> optional(String file) {
        var rows = new ArrayList<JsonObject>();
        try { replay.rows(file, MAX_RUN_TICKS * 4 + 2048, rows::add); }
        catch (Failure failure) { issues.add(Map.of("file", file, "code", failure.code())); rows.clear(); }
        catch (IOException failure) { issues.add(Map.of("file", file, "code", "MISSING_BLOCK")); rows.clear(); }
        return rows;
    }

    private Object source(PlaytestCollision.Contact contact, PlaytestSession.Boundary boundary) {
        var mapping = PlaytestSources.reviewed(PlaytestJson.string(manifest, "programHash"));
        boolean matched = mapping != null && boundary.sources() != null
                && PlaytestJson.digest(mapping).equals(boundary.sources().mappingHash());
        return Map.of("status", matched ? "MATCHED_RECORDED_MAPPING" : "UNKNOWN_OR_CHANGED_MAPPING",
                "classification", matched ? mapping.classify(contact.tags()) : PlaytestSources.Source.UNKNOWN,
                "recordedMappingId", boundary.sources() == null ? "UNRECORDED" : boundary.sources().mappingId(),
                "recordedMappingHash", boundary.sources() == null ? "" : boundary.sources().mappingHash(),
                "rules", matched ? mapping.rules().stream().filter(r -> contact.tags().contains(r.tag())).toList() : List.of());
    }

    private List<Object> inputs(List<PlaytestSession.Boundary> boundaries, List<JsonObject> audit, List<JsonObject> receipts, int playerIndex) {
        var scene = PlaytestJson.GSON.fromJson(manifest.get("scenario"), Scenario.class);
        var actions = new LinkedHashMap<String, Step>();
        for (var receipt : receipts) {
            var request = PlaytestJson.child(receipt, "request");
            if (request.has("requestId")) {
                var action = PlaytestJson.GSON.fromJson(request, Step.class);
                var previous = actions.putIfAbsent(action.requestId(), action);
                if (previous != null && !previous.equals(action)) throw new Failure("INVALID_RECORDING", "conflicting input receipts");
            }
        }
        var ordered = new ArrayList<>(actions.values()); ordered.sort(Comparator.comparingLong(Step::expectedTick));
        var controls = audit.stream().filter(a -> "CONTROL".equals(PlaytestJson.string(a, "kind", ""))).toList();
        var spans = new ArrayList<Object>();
        long from = -1, until = -1; Object previous = null;
        for (var boundary : boundaries) {
            long t = boundary.tick(); Step candidate = null; long effective = -1;
            long controlEpoch = controls.stream().filter(c -> PlaytestJson.whole(c, "tick") < t)
                    .mapToLong(c -> PlaytestJson.whole(c, "controlEpoch")).max().orElse(1);
            for (var action : ordered) {
                long e = action.expectedTick() + (action.controller() == Controller.HUMAN ? 0
                        : manifest.getAsJsonObject("scenario").getAsJsonObject("evaluation").get("reactionTicks").getAsInt()) + 1;
                // A later controller can legally act before a cancelled AI reaction window expires.
                if (e <= t && action.controlEpoch() >= controlEpoch) { candidate = action; effective = e; }
            }
            var actual = playerIndex == 0 ? boundary.input() : boundary.companions().get(playerIndex - 1).input();
            var item = new LinkedHashMap<String, Object>(); item.put("input", actual);
            if (playerIndex != 0) item.put("script", scene.companions().get(playerIndex - 1).script());
            if (candidate != null && (playerIndex == 0 ? candidate.input() : PlaytestParty.decide(scene, candidate).get(playerIndex - 1)).equals(actual)) {
                item.put("origin", "MATCHED_REQUEST"); item.put("requestId", candidate.requestId());
                item.put("observationId", candidate.observationId()); item.put("observationTick", candidate.expectedTick());
                item.put("effectiveTick", effective); item.put("controller", candidate.controller());
                item.put("controlEpoch", candidate.controlEpoch()); item.put("frameId", playerIndex == 0 ? candidate.frameId() : "");
            } else item.put("origin", controlEpoch > 1 ? "CONTROL_RESET_OR_UNATTRIBUTED" : "INITIAL_CHECKPOINT_OR_UNATTRIBUTED");
            if (!item.equals(previous)) {
                if (previous != null) spans.add(Map.of("from", from, "until", until, "record", previous));
                previous = item; from = t;
            }
            until = t;
        }
        if (previous != null) spans.add(Map.of("from", from, "until", until, "record", previous));
        return spans;
    }

    private Object observations(List<JsonObject> audit, PlaytestCollision.Contact contact, Window window) {
        var frames = new TreeMap<String, JsonObject>(); var samples = new ArrayList<Object>();
        for (var row : audit) if (List.of("CAPTURED_FRAME", "HUMAN_RENDERED_FRAME").contains(PlaytestJson.string(row, "kind", ""))) {
            var frame = PlaytestJson.child(row, "frame"); long t = PlaytestJson.whole(frame, "expectedTick");
            if (t >= window.from() && t <= window.until()) frames.put(PlaytestJson.string(frame, "frameId"), frame);
        }
        String token = PlaytestJson.digest(contact.member()).substring(0, 24);
        for (var row : audit) if (row.has("perception")) {
            var sample = row.getAsJsonObject("perception").getAsJsonObject("current");
            String frameId = PlaytestJson.string(sample, "frameId"); var frame = frames.get(frameId);
            if (frame == null || !"CAPTURED_PNG".equals(PlaytestJson.string(frame, "kind"))
                    || PlaytestJson.whole(frame, "expectedTick") != PlaytestJson.whole(sample, "tick")) continue;
            int warnings = 0; boolean memberObserved = false;
            for (var value : sample.getAsJsonArray("primitives")) {
                var primitive = value.getAsJsonObject(); String kind = PlaytestJson.string(primitive, "kind");
                if (kind.equals("warning") || kind.equals("beam-warning")) warnings++;
                if (token.equals(PlaytestJson.string(primitive, "token", ""))) memberObserved = true;
            }
            samples.add(Map.of("tick", PlaytestJson.whole(sample, "tick"), "frameId", frameId,
                    "memberObserved", memberObserved, "unassociatedWarnings", warnings));
        }
        return Map.of("frames", frames.values().stream().sorted(Comparator.comparingLong(f -> PlaytestJson.whole(f, "expectedTick"))).toList(),
                "samples", samples, "warningAssociation", "SAMPLED_WARNINGS_WITHOUT_PER_MEMBER_ASSOCIATION",
                "renderingNotCovered", manifest.has("renderingNotCovered") ? manifest.get("renderingNotCovered") : List.of());
    }
}
