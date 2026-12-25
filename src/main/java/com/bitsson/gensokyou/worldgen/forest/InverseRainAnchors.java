package com.bitsson.gensokyou.worldgen.forest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Site-local coordinates. Only the caller owning the placement adds the world origin. */
public record InverseRainAnchors(Map<String, BlockPos> feet, Map<String, BlockPos> interact,
                                 Map<String, BlockPos> fx, Map<String, AABB> volumes, List<Gauge> gauges,
                                 InverseRainGates gates) {
    public record Gauge(int z, BlockPos target, BlockPos indicator, AABB basin) {}

    public static InverseRainAnchors read(Reader reader) {
        var root = JsonParser.parseReader(reader).getAsJsonObject();
        if (!ForestSiteManifest.Version.INVERSE_RAIN.key.equals(root.get("version").getAsString()))
            throw new IllegalArgumentException("Wrong inverse rain anchor version");
        var feet = points(root.getAsJsonObject("feet"), Set.of("entrance", "heart", "root_down", "root_up",
                "gate_0", "gate_1", "gate_2", "lower_rest", "bridge", "bridge_calibration", "telescope", "archive",
                "station_return", "guard_near", "guard_far", "trial_entry", "rest_1", "rest_2", "trial_exit",
                "flower", "guardian", "return"));
        var interact = points(root.getAsJsonObject("interact"), Set.of("gate_0", "gate_1", "gate_2",
                "bridge_calibration", "telescope", "archive", "flower"));
        var fx = points(root.getAsJsonObject("fx"), Set.of("spring", "seed", "rain_top", "bud", "bearing"));
        var volumes = new HashMap<String, AABB>();
        for (String key : List.of("grotto", "station", "flight", "gate_low", "gate_high", "arena"))
            volumes.put(key, box(root.getAsJsonObject("volumes").getAsJsonArray(key)));
        var gauges = new ArrayList<Gauge>();
        for (var entry : root.getAsJsonArray("gauges")) {
            var g = entry.getAsJsonObject();
            int z = g.get("z").getAsBigDecimal().intValueExact();
            if (gauges.size() >= 3) throw new IllegalArgumentException("Too many inverse rain gauges");
            gauges.add(new Gauge(z, point(g.getAsJsonArray("target")), point(g.getAsJsonArray("float")),
                    box(g.getAsJsonArray("basin"))));
        }
        if (gauges.size() != 3) throw new IllegalArgumentException("Expected three inverse rain gauges");
        return new InverseRainAnchors(feet, interact, fx, Map.copyOf(volumes), List.copyOf(gauges),
                InverseRainGates.from(interact, gauges));
    }

    private static Map<String, BlockPos> points(JsonObject object, Set<String> keys) {
        var points = new HashMap<String, BlockPos>();
        for (var key : keys) points.put(key, point(object.getAsJsonArray(key)));
        return Map.copyOf(points);
    }

    private static int coord(JsonArray a, int i) {
        if (!a.get(i).getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException("Expected coordinate");
        return a.get(i).getAsBigDecimal().intValueExact();
    }

    private static BlockPos point(JsonArray a) {
        if (a == null || a.size() != 3) throw new IllegalArgumentException("Expected xyz anchor");
        return position(a, 0);
    }

    private static BlockPos position(JsonArray a, int start) {
        int x = coord(a, start), y = coord(a, start + 1), z = coord(a, start + 2);
        if (!ForestSiteManifest.INVERSE_RAIN_BOUNDS.contains(x, y, z))
            throw new IllegalArgumentException("Anchor outside inverse rain bounds: " + a);
        return new BlockPos(x, y, z);
    }

    private static AABB box(JsonArray a) {
        if (a == null || a.size() != 6) throw new IllegalArgumentException("Expected inclusive box");
        var lo = position(a, 0);
        var hi = position(a, 3);
        if (lo.getX() > hi.getX() || lo.getY() > hi.getY() || lo.getZ() > hi.getZ())
            throw new IllegalArgumentException("Inverted inverse rain box: " + a);
        return AABB.encapsulatingFullBlocks(lo, hi);
    }

    public Map<String, BlockPos> questAnchors(BlockPos origin) {
        return Map.of("root_watermarks", origin.offset(gauges.get(1).target()),
                "broken_bridge", origin.offset(feet.get("bridge")),
                "trial_entry", origin.offset(feet.get("trial_entry")),
                "trial_reward", origin.offset(interact.get("flower")),
                "observation_record", origin.offset(interact.get("archive")));
    }
}
