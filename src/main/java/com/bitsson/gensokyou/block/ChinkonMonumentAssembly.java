package com.bitsson.gensokyou.block;

import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.*;

import java.util.*;

/** Shared sparse-assembly access. A part's persisted offset identifies exactly one owner. */
public final class ChinkonMonumentAssembly {
    public record Link(ModelRitualLayout layout, BlockPos offset) {
        public BlockPos anchor(BlockPos pos) { return pos.subtract(offset); }
    }
    private ChinkonMonumentAssembly() {}

    public static boolean isPart(BlockState state) {
        return state.is(ModBlocks.CHINKON_MONUMENT.get()) || state.is(ModBlocks.KAGUTSUCHI_HEARTH.get()) || state.is(ModBlocks.CHINKON_MONUMENT_PART.get()) || state.is(ModBlocks.CHINKON_MONUMENT_TRAY.get())
                || state.is(ModBlocks.CHINKON_MONUMENT_PEDESTAL.get()) || state.is(ModBlocks.KAGUTSUCHI_HEARTH_PART.get())
                || state.is(ModBlocks.KAGUTSUCHI_HEARTH_TRAY.get()) || state.is(ModBlocks.KAGUTSUCHI_HEARTH_PEDESTAL.get());
    }
    private static boolean loaded(BlockGetter world, BlockPos pos) { return !(world instanceof Level level) || level.hasChunkAt(pos); }
    public static Link link(BlockGetter world, BlockPos pos) {
        if (!loaded(world, pos) || !isPart(world.getBlockState(pos))) return null;
        ModelRitualLayout anchorLayout = ModelRitualLayout.at(world.getBlockState(pos));
        if (anchorLayout != null) return new Link(anchorLayout, BlockPos.ZERO);
        BlockEntity be = world.getBlockEntity(pos);
        if (be instanceof ModelRitualPartBlockEntity part && part.offset() != null && part.layout() != null)
            return validLink(part.layout(), part.offset());
        if (be instanceof RitualPedestalBlockEntity pedestal && pedestal.modelOffset() != null && pedestal.modelLayout() != null)
            return validLink(pedestal.modelLayout(), pedestal.modelOffset());
        // Compatibility for the T1 interaction prototype only. Reject ambiguous old ownership.
        if (be instanceof ModelRitualPartBlockEntity part && part.offset() != null
                || be instanceof RitualPedestalBlockEntity pedestal && pedestal.modelOffset() != null) return null;
        BlockState unbound = world.getBlockState(pos);
        if (!unbound.is(ModBlocks.CHINKON_MONUMENT_PART.get()) && !unbound.is(ModBlocks.CHINKON_MONUMENT_TRAY.get())
                && !unbound.is(ModBlocks.CHINKON_MONUMENT_PEDESTAL.get())) return null;
        Link found = null;
        var old = ModelRitualLayout.chinkon(1);
        for (BlockPos offset : old.cells().keySet()) {
            BlockPos anchor = pos.subtract(offset);
            if (loaded(world, anchor) && ModelRitualLayout.at(world.getBlockState(anchor)) == old) {
                if (found != null) return null;
                found = new Link(old, offset);
            }
        }
        return found;
    }
    private static Link validLink(ModelRitualLayout layout, BlockPos offset) {
        return layout.cells().containsKey(offset) ? new Link(layout, offset) : null;
    }
    public static BlockPos offsetAt(BlockGetter world, BlockPos pos) { Link link = link(world, pos); return link == null ? null : link.offset(); }
    public static VoxelShape shape(BlockGetter world, BlockPos pos) {
        Link link = link(world, pos);
        return link == null ? Shapes.empty() : link.layout().cells().get(link.offset()).shape();
    }
    public static VoxelShape collisionShape(BlockGetter world, BlockPos pos) {
        Link link = link(world, pos);
        return link == null ? Shapes.empty() : link.layout().cells().get(link.offset()).collisionShape();
    }
    public static int offeringSlot(BlockGetter world, BlockPos pos) {
        Link link = link(world, pos);
        return link == null ? -1 : link.layout().cells().get(link.offset()).slot();
    }
    public static BlockPos pedestalAt(BlockGetter world, BlockPos pos) {
        Link link = link(world, pos);
        if (link == null) return null;
        int slot = link.layout().cells().get(link.offset()).slot();
        return slot < 0 ? null : link.anchor(pos).offset(link.layout().slot(slot).cell());
    }
    public static RitualCoreBlockEntity core(BlockGetter world, BlockPos pos) {
        Link link = link(world, pos);
        if (link == null || !loaded(world, link.anchor(pos))) return null;
        BlockPos anchor = link.anchor(pos);
        if (ModelRitualLayout.at(world.getBlockState(anchor)) != link.layout()) return null;
        return world.getBlockEntity(anchor) instanceof RitualCoreBlockEntity core && !core.isRemoved() && !core.migrationBlocked() ? core : null;
    }
    public static boolean withinReach(Player player, BlockPos anchor) {
        if (!player.level().hasChunkAt(anchor)) return false;
        var layout = ModelRitualLayout.at(player.level().getBlockState(anchor));
        if (layout == null) return player.distanceToSqr(anchor.getCenter()) <= 64;
        var bounds = layout.bounds().move(anchor.getX(), anchor.getY(), anchor.getZ());
        double x = Math.clamp(player.getX(), bounds.minX, bounds.maxX), y = Math.clamp(player.getY(), bounds.minY, bounds.maxY), z = Math.clamp(player.getZ(), bounds.minZ, bounds.maxZ);
        return player.distanceToSqr(x, y, z) <= 64;
    }
    public static void bind(Level world, BlockPos anchor, ModelRitualLayout layout) {
        for (var offset : layout.cells().keySet()) {
            BlockPos pos = anchor.offset(offset);
            if (offset.equals(BlockPos.ZERO)) continue;
            if (world.getBlockEntity(pos) instanceof RitualPedestalBlockEntity pedestal) pedestal.bindModel(layout, anchor);
            else {
                if (!(world.getBlockEntity(pos) instanceof ModelRitualPartBlockEntity)) world.setBlockEntity(new ModelRitualPartBlockEntity(pos, world.getBlockState(pos)));
                ((ModelRitualPartBlockEntity) world.getBlockEntity(pos)).bind(layout, anchor);
            }
            world.invalidateCapabilities(pos);
        }
    }
    public static RitualMatch match(Level world, BlockPos anchor) {
        ModelRitualLayout layout = ModelRitualLayout.at(world.getBlockState(anchor));
        if (layout == null) return null;
        List<BlockPos> ordinary = new ArrayList<>(), pedestals = new ArrayList<>();
        for (var entry : layout.targets(anchor).entrySet()) {
            BlockPos pos = entry.getKey();
            if (entry.getValue().isAir()) continue; // Placement clearance is not an entity or a lifecycle dependency.
            if (!world.hasChunkAt(pos)) return null;
            if (world.getBlockState(pos).getBlock() != entry.getValue().getBlock()
                    && !(layout == ModelRitualLayout.chinkon(1) && entry.getValue().is(ModBlocks.CHINKON_MONUMENT_TRAY.get()) && world.getBlockState(pos).is(ModBlocks.CHINKON_MONUMENT_PART.get()))) return null;
            Link link = link(world, pos);
            if (link == null || link.layout() != layout || !link.anchor(pos).equals(anchor)) return null;
            if (world.getBlockEntity(pos) instanceof RitualPedestalBlockEntity) pedestals.add(pos);
            else ordinary.add(pos);
        }
        Map<Character, List<BlockPos>> keyed = new HashMap<>();
        keyed.put('C', List.of(anchor.immutable()));
        keyed.put('P', layout.slotOrder().stream().map(id -> anchor.offset(layout.slot(id).cell())).toList());
        ordinary.remove(anchor); keyed.put('M', List.copyOf(ordinary));
        return new RitualMatch(layout.pattern(), layout.level(), anchor.immutable(), Map.copyOf(keyed), layout.level(), "model", layout.version());
    }

