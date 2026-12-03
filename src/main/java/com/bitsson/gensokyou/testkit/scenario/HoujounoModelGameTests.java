package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.HoujounoTeihouBehavior;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.*;

/** Every tier runs real harvests, inventories and migration with legacy patterns absent. */
public final class HoujounoModelGameTests {
    private static final String TEMPLATE = "gensokyou_model_only:test/model_ritual";
    private static final int FLAGS = 2 | 16 | 32;
    private static final Item[] SEEDS = {Items.MELON_SEEDS, Items.PUMPKIN_SEEDS, Items.SUGAR_CANE, Items.CACTUS};
    private static final Item[] PRODUCE = {Items.MELON, Items.PUMPKIN, Items.SUGAR_CANE, Items.CACTUS};

    public static Collection<TestFunction> tiers() {
        List<TestFunction> tests = new ArrayList<>();
        for (int tier = 0; tier <= 2; tier++) {
            int t = tier;
            tests.add(test("t" + t + "_business", h -> business(h, t)));
            tests.add(test("t" + t + "_migration", h -> migration(h, t)));
            tests.add(test("t" + t + "_protection", h -> protection(h, t)));
        }
        tests.add(test("creative", HoujounoModelGameTests::creative));
        return tests;
    }

    private static TestFunction test(String name, java.util.function.Consumer<GameTestHelper> body) {
        return new TestFunction("houjounoModel", "gensokyou_model_only:houjouno_" + name, TEMPLATE, 400, 0, true,
                h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> body.accept(h)));
    }

    private static ModelRitualLayout layout(int tier) {
        return ModelRitualLayout.byId("gensokyou:houjouno_teihou" + (tier == 0 ? "" : "_t" + tier));
    }

    private static void tick(RitualCoreBlockEntity core, int count) {
        for (int i = 0; i < count; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }

    private static FakePlayer actor(ServerLevel world, BlockPos at) {
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "houjouno-model"));
        player.getAbilities().mayBuild = true;
        player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        return player;
    }

    private static PackedRitualBlockEntity fresh(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        var world = h.getLevel(); var layout = layout(tier);
        ModelRitualFrameworkGameTests.loadNeighborFixtures(world, at);
        for (var pos : layout.targets(at).keySet()) world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        world.setBlock(at.below(), Blocks.STONE.defaultBlockState(), FLAGS);
        player.setItemInHand(InteractionHand.MAIN_HAND, layout.coreStack());
        player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity, "fresh component core places preview");
        var packed = (PackedRitualBlockEntity) world.getBlockEntity(at);
        h.assertTrue(player.getMainHandItem().isEmpty() && packed.token() == null, "one stateless survival core consumed");
        h.assertValueEqual(ModelRitualCoreItem.layout(packed.packageStack()), layout, "preview retains layout identity");
        return packed;
    }

    private static RitualCoreBlockEntity build(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        h.assertTrue(RitualPatternLoader.all().isEmpty(), "legacy templates are actually absent");
        RitualMigration.useFresh(player, at, fresh(h, tier, at, player));
        h.assertTrue(h.getLevel().getBlockEntity(at) instanceof RitualCoreBlockEntity, "confirmed preview unfolds");
        var core = (RitualCoreBlockEntity) h.getLevel().getBlockEntity(at); tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "independent model forms");
        h.assertValueEqual(core.activeMatch().patternId(), RitualBehaviors.HOUJOUNO_TEIHOU, "original harvest identity");
        h.assertValueEqual(core.pedestalPositions(), layout(tier).pedestalPositions(at), "stable authored slot order");
        h.assertValueEqual(core.getCapacity(), HoujounoTeihouBehavior.capacity(tier), "original capacity");
        return core;
    }

    private static RitualPedestalBlockEntity pedestal(ServerLevel world, BlockPos pos) {
        return (RitualPedestalBlockEntity) world.getBlockEntity(pos);
    }

    private static ItemStack seed(int index) {
        var stack = new ItemStack(SEEDS[index % SEEDS.length]);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("mother-seed-" + index));
        return stack;
    }

    private static List<ItemEntity> drops(ServerLevel world, BlockPos at) {
        return world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(8));
    }

    private static long count(ServerLevel world, BlockPos at, Item item) {
        return drops(world, at).stream().map(ItemEntity::getItem).filter(s -> s.is(item)).mapToLong(ItemStack::getCount).sum();
    }

    private static void business(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = layout(tier); int slots = layout.slots().size();
        for (int i = 0; i < slots; i++) {
            var slot = layout.logicalSlotAt(i); var hit = at.offset(slot.cell());
            var point = Vec3.atLowerCornerOf(at).add(.5 + slot.x() / 16, slot.y() / 16, .5 + slot.z() / 16);
            player.setPos(point.x, point.y, point.z + 1);
            player.setItemInHand(InteractionHand.MAIN_HAND, seed(i));
            player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(point, Direction.UP, hit, false));
            h.assertTrue(player.getMainHandItem().isEmpty() && ItemStack.isSameItemSameComponents(pedestal(world, hit).getHeld(), seed(i)), "each real tray takes its distinct single seed");
            player.gameMode.useItemOn(player, world, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                    new BlockHitResult(point, Direction.UP, hit, false));
            h.assertTrue(ItemStack.isSameItemSameComponents(player.getMainHandItem(), seed(i)) && pedestal(world, hit).getHeld().isEmpty(), "each seed can be taken back through its locator");
            pedestal(world, hit).setHeld(seed(i)); player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        var menu = new RitualCoreMenu(1, player.getInventory(), at); player.containerMenu = menu;
        h.assertTrue(menu.coreSocketShown() && menu.clickMenuButton(player, RitualCoreMenu.BUTTON_START), "original menu starts the model business");
        long cost = HoujounoTeihouBehavior.totalCost(tier, slots);
        core.receive(cost - 1); tick(core, 1);
        h.assertTrue(core.isEnabled() && core.getStored() == cost - 1 && drops(world, at).isEmpty(), "shortage stalls the whole batch without disabling or charging");
        core.receive(1); tick(core, 1);
        h.assertValueEqual(core.getStored(), 0L, "exact full-batch harvest cost");
        long perKind = HoujounoTeihouBehavior.samplesPerPedestal(tier) * (slots / 4);
        for (var item : PRODUCE) h.assertValueEqual(count(world, at, item), perKind, "all inner and outer trays harvest their own crop");
        h.assertValueEqual(core.actionCooldown(), HoujounoTeihouBehavior.cycleTicks(), "original cycle installed");
        var client = new RitualCoreBlockEntity(at, core.getBlockState());
        client.loadWithComponents(core.getUpdateTag(world.registryAccess()), world.registryAccess());
        h.assertTrue(client.renderState().kind() == RitualRenderState.KIND_SACRIFICE, "actual harvest burst synced, not idle work animation");
        for (int i = 0; i < slots; i++) h.assertTrue(ItemStack.isSameItemSameComponents(pedestal(world, core.pedestalPositions().get(i)).getHeld(), seed(i)), "mother seed and components preserved");
        tick(core, 20);
        for (var item : PRODUCE) h.assertValueEqual(count(world, at, item), perKind, "cooldown prevents another harvest");
        h.assertTrue(menu.clickMenuButton(player, RitualCoreMenu.BUTTON_STOP), "stop succeeds");
        core.setActionCooldown(0);
        var battery = new ItemStack(ModItems.SPIRIT_CORES.get(2).get()); SpiritCoreItem.receive(battery, Long.MAX_VALUE);
        long charge = SpiritCoreItem.getStored(battery); core.setBatteryStack(battery); tick(core, 20);
        h.assertTrue(core.getStored() > 0, "stopped model still accepts socket power");
        h.assertValueEqual(core.getStored() + SpiritCoreItem.getStored(battery), charge, "socket-to-cache conservation");
        core.setBatteryStack(ItemStack.EMPTY); long stored = core.getStored();
        tick(core, 1); h.assertValueEqual(core.getStored(), stored, "stopped model does not consume power");
        core.setActionCooldown(123);
        var savedPositions = layout.cells().keySet().stream().map(at::offset).toList();
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, savedPositions));
        ModelRitualGameTests.reloadBEs(world, savedPositions);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 1);
        h.assertValueEqual(core.actionCooldown(), 122, "cooldown survives NBT reload");
        h.assertTrue(!core.isEnabled() && core.getStored() == stored, "stop and buffer survive reload");
        // Standard loot sampling and rejected mature produce still use the same
        // real model inventories; no provider or custom test recipe is installed.
        for (var pos : core.pedestalPositions()) pedestal(world, pos).setHeld(ItemStack.EMPTY);
        pedestal(world, core.pedestalPositions().getFirst()).setHeld(new ItemStack(Items.WHEAT_SEEDS));
        pedestal(world, core.pedestalPositions().get(1)).setHeld(new ItemStack(Items.WHEAT));
        var scan = HoujounoTeihouBehavior.scan(world, core.activeMatch());
        h.assertTrue(scan.valid() == 1 && scan.rejected() == 1, "standard seed accepted, mature produce rejected");
        core.extract(Long.MAX_VALUE); core.receive(HoujounoTeihouBehavior.costPerPedestal(tier)); core.setActionCooldown(0);
        h.assertTrue(menu.clickMenuButton(player, RitualCoreMenu.BUTTON_START), "reloaded model restarts"); tick(core, 1);
        h.assertValueEqual(count(world, at, Items.WHEAT), HoujounoTeihouBehavior.samplesPerPedestal(tier), "real mature wheat loot produced");
        h.assertValueEqual(core.getStored(), 0L, "only valid seed is charged");
        h.assertTrue(pedestal(world, core.pedestalPositions().getFirst()).getHeld().is(Items.WHEAT_SEEDS)
                && pedestal(world, core.pedestalPositions().get(1)).getHeld().is(Items.WHEAT), "valid and invalid inputs are never consumed");
        Gensokyou.LOGGER.info("[HOUJOUNO-MODEL] T{} harvest/cost/seed/socket/reload PASS", tier); h.succeed();
    }

    private static void migration(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = layout(tier); core.receive(321);
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); SpiritCoreItem.receive(battery, Long.MAX_VALUE); core.setBatteryStack(battery);
        long initialPower = 321 + SpiritCoreItem.getStored(battery);
        for (int i = 0; i < layout.slots().size(); i++) pedestal(world, core.pedestalPositions().get(i)).setHeld(seed(i));
        var positions = layout.cells().keySet().stream().map(at::offset).toList();
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, positions)); ModelRitualGameTests.reloadBEs(world, positions);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        h.assertValueEqual(core.getStored() + SpiritCoreItem.getStored(core.batteryStack()), initialPower, "reload conserves cache plus socket energy");
        long stored = core.getStored(); var returnedBattery = core.batteryStack().copy();
        var stale = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP));
        h.assertValueEqual(stale.getSlots(), layout.slots().size(), "shared 4/8/12-slot automation");
        for (int i = 0; i < stale.getSlots(); i++) h.assertTrue(ItemStack.isSameItemSameComponents(stale.getStackInSlot(i), seed(i)), "distinct mother seeds survive reload in authored order");
        var part = layout.cells().values().stream().filter(c -> c.slot() < 0 && c.offeringHits().isEmpty() && !c.offset().equals(BlockPos.ZERO)).findFirst().orElseThrow();
        var other = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at.offset(part.offset()), Direction.NORTH));
        h.assertValueEqual(stale.extractItem(0, 1, false).getCount() + other.extractItem(0, 1, false).getCount(), 1, "parts cannot duplicate last seed");
        pedestal(world, core.pedestalPositions().getFirst()).setHeld(seed(0));
        var tray = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, core.pedestalPositions().getFirst(), Direction.UP));
        h.assertTrue(tray.getSlots() == 1 && tray.insertItem(0, seed(0), false).getCount() == 1, "real tray has single-item capacity");
        player.containerMenu = new RitualCoreMenu(1, player.getInventory(), at);
        h.assertTrue(player.containerMenu.clickMenuButton(player, RitualMigration.BUTTON_MIGRATE), "original GUI migration");
        h.assertTrue(world.getBlockState(at).isAir() && stale.getSlots() == 0 && other.getSlots() == 0, "old core and proxy handlers invalidated");
        h.assertTrue(tray.extractItem(0, 1, false).isEmpty(), "stale tray cannot duplicate returned mother seed");
        var drops = drops(world, at);
        for (int i = 0; i < layout.slots().size(); i++) {
            var input = seed(i);
            h.assertValueEqual(drops.stream().map(ItemEntity::getItem).filter(s -> ItemStack.isSameItemSameComponents(s, input)).mapToInt(ItemStack::getCount).sum(), 1, "each distinct seed returned exactly once");
        }
        h.assertValueEqual(drops.stream().map(ItemEntity::getItem).filter(s -> ItemStack.isSameItemSameComponents(s, returnedBattery)).mapToInt(ItemStack::getCount).sum(), 1, "socket core returned with exact charge");
        var token = drops.stream().map(ItemEntity::getItem).filter(s -> s.has(ModDataComponents.RITUAL_MIGRATION.get())).map(s -> s.get(ModDataComponents.RITUAL_MIGRATION.get())).findFirst().orElseThrow();
        var record = MigrationLedger.get(world).record(token.id());
        h.assertValueEqual(record.data().getCompound("Structure"), layout.structure(), "version and fingerprint sealed");
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        RitualMigration.use(player, at, token);
        var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 20);
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "restore commits");
        h.assertValueEqual(restored.getStored(), stored, "buffer conserved");
        h.assertTrue(!restored.isEnabled() && restored.batteryStack().isEmpty() && restored.pedestalPositions().stream().allMatch(p -> pedestal(world, p).getHeld().isEmpty()), "restore is stopped and never duplicates returned inventories");
        RitualMigration.use(player, at, token); h.assertValueEqual(restored.getStored(), stored, "voucher cannot replay twice");
        Gensokyou.LOGGER.info("[HOUJOUNO-MODEL] T{} reload/migration/accounting PASS", tier); h.succeed();
    }

    private static void protection(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at); var layout = layout(tier);
        var packed = fresh(h, tier, at, player);
        var obstacle = layout.targets(at).entrySet().stream().filter(e -> e.getValue().isAir()).findFirst().orElseThrow().getKey();
        world.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed && world.getBlockState(obstacle).is(Blocks.CHEST), "container conflict is protected");
        world.setBlock(obstacle, Blocks.STONE.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed, "ordinary obstacle needs explicit second confirmation");
        RitualMigration.useFresh(player, at, packed);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20); core.receive(987);
        var token = RitualMigration.pack(player, core, s -> {}); var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        try {
            RitualMigration.expand(player, at, record, RitualMigration.expansionPlan(world, at, record), List.of(), phase -> { if (phase.equals("target_written")) throw new IllegalStateException("houjouno rollback"); });
            h.fail("injected failure did not throw");
        } catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "houjouno rollback", "correct rollback phase"); }
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity && record.stage() == MigrationLedger.Stage.SEALED, "rollback preserves preview and voucher");
        RitualMigration.use(player, at, token);
        h.assertValueEqual(((RitualCoreBlockEntity) world.getBlockEntity(at)).getStored(), 987L, "retry restores buffer once"); h.succeed();
    }

    private static void creative(GameTestHelper h) {
        var world = h.getLevel(); var tab = ModCreativeTabs.RITUAL_CORES_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(), true, world.registryAccess()));
        var display = new ArrayList<>(tab.getDisplayItems()); int previous = -1;
        for (int tier = 0; tier <= 2; tier++) {
            var layout = layout(tier); int index = -1;
            for (int i = 0; i < display.size(); i++) if (ModelRitualCoreItem.layout(display.get(i)) == layout) { h.assertTrue(index < 0, "no duplicate tier"); index = i; }
            h.assertTrue(index >= 0 && (previous < 0 || index == previous + 1), "all tiers grouped in ascending order"); previous = index;
            var stack = display.get(index);
            h.assertTrue(stack.is(ModItems.MODEL_RITUAL_CORE.get()) && !stack.has(ModDataComponents.RITUAL_MIGRATION.get()), "fresh shared core with no world state");
            h.assertValueEqual(ModelRitualCoreItem.layout(ItemStack.parse(world.registryAccess(), stack.save(world.registryAccess())).orElseThrow()), layout, "layout component survives serialization");
        }
        h.succeed();
    }
    private HoujounoModelGameTests() {}
}
