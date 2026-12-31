package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.author.BossProgramController;
import com.bitsson.gensokyou.danmaku.program.author.CardProgram;
import com.bitsson.gensokyou.danmaku.program.author.StandardProgramOperations;
import com.bitsson.gensokyou.danmaku.program.gameplay.BossProgramSettings;
import com.bitsson.gensokyou.danmaku.program.gameplay.ProgramMotionBounds;
import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import com.bitsson.gensokyou.danmaku.program.network.*;
import com.bitsson.gensokyou.danmaku.program.ops.Actions;
import com.bitsson.gensokyou.danmaku.program.server.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** One deterministic, single-writer authority. It has no wall-clock scheduler or game world. */
public final class PlaytestSession implements AutoCloseable {
    public record Fact(long tick, long revision, String kind, long group, String reason,
                       List<DanmakuWorldRuntime.MemberId> members, List<String> targets,
                       Vec3 point, Long birthTick, Vec3 source, Vec3 aimLocal) {}
    public record Observation(int version, long tick, String observationId, long controlEpoch,
                              Controller controller, Status status, String reason, Body player, Box aabb,
                              Input input, String calibration, boolean inArena, long inArenaTicks,
                              long outOfArenaTicks, int liveMembers, long contactTicks, long hitOpportunities,
                              String programHash, Role role, long projectionRevision, String activeEvaluation, String priorKnowledge) {}
    public record Result(Observation observation, long inputEffectiveTick, int advancedTicks,
                         List<Fact> events, List<PlaytestCollision.Contact> contacts) {
        public Result { events = List.copyOf(events); contacts = List.copyOf(contacts); }
    }
    public record LocalArea(double radius, double distance, Long firstExitTick) {}
    public record Boundary(long tick, Body player, Input input, List<Fact> events,
                           List<PlaytestCollision.Contact> contacts, boolean inArena, int liveMembers, LocalArea localArea,
                            PlaytestSources.Measurement sources, PlaytestMargin.Sample routeMargin, Actions.Pose bossPose,
                            List<PlaytestParty.Peer> companions, List<PlaytestParty.Binding> bindings) {
        public Boundary {
            events = List.copyOf(events); contacts = List.copyOf(contacts);
            companions = companions == null ? List.of() : List.copyOf(companions);
            bindings = bindings == null ? List.of() : List.copyOf(bindings);
        }
        List<Input> companionInputs() { return companions.stream().map(PlaytestParty.Peer::input).toList(); }
        Map<String, Object> inputs() {
            return companions.isEmpty() ? Map.of("tick", tick, "input", input)
                    : Map.of("tick", tick, "input", input, "companionInputs", companionInputs());
        }
        int playerIndex(String uuid) {
            if (PLAYER.toString().equals(uuid)) return 0;
            for (int i = 0; i < companions.size(); i++) if (companions.get(i).id().toString().equals(uuid)) return i + 1;
            throw new Failure("INVALID_RECORDING", "contact target missing from roster");
        }
    }
    private record Cached(Step request, Result result) {}
    private static final Comparator<DanmakuWorldRuntime.MemberId> MEMBER_ORDER = Comparator
            .comparingLong(DanmakuWorldRuntime.MemberId::group).thenComparingLong(DanmakuWorldRuntime.MemberId::batch)
            .thenComparingInt(DanmakuWorldRuntime.MemberId::index);
    private final Scenario scenario;
    private final PlaytestWorld world;
    private final PlaytestCollision collisions;
    private final ProgramSession session;
    private final BossProgramController controller;
    private final DanmakuWorldRuntime.Encounter encounter;
    private final ProgramWire wire;
    private final ProgramReplica replica;
    private final ProgramSyncServer sync;
    private final List<byte[]> pending = new ArrayList<>();
    private final List<Boundary> history = new ArrayList<>();
    private final Map<String, Cached> requests = new LinkedHashMap<>();
    private final List<Object> audit = new ArrayList<>();
    private final String programHash;
    private final Map<String, Object> formats;
    private final PlaytestSources.Mapping sourceMapping;
    private final String observationScope;
    private Input input = Input.NEUTRAL;
    private List<Input> companionInputs;
    private Controller control = Controller.AI;
    private Status status = Status.ACTIVE;
    private String reason = "";
    private volatile long epoch = 1;
    private long insideTicks, outsideTicks, contactTicks, opportunities;
    private int eventCount, aiRequests, humanRequests;
    private Frame frame;
    private volatile boolean controlPending;
    private volatile long completedTick;
    private String priorKnowledge = "UNDECLARED";
    private ProgramRenderView.Snapshot view;
    private PlaytestCheckpoint.Pending pendingAction;
    private java.util.function.BiConsumer<PlaytestSession, Boundary> boundarySink;
    private boolean closed;
    private PlaytestMetrics metrics;

