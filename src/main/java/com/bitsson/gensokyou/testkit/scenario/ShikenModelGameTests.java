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
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.*;

/** Both forging modes, real inventories and migration, with legacy patterns absent. */
public final class ShikenModelGameTests {
    private static final int FLAGS = 2 | 16 | 32;
    private static final int FORGE = RitualCoreMenu.BUTTON_ACTION_BASE + OmoikaneBehavior.ACTION_FORGE;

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
        tests.add(test("creative", ShikenModelGameTests::creative));
        return tests;
    }

    private static TestFunction test(String name, java.util.function.Consumer<GameTestHelper> body) {
        return new TestFunction("shikenModel", "gensokyou_model_only:shiken_" + name,
                "gensokyou_model_only:test/model_ritual", 400, 0, true,
                h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> body.accept(h)));
    }

    public static ModelRitualLayout layout(int tier) {
        return ModelRitualLayout.byId("gensokyou:shiken_circle" + (tier == 1 ? "" : "_t" + tier));
    }

    private static void tick(RitualCoreBlockEntity core) {
        for (int i = 0; i < 20; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }

    private static FakePlayer actor(ServerLevel world, BlockPos at) {
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "shiken-model"));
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
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity && player.getMainHandItem().isEmpty(), "one shared survival core places its preview");
        return (PackedRitualBlockEntity) world.getBlockEntity(at);
    }

    private static RitualCoreBlockEntity build(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        h.assertTrue(RitualPatternLoader.all().isEmpty(), "legacy patterns absent");
        RitualMigration.useFresh(player, at, fresh(h, tier, at, player));
        var core = (RitualCoreBlockEntity) h.getLevel().getBlockEntity(at); tick(core);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "independent model forms");
        h.assertValueEqual(core.activeMatch().patternId(), RitualBehaviors.OMOIKANE, "existing forging identity");
        h.assertValueEqual(core.pedestalPositions(), layout(tier).pedestalPositions(at), "authored desk order");
        h.assertValueEqual(core.getCapacity(), OmoikaneScaling.capacityOf(tier), "original capacity");
        h.assertValueEqual(core.extraSlotCount(), 1, "one equipment/book slot");
        return core;
    }

    private static RitualPedestalBlockEntity pedestal(ServerLevel world, BlockPos pos) {
        return (RitualPedestalBlockEntity) world.getBlockEntity(pos);
    }

    private static ItemStack named(int index) {
        var stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("shiken-desk-" + index));
        return stack;
    }

    public static ItemStack enchanted(ServerLevel world, net.minecraft.resources.ResourceKey<Enchantment> key, int level) {
        var book = new ItemStack(Items.ENCHANTED_BOOK);
        var stored = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        stored.set(world.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(key), level);
        book.set(DataComponents.STORED_ENCHANTMENTS, stored.toImmutable());
        return book;
    }

    private static void business(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = layout(tier); var positions = core.pedestalPositions();
        for (int i = 0; i < 4; i++) {
            var slot = layout.logicalSlotAt(i); var pos = positions.get(i);
            var point = Vec3.atLowerCornerOf(at).add(.5 + slot.x() / 16, slot.y() / 16, .5 + slot.z() / 16);
            player.setPos(point.x, point.y, point.z + 1); player.setItemInHand(InteractionHand.MAIN_HAND, named(i));
            var hit = new BlockHitResult(point, Direction.UP, pos, false);
            player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            h.assertTrue(player.getMainHandItem().isEmpty() && ItemStack.isSameItemSameComponents(pedestal(world, pos).getHeld(), named(i)), "distinct offering reaches its desk");
            player.gameMode.useItemOn(player, world, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
            h.assertTrue(ItemStack.isSameItemSameComponents(player.getMainHandItem(), named(i)) && pedestal(world, pos).getHeld().isEmpty(), "each desk returns its original offering");
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        var menu = new RitualCoreMenu(1, player.getInventory(), at); player.containerMenu = menu;
        h.assertTrue(menu.coreSocketShown() && menu.extraSlotsShown() == 1, "original menu exposes socket and soul-seal slot");
        h.assertTrue(menu.getSlot(1).mayPlace(new ItemStack(Items.DIAMOND_SWORD)) && menu.getSlot(1).mayPlace(new ItemStack(Items.BOOK))
                && !menu.getSlot(1).mayPlace(new ItemStack(Items.ENCHANTED_BOOK)), "original slot validation");
        var registry = world.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        var sharpness = registry.getHolderOrThrow(Enchantments.SHARPNESS); var smite = registry.getHolderOrThrow(Enchantments.SMITE);
        var unbreaking = registry.getHolderOrThrow(Enchantments.UNBREAKING);
        var gear = new ItemStack(Items.DIAMOND_SWORD); var initial = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        initial.set(sharpness, 2); initial.set(unbreaking, 1); gear.set(DataComponents.ENCHANTMENTS, initial.toImmutable()); menu.getSlot(1).set(gear.copy());
        var books = List.of(enchanted(world, Enchantments.SHARPNESS, 3), enchanted(world, Enchantments.SHARPNESS, 1),
                enchanted(world, Enchantments.SHARPNESS, 1), enchanted(world, Enchantments.PROTECTION, 4));
        var mixed = new ItemEnchantments.Mutable(books.get(2).get(DataComponents.STORED_ENCHANTMENTS)); mixed.set(smite, 2);
        books.get(2).set(DataComponents.STORED_ENCHANTMENTS, mixed.toImmutable());
        for (int i = 0; i < 4; i++) pedestal(world, positions.get(i)).setHeld(books.get(i).copy());
        long cost = OmoikaneScaling.batchCost(2, tier); core.receive(cost - 1); menu.clickMenuButton(player, FORGE);
        h.assertTrue(core.getStored() == cost - 1 && ItemStack.isSameItemSameComponents(gear, core.extraSlot(0)), "insufficient cache preserves equipment and power");
        for (int i = 0; i < 4; i++) h.assertTrue(ItemStack.isSameItemSameComponents(books.get(i), pedestal(world, positions.get(i)).getHeld()), "whole-batch preflight preserves every book");
        core.receive(1); h.assertTrue(menu.clickMenuButton(player, FORGE), "original forge menu action");
        var result = core.extraSlot(0).get(DataComponents.ENCHANTMENTS);
        h.assertValueEqual(result.getLevel(sharpness), tier == 3 ? 6 : 4, "unsorted levels 3,1,1 plus equipment 2 fold to 4, or tier-III override");
        h.assertValueEqual(result.getLevel(smite), tier == 3 ? 6 : 2, "conflicting applicable enchantment retained");
        h.assertValueEqual(result.getLevel(unbreaking), 1, "unrelated equipment enchantment retained");
        h.assertValueEqual(core.getStored(), 0L, "exactly two enchantment units charged");
        for (int i = 0; i < 4; i++) h.assertTrue(tier == 1 && i < 3 ? pedestal(world, positions.get(i)).getHeld().isEmpty()
                : ItemStack.isSameItemSameComponents(books.get(i), pedestal(world, positions.get(i)).getHeld()), "only tier I consumes effective books");

        menu.getSlot(1).set(new ItemStack(Items.BOOK));
        for (var pos : positions) pedestal(world, pos).setHeld(ItemStack.EMPTY);
        pedestal(world, positions.get(0)).setHeld(new ItemStack(Items.LAPIS_BLOCK));
        pedestal(world, positions.get(2)).setHeld(new ItemStack(Items.LAPIS_BLOCK));
        pedestal(world, positions.get(1)).setHeld(books.getFirst().copy()); pedestal(world, positions.get(3)).setHeld(named(3));
        core.receive(cost - 1); menu.clickMenuButton(player, FORGE);
        h.assertTrue(core.extraSlot(0).is(Items.BOOK) && core.getStored() == cost - 1
                && pedestal(world, positions.get(0)).getHeld().getCount() == 1 && pedestal(world, positions.get(2)).getHeld().is(Items.LAPIS_BLOCK), "random-book preflight consumes nothing");
        core.receive(1); h.assertTrue(menu.clickMenuButton(player, FORGE), "random-book mode runs from the same menu");
        h.assertTrue(core.extraSlot(0).is(Items.ENCHANTED_BOOK) && core.extraSlot(0).get(DataComponents.STORED_ENCHANTMENTS).size() == 2, "two distinct random enchantments replace the book in place");
        h.assertTrue(core.getStored() == 0 && pedestal(world, positions.get(0)).getHeld().isEmpty()
                && pedestal(world, positions.get(2)).getHeld().isEmpty(), "one lapis block per valid desk consumed");
        h.assertTrue(ItemStack.isSameItemSameComponents(books.getFirst(), pedestal(world, positions.get(1)).getHeld())
                && ItemStack.isSameItemSameComponents(named(3), pedestal(world, positions.get(3)).getHeld()) && !core.isEnabled(), "other offerings ignored and batch stays non-toggleable");
        Gensokyou.LOGGER.info("[SHIKEN-MODEL] T{} gear=2 book=2 exact-cost={} PASS", tier, cost);
        h.succeed();
    }

    private static List<ItemEntity> drops(ServerLevel world, BlockPos at) {
        return world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(12));
    }

    private static void migration(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = layout(tier);
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); SpiritCoreItem.receive(battery, Long.MAX_VALUE);
        long initialPower = 321 + SpiritCoreItem.getStored(battery); core.setBatteryStack(battery); core.receive(321);
        var gear = new ItemStack(Items.DIAMOND_SWORD); gear.set(DataComponents.CUSTOM_NAME, Component.literal("saved soul-seal gear")); core.setExtraSlot(0, gear.copy());
        for (int i = 0; i < 4; i++) pedestal(world, core.pedestalPositions().get(i)).setHeld(named(i));
        var cells = layout.cells().keySet().stream().map(at::offset).toList();
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, cells)); ModelRitualGameTests.reloadBEs(world, cells);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core);
        long stored = core.getStored(); var returnedBattery = core.batteryStack().copy();
        h.assertValueEqual(stored + SpiritCoreItem.getStored(returnedBattery), initialPower, "reload conserves buffer plus socket power");
        h.assertTrue(ItemStack.isSameItemSameComponents(core.extraSlot(0), gear), "core equipment survives reload");
        var stale = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP)); var extra = core.extraSlotsHandler();
        h.assertValueEqual(stale.getSlots(), 4, "automation shares four authored desks");
        player.containerMenu = new RitualCoreMenu(1, player.getInventory(), at);
        h.assertTrue(player.containerMenu.clickMenuButton(player, RitualMigration.BUTTON_MIGRATE), "original GUI migration");
        h.assertTrue(world.getBlockState(at).isAir() && stale.getSlots() == 0 && extra.extractItem(0, 1, false).isEmpty(), "stale handlers close after packing");
        var returned = new ArrayList<ItemStack>(List.of(gear, returnedBattery)); for (int i = 0; i < 4; i++) returned.add(named(i));
        for (var expected : returned) if (!expected.isEmpty()) h.assertValueEqual(drops(world, at).stream().map(ItemEntity::getItem)
                .filter(s -> ItemStack.isSameItemSameComponents(s, expected)).mapToInt(ItemStack::getCount).sum(), 1, "every real inventory item returns exactly once");
        var token = drops(world, at).stream().map(ItemEntity::getItem).filter(s -> s.has(ModDataComponents.RITUAL_MIGRATION.get()))
                .map(s -> s.get(ModDataComponents.RITUAL_MIGRATION.get())).findFirst().orElseThrow();
        var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        RitualMigration.use(player, at, token); var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored);
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "restore commits");
        h.assertTrue(restored.getStored() == stored && restored.extraSlot(0).isEmpty() && restored.batteryStack().isEmpty()
                && restored.pedestalPositions().stream().allMatch(p -> pedestal(world, p).getHeld().isEmpty()), "buffer preserved without cloning returned items");
        RitualMigration.use(player, at, token); h.assertValueEqual(restored.getStored(), stored, "voucher cannot replay"); h.succeed();
    }

    private static void protection(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at); var layout = layout(tier);
        var packed = fresh(h, tier, at, player);
        var obstacle = layout.targets(at).entrySet().stream().filter(e -> e.getValue().isAir()).findFirst().orElseThrow().getKey();
        world.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed && world.getBlockState(obstacle).is(Blocks.CHEST), "conflict preserves container and preview");
        world.setBlock(obstacle, Blocks.AIR.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core); core.receive(987);
        var token = RitualMigration.pack(player, core, s -> {}); var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        try {
            RitualMigration.expand(player, at, record, RitualMigration.expansionPlan(world, at, record), List.of(), phase -> {
                if (phase.equals("target_written")) throw new IllegalStateException("shiken rollback");
            });
            h.fail("injected failure did not throw");
        } catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "shiken rollback", "expected failure phase"); }
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity && record.stage() == MigrationLedger.Stage.SEALED, "rollback keeps sealed voucher and preview");
        RitualMigration.use(player, at, token); var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored);
        h.assertValueEqual(restored.getStored(), 987L, "retry preserves buffer"); h.succeed();
    }

    private static void walk(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        build(h, tier, at, player);
        double start = new double[]{0, 58, 86, 116}[tier] / 16.0;
        player.setPos(at.getX() + .5, at.getY(), at.getZ() + .5 + start);
        for (int step = 0; step < 65; step++) { player.setOnGround(true); player.move(MoverType.SELF, new Vec3(0, -.08, -.1)); }
        h.assertTrue(player.getZ() < at.getZ() + .5 + 28.0 / 16 && player.getY() >= at.getY() + new double[]{0, .3, .7, 1}[tier],
                "front ramp reaches central desk without jumping: " + player.position()); h.succeed();
    }

    private static void creative(GameTestHelper h) {
        var world = h.getLevel(); var tab = ModCreativeTabs.RITUAL_CORES_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(), true, world.registryAccess()));
        var display = new ArrayList<>(tab.getDisplayItems()); int previous = -1;
        for (int tier = 1; tier <= 3; tier++) {
            var layout = layout(tier); int index = -1;
            for (int i = 0; i < display.size(); i++) if (ModelRitualCoreItem.layout(display.get(i)) == layout) { h.assertTrue(index < 0, "one entry per tier"); index = i; }
            h.assertTrue(index >= 0 && (previous < 0 || index == previous + 1), "tiers grouped in ascending order"); previous = index;
            var stack = display.get(index);
            h.assertTrue(stack.is(ModItems.MODEL_RITUAL_CORE.get()) && !stack.has(ModDataComponents.RITUAL_MIGRATION.get()), "shared empty core");
            h.assertValueEqual(ModelRitualCoreItem.layout(ItemStack.parse(world.registryAccess(), stack.save(world.registryAccess())).orElseThrow()), layout, "component persists");
        }
        h.succeed();
    }

    private ShikenModelGameTests() {}
}
