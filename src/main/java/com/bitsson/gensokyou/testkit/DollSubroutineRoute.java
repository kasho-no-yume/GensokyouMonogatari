package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.ritual.doll.DollFlow;
import com.bitsson.gensokyou.ritual.doll.DollOperations;
import com.bitsson.gensokyou.ritual.doll.DollSensors;
import com.bitsson.gensokyou.ritual.doll.DollSource;
import com.bitsson.gensokyou.ritual.doll.DollSubroutines;
import com.bitsson.gensokyou.ritual.doll.DollTaskGraph;
import com.bitsson.gensokyou.ritual.doll.DollVariables;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import static com.bitsson.gensokyou.testkit.DollOperationRoute.flow;
import static com.bitsson.gensokyou.testkit.DollVariableRoute.node;
import static com.bitsson.gensokyou.testkit.DollVariableRoute.position;

/** Shared fixture for the five-phase final patrol scenario and terminal/server checks. */
public final class DollSubroutineRoute {
    private DollSubroutineRoute() { }

    static JsonObject node(JsonObject graph, String id, String kind) {
        return DollVariableRoute.node(graph, id, kind, 0, 0);
    }

    private static void wire(JsonObject graph, String from, String out, String to, String in, String type) {
        var edges = graph.getAsJsonArray("edges");
        int n = edges.size() + 1;
        String id;
        while (true) {
            id = "w" + n;
            boolean used = false;
            for (var raw : edges) if (raw.getAsJsonObject().get("id").getAsString().equals(id)) used = true;
            if (!used) break;
            n++;
        }
        var edge = new JsonObject(); edge.addProperty("id", id); edge.addProperty("type", type);
        var a = new JsonArray(); a.add(from); a.add(out); edge.add("from", a);
        var b = new JsonArray(); b.add(to); b.add(in); edge.add("to", b);
        edges.add(edge);
    }

    static JsonObject port(String id, String name, String type) {
        var port = new JsonObject(); port.addProperty("id", id); port.addProperty("name", name); port.addProperty("type", type);
        return port;
    }

    public static JsonObject patrolSubroutine() {
        var sub = new JsonObject(); sub.addProperty("id", "patrol"); sub.addProperty("name", "巡查单点");
        var inputs = new JsonArray(); inputs.add(port("place", "地点", "position"));
        var outputs = new JsonArray(); outputs.add(port("visited", "已访地点", "position"));
        sub.add("inputs", inputs); sub.add("outputs", outputs);
        sub.add("nodes", new JsonArray()); sub.add("edges", new JsonArray());
        node(sub, "start", "start");
        node(sub, "visit", "move");
        node(sub, "end", "end");
        flow(sub, "start", "visit"); flow(sub, "visit", "end");
        wire(sub, "start", "in:place", "visit", "target", "position");
        wire(sub, "start", "in:place", "end", "out:visited", "position");
        return sub;
    }

    private static void declare(JsonObject graph, String id, String name, String type, com.google.gson.JsonElement initial) {
        var card = node(graph, id, DollVariables.DECLARE);
        card.addProperty("name", name); card.addProperty("type", type);
        card.addProperty("parameter", false); card.add("initial", initial);
    }



    public static JsonObject loopPatrol(net.minecraft.core.BlockPos... targets) {
        var root = DollSource.parse(DollTaskGraph.blank());
        root.addProperty("version", DollTaskGraph.SUBROUTINE_VERSION);
        root.addProperty("name", "分段巡查");
        root.getAsJsonArray("edges").asList().clear();
        var call = node(root, "call", DollSubroutines.CALL);
        call.addProperty("ref", "patrol"); call.addProperty("mode", DollSubroutines.EACH);
        call.addProperty("element", "place"); call.addProperty("limit", Math.max(1, targets.length));
        var list = new JsonArray();
        for (var target : targets) list.add(position(target.getX(), target.getY(), target.getZ()));
        call.add("in:place", list);
        flow(root, "start", "call"); flow(root, "call", "end");
        var subs = new JsonArray(); subs.add(patrolSubroutine()); root.add("subroutines", subs);
        return root;
    }