    synchronized void measure(PlaytestMetrics measurements) {
        metrics = measurements;
        session.runtime().collisions(measurements.measure(collisions));
    }

    public PlaytestSession(Scenario scenario) { this(scenario, scenario.formalCard().program()); }

    PlaytestSession(Scenario scenario, CardProgram.Compiled compiled) { this(scenario, compiled, null); }

    private PlaytestSession(Scenario scenario, CardProgram.Compiled compiled, PlaytestCheckpoint checkpoint) {
        this.scenario = scenario;
        if (scenario.evaluation().id().equals("human-realtime-v1"))
            throw new Failure("INVALID_PROFILE", "human profile is selected by exclusive human control");
        world = new PlaytestWorld(scenario);
        companionInputs = PlaytestParty.neutral(scenario);
        collisions = new PlaytestCollision(world);
        var settings = BossProgramSettings.standard();
        programHash = compiled.definition().hash();
        formats = PlaytestEvidence.formats(compiled.definition());
        sourceMapping = PlaytestSources.reviewed(programHash);
        if (checkpoint == null) {
            observationScope = java.util.UUID.randomUUID().toString();
            var runtime = new DanmakuWorldRuntime(DIMENSION, settings.runtime(), world);
            session = new ProgramSession(runtime, compiled.execution());
            runtime.collisions(collisions); runtime.advance(0);
            controller = new BossProgramController(session, OWNER); controller.card(compiled, 1);
            encounter = controller.encounter();
            var events = runtime.drainEvents();
            history.add(new Boundary(0, world.body(), input, facts(events), List.of(), world.inArena(), 0, new LocalArea(PlaytestEvaluation.LOCAL_RADIUS, 0, null),
                    PlaytestSources.measure(sourceMapping, events, List.of()), collisions.margin(), world.boss(),
                    PlaytestParty.sample(world, companionInputs, List.of(), collisions), List.of()));
        } else {
            if (!checkpoint.codeHash().equals(PlaytestEvidence.codeHash()) || !checkpoint.programHash().equals(programHash))
                throw new Failure("INCOMPATIBLE_CHECKPOINT", "runtime sources or program definition changed");
            ProgramSession.Snapshot decoded;
            try {
                var bytes = java.util.Base64.getDecoder().decode(checkpoint.runtime());
                if (bytes.length < 8 || java.nio.ByteBuffer.wrap(bytes).getInt(4) != (int)formats.get("session"))
                    throw new Failure("INCOMPATIBLE_CHECKPOINT", "native session codec version differs");
                decoded = ProgramSessionCodec.decode(bytes, StandardProgramOperations.limits(), StandardProgramOperations.registry());
            } catch (Failure known) { throw known; }
            catch (IllegalArgumentException bad) { throw new Failure("INVALID_CHECKPOINT", "native session codec rejected the snapshot"); }
            var state = checkpoint.state();
            if (decoded.runtime().tick() != state.boundary().tick())
                throw new Failure("INVALID_CHECKPOINT", "authority and player boundaries disagree");
            companionInputs = state.companionInputs();
            if (companionInputs.size() != scenario.companions().size() || state.boundary().companions().size() != companionInputs.size())
                throw new Failure("INVALID_CHECKPOINT", "companion count disagrees with scenario");
            for (int i = 0; i < companionInputs.size(); i++) if (!playerId(i+1).equals(state.boundary().companions().get(i).id()))
                throw new Failure("INVALID_CHECKPOINT", "companion identity disagrees with roster");
            sample(state.boundary());
            if (!world.boss().equals(state.boundary().bossPose()))
                throw new Failure("INVALID_CHECKPOINT", "boss pose and scenario clock disagree");
            collisions.restore(state.collisions());
            session = ProgramSession.restore(decoded, settings.runtime(), world, compiled.execution());
            session.runtime().collisions(collisions);
            encounter = state.encounter();
            controller = session.runtime().active(encounter) ? BossProgramController.resumed(session, encounter) : null;
            input = state.input(); pendingAction = state.pending(); control = state.controller(); status = state.status();
            reason = state.reason(); epoch = state.epoch(); controlPending = state.controlPending();
            insideTicks = state.insideTicks(); outsideTicks = state.outsideTicks(); contactTicks = state.contactTicks();
            opportunities = state.opportunities(); eventCount = state.eventCount(); aiRequests = state.aiRequests(); humanRequests = state.humanRequests();
            completedTick = state.boundary().tick(); history.add(state.boundary());
            var protocol = checkpoint.protocol(); observationScope = protocol.scope();
            frame = protocol.frame(); priorKnowledge = protocol.priorKnowledge(); audit.addAll(protocol.audit());
            for (var cached : protocol.requests()) requests.put(cached.request().requestId(), new Cached(cached.request(), cached.result()));
        }
        wire = new ProgramWire(settings.network());
        replica = new ProgramReplica(new ProgramWire(settings.network()), StandardProgramOperations.registry(),
                StandardProgramOperations.limits());
        sync = new ProgramSyncServer(wire, pending::add, settings.clockPeriod());
        publish(session.checkpoint());
        if (checkpoint != null && !checkpoint.projectionHash().equals(PlaytestJson.digest(PlaytestEvidence.projection(this))))
            throw new Failure("PROJECTION_MISMATCH", "restored first frame differs from the checkpoint authority boundary");
    }

