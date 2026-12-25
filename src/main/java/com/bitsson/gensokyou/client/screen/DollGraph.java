package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.ritual.doll.DollFlow;
import com.bitsson.gensokyou.ritual.doll.DollOperations;
import com.bitsson.gensokyou.ritual.doll.DollSensors;
import com.bitsson.gensokyou.ritual.doll.DollSubroutines;
import com.bitsson.gensokyou.ritual.doll.DollTaskGraph;
import com.bitsson.gensokyou.ritual.doll.DollValue;
import com.bitsson.gensokyou.ritual.doll.DollVariables;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Editable document. Geometry is in world units and never determines execution order. */
final class DollGraph {
    record Field(String key, String label, String type, @javax.annotation.Nullable JsonPrimitive initial, boolean config) { }
    record Output(String key, String label, String type) { }
    record Row(String key, String label, String type, boolean config) { }
    record Definition(String kind, String title, String subtitle, boolean value, List<Field> fields,
                      List<Output> outputs, List<String> branches, boolean dialog) {
        boolean endpoint() { return kind.equals("start") || kind.equals("end"); }
        boolean flowGroup() { return List.of("branch", "repeat", "variable", "binding", "number").contains(kind); }
        boolean variable() { return kind.equals(DollVariables.DECLARE) || kind.equals(DollVariables.READ); }
        boolean operation() { return DollOperations.OPERATIONS.contains(kind) || DollOperations.LOGIC.contains(kind); }
        boolean paired() { return kind.equals(DollFlow.CONDITION) || kind.equals(DollFlow.MERGE); }
        boolean sensor() { return DollSensors.KINDS.contains(kind); }
        boolean call() { return kind.equals(DollSubroutines.CALL); }
        double width() { return endpoint() ? kind.equals("start") ? 140 : 170 : sensor() ? 215 : variable() ? 196
                : value ? kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.LIST)
                    || kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.POSITION)
                    || kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.APPEND) ? 200 : 184 : 224; }
        double height() {
            if (endpoint()) return kind.equals("start") ? 104 : 63;
            int rows = Math.max(1, fields.size());
            int outputCount = Math.max(0, outputs.size() - branches.size());
            if (value) return 44 + rows * 33 + outputCount * 28 + 8;
            return 87 + rows * 33 + outputCount * 30 + (outputCount > 0 ? 7 : 0);
        }
        int outputY(int index) { return (value ? 36 + Math.max(1, fields.size()) * 33 : 62 + fields.size() * 33) + index * 30; }
    }
    static final Map<String, Definition> DEFINITIONS = new LinkedHashMap<>();
    static final List<String> ACTIONS = List.of("take", "put", "move", "wait", "notify");
    static final List<String> FLOWS = List.of("branch", "repeat", "variable", "binding", "number");
    static final List<String> OPERATIONS = com.bitsson.gensokyou.ritual.doll.DollOperations.OPERATIONS;
    static {
        define("start", "开始", "", false, List.of(), "", "", "", List.of());
        define("end", "本轮结束", "", false, List.of(), "", "", "", List.of());
        define("take", "从容器取物", "容器 → 人形背包", false,
                List.of(field("target", "从", "target", "东仓 · 南面"), field("item", "取", "item", "minecraft:sand"), field("count", "数量", "number", 8)),
                "count", "实收数量", "number", List.of());
        define("put", "存入目标容器", "人形背包 → 容器", false,
                List.of(field("target", "向", "target", "东炉 · 原料槽"), field("item", "存", "item", "minecraft:sand"), field("count", "数量", "number", 8)),
                "count", "实存数量", "number", List.of());
        define("move", "移动到位置", "前往一个作业点", false, List.of(field("target", "位置", "position", "工房入口")), "", "", "", List.of());
        defineDialog(DollVariables.DECLARE, "声明变量", "设置初值与入参", true, List.of());
        defineDialog(DollVariables.READ, "读取变量", "选择本任务变量", true, List.of());
        defineDialog(DollVariables.SET, "设置变量", "写入本任务变量", false,
                List.of(option("ref", "目标", ""), field("value", "新值", "", null)));
        define("wait", "等待时长", "到时继续下一步", false, List.of(field("count", "秒数", "number", 5)), "", "", "", List.of());
        define("notify", "通知终端", "记录一条任务消息", false, List.of(field("text", "内容", "text", "备料完成")), "", "", "", List.of());
        define("branch", "条件分支", "根据条件选择一条路", false, List.of(field("test", "条件", "boolean", true)), "", "", "", List.of("yes", "no"));
        defineDialog(DollFlow.CONDITION, "条件", "满足或不满足", false, List.of(field("test", "条件", "boolean", null)), "", "", "", DollFlow.SIDES);
        define(DollFlow.MERGE, "汇合", "继续共同步骤", false, List.of(), "", "", "", List.of());
        defineDialog(DollOperations.COMPARE, "比较", "同类型值 → 布尔", true,
                List.of(option("type", "类型", "number"), option("op", "比较", "eq"), field("a", "A", "", null), field("b", "B", "", null)),
                "value", "布尔", "boolean", List.of());
        for (var kind : List.of(DollOperations.AND, DollOperations.OR))
            defineDialog(kind, kind.equals(DollOperations.AND) ? "且" : "或", "先判断左值", true,
                    List.of(field("a", "A", "boolean", null), field("b", "B", "boolean", null)), "value", "布尔", "boolean", List.of());
        defineDialog(DollOperations.NOT, "非", "反转布尔值", true, List.of(field("value", "值", "boolean", null)), "value", "布尔", "boolean", List.of());
        define("repeat", "有限重复", "为一轮工作设置上限", false, List.of(field("count", "上限", "number", 3)), "", "", "", List.of("body", "after"));
        define("variable", "定义变量", "保存当前执行中的值", false, List.of(field("name", "名称", "text", "批量"), field("count", "初值", "number", 8)), "count", "当前值", "number", List.of());
        define("binding", "现场标记", "返回已绑定的容器口", true, List.of(field("value", "目标", "target", "东仓 · 南面")), "target", "容器口", "target", List.of());
        define("number", "整数值", "可连接到数量参数", true, List.of(field("value", "数值", "number", 8)), "value", "整数", "number", List.of());
        define("swap", "切换手持", "背包格位与执行手", false, List.of(field("slot", "格位", "number", 1), field("hand", "执行手", "text", "right")), "", "", "", List.of());
        define("craft", "合成物品", "按配方制作补给", false, List.of(field("id", "配方", "text", "minecraft:stick"), field("count", "数量", "number", 1)), "", "", "", List.of());
        for (String kind : List.of("menu_take", "menu_put")) define(kind, kind.equals("menu_take") ? "从熔炉取物" : "放入熔炉", "访问指定熔炉槽位", false,
                List.of(field("target", "容器", "target", "0, 0, 0"), field("item", "物品", "item", "minecraft:sand"), field("count", "数量", "number", 1), field("slot", "槽位", "slot", 0)),
                "count", "实际数量", "number", List.of());
        var arithmetic = com.bitsson.gensokyou.ritual.doll.DollOperations.ARITHMETIC;
        var concat = com.bitsson.gensokyou.ritual.doll.DollOperations.CONCAT;
        var position = com.bitsson.gensokyou.ritual.doll.DollOperations.POSITION;
        var splitPosition = com.bitsson.gensokyou.ritual.doll.DollOperations.SPLIT_POSITION;
        var item = com.bitsson.gensokyou.ritual.doll.DollOperations.ITEM;
        var splitItem = com.bitsson.gensokyou.ritual.doll.DollOperations.SPLIT_ITEM;
        var list = com.bitsson.gensokyou.ritual.doll.DollOperations.LIST;
        var append = com.bitsson.gensokyou.ritual.doll.DollOperations.APPEND;
        var length = com.bitsson.gensokyou.ritual.doll.DollOperations.LENGTH;
        var get = com.bitsson.gensokyou.ritual.doll.DollOperations.GET;
        defineDialog(arithmetic, "四则运算", "A 与 B 的精确运算", true,
                List.of(field("a", "数字 A", "decimal", 0), field("b", "数字 B", "decimal", 0), option("op", "运算", "add")),
                "value", "结果", "number", List.of());
        defineDialog(concat, "字符串拼接", "保留空白与前导零", true,
                List.of(field("a", "文本 A", "string", ""), field("b", "文本 B", "string", "")),
                "value", "文本", "string", List.of());
        defineDialog(position, "构造坐标", "三轴与维度基准", true,
                List.of(field("x", "X", "decimal", 0), field("y", "Y", "decimal", 0), field("z", "Z", "decimal", 0),
                        option("dimension", "维度", "minecraft:overworld")),
                "value", "坐标", "position", List.of());
        defineDialog(splitPosition, "拆分坐标", "三轴与维度基准", true,
                List.of(field("value", "坐标", "position", null)),
                List.of(new Output("x", "X", "number"), new Output("y", "Y", "number"),
                        new Output("z", "Z", "number"), new Output("base", "基准", "position")));
        defineDialog(item, "构造物品", "类型与数量", true,
                List.of(field("type", "物品", "item_type", "minecraft:sand"), field("count", "数量", "integer", 1)),
                "value", "物品", "item", List.of());
        defineDialog(splitItem, "拆分物品", "类型与数量两项输出", true,
                List.of(field("value", "物品", "item", null)),
                List.of(new Output("type", "物品类型", "item_type"), new Output("count", "数量", "number")));
        defineDialog(list, "构造列表", "按行输入同类型元素", true,
                List.of(option("element", "元素类型", "number")),
                "value", "列表", "list<number>", List.of());
        defineDialog(append, "追加元素", "返回新的列表", true,
                List.of(option("element", "元素类型", "number"), field("list", "列表", "list", null), field("value", "新元素", "", null)),
                "value", "列表", "list<number>", List.of());
        defineDialog(length, "列表长度", "空列表为 0", true,
                List.of(option("element", "元素类型", "number"), field("list", "列表", "list", null)),
                "value", "长度", "number", List.of());
        defineDialog(get, "取列表项", "序号从 1 开始", true,
                List.of(option("element", "元素类型", "number"), field("list", "列表", "list", null), field("index", "序号", "integer", 1)),
                "value", "元素", "number", List.of());
        defineDialog(DollSensors.SELF, "自身位置", "脚下所在格", true, List.of(), "value", "坐标", "position", List.of());
        defineDialog(DollSensors.WORKSHOP, "工房位置", "所属核心所在格", true, List.of(), "value", "坐标", "position", List.of());
        defineDialog(DollSensors.BAG, "读取背包", "按格序列出物品", true, List.of(), "value", "物品列表", "list<item>", List.of());
        defineDialog(DollSensors.COUNT, "统计背包物品", "按类型合计数量", true,
                List.of(field("type", "物品", "item_type", "minecraft:sand")), "value", "数量", "number", List.of());
        defineDialog(DollSensors.CHESTS, "搜索箱子", "按距离由近到远", true,
                List.of(field("center", "中心", "position", null), field("radius", "半径", "number", DollSensors.DEFAULT_RADIUS),
                        field("limit", "取前", "number", DollSensors.DEFAULT_LIMIT)), "value", "坐标列表", "list<position>", List.of());
        defineDialog(DollSubroutines.CALL, "调用组合", "执行本任务的组合", false, List.of());
    }
    private static Field field(String key, String label, String type, Object initial) {
        return new Field(key, label, type, initial == null ? null : initial instanceof Number n
                ? new JsonPrimitive(n) : initial instanceof Boolean b ? new JsonPrimitive(b) : new JsonPrimitive(initial.toString()), false);
    }
    private static Field option(String key, String label, String initial) {
        return new Field(key, label, "option", new JsonPrimitive(initial), true);
    }
    private static void define(String kind, String title, String subtitle, boolean value, List<Field> fields, String output, String outputLabel, String outputType, List<String> branches) {
        List<Output> outputs = output.isEmpty() ? List.of() : List.of(new Output(output, outputLabel, outputType));
        DEFINITIONS.put(kind, new Definition(kind, title, subtitle, value, fields, outputs, branches, false));
    }
    private static void defineDialog(String kind, String title, String subtitle, boolean value, List<Field> fields) {
        defineDialog(kind, title, subtitle, value, fields, "", "", "", List.of());
    }
    private static void defineDialog(String kind, String title, String subtitle, boolean value, List<Field> fields, String output, String outputLabel, String outputType, List<String> branches) {
        List<Output> outputs = output.isEmpty() ? List.of() : List.of(new Output(output, outputLabel, outputType));
        DEFINITIONS.put(kind, new Definition(kind, title, subtitle, value, fields, outputs, branches, true));
    }
    private static void defineDialog(String kind, String title, String subtitle, boolean value, List<Field> fields, List<Output> outputs) {
        DEFINITIONS.put(kind, new Definition(kind, title, subtitle, value, fields, outputs, List.of(), true));
    }
    static final class Node {
        final String id, kind;
        double x, y;
        private Number savedX, savedY;
        final JsonObject values;
        JsonObject legacy;
        int callRows = -1, callOutputs;
        Node(String id, String kind, double x, double y, JsonObject values) { this.id = id; this.kind = kind; this.x = x; this.y = y; this.values = values; }
        private static Number coordinate(double current, Number saved) {
            if (saved != null && saved.doubleValue() == current) return saved;
            if (current == (long) current) return (long) current;
            return current;
        }
        Definition definition() { return DEFINITIONS.get(kind); }
        String value(String key) {
            if (values.get(key) instanceof JsonPrimitive p) return p.getAsString();
            if (key.equals("target") && values.get(key) instanceof JsonObject target) {
                try { return com.bitsson.gensokyou.ritual.doll.DollWorldTarget.read(target).coordinates(); }
                catch (RuntimeException ignored) { return ""; }
            }
            return "";
        }
    }
    record Edge(String id, String from, String output, String to, String input, String type) { }
    record Point(double x, double y) { }
    record Port(String node, String key, boolean output, String type, String label, double x, double y) { }
    record Issue(String node, String key, Object... args) { }
    record Check(List<Issue> issues, int cost) { }
    String name = "", mode = "once";
    int version = 2;
    record PortDef(String id, String name, String type) { }
    static final class Subroutine {
        final String id;
        String name;
        List<PortDef> inputs, outputs;
        final List<Node> nodes = new ArrayList<>();
        final List<Edge> edges = new ArrayList<>();
        Subroutine(String id, String name, List<PortDef> inputs, List<PortDef> outputs) {
            this.id = id; this.name = name; this.inputs = List.copyOf(inputs); this.outputs = List.copyOf(outputs);
        }
        DollSubroutines.Definition definition() {
            return new DollSubroutines.Definition(id, name,
                    inputs.stream().map(p -> new DollSubroutines.Port(p.id(), p.name(), p.type())).toList(),
                    outputs.stream().map(p -> new DollSubroutines.Port(p.id(), p.name(), p.type())).toList());
        }
    }
    final List<Node> rootNodes = new ArrayList<>();
    final List<Edge> rootEdges = new ArrayList<>();
    List<Node> nodes = rootNodes;
    List<Edge> edges = rootEdges;
    final List<Subroutine> subroutines = new ArrayList<>();
    String activeSub = "";
    private int serial = 10;
    private final Deque<String> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private String importIssue = "";
    private String checkedDocument;
    private Check checkedResult;
    Map<String, DollValue> overrides = Map.of();
    private boolean previewDirty = true;
    private String previewDocumentSource = "";
    private DollTaskGraph previewDocument;
    private Map<Integer, Map<String, DollValue>> previewValues = Map.of();
    private Map<Integer, Map<String, DollValue>> recordValues = Map.of();
    private List<com.bitsson.gensokyou.ritual.doll.DollOperations.Observation> observations = List.of();
    private Issue previewIssue;
    record Reading(int step, long round, String sensor, int cost, boolean truncated, DollValue value) { }
    final List<Reading> readings = new ArrayList<>();
    final Set<String> omittedSensors = new HashSet<>();
    String failedSensor = "", readingStatus = "";
    final Map<String, Boolean> choices = new LinkedHashMap<>();
    final Map<String, String> comparisons = new LinkedHashMap<>();
    final Set<String> skipped = new HashSet<>(), shortCircuits = new HashSet<>();
    private List<String> actualSteps;

    String decisionLabel(String id) {
        if (skipped.contains(id)) return DollVariableDialog.live("skipped");
        if (!choices.containsKey(id)) return DollVariableDialog.live("undecided");
        var expression = comparisons.get(id);
        return (expression.isEmpty() ? "" : expression + " · ") + DollGraphEditor.branchLabel(choices.get(id) ? "yes" : "no");
    }

    void readPath(JsonObject data) {
        if (!data.has("decisions")) return;
        choices.clear(); comparisons.clear(); shortCircuits.clear(); skipped.clear();
        for (var raw : data.getAsJsonArray("decisions")) {
            var entry = raw.getAsJsonObject();
            String id = entry.get("node").getAsString();
            choices.put(id, entry.get("result").getAsBoolean());
            comparisons.put(id, entry.get("comparison").getAsString());
            entry.getAsJsonArray("shortCircuits").forEach(n -> shortCircuits.add(n.getAsString()));
        }
        var doc = document();
        if (doc == null || !doc.conditional()) return;
        var flow = doc.program().flow();
        var path = flow.route(choices);
        skipped.addAll(flow.route(Map.of())); skipped.removeAll(path);
        for (var n : nodes) if (n.kind.equals(DollFlow.MERGE) && skipped.contains(n.value("pair"))) skipped.add(n.id);
        actualSteps = path.subList(0, data.get("step").getAsInt());
        previewDirty = true;
    }

    void readSensors(JsonObject data) {
        readPath(data);
        readings.clear();
        omittedSensors.clear();
        failedSensor = readingStatus = "";
        if (!data.has("readings")) return;
        if (data.has("omittedSensors")) data.getAsJsonArray("omittedSensors").forEach(id -> omittedSensors.add(id.getAsString()));
        for (var raw : data.getAsJsonArray("readings")) {
            var r = raw.getAsJsonObject();
            var source = node(r.get("sensor").getAsString());
            if (source == null || !source.definition().sensor()) continue;
            readings.add(new Reading(r.get("step").getAsInt(), r.get("round").getAsLong(), source.id,
                    r.get("cost").getAsInt(), r.get("truncated").getAsBoolean(),
                    DollValue.read(DollSensors.output(source.kind), r.get("value"), false, dim -> true)));
        }
        var parts = data.get("reason").getAsString().split(":");
        if (parts.length >= 3 && node(parts[2]) != null && node(parts[2]).definition().sensor()) {
            failedSensor = parts[2]; readingStatus = parts[0];
        }
        previewDirty = true;
    }

    /** Server observations are authoritative; the local preview only fills in unobserved steps. */
    void observations(List<com.bitsson.gensokyou.ritual.doll.DollOperations.Observation> values) {
        observations = List.copyOf(values); previewDirty = true;
    }

    List<com.bitsson.gensokyou.ritual.doll.DollOperations.Observation> observations() { return observations; }
    void previewChanged() { previewDirty = true; }

    List<String> observationLines() {
        var lines = new ArrayList<String>();
        for (var observation : observations) {
            if (lines.size() >= 2) break;
            lines.add(String.format(java.util.Locale.ROOT, "%02d  %s  %s → %s", observation.step(), observation.name(),
                    DollVariableDialog.summary(observation.before()), DollVariableDialog.summary(observation.after())));
        }
        return lines;
    }

    @javax.annotation.Nullable
    DollValue actualValue(String id) {
        DollValue last = null;
        for (var observation : observations) if (observation.ref().equals(id)) last = observation.after();
        if (last != null) return last;
        var source = node(id);
        var declaration = source == null ? null : declaration(source);
        return declaration == null ? null : overrides.getOrDefault(id, declaration.initial());
    }

    void readObservations(com.google.gson.JsonArray array) {
        var list = new ArrayList<com.bitsson.gensokyou.ritual.doll.DollOperations.Observation>();
        for (var raw : array) {
            if (!(raw instanceof JsonObject entry)) continue;
            var target = node(entry.get("ref").getAsString());
            var declaration = target == null ? null : declaration(target);
            if (declaration == null) continue;
            try {
                var before = DollValue.read(declaration.type(), entry.get("before"), false, dim -> true);
                var after = DollValue.read(declaration.type(), entry.get("after"), false, dim -> true);
                list.add(new com.bitsson.gensokyou.ritual.doll.DollOperations.Observation(
                        entry.get("step").getAsInt(), entry.get("node").getAsString(), declaration.id(),
                        declaration.name(), before, after));
            } catch (RuntimeException invalid) { }
        }
        observations(list);
    }

    Map<String, DollValue> valuesBefore(int step) {
        rebuildPreview();
        var table = observations.isEmpty() && actualSteps == null ? previewValues : recordValues;
        var values = table.get(step);
        return values == null ? table.getOrDefault(0, Map.of()) : values;
    }

    /** Every work step that transitively consumes this node's output. */
    List<Integer> consumingSteps(String nodeId) {
        var result = new java.util.TreeSet<Integer>();
        var frontier = new HashSet<String>(); frontier.add(nodeId);
        var seen = new HashSet<String>(frontier);
        while (!frontier.isEmpty()) {
            var next = new HashSet<String>();
            for (var edge : edges) if (!edge.type().equals("flow") && frontier.contains(edge.from())) {
                int step = stepOf(edge.to());
                if (step > 0) result.add(step);
                else if (seen.add(edge.to())) next.add(edge.to());
            }
            frontier = next;
        }
        return List.copyOf(result);
    }

    @javax.annotation.Nullable
    com.bitsson.gensokyou.ritual.doll.DollWorldTarget targetAtStep(Node move) {
        var document = document();
        int step = stepOf(move.id);
        if (document != null && document.conditional() && (step == 0 || actualSteps == null && pending(move))) return null;
        if (document == null || step == 0) {
            var target = target(move);
            return target.address();
        }
        try {
            if (!readings.isEmpty() && document.operations()) {
                var samples = new LinkedHashMap<String, DollValue>();
                for (var r : readings) if (r.step() == step) samples.put(r.sensor(), r.value());
                return document.program().recordedTarget(document.steps().get(document.stepOf(move.id) - 1), valuesBefore(step), samples);
            }
            return document.targetAt(document.stepOf(move.id) - 1, valuesBefore(step));
        }
        catch (RuntimeException unavailable) { return null; }
    }

    boolean pending(Node node) {
        var doc = document();
        int step = doc == null ? 0 : doc.stepOf(node.id);
        if (doc != null && doc.conditional() && (actualSteps == null || !actualSteps.contains(node.id))) {
            for (var s : doc.steps()) {
                if (doc.condition(s.node())) return true;
                if (s.node().equals(node.id)) break;
            }
        }
        return doc != null && doc.operations() && step > 0 && step <= doc.steps().size()
                && doc.program().pending(doc.steps().get(step - 1));
    }

    @javax.annotation.Nullable
    DollValue valueAtStep(Node set) {
        var document = document();
        int step = stepOf(set.id);
        if (document == null || step == 0) return null;
        for (var observation : observations) if (observation.step() == step) return observation.after();
        if (document.conditional() && (actualSteps != null || pending(set))) return null;
        try { return document.valueAt(document.stepOf(set.id) - 1, valuesBefore(step)); }
        catch (RuntimeException unavailable) { return null; }
    }

    void update(Node node, JsonObject values) {
        remember();
        if (values.has("element") && values.get("element").getAsString().equals("boolean")) version = DollTaskGraph.CONDITIONAL_VERSION;
        if (node.kind.equals(DollSubroutines.CALL)) version = Math.max(version, DollTaskGraph.SUBROUTINE_VERSION);
        node.values.keySet().clear();
        values.entrySet().forEach(entry -> node.values.add(entry.getKey(), entry.getValue().deepCopy()));
        refreshCallCache();
    }

    DollTaskGraph document() {
        String source = json();
        if (!source.equals(previewDocumentSource)) {
            previewDocumentSource = source;
            try { previewDocument = DollTaskGraph.stored(source, false); }
            catch (RuntimeException error) { previewDocument = null; }
        }
        return previewDocument;
    }

    private void rebuildPreview() {
        if (!previewDirty) return;
        previewDirty = false;
        previewIssue = null;
        var document = document();
        previewValues = Map.of(); recordValues = Map.of();
        if (document == null) return;
        var values = new LinkedHashMap<String, DollValue>(document.initial(overrides));
        var preview = new java.util.HashMap<Integer, Map<String, DollValue>>();
        var record = new java.util.HashMap<Integer, Map<String, DollValue>>();
        preview.put(0, Map.copyOf(values)); record.put(0, Map.copyOf(values));
        boolean recording = actualSteps != null || !observations.isEmpty() || !readings.isEmpty();
        var route = document.route(choices);
        for (int index = 0; index < (actualSteps == null ? route.size() : actualSteps.size()); index++) {
            preview.put(index + 1, Map.copyOf(values));
            record.put(index + 1, Map.copyOf(values));
            var step = route.get(index);
            if (document.condition(step.node())) {
                if (!recording) break;
                continue;
            }
            if (document.operations() && document.program().pending(step) && !recording) {
                if (step.assignment()) values.remove(step.ref());
                continue;
            }
            if (!step.assignment()) {
                if (!recording && document.operations()) {
                    try { document.targetAt(index, values); }
                    catch (RuntimeException unavailable) { previewIssue = previewIssue(step, unavailable); break; }
                }
                continue;
            }
            if (recording) {
                int current = index + 1;
                var match = observations.stream().filter(observation -> observation.step() == current).findFirst().orElse(null);
                if (match == null) { values.remove(step.ref()); continue; }
                values.put(step.ref(), match.after());
            } else {
                try { values.put(step.ref(), document.valueAt(index, values)); }
                catch (RuntimeException unavailable) { previewIssue = previewIssue(step, unavailable); break; }
            }
        }
        previewValues = preview; recordValues = record;
    }

    private static Issue previewIssue(com.bitsson.gensokyou.ritual.doll.DollOperations.Step step, RuntimeException error) {
        String message = error.getMessage() == null ? "graph_format" : error.getMessage();
        String[] parts = message.split(":", 3);
        return new Issue(step.node(), "server", parts[0], parts.length > 2 ? parts[2] : "");
    }

    @javax.annotation.Nullable Node declarationNode(String id) {
        var found = node(id);
        if (found != null) return found;
        if (activeSubroutine() != null) for (var candidate : rootNodes)
            if (candidate.kind.equals(DollVariables.DECLARE) && candidate.id.equals(id)) return candidate;
        return null;
    }
    DollVariables.Declaration declaration(Node node) {
        if (node != null && node.kind.equals(DollVariables.READ)) node = declarationNode(node.value("ref"));
        boolean local = activeSubroutine() != null && node != null && nodes.contains(node);
        return node != null && node.kind.equals(DollVariables.DECLARE)
                ? DollVariables.Declaration.read(node.id, node.values, false, dim -> true, local) : null;
    }

    DollVariables.Declaration targetDeclaration(Node set) {
        return set != null && set.kind.equals(DollVariables.SET) ? declaration(node(set.value("ref"))) : null;
    }

    List<DollVariables.Declaration> declarations() {
        var result = new ArrayList<DollVariables.Declaration>();
        for (var n : nodes) if (n.kind.equals(DollVariables.DECLARE)) {
            var d = declaration(n); if (d != null) result.add(d);
        }
        if (activeSubroutine() != null) for (var n : rootNodes) if (n.kind.equals(DollVariables.DECLARE)) {
            if (result.stream().anyMatch(d -> d.id().equals(n.id))) continue;
            var d = DollVariables.Declaration.read(n.id, n.values, false, dim -> true, false);
            if (d != null) result.add(d);
        }
        return List.copyOf(result);
    }

    DollVariables.Target target(Node move) {
        var edge = connection(move.id, "target");
        var source = edge == null ? null : declaration(node(edge.from()));
        return DollVariables.resolve(move.values.get("target"), edge != null, source, overrides);
    }

    List<Node> readers(String id) {
        return allNodes().stream().filter(n -> n.kind.equals(DollVariables.READ) && id.equals(n.value("ref"))).toList();
    }

    List<Node> writers(String id) {
        return allNodes().stream().filter(n -> n.kind.equals(DollVariables.SET) && id.equals(n.value("ref"))).toList();
    }

    /** Input rows in display order. List construction rows move with their stable ids and edges. */
    List<Row> rows(Node node) {
        var def = node.definition();
        if (node.kind.equals(DollSubroutines.CALL)) {
            var spec = callSpec(node);
            if (spec == null) return List.of();
            var result = new ArrayList<Row>();
            var d = definition(spec.defId());
            for (var entry : spec.inputTypes().entrySet()) {
                String key = entry.getKey();
                String label = key;
                if (key.startsWith("in:")) {
                    var port = d == null ? null : d.input(key.substring(3));
                    if (port != null) label = port.name();
                } else if (key.equals("count")) label = "次数";
                else if (key.equals("condition")) label = "条件";
                result.add(new Row(key, label, entry.getValue(), false));
            }
            return result;
        }
        if (node.kind.equals(DollVariables.SET)) {
            var declaration = targetDeclaration(node);
            return List.of(new Row("ref", "目标", declaration == null ? "" : declaration.type(), true),
                    new Row("value", "新值", declaration == null ? "" : declaration.type(), false));
        }
        if (node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.LIST)) {
            var result = new ArrayList<Row>();
            var items = node.values.getAsJsonArray("items");
            for (int i = 0; items != null && i < items.size(); i++) {
                var entry = items.get(i).getAsJsonObject();
                result.add(new Row("item:" + entry.get("id").getAsString(), Integer.toString(i + 1),
                        node.value("element"), false));
            }
            return result;
        }
        return def.fields().stream().filter(field -> !field.config()).map(field ->
                new Row(field.key(), field.label(), inputType(node, field.key()), false)).toList();
    }

    List<Row> inputRows(Node node) {
        return rows(node).stream().filter(row -> !row.config() && !row.type().isEmpty()).toList();
    }

    @javax.annotation.Nullable JsonElement rowValue(Node node, String key) {
        if (key.startsWith("item:")) {
            var items = node.values.getAsJsonArray("items");
            if (items == null) return null;
            String id = key.substring(5);
            for (var raw : items) {
                var entry = raw.getAsJsonObject();
                if (id.equals(entry.get("id").getAsString())) return entry.get("value");
            }
            return null;
        }
        return node.values.get(key);
    }

    String inputType(Node node, String key) {
        if (node.kind.equals(DollSubroutines.CALL)) {
            var spec = callSpec(node);
            return spec == null ? "" : spec.inputType(key);
        }
        if (node.kind.equals("start")) return "";
        if (node.kind.equals("end")) {
            var sub = activeSubroutine();
            if (sub == null || !key.startsWith("out:")) return "";
            var id = key.substring(4);
            for (var p : sub.outputs) if (p.id().equals(id)) return p.type();
            return "";
        }
        if (node.kind.equals(DollOperations.COMPARE)) return node.value("type");
        if (node.definition().sensor()) return DollSensors.input(node.kind, key);
        if (node.kind.equals(DollVariables.SET)) {
            if (!key.equals("value")) return "";
            var declaration = targetDeclaration(node);
            return declaration == null ? "" : declaration.type();
        }
        if (node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.LIST))
            return key.startsWith("item:") ? node.value("element") : "";
        if (node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.POSITION) && key.equals("base")) return "position";
        var field = node.definition().fields().stream().filter(f -> f.key().equals(key)).findFirst().orElse(null);
        if (field == null) return "";
        if (field.type().equals("list")) return "list<" + node.value("element") + ">";
        if (field.type().isEmpty() && node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.APPEND) && key.equals("value"))
            return node.value("element");
        return switch (field.type()) {
            case "decimal", "integer" -> "number";
            default -> field.type();
        };
    }

    String outputType(Node node, String key) {
        if (node.kind.equals(DollSubroutines.CALL)) {
            var spec = callSpec(node);
            return spec == null ? "" : spec.outputType(key);
        }
        if (node.kind.equals("start")) {
            var sub = activeSubroutine();
            if (sub == null) return "";
            if (key.equals("index")) return "number";
            if (key.startsWith("in:")) {
                var id = key.substring(3);
                for (var p : sub.inputs) if (p.id().equals(id)) return p.type();
            }
            return "";
        }
        if (node.kind.equals("end")) return "";
        if (node.kind.equals(DollVariables.READ)) {
            var declaration = declaration(node);
            return declaration == null ? "" : declaration.type();
        }
        if (node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.LIST)
                || node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.APPEND))
            return "list<" + node.value("element") + ">";
        if (node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.GET)) return node.value("element");
        return node.definition().outputs().stream().filter(output -> output.key().equals(key))
                .map(Output::type).findFirst().orElse("");
    }

    static int rowCount(Node node) {
        var def = node.definition();
        if (node.kind.equals(DollSubroutines.CALL)) return Math.max(0, node.callRows);
        if (def.sensor()) return Math.max(1, def.fields().size());
        if (def.endpoint()) return 0;
        if (node.kind.equals(DollVariables.SET)) return 2;
        if (node.kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.LIST)) {
            var items = node.values.getAsJsonArray("items");
            return items == null ? 0 : items.size();
        }
        return def.fields().stream().filter(field -> !field.config()).toList().size();
    }

    static double height(Node node) {
        var def = node.definition();
        if (node.kind.equals(DollFlow.CONDITION)) return 158;
        if (node.kind.equals(DollFlow.MERGE)) return 104;
        if (def.endpoint()) return def.height();
        if (def.variable()) return 120;
        int rows = rowCount(node), outputs = node.kind.equals(DollSubroutines.CALL) ? node.callOutputs : def.outputs().size();
        if (def.value()) return 44 + rows * 33 + outputs * 28 + 8;
        return 87 + rows * 33 + outputs * 30 + (outputs > 0 && node.kind.equals(DollSubroutines.CALL) ? 7 : 0);
    }

    static double rowY(Node node, int index) {
        return node.y + (node.definition().value() ? 40 + index * 33 : 54 + index * 33);
    }

    static double outputY(Node node, int index) {
        if (node.definition().value()) return node.y + 44 + rowCount(node) * 33 + index * 28 + 4;
        return node.y + 62 + rowCount(node) * 33 + index * 30;
    }

    void define(DollVariables.Declaration declaration) {
        var node = node(declaration.id());
        String name = declaration.name().strip();
        if (name.isEmpty() || DollTaskGraph.bytes(name) > 128) throw new IllegalArgumentException("variable_name");
        if (declarations().stream().anyMatch(d -> !d.id().equals(node.id) && name.equals(d.name())))
            throw new IllegalArgumentException("variable_duplicate");
        for (var reader : readers(node.id)) checkOutputs(reader, declaration.type());
        for (var writer : writers(node.id)) checkWriter(writer, declaration.type(), true);
        boolean local = activeSubroutine() != null;
        var fields = new DollVariables.Declaration(declaration.id(), name, declaration.type(),
                local ? false : declaration.parameter(), declaration.initial(), local).fields();
        DollVariables.Declaration.read(node.id, fields, true, d -> true, local);
        remember();
        if (Set.of("boolean", "list<boolean>").contains(declaration.type())) version = Math.max(version, DollTaskGraph.CONDITIONAL_VERSION);
        node.values.keySet().clear(); fields.entrySet().forEach(e -> node.values.add(e.getKey(), e.getValue()));
    }

    void bind(Node reader, String id) {
        var source = declarationNode(id);
        if (source == null || !source.kind.equals(DollVariables.DECLARE)) throw new IllegalArgumentException("variable_ref");
        checkOutputs(reader, source.value("type"));
        remember(); reader.values.addProperty("ref", id);
    }

    void setTarget(Node set, String id) {
        var source = declarationNode(id);
        if (set == null || !set.kind.equals(DollVariables.SET) || source == null || !source.kind.equals(DollVariables.DECLARE))
            throw new IllegalArgumentException("variable_ref");
        checkWriter(set, source.value("type"), false);
        remember(); set.values.addProperty("ref", id);
    }

    void disconnect(String node, String key) {
        remember();
        edges.removeIf(edge -> edge.to().equals(node) && edge.input().equals(key));
    }

    private void checkOutputs(Node reader, String type) {
        for (var edge : edges) if (edge.from().equals(reader.id) && !edge.type().equals(type))
            throw new IllegalArgumentException("variable_linked:" + edge.to());
    }

    private void checkWriter(Node writer, String type, boolean declarationChange) {
        var edge = connection(writer.id, "value");
        if (edge != null && !edge.type().equals(type)) throw new IllegalArgumentException("variable_linked:" + writer.id);
        var raw = writer.values.get("value");
        if (raw == null) return;
        try { DollValue.read(type, raw, true, dim -> true); }
        catch (IllegalArgumentException error) { throw new IllegalArgumentException("variable_linked:" + writer.id); }
    }

    void delete(String id, String edge) {
        if (edge == null && (!readers(id).isEmpty() || !writers(id).isEmpty()))
            throw new IllegalArgumentException("variable_used");
        remember();
        if (edge != null) edges.removeIf(e -> e.id().equals(edge));
        else {
            var selected = node(id);
            var removed = selected != null && selected.definition().paired() ? Set.of(id, selected.value("pair")) : Set.of(id);
            nodes.removeIf(n -> removed.contains(n.id));
            edges.removeIf(e -> removed.contains(e.from()) || removed.contains(e.to()));
        }
    }

    record PortPlan(String id, String name, String type, String source, boolean cloned) { }
    record ExtractionPreview(String name, List<String> selected, List<PortPlan> inputs, List<PortPlan> outputs,
                             List<String> conflicts, int oldCost, int newCost) {
        boolean ok() { return conflicts.isEmpty(); }
    }

    ExtractionPreview previewExtraction(Set<String> selection) {
        int oldCost = 0;
        try { var doc = DollTaskGraph.stored(json(), false);
            oldCost = activeSubroutine() == null ? doc.price() : (doc.subroutine(activeSub) != null ? doc.subroutine(activeSub).program().price() : doc.price());
        } catch (RuntimeException ignored) { }
        var copy = read(json());
        copy.activeSub = activeSub; copy.syncCanvas();
        List<PortPlan> inputs = List.of(), outputs = List.of();
        try {
            var call = copy.extractSubroutine(selection, "预览组合");
            var sub = copy.subroutine(call.value("ref"));
            var planIn = new ArrayList<PortPlan>();
            for (var p : sub.inputs) planIn.add(new PortPlan(p.id(), p.name(), p.type(), "", false));
            var planOut = new ArrayList<PortPlan>();
            for (var p : sub.outputs) planOut.add(new PortPlan(p.id(), p.name(), p.type(), "", false));
            inputs = List.copyOf(planIn); outputs = List.copyOf(planOut);
        } catch (IllegalArgumentException conflict) {
            return new ExtractionPreview("", List.copyOf(selection), List.of(), List.of(),
                    List.of(conflict.getMessage() == null ? "extract_failed" : conflict.getMessage()), oldCost, oldCost);
        }
        int newCost = oldCost;
        try {
            var doc = DollTaskGraph.stored(copy.json(), false);
            newCost = copy.activeSubroutine() == null ? doc.price() : (doc.subroutine(copy.activeSub) != null ? doc.subroutine(copy.activeSub).program().price() : doc.price());
        } catch (RuntimeException ignored) { }
        return new ExtractionPreview("", List.copyOf(selection), inputs, outputs, List.of(), oldCost, newCost);
    }

    Node extractSubroutine(Set<String> selection, String title) {
        String newName = title == null ? "" : title.strip();
        if (newName.isEmpty() || DollTaskGraph.bytes(newName) > 128 || newName.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("sub_name");
        if (subroutines.stream().anyMatch(sub -> sub.name.equals(newName))) throw new IllegalArgumentException("sub_name");
        if (selection == null || selection.isEmpty()) throw new IllegalArgumentException("extract_empty");
        var byId = new HashMap<String, Node>();
        for (var n : nodes) byId.put(n.id, n);
        for (var id : selection) {
            var node = byId.get(id);
            if (node == null) throw new IllegalArgumentException("extract_missing:" + id);
            if (node.kind.equals("start") || node.kind.equals("end")) throw new IllegalArgumentException("extract_endpoint:" + id);
            if (node.kind.equals(DollVariables.DECLARE)) throw new IllegalArgumentException("extract_scope:" + id);
        }
        var flowKinds = Set.of("move", DollVariables.SET, DollFlow.CONDITION, DollFlow.MERGE, DollSubroutines.CALL);
        var moved = new java.util.LinkedHashSet<String>(selection);
        var shared = new HashSet<String>();
        boolean changed;
        do {
            changed = false;
            for (String id : new ArrayList<>(moved)) {
                var node = byId.get(id);
                if (flowKinds.contains(node.kind)) continue;
                boolean outward = edges.stream().anyMatch(e -> !e.type().equals("flow") && e.from().equals(id) && !moved.contains(e.to()));
                if (outward) { moved.remove(id); shared.add(id); changed = true; }
            }
        } while (changed);
        var flow = new LinkedHashSet<String>();
        for (var id : moved) if (flowKinds.contains(byId.get(id).kind)) flow.add(id);
        if (flow.isEmpty()) throw new IllegalArgumentException("extract_work");
        // Condition and merge belong to the same region.
        for (var id : flow) {
            var node = byId.get(id);
            if (node.kind.equals(DollFlow.CONDITION) || node.kind.equals(DollFlow.MERGE)) {
                String pair = node.value("pair");
                if (!flow.contains(pair)) throw new IllegalArgumentException("extract_half_branch:" + id + ":" + pair);
            }
        }
        var flowIn = new ArrayList<Edge>();
        var flowOut = new ArrayList<Edge>();
        for (var e : edges) if (e.type().equals("flow")) {
            boolean from = flow.contains(e.from()), to = flow.contains(e.to());
            if (!from && to) flowIn.add(e);
            if (from && !to) flowOut.add(e);
        }
        if (flowIn.size() != 1) throw new IllegalArgumentException("extract_entry:" + flowIn.size());
        if (flowOut.size() != 1) throw new IllegalArgumentException("extract_exit:" + flowOut.size());
        var entry = flowIn.getFirst();
        var exit = flowOut.getFirst();
        // All flow nodes must be one connected region from entry to exit.
        var reached = new HashSet<String>();
        var pending = new ArrayDeque<String>(); pending.add(entry.to());
        while (!pending.isEmpty()) {
            String id = pending.remove();
            if (!reached.add(id)) continue;
            for (var e : edges) if (e.type().equals("flow") && e.from().equals(id) && flow.contains(e.to())) pending.add(e.to());
        }
        if (!reached.equals(flow)) throw new IllegalArgumentException("extract_disconnected:" + entry.to());
        if (activeSubroutine() != null) {
            for (var n : flow) {
                var node = byId.get(n);
                if (!node.kind.equals(DollVariables.SET)) continue;
                var decl = declaration(node(node.value("ref")));
                if (decl != null && decl.local()) throw new IllegalArgumentException("extract_local_scope:" + n);
            }
        }
        var boundaryIn = new ArrayList<Edge>();
        var boundaryOut = new ArrayList<Edge>();
        for (var e : edges) if (!e.type().equals("flow")) {
            boolean from = moved.contains(e.from()), to = moved.contains(e.to());
            if (!from && to) boundaryIn.add(e);
            if (from && !to) boundaryOut.add(e);
        }
        var subIdBase = subroutines.size() + 1;
        String newId; int counter = subIdBase;
        do { newId = "sub" + counter++; } while (subroutine(newId) != null);

        // Classify external sources: clone timing-sensitive expressions or promote pure/stable values.
        var dataWires = new HashMap<String, List<Edge>>();
        for (var e : edges) if (!e.type().equals("flow")) dataWires.computeIfAbsent(e.to(), ignored -> new ArrayList<>()).add(e);
        var writes = new HashSet<String>();
        for (var id : flow) {
            var node = byId.get(id);
            if (node.kind.equals(DollVariables.SET)) writes.add(node.value("ref"));
        }
        record SourceGroup(String key, String source, String output, String type, List<Edge> targets,
                           boolean cloned, Set<String> subtree, boolean read) { }
        var groups = new LinkedHashMap<String, List<Edge>>();
        for (var e : boundaryIn) groups.computeIfAbsent(e.from() + "\u0000" + e.output() + "\u0000" + e.type(), ignored -> new ArrayList<>()).add(e);
        var sourcePlans = new ArrayList<SourceGroup>();
        for (var entryGroup : groups.entrySet()) {
            var firstEdge = entryGroup.getValue().getFirst();
            var sourceNode = byId.get(firstEdge.from());
            boolean clone = false, hasRead = false;
            var subtree = new java.util.LinkedHashSet<String>();
            var stack = new ArrayDeque<String>(); stack.add(firstEdge.from());
            boolean cloneable = true;
            while (!stack.isEmpty()) {
                String id = stack.remove();
                if (!subtree.add(id)) continue;
                var node = byId.get(id);
                if (flowKinds.contains(node.kind) || node.kind.equals("start") || node.kind.equals("end")
                        || node.kind.equals(DollVariables.DECLARE)) { cloneable = false; continue; }
                if (DollSensors.KINDS.contains(node.kind)) clone = true;
                if (node.kind.equals(DollVariables.READ)) hasRead = true;
                for (var wire : dataWires.getOrDefault(id, List.of())) {
                    if (moved.contains(wire.from())) { cloneable = false; continue; }
                    stack.add(wire.from());
                }
            }
            if (!cloneable) { clone = false; hasRead = false; }
            if (hasRead) {
                boolean written = false;
                for (var id : subtree) {
                    var node = byId.get(id);
                    if (node.kind.equals(DollVariables.READ) && writes.contains(node.value("ref"))) written = true;
                }
                clone = written;
            }
            sourcePlans.add(new SourceGroup(entryGroup.getKey(), firstEdge.from(), firstEdge.output(), firstEdge.type(),
                    entryGroup.getValue(), clone, subtree, hasRead));
        }
        var outputsGrouped = new LinkedHashMap<String, List<Edge>>();
        for (var e : boundaryOut) outputsGrouped.computeIfAbsent(e.from() + "\u0000" + e.output() + "\u0000" + e.type(), ignored -> new ArrayList<>()).add(e);

        remember();
        String before = json();
        try {
            var sub = new Subroutine(newId, newName, List.of(), List.of());
            var subNodes = new ArrayList<Node>();
            var subEdges = new ArrayList<Edge>();
            var inputs = new ArrayList<PortDef>();
            var outputs = new ArrayList<PortDef>();
            var usedInputNames = new HashSet<String>(); var usedOutputNames = new HashSet<String>();
            var usedPortIds = new HashSet<String>();
            int portCounter = 1;
            // New subgraph start/end.
            double minX = nodes.stream().filter(n -> moved.contains(n.id)).mapToDouble(n -> n.x).min().orElse(0);
            double minY = nodes.stream().filter(n -> moved.contains(n.id)).mapToDouble(n -> n.y).min().orElse(0);
            double maxY = nodes.stream().filter(n -> moved.contains(n.id)).mapToDouble(n -> n.y + height(n)).max().orElse(100);
            var startNode = new Node("start", "start", minX + 180, minY - 160, new JsonObject());
            var endNode = new Node("end", "end", minX + 180, maxY + 120, new JsonObject());
            subNodes.add(startNode);
            for (var n : nodes) if (moved.contains(n.id)) subNodes.add(n);
            var cloneMap = new HashMap<String, String>();
            var clonedEdgesAdded = new HashSet<String>();
            var cloneNodes = new ArrayList<Node>();
            var callValues = new JsonObject();
            callValues.addProperty("ref", newId); callValues.addProperty("mode", "once");
            var parentNewEdges = new ArrayList<Edge>();
            var removedEdges = new HashSet<String>();
            removedEdges.add(entry.id()); removedEdges.add(exit.id());
            for (var e : boundaryIn) removedEdges.add(e.id());
            for (var e : boundaryOut) removedEdges.add(e.id());
            var callNodeId = "call"; int callN = 1;
            while (byId.containsKey(callNodeId)) callNodeId = "call" + (++callN);
            var callNode = new Node(callNodeId, DollSubroutines.CALL, Math.round(minX), Math.round(maxY + 80), callValues);
            // Promotions and clones for incoming values.
            for (var plan : sourcePlans) {
                String sourceText = null;
                var sourceNode = byId.get(plan.source());
                if (sourceNode.kind.equals(DollVariables.READ)) {
                    var decl = declaration(sourceNode);
                    if (decl != null) sourceText = decl.name();
                }
                if (!plan.cloned()) {
                    String portId; do { portId = "in" + portCounter++; } while (!usedPortIds.add(portId));
                    String baseName = sourceText;
                    if (baseName == null || baseName.isBlank()) {
                        var targetNode = byId.get(plan.targets().getFirst().to());
                        baseName = "参数";
                        for (var row : rows(targetNode)) if (row.key().equals(plan.targets().getFirst().input())) { baseName = row.label(); break; }
                    }
                    String portName = baseName.strip(); if (portName.isEmpty()) portName = "参数";
                    int suffix = 2; String unique = portName;
                    while (!usedInputNames.add(unique)) unique = portName + suffix++;
                    inputs.add(new PortDef(portId, unique, plan.type()));
                    parentNewEdges.add(new Edge(newEdgeId(parentNewEdges, "e"), plan.source(), plan.output(), callNodeId,
                            DollSubroutines.inputKey(portId), plan.type()));
                    for (var e : plan.targets()) {
                        subEdges.add(new Edge(newEdgeId(subEdges, "s"), "start", DollSubroutines.inputKey(portId),
                                e.to(), e.input(), e.type()));
                        var targetNode = byId.get(e.to());
                        var raw = targetNode.values.get(e.input());
                        if (raw != null && !callValues.has(DollSubroutines.inputKey(portId))) {
                            var backup = manualBackup(targetNode, e.input(), raw, e.type());
                            if (backup != null) callValues.add(DollSubroutines.inputKey(portId), backup);
                        }
                        targetNode.values.remove(e.input());
                    }
                } else {
                    // Clone the pure dependency subtree once into the subroutine; per-step evaluation keeps sampling timing.
                    var ordered = new java.util.ArrayList<String>();
                    var visit = new ArrayDeque<String>(); visit.add(plan.source());
                    var seen = new HashSet<String>();
                    while (!visit.isEmpty()) {
                        String id = visit.remove();
                        if (!seen.add(id)) continue;
                        ordered.add(id);
                        for (var wire : dataWires.getOrDefault(id, List.of())) visit.add(wire.from());
                    }
                    java.util.Collections.reverse(ordered);
                    for (var originalId : ordered) {
                        if (!cloneMap.containsKey(originalId)) {
                            var original = byId.get(originalId);
                            String cloneId = "c" + (cloneMap.size() + 1) + "_" + originalId;
                            while (byId.containsKey(cloneId) || cloneId.length() > 64) cloneId = "c" + (cloneMap.size() + 1) + "_" + cloneMap.size();
                            cloneMap.put(originalId, cloneId);
                            var copyNode = new Node(cloneId, original.kind, original.x, original.y, original.values.deepCopy());
                            copyNode.legacy = original.legacy == null ? null : original.legacy.deepCopy();
                            cloneNodes.add(copyNode);
                        }
                    }
                    for (var originalId : ordered) {
                        if (!plan.subtree().contains(originalId)) continue;
                        var original = byId.get(originalId);
                        for (var wire : edges) if (!wire.type().equals("flow") && wire.from().equals(originalId)
                                && cloneMap.containsKey(wire.to()) && plan.subtree().contains(wire.to())
                                && clonedEdgesAdded.add(wire.id()))
                            subEdges.add(new Edge(newEdgeId(subEdges, "s"), cloneMap.get(originalId), wire.output(),
                                    cloneMap.get(wire.to()), wire.input(), wire.type()));
                    }
                    String clonedRoot = cloneMap.get(plan.source());
                    for (var e : plan.targets()) {
                        subEdges.add(new Edge(newEdgeId(subEdges, "s"), clonedRoot, plan.output(), e.to(), e.input(), e.type()));
                        byId.get(e.to()).values.remove(e.input());
                    }
                }
            }
            for (var n : cloneNodes) subNodes.add(n);
            // Original internal edges.
            for (var e : edges) if (moved.contains(e.from()) && moved.contains(e.to())) {
                subEdges.add(e);
            }
            // Boundary flow connections.
            subEdges.add(new Edge(newEdgeId(subEdges, "s"), "start", "next", entry.to(), entry.input(), "flow"));
            subEdges.add(new Edge(newEdgeId(subEdges, "s"), exit.from(), exit.output(), "end", "in", "flow"));
            // External outputs become named return ports.
            for (var groupEntry : outputsGrouped.entrySet()) {
                var first = groupEntry.getValue().getFirst();
                String portId; do { portId = "out" + portCounter++; } while (!usedPortIds.add(portId));
                var sourceNode = byId.get(first.from());
                String baseName = null;
                if (sourceNode.kind.equals(DollSubroutines.CALL)) {
                    var spec = callSpec(sourceNode);
                    var defn = spec == null ? null : definition(spec.defId());
                    if (defn != null && first.output().startsWith("out:")) {
                        var port = defn.output(first.output().substring(4));
                        if (port != null) baseName = port.name();
                    }
                }
                if (baseName == null) {
                    var targetNode = byId.get(first.to());
                    var label = targetNode == null ? "" : targetInputLabel(targetNode, first.input());
                    baseName = label.isBlank() ? sourceNode.definition().title() + "结果" : label;
                }
                String unique = baseName; int suffix = 2;
                while (!usedOutputNames.add(unique)) unique = baseName + suffix++;
                outputs.add(new PortDef(portId, unique, first.type()));
                subEdges.add(new Edge(newEdgeId(subEdges, "s"), first.from(), first.output(), "end",
                        DollSubroutines.outputKey(portId), first.type()));
                for (var e : groupEntry.getValue()) {
                    parentNewEdges.add(new Edge(newEdgeId(parentNewEdges, "e"), callNodeId, DollSubroutines.outputKey(portId),
                            e.to(), e.input(), e.type()));
                }
            }
            subNodes.add(endNode);
            sub.inputs = List.copyOf(inputs); sub.outputs = List.copyOf(outputs);
            sub.nodes.addAll(subNodes); sub.edges.addAll(subEdges);
            subroutines.add(sub);
            // Apply parent edits atomically.
            nodes.removeIf(n -> moved.contains(n.id));
            edges.removeIf(e -> removedEdges.contains(e.id()) || moved.contains(e.from()) || moved.contains(e.to()));
            nodes.add(callNode);
            edges.add(new Edge(newEdgeId(edges, "e"), entry.from(), entry.output(), callNodeId, "in", "flow"));
            edges.add(new Edge(newEdgeId(edges, "e"), callNodeId, "next", exit.to(), exit.input(), "flow"));
            edges.addAll(parentNewEdges);
            version = Math.max(version, DollTaskGraph.SUBROUTINE_VERSION);
            refreshCallCache(); previewDirty = true; previewDocumentSource = ""; previewDocument = null;
            try { DollTaskGraph.stored(json(), false); }
            catch (RuntimeException invalid) { restore(before); throw invalid; }
            return callNode;
        } catch (RuntimeException failure) {
            restore(before);
            throw failure;
        }
    }

    private String newEdgeId(List<Edge> target, String prefix) {
        int n = Math.max(target.size(), edges.size()) + 1;
        while (true) {
            String id = prefix + n;
            boolean used = false;
            for (var e : target) if (e.id().equals(id)) { used = true; break; }
            if (!used) for (var e : edges) if (e.id().equals(id)) { used = true; break; }
            if (!used) return id;
            n++;
        }
    }
    private String targetInputLabel(Node node, String key) {
        for (var row : rows(node)) if (row.key().equals(key)) return row.label();
        return "";
    }
    private static com.google.gson.JsonElement manualBackup(Node node, String key, com.google.gson.JsonElement raw, String type) {
        try { DollValue.read(type, raw, false, dim -> true); return raw.deepCopy(); }
        catch (IllegalArgumentException ignored) { }
        if (node.kind.equals("move") && key.equals("target") && raw instanceof JsonObject target) {
            try {
                var address = com.bitsson.gensokyou.ritual.doll.DollWorldTarget.read(target);
                return new DollValue.Position(address.dimension(), DollValue.number(Integer.toString(address.pos().getX())),
                        DollValue.number(Integer.toString(address.pos().getY())),
                        DollValue.number(Integer.toString(address.pos().getZ()))).json();
            } catch (RuntimeException ignored) { }
        }
        return null;
    }

    Node node(String id) { return nodes.stream().filter(n -> n.id.equals(id)).findFirst().orElse(null); }
    List<String> steps() {
        if (actualSteps != null && activeSub.isEmpty()) return actualSteps;
        if (version >= DollTaskGraph.CONDITIONAL_VERSION && document() != null) {
            var doc = document();
            var sub = activeSubroutine();
            if (sub != null) {
                var graph = doc.subroutine(sub.id);
                if (graph != null) return graph.steps().stream().map(DollOperations.Step::node).toList();
            }
            return doc.steps().stream().map(DollOperations.Step::node).toList();
        }
        List<String> ordered = new ArrayList<>();
        nodes.stream().filter(n -> n.kind.equals("start")).findFirst().ifPresent(n -> flowOrder(n.id, new HashSet<>(), ordered));
        return ordered;
    }
    int stepOf(String id) {
        int index = steps().indexOf(id);
        return index < 0 ? 0 : index + 1;
    }
    private void flowOrder(String id, Set<String> visited, List<String> ordered) {
        if (!visited.add(id)) return;
        Node current = node(id); if (current == null) return;
        if (!current.definition().endpoint() && !current.definition().value() && !current.kind.equals(DollFlow.MERGE)) ordered.add(id);
        edges.stream().filter(e -> e.type().equals("flow") && e.from().equals(id)).forEach(e -> flowOrder(e.to(), visited, ordered));
    }

    Node make(String kind, double x, double y, String id) {
        var definition = DEFINITIONS.get(kind);
        JsonObject values = new JsonObject();
        for (Field field : definition.fields()) if (field.initial() != null) values.add(field.key(), field.initial().deepCopy());
        if (version >= 3 && kind.equals("move")) values.addProperty("target", "");
        if (kind.equals(DollSubroutines.CALL)) version = Math.max(version, DollTaskGraph.SUBROUTINE_VERSION);
        else if (definition.paired() || DollOperations.LOGIC.contains(kind)) version = DollTaskGraph.CONDITIONAL_VERSION;
        else if (definition.sensor()) version = Math.max(version, DollTaskGraph.SENSOR_VERSION);
        else if (definition.operation() || kind.equals(DollVariables.SET)) version = Math.max(version, DollTaskGraph.OPERATIONS_VERSION);
        else if (definition.variable()) version = Math.max(version, DollTaskGraph.VARIABLE_VERSION);
        if (kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.LIST)) {
            values.addProperty("element", "number");
            values.add("items", new JsonArray());
        }
        if (kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.APPEND)
                || kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.LENGTH)
                || kind.equals(com.bitsson.gensokyou.ritual.doll.DollOperations.GET)) values.addProperty("element", "number");
        if (kind.equals(DollSubroutines.CALL)) {
            values.addProperty("ref", subroutines.isEmpty() ? "" : subroutines.getFirst().id);
            values.addProperty("mode", "once");
        }
        if (kind.equals(DollVariables.DECLARE)) values = new DollVariables.Declaration("", "", "position", false, null,
                activeSubroutine() != null).fields();
        if (kind.equals(DollVariables.READ)) values.addProperty("ref", "");
        if (id == null) { do { id = "n" + ++serial; } while (node(id) != null); }
        Node node = new Node(id, kind, x, y, values);
        nodes.add(node);
        refreshCallCache(); previewDirty = true;
        return node;
    }

    /** One history entry covers the inserted pair, the split edge and the space below the insertion. */
    Node place(String kind, double x, double y, Edge edge) {
        remember();
        boolean pair = kind.equals(DollFlow.CONDITION);
        if (pair && edge == null) {
            for (var n : nodes) if (n.y < y && n.y + height(n) > y - 24 && Math.abs(x - n.x) < 224)
                y = n.y + height(n) + 38;
            for (var n : nodes) if (n.y >= y && n.y < y + 454 && Math.abs(x - n.x) < 224) n.y += 454;
        }
        if (edge != null) {
            var from = node(edge.from());
            var to = node(edge.to());
            double gap = pair ? 454 : 202;
            y = from.y + height(from) + 38;
            double shift = Math.max(0, y + gap - to.y);
            double threshold = to.y;
            for (var n : nodes) if (n.y >= threshold && n != from) n.y += shift;
            if (DollFlow.SIDES.contains(edge.output())) x = from.x + (edge.output().equals("yes") ? -160 : 160);
            else if (DollFlow.SIDES.contains(edge.input())) x = to.x + (edge.input().equals("yes") ? -160 : 160);
            else x = from.x + (from.definition().width() - DEFINITIONS.get(kind).width()) / 2;
        }
        var first = make(kind, Math.round(x), Math.round(y), null);
        var last = first;
        if (pair) {
            last = make(DollFlow.MERGE, first.x, first.y + 308, null);
            first.values.addProperty("pair", last.id); last.values.addProperty("pair", first.id);
            for (var side : DollFlow.SIDES) addFlow(first.id, side, last.id, side);
        }
        if (edge != null) {
            edges.remove(edge);
            addFlow(edge.from(), edge.output(), first.id, "in");
            addFlow(last.id, "next", edge.to(), edge.input());
        }
        return first;
    }

    private void addFlow(String from, String output, String to, String input) {
        do { serial++; } while (edges.stream().anyMatch(e -> e.id().equals("e" + serial)));
        edges.add(new Edge("e" + serial, from, output, to, input, "flow"));
    }
    static DollGraph example() {
        DollGraph graph = new DollGraph(); graph.name = "给东炉备料";
        graph.make("start", 312, -18, "start");
        var take = graph.make("take", 270, 95, "take");
        var put = graph.make("put", 270, take.y + height(take) + 38, "put");
        graph.make("end", 297, put.y + height(put) + 20, "end");
        graph.make("binding", 20, 125, "binding");
        graph.edges.addAll(List.of(new Edge("e1", "start", "next", "take", "in", "flow"), new Edge("e2", "take", "next", "put", "in", "flow"),
                new Edge("e3", "put", "next", "end", "in", "flow"), new Edge("e4", "binding", "target", "take", "target", "target"), new Edge("e5", "take", "count", "put", "count", "number")));
        return graph;
    }
    static DollGraph blank() {
        DollGraph graph = new DollGraph(); graph.name = "未命名任务";
        graph.make("start", 275, 35, "start"); graph.make("end", 260, 370, "end"); return graph;
    }
    static DollGraph liveBlank() { DollGraph graph = read(com.bitsson.gensokyou.ritual.doll.DollTaskGraph.blank()); return graph; }
    static DollGraph moveExample(net.minecraft.resources.ResourceLocation dimension, net.minecraft.core.BlockPos core) {
        DollGraph graph = liveBlank();
        graph.name = "";
        Node move = graph.make("move", 240, 180, "move");
        move.values.add("target", new com.bitsson.gensokyou.ritual.doll.DollWorldTarget(dimension, core, null).json());
        graph.node("end").y = 380;
        graph.edges.addAll(List.of(new Edge("e1", "start", "next", "move", "in", "flow"), new Edge("e2", "move", "next", "end", "in", "flow")));
        return graph;
    }
    static DollGraph read(String source) {
        if (source == null || source.isBlank()) return blank();
        try {
            JsonObject root = JsonParser.parseString(source).getAsJsonObject();
            if (root.has("nodes")) return readV2(root);
            DollGraph graph = new DollGraph(); graph.name = string(root, "name", "");
            Node start = graph.make("start", 312, -18, "start");
            JsonArray steps = root.get("steps") instanceof JsonArray array ? array : new JsonArray();
            Node end = graph.make("end", 297, 160 + steps.size() * 215, "end");
            graph.importLane(steps, start.id, "next", end.id, 270, 95, 0);
            return graph;
        } catch (RuntimeException error) {
            DollGraph graph = blank(); graph.importIssue = "import_failed"; return graph;
        }
    }
    private void importLane(JsonArray lane, String previous, String output, String destination, int x, int y, int depth) {
        if (depth > 16 || nodes.size() > 4096) { importIssue = "import_limit"; return; }
        int index = 0;
        for (JsonElement entry : lane) {
            if (!(entry instanceof JsonObject old)) { importIssue = "import_failed"; continue; }
            String kind = string(old, "op", "");
            if (!DEFINITIONS.containsKey(kind)) { importIssue = "import_unknown"; continue; }
            Node next = make(kind, x, y + index++ * 215, null); next.legacy = old.deepCopy();
            for (Field field : next.definition().fields()) if (old.has(field.key())) next.values.add(field.key(), old.get(field.key()).deepCopy());
            if (old.has("id") && next.values.has("item")) next.values.add("item", old.get("id").deepCopy());
            if (old.has("ticks")) next.values.addProperty("count", Math.max(0.05, old.get("ticks").getAsDouble() / 20));
            if (old.has("times")) next.values.add("count", old.get("times").deepCopy());
            if (old.has("dx")) next.values.addProperty("target", string(old, "dx", "0") + ", " + string(old, "dy", "0") + ", " + string(old, "dz", "0"));
            edges.add(new Edge("e" + ++serial, previous, output, next.id, "in", "flow"));
            if (kind.equals("repeat")) {
                JsonArray body = old.get("body") instanceof JsonArray a ? a : new JsonArray();
                Node bodyEnd = make("end", x + 285, next.y + Math.max(1, body.size()) * 215, null);
                importLane(body, next.id, "body", bodyEnd.id, x + 285, (int) next.y + 110, depth + 1);
            }
            previous = next.id; output = kind.equals("repeat") ? "after" : "next";
        }
        Node end = node(destination); if (end != null) end.y = Math.max(end.y, y + index * 215);
        edges.add(new Edge("e" + ++serial, previous, output, destination, "in", "flow"));
    }
    private static DollGraph readV2(JsonObject root) {
        DollGraph graph = new DollGraph(); graph.name = string(root, "name", ""); graph.mode = string(root, "mode", "once");
        graph.version = root.has("version") ? root.get("version").getAsInt() : 2;
        if (root.get("serial") instanceof JsonPrimitive serial && serial.isNumber())
            graph.serial = Math.clamp(serial.getAsInt(), 10, Integer.MAX_VALUE - 1000);
        graph.importIssue = string(root, "importIssue", "");
        if (root.has("subroutines") && root.get("subroutines").isJsonArray()) {
            for (JsonElement raw : root.getAsJsonArray("subroutines")) {
                JsonObject entry = raw.getAsJsonObject();
                String id = entry.get("id").getAsString();
                if (graph.subroutine(id) != null) throw new IllegalArgumentException("Invalid subroutine");
                graph.subroutines.add(new Subroutine(id, entry.get("name").getAsString(),
                        readPorts(entry.getAsJsonArray("inputs")), readPorts(entry.getAsJsonArray("outputs"))));
            }
        }
        readNodes(graph, root.getAsJsonArray("nodes"), graph.nodes);
        readEdges(root.getAsJsonArray("edges"), graph.edges);
        if (root.has("subroutines") && root.get("subroutines").isJsonArray()) {
            int index = 0;
            for (JsonElement raw : root.getAsJsonArray("subroutines")) {
                JsonObject entry = raw.getAsJsonObject();
                var sub = graph.subroutines.get(index++);
                readNodes(graph, entry.getAsJsonArray("nodes"), sub.nodes);
                readEdges(entry.getAsJsonArray("edges"), sub.edges);
            }
        }
        graph.refreshCallCache();
        return graph;
    }
    private static List<PortDef> readPorts(JsonArray array) {
        var result = new ArrayList<PortDef>();
        for (var raw : array) {
            var p = raw.getAsJsonObject();
            result.add(new PortDef(p.get("id").getAsString(), p.get("name").getAsString(), p.get("type").getAsString()));
        }
        return List.copyOf(result);
    }
    private static void readNodes(DollGraph graph, JsonArray nodes, List<Node> target) {
        for (JsonElement entry : nodes) {
            JsonObject n = entry.getAsJsonObject(); String kind = n.get("kind").getAsString();
            String id = n.get("id").getAsString();
            if (!DEFINITIONS.containsKey(kind) || target.size() >= 4096 || target.stream().anyMatch(node -> node.id.equals(id)))
                throw new IllegalArgumentException("Invalid graph node");
            double x = finite(n.get("x")), y = finite(n.get("y"));
            Node node;
            if (graph.version >= DollTaskGraph.CONDITIONAL_VERSION) {
                // Keep absent manual backups and the original coordinate tokens within the graph byte budget.
                node = new Node(id, kind, x, y, n.getAsJsonObject("values"));
                node.savedX = n.get("x").getAsNumber(); node.savedY = n.get("y").getAsNumber();
            } else {
                node = new Node(id, kind, x, y, new JsonObject());
                if (n.get("values") instanceof JsonObject values) for (var value : values.entrySet()) node.values.add(value.getKey(), value.getValue().deepCopy());
            }
            if (n.get("legacy") instanceof JsonObject legacy) node.legacy = legacy.deepCopy();
            target.add(node);
        }
    }
    private static void readEdges(JsonArray edges, List<Edge> target) {
        for (JsonElement entry : edges) {
            JsonObject e = entry.getAsJsonObject(); JsonArray from = e.getAsJsonArray("from"), to = e.getAsJsonArray("to");
            target.add(new Edge(e.get("id").getAsString(), from.get(0).getAsString(), from.get(1).getAsString(),
                    to.get(0).getAsString(), to.get(1).getAsString(), e.get("type").getAsString()));
        }
    }
    private static double finite(JsonElement value) { double number = value.getAsDouble(); if (!Double.isFinite(number)) throw new IllegalArgumentException("Invalid coordinate"); return number; }
    private static String string(JsonObject object, String key, String fallback) { return object.get(key) instanceof JsonPrimitive p ? p.getAsString() : fallback; }
    private static JsonArray jsonNodes(List<Node> list, boolean preserveCoordinates) {
        JsonArray ns = new JsonArray();
        for (Node node : list) {
            JsonObject n = new JsonObject(); n.addProperty("id", node.id); n.addProperty("kind", node.kind);
            n.addProperty("x", preserveCoordinates ? Node.coordinate(node.x, node.savedX) : Double.valueOf(node.x));
            n.addProperty("y", preserveCoordinates ? Node.coordinate(node.y, node.savedY) : Double.valueOf(node.y));
            n.add("values", node.values.deepCopy());
            if (node.legacy != null) n.add("legacy", node.legacy.deepCopy());
            ns.add(n);
        }
        return ns;
    }
    private static JsonArray jsonEdges(List<Edge> list) {
        JsonArray es = new JsonArray();
        for (Edge edge : list) { JsonObject e = new JsonObject(); e.addProperty("id", edge.id()); JsonArray from = new JsonArray(), to = new JsonArray(); from.add(edge.from()); from.add(edge.output()); to.add(edge.to()); to.add(edge.input()); e.add("from", from); e.add("to", to); e.addProperty("type", edge.type()); es.add(e); }
        return es;
    }
    String json() {
        JsonObject root = new JsonObject(); root.addProperty("version", version); root.addProperty("name", name); root.addProperty("mode", mode);
        boolean compact = version >= DollTaskGraph.CONDITIONAL_VERSION;
        if (!compact || serial != 10) root.addProperty("serial", serial);
        if (!importIssue.isEmpty()) root.addProperty("importIssue", importIssue);
        root.add("nodes", jsonNodes(rootNodes, compact)); root.add("edges", jsonEdges(rootEdges));
        if (version >= DollTaskGraph.SUBROUTINE_VERSION || !subroutines.isEmpty()) {
            var subs = new JsonArray();
            for (var sub : subroutines) {
                var entry = new JsonObject(); entry.addProperty("id", sub.id); entry.addProperty("name", sub.name);
                var inputs = new JsonArray(); for (var p : sub.inputs) { var o = new JsonObject(); o.addProperty("id", p.id()); o.addProperty("name", p.name()); o.addProperty("type", p.type()); inputs.add(o); }
                var outputs = new JsonArray(); for (var p : sub.outputs) { var o = new JsonObject(); o.addProperty("id", p.id()); o.addProperty("name", p.name()); o.addProperty("type", p.type()); outputs.add(o); }
                entry.add("inputs", inputs); entry.add("outputs", outputs);
                entry.add("nodes", jsonNodes(sub.nodes, compact)); entry.add("edges", jsonEdges(sub.edges));
                subs.add(entry);
            }
            root.add("subroutines", subs);
        }
        return root.toString();
    }
    void remember() { undo.push(json()); if (undo.size() > 48) undo.removeLast(); redo.clear(); previewDirty = true; }
    boolean canUndo() { return !undo.isEmpty(); }
    boolean canRedo() { return !redo.isEmpty(); }
    void undo() { if (canUndo()) { redo.push(json()); restore(undo.pop()); } }
    void redo() { if (canRedo()) { undo.push(json()); restore(redo.pop()); } }
    void replace(DollGraph next) { remember(); restore(next.json()); }
    private void restore(String json) {
        DollGraph graph = read(json);
        name = graph.name; mode = graph.mode; version = graph.version; serial = graph.serial; importIssue = graph.importIssue;
        rootNodes.clear(); rootNodes.addAll(graph.rootNodes); rootEdges.clear(); rootEdges.addAll(graph.rootEdges);
        subroutines.clear(); subroutines.addAll(graph.subroutines);
        if (!activeSub.isEmpty() && subroutine(activeSub) == null) activeSub = "";
        syncCanvas();
        previewDirty = true; previewDocumentSource = ""; previewDocument = null;
    }
    Subroutine subroutine(String id) {
        if (id == null || id.isEmpty()) return null;
        for (var sub : subroutines) if (sub.id.equals(id)) return sub;
        return null;
    }
    Subroutine activeSubroutine() { return subroutine(activeSub); }
    void syncCanvas() {
        var sub = activeSubroutine();
        if (sub == null) { activeSub = ""; nodes = rootNodes; edges = rootEdges; }
        else { nodes = sub.nodes; edges = sub.edges; }
    }
    boolean openSubroutine(String id) {
        if (!id.isEmpty() && subroutine(id) == null) return false;
        activeSub = id; syncCanvas(); clearSelectionState(); previewDirty = true; previewDocumentSource = ""; previewDocument = null;
        return true;
    }
    private void clearSelectionState() { actualSteps = null; choices.clear(); comparisons.clear(); skipped.clear(); shortCircuits.clear(); }
    Map<String, DollSubroutines.Definition> definitionMap() {
        var result = new LinkedHashMap<String, DollSubroutines.Definition>();
        for (var sub : subroutines) result.put(sub.id, sub.definition());
        return result;
    }
    DollSubroutines.Definition definition(String id) {
        var sub = subroutine(id);
        return sub == null ? null : sub.definition();
    }
    DollSubroutines.CallSpec callSpec(Node node) {
        if (node == null || !node.kind.equals(DollSubroutines.CALL)) return null;
        try { return DollSubroutines.spec(new com.bitsson.gensokyou.ritual.doll.DollTaskGraph.Node(node.id, node.kind, node.x, node.y, node.values), definitionMap()); }
        catch (RuntimeException invalid) { return null; }
    }
    private DollSubroutines.CallSpec activeCallSpec(Node node) { return callSpec(node); }
    void refreshCallCache() {
        var definitions = definitionMap();
        for (var node : allNodes()) {
            if (!node.kind.equals(DollSubroutines.CALL)) continue;
            try {
                var spec = DollSubroutines.spec(new com.bitsson.gensokyou.ritual.doll.DollTaskGraph.Node(node.id, node.kind, node.x, node.y, node.values), definitions);
                node.callRows = spec.inputTypes().size(); node.callOutputs = spec.outputTypes().size();
            } catch (RuntimeException invalid) { node.callRows = 0; node.callOutputs = 0; }
        }
    }
    private int subOutputCount(Node node) {
        if (!node.kind.equals(DollSubroutines.CALL)) return node.definition().outputs().size();
        var spec = callSpec(node);
        return spec == null ? 0 : spec.outputTypes().size();
    }
    private double nodeWidth(Node node, DollGraph.Definition def) { return def.width(); }
    List<Port> ports(Node node) {
        Definition def = node.definition(); List<Port> ports = new ArrayList<>(); double w = def.width(), h = height(node);
        var sub = activeSubroutine();
        var startPorts = new ArrayList<Port>(); var endPorts = new ArrayList<Port>(); var callOut = new ArrayList<Port>();
        if (sub != null && node.kind.equals("start")) {
            int i = 0;
            for (var p : sub.inputs) {
                String type = p.type();
                startPorts.add(new Port(node.id, DollSubroutines.inputKey(p.id()), true, type, p.name(), node.x + w + 12, node.y + 46 + i * 30));
                i++;
            }
            startPorts.add(new Port(node.id, "index", true, "number", "序号", node.x + w + 12, node.y + 46 + i * 30));
        }
        if (sub != null && node.kind.equals("end")) {
            int i = 0;
            for (var p : sub.outputs) {
                endPorts.add(new Port(node.id, DollSubroutines.outputKey(p.id()), false, p.type(), p.name(), node.x + w + 12, node.y + 46 + i * 30));
                i++;
            }
        }
        if (def.call()) {
            var spec = callSpec(node);
            if (spec != null) {
                int index = 0;
                for (var entry : spec.outputTypes().entrySet()) {
                    String portId = entry.getKey().substring(4);
                    String label = portId;
                    var defn = definition(spec.defId());
                    if (defn != null && defn.output(portId) != null) label = defn.output(portId).name();
                    callOut.add(new Port(node.id, entry.getKey(), true, entry.getValue(), label,
                            node.x + w + 12, outputY(node, index++)));
                }
            }
        }
        if (node.kind.equals(DollFlow.MERGE)) {
            for (int i = 0; i < 2; i++) ports.add(new Port(node.id, DollFlow.SIDES.get(i), false, "flow", DollFlow.SIDES.get(i), node.x + w * (i + 1) / 3, node.y + 15));
        } else if (!def.value() && !node.kind.equals("start") && !(sub != null && node.kind.equals("start"))) ports.add(new Port(node.id, "in", false, "flow", "", node.x + w * (node.kind.equals("end") ? .483 : .5), node.y + (def.endpoint() ? h * .15 : 15)));
        if (node.kind.equals("start")) ports.add(new Port(node.id, "next", true, "flow", "", node.x + w * .487, node.y + h * .9));
        else if (!def.endpoint() && !def.value()) {
            if (def.branches().isEmpty()) ports.add(new Port(node.id, "next", true, "flow", "", node.x + w / 2, node.y + h - 17));
            else for (int i = 0; i < def.branches().size(); i++) ports.add(new Port(node.id, def.branches().get(i), true, "flow", def.branches().get(i), node.x + w * (i + 1) / (def.branches().size() + 1), node.y + h - 17));
        }
        var rows = rows(node);
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            if (row.config() || row.type().isEmpty()) continue;
            ports.add(new Port(node.id, row.key(), false, row.type(), row.label(), node.x + w + 12, rowY(node, i) + 14));
        }
        if (node.kind.equals(DollVariables.READ)) {
            var d = declaration(node);
            ports.add(new Port(node.id, "value", true, d == null ? "" : d.type(), d == null ? "" : d.name(),
                    node.x + w + 12, node.y + 82));
        }
        if (node.kind.equals(DollSubroutines.CALL)) {
            ports.addAll(callOut);
        } else if (sub != null && node.kind.equals("start")) {
            ports.addAll(startPorts);
        } else {
            for (int i = 0; i < def.outputs().size(); i++) {
                Output out = def.outputs().get(i);
                ports.add(new Port(node.id, out.key(), true, outputType(node, out.key()), out.label(),
                        node.x + w + 12, outputY(node, i)));
            }
        }
        if (sub != null && node.kind.equals("end")) ports.addAll(endPorts);
        return ports;
    }
    Subroutine createSubroutine(String title, boolean blank) {
        String name = title == null ? "" : title.strip();
        if (name.isEmpty() || DollTaskGraph.bytes(name) > 128) throw new IllegalArgumentException("sub_name");
        if (subroutines.stream().anyMatch(s -> s.name.equals(name))) throw new IllegalArgumentException("sub_name");
        String id; int n = subroutines.size() + 1;
        do { id = "sub" + n++; } while (subroutine(id) != null);
        remember();
        var sub = new Subroutine(id, name, List.of(), List.of());
        if (blank) {
            var start = new Node("start", "start", 280, 30, new JsonObject());
            var end = new Node("end", "end", 280, 470, new JsonObject());
            sub.nodes.add(start); sub.nodes.add(end);
            var edge = new Edge("e1", "start", "next", "end", "in", "flow");
            sub.edges.add(edge);
        }
        subroutines.add(sub);
        version = Math.max(version, DollTaskGraph.SUBROUTINE_VERSION);
        refreshCallCache(); previewDirty = true;
        return sub;
    }

    void renameSubroutine(String id, String name) {
        var sub = subroutine(id);
        if (sub == null) throw new IllegalArgumentException("call_ref");
        String next = name == null ? "" : name.strip();
        if (next.isEmpty() || DollTaskGraph.bytes(next) > 128 || next.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("sub_name");
        for (var other : subroutines) if (other != sub && other.name.equals(next)) throw new IllegalArgumentException("sub_name");
        remember(); sub.name = next; refreshCallCache(); previewDirty = true;
    }

    void updateSubroutine(String id, String name, List<PortDef> inputs, List<PortDef> outputs) {
        var sub = subroutine(id);
        if (sub == null) throw new IllegalArgumentException("call_ref");
        if (name != null && !name.equals(sub.name)) renameSubroutine(id, name);
        validatePorts(sub, inputs, outputs);
        if (!inputs.equals(sub.inputs) || !outputs.equals(sub.outputs)) {
            // Reject removals or type changes that would invalidate any call card in this task.
            for (String graphId : new ArrayList<>(List.of(""))) { }
            checkSignatureUse(sub, inputs, outputs);
            remember();
        }
        sub.inputs = List.copyOf(inputs); sub.outputs = List.copyOf(outputs);
        refreshCallCache(); previewDirty = true;
    }

    private void validatePorts(Subroutine sub, List<PortDef> inputs, List<PortDef> outputs) {
        for (var direction : List.of(inputs, outputs)) {
            var ids = new HashSet<String>(); var names = new HashSet<String>();
            for (var p : direction) {
                if (!p.id().matches("[A-Za-z0-9_-]{1,24}") || !ids.add(p.id())) throw new IllegalArgumentException("sub_port");
                String n = p.name() == null ? "" : p.name().strip();
                if (n.isEmpty() || DollTaskGraph.bytes(n) > 128 || n.chars().anyMatch(Character::isISOControl) || !names.add(n))
                    throw new IllegalArgumentException("sub_port_name");
                try { DollValue.element(p.type()); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("sub_port_type"); }
            }
        }
        if (inputs.size() > 32 || outputs.size() > 32) throw new IllegalArgumentException("sub_port");
    }

    private List<Node> allNodes() {
        var result = new ArrayList<Node>();
        result.addAll(rootNodes);
        for (var sub : subroutines) result.addAll(sub.nodes);
        return result;
    }

    private void checkSignatureUse(Subroutine sub, List<PortDef> inputs, List<PortDef> outputs) {
        var oldMap = new HashMap<String, PortDef>(); sub.inputs.forEach(p -> oldMap.put(p.id(), p));
        var newMap = new HashMap<String, PortDef>(); inputs.forEach(p -> newMap.put(p.id(), p));
        var oldOut = new HashMap<String, PortDef>(); sub.outputs.forEach(p -> oldOut.put(p.id(), p));
        var newOut = new HashMap<String, PortDef>(); outputs.forEach(p -> newOut.put(p.id(), p));
        for (var node : allNodes()) {
            if (!node.kind.equals(DollSubroutines.CALL) || !sub.id.equals(node.value("ref"))) continue;
            String mode = node.value("mode");
            String element = node.value("element");
            if (mode.equals(DollSubroutines.EACH)) {
                var bound = newMap.get(element);
                if (bound == null || !DollValue.SCALARS.contains(bound.type()))
                    throw new IllegalArgumentException("call_linked:" + node.id);
            }
            for (var entry : oldMap.entrySet()) {
                var next = newMap.get(entry.getKey());
                String key = DollSubroutines.inputKey(entry.getKey());
                boolean wired = edges.stream().anyMatch(e -> e.to().equals(node.id) && e.input().equals(key))
                        || currentEdgesForNode(node).stream().anyMatch(e -> e.to().equals(node.id) && e.input().equals(key));
                if (next == null || !next.type().equals(entry.getValue().type())) {
                    if (wired || node.values.has(key)) throw new IllegalArgumentException("call_linked:" + node.id + ":" + entry.getKey());
                }
            }
            if (mode.equals(DollSubroutines.EACH) && element != null) {
                var bound = newMap.get(element);
                if (bound == null || !DollValue.SCALARS.contains(bound.type())) throw new IllegalArgumentException("call_linked:" + node.id);
            }
            for (var entry : oldOut.entrySet()) {
                var next = newOut.get(entry.getKey());
                String key = DollSubroutines.outputKey(entry.getKey());
                boolean wired = currentEdgesForNode(node).stream().anyMatch(e -> e.from().equals(node.id) && e.output().equals(key));
                boolean modeChange = !mode.equals(DollSubroutines.ONCE) && !DollValue.SCALARS.contains(entry.getValue().type());
                if (next == null || !next.type().equals(entry.getValue().type()) || modeChange) {
                    if (wired || !mode.equals(DollSubroutines.ONCE)) throw new IllegalArgumentException("call_linked:" + node.id + ":" + entry.getKey());
                }
            }
        }
    }
    private List<Edge> currentEdgesForNode(Node node) {
        var result = new ArrayList<Edge>();
        for (var e : rootEdges) result.add(e);
        for (var sub : subroutines) result.addAll(sub.edges);
        return result;
    }

    void updateCallSettings(Node node, String ref, String mode, Integer limit, String element) {
        if (node == null || !node.kind.equals(DollSubroutines.CALL)) throw new IllegalArgumentException("call_ref");
        if (subroutine(ref) == null) throw new IllegalArgumentException("call_ref");
        if (!DollSubroutines.MODES.contains(mode)) throw new IllegalArgumentException("call_mode");
        var values = node.values.deepCopy();
        values.addProperty("ref", ref); values.addProperty("mode", mode);
        if (!mode.equals(DollSubroutines.ONCE)) {
            int value = limit == null ? (node.values.has("limit") ? parseLimit(node.values.get("limit")) : 1) : limit;
            if (value < 1 || value > DollSubroutines.MAX_ITERATIONS) throw new IllegalArgumentException("call_limit");
            values.addProperty("limit", value);
        } else values.remove("limit");
        var def = definition(ref);
        if (mode.equals(DollSubroutines.EACH)) {
            String selected = element == null || element.isBlank()
                    ? (def.inputs().stream().filter(p -> DollValue.SCALARS.contains(p.type())).findFirst().map(DollSubroutines.Port::id).orElse(""))
                    : element;
            var port = def.input(selected);
            if (port == null || !DollValue.SCALARS.contains(port.type())) throw new IllegalArgumentException("call_element");
            values.addProperty("element", selected);
        } else values.remove("element");
        if (!mode.equals(DollSubroutines.COUNT)) values.remove("count");
        if (!mode.equals(DollSubroutines.WHILE)) values.remove("condition");
        var spec = DollSubroutines.spec(new com.bitsson.gensokyou.ritual.doll.DollTaskGraph.Node(node.id, node.kind, node.x, node.y, values), definitionMap());
        for (var edge : currentEdgesForNode(node)) {
            if (edge.to().equals(node.id) && !edge.type().equals("flow")) {
                if (!edge.type().equals(spec.inputType(edge.input())))
                    throw new IllegalArgumentException("call_mode_conflict:" + node.id + ":" + edge.input());
            }
            if (edge.from().equals(node.id) && !edge.type().equals("flow")) {
                if (!edge.type().equals(spec.outputType(edge.output())))
                    throw new IllegalArgumentException("call_mode_conflict:" + node.id + ":" + edge.output());
            }
        }
        remember();
        node.values.keySet().clear();
        values.entrySet().forEach(entry -> node.values.add(entry.getKey(), entry.getValue().deepCopy()));
        version = Math.max(version, DollTaskGraph.SUBROUTINE_VERSION);
        refreshCallCache(); previewDirty = true; previewDocumentSource = ""; previewDocument = null;
    }

    void renamePort(String subId, boolean output, String portId, String name) {
        var sub = subroutine(subId);
        if (sub == null) throw new IllegalArgumentException("call_ref");
        var list = new ArrayList<PortDef>(output ? sub.outputs : sub.inputs);
        for (int i = 0; i < list.size(); i++) if (list.get(i).id().equals(portId)) {
            var p = list.get(i); list.set(i, new PortDef(p.id(), name, p.type()));
            if (output) updateSubroutine(subId, null, sub.inputs, list); else updateSubroutine(subId, null, list, sub.outputs);
            return;
        }
        throw new IllegalArgumentException("sub_port");
    }

    void addPort(String subId, boolean output, PortDef port) {
        var sub = subroutine(subId);
        if (sub == null) throw new IllegalArgumentException("call_ref");
        if (output) updateSubroutine(subId, null, sub.inputs, java.util.stream.Stream.concat(sub.outputs.stream(), java.util.stream.Stream.of(port)).toList());
        else updateSubroutine(subId, null, java.util.stream.Stream.concat(sub.inputs.stream(), java.util.stream.Stream.of(port)).toList(), sub.outputs);
    }

    void removePort(String subId, boolean output, String portId) {
        var sub = subroutine(subId);
        if (sub == null) throw new IllegalArgumentException("call_ref");
        var inputs = output ? sub.inputs : sub.inputs.stream().filter(p -> !p.id().equals(portId)).toList();
        var outputs = output ? sub.outputs.stream().filter(p -> !p.id().equals(portId)).toList() : sub.outputs;
        if (output) updateSubroutine(subId, null, sub.inputs, outputs); else updateSubroutine(subId, null, inputs, sub.outputs);
    }

    private static int parseLimit(com.google.gson.JsonElement raw) {
        if (raw instanceof JsonPrimitive p && p.isNumber()) {
            try { return p.getAsBigDecimal().intValueExact(); } catch (ArithmeticException ignored) { }
        }
        return 1;
    }

    void deleteSubroutine(String id) {
        var sub = subroutine(id);
        if (sub == null) return;
        if (allNodes().stream().anyMatch(n -> n.kind.equals(DollSubroutines.CALL) && id.equals(n.value("ref"))))
            throw new IllegalArgumentException("sub_used");
        remember(); subroutines.remove(sub);
        if (activeSub.equals(id)) { activeSub = ""; syncCanvas(); }
        refreshCallCache(); previewDirty = true;
    }

    Port port(String id, String key, boolean output) { Node n = node(id); return n == null ? null : ports(n).stream().filter(p -> p.key().equals(key) && p.output() == output).findFirst().orElse(null); }
    Edge connection(String id, String key) { return edges.stream().filter(e -> !e.type().equals("flow") && e.to().equals(id) && e.input().equals(key)).findFirst().orElse(null); }
    String connect(Port first, Port second) {
        if (first.node().equals(second.node())) return "wire_self";
        if (first.output() == second.output()) return "wire_direction";
        if (!first.type().equals(second.type())) return "wire_type";
        Port out = first.output() ? first : second, in = first.output() ? second : first;
        if (edges.stream().anyMatch(e -> e.from().equals(out.node()) && e.output().equals(out.key()) && e.to().equals(in.node()) && e.input().equals(in.key()) && e.type().equals(out.type()))) return "";
        List<Edge> next = new ArrayList<>(edges);
        next.removeIf(e -> e.type().equals(in.type()) && e.to().equals(in.node()) && e.input().equals(in.key()) || out.type().equals("flow") && e.type().equals("flow") && e.from().equals(out.node()) && e.output().equals(out.key()));
        int number = serial + 1;
        Set<String> ids = new HashSet<>(); edges.forEach(e -> ids.add(e.id()));
        while (ids.contains("e" + number)) number++;
        next.add(new Edge("e" + number, out.node(), out.key(), in.node(), in.key(), out.type()));
        if (cycle(next, out.type().equals("flow"))) return out.type().equals("flow") ? "wire_cycle" : "value_cycle";
        if (version >= DollTaskGraph.CONDITIONAL_VERSION && out.type().equals("flow")) {
            var draft = read(json()); draft.edges.clear(); draft.edges.addAll(next);
            try { DollTaskGraph.stored(draft.json(), false); }
            catch (IllegalArgumentException invalid) {
                if (invalid.getMessage().startsWith("flow_cross:")) return "flow_cross";
            }
        }
        remember(); serial = number; edges.clear(); edges.addAll(next); return "";
    }
    private boolean cycle(List<Edge> candidates, boolean flow) {
        Set<String> done = new HashSet<>(), active = new HashSet<>();
        for (Node n : nodes) if (cycleVisit(n.id, candidates, flow, done, active)) return true;
        return false;
    }
    private boolean cycleVisit(String id, List<Edge> candidates, boolean flow, Set<String> done, Set<String> active) {
        if (active.contains(id)) return true; if (!done.add(id)) return false; active.add(id);
        for (Edge edge : candidates) if (edge.type().equals("flow") == flow && edge.from().equals(id) && cycleVisit(edge.to(), candidates, flow, done, active)) return true;
        active.remove(id); return false;
    }
    Check check() {
        if (version >= 3) {
            String source = json();
            if (!source.equals(checkedDocument)) {
                try { var doc = DollTaskGraph.read(source, true, dimension -> true); checkedResult = new Check(List.of(), doc.workCards()); }
                catch (RuntimeException error) {
                    String[] issue = (error.getMessage() == null ? "graph_format" : error.getMessage()).split(":", 3);
                    String id = issue.length > 1 ? issue[1] : "";
                    if (node(id) == null) for (var edge : edges) if (edge.id.equals(id)) id = edge.to;
                    checkedResult = new Check(List.of(new Issue(id, "server", issue[0], issue.length > 2 ? issue[2] : "")), 0);
                }
                checkedDocument = source;
            }
            rebuildPreview();
            if (checkedResult.issues().isEmpty() && previewIssue != null)
                return new Check(List.of(previewIssue), checkedResult.cost());
            return checkedResult;
        }
        List<Issue> issues = new ArrayList<>(); Set<String> reachable = new HashSet<>();
        Node start = nodes.stream().filter(n -> n.kind.equals("start")).findFirst().orElse(null);
        if (start == null) issues.add(new Issue("", "missing_start"));
        else { Deque<String> pending = new ArrayDeque<>(); pending.add(start.id); while (!pending.isEmpty()) { String id = pending.remove(); if (!reachable.add(id)) continue; edges.stream().filter(e -> e.type().equals("flow") && e.from().equals(id)).forEach(e -> pending.add(e.to())); } }
        if (!importIssue.isEmpty()) issues.add(new Issue("", importIssue));
        if (name.isBlank()) issues.add(new Issue("", "missing_name"));
        if (nodes.stream().noneMatch(n -> !n.definition().endpoint() && !n.definition().value())) issues.add(new Issue(start == null ? "" : start.id, "missing_action"));
        long cost = 3;
        for (Node n : nodes) {
            Definition def = n.definition();
            if (!def.value() && !reachable.contains(n.id)) issues.add(new Issue(n.id, "unreachable", def.kind()));
            for (Port port : ports(n)) if (port.output() && port.type().equals("flow") && edges.stream().noneMatch(e -> e.type().equals("flow") && e.from().equals(n.id) && e.output().equals(port.key()))) issues.add(new Issue(n.id, "missing_exit", def.kind(), port.key()));
            for (Field field : def.fields()) {
                if (connection(n.id, field.key()) != null) continue;
                String v = n.value(field.key()); if (v.isBlank()) issues.add(new Issue(n.id, "missing_value", def.kind(), field.key()));
                if (field.type().equals("number")) { try { double count = Double.parseDouble(v); if (!Double.isFinite(count) || count <= 0 || count > 4096 || !n.kind.equals("wait") && count != Math.rint(count)) throw new NumberFormatException(); } catch (NumberFormatException ex) { issues.add(new Issue(n.id, "invalid_number", def.kind(), field.key())); } }
                if (field.type().equals("slot") && !v.matches("[012]")) issues.add(new Issue(n.id, "invalid_slot"));
            }
            if (!def.endpoint() && !def.value()) cost += List.of("take", "put", "menu_take", "menu_put").contains(n.kind) ? Math.max(1, Math.min(4097, number(n.value("count"), 1))) * 2L : 1;
        }
        Set<String> inputs = new HashSet<>(), outputs = new HashSet<>();
        for (Edge edge : edges) {
            Port out = port(edge.from(), edge.output(), true), in = port(edge.to(), edge.input(), false);
            if (out == null || in == null || !out.type().equals(in.type()) || !out.type().equals(edge.type()) || edge.from().equals(edge.to())) issues.add(new Issue(edge.to(), "invalid_edge"));
            if (!inputs.add(edge.to() + ":" + edge.input() + ":" + edge.type())) issues.add(new Issue(edge.to(), "duplicate_input"));
            if (edge.type().equals("flow") && !outputs.add(edge.from() + ":" + edge.output())) issues.add(new Issue(edge.from(), "duplicate_output"));
        }
        if (cycle(edges, true)) issues.add(new Issue("", "wire_cycle"));
        if (cycle(edges, false)) issues.add(new Issue("", "value_cycle"));
        if (cost > 4096) issues.add(new Issue("", "cost_limit"));
        return new Check(List.copyOf(issues), (int) Math.min(Integer.MAX_VALUE / 2, cost));
    }
    private static int number(String value, int fallback) { try { return (int) Double.parseDouble(value); } catch (RuntimeException ex) { return fallback; } }
}
