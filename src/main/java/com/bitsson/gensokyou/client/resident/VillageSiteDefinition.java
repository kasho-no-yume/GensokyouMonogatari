package com.bitsson.gensokyou.client.resident;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Validated local contract for one visible village landmark block. */
public record VillageSiteDefinition(int version, String kind, String variant, ResourceLocation block,
                                    List<Slot> slots) {
    public static final int VERSION = 1;
    public static final Set<String> KINDS = Set.of("well", "rest_tree", "stall", "field_path",
            "flowers", "chimney", "chime");
    public static final int MAX_SLOTS = 16;
    private static final java.util.Map<String, Set<String>> USES = java.util.Map.of(
            "well", Set.of("stand"), "stall", Set.of("stand"), "field_path", Set.of("walk"),
            "rest_tree", Set.of("stand", "animal", "leaves"), "flowers", Set.of("butterfly", "firefly"),
            "chimney", Set.of("smoke"), "chime", Set.of("sound"));

    public VillageSiteDefinition {
        if (version != VERSION) throw new IllegalArgumentException("unsupported version " + version);
        if (!KINDS.contains(kind)) throw new IllegalArgumentException("unknown kind " + kind);
        if (variant == null || !variant.matches("[a-z0-9_./-]{1,64}")) {
            throw new IllegalArgumentException("invalid variant " + variant);
        }
        if (block == null) throw new IllegalArgumentException("missing block id");
        slots = List.copyOf(slots);
        if (slots.isEmpty() || slots.size() > MAX_SLOTS) {
            throw new IllegalArgumentException("slots must contain 1.." + MAX_SLOTS + " entries");
        }
        Set<String> ids = new HashSet<>();
        for (Slot slot : slots) {
            if (!ids.add(slot.id())) throw new IllegalArgumentException("duplicate slot id " + slot.id());
            if (!USES.get(kind).contains(slot.use())) throw new IllegalArgumentException("invalid use " + slot.use() + " for " + kind);
        }
    }

    public static VillageSiteDefinition parse(JsonObject json) {
        int version = required(json, "version").getAsBigDecimal().intValueExact();
        if (version != VERSION) throw new IllegalArgumentException("unsupported version " + version);
        String kind = required(json, "kind").getAsString();
        String variant = required(json, "variant").getAsString();
        ResourceLocation block = ResourceLocation.parse(required(json, "block").getAsString());
        JsonArray values = required(json, "slots").getAsJsonArray();
        if (values.size() > MAX_SLOTS) throw new IllegalArgumentException("too many slots");
        List<Slot> slots = new ArrayList<>();
        for (JsonElement element : values) {
            JsonObject object = element.getAsJsonObject();
            String id = required(object, "id").getAsString();
            String use = required(object, "use").getAsString();
            Vec offset = vector(required(object, "offset").getAsJsonArray(), id + ".offset");
            Vec lookAt = object.has("lookAt") ? vector(object.getAsJsonArray("lookAt"), id + ".lookAt") : null;
            List<Vec> points = new ArrayList<>();
            if (object.has("points")) {
                JsonArray path = object.getAsJsonArray("points");
                if (path.size() > ResidentRoute.MAX_POINTS) throw new IllegalArgumentException("too many points in " + id);
                for (JsonElement point : path) points.add(vector(point.getAsJsonArray(), id + ".points"));
            }
            double radius = object.has("radius") ? object.get("radius").getAsDouble() : 0;
            slots.add(new Slot(id, use, offset, lookAt, points, radius));
        }
        return new VillageSiteDefinition(version, kind, variant, block, slots);
    }

    private static JsonElement required(JsonObject json, String key) {
        JsonElement value = json.get(key);
        if (value == null || value.isJsonNull()) throw new IllegalArgumentException("missing field " + key);
        return value;
    }

    private static Vec vector(JsonArray array, String label) {
        if (array.size() != 3) throw new IllegalArgumentException(label + " must contain x, y, z");
        return new Vec(array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble());
    }

    public record Slot(String id, String use, Vec offset, Vec lookAt, List<Vec> points, double radius) {
        public Slot {
            if (id == null || !id.matches("[a-z0-9_./-]{1,64}") || offset == null) {
                throw new IllegalArgumentException("invalid slot");
            }
            points = List.copyOf(points);
            if (use.equals("stand") && (lookAt == null || offset.x == lookAt.x && offset.z == lookAt.z)) {
                throw new IllegalArgumentException("stand slot needs a distinct lookAt: " + id);
            }
            if (use.equals("walk")) {
                if (points.isEmpty()) throw new IllegalArgumentException("walk needs at least two points: " + id);
                double length = 0;
                for (int i = 1; i < points.size(); i++) {
                    var a = points.get(i - 1);
                    var b = points.get(i);
                    double step = Math.hypot(Math.hypot(b.x - a.x, b.z - a.z), b.y - a.y);
                    if (step < .05) throw new IllegalArgumentException("duplicate walk point in " + id);
                    length += step;
                }
                if (length < 4 || length > 16 || points.size() > ResidentRoute.MAX_POINTS || !offset.equals(points.getFirst())) {
                    throw new IllegalArgumentException("walk must start at offset and span 4..16 blocks: " + id);
                }
            }
            if (!Double.isFinite(radius) || radius < 0 || radius > 16 || (use.endsWith("fly") && radius == 0))
                throw new IllegalArgumentException("invalid radius in " + id);
        }
    }

    public record Vec(double x, double y, double z) {
        public Vec {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                    || Math.abs(x) > 32 || Math.abs(y) > 32 || Math.abs(z) > 32) {
                throw new IllegalArgumentException("invalid local coordinate");
            }
        }
    }
}
