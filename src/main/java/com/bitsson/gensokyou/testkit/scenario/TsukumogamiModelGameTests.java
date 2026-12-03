package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.TsukumogamiBehavior;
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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;

import java.util.*;

/** Original serial fuel business, authored slots and durable model migration at every tier. */
@GameTestHolder("gensokyou_tsukumogami")
@PrefixGameTestTemplate(false)
public final class TsukumogamiModelGameTests {
    private static final String TEMPLATE = "gensokyou_tsukumogami:test/model_ritual";
    private static final int FLAGS = 2 | 16 | 32;

    @GameTestGenerator public static Collection<TestFunction> tiers() {
        List<TestFunction> tests = new ArrayList<>();
        for (int tier = 0; tier <= 2; tier++) {
            int t = tier;
            tests.add(new TestFunction("tsukumogamiModel", "gensokyou_tsukumogami:t" + t + "_business", TEMPLATE, 400, 0, true, h -> business(h, t)));
            tests.add(new TestFunction("tsukumogamiModel", "gensokyou_tsukumogami:t" + t + "_migration", TEMPLATE, 400, 0, true, h -> migration(h, t)));
            tests.add(new TestFunction("tsukumogamiModel", "gensokyou_tsukumogami:t" + t + "_protection", TEMPLATE, 400, 0, true, h -> protection(h, t)));
        }
        tests.add(new TestFunction("tsukumogamiModel", "gensokyou_tsukumogami:creative", TEMPLATE, 400, 0, true, TsukumogamiModelGameTests::creative));
        return tests;
    }
    static ModelRitualLayout layout(int tier) {
        return ModelRitualLayout.byId("gensokyou:tsukumogami_mound" + (tier == 0 ? "" : "_t" + tier));
    }
    private static void tick(RitualCoreBlockEntity core, int count) {
        for (int i = 0; i < count; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }
    private static TsukumogamiState state(RitualCoreBlockEntity core) { return (TsukumogamiState) core.behaviorState(); }
    private static FakePlayer actor(ServerLevel world, BlockPos at) {
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "tsukumogami-model"));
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
        h.assertTrue(player.getMainHandItem().isEmpty() && packed.token() == null, "exactly one stateless survival core");
        h.assertValueEqual(ModelRitualCoreItem.layout(packed.packageStack()), layout, "preview preserves layout component");
        return packed;
    }
    private static RitualCoreBlockEntity build(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        RitualMigration.useFresh(player, at, fresh(h, tier, at, player));
        h.assertTrue(h.getLevel().getBlockEntity(at) instanceof RitualCoreBlockEntity, "confirmed preview unfolds");
        var core = (RitualCoreBlockEntity) h.getLevel().getBlockEntity(at); tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "model forms independently");
        h.assertValueEqual(core.activeMatch().patternId(), RitualBehaviors.TSUKUMOGAMI, "original business identity");
        h.assertValueEqual(core.pedestalPositions(), layout(tier).pedestalPositions(at), "authored serial scan order");
        h.assertValueEqual(core.getCapacity(), TsukumogamiBehavior.capacity(tier), "original capacity");
        return core;
    }
    private static RitualPedestalBlockEntity pedestal(ServerLevel world, BlockPos pos) { return (RitualPedestalBlockEntity) world.getBlockEntity(pos); }

    static void business(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = layout(tier);
        var menu = new RitualCoreMenu(1, player.getInventory(), at); player.containerMenu = menu;
        h.assertTrue(menu.coreSocketShown() && menu.clickMenuButton(player, RitualCoreMenu.BUTTON_START), "original menu and socket");
        tick(core, 20); h.assertValueEqual(core.getStored(), 0L, "no fuel produces nothing");
        for (int i = 0; i < layout.slots().size(); i++) {
            var hit = at.offset(layout.logicalSlotAt(i).cell());
            var stack = new ItemStack(i == 0 ? Items.ARCHER_POTTERY_SHERD : i == 1 ? Items.MUSIC_DISC_13 : Items.PAPER);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("fuel-slot-" + i));
            player.setItemInHand(InteractionHand.MAIN_HAND, stack.copy());
            player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(hit), Direction.UP, hit, false));
            h.assertTrue(player.getMainHandItem().isEmpty() && ItemStack.isSameItemSameComponents(pedestal(world, hit).getHeld(), stack), "each tray addresses its own inventory");
        }
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); core.setBatteryStack(battery); tick(core, 20);
        h.assertTrue(pedestal(world, core.pedestalPositions().getFirst()).getHeld().isEmpty(), "first sherd consumed at ignition");
        h.assertTrue(pedestal(world, core.pedestalPositions().get(1)).getHeld().is(Items.MUSIC_DISC_13), "second fuel waits for serial batch");
        h.assertValueEqual(state(core).slots().size(), 1, "one central furnace batch");
        h.assertValueEqual(state(core).slots().getFirst().slotIndex, 0, "source slot retained");
        h.assertValueEqual(core.getStored() + SpiritCoreItem.getStored(battery), TsukumogamiBehavior.ratePerSlotPerSecond(tier), "exact production and socket transfer");
        h.assertTrue(SpiritCoreItem.getStored(battery) > 0, "real battery charged");
        core.setBatteryStack(ItemStack.EMPTY);
        int remaining = state(core).slots().getFirst().remainingTicks; long stored = core.getStored();
        menu.clickMenuButton(player, RitualCoreMenu.BUTTON_STOP); tick(core, 20);
        h.assertValueEqual(state(core).slots().getFirst().remainingTicks, remaining, "stop freezes batch");
        h.assertValueEqual(core.getStored(), stored, "stop produces nothing");
        var saved = core.saveWithFullMetadata(world.registryAccess());
        var loaded = BlockEntity.loadStatic(at, core.getBlockState(), saved, world.registryAccess());
        world.removeBlockEntity(at); world.setBlockEntity(loaded); core = (RitualCoreBlockEntity) loaded; tick(core, 20);
        h.assertValueEqual(state(core).slots().getFirst().remainingTicks, remaining, "batch survives NBT reload");
        menu.clickMenuButton(player, RitualCoreMenu.BUTTON_START);
        state(core).slots().getFirst().remainingTicks = 1; tick(core, 1);
        h.assertTrue(state(core).slots().getFirst().fuelIcon.is(Items.MUSIC_DISC_13), "same-tick serial handover");
        h.assertTrue(pedestal(world, core.pedestalPositions().get(1)).getHeld().isEmpty(), "next fuel consumed once");
        tick(core, 20);
        var replica = new RitualCoreBlockEntity(at, core.getBlockState());
        replica.loadWithComponents(core.getUpdateTag(world.registryAccess()), world.registryAccess());
        h.assertTrue(replica.renderState().enabled() && replica.renderState().movingMask() != 0, "client receives actual burning state");
        core.receive(Long.MAX_VALUE); state(core).slots().getFirst().remainingTicks = 1; tick(core, 20);
        h.assertTrue(state(core).slots().isEmpty(), "full buffer finishes batch then stalls");
        for (int i = 2; i < layout.slots().size(); i++) h.assertTrue(pedestal(world, core.pedestalPositions().get(i)).getHeld().is(Items.PAPER), "nonfuel untouched");
        long routed = core.extractRouted(Long.MAX_VALUE) + core.extractRouted(Long.MAX_VALUE);
        h.assertValueEqual(routed, TsukumogamiBehavior.outRatePerSecond(tier), "independent routed output budget");
        Gensokyou.LOGGER.info("[TSUKUMOGAMI-MODEL] T{} fuel/order/socket/reload PASS", tier); h.succeed();
    }

    static void migration(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = layout(tier); core.receive(321);
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); SpiritCoreItem.receive(battery, Long.MAX_VALUE); core.setBatteryStack(battery);
        List<ItemStack> offerings = new ArrayList<>();
        for (int i = 0; i < layout.slots().size(); i++) {
            var stack = new ItemStack(Items.PAPER); stack.set(DataComponents.CUSTOM_NAME, Component.literal("migration-slot-" + i)); offerings.add(stack);
            pedestal(world, core.pedestalPositions().get(i)).setHeld(stack.copy());
        }
        var positions = layout.cells().keySet().stream().map(at::offset).toList();
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, positions)); ModelRitualGameTests.reloadBEs(world, positions);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        var stale = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP));
        h.assertValueEqual(stale.getSlots(), offerings.size(), "4/8/12-slot shared automation");
        for (int i = 0; i < offerings.size(); i++) h.assertTrue(ItemStack.isSameItemSameComponents(stale.getStackInSlot(i), offerings.get(i)), "distinct slots survive reload");
        var part = layout.cells().values().stream().filter(c -> c.slot() < 0 && !c.offset().equals(BlockPos.ZERO)).findFirst().orElseThrow();
        var other = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at.offset(part.offset()), Direction.NORTH));
        h.assertValueEqual(stale.extractItem(0, 1, false).getCount() + other.extractItem(0, 1, false).getCount(), 1, "parts cannot duplicate last item");
        pedestal(world, core.pedestalPositions().getFirst()).setHeld(offerings.getFirst().copy());
        var tray = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, core.pedestalPositions().getFirst(), Direction.UP));
        h.assertValueEqual(tray.getSlots(), 1, "real tray exposes only its own slot");
        player.containerMenu = new RitualCoreMenu(1, player.getInventory(), at);
        h.assertTrue(player.containerMenu.clickMenuButton(player, RitualMigration.BUTTON_MIGRATE), "original GUI migration");
        h.assertTrue(world.getBlockState(at).isAir() && stale.getSlots() == 0 && other.getSlots() == 0, "old assembly handlers invalidated");
        h.assertTrue(tray.extractItem(0, 1, false).isEmpty(), "stale tray cannot duplicate returned inventory");
        var drops = world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(8));
        for (var stack : offerings) h.assertValueEqual(drops.stream().map(ItemEntity::getItem).filter(s -> ItemStack.isSameItemSameComponents(s, stack)).mapToInt(ItemStack::getCount).sum(), 1, "each offering returned exactly once");
        h.assertValueEqual(drops.stream().map(ItemEntity::getItem).filter(s -> ItemStack.isSameItemSameComponents(s, battery)).mapToInt(ItemStack::getCount).sum(), 1, "battery returned once with its charge");
        var token = drops.stream().map(ItemEntity::getItem).filter(s -> s.has(ModDataComponents.RITUAL_MIGRATION.get())).map(s -> s.get(ModDataComponents.RITUAL_MIGRATION.get())).findFirst().orElseThrow();
        var record = MigrationLedger.get(world).record(token.id());
        h.assertValueEqual(record.data().getCompound("Structure"), layout.structure(), "exact layout version and fingerprint");
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        RitualMigration.use(player, at, token);
        var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 20);
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "restore commits");
        h.assertValueEqual(restored.getStored(), 321L, "cache conserved");
        h.assertTrue(restored.batteryStack().isEmpty() && restored.pedestalPositions().stream().allMatch(p -> pedestal(world, p).getHeld().isEmpty()), "returned inventories not duplicated");
        RitualMigration.use(player, at, token); h.assertValueEqual(restored.getStored(), 321L, "voucher cannot replay twice");
        Gensokyou.LOGGER.info("[TSUKUMOGAMI-MODEL] T{} reload/migration PASS", tier); h.succeed();
    }

    static void protection(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at); var layout = layout(tier);
        var packed = fresh(h, tier, at, player);
        var obstacle = layout.targets(at).entrySet().stream().filter(e -> e.getValue().isAir()).findFirst().orElseThrow().getKey();
        world.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed && world.getBlockState(obstacle).is(Blocks.CHEST), "container conflict protected");
        world.setBlock(obstacle, Blocks.STONE.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed, "ordinary conflict needs confirmation");
        RitualMigration.useFresh(player, at, packed);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20); core.receive(987);
        var token = RitualMigration.pack(player, core, s -> {}); var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        try {
            RitualMigration.expand(player, at, record, RitualMigration.expansionPlan(world, at, record), List.of(), s -> { if (s.equals("target_written")) throw new IllegalStateException("tsukumogami rollback"); });
            h.fail("injected failure did not throw");
        } catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "tsukumogami rollback", "correct rollback phase"); }
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity && record.stage() == MigrationLedger.Stage.SEALED, "rollback preserves package and voucher");
        RitualMigration.use(player, at, token);
        h.assertValueEqual(((RitualCoreBlockEntity) world.getBlockEntity(at)).getStored(), 987L, "retry restores once"); h.succeed();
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
            h.assertValueEqual(ModelRitualCoreItem.layout(ItemStack.parse(world.registryAccess(), stack.save(world.registryAccess())).orElseThrow()), layout, "layout component serializes");
        }
        h.succeed();
    }
    private TsukumogamiModelGameTests() {}
}
