package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.ritual.doll.JobMarkerHelper;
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
    private enum Gesture { NONE, NODE, PAN, PALETTE, WIRE }
    private static final int INK = 0xff775735, MUTED = 0xff9c805b, GOLD = 0xffbb9453, GREEN = 0xff728f60;
    private final BlockPos core;
    private final boolean preview;
    private final BiConsumer<String, Boolean> create;
    private final Runnable closePanels;
    private final Map<AbstractWidget, Rect> clips = new HashMap<>();
    private final List<Surface> surfaces = new ArrayList<>();
    private final List<WireHit> wireHits = new ArrayList<>();
    private final Map<String, GraphButton> palette = new HashMap<>();
    private DollGraph graph;
    private DollTerminalArt art;
    private Rect library, canvas, settings, viewport, paletteClip, settingsClip, modal;
    private boolean full, desktopStyle, showLibrary, showSettings, cameraReady, readOnly, diagnostics, spaceDown;
    private String savedDraft, selectedNode, selectedEdge, query = "", modalNode, modalField, modalKind = "", message = "";
    private DollGraph draftBeforeView;
    private String executionNode;
    private double cameraX, cameraY, zoom = 1, savedX, savedY, savedZoom;
    private int category, paletteScroll, settingsScroll, diagnosticScroll;
    private Gesture gesture = Gesture.NONE;
    private double pressX, pressY, originalX, originalY, pointerX, pointerY;
    private String gestureNode, paletteKind;
    private boolean moved, remembered;
    private DollGraph.Port wireStart;
    private EditBox search, nameEdit, parameterEdit;
    private final List<GraphButton> toolbarButtons = new ArrayList<>();

    DollGraphEditor(BlockPos core, String program, boolean preview, BiConsumer<String, Boolean> create, Runnable closePanels) {
        super(Component.empty()); this.core = core; this.preview = preview; this.create = create; this.closePanels = closePanels;
        graph = preview || program == null || program.isBlank() ? example() : DollGraph.read(program);
    }
    static String text(String key, String fallback, Object... args) { return Component.translatableWithFallback("gui.gensokyou.doll_terminal.graph." + key, fallback, args).getString(); }
    private static String title(String kind) { return text("node." + kind, DollGraph.DEFINITIONS.get(kind).title()); }
    private static String subtitle(String kind) { return text("subtitle." + kind, DollGraph.DEFINITIONS.get(kind).subtitle()); }
    private static String fieldLabel(String kind, DollGraph.Field field) { return text("field." + kind + "." + field.key(), field.label()); }
    private static String outputLabel(DollGraph.Definition def) { return text("output." + def.kind(), def.outputLabel()); }
    private static String branchLabel(String branch) { return text("branch." + branch, switch (branch) { case "yes" -> "满足"; case "no" -> "否则"; case "body" -> "循环体"; default -> "结束后"; }); }
    private static String typeLabel(String type) { return text("type." + type, switch (type) { case "flow" -> "流程"; case "target" -> "容器口"; case "position" -> "位置"; case "number" -> "整数"; case "item" -> "物品筛选"; case "boolean" -> "布尔"; case "slot" -> "槽位"; default -> "文本"; }); }
    private static DollGraph example() { DollGraph example = DollGraph.example(); example.name = text("example_name", "给东炉备料"); return example; }

    void configure(Rect library, Rect canvas, Rect settings, boolean desktopStyle, boolean full, boolean showLibrary, boolean showSettings) {
        this.library = library; this.canvas = canvas; this.settings = settings; this.full = full;
        this.desktopStyle = desktopStyle;
        this.showLibrary = full || showLibrary; this.showSettings = full || showSettings;
        int bar = desktop() ? 47 : 29, status = desktop() ? 29 : 21;
        viewport = new Rect(canvas.x() + 1, canvas.y() + bar, canvas.w() - 2, Math.max(35, canvas.h() - bar - status));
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
    int paletteCount() { return visibleKinds().size(); }
    DollEditorScreen.PreviewGraphView previewView() {
        if (!preview) throw new IllegalStateException("Graph preview is not active");
        Map<String, DollEditorScreen.PreviewPoint> controls = new HashMap<>(), cards = new HashMap<>(), ports = new HashMap<>();
        Map<String, List<DollEditorScreen.PreviewPoint>> wires = new HashMap<>();
        for (var child : children()) {
            if (!(child instanceof AbstractWidget widget) || !widget.visible || !widget.active) continue;
            boolean modalChild = widget == parameterEdit || widget instanceof GraphButton button && button.modal;
            if (!modalKind.isEmpty() != modalChild) continue;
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
    void undo() { if (readOnly) return; graph.undo(); clearSelection(); build(); }
    void redo() { if (readOnly) return; graph.redo(); clearSelection(); build(); }
    void newDraft() { readOnly = false; savedDraft = null; draftBeforeView = null; graph.replace(DollGraph.blank()); graph.name = text("unnamed", "未命名任务"); clearSelection(); modalKind = ""; cameraReady = false; build(); fit(); }
    void open(String source, String name, boolean readOnly) {
        if (savedDraft == null) { savedDraft = graph.json(); draftBeforeView = graph; savedX = cameraX; savedY = cameraY; savedZoom = zoom; }
        this.readOnly = readOnly; graph = DollGraph.read(source); graph.name = name;
        if (!readOnly) graph.name += text("copy_suffix", " · 副本");
        clearSelection(); modalKind = ""; build(); fit();
    }
    private void returnDraft() { if (savedDraft == null) { newDraft(); return; } graph = draftBeforeView == null ? DollGraph.read(savedDraft) : draftBeforeView; cameraX = savedX; cameraY = savedY; zoom = savedZoom; savedDraft = null; draftBeforeView = null; readOnly = false; clearSelection(); build(); }
    private void clearSelection() { selectedNode = null; selectedEdge = null; wireStart = null; executionNode = null; gesture = Gesture.NONE; }
    void executionStep(int step) {
        if (!readOnly || step <= 0) return;
        List<String> ordered = new ArrayList<>();
        java.util.Set<String> visited = new java.util.HashSet<>();
        graph.nodes.stream().filter(n -> n.kind.equals("start")).findFirst().ifPresent(n -> flowOrder(n.id, visited, ordered));
        if (step <= ordered.size()) { executionNode = ordered.get(step - 1); selectedNode = executionNode; }
    }
    private void flowOrder(String id, java.util.Set<String> visited, List<String> ordered) {
        if (!visited.add(id)) return;
        DollGraph.Node node = graph.node(id); if (node == null) return;
        if (!node.definition().endpoint() && !node.definition().value()) ordered.add(id);
        graph.edges.stream().filter(e -> e.type().equals("flow") && e.from().equals(id)).forEach(e -> flowOrder(e.to(), visited, ordered));
    }
    private void changed() { build(); }

    private void build() {
        if (font == null || viewport == null) return;
        clearWidgets(); setFocused(null); clips.clear(); surfaces.clear(); palette.clear(); toolbarButtons.clear(); search = null; nameEdit = null; parameterEdit = null;
        if (showLibrary) buildLibrary();
        if (showSettings) buildSettings();
        buildToolbar();
        if (!modalKind.isEmpty()) buildModal();
    }
    private void buildToolbar() {
        int top = canvas.y() + unit(10, 4), h = unit(27, 21), small = unit(29, 23), right = canvas.x() + canvas.w() - 8;
        button(text("example", "示例"), right - unit(47, 33), top, unit(43, 31), h, () -> { if (readOnly) returnDraft(); graph.replace(example()); clearSelection(); build(); fit(); }, !readOnly, null, true);
        int next = right - unit(101, 69);
        button(savedDraft != null ? text("return_draft", "返回草稿") : text("new", "新建"), next, top, unit(49, 34), h, () -> { if (savedDraft != null) returnDraft(); else newDraft(); }, true, null, true);
        if (canvas.w() > 220) {
            button("↷", next - small - 7, top, small, h, this::redo, !readOnly && graph.canRedo(), null, true);
            button("↶", next - small * 2 - 10, top, small, h, this::undo, !readOnly && graph.canUndo(), null, true);
        }
        int bottom = viewport.y() + viewport.h() - unit(48, 26), x = viewport.x() + unit(16, 7), ctlH = unit(29, 20);
        button(text("fit", "全览"), x, bottom, unit(43, 30), ctlH, this::fit, true, null, true); x += unit(44, 32);
        button(text("home", "定位开始"), x, bottom, unit(67, 52), ctlH, () -> graph.nodes.stream().filter(n -> n.kind.equals("start")).findFirst().ifPresent(n -> focus(n.id)), true, null, true); x += unit(70, 54);
        button("−", x, bottom, unit(27, 20), ctlH, () -> zoomAt(zoom / 1.15, viewport.x() + viewport.w() / 2.0, viewport.y() + viewport.h() / 2.0), true, null, true); x += unit(28, 21);
        button(Math.round(zoom * 100) + "%", x, bottom, unit(48, 40), ctlH, () -> zoomAt(1, viewport.x() + viewport.w() / 2.0, viewport.y() + viewport.h() / 2.0), true, null, true); x += unit(49, 41);
        button("＋", x, bottom, unit(27, 20), ctlH, () -> zoomAt(zoom * 1.15, viewport.x() + viewport.w() / 2.0, viewport.y() + viewport.h() / 2.0), true, null, true);
        DollGraph.Check check = graph.check();
        String state = check.issues().isEmpty() ? text("valid", "✓ 连接检查通过") : text("issues", "! %s 项需要处理", check.issues().size());
        button(state, canvas.x() + 4, canvas.y() + canvas.h() - unit(27, 20), Math.min(unit(178, 145), canvas.w() - 8), unit(24, 18), () -> { diagnostics = !diagnostics; diagnosticScroll = 0; }, true, null, true);
        if (canDelete() && viewport.w() > 370) button(text("delete_selected", "删除所选  Del"), viewport.x() + viewport.w() - unit(141, 119), bottom, unit(132, 111), ctlH, this::deleteSelection, true, null, true);
    }
    private void buildLibrary() {
        int pad = unit(22, 12), x = library.x() + pad, y = library.y() + unit(62, 31), w = library.w() - pad * 2;
        int half = (w - 3) / 2;
        button(text("actions", "行为"), x, y, half, unit(31, 21), () -> { category = 0; paletteScroll = 0; build(); }, true, null, false).selected = category == 0;
        button(text("flows", "流程"), x + half + 3, y, half, unit(31, 21), () -> { category = 1; paletteScroll = 0; build(); }, true, null, false).selected = category == 1;
        y += unit(43, 25);
        search = input(new Rect(x, y, w, unit(32, 20)), query, text("search", "搜索卡片"), 96, null, value -> { query = value; paletteScroll = 0; rebuildPalette(); });
        int start = y + unit(72, 37), footer = library.y() + library.h() - unit(78, 39);
        paletteClip = new Rect(x, y + unit(42, 24), w, Math.max(25, footer - y - unit(44, 25)));
        int cardH = unit(59, 36), gap = unit(8, 5), index = 0;
        for (String kind : category == 0 ? DollGraph.ACTIONS : DollGraph.FLOWS) {
            GraphButton card = button(title(kind), x, start + index++ * (cardH + gap), w, cardH, () -> add(kind, null), !readOnly, paletteClip, false);
            card.kind = kind; palette.put(kind, card);
        }
        rebuildPalette();
    }
    private List<String> visibleKinds() {
        String normalized = query.trim().toLowerCase(Locale.ROOT);
        return (category == 0 ? DollGraph.ACTIONS : DollGraph.FLOWS).stream().filter(k -> (title(k) + subtitle(k)).toLowerCase(Locale.ROOT).contains(normalized)).toList();
    }
    private void rebuildPalette() {
        if (paletteClip == null) return;
        int stride = unit(67, 41), total = visibleKinds().size() * stride + unit(28, 16) + (category == 1 ? unit(30, 20) : 0);
        paletteScroll = Math.clamp(paletteScroll, 0, Math.max(0, total - paletteClip.h()));
        int y = paletteClip.y() + unit(29, 16) - paletteScroll;
        for (var entry : palette.entrySet()) entry.getValue().visible = false;
        for (String kind : visibleKinds()) { if (category == 1 && kind.equals("variable")) y += unit(30, 20); GraphButton card = palette.get(kind); card.setY(y); card.visible = y + card.getHeight() > paletteClip.y() && y < paletteClip.y() + paletteClip.h(); y += stride; }
    }
    private void buildSettings() {
        int pad = unit(23, 13), x = settings.x() + pad, w = settings.w() - pad * 2;
        int footer = settings.y() + settings.h() - unit(120, 73);
        settingsClip = new Rect(x, settings.y() + unit(62, 30), w, Math.max(25, footer - settings.y() - unit(66, 34)));
        settingsScroll = Math.clamp(settingsScroll, 0, Math.max(0, unit(560, 360) - settingsClip.h()));
        int y = settingsClip.y() - settingsScroll;
        nameEdit = input(new Rect(x, y + unit(22, 13), w, unit(34, 22)), graph.name, text("task_name", "任务命名"), 32, settingsClip, value -> { if (!nameRemembered) { graph.remember(); nameRemembered = true; } graph.name = value; });
        nameEdit.setEditable(!readOnly); nameRemembered = false;
        y += unit(89, 58);
        button(graph.mode.equals("shift") ? text("mode_shift", "轮班 · 每轮结束重新排队") : text("mode_once", "执行一次"), x, y + unit(22, 13), w, unit(34, 22), () -> { graph.remember(); graph.mode = graph.mode.equals("shift") ? "once" : "shift"; changed(); }, !readOnly, settingsClip, false);
        y += unit(145, 97);
        button(text("arguments", "任务入参") + "  " + bindingCount(), x, y, w, unit(25, 19), () -> { modalKind = "bindings"; build(); }, true, settingsClip, false);
        y += unit(35, 25);
        List<String> bindings = bindings();
        for (int i = 0; i < bindings.size(); i++) { String value = bindings.get(i); button("◇  " + displayTarget(value), x, y, w, unit(43, 28), () -> editBinding(value), !readOnly, settingsClip, false); y += unit(49, 33); }
        y += unit(30, 19);
        button(text("estimate", "运行预估"), x, y, w, unit(26, 20), () -> { modalKind = "estimate"; build(); }, true, settingsClip, false);
        button(text("estimate_detail", "查看预估组成 ↗"), x, y + unit(105, 69), w, unit(24, 18), () -> { modalKind = "estimate"; build(); }, true, settingsClip, false);
        button(readOnly ? text("edit_copy", "编辑副本  →") : text("create", "创建任务  →"), x, footer + unit(37, 23), w, unit(45, 28), this::createTask, readOnly || graph.check().issues().isEmpty(), null, false).primary = true;
    }
    private boolean nameRemembered;
    private void createTask() {
        if (readOnly) { readOnly = false; executionNode = null; graph.name += text("copy_suffix", " · 副本"); build(); return; }
        if (!graph.check().issues().isEmpty()) { diagnostics = true; return; }
        create.accept(graph.name.trim(), graph.mode.equals("shift"));
    }
    private int bindingCount() { return bindings().size(); }
    private List<String> bindings() {
        return graph.nodes.stream().flatMap(n -> n.definition().fields().stream().filter(f -> f.type().equals("target")).map(f -> n.value(f.key()))).filter(v -> !v.isBlank()).distinct().toList();
    }
    private void editBinding(String value) {
        for (DollGraph.Node n : graph.nodes) for (DollGraph.Field f : n.definition().fields()) if (f.type().equals("target") && n.value(f.key()).equals(value)) { edit(n, f); return; }
    }
    private EditBox input(Rect rect, String value, String hint, int max, Rect clip, Consumer<String> changed) {
        EditBox edit = new EditBox(font, rect.x() + 5, rect.y() + Math.max(3, (rect.h() - 9) / 2), Math.max(12, rect.w() - 10), Math.min(12, rect.h() - 4), Component.literal(hint));
        surfaces.add(new Surface(rect, clip, edit));
        edit.setBordered(false); edit.setTextShadow(false); edit.setTextColor(INK); edit.setTextColorUneditable(MUTED); edit.setMaxLength(max); edit.setValue(value); edit.setHint(Component.literal(hint)); edit.setResponder(changed); addRenderableWidget(edit); if (clip != null) clips.put(edit, clip); return edit;
    }
    private GraphButton button(String label, int x, int y, int w, int h, Runnable action, boolean enabled, Rect clip, boolean toolbar) {
        GraphButton button = new GraphButton(x, y, Math.max(1, w), h, label, action); button.active = enabled; addRenderableWidget(button); if (clip != null) clips.put(button, clip); if (toolbar) toolbarButtons.add(button); return button;
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float tick) {
        pointerX = mouseX; pointerY = mouseY;
        drawCanvas(g); if (full || showLibrary || showSettings) {
            if (!full && (showLibrary || showSettings)) g.fill(canvas.x(), canvas.y(), canvas.x() + canvas.w(), canvas.y() + canvas.h(), 0x60443225);
            if (showLibrary) drawLibrary(g);
            if (showSettings) drawSettings(g);
        }
        for (Surface surface : surfaces) { if (!modalKind.isEmpty() && surface.clip() == null && !modal.contains(surface.box().x(), surface.box().y())) continue; clip(g, surface.clip()); Rect b = surface.box(); g.fill(b.x(), b.y(), b.x() + b.w(), b.y() + b.h(), 0xfffffaef); g.renderOutline(b.x(), b.y(), b.w(), b.h(), 0xffd9c5a3); if (surface.clip() != null) g.disableScissor(); }
        if (modalKind.isEmpty()) renderChildren(g, mouseX, mouseY, tick, false);
        else { renderChildren(g, -100, -100, tick, false); g.pose().pushPose(); g.pose().translate(0, 0, 400); drawModal(g); renderChildren(g, mouseX, mouseY, tick, true); g.pose().popPose(); }
        if (gesture == Gesture.PALETTE && moved) { int w = font.width(title(paletteKind)) + 20; g.fill(mouseX + 8, mouseY + 8, mouseX + w, mouseY + 31, 0xeefff2d5); label(g, title(paletteKind), mouseX + 13, mouseY + 15, w - 10, INK); }
        DollGraph.Port hovered = canvasVisibleAt(mouseX, mouseY) ? portAt(mouseX, mouseY) : null;
        if (hovered != null && modalKind.isEmpty()) g.renderTooltip(font, Component.literal(typeLabel(hovered.type()) + " · " + (hovered.output() ? text("output", "输出") : text("input", "输入")) + (hovered.label().isEmpty() ? "" : " · " + hovered.label())), mouseX, mouseY);
        if (!message.isBlank() && modalKind.isEmpty()) { int w = Math.min(canvas.w() - 20, font.width(message) + 16); int y = canvas.y() + 43; g.fill(canvas.x() + 10, y, canvas.x() + 10 + w, y + 22, 0xee62472f); label(g, message, canvas.x() + 18, y + 7, w - 16, 0xfffff0cc); }
    }
    private void renderChildren(GuiGraphics g, int x, int y, float tick, boolean modalChildren) {
        for (var renderable : renderables) {
            if (!(renderable instanceof AbstractWidget widget) || widget instanceof GraphButton b && b.modal != modalChildren || widget instanceof EditBox && (widget == parameterEdit) != modalChildren) continue;
            Rect clip = clips.get(widget); clip(g, clip); boolean accepts = clip == null || clip.contains(x, y); widget.render(g, accepts ? x : -100, accepts ? y : -100, tick); if (clip != null) g.disableScissor();
        }
    }
    private void drawCanvas(GuiGraphics g) {
        g.fill(canvas.x(), canvas.y(), canvas.x() + canvas.w(), canvas.y() + canvas.h(), 0xfffaf4e4);
        clip(g, viewport);
        art.draw(g, "canvas-paper", viewport.x(), viewport.y(), viewport.w(), viewport.h());
        int star = Math.min(335, viewport.w() / 3); art.draw(g, "star-chart", viewport.x() + 15, viewport.y() + viewport.h() / 3, star, star * 5 / 4); art.draw(g, "star-chart", viewport.x() + viewport.w() - star, viewport.y() + viewport.h() / 2, star * 2 / 3, star * 5 / 6);
        g.pose().pushPose(); g.pose().translate(viewport.x() + cameraX, viewport.y() + cameraY, 0); g.pose().scale((float) zoom, (float) zoom, 1);
        if (wireStart != null) wireStart = graph.port(wireStart.node(), wireStart.key(), wireStart.output());
        wireHits.clear();
        for (DollGraph.Edge edge : graph.edges) { DollGraph.Port from = graph.port(edge.from(), edge.output(), true), to = graph.port(edge.to(), edge.input(), false); if (from == null || to == null) continue; List<DollGraph.Point> points = route(from, to); wireHits.add(new WireHit(edge.id(), points)); drawWire(g, points, edge.type(), edge.id().equals(selectedEdge)); }
        if (wireStart != null) { DollGraph.Point p = world(pointerX, pointerY); DollGraph.Port tip = new DollGraph.Port("", "", !wireStart.output(), wireStart.type(), "", p.x(), p.y()); drawWire(g, wireStart.output() ? route(wireStart, tip) : route(tip, wireStart), wireStart.type(), true); }
        int number = 0; for (DollGraph.Node node : graph.nodes) drawNode(g, node, node.definition().endpoint() || node.definition().value() ? 0 : ++number);
        g.pose().popPose(); g.disableScissor();
        stage(g);
        int captionX = viewport.x() + unit(80, 38), captionY = viewport.y() + unit(68, 35);
        label(g, text("caption", "流程从「开始」沿线执行"), captionX, captionY, viewport.w() - unit(150, 66), 0xffa58d66);
        label(g, readOnly ? text("read_only", "执行版本 · 只读") : text("draft", "任务草稿"), canvas.x() + 13, canvas.y() + unit(18, 10), Math.max(40, canvas.w() - unit(265, 155)), MUTED);
        if (canvas.w() > 400) label(g, graph.name.isBlank() ? text("unnamed", "未命名任务") : graph.name, canvas.x() + 86, canvas.y() + 18, canvas.w() - 310, INK);
        int statusY = canvas.y() + canvas.h() - unit(29, 21);
        g.fill(canvas.x(), statusY, canvas.x() + canvas.w(), statusY + 1, 0xffcdb78f);
        if (canvas.w() > 300) label(g, text("counts", "%s 张卡片 · %s 条连线", graph.nodes.size(), graph.edges.size()), canvas.x() + unit(180, 148), statusY + 9, canvas.w() - 190, MUTED);
        if (canvas.w() > 650) label(g, text("canvas_tip", "空白拖动平移 · 滚轮缩放"), canvas.x() + canvas.w() - 195, statusY + 9, 190, MUTED);
        if (wireStart != null) label(g, text("wire_hint", "连接同类端口 · Esc 取消"), viewport.x() + 10, viewport.y() + viewport.h() - unit(78, 48), viewport.w() - 20, 0xff9273a3);
        if (graph.nodes.stream().noneMatch(n -> !n.definition().endpoint())) label(g, text("empty", "从左侧点选卡片，或拖入画布"), viewport.x() + 22, viewport.y() + viewport.h() / 2, viewport.w() - 44, MUTED);
        if (diagnostics) drawDiagnostics(g);
        g.renderOutline(canvas.x(), canvas.y(), canvas.w(), canvas.h(), 0xffc6ad80);
        updateStateButtons();
    }
    private void updateStateButtons() {
        for (GraphButton b : toolbarButtons) {
            String label = b.getMessage().getString();
            if (label.endsWith("%")) b.setMessage(Component.literal(Math.round(zoom * 100) + "%"));
            if (label.equals("↶")) b.active = !readOnly && graph.canUndo(); if (label.equals("↷")) b.active = !readOnly && graph.canRedo();
            if (b.getY() >= canvas.y() + canvas.h() - unit(29, 21)) { var check = graph.check(); b.setMessage(Component.literal(check.issues().isEmpty() ? text("valid", "✓ 连接检查通过") : text("issues", "! %s 项需要处理", check.issues().size()))); }
        }
        for (var widget : children()) if (widget instanceof GraphButton b && b.primary && !b.modal) b.active = readOnly || graph.check().issues().isEmpty();
    }
    private void stage(GuiGraphics g) {
        int side = Math.min(unit(106, 40), viewport.w() / 4), corner = Math.min(unit(194, 75), viewport.h() / 3), top = unit(38, 16);
        art.draw(g, "stage-left-top", viewport.x(), viewport.y(), side, corner); art.draw(g, "stage-right-top", viewport.x() + viewport.w() - side, viewport.y(), side, corner);
        clip(g, new Rect(viewport.x() + side, viewport.y(), viewport.w() - side * 2, top)); for (int x = viewport.x() + side; x < viewport.x() + viewport.w() - side; x += Math.max(1, side)) art.draw(g, "stage-swag", x, viewport.y(), side, top); g.disableScissor();
        art.draw(g, "stage-left-column", viewport.x(), viewport.y() + corner, side, viewport.h() - corner - 8); art.draw(g, "stage-right-column", viewport.x() + viewport.w() - side, viewport.y() + corner, side, viewport.h() - corner - 8);
        art.draw(g, "stage-left-bottom", viewport.x(), viewport.y() + viewport.h() - 8, side, 8); art.draw(g, "stage-right-bottom", viewport.x() + viewport.w() - side, viewport.y() + viewport.h() - 8, side, 8);
    }
    private void drawNode(GuiGraphics g, DollGraph.Node node, int order) {
        var def = node.definition(); int x = (int) node.x, y = (int) node.y, w = (int) def.width(), h = (int) def.height();
        if (def.endpoint()) {
            art.draw(g, node.kind, x, y, w, h); label(g, title(node.kind), x + (node.kind.equals("start") ? 46 : 47), y + (node.kind.equals("start") ? 46 : 23), w - 67, INK);
        } else {
            art.sliced(g, def.value() ? "card-value" : node.kind.equals("put") || node.kind.equals("menu_put") ? "card-storage-rim" : "card-action-rim", x, y, w, h);
            icon(g, node.kind, x + (def.value() ? 18 : 33), y + (def.value() ? 10 : 13), def.value() ? 13 : 17);
            label(g, title(node.kind), x + (def.value() ? 35 : 55), y + (def.value() ? 14 : 20), w - (def.value() ? 55 : 78), INK);
            if (order > 0) small(g, String.format(Locale.ROOT, "%02d", order), x + w - 29, y + 20, 20, MUTED, .8f);
            if (def.value()) {
                DollGraph.Field field = def.fields().getFirst(); fieldSurface(g, x + 20, y + 42, w - 40, 25, display(node, field), false);
                small(g, subtitle(node.kind), x + 20, y + 73, w - 40, MUTED, .8f);
            } else for (int i = 0; i < def.fields().size(); i++) {
                DollGraph.Field field = def.fields().get(i); int row = y + 54 + i * 33;
                small(g, fieldLabel(node.kind, field), x + 25, row + 9, 30, MUTED, .85f);
                DollGraph.Edge edge = graph.connection(node.id, field.key());
                fieldSurface(g, x + 59, row, w - 84, 27, display(node, field) + (edge == null ? " ▾" : ""), edge != null);
                if (edge == null && field.type().equals("item")) { ItemStack item = item(node.value(field.key())); if (!item.isEmpty()) g.renderItem(item, x + 64, row + 5); }
            }
            int footerY = y + h - (def.value() ? 29 : 31);
            if (def.branches().isEmpty()) {
                small(g, def.value() ? text("returns", "返回") : node.kind.equals("take") ? text("take_footer", "存入人形背包") : node.kind.equals("put") ? text("put_footer", "从人形背包取用") : text("continue_footer", "执行后继续"), x + (def.value() ? 20 : 26), footerY + 3, w - 45, MUTED, .75f);
                if (!def.output().isEmpty()) small(g, outputLabel(def), x + w - 64, footerY + 3, 52, 0xff92714a, .75f);
            } else for (int i = 0; i < def.branches().size(); i++) label(g, branchLabel(def.branches().get(i)), x + i * w / 2 + 25, footerY, w / 2 - 30, MUTED);
        }
        if (node.id.equals(selectedNode)) g.renderOutline(x - 3, y - 3, w + 6, h + 6, 0xffb08bc4);
        if (node.id.equals(executionNode)) { g.renderOutline(x - 5, y - 5, w + 10, h + 10, 0xff81ae73); small(g, text("current_step", "当前步骤"), x + 8, y - 19, w - 16, GREEN, .9f); }
        for (DollGraph.Port port : graph.ports(node)) drawPort(g, port, port.equals(wireStart));
    }
    private void fieldSurface(GuiGraphics g, int x, int y, int w, int h, String value, boolean linked) {
        g.fill(x, y, x + w, y + h, linked ? 0xfff6edd9 : 0xfffffaef); g.renderOutline(x, y, w, h, 0xffd3bc93); small(g, value, x + 7, y + 9, w - 12, linked ? 0xff94714a : INK, .9f);
    }
    private void drawPort(GuiGraphics g, DollGraph.Port p, boolean active) {
        int x = (int) p.x(), y = (int) p.y(), color = p.type().equals("flow") ? p.output() ? 0xffd895c9 : 0xff6fcae7 : p.output() ? 0xffb86e58 : 0xffc49a53;
        if (p.type().equals("flow")) { for (int i = -5; i <= 5; i++) g.fill(x - 5 + Math.abs(i), y + i, x + 6 - Math.abs(i), y + i + 1, Math.abs(i) == 5 ? 0xfffff1ba : color); }
        else {
            int left = p.output() ? x - 31 : x - 35, right = x + 1;
            g.fill(left, y - 3, right, y + 3, 0xfffff3d4); g.fill(left + 1, y - 2, right - 1, y + 2, color);
            for (int i = -7; i <= 7; i++) { int width = 7 - Math.abs(i); if (p.output()) g.fill(x - 7, y + i, x - 7 + width + 1, y + i + 1, color); else g.fill(left + 7 - width, y + i, left + 8, y + i + 1, color); }
        }
        if (active) g.renderOutline(x - 8, y - 8, 17, 17, 0xffb984c5);
    }
    private void icon(GuiGraphics g, String kind, int x, int y, int size) {
        if (DollGraph.ACTIONS.contains(kind)) art.draw(g, "glyph-" + kind, x, y, size, size + 2);
        else { String id = switch (kind) { case "branch" -> "minecraft:redstone"; case "repeat" -> "minecraft:string"; case "binding" -> "minecraft:compass"; case "number" -> "minecraft:paper"; default -> "minecraft:book"; }; g.pose().pushPose(); g.pose().translate(x, y, 0); g.pose().scale(size / 16f, size / 16f, 1); g.renderItem(item(id), 0, 0); g.pose().popPose(); }
    }
    private ItemStack item(String id) { ResourceLocation location = ResourceLocation.tryParse(id); return location == null ? ItemStack.EMPTY : BuiltInRegistries.ITEM.getOptional(location).map(ItemStack::new).orElse(ItemStack.EMPTY); }
    private String display(DollGraph.Node node, DollGraph.Field field) {
        DollGraph.Edge edge = graph.connection(node.id, field.key());
        if (edge != null) { DollGraph.Node source = graph.node(edge.from()); return source == null ? text("missing_source", "来源已移除") : title(source.kind) + " · " + outputLabel(source.definition()); }
        String value = node.value(field.key());
        if (field.type().equals("item")) { ItemStack item = item(value); return item.isEmpty() ? value : "    " + item.getHoverName().getString(); }
        if (field.type().equals("boolean")) return Boolean.parseBoolean(value) ? branchLabel("yes") : text("false", "不满足");
        return displayTarget(value);
    }
    private String displayTarget(String value) { return switch (value) { case "东仓 · 南面" -> text("source_binding", "东仓 · 南面"); case "东炉 · 原料槽" -> text("target_binding", "东炉 · 原料槽"); case "工房入口" -> text("workshop_entry", "工房入口"); default -> value; }; }
    private List<DollGraph.Point> route(DollGraph.Port from, DollGraph.Port to) {
        List<DollGraph.Point> result = new ArrayList<>();
        if (from.type().equals("flow")) {
            double distance = Math.max(35, Math.abs(to.y() - from.y()) * .5);
            for (int i = 0; i <= 32; i++) { double t = i / 32.0, s = 1 - t; result.add(new DollGraph.Point(s*s*s*from.x() + 3*s*t*t*to.x() + t*t*t*to.x() + 3*s*s*t*from.x(), s*s*s*from.y() + 3*s*s*t*(from.y()+distance) + 3*s*t*t*(to.y()-distance) + t*t*t*to.y())); }
        } else {
            double lane = Math.max(from.x(), to.x()) + 32; DollGraph.Node source = graph.node(from.node()), target = graph.node(to.node());
            result.add(new DollGraph.Point(from.x(), from.y()));
            if (source != null && target != null && from.x() < target.x - 24) { double lead = from.x() + 26, bridge = Math.min(source.y, target.y) - 10; result.add(new DollGraph.Point(lead, from.y())); result.add(new DollGraph.Point(lead, bridge)); result.add(new DollGraph.Point(lane, bridge)); }
            result.add(new DollGraph.Point(lane, result.getLast().y())); result.add(new DollGraph.Point(lane, to.y())); result.add(new DollGraph.Point(to.x(), to.y()));
        }
        return result;
    }
    private void drawWire(GuiGraphics g, List<DollGraph.Point> points, String type, boolean selected) {
        int start = type.equals("flow") ? 0xffb895da : type.equals("number") ? 0xffe4ad65 : 0xffd19bc4;
        int end = type.equals("flow") ? 0xffaa8acd : type.equals("number") ? 0xff77b7cb : 0xff70bba9;
        for (int i = 1; i < points.size(); i++)
            line(g, points.get(i - 1), points.get(i), 0xfffbefd3, selected ? 5 : 4);
        for (int i = 1; i < points.size(); i++) {
            int color = selected ? 0xffa77bba : mix(start, end, i / (double) points.size());
            line(g, points.get(i - 1), points.get(i), color, selected ? 3 : 2);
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
        label(g, text("library", "工作卡片"), library.x() + unit(50, 22), library.y() + unit(24, 14), library.w() - unit(80, 44), INK);
        clip(g, paletteClip); int heading = paletteClip.y() + unit(6, 2) - paletteScroll;
        label(g, category == 0 ? text("single_work", "单步工作") : text("branch_group", "分支与循环"), paletteClip.x(), heading, paletteClip.w(), MUTED);
        if (category == 1) { GraphButton variable = palette.get("variable"); if (variable != null && visibleKinds().contains("variable")) label(g, text("value_group", "变量与取值"), paletteClip.x(), variable.getY() - unit(22, 15), paletteClip.w(), MUTED); }
        if (visibleKinds().isEmpty()) label(g, text("no_cards", "没有匹配的卡片"), paletteClip.x(), heading + 15, paletteClip.w(), MUTED);
        g.disableScissor();
        int y = library.y() + library.h() - unit(52, 27), x = library.x() + unit(35, 15);
        label(g, text("flow_legend", "▸ 流程 · 上入下出"), x, y, library.w() - unit(52, 25), MUTED);
        label(g, text("value_legend", "← 输入  → 输出"), x, y + unit(23, 12), library.w() - unit(52, 25), GOLD);
    }
    private void drawSettings(GuiGraphics g) {
        art.sliced(g, "frame-settings", settings.x(), settings.y(), settings.w(), settings.h());
        label(g, text("settings", "任务设置"), settings.x() + unit(64, 25), settings.y() + unit(24, 13), settings.w() - unit(100, 50), INK);
        clip(g, settingsClip); int x = settingsClip.x(), y = settingsClip.y() - settingsScroll, w = settingsClip.w();
        label(g, text("task_name", "任务命名"), x, y, w, MUTED); label(g, text("run_mode", "运行方式"), x, y + unit(89, 58), w, MUTED);
        int allocation = y + unit(163, 108); g.fill(x, allocation, x + w, allocation + unit(43, 30), 0xfff2e6d0); small(g, text("allocation", "启动时分派运行核心"), x + 9, allocation + 10, w - 18, MUTED, desktop() ? 1 : .85f);
        int estimate = y + unit(234, 155) + unit(35, 25) + bindings().size() * unit(49, 33) + unit(30, 19);
        var check = graph.check();
        label(g, check.issues().isEmpty() ? text("ready", "可创建") : text("incomplete", "待完善"), x + Math.max(55, w - 55), estimate + 8, 55, check.issues().isEmpty() ? GREEN : 0xffbd725f);
        label(g, text("complexity", "复杂度上界"), x, estimate + unit(42, 29), w, MUTED); label(g, check.cost() + " / 4,096", x + Math.max(55, w - 90), estimate + unit(42, 29), 90, GREEN);
        int meter = estimate + unit(62, 43); g.fill(x, meter, x + w, meter + 3, 0xffeee3ce); g.fill(x, meter, x + Math.max(3, (int) (w * Math.min(1, check.cost() / 4096.0))), meter + 3, 0xff9ac9ad);
        label(g, text("power", "每轮最多耗灵"), x, estimate + unit(80, 54), w, MUTED); label(g, text("power_value", "%s 灵", check.cost() * 2), x + Math.max(65, w - 65), estimate + unit(80, 54), 65, INK);
        g.disableScissor();
        int footer = settings.y() + settings.h() - unit(120, 73); g.fill(x, footer, x + w, footer + 1, 0xffdfcda9);
        small(g, readOnly ? text("viewing", "正在查看任务执行版本") : text("saved", "本机草稿已保存"), x, footer + unit(16, 10), w, MUTED, desktop() ? 1 : .85f);
        small(g, text("create_note", "创建后在「任务」页启动"), x + 7, footer + unit(94, 59), w - 14, MUTED, desktop() ? 1 : .75f);
    }

    private Rect diagnosticRect() { return new Rect(viewport.x() + 8, viewport.y() + viewport.h() - Math.min(190, viewport.h() / 2) - unit(85, 52), viewport.w() - 16, Math.min(190, viewport.h() / 2)); }
    private void drawDiagnostics(GuiGraphics g) {
        Rect b = diagnosticRect(); g.fill(b.x(), b.y(), b.x() + b.w(), b.y() + b.h(), 0xfafff8e6); g.renderOutline(b.x(), b.y(), b.w(), b.h(), 0xffd3b98c); clip(g, b);
        List<DollGraph.Issue> issues = graph.check().issues(); diagnosticScroll = Math.clamp(diagnosticScroll, 0, Math.max(0, issues.size() * 27 - b.h() + 8));
        if (issues.isEmpty()) label(g, text("validation_ok", "✓ 流程连通、端口类型与必填项检查通过。"), b.x() + 8, b.y() + 13, b.w() - 16, GREEN);
        for (int i = 0; i < issues.size(); i++) label(g, "! " + issueText(issues.get(i)) + " ↗", b.x() + 8, b.y() + 11 + i * 27 - diagnosticScroll, b.w() - 16, 0xffbd725f);
        g.disableScissor();
    }
    private String issueText(DollGraph.Issue issue) {
        Object[] args = issue.args().clone(); if (args.length > 0 && args[0] instanceof String kind && DollGraph.DEFINITIONS.containsKey(kind)) { String first = kind; args[0] = title(kind); if (args.length > 1 && args[1] instanceof String key) { DollGraph.Field field = DollGraph.DEFINITIONS.get(first).fields().stream().filter(f -> f.key().equals(key)).findFirst().orElse(null); args[1] = field == null ? key.equals("next") ? text("next", "下一步") : branchLabel(key) : fieldLabel(first, field); } }
        return text("issue." + issue.key(), switch (issue.key()) { case "missing_start" -> "需要一张「开始」卡片。"; case "missing_name" -> "请填写任务名称。"; case "missing_action" -> "先添加至少一张工作卡片。"; case "unreachable" -> "「%s」还未接入开始流程。"; case "missing_exit" -> "「%s」的%s出口尚未连接。"; case "missing_value" -> "「%s」缺少%s。"; case "invalid_number" -> "「%s」的%s需要有效的正数，上限为 4,096。"; case "invalid_slot" -> "熔炉槽位需要 0、1 或 2。"; case "wire_self" -> "请连接另一张卡片上的端口。"; case "wire_direction" -> "请选择一个输出端口和一个输入端口。"; case "wire_type" -> "端口类型需要相同。"; case "wire_cycle" -> "流程回路需要使用有限重复的循环体和结束出口。"; case "value_cycle" -> "参数线形成了循环依赖，请更换来源。"; case "cost_limit" -> "复杂度上界超过五阶限额 4,096 点。"; case "duplicate_input" -> "每个输入端口只接受一个来源。"; case "duplicate_output" -> "每个流程出口只连接一个下一步。"; case "invalid_edge" -> "连线引用的端口或类型需要修复。"; case "import_limit" -> "原草稿超过导入深度或卡片数量上限。"; case "import_unknown" -> "原草稿包含待支持的步骤，请核对导入结果。"; default -> "原草稿读取失败，请核对草稿内容。"; }, args);
    }
    private void edit(DollGraph.Node node, DollGraph.Field field) {
        if (readOnly) return; modalNode = node.id; modalField = field.key(); modalKind = graph.connection(node.id, field.key()) == null ? "parameter" : "source"; build(); if (parameterEdit != null) setFocused(parameterEdit);
    }
    private void buildModal() {
        int w = Math.min(420, width - 26), h = Math.min(270, height - 30); modal = new Rect((width - w) / 2, (height - h) / 2, w, h);
        int x = modal.x() + 19, y = modal.y() + 54, content = w - 38;
        if (modalKind.equals("parameter")) {
            DollGraph.Node node = graph.node(modalNode); DollGraph.Field field = node.definition().fields().stream().filter(f -> f.key().equals(modalField)).findFirst().orElseThrow();
            parameterEdit = input(new Rect(x, y + 22, content, 29), node.value(field.key()), typeLabel(field.type()), field.type().equals("text") ? 256 : 160, null, value -> { });
            if (field.type().equals("boolean")) { parameterEdit.setEditable(false); GraphButton toggle = button(display(node, field), x, y + 64, content, 24, () -> { parameterEdit.setValue(Boolean.toString(!Boolean.parseBoolean(parameterEdit.getValue()))); }, true, null, false); toggle.modal = true; }
            if (field.type().equals("target") || field.type().equals("position")) { GraphButton marker = button(text("use_marker", "使用手持现场标记"), x, y + 64, content, 24, () -> { var offset = JobMarkerHelper.heldOffset(minecraft.player, core); if (offset.isPresent()) { BlockPos p = offset.get(); parameterEdit.setValue(p.getX() + ", " + p.getY() + ", " + p.getZ()); } else message = text("marker_missing", "请先用标记器点选目标，再拿在手中。"); }, true, null, false); marker.modal = true; }
            GraphButton apply = button(text("apply", "应用"), modal.x() + w - 102, modal.y() + h - 40, 82, 26, this::applyParameter, true, null, false); apply.modal = true; apply.primary = true;
        } else { GraphButton close = button(text("close", "关闭"), modal.x() + w - 102, modal.y() + h - 40, 82, 26, this::closeModal, true, null, false); close.modal = true; }
        GraphButton close = button("×", modal.x() + w - 35, modal.y() + 12, 22, 22, this::closeModal, true, null, false); close.modal = true;
        if (modalKind.equals("source")) { GraphButton disconnect = button(text("disconnect", "断开参数线"), x, modal.y() + h - 40, 115, 26, () -> { DollGraph.Edge edge = graph.connection(modalNode, modalField); graph.remember(); graph.edges.remove(edge); closeModal(); }, !readOnly, null, false); disconnect.modal = true; }
    }
    private void closeModal() { modalKind = ""; message = ""; build(); }
    private void applyParameter() {
        DollGraph.Node node = graph.node(modalNode); if (node == null || parameterEdit == null) return;
        DollGraph.Field field = node.definition().fields().stream().filter(f -> f.key().equals(modalField)).findFirst().orElseThrow(); String value = parameterEdit.getValue();
        if (field.type().equals("number") || field.type().equals("slot")) { try { double n = Double.parseDouble(value); if (!Double.isFinite(n) || (field.type().equals("slot") ? !value.matches("[012]") : n <= 0 || n > 4096 || !node.kind.equals("wait") && n != Math.rint(n))) throw new NumberFormatException(); } catch (RuntimeException error) { message = text("parameter_invalid", "请输入有效数值；数量上限为 4,096。" ); return; } }
        if (value.isBlank()) { message = text("parameter_required", "请填写参数值。" ); return; }
        if (field.type().equals("item") && item(value).isEmpty()) { message = text("item_invalid", "请输入有效物品 ID，例如 minecraft:sand。" ); return; }
        graph.remember(); node.values.add(field.key(), field.type().equals("boolean") ? new JsonPrimitive(Boolean.parseBoolean(value)) : new JsonPrimitive(value)); closeModal();
    }
    private void drawModal(GuiGraphics g) {
        g.fill(0, 0, width, height, 0x70433224); g.fill(modal.x(), modal.y(), modal.x() + modal.w(), modal.y() + modal.h(), 0xfffff8e6); g.renderOutline(modal.x(), modal.y(), modal.w(), modal.h(), GOLD);
        int x = modal.x() + 19, y = modal.y() + 18, w = modal.w() - 50;
        String heading = modalKind.equals("estimate") ? text("estimate_detail", "查看预估组成 ↗") : modalKind.equals("bindings") ? text("arguments", "任务入参") : text("parameter", "卡片参数");
        DollGraph.Node node = graph.node(modalNode);
        if ((modalKind.equals("parameter") || modalKind.equals("source")) && node != null) heading = title(node.kind) + " · " + fieldLabel(node.kind, node.definition().fields().stream().filter(f -> f.key().equals(modalField)).findFirst().orElseThrow());
        label(g, heading, x, y, w, INK); y += 40;
        if (modalKind.equals("parameter")) {
            label(g, text("immediate", "立即值"), x, y, w, MUTED);
            for (Surface surface : surfaces) if (surface.clip() == null && modal.contains(surface.box().x(), surface.box().y())) { Rect b = surface.box(); g.fill(b.x(), b.y(), b.x() + b.w(), b.y() + b.h(), 0xfffffaef); g.renderOutline(b.x(), b.y(), b.w(), b.h(), 0xffd9c5a3); }
            small(g, text("parameter_tip", "也可以连接其他卡片的同类型输出。"), x, modal.y() + modal.h() - 68, w, MUTED, .9f);
        } else if (modalKind.equals("source") && node != null) { DollGraph.Field field = node.definition().fields().stream().filter(f -> f.key().equals(modalField)).findFirst().orElseThrow(); label(g, display(node, field), x, y + 12, w, INK); label(g, text("disconnect_tip", "断开后恢复卡片保存的立即值。"), x, y + 43, w, MUTED); }
        else if (modalKind.equals("bindings")) { for (String binding : bindings()) { label(g, "◇  " + displayTarget(binding), x, y, w, INK); y += 28; if (y > modal.y() + modal.h() - 70) break; } }
        else if (modalKind.equals("estimate")) { for (DollGraph.Node n : graph.nodes) if (!n.definition().endpoint() && !n.definition().value()) { label(g, title(n.kind) + "  " + (List.of("take", "put").contains(n.kind) ? n.value("count") + " × 2" : "1"), x, y, w, INK); y += 22; if (y > modal.y() + modal.h() - 88) break; } label(g, text("estimate_total", "含流程检查 3 点 · 共 %s 点 · 最多 %s 灵", graph.check().cost(), graph.check().cost() * 2), x, modal.y() + modal.h() - 68, w, MUTED); }
        if (!message.isBlank()) label(g, message, x, modal.y() + modal.h() - 86, w, 0xffbd725f);
    }

    private void add(String kind, DollGraph.Point position) {
        if (readOnly) return; graph.remember(); DollGraph.Point p = position == null ? world(viewport.x() + viewport.w() / 2.0, viewport.y() + viewport.h() / 2.0) : position;
        var def = DollGraph.DEFINITIONS.get(kind); double x = p.x() - def.width() / 2, y = p.y() - 40;
        while (overlap(x, y)) { x += 23; y += 23; }
        DollGraph.Node node = graph.make(kind, Math.round(x), Math.round(y), null); selectedNode = node.id; selectedEdge = null; if (!full) { showLibrary = false; showSettings = false; closePanels.run(); } changed();
    }
    private boolean overlap(double x, double y) { for (DollGraph.Node node : graph.nodes) if (Math.abs(node.x - x) < 25 && Math.abs(node.y - y) < 25) return true; return false; }
    private boolean canDelete() { DollGraph.Node node = graph.node(selectedNode); return !readOnly && (selectedEdge != null || node != null && !node.definition().endpoint()); }
    private void deleteSelection() { if (!canDelete()) return; graph.remember(); if (selectedEdge != null) graph.edges.removeIf(e -> e.id().equals(selectedEdge)); else { graph.nodes.removeIf(n -> n.id.equals(selectedNode)); graph.edges.removeIf(e -> e.from().equals(selectedNode) || e.to().equals(selectedNode)); } clearSelection(); changed(); }
    private DollGraph.Point world(double x, double y) { return new DollGraph.Point((x - viewport.x() - cameraX) / zoom, (y - viewport.y() - cameraY) / zoom); }
    private void zoomAt(double scale, double x, double y) { DollGraph.Point anchor = world(x, y); zoom = Math.clamp(scale, .12, 1.65); cameraX = x - viewport.x() - anchor.x() * zoom; cameraY = y - viewport.y() - anchor.y() * zoom; }
    private void fit() {
        if (viewport == null || graph.nodes.isEmpty()) return;
        double left = graph.nodes.stream().mapToDouble(n -> n.x).min().orElse(0) - 18, top = graph.nodes.stream().mapToDouble(n -> n.y).min().orElse(0) - 10;
        double right = graph.nodes.stream().mapToDouble(n -> n.x + n.definition().width()).max().orElse(1) + 60, bottom = graph.nodes.stream().mapToDouble(n -> n.y + n.definition().height()).max().orElse(1) + 20;
        int side = unit(60, 22), upper = unit(68, 30), lower = unit(59, 36);
        zoom = Math.clamp(Math.min((viewport.w() - side * 2.0) / Math.max(1, right-left), (viewport.h() - upper - lower) / Math.max(1, bottom-top)), .12, 1.05);
        cameraX = side + (viewport.w() - side*2 - (right-left)*zoom) / 2 - left*zoom; cameraY = upper + (viewport.h() - upper-lower - (bottom-top)*zoom) / 2 - top*zoom; cameraReady = true;
    }
    private void focus(String id) { DollGraph.Node n = graph.node(id); if (n == null) return; cameraX = viewport.w()/2.0 - (n.x + n.definition().width()/2)*zoom; cameraY = viewport.h()/2.0 - (n.y+n.definition().height()/2)*zoom; selectedNode = id; selectedEdge = null; }
    private boolean canvasVisibleAt(double x, double y) { return viewport.contains(x,y) && (full || !showLibrary && !showSettings); }
    private DollGraph.Port portAt(double x, double y) {
        DollGraph.Point p = world(x, y); double slop = Math.max(8, 7 / zoom);
        for (int i = graph.nodes.size()-1; i >= 0; i--) for (DollGraph.Port port : graph.ports(graph.nodes.get(i))) if (port.type().equals("flow") ? Math.abs(port.x()-p.x()) < slop && Math.abs(port.y()-p.y()) < slop : p.x() >= port.x()-36-slop/2 && p.x() <= port.x()+slop && Math.abs(port.y()-p.y()) < slop) return port;
        return null;
    }
    private DollGraph.Node nodeAt(double x, double y) { DollGraph.Point p = world(x,y); for (int i=graph.nodes.size()-1; i>=0; i--) { DollGraph.Node n=graph.nodes.get(i); if(p.x()>=n.x&&p.y()>=n.y&&p.x()<n.x+n.definition().width()&&p.y()<n.y+n.definition().height())return n; } return null; }
    private String edgeAt(double x, double y) { DollGraph.Point p=world(x,y); for (int i=wireHits.size()-1;i>=0;i--) { WireHit hit=wireHits.get(i); for(int j=1;j<hit.points().size();j++) if(distance(p,hit.points().get(j-1),hit.points().get(j))<7/zoom)return hit.id(); } return null; }
    private static double distance(DollGraph.Point p,DollGraph.Point a,DollGraph.Point b) { double dx=b.x()-a.x(),dy=b.y()-a.y(),length=dx*dx+dy*dy,t=length==0?0:Math.clamp(((p.x()-a.x())*dx+(p.y()-a.y())*dy)/length,0,1);return Math.hypot(p.x()-a.x()-t*dx,p.y()-a.y()-t*dy); }
    private void connect(DollGraph.Port target) { String error = graph.connect(wireStart, target); if (error.isEmpty()) { wireStart=null; gesture=Gesture.NONE; message=""; changed(); } else message=issueText(new DollGraph.Issue(target.node(),error)); }
    @Override public boolean mouseClicked(double x,double y,int button) {
        message=""; pointerX=x;pointerY=y;
        if (modalKind.isEmpty() && button==0 && showLibrary && paletteClip.contains(x,y)) for (GraphButton card:palette.values()) if(card.visible&&card.isMouseOver(x,y)&&card.active){gesture=Gesture.PALETTE;paletteKind=card.kind;pressX=x;pressY=y;moved=false;setFocused(null);return true;}
        if(button==0) for(Surface surface:surfaces) {
            if((!modalKind.isEmpty())!=(surface.widget()==parameterEdit)||!surface.box().contains(x,y)||surface.clip()!=null&&!surface.clip().contains(x,y))continue;
            EditBox edit=surface.widget();if(edit==nameEdit&&getFocused()!=edit)nameRemembered=false;
            edit.mouseClicked(Math.clamp(x,edit.getX(),edit.getX()+edit.getWidth()-1),edit.getY()+edit.getHeight()/2.0,button);setFocused(edit);setDragging(true);return true;
        }
        for(var child:List.copyOf(children())) { if(!(child instanceof AbstractWidget widget)||!widget.visible)continue; boolean modalChild=widget==parameterEdit||widget instanceof GraphButton b&&b.modal;if(!modalKind.isEmpty()!=modalChild)continue;Rect clip=clips.get(widget);if(clip!=null&&!clip.contains(x,y))continue;if(child.mouseClicked(x,y,button)){if(children().contains(child)){setFocused(child);if(button==0)setDragging(true);}return true;} }
        if(!modalKind.isEmpty()){if(button==0&&!modal.contains(x,y))closeModal();return true;}
        setFocused(null);nameRemembered=false;
        if((showLibrary&&library.contains(x,y)||showSettings&&settings.contains(x,y))&&!full)return true;
        if(!canvasVisibleAt(x,y))return false;
        if(button==1){wireStart=null;gesture=Gesture.NONE;return true;}
        if(button==2||spaceDown){beginPan(x,y);return true;}
        if(button!=0)return false;
        if(diagnostics&&diagnosticRect().contains(x,y)){var issues=graph.check().issues();int i=(int)(y-diagnosticRect().y()-4+diagnosticScroll)/27;if(i>=0&&i<issues.size())focus(issues.get(i).node());return true;}
        DollGraph.Port port=portAt(x,y);
        if(port!=null&&!readOnly){if(wireStart!=null)connect(port);else{wireStart=port;gesture=Gesture.WIRE;pressX=x;pressY=y;moved=false;}return true;}
        DollGraph.Node node=nodeAt(x,y);
        if(node!=null){selectedNode=node.id;selectedEdge=null;var def=node.definition();DollGraph.Point p=world(x,y);
            if(!readOnly&&!def.endpoint()){for(int i=0;i<def.fields().size();i++){double left=node.x+(def.value()?20:59),top=node.y+(def.value()?42:54+i*33);if(p.x()>=left&&p.x()<node.x+def.width()-20&&p.y()>=top&&p.y()<top+27){edit(node,def.fields().get(i));return true;}}}
            if(!readOnly&&(def.endpoint()||p.y()<node.y+(def.value()?40:48))){gesture=Gesture.NODE;gestureNode=node.id;pressX=x;pressY=y;originalX=node.x;originalY=node.y;moved=false;remembered=false;}build();return true;}
        String edge=edgeAt(x,y);if(edge!=null){selectedEdge=edge;selectedNode=null;build();return true;}
        if(wireStart!=null){wireStart=null;return true;}selectedNode=null;selectedEdge=null;beginPan(x,y);return true;
    }
    private void beginPan(double x,double y){gesture=Gesture.PAN;pressX=x;pressY=y;originalX=cameraX;originalY=cameraY;moved=false;}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){pointerX=x;pointerY=y;if(gesture==Gesture.NONE)return super.mouseDragged(x,y,button,dx,dy);moved|=Math.abs(x-pressX)+Math.abs(y-pressY)>4;
        if(gesture==Gesture.PAN){cameraX=originalX+x-pressX;cameraY=originalY+y-pressY;}
        if(gesture==Gesture.NODE&&moved){if(!remembered){graph.remember();remembered=true;}DollGraph.Node node=graph.node(gestureNode);node.x=Math.round(originalX+(x-pressX)/zoom);node.y=Math.round(originalY+(y-pressY)/zoom);}return true;}
    @Override public boolean mouseReleased(double x,double y,int button){setDragging(false);if(gesture==Gesture.NONE)return super.mouseReleased(x,y,button);Gesture previous=gesture;gesture=Gesture.NONE;
        if(previous==Gesture.PALETTE){if(!moved)add(paletteKind,null);else if(viewport.contains(x,y))add(paletteKind,world(x,y));return true;}
        if(previous==Gesture.WIRE&&moved){DollGraph.Port target=portAt(x,y);if(target!=null&&wireStart!=null)connect(target);else wireStart=null;}return true;}
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){if(!modalKind.isEmpty())return true;if(showLibrary&&library.contains(x,y)){paletteScroll-=(int)(dy*unit(38,25));rebuildPalette();return true;}if(showSettings&&settings.contains(x,y)){settingsScroll-=(int)(dy*unit(30,20));build();return true;}if(canvasVisibleAt(x,y)){if(diagnostics&&diagnosticRect().contains(x,y)){diagnosticScroll-=(int)(dy*27);return true;}zoomAt(zoom*Math.exp(dy*.12),x,y);return true;}return false;}
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(key==GLFW.GLFW_KEY_ESCAPE){if(!modalKind.isEmpty()){closeModal();return true;}if(gesture!=Gesture.NONE||wireStart!=null){cancelGesture();wireStart=null;return true;}if(selectedNode!=null||selectedEdge!=null||diagnostics){selectedNode=null;selectedEdge=null;diagnostics=false;build();return true;}return false;}
        if(getFocused() instanceof EditBox edit&&edit.isFocused()){if(key==GLFW.GLFW_KEY_ENTER&&edit==parameterEdit){applyParameter();return true;}return super.keyPressed(key,scan,modifiers);}
        if(!modalKind.isEmpty())return true;
        if(key==GLFW.GLFW_KEY_SPACE){spaceDown=true;return true;}if(key==GLFW.GLFW_KEY_DELETE||key==GLFW.GLFW_KEY_BACKSPACE){deleteSelection();return true;}
        if(hasControlDown()&&key==GLFW.GLFW_KEY_Z){if(hasShiftDown())redo();else undo();return true;}if(hasControlDown()&&key==GLFW.GLFW_KEY_Y){redo();return true;}
        if(hasControlDown()&&key==GLFW.GLFW_KEY_S){message=text("saved", "本机草稿已保存");return true;}if(key==GLFW.GLFW_KEY_HOME){fit();return true;}return super.keyPressed(key,scan,modifiers);
    }
    @Override public boolean keyReleased(int key,int scan,int modifiers){if(key==GLFW.GLFW_KEY_SPACE)spaceDown=false;return super.keyReleased(key,scan,modifiers);}
    @Override public boolean charTyped(char character,int modifiers){return super.charTyped(character,modifiers);}
    private void cancelGesture(){if(gesture==Gesture.NODE&&remembered){DollGraph.Node n=graph.node(gestureNode);n.x=originalX;n.y=originalY;graph.undo();}if(gesture==Gesture.PAN){cameraX=originalX;cameraY=originalY;}gesture=Gesture.NONE;}
    void leave(){spaceDown=false;cancelGesture();wireStart=null;setFocused(null);}
    boolean modalOpen(){return !modalKind.isEmpty();}
    boolean clickText(String text){for(var widget:children())if(widget instanceof GraphButton button&&button.visible&&button.active&&button.getMessage().getString().equals(text)){button.onPress();return true;}return false;}
    private static void clip(GuiGraphics g,Rect rect){if(rect!=null)g.enableScissor(rect.x(),rect.y(),rect.x()+rect.w(),rect.y()+rect.h());}
    private void label(GuiGraphics g, String text, int x, int y, int width, int color) {
        small(g, text, x, y, width, color, 1.0f);
    }

    private float fontScale() { return desktop() ? 1.45f : 1.0f; }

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
        boolean primary,selected,modal;
        String kind;
        GraphButton(int x,int y,int width,int height,String label,Runnable action){super(x,y,width,height,Component.literal(label),button->action.run(),supplier->supplier.get());}
        @Override protected void renderWidget(GuiGraphics g,int mouseX,int mouseY,float tick){if(!visible)return;int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            if(primary)art.sliced(g,"button-primary",x,y,w,h);else{g.fill(x,y,x+w,y+h,selected?0xfffff5dc:0xeefff7e4);g.renderOutline(x,y,w,h,kind!=null?0xffbc9761:0xffd5c2a2);}
            if(active&&isHoveredOrFocused())g.fill(x+1,y+1,x+w-1,y+h-1,0x22e8c985);if(!active)g.fill(x+1,y+1,x+w-1,y+h-1,0x337a725e);
            if(kind!=null){int iconSize=unit(27,17);icon(g,kind,x+unit(8,5),y+(h-iconSize)/2,iconSize);int left=x+unit(42,27);small(g,title(kind),left,y+unit(14,8),w-unit(48,31),active?INK:MUTED,desktop()?1:.9f);small(g,subtitle(kind),left,y+unit(34,23),w-unit(48,31),MUTED,desktop()?.9f:.7f);}
            else {
                int textWidth = Math.round(font.width(getMessage()) * fontScale());
                int textHeight = Math.round(font.lineHeight * fontScale());
                label(g, getMessage().getString(), x + Math.max(4, (w - textWidth) / 2),
                        y + Math.max(3, (h - textHeight) / 2), w - 8, active ? INK : MUTED);
            }
        }
    }
}
