package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.server.DanmakuWorldRuntime;
import java.util.List;
import java.util.Objects;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Complete authority plus its protocol receipts. Images and recorder file offsets live in the envelope. */
public record PlaytestCheckpoint(int version, String runtimeVersion, String codeHash, Scenario scenario,
                                 String programHash, String runtime, State state, Protocol protocol,
                                 Cursor cursor, String projectionHash) {
    public static final int FORMAT = 2; // moving owner, roster inputs and target-specific episodes
    public PlaytestCheckpoint {
        if (version != FORMAT || !RUNTIME_VERSION.equals(runtimeVersion))
            throw new Failure("INCOMPATIBLE_CHECKPOINT", "unsupported playtest checkpoint version");
        Objects.requireNonNull(scenario); Objects.requireNonNull(state); Objects.requireNonNull(protocol);
        Objects.requireNonNull(cursor); Objects.requireNonNull(projectionHash); Objects.requireNonNull(codeHash);
        if (runtime == null || runtime.length() > 12 * 1024 * 1024 || programHash == null)
            throw new Failure("INVALID_CHECKPOINT", "bounded native session snapshot required");
        if (state.boundary().tick() != cursor.tick() || state.epoch() < 1 || cursor.tick() < 0)
            throw new Failure("INVALID_CHECKPOINT", "checkpoint cursors disagree");
    }

    public record Pending(Step request, long startTick, long effectiveTick, long untilTick,
                          List<PlaytestSession.Fact> events, List<PlaytestCollision.Contact> contacts) {
        public Pending { events = List.copyOf(events); contacts = List.copyOf(contacts); }
    }
    public record Cached(Step request, PlaytestSession.Result result) {}
    public record Cursor(long tick, int decisions, int auditEntries) {}
    public record State(PlaytestSession.Boundary boundary, DanmakuWorldRuntime.Encounter encounter,
                        Input input, Pending pending, Controller controller, Status status, String reason,
                        long epoch, boolean controlPending, long insideTicks, long outsideTicks,
                        long contactTicks, long opportunities, int eventCount, int aiRequests, int humanRequests,
                        PlaytestCollision.State collisions, List<Input> companionInputs) {
        public State { companionInputs = List.copyOf(companionInputs); }
    }
    public record Protocol(String scope, Frame frame, String priorKnowledge, List<Cached> requests, List<Object> audit) {
        public Protocol { requests = List.copyOf(requests); audit = List.copyOf(audit); }
    }
}
