package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import com.bitsson.gensokyou.testkit.DollSensorRoute;
import com.bitsson.gensokyou.testkit.DollVariableRoute;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.bitsson.gensokyou.ritual.doll.DollExecution.Status;
import static com.bitsson.gensokyou.testkit.DollOperationRoute.*;
import static com.bitsson.gensokyou.testkit.DollVariableRoute.node;
import static org.junit.jupiter.api.Assertions.*;

class DollSensorsTest {
    @BeforeAll static void bootstrap() { MinecraftTestBootstrap.ensureStarted(); }
    private static final BlockPos CENTER = new BlockPos(8, 70, 8);
    private static final ResourceLocation DIM = ResourceLocation.withDefaultNamespace("overworld");

    private static final class Site implements DollWorkshop.Environment, DollChestSearch.Area {
        final DollQueryBudget budget = new DollQueryBudget();
        final Set<BlockPos> chests = new HashSet<>();
        int cells, chunks, scans, bags, tickets;
        boolean loaded = true, allowed = true, custody = true, empty;
        int ceiling = 320, edge = 30000000;
        public boolean checkout(DollDeployment d) {
            d.custody = DollDeployment.Custody.REMOTE; d.inventory = new CompoundTag(); return true;
        }
        public void checkin(DollDeployment d) { }
        public boolean ready(long chunk) { return true; }
        public int request(DollExecution job) { tickets++; return 0; }
        public void release(DollExecution job) { budget.release(job.id); }
        public void display(DollDeployment d, boolean visible) { }
        public ResourceLocation dimension() { return DIM; }
        public DollQueryBudget budget() { return budget; }
        public DollChestSearch.Area area(DollExecution job) { scans++; return this; }
        public boolean inside(BlockPos p) { return p.getY() < ceiling && p.getX() <= edge; }
        public boolean readable(BlockPos p) { return allowed; }
        public DollChestSearch.Chunk loaded(int x, int z) {
            chunks++;
            return !loaded ? null : p -> { cells++; return chests.contains(p); };
        }
        public DollValue.Sequence backpack(DollDeployment d) {
            bags++;
            if (!custody) throw new IllegalArgumentException("sensor_custody");
            if (empty) return new DollValue.Sequence("item", List.of());
            var sand = new DollValue.ItemType(ResourceLocation.withDefaultNamespace("sand"));
            return new DollValue.Sequence("item", List.of(new DollValue.Demand(sand, 2), new DollValue.Demand(sand, 5)));
        }
    }

    private final Site world = new Site();
    private DollWorkshop workshop = new DollWorkshop(new DollTaskLibrary(), CENTER, 5, "T5", 1, 0, () -> {});
    private final UUID actor = UUID.randomUUID();
    private UUID task;
    private DollExecution job() { return workshop.jobs.get(task); }
    private void tick() { world.budget.beginTick(); workshop.tick(world); }
    private void reload() {
        var stored = workshop.save();
        workshop = DollWorkshop.load(stored, () -> {});
        assertEquals(stored, workshop.save());
    }
    private void command(String op) {
        var r = workshop.command(actor, UUID.randomUUID(), op, task, 1, job() == null ? 0 : job().revision, move -> {}, world);
        assertTrue(Set.of("accepted", "paused").contains(r.code()), r.code());
    }
    private void start(JsonObject source, Vec3 pos, int power) {
        var created = workshop.library.create(UUID.randomUUID(), workshop.library.revision(), source.toString(), d -> true);
        task = created.taskId(); assertNotNull(task, created.code());
        var stand = CENTER.east(workshop.dolls.size());
        var doll = new DollDeployment(UUID.randomUUID(), workshop.id, 1, 1, stand, pos, 1);
        workshop.dolls.put(stand, doll); workshop.receive(power); command("start");
    }
    private static JsonObject values(JsonObject root, String id) {
        return root.getAsJsonArray("nodes").asList().stream().map(v -> v.getAsJsonObject())
                .filter(v -> v.get("id").getAsString().equals(id)).findFirst().orElseThrow().getAsJsonObject("values");
    }
    private static JsonObject visit() {
        var root = DollSource.parse(DollTaskGraph.blank());
        root.addProperty("name", "site"); root.addProperty("version", 6);
        var search = node(root, "search", DollSensors.CHESTS, 0, 0);
        search.addProperty("radius", 4); search.addProperty("limit", 8);
        var nearest = node(root, "nearest", DollOperations.GET, 0, 0);
        nearest.addProperty("element", "position"); nearest.addProperty("index", 1);
        node(root, "visit", "move", 0, 0);
        data(root, "search", "value", "nearest", "list", "list<position>");
        data(root, "nearest", "value", "visit", "target", "position");
        flow(root, "start", "visit"); flow(root, "visit", "end");
        return root;
    }