    public static PlaytestSession restore(PlaytestCheckpoint checkpoint) {
        return restore(checkpoint, checkpoint.scenario().formalCard().program());
    }
    static PlaytestSession restore(PlaytestCheckpoint checkpoint, CardProgram.Compiled compiled) {
        return new PlaytestSession(checkpoint.scenario(), compiled, checkpoint);
    }
    static PlaytestSession fork(PlaytestCheckpoint checkpoint, Role role, CardProgram.Compiled compiled) {
        var s = checkpoint.state();
        if (s.status() != Status.ACTIVE && s.status() != Status.PAUSED)
            throw new Failure("INVALID_CHECKPOINT", "fork requires an active or paused checkpoint");
        var d = checkpoint.scenario();
        var scenario = new Scenario(d.version(), d.owner(), d.card(), d.initial(), d.boss(), d.groundTop(), d.motion(),
                d.evaluation(), role, d.endPolicy(), d.maxTicks(), d.obstacles(), d.bossPath(), d.companions());
        var state = new PlaytestCheckpoint.State(s.boundary(), s.encounter(), Input.NEUTRAL, null, Controller.PAUSED,
                Status.PAUSED, "fork-awaiting-control", s.epoch() + 1, false, s.insideTicks(), s.outsideTicks(), s.contactTicks(),
                s.opportunities(), s.eventCount(), s.aiRequests(), s.humanRequests(), s.collisions(), PlaytestParty.neutral(scenario));
        var protocol = new PlaytestCheckpoint.Protocol(java.util.UUID.randomUUID().toString(), null, "REVIEW_CORRECTION", List.of(),
                List.of(Map.of("kind", "FORK_CONTROL_RESET", "tick", s.boundary().tick(), "pendingCancelled", s.pending() != null,
                        "originalRole", d.role(), "role", role)));
        // Geometry is checked using the original input-independent render fields; the reset is a recorded control handoff.
        return restore(new PlaytestCheckpoint(checkpoint.version(), checkpoint.runtimeVersion(), checkpoint.codeHash(), scenario,
                checkpoint.programHash(), checkpoint.runtime(), state, protocol,
                new PlaytestCheckpoint.Cursor(s.boundary().tick(), checkpoint.cursor().decisions(), 1), checkpoint.projectionHash()), compiled);
    }
    synchronized void boundarySink(java.util.function.BiConsumer<PlaytestSession, Boundary> sink) { boundarySink = sink; }

    public synchronized PlaytestCheckpoint checkpoint() {
        var state = new PlaytestCheckpoint.State(history.getLast(), encounter, input, pendingAction, control, status, reason,
                epoch, controlPending, insideTicks, outsideTicks, contactTicks, opportunities, eventCount, aiRequests, humanRequests,
                collisions.checkpoint(), companionInputs);
        var protocol = new PlaytestCheckpoint.Protocol(observationScope, frame, priorKnowledge,
                requests.values().stream().map(c -> new PlaytestCheckpoint.Cached(c.request(), c.result())).toList(), audit());
        return new PlaytestCheckpoint(PlaytestCheckpoint.FORMAT, RUNTIME_VERSION, PlaytestEvidence.codeHash(), scenario, programHash,
                java.util.Base64.getEncoder().encodeToString(ProgramSessionCodec.encode(runtimeSnapshot(), StandardProgramOperations.limits())),
                state, protocol, new PlaytestCheckpoint.Cursor(completedTick, aiRequests + humanRequests, audit.size()),
                PlaytestJson.digest(PlaytestEvidence.projection(this)));
    }

