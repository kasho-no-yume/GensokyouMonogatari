package com.bitsson.gensokyou.ritual.doll;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.PriorityQueue;

/** One complete, server-thread read. No chunk or mutable cursor escapes the query. */
final class DollChestSearch {
    private DollChestSearch() { }

    interface Area {
        boolean inside(BlockPos p);
        boolean readable(BlockPos p);
        Chunk loaded(int x, int z);
    }
    interface Chunk { boolean chest(BlockPos p); }
    record Result(DollValue.Sequence positions, boolean truncated) { }

    static int chunks(BlockPos p, int r) {
        return (((p.getX() + r) >> 4) - ((p.getX() - r) >> 4) + 1)
                * (((p.getZ() + r) >> 4) - ((p.getZ() - r) >> 4) + 1);
    }

    static Result scan(Area area, ResourceLocation dimension, BlockPos center, int r, int limit) {
        if (!area.inside(center)) throw new IllegalArgumentException("target_range");
        Comparator<BlockPos> order = Comparator.comparingDouble((BlockPos p) -> p.distSqr(center))
                .thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ);
        var nearest = new PriorityQueue<>(limit + 1, order.reversed());
        boolean truncated = false;
        int x0 = center.getX(), y0 = center.getY(), z0 = center.getZ();
        var cursor = new BlockPos.MutableBlockPos();
        // Every column belongs to exactly one chunk. Resolve it only on its first in-bounds cell.
        for (int cx = (x0 - r) >> 4; cx <= (x0 + r) >> 4; cx++) {
            for (int cz = (z0 - r) >> 4; cz <= (z0 + r) >> 4; cz++) {
                Chunk chunk = null;
                for (int x = Math.max(x0 - r, cx * 16); x <= Math.min(x0 + r, cx * 16 + 15); x++) {
                    for (int z = Math.max(z0 - r, cz * 16); z <= Math.min(z0 + r, cz * 16 + 15); z++) {
                        int dy2 = r * r - (x - x0) * (x - x0) - (z - z0) * (z - z0);
                        if (dy2 < 0) continue;
                        int dy = (int) Math.sqrt(dy2);
                        for (int y = y0 - dy; y <= y0 + dy; y++) {
                            cursor.set(x, y, z);
                            if (!area.inside(cursor)) continue;
                            if (!area.readable(cursor)) throw new IllegalArgumentException("sensor_denied");
                            if (chunk == null) chunk = area.loaded(cx, cz);
                            if (chunk == null) throw new IllegalArgumentException("sensor_unloaded");
                            if (chunk.chest(cursor)) {
                                nearest.add(cursor.immutable());
                                if (nearest.size() > limit) { nearest.remove(); truncated = true; }
                            }
                        }
                    }
                }
            }
        }
        var values = new ArrayList<DollValue>(nearest.size());
        nearest.stream().sorted(order).forEach(p -> values.add(DollSensors.position(dimension, p)));
        return new Result(new DollValue.Sequence("position", values), truncated);
    }
}
