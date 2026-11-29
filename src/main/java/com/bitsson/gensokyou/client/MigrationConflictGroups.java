package com.bitsson.gensokyou.client;

import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Client-side conflict marks grouped by the packed ritual block that produced them. */
public final class MigrationConflictGroups {
    private final Map<BlockPos, Map<BlockPos, Long>> groups = new HashMap<>();

    public void update(BlockPos source, List<BlockPos> positions, long now, long ttl) {
        if (positions.isEmpty() || ttl <= 0) {
            groups.remove(source);
            return;
        }
        long expires = now + ttl;
        Map<BlockPos, Long> marks = new HashMap<>();
        for (BlockPos pos : positions) marks.put(pos.immutable(), expires);
        groups.put(source.immutable(), marks);
    }

    public void clear(BlockPos source) { groups.remove(source); }

    public Map<BlockPos, Long> active(long now) {
        Map<BlockPos, Long> merged = new HashMap<>();
        groups.values().forEach(marks -> {
            marks.values().removeIf(expires -> expires <= now);
            marks.forEach((pos, expires) -> merged.merge(pos, expires, Math::max));
        });
        groups.values().removeIf(Map::isEmpty);
        return merged;
    }
}