    /** Gameplay digest is independent of UUID receipts, image encodings and filesystem cursors. */
    synchronized String stateDigest() {
        return PlaytestEvidence.digest(Map.of("runtime", runtimeSnapshot(), "player", world.body(), "input", input,
                "collisions", collisions.checkpoint(), "localArea", history.getLast().localArea(), "bossPose", world.boss(),
                "companions", lastBoundary().companions(), "companionInputs", companionInputs,
                "counts", List.of(insideTicks, outsideTicks, contactTicks, opportunities, (long)eventCount)));
    }
    synchronized Boundary lastBoundary() { return history.getLast(); }
    synchronized boolean hasPendingAction() { return pendingAction != null; }
    synchronized Result resumePending() {
        if (pendingAction == null) throw new Failure("NO_PENDING_ACTION", "checkpoint has no unfinished action");
        return finishPending();
    }
    /** Offline fixed-effective-input verification, never an HTTP/player action. */
    synchronized Boundary replayBoundary(Boundary recorded) {
        if (recorded.tick() != completedTick + 1 || completedTick >= scenario.maxTicks()
                || status != Status.ACTIVE && status != Status.PAUSED)
            throw new Failure("INVALID_REPLAY", "replay must advance a complete valid boundary");
        input = recorded.input();
        companionInputs = recorded.companionInputs();
        if (companionInputs.size() != scenario.companions().size()) throw new Failure("INVALID_REPLAY", "incomplete joint input");
        return advanceOne();
    }

    public Scenario scenario() { return scenario; }
    public synchronized List<Boundary> history() { return List.copyOf(history); }
    public synchronized ProgramSession.Snapshot runtimeSnapshot() {
        if (session.runtime().tick() != history.getLast().tick())
            throw new Failure("INVALID_BOUNDARY", "authority did not finish its last boundary");
        return session.checkpoint();
    }
    public synchronized ProgramRenderView.Snapshot projection() { return view; }
    synchronized Object participants() {
        if (scenario.role() != Role.DIAGNOSTIC) throw new Failure("ROLE_REQUIRED", "roster requires diagnostic access");
        var o = observe();
        var players = new ArrayList<Object>();
        players.add(PlaytestParty.observation(PLAYER, o.player(), input, scenario.motion(), o.inArena(), insideTicks,
                outsideTicks, contactTicks, opportunities, "PRIMARY"));
        for (int i = 0; i < companionInputs.size(); i++) {
            var p = lastBoundary().companions().get(i);
            players.add(PlaytestParty.observation(p.id(), p.player(), companionInputs.get(i), scenario.motion(), p.inArena(),
                    p.inArenaTicks(), p.outOfArenaTicks(), p.contactTicks(), p.hitOpportunities(), scenario.companions().get(i).script().name()));
        }
        return Map.of("scope", "SYNTHETIC_PLAYERS", "players", players, "tick", o.tick(), "observationId", o.observationId(),
                "controlEpoch", epoch, "controller", control, "bossPose", world.boss(), "contacts", lastBoundary().contacts());
    }
    public synchronized Object diagnosticGeometry() {
        if (scenario.role() != Role.DIAGNOSTIC) throw new Failure("ROLE_REQUIRED", "diagnostic geometry requires a diagnostic run");
        return Map.of("members", view.members().stream().map(m -> Map.of("position", m.position(), "direction", m.direction(),
                        "radius", m.style().hitRadius(m.collisionProfile()), "beamLength", m.beamLength(),
                        "laser", m.collisionProfile() instanceof com.bitsson.gensokyou.danmaku.program.ops.CollisionProfile.Laser,
                        "damaging", m.damaging())).toList(),
                "contacts", history.getLast().contacts(), "localArea", history.getLast().localArea(),
                "sources", history.getLast().sources(), "bossPose", world.boss());
    }
    public synchronized List<Object> audit() { return List.copyOf(audit); }
    public synchronized Frame frame() { return frame; }
    public synchronized String activeEvaluation() {
        return control == Controller.HUMAN ? "human-realtime-v1" : scenario.evaluation().id();
    }
    public synchronized String priorKnowledge() { return priorKnowledge; }
    synchronized void priorKnowledge(String value) {
        if (!List.of("UNDECLARED", "FIRST_LOOK_DECLARED", "FAMILIAR_SCORE", "REVIEW_CORRECTION").contains(value))
            throw new Failure("INVALID_PROVENANCE", "unknown prior knowledge declaration");
        priorKnowledge = value;
    }
    synchronized void bindMatrix(PlaytestMatrixBinding binding) {
        if (completedTick != 0 || !audit.isEmpty()) throw new Failure("INVALID_MATRIX_BINDING", "matrix binding belongs to a new run");
        audit(java.util.Map.of("kind", "MATRIX_CASE", "binding", binding));
    }
    public synchronized void diagnosticAccess(String operation) {
        if (scenario.role() != Role.DIAGNOSTIC) throw new Failure("ROLE_REQUIRED", "create a new DIAGNOSTIC run for this operation");
        audit(Map.of("kind", "DIAGNOSTIC_ACCESS", "operation", operation, "tick", completedTick, "controlEpoch", epoch));
    }

