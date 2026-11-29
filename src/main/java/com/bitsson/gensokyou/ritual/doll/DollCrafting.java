package com.bitsson.gensokyou.ritual.doll;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/** Atomic batch crafting against the first nine slots of a doll's inventory. */
public final class DollCrafting {
    private static final int GRID_SIZE = 9;
    private static final int MAX_BATCH = 256;
    private static final int MAX_SEARCH_NODES = 20_000;

    private DollCrafting() {}

    /**
     * Crafts the requested recipe using items from the 3x3 bag. Nothing is written to the bag
     * unless every craft, result and container remainder fits.
     */
    public static String craft(ServerLevel level, SimpleContainer bag, ResourceLocation recipeId, int times) {
        if (level == null || bag == null || recipeId == null) return "制作参数无效";
        if (times < 1 || times > MAX_BATCH) return "制作次数必须在 1 到 " + MAX_BATCH + " 之间";
        if (bag.getContainerSize() < GRID_SIZE) return "人形背包不足九格";

        RecipeHolder<?> holder = level.getRecipeManager().byKey(recipeId).orElse(null);
        if (holder == null) return "找不到配方：" + recipeId;
        if (!(holder.value() instanceof CraftingRecipe recipe)) {
            return "指定配方不是工作台配方：" + recipeId;
        }
        if (!(recipe instanceof ShapedRecipe) && !(recipe instanceof ShapelessRecipe)) {
            return "暂不支持此类特殊工作台配方：" + recipeId;
        }

        ItemStack[] staged = snapshot(bag);
        SearchBudget budget = new SearchBudget();
        try {
            for (int batch = 1; batch <= times; batch++) {
                Match match = findMatch(recipe, staged, level, budget);
                if (match == null) {
                    if (budget.exhausted) return "第 " + batch + " 次制作：原料匹配搜索超出上限";
                    return "第 " + batch + " 次制作：九格背包中没有足够的配方原料";
                }

                ItemStack result = recipe.assemble(match.input, level.registryAccess());
                if (result.isEmpty()) return "第 " + batch + " 次制作：配方没有生成产物";
                if (!result.isItemEnabled(level.enabledFeatures())) {
                    return "第 " + batch + " 次制作：配方产物当前未启用";
                }

                ItemStack[] next = copy(staged);
                for (int gridSlot = 0; gridSlot < GRID_SIZE; gridSlot++) {
                    int sourceSlot = match.sourceByGrid[gridSlot];
                    if (sourceSlot < 0) continue;
                    next[sourceSlot].shrink(1);
                    if (next[sourceSlot].isEmpty()) next[sourceSlot] = ItemStack.EMPTY;
                }

                if (!insert(next, bag, result)) {
                    return "第 " + batch + " 次制作：产物无法放入九格背包";
                }

                List<ItemStack> remainders = recipe.getRemainingItems(match.input);
                if (remainders.size() != match.input.size()) {
                    return "第 " + batch + " 次制作：配方返回了无效的容器返还列表";
                }
                for (ItemStack remainder : remainders) {
                    if (!remainder.isEmpty() && !insert(next, bag, remainder)) {
                        return "第 " + batch + " 次制作：容器返还物无法放入九格背包";
                    }
                }
                staged = next;
            }
        } catch (RuntimeException exception) {
            return "制作配方时发生错误，背包未修改：" + recipeId;
        }

        for (int slot = 0; slot < GRID_SIZE; slot++) {
            if (!ItemStack.matches(bag.getItem(slot), staged[slot])) {
                bag.setItem(slot, staged[slot].copy());
            }
        }
        bag.setChanged();
        return "";
    }

    private static Match findMatch(CraftingRecipe recipe, ItemStack[] inventory, ServerLevel level,
                                   SearchBudget budget) {
        if (recipe instanceof ShapedRecipe shaped) {
            int width = shaped.getWidth();
            int height = shaped.getHeight();
            List<Ingredient> ingredients = shaped.getIngredients();
            if (width < 1 || height < 1 || width > 3 || height > 3
                    || ingredients.size() != width * height) return null;

            for (int yOffset = 0; yOffset <= 3 - height; yOffset++) {
                for (int xOffset = 0; xOffset <= 3 - width; xOffset++) {
                    for (int mirrored = 0; mirrored < 2; mirrored++) {
                        List<Cell> cells = new ArrayList<>();
                        for (int y = 0; y < height; y++) {
                            for (int x = 0; x < width; x++) {
                                int patternX = mirrored == 0 ? x : width - 1 - x;
                                Ingredient ingredient = ingredients.get(y * width + patternX);
                                if (!ingredient.isEmpty()) {
                                    int gridSlot = (y + yOffset) * 3 + x + xOffset;
                                    cells.add(new Cell(ingredient, gridSlot,
                                            candidateCount(ingredient, inventory)));
                                }
                            }
                        }
                        if (cells.isEmpty()) continue;
                        Match match = assign(cells, recipe, inventory, level, budget);
                        if (match != null) return match;
                        if (budget.exhausted) return null;
                    }
                }
            }
            return null;
        }

        ShapelessRecipe shapeless = (ShapelessRecipe) recipe;
        List<Ingredient> ingredients = shapeless.getIngredients();
        if (ingredients.isEmpty() || ingredients.size() > GRID_SIZE) return null;
        List<Cell> cells = new ArrayList<>(ingredients.size());
        for (int i = 0; i < ingredients.size(); i++) {
            Ingredient ingredient = ingredients.get(i);
            if (ingredient.isEmpty()) return null;
            cells.add(new Cell(ingredient, i, candidateCount(ingredient, inventory)));
        }
        return assign(cells, recipe, inventory, level, budget);
    }

