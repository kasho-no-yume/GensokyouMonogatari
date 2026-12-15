package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static com.bitsson.gensokyou.ritual.doll.DollExecution.Status;
import static com.bitsson.gensokyou.testkit.DollVariableRoute.*;
import static org.junit.jupiter.api.Assertions.*;

class DollRuntimeTest {
    @BeforeAll static void bootstrap() { MinecraftTestBootstrap.ensureStarted(); }
    static final class Site implements DollWorkshop.Environment {
        boolean ready = true, quota = true, home = true, held, hovering;
        Vec3 shown;
        int releases;
        @Override public boolean checkout(DollDeployment d) {
            d.custody = DollDeployment.Custody.REMOTE;
            d.inventory = new CompoundTag();
            d.inventory.putString("component", "unchanged");
            return true;
        }
        @Override public void checkin(DollDeployment d) {
            if (!home) return;
            assertEquals("unchanged", d.inventory.getString("component"));
            d.custody = DollDeployment.Custody.STAND; d.inventory = null; d.location = DollDeployment.Location.SEATED;
        }
        @Override public boolean ready(long chunk) { return ready; }
        @Override public int request(DollExecution job) { held = quota; return held ? 1 : 0; }
        @Override public void release(DollExecution job) { if (held) releases++; held = false; }
        @Override public void display(DollDeployment d, boolean visible) { shown = visible ? d.position() : null; hovering = false; }
        @Override public void hover(DollDeployment d) { shown = d.position(); hovering = true; }
    }
    private final Site world = new Site();
    private final UUID actor = UUID.randomUUID();
    private DollWorkshop w = new DollWorkshop(new DollTaskLibrary(), BlockPos.ZERO, 3, "T3", 3, 0, () -> {});
    private UUID task(boolean shift) {
        return w.library.create(UUID.randomUUID(), w.library.revision(),
                DollTaskLibraryTest.graph().replace("shift", shift ? "shift" : "once"), dim -> true).taskId();
    }
    private DollDeployment deploy(Vec3 home) {
        var d = new DollDeployment(UUID.randomUUID(), w.id, w.epoch, 42, BlockPos.ZERO, home, 17);
        w.dolls.put(d.stand, d); return d;
    }
    private DollWorkshop.Receipt command(String op, UUID id, long revision) {
        return w.command(actor, UUID.randomUUID(), op, id, 1, revision, move -> {}, world);
    }
    private void ticks(int n) { for (int i = 0; i < n; i++) w.tick(world); }
    private void reload() {
        CompoundTag n = w.save(); w = DollWorkshop.load(n, () -> {}); assertEquals(n, w.save());
    }

    private DollTaskLibrary.Result manage(String operation, UUID task, long expected) {
        return w.manage(UUID.randomUUID(), operation, task, 1, expected,
                operation.equals("delete") ? "" : DollTaskLibraryTest.graph(), dim -> true);
    }

    @Test void parameterizedShiftPreservesPaidStepAndActualRouteAcrossRestartAndMigration() {
        var source = graph(3, true).toString(); var data = inputs(position(220, 96, -40));
        var id = w.library.create(UUID.randomUUID(), 0, source, d -> true).taskId();
        var request = UUID.randomUUID();
        var start = w.command(actor, request, "start_inputs", id, 1, 0, data, move -> {}, world);
        assertEquals("accepted", start.code());
        deploy(Vec3.ZERO); w.receive(2); ticks(1);
        assertEquals(Status.WAITING_POWER, w.jobs.get(id).status);
        w.receive(1);
        for (int i = 0; i < 2000 && w.jobs.get(id).spent < 2; i++) ticks(1);
        command("pause", id, w.revision); reload();
        var job = w.jobs.get(id);
        assertEquals(2, job.spent); assertEquals(1, job.reserved); assertTrue(job.paid); assertEquals("m1", job.current().nodeId());
        assertEquals(List.of(220, 0, 220), job.plan.stream().map(m -> m.target().pos().getX()).toList());
        assertEquals(start, w.command(actor, request, "start_inputs", id, 1, 0, data, move -> fail(), world));
        var migrated = new DollWorkshop(w.library, BlockPos.ZERO, 4, "T4", 4, 1, () -> {});
        migrated.readJobs(w.history()); var prior = migrated.jobs.get(id);
        assertEquals(Status.INTERRUPTED, prior.status); assertEquals(job.plan, prior.plan); assertEquals(data, prior.inputs);
        command("continue", id, w.revision); ticks(3000);
        assertEquals(1, job.rounds); assertEquals(3, job.spent); assertEquals(0, w.balance());
        w.receive(3); ticks(1); assertEquals(4, job.spent); assertEquals(220, job.current().target().pos().getX());
        command("stop", id, w.revision);
        assertEquals("accepted", w.command(actor, UUID.randomUUID(), "start_inputs", id, 1, w.revision,
                "{\"inputs\":[]}", move -> {}, world).code());
        assertEquals(120, w.jobs.get(id).current().target().pos().getX());
        assertEquals(source, w.library.find(id).graph());
    }