    public synchronized Frame confirm(Frame candidate) {
        var observed = observe();
        if (candidate.controlEpoch() != epoch) throw new Failure("STALE_CONTROL", "control epoch changed");
        if (candidate.expectedTick() != observed.tick() || !candidate.observationId().equals(observed.observationId())
                || candidate.projectionRevision() != view.revision())
            throw new Failure("STALE_FRAME", "frame is not the current session boundary");
        if (candidate.kind().equals("RENDERED_HUMAN") && control != Controller.HUMAN)
            throw new Failure("INVALID_FRAME", "render-only confirmation belongs to human realtime control");
        if (frame != null && frame.frameId().equals(candidate.frameId())) {
            if (!frame.equals(candidate)) throw new Failure("FRAME_CONFLICT", "frameId payload differs");
            return frame;
        }
        audit(Map.of("kind", candidate.kind().equals("CAPTURED_PNG") ? "CAPTURED_FRAME" : "HUMAN_RENDERED_FRAME", "frame", candidate, "role", scenario.role()));
        frame = candidate;
        return frame;
    }
    public String programHash() { return programHash; }
    Map<String, Object> formats() { return formats; }

    synchronized PlaytestStrategy.Decision advise(PlaytestStrategy.Config config, long expectedTick, long expectedEpoch,
                                                  String observationId, String frameId) {
        return advise(config, expectedTick, expectedEpoch, observationId, frameId, null);
    }
    synchronized PlaytestStrategy.Decision advise(PlaytestStrategy.Config config, long expectedTick, long expectedEpoch,
                                                  String observationId, String frameId, PlaytestPerception.Visible visible) {
        if (expectedEpoch != epoch) throw new Failure("STALE_CONTROL", "control epoch changed");
        requireActive();
        if (control != Controller.AI || controlPending || pendingAction != null)
            throw new Failure("CONTROL_REQUIRED", "reference advice requires current exclusive AI control");
        var observed = observe();
        if (expectedTick != observed.tick() || !observed.observationId().equals(observationId))
            throw new Failure("STALE_OBSERVATION", "advice observation is no longer current");
        if (scenario.role() != Role.DIAGNOSTIC && (frame == null || !frame.frameId().equals(frameId)
                || !frame.observationId().equals(observationId) || !frame.kind().equals("CAPTURED_PNG")))
            throw new Failure("FRAME_REQUIRED", "reference advice requires the current captured observation");
        if (PlaytestStrategy.ADAPTIVE.contains(config.kind())) {
            if (scenario.role() != Role.VISIBLE_ASSIST) throw new Failure("ROLE_REQUIRED", "visible reference controller requires a VISIBLE_ASSIST run");
            if (visible == null) throw new Failure("PERCEPTION_REQUIRED", "current sampled visible primitives required");
            if (visible.current().tick() != completedTick || !visible.current().frameId().equals(frameId))
                throw new Failure("STALE_FRAME", "visible primitives belong to a different frame");
            if (visible.previous() != null && !wasCaptured(visible.previous()))
                throw new Failure("STALE_FRAME", "visible history was not captured in this session");
        }
        boolean personal = config.kind().equals("personal_only");
        if (personal && scenario.role() != Role.DIAGNOSTIC)
            throw new Failure("ROLE_REQUIRED", "personal-only label assistance requires a DIAGNOSTIC run");
        if (personal && visible != null) throw new Failure("INVALID_PERCEPTION", "personal-only diagnostic adapter supplies its own current threats");
        boolean trackBoss = scenario.role() == Role.DIAGNOSTIC && scenario.bossPath() != BossPath.STATIONARY;
        var own = PlaytestStrategy.Own.current(scenario, observed, trackBoss ? world.boss().frame().origin() : scenario.boss());
        var decision = personal ? PlaytestStrategy.personal(config, own, PlaytestSources.personal(sourceMapping, view, session.runtime()))
                : PlaytestStrategy.decide(config, own, visible);
        var entry = new LinkedHashMap<String, Object>(Map.of("kind", "STRATEGY_ADVICE", "tick", completedTick, "role", scenario.role(),
                "observationId", observationId, "strategy", config, "selected", decision.selected(),
                "scope", decision.scope(), "reason", decision.reason(),
                "candidateScores", decision.candidates().stream().map(PlaytestStrategy.Candidate::score).toList()));
        if (visible != null) entry.put("perception", visible);
        entry.put("bossKnowledge", trackBoss ? "DIAGNOSTIC_CURRENT_CENTER" : "INITIAL_ANCHOR");
        entry.put("candidates", decision.candidates());
        if (personal) {
            entry.put("diagnosticAccess", "REVIEWED_PERSONAL_LABEL_FILTER");
            entry.put("sourceMapping", sourceMapping);
            entry.put("sourceMappingHash", PlaytestJson.digest(sourceMapping));
        }
        audit(entry);
        return decision;
    }
    private boolean wasCaptured(PlaytestPerception.Sample sample) {
        for (var value : audit) if (value instanceof Map<?, ?> entry && "CAPTURED_FRAME".equals(entry.get("kind"))) {
            var captured = PlaytestJson.GSON.fromJson(PlaytestJson.tree(entry.get("frame")), Frame.class);
            if (captured.frameId().equals(sample.frameId()) && captured.expectedTick() == sample.tick()) return true;
        }
        return false;
    }