    public static JsonObject singlePatrol(net.minecraft.core.BlockPos target) {
        var root = DollSource.parse(DollTaskGraph.blank());
        root.addProperty("version", DollTaskGraph.SUBROUTINE_VERSION);
        root.addProperty("name", "单次巡查组合");
        root.getAsJsonArray("edges").asList().clear();
        var call = node(root, "call", DollSubroutines.CALL);
        call.addProperty("ref", "patrol"); call.addProperty("mode", DollSubroutines.ONCE);
        call.add("in:place", position(target.getX(), target.getY(), target.getZ()));
        node(root, "goHome", "move");
        flow(root, "start", "call"); flow(root, "call", "goHome"); flow(root, "goHome", "end");
        wire(root, "call", "out:visited", "goHome", "target", "position");
        var subs = new JsonArray(); subs.add(patrolSubroutine()); root.add("subroutines", subs);
        return root;
    }

    public static JsonObject finalPatrol() {
        var root = DollSource.parse(DollTaskGraph.blank());
        root.addProperty("version", DollTaskGraph.SUBROUTINE_VERSION);
        root.addProperty("name", "巡查整条路线");
        root.getAsJsonArray("edges").asList().clear();
        declare(root, "home", "出发格", "position", position(0, 64, 0));
        declare(root, "bag", "背包", "list<item>", new JsonArray());
        declare(root, "boxes", "箱位", "list<position>", new JsonArray());
        declare(root, "status", "记录", "string", new JsonPrimitive(""));
        node(root, "self", DollSensors.SELF);
        node(root, "bagSensor", DollSensors.BAG);
        var chests = node(root, "search", DollSensors.CHESTS);
        chests.addProperty("radius", 4); chests.addProperty("limit", 8);
        node(root, "setHome", DollVariables.SET).addProperty("ref", "home");
        node(root, "setBag", DollVariables.SET).addProperty("ref", "bag");
        node(root, "setBoxes", DollVariables.SET).addProperty("ref", "boxes");
        node(root, "readBoxes", DollVariables.READ).addProperty("ref", "boxes");
        var length = node(root, "length", DollOperations.LENGTH); length.addProperty("element", "position");
        var compare = node(root, "available", DollOperations.COMPARE);
        compare.addProperty("type", "number"); compare.addProperty("op", "gt"); compare.add("b", new JsonPrimitive(0));
        var choice = node(root, "choice", DollFlow.CONDITION); choice.addProperty("pair", "join");
        node(root, "join", DollFlow.MERGE).addProperty("pair", "choice");
        var call = node(root, "patrol", DollSubroutines.CALL);
        call.addProperty("ref", "patrol"); call.addProperty("mode", DollSubroutines.EACH);
        call.addProperty("element", "place"); call.addProperty("limit", 8);
        var empty = node(root, "setEmpty", DollVariables.SET);
        empty.addProperty("ref", "status"); empty.addProperty("value", "暂未发现");
        node(root, "readHome", DollVariables.READ).addProperty("ref", "home");
        node(root, "goHome", "move");
        flow(root, "start", "setHome"); flow(root, "setHome", "setBag"); flow(root, "setBag", "setBoxes");
        flow(root, "setBoxes", "choice");
        wire(root, "choice", "yes", "patrol", "in", "flow");
        wire(root, "patrol", "next", "join", "yes", "flow");
        wire(root, "choice", "no", "setEmpty", "in", "flow");
        wire(root, "setEmpty", "next", "join", "no", "flow");
        flow(root, "join", "goHome"); flow(root, "goHome", "end");
        wire(root, "self", "value", "setHome", "value", "position");
        wire(root, "bagSensor", "value", "setBag", "value", "list<item>");
        wire(root, "search", "value", "setBoxes", "value", "list<position>");
        wire(root, "readBoxes", "value", "length", "list", "list<position>");
        wire(root, "length", "value", "available", "a", "number");
        wire(root, "available", "value", "choice", "test", "boolean");
        wire(root, "readBoxes", "value", "patrol", "in:place", "list<position>");
        wire(root, "readHome", "value", "goHome", "target", "position");
        var subs = new JsonArray(); subs.add(patrolSubroutine()); root.add("subroutines", subs);
        return root;
    }
}