    @Test void conditionPersistsAcrossChangesAndNewRoundCanChooseEmpty() {
        var root = com.bitsson.gensokyou.testkit.DollConditionalRoute.choose(CENTER);
        root.addProperty("mode", "shift");
        world.chests.addAll(List.of(CENTER.east(2), CENTER.west(2)));
        start(root, Vec3.atCenterOf(CENTER), 18);
        tick(); tick(); reload(); assertEquals("choice", job().currentNode());
        tick(); command("pause"); world.chests.clear(); reload();
        assertEquals("found", job().currentNode()); assertEquals(7, job().spent); assertEquals(2, job().reserved);
        assertEquals("2 > 0", job().decisions.getFirst().comparison());
        var stored = job().save(); stored.putString("Runtime", stored.getString("Runtime").replace("\"yes\"", "\"no\""));
        assertThrows(IllegalArgumentException.class, () -> DollExecution.load(stored));
        command("continue"); tick(); reload();
        assertEquals(CENTER.west(2), job().locked.pos()); assertEquals(1, world.scans);
        for (int i = 0; i < 60 && job().rounds == 0; i++) tick();
        assertEquals(1, job().rounds); assertTrue(job().decisions.isEmpty());
        tick(); tick(); tick(); reload(); assertEquals("empty", job().currentNode());
        assertEquals("0 > 0", job().decisions.getFirst().comparison());
        for (int i = 0; i < 60 && job().rounds == 1; i++) tick();
        assertEquals(2, job().rounds); assertEquals(2, world.scans); assertEquals(18, job().spent);
    }

    @Test void shortCircuitRefundsQueryAndUnchosenMovesOnce() {
        var root = DollConditionalTest.fork(false);
        node(root, "left", "move", 0, 0).add("target", DollVariableRoute.position(9, 70, 8));
        data(root, "if", "yes", "merge", "yes", "flow"); data(root, "if", "no", "left", "in", "flow");
        data(root, "left", "next", "merge", "no", "flow");
        var search = node(root, "search", "sensor_chests", 0, 0);
        search.addProperty("radius", 4); search.addProperty("limit", 8);
        var cmp = node(root, "cmp", "op_compare", 0, 0);
        cmp.addProperty("type", "list<position>"); cmp.addProperty("op", "eq"); cmp.add("b", new com.google.gson.JsonArray());
        node(root, "guard", "op_or", 0, 0).addProperty("a", true);
        data(root, "search", "value", "cmp", "a", "list<position>");
        data(root, "cmp", "value", "guard", "b", "boolean"); data(root, "guard", "value", "if", "test", "boolean");
        world.loaded = false;
        start(root, Vec3.atCenterOf(CENTER), 6); tick(); reload();
        assertEquals(6, job().document.price()); assertEquals(1, job().spent); assertEquals(1, job().reserved);
        assertEquals(4, workshop.balance()); assertEquals(0, world.scans); assertEquals(0, job().readings.size());
        assertEquals(List.of("guard"), job().decisions.getFirst().shortCircuits());
        command("stop"); reload(); assertEquals(5, workshop.balance());
        values(root, "guard").addProperty("a", false);
        start(root, Vec3.atCenterOf(CENTER), 6); tick(); reload();
        assertEquals("sensor_unloaded:if:search", job().reason); assertTrue(job().decisions.isEmpty());
        world.loaded = true; command("retry"); tick(); reload();
        assertEquals(4, job().spent); assertEquals(1, job().decisions.size()); assertEquals(1, job().readings.size());
    }

