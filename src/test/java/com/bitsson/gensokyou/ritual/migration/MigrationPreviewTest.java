package com.bitsson.gensokyou.ritual.migration;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class MigrationPreviewTest {
    @Test void paletteRoundTripKeepsExactRelativeStatesAndAirWithoutOtherData() {
        BlockPos anchor = new BlockPos(-31, 74, 200);
        Map<BlockPos, BlockState> targets = new LinkedHashMap<>();
        targets.put(anchor, Blocks.STONE.defaultBlockState());
        targets.put(anchor.offset(-7, -3, 11), Blocks.STONE.defaultBlockState());
        targets.put(anchor.above(), Blocks.AIR.defaultBlockState());
        targets.put(anchor.east(), Blocks.OAK_STAIRS.defaultBlockState());
        CompoundTag encoded = MigrationPreview.encode(anchor, targets);
        assertEquals(Set.of("Palette", "Offsets", "States"), encoded.getAllKeys());
        assertEquals(3, encoded.getList("Palette", Tag.TAG_COMPOUND).size(), "repeated states share one palette entry");
        Map<BlockPos, BlockState> decoded = MigrationPreview.decode(encoded);
        targets.forEach((pos, state) -> assertEquals(state, decoded.get(pos.subtract(anchor))));
        assertEquals(targets.size(), decoded.size());
        assertThrows(UnsupportedOperationException.class, () -> decoded.put(BlockPos.ZERO, Blocks.DIRT.defaultBlockState()));
    }

    @Test void classificationTracksSameMaterialAndAirObstaclesWithoutTreatingThePackageAsOne() {
        BlockPos anchor = new BlockPos(8, 60, -4);
        Map<BlockPos, BlockState> offsets = Map.of(
                BlockPos.ZERO, Blocks.STONE.defaultBlockState(),
                new BlockPos(1, 0, 0), Blocks.STONE.defaultBlockState(),
                new BlockPos(0, 1, 0), Blocks.AIR.defaultBlockState(),
                new BlockPos(0, 0, 1), Blocks.OAK_STAIRS.defaultBlockState());
        Map<BlockPos, BlockState> world = new HashMap<>();
        world.put(anchor, Blocks.CHEST.defaultBlockState());
        world.put(anchor.east(), Blocks.STONE.defaultBlockState());
        world.put(anchor.above(), Blocks.DIRT.defaultBlockState());
        var first = MigrationPreview.classify(anchor, offsets, pos -> world.getOrDefault(pos, Blocks.AIR.defaultBlockState()), pos -> true);
        assertEquals(Set.of(anchor.east(), anchor.above()), positions(first.conflicts()));
        assertEquals(Set.of(anchor.south()), positions(first.pending()));
        world.remove(anchor.east());
        world.remove(anchor.above());
        world.put(anchor.south(), Blocks.DIRT.defaultBlockState());
        var second = MigrationPreview.classify(anchor, offsets, pos -> world.getOrDefault(pos, Blocks.AIR.defaultBlockState()), pos -> true);
        assertEquals(Set.of(anchor.south()), positions(second.conflicts()));
        assertEquals(Set.of(anchor.east()), positions(second.pending()));
        var unloaded = MigrationPreview.classify(anchor, offsets, pos -> { throw new AssertionError("unloaded cell must not be queried"); }, pos -> false);
        assertTrue(unloaded.pending().isEmpty() && unloaded.conflicts().isEmpty());
    }

    @Test void malformedGeometryIsRejectedAsAWhole() {
        CompoundTag valid = MigrationPreview.encode(BlockPos.ZERO, Map.of(BlockPos.ZERO, Blocks.STONE.defaultBlockState()));
        var mismatched = valid.copy();
        mismatched.putIntArray("States", new int[0]);
        assertTrue(MigrationPreview.decode(mismatched).isEmpty());
        var invalidIndex = valid.copy();
        invalidIndex.putIntArray("States", new int[]{99});
        assertTrue(MigrationPreview.decode(invalidIndex).isEmpty());
        var duplicate = valid.copy();
        duplicate.putLongArray("Offsets", new long[]{0, 0});
        duplicate.putIntArray("States", new int[]{0, 0});
        assertTrue(MigrationPreview.decode(duplicate).isEmpty());
        var unknown = valid.copy();
        unknown.getList("Palette", Tag.TAG_COMPOUND).getCompound(0).putString("Name", "missing:preview_block");
        assertTrue(MigrationPreview.decode(unknown).isEmpty());
    }

    @Test void renderBoundsIncludeTheFullLayoutAndAnchor() {
        assertEquals(new AABB(-20, -5, -7, 31, 17, 10), MigrationPreview.bounds(Map.of(
                new BlockPos(-20, -5, -7), Blocks.STONE.defaultBlockState(),
                new BlockPos(30, 16, 9), Blocks.AIR.defaultBlockState())));
        assertEquals(new AABB(0, 0, 0, 1, 1, 1), MigrationPreview.bounds(Map.of()));
    }

    private static Set<BlockPos> positions(List<MigrationPreview.Cell> cells) {
        Set<BlockPos> result = new HashSet<>();
        cells.forEach(cell -> result.add(cell.pos()));
        return result;
    }
}
