package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.*;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.item.codex.BossResidualData;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.ChinkonHanshouBehavior;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.*;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.*;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.*;

/** Runs the actual item, core, menu, ritual behavior and durable migration paths for each authored tier. */
@GameTestHolder("gensokyou_models")
@PrefixGameTestTemplate(false)
public final class ModelRitualGameTests {
    private static final String TEMPLATE = "gensokyou_models:test/model_ritual";
    private static final BlockPos ANCHOR = new BlockPos(16, 3, 16);
    private static final int FLAGS = 2 | 16 | 32;
    @GameTestGenerator
    public static Collection<TestFunction> tiers() {
        List<TestFunction> tests = new ArrayList<>();
        for (int tier = 1; tier <= 5; tier++) {
            int t = tier;
            tests.add(new TestFunction("modelRitual", "gensokyou_models:t" + t + "_behavior", TEMPLATE, 400, 0, true, test -> behavior(test, t)));
            tests.add(new TestFunction("modelRitual", "gensokyou_models:t" + t + "_migration", TEMPLATE, 400, 0, true, test -> migration(test, t)));
            tests.add(new TestFunction("modelRitual", "gensokyou_models:t" + t + "_preview_protection", TEMPLATE, 400, 0, true, test -> preview(test, t)));
        }
        tests.add(new TestFunction("modelRitual", "gensokyou_models:adjacent_owners", TEMPLATE, 400, 0, true, ModelRitualGameTests::adjacent));
        tests.add(new TestFunction("modelRitual", "gensokyou_models:legacy_coexistence", TEMPLATE, 400, 0, true, ModelRitualGameTests::legacy));
        tests.add(new TestFunction("modelRitual", "gensokyou_models:rollback", TEMPLATE, 400, 0, true, ModelRitualGameTests::rollback));
        tests.add(new TestFunction("modelRitual", "gensokyou_models:creative_and_recipes", TEMPLATE, 400, 0, true, ModelRitualGameTests::creativeRecipes));
        tests.add(new TestFunction("modelRitual", "gensokyou_models:temporary_structure_loss", TEMPLATE, 400, 0, true, ModelRitualGameTests::temporaryLoss));
        tests.add(new TestFunction("modelRitual", "gensokyou_models:prototype_compatibility", TEMPLATE, 400, 0, true, ModelRitualGameTests::prototype));
        return tests;
    }
    private static FakePlayer actor(ServerLevel level, BlockPos anchor) {
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "model-ritual-test"));
        player.getAbilities().mayBuild = true;
        player.setPos(anchor.getX() + .5, anchor.getY() + 1, anchor.getZ() + 2);
        return player;
    }
    private static PackedRitualBlockEntity fresh(GameTestHelper test, int tier, BlockPos anchor, FakePlayer player) {
        var level = test.getLevel(); var layout = ModelRitualLayout.chinkon(tier);
        ModelRitualFrameworkGameTests.loadNeighborFixtures(level, anchor);
        for (BlockPos offset : layout.cells().keySet()) level.getChunk(anchor.offset(offset).getX() >> 4, anchor.offset(offset).getZ() >> 4);
        level.setBlock(anchor.below(), Blocks.STONE.defaultBlockState(), FLAGS);
        player.setItemInHand(InteractionHand.MAIN_HAND, layout.coreStack());
        player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(anchor), Direction.UP, anchor.below(), false));
        test.assertTrue(level.getBlockEntity(anchor) instanceof PackedRitualBlockEntity, "fresh core places a shared preview only");
        test.assertTrue(player.getMainHandItem().isEmpty(), "survival preview placement consumes exactly one empty core");
        var packed = (PackedRitualBlockEntity) level.getBlockEntity(anchor);
        test.assertTrue(packed.token() == null, "fresh core has no copied world credential");
        test.assertTrue(!packed.getUpdateTag(level.registryAccess()).getCompound("Preview").isEmpty(), "preview is ready on placement");
        test.assertTrue(com.bitsson.gensokyou.item.ModelRitualCoreItem.layout(packed.packageStack()) == layout, "preview recovers the original ritual and tier component");
        test.assertValueEqual(packed.getBlockState().getValue(PackedRitualBlock.MODEL_TIER), tier, "collapsed preview uses its tier's ritual core appearance");
        var originalCore = ModBlocks.RITUAL_CORE.get().defaultBlockState();
        test.assertValueEqual(packed.getBlockState().getShape(level, anchor), originalCore.getShape(level, anchor), "collapsed outline matches the existing core");
        test.assertValueEqual(packed.getBlockState().getCollisionShape(level, anchor), originalCore.getCollisionShape(level, anchor), "collapsed collision matches the existing core frame");
        return packed;
    }
    private static RitualCoreBlockEntity build(GameTestHelper test, int tier, BlockPos anchor, FakePlayer player) {
        var packed = fresh(test, tier, anchor, player);
        RitualMigration.useFresh(player, anchor, packed);
        test.assertTrue(test.getLevel().getBlockEntity(anchor) instanceof RitualCoreBlockEntity, "confirmation unfolds the full model");
        var core = (RitualCoreBlockEntity) test.getLevel().getBlockEntity(anchor);
        tick(core);
        test.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "model forms through the original ritual core");
        test.assertValueEqual(core.activeMatch().level(), tier, "model tier is authoritative");
        test.assertValueEqual(core.getCapacity(), ChinkonHanshouBehavior.capacity(tier), "original per-tier buffer capacity");
        return core;
    }
    private static ItemStack codex(int tier, String name) {
        ItemStack stack = new ItemStack(ModItems.BOSS_RESIDUAL_CODEX.get());
        stack.set(ModDataComponents.BOSS_RESIDUAL_DATA.get(), new BossResidualData(Gensokyou.id("yamame"), tier));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name)); return stack;
    }
    private static void tick(RitualCoreBlockEntity core) { for (int i = 0; i < 20; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core); }
    private static RitualPedestalBlockEntity pedestal(ServerLevel level, BlockPos pos) { return (RitualPedestalBlockEntity) level.getBlockEntity(pos); }
    static void behavior(GameTestHelper test, int tier) {
        var level = test.getLevel(); BlockPos anchor = test.absolutePos(ANCHOR); var player = actor(level, anchor);
        var core = build(test, tier, anchor, player); var layout = ModelRitualLayout.chinkon(tier);
        var slots = RitualPedestals.positions(core.activeMatch());
        test.assertValueEqual(slots.size(), 4, "four independent real pedestals");
        for (int i = 0; i < 4; i++) {
            ItemStack stack = codex(tier, "offering-" + i);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack.copy());
            BlockPos pos = slots.get(i);
            player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
            test.assertTrue(player.getMainHandItem().isEmpty(), "each tray accepts exactly the held item");
            test.assertTrue(ItemStack.isSameItemSameComponents(pedestal(level, pos).getHeld(), stack), "tray keeps exact book components");
        }
        var menu = new RitualCoreMenu(1, player.getInventory(), anchor);
        test.assertTrue(menu.coreSocketShown(), "original menu still exposes the battery socket");
        test.assertTrue(menu.getSlot(0).mayPlace(new ItemStack(ModItems.SPIRIT_CORES.get(5).get())), "original socket accepts a spirit core");
        test.assertFalse(menu.getSlot(0).mayPlace(new ItemStack(Items.STICK)), "original socket rejects unrelated items");
        player.setPos(anchor.getX() + .5, anchor.getY() + layout.bounds().maxY - 1, anchor.getZ() + 1);
        test.assertTrue(menu.stillValid(player), "menu remains usable from the tall model's top");
        player.setPos(anchor.getX() + 100, anchor.getY(), anchor.getZ());
        test.assertFalse(menu.stillValid(player), "menu closes when the player leaves the model");
        player.setPos(anchor.getX() + .5, anchor.getY() + 1, anchor.getZ() + 2);
        var behavior = new ChinkonHanshouBehavior();
        long cost = ChinkonHanshouBehavior.spiritCost(tier);
        test.assertValueEqual(behavior.onUiAction(level, anchor, core.activeMatch(), core, player, 0), net.minecraft.world.InteractionResult.FAIL, "no spirit rejects the rite");
        test.assertValueEqual(core.getStored(), 0L, "failed rite never changes buffer");
        test.assertTrue(!pedestal(level, slots.getFirst()).getHeld().isEmpty(), "failed rite never consumes book");
        core.receive(cost * 2);
        long before = core.getStored();
        if (tier < 5) {
            pedestal(level, slots.getFirst()).setHeld(codex(tier + 1, "forbidden"));
            test.assertValueEqual(behavior.onUiAction(level, anchor, core.activeMatch(), core, player, 0), net.minecraft.world.InteractionResult.FAIL, "higher-tier boss rejected");
            test.assertValueEqual(core.getStored(), before, "tier rejection never charges spirit");
            pedestal(level, slots.getFirst()).setHeld(codex(tier, "offering-0"));
        }
        test.assertValueEqual(behavior.onUiAction(level, anchor, core.activeMatch(), core, player, 0), net.minecraft.world.InteractionResult.SUCCESS, "actual one-shot rite succeeds");
        test.assertValueEqual(core.getStored(), before - cost, "exactly one original boss-tier cost charged");
        test.assertTrue(pedestal(level, slots.getFirst()).getHeld().isEmpty(), "only the first canonical book is consumed");
        for (int i = 1; i < 4; i++) test.assertTrue(!pedestal(level, slots.get(i)).getHeld().isEmpty(), "other books survive");
        var signature = ChinkonHanshouBehavior.signatureOf(level, Gensokyou.id("yamame")).orElseThrow();
        test.assertTrue(items(level, anchor, signature) >= 1 && items(level, anchor, signature) <= 2, "original boss signature output range");
        test.assertTrue(items(level, anchor, ModItems.BROKEN_SPELL_CARD_STAR.get()) <= 1, "original by-product range");
        test.assertTrue(core.sacrificeFxTicks() > 0, "successful rite triggers original sacrifice effect");
        for (int i = 1; i < 4; i++) {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            RitualPedestalBlock.handleInteraction(level, slots.get(i), player, ItemStack.EMPTY);
            test.assertTrue(pedestal(level, slots.get(i)).getHeld().isEmpty(), "each remaining book can be retrieved separately");
        }
        // Real slot-core -> cache fill preserves energy and still powers an actual second rite.
        ItemStack battery = new ItemStack(ModItems.SPIRIT_CORES.get(5).get()); SpiritCoreItem.receive(battery, cost);
        core.extract(Long.MAX_VALUE); core.setBatteryStack(battery); core.tickBatteryToCacheFill();
        test.assertValueEqual(core.getStored() + SpiritCoreItem.getStored(core.batteryStack()), cost, "battery-to-cache fill conserves spirit");
        pedestal(level, slots.getFirst()).setHeld(codex(tier, "battery-powered"));
        test.assertValueEqual(behavior.onUiAction(level, anchor, core.activeMatch(), core, player, 0), net.minecraft.world.InteractionResult.SUCCESS, "original battery payment path works");
        test.assertValueEqual(core.getStored() + SpiritCoreItem.getStored(core.batteryStack()), 0L, "slot-core and cache charged once in total");
        Gensokyou.LOGGER.info("[MODEL-REGRESSION] T{} behavior PASS: cost={}, cells={}", tier, cost, layout.cells().size());
        test.succeed();
    }
    private static void migration(GameTestHelper test, int tier) {
        var level = test.getLevel(); BlockPos anchor = test.absolutePos(ANCHOR); var player = actor(level, anchor);
        var core = build(test, tier, anchor, player); var layout = ModelRitualLayout.chinkon(tier);
        var positions = new ArrayList<>(layout.targets(anchor).keySet());
        List<BlockPos> slots = RitualPedestals.positions(core.activeMatch());
        for (int i = 0; i < 4; i++) pedestal(level, slots.get(i)).setHeld(codex(1, "saved-" + i));
        long cache = 123456; core.receive(cache);
        ItemStack battery = new ItemStack(ModItems.SPIRIT_CORES.get(2).get()); SpiritCoreItem.receive(battery, 4321000); core.setBatteryStack(battery);
        // Save and reconstruct the actual chunk NBT, not an in-memory copy of the original object.
        RitualMigration.persistWorld(level, MigrationContents.snapshot(level, positions));
        reloadBEs(level, positions); core = (RitualCoreBlockEntity) level.getBlockEntity(anchor); tick(core);
        test.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "all proxy ownership survives saved chunk reconstruction");
        test.assertValueEqual(core.getStored() + SpiritCoreItem.getStored(core.batteryStack()), cache + 4321000, "save/reload preserves total spirit");
        BlockPos[] bodies = layout.cells().values().stream().filter(c -> c.slot() < 0 && !c.offset().equals(BlockPos.ZERO)).limit(2).map(c -> anchor.offset(c.offset())).toArray(BlockPos[]::new);
        IItemHandler a = level.getCapability(Capabilities.ItemHandler.BLOCK, bodies[0], Direction.NORTH);
        IItemHandler b = level.getCapability(Capabilities.ItemHandler.BLOCK, bodies[1], Direction.SOUTH);
        test.assertTrue(a != null && b != null && a.getSlots() == 4 && b.getSlots() == 4, "different body parts expose the original four-slot endpoint");
        test.assertValueEqual(a.extractItem(0, 1, false).getCount() + b.extractItem(0, 1, false).getCount(), 1, "concurrent body accesses cannot duplicate the last item");
        pedestal(level, slots.getFirst()).setHeld(codex(1, "saved-0"));
        var tray = level.getCapability(Capabilities.ItemHandler.BLOCK, slots.getFirst(), Direction.UP);
        test.assertTrue(tray != null && tray.getSlots() == 1, "a pedestal exposes only its own real slot");
        long expectedCache = core.getStored(), expectedBattery = SpiritCoreItem.getStored(core.batteryStack());
        player.containerMenu = new RitualCoreMenu(1, player.getInventory(), anchor);
        test.assertTrue(player.containerMenu.clickMenuButton(player, RitualMigration.BUTTON_MIGRATE), "original GUI migration button handles the request");
        test.assertTrue(level.getBlockState(anchor).isAir(), "original GUI migration removes the complete model");
        var token = level.getEntitiesOfClass(ItemEntity.class, new AABB(anchor).inflate(4)).stream()
                .map(ItemEntity::getItem).filter(s -> s.has(ModDataComponents.RITUAL_MIGRATION.get()))
                .map(s -> s.get(ModDataComponents.RITUAL_MIGRATION.get())).findFirst().orElseThrow();
        test.assertValueEqual(a.getSlots(), 0, "old body capability is inert after migration");
        test.assertTrue(tray.extractItem(0, 1, false).isEmpty(), "old tray capability is inert after migration");
        test.assertValueEqual(items(level, anchor, ModItems.BOSS_RESIDUAL_CODEX.get()), 4, "four books returned exactly once");
        test.assertValueEqual(items(level, anchor, ModItems.SPIRIT_CORES.get(2).get()), 1, "one physical battery returned");
        test.assertValueEqual(items(level, anchor, ModItems.PACKED_RITUAL_ITEM.get()), 1, "only one migration package published");
        var record = MigrationLedger.get(level).record(token.id());
        test.assertValueEqual(record.data().getCompound("Structure"), layout.structure(), "model representation and exact layout version retained");
        // Restore at a different, cross-chunk location within the fixture.
        BlockPos target = anchor.offset(20, 0, 0);
        for (BlockPos pos : layout.targets(target).keySet()) level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        level.setBlock(target, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS);
        var packed = (PackedRitualBlockEntity) level.getBlockEntity(target); packed.setToken(token);
        test.assertValueEqual(packed.getBlockState().getValue(PackedRitualBlock.MODEL_TIER), tier, "model migration voucher also uses the matching core appearance");
        // An old save has no model_tier property. The load hook repairs it from the durable credential.
        level.setBlock(target, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS);
        packed.onLoad();
        test.assertValueEqual(packed.getBlockState().getValue(PackedRitualBlock.MODEL_TIER), tier, "old saved model packages repair their appearance without replacing the credential");
        RitualMigration.persistWorld(level, MigrationContents.snapshot(level, List.of(target))); reloadBEs(level, List.of(target));
        packed = (PackedRitualBlockEntity) level.getBlockEntity(target);
        test.assertTrue(packed.getUpdateTag(level.registryAccess()).contains("Preview"), "saved voucher regenerates its model preview");
        player.setPos(target.getX() + .5, target.getY() + 1, target.getZ() + 2);
        RitualMigration.use(player, target, token);
        test.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "model restoration commits and consumes credential");
        var restored = (RitualCoreBlockEntity) level.getBlockEntity(target); tick(restored);
        test.assertValueEqual(restored.getStored(), expectedCache, "only the ordinary cache travels with the package");
        test.assertTrue(restored.batteryStack().isEmpty(), "physical battery is not also restored inside the package");
        test.assertTrue(restored.pedestalPositions().stream().allMatch(p -> pedestal(level, p).getHeld().isEmpty()), "returned books are not cloned into new trays");
        test.assertValueEqual(expectedCache + expectedBattery, cache + 4321000, "cache and physical core are separate conserved balances");
        RitualMigration.use(player, target, token);
        test.assertValueEqual(restored.getStored(), expectedCache, "duplicate credential cannot restore spirit again");
        test.assertValueEqual(items(level, anchor, ModItems.BOSS_RESIDUAL_CODEX.get()), 4, "duplicate request never repeats source drops");
        Gensokyou.LOGGER.info("[MODEL-REGRESSION] T{} migration PASS: cache={}, battery={}", tier, expectedCache, expectedBattery);
        test.succeed();
    }
    private static void preview(GameTestHelper test, int tier) {
        var level = test.getLevel(); BlockPos anchor = test.absolutePos(ANCHOR); var player = actor(level, anchor); var layout = ModelRitualLayout.chinkon(tier);
        var packed = fresh(test, tier, anchor, player);
        BlockPos obstacle = layout.cells().keySet().stream().filter(o -> !o.equals(BlockPos.ZERO)).findFirst().map(anchor::offset).orElseThrow();
        level.setBlock(obstacle, Blocks.STONE.defaultBlockState(), FLAGS);
        RitualMigration.useFresh(player, anchor, packed);
        test.assertTrue(level.getBlockState(obstacle).is(Blocks.STONE) && level.getBlockEntity(anchor) == packed, "first obstacle click never writes the model");
        level.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), FLAGS);
        RitualMigration.useFresh(player, anchor, packed);
        test.assertTrue(level.getBlockState(obstacle).is(Blocks.CHEST), "changed confirmation never destroys a protected chest");
        level.setBlock(obstacle, Blocks.DIRT.defaultBlockState(), FLAGS);
        RitualMigration.useFresh(player, anchor, packed);
        test.assertTrue(level.getBlockState(obstacle).is(Blocks.DIRT), "changed normal obstacle requires new confirmation");
        RitualMigration.useFresh(player, anchor, packed);
        test.assertTrue(level.getBlockState(anchor).is(ModBlocks.CHINKON_MONUMENT.get()), "second unchanged confirmation unfolds the model");
        var core = (RitualCoreBlockEntity) level.getBlockEntity(anchor); tick(core);
        for (BlockPos pos : List.of(anchor, obstacle, core.pedestalPositions().getFirst())) {
            test.assertTrue(NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, level.getBlockState(pos), player)).isCanceled(), "ordinary and creative breaking blocked for every role");
            test.assertValueEqual(level.getBlockState(pos).getDestroySpeed(level, pos), -1F, "all roles are unbreakable outside migration");
            test.assertValueEqual(level.getBlockState(pos).getPistonPushReaction(), net.minecraft.world.level.material.PushReaction.BLOCK, "all roles block piston movement");
            test.assertFalse(level.getBlockState(pos).canEntityDestroy(level, pos, player), "entity destruction cannot bypass model protection");
            var snapshot = net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, pos);
            test.assertTrue(NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(snapshot, level.getBlockState(pos.below()), player)).isCanceled(), "external replacement through placement events cannot move model roles");
        }
        var protectedPositions = List.of(anchor, obstacle, core.pedestalPositions().getFirst());
        var explosion = new net.minecraft.world.level.Explosion(level, null, anchor.getX(), anchor.getY(), anchor.getZ(), 20, false,
                net.minecraft.world.level.Explosion.BlockInteraction.DESTROY, protectedPositions);
        var detonation = new net.neoforged.neoforge.event.level.ExplosionEvent.Detonate(level, explosion, new ArrayList<>());
        NeoForge.EVENT_BUS.post(detonation);
        test.assertTrue(detonation.getAffectedBlocks().isEmpty(), "all model roles are filtered from actual detonation events");
        test.assertTrue(RitualMigration.packingPlan(player, core).getCompound("Structure").getString("Representation").equals("model"), "protection does not block authorized GUI migration preflight");
        test.succeed();
    }
    private static void adjacent(GameTestHelper test) {
        var level = test.getLevel(); BlockPos a = test.absolutePos(ANCHOR), b = a.offset(5, 0, 0);
        var player = actor(level, a); var ca = build(test, 1, a, player); player.setPos(b.getX(), b.getY() + 1, b.getZ() + 2); var cb = build(test, 1, b, player);
        var positions = new ArrayList<>(ModelRitualLayout.chinkon(1).targets(a).keySet()); positions.addAll(ModelRitualLayout.chinkon(1).targets(b).keySet());
        RitualMigration.persistWorld(level, MigrationContents.snapshot(level, positions)); reloadBEs(level, positions);
        for (var anchor : List.of(a, b)) for (BlockPos offset : ModelRitualLayout.chinkon(1).cells().keySet())
            test.assertValueEqual(ModelRitualAssembly.link(level, anchor.offset(offset)).anchor(anchor.offset(offset)), anchor, "adjacent reloaded parts retain their unique anchor");
        test.succeed();
    }
    private static void legacy(GameTestHelper test) {
        var level = test.getLevel(); BlockPos anchor = test.absolutePos(ANCHOR); var player = actor(level, anchor); build(test, 1, anchor, player);
        BlockPos old = anchor.offset(20, 2, 0); var pattern = RitualPatternLoader.byId(RitualBehaviors.CHINKON_HANSHOU).orElseThrow();
        for (var entry : RitualBuilderPlacement.sliceFor(pattern, 1).blocks()) {
            BlockPos pos = old.offset(entry.x(), entry.y(), entry.z()); level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
            BlockState state = RitualBuilderPlacement.resolveState(pattern, entry, 1); if (state != null) level.setBlock(pos, state, FLAGS);
        }
        var core = (RitualCoreBlockEntity) level.getBlockEntity(old); tick(core);
        test.assertTrue(core.activeMatch() != null && !core.activeMatch().isModel(), "old structure still forms alongside the model");
        player.setPos(old.getX() + .5, old.getY() + 1, old.getZ() + 2);
        var token = RitualMigration.pack(player, core, stage -> {}); var record = MigrationLedger.get(level).record(token.id());
        test.assertFalse(record.data().getCompound("Structure").contains("Representation"), "old voucher keeps the original missing-field legacy format");
        level.setBlock(old, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) level.getBlockEntity(old)).setToken(token);
        test.assertValueEqual(level.getBlockState(old).getValue(PackedRitualBlock.MODEL_TIER), 0, "legacy voucher keeps its original package appearance");
        RitualMigration.use(player, old, token);
        test.assertTrue(level.getBlockState(old).is(ModBlocks.RITUAL_CORE.get()), "old voucher restores old geometry, not a monument");
        test.assertTrue(level.getBlockState(anchor).is(ModBlocks.CHINKON_MONUMENT.get()), "old migration leaves the neighboring model untouched");
        test.succeed();
    }
    private static void rollback(GameTestHelper test) {
        var level = test.getLevel(); BlockPos anchor = test.absolutePos(ANCHOR); var player = actor(level, anchor); var core = build(test, 2, anchor, player); core.receive(98765);
        var token = RitualMigration.pack(player, core, stage -> {}); var record = MigrationLedger.get(level).record(token.id());
        level.setBlock(anchor, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) level.getBlockEntity(anchor)).setToken(token);
        try { RitualMigration.expand(player, anchor, record, RitualMigration.expansionPlan(level, anchor, record), List.of(), stage -> { if (stage.equals("target_written")) throw new IllegalStateException("injected model rollback"); }); test.fail("expected expansion failure"); }
        catch (IllegalStateException expected) { test.assertValueEqual(expected.getMessage(), "injected model rollback", "failure injected after complete target write"); }
        test.assertValueEqual(record.stage(), MigrationLedger.Stage.SEALED, "failed model expansion preserves retryable credential");
        test.assertTrue(level.getBlockEntity(anchor) instanceof PackedRitualBlockEntity, "rollback restores preview package");
        RitualMigration.use(player, anchor, token); var restored = (RitualCoreBlockEntity) level.getBlockEntity(anchor); tick(restored);
        test.assertValueEqual(restored.getStored(), 98765L, "retry restores ordinary cache once"); test.succeed();
    }
    private static void creativeRecipes(GameTestHelper test) {
        var level = test.getLevel(); var tab = ModCreativeTabs.RITUAL_CORES_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), true, level.registryAccess()));
        List<ItemStack> display = new ArrayList<>(tab.getDisplayItems());
        test.assertValueEqual(display.size(), ModelRitualLayout.all().size(), "dedicated creative tab contains every registered model tier");
        for (int i = 0; i < 5; i++) {
            var layout = ModelRitualLayout.chinkon(i + 1); ItemStack stack = display.get(i);
            test.assertTrue(stack.is(ModItems.MODEL_RITUAL_CORE.get()) && com.bitsson.gensokyou.item.ModelRitualCoreItem.layout(stack) == layout && !stack.has(ModDataComponents.RITUAL_MIGRATION.get()), "shared item, ordered ritual/tier components, stateless identity");
            var holder = level.getRecipeManager().byKey(layout.id()).orElseThrow();
            test.assertTrue(holder.value() instanceof net.minecraft.world.item.crafting.ShapelessRecipe, "all tiers have real vanilla shapeless recipes discoverable by JEI");
            var recipe = (net.minecraft.world.item.crafting.ShapelessRecipe) holder.value();
            test.assertValueEqual(recipe.getIngredients().size(), 9, "recipe fits a standard crafting table");
            List<ItemStack> grid = recipe.getIngredients().stream().map(ingredient -> ingredient.getItems()[0].copy()).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
            grid.getFirst().set(DataComponents.CUSTOM_NAME, Component.literal("input components must not travel"));
            Collections.reverse(grid);
            var input = net.minecraft.world.item.crafting.CraftingInput.of(3, 3, grid);
            test.assertTrue(recipe.matches(input, level), "ingredient order is irrelevant");
            ItemStack result = recipe.assemble(input, level.registryAccess());
            test.assertTrue(result.is(ModItems.MODEL_RITUAL_CORE.get()) && com.bitsson.gensokyou.item.ModelRitualCoreItem.layout(result) == layout && !result.has(DataComponents.CUSTOM_NAME) && !result.has(ModDataComponents.RITUAL_MIGRATION.get()), "crafting produces a fresh component core without copying input state");
            if (i > 0) {
                int previous = -1; for (int j = 0; j < grid.size(); j++) if (grid.get(j).getItem() instanceof com.bitsson.gensokyou.item.ModelRitualCoreItem) previous = j;
                test.assertTrue(previous >= 0, "higher tiers require the preceding fresh core");
                grid.set(previous, RitualMigration.voucher(new MigrationToken(UUID.randomUUID(), layout.pattern(), i)));
                test.assertFalse(recipe.matches(net.minecraft.world.item.crafting.CraftingInput.of(3, 3, grid), level), "a stateful migration voucher cannot be consumed by an upgrade recipe");
            }
        }
        test.succeed();
    }
    private static void temporaryLoss(GameTestHelper test) {
        var level = test.getLevel(); BlockPos anchor = test.absolutePos(ANCHOR); var player = actor(level, anchor); var core = build(test, 5, anchor, player);
        BlockPos part = ModelRitualLayout.chinkon(5).cells().values().stream().filter(c -> c.slot() < 0 && !c.offset().equals(BlockPos.ZERO)).findFirst().map(c -> anchor.offset(c.offset())).orElseThrow();
        var state = level.getBlockState(part); var tag = level.getBlockEntity(part).saveWithFullMetadata(level.registryAccess());
        var handler = level.getCapability(Capabilities.ItemHandler.BLOCK, part, Direction.NORTH);
        level.removeBlockEntity(part); level.setBlock(part, Blocks.AIR.defaultBlockState(), FLAGS); tick(core);
        test.assertTrue(core.activeMatch() == null, "missing model cell suspends the original ritual lifecycle");
        test.assertValueEqual(level.getBlockState(anchor).getValue(RitualCoreBlock.TIER), 5, "temporary structure loss never rewrites model identity to T1");
        test.assertValueEqual(handler.getSlots(), 0, "cached endpoint becomes inert on structure loss");
        level.setBlock(part, state, FLAGS); level.setBlockEntity(BlockEntity.loadStatic(part, state, tag, level.registryAccess())); tick(core);
        test.assertValueEqual(core.activeMatch().level(), 5, "restoring the original cell reforms the same T5 model");
        test.succeed();
    }
    private static void prototype(GameTestHelper test) {
        var level = test.getLevel(); BlockPos anchor = test.absolutePos(ANCHOR); var player = actor(level, anchor);
        for (BlockPos offset : ChinkonGeometry.cells()) {
            BlockPos pos = anchor.offset(offset); level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
            var state = offset.equals(BlockPos.ZERO) ? ModBlocks.CHINKON_MONUMENT.get().defaultBlockState()
                    : ChinkonPrototypeCompatibility.isPedestalOffset(offset) ? ModBlocks.CHINKON_MONUMENT_PEDESTAL.get().defaultBlockState() : ModBlocks.CHINKON_MONUMENT_PART.get().defaultBlockState();
            level.setBlock(pos, state, FLAGS);
            if (state.is(ModBlocks.CHINKON_MONUMENT_PART.get())) level.removeBlockEntity(pos);
            if (level.getBlockEntity(pos) instanceof RitualPedestalBlockEntity pedestal) pedestal.setHeld(codex(1, "old sample"));
        }
        var core = (RitualCoreBlockEntity) level.getBlockEntity(anchor); tick(core);
        test.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "unversioned T1 interaction sample upgrades to the formal layout");
        for (BlockPos pos : core.pedestalPositions()) test.assertTrue(!pedestal(level, pos).getHeld().isEmpty(), "prototype upgrade preserves each original book");
        RitualMigration.pack(player, core, stage -> {});
        test.assertValueEqual(items(level, anchor, ModItems.BOSS_RESIDUAL_CODEX.get()), 4, "upgraded prototype uses the formal migration transaction");
        test.succeed();
    }
    static void reloadBEs(ServerLevel level, Collection<BlockPos> positions) {
        Map<ChunkPos, CompoundTag> chunks = new HashMap<>();
        for (BlockPos pos : positions) {
            CompoundTag chunk = chunks.computeIfAbsent(new ChunkPos(pos), key -> level.getChunkSource().chunkMap.read(key).join().orElseThrow());
            for (Tag value : chunk.getList("block_entities", Tag.TAG_COMPOUND)) {
                CompoundTag saved = (CompoundTag) value;
                if (saved.getInt("x") == pos.getX() && saved.getInt("y") == pos.getY() && saved.getInt("z") == pos.getZ()) {
                    BlockEntity be = BlockEntity.loadStatic(pos, level.getBlockState(pos), saved.copy(), level.registryAccess());
                    if (be == null) throw new IllegalStateException("Cannot reload model BE"); level.removeBlockEntity(pos); level.setBlockEntity(be);
                }
            }
        }
    }
    private static int items(ServerLevel level, BlockPos anchor, Item item) { return level.getEntitiesOfClass(ItemEntity.class, new AABB(anchor).inflate(4), e -> e.getItem().is(item)).stream().mapToInt(e -> e.getItem().getCount()).sum(); }
}
