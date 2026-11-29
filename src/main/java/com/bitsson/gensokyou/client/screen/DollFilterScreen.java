package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.ritual.doll.DollItemFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/** Client-side item/tag filter editor for doll programs. */
public final class DollFilterScreen extends Screen {
    private static final int PANEL_WIDTH = 520;
    private static final int PANEL_HEIGHT = 326;
    private static final int INVENTORY_CELL = 19;
    private static final int RESULT_ROW_HEIGHT = 19;
    private static final int COMPONENT_ROW_HEIGHT = 18;
    private static final int RESULT_ROWS = 5;
    private static final int COMPONENT_ROWS = 7;

    private static final int INK = 0xFF402B35;
    private static final int MUTED = 0xFF806C74;
    private static final int PALE = 0xFFFFF7F8;
    private static final int ACCENT = 0xFFB96883;

    private final Screen parent;
    private final Consumer<String> done;
    private EditBox searchField;
    private Button idOnlyButton;
    private Button selectedComponentsButton;
    private Button exactButton;

    private int left;
    private int top;
    private float fit = 1f;
    private String resultQuery = "\u0000";
    private List<Result> results = List.of();
    private List<ResourceLocation> availableComponents = List.of();
    private int resultScroll;
    private int componentScroll;

    private DollItemFilter.SelectorKind selectorKind;
    private ResourceLocation selectorId;
    private ItemStack selectedIcon = ItemStack.EMPTY;
    private ItemStack sample = ItemStack.EMPTY;
    private DollItemFilter.Comparison comparison = DollItemFilter.Comparison.ID_ONLY;
    private final Set<ResourceLocation> selectedComponents = new LinkedHashSet<>();
    private String status = "搜索物品名称、ID 或标签；点击背包槽位取样。";

    private record Result(ResourceLocation id, String label, ItemStack icon, boolean tag, int score) { }

    public DollFilterScreen(Screen parent, Consumer<String> done) {
        super(Component.literal("人偶物品筛选器"));
        this.parent = Objects.requireNonNull(parent, "parent");
        this.done = Objects.requireNonNull(done, "done");
    }

    @Override
    protected void init() {
        super.init();
        fit = Math.min(1f, Math.min((width - 4f) / PANEL_WIDTH, (height - 4f) / PANEL_HEIGHT));
        left = (int)((width / fit - PANEL_WIDTH) / 2);
        top = (int)((height / fit - PANEL_HEIGHT) / 2);

        searchField = new EditBox(font, left + 12, top + 32, 230, 18,
                Component.literal("搜索名称 / ID / 标签"));
        searchField.setMaxLength(128);
        searchField.setHint(Component.literal("例如：minecraft:stone"));
        searchField.setResponder(value -> {
            resultQuery = "\u0000";
            resultScroll = 0;
        });
        addRenderableWidget(searchField);

        int modeX = left + 260;
        idOnlyButton = addModeButton("仅 ID", modeX, top + 81,
                DollItemFilter.Comparison.ID_ONLY);
        selectedComponentsButton = addModeButton("选定组件", modeX + 80, top + 81,
                DollItemFilter.Comparison.SELECTED_COMPONENTS);
        exactButton = addModeButton("精确", modeX + 160, top + 81,
                DollItemFilter.Comparison.ALL_COMPONENTS);

        addRenderableWidget(Button.builder(Component.literal("取消"), button -> closeToParent())
                .bounds(left + PANEL_WIDTH - 158, top + 294, 70, 20).build());
        addRenderableWidget(Button.builder(Component.literal("确定"), button -> finish())
                .bounds(left + PANEL_WIDTH - 82, top + 294, 70, 20).build());
        updateModeButtons();
    }

    private Button addModeButton(String label, int x, int y, DollItemFilter.Comparison mode) {
        Button button = Button.builder(Component.literal(label), ignored -> setComparison(mode))
                .bounds(x, y, 76, 20).build();
        addRenderableWidget(button);
        return button;
    }