    public synchronized Observation observe() {
        Boundary completed = history.getLast();
        long tick = completed.tick();
        return new Observation(VERSION, tick, observationScope + ":" + epoch + ":" + tick, epoch, control, status, reason,
                completed.player(), new Box(completed.player().box(scenario.motion())), input, scenario.motion().calibration(),
                completed.inArena(), insideTicks, outsideTicks, completed.liveMembers(), contactTicks,
                opportunities, programHash, scenario.role(), view.revision(), activeEvaluation(), priorKnowledge);
    }

    public synchronized Result step(Step request) {
        Cached cached = requests.get(request.requestId());
        if (cached != null) {
            if (!cached.request().equals(request)) throw new Failure("REQUEST_CONFLICT", "requestId payload differs");
            if (request.controlEpoch() != epoch) throw new Failure("STALE_CONTROL", "control epoch changed");
            return cached.result();
        }
        if (request.controlEpoch() != epoch) throw new Failure("STALE_CONTROL", "control epoch changed");
        requireActive();
        if (pendingAction != null) throw new Failure("ACTION_PENDING", "resume the checkpoint action before submitting a new decision");
        if (controlPending) throw new Failure("CONTROL_PENDING", "control transfer is pending");
        if (control != request.controller()) throw new Failure("CONTROL_REQUIRED", "request controller does not own this session");
        Observation observed = observe();
        if (request.expectedTick() != observed.tick() || !request.observationId().equals(observed.observationId()))
            throw new Failure("STALE_OBSERVATION", "observation is no longer current");
        if (scenario.role() != Role.DIAGNOSTIC && (frame == null || !frame.frameId().equals(request.frameId())
                || !frame.observationId().equals(observed.observationId())
                || control == Controller.AI && !frame.kind().equals("CAPTURED_PNG")))
            throw new Failure("FRAME_REQUIRED", "render and capture the current first-person observation before acting");
        Evaluation evaluation = control == Controller.HUMAN ? Evaluation.named("human-realtime-v1") : scenario.evaluation();
        if (request.holdTicks() < evaluation.minimumHoldTicks() || request.holdTicks() > evaluation.maximumHoldTicks())
            throw new Failure("INVALID_ACTION", "holdTicks is outside the selected profile");
        int count = evaluation.reactionTicks() + request.holdTicks();
        var decided = PlaytestParty.decide(scenario, request);
        if (count > MAX_STEP_TICKS) throw new Failure("STEP_BUDGET", "step exceeds tick budget");
        if ((control == Controller.AI ? aiRequests >= MAX_REQUESTS : humanRequests >= MAX_HUMAN_REQUESTS)) {
            stop(Status.INCOMPLETE, "request-budget");
            throw new Failure("RUN_BUDGET", "request budget exhausted");
        }
        long start = observed.tick();
        if (request.controller() == Controller.AI) aiRequests++; else humanRequests++;
        frame = null;
        long effective = start + evaluation.reactionTicks() + 1;
        pendingAction = new PlaytestCheckpoint.Pending(request, start, effective, start + count, List.of(), List.of());
        return finishPending(decided);
    }

