package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.*;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.KagutsuchiFlameBehavior;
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
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.*;

import java.util.*;

/** Actual fuel, socket, item placement and durable migration; never a parallel simulated behavior. */
@GameTestHolder("gensokyou_models")
@PrefixGameTestTemplate(false)
public final class KagutsuchiModelGameTests {
    private static final String TEMPLATE = "gensokyou_models:test/model_ritual";
    private static final BlockPos ANCHOR = new BlockPos(16, 3, 16);
    private static final int FLAGS = 2 | 16 | 32;
    @GameTestGenerator public static Collection<TestFunction> tiers() {
        List<TestFunction> tests = new ArrayList<>();
        for (int tier = 0; tier <= 3; tier++) {
            int t = tier;
            tests.add(new TestFunction("modelRitual", "gensokyou_models:kagutsuchi_t" + t + "_fuel", TEMPLATE, 400, 0, true, h -> fuel(h, t)));
            tests.add(new TestFunction("modelRitual", "gensokyou_models:kagutsuchi_t" + t + "_migration", TEMPLATE, 400, 0, true, h -> migration(h, t)));
            tests.add(new TestFunction("modelRitual", "gensokyou_models:kagutsuchi_t" + t + "_protection", TEMPLATE, 400, 0, true, h -> protection(h, t)));
        }
        tests.add(new TestFunction("modelRitual", "gensokyou_models:kagutsuchi_creative_recipes", TEMPLATE, 400, 0, true, KagutsuchiModelGameTests::creativeRecipes));
        tests.add(new TestFunction("modelRitual", "gensokyou_models:kagutsuchi_legacy_and_chinkon", TEMPLATE, 400, 0, true, KagutsuchiModelGameTests::coexist));
        tests.add(new TestFunction("modelRitual", "gensokyou_models:kagutsuchi_rollback", TEMPLATE, 400, 0, true, KagutsuchiModelGameTests::rollback));
        return tests;
    }
    private static FakePlayer actor(ServerLevel world, BlockPos at) {
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "kagutsuchi-model")) {
            @Override public void displayClientMessage(net.minecraft.network.chat.Component message, boolean overlay) {
                com.bitsson.gensokyou.Gensokyou.LOGGER.info("[KAGUTSUCHI-TEST] {} at {}", message.getString(), at);
            }
        };
        player.getAbilities().mayBuild = true;
        player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        return player;
    }
    private static void tick(RitualCoreBlockEntity core, int count) {
        for (int i = 0; i < count; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }
    private static PackedRitualBlockEntity fresh(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        var world = h.getLevel(); var layout = ModelRitualLayout.kagutsuchi(tier);
        ModelRitualFrameworkGameTests.loadNeighborFixtures(world, at);
        for (BlockPos pos : layout.targets(at).keySet()) world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        world.setBlock(at.below(), Blocks.STONE.defaultBlockState(), FLAGS);
        player.setItemInHand(InteractionHand.MAIN_HAND, layout.coreStack());
        player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity, "fresh item places preview, not an expanded rite");
        var packed = (PackedRitualBlockEntity) world.getBlockEntity(at);
        h.assertTrue(player.getMainHandItem().isEmpty() && packed.token() == null, "exactly one stateless survival core consumed");
        h.assertTrue(com.bitsson.gensokyou.item.ModelRitualCoreItem.layout(packed.packageStack()) == layout, "preview returns the original ritual and tier component");
        h.assertTrue(packed.getUpdateTag(world.registryAccess()).contains("Preview"), "preview available immediately");
        h.assertTrue(packed.getBlockState().getValue(PackedRitualBlock.MODEL_CORE), "tier zero is also a dormant model core, not a legacy cube");
        h.assertValueEqual(packed.getBlockState().getValue(PackedRitualBlock.MODEL_TIER), tier, "correct collapsed tier");
        h.assertValueEqual(packed.getBlockState().getShape(world, at), ModBlocks.RITUAL_CORE.get().defaultBlockState().getShape(world, at), "same collapsed core shape at all tiers");
        return packed;
    }
    private static RitualCoreBlockEntity build(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        RitualMigration.useFresh(player, at, fresh(h, tier, at, player));
        h.assertTrue(h.getLevel().getBlockEntity(at) instanceof RitualCoreBlockEntity, "confirmed core expands");
        var core = (RitualCoreBlockEntity) h.getLevel().getBlockEntity(at); tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "same original ritual lifecycle forms model");
        h.assertValueEqual(core.activeMatch().patternId(), RitualBehaviors.KAGUTSUICHI, "not mistaken for Chinkon");
        h.assertValueEqual(core.activeMatch().level(), tier, "exact tier retained");
        h.assertValueEqual(core.getCapacity(), RitualCoreBlockEntity.kagutsuchiCapacity(tier), "original buffer formula");
        h.assertValueEqual(core.pedestalPositions().size(), 4, "four real offering inventories");
        var layout = ModelRitualLayout.kagutsuchi(tier);
        for (int i = 0; i < 4; i++) h.assertValueEqual(core.pedestalPositions().get(i), at.offset(layout.slot(i).cell()), "canonical N/W/E/S fuel order");
        return core;
    }
    private static RitualPedestalBlockEntity pedestal(ServerLevel world, BlockPos pos) { return (RitualPedestalBlockEntity) world.getBlockEntity(pos); }
    static void fuel(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(ANCHOR); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = ModelRitualLayout.kagutsuchi(tier);
        var menu = new RitualCoreMenu(1, player.getInventory(), at); player.containerMenu = menu;
        h.assertTrue(RitualRulesResolver.forMatch(core.activeMatch()).orElseThrow().toggleable(), "business start/stop rule is independent of legacy structure data");
        h.assertTrue(menu.coreSocketShown() && menu.getSlot(0).mayPlace(new ItemStack(ModItems.SPIRIT_CORES.getFirst().get())), "original spirit socket usable");
        h.assertTrue(menu.clickMenuButton(player, RitualCoreMenu.BUTTON_START), "original GUI starts generator");
        tick(core, 20); h.assertValueEqual(core.getStored(), 0L, "no fuel never generates free spirit");
        Item[] inputs = {Items.OAK_LOG, Items.LAVA_BUCKET, Items.DIAMOND, Items.COAL};
        for (int i = 0; i < 4; i++) {
            int slot = i;
            BlockPos hit = layout.cells().values().stream().filter(c -> c.slot() == slot).findFirst().map(c -> at.offset(c.offset())).orElseThrow();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(inputs[i]));
            player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(hit), Direction.UP, hit, false));
            h.assertTrue(player.getMainHandItem().isEmpty() && pedestal(world, core.pedestalPositions().get(i)).getHeld().is(inputs[i]), "rim interaction reaches exact real slot");
        }
        ItemStack battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); core.setBatteryStack(battery);
        tick(core, 20);
        h.assertTrue(pedestal(world, core.pedestalPositions().getFirst()).getHeld().isEmpty(), "north fuel swallowed first");
        h.assertTrue(pedestal(world, core.pedestalPositions().get(1)).getHeld().is(Items.LAVA_BUCKET), "next fuel not touched early");
        h.assertValueEqual(core.getStored() + SpiritCoreItem.getStored(battery), (long) KagutsuchiFlameBehavior.productionRatePerSecond(tier), "exact one-second production and real socket charging");
        h.assertTrue(SpiritCoreItem.getStored(battery) > 0, "cache flows into actual socket core");
        core.setBatteryStack(ItemStack.EMPTY);
        int remaining = core.burnRemainingTicks(); long stored = core.getStored();
        menu.clickMenuButton(player, RitualCoreMenu.BUTTON_STOP); tick(core, 20);
        h.assertValueEqual(core.burnRemainingTicks(), remaining, "stop freezes batch"); h.assertValueEqual(core.getStored(), stored, "stop produces nothing");
        var saved = core.saveWithFullMetadata(world.registryAccess());
        var reloaded = BlockEntity.loadStatic(at, core.getBlockState(), saved, world.registryAccess());
        world.removeBlockEntity(at); world.setBlockEntity(reloaded); core = (RitualCoreBlockEntity) reloaded; tick(core, 20);
        h.assertValueEqual(core.burnRemainingTicks(), remaining, "stopped batch and original fuel timer survive NBT reload");
        menu.clickMenuButton(player, RitualCoreMenu.BUTTON_START); tick(core, remaining);
        h.assertTrue(core.isBurning() && core.burnFuelIcon().is(Items.LAVA_BUCKET), "next batch ignites without a gap");
        h.assertTrue(pedestal(world, core.pedestalPositions().get(1)).getHeld().is(Items.BUCKET), "lava container returned to its real original tray");
        var clientReplica = new RitualCoreBlockEntity(at, core.getBlockState());
        clientReplica.loadWithComponents(core.getUpdateTag(world.registryAccess()), world.registryAccess());
        h.assertTrue(clientReplica.renderState().enabled() && (clientReplica.renderState().movingMask() & RitualRenderState.MASK_KAGUTSUCHI_BURNING) != 0,
                "actual update tag carries the burning animation mask to client");
        core.receive(Long.MAX_VALUE); tick(core, core.burnRemainingTicks());
        h.assertTrue(!core.isBurning() && pedestal(world, core.pedestalPositions().get(3)).getHeld().is(Items.COAL), "full cache finishes empty burn then stalls without consuming new fuel");
        long routed = core.extractRouted(Long.MAX_VALUE) + core.extractRouted(Long.MAX_VALUE);
        h.assertValueEqual(routed, (long) KagutsuchiFlameBehavior.maxOutputRatePerSecond(tier), "real route endpoint shares one independent output budget");
        core.extract(Long.MAX_VALUE); tick(core, 1);
        h.assertTrue(core.isBurning() && core.burnFuelIcon().is(Items.COAL), "making space automatically resumes with next canonical fuel");
        h.assertTrue(pedestal(world, core.pedestalPositions().get(2)).getHeld().is(Items.DIAMOND), "nonfuel never consumed");
        Gensokyou.LOGGER.info("[KAGUTSUCHI-MODEL] T{} fuel/socket/batch PASS", tier); h.succeed();
    }
    static void migration(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(ANCHOR); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = ModelRitualLayout.kagutsuchi(tier);
        var positions = new ArrayList<>(layout.cells().keySet().stream().map(at::offset).toList());
        Item[] inputs = {Items.DIAMOND, Items.EMERALD, Items.AMETHYST_SHARD, Items.IRON_INGOT};
        for (int i = 0; i < 4; i++) pedestal(world, core.pedestalPositions().get(i)).setHeld(new ItemStack(inputs[i]));
        core.receive(321); ItemStack battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); SpiritCoreItem.receive(battery, 4321); core.setBatteryStack(battery);
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, positions)); ModelRitualGameTests.reloadBEs(world, positions);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        h.assertValueEqual(ModelRitualLayout.forMatch(core.activeMatch()), layout, "disk reload retains exact ritual and tier, including zero");
        var body = layout.cells().values().stream().filter(c -> c.slot() < 0 && !c.offset().equals(BlockPos.ZERO)).limit(2).map(c -> at.offset(c.offset())).toList();
        var a = world.getCapability(Capabilities.ItemHandler.BLOCK, body.get(0), Direction.NORTH);
        var b = world.getCapability(Capabilities.ItemHandler.BLOCK, body.get(1), Direction.SOUTH);
        h.assertTrue(a != null && b != null && a.getSlots() == 4, "different parts share original four-slot automation");
        h.assertValueEqual(a.extractItem(0, 1, false).getCount() + b.extractItem(0, 1, false).getCount(), 1, "concurrent last-item extraction cannot duplicate");
        pedestal(world, core.pedestalPositions().getFirst()).setHeld(new ItemStack(inputs[0]));
        var tray = world.getCapability(Capabilities.ItemHandler.BLOCK, core.pedestalPositions().getFirst(), Direction.UP);
        h.assertTrue(tray != null && tray.getSlots() == 1, "tray automation exposes only its own inventory");
        player.containerMenu = new RitualCoreMenu(1, player.getInventory(), at);
        h.assertTrue(player.containerMenu.clickMenuButton(player, RitualMigration.BUTTON_MIGRATE), "original GUI migration used");
        h.assertTrue(world.getBlockState(at).isAir(), "migration removes entire assembly");
        h.assertValueEqual(a.getSlots(), 0, "cached body access invalidated"); h.assertTrue(tray.extractItem(0, 1, false).isEmpty(), "cached tray access invalidated");
        for (Item item : inputs) h.assertValueEqual(items(world, at, item), 1, "each distinct offering returned once");
        h.assertValueEqual(items(world, at, battery.getItem()), 1, "one real battery returned");
        var token = world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(4)).stream().map(ItemEntity::getItem)
                .filter(s -> s.has(ModDataComponents.RITUAL_MIGRATION.get())).map(s -> s.get(ModDataComponents.RITUAL_MIGRATION.get())).findFirst().orElseThrow();
        var record = MigrationLedger.get(world).record(token.id()); h.assertValueEqual(record.data().getCompound("Structure"), layout.structure(), "exact representation and fingerprint travels");
        BlockPos target = at.offset(20, 0, 0); player.setPos(target.getX() + .5, target.getY() + 1, target.getZ() + 2);
        for (BlockPos pos : layout.targets(target).keySet()) world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        ModelRitualFrameworkGameTests.loadNeighborFixtures(world, target);
        world.setBlock(target, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(target)).setToken(token);
        RitualMigration.use(player, target, token);
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "restore commits");
        var restored = (RitualCoreBlockEntity) world.getBlockEntity(target); tick(restored, 20);
        h.assertValueEqual(restored.getStored(), 321L, "ordinary cache conserved");
        h.assertTrue(restored.batteryStack().isEmpty() && restored.pedestalPositions().stream().allMatch(p -> pedestal(world, p).getHeld().isEmpty()), "returned inventories never copied into restored rite");
        RitualMigration.use(player, target, token); h.assertValueEqual(restored.getStored(), 321L, "duplicate voucher inert");
        Gensokyou.LOGGER.info("[KAGUTSUCHI-MODEL] T{} persistence/migration PASS", tier); h.succeed();
    }
    private static void protection(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(ANCHOR); var player = actor(world, at); var layout = ModelRitualLayout.kagutsuchi(tier);
        var packed = fresh(h, tier, at, player);
        BlockPos empty = layout.targets(at).entrySet().stream().filter(e -> e.getValue().isAir()).findFirst().orElseThrow().getKey();
        world.setBlock(empty, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed && world.getBlockState(empty).is(Blocks.CHEST), "visual-only clearance protects containers too");
        world.setBlock(empty, Blocks.STONE.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed, "first normal-clearance conflict requires confirmation");
        RitualMigration.useFresh(player, at, packed);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        h.assertTrue(world.getBlockState(empty).isAir() && world.getBlockEntity(empty) == null, "pure visual motion reserves air, never creates a proxy BE");
        for (BlockPos pos : List.of(at, core.pedestalPositions().getFirst())) {
            h.assertTrue(NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(world, pos, world.getBlockState(pos), player)).isCanceled(), "no ordinary or creative teardown");
            h.assertFalse(world.getBlockState(pos).canEntityDestroy(world, pos, player), "entity destruction blocked");
        }
        var menu = new RitualCoreMenu(1, player.getInventory(), at);
        player.setPos(at.getX(), at.getY() + layout.bounds().maxY - 1, at.getZ()); h.assertTrue(menu.stillValid(player), "large upper body still reaches original menu");
        player.setPos(at.getX() + 100, at.getY(), at.getZ()); h.assertFalse(menu.stillValid(player), "leaving the rite closes menu");
        var part = layout.cells().values().stream().filter(c -> c.slot() < 0 && !c.offset().equals(BlockPos.ZERO)).findFirst().map(c -> at.offset(c.offset())).orElseThrow();
        var state = world.getBlockState(part); var tag = world.getBlockEntity(part).saveWithFullMetadata(world.registryAccess());
        world.removeBlockEntity(part); world.setBlock(part, Blocks.AIR.defaultBlockState(), FLAGS); tick(core, 20);
        h.assertTrue(core.activeMatch() == null, "missing proxy suspends ritual");
        h.assertValueEqual(world.getBlockState(at).getValue(RitualCoreBlock.TIER), tier, "missing structure never rewrites physical tier");
        world.setBlock(part, state, FLAGS); world.setBlockEntity(BlockEntity.loadStatic(part, state, tag, world.registryAccess())); tick(core, 20);
        h.assertValueEqual(ModelRitualLayout.forMatch(core.activeMatch()), layout, "same ritual reforms after repair");
        h.succeed();
    }
    private static void creativeRecipes(GameTestHelper h) {
        var world = h.getLevel(); var tab = ModCreativeTabs.RITUAL_CORES_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(), true, world.registryAccess()));
        List<ItemStack> display = new ArrayList<>(tab.getDisplayItems()); h.assertValueEqual(display.size(), ModelRitualLayout.all().size(), "all migrated tiers remain registered");
        for (int t = 0; t <= 3; t++) {
            var layout = ModelRitualLayout.kagutsuchi(t); ItemStack stack = display.get(5 + t);
            h.assertTrue(stack.is(ModItems.MODEL_RITUAL_CORE.get()) && com.bitsson.gensokyou.item.ModelRitualCoreItem.layout(stack) == layout && !stack.has(ModDataComponents.RITUAL_MIGRATION.get()), "one creative item, ritual-grouped tier components, no world token");
            var restored = ItemStack.parse(world.registryAccess(), stack.save(world.registryAccess())).orElseThrow();
            h.assertTrue(com.bitsson.gensokyou.item.ModelRitualCoreItem.layout(restored) == layout, "layout component survives stack save/load");
            var recipe = (net.minecraft.world.item.crafting.ShapelessRecipe) world.getRecipeManager().byKey(layout.id()).orElseThrow().value();
            h.assertValueEqual(recipe.getIngredients().size(), 9, "real JEI-discoverable nine-slot recipe");
            var grid = recipe.getIngredients().stream().map(i -> i.getItems()[0].copy()).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
            grid.getFirst().set(DataComponents.CUSTOM_NAME, Component.literal("never copy input components")); Collections.reverse(grid);
            var input = net.minecraft.world.item.crafting.CraftingInput.of(3, 3, grid);
            h.assertTrue(recipe.matches(input, world), "ingredient order irrelevant");
            var result = recipe.assemble(input, world.registryAccess());
            h.assertTrue(result.is(ModItems.MODEL_RITUAL_CORE.get()) && com.bitsson.gensokyou.item.ModelRitualCoreItem.layout(result) == layout && !result.has(DataComponents.CUSTOM_NAME) && !result.has(ModDataComponents.RITUAL_MIGRATION.get()), "new component output never inherits inventory or migration identity");
            if (t > 0) {
                int prior = java.util.stream.IntStream.range(0, grid.size()).filter(i -> grid.get(i).is(ModItems.MODEL_RITUAL_CORE.get())).findFirst().orElseThrow();
                grid.set(prior, ModelRitualLayout.chinkon(t).coreStack());
                h.assertFalse(recipe.matches(net.minecraft.world.item.crafting.CraftingInput.of(3, 3, grid), world), "another ritual cannot replace an upgrade ingredient sharing the item ID");
                grid.set(prior, layout.coreStack());
                h.assertFalse(recipe.matches(net.minecraft.world.item.crafting.CraftingInput.of(3, 3, grid), world), "another tier cannot replace the preceding core");
                grid.set(prior, new ItemStack(ModItems.kagutsuchiModelCores().get(t - 1).get()));
                h.assertTrue(recipe.matches(net.minecraft.world.item.crafting.CraftingInput.of(3, 3, grid), world), "legacy empty cores remain valid upgrade inputs");
                for (int i = 0; i < grid.size(); i++) if (grid.get(i).getItem() instanceof com.bitsson.gensokyou.item.ModelRitualCoreItem)
                    grid.set(i, RitualMigration.voucher(new MigrationToken(UUID.randomUUID(), layout.pattern(), t - 1)));
                h.assertFalse(recipe.matches(net.minecraft.world.item.crafting.CraftingInput.of(3, 3, grid), world), "upgrade rejects stateful migration package");
            }
        }
        h.succeed();
    }
    private static void coexist(GameTestHelper h) {
        var world = h.getLevel(); var at = h.absolutePos(ANCHOR); var player = actor(world, at); var flame = build(h, 1, at, player);
        BlockPos chinkon = at.offset(14, 0, 0); var other = ModelRitualLayout.chinkon(1);
        for (var e : other.targets(chinkon).entrySet()) { world.getChunk(e.getKey().getX() >> 4, e.getKey().getZ() >> 4); world.setBlock(e.getKey(), e.getValue(), FLAGS); }
        ModelRitualAssembly.bind(world, chinkon, other); tick((RitualCoreBlockEntity) world.getBlockEntity(chinkon), 20);
        var positions = new ArrayList<>(ModelRitualLayout.kagutsuchi(1).cells().keySet().stream().map(at::offset).toList()); positions.addAll(other.targets(chinkon).keySet());
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, positions)); ModelRitualGameTests.reloadBEs(world, positions);
        h.assertValueEqual(ModelRitualAssembly.link(world, at.offset(ModelRitualLayout.kagutsuchi(1).slot(0).cell())).layout().pattern(), RitualBehaviors.KAGUTSUICHI, "flame ownership survives next to same-tier Chinkon");
        h.assertValueEqual(ModelRitualAssembly.link(world, chinkon.offset(other.slot(0).cell())).layout(), other, "same-tier Chinkon ownership unchanged");
        BlockPos old = at.offset(0, 0, 20); var pattern = RitualPatternLoader.byId(RitualBehaviors.KAGUTSUICHI).orElseThrow();
        for (var e : RitualBuilderPlacement.sliceFor(pattern, 0).blocks()) {
            var pos = old.offset(e.x(), e.y(), e.z()); world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
            var state = RitualBuilderPlacement.resolveState(pattern, e, 0); if (state != null) world.setBlock(pos, state, FLAGS);
        }
        var legacy = (RitualCoreBlockEntity) world.getBlockEntity(old); tick(legacy, 20);
        h.assertTrue(legacy.activeMatch() != null && !legacy.activeMatch().isModel(), "legacy flame array still forms");
        player.setPos(old.getX() + .5, old.getY() + 1, old.getZ() + 2); var token = RitualMigration.pack(player, legacy, s -> {});
        world.setBlock(old, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(old)).setToken(token); RitualMigration.use(player, old, token);
        h.assertTrue(world.getBlockState(old).is(ModBlocks.RITUAL_CORE.get()), "old voucher restores old array, not model"); h.succeed();
    }
    private static void rollback(GameTestHelper h) {
        var world = h.getLevel(); var at = h.absolutePos(ANCHOR); var player = actor(world, at); var core = build(h, 3, at, player); core.receive(789);
        pedestal(world, core.pedestalPositions().getFirst()).setHeld(new ItemStack(Items.COAL)); core.start(player); tick(core, 1);
        h.assertTrue(RitualMigration.packingPlan(player, core).getBoolean("Risk"), "active fuel batch requires original destructive-work confirmation");
        var token = RitualMigration.pack(player, core, s -> {}); var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        try { RitualMigration.expand(player, at, record, RitualMigration.expansionPlan(world, at, record), List.of(), phase -> { if (phase.equals("target_written")) throw new IllegalStateException("injected flame rollback"); }); h.fail("expected injected failure"); }
        catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "injected flame rollback", "injected after target write"); }
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.SEALED, "failed expansion leaves retryable voucher");
        RitualMigration.use(player, at, token); var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 20);
        h.assertValueEqual(restored.getStored(), 789L, "retry restores cache exactly once"); h.succeed();
    }
    private static int items(ServerLevel world, BlockPos at, Item item) { return world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(4), e -> e.getItem().is(item)).stream().mapToInt(e -> e.getItem().getCount()).sum(); }
    private KagutsuchiModelGameTests() {}
}
