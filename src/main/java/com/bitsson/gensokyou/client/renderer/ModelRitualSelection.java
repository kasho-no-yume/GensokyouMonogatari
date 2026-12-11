package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Client-only pedestal outlines, independent of voxel picking and migration identity. */
public final class ModelRitualSelection extends SimpleJsonResourceReloadListener {
    private static Map<ResourceLocation, Pedestals> layouts = Map.of();

    public ModelRitualSelection() { super(new Gson(), "model_ritual_selection"); }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> entries, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, Pedestals> next = new HashMap<>();
        for (var layout : ModelRitualLayout.all()) {
            if (layout.slots().isEmpty()) continue;
            var data = entries.get(layout.id());
            if (data == null) throw new IllegalArgumentException("Missing pedestal selection resource for " + layout.id());
            next.put(layout.id(), parse(layout, data.getAsJsonObject()));
        }
        layouts = Map.copyOf(next);
    }

    public static AABB outline(ModelRitualLayout layout, BlockPos offset, Vec3 localHit) {
        var pedestals = layouts.get(layout.id());
        if (pedestals == null) return null;
        int turns = com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.turns(layout.facing());
        var originalOffset = com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.rotate(offset, -turns);
        var originalHit = com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.vector(localHit.add(-.5, 0, -.5), -turns).add(.5, 0, .5);
        var box = pedestals.outline(layout.authored(), originalOffset, originalHit);
        return box == null ? null : com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.box(box, turns);
    }

    public static AABB bounds(ModelRitualLayout layout, int slot) {
        var pedestals = layouts.get(layout.id());
        var box = pedestals == null ? null : pedestals.bounds(slot);
        return box == null ? null : com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.box(box,
                com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.turns(layout.facing()));
    }

    static Pedestals parse(ModelRitualLayout layout, JsonObject data) {
        if (!layout.id().toString().equals(data.get("layout").getAsString()))
            throw new IllegalArgumentException("Pedestal selection identity differs from " + layout.id());
        Map<Integer, AABB> bounds = new LinkedHashMap<>();
        for (var element : data.getAsJsonArray("pedestals")) {
            var entry = element.getAsJsonObject();
            int slot = entry.get("slot").getAsInt();
            if (entry.get("slot").getAsDouble() != slot)
                throw new IllegalArgumentException("Non-integer pedestal selection slot in " + layout.id());
            var values = entry.getAsJsonArray("bounds");
            if (values.size() != 6) throw new IllegalArgumentException("A pedestal needs exactly one six-coordinate box: " + layout.id());
            double[] v = new double[6];
            for (int i = 0; i < v.length; i++) {
                v[i] = values.get(i).getAsDouble();
                if (!Double.isFinite(v[i])) throw new IllegalArgumentException("Non-finite pedestal selection in " + layout.id());
            }
            if (v[0] >= v[3] || v[1] >= v[4] || v[2] >= v[5])
                throw new IllegalArgumentException("Empty/reversed pedestal selection in " + layout.id());
            if (bounds.putIfAbsent(slot, new AABB(v[0], v[1], v[2], v[3], v[4], v[5])) != null)
                throw new IllegalArgumentException("Duplicate pedestal selection slot " + slot + " in " + layout.id());
        }
        var expected = new HashSet<>(layout.slotOrder());
        if (!bounds.keySet().equals(expected))
            throw new IllegalArgumentException("Pedestal selection slots differ from " + layout.id() + ": " + bounds.keySet());
        return new Pedestals(layout, bounds);
    }

    static final class Pedestals {
        private final Map<Integer, AABB> bounds;
        private final Map<BlockPos, List<Integer>> byCell;

        Pedestals(ModelRitualLayout layout, Map<Integer, AABB> bounds) {
            this.bounds = Map.copyOf(bounds);
            Map<BlockPos, List<Integer>> index = new HashMap<>();
            bounds.forEach((slot, box) -> {
                for (var cell : layout.cells().keySet())
                    if (box.inflate(1e-6).intersects(new AABB(cell)))
                        index.computeIfAbsent(cell, ignored -> new ArrayList<>()).add(slot);
            });
            index.replaceAll((cell, slots) -> List.copyOf(slots));
            byCell = Map.copyOf(index);
        }

        AABB bounds(int slot) { return bounds.get(slot); }

        AABB outline(ModelRitualLayout layout, BlockPos offset, Vec3 localHit) {
            var cell = layout.cells().get(offset);
            if (cell == null) return null;
            // Preserve exact routing for mixed tray cells and the generous displayed-item hit region.
            int slot = cell.slotAt(localHit.x, localHit.y, localHit.z);
            if (slot >= 0) return bounds.get(slot);
            if (!cell.offeringHits().isEmpty()) return null;
            // Some older layouts label the lower pedestal or a shared floor as body.
            // The actual point can still identify one complete pedestal without scanning the model.
            Vec3 point = localHit.add(offset.getX(), offset.getY(), offset.getZ());
            int found = -1;
            for (int candidate : byCell.getOrDefault(offset, List.of())) {
                var box = bounds.get(candidate);
                if (point.x < box.minX - 1e-6 || point.x > box.maxX + 1e-6
                        || point.y < box.minY - 1e-6 || point.y > box.maxY + 1e-6
                        || point.z < box.minZ - 1e-6 || point.z > box.maxZ + 1e-6) continue;
                if (found >= 0) return null;
                found = candidate;
            }
            return bounds.get(found);
        }
    }
}
