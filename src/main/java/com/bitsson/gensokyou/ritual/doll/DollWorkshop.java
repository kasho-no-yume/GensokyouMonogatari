package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.ritual.behavior.DollOrchestrationScaling;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Predicate;

import static com.bitsson.gensokyou.ritual.doll.DollDeployment.Custody;
import static com.bitsson.gensokyou.ritual.doll.DollDeployment.Location;
import static com.bitsson.gensokyou.ritual.doll.DollExecution.Status;

/** One active workshop. No world, player or block entity references survive a tick. */
public final class DollWorkshop {
    static final int VERSION = 1, MAX_RECEIPTS = 256;
    final DollTaskLibrary library;
    final UUID id;
    final BlockPos anchor;
    final int tier;
    final String layout;
    final long epoch;
    final Map<UUID, DollExecution> jobs = new LinkedHashMap<>();
    final Map<BlockPos, DollDeployment> dolls = new LinkedHashMap<>();
    private final Map<UUID, Receipt> receipts = new LinkedHashMap<>();
    private final Runnable dirty;
    private long balance, credit, queueSequence;
    long revision;
    boolean retired, frozen;
    private boolean reconcileHome;
    UUID migration;

    record Receipt(String code, UUID execution, long revision) { }

    interface Environment {
        boolean checkout(DollDeployment doll);
        void checkin(DollDeployment doll);
        boolean ready(long chunk);
        /** Zero while queued, otherwise the number of server ticks since grant or last visit. */
        int request(DollExecution job);
        void release(DollExecution job);
        void display(DollDeployment doll, boolean visible);
        default void hover(DollDeployment doll) { display(doll, true); }
        default void validate(DollWorldTarget target, String node) { }
        default ResourceLocation dimension() { throw new IllegalArgumentException("target_dimension"); }
        default DollQueryBudget budget() { throw new IllegalArgumentException("sensor_denied"); }
        default DollChestSearch.Area area(DollExecution job) { throw new IllegalArgumentException("sensor_denied"); }
        default DollValue.Sequence backpack(DollDeployment doll) { throw new IllegalArgumentException("sensor_custody"); }
    }

    DollWorkshop(DollTaskLibrary library, BlockPos anchor, int tier, String layout, long epoch, long balance, Runnable dirty) {
        this.library = library;
        this.id = library.id();
        this.anchor = anchor.immutable();
        this.tier = tier;
        this.layout = layout;
        this.epoch = epoch;
        this.balance = balance;
        this.dirty = dirty;
        library.onChange(dirty);
        if (epoch < 1 || balance < 0 || tier < 3 || tier > 5) throw new IllegalArgumentException("Invalid workshop");
    }

    public boolean active() { return !retired && !frozen; }
    public long balance() { return balance; }
    public long reserved() { return jobs.values().stream().mapToLong(e -> e.reserved).sum(); }
    public long settlement() { return Math.addExact(Math.addExact(balance, credit), reserved()); }
    public long activeCount() { return jobs.values().stream().filter(e -> !e.status.terminal()).count(); }
    boolean hasWork() { return activeCount() > 0 || dolls.values().stream().anyMatch(DollDeployment::locked); }

    void homeAvailable() {
        reconcileHome = dolls.values().stream().anyMatch(d -> d.location == Location.HOME_PENDING);
        if (reconcileHome) dirty.run();
    }

    /** Migration also sees suspended work. Only runnable jobs belong in the dimension tick queue. */
    boolean needsTick() {
        if (frozen) return false;
        if (retired) return !dolls.isEmpty();
        if (reconcileHome) return true;
        boolean available = false;
        for (var d : dolls.values()) {
            if (d.custody == Custody.CHECKOUT || d.custody == Custody.CHECKIN || d.location == Location.RETURNING) return true;
            if (d.assignment == null && (d.custody == Custody.STAND || d.custody == Custody.REMOTE)) available = true;
        }
        for (var job : jobs.values()) {
            if (!job.status.pausable()) continue;
            if (job.status == Status.WAITING_POWER && balance < job.document.price()) continue;
            if (job.status == Status.QUEUED && !available && balance >= job.document.price()) continue;
            return true;
        }
        return false;
    }

    public long receive(long amount) {
        if (!active() || amount <= 0) return 0;
        long added = Math.clamp(DollOrchestrationScaling.capacity(tier) - balance, 0, amount);
        if (added > 0) { balance += added; dirty.run(); }
        return added;
    }

