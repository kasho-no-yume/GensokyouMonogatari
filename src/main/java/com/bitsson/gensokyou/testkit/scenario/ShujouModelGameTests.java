package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.item.codex.CodexData;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.ShujouYorokuBehavior;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.*;

/** Real codex settlement, distinct-species billing and migration without legacy templates. */
public final class ShujouModelGameTests {
    private static final String TEMPLATE = "gensokyou_model_only:test/model_ritual";
    private static final int FLAGS = 2 | 16 | 32;

    public static Collection<TestFunction> tiers() {
        List<TestFunction> tests = new ArrayList<>();
        for (int tier = 0; tier <= 2; tier++) {
            int t = tier;
            tests.add(test("t" + t + "_business", h -> business(h, t)));
            tests.add(test("t" + t + "_migration", h -> migration(h, t)));
            tests.add(test("t" + t + "_protection", h -> protection(h, t)));
        }
        tests.add(test("creative", ShujouModelGameTests::creative));
        return tests;
    }

    private static TestFunction test(String name, java.util.function.Consumer<GameTestHelper> body) {
        return new TestFunction("shujouModel", "gensokyou_model_only:shujou_" + name, TEMPLATE, 400, 0, true,
                h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> body.accept(h)));
    }

    private static ModelRitualLayout layout(int tier) {
        return ModelRitualLayout.byId("gensokyou:shujou_yoroku" + (tier == 0 ? "" : "_t" + tier));
    }

    private static void tick(RitualCoreBlockEntity core, int count) {
        for (int i = 0; i < count; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }

    private static FakePlayer actor(ServerLevel world, BlockPos at) {
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "shujou-model"));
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
        h.assertTrue(RitualPatternLoader.all().isEmpty(), "legacy templates are absent");
        RitualMigration.useFresh(player, at, fresh(h, tier, at, player));
        h.assertTrue(h.getLevel().getBlockEntity(at) instanceof RitualCoreBlockEntity, "confirmed preview unfolds");
        var core = (RitualCoreBlockEntity) h.getLevel().getBlockEntity(at); tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "independent model forms");
        h.assertValueEqual(core.activeMatch().patternId(), RitualBehaviors.SHUJOU, "original chronicle identity");
        h.assertValueEqual(core.pedestalPositions(), layout(tier).pedestalPositions(at), "stable authored book order");
        h.assertValueEqual(core.getCapacity(), ShujouYorokuBehavior.capacity(tier), "original capacity");
        return core;
    }

    private static RitualPedestalBlockEntity pedestal(ServerLevel world, BlockPos pos) {
        return (RitualPedestalBlockEntity) world.getBlockEntity(pos);
    }

    public static ItemStack codex(int index, String species, int captured) {
        var stack = new ItemStack(ModItems.CODEX_OF_BEINGS.get());
        stack.set(ModDataComponents.CODEX_DATA.get(), new CodexData(Optional.of(ResourceLocation.parse(species)), captured, false));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("chronicle-" + index));
        return stack;
    }

    private static ItemStack codex(int index) { return codex(index, "minecraft:cow", 20); }
    private static List<ItemEntity> drops(ServerLevel world, BlockPos at) {
        return world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(10));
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
            player.setPos(point.x, point.y, point.z + 1); player.setItemInHand(InteractionHand.MAIN_HAND, codex(i));
            player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(point, Direction.UP, hit, false));
            h.assertTrue(player.getMainHandItem().isEmpty() && ItemStack.isSameItemSameComponents(pedestal(world, hit).getHeld(), codex(i)), "each real desk takes its distinct codex");
            player.gameMode.useItemOn(player, world, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                    new BlockHitResult(point, Direction.UP, hit, false));
            h.assertTrue(ItemStack.isSameItemSameComponents(player.getMainHandItem(), codex(i)) && pedestal(world, hit).getHeld().isEmpty(), "each book can be taken back");
            pedestal(world, hit).setHeld(codex(i)); player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        pedestal(world, core.pedestalPositions().get(slots - 1)).setHeld(codex(slots - 1, "minecraft:chicken", 20));
        pedestal(world, core.pedestalPositions().get(slots - 2)).setHeld(codex(slots - 2, "minecraft:pig", 19));
        var before = core.pedestalPositions().stream().map(p -> pedestal(world, p).getHeld().copy()).toList();
        h.assertValueEqual(ShujouYorokuBehavior.countValidCodexes(world, core.activeMatch()), slots - 1, "incomplete capture excluded");
        h.assertValueEqual(ShujouYorokuBehavior.scanSpecies(world, core.activeMatch()),
                List.of(ResourceLocation.parse("minecraft:cow"), ResourceLocation.parse("minecraft:chicken")), "duplicate species retain authored order");
        player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        var menu = new RitualCoreMenu(1, player.getInventory(), at); player.containerMenu = menu;
        h.assertTrue(menu.coreSocketShown() && menu.clickMenuButton(player, RitualCoreMenu.BUTTON_START), "original menu starts the business");
        long cost = ShujouYorokuBehavior.totalCost(tier, 2);
        core.receive(cost - 1); tick(core, 1);
        h.assertTrue(core.isEnabled() && core.getStored() == cost - 1 && drops(world, at).isEmpty(), "shortage stalls the entire cycle");
        core.receive(1); tick(core, 1);
        h.assertValueEqual(core.getStored(), 0L, "only two distinct full species are charged");
        h.assertTrue(count(world, at, Items.BEEF) > 0 && count(world, at, Items.CHICKEN) > 0, "real cow and chicken death loot produced");
        int mult = ShujouYorokuBehavior.l2Multiplier(tier);
        h.assertTrue(drops(world, at).stream().allMatch(e -> e.getItem().getCount() % mult == 0), "tier-II output multiplier applied");
        var client = new RitualCoreBlockEntity(at, core.getBlockState());
        client.loadWithComponents(core.getUpdateTag(world.registryAccess()), world.registryAccess());
        h.assertTrue(client.renderState().kind() == RitualRenderState.KIND_SACRIFICE && client.renderState().period() == 5, "actual purple settlement pillar synced");
        for (int i = 0; i < slots; i++) h.assertTrue(ItemStack.isSameItemSameComponents(pedestal(world, core.pedestalPositions().get(i)).getHeld(), before.get(i)), "full and partial codices preserved");
        long produced = drops(world, at).stream().mapToLong(e -> e.getItem().getCount()).sum(); tick(core, 20);
        h.assertValueEqual(drops(world, at).stream().mapToLong(e -> e.getItem().getCount()).sum(), produced, "cooldown prevents duplicate settlement");
        h.assertTrue(menu.clickMenuButton(player, RitualCoreMenu.BUTTON_STOP), "stop succeeds");
        var battery = new ItemStack(ModItems.SPIRIT_CORES.get(2).get()); SpiritCoreItem.receive(battery, Long.MAX_VALUE);
        long charge = SpiritCoreItem.getStored(battery); core.setBatteryStack(battery); core.setActionCooldown(0); tick(core, 20);
        h.assertTrue(core.getStored() == 0 && SpiritCoreItem.getStored(battery) == charge, "stopped model preserves socket charge without implicit cache refill");
        h.assertTrue(menu.clickMenuButton(player, RitualCoreMenu.BUTTON_START), "model restarts with socket power"); tick(core, 1);
        h.assertValueEqual(SpiritCoreItem.getStored(battery), charge - cost, "settlement charges the socket directly");
        h.assertValueEqual(core.getStored(), 0L, "direct socket payment does not create cache power");
        h.assertTrue(menu.clickMenuButton(player, RitualCoreMenu.BUTTON_STOP), "stop after socket settlement");
        core.setBatteryStack(ItemStack.EMPTY); core.receive(321); long stored = core.getStored(); core.setActionCooldown(123);
        var positions = layout.cells().keySet().stream().map(at::offset).toList();
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, positions)); ModelRitualGameTests.reloadBEs(world, positions);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 1);
        h.assertTrue(!core.isEnabled() && core.getStored() == stored && core.actionCooldown() == 122, "buffer/stop/cooldown survive reload");
        Gensokyou.LOGGER.info("[SHUJOU-MODEL] T{} codex/dedup/cost/loot/pillar/socket/reload PASS", tier); h.succeed();
    }

    private static void migration(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = layout(tier); core.receive(321);
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); SpiritCoreItem.receive(battery, Long.MAX_VALUE); core.setBatteryStack(battery);
        long initialPower = 321 + SpiritCoreItem.getStored(battery);
        for (int i = 0; i < layout.slots().size(); i++) pedestal(world, core.pedestalPositions().get(i)).setHeld(codex(i));
        var positions = layout.cells().keySet().stream().map(at::offset).toList();
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, positions)); ModelRitualGameTests.reloadBEs(world, positions);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        h.assertValueEqual(core.getStored() + SpiritCoreItem.getStored(core.batteryStack()), initialPower, "reload conserves socket and buffer");
        long stored = core.getStored(); var returnedBattery = core.batteryStack().copy();
        var stale = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP));
        h.assertValueEqual(stale.getSlots(), layout.slots().size(), "shared 4/8/12-slot automation");
        for (int i = 0; i < stale.getSlots(); i++) h.assertTrue(ItemStack.isSameItemSameComponents(stale.getStackInSlot(i), codex(i)), "distinct book components survive reload");
        var part = layout.cells().values().stream().filter(c -> c.slot() < 0 && c.offeringHits().isEmpty() && !c.offset().equals(BlockPos.ZERO)).findFirst().orElseThrow();
        var other = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at.offset(part.offset()), Direction.NORTH));
        h.assertValueEqual(stale.extractItem(0, 1, false).getCount() + other.extractItem(0, 1, false).getCount(), 1, "parts cannot duplicate the last book");
        pedestal(world, core.pedestalPositions().getFirst()).setHeld(codex(0));
        var tray = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, core.pedestalPositions().getFirst(), Direction.UP));
        h.assertTrue(tray.getSlots() == 1 && tray.insertItem(0, codex(0), false).getCount() == 1, "single-book desk capacity");
        player.containerMenu = new RitualCoreMenu(1, player.getInventory(), at);
        h.assertTrue(player.containerMenu.clickMenuButton(player, RitualMigration.BUTTON_MIGRATE), "original GUI migration");
        h.assertTrue(world.getBlockState(at).isAir() && stale.getSlots() == 0 && other.getSlots() == 0, "old core and proxy handlers invalidated");
        h.assertTrue(tray.extractItem(0, 1, false).isEmpty(), "stale desk cannot duplicate a returned book");
        var returned = drops(world, at);
        for (int i = 0; i < layout.slots().size(); i++) {
            var input = codex(i);
            h.assertValueEqual(returned.stream().map(ItemEntity::getItem).filter(s -> ItemStack.isSameItemSameComponents(s, input)).mapToInt(ItemStack::getCount).sum(), 1, "each distinct codex returned once");
        }
        h.assertValueEqual(returned.stream().map(ItemEntity::getItem).filter(s -> ItemStack.isSameItemSameComponents(s, returnedBattery)).mapToInt(ItemStack::getCount).sum(), 1, "socket core returned with charge");
        var token = returned.stream().map(ItemEntity::getItem).filter(s -> s.has(ModDataComponents.RITUAL_MIGRATION.get())).map(s -> s.get(ModDataComponents.RITUAL_MIGRATION.get())).findFirst().orElseThrow();
        var record = MigrationLedger.get(world).record(token.id());
        h.assertValueEqual(record.data().getCompound("Structure"), layout.structure(), "version and fingerprint sealed");
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        RitualMigration.use(player, at, token); var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 20);
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "restore commits");
        h.assertValueEqual(restored.getStored(), stored, "buffer conserved");
        h.assertTrue(!restored.isEnabled() && restored.batteryStack().isEmpty() && restored.pedestalPositions().stream().allMatch(p -> pedestal(world, p).getHeld().isEmpty()), "restore is stopped and never duplicates returned books");
        RitualMigration.use(player, at, token); h.assertValueEqual(restored.getStored(), stored, "voucher cannot replay twice");
        Gensokyou.LOGGER.info("[SHUJOU-MODEL] T{} reload/migration/accounting PASS", tier); h.succeed();
    }

    private static void protection(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at); var layout = layout(tier);
        var packed = fresh(h, tier, at, player);
        var obstacle = layout.targets(at).entrySet().stream().filter(e -> e.getValue().isAir()).findFirst().orElseThrow().getKey();
        world.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed && world.getBlockState(obstacle).is(Blocks.CHEST), "container conflict protected");
        world.setBlock(obstacle, Blocks.STONE.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed, "ordinary obstacle requires second confirmation");
        RitualMigration.useFresh(player, at, packed);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20); core.receive(987);
        var token = RitualMigration.pack(player, core, s -> {}); var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        try {
            RitualMigration.expand(player, at, record, RitualMigration.expansionPlan(world, at, record), List.of(), phase -> { if (phase.equals("target_written")) throw new IllegalStateException("shujou rollback"); });
            h.fail("injected failure did not throw");
        } catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "shujou rollback", "correct rollback phase"); }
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
            h.assertTrue(stack.is(ModItems.MODEL_RITUAL_CORE.get()) && !stack.has(ModDataComponents.RITUAL_MIGRATION.get()), "fresh shared core without world state");
            h.assertValueEqual(ModelRitualCoreItem.layout(ItemStack.parse(world.registryAccess(), stack.save(world.registryAccess())).orElseThrow()), layout, "layout component serialization");
        }
        h.succeed();
    }
    private ShujouModelGameTests() {}
}
