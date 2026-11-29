package com.bitsson.gensokyou.worldgen.forest.dungeon;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Per-tree ledger. A shared puzzle unlocks personal, once-only rewards. */
public final class TreeDungeonProgress {
    final Set<UUID> trialComplete = new HashSet<>();
    final Set<UUID> mainClaims = new HashSet<>();
    final Set<UUID> recordClaims = new HashSet<>();
    final UUID[] guards = new UUID[TreeDungeonLayout.GUARD_COUNT];
    int defeated;
    boolean puzzleSolved;

    public boolean completeTrial(UUID player) { return trialComplete.add(player); }
    public boolean completedTrial(UUID player) { return trialComplete.contains(player); }
    public boolean claimedMain(UUID player) { return mainClaims.contains(player); }
    public boolean claimedRecord(UUID player) { return recordClaims.contains(player); }
    /** First pair whose seal is lit, or -1 when the shared combat route is clear. */
    public int nextGuardFloor() {
        for (int floor = 0; floor < guards.length / 2; floor++)
            if (((defeated >> (floor * 2)) & 3) != 3) return floor;
        return -1;
    }
    public boolean claimMain(UUID player, boolean peaceful) {
        return puzzleSolved && completedTrial(player) && (peaceful || nextGuardFloor() < 0) && mainClaims.add(player);
    }
    public boolean claimRecord(UUID player) { return puzzleSolved && recordClaims.add(player); }
    public boolean puzzleSolved() { return puzzleSolved; }

    public boolean trySolve(int low, int middle, int high) {
        if (puzzleSolved || low != 2 || middle != 3 || high != 1) return false;
        puzzleSolved = true;
        return true;
    }

    public boolean canSpawn(int slot) {
        return guards[slot] == null && (defeated & (1 << slot)) == 0;
    }
}