    @Test void badOverridesAndLateTargetRejectionLeavePreviousJobAndBalanceUntouched() {
        var root = graph(3, false);
        var fields = node(root, "locked", "declare_variable", 0, 0);
        fields.addProperty("name", "locked"); fields.addProperty("type", "number"); fields.addProperty("initial", 0); fields.addProperty("parameter", false);
        var id = w.library.create(UUID.randomUUID(), 0, root.toString(), d -> true).taskId();
        String good = inputs(position(220, 96, -40));
        w.command(actor, UUID.randomUUID(), "start_inputs", id, 1, 0, good, move -> {}, world);
        command("stop", id, w.revision); var old = w.jobs.get(id); w.receive(3);
        for (String bad : List.of("1", "{}", good.replace("east", "unknown"), good.replace("east", "locked"),
                good.replace("220", "220.5"), good.replace("220", "true"), good.replace("]", "," + good.substring(11, good.length() - 2) + "]"))) {
            assertNotEquals("accepted", w.command(actor, UUID.randomUUID(), "start_inputs", id, 1, w.revision, bad, m -> fail(), world).code());
        }
        assertEquals("target_range:m2", w.command(actor, UUID.randomUUID(), "start_inputs", id, 1, w.revision, good,
                m -> { if (m.nodeId().equals("m2")) throw new IllegalArgumentException("target_range:m2"); }, world).code());
        assertSame(old, w.jobs.get(id)); assertEquals(0, w.reserved()); assertEquals(3, w.balance());
    }

    @Test void directManagementChecksSettlementAndBothRevisions() {
        var id = task(false);
        command("start", id, 0);
        var e = w.jobs.get(id);
        for (var status : Status.values()) {
            e.status = status;
            assertEquals(status.terminal(), w.managementBlock(w.library.find(id)).isEmpty());
            if (status.terminal()) continue;
            var before = w.save();
            for (String op : List.of("delete", "update")) assertFalse(manage(op, id, e.revision).success());
            assertEquals(before, w.save());
        }
        e.reserved = 1;
        assertFalse(manage("delete", id, e.revision).success());
        e.reserved = 0;
        e.status = Status.QUEUED;
        command("stop", id, e.revision);
        assertEquals("conflict", manage("update", id, 0).code());
        assertEquals("conflict", manage("delete", id, 0).code());
        w.frozen = true;
        assertEquals("recovery", manage("delete", id, e.revision).code());
        w.frozen = false;
        w.library.importDefinition(9, 1, "", "", "legacy", "", new CompoundTag());
        assertEquals("kind_unavailable", manage("update", w.library.definitions().getLast().id(), 0).code());
    }

    @Test void replaceAtCapacityKeepsPreviousExecutionAndReplaysCommitAcrossReload() {
        var id = task(false);
        var before = w.library.find(id);
        command("start", id, 0); command("stop", id, w.revision);
        var previous = w.jobs.get(id).save();
        var source = DollTaskLibraryTest.graph().replace("120", "1280");
        for (int i = 1; i < 64; i++) task(false);
        reload();
        assertFalse(w.library.save().contains("Commits"));
        assertThrows(IllegalArgumentException.class, () -> w.manage(UUID.randomUUID(), "update", id, 1, w.revision,
                DollTaskGraph.blank(), dim -> true));
        UUID request = UUID.randomUUID();
        var result = w.manage(request, "update", id, 1, w.revision, source, dim -> true);
        assertEquals("updated", result.code());
        reload();
        assertEquals(result, w.manage(request, "update", id, 1, w.revision, source, dim -> fail()));
        assertEquals(65, w.library.revision()); assertEquals(0, w.library.draftRevision());
        assertEquals(previous, w.jobs.get(id).save());
        var after = w.library.definitions().getFirst();
        assertEquals(id, after.id()); assertEquals(2, after.version()); assertEquals(before.requestId(), after.requestId());
        assertEquals("conflict", manage("delete", id, w.revision).code());
        w.command(actor, UUID.randomUUID(), "start", id, 2, w.revision, move -> {}, world);
        assertEquals(source, w.jobs.get(id).graph); assertTrue(w.jobs.get(id).shift);
    }

