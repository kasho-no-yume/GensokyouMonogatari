package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.client.screen.DollEditorScreen;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Opt-in, world-free preview: capture both clean pages before exercising their actual controls. */
@EventBusSubscriber(modid = "gensokyou", value = Dist.CLIENT)
public final class DollEditorPreview {
    private enum Stage { OPEN, FIRST_CAPTURE, SECOND_PAGE, SECOND_CAPTURE, INPUTS, DONE }
    private static Stage stage = Stage.OPEN;
    private static CompletableFuture<Void> languageReload;
    private static final List<String> captures = new ArrayList<>();
    private static final List<String> failures = new ArrayList<>();
    private static final List<String> checks = new ArrayList<>();
    private static final List<String> taskActions = new ArrayList<>();
    private record InputCheck(String name, Check action) { }
    private static final List<InputCheck> inputChecks = new ArrayList<>();
    private static int inputIndex;
    private static int age;
    private static int submissions;
    private static boolean capturePending;

    private DollEditorPreview() { }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("gensokyou.dollEditorPreview") || stage == Stage.DONE) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.getOverlay() != null || capturePending) return;
        try {
            switch (stage) {
                case OPEN -> open(mc);
                case FIRST_CAPTURE -> {
                    if (++age >= 30) capture(mc, firstPage(), Stage.SECOND_PAGE);
                }
                case SECOND_PAGE -> {
                    check("切换第二页", () -> selectPage(requireScreen(mc), secondPage()));
                    stage = Stage.SECOND_CAPTURE;
                    age = 0;
                }
                case SECOND_CAPTURE -> {
                    if (++age >= 20) capture(mc, secondPage(), Stage.INPUTS);
                }
                case INPUTS -> {
                    if (++age < 5) return;
                    if (Boolean.parseBoolean(System.getProperty("gensokyou.dollEditorPreviewInputs", "true"))) {
                        if (!acceptInputStep(mc)) return;
                    }
                    require(submissions == 0, "业务提交回调被调用 " + submissions + " 次");
                    require(captures.size() == 2, "两页 PNG 尚未保存");
                    finish(mc);
                }
                case DONE -> { }
            }
        } catch (Throwable error) {
            failures.add(stage + ": " + error);
            error.printStackTrace();
            finish(mc);
        }
    }

    private static void open(Minecraft mc) throws Exception {
        if (mc.screen == null) return;
        if (languageReload == null && !"zh_cn".equals(mc.getLanguageManager().getSelected())) {
            mc.options.languageCode = "zh_cn";
            mc.getLanguageManager().setSelected("zh_cn");
            languageReload = mc.reloadResourcePacks();
            return;
        }
        if (languageReload != null) {
            if (!languageReload.isDone()) return;
            languageReload.join();
        }
        mc.options.guiScale().set(Integer.getInteger("gensokyou.dollEditorPreviewGuiScale", 1));
        mc.resizeDisplay();
        Files.deleteIfExists(mc.gameDirectory.toPath().resolve("doll-editor-preview-pass.txt"));
        Files.deleteIfExists(mc.gameDirectory.toPath().resolve("doll-editor-preview-fail.txt"));
        var screen = new DollEditorScreen(BlockPos.ZERO, 2, "{}",
                (program, dispatch) -> submissions++, true);
        screen.previewSetDollCount(Integer.getInteger("gensokyou.dollEditorPreviewDolls", 16));
        if (firstPage().equals("tasks")) screen.previewSelectTasks();
        mc.setScreen(screen);
        check("首屏页签", () -> selectPage(screen, firstPage()));
        System.out.printf("[DollEditorPreview] language=%s framebuffer=%dx%d guiScale=%d logical=%dx%d%n",
                mc.getLanguageManager().getSelected(), mc.getWindow().getWidth(), mc.getWindow().getHeight(),
                mc.options.guiScale().get(), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        stage = Stage.FIRST_CAPTURE;
        age = 0;
    }

    private static String firstPage() {
        return "tasks".equalsIgnoreCase(System.getProperty("gensokyou.dollEditorPreviewPage", "editor"))
                ? "tasks" : "editor";
    }

    private static String secondPage() { return "editor".equals(firstPage()) ? "tasks" : "editor"; }

    private static String screenshotName(Minecraft mc, String page) {
        String suffix = mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight() + ".png";
        String property = "gensokyou.dollEditorPreview" + (page.equals("editor") ? "Editor" : "Tasks") + "Screenshot";
        return System.getProperty(property, "doll-terminal-" + page + "-" + suffix);
    }

    private static void capture(Minecraft mc, String page, Stage next) throws IOException {
        String name = screenshotName(mc, page);
        Path file = mc.gameDirectory.toPath().resolve(Screenshot.SCREENSHOT_DIR).resolve(name);
        Files.deleteIfExists(file);
        capturePending = true;
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), result -> mc.execute(() -> {
            check("保存 " + page + " PNG", () -> {
                try (var stream = Files.newInputStream(file)) {
                    byte[] header = stream.readNBytes(24);
                    require(header.length == 24, "PNG 文件不完整: " + file);
                    var png = ByteBuffer.wrap(header);
                    require(png.getLong(0) == 0x89504e470d0a1a0aL && png.getInt(12) == 0x49484452,
                            "截图文件不是 PNG: " + file);
                    int width = png.getInt(16), height = png.getInt(20);
                    require(width == mc.getWindow().getWidth() && height == mc.getWindow().getHeight(),
                            "截图尺寸与帧缓冲不一致: " + width + "x" + height);
                    captures.add(page + "=" + file.toAbsolutePath() + " (" + width + "x" + height + ")");
                    System.out.println("[DollEditorPreview] saved " + captures.getLast());
                }
            });
            capturePending = false;
            stage = next;
            age = 0;
        }));
    }

    private static boolean acceptInputStep(Minecraft mc) {
        if (inputChecks.isEmpty()) prepareInputChecks(mc);
        InputCheck input = inputChecks.get(inputIndex++);
        check(input.name(), input.action());
        age = 0;
        return inputIndex == inputChecks.size();
    }

    private static void prepareInputChecks(Minecraft mc) {
        inputChecks.add(new InputCheck("操形页签", () -> selectPage(requireScreen(mc), "editor")));
        inputChecks.add(new InputCheck("图卡分类与中文搜索", () -> {
            var screen = requireScreen(mc);
            if (!screen.previewGraphView().controls().containsKey(graphText("flows"))) {
                require(clickLabel(screen, "open_library", "open_library_compact"), "卡片库入口未接收点击");
            }
            clickGraph(screen, "flows");
            enterGraphSearch(screen, "整数");
            require(screen.previewVisibleCardCount() == 1, "流程搜索未筛出整数卡片");
            enterGraphSearch(screen, "");
            clickGraph(screen, "actions");
            enterGraphSearch(screen, "等待");
            require(screen.previewVisibleCardCount() == 1, "行为搜索未筛出等待卡片");
        }));
        var dimensions = mc.getWindow();
        GraphProbe graph = new GraphProbe(mc);
        boolean mainSize = dimensions.getWidth() >= 900 && dimensions.getHeight() >= 520;
        if (mainSize) {
            inputChecks.add(new InputCheck("从库点击加卡", graph::addCard));
            inputChecks.add(new InputCheck("撤销加卡", graph::undoAdd));
            inputChecks.add(new InputCheck("幕帘拦截拖放，幕内接收卡片", graph::dropBesideCurtain));
            inputChecks.add(new InputCheck("问题列表与卡片同屏定位", graph::locateIssue));
            inputChecks.add(new InputCheck("收起检查并恢复画布", graph::restoreCanvas));
            inputChecks.add(new InputCheck("拖动已接线卡片", graph::dragCard));
            inputChecks.add(new InputCheck("拖动后保留连线与锚点", graph::checkDraggedWires));
            inputChecks.add(new InputCheck("画布滚轮缩放", graph::zoom));
            inputChecks.add(new InputCheck("缩放后连线锚点与全览", graph::checkZoomedWires));
            inputChecks.add(new InputCheck("拖动端口接线", graph::connect));
            inputChecks.add(new InputCheck("新接线已渲染", graph::checkConnectedWire));
            inputChecks.add(new InputCheck("撤销接线", graph::undoConnection));
            inputChecks.add(new InputCheck("撤销后连线已渲染", () -> assertWireAnchors(requireScreen(mc))));
        }
        inputChecks.add(new InputCheck("任务页签", () -> selectPage(requireScreen(mc), "tasks")));
        inputChecks.add(new InputCheck("首屏第六行任务可选", () -> {
            var screen = requireScreen(mc);
            int previous = screen.previewSelectedTask();
            require(screen.previewClickTaskRow(5) && screen.previewSelectedTask() != previous,
                    "第六行未显示或行命中区域错误");
        }));
        inputChecks.add(new InputCheck("空搜索", () -> requireScreen(mc).previewSearchTasks("__no_such_task__")));
        inputChecks.add(new InputCheck("空结果清空详情", () -> {
            var screen = requireScreen(mc);
            require(screen.previewVisibleTaskCount() == 0 && screen.previewSelectedTask() == -1,
                    "空列表仍选中旧任务");
            screen.previewSearchTasks("");
        }));
        inputChecks.add(new InputCheck("任务中文搜索输入", () -> {
            var screen = requireScreen(mc);
            EditBox search = searchField(screen, "search_tasks");
            require(search != null, "任务搜索输入框不可用");
            String before = search.getValue();
            enterText(screen, search, "东炉");
            enterText(screen, search, before);
        }));
        inputChecks.add(new InputCheck("任务筛选输入", () -> {
            var screen = requireScreen(mc);
            selectTaskFilter(screen, "running");
            selectTaskFilter(screen, "all");
        }));
        if (mainSize) {
            inputChecks.add(new InputCheck("从图设置创建本地任务", graph::createTask));
            inputChecks.add(new InputCheck("启动新建任务", graph::startTask));
            inputChecks.add(new InputCheck("暂停新建任务", graph::pauseTask));
        }
        inputChecks.add(new InputCheck("返回首屏", () -> selectPage(requireScreen(mc), firstPage())));
        inputChecks.add(new InputCheck("业务提交次数", () -> require(submissions == 0, "界面输入触发了业务提交")));
    }

    private static void selectPage(DollEditorScreen screen, String page) {
        require(clickLabel(screen, "tab." + page), page + " 页签未接收点击");
    }

    private static void selectTaskFilter(DollEditorScreen screen, String filter) {
        String key = "filter." + filter;
        if (findLabel(screen, key) == null) clickLabel(screen, "open_directory", "open_directory_compact");
        require(clickLabel(screen, key), filter + " 筛选未接收点击");
    }

    private static final class GraphProbe {
        private final Minecraft mc;
        private JsonObject beforeAdd, beforeDrag, beforeWire;
        private DollEditorScreen.PreviewGraphView beforeDragView;
        private String dragged, newWire, taskSource;
        private int created = -1;

        private GraphProbe(Minecraft mc) { this.mc = mc; }

        private void addCard() {
            var screen = requireScreen(mc);
            beforeAdd = graph(screen);
            clickGraph(screen, "node.wait");
            JsonObject after = graph(screen);
            require(after.getAsJsonArray("nodes").size() == beforeAdd.getAsJsonArray("nodes").size() + 1,
                    "从库点击没有增加卡片");
            require(after.getAsJsonArray("edges").equals(beforeAdd.getAsJsonArray("edges")), "加卡改动了已有连线");
            require(after.getAsJsonArray("nodes").asList().stream().map(value -> value.getAsJsonObject())
                    .anyMatch(node -> node.get("kind").getAsString().equals("wait")
                            && findNode(beforeAdd, node.get("id").getAsString()) == null), "新增卡片不是等待卡片");
        }

        private void undoAdd() {
            var screen = requireScreen(mc);
            clickGraphText(screen, Component.translatable("gui.gensokyou.doll_terminal.live.undo").getString());
            require(graph(screen).equals(beforeAdd), "撤销未完整恢复加卡前的图");
            enterGraphSearch(screen, "");
        }

        private void dropBesideCurtain() {
            var screen = requireScreen(mc);
            var controls = screen.previewGraphView().controls();
            var move = point(controls, graphText("node.move"));
            drag(screen, move, new DollEditorScreen.PreviewPoint(193, 286));
            require(graph(screen).equals(beforeAdd), "拖到立柱上仍新增了卡片");
            drag(screen, move, new DollEditorScreen.PreviewPoint(237, 286));
            clickGraph(screen, "flows");
            var issues = point(screen.previewGraphView().controls(),
                    Component.translatable("gui.gensokyou.doll_terminal.graph.issues", 2).getString());
            require(issues.equals(point(controls, graphText("valid"))), "选中卡片后校验按钮移动了");
            require(clickAt(screen, issues), "无法展开问题列表");
        }

        private void locateIssue() {
            var screen = requireScreen(mc);
            var before = graph(screen);
            String node = nodeOfKind(before, "move");
            Screenshot.grab(mc.gameDirectory, "doll-terminal-issues.png", mc.getMainRenderTarget(), result -> {});
            require(clickAt(screen, new DollEditorScreen.PreviewPoint(850, 295)), "右栏第一条问题未接收点击");
            var view = screen.previewGraphView();
            var port = point(view.ports(), node + ":in:in");
            require(Math.abs(port.x() - 460) < 2 && view.zoom() >= 1 && view.cards().containsKey(node), "问题卡片未居中显示");
            require(graph(screen).equals(before), "查看问题修改了编排");
        }

        private void restoreCanvas() {
            var screen = requireScreen(mc);
            Screenshot.grab(mc.gameDirectory, "doll-terminal-issue-focus.png", mc.getMainRenderTarget(), result -> {});
            clickGraph(screen, "collapse");
            clickGraph(screen, "estimate_detail");
            screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            clickGraphText(screen, Component.translatable("gui.gensokyou.doll_terminal.live.undo").getString());
            clickGraph(screen, "fit");
            require(graph(screen).equals(beforeAdd), "撤销未恢复定位前的图");
        }

        private void dragCard() {
            var screen = requireScreen(mc);
            beforeDrag = graph(screen);
            dragged = nodeOfKind(beforeDrag, "take");
            beforeDragView = screen.previewGraphView();
            var header = point(beforeDragView.cards(), dragged);
            drag(screen, header, new DollEditorScreen.PreviewPoint(header.x() + 32, header.y() + 18));
            JsonObject after = graph(screen), oldNode = findNode(beforeDrag, dragged), node = findNode(after, dragged);
            require(Math.hypot(node.get("x").getAsDouble() - oldNode.get("x").getAsDouble(),
                    node.get("y").getAsDouble() - oldNode.get("y").getAsDouble()) > 5, "拖动未移动卡片");
            require(after.getAsJsonArray("edges").equals(beforeDrag.getAsJsonArray("edges")), "拖动卡片丢失或改动了连线");
        }

        private void checkDraggedWires() {
            var screen = requireScreen(mc);
            assertWireAnchors(screen);
            var view = screen.previewGraphView();
            int attached = 0;
            for (var value : beforeDrag.getAsJsonArray("edges")) {
                JsonObject edge = value.getAsJsonObject();
                if (!edge.getAsJsonArray("from").get(0).getAsString().equals(dragged)
                        && !edge.getAsJsonArray("to").get(0).getAsString().equals(dragged)) continue;
                String id = edge.get("id").getAsString();
                require(!view.wires().get(id).equals(beforeDragView.wires().get(id)), "拖动后连线路径仍停在旧位置: " + id);
                attached++;
            }
            require(attached > 0, "拖动的卡片没有已有连线");
        }

        private void zoom() {
            var screen = requireScreen(mc);
            JsonObject before = graph(screen);
            var view = screen.previewGraphView();
            var anchor = point(view.cards(), dragged);
            require(screen.mouseScrolled(screen.previewMousePoint(anchor).x(), screen.previewMousePoint(anchor).y(), 0, 1), "画布未接收缩放滚轮");
            require(screen.previewGraphView().zoom() > view.zoom(), "滚轮未放大画布");
            require(graph(screen).equals(before), "画布缩放改动了图内容");
        }

        private void checkZoomedWires() {
            var screen = requireScreen(mc);
            assertWireAnchors(screen);
            clickGraph(screen, "fit");
        }

        private void connect() {
            var screen = requireScreen(mc);
            beforeWire = graph(screen);
            String from = nodeOfKind(beforeWire, "binding"), to = nodeOfKind(beforeWire, "put");
            var view = screen.previewGraphView();
            drag(screen, point(view.ports(), from + ":out:target"), point(view.ports(), to + ":in:target"));
            JsonObject after = graph(screen);
            require(after.getAsJsonArray("nodes").equals(beforeWire.getAsJsonArray("nodes")), "接线移动或改动了卡片");
            require(after.getAsJsonArray("edges").size() == beforeWire.getAsJsonArray("edges").size() + 1,
                    "端口拖动没有增加参数线");
            newWire = after.getAsJsonArray("edges").asList().stream().map(value -> value.getAsJsonObject())
                    .filter(edge -> edge.getAsJsonArray("from").get(0).getAsString().equals(from)
                            && edge.getAsJsonArray("from").get(1).getAsString().equals("target")
                            && edge.getAsJsonArray("to").get(0).getAsString().equals(to)
                            && edge.getAsJsonArray("to").get(1).getAsString().equals("target")
                            && edge.get("type").getAsString().equals("target"))
                    .map(edge -> edge.get("id").getAsString()).findFirst().orElseThrow();
        }

        private void checkConnectedWire() {
            var screen = requireScreen(mc);
            assertWireAnchors(screen);
            require(screen.previewGraphView().wires().containsKey(newWire), "新接线未出现在实际渲染路径中");
        }

        private void undoConnection() {
            var screen = requireScreen(mc);
            clickGraphText(screen, Component.translatable("gui.gensokyou.doll_terminal.live.undo").getString());
            require(graph(screen).equals(beforeWire), "撤销接线未完整恢复原图");
        }

        private void createTask() {
            var screen = requireScreen(mc);
            selectTaskFilter(screen, "all");
            EditBox search = searchField(screen, "search_tasks");
            require(search != null, "任务搜索输入框不可用");
            enterText(screen, search, "");
            int before = screen.previewVisibleTaskCount(), previous = screen.previewSelectedTask();
            selectPage(screen, "editor");
            taskSource = screen.graphSnapshot();
            clickGraph(screen, "create");
            require(requireScreen(mc) == screen, "创建任务离开了终端");
            created = screen.previewSelectedTask();
            require(screen.previewVisibleTaskCount() == before + 1 && created != previous,
                    "创建后未增加并选中新任务");
            require(screen.localTaskSource(created).equals(taskSource), "任务未保存当前图的执行快照");
            require(activeLabel(screen, "local.action.start"), "新任务未提供启动操作");
            taskActions.add("create");
            require(submissions == 0, "创建本地任务触发了业务提交");
        }

        private void startTask() {
            var screen = requireScreen(mc);
            require(created >= 0 && screen.previewSelectedTask() == created, "新建任务未保持选中");
            require(clickLabel(screen, "local.action.start"), "新任务启动按钮未接收点击");
            require(screen.localTaskStep(created) == 1 && activeLabel(screen, "let_wait"), "启动后未进入可暂停的第一步");
            require(screen.localTaskSource(created).equals(taskSource) && submissions == 0, "启动改动了快照或触发业务提交");
            taskActions.add("start");
        }

        private void pauseTask() {
            var screen = requireScreen(mc);
            require(screen.previewSelectedTask() == created && clickLabel(screen, "let_wait"), "当前任务暂停按钮未接收点击");
            require(screen.localTaskStep(created) == 1 && activeLabel(screen, "local.action.continue"), "暂停后未保留进度与继续操作");
            require(screen.localTaskSource(created).equals(taskSource) && submissions == 0, "暂停改动了快照或触发业务提交");
            taskActions.add("pause");
        }
    }

    private static JsonObject graph(DollEditorScreen screen) {
        return JsonParser.parseString(screen.graphSnapshot()).getAsJsonObject();
    }

    private static JsonObject findNode(JsonObject graph, String id) {
        return graph.getAsJsonArray("nodes").asList().stream().map(value -> value.getAsJsonObject())
                .filter(node -> node.get("id").getAsString().equals(id)).findFirst().orElse(null);
    }

    private static String nodeOfKind(JsonObject graph, String kind) {
        return graph.getAsJsonArray("nodes").asList().stream().map(value -> value.getAsJsonObject())
                .filter(node -> node.get("kind").getAsString().equals(kind)).map(node -> node.get("id").getAsString())
                .findFirst().orElseThrow();
    }

    private static void assertWireAnchors(DollEditorScreen screen) {
        var view = screen.previewGraphView();
        JsonArray edges = graph(screen).getAsJsonArray("edges");
        require(view.wires().size() == edges.size(), "已渲染连线数量与图不一致");
        for (var value : edges) {
            JsonObject edge = value.getAsJsonObject();
            String id = edge.get("id").getAsString();
            var route = view.wires().get(id);
            require(route != null && route.size() >= 2, "连线缺少实际渲染路径: " + id);
            JsonArray from = edge.getAsJsonArray("from"), to = edge.getAsJsonArray("to");
            var output = point(view.ports(), from.get(0).getAsString() + ":out:" + from.get(1).getAsString());
            var input = point(view.ports(), to.get(0).getAsString() + ":in:" + to.get(1).getAsString());
            near(route.getFirst(), output, "连线输出锚点: " + id);
            near(route.getLast(), input, "连线输入锚点: " + id);
        }
    }

    private static void near(DollEditorScreen.PreviewPoint actual, DollEditorScreen.PreviewPoint expected, String name) {
        require(Math.hypot(actual.x() - expected.x(), actual.y() - expected.y()) < 1, name + " 未跟随卡片或缩放");
    }

    private static DollEditorScreen.PreviewPoint point(Map<String, DollEditorScreen.PreviewPoint> points, String key) {
        var point = points.get(key);
        require(point != null, "真实命中区域不可用: " + key);
        return point;
    }

    private static String graphText(String key) {
        return Component.translatable("gui.gensokyou.doll_terminal.graph." + key).getString();
    }

    private static void clickGraph(DollEditorScreen screen, String key) { clickGraphText(screen, graphText(key)); }

    private static void clickGraphText(DollEditorScreen screen, String label) {
        var target = point(screen.previewGraphView().controls(), label);
        require(clickAt(screen, target), "图控件未接收真实点击: " + label);
    }

    private static boolean clickAt(Screen screen, DollEditorScreen.PreviewPoint point) {
        if (screen instanceof DollEditorScreen terminal) point = terminal.previewMousePoint(point);
        boolean handled = screen.mouseClicked(point.x(), point.y(), 0);
        screen.mouseReleased(point.x(), point.y(), 0);
        return handled;
    }

    private static void drag(Screen screen, DollEditorScreen.PreviewPoint from, DollEditorScreen.PreviewPoint to) {
        if (screen instanceof DollEditorScreen terminal) {
            from = terminal.previewMousePoint(from);
            to = terminal.previewMousePoint(to);
        }
        require(screen.mouseClicked(from.x(), from.y(), 0), "拖动起点未接收点击");
        double dx = (to.x() - from.x()) / 2, dy = (to.y() - from.y()) / 2;
        try {
            require(screen.mouseDragged(from.x() + dx, from.y() + dy, 0, dx, dy), "拖动未接收移动");
            require(screen.mouseDragged(to.x(), to.y(), 0, dx, dy), "拖动未到达终点");
        } finally {
            screen.mouseReleased(to.x(), to.y(), 0);
        }
    }

    private static void enterGraphSearch(DollEditorScreen screen, String text) {
        String before = screen.previewGraphView().search();
        clickGraph(screen, "search");
        replaceFocusedText(screen, before.length(), text);
        require(screen.previewGraphView().search().equals(text), "图搜索框未接收中文字符或删除按键: " + text);
    }

    private static boolean activeLabel(Screen screen, String... keys) {
        AbstractWidget widget = findLabel(screen, keys);
        return widget != null && widget.active;
    }

    private static List<AbstractWidget> widgets(Screen screen) {
        return screen.children().stream().filter(AbstractWidget.class::isInstance)
                .map(AbstractWidget.class::cast).filter(widget -> widget.visible).toList();
    }

    private static AbstractWidget findLabel(Screen screen, String... keys) {
        for (String key : keys) {
            String label = Component.translatable("gui.gensokyou.doll_terminal." + key).getString();
            for (var widget : widgets(screen)) {
                String text = widget.getMessage().getString();
                if (text.equals(label) || key.startsWith("filter.") && text.startsWith(label)
                        && text.substring(label.length()).strip().matches("[0-9]+")) return widget;
            }
        }
        return null;
    }

    private static boolean clickLabel(Screen screen, String... keys) {
        AbstractWidget widget = findLabel(screen, keys);
        return widget != null && widget.active && click(screen, widget);
    }

    private static boolean click(Screen screen, AbstractWidget widget) {
        double x = widget.getX() + widget.getWidth() / 2.0;
        double y = widget.getY() + widget.getHeight() / 2.0;
        return clickAt(screen, new DollEditorScreen.PreviewPoint(x, y));
    }

    private static EditBox searchField(DollEditorScreen screen, String key) {
        AbstractWidget labelled = findLabel(screen, key);
        if (labelled instanceof EditBox field && field.active) return field;
        return widgets(screen).stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                .filter(widget -> widget.active && widget.getX() < screen.width / 2)
                .min(Comparator.comparingInt(EditBox::getX).thenComparingInt(EditBox::getY)).orElse(null);
    }

    private static void enterText(Screen screen, EditBox field, String text) {
        require(click(screen, field), "搜索框未接收鼠标输入");
        replaceFocusedText(screen, field.getValue().length(), text);
        require(field.getValue().equals(text), "搜索框未接收中文字符或删除按键: " + text);
    }

    private static void replaceFocusedText(Screen screen, int length, String text) {
        screen.keyPressed(GLFW.GLFW_KEY_END, 0, 0);
        for (int i = 0; i < length; i++) screen.keyPressed(GLFW.GLFW_KEY_BACKSPACE, 0, 0);
        for (char character : text.toCharArray()) screen.charTyped(character, 0);
    }

    private static DollEditorScreen requireScreen(Minecraft mc) {
        if (mc.screen instanceof DollEditorScreen screen) return screen;
        throw new IllegalStateException("人形终端已离开预览页: " + mc.screen);
    }

    @FunctionalInterface
    private interface Check { void run() throws Exception; }

    private static void check(String name, Check action) {
        try {
            action.run();
            checks.add(name);
        } catch (Exception error) {
            failures.add(name + ": " + error);
            System.err.println("[DollEditorPreview] " + failures.getLast());
        }
    }

    private static void require(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }

    private static void finish(Minecraft mc) {
        stage = Stage.DONE;
        String status = failures.isEmpty() ? "PASS" : "FAIL";
        String report = "DOLL_EDITOR_PREVIEW " + status + " captures=" + captures.size() + " submissions=" + submissions
                + " inputs=" + System.getProperty("gensokyou.dollEditorPreviewInputs", "true")
                + " localTasks=" + String.join("/", taskActions)
                + "\n" + String.join("\n", captures) + "\nchecks=" + String.join(" / ", checks)
                + "\n" + String.join("\n", failures) + "\n";
        System.out.println("[DollEditorPreview] " + report);
        try {
            Files.writeString(mc.gameDirectory.toPath().resolve("doll-editor-preview-" + status.toLowerCase(java.util.Locale.ROOT) + ".txt"), report);
        } catch (IOException error) {
            error.printStackTrace();
        }
        mc.stop();
    }
}
