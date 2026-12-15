package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.ritual.doll.DollOperations;
import com.bitsson.gensokyou.ritual.doll.DollSource;
import com.bitsson.gensokyou.ritual.doll.DollTaskGraph;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/** Shared fixture for the operations terminal walkthrough and server tests. */
public final class DollOperationRoute {
    private DollOperationRoute() { }

    public static String inputs(int height) {
        return "{\"inputs\":[{\"id\":\"height\",\"value\":" + height + "}]}";
    }

    /**
     * 开始 → 移到 120,高度,-30 → 高度 += 16 → 移到 120,高度,-30 → 结束。
     * Both moves consume one shared position card, so the same wire reads 80 and then 96.
     */
    public static JsonObject cruise(int height) {
        var root = DollSource.parse(DollTaskGraph.blank());
        root.addProperty("version", DollTaskGraph.OPERATIONS_VERSION);
        root.addProperty("name", "升高巡航点");
        root.addProperty("mode", "once");
        root.addProperty("serial", 40);
        var nodes = root.getAsJsonArray("nodes");
        nodes.get(0).getAsJsonObject().addProperty("y", 0);
        nodes.get(1).getAsJsonObject().addProperty("y", 700);

        var declaration = DollVariableRoute.node(root, "height", "declare_variable", 30, 50);
        declaration.addProperty("name", "巡航高度"); declaration.addProperty("type", "number");
        declaration.addProperty("parameter", true); declaration.add("initial", new JsonPrimitive(height));

        DollVariableRoute.node(root, "read", "read_variable", 30, 170).addProperty("ref", "height");

        var position = DollVariableRoute.node(root, "pos", DollOperations.POSITION, 250, 300);
        position.addProperty("x", 120); position.addProperty("z", -30);
        position.addProperty("dimension", "minecraft:overworld");

        var addition = DollVariableRoute.node(root, "add", DollOperations.ARITHMETIC, 30, 300);
        addition.addProperty("op", "add"); addition.addProperty("b", 16);

        var first = DollVariableRoute.node(root, "m0", "move", 250, 110);
        var set = DollVariableRoute.node(root, "set", DollOperations.SET, 250, 520);
        set.addProperty("ref", "height");
        var second = DollVariableRoute.node(root, "m1", "move", 250, 640);

        flow(root, "start", "m0"); flow(root, "m0", "set"); flow(root, "set", "m1"); flow(root, "m1", "end");
        data(root, "read", "value", "pos", "y", "number");
        data(root, "read", "value", "add", "a", "number");
        data(root, "pos", "value", "m0", "target", "position");
        data(root, "add", "value", "set", "value", "number");
        data(root, "pos", "value", "m1", "target", "position");
        return root;
    }

    public static String cruiseSource(int height) { return cruise(height).toString(); }

    private static void flow(JsonObject root, String from, String to) {
        var edge = new JsonObject(); edge.addProperty("id", "f" + to);
        var a = new JsonArray(); a.add(from); a.add("next");
        var b = new JsonArray(); b.add(to); b.add("in");
        edge.add("from", a); edge.add("to", b); edge.addProperty("type", "flow");
        root.getAsJsonArray("edges").add(edge);
    }

    private static void data(JsonObject root, String from, String output, String to, String input, String type) {
        var edge = new JsonObject(); edge.addProperty("id", "d" + to + input);
        var a = new JsonArray(); a.add(from); a.add(output);
        var b = new JsonArray(); b.add(to); b.add(input);
        edge.add("from", a); edge.add("to", b); edge.addProperty("type", type);
        root.getAsJsonArray("edges").add(edge);
    }
}
