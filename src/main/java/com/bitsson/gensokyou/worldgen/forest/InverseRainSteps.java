package com.bitsson.gensokyou.worldgen.forest;

import com.bitsson.gensokyou.registry.MechanismBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.LinkedHashMap;
import java.util.Map;

/** Two shelves grown out of the inward edges of rooms.UPPER. All offsets are air in the frozen template. */
public final class InverseRainSteps {
    public record Cell(Direction rise, boolean gill, int tint) {
        public DeferredBlock<? extends Block> block() {
            return rise != null ? MechanismBlocks.STEPS : gill ? MechanismBlocks.GILL : MechanismBlocks.CAP;
        }

        public BlockState state() {
            var state = block().get().defaultBlockState();
            return rise == null ? state : state.setValue(StairBlock.FACING, rise);
        }
    }

    public static final Map<BlockPos, Cell> CELLS = shelves();

    private InverseRainSteps() {}

    private static Map<BlockPos, Cell> shelves() {
        var cells = new LinkedHashMap<BlockPos, Cell>();
        // From the first rest, follow the west rim of the shaft, then join the south mushroom.
        for (int z = -8; z <= 5; z++) {
            int y = 38 + (z + 8) / 2;
            for (int x = -5; x <= -4; x++) tread(cells, x, y, z, z % 2 == 0 ? Direction.SOUTH : null);
            if (z == -7 || z == -3 || z == 1) tread(cells, -3, y, z, null);
            if (z == -5 || z == -1 || z == 3) tread(cells, -6, y, z, null);
        }
        for (int z = 4; z <= 5; z++) for (int x = -3; x <= 1; x++)
            tread(cells, x, 45 + (x + 3) / 2, z, x % 2 != 0 ? Direction.EAST : null);
        for (int x = 0; x <= 1; x++) tread(cells, x, 47, 6, null);

        // From the second rest, pass under the flower and curl up beside its west lip.
        for (int x = 10; x >= 5; x--) {
            int north = x >= 8 ? -1 : x == 7 ? -2 : -3;
            for (int z = north; z <= (x == 5 ? -1 : 0); z++)
                tread(cells, x, 52 + (11 - x) / 2, z, x % 2 != 0 ? Direction.WEST : null);
        }
        for (int x = 3; x <= 4; x++) {
            for (int z = -4; z <= -3; z++) tread(cells, x, 56, z, x == 4 ? Direction.WEST : null);
            for (int z = -2; z <= 3; z++) tread(cells, x, 59 + z, z, Direction.SOUTH);
            tread(cells, x, 62, 4, null);
        }
        return Map.copyOf(cells);
    }

    private static void tread(Map<BlockPos, Cell> cells, int x, int y, int z, Direction rise) {
        var pos = new BlockPos(x, y, z);
        boolean warm = y >= 52;
        int cap = warm ? 0xFFFFAF61 : 0xFF44C4CD;
        int rim = warm ? 0xFFFFDB87 : 0xFF90EDDB;
        cells.put(pos, new Cell(rise, false, (x + z) % 3 == 0 ? rim : cap));
        // A continuous underside connects each ascending pair. Scattered bright gills light the way up.
        boolean light = (x + 2 * z) % 5 == 0;
        cells.put(pos.below(), new Cell(null, light, light ? rim : warm ? 0xFFC87555 : 0xFF397B96));
    }
}
