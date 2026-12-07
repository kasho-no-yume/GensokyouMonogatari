package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.menu.RitualCraftingWorkbenchMenu;
import com.bitsson.gensokyou.network.RitualWorkbenchActionPayload;
import com.bitsson.gensokyou.ritual.crafting.RitualWorkbenchRecipe;
import com.bitsson.gensokyou.ritual.crafting.WorkbenchTransactions;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** A compact three-column container. The SVG is a structural reference, not a screen asset. */
public final class RitualCraftingWorkbenchScreen extends AbstractContainerScreen<RitualCraftingWorkbenchMenu> {
    private static final int TEXT = 0xFF49394F, MUTED = 0xFF897A8C;
    private static final int LIST_X = 8, LIST_W = 118, LIST_Y = 8, ROW_H = 28, LIST_ROWS = 9;
    private static final int MATERIAL_X = 310, MATERIAL_W = 134, MATERIAL_ROWS = 6;
    private int ritualScroll, materialScroll;
    private ResourceLocation lastSelection;
    private float scale = 1;

    public RitualCraftingWorkbenchScreen(RitualCraftingWorkbenchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = RitualCraftingWorkbenchMenu.WIDTH; imageHeight = RitualCraftingWorkbenchMenu.HEIGHT;
    }
    @Override protected void init() {
        int actualWidth = minecraft.getWindow().getGuiScaledWidth(), actualHeight = minecraft.getWindow().getGuiScaledHeight();
        scale = Math.min(1, Math.min((actualWidth - 8f) / imageWidth, (actualHeight - 8f) / imageHeight));
        width = (int) Math.ceil(actualWidth / scale); height = (int) Math.ceil(actualHeight / scale);
        super.init();
    }
    // There is deliberately no global title/subtitle band from the prototype.
    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int mx = (int) (mouseX / scale), my = (int) (mouseY / scale);
        graphics.pose().pushPose(); graphics.pose().scale(scale, scale, 1);
        super.render(graphics, mx, my, partialTick);
        graphics.pose().popPose();
        renderTooltip(graphics, mouseX, mouseY);
        renderDetailTooltip(graphics, mx - leftPos, my - topPos, mouseX, mouseY);
    }

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.pose().pushPose(); graphics.pose().translate(leftPos, topPos, 0);
        graphics.fill(0, 0, imageWidth, imageHeight, 0xFFF1E9F1);
        graphics.renderOutline(0, 0, imageWidth, imageHeight, 0xFF9F7E9F);
        panel(graphics, 5, 5, 126, 254); panel(graphics, 134, 5, 169, 166);
        panel(graphics, 134, 177, 169, 82); panel(graphics, 307, 5, 142, 184);
        panel(graphics, 307, 195, 142, 64);
        for (var slot : menu.slots) drawSlot(graphics, slot.x, slot.y);
        var current = menu.selectedRecipe();
        if (current != null) {
            var recipe = current.value();
            for (var cell : recipe.cells()) {
                if (!menu.inventory().getStackInSlot(cell.slot()).isEmpty()) continue;
                int x = RitualCraftingWorkbenchMenu.GRID_X + cell.slot() % 9 * 18;
                int y = RitualCraftingWorkbenchMenu.GRID_Y + cell.slot() / 9 * 18;
                ItemStack ghost = icon(recipe.ingredient(cell), cell.count());
                graphics.renderItem(ghost, x, y);
                graphics.pose().pushPose(); graphics.pose().translate(0, 0, 220);
                graphics.fill(x, y, x + 16, y + 16, 0xB0EEE6F0);
                graphics.pose().popPose();
            }
            graphics.renderItem(menu.previewOutput(), 320, RitualCraftingWorkbenchMenu.RESULT_Y);
            graphics.drawString(font, "→", 351, 215, MUTED, false);
        }
        int localX = mouseX - leftPos, localY = mouseY - topPos;
        var rituals = menu.visibleRecipes();
        if (current != null && !current.id().equals(lastSelection)) {
            int index = rituals.indexOf(current);
            if (index < ritualScroll) ritualScroll = index;
            else if (index >= ritualScroll + LIST_ROWS) ritualScroll = index - LIST_ROWS + 1;
            materialScroll = 0;
        }
        lastSelection = current == null ? null : current.id();
        ritualScroll = clamp(ritualScroll, rituals.size(), LIST_ROWS);
        for (int row = 0; row < LIST_ROWS && row + ritualScroll < rituals.size(); row++) {
            var holder = rituals.get(row + ritualScroll);
            int y = LIST_Y + row * ROW_H;
            boolean selected = current != null && current.id().equals(holder.id());
            graphics.fill(LIST_X, y, LIST_X + LIST_W, y + ROW_H - 1,
                    selected ? 0xFFE4B8CE : inside(localX, localY, LIST_X, y, LIST_W, ROW_H) ? 0xFFF5DFEA : 0xFFF8F3F8);
            graphics.renderItem(holder.value().output(), LIST_X + 3, y + 5);
            graphics.drawString(font, clipped(ritualName(holder.value()), LIST_W - 24), LIST_X + 23, y + 4, TEXT, false);
            graphics.drawString(font, Component.translatable("gui.gensokyou.ritual_workbench.tier", holder.value().tier()),
                    LIST_X + 23, y + 16, MUTED, false);
        }
        scrollbar(graphics, 127, LIST_Y, LIST_ROWS * ROW_H, rituals.size(), LIST_ROWS, ritualScroll);
        if (rituals.isEmpty()) graphics.drawWordWrap(font, Component.translatable("gui.gensokyou.ritual_workbench.empty"),
                LIST_X + 4, LIST_Y + 8, LIST_W - 8, MUTED);
        var rows = materialRows();
        materialScroll = clamp(materialScroll, rows.size(), MATERIAL_ROWS);
        for (int row = 0; row < MATERIAL_ROWS && row + materialScroll < rows.size(); row++) {
            int material = rows.get(row + materialScroll), y = 10 + row * ROW_H;
            var recipe = current.value();
            ItemStack item = icon(recipe.materials().get(material), 1);
            int missing = WorkbenchTransactions.missing(recipe, material, menu.inputs());
            int held = WorkbenchTransactions.held(recipe.materials().get(material), menu.backpack());
            boolean enabled = canFill(recipe, material);
            graphics.fill(MATERIAL_X, y, MATERIAL_X + MATERIAL_W, y + ROW_H - 2,
                    enabled ? inside(localX, localY, MATERIAL_X, y, MATERIAL_W, ROW_H - 2) ? 0xFFE2B8CF : 0xFFEDE0EC : 0xFFF0ECF1);
            graphics.renderItem(item, MATERIAL_X + 3, y + 5);
            graphics.drawString(font, clipped(item.getHoverName(), MATERIAL_W - 25), MATERIAL_X + 23, y + 3,
                    enabled ? TEXT : MUTED, false);
            graphics.drawString(font, held + " / " + missing, MATERIAL_X + 23, y + 15,
                    enabled ? 0xFF52765A : MUTED, false);
            graphics.drawString(font, Component.translatable("gui.gensokyou.ritual_workbench.fill"), MATERIAL_X + MATERIAL_W - 27,
                    y + 15, enabled ? 0xFF885276 : MUTED, false);
        }
        scrollbar(graphics, 445, 10, MATERIAL_ROWS * ROW_H, rows.size(), MATERIAL_ROWS, materialScroll);
        if (current != null && rows.isEmpty()) graphics.drawWordWrap(font,
                Component.translatable("gui.gensokyou.ritual_workbench.ready"), MATERIAL_X + 6, 20, MATERIAL_W - 12, MUTED);
        graphics.fill(312, 240, 444, 256, menu.canCraft() ? 0xFFC58CAA : 0xFFDBD2DD);
        graphics.drawCenteredString(font, Component.translatable("gui.gensokyou.ritual_workbench.craft"), 378, 244,
                menu.canCraft() ? 0xFFFFFFFF : 0xFF8F8394);
        graphics.pose().popPose();
    }
    private List<Integer> materialRows() {
        var current = menu.selectedRecipe();
        var rows = new ArrayList<Integer>();
        if (current != null) for (int n = 0; n < current.value().materials().size(); n++)
            if (WorkbenchTransactions.missing(current.value(), n, menu.inputs()) > 0) rows.add(n);
        return rows;
    }
    private boolean canFill(RitualWorkbenchRecipe recipe, int material) {
        return WorkbenchTransactions.plan(recipe, material, menu.inputs(), menu.backpack()) != null;
    }
    private void renderDetailTooltip(GuiGraphics graphics, int x, int y, int mouseX, int mouseY) {
        var current = menu.selectedRecipe();
        var rituals = menu.visibleRecipes();
        if (inside(x, y, LIST_X, LIST_Y, LIST_W, LIST_ROWS * ROW_H)) {
            int n = (y - LIST_Y) / ROW_H + ritualScroll;
            if (n < rituals.size()) {
                var recipe = rituals.get(n).value();
                graphics.renderComponentTooltip(font, List.of(ritualName(recipe), recipe.output().getHoverName(),
                        gateName(recipe.gate())), mouseX, mouseY);
            }
        } else if (current != null && inside(x, y, MATERIAL_X, 10, MATERIAL_W, MATERIAL_ROWS * ROW_H)) {
            var rows = materialRows(); int n = (y - 10) / ROW_H + materialScroll;
            if (n < rows.size()) {
                int material = rows.get(n); var ingredient = current.value().materials().get(material);
                var lines = new ArrayList<Component>();
                for (ItemStack alternative : ingredient.getItems()) lines.add(alternative.getHoverName());
                lines.add(Component.translatable("gui.gensokyou.ritual_workbench.fill_tip"));
                graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
            }
        } else if (current != null && inside(x, y, 320, RitualCraftingWorkbenchMenu.RESULT_Y, 16, 16)) {
            graphics.renderTooltip(font, menu.previewOutput(), mouseX, mouseY);
        } else if (current != null && hoveredSlot != null && hoveredSlot.index < 81 && !hoveredSlot.hasItem()) {
            for (var cell : current.value().cells()) if (cell.slot() == hoveredSlot.index)
                graphics.renderTooltip(font, icon(current.value().ingredient(cell), cell.count()), mouseX, mouseY);
        }
    }
    public static Component ritualName(RitualWorkbenchRecipe recipe) {
        return Component.translatable("jei." + recipe.ritual().getNamespace() + ".ritual." + recipe.ritual().getPath());
    }
    public static Component gateName(int gate) { return Component.translatable("gui.gensokyou.ritual_workbench.gate." + gate); }
    private ItemStack icon(Ingredient ingredient, int count) {
        ItemStack[] items = ingredient.getItems();
        return items.length == 0 ? ItemStack.EMPTY : items[(int) ((minecraft.level.getGameTime() / 30) % items.length)].copyWithCount(count);
    }
    private String clipped(Component text, int width) { return font.plainSubstrByWidth(text.getString(), width); }
    private static void panel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xFFFDF9FC); g.renderOutline(x, y, w, h, 0xFFCFBCCF);
    }
    private static void drawSlot(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + 17, y + 17, 0xFFCBBACD); g.fill(x, y, x + 16, y + 16, 0xFFE7DEE9);
    }
    private static boolean inside(double x, double y, int left, int top, int w, int h) {
        return x >= left && x < left + w && y >= top && y < top + h;
    }
    private static int clamp(int scroll, int total, int visible) { return Math.max(0, Math.min(scroll, total - visible)); }
    private static void scrollbar(GuiGraphics g, int x, int y, int h, int total, int visible, int scroll) {
        if (total <= visible) return;
        g.fill(x, y, x + 2, y + h, 0xFFE6D9E5);
        int thumb = Math.max(10, h * visible / total), offset = (h - thumb) * scroll / (total - visible);
        g.fill(x, y + offset, x + 2, y + offset + thumb, 0xFFB285A3);
    }
    private void send(RecipeHolder<RitualWorkbenchRecipe> recipe, int action) {
        PacketDistributor.sendToServer(new RitualWorkbenchActionPayload(menu.containerId, recipe.id(), action));
    }
    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double mx = mouseX / scale, my = mouseY / scale, x = mx - leftPos, y = my - topPos;
        if (button == 0) {
            if (inside(x, y, LIST_X, LIST_Y, LIST_W, LIST_ROWS * ROW_H)) {
                var rituals = menu.visibleRecipes(); int n = (int) (y - LIST_Y) / ROW_H + ritualScroll;
                if (n < rituals.size()) { send(rituals.get(n), RitualCraftingWorkbenchMenu.SELECT); materialScroll = 0; }
                return true;
            }
            var current = menu.selectedRecipe();
            if (current != null && inside(x, y, MATERIAL_X, 10, MATERIAL_W, MATERIAL_ROWS * ROW_H)) {
                var rows = materialRows(); int n = (int) (y - 10) / ROW_H + materialScroll;
                if (n < rows.size() && canFill(current.value(), rows.get(n))) send(current, rows.get(n));
                return true;
            }
            if (current != null && inside(x, y, 312, 240, 132, 16)) {
                if (menu.canCraft()) send(current, RitualCraftingWorkbenchMenu.CRAFT);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }
    @Override public boolean mouseReleased(double x, double y, int button) { return super.mouseReleased(x / scale, y / scale, button); }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return super.mouseDragged(x / scale, y / scale, button, dx / scale, dy / scale);
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        double mx = x / scale - leftPos, my = y / scale - topPos;
        int delta = vertical > 0 ? -1 : vertical < 0 ? 1 : 0;
        if (inside(mx, my, LIST_X, LIST_Y, LIST_W + 4, LIST_ROWS * ROW_H)) {
            ritualScroll = clamp(ritualScroll + delta, menu.visibleRecipes().size(), LIST_ROWS); return true;
        }
        if (inside(mx, my, MATERIAL_X, 10, MATERIAL_W + 4, MATERIAL_ROWS * ROW_H)) {
            materialScroll = clamp(materialScroll + delta, materialRows().size(), MATERIAL_ROWS); return true;
        }
        return super.mouseScrolled(x / scale, y / scale, horizontal, vertical);
    }
}
