package com.bitsson.gensokyou.worldgen.forest;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;
import java.util.BitSet;

import static com.bitsson.gensokyou.worldgen.forest.ForestSiteManifest.INVERSE_RAIN_BOUNDS;

/** Derived once from the complete drawing, including carved air. No world reads on generation workers. */
final class InverseRainTerrain {
    private static final int PAD = Math.max(ForestSitePlan.APRON, ForestSitePlan.VEGETATION_MARGIN);
    private static final int WIDTH = INVERSE_RAIN_BOUNDS.sizeX() + 2 * PAD;
    private static final int AREA = WIDTH * (INVERSE_RAIN_BOUNDS.sizeZ() + 2 * PAD);
    private static final int LOW_BRANCH = 6;
    private final byte[] bottom = new byte[AREA];
    private final byte[] clearance = new byte[AREA];
    private final byte[] grade = new byte[AREA];
    private final BitSet water = new BitSet();

    InverseRainTerrain() {
        Arrays.fill(bottom, Byte.MAX_VALUE);
        Arrays.fill(clearance, Byte.MAX_VALUE);
        Arrays.fill(grade, Byte.MAX_VALUE);
    }

    private static int column(int x, int z) {
        return (z - INVERSE_RAIN_BOUNDS.minZ() + PAD) * WIDTH + x - INVERSE_RAIN_BOUNDS.minX() + PAD;
    }

    void include(int x, int y, int z, BlockState state) {
        int i = column(x, z);
        bottom[i] = (byte) Math.min(bottom[i], y);
        if (state.is(Blocks.WATER)) {
            if (!state.getFluidState().isSource()) throw new IllegalArgumentException("Flowing water in inverse rain");
            water.set(InverseRainStructure.index(x, y, z));
        }
    }

    void finish() {
        if (water.cardinality() != 616) throw new IllegalArgumentException("Incomplete inverse rain pools");
        for (int i = 0; i < AREA; i++) {
            if (bottom[i] == Byte.MAX_VALUE) continue;
            // High overhangs reserve air but leave the natural slope and gathering surface beneath them.
            for (int dx = -PAD; dx <= PAD; dx++) for (int dz = -PAD; dz <= PAD; dz++) {
                int j = i + dz * WIDTH + dx;
                clearance[j] = (byte) Math.min(clearance[j], Math.max(Math.abs(dx), Math.abs(dz)));
                if (bottom[i] <= LOW_BRANCH) grade[j] = (byte) Math.min(grade[j], dx * dx + dz * dz);
            }
        }
    }

    double distance(int x, int z) { return Math.sqrt(grade[column(x, z)]); }
    boolean reserves(int x, int z, int margin) { return margin > PAD || clearance[column(x, z)] <= margin; }
    boolean protects(int x, int y, int z) {
        int low = bottom[column(x, z)];
        return low <= LOW_BRANCH || y >= low;
    }
    boolean pool(int x, int y, int z) { return water.get(InverseRainStructure.index(x, y, z)); }
}