    @Test void nestedDecisionAndOneSidedWriteAreVisibleAfterBothMerges() {
        var root = DollConditionalTest.fork(true);
        var d = node(root, "dest", "declare_variable", 0, 0);
        d.addProperty("name", "destination"); d.addProperty("type", "position"); d.addProperty("parameter", false);
        d.add("initial", DollVariableRoute.position(10, 70, 8));
        var inner = node(root, "inner", "condition", 0, 0); inner.addProperty("pair", "join"); inner.addProperty("test", false);
        node(root, "join", "merge", 0, 0).addProperty("pair", "inner");
        var set = node(root, "set", "set_variable", 0, 0); set.addProperty("ref", "dest");
        set.add("value", DollVariableRoute.position(6, 70, 8));
        node(root, "read", "read_variable", 0, 0).addProperty("ref", "dest");
        data(root, "read", "value", "home", "target", "position");
        data(root, "if", "yes", "inner", "in", "flow"); data(root, "if", "no", "merge", "no", "flow");
        data(root, "inner", "yes", "join", "yes", "flow"); data(root, "inner", "no", "set", "in", "flow");
        data(root, "set", "next", "join", "no", "flow"); data(root, "join", "next", "merge", "yes", "flow");
        start(root, Vec3.atCenterOf(CENTER), 4); tick(); tick(); reload(); tick();
        assertEquals(CENTER.west(2), job().locked.pos()); assertEquals(2, job().decisions.size());
        command("stop"); values(root, "if").addProperty("test", false);
        start(root, Vec3.atCenterOf(CENTER), 4); tick(); reload(); tick();
        assertEquals(CENTER.east(2), job().locked.pos()); assertEquals(1, job().decisions.size());
        assertEquals(2, job().spent); assertTrue(job().observations.isEmpty());
    }

    @Test void partialConditionSamplesSurviveFailureAndSuccessfulRetry() {
        var root = DollConditionalTest.fork(true);
        data(root, "if", "yes", "merge", "yes", "flow"); data(root, "if", "no", "merge", "no", "flow");
        node(root, "self", "sensor_self", 0, 0);
        var search = node(root, "search", "sensor_chests", 0, 0); search.addProperty("radius", 4); search.addProperty("limit", 1);
        data(root, "self", "value", "search", "center", "position");
        var cmp = node(root, "cmp", "op_compare", 0, 0);
        cmp.addProperty("type", "list<position>"); cmp.addProperty("op", "eq"); cmp.add("b", new com.google.gson.JsonArray());
        data(root, "search", "value", "cmp", "a", "list<position>"); data(root, "cmp", "value", "if", "test", "boolean");
        world.loaded = false;
        start(root, Vec3.atCenterOf(CENTER), 6); tick(); reload();
        assertEquals("sensor_unloaded:if:search", job().reason);
        assertEquals(1, job().spent); assertEquals(5, workshop.balance());
        assertEquals(1, job().readings.size()); assertTrue(job().decisions.isEmpty());
        world.loaded = true; command("retry"); reload(); tick(); reload();
        assertTrue(job().decisions.getFirst().result()); assertEquals(1, job().decisions.size());
        assertEquals(2, job().readings.size()); assertEquals(5, job().spent); assertEquals(1, job().reserved);
    }

    @Test void failedDownstreamStepRetriesWithoutReconsideringTheCondition() {
        var root = DollConditionalTest.fork(true);
        data(root, "if", "yes", "merge", "yes", "flow"); data(root, "if", "no", "merge", "no", "flow");
        var test = node(root, "cmp", "op_compare", 0, 0);
        test.addProperty("type", "position"); test.addProperty("op", "eq"); test.add("b", DollVariableRoute.position(8, 70, 8));
        node(root, "self", "sensor_self", 0, 0);
        data(root, "self", "value", "cmp", "a", "position"); data(root, "cmp", "value", "if", "test", "boolean");
        var search = node(root, "search", "sensor_chests", 0, 0); search.addProperty("radius", 4); search.addProperty("limit", 1);
        var get = node(root, "nearest", "op_list_get", 0, 0); get.addProperty("element", "position"); get.addProperty("index", 1);
        data(root, "search", "value", "nearest", "list", "list<position>"); data(root, "nearest", "value", "home", "target", "position");
        world.loaded = false;
        start(root, Vec3.atCenterOf(CENTER), 6); tick(); tick(); reload();
        assertEquals(Status.FAILED, job().status); assertEquals(2, job().spent); assertEquals(4, workshop.balance());
        world.loaded = true; world.chests.add(CENTER.east(2)); command("retry"); tick(); reload();
        assertTrue(job().decisions.getFirst().result()); assertEquals(1, job().decisions.size());
        assertEquals(2, job().readings.size()); assertEquals(6, job().spent); assertEquals(CENTER.east(2), job().locked.pos());
    }

