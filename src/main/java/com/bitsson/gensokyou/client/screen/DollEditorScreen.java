package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.ritual.doll.DollProgram;
import com.bitsson.gensokyou.ritual.doll.JobMarkerHelper;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonParser;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;

/** Native two-page terminal for the existing v1 doll score. */
public final class DollEditorScreen extends Screen {
    private static final int INK = 0xff503c29;
    private static final int MUTED = 0xff8b765a;
    private static final int PAPER = 0xfff7f0df;
    private static final int SURFACE = 0xfffffaee;
    private static final int GOLD = 0xffbb9453;
    private static final int VIOLET = 0xff9273a3;
    private static final int GREEN = 0xff6a9562;
    private static final String[][] GROUPS = {
            {"take", "put", "swap", "craft", "menu_put", "menu_take"},
            {"repeat", "wait", "notify"}
    };
    private static final String[] OPS = {"take", "put", "swap", "craft", "menu_put", "menu_take", "repeat", "wait", "notify"};
    private static final String[] FILTERS = {"all", "attention", "running", "queued", "paused", "stopped", "completed"};
    private static final String[] AVATARS = {"red", "blue", "green", "gold", "pink", "violet"};
    private static final int ROW_H = 42;

    private enum Page { TASKS, EDITOR }
    private enum Overlay { NONE, LIBRARY, SETTINGS, DIRECTORY, DETAIL }
    private enum ButtonStyle { NORMAL, PRIMARY, TAB, PALETTE, TASK, DISABLED }
    private record Box(int x, int y, int w, int h) {
        boolean contains(double px, double py) { return px >= x && px < x + w && py >= y && py < y + h; }
    }
    private record NodeHit(DollScore.Row row, Box box) { }
    private record DemoTask(String nameKey, String state, String stepKey, int core, int step, int total, int inventorySeed) { }

    private static final DemoTask[] DEMO_TASKS = {
            new DemoTask("gui.gensokyou.doll_terminal.demo.restock", "running", "gui.gensokyou.doll_terminal.demo.step.take", 1, 2, 3, 0),
            new DemoTask("gui.gensokyou.doll_terminal.demo.patrol", "running", "gui.gensokyou.doll_terminal.demo.step.move", 2, 1, 4, 1),
            new DemoTask("gui.gensokyou.doll_terminal.demo.deliver", "attention", "gui.gensokyou.doll_terminal.demo.step.check", 5, 2, 3, 2),
            new DemoTask("gui.gensokyou.doll_terminal.demo.waiting", "queued", "gui.gensokyou.doll_terminal.demo.step.wait", 0, 1, 2, 3),
            new DemoTask("gui.gensokyou.doll_terminal.demo.paused", "paused", "gui.gensokyou.doll_terminal.demo.step.craft", 0, 2, 4, 4),
            new DemoTask("gui.gensokyou.doll_terminal.demo.clean", "running", "gui.gensokyou.doll_terminal.demo.step.put", 6, 3, 4, 5),
            new DemoTask("gui.gensokyou.doll_terminal.demo.unstarted", "stopped", "gui.gensokyou.doll_terminal.demo.step.ready", 0, 0, 3, 0),
            new DemoTask("gui.gensokyou.doll_terminal.demo.completed", "completed", "gui.gensokyou.doll_terminal.demo.step.done", 0, 4, 4, 2),
            new DemoTask("gui.gensokyou.doll_terminal.demo.night", "queued", "gui.gensokyou.doll_terminal.demo.step.ready", 0, 0, 5, 1)
    };

    private static final Map<String, int[]> ART_SIZE = Map.ofEntries(
            Map.entry("identity", new int[]{136, 42}), Map.entry("global-state", new int[]{138, 46}),
            Map.entry("tab-task", new int[]{62, 32}), Map.entry("tab-editor", new int[]{66, 32}),
            Map.entry("stained-glass", new int[]{162, 45}), Map.entry("header-cloth", new int[]{64, 12}),
            Map.entry("header-drapery", new int[]{148, 40}), Map.entry("rainbow-valance", new int[]{166, 53}),
            Map.entry("frame-library", new int[]{129, 88}), Map.entry("frame-directory", new int[]{130, 88}),
            Map.entry("frame-settings", new int[]{156, 86}), Map.entry("frame-detail", new int[]{155, 88}),
            Map.entry("stage", new int[]{264, 172}), Map.entry("canvas-paper", new int[]{114, 64}),
            Map.entry("star-chart", new int[]{110, 137}), Map.entry("paper", new int[]{85, 29}),
            Map.entry("button", new int[]{58, 28}), Map.entry("button-primary", new int[]{124, 39}),
            Map.entry("button-new", new int[]{102, 32}), Map.entry("button-stop", new int[]{76, 26}),
            Map.entry("task-button", new int[]{96, 24}), Map.entry("task-button-pause", new int[]{96, 24}),
            Map.entry("task-button-start", new int[]{96, 24}), Map.entry("task-button-stop", new int[]{96, 24}),
            Map.entry("task-button-selected", new int[]{96, 24}), Map.entry("card-action", new int[]{130, 120}),
            Map.entry("card-storage", new int[]{132, 120}), Map.entry("card-value", new int[]{114, 80}),
            Map.entry("start", new int[]{112, 84}), Map.entry("end", new int[]{88, 32}),
            Map.entry("summary-running", new int[]{132, 54}), Map.entry("summary-idle", new int[]{128, 54}),
            Map.entry("summary-attention", new int[]{132, 52}), Map.entry("task-stand-idle", new int[]{36, 36}),
            Map.entry("task-stand-busy", new int[]{36, 36}), Map.entry("portrait-frame", new int[]{28, 29}),
            Map.entry("core-tray", new int[]{202, 57}), Map.entry("badge-running", new int[]{52, 28}),
            Map.entry("badge-waiting", new int[]{57, 28}), Map.entry("badge-attention", new int[]{60, 28}),
            Map.entry("badge-paused", new int[]{56, 26}), Map.entry("badge-completed", new int[]{56, 26}),
            Map.entry("badge-stopped", new int[]{57, 26}), Map.entry("medal-gold", new int[]{23, 31}),
            Map.entry("medal-green", new int[]{23, 31}), Map.entry("medal-red", new int[]{23, 31}),
            Map.entry("medal-blue", new int[]{23, 31}), Map.entry("medal-violet", new int[]{23, 31}),
            Map.entry("search", new int[]{151, 26}), Map.entry("spool", new int[]{37, 31}),
            Map.entry("glyph-take", new int[]{14, 16}), Map.entry("glyph-put", new int[]{15, 15}),
            Map.entry("glyph-move", new int[]{15, 16}), Map.entry("glyph-wait", new int[]{15, 16}),
            Map.entry("glyph-notify", new int[]{15, 16}), Map.entry("avatar-red", new int[]{18, 32}),
            Map.entry("avatar-blue", new int[]{18, 32}), Map.entry("avatar-green", new int[]{18, 32}),
            Map.entry("avatar-gold", new int[]{18, 32}), Map.entry("avatar-pink", new int[]{18, 32}),
            Map.entry("avatar-violet", new int[]{18, 32})
    );

    private final BlockPos core;
    private final int revision;
    private final BiConsumer<String, Boolean> submit;
    private final DollScore score;
    private final boolean preview;
    private final Map<String, String> filterNames = new HashMap<>();
    private final Map<String, TerminalButton> paletteButtons = new HashMap<>();
    private final List<Box> inputBoxes = new ArrayList<>();
    private final List<NodeHit> nodeHits = new ArrayList<>();

    private Page page = Page.EDITOR;
    private Overlay overlay = Overlay.NONE;
    private JsonObject selected;
    private DollScore.Row cursor;
    private int group;
    private int outerX, outerY, outerW, outerH, headerH, bodyTop, bodyBottom, footerY;
    private Box libraryBox, canvasBox, settingsBox, taskDirectoryBox, taskCenterBox, taskDetailBox, taskStandBox, taskListBox;
    private EditBox paletteSearch, taskSearch;
    private int paletteScroll, canvasScroll, taskScroll, dollScroll, detailScroll;
    private int selectedTask;
    private int taskFilter;
    private int previewDollCount = 16;
    private String hint = "";
    private String currentPaletteQuery = "";
    private String currentTaskQuery = "";
    private double pressX, pressY;
    private boolean movingNode, draggingNode;
    private boolean fullLayout;

    public DollEditorScreen(BlockPos core, int revision, String program, BiConsumer<String, Boolean> submit) {
        this(core, revision, program, submit, false);
    }

    public DollEditorScreen(BlockPos core, int revision, String program, BiConsumer<String, Boolean> submit, boolean preview) {
        super(Component.translatable("gui.gensokyou.doll_editor.title"));
        this.core = core;
        this.revision = revision;
        this.submit = submit;
        this.score = new DollScore(program);
        this.preview = preview;
    }

    /** Used only by the opt-in client preview to inspect each task-pool size. */
    public void previewSetDollCount(int count) {
        if (!preview) return;
        previewDollCount = count == 32 || count == 64 ? count : 16;
    }

    /** Selects a preview step without altering its v1 structure. */
    public void previewSelectFirstStep() {
        if (!preview) return;
        score.rows().stream().filter(row -> !row.gap()).findFirst().ifPresent(row -> {
            selected = row.block();
            cursor = new DollScore.Row(row.lane(), row.at() + 1, row.depth(), null);
        });
        overlay = Overlay.SETTINGS;
    }

