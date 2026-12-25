package com.bitsson.gensokyou.worldgen.forest;

import com.bitsson.gensokyou.worldgen.forest.InverseRainProgress.Water;
import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.Map;

/** The three east-facing wheels, in site coordinates. Facing west, brass is left and the old line is right. */
public record InverseRainGates(int x, int y, int south, int middle, int north) {
    private static final List<String> LABELS = List.of("A", "B", "C");

    public InverseRainGates {
        var b = ForestSiteManifest.INVERSE_RAIN_BOUNDS;
        if (!b.contains(x, y, south) || !b.contains(x - 1, y - 1, north - 1) || !b.contains(x - 1, y + 1, south + 1)
                || south - middle < 3 || middle - north < 3)
            throw new IllegalArgumentException("Invalid inverse rain wheel spacing");
    }

    static InverseRainGates from(Map<String, BlockPos> interact, List<InverseRainAnchors.Gauge> gauges) {
        var a = interact.get("gate_0");
        var gates = new InverseRainGates(a.getX(), a.getY(), a.getZ(), interact.get("gate_1").getZ(), interact.get("gate_2").getZ());
        for (int i = 0; i < 3; i++) {
            var gauge = gauges.get(i);
            if (!gates.wheel(i).equals(interact.get("gate_" + i)) || gauge.z() != gates.z(i)
                    || !gates.indicator(i, Water.INITIAL).equals(gauge.indicator())
                    || !gates.mark(i, Water.TARGET.level(i)).equals(gauge.target()))
                throw new IllegalArgumentException("Inverse rain gauge disagrees with the water puzzle: " + i);
        }
        return gates;
    }

    private int z(int gate) {
        return switch (gate) {
            case 0 -> south;
            case 1 -> middle;
            case 2 -> north;
            default -> throw new IllegalArgumentException("Unknown gate " + gate);
        };
    }

    public int index(int localX, int localY, int localZ) {
        if (localX != x || localY != y) return -1;
        return localZ == south ? 0 : localZ == middle ? 1 : localZ == north ? 2 : -1;
    }

    public int index(BlockPos origin, BlockPos world) {
        return index(world.getX() - origin.getX(), world.getY() - origin.getY(), world.getZ() - origin.getZ());
    }

    public static String label(int gate) { return LABELS.get(gate); }
    public BlockPos wheel(int gate) { return new BlockPos(x, y, z(gate)); }
    public BlockPos indicator(int gate, Water water) { return slot(gate, water.level(gate)); }
    public BlockPos slot(int gate, int level) { return new BlockPos(x - 1, y - 1 + level, z(gate) + 1); }
    BlockPos mark(int gate, int level) { return new BlockPos(x - 1, y - 1 + level, z(gate) - 1); }
}
