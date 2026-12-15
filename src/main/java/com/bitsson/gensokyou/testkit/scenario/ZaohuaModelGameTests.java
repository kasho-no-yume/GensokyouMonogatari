package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.entity.ZaohuaFlightItem;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.ZaohuaCraftingService;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.*;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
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

/** The original creation business, not a replacement simulated recipe service. */
@GameTestHolder("gensokyou_zaohua")
@PrefixGameTestTemplate(false)
public final class ZaohuaModelGameTests {
    private static final String TEMPLATE = "gensokyou_zaohua:test/model_ritual";
    private static final int FLAGS = 2 | 16 | 32;

    @GameTestGenerator public static Collection<TestFunction> tiers() {
        List<TestFunction> tests = new ArrayList<>();
        for (int tier = 0; tier <= 5; tier++) {
            int t = tier;
            String name = "gensokyou_zaohua:zaohua_t" + tier;
            tests.add(new TestFunction("modelRitual", name + "_business", TEMPLATE, 400, 0, true, h -> business(h, t)));
            tests.add(new TestFunction("modelRitual", name + "_capacity_crafting", TEMPLATE, 400, 0, true, h -> capacityCrafting(h, t)));
            tests.add(new TestFunction("modelRitual", name + "_migration", TEMPLATE, 400, 0, true, h -> migration(h, t)));
            tests.add(new TestFunction("modelRitual", name + "_flight_migration", TEMPLATE, 400, 0, true, h -> flightMigration(h, t)));
            tests.add(new TestFunction("modelRitual", name + "_abort", TEMPLATE, 400, 0, true, h -> abort(h, t)));
            if (tier >= 4) tests.add(new TestFunction("modelRitual", name + "_ground_clearance", TEMPLATE, 400, 0, true, h -> groundClearance(h, t)));
        }
        tests.add(new TestFunction("modelRitual", "gensokyou_zaohua:zaohua_recipes_creative", TEMPLATE, 400, 0, true, ZaohuaModelGameTests::recipes));
        tests.add(new TestFunction("modelRitual", "gensokyou_zaohua:zaohua_insufficient_capacity", TEMPLATE, 400, 0, true, ZaohuaModelGameTests::insufficientCapacity));
        tests.add(new TestFunction("modelRitual", "gensokyou_zaohua:zaohua_vanilla_crafting", TEMPLATE, 400, 0, true, ZaohuaModelGameTests::vanillaCrafting));
        return tests;
    }