    public long extract(long amount) {
        if (!active() || amount <= 0) return 0;
        long taken = Math.min(amount, balance);
        if (taken > 0) {
            balance -= taken;
            credit -= receive(credit);
            dirty.run();
        }
        return taken;
    }

    private void refund(DollExecution e) {
        int amount = e.reserved;
        e.reserved = 0;
        e.paid = false;
        returnPower(amount);
    }

    void returnPower(int amount) {
        if (amount == 0) return;
        credit += amount;
        credit -= receive(credit);
    }

    String managementBlock(DollTaskLibrary.Definition definition) {
        if (!active()) return "recovery";
        if (definition == null || !definition.workshopId().equals(id)) return "task_missing";
        if (definition.legacy()) return "kind_unavailable";
        var e = jobs.get(definition.id());
        if (e == null) return "";
        if (!e.status.terminal()) return "run." + e.status.name().toLowerCase(Locale.ROOT);
        if (e.doll != null || e.reserved != 0 || e.paid || dolls.values().stream().anyMatch(d -> e.id.equals(d.assignment)))
            return "recovery";
        return "";
    }

    DollTaskLibrary.Result manage(UUID request, String operation, UUID task, int version, long expected,
                                  String data, Predicate<ResourceLocation> dimensions) {
        if (!active()) return new DollTaskLibrary.Result("recovery", library.revision(), null);
        if ((!operation.equals("update") && !operation.equals("delete")) || request.equals(new UUID(0, 0))
                || receipts.containsKey(request) || operation.equals("delete") && !data.isEmpty())
            return new DollTaskLibrary.Result("command_invalid", library.revision(), null);
        var replay = library.replay(request, operation, task);
        if (replay != null) return replay;
        var definition = library.find(task);
        var job = jobs.get(task);
        var reason = managementBlock(definition);
        if (!reason.isEmpty()) return new DollTaskLibrary.Result(reason, library.revision(), null);
        if (version != definition.version() || expected != (job == null ? 0 : job.revision))
            return new DollTaskLibrary.Result("conflict", library.revision(), null);
        return library.replace(request, definition, operation.equals("delete") ? null : Objects.requireNonNull(data),
                dimensions, () -> jobs.remove(task));
    }

    Receipt command(UUID actor, UUID request, String operation, UUID task, int version, long expected,
                    Consumer<DollTaskGraph.Move> validate, Environment world) {
        return command(actor, request, operation, task, version, expected, "", validate, world);
    }

    Receipt command(UUID actor, UUID request, String operation, UUID task, int version, long expected, String inputs,
                    Consumer<DollTaskGraph.Move> validate, Environment world) {
        if (!active()) return new Receipt("recovery", null, revision);
        boolean hasInputs = !inputs.isEmpty();
        if (request.equals(new UUID(0, 0)) || operation.equals("start_inputs") != hasInputs)
            return new Receipt("command_invalid", null, revision);
        var prior = receipts.get(request);
        if (prior != null) return prior;
        Receipt result;
        try {
            result = apply(actor, operation, task, version, expected, inputs, validate, world);
        } catch (IllegalArgumentException rejected) {
            result = new Receipt(rejected.getMessage(), null, revision);
        }
        if (receipts.size() >= MAX_RECEIPTS) receipts.remove(receipts.keySet().iterator().next());
        receipts.put(request, result);
        dirty.run();
        return result;
    }

