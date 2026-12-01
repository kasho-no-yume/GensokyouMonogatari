package com.bitsson.gensokyou.ritual.model;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.Set;

/** Decode the published T5 v1 tree's ground-plane AABB spill without changing saved layout identity. */
final class ZaohuaLayoutCompatibility {
    private static final ResourceLocation LAYOUT = ResourceLocation.parse("gensokyou:zaohua_orrery_t5");
    private static final String FINGERPRINT = "516fe472a166fb992b1dc15a3655f36544e06debd1772fbf90561ebc71af32fc";

    static void correctClearance(ResourceLocation id, int version, String fingerprint, Set<BlockPos> clearance) {
        // Match the exact shipped data, not all ground-based models or future/custom T5 layouts.
        if (version != 1 || !LAYOUT.equals(id) || !FINGERPRINT.equals(fingerprint)) return;
        // The decorative trunk dips 0.02965 blocks below the floor. Its whole AABB was
        // rounded down into this rectangle; no real proxy or offering occupies these cells.
        for (int x = 4; x <= 8; x++) for (int z = 3; z <= 7; z++) clearance.remove(new BlockPos(x, -1, z));
    }

    private ZaohuaLayoutCompatibility() {}
}