    private Result finishPending() {
        return finishPending(PlaytestParty.decide(scenario, pendingAction.request()));
    }
    private Result finishPending(List<Input> decided) {
        var action = pendingAction;
        var events = new ArrayList<>(action.events());
        var contacts = new ArrayList<>(action.contacts());
        while (session.runtime().tick() < action.untilTick() && status == Status.ACTIVE && !controlPending) {
            if (session.runtime().tick() >= scenario.maxTicks()) { stop(Status.INCOMPLETE, "tick-budget"); break; }
            if (session.runtime().tick() + 1 >= action.effectiveTick()) {
                input = action.request().input(); companionInputs = decided;
            }
            long previousTick = completedTick;
            Boundary boundary = advanceOne();
            events.addAll(boundary.events()); contacts.addAll(boundary.contacts());
            pendingAction = new PlaytestCheckpoint.Pending(action.request(), action.startTick(), action.effectiveTick(), action.untilTick(), events, contacts);
            if (boundarySink != null && completedTick > previousTick) boundarySink.accept(this, boundary);
        }
        if (controlPending) clearInputs();
        if (status == Status.ACTIVE && session.runtime().tick() >= scenario.maxTicks()) stop(Status.INCOMPLETE, "tick-budget");
        pendingAction = null;
        Result result = new Result(observe(), action.effectiveTick(), Math.toIntExact(history.getLast().tick() - action.startTick()), events, contacts);
        requests.put(action.request().requestId(), new Cached(action.request(), result));
        return result;
    }

    private void sample(Boundary boundary) {
        world.sample(boundary.tick(), boundary.player(), boundary.companions().stream().map(PlaytestParty.Peer::player).toList());
    }
    private Boundary advanceOne() {
        long tick = session.runtime().tick() + 1;
        Body moved = PlaytestMotion.advance(world.body(), input, scenario.motion());
        // Grounded/block movement is outside the M1 airborne profile; never silently approximate it.
        var others = new ArrayList<Body>();
        for (int i = 0; i < companionInputs.size(); i++)
            others.add(PlaytestMotion.advance(world.companions().get(i), companionInputs.get(i), scenario.motion()));
        if (!world.airborne(moved) || others.stream().anyMatch(p -> !world.airborne(p))) {
            stop(Status.INVALID, world.airborne(moved) ? "companion-outside-airborne-motion-profile" : "outside-airborne-motion-profile");
            return new Boundary(completedTick, world.body(), input, List.of(), List.of(), world.inArena(),
                    session.runtime().liveMembers(), lastBoundary().localArea(), lastBoundary().sources(), lastBoundary().routeMargin(),
                    world.boss(), lastBoundary().companions(), lastBoundary().bindings());
        }
        world.sample(tick, moved, others);
        collisions.beginTick();
        try {
            long start = metrics == null ? 0 : System.nanoTime();
            session.advance(tick, BossProgramSettings.standard().maxEvents());
            if (metrics != null) metrics.advanced(start);
            var rawEvents = session.runtime().drainEvents();
            List<Fact> events = facts(rawEvents);
            List<PlaytestCollision.Contact> hits = collisions.contacts();
            double localDistance = world.body().feet().subtract(scenario.initial().feet()).length();
            Long firstExit = history.getLast().localArea().firstExitTick();
            if (firstExit == null && localDistance > PlaytestEvaluation.LOCAL_RADIUS) firstExit = tick;
            var snapshot = session.checkpoint();
            var boundary = new Boundary(tick, world.body(), input, events, hits, world.inArena(), session.runtime().liveMembers(),
                    new LocalArea(PlaytestEvaluation.LOCAL_RADIUS, localDistance, firstExit), PlaytestSources.measure(sourceMapping, rawEvents, hits),
                    collisions.margin(), world.boss(), PlaytestParty.sample(world, companionInputs, lastBoundary().companions(), collisions),
                    others.isEmpty() ? List.of() : PlaytestParty.bindings(snapshot.runtime().groups()));
            start = metrics == null ? 0 : System.nanoTime();
            publish(snapshot);
            if (metrics != null) metrics.projected(start, view);
            history.add(boundary);
            completedTick = tick;
            if (world.inArena()) insideTicks++; else outsideTicks++;
            if (hits.stream().anyMatch(c -> c.kind().equals("CONTACT") && c.player().equals(PLAYER.toString()))) contactTicks++;
            opportunities += hits.stream().filter(c -> c.hitOpportunity() && c.player().equals(PLAYER.toString())).count();
            eventCount += events.size() + hits.size();
            if (eventCount >= MAX_EVENTS) stop(Status.INCOMPLETE, "record-event-budget");
            if (scenario.endPolicy() == EndPolicy.FIRST_CONTACT && contactTicks > 0) stop(Status.FIRST_CONTACT, "first-contact");
            return boundary;
        } catch (RuntimeException failure) {
            // No later action may continue a partially evaluated authority boundary.
            sample(history.getLast());
            stop(Status.INVALID, "authority-failure:" + failure.getClass().getSimpleName());
            throw failure;
        }
    }