    @Test void deletingOneOfTwoNamesPreservesIndependentReturnAndSurvivesMigrationAndRollback() {
        var id = task(false); var other = task(false);
        UUID create = w.library.find(id).requestId(), request = UUID.randomUUID();
        deploy(Vec3.ZERO); w.receive(2); command("start", id, 0); ticks(15); command("stop", id, w.revision);
        command("start", other, 0); command("stop", other, w.revision);
        long expected = w.jobs.get(id).revision;
        var doll = w.dolls.get(BlockPos.ZERO).save();
        var result = w.manage(request, "delete", id, 1, expected, "", dim -> fail());
        assertEquals("deleted", result.code());
        reload();
        assertEquals(doll, w.dolls.get(BlockPos.ZERO).save()); assertEquals(1, w.settlement());
        assertEquals(result, w.manage(request, "delete", id, 1, expected, "", dim -> fail()));
        ticks(30);
        assertFalse(w.dolls.get(BlockPos.ZERO).locked());
        var rollback = w.save();
        var copy = new DollTaskLibrary(); copy.load(w.library.save());
        var migrated = new DollWorkshop(copy, BlockPos.ZERO, 4, "T4", 4, 1, () -> {});
        migrated.readJobs(w.history());
        for (var loaded : List.of(migrated, DollWorkshop.load(rollback, () -> {}))) {
            assertEquals(id, loaded.library.create(create, 0, "", dim -> fail()).taskId());
            assertNull(loaded.library.find(id)); assertNull(loaded.jobs.get(id));
            assertEquals(w.jobs.get(other).save(), loaded.jobs.get(other).save());
            assertEquals(1, loaded.library.definitions().size());
        }
    }

    @Test void dormantWorkRetainsMigrationStateAndWakesOnResourcesCommandsAndReformation() {
        var task = task(false);
        command("start", task, 0);
        ticks(1);
        assertTrue(w.hasWork()); assertFalse(w.needsTick());
        w.receive(1); assertFalse(w.needsTick());
        w.receive(1); assertTrue(w.needsTick());
        ticks(1); assertFalse(w.needsTick());
        deploy(Vec3.ZERO); assertTrue(w.needsTick());
        ticks(3);
        command("pause", task, w.revision); reload();
        assertTrue(w.hasWork()); assertFalse(w.needsTick());
        command("continue", task, w.revision); assertTrue(w.needsTick());
        ticks(1);
        command("stop", task, w.revision); assertTrue(w.needsTick());
        world.home = false;
        for (int i = 0; i < 10 && w.needsTick(); i++) ticks(1);
        assertEquals(DollDeployment.Location.HOME_PENDING, w.dolls.get(BlockPos.ZERO).location);
        reload(); assertTrue(w.hasWork()); assertFalse(w.needsTick());
        world.home = true; w.homeAvailable(); assertTrue(w.needsTick());
        ticks(1); assertFalse(w.hasWork()); assertFalse(w.needsTick());
        assertEquals(1, w.balance());
    }

