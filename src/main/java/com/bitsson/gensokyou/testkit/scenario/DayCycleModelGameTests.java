package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.config.GensokyouServerConfig;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.RitualBehaviors;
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
import net.neoforged.neoforge.gametest.*;

import java.util.*;

/** Each delivered tier runs the original day-cycle behavior and migration transaction. */
@GameTestHolder("gensokyou_daycycle")
@PrefixGameTestTemplate(false)
public final class DayCycleModelGameTests {
    static final List<String> FAMILIES = List.of("nichirin_circle", "tsukikage_circle");
    private static final String TEMPLATE = "gensokyou_daycycle:test/model_ritual";
    private static final int FLAGS = 2 | 16 | 32;

    @GameTestGenerator public static Collection<TestFunction> tiers() {
        List<TestFunction> tests = new ArrayList<>();
        for (var family : FAMILIES) for (int tier = 0; tier <= 1; tier++) {
            int t = tier;
            String name = "gensokyou_daycycle:" + family + "_t" + tier;
            tests.add(new TestFunction("dayCycleModel", name + "_business", TEMPLATE, 400, 0, true, h -> business(h, family, t)));
            tests.add(new TestFunction("dayCycleModel", name + "_migration", TEMPLATE, 400, 0, true, h -> migration(h, family, t)));
            tests.add(new TestFunction("dayCycleModel", name + "_protection", TEMPLATE, 400, 0, true, h -> protection(h, family, t)));
        }
        tests.add(new TestFunction("dayCycleModel", "gensokyou_daycycle:daycycle_creative", TEMPLATE, 400, 0, true, DayCycleModelGameTests::creative));
        return tests;
    }