    private void setComparison(DollItemFilter.Comparison mode) {
        if (mode != DollItemFilter.Comparison.ID_ONLY && sample.isEmpty()) {
            status = "此比较方式需要先点击背包中的物品取样。";
            return;
        }
        if (mode != DollItemFilter.Comparison.SELECTED_COMPONENTS) selectedComponents.clear();
        comparison = mode;
        status = mode == DollItemFilter.Comparison.SELECTED_COMPONENTS
                ? "勾选要比较的有效组件。" : "";
        updateModeButtons();
    }

    private void updateModeButtons() {
        if (idOnlyButton == null) return;
        idOnlyButton.active = comparison != DollItemFilter.Comparison.ID_ONLY;
        selectedComponentsButton.active = !sample.isEmpty()
                && comparison != DollItemFilter.Comparison.SELECTED_COMPONENTS;
        exactButton.active = !sample.isEmpty()
                && comparison != DollItemFilter.Comparison.ALL_COMPONENTS;
    }

    private void selectResult(Result result) {
        selectorKind = result.tag() ? DollItemFilter.SelectorKind.ITEM_TAG : DollItemFilter.SelectorKind.ITEM_ID;
        selectorId = result.id();
        selectedIcon = result.icon().copyWithCount(1);
        sample = ItemStack.EMPTY;
        selectedComponents.clear();
        availableComponents = List.of();
        componentScroll = 0;
        comparison = DollItemFilter.Comparison.ID_ONLY;
        status = result.tag() ? "已选择物品标签；取样需点击该标签中的背包物品。" : "已选择物品 ID；可从背包取样比较组件。";
        updateModeButtons();
    }

    private void captureSample(ItemStack stack) {
        if (stack.isEmpty()) return;
        if (selectorKind == DollItemFilter.SelectorKind.ITEM_TAG && selectorId != null) {
            TagKey<Item> tag = TagKey.create(Registries.ITEM, selectorId);
            if (!stack.is(tag)) {
                status = "该物品不属于当前选择的标签。";
                return;
            }
        } else if (selectorKind == DollItemFilter.SelectorKind.ITEM_ID && selectorId != null) {
            ResourceLocation sampledId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (!selectorId.equals(sampledId)) {
                status = "样品必须与当前选择的物品 ID 相同。";
                return;
            }
        } else {
            selectorKind = DollItemFilter.SelectorKind.ITEM_ID;
            selectorId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            selectedIcon = stack.copyWithCount(1);
        }

        sample = stack.copyWithCount(1);
        selectedIcon = sample.copy();
        selectedComponents.clear();
        availableComponents = readAvailableComponents(sample);
        componentScroll = 0;
        status = "已取样：" + sample.getHoverName().getString();
        updateModeButtons();
    }

    private static List<ResourceLocation> readAvailableComponents(ItemStack stack) {
        List<ResourceLocation> components = new ArrayList<>();
        for (DataComponentType<?> type : stack.getComponents().keySet()) {
            if (type.isTransient()) continue;
            ResourceLocation id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
            if (id != null) components.add(id);
        }
        components.sort(Comparator.naturalOrder());
        return List.copyOf(components);
    }

