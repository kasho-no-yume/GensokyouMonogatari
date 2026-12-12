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
        tests.add(test("permissions_and_stale_instance", DollTerminalGameTests::access));
        tests.add(test("world_targets_inventory_and_start_rejection", DollTerminalGameTests::details));
        for (int tier : new int[]{3, 4, 5}) tests.add(test("logical_slots_and_packet_t" + tier, h -> slots(h, tier)));
        tests.add(test("production_upgrade_t4_and_rollback", h -> upgrade(h, 4)));
        tests.add(test("production_chained_upgrade_t5_and_rollback", h -> upgrade(h, 5)));
        for (int tier : new int[]{3, 4, 5}) tests.add(test("production_stone_t" + tier, h -> highStone(h, tier)));
        tests.add(test("cross_dimension_target_retention", DollTerminalGameTests::crossDimension));
        tests.add(test("legacy_execution_migration_inventory_once", MigrationGameTests::dollDraftTasksProjectionAndFullInventoryAreSeparated));
        return tests;
    }
    private static TestFunction test(String name, Consumer<GameTestHelper> body) {
        return new TestFunction("dollTerminal", "gensokyou_doll_terminal:" + name,
                "gensokyou_doll_terminal:test/migration", 600, 0, true, helper -> {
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
    private static RitualCoreBlockEntity build(ServerLevel level, BlockPos at, int tier, Direction facing) {
        var layout = ModelRitualLayout.forPattern(Gensokyou.id("doll_orchestration_circle"), tier).orElseThrow().facing(facing);
        ModelRitualFrameworkGameTests.loadNeighborFixtures(level, at);
        for (var entry : layout.targets(at).entrySet()) { level.getChunkAt(entry.getKey()); level.setBlock(entry.getKey(), entry.getValue(), 2 | 16 | 32); }
        ModelRitualAssembly.bind(level, at, layout);
        var core = (RitualCoreBlockEntity) level.getBlockEntity(at);
        for (int i = 0; i < 20; i++) RitualCoreBlockEntity.serverTick(level, at, core.getBlockState(), core);
        if (core.activeMatch() == null) throw new IllegalStateException("fixture did not form");
        return core;
    }
    private static ServerPlayer actor(ServerLevel level, BlockPos at) {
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
    private static DollWorkshopSubmitPayload command(ServerPlayer player, String operation, UUID task, long expected, String data, UUID request) {
        Object viewer = viewer(player);
        return new DollWorkshopSubmitPayload((UUID) field(viewer.getClass(), viewer, "session"),
                (UUID) field(viewer.getClass(), viewer, "workshop"), request, operation, task, expected, data);
    }
    @SuppressWarnings("unchecked") private static DollWorkshopStatePayload receipt(ServerPlayer player, UUID request) {
        Object viewer = viewer(player);
        return ((Map<UUID, DollWorkshopStatePayload>) field(viewer.getClass(), viewer, "receipts")).get(request);
    }
    private static DollTaskLibrary library(RitualCoreBlockEntity core) { return ((DollWorkshopState) core.behaviorState()).library(); }
    private static void cleanup(ServerPlayer... players) { for (var p : players) p.server.getPlayerList().remove(p); }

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
            h.succeed();
        } finally { cleanup(a, b); }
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
                h.assertValueEqual(receipt(player, rejected).code(), "execution_pending", "direct execution request rejected");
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
            layout.targets(at).keySet().forEach(destination::getChunkAt);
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
