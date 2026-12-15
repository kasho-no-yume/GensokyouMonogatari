package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import com.bitsson.gensokyou.testkit.DollOperationRoute;
import com.bitsson.gensokyou.testkit.DollVariableRoute;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.bitsson.gensokyou.ritual.doll.DollExecution.Status;
import static org.junit.jupiter.api.Assertions.*;

class DollOperationsRuntimeTest {
    @BeforeAll static void bootstrap() { MinecraftTestBootstrap.ensureStarted(); }

    static final class Site implements DollWorkshop.Environment {
        boolean ready = true, home = true, held, hovering;
        int releases;
        @Override public boolean checkout(DollDeployment d) {
            d.custody = DollDeployment.Custody.REMOTE;
            d.inventory = new CompoundTag();
            return true;
        }
        @Override public void checkin(DollDeployment d) {
            if (!home) return;
            d.custody = DollDeployment.Custody.STAND; d.inventory = null; d.location = DollDeployment.Location.SEATED;
        }
        @Override public boolean ready(long chunk) { return ready; }
        @Override public int request(DollExecution job) { held = true; return 1; }
        @Override public void release(DollExecution job) { if (held) releases++; held = false; }
        @Override public void display(DollDeployment d, boolean visible) { hovering = false; }
        @Override public void hover(DollDeployment d) { hovering = true; }
    }

    private final Site world = new Site();
    private final UUID actor = UUID.randomUUID();
    private DollWorkshop w = new DollWorkshop(new DollTaskLibrary(), BlockPos.ZERO, 3, "T3", 3, 0, () -> {});

    private DollDeployment deploy(Vec3 home) {
        var d = new DollDeployment(UUID.randomUUID(), w.id, w.epoch, 42, BlockPos.ZERO, home, 17);
        w.dolls.put(d.stand, d); return d;
    }
    private void ticks(int n) { for (int i = 0; i < n; i++) w.tick(world); }
    private void reload() {
        CompoundTag n = w.save(); w = DollWorkshop.load(n, () -> {}); assertEquals(n, w.save());
    }
    private DollWorkshop.Receipt start(UUID id, String inputs) {
        return w.command(actor, UUID.randomUUID(), "start_inputs", id, 1, 0,
                inputs.isEmpty() ? "{\"inputs\":[]}" : inputs, move -> {}, world);
    }
    private void command(String operation, UUID id) {
        var code = w.command(actor, UUID.randomUUID(), operation, id, 1, w.revision, move -> {}, world).code();
        assertTrue(code.equals("accepted") || code.equals("paused"), code);
    }
    private static String shift(String source) { return source.replace("\"mode\":\"once\"", "\"mode\":\"shift\""); }

    @Test void shiftResetsTheRoundTableFromTheLaunchSnapshot() {
        var id = w.library.create(UUID.randomUUID(), w.library.revision(), shift(DollOperationRoute.cruiseSource(80)), d -> true).taskId();
        deploy(Vec3.ZERO); w.receive(10);
        assertEquals("accepted", start(id, DollOperationRoute.inputs(90)).code());
        var job = w.jobs.get(id);
        assertEquals(3, job.steps.size());
        boolean first106 = false, second106 = false;
        for (int i = 0; i < 4000 && job.rounds < 2; i++) {
            ticks(1);
            if (job.locked != null && job.step == 2) {
                if (job.rounds == 0) first106 |= job.locked.pos().getY() == 106;
                if (job.rounds == 1) second106 |= job.locked.pos().getY() == 106;
            }
        }
        assertTrue(first106, "round 1 wrote 106 before the second move");
        assertTrue(second106, "round 2 returned to 90 and wrote 106 again");
        assertEquals(2, job.rounds);
        assertEquals(Status.QUEUED, job.status);
        assertEquals(0, job.step);
        assertEquals(DollValue.number("90"), job.vars.get("height"));
        assertEquals(6, job.spent);
        assertEquals(DollValue.number("80"), job.document.initial(java.util.Map.of()).get("height"));
    }