    /** Used only by the opt-in client preview to select the task-manager page. */
    public void previewSelectTasks() {
        if (!preview) return;
        page = Page.TASKS;
        overlay = Overlay.NONE;
    }

    private static String op(JsonObject n) { return value(n, "op"); }
    private static String value(JsonObject n, String key) {
        return n != null && n.get(key) instanceof JsonPrimitive p ? p.getAsString() : "";
    }

    private static String label(String op) {
        String key = switch (op) {
            case "take" -> "add_take"; case "put" -> "add_put"; case "swap" -> "add_swap";
            case "craft" -> "add_craft"; case "menu_put" -> "add_menu_put"; case "menu_take" -> "add_menu_take";
            case "repeat" -> "add_repeat"; case "wait" -> "add_wait"; case "notify" -> "add_notify";
            default -> "add_unknown";
        };
        return tr("gui.gensokyou.doll_editor." + key, op);
    }

    private static String tr(String key, String fallback) {
        return Component.translatableWithFallback(key, fallback).getString();
    }

    private static ResourceLocation art(String name) {
        return Gensokyou.id("textures/gui/doll_terminal/" + name + ".png");
    }

    private static int[] artSize(String name) {
        return ART_SIZE.getOrDefault(name, new int[]{32, 32});
    }

    @Override
    protected void init() {
        computeLayout();
        refreshWidgets();
    }

    private void computeLayout() {
        outerW = Math.max(280, Math.min(width - 8, 1080));
        outerH = Math.max(210, Math.min(height - 8, 680));
        outerX = (width - outerW) / 2;
        outerY = (height - outerH) / 2;
        fullLayout = width >= 640 && height >= 360;
        headerH = fullLayout ? 56 : 47;
        bodyTop = outerY + headerH + 4;
        footerY = outerY + outerH - 35;
        bodyBottom = footerY - 5;
        int bodyH = Math.max(90, bodyBottom - bodyTop);
        int pad = fullLayout ? 6 : 5;
        if (fullLayout) {
            int leftW = Math.clamp(outerW / 5, 104, 150);
            int rightW = Math.clamp(outerW / 4, 150, 194);
            int gap = 4;
            int innerX = outerX + pad;
            libraryBox = new Box(innerX, bodyTop, leftW, bodyH);
            canvasBox = new Box(innerX + leftW + gap, bodyTop,
                    Math.max(220, outerW - 2 * pad - leftW - rightW - 2 * gap), bodyH);
            settingsBox = new Box(canvasBox.x() + canvasBox.w() + gap, bodyTop, rightW, bodyH);
            taskDirectoryBox = libraryBox;
            taskCenterBox = canvasBox;
            taskDetailBox = settingsBox;
        } else {
            libraryBox = new Box(outerX + pad, bodyTop, Math.min(200, outerW - 2 * pad), bodyH);
            canvasBox = new Box(outerX + pad, bodyTop, outerW - 2 * pad, bodyH);
            settingsBox = new Box(outerX + outerW - Math.min(226, outerW - 2 * pad) - pad, bodyTop,
                    Math.min(226, outerW - 2 * pad), bodyH);
            taskDirectoryBox = libraryBox;
            taskCenterBox = canvasBox;
            taskDetailBox = settingsBox;
        }
        taskStandBox = new Box(taskCenterBox.x() + 8, taskCenterBox.y() + taskCenterBox.h() - 69,
                taskCenterBox.w() - 16, 64);
        taskListBox = new Box(taskCenterBox.x() + 8, taskCenterBox.y() + 78,
                taskCenterBox.w() - 16, Math.max(26, taskStandBox.y() - taskCenterBox.y() - 83));
    }

    private void refreshWidgets() {
        clearWidgets();
        paletteButtons.clear();
        inputBoxes.clear();
        fieldLabels.clear();
        if (paletteSearch != null) currentPaletteQuery = paletteSearch.getValue();
        if (taskSearch != null) currentTaskQuery = taskSearch.getValue();
        paletteSearch = null;
        taskSearch = null;
        addHeaderWidgets();
        if (page == Page.EDITOR) buildEditorWidgets();
        else buildTaskWidgets();
    }

    private void addHeaderWidgets() {
        int identityW = fullLayout ? 136 : Math.min(112, outerW / 3);
        int identityH = fullLayout ? 42 : 35;
        int navX = outerX + identityW + 10;
        int navW = fullLayout ? 66 : Math.max(48, Math.min(60, (outerW - identityW - 28) / 2));
        int navH = fullLayout ? 30 : 26;
        addButton(tr("gui.gensokyou.doll_terminal.tab.tasks", "任务"), navX, outerY + 10, navW, navH,
                ButtonStyle.TAB, "tab-task", () -> changePage(Page.TASKS), true, null);
        addButton(tr("gui.gensokyou.doll_terminal.tab.editor", "操形"), navX + navW + 2, outerY + 10, navW, navH,
                ButtonStyle.TAB, "tab-editor", () -> changePage(Page.EDITOR), true, null);
        if (!fullLayout) {
            int toolX = navX + 2 * navW + 8;
            if (page == Page.EDITOR) {
                addButton(tr("gui.gensokyou.doll_terminal.open_library", "卡片"), toolX, outerY + 10, 43, navH,
                        ButtonStyle.NORMAL, "button", () -> toggleOverlay(Overlay.LIBRARY), true, null);
                addButton(tr("gui.gensokyou.doll_terminal.open_settings", "设置"), toolX + 45, outerY + 10, 43, navH,
                        ButtonStyle.NORMAL, "button", () -> toggleOverlay(Overlay.SETTINGS), true, null);
            } else {
                addButton(tr("gui.gensokyou.doll_terminal.open_directory", "目录"), toolX, outerY + 10, 43, navH,
                        ButtonStyle.NORMAL, "button", () -> toggleOverlay(Overlay.DIRECTORY), true, null);
                addButton(tr("gui.gensokyou.doll_terminal.open_detail", "详情"), toolX + 45, outerY + 10, 43, navH,
                        ButtonStyle.NORMAL, "button", () -> toggleOverlay(Overlay.DETAIL), true, null);
            }
        }
    }

    private void buildEditorWidgets() {
        if (fullLayout || overlay == Overlay.LIBRARY) buildPaletteWidgets();
        if (fullLayout) {
            addButton(tr("gui.gensokyou.doll_terminal.fit", "全览"), canvasBox.x() + 8, canvasBox.y() + 5, 42, 19,
                    ButtonStyle.NORMAL, "button", () -> canvasScroll = 0, true, null);
            addButton(tr("gui.gensokyou.doll_terminal.home", "定位开始"), canvasBox.x() + 53, canvasBox.y() + 5, 58, 19,
                    ButtonStyle.NORMAL, "button", () -> canvasScroll = 0, true, null);
        }
        if (fullLayout || overlay == Overlay.SETTINGS) buildSettingsWidgets();
        int buttonY = footerY + 4;
        int buttonH = 25;
        int gap = 4;
        int saveW = fullLayout ? 78 : Math.min(88, outerW / 4);
        int dispatchW = fullLayout ? 94 : Math.min(100, outerW / 3);
        int createW = fullLayout ? 104 : Math.min(102, outerW / 3);
        int total = saveW + dispatchW + createW + 2 * gap;
        int startX = outerX + outerW - total - 8;
        if (!fullLayout) startX = outerX + Math.max(4, (outerW - total) / 2);
        addButton(tr("gui.gensokyou.doll_terminal.save_draft", "保存草稿"), startX, buttonY, saveW, buttonH,
                ButtonStyle.NORMAL, "button", () -> submit(false), true, null);
        addButton(tr("gui.gensokyou.doll_terminal.save_dispatch", "保存派遣"), startX + saveW + gap, buttonY, dispatchW, buttonH,
                ButtonStyle.PRIMARY, "button-primary", () -> submit(true), true, null);
        addButton(tr("gui.gensokyou.doll_terminal.create_placeholder", "创建任务"), startX + saveW + gap + dispatchW + gap,
                buttonY, createW, buttonH, ButtonStyle.DISABLED, "button-primary", () -> { }, false,
                "gui.gensokyou.doll_terminal.not_connected");
    }

    private void buildPaletteWidgets() {
        Box box = paletteBounds();
        int pad = 10;
        int top = box.y() + 31;
        int half = Math.max(36, (box.w() - 2 * pad - 3) / 2);
        addButton(tr("gui.gensokyou.doll_terminal.category.behavior", "行为"), box.x() + pad, top, half, 20,
                ButtonStyle.NORMAL, "button", () -> { group = 0; paletteScroll = 0; refreshWidgets(); }, true, null);
        addButton(tr("gui.gensokyou.doll_terminal.category.flow", "流程"), box.x() + pad + half + 3, top, half, 20,
                ButtonStyle.NORMAL, "button", () -> { group = 1; paletteScroll = 0; refreshWidgets(); }, true, null);
        paletteSearch = addSearch(box.x() + pad, top + 24, box.w() - 2 * pad - 2, 18,
                tr("gui.gensokyou.doll_terminal.search_cards", "搜索卡片"), currentPaletteQuery, value -> currentPaletteQuery = value);
        int cardY = top + 49;
        for (String op : OPS) {
            String cardLabel = label(op);
            String icon = glyph(op);
            TerminalButton b = addButton(cardLabel, box.x() + pad, cardY, box.w() - 2 * pad - 2, 34,
                    ButtonStyle.PALETTE, op.equals("put") || op.startsWith("menu") ? "card-storage" : "card-action",
                    () -> add(op, insertion()), true, null);
            b.icon = icon;
            b.operation = op;
            paletteButtons.put(op, b);
        }
        if (!fullLayout) buildOverlayClose(box);
    }