    private static Match assign(List<Cell> cells, CraftingRecipe recipe, ItemStack[] inventory,
                                ServerLevel level, SearchBudget budget) {
        cells.sort(Comparator.comparingInt(Cell::candidateCount));
        ItemStack[] grid = new ItemStack[GRID_SIZE];
        Arrays.fill(grid, ItemStack.EMPTY);
        int[] sourceByGrid = new int[GRID_SIZE];
        Arrays.fill(sourceByGrid, -1);
        int[] usedFromSource = new int[GRID_SIZE];
        Match[] found = new Match[1];
        assignNext(0, cells, recipe, inventory, level, budget, grid, sourceByGrid,
                usedFromSource, found);
        return found[0];
    }

    private static boolean assignNext(int index, List<Cell> cells, CraftingRecipe recipe,
                                      ItemStack[] inventory, ServerLevel level, SearchBudget budget,
                                      ItemStack[] grid, int[] sourceByGrid, int[] usedFromSource,
                                      Match[] found) {
        if (++budget.nodes > MAX_SEARCH_NODES) {
            budget.exhausted = true;
            return false;
        }
        if (index == cells.size()) {
            CraftingInput input = positionedInput(Arrays.asList(grid));
            if (recipe.matches(input, level)) {
                found[0] = new Match(input, sourceByGrid.clone());
                return true;
            }
            return false;
        }

        Cell cell = cells.get(index);
        for (int source = 0; source < GRID_SIZE; source++) {
            ItemStack available = inventory[source];
            if (available.isEmpty() || available.getCount() <= usedFromSource[source]
                    || !cell.ingredient.test(available.copyWithCount(1))) continue;
            usedFromSource[source]++;
            grid[cell.gridSlot] = available.copyWithCount(1);
            sourceByGrid[cell.gridSlot] = source;
            if (assignNext(index + 1, cells, recipe, inventory, level, budget, grid,
                    sourceByGrid, usedFromSource, found)) return true;
            usedFromSource[source]--;
            grid[cell.gridSlot] = ItemStack.EMPTY;
            sourceByGrid[cell.gridSlot] = -1;
            if (budget.exhausted) return false;
        }
        return false;
    }

    static CraftingInput positionedInput(List<ItemStack> grid) {
        // Vanilla CraftingMenu uses this path: outer empty rows/columns are removed and
        // ShapedRecipePattern then sees the actual input width/height, not always 3x3.
        return CraftingInput.ofPositioned(3, 3, grid).input();
    }

    private static int candidateCount(Ingredient ingredient, ItemStack[] inventory) {
        int count = 0;
        for (ItemStack stack : inventory) {
            if (!stack.isEmpty() && ingredient.test(stack.copyWithCount(1))) count++;
        }
        return count;
    }

    private static boolean insert(ItemStack[] inventory, SimpleContainer bag, ItemStack offered) {
        ItemStack remaining = offered.copy();
        int maxStackSize = Math.min(remaining.getMaxStackSize(), bag.getMaxStackSize());
        for (int pass = 0; pass < 2 && !remaining.isEmpty(); pass++) {
            for (int slot = 0; slot < GRID_SIZE && !remaining.isEmpty(); slot++) {
                ItemStack current = inventory[slot];
                if (pass == 0) {
                    if (current.isEmpty() || !ItemStack.isSameItemSameComponents(current, remaining)
                            || current.getCount() >= maxStackSize) continue;
                    int moved = Math.min(remaining.getCount(), maxStackSize - current.getCount());
                    current.grow(moved);
                    remaining.shrink(moved);
                } else {
                    if (!current.isEmpty()) continue;
                    int moved = Math.min(remaining.getCount(), maxStackSize);
                    inventory[slot] = remaining.copyWithCount(moved);
                    remaining.shrink(moved);
                }
            }
        }
        return remaining.isEmpty();
    }

    private static ItemStack[] snapshot(SimpleContainer bag) {
        ItemStack[] slots = new ItemStack[GRID_SIZE];
        for (int i = 0; i < GRID_SIZE; i++) slots[i] = bag.getItem(i).copy();
        return slots;
    }

    private static ItemStack[] copy(ItemStack[] source) {
        ItemStack[] result = new ItemStack[GRID_SIZE];
        for (int i = 0; i < GRID_SIZE; i++) result[i] = source[i].copy();
        return result;
    }

    private record Cell(Ingredient ingredient, int gridSlot, int candidateCount) {}

    private record Match(CraftingInput input, int[] sourceByGrid) {}

    private static final class SearchBudget {
        private int nodes;
        private boolean exhausted;
    }
}