    @Test void pauseResumeBeforeAndAfterTheAssignmentCommit() {
        var id = w.library.create(UUID.randomUUID(), w.library.revision(), DollOperationRoute.cruiseSource(80), d -> true).taskId();
        deploy(Vec3.ZERO); w.receive(3);
        assertEquals("accepted", start(id, "").code());
        var job = w.jobs.get(id);
        for (int i = 0; i < 2000 && job.step == 0; i++) ticks(1);
        assertEquals(1, job.step);
        assertTrue(job.assignment());
        assertEquals(1, job.spent); assertEquals(2, job.reserved); assertFalse(job.paid);
        assertFalse(world.held);
        command("pause", id);
        reload();
        var paused = w.jobs.get(id);
        assertEquals(Status.PAUSED, paused.status);
        assertEquals(DollValue.number("80"), paused.vars.get("height"));
        assertEquals(2, paused.reserved); assertEquals(1, paused.spent);
        assertNull(paused.locked);
        command("continue", id);
        ticks(1);
        var resumed = w.jobs.get(id);
        assertEquals(2, resumed.step);
        assertEquals(DollValue.number("96"), resumed.vars.get("height"));
        assertEquals(3, resumed.spent); assertEquals(0, resumed.reserved);
        assertTrue(resumed.paid);
        assertNotNull(resumed.locked);
        assertEquals(96, resumed.locked.pos().getY());
        assertEquals(1, resumed.observations.size());
        assertEquals(80, ((DollValue.Numeric) resumed.observations.getFirst().before()).number().intValue());
        assertEquals(96, ((DollValue.Numeric) resumed.observations.getFirst().after()).number().intValue());
        reload();
        var reloaded = w.jobs.get(id);
        assertEquals(DollValue.number("96"), reloaded.vars.get("height"));
        assertEquals(2, reloaded.step);
        assertEquals(96, reloaded.locked.pos().getY());
        assertEquals(1, reloaded.observations.size());
        for (int i = 0; i < 2000 && reloaded.status != Status.COMPLETED; i++) ticks(1);
        assertEquals(Status.COMPLETED, reloaded.status);
        assertEquals(3, reloaded.spent);
        assertEquals(1, reloaded.rounds);
    }

    @Test void stopAtAssignmentRefundsAndMigrationReopensFromTheLaunchSnapshot() {
        var id = w.library.create(UUID.randomUUID(), w.library.revision(), shift(DollOperationRoute.cruiseSource(80)), d -> true).taskId();
        deploy(Vec3.ZERO); w.receive(2);
        assertEquals("accepted", start(id, DollOperationRoute.inputs(90)).code());
        var job = w.jobs.get(id);
        ticks(1);
        assertEquals(Status.WAITING_POWER, job.status);
        assertEquals(0, job.reserved); assertEquals(0, job.spent);
        assertFalse(world.held);
        w.receive(1);
        for (int i = 0; i < 2000 && job.step == 0; i++) ticks(1);
        assertEquals(1, job.step);
        assertTrue(job.assignment());
        assertEquals(0, w.balance()); assertEquals(2, job.reserved); assertEquals(1, job.spent);
        var migrated = new DollWorkshop(w.library, BlockPos.ZERO, 4, "T4", 4, 1, () -> {});
        migrated.readJobs(w.history());
        var prior = migrated.jobs.get(id);
        assertEquals(Status.INTERRUPTED, prior.status);
        assertEquals(1, prior.step); assertEquals(0, prior.phase); assertFalse(prior.paid);
        assertEquals(DollValue.number("90"), prior.vars.get("height"));
        assertNull(prior.locked);
        command("stop", id);
        assertEquals(Status.STOPPED, job.status);
        assertEquals(0, job.reserved); assertEquals(1, job.spent); assertEquals(2, w.balance());
        assertNull(job.doll);
        assertFalse(world.held);
    }