    private void buildSettingsWidgets() {
        Box box = settingsBounds();
        int left = box.x() + 12;
        int right = box.x() + box.w() - 12;
        int rowW = Math.max(30, right - left);
        int y = box.y() + 53;
        addField(tr("gui.gensokyou.doll_terminal.task_name", "任务命名"), "name", score.doc, left, y, rowW, false, false);
        addButton(tr("gui.gensokyou.doll_terminal.run_mode_unknown", "运行方式  ·  —"), left, y + 34, rowW, 20,
                ButtonStyle.DISABLED, "button", () -> { }, false, "gui.gensokyou.doll_terminal.not_connected");
        y += 66;
        if (selected == null) return;
        addButton(tr("gui.gensokyou.doll_terminal.delete", "删除步骤"), left, box.y() + box.h() - 31,
                Math.max(58, rowW / 3), 19, ButtonStyle.NORMAL, "button-stop", this::delete, true, null);
        addButton(tr("gui.gensokyou.doll_terminal.move_up", "上移"), left + rowW / 3 + 3, box.y() + box.h() - 31,
                Math.max(38, rowW / 4 - 4), 19, ButtonStyle.NORMAL, "button", () -> reorder(-1), true, null);
        addButton(tr("gui.gensokyou.doll_terminal.move_down", "下移"), left + rowW * 2 / 3, box.y() + box.h() - 31,
                Math.max(38, rowW / 4 - 4), 19, ButtonStyle.NORMAL, "button", () -> reorder(1), true, null);
        buildInspectorFields(left, y + 4, rowW, box.y() + box.h() - 37);
        if (!fullLayout) buildOverlayClose(box);
    }

    private void buildInspectorFields(int x, int y, int w, int bottom) {
        int row = y;
        String action = op(selected);
        if (action.equals("take") || action.equals("put") || action.equals("menu_take") || action.equals("menu_put")) {
            int cell = Math.max(28, (w - 8) / 3);
            addField(tr("gui.gensokyou.doll_terminal.offset_x", "X"), "dx", selected, x, row, cell, true, false);
            addField(tr("gui.gensokyou.doll_terminal.offset_y", "Y"), "dy", selected, x + cell + 4, row, cell, true, false);
            addField(tr("gui.gensokyou.doll_terminal.offset_z", "Z"), "dz", selected, x + (cell + 4) * 2, row, cell, true, false);
            row += 38;
            addButton(tr("gui.gensokyou.doll_editor.use_held_marker", "使用手持标记"), x, row, w, 19,
                    ButtonStyle.NORMAL, "button", this::useMarker, true, null);
            row += 24;
            if (action.startsWith("menu")) {
                int idW = Math.max(50, w * 2 / 3);
                addField(tr("gui.gensokyou.doll_editor.item_id", "物品 ID"), "id", selected, x, row, idW, false, false);
                addField(tr("gui.gensokyou.doll_editor.count", "数量"), "count", selected, x + idW + 4, row,
                        Math.max(32, w - idW - 4), true, false);
                row += 38;
                addButton(tr("gui.gensokyou.doll_terminal.furnace_slot", "熔炉槽位") + " · " + value(selected, "slot"), x, row, w, 19,
                        ButtonStyle.NORMAL, "button", () -> { int slot = parseInt(value(selected, "slot"), 0); selected.addProperty("slot", (slot + 1) % 3); refreshWidgets(); }, true, null);
                row += 23;
            } else {
                addButton(tr("gui.gensokyou.doll_editor.filter", "物品筛选") + " · " + item(selected), x, row, w, 20,
                        ButtonStyle.NORMAL, "button", () -> minecraft.setScreen(new DollFilterScreen(this, s -> {
                            selected.addProperty("filter", s);
                            filterNames.clear();
                            refreshWidgets();
                        })), true, null);
                row += 24;
                addField(tr("gui.gensokyou.doll_editor.count", "数量"), "count", selected, x, row, w, true, false);
                row += 38;
            }
        } else if (action.equals("repeat")) {
            addField(tr("gui.gensokyou.doll_editor.times", "重复次数"), "times", selected, x, row, w, true, false);
        } else if (action.equals("wait")) {
            addField(tr("gui.gensokyou.doll_editor.ticks", "等待刻数"), "ticks", selected, x, row, w, true, false);
        } else if (action.equals("notify")) {
            addField(tr("gui.gensokyou.doll_editor.text", "通知内容"), "text", selected, x, row, w, false, false);
        } else if (action.equals("swap")) {
            addField(tr("gui.gensokyou.doll_editor.slot", "背包格位（1–9）"), "slot", selected, x, row, w, true, false);
            addButton(tr("gui.gensokyou.doll_terminal.hand", "执行手") + " · " + ("left".equals(value(selected, "hand"))
                    ? tr("gui.gensokyou.doll_editor.hand_left", "左手") : tr("gui.gensokyou.doll_editor.hand_right", "右手")),
                    x, row + 38, w, 20, ButtonStyle.NORMAL, "button", () -> {
                        selected.addProperty("hand", "left".equals(value(selected, "hand")) ? "right" : "left");
                        refreshWidgets();
                    }, true, null);
        } else if (action.equals("craft")) {
            addField(tr("gui.gensokyou.doll_editor.recipe_id", "配方 ID"), "id", selected, x, row, w, false, false);
            addField(tr("gui.gensokyou.doll_editor.count", "数量"), "count", selected, x, row + 38, w, true, false);
        }
        if (row > bottom) hint = tr("gui.gensokyou.doll_terminal.scroll_settings", "向下滚动查看全部设置");
    }

    private void buildTaskWidgets() {
        if (fullLayout || overlay == Overlay.DIRECTORY) {
            Box box = directoryBounds();
            int left = box.x() + 12;
            addButton(tr("gui.gensokyou.doll_terminal.new_task", "＋ 编排新任务"), left, box.y() + 31,
                    box.w() - 24, 26, ButtonStyle.PRIMARY, "button-new", () -> changePage(Page.EDITOR), true, null);
            int y = box.y() + 64;
            for (int i = 0; i < FILTERS.length; i++) {
                final int index = i;
                String text = tr("gui.gensokyou.doll_terminal.filter." + FILTERS[i], FILTERS[i]);
                addButton(text, left, y + i * 29, box.w() - 24, 25, ButtonStyle.TASK, "task-button",
                        () -> {
                            taskFilter = index;
                            taskScroll = 0;
                            if (selectedTask >= 0 && filteredTasks().stream().noneMatch(id -> Integer.parseInt(id) == selectedTask))
                                selectedTask = -1;
                        }, true, null);
            }
            if (!fullLayout) buildOverlayClose(box);
        }
        Box center = taskCenterBounds();
        int searchY = center.y() + 45;
        taskSearch = addSearch(center.x() + Math.max(6, center.w() / 2), searchY,
                Math.max(50, center.w() / 2 - 84), 18, tr("gui.gensokyou.doll_terminal.search_tasks", "搜索任务"),
                currentTaskQuery, value -> currentTaskQuery = value);
        addButton(tr("gui.gensokyou.doll_terminal.pause_all", "全部暂停"), center.x() + center.w() - 70,
                searchY - 1, 63, 20, ButtonStyle.DISABLED, "task-button-pause", () -> { }, false,
                "gui.gensokyou.doll_terminal.not_connected");
        if (fullLayout || overlay == Overlay.DETAIL) {
            Box box = detailBounds();
            addButton(tr("gui.gensokyou.doll_terminal.let_wait", "让他先等等"), box.x() + 16, box.y() + box.h() - 74,
                    box.w() - 32, 20, ButtonStyle.DISABLED, "task-button-pause", () -> { }, false,
                    "gui.gensokyou.doll_terminal.not_connected");
            addButton(tr("gui.gensokyou.doll_terminal.stop", "停止"), box.x() + 16, box.y() + box.h() - 49,
                    box.w() - 32, 20, ButtonStyle.DISABLED, "task-button-stop", () -> { }, false,
                    "gui.gensokyou.doll_terminal.not_connected");
            addButton(tr("gui.gensokyou.doll_terminal.run_log", "查看本轮记录"), box.x() + 16, box.y() + box.h() - 24,
                    box.w() - 32, 20, ButtonStyle.DISABLED, "task-button", () -> { }, false,
                    "gui.gensokyou.doll_terminal.not_connected");
            if (!fullLayout) buildOverlayClose(box);
        }
    }

    private void buildOverlayClose(Box box) {
        addButton("×", box.x() + box.w() - 25, box.y() + 6, 18, 17, ButtonStyle.NORMAL, "button", () -> {
            overlay = Overlay.NONE;
            refreshWidgets();
        }, true, null);
    }

    private TerminalButton addButton(String text, int x, int y, int w, int h, ButtonStyle style,
                                     String art, Runnable action, boolean enabled, String tooltipKey) {
        TerminalButton button = new TerminalButton(x, y, Math.max(1, w), Math.max(1, h), text, style, art, action);
        button.active = enabled;
        button.tooltipKey = tooltipKey;
        addRenderableWidget(button);
        return button;
    }

