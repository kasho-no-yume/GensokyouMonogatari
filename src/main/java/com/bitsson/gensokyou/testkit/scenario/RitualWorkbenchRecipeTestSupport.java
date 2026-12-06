package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.ritual.crafting.RitualWorkbenchRecipe;
import com.bitsson.gensokyou.ritual.crafting.WorkbenchInventory;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Common assertions for survival acquisition recipes owned by the ritual workbench. */
final class RitualWorkbenchRecipeTestSupport {
    static RitualWorkbenchRecipe recipe(GameTestHelper test, Level level, ModelRitualLayout layout) {
        var holder = level.getRecipeManager().byKey(layout.id()).orElseThrow();
        test.assertTrue(holder.value() instanceof RitualWorkbenchRecipe, "layout has its dedicated ordered workbench recipe");
        var recipe = (RitualWorkbenchRecipe) holder.value();
        test.assertValueEqual(recipe.ritual(), layout.pattern(), "recipe keeps the ritual identity");
        test.assertValueEqual(recipe.tier(), layout.level(), "recipe keeps the tier identity");
        test.assertTrue(ItemStack.isSameItemSameComponents(recipe.output(), layout.coreStack()), "recipe outputs the matching fresh layout core");
        test.assertValueEqual(recipe.getIngredients().size(), RitualWorkbenchRecipe.INPUTS, "JEI-facing ingredient layout spans 9×9");
        return recipe;
    }

    static WorkbenchInventory filled(RitualWorkbenchRecipe recipe) {
        var input = new WorkbenchInventory();
        for (var cell : recipe.cells())
            input.setStackInSlot(cell.slot(), recipe.ingredient(cell).getItems()[0].copyWithCount(cell.count()));
        return input;
    }

    static int coreSlot(WorkbenchInventory input) {
        for (int slot = 0; slot < RitualWorkbenchRecipe.INPUTS; slot++)
            if (input.getStackInSlot(slot).getItem() instanceof ModelRitualCoreItem) return slot;
        return -1;
    }

    private RitualWorkbenchRecipeTestSupport() {}
}
