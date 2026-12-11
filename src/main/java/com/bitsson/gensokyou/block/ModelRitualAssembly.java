package com.bitsson.gensokyou.block;

import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.ritual.model.ModelRitualRegistry;
import com.bitsson.gensokyou.ritual.model.ModelRituals;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.*;

import java.util.*;

/** Shared sparse-assembly access. A part's persisted offset identifies exactly one owner. */
public final class ModelRitualAssembly {
    public record Link(ModelRitualLayout layout, BlockPos offset) {
        public BlockPos anchor(BlockPos pos) { return pos.subtract(offset); }
    }
    private ModelRitualAssembly() {}

    public static boolean isPart(BlockState state) {
        return ModelRituals.registry().role(state) != null;
    }
    private static boolean loaded(BlockGetter world, BlockPos pos) { return !(world instanceof Level level) || level.hasChunkAt(pos); }
    public static Link link(BlockGetter world, BlockPos pos) {
        return link(world, pos, ModelRituals.registry());
    }
    /** Same resolver for isolated test/content registries; never changes the production authority. */
    public static Link link(BlockGetter world, BlockPos pos, ModelRitualRegistry registry) {
        if (!loaded(world, pos)) return null;
        var state = world.getBlockState(pos);
        var binding = registry.role(state);
        if (binding == null) return null;
        if (binding.role() == com.bitsson.gensokyou.ritual.model.ModelRitualDefinition.Role.ANCHOR) {
            var anchorLayout = registry.at(state);
            return anchorLayout == null ? null : new Link(anchorLayout, BlockPos.ZERO);
        }
        BlockEntity be = world.getBlockEntity(pos);
        if (be instanceof ModelRitualPartBlockEntity part && part.offset() != null) {
            var layout = part.layout(registry);
            return layout != null && registry.owns(layout, binding) ? validLink(layout, part.offset()) : null;
        }
        if (be instanceof RitualPedestalBlockEntity pedestal && pedestal.modelOffset() != null) {
            var layout = pedestal.modelLayout(registry);
            return layout != null && registry.owns(layout, binding) ? validLink(layout, pedestal.modelOffset()) : null;
        }
        // Compatibility for the T1 interaction prototype only. Reject ambiguous old ownership.
        if (be instanceof ModelRitualPartBlockEntity part && part.offset() != null
                || be instanceof RitualPedestalBlockEntity pedestal && pedestal.modelOffset() != null) return null;
        return ChinkonPrototypeCompatibility.unboundLink(world, pos, registry);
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
    /** Resolve sub-cell tray rims on click, without changing stable automation endpoints. */
    public static BlockPos pedestalAt(BlockGetter world, BlockPos pos, net.minecraft.world.phys.Vec3 hit) {
        Link link = link(world, pos);
        if (link == null) return null;
        int slot = link.layout().cells().get(link.offset()).slotAt(hit.x - pos.getX(), hit.y - pos.getY(), hit.z - pos.getZ());
        return slot < 0 ? null : link.anchor(pos).offset(link.layout().slot(slot).cell());
    }
    public static RitualCoreBlockEntity core(BlockGetter world, BlockPos pos) {
        return core(world, pos, ModelRituals.registry());
    }
    public static RitualCoreBlockEntity core(BlockGetter world, BlockPos pos, ModelRitualRegistry registry) {
        Link link = link(world, pos, registry);
        if (link == null || !loaded(world, link.anchor(pos))) return null;
        BlockPos anchor = link.anchor(pos);
        if (registry.at(world.getBlockState(anchor)) != link.layout()) return null;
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
        return match(world, anchor, ModelRituals.registry());
    }
    public static RitualMatch match(Level world, BlockPos anchor, ModelRitualRegistry registry) {
        ModelRitualLayout layout = registry.at(world.getBlockState(anchor));
        if (layout == null) return null;
        List<BlockPos> ordinary = new ArrayList<>(), pedestals = new ArrayList<>();
        for (var entry : layout.targets(anchor).entrySet()) {
            BlockPos pos = entry.getKey();
            if (entry.getValue().isAir()) continue; // Placement clearance is not an entity or a lifecycle dependency.
            if (!world.hasChunkAt(pos)) return null;
            if (world.getBlockState(pos).getBlock() != entry.getValue().getBlock()
                    && !ChinkonPrototypeCompatibility.acceptsOldTray(layout, world.getBlockState(pos), entry.getValue())) return null;
            Link link = link(world, pos, registry);
            if (link == null || link.layout() != layout || !link.anchor(pos).equals(anchor)) return null;
            if (world.getBlockEntity(pos) instanceof RitualPedestalBlockEntity) pedestals.add(pos);
            else ordinary.add(pos);
        }
        Map<Character, List<BlockPos>> keyed = new HashMap<>();
        keyed.put('C', List.of(anchor.immutable()));
        keyed.put('P', layout.pedestalPositions(anchor));
        ordinary.remove(anchor); keyed.put('M', List.copyOf(ordinary));
        return new RitualMatch(layout.pattern(), layout.level(), anchor.immutable(), Map.copyOf(keyed), layout.level(), "model", layout.version(), layout.facing());
    }

}
