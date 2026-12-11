package com.bitsson.gensokyou.ritual.migration;

import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;

/** Exact versioned model geometry for packing, preview and transactional expansion. */
public final class MigrationStructure {
    private MigrationStructure() {}

    public static Optional<RitualMatch> matchLoaded(Level world, BlockPos anchor) {
        if (!world.hasChunkAt(anchor)) throw new IllegalArgumentException("unloaded");
        var layout = ModelRitualLayout.at(world.getBlockState(anchor));
        if (layout == null) return Optional.empty();
        if (!layout.chunksLoaded(world, anchor)) throw new IllegalArgumentException("unloaded");
        return Optional.ofNullable(ModelRitualAssembly.match(world, anchor));
    }

    public static CompoundTag capture(Level world, RitualMatch match) {
        var current = matchLoaded(world, match.anchorPos()).orElseThrow(() -> new IllegalArgumentException("structure_changed"));
        if (!current.equals(match)) throw new IllegalArgumentException("structure_changed");
        return ModelRitualLayout.forMatch(match).structure();
    }

    public static Map<BlockPos, BlockState> resolve(CompoundTag data, BlockPos anchor) {
        return ModelRitualLayout.fromStructure(data).targets(anchor);
    }

    public static BlockState readState(CompoundTag tag) {
        // Reject removed blocks/properties instead of silently accepting NbtUtils' air/default fallback.
        BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag);
        // Published packages predate horizontal facing. Only this additive default may be absent.
        if (!tag.getCompound("Properties").contains("facing")
                && (com.bitsson.gensokyou.block.ModelRitualAssembly.isPart(state)
                    || BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(com.bitsson.gensokyou.Gensokyou.id("packed_ritual")))
                && state.hasProperty(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.FACING)) {
            tag = tag.copy();
            tag.getCompound("Properties").putString("facing", "north");
        }
        if (!NbtUtils.writeBlockState(state).equals(tag)) throw new IllegalArgumentException("template_changed");
        return state;
    }

}
