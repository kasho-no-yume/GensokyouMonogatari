package com.bitsson.gensokyou.worldgen;

import com.bitsson.gensokyou.worldgen.bamboo.BambooSites;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementFilter;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;

/** Leaves room for landmark footprints, crown overhangs, and the Hakurei pilgrimage approach road. */
public final class LandmarkClearanceFilter extends PlacementFilter {
    private static final GensokyoLayout.Region[] REGIONS = GensokyoLayout.Region.values();
    public static final MapCodec<LandmarkClearanceFilter> CODEC = Codec.BOOL.optionalFieldOf("folded_bamboo_only", false)
            .xmap(LandmarkClearanceFilter::new, filter -> filter.foldedBambooOnly);
    public static final PlacementModifierType<LandmarkClearanceFilter> TYPE = () -> CODEC;
    private final boolean foldedBambooOnly;

    public LandmarkClearanceFilter() {
        this(false);
    }

    private LandmarkClearanceFilter(boolean foldedBambooOnly) {
        this.foldedBambooOnly = foldedBambooOnly;
    }

    @Override
    protected boolean shouldPlace(PlacementContext context, RandomSource random, BlockPos pos) {
        int x = pos.getX();
        int z = pos.getZ();
        if (foldedBambooOnly) {
            var source = context.getLevel().getLevel().getChunkSource();
            if (!(source.getGenerator().getBiomeSource() instanceof GensokyoBiomeSource)
                    || !GensokyoLayoutDensity.layoutOf(source.randomState().sampler().continentalness()).foldedBamboo()) return true;
        }
        if (GensokyoLayout.inScarletCourt(x, z, 8) || GensokyoLayout.inEientei(x, z, 8)) return false;
        if (com.bitsson.gensokyou.worldgen.forest.ForestSites.reservesColumn(context.getLevel().getLevel(), x, z,
                com.bitsson.gensokyou.worldgen.forest.ForestSitePlan.VEGETATION_MARGIN)) return false;
        // Keep finished living surfaces clear; grass pockets may still carry shrubs and soil patches.
        if(context.getBlockState(pos.below()).is(com.bitsson.gensokyou.registry.LandmarkBlocks.PACKED_EARTH.get())) return false;
        // Keep the full grand Hakurei Shrine bounding box (3022..3116, 93..163) + 10-block buffer clear of wild trees.
        if (x >= 3012 && x <= 3126 && z >= 83 && z <= 173) {
            return false;
        }
        // Keep the three Hakurei outer-grounds footprints plus a five-block buffer clear.
        if (x >= 2971 && x <= 3026 && z >= 91 && z <= 160) {
            return false;
        }
        if (x >= 3035 && x <= 3116 && z >= 57 && z <= 97) {
            return false;
        }
        if (x >= 3113 && x <= 3170 && z >= 95 && z <= 196) {
            return false;
        }
        // Keep the Hakurei-to-Human-Village pilgrimage road clear of blocking tree trunks.
        if (!foldedBambooOnly && x >= GensokyoLayout.HAKUREI_ROAD_END_X && x <= GensokyoLayout.HAKUREI_ROAD_START_X) {
            long seed = context.getLevel().getSeed();
            GensokyoLayout layout = new GensokyoLayout(seed);
            if (layout.hakureiRoadDistance(x, z) <= 6.5) {
                return false;
            }
        }
        for (var region : REGIONS) {
            if (region == GensokyoLayout.Region.HAKUREI || region == GensokyoLayout.Region.MAGIC_FOREST) {
                continue;
            }
            long dx = (long) x - region.landmarkX();
            long dz = (long) z - region.landmarkZ();
            long radius = switch (region) {
                case HUMAN_VILLAGE -> 215L;
                case BAMBOO -> BambooSites.CLEARANCE;
                default -> 80L;
            };
            if (dx * dx + dz * dz <= radius * radius) return false;
        }
        return true;
    }

    @Override
    public PlacementModifierType<?> type() {
        return TYPE;
    }
}
