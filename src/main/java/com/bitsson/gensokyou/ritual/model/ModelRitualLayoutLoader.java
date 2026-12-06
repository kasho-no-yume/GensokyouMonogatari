package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.behavior.WujinzangRecovery;
import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Resource decoding/validation; no content list, world lookup, registry resolution or client types. */
public final class ModelRitualLayoutLoader {
    record Decoded(ResourceLocation id, ResourceLocation pattern, int level, int version,
                   ResourceLocation atlas, ResourceLocation anchor, ResourceLocation part, ResourceLocation tray, ResourceLocation pedestal,
                   Map<BlockPos, ModelRitualLayout.Cell> cells, Set<BlockPos> clearance,
                   List<ModelRitualLayout.Slot> slots, List<Integer> slotOrder,
                   Map<String, ModelRitualLayout.Clip> clips, AABB bounds, String fingerprint) {}

    public static ModelRitualLayout read(ResourceLocation resource) {
        String path = "/data/" + resource.getNamespace() + "/model_rituals/" + resource.getPath() + ".json";
        try (var stream = ModelRitualLayoutLoader.class.getResourceAsStream(path)) {
            if (stream == null) throw new IllegalArgumentException("missing resource " + path);
            try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                return parse(resource, JsonParser.parseReader(reader).getAsJsonObject());
            }
        } catch (IOException | RuntimeException e) { throw new IllegalArgumentException("Model layout " + path + ": " + e.getMessage(), e); }
    }

    public static ModelRitualLayout parse(ResourceLocation resource, JsonObject original) {
        try { return decode(resource, original); }
        catch (RuntimeException e) { throw new IllegalArgumentException("Model layout " + resource + ": " + e.getMessage(), e); }
    }

    private static ModelRitualLayout decode(ResourceLocation resource, JsonObject data) {
        var id = id(data, "id"); var pattern = id(data, "pattern");
        require(id.equals(resource), "id differs from resource " + resource);
        int version = integer(data.get("version"), "version"), level = integer(data.get("level"), "level");
        require(version > 0 && level >= 0, "version must be positive and level non-negative");
        boolean old = ChinkonLayoutCompatibility.supports(id, pattern, level, version);
        var atlas = role(data, "atlas", old ? "gensokyou:block/chinkon_hanshou_atlas" : null);
        var anchor = role(data, "anchor", old ? "gensokyou:chinkon_monument" : null);
        var family = role(data, "blockFamily", old ? "gensokyou:chinkon_monument" : null);
        Map<BlockPos, ModelRitualLayout.Cell> cells = new LinkedHashMap<>();
        for (var value : array(data, "cells")) {
            var cell = value.getAsJsonObject(); var offset = pos(array(cell, "offset"), "cells.offset");
            int slot = integer(cell.get("slot"), "cells.slot"); require(slot >= -1, "cells.slot must be -1 or an authored ID");
            var boxes = boxes(array(cell, "boxes"), "cells.boxes");
            var collision = cell.has("collision") ? boxes(array(cell, "collision"), "cells.collision") : boxes;
            Map<Integer, List<AABB>> offeringHits = new LinkedHashMap<>();
            if (cell.has("offeringHits")) {
                require(!offset.equals(BlockPos.ZERO), "anchor cannot contain offeringHits");
                for (var region : array(cell, "offeringHits")) {
                    var hit = region.getAsJsonObject(); int target = integer(hit.get("slot"), "offeringHits.slot");
                    var hitBoxes = boxes(array(hit, "boxes"), "offeringHits.boxes");
                    require(target >= 0 && !hitBoxes.isEmpty(), "invalid/empty offeringHits region");
                    List<AABB> volumes = hitBoxes.asList().stream().map(e -> {
                        var v = vector(e.getAsJsonArray(), 6, "offeringHits.boxes");
                        return new AABB(v[0]/64, v[1]/64, v[2]/64, v[3]/64, v[4]/64, v[5]/64);
                    }).toList();
                    for (var existing : offeringHits.values()) for (var a : existing) for (var b : volumes)
                        require(!a.intersects(b), "overlapping offeringHits from different slots");
                    require(offeringHits.putIfAbsent(target, volumes) == null, "duplicate offeringHits.slot");
                }
                require(offeringHits.size() >= 2, "offeringHits requires multiple distinct slots");
                require(slot < 0 || offeringHits.containsKey(slot), "offeringHits must include the cell's own slot");
            }
            require(cells.putIfAbsent(offset, new ModelRitualLayout.Cell(offset, slot, boxes, collision, offeringHits)) == null, "duplicate cells.offset " + offset);
        }
        require(cells.containsKey(BlockPos.ZERO), "cells lacks anchor offset [0,0,0]");
        require(cells.get(BlockPos.ZERO).slot() == -1, "anchor cell cannot also be a real pedestal or tray");
        Set<BlockPos> clearance = new LinkedHashSet<>();
        if (data.has("clearance")) for (var value : array(data, "clearance")) clearance.add(pos(value.getAsJsonArray(), "clearance"));
        clearance.removeAll(cells.keySet());
        List<ModelRitualLayout.Slot> slots = new ArrayList<>();
        Set<Integer> ids = new HashSet<>(); Set<BlockPos> pedestalCells = new HashSet<>();
        for (var value : array(data, "slots")) {
            var slot = value.getAsJsonObject(); int authored = integer(slot.get("id"), "slots.id");
            require(authored >= 0 && ids.add(authored), "duplicate/negative slots.id " + authored);
            var cell = pos(array(slot, "cell"), "slots.cell");
            require(pedestalCells.add(cell) && cells.containsKey(cell), "slots.cell missing or duplicated " + cell);
            require(cells.get(cell).slot() == authored, "slots.cell role disagrees with slots.id " + authored);
            double[] position = vector(array(slot, "position"), 3, "slots.position");
            slots.add(new ModelRitualLayout.Slot(authored, cell, position[0], position[1], position[2]));
        }
        List<Integer> order = array(data, "slotOrder").asList().stream().map(e -> integer(e, "slotOrder")).toList();
        require(order.size() == ids.size() && new HashSet<>(order).equals(ids), "slotOrder must be a bijection of slots.id");
        for (var cell : cells.values()) {
            require(cell.slot() < 0 || ids.contains(cell.slot()), "cells.slot references unknown ID " + cell.slot());
            require(ids.containsAll(cell.offeringHits().keySet()), "offeringHits references unknown slot ID");
        }
        Map<String, ModelRitualLayout.Clip> clips = new LinkedHashMap<>();
        clips.put("idle", clip(data, ids, "idle"));
        if (data.has("animations")) for (var entry : data.getAsJsonObject("animations").entrySet()) {
            require(!entry.getKey().isBlank() && !clips.containsKey(entry.getKey()), "duplicate/blank animation " + entry.getKey());
            clips.put(entry.getKey(), clip(entry.getValue().getAsJsonObject(), ids, entry.getKey()));
        }
        AABB bounds;
        if (data.has("bounds")) {
            var v = vector(array(data, "bounds"), 6, "bounds");
            require(v[0] < v[3] && v[1] < v[4] && v[2] < v[5], "bounds min must precede max");
            bounds = new AABB(v[0], v[1], v[2], v[3], v[4], v[5]);
        } else {
            require(old, "missing required bounds"); bounds = ChinkonLayoutCompatibility.bounds(level, cells.keySet(), clearance);
        }
        // Deliberately hash the ORIGINAL JSON, before defaults or internal named clips are represented.
        CompoundTag canonical = new CompoundTag(); canonical.putString("Layout", data.toString());
        String fingerprint = WujinzangRecovery.fingerprint(canonical);
        ZaohuaLayoutCompatibility.correctClearance(id, version, fingerprint, clearance);
        WujinzangLayoutCompatibility.correctClearance(id, version, fingerprint, slots, clearance);
        return new ModelRitualLayout(new Decoded(id, pattern, level, version, atlas, anchor,
                ResourceLocation.parse(family + "_part"), ResourceLocation.parse(family + "_tray"), ResourceLocation.parse(family + "_pedestal"),
                Collections.unmodifiableMap(cells), Collections.unmodifiableSet(clearance), List.copyOf(slots), List.copyOf(order),
                Collections.unmodifiableMap(clips), bounds, fingerprint));
    }

    private static ModelRitualLayout.Clip clip(JsonObject data, Set<Integer> slots, String name) {
        double period = number(data.get("period"), "animations." + name + ".period"); require(period > 0, "non-positive period in " + name);
        List<ModelRitualLayout.Bone> bones = new ArrayList<>(); Set<String> names = new HashSet<>();
        for (var value : array(data, "bones")) {
            var b = value.getAsJsonObject(); String bone = b.get("name").getAsString();
            require(!bone.isBlank() && names.add(bone), "duplicate/blank bone " + name + "/" + bone);
            if (bone.startsWith("slot_")) require(slots.contains(Integer.parseInt(bone.substring(5))), "unknown slot locator " + bone);
            var pivot = vector(array(b, "pivot"), 3, "bones.pivot");
            Map<String, List<ModelRitualLayout.Keyframe>> tracks = new LinkedHashMap<>();
            for (var entry : b.getAsJsonObject("tracks").entrySet()) {
                require(Set.of("position", "rotation", "scale").contains(entry.getKey()), "unknown animation channel " + entry.getKey());
                List<ModelRitualLayout.Keyframe> frames = new ArrayList<>();
                for (var frame : entry.getValue().getAsJsonArray()) {
                    var v = vector(frame.getAsJsonArray(), 4, "bones.tracks." + entry.getKey());
                    require(v[0] >= 0 && v[0] <= period, "keyframe time outside period in " + bone);
                    frames.add(new ModelRitualLayout.Keyframe(v[0], v[1], v[2], v[3]));
                }
                frames.sort(Comparator.comparingDouble(ModelRitualLayout.Keyframe::time)); tracks.put(entry.getKey(), List.copyOf(frames));
            }
            bones.add(new ModelRitualLayout.Bone(bone, pivot[0], pivot[1], pivot[2], b.get("mesh").getAsBoolean(), Map.copyOf(tracks)));
        }
        for (int slot : slots) require(names.contains("slot_" + slot), "missing slot locator slot_" + slot + " in " + name);
        return new ModelRitualLayout.Clip(period, List.copyOf(bones));
    }
    private static JsonArray boxes(JsonArray boxes, String field) {
        for (var box : boxes) {
            var v = vector(box.getAsJsonArray(), 6, field);
            for (double n : v) require(n >= 0 && n <= 64 && n == Math.rint(n), field + " coordinates must be integers in [0,64]");
            require(v[0] < v[3] && v[1] < v[4] && v[2] < v[5], field + " min must precede max");
        }
        return boxes.deepCopy();
    }
    private static JsonArray array(JsonObject data, String field) { require(data.has(field) && data.get(field).isJsonArray(), "missing/invalid " + field); return data.getAsJsonArray(field); }
    private static ResourceLocation id(JsonObject data, String field) { require(data.has(field), "missing required " + field); return ResourceLocation.parse(data.get(field).getAsString()); }
    private static ResourceLocation role(JsonObject data, String field, String fallback) { require(data.has(field) || fallback != null, "missing required " + field); return data.has(field) ? id(data, field) : ResourceLocation.parse(fallback); }
    private static double number(JsonElement value, String field) { require(value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber(), "invalid number " + field); double n = value.getAsDouble(); require(Double.isFinite(n), "non-finite " + field); return n; }
    private static int integer(JsonElement value, String field) { double n = number(value, field); require(n == Math.rint(n) && n >= Integer.MIN_VALUE && n <= Integer.MAX_VALUE, "invalid integer " + field); return (int)n; }
    private static double[] vector(JsonArray values, int size, String field) { require(values.size() == size, field + " needs " + size + " coordinates"); double[] out = new double[size]; for (int i = 0; i < size; i++) out[i] = number(values.get(i), field); return out; }
    private static BlockPos pos(JsonArray v, String field) { require(v.size() == 3, field + " needs 3 coordinates"); int x = integer(v.get(0), field), y = integer(v.get(1), field), z = integer(v.get(2), field); require(Math.abs((long)x) <= 30000000 && Math.abs((long)z) <= 30000000 && y >= -2048 && y <= 2047, field + " outside packed block position range"); return new BlockPos(x, y, z); }
    private static void require(boolean condition, String message) { if (!condition) throw new IllegalArgumentException(message); }
    private ModelRitualLayoutLoader() {}
}
