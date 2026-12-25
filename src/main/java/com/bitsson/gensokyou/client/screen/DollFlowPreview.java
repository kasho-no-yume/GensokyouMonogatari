package com.bitsson.gensokyou.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import com.bitsson.gensokyou.ritual.doll.DollValue;
import com.bitsson.gensokyou.ritual.doll.DollTaskGraph;
import com.bitsson.gensokyou.ritual.doll.DollOperations;
import com.bitsson.gensokyou.ritual.doll.DollVariables;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** One definition snapshot and a private camera. The task list stays mounted underneath. */
final class DollFlowPreview {
    private static final int X = 112, Y = 16, HEADER = 32;
    private static final int W = DollTerminalViewport.WIDTH - 2 * X, H = DollTerminalViewport.HEIGHT - 2 * Y;
    private final DollTerminalTasks.Task task;
    private final DollGraph graph;
    private final DollTaskGraph document;
    private final List<String> order;
    private record Path(String type, List<DollGraph.Point> points) { }
    private final List<Path> paths = new ArrayList<>();
    private final double minZoom;
    private double zoom, cameraX, cameraY;
    private int dragButton = -1;

    DollFlowPreview(DollTerminalTasks.Task task, String source) {
        this.task = task;
        graph = DollGraph.read(source);
        document = graph.document();
        order = graph.steps();
        double left = Double.POSITIVE_INFINITY, top = left, right = -left, bottom = right;
        for (var node : graph.nodes) {
            left = Math.min(left, node.x); top = Math.min(top, node.y);
            right = Math.max(right, node.x + node.definition().width() + 12);
            bottom = Math.max(bottom, node.y + DollGraph.height(node));
        }
        for (var edge : graph.edges) {
            var from = graph.port(edge.from(), edge.output(), true);
            var to = graph.port(edge.to(), edge.input(), false);
            if (from == null || to == null) continue;
            var path = DollGraphEditor.route(graph, from, to);
            paths.add(new Path(edge.type(), path));
            for (var point : path) {
                left = Math.min(left, point.x()); right = Math.max(right, point.x());
                top = Math.min(top, point.y()); bottom = Math.max(bottom, point.y());
            }
        }
        zoom = Math.min(1.4, Math.min((W - 36) / (right - left), (H - HEADER - 36) / (bottom - top)));
        minZoom = Math.min(.12, zoom);
        cameraX = X + (W - (right + left) * zoom) / 2;
        cameraY = Y + HEADER + (H - HEADER - (bottom + top) * zoom) / 2;
    }

    boolean current(DollTerminalTasks tasks) {
        return task.sameDefinition(tasks.find(task.id()));
    }

    private static String coordinate(DollGraph graph, DollGraph.Node node) {
        var target = graph.targetAtStep(node);
        if (target != null) return target.coordinates();
        if (graph.pending(node)) return DollVariableDialog.live("sensor_pending");
        return DollVariableDialog.coordinate(graph.target(node));
    }

    private static boolean inside(double x, double y) {
        return x >= X + 5 && x < X + W - 5 && y >= Y + HEADER + 5 && y < Y + H - 5;
    }
    void press(double x, double y, int button) {
        if ((button == 0 || button == 2) && inside(x, y)) dragButton = button;
    }
    void drag(int button, double dx, double dy) {
        if (button == dragButton) { cameraX += dx; cameraY += dy; }
    }
    void release(int button) { if (button == dragButton) dragButton = -1; }
    void scroll(double x, double y, double delta) {
        if (!inside(x, y)) return;
        double next = Math.clamp(zoom * Math.exp(delta * .12), minZoom, 2.5);
        cameraX = x - (x - cameraX) * next / zoom;
        cameraY = y - (y - cameraY) * next / zoom;
        zoom = next;
    }

