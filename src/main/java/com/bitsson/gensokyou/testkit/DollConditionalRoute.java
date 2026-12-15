package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.ritual.doll.DollTaskGraph;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;

import static com.bitsson.gensokyou.testkit.DollOperationRoute.*;
import static com.bitsson.gensokyou.testkit.DollVariableRoute.node;
import static com.bitsson.gensokyou.testkit.DollVariableRoute.position;

/** Use the first saved chest if available. Both paths set a destination for a single common flight. */
public final class DollConditionalRoute {
    private DollConditionalRoute() { }

    public static JsonObject choose(BlockPos center) {
        var root = DollSensorRoute.nearby(center, 8);
        root.addProperty("version", DollTaskGraph.CONDITIONAL_VERSION);
        root.addProperty("name", "有箱去箱，无箱回程");
        var nodes = root.getAsJsonArray("nodes");
        nodes.asList().removeIf(n -> java.util.Set.of("bag", "setbag", "readbag", "visit", "back").contains(n.getAsJsonObject().get("id").getAsString()));
        for (var raw : nodes) {
            var n = raw.getAsJsonObject();
            int[] at = switch (n.get("id").getAsString()) {
                case "setboxes" -> new int[]{250, 300};
                case "boxes" -> new int[]{-240, 300};
                case "readboxes" -> new int[]{0, 300};
                case "saved" -> new int[]{-475, 510};
                case "nearest" -> new int[]{-210, 700};
                case "origin" -> new int[]{740, 700};
                case "end" -> new int[]{275, 1195};
                default -> null;
            };
            if (at != null) { n.addProperty("x", at[0]); n.addProperty("y", at[1]); }
        }
        root.getAsJsonArray("edges").asList().clear();
        var dest = node(root, "dest", "declare_variable", 750, 930);
        dest.addProperty("name", "目的地"); dest.addProperty("type", "position"); dest.addProperty("parameter", false);
        dest.add("initial", position(0, 0, 0));
        node(root, "length", "op_list_length", -230, 500).addProperty("element", "position");
        var test = node(root, "available", "op_compare", 10, 490);
        test.addProperty("type", "number"); test.addProperty("op", "gt"); test.addProperty("b", 0);
        node(root, "choice", "condition", 250, 500).addProperty("pair", "join");
        node(root, "join", "merge", 250, 890).addProperty("pair", "choice");
        node(root, "found", "set_variable", 55, 695).addProperty("ref", "dest");
        node(root, "empty", "set_variable", 445, 695).addProperty("ref", "dest");
        node(root, "target", "read_variable", 5, 1015).addProperty("ref", "dest");
        node(root, "go", "move", 250, 1015);
        flow(root, "start", "sethome"); flow(root, "sethome", "setboxes"); flow(root, "setboxes", "choice");
        data(root, "choice", "yes", "found", "in", "flow"); data(root, "found", "next", "join", "yes", "flow");
        data(root, "choice", "no", "empty", "in", "flow"); data(root, "empty", "next", "join", "no", "flow");
        flow(root, "join", "go"); flow(root, "go", "end");
        data(root, "readhome", "value", "sethome", "value", "position");
        data(root, "readboxes", "value", "setboxes", "value", "list<position>");
        data(root, "saved", "value", "length", "list", "list<position>");
        data(root, "length", "value", "available", "a", "number");
        data(root, "available", "value", "choice", "test", "boolean");
        data(root, "saved", "value", "nearest", "list", "list<position>");
        data(root, "nearest", "value", "found", "value", "position");
        data(root, "origin", "value", "empty", "value", "position");
        data(root, "target", "value", "go", "target", "position");
        return root;
    }
}
