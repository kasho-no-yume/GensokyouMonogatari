package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.ritual.doll.DollOperations;

import com.bitsson.gensokyou.ritual.doll.DollSensors;
import com.bitsson.gensokyou.ritual.doll.DollTaskGraph;
import com.bitsson.gensokyou.ritual.doll.DollValue;
import com.bitsson.gensokyou.ritual.doll.DollVariables;
import com.bitsson.gensokyou.ritual.doll.DollVariables.Declaration;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** A stack of local editors in the terminal's 960 x 540 viewport. Only Apply writes to the parent. */
final class DollVariableDialog {
    private static final int INK = 0xff63472f, MUTED = 0xff886f53, GOLD = 0xffc9a46b, PURPLE = 0xff754983;
    private static final int LEFT = 249, RIGHT = 711, TOP = 111, BOTTOM = 417;
    private final Font font = Minecraft.getInstance().font;
    private final ResourceLocation dimension;
    private final Runnable close;
    private final Deque<Panel> stack = new ArrayDeque<>();
    private final List<Hit> hits = new ArrayList<>();
    private record Hit(int x, int y, int w, int h, Runnable click) { }
    private int mx, my;
    private String tip = "";
    private boolean waiting;

    DollVariableDialog(ResourceLocation dimension, Runnable close) {
        this.dimension = dimension; this.close = close;
    }

    static String tr(String key, Object... args) { return Component.translatable("gui.gensokyou.doll_terminal.var." + key, args).getString(); }
    static String live(String key) { return Component.translatable("gui.gensokyou.doll_terminal.live." + key).getString(); }
    static String type(String id) {
        String element = DollValue.element(id);
        return element.isEmpty() ? tr(id) : tr("list", tr(element));
    }
    static ItemStack icon(DollValue value) {
        if (value instanceof DollValue.Demand demand) value = demand.item();
        if (value instanceof DollValue.ItemType item && item.available()) return new ItemStack(BuiltInRegistries.ITEM.get(item.id()));
        return ItemStack.EMPTY;
    }
    static String coordinate(DollVariables.Target target) {
        if (target.address() != null) return target.address().coordinates();
        if (target.position() != null) return summary(target.position());
        return tr("fill");
    }
    static String summary(DollValue value) {
        return switch (value) {
            case null -> tr("unfilled");
            case DollValue.Bool bool -> tr(Boolean.toString(bool.value()));
            case DollValue.Text text -> text.text().isEmpty() ? tr("empty") : text.text();
            case DollValue.Numeric number -> number.number().toString();
            case DollValue.Position pos -> summary(pos.x()) + ", " + summary(pos.y()) + ", " + summary(pos.z());
            case DollValue.Sequence list -> tr("items", type(list.type()), list.items().size());
            case DollValue.Demand demand -> summary(demand.item()) + " ×" + demand.count();
            case DollValue.ItemType item -> item.available() ? icon(item).getHoverName().getString() : tr("missing", item.id());
        };
    }
    static String detail(DollValue value) {
        if (value instanceof DollValue.Position pos) return summary(pos) + " · " + pos.dimension();
        if (value instanceof DollValue.Demand demand) return detail(demand.item()) + " ×" + demand.count();
        if (value instanceof DollValue.ItemType item && item.available()) return summary(item) + " · " + item.id();
        return summary(value);
    }

    static String readingTitle(DollGraph.Reading r) {
        return tr("reading", r.round(), r.step(), summary(r.value()), r.cost()) + (r.truncated() ? " · " + tr("truncated") : "");
    }

    void card(DollGraph graph, DollGraph.Node node, boolean readOnly) {
        var d = graph.declaration(node);
        if (readOnly) {
            if (d == null) { stack.push(new Card(graph, node, true)); return; }
            stack.push(new Details(d, graph.actualValue(d.id())));
        } else if (node.kind.equals(DollVariables.READ)) {
            var options = graph.declarations().stream().filter(v -> !v.name().isBlank()).toList();
            stack.push(new Choices(() -> DollGraphEditor.title(node.kind), () -> options.stream().map(v -> v.name() + " · " + type(v.type()) + " · " + (v.local() ? DollGraphEditor.text("scope_local", "组合局部") : DollGraphEditor.text("scope_task", "任务"))).toList(),
                    index -> graph.bind(node, options.get(index).id())));
        } else if (node.kind.equals(DollVariables.DECLARE)) stack.push(new Definition(graph, d));
        else stack.push(new Card(graph, node, false));
    }
    void launch(DollTaskGraph graph, Consumer<String> submit) { stack.push(new Launch(graph, submit)); }
    void rejected(String message) { waiting = false; stack.peek().error = message; }
    private void back() { stack.pop(); hits.clear(); if (stack.isEmpty()) close.run(); }

    private abstract class Panel {
        final Supplier<String> title;
        String error = "", action = "apply";
        int scroll, maxScroll;
        EditBox focused;
        final List<EditBox> edits = new ArrayList<>();
        Panel(Supplier<String> title) { this.title = title; }
        abstract void draw(GuiGraphics g);
        void apply() { back(); }
        void focus(EditBox edit) {
            if (focused != null) focused.setFocused(false);
            focused = edit;
            if (focused != null) focused.setFocused(true);
        }
        void reveal(int top, int height) {
            scroll = Math.max(0, Math.clamp(scroll, top + height - (BOTTOM - TOP), top));
        }
        void tab(int delta) {
            if (edits.isEmpty()) return;
            focus(edits.get(Math.floorMod(edits.indexOf(focused) + delta, edits.size())));
            reveal(focused.getY() - TOP + scroll - 26, 58);
        }
        void submit() {
            error = "";
            try { apply(); }
            catch (IllegalArgumentException invalid) {
                var parts = invalid.getMessage().split(":");
                error = live(parts[0]);
                if (parts.length == 3) error = "#" + parts[2] + " · " + error;
            }
        }
        void extent(int height) { maxScroll = Math.max(0, height - (BOTTOM - TOP)); scroll = Math.min(scroll, maxScroll); }
    }

