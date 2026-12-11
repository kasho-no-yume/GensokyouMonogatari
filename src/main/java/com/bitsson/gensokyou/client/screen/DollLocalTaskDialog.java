package com.bitsson.gensokyou.client.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/** Scrollable local rehearsal records and core directory. */
final class DollLocalTaskDialog extends Screen {
    private final Screen parent;
    private final List<String> text;
    private final List<FormattedCharSequence> lines = new ArrayList<>();
    private int left, top, panelWidth, panelHeight, scroll;

    DollLocalTaskDialog(Screen parent, String title, List<String> text) {
        super(Component.literal(title));
        this.parent = parent;
        this.text = List.copyOf(text);
    }

    @Override
    protected void init() {
        panelWidth = Math.min(440, width - 20);
        panelHeight = Math.min(340, height - 20);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        lines.clear();
        for (String line : text) {
            lines.addAll(font.split(Component.literal(line), panelWidth - 32));
            lines.add(FormattedCharSequence.EMPTY);
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.gensokyou.doll_terminal.close"), button -> onClose())
                .bounds(left + panelWidth - 88, top + panelHeight - 30, 72, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xfff7f0df);
        graphics.renderOutline(left, top, panelWidth, panelHeight, 0xffbb9453);
        graphics.drawString(font, title, left + 16, top + 14, 0xff503c29, false);
        int viewport = Math.max(1, panelHeight - 76);
        scroll = Math.clamp(scroll, 0, Math.max(0, lines.size() * 11 - viewport));
        graphics.enableScissor(left + 12, top + 36, left + panelWidth - 12, top + panelHeight - 40);
        for (int index = 0; index < lines.size(); index++)
            graphics.drawString(font, lines.get(index), left + 16, top + 36 + index * 11 - scroll, 0xff8b765a, false);
        graphics.disableScissor();
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        scroll = Math.max(0, scroll - (int) (dy * 22));
        return true;
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public boolean isPauseScreen() { return false; }
}