    /** One-time upgrade of the old, unversioned T1 sample. Existing core and pedestal inventories stay in place. */
    public static void upgradePrototype(net.minecraft.server.level.ServerLevel world, BlockPos anchor) {
        BlockState state = world.getBlockState(anchor);
        if (!state.is(ModBlocks.CHINKON_MONUMENT.get()) || state.getValue(RitualCoreBlock.TIER) != 0) return;
        var layout = ModelRitualLayout.chinkon(1);
        Set<BlockPos> old = new HashSet<>(ChinkonGeometry.cells());
        for (BlockPos offset : old) {
            BlockPos pos = anchor.offset(offset);
            if (!world.hasChunkAt(pos)) return;
            BlockState current = world.getBlockState(pos);
            if (offset.equals(BlockPos.ZERO)) continue;
            if (ChinkonMonumentPartBlock.isPedestalOffset(offset)) {
                if (!current.is(ModBlocks.CHINKON_MONUMENT_PEDESTAL.get())) return;
            } else if (!current.is(ModBlocks.CHINKON_MONUMENT_PART.get())) return;
        }
        for (BlockPos offset : layout.cells().keySet()) {
            BlockPos pos = anchor.offset(offset);
            if (!world.hasChunkAt(pos) || !old.contains(offset) && !world.getBlockState(pos).isAir()) return;
        }
        // The new sparse idle envelope adds only empty, prechecked cells; never replace a player's obstacle.
        var targets = layout.targets(anchor);
        for (BlockPos offset : layout.cells().keySet()) if (!old.contains(offset)) world.setBlock(anchor.offset(offset), targets.get(anchor.offset(offset)), 2 | 16 | 32);
        bind(world, anchor, layout);
        world.setBlock(anchor, state.setValue(RitualCoreBlock.TIER, 1), 2 | 16 | 32);
    }
}
