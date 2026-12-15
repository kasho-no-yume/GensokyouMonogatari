package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import com.bitsson.gensokyou.testkit.DollSubroutineRoute;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DollFinalPatrolTest {
    @BeforeAll static void bootstrap() { MinecraftTestBootstrap.ensureStarted(); }
    private static final BlockPos CENTER = new BlockPos(8, 70, 8);
    private static final ResourceLocation DIM = ResourceLocation.withDefaultNamespace("overworld");

    static final class Site implements DollWorkshop.Environment, DollChestSearch.Area {
        final DollQueryBudget budget = new DollQueryBudget();
        final Set<BlockPos> chests = new HashSet<>();
        int scans, bags, tickets;
        @Override public boolean checkout(DollDeployment d) {
            d.custody = DollDeployment.Custody.REMOTE; d.inventory = new CompoundTag(); return true;
        }
        @Override public void checkin(DollDeployment d) {
            d.custody = DollDeployment.Custody.STAND; d.inventory = null; d.location = DollDeployment.Location.SEATED;
        }
        @Override public boolean ready(long chunk) { return true; }
        @Override public int request(DollExecution job) { tickets++; return 0; }
        @Override public void release(DollExecution job) { budget.release(job.id); }
        @Override public void display(DollDeployment d, boolean visible) { }
        @Override public void hover(DollDeployment d) { }
        @Override public ResourceLocation dimension() { return DIM; }
        @Override public DollQueryBudget budget() { return budget; }
        @Override public DollChestSearch.Area area(DollExecution job) { scans++; return this; }
        @Override public boolean inside(BlockPos p) { return Math.abs(p.getX()) < 3_000_000 && Math.abs(p.getZ()) < 3_000_000; }
        @Override public boolean readable(BlockPos p) { return true; }
        @Override public DollChestSearch.Chunk loaded(int x, int z) { return p -> chests.contains(p); }
        @Override public DollValue.Sequence backpack(DollDeployment d) {
            bags++;
            return new DollValue.Sequence("item", List.of());
        }
    }

    static final class Run {
        final Site world = new Site();
        final UUID actor = UUID.randomUUID();
        DollWorkshop workshop = new DollWorkshop(new DollTaskLibrary(), CENTER, 5, "T5", 1, 0, () -> {});
        UUID task;
        void start(boolean shift, int power) {
            var graph = DollSubroutineRoute.finalPatrol();
            if (shift) graph.addProperty("mode", "shift");
            var created = workshop.library.create(UUID.randomUUID(), workshop.library.revision(), graph.toString(), d -> true);
            assertTrue(created.success(), created.code());
            task = created.taskId();
            var stand = CENTER.east(workshop.dolls.size());
            var doll = new DollDeployment(UUID.randomUUID(), workshop.id, workshop.epoch, 1, stand,
                    Vec3.atCenterOf(CENTER), 1);
            workshop.dolls.put(stand, doll); workshop.receive(power);
            var result = workshop.command(actor, UUID.randomUUID(), "start", task, 1, 0, m -> {}, world);
            assertEquals("accepted", result.code(), result.code());
        }
        void tick() { world.budget.beginTick(); workshop.tick(world); }
        void ticks(int n) { for (int i = 0; i < n; i++) tick(); }
        DollExecution job() { return workshop.jobs.get(task); }
        void reload() {
            var saved = workshop.save();
            workshop = DollWorkshop.load(saved, () -> {});
            assertEquals(saved, workshop.save());
        }
        DollDeployment doll() { return workshop.dolls.values().iterator().next(); }
    }

    @Test void twoBoxesPatrolsInOrderReloadsAtSecondAndReturnsHomeOnce() {
        var run = new Run();
        run.world.chests.addAll(List.of(CENTER.east(2), CENTER.west(2)));
        run.start(false, 100);
        int guard = 0;
        while (guard++ < 3000 && !(run.job().callIteration() == 2 && run.job().locked != null)) { if (run.job().status.terminal()) break; run.tick(); }
        assertEquals(2, run.job().callIteration(), run.job().reason + " step=" + run.job().step);
        assertNotNull(run.job().locked);
        var secondTarget = run.job().locked;
        var frames = run.job().framesJson();
        assertEquals(2, frames.size());
        assertEquals("patrol", frames.get(1).getAsJsonObject().get("def").getAsString());
        assertEquals(2, frames.get(1).getAsJsonObject().get("iteration").getAsInt());
        assertEquals(2, frames.get(1).getAsJsonObject().get("total").getAsInt());
        assertTrue(frames.get(1).getAsJsonObject().has("element"));
        var pause = run.workshop.command(run.actor, UUID.randomUUID(), "pause", run.task, 1, run.job().revision, m -> {}, run.world);
        assertEquals("paused", pause.code(), pause.code());
        run.reload();
        assertEquals(secondTarget, run.job().locked);
        var cont = run.workshop.command(run.actor, UUID.randomUUID(), "continue", run.task, 1, run.job().revision, m -> {}, run.world);
        assertEquals("accepted", cont.code(), cont.code());
        run.ticks(4000);
        assertEquals(DollExecution.Status.COMPLETED, run.job().status, run.job().reason);
        // self1+set1, bag1+set1, search3+set1, decision1, call entry1 + 2*(advance1+move1), move home1 = 15
        assertEquals(15, run.job().spent, "spent=" + run.job().spent + " scans=" + run.world.scans);
        assertEquals(1, run.world.scans);
        assertEquals(3, run.job().readings.size());
        var log = run.job().callLogJson();
        assertEquals(1, log.size());
        assertEquals(2, log.get(0).getAsJsonObject().get("iterations").getAsInt());
        assertEquals("completed", log.get(0).getAsJsonObject().get("reason").getAsString());
        var home = Vec3.atCenterOf(CENTER);
        assertEquals(home.x, run.doll().position().x, 0.01);
        assertEquals(home.z, run.doll().position().z, 0.01);
    }

    @Test void noBoxesTakesEmptyBranchAndReturnsHome() {
        var run = new Run();
        run.start(false, 100);
        run.ticks(2000);
        assertEquals(DollExecution.Status.COMPLETED, run.job().status, run.job().reason);
        // self1+set1, bag1+set1, search3+set1, decision1, empty branch setStatus1, move home1 = 11
        assertEquals(11, run.job().spent, "spent=" + run.job().spent);
        assertEquals(1, run.world.scans);
        assertEquals(new DollValue.Text("暂未发现"), run.job().vars.get("status"));
        assertEquals(0, run.job().callLogJson().size(), "empty branch skips the traversal call");
        var home = Vec3.atCenterOf(CENTER);
        assertEquals(home.x, run.doll().position().x, 0.01);
    }

    @Test void nextShiftRoundResamplesChestsAndLeavesResultsIndependent() {
        var run = new Run();
        run.world.chests.addAll(List.of(CENTER.east(2), CENTER.west(2)));
        run.start(true, 1000);
        int guard = 0;
        while (guard++ < 4000 && run.job().rounds < 1) run.tick();
        assertEquals(1, run.job().rounds);
        assertEquals(1, run.world.scans);
        int firstRoundSpent = (int) run.job().spent;
        assertEquals(15, firstRoundSpent);
        run.world.chests.clear();
        int guard2 = 0;
        while (guard2++ < 4000 && run.job().rounds < 2) run.tick();
        assertTrue(run.job().rounds >= 2, "rounds=" + run.job().rounds);
        assertEquals(2, run.world.scans);
        run.workshop.command(run.actor, UUID.randomUUID(), "stop", run.task, 1, run.job().revision, m -> {}, run.world);
        assertEquals(0, run.workshop.reserved());
        assertTrue(run.job().spent >= firstRoundSpent + 11);
    }
}
