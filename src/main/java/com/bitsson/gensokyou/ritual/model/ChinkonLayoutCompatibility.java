package com.bitsson.gensokyou.ritual.model;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import java.util.Set;

/** Exact published v1 Chinkon defaults only. Never apply these to an unknown definition. */
final class ChinkonLayoutCompatibility {
    static final ResourceLocation DEFINITION = ResourceLocation.parse("gensokyou:chinkon_monument");
    static boolean supports(ResourceLocation id, ResourceLocation pattern, int level, int version) {
        return version == 1 && level >= 1 && level <= 5
                && pattern.toString().equals("gensokyou:chinkon_hanshou_circle")
                && id.toString().equals("gensokyou:chinkon_monument" + (level == 1 ? "" : "_t" + level));
    }
    static AABB bounds(int level, Set<BlockPos> cells, Set<BlockPos> clearance) {
        var extent = new java.util.HashSet<>(cells); extent.addAll(clearance);
        double[] radii = {0, 1.6, 2.9, 4.4, 5.8, 7.6}, heights = {0, 4.7, 7.7, 12.7, 18.8, 29.0};
        return new AABB(Math.min(extent.stream().mapToInt(BlockPos::getX).min().orElse(0), .5 - radii[level]),
                Math.min(0, cells.stream().mapToInt(BlockPos::getY).min().orElse(0)),
                Math.min(extent.stream().mapToInt(BlockPos::getZ).min().orElse(0), .5 - radii[level]),
                Math.max(extent.stream().mapToInt(BlockPos::getX).max().orElse(0) + 1, .5 + radii[level]),
                Math.max(heights[level], cells.stream().mapToInt(BlockPos::getY).max().orElse(0) + 1),
                Math.max(extent.stream().mapToInt(BlockPos::getZ).max().orElse(0) + 1, .5 + radii[level]));
    }
    static ModelRitualLayout missingOwnership(ModelRitualRegistry registry, int tier, int version) {
        var layout = registry.at(DEFINITION, tier);
        return layout != null && layout.version() == version ? layout : null;
    }
    static int anchorTier(ResourceLocation block, int tier) { return block.equals(DEFINITION) && tier == 0 ? 1 : tier; }
    private ChinkonLayoutCompatibility() {}
}