    private final class Choices extends Panel {
        final Supplier<List<String>> labels;
        final Consumer<Integer> choose;
        Choices(Supplier<String> title, Supplier<List<String>> labels, Consumer<Integer> choose) {
            super(title); this.labels = labels; this.choose = choose; action = "";
        }
        void draw(GuiGraphics g) {
            var options = labels.get(); extent(options.size() * 32);
            if (options.isEmpty()) label(g, tr("first"), LEFT, TOP + 15, 460, MUTED);
            for (int i = 0; i < options.size(); i++) {
                int index = i;
                button(g, options.get(i), LEFT, TOP + i * 32 - scroll, 462, false, () -> {
                    try { choose.accept(index); back(); }
                    catch (IllegalArgumentException e) { error = live(e.getMessage().split(":")[0]); }
                });
            }
        }
    }

    private final class Card extends Panel {
        final DollGraph graph;
        final DollGraph.Node node;
        final boolean readOnly;
        String op, element, cardDimension, compareType;
        boolean useBase, manualCenter;
        final Map<String, Field> fields = new LinkedHashMap<>();
        final Map<String, Boolean> linked = new LinkedHashMap<>();
        final Map<String, String> labels = new LinkedHashMap<>();
        final List<ListRow> listRows = new ArrayList<>();
        private record ListRow(String id, Field field) { }

        Card(DollGraph graph, DollGraph.Node node, boolean readOnly) {
            super(() -> DollGraphEditor.title(node.kind));
            this.graph = graph; this.node = node; this.readOnly = readOnly;
            if (readOnly) action = "";
            manualCenter = node.values.has("center");
            compareType = node.value("type");
            op = node.value("op"); if (op.isEmpty()) op = "add";
            element = node.value("element"); if (element.isEmpty()) element = "number";
            cardDimension = node.value("dimension"); if (cardDimension.isEmpty()) cardDimension = dimension.toString();
            useBase = node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.POSITION)
                    && (node.values.has("base") || graph.connection(node.id, "base") != null);
            rebuild();
        }

