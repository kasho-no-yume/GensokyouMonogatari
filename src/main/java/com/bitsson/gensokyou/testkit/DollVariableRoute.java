package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.ritual.doll.DollSource;
import com.bitsson.gensokyou.ritual.doll.DollTaskGraph;
import com.bitsson.gensokyou.ritual.doll.DollWorldTarget;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

/** Shared fixture for the terminal, ledger restart probe and server tests. */
public final class DollVariableRoute {
    private DollVariableRoute() { }

    public static JsonObject position(int x, int y, int z) {
        return new DollWorldTarget(ResourceLocation.withDefaultNamespace("overworld"), new BlockPos(x, y, z), null).json();
    }

    public static String inputs(JsonObject position) {
        return "{\"inputs\":[{\"id\":\"east\",\"value\":" + position + "}]}";
    }

    public static JsonObject graph(int moves, boolean shift) {
        var root = DollSource.parse(DollTaskGraph.blank());
        root.addProperty("version", 4); root.addProperty("name", "东仓往返"); root.addProperty("mode", shift ? "shift" : "once");
        var nodes = root.getAsJsonArray("nodes");
        nodes.get(0).getAsJsonObject().addProperty("y", 0);
        nodes.get(1).getAsJsonObject().addProperty("y", 105 + moves * 138);
        node(root, "read", "read_variable", 0, 198).addProperty("ref", "east");
        String previous = "start";
        for (int i = 0; i < moves; i++) {
            String id = "m" + i;
            var values = node(root, id, "move", 235, 105 + i * 138);
            if (moves == 3 && i == 1) values.add("target", position(0, 70, 0));
            else {
                if (moves == 3) {
                    var backup = position(i == 0 ? 10 : -10, 64, 10);
                    backup.addProperty("face", Direction.NORTH.getName()); values.add("target", backup);
                }
                edge(root, "read", id, false);
            }
            edge(root, previous, id, true);
            previous = id;
        }
        edge(root, previous, "end", true);
        var declaration = node(root, "east", "declare_variable", 0, 42);
        declaration.addProperty("name", "东仓"); declaration.addProperty("type", "position");
        declaration.addProperty("parameter", true); declaration.add("initial", position(120, 80, -30));
        return root;
    }

    public static JsonObject node(JsonObject root, String id, String kind, int x, int y) {
        var node = new JsonObject(); node.addProperty("id", id); node.addProperty("kind", kind);
        node.addProperty("x", x); node.addProperty("y", y);
        var values = new JsonObject(); node.add("values", values); root.getAsJsonArray("nodes").add(node); return values;
    }

    private static void edge(JsonObject root, String from, String to, boolean flow) {
        var edge = new JsonObject(); edge.addProperty("id", (flow ? "f" : "d") + to);
        var a = new JsonArray(); a.add(from); a.add(flow ? "next" : "value");
        var b = new JsonArray(); b.add(to); b.add(flow ? "in" : "target");
        edge.add("from", a); edge.add("to", b); edge.addProperty("type", flow ? "flow" : "position");
        root.getAsJsonArray("edges").add(edge);
    }
}
