package com.bitsson.gensokyou.client.screen;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;

/** The terminal is authored at the logical resolution of 1080p at GUI scale two. */
final class DollTerminalViewport {
    static final int WIDTH = 960, HEIGHT = 540;
    private final double pixels, left, top, guiScale, inputX, inputY;

    DollTerminalViewport(Window window) {
        pixels = Math.min(window.getWidth() / (double) WIDTH, window.getHeight() / (double) HEIGHT);
        left = (window.getWidth() - WIDTH * pixels) / 2;
        top = (window.getHeight() - HEIGHT * pixels) / 2;
        guiScale = window.getGuiScale();
        // MouseHandler normalizes using the *rounded up* GUI dimensions.
        inputX = window.getWidth() / (double) window.getGuiScaledWidth();
        inputY = window.getHeight() / (double) window.getGuiScaledHeight();
    }

    double x(double mouse) { return (mouse * inputX - left) / pixels; }
    double y(double mouse) { return (mouse * inputY - top) / pixels; }
    double dx(double delta) { return delta * inputX / pixels; }
    double dy(double delta) { return delta * inputY / pixels; }
    double mouseX(double x) { return (x * pixels + left) / inputX; }
    double mouseY(double y) { return (y * pixels + top) / inputY; }

    /** 1.21.1 GuiGraphics scissors ignore the pose, including scissors inside native EditBox. */
    final class Graphics extends GuiGraphics {
        Graphics(Minecraft client, MultiBufferSource.BufferSource buffers) {
            super(client, buffers);
            pose().translate(left / guiScale, top / guiScale, 0);
            float scale = (float) (pixels / guiScale);
            pose().scale(scale, scale, 1);
        }

        @Override public int guiWidth() { return WIDTH; }
        @Override public int guiHeight() { return HEIGHT; }

        @Override public void enableScissor(int x1, int y1, int x2, int y2) {
            super.enableScissor(screenX(x1), screenY(y1), screenX(x2), screenY(y2));
        }

        @Override public boolean containsPointInScissor(int x, int y) {
            return super.containsPointInScissor(screenX(x), screenY(y));
        }

        private int screenX(int x) { return (int) Math.round((left + x * pixels) / guiScale); }
        private int screenY(int y) { return (int) Math.round((top + y * pixels) / guiScale); }
    }
}