    @Test void mostExpensiveSideAndContinuationAreCountedOnce() {
        var root = DollConditionalTest.fork(false);
        for (var id : List.of("a", "b", "c")) node(root, id, "move", 0, 0).add("target", DollVariableRoute.position(1, 64, 0));
        data(root, "if", "yes", "a", "in", "flow"); flow(root, "a", "b");
        data(root, "b", "next", "merge", "yes", "flow"); data(root, "if", "no", "c", "in", "flow");
        data(root, "c", "next", "merge", "no", "flow");
        start(root, Vec3.ZERO, 4); tick(); reload();
        assertEquals(4, job().document.price()); assertEquals(3, job().total()); assertEquals(1, workshop.balance());
        for (int i = 0; i < 300 && job().status != Status.COMPLETED; i++) tick();
        reload(); assertEquals(Status.COMPLETED, job().status); assertEquals(3, job().spent); assertEquals(1, workshop.balance());
    }

    @Test void offlinePreviewAndOldVersions() {
        var root = DollSensorRoute.nearby(null, 8);
        node(root, "unused", DollSensors.WORKSHOP, 0, 0);
        var doc = DollTaskGraph.stored(root.toString(), true);
        assertEquals(10, doc.price()); assertEquals(3, doc.program().queryCount()); assertTrue(doc.movement().isEmpty());
        assertEquals(5, doc.program().preview(Map.of()).size());
        root.addProperty("version", 5);
        assertTrue(assertThrows(IllegalArgumentException.class, () -> DollTaskGraph.stored(root.toString(), true))
                .getMessage().startsWith("kind_unavailable"));
        root.addProperty("version", 6);
        values(root, "readboxes").addProperty("limit", 33);
        assertEquals("sensor_limit:readboxes", assertThrows(IllegalArgumentException.class,
                () -> DollTaskGraph.stored(root.toString(), true)).getMessage());
        values(root, "readboxes").addProperty("limit", 1);
        values(root, "readboxes").addProperty("radius", 1.2);
        assertEquals("sensor_radius:readboxes", assertThrows(IllegalArgumentException.class,
                () -> DollTaskGraph.stored(root.toString(), true)).getMessage());
    }

    @Test void orderedClosedSphereAndClipping() {
        world.chests.addAll(List.of(CENTER.east(2), CENTER.west(2), CENTER.above(4), CENTER.east(4).above()));
        var result = DollChestSearch.scan(world, DIM, CENTER, 4, 8);
        assertEquals(List.of(CENTER.west(2), CENTER.east(2), CENTER.above(4)), result.positions().items().stream()
                .map(v -> ((DollValue.Position)v).target().pos()).toList());
        assertFalse(result.truncated()); assertEquals(257, world.cells); assertEquals(1, world.chunks);
        assertTrue(DollChestSearch.scan(world, DIM, CENTER, 4, 2).truncated());
        world.chests.add(CENTER); world.chests.add(CENTER.west()); world.ceiling = 74; world.edge = 8;
        assertEquals(3, DollChestSearch.scan(world, DIM, CENTER, 4, 8).positions().items().size());
        assertThrows(IllegalArgumentException.class, () -> DollChestSearch.scan(world, DIM, CENTER.east(), 4, 8));
        assertThrows(IllegalArgumentException.class, () -> DollChestSearch.scan(world, DIM, CENTER.above(4), 4, 8));
        world.allowed = false;
        assertEquals("sensor_denied", assertThrows(IllegalArgumentException.class,
                () -> DollChestSearch.scan(world, DIM, CENTER, 4, 8)).getMessage());
    }

