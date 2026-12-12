package com.bitsson.gensokyou.ritual.doll;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/** One-time import in the original host context; raw NBT and source are always retained. */
final class DollLegacyImport {
    private DollLegacyImport() { }

    static void apply(DollTaskLibrary library, CompoundTag raw, @Nullable ResourceLocation dimension, @Nullable BlockPos core) {
        CompoundTag backup = raw.copy();
        backup.putBoolean("WorldTargetsConverted", dimension != null && core != null);
        if (dimension != null && core != null) {
            backup.putString("SourceDim", dimension.toString()); backup.putLong("Source", core.asLong());
        }
        library.preserveLegacy(backup);
        String draft = raw.getString("Draft");
        if (!draft.isEmpty()) {
            try { library.legacyDraft(convert(draft, dimension, core)); }
            catch (RuntimeException error) {
                backup.putString("DraftReason", error.getMessage() == null ? "legacy_pending" : error.getMessage());
                library.preserveLegacy(backup);
            }
        }
        for (var value : raw.getList("Tasks", CompoundTag.TAG_COMPOUND)) {
            CompoundTag record = ((CompoundTag) value).copy();
            String source = record.getString("Source"), graph = "", reason = "legacy_pending", name = "v1 #" + record.getLong("Id");
            try {
                graph = convert(source, dimension, core);
                var root = DollSource.parse(graph);
                if (root.has("name") && !root.get("name").getAsString().isBlank()) name = root.get("name").getAsString();
                reason = "legacy_read_only";
            } catch (RuntimeException error) { reason = error.getMessage() == null ? "legacy_pending" : error.getMessage(); }
            library.importDefinition(record.getLong("Id"), record.getInt("ProgramRevision"), source, graph, name, reason, record);
        }
    }

    private static String convert(String source, @Nullable ResourceLocation dimension, @Nullable BlockPos core) {
        if (dimension == null || core == null) throw new IllegalArgumentException("legacy_source_missing");
        JsonObject old = DollSource.parse(source);
        if (!old.has("version") || old.get("version").getAsInt() != 1 || !old.has("steps"))
            throw new IllegalArgumentException("legacy_format");
        JsonObject root = new JsonObject(); root.addProperty("version", DollTaskGraph.VERSION);
        root.addProperty("name", old.has("name") ? old.get("name").getAsString() : "v1"); root.addProperty("mode", "once");
        JsonArray nodes = new JsonArray(), edges = new JsonArray();
        node(nodes, "start", "start", 275, 35, new JsonObject(), null);
        node(nodes, "end", "end", 260, 370, new JsonObject(), null);
        lane(old.getAsJsonArray("steps"), nodes, edges, "start", "next", "end", dimension, core, 0, 0);
        root.add("nodes", nodes); root.add("edges", edges);
        String result = root.toString();
        if (DollTaskGraph.bytes(result) > DollTaskGraph.MAX_BYTES) throw new IllegalArgumentException("legacy_oversize");
        return result;
    }

    private static void lane(JsonArray steps, JsonArray nodes, JsonArray edges, String previous, String output,
                             String end, ResourceLocation dim, BlockPos core, int depth, int x) {
        if (depth > 16 || nodes.size() > 4096) throw new IllegalArgumentException("legacy_oversize");
        int index = 0;
        for (var value : steps) {
            JsonObject old = value.getAsJsonObject(), fields = new JsonObject();
            String kind = old.get("op").getAsString(), id = "legacy_" + nodes.size();
            if (!java.util.List.of("take", "put", "move", "wait", "notify", "swap", "craft", "repeat", "menu_take", "menu_put").contains(kind))
                throw new IllegalArgumentException("legacy_kind");
            for (String key : java.util.List.of("text", "count", "slot", "hand", "id"))
                if (old.has(key)) fields.add(key.equals("id") && (kind.equals("take") || kind.equals("put")) ? "item" : key, old.get(key).deepCopy());
            if (old.has("ticks")) fields.addProperty("count", old.get("ticks").getAsDouble() / 20);
            if (old.has("times")) fields.add("count", old.get("times").deepCopy());
            if (old.has("dx") || old.has("dy") || old.has("dz")) {
                long tx = core.getX() + offset(old, "dx"), ty = core.getY() + offset(old, "dy"), tz = core.getZ() + offset(old, "dz");
                if (tx < Integer.MIN_VALUE || tx > Integer.MAX_VALUE || ty < Integer.MIN_VALUE || ty > Integer.MAX_VALUE || tz < Integer.MIN_VALUE || tz > Integer.MAX_VALUE)
                    throw new IllegalArgumentException("target_range");
                fields.add("target", new DollWorldTarget(dim, new BlockPos((int) tx, (int) ty, (int) tz), null).json());
            }
            node(nodes, id, kind, 270 + x, 160 + index++ * 215, fields, old);
            edge(edges, previous, output, id);
            if (kind.equals("repeat")) {
                String bodyEnd = id + "_end";
                node(nodes, bodyEnd, "end", 555 + x, 370 + index * 215, new JsonObject(), null);
                lane(old.getAsJsonArray("body"), nodes, edges, id, "body", bodyEnd, dim, core, depth + 1, x + 285);
            }
            previous = id; output = kind.equals("repeat") ? "after" : "next";
        }
        edge(edges, previous, output, end);
    }
    private static long offset(JsonObject old, String key) { return old.has(key) ? old.get(key).getAsBigDecimal().longValueExact() : 0; }
    private static void node(JsonArray nodes, String id, String kind, double x, double y, JsonObject fields, @Nullable JsonObject legacy) {
        JsonObject node = new JsonObject(); node.addProperty("id", id); node.addProperty("kind", kind);
        node.addProperty("x", x); node.addProperty("y", y); node.add("values", fields);
        if (legacy != null) node.add("legacy", legacy.deepCopy()); nodes.add(node);
    }
    private static void edge(JsonArray edges, String from, String output, String to) {
        JsonObject edge = new JsonObject(); edge.addProperty("id", "legacy_e" + edges.size()); edge.addProperty("type", "flow");
        JsonArray a = new JsonArray(), b = new JsonArray(); a.add(from); a.add(output); b.add(to); b.add("in");
        edge.add("from", a); edge.add("to", b); edges.add(edge);
    }
}
