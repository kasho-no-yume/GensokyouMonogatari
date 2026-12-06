package com.bitsson.gensokyou.client.book;

import com.bitsson.gensokyou.client.screen.RitualCraftingWorkbenchScreen;
import com.bitsson.gensokyou.ritual.crafting.RitualWorkbenchRecipe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.IVariable;

import java.util.ArrayList;
import java.util.function.UnaryOperator;

/** Looks up the synchronized server recipe, including counts and component-aware alternatives. */
public final class RitualWorkbenchComponent implements ICustomComponent {
    private ResourceLocation recipeId;
    @Override public void onVariablesAvailable(UnaryOperator<IVariable> lookup, HolderLookup.Provider registries) {
        recipeId = ResourceLocation.tryParse(lookup.apply(IVariable.wrap("#recipe#", registries)).asString(""));
    }
    @Override public void build(int x, int y, int pageNum) {}
    @Override public void render(GuiGraphics graphics, IComponentRenderContext context, float partialTicks, int mouseX, int mouseY) {
        var mc = Minecraft.getInstance();
        var holder = mc.level == null || recipeId == null ? null : mc.level.getRecipeManager().byKey(recipeId).orElse(null);
        if (holder == null || !(holder.value() instanceof RitualWorkbenchRecipe recipe)) return;
        graphics.drawString(mc.font, Component.translatable("gui.gensokyou.ritual_workbench.tier", recipe.tier()), 0, 0, 0xFF49394F, false);
        float scale = .65f;
        graphics.pose().pushPose(); graphics.pose().translate(4, 14, 0); graphics.pose().scale(scale, scale, 1);
        for (int n = 0; n < 81; n++) {
            int x = n % 9 * 18, y = n / 9 * 18;
            graphics.fill(x, y, x + 18, y + 18, 0xFFCFBCCF); graphics.fill(x + 1, y + 1, x + 17, y + 17, 0xFFEFE6EF);
        }
        for (var cell : recipe.cells()) {
            var alternatives = recipe.displayStacks(cell);
            if (alternatives.isEmpty()) continue;
            ItemStack item = alternatives.get((context.getTicksInBook() / 30) % alternatives.size());
            int x = cell.slot() % 9 * 18 + 1, y = cell.slot() / 9 * 18 + 1;
            graphics.renderItem(item, x, y); graphics.renderItemDecorations(mc.font, item, x, y, String.valueOf(cell.count()));
            if (context.isAreaHovered(mouseX, mouseY, 4 + (int) (x * scale), 14 + (int) (y * scale), 11, 11)) {
                var lines = new ArrayList<Component>();
                for (ItemStack alternative : alternatives) lines.add(alternative.getHoverName());
                lines.add(Component.translatable("gui.gensokyou.ritual_workbench.cell_count", cell.count()));
                context.setHoverTooltipComponents(lines);
            }
        }
        graphics.pose().popPose();
        context.renderItemStack(graphics, 48, 124, mouseX, mouseY, recipe.output());
        graphics.drawWordWrap(mc.font, RitualCraftingWorkbenchScreen.gateName(recipe.gate()), 0, 145, 116, 0xFF897A8C);
    }
}
