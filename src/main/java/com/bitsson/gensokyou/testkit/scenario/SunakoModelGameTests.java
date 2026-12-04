package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.*;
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
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.*;

/** Real brewing, reagent inventory, authored access and migration with legacy templates absent. */
public final class SunakoModelGameTests {
    private static final int FLAGS = 2 | 16 | 32;
    private static final int BREW = RitualCoreMenu.BUTTON_ACTION_BASE + SunakoBehavior.ACTION_BREW;

    public static Collection<TestFunction> tiers() {
        List<TestFunction> tests = new ArrayList<>();
        for (int tier = 1; tier <= 3; tier++) {
            int t = tier;
            tests.add(test("t" + t + "_business", h -> business(h, t)));
            tests.add(test("t" + t + "_migration", h -> migration(h, t)));
            tests.add(test("t" + t + "_protection", h -> protection(h, t)));
            tests.add(test("t" + t + "_walk", h -> walk(h, t)));
            tests.add(test("t" + t + "_framework", h -> ModelRitualFrameworkGameTests.sharedContract(h, layout(t))));
        }
        tests.add(test("creative", SunakoModelGameTests::creative));
        return tests;
    }

    private static TestFunction test(String name, java.util.function.Consumer<GameTestHelper> body) {
        return new TestFunction("sunakoModel", "gensokyou_model_only:sunako_" + name,
                "gensokyou_model_only:test/model_ritual", 400, 0, true,
                h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> body.accept(h)));
    }

    public static ModelRitualLayout layout(int tier) {
        return ModelRitualLayout.byId("gensokyou:sunako_apothecary" + (tier == 1 ? "" : "_t" + tier));
    }

    private static void tick(RitualCoreBlockEntity core, int count) {
        for (int i = 0; i < count; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }

    private static FakePlayer actor(ServerLevel world, BlockPos at) {
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "sunako-model"));
        player.getAbilities().mayBuild = true;
        player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        return player;
    }

    private static PackedRitualBlockEntity fresh(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        var world = h.getLevel(); var layout = layout(tier);
        ModelRitualFrameworkGameTests.loadNeighborFixtures(world, at);
        for (var pos : layout.targets(at).keySet()) world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) world.setBlock(at.offset(x, -1, z), Blocks.STONE.defaultBlockState(), FLAGS);
        player.setItemInHand(InteractionHand.MAIN_HAND, layout.coreStack());
        player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity, "shared component core places a preview");
        h.assertTrue(player.getMainHandItem().isEmpty(), "one fresh survival core consumed");
        return (PackedRitualBlockEntity) world.getBlockEntity(at);
    }

    private static RitualCoreBlockEntity build(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        h.assertTrue(RitualPatternLoader.all().isEmpty(), "legacy templates absent");
        RitualMigration.useFresh(player, at, fresh(h, tier, at, player));
        h.assertTrue(h.getLevel().getBlockEntity(at) instanceof RitualCoreBlockEntity, "confirmed preview unfolds");
        var core = (RitualCoreBlockEntity) h.getLevel().getBlockEntity(at); tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "model forms independently");
        h.assertValueEqual(core.activeMatch().patternId(), RitualBehaviors.SUNAKO, "existing brewing identity");
        h.assertValueEqual(core.pedestalPositions(), layout(tier).pedestalPositions(at), "business uses authored bottle order");
        h.assertValueEqual(core.getCapacity(), SunakoScaling.capacityOf(tier), "existing tier capacity");
        h.assertValueEqual(core.extraSlotCount(), 1, "reagent belongs to the core inventory");
        return core;
    }

    private static RitualPedestalBlockEntity pedestal(ServerLevel world, BlockPos pos) {
        return (RitualPedestalBlockEntity) world.getBlockEntity(pos);
    }

    private static List<ItemEntity> drops(ServerLevel world, BlockPos at) {
        return world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(10));
    }

    private static ItemStack named(int index) {
        var stack = new ItemStack(ModItems.SANZU_FLASK.get());
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("sunako-bottle-" + index));
        return stack;
    }

    private static void potion(GameTestHelper h, ItemStack stack, int tier) {
        h.assertTrue(stack.is(Items.POTION) && stack.getCount() == 1, "one potion replaces one flask");
        var effects = new ArrayList<net.minecraft.world.effect.MobEffectInstance>();
        Objects.requireNonNull(stack.get(DataComponents.POTION_CONTENTS)).getAllEffects().forEach(effects::add);
        h.assertValueEqual(effects.size(), 1, "base and custom effects are not doubled");
        var effect = effects.getFirst();
        h.assertTrue(effect.getEffect().equals(MobEffects.MOVEMENT_SPEED), "sugar produces swiftness");
        h.assertValueEqual(effect.getAmplifier(), tier - 1, "existing tier quality");
        h.assertValueEqual(effect.getDuration(), tier == 1 ? 3600 : 9600, "existing tier duration");
    }

    private static void business(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = layout(tier); var positions = core.pedestalPositions();
        for (int i = 0; i < positions.size(); i++) {
            var slot = layout.logicalSlotAt(i); var pos = positions.get(i);
            var point = Vec3.atLowerCornerOf(at).add(.5 + slot.x() / 16, slot.y() / 16, .5 + slot.z() / 16);
            player.setPos(point.x, point.y, point.z + 1); player.setItemInHand(InteractionHand.MAIN_HAND, named(i));
            var hit = new BlockHitResult(point, Direction.UP, pos, false);
            player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            h.assertTrue(player.getMainHandItem().isEmpty() && ItemStack.isSameItemSameComponents(pedestal(world, pos).getHeld(), named(i)), "each distinct flask reaches its real stand");
            player.gameMode.useItemOn(player, world, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
            h.assertTrue(ItemStack.isSameItemSameComponents(player.getMainHandItem(), named(i)) && pedestal(world, pos).getHeld().isEmpty(), "each flask returns from its original stand");
            pedestal(world, pos).setHeld(new ItemStack(ModItems.SANZU_FLASK.get()));
        }
        var ignored = new ItemStack(Items.PAPER); ignored.set(DataComponents.CUSTOM_NAME, Component.literal("leave this alone"));
        pedestal(world, positions.get(1)).setHeld(ignored.copy());
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        var menu = new RitualCoreMenu(1, player.getInventory(), at); player.containerMenu = menu;
        h.assertTrue(menu.coreSocketShown() && menu.extraSlotsShown() == 1, "original menu exposes battery and exactly one reagent slot");
        h.assertTrue(menu.getSlot(1).mayPlace(new ItemStack(Items.SUGAR)) && !menu.getSlot(1).mayPlace(new ItemStack(Items.DIAMOND)), "real extra slot validates reagents");
        menu.getSlot(1).set(new ItemStack(Items.SUGAR));
        h.assertTrue(!menu.clickMenuButton(player, BREW) && core.extraSlot(0).is(Items.SUGAR), "zero power preserves reagent and bottles");
        long unit = SunakoScaling.unitCostOf(tier); core.receive(2 * unit + unit / 2);
        h.assertTrue(menu.clickMenuButton(player, BREW), "original brew action produces a partial batch");
        potion(h, pedestal(world, positions.getFirst()).getHeld(), tier);
        potion(h, pedestal(world, positions.get(2)).getHeld(), tier);
        h.assertTrue(ItemStack.isSameItemSameComponents(ignored, pedestal(world, positions.get(1)).getHeld()), "unrelated item is untouched");
        for (int i = 3; i < positions.size(); i++) h.assertTrue(pedestal(world, positions.get(i)).getHeld().is(ModItems.SANZU_FLASK.get()), "unaffordable flasks remain in authored order");
        h.assertTrue(core.extraSlot(0).isEmpty() && core.getStored() == unit / 2, "one reagent and exactly two unit costs consumed");
        menu.getSlot(1).set(new ItemStack(Items.SUGAR));
        h.assertTrue(!menu.clickMenuButton(player, BREW) && core.extraSlot(0).is(Items.SUGAR), "sub-unit cache produces nothing and preserves reagent");
        for (var pos : positions) pedestal(world, pos).setHeld(new ItemStack(ModItems.SANZU_FLASK.get()));
        core.receive(Long.MAX_VALUE); long before = core.getStored();
        h.assertTrue(menu.clickMenuButton(player, BREW), "full batch starts through the menu");
        for (var pos : positions) potion(h, pedestal(world, pos).getHeld(), tier);
        h.assertValueEqual(core.getStored(), before - positions.size() * unit, "full batch billing");
        h.assertTrue(core.extraSlot(0).isEmpty() && !core.isEnabled(), "batch does not enable a continuous ritual");
        h.assertTrue(drops(world, at).stream().noneMatch(e -> e.getItem().is(Items.POTION)), "potions stay on the original stands");
        Gensokyou.LOGGER.info("[SUNAKO-MODEL] T{} stands={} partial=2 full={} PASS", tier, positions.size(), positions.size());
        h.succeed();
    }

    private static void migration(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = layout(tier);
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); SpiritCoreItem.receive(battery, Long.MAX_VALUE);
        long initialPower = 321 + SpiritCoreItem.getStored(battery); core.setBatteryStack(battery); core.receive(321);
        var reagent = new ItemStack(Items.SUGAR); reagent.set(DataComponents.CUSTOM_NAME, Component.literal("saved reagent")); core.setExtraSlot(0, reagent.copy());
        for (int i = 0; i < layout.slots().size(); i++) pedestal(world, core.pedestalPositions().get(i)).setHeld(named(i));
        var cells = layout.cells().keySet().stream().map(at::offset).toList();
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, cells)); ModelRitualGameTests.reloadBEs(world, cells);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        long stored = core.getStored(); var returnedBattery = core.batteryStack().copy();
        h.assertValueEqual(stored + SpiritCoreItem.getStored(returnedBattery), initialPower, "reload conserves spirit across passive filling");
        h.assertTrue(ItemStack.isSameItemSameComponents(core.extraSlot(0), reagent), "extra reagent and components survive reload");
        var stale = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP));
        h.assertValueEqual(stale.getSlots(), layout.slots().size(), "automation covers all bottle stands");
        var extra = core.extraSlotsHandler();
        player.containerMenu = new RitualCoreMenu(1, player.getInventory(), at);
        h.assertTrue(player.containerMenu.clickMenuButton(player, RitualMigration.BUTTON_MIGRATE), "original GUI migration");
        h.assertTrue(world.getBlockState(at).isAir() && stale.getSlots() == 0 && extra.extractItem(0, 1, false).isEmpty(), "stale handlers cannot duplicate returned inventory");
        var returned = new ArrayList<ItemStack>(); returned.add(reagent); returned.add(returnedBattery);
        for (int i = 0; i < layout.slots().size(); i++) returned.add(named(i));
        for (var expected : returned) h.assertValueEqual(drops(world, at).stream().map(ItemEntity::getItem)
                .filter(s -> ItemStack.isSameItemSameComponents(s, expected)).mapToInt(ItemStack::getCount).sum(), 1, "every bottle, reagent and socket core returns once");
        var token = drops(world, at).stream().map(ItemEntity::getItem).filter(s -> s.has(ModDataComponents.RITUAL_MIGRATION.get()))
                .map(s -> s.get(ModDataComponents.RITUAL_MIGRATION.get())).findFirst().orElseThrow();
        var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        RitualMigration.use(player, at, token); var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 20);
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "restore commits");
        h.assertTrue(restored.getStored() == stored && restored.extraSlot(0).isEmpty() && restored.batteryStack().isEmpty(), "restore retains buffer without cloning returned inventories");
        h.assertTrue(restored.pedestalPositions().stream().allMatch(p -> pedestal(world, p).getHeld().isEmpty()), "restored stands are empty");
        RitualMigration.use(player, at, token); h.assertValueEqual(restored.getStored(), stored, "voucher cannot replay");
        h.succeed();
    }

    private static void protection(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at); var layout = layout(tier);
        var packed = fresh(h, tier, at, player);
        var obstacle = layout.targets(at).entrySet().stream().filter(e -> e.getValue().isAir()).findFirst().orElseThrow().getKey();
        world.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed && world.getBlockState(obstacle).is(Blocks.CHEST), "container conflict blocks expansion without overwriting");
        world.setBlock(obstacle, Blocks.AIR.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20); core.receive(987);
        var token = RitualMigration.pack(player, core, s -> {}); var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        try {
            RitualMigration.expand(player, at, record, RitualMigration.expansionPlan(world, at, record), List.of(), phase -> {
                if (phase.equals("target_written")) throw new IllegalStateException("sunako rollback");
            });
            h.fail("injected failure did not throw");
        } catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "sunako rollback", "correct failure phase"); }
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity && record.stage() == MigrationLedger.Stage.SEALED, "rollback preserves preview and sealed voucher");
        RitualMigration.use(player, at, token); var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 20);
        h.assertValueEqual(restored.getStored(), 987L, "retry preserves buffer"); h.succeed();
    }

    private static void walk(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        build(h, tier, at, player);
        double start = new double[]{0, 54, 82, 106}[tier] / 16.0;
        player.setPos(at.getX() + .5, at.getY(), at.getZ() + .5 + start);
        for (int step = 0; step < 58; step++) {
            player.setOnGround(true); player.move(MoverType.SELF, new Vec3(0, -.08, -.1));
        }
        h.assertTrue(player.getZ() < at.getZ() + .5 + 30.0 / 16 && player.getY() >= at.getY() + .375,
                "front steps and bridge reach the cauldron without jumping: " + player.position());
        if (tier == 3) for (int side : new int[]{-1, 1}) {
            // The right bottle stand is at (68,2). Follow the rear half of the
            // authored bridge, leaving room for the player's full width.
            player.setPos(at.getX() + .5 + side * 36.0 / 16, at.getY() + .875, at.getZ() + .5 - 10.0 / 16);
            for (int step = 0; step < 15; step++) {
                player.setOnGround(true); player.move(MoverType.SELF, new Vec3(side * .1, -.08, 0));
            }
            h.assertTrue(side * (player.getX() - at.getX() - .5) > 58.0 / 16 && player.getY() >= at.getY() + .75,
                    "both short bridges reach the wing decks: " + player.position());
        }
        h.succeed();
    }

    private static void creative(GameTestHelper h) {
        var world = h.getLevel(); var tab = ModCreativeTabs.RITUAL_CORES_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(), true, world.registryAccess()));
        var display = new ArrayList<>(tab.getDisplayItems()); int previous = -1;
        for (int tier = 1; tier <= 3; tier++) {
            var layout = layout(tier); int index = -1;
            for (int i = 0; i < display.size(); i++) if (ModelRitualCoreItem.layout(display.get(i)) == layout) {
                h.assertTrue(index < 0, "one creative entry per tier"); index = i;
            }
            h.assertTrue(index >= 0 && (previous < 0 || index == previous + 1), "three tiers grouped in order"); previous = index;
            var stack = display.get(index);
            h.assertTrue(stack.is(ModItems.MODEL_RITUAL_CORE.get()) && !stack.has(ModDataComponents.RITUAL_MIGRATION.get()), "shared empty core identity");
            h.assertValueEqual(ModelRitualCoreItem.layout(ItemStack.parse(world.registryAccess(), stack.save(world.registryAccess())).orElseThrow()), layout, "layout component survives serialization");
        }
        h.succeed();
    }

    private SunakoModelGameTests() {}
}