    private static ModelRitualLayout layout(String family, int tier) {
        return ModelRitualLayout.byId("gensokyou:" + family + (tier == 0 ? "" : "_t1"));
    }
    private static void tick(RitualCoreBlockEntity core, int count) {
        for (int i = 0; i < count; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }
    private static FakePlayer actor(ServerLevel world, BlockPos at) {
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "daycycle-model"));
        player.getAbilities().mayBuild = true;
        player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        return player;
    }
    private static PackedRitualBlockEntity fresh(GameTestHelper h, ModelRitualLayout layout, BlockPos at, FakePlayer player) {
        var world = h.getLevel();
        ModelRitualFrameworkGameTests.loadNeighborFixtures(world, at);
        for (var pos : layout.targets(at).keySet()) world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        world.setBlock(at.below(), Blocks.STONE.defaultBlockState(), FLAGS);
        player.setItemInHand(InteractionHand.MAIN_HAND, layout.coreStack());
        player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity, "shared core places preview");
        var packed = (PackedRitualBlockEntity) world.getBlockEntity(at);
        h.assertTrue(player.getMainHandItem().isEmpty() && packed.token() == null, "one fresh core, no migration voucher");
        h.assertValueEqual(ModelRitualCoreItem.layout(packed.packageStack()), layout, "preview retains exact family and tier");
        return packed;
    }
    private static RitualCoreBlockEntity build(GameTestHelper h, ModelRitualLayout layout, BlockPos at, FakePlayer player) {
        RitualMigration.useFresh(player, at, fresh(h, layout, at, player));
        h.assertTrue(h.getLevel().getBlockEntity(at) instanceof RitualCoreBlockEntity, "preview expands real assembly");
        var core = (RitualCoreBlockEntity) h.getLevel().getBlockEntity(at);
        tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "independent model match");
        h.assertValueEqual(ModelRitualLayout.forMatch(core.activeMatch()), layout, "exact day-cycle business identity");
        h.assertValueEqual(core.pedestalPositions(), layout.pedestalPositions(at), "authored slot order");
        return core;
    }
    private static List<ItemEntity> drops(ServerLevel world, BlockPos at) {
        return world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(8));
    }

    static void business(GameTestHelper h, String family, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16));
        var player = actor(world, at); var layout = layout(family, tier); var core = build(h, layout, at, player);
        boolean solar = family.equals("nichirin_circle");
        long capacity = (solar ? GensokyouServerConfig.NICHIRIN_BASE_CAPACITY.get() : GensokyouServerConfig.TSUKIKAGE_BASE_CAPACITY.get()) * (1L << (tier * 2));
        double peak = (solar ? GensokyouServerConfig.NICHIRIN_BASE_RATE_PER_SECOND.get() : GensokyouServerConfig.TSUKIKAGE_BASE_RATE_PER_SECOND.get()) * (1L << (tier * 2));
        h.assertValueEqual(core.getCapacity(), capacity, "original tier-scaled buffer capacity");
        var handler = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP));
        h.assertValueEqual(handler.getSlots(), tier == 0 ? 0 : 4, "T0 has no invented offerings");
        for (int i = 0; i < handler.getSlots(); i++) {
            int id = i;
            var cell = layout.cells().values().stream().filter(c -> c.slot() == id).findFirst().orElseThrow();
            var hit = at.offset(cell.offset()); var stack = new ItemStack(Items.PAPER);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("daycycle-slot-" + i));
            player.setItemInHand(InteractionHand.MAIN_HAND, stack.copy());
            player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(hit), Direction.UP, hit, false));
            h.assertTrue(player.getMainHandItem().isEmpty() && ItemStack.isSameItemSameComponents(handler.getStackInSlot(i), stack), "clicked tray resolves its actual inventory");
            h.assertTrue(ItemStack.isSameItemSameComponents(handler.extractItem(i, 1, false), stack), "distinct offering returned once");
        }
        var menu = new RitualCoreMenu(1, player.getInventory(), at); player.containerMenu = menu;
        h.assertTrue(menu.stillValid(player) && menu.coreSocketShown(), "original menu and battery socket available");
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); core.setBatteryStack(battery);
        // A roof outside the assembly verifies the original time-only contract.
        world.setBlock(at.above(10), Blocks.STONE.defaultBlockState(), FLAGS);
        long originalTime = world.getDayTime();
        try {
            world.setDayTime(solar ? 6000 : 18000);
            tick(core, 20);
            h.assertValueEqual(SpiritCoreItem.getStored(core.batteryStack()), 0L, "disabled generator produces nothing");
            h.assertTrue(menu.clickMenuButton(player, RitualCoreMenu.BUTTON_START), "GUI starts without old template rules");
            long expected = 0;
            for (int phase = 0; phase < 8; phase++) {
                world.setDayTime(phase * 3000L + (solar ? 0 : 12000));
                expected += Math.round(peak * new double[]{0, .5, 1, .5, 0, 0, 0, 0}[phase]);
                tick(core, 20);
                h.assertValueEqual(SpiritCoreItem.getStored(core.batteryStack()), expected, "exact triangular output at each day/night phase");
                h.assertValueEqual(core.getStored(), 0L, "socket charges before buffer");
            }
            var full = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); SpiritCoreItem.receive(full, Long.MAX_VALUE);
            core.setBatteryStack(full); world.setDayTime(solar ? 6000 : 18000); tick(core, 20);
            h.assertValueEqual(core.getStored(), Math.round(peak), "full battery overflows into buffer");
            core.receive(Long.MAX_VALUE); tick(core, 20);
            h.assertValueEqual(core.getStored(), capacity, "full buffer clips excess production");
            long out = RitualBehaviors.get(layout.pattern()).orElseThrow().spiritOutRatePerSecond(world, at, core.activeMatch(), core);
            world.setDayTime(solar ? 18000 : 6000);
            h.assertValueEqual(RitualBehaviors.get(layout.pattern()).orElseThrow().spiritOutRatePerSecond(world, at, core.activeMatch(), core), out, "routing output limit stays static across time");
            h.assertTrue(menu.clickMenuButton(player, RitualCoreMenu.BUTTON_STOP), "GUI stops");
            core.setBatteryStack(new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()));
            tick(core, 20);
            h.assertTrue(SpiritCoreItem.getStored(core.batteryStack()) > 0, "stopped generator still returns cache into battery");
            h.assertValueEqual(core.getStored() + SpiritCoreItem.getStored(core.batteryStack()), capacity, "passive transfer conserves spirit");
        } finally { world.setDayTime(originalTime); }
        Gensokyou.LOGGER.info("[DAYCYCLE-MODEL] {} T{} production/socket/buffer/stop PASS", family, tier);
        h.succeed();
    }

    static void migration(GameTestHelper h, String family, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var layout = layout(family, tier); var core = build(h, layout, at, player); core.receive(321);
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); SpiritCoreItem.receive(battery, Long.MAX_VALUE); core.setBatteryStack(battery);
        List<ItemStack> offerings = new ArrayList<>();
        for (int i = 0; i < layout.slots().size(); i++) {
            var stack = new ItemStack(Items.PAPER); stack.set(DataComponents.CUSTOM_NAME, Component.literal("migration-" + i)); offerings.add(stack);
            ((RitualPedestalBlockEntity) world.getBlockEntity(core.pedestalPositions().get(i))).setHeld(stack.copy());
        }
        var positions = layout.cells().keySet().stream().map(at::offset).toList();
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, positions)); ModelRitualGameTests.reloadBEs(world, positions);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        h.assertValueEqual(core.getStored(), 321L, "buffer survives reload");
        var stale = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP));
        for (int i = 0; i < offerings.size(); i++) h.assertTrue(ItemStack.isSameItemSameComponents(stale.getStackInSlot(i), offerings.get(i)), "offerings survive reload");
        var menu = new RitualCoreMenu(1, player.getInventory(), at); player.containerMenu = menu;
        h.assertTrue(menu.clickMenuButton(player, RitualMigration.BUTTON_MIGRATE), "original GUI migration");
        h.assertTrue(world.getBlockState(at).isAir() && stale.getSlots() == 0, "old assembly and handler invalidated");
        var returned = new ArrayList<>(offerings); returned.add(battery);
        for (var stack : returned) h.assertValueEqual(drops(world, at).stream().map(ItemEntity::getItem).filter(s -> ItemStack.isSameItemSameComponents(s, stack)).mapToInt(ItemStack::getCount).sum(), 1, "each physical item returned once");
        var token = drops(world, at).stream().map(ItemEntity::getItem).filter(s -> s.has(ModDataComponents.RITUAL_MIGRATION.get())).map(s -> s.get(ModDataComponents.RITUAL_MIGRATION.get())).findFirst().orElseThrow();
        var record = MigrationLedger.get(world).record(token.id());
        h.assertValueEqual(record.data().getCompound("Structure"), layout.structure(), "exact versioned model fingerprint");
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        RitualMigration.use(player, at, token);
        var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 20);
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "replay commits");
        h.assertValueEqual(restored.getStored(), 321L, "buffer conserved");
        h.assertTrue(restored.batteryStack().isEmpty() && restored.pedestalPositions().stream().allMatch(p -> ((RitualPedestalBlockEntity) world.getBlockEntity(p)).getHeld().isEmpty()), "physical returns are not duplicated");
        RitualMigration.use(player, at, token); h.assertValueEqual(restored.getStored(), 321L, "spent voucher inert");
        Gensokyou.LOGGER.info("[DAYCYCLE-MODEL] {} T{} reload/migration PASS", family, tier); h.succeed();
    }

    static void protection(GameTestHelper h, String family, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at); var layout = layout(family, tier);
        var packed = fresh(h, layout, at, player);
        var obstacle = layout.targets(at).entrySet().stream().filter(e -> e.getValue().isAir()).findFirst().orElseThrow().getKey();
        world.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed && world.getBlockState(obstacle).is(Blocks.CHEST), "container not overwritten");
        world.setBlock(obstacle, Blocks.STONE.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed, "ordinary obstruction needs confirmation"); RitualMigration.useFresh(player, at, packed);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20); core.receive(987);
        var token = RitualMigration.pack(player, core, s -> {}); var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        try {
            RitualMigration.expand(player, at, record, RitualMigration.expansionPlan(world, at, record), List.of(), s -> { if (s.equals("target_written")) throw new IllegalStateException("daycycle rollback"); });
            h.fail("injected failure did not throw");
        } catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "daycycle rollback", "correct rollback phase"); }
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity && record.stage() == MigrationLedger.Stage.SEALED, "rollback preserves package and voucher");
        RitualMigration.use(player, at, token);
        h.assertValueEqual(((RitualCoreBlockEntity) world.getBlockEntity(at)).getStored(), 987L, "retry restores once"); h.succeed();
    }

    private static void creative(GameTestHelper h) {
        var world = h.getLevel(); var tab = ModCreativeTabs.RITUAL_CORES_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(), true, world.registryAccess()));
        var display = new ArrayList<>(tab.getDisplayItems());
        h.assertValueEqual(display.size(), ModelRitualLayout.all().size(), "every layout appears once");
        for (var family : FAMILIES) {
            int previous = -1;
            for (int tier = 0; tier <= 1; tier++) {
                var layout = layout(family, tier);
                int index = java.util.stream.IntStream.range(0, display.size()).filter(i -> ModelRitualCoreItem.layout(display.get(i)) == layout).findFirst().orElseThrow();
                h.assertTrue(previous < 0 || index == previous + 1, "family grouped in ascending tiers"); previous = index;
                var stack = display.get(index);
                h.assertTrue(stack.is(ModItems.MODEL_RITUAL_CORE.get()) && !stack.has(ModDataComponents.RITUAL_MIGRATION.get()), "fresh shared component core");
                h.assertValueEqual(ModelRitualCoreItem.layout(ItemStack.parse(world.registryAccess(), stack.save(world.registryAccess())).orElseThrow()), layout, "layout component serializes");
            }
        }
        h.succeed();
    }
    private DayCycleModelGameTests() {}
}
