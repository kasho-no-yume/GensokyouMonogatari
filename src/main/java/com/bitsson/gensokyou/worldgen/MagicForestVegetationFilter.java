package com.bitsson.gensokyou.worldgen;

import com.bitsson.gensokyou.Gensokyou;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementFilter;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;

/** Gates shared vegetation only inside the magic forest; other biomes retain their old density. */
public final class MagicForestVegetationFilter extends PlacementFilter {
    public static final MapCodec<MagicForestVegetationFilter> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("layer").forGetter(filter -> filter.layer),
            Codec.BOOL.optionalFieldOf("thicket_only", false).forGetter(filter -> filter.thicketOnly)
    ).apply(instance, MagicForestVegetationFilter::new));
    public static final PlacementModifierType<MagicForestVegetationFilter> TYPE = () -> CODEC;

    private final String layer;
    private final boolean thicketOnly;

    private MagicForestVegetationFilter(String layer, boolean thicketOnly) {
        if (!layer.equals("canopy") && !layer.equals("understory") && !layer.equals("ground")) {
            throw new IllegalArgumentException("Unknown magic forest vegetation layer: " + layer);
        }
        this.layer = layer;
        this.thicketOnly = thicketOnly;
    }

    @Override
    protected boolean shouldPlace(PlacementContext context, RandomSource random, BlockPos pos) {
        if (!context.getLevel().getBiome(pos).unwrapKey()
                .map(key -> key.location().equals(Gensokyou.id("magic_forest"))).orElse(false)) {
            return !thicketOnly;
        }
        var sample = MagicForestMicrozones.sample(context.getLevel().getSeed(), pos.getX(), pos.getZ());
        if (thicketOnly && sample.kind() != MagicForestMicrozones.Kind.THICKET) return false;
        double chance = thicketOnly ? sample.strength() : sample.vegetationChance(layer);
        return chance >= 1 || (chance > 0 && random.nextDouble() < chance);
    }

    @Override
    public PlacementModifierType<?> type() {
        return TYPE;
    }
}
