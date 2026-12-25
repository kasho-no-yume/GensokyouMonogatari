package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.ritual.doll.DollFlow;

import com.bitsson.gensokyou.ritual.doll.DollVariables;
import com.bitsson.gensokyou.ritual.doll.DollValue;
import com.bitsson.gensokyou.ritual.doll.DollTaskGraph;
import com.bitsson.gensokyou.ritual.doll.DollOperations;
import com.bitsson.gensokyou.ritual.doll.DollSensors;
import com.bitsson.gensokyou.ritual.doll.DollSubroutines;
import com.bitsson.gensokyou.ritual.doll.DollWorldTarget;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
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
import java.util.function.Consumer;

/** Embedded editor body. One world transform drives drawing, dragging, ports and wire hit testing. */
final class DollGraphEditor extends Screen {
    record Rect(int x, int y, int w, int h) {
        boolean contains(double px, double py) { return px >= x && py >= y && px < x + w && py < y + h; }
    }
    private record Surface(Rect box, Rect clip, EditBox widget) { }
    private record WireHit(String id, List<DollGraph.Point> points) { }
    private record IssueHit(Rect bounds, DollGraph.Issue issue) { }
    private enum Gesture { NONE, NODE, PAN, PALETTE, WIRE, BOX }
    private static final int INK = 0xff503c29, MUTED = 0xff735d46, GOLD = 0xffbb9453, GREEN = 0xff497142;
    private static final int WARNING = 0xffa23f29, PLUM = 0xff704583;
    private final BlockPos core;
    private final boolean preview;
    private final BiConsumer<String, Boolean> create;
    private final Runnable closePanels;
    private final Map<AbstractWidget, Rect> clips = new HashMap<>();
    private final List<Surface> surfaces = new ArrayList<>();
    private final List<WireHit> wireHits = new ArrayList<>();
    private final List<IssueHit> issueHits = new ArrayList<>();
    private DollGraph.Issue focusedIssue;
    private int issueScrollMax;
    private final Map<String, GraphButton> palette = new HashMap<>();
    private record PaletteSection(String title, List<String> kinds) { }
    private final List<PaletteSection> paletteSections = new ArrayList<>();
    private DollGraph graph;
    private DollTerminalArt art;
    private Rect library, canvas, settings, viewport, stageOpening, paletteClip, settingsClip, modal, countsBox;
    private boolean full, desktopStyle, showLibrary, showSettings, cameraReady, readOnly, diagnostics, spaceDown;
    private String savedDraft, selectedNode, selectedEdge, query = "", modalNode, modalField, modalKind = "", message = "";
    private DollGraph draftBeforeView;
    private String executionNode;
    private double cameraX, cameraY, zoom = 1, savedX, savedY, savedZoom;
    private int category, paletteScroll, settingsScroll, diagnosticScroll, headerActionsX;
    private Gesture gesture = Gesture.NONE;
    private double pressX, pressY, originalX, originalY, pointerX, pointerY;
    private String gestureNode, paletteKind;
    private boolean moved, remembered;
    private DollGraph.Port wireStart;
    private DollGraph.Edge highlighted;
    DollVariableDialog variables;
    private EditBox search, nameEdit;
    private final List<EditBox> parameterEdits = new ArrayList<>();
    private String[] parameterValues;
    private final List<GraphButton> toolbarButtons = new ArrayList<>();
    private ResourceLocation worldDimension;
    private java.util.function.Supplier<String> saveStatus;
    private boolean accessValid = true;
    private int complexityLimit = 4096;
    private List<String> editableKinds = List.of("move");
    private final java.util.Set<String> multiSelected = new java.util.LinkedHashSet<>();
    private record SavedView(double x, double y, double zoom, String node, String edge) { }
    private final Map<String, SavedView> savedViews = new HashMap<>();
    private final java.util.Deque<String> subBack = new java.util.ArrayDeque<>();
    private String callDraftRef = "", callDraftMode = "once", callDraftElement = "";
    private int callDraftLimit = 1;
    private EditBox callLimitEdit;
    private List<String> extractSelection = List.of();
    private double boxEndX, boxEndY;

    DollGraphEditor(BlockPos core, String program, boolean preview, BiConsumer<String, Boolean> create, Runnable closePanels) {
        super(Component.empty()); this.core = core; this.preview = preview; this.create = create; this.closePanels = closePanels;
        graph = preview ? example() : program == null || program.isBlank() ? DollGraph.liveBlank() : DollGraph.read(program);
    }
    private Consumer<String> editorAction;
    private String original = "", recordSummary = "";
    private java.util.function.Supplier<String> sensorSummary;
    private boolean stale;
    void live(ResourceLocation dimension, java.util.function.Supplier<String> status, Consumer<String> action) {
        worldDimension = dimension; saveStatus = status; editorAction = action;
    }
    String taskName() { return graph.name; }
    boolean detached() { return savedDraft != null; }
    boolean changedOriginal() { return detached() && !readOnly && !original.equals(graph.json()); }
    void stale(boolean value) { stale = value; }
    void recordSummary(String value) { recordSummary = value; }
    void sensorSummary(java.util.function.Supplier<String> summary) { sensorSummary = summary; }
    void access(boolean valid) { accessValid = valid; }
    void capabilities(com.google.gson.JsonObject summary) {
        complexityLimit = summary.get("complexityLimit").getAsInt();
        var kinds = summary.getAsJsonArray("editableKinds");
        boolean variablesSupported = summary.has("graphVersion") && summary.get("graphVersion").getAsInt() >= DollTaskGraph.VARIABLE_VERSION
                && summary.has("variablePort") && DollVariables.PORT.equals(summary.get("variablePort").getAsString());
        boolean operationsSupported = variablesSupported && summary.get("graphVersion").getAsInt() >= DollTaskGraph.OPERATIONS_VERSION;
        boolean sensors = operationsSupported && summary.get("graphVersion").getAsInt() >= DollTaskGraph.SENSOR_VERSION
                && summary.has("sensors") && summary.get("sensors").getAsBoolean();
        boolean conditions = sensors && summary.get("graphVersion").getAsInt() >= DollTaskGraph.CONDITIONAL_VERSION
                && summary.has("conditions") && summary.get("conditions").getAsBoolean();
        boolean subroutinesSupported = conditions && summary.get("graphVersion").getAsInt() >= DollTaskGraph.SUBROUTINE_VERSION
                && summary.has("subroutines") && summary.get("subroutines").getAsBoolean();
        List<String> next = kinds.asList().stream().map(com.google.gson.JsonElement::getAsString)
                .filter(DollTaskGraph.EDITABLE_KINDS::contains).filter(k -> variablesSupported || k.equals("move"))
                .filter(k -> operationsSupported || !DollOperations.OPERATIONS.contains(k) && !k.equals(DollVariables.SET))
                .filter(k -> sensors || !DollSensors.KINDS.contains(k))
                .filter(k -> subroutinesSupported || !k.equals(DollSubroutines.CALL))
                .filter(k -> !k.equals(DollFlow.MERGE) && (conditions || !k.equals(DollFlow.CONDITION) && !DollOperations.LOGIC.contains(k))).toList();
        if (!editableKinds.equals(next)) { editableKinds = next; build(); }
    }
    boolean stable() { return gesture == Gesture.NONE && modalKind.isEmpty() && variables == null; }
    void actualValues(Map<String, DollValue> changes) { graph.overrides = changes; graph.previewChanged(); }
    void observations(com.google.gson.JsonArray array) { graph.readObservations(array); }
    void readings(com.google.gson.JsonObject data) { graph.readSensors(data); }
    String observationText() { return String.join("\n", graph.observationLines()); }
    boolean inputActive() { return !stable() || getFocused() instanceof EditBox; }
    String draftSnapshot() { return detached() ? savedDraft : graph.json(); }
    void remoteDraft(String source) {
        if (savedDraft != null) { draftBeforeView = DollGraph.read(source); savedDraft = draftBeforeView.json(); return; }
        if (graph.json().equals(source)) return;
        graph = DollGraph.read(source); subBack.clear(); savedViews.clear(); multiSelected.clear(); build();
    }
    private DollGraph currentExample() {
        if (preview || worldDimension == null) return example();
        DollGraph graph = DollGraph.moveExample(worldDimension, core);
        graph.name = text("move_example_name", "移动目标示例"); return graph;
    }
    static String text(String key, String fallback, Object... args) { return Component.translatableWithFallback("gui.gensokyou.doll_terminal.graph." + key, fallback, args).getString(); }
    static String title(String kind) { return text("node." + kind, DollGraph.DEFINITIONS.get(kind).title()); }
    private static String subtitle(String kind) { return text("subtitle." + kind, DollGraph.DEFINITIONS.get(kind).subtitle()); }
    private static String fieldLabel(String kind, DollGraph.Field field) { return text("field." + kind + "." + field.key(), field.label()); }
    static String rowLabel(DollGraph.Node node, DollGraph.Row row) {
        return text("field." + node.kind + "." + row.key(), row.label());
    }
    private static String outputLabel(DollGraph.Definition def, String key) {
        for (var out : def.outputs()) if (out.key().equals(key)) {
            String suffix = def.outputs().size() == 1 ? "" : "." + key;
            return text("output." + def.kind() + suffix, out.label());
        }
        return key;
    }
    static String branchLabel(String branch) { return text("branch." + branch, switch (branch) { case "yes" -> "满足"; case "no" -> "不满足"; case "body" -> "循环体"; default -> "结束后"; }); }
    private static String typeLabel(String type) { return text("type." + type, switch (type) { case "flow" -> "流程"; case "target" -> "容器口"; case "position" -> "位置"; case "number" -> "整数"; case "item" -> "物品筛选"; case "boolean" -> "布尔"; case "slot" -> "槽位"; default -> "文本"; }); }
    private record OutInfo(String key, String label) { }
    private List<OutInfo> dynamicOutputs(DollGraph.Node node) {
        if (node.kind.equals(DollSubroutines.CALL)) {
            var spec = graph.callSpec(node);
            if (spec == null) return List.of();
            var def = graph.definition(spec.defId());
            var result = new ArrayList<OutInfo>();
            for (var key : spec.outputTypes().keySet()) {
                String label = key;
                if (def != null && key.startsWith("out:")) {
                    var port = def.output(key.substring(4));
                    if (port != null) label = port.name();
                }
                result.add(new OutInfo(key, label));
            }
            return result;
        }
        var result = new ArrayList<OutInfo>();
        for (var out : node.definition().outputs()) result.add(new OutInfo(out.key(), outputLabel(node.definition(), out.key())));
        return result;
    }
    private List<OutInfo> dynamicOutputs(DollGraph.Node node, boolean unused) { return dynamicOutputs(node); }
    private static DollGraph example() { DollGraph example = DollGraph.example(); example.name = text("example_name", "给东炉备料"); return example; }

    void configure(Rect library, Rect canvas, Rect settings, boolean desktopStyle, boolean full, boolean showLibrary, boolean showSettings) {
        this.library = library; this.canvas = canvas; this.settings = settings; this.full = full;
        this.desktopStyle = desktopStyle;
        this.showLibrary = full || showLibrary; this.showSettings = full || showSettings;
        int bar = desktop() ? 36 : 29, status = desktop() ? 26 : 21;
        viewport = new Rect(canvas.x() + 1, canvas.y() + bar, canvas.w() - 2, Math.max(35, canvas.h() - bar - status));
        // The straight column occupies 62 of the 176 source pixels, the rest is clear.
        int rail = Math.round(stageSide() * 62f / 176);
        stageOpening = new Rect(viewport.x() + rail, viewport.y() + stageTop(),
                viewport.w() - 2 * rail, viewport.h() - stageTop());
    }
    private boolean desktop() { return desktopStyle; }
    private int unit(int desktop, int compact) { return desktop() ? desktop : compact; }
    @Override protected void init() {
        if (art == null) art = new DollTerminalArt(minecraft);
        build(); if (!cameraReady) fit();
    }
    void refresh() { build(); }
    String snapshot() { return graph.json(); }
    int cardCount() { return (int) graph.nodes.stream().filter(n -> !n.definition().endpoint()).count(); }
    private int workCount() {
        if (preview) return cardCount();
        var doc = graph.document();
        if (doc != null && doc.conditional()) return doc.workCards();
        return (int) graph.nodes.stream().filter(n -> n.kind.equals("move") || n.kind.equals(DollVariables.SET) || n.kind.equals(DollFlow.CONDITION)).count();
    }
    int paletteCount() { return visibleKinds().size(); }
    DollEditorScreen.PreviewGraphView previewView() {
        if (!preview) throw new IllegalStateException("Graph preview is not active");
        Map<String, DollEditorScreen.PreviewPoint> controls = new HashMap<>(), cards = new HashMap<>(), ports = new HashMap<>();
        Map<String, List<DollEditorScreen.PreviewPoint>> wires = new HashMap<>();
        for (var child : children()) {
            if (!(child instanceof AbstractWidget widget) || !widget.visible || !widget.active) continue;
            if (modalOpen() != modalChild(widget)) continue;
            Rect clip = clips.get(widget);
            double left = widget.getX(), top = widget.getY();
            double right = left + widget.getWidth(), bottom = top + widget.getHeight();
            if (clip != null) {
                left = Math.max(left, clip.x()); top = Math.max(top, clip.y());
                right = Math.min(right, clip.x() + clip.w()); bottom = Math.min(bottom, clip.y() + clip.h());
            }
            if (right > left && bottom > top) controls.put(widget.getMessage().getString(),
                    new DollEditorScreen.PreviewPoint((left + right) / 2, (top + bottom) / 2));
        }
        for (DollGraph.Node node : graph.nodes) {
            var header = previewPoint(node.x + node.definition().width() / 5, node.y + 30);
            if (canvasVisibleAt(header.x(), header.y()) && nodeAt(header.x(), header.y()) == node
                    && portAt(header.x(), header.y()) == null) cards.put(node.id, header);
            for (DollGraph.Port port : graph.ports(node)) {
                var point = previewPoint(port.x(), port.y());
                if (canvasVisibleAt(point.x(), point.y()) && port.equals(portAt(point.x(), point.y()))) {
                    ports.put(node.id + (port.output() ? ":out:" : ":in:") + port.key(), point);
                }
            }
        }
        for (WireHit wire : wireHits) {
            wires.put(wire.id(), wire.points().stream().map(point -> previewPoint(point.x(), point.y())).toList());
        }
        return new DollEditorScreen.PreviewGraphView(zoom, search == null ? query : search.getValue(),
                Map.copyOf(controls), Map.copyOf(cards), Map.copyOf(ports), Map.copyOf(wires));
    }
    private DollEditorScreen.PreviewPoint previewPoint(double x, double y) {
        return new DollEditorScreen.PreviewPoint(viewport.x() + cameraX + x * zoom, viewport.y() + cameraY + y * zoom);
    }
    void setSearch(String value) { query = value; if (search != null) search.setValue(value); }
    void setCategory(int index) { category = index; paletteScroll = 0; build(); }
    boolean clickPalette(String kind) { GraphButton card = palette.get(kind); if (card == null || !card.visible) return false; double x = card.getX() + 3, y = Math.max(card.getY() + 3, paletteClip.y() + 3); return mouseClicked(x, y, 0) && mouseReleased(x, y, 0); }
    void selectFirst() { graph.nodes.stream().filter(n -> !n.definition().endpoint()).findFirst().ifPresent(n -> { selectedNode = n.id; if (!n.definition().fields().isEmpty()) edit(n, n.definition().fields().getFirst()); }); }
    void undo() { if (readOnly) return; graph.undo(); if (graph.activeSubroutine() == null) { graph.openSubroutine(""); } clearSelection(); build(); }
    void redo() { if (readOnly) return; graph.redo(); if (graph.activeSubroutine() == null) { graph.openSubroutine(""); } clearSelection(); build(); }
    void newDraft() { readOnly = diagnostics = false; savedDraft = null; draftBeforeView = null; graph.replace(preview ? DollGraph.blank() : DollGraph.liveBlank()); graph.name = text("unnamed", "未命名任务"); clearSelection(); modalKind = ""; cameraReady = false; build(); fit(); }
    void open(String source, String name, boolean readOnly) {
        sensorSummary = null;
        if (savedDraft == null) { savedDraft = graph.json(); draftBeforeView = graph; savedX = cameraX; savedY = cameraY; savedZoom = zoom; }
        this.readOnly = readOnly; graph = DollGraph.read(source); subBack.clear(); savedViews.clear(); extractSelection = List.of();
        if (preview) graph.name = name + (readOnly ? "" : text("copy_suffix", " · 副本"));
        original = graph.json(); stale = false; recordSummary = ""; diagnostics = false; message = "";
        clearSelection(); modalKind = ""; build(); fit();
    }
    void returnDraft() {
        sensorSummary = null;
        if (savedDraft == null) { newDraft(); return; }
        graph = draftBeforeView; cameraX = savedX; cameraY = savedY; zoom = savedZoom;
        savedDraft = null; draftBeforeView = null; readOnly = stale = diagnostics = false;
        recordSummary = message = ""; clearSelection(); build();
    }
    private void clearSelection() { selectedNode = null; selectedEdge = null; multiSelected.clear(); wireStart = null; executionNode = null; gesture = Gesture.NONE; focusedIssue = null; }
    void executionStep(int step) {
        if (!readOnly || step <= 0) return;
        List<String> ordered = graph.steps();
        if (step <= ordered.size()) { executionNode = ordered.get(step - 1); selectedNode = executionNode; }
    }
    private String stepName(String id) {
        int index = graph.steps().indexOf(id);
        return index < 0 ? liveText("unlinked") : String.format(Locale.ROOT, "%02d", index + 1);
    }
    static String dimensionName(ResourceLocation dimension) {
        return liveText(switch (dimension.toString()) {
            case "minecraft:the_nether" -> "nether";
            case "minecraft:the_end" -> "end";
            case "minecraft:overworld" -> "overworld";
            default -> "other_world";
        });
    }
    private ResourceLocation dimension(DollGraph.Node node) {
        if (node == null) return worldDimension;
        if (graph.connection(node.id, "target") != null) {
            var target = graph.targetAtStep(node);
            if (target != null) return target.dimension();
            if (graph.pending(node)) return worldDimension;
            var position = graph.target(node).position();
            return position != null ? position.dimension() : worldDimension;
        }
        try {
            return node.values.get("target") instanceof com.google.gson.JsonObject value
                    ? com.bitsson.gensokyou.ritual.doll.DollWorldTarget.read(value).dimension() : worldDimension;
        } catch (RuntimeException invalid) { return worldDimension; }
    }
    private void changed() { build(); }