    @Test void receiptSurvivesRestartAndStaleConcurrentStartCannotDoubleReserve() {
        UUID task = task(false), request = UUID.randomUUID();
        var first = w.command(actor, request, "start", task, 1, 0, move -> {}, world);
        w.receive(2); ticks(1);
        assertEquals(Status.QUEUED, w.jobs.get(task).status);
        assertEquals(2, w.balance());
        deploy(Vec3.ZERO); ticks(25); reload();
        assertEquals(first, w.command(actor, request, "start", task, 1, 0, move -> fail(), world));
        assertEquals("conflict", w.command(UUID.randomUUID(), UUID.randomUUID(), "start", task, 1, 0, move -> fail(), world).code());
        assertEquals(1, w.reserved()); assertEquals(1, w.jobs.get(task).spent); assertEquals(0, w.balance());
        var paused = command("pause_all", task, w.revision);
        var position = w.dolls.get(BlockPos.ZERO).position(); reload(); ticks(500);
        assertEquals(position, w.dolls.get(BlockPos.ZERO).position());
        assertTrue(world.hovering); assertEquals(position, world.shown);
        assertEquals(Status.PAUSED, w.jobs.get(task).status);
        command("continue", task, paused.revision()); ticks(1);
        assertNotEquals(position, w.dolls.get(BlockPos.ZERO).position());
        assertFalse(world.hovering); assertEquals(w.dolls.get(BlockPos.ZERO).position(), world.shown);
        var turn = world.shown;
        w.receive(1_000_000); var stopped = command("stop", task, w.revision);
        assertEquals(turn, world.shown); assertEquals(turn, w.dolls.get(BlockPos.ZERO).trip.origin());
        assertFalse(world.hovering);
        assertEquals("conflict", command("stop", task, stopped.revision()).code());
        assertEquals(1_000_001, w.settlement()); reload();
        assertEquals(3, w.extract(3)); assertEquals(999_998, w.balance());
        assertEquals(0, w.reserved()); assertEquals(1, w.jobs.get(task).spent);
        assertNotEquals(first.execution(), command("start", task, w.revision).execution());
    }

    @Test void quotaDoesNotTimeOutAndRetryPreservesAttemptCostAndProgress() {
        var task = task(false); deploy(new Vec3(120.5, 64, -29.5));
        command("start", task, 0); ticks(1); assertEquals(Status.WAITING_POWER, w.jobs.get(task).status);
        w.receive(2); world.ready = world.quota = false; ticks(DollTickets.TIMEOUT_TICKS + 1);
        assertEquals(Status.WAITING_QUOTA, w.jobs.get(task).status); assertEquals(0, w.jobs.get(task).loadingTicks);
        assertTrue(world.hovering); var waitingAt = world.shown;
        world.quota = true; ticks(4); reload(); ticks(DollTickets.TIMEOUT_TICKS - 5);
        var e = w.jobs.get(task);
        assertEquals(Status.LOADING, e.status); assertEquals(0, world.releases);
        assertTrue(world.hovering); assertEquals(waitingAt, world.shown);
        ticks(1); assertEquals(Status.BACKOFF, e.status); assertFalse(world.held);
        ticks(39); assertEquals(Status.BACKOFF, e.status);
        assertTrue(world.hovering); assertEquals(waitingAt, world.shown);
        ticks(DollTickets.TIMEOUT_TICKS); assertEquals(Status.BACKOFF, e.status); assertEquals(2, world.releases);
        ticks(79); assertEquals(Status.BACKOFF, e.status);
        ticks(DollTickets.TIMEOUT_TICKS);
        assertEquals(Status.TIMEOUT, e.status); assertEquals(3, world.releases); assertFalse(world.held);
        assertTrue(world.hovering); assertEquals(waitingAt, world.shown);
        command("retry", task, e.revision); world.ready = true; ticks(1);
        assertEquals(1, e.attempt); assertEquals(1, e.spent); assertEquals(1, e.step);
        world.home = false; ticks(1500);
        assertEquals(Status.COMPLETED, e.status); assertEquals(2, e.spent);
        var d = w.dolls.get(BlockPos.ZERO); assertNull(d.assignment); assertTrue(d.locked());
        assertEquals(DollDeployment.Location.HOME_PENDING, d.location);
        world.home = true; ticks(1); assertFalse(d.locked());
    }

