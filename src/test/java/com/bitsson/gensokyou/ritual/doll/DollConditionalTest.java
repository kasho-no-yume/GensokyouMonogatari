package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.bitsson.gensokyou.testkit.DollOperationRoute.*;
import static com.bitsson.gensokyou.testkit.DollVariableRoute.*;
import static org.junit.jupiter.api.Assertions.*;

class DollConditionalTest {
    @BeforeAll static void bootstrap() { MinecraftTestBootstrap.ensureStarted(); }

    static JsonObject base() {
        var root = DollSource.parse(DollTaskGraph.blank());
        root.addProperty("name", "Return"); root.addProperty("version", 7);
        node(root, "home", "move", 0, 400).add("target", position(0, 64, 0));
        return root;
    }

    static JsonObject fork(boolean flag) {
        var root = base();
        var test = node(root, "if", "condition", 0, 0);
        test.addProperty("test", flag); test.addProperty("pair", "merge");
        node(root, "merge", "merge", 0, 250).addProperty("pair", "if");
        flow(root, "start", "if"); flow(root, "merge", "home"); flow(root, "home", "end");
        return root;
    }

    @Test void nestedEmptyPathsCloseInOrderAndRejectCrossingOrOpenPorts() {
        var root = fork(false);
        var inner = node(root, "inner", "condition", 0, 50);
        inner.addProperty("test", true); inner.addProperty("pair", "join");
        var pair = node(root, "join", "merge", 0, 100); pair.addProperty("pair", "inner");
        data(root, "if", "yes", "inner", "in", "flow"); data(root, "if", "no", "merge", "no", "flow");
        data(root, "inner", "yes", "join", "yes", "flow"); data(root, "join", "next", "merge", "yes", "flow");
        assertNotNull(DollTaskGraph.stored(root.toString(), false));
        assertEquals("flow_open:inner:no:join", assertThrows(IllegalArgumentException.class, () -> read(root)).getMessage());
        data(root, "inner", "no", "join", "no", "flow");
        var doc = read(root);
        assertEquals(3, doc.price());
        assertEquals(List.of("if", "home"), doc.program().flow().route(Map.of("if", false)));
        assertEquals(1, doc.movement().size());
        assertThrows(IllegalArgumentException.class, () -> doc.program().flow().bound(Map.of(), id -> Integer.MAX_VALUE));
        pair.addProperty("pair", "if");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> read(root)).getMessage().startsWith("flow_pair"));
        pair.addProperty("pair", "inner");
        var edges = root.getAsJsonArray("edges");
        edges.get(4).getAsJsonObject().getAsJsonArray("to").set(0, new com.google.gson.JsonPrimitive("join"));
        edges.get(7).getAsJsonObject().getAsJsonArray("to").set(0, new com.google.gson.JsonPrimitive("merge"));
        assertEquals("flow_cross:inner:no:join", assertThrows(IllegalArgumentException.class, () -> read(root)).getMessage());
    }

    private static DollTaskGraph read(JsonObject root) { return DollTaskGraph.stored(root.toString(), true); }

    @Test void falseInputAndListRoundTripIndependentlyOfMissingInitial() {
        var root = base();
        var d = node(root, "flag", "declare_variable", 0, 0);
        d.addProperty("name", "loaded"); d.addProperty("type", "boolean"); d.addProperty("parameter", true);
        node(root, "read", "read_variable", 0, 0).addProperty("ref", "flag");
        node(root, "write", "set_variable", 0, 0).addProperty("ref", "flag");
        node(root, "invert", "op_not", 0, 0);
        data(root, "read", "value", "invert", "value", "boolean");
        data(root, "invert", "value", "write", "value", "boolean");
        flow(root, "start", "write"); flow(root, "write", "home"); flow(root, "home", "end");
        assertNull(DollTaskGraph.stored(root.toString(), false).variables().declaration("flag").initial());
        assertThrows(IllegalArgumentException.class, () -> read(root));
        d.addProperty("initial", true);
        var graph = read(root);
        var inputs = graph.variables().overrides("{\"inputs\":[{\"id\":\"flag\",\"value\":false}]}", true);
        assertEquals(new DollValue.Bool(false), graph.initial(inputs).get("flag"));
        assertEquals(new DollValue.Bool(true), graph.valueAt(0, graph.initial(inputs)));
        var list = new DollValue.Sequence("boolean", List.of(new DollValue.Bool(false), new DollValue.Bool(true)));
        assertEquals(list, DollValue.read(list.type(), list.json(), true, dim -> true));
        d.addProperty("initial", 0);
        assertThrows(IllegalArgumentException.class, () -> read(root));
        d.addProperty("initial", false);
        assertEquals(new DollValue.Bool(false), read(root).initial(Map.of()).get("flag"));
        root.addProperty("version", 6);
        assertThrows(IllegalArgumentException.class, () -> read(root));
        assertEquals(3, DollTaskGraph.stored(cruiseSource(80), true).price());
    }

    private static boolean compare(String type, String op, String a, String b) {
        var root = base();
        flow(root, "start", "home"); flow(root, "home", "end");
        var values = node(root, "cmp", "op_compare", 0, 0);
        values.addProperty("type", type); values.addProperty("op", op);
        values.add("a", JsonParser.parseString(a)); values.add("b", JsonParser.parseString(b));
        return ((DollValue.Bool) read(root).program().outputAt("cmp", "value", Map.of())).value();
    }

    @Test void exactTypedEqualityAndNumericOrdering() {
        assertTrue(compare("number", "eq", "80", "80.0"));
        assertTrue(compare("number", "ge", "80", "80.0"));
        assertTrue(compare("number", "lt", "-1", "0"));
        assertFalse(compare("number", "gt", "0", "0"));
        assertFalse(compare("number", "le", "2", "0.01"));
        assertTrue(compare("string", "ne", "\"00 \"", "\"00\""));
        String p = position(0, 0, 0).toString();
        assertFalse(compare("position", "eq", p, p.replace("overworld", "the_nether")));
        String item = "{\"id\":\"minecraft:sand\",\"count\":1}";
        assertFalse(compare("item", "eq", item, item.replace("1", "2")));
        assertFalse(compare("list<number>", "eq", "[1,2,1]", "[1,1,2]"));
        assertTrue(compare("list<number>", "eq", "[1,1]", "[1.0,1]"));
        assertThrows(IllegalArgumentException.class, () -> compare("string", "gt", "\"a\"", "\"b\""));
        assertThrows(IllegalArgumentException.class, () -> compare("number", "eq", "\"1\"", "1"));
    }

    @Test void emptyListGuardSkipsEvaluationButChecksEveryConnection() {
        var root = base();
        flow(root, "start", "home"); flow(root, "home", "end");
        var get = node(root, "first", "op_list_get", 0, 0);
        get.addProperty("element", "boolean"); get.add("list", new com.google.gson.JsonArray()); get.addProperty("index", 1);
        var and = node(root, "and", "op_and", 0, 0);
        and.addProperty("a", false);
        data(root, "first", "value", "and", "b", "boolean");
        assertEquals(new DollValue.Bool(false), read(root).program().outputAt("and", "value", Map.of()));
        and.addProperty("a", true);
        assertThrows(IllegalArgumentException.class, () -> read(root).program().outputAt("and", "value", Map.of()));
        and.addProperty("a", false); get.addProperty("element", "number");
        assertThrows(IllegalArgumentException.class, () -> read(root));
    }

    @Test void invertedComparisonDoesNotDescribeTheDecisionAsItsOpposite() {
        var root = fork(false);
        for (var side : DollFlow.SIDES) data(root, "if", side, "merge", side, "flow");
        var cmp = node(root, "greater", "op_compare", 0, 0);
        cmp.addProperty("type", "number"); cmp.addProperty("op", "gt"); cmp.addProperty("a", 2); cmp.addProperty("b", 0);
        node(root, "invert", "op_not", 0, 0);
        data(root, "greater", "value", "invert", "value", "boolean");
        data(root, "invert", "value", "if", "test", "boolean");
        var graph = read(root);
        var decision = graph.program().decide(1, graph.steps().getFirst(), Map.of(), DollSensors.OFFLINE);
        assertFalse(decision.result()); assertTrue(decision.comparison().isEmpty());
    }
}
