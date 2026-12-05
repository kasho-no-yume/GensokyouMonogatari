package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.config.GensokyouServerConfig;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.item.weapon.SeiiNumbers;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.SeiiService;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.*;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.*;

/** Real wash sessions, all catalyst trays and migration with old templates absent. */
public final class SeiiModelGameTests {
    private static final int FLAGS = 2 | 16 | 32;

    public static Collection<TestFunction> tiers() {
        List<TestFunction> tests = new ArrayList<>();
        for (int tier : List.of(1, 3, 5)) {
            tests.add(test("t" + tier + "_business", h -> business(h, tier)));
            tests.add(test("t" + tier + "_migration", h -> migration(h, tier)));
            tests.add(test("t" + tier + "_protection", h -> protection(h, tier)));
            tests.add(test("t" + tier + "_walk", h -> walk(h, tier)));
            tests.add(test("t" + tier + "_framework", h -> ModelRitualFrameworkGameTests.sharedContract(h, layout(tier))));
        }
        tests.add(test("creative", SeiiModelGameTests::creative));
        return tests;
    }

    private static TestFunction test(String name, java.util.function.Consumer<GameTestHelper> body) {
        return new TestFunction("seiiModel", "gensokyou_model_only:seii_" + name,
                "gensokyou_model_only:test/model_ritual", 400, 0, true,
                h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> body.accept(h)));
    }

    public static ModelRitualLayout layout(int tier) {
        return ModelRitualLayout.byId("gensokyou:seii_circle" + (tier == 1 ? "" : "_t" + tier));
    }

    private static FakePlayer actor(ServerLevel world, BlockPos at) {
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "seii-model"));
        player.getAbilities().mayBuild = true;
        player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        return player;
    }

    private static void tick(RitualCoreBlockEntity core, int ticks) {
        for (int i = 0; i < ticks; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }

    private static SeiiSession session(RitualCoreBlockEntity core) { return (SeiiSession) core.behaviorState(); }
    private static RitualPedestalBlockEntity pedestal(ServerLevel world, BlockPos pos) { return (RitualPedestalBlockEntity) world.getBlockEntity(pos); }

    private static PackedRitualBlockEntity fresh(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        var world = h.getLevel(); var layout = layout(tier);
        ModelRitualFrameworkGameTests.loadNeighborFixtures(world, at);
        for (var pos : layout.targets(at).keySet()) world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        for (int x = -11; x <= 11; x++) for (int z = -11; z <= 11; z++) world.setBlock(at.offset(x, -1, z), Blocks.STONE.defaultBlockState(), FLAGS);
        player.setItemInHand(InteractionHand.MAIN_HAND, layout.coreStack());
        player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity && player.getMainHandItem().isEmpty(), "one shared survival core places its preview");
        return (PackedRitualBlockEntity) world.getBlockEntity(at);
    }

    private static RitualCoreBlockEntity build(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        h.assertTrue(RitualPatternLoader.all().isEmpty(), "legacy templates absent");
        RitualMigration.useFresh(player, at, fresh(h, tier, at, player));
        var core = (RitualCoreBlockEntity) h.getLevel().getBlockEntity(at); tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "independent model forms");
        h.assertValueEqual(core.activeMatch().patternId(), RitualBehaviors.SEII, "original wash business identity");
        h.assertValueEqual(core.pedestalPositions(), layout(tier).pedestalPositions(at), "authored catalyst order");
        h.assertValueEqual(core.getCapacity(), SeiiNumbers.capacity(tier), "original tier capacity");
        h.assertValueEqual(core.extraSlotCount(), 1, "one GUI amp-core slot");
        return core;
    }

    private static ItemStack named(int index) {
        var stack = new ItemStack(Items.PAPER); stack.set(DataComponents.CUSTOM_NAME, Component.literal("seii-catalyst-" + index)); return stack;
    }

    public static void catalysts(ServerLevel world, RitualCoreBlockEntity core) {
        var items = List.of(ModItems.REFINED_CINNABAR.get(), ModItems.SPIRIT_IRON.get(), Items.NETHERITE_SCRAP, Items.DIAMOND);
        var positions = core.pedestalPositions();
        for (int i = 0; i < positions.size(); i++) pedestal(world, positions.get(i)).setHeld(i < items.size() ? new ItemStack(items.get(i)) : named(i));
    }

    private static ServerPlayer initiator(GameTestHelper h, BlockPos at) {
        var server = h.getLevel().getServer();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "seii-initiator"), false);
        var player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND); new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection); server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.CREATIVE); player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        return player;
    }

    private static boolean press(RitualCoreMenu menu, ServerPlayer player, int action) {
        return menu.clickMenuButton(player, RitualCoreMenu.BUTTON_ACTION_BASE + action);
    }

    private static void business(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var actor = actor(world, at);
        var core = build(h, tier, at, actor); var layout = layout(tier); var positions = core.pedestalPositions();
        for (int i = 0; i < positions.size(); i++) {
            var slot = layout.logicalSlotAt(i);
            var top = Vec3.atLowerCornerOf(at).add(.5 + slot.x() / 16, slot.y() / 16, .5 + slot.z() / 16);
            var base = top.add(0, -.6, 0);
            actor.setPos(base.x, base.y, base.z + 1); actor.setItemInHand(InteractionHand.MAIN_HAND, named(i));
            actor.gameMode.useItemOn(actor, world, actor.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(base, Direction.UP, BlockPos.containing(base), false));
            h.assertTrue(actor.getMainHandItem().isEmpty() && ItemStack.isSameItemSameComponents(pedestal(world, positions.get(i)).getHeld(), named(i)), "base click routes to correct real tray " + i);
            actor.gameMode.useItemOn(actor, world, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                    new BlockHitResult(top, Direction.UP, BlockPos.containing(top), false));
            h.assertTrue(ItemStack.isSameItemSameComponents(actor.getMainHandItem(), named(i)) && pedestal(world, positions.get(i)).getHeld().isEmpty(), "floating item returns the same tray's offering " + i);
        }
        var player = initiator(h, at);
        try {
            var menu = new RitualCoreMenu(1, player.getInventory(), at); player.containerMenu = menu;
            h.assertTrue(menu.extraSlotsShown() == 1 && menu.getSlot(1).mayPlace(new ItemStack(ModItems.AMP_CORE_T1.get()))
                    && !menu.getSlot(1).mayPlace(new ItemStack(Items.DIAMOND)), "existing GUI validates target core");
            var original = new ItemStack(ModItems.AMP_CORE_T1.get()); menu.getSlot(1).set(original.copy()); catalysts(world, core);
            long cost = SeiiNumbers.spCost(1); core.receive(cost / 2);
            h.assertTrue(press(menu, player, SeiiService.ACTION_TRIGGER) && session(core).phase() == SeiiSession.Phase.PAYING, "insufficient power enters paying without taking catalysts");
            h.assertValueEqual(core.getStored() + session(core).collected(), cost / 2, "paying conserves collected power");
            h.assertTrue(press(menu, player, SeiiService.ACTION_TRIGGER), "same initiator cancels through original menu");
            h.assertValueEqual(core.getStored(), cost / 2, "cancel refunds exactly");
            h.assertTrue(pedestal(world, positions.get(3)).getHeld().is(Items.DIAMOND), "cancel does not consume catalyst");
            core.receive(cost - core.getStored());
            h.assertTrue(press(menu, player, SeiiService.ACTION_TRIGGER) && session(core).phase() == SeiiSession.Phase.PERFORM, "exact payment stages original wash");
            h.assertTrue(ItemStack.isSameItemSameComponents(original, core.extraSlot(0)) && core.getStored() == 0, "staging spends exact cost but leaves target components untouched");
            for (int i = 0; i < positions.size(); i++) h.assertTrue(i < 4 ? pedestal(world, positions.get(i)).getHeld().isEmpty()
                    : ItemStack.isSameItemSameComponents(named(i), pedestal(world, positions.get(i)).getHeld()), "only matched catalysts consumed");
            tick(core, GensokyouServerConfig.SEII_PERFORM_TICKS.get());
            h.assertTrue(session(core).phase() == SeiiSession.Phase.REVIEW && !core.isEnabled(), "enabled server ticks finish the performance");
            var pending = session(core).pending();
            var cells = layout.cells().keySet().stream().map(at::offset).toList();
            RitualMigration.persistWorld(world, MigrationContents.snapshot(world, cells)); ModelRitualGameTests.reloadBEs(world, cells);
            core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
            h.assertValueEqual(session(core).pending(), pending, "review and initiator survive reload");
            menu = new RitualCoreMenu(2, player.getInventory(), at); player.containerMenu = menu;
            h.assertTrue(!press(menu, actor, SeiiService.ACTION_ACCEPT), "other viewers cannot accept");
            h.assertTrue(press(menu, player, SeiiService.ACTION_ACCEPT), "initiator accepts from original GUI action");
            h.assertValueEqual(core.extraSlot(0).get(ModDataComponents.RUNE_AFFIXES.get()), pending.after(), "all new affixes written exactly once");
            h.assertValueEqual(core.extraSlot(0).get(ModDataComponents.CORE_RULE_VERSION.get()), SeiiNumbers.RULE_VERSION, "accepted core has current rule version");
            var accepted = List.copyOf(core.extraSlot(0).get(ModDataComponents.RUNE_AFFIXES.get()));
            catalysts(world, core); core.receive(cost); press(menu, player, SeiiService.ACTION_TRIGGER);
            tick(core, GensokyouServerConfig.SEII_PERFORM_TICKS.get());
            h.assertTrue(press(menu, player, SeiiService.ACTION_KEEP), "keep action works after a second real wash");
            h.assertValueEqual(core.extraSlot(0).get(ModDataComponents.RUNE_AFFIXES.get()), accepted, "keep preserves current affixes");
            h.assertValueEqual(core.getStored(), 0L, "keep does not refund spent power");
            Gensokyou.LOGGER.info("[SEII-MODEL] T{} slots={} accept/keep/cancel/reload exact-cost={} PASS", tier, positions.size(), cost);
        } finally { world.getServer().getPlayerList().remove(player); }
        h.succeed();
    }

    private static List<ItemEntity> drops(ServerLevel world, BlockPos at) { return world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(12)); }

    private static void migration(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = layout(tier);
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); SpiritCoreItem.receive(battery, Long.MAX_VALUE);
        long initialPower = 321 + SpiritCoreItem.getStored(battery); core.setBatteryStack(battery); core.receive(321);
        var target = new ItemStack(ModItems.AMP_CORE_T1.get()); target.set(DataComponents.CUSTOM_NAME, Component.literal("saved amp core")); core.setExtraSlot(0, target.copy());
        for (int i = 0; i < tier * 4; i++) pedestal(world, core.pedestalPositions().get(i)).setHeld(named(i));
        var cells = layout.cells().keySet().stream().map(at::offset).toList();
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, cells)); ModelRitualGameTests.reloadBEs(world, cells);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        long stored = core.getStored(); var returnedBattery = core.batteryStack().copy();
        h.assertValueEqual(stored + SpiritCoreItem.getStored(returnedBattery), initialPower, "reload conserves socket plus cache");
        h.assertTrue(ItemStack.isSameItemSameComponents(target, core.extraSlot(0)), "target core survives reload");
        var stale = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP)); var extra = core.extraSlotsHandler();
        h.assertValueEqual(stale.getSlots(), tier * 4, "automation sees all authored trays");
        player.containerMenu = new RitualCoreMenu(1, player.getInventory(), at);
        h.assertTrue(player.containerMenu.clickMenuButton(player, RitualMigration.BUTTON_MIGRATE), "original GUI migration");
        h.assertTrue(world.getBlockState(at).isAir() && stale.getSlots() == 0 && extra.extractItem(0, 1, false).isEmpty(), "stale handlers close");
        var returned = new ArrayList<ItemStack>(List.of(target, returnedBattery)); for (int i = 0; i < tier * 4; i++) returned.add(named(i));
        for (var expected : returned) if (!expected.isEmpty()) h.assertValueEqual(drops(world, at).stream().map(ItemEntity::getItem)
                .filter(s -> ItemStack.isSameItemSameComponents(s, expected)).mapToInt(ItemStack::getCount).sum(), 1, "each item returned once");
        var token = drops(world, at).stream().map(ItemEntity::getItem).filter(s -> s.has(ModDataComponents.RITUAL_MIGRATION.get()))
                .map(s -> s.get(ModDataComponents.RITUAL_MIGRATION.get())).findFirst().orElseThrow();
        var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        RitualMigration.use(player, at, token); var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 20);
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "restore commits");
        h.assertTrue(restored.getStored() == stored && restored.extraSlot(0).isEmpty() && restored.batteryStack().isEmpty()
                && restored.pedestalPositions().stream().allMatch(p -> pedestal(world, p).getHeld().isEmpty()), "cache retained without cloning returned items");
        RitualMigration.use(player, at, token); h.assertValueEqual(restored.getStored(), stored, "voucher cannot replay"); h.succeed();
    }

    private static void protection(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at); var layout = layout(tier);
        var packed = fresh(h, tier, at, player);
        var obstacle = layout.targets(at).entrySet().stream().filter(e -> e.getValue().isAir()).findFirst().orElseThrow().getKey();
        world.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed && world.getBlockState(obstacle).is(Blocks.CHEST), "conflict preserves chest and preview");
        world.setBlock(obstacle, Blocks.AIR.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20); core.receive(987);
        var token = RitualMigration.pack(player, core, s -> {}); var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        try {
            RitualMigration.expand(player, at, record, RitualMigration.expansionPlan(world, at, record), List.of(), phase -> {
                if (phase.equals("target_written")) throw new IllegalStateException("seii rollback");
            }); h.fail("injected failure did not throw");
        } catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "seii rollback", "correct failure phase"); }
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity && record.stage() == MigrationLedger.Stage.SEALED, "rollback keeps preview and voucher");
        RitualMigration.use(player, at, token); var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 20);
        h.assertValueEqual(restored.getStored(), 987L, "retry conserves cache"); h.succeed();
    }

    private static void walk(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at); build(h, tier, at, player);
        double start = (tier == 1 ? 64 : tier == 3 ? 108 : 148) / 16.0;
        player.setPos(at.getX() + .5, at.getY(), at.getZ() + .5 + start);
        for (int step = 0; step < 110; step++) { player.setOnGround(true); player.move(MoverType.SELF, new Vec3(0, -.08, -.1)); }
        h.assertTrue(player.getZ() < at.getZ() + .5 + (tier == 1 ? 32 : tier == 3 ? 48 : 80) / 16.0,
                "terraces and cardinal steps can be walked without jumping: " + player.position()); h.succeed();
    }

    private static void creative(GameTestHelper h) {
        var world = h.getLevel(); var tab = ModCreativeTabs.RITUAL_CORES_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(), true, world.registryAccess()));
        var display = new ArrayList<>(tab.getDisplayItems()); int previous = -1;
        for (int tier : List.of(1, 3, 5)) {
            var layout = layout(tier); int index = -1;
            for (int i = 0; i < display.size(); i++) if (ModelRitualCoreItem.layout(display.get(i)) == layout) { h.assertTrue(index < 0, "one entry per tier"); index = i; }
            h.assertTrue(index >= 0 && (previous < 0 || index == previous + 1), "non-continuous tiers grouped in order"); previous = index;
            var stack = display.get(index);
            h.assertTrue(stack.is(ModItems.MODEL_RITUAL_CORE.get()) && !stack.has(ModDataComponents.RITUAL_MIGRATION.get()), "shared empty core");
            h.assertValueEqual(ModelRitualCoreItem.layout(ItemStack.parse(world.registryAccess(), stack.save(world.registryAccess())).orElseThrow()), layout, "identity component persists");
        }
        h.succeed();
    }

    private SeiiModelGameTests() {}
}