    @Test void shiftYieldsToQueuedTaskAndReusesFlightInPlace() {
        var d = deploy(Vec3.ZERO); var first = task(true); var second = task(false);
        command("start", first, 0); command("start", second, 0); w.receive(4);
        for (int i = 0; i < 1500 && w.jobs.get(first).rounds == 0; i++) ticks(1);
        assertEquals(1, w.jobs.get(first).rounds); assertNull(d.assignment); assertTrue(d.locked());
        Vec3 pos = d.position(); ticks(1);
        assertEquals(w.jobs.get(second).id, d.assignment); assertEquals(pos, d.trip.origin());
        ticks(1400); assertEquals(Status.COMPLETED, w.jobs.get(second).status);
        assertEquals(Status.WAITING_POWER, w.jobs.get(first).status); assertEquals(0, w.settlement());
    }

    @Test void unknownFormatsAndIncompleteCustodyStayVerbatim() {
        CompoundTag future = new CompoundTag(); future.putInt("Version", 82); future.putString("Extra", "keep");
        assertEquals(future, DollJobLedger.load(future, null).save(new CompoundTag(), null));
        CompoundTag raw = new CompoundTag(); raw.putInt("Version", 1);
        var records = new CompoundTag(); records.put(w.id.toString(), future.copy()); raw.put("Workshops", records);
        assertEquals(raw, DollJobLedger.load(raw, null).save(new CompoundTag(), null));
        var d = deploy(Vec3.ZERO); world.checkout(d); d.custody = DollDeployment.Custody.CHECKOUT;
        reload(); var missing = d.save(); missing.remove("Stack");
        assertThrows(IllegalArgumentException.class, () -> DollDeployment.load(missing));
        d.custody = DollDeployment.Custody.CHECKIN;
        assertEquals(d.save(), DollDeployment.load(d.save()).save());
    }

    private static DollTickets.Demand demand(UUID workshop, long chunk) {
        return new DollTickets.Demand(new DollTickets.Owner(null, workshop, 7), chunk, UUID.randomUUID());
    }

    @Test void ticketBudgetAlternatesWorkshopsAndCountsTimeFromGrant() {
        var budget = new DollTickets.Budget();
        var a = UUID.randomUUID(); var b = UUID.randomUUID();
        var a1 = demand(a, 1); var a2 = demand(a, 2); var a3 = demand(a, 3);
        var b1 = demand(b, 4); var b2 = demand(b, 5);
        for (var d : List.of(a1, a2, a3, b1, b2)) assertEquals(0, budget.request(d));
        assertEquals(List.of(a1), budget.allocate(t -> false));
        assertEquals(0, budget.request(a2));
        assertEquals(List.of(b1), budget.allocate(t -> false));
        assertEquals(List.of(a2), budget.allocate(t -> false));
        assertEquals(List.of(b2), budget.allocate(t -> false));
        assertEquals(List.of(a3), budget.allocate(t -> false));
        assertEquals(5, budget.request(a1)); // The dimension scheduler skipped four visits.
        assertEquals(1, budget.request(a3)); // Four ticks in the queue did not count.
        assertTrue(budget.allocate(t -> false).isEmpty());
        assertEquals(1, budget.request(a1));
    }

    @Test void fullBudgetStillSharesTicketsAndReleasesOnlyTheLastEpochAndOwner() {
        var budget = new DollTickets.Budget();
        var a = UUID.randomUUID();
        var first = demand(a, 0);
        for (int i = 0; i < DollTickets.MAX_HELD; i++) {
            var d = i == 0 ? first : demand(a, i);
            budget.request(d);
            assertEquals(List.of(d), budget.allocate(t -> false));
        }
        var blocked = demand(a, 100);
        var newEpoch = new DollTickets.Demand(new DollTickets.Owner(null, a, 8), 0, UUID.randomUUID());
        var other = demand(UUID.randomUUID(), 0);
        var canceled = demand(UUID.randomUUID(), 101);
        var ready = demand(UUID.randomUUID(), 102);
        for (var d : List.of(blocked, newEpoch, other, canceled, ready)) budget.request(d);
        assertFalse(budget.release(canceled));
        assertEquals(List.of(other), budget.allocate(t -> t.chunk() == 102));
        assertEquals(1, budget.request(newEpoch));
        assertFalse(budget.release(first));
        assertTrue(budget.release(newEpoch));
        assertTrue(budget.allocate(t -> false).isEmpty());
        assertTrue(budget.release(other));
        assertEquals(List.of(blocked), budget.allocate(t -> false));
        assertTrue(budget.release(blocked));
        assertTrue(budget.allocate(t -> false).isEmpty());
    }
}
