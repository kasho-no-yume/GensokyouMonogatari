package com.bitsson.gensokyou.ritual.behavior;

import com.bitsson.gensokyou.ritual.RitualScaling;

/** Economic scaling for the 3-5 tier doll workshop. */
public final class DollOrchestrationScaling {
    public static final int MIN_TIER = 3;
    public static final int MAX_TIER = 5;
    // Prototype-only baselines. Promote to SERVER config only after explicit user approval.
    static final long PROTOTYPE_BASE_CAPACITY = 1_000_000L;
    static final long PROTOTYPE_CAPACITY_MULTIPLIER = 4L;
    static final long PROTOTYPE_BASE_IN_RATE_PER_SECOND = 100_000L;
    static final long PROTOTYPE_IN_RATE_MULTIPLIER = 4L;

    private DollOrchestrationScaling() {
    }

    public static long capacity(int tier) {
        return capacity(tier, PROTOTYPE_BASE_CAPACITY, PROTOTYPE_CAPACITY_MULTIPLIER);
    }

    static long capacity(int tier, long base, long multiplier) {
        return RitualScaling.scale(Math.max(1L, base), multiplier, tierOffset(tier));
    }

    public static long inRatePerSecond(int tier) {
        return inRatePerSecond(tier, PROTOTYPE_BASE_IN_RATE_PER_SECOND,
                PROTOTYPE_IN_RATE_MULTIPLIER);
    }

    static long inRatePerSecond(int tier, long base, long multiplier) {
        return RitualScaling.scale(Math.max(0L, base), multiplier, tierOffset(tier));
    }

    private static int tierOffset(int tier) {
        return Math.max(0, Math.min(MAX_TIER, tier) - MIN_TIER);
    }
}
