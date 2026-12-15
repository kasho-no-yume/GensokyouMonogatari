package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.ritual.doll.DollSensors;
import com.bitsson.gensokyou.ritual.doll.DollSource;
import com.bitsson.gensokyou.ritual.doll.DollTaskGraph;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;

import static com.bitsson.gensokyou.testkit.DollVariableRoute.node;
import static com.bitsson.gensokyou.testkit.DollOperationRoute.*;

/** Save departure cell, backpack and chest positions, visit the nearest one and fly back. */
public final class DollSensorRoute {
    private DollSensorRoute() { }

    public static JsonObject nearby(BlockPos center, int limit) {
        var root = DollSource.parse(DollTaskGraph.blank());
        root.addProperty("name", "就近查箱"); root.addProperty("version", DollTaskGraph.SENSOR_VERSION);
        var nodes = root.getAsJsonArray("nodes");
        nodes.get(1).getAsJsonObject().addProperty("y", 925);
        save(root, "home", "出发格", "position", DollVariableRoute.position(0, 64, 0), DollSensors.SELF, 125);
        save(root, "bag", "背包", "list<item>", new JsonArray(), DollSensors.BAG, 255);
        var search = save(root, "boxes", "箱位", "list<position>", new JsonArray(), DollSensors.CHESTS, 390);
        if (center != null) search.add("center", DollVariableRoute.position(center.getX(), center.getY(), center.getZ()));
        search.addProperty("radius", 4); search.addProperty("limit", limit);
        node(root, "saved", "read_variable", -230, 635).addProperty("ref", "boxes");
        var get = node(root, "nearest", "op_list_get", 5, 610);
        get.addProperty("element", "position"); get.addProperty("index", 1);
        node(root, "visit", "move", 250, 610);
        node(root, "origin", "read_variable", 5, 790).addProperty("ref", "home");
        node(root, "back", "move", 250, 790);
        data(root, "saved", "value", "nearest", "list", "list<position>");
        data(root, "nearest", "value", "visit", "target", "position");
        data(root, "origin", "value", "back", "target", "position");
        flow(root, "start", "sethome"); flow(root, "sethome", "setbag"); flow(root, "setbag", "setboxes");
        flow(root, "setboxes", "visit"); flow(root, "visit", "back"); flow(root, "back", "end");
        return root;
    }

    private static JsonObject save(JsonObject root, String id, String name, String type, JsonElement initial, String kind, int y) {
        var decl = node(root, id, "declare_variable", -230, y);
        decl.addProperty("name", name); decl.addProperty("type", type); decl.addProperty("parameter", false); decl.add("initial", initial);
        node(root, "set" + id, "set_variable", 250, y).addProperty("ref", id);
        data(root, "read" + id, "value", "set" + id, "value", type);
        return node(root, "read" + id, kind, 5, y);
    }
}