    @Test void savedCoordinatesAndReadingsSurvivePauseRestartAndMigration() {
        start(DollSensorRoute.nearby(CENTER, 1), new Vec3(-.2, 80.75, 12.5), 10);
        world.chests.addAll(List.of(CENTER.west(2), CENTER.east(2)));
        tick(); tick(); tick();
        assertEquals(new BlockPos(-1, 80, 12), ((DollValue.Position) job().vars.get("home")).target().pos());
        assertEquals(8, job().spent); assertEquals(2, job().reserved); assertEquals(1, world.bags);
        assertTrue(job().readings.get(3, "readboxes").truncated());
        command("pause"); world.chests.clear(); reload();
        var other = new DollWorkshop(workshop.library, CENTER, 5, "T5", 2, 2, () -> {});
        other.readJobs(workshop.history());
        assertEquals(Status.INTERRUPTED, other.jobs.get(task).status); assertEquals(3, other.jobs.get(task).readings.size());
        command("continue"); tick(); assertEquals(CENTER.west(2), job().locked.pos()); reload();
        for (int i = 0; i < 300 && job().step == 3; i++) tick();
        tick(); assertEquals(new BlockPos(-1, 80, 12), job().locked.pos());
        for (int i = 0; i < 300 && job().status != Status.COMPLETED; i++) tick();
        reload(); assertEquals(Status.COMPLETED, job().status); assertEquals(10, job().spent);
        assertEquals(3, job().readings.detail(8192).size()); assertEquals(0, job().readings.detail(10).size());
        assertEquals(1, world.scans); assertEquals(0, world.tickets);
    }

    @Test void paidEmptyResultIsReusedOnRetryAndFreshStartResamples() {
        start(visit(), Vec3.atCenterOf(CENTER), 7); tick();
        assertEquals(Status.FAILED, job().status); assertEquals("expr_index:visit:nearest:1:0", job().reason);
        assertEquals(3, job().spent); assertEquals(4, workshop.balance()); assertEquals(0, job().reserved);
        reload(); world.chests.add(CENTER.east()); command("retry"); tick();
        assertEquals(1, world.scans); assertEquals(3, job().spent); assertEquals(Status.FAILED, job().status);
        command("stop"); command("start"); tick();
        assertEquals(2, world.scans); assertEquals(4, job().spent); assertEquals(0, workshop.balance());
    }

    @Test void dynamicRadiusAndInputReuseAcrossWaitingAndReadFailure() {
        var root = visit();
        node(root, "self", DollSensors.SELF, 0, 0);
        data(root, "self", "value", "search", "center", "position");
        var math = node(root, "sum", DollOperations.ARITHMETIC, 0, 0);
        math.addProperty("a", 2); math.addProperty("b", 2); math.addProperty("op", "add");
        data(root, "sum", "value", "search", "radius", "number");
        start(root, Vec3.atCenterOf(CENTER), 73); tick(); assertEquals(Status.WAITING_POWER, job().status);
        workshop.receive(1);
        for (int i = 0; i < 2; i++) assertTrue(world.budget.acquire(UUID.randomUUID(), 16, 9));
        workshop.tick(world);
        assertEquals(Status.WAITING_READING, job().status); assertEquals(1, job().spent); assertEquals(73, job().reserved);
        assertEquals(0, world.scans); command("pause"); reload(); command("continue"); world.loaded = false; tick();
        assertEquals("sensor_unloaded:visit:search", job().reason); assertEquals(73, workshop.balance());
        world.loaded = true; world.chests.add(CENTER.east(3)); command("retry"); tick();
        assertEquals(5, job().spent); assertEquals(69, workshop.balance()); assertEquals(0, world.tickets);
        assertEquals(2, job().readings.size()); assertEquals(2, world.scans);
    }

    @Test void invalidCenterAndCustodyPreserveValues() {
        var root = visit(); var center = DollVariableRoute.position(8, 70, 8);
        center.addProperty("dimension", "minecraft:the_nether"); values(root, "search").add("center", center);
        start(root, Vec3.ZERO, 4); tick();
        assertEquals("target_cross_dimension:visit:search", job().reason); assertEquals(0, world.scans);
        command("stop"); world.custody = false;
        start(DollSensorRoute.nearby(null, 8), Vec3.ZERO, 10); tick(); tick();
        assertEquals("sensor_custody:setbag:readbag", job().reason); assertEquals(job().initial.get("bag"), job().vars.get("bag"));
        assertEquals(2, job().spent); assertEquals(0, world.scans);
    }

