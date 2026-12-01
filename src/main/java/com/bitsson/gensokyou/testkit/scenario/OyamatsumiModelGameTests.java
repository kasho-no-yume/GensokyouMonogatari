package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.*;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.OyamatsumiBehavior;
import com.bitsson.gensokyou.ritual.behavior.ToolSacrificeBehavior;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.*;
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
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;

import java.util.*;
import java.util.stream.Collectors;

/** Tests the original sacrifice behavior through real shared-core items and world inventories. */
@GameTestHolder("gensokyou_models")
@PrefixGameTestTemplate(false)
public final class OyamatsumiModelGameTests {
    private static final String TEMPLATE = "gensokyou_models:test/model_ritual";
    private static final int FLAGS = 2 | 16 | 32;

    @GameTestGenerator public static Collection<TestFunction> tiers() {
        List<TestFunction> tests = new ArrayList<>();
        for (int tier = 0; tier <= 2; tier++) {
            int t = tier;
            tests.add(new TestFunction("modelRitual", "gensokyou_models:oyamatsumi_t" + t + "_business", TEMPLATE, 400, 0, true, h -> business(h, t)));
            tests.add(new TestFunction("modelRitual", "gensokyou_models:oyamatsumi_t" + t + "_migration", TEMPLATE, 400, 0, true, h -> migration(h, t)));
            tests.add(new TestFunction("modelRitual", "gensokyou_models:oyamatsumi_t" + t + "_protection", TEMPLATE, 400, 0, true, h -> protection(h, t)));
        }
        tests.add(new TestFunction("modelRitual", "gensokyou_models:oyamatsumi_recipes_creative", TEMPLATE, 400, 0, true, OyamatsumiModelGameTests::recipes));
        return tests;
    }

