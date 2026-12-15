package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.PackedRitualBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.item.DollInventory;
import com.bitsson.gensokyou.item.DollItem;
import com.bitsson.gensokyou.menu.RitualCraftingWorkbenchMenu;
import com.bitsson.gensokyou.network.DollWorkshopStatePayload;
import com.bitsson.gensokyou.network.DollWorkshopSubmitPayload;
import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.registry.ModDataComponents;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.ritual.doll.*;
import com.bitsson.gensokyou.ritual.crafting.RitualWorkbenchRecipe;
import com.bitsson.gensokyou.ritual.crafting.WorkbenchTransactions;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.*;
import java.util.function.Consumer;

@GameTestHolder("gensokyou_doll_terminal")
@PrefixGameTestTemplate(false)
public final class DollTerminalGameTests {
    @GameTestGenerator public static Collection<TestFunction> tests() {
        List<TestFunction> tests = new ArrayList<>();
        tests.add(test("shared_commands_and_conflict", DollTerminalGameTests::shared));
        tests.add(test("variable_dispatch_and_record", DollTerminalGameTests::variables));
        tests.add(test("operations_dispatch_and_record", DollTerminalGameTests::operations));
        tests.add(test("sensor_readings_and_inventory", DollTerminalGameTests::sensors));
        tests.add(test("conditional_return", DollTerminalGameTests::conditionalReturn));
        tests.add(new TestFunction("dollSubroutines", "gensokyou_doll_terminal:subroutine_patrol_and_record",
                "gensokyou_doll_terminal:test/migration", 200, 0, true, helper -> {
                    try { subroutinePatrol(helper); }
                    catch (Throwable error) { Gensokyou.LOGGER.error("[DOLL-TEST] subroutine_patrol_and_record", error); throw error; }
                }));
        tests.add(test("permissions_and_stale_instance", DollTerminalGameTests::access));
        tests.add(test("world_targets_inventory_and_start_rejection", DollTerminalGameTests::details));
        for (int tier : new int[]{3, 4, 5}) tests.add(test("logical_slots_and_packet_t" + tier, h -> slots(h, tier)));
        tests.add(test("production_upgrade_t4_and_rollback", h -> upgrade(h, 4)));
        tests.add(test("production_chained_upgrade_t5_and_rollback", h -> upgrade(h, 5)));
        for (int tier : new int[]{3, 4, 5}) tests.add(test("production_stone_t" + tier, h -> highStone(h, tier)));
        tests.add(test("cross_dimension_target_retention", DollTerminalGameTests::crossDimension));
        tests.add(test("legacy_execution_migration_inventory_once", MigrationGameTests::dollDraftTasksProjectionAndFullInventoryAreSeparated));
        tests.add(test("flight_pause_return_reassign", DollTerminalGameTests::flight));
        for (int tier : new int[]{3, 4, 5}) tests.add(test("multi_node_wall_flight_t" + tier, h -> multiNodeFlight(h, tier)));
        tests.add(test("fresh_acquisition_and_creative_deployment_identities", DollTerminalGameTests::freshDolls));
        tests.add(test("remote_inventory_returns_once_when_stand_is_removed", DollTerminalGameTests::removeRemoteStand));
        tests.add(test("cold_target_and_core_unload_reconcile", 1800, DollTerminalGameTests::coldTarget));
        tests.add(test("paused_job_migration_rollback", DollTerminalGameTests::migration));
        tests.add(test("projected_wall_flight_and_real_revocation", DollTerminalGameTests::projection));
        tests.add(test("migration_publish_uncertain", DollTerminalGameTests::uncertainPublication));
        // Only this batch's observer should be able to keep the projection alive.
        tests.add(new TestFunction("dollObservers", "gensokyou_doll_terminal:rediscover_paused_flight",
                "gensokyou_doll_terminal:test/migration", 300, 0, true, DollTerminalGameTests::rediscover));
        tests.add(new TestFunction("dollOwners", "gensokyou_doll_terminal:shared_ticket_owners",
                "gensokyou_doll_terminal:test/migration", 1400, 0, true, DollTerminalGameTests::owners));
        // Reload of the dimension store must run in a separate batch from the live command scenarios.
        tests.add(new TestFunction("dollHandoffs", "gensokyou_doll_terminal:interrupted_handoffs",
                "gensokyou_doll_terminal:test/migration", 200, 0, true, DollTerminalGameTests::handoffs));
        return tests;
    }
    private static TestFunction test(String name, Consumer<GameTestHelper> body) {
        return test(name, 600, body);
    }
    private static TestFunction test(String name, int ticks, Consumer<GameTestHelper> body) {
        return new TestFunction("dollTerminal", "gensokyou_doll_terminal:" + name,
                "gensokyou_doll_terminal:test/migration", ticks, 0, true, helper -> {
                    try { body.accept(helper); }
                    catch (Throwable error) { Gensokyou.LOGGER.error("[DOLL-TEST] {}", name, error); throw error; }
                });
    }

