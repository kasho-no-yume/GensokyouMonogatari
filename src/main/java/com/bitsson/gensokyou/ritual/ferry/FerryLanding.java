package com.bitsson.gensokyou.ritual.ferry;

import com.bitsson.gensokyou.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Set;

/** Fractional-height model steps are valid support, even when the anchor is underground. */
final class FerryLanding {
    private FerryLanding() {}

    record Spot(ServerLevel level, Vec3 feet, float yaw) {
        boolean place(ServerPlayer player) {
            if (!player.teleportTo(level, feet.x, feet.y, feet.z, Set.of(), yaw, player.getXRot())
                    || player.level() != level) return false; // a dimension change can be cancelled by another mod
            player.resetFallDistance();
            player.setDeltaMovement(Vec3.ZERO);
            player.hurtMarked = true;
            player.setPortalCooldown();
            return true;
        }
    }

    @Nullable static Spot beside(ServerPlayer player, ServerLevel level, BlockPos center, Direction facing) {
        for (int offset = 1; offset <= 3; offset++) {
            for (Direction side : new Direction[]{facing, facing.getOpposite()}) {
                BlockPos pos = center.relative(side, offset);
                Spot spot = on(player, level, pos, side.toYRot());
                if (spot == null) spot = on(player, level, pos.below(), side.toYRot());
                if (spot != null) return spot;
            }
        }
        return null;
    }

    @Nullable static Spot nearby(ServerPlayer player, ServerLevel level, BlockPos origin) {
        if (!level.getWorldBorder().isWithinBounds(origin)) return null;
        Spot spot = search(player, level, origin);
        if (spot != null) return spot;
        // Even if the station's original platform has been removed, prefer the same X/Z in the original world.
        level.getChunkAt(origin);
        BlockPos surface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, origin);
        return surface.equals(origin) ? null : search(player, level, surface);
    }

    @Nullable private static Spot search(ServerPlayer player, ServerLevel level, BlockPos origin) {
        for (BlockPos floor : BlockPos.withinManhattan(origin.below(), 5, 4, 5)) {
            if (floor.getX() == origin.getX() && floor.getZ() == origin.getZ()) continue;
            Spot spot = on(player, level, floor, player.getYRot());
            if (spot != null) return spot;
        }
        return null;
    }

    @Nullable static Spot on(ServerPlayer player, ServerLevel level, BlockPos floor, float yaw) {
        if (floor.getY() < level.getMinBuildHeight() || floor.getY() + 2 >= level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(floor)) return null;
        BlockState support = level.getBlockState(floor);
        if (dangerous(support)) return null;
        double h = support.getCollisionShape(level, floor).max(Direction.Axis.Y, .5, .5);
        if (h <= 0 || h > 1) return null;
        Vec3 feet = Vec3.atBottomCenterOf(floor).add(0, h, 0);
        var bounds = player.getDimensions(Pose.STANDING).makeBoundingBox(feet);
        if (!level.noCollision(player, bounds) || level.containsAnyLiquid(bounds)) return null;
        var body = bounds.deflate(.001);
        for (BlockPos inside : BlockPos.betweenClosed(BlockPos.containing(body.minX, body.minY, body.minZ),
                BlockPos.containing(body.maxX, body.maxY, body.maxZ))) {
            if (dangerous(level.getBlockState(inside))) return null;
        }
        return new Spot(level, feet, yaw);
    }

    private static boolean dangerous(BlockState state) {
        return !state.getFluidState().isEmpty() || state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES)
                || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CACTUS) || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE) || state.is(BlockTags.PORTALS)
                || state.is(ModBlocks.SUKIMA.get()) || state.is(ModBlocks.SUKIMA_FERRY.get());
    }
}