    private void publish(ProgramSession.Snapshot snapshot) {
        var projection = collisions.project(ReplicaState.capture(snapshot, wire));
        sync.publish(projection, ProgramMotionBounds.groups(projection), world.body().eyes(scenario.motion()), 1.0E6);
        for (byte[] packet : pending) replica.receive(packet, (int)session.runtime().tick());
        pending.clear();
        if (replica.failures() != 0) throw new Failure("PROJECTION_MISMATCH", "replica rejected authority data");
        view = replica.renderView(new ProgramReplica.Scope(DIMENSION, OWNER), session.runtime().tick())
                .orElseGet(() -> new ProgramRenderView.Snapshot(session.runtime().tick(), projection.image().revision(),
                        encounter.epoch(), List.of(), List.of(), List.of(), List.of()));
    }

    public synchronized Observation control(long expectedTick, long expectedEpoch, Controller next) {
        return control(expectedTick, expectedEpoch, next, "explicit-control", false);
    }

    /** May be called before taking the session monitor: an in-flight step stops at its next complete boundary. */
    public void signalControl(long expectedTick, long expectedEpoch) {
        if (expectedEpoch == epoch && expectedTick >= 0 && expectedTick <= completedTick) controlPending = true;
    }

    public synchronized Observation control(long expectedTick, long expectedEpoch, Controller next, String why, boolean interrupt) {
        if (status != Status.ACTIVE && status != Status.PAUSED) throw new Failure("SESSION_ENDED", "session has ended");
        if (expectedEpoch != epoch || expectedTick < 0 || (interrupt ? expectedTick > completedTick : expectedTick != completedTick))
            throw new Failure("STALE_CONTROL", "control request is no longer current");
        audit(Map.of("kind", "CONTROL", "tick", completedTick, "from", control, "to", next,
                "controlEpoch", epoch + 1, "reason", why, "interruptedAction", controlPending));
        clearInputs();
        pendingAction = null;
        frame = null;
        controlPending = false;
        control = next;
        epoch++;
        status = next == Controller.PAUSED ? Status.PAUSED : Status.ACTIVE;
        reason = next == Controller.PAUSED ? why : "";
        return observe();
    }

    private void audit(Object value) {
        if (audit.size() >= MAX_RUN_TICKS * 4 + 2048) {
            stop(Status.INCOMPLETE, "observation-audit-budget");
            throw new Failure("AUDIT_BUDGET", "observation audit budget exhausted");
        }
        audit.add(value);
    }

    private void requireActive() {
        if (status != Status.ACTIVE) throw new Failure("SESSION_NOT_ACTIVE", "session is " + status);
    }
    private void clearInputs() { input = Input.NEUTRAL; companionInputs = PlaytestParty.neutral(scenario); }
    private void stop(Status next, String why) { status = next; reason = why; clearInputs(); frame = null; }

    synchronized void invalidate(String why) { stop(Status.INVALID, why); }
    synchronized void incomplete(String why) { stop(Status.INCOMPLETE, why); }
    synchronized boolean closed() { return closed; }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        boundarySink = null;
        pendingAction = null; frame = null; controlPending = false;
        pending.clear(); requests.clear();
        if (controller != null) controller.close();
        session.runtime().drainEvents();
        clearInputs();
        control = Controller.PAUSED;
        epoch++;
        if (status == Status.ACTIVE || status == Status.PAUSED) status = Status.CLOSED;
    }

    static List<Fact> facts(List<DanmakuWorldRuntime.Event> events) {
        return events.stream().map(event -> new Fact(event.tick(), event.revision(), event.kind().name(),
                event.group(), event.reason(), event.members().stream().sorted(MEMBER_ORDER).toList(),
                event.targets().stream().map(Object::toString).toList(), event.point(),
                event.plan() == null ? null : event.plan().birthTick(),
                event.plan() == null ? null : event.plan().source().frame().origin(),
                event.plan() == null ? null : event.plan().aimLocal())).toList();
    }
}