    @Test void oneCardTwiceInAnExpressionAndAgainNextStepAndRound() {
        var root = visit(); root.addProperty("mode", "shift");
        node(root, "bag", DollSensors.BAG, 0, 0);
        node(root, "length", DollOperations.LENGTH, 0, 0).addProperty("element", "item");
        node(root, "sum", DollOperations.ARITHMETIC, 0, 0).addProperty("op", "add");
        data(root, "bag", "value", "length", "list", "list<item>");
        for (var key : List.of("a", "b")) data(root, "length", "value", "sum", key, "number");
        data(root, "sum", "value", "search", "radius", "number");
        node(root, "unused", DollSensors.COUNT, 0, 0).addProperty("type", "minecraft:sand");
        node(root, "again", "move", 0, 0);
        root.getAsJsonArray("edges").asList().removeIf(e -> e.getAsJsonObject().get("id").getAsString().equals("fend"));
        flow(root, "visit", "again"); flow(root, "again", "end"); data(root, "nearest", "value", "again", "target", "position");
        world.chests.add(CENTER); start(root, Vec3.atBottomCenterOf(CENTER), 180);
        assertEquals(148, job().document.price()); assertEquals(0, world.bags);
        for (int i = 0; i < 30 && job().rounds < 2; i++) tick();
        assertEquals(2, job().rounds); assertEquals(4, world.bags); assertEquals(4, world.scans); assertEquals(20, job().spent);
    }

    @Test void takeOverAReturningDollReadsItsCurrentCellAndTheLedgerAnchor() {
        var root = DollSensorRoute.nearby(null, 8);
        node(root, "anchor", DollSensors.WORKSHOP, 0, 0);
        data(root, "anchor", "value", "readboxes", "center", "position");
        world.empty = true; world.chests.add(CENTER);
        start(root, Vec3.ZERO, 11);
        var d = workshop.dolls.values().iterator().next();
        world.checkout(d); d.location = DollDeployment.Location.RETURNING;
        d.trip = DollJourney.start(new Vec3(-.2, 80.75, 12.5), d.home, DollJourney.INITIAL);
        tick(); tick(); tick();
        assertEquals(DollSensors.position(DIM, new BlockPos(-1, 80, 12)), job().readings.get(1, "readhome").value());
        assertEquals(new DollValue.Sequence("item", List.of()), job().readings.get(2, "readbag").value());
        assertEquals(DollSensors.position(DIM, CENTER), job().readings.get(3, "anchor").value());
        assertEquals(1, ((DollValue.Sequence)job().vars.get("boxes")).items().size());
    }

    @Test void handoffWaitsAndMismatchedAssignmentCannotReadTheBag() {
        start(DollSensorRoute.nearby(null, 8), Vec3.ZERO, 10); tick();
        var d = workshop.assigned(job());
        var node = job().document.nodes().stream().filter(n -> n.kind().equals(DollSensors.BAG)).findFirst().orElseThrow();
        d.custody = DollDeployment.Custody.CHECKIN;
        assertThrows(DollReadings.Waiting.class, () -> job().readings.read(job(), workshop, d, world, node, key -> null));
        d.custody = DollDeployment.Custody.REMOTE;
        d.assignment = UUID.randomUUID();
        assertEquals("sensor_custody:readbag", assertThrows(IllegalArgumentException.class,
                () -> job().readings.read(job(), workshop, d, world, node, key -> null)).getMessage());
        assertEquals(0, world.bags); assertEquals(2, job().spent);
    }

    @Test void cancellingTheHeadReleasesTheRemainingRequestsWithoutACharge() {
        start(visit(), Vec3.atCenterOf(CENTER), 4);
        var first = task;
        start(visit(), Vec3.atCenterOf(CENTER), 4);
        var second = task;
        workshop.tick(world); // No grants yet.
        assertEquals(Status.WAITING_READING, job().status); assertEquals(0, job().spent);
        task = first; command("stop"); assertEquals(4, workshop.balance());
        world.chests.add(CENTER.east(2)); task = second; tick();
        assertEquals(1, world.scans); assertEquals(4, job().spent); assertEquals(CENTER.east(2), job().locked.pos());
    }

    @Test void oneSourceAtTwoStepsReadsTheChangedWorldAndAnEmptyRoundIsPaid() {
        var root = visit(); root.addProperty("mode", "shift");
        node(root, "again", "move", 0, 0);
        root.getAsJsonArray("edges").asList().removeIf(e -> e.getAsJsonObject().get("id").getAsString().equals("fend"));
        flow(root, "visit", "again"); flow(root, "again", "end"); data(root, "nearest", "value", "again", "target", "position");
        world.chests.add(CENTER); start(root, Vec3.atBottomCenterOf(CENTER), 16);
        tick(); world.chests.clear(); world.chests.add(CENTER.east());
        for (int i = 0; i < 10 && world.scans < 2; i++) tick();
        assertNotEquals(job().readings.get(1, "search").value(), job().readings.get(2, "search").value());
        world.chests.clear();
        for (int i = 0; i < 20 && job().status != Status.FAILED; i++) tick();
        assertEquals(3, world.scans); assertEquals(1, job().rounds); assertEquals(11, job().spent);
        assertEquals(2, job().readings.get(1, "search").round());
        assertEquals(new DollValue.Sequence("position", List.of()), job().readings.get(1, "search").value());
    }

