package com.bitsson.gensokyou.ritual.doll;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A single invocation. Only the control revision changes on user commands and terminal transitions. */
final class DollExecution {
    enum Status {
        QUEUED, WAITING_POWER, RUNNING, WAITING_QUOTA, WAITING_READING, LOADING, BACKOFF, TIMEOUT, PAUSED, FAILED,
        COMPLETED, STOPPED, INTERRUPTED;

        boolean terminal() { return this == COMPLETED || this == STOPPED || this == INTERRUPTED; }
        boolean pausable() { return !terminal() && this != PAUSED && this != FAILED && this != TIMEOUT; }
    }

    /** No work started, a value or target is prepared, or a charged move is in flight. */
    static final int IDLE = 0, PREPARED = 1, MOVING = 2;

    final UUID id, task, dispatcher;
    final int version;
    final String graph, inputs;
    final DollTaskGraph document;
    final List<DollOperations.Step> steps;
    final Map<String, DollValue> initial;
    final boolean shift;
    Status status = Status.QUEUED;
    UUID doll;
    long revision, spent, rounds, order;
    int step, reserved, loadingTicks, retries, delay, attempt = 1;
    boolean paid;
    int phase;
    String reason = "";
    Map<String, DollValue> vars;
    @Nullable DollWorldTarget locked;
    @Nullable DollValue pending;
    final List<DollOperations.Observation> observations = new ArrayList<>();
    final DollReadings readings = new DollReadings();

    DollExecution(UUID id, UUID task, UUID dispatcher, int version, String graph) {
        this(id, task, dispatcher, version, graph, "", false);
    }

    DollExecution(UUID id, UUID task, UUID dispatcher, int version, String graph, String inputs, boolean restoring) {
        this.id = id;
        this.task = task;
        this.dispatcher = dispatcher;
        this.version = version;
        this.graph = graph;
        this.inputs = inputs;
        this.document = restoring ? DollTaskGraph.stored(graph, true) : DollTaskGraph.read(graph, true, dim -> true);
        var changes = inputs.isEmpty() ? Map.<String, DollValue>of() : document.variables().overrides(inputs, !restoring);
        if (inputs.isEmpty() && !document.variables().parameters().isEmpty())
            throw new IllegalArgumentException("input_format");
        this.initial = document.initial(changes);
        this.vars = new LinkedHashMap<>(initial);
        this.steps = document.steps();
        this.shift = document.mode().equals("shift");
        if (DollTaskGraph.bytes(DollVariables.encodeValues(initial)) > DollOperations.MAX_STATE_BYTES)
            throw new IllegalArgumentException("value_limit");
    }

    String currentNode() { return steps.get(step).node(); }
    boolean assignment() { return steps.get(step).assignment(); }

    int remainingPrice() {
        int price = steps.size() - step - (paid ? 1 : 0);
        if (document.operations()) for (int i = step; i < steps.size(); i++) {
            for (var query : document.program().queries(steps.get(i)).entrySet())
                if (readings.get(i + 1, query.getKey()) == null) price += query.getValue();
        }
        return price;
    }

    /** The target of the current move, whether locked or still resolvable from this round's table. */
    @Nullable DollWorldTarget currentTarget() {
        if (locked != null) return locked;
        if (assignment()) return null;
        try { return document.targetAt(step, vars); }
        catch (RuntimeException unavailable) { return null; }
    }

    long targetChunk() {
        var target = locked != null ? locked : document.targetAt(step, vars);
        return new ChunkPos(target.pos()).toLong();
    }

    /** The launch-value movement plan, kept for the phase-1 recovery checks and record display. */
    List<DollTaskGraph.Move> plan() { return document.movement(initial); }

    void prepare() { prepare(DollSensors.OFFLINE); }

    void prepare(DollSensors.Resolver resolver) {
        if (phase != IDLE) return;
        if (assignment()) {
            pending = document.program().value(steps.get(step), vars, resolver);
            phase = PREPARED;
        } else {
            locked = document.operations() ? document.program().target(steps.get(step), vars, resolver) : document.targetAt(step, vars);
            phase = PREPARED;
        }
    }

