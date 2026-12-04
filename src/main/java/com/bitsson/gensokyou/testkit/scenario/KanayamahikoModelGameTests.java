package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.KanayamahikoBehavior;
import com.bitsson.gensokyou.ritual.behavior.KanayamahikoSmelting;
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
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.*;

/** Real furnace/smoker/blast-furnace jobs, 32 independent trays and migration without old templates. */
public final class KanayamahikoModelGameTests {
    private static final int FLAGS = 2 | 16 | 32;

    public static Collection<TestFunction> tiers() {
        List<TestFunction> tests = new ArrayList<>();
        for (int tier = 0; tier <= 2; tier++) {
            int t = tier;
            tests.add(test("t" + t + "_business", h -> business(h, t)));
            tests.add(test("t" + t + "_special", h -> special(h, t)));
            tests.add(test("t" + t + "_migration", h -> migration(h, t)));
            tests.add(test("t" + t + "_protection", h -> protection(h, t)));
        }
        tests.add(test("creative", KanayamahikoModelGameTests::creative));
        tests.add(test("t2_walk", KanayamahikoModelGameTests::walk));
        return tests;
    }

    private static TestFunction test(String name, java.util.function.Consumer<GameTestHelper> body) {
        return new TestFunction("kanayamahikoModel", "gensokyou_model_only:kanayamahiko_" + name,
                "gensokyou_model_only:test/model_ritual", 400, 0, true,
                h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> body.accept(h)));
    }

    public static ModelRitualLayout layout(int tier) {
        return ModelRitualLayout.byId("gensokyou:kanayamahiko_forge" + (tier == 0 ? "" : "_t" + tier));
    }

    private static void tick(RitualCoreBlockEntity core, int count) {
        for (int i = 0; i < count; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }

    private static FakePlayer actor(ServerLevel world, BlockPos at) {
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "forge-model"));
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
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity, "shared component core places a preview");
        h.assertTrue(player.getMainHandItem().isEmpty(), "exactly one fresh survival core consumed");
        return (PackedRitualBlockEntity) world.getBlockEntity(at);
    }

    private static RitualCoreBlockEntity build(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        h.assertTrue(RitualPatternLoader.all().isEmpty(), "legacy templates absent");
        RitualMigration.useFresh(player, at, fresh(h, tier, at, player));
        h.assertTrue(h.getLevel().getBlockEntity(at) instanceof RitualCoreBlockEntity, "confirmed preview unfolds");
        var core = (RitualCoreBlockEntity) h.getLevel().getBlockEntity(at); tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "model forms independently");
        h.assertValueEqual(core.activeMatch().patternId(), RitualBehaviors.KANAYAMAHIKO, "existing forge identity");
        h.assertValueEqual(core.pedestalPositions(), layout(tier).pedestalPositions(at), "authored input and auxiliary order");
        h.assertValueEqual(core.getCapacity(), KanayamahikoSmelting.capacity(tier), "existing tier capacity");
        return core;
    }

    private static RitualPedestalBlockEntity pedestal(ServerLevel world, BlockPos pos) {
        return (RitualPedestalBlockEntity) world.getBlockEntity(pos);
    }

    private static List<ItemEntity> drops(ServerLevel world, BlockPos at) {
        return world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(10));
    }

    private static long count(ServerLevel world, BlockPos at, Item item) {
        return drops(world, at).stream().map(ItemEntity::getItem).filter(s -> s.is(item)).mapToLong(ItemStack::getCount).sum();
    }

    private static Item input(int index) {
        return switch (index % 3) { case 0 -> Items.COBBLESTONE; case 1 -> Items.RAW_IRON; default -> Items.PORKCHOP; };
    }

    private static ItemStack named(int index) {
        var stack = new ItemStack(input(index));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("forge-tray-" + index));
        return stack;
    }

    private static void business(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = layout(tier); int slots = layout.slots().size();
        // Vanilla also supplies smelting for raw iron and pork. Temporarily remove
        // those two preferred matches so the actual vanilla blasting/smoking
        // recipes run through their fallback paths. Restore the manager in finally.
        var manager = world.getRecipeManager(); var original = List.copyOf(manager.getRecipes());
        var preferred = manager.getAllRecipesFor(RecipeType.SMELTING).stream()
                .filter(r -> r.value().matches(new SingleRecipeInput(new ItemStack(Items.RAW_IRON)), world)
                        || r.value().matches(new SingleRecipeInput(new ItemStack(Items.PORKCHOP)), world))
                .map(RecipeHolder::id).collect(java.util.stream.Collectors.toSet());
        try {
            manager.replaceRecipes(original.stream().filter(r -> !preferred.contains(r.id())).toList());
            for (int i = 0; i < slots; i++) {
                var slot = layout.logicalSlotAt(i); var pos = at.offset(slot.cell());
                var point = Vec3.atLowerCornerOf(at).add(.5 + slot.x() / 16, slot.y() / 16, .5 + slot.z() / 16);
                player.setPos(point.x, point.y, point.z + 1); player.setItemInHand(InteractionHand.MAIN_HAND, named(i));
                var hit = new BlockHitResult(point, Direction.UP, pos, false);
                player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
                h.assertTrue(player.getMainHandItem().isEmpty() && ItemStack.isSameItemSameComponents(pedestal(world, pos).getHeld(), named(i)), "distinct input reaches its real tray");
                player.gameMode.useItemOn(player, world, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
                h.assertTrue(ItemStack.isSameItemSameComponents(player.getMainHandItem(), named(i)) && pedestal(world, pos).getHeld().isEmpty(), "each input comes back from the same tray");
                pedestal(world, pos).setHeld(new ItemStack(input(i)));
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
            var menu = new RitualCoreMenu(1, player.getInventory(), at); player.containerMenu = menu;
            h.assertTrue(menu.coreSocketShown() && menu.clickMenuButton(player, RitualCoreMenu.BUTTON_START), "original menu starts forge");
            tick(core, 1);
            h.assertValueEqual(core.kanayamahikoSession().jobs().size(), slots, "all trays create independent jobs");
            h.assertTrue(core.kanayamahikoSession().jobs().stream().allMatch(j -> j.state() == KanayamahikoSmeltSession.State.PAUSED && j.elapsedTicks() == 0), "power shortage pauses without consuming inputs");
            h.assertTrue(!new KanayamahikoBehavior().buildRenderState(core.activeMatch(), core).forgeBurning(), "paused jobs do not burn");
            long stored = core.receive(Long.MAX_VALUE); tick(core, 1);
            var sources = EnumSet.noneOf(KanayamahikoSmeltSession.Source.class);
            core.kanayamahikoSession().jobs().forEach(j -> sources.add(j.source()));
            h.assertValueEqual(sources, EnumSet.of(KanayamahikoSmeltSession.Source.SMELTING, KanayamahikoSmeltSession.Source.BLASTING, KanayamahikoSmeltSession.Source.SMOKING), "all three real vanilla recipe types executed");
            var state = new KanayamahikoBehavior().buildRenderState(core.activeMatch(), core);
            h.assertTrue(state.forgeBurning() && state.channelCount() == slots && state.forgePedestalBurning(slots - 1), "last tray, including T2 slot 31, has a synced burning channel");
            int duration = KanayamahikoSmelting.durationTicks(tier); tick(core, duration - 1);
            h.assertTrue(core.kanayamahikoSession().jobs().isEmpty() && core.pedestalPositions().stream().allMatch(p -> pedestal(world, p).getHeld().isEmpty()), "all jobs consume exactly one input");
            long cost = slots * (KanayamahikoSmelting.drainPerSecond(tier) * duration / 20);
            h.assertValueEqual(core.getStored(), stored - cost, "fractional tick billing conserves spirit");
            h.assertValueEqual(count(world, at, Items.STONE), (long) (slots + 2) / 3, "furnace output");
            h.assertValueEqual(count(world, at, Items.IRON_INGOT), (long) (slots + 1) / 3, "blast-furnace output, raw ore is not doubled");
            h.assertValueEqual(count(world, at, Items.COOKED_PORKCHOP), (long) slots / 3, "smoker output");
            tick(core, 20); h.assertValueEqual(drops(world, at).stream().mapToInt(e -> e.getItem().getCount()).sum(), slots, "no duplicate settlement");
            h.assertTrue(menu.clickMenuButton(player, RitualCoreMenu.BUTTON_STOP), "original stop button");
            Gensokyou.LOGGER.info("[KANAYAMAHIKO-MODEL] T{} trays={} vanilla-types=3 cost={} PASS", tier, slots, cost);
        } finally { manager.replaceRecipes(original); }
        h.succeed();
    }

    private static void special(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var peds = core.pedestalPositions();
        pedestal(world, peds.getFirst()).setHeld(new ItemStack(ModItems.SPIRIT_IRON_ORE.get()));
        pedestal(world, peds.get(1)).setHeld(new ItemStack(ModItems.ROUGH_SPIRIT_IRON_ORE.get()));
        core.receive(Long.MAX_VALUE); long stored = core.getStored(); core.setEnabled(true); tick(core, 1);
        h.assertTrue(core.kanayamahikoSession().jobs().size() == 2 && core.kanayamahikoSession().jobs().stream().allMatch(j -> j.state() == KanayamahikoSmeltSession.State.WAITING), "special ores wait for charcoal without charge");
        h.assertValueEqual(core.getStored(), stored, "waiting is free");
        pedestal(world, peds.get(peds.size() - 2)).setHeld(new ItemStack(ModItems.SPIRIT_CHARCOAL.get()));
        pedestal(world, peds.getLast()).setHeld(new ItemStack(ModItems.SPIRIT_CHARCOAL.get()));
        tick(core, KanayamahikoSmelting.durationTicks(tier));
        h.assertValueEqual(count(world, at, ModItems.SPIRIT_IRON.get()), 3L, "block ore doubles; rough ore produces one");
        h.assertTrue(peds.stream().allMatch(p -> pedestal(world, p).getHeld().isEmpty()), "two primaries and two authored-order auxiliaries consumed once");
        h.assertValueEqual(core.getStored(), stored - 2 * (KanayamahikoSmelting.drainPerSecond(tier) * KanayamahikoSmelting.durationTicks(tier) / 20), "special jobs use existing tier billing");
        h.succeed();
    }

    private static void migration(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = layout(tier);
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); SpiritCoreItem.receive(battery, Long.MAX_VALUE);
        long initialPower = 321 + SpiritCoreItem.getStored(battery);
        core.setBatteryStack(battery); core.receive(321);
        for (int i = 0; i < layout.slots().size(); i++) pedestal(world, core.pedestalPositions().get(i)).setHeld(named(i));
        var cells = layout.cells().keySet().stream().map(at::offset).toList();
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, cells)); ModelRitualGameTests.reloadBEs(world, cells);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        long stored = core.getStored(); var returnedBattery = core.batteryStack().copy();
        h.assertValueEqual(stored + SpiritCoreItem.getStored(returnedBattery), initialPower, "reload preserves socket and cache even while passively filling");
        var stale = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP));
        h.assertValueEqual(stale.getSlots(), layout.slots().size(), "automation covers every tray");
        for (int i = 0; i < stale.getSlots(); i++) h.assertTrue(ItemStack.isSameItemSameComponents(stale.getStackInSlot(i), named(i)), "components and order survive reload");
        var tray = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, core.pedestalPositions().getLast(), Direction.UP));
        player.containerMenu = new RitualCoreMenu(1, player.getInventory(), at);
        h.assertTrue(player.containerMenu.clickMenuButton(player, RitualMigration.BUTTON_MIGRATE), "original GUI migration");
        h.assertTrue(world.getBlockState(at).isAir() && stale.getSlots() == 0 && tray.extractItem(0, 1, false).isEmpty(), "stale automation cannot duplicate returned inputs");
        for (int i = 0; i < layout.slots().size(); i++) {
            var expected = named(i);
            h.assertValueEqual(drops(world, at).stream().map(ItemEntity::getItem).filter(s -> ItemStack.isSameItemSameComponents(s, expected)).mapToInt(ItemStack::getCount).sum(), 1, "each input returned exactly once");
        }
        h.assertValueEqual(drops(world, at).stream().map(ItemEntity::getItem).filter(s -> ItemStack.isSameItemSameComponents(s, returnedBattery)).mapToInt(ItemStack::getCount).sum(), 1, "charged socket returned once");
        var token = drops(world, at).stream().map(ItemEntity::getItem).filter(s -> s.has(ModDataComponents.RITUAL_MIGRATION.get())).map(s -> s.get(ModDataComponents.RITUAL_MIGRATION.get())).findFirst().orElseThrow();
        var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        RitualMigration.use(player, at, token); var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 20);
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "restore commits");
        h.assertTrue(restored.getStored() == stored && !restored.isEnabled() && restored.batteryStack().isEmpty() && restored.kanayamahikoSession().jobs().isEmpty(), "stopped empty forge restores only its cache");
        h.assertTrue(restored.pedestalPositions().stream().allMatch(p -> pedestal(world, p).getHeld().isEmpty()), "returned inputs are not cloned on restore");
        RitualMigration.use(player, at, token); h.assertValueEqual(restored.getStored(), stored, "voucher cannot replay"); h.succeed();
    }

    private static void protection(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at); var layout = layout(tier);
        var packed = fresh(h, tier, at, player);
        var obstacle = layout.targets(at).entrySet().stream().filter(e -> e.getValue().isAir()).findFirst().orElseThrow().getKey();
        world.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed && world.getBlockState(obstacle).is(Blocks.CHEST), "container conflict protected");
        world.setBlock(obstacle, Blocks.AIR.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20); core.receive(987);
        pedestal(world, core.pedestalPositions().getLast()).setHeld(new ItemStack(Items.COBBLESTONE)); core.setEnabled(true); tick(core, 1);
        h.assertTrue(RitualMigration.packingPlan(player, core).getBoolean("Risk"), "unfinished forge jobs require loss confirmation");
        long stored = core.getStored(); var token = RitualMigration.pack(player, core, s -> {}); var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        try {
            RitualMigration.expand(player, at, record, RitualMigration.expansionPlan(world, at, record), List.of(), phase -> { if (phase.equals("target_written")) throw new IllegalStateException("forge rollback"); });
            h.fail("injected failure did not throw");
        } catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "forge rollback", "correct failure phase"); }
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity && record.stage() == MigrationLedger.Stage.SEALED, "rollback retains preview and sealed voucher");
        RitualMigration.use(player, at, token); var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 20);
        h.assertTrue(restored.getStored() == stored && !restored.isEnabled() && restored.kanayamahikoSession().jobs().isEmpty(), "retry restores cache without resurrecting a cancelled job");
        h.succeed();
    }

    private static void creative(GameTestHelper h) {
        var world = h.getLevel(); var tab = ModCreativeTabs.RITUAL_CORES_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(), true, world.registryAccess()));
        var display = new ArrayList<>(tab.getDisplayItems()); int previous = -1;
        for (int tier = 0; tier <= 2; tier++) {
            var layout = layout(tier); int index = -1;
            for (int i = 0; i < display.size(); i++) if (ModelRitualCoreItem.layout(display.get(i)) == layout) { h.assertTrue(index < 0, "one entry per tier"); index = i; }
            h.assertTrue(index >= 0 && (previous < 0 || index == previous + 1), "three tiers grouped in order"); previous = index;
            var stack = display.get(index);
            h.assertTrue(stack.is(ModItems.MODEL_RITUAL_CORE.get()) && !stack.has(ModDataComponents.RITUAL_MIGRATION.get()), "shared fresh core identity");
            h.assertValueEqual(ModelRitualCoreItem.layout(ItemStack.parse(world.registryAccess(), stack.save(world.registryAccess())).orElseThrow()), layout, "component survives serialization");
        }
        h.succeed();
    }

    private static void walk(GameTestHelper h) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        build(h, 2, at, player);
        for (int side : new int[]{-1, 1}) {
            player.setPos(at.getX() + .5 + side * 74.0 / 16, at.getY() + .625, at.getZ() + .5 + 20.0 / 16);
            for (int step = 0; step < 48; step++) {
                player.setOnGround(true); player.move(MoverType.SELF, new Vec3(0, -.08, -.1));
            }
            h.assertTrue(player.getZ() < at.getZ() + .5 - 46.0 / 16 && Math.abs(player.getY() - at.getY() - 38.0 / 16) < .13,
                    "both side ramps reach the real upper deck without jumping: " + player.position());
        }
        h.succeed();
    }

    private KanayamahikoModelGameTests() {}
}