    @Test void divideByZeroIsLocatedAtTheConsumingStepAndKeepsTheRoundTable() {
        var source = DollOperationRoute.cruiseSource(80)
                .replace("\"op\":\"add\"", "\"op\":\"div\"")
                .replace("\"b\":16", "\"b\":0");
        var id = w.library.create(UUID.randomUUID(), w.library.revision(), source, d -> true).taskId();
        deploy(Vec3.ZERO); w.receive(3);
        var rejected = start(id, "");
        assertTrue(rejected.code().startsWith("expr_divide_by_zero:set"), rejected.code());
        assertNull(w.jobs.get(id));
        assertEquals(3, w.balance());
        assertEquals(0, w.reserved());
    }

    @Test void runtimeFailureFailsTheJobOnceAndRefundsTheUnusedReservation() {
        var source = divideGraph();
        var id = w.library.create(UUID.randomUUID(), w.library.revision(), source, d -> true).taskId();
        deploy(Vec3.ZERO); w.receive(3);
        assertEquals("accepted", start(id, "").code());
        var job = w.jobs.get(id);
        for (int i = 0; i < 2000 && job.step == 0; i++) ticks(1);
        assertEquals(1, job.step);
        job.vars.put("d", DollValue.number("0"));
        ticks(1);
        assertEquals(Status.FAILED, job.status);
        assertEquals("expr_divide_by_zero:set:div", job.reason);
        assertEquals(1, job.spent);
        assertEquals(0, job.reserved);
        assertEquals(2, w.balance());
        assertEquals(0, w.reserved());
        assertFalse(world.held);
        assertEquals(DollValue.number("0"), job.vars.get("result"));
        assertTrue(job.observations.isEmpty());
        command("retry", id);
        ticks(1);
        assertEquals(Status.FAILED, job.status);
        assertEquals(1, job.spent);
    }

    private static String divideGraph() {
        var root = DollSource.parse(DollTaskGraph.blank());
        root.addProperty("version", DollTaskGraph.OPERATIONS_VERSION);
        root.addProperty("name", "除法测试");
        root.addProperty("serial", 60);
        var declaration = DollVariableRoute.node(root, "d", "declare_variable", 0, 0);
        declaration.addProperty("name", "除数"); declaration.addProperty("type", "number");
        declaration.addProperty("parameter", true); declaration.add("initial", new JsonPrimitive(2));
        var result = DollVariableRoute.node(root, "result", "declare_variable", 0, 400);
        result.addProperty("name", "结果"); result.addProperty("type", "number"); result.addProperty("parameter", false);
        result.add("initial", new JsonPrimitive(0));
        DollVariableRoute.node(root, "read", "read_variable", 0, 100).addProperty("ref", "d");
        var division = DollVariableRoute.node(root, "div", DollOperations.ARITHMETIC, 0, 200);
        division.addProperty("op", "div"); division.add("a", new JsonPrimitive(100));
        DollVariableRoute.node(root, "set", DollOperations.SET, 0, 300).addProperty("ref", "result");
        var first = DollVariableRoute.node(root, "m0", "move", 200, 100);
        first.add("target", DollVariableRoute.position(10, 64, 10));
        var second = DollVariableRoute.node(root, "m1", "move", 200, 300);
        second.add("target", DollVariableRoute.position(20, 64, 10));
        flow(root, "start", "m0"); flow(root, "m0", "set"); flow(root, "set", "m1"); flow(root, "m1", "end");
        edge(root, "read", "value", "div", "b", "number", "ddivb");
        edge(root, "div", "value", "set", "value", "number", "dsetvalue");
        return root.toString();
    }

    private static void flow(JsonObject root, String from, String to) {
        var edge = new JsonObject(); edge.addProperty("id", "f" + to);
        var a = new JsonArray(); a.add(from); a.add("next");
        var b = new JsonArray(); b.add(to); b.add("in");
        edge.add("from", a); edge.add("to", b); edge.addProperty("type", "flow");
        root.getAsJsonArray("edges").add(edge);
    }

    private static void edge(JsonObject root, String from, String output, String to, String input, String type, String id) {
        var edge = new JsonObject(); edge.addProperty("id", id);
        var a = new JsonArray(); a.add(from); a.add(output);
        var b = new JsonArray(); b.add(to); b.add(input);
        edge.add("from", a); edge.add("to", b); edge.addProperty("type", type);
        root.getAsJsonArray("edges").add(edge);
    }
}