    private void build() {
        if (font == null || viewport == null) return;
        clearWidgets(); setFocused(null); clips.clear(); surfaces.clear(); palette.clear(); toolbarButtons.clear(); search = null; nameEdit = null; callLimitEdit = null; parameterEdits.clear();
        issueHits.clear();
        if (showLibrary) buildLibrary();
        if (showSettings) buildSettings();
        buildToolbar();
        if (!modalKind.isEmpty()) buildModal();
    }
    private void buildToolbar() {
        int top = canvas.y() + unit(7, 4), h = unit(22, 21), small = unit(46, 23), right = canvas.x() + canvas.w() - 8;
        int exampleW = unit(40, 31), newW = savedDraft != null ? unit(62, 54) : unit(44, 34);
        int next = right - exampleW - 6 - newW;
        if (detached() && editorAction != null) {
            if (!readOnly) button(liveText("copy"), next, top, right - next, h, () -> editorAction.accept("copy"), true, null, true);
        } else {
            button(text("example", "示例"), right - exampleW, top, exampleW, h, () -> { graph.replace(currentExample()); clearSelection(); diagnostics = false; build(); fit(); }, !readOnly, null, true);
            button(savedDraft != null ? text("return_draft", "返回草稿") : text("new", "新建"), next, top, newW, h, () -> { if (savedDraft != null) returnDraft(); else newDraft(); }, true, null, true);
        }
        headerActionsX = readOnly && editorAction != null ? right : next;
        if (!readOnly && canvas.w() > 220) {
            headerActionsX = next - small * 2 - 8;
            button(liveText("redo"), next - small - 4, top, small, h, this::redo, graph.canRedo(), null, true);
            button(liveText("undo"), headerActionsX, top, small, h, this::undo, graph.canUndo(), null, true);
        }
        int bottom = canvas.y() + canvas.h() - unit(23, 19), x = canvas.x() + 6, ctlH = unit(20, 17);
        button(text("fit", "全览"), x, bottom, unit(32, 28), ctlH, this::fit, true, null, true); x += unit(35, 31);
        button(text("home", "定位开始"), x, bottom, unit(52, 42), ctlH, () -> graph.nodes.stream().filter(n -> n.kind.equals("start")).findFirst().ifPresent(n -> focus(n.id)), true, null, true); x += unit(58, 47);
        button("−", x, bottom, unit(20, 18), ctlH, () -> zoomAt(zoom / 1.15, viewport.x() + viewport.w() / 2.0, viewport.y() + viewport.h() / 2.0), true, null, true); x += unit(22, 20);
        button(Math.round(zoom * 100) + "%", x, bottom, unit(36, 33), ctlH, () -> zoomAt(1, viewport.x() + viewport.w() / 2.0, viewport.y() + viewport.h() / 2.0), true, null, true); x += unit(38, 35);
        button("＋", x, bottom, unit(20, 18), ctlH, () -> zoomAt(zoom * 1.15, viewport.x() + viewport.w() / 2.0, viewport.y() + viewport.h() / 2.0), true, null, true);
        if (!graph.activeSub.isEmpty()) {
            button(text("back_root", "← 返回"), canvas.x() + 8, top, unit(62, 50), h, this::leaveSubroutine, true, null, true);
        }
        // View controls and validation stay put. Selection tools grow from the right.
        x += unit(31, 26);
        int checkW = unit(108, 96);
        GraphButton validation = button(checkLabel(graph.check()), x, bottom, checkW, ctlH,
                this::toggleDiagnostics, true, null, true);
        validation.diagnostic = true;
        int deleteX = canvas.x() + canvas.w() - 6 - unit(64, 56);
        int groupX = deleteX - unit(62, 56);
        countsBox = new Rect(x + checkW + 4, bottom, groupX - x - checkW - 8, ctlH);
        if (!readOnly && !selectionForExtraction().isEmpty())
            button(text("extract", "创建组合"), groupX, bottom, deleteX - groupX - 4, ctlH, this::openExtractModal, true, null, true);
        if (canDelete()) button(text("delete_selected", "删除  Del"), deleteX, bottom, unit(64, 56), ctlH, this::deleteSelection, true, null, true);
    }
    private String checkLabel(DollGraph.Check check) {
        return check.issues().isEmpty() ? text("valid", "✓ 连接检查通过") : text("issues", "! %s 项需要处理", check.issues().size());
    }
    private void toggleDiagnostics() {
        diagnostics = !diagnostics;
        diagnosticScroll = settingsScroll = 0;
        focusedIssue = null;
        build();
    }
    private int legendTop() { return library.y() + library.h() - unit(64, 54); }
    private void buildLibrary() {
        int pad = unit(25, 12), x = library.x() + pad, y = library.y() + unit(51, 31), w = library.w() - pad * 2;
        int third = (w - 6) / 3;
        button(text("actions", "行为"), x, y, third, unit(24, 21), () -> { category = 0; paletteScroll = 0; build(); }, true, null, false).selected = category == 0;
        button(text("flows", "流程"), x + third + 3, y, third, unit(24, 21), () -> { category = 1; paletteScroll = 0; build(); }, true, null, false).selected = category == 1;
        button(text("operations", "运算"), x + (third + 3) * 2, y, third, unit(24, 21), () -> { category = 2; paletteScroll = 0; build(); }, true, null, false).selected = category == 2;
        y += unit(32, 25);
        search = input(new Rect(x, y, w, unit(26, 20)), query, text("search", "搜索卡片"), 96, null, value -> { query = value; paletteScroll = 0; rebuildPalette(); });
        int listEnd = legendTop() - 7;
        if (category == 1 && !readOnly) {
            int comboY = listEnd - unit(24, 20);
            button(text("new_combo", "新建组合"), x, comboY, w, unit(24, 20), this::newSubroutine, true, null, false);
            listEnd = comboY - 6;
        }
        int listTop = y + unit(32, 24);
        paletteClip = new Rect(x, listTop, w, Math.max(1, listEnd - listTop));
        for (String kind : availableKinds()) {
            GraphButton card = button(title(kind), x, paletteClip.y(), w, paletteStride() - 4, () -> add(kind, null), !readOnly, paletteClip, false);
            card.kind = kind; palette.put(kind, card);
        }
        rebuildPalette();
    }
    private List<String> visibleKinds() {
        String normalized = query.trim().toLowerCase(Locale.ROOT);
        return availableKinds().stream().filter(k -> (title(k) + subtitle(k)).toLowerCase(Locale.ROOT).contains(normalized)).toList();
    }
    private List<String> availableKinds() {
        if (preview) return category == 0 ? DollGraph.ACTIONS : category == 1 ? DollGraph.FLOWS : DollGraph.OPERATIONS;
        return editableKinds.stream().filter(k -> group(k) == category).toList();
    }
    private static int group(String kind) {
        if (DollGraph.OPERATIONS.contains(kind) || DollOperations.LOGIC.contains(kind)) return 2;
        if (List.of(DollVariables.DECLARE, DollVariables.READ, DollVariables.SET, DollFlow.CONDITION, DollSubroutines.CALL).contains(kind)) return 1;
        return 0;
    }
    private int paletteStride() { return unit(39, 36); }
    private int sectionHeight() { return unit(20, 17); }
    private void rebuildPalette() {
        if (paletteClip == null) return;
        paletteSections.clear();
        var kinds = visibleKinds();
        var secondary = kinds.stream().filter(k -> category == 0 ? DollSensors.KINDS.contains(k)
                : category == 1 && List.of("variable", "binding", "number", DollVariables.DECLARE, DollVariables.READ, DollVariables.SET).contains(k)).toList();
        if (kinds.size() > secondary.size()) {
            String title = category == 0 ? text("single_work", "单步工作")
                    : category == 2 ? text("operation_group", "赋值与运算")
                    : preview ? text("branch_group", "分支与循环") : text("flows", "流程");
            paletteSections.add(new PaletteSection(title, kinds.stream().filter(k -> !secondary.contains(k)).toList()));
        }
        if (!secondary.isEmpty()) paletteSections.add(new PaletteSection(category == 0
                ? text("sensor_group", "探知卡") : text("value_group", "变量与取值"), secondary));
        paletteScroll = Math.clamp(paletteScroll, 0, Math.max(0, paletteContentHeight() - paletteClip.h()));
        int y = paletteClip.y() - paletteScroll;
        for (GraphButton card : palette.values()) card.visible = false;
        for (var section : paletteSections) {
            y += sectionHeight();
            for (String kind : section.kinds()) {
                GraphButton card = palette.get(kind);
                card.setY(y);
                card.visible = y + card.getHeight() > paletteClip.y() && y < paletteClip.y() + paletteClip.h();
                y += paletteStride();
            }
        }
    }
    private int paletteContentHeight() {
        int height = 0;
        for (var section : paletteSections) height += sectionHeight() + section.kinds().size() * paletteStride();
        return Math.max(0, height - 4);
    }
    private int settingsContentHeight() { return unit(245, 191); }
    private boolean canCancelEdit() { return editorAction != null && detached() && !readOnly; }
    private int settingsFooter() { return settings.y() + settings.h() - (canCancelEdit() ? unit(128, 94) : unit(96, 76)); }
    private void buildSettings() {
        int pad = unit(25, 13), x = settings.x() + pad, w = settings.w() - pad * 2;
        int footer = settingsFooter();
        settingsClip = new Rect(x, settings.y() + unit(54, 30), w, Math.max(25, footer - settings.y() - unit(62, 34)));
        settingsScroll = Math.clamp(settingsScroll, 0, Math.max(0, settingsContentHeight() - settingsClip.h()));
        int y = settingsClip.y() - settingsScroll;
        nameEdit = input(new Rect(x, y + unit(16, 13), w, unit(25, 22)), graph.name, text("task_name", "任务命名"), 32, settingsClip, value -> { if (!nameRemembered) { graph.remember(); nameRemembered = true; } graph.name = value; });
        nameEdit.setEditable(!readOnly); nameRemembered = false;
        for (String mode : List.of("once", "shift")) {
            int half = (w - 6) / 2;
            button(liveText(mode), x + (mode.equals("once") ? 0 : half + 6), y + unit(67, 58), half, unit(25, 22), () -> {
                if (!graph.mode.equals(mode)) { graph.remember(); graph.mode = mode; changed(); }
            }, !readOnly, settingsClip, false).selected = graph.mode.equals(mode);
        }
        int detailW = unit(72, 65);
        if (diagnostics) button(text("collapse", "收起"), x + w - 49, y + unit(113, 96), 49, unit(23, 20),
                this::toggleDiagnostics, true, settingsClip, false);
        else button(text("estimate_detail", "查看组成"), x + w - detailW, y + unit(113, 96), detailW, unit(23, 20), () -> { modalKind = "estimate"; build(); }, true, settingsClip, false);
        button(primaryLabel(), x, footer + unit(35, 25), w, unit(33, 28), this::createTask, true, null, false).primary = true;
        if (canCancelEdit()) button(liveText("cancel_edit"), x, footer + unit(76, 58), w, unit(26, 22),
                () -> editorAction.accept("return"), true, null, false);
    }
    private String primaryLabel() {
        if (editorAction == null) return readOnly ? text("edit_copy", "编辑副本  →") : text("create", "创建任务  →");
        if (stale) return liveText("reload");
        return detached() ? liveText(changedOriginal() ? "update_return" : "return") : text("create", "创建任务并返回");
    }
    private boolean nameRemembered;
    private void createTask() {
        if (editorAction != null && detached() && (stale || !changedOriginal())) { editorAction.accept(stale ? "reload" : "return"); return; }
        if (readOnly) { readOnly = false; executionNode = null; graph.name += text("copy_suffix", " · 副本"); build(); return; }
        if (!accessValid || !graph.check().issues().isEmpty()) { if (!diagnostics) toggleDiagnostics(); return; }
        create.accept(graph.name.trim(), graph.mode.equals("shift"));
    }
    private EditBox input(Rect rect, String value, String hint, int max, Rect clip, Consumer<String> changed) {
        EditBox edit = new EditBox(font, rect.x() + 8, rect.y() + Math.max(3, (rect.h() - font.lineHeight) / 2), Math.max(12, rect.w() - 16), Math.min(12, rect.h() - 4), Component.literal(hint));
        surfaces.add(new Surface(rect, clip, edit));
        edit.setBordered(false); edit.setTextShadow(false); edit.setTextColor(INK); edit.setTextColorUneditable(MUTED); edit.setMaxLength(max); edit.setValue(value); edit.setHint(Component.literal(hint)); edit.setResponder(changed); addRenderableWidget(edit); if (clip != null) clips.put(edit, clip); return edit;
    }
    private GraphButton button(String label, int x, int y, int w, int h, Runnable action, boolean enabled, Rect clip, boolean toolbar) {
        GraphButton button = new GraphButton(x, y, Math.max(1, w), h, label, action); button.active = enabled; addRenderableWidget(button); if (clip != null) clips.put(button, clip); if (toolbar) toolbarButtons.add(button); return button;
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float tick) {
        pointerX = mouseX; pointerY = mouseY;
        var check = graph.check();
        if (focusedIssue != null && check.issues().stream().noneMatch(this::isFocusedIssue)) focusedIssue = null;
        updateStateButtons(check);
        drawCanvas(g);
        if (full || showLibrary || showSettings) {
            if (!full && (showLibrary || showSettings)) g.fill(canvas.x(), canvas.y(), canvas.x() + canvas.w(), canvas.y() + canvas.h(), 0x60443225);
            if (showLibrary) drawLibrary(g);
            if (showSettings) drawSettings(g, check);
        }
        for (Surface surface : surfaces) { if (modalChild(surface.widget())) continue; clip(g, surface.clip()); drawInputSurface(g, surface); if (surface.clip() != null) g.disableScissor(); }
        if (modalKind.isEmpty()) renderChildren(g, mouseX, mouseY, tick, false);
        else { renderChildren(g, -100, -100, tick, false); g.pose().pushPose(); g.pose().translate(0, 0, 400); drawModal(g); renderChildren(g, mouseX, mouseY, tick, true); g.pose().popPose(); }
        if (gesture == Gesture.PALETTE && moved) { canvasTip(g, title(paletteKind), mouseX, mouseY); return; }
        if (modalOpen() || variables != null || !canvasVisibleAt(mouseX, mouseY)) return;
        DollGraph.Port hovered = portAt(mouseX, mouseY);
        if (hovered != null) {
            canvasTip(g, portTip(hovered), mouseX, mouseY);
        } else if (editorAction != null && gesture == Gesture.NONE) {
            var card = nodeAt(mouseX, mouseY);
            if (card != null && (card.definition().sensor() || card.definition().variable() || card.definition().paired()
                    || DollOperations.LOGIC.contains(card.kind) || card.kind.equals("move") || card.kind.equals(DollVariables.SET))) {
                String tip = cardTip(card);
                if (!tip.isBlank()) canvasTip(g, tip, mouseX, mouseY);
            }
        }
    }
    private String portTip(DollGraph.Port port) {
        if (port.type().equals("flow")) return (port.label().isEmpty() ? "" : branchLabel(port.label()) + " · ")
                + (port.output() ? text("flow_out", "输出点") : text("flow_in", "接入点"));
        var node = graph.node(port.node());
        var def = node.definition();
        if (def.variable()) return port.type().isEmpty() ? liveText("variable_ref")
                : text("parameter_out", "%s参数输出", port.label() + " · " + DollVariableDialog.type(port.type()));
        if (port.output()) {
            String label = outputLabel(def, port.key());
            if (node.kind.equals(DollSubroutines.CALL)) {
                for (var info : dynamicOutputs(node)) if (info.key().equals(port.key())) { label = info.label(); break; }
            }
            return text("parameter_out", "%s参数输出", label + " · " + DollVariableDialog.type(port.type()));
        }
        var row = graph.rows(node).stream().filter(entry -> entry.key().equals(port.key())).findFirst().orElse(null);
        return text("parameter_in", "%s参数输入", (row == null ? port.key() : rowLabel(node, row)) + " · " + DollVariableDialog.type(port.type()));
    }
    // Keep both the background and glyphs in the terminal's scaled coordinate space.
    private void canvasTip(GuiGraphics g, String value, int mouseX, int mouseY) {
        var lines = font.split(Component.literal(value), Math.min(360, width - 24)).stream().limit(20).toList();
        int w = lines.stream().mapToInt(font::width).max().orElse(0) + 14;
        int h = lines.size() * (font.lineHeight + 2) + 8;
        int x = Math.clamp(mouseX + 10, 4, width - w - 4);
        int y = Math.clamp(mouseY >= h + 10 ? mouseY - h - 6 : mouseY + 10, 4, height - h - 4);
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.fill(x, y, x + w, y + h, 0xfa392b40);
        g.renderOutline(x, y, w, h, 0xffc9a36a);
        for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), x + 7, y + 5 + i * (font.lineHeight + 2), 0xfffff6dd, false);
        g.pose().popPose();
    }
    private boolean modalChild(AbstractWidget widget) {
        return widget instanceof GraphButton button ? button.modal : parameterEdits.contains(widget);
    }
    private void renderChildren(GuiGraphics g, int x, int y, float tick, boolean modalChildren) {
        for (var renderable : renderables) {
            if (!(renderable instanceof AbstractWidget widget) || modalChild(widget) != modalChildren) continue;
            Rect clip = clips.get(widget); clip(g, clip); boolean accepts = clip == null || clip.contains(x, y); widget.render(g, accepts ? x : -100, accepts ? y : -100, tick); if (clip != null) g.disableScissor();
        }
    }
    private void drawCanvas(GuiGraphics g) {
        g.fill(canvas.x(), canvas.y(), canvas.x() + canvas.w(), canvas.y() + canvas.h(), 0xfffaf4e4);
        clip(g, viewport);
        art.draw(g, "canvas-paper", viewport.x(), viewport.y(), viewport.w(), viewport.h());
        int star = Math.min(230, viewport.w() / 3);
        art.draw(g, "star-chart", viewport.x() + 12, viewport.y() + viewport.h() / 2, star, star * 5 / 4);
        art.draw(g, "star-chart", viewport.x() + viewport.w() - star, viewport.y() + viewport.h() * 2 / 3, star * 2 / 3, star * 5 / 6);
        g.fill(viewport.x(), viewport.y(), viewport.x() + viewport.w(), viewport.y() + viewport.h(), 0x38fff9e9);
        int captionX = viewport.x() + stageSide() + 8, captionY = stageOpening.y() + 7;
        String caption = zoom < .72 ? text("overview_caption", "流程全览 · 滚轮放大查看参数") : text("caption", "流程从「开始」沿线执行");
        if (canvasClear(captionX, captionY, font.width(caption), font.lineHeight))
            g.drawString(font, caption, captionX, captionY, MUTED, false);
        if (graph.nodes.stream().noneMatch(n -> !n.definition().endpoint())) {
            int y = viewport.y() + viewport.h() / 2;
            if (canvasClear(viewport.x(), y, viewport.w(), 18))
                centered(g, text("empty", "从左侧点选卡片，或拖入画布"), viewport.x(), y, viewport.w(), 18, INK, 1);
        }
        clip(g, stageOpening);
        g.pose().pushPose(); g.pose().translate(viewport.x() + cameraX, viewport.y() + cameraY, 0); g.pose().scale((float) zoom, (float) zoom, 1);
        if (wireStart != null) wireStart = graph.port(wireStart.node(), wireStart.key(), wireStart.output());
        wireHits.clear();
        var hover = stable() && canvasVisibleAt(pointerX, pointerY) ? nodeAt(pointerX, pointerY) : null;
        highlighted = hover == null ? null : graph.connection(hover.id, "target");
        for (DollGraph.Edge edge : graph.edges) {
            var from = graph.port(edge.from(), edge.output(), true); var to = graph.port(edge.to(), edge.input(), false);
            if (from == null || to == null) continue;
            var points = route(from, to); wireHits.add(new WireHit(edge.id(), points));
            var selected = graph.choices.get(edge.from());
            boolean skipped = graph.skipped.contains(edge.from()) || graph.skipped.contains(edge.to())
                    || selected != null && selected != edge.output().equals("yes")
                    || edge.input().equals("b") && graph.shortCircuits.contains(edge.to());
            String type = skipped ? "skipped" : selected != null ? "selected" : edge.type();
            drawWire(g, points, type, edge.id().equals(selectedEdge) || edge == highlighted);
        }
        if (wireStart != null) { DollGraph.Point p = world(pointerX, pointerY); DollGraph.Port tip = new DollGraph.Port("", "", !wireStart.output(), wireStart.type(), "", p.x(), p.y()); drawWire(g, wireStart.output() ? route(wireStart, tip) : route(tip, wireStart), wireStart.type(), true); }
        g.pose().pushPose();
        g.pose().scale(1, 1, 1f / (graph.nodes.size() + 2));
        var ordered = graph.steps();
        int frontOrder = 0;
        var front = selectedNode == null ? null : graph.node(selectedNode);
        for (DollGraph.Node node : graph.nodes) {
            int order = ordered.indexOf(node.id) + 1;
            if (node == front) frontOrder = order;
            else { drawNode(g, node, order); g.pose().translate(0, 0, 1); }
        }
        if (front != null) drawNode(g, front, frontOrder);
        g.pose().popPose();
        g.pose().popPose();
        // Card depth is compressed to [0,1). Keep the selection and stage above it,
        // including when a dragged card crosses the tied upper corners.
        g.pose().pushPose();
        g.pose().translate(0, 0, 1);
        if (gesture == Gesture.BOX) {
            int bx = (int) Math.min(pressX, boxEndX), by = (int) Math.min(pressY, boxEndY);
            int bw = (int) Math.abs(boxEndX - pressX), bh = (int) Math.abs(boxEndY - pressY);
            g.fill(bx, by, bx + bw, by + bh, 0x287d529c); g.renderOutline(bx, by, bw, bh, 0xff9262af);
        }
        g.disableScissor();
        g.pose().translate(0, 0, 1);
        stage(g);
        g.pose().popPose();
        g.disableScissor();
        drawCanvasBars(g);
        g.renderOutline(canvas.x(), canvas.y(), canvas.w(), canvas.h(), 0xffc6ad80);
    }
    private void updateStateButtons(DollGraph.Check check) {
        for (GraphButton b : toolbarButtons) {
            String label = b.getMessage().getString();
            if (label.endsWith("%")) b.setMessage(Component.literal(Math.round(zoom * 100) + "%"));
            if (label.equals(liveText("undo"))) b.active = graph.canUndo();
            if (label.equals(liveText("redo"))) b.active = graph.canRedo();
            if (b.diagnostic) { b.setMessage(Component.literal(checkLabel(check))); b.selected = diagnostics; b.warning = !check.issues().isEmpty(); }
        }
        for (var widget : children()) if (widget instanceof GraphButton b && b.primary && !b.modal) {
            b.setMessage(Component.literal(primaryLabel()));
            b.active = readOnly || detached() && (!changedOriginal() || stale) || accessValid && check.issues().isEmpty();
        }
    }
    private void drawCanvasBars(GuiGraphics g) {
        g.fill(canvas.x() + 1, canvas.y() + 1, canvas.x() + canvas.w() - 1, viewport.y(), 0xfffbf5e5);
        g.fill(canvas.x() + 1, viewport.y() - 1, canvas.x() + canvas.w() - 1, viewport.y(), 0xffd7c5a1);
        String state = readOnly ? liveText("view") : detached() ? liveText("edit") : liveText("new");
        int badgeW = Math.min(110, Math.round(font.width(state) * fontScale() * .9f) + 14), badgeX = canvas.x() + 10;
        var active = graph.activeSubroutine();
        if (active == null) {
            g.fill(badgeX, canvas.y() + 8, badgeX + badgeW, viewport.y() - 8, 0xffeee2c8);
            centered(g, state, badgeX + 4, canvas.y() + 8, badgeW - 8, viewport.y() - canvas.y() - 16, MUTED, .9f);
        }
        int titleX = badgeX + (active == null ? badgeW : unit(62, 50)) + 10;
        String titleText = (graph.name.isBlank() ? text("unnamed", "未命名任务") : graph.name)
                + (active == null ? "" : " › " + active.name);
        boolean feedback = modalKind.isEmpty() && !message.isBlank();
        if (feedback) titleText = message;
        else if (wireStart != null) titleText = text("wire_hint", "连接同类端口 · Esc 取消");
        centered(g, titleText, titleX, canvas.y() + 1, Math.max(0, headerActionsX - titleX - 10), viewport.y() - canvas.y() - 2,
                feedback ? WARNING : wireStart != null ? PLUM : INK, feedback ? .88f : 1.12f);
        int statusY = canvas.y() + canvas.h() - unit(26, 21);
        g.fill(canvas.x() + 1, statusY, canvas.x() + canvas.w() - 1, canvas.y() + canvas.h() - 1, 0xfff4ecd9);
        g.fill(canvas.x() + 1, statusY, canvas.x() + canvas.w() - 1, statusY + 1, 0xffcdb78f);
        int divider = canvas.x() + unit(184, 167);
        g.fill(divider, statusY + 6, divider + 1, canvas.y() + canvas.h() - 6, 0xffd9c8a6);
        String counts = text("counts", "%s 张卡片 · %s 条连线", graph.nodes.size(), graph.edges.size());
        float scale = Math.min(.85f, countsBox.w() / Math.max(1f, font.width(counts) * fontScale()));
        centered(g, counts, countsBox.x(), countsBox.y(), countsBox.w(), countsBox.h(), MUTED, scale);
    }
    private void stage(GuiGraphics g) {
        int side = stageSide(), corner = Math.round(side * 194f / 106), top = stageTop();
        int left = viewport.x(), right = left + viewport.w(), y = viewport.y(), bottom = y + viewport.h();
        // All three crops share one scale, including the height of the hanging swags.
        int span = Math.max(1, viewport.w() - side * 2 + 2), tiles = Math.max(1, Math.round(span / (float) side));
        for (int i = 0; i < tiles; i++) {
            int a = left + side - 1 + span * i / tiles, b = left + side - 1 + span * (i + 1) / tiles;
            art.draw(g, "stage-swag", a, y, b - a + 1, top);
        }
        art.draw(g, "stage-left-top", left, y, side, corner);
        art.draw(g, "stage-right-top", right - side, y, side, corner);
        art.draw(g, "stage-left-column", left, y + corner - 1, side, bottom - y - corner - 5);
        art.draw(g, "stage-right-column", right - side, y + corner - 1, side, bottom - y - corner - 5);
        art.draw(g, "stage-left-bottom", left, bottom - 6, side, 6);
        art.draw(g, "stage-right-bottom", right - side, bottom - 6, side, 6);
    }
    private int stageSide() { return Math.max(12, Math.min(unit(46, 32), Math.min(viewport.w() / 5, viewport.h() / 3))); }
    private int stageTop() { return Math.max(4, Math.round(stageSide() * 38f / 106)); }
    private void drawNode(GuiGraphics g, DollGraph.Node node, int order) {
        var def = node.definition(); int x = (int) node.x, y = (int) node.y, w = (int) def.width(), h = (int) DollGraph.height(node);
        boolean selected = node.id.equals(selectedNode) || multiSelected.contains(node.id), hovered = modalKind.isEmpty() && canvasVisibleAt(pointerX, pointerY) && nodeAt(pointerX, pointerY) == node;
        boolean overview = zoom < .72, tiny = zoom < .36;
        int shadow = Math.max(2, (int) Math.ceil(2 / zoom));
        if (!def.endpoint()) g.fill(x + 12 + shadow, y + 12 + shadow, x + w - 9 + shadow, y + h - 9 + shadow, 0x285a4028);
        if (def.endpoint()) {
            art.draw(g, node.kind, x, y, w, h);
            boolean start = node.kind.equals("start");
            float scale = nodeTextScale(1.05f, .95);
            String name = title(node.kind);
            int textWidth = Math.min(w - 24, Math.round(font.width(name) * scale)), textHeight = Math.round(font.lineHeight * scale);
            nodeText(g, name, x + Math.round(w * (start ? .487f : .46f)) - textWidth / 2,
                    y + Math.round(h * (start ? .48f : .46f)) - textHeight / 2, textWidth + 2, INK, 1.05f, .95);
        } else {
            art.sliced(g, def.value() ? "card-value" : node.kind.equals("put") || node.kind.equals("menu_put") ? "card-storage-rim" : "card-action-rim", x, y, w, h);
            if (hovered || selected) g.fill(x + 20, y + 35, x + w - 20, y + h - 30, selected ? 0x147d529c : 0x16d7b566);
            if (!tiny && !def.value() && !def.dialog() && !def.paired()) {
                String heading = (order > 0 ? String.format(Locale.ROOT, "%02d  ", order) : "") + title(node.kind);
                nodeText(g, heading, x + 52, y + 28, w - 72, INK, 1.18f, .94);
            }
            if (tiny && graph.version >= DollTaskGraph.CONDITIONAL_VERSION && !def.paired()) {
                String name = title(node.kind);
                var ref = def.variable() ? graph.declaration(node) : graph.targetDeclaration(node);
                String value = ref == null ? "" : ref.name();
                if (node.kind.equals(DollOperations.COMPARE)) value = optionSummary(node);
                if (def.sensor()) value = sensorState(node);
                nodeText(g, name, x + 22, y + h / 2 - (value.isEmpty() ? 14 : 29), w - 44, INK, 1, .78);
                if (!value.isEmpty()) nodeText(g, value, x + 22, y + h / 2 + 6, w - 44, 0xff754983, 1, .75);
            } else if (def.variable()) {
                var d = graph.declaration(node);
                boolean declaration = node.kind.equals(DollVariables.DECLARE);
                var value = d == null ? null : graph.overrides.getOrDefault(d.id(), d.initial());
                String caption = title(node.kind) + (declaration && d.parameter() ? " · " + DollVariableDialog.tr("input") : "")
                        + (declaration && d.local() ? " · " + text("scope_local", "组合局部") : "");
                nodeText(g, caption, x + 33, y + 21, w - 54, INK, 1, .86);
                String name = d == null ? liveText("variable_ref") : d.name().isBlank() ? liveText("variable_name") : d.name() + " · " + DollVariableDialog.type(d.type());
                fieldSurface(g, x + 20, y + 40, w - 40, 24, name, false);
                var stack = DollVariableDialog.icon(value);
                if (!stack.isEmpty()) flatItem(g, stack, x + 24, y + 68);
                int left = stack.isEmpty() ? 25 : 45;
                nodeText(g, DollVariableDialog.summary(value), x + left, y + 72, w - left - 24, 0xff745084, 1, .85);
                if (readOnly) nodeText(g, DollVariableDialog.tr("view"), x + 25, y + 89, w - 50, GREEN, .87f, .75);
                if (highlighted != null && highlighted.from().equals(node.id)) nodeOutline(g, x, y, w, h, VIOLET_PORT, 2);
            } else if (def.paired()) {
                boolean condition = node.kind.equals(DollFlow.CONDITION);
                String caption = title(node.kind) + (overview ? "" : "  ↗ " + node.value("pair"));
                nodeText(g, caption, x + 43, y + (condition ? 29 : 47), w - 64, INK, 1, .9);
                if (condition) {
                    var edge = graph.connection(node.id, "test");
                    var value = readOnly ? graph.decisionLabel(node.id) : edge == null ? rowSummary(node, graph.rows(node).getFirst()) : linkSummary(edge);
                    fieldSurface(g, x + 22, y + 54, w - 48, 27, value, edge != null);
                    var doc = graph.document();
                    if (!readOnly && doc != null && doc.condition(node.id)) {
                        var p = doc.program();
                        nodeText(g, liveText("side_cost", p.sidePrice(node.id, true), p.sidePrice(node.id, false)), x + 23, y + 92, w - 46, MUTED, .94f, .8);
                    }
                } else {
                    nodeText(g, branchLabel("yes"), x + 50, y + 23, 68, INK, .95f, .69);
                    nodeText(g, branchLabel("no"), x + 118, y + 23, 88, INK, .95f, .69);
                }
            } else if (tiny) {
                nodeText(g, title(node.kind), x + 18, y + 22, w - 36, INK, 1.05f, .9);
                var rows = graph.rows(node);
                if (!rows.isEmpty()) nodeText(g, rowSummary(node, rows.getFirst()).stripLeading(), x + 20, y + h / 2 + 8, w - 40, 0xff80613d, 1, .85);
            } else if (def.value() || node.kind.equals(DollVariables.SET) || node.kind.equals(DollSubroutines.CALL)) {
                icon(g, node.kind, x + (def.value() ? 37 : 42), y + (def.value() ? 20 : 28), def.value() ? 15 : 17);
                int titleX = def.value() ? 57 : 64;
                String option = optionSummary(node);
                int titleRoom = w - titleX - 22 - (option.isEmpty() ? 0 : 58);
                nodeText(g, title(node.kind), x + titleX, y + (def.value() ? 23 : 29), titleRoom, INK, 1.05f, .95);
                if (!option.isEmpty()) nodeText(g, option, x + w - 62, y + (def.value() ? 23 : 29), 54, 0xff8b6d47, .9f, .75);
                var rows = graph.rows(node);
                for (int i = 0; i < rows.size(); i++) {
                    var row = rows.get(i);
                    int top = (int) DollGraph.rowY(node, i);
                    nodeText(g, rowLabel(node, row), x + 20, top + 8, 32, 0xff8b6d47, .95f, .85);
                    DollGraph.Edge edge = row.config() ? null : graph.connection(node.id, row.key());
                    String value = row.key().equals("ref") ? targetSummary(node) : edge != null ? linkSummary(edge) : rowSummary(node, row);
                    fieldSurface(g, x + 54, top, w - 74, 27, value, edge != null || row.key().equals("ref"));
                }
                if (rows.isEmpty() && def.outputs().isEmpty()) nodeText(g, subtitle(node.kind), x + 22, y + 48, w - 44, MUTED, .9f, .8);
                if (rows.isEmpty() && def.sensor()) nodeText(g, subtitle(node.kind), x + 22, y + 48, w - 44, MUTED, .9f, .8);
            } else for (int i = 0; i < def.fields().size(); i++) {
                DollGraph.Field field = def.fields().get(i); int row = y + 54 + i * 33;
                if (editorAction != null && node.kind.equals("move")) {
                    String value = display(node, field);
                    boolean wrap = font.width(value) * nodeTextScale(1, .9) > w - 70 && zoom >= .6;
                    fieldSurface(g, x + 24, row, w - 54, 27, wrap ? "" : value, graph.connection(node.id, field.key()) != null);
                    if (wrap) {
                        int split = value.lastIndexOf(',') + 1;
                        nodeText(g, value.substring(0, split), x + 31, row + 2, w - 70, INK, .95f, .79);
                        nodeText(g, value.substring(split).strip(), x + 31, row + 14, w - 70, INK, .95f, .79);
                    }
                    if (!worldDimension.equals(dimension(node))) {
                        g.fill(x+21, row+28, x+w-25, row+43, 0xffffead7);
                        nodeText(g, liveText("reselect", dimensionName(dimension(node))), x+25, row+30, w-55, 0xff983219, 1f, .8);
                    }
                    continue;
                }
                String name = fieldLabel(node.kind, field);
                if (overview && name.codePointCount(0, name.length()) > 1) name = name.substring(0, name.offsetByCodePoints(0, 1));
                nodeText(g, name, x + 25, row + 8, 30, 0xff8b6d47, .95f, .85);
                DollGraph.Edge edge = graph.connection(node.id, field.key());
                ItemStack stack = edge == null && field.type().equals("item") ? item(node.value(field.key())) : ItemStack.EMPTY;
                String value = display(node, field).stripLeading();
                fieldSurface(g, x + 59, row, w - 84, 27, stack.isEmpty() ? value : "", edge != null);
                if (!stack.isEmpty()) {
                    flatItem(g, stack, x + 64, row + 5);
                    int textY = row + Math.max(2, Math.round((27 - font.lineHeight * nodeTextScale(1, .9)) / 2));
                    nodeText(g, value, x + 85, textY, w - 116, INK, 1, .9);
                }
            }
            int footerY = y + h - (def.value() ? 29 : 31);
            var outputInfos = dynamicOutputs(node);
            for (int i = 0; i < outputInfos.size() && !(tiny && graph.version >= DollTaskGraph.CONDITIONAL_VERSION); i++) {
                String name = outputInfos.get(i).label();
                float scale = nodeTextScale(1f, .84);
                int room = w - 51;
                int width = Math.min(room, (int)Math.ceil(font.width(name) * scale) + 2);
                int baseline = (int) DollGraph.outputY(node, i) - Math.round(font.lineHeight * scale / 2);
                nodeText(g, name, x + w - 28 - width, baseline, width, 0xff963919, 1f, .84);
                if (def.sensor()) nodeText(g, sensorState(node), x + 22, baseline, room - width - 6, MUTED, .95f, .8);
                else if (!overview && room - width > font.width(text("returns", "返回")) + 12)
                    nodeText(g, text("returns", "返回"), x + 23, baseline, room - width - 6, MUTED, .95f, .8);
            }
            if (!overview && !def.variable() && def.branches().isEmpty() && outputInfos.isEmpty() && !node.kind.equals("move")) {
                nodeText(g, text("continue_footer", "执行后继续"), x + 25, footerY, w - 54, MUTED, .9f, .8);
            } else if ((!tiny || def.paired()) && !def.branches().isEmpty()) for (int i = 0; i < def.branches().size(); i++) {
                int center = x + w * (i + 1) / (def.branches().size() + 1);
                nodeText(g, branchLabel(def.branches().get(i)) + (overview ? "" : " ↓"), center - 32, footerY - 9, 82, INK, .95f, .7);
            }
        }
        if (graph.skipped.contains(node.id) || graph.shortCircuits.contains(node.id)) {
            boolean right = graph.shortCircuits.contains(node.id);
            if (!right) g.fill(x + 10, y + 8, x + w - 10, y + h - 8, 0x9af4eddf);
            int badge = right ? 74 : h / 2 - 13;
            g.fill(x + 22, y + badge, x + w - 22, y + badge + 26, 0xfff5e2cc);
            nodeText(g, liveText(right ? "skip_right" : "skipped"), x + 30, y + badge + 4, w - 60, 0xff843c32, 1.1f, .9);
        } else if (readOnly && !graph.choices.isEmpty() && order > 0) {
            nodeOutline(g, x, y, w, h, GREEN, 1);
            g.fill(x + w - 48, y, x + w - 1, y + 21, GREEN);
            nodeText(g, "#" + order, x + w - 45, y + 2, 42, 0xffffffff, .96f, .82);
        }
        boolean flagged = focusedIssue != null && node.id.equals(focusedIssue.node());
        if (selected || hovered || flagged) nodeOutline(g, x - 3, y - 3, w + 6, h + 6, flagged ? WARNING : selected ? 0xff9262af : 0xffc19a52, selected ? 1.5 : 1);
        if (node.id.equals(executionNode)) { nodeOutline(g, x - 6, y - 6, w + 12, h + 12, 0xff679a58, 2); nodeText(g, text("current_step", "当前步骤"), x + 8, y - Math.max(20, (int) (14 / zoom)), w - 16, GREEN, 1, 1); }
        for (DollGraph.Port port : graph.ports(node)) drawPort(g, port, port.equals(wireStart));
        if (flagged) drawIssueTarget(g, node, focusedIssue);
    }
    // Compress the native +150 item depth into one card layer.
    private void flatItem(GuiGraphics g, ItemStack stack, int x, int y) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 0.2f);
        g.pose().scale(1, 1, .001f);
        g.renderItem(stack, x, y);
        g.pose().popPose();
    }

    private void fieldSurface(GuiGraphics g, int x, int y, int w, int h, String value, boolean linked) {
        DollGraph.Point pointer = world(pointerX, pointerY);
        boolean hovered = modalKind.isEmpty() && canvasVisibleAt(pointerX, pointerY) && pointer.x() >= x && pointer.x() < x + w && pointer.y() >= y && pointer.y() < y + h;
        g.fill(x, y, x + w, y + h, linked ? 0xfff0e7f2 : hovered ? 0xffffefcc : 0xfffffbf1);
        nodeOutline(g, x, y, w, h, hovered ? 0xffbd8e43 : linked ? 0xffad8cbb : 0xffcdb68d, hovered ? 1.4 : .65);
        int textY = y + Math.max(2, Math.round((h - font.lineHeight * nodeTextScale(1, .9)) / 2));
        nodeText(g, value, x + 7, textY, w - 14, linked ? 0xff79558b : INK, 1, .9);
    }
    private static final int INPUT = 0xff116e94, OUTPUT = 0xffbe4725, VIOLET_PORT = 0xff8e58aa;
    static void arrow(GuiGraphics g, int left, int right, int y, int thick, boolean out, int ink) {
        int tip = out ? right : left, sign = out ? -1 : 1;
        for (int edge = 1; edge >= 0; edge--) {
            int color = edge == 1 ? 0xfffff6db : ink;
            int head = 3 * thick + 2;
            g.fill(left + (out ? 0 : head), y-thick-edge, right - (out ? head : 0)+1, y+thick+edge+1, color);
            for (int i=0; i<=head; i++) {
                int x = tip + sign*i;
                g.fill(x-edge,y-i-edge,x+1+edge,y+i+edge+1,color);
            }
        }
    }

    private void drawPort(GuiGraphics g, DollGraph.Port p, boolean active) {
        int x = (int) Math.round(p.x()), y = (int) Math.round(p.y()), radius = Math.max(4, (int) Math.ceil(3.5 / zoom));
        int color = p.type().equals("flow") ? p.output() ? 0xff9660b0 : 0xff368eab : p.type().equals("number") || p.type().equals("slot") ? 0xffb57b2e : 0xff398f7e;
        boolean hovered = modalKind.isEmpty() && canvasVisibleAt(pointerX, pointerY) && p.equals(portAt(pointerX, pointerY));
        boolean compatible = wireStart != null && p.output() != wireStart.output() && p.type().equals(wireStart.type()) && !p.node().equals(wireStart.node());
        int border = Math.max(1, (int) Math.ceil(1 / zoom));
        if (!p.type().equals("flow")) {
            int left = x - (p.output() ? 30 : 41);
            int ink = p.output() ? OUTPUT : INPUT;
            int thick = Math.clamp(radius / 3, 2, 4);
            if (active || hovered || compatible) nodeOutline(g, left-2, y-thick*4-1, x-left+5, thick*8+3, active ? VIOLET_PORT : ink, 1.5);
            arrow(g, left, x, y, thick, p.output(), ink);
            return;
        }
        for (int i = -radius; i <= radius; i++) {
            int half = radius - Math.abs(i);
            g.fill(x - half, y + i, x + half + 1, y + i + 1, 0xfffcf5e2);
            if (half >= border && Math.abs(i) <= radius - border) g.fill(x - half + border, y + i, x + half - border + 1, y + i + 1, color);
        }
        if (active || hovered || compatible) nodeOutline(g, x - radius - border, y - radius - border, (radius + border) * 2 + 1, (radius + border) * 2 + 1, active ? 0xff8e58aa : hovered ? 0xffc08a36 : 0xff629f77, active || hovered ? 1.5 : 1);
    }
    private float nodeTextScale(float base, double screenMinimum) { return (float) Math.max(base, screenMinimum / zoom); }
    private void nodeText(GuiGraphics g, String value, int x, int y, int width, int color, float base, double screenMinimum) {
        if (value.isEmpty() || width <= 0) return;
        float scale = nodeTextScale(base, screenMinimum);
        int available = Math.max(0, (int) Math.floor(width / scale));
        String shown = value;
        if (font.width(shown) > available) shown = available >= font.width("…") ? font.plainSubstrByWidth(shown, available - font.width("…")) + "…" : "";
        g.pose().pushPose(); g.pose().translate(x, y, 0); g.pose().scale(scale, scale, 1);
        g.drawString(font, shown, 0, 0, color, false); g.pose().popPose();
    }
    private boolean canvasClear(int x, int y, int width, int height) {
        var from = world(x - 4, y - 4);
        var to = world(x + width + 4, y + height + 4);
        return graph.nodes.stream().noneMatch(n -> n.x < to.x() && n.x + n.definition().width() + 12 > from.x()
                && n.y < to.y() && n.y + DollGraph.height(n) > from.y());
    }
    private void nodeOutline(GuiGraphics g, int x, int y, int w, int h, int color, double pixels) {
        int stroke = Math.max(1, Math.min(Math.min(w, h) / 2, (int) Math.ceil(pixels / zoom)));
        g.fill(x, y, x + w, y + stroke, color); g.fill(x, y + h - stroke, x + w, y + h, color);
        g.fill(x, y + stroke, x + stroke, y + h - stroke, color); g.fill(x + w - stroke, y + stroke, x + w, y + h - stroke, color);
    }
    private void icon(GuiGraphics g, String kind, int x, int y, int size) {
        if (DollGraph.ACTIONS.contains(kind)) art.draw(g, "glyph-" + kind, x, y, size, size + 2);
        else { String id = switch (kind) {
            case DollSensors.SELF -> "minecraft:compass";
            case DollSensors.WORKSHOP -> "minecraft:crafting_table";
            case DollSensors.BAG -> "minecraft:bundle";
            case DollSensors.COUNT -> "minecraft:comparator";
            case DollSensors.CHESTS -> "minecraft:spyglass";
            case "branch", DollVariables.SET, "op_arithmetic" -> "minecraft:redstone";
            case "repeat", "op_concat" -> "minecraft:string";
            case "binding", "op_position", "op_split_position" -> "minecraft:compass";
            case "op_list", "op_list_append", "op_list_length", "op_list_get" -> "minecraft:paper";
            case "op_item", "op_split_item" -> "minecraft:chest";
            default -> kind.equals("number") ? "minecraft:paper" : "minecraft:book";
        }; g.pose().pushPose(); g.pose().translate(x, y, 0); g.pose().scale(size / 16f, size / 16f, 1); flatItem(g, item(id), 0, 0); g.pose().popPose(); }
    }
    private ItemStack item(String id) { ResourceLocation location = ResourceLocation.tryParse(id); return location == null ? ItemStack.EMPTY : BuiltInRegistries.ITEM.getOptional(location).map(ItemStack::new).orElse(ItemStack.EMPTY); }
    private String sensorState(DollGraph.Node node) {
        if (node.id.equals(graph.failedSensor)) return liveText(graph.readingStatus.equals("sensor_waiting") ? "sensor_waiting" : "sensor_failed");
        for (var r : graph.readings.reversed()) if (r.sensor().equals(node.id)) {
            if (r.value() instanceof DollValue.Sequence list) return liveText(r.truncated() ? "sensor_cut" : "sensor_total", list.items().size());
            return DollVariableDialog.summary(r.value());
        }
        return liveText(graph.omittedSensors.contains(node.id) ? "sensor_omitted" : "sensor_pending");
    }
    private String cardTip(DollGraph.Node card) {
        var definition = card.definition();
        if (graph.skipped.contains(card.id)) return title(card.kind) + " · " + liveText("skipped");
        if (definition.paired()) {
            String tip = title(card.kind) + " · " + liveText("locate_pair", card.value("pair"));
            if (card.kind.equals(DollFlow.CONDITION)) tip += "\n" + (readOnly ? graph.decisionLabel(card.id) : subtitle(card.kind));
            return tip;
        }
        if (DollOperations.LOGIC.contains(card.kind)) return title(card.kind) + " · " + subtitle(card.kind)
                + (graph.shortCircuits.contains(card.id) ? "\n" + liveText("skip_right") : "");
        if (definition.sensor()) {
            String tip = title(card.kind) + " · " + DollVariableDialog.type(DollSensors.output(card.kind))
                    + "\n" + liveText("hint." + card.kind) + "\n" + sensorState(card);
            for (var r : graph.readings) if (r.sensor().equals(card.id)) tip += "\n" + DollVariableDialog.readingTitle(r);
            return tip;
        }
        if (definition.variable()) {
            var declaration = graph.declaration(card);
            if (declaration == null) return "";
            var tip = new StringBuilder(declaration.name() + " · " + DollVariableDialog.type(declaration.type()));
            if (card.kind.equals(DollVariables.READ)) {
                var steps = graph.consumingSteps(card.id);
                for (int step : steps) {
                    var value = graph.valuesBefore(step).get(declaration.id());
                    if (value != null) tip.append("\n").append(liveText("step_value", String.format(Locale.ROOT, "%02d", step),
                            DollVariableDialog.summary(value)));
                }
                if (steps.isEmpty()) tip.append("\n").append(DollVariableDialog.detail(
                        graph.overrides.getOrDefault(declaration.id(), declaration.initial())));
            } else {
                tip.append("\n").append(DollVariableDialog.detail(
                        graph.overrides.getOrDefault(declaration.id(), declaration.initial())));
                for (var observation : graph.observations()) if (observation.ref().equals(declaration.id()))
                    tip.append("\n").append(liveText("step_value", String.format(Locale.ROOT, "%02d", observation.step()),
                            DollVariableDialog.summary(observation.before()) + " → " + DollVariableDialog.summary(observation.after())));
            }
            return tip.toString();
        }
        if (card.kind.equals("move")) {
            int step = graph.stepOf(card.id);
            var target = graph.targetAtStep(card);
            String label = stepName(card.id) + "   " + (target == null ? liveText(graph.pending(card) ? "sensor_pending" : "unresolved")
                    : target.coordinates());
            var edge = graph.connection(card.id, "target");
            if (edge != null) label += " · " + linkSummary(edge);
            if (target != null && !worldDimension.equals(target.dimension()))
                label += " · " + liveText("other_target", stepName(card.id), dimensionName(target.dimension()));
            return label;
        }
        if (card.kind.equals(DollVariables.SET)) {
            var declaration = graph.targetDeclaration(card);
            if (declaration == null) return liveText("variable_ref");
            int step = graph.stepOf(card.id);
            var before = graph.valuesBefore(step).get(declaration.id());
            var after = graph.valueAtStep(card);
            return declaration.name() + " · " + DollVariableDialog.summary(before) + " → "
                    + (after == null ? liveText(graph.pending(card) ? "sensor_pending" : "unresolved") : DollVariableDialog.summary(after));
        }
        return "";
    }

    private String rowSummary(DollGraph.Node node, DollGraph.Row row) {
        if (node.kind.equals("binding")) return displayTarget(node.value(row.key()));
        if (row.key().equals("ref")) return targetSummary(node);
        var raw = graph.rowValue(node, row.key());
        if (raw == null && row.key().equals("center")) return liveText("sensor_default");
        if (raw == null) return text("unfilled", "待填写");
        try {
            var value = DollValue.read(row.type(), raw, true, d -> true);
            return DollVariableDialog.summary(value);
        } catch (RuntimeException invalid) { return text("unfilled", "待填写"); }
    }
    private String targetSummary(DollGraph.Node node) {
        var declaration = graph.targetDeclaration(node);
        return declaration == null ? liveText("variable_ref") : declaration.name() + " · " + DollVariableDialog.type(declaration.type());
    }
    private String linkSummary(DollGraph.Edge edge) {
        var source = graph.node(edge.from());
        return liveText("linked") + " · " + (source == null ? text("missing_source", "来源已移除")
                : title(source.kind) + " · " + outputLabel(source.definition(), edge.output()));
    }
    private String optionSummary(DollGraph.Node node) {
        return switch (node.kind) {
            case DollOperations.COMPARE -> DollVariableDialog.tr("op." + node.value("op")).split(" ", 2)[0] + " " + DollVariableDialog.type(node.value("type"));
            case com.bitsson.gensokyou.ritual.doll.DollOperations.ARITHMETIC -> switch (node.value("op")) {
                case "sub" -> "−"; case "mul" -> "×"; case "div" -> "÷"; default -> "+";
            };
            case com.bitsson.gensokyou.ritual.doll.DollOperations.LIST,
                 com.bitsson.gensokyou.ritual.doll.DollOperations.APPEND,
                 com.bitsson.gensokyou.ritual.doll.DollOperations.LENGTH,
                 com.bitsson.gensokyou.ritual.doll.DollOperations.GET -> DollVariableDialog.type(node.value("element"));
            case com.bitsson.gensokyou.ritual.doll.DollOperations.POSITION -> {
                var dimension = ResourceLocation.tryParse(node.value("dimension"));
                yield dimension == null ? "" : dimensionName(dimension);
            }
            case DollSubroutines.CALL -> switch (node.value("mode")) {
                case "count" -> "×" + node.value("count");
                case "each" -> "遍历";
                case "while" -> "条件";
                default -> "单次";
            };
            default -> "";
        };
    }

    private String display(DollGraph.Node node, DollGraph.Field field) {
        DollGraph.Edge edge = graph.connection(node.id, field.key());
        if (editorAction != null && node.kind.equals("move")) {
            var resolved = graph.targetAtStep(node);
            if (resolved == null && graph.pending(node)) return liveText("sensor_pending");
            String value = resolved != null ? resolved.coordinates() : DollVariableDialog.coordinate(graph.target(node));
            return (edge == null ? "" : DollVariableDialog.tr("link") + " · ") + value;
        }
        if (edge != null) { DollGraph.Node source = graph.node(edge.from()); return source == null ? text("missing_source", "来源已移除") : title(source.kind) + " · " + outputLabel(source.definition(), edge.output()); }
        String value = node.value(field.key());
        if (node.values.get(field.key()) instanceof com.google.gson.JsonObject address) {
            try { return com.bitsson.gensokyou.ritual.doll.DollWorldTarget.read(address).coordinates(); }
            catch (RuntimeException ignored) { }
        }
        if (field.type().equals("item")) { ItemStack item = item(value); return item.isEmpty() ? value : "    " + item.getHoverName().getString(); }
        if (field.type().equals("boolean")) return Boolean.parseBoolean(value) ? branchLabel("yes") : text("false", "不满足");
        return displayTarget(value);
    }
    private String displayTarget(String value) { return switch (value) { case "东仓 · 南面" -> text("source_binding", "东仓 · 南面"); case "东炉 · 原料槽" -> text("target_binding", "东炉 · 原料槽"); case "工房入口" -> text("workshop_entry", "工房入口"); default -> value; }; }
    private List<DollGraph.Point> route(DollGraph.Port from, DollGraph.Port to) {
        return route(graph, from, to);
    }
    static List<DollGraph.Point> route(DollGraph graph, DollGraph.Port from, DollGraph.Port to) {
        if (from.type().equals("flow")) return flowRoute(from, to);
        List<DollGraph.Point> result = new ArrayList<>();
        double lane = Math.max(from.x(), to.x()) + 32; DollGraph.Node source = graph.node(from.node()), target = graph.node(to.node());
        result.add(new DollGraph.Point(from.x(), from.y()));
        if (source != null && target != null && from.x() < target.x - 24) { double lead = from.x() + 26, bridge = Math.min(source.y, target.y) - 10; result.add(new DollGraph.Point(lead, from.y())); result.add(new DollGraph.Point(lead, bridge)); result.add(new DollGraph.Point(lane, bridge)); }
        result.add(new DollGraph.Point(lane, result.getLast().y())); result.add(new DollGraph.Point(lane, to.y())); result.add(new DollGraph.Point(to.x(), to.y()));
        return result;
    }
    static List<DollGraph.Point> flowRoute(DollGraph.Port from, DollGraph.Port to) {
        List<DollGraph.Point> points = new ArrayList<>();
        double distance = Math.max(35, Math.abs(to.y() - from.y()) * .5);
        for (int i = 0; i <= 32; i++) {
            double t = i / 32.0, s = 1 - t;
            points.add(new DollGraph.Point(s*s*s*from.x() + 3*s*t*t*to.x() + t*t*t*to.x() + 3*s*s*t*from.x(),
                    s*s*s*from.y() + 3*s*s*t*(from.y()+distance) + 3*s*t*t*(to.y()-distance) + t*t*t*to.y()));
        }
        return points;
    }
    private void drawWire(GuiGraphics g, List<DollGraph.Point> points, String type, boolean selected) {
        boolean hovered = false;
        if (modalKind.isEmpty() && canvasVisibleAt(pointerX, pointerY) && nodeAt(pointerX, pointerY) == null) {
            DollGraph.Point pointer = world(pointerX, pointerY);
            for (int i = 1; i < points.size(); i++) if (distance(pointer, points.get(i - 1), points.get(i)) < 5 / zoom) { hovered = true; break; }
        }
        paintWire(g, points, type, zoom, selected, hovered);
    }
    static void paintWire(GuiGraphics g, List<DollGraph.Point> points, String type, double zoom, boolean selected, boolean hovered) {
        int start = type.equals("flow") ? 0xff9c63bc : type.equals("number") ? 0xffbb7e2b : 0xff3b9482;
        int end = type.equals("flow") ? 0xff7953a0 : type.equals("number") ? 0xffa66b29 : 0xff327d79;
        if (type.equals("skipped")) start = end = 0xffb6aea2;
        if (type.equals("selected")) start = end = GREEN;
        int outline = Math.max(3, (int) Math.ceil((selected || hovered ? 5.5 : 4) / zoom));
        int stroke = Math.max(2, (int) Math.ceil((selected || hovered ? 3 : 2) / zoom));
        for (int i = 1; i < points.size(); i++)
            line(g, points.get(i - 1), points.get(i), 0xfffff9e9, outline);
        for (int i = 1; i < points.size(); i++) {
            int color = selected ? 0xff75459a : hovered ? 0xffa46638 : mix(start, end, i / (double) points.size());
            line(g, points.get(i - 1), points.get(i), color, stroke);
        }
        if ((type.equals("flow") || type.equals("selected") || type.equals("skipped")) && points.size() == 33) {
            var mid = points.get(16);
            double size = Math.max(6, 4 / zoom);
            for (int sign : new int[]{-1, 1}) line(g, new DollGraph.Point(mid.x() + sign * size, mid.y() - size), mid, end, stroke);
        }
    }
    private static int mix(int a, int b, double f) { return 0xff000000 | (int) (((a >> 16) & 255) * (1-f) + ((b >> 16) & 255) * f) << 16 | (int) (((a >> 8) & 255) * (1-f) + ((b >> 8) & 255) * f) << 8 | (int) ((a & 255) * (1-f) + (b & 255) * f); }
    private static void line(GuiGraphics g, DollGraph.Point a, DollGraph.Point b, int color, int thickness) {
        double dx = b.x() - a.x(), dy = b.y() - a.y();
        double length = Math.hypot(dx, dy);
        if (length < .01) return;
        g.pose().pushPose();
        g.pose().translate(a.x(), a.y(), 0);
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotation((float) Math.atan2(dy, dx)));
        g.fill(0, -thickness / 2, (int) Math.ceil(length), (thickness + 1) / 2, color);
        g.pose().popPose();
    }
    private void drawLibrary(GuiGraphics g) {
        art.sliced(g, "frame-library", library.x(), library.y(), library.w(), library.h());
        centered(g, text("library", "工作卡片"), library.x() + 28, library.y() + unit(20, 12), library.w() - 56, unit(18, 15), INK, 1.2f);
        clip(g, paletteClip);
        for (var section : paletteSections) {
            int heading = palette.get(section.kinds().getFirst()).getY() - sectionHeight() + 4;
            small(g, section.title(), paletteClip.x() + 2, heading, paletteClip.w() - 26, MUTED, .9f);
            rightLabel(g, Integer.toString(section.kinds().size()), paletteClip.x() + paletteClip.w() - 24, heading, 20, MUTED, .85f);
        }
        if (paletteSections.isEmpty()) label(g, text("no_cards", "没有匹配的卡片"), paletteClip.x(), paletteClip.y() + 15, paletteClip.w(), MUTED);
        g.disableScissor();
        drawScrollbar(g, paletteClip.x() + paletteClip.w() + 1, paletteClip.y(), 2, paletteClip.h(), paletteScroll, paletteContentHeight());
        int y = legendTop() + 6, x = paletteClip.x();
        g.fill(x, legendTop(), x + paletteClip.w(), legendTop() + 1, 0xffd8c4a0);
        centered(g, text(category == 2 ? "value_legend" : "flow_legend", category == 2 ? "← 输入  → 输出" : "▸ 流程 · 上入下出"), x, y, paletteClip.w(), 13, 0xff806544, .85f);
        int mid = x + paletteClip.w()/2;
        arrow(g, x+6, x+21, y+23, 1, false, INPUT);
        arrow(g, mid+5, mid+20, y+23, 1, true, OUTPUT);
        centered(g, text("input", "输入"), x+23, y+17, paletteClip.w()/2-24, 13, INPUT, .95f);
        centered(g, text("output", "输出"), mid+22, y+17, paletteClip.w()/2-24, 13, OUTPUT, .95f);
    }
    private void drawSettings(GuiGraphics g, DollGraph.Check check) {
        art.sliced(g, "frame-settings", settings.x(), settings.y(), settings.w(), settings.h());
        centered(g, text("settings", "任务设置"), settings.x() + 28, settings.y() + unit(20, 12), settings.w() - 56, unit(18, 15), INK, 1.2f);
        clip(g, settingsClip); int x = settingsClip.x(), y = settingsClip.y() - settingsScroll, w = settingsClip.w();
        small(g, text("task_name", "任务命名"), x, y, w, 0xff806544, .9f); small(g, text("run_mode", "运行方式"), x, y + unit(51, 44), w, 0xff806544, .9f);
        g.fill(x, y + unit(103, 88), x+w, y + unit(104, 89), 0xffd8c4a0);
        if (diagnostics) drawDiagnostics(g, check.issues());
        else drawEstimate(g, x, y, w, check);
        g.disableScissor();
        if (!diagnostics) drawScrollbar(g, x + w + 4, settingsClip.y(), 3, settingsClip.h(), settingsScroll, settingsContentHeight());
        int footer = settingsFooter(); g.fill(x, footer, x + w, footer + 1, 0xffcfb98f);
        String status = readOnly ? (sensorSummary == null ? recordSummary : sensorSummary.get())
                : saveStatus == null ? text("saved", "本机草稿已保存") : saveStatus.get();
        var lines = font.split(Component.literal(status), w);
        if (lines.size() == 1) centered(g, status, x, footer, w, 34, MUTED, 1f);
        else for (int i = 0; i < Math.min(3, lines.size()); i++) g.drawString(font, lines.get(i), x, footer + 4 + i * 10, MUTED, false);
    }
    private void drawEstimate(GuiGraphics g, int x, int y, int w, DollGraph.Check check) {
        small(g, text("estimate", "运行预估"), x, y + unit(120, 101), w-76, INK, 1.02f);
        var doc = preview ? null : graph.document();
        small(g, liveText(doc != null && doc.conditional() ? "max_steps" : "work_cards", workCount()), x, y + unit(154, 125), w, INK, 1f);
        int cost = preview ? check.cost() : workCount();
        small(g, text("complexity", "复杂度上界"), x, y + unit(183, 146), w - 64, 0xff806544, .96f);
        rightLabel(g, cost + " / " + complexityLimit, x + w - 64, y + unit(183, 146), 64, 0xff557746, .96f);
        int meter = y + unit(202, 162); g.fill(x, meter, x + w, meter + 3, 0xffe5d9bf);
        if (cost > 0) g.fill(x, meter, x + Math.max(3, w * Math.min(cost, complexityLimit) / complexityLimit), meter + 3, 0xff829e6c);
        small(g, text("power", "每轮最多耗灵"), x, y + unit(217, 174), w - 64, 0xff806544, .96f);
        rightLabel(g, text("power_value", "%s 灵", preview ? cost * 2 : doc == null ? cost : Math.max(cost, doc.price())), x + w - 64, y + unit(217, 174), 64, INK, .96f);
    }

    private void drawInputSurface(GuiGraphics g, Surface surface) {
        Rect b = surface.box(); boolean focused = surface.widget().isFocused();
        g.fill(b.x(), b.y(), b.x() + b.w(), b.y() + b.h(), focused ? 0xfffffcf4 : 0xfffffaef);
        g.renderOutline(b.x(), b.y(), b.w(), b.h(), focused ? 0xffad813f : 0xffcdb790);
        if (focused) g.fill(b.x() + 1, b.y() + b.h() - 2, b.x() + b.w() - 1, b.y() + b.h() - 1, 0xffd6ad66);
    }
    private void drawScrollbar(GuiGraphics g, int x, int y, int w, int h, int scroll, int content) {
        if (content <= h) return;
        int thumbH = Math.min(h, Math.max(20, h * h / Math.max(1, content)));
        int thumbY = y + (h - thumbH) * scroll / Math.max(1, content - h);
        g.fill(x, y, x + w, y + h, 0xffe5d8bb);
        g.fill(x, thumbY, x + w, thumbY + thumbH, 0xffaf8c50);
    }

    private Rect diagnosticRect() {
        int inset = unit(144, 122);
        return new Rect(settingsClip.x(), settingsClip.y() + inset, settingsClip.w(), settingsClip.h() - inset);
    }
    private void drawDiagnostics(GuiGraphics g, List<DollGraph.Issue> issues) {
        Rect b = diagnosticRect();
        issueHits.clear();
        small(g, text("diagnostics", "编排检查") + "  " + issues.size(), b.x(), settingsClip.y() + unit(120, 101),
                b.w() - 54, issues.isEmpty() ? GREEN : WARNING, 1.02f);
        int w = b.w() - 6, lineH = font.lineHeight + 3;
        if (issues.isEmpty()) {
            diagnosticScroll = issueScrollMax = 0;
            g.drawWordWrap(font, Component.literal(text("validation_ok", "✓ 流程连通、端口类型与必填项检查通过。")),
                    b.x() + 6, b.y() + 10, w - 12, GREEN);
            return;
        }
        var lines = issues.stream().map(i -> font.split(Component.literal(issueText(i)), w - 18)).toList();
        int content = lines.stream().mapToInt(row -> 34 + row.size() * lineH).sum() - 6;
        issueScrollMax = Math.max(0, content - b.h());
        diagnosticScroll = Math.clamp(diagnosticScroll, 0, issueScrollMax);
        int y = b.y() - diagnosticScroll;
        clip(g, b);
        for (int i = 0; i < issues.size(); i++) {
            var issue = issues.get(i);
            var row = lines.get(i);
            int h = 28 + row.size() * lineH;
            if (y >= b.y() + b.h()) break;
            if (y + h > b.y()) {
                Rect bounds = new Rect(b.x(), y, w, h);
                boolean locate = graph.node(issue.node()) != null || nameIssue(issue) || graph.subroutine(issue.node()) != null;
                if (locate) issueHits.add(new IssueHit(bounds, issue));
                boolean chosen = isFocusedIssue(issue);
                boolean hover = locate && !modalOpen() && b.contains(pointerX, pointerY) && bounds.contains(pointerX, pointerY);
                g.fill(b.x(), y, b.x() + w, y + h, chosen ? 0xffffe5d4 : hover ? 0xffffefd7 : 0xfffff8eb);
                g.renderOutline(b.x(), y, w, h, chosen ? WARNING : hover ? GOLD : 0xffdfc4a5);
                g.fill(b.x(), y, b.x() + 3, y + h, WARNING);
                small(g, text("issue_number", "问题 %s", i + 1), b.x() + 9, y + 7, w / 2, WARNING, .92f);
                if (locate) rightLabel(g, text("locate", "定位 ↗"), b.x() + w / 2, y + 7, w / 2 - 8, PLUM, .85f);
                for (int j = 0; j < row.size(); j++) g.drawString(font, row.get(j), b.x() + 9, y + 22 + j * lineH, INK, false);
            }
            y += h + 6;
        }
        g.disableScissor();
        drawScrollbar(g, b.x() + b.w() - 3, b.y(), 3, b.h(), diagnosticScroll, content);
    }
    private boolean isFocusedIssue(DollGraph.Issue issue) {
        return focusedIssue != null && focusedIssue.node().equals(issue.node()) && focusedIssue.key().equals(issue.key())
                && java.util.Arrays.equals(focusedIssue.args(), issue.args());
    }
    private static String issueCode(DollGraph.Issue issue) {
        return issue.key().equals("server") ? issue.args()[0].toString() : issue.key();
    }
    private static boolean nameIssue(DollGraph.Issue issue) {
        return issueCode(issue).equals("graph_name") || issueCode(issue).equals("missing_name");
    }
    private void locateIssue(DollGraph.Issue issue) {
        if (nameIssue(issue)) {
            setFocused(nameEdit);
        } else if (graph.node(issue.node()) != null) {
            focus(issue.node());
        } else if (graph.subroutine(issue.node()) != null && !graph.activeSub.equals(issue.node())) {
            enterSubroutine(issue.node());
        }
        focusedIssue = issue;
    }
    private void drawIssueTarget(GuiGraphics g, DollGraph.Node node, DollGraph.Issue issue) {
        String detail = issue.args().length > 1 ? issue.args()[1].toString() : "";
        String key = switch (issueCode(issue)) {
            case "missing_exit", "missing_value", "invalid_number" -> detail;
            case "flow_open" -> detail.split(":", 2)[0];
            case "unreachable", "graph_unreachable" -> "in";
            case "target_format", "target_range", "target_dimension" -> "target";
            case "invalid_slot" -> "slot";
            default -> "";
        };
        if (key.isEmpty()) return;
        for (var port : graph.ports(node)) if (port.type().equals("flow") && port.key().equals(key)) {
            int r = (int) Math.ceil(8 / zoom);
            nodeOutline(g, (int) port.x() - r, (int) port.y() - r, r * 2 + 1, r * 2 + 1, WARNING, 2);
            return;
        }
        var rows = graph.rows(node);
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).key().equals(key)) {
            nodeOutline(g, (int) node.x + 18, (int) DollGraph.rowY(node, i) - 2, (int) node.definition().width() - 36, 31, WARNING, 1.5);
            return;
        }
    }
    private String issueText(DollGraph.Issue issue) {
        if (issue.key().equals("server")) {
            var node = graph.node(issue.node());
            var d = node != null && node.definition().variable() ? graph.declaration(node) : null;
            String label = d != null ? d.name() : node == null ? "" : node.definition().variable() ? title(node.kind)
                    : node.definition().value() ? title(node.kind) : stepName(issue.node()) + " " + title(node.kind);
            String code = issue.args()[0].toString();
            String detail = issue.args().length > 1 ? issue.args()[1].toString() : "";
            String prefix = label.isEmpty() ? "" : label + " · ";
            if (code.equals("flow_open")) {
                String port = detail.split(":", 2)[0];
                return prefix + (port.equals("yes") || port.equals("no") ? branchLabel(port) + " · " : "") + liveText(code);
            }
            if (code.equals("expr_index")) {
                String[] bits = detail.split(":");
                String index = bits.length >= 2 ? bits[bits.length - 2] : "";
                String size = bits.length >= 1 ? bits[bits.length - 1] : "";
                String upstream = bits.length >= 3 && graph.node(bits[0]) != null ? title(graph.node(bits[0]).kind) + " · " : "";
                return prefix + upstream + liveText(code, index, size);
            }
            String upstream = detail.isEmpty() || graph.node(detail) == null ? ""
                    : title(graph.node(detail).kind) + " · ";
            String count = detail.isEmpty() || graph.node(detail) != null ? "" : "#" + detail + " ";
            return prefix + upstream + count + liveText(code);
        }
        Object[] args = issue.args().clone(); if (args.length > 0 && args[0] instanceof String kind && DollGraph.DEFINITIONS.containsKey(kind)) { String first = kind; args[0] = title(kind); if (args.length > 1 && args[1] instanceof String key) { DollGraph.Field field = DollGraph.DEFINITIONS.get(first).fields().stream().filter(f -> f.key().equals(key)).findFirst().orElse(null); args[1] = field == null ? key.equals("next") ? text("next", "下一步") : branchLabel(key) : fieldLabel(first, field); } }
        return text("issue." + issue.key(), switch (issue.key()) { case "missing_start" -> "需要一张「开始」卡片。"; case "missing_name" -> "请填写任务名称。"; case "missing_action" -> "先添加至少一张工作卡片。"; case "unreachable" -> "「%s」还未接入开始流程。"; case "missing_exit" -> "「%s」的%s出口尚未连接。"; case "missing_value" -> "「%s」缺少%s。"; case "invalid_number" -> "「%s」的%s需要有效的正数，上限为 4,096。"; case "invalid_slot" -> "熔炉槽位需要 0、1 或 2。"; case "wire_self" -> "请连接另一张卡片上的端口。"; case "wire_direction" -> "请选择一个输出端口和一个输入端口。"; case "wire_type" -> "端口类型需要相同。"; case "wire_cycle" -> "流程回路需要使用有限重复的循环体和结束出口。"; case "value_cycle" -> "参数线形成了循环依赖，请更换来源。"; case "cost_limit" -> "复杂度上界超过五阶限额 4,096 点。"; case "duplicate_input" -> "每个输入端口只接受一个来源。"; case "duplicate_output" -> "每个流程出口只连接一个下一步。"; case "invalid_edge" -> "连线引用的端口或类型需要修复。"; case "import_limit" -> "原草稿超过导入深度或卡片数量上限。"; case "import_unknown" -> "原草稿包含待支持的步骤，请核对导入结果。";
            case "sub_name" -> "组合名称重复或无效。"; case "sub_used" -> "仍有调用卡引用这个组合，先删除或改接调用卡。";
            case "sub_port" -> "端口的稳定身份无效。"; case "sub_port_name" -> "端口名称重复或无效。"; case "sub_port_type" -> "端口类型无效。";
            case "call_ref" -> "请选择本任务已有的组合。"; case "call_mode" -> "执行方式无效。"; case "call_limit" -> "循环上限需要 1 到 64 的整数。";
            case "call_element" -> "当前元素需要选择一个单值入参。"; case "call_mode_list" -> "已有的列表返回口只用于单次调用，请改用单值返回。";
            case "call_linked" -> "签名被调用卡或连线引用，先处理受影响的连接。"; case "call_mode_conflict" -> "切换模式会改变返回类型，请先断开或改接受影响的连接。";
            case "call_cycle" -> "组合调用形成了递归，请调整引用。"; case "call_depth" -> "组合嵌套超过 4 层上限。";
            case "result_available" -> "组合结果在调用完成前不可读取，请把消费步骤放到调用之后。";
            case "extract_empty" -> "请先选中要提取的步骤。"; case "extract_missing" -> "选区包含已不存在的卡片。";
            case "extract_endpoint" -> "任务开始和结束卡留在主图。"; case "extract_scope" -> "变量声明卡留在原处，请改为在组合内单独声明。";
            case "extract_work" -> "请至少选中一张工作卡。"; case "extract_half_branch" -> "选区包含半个条件分支，请把配对的条件和汇合一起选中。";
            case "extract_entry" -> "选区需要唯一的外部入口。"; case "extract_exit" -> "选区需要唯一的外部出口。"; case "extract_disconnected" -> "选区需要是连续区域。";
            case "extract_local_scope" -> "选区引用了外层组合的局部变量，请先复制为任务变量或调整选区。";
            case "local_parameter" -> "组合局部变量只在组合内初始化。"; case "call_count_limit" -> "运行次数超过调用上限。";
            case "call_list_limit" -> "列表实际长度超过调用上限。"; case "call_count" -> "运行次数需要非负整数。";
            default -> "原草稿读取失败，请核对草稿内容。"; }, args);
    }
    private void edit(DollGraph.Node node, DollGraph.Field field) {
        if (readOnly || !preview && graph.connection(node.id, field.key()) != null) return;
        modalNode = node.id; modalField = field.key();
        modalKind = graph.connection(node.id, field.key()) == null ? "parameter" : "source";
        parameterValues = new String[]{node.value(field.key())};
        if (field.type().equals("position") || !preview && field.type().equals("target")) {
            if (node.values.get(field.key()) instanceof com.google.gson.JsonObject address) {
                var pos = DollWorldTarget.read(address).pos();
                parameterValues = new String[]{Integer.toString(pos.getX()), Integer.toString(pos.getY()), Integer.toString(pos.getZ())};
            } else {
                String[] axes = parameterValues[0].split(",\\s*");
                parameterValues = axes.length == 3 ? axes : new String[]{"", "", ""};
            }
        }
        build();
        if (!parameterEdits.isEmpty()) setFocused(parameterEdits.getFirst());
    }
    private boolean coordinatesOpen() { return modalKind.equals("parameter") && parameterValues.length == 3; }
    private boolean otherDimension() { return worldDimension != null && !worldDimension.equals(dimension(graph.node(modalNode))); }
    private void buildModal() {
        int w = Math.min(420, width - 26);
        int h = Math.min(coordinatesOpen() ? (otherDimension() ? 204 : 180) : modalKind.equals("call") ? 310 : modalKind.equals("extract") ? 270 : 270, height - 30);
        modal = new Rect((width - w) / 2, (height - h) / 2, w, h);
        int x = modal.x() + 22, y = modal.y() + 52, content = w - 44;
        if (modalKind.equals("parameter")) {
            DollGraph.Node node = graph.node(modalNode); DollGraph.Field field = fieldFor(node, modalField); if (field == null) { closeModal(); return; }
            int stride = (content + 11) / parameterValues.length;
            for (int i = 0; i < parameterValues.length; i++) {
                int axis = i;
                String hint = coordinatesOpen() ? "XYZ".substring(i, i + 1) : typeLabel(field.type());
                var edit = input(new Rect(x + i * stride, y + 26, stride - 11, 29), parameterValues[i], hint,
                        coordinatesOpen() ? 16 : field.type().equals("text") ? 256 : 160, null,
                        value -> { parameterValues[axis] = value; message = ""; });
                if (coordinatesOpen()) edit.setFilter(value -> value.matches("-?[0-9]*"));
                parameterEdits.add(edit);
            }
            if (field.type().equals("boolean")) {
                var edit = parameterEdits.getFirst();
                edit.setEditable(false);
                button(display(node, field), x, y + 64, content, 24,
                        () -> edit.setValue(Boolean.toString(!Boolean.parseBoolean(edit.getValue()))), true, null, false).modal = true;
            }
            GraphButton apply = button(text("apply", "应用"), modal.x() + w - 108, modal.y() + h - 41, 86, 28, this::applyParameter, true, null, false); apply.modal = true; apply.primary = true;
        } else if (modalKind.equals("call")) {
            int col = (content - 12) / 4;
            String[] modes = {"once", "count", "each", "while"};
            for (int i = 0; i < modes.length; i++) {
                String mode = modes[i];
                GraphButton pick = button(liveText("call_" + mode), x + i * (col + 4), y + 44, col, 25, () -> {
                    callDraftMode = mode; callDraftLimit = Math.clamp(callDraftLimit, 1, 31); ensureCallDraftElement(); build();
                }, !readOnly, null, false); pick.modal = true; pick.selected = callDraftMode.equals(mode);
            }
            var refName = graph.subroutine(callDraftRef);
            GraphButton refButton = button(text("call_ref", "组合") + " · " + (refName == null ? liveText("sub_missing") : refName.name),
                    x, y + 78, content, 25, this::cycleCallRef, true, null, false); refButton.modal = true;
            if (callDraftMode.equals(DollSubroutines.EACH)) {
                var def = graph.definition(callDraftRef);
                String portLabel = liveText("element_none");
                if (def != null) for (var p : def.inputs()) if (p.id().equals(callDraftElement)) portLabel = p.name();
                GraphButton element = button(text("call_element", "当前元素") + " · " + portLabel, x, y + 110, content, 25, this::cycleCallElement, true, null, false); element.modal = true;
            }
            if (!callDraftMode.equals(DollSubroutines.ONCE)) {
                callLimitEdit = input(new Rect(x, y + 138, 96, 27), Integer.toString(callDraftLimit), text("call_limit", "循环上限"), 2, null,
                        value -> { try { callDraftLimit = Math.clamp(Integer.parseInt(value.trim()), 1, DollSubroutines.MAX_ITERATIONS); } catch (RuntimeException ignored) { } });
                parameterEdits.add(callLimitEdit);
            }
            GraphButton apply = button(text("apply", "应用"), modal.x() + w - 108, modal.y() + h - 41, 86, 28, this::applyCallModal, !readOnly, null, false); apply.modal = true; apply.primary = true;
            if (!callDraftRef.isEmpty()) button(text("edit_inside", "编辑内部"), x, modal.y() + h - 41, 110, 28,
                    () -> { String id = callDraftRef; closeModal(); enterSubroutine(id); }, true, null, false).modal = true;
        } else if (modalKind.equals("extract")) {
            var edit = input(new Rect(x, y + 38, content, 27), parameterValues[0], text("combo_name", "组合名称"), 48, null,
                    value -> { parameterValues[0] = value; });
            parameterEdits.add(edit);
            GraphButton apply = button(text("apply", "应用"), modal.x() + w - 108, modal.y() + h - 41, 86, 28, this::applyExtract, !readOnly, null, false); apply.modal = true; apply.primary = true;
        } else { GraphButton close = button(text("close", "关闭"), modal.x() + w - 108, modal.y() + h - 41, 86, 28, this::closeModal, true, null, false); close.modal = true; }
        GraphButton close = button("×", modal.x() + w - 34, modal.y() + 12, 22, 22, this::closeModal, true, null, false); close.modal = true;
        if (modalKind.equals("delete_pair")) button(liveText("remove_pair"), x, modal.y() + h - 41, 170, 28, () -> {
            graph.delete(modalNode, null); modalKind = ""; clearSelection(); changed();
        }, !readOnly, null, false).modal = true;
        if (modalKind.equals("source")) { GraphButton disconnect = button(text("disconnect", "断开参数线"), x, modal.y() + h - 40, 115, 26, () -> { DollGraph.Edge edge = graph.connection(modalNode, modalField); graph.remember(); graph.edges.remove(edge); closeModal(); }, !readOnly, null, false); disconnect.modal = true; }
    }
    private void closeModal() { modalKind = ""; message = ""; build(); }
    private void applyParameter() {
        DollGraph.Node node = graph.node(modalNode); if (node == null || parameterEdits.isEmpty()) return;
        if (coordinatesOpen()) {
            int[] axes = new int[3];
            for (int i = 0; i < axes.length; i++) {
                try { axes[i] = Integer.parseInt(parameterValues[i]); }
                catch (NumberFormatException error) { message = liveText("target_format"); setFocused(parameterEdits.get(i)); return; }
            }
            try {
                var target = new DollWorldTarget(worldDimension == null ? net.minecraft.world.level.Level.OVERWORLD.location() : worldDimension,
                        new BlockPos(axes[0], axes[1], axes[2]), null);
                if (node.values.get(modalField) instanceof com.google.gson.JsonObject address && !otherDimension()
                        && DollWorldTarget.read(address).pos().equals(target.pos())) { closeModal(); return; }
                graph.remember();
                if (node.kind.equals(DollSubroutines.CALL)) {
                    var position = new com.google.gson.JsonObject();
                    position.addProperty("dimension", target.dimension().toString());
                    position.addProperty("x", target.pos().getX()); position.addProperty("y", target.pos().getY()); position.addProperty("z", target.pos().getZ());
                    node.values.add(modalField, position);
                } else node.values.add(modalField, preview ? new JsonPrimitive(target.coordinates()) : target.json());
            } catch (IllegalArgumentException error) { message = liveText("target_range"); return; }
            closeModal(); return;
        }
        DollGraph.Field field = fieldFor(node, modalField); if (field == null) { closeModal(); return; } String value = parameterValues[0];
        if (field.type().equals("number") || field.type().equals("slot")) { try { double n = Double.parseDouble(value); if (!Double.isFinite(n) || (field.type().equals("slot") ? !value.matches("[012]") : n <= 0 || n > 4096 || !node.kind.equals("wait") && n != Math.rint(n))) throw new NumberFormatException(); } catch (RuntimeException error) { message = text("parameter_invalid", "请输入有效数值；数量上限为 4,096。" ); return; } }
        if (value.isBlank()) { message = text("parameter_required", "请填写参数值。" ); return; }
        if (field.type().equals("item") && item(value).isEmpty()) { message = text("item_invalid", "请输入有效物品 ID，例如 minecraft:sand。" ); return; }
        graph.remember();
        if (node.kind.equals(DollSubroutines.CALL)) {
            try {
                if (field.type().equals("decimal") || field.type().equals("integer") || field.type().equals("number")) {
                    var number = new java.math.BigDecimal(value.trim());
                    if (field.type().equals("integer") && number.stripTrailingZeros().scale() > 0) throw new NumberFormatException();
                    node.values.add(field.key(), new JsonPrimitive(number));
                } else if (field.type().equals("boolean")) node.values.add(field.key(), new JsonPrimitive(Boolean.parseBoolean(value.trim())));
                else node.values.add(field.key(), new JsonPrimitive(value));
            } catch (NumberFormatException invalid) { message = text("parameter_invalid", "请输入有效数值；数量上限为 4,096。"); return; }
        } else node.values.add(field.key(), field.type().equals("boolean") ? new JsonPrimitive(Boolean.parseBoolean(value)) : new JsonPrimitive(value));
        closeModal();
    }
    private void drawModal(GuiGraphics g) {
        g.fill(0, 0, width, height, 0x88433224); g.fill(modal.x() + 3, modal.y() + 4, modal.x() + modal.w() + 3, modal.y() + modal.h() + 4, 0x50433224);
        g.fill(modal.x(), modal.y(), modal.x() + modal.w(), modal.y() + modal.h(), 0xfffff8e6); g.renderOutline(modal.x(), modal.y(), modal.w(), modal.h(), GOLD);
        g.fill(modal.x() + 1, modal.y() + 1, modal.x() + modal.w() - 1, modal.y() + 45, 0xfff0e2c5);
        g.fill(modal.x() + 22, modal.y() + modal.h() - 53, modal.x() + modal.w() - 22, modal.y() + modal.h() - 52, 0xffddc9a5);
        int x = modal.x() + 22, y = modal.y() + 18, w = modal.w() - 44;
        String heading = modalKind.equals("estimate") ? text("estimate_detail", "查看预估组成 ↗") : text("parameter", "卡片参数");
        if (modalKind.equals("delete_pair")) heading = liveText("remove_pair");
        if (modalKind.equals("call")) heading = title(DollSubroutines.CALL);
        if (modalKind.equals("extract")) heading = text("extract", "创建组合");
        DollGraph.Node node = graph.node(modalNode);
        if ((modalKind.equals("parameter") || modalKind.equals("source")) && node != null) {
            var field = fieldFor(node, modalField);
            if (field != null) heading = title(node.kind) + " · " + fieldLabel(node.kind, field);
        }
        centered(g, heading, modal.x() + 38, modal.y() + 12, modal.w() - 76, 24, INK, 1.05f); y += 38;
        if (modalKind.equals("parameter")) {
            for (Surface surface : surfaces) if (modalChild(surface.widget())) drawInputSurface(g, surface);
            if (coordinatesOpen()) {
                for (var edit : parameterEdits) label(g, edit.getMessage().getString(), edit.getX() - 6, y + 3, edit.getWidth(), INK);
                if (otherDimension()) small(g, liveText("replace_target", dimensionName(dimension(node)), dimensionName(worldDimension)),
                        x, y + 63, w, 0xffad4126, .95f);
            } else {
                label(g, text("immediate", "立即值"), x, y, w, MUTED);
                small(g, text("parameter_tip", "也可以连接其他卡片的同类型输出。"), x, modal.y() + modal.h() - 68, w, MUTED, .9f);
            }
        } else if (modalKind.equals("source") && node != null) { DollGraph.Field field = fieldFor(node, modalField); label(g, field == null ? "" : display(node, field), x, y + 12, w, INK); label(g, text("disconnect_tip", "断开后恢复卡片保存的立即值。"), x, y + 43, w, MUTED); }
        else if (modalKind.equals("call") && node != null) {
            for (Surface surface : surfaces) if (modalChild(surface.widget())) drawInputSurface(g, surface);
            if (!callDraftMode.equals(DollSubroutines.ONCE)) {
                label(g, text("call_limit", "循环上限"), x + 106, y + 144, w - 106, INK);
            }
            String hint = callDraftMode.equals("count") ? text("call_count_hint", "运行次数可手填或从「次数」输入连接。")
                    : callDraftMode.equals("each") ? text("call_element_hint", "对应输入口接受同类型列表，组合内取得当前单项。")
                    : callDraftMode.equals("while") ? text("call_condition_hint", "每次进入前重新判断布尔条件，可读取组合体更新的任务变量。")
                    : text("call_once_hint", "执行一次并按定义返回单值或列表。");
            small(g, hint, x, y + 174, w, MUTED, .88f);
            var spec = graph.callSpec(node);
            if (spec != null) {
                var def = graph.definition(spec.defId());
                StringBuilder ports = new StringBuilder(text("call_params", "参数") + ": ");
                if (def != null) {
                    for (var p : def.inputs()) ports.append(p.name()).append(":").append(DollVariableDialog.type(p.type())).append("  ");
                    ports.append("\n").append(text("returns", "返回")).append(": ");
                    for (var p : def.outputs()) {
                        String type = spec.mode().equals(DollSubroutines.ONCE) ? p.type() : "list<" + p.type() + ">";
                        ports.append(p.name()).append(":").append(DollVariableDialog.type(type)).append("  ");
                    }
                }
                int line = 0;
                for (var part : ports.toString().split("\n")) { small(g, part, x, y + 200 + line * 18, w, INK, .84f); line++; }
            }
            if (!message.isBlank()) small(g, message, x, modal.y() + modal.h() - 66, w, 0xffbd725f, .86f);
        } else if (modalKind.equals("extract")) {
            for (Surface surface : surfaces) if (modalChild(surface.widget())) drawInputSurface(g, surface);
            var preview = graph.previewExtraction(java.util.Set.copyOf(extractSelection));
            if (!preview.ok()) {
                for (int i = 0; i < Math.min(3, preview.conflicts().size()); i++)
                    small(g, issueText(new DollGraph.Issue("", preview.conflicts().get(i))), x, y + 76 + i * 22, w, 0xffad4126, .86f);
            } else {
                small(g, text("extract_inputs", "提升入参: ") + preview.inputs().stream().map(p -> p.name() + " " + DollVariableDialog.type(p.type())).reduce("", (a, b) -> a.isEmpty() ? b : a + " · " + b), x, y + 76, w, INK, .86f);
                small(g, text("extract_outputs", "提供返回: ") + preview.outputs().stream().map(p -> p.name() + " " + DollVariableDialog.type(p.type())).reduce("", (a, b) -> a.isEmpty() ? b : a + " · " + b), x, y + 98, w, INK, .86f);
                small(g, text("extract_cost", "调用控制费用 %s → %s 点", preview.oldCost(), preview.newCost()), x, y + 120, w, MUTED, .86f);
            }
        }
        else if (modalKind.equals("delete_pair") && node != null) {
            label(g, liveText("remove_wires"), x, y + 2, w, INK);
            for (var edge : graph.edges) {
                if (!List.of(node.id, node.value("pair")).contains(edge.from()) && !List.of(node.id, node.value("pair")).contains(edge.to())) continue;
                y += 18;
                String side = DollFlow.SIDES.contains(edge.output()) ? edge.output() : edge.input();
                label(g, edge.from() + " → " + edge.to() + (DollFlow.SIDES.contains(side) ? " · " + branchLabel(side) : ""), x, y, w, MUTED);
            }
        }
        else if (modalKind.equals("estimate")) {
            if (!preview) {
                label(g, liveText("work_cards", workCount()), x, y, w, INK);
                var program = graph.document() == null ? null : graph.document().program();
                int queries = program == null ? 0 : program.queryPrice();
                label(g, liveText("estimate", program == null ? workCount() : program.price()), x, y + 30, w, MUTED);
                if (queries > 0) label(g, liveText("sensor_estimate", program.queryCount(), program.maxRadius(), queries), x, y + 60, w, INK);
            }
            else { for (DollGraph.Node n : graph.nodes) if (!n.definition().endpoint() && !n.definition().value()) { label(g, title(n.kind) + "  " + (List.of("take", "put").contains(n.kind) ? n.value("count") + " × 2" : "1"), x, y, w, INK); y += 22; if (y > modal.y() + modal.h() - 88) break; } label(g, text("estimate_total", "含流程检查 3 点 · 共 %s 点 · 最多 %s 灵", graph.check().cost(), graph.check().cost() * 2), x, modal.y() + modal.h() - 68, w, MUTED); }
        }
        if (!message.isBlank()) label(g, message, x, modal.y() + modal.h() - 35, w - 100, 0xffbd725f);
    }

    private void add(String kind, DollGraph.Point position) {
        if (readOnly) return;
        DollGraph.Point p = position == null ? world(viewport.x() + viewport.w() / 2.0, viewport.y() + viewport.h() / 2.0) : position;
        if (kind.equals(DollSubroutines.CALL) && graph.subroutines.isEmpty())
            graph.createSubroutine(text("default_combo", "组合") + (graph.subroutines.size() + 1), true);
        var def = DollGraph.DEFINITIONS.get(kind); double x = p.x() - def.width() / 2, y = p.y() - 40;
        while (overlap(x, y)) { x += 23; y += 23; }
        String hit = position == null ? selectedEdge : edgeAt(pointerX, pointerY);
        var split = preview || def.value() ? null : graph.edges.stream().filter(e -> e.id().equals(hit) && e.type().equals("flow")).findFirst().orElse(null);
        var node = graph.place(kind, x, y, split);
        selectedNode = node.id; selectedEdge = null;
        if (!preview && kind.equals(DollOperations.POSITION) && worldDimension != null)
            node.values.addProperty("dimension", worldDimension.toString());
        if (!full) { showLibrary = false; showSettings = false; closePanels.run(); }
        changed();
        if (split != null || def.paired()) fit();
    }
    private void newSubroutine() {
        if (readOnly) return;
        String name = text("default_combo", "组合") + (graph.subroutines.size() + 1);
        int suffix = 2; String base = name;
        while (true) { boolean used = false; for (var sub : graph.subroutines) if (sub.name.equals(name)) used = true; if (!used) break; name = base + "_" + suffix++; }
        var sub = graph.createSubroutine(name, true);
        enterSubroutine(sub.id);
    }
    private void saveView() {
        savedViews.put(graph.activeSub, new SavedView(cameraX, cameraY, zoom, selectedNode, selectedEdge));
    }
    private void restoreView(String key) {
        var view = savedViews.get(key);
        if (view == null) { cameraReady = false; fit(); return; }
        cameraX = view.x(); cameraY = view.y(); zoom = view.zoom();
        selectedNode = view.node(); selectedEdge = view.edge(); cameraReady = true;
    }
    private void enterSubroutine(String id) {
        if (id == null || id.isEmpty() || graph.subroutine(id) == null) { message = liveText("sub_missing"); return; }
        saveView();
        subBack.push(graph.activeSub);
        graph.openSubroutine(id);
        clearSelection(); restoreView(id);
        modalKind = ""; message = ""; build();
    }
    private void leaveSubroutine() {
        if (graph.activeSub.isEmpty()) return;
        saveView();
        String prev = subBack.isEmpty() ? "" : subBack.pop();
        graph.openSubroutine(prev);
        clearSelection(); restoreView(graph.activeSub);
        message = ""; build();
    }
    private java.util.Set<String> selectionForExtraction() {
        if (!multiSelected.isEmpty()) return new java.util.LinkedHashSet<>(multiSelected);
        if (selectedNode != null) return java.util.Set.of(selectedNode);
        return java.util.Set.of();
    }
    private void openExtractModal() {
        var selection = selectionForExtraction();
        if (selection.isEmpty() || readOnly) return;
        extractSelection = List.copyOf(selection);
        modalKind = "extract"; modalNode = ""; modalField = "";
        parameterValues = new String[]{text("default_combo", "组合") + (graph.subroutines.size() + 1)};
        build();
        if (!parameterEdits.isEmpty()) setFocused(parameterEdits.getFirst());
    }
    private void applyExtract() {
        if (parameterEdits.isEmpty()) return;
        String name = parameterEdits.getFirst().getValue();
        try {
            graph.extractSubroutine(java.util.Set.copyOf(extractSelection), name);
        } catch (RuntimeException error) {
            message = issueText(new DollGraph.Issue("", error.getMessage() == null ? "extract_failed" : error.getMessage()));
            build(); return;
        }
        extractSelection = List.of(); clearSelection(); closeModal();
    }
    private void openCallModal(DollGraph.Node node) {
        if (node == null || !node.kind.equals(DollSubroutines.CALL)) return;
        modalKind = "call"; modalNode = node.id; modalNode = node.id;
        callDraftRef = node.value("ref");
        if (callDraftRef.isEmpty() && !graph.subroutines.isEmpty()) callDraftRef = graph.subroutines.getFirst().id;
        callDraftMode = node.value("mode").isEmpty() ? "once" : node.value("mode");
        callDraftLimit = parseDraftLimit(node.values.get("limit"));
        callDraftElement = node.value("element");
        ensureCallDraftElement();
        build();
    }
    private static int parseDraftLimit(com.google.gson.JsonElement raw) {
        try { if (raw != null && raw.isJsonPrimitive()) return Math.clamp(raw.getAsInt(), 1, DollSubroutines.MAX_ITERATIONS); }
        catch (RuntimeException ignored) { }
        return 1;
    }
    private void ensureCallDraftElement() {
        if (!callDraftMode.equals(DollSubroutines.EACH)) return;
        var def = graph.definition(callDraftRef);
        if (def == null) { callDraftElement = ""; return; }
        var port = def.input(callDraftElement);
        if (port == null || !DollValue.SCALARS.contains(port.type()))
            callDraftElement = def.inputs().stream().filter(p -> DollValue.SCALARS.contains(p.type()))
                    .findFirst().map(DollSubroutines.Port::id).orElse("");
    }
    private void cycleCallRef() {
        if (graph.subroutines.isEmpty()) return;
        int index = 0;
        for (int i = 0; i < graph.subroutines.size(); i++) if (graph.subroutines.get(i).id.equals(callDraftRef)) { index = i; break; }
        callDraftRef = graph.subroutines.get((index + (graph.subroutines.size() > 1 ? 1 : 0)) % graph.subroutines.size()).id;
        ensureCallDraftElement();
        build();
    }
    private void cycleCallElement() {
        var def = graph.definition(callDraftRef);
        if (def == null) return;
        var ports = def.inputs().stream().filter(p -> DollValue.SCALARS.contains(p.type())).toList();
        if (ports.isEmpty()) return;
        int index = 0;
        for (int i = 0; i < ports.size(); i++) if (ports.get(i).id().equals(callDraftElement)) { index = i; break; }
        callDraftElement = ports.get((index + (ports.size() > 1 ? 1 : 0)) % ports.size()).id();
        build();
    }
    private void applyCallModal() {
        var node = graph.node(modalNode);
        if (node == null) { closeModal(); return; }
        int limit = callDraftLimit;
        if (callLimitEdit != null) {
            try {
                limit = Integer.parseInt(callLimitEdit.getValue().trim());
                if (limit < 1 || limit > DollSubroutines.MAX_ITERATIONS) throw new NumberFormatException();
            } catch (NumberFormatException invalid) {
                message = text("call_limit_invalid", "循环上限需要 1 到 64 的整数。");
                return;
            }
        }
        try {
            graph.updateCallSettings(node, callDraftRef, callDraftMode, limit, callDraftElement);
        } catch (RuntimeException error) {
            message = issueText(new DollGraph.Issue(node.id, error.getMessage() == null ? "call_mode_conflict" : error.getMessage()));
            return;
        }
        closeModal();
    }
    private DollGraph.Field fieldFor(DollGraph.Node node, String key) {
        for (var field : node.definition().fields()) if (field.key().equals(key)) return field;
        for (var row : graph.rows(node)) if (row.key().equals(key)) {
            String type = switch (row.type()) {
                case "number" -> "decimal";
                case "integer" -> "integer";
                case "string" -> "text";
                case "position" -> "position";
                case "boolean" -> "boolean";
                default -> row.type();
            };
            return new DollGraph.Field(key, row.label(), type, null, false);
        }
        return null;
    }
    private void openCallRowEdit(DollGraph.Node node, DollGraph.Row row) {
        if (readOnly || graph.connection(node.id, row.key()) != null) return;
        if (row.type().startsWith("list<")) { message = text("list_wire_only", "列表参数请通过连线提供。"); return; }
        modalNode = node.id; modalField = row.key(); modalKind = "parameter";
        var raw = node.values.get(row.key());
        parameterValues = new String[]{raw == null ? "" : raw.isJsonPrimitive() ? raw.getAsString() : ""};
        if (row.type().equals("position") && raw instanceof com.google.gson.JsonObject position) {
            parameterValues = new String[]{position.get("x").getAsString(), position.get("y").getAsString(), position.get("z").getAsString()};
        }
        build();
        if (!parameterEdits.isEmpty()) setFocused(parameterEdits.getFirst());
    }
    private boolean overlap(double x, double y) { for (DollGraph.Node node : graph.nodes) if (Math.abs(node.x - x) < 25 && Math.abs(node.y - y) < 25) return true; return false; }
    private boolean canDelete() { DollGraph.Node node = graph.node(selectedNode); return !readOnly && (selectedEdge != null || node != null && !node.definition().endpoint()); }
    private void deleteSelection() {
        if (!canDelete()) return;
        if (selectedEdge == null && graph.node(selectedNode).definition().paired()) {
            modalKind = "delete_pair"; modalNode = selectedNode; build(); return;
        }
        if (selectedEdge == null && (!graph.readers(selectedNode).isEmpty() || !graph.writers(selectedNode).isEmpty())) {
            var readers = new ArrayList<>(graph.readers(selectedNode)); readers.addAll(graph.writers(selectedNode));
            message = DollVariableDialog.tr("used", readers.size()); focus(readers.getFirst().id); return;
        }
        graph.delete(selectedNode, selectedEdge); clearSelection(); changed();
    }
    private DollGraph.Point world(double x, double y) { return new DollGraph.Point((x - viewport.x() - cameraX) / zoom, (y - viewport.y() - cameraY) / zoom); }
    private void zoomAt(double scale, double x, double y) { DollGraph.Point anchor = world(x, y); zoom = Math.clamp(scale, .12, 1.85); cameraX = x - viewport.x() - anchor.x() * zoom; cameraY = y - viewport.y() - anchor.y() * zoom; }
    private void fit() {
        if (viewport == null || graph.nodes.isEmpty()) return;
        double left = graph.nodes.stream().mapToDouble(n -> n.x).min().orElse(0) - 6, top = graph.nodes.stream().mapToDouble(n -> n.y).min().orElse(0) - 6;
        double right = graph.nodes.stream().mapToDouble(n -> n.x + n.definition().width()).max().orElse(1) + 6, bottom = graph.nodes.stream().mapToDouble(n -> n.y + DollGraph.height(n)).max().orElse(1) + 6;
        for (DollGraph.Edge edge : graph.edges) {
            DollGraph.Port from = graph.port(edge.from(), edge.output(), true), to = graph.port(edge.to(), edge.input(), false);
            if (from == null || to == null) continue;
            for (DollGraph.Point p : route(from, to)) { left = Math.min(left, p.x() - 6); right = Math.max(right, p.x() + 6); top = Math.min(top, p.y() - 6); bottom = Math.max(bottom, p.y() + 6); }
        }
        for (DollGraph.Node node : graph.nodes) for (DollGraph.Port p : graph.ports(node)) { left = Math.min(left, p.x() - 8); right = Math.max(right, p.x() + 8); }
        int side = stageSide() + 9, upper = stageTop() + 28, lower = 14;
        double availableW = Math.max(30, viewport.w() - side * 2.0), availableH = Math.max(30, viewport.h() - upper - lower);
        zoom = Math.clamp(Math.min(availableW / Math.max(1, right - left), availableH / Math.max(1, bottom - top)), .12, 1.1);
        cameraX = side + (availableW - (right - left) * zoom) / 2 - left * zoom;
        cameraY = upper + (availableH - (bottom - top) * zoom) / 2 - top * zoom; cameraReady = true;
    }
    private void focus(String id) {
        DollGraph.Node n = graph.node(id);
        if (n == null) return;
        double h = DollGraph.height(n), w = n.definition().width();
        double fit = Math.min((stageOpening.w() - 48) / w, (stageOpening.h() - 42) / h);
        zoom = Math.max(.12, Math.min(Math.max(1, zoom), fit));
        cameraX = viewport.w() / 2.0 - (n.x + w / 2) * zoom;
        cameraY = (viewport.h() + stageTop()) / 2.0 - (n.y + h / 2) * zoom;
        multiSelected.clear();
        selectedNode = id;
        selectedEdge = null;
        focusedIssue = null;
        wireStart = null;
        build();
    }
    private boolean canvasVisibleAt(double x, double y) {
        if (!stageOpening.contains(x, y) || !full && (showLibrary || showSettings)) return false;
        // Allow the exposed part of the card beside the taper of the upper curtain.
        double inset = Math.max(0, stageSide() * .4 - (y - viewport.y()) * .32);
        return x >= stageOpening.x() + inset && x < stageOpening.x() + stageOpening.w() - inset;
    }
    private DollGraph.Port portAt(double x, double y) {
        DollGraph.Point p = world(x, y); double slop = Math.max(8, 7 / zoom);
        var front = selectedNode == null ? null : graph.node(selectedNode);
        for (int i = graph.nodes.size(); i >= 0; i--) {
            var node = i == graph.nodes.size() ? front : graph.nodes.get(i);
            if (node == null || (node == front && i < graph.nodes.size())) continue;
            DollGraph.Port closest = null;
            double best = Double.POSITIVE_INFINITY;
            for (var port : graph.ports(node)) {
                double reach = port.type().equals("flow") ? slop : port.output() ? 32 : 42;
                double distance = Math.hypot(port.x() - p.x(), port.y() - p.y());
                if (p.x() >= port.x()-reach && p.x() <= port.x()+slop && Math.abs(port.y()-p.y()) < slop && distance < best) {
                    closest = port; best = distance;
                }
            }
            if (closest != null) return closest;
            if (insideNode(node,p)) break;
        }
        return null;
    }
    private boolean insideNode(DollGraph.Node n, DollGraph.Point p) {
        return p.x()>=n.x && p.y()>=n.y && p.x()<n.x+n.definition().width() && p.y()<n.y+DollGraph.height(n);
    }
    private DollGraph.Node nodeAt(double x, double y) {
        var point = world(x,y);
        var front = selectedNode == null ? null : graph.node(selectedNode);
        if (front != null && insideNode(front,point)) return front;
        for (int i=graph.nodes.size()-1;i>=0;i--) if (insideNode(graph.nodes.get(i),point)) return graph.nodes.get(i);
        return null;
    }
    private String edgeAt(double x, double y) { DollGraph.Point p=world(x,y); for (int i=wireHits.size()-1;i>=0;i--) { WireHit hit=wireHits.get(i); for(int j=1;j<hit.points().size();j++) if(distance(p,hit.points().get(j-1),hit.points().get(j))<7/zoom)return hit.id(); } return null; }
    private static double distance(DollGraph.Point p,DollGraph.Point a,DollGraph.Point b) { double dx=b.x()-a.x(),dy=b.y()-a.y(),length=dx*dx+dy*dy,t=length==0?0:Math.clamp(((p.x()-a.x())*dx+(p.y()-a.y())*dy)/length,0,1);return Math.hypot(p.x()-a.x()-t*dx,p.y()-a.y()-t*dy); }
    private void connect(DollGraph.Port target) {
        var source = wireStart.output() ? wireStart : target;
        var input = wireStart.output() ? target : wireStart;
        String error = graph.connect(wireStart, target);
        wireStart = null; gesture = Gesture.NONE;
        if (error.isEmpty()) { message = ""; changed(); }
        else if (error.equals("flow_cross")) message = liveText(error) + " · " + branchLabel(input.key()) + " → " + input.node();
        else if (!preview && error.equals("wire_type") && !source.type().equals("flow") && !input.type().equals("flow"))
            message = source.type().isEmpty() || input.type().isEmpty() ? liveText("variable_ref") : DollVariableDialog.tr("expected_type", DollVariableDialog.type(input.type()), DollVariableDialog.type(source.type()));
        else message = issueText(new DollGraph.Issue(target.node(), error));
    }
    private void openVariable(DollGraph.Node node) {
        wireStart = null;
        if (node.kind.equals(DollSubroutines.CALL)) { openCallModal(node); return; }
        variables = new DollVariableDialog(worldDimension, () -> { variables = null; changed(); });
        variables.card(graph, node, readOnly);
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        message=""; pointerX=x;pointerY=y;
        if (modalKind.isEmpty() && button==0 && showLibrary && paletteClip.contains(x,y)) for (GraphButton card:palette.values()) if(card.visible&&card.isMouseOver(x,y)&&card.active){gesture=Gesture.PALETTE;paletteKind=card.kind;pressX=x;pressY=y;moved=false;setFocused(null);return true;}
        if(button==0) for(Surface surface:surfaces) {
            if(modalOpen()!=modalChild(surface.widget())||!surface.box().contains(x,y)||surface.clip()!=null&&!surface.clip().contains(x,y))continue;
            EditBox edit=surface.widget();if(edit==nameEdit&&getFocused()!=edit)nameRemembered=false;
            edit.mouseClicked(Math.clamp(x,edit.getX(),edit.getX()+edit.getWidth()-1),edit.getY()+edit.getHeight()/2.0,button);setFocused(edit);setDragging(true);return true;
        }
        for (var child : List.copyOf(children())) {
            if (!(child instanceof AbstractWidget widget) || !widget.visible || modalOpen() != modalChild(widget)) continue;
            Rect clip = clips.get(widget);
            if (clip != null && !clip.contains(x, y)) continue;
            if (!child.mouseClicked(x, y, button)) continue;
            // An unsuccessful Apply keeps keyboard focus on the invalid field.
            if (children().contains(child) && !modalChild(widget)) {
                setFocused(child);
                if (button == 0) setDragging(true);
            }
            return true;
        }
        if(!modalKind.isEmpty()){if(button==0&&!modal.contains(x,y))closeModal();return true;}
        setFocused(null);nameRemembered=false;
        if (diagnostics && showSettings && diagnosticRect().contains(x, y)) {
            if (button == 0) for (IssueHit hit : issueHits) if (hit.bounds().contains(x, y)) {
                locateIssue(hit.issue());
                break;
            }
            return true;
        }
        if((showLibrary&&library.contains(x,y)||showSettings&&settings.contains(x,y))&&!full)return true;
        if(!canvasVisibleAt(x,y))return false;
        if(button==1){
            var card = nodeAt(x, y);
            if (wireStart == null && card != null && card.definition().paired()) focus(card.value("pair"));
            wireStart=null;gesture=Gesture.NONE;return true;
        }
        if(button==2||spaceDown){beginPan(x,y);return true;}
        if(button!=0)return false;
        focusedIssue = null;
        DollGraph.Port port=portAt(x,y);
        if(port!=null&&!readOnly){if(wireStart!=null)connect(port);else{wireStart=port;gesture=Gesture.WIRE;pressX=x;pressY=y;moved=false;}return true;}
        DollGraph.Node node=nodeAt(x,y);
        if(node!=null){
            if (hasControlDown() || hasShiftDown()) {
                if (!multiSelected.add(node.id)) multiSelected.remove(node.id);
                selectedNode = multiSelected.isEmpty() ? null : multiSelected.iterator().next(); selectedEdge = null; build(); return true;
            }
            multiSelected.clear();
            selectedNode=node.id;selectedEdge=null;var def=node.definition();DollGraph.Point p=world(x,y);
            if (node.kind.equals(DollSubroutines.CALL)) {
                var rows = graph.rows(node);
                for (int i = 0; i < rows.size(); i++) {
                    int top = (int) DollGraph.rowY(node, i);
                    if (p.x() >= node.x + 20 && p.x() < node.x + def.width() - 20 && p.y() >= top && p.y() < top + 27) {
                        openCallRowEdit(node, rows.get(i)); return true;
                    }
                }
                if (p.y() >= node.y + 30) { openCallModal(node); return true; }
            } else if (def.dialog() && p.y() >= node.y + 30) { openVariable(node); return true; }
            if(!readOnly&&!def.endpoint()&&!node.kind.equals(DollSubroutines.CALL)){for(int i=0;i<def.fields().size();i++){double left=node.x+(def.value()?20:node.kind.equals("move")?24:59),top=DollGraph.rowY(node,i);if(p.x()>=left&&p.x()<node.x+def.width()-20&&p.y()>=top&&p.y()<top+27){edit(node,def.fields().get(i));return true;}}}
            if(!readOnly&&(def.endpoint()||p.y()<node.y+(def.value()?40:48))){gesture=Gesture.NODE;gestureNode=node.id;pressX=x;pressY=y;originalX=node.x;originalY=node.y;moved=false;remembered=false;}build();return true;}
        String edge=edgeAt(x,y);if(edge!=null){selectedEdge=edge;selectedNode=null;multiSelected.clear();build();return true;}
        if(wireStart!=null){wireStart=null;return true;}
        if (hasShiftDown()) { gesture=Gesture.BOX; pressX=x; pressY=y; boxEndX=x; boxEndY=y; multiSelected.clear(); return true; }
        selectedNode=null;selectedEdge=null;multiSelected.clear();build();beginPan(x,y);return true;
    }
    private void beginPan(double x,double y){gesture=Gesture.PAN;pressX=x;pressY=y;originalX=cameraX;originalY=cameraY;moved=false;}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){pointerX=x;pointerY=y;if(gesture==Gesture.NONE)return super.mouseDragged(x,y,button,dx,dy);moved|=Math.abs(x-pressX)+Math.abs(y-pressY)>4;
        if(gesture==Gesture.PAN){cameraX=originalX+x-pressX;cameraY=originalY+y-pressY;}
        if(gesture==Gesture.NODE&&moved){if(!remembered){graph.remember();remembered=true;}DollGraph.Node node=graph.node(gestureNode);node.x=Math.round(originalX+(x-pressX)/zoom);node.y=Math.round(originalY+(y-pressY)/zoom);}
        if (gesture == Gesture.BOX) {
            boxEndX = Math.clamp(x, stageOpening.x(), stageOpening.x() + stageOpening.w());
            boxEndY = Math.clamp(y, stageOpening.y(), stageOpening.y() + stageOpening.h());
        }
        return true;}
    @Override public boolean mouseReleased(double x,double y,int button){setDragging(false);if(gesture==Gesture.NONE)return super.mouseReleased(x,y,button);Gesture previous=gesture;gesture=Gesture.NONE;
        if(previous==Gesture.PALETTE){pointerX=x;pointerY=y;if(!moved)add(paletteKind,null);else if(canvasVisibleAt(x,y))add(paletteKind,world(x,y));return true;}
        if(previous==Gesture.WIRE&&moved){DollGraph.Port target=canvasVisibleAt(x,y)?portAt(x,y):null;if(target!=null&&wireStart!=null)connect(target);else wireStart=null;}
        if (previous == Gesture.BOX) {
            var a = world(Math.min(pressX, boxEndX), Math.min(pressY, boxEndY));
            var b = world(Math.max(pressX, boxEndX), Math.max(pressY, boxEndY));
            for (var node : graph.nodes) {
                if (node.x + node.definition().width() < a.x() || node.x > b.x() || node.y + DollGraph.height(node) < a.y() || node.y > b.y()) continue;
                multiSelected.add(node.id);
            }
            selectedNode = multiSelected.isEmpty() ? null : multiSelected.iterator().next(); selectedEdge = null;
            build();
        }
        return true;}
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (modalOpen()) return true;
        if (showLibrary && library.contains(x, y)) {
            paletteScroll -= (int) (dy * unit(38, 25));
            rebuildPalette();
            return true;
        }
        if (showSettings && settings.contains(x, y)) {
            if (diagnostics) {
                diagnosticScroll = Math.clamp(diagnosticScroll - (int) (dy * 32), 0, issueScrollMax);
            } else if (settingsContentHeight() > settingsClip.h()) {
                settingsScroll -= (int) (dy * unit(30, 20));
                build();
            }
            return true;
        }
        if (!canvasVisibleAt(x, y)) return false;
        zoomAt(zoom * Math.exp(dy * .12), x, y);
        return true;
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (modalOpen()) { closeModal(); return true; }
            if (gesture != Gesture.NONE || wireStart != null) { cancelGesture(); wireStart = null; return true; }
            if (diagnostics) { toggleDiagnostics(); return true; }
            if (selectedNode != null || selectedEdge != null) {
                selectedNode = selectedEdge = null;
                multiSelected.clear();
                build();
                return true;
            }
            return false;
        }
        if (modalKind.equals("parameter")) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) applyParameter();
            else if (key == GLFW.GLFW_KEY_TAB) {
                int index = parameterEdits.indexOf(getFocused());
                int step = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0 ? -1 : 1;
                setFocused(parameterEdits.get(Math.floorMod(index + step, parameterEdits.size())));
            } else if (getFocused() instanceof EditBox edit) edit.keyPressed(key, scan, modifiers);
            return true;
        }
        if (modalKind.equals("call")) { if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) applyCallModal(); else if (getFocused() instanceof EditBox edit) edit.keyPressed(key, scan, modifiers); return true; }
        if (modalKind.equals("extract")) { if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) applyExtract(); else if (getFocused() instanceof EditBox edit) edit.keyPressed(key, scan, modifiers); return true; }
        if(getFocused() instanceof EditBox edit&&edit.isFocused())return super.keyPressed(key,scan,modifiers);
        if(!modalKind.isEmpty())return true;
        if (key == GLFW.GLFW_KEY_ENTER && graph.node(selectedNode) != null && graph.node(selectedNode).kind.equals(DollSubroutines.CALL)) {
            openCallModal(graph.node(selectedNode)); return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER && graph.node(selectedNode) != null && graph.node(selectedNode).definition().dialog()) {
            openVariable(graph.node(selectedNode)); return true;
        }
        if(key==GLFW.GLFW_KEY_SPACE){spaceDown=true;return true;}if(key==GLFW.GLFW_KEY_DELETE||key==GLFW.GLFW_KEY_BACKSPACE){deleteSelection();return true;}
        if(hasControlDown()&&key==GLFW.GLFW_KEY_Z){if(hasShiftDown())redo();else undo();return true;}if(hasControlDown()&&key==GLFW.GLFW_KEY_Y){redo();return true;}
        if(hasControlDown()&&key==GLFW.GLFW_KEY_S){message=saveStatus == null ? text("saved", "本机草稿已保存") : saveStatus.get();return true;}if(key==GLFW.GLFW_KEY_HOME){fit();return true;}return super.keyPressed(key,scan,modifiers);
    }
    @Override public boolean keyReleased(int key,int scan,int modifiers){if(key==GLFW.GLFW_KEY_SPACE)spaceDown=false;return super.keyReleased(key,scan,modifiers);}
    @Override public boolean charTyped(char character,int modifiers){return super.charTyped(character,modifiers);}
    private void cancelGesture(){if(gesture==Gesture.NODE&&remembered){DollGraph.Node n=graph.node(gestureNode);n.x=originalX;n.y=originalY;graph.undo();}if(gesture==Gesture.PAN){cameraX=originalX;cameraY=originalY;}gesture=Gesture.NONE;}
    void leave(){spaceDown=false;cancelGesture();wireStart=null;variables=null;setFocused(null);}
    static String liveText(String key, Object... args) { return Component.translatable("gui.gensokyou.doll_terminal.live." + key, args).getString(); }
    boolean modalOpen(){return !modalKind.isEmpty();}
    boolean clickText(String text){for(var widget:children())if(widget instanceof GraphButton button&&button.visible&&button.active&&button.getMessage().getString().equals(text)){button.onPress();return true;}return false;}
    private static void clip(GuiGraphics g,Rect rect){if(rect!=null)g.enableScissor(rect.x(),rect.y(),rect.x()+rect.w(),rect.y()+rect.h());}
    private void label(GuiGraphics g, String text, int x, int y, int width, int color) {
        small(g, text, x, y, width, color, 1.0f);
    }

    private float fontScale() { return desktop() ? 1.19f : 1.0f; }

    private String fittedText(String text, int width, float scale) {
        int available = Math.max(0, (int) (width / Math.max(.01f, scale * fontScale())));
        if (font.width(text) <= available) return text;
        String ellipsis = "…";
        return font.width(ellipsis) > available ? "" : font.plainSubstrByWidth(text, available - font.width(ellipsis)) + ellipsis;
    }
    private void centered(GuiGraphics g, String text, int x, int y, int w, int h, int color, float scale) {
        if (w <= 0 || h <= 0) return;
        String shown = fittedText(text, w, scale);
        int textW = Math.round(font.width(shown) * scale * fontScale()), textH = Math.round(font.lineHeight * scale * fontScale());
        small(g, shown, x + Math.max(0, (w - textW) / 2), y + Math.max(0, (h - textH) / 2), w, color, scale);
    }
    private void rightLabel(GuiGraphics g, String text, int x, int y, int w, int color, float scale) {
        String shown = fittedText(text, w, scale);
        small(g, shown, x + Math.max(0, w - Math.round(font.width(shown) * scale * fontScale())), y, w, color, scale);
    }

    private void small(GuiGraphics g, String text, int x, int y, int width, int color, float scale) {
        if (width <= 0) return;
        scale *= fontScale();
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, font.plainSubstrByWidth(text, (int) (width / scale)), 0, 0, color, false);
        g.pose().popPose();
    }
    private final class GraphButton extends Button {
        boolean primary,selected,modal,diagnostic,warning;
        String kind;
        GraphButton(int x,int y,int width,int height,String label,Runnable action){super(x,y,width,height,Component.literal(label),button->action.run(),supplier->supplier.get());}
        @Override protected void renderWidget(GuiGraphics g,int mouseX,int mouseY,float tick){if(!visible)return;int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            DollGraph.Node current = kind == null ? null : graph.node(selectedNode);
            boolean chosen = selected || current != null && kind.equals(current.kind);
            if (diagnostic) {
                int ink = warning ? WARNING : GREEN;
                g.fill(x, y, x + w, y + h, chosen ? ink : warning ? 0xffffe3ce : 0xffe5eed9);
                g.renderOutline(x, y, w, h, ink);
            }
            else if (primary && active) art.sliced(g, "button-primary", x, y, w, h);
            else if (kind == null && h <= 25) {
                g.fill(x, y, x + w, y + h, chosen ? 0xffefe4f4 : 0xfffffaef);
                g.renderOutline(x, y, w, h, chosen ? PLUM : 0xffceb990);
                if (chosen) g.fill(x, y + h - 2, x + w, y + h, PLUM);
            }
            else if (chosen && kind == null) art.sliced(g, "task-button-selected", x, y, w, h);
            else if (kind == null) art.sliced(g, "task-button", x, y, w, h);
            else{g.fill(x,y,x+w,y+h,chosen?0xffefdaad:0xfffff9ea);g.renderOutline(x,y,w,h,chosen?0xff9f7437:kind!=null?0xffc2a371:0xffd0bc97);if(chosen)g.fill(x+1,y+h-3,x+w-1,y+h-1,0xffba8a3f);}
            if(active&&isHoveredOrFocused()){g.fill(x+1,y+1,x+w-1,y+h-1,0x22d5a85e);g.renderOutline(x,y,w,h,0xffa77b3c);}if(!active)g.fill(x+1,y+1,x+w-1,y+h-1,0x22a69a81);
            if (kind != null) {
                int iconSize = unit(20, 17), left = x + unit(34, 27), textW = w - unit(39, 33);
                icon(g, kind, x + unit(7, 5), y + (h - iconSize) / 2, iconSize);
                small(g, fittedText(title(kind), textW, .95f), left, y + 6, textW, active ? INK : 0xff88735c, .95f);
                small(g, fittedText(subtitle(kind), textW, .8f), left, y + unit(21, 19), textW, MUTED, .8f);
            }
            else {
                String value = getMessage().getString();
                int pad = w < 60 ? 3 : 6;
                float scale = h <= 22 ? .85f : primary ? 1.05f : 1;
                scale = Math.max(.75f, Math.min(scale, (w - 2 * pad - 1) / Math.max(1f, font.width(value) * fontScale())));
                int color = diagnostic ? chosen ? 0xfffffaee : warning ? WARNING : GREEN : chosen ? PLUM : INK;
                centered(g, value, x + pad, y, w - 2 * pad, h, active ? color : 0xff99876d, scale);
            }
        }
    }
}