    private void refreshResults() {
        String query = searchField == null ? "" : searchField.getValue().trim().toLowerCase(Locale.ROOT);
        if (query.equals(resultQuery)) return;
        resultQuery = query;
        if (query.isBlank()) {
            results = List.of();
            return;
        }

        String normalized = query.startsWith("#") ? query.substring(1) : query;
        if (normalized.isBlank()) {
            results = List.of();
            return;
        }
        List<Result> found = new ArrayList<>();
        for (TagKey<Item> tag : BuiltInRegistries.ITEM.getTagNames().toList()) {
            ResourceLocation id = tag.location();
            String idText = id.toString().toLowerCase(Locale.ROOT);
            if (!idText.contains(normalized)) continue;
            ItemStack icon = firstTagIcon(tag);
            if (!icon.isEmpty()) {
                found.add(new Result(id, "#" + id, icon, true, matchScore(idText, normalized)));
            }
        }
        for (Item item : BuiltInRegistries.ITEM) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            if (id == null) continue;
            String idText = id.toString().toLowerCase(Locale.ROOT);
            String name = item.getDescription().getString();
            String nameText = name.toLowerCase(Locale.ROOT);
            if (idText.contains(normalized) || nameText.contains(normalized)) {
                int score = idText.contains(normalized) ? matchScore(idText, normalized) : 3;
                found.add(new Result(id, id + " · " + name, new ItemStack(item), false, score));
            }
        }
        found.sort(Comparator.comparingInt(Result::score).thenComparing(Result::label));
        results = List.copyOf(found);
        resultScroll = 0;
    }

    private static int matchScore(String id, String query) {
        if (id.equals(query)) return 0;
        return id.startsWith(query) ? 1 : 2;
    }

    private static ItemStack firstTagIcon(TagKey<Item> tag) {
        for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) {
            return new ItemStack(holder.value());
        }
        return ItemStack.EMPTY;
    }

    private int inventoryIndexAt(double mouseX, double mouseY) {
        int x = (int) mouseX - (left + 12);
        int y = (int) mouseY - (top + 194);
        if (x < 0 || x >= 9 * INVENTORY_CELL || y < 0 || y >= 4 * INVENTORY_CELL) return -1;
        int column = x / INVENTORY_CELL;
        int row = y / INVENTORY_CELL;
        return row == 3 ? column : 9 + row * 9 + column;
    }

    private void toggleComponentAt(double mouseX, double mouseY) {
        int row = (int) ((mouseY - (top + 124)) / COMPONENT_ROW_HEIGHT);
        int index = row + componentScroll;
        if (row < 0 || row >= COMPONENT_ROWS || index >= availableComponents.size()) return;
        if (comparison != DollItemFilter.Comparison.SELECTED_COMPONENTS) {
            status = "先选择“选定组件”比较方式，再勾选组件。";
            return;
        }
        ResourceLocation id = availableComponents.get(index);
        if (!selectedComponents.add(id)) selectedComponents.remove(id);
        status = selectedComponents.isEmpty() ? "至少勾选一个组件才能确定。" : "已选择 " + selectedComponents.size() + " 个组件。";
    }

    private void finish() {
        if (selectorKind == null || selectorId == null) {
            status = "请先搜索并选择一个物品或标签。";
            return;
        }
        if (comparison != DollItemFilter.Comparison.ID_ONLY && sample.isEmpty()) {
            status = "此比较方式需要一个背包样品。";
            return;
        }
        if (comparison == DollItemFilter.Comparison.SELECTED_COMPONENTS && selectedComponents.isEmpty()) {
            status = "请至少勾选一个有效组件。";
            return;
        }
        if (minecraft == null || minecraft.level == null) {
            status = "当前没有可用的注册表，无法编码筛选条件。";
            return;
        }

        try {
            Set<ResourceLocation> componentIds = comparison == DollItemFilter.Comparison.SELECTED_COMPONENTS
                    ? selectedComponents : Set.of();
            DollItemFilter filter;
            if (selectorKind == DollItemFilter.SelectorKind.ITEM_ID) {
                filter = comparison == DollItemFilter.Comparison.ID_ONLY
                        ? DollItemFilter.byItemId(selectorId)
                        : DollItemFilter.byItem(sample, comparison, componentIds);
            } else if (comparison == DollItemFilter.Comparison.ID_ONLY) {
                filter = DollItemFilter.byTag(selectorId);
            } else {
                filter = DollItemFilter.byTag(selectorId, sample, comparison, componentIds);
            }
            String snbt = filter.encode(minecraft.level.registryAccess())
                    .map(Object::toString).orElse(null);
            if (snbt == null) {
                status = "筛选条件无法安全编码，请检查样品数据。";
                return;
            }
            closeToParent();
            done.accept(snbt);
        } catch (RuntimeException exception) {
            status = "筛选条件无效：" + exception.getMessage();
        }
    }

    private void closeToParent() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0,0,width,height,0x990D0810);
        graphics.pose().pushPose();
        graphics.pose().scale(fit, fit, 1f);
        mouseX = (int)(mouseX / fit);
        mouseY = (int)(mouseY / fit);
        graphics.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, PALE);
        graphics.fill(left, top, left + PANEL_WIDTH, top + 2, ACCENT);
        graphics.fill(left, top + 2, left + 2, top + PANEL_HEIGHT, ACCENT);
        graphics.fill(left + PANEL_WIDTH - 2, top + 2, left + PANEL_WIDTH, top + PANEL_HEIGHT, ACCENT);
        graphics.fill(left + 2, top + PANEL_HEIGHT - 2, left + PANEL_WIDTH - 2, top + PANEL_HEIGHT, ACCENT);
        graphics.fill(left + 250, top + 30, left + 251, top + 270, 0xFFE0C7CE);
        super.render(graphics, mouseX, mouseY, partialTick);

        graphics.drawString(font, title, left + 12, top + 10, INK, false);
        graphics.drawString(font, "搜索结果", left + 12, top + 53, INK, false);
        graphics.drawString(font, "背包（点击取样）", left + 12, top + 177, INK, false);
        renderResults(graphics, mouseX, mouseY);
        renderInventory(graphics, mouseX, mouseY);
        renderSelection(graphics);
        renderComponents(graphics, mouseX, mouseY);
        if (!status.isBlank()) {
            graphics.drawString(font, font.plainSubstrByWidth(status, 350), left + 12, top + 278, MUTED, false);
        }
        if (mouseX >= left + 12 && mouseX < left + 12 + 9 * INVENTORY_CELL
                && mouseY >= top + 194 && mouseY < top + 194 + 4 * INVENTORY_CELL) {
            int index = inventoryIndexAt(mouseX, mouseY);
            if (index >= 0 && minecraft != null && minecraft.player != null) {
                ItemStack stack = minecraft.player.getInventory().getItem(index);
                if (!stack.isEmpty()) graphics.renderTooltip(font, stack, mouseX, mouseY);
            }
        }
        graphics.pose().popPose();
    }

    private void renderResults(GuiGraphics graphics, int mouseX, int mouseY) {
        refreshResults();
        int x = left + 12;
        for (int row = 0; row < RESULT_ROWS; row++) {
            int index = row + resultScroll;
            int y = top + 58 + row * RESULT_ROW_HEIGHT;
            boolean hover = mouseX >= x && mouseX < x + 230 && mouseY >= y && mouseY < y + RESULT_ROW_HEIGHT;
            graphics.fill(x, y, x + 230, y + RESULT_ROW_HEIGHT - 1,
                    hover ? 0xFFEBC1CF : 0xFFF3E4E8);
            if (index < results.size()) {
                Result result = results.get(index);
                graphics.renderItem(result.icon(), x + 2, y + 1);
                String label = font.plainSubstrByWidth(result.label(), 204);
                graphics.drawString(font, label, x + 22, y + 6,
                        result.tag() ? 0xFF782E4A : INK, false);
            } else if (searchField.getValue().isBlank() && row == 0) {
                graphics.drawString(font, "输入关键词开始搜索", x + 5, y + 6, MUTED, false);
            }
        }
    }

    private void renderInventory(GuiGraphics graphics, int mouseX, int mouseY) {
        if (minecraft == null || minecraft.player == null) return;
        for (int row = 0; row < 4; row++) {
            for (int column = 0; column < 9; column++) {
                int x = left + 12 + column * INVENTORY_CELL;
                int y = top + 194 + row * INVENTORY_CELL;
                int index = row == 3 ? column : 9 + row * 9 + column;
                ItemStack stack = minecraft.player.getInventory().getItem(index);
                boolean hover = mouseX >= x && mouseX < x + 18 && mouseY >= y && mouseY < y + 18;
                graphics.fill(x, y, x + 18, y + 18,
                        hover ? 0xFFEBC1CF : 0xFFDCCBD0);
                graphics.fill(x + 1, y + 1, x + 17, y + 17, 0xFFFFF7F8);
                if (!stack.isEmpty()) {
                    graphics.renderItem(stack, x + 1, y + 1);
                    graphics.renderItemDecorations(font, stack, x + 1, y + 1);
                }
            }
        }
        graphics.drawString(font, "数量不会参与比较。", left + 190, top + 205, MUTED, false);
        graphics.drawString(font, "取样后可比较所选有效组件", left + 190, top + 220, MUTED, false);
    }

    private void renderSelection(GuiGraphics graphics) {
        graphics.drawString(font, "当前筛选", left + 260, top + 32, INK, false);
        ItemStack icon = sample.isEmpty() ? selectedIcon : sample;
        if (!icon.isEmpty()) graphics.renderItem(icon, left + 262, top + 49);
        String selector = selectorId == null ? "未选择" :
                (selectorKind == DollItemFilter.SelectorKind.ITEM_TAG ? "#" : "") + selectorId;
        graphics.drawString(font, font.plainSubstrByWidth(selector, 211), left + 282, top + 54, INK, false);
        graphics.drawString(font, "比较方式", left + 260, top + 72, MUTED, false);
        graphics.drawString(font, "有效组件（仅样品中可选）", left + 260, top + 108, INK, false);
    }

    private void renderComponents(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = left + 260;
        for (int row = 0; row < COMPONENT_ROWS; row++) {
            int index = row + componentScroll;
            int y = top + 124 + row * COMPONENT_ROW_HEIGHT;
            boolean hover = mouseX >= x && mouseX < x + 248 && mouseY >= y && mouseY < y + COMPONENT_ROW_HEIGHT;
            graphics.fill(x, y, x + 248, y + COMPONENT_ROW_HEIGHT - 1,
                    hover ? 0xFFEBC1CF : 0xFFF3E4E8);
            if (index < availableComponents.size()) {
                ResourceLocation id = availableComponents.get(index);
                boolean checked = selectedComponents.contains(id);
                String mark = checked ? "[✓] " : "[ ] ";
                graphics.drawString(font, font.plainSubstrByWidth(mark + id, 242), x + 4, y + 5,
                        checked ? 0xFF782E4A : INK, false);
            } else if (availableComponents.isEmpty() && row == 0) {
                String text = sample.isEmpty() ? "先从背包取样" : "样品没有可比较的有效组件";
                graphics.drawString(font, text, x + 4, y + 5, MUTED, false);
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        mouseX /= fit;
        mouseY /= fit;
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            int inventoryIndex = inventoryIndexAt(mouseX, mouseY);
            if (inventoryIndex >= 0 && minecraft != null && minecraft.player != null) {
                captureSample(minecraft.player.getInventory().getItem(inventoryIndex));
                return true;
            }
            if (mouseX >= left + 12 && mouseX < left + 242
                    && mouseY >= top + 58 && mouseY < top + 58 + RESULT_ROWS * RESULT_ROW_HEIGHT) {
                refreshResults();
                int row = (int) ((mouseY - (top + 58)) / RESULT_ROW_HEIGHT);
                int index = row + resultScroll;
                if (index < results.size()) selectResult(results.get(index));
                return true;
            }
            if (mouseX >= left + 260 && mouseX < left + 508
                    && mouseY >= top + 124 && mouseY < top + 124 + COMPONENT_ROWS * COMPONENT_ROW_HEIGHT) {
                toggleComponentAt(mouseX, mouseY);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        mouseX /= fit;
        mouseY /= fit;
        if (mouseX >= left + 12 && mouseX < left + 242
                && mouseY >= top + 58 && mouseY < top + 58 + RESULT_ROWS * RESULT_ROW_HEIGHT) {
            resultScroll = Math.clamp(resultScroll - (int) Math.signum(scrollY), 0,
                    Math.max(0, results.size() - RESULT_ROWS));
            return true;
        }
        if (mouseX >= left + 260 && mouseX < left + 508
                && mouseY >= top + 124 && mouseY < top + 124 + COMPONENT_ROWS * COMPONENT_ROW_HEIGHT) {
            componentScroll = Math.clamp(componentScroll - (int) Math.signum(scrollY), 0,
                    Math.max(0, availableComponents.size() - COMPONENT_ROWS));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // The backing shade is drawn once before scaling in render(), not over the panel.
    }

    @Override
    public void onClose() {
        closeToParent();
    }
}
