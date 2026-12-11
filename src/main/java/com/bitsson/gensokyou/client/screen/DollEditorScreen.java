package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.Gensokyou;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.AbstractWidget;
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
    private static final String[] FILTERS = {"all", "attention", "running", "queued", "paused", "stopped", "completed"};
    private static final String[] AVATARS = {"red", "blue", "green", "gold", "pink", "violet"};

    private enum Page { TASKS, EDITOR }
    private enum Overlay { NONE, LIBRARY, SETTINGS, DIRECTORY, DETAIL }
    private enum ButtonStyle { NORMAL, PRIMARY, TAB, TASK }
    private record Box(int x, int y, int w, int h) {
        boolean contains(double px, double py) { return px >= x && px < x + w && py >= y && py < y + h; }
    }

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
            Map.entry("avatar-doll-red", new int[]{18, 32}), Map.entry("avatar-doll-blue", new int[]{18, 32}),
            Map.entry("avatar-doll-green", new int[]{18, 32}), Map.entry("avatar-doll-gold", new int[]{18, 32}),
            Map.entry("avatar-doll-pink", new int[]{18, 32}), Map.entry("avatar-doll-violet", new int[]{18, 32}),
            Map.entry("search", new int[]{151, 26}), Map.entry("spool", new int[]{37, 31}),
            Map.entry("glyph-take", new int[]{14, 16}), Map.entry("glyph-put", new int[]{15, 15}),
            Map.entry("glyph-move", new int[]{15, 16}), Map.entry("glyph-wait", new int[]{15, 16}),
            Map.entry("glyph-notify", new int[]{15, 16}), Map.entry("avatar-red", new int[]{18, 32}),
            Map.entry("avatar-blue", new int[]{18, 32}), Map.entry("avatar-green", new int[]{18, 32}),
            Map.entry("avatar-gold", new int[]{18, 32}), Map.entry("avatar-pink", new int[]{18, 32}),
            Map.entry("avatar-violet", new int[]{18, 32})
    );

    private final boolean preview;
    private final DollLocalTasks localTasks;
    private record TaskHit(Box box, Box region, int taskId, String action) { }
    private record CoreHit(Box box, int number) { }
    private final List<TaskHit> taskHits = new ArrayList<>();
    private final List<CoreHit> coreHits = new ArrayList<>();
    private Box taskDetailScrollBox;
    private Box allCoresHit;
    private int taskDetailContentHeight;
    private int taskDirectoryScroll;
    private Box taskDirectoryScrollBox;
    private long taskNoticeUntil;
    private record InputSurface(Box box, Box clip) { }
    private final Map<AbstractWidget, Box> widgetClips = new HashMap<>();
    private final List<InputSurface> inputBoxes = new ArrayList<>();
    private Box buildingClip;

    private Page page = Page.EDITOR;
    private Overlay overlay = Overlay.NONE;
    private int outerX, outerY, outerW, outerH, headerH, bodyTop, bodyBottom, footerY;
    private Box libraryBox, canvasBox, settingsBox, taskDirectoryBox, taskCenterBox, taskDetailBox, taskStandBox, taskListBox;
    private EditBox taskSearch;
    private int taskScroll, dollScroll, detailScroll;
    private int selectedTask = 2;
    private int taskFilter;
    private int previewDollCount = 16;
    private String hint = "";
    private String currentTaskQuery = "";
    private boolean fullLayout;
    private boolean desktopLayout;
    private DollTerminalArt desktopArt;
    private final Map<Page, Overlay> pagePanels = new java.util.EnumMap<>(Page.class);
    private final DollGraphEditor graphEditor;
    private final Map<Integer, String> taskGraphs = new HashMap<>();

    public DollEditorScreen(BlockPos core, int revision, String program) {
        this(core, revision, program, (ignoredProgram, ignoredDispatch) -> {}, false);
    }

    public DollEditorScreen(BlockPos core, int revision, String program, BiConsumer<String, Boolean> submit) {
        this(core, revision, program, submit, false);
    }

    public DollEditorScreen(BlockPos core, int revision, String program, BiConsumer<String, Boolean> submit, boolean preview) {
        super(Component.translatable("gui.gensokyou.doll_terminal.title"));
        this.preview = preview;
        this.localTasks = new DollLocalTasks(new DollScore(program).doc.toString());
        this.graphEditor = new DollGraphEditor(core, program, preview, this::createGraphTask, () -> {
            overlay = Overlay.NONE;
            pagePanels.put(Page.EDITOR, Overlay.NONE);
        });
    }

    private void createGraphTask(String name, boolean shift) {
        String snapshot = graphEditor.snapshot();
        int id = createLocalTask(name, shift);
        taskGraphs.put(id, snapshot);
    }

    /** Immutable serialized snapshot, suitable for a local task's execution version. */
    public String graphSnapshot() { return graphEditor.snapshot(); }

    /** Task-page bridge: review the captured execution graph, or compose an independent copy. */
    public void openTaskGraph(int id, String name, boolean copy) {
        String snapshot = taskGraphs.computeIfAbsent(id, ignored -> {
            String source = localTaskSource(id);
            try {
                if (JsonParser.parseString(source).getAsJsonObject().has("nodes")) return source;
            } catch (RuntimeException ignoredSource) { }
            return DollGraph.example().json();
        });
        graphEditor.open(snapshot, name, !copy);
        if (!copy) graphEditor.executionStep(localTaskStep(id));
        page = Page.EDITOR;
        overlay = Overlay.NONE;
        pagePanels.put(Page.EDITOR, Overlay.NONE);
        refreshWidgets();
    }

    public void newGraphDraft() {
        graphEditor.newDraft();
        page = Page.EDITOR;
        overlay = Overlay.NONE;
        pagePanels.put(Page.EDITOR, Overlay.NONE);
        refreshWidgets();
    }

    /** Used only by the opt-in client preview to inspect each task-pool size. */
    public void previewSetDollCount(int count) {
        if (!preview) return;
        previewDollCount = count == 32 || count == 64 ? count : 16;
        localTasks.setCoreCount(previewDollCount);
    }

    /** Selects a preview step without altering its v1 structure. */
    public void previewSelectFirstStep() {
        if (!preview) return;
        graphEditor.selectFirst();
    }

    /** Used only by the opt-in client preview to select the task-manager page. */
    public void previewSelectTasks() {
        if (!preview) return;
        page = Page.TASKS;
        selectedTask = 2;
        overlay = Overlay.NONE;
        if (minecraft != null && minecraft.screen == this) refreshWidgets();
    }

    public void previewOpenLibrary() {
        if (!preview) return;
        page = Page.EDITOR;
        overlay = Overlay.LIBRARY;
        if (minecraft != null && minecraft.screen == this) refreshWidgets();
    }

    public void previewOpenTaskDetail() {
        if (!preview) return;
        page = Page.TASKS;
        if (localTasks.find(selectedTask) == null) selectedTask = 2;
        overlay = Overlay.DETAIL;
        if (minecraft != null && minecraft.screen == this) refreshWidgets();
    }

    public void previewOpenTaskDirectory() {
        if (!preview) return;
        page = Page.TASKS;
        overlay = Overlay.DIRECTORY;
        if (minecraft != null && minecraft.screen == this) refreshWidgets();
    }

    /** Exercises the real widget handlers in the opt-in client acceptance run. */
    public boolean previewClickHeader(String key) {
        if (!preview) return false;
        if (width < 384 && key.startsWith("open_")) key += "_compact";
        String expected = tr("gui.gensokyou.doll_terminal." + key, key);
        return previewClickButtonText(expected);
    }

    public boolean previewClickEditorGroup(int index) {
        if (!preview || index < 0 || index > 1) return false;
        graphEditor.setCategory(index);
        return true;
    }

    public boolean previewSearchPalette(String query) {
        if (!preview) return false;
        graphEditor.setSearch(query);
        return true;
    }

    public boolean previewClickPaletteCard(String operation) {
        return preview && graphEditor.clickPalette(operation);
    }

    public boolean previewClickUndo() {
        if (!preview) return false;
        graphEditor.undo();
        return true;
    }

    public boolean previewSearchTasks(String query) {
        if (!preview) return false;
        currentTaskQuery = query;
        if (taskSearch != null) taskSearch.setValue(query);
        else refreshWidgets();
        return true;
    }

    public boolean previewClickTaskRow(int visibleIndex) {
        if (!preview || taskListBox == null || visibleIndex < 0) return false;
        int x = taskListBox.x() + Math.min(20, taskListBox.w() / 2);
        int y = taskListBox.y() + 4 + visibleIndex * taskRowHeight() + 12;
        return clickAt(x, y);
    }

    public boolean previewClickTaskFilter(String filter) {
        if (!preview) return false;
        int index = java.util.Arrays.asList(FILTERS).indexOf(filter);
        if (index < 0) return false;
        return previewClickButtonText(taskFilterLabel(index));
    }

    public boolean previewClickComposeNewTask() {
        if (!preview) return false;
        return previewClickButtonText(tr("gui.gensokyou.doll_terminal.new_task", "＋ 编排新任务"));
    }

    public int previewVisibleTaskCount() { return preview ? filteredTasks().size() : 0; }
    public int previewVisibleCardCount() {
        return preview ? graphEditor.paletteCount() : 0;
    }
    public int previewStepCount() {
        return preview ? graphEditor.cardCount() : 0;
    }
    public int previewSelectedTask() { return preview ? selectedTask : -1; }
    public String previewDraftJson() { return preview ? graphEditor.snapshot() : ""; }

    public record PreviewPoint(double x, double y) { }
    public record PreviewGraphView(double zoom, String search, Map<String, PreviewPoint> controls,
                                   Map<String, PreviewPoint> cards, Map<String, PreviewPoint> ports,
                                   Map<String, List<PreviewPoint>> wires) { }

    /** Read-only hit coordinates and last rendered wire paths for the opt-in input probe. */
    public PreviewGraphView previewGraphView() {
        if (!preview || page != Page.EDITOR) throw new IllegalStateException("Graph preview is not active");
        return graphEditor.previewView();
    }

    private boolean previewClickButtonText(String expected) {
        if (page == Page.EDITOR && graphEditor.clickText(expected)) return true;
        for (var renderable : renderables) {
            if (renderable instanceof TerminalButton button && button.visible
                    && button.getMessage().getString().equals(expected)) return click(button);
        }
        return false;
    }

    private boolean click(TerminalButton button) {
        if (!button.active) {
            clickAt(button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0);
            return false;
        }
        return clickAt(button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0);
    }

    public PreviewPoint previewMousePoint(PreviewPoint designPoint) {
        return new PreviewPoint(viewport.mouseX(designPoint.x()), viewport.mouseY(designPoint.y()));
    }

    private boolean clickAt(double x, double y) {
        x = viewport.mouseX(x);
        y = viewport.mouseY(y);
        boolean handled = mouseClicked(x, y, 0);
        mouseReleased(x, y, 0);
        return handled;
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

    private DollTerminalViewport viewport;

    private void computeLayout() {
        viewport = new DollTerminalViewport(minecraft.getWindow());
        desktopLayout = fullLayout = true;
        outerX = outerY = 0;
        outerW = DollTerminalViewport.WIDTH;
        outerH = DollTerminalViewport.HEIGHT;
        headerH = 78;
        bodyTop = outerY + headerH;
        bodyBottom = outerY + outerH - 5;
        footerY = bodyBottom;
        int leftW = 158;
        int editorRight = 216;
        int taskRight = editorRight + 16;
        int left = outerX + 5;
        int centerX = left + leftW + 5;
        int bodyH = bodyBottom - bodyTop;
        libraryBox = new Box(left, bodyTop, leftW, bodyH);
        canvasBox = new Box(centerX, bodyTop, outerW - leftW - editorRight - 20, bodyH);
        settingsBox = new Box(canvasBox.x() + canvasBox.w() + 5, bodyTop, editorRight, bodyH);
        taskDirectoryBox = libraryBox;
        taskCenterBox = new Box(centerX, bodyTop, outerW - leftW - taskRight - 20, bodyH);
        taskDetailBox = new Box(taskCenterBox.x() + taskCenterBox.w() + 5, bodyTop, taskRight, bodyH);
        int poolH = 108;
        taskStandBox = new Box(taskCenterBox.x() + 14, bodyBottom - poolH - 10, taskCenterBox.w() - 28, poolH);
        taskListBox = new Box(taskCenterBox.x() + 14, bodyTop + 185, taskCenterBox.w() - 28,
                Math.max(20, taskStandBox.y() - (bodyTop + 185) - 12));
    }

    private int identityWidth() {
        return fullLayout ? 136 : width < 384 ? 78 : Math.min(112, outerW / 3);
    }

    private int tabWidth() {
        return fullLayout ? 66 : width < 384 ? 50 : Math.max(48, Math.min(60, (outerW - identityWidth() - 28) / 2));
    }

    private int panelButtonWidth() {
        return width < 384 ? 34 : 43;
    }

    private int panelButtonGap() {
        return width < 384 ? 3 : 2;
    }

    private void refreshWidgets() {
        setFocused(null);
        clearWidgets();
        widgetClips.clear();
        inputBoxes.clear();
        if (taskSearch != null) currentTaskQuery = taskSearch.getValue();
        taskSearch = null;
        if (page == Page.EDITOR) {
            if (desktopArt == null) desktopArt = new DollTerminalArt(minecraft);
            if (desktopLayout) {
                int tabY = outerY + 10;
                addButton(tr("gui.gensokyou.doll_terminal.tab.tasks", "任务"), outerX + 248, tabY, 130, 58,
                        ButtonStyle.TAB, "tab-task", () -> changePage(Page.TASKS), true, null);
                addButton(tr("gui.gensokyou.doll_terminal.tab.editor", "操形"), outerX + 386, tabY, 130, 58,
                        ButtonStyle.TAB, "tab-editor", () -> changePage(Page.EDITOR), true, null);
            } else addHeaderWidgets();
            graphEditor.configure(graphRect(libraryBox), graphRect(canvasBox), graphRect(settingsBox), desktopLayout, fullLayout,
                    overlay == Overlay.LIBRARY, overlay == Overlay.SETTINGS);
            graphEditor.init(minecraft, outerW, outerH);
            return;
        }
        if (desktopLayout) {
            if (desktopArt == null) desktopArt = new DollTerminalArt(minecraft);
            buildDesktopWidgets();
            return;
        }
        addHeaderWidgets();
        buildTaskWidgets();
        for (var entry : widgetClips.entrySet()) {
            var widget = entry.getKey();
            var bounds = entry.getValue();
            widget.visible = widget.getY() + widget.getHeight() > bounds.y()
                    && widget.getY() < bounds.y() + bounds.h();
        }
    }

    private void buildDesktopWidgets() {
        clearWidgets();
        widgetClips.clear();
        inputBoxes.clear();
        taskSearch = null;

        int tabY = outerY + 10;
        addButton(tr("gui.gensokyou.doll_terminal.tab.tasks", "任务"), outerX + 248, tabY, 130, 58,
                ButtonStyle.TAB, "tab-task", () -> changePage(Page.TASKS), true, null);
        addButton(tr("gui.gensokyou.doll_terminal.tab.editor", "操形"), outerX + 386, tabY, 130, 58,
                ButtonStyle.TAB, "tab-editor", () -> changePage(Page.EDITOR), true, null);

        buildDesktopTaskWidgets();
    }

    private void buildDesktopTaskWidgets() {
        configureTaskRegions();
        buildTaskDirectoryWidgets(true);
        buildTaskToolbarWidgets(true);
        buildTaskDetailWidgets(true);
    }

    private int taskRowHeight() { return desktopLayout ? 67 : 38; }

    private void addHeaderWidgets() {
        int identityW = identityWidth();
        int identityH = fullLayout ? 42 : width < 384 ? 24 : 35;
        int navX = outerX + identityW + 10;
        int navW = tabWidth();
        int navH = fullLayout ? 30 : 26;
        addButton(tr("gui.gensokyou.doll_terminal.tab.tasks", "任务"), navX, outerY + 10, navW, navH,
                ButtonStyle.TAB, "tab-task", () -> changePage(Page.TASKS), true, null);
        addButton(tr("gui.gensokyou.doll_terminal.tab.editor", "操形"), navX + navW + 2, outerY + 10, navW, navH,
                ButtonStyle.TAB, "tab-editor", () -> changePage(Page.EDITOR), true, null);
        if (!fullLayout) {
            int toolX = navX + 2 * navW + 8;
            int toolW = panelButtonWidth();
            int toolGap = panelButtonGap();
            if (page == Page.EDITOR) {
                addButton(tr(width < 384 ? "gui.gensokyou.doll_terminal.open_library_compact" : "gui.gensokyou.doll_terminal.open_library",
                                width < 384 ? "卡" : "卡片"), toolX, outerY + 10, toolW, navH,
                        ButtonStyle.NORMAL, "button", () -> toggleOverlay(Overlay.LIBRARY), true, null);
                addButton(tr(width < 384 ? "gui.gensokyou.doll_terminal.open_settings_compact" : "gui.gensokyou.doll_terminal.open_settings",
                                width < 384 ? "设" : "设置"), toolX + toolW + toolGap, outerY + 10, toolW, navH,
                        ButtonStyle.NORMAL, "button", () -> toggleOverlay(Overlay.SETTINGS), true, null);
            } else {
                addButton(tr(width < 384 ? "gui.gensokyou.doll_terminal.open_directory_compact" : "gui.gensokyou.doll_terminal.open_directory",
                                width < 384 ? "目" : "目录"), toolX, outerY + 10, toolW, navH,
                        ButtonStyle.NORMAL, "button", () -> toggleOverlay(Overlay.DIRECTORY), true, null);
                addButton(tr(width < 384 ? "gui.gensokyou.doll_terminal.open_detail_compact" : "gui.gensokyou.doll_terminal.open_detail",
                                width < 384 ? "详" : "详情"), toolX + toolW + toolGap, outerY + 10, toolW, navH,
                        ButtonStyle.NORMAL, "button", () -> toggleOverlay(Overlay.DETAIL), true, null);
            }
        }
    }

    private void buildTaskWidgets() {
        configureTaskRegions();
        if (fullLayout || overlay == Overlay.DIRECTORY) buildTaskDirectoryWidgets(false);
        if (fullLayout || overlay == Overlay.NONE) buildTaskToolbarWidgets(false);
        if (fullLayout || overlay == Overlay.DETAIL) buildTaskDetailWidgets(false);
    }

    private void buildTaskDirectoryWidgets(boolean desktop) {
        Box box = directoryBounds();
        int pad = desktop ? 24 : 12, x = box.x() + pad, w = box.w() - pad * 2;
        addButton(tr("gui.gensokyou.doll_terminal.new_task", "＋ 编排新任务"), x, box.y() + (desktop ? 68 : 31),
                w, desktop ? 42 : 23, ButtonStyle.PRIMARY, "task-button-start", this::composeLocalTask, true, null);
        int top = box.y() + (desktop ? 124 : 62);
        int stride = desktop ? Math.min(48, Math.max(28, (box.h() - 142) / FILTERS.length)) : 23;
        taskDirectoryScrollBox = new Box(x, top, w, Math.max(1, box.y() + box.h() - top - 8));
        int rows = fullLayout ? FILTERS.length : (FILTERS.length + 1) / 2;
        taskDirectoryScroll = Math.clamp(taskDirectoryScroll, 0, Math.max(0, rows * stride - taskDirectoryScrollBox.h()));
        buildingClip = taskDirectoryScrollBox;
        for (int i = 0; i < FILTERS.length; i++) {
            final int index = i;
            int colW = fullLayout ? w : (w - 4) / 2;
            int bx = fullLayout ? x : x + (i % 2) * (colW + 4);
            int by = top - taskDirectoryScroll + (fullLayout ? i : i / 2) * stride;
            addButton(taskFilterLabel(i), bx, by, colW, desktop ? stride - 5 : 21, ButtonStyle.TASK,
                    taskFilter == i ? "task-button-selected" : "task-button", () -> {
                        taskFilter = index;
                        taskScroll = 0;
                        if (!fullLayout) overlay = Overlay.NONE;
                        refreshWidgets();
                    }, true, null);
        }
        buildingClip = null;
        if (!fullLayout) buildOverlayClose(box);
    }

    private String taskFilterLabel(int index) {
        return tr("gui.gensokyou.doll_terminal.filter." + FILTERS[index], FILTERS[index])
                + "  " + localTasks.count(FILTERS[index]);
    }

    private void buildTaskToolbarWidgets(boolean desktop) {
        Box center = taskCenterBounds();
        int pad = desktop ? 14 : 7, pauseW = desktop ? Math.min(74, center.w() / 3) : 63;
        int y = center.y() + (desktop ? 122 : fullLayout ? 50 : 25);
        int searchW = desktop ? Math.min(190, Math.max(96, center.w() / 4))
                : Math.max(42, center.w() - pad * 3 - pauseW);
        int searchX = desktop ? center.x() + center.w() - pad * 2 - pauseW - searchW : center.x() + pad;
        taskSearch = addSearch(searchX, y, searchW, desktop ? 28 : 18,
                tr("gui.gensokyou.doll_terminal.search_tasks", "搜索任务"), currentTaskQuery,
                value -> { currentTaskQuery = value; taskScroll = 0; });
        addButton(tr("gui.gensokyou.doll_terminal.pause_all", "全部暂停"), center.x() + center.w() - pad - pauseW,
                y, pauseW, desktop ? 28 : 20, ButtonStyle.TASK, "task-button-pause", () -> {
                    localTasks.pauseAll();
                    setTaskNotice(localText("paused_all"));
                    refreshWidgets();
                }, localTasks.canPauseAll(), null);
    }

    private void buildTaskDetailWidgets(boolean desktop) {
        Box box = detailBounds();
        DollLocalTasks.Task task = localTasks.find(selectedTask);
        if (task != null) {
            List<String> actions = task.actions();
            int pad = desktop ? 26 : 12, gap = desktop ? 7 : 3;
            int h = desktop ? 31 : 19;
            boolean horizontal = !fullLayout && actions.size() == 3;
            int top = taskActionsTop(box, task);
            for (int i = 0; i < actions.size(); i++) {
                String action = actions.get(i);
                int w = horizontal && i < 2 ? (box.w() - 2 * pad - gap) / 2 : box.w() - 2 * pad;
                if (desktop) w = Math.min(152, w);
                int x = box.x() + pad + (horizontal && i == 1 ? w + gap : 0);
                if (desktop) x = box.x() + (box.w() - w) / 2;
                int y = top + (horizontal ? i / 2 : i) * (h + gap);
                if (desktop) addRenderableWidget(new TaskDetailButton(new Box(x, y, w, h),
                        taskActionLabel(task, action, true), taskActionArt(action),
                        () -> actionOnLocalTask(task.id(), action)));
                else addButton(taskActionLabel(task, action, true), x, y, w, h, ButtonStyle.TASK,
                            taskActionArt(action), () -> actionOnLocalTask(task.id(), action), true, null);
            }
        }
        if (!fullLayout) buildOverlayClose(box);
    }

    private int taskActionsTop(Box box, DollLocalTasks.Task task) {
        int count = task == null ? 0 : task.actions().size();
        int rows = !fullLayout && count == 3 ? 2 : count;
        return box.y() + box.h() - (desktopLayout ? 18 + rows * 38 : 7 + rows * 22);
    }

    private void configureTaskRegions() {
        Box center = taskCenterBounds();
        int pad = desktopLayout ? 14 : 8;
        int listTop = center.y() + (desktopLayout ? 190 : fullLayout ? 92 : 50);
        taskListBox = new Box(center.x() + pad, listTop, center.w() - pad * 2,
                Math.max(20, taskStandBox.y() - listTop - (desktopLayout ? 12 : 4)));
        localTasks.setCoreCount(previewDollCount);
        taskHits.clear();
        coreHits.clear();
        allCoresHit = null;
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
        if (buildingClip != null) widgetClips.put(button, buildingClip);
        button.active = enabled;
        button.tooltipKey = tooltipKey;
        addRenderableWidget(button);
        return button;
    }

    private EditBox addSearch(int x, int y, int w, int h, String hint, String value, java.util.function.Consumer<String> changed) {
        Box box = new Box(x, y, Math.max(42, w), h);
        inputBoxes.add(new InputSurface(box, buildingClip));
        EditBox edit = desktopLayout
                ? new DollTerminalEditBox(font, x + 8, y + 8, Math.max(32, w - 16), Math.max(12, h - 14), Component.literal(hint), 1.35f)
                : new EditBox(font, x + 5, y + 4, Math.max(32, w - 10), Math.max(9, h - 7), Component.literal(hint));
        edit.setMaxLength(96);
        edit.setBordered(false);
        edit.setTextShadow(false);
        edit.setTextColor(INK);
        edit.setTextColorUneditable(MUTED);
        edit.setHint(Component.literal(hint));
        edit.setValue(value == null ? "" : value);
        edit.setResponder(changed);
        addRenderableWidget(edit);
        if (buildingClip != null) widgetClips.put(edit, buildingClip);
        return edit;
    }


    private void changePage(Page next) {
        if (page == next) return;
        if (page == Page.EDITOR) graphEditor.leave();
        pagePanels.put(page, overlay);
        page = next;
        overlay = pagePanels.getOrDefault(next, Overlay.NONE);
        refreshWidgets();
    }

    private void toggleOverlay(Overlay next) {
        overlay = overlay == next ? Overlay.NONE : next;
        pagePanels.put(page, overlay);
        refreshWidgets();
    }

    private Box directoryBounds() { return taskDirectoryBox; }
    private Box taskCenterBounds() { return taskCenterBox; }
    private Box detailBounds() { return taskDetailBox; }
    private static DollGraphEditor.Rect graphRect(Box box) { return new DollGraphEditor.Rect(box.x(), box.y(), box.w(), box.h()); }

    private List<String> filteredTasks() {
        List<String> result = new ArrayList<>();
        String query = taskSearch == null ? currentTaskQuery : taskSearch.getValue();
        query = query.trim().toLowerCase(Locale.ROOT);
        for (DollLocalTasks.Task task : localTasks.all()) {
            if (!DollLocalTasks.matches(task.state(), FILTERS[taskFilter])) continue;
            String name = taskName(task).toLowerCase(Locale.ROOT);
            if (!query.isBlank() && !name.contains(query)) continue;
            result.add(Integer.toString(task.id()));
        }
        return result;
    }

    private String taskName(DollLocalTasks.Task task) {
        return task.translatedName() ? tr(task.name(), task.name()) : task.name();
    }

    private static String localText(String key, Object... arguments) {
        String text = tr("gui.gensokyou.doll_terminal.local." + key, key);
        return arguments.length == 0 ? text : text.formatted(arguments);
    }

    private String stateLabel(String state) {
        return tr("gui.gensokyou.doll_terminal.state." + state, state);
    }

    /** Creates a window-local, unstarted rehearsal and selects it on Tasks. */
    public int createLocalTask(String name, boolean shift) {
        String title = name == null || name.isBlank() ? localText("unnamed") : name.trim();
        String source = graphSnapshot();
        JsonObject graph = JsonParser.parseString(source).getAsJsonObject();
        int steps = graph.has("nodes") ? Math.max(1, graph.getAsJsonArray("nodes").size() - 2) : 1;
        DollLocalTasks.Task task = localTasks.create(title, shift, source, steps);
        selectedTask = task.id();
        taskFilter = 0;
        taskScroll = detailScroll = 0;
        currentTaskQuery = "";
        if (taskSearch != null) taskSearch.setValue("");
        page = Page.TASKS;
        overlay = fullLayout ? Overlay.NONE : Overlay.DETAIL;
        pagePanels.put(Page.TASKS, overlay);
        setTaskNotice(localText("created", title));
        if (minecraft != null && minecraft.screen == this) refreshWidgets();
        return task.id();
    }

    public String localTaskSource(int id) {
        DollLocalTasks.Task task = localTasks.find(id);
        return task == null ? "{}" : task.source();
    }

    public int localTaskStep(int id) {
        DollLocalTasks.Task task = localTasks.find(id);
        return task == null ? 0 : task.step();
    }

    private void composeLocalTask() {
        newGraphDraft();
        hint = localText("new_draft");
    }

    private String taskActionLabel(DollLocalTasks.Task task, String action, boolean detail) {
        if (action.equals("select")) return localText(task.state().equals("attention") ? "action.handle" : "action.view");
        if (action.equals("log")) return tr("gui.gensokyou.doll_terminal.run_log", "查看本轮记录");
        if (action.equals("stop")) return tr("gui.gensokyou.doll_terminal.stop", "停止");
        if (action.equals("pause") && detail) return tr("gui.gensokyou.doll_terminal.let_wait", "让他先等等");
        return localText("action." + action);
    }

    private static String taskActionArt(String action) {
        return switch (action) {
            case "start" -> "task-button-start";
            case "pause", "retry" -> "task-button-pause";
            case "stop" -> "task-button-stop";
            case "continue" -> "task-button-selected";
            default -> "task-button";
        };
    }

    private void actionOnLocalTask(int id, String action) {
        DollLocalTasks.Task task = localTasks.find(id);
        if (task == null) return;
        selectedTask = id;
        if (action.equals("edit") || action.equals("graph")) {
            openTaskGraph(task.id(), taskName(task), action.equals("edit"));
            return;
        } else if (action.equals("log")) {
            List<String> lines = new ArrayList<>();
            lines.add(localText("scope"));
            lines.add(taskName(task) + " · #" + String.format(Locale.ROOT, "%03d", id + 1));
            int index = 0;
            for (DollLocalTasks.Event event : task.events()) {
                String text = tr(event.key(), event.key());
                if (!event.arguments().isEmpty()) text = text.formatted(event.arguments().toArray());
                lines.add(String.format(Locale.ROOT, "%02d", ++index) + "  " + text);
            }
            lines.add(stateLabel(task.state()) + " · " + tr(task.detailKey(), task.detailKey()));
            minecraft.setScreen(new DollLocalTaskDialog(this, localText("log_title"), lines));
            return;
        } else {
            localTasks.setCoreCount(previewDollCount);
            if (localTasks.act(task, action)) setTaskNotice(localText("updated", taskName(task), stateLabel(task.state())));
            detailScroll = 0;
            if (!fullLayout) overlay = Overlay.DETAIL;
        }
        refreshWidgets();
    }

    /** Call after widget dispatch, before the legacy task-row input branch. */
    public boolean taskMouseClicked(double mouseX, double mouseY, int button) {
        if (page != Page.TASKS || button != 0) return false;
        if (!fullLayout && overlay != Overlay.NONE && overlay != Overlay.DETAIL) return false;
        for (TaskHit hit : taskHits) if (hit.box().contains(mouseX, mouseY)) {
            if (!fullLayout && overlay == Overlay.DETAIL && hit.region() != taskDetailScrollBox) continue;
            if (hit.action().equals("select")) {
                selectedTask = hit.taskId();
                detailScroll = 0;
                if (!fullLayout) overlay = Overlay.DETAIL;
                refreshWidgets();
            } else actionOnLocalTask(hit.taskId(), hit.action());
            return true;
        }
        if (!fullLayout && overlay != Overlay.NONE) return false;
        for (CoreHit hit : coreHits) if (hit.box().contains(mouseX, mouseY)) {
            DollLocalTasks.Task task = localTasks.onCore(hit.number());
            if (task != null) {
                selectedTask = task.id();
                detailScroll = 0;
                if (!fullLayout) overlay = Overlay.DETAIL;
                refreshWidgets();
            } else minecraft.setScreen(new DollLocalTaskDialog(this,
                    tr("gui.gensokyou.doll_terminal.core_number", "核心 %s").formatted(hit.number()),
                    List.of(localText("scope"), localText("idle_core"), localText("core_allocation"))));
            return true;
        }
        if (allCoresHit != null && allCoresHit.contains(mouseX, mouseY)) {
            List<String> lines = new ArrayList<>();
            lines.add(localText("scope"));
            lines.add(localText("pool_count", localTasks.busyCount(), localTasks.idleCount()));
            for (int number = 1; number <= localTasks.coreCount(); number++) {
                DollLocalTasks.Task task = localTasks.onCore(number);
                lines.add(String.format(Locale.ROOT, "%02d", number) + "  "
                        + (task == null ? localText("idle") : taskName(task) + " · " + stateLabel(task.state())));
            }
            minecraft.setScreen(new DollLocalTaskDialog(this,
                    tr("gui.gensokyou.doll_terminal.doll_pool", "人形运行核心"), lines));
            return true;
        }
        return false;
    }

    /** Call before the legacy task scroll branches. */
    public boolean taskMouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (page != Page.TASKS) return false;
        if ((fullLayout || overlay == Overlay.DETAIL) && detailBounds().contains(mouseX, mouseY)) {
            int viewportHeight = taskDetailScrollBox == null ? 0 : taskDetailScrollBox.h();
            detailScroll = Math.clamp(detailScroll - (int) (deltaY * (desktopLayout ? 24 : 18)),
                    0, Math.max(0, taskDetailContentHeight - viewportHeight));
            return true;
        }
        if ((fullLayout || overlay == Overlay.DIRECTORY) && taskDirectoryScrollBox != null
                && directoryBounds().contains(mouseX, mouseY)) {
            int rows = fullLayout ? FILTERS.length : (FILTERS.length + 1) / 2;
            int stride = desktopLayout ? Math.min(48, Math.max(28, (directoryBounds().h() - 142) / FILTERS.length)) : 23;
            taskDirectoryScroll = Math.clamp(taskDirectoryScroll - (int) (deltaY * 22),
                    0, Math.max(0, rows * stride - taskDirectoryScrollBox.h()));
            refreshWidgets();
            return true;
        }
        if (!fullLayout && overlay != Overlay.NONE) return false;
        if (taskListBox.contains(mouseX, mouseY)) {
            int visible = Math.max(1, (taskListBox.h() - 4) / taskRowHeight());
            taskScroll = Math.clamp(taskScroll - (int) Math.signum(deltaY), 0, Math.max(0, filteredTasks().size() - visible));
            return true;
        }
        if (taskStandBox.contains(mouseX, mouseY)) {
            dollScroll = Math.max(0, dollScroll - (int) Math.signum(deltaY));
            return true;
        }
        return (fullLayout || overlay == Overlay.DIRECTORY) && directoryBounds().contains(mouseX, mouseY);
    }

    /** Task-row keyboard selection; focused search and buttons keep their own handlers. */
    public boolean taskKeyPressed(int keyCode, int scanCode, int modifiers) {
        if (page != Page.TASKS || getFocused() instanceof AbstractWidget) return false;
        if (!fullLayout && overlay != Overlay.NONE && overlay != Overlay.DETAIL) return false;
        List<String> visible = filteredTasks();
        if (visible.isEmpty()) return false;
        int index = visible.indexOf(Integer.toString(selectedTask));
        if (keyCode == GLFW.GLFW_KEY_DOWN || keyCode == GLFW.GLFW_KEY_UP) {
            int next = Math.clamp(index + (keyCode == GLFW.GLFW_KEY_DOWN ? 1 : -1), 0, visible.size() - 1);
            selectedTask = Integer.parseInt(visible.get(next));
            int shown = Math.max(1, (taskListBox.h() - 4) / taskRowHeight());
            if (next < taskScroll) taskScroll = next;
            if (next >= taskScroll + shown) taskScroll = next - shown + 1;
            detailScroll = 0;
            refreshWidgets();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_SPACE) {
            if (index < 0) selectedTask = Integer.parseInt(visible.getFirst());
            if (!fullLayout) overlay = Overlay.DETAIL;
            detailScroll = 0;
            refreshWidgets();
            return true;
        }
        return false;
    }

    private void drawNine(GuiGraphics g, String name, int x, int y, int w, int h, int capX, int capY) {
        drawSliced(g, name, x, y, w, h, capX, capY, capX, capY);
    }

    private void drawSliced(GuiGraphics g, String name, int x, int y, int w, int h,
                            int leftCap, int topCap, int rightCap, int bottomCap) {
        int[] size = artSize(name);
        int left = Math.min(leftCap, w / 2), right = Math.min(rightCap, w - left);
        int bottom = Math.min(bottomCap, h / 2), top = Math.min(topCap, h - bottom);
        int[] dx = {x, x + left, x + w - right};
        int[] dy = {y, y + top, y + h - bottom};
        int[] dw = {left, Math.max(0, w - left - right), right};
        int[] dh = {top, Math.max(0, h - top - bottom), bottom};
        int[] sxs = {0, leftCap, size[0] - rightCap};
        int[] sys = {0, topCap, size[1] - bottomCap};
        int[] sw = {leftCap, size[0] - leftCap - rightCap, rightCap};
        int[] sh = {topCap, size[1] - topCap - bottomCap, bottomCap};
        DollTerminalArt.blend();
        for (int row = 0; row < 3; row++) for (int col = 0; col < 3; col++) {
            if (dw[col] <= 0 || dh[row] <= 0 || sw[col] <= 0 || sh[row] <= 0) continue;
            g.blit(art(name), dx[col], dy[row], dw[col], dh[row], sxs[col], sys[row], sw[col], sh[row], size[0], size[1]);
        }
        RenderSystem.disableBlend();
    }

    private void drawArt(GuiGraphics g, String name, int x, int y, int w, int h) {
        int[] size = artSize(name);
        DollTerminalArt.blend();
        g.blit(art(name), x, y, w, h, 0, 0, size[0], size[1], size[0], size[1]);
        RenderSystem.disableBlend();
    }

    private void drawPanel(GuiGraphics g, String frame, Box box) {
        g.fill(box.x(), box.y(), box.x() + box.w(), box.y() + box.h(), PAPER);
        int top = frame.equals("frame-settings") || frame.equals("frame-detail") ? 61 : 59;
        int side = frame.equals("frame-settings") || frame.equals("frame-detail") ? 23 : 21;
        drawSliced(g, frame, box.x(), box.y(), box.w(), box.h(), side, top, side, 15);
    }

    private void drawHeader(GuiGraphics g) {
        g.fill(outerX - 2, outerY - 2, outerX + outerW + 2, outerY + outerH + 2, 0xff4a3527);
        g.fill(outerX, outerY, outerX + outerW, outerY + outerH, PAPER);
        g.fill(outerX, outerY, outerX + outerW, outerY + headerH, 0xff503226);
        clip(g, new Box(outerX, outerY, outerW, headerH));
        for (int x = outerX; x < outerX + outerW; x += 64)
            for (int y = outerY; y < outerY + headerH; y += 12) drawArt(g, "header-cloth", x, y, 64, 12);
        g.disableScissor();
        int identityW = identityWidth();
        int identityH = fullLayout ? 42 : width < 384 ? 24 : 35;
        drawArt(g, "identity", outerX + 4, outerY + (fullLayout ? 5 : width < 384 ? 11 : 5), identityW, identityH);
        int navX = outerX + identityW + 10;
        int navW = tabWidth();
        int toolEnd = navX + 2 * navW + (fullLayout ? 5 : 8 + 2 * panelButtonWidth() + panelButtonGap());
        int stateX = outerX + outerW - 144;
        int drapeLeft = toolEnd + 5;
        int drapeRight = width > 500 ? stateX - 4 : outerX + outerW - 4;
        if (drapeRight > drapeLeft + 24) {
            drawFittedArt(g, "stained-glass", new Box(drapeLeft, outerY + 3,
                    drapeRight - drapeLeft, headerH - 5));
        }
        if (fullLayout || width >= 384) {
            int titleX = outerX + 34;
            drawText(g, tr("gui.gensokyou.doll_terminal.title", "七色人形操演阵"), titleX, outerY + 18,
                    Math.max(30, identityW - 40), 0xffffedc5, true);
        }
        if (width > 500) {
            drawArt(g, "global-state", stateX, outerY + 5, 138, 46);
            String global = tr("gui.gensokyou.doll_terminal.header.rehearsal", "本地演练") + " · " + localTasks.coreCount();
            drawText(g, global, stateX + 20, outerY + 20, 110, 0xfffff0d1, true);
        }
        g.fill(outerX, outerY + headerH - 2, outerX + outerW, outerY + headerH, GOLD);
    }

    private void drawDesktop(GuiGraphics g, int mouseX, int mouseY) {
        g.fill(outerX - 2, outerY - 2, outerX + outerW + 2, outerY + outerH + 2, 0xff4a3527);
        g.fill(outerX, outerY, outerX + outerW, outerY + outerH, 0xfff7f0df);
        g.fill(outerX, outerY, outerX + outerW, outerY + headerH, 0xff503226);
        clip(g, new Box(outerX, outerY, outerW, headerH));
        int clothWidth = headerH * 127 / 24;
        for (int x = outerX; x < outerX + outerW; x += clothWidth)
            desktopArt.draw(g, "header-cloth", x, outerY, clothWidth, headerH);
        g.disableScissor();
        desktopArt.draw(g, "identity", outerX + 5, outerY + 6);
        int draperyWidth = (outerW - 490) / 2;
        desktopArt.draw(g, "header-drapery", outerX + 245, outerY + 2, draperyWidth, 73);
        desktopArt.draw(g, "header-drapery", outerX + 245 + draperyWidth, outerY + 2, draperyWidth, 73);
        int glassW = Math.min(249, Math.max(0, outerW - 762));
        int glassX = outerX + (outerW - glassW) / 2 + 78;
        if (glassW > 0) desktopArt.draw(g, "stained-glass", glassX, outerY + 4,
                glassW, Math.max(1, glassW * 69 / 249));
        desktopArt.draw(g, "global-state", outerX + outerW - 242, outerY + 6);
        drawDesktopText(g, tr("gui.gensokyou.doll_terminal.title", "七色人形操演阵"), outerX + 76, outerY + 27,
                160, 0xffffedc5, true, 1.65f);
        int statusX = outerX + outerW - 209;
        drawDesktopText(g, tr("gui.gensokyou.doll_terminal.header.rehearsal", "本地演练"),
                statusX, outerY + 24, 91, 0xfff1d7ab, true, 1.05f);
        drawDesktopText(g, tr("gui.gensokyou.doll_terminal.header.dolls", "人形数：%s/64").formatted(localTasks.coreCount()),
                statusX, outerY + 39, 91, 0xfffff2d6, false, 1.0f);
        g.fill(statusX + 91, outerY + 23, statusX + 92, outerY + 48, 0xff98794c);
        drawDesktopText(g, tr("gui.gensokyou.doll_terminal.header.cache", "灵力缓存"),
                statusX + 100, outerY + 24, 94, 0xfff1d7ab, true, 1.05f);
        drawDesktopText(g, preview ? tr("gui.gensokyou.doll_terminal.header.sample_cache", "960 万 / 1,600 万") : "—",
                statusX + 100, outerY + 39, 99, 0xfffff2d6, false, 1.0f);
        g.fill(outerX, bodyTop - 2, outerX + outerW, bodyTop, 0xffbb9453);

        if (page == Page.EDITOR) graphEditor.render(g, mouseX, mouseY, 0);
        else drawDesktopTasks(g);

    }

    private void drawDesktopTasks(GuiGraphics g) {
        localTasks.setCoreCount(previewDollCount);
        taskHits.clear();
        coreHits.clear();
        desktopArt.sliced(g, "frame-directory", taskDirectoryBox.x(), taskDirectoryBox.y(), taskDirectoryBox.w(), taskDirectoryBox.h());
        desktopArt.sliced(g, "frame-detail", taskDetailBox.x(), taskDetailBox.y(), taskDetailBox.w(), taskDetailBox.h());
        g.fill(taskCenterBox.x(), taskCenterBox.y(), taskCenterBox.x() + taskCenterBox.w(), taskCenterBox.y() + taskCenterBox.h(), 0xfffaf6e9);
        g.renderOutline(taskCenterBox.x(), taskCenterBox.y(), taskCenterBox.w(), taskCenterBox.h(), 0xffc6ad80);
        drawDesktopText(g, tr("gui.gensokyou.doll_terminal.task_directory", "任务目录"), taskDirectoryBox.x() + 34,
                taskDirectoryBox.y() + 24, taskDirectoryBox.w() - 68, INK, true, 1.45f);
        drawDesktopText(g, tr("gui.gensokyou.doll_terminal.task_detail", "任务详情"), taskDetailBox.x() + 34,
                taskDetailBox.y() + 24, taskDetailBox.w() - 68, INK, true, 1.4f);
        drawDesktopTaskCenter(g);
        drawDesktopTaskDetail(g);
    }

    private void drawDesktopTaskCenter(GuiGraphics g) {
        Box box = taskCenterBox;
        int x = box.x() + 14, y = box.y() + 10, gap = Math.min(12, box.w() / 40);
        int cardW = (box.w() - 28 - gap * 2) / 3;
        String[] names = {"summary.running", "summary.idle", "summary.attention"};
        String[] frames = {"summary-running", "summary-idle", "summary-attention"};
        int[] values = {localTasks.busyCount(), localTasks.idleCount(), localTasks.count("attention")};
        int[] colors = {0xff527c49, 0xff4d7f96, 0xffa76050};
        for (int i = 0; i < 3; i++) {
            int cx = x + i * (cardW + gap);
            desktopArt.draw(g, frames[i], cx, y, cardW, 80);
            String title = tr("gui.gensokyou.doll_terminal." + names[i], names[i]);
            String number = Integer.toString(values[i]);
            float labelScale = 1.3f, numberScale = 2.5f;
            int labelW = (int) Math.ceil(font.width(title) * labelScale);
            int numberW = (int) Math.ceil(font.width(number) * numberScale);
            int labelX = cx + (cardW - labelW - numberW - 9) / 2;
            int middleY = y + 49;
            drawDesktopText(g, title, labelX, middleY - 6, labelW + 2, colors[i], false, labelScale);
            drawDesktopText(g, number, labelX + labelW + 9, middleY - 12, numberW + 2, colors[i], false, numberScale);
        }
        drawDesktopText(g, tr("gui.gensokyou.doll_terminal.filter." + FILTERS[taskFilter], FILTERS[taskFilter])
                        + "  " + localText("list_count", filteredTasks().size()), x, box.y() + 129,
                Math.max(60, box.w() / 2 - 20), INK, true, 1.4f);
        drawTaskTableHeading(g, taskListBox);
        drawTaskRows(g, taskListBox);
        drawDesktopCorePool(g);
        drawTaskNotice(g);
    }

    private void drawDesktopCorePool(GuiGraphics g) {
        drawCorePool(g);
    }

    private void drawDesktopTaskDetail(GuiGraphics g) {
        drawTaskDetail(g);
    }

    private void drawDesktopText(GuiGraphics g, String text, int x, int y, int maxWidth, int color,
                                 boolean bold, float scale) {
        if (text == null || text.isEmpty() || maxWidth <= 0) return;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        drawText(g, text, 0, 0, Math.max(1, (int) (maxWidth / scale)), color, bold);
        g.pose().popPose();
    }

    private void drawDesktopButton(GuiGraphics g, TerminalButton button) {
        int x = button.getX(), y = button.getY(), w = button.getWidth(), h = button.getHeight();
        if (button.artName.startsWith("task-button"))
            desktopArt.sliced(g, button.artName, x, y, w, h);
        else if (button.style == ButtonStyle.TAB) {
            boolean tasks = button.artName.equals("tab-task");
            boolean selectedTab = tasks == (page == Page.TASKS);
            desktopArt.draw(g, button.artName, x, y, w, h);
            if (!selectedTab) g.fill(x + 9, y + 9, x + w - 9, y + h - 9, 0x255a4637);
            desktopArt.draw(g, tasks ? "medal-blue" : "tab-quill", x + 16, y + (h - 21) / 2);
            drawDesktopText(g, button.getMessage().getString(), x + 45, y + (h - 13) / 2,
                    w - 55, selectedTab ? INK : MUTED, selectedTab, 1.5f);
            return;
        } else if (button.artName.equals("button-primary") || button.artName.equals("button-new")) {
            desktopArt.sliced(g, button.artName, x, y, w, h);
        } else {
            g.fill(x, y, x + w, y + h, button.active ? 0xfff8f1e2 : 0xffeee6d6);
            g.renderOutline(x, y, w, h, button.active ? 0xffd5c09a : 0xffe0d6c3);
        }
        if (button.isHoveredOrFocused() && button.active) g.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0x22fff2c9);
        if (!button.active) g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0x337a725e);
        float scale = h >= 42 ? 1.12f : 1.0f;
        drawDesktopText(g, button.getMessage().getString(), x + 12, y + Math.max(8, (h - (int) (9 * scale)) / 2),
                w - 24, button.active ? INK : 0xff9f947f,
                button.style == ButtonStyle.PRIMARY || button.isHoveredOrFocused(), scale);
    }

    private void drawFittedArt(GuiGraphics g, String name, Box box) {
        int[] size = artSize(name);
        double scale = Math.min(1.0, Math.min(box.w() / (double) size[0], box.h() / (double) size[1]));
        int w = Math.max(1, (int) Math.round(size[0] * scale));
        int h = Math.max(1, (int) Math.round(size[1] * scale));
        drawArt(g, name, box.x() + (box.w() - w) / 2, box.y() + (box.h() - h) / 2, w, h);
    }

    private static void clip(GuiGraphics g, Box box) {
        if (box != null) g.enableScissor(box.x(), box.y(), box.x() + box.w(), box.y() + box.h());
    }

    private void drawTaskPage(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        localTasks.setCoreCount(previewDollCount);
        taskHits.clear();
        coreHits.clear();
        if (fullLayout) {
            drawPanel(g, "frame-directory", taskDirectoryBox);
            drawPanel(g, "frame-detail", taskDetailBox);
            g.fill(taskCenterBox.x(), taskCenterBox.y(), taskCenterBox.x() + taskCenterBox.w(), taskCenterBox.y() + taskCenterBox.h(), 0xfffaf6e9);
            drawNine(g, "frame-directory", taskCenterBox.x(), taskCenterBox.y(), taskCenterBox.w(), taskCenterBox.h(), 15, 14);
        } else drawPanel(g, "frame-directory", taskCenterBox);
        drawTaskCenter(g, mouseX, mouseY);
        if (fullLayout || overlay == Overlay.DIRECTORY) {
            if (!fullLayout) drawPanel(g, "frame-directory", directoryBounds());
            drawTaskDirectory(g);
        }
        if (fullLayout || overlay == Overlay.DETAIL) {
            if (!fullLayout) drawPanel(g, "frame-detail", detailBounds());
            drawTaskDetail(g);
        }
        drawTaskNotice(g);
    }

    private void drawTaskDirectory(GuiGraphics g) {
        if (!(fullLayout || overlay == Overlay.DIRECTORY)) return;
        Box box = directoryBounds();
        drawText(g, tr("gui.gensokyou.doll_terminal.task_directory", "任务目录"), box.x() + 13, box.y() + 14,
                box.w() - 26, INK, true);
        if (box.h() > 260) drawText(g, localText("scope"), box.x() + 12,
                box.y() + box.h() - 20, box.w() - 24, MUTED, false);
    }

    private void drawTaskCenter(GuiGraphics g, int mouseX, int mouseY) {
        Box box = taskCenterBounds();
        if (!fullLayout) {
            drawCompactTaskCenter(g, box);
            drawCorePool(g);
            return;
        }
        int cardY = box.y() + 8;
        int gap = 4;
        int cardW = Math.max(48, (box.w() - 20 - 2 * gap) / 3);
        drawNine(g, "summary-running", box.x() + 7, cardY, cardW, 43, 16, 12);
        drawNine(g, "summary-idle", box.x() + 7 + cardW + gap, cardY, cardW, 43, 16, 12);
        drawNine(g, "summary-attention", box.x() + 7 + 2 * (cardW + gap), cardY, cardW, 43, 16, 12);
        String runCount = Integer.toString(localTasks.busyCount());
        String idleCount = Integer.toString(localTasks.idleCount());
        String alertCount = Integer.toString(localTasks.count("attention"));
        drawText(g, tr("gui.gensokyou.doll_terminal.summary.running", "运行中") + "  " + runCount,
                box.x() + 8, cardY + 17, cardW, 0xff527c49, true);
        drawText(g, tr("gui.gensokyou.doll_terminal.summary.idle", "空闲核心") + "  " + idleCount,
                box.x() + 8 + cardW + gap, cardY + 17, cardW, 0xff4d7f96, true);
        drawText(g, tr("gui.gensokyou.doll_terminal.summary.attention", "需要处理") + "  " + alertCount,
                box.x() + 8 + 2 * (cardW + gap), cardY + 17, cardW, 0xffa76050, true);
        drawTaskTableHeading(g, taskListBox);
        drawTaskRows(g, taskListBox);
        drawCorePool(g);
    }

    private void drawCompactTaskCenter(GuiGraphics g, Box box) {
        String running = Integer.toString(localTasks.busyCount());
        String idle = Integer.toString(localTasks.idleCount());
        String attention = Integer.toString(localTasks.count("attention"));
        String summary = tr("gui.gensokyou.doll_terminal.compact_summary", "运行中 %s · 空闲 %s · 需处理 %s")
                .formatted(running, idle, attention);
        drawText(g, summary + " · " + localText("scope"), box.x() + 8, box.y() + 7, box.w() - 16, INK, true);
        drawTaskRows(g, taskListBox);
    }

    private void drawTaskRows(GuiGraphics g, Box listBox) {
        g.fill(listBox.x(), listBox.y(), listBox.x() + listBox.w(), listBox.y() + 1, 0xffdfcda9);
        int rowY = listBox.y() + 4;
        List<String> filtered = filteredTasks();
        int rowH = taskRowHeight();
        int visible = Math.max(1, (listBox.h() - 4) / rowH);
        taskScroll = Math.clamp(taskScroll, 0, Math.max(0, filtered.size() - visible));
        clip(g, listBox);
        for (int i = 0; i < visible && i + taskScroll < filtered.size(); i++) {
            int index = Integer.parseInt(filtered.get(i + taskScroll));
            DollLocalTasks.Task task = localTasks.find(index);
            if (task == null) continue;
            int y = rowY + i * rowH;
            boolean selectedRow = selectedTask == index;
            g.fill(listBox.x() + 1, y, listBox.x() + listBox.w() - 1, y + rowH - 3,
                    selectedRow ? task.state().equals("attention") ? 0xfffcf0df : 0xfff6f0dd : 0xfffffaef);
            g.fill(listBox.x() + 1, y, listBox.x() + listBox.w() - 1, y + 1,
                    selectedRow ? GOLD : 0xffe7d9bd);
            if (selectedRow) g.fill(listBox.x() + 2, y + 3, listBox.x() + 5, y + rowH - 6, GREEN);
            int actionW = desktopLayout ? 62 : 39;
            int badgeW = desktopLayout ? 86 : 52;
            int coreW = desktopLayout || listBox.w() >= 330 ? desktopLayout ? 65 : 54 : 0;
            int right = listBox.x() + listBox.w() - (desktopLayout ? 10 : 4);
            int actionX = right - actionW;
            int coreX = actionX - coreW - (desktopLayout ? 10 : 3);
            int badgeX = coreX - badgeW - (desktopLayout ? 12 : 4);
            int textX = listBox.x() + (desktopLayout ? 16 : 8);
            int textW = Math.max(20, badgeX - textX - 8);
            int titleY = y + (desktopLayout ? 12 : 5), detailY = y + (desktopLayout ? 37 : 21);
            drawTaskText(g, taskName(task), textX, titleY, textW, INK, true, 1.4f);
            String mode = localText(task.shift() ? "mode.shift_short" : "mode.once_short");
            drawTaskText(g, mode + " · " + tr(task.detailKey(), task.detailKey()), textX, detailY, textW, MUTED, false, 1.2f);
            Box stateBox = new Box(badgeX, y + (desktopLayout ? 19 : 6), badgeW, desktopLayout ? 31 : 25);
            drawTaskBadge(g, task.state(), stateBox);
            if (coreW > 0) drawTaskText(g, task.core() == 0
                            ? tr("gui.gensokyou.doll_terminal.unassigned", "待分派")
                            : tr("gui.gensokyou.doll_terminal.core_number", "核心 %s").formatted(task.core()),
                    coreX, y + (desktopLayout ? 27 : 14), coreW, MUTED, false, 1.15f);
            String action = task.primaryAction();
            Box actionBox = new Box(actionX, y + (desktopLayout ? 20 : 9), actionW, desktopLayout ? 30 : 20);
            drawTaskAction(g, actionBox, taskActionLabel(task, action, false), taskActionArt(action));
            addTaskHit(actionBox, listBox, task.id(), action);
            addTaskHit(new Box(listBox.x(), y, listBox.w(), rowH - 3), listBox, task.id(), "select");
        }
        if (filtered.isEmpty()) {
            drawTaskText(g, localText("empty_filter"), listBox.x() + 12,
                    listBox.y() + 15, listBox.w() - 24, MUTED, false, 1.05f);
        }
        g.disableScissor();
        drawTaskScrollMarker(g, listBox, taskScroll, Math.max(0, filtered.size() - visible));
    }

    private void drawCorePool(GuiGraphics g) {
        Box box = taskStandBox;
        if (desktopLayout) desktopArt.sliced(g, "core-tray", box.x(), box.y(), box.w(), box.h());
        else drawNine(g, "core-tray", box.x(), box.y(), box.w(), box.h(), 15, 15);
        boolean mini = box.h() < 50;
        int pad = desktopLayout ? 16 : 8, headingY = box.y() + (desktopLayout ? 18 : mini ? 3 : 5);
        int linkW = desktopLayout ? 78 : 48;
        allCoresHit = new Box(box.x() + box.w() - pad - linkW, headingY - 2, linkW, desktopLayout ? 20 : 13);
        drawTaskText(g, tr("gui.gensokyou.doll_terminal.doll_pool", "人形运行核心"), box.x() + pad, headingY,
                Math.max(40, box.w() / 2 - pad), INK, true, 1.0f);
        drawTaskText(g, localText("view_cores"), allCoresHit.x(), headingY, allCoresHit.w(), MUTED, false, 0.9f);
        int countX = box.x() + box.w() / 2;
        if (box.w() > (desktopLayout ? 430 : 285)) drawTaskText(g,
                localText("pool_count", localTasks.busyCount(), localTasks.idleCount()), countX, headingY,
                allCoresHit.x() - countX - 8, MUTED, false, 0.9f);
        int top = box.y() + (desktopLayout ? 43 : mini ? 15 : 20);
        int stride = desktopLayout ? 43 : mini ? 26 : 29;
        int standSize = desktopLayout ? 34 : mini ? 20 : 25;
        int cellHeight = desktopLayout ? 51 : mini ? 28 : 36;
        int columns = Math.max(1, (box.w() - pad * 2) / stride);
        if (desktopLayout) columns = Math.min(columns, localTasks.coreCount());
        int rows = desktopLayout ? Math.max(1, (box.y() + box.h() - top - 4) / cellHeight) : 1;
        int capacity = columns * rows;
        int pages = Math.max(1, (localTasks.coreCount() + capacity - 1) / capacity);
        dollScroll = Math.clamp(dollScroll, 0, pages - 1);
        int first = dollScroll * capacity;
        Box clipBox = new Box(box.x() + pad, top, box.w() - pad * 2, Math.max(1, box.y() + box.h() - top - 1));
        clip(g, clipBox);
        for (int i = 0; i < Math.min(capacity, localTasks.coreCount() - first); i++) {
            int number = first + i + 1;
            int cellX = desktopLayout ? box.x() + pad + (i % columns) * (box.w() - pad * 2) / columns
                    : box.x() + pad + (i % columns) * stride;
            int cellW = desktopLayout ? (box.w() - pad * 2) / columns : stride;
            int x = cellX + (desktopLayout ? (cellW - standSize) / 2 : 0), y = top + (i / columns) * cellHeight;
            boolean busy = localTasks.onCore(number) != null;
            if (desktopLayout) desktopArt.draw(g, busy ? "task-stand-busy" : "task-stand-idle", x, y, standSize, standSize);
            else drawArt(g, busy ? "task-stand-busy" : "task-stand-idle", x, y, standSize, standSize);
            drawArt(g, "avatar-doll-" + AVATARS[(number - 1) % AVATARS.length],
                    x + standSize / 4, y + 1, standSize / 2, standSize - 3);
            drawTaskText(g, String.format(Locale.ROOT, "%02d", number), x + 3, y + standSize + 1,
                    standSize - 2, busy ? GREEN : MUTED, busy, 0.85f);
            Box hit = intersectTaskBox(new Box(cellX, y, cellW, cellHeight), clipBox);
            if (hit != null) coreHits.add(new CoreHit(hit, number));
        }
        g.disableScissor();
        if (pages > 1) drawTaskText(g, (dollScroll + 1) + "/" + pages,
                box.x() + box.w() - pad - 36, box.y() + box.h() - 13, 34, MUTED, false, 0.85f);
    }

    private void drawTaskDetail(GuiGraphics g) {
        Box box = detailBounds();
        if (!desktopLayout) drawText(g, tr("gui.gensokyou.doll_terminal.task_detail", "任务详情"),
                box.x() + 13, box.y() + 14, box.w() - 26, INK, true);
        DollLocalTasks.Task task = localTasks.find(selectedTask);
        if (task == null) {
            drawTaskText(g, tr("gui.gensokyou.doll_terminal.select_task", "选择一项任务查看详情"),
                    box.x() + 12, box.y() + (desktopLayout ? 86 : 47), box.w() - 24, MUTED, false, 1.05f);
            return;
        }
        int pad = desktopLayout ? 25 : 12, x = box.x() + pad, w = box.w() - pad * 2;
        int line = desktopLayout ? 23 : 15;
        int top = box.y() + (desktopLayout ? 74 : 35), bottom = taskActionsTop(box, task) - 8;
        taskDetailScrollBox = new Box(box.x() + 7, top, box.w() - 14, Math.max(1, bottom - top));
        detailScroll = Math.clamp(detailScroll, 0, Math.max(0, taskDetailContentHeight - taskDetailScrollBox.h()));
        int y = top + 3 - detailScroll;
        clip(g, taskDetailScrollBox);
        drawTaskText(g, taskName(task), x, y, w, INK, true, 1.45f);
        y += line + 4;
        drawTaskText(g, localText("task_meta", String.format(Locale.ROOT, "%03d", task.id() + 1),
                        localText(task.shift() ? "mode.shift" : "mode.once")), x, y, w, MUTED, false, 0.95f);
        y += line;
        drawTaskText(g, localText("scope"), x, y, w, MUTED, false, 0.9f);
        y += line;
        drawTaskBadge(g, task.state(), new Box(x, y, desktopLayout ? 96 : 65, desktopLayout ? 28 : 22));
        y += desktopLayout ? 40 : 28;
        if (task.occupiesCore()) {
            int cardHeight = desktopLayout ? 158 : 119;
            g.fill(x, y, x + w, y + cardHeight, SURFACE);
            g.renderOutline(x, y, w, cardHeight, 0xffdfccaa);
            int portrait = desktopLayout ? 44 : 30;
            if (desktopLayout) desktopArt.draw(g, "portrait-frame", x + 8, y + 8, portrait, portrait);
            else drawArt(g, "portrait-frame", x + 6, y + 6, portrait, portrait);
            drawArt(g, "avatar-doll-" + AVATARS[(task.core() - 1) % AVATARS.length],
                    x + 8 + portrait / 4, y + 8, portrait / 2, portrait - 3);
            drawTaskText(g, tr("gui.gensokyou.doll_terminal.doll_number", "人形 %02d").formatted(task.core()),
                    x + portrait + 14, y + 12, w - portrait - 20, INK, true, 1.05f);
            drawTaskText(g, stateLabel(task.state()), x + portrait + 14, y + 12 + line,
                    w - portrait - 20, GREEN, false, 0.9f);
            int handsY = y + portrait + 19;
            int handSize = desktopLayout ? 23 : 18;
            drawTaskText(g, tr("gui.gensokyou.doll_terminal.left_hand", "左手"), x + 8, handsY, w / 2 - 12, MUTED, false, 0.9f);
            drawTaskText(g, tr("gui.gensokyou.doll_terminal.right_hand", "右手"), x + w / 2, handsY, w / 2 - 8, MUTED, false, 0.9f);
            drawItemSlot(g, x + 8, handsY + line - 4, ItemStack.EMPTY, handSize);
            drawItemSlot(g, x + w / 2, handsY + line - 4, ItemStack.EMPTY, handSize);
            int inventoryY = handsY + line + handSize + 3;
            drawTaskText(g, tr("gui.gensokyou.doll_terminal.inventory", "随身背包"), x + 8, inventoryY, w - 16, MUTED, false, 0.9f);
            int slot = Math.max(11, Math.min(desktopLayout ? 23 : 18, (w - 16) / 9));
            for (int i = 0; i < 9; i++) {
                ItemStack item = ItemStack.EMPTY;
                if (i == 0 && (task.core() == 1 || task.core() == 5)) {
                    item = stack(task.core() == 1 ? "minecraft:sand" : "minecraft:diamond");
                    item.setCount(task.core() == 1 ? 8 : 1);
                }
                drawItemSlot(g, x + 8 + i * slot, inventoryY + line - 2, item, slot);
                if (item.getCount() > 1) drawText(g, Integer.toString(item.getCount()), x + 8 + i * slot + slot - 7,
                        inventoryY + line + slot - 10, 8, INK, false);
            }
            y += cardHeight + line;
        }
        if (task.state().equals("attention") || task.canStart() || task.state().equals("queued")) {
            String title = localText(task.state().equals("attention") ? "attention_title" : task.state().equals("queued") ? "queued_title" : "ready_title");
            String body = localText(task.state().equals("attention") ? "attention_hint" : "core_allocation");
            g.fill(x, y, x + w, y + line * 3, 0xfffaf0d9);
            g.fill(x, y, x + 2, y + line * 3, GOLD);
            drawTaskText(g, title, x + 8, y + 7, w - 16, GOLD, true, 1.0f);
            drawTaskText(g, body, x + 8, y + line + 6, w - 16, MUTED, false, 0.9f);
            y += line * 3 + line / 2;
            if (task.state().equals("attention")) {
                Box retry = new Box(x, y, w, desktopLayout ? 30 : 21);
                drawTaskAction(g, retry, localText("action.retry"), "task-button-pause");
                addTaskHit(retry, taskDetailScrollBox, task.id(), "retry");
                y += retry.h() + line / 2;
            }
        }
        drawTaskText(g, localText("round_progress"), x, y, w, MUTED, true, 1.0f);
        y += line;
        String[] steps = task.state().equals("attention")
                ? new String[]{localText("step.taken"), localText("step.attention"), localText("step.ritual")}
                : task.state().equals("completed")
                ? new String[]{localText("step.target"), localText("step.collected"), localText("step.finished")}
                : new String[]{localText(task.step() > 0 ? "step.started" : "step.ready"), tr(task.detailKey(), task.detailKey()), localText("step.finish")};
        for (int index = 0; index < steps.length; index++) {
            int color = task.state().equals("completed") || index == 0 && task.step() > 0 ? GREEN : index == 1 && !task.canStart() ? GOLD : MUTED;
            g.fill(x + 2, y + 3, x + 6, y + 7, color);
            drawTaskText(g, steps[index], x + 15, y, w - 15, color, false, 0.95f);
            y += line;
        }
        y += line / 2;
        drawTaskText(g, tr("gui.gensokyou.doll_terminal.step_progress", "进度 %s / %s").formatted(task.step(), task.total()),
                x, y, w, MUTED, false, 0.95f);
        y += line;
        drawTaskText(g, tr("gui.gensokyou.doll_terminal.run_core", "运行核心") + "  "
                        + (task.core() == 0 ? localText("unoccupied") : localText("occupied", task.core())),
                x, y, w, MUTED, false, 0.95f);
        y += line;
        drawTaskText(g, localText("spirit_spent", task.spent()), x, y, w, MUTED, false, 0.95f);
        y += line + 4;
        Box graphLink = new Box(x, y, w, desktopLayout ? 30 : 21);
        drawTaskAction(g, graphLink, localText("action.graph"), "task-button");
        addTaskHit(graphLink, taskDetailScrollBox, task.id(), "graph");
        y += graphLink.h() + 8;
        taskDetailContentHeight = y + detailScroll - top;
        g.disableScissor();
        drawTaskScrollMarker(g, taskDetailScrollBox, detailScroll, Math.max(0, taskDetailContentHeight - taskDetailScrollBox.h()));
        int actionTop = taskActionsTop(box, task);
        g.fill(x, actionTop - 5, x + w, actionTop - 4, 0xffe4d3b3);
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
            case "queued", "waiting" -> "badge-waiting"; case "paused" -> "badge-paused";
            case "completed" -> "badge-completed"; default -> "badge-stopped";
        };
    }

    private void drawTaskText(GuiGraphics g, String text, int x, int y, int maxWidth, int color, boolean bold, float scale) {
        if (desktopLayout) drawDesktopText(g, text, x, y, maxWidth, color, bold, scale);
        else drawText(g, text, x, y, maxWidth, color, bold);
    }

    private void drawTaskBadge(GuiGraphics g, String state, Box box) {
        if (desktopLayout) desktopArt.draw(g, badge(state), box.x(), box.y(), box.w(), box.h());
        else drawArt(g, badge(state), box.x(), box.y(), box.w(), box.h());
        int color = switch (state) {
            case "running" -> GREEN;
            case "attention", "cancelled" -> 0xffad6151;
            case "waiting", "queued" -> 0xffa88650;
            case "paused", "completed" -> VIOLET;
            default -> MUTED;
        };
        drawTaskText(g, stateLabel(state), box.x() + (desktopLayout ? 13 : 4), box.y() + (box.h() - 9) / 2,
                box.w() - (desktopLayout ? 18 : 8), color, false, 0.95f);
    }

    private void drawTaskAction(GuiGraphics g, Box box, String text, String sprite) {
        if (desktopLayout) desktopArt.sliced(g, sprite, box.x(), box.y(), box.w(), box.h());
        else drawNine(g, sprite, box.x(), box.y(), box.w(), box.h(), 12, 8);
        float scale = desktopLayout ? 1.15f : 1.0f;
        int textW = (int) Math.ceil(font.width(text) * scale);
        int textX = desktopLayout ? box.x() + Math.max(4, (box.w() - textW) / 2) : box.x() + 4;
        drawTaskText(g, text, textX, box.y() + (box.h() - (int) (9 * scale)) / 2,
                box.x() + box.w() - textX - 4, INK, false, scale);
    }

    private void drawTaskTableHeading(GuiGraphics g, Box list) {
        int y = list.y() - (desktopLayout ? 20 : 16);
        int x = list.x() + (desktopLayout ? 16 : 7);
        drawTaskText(g, localText("table.task"), x, y, Math.max(30, list.w() / 2), MUTED, false, 1.15f);
        int actionW = desktopLayout ? 62 : 39;
        int coreW = desktopLayout || list.w() >= 330 ? desktopLayout ? 65 : 54 : 0;
        int badgeW = desktopLayout ? 86 : 52;
        int right = list.x() + list.w() - (desktopLayout ? 10 : 4);
        drawTaskText(g, localText("table.action"), right - actionW, y, actionW, MUTED, false, 1.1f);
        if (coreW > 0) drawTaskText(g, localText("table.core"), right - actionW - coreW - (desktopLayout ? 10 : 3),
                y, coreW, MUTED, false, 1.1f);
        drawTaskText(g, localText("table.status"), right - actionW - coreW - badgeW - (desktopLayout ? 22 : 7),
                y, badgeW, MUTED, false, 1.1f);
    }

    private final class TaskDetailButton extends Button {
        private final String sprite;

        TaskDetailButton(Box bounds, String text, String sprite, Runnable action) {
            super(bounds.x(), bounds.y(), bounds.w(), bounds.h(), Component.literal(text),
                    button -> action.run(), supplier -> supplier.get());
            this.sprite = sprite;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            drawTaskAction(graphics, new Box(getX(), getY(), getWidth(), getHeight()), getMessage().getString(), sprite);
            if (isHoveredOrFocused()) graphics.renderOutline(getX() + 1, getY() + 1, getWidth() - 2, getHeight() - 2, GOLD);
        }
    }

    private static Box intersectTaskBox(Box box, Box bounds) {
        int x = Math.max(box.x(), bounds.x()), y = Math.max(box.y(), bounds.y());
        int right = Math.min(box.x() + box.w(), bounds.x() + bounds.w());
        int bottom = Math.min(box.y() + box.h(), bounds.y() + bounds.h());
        return right > x && bottom > y ? new Box(x, y, right - x, bottom - y) : null;
    }

    private void addTaskHit(Box box, Box bounds, int id, String action) {
        Box hit = intersectTaskBox(box, bounds);
        if (hit != null) taskHits.add(new TaskHit(hit, bounds, id, action));
    }

    private void drawTaskScrollMarker(GuiGraphics g, Box bounds, int position, int max) {
        if (max <= 0) return;
        int thumb = Math.min(bounds.h(), Math.max(10, bounds.h() / 4));
        int y = bounds.y() + (bounds.h() - thumb) * Math.min(position, max) / max;
        g.fill(bounds.x() + bounds.w() - 2, y, bounds.x() + bounds.w(), y + thumb, 0xffcab58f);
    }

    private void drawTaskNotice(GuiGraphics g) {
        boolean active = System.currentTimeMillis() < taskNoticeUntil;
        String notice = active ? hint : localText("scope");
        if (!desktopLayout) {
            drawText(g, notice, outerX + 10, footerY + 10, outerW - 20, MUTED, false);
            return;
        }
        drawDesktopText(g, localText("scope"), taskDirectoryBox.x() + 24,
                taskDirectoryBox.y() + taskDirectoryBox.h() - 35, taskDirectoryBox.w() - 48, MUTED, false, 0.9f);
        if (active) {
            int w = Math.min(taskCenterBox.w() - 32, Math.max(180, font.width(notice) + 28));
            int x = taskCenterBox.x() + (taskCenterBox.w() - w) / 2, y = bodyBottom - 36;
            g.fill(x, y, x + w, y + 27, 0xff62472f);
            g.renderOutline(x, y, w, 27, GOLD);
            drawDesktopText(g, notice, x + 12, y + 9, w - 24, 0xfffff0cc, false, 1.0f);
        }
    }

    private void setTaskNotice(String text) {
        hint = text;
        taskNoticeUntil = System.currentTimeMillis() + 3500;
    }

    private void drawText(GuiGraphics g, String text, int x, int y, int maxWidth, int color, boolean bold) {
        if (text == null || text.isEmpty() || maxWidth <= 0) return;
        var style = bold ? net.minecraft.ChatFormatting.BOLD : net.minecraft.ChatFormatting.RESET;
        Component visible = Component.literal(text).withStyle(style);
        if (font.width(visible) > maxWidth) {
            String ellipsis = "…";
            String cut = text;
            while (!cut.isEmpty() && font.width(Component.literal(cut + ellipsis).withStyle(style)) > maxWidth)
                cut = cut.substring(0, cut.offsetByCodePoints(cut.length(), -1));
            visible = Component.literal(cut + ellipsis).withStyle(style);
        }
        g.drawString(font, visible, x, y, color, false);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        drawTerminal(viewport.new Graphics(minecraft, graphics.bufferSource()),
                (int) Math.floor(viewport.x(mouseX)), (int) Math.floor(viewport.y(mouseY)), partialTick);
    }

    private void drawTerminal(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (desktopLayout) drawDesktop(graphics, mouseX, mouseY);
        else {
            drawHeader(graphics);
            if (page == Page.EDITOR) graphEditor.render(graphics, mouseX, mouseY, partialTick);
            else drawTaskPage(graphics, mouseX, mouseY, partialTick);
        }
        for (InputSurface surface : inputBoxes) {
            clip(graphics, surface.clip());
            Box box = surface.box();
            graphics.fill(box.x(), box.y(), box.x() + box.w(), box.y() + box.h(), SURFACE);
            graphics.renderOutline(box.x(), box.y(), box.w(), box.h(), 0xffcdbb97);
            if (surface.clip() != null) graphics.disableScissor();
        }
        for (var renderable : renderables) {
            Box bounds = renderable instanceof AbstractWidget widget ? widgetClips.get(widget) : null;
            clip(graphics, bounds);
            boolean acceptsMouse = bounds == null || bounds.contains(mouseX, mouseY);
            renderable.render(graphics, acceptsMouse ? mouseX : -100, acceptsMouse ? mouseY : -100, partialTick);
            if (bounds != null) graphics.disableScissor();
        }
        for (var renderable : renderables) {
            if (renderable instanceof DollEditorScreen.TerminalButton button && button.visible
                    && button.tooltipKey != null && (button.isHoveredOrFocused()
                    || mouseX >= button.getX() && mouseX < button.getX() + button.getWidth()
                    && mouseY >= button.getY() && mouseY < button.getY() + button.getHeight())) {
                graphics.renderTooltip(font, Component.translatable(button.tooltipKey), mouseX, mouseY);
                break;
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        mouseX = viewport.x(mouseX);
        mouseY = viewport.y(mouseY);
        if (page == Page.EDITOR && graphEditor.modalOpen()) return graphEditor.mouseClicked(mouseX, mouseY, button);
        for (var child : List.copyOf(children())) {
            if (child instanceof AbstractWidget widget) {
                Box bounds = widgetClips.get(widget);
                if (bounds != null && !bounds.contains(mouseX, mouseY)) continue;
            }
            if (child.mouseClicked(mouseX, mouseY, button)) {
                // A click may replace every widget. Only focus a surviving child.
                if (children().contains(child)) setFocused(child);
                if (button == 0) setDragging(true);
                return true;
            }
        }
        if (page == Page.EDITOR) return graphEditor.mouseClicked(mouseX, mouseY, button);
        setFocused(null);
        return taskMouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        mouseX = viewport.x(mouseX);
        mouseY = viewport.y(mouseY);
        dragX = viewport.dx(dragX);
        dragY = viewport.dy(dragY);
        if (page == Page.EDITOR) return graphEditor.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        mouseX = viewport.x(mouseX);
        mouseY = viewport.y(mouseY);
        if (page == Page.EDITOR) return graphEditor.mouseReleased(mouseX, mouseY, button);
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        mouseX = viewport.x(mouseX);
        mouseY = viewport.y(mouseY);
        if (page == Page.EDITOR) return graphEditor.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
        if (taskMouseScrolled(mouseX, mouseY, deltaX, deltaY)) return true;
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (page == Page.EDITOR && graphEditor.keyPressed(keyCode, scanCode, modifiers)) return true;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && overlay != Overlay.NONE) {
            overlay = Overlay.NONE;
            refreshWidgets();
            return true;
        }
        if (page == Page.TASKS && taskKeyPressed(keyCode, scanCode, modifiers)) return true;
        if (preview && keyCode == GLFW.GLFW_KEY_F6 && !(getFocused() instanceof EditBox)) {
            previewSetDollCount(previewDollCount == 16 ? 32 : previewDollCount == 32 ? 64 : 16);
            refreshWidgets();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return page == Page.EDITOR ? graphEditor.charTyped(character, modifiers) : super.charTyped(character, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        return page == Page.EDITOR ? graphEditor.keyReleased(keyCode, scanCode, modifiers) : super.keyReleased(keyCode, scanCode, modifiers);
    }

    private final class TerminalButton extends Button {
        private final ButtonStyle style;
        private final String artName;
        private String tooltipKey;

        TerminalButton(int x, int y, int w, int h, String text, ButtonStyle style, String artName, Runnable action) {
            super(x, y, w, h, Component.literal(text), button -> action.run(), supplier -> supplier.get());
            this.style = style;
            this.artName = artName;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (!visible) return;
            if (desktopLayout) {
                drawDesktopButton(graphics, this);
                return;
            }
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            String image = style == ButtonStyle.TAB ? (page == Page.TASKS && getMessage().getString().equals(tr("gui.gensokyou.doll_terminal.tab.tasks", "任务"))
                    ? "tab-task" : page == Page.EDITOR && getMessage().getString().equals(tr("gui.gensokyou.doll_terminal.tab.editor", "操形"))
                    ? "tab-editor" : artName)
                    : artName;
            int[] size = artSize(image);
            drawNine(graphics, image, x, y, w, h, Math.min(12, size[0] / 4), Math.min(8, size[1] / 4));
            if (isHoveredOrFocused() && active) graphics.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0x22fff2c9);
            if (!active) graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0x557a725e);
            int color = active ? INK : 0xff9f947f;
            int textY = y + Math.max(2, (h - 9) / 2);
            drawText(graphics, getMessage().getString(), x + 4, textY, w - 8, color, style == ButtonStyle.PRIMARY || isHoveredOrFocused());
        }
    }
}