    private Receipt apply(UUID actor, String op, UUID task, int version, long expected, String inputs,
                          Consumer<DollTaskGraph.Move> validate, Environment world) {
        if (op.equals("pause_all")) {
            if (expected != revision || version != VERSION) throw new IllegalArgumentException("conflict");
            for (var e : jobs.values()) if (e.status.pausable()) pause(e, world);
            return new Receipt("paused", null, revision);
        }
        var definition = library.find(task);
        if (definition == null) throw new IllegalArgumentException("task_missing");
        if (definition.legacy()) throw new IllegalArgumentException("kind_unavailable");
        var e = jobs.get(task);
        if (version != definition.version() || expected != (e == null ? 0 : e.revision)) throw new IllegalArgumentException("conflict");
        if ((op.equals("start") || op.equals("start_inputs")) && (e == null || e.status.terminal())) {
            e = new DollExecution(UUID.randomUUID(), task, actor, version, definition.graph(), inputs, false);
            if (e.total() > DollWorkshopState.budget(tier) || e.document.price() > DollWorkshopState.budget(tier))
                throw new IllegalArgumentException("graph_nodes");
            e.preflight().forEach(validate);
            jobs.put(task, e);
            e.order = ++queueSequence;
        } else if (e == null || e.status.terminal()) throw new IllegalArgumentException("conflict");
        else if (op.equals("pause") && e.status.pausable()) {
            pause(e, world);
            return new Receipt("paused", e.id, e.revision);
        } else if (op.equals("continue") && e.status == Status.PAUSED) {
            e.status = e.doll == null ? Status.QUEUED : Status.RUNNING;
        } else if (op.equals("retry") && (e.status == Status.TIMEOUT || e.status == Status.FAILED)) {
            if (e.locked != null) validate.accept(new DollTaskGraph.Move(e.currentNode(), e.locked));
            if (e.status == Status.FAILED) {
                int price = e.remainingPrice();
                if (balance < price) throw new IllegalArgumentException("run.waiting_power");
                e.reserved = (int) extract(price);
                e.attempt++;
            }
            e.clearWait();
            e.status = Status.RUNNING;
        } else if (op.equals("stop")) {
            world.release(e);
            refund(e);
            if (e.doll != null) {
                var d = assigned(e);
                d.recall();
                world.display(d, true);
                e.doll = null;
            }
            e.clearWait();
            e.status = Status.STOPPED;
        } else throw new IllegalArgumentException("conflict");
        e.revision = ++revision;
        return new Receipt("accepted", e.id, e.revision);
    }

    DollDeployment assigned(DollExecution e) {
        return dolls.values().stream().filter(d -> d.id.equals(e.doll) && e.id.equals(d.assignment)).findFirst().orElseThrow();
    }

    private void pause(DollExecution e, Environment world) {
        world.release(e);
        if (e.doll != null) world.hover(assigned(e));
        e.clearWait();
        e.status = Status.PAUSED;
        e.revision = ++revision;
    }

    /** Allocate before advancing. A completed or zero-distance round always yields until the next tick. */
    void tick(Environment world) {
        if (!active() || !hasWork()) return;
        reconcileHome = false;
        var waiting = jobs.values().stream().filter(e -> e.status == Status.QUEUED || e.status == Status.WAITING_POWER)
                .sorted(Comparator.comparingLong(e -> e.order)).toList();
        if (!waiting.isEmpty()) {
            var available = dolls.values().stream().filter(d -> d.assignment == null &&
                    (d.custody == Custody.STAND || d.custody == Custody.REMOTE))
                    .sorted(Comparator.comparing(d -> d.custody == Custody.STAND)).iterator();
            for (DollExecution e : waiting) {
                int price = e.document.price();
                if (balance < price) { e.status = Status.WAITING_POWER; continue; }
                e.status = Status.QUEUED;
                while (available.hasNext()) {
                    DollDeployment d = available.next();
                    if (d.custody == Custody.STAND && !world.checkout(d)) {
                        if (d.custody == Custody.CHECKOUT) break;
                        continue;
                    }
                    extract(price);
                    e.reserved = price;
                    e.doll = d.id;
                    d.assignment = e.id;
                    e.status = Status.RUNNING;
                    break;
                }
            }
        }
        Map<UUID, DollExecution> byId = new HashMap<>();
        for (var job : jobs.values()) if (job.doll != null) byId.put(job.id, job);
        for (var d : dolls.values()) {
            if (d.custody != Custody.REMOTE) continue;
            if (d.assignment == null) {
                if (d.location == Location.RETURNING) {
                    d.trip = d.trip.advance();
                    if (d.trip.remainingTicks() == 0) d.location = Location.HOME_PENDING;
                }
                if (d.location == Location.HOME_PENDING) { world.hover(d); world.checkin(d); }
                else world.display(d, true);
            } else {
                var e = byId.get(d.assignment);
                if (e.status.pausable()) advance(e, d, world);
            }
        }
        dirty.run();
    }