    public static String graph(ResourceLocation dimension) {
        JsonObject root = JsonParser.parseString(DollTaskGraph.blank()).getAsJsonObject();
        root.addProperty("name", "World target"); root.addProperty("mode", "shift");
        JsonObject node = new JsonObject(); node.addProperty("id", "move"); node.addProperty("kind", "move");
        node.addProperty("x", 210.5); node.addProperty("y", -20.5);
        JsonObject fields = new JsonObject(); fields.add("target", new DollWorldTarget(dimension, new BlockPos(20_000_000, 64, -30), Direction.NORTH).json());
        node.add("values", fields); root.getAsJsonArray("nodes").add(node);
        for (String[] ends : new String[][]{{"start", "move"}, {"move", "end"}}) {
            JsonObject e = new JsonObject(); JsonArray a = new JsonArray(), b = new JsonArray(); a.add(ends[0]); a.add("next"); b.add(ends[1]); b.add("in");
            e.addProperty("id", "e" + root.getAsJsonArray("edges").size()); e.addProperty("type", "flow"); e.add("from", a); e.add("to", b); root.getAsJsonArray("edges").add(e);
        }
        return root.toString();
    }
    private static RitualCoreBlockEntity build(GameTestHelper h, int tier) {
        return build(h.getLevel(), h.absolutePos(new BlockPos(40, 12, 40)), tier, Direction.SOUTH);
    }
    static RitualCoreBlockEntity build(ServerLevel level, BlockPos at, int tier, Direction facing) {
        var layout = ModelRitualLayout.forPattern(Gensokyou.id("doll_orchestration_circle"), tier).orElseThrow().facing(facing);
        ModelRitualFrameworkGameTests.loadNeighborFixtures(level, at);
        for (var entry : layout.targets(at).entrySet()) { level.getChunkAt(entry.getKey()); level.setBlock(entry.getKey(), entry.getValue(), 2 | 16 | 32); }
        ModelRitualAssembly.bind(level, at, layout);
        var core = (RitualCoreBlockEntity) level.getBlockEntity(at);
        for (int i = 0; i < 20; i++) RitualCoreBlockEntity.serverTick(level, at, core.getBlockState(), core);
        if (core.activeMatch() == null) throw new IllegalStateException("fixture did not form");
        return core;
    }
    static ServerPlayer actor(ServerLevel level, BlockPos at) {
        var cookie = CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "doll_terminal"), false);
        var player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var network = new Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND); new EmbeddedChannel(network);
        NetworkRegistry.configureMockConnection(network); level.getServer().getPlayerList().placeNewPlayer(network, player, cookie);
        player.gameMode.changeGameModeForPlayer(GameType.CREATIVE); player.getAbilities().mayBuild = true;
        if (player.serverLevel() != level) player.teleportTo(level, at.getX() + .5, at.getY() + 1, at.getZ() + 2, 0, 0);
        else player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        return player;
    }
    @SuppressWarnings("unchecked") private static Object viewer(ServerPlayer player) {
        return ((Map<UUID, ?>) field(DollTerminalSessions.class, null, "VIEWERS")).get(player.getUUID());
    }
    private static Object field(Class<?> type, Object object, String name) {
        try { var f = type.getDeclaredField(name); f.setAccessible(true); return f.get(object); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    static DollWorkshopSubmitPayload command(ServerPlayer player, String operation, UUID task, long expected, String data, UUID request) {
        Object viewer = viewer(player);
        return new DollWorkshopSubmitPayload((UUID) field(viewer.getClass(), viewer, "session"),
                (UUID) field(viewer.getClass(), viewer, "workshop"), request, operation, task, expected, data);
    }
    @SuppressWarnings("unchecked") private static DollWorkshopStatePayload receipt(ServerPlayer player, UUID request) {
        Object viewer = viewer(player);
        return ((Map<UUID, DollWorkshopStatePayload>) field(viewer.getClass(), viewer, "receipts")).get(request);
    }
    private static DollTaskLibrary library(RitualCoreBlockEntity core) { return ((DollWorkshopState) core.behaviorState()).library(); }
    static void cleanup(ServerPlayer... players) { for (var p : players) p.server.getPlayerList().remove(p); }

    private static JsonObject execution(RitualCoreBlockEntity core, int index) {
        return DollTerminalSessions.summary(core).getAsJsonArray("tasks").get(index).getAsJsonObject();
    }

    public static String to(ServerLevel level, BlockPos target, boolean shift) {
        var graph = JsonParser.parseString(graph(level.dimension().location())).getAsJsonObject();
        graph.addProperty("mode", shift ? "shift" : "once");
        graph.getAsJsonArray("nodes").get(2).getAsJsonObject().getAsJsonObject("values").add("target",
                new DollWorldTarget(level.dimension().location(), target, null).json());
        return graph.toString();
    }

    static UUID start(RitualCoreBlockEntity core, ServerPlayer player, String graph) {
        var library = library(core);
        var created = library.create(UUID.randomUUID(), library.revision(), graph, dim -> true);
        if (created.taskId() == null) throw new IllegalStateException("create: " + created.code());
        UUID id = created.taskId();
        var request = UUID.randomUUID();
        DollTerminalSessions.command(player, command(player, "start", id, 0, "1", request));
        if (!receipt(player, request).code().equals("accepted")) throw new IllegalStateException(receipt(player, request).code());
        return id;
    }

    private static void variables(GameTestHelper h) {
        var core = build(h, 3); var library = library(core);
        var player = actor(h.getLevel(), core.getBlockPos());
        try {
            h.assertTrue(DollTerminalSessions.open(player, core), "open");
            var graph = com.bitsson.gensokyou.testkit.DollVariableRoute.graph(3, false);
            var extra = com.bitsson.gensokyou.testkit.DollVariableRoute.node(graph, "text", "declare_variable", 0, 440);
            extra.addProperty("name", "清单"); extra.addProperty("type", "list<string>"); extra.addProperty("parameter", true);
            extra.add("initial", new JsonArray());
            String source = padded(graph.toString());
            var task = library.create(UUID.randomUUID(), 0, source, d -> true).taskId();
            var changes = new JsonArray();
            changes.add("中文\"\\".repeat(300)); changes.add(" 东仓 ".repeat(200));
            String data = padded("{\"inputs\":[{\"id\":\"text\",\"value\":" + changes + "},{\"id\":\"east\",\"value\":"
                    + com.bitsson.gensokyou.testkit.DollVariableRoute.position(220, 96, -40) + "}]}");
            var p = command(player, "start_inputs", task, 0, data, UUID.randomUUID());
            var start = new DollWorkshopSubmitPayload(p.session(), p.workshop(), p.request(), p.operation(), task, 0, data, 1);
            DollTerminalSessions.command(player, start); DollTerminalSessions.command(player, start);
            h.assertValueEqual(receipt(player, p.request()).code(), "accepted", "idempotent dispatch");
            var job = execution(core, 0);
            h.assertValueEqual(job.get("total").getAsInt(), 3, "work only");
            h.assertValueEqual(job.get("target").getAsString(), "220, 96, -40", "actual first target");
            h.assertValueEqual(job.get("rev").getAsLong(), 1L, "only one start");
            var detail = new JsonObject(); detail.addProperty("graph", source); detail.addProperty("inputs", data);
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
            try {
                DollWorkshopStatePayload.STREAM_CODEC.encode(buf, new DollWorkshopStatePayload(h.getLevel().dimension().location(),
                        core.getBlockPos(), p.workshop(), p.session(), 3, "record", p.request(), "", detail.toString(), ItemStack.EMPTY));
                h.assertValueEqual(DollWorkshopStatePayload.STREAM_CODEC.decode(buf).json(), detail.toString(), "escaped record round trip");
            } finally { buf.release(); }
            h.assertValueEqual(library.find(task).graph(), source, "preserved definition");
            h.succeed();
        } finally { cleanup(player); }
    }

    private static void operations(GameTestHelper h) {
        var core = build(h, 3); var library = library(core);
        var player = actor(h.getLevel(), core.getBlockPos());
        try {
            h.assertTrue(DollTerminalSessions.open(player, core), "open");
            var summary = DollTerminalSessions.summary(core);
            h.assertTrue(summary.get("graphVersion").getAsInt() >= DollTaskGraph.OPERATIONS_VERSION, "operations capability");
            h.assertTrue(summary.get("operations").getAsBoolean(), "operations flag");
            var source = com.bitsson.gensokyou.testkit.DollOperationRoute.cruiseSource(80);
            var task = library.create(UUID.randomUUID(), library.revision(), source, d -> true).taskId();
            var inputs = com.bitsson.gensokyou.testkit.DollOperationRoute.inputs(90);
            var p = command(player, "start_inputs", task, 0, inputs, UUID.randomUUID());
            var start = new DollWorkshopSubmitPayload(p.session(), p.workshop(), p.request(), p.operation(), task, 0, inputs, 1);
            DollTerminalSessions.command(player, start);
            h.assertValueEqual(receipt(player, p.request()).code(), "accepted", "operations dispatch");
            var job = execution(core, 0);
            h.assertValueEqual(job.get("total").getAsInt(), 3, "moves and assignment count as work");
            h.assertValueEqual(job.get("target").getAsString(), "120, 90, -30", "launch override reaches the first move");
            h.assertValueEqual(job.get("step").getAsInt(), 1, "first step shown");
            var badSource = source.replace("\"op\":\"add\"", "\"op\":\"div\"").replace("\"b\":16", "\"b\":0");
            var bad = library.create(UUID.randomUUID(), library.revision(), badSource, d -> true).taskId();
            var q = command(player, "start_inputs", bad, 0, inputs, UUID.randomUUID());
            DollTerminalSessions.command(player, new DollWorkshopSubmitPayload(q.session(), q.workshop(), q.request(), q.operation(), bad, 0, inputs, 1));
            h.assertTrue(receipt(player, q.request()).code().startsWith("expr_divide_by_zero:set"),
                    "division by zero locates the assignment step: " + receipt(player, q.request()).code());
            h.succeed();
        } finally { cleanup(player); }
    }

    private static void subroutinePatrol(GameTestHelper h) {
        var level = h.getLevel(); var core = build(h, 3); var anchor = core.getBlockPos();
        var player = actor(level, anchor);
        var stand = (RitualPedestalBlockEntity) level.getBlockEntity(core.pedestalPositions().getFirst());
        stand.setHeld(ModItems.DOLL.get().getDefaultInstance()); core.receive(6);
        h.assertTrue(DollTerminalSessions.open(player, core), "open");
        h.assertTrue(DollTerminalSessions.summary(core).get("subroutines").getAsBoolean(), "subroutine capability");
        var id = start(core, player, com.bitsson.gensokyou.testkit.DollSubroutineRoute.singlePatrol(anchor.above(12)).toString());
        h.runAfterDelay(80, () -> {
            var job = execution(core, 0);
            h.assertValueEqual(job.get("status").getAsString(), "COMPLETED", "subroutine job: " + job);
            h.assertValueEqual(job.get("spent").getAsInt(), 3, "entry + sub move + root move");
            h.assertValueEqual(job.get("callDepth").getAsInt(), 0, "root after completion");
            cleanup(player); h.succeed();
        });
    }

    private static void conditionalReturn(GameTestHelper h) {
        var level = h.getLevel(); var core = build(h, 3); var anchor = core.getBlockPos();
        var first = actor(level, anchor); var second = actor(level, anchor);
        var stand = (RitualPedestalBlockEntity) level.getBlockEntity(core.pedestalPositions().getFirst());
        stand.setHeld(ModItems.DOLL.get().getDefaultInstance()); core.receive(9);
        h.assertTrue(DollTerminalSessions.open(first, core) && DollTerminalSessions.open(second, core), "two viewers");
        h.assertTrue(DollTerminalSessions.summary(core).get("conditions").getAsBoolean(), "conditional capability");
        var id = start(core, first, com.bitsson.gensokyou.testkit.DollConditionalRoute.choose(anchor.above(16)).toString());
        h.runAfterDelay(25, () -> {
            var job = execution(core, 0);
            h.assertTrue(job.get("status").getAsString().equals("COMPLETED") && job.get("spent").getAsInt() == 9
                    && job.get("step").getAsInt() == 5 && job.get("total").getAsInt() == 5, "empty path: " + job);
            var ledger = DollJobLedger.get(level);
            var snapshot = ledger.save(new CompoundTag(), level.registryAccess());
            var saved = snapshot.getCompound("Workshops").getCompound(library(core).id().toString()).getList("Jobs", 10).getCompound(0);
            var frame = JsonParser.parseString(saved.getString("Runtime")).getAsJsonObject();
            h.assertTrue(frame.getAsJsonArray("decisions").get(0).getAsJsonObject().get("exit").getAsString().equals("no")
                    && frame.getAsJsonArray("observations").get(2).getAsJsonObject().get("node").getAsString().equals("empty"), "return selection");
            for (var player : List.of(first, second)) {
                var packet = command(player, "record", id, job.get("rev").getAsLong(), "", UUID.randomUUID());
                DollTerminalSessions.command(player, new DollWorkshopSubmitPayload(packet.session(), packet.workshop(), packet.request(),
                        "record", id, packet.expected(), "", 1));
            }
            h.assertValueEqual(ledger.save(new CompoundTag(), level.registryAccess()), snapshot, "viewing the decision is free");
            cleanup(first, second); h.succeed();
        });
    }

    private static void sensors(GameTestHelper h) {
        var level = h.getLevel(); var core = build(h, 3); var anchor = core.getBlockPos();
        var player = actor(level, anchor); var viewer = actor(level, anchor);
        var stand = (RitualPedestalBlockEntity) level.getBlockEntity(core.pedestalPositions().getFirst());
        var doll = ModItems.DOLL.get().getDefaultInstance();
        var named = new ItemStack(Items.SAND, 2);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("First"));
        DollInventory.EMPTY.with(0, named).with(2, new ItemStack(Items.SAND, 5)).with(9, new ItemStack(Items.SAND, 4)).save(doll);
        stand.setHeld(doll); core.receive(21); // 11 for the round trip, then reserve 10 for the cold range.
        h.assertTrue(DollTerminalSessions.open(player, core) && DollTerminalSessions.open(viewer, core), "shared terminal");
        var summary = DollTerminalSessions.summary(core);
        h.assertTrue(summary.get("sensors").getAsBoolean() && summary.get("graphVersion").getAsInt() >= DollTaskGraph.SENSOR_VERSION, "sensor capability");
        var center = anchor.above(12);
        var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        level.setBlock(center.west(3), chest.setValue(ChestBlock.TYPE, ChestType.LEFT), 2 | 16);
        level.setBlock(center.west(2), chest.setValue(ChestBlock.TYPE, ChestType.RIGHT), 2 | 16);
        level.setBlock(center.above(4), chest, 2);
        level.setBlock(center.east(4).above(), chest, 2);
        level.setBlock(center, Blocks.TRAPPED_CHEST.defaultBlockState(), 2);
        var graph = com.bitsson.gensokyou.testkit.DollSensorRoute.nearby(center, 2);
        var count = com.bitsson.gensokyou.testkit.DollVariableRoute.node(graph, "sand", "sensor_count", 10, 10);
        count.addProperty("type", "minecraft:sand");
        var subtract = com.bitsson.gensokyou.testkit.DollVariableRoute.node(graph, "minus", "op_arithmetic", 20, 20);
        subtract.addProperty("op", "sub"); subtract.addProperty("b", 5);
        com.bitsson.gensokyou.testkit.DollOperationRoute.data(graph, "sand", "value", "minus", "a", "number");
        com.bitsson.gensokyou.testkit.DollOperationRoute.data(graph, "minus", "value", "readboxes", "limit", "number");
        var id = start(core, player, graph.toString());
        h.runAfterDelay(10, () -> {
            var job = execution(core, 0);
            h.assertTrue(job.has("target") && job.get("target").getAsString().equals(new DollWorldTarget(
                    level.dimension().location(), center.west(2), null).coordinates()), "nearest chest: " + job);
            h.assertTrue(ItemStack.matches(doll, DollJobLedger.contents(stand)), "preserved held items and components");
            var ledger = DollJobLedger.get(level);
            var snapshot = ledger.save(new CompoundTag(), level.registryAccess());
            var saved = snapshot.getCompound("Workshops").getCompound(library(core).id().toString());
            var readings = saved.getList("Jobs", 10).getCompound(0).getList("Readings", 8);
            h.assertValueEqual(readings.size(), 4, "one completed sample per source");
            var bag = JsonParser.parseString(readings.getString(1)).getAsJsonObject().getAsJsonArray("value");
            h.assertTrue(bag.size() == 2 && bag.get(0).getAsJsonObject().get("count").getAsInt() == 2
                    && bag.get(1).getAsJsonObject().get("count").getAsInt() == 5, "two separate stacks in slot order");
            h.assertValueEqual(JsonParser.parseString(readings.getString(2)).getAsJsonObject().get("value").getAsInt(), 7, "sand count excludes hands");
            var search = JsonParser.parseString(readings.getString(3)).getAsJsonObject();
            h.assertTrue(search.get("truncated").getAsBoolean() && search.getAsJsonArray("value").size() == 2, "truncated after sorting");
            h.assertTrue(DollWorldTarget.read(search.getAsJsonArray("value").get(1).getAsJsonObject()).pos().equals(center.west(3)),
                    "both halves of double chest");
            for (var p : List.of(player, viewer)) {
                var packet = command(p, "record", id, job.get("rev").getAsLong(), "", UUID.randomUUID());
                DollTerminalSessions.command(p, new DollWorkshopSubmitPayload(packet.session(), packet.workshop(), packet.request(),
                        "record", id, packet.expected(), "", 1));
                DollTerminalSessions.summary(core);
            }
            h.assertValueEqual(ledger.save(new CompoundTag(), level.registryAccess()), snapshot, "read-only replay");
            h.runAfterDelay(130, () -> {
                var finished = execution(core, 0);
                h.assertTrue(finished.get("status").getAsString().equals("COMPLETED") && finished.get("spent").getAsInt() == 11,
                        "return and settle: " + finished);
                h.assertTrue(ItemStack.matches(doll, stand.getHeld()), "all eleven slots returned intact");
                var remote = center.east(50000);
                var workshop = library(core).id();
                h.assertTrue(!level.hasChunkAt(remote) && DollTickets.heldCount(workshop) + DollTickets.queuedCount(workshop) == 0, "cold range");
                h.assertTrue(DollTerminalSessions.open(player, core), "new lease for remote search");
                start(core, player, com.bitsson.gensokyou.testkit.DollSensorRoute.nearby(remote, 8).toString());
                h.runAfterDelay(10, () -> {
                    var failed = execution(core, 1);
                    h.assertTrue(failed.get("reason").getAsString().equals("sensor_unloaded:setboxes:readboxes")
                            && failed.get("spent").getAsInt() == 4, "cold range failed before query charge: " + failed);
                    h.assertTrue(!level.hasChunkAt(remote) && DollTickets.heldCount(workshop) + DollTickets.queuedCount(workshop) == 0,
                            "search left no ticket and no new chunk");
                    h.assertValueEqual(core.getStored(), 6L, "returned unused query, assignment and movement fees");
                    cleanup(player, viewer); h.succeed();
                });
            });
        });
    }

    private static String padded(String source) { return source + " ".repeat(DollTaskGraph.MAX_BYTES - DollTaskGraph.bytes(source)); }

    private static void flight(GameTestHelper h) {
        var world = h.getLevel(); var core = build(h, 3); var at = core.getBlockPos();
        var player = actor(world, at); var stand = (RitualPedestalBlockEntity) world.getBlockEntity(core.pedestalPositions().getFirst());
        var doll = ModItems.DOLL.get().getDefaultInstance();
        DollInventory.EMPTY.with(10, new ItemStack(Items.EMERALD, 5)).save(doll);
        stand.setHeld(doll); core.receive(3);
        DollTerminalSessions.open(player, core);
        BlockPos target = at.above(22);
        for (int y = 12; y <= 15; y++) for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++)
            world.setBlock(at.offset(x, y, z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
        UUID id = start(core, player, to(world, target, false));
        var handler = new com.bitsson.gensokyou.block.entity.RitualCorePedestalHandler(core);
        h.runAfterDelay(8, () -> {
            var ledger = DollJobLedger.get(world);
            int before = execution(core, 0).get("eta").getAsInt();
            ledger.tick(world);
            ledger.tick(world);
            var e = execution(core, 0);
            h.assertValueEqual(e.get("eta").getAsInt(), before - 1, "duplicate scheduler entry advances once this server tick");
            h.assertTrue(stand.locked() && handler.extractItem(0, 1, true).isEmpty() && stand.takeHeld().isEmpty(), "locked inventory");
            h.assertTrue(ItemStack.matches(DollJobLedger.contents(stand), doll), "component custody");
            DollTerminalSessions.command(player, command(player, "pause", id, e.get("rev").getAsLong(), "1", UUID.randomUUID()));
            int eta = e.get("eta").getAsInt();
            h.runAfterDelay(6, () -> {
                var paused = execution(core, 0);
                h.assertTrue(paused.get("status").getAsString().equals("PAUSED") && eta == paused.get("eta").getAsInt(), "pause froze flight");
                DollTerminalSessions.command(player, command(player, "continue", id, paused.get("rev").getAsLong(), "1", UUID.randomUUID()));
                h.runAfterDelay(eta + 3, () -> {
                    h.assertValueEqual(execution(core, 0).get("status").getAsString(), "COMPLETED", "wall crossed");
                    var summary = DollTerminalSessions.summary(core).getAsJsonArray("stands").get(0).getAsJsonObject();
                    h.assertTrue(!summary.get("busy").getAsBoolean() && summary.get("location").getAsString().equals("RETURNING") && stand.locked(), "returning but available");
                    DollTerminalSessions.open(player, core);
                    start(core, player, to(world, target, true));
                    cleanup(player);
                    h.runAfterDelay(15, () -> {
                        h.assertValueEqual(execution(core, 1).get("status").getAsString(), "WAITING_POWER", "shift reached nearby target twice from return flight");
                        h.assertValueEqual(core.getStored(), 0L, "per-round charges");
                        h.runAfterDelay(100, () -> {
                            h.assertTrue(ItemStack.matches(doll, handler.extractItem(0, 1, false)) && handler.extractItem(0, 1, false).isEmpty(), "one exact inventory returned");
                            h.succeed();
                        });
                    });
                });
            });
        });
    }

    private static void freshDolls(GameTestHelper h) {
        var world = h.getLevel(); var core = build(h, 3); var at = core.getBlockPos();
        var player = actor(world, at);
        try {
            var item = ModItems.DOLL.get();
            var catalogue = item.catalogueSample();
            var first = item.getDefaultInstance();
            var second = item.getDefaultInstance();
            h.assertFalse(catalogue.has(ModDataComponents.DOLL_IDENTITY.get()), "catalogue is an unbound sample");
            h.assertFalse(first.has(ModDataComponents.DOLL_IDENTITY.get()), "default stack stays unbound before server acquisition");
            item.inventoryTick(first, world, player, 0, false);
            item.inventoryTick(second, world, player, 1, false);
            h.assertTrue(DollItem.uuid(first) != null && !DollItem.uuid(first).equals(DollItem.uuid(second)), "server assigns independent UUIDs");
            h.assertTrue(empty(DollInventory.load(first)) && empty(DollInventory.load(second)), "new acquisitions start with empty inventory");

            var source = first.copy();
            DollInventory.EMPTY.with(0, new ItemStack(Items.EMERALD, 3)).save(source);
            long seed = DollItem.appearanceSeed(source);
            var stands = DollTerminalSessions.logicalStands(core);
            Set<UUID> deployed = new HashSet<>();
            for (int index : new int[]{4, 5, 6}) {
                com.bitsson.gensokyou.block.RitualPedestalBlock.handleInteraction(world, stands.get(index), player, source);
                var placed = ((RitualPedestalBlockEntity) world.getBlockEntity(stands.get(index))).getHeld();
                h.assertTrue(DollItem.uuid(placed) != null && deployed.add(DollItem.uuid(placed)), "each creative deployment gets a fresh UUID");
                h.assertValueEqual(DollItem.appearanceSeed(placed), seed, "creative copy keeps the appearance seed");
                h.assertTrue(empty(DollInventory.load(placed)), "creative deployment starts with empty inventory");
            }
            h.assertValueEqual(DollInventory.load(source).get(0).getCount(), 3, "source stack and its inventory components remain intact");
            h.assertValueEqual(DollInventory.load(source).get(0).getItem(), Items.EMERALD, "source inventory item remains intact");
            h.succeed();
        } finally { cleanup(player); }
    }

    private static void removeRemoteStand(GameTestHelper h) {
        var world = h.getLevel(); var core = build(h, 3); var at = core.getBlockPos(); var player = actor(world, at);
        var stands = DollTerminalSessions.logicalStands(core);
        var pos = stands.getFirst();
        var stand = (RitualPedestalBlockEntity) world.getBlockEntity(pos);
        var doll = ModItems.DOLL.get().getDefaultInstance();
        DollInventory.EMPTY.with(10, new ItemStack(Items.EMERALD, 9)).with(2, new ItemStack(Items.TORCH, 6)).save(doll);
        stand.setHeld(doll); core.receive(1); DollTerminalSessions.open(player, core);
        start(core, player, to(world, at.east(200), false));
        h.runAfterDelay(10, () -> {
            try {
                h.assertTrue(stand.dollSeal() != null && stand.locked(), "outbound inventory is sealed before removal");
                world.setBlock(pos, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
                var drops = world.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                        new AABB(pos).inflate(3), itemEntity -> ItemStack.matches(itemEntity.getItem(), doll));
                h.assertValueEqual(drops.size(), 1, "stand removal publishes exactly one complete doll");
                h.assertTrue(DollInventory.load(drops.getFirst().getItem()).get(10).is(Items.EMERALD)
                        && DollInventory.load(drops.getFirst().getItem()).get(10).getCount() == 9
                        && DollInventory.load(drops.getFirst().getItem()).get(2).getCount() == 6,
                        "remote inventory components are checked in before the drop");
                h.runAfterDelay(5, () -> {
                    var after = world.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                            new AABB(pos).inflate(3), itemEntity -> ItemStack.matches(itemEntity.getItem(), doll));
                    h.assertValueEqual(after.size(), 1, "repeated invalidation does not duplicate the doll");
                    h.succeed();
                });
            } finally { cleanup(player); }
        });
    }

    private static void coldTarget(GameTestHelper h) {
        var world = h.getLevel(); var core = build(h, 3); var at = core.getBlockPos(); var player = actor(world, at);
        var stand = (RitualPedestalBlockEntity) world.getBlockEntity(DollTerminalSessions.logicalStands(core).getFirst());
        var doll = ModItems.DOLL.get().getDefaultInstance();
        DollInventory.EMPTY.with(9, new ItemStack(Items.DIAMOND_SWORD)).with(10, new ItemStack(Items.EMERALD, 11)).save(doll);
        stand.setHeld(doll); core.receive(1); DollTerminalSessions.open(player, core);
        BlockPos target = at.north(320).above(2);
        h.assertFalse(world.hasChunkAt(target), "far destination begins unloaded");
        UUID taskId = start(core, player, to(world, target, false));
        UUID workshopId = library(core).id();
        CompoundTag savedCore = core.saveWithFullMetadata(world.registryAccess());
        cleanup(player); // The accepted execution keeps its dispatcher UUID only for audit.
        h.runAfterDelay(40, () -> {
            try {
                world.removeBlockEntity(at); // Keep the structure block; detach the loaded BE as a core-unload boundary.
                h.assertTrue(world.getEntitiesOfClass(com.bitsson.gensokyou.entity.AliceDollEntity.class,
                        new AABB(at).inflate(48)).isEmpty(), "simulated mid-flight creates no remote projection");
                awaitColdArrival(h, world, at, target, core, savedCore, taskId, workshopId, stand, doll, 40);
            } catch (Throwable error) { Gensokyou.LOGGER.error("[DOLL-TEST] cold target setup", error); throw error; }
        });
    }

    private static boolean empty(DollInventory inventory) {
        for (int slot = 0; slot < DollInventory.SLOT_COUNT; slot++) if (!inventory.get(slot).isEmpty()) return false;
        return true;
    }

    private static void handoffs(GameTestHelper h) {
        var world = h.getLevel();
        var core = build(h, 3);
        var state = (DollWorkshopState) core.behaviorState();
        var stands = core.pedestalPositions().stream().limit(6).map(p -> (RitualPedestalBlockEntity) world.getBlockEntity(p)).toList();
        for (var p : stands) p.setHeld(DollRuntimeProbe.filledDoll());
        var stacks = stands.stream().map(p -> p.getHeld().copy()).toList();
        CompoundTag coreState = new CompoundTag(); state.save(coreState);
        var tag = DollJobLedger.get(world).save(new CompoundTag(), world.registryAccess());
        var w = tag.getCompound("Workshops").getCompound(state.library().id().toString());
        // Replay both independently persisted files before and after each seal/authority commit.
        for (int i = 0; i < stands.size(); i++) {
            var d = w.getList("Dolls", 10).getCompound(i);
            var p = stands.get(i);
            if (i < 4) {
                d.putString("Custody", List.of("CHECKOUT", "CHECKOUT", "REMOTE", "CHECKIN").get(i));
                d.put("Stack", stacks.get(i).save(world.registryAccess()));
                if (i >= 2) {
                    d.putString("Location", "HOME_PENDING");
                    var home = net.minecraft.world.phys.Vec3.atCenterOf(p.getBlockPos());
                    d.put("Trip", DollJourney.start(home, home, DollJourney.INITIAL).save());
                }
            }
            if (i > 0 && i < 5) p.sealDoll(state.library().id(), w.getLong("Epoch"), p.dollVersion(), stacks.get(i));
            p.loadWithComponents(p.saveWithFullMetadata(world.registryAccess()), world.registryAccess());
        }
        world.getDataStorage().set("gensokyou_doll_jobs", DollJobLedger.load(tag, world.registryAccess()));
        state.load(coreState); state.bindContext(core);
        for (var p : stands.subList(0, 4)) h.assertTrue(p.locked() && p.takeHeld().isEmpty(), "interrupted transfer has no extractable copy");
        h.runAfterDelay(6, () -> {
            for (int i = 0; i < stands.size(); i++) {
                var p = stands.get(i);
                h.assertTrue(ItemStack.matches(stacks.get(i), p.takeHeld()) && p.takeHeld().isEmpty(), "one exact eleven-slot check-in, phase " + i);
            }
            var p = stands.getFirst(); p.setHeld(stacks.getFirst().copy());
            p.sealDoll(state.library().id(), w.getLong("Epoch") + 1, p.dollVersion(), p.getHeld());
            state.load(coreState); state.bindContext(core);
            h.assertTrue(!state.available() && p.locked() && p.takeHeld().isEmpty() && ItemStack.matches(stacks.getFirst(), p.getHeld()),
                    "unconfirmed epoch freezes access without deleting inventory");
            h.succeed();
        });
    }

    private static void projection(GameTestHelper h) {
        var world = h.getLevel(); var core = build(h, 3); var at = core.getBlockPos();
        var player = actor(world, at);
        var p = (RitualPedestalBlockEntity) world.getBlockEntity(core.pedestalPositions().getFirst());
        p.setHeld(DollRuntimeProbe.filledDoll()); var stack = p.getHeld().copy();
        core.receive(7); DollTerminalSessions.open(player, core);
        var task = start(core, player, multiGraph(world.dimension().location(), at.above(26), at.above(30)));
        var stale = command(player, "stop", task, 1, "1", UUID.randomUUID());
        var state = (DollWorkshopState) core.behaviorState();
        var runtime = state.runtime();
        var bounds = new AABB(at).inflate(35);
        for (int y = 12; y <= 18; y++) for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++)
            world.setBlock(at.offset(x, y, z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
        // Embedded clients have no network peer to acknowledge the first chunk batch.
        for (int i = 2; i < 43; i += 4) h.runAfterDelay(i, () -> player.connection.chunkSender.onChunkBatchReceivedByClient(64));
        h.runAfterDelay(43, () -> {
            var dolls = world.getEntitiesOfClass(com.bitsson.gensokyou.entity.AliceDollEntity.class, bounds);
            h.assertValueEqual(dolls.size(), 1, "one visible projection");
            var doll = dolls.getFirst(); var id = doll.getUUID();
            h.assertTrue(doll.noPhysics && doll.getHealth() == doll.getMaxHealth() && !doll.shouldBeSaved()
                    && world.getBlockState(doll.blockPosition()).is(net.minecraft.world.level.block.Blocks.STONE), "inside wall without damage");
            doll.discard();
            h.runAfterDelay(3, () -> {
                try {
                    var rebuilt = world.getEntitiesOfClass(com.bitsson.gensokyou.entity.AliceDollEntity.class, bounds);
                    h.assertTrue(rebuilt.size() == 1 && rebuilt.getFirst().getUUID().equals(id) && rebuilt.getFirst() != doll, "one replacement with stable UUID");
                    world.setBlock(at, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
                    DollJobLedger.revoke(world, at);
                    DollTerminalSessions.command(player, stale);
                    h.assertTrue(viewer(player) == null && !runtime.active() && !DollFlights.hasActiveLease(world, id) && world.getEntity(id) == null,
                            "replaced core retires lease and viewer");
                    h.assertTrue(ItemStack.matches(stack, p.takeHeld()) && p.takeHeld().isEmpty(), "one returned item");
                    h.assertTrue(world.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, bounds,
                            entity -> ItemStack.matches(entity.getItem(), stack)).isEmpty(), "projections have no inventory drops");
                    var saved = new CompoundTag(); state.save(saved);
                    h.assertValueEqual(saved.getCompound("DollWorkshopState").getLong("RecoveredBalance"), 6L, "refund settled once");
                    h.succeed();
                } finally { cleanup(player); }
            });
        });
    }

    private static void rediscover(GameTestHelper h) {
        var level = h.getLevel(); var core = build(h, 3); var at = core.getBlockPos();
        var stand = (RitualPedestalBlockEntity) level.getBlockEntity(core.pedestalPositions().getFirst());
        stand.setHeld(DollRuntimeProbe.filledDoll()); core.receive(2);
        var owner = actor(level, at);
        DollTerminalSessions.open(owner, core);
        var task = start(core, owner, to(level, at.east(1024).above(30), false));
        for (int i = 2; i < 40; i += 4) h.runAfterDelay(i, () -> owner.connection.chunkSender.onChunkBatchReceivedByClient(64));
        h.runAfterDelay(40, () -> {
            var flights = level.getEntitiesOfClass(com.bitsson.gensokyou.entity.AliceDollEntity.class, new AABB(at).inflate(48));
            h.assertValueEqual(flights.size(), 1, "one projection in the simulated middle of a journey");
            var body = flights.getFirst(); var id = body.getUUID(); var position = body.position();
            var run = execution(core, 0);
            DollTerminalSessions.command(owner, command(owner, "pause", task, run.get("rev").getAsLong(), "1", UUID.randomUUID()));
            var paused = execution(core, 0);
            h.assertValueEqual(paused.get("status").getAsString(), "PAUSED", "dormant job");
            cleanup(owner);
            h.runAfterDelay(24, () -> {
                h.assertTrue(level.getEntity(id) == null && !DollFlights.hasActiveLease(level, id), "last observer left");
                var visitor = actor(level, at);
                for (int i = 2; i < 42; i += 4) h.runAfterDelay(i, () -> visitor.connection.chunkSender.onChunkBatchReceivedByClient(64));
                h.runAfterDelay(43, () -> {
                    var restored = level.getEntity(id);
                    h.assertTrue(restored instanceof com.bitsson.gensokyou.entity.AliceDollEntity doll && !doll.isFlightAnimating()
                            && position.equals(doll.position()) && body.appearance().equals(doll.appearance())
                            && body.threadAnchor().equals(doll.threadAnchor()), "new viewer sees the same stationary doll without a terminal");
                    h.assertValueEqual(execution(core, 0), paused, "watching did not resume or charge the job");
                    visitor.teleportTo(level.getServer().getLevel(net.minecraft.world.level.Level.NETHER), 0, 80, 0, 0, 0);
                    h.runAfterDelay(24, () -> {
                        try {
                            h.assertTrue(level.getEntity(id) == null && !DollFlights.hasActiveLease(level, id), "dimension change releases projection");
                            h.assertTrue(stand.locked() && core.getStored() == 1 && DollTickets.heldCount(library(core).id()) == 0,
                                    "paused custody, balance and tickets");
                            DollJobLedger.revoke(level, at);
                            h.succeed();
                        } finally { cleanup(visitor); }
                    });
                });
            });
        });
    }

    private static void uncertainPublication(GameTestHelper h) {
        var world = h.getLevel(); var core = build(h, 3); var at = core.getBlockPos(); var player = actor(world, at);
        var p = (RitualPedestalBlockEntity) world.getBlockEntity(core.pedestalPositions().getFirst());
        p.setHeld(DollRuntimeProbe.filledDoll()); var original = p.getHeld().copy();
        core.receive(4); DollTerminalSessions.open(player, core);
        start(core, player, multiGraph(world.dimension().location(), at.east(100), at.east(200)));
        var state = (DollWorkshopState) core.behaviorState();
        h.runAfterDelay(8, () -> {
            try {
                try { RitualMigration.pack(player, core, step -> { if (step.equals("pack_drops_spawned")) throw new IllegalStateException("after publication"); }); }
                catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "after publication", "injected failure"); }
                var record = MigrationLedger.get(world).records().stream().filter(r -> r.stage() == MigrationLedger.Stage.FROZEN
                        && r.data().getLong("Source") == at.asLong()).findFirst().orElseThrow();
                h.assertTrue(!state.available() && record.data().contains("DollBefore"), "ambiguous publication retains frozen inventory journal");
                RitualMigration.use(player, at, record.token());
                h.assertValueEqual(world.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(at).inflate(4),
                        item -> ItemStack.matches(original, item.getItem())).size(), 1, "frozen voucher cannot publish twice");
                h.succeed();
            } finally { cleanup(player); }
        });
    }

    private static void owners(GameTestHelper h) {
        var world = h.getLevel();
        var at = h.absolutePos(new BlockPos(24, 12, 40));
        var a = build(world, at, 3, Direction.NORTH);
        var b = build(world, at.east(32), 3, Direction.NORTH);
        var target = at.offset(16, 5, 320);
        var chunk = new net.minecraft.world.level.ChunkPos(target);
        var vault = com.bitsson.gensokyou.ritual.behavior.WujinzangTickets.CONTROLLER;
        var owner = at.above(45);
        var actorA = actor(world, at); var actorB = actor(world, b.getBlockPos());
        for (var core : List.of(a, b)) {
            var player = core == a ? actorA : actorB;
            for (var pos : core.pedestalPositions().subList(0, 2)) ((RitualPedestalBlockEntity) world.getBlockEntity(pos)).setHeld(DollRuntimeProbe.filledDoll());
            core.receive(2); DollTerminalSessions.open(player, core);
            start(core, player, to(world, target, false)); start(core, player, to(world, target, false));
        }
        var idA = library(a).id(); var idB = library(b).id();
        h.assertFalse(world.hasChunkAt(target), "shared target must start cold");
        h.succeedWhen(() -> {
            h.assertTrue(DollTickets.heldCount(idA) == 2 && DollTickets.heldCount(idB) == 2, "two shared demands per workshop");
            var data = world.getDataStorage().get(net.minecraft.world.level.ForcedChunksSavedData.factory(), "chunks");
            h.assertTrue(data != null && data.getEntityForcedChunks().getTickingChunks().values().stream().filter(set -> set.contains(chunk.toLong())).count() == 2,
                    "one ticking ticket per owner");
            try {
                world.setChunkForced(chunk.x, chunk.z, true);
                vault.forceChunk(world, owner, chunk.x, chunk.z, true, true);
                DollTerminalSessions.open(actorA, a);
                DollTerminalSessions.command(actorA, command(actorA, "pause", library(a).definitions().getFirst().id(),
                        execution(a, 0).get("rev").getAsLong(), "1", UUID.randomUUID()));
                if (DollTickets.heldCount(idA) != 1 || DollTickets.heldCount(idB) != 2) throw new IllegalStateException("pause removed a sibling demand");
                DollTerminalSessions.command(actorA, command(actorA, "pause_all", DollWorkshopSubmitPayload.NONE,
                        DollTerminalSessions.summary(a).get("runRevision").getAsLong(), "1", UUID.randomUUID()));
                if (DollTickets.heldCount(idA) != 0 || DollTickets.heldCount(idB) != 2) throw new IllegalStateException("pause_all crossed owners");
                DollJobLedger.revoke(world, b.getBlockPos());
                if (DollTickets.heldCount(idB) != 0 || data.getEntityForcedChunks().getTickingChunks().values().stream().anyMatch(set -> set.contains(chunk.toLong()))
                        || !world.getForcedChunks().contains(chunk.toLong()) || vault.forceChunk(world, owner, chunk.x, chunk.z, true, true))
                    throw new IllegalStateException("release disturbed /forceload or vault ownership");
            } finally {
                // Both paused dolls would otherwise be rediscovered inside the next batch's wall fixture.
                DollJobLedger.revoke(world, a.getBlockPos());
                vault.forceChunk(world, owner, chunk.x, chunk.z, false, true);
                world.setChunkForced(chunk.x, chunk.z, false);
                cleanup(actorA, actorB);
            }
        });
    }

    private static void multiNodeFlight(GameTestHelper h, int tier) {
        var world = h.getLevel(); var core = build(h, tier); var at = core.getBlockPos(); var player = actor(world, at);
        try {
            var stands = DollTerminalSessions.logicalStands(core);
            BlockPos standPos = stands.getLast();
            ((RitualPedestalBlockEntity) world.getBlockEntity(standPos)).setHeld(ModItems.DOLL.get().getDefaultInstance());
            core.receive(2);
            DollTerminalSessions.open(player, core);
            BlockPos first = at.east(50).above(10), second = at.east(60).above(12);
            for (int y = at.getY() + 2; y <= at.getY() + 16; y++)
                for (int z = -10; z <= 10; z++)
                    world.setBlock(at.offset(30, y - at.getY(), z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
            start(core, player, multiGraph(world.dimension().location(), first, second));
            h.runAfterDelay(280, () -> {
                try {
                    var task = DollTerminalSessions.summary(core).getAsJsonArray("tasks").get(0).getAsJsonObject();
                    h.assertValueEqual(task.get("status").getAsString(), "COMPLETED", "T" + tier + " multi-node job passes through solid blocks");
                    h.assertValueEqual(task.get("step").getAsInt(), 2, "both connected movement nodes execute in order");
                    h.assertValueEqual(task.get("spent").getAsLong(), 2L, "each movement node is charged once");
                    h.assertValueEqual(task.get("rounds").getAsLong(), 1L, "one-shot job has one completed round");
                    var standView = DollTerminalSessions.summary(core).getAsJsonArray("stands").get(stands.indexOf(standPos)).getAsJsonObject();
                    h.assertTrue(!standView.get("busy").getAsBoolean() && standView.get("location").getAsString().equals("RETURNING"),
                            "job releases its assignment as soon as its final node arrives");
                    h.succeed();
                } finally { cleanup(player); }
            });
        } catch (Throwable error) { cleanup(player); throw error; }
    }

    private static String multiGraph(ResourceLocation dimension, BlockPos first, BlockPos second) {
        JsonObject root = JsonParser.parseString(DollTaskGraph.blank()).getAsJsonObject();
        root.addProperty("name", "Two-stop flight"); root.addProperty("mode", "once");
        JsonArray nodes = root.getAsJsonArray("nodes");
        JsonObject a = new JsonObject(); a.addProperty("id", "move_a"); a.addProperty("kind", "move");
        a.addProperty("x", 120); a.addProperty("y", 40);
        JsonObject aFields = new JsonObject(); aFields.add("target", new DollWorldTarget(dimension, first, null).json()); a.add("values", aFields);
        JsonObject b = new JsonObject(); b.addProperty("id", "move_b"); b.addProperty("kind", "move");
        b.addProperty("x", 240); b.addProperty("y", 40);
        JsonObject bFields = new JsonObject(); bFields.add("target", new DollWorldTarget(dimension, second, null).json()); b.add("values", bFields);
        nodes.add(a); nodes.add(b);
        JsonArray edges = root.getAsJsonArray("edges");
        addFlow(edges, "e0", "start", "move_a"); addFlow(edges, "e1", "move_a", "move_b");
        addFlow(edges, "e2", "move_b", "end");
        return root.toString();
    }

    private static void addFlow(JsonArray edges, String id, String from, String to) {
        JsonObject edge = new JsonObject(); edge.addProperty("id", id); edge.addProperty("type", "flow");
        JsonArray source = new JsonArray(); source.add(from); source.add("next");
        JsonArray target = new JsonArray(); target.add(to); target.add("in");
        edge.add("from", source); edge.add("to", target); edges.add(edge);
    }

    private static void awaitColdArrival(GameTestHelper h, ServerLevel world, BlockPos at, BlockPos target,
                                        RitualCoreBlockEntity core, CompoundTag savedCore, UUID taskId,
                                        UUID workshopId, RitualPedestalBlockEntity stand, ItemStack doll, int elapsed) {
        var task = execution(core, 0);
        if (task.get("status").getAsString().equals("COMPLETED")
                && DollTerminalSessions.summary(core).getAsJsonArray("stands").get(0).getAsJsonObject()
                .get("location").getAsString().equals("HOME_PENDING")) {
            h.assertValueEqual(DollTickets.heldCount(workshopId), 0, "arrival releases the target chunk demand");
            h.assertValueEqual(DollTickets.queuedCount(workshopId), 0, "arrival leaves no queued chunk demand");
            var restored = (RitualCoreBlockEntity) net.minecraft.world.level.block.entity.BlockEntity.loadStatic(
                    at, world.getBlockState(at), savedCore, world.registryAccess());
            h.assertTrue(restored != null, "saved core BE reconstructs");
            world.setBlockEntity(restored);
            for (int i = 0; i < 20; i++) RitualCoreBlockEntity.serverTick(world, at, restored.getBlockState(), restored);
            h.runAfterDelay(3, () -> {
                try {
                    var standPos = stand.getBlockPos();
                    var loadedStand = (RitualPedestalBlockEntity) world.getBlockEntity(standPos);
                    h.assertTrue(ItemStack.matches(doll, DollJobLedger.contents(loadedStand)), "home reconciliation restores the exact eleven-slot doll");
                    h.assertTrue(!loadedStand.locked() && loadedStand.dollSeal() == null, "check-in opens the original stand");
                    h.assertValueEqual(execution(restored, 0).get("status").getAsString(), "COMPLETED", "core reload does not replay the completed execution");
                    h.succeed();
                } catch (Throwable error) { Gensokyou.LOGGER.error("[DOLL-TEST] cold target reconciliation", error); throw error; }
            });
            return;
        }
        if (elapsed >= 1700) {
            h.fail("cold target did not complete and return: " + task);
            return;
        }
        h.runAfterDelay(20, () -> awaitColdArrival(h, world, at, target, core, savedCore, taskId, workshopId, stand, doll, elapsed + 20));
    }

    private static void migration(GameTestHelper h) {
        var world = h.getLevel(); var core = build(h, 3); var at = core.getBlockPos(); var player = actor(world, at);
        var stand = (RitualPedestalBlockEntity) world.getBlockEntity(core.pedestalPositions().getFirst());
        var doll = ModItems.DOLL.get().getDefaultInstance();
        DollInventory.EMPTY.with(7, new ItemStack(Items.EMERALD, 26)).save(doll);
        stand.setHeld(doll); core.receive(20); DollTerminalSessions.open(player, core);
        UUID id = start(core, player, to(world, at.east(100_000), false));
        h.runAfterDelay(20, () -> {
            try {
                DollTerminalSessions.command(player, command(player, "pause", id, execution(core, 0).get("rev").getAsLong(), "1", UUID.randomUUID()));
                var before = ((DollWorkshopState) core.behaviorState()).migrationSnapshot();
                h.assertTrue(RitualMigration.packingPlan(player, core).getBoolean("Risk"), "paused remote work requires confirmation");
                h.assertValueEqual(((DollWorkshopState) core.behaviorState()).migrationSnapshot(), before, "preview is pure");
                try { RitualMigration.pack(player, core, phase -> { if (phase.equals("source_removed")) throw new IllegalStateException("rollback"); }); }
                catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "rollback", "injected rollback"); }
                var restored = (RitualCoreBlockEntity) world.getBlockEntity(at);
                RitualCoreBlockEntity.serverTick(world, at, restored.getBlockState(), restored);
                h.assertValueEqual(((DollWorkshopState) restored.behaviorState()).migrationSnapshot(), before, "exact active job restored");
                var token = RitualMigration.pack(player, restored, phase -> {});
                var data = MigrationLedger.get(world).record(token.id()).data();
                var config = data.getCompound("Cells").getCompound("0").getCompound("Config");
                h.assertValueEqual(config.getLong("StoredSpiritPower"), 19L, "settled cache");
                h.assertValueEqual(config.getCompound("Behavior").getCompound("History").getList("Jobs", 10).getCompound(0).getString("Status"), "INTERRUPTED", "no replay");
                h.assertValueEqual(world.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(at).inflate(4),
                        item -> ItemStack.matches(item.getItem(), doll)).size(), 1, "exactly one drop after rollback and commit");
                h.succeed();
            } finally { cleanup(player); }
        });
    }

    private static void shared(GameTestHelper h) {
        var core = build(h, 3); var a = actor(h.getLevel(), core.getBlockPos()); var b = actor(h.getLevel(), core.getBlockPos());
        try {
            h.assertTrue(DollTerminalSessions.open(a, core) && DollTerminalSessions.open(b, core), "two viewers have independent leases");
            h.assertTrue(a.containerMenu == a.inventoryMenu && b.containerMenu == b.inventoryMenu, "viewers do not need the traditional menu");
            String graph = graph(h.getLevel().dimension().location()); UUID save = UUID.randomUUID();
            DollTerminalSessions.command(a, command(a, "save", DollWorkshopSubmitPayload.NONE, 0, graph, save));
            h.assertValueEqual(receipt(a, save).code(), "saved", "first shared draft accepted");
            UUID conflict = UUID.randomUUID(); DollTerminalSessions.command(b, command(b, "save", DollWorkshopSubmitPayload.NONE, 0, DollTaskGraph.blank(), conflict));
            h.assertValueEqual(receipt(b, conflict).code(), "conflict", "stale editor receives conflict");
            h.assertValueEqual(library(core).draft(), graph, "confirmed draft retained");
            UUID create = UUID.randomUUID(); var packet = command(a, "create", DollWorkshopSubmitPayload.NONE, library(core).revision(), graph, create);
            DollTerminalSessions.command(a, packet); DollTerminalSessions.command(a, packet);
            h.assertValueEqual(library(core).definitions().size(), 1, "duplicate create returns one definition");
            UUID task = library(core).definitions().getFirst().id();
            CompoundTag saved = new CompoundTag(); ((DollWorkshopState) core.behaviorState()).save(saved);
            ((DollWorkshopState) core.behaviorState()).load(saved);
            DollTerminalSessions.open(a, core);
            DollTerminalSessions.command(a, command(a, "create", DollWorkshopSubmitPayload.NONE, 0, graph, create));
            h.assertValueEqual(library(core).definitions().getFirst().id(), task, "persistent create identity survives new lease and reload");
            h.assertValueEqual(library(core).definitions().size(), 1, "reload retry is idempotent");
            DollTerminalSessions.open(b, core);
            var edit = manage(a, "update", task, 1, 0, graph.replace("World target", "New route"));
            var concurrent = manage(b, "update", task, 1, 0, graph);
            DollTerminalSessions.command(a, edit); DollTerminalSessions.command(a, edit);
            DollTerminalSessions.command(b, concurrent);
            h.assertValueEqual(receipt(a, edit.request()).code(), "updated", "one replacement");
            h.assertValueEqual(receipt(b, concurrent.request()).code(), "conflict", "reject concurrent update");
            var stale = manage(b, "delete", task, 2, 0, "");
            DollTerminalSessions.command(a, command(a, "start", task, 0, "2", UUID.randomUUID()));
            DollTerminalSessions.command(a, command(a, "stop", task, 1, "2", UUID.randomUUID()));
            DollTerminalSessions.command(b, stale);
            h.assertValueEqual(receipt(b, stale.request()).code(), "conflict", "start then stop invalidates confirmation");
            DollTerminalSessions.command(b, manage(b, "update", task, 2, 2, graph));
            var summary = execution(core, 0);
            h.assertTrue(summary.get("version").getAsInt() == 3 && summary.get("runVersion").getAsInt() == 2
                    && summary.get("lastStatus").getAsString().equals("STOPPED") && summary.get("status").getAsString().equals("UNSTARTED"), "two versions");
            var delete = manage(b, "delete", task, 3, 2, "");
            DollTerminalSessions.command(b, delete); DollTerminalSessions.command(b, delete);
            h.assertTrue(library(core).definitions().isEmpty() && library(core).draft().equals(graph), "delete preserves draft");
            h.succeed();
        } finally { cleanup(a, b); }
    }
    private static DollWorkshopSubmitPayload manage(ServerPlayer player, String operation, UUID task, int version, long rev, String graph) {
        var p = command(player, operation, task, rev, graph, UUID.randomUUID());
        return new DollWorkshopSubmitPayload(p.session(), p.workshop(), p.request(), operation, task, rev, graph, version);
    }

    private static void access(GameTestHelper h) {
        var core = build(h, 3); var player = actor(h.getLevel(), core.getBlockPos());
        try {
            DollTerminalSessions.open(player, core); var old = command(player, "create", DollWorkshopSubmitPayload.NONE, 0, graph(h.getLevel().dimension().location()), UUID.randomUUID());
            player.getAbilities().mayBuild = false; DollTerminalSessions.command(player, old);
            h.assertTrue(library(core).definitions().isEmpty() && viewer(player) == null, "permission loss revokes the lease and refuses write");
            player.getAbilities().mayBuild = true; DollTerminalSessions.open(player, core);
            var far = command(player, "save", DollWorkshopSubmitPayload.NONE, 0, DollTaskGraph.blank(), UUID.randomUUID());
            player.setPos(core.getBlockPos().getX() + 30, core.getBlockPos().getY(), core.getBlockPos().getZ()); DollTerminalSessions.command(player, far);
            h.assertTrue(viewer(player) == null, "distance loss revokes viewing");
            player.setPos(core.getBlockPos().getX() + .5, core.getBlockPos().getY() + 1, core.getBlockPos().getZ() + 2);
            DollTerminalSessions.open(player, core); var stale = command(player, "create", DollWorkshopSubmitPayload.NONE, 0, graph(h.getLevel().dimension().location()), UUID.randomUUID());
            ((DollWorkshopState) core.behaviorState()).clear(); DollTerminalSessions.command(player, stale);
            h.assertTrue(library(core).definitions().isEmpty() && viewer(player) == null, "same-position replacement instance rejects old request");
            h.assertFalse(DollTerminalSessions.accessible(player, core.getBlockPos(), ResourceLocation.parse("minecraft:the_nether")), "dimension mismatch refuses access");
            DollTerminalSessions.open(player, core); Object lease = viewer(player);
            try { var heartbeat = lease.getClass().getDeclaredField("heartbeat"); heartbeat.setAccessible(true); heartbeat.setLong(lease, h.getLevel().getGameTime() - 101); }
            catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
            DollTerminalSessions.command(player, command(player, "create", DollWorkshopSubmitPayload.NONE, 0, graph(h.getLevel().dimension().location()), UUID.randomUUID()));
            h.assertTrue(viewer(player) == null && library(core).definitions().isEmpty(), "expired heartbeat cannot be revived by a write");
            h.succeed();
        } finally { cleanup(player); }
    }
    private static void details(GameTestHelper h) {
        var core = build(h, 3); var player = actor(h.getLevel(), core.getBlockPos());
        try {
            var stand = (RitualPedestalBlockEntity) h.getLevel().getBlockEntity(DollTerminalSessions.logicalStands(core).get(3));
            var doll = ModItems.DOLL.get().getDefaultInstance(); var sword = new ItemStack(Items.DIAMOND_SWORD);
            sword.set(DataComponents.CUSTOM_NAME, Component.literal("actual component sword"));
            DollInventory.EMPTY.with(9, sword).with(10, new ItemStack(Items.TORCH, 7)).with(0, new ItemStack(Items.DIAMOND, 17)).save(doll); stand.setHeld(doll);
            var before = stand.getHeld().copy(); core.receive(123456); long stored = core.getStored();
            BlockPos far = new BlockPos(20_000_000, 64, -30); boolean loadedBefore = h.getLevel().hasChunkAt(far);
            DollTerminalSessions.open(player, core); UUID request = UUID.randomUUID();
            DollTerminalSessions.command(player, command(player, "create", DollWorkshopSubmitPayload.NONE, 0, graph(h.getLevel().dimension().location()), request));
            UUID id = library(core).definitions().getFirst().id();
            for (String operation : List.of("start", "continue", "retry")) {
                UUID rejected = UUID.randomUUID(); DollTerminalSessions.command(player, command(player, operation, id, library(core).revision(), "", rejected));
                h.assertValueEqual(receipt(player, rejected).code(), "conflict", "unversioned execution request rejected");
            }
            h.assertTrue(((DollWorkshopState) core.behaviorState()).tasks().isEmpty(), "no execution frame created");
            h.assertFalse(stand.isDollWorking(), "no doll lease assigned"); h.assertValueEqual(core.getStored(), stored, "spirit unchanged");
            h.assertValueEqual(h.getLevel().hasChunkAt(far), loadedBefore, "target chunk has not been loaded");
            h.assertTrue(h.getLevel().getEntitiesOfClass(com.bitsson.gensokyou.entity.AliceDollEntity.class, new AABB(core.getBlockPos()).inflate(20)).isEmpty(), "no projection created");
            DollTerminalSessions.command(player, command(player, "doll", DollItem.uuid(doll), 0, "3", UUID.randomUUID()));
            h.assertTrue(ItemStack.matches(before, stand.getHeld()), "inventory details are read-only");
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
            try {
                var payload = new DollWorkshopStatePayload(h.getLevel().dimension().location(), core.getBlockPos(), library(core).id(), UUID.randomUUID(), 1, "doll", UUID.randomUUID(), "", "{}", doll);
                DollWorkshopStatePayload.STREAM_CODEC.encode(buf, payload); var decoded = DollWorkshopStatePayload.STREAM_CODEC.decode(buf);
                h.assertTrue(ItemStack.matches(before, decoded.doll()), "all eleven component slots survive the detail protocol");
            } finally { buf.release(); }
            h.succeed();
        } finally { cleanup(player); }
    }
    private static void slots(GameTestHelper h, int tier) {
        var core = build(h, tier); var positions = DollTerminalSessions.logicalStands(core);
        int expected = tier == 3 ? 16 : tier == 4 ? 32 : 64;
        h.assertValueEqual(positions.size(), expected, "layout capacity");
        var handler = new com.bitsson.gensokyou.block.entity.RitualCorePedestalHandler(core);
        var sample = ModItems.DOLL.get().catalogueSample();
        var stone = new ItemStack(Items.STONE, 3);
        h.assertTrue(!handler.isItemValid(1, stone) && handler.insertItem(1, stone, false) == stone, "only dolls accepted");
        h.assertTrue(handler.insertItem(1, sample, true).isEmpty() && !sample.has(ModDataComponents.DOLL_IDENTITY.get())
                && handler.getStackInSlot(1).isEmpty(), "simulation keeps catalogue unbound");
        var source = ModItems.DOLL.get().getDefaultInstance();
        DollInventory.EMPTY.with(10, new ItemStack(Items.TORCH, 7)).save(source);
        var player = actor(h.getLevel(), core.getBlockPos());
        try {
            for (int i = 4; i < 7; i++) com.bitsson.gensokyou.block.RitualPedestalBlock.handleInteraction(h.getLevel(), positions.get(i), player, source);
            Set<UUID> ids = new HashSet<>();
            for (int i = 4; i < 7; i++) {
                var copy = handler.getStackInSlot(i);
                h.assertTrue(!copy.isEmpty() && ids.add(DollItem.uuid(copy)) && !DollItem.uuid(source).equals(DollItem.uuid(copy))
                        && DollItem.appearanceSeed(source) == DollItem.appearanceSeed(copy) && DollItem.getSlot(copy, 10).isEmpty(), "independent creative copy");
                h.assertTrue(!handler.insertItem(2, copy, false).isEmpty(), "duplicate ID refused");
                handler.extractItem(i, 1, false);
            }
            h.assertValueEqual(DollItem.getSlot(source, 10).getCount(), 7, "creative source preserved");
        } finally { cleanup(player); }
        for (int slot : new int[]{0, 3, expected - 1}) ((RitualPedestalBlockEntity) h.getLevel().getBlockEntity(positions.get(slot))).setHeld(ModItems.DOLL.get().getDefaultInstance());
        for (int i = 0; i < 64; i++) library(core).create(UUID.randomUUID(), library(core).revision(), graph(h.getLevel().dimension().location()), d -> true);
        var summary = DollTerminalSessions.summary(core); var stands = summary.getAsJsonArray("stands");
        for (int slot = 0; slot < expected; slot++) h.assertValueEqual(stands.get(slot).getAsJsonObject().has("id"), slot == 0 || slot == 3 || slot == expected - 1, "authored slot identity including holes");
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            DollWorkshopStatePayload.STREAM_CODEC.encode(buf, new DollWorkshopStatePayload(h.getLevel().dimension().location(), core.getBlockPos(), library(core).id(), UUID.randomUUID(), 1,
                    "open", UUID.randomUUID(), "", summary.toString(), ItemStack.EMPTY));
            h.assertTrue(buf.readableBytes() < DollWorkshopStatePayload.MAX_PACKET_BYTES, "64-task and 64-stand summary stays in budget");
        } finally { buf.release(); }
        h.succeed();
    }
    private static void upgrade(GameTestHelper h, int finalTier) {
        var core = build(h, 3); var world = h.getLevel(); var at = core.getBlockPos(); var player = actor(world, at);
        try {
            String source = graph(world.dimension().location()); library(core).saveDraft(0, source, d -> true); library(core).create(UUID.randomUUID(), 1, source, d -> true);
            var second = JsonParser.parseString(source).getAsJsonObject(); second.addProperty("name", "Second world target"); second.addProperty("mode", "once");
            second.getAsJsonArray("nodes").get(2).getAsJsonObject().getAsJsonObject("values").getAsJsonObject("target").addProperty("x", 120);
            library(core).create(UUID.randomUUID(), library(core).revision(), second.toString(), d -> true);
            core.receive(5000); long stored = core.getStored();
            CompoundTag before = library(core).save();
            RitualMigration.packingPlan(player, core); h.assertValueEqual(library(core).save(), before, "packing preview is pure");
            try { RitualMigration.pack(player, core, phase -> { if (phase.equals("source_removed")) throw new IllegalStateException("rollback"); }); }
            catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "rollback", "injected packing rollback"); }
            core = (RitualCoreBlockEntity) world.getBlockEntity(at);
            for (int i = 0; i < 20; i++) RitualCoreBlockEntity.serverTick(world, at, core.getBlockState(), core);
            h.assertValueEqual(library(core).save(), before, "packing rollback retains the exact library");
            var token = RitualMigration.pack(player, core, phase -> {}); var record = MigrationLedger.get(world).record(token.id());
            CompoundTag ledgerBefore = record.data().copy();
            ItemStack carried = RitualMigration.voucher(token);
            carried.set(DataComponents.CUSTOM_NAME, Component.literal("durable doll workshop"));
            BlockPos benchPos = at.offset(20, 0, 0);
            world.setBlock(benchPos, ModBlocks.RITUAL_CRAFTING_WORKBENCH.get().defaultBlockState(), 3);
            player.setPos(benchPos.getX() + .5, benchPos.getY() + 1, benchPos.getZ() + 2);
            var menu = new RitualCraftingWorkbenchMenu(34, player.getInventory(), benchPos); player.containerMenu = menu;
            RitualWorkbenchRecipe lastRecipe = null;
            for (int tier = 4; tier <= finalTier; tier++) {
                var target = ModelRitualLayout.forPattern(Gensokyou.id("doll_orchestration_circle"), tier).orElseThrow();
                var holder = menu.recipes().stream().filter(value -> value.id().equals(target.id())).findFirst().orElseThrow();
                var recipe = holder.value(); lastRecipe = recipe;
                h.assertTrue(menu.act(player, holder.id(), RitualCraftingWorkbenchMenu.SELECT), "select production doll upgrade in the real menu");
                for (int material = 0; material < recipe.materials().size(); material++) {
                    ItemStack stack = material == 0 ? carried.copy() : recipe.materials().get(material).getItems()[0].copyWithCount(recipe.cells(material).size());
                    player.getInventory().setItem(material, stack);
                    h.assertTrue(menu.act(player, holder.id(), material), "production recipe fills the whole material group");
                }
                ItemStack preview = menu.previewOutput();
                h.assertValueEqual(preview.get(ModDataComponents.RITUAL_MIGRATION.get()), token, "preview keeps the original credential");
                h.assertValueEqual(record.data(), ledgerBefore, "upgrade preview does not change the task ledger");
                menu.inventory().setStackInSlot(81, new ItemStack(Items.DIRT));
                var inputs = WorkbenchTransactions.copy(menu.inputs());
                h.assertFalse(menu.act(player, holder.id(), RitualCraftingWorkbenchMenu.CRAFT), "occupied output rejects upgrade");
                for (int n = 0; n < 81; n++) h.assertTrue(ItemStack.matches(inputs.get(n), menu.inventory().getStackInSlot(n)), "rejected craft keeps every input");
                int requiredSlot = recipe.cells(1).getFirst().slot(); ItemStack missing = menu.inventory().getStackInSlot(requiredSlot).copy();
                menu.inventory().setStackInSlot(81, ItemStack.EMPTY); menu.inventory().setStackInSlot(requiredSlot, ItemStack.EMPTY);
                h.assertFalse(menu.act(player, holder.id(), RitualCraftingWorkbenchMenu.CRAFT), "missing ingredient rejects upgrade");
                h.assertTrue(ItemStack.matches(carried, menu.inventory().getStackInSlot(40)), "invalid input keeps the full credential");
                menu.inventory().setStackInSlot(requiredSlot, missing);
                h.assertTrue(menu.act(player, holder.id(), RitualCraftingWorkbenchMenu.CRAFT), "production menu commits the upgrade");
                carried = menu.inventory().getStackInSlot(81).copy(); menu.inventory().setStackInSlot(81, ItemStack.EMPTY);
                h.assertValueEqual(carried.get(ModDataComponents.RITUAL_MIGRATION.get()), token, "same credential across T3-T4-T5");
                h.assertValueEqual(carried.get(ModDataComponents.MODEL_RITUAL_LAYOUT.get()), target.id(), "recipe selects the new layout");
                h.assertValueEqual(carried.getHoverName().getString(), "durable doll workshop", "custom components survive both upgrades");
                h.assertValueEqual(record.data(), ledgerBefore, "crafting keeps one authoritative task ledger");
                h.assertValueEqual(RitualCoreUpgrade.configuration(record, target.id()).getCompound("Cells").getCompound("0").getCompound("Config").getCompound("Behavior").getCompound("Library"), before, "upgrade preserves task contents");
            }
            player.doCloseContainer();
            player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
            world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), 2 | 16 | 32);
            var packed = (PackedRitualBlockEntity) world.getBlockEntity(at); packed.setToken(token, carried.get(ModDataComponents.MODEL_RITUAL_LAYOUT.get()));
            packed.setComponents(carried.getComponents());
            var target = carried.get(ModDataComponents.MODEL_RITUAL_LAYOUT.get());
            var targets = RitualMigration.expansionPlan(world, at, record, target); targets.keySet().forEach(world::getChunkAt);
            try { RitualMigration.expand(player, at, record, targets, List.of(), phase -> { if (phase.equals("target_written")) throw new IllegalStateException("rollback"); }, target); }
            catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "rollback", "injected expansion rollback"); }
            h.assertValueEqual(record.stage(), MigrationLedger.Stage.SEALED, "failed expansion leaves one retryable credential");
            RitualMigration.expand(player, at, record, RitualMigration.expansionPlan(world, at, record, target), List.of(), phase -> {}, target);
            var restored = (RitualCoreBlockEntity) world.getBlockEntity(at);
            h.assertValueEqual(library(restored).save(), before, "full library identical after chained upgrade and rollback");
            h.assertFalse(restored.isEnabled(), "expanded ritual stopped"); h.assertValueEqual(DollTerminalSessions.logicalStands(restored).size(), finalTier == 4 ? 32 : 64, "upgraded layout capacity");
            h.assertValueEqual(restored.getStored(), stored, "upgrading does not spend the original spirit cache");
            h.assertTrue(((DollWorkshopState) restored.behaviorState()).tasks().isEmpty(), "upgrading leaves placeholder tasks unstarted");
            h.assertValueEqual(DollTerminalSessions.summary(restored).getAsJsonArray("stands").asList().stream().filter(value -> value.getAsJsonObject().has("id")).count(), 0L, "new stands have no generated dolls");
            h.assertFalse(RitualCoreUpgrade.available(world, carried), "spent duplicate credential is invalid");
            var duplicate = RitualWorkbenchRecipeTestSupport.filled(lastRecipe);
            ItemStack stalePredecessor = carried.copy(); stalePredecessor.remove(ModDataComponents.MODEL_RITUAL_LAYOUT.get());
            if (finalTier == 5) stalePredecessor.set(ModDataComponents.MODEL_RITUAL_LAYOUT.get(), ModelRitualLayout.forPattern(Gensokyou.id("doll_orchestration_circle"), 4).orElseThrow().id());
            duplicate.setStackInSlot(40, stalePredecessor);
            h.assertFalse(lastRecipe.matches(duplicate, world), "settled duplicate credential cannot be crafted again"); h.succeed();
        } finally { cleanup(player); }
    }

    private static void highStone(GameTestHelper h, int tier) {
        var world = h.getLevel(); BlockPos at = h.absolutePos(new BlockPos(40, 12, 40));
        var layout = ZaohuaModelGameTests.layout(tier - 1);
        ModelRitualFrameworkGameTests.loadNeighborFixtures(world, at);
        for (var entry : layout.targets(at).entrySet()) { world.getChunkAt(entry.getKey()); world.setBlock(entry.getKey(), entry.getValue(), 2 | 16 | 32); }
        ModelRitualAssembly.bind(world, at, layout);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at);
        for (int i = 0; i < 20; i++) RitualCoreBlockEntity.serverTick(world, at, core.getBlockState(), core);
        var recipe = com.bitsson.gensokyou.ritual.RitualRecipeLoader.forPattern(com.bitsson.gensokyou.ritual.RitualBehaviors.ZAOHUA).stream()
                .filter(value -> value.id().getPath().equals("zaohua_stone_t" + tier)).findFirst().orElseThrow();
        h.assertValueEqual(recipe.totalCount(), core.pedestalPositions().size(), "stone recipe fits the preceding creation layout exactly");
        ZaohuaModelGameTests.ingredients(world, core, recipe);
        ItemStack battery = new ItemStack(ModItems.SPIRIT_CORES.getLast().get());
        SpiritCoreItem.receive(battery, recipe.spCost() + 77L); core.setBatteryStack(battery);
        h.assertTrue(com.bitsson.gensokyou.ritual.behavior.ZaohuaCraftingService.trigger(world, at,
                com.bitsson.gensokyou.ritual.behavior.ZaohuaCraftingService.TriggerSource.UI_BUTTON, null), "production stone recipe starts");
        var session = (com.bitsson.gensokyou.ritual.CraftSession) core.behaviorState();
        h.assertValueEqual(session.recipeId(), recipe.id(), "full inputs select the intended high stone");
        h.assertValueEqual(SpiritCoreItem.getStored(core.batteryStack()), 77L, "stone production pays its exact spirit cost");
        for (int i = 0; i < com.bitsson.gensokyou.config.GensokyouServerConfig.ZAOHUA_CRAFT_DURATION_TICKS.get(); i++)
            RitualCoreBlockEntity.serverTick(world, at, core.getBlockState(), core);
        int result = world.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(at).inflate(16)).stream()
                .filter(value -> value.getItem().is(recipe.result().item())).mapToInt(value -> value.getItem().getCount()).sum();
        h.assertValueEqual(result, 4, "production creates four high stones once");
        h.assertTrue(core.pedestalPositions().stream().allMatch(pos -> ((RitualPedestalBlockEntity) world.getBlockEntity(pos)).getHeld().isEmpty()), "each ingredient is consumed once");
        h.succeed();
    }
    private static void crossDimension(GameTestHelper h) {
        var core = build(h, 3); var player = actor(h.getLevel(), core.getBlockPos());
        ServerPlayer targetPlayer = null;
        try {
            var lib = library(core); lib.saveDraft(0, graph(h.getLevel().dimension().location()), d -> true);
            lib.create(UUID.randomUUID(), 1, lib.draft(), d -> true); var before = lib.save();
            var token = RitualMigration.pack(player, core, phase -> {}); var record = MigrationLedger.get(h.getLevel()).record(token.id());
            var destination = h.getLevel().getServer().getLevel(net.minecraft.world.level.Level.END);
            BlockPos at = new BlockPos(core.getBlockPos().getX() + 30000, 160, core.getBlockPos().getZ() + 30000);
            var layout = ModelRitualLayout.forPattern(Gensokyou.id("doll_orchestration_circle"), 3).orElseThrow().facing(Direction.WEST);
            // matchLoaded checks the full rectangle including empty corners and placement clearance.
            int radius = layout.radiusXZ();
            net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(at.offset(-radius, 0, -radius)),
                    new net.minecraft.world.level.ChunkPos(at.offset(radius, 0, radius))).forEach(c -> destination.getChunk(c.x, c.z));
            targetPlayer = actor(destination, at);
            destination.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), 2 | 16 | 32);
            var packed = (PackedRitualBlockEntity) destination.getBlockEntity(at); packed.setToken(token);
            destination.setBlock(at, packed.getBlockState().setValue(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.FACING, Direction.WEST), 2 | 16 | 32);
            RitualMigration.expand(targetPlayer, at, record, RitualMigration.expansionPlan(destination, at, record), List.of(), phase -> {});
            var restored = (RitualCoreBlockEntity) destination.getBlockEntity(at);
            h.assertValueEqual(library(restored).save(), before, "cross-dimension rotated expansion keeps graph and absolute targets");
            h.assertTrue(((DollWorkshopState) restored.behaviorState()).tasks().isEmpty(), "old leases are absent"); h.succeed();
        } finally { cleanup(player); if (targetPlayer != null) cleanup(targetPlayer); }
    }
}