    @Test void fullListsRoundTripBeyondTheGraphTextLimitAndDetailsKeepWholeRecords() {
        var root = DollSensorRoute.nearby(CENTER, 32);
        for (int i = 0; i < 4; i++) {
            var decl = node(root, "extra" + i, "declare_variable", 0, 0);
            decl.addProperty("name", "L" + i); decl.addProperty("type", "list<position>");
            decl.addProperty("parameter", false); decl.add("initial", new com.google.gson.JsonArray());
            node(root, "set" + i, "set_variable", 0, 0).addProperty("ref", "extra" + i);
            data(root, "readboxes", "value", "set" + i, "value", "list<position>");
            flow(root, i == 0 ? "setboxes" : "set" + (i - 1), "set" + i);
        }
        root.getAsJsonArray("edges").asList().removeIf(e -> e.getAsJsonObject().get("id").getAsString().equals("fvisit"));
        flow(root, "set3", "visit");
        for (var p : BlockPos.betweenClosed(CENTER.offset(-2,-2,-2), CENTER.offset(2,2,2))) world.chests.add(p.immutable());
        start(root, Vec3.ZERO, 26); for (int i = 0; i < 7; i++) tick();
        assertTrue(DollVariables.encodeValues(job().vars).length() > 8192);
        reload(); var detail = job().readings.detail(4096);
        assertTrue(detail.size() > 0 && detail.size() < job().readings.size());
        assertTrue(DollTaskGraph.bytes(detail.toString()) <= 4096);
        assertEquals(32, detail.get(0).getAsJsonObject().getAsJsonArray("value").size());
        assertEquals(5, world.scans); tick(); assertEquals(5, world.scans);
    }

    @Test void dimensionQueueBoundsMaximalSearchAndLetsMovementAdvance() {
        for (int size : List.of(16, 32, 64)) {
            workshop = new DollWorkshop(new DollTaskLibrary(), BlockPos.ZERO, 3, "T3", 1, 0, () -> {});
            var move = DollSource.parse(DollTaskGraph.blank()); move.addProperty("name", "flight");
            node(move, "fly", "move", 0, 0).add("target", DollVariableRoute.position(500, 70, 0));
            flow(move, "start", "fly"); flow(move, "fly", "end"); start(move, Vec3.ZERO, 1);
            var other = workshop; var pilot = other.dolls.values().iterator().next();
            int tier = size == 16 ? 3 : size == 32 ? 4 : 5;
            workshop = new DollWorkshop(new DollTaskLibrary(), CENTER, tier, "T" + tier, 1, 0, () -> {});
            var search = visit(); values(search, "search").addProperty("radius", 16);
            values(search, "search").addProperty("limit", 32);
            for (int i = 0; i < size; i++) start(search, Vec3.atCenterOf(CENTER), 73);
            world.chests.add(CENTER.east(10)); world.scans = 0;
            int ticks = 0, peak = 0, chunks = 0;
            while (world.scans < size && ticks < size) {
                world.cells = world.chunks = 0; ticks++; tick(); other.tick(world);
                assertEquals(ticks, pilot.trip.elapsedTicks());
                assertEquals(2 * ticks, world.scans);
                assertEquals(size - world.scans, workshop.jobs.values().stream().filter(j -> j.status == Status.WAITING_READING).count());
                peak = Math.max(peak, world.cells); chunks = Math.max(chunks, world.chunks);
            }
            assertEquals(size / 2, ticks); assertEquals(73L * size, workshop.jobs.values().stream().mapToLong(j -> j.spent).sum());
            assertEquals(34154, peak); assertEquals(18, chunks);
            System.out.printf("dolls=%d peakCells=%d peakChunks=%d lastWait=%d movedTicks=%d%n", size, peak, chunks, ticks - 1, pilot.trip.elapsedTicks());
        }
    }
}