        void rebuild() {
            fields.clear(); linked.clear(); labels.clear(); listRows.clear();
            if (node.kind.equals(DollVariables.SET)) {
                labels.put("ref", tr("target")); labels.put("value", tr("new_value"));
                boolean edge = graph.connection(node.id, "value") != null;
                linked.put("value", edge);
                var target = graph.targetDeclaration(node);
                if (!edge && target != null) fields.put("value", new Field(target.type(), parse(target.type(), node.values.get("value"))));
                return;
            }
            if (node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.LIST)) {
                var items = node.values.getAsJsonArray("items");
                if (items != null) for (var raw : items) {
                    var entry = raw.getAsJsonObject();
                    String id = entry.get("id").getAsString();
                    boolean edge = graph.connection(node.id, "item:" + id) != null;
                    linked.put("item:" + id, edge);
                    listRows.add(new ListRow(id, edge || readOnly ? null : new Field(element, parse(element, entry.get("value")))));
                }
                return;
            }
            for (DollGraph.Field field : node.definition().fields()) {
                if (field.config()) continue;
                String key = field.key();
                if (node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.POSITION) && key.equals("base") && !useBase) continue;
                String type = inputType(key);
                boolean edge = graph.connection(node.id, key) != null;
                linked.put(key, edge); labels.put(key, field.label());
                if (!readOnly && !edge) fields.put(key, new Field(type, parse(type, graph.rowValue(node, key))));
            }
        }

        private String inputType(String key) {
            if (node.kind.equals(DollOperations.COMPARE)) return compareType;
            if (hasElement() && key.equals("list")) return "list<" + element + ">";
            if (node.kind.equals(DollOperations.APPEND) && key.equals("value")) return element;
            return graph.inputType(node, key);
        }

        private DollValue parse(String type, com.google.gson.JsonElement raw) {
            if (raw == null || type.isEmpty()) return null;
            try { return DollValue.read(type, raw, true, d -> true); }
            catch (RuntimeException invalid) { return null; }
        }

        private String sourceName(DollGraph.Edge edge) {
            if (edge == null) return "";
            var source = graph.node(edge.from());
            return source == null ? tr("missing_source") : DollGraphEditor.title(source.kind) + " · " + edge.output();
        }

        private String summaryOf(String key, String type) {
            if (node.kind.equals(DollVariables.SET) && key.equals("ref")) {
                var target = graph.targetDeclaration(node);
                return target == null ? tr("choose_var") : target.name() + " · " + type(target.type());
            }
            if (linked.getOrDefault(key, false)) {
                var edge = graph.connection(node.id, key);
                String link = tr("link") + " · " + (edge == null ? "" : sourceName(edge));
                if (node.definition().sensor() || node.definition().paired() || DollOperations.LOGIC.contains(node.kind)) {
                    var backup = parse(type, graph.rowValue(node, key));
                    link += " · " + tr("backup", backup == null && key.equals("center") ? live("sensor_default") : summary(backup));
                }
                return link;
            }
            var raw = graph.rowValue(node, key);
            if (key.equals("center") && raw == null) return live("sensor_default");
            if (raw == null) return tr("unfilled");
            try { return summary(DollValue.read(type, raw, true, d -> true)); }
            catch (RuntimeException invalid) { return tr("unfilled"); }
        }

        void draw(GuiGraphics g) {
            int y = TOP - scroll, total = 0;
            if (node.definition().paired() || DollOperations.LOGIC.contains(node.kind)) {
                label(g, DollGraphEditor.text("subtitle." + node.kind, node.definition().subtitle()), LEFT, y, 462, MUTED);
                y += 24; total += 24;
                if (readOnly && node.definition().paired()) {
                    label(g, graph.decisionLabel(node.id), LEFT, y, 462, PURPLE);
                    y += 24; total += 24;
                }
            }
            if (node.definition().sensor()) {
                for (var line : font.split(Component.literal(live("hint." + node.kind)), 456)) {
                    g.drawString(font, line, LEFT, y, MUTED, false);
                    y += 15; total += 15;
                }
                y += 8; total += 8;
                if (node.id.equals(graph.failedSensor)) {
                    label(g, live(graph.readingStatus), LEFT, y, 462, INK);
                    y += 23; total += 23;
                } else if (graph.omittedSensors.contains(node.id)) {
                    label(g, live("sensor_omitted"), LEFT, y, 462, MUTED);
                    y += 23; total += 23;
                } else if (graph.readings.stream().noneMatch(r -> r.sensor().equals(node.id))) {
                    label(g, live("sensor_pending") + " · " + type(DollSensors.output(node.kind)), LEFT, y, 462, INK);
                    y += 23; total += 23;
                }
                for (var reading : graph.readings) if (reading.sensor().equals(node.id)) {
                    label(g, readingTitle(reading), LEFT, y, 462, INK);
                    y += 22; total += 22;
                    if (reading.value() instanceof DollValue.Sequence sequence) {
                        int i = 0;
                        for (var item : sequence.items()) {
                            label(g, ++i + "   " + detail(item), LEFT + 10, y, 452, MUTED);
                            y += 18; total += 18;
                        }
                    }
                    y += 8; total += 8;
                }
            }
            if (node.kind.equals(DollVariables.SET)) {
                label(g, tr("target"), LEFT, y + 8, 100, MUTED);
                button(g, summaryOf("ref", ""), LEFT + 104, y, 358, false, this::chooseTarget);
                if (graph.declarations().isEmpty()) label(g, tr("first"), LEFT, y + 32, 460, MUTED);
                y += 54; total += 54;
            } else if (node.definition().operation()) {
                if (node.kind.equals(DollOperations.COMPARE)) {
                    label(g, tr("type"), LEFT, y + 8, 100, MUTED);
                    button(g, type(compareType), LEFT + 104, y, 358, false, this::chooseComparisonType);
                    y += 34; total += 34;
                    label(g, tr("operator"), LEFT, y + 8, 100, MUTED);
                    button(g, tr("op." + op), LEFT + 104, y, 358, false, () -> {
                        if (readOnly) return;
                        var options = DollOperations.comparisons(compareType);
                        stack.push(new Choices(() -> tr("operator"), () -> options.stream().map(o -> tr("op." + o)).toList(),
                                index -> op = options.get(index)));
                    });
                    y += 34; total += 34;
                }
                if (node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.ARITHMETIC)) {
                    label(g, tr("operator"), LEFT, y + 8, 100, MUTED);
                    button(g, operatorLabel(), LEFT + 104, y, 358, false, this::chooseOperator);
                    y += 34; total += 34;
                }
                if (node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.POSITION)) {
                    label(g, tr("dimension"), LEFT, y + 8, 100, MUTED);
                    var parsedDimension = ResourceLocation.tryParse(cardDimension);
                    button(g, parsedDimension == null ? "" : DollGraphEditor.dimensionName(parsedDimension), LEFT + 104, y, 358, false, () -> { cardDimension = dimension.toString(); rebuild(); });
                    y += 34; total += 34;
                    if (!useBase && !linked.getOrDefault("base", false)) {
                        button(g, "+ " + tr("use_base"), LEFT, y, 462, false, () -> {
                            useBase = true; rebuild();
                        });
                        y += 34; total += 34;
                    }
                }
                if (hasElement()) {
                    label(g, tr("element"), LEFT, y + 8, 100, MUTED);
                    button(g, type(element), LEFT + 104, y, 358, false, this::chooseElement);
                    y += 34; total += 34;
                }
            }
            if (node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.LIST)) {
                for (int i = 0; i < listRows.size(); i++) {
                    final int index = i;
                    var row = listRows.get(i);
                    int rowTop = y;
                    label(g, (i + 1) + ".", LEFT, rowTop + 8, 24, MUTED);
                    if (linked.getOrDefault("item:" + row.id, false) || readOnly) {
                        label(g, summaryOf("item:" + row.id, element), LEFT + 26, rowTop + 8, 300, PURPLE);
                        if (!readOnly) button(g, tr("remove"), RIGHT - 70, rowTop, 70, false, () -> removeRow(index));
                        y += 34; total += 34;
                    } else {
                        if (i > 0 && !readOnly) button(g, "↑", RIGHT - 70, rowTop, 32, false, () -> moveRow(index, -1));
                        if (i + 1 < listRows.size() && !readOnly) button(g, "↓", RIGHT - 36, rowTop, 32, false, () -> moveRow(index, 1));
                        if (!readOnly) button(g, tr("remove"), LEFT + 390, rowTop, 70, false, () -> removeRow(index));
                        y += 30;
                        if (!readOnly && row.field != null) { row.field.draw(g, y, false); y += fieldHeight(row.field); }
                        total += 30 + (readOnly ? 0 : (row.field == null ? 0 : fieldHeight(row.field)));
                    }
                    if (g != null) g.fill(LEFT, y - 4, RIGHT, y - 3, 0xffe8d8b6);
                }
                if (!readOnly) {
                    button(g, tr("add"), LEFT, y + 4, 180, false, this::addRow);
                    total += 34; y += 34;
                }
                extent(total + 8);
                return;
            }
            for (var entry : labels.entrySet()) {
                String key = entry.getKey();
                if (key.equals("ref")) continue;
                if (node.kind.equals(DollVariables.SET) && key.equals("value") && graph.targetDeclaration(node) == null) continue;
                String label = DollGraphEditor.text("field." + node.kind + "." + key, entry.getValue());
                String type = node.kind.equals(DollVariables.SET) ? targetType() : inputType(key);
                if (node.definition().paired() || DollOperations.LOGIC.contains(node.kind)) label += " · " + type(type);
                if (key.equals("b") && graph.shortCircuits.contains(node.id)) label += " · " + live("skipped");
                if (key.equals("center") && !readOnly && !linked.get(key)) {
                    button(g, manualCenter ? tr("reset_center") : tr("manual_center"), LEFT, y, 462, false,
                            () -> { manualCenter = !manualCenter; focus(null); });
                    y += 34; total += 34;
                    if (!manualCenter) continue;
                }
                label(g, label, LEFT, y, 460, MUTED);
                y += 18;
                boolean connected = linked.getOrDefault(key, false);
                boolean baseOptional = node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.POSITION) && key.equals("base");
                if (connected || readOnly) {
                    label(g, summaryOf(key, type), LEFT + 4, y + 8, 340, INK);
                    if (baseOptional && !readOnly && !connected) button(g, tr("remove"), RIGHT - 70, y, 70, false, () -> { useBase = false; rebuild(); });
                    if (connected && !readOnly && !node.definition().sensor()) button(g, tr("remove"), RIGHT - 70, y, 70, false, () -> {
                        graph.disconnect(node.id, key); rebuild();
                    });
                    y += 34; total += 52;
                } else {
                    var field = fields.get(key);
                    if (field != null) { field.draw(g, y, false); int h = fieldHeight(field); y += h + 8; total += 18 + h + 8; }
                    if (baseOptional) button(g, tr("remove"), RIGHT - 70, y - 30, 70, false, () -> { useBase = false; rebuild(); });
                }
            }
            extent(total + 12);
        }

        private String targetType() {
            var target = graph.targetDeclaration(node);
            return target == null ? "" : target.type();
        }

        private int fieldHeight(Field field) {
            if (field.type.equals("position")) return 34;
            if (field.type.startsWith("item")) return 38;
            return 27;
        }

        private boolean hasElement() {
            return List.of(com.bitsson.gensokyou.ritual.doll.DollOperations.LIST,
                    com.bitsson.gensokyou.ritual.doll.DollOperations.APPEND,
                    com.bitsson.gensokyou.ritual.doll.DollOperations.LENGTH,
                    com.bitsson.gensokyou.ritual.doll.DollOperations.GET).contains(node.kind);
        }

        private String operatorLabel() {
            return switch (op) { case "sub" -> tr("op.sub"); case "mul" -> tr("op.mul"); case "div" -> tr("op.div"); default -> tr("op.add"); };
        }

        private void chooseOperator() {
            var ops = List.of("add", "sub", "mul", "div");
            stack.push(new Choices(() -> tr("operator"), () -> List.of(tr("op.add"), tr("op.sub"), tr("op.mul"), tr("op.div")),
                    index -> op = ops.get(index)));
        }

        private void chooseElement() {
            stack.push(new Choices(() -> tr("element"), () -> DollValue.SCALARS.stream().map(DollVariableDialog::type).toList(),
                    index -> { element = DollValue.SCALARS.get(index); rebuild(); }));
        }

        private void chooseComparisonType() {
            if (readOnly) return;
            if (linked.containsValue(true)) { error = live("variable_linked"); return; }
            var types = new ArrayList<>(DollValue.SCALARS);
            DollValue.SCALARS.forEach(t -> types.add("list<" + t + ">"));
            stack.push(new Choices(() -> tr("type"), () -> types.stream().map(DollVariableDialog::type).toList(), index -> {
                compareType = types.get(index);
                if (!DollOperations.comparisons(compareType).contains(op)) op = "eq";
                rebuild();
            }));
        }

        private void chooseTarget() {
            var options = graph.declarations().stream().filter(d -> !d.name().isBlank()).toList();
            if (options.isEmpty()) { error = tr("first"); return; }
            stack.push(new Choices(() -> tr("target"), () -> options.stream().map(d -> d.name() + " · " + type(d.type()) + " · " + (d.local() ? DollGraphEditor.text("scope_local", "组合局部") : DollGraphEditor.text("scope_task", "任务"))).toList(),
                    index -> { graph.setTarget(node, options.get(index).id()); rebuild(); }));
        }

        private void addRow() {
            var used = new java.util.HashSet<String>();
            for (var row : listRows) used.add(row.id);
            int number = 1;
            while (used.contains("r" + number)) number++;
            listRows.add(new ListRow("r" + number, new Field(element, null)));
            reveal(TOP, 60);
        }

        private void removeRow(int index) {
            var row = listRows.remove(index);
            if (linked.getOrDefault("item:" + row.id, false)) graph.disconnect(node.id, "item:" + row.id);
        }

        private void moveRow(int index, int delta) {
            Collections.swap(listRows, index, index + delta);
        }

        void apply() {
            var values = node.values.deepCopy();
            if (node.kind.equals(DollVariables.SET)) {
                var target = graph.targetDeclaration(node);
                if (target == null) throw new IllegalArgumentException("variable_ref");
                values.addProperty("ref", target.id());
            } else if (node.kind.equals(DollOperations.COMPARE)) {
                values.addProperty("op", op); values.addProperty("type", compareType);
            } else if (node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.ARITHMETIC)) {
                values.addProperty("op", op);
            } else if (hasElement()) {
                values.addProperty("element", element);
            }
            if (node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.POSITION)) values.addProperty("dimension", cardDimension);
            if (node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.LIST)) {
                var previous = new java.util.HashMap<String, com.google.gson.JsonElement>();
                var oldItems = node.values.getAsJsonArray("items");
                if (oldItems != null) for (var raw : oldItems) {
                    var entry = raw.getAsJsonObject();
                    if (entry.has("value")) previous.put(entry.get("id").getAsString(), entry.get("value").deepCopy());
                }
                var items = new JsonArray();
                for (var row : listRows) {
                    var entry = new JsonObject(); entry.addProperty("id", row.id);
                    if (linked.getOrDefault("item:" + row.id, false)) {
                        if (previous.containsKey(row.id)) entry.add("value", previous.get(row.id).deepCopy());
                    } else {
                        if (row.field == null) throw new IllegalArgumentException("variable_empty");
                        entry.add("value", row.field.value().json());
                    }
                    items.add(entry);
                }
                values.add("items", items);
            } else {
                for (var entry : linked.entrySet()) {
                    String key = entry.getKey();
                    if (key.equals("ref")) continue;
                    if (entry.getValue()) continue;
                    if (key.equals("center") && !manualCenter) { values.remove(key); continue; }
                    if (node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.POSITION) && key.equals("base") && !useBase) {
                        values.remove("base"); continue;
                    }
                    var field = fields.get(key);
                    if (field == null) continue;
                    var input = field.value();
                    if (node.kind.equals(DollSensors.CHESTS)) {
                        if (input instanceof DollValue.Position p) p.target();
                        else DollSensors.positive(input, key);
                    }
                    values.add(key, input.json());
                }
                if (node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.POSITION) && !useBase && !linked.getOrDefault("base", false))
                    values.remove("base");
            }
            graph.update(node, values);
            back();
        }
    }

    private final class Definition extends Panel {
        final DollGraph graph;
        final Declaration original;
        final EditBox name;
        boolean parameter;
        Field field;
        Definition(DollGraph graph, Declaration d) {
            super(() -> DollGraphEditor.title(DollVariables.DECLARE));
            this.graph = graph; original = d; name = edit(d.name(), 128); parameter = d.parameter();
            field = new Field(d.type(), d.initial()); focus(name);
        }
        void draw(GuiGraphics g) {
            label(g, tr("name"), LEFT, 134, 245, MUTED); label(g, tr("type"), 520, 134, 185, MUTED);
            input(g, name, LEFT, 151, 255);
            button(g, type(field.type) + "  ▾", 520, 151, 191, false, () -> {
                var types = List.of("position", "number", "string", "item_type", "item", "list<number>", "boolean");
                stack.push(new Choices(() -> tr("type"), () -> types.stream().map(t -> t.startsWith("list") ? tr("sequence") : type(t)).toList(), i -> {
                    var next = types.get(i);
                    if (next.startsWith("list") && field.type.startsWith("list")) return;
                    if (!next.equals(field.type)) {
                        field = new Field(next, next.equals(original.type()) ? original.initial() : null); focus(field.first());
                    }
                }));
            });
            label(g, tr("initial"), LEFT, 207, 460, MUTED);
            field.draw(g, 229, true);
            if (graph.activeSubroutine() != null) button(g, DollGraphEditor.text("scope_local", "组合局部"), LEFT, 322, 260, true, () -> { });
            else button(g, (parameter ? "✓  " : "○  ") + tr("parameter"), LEFT, 322, 260, parameter, () -> parameter = !parameter);
        }
        void apply() {
            if (name.getValue().isBlank()) { focus(name); throw new IllegalArgumentException("variable_name"); }
            graph.define(new Declaration(original.id(), name.getValue(), field.type, parameter, field.value())); back();
        }
    }

    private final class Launch extends Panel {
        final DollTaskGraph graph;
        final Consumer<String> submit;
        final List<Declaration> parameters;
        final List<Field> fields = new ArrayList<>();
        Launch(DollTaskGraph graph, Consumer<String> submit) {
            super(() -> tr("launch", graph.name())); this.graph = graph; this.submit = submit; action = "start";
            parameters = graph.variables().parameters();
            parameters.forEach(d -> fields.add(new Field(d.type(), d.initial())));
            focus(fields.getFirst().first());
        }
        void draw(GuiGraphics g) {
            extent(fields.size() * 99);
            for (int i = 0; i < fields.size(); i++) {
                int index = i, y = TOP + i * 99 - scroll;
                var d = parameters.get(i);
                label(g, d.name() + "  ·  " + type(d.type()), LEFT, y + 8, 345, INK);
                button(g, tr("reset"), RIGHT - 103, y, 103, false, () -> {
                    var reset = new Field(d.type(), d.initial()); fields.set(index, reset); focus(reset.first());
                });
                fields.get(i).draw(g, y + 31, false);
            }
        }
        void apply() {
            var changes = new LinkedHashMap<String, DollValue>();
            for (int i = 0; i < fields.size(); i++) {
                var d = parameters.get(i);
                try {
                    var value = fields.get(i).value();
                    if (!value.equals(d.initial())) changes.put(d.id(), value);
                } catch (IllegalArgumentException e) { reveal(i * 99, 99); error = d.name() + " · " + live(e.getMessage().split(":")[0]); return; }
            }
            var data = DollVariables.encode(changes);
            if (DollTaskGraph.bytes(data) > DollTaskGraph.MAX_BYTES) throw new IllegalArgumentException("input_size");
            try { graph.movement(changes); }
            catch (IllegalArgumentException e) {
                String[] parts = e.getMessage().split(":");
                var node = graph.nodes().stream().filter(n -> n.id().equals(parts[1])).findFirst().orElseThrow();
                var source = graph.variables().target(node, changes).source();
                int index = parameters.indexOf(source);
                if (index >= 0) reveal(index * 99, 99);
                error = (source == null ? node.id() : source.name()) + " · " + live(parts[0]); return;
            }
            submit.accept(data); waiting = true;
        }
    }

    /** Text buffers survive failed validation, child panels, summary refreshes and viewport changes. */
    private final class Field {
        String type;
        final List<EditBox> boxes = new ArrayList<>();
        DollValue.ItemType item;
        DollValue.Sequence sequence;
        DollValue.Bool flag;
        final DollValue.Position position;
        boolean relocate;
        Field(String type, DollValue value) {
            this.type = type;
            position = value instanceof DollValue.Position p ? p : null;
            switch (type) {
                case "boolean" -> flag = (DollValue.Bool) value;
                case "number", "string", "decimal", "integer" -> boxes.add(edit(value == null ? "" : value.json().getAsString(), type.equals("string") ? DollValue.MAX_TEXT : 80));
                case "position" -> {
                    for (String axis : List.of("x", "y", "z")) boxes.add(edit(position == null ? "" : position.json().get(axis).getAsString(), 80));
                }
                case "item_type" -> item = (DollValue.ItemType) value;
                case "item" -> {
                    if (value instanceof DollValue.Demand d) item = d.item();
                    boxes.add(edit(value instanceof DollValue.Demand d ? Integer.toString(d.count()) : "1", 80));
                }
                default -> sequence = value == null ? new DollValue.Sequence(DollValue.element(type), List.of()) : (DollValue.Sequence) value;
            }
        }
        EditBox first() { return boxes.isEmpty() ? null : boxes.getFirst(); }
        void draw(GuiGraphics g, int y, boolean changeType) {
            if (type.equals("boolean")) {
                for (boolean b : List.of(true, false)) {
                    boolean selected = flag != null && flag.value() == b;
                    button(g, (selected ? "✓  " : "○  ") + tr(Boolean.toString(b)), LEFT + (b ? 0 : 236), y, 226,
                            selected, () -> flag = new DollValue.Bool(b));
                }
            } else if (sequence != null) {
                button(g, summary(sequence) + "  ›", LEFT, y, 462, false, () -> stack.push(new ListEditor(this, changeType)));
            } else if (type.equals("position")) {
                for (int i = 0; i < 3; i++) {
                    int x = LEFT + 156 * i;
                    label(g, "XYZ".substring(i, i + 1), x, y + 8, 18, MUTED); input(g, boxes.get(i), x + 18, y, 132);
                }
                if (position != null && !position.dimension().equals(dimension)) {
                    button(g, (relocate ? "✓ " : "") + tr("relocate", position.dimension(), dimension), LEFT, y + 30, 462, relocate, () -> relocate = !relocate);
                }
            } else if (type.startsWith("item")) {
                button(g, item == null ? tr("choose") : summary(item), LEFT, y, boxes.isEmpty() ? 462 : 314, false, () -> stack.push(new Picker(this)));
                if (item != null) {
                    g.renderItem(icon(item), LEFT + 7, y + 4);
                    label(g, item.id().toString(), LEFT, y + 33, 456, MUTED);
                }
                if (!boxes.isEmpty()) { label(g, "×", LEFT + 324, y + 8, 16, INK); input(g, first(), LEFT + 342, y, 120); }
            } else input(g, first(), LEFT, y, 462);
        }
        DollValue.Numeric number(int index) {
            try { return DollValue.number(boxes.get(index).getValue().strip()); }
            catch (IllegalArgumentException error) { stack.peek().focus(boxes.get(index)); throw error; }
        }
        DollValue value() {
            if (type.equals("boolean")) {
                if (flag == null) throw new IllegalArgumentException("variable_empty");
                return flag;
            }
            if (sequence != null) return DollValue.read(type, sequence.json(), true, dim -> true);
            if (type.equals("string")) return new DollValue.Text(first().getValue());
            if (type.equals("number") || type.equals("decimal")) return number(0);
            if (type.equals("integer")) {
                try { return new DollValue.Numeric(java.math.BigDecimal.valueOf(number(0).number().intValueExact())); }
                catch (ArithmeticException error) { stack.peek().focus(first()); throw new IllegalArgumentException("value_number"); }
            }
            if (type.equals("position")) {
                var next = new DollValue.Position(dimension, number(0), number(1), number(2));
                if (position != null && !relocate && position.x().equals(next.x()) && position.y().equals(next.y()) && position.z().equals(next.z())) return position;
                return next;
            }
            if (item == null || !item.available()) throw new IllegalArgumentException("value_item");
            if (type.equals("item_type")) return item;
            try { return new DollValue.Demand(item, number(0).number().intValueExact()); }
            catch (ArithmeticException | IllegalArgumentException error) { stack.peek().focus(first()); throw new IllegalArgumentException("value_count"); }
        }
    }

    private final class ListEditor extends Panel {
        final Field parent;
        final List<DollValue> items;
        final boolean changeType;
        String element;
        ListEditor(Field parent, boolean changeType) {
            super(() -> tr("sequence")); this.parent = parent; this.changeType = changeType;
            items = new ArrayList<>(parent.sequence.items()); element = parent.sequence.element();
        }
        void draw(GuiGraphics g) {
            extent(42 + 32 * (items.size() + 1));
            int top = TOP - scroll;
            button(g, type(element) + (changeType && items.isEmpty() ? "  ▾" : ""), LEFT, top, 208, false, () -> {
                if (changeType && items.isEmpty()) stack.push(new Choices(() -> tr("type"), () -> DollValue.SCALARS.stream().map(DollVariableDialog::type).toList(),
                        i -> element = DollValue.SCALARS.get(i)));
                else if (changeType) error = tr("clear_first");
            });
            label(g, items.size() + " / " + DollValue.MAX_ITEMS, RIGHT - 96, top + 8, 92, MUTED);
            for (int i = 0; i < items.size(); i++) {
                int index = i, y = top + 42 + i * 32;
                if (y + 25 < TOP || y > BOTTOM) continue;
                label(g, (i + 1) + ".", LEFT, y + 8, 28, MUTED);
                button(g, summary(items.get(i)), LEFT + 30, y, 268, false, () -> editItem(index));
                if (i > 0) button(g, "↑", LEFT + 304, y, 31, false, () -> move(index, -1));
                if (i + 1 < items.size()) button(g, "↓", LEFT + 339, y, 31, false, () -> move(index, 1));
                button(g, tr("remove"), RIGHT - 86, y, 86, false, () -> items.remove(index));
            }
            if (items.size() < DollValue.MAX_ITEMS) button(g, tr("add"), LEFT, top + 42 + items.size() * 32, 175, false, () -> editItem(items.size()));
        }
        void move(int index, int delta) { Collections.swap(items, index, index + delta); reveal(42 + (index + delta) * 32, 32); }
        void editItem(int index) {
            stack.push(new Panel(() -> type(element) + "  #" + (index + 1)) {
                final Field field = new Field(element, index == items.size() ? null : items.get(index));
                { focus(field.first()); }
                void draw(GuiGraphics g) { field.draw(g, 202, false); }
                void apply() {
                    var item = field.value();
                    if (index == items.size()) items.add(item); else items.set(index, item);
                    ListEditor.this.reveal(42 + index * 32, 32); back();
                }
            });
        }
        void apply() {
            var result = new DollValue.Sequence(element, items);
            try { DollValue.read(result.type(), result.json(), true, dim -> true); }
            catch (IllegalArgumentException invalid) {
                String[] parts = invalid.getMessage().split(":"); int index = Integer.parseInt(parts[1]);
                reveal(42 + (index - 1) * 32, 32); error = "#" + index + " · " + live(parts[0]); return;
            }
            parent.sequence = result; parent.type = result.type(); back();
        }
    }

    private record Choice(DollValue.ItemType item, ItemStack icon, String label) { }
    private final class Picker extends Panel {
        final Field parent;
        final EditBox search = edit("", 128);
        final List<Choice> all = new ArrayList<>();
        List<Choice> matches = List.of();
        DollValue.ItemType selected;
        boolean inventory;
        String language;
        Picker(Field parent) {
            super(() -> tr("choose")); this.parent = parent; selected = parent.item;
            search.setResponder(s -> filter()); focus(search); loadItems();
        }
        void loadItems() {
            language = Minecraft.getInstance().getLanguageManager().getSelected();
            all.clear();
            for (var id : BuiltInRegistries.ITEM.keySet()) {
                var item = new DollValue.ItemType(id); var icon = icon(item);
                if (!icon.isEmpty()) all.add(new Choice(item, icon, icon.getHoverName().getString() + " · " + id));
            }
            int row = scroll; filter(); scroll = row;
        }
        void filter() {
            String query = search.getValue().strip().toLowerCase(Locale.ROOT);
            var player = Minecraft.getInstance().player;
            matches = all.stream().filter(c -> !inventory || player != null && player.getInventory().items.stream().anyMatch(s -> s.is(c.icon.getItem())))
                    .filter(c -> c.label.toLowerCase(Locale.ROOT).contains(query))
                    .sorted(java.util.Comparator.comparing(c -> !c.item.id().toString().equals(query))).toList();
            scroll = 0;
        }
        void draw(GuiGraphics g) {
            if (!language.equals(Minecraft.getInstance().getLanguageManager().getSelected())) loadItems();
            input(g, search, LEFT, TOP, 247);
            if (search.getValue().isEmpty()) label(g, tr("search"), LEFT + 10, TOP + 8, 221, MUTED);
            button(g, tr("all"), 504, TOP, 99, !inventory, () -> { inventory = false; filter(); });
            button(g, tr("bag"), 611, TOP, 100, inventory, () -> { inventory = true; filter(); });
            maxScroll = Math.max(0, (matches.size() + 13) / 14 - 7);
            scroll = Math.min(scroll, maxScroll);
            if (matches.isEmpty()) label(g, tr("none"), LEFT, 171, 460, MUTED);
            for (int i = 0; i < 98 && scroll * 14 + i < matches.size(); i++) {
                var choice = matches.get(scroll * 14 + i);
                int x = LEFT + i % 14 * 33, y = 152 + i / 14 * 31;
                if (button(g, "", x, y, 29, choice.item.equals(selected), () -> selected = choice.item)) tip = choice.label;
                g.renderItem(choice.icon, x + 6, y + 4);
            }
            if (selected != null) {
                g.renderItem(icon(selected), LEFT + 2, 381); label(g, detail(selected), LEFT + 26, 385, 432, PURPLE);
            }
        }
        void tab(int delta) { focus(search); }
        void apply() {
            if (selected == null || !selected.available()) throw new IllegalArgumentException("value_item");
            parent.item = selected; back();
        }
    }

    private final class Details extends Panel {
        final List<FormattedCharSequence> lines = new ArrayList<>();
        Details(Declaration d, DollValue actual) {
            super(() -> d.name() + " · " + type(d.type())); action = "";
            append(tr("actual"), actual);
            if (!actual.equals(d.initial())) append(tr("initial"), d.initial());
        }
        void append(String title, DollValue value) {
            lines.addAll(font.split(Component.literal(title + "    " + detail(value)), 449));
            if (value instanceof DollValue.Sequence list) for (int i = 0; i < list.items().size(); i++)
                lines.addAll(font.split(Component.literal((i + 1) + ".   " + detail(list.items().get(i))), 449));
            lines.add(FormattedCharSequence.EMPTY);
        }
        void draw(GuiGraphics g) {
            extent(lines.size() * 19);
            for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), LEFT, TOP + 6 + i * 19 - scroll, INK, false);
        }
    }

    private EditBox edit(String value, int max) {
        var edit = new EditBox(font, 0, 0, 98, 12, Component.empty());
        edit.setBordered(false); edit.setTextShadow(false); edit.setTextColor(INK); edit.setMaxLength(max); edit.setValue(value);
        return edit;
    }
    private void input(GuiGraphics g, EditBox edit, int x, int y, int width) {
        var panel = stack.peek(); panel.edits.add(edit);
        edit.setX(x + 8); edit.setY(y + 8); edit.setWidth(width - 16);
        g.fill(x, y, x + width, y + 25, 0xfffffcf5);
        g.renderOutline(x, y, width, 25, edit.isFocused() ? PURPLE : GOLD);
        edit.render(g, mx, my, 0);
        hits.add(new Hit(x, y, width, 25, () -> { panel.focus(edit); edit.mouseClicked(Math.clamp(mx, x + 8, x + width - 9), y + 10, 0); }));
    }
    private void label(GuiGraphics g, String text, int x, int y, int width, int color) {
        g.drawString(font, font.plainSubstrByWidth(text, width), x, y, color, false);
    }
    private boolean button(GuiGraphics g, String text, int x, int y, int w, boolean primary, Runnable click) {
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + 25;
        g.fill(x, y, x + w, y + 25, primary ? hover ? 0xff9967a0 : PURPLE : hover ? 0xffffe6b9 : 0xfffff4da);
        g.renderOutline(x, y, w, 25, primary ? 0xff663366 : GOLD);
        label(g, text, x + Math.max(5, (w - font.width(text)) / 2), y + 8, w - 10, primary ? 0xfffffbec : INK);
        hits.add(new Hit(x, y, w, 25, click));
        if (hover && font.width(text) > w - 10) tip = text;
        return hover;
    }
    void render(GuiGraphics g, int mouseX, int mouseY) {
        this.mx = mouseX; this.my = mouseY; hits.clear(); tip = "";
        Panel panel = stack.peek(); panel.edits.clear();
        g.pose().pushPose(); g.pose().translate(0, 0, 450);
        g.fill(0, 0, 960, 540, 0x99322535); g.fill(224, 57, 736, 489, 0xfffff9ea);
        g.renderOutline(224, 57, 512, 432, GOLD); g.renderOutline(229, 62, 502, 422, 0xffe8ce9d);
        g.pose().pushPose(); g.pose().translate(LEFT, 78, 0); g.pose().scale(1.3f, 1.3f, 1); label(g, panel.title.get(), 0, 0, 349, PURPLE); g.pose().popPose();
        g.fill(LEFT, 99, RIGHT, 100, GOLD); g.enableScissor(LEFT - 1, TOP, RIGHT + 1, BOTTOM);
        panel.draw(g); g.disableScissor();
        hits.removeIf(hit -> hit.y + hit.h <= TOP || hit.y >= BOTTOM);
        if (my < TOP || my >= BOTTOM) tip = "";
        if (panel.maxScroll > 0) {
            int y = TOP + (BOTTOM - TOP - 32) * panel.scroll / panel.maxScroll; g.fill(716, y, 719, y + 32, GOLD);
        }
        g.fill(LEFT, 423, RIGHT, 424, GOLD);
        label(g, panel.error, LEFT, 429, 462, 0xffae3425);
        if (panel instanceof Launch launch) label(g, tr("cost", launch.graph.workCards(), launch.graph.price()), LEFT, 454, 245, MUTED);
        button(g, tr(panel.action.isEmpty() ? "back" : "cancel"), panel.action.isEmpty() ? 612 : 501, 446, 99, false, this::back);
        if (!panel.action.isEmpty()) button(g, waiting ? live("loading") : tr(panel.action), 612, 446, 99, true, panel::submit);
        if (!tip.isBlank()) {
            int w = Math.min(450, font.width(tip) + 12), x = Math.clamp(mx, 4, 956 - w);
            g.pose().translate(0, 0, 180); g.fill(x, my - 24, x + w, my - 5, 0xff392938); label(g, tip, x + 6, my - 19, w - 10, 0xfffff8df);
        }
        g.pose().popPose();
    }
    void click(double x, double y) {
        if (waiting) return;
        mx = (int) x; my = (int) y;
        for (var hit : hits) if ((hit.y >= BOTTOM || y >= TOP && y < BOTTOM) && x >= hit.x && x < hit.x + hit.w && y >= hit.y && y < hit.y + hit.h) {
            var before = stack.peek(); before.error = ""; hit.click.run();
            if (before != stack.peek()) hits.clear(); return;
        }
    }
    void scroll(double delta) {
        var p = stack.peek(); p.scroll = Math.clamp(p.scroll - (int) Math.signum(delta) * (p instanceof Picker ? 1 : 32), 0, p.maxScroll);
    }
    void key(int key, int scan, int mods) {
        if (waiting) return;
        var panel = stack.peek();
        if (key == GLFW.GLFW_KEY_ESCAPE) back();
        else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) panel.submit();
        else if (key == GLFW.GLFW_KEY_TAB) panel.tab((mods & GLFW.GLFW_MOD_SHIFT) != 0 ? -1 : 1);
        else if (panel.focused != null) panel.focused.keyPressed(key, scan, mods);
    }
    void character(char c, int mods) {
        var panel = stack.peek(); if (!waiting && panel.focused != null) panel.focused.charTyped(c, mods);
    }
}
