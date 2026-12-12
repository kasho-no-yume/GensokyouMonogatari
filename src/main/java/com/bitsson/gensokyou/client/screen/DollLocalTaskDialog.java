package com.bitsson.gensokyou.client.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/** Scrollable local rehearsal records and core directory. */
public final class DollLocalTaskDialog extends Screen {
    private final Screen parent;
    private List<String> text;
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
        for (String line : text) lines.addAll(font.split(Component.literal(line), panelWidth - 44));
        addRenderableWidget(Button.builder(Component.translatable("gui.gensokyou.doll_terminal.close"), button -> onClose())
                .bounds(left + panelWidth - 88, top + panelHeight - 30, 72, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xfff7f0df);
        graphics.renderOutline(left, top, panelWidth, panelHeight, 0xffbb9453);
        graphics.fill(left+1, top+1, left+panelWidth-1, top+29, 0xffebdfc7);
        graphics.drawString(font, title.copy().withStyle(net.minecraft.ChatFormatting.BOLD), left + 16, top + 11, 0xff503c29, false);
        int viewport = Math.max(1, panelHeight - 76);
        int rowHeight = font.lineHeight + 7;
        int content = lines.size() * rowHeight;
        int max = Math.max(0, content - viewport);
        scroll = Math.clamp(scroll, 0, max);
        graphics.enableScissor(left + 12, top + 36, left + panelWidth - 12, top + panelHeight - 40);
        for (int index = scroll / rowHeight; index < lines.size(); index++) {
            int y = top + 36 + index * rowHeight - scroll;
            if (y >= top + 36 + viewport) break;
            if (index % 2 == 0) graphics.fill(left+12, y, left+panelWidth-20, y+rowHeight, 0xfffffaef);
            graphics.drawString(font, lines.get(index), left + 17, y+4, 0xff59432d, false);
        }
        graphics.disableScissor();
        if (max > 0) {
            int thumb = Math.max(10, viewport * viewport / content);
            int y = top + 36 + (viewport - thumb) * scroll / max;
            graphics.fill(left+panelWidth-15, top+36, left+panelWidth-12, top+36+viewport, 0xffebe0ca);
            graphics.fill(left+panelWidth-15, y, left+panelWidth-12, y+thumb, 0xffa18457);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        scroll = Math.max(0, scroll - (int) (dy * (font.lineHeight + 7) * 2));
        return true;
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public boolean isPauseScreen() { return false; }
    @Override public void tick() { if (parent instanceof DollEditorScreen terminal) terminal.tick(); }
    public void receive(com.bitsson.gensokyou.network.DollWorkshopStatePayload payload) {
        if (parent instanceof DollEditorScreen terminal) terminal.receive(payload);
    }
    void text(List<String> text) {
        this.text = List.copyOf(text); lines.clear();
        for (String line : text) lines.addAll(font.split(Component.literal(line), panelWidth - 44));
    }
}