    /** Charge, commit the prepared value and advance. A pure assignment never owns a ticket. */
    boolean commitAssignment() {
        if (phase != PREPARED || !assignment() || pending == null) throw new IllegalStateException("Not prepared");
        var current = steps.get(step);
        charge();
        var before = vars.get(current.ref());
        var next = new LinkedHashMap<>(vars);
        next.put(current.ref(), pending);
        vars = next;
        if (observations.size() >= DollOperations.MAX_OBSERVATIONS) observations.removeFirst();
        var declaration = document.variables().declaration(current.ref());
        observations.add(new DollOperations.Observation(step + 1, current.node(), current.ref(),
                declaration == null ? current.ref() : declaration.name(), before, pending));
        while (observations.size() > 1 && observationBytes() > 32 * 1024) observations.removeFirst();
        return advanceStep();
    }

    private int observationBytes() {
        var list = new JsonArray();
        observations.forEach(observation -> list.add(observation.json()));
        return list.toString().length();
    }

    void markMoving() { phase = MOVING; }

    /** Release the locked target and move to the next step; false when this was the last step. */
    boolean advanceStep() {
        paid = false;
        locked = null;
        pending = null;
        phase = IDLE;
        if (step + 1 < steps.size()) { step++; return true; }
        return false;
    }

    void resetRound() {
        vars = new LinkedHashMap<>(initial);
        observations.clear();
        readings.clear();
        paid = false;
        locked = null;
        pending = null;
        phase = IDLE;
        step = 0;
        clearWait();
    }

    void charge() {
        if (paid) return;
        if (reserved <= 0) throw new IllegalStateException("Missing reservation");
        reserved--;
        spent++;
        paid = true;
    }

    void clearWait() {
        loadingTicks = retries = delay = 0;
        reason = "";
    }

    /** Validate every statically resolvable step. Live targets are validated at departure. */
    List<DollTaskGraph.Move> preflight() {
        return plan();
    }

