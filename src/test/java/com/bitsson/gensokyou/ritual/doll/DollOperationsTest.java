package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.testkit.DollOperationRoute;
import com.bitsson.gensokyou.testkit.DollVariableRoute;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DollOperationsTest {
    private static JsonObject draft() {
        var root = DollSource.parse(DollTaskGraph.blank());
        root.addProperty("version", DollTaskGraph.OPERATIONS_VERSION);
        root.addProperty("name", "运算测试");
        root.addProperty("serial", 80);
        return root;
    }

    private static JsonObject operation(JsonObject root, String id, String kind) {
        return DollVariableRoute.node(root, id, kind, 0, 0);
    }

    private static void number(JsonObject fields, String key, String value) {
        fields.add(key, new JsonPrimitive(new BigDecimal(value)));
    }

    private static DollTaskGraph graph(JsonObject root, boolean publish) {
        return DollTaskGraph.stored(root.toString(), publish);
    }

    private static DollValue output(DollTaskGraph graph, String node, String key) {
        return graph.program().outputAt(node, key, graph.initial(Map.of()));
    }

    @Test void assignmentChangesOnlyTheRoundTableAndRepeatsEveryRound() {
        var graph = DollTaskGraph.stored(DollOperationRoute.cruiseSource(80), true);
        var preview = graph.program().preview(Map.of());
        assertEquals(3, preview.size());
        assertEquals(80, preview.get(0).target().pos().getY());
        assertEquals(DollValue.number("80"), preview.get(1).before());
        assertEquals(DollValue.number("96"), preview.get(1).after());
        assertEquals(96, preview.get(2).target().pos().getY());
        assertEquals(List.of(80, 96), graph.movement().stream().map(move -> move.target().pos().getY()).toList());
        assertEquals(DollValue.number("80"), graph.initial(Map.of()).get("height"));
        var overridden = graph.variables().overrides(DollOperationRoute.inputs(90), true);
        assertEquals(List.of(90, 106), graph.movement(overridden).stream()
                .map(move -> move.target().pos().getY()).toList());
        assertEquals(DollValue.number("106"), graph.program().preview(overridden).get(1).after());
    }

    @Test void assignmentKeepsTheRoundFrameAndRejectsOversizeGrowth() {
        var graph = DollTaskGraph.stored(DollOperationRoute.cruiseSource(80), true);
        var vars = new java.util.LinkedHashMap<>(graph.initial(Map.of()));
        var value = graph.program().value(graph.steps().get(1), vars);
        DollOperations.checkState(vars, "height", value, "set");
        vars.put("height", value);
        assertEquals(96, vars.get("height").json().getAsInt());
        var large = new DollValue.Sequence("string", java.util.Collections.nCopies(128,
                new DollValue.Text("x".repeat(DollValue.MAX_TEXT - 1))));
        assertEquals("value_limit:set", assertThrows(IllegalArgumentException.class,
                () -> DollOperations.checkState(vars, "height", large, "set")).getMessage());
        assertEquals(96, vars.get("height").json().getAsInt());
    }

    @Test void arithmeticUsesExactDecimalsSixteenDigitsAndNamedFailures() {
        var root = draft();
        var addition = operation(root, "add", DollOperations.ARITHMETIC);
        addition.addProperty("op", "add"); number(addition, "a", "0.1"); number(addition, "b", "0.2");
        var divide = operation(root, "div", DollOperations.ARITHMETIC);
        divide.addProperty("op", "div"); number(divide, "a", "2"); number(divide, "b", "3");
        var zero = operation(root, "zero", DollOperations.ARITHMETIC);
        zero.addProperty("op", "div"); number(zero, "a", "1"); number(zero, "b", "0");
        var overflow = operation(root, "big", DollOperations.ARITHMETIC);
        overflow.addProperty("op", "mul"); number(overflow, "a", "9999999999999999999999999999999999"); number(overflow, "b", "10");
        var graph = graph(root, false);
        assertEquals(DollValue.number("0.3"), output(graph, "add", "value"));
        assertEquals(DollValue.number("0.6666666666666667"), output(graph, "div", "value"));
        assertEquals("expr_divide_by_zero:zero", assertThrows(IllegalArgumentException.class,
                () -> output(graph, "zero", "value")).getMessage());
        assertEquals("expr_overflow:big", assertThrows(IllegalArgumentException.class,
                () -> output(graph, "big", "value")).getMessage());
    }

    @Test void textPreservesWhitespaceLeadingZerosAndRejectsOversize() {
        var root = draft();
        var concat = operation(root, "cat", DollOperations.CONCAT);
        concat.addProperty("a", "00"); concat.addProperty("b", "32");
        var spaces = operation(root, "space", DollOperations.CONCAT);
        spaces.addProperty("a", " 东"); spaces.addProperty("b", "仓 ");
        var empty = operation(root, "empty", DollOperations.CONCAT);
        empty.addProperty("a", ""); empty.addProperty("b", "");
        var over = operation(root, "over", DollOperations.CONCAT);
        over.addProperty("a", "x".repeat(DollValue.MAX_TEXT)); over.addProperty("b", "y");
        var graph = graph(root, false);
        assertEquals(new DollValue.Text("0032"), output(graph, "cat", "value"));
        assertEquals(new DollValue.Text(" 东仓 "), output(graph, "space", "value"));
        assertEquals(new DollValue.Text(""), output(graph, "empty", "value"));
        assertEquals("value_text:over", assertThrows(IllegalArgumentException.class,
                () -> output(graph, "over", "value")).getMessage());
    }

    @Test void positionConstructionAndSplittingKeepTheBaseDimension() {
        var root = draft();
        var base = operation(root, "base", DollOperations.POSITION);
        number(base, "x", "120"); number(base, "y", "80"); number(base, "z", "-30");
        base.addProperty("dimension", "minecraft:the_nether");
        var split = operation(root, "split", DollOperations.SPLIT_POSITION);
        var rebuilt = operation(root, "rebuilt", DollOperations.POSITION);
        number(rebuilt, "x", "0"); number(rebuilt, "y", "16"); number(rebuilt, "z", "0");
        rebuilt.addProperty("dimension", "minecraft:overworld");
        var same = operation(root, "same", DollOperations.POSITION);
        number(same, "x", "0"); number(same, "y", "16"); number(same, "z", "0");
        same.addProperty("dimension", "minecraft:overworld");
        data(root, "base", "value", "split", "value", "position");
        data(root, "split", "base", "rebuilt", "base", "position");
        data(root, "split", "base", "same", "base", "position");
        var graph = graph(root, false);
        var position = (DollValue.Position) output(graph, "base", "value");
        assertEquals("minecraft:the_nether", position.dimension().toString());
        assertEquals(DollValue.number("120"), output(graph, "split", "x"));
        assertEquals(DollValue.number("80"), output(graph, "split", "y"));
        assertEquals(DollValue.number("-30"), output(graph, "split", "z"));
        assertEquals("minecraft:the_nether", ((DollValue.Position) output(graph, "rebuilt", "value")).dimension().toString());
        assertEquals("minecraft:the_nether", ((DollValue.Position) output(graph, "same", "value")).dimension().toString());
        assertEquals(120, ((DollValue.Position) output(graph, "base", "value")).x().number().intValue());
    }

    @Test void itemConstructionSplittingAndCountValidation() {
        var root = draft();
        var stack = operation(root, "stack", DollOperations.ITEM);
        stack.addProperty("type", "minecraft:sand"); number(stack, "count", "32");
        var split = operation(root, "split", DollOperations.SPLIT_ITEM);
        var zero = operation(root, "zero", DollOperations.ITEM);
        zero.addProperty("type", "minecraft:sand"); number(zero, "count", "0");
        var fraction = operation(root, "fraction", DollOperations.ITEM);
        fraction.addProperty("type", "minecraft:sand"); number(fraction, "count", "1.5");
        data(root, "stack", "value", "split", "value", "item");
        var graph = graph(root, false);
        var demand = (DollValue.Demand) output(graph, "stack", "value");
        assertEquals(32, demand.count());
        assertEquals(32, ((DollValue.Demand) output(graph, "stack", "value")).count());
        assertEquals(demand.item(), output(graph, "split", "type"));
        assertEquals(DollValue.number("32"), output(graph, "split", "count"));
        assertEquals("value_count:zero", assertThrows(IllegalArgumentException.class,
                () -> output(graph, "zero", "value")).getMessage());
        assertEquals("value_count:fraction", assertThrows(IllegalArgumentException.class,
                () -> output(graph, "fraction", "value")).getMessage());
    }

    @Test void listsKeepStableOrderDuplicatesAndIndependentCopies() {
        var root = draft();
        var list = operation(root, "list", DollOperations.LIST);
        list.addProperty("element", "number");
        var items = new JsonArray();
        for (var value : List.of("3", "2", "3")) {
            var item = new JsonObject();
            item.addProperty("id", "r" + (items.size() + 1));
            item.add("value", new JsonPrimitive(new BigDecimal(value)));
            items.add(item);
        }
        list.add("items", items);
        var length = operation(root, "length", DollOperations.LENGTH);
        length.addProperty("element", "number");
        var append = operation(root, "append", DollOperations.APPEND);
        append.addProperty("element", "number"); number(append, "value", "4");
        var get = operation(root, "get", DollOperations.GET);
        get.addProperty("element", "number"); number(get, "index", "2");
        var zero = operation(root, "zero", DollOperations.GET);
        zero.addProperty("element", "number"); number(zero, "index", "0");
        var over = operation(root, "over", DollOperations.GET);
        over.addProperty("element", "number"); number(over, "index", "5");
        var fractional = operation(root, "fraction", DollOperations.GET);
        fractional.addProperty("element", "number"); number(fractional, "index", "1.5");
        data(root, "list", "value", "length", "list", "list<number>");
        data(root, "list", "value", "append", "list", "list<number>");
        data(root, "append", "value", "get", "list", "list<number>");
        data(root, "append", "value", "zero", "list", "list<number>");
        data(root, "append", "value", "over", "list", "list<number>");
        data(root, "append", "value", "fraction", "list", "list<number>");
        var graph = graph(root, false);
        var original = (DollValue.Sequence) output(graph, "list", "value");
        assertEquals(List.of(3, 2, 3), original.items().stream().map(v -> ((DollValue.Numeric) v).number().intValue()).toList());
        assertEquals(DollValue.number("3"), output(graph, "length", "value"));
        var appended = (DollValue.Sequence) output(graph, "append", "value");
        assertEquals(List.of(3, 2, 3, 4), appended.items().stream().map(v -> ((DollValue.Numeric) v).number().intValue()).toList());
        assertEquals(3, original.items().size());
        assertEquals(DollValue.number("2"), output(graph, "get", "value"));
        assertEquals("expr_index:zero:0:4", assertThrows(IllegalArgumentException.class,
                () -> output(graph, "zero", "value")).getMessage());
        assertEquals("expr_index:over:5:4", assertThrows(IllegalArgumentException.class,
                () -> output(graph, "over", "value")).getMessage());
        assertEquals("expr_index:fraction:1.5:4", assertThrows(IllegalArgumentException.class,
                () -> output(graph, "fraction", "value")).getMessage());
    }

    @Test void emptyListReadsZeroAndFirstItemLocatesBothNumbers() {
        var root = draft();
        var list = operation(root, "list", DollOperations.LIST);
        list.addProperty("element", "string"); list.add("items", new JsonArray());
        var length = operation(root, "length", DollOperations.LENGTH);
        length.addProperty("element", "string");
        var first = operation(root, "first", DollOperations.GET);
        first.addProperty("element", "string"); number(first, "index", "1");
        data(root, "list", "value", "length", "list", "list<string>");
        data(root, "list", "value", "first", "list", "list<string>");
        var graph = graph(root, false);
        assertEquals(DollValue.number("0"), output(graph, "length", "value"));
        assertEquals("expr_index:first:1:0", assertThrows(IllegalArgumentException.class,
                () -> output(graph, "first", "value")).getMessage());
    }

    @Test void valueCyclesAndMismatchedPortsAreRejected() {
        var root = draft();
        var first = operation(root, "first", DollOperations.ARITHMETIC);
        first.addProperty("op", "add"); number(first, "b", "1");
        var second = operation(root, "second", DollOperations.ARITHMETIC);
        second.addProperty("op", "add"); number(second, "b", "1");
        data(root, "first", "value", "second", "a", "number");
        data(root, "second", "value", "first", "a", "number");
        assertEquals("graph_cycle:first", assertThrows(IllegalArgumentException.class,
                () -> graph(root, false)).getMessage());
        var other = draft();
        var arithmetic = operation(other, "arithmetic", DollOperations.ARITHMETIC);
        arithmetic.addProperty("op", "add"); number(arithmetic, "a", "1"); number(arithmetic, "b", "1");
        var item = operation(other, "item", DollOperations.ITEM);
        item.addProperty("type", "minecraft:sand"); number(item, "count", "1");
        data(other, "arithmetic", "value", "item", "count", "string");
        assertEquals("graph_port:ditemcount", assertThrows(IllegalArgumentException.class,
                () -> graph(other, false)).getMessage());
    }

    @Test void publishedProgramsRequireFilledInputsAndAtLeastOneMove() {
        var root = draft();
        var arithmetic = operation(root, "arithmetic", DollOperations.ARITHMETIC);
        arithmetic.addProperty("op", "add"); number(arithmetic, "a", "1");
        assertEquals("variable_empty:arithmetic:b", assertThrows(IllegalArgumentException.class,
                () -> graph(root, true)).getMessage());
        number(arithmetic, "b", "1");
        assertEquals("missing_action", assertThrows(IllegalArgumentException.class,
                () -> graph(root, true)).getMessage());
    }

    @Test void serializedNodeAndEdgeOrderDoesNotChangeFlowOrTypes() {
        var root = DollOperationRoute.cruise(80);
        reverse(root.getAsJsonArray("nodes"));
        reverse(root.getAsJsonArray("edges"));
        var graph = graph(root, true);
        assertEquals(List.of(80, 96), graph.movement().stream().map(move -> move.target().pos().getY()).toList());
        var preview = graph.program().preview(Map.of());
        assertEquals(DollValue.number("80"), preview.get(1).before());
        assertEquals(DollValue.number("96"), preview.get(1).after());
    }

    private static void reverse(JsonArray array) {
        var copy = new ArrayList<com.google.gson.JsonElement>();
        array.forEach(copy::add);
        for (int i = array.size() - 1; i >= 0; i--) array.remove(i);
        for (int i = copy.size() - 1; i >= 0; i--) array.add(copy.get(i));
    }

    @Test void singleAxisTakeoverKeepsOtherInputsAndIntegerMovesFailAtConsumption() {
        var root = DollOperationRoute.cruise(80);
        var pos = root.getAsJsonArray("nodes").asList().stream().map(e -> e.getAsJsonObject())
                .filter(n -> n.get("kind").getAsString().equals(DollOperations.POSITION)).findFirst().orElseThrow();
        pos.getAsJsonObject("values").add("x", new JsonPrimitive(new BigDecimal("130")));
        var graph = graph(root, true);
        assertEquals(List.of(130, 130), graph.movement().stream().map(move -> move.target().pos().getX()).toList());
        assertEquals(List.of(80, 96), graph.movement().stream().map(move -> move.target().pos().getY()).toList());
        pos.getAsJsonObject("values").add("x", new JsonPrimitive(new BigDecimal("130.5")));
        var fractional = graph(root, true);
        assertEquals("value_axis_x:m0", assertThrows(IllegalArgumentException.class, fractional::movement).getMessage());
    }

    private static void data(JsonObject root, String from, String output, String to, String input, String type) {
        var edge = new JsonObject(); edge.addProperty("id", "d" + to + input);
        var a = new JsonArray(); a.add(from); a.add(output);
        var b = new JsonArray(); b.add(to); b.add(input);
        edge.add("from", a); edge.add("to", b); edge.addProperty("type", type);
        root.getAsJsonArray("edges").add(edge);
    }
}