    static ModelRitualLayout layout(int tier) { return ModelRitualLayout.byId("gensokyou:oyamatsumi_shrine" + (tier == 0 ? "" : "_t" + tier)); }
    private static void tick(RitualCoreBlockEntity core, int count) {
        for (int i = 0; i < count; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }
    private static FakePlayer actor(ServerLevel world, BlockPos at) {
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "oyamatsumi-model"));
        player.getAbilities().mayBuild = true;
        player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        return player;
    }
    private static PackedRitualBlockEntity fresh(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        var world = h.getLevel();
        ModelRitualFrameworkGameTests.loadNeighborFixtures(world, at);
        for (BlockPos pos : layout(tier).targets(at).keySet()) world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        world.setBlock(at.below(), Blocks.STONE.defaultBlockState(), FLAGS);
        player.setItemInHand(InteractionHand.MAIN_HAND, layout(tier).coreStack());
        player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity, "shared core places a dormant preview first");
        var packed = (PackedRitualBlockEntity) world.getBlockEntity(at);
        h.assertTrue(player.getMainHandItem().isEmpty() && packed.token() == null, "survival consumes one fresh core, never fabricates a voucher");
        h.assertValueEqual(ModelRitualCoreItem.layout(packed.packageStack()), layout(tier), "preview preserves family and exact tier component");
        h.assertTrue(packed.getUpdateTag(world.registryAccess()).contains("Preview"), "server preview is immediately available");
        return packed;
    }
    private static RitualCoreBlockEntity build(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        RitualMigration.useFresh(player, at, fresh(h, tier, at, player));
        h.assertTrue(h.getLevel().getBlockEntity(at) instanceof RitualCoreBlockEntity, "confirmed preview expands using original transaction");
        var core = (RitualCoreBlockEntity) h.getLevel().getBlockEntity(at); tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "original core lifecycle forms an independent model match");
        h.assertValueEqual(ModelRitualLayout.forMatch(core.activeMatch()), layout(tier), "exact business/layout/tier match");
        h.assertValueEqual(core.getCapacity(), RitualCoreBlockEntity.sacrificeCapacity(tier), "legacy capacity formula is unchanged");
        h.assertValueEqual(core.pedestalPositions(), layout(tier).pedestalPositions(at), "4/8/12 inventories follow authored slot order");
        return core;
    }
    private static RitualPedestalBlockEntity pedestal(ServerLevel world, BlockPos at) {
        return (RitualPedestalBlockEntity) world.getBlockEntity(at);
    }
    private static List<ItemEntity> drops(ServerLevel world, BlockPos at) {
        return world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(8));
    }

    static void business(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16,3,16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = layout(tier);
        var body = layout.cells().values().stream().filter(c -> c.slot() < 0 && !c.offset().equals(BlockPos.ZERO)).findFirst().orElseThrow();
        var handler = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at.offset(body.offset()), Direction.UP));
        h.assertValueEqual(handler.getSlots(), layout.slots().size(), "body exposes all variable-count logical offerings");
        for (int i = 0; i < layout.slots().size(); i++) {
            int slot = i;
            BlockPos hit = at.offset(layout.cells().values().stream().filter(c -> c.slot() == slot).findFirst().orElseThrow().offset());
            ItemStack stack = new ItemStack(Items.PAPER); stack.set(DataComponents.CUSTOM_NAME, Component.literal("offering-" + i));
            player.setItemInHand(InteractionHand.MAIN_HAND, stack.copy());
            player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(hit), Direction.UP, hit, false));
            h.assertTrue(player.getMainHandItem().isEmpty(), "anvil-rim click inserts exactly once");
            h.assertTrue(ItemStack.isSameItemSameComponents(handler.getStackInSlot(i), stack), "rim, real pedestal and body capability resolve the same named logical slot");
            h.assertTrue(ItemStack.isSameItemSameComponents(handler.extractItem(i, 1, false), stack), "every distinct offering can be taken back");
            h.assertTrue(handler.extractItem(i, 1, false).isEmpty(), "no duplicate offering inventory");
        }
        var menu = new RitualCoreMenu(1, player.getInventory(), at); player.containerMenu = menu;
        player.setPos(at.getX() + layout.bounds().maxX + 1, at.getY() + 1, at.getZ() + .5);
        h.assertTrue(menu.stillValid(player), "original menu remains valid at the outer model edge, including T2");
        h.assertTrue(menu.coreSocketShown() && menu.getSlot(0).mayPlace(new ItemStack(ModItems.SPIRIT_CORES.getFirst().get())), "original spirit-core socket is available");
        int last = layout.slots().size() - 1;
        for (int i = 0; i < 3; i++) pedestal(world, core.pedestalPositions().get(i)).setHeld(new ItemStack(Items.WITHER_SKELETON_SKULL));
        pedestal(world, core.pedestalPositions().get(last)).setHeld(new ItemStack(Items.DIAMOND_PICKAXE));
        h.assertValueEqual(ToolSacrificeBehavior.countSkulls(world, core.activeMatch()), 3, "all three skull inventories are scanned");
        h.assertTrue(menu.clickMenuButton(player, RitualCoreMenu.BUTTON_START), "original start button enables model business");
        tick(core, 1);
        h.assertTrue(drops(world, at).isEmpty() && !pedestal(world, core.pedestalPositions().get(last)).getHeld().isEmpty(), "insufficient spirit consumes neither tool nor output");
        long cost = ToolSacrificeBehavior.spiritCost(tier); core.receive(cost + 77);
        long before = core.getStored(); tick(core, 1);
        h.assertValueEqual(core.getStored(), before - cost, "exact legacy spirit debit");
        h.assertTrue(pedestal(world, core.pedestalPositions().get(last)).getHeld().isEmpty(), "last authored slot's pickaxe consumed exactly once");
        for (int i = 0; i < 3; i++) h.assertTrue(pedestal(world, core.pedestalPositions().get(i)).getHeld().is(Items.WITHER_SKELETON_SKULL), "unlock skulls are never consumed");
        var table = RitualLootLoader.byPattern(layout.pattern()).orElseThrow();
        for (var channel : table.outputChannels()) {
            var pool = RitualLootTable.buildPool(channel, "diamond", true, false, false, false).stream().map(RitualLootTable.Weighted::item).collect(Collectors.toSet());
            int actual = drops(world, at).stream().map(ItemEntity::getItem).filter(s -> pool.contains(s.getItem())).mapToInt(ItemStack::getCount).sum();
            h.assertValueEqual(actual, channel.id().equals("stone") ? OyamatsumiBehavior.stoneCount(tier) : OyamatsumiBehavior.mineralCount(tier), "independent stone/mineral quotas are preserved");
        }
        h.assertValueEqual(drops(world, at).stream().mapToInt(e -> e.getItem().getCount()).sum(), OyamatsumiBehavior.totalCount(tier), "real airdropped output reconciles exactly");
        var clientReplica = new RitualCoreBlockEntity(at, core.getBlockState());
        clientReplica.loadWithComponents(core.getUpdateTag(world.registryAccess()), world.registryAccess());
        h.assertTrue(core.actionCooldown() > 0 && clientReplica.renderState().kind() == RitualRenderState.KIND_SACRIFICE, "actual update tag carries the legacy settlement pillar to the client");
        drops(world, at).forEach(ItemEntity::discard);
        Item[] tokens = {Items.DRAGON_HEAD, ModItems.GUIDE_BOOK.get(), ModItems.FAIRY_NECTAR.get()};
        for (int i = 0; i < 3; i++) pedestal(world, core.pedestalPositions().get(i)).setHeld(new ItemStack(tokens[i]));
        h.assertValueEqual(ToolSacrificeBehavior.countDragonHeads(world, core.activeMatch()), 1, "end token scan");
        h.assertValueEqual(ToolSacrificeBehavior.countGuideBooks(world, core.activeMatch()), 1, "low-band token scan");
        h.assertValueEqual(ToolSacrificeBehavior.countFairyNectar(world, core.activeMatch()), 1, "high-band token scan");
        core.receive(cost); pedestal(world, core.pedestalPositions().get(last)).setHeld(new ItemStack(Items.IRON_PICKAXE));
        h.assertTrue(menu.clickMenuButton(player, RitualCoreMenu.BUTTON_STOP), "stop button works");
        core.setActionCooldown(0); tick(core, 1);
        h.assertTrue(drops(world, at).isEmpty(), "stopped ritual produces nothing");
        h.assertTrue(menu.clickMenuButton(player, RitualCoreMenu.BUTTON_START), "restart works"); tick(core, 1);
        for (int i = 0; i < 3; i++) h.assertTrue(pedestal(world, core.pedestalPositions().get(i)).getHeld().is(tokens[i]), "dragon head/book/nectar tokens remain untouched after actual settlement");
        h.assertValueEqual(drops(world, at).stream().mapToInt(e -> e.getItem().getCount()).sum(), OyamatsumiBehavior.totalCount(tier), "unlocked second settlement keeps both quotas");
        Gensokyou.LOGGER.info("[OYAMATSUMI-MODEL] T{} slots={} cost={} stone={} mineral={} PASS", tier, layout.slots().size(), cost, OyamatsumiBehavior.stoneCount(tier), OyamatsumiBehavior.mineralCount(tier));
        h.succeed();
    }

    static void migration(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16,3,16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = layout(tier);
        core.receive(321); core.setActionCooldown(123);
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); SpiritCoreItem.receive(battery, 4321); core.setBatteryStack(battery);
        List<ItemStack> offerings = new ArrayList<>();
        for (int i = 0; i < layout.slots().size(); i++) {
            var stack = new ItemStack(Items.PAPER); stack.set(DataComponents.CUSTOM_NAME, Component.literal("migration-slot-" + i));
            offerings.add(stack); pedestal(world, core.pedestalPositions().get(i)).setHeld(stack.copy());
        }
        var positions = layout.cells().keySet().stream().map(at::offset).toList();
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, positions)); ModelRitualGameTests.reloadBEs(world, positions);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at);
        h.assertValueEqual(core.actionCooldown(), 123, "cooldown survives real NBT reload"); tick(core, 20);
        var body = layout.cells().values().stream().filter(c -> c.slot() < 0 && !c.offset().equals(BlockPos.ZERO)).findFirst().orElseThrow();
        var stale = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at.offset(body.offset()), Direction.UP));
        for (int i = 0; i < offerings.size(); i++) h.assertTrue(ItemStack.isSameItemSameComponents(stale.getStackInSlot(i), offerings.get(i)), "reload preserves every variable-count slot");
        var menu = new RitualCoreMenu(1, player.getInventory(), at); player.containerMenu = menu;
        h.assertTrue(menu.clickMenuButton(player, RitualMigration.BUTTON_MIGRATE), "original GUI migration seals the model");
        h.assertTrue(world.getBlockState(at).isAir() && stale.getSlots() == 0, "old assembly and cached handler are invalidated");
        for (var stack : offerings) h.assertValueEqual(drops(world, at).stream().map(ItemEntity::getItem).filter(s -> ItemStack.isSameItemSameComponents(s, stack)).mapToInt(ItemStack::getCount).sum(), 1, "each named offering returned once");
        h.assertValueEqual(drops(world, at).stream().map(ItemEntity::getItem).filter(s -> s.is(battery.getItem())).mapToInt(ItemStack::getCount).sum(), 1, "one battery returned");
        var token = drops(world, at).stream().map(ItemEntity::getItem).filter(s -> s.has(ModDataComponents.RITUAL_MIGRATION.get())).map(s -> s.get(ModDataComponents.RITUAL_MIGRATION.get())).findFirst().orElseThrow();
        var record = MigrationLedger.get(world).record(token.id());
        h.assertValueEqual(record.data().getCompound("Structure"), layout.structure(), "exact layout/version/fingerprint travels in voucher");
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS);
        ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token); RitualMigration.use(player, at, token);
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "restoration commits");
        var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 20);
        h.assertValueEqual(restored.getStored(), 321L, "cache is conserved");
        h.assertTrue(restored.batteryStack().isEmpty() && restored.pedestalPositions().stream().allMatch(p -> pedestal(world, p).getHeld().isEmpty()), "returned physical inventories are never duplicated");
        RitualMigration.use(player, at, token); h.assertValueEqual(restored.getStored(), 321L, "spent voucher is inert");
        Gensokyou.LOGGER.info("[OYAMATSUMI-MODEL] T{} reload/migration PASS", tier); h.succeed();
    }

    private static void protection(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16,3,16)); var player = actor(world, at); var layout = layout(tier);
        var packed = fresh(h, tier, at, player);
        BlockPos empty = layout.targets(at).entrySet().stream().filter(e -> e.getValue().isAir()).findFirst().orElseThrow().getKey();
        world.setBlock(empty, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed && world.getBlockState(empty).is(Blocks.CHEST), "ornament/circulation clearance never overwrites containers");
        world.setBlock(empty, Blocks.STONE.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed, "ordinary obstacle needs explicit second confirmation");
        RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) instanceof RitualCoreBlockEntity, "confirmed obstacle clearing can expand");
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20); core.receive(987);
        var token = RitualMigration.pack(player, core, stage -> {}); var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        try {
            RitualMigration.expand(player, at, record, RitualMigration.expansionPlan(world, at, record), List.of(), stage -> { if (stage.equals("target_written")) throw new IllegalStateException("oyamatsumi rollback"); });
            h.fail("injected rollback must throw");
        } catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "oyamatsumi rollback", "failure occurred at the intended stage"); }
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity && record.stage() == MigrationLedger.Stage.SEALED, "rollback restores package and voucher");
        RitualMigration.use(player, at, token);
        h.assertValueEqual(((RitualCoreBlockEntity) world.getBlockEntity(at)).getStored(), 987L, "retry restores cache exactly once");
        h.succeed();
    }

    private static void recipes(GameTestHelper h) {
        var world = h.getLevel(); var tab = ModCreativeTabs.RITUAL_CORES_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(), true, world.registryAccess()));
        var display = new ArrayList<>(tab.getDisplayItems());
        h.assertValueEqual(display.size(), ModelRitualLayout.all().size(), "all registered tier variants appear exactly once");
        int previous = -1;
        for (int tier = 0; tier <= 2; tier++) {
            var layout = layout(tier);
            int index = java.util.stream.IntStream.range(0, display.size()).filter(i -> ModelRitualCoreItem.layout(display.get(i)) == layout).findFirst().orElseThrow();
            h.assertTrue(previous < 0 || index == previous + 1, "Oyamatsumi cores are grouped and tier-ordered"); previous = index;
            var stack = display.get(index);
            h.assertTrue(stack.is(ModItems.MODEL_RITUAL_CORE.get()) && !stack.has(ModDataComponents.RITUAL_MIGRATION.get()), "one shared item, fresh component identity");
            h.assertValueEqual(ModelRitualCoreItem.layout(ItemStack.parse(world.registryAccess(), stack.save(world.registryAccess())).orElseThrow()), layout, "shared layout component serializes");
            var recipe = (ShapelessRecipe) world.getRecipeManager().byKey(layout.id()).orElseThrow().value();
            h.assertValueEqual(recipe.getIngredients().size(), 9, "survival recipe fits crafting table");
            var grid = recipe.getIngredients().stream().map(i -> i.getItems()[0].copy()).collect(Collectors.toCollection(ArrayList::new));
            grid.getFirst().set(DataComponents.CUSTOM_NAME, Component.literal("not inherited")); Collections.reverse(grid);
            var input = CraftingInput.of(3,3,grid); h.assertTrue(recipe.matches(input, world), "shapeless recipe matches real ingredients");
            var output = recipe.assemble(input, world.registryAccess());
            h.assertTrue(ModelRitualCoreItem.layout(output) == layout && !output.has(DataComponents.CUSTOM_NAME) && !output.has(ModDataComponents.RITUAL_MIGRATION.get()), "output never inherits source inventory or voucher");
            if (tier > 0) {
                int prior = java.util.stream.IntStream.range(0,grid.size()).filter(i -> grid.get(i).is(ModItems.MODEL_RITUAL_CORE.get())).findFirst().orElseThrow();
                grid.set(prior, layout.coreStack()); h.assertFalse(recipe.matches(CraftingInput.of(3,3,grid),world), "same family wrong tier cannot upgrade");
                grid.set(prior, ModelRitualLayout.kagutsuchi(tier - 1).coreStack()); h.assertFalse(recipe.matches(CraftingInput.of(3,3,grid),world), "another family cannot substitute shared item");
                grid.set(prior, new ItemStack(ModItems.MODEL_RITUAL_CORE.get())); h.assertFalse(recipe.matches(CraftingInput.of(3,3,grid),world), "bare shared item without layout is rejected");
                grid.set(prior, RitualMigration.voucher(new MigrationToken(UUID.randomUUID(), layout.pattern(), tier - 1))); h.assertFalse(recipe.matches(CraftingInput.of(3,3,grid),world), "stateful migration package cannot be an upgrade input");
                grid.set(prior, layout(tier - 1).coreStack()); h.assertTrue(recipe.matches(CraftingInput.of(3,3,grid),world), "exact preceding layout is accepted");
            }
        }
        h.succeed();
    }
    private OyamatsumiModelGameTests() {}
}