    private void advance(DollExecution e, DollDeployment d, Environment world) {
        // Pure assignments advance without a ticket; bound how many can share one tick.
        for (int actions = 0; actions < 64; actions++) {
            if (e.status == Status.BACKOFF && --e.delay > 0) return;
            try {
                if (e.status == Status.WAITING_READING) { e.status = Status.RUNNING; e.reason = ""; }
                DollSensors.Resolver resolver = (node, input) -> e.readings.read(e, this, d, world, node, input);
                if (e.boundary()) {
                    int outcome = e.resolveBoundary(resolver);
                    if (outcome == DollExecution.FINISHED) { finishRound(e, d); return; }
                    releaseSurplus(e);
                    world.hover(d);
                    return;
                }
                if (e.call()) {
                    int outcome = e.stepCall(resolver);
                    if (outcome == DollExecution.FINISHED) { finishRound(e, d); return; }
                    releaseSurplus(e);
                    world.hover(d);
                    return;
                }
                if (e.condition()) {
                    if (!e.decide(resolver)) { finishRound(e, d); return; }
                    releaseSurplus(e);
                    world.hover(d);
                    return;
                }
                if (e.phase == DollExecution.IDLE) e.prepare(resolver);
                if (e.assignment() && e.phase == DollExecution.PREPARED) {
                    boolean sampled = !e.activeProgram().queries(e.steps.get(e.step)).isEmpty();
                    if (!e.commitAssignment()) { finishRound(e, d); return; }
                    if (sampled) releaseSurplus(e);
                    if (sampled) { world.hover(d); return; }
                    continue;
                }
                if (e.phase == DollExecution.PREPARED) {
                    world.validate(e.locked, e.currentNode());
                    e.charge();
                    e.markMoving();
                    d.depart(e.locked.feet());
                }
            } catch (DollReadings.Waiting waiting) {
                e.status = Status.WAITING_READING;
                e.reason = "sensor_waiting:" + e.currentNode() + ":" + waiting.node;
                world.hover(d);
                return;
            } catch (IllegalArgumentException rejected) {
                e.reason = rejected.getMessage() == null ? "execution_invalid" : rejected.getMessage();
                fail(e, world);
                return;
            }
            long chunk = e.targetChunk();
            var next = d.trip.advance();
            boolean approach = next.approaching();
            if (approach && !world.ready(chunk)) {
                world.hover(d);
                int elapsed = world.request(e);
                if (elapsed == 0) { e.status = Status.WAITING_QUOTA; return; }
                e.status = Status.LOADING;
                e.loadingTicks += elapsed;
                if (e.loadingTicks >= DollTickets.TIMEOUT_TICKS) {
                    world.release(e);
                    e.loadingTicks = 0;
                    if (++e.retries > DollTickets.MAX_RETRIES) {
                        e.status = Status.TIMEOUT;
                        e.reason = "load_timeout";
                        e.revision = ++revision;
                    } else {
                        e.status = Status.BACKOFF;
                        e.delay = 20 << e.retries;
                    }
                }
                return;
            }
            e.status = Status.RUNNING;
            d.trip = next;
            boolean arrived = next.remainingTicks() == 0;
            d.location = arrived ? Location.HOVERING : next.phase() == DollJourney.Phase.SIMULATED ? Location.SIMULATED : Location.FLYING;
            if (arrived) world.hover(d); else world.display(d, true);
            if (!arrived) return;
            world.release(e);
            e.clearWait();
            // A finished move keeps its last step index until the round settles; the next target is prepared later.
            if (e.advanceStep()) return;
            finishRound(e, d);
            return;
        }
    }

    private void releaseSurplus(DollExecution e) {
        int next = e.remainingPrice();
        if (next > e.reserved) throw new IllegalStateException("Missing reservation");
        returnPower(e.reserved - next);
        e.reserved = next;
    }

    private void finishRound(DollExecution e, DollDeployment d) {
        refund(e);
        e.rounds++;
        e.doll = null;
        d.recall();
        if (e.shift) {
            e.resetRound();
            e.order = ++queueSequence;
            e.status = Status.QUEUED;
        } else {
            e.status = Status.COMPLETED;
            e.revision = ++revision;
        }
    }

    /** Runtime failures keep the round's committed values and return the unused reservation. */
    private void fail(DollExecution e, Environment world) {
        var reason = e.reason;
        world.release(e);
        refund(e);
        e.clearWait();
        e.reason = reason;
        e.status = Status.FAILED;
        e.revision = ++revision;
    }

    /** A transfer contains the definition library separately, and carries no live custody or tickets. */
    CompoundTag history() {
        CompoundTag n = new CompoundTag();
        n.putLong("NextEpoch", epoch + 1);
        n.putLong("Revision", revision + 1);
        ListTag list = new ListTag();
        for (var e : jobs.values()) {
            var entry = e.save();
            if (!e.status.terminal()) {
                entry.putString("Status", Status.INTERRUPTED.name());
                entry.putString("Reason", "migration_interrupted");
                entry.putLong("Revision", revision + 1);
                entry.remove("Doll");
                entry.putInt("Reserved", 0);
                entry.putBoolean("Paid", false);
                if (!e.document.conditional() && !e.document.hasSubroutines()) {
                    entry.remove("RuntimeData");
                    entry.putString("Runtime", e.interruptedRuntime());
                }
                for (String key : List.of("LoadingTicks", "Retries", "Delay")) entry.remove(key);
            }
            list.add(entry);
        }
        n.put("Jobs", list);
        return n;
    }

