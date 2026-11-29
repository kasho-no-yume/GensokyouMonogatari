package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.menu.ChinkonMirrorSampleMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Small read-only preview window for the mirror's current offering. */
public class ChinkonMirrorSampleScreen extends AbstractContainerScreen<ChinkonMirrorSampleMenu> {
    private static final int PANEL_WIDTH = 176;
    private static final int PANEL_HEIGHT = 166;

    public ChinkonMirrorSampleScreen(ChinkonMirrorSampleMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = PANEL_WIDTH;
        imageHeight = PANEL_HEIGHT;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.fill(leftPos, topPos, leftPos + PANEL_WIDTH, topPos + PANEL_HEIGHT, 0xFF5C4032);
        graphics.fill(leftPos + 2, topPos + 2, leftPos + PANEL_WIDTH - 2,
                topPos + PANEL_HEIGHT - 2, 0xFFE7D6B6);
        graphics.fill(leftPos + 4, topPos + 4, leftPos + PANEL_WIDTH - 4,
                topPos + 6, 0xFF9A7652);
        graphics.fill(leftPos + 73, topPos + 28, leftPos + 103, topPos + 58, 0xFF9A7652);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, 8, titleLabelY, 0xFF4A3320, false);
        Component offeringLabel = Component.translatable("gui.gensokyou.chinkon_mirror_sample.offering");
        graphics.drawString(font, offeringLabel, (imageWidth - font.width(offeringLabel)) / 2,
                18, 0xFF6B5334, false);
        graphics.drawString(font, playerInventoryTitle, 8, inventoryLabelY, 0xFF6B5334, false);
    }
}