    /** Preserve legible branch names at fit-to-canvas zoom. Full parameter rows return on zoom-in. */
    private void overview(GuiGraphics g, Font font, DollTerminalArt art, DollGraph.Node node, int w, int h) {
        var def = node.definition();
        int x = (int) node.x, y = (int) node.y;
        if (def.endpoint()) art.draw(g, node.kind, x, y, w, h);
        else art.sliced(g, def.value() ? "card-value" : "card-action-rim", x, y, w, h);
        String caption = DollGraphEditor.title(node.kind);
        String sub = "";
        if (def.variable() || node.kind.equals(DollVariables.SET)) {
            var d = def.variable() ? graph.declaration(node) : graph.targetDeclaration(node);
            if (d != null) sub = d.name();
        } else if (node.kind.equals(DollOperations.COMPARE)) sub = DollVariableDialog.tr("op." + node.value("op"));
        if (def.paired()) {
            boolean test = document.condition(node.id);
            for (int i = 0; i < 2; i++) {
                String side = DollGraphEditor.branchLabel(i == 0 ? "yes" : "no");
                int middle = x + (i == 0 ? 66 : 155);
                if (test) center(g, font, Integer.toString(document.program().sidePrice(node.id, i == 0)),
                        middle, y + 87, 80, 0xff654325);
                center(g, font, side, middle, y + (test ? h - 40 : 32), 84, 0xff754983);
            }
            center(g, font, caption, x + w / 2, y + (test ? 54 : 67), w - 42, 0xff654325);
        } else {
            center(g, font, caption, x + w / 2, y + h / 2 - (sub.isEmpty() ? 0 : 16), w - 38, 0xff654325);
            if (!sub.isEmpty()) center(g, font, sub, x + w / 2, y + h / 2 + 17, w - 44, 0xff754983);
        }
    }

    private void center(GuiGraphics g, Font font, String text, int x, int y, int room, int ink) {
        float scale = (float) Math.min(2.6, .92 / zoom);
        if (font.width(text) * scale > room) text = font.plainSubstrByWidth(text, (int)(room / scale) - font.width("…")) + "…";
        g.pose().pushPose(); g.pose().translate(x, y, 0); g.pose().scale(scale, scale, 1);
        g.drawString(font, text, -font.width(text) / 2, -font.lineHeight / 2, ink, false);
        g.pose().popPose();
    }

    private void header(GuiGraphics g, Font font) {
        int x = X + 14, y = Y + 5;
        g.fillGradient(X + 5, y, X + W - 5, y + HEADER, 0xff53394a, 0xff38283a);
        g.fill(X + 5, y + HEADER - 1, X + W - 5, y + HEADER, 0xffd5b278);
        String mode = DollGraphEditor.liveText("view");
        g.drawString(font, mode, x, y + 12, 0xffffdca1, false);
        x += font.width(mode) + 10;
        g.fill(x, y + 9, x + 1, y + 22, 0xff987565);
        x += 10;
        String controls = Math.round(zoom * 100) + "%   ·   "
                + DollGraphEditor.text("preview_controls", "拖动平移  ·  滚轮缩放  ·  Esc 返回");
        int right = X + W - 16 - font.width(controls);
        g.drawString(font, controls, right, y + 12, 0xfff5e5ce, false);
        if (document != null && document.conditional()) {
            String estimate = DollGraphEditor.liveText("max_steps", document.workCards()) + " · "
                    + DollGraphEditor.liveText("estimate", document.price());
            right -= font.width(estimate) + 18;
            g.drawString(font, estimate, right, y + 12, 0xffffdca1, false);
        }
        String title = task.name();
        int available = Math.max(0, (int) ((right - x - 16) / 1.3f));
        if (font.width(title) > available) title = font.plainSubstrByWidth(title, Math.max(0, available - font.width("…"))) + "…";
        g.pose().pushPose();
        g.pose().translate(x, y + 10, 0);
        g.pose().scale(1.3f, 1.3f, 1);
        g.drawString(font, title, 0, 0, 0xfffff9e9, false);
        g.pose().popPose();
    }

