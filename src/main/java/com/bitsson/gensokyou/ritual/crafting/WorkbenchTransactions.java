package com.bitsson.gensokyou.ritual.crafting;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Plans on stack copies. Callers commit once, on the server thread, after all validation. */
public final class WorkbenchTransactions {
    public record FillPlan(List<ItemStack> inputs, List<ItemStack> backpack, List<ItemStack> overflow) {}

    public static int missing(RitualWorkbenchRecipe recipe, int material, List<ItemStack> inputs) {
        int count = 0;
        for (var cell : recipe.cells(material)) {
            ItemStack stack = inputs.get(cell.slot());
            count += Math.max(0, cell.count() - (recipe.ingredient(cell).test(stack) ? stack.getCount() : 0));
        }
        return count;
    }

    public static int held(Ingredient ingredient, List<ItemStack> backpack) {
        return backpack.stream().filter(ingredient).mapToInt(ItemStack::getCount).sum();
    }

    public static FillPlan plan(RitualWorkbenchRecipe recipe, int material,
                                List<ItemStack> inputs, List<ItemStack> backpack) {
        if (material < 0 || material >= recipe.materials().size() || inputs.size() != 81 || backpack.size() != 36)
            return null;
        int missing = missing(recipe, material, inputs);
        Ingredient ingredient = recipe.materials().get(material);
        if (missing == 0 || held(ingredient, backpack) < missing) return null;
        var nextInputs = copy(inputs);
        var nextBackpack = copy(backpack);
        var conflicts = new ArrayList<ItemStack>();
        // Reserve compatible additions to existing matching stacks before assigning empty cells.
        var empty = new ArrayList<RitualWorkbenchRecipe.Cell>();
        for (var cell : recipe.cells(material)) {
                ItemStack target = nextInputs.get(cell.slot());
                boolean matches = ingredient.test(target);
                if (!matches) { empty.add(cell); continue; }
                int need = Math.max(0, cell.count() - (matches ? target.getCount() : 0));
                if (need == 0) continue;
                ItemStack variant = target;
                if (variant.isEmpty() || variant.getMaxStackSize() < cell.count()) return null;
                int remaining = need;
                for (ItemStack source : nextBackpack) {
                    if (!source.isEmpty() && ItemStack.isSameItemSameComponents(source, variant)) {
                        int take = Math.min(remaining, source.getCount());
                        source.shrink(take); remaining -= take;
                        if (remaining == 0) break;
                    }
                }
                if (remaining != 0) return null;
                nextInputs.set(cell.slot(), variant.copyWithCount(target.getCount() + need));
        }
        // A tag can contain several unmergeable items. Assign complete cells to
        // variants before consuming: a greedy first-item choice can strand an
        // otherwise satisfiable larger cell (e.g. needs 3+4, backpack has 4+3).
        var variants = new ArrayList<ItemStack>(); var amounts = new ArrayList<Integer>();
        for (ItemStack source : nextBackpack) {
            if (source.isEmpty() || !ingredient.test(source)) continue;
            int variant = -1;
            for (int n = 0; n < variants.size(); n++)
                if (ItemStack.isSameItemSameComponents(source, variants.get(n))) { variant = n; break; }
            if (variant < 0) { variants.add(source.copy()); amounts.add(source.getCount()); }
            else amounts.set(variant, amounts.get(variant) + source.getCount());
        }
        empty.sort(Comparator.comparingInt(RitualWorkbenchRecipe.Cell::count).reversed()
                .thenComparingInt(RitualWorkbenchRecipe.Cell::slot));
        int[] assignment = new int[empty.size()], available = amounts.stream().mapToInt(Integer::intValue).toArray();
        if (!assign(empty, variants, available, assignment, 0, new HashSet<>())) return null;
        var chosen = new java.util.HashMap<Integer, ItemStack>();
        for (int n = 0; n < empty.size(); n++) chosen.put(empty.get(n).slot(), variants.get(assignment[n]));
        for (var cell : recipe.cells(material)) {
            ItemStack variant = chosen.get(cell.slot());
            if (variant == null) continue;
            ItemStack conflict = nextInputs.get(cell.slot());
            if (!conflict.isEmpty()) conflicts.add(conflict.copy());
            int remaining = cell.count();
            for (ItemStack source : nextBackpack) {
                if (ItemStack.isSameItemSameComponents(source, variant)) {
                    int take = Math.min(remaining, source.getCount()); source.shrink(take); remaining -= take;
                    if (remaining == 0) break;
                }
            }
            nextInputs.set(cell.slot(), variant.copyWithCount(cell.count()));
        }
        var overflow = new ArrayList<ItemStack>();
        for (ItemStack conflict : conflicts) {
            insert(nextBackpack, conflict);
            if (!conflict.isEmpty()) overflow.add(conflict);
        }
        return new FillPlan(List.copyOf(nextInputs), List.copyOf(nextBackpack), List.copyOf(overflow));
    }

    private static boolean assign(List<RitualWorkbenchRecipe.Cell> cells, List<ItemStack> variants,
                                  int[] available, int[] assignment, int index, Set<String> failed) {
        if (index == cells.size()) return true;
        int need = cells.get(index).count();
        String state = index + ":" + Arrays.toString(available);
        if (failed.contains(state)) return false;
        var tried = new HashSet<String>();
        for (int n = 0; n < available.length; n++) {
            int maximum = variants.get(n).getMaxStackSize();
            if (available[n] < need || maximum < need || !tried.add(available[n] + "/" + maximum)) continue;
            available[n] -= need; assignment[index] = n;
            if (assign(cells, variants, available, assignment, index + 1, failed)) return true;
            available[n] += need;
        }
        failed.add(state); return false;
    }

    private static void insert(List<ItemStack> backpack, ItemStack stack) {
        for (ItemStack target : backpack) {
            if (ItemStack.isSameItemSameComponents(stack, target)) {
                int amount = Math.min(stack.getCount(), Math.max(0, target.getMaxStackSize() - target.getCount()));
                target.grow(amount); stack.shrink(amount);
                if (stack.isEmpty()) return;
            }
        }
        for (int n = 0; n < backpack.size() && !stack.isEmpty(); n++) {
            if (backpack.get(n).isEmpty()) {
                int amount = Math.min(stack.getCount(), stack.getMaxStackSize());
                backpack.set(n, stack.copyWithCount(amount)); stack.shrink(amount);
            }
        }
    }

    public static List<ItemStack> copy(List<ItemStack> stacks) {
        var copy = new ArrayList<ItemStack>(stacks.size());
        for (ItemStack stack : stacks) copy.add(stack.copy());
        return copy;
    }
    private WorkbenchTransactions() {}
}
