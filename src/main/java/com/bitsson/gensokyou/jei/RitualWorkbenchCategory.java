package com.bitsson.gensokyou.jei;

import com.bitsson.gensokyou.client.screen.RitualCraftingWorkbenchScreen;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.ritual.crafting.RitualWorkbenchRecipe;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

final class RitualWorkbenchCategory implements IRecipeCategory<RitualWorkbenchRecipe> {
    static final RecipeType<RitualWorkbenchRecipe> TYPE = RecipeType.create("gensokyou", "ritual_workbench", RitualWorkbenchRecipe.class);
    // 126px leaves room for JEI's header and recipe border at its minimum GUI height.
    private static final int CELL_SIZE = 14, ITEM_SIZE = CELL_SIZE - 2;
    private static final int GRID_SIZE = 9 * CELL_SIZE;
    private static final int WIDTH = 180;
    private static final int INFO_X = GRID_SIZE + 6, INFO_WIDTH = WIDTH - INFO_X;
    private static final int OUTPUT_X = WIDTH - 19, OUTPUT_Y = (GRID_SIZE - 16) / 2;
    private final IDrawable icon, slot, arrow;
    private final IIngredientRenderer<ItemStack> inputRenderer;

    RitualWorkbenchCategory(IGuiHelper helper, IIngredientRenderer<ItemStack> itemRenderer) {
        icon = helper.createDrawableIngredient(VanillaTypes.ITEM_STACK, new ItemStack(ModItems.RITUAL_CRAFTING_WORKBENCH.get()));
        slot = helper.getSlotDrawable();
        arrow = helper.getRecipeArrow();
        inputRenderer = new CompactItemRenderer(itemRenderer);
    }
    @Override public RecipeType<RitualWorkbenchRecipe> getRecipeType() { return TYPE; }
    @Override public Component getTitle() { return Component.translatable("block.gensokyou.ritual_crafting_workbench"); }
    @Override public IDrawable getIcon() { return icon; }
    @Override public int getWidth() { return WIDTH; }
    @Override public int getHeight() { return GRID_SIZE; }
    @Override public void setRecipe(IRecipeLayoutBuilder builder, RitualWorkbenchRecipe recipe, IFocusGroup focuses) {
        for (var cell : recipe.cells())
            builder.addSlot(RecipeIngredientRole.INPUT, 1 + cell.slot() % 9 * CELL_SIZE, 1 + cell.slot() / 9 * CELL_SIZE)
                    .setCustomRenderer(VanillaTypes.ITEM_STACK, inputRenderer)
                    .setSlotName("cell_" + cell.slot()).addItemStacks(recipe.displayStacks(cell));
        builder.addSlot(RecipeIngredientRole.OUTPUT, OUTPUT_X, OUTPUT_Y).setSlotName("result")
                .setBackground(slot, -1, -1).addItemStack(recipe.output());
    }
    @Override public void draw(RitualWorkbenchRecipe recipe, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
        graphics.pose().pushPose();
        float gridScale = CELL_SIZE / (float) slot.getWidth();
        graphics.pose().scale(gridScale, gridScale, 1.0F);
        for (int n = 0; n < 81; n++) slot.draw(graphics, n % 9 * slot.getWidth(), n / 9 * slot.getHeight());
        graphics.pose().popPose();
        var font = Minecraft.getInstance().font;
        arrow.draw(graphics, GRID_SIZE + 4, OUTPUT_Y);
        drawInfo(graphics, font, RitualCraftingWorkbenchScreen.ritualName(recipe), 4, 32, 0xFF49394F);
        drawInfo(graphics, font, Component.translatable("gui.gensokyou.ritual_workbench.tier", recipe.tier()), 40, 12, 0xFF897A8C);
        drawInfo(graphics, font, RitualCraftingWorkbenchScreen.gateName(recipe.gate()), 86, 36, 0xFF897A8C);
    }

    private static void drawInfo(GuiGraphics graphics, Font font, Component text, int y, int height, int color) {
        float scale = 1.0F;
        var lines = font.split(text, INFO_WIDTH);
        while (lines.size() * font.lineHeight * scale > height) {
            scale *= 0.9F;
            lines = font.split(text, (int) (INFO_WIDTH / scale));
        }
        graphics.pose().pushPose();
        graphics.pose().translate(INFO_X, y, 0);
        graphics.pose().scale(scale, scale, 1.0F);
        for (int i = 0; i < lines.size(); i++) graphics.drawString(font, lines.get(i), 0, i * font.lineHeight, color, false);
        graphics.pose().popPose();
    }

    /** Keep JEI's ingredient tooltips and hitboxes aligned with the compact grid. */
    private record CompactItemRenderer(IIngredientRenderer<ItemStack> delegate) implements IIngredientRenderer<ItemStack> {
        @Override public int getWidth() { return ITEM_SIZE; }
        @Override public int getHeight() { return ITEM_SIZE; }

        @Override public void render(GuiGraphics graphics, ItemStack stack) {
            graphics.pose().pushPose();
            graphics.pose().scale(ITEM_SIZE / (float) delegate.getWidth(), ITEM_SIZE / (float) delegate.getHeight(), 1.0F);
            delegate.render(graphics, stack);
            graphics.pose().popPose();
        }

        @Override public List<Component> getTooltip(ItemStack stack, TooltipFlag flag) {
            return delegate.getTooltip(stack, flag);
        }

        @Override public void getTooltip(ITooltipBuilder tooltip, ItemStack stack, TooltipFlag flag) {
            delegate.getTooltip(tooltip, stack, flag);
        }

        @Override public Font getFontRenderer(Minecraft minecraft, ItemStack stack) {
            return delegate.getFontRenderer(minecraft, stack);
        }
    }
}