    private EditBox addSearch(int x, int y, int w, int h, String hint, String value, java.util.function.Consumer<String> changed) {
        Box box = new Box(x, y, Math.max(42, w), h);
        inputBoxes.add(box);
        EditBox edit = new EditBox(font, x + 5, y + 4, Math.max(32, w - 10), Math.max(9, h - 7), Component.literal(hint));
        edit.setMaxLength(96);
        edit.setBordered(false);
        edit.setTextColor(INK);
        edit.setTextColorUneditable(MUTED);
        edit.setHint(Component.literal(hint));
        edit.setValue(value == null ? "" : value);
        edit.setResponder(changed);
        addRenderableWidget(edit);
        return edit;
    }

    private void addField(String title, String key, JsonObject target, int x, int y, int w, boolean numeric, boolean allowBlank) {
        int labelW = Math.max(24, Math.min(w, font.width(title)));
        fieldLabels.add(new TextAt(title, x, y, labelW, MUTED));
        Box box = new Box(x, y + 11, Math.max(26, w), 18);
        inputBoxes.add(box);
        EditBox edit = new EditBox(font, box.x() + 4, box.y() + 4, Math.max(18, box.w() - 8), 10, Component.literal(title));
        edit.setBordered(false);
        edit.setMaxLength(numeric ? 8 : 160);
        edit.setTextColor(INK);
        edit.setTextColorUneditable(MUTED);
        edit.setValue(value(target, key));
        if (numeric) edit.setFilter(s -> s.matches("-?[0-9]{0,6}"));
        edit.setResponder(s -> {
            if (s.isEmpty() && allowBlank) target.remove(key);
            else if (!numeric) target.addProperty(key, s);
            else try { target.addProperty(key, Integer.parseInt(s)); }
            catch (NumberFormatException ex) { target.remove(key); }
        });
        addRenderableWidget(edit);
    }

    private final List<TextAt> fieldLabels = new ArrayList<>();
    private record TextAt(String text, int x, int y, int maxWidth, int color) { }

    private void changePage(Page next) {
        if (page == next) return;
        page = next;
        overlay = Overlay.NONE;
        refreshWidgets();
    }

    private void toggleOverlay(Overlay next) {
        overlay = overlay == next ? Overlay.NONE : next;
        refreshWidgets();
    }

    private Box paletteBounds() { return fullLayout ? libraryBox : libraryBox; }
    private Box settingsBounds() { return fullLayout ? settingsBox : settingsBox; }
    private Box directoryBounds() { return taskDirectoryBox; }
    private Box taskCenterBounds() { return taskCenterBox; }
    private Box detailBounds() { return taskDetailBox; }

