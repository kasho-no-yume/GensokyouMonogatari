package com.bitsson.gensokyou.block;

import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.ritual.model.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;

/** The published unversioned T1 prototype only. Never guess ownership for another model. */
public final class ChinkonPrototypeCompatibility {
    private static final ResourceLocation ANCHOR = ResourceLocation.parse("gensokyou:chinkon_monument");
    public static boolean isPedestalOffset(BlockPos offset) {
        return offset.getY() == 1 && Math.abs(offset.getX()) == 1 && Math.abs(offset.getZ()) == 1;
    }
    static ModelRitualAssembly.Link unboundLink(BlockGetter world, BlockPos pos, ModelRitualRegistry registry) {
        BlockState state = world.getBlockState(pos);
        if (!state.is(ModBlocks.CHINKON_MONUMENT_PART.get()) && !state.is(ModBlocks.CHINKON_MONUMENT_TRAY.get())
                && !state.is(ModBlocks.CHINKON_MONUMENT_PEDESTAL.get())) return null;
        var old = registry.at(ANCHOR, 1);
        if (old == null) return null;
        ModelRitualAssembly.Link found = null;
        for (BlockPos offset : old.cells().keySet()) {
            BlockPos anchor = pos.subtract(offset);
            if ((!(world instanceof Level level) || level.hasChunkAt(anchor)) && registry.at(world.getBlockState(anchor)) == old) {
                if (found != null) return null;
                found = new ModelRitualAssembly.Link(old, offset);
            }
        }
        return found;
    }
    static boolean acceptsOldTray(ModelRitualLayout layout, BlockState actual, BlockState expected) {
        return layout.id().equals(ANCHOR) && expected.is(ModBlocks.CHINKON_MONUMENT_TRAY.get())
                && actual.is(ModBlocks.CHINKON_MONUMENT_PART.get());
    }
    /** Preflight all cells before any write; retain the original core/pedestal BEs and inventories. */
    public static void upgradePrototype(ServerLevel world, BlockPos anchor) {
        BlockState state = world.getBlockState(anchor);
        if (!state.is(ModBlocks.CHINKON_MONUMENT.get()) || state.getValue(RitualCoreBlock.TIER) != 0) return;
        var layout = ModelRituals.registry().at(ANCHOR, 1);
        Set<BlockPos> old = new HashSet<>(ChinkonGeometry.cells());
        for (BlockPos offset : old) {
            BlockPos pos = anchor.offset(offset);
            if (!world.hasChunkAt(pos)) return;
            BlockState current = world.getBlockState(pos);
            if (offset.equals(BlockPos.ZERO)) continue;
            if (isPedestalOffset(offset)) {
                if (!current.is(ModBlocks.CHINKON_MONUMENT_PEDESTAL.get())) return;
            } else if (!current.is(ModBlocks.CHINKON_MONUMENT_PART.get())) return;
        }
        for (BlockPos offset : layout.cells().keySet()) {
            BlockPos pos = anchor.offset(offset);
            if (!world.hasChunkAt(pos) || !old.contains(offset) && !world.getBlockState(pos).isAir()) return;
        }
        var targets = layout.targets(anchor);
        for (BlockPos offset : layout.cells().keySet()) if (!old.contains(offset))
            world.setBlock(anchor.offset(offset), targets.get(anchor.offset(offset)), 2 | 16 | 32);
        ModelRitualAssembly.bind(world, anchor, layout);
        world.setBlock(anchor, state.setValue(RitualCoreBlock.TIER, 1), 2 | 16 | 32);
    }
    private ChinkonPrototypeCompatibility() {}
}
