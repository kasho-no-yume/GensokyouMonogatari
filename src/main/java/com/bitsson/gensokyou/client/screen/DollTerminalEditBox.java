package com.bitsson.gensokyou.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** Native editing and clipboard behavior with desktop-sized text and physical hit bounds. */
final class DollTerminalEditBox extends EditBox {
    private final float textScale;

    DollTerminalEditBox(Font font, int x, int y, int width, int height, Component title, float textScale) {
        super(font, x, y, width, height, title);
        this.textScale = textScale;
    }

    @Override
    public int getInnerWidth() {
        return Math.max(1, (int) (super.getInnerWidth() / textScale));
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        super.onClick(getX() + (mouseX - getX()) / textScale, mouseY);
    }

    @Override
    public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.pose().pushPose();
        graphics.pose().translate(getX(), getY(), 0);
        graphics.pose().scale(textScale, textScale, 1);
        graphics.pose().translate(-getX(), -getY(), 0);
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
        graphics.pose().popPose();
    }
}
