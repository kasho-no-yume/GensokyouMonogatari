package com.bitsson.gensokyou.ritual.doll;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;

import java.util.List;
import java.util.UUID;

/** A single invocation. Only the control revision changes on user commands and terminal transitions. */
final class DollExecution {
    enum Status {
        QUEUED, WAITING_POWER, RUNNING, WAITING_QUOTA, LOADING, BACKOFF, TIMEOUT, PAUSED, FAILED,
        COMPLETED, STOPPED, INTERRUPTED;

        boolean terminal() { return this == COMPLETED || this == STOPPED || this == INTERRUPTED; }
        boolean pausable() { return !terminal() && this != PAUSED && this != FAILED && this != TIMEOUT; }
    }

    final UUID id, task, dispatcher;
    final int version;
    final String graph, inputs;
    final List<DollTaskGraph.Move> plan;
    final boolean shift;
    Status status = Status.QUEUED;
    UUID doll;
    long revision, spent, rounds, order;
    int step, reserved, loadingTicks, retries, delay, attempt = 1;
    boolean paid;
    String reason = "";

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
        var document = restoring ? DollTaskGraph.stored(graph, true) : DollTaskGraph.read(graph, true, dim -> true);
        if (inputs.isEmpty() && !document.variables().parameters().isEmpty())
            throw new IllegalArgumentException("input_format");
        this.plan = inputs.isEmpty() ? document.movement() : document.movement(document.variables().overrides(inputs, !restoring));
        this.shift = document.mode().equals("shift");
    }

    DollTaskGraph.Move current() { return plan.get(step); }
    long targetChunk() { return new ChunkPos(current().target().pos()).toLong(); }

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
        n.putString("Node", current().nodeId());
        n.putInt("Reserved", reserved);
        n.putBoolean("Paid", paid);
        n.putInt("Attempt", attempt);
        n.putInt("LoadingTicks", loadingTicks);
        n.putInt("Retries", retries);
        n.putInt("Delay", delay);
        n.putString("Reason", reason);
        return n;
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
        if (!e.current().nodeId().equals(n.getString("Node")) || e.revision <= 0 || e.attempt <= 0
                || e.spent < 0 || e.reserved < 0 || e.reserved > e.plan.size()
                || e.doll == null && (e.reserved > 0 || e.paid) || e.doll != null && (e.status.terminal()
                || e.reserved != e.plan.size() - e.step - (e.paid ? 1 : 0))) throw new IllegalArgumentException("Invalid execution");
        return e;
    }
}