    void readJobs(CompoundTag n) {
        revision = n.getLong("Revision");
        for (var value : n.getList("Jobs", Tag.TAG_COMPOUND)) {
            var e = DollExecution.load((CompoundTag) value);
            if (e.revision > revision || library.find(e.task) == null || jobs.put(e.task, e) != null)
                throw new IllegalArgumentException("Invalid task identity");
            queueSequence = Math.max(queueSequence, e.order);
        }
    }

    CompoundTag save() {
        var n = new CompoundTag();
        n.putInt("Version", VERSION);
        n.put("Library", library.save());
        n.putLong("Anchor", anchor.asLong());
        n.putInt("Tier", tier);
        n.putString("Layout", layout);
        n.putLong("Epoch", epoch);
        n.putLong("Revision", revision);
        n.putLong("Balance", balance);
        n.putLong("Credit", credit);
        n.putBoolean("Retired", retired);
        n.putBoolean("Frozen", frozen);
        if (migration != null) n.putUUID("Migration", migration);
        ListTag executions = new ListTag(), deployments = new ListTag(), commands = new ListTag();
        jobs.values().forEach(e -> executions.add(e.save()));
        dolls.values().forEach(d -> deployments.add(d.save()));
        receipts.forEach((request, result) -> {
            var tag = new CompoundTag();
            tag.putUUID("Request", request);
            tag.putString("Code", result.code);
            tag.putLong("Revision", result.revision);
            if (result.execution != null) tag.putUUID("Execution", result.execution);
            commands.add(tag);
        });
        n.put("Jobs", executions);
        n.put("Dolls", deployments);
        n.put("Receipts", commands);
        return n;
    }

    static DollWorkshop load(CompoundTag n, Runnable dirty) {
        var library = new DollTaskLibrary();
        var source = n.getCompound("Library");
        if (n.getInt("Version") != VERSION || source.getInt("Version") != 3 || !source.hasUUID("Id")
                || !n.contains("Jobs", Tag.TAG_LIST) || !n.contains("Dolls", Tag.TAG_LIST)
                || !n.contains("Balance", Tag.TAG_LONG)) throw new IllegalArgumentException("Unsupported workshop");
        library.load(source);
        if (!library.save().equals(source)) throw new IllegalArgumentException("Unknown library fields");
        var w = new DollWorkshop(library, BlockPos.of(n.getLong("Anchor")), n.getInt("Tier"), n.getString("Layout"),
                n.getLong("Epoch"), n.getLong("Balance"), dirty);
        w.credit = n.getLong("Credit");
        w.retired = n.getBoolean("Retired");
        w.frozen = n.getBoolean("Frozen");
        if (n.hasUUID("Migration")) w.migration = n.getUUID("Migration");
        w.readJobs(n);
        Set<UUID> ids = new HashSet<>();
        for (var value : n.getList("Dolls", Tag.TAG_COMPOUND)) {
            var d = DollDeployment.load((CompoundTag) value);
            if (!d.workshop.equals(w.id) || d.epoch != w.epoch || !ids.add(d.id) || w.dolls.put(d.stand, d) != null
                    || d.assignment != null && w.jobs.values().stream().noneMatch(e -> e.id.equals(d.assignment) && d.id.equals(e.doll)))
                throw new IllegalArgumentException("Invalid deployment identity");
        }
        for (var job : w.jobs.values()) if (job.doll != null) w.assigned(job);
        for (var value : n.getList("Receipts", Tag.TAG_COMPOUND)) {
            CompoundTag tag = (CompoundTag) value;
            w.receipts.put(tag.getUUID("Request"), new Receipt(tag.getString("Code"),
                    tag.hasUUID("Execution") ? tag.getUUID("Execution") : null, tag.getLong("Revision")));
        }
        if (w.receipts.size() > MAX_RECEIPTS || w.jobs.size() > 64 || w.dolls.size() > 64 || w.credit < 0)
            throw new IllegalArgumentException("Invalid workshop bounds");
        return w;
    }
}
