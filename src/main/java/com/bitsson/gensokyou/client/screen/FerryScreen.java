package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.network.FerryPayloads;
import com.bitsson.gensokyou.ritual.ferry.SukimaDimension;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Locale;

/** A pinned origin above the scrolling, server-priced station list. */
public final class FerryScreen extends Screen {
    private static final int STEP = 32;
    private static final int GOLD = 0xFFFFDA94;
    private static final String PREFIX = "gui.gensokyou.ferry.";
    private final int visit;
    private final List<FerryPayloads.Row> rows;
    private final BlockPos source;
    private long balance;
    private boolean submitted;
    private int left, top, panelWidth, visible, scroll;

    private FerryScreen(FerryPayloads.Open payload) {
        super(Component.translatable(PREFIX + "title"));
        visit = payload.visit();
        rows = payload.rows();
        balance = payload.balance();
        source = payload.source();
    }

    public static void open(FerryPayloads.Open payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.player != null) mc.setScreen(new FerryScreen(payload));
    }

    public static void update(FerryPayloads.Balance payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof FerryScreen screen && payload.visit() == screen.visit) {
            if (payload.value() < 0) {
                screen.submitted = true;
                mc.setScreen(null);
            } else {
                screen.balance = payload.value();
                screen.children().forEach(child -> { if (child instanceof Destination button) button.updatePrice(); });
            }
        }
    }

    @Override protected void init() {
        panelWidth = Math.min(340, width - 16);
        visible = Math.max(1, Math.min(rows.size(), (height - 88) / STEP));
        left = (width - panelWidth) / 2;
        top = (height - 70 - visible * STEP) / 2;
        scroll = Mth.clamp(scroll, 0, Math.max(0, rows.size() - visible));
        addRenderableWidget(new Destination(0, top + 28));
        for (int i = 0; i < Math.min(visible, rows.size()); i++) {
            addRenderableWidget(new Destination(scroll + i + 1, top + 62 + STEP * i));
        }
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (rows.size() <= visible || vertical == 0) return false;
        scroll += vertical < 0 ? 1 : -1;
        rebuildWidgets();
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }

    private void choose(int index) {
        if (submitted) return;
        submitted = true;
        PacketDistributor.sendToServer(new FerryPayloads.Choice(visit, index));
    }

    @Override public void removed() {
        if (minecraft.getConnection() != null) choose(-1);
    }

    private static String amount(long value) { return String.format(Locale.ROOT, "%,d", value); }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(g);
        int bottom = top + 70 + STEP * visible, right = left + panelWidth;
        g.fill(left - 2, top - 2, right + 2, bottom + 2, 0xDC120D1C);
        g.renderOutline(left, top, panelWidth, bottom - top, 0xFFB58668);
        g.fillGradient(left + 1, top + 1, right - 1, bottom - 1, 0xFF302038, 0xFF19111F);
        g.drawString(font, title, left + 12, top + 10, GOLD, false);
        Component credit = Component.translatable(PREFIX + "balance", amount(balance));
        g.drawString(font, credit, right - 12 - font.width(credit), top + 10, 0xFFEAD9FC, false);
        if (rows.isEmpty()) {
            Component empty = Component.translatable(PREFIX + "empty");
            g.drawString(font, empty, (width - font.width(empty)) / 2, top + 73, 0xFFBDA6BC, false);
        } else if (rows.size() > visible) {
            int h = visible * STEP - 2, y = top + 62 + scroll * h / rows.size();
            g.fill(right - 6, y, right - 4, y + Math.max(2, visible * h / rows.size()), GOLD);
        }
    }

    private final class Destination extends Button {
        private final int index;
        private final String detail, cost, marker;

        Destination(int index, int y) {
            super(left + 9, y, panelWidth - 18, STEP - 2, Component.empty(), b -> choose(index), DEFAULT_NARRATION);
            this.index = index;
            var dimension = minecraft.level.dimension();
            if (index == 0) {
                setMessage(Component.translatable(PREFIX + (dimension.equals(SukimaDimension.KEY) ? "return_origin" : "origin")));
                detail = Component.translatable(PREFIX + "gate").getString();
                cost = Component.translatable(PREFIX + "free").getString();
                marker = "◆";
            } else {
                var row = rows.get(index - 1);
                setMessage(row.name().isBlank() ? Component.translatable(PREFIX + "unnamed") : Component.literal(row.name()));
                String world = Component.translatableWithFallback("dimension." + row.dimension().toLanguageKey(),
                        row.dimension().toString()).getString();
                String distance = dimension.location().equals(row.dimension()) ? Component.translatable(PREFIX + "distance",
                        amount(Math.round(Math.sqrt(source.distSqr(row.pos()))))).getString() : "";
                detail = world + "  (" + row.pos().toShortString() + ")" + distance;
                cost = amount(row.price());
                marker = "T" + row.tier();
            }
            updatePrice();
        }

        void updatePrice() {
            active = index == 0 || balance >= rows.get(index - 1).price();
            setTooltip(!active ? Tooltip.create(Component.translatable(PREFIX + "insufficient")) :
                    font.width(detail) > getWidth() - 42 || font.width(getMessage()) > getWidth() - 115
                            ? Tooltip.create(getMessage().copy().append("\n" + detail)) : null);
        }

        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean hot = active && isHoveredOrFocused();
            int x = getX(), y = getY(), right = x + getWidth();
            int ink = !active ? 0xFF88818F : index == 0 ? GOLD : 0xFFF6E9F7;
            g.fill(x, y, right, y + getHeight(), !active ? 0xFF211D28 : hot ? 0xFF663657 : index == 0 ? 0xFF49213B : 0xFF38283F);
            if (hot) g.renderOutline(x, y, getWidth(), getHeight(), GOLD);
            g.fill(x + 28, y + 6, x + 29, y + 24, 0x668E6887);
            g.drawString(font, marker, x + 14 - font.width(marker) / 2, y + 11, ink, false);
            g.drawString(font, font.plainSubstrByWidth(getMessage().getString(), getWidth() - 115), x + 36, y + 5, ink, false);
            g.drawString(font, font.plainSubstrByWidth(detail, getWidth() - 42), x + 36, y + 17, active ? 0xFFD1B8D3 : ink, false);
            g.drawString(font, cost, right - 8 - font.width(cost), y + 5, active ? GOLD : ink, false);
        }
    }
}