    CompoundTag save() {
        CompoundTag n = new CompoundTag();
        n.putUUID("Id", id);
        n.putUUID("Task", task);
        n.putUUID("Dispatcher", dispatcher);
        n.putInt("DefinitionVersion", version);
        n.putString("Graph", graph);
        if (!inputs.isEmpty()) n.putString("Inputs", inputs);
        n.putString("Status", status.name());
        if (doll != null) n.putUUID("Doll", doll);
        n.putLong("Revision", revision);
        n.putLong("Spent", spent);
        n.putLong("Rounds", rounds);
        n.putLong("Order", order);
        n.putInt("Step", step);
        n.putInt("Steps", steps.size());
        n.putString("Node", currentNode());
        n.putInt("Reserved", reserved);
        n.putBoolean("Paid", paid);
        n.putInt("Attempt", attempt);
        n.putInt("LoadingTicks", loadingTicks);
        n.putInt("Retries", retries);
        n.putInt("Delay", delay);
        n.putString("Reason", reason);
        var runtime = runtime().toString();
        if (runtime.length() > 20_000) n.putByteArray("RuntimeData", runtime.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        else n.putString("Runtime", runtime);
        readings.save(n);
        return n;
    }

    private JsonObject runtime() {
        var root = new JsonObject();
        root.addProperty("vars", DollVariables.encodeValues(vars));
        if (locked != null) root.add("locked", locked.json());
        root.addProperty("phase", phase);
        if (!observations.isEmpty()) {
            var list = new JsonArray();
            observations.forEach(observation -> list.add(observation.json()));
            root.add("observations", list);
        }
        return root;
    }

    /** An interrupted execution reopens at its first step with the launch snapshot. */
    String interruptedRuntime() {
        var root = new JsonObject();
        root.addProperty("vars", DollVariables.encodeValues(initial));
        root.addProperty("phase", IDLE);
        return root.toString();
    }

    static DollExecution load(CompoundTag n) {
        DollExecution e = new DollExecution(n.getUUID("Id"), n.getUUID("Task"), n.getUUID("Dispatcher"),
                n.getInt("DefinitionVersion"), n.getString("Graph"), n.getString("Inputs"), true);
        e.status = Status.valueOf(n.getString("Status"));
        if (n.hasUUID("Doll")) e.doll = n.getUUID("Doll");
        e.revision = n.getLong("Revision");
        e.spent = n.getLong("Spent");
        e.rounds = n.getLong("Rounds");
        e.order = n.getLong("Order");
        e.step = n.getInt("Step");
        e.reserved = n.getInt("Reserved");
        e.paid = n.getBoolean("Paid");
        e.attempt = n.getInt("Attempt");
        e.loadingTicks = n.getInt("LoadingTicks");
        e.retries = n.getInt("Retries");
        e.delay = n.getInt("Delay");
        e.reason = n.getString("Reason");
        if (n.contains("Steps") && n.getInt("Steps") != e.steps.size()) throw new IllegalArgumentException("Invalid execution");
        if (e.step < 0 || e.step >= e.steps.size()) throw new IllegalArgumentException("Invalid execution");
        e.readings.load(n, e);
        e.readRuntime(n.contains("RuntimeData") ? new String(n.getByteArray("RuntimeData"), java.nio.charset.StandardCharsets.UTF_8)
                : n.getString("Runtime"));
        if (!e.currentNode().equals(n.getString("Node")) || e.revision <= 0 || e.attempt <= 0
                || e.spent < 0 || e.reserved < 0 || e.reserved > e.document.price()
                || e.doll == null && (e.reserved > 0 || e.paid) || e.doll != null && (e.status.terminal()
                || e.reserved != (e.status == Status.FAILED ? 0 : e.remainingPrice())
                || e.phase == PREPARED && e.paid || e.phase == MOVING && !e.paid)
                || e.phase == PREPARED && !e.assignment() && e.locked == null)
            throw new IllegalArgumentException("Invalid execution");
        return e;
    }

    /** Phase-1 saves have no runtime frame: their values are still the launch snapshot. */
    private void readRuntime(String source) {
        if (source.isEmpty()) {
            vars = new LinkedHashMap<>(initial);
            phase = IDLE;
            if (paid && !assignment()) {
                locked = document.targetAt(step, vars);
                phase = MOVING;
            }
            return;
        }
        JsonObject root;
        try { root = DollSource.snapshot(source, 128 * 1024); }
        catch (RuntimeException invalid) { throw new IllegalArgumentException("Invalid execution"); }
        if (!root.has("vars") || !root.get("vars").isJsonPrimitive() || !root.getAsJsonPrimitive("vars").isString())
            throw new IllegalArgumentException("Invalid execution");
        var stored = document.variables().readValues(root.get("vars").getAsString(), false);
        vars = new LinkedHashMap<>(initial);
        for (var d : document.variables().declarations()) if (stored.containsKey(d.id())) vars.put(d.id(), stored.get(d.id()));
        if (DollTaskGraph.bytes(DollVariables.encodeValues(vars)) > DollOperations.MAX_STATE_BYTES)
            throw new IllegalArgumentException("Invalid execution");
        if (root.has("locked")) {
            if (!root.get("locked").isJsonObject()) throw new IllegalArgumentException("Invalid execution");
            locked = DollWorldTarget.read(root.getAsJsonObject("locked"));
        }
        phase = root.has("phase") ? root.get("phase").getAsInt() : IDLE;
        if (phase < IDLE || phase > MOVING) throw new IllegalArgumentException("Invalid execution");
        observations.clear();
        if (root.has("observations")) {
            var list = root.getAsJsonArray("observations");
            if (list.size() > DollOperations.MAX_OBSERVATIONS) throw new IllegalArgumentException("Invalid execution");
            for (var raw : list) {
                if (!(raw instanceof JsonObject entry)) throw new IllegalArgumentException("Invalid execution");
                String ref = entry.get("ref").getAsString();
                var declaration = document.variables().declaration(ref);
                if (declaration == null) throw new IllegalArgumentException("Invalid execution");
                var before = DollValue.read(declaration.type(), entry.get("before"), false, dim -> true);
                var after = DollValue.read(declaration.type(), entry.get("after"), false, dim -> true);
                observations.add(new DollOperations.Observation(entry.get("step").getAsInt(), entry.get("node").getAsString(),
                        ref, declaration.name(), before, after));
            }
        }
        if (phase == PREPARED && assignment()) pending = document.program().value(steps.get(step), vars,
                (node, input) -> readings.get(step + 1, node.id()).value());
    }
}
