package com.bitsson.gensokyou.ritual.migration;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;

/** Render-only geometry: no inventory, configuration, ledger state or confirmation authority. */
public final class MigrationPreview {
    public record Cell(BlockPos pos, BlockState state) {}
    public record Classification(List<Cell> pending, List<Cell> conflicts) {}

    private MigrationPreview() {}

    public static CompoundTag encode(BlockPos anchor, Map<BlockPos, BlockState> targets) {
        CompoundTag tag = new CompoundTag();
        Map<BlockState, Integer> indices = new LinkedHashMap<>();
        long[] offsets = new long[targets.size()];
        int[] states = new int[targets.size()];
        int index = 0;
        for (var entry : targets.entrySet()) {
            offsets[index] = entry.getKey().subtract(anchor).asLong();
            states[index++] = indices.computeIfAbsent(entry.getValue(), state -> indices.size());
        }
        ListTag palette = new ListTag();
        indices.keySet().forEach(state -> palette.add(NbtUtils.writeBlockState(state)));
        tag.put("Palette", palette);
        tag.putLongArray("Offsets", offsets);
        tag.putIntArray("States", states);
        return tag;
    }

    public static Map<BlockPos, BlockState> decode(CompoundTag tag) {
        long[] offsets = tag.getLongArray("Offsets");
        int[] indices = tag.getIntArray("States");
        if (offsets.length != indices.length) return Map.of();
        try {
            List<BlockState> palette = new ArrayList<>();
            for (Tag value : tag.getList("Palette", Tag.TAG_COMPOUND)) palette.add(MigrationStructure.readState((CompoundTag) value));
            Map<BlockPos, BlockState> result = new LinkedHashMap<>();
            for (int i = 0; i < offsets.length; i++) {
                if (indices[i] < 0 || indices[i] >= palette.size()
                        || result.put(BlockPos.of(offsets[i]), palette.get(indices[i])) != null) return Map.of();
            }
            return Collections.unmodifiableMap(result);
        } catch (IllegalArgumentException invalid) { return Map.of(); }
    }

    /** Expansion clears every occupied cell, even the same material; the package itself is exempt. */
    public static Classification classify(BlockPos anchor, Map<BlockPos, BlockState> offsets,
                                          Function<BlockPos, BlockState> current, Predicate<BlockPos> loaded) {
        List<Cell> pending = new ArrayList<>();
        List<Cell> conflicts = new ArrayList<>();
        offsets.forEach((offset, desired) -> {
            BlockPos pos = anchor.offset(offset);
            if (offset.equals(BlockPos.ZERO) || !loaded.test(pos)) return;
            Cell cell = new Cell(pos, desired);
            if (!current.apply(pos).isAir()) conflicts.add(cell);
            else if (!desired.isAir()) pending.add(cell);
        });
        return new Classification(List.copyOf(pending), List.copyOf(conflicts));
    }

    /** Relative render bounds include the whole layout, not merely the package's unit cube. */
    public static AABB bounds(Map<BlockPos, BlockState> offsets) {
        int minX = 0, minY = 0, minZ = 0, maxX = 1, maxY = 1, maxZ = 1;
        for (BlockPos offset : offsets.keySet()) {
            minX = Math.min(minX, offset.getX());
            minY = Math.min(minY, offset.getY());
            minZ = Math.min(minZ, offset.getZ());
            maxX = Math.max(maxX, offset.getX() + 1);
            maxY = Math.max(maxY, offset.getY() + 1);
            maxZ = Math.max(maxZ, offset.getZ() + 1);
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }
}
