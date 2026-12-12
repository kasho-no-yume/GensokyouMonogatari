package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.block.entity.RitualCraftingWorkbenchBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.PackedRitualBlockEntity;
import com.bitsson.gensokyou.block.RitualCraftingWorkbenchBlock;
import com.bitsson.gensokyou.menu.RitualCraftingWorkbenchMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.spirit.ModAttachments;
import com.bitsson.gensokyou.ritual.crafting.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.behavior.WujinzangStorage;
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
import net.neoforged.neoforge.attachment.AttachmentInternals;
import net.neoforged.neoforge.gametest.*;

import java.util.*;
import java.util.function.Consumer;

@GameTestHolder("gensokyou_workbench")
@PrefixGameTestTemplate(false)
public final class RitualWorkbenchGameTests {
    private record Fixture(FakePlayer player, BlockPos pos, RitualCraftingWorkbenchBlockEntity bench, RitualCraftingWorkbenchMenu menu) {}
    @GameTestGenerator public static Collection<TestFunction> tests() {
        return List.of(test("persistent_container", RitualWorkbenchGameTests::persistence),
                test("personal_selection_persistence", RitualWorkbenchGameTests::selectionPersistence),
                test("legacy_stacks_return_excess", RitualWorkbenchGameTests::legacyStacks),
                test("safe_break_drops", RitualWorkbenchGameTests::drops),
                test("ordinary_slot_and_quick_move", RitualWorkbenchGameTests::slots),
                test("single_item_input_limits", RitualWorkbenchGameTests::inputLimits),
                test("recipe_aware_quick_move", RitualWorkbenchGameTests::recipeQuickMove),
                test("all_production_recipes", RitualWorkbenchGameTests::recipes),
                test("core_state_and_container_inputs", RitualWorkbenchGameTests::coreInputs),
                test("used_core_cache_upgrade", h -> usedCore(h, false)),
                test("stocked_vault_chained_upgrade", h -> usedCore(h, true)),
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
        inv.setStackInSlot(0, new ItemStack(Items.DIAMOND));
        inv.setStackInSlot(80, new ItemStack(Items.OAK_LOG));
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
    private static void selectionPersistence(GameTestHelper h) {
        var f = fixture(h);
        var remembered = f.menu.recipes().stream().filter(r -> r.id().getPath().equals("kagutsuchi_hearth_t1")).findFirst().orElseThrow();
        h.assertTrue(f.menu.act(f.player, remembered.id(), RitualCraftingWorkbenchMenu.SELECT), "select ritual and exact tier");
        f.menu.removed(f.player);
        var reopened = new RitualCraftingWorkbenchMenu(2, f.player.getInventory(), f.pos);
        h.assertValueEqual(reopened.selectedRecipe().id(), remembered.id(), "reopening restores the exact selected tier");
        var anotherPos = f.pos.offset(0, 0, 3);
        h.getLevel().setBlock(anotherPos, ModBlocks.RITUAL_CRAFTING_WORKBENCH.get().defaultBlockState(), 3);
        h.assertValueEqual(new RitualCraftingWorkbenchMenu(8, f.player.getInventory(), anotherPos).selectedRecipe().id(),
                remembered.id(), "selection follows the player to another workbench");

        var other = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "other-workbench"));
        other.setPos(f.player.position()); other.getAbilities().instabuild = true;
        var otherMenu = new RitualCraftingWorkbenchMenu(3, other.getInventory(), f.pos);
        other.containerMenu = otherMenu;
        var independent = otherMenu.recipes().getFirst();
        h.assertTrue(otherMenu.act(other, independent.id(), RitualCraftingWorkbenchMenu.SELECT), "another player selects independently at the same bench");
        h.assertValueEqual(new RitualCraftingWorkbenchMenu(4, f.player.getInventory(), f.pos).selectedRecipe().id(),
                remembered.id(), "another player's selection does not overwrite the first player's memory");

        CompoundTag saved = f.player.saveWithoutId(new CompoundTag());
        saved.putUUID("UUID", other.getUUID());
        other.load(saved);
        h.assertValueEqual(new RitualCraftingWorkbenchMenu(5, other.getInventory(), f.pos).selectedRecipe().id(),
                remembered.id(), "player NBT restores selection after logout and reload");
        other.setData(ModAttachments.WORKBENCH_RECIPE.get(), "");
        AttachmentInternals.copyEntityAttachments(f.player, other, true);
        h.assertValueEqual(other.getData(ModAttachments.WORKBENCH_RECIPE.get()), remembered.id().toString(), "death clone preserves selection");

        f.player.getAbilities().instabuild = false;
        var locked = new RitualCraftingWorkbenchMenu(6, f.player.getInventory(), f.pos);
        h.assertTrue(locked.selectedRecipe().value().gate() == 0, "locked remembered recipe falls back to an available recipe");
        h.assertValueEqual(f.player.getData(ModAttachments.WORKBENCH_RECIPE.get()), remembered.id().toString(), "fallback preserves explicit selection memory");
        f.player.setData(ModAttachments.WORKBENCH_RECIPE.get(), "gensokyou:removed_recipe");
        var missing = new RitualCraftingWorkbenchMenu(7, f.player.getInventory(), f.pos);
        h.assertValueEqual(missing.selectedRecipe(), missing.visibleRecipes().getFirst(), "missing remembered recipe falls back to first available entry");
        h.succeed();
    }
    private static void legacyStacks(GameTestHelper h) {
        var f = fixture(h);
        f.bench.inventory().setStackInSlot(0, new ItemStack(Items.DIAMOND, 13));
        f.bench.inventory().setStackInSlot(80, new ItemStack(Items.OAK_LOG, 64));
        f.bench.inventory().setStackInSlot(81, ModelRitualLayout.chinkon(1).coreStack());
        // Round-trip the old stacked container before opening it with the new limits.
        var saved = f.bench.inventory().serializeNBT(h.getLevel().registryAccess());
        f.bench.inventory().deserializeNBT(h.getLevel().registryAccess(), saved);
        new RitualCraftingWorkbenchMenu(2, f.player.getInventory(), f.pos);
        h.assertValueEqual(f.bench.inventory().getStackInSlot(0).getCount(), 1, "legacy input retains one diamond");
        h.assertValueEqual(f.bench.inventory().getStackInSlot(80).getCount(), 1, "legacy input retains one log");
        h.assertValueEqual(f.player.getInventory().countItem(Items.DIAMOND), 12, "diamond excess returned to backpack");
        h.assertValueEqual(f.player.getInventory().countItem(Items.OAK_LOG), 63, "log excess returned to backpack");
        h.assertTrue(f.bench.inventory().getStackInSlot(81).is(ModItems.MODEL_RITUAL_CORE.get()), "stored result is preserved");
        for (int n = 0; n < 36; n++) f.player.getInventory().setItem(n, new ItemStack(Items.COBBLESTONE, 64));
        f.bench.inventory().setStackInSlot(1, new ItemStack(Items.EMERALD, 17));
        new RitualCraftingWorkbenchMenu(3, f.player.getInventory(), f.pos);
        var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(f.pos).inflate(3));
        h.assertValueEqual(drops.stream().filter(e -> e.getItem().is(Items.EMERALD)).mapToInt(e -> e.getItem().getCount()).sum(),
                16, "full backpack drops all legacy excess even for a creative player");
        new RitualCraftingWorkbenchMenu(4, f.player.getInventory(), f.pos);
        h.assertValueEqual(h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(f.pos).inflate(3)).size(), drops.size(), "reopening does not return excess twice");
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
        h.assertValueEqual(inv.getStackInSlot(80).getCount(), 1, "normal clicks place one item in cell 80");
        h.assertValueEqual(f.menu.getCarried().getCount(), 7, "cursor retains unplaced items");
        f.menu.clicked(80, 0, ClickType.PICKUP, f.player);
        h.assertValueEqual(inv.getStackInSlot(80).getCount(), 1, "repeated clicks cannot stack in an occupied input");
        f.menu.clicked(82, 0, ClickType.PICKUP, f.player);
        h.assertFalse(f.menu.quickMoveStack(f.player, 80).isEmpty(), "shift-click returns input to backpack");
        h.assertTrue(inv.getStackInSlot(80).isEmpty(), "input was moved once");
        h.assertValueEqual(f.player.getInventory().countItem(Items.DIAMOND), 8, "quick-move preserves input count");
        inv.setStackInSlot(81, ModelRitualLayout.chinkon(1).coreStack());
        h.assertFalse(f.menu.slots.get(81).mayPlace(new ItemStack(Items.DIAMOND)), "output rejects ordinary insertion");
        h.assertFalse(f.menu.quickMoveStack(f.player, 81).isEmpty(), "shift-click extracts output");
        h.assertTrue(inv.getStackInSlot(81).isEmpty(), "result extracted once"); h.succeed();
    }
    private static void inputLimits(GameTestHelper h) {
        var f = fixture(h); var inv = f.bench.inventory();
        h.assertValueEqual(inv.insertItem(0, new ItemStack(Items.DIAMOND, 8), true).getCount(), 7, "simulated insertion respects one-item limit");
        h.assertTrue(inv.getStackInSlot(0).isEmpty(), "simulation leaves input unchanged");
        h.assertValueEqual(inv.insertItem(0, new ItemStack(Items.DIAMOND, 8), false).getCount(), 7, "handler inserts just one item");
        h.assertValueEqual(inv.insertItem(0, new ItemStack(Items.DIAMOND, 8), false).getCount(), 8, "handler cannot stack onto occupied input");
        f.menu.setCarried(new ItemStack(Items.DIAMOND, 8));
        f.menu.clicked(1, 1, ClickType.PICKUP, f.player);
        h.assertValueEqual(inv.getStackInSlot(1).getCount(), 1, "right click places one item");
        f.menu.clicked(-999, 0, ClickType.QUICK_CRAFT, f.player);
        f.menu.clicked(2, 1, ClickType.QUICK_CRAFT, f.player);
        f.menu.clicked(3, 1, ClickType.QUICK_CRAFT, f.player);
        f.menu.clicked(-999, 2, ClickType.QUICK_CRAFT, f.player);
        h.assertValueEqual(inv.getStackInSlot(2).getCount(), 1, "drag places one item in first input");
        h.assertValueEqual(inv.getStackInSlot(3).getCount(), 1, "drag places one item in second input");
        h.assertValueEqual(f.menu.getCarried().getCount(), 5, "drag retains excess on cursor");
        f.menu.setCarried(ItemStack.EMPTY);
        f.player.getInventory().setItem(0, new ItemStack(Items.EMERALD, 8));
        f.menu.clicked(4, 0, ClickType.SWAP, f.player);
        h.assertValueEqual(inv.getStackInSlot(4).getCount(), 1, "hotbar swap places one item");
        h.assertValueEqual(f.player.getInventory().getItem(0).getCount(), 7, "hotbar keeps excess");
        f.menu.setCarried(new ItemStack(Items.DIAMOND, 8));
        f.menu.clicked(-999, 8, ClickType.QUICK_CRAFT, f.player);
        f.menu.clicked(5, 9, ClickType.QUICK_CRAFT, f.player);
        f.menu.clicked(6, 9, ClickType.QUICK_CRAFT, f.player);
        f.menu.clicked(-999, 10, ClickType.QUICK_CRAFT, f.player);
        h.assertValueEqual(inv.getStackInSlot(5).getCount(), 1, "creative drag obeys first input capacity");
        h.assertValueEqual(inv.getStackInSlot(6).getCount(), 1, "creative drag obeys second input capacity");
        h.succeed();
    }
    private static void recipeQuickMove(GameTestHelper h) {
        var f = fixture(h); var inv = f.bench.inventory();
        var holder = f.menu.recipes().stream().filter(r -> r.id().getPath().equals("kagutsuchi_hearth_t1")).findFirst().orElseThrow();
        f.menu.act(f.player, holder.id(), RitualCraftingWorkbenchMenu.SELECT);
        var cells = holder.value().cells(3);
        h.assertTrue(cells.size() >= 3, "test recipe has several identical material targets");
        ItemStack material = holder.value().ingredient(cells.getFirst()).getItems()[0].copyWithCount(8);
        inv.setStackInSlot(cells.get(0).slot(), material.copyWithCount(1));
        inv.setStackInSlot(cells.get(1).slot(), new ItemStack(Items.DIAMOND));
        f.player.getInventory().setItem(9, material);
        f.menu.clicked(82, 0, ClickType.QUICK_MOVE, f.player);
        for (int n = 2; n < cells.size(); n++)
            h.assertTrue(ItemStack.matches(inv.getStackInSlot(cells.get(n).slot()), material.copyWithCount(1)), "shift-click fills each matching empty target once");
        h.assertValueEqual(f.player.getInventory().getItem(9).getCount(), 8 - (cells.size() - 2), "unneeded source items stay in backpack");
        h.assertValueEqual(inv.getStackInSlot(cells.get(0).slot()).getCount(), 1, "already-filled target stays at one");
        h.assertTrue(inv.getStackInSlot(cells.get(1).slot()).is(Items.DIAMOND), "occupied conflict is not replaced by shift-click");
        h.assertTrue(inv.getStackInSlot(0).isEmpty(), "non-target empty slots remain empty");
        var before = WorkbenchTransactions.copy(f.menu.backpack());
        h.assertTrue(f.menu.quickMoveStack(f.player, 82).isEmpty(), "completed material targets reject more items");
        for (int n = 0; n < 36; n++) h.assertTrue(ItemStack.matches(before.get(n), f.menu.backpack().get(n)), "no target leaves backpack unchanged");
        f.player.getInventory().setItem(10, new ItemStack(Items.DIRT, 8));
        h.assertTrue(f.menu.quickMoveStack(f.player, 83).isEmpty(), "unrelated item is ignored");
        h.assertValueEqual(f.player.getInventory().getItem(10).getCount(), 8, "unrelated item remains in original backpack slot");
        var coreCell = holder.value().cells(0).getFirst();
        ItemStack unsafe = holder.value().ingredient(coreCell).getItems()[0].copy();
        unsafe.set(DataComponents.CUSTOM_NAME, Component.literal("named core"));
        f.player.getInventory().setItem(10, unsafe.copy());
        h.assertFalse(f.menu.quickMoveStack(f.player, 83).isEmpty(), "shift-click accepts a named predecessor");
        h.assertTrue(ItemStack.matches(inv.getStackInSlot(coreCell.slot()), unsafe), "shift-click preserves the predecessor's components");
        inv.setStackInSlot(cells.get(0).slot(), ItemStack.EMPTY);
        inv.setStackInSlot(cells.get(1).slot(), ItemStack.EMPTY);
        f.player.getInventory().setItem(9, material.copyWithCount(1));
        f.menu.clicked(82, 0, ClickType.QUICK_MOVE, f.player);
        h.assertValueEqual(inv.getStackInSlot(cells.get(0).slot()).getCount(), 1, "limited source fills first target in grid order");
        h.assertTrue(inv.getStackInSlot(cells.get(1).slot()).isEmpty(), "limited source leaves later target empty");
        f.player.getAbilities().instabuild = false;
        f.player.getInventory().setItem(9, holder.value().ingredient(coreCell).getItems()[0].copy());
        h.assertTrue(f.menu.quickMoveStack(f.player, 82).isEmpty(), "progress is revalidated before shift-click insertion");
        h.succeed();
    }
    private static void recipes(GameTestHelper h) {
        var f = fixture(h); var all = f.menu.recipes();
        h.assertValueEqual(all.size(), 71, "all 71 current production recipes load and have unique identities");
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
    private static void coreInputs(GameTestHelper h) {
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
                    stack -> stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND)))));
            for (var mutate : mutations) {
                ItemStack used = fresh.copy(); mutate.accept(used);
                h.assertTrue(core.test(used), "predecessor components are accepted");
                inv.setStackInSlot(40, ItemStack.EMPTY);
                f.player.getInventory().setItem(0, used.copy());
                h.assertValueEqual(WorkbenchTransactions.held(core, f.menu.backpack()), 1, "used core counts as available");
                h.assertTrue(f.menu.act(f.player, holder.id(), 0), "automatic fill accepts used core");
                h.assertTrue(ItemStack.matches(used, inv.getStackInSlot(40)), "automatic fill retains all components");
                var assembled = recipe.assemble(inv, h.getLevel().registryAccess());
                var expected = recipe.output(); expected.applyComponents(used.getComponentsPatch());
                expected.set(ModDataComponents.MODEL_RITUAL_LAYOUT.get(), recipe.output().get(ModDataComponents.MODEL_RITUAL_LAYOUT.get()));
                h.assertTrue(ItemStack.matches(assembled, expected), "assembly preserves components while upgrading identity");
            }
        }
        inv.setStackInSlot(40, RitualMigration.voucher(new MigrationToken(UUID.randomUUID(), recipe.ritual(), 0)));
        var before = WorkbenchTransactions.copy(f.menu.inputs());
        h.assertFalse(f.menu.act(f.player, holder.id(), RitualCraftingWorkbenchMenu.CRAFT), "unknown world-local credential is rejected");
        for (int slot = 0; slot < 81; slot++) h.assertTrue(ItemStack.matches(before.get(slot), inv.getStackInSlot(slot)), "invalid credential preserves all inputs");
        inv.setStackInSlot(40, ModelRitualLayout.chinkon(1).coreStack());
        h.assertFalse(recipe.matches(inv, h.getLevel()), "another ritual is rejected");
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

    private static void usedCore(GameTestHelper h, boolean vault) {
        var f = fixture(h); var world = h.getLevel(); var player = f.player;
        var at = h.absolutePos(new BlockPos(16, 3, 16));
        var initial = vault ? WujinzangModelGameTests.layout(0) : ModelRitualLayout.kagutsuchi(0);
        ModelRitualFrameworkGameTests.loadNeighborFixtures(world, at);
        for (var pos : (vault ? WujinzangModelGameTests.layout(2) : ModelRitualLayout.kagutsuchi(1)).targets(at).keySet())
            world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        world.setBlock(at.below(), Blocks.STONE.defaultBlockState(), 2 | 16 | 32);
        var fresh = initial.coreStack(); fresh.set(DataComponents.CUSTOM_NAME, Component.literal("original ritual"));
        var freshContext = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, fresh,
                new BlockHitResult(Vec3.atCenterOf(at.below()).add(0, .5, 0), Direction.UP, at.below(), false));
        h.assertTrue(((BlockItem) fresh.getItem()).place(freshContext).consumesAction(), "fresh core places with its item metadata");
        RitualMigration.useFresh(player, at, (PackedRitualBlockEntity) world.getBlockEntity(at));
        h.assertTrue(world.getBlockEntity(at) instanceof RitualCoreBlockEntity, "source ritual expands");
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at);
        WujinzangModelGameTests.tick(core, 20);
        core.receive(1234);
        long stored = core.getStored();
        h.assertTrue(stored > 0, "source contains a real spirit cache");
        ItemStack named = new ItemStack(Items.DIAMOND_SWORD);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("retained equipment"));
        List<CompoundTag> contents = new ArrayList<>();
        if (vault) {
            h.assertValueEqual(WujinzangStorage.insert(world, core.activeMatch(), new ItemStack(Items.DIAMOND, 37), core.getWujinzangVault()), 37, "typed contents inserted");
            h.assertValueEqual(WujinzangStorage.insert(world, core.activeMatch(), named.copy(), core.getWujinzangVault()), 1, "component contents inserted");
            for (var segment : WujinzangStorage.segments(world, core.activeMatch(), core.getWujinzangVault()))
                contents.add(segment.crystal().exportContents());
        }
        var token = RitualMigration.pack(player, core, phase -> {});
        var ledger = MigrationLedger.get(world); var record = ledger.record(token.id());
        CompoundTag evidence = record.data().copy();
        ItemStack carried = world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(3)).stream()
                .map(ItemEntity::getItem).filter(s -> token.equals(s.get(ModDataComponents.RITUAL_MIGRATION.get())))
                .findFirst().orElseThrow().copy();
        h.assertValueEqual(carried.getHoverName().getString(), "original ritual", "packing preserves the running core's item metadata");
        carried.set(DataComponents.CUSTOM_NAME, Component.literal("my used ritual"));
        for (int tier = 1; tier <= (vault ? 2 : 1); tier++) {
            player.setPos(f.pos.getX() + .5, f.pos.getY() + 1, f.pos.getZ() + 2);
            player.containerMenu = f.menu;
            var layout = vault ? WujinzangModelGameTests.layout(tier) : ModelRitualLayout.kagutsuchi(tier);
            var holder = f.menu.recipes().stream().filter(r -> r.id().equals(layout.id())).findFirst().orElseThrow();
            var recipe = holder.value();
            f.menu.act(player, holder.id(), RitualCraftingWorkbenchMenu.SELECT);
            for (int n = 0; n < 82; n++) f.menu.inventory().setStackInSlot(n, ItemStack.EMPTY);
            for (var cell : recipe.cells()) if (cell.slot() != 40)
                f.menu.inventory().setStackInSlot(cell.slot(), recipe.ingredient(cell).getItems()[0].copy());
            player.getInventory().setItem(9, carried.copy());
            h.assertValueEqual(WorkbenchTransactions.held(recipe.materials().getFirst(), f.menu.backpack()), 1, "packed predecessor counts as available");
            if (tier == 1) h.assertTrue(f.menu.act(player, holder.id(), 0), "button fills the packed predecessor");
            else h.assertFalse(f.menu.quickMoveStack(player, 82).isEmpty(), "shift-click accepts a previously upgraded package");
            h.assertTrue(recipe.matches(f.menu.inventory(), world), "actual packed predecessor matches");
            h.assertTrue(recipe.assemble(f.menu.inventory(), world.registryAccess()).get(ModDataComponents.RITUAL_MIGRATION.get()).equals(token), "preview retains original inventory reference");
            h.assertValueEqual(record.data(), evidence, "preview and fill leave the ledger untouched");
            f.menu.inventory().setStackInSlot(81, new ItemStack(Items.DIRT));
            var inputs = WorkbenchTransactions.copy(f.menu.inputs());
            h.assertFalse(f.menu.act(player, holder.id(), RitualCraftingWorkbenchMenu.CRAFT), "occupied output refuses upgrade");
            for (int n = 0; n < 81; n++) h.assertTrue(ItemStack.matches(inputs.get(n), f.menu.inventory().getStackInSlot(n)), "refused upgrade preserves input");
            f.menu.inventory().setStackInSlot(81, ItemStack.EMPTY);
            h.assertTrue(f.menu.act(player, holder.id(), RitualCraftingWorkbenchMenu.CRAFT), "real menu upgrades used core");
            carried = f.menu.inventory().getStackInSlot(81).copy();
            f.menu.inventory().setStackInSlot(81, ItemStack.EMPTY);
            h.assertValueEqual(carried.get(ModDataComponents.RITUAL_MIGRATION.get()), token, "upgrade retains UUID and source credential");
            h.assertValueEqual(carried.get(ModDataComponents.MODEL_RITUAL_LAYOUT.get()), layout.id(), "upgrade records destination identity");
            h.assertValueEqual(carried.getHoverName().getString(), "my used ritual", "upgrade retains custom name");
            h.assertValueEqual(record.data(), evidence, "crafting leaves authoritative inventory untouched");
        }
        player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        world.setBlock(at.below(), Blocks.STONE.defaultBlockState(), 2 | 16 | 32);
        var place = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, carried.copy(),
                new BlockHitResult(Vec3.atCenterOf(at.below()).add(0, .5, 0), Direction.UP, at.below(), false));
        h.assertTrue(((BlockItem) carried.getItem()).place(place).consumesAction(), "upgraded item places through the real item path");
        var packed = (PackedRitualBlockEntity) world.getBlockEntity(at);
        h.assertValueEqual(packed.upgradeLayout(), carried.get(ModDataComponents.MODEL_RITUAL_LAYOUT.get()), "placement keeps destination");
        var saved = packed.saveWithFullMetadata(world.registryAccess());
        var reloaded = BlockEntity.loadStatic(at, packed.getBlockState(), saved, world.registryAccess());
        world.setBlockEntity(reloaded); packed = (PackedRitualBlockEntity) reloaded;
        h.assertValueEqual(packed.packageStack().get(ModDataComponents.MODEL_RITUAL_LAYOUT.get()), carried.get(ModDataComponents.MODEL_RITUAL_LAYOUT.get()), "reloading and mining retain destination");
        h.assertValueEqual(packed.packageStack().getHoverName().getString(), "my used ritual", "reloading and mining retain item metadata");
        var target = packed.upgradeLayout();
        try {
            RitualMigration.expand(player, at, record, RitualMigration.expansionPlan(world, at, record, target), List.of(), phase -> {
                if (phase.equals("target_written")) throw new IllegalStateException("upgrade rollback");
            }, target);
            h.fail("expected rollback checkpoint");
        } catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "upgrade rollback", "injected failure"); }
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity && record.stage() == MigrationLedger.Stage.SEALED, "failed expansion restores upgraded package");
        h.assertValueEqual(record.data(), evidence, "rollback restores original inventory reservation");
        RitualMigration.use(player, at, token);
        h.assertTrue(world.getBlockEntity(at) instanceof RitualCoreBlockEntity, "upgraded ritual unfolds");
        var restored = (RitualCoreBlockEntity) world.getBlockEntity(at);
        WujinzangModelGameTests.tick(restored, 20);
        h.assertValueEqual(restored.activeMatch().level(), vault ? 2 : 1, "unfolded structure uses upgraded tier");
        h.assertValueEqual(restored.getStored(), stored, "unfolded core retains exact spirit cache");
        h.assertValueEqual(restored.components().get(DataComponents.CUSTOM_NAME), carried.get(DataComponents.CUSTOM_NAME), "unfolded ritual retains item metadata for the next migration");
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "inventory credential settles once");
        h.assertFalse(RitualCoreUpgrade.available(world, carried), "completed credential cannot fund another upgrade");
        if (vault) {
            var segments = WujinzangStorage.segments(world, restored.activeMatch(), restored.getWujinzangVault());
            h.assertValueEqual(segments.size(), 16, "chained upgrades add empty crystals");
            for (int n = 0; n < contents.size(); n++) h.assertValueEqual(segments.get(n).crystal().exportContents(),
                    contents.get(n), "original crystal inventory and mode retained at logical slot " + n);
            for (int n = contents.size(); n < segments.size(); n++) h.assertValueEqual(segments.get(n).crystal().totalCount(), 0L, "new crystal is empty");
            h.assertValueEqual(WujinzangStorage.aggregate(world, restored.activeMatch()).stream().mapToLong(WujinzangStorage.Agg::count).sum(), 38L, "contents conserved once");
            h.assertTrue(ItemStack.isSameItemSameComponents(WujinzangStorage.extract(world, restored.activeMatch(), named, 1), named), "component equipment survives chained upgrades");
        }
        h.succeed();
    }
    private static RitualWorkbenchRecipe tagRecipe() {
        var layout = ModelRitualLayout.byId("gensokyou:oyamatsumi_shrine");
        return new RitualWorkbenchRecipe(layout.pattern(), 0, 0,
                List.of(Ingredient.of(ItemTags.LOGS), Ingredient.of(Items.DIAMOND)),
                List.of(new RitualWorkbenchRecipe.Cell(0, 0, 1), new RitualWorkbenchRecipe.Cell(1, 0, 1),
                        new RitualWorkbenchRecipe.Cell(2, 0, 1), new RitualWorkbenchRecipe.Cell(3, 0, 1),
                        new RitualWorkbenchRecipe.Cell(78, 0, 1), new RitualWorkbenchRecipe.Cell(79, 0, 1), new RitualWorkbenchRecipe.Cell(80, 0, 1),
                        new RitualWorkbenchRecipe.Cell(40, 1, 1)), layout.coreStack());
    }
    private static void partial(GameTestHelper h) {
        var f = fixture(h); var recipe = tagRecipe(); var inv = f.bench.inventory();
        inv.setStackInSlot(0, new ItemStack(Items.OAK_LOG)); inv.setStackInSlot(40, new ItemStack(Items.EMERALD));
        f.player.getInventory().setItem(0, new ItemStack(Items.OAK_LOG, 2));
        f.player.getInventory().setItem(1, new ItemStack(Items.BIRCH_LOG, 4));
        var plan = WorkbenchTransactions.plan(recipe, 0, f.menu.inputs(), f.menu.backpack());
        h.assertTrue(plan != null, "tag alternatives fill each whole cell with a compatible stack");
        h.assertTrue(plan.inputs().get(0).is(Items.OAK_LOG) && plan.inputs().get(0).getCount() == 1, "preserve existing matching material");
        h.assertTrue(plan.inputs().get(80).is(Items.BIRCH_LOG) && plan.inputs().get(80).getCount() == 1, "later cell uses next available tag alternative");
        h.assertValueEqual(plan.inputs().get(40).getCount(), 1, "other material target is untouched");
        h.assertValueEqual(inv.getStackInSlot(0).getCount(), 1, "planning never mutates original inputs");
        h.assertTrue(plan.backpack().stream().allMatch(ItemStack::isEmpty), "only six missing logs consumed"); h.succeed();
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
        h.assertTrue(WorkbenchTransactions.plan(recipe, 0, f.menu.inputs(), f.menu.backpack()) != null, "different tag alternatives can fill separate single-item cells"); h.succeed();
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
        try { new RitualWorkbenchRecipe(recipe.ritual(), 0, 0, recipe.materials(),
                List.of(new RitualWorkbenchRecipe.Cell(0, 0, 2), new RitualWorkbenchRecipe.Cell(40, 1, 1)), recipe.output()); }
        catch (IllegalArgumentException expected) { rejected = true; }
        h.assertTrue(rejected, "stacked recipe cells rejected"); rejected = false;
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