    void render(GuiGraphics g, Font font, DollTerminalArt art) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0xa0312230);
        g.fill(X + 3, Y + 4, X + W + 3, Y + H + 4, 0x70362a25);
        g.fill(X, Y, X + W, Y + H, 0xfffffaf0);
        art.draw(g, "canvas-paper", X, Y + HEADER, W, H - HEADER);
        g.renderOutline(X, Y, W, H, 0xffc7a465);
        g.renderOutline(X + 4, Y + 4, W - 8, H - 8, 0xffdfc797);
        header(g, font);
        g.enableScissor(X + 5, Y + HEADER + 5, X + W - 5, Y + H - 5);
        g.pose().translate(cameraX, cameraY, 0);
        g.pose().scale((float) zoom, (float) zoom, 1);
        for (var path : paths) DollGraphEditor.paintWire(g, path.points, path.type, zoom, false, false);
        for (var node : graph.nodes) {
            var def = node.definition();
            int x = (int) node.x, y = (int) node.y, w = (int) def.width(), h = (int) DollGraph.height(node);
            String name = DollGraphEditor.title(node.kind);
            if (zoom < .72 && document != null && document.conditional()) {
                overview(g, font, art, node, w, h);
            } else if (def.endpoint()) {
                art.draw(g, node.kind, x, y, w, h);
                g.drawString(font, name, x + (w - font.width(name)) / 2 - 3, y + h / 2 - 7, 0xff654325, false);
            } else if (def.variable()) {
                art.sliced(g, "card-value", x, y, w, h);
                var d = graph.declaration(node);
                if (d != null) {
                    g.drawString(font, name, x + 32, y + 22, 0xff654325, false);
                    g.drawString(font, font.plainSubstrByWidth(d.name() + " · " + DollVariableDialog.type(d.type()), w - 48), x + 24, y + 49, 0xff654325, false);
                    g.drawString(font, font.plainSubstrByWidth(DollVariableDialog.summary(d.initial()), w - 48), x + 24, y + 75, 0xff754983, false);
                }
            } else if (def.paired()) {
                art.sliced(g, "card-action-rim", x, y, w, h);
                boolean test = !def.branches().isEmpty();
                g.drawString(font, name, x + 26, y + (test ? 29 : 52), 0xff654325, false);
                if (test) {
                    var p = document.program();
                    var input = graph.connection(node.id, "test");
                    var value = input == null ? DollVariableDialog.tr(node.value("test")) : DollGraphEditor.title(graph.node(input.from()).kind);
                    g.drawString(font, value, x + 26, y + 58, 0xff754983, false);
                    g.drawString(font, DollGraphEditor.liveText("side_cost", p.sidePrice(node.id, true), p.sidePrice(node.id, false)), x + 26, y + 94, 0xff654325, false);
                }
                for (int i = 0; i < 2; i++) g.drawString(font, DollGraphEditor.branchLabel(i == 0 ? "yes" : "no") + " ↓",
                        x + 55 + i * 77, y + (test ? h - 36 : 23), 0xff654325, false);
            } else if (def.value() || node.kind.equals(DollVariables.SET)) {
                art.sliced(g, def.value() ? "card-value" : "card-action-rim", x, y, w, h);
                g.drawString(font, name, x + 22, y + 22, 0xff654325, false);
                var rows = graph.rows(node);
                for (int i = 0; i < rows.size(); i++) {
                    var row = rows.get(i);
                    int top = (int) DollGraph.rowY(node, i);
                    String value;
                    if (row.key().equals("ref")) {
                        var target = graph.targetDeclaration(node);
                        value = target == null ? DollVariableDialog.tr("variable_ref") : target.name() + " · " + DollVariableDialog.type(target.type());
                    } else if (graph.connection(node.id, row.key()) != null) value = DollVariableDialog.tr("link");
                    else if (row.key().equals("center") && !node.values.has("center")) value = DollVariableDialog.live("sensor_default");
                    else {
                        var raw = graph.rowValue(node, row.key());
                        try { value = raw == null ? DollVariableDialog.tr("unfilled") : DollVariableDialog.summary(DollValue.read(row.type(), raw, true, d -> true)); }
                        catch (RuntimeException invalid) { value = DollVariableDialog.tr("unfilled"); }
                    }
                    g.drawString(font, font.plainSubstrByWidth(DollGraphEditor.rowLabel(node, row) + " " + value, w - 44), x + 22, top + 8, 0xff654325, false);
                }
                if (def.sensor()) g.drawString(font, DollVariableDialog.live("sensor_pending") + " · " + DollVariableDialog.type(graph.outputType(node, "value")),
                        x + 22, (int) DollGraph.outputY(node, 0) - 4, 0xff754983, false);
            } else {
                art.sliced(g, "card-action-rim", x, y, w, h);
                int step = order.indexOf(node.id) + 1;
                if (step > 0 && (document == null || !document.conditional())) name = String.format(Locale.ROOT, "%02d  %s", step, name);
                String value = node.kind.equals("move") && !task.legacy() ? DollFlowPreview.coordinate(graph, node) : node.value("target");
                if (graph.connection(node.id, "target") != null) value = DollVariableDialog.tr("link") + " · " + value;
                int mid = y + h / 2 - font.lineHeight / 2;
                g.drawString(font, name, x + (w - font.width(name)) / 2, value.isEmpty() ? mid : mid - 13, 0xff654325, false);
                g.drawString(font, value, x + (w - font.width(value)) / 2, mid + 11, 0xff80613d, false);
            }
            for (var port : graph.ports(node)) if (!port.type().equals("flow")) {
                int tip = (int) port.x();
                DollGraphEditor.arrow(g, tip - (port.output() ? 30 : 41), tip, (int) port.y(), 2,
                        port.output(), port.output() ? 0xffbe4725 : 0xff116e94);
            }
        }
        g.disableScissor();
        g.pose().popPose();
    }
}
