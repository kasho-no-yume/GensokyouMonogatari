package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DollCraftingTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.ensureStarted();
    }

    @Test
    void trimmedTwoByOneRecipeMatchesAtOffset() {
        // Same 2x1 shape as a horizontal two-plank recipe; the actual vanilla stick recipe is 1x2.
        ShapedRecipe recipe = recipe(Map.of('#', Ingredient.of(Items.OAK_PLANKS)),
                new ItemStack(Items.STICK, 4), "##");
        List<ItemStack> grid = emptyGrid();
        grid.set(4, new ItemStack(Items.OAK_PLANKS));
        grid.set(5, new ItemStack(Items.OAK_PLANKS));

        CraftingInput input = DollCrafting.positionedInput(grid);
        CraftingInput vanillaInput = CraftingInput.of(3, 3, grid);

        assertEquals(2, input.width());
        assertEquals(1, input.height());
        assertEquals(2, input.size());
        assertEquals(2, vanillaInput.width(), "CraftingInput.of 会裁掉全空边缘列");
        assertEquals(1, vanillaInput.height());
        assertEquals(2, vanillaInput.size());
        assertTrue(recipe.matches(input, null));
        assertTrue(recipe.matches(vanillaInput, null));
        assertEquals(input.size(), recipe.getRemainingItems(input).size());
    }

    @Test
    void vanillaStickRecipeShapeMatchesTrimmedInput() {
        // Unit bootstrap does not load datapack tags; test the vanilla shape with explicit planks.
        ShapedRecipe recipe = recipe(Map.of('#', Ingredient.of(Items.OAK_PLANKS, Items.BIRCH_PLANKS)),
                new ItemStack(Items.STICK, 4), "#", "#");
        List<ItemStack> grid = emptyGrid();
        grid.set(1, new ItemStack(Items.BIRCH_PLANKS));
        grid.set(4, new ItemStack(Items.OAK_PLANKS));

        CraftingInput input = DollCrafting.positionedInput(grid);

        assertEquals(1, input.width());
        assertEquals(2, input.height());
        assertEquals(2, input.size());
        assertTrue(recipe.matches(input, null));
        assertEquals(input.size(), recipe.getRemainingItems(input).size());
    }

    @Test
    void cakeCraftingInputKeepsAllNineSlotsAndReturnsThreeBuckets() {
        // Mirrors data/minecraft/recipe/cake.json: AAA / BEB / CCC.
        ShapedRecipe recipe = recipe(Map.of(
                        'A', Ingredient.of(Items.MILK_BUCKET),
                        'B', Ingredient.of(Items.SUGAR),
                        'E', Ingredient.of(Items.EGG),
                        'C', Ingredient.of(Items.WHEAT)),
                new ItemStack(Items.CAKE), "AAA", "BEB", "CCC");
        List<ItemStack> grid = List.of(
                new ItemStack(Items.MILK_BUCKET), new ItemStack(Items.MILK_BUCKET),
                new ItemStack(Items.MILK_BUCKET), new ItemStack(Items.SUGAR),
                new ItemStack(Items.EGG), new ItemStack(Items.SUGAR),
                new ItemStack(Items.WHEAT), new ItemStack(Items.WHEAT),
                new ItemStack(Items.WHEAT));

        CraftingInput input = DollCrafting.positionedInput(grid);
        List<ItemStack> remainders = recipe.getRemainingItems(input);

        assertEquals(3, input.width());
        assertEquals(3, input.height());
        assertEquals(9, input.size());
        assertTrue(recipe.matches(input, null));
        assertEquals(input.size(), remainders.size());
        assertEquals(3, remainders.stream().filter(stack -> stack.is(Items.BUCKET)).count());
    }

    private static ShapedRecipe recipe(Map<Character, Ingredient> key, ItemStack result,
                                       String... pattern) {
        return new ShapedRecipe("", CraftingBookCategory.MISC,
                ShapedRecipePattern.of(key, pattern), result);
    }

    private static List<ItemStack> emptyGrid() {
        return new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
    }
}
