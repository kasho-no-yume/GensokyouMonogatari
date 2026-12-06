package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.block.entity.RitualCraftingWorkbenchBlockEntity;
import com.bitsson.gensokyou.block.RitualCraftingWorkbenchBlock;
import com.bitsson.gensokyou.menu.RitualCraftingWorkbenchMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.crafting.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.ritual.migration.MigrationToken;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;

import java.util.*;
import java.util.function.Consumer;

@GameTestHolder("gensokyou_workbench")
@PrefixGameTestTemplate(false)
public final class RitualWorkbenchGameTests {
    private record Fixture(FakePlayer player, BlockPos pos, RitualCraftingWorkbenchBlockEntity bench, RitualCraftingWorkbenchMenu menu) {}
    @GameTestGenerator public static Collection<TestFunction> tests() {
        return List.of(test("persistent_container", RitualWorkbenchGameTests::persistence),
                test("safe_break_drops", RitualWorkbenchGameTests::drops),
                test("ordinary_slot_and_quick_move", RitualWorkbenchGameTests::slots),
                test("all_production_recipes", RitualWorkbenchGameTests::recipes),
                test("strict_empty_core_and_container_inputs", RitualWorkbenchGameTests::strictInputs),
                test("partial_and_tag_fill", RitualWorkbenchGameTests::partial),
                test("fill_conflict_overflow", RitualWorkbenchGameTests::overflow),
                test("server_fill_conflict_drops", RitualWorkbenchGameTests::serverFill),
                test("failed_fill_is_atomic", RitualWorkbenchGameTests::insufficient),
                test("selection_and_stale_requests", RitualWorkbenchGameTests::stale),
                test("craft_validation_and_repeat", RitualWorkbenchGameTests::craft),
                test("invalid_recipe_contract", RitualWorkbenchGameTests::invalidRecipe),
                test("model_all_facings_and_proxy_menus", RitualWorkbenchGameTests::modelFacings),
                test("model_obstructed_placement_is_atomic", RitualWorkbenchGameTests::modelObstruction),
                test("model_survival_proxy_teardown", h -> modelTeardown(h, false)),
                test("model_creative_proxy_teardown", h -> modelTeardown(h, true)));
    }
    private static TestFunction test(String name, Consumer<GameTestHelper> body) {
        return new TestFunction("ritualWorkbench", "gensokyou_workbench:" + name,
                "gensokyou_workbench:test/model_ritual", 200, 0, true, body);
    }
    private static Fixture fixture(GameTestHelper h) {
        var level = h.getLevel(); var pos = h.absolutePos(new BlockPos(4, 3, 4));
        level.setBlock(pos, ModBlocks.RITUAL_CRAFTING_WORKBENCH.get().defaultBlockState(), 3);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "workbench-test"));
        player.setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + 2);
        player.getAbilities().instabuild = true; player.getAbilities().mayBuild = true;
        var bench = (RitualCraftingWorkbenchBlockEntity) level.getBlockEntity(pos);
        var menu = new RitualCraftingWorkbenchMenu(1, player.getInventory(), pos);
        player.containerMenu = menu;
        return new Fixture(player, pos, bench, menu);
    }
    private static void persistence(GameTestHelper h) {
        var f = fixture(h); var inv = f.bench.inventory();
        inv.setStackInSlot(0, new ItemStack(Items.DIAMOND, 13));
        inv.setStackInSlot(80, new ItemStack(Items.OAK_LOG, 64));
        inv.setStackInSlot(81, ModelRitualLayout.chinkon(1).coreStack());
        f.menu.removed(f.player);
        var reopened = new RitualCraftingWorkbenchMenu(2, f.player.getInventory(), f.pos);
        h.assertTrue(reopened.inventory() == inv && inv.getStackInSlot(81).getCount() == 1, "closing/reopening keeps the BE inventory and result");
        var chunkTag = ChunkSerializer.write(h.getLevel(), h.getLevel().getChunkAt(f.pos));
        var entities = chunkTag.getList("block_entities", 10);
        net.minecraft.nbt.CompoundTag saved = null;
        for (int n = 0; n < entities.size(); n++) {
            var tag = entities.getCompound(n);
            if (tag.getInt("x") == f.pos.getX() && tag.getInt("y") == f.pos.getY() && tag.getInt("z") == f.pos.getZ()) saved = tag;
        }
        h.assertTrue(saved != null, "chunk save contains the workbench");
        var loaded = (RitualCraftingWorkbenchBlockEntity) BlockEntity.loadStatic(f.pos, f.bench.getBlockState(), saved, h.getLevel().registryAccess());
        for (int n = 0; n < 82; n++) h.assertTrue(ItemStack.matches(inv.getStackInSlot(n), loaded.inventory().getStackInSlot(n)), "serialized chunk restores exact slot " + n);
        h.succeed();
    }
    private static void drops(GameTestHelper h) {
        var f = fixture(h); int count = 0;
        for (int n = 0; n < 81; n++) { int size = n % 4 + 1; f.bench.inventory().setStackInSlot(n, new ItemStack(Items.DIAMOND, size)); count += size; }
        f.bench.inventory().setStackInSlot(81, ModelRitualLayout.chinkon(1).coreStack());
        h.getLevel().destroyBlock(f.pos, false);
        var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(f.pos).inflate(3));
        h.assertValueEqual(drops.stream().filter(e -> e.getItem().is(Items.DIAMOND)).mapToInt(e -> e.getItem().getCount()).sum(), count, "every stored input drops once");
        h.assertValueEqual(drops.stream().filter(e -> e.getItem().is(ModItems.MODEL_RITUAL_CORE.get())).count(), 1L, "persistent result drops once");
        f.bench.dropContents();
        h.assertValueEqual(h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(f.pos).inflate(3)).size(), drops.size(), "second removal does not duplicate");
        h.assertFalse(f.menu.stillValid(f.player), "removed block invalidates old menu"); h.succeed();
    }
    private static void slots(GameTestHelper h) {
        var f = fixture(h); var inv = f.bench.inventory();
        f.player.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 8));
        f.menu.clicked(82, 0, ClickType.PICKUP, f.player); f.menu.clicked(80, 0, ClickType.PICKUP, f.player);
        h.assertValueEqual(inv.getStackInSlot(80).getCount(), 8, "normal container clicks reach cell 80");
        h.assertFalse(f.menu.quickMoveStack(f.player, 80).isEmpty(), "shift-click returns input to backpack");
        h.assertTrue(inv.getStackInSlot(80).isEmpty(), "input was moved once");
        h.assertValueEqual(f.player.getInventory().countItem(Items.DIAMOND), 8, "quick-move preserves input count");
        inv.setStackInSlot(81, ModelRitualLayout.chinkon(1).coreStack());
        h.assertFalse(f.menu.slots.get(81).mayPlace(new ItemStack(Items.DIAMOND)), "output rejects ordinary insertion");
        h.assertFalse(f.menu.quickMoveStack(f.player, 81).isEmpty(), "shift-click extracts output");
        h.assertTrue(inv.getStackInSlot(81).isEmpty(), "result extracted once"); h.succeed();
    }
    private static void recipes(GameTestHelper h) {
        var f = fixture(h); var all = f.menu.recipes();
        h.assertValueEqual(all.size(), 68, "all 68 current production recipes load and have unique identities");
        for (var holder : all) {
            var recipe = holder.value(); var inv = f.bench.inventory();
            h.assertFalse(recipe.isIncomplete(), "usable ingredients: " + holder.id());
            for (int n = 0; n < 82; n++) inv.setStackInSlot(n, ItemStack.EMPTY);
            h.assertTrue(f.menu.act(f.player, holder.id(), RitualCraftingWorkbenchMenu.SELECT), "select actual server recipe");
            for (var cell : recipe.cells()) inv.setStackInSlot(cell.slot(), recipe.ingredient(cell).getItems()[0].copyWithCount(cell.count()));
            for (var cell : recipe.cells()) {
                var displayed = recipe.displayStacks(cell);
                h.assertValueEqual(displayed.size(), recipe.ingredient(cell).getItems().length, "JEI/book expose every alternative");
                for (var stack : displayed) {
                    h.assertTrue(recipe.ingredient(cell).test(stack), "displayed components match server ingredient");
                    h.assertValueEqual(stack.getCount(), cell.count(), "JEI/book count equals server cell count");
                }
            }
            h.assertTrue(f.menu.act(f.player, holder.id(), RitualCraftingWorkbenchMenu.CRAFT), "server crafts " + holder.id());
            h.assertTrue(ItemStack.matches(inv.getStackInSlot(81), recipe.output()), "exact fresh layout output");
            h.assertTrue(f.menu.inputs().stream().allMatch(ItemStack::isEmpty), "consumes exactly this recipe");
        }
        h.succeed();
    }
    private static void strictInputs(GameTestHelper h) {
        var f = fixture(h);
        var holder = f.menu.recipes().stream().filter(r -> r.id().getPath().equals("kagutsuchi_hearth_t1")).findFirst().orElseThrow();
        var recipe = holder.value(); var inv = f.bench.inventory();
        h.assertTrue(f.menu.act(f.player, holder.id(), RitualCraftingWorkbenchMenu.SELECT), "select upgrade recipe");
        for (var cell : recipe.cells()) inv.setStackInSlot(cell.slot(), recipe.ingredient(cell).getItems()[0].copyWithCount(cell.count()));
        var core = recipe.materials().getFirst();
        for (ItemStack fresh : core.getItems()) {
            inv.setStackInSlot(40, fresh.copy());
            h.assertTrue(recipe.matches(inv, h.getLevel()), "shared and legacy empty cores match");
            List<Consumer<ItemStack>> mutations = List.of(
                    stack -> stack.set(DataComponents.CUSTOM_NAME, Component.literal("preserve this name")),
                    stack -> stack.set(DataComponents.CUSTOM_DATA, CustomData.of(new CompoundTag())),
                    stack -> stack.set(DataComponents.BLOCK_ENTITY_DATA, CustomData.of(new CompoundTag())),
                    stack -> stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND)))),
                    stack -> stack.set(ModDataComponents.RITUAL_MIGRATION.get(), new MigrationToken(UUID.randomUUID(), recipe.ritual(), 0)),
                    stack -> stack.set(ModDataComponents.MODEL_RITUAL_LAYOUT.get(), ModelRitualLayout.chinkon(1).id()));
            for (var mutate : mutations) {
                ItemStack invalid = fresh.copy(); mutate.accept(invalid);
                inv.setStackInSlot(40, invalid.copy());
                h.assertFalse(core.test(invalid), "strict predicate rejects state or wrong ritual");
                h.assertFalse(recipe.matches(inv, h.getLevel()), "manual recipe rejects unsafe core");
                var before = WorkbenchTransactions.copy(f.menu.inputs());
                h.assertFalse(f.menu.act(f.player, holder.id(), RitualCraftingWorkbenchMenu.CRAFT), "server refuses unsafe upgrade");
                for (int slot = 0; slot < 81; slot++)
                    h.assertTrue(ItemStack.matches(before.get(slot), inv.getStackInSlot(slot)), "failed upgrade preserves every input");
                inv.setStackInSlot(40, ItemStack.EMPTY);
                f.player.getInventory().setItem(0, invalid.copy());
                h.assertValueEqual(WorkbenchTransactions.held(core, f.menu.backpack()), 0, "unsafe core excluded from available amount");
                h.assertFalse(f.menu.act(f.player, holder.id(), 0), "automatic fill rejects unsafe core");
                h.assertTrue(ItemStack.matches(invalid, f.player.getInventory().getItem(0)), "failed fill preserves original components");
            }
        }
        inv.setStackInSlot(40, ModelRitualLayout.byId("gensokyou:kagutsuchi_hearth_t1").coreStack());
        h.assertFalse(recipe.matches(inv, h.getLevel()), "same-family wrong tier rejected");
        inv.setStackInSlot(40, core.getItems()[0].copy());
        h.assertTrue(f.menu.act(f.player, holder.id(), RitualCraftingWorkbenchMenu.CRAFT), "fresh predecessor upgrades normally");
        h.assertTrue(ItemStack.isSameItemSameComponents(inv.getStackInSlot(81), recipe.output()), "upgrade produces canonical empty target");

        for (int slot = 0; slot < 82; slot++) inv.setStackInSlot(slot, ItemStack.EMPTY);
        var containerHolder = f.menu.recipes().stream().filter(r -> r.id().getPath().equals("wujinzang_vault_t2")).findFirst().orElseThrow();
        var containerRecipe = containerHolder.value();
        f.menu.act(f.player, containerHolder.id(), RitualCraftingWorkbenchMenu.SELECT);
        for (var cell : containerRecipe.cells()) inv.setStackInSlot(cell.slot(), containerRecipe.ingredient(cell).getItems()[0].copyWithCount(cell.count()));
        var shulker = containerRecipe.cells().stream().filter(c -> inv.getStackInSlot(c.slot()).is(Items.SHULKER_BOX)).findFirst().orElseThrow();
        ItemStack filled = inv.getStackInSlot(shulker.slot()).copy();
        filled.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 64))));
        inv.setStackInSlot(shulker.slot(), filled);
        h.assertFalse(f.menu.act(f.player, containerHolder.id(), RitualCraftingWorkbenchMenu.CRAFT), "filled material container is protected");
        h.assertTrue(ItemStack.matches(filled, inv.getStackInSlot(shulker.slot())), "filled material container retains contents");
        h.succeed();
    }
    private static RitualWorkbenchRecipe tagRecipe() {
        var layout = ModelRitualLayout.byId("gensokyou:oyamatsumi_shrine");
        return new RitualWorkbenchRecipe(layout.pattern(), 0, 0,
                List.of(Ingredient.of(ItemTags.LOGS), Ingredient.of(Items.DIAMOND)),
                List.of(new RitualWorkbenchRecipe.Cell(0, 0, 4), new RitualWorkbenchRecipe.Cell(80, 0, 3),
                        new RitualWorkbenchRecipe.Cell(40, 1, 1)), layout.coreStack());
    }
    private static void partial(GameTestHelper h) {
        var f = fixture(h); var recipe = tagRecipe(); var inv = f.bench.inventory();
        inv.setStackInSlot(0, new ItemStack(Items.OAK_LOG, 2)); inv.setStackInSlot(40, new ItemStack(Items.EMERALD, 17));
        f.player.getInventory().setItem(0, new ItemStack(Items.OAK_LOG, 2));
        f.player.getInventory().setItem(1, new ItemStack(Items.BIRCH_LOG, 3));
        var plan = WorkbenchTransactions.plan(recipe, 0, f.menu.inputs(), f.menu.backpack());
        h.assertTrue(plan != null, "tag alternatives fill each whole cell with a compatible stack");
        h.assertTrue(plan.inputs().get(0).is(Items.OAK_LOG) && plan.inputs().get(0).getCount() == 4, "preserve and complete existing matching variant");
        h.assertTrue(plan.inputs().get(80).is(Items.BIRCH_LOG) && plan.inputs().get(80).getCount() == 3, "next cell uses next available tag alternative");
        h.assertValueEqual(plan.inputs().get(40).getCount(), 17, "other material target is untouched");
        h.assertValueEqual(inv.getStackInSlot(0).getCount(), 2, "planning never mutates original inputs");
        h.assertTrue(plan.backpack().stream().allMatch(ItemStack::isEmpty), "only five missing logs consumed"); h.succeed();
    }
    private static void overflow(GameTestHelper h) {
        var f = fixture(h); var recipe = tagRecipe();
        f.bench.inventory().setStackInSlot(0, new ItemStack(Items.EMERALD, 64));
        f.bench.inventory().setStackInSlot(80, new ItemStack(Items.GOLD_INGOT, 64));
        for (int n = 0; n < 36; n++) f.player.getInventory().setItem(n, new ItemStack(Items.COBBLESTONE, 64));
        f.player.getInventory().setItem(0, new ItemStack(Items.OAK_LOG, 64));
        var plan = WorkbenchTransactions.plan(recipe, 0, f.menu.inputs(), f.menu.backpack());
        h.assertTrue(plan != null, "full backpack can still fill");
        h.assertValueEqual(plan.overflow().stream().mapToInt(ItemStack::getCount).sum(), 128, "all conflict overflow is preserved for ground drops");
        h.assertValueEqual(plan.backpack().get(0).getCount(), 57, "only seven logs deducted");
        int before = f.menu.inputs().stream().mapToInt(ItemStack::getCount).sum() + f.menu.backpack().stream().mapToInt(ItemStack::getCount).sum();
        int after = plan.inputs().stream().mapToInt(ItemStack::getCount).sum() + plan.backpack().stream().mapToInt(ItemStack::getCount).sum()
                + plan.overflow().stream().mapToInt(ItemStack::getCount).sum();
        h.assertValueEqual(after, before, "exact item-count conservation including overflow"); h.succeed();
    }
    private static void serverFill(GameTestHelper h) {
        var f = fixture(h); var holder = f.menu.recipes().getFirst(); var recipe = holder.value();
        f.menu.act(f.player, holder.id(), -1);
        int material = 1;
        for (var cell : recipe.cells(material)) f.bench.inventory().setStackInSlot(cell.slot(), new ItemStack(Items.DIAMOND, 64));
        f.bench.inventory().setStackInSlot(13, new ItemStack(Items.EMERALD, 17));
        for (int n = 0; n < 36; n++) f.player.getInventory().setItem(n, new ItemStack(Items.COBBLESTONE, 64));
        f.player.getInventory().setItem(0, recipe.materials().get(material).getItems()[0].copyWithCount(64));
        h.assertTrue(f.menu.act(f.player, holder.id(), material), "real server fill commits from the backpack");
        for (var cell : recipe.cells(material)) h.assertTrue(recipe.ingredient(cell).test(f.bench.inventory().getStackInSlot(cell.slot()))
                && f.bench.inventory().getStackInSlot(cell.slot()).getCount() == cell.count(), "all group targets filled");
        h.assertValueEqual(f.bench.inventory().getStackInSlot(13).getCount(), 17, "other cells preserved by actual server action");
        var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(f.pos).inflate(3));
        h.assertValueEqual(drops.stream().filter(e -> e.getItem().is(Items.DIAMOND)).mapToInt(e -> e.getItem().getCount()).sum(),
                recipe.cells(material).size() * 64, "all conflicting items actually drop beside the bench");
        h.assertFalse(f.menu.act(f.player, holder.id(), material), "repeat fill after completion consumes nothing");
        h.succeed();
    }
    private static void insufficient(GameTestHelper h) {
        var f = fixture(h); var recipe = tagRecipe();
        f.bench.inventory().setStackInSlot(0, new ItemStack(Items.EMERALD, 64));
        f.player.getInventory().setItem(0, new ItemStack(Items.OAK_LOG, 6));
        h.assertTrue(WorkbenchTransactions.plan(recipe, 0, f.menu.inputs(), f.menu.backpack()) == null, "insufficient full group rejected");
        h.assertValueEqual(f.bench.inventory().getStackInSlot(0).getCount(), 64, "failure returns no conflicts early");
        h.assertValueEqual(f.player.getInventory().getItem(0).getCount(), 6, "no partial consumption");
        f.player.getInventory().setItem(0, new ItemStack(Items.OAK_LOG, 3)); f.player.getInventory().setItem(1, new ItemStack(Items.BIRCH_LOG, 4));
        f.bench.inventory().setStackInSlot(0, new ItemStack(Items.OAK_LOG, 1));
        h.assertTrue(WorkbenchTransactions.plan(recipe, 0, f.menu.inputs(), f.menu.backpack()) != null, "reserves compatible material for partial cells first");
        f.player.getInventory().setItem(0, new ItemStack(Items.SPRUCE_LOG, 3));
        h.assertTrue(WorkbenchTransactions.plan(recipe, 0, f.menu.inputs(), f.menu.backpack()) == null, "different tag alternative cannot overwrite matching partial stack"); h.succeed();
    }
    private static void stale(GameTestHelper h) {
        var f = fixture(h); var one = f.menu.recipes().get(0); var two = f.menu.recipes().get(1);
        f.bench.inventory().setStackInSlot(13, new ItemStack(Items.DIAMOND, 31));
        f.menu.act(f.player, one.id(), RitualCraftingWorkbenchMenu.SELECT);
        f.menu.act(f.player, two.id(), RitualCraftingWorkbenchMenu.SELECT);
        h.assertValueEqual(f.bench.inventory().getStackInSlot(13).getCount(), 31, "switching does not move inputs");
        h.assertFalse(f.menu.act(f.player, one.id(), 0), "stale action for old selection rejected");
        h.assertFalse(f.menu.act(f.player, two.id(), 99999), "invalid material index rejected");
        h.assertFalse(f.menu.act(f.player, ResourceLocation.parse("gensokyou:missing"), -2), "client cannot invent recipe");
        f.player.getAbilities().instabuild = false;
        h.assertFalse(f.menu.act(f.player, one.id(), -1), "locked tier rejected after progress changes");
        h.succeed();
    }
    private static void craft(GameTestHelper h) {
        var f = fixture(h); var holder = f.menu.recipes().get(0); var recipe = holder.value(); var inv = f.bench.inventory();
        f.menu.act(f.player, holder.id(), -1);
        h.assertFalse(f.menu.act(f.player, holder.id(), -2), "empty input rejected");
        for (var cell : recipe.cells()) {
            var item = recipe.ingredient(cell).getItems()[0];
            inv.setStackInSlot(cell.slot(), item.copyWithCount(item.getMaxStackSize() == 1 ? cell.count() : cell.count() + 2));
        }
        inv.setStackInSlot(13, new ItemStack(Items.EMERALD, 19));
        var target = recipe.cells().getFirst(); ItemStack valid = inv.getStackInSlot(target.slot()).copy();
        inv.setStackInSlot(target.slot(), new ItemStack(Items.DIRT, 64));
        h.assertFalse(f.menu.act(f.player, holder.id(), -2), "wrong ordered ingredient rejected");
        inv.setStackInSlot(target.slot(), valid.copyWithCount(Math.max(0, target.count() - 1)));
        h.assertFalse(f.menu.act(f.player, holder.id(), -2), "insufficient target count rejected");
        inv.setStackInSlot(target.slot(), valid);
        f.player.getAbilities().instabuild = false;
        h.assertFalse(f.menu.act(f.player, holder.id(), -2), "progression revalidated at craft time");
        f.player.getAbilities().instabuild = true;
        var before = WorkbenchTransactions.copy(f.menu.inputs());
        h.assertTrue(f.menu.act(f.player, holder.id(), -2), "valid recipe crafts");
        for (var cell : recipe.cells()) h.assertValueEqual(inv.getStackInSlot(cell.slot()).getCount(), before.get(cell.slot()).getCount() - cell.count(), "consume required count only");
        h.assertValueEqual(inv.getStackInSlot(13).getCount(), 19, "non-target preserved");
        var after = WorkbenchTransactions.copy(f.menu.inputs());
        h.assertFalse(f.menu.act(f.player, holder.id(), -2), "occupied result blocks repeat");
        for (int n = 0; n < 81; n++) h.assertTrue(ItemStack.matches(after.get(n), inv.getStackInSlot(n)), "blocked result consumes nothing");
        f.menu.quickMoveStack(f.player, 81);
        for (var cell : recipe.cells()) inv.setStackInSlot(cell.slot(), recipe.ingredient(cell).getItems()[0].copyWithCount(cell.count()));
        h.assertTrue(f.menu.act(f.player, holder.id(), -2), "taking output enables another successful craft");
        h.succeed();
    }
    private static void invalidRecipe(GameTestHelper h) {
        var recipe = tagRecipe(); boolean rejected = false;
        try { new RitualWorkbenchRecipe(recipe.ritual(), 0, 0, recipe.materials(),
                List.of(new RitualWorkbenchRecipe.Cell(0, 0, 1), new RitualWorkbenchRecipe.Cell(0, 1, 1)), recipe.output()); }
        catch (IllegalArgumentException expected) { rejected = true; }
        h.assertTrue(rejected, "duplicate grid cells rejected"); rejected = false;
        try { new RitualWorkbenchRecipe(recipe.ritual(), 0, 9, recipe.materials(), recipe.cells(), recipe.output()); }
        catch (IllegalArgumentException expected) { rejected = true; }
        h.assertTrue(rejected, "unknown progression gate rejected"); rejected = false;
        try { new RitualWorkbenchRecipe(recipe.ritual(), 0, 0, recipe.materials(), recipe.cells(), ModelRitualLayout.chinkon(1).coreStack()); }
        catch (IllegalArgumentException expected) { rejected = true; }
        h.assertTrue(rejected, "wrong output identity rejected"); h.succeed();
    }

    private static BlockPlaceContext placement(Fixture f, Direction facing, ItemStack stack) {
        f.player.setYRot(facing.getOpposite().toYRot());
        return new BlockPlaceContext(f.player, InteractionHand.MAIN_HAND, stack,
                new BlockHitResult(Vec3.atCenterOf(f.pos.below()).add(0, .5, 0), Direction.UP, f.pos.below(), false));
    }
    private static void clearModel(GameTestHelper h, Fixture f) {
        h.getLevel().setBlock(f.pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) for (int y = 0; y <= 1; y++)
            h.getLevel().setBlock(f.pos.offset(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        h.getLevel().setBlock(f.pos.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        f.player.setPos(f.pos.getX() + .5, f.pos.getY(), f.pos.getZ() + 4);
        f.player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        f.player.getAbilities().instabuild = false;
        f.player.getAbilities().mayBuild = true;
    }
    private static void modelFacings(GameTestHelper h) {
        var f = fixture(h);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            clearModel(h, f);
            var stack = new ItemStack(ModItems.RITUAL_CRAFTING_WORKBENCH.get(), 2);
            h.assertTrue(((BlockItem) stack.getItem()).place(placement(f, facing, stack)).consumesAction(), "place full model " + facing);
            h.assertValueEqual(stack.getCount(), 1, "one complete workbench item consumed");
            h.assertTrue(h.getLevel().getBlockState(f.pos).getValue(RitualCraftingWorkbenchBlock.FACING) == facing, "authored facing preserved");
            var bench = (RitualCraftingWorkbenchBlockEntity) h.getLevel().getBlockEntity(f.pos);
            for (int n = 1; n < RitualWorkbenchStructure.OFFSETS.size(); n++) {
                var at = f.pos.offset(RitualWorkbenchStructure.offset(n, facing)); var part = h.getLevel().getBlockState(at);
                h.assertTrue(RitualWorkbenchStructure.belongsTo(part, n, facing), "every rotated proxy belongs to this anchor");
                var resolvedAnchor = RitualWorkbenchStructure.anchor(at, part);
                h.assertTrue(resolvedAnchor.equals(f.pos) && h.getLevel().getBlockEntity(resolvedAnchor) == bench,
                        "proxy resolves the live anchor at part " + n + " facing " + facing + " (resolved=" + resolvedAnchor + ")");
                h.assertTrue(h.getLevel().getBlockEntity(at) == null, "proxy owns no second inventory");
                h.assertFalse(part.getShape(h.getLevel(), at).isEmpty(), "local model picking shape exists");
                var hit = new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false);
                f.player.setPos(at.getX() + .5, at.getY(), at.getZ() + 1.5);
                ItemStack held = n % 2 == 0 ? ItemStack.EMPTY : new ItemStack(Items.DIRT);
                f.player.setItemInHand(InteractionHand.MAIN_HAND, held);
                var result = f.player.gameMode.useItemOn(f.player, h.getLevel(), held, InteractionHand.MAIN_HAND, hit);
                h.assertTrue(result.consumesAction(), "proxy interaction accepted at part " + n + " facing " + facing);
                f.player.closeContainer();
                f.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            }
        }
        h.succeed();
    }
    private static void modelObstruction(GameTestHelper h) {
        var f = fixture(h);
        for (Direction facing : Direction.Plane.HORIZONTAL) for (int n = 0; n < RitualWorkbenchStructure.OFFSETS.size(); n++) {
            clearModel(h, f);
            var at = f.pos.offset(RitualWorkbenchStructure.offset(n, facing));
            h.getLevel().setBlock(at, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            var stack = new ItemStack(ModItems.RITUAL_CRAFTING_WORKBENCH.get(), 2);
            // Construct before adding an anchor-cell obstacle so the intended position stays fixed.
            if (n == 0) {
                h.getLevel().setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                var context = placement(f, facing, stack);
                h.getLevel().setBlock(at, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                h.assertTrue(ModBlocks.RITUAL_CRAFTING_WORKBENCH.get().getStateForPlacement(context) == null, "occupied anchor rejected");
            } else {
                h.assertFalse(((BlockItem) stack.getItem()).place(placement(f, facing, stack)).consumesAction(), "obstructed model rejected");
            }
            h.assertValueEqual(stack.getCount(), 2, "failed placement preserves held count");
            for (int i = 0; i < RitualWorkbenchStructure.OFFSETS.size(); i++) {
                var p = f.pos.offset(RitualWorkbenchStructure.offset(i, facing));
                h.assertTrue(h.getLevel().getBlockState(p).is(i == n ? Blocks.STONE : Blocks.AIR), "no partial placement or obstacle overwrite");
            }
        }
        h.succeed();
    }
    private static void modelTeardown(GameTestHelper h, boolean creative) {
        var f = fixture(h); clearModel(h, f);
        var stack = new ItemStack(ModItems.RITUAL_CRAFTING_WORKBENCH.get());
        h.assertTrue(((BlockItem) stack.getItem()).place(placement(f, Direction.WEST, stack)).consumesAction(), "model placed");
        var bench = (RitualCraftingWorkbenchBlockEntity) h.getLevel().getBlockEntity(f.pos);
        bench.inventory().setStackInSlot(0, new ItemStack(Items.DIAMOND, 37));
        bench.inventory().setStackInSlot(81, ModelRitualLayout.chinkon(1).coreStack());
        f.player.gameMode.changeGameModeForPlayer(creative ? GameType.CREATIVE : GameType.SURVIVAL);
        var broken = f.pos.offset(RitualWorkbenchStructure.offset(10, Direction.WEST));
        h.assertTrue(f.player.gameMode.destroyBlock(broken), "actual player destruction of an upper proxy");
        for (int n = 0; n < RitualWorkbenchStructure.OFFSETS.size(); n++)
            h.assertTrue(h.getLevel().isEmptyBlock(f.pos.offset(RitualWorkbenchStructure.offset(n, Direction.WEST))), "entire model removed");
        var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(f.pos).inflate(4));
        h.assertValueEqual(drops.stream().filter(e -> e.getItem().is(Items.DIAMOND)).mapToInt(e -> e.getItem().getCount()).sum(), 37, "inventory drops once");
        h.assertValueEqual(drops.stream().filter(e -> e.getItem().is(ModItems.MODEL_RITUAL_CORE.get())).count(), 1L, "stored result drops once");
        h.assertValueEqual(drops.stream().filter(e -> e.getItem().is(ModItems.RITUAL_CRAFTING_WORKBENCH.get())).mapToInt(e -> e.getItem().getCount()).sum(),
                creative ? 0 : 1, "single workbench drop follows survival/creative rules");
        h.succeed();
    }
}
