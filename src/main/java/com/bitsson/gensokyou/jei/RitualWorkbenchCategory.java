package com.bitsson.gensokyou.jei;

import com.bitsson.gensokyou.client.screen.RitualCraftingWorkbenchScreen;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.ritual.crafting.RitualWorkbenchRecipe;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

final class RitualWorkbenchCategory implements IRecipeCategory<RitualWorkbenchRecipe> {
    static final RecipeType<RitualWorkbenchRecipe> TYPE = RecipeType.create("gensokyou", "ritual_workbench", RitualWorkbenchRecipe.class);
    private final IDrawable icon, slot;
    RitualWorkbenchCategory(IGuiHelper helper) {
        icon = helper.createDrawableIngredient(VanillaTypes.ITEM_STACK, new ItemStack(ModItems.RITUAL_CRAFTING_WORKBENCH.get()));
        slot = helper.getSlotDrawable();
    }
    @Override public RecipeType<RitualWorkbenchRecipe> getRecipeType() { return TYPE; }
    @Override public Component getTitle() { return Component.translatable("block.gensokyou.ritual_crafting_workbench"); }
    @Override public IDrawable getIcon() { return icon; }
    @Override public int getWidth() { return 228; }
    @Override public int getHeight() { return 191; }
    @Override public void setRecipe(IRecipeLayoutBuilder builder, RitualWorkbenchRecipe recipe, IFocusGroup focuses) {
        for (var cell : recipe.cells())
            builder.addSlot(RecipeIngredientRole.INPUT, 1 + cell.slot() % 9 * 18, 1 + cell.slot() / 9 * 18)
                    .setSlotName("cell_" + cell.slot()).addItemStacks(recipe.displayStacks(cell));
        builder.addSlot(RecipeIngredientRole.OUTPUT, 195, 74).setSlotName("result")
                .setBackground(slot, -1, -1).addItemStack(recipe.output());
    }
    @Override public void draw(RitualWorkbenchRecipe recipe, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
        for (int n = 0; n < 81; n++) slot.draw(graphics, n % 9 * 18, n / 9 * 18);
        var font = Minecraft.getInstance().font;
        graphics.drawString(font, "→", 173, 78, 0xFF885276, false);
        graphics.drawString(font, RitualCraftingWorkbenchScreen.ritualName(recipe), 1, 167, 0xFF49394F, false);
        graphics.drawString(font, Component.translatable("gui.gensokyou.ritual_workbench.tier", recipe.tier()), 175, 99, 0xFF897A8C, false);
        graphics.drawString(font, RitualCraftingWorkbenchScreen.gateName(recipe.gate()), 1, 179, 0xFF897A8C, false);
    }
}
