package com.bitsson.gensokyou.ritual.doll;

import java.util.LinkedHashSet;
import java.util.UUID;

/** Transient per-dimension admission. A large request at the head gets a full budget next tick. */
final class DollQueryBudget {
    static final int MAX_FIXED = 64, MAX_SCANS = 8, MAX_CHUNKS = 18, MAX_CELLS = 72_000;
    private final LinkedHashSet<UUID> fixed = new LinkedHashSet<>(), scans = new LinkedHashSet<>();
    private int remainingFixed, remainingScans, remainingChunks, remainingCells;

    void beginTick() {
        remainingFixed = MAX_FIXED;
        remainingScans = MAX_SCANS;
        remainingChunks = MAX_CHUNKS;
        remainingCells = MAX_CELLS;
    }

    boolean acquire(UUID execution, int radius, int chunks) {
        var queue = radius == 0 ? fixed : scans;
        queue.add(execution);
        if (!queue.getFirst().equals(execution)) return false;
        if (radius == 0) {
            if (remainingFixed == 0) return false;
            remainingFixed--;
        } else {
            int cells = DollSensors.candidates(radius);
            if (remainingScans == 0 || chunks > remainingChunks || cells > remainingCells) return false;
            remainingScans--;
            remainingChunks -= chunks;
            remainingCells -= cells;
        }
        queue.removeFirst();
        return true;
    }

    void release(UUID id) { fixed.remove(id); scans.remove(id); }
}