    private void updatePaletteWidgets() {
        Box box = paletteBounds();
        String query = paletteSearch == null ? currentPaletteQuery : paletteSearch.getValue();
        int baseY = box.y() + 31 + 49;
        int visible = Math.max(1, (box.y() + box.h() - baseY - 24) / 39);
        List<String> shown = new ArrayList<>();
        for (String op : GROUPS[group]) if (label(op).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))) shown.add(op);
        paletteScroll = Math.clamp(paletteScroll, 0, Math.max(0, shown.size() - visible));
        for (String op : OPS) {
            TerminalButton b = paletteButtons.get(op);
            if (b == null) continue;
            int index = shown.indexOf(op) - paletteScroll;
            b.visible = index >= 0 && index < visible;
            if (b.visible) b.setY(baseY + index * 39);
        }
    }

    private List<String> filteredTasks() {
        List<String> result = new ArrayList<>();
        if (!preview) return result;
        String query = taskSearch == null ? currentTaskQuery : taskSearch.getValue();
        query = query.toLowerCase(Locale.ROOT);
        for (int i = 0; i < DEMO_TASKS.length; i++) {
            DemoTask task = DEMO_TASKS[i];
            if (taskFilter > 0 && !matchesFilter(task.state(), FILTERS[taskFilter])) continue;
            String name = demoName(task).toLowerCase(Locale.ROOT);
            if (!query.isBlank() && !name.contains(query)) continue;
            result.add(Integer.toString(i));
        }
        return result;
    }

    private static boolean matchesFilter(String state, String filter) {
        return switch (filter) {
            case "attention" -> state.equals("attention");
            case "running" -> state.equals("running");
            case "queued" -> state.equals("queued");
            case "paused" -> state.equals("paused");
            case "stopped" -> state.equals("stopped");
            case "completed" -> state.equals("completed");
            default -> true;
        };
    }

    private String demoName(DemoTask task) {
        return tr(task.nameKey(), task.nameKey());
    }

    private String stateLabel(String state) {
        return tr("gui.gensokyou.doll_terminal.state." + state, state);
    }

    private void submit(boolean dispatch) {
        if (dispatch) {
            try {
                DollProgram.compile(score.doc, Integer.MAX_VALUE);
                if (score.doc.getAsJsonArray("steps").isEmpty()) {
                    hint = tr("gui.gensokyou.doll_terminal.empty_dispatch", "请先添加一个步骤。");
                    return;
                }
            } catch (IllegalArgumentException ex) {
                hint = tr("gui.gensokyou.doll_terminal.dispatch_failed", "无法派遣：") + ex.getMessage();
                return;
            }
        }
        submit.accept(score.doc.toString(), dispatch);
    }

    private void add(String operation, DollScore.Row destination) {
        if (destination == null) destination = insertion();
        JsonObject block = score.add(operation, destination);
        select(block);
        hint = tr("gui.gensokyou.doll_terminal.added", "已添加步骤：") + label(operation);
    }

    private DollScore.Row insertion() {
        if (cursor != null) return cursor;
        List<DollScore.Row> rows = score.rows();
        return rows.isEmpty() ? null : rows.get(rows.size() - 1);
    }

    private void select(JsonObject block) {
        selected = block;
        DollScore.Row row = score.locate(block);
        cursor = row == null ? null : new DollScore.Row(row.lane(), row.at() + 1, row.depth(), null);
        if (row != null && op(block).equals("repeat")) {
            var body = block.getAsJsonArray("body");
            if (body != null) cursor = new DollScore.Row(body, body.size(), row.depth() + 1, null);
        }
        fieldLabels.clear();
        if (!fullLayout) overlay = Overlay.SETTINGS;
        refreshWidgets();
    }

    private void delete() {
        DollScore.Row row = score.locate(selected);
        if (row == null) return;
        score.remove(row);
        selected = null;
        cursor = null;
        hint = tr("gui.gensokyou.doll_editor.deleted", "已删除步骤，可撤销。");
        refreshWidgets();
    }

    private void undo() {
        if (!score.canUndo()) return;
        score.undo();
        selected = null;
        cursor = null;
        hint = tr("gui.gensokyou.doll_terminal.undone", "已撤销上一次更改。");
        refreshWidgets();
    }

    private void reorder(int direction) {
        DollScore.Row current = score.locate(selected);
        if (current == null || current.gap()) return;
        List<DollScore.Row> siblings = new ArrayList<>();
        for (DollScore.Row row : score.rows()) if (row.lane() == current.lane() && !row.gap()) siblings.add(row);
        int index = -1;
        for (int i = 0; i < siblings.size(); i++) if (siblings.get(i).block() == selected) index = i;
        int destination = index + direction;
        if (index < 0 || destination < 0 || destination >= siblings.size()) return;
        DollScore.Row target = siblings.get(destination);
        int insertAt = direction < 0 ? target.at() : target.at() + 1;
        if (score.move(current, new DollScore.Row(current.lane(), insertAt, current.depth(), null))) {
            cursor = null;
            refreshWidgets();
        }
    }

    private void useMarker() {
        var offset = JobMarkerHelper.heldOffset(minecraft.player, core);
        if (offset.isEmpty()) {
            hint = tr("gui.gensokyou.doll_editor.marker_missing", "请先用标记器点选目标，再拿在手中。");
            return;
        }
        var pos = offset.get();
        selected.addProperty("dx", pos.getX());
        selected.addProperty("dy", pos.getY());
        selected.addProperty("dz", pos.getZ());
        refreshWidgets();
    }

    private String item(JsonObject node) {
        if (node.has("filter")) {
            return filterNames.computeIfAbsent(value(node, "filter"), encoded -> {
                try {
                    var filter = com.bitsson.gensokyou.ritual.doll.DollItemFilter.decode(
                            net.minecraft.nbt.TagParser.parseTag(encoded), minecraft.level.registryAccess()).orElseThrow();
                    if (filter.selectorKind() == com.bitsson.gensokyou.ritual.doll.DollItemFilter.SelectorKind.ITEM_TAG)
                        return "#" + filter.selectorId().getPath();
                    ItemStack stack = filter.sampleSnapshot();
                    return stack.isEmpty() ? BuiltInRegistries.ITEM.get(filter.selectorId()).getDescription().getString()
                            : stack.getHoverName().getString();
                } catch (Exception ex) { return tr("gui.gensokyou.doll_terminal.invalid_filter", "无效筛选"); }
            });
        }
        ResourceLocation id = ResourceLocation.tryParse(value(node, "id"));
        return id == null ? value(node, "id") : BuiltInRegistries.ITEM.getOptional(id)
                .map(item -> item.getDescription().getString()).orElse(id.toString());
    }

    private String summary(JsonObject block) {
        String count = value(block, "count");
        return switch (op(block)) {
            case "repeat" -> tr("gui.gensokyou.doll_terminal.summary.repeat", "重复 %s 次").formatted(value(block, "times"));
            case "wait" -> tr("gui.gensokyou.doll_terminal.summary.wait", "等待 %s 刻").formatted(value(block, "ticks"));
            case "notify" -> value(block, "text");
            case "swap" -> tr("gui.gensokyou.doll_terminal.summary.swap", "背包 %s 格切换手持").formatted(value(block, "slot"));
            case "craft" -> tr("gui.gensokyou.doll_terminal.summary.craft", "制作 %s ×%s").formatted(item(block), count);
            case "menu_take", "menu_put" -> item(block) + " ×" + count;
            default -> item(block) + " ×" + count;
        };
    }

    private static String glyph(String op) {
        return switch (op) {
            case "take", "menu_take" -> "glyph-take";
            case "put", "menu_put" -> "glyph-put";
            case "swap", "craft" -> "glyph-move";
            case "wait", "repeat" -> "glyph-wait";
            default -> "glyph-notify";
        };
    }

    private void drawNine(GuiGraphics g, String name, int x, int y, int w, int h, int capX, int capY) {
        int[] size = artSize(name);
        int sx = Math.min(capX, size[0] / 2);
        int sy = Math.min(capY, size[1] / 2);
        int sourceW = size[0] - sx * 2;
        int sourceH = size[1] - sy * 2;
        int left = Math.min(sx, w / 2), right = Math.min(sx, w - left);
        int top = Math.min(sy, h / 2), bottom = Math.min(sy, h - top);
        int[] dx = {x, x + left, x + w - right};
        int[] dy = {y, y + top, y + h - bottom};
        int[] dw = {left, Math.max(0, w - left - right), right};
        int[] dh = {top, Math.max(0, h - top - bottom), bottom};
        int[] sxs = {0, sx, size[0] - sx};
        int[] sys = {0, sy, size[1] - sy};
        int[] sw = {sx, sourceW, sx};
        int[] sh = {sy, sourceH, sy};
        for (int row = 0; row < 3; row++) for (int col = 0; col < 3; col++) {
            if (dw[col] <= 0 || dh[row] <= 0 || sw[col] <= 0 || sh[row] <= 0) continue;
            g.blit(art(name), dx[col], dy[row], dw[col], dh[row], sxs[col], sys[row], sw[col], sh[row], size[0], size[1]);
        }
    }

    private void drawArt(GuiGraphics g, String name, int x, int y, int w, int h) {
        int[] size = artSize(name);
        g.blit(art(name), x, y, w, h, 0, 0, size[0], size[1], size[0], size[1]);
    }

    private void drawPanel(GuiGraphics g, String frame, Box box) {
        g.fill(box.x(), box.y(), box.x() + box.w(), box.y() + box.h(), PAPER);
        drawNine(g, frame, box.x(), box.y(), box.w(), box.h(), 20, 19);
    }

    private void drawHeader(GuiGraphics g) {
        g.fill(outerX - 2, outerY - 2, outerX + outerW + 2, outerY + outerH + 2, 0xff4a3527);
        g.fill(outerX, outerY, outerX + outerW, outerY + outerH, PAPER);
        g.fill(outerX, outerY, outerX + outerW, outerY + headerH, 0xff503226);
        for (int x = outerX; x < outerX + outerW; x += 64) drawArt(g, "header-cloth", x, outerY, Math.min(64, outerX + outerW - x), headerH);
        int identityW = fullLayout ? 136 : Math.min(112, outerW / 3);
        int identityH = fullLayout ? 42 : 35;
        drawArt(g, "identity", outerX + 4, outerY + 5, identityW, identityH);
        int navX = outerX + identityW + 10;
        int navW = fullLayout ? 66 : Math.max(48, Math.min(60, (outerW - identityW - 28) / 2));
        int toolEnd = navX + 2 * navW + 5;
        int stateX = outerX + outerW - 144;
        int drapeLeft = toolEnd + 5;
        int drapeRight = width > 500 ? stateX - 4 : outerX + outerW - 4;
        if (drapeRight > drapeLeft + 24) {
            drawArt(g, "header-drapery", drapeLeft, outerY + 4, drapeRight - drapeLeft, Math.min(headerH - 3, 40));
            int stainedW = Math.min(126, drapeRight - drapeLeft - 8);
            if (stainedW > 40) drawArt(g, "stained-glass", drapeLeft + (drapeRight - drapeLeft - stainedW) / 2,
                    outerY + 4, stainedW, Math.min(36, headerH - 6));
        }
        int titleX = outerX + 34;
        drawText(g, tr("gui.gensokyou.doll_editor.title", "七色人形操演阵"), titleX, outerY + 18,
                Math.max(30, identityW - 40), 0xffffedc5, true);
        if (width > 500) {
            drawArt(g, "global-state", stateX, outerY + 5, 138, 46);
            String global = preview
                    ? tr("gui.gensokyou.doll_terminal.global.preview", "演示 · 人形 5/%s · 缓存 960万").formatted(previewDollCount)
                    : tr("gui.gensokyou.doll_terminal.global.unknown", "仪式状态 · —   人形 —/—   灵力 —");
            drawText(g, global, stateX + 20, outerY + 20, 110, 0xfffff0d1, true);
        }
        g.fill(outerX, outerY + headerH - 2, outerX + outerW, outerY + headerH, GOLD);
    }

    private void drawEditorPage(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (fullLayout) {
            drawPanel(g, "frame-library", libraryBox);
            drawPanel(g, "frame-settings", settingsBox);
        } else {
            drawCanvasBase(g, canvasBox);
            if (overlay == Overlay.LIBRARY) drawPanel(g, "frame-library", paletteBounds());
            if (overlay == Overlay.SETTINGS) drawPanel(g, "frame-settings", settingsBounds());
        }
        if (fullLayout) drawCanvasBase(g, canvasBox);
        drawEditorPalette(g);
        drawEditorCanvas(g);
        if (fullLayout || overlay == Overlay.SETTINGS) drawEditorSettings(g);
        drawEditorFooter(g);
    }

    private void drawEditorPalette(GuiGraphics g) {
        if (!(fullLayout || overlay == Overlay.LIBRARY)) return;
        Box box = paletteBounds();
        drawText(g, tr("gui.gensokyou.doll_terminal.working_cards", "工作卡片"), box.x() + 14, box.y() + 14, box.w() - 28, INK, true);
        String[] groups = {tr("gui.gensokyou.doll_terminal.category.behavior", "行为"), tr("gui.gensokyou.doll_terminal.category.flow", "流程")};
        for (int i = 0; i < 2; i++) {
            int x = box.x() + 10 + i * Math.max(36, (box.w() - 23) / 2);
            g.fill(x, box.y() + 59, x + Math.max(34, (box.w() - 23) / 2 - 2), box.y() + 60,
                    group == i ? GOLD : 0xffddcba8);
            drawText(g, groups[i], x, box.y() + 54, Math.max(34, (box.w() - 23) / 2 - 2),
                    group == i ? INK : MUTED, group == i);
        }
        int listTop = box.y() + 31 + 49;
        int visible = Math.max(1, (box.y() + box.h() - listTop - 24) / 39);
        List<String> shown = new ArrayList<>();
        String query = paletteSearch == null ? currentPaletteQuery : paletteSearch.getValue();
        for (String op : GROUPS[group]) if (label(op).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))) shown.add(op);
        for (int i = 0; i < shown.size() && i < visible; i++) {
            String op = shown.get(i);
            TerminalButton button = paletteButtons.get(op);
            if (button != null) {
                int y = listTop + i * 39;
                button.setY(y);
            }
        }
        int footer = box.y() + box.h() - 31;
        drawText(g, tr("gui.gensokyou.doll_terminal.flow_legend", "流程 · 顺序执行"), box.x() + 10, footer,
                box.w() - 20, MUTED, false);
        if (box.h() > 180) drawText(g, tr("gui.gensokyou.doll_terminal.palette_hint", "选择卡片后，在画布中编辑"),
                box.x() + 10, footer + 11, box.w() - 20, MUTED, false);
    }

    private void drawCanvasBase(GuiGraphics g, Box box) {
        if (!fullLayout && overlay != Overlay.NONE) {
            if (overlay == Overlay.LIBRARY) drawCanvasRegion(g, canvasBox);
            else if (overlay == Overlay.SETTINGS) drawCanvasRegion(g, canvasBox);
            else if (overlay == Overlay.DIRECTORY || overlay == Overlay.DETAIL) drawCanvasRegion(g, canvasBox);
            return;
        }
        drawCanvasRegion(g, box);
    }

    private void drawCanvasRegion(GuiGraphics g, Box box) {
        g.fill(box.x(), box.y(), box.x() + box.w(), box.y() + box.h(), 0xffefe5d1);
        int toolbar = fullLayout ? 30 : 25;
        g.fill(box.x() + 4, box.y() + toolbar, box.x() + box.w() - 4, box.y() + box.h() - 25, 0xfff7f0df);
        Box viewport = canvasViewport(box);
        drawArt(g, "canvas-paper", viewport.x(), viewport.y(), viewport.w(), viewport.h());
        if (viewport.w() > 130 && viewport.h() > 100) {
            drawArt(g, "star-chart", viewport.x() + 9, viewport.y() + 40, 54, 72);
            drawArt(g, "star-chart", viewport.x() + viewport.w() - 68, viewport.y() + viewport.h() - 94, 50, 62);
        }
        drawNine(g, "stage", viewport.x(), viewport.y(), viewport.w(), viewport.h(), 22, 42);
        drawText(g, tr("gui.gensokyou.doll_terminal.canvas_flow_hint", "流程从「开始」沿线执行"),
                viewport.x() + 38, viewport.y() + Math.min(45, viewport.h() / 4), Math.max(40, viewport.w() - 76), MUTED, false);
        drawText(g, tr("gui.gensokyou.doll_terminal.draft", "草稿"), box.x() + 12, box.y() + 9, box.w() - 24, MUTED, false);
        drawText(g, score.doc.get("name").getAsString(), box.x() + 48, box.y() + 9, Math.max(20, box.w() - 165), INK, true);
        int statusY = box.y() + box.h() - 20;
        g.fill(box.x() + 4, statusY - 2, box.x() + box.w() - 4, statusY - 1, 0xffd4c09b);
        drawText(g, hint.isBlank() ? tr("gui.gensokyou.doll_terminal.canvas_status", "连接检查 · v1 顺序视图") : hint,
                box.x() + 10, statusY + 3, Math.max(40, box.w() - 20), MUTED, false);
    }

    private Box canvasViewport(Box box) {
        int top = fullLayout ? 31 : 26;
        int bottom = 24;
        return new Box(box.x() + 5, box.y() + top, Math.max(30, box.w() - 10), Math.max(35, box.h() - top - bottom));
    }

    private void drawEditorCanvas(GuiGraphics g) {
        if (!fullLayout && overlay != Overlay.NONE) return;
        Box view = canvasViewport(canvasBox);
        nodeHits.clear();
        List<DollScore.Row> rows = score.rows();
        int centerX = view.x() + view.w() / 2;
        int startY = view.y() + 34;
        g.enableScissor(view.x(), view.y(), view.x() + view.w(), view.y() + view.h());
        drawArt(g, "start", centerX - 29, startY - 12, 58, 43);
        drawText(g, tr("gui.gensokyou.doll_terminal.start", "开始"), centerX - 18, startY + 7, 36, INK, true);
        int currentY = startY + 47 - canvasScroll;
        int total = 47;
        int rowIndex = 0;
        for (DollScore.Row row : rows) {
            int h = row.gap() ? 24 : 54;
            int indent = Math.min(28, row.depth() * 12);
            int cardW = Math.max(100, Math.min(244, view.w() - 54 - indent));
            int cardX = centerX - cardW / 2 + indent / 2;
            Box rect = new Box(cardX, currentY, cardW, h);
            nodeHits.add(new NodeHit(row, rect));
            if (currentY + h > view.y() && currentY < view.y() + view.h()) {
                int wireColor = row.depth() == 0 ? 0xffb88fc2 : 0xffd29c64;
                g.fill(centerX - 1, currentY - 13, centerX + 2, currentY, wireColor);
                if (row.depth() > 0) g.fill(view.x() + 17 + row.depth() * 5, currentY, view.x() + 19 + row.depth() * 5, currentY + h, 0xffc7a36d);
                if (row.gap()) {
                    drawNine(g, "card-value", rect.x(), rect.y(), rect.w(), rect.h(), 14, 12);
                    drawText(g, row.depth() > 0
                                    ? tr("gui.gensokyou.doll_terminal.add_loop", "＋ 添加到循环内")
                                    : tr("gui.gensokyou.doll_terminal.add_step", "＋ 添加主流程步骤"),
                            rect.x() + 8, rect.y() + 9, rect.w() - 16, MUTED, false);
                    if (cursor != null && cursor.lane() == row.lane() && cursor.at() == row.at())
                        g.fill(rect.x() + 5, rect.y() + rect.h() - 3, rect.x() + rect.w() - 5, rect.y() + rect.h() - 1, GOLD);
                } else {
                    boolean storage = op(row.block()).equals("put") || op(row.block()).startsWith("menu");
                    drawNine(g, storage ? "card-storage" : "card-action", rect.x(), rect.y(), rect.w(), rect.h(), 16, 16);
                    if (row.block() == selected) g.fill(rect.x() + 5, rect.y() + 3, rect.x() + 8, rect.y() + h - 3, VIOLET);
                    drawArt(g, glyph(op(row.block())), rect.x() + 12, rect.y() + 9, 16, 16);
                    drawText(g, label(op(row.block())), rect.x() + 34, rect.y() + 8, rect.w() - 44, INK, true);
                    drawText(g, summary(row.block()), rect.x() + 34, rect.y() + 26, rect.w() - 45, MUTED, false);
                    String order = String.format(Locale.ROOT, "%02d", ++rowIndex);
                    drawText(g, order, rect.x() + rect.w() - 24, rect.y() + 8, 18, GOLD, false);
                }
            }
            currentY += h + 13;
            total += h + 13;
        }
        g.fill(centerX - 1, startY + 35, centerX + 2, Math.max(startY + 35, Math.min(currentY - canvasScroll, view.y() + view.h())), 0xffb88fc2);
        int endY = currentY + 4;
        if (endY > view.y() && endY < view.y() + view.h() - 25) {
            drawArt(g, "end", centerX - 42, endY, 84, 31);
            drawText(g, tr("gui.gensokyou.doll_terminal.end", "本轮结束"), centerX - 29, endY + 10, 58, INK, true);
        }
        g.disableScissor();
        canvasScroll = Math.clamp(canvasScroll, 0, Math.max(0, total - view.h() + 64));
    }

    private void drawEditorSettings(GuiGraphics g) {
        Box box = settingsBounds();
        drawText(g, tr("gui.gensokyou.doll_terminal.task_settings", "任务设置"), box.x() + 13, box.y() + 14, box.w() - 26, INK, true);
        drawText(g, tr("gui.gensokyou.doll_terminal.run_mode", "运行方式"), box.x() + 12, box.y() + 95,
                box.w() - 24, MUTED, false);
        g.fill(box.x() + 10, box.y() + 124, box.x() + box.w() - 10, box.y() + 125, 0xffdfcda9);
        if (selected == null) {
            drawText(g, tr("gui.gensokyou.doll_terminal.select_step", "选中一张卡片以编辑参数"),
                    box.x() + 12, box.y() + 145, box.w() - 24, MUTED, false);
        } else {
            drawText(g, label(op(selected)), box.x() + 12, box.y() + 135, box.w() - 24, VIOLET, true);
            drawText(g, tr("gui.gensokyou.doll_terminal.parameter_settings", "卡片参数"), box.x() + 12,
                    box.y() + 150, box.w() - 24, MUTED, false);
        }
        if (box.h() > 175) {
            drawText(g, tr("gui.gensokyou.doll_terminal.estimate", "运行预估"), box.x() + 12, box.y() + box.h() - 55,
                    box.w() - 24, MUTED, true);
            drawText(g, tr("gui.gensokyou.doll_terminal.estimate_unknown", "复杂度 —   ·   每轮耗灵 —"), box.x() + 12,
                    box.y() + box.h() - 39, box.w() - 24, MUTED, false);
        }
        for (TextAt label : fieldLabels) drawText(g, label.text(), label.x(), label.y(), label.maxWidth(), label.color(), false);
        if (selected == null && fullLayout && score.canUndo()) {
            addUndoHint(g, box);
        }
    }

    private void addUndoHint(GuiGraphics g, Box box) {
        drawText(g, tr("gui.gensokyou.doll_terminal.undo_available", "可撤销上一步"), box.x() + 12,
                box.y() + box.h() - 18, box.w() - 24, MUTED, false);
    }

    private void drawEditorFooter(GuiGraphics g) {
        g.fill(outerX + 5, footerY, outerX + outerW - 5, footerY + 1, GOLD);
        if (hint.isBlank()) drawText(g, tr("gui.gensokyou.doll_terminal.revision", "草稿 · 修订 %s").formatted(revision),
                outerX + 10, footerY + 10, 140, MUTED, false);
        else drawText(g, hint, outerX + 10, footerY + 10, Math.max(20, outerW / 3), MUTED, false);
    }

    private void drawTaskPage(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (fullLayout) {
            drawPanel(g, "frame-directory", taskDirectoryBox);
            drawPanel(g, "frame-detail", taskDetailBox);
            g.fill(taskCenterBox.x(), taskCenterBox.y(), taskCenterBox.x() + taskCenterBox.w(), taskCenterBox.y() + taskCenterBox.h(), 0xfffaf6e9);
            drawNine(g, "frame-directory", taskCenterBox.x(), taskCenterBox.y(), taskCenterBox.w(), taskCenterBox.h(), 15, 14);
        } else {
            drawCanvasRegion(g, taskCenterBox);
        }
        drawTaskCenter(g, mouseX, mouseY);
        if (fullLayout || overlay == Overlay.DIRECTORY) {
            if (!fullLayout) drawPanel(g, "frame-directory", directoryBounds());
            drawTaskDirectory(g);
        }
        if (fullLayout || overlay == Overlay.DETAIL) {
            if (!fullLayout) drawPanel(g, "frame-detail", detailBounds());
            drawTaskDetail(g);
        }
    }

    private void drawTaskDirectory(GuiGraphics g) {
        if (!(fullLayout || overlay == Overlay.DIRECTORY)) return;
        Box box = directoryBounds();
        drawText(g, tr("gui.gensokyou.doll_terminal.task_directory", "任务目录"), box.x() + 13, box.y() + 14,
                box.w() - 26, INK, true);
        for (int i = 0; i < FILTERS.length; i++) {
            int y = box.y() + 64 + i * 29;
            String icon = switch (FILTERS[i]) {
                case "attention" -> "medal-red"; case "running" -> "medal-green";
                case "paused" -> "medal-blue"; case "completed" -> "medal-violet"; default -> "medal-gold";
            };
            drawArt(g, icon, box.x() + 14, y + 1, 14, 20);
            if (taskFilter == i) g.fill(box.x() + 9, y + 24, box.x() + box.w() - 9, y + 25, GOLD);
        }
    }

    private void drawTaskCenter(GuiGraphics g, int mouseX, int mouseY) {
        Box box = taskCenterBounds();
        int cardY = box.y() + 8;
        int gap = 4;
        int cardW = Math.max(48, (box.w() - 20 - 2 * gap) / 3);
        drawNine(g, "summary-running", box.x() + 7, cardY, cardW, 43, 16, 12);
        drawNine(g, "summary-idle", box.x() + 7 + cardW + gap, cardY, cardW, 43, 16, 12);
        drawNine(g, "summary-attention", box.x() + 7 + 2 * (cardW + gap), cardY, cardW, 43, 16, 12);
        String runCount = preview ? "5" : "—";
        String idleCount = preview ? Integer.toString(Math.max(0, previewDollCount - 5)) : "—";
        String alertCount = preview ? "1" : "—";
        drawText(g, tr("gui.gensokyou.doll_terminal.summary.running", "运行中") + "  " + runCount,
                box.x() + 8, cardY + 17, cardW, 0xff527c49, true);
        drawText(g, tr("gui.gensokyou.doll_terminal.summary.idle", "空闲核心") + "  " + idleCount,
                box.x() + 8 + cardW + gap, cardY + 17, cardW, 0xff4d7f96, true);
        drawText(g, tr("gui.gensokyou.doll_terminal.summary.attention", "需要处理") + "  " + alertCount,
                box.x() + 8 + 2 * (cardW + gap), cardY + 17, cardW, 0xffa76050, true);
        int toolbarY = box.y() + 45;
        drawText(g, tr("gui.gensokyou.doll_terminal.all_tasks", "全部任务"), box.x() + 10, toolbarY + 6,
                Math.max(35, box.w() / 3), INK, true);
        drawText(g, preview ? "9" : "—", box.x() + 72, toolbarY + 6, 28, MUTED, false);
        taskListBox = new Box(box.x() + 8, box.y() + 78, box.w() - 16,
                Math.max(20, taskStandBox.y() - (box.y() + 78) - 5));
        g.fill(taskListBox.x(), taskListBox.y(), taskListBox.x() + taskListBox.w(), taskListBox.y() + 1, 0xffdfcda9);
        int rowY = taskListBox.y() + 4;
        List<String> filtered = filteredTasks();
        int rowH = 38;
        int visible = Math.max(1, taskListBox.h() / rowH);
        taskScroll = Math.clamp(taskScroll, 0, Math.max(0, filtered.size() - visible));
        for (int i = 0; i < visible && i + taskScroll < filtered.size(); i++) {
            int index = Integer.parseInt(filtered.get(i + taskScroll));
            DemoTask task = DEMO_TASKS[index];
            int y = rowY + i * rowH;
            boolean selectedRow = selectedTask == index;
            g.fill(taskListBox.x() + 1, y, taskListBox.x() + taskListBox.w() - 1, y + rowH - 3,
                    selectedRow ? 0xfff5ecd8 : 0xfffffaef);
            g.fill(taskListBox.x() + 1, y, taskListBox.x() + taskListBox.w() - 1, y + 1,
                    selectedRow ? GOLD : 0xffe7d9bd);
            String name = demoName(task);
            drawText(g, name, taskListBox.x() + 7, y + 5, Math.max(60, taskListBox.w() - 126), INK, true);
            drawText(g, tr(task.stepKey(), "当前步骤"), taskListBox.x() + 7, y + 20,
                    Math.max(52, taskListBox.w() - 126), MUTED, false);
            drawArt(g, badge(task.state()), taskListBox.x() + taskListBox.w() - 112, y + 7, 46, 24);
            drawText(g, stateLabel(task.state()), taskListBox.x() + taskListBox.w() - 109, y + 14, 42, INK, false);
            String coreName = task.core() == 0 ? tr("gui.gensokyou.doll_terminal.unassigned", "待分派") : "核心 " + task.core();
            drawText(g, coreName, taskListBox.x() + taskListBox.w() - 61, y + 14, 54, MUTED, false);
        }
        if (!preview || filtered.isEmpty()) {
            drawText(g, tr("gui.gensokyou.doll_terminal.empty_tasks", "尚无已创建任务"), taskListBox.x() + 8,
                    taskListBox.y() + 21, taskListBox.w() - 16, MUTED, false);
            drawText(g, tr("gui.gensokyou.doll_terminal.empty_tasks_hint", "在操形页保存并管理当前草稿"),
                    taskListBox.x() + 8, taskListBox.y() + 36, taskListBox.w() - 16, MUTED, false);
        }
        drawCorePool(g);
    }

    private void drawCorePool(GuiGraphics g) {
        Box box = taskStandBox;
        drawNine(g, "core-tray", box.x(), box.y(), box.w(), box.h(), 15, 15);
        drawText(g, tr("gui.gensokyou.doll_terminal.doll_pool", "人形运行核心"), box.x() + 10, box.y() + 6,
                box.w() - 20, INK, true);
        drawText(g, preview
                        ? tr("gui.gensokyou.doll_terminal.pool_count", "运行 5 · 空闲 %s").formatted(Math.max(0, previewDollCount - 5))
                        : tr("gui.gensokyou.doll_terminal.pool_unknown", "运行 — · 空闲 —"),
                box.x() + Math.max(74, box.w() / 2), box.y() + 6, Math.max(35, box.w() / 2 - 8), MUTED, false);
        int capacity = Math.max(1, (box.w() - 18) / 29);
        int first = dollScroll * capacity;
        int shown = Math.min(capacity, Math.max(0, previewDollCount - first));
        int startX = box.x() + 8;
        int y = box.y() + 22;
        for (int i = 0; preview && i < shown; i++) {
            int number = first + i;
            int x = startX + i * 29;
            String sprite = AVATARS[number % AVATARS.length];
            drawArt(g, number % 4 == 0 ? "task-stand-busy" : "task-stand-idle", x, y, 27, 27);
            drawArt(g, "avatar-" + sprite, x + 5, y + 1, 17, 24);
            drawText(g, String.format(Locale.ROOT, "%02d", number + 1), x + 3, y + 29, 21,
                    number % 4 == 0 ? GREEN : MUTED, number % 4 == 0);
        }
        if (!preview) drawText(g, tr("gui.gensokyou.doll_terminal.pool_empty", "部署的人形将显示在这里"),
                box.x() + 12, box.y() + 28, box.w() - 24, MUTED, false);
        if (preview && previewDollCount > capacity) drawText(g, (dollScroll + 1) + " / " + ((previewDollCount + capacity - 1) / capacity),
                box.x() + box.w() - 34, box.y() + 7, 27, MUTED, false);
    }

    private void drawTaskDetail(GuiGraphics g) {
        Box box = detailBounds();
        drawText(g, tr("gui.gensokyou.doll_terminal.task_detail", "任务详情"), box.x() + 13, box.y() + 14,
                box.w() - 26, INK, true);
        if (!preview || selectedTask < 0 || selectedTask >= DEMO_TASKS.length) {
            drawText(g, tr("gui.gensokyou.doll_terminal.select_task", "选择一项任务查看详情"),
                    box.x() + 12, box.y() + 47, box.w() - 24, MUTED, false);
            return;
        }
        DemoTask task = DEMO_TASKS[selectedTask];
        drawText(g, demoName(task), box.x() + 13, box.y() + 42, box.w() - 26, INK, true);
        drawText(g, tr("gui.gensokyou.doll_terminal.task_number", "任务 #%s · 执行一次").formatted(selectedTask + 1),
                box.x() + 13, box.y() + 60, box.w() - 26, MUTED, false);
        int actionTop = box.y() + box.h() - 78;
        int cardY = box.y() + 72 - detailScroll;
        g.enableScissor(box.x() + 7, box.y() + 69, box.x() + box.w() - 7, actionTop - 2);
        g.fill(box.x() + 9, cardY, box.x() + box.w() - 9, cardY + 42, SURFACE);
        drawArt(g, "portrait-frame", box.x() + 14, cardY + 5, 31, 31);
        drawArt(g, "avatar-" + AVATARS[task.core() % AVATARS.length], box.x() + 21, cardY + 5, 17, 29);
        drawText(g, tr("gui.gensokyou.doll_terminal.doll_number", "人形 %02d").formatted(task.core() == 0 ? 5 : task.core()),
                box.x() + 51, cardY + 9, box.w() - 65, INK, true);
        drawText(g, stateLabel(task.state()), box.x() + 51, cardY + 24, box.w() - 65, GREEN, false);
        int handsY = cardY + 47;
        drawText(g, tr("gui.gensokyou.doll_terminal.left_hand", "左手"), box.x() + 12, handsY,
                (box.w() - 30) / 2, MUTED, false);
        drawText(g, tr("gui.gensokyou.doll_terminal.right_hand", "右手"), box.x() + box.w() / 2 + 2, handsY,
                (box.w() - 28) / 2, MUTED, false);
        drawItemSlot(g, box.x() + 12, handsY + 11, stack("minecraft:iron_ingot"));
        drawItemSlot(g, box.x() + box.w() / 2 + 2, handsY + 11, stack("minecraft:emerald"));
        int inventoryY = handsY + 37;
        drawText(g, tr("gui.gensokyou.doll_terminal.inventory", "随身背包"), box.x() + 12, inventoryY,
                box.w() - 24, MUTED, false);
        for (int i = 0; i < 9; i++) {
            ItemStack stack = i == task.inventorySeed() ? stack("minecraft:diamond")
                    : (i == (task.inventorySeed() + 3) % 9 ? stack("minecraft:torch") : ItemStack.EMPTY);
            drawItemSlot(g, box.x() + 12 + i * 15, inventoryY + 13, stack, 13);
        }
        int progressY = inventoryY + 31;
        drawText(g, tr("gui.gensokyou.doll_terminal.current_step", "当前步骤") + " · "
                        + tr(task.stepKey(), "步骤"), box.x() + 12, progressY, box.w() - 24, MUTED, false);
        detailScroll = Math.clamp(detailScroll, 0, Math.max(0, progressY + 12 - actionTop));
        g.disableScissor();
    }

    private ItemStack stack(String id) {
        ResourceLocation location = ResourceLocation.parse(id);
        return BuiltInRegistries.ITEM.getOptional(location).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    private void drawItemSlot(GuiGraphics g, int x, int y, ItemStack stack) {
        drawItemSlot(g, x, y, stack, 18);
    }

    private void drawItemSlot(GuiGraphics g, int x, int y, ItemStack stack, int size) {
        g.fill(x, y, x + size, y + size, 0xfff4ead7);
        g.fill(x, y, x + size, y + 1, 0xffc9b38b);
        g.fill(x, y + size - 1, x + size, y + size, 0xffc9b38b);
        g.fill(x, y, x + 1, y + size, 0xffc9b38b);
        g.fill(x + size - 1, y, x + size, y + size, 0xffc9b38b);
        if (!stack.isEmpty()) g.renderItem(stack, x + (size - 16) / 2, y + (size - 16) / 2);
    }

    private static String badge(String state) {
        return switch (state) {
            case "running" -> "badge-running"; case "attention" -> "badge-attention";
            case "queued" -> "badge-waiting"; case "paused" -> "badge-paused";
            case "completed" -> "badge-completed"; default -> "badge-stopped";
        };
    }

    private void drawText(GuiGraphics g, String text, int x, int y, int maxWidth, int color, boolean bold) {
        if (text == null || text.isEmpty() || maxWidth <= 0) return;
        String visible = font.plainSubstrByWidth(text, maxWidth);
        if (bold) g.drawString(font, Component.literal(visible).withStyle(style -> style.withBold(true)), x, y, color, false);
        else g.drawString(font, visible, x, y, color, false);
    }

    private static int parseInt(String value, int fallback) {
        try { return Integer.parseInt(value); } catch (RuntimeException ex) { return fallback; }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        drawHeader(graphics);
        if (page == Page.EDITOR) drawEditorPage(graphics, mouseX, mouseY, partialTick);
        else drawTaskPage(graphics, mouseX, mouseY, partialTick);
        if (page == Page.EDITOR && (fullLayout || overlay == Overlay.LIBRARY)) updatePaletteWidgets();
        for (var renderable : renderables) renderable.render(graphics, mouseX, mouseY, partialTick);
        for (var renderable : renderables) {
            if (renderable instanceof DollEditorScreen.TerminalButton button && button.visible
                    && button.tooltipKey != null && mouseX >= button.getX() && mouseX < button.getX() + button.getWidth()
                    && mouseY >= button.getY() && mouseY < button.getY() + button.getHeight()) {
                graphics.renderTooltip(font, Component.translatable(button.tooltipKey), mouseX, mouseY);
                break;
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button != 0) return false;
        if (page == Page.EDITOR && (fullLayout || overlay == Overlay.NONE)) {
            NodeHit hit = nodeAt(mouseX, mouseY);
            if (hit != null) {
                pressX = mouseX;
                pressY = mouseY;
                movingNode = !hit.row().gap();
                draggingNode = false;
                if (hit.row().gap()) {
                    cursor = hit.row();
                    selected = null;
                    fieldLabels.clear();
                    refreshWidgets();
                } else if (selected != hit.row().block()) select(hit.row().block());
                return true;
            }
        } else if (page == Page.TASKS && preview && (fullLayout || overlay == Overlay.NONE)) {
            if (taskListBox.contains(mouseX, mouseY)) {
                List<String> filtered = filteredTasks();
                int row = (int) ((mouseY - taskListBox.y() - 4) / 38) + taskScroll;
                if (row >= 0 && row < filtered.size()) {
                    selectedTask = Integer.parseInt(filtered.get(row));
                    detailScroll = 0;
                }
                if (!fullLayout) overlay = Overlay.DETAIL;
                refreshWidgets();
                return true;
            }
        }
        return false;
    }

    private NodeHit nodeAt(double x, double y) {
        if (!canvasViewport(canvasBox).contains(x, y)) return null;
        for (NodeHit hit : nodeHits) if (hit.box().contains(x, y)) return hit;
        return null;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && movingNode) {
            draggingNode |= Math.abs(mouseX - pressX) + Math.abs(mouseY - pressY) > 5;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && movingNode) {
            if (draggingNode) {
                NodeHit target = nodeAt(mouseX, mouseY);
                NodeHit source = nodeAt(pressX, pressY);
                if (source != null && target != null && !source.row().gap()) {
                    int insertion = target.row().gap() ? target.row().at()
                            : target.row().at() + (mouseY > target.box().y() + target.box().h() / 2 ? 1 : 0);
                    if (score.move(source.row(), new DollScore.Row(target.row().lane(), insertion, target.row().depth(), null))) {
                        selected = source.row().block();
                        cursor = null;
                        refreshWidgets();
                    }
                }
            }
            movingNode = false;
            draggingNode = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (page == Page.EDITOR) {
            if ((fullLayout || overlay == Overlay.LIBRARY) && paletteBounds().contains(mouseX, mouseY)) {
                paletteScroll = Math.max(0, paletteScroll - (int) Math.signum(deltaY));
                return true;
            }
            if ((fullLayout || overlay == Overlay.NONE) && canvasViewport(canvasBox).contains(mouseX, mouseY)) {
                canvasScroll = Math.max(0, canvasScroll - (int) (deltaY * 24));
                return true;
            }
        } else {
            if (taskListBox.contains(mouseX, mouseY)) {
                taskScroll = Math.max(0, taskScroll - (int) Math.signum(deltaY));
                return true;
            }
            if (taskStandBox.contains(mouseX, mouseY)) {
                dollScroll = Math.max(0, dollScroll - (int) Math.signum(deltaY));
                return true;
            }
            if (preview && (fullLayout || overlay == Overlay.DETAIL) && detailBounds().contains(mouseX, mouseY)) {
                detailScroll = Math.max(0, detailScroll - (int) (deltaY * 18));
                return true;
            }
            if ((fullLayout || overlay == Overlay.DIRECTORY) && directoryBounds().contains(mouseX, mouseY)) return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && overlay != Overlay.NONE) {
            overlay = Overlay.NONE;
            refreshWidgets();
            return true;
        }
        if (!(getFocused() instanceof EditBox)) {
            if (keyCode == GLFW.GLFW_KEY_DELETE && selected != null) { delete(); return true; }
            if (hasControlDown() && keyCode == GLFW.GLFW_KEY_Z && score.canUndo()) { undo(); return true; }
            if (preview && keyCode == GLFW.GLFW_KEY_F6) {
                previewDollCount = previewDollCount == 16 ? 32 : previewDollCount == 32 ? 64 : 16;
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private final class TerminalButton extends Button {
        private final ButtonStyle style;
        private final String artName;
        private final Runnable action;
        private String icon;
        private String operation;
        private String tooltipKey;

        TerminalButton(int x, int y, int w, int h, String text, ButtonStyle style, String artName, Runnable action) {
            super(x, y, w, h, Component.literal(text), button -> action.run(), supplier -> supplier.get());
            this.style = style;
            this.artName = artName;
            this.action = action;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (!visible) return;
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            if (style == ButtonStyle.PALETTE) drawNine(graphics, artName, x, y, w, h, 13, 12);
            else {
                String image = style == ButtonStyle.TAB ? (page == Page.TASKS && getMessage().getString().equals(tr("gui.gensokyou.doll_terminal.tab.tasks", "任务"))
                        ? "tab-task" : page == Page.EDITOR && getMessage().getString().equals(tr("gui.gensokyou.doll_terminal.tab.editor", "操形"))
                        ? "tab-editor" : artName)
                        : artName;
                int[] size = artSize(image);
                drawNine(graphics, image, x, y, w, h, Math.min(12, size[0] / 4), Math.min(8, size[1] / 4));
            }
            if (isHoveredOrFocused() && active) graphics.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0x22fff2c9);
            if (!active) graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0x557a725e);
            if (style == ButtonStyle.PALETTE && icon != null) {
                drawArt(graphics, icon, x + 8, y + Math.max(6, (h - 16) / 2), 15, 16);
                drawText(graphics, getMessage().getString(), x + 28, y + Math.max(7, (h - 9) / 2), w - 34,
                        active ? INK : MUTED, true);
            } else {
                int color = active ? INK : 0xff9f947f;
                int textY = y + Math.max(2, (h - 9) / 2);
                drawText(graphics, getMessage().getString(), x + 4, textY, w - 8, color, style == ButtonStyle.PRIMARY || isHoveredOrFocused());
            }
        }
    }
}