    public static ModelRitualLayout layout(int tier) { return ModelRitualLayout.byId("gensokyou:zaohua_orrery" + (tier == 0 ? "" : "_t" + tier)); }
    private static CraftSession session(RitualCoreBlockEntity core) { return (CraftSession) core.behaviorState(); }
    private static void tick(RitualCoreBlockEntity core, int count) {
        for (int i = 0; i < count; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }
    private static FakePlayer actor(ServerLevel world, BlockPos at) {
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "zaohua-model"));
        player.getAbilities().mayBuild = true;
        player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        return player;
    }
    private static PackedRitualBlockEntity fresh(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        var world = h.getLevel();
        var layout = layout(tier);
        ModelRitualFrameworkGameTests.loadNeighborFixtures(world, at);
        for (var pos : layout.targets(at).keySet()) world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        world.setBlock(at.below(), Blocks.STONE.defaultBlockState(), FLAGS);
        player.setItemInHand(InteractionHand.MAIN_HAND, layout.coreStack());
        player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity, "fresh shared core enters preview");
        var packed = (PackedRitualBlockEntity) world.getBlockEntity(at);
        h.assertTrue(player.getMainHandItem().isEmpty() && packed.token() == null, "one fresh core consumed, no migration voucher");
        h.assertValueEqual(ModelRitualCoreItem.layout(packed.packageStack()), layout, "preview retains exact layout identity");
        return packed;
    }
    private static RitualCoreBlockEntity build(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        RitualMigration.useFresh(player, at, fresh(h, tier, at, player));
        h.assertTrue(h.getLevel().getBlockEntity(at) instanceof RitualCoreBlockEntity, "original transaction expands model");
        var core = (RitualCoreBlockEntity) h.getLevel().getBlockEntity(at);
        tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "original core forms independent model match");
        h.assertValueEqual(ModelRitualLayout.forMatch(core.activeMatch()), layout(tier), "exact tier and business");
        h.assertValueEqual(core.pedestalPositions(), layout(tier).pedestalPositions(at), "all 8–48 offerings retain authored order");
        h.assertValueEqual(core.getCapacity(), 0L, "idle creation does not cache spirit");
        return core;
    }
    private static RitualPedestalBlockEntity pedestal(ServerLevel world, BlockPos pos) { return (RitualPedestalBlockEntity) world.getBlockEntity(pos); }
    private static void groundClearance(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var packed = fresh(h, tier, at, player);
        for (int x = 4; x <= 8; x++) for (int z = 3; z <= 7; z++)
            world.setBlock(at.offset(x, -1, z), Blocks.STONE.defaultBlockState(), FLAGS);
        RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) instanceof RitualCoreBlockEntity,
                "flat foundation permits first-confirmation expansion without an underground obstacle prompt");
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "model still forms above the foundation");
        for (int x = 4; x <= 8; x++) for (int z = 3; z <= 7; z++)
            h.assertTrue(world.getBlockState(at.offset(x, -1, z)).is(Blocks.STONE), "expansion never clears the foundation");
        h.succeed();
    }
    private static List<ItemEntity> drops(ServerLevel world, BlockPos at) { return world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(16), e -> !(e instanceof ZaohuaFlightItem)); }
    private static List<ZaohuaFlightItem> flights(ServerLevel world, BlockPos at) { return world.getEntitiesOfClass(ZaohuaFlightItem.class, new AABB(at).inflate(16)); }
    public static RitualRecipe recipe(int tier) {
        String name = tier == 0 ? "zaohua_stone_t1" : "zaohua_spirit_core_" + tier;
        return RitualRecipeLoader.forPattern(RitualBehaviors.ZAOHUA).stream().filter(r -> r.id().getPath().endsWith(name)).findFirst().orElseThrow();
    }
    public static void ingredients(ServerLevel world, RitualCoreBlockEntity core, RitualRecipe recipe) {
        int index = core.pedestalPositions().size() - 1;
        for (var ingredient : recipe.ingredients()) {
            for (int count = 0; count < ingredient.count(); count++)
                pedestal(world, core.pedestalPositions().get(index--)).setHeld(new ItemStack(Objects.requireNonNull(ingredient.item())));
        }
    }
    private static ItemStack battery(long amount) {
        var stack = new ItemStack(ModItems.SPIRIT_CORES.getLast().get());
        SpiritCoreItem.receive(stack, amount);
        return stack;
    }

    private static void capacityCrafting(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player);
        craftAndCheck(h, core, player, recipe(Math.min(5, tier + 2)), tier % 2 == 0);
        h.succeed();
    }

    private static void vanillaCrafting(GameTestHelper h) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, 2, at, player);
        var recipes = RitualRecipeLoader.forPattern(RitualBehaviors.ZAOHUA).stream()
                .filter(r -> r.result() != null && BuiltInRegistries.ITEM.getKey(r.result().item()).getNamespace().equals("minecraft"))
                .toList();
        h.assertValueEqual(recipes.size(), 21, "all vanilla recipes survived registry and ambiguity checks");
        for (var recipe : recipes) {
            // All three diamond batches share a subset of offerings, so check the actual selected recipe.
            craftAndCheck(h, core, player, recipe, true);
            h.assertTrue(core.pedestalPositions().stream().allMatch(p -> pedestal(world, p).getHeld().isEmpty()),
                    "all offerings consumed for " + recipe.id());
            drops(world, at).forEach(ItemEntity::discard);
        }
        h.succeed();
    }

    private static void craftAndCheck(GameTestHelper h, RitualCoreBlockEntity core, FakePlayer player,
                                      RitualRecipe recipe, boolean useMenu) {
        var world = h.getLevel(); var at = core.getBlockPos();
        h.assertValueEqual(recipe.minTier(), 0, "loaded creation recipes have no tier gate");
        h.assertTrue(recipe.totalCount() <= core.pedestalPositions().size(), "enough offering slots for " + recipe.id());
        ingredients(world, core, recipe);
        core.setBatteryStack(battery(recipe.spCost() + 77));
        if (useMenu) {
            var menu = new RitualCoreMenu(1, player.getInventory(), at); player.containerMenu = menu;
            h.assertTrue(menu.clickMenuButton(player, RitualCoreMenu.BUTTON_ACTION_BASE + ZaohuaCraftingService.ACTION_CRAFT), "GUI starts " + recipe.id());
        } else {
            world.setBlockAndUpdate(at.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        }
        h.assertValueEqual(session(core).phase(), CraftPhase.FLIGHT, "capacity alone permits paid recipe through both trigger paths");
        h.assertValueEqual(session(core).recipeId(), recipe.id(), "largest matching recipe is selected");
        h.assertValueEqual(SpiritCoreItem.getStored(core.batteryStack()), 77L, "full spirit cost paid for " + recipe.id());
        h.assertValueEqual(flights(world, at).stream().mapToInt(f -> f.getItem().getCount()).sum(), recipe.totalCount(), "one flight item per consumed offering");
        tick(core, com.bitsson.gensokyou.config.GensokyouServerConfig.ZAOHUA_CRAFT_DURATION_TICKS.get());
        h.assertValueEqual(session(core).phase(), CraftPhase.IDLE, "crafting session completes");
        h.assertValueEqual(drops(world, at).stream().filter(e -> e.getItem().is(recipe.result().item())).mapToInt(e -> e.getItem().getCount()).sum(), recipe.result().count(), "output produced exactly once for " + recipe.id());
    }

    private static void insufficientCapacity(GameTestHelper h) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, 0, at, player); var recipe = recipe(5);
        int index = 0;
        for (var ingredient : recipe.ingredients()) {
            for (int count = 0; count < ingredient.count() && index < core.pedestalPositions().size(); count++) {
                pedestal(world, core.pedestalPositions().get(index++)).setHeld(new ItemStack(Objects.requireNonNull(ingredient.item())));
            }
        }
        var before = core.pedestalPositions().stream().map(p -> pedestal(world, p).getHeld().copy()).toList();
        core.setBatteryStack(battery(recipe.spCost() + 77));
        h.assertFalse(ZaohuaCraftingService.trigger(world, at, ZaohuaCraftingService.TriggerSource.UI_BUTTON, player), "partial recipe cannot bypass physical offering capacity");
        h.assertValueEqual(session(core).phase(), CraftPhase.IDLE, "incomplete recipe stays idle");
        h.assertValueEqual(SpiritCoreItem.getStored(core.batteryStack()), (long) recipe.spCost() + 77, "failed match consumes no spirit");
        for (int i = 0; i < before.size(); i++) {
            h.assertTrue(ItemStack.matches(before.get(i), pedestal(world, core.pedestalPositions().get(i)).getHeld()), "failed match preserves each offering");
        }
        h.assertTrue(flights(world, at).isEmpty() && drops(world, at).isEmpty(), "failed match creates neither flights nor output");
        h.succeed();
    }

    public static void business(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = layout(tier);
        var handler = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP));
        h.assertValueEqual(handler.getSlots(), 8 * (tier + 1), "all logical inventories exposed without copies");
        for (int i = 0; i < handler.getSlots(); i++) {
            var stack = new ItemStack(Items.PAPER); stack.set(DataComponents.CUSTOM_NAME, Component.literal("zaohua-" + i));
            h.assertTrue(handler.insertItem(i, stack, false).isEmpty(), "insert distinct real offering");
            var pos = at.offset(layout.logicalSlotAt(i).cell());
            var one = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.DOWN));
            h.assertValueEqual(one.getSlots(), 1, "pedestal exposes only its inventory");
            h.assertTrue(ItemStack.isSameItemSameComponents(one.extractItem(0, 1, false), stack) && handler.getStackInSlot(i).isEmpty(), "distinct offering returned exactly once");
        }
        var recipe = recipe(tier); ingredients(world, core, recipe);
        if (recipe.totalCount() < layout.slots().size()) pedestal(world, core.pedestalPositions().getFirst()).setHeld(new ItemStack(Items.DIRT));
        var menu = new RitualCoreMenu(1, player.getInventory(), at); player.containerMenu = menu;
        h.assertTrue(menu.coreSocketShown() && menu.clickMenuButton(player, RitualCoreMenu.BUTTON_ACTION_BASE + ZaohuaCraftingService.ACTION_CRAFT), "original GUI custom action starts creation");
        h.assertValueEqual(session(core).phase(), CraftPhase.PAYING, "without power wait before consuming ingredients");
        h.assertValueEqual(session(core).cost(), (long) recipe.spCost(), "original recipe cost");
        h.assertValueEqual(core.getCapacity(), (long) recipe.spCost(), "session capacity supports routed spirit");
        h.assertValueEqual(core.receive(13), 13L, "live session accepts incoming spirit"); tick(core, 1);
        h.assertValueEqual(session(core).collected(), 13L, "original core buffer enters payment exactly once");
        core.setBatteryStack(battery(recipe.spCost() - 13 + 77)); tick(core, 1);
        h.assertValueEqual(session(core).phase(), CraftPhase.FLIGHT, "paid session consumes ingredients then starts real flights");
        h.assertValueEqual(SpiritCoreItem.getStored(core.batteryStack()), 77L, "exact battery debit");
        h.assertValueEqual(flights(world, at).stream().mapToInt(f -> f.getItem().getCount()).sum(), recipe.totalCount(), "every consumed item is represented in flight");
        var animation = ModelRitualAnimation.sample(layout, "idle", world.getGameTime());
        for (var fly : flights(world, at)) {
            var tag = fly.saveWithoutId(new CompoundTag()); var origin = BlockPos.of(tag.getLong("Origin"));
            var slot = layout.slots().stream().filter(s -> at.offset(s.cell()).equals(origin)).findFirst().orElseThrow();
            var delta = animation.position(animation.locator(slot.id()));
            var expected = new Vec3(at.getX() + .5 + (slot.x() + delta[0]) / 16, at.getY() + (slot.y() + delta[1]) / 16, at.getZ() + .5 + (slot.z() + delta[2]) / 16);
            h.assertTrue(expected.distanceTo(fly.pathPosition(0)) < 1e-6, "flight starts at the real animated model locator");
            var replica = new ZaohuaFlightItem(ModEntityTypes.ZAOHUA_FLIGHT_ITEM.get(), world); replica.load(tag);
            h.assertTrue(replica.pathPosition(.37).distanceTo(fly.pathPosition(.37)) < 1e-6, "frozen origin survives entity NBT reload");
            var legacy = tag.copy();
            legacy.remove("OriginOffsetX"); legacy.remove("OriginOffsetY"); legacy.remove("OriginOffsetZ");
            replica.load(legacy);
            h.assertTrue(replica.pathPosition(.37).distanceTo(ZaohuaFlightItem.pathPos(at.asLong(), origin.asLong(), .37)) < 1e-6,
                    "old saved flights default to the original curve, never borrow the current model origin");
        }
        h.assertFalse(ZaohuaCraftingService.trigger(world, at, ZaohuaCraftingService.TriggerSource.REDSTONE_PULSE, null), "flight ignores retrigger");
        tick(core, com.bitsson.gensokyou.config.GensokyouServerConfig.ZAOHUA_CRAFT_DURATION_TICKS.get());
        h.assertValueEqual(session(core).phase(), CraftPhase.IDLE, "session settles once");
        h.assertTrue(flights(world, at).isEmpty(), "flight entities removed at settlement");
        h.assertValueEqual(drops(world, at).stream().filter(e -> e.getItem().is(recipe.result().item())).mapToInt(e -> e.getItem().getCount()).sum(), recipe.result().count(), "original output count");
        if (recipe.totalCount() < layout.slots().size()) h.assertTrue(pedestal(world, core.pedestalPositions().getFirst()).getHeld().is(Items.DIRT), "max-match surplus retained");
        Gensokyou.LOGGER.info("[ZAOHUA-MODEL] T{} business/origins/debit PASS", tier); h.succeed();
    }

    public static void abort(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var recipe = recipe(tier); ingredients(world, core, recipe);
        // Actual neighbor updates exercise inherited rising-edge logic on the model anchor.
        var signal = at.below(); var prior = world.getBlockState(signal);
        world.setBlockAndUpdate(signal, Blocks.REDSTONE_BLOCK.defaultBlockState());
        h.assertValueEqual(session(core).phase(), CraftPhase.PAYING, "redstone rising edge starts model business");
        world.neighborChanged(at, Blocks.REDSTONE_BLOCK, signal);
        h.assertValueEqual(session(core).phase(), CraftPhase.PAYING, "steady high does not cancel");
        world.setBlockAndUpdate(signal, prior);
        h.assertValueEqual(session(core).phase(), CraftPhase.PAYING, "falling edge does not cancel");
        var last = core.pedestalPositions().getLast(); var held = pedestal(world, last).getHeld().copy(); pedestal(world, last).setHeld(ItemStack.EMPTY); tick(core, 1);
        h.assertValueEqual(session(core).phase(), CraftPhase.IDLE, "lost recipe aborts payment without consuming other items");
        pedestal(world, last).setHeld(held); core.setBatteryStack(battery(recipe.spCost() + 77));
        ZaohuaCraftingService.trigger(world, at, ZaohuaCraftingService.TriggerSource.UI_BUTTON, player);
        var flying = flights(world, at); h.assertTrue(!flying.isEmpty(), "real flight created before fault");
        var state = session(core);
        var body = layout(tier).cells().values().stream().filter(c -> c.slot() < 0 && !c.offset().equals(BlockPos.ZERO)).findFirst().orElseThrow();
        world.setBlock(at.offset(body.offset()), Blocks.AIR.defaultBlockState(), FLAGS); tick(core, 20);
        h.assertTrue(core.activeMatch() == null && state.phase() == CraftPhase.IDLE, "structure loss clears retained creation state without requiring an active match");
        flying.forEach(ZaohuaFlightItem::tick);
        h.assertTrue(flights(world, at).isEmpty(), "orphan flights terminate");
        int restored = drops(world, at).stream().filter(e -> recipe.ingredients().stream().anyMatch(i -> i.matches(e.getItem()))).mapToInt(e -> e.getItem().getCount()).sum();
        h.assertValueEqual(restored, recipe.totalCount(), "all in-flight ingredients drop once on lost core"); h.succeed();
    }

    public static void migration(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at); var layout = layout(tier);
        var packed = fresh(h, tier, at, player);
        var obstacle = layout.targets(at).entrySet().stream().filter(e -> e.getValue().isAir()).findFirst().orElseThrow().getKey();
        world.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed && world.getBlockState(obstacle).is(Blocks.CHEST), "protected container never overwritten");
        world.setBlock(obstacle, Blocks.STONE.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed, "ordinary obstruction requires second confirmation"); RitualMigration.useFresh(player, at, packed);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        var battery = battery(4321); core.setBatteryStack(battery);
        for (int i = 0; i < layout.slots().size(); i++) {
            var stack = new ItemStack(Items.PAPER); stack.set(DataComponents.CUSTOM_NAME, Component.literal("migration-" + i));
            pedestal(world, core.pedestalPositions().get(i)).setHeld(stack);
        }
        var positions = layout.cells().keySet().stream().map(at::offset).toList();
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, positions)); ModelRitualGameTests.reloadBEs(world, positions);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        var stale = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP));
        for (int i = 0; i < layout.slots().size(); i++) h.assertValueEqual(stale.getStackInSlot(i).getHoverName().getString(), "migration-" + i, "all distinct tier slots persist");
        var menu = new RitualCoreMenu(1, player.getInventory(), at); player.containerMenu = menu;
        h.assertTrue(menu.clickMenuButton(player, RitualMigration.BUTTON_MIGRATE), "original GUI migration");
        h.assertTrue(world.getBlockState(at).isAir() && stale.getSlots() == 0, "old handler invalidated");
        int count = layout.slots().size();
        h.assertValueEqual(drops(world, at).stream().filter(e -> e.getItem().is(Items.PAPER)).mapToInt(e -> e.getItem().getCount()).sum(), count, "offerings returned exactly once");
        h.assertValueEqual(drops(world, at).stream().filter(e -> ItemStack.isSameItemSameComponents(e.getItem(), battery)).mapToInt(e -> e.getItem().getCount()).sum(), 1, "charged battery returned once");
        var token = drops(world, at).stream().map(ItemEntity::getItem).filter(s -> s.has(ModDataComponents.RITUAL_MIGRATION.get())).map(s -> s.get(ModDataComponents.RITUAL_MIGRATION.get())).findFirst().orElseThrow();
        var record = MigrationLedger.get(world).record(token.id());
        h.assertValueEqual(record.data().getCompound("Structure"), layout.structure(), "layout fingerprint retained");
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        try {
            RitualMigration.expand(player, at, record, RitualMigration.expansionPlan(world, at, record), List.of(), s -> { if (s.equals("target_written")) throw new IllegalStateException("zaohua rollback"); });
            h.fail("injected rollback did not throw");
        } catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "zaohua rollback", "injected stage"); }
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity && record.stage() == MigrationLedger.Stage.SEALED, "failed expansion rolls back");
        RitualMigration.use(player, at, token);
        var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 20);
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "retry commits once");
        h.assertTrue(session(restored).phase() == CraftPhase.IDLE && restored.batteryStack().isEmpty() && restored.pedestalPositions().stream().allMatch(p -> pedestal(world, p).getHeld().isEmpty()), "fresh idle session, no duplicated physical returns");
        RitualMigration.use(player, at, token); h.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "spent voucher inert"); h.succeed();
    }

    public static void flightMigration(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, tier, at, player); var layout = layout(tier); var recipe = recipe(tier);
        ingredients(world, core, recipe);
        core.setBatteryStack(battery(recipe.spCost() + 77));
        h.assertTrue(ZaohuaCraftingService.trigger(world, at, ZaohuaCraftingService.TriggerSource.UI_BUTTON, player), "real paid model session starts");
        h.assertValueEqual(session(core).phase(), CraftPhase.FLIGHT, "migration fixture has invested real ingredients");
        var flying = flights(world, at);
        var savedFlights = flying.stream().map(f -> f.saveWithoutId(new CompoundTag())).toList();
        long generation = session(core).sessionId();
        h.assertValueEqual(flying.stream().mapToInt(f -> f.getItem().getCount()).sum(), recipe.totalCount(), "all spent inputs are in real flight entities");
        var stale = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP));
        var plan = RitualMigration.packingPlan(player, core);
        h.assertTrue(plan.getBoolean("Risk"), "active flight requires loss confirmation");
        h.assertValueEqual(plan.getList("SourceFlights", net.minecraft.nbt.Tag.TAG_COMPOUND).size(), flying.size(), "migration evidence includes every real model flight");
        try {
            RitualMigration.pack(player, core, stage -> { if (stage.equals("source_removed")) throw new IllegalStateException("zaohua flight rollback"); });
            h.fail("injected source rollback did not throw");
        } catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "zaohua flight rollback", "injected source stage"); }
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        h.assertValueEqual(stale.getSlots(), 0, "rollback never reactivates a handler bound to the replaced core");
        h.assertTrue(session(core).phase() == CraftPhase.FLIGHT && session(core).sessionId() == generation, "source rollback restores the same invested session");
        h.assertValueEqual(SpiritCoreItem.getStored(core.batteryStack()), 77L, "rollback does not charge the battery again");
        for (int i = 0; i < flying.size(); i++) {
            var flight = flying.get(i); var saved = savedFlights.get(i);
            h.assertValueEqual(MigrationLedger.get(world).flightDisposition(flight.getUUID()), 0, "cancelled migration releases its flight reservation");
            flight.tick();
            h.assertFalse(flight.isRemoved(), "original flight stays protected after rollback");
            var replica = new ZaohuaFlightItem(ModEntityTypes.ZAOHUA_FLIGHT_ITEM.get(), world); replica.load(saved);
            h.assertTrue(replica.pathPosition(.37).distanceTo(flight.pathPosition(.37)) < 1e-6, "rollback retains the frozen animated origin");
        }
        h.assertTrue(drops(world, at).isEmpty(), "failed packing publishes neither voucher, battery nor ingredient refunds");

        var token = RitualMigration.pack(player, core, stage -> {});
        var record = MigrationLedger.get(world).record(token.id());
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.SEALED, "retry seals the actual model transaction");
        h.assertTrue(flying.stream().allMatch(ZaohuaFlightItem::isRemoved), "committed packing consumes all invested flights");
        h.assertTrue(flights(world, at).isEmpty(), "no committed flight remains in the source world");
        h.assertValueEqual(drops(world, at).stream().filter(e -> e.getItem().is(ModItems.SPIRIT_CORES.getLast().get())).mapToInt(e -> e.getItem().getCount()).sum(), 1, "unspent battery returned once");
        h.assertValueEqual(drops(world, at).size(), 2, "only battery and voucher are published; no invested ingredients or output");
        var loaded = MigrationLedger.load(MigrationLedger.get(world).save(new CompoundTag(), world.registryAccess()), world.registryAccess());
        for (var saved : savedFlights) {
            var late = new ZaohuaFlightItem(ModEntityTypes.ZAOHUA_FLIGHT_ITEM.get(), world); late.load(saved);
            h.assertValueEqual(loaded.flightDisposition(late.getUUID()), 2, "committed flight tombstone survives ledger reload");
            late.tick();
            h.assertTrue(late.isRemoved(), "late-loaded committed flight cannot emergency-refund an invested item");
        }
        h.assertValueEqual(drops(world, at).size(), 2, "late flight reload cannot add refunds");
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS);
        ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        RitualMigration.use(player, at, token);
        var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 20);
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "active-session package expands once");
        h.assertValueEqual(ModelRitualLayout.forMatch(restored.activeMatch()), layout, "flight cancellation preserves the exact model tier");
        h.assertTrue(session(restored).phase() == CraftPhase.IDLE && !restored.isEnabled(), "migration never resumes invested work");
        h.assertTrue(restored.batteryStack().isEmpty() && restored.pedestalPositions().stream().allMatch(p -> pedestal(world, p).getHeld().isEmpty()), "restored model cannot duplicate battery or consumed offerings");
        tick(restored, com.bitsson.gensokyou.config.GensokyouServerConfig.ZAOHUA_CRAFT_DURATION_TICKS.get());
        h.assertTrue(flights(world, at).isEmpty() && drops(world, at).size() == 2, "cancelled recipe never completes after expansion");
        Gensokyou.LOGGER.info("[ZAOHUA-MODEL] T{} active-flight migration/rollback/no-refund PASS", tier); h.succeed();
    }

    private static void recipes(GameTestHelper h) {
        var world = h.getLevel(); var tab = ModCreativeTabs.RITUAL_CORES_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(), true, world.registryAccess()));
        var display = new ArrayList<>(tab.getDisplayItems()); int previous = -1;
        for (int tier = 0; tier <= 5; tier++) {
            var layout = layout(tier);
            int index = java.util.stream.IntStream.range(0, display.size()).filter(i -> ModelRitualCoreItem.layout(display.get(i)) == layout).findFirst().orElseThrow();
            h.assertTrue(previous < 0 || index == previous + 1, "all six creative cores grouped by ascending tier"); previous = index;
            var recipe = RitualWorkbenchRecipeTestSupport.recipe(h, world, layout);
            var input = RitualWorkbenchRecipeTestSupport.filled(recipe);
            input.getStackInSlot(recipe.cells().getFirst().slot()).set(DataComponents.CUSTOM_NAME, Component.literal("do not inherit"));
            h.assertTrue(recipe.matches(input, world), "ordered workbench recipe matches");
            var result = recipe.assemble(input, world.registryAccess());
            h.assertTrue(result.is(ModItems.MODEL_RITUAL_CORE.get()) && ModelRitualCoreItem.layout(result) == layout && !result.has(DataComponents.CUSTOM_NAME) && !result.has(ModDataComponents.RITUAL_MIGRATION.get()), "new empty core with exact component");
            if (tier > 0) {
                int prior = RitualWorkbenchRecipeTestSupport.coreSlot(input);
                h.assertTrue(prior >= 0, "higher-tier recipe contains the preceding core");
                for (var wrong : List.of(layout.coreStack(), ModelRitualLayout.chinkon(tier).coreStack(), new ItemStack(ModItems.MODEL_RITUAL_CORE.get()), RitualMigration.voucher(new MigrationToken(UUID.randomUUID(), layout.pattern(), tier - 1)))) {
                    input.setStackInSlot(prior, wrong); h.assertFalse(recipe.matches(input, world), "wrong family/tier/bare item/voucher rejected");
                }
                input.setStackInSlot(prior, layout(tier - 1).coreStack()); h.assertTrue(recipe.matches(input, world), "exact previous identity accepted");
            }
        }
        h.succeed();
    }
    private ZaohuaModelGameTests() {}
}
