package com.bitsson.gensokyou.ritual.model;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Prepare against the bound world, but move players only after expansion commits. */
public final class ModelRitualPlayerSafety {
    private static final double EPSILON = 1.0e-4;

    private ModelRitualPlayerSafety() {}

    public record Relocation(ServerPlayer player, Vec3 destination) {
        public void apply() {
            player.teleportTo(player.serverLevel(), destination.x, destination.y, destination.z,
                    player.getYRot(), player.getXRot());
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 0;
        }
    }

    public static List<Relocation> plan(ServerLevel level, BlockPos anchor, ModelRitualLayout layout,
                                        ServerPlayer builder) {
        var players = new ArrayList<>(level.players());
        // Automation/test actors need not be registered in the world's player list.
        if (!players.contains(builder)) players.add(builder);
        var relocations = new ArrayList<Relocation>();
        var bounds = layout.bounds().move(anchor.getX(), anchor.getY(), anchor.getZ());
        for (var player : players) {
            if (!player.isAlive() || player.isSpectator() || !bounds.intersects(player.getBoundingBox())) continue;
            // Whole occupied cells are deliberately conservative: a hollow tray/rim can trap
            // someone even when their current pose does not intersect its exact collision shape.
            boolean atRisk = layout.cells().keySet().stream()
                    .anyMatch(offset -> new AABB(anchor.offset(offset)).intersects(player.getBoundingBox()));
            if (!atRisk) continue;
            relocations.add(new Relocation(player, landing(level, anchor, layout, player)));
        }
        return List.copyOf(relocations);
    }

    private static Vec3 landing(ServerLevel level, BlockPos anchor, ModelRitualLayout layout, ServerPlayer player) {
        var surfaces = new ArrayList<AABB>();
        var context = CollisionContext.of(player);
        for (var offset : layout.cells().keySet()) {
            var pos = anchor.offset(offset);
            for (var box : level.getBlockState(pos).getCollisionShape(level, pos, context).toAabbs())
                surfaces.add(box.move(pos.getX(), pos.getY(), pos.getZ()));
        }
        double top = surfaces.stream().mapToDouble(box -> box.maxY).max().orElseThrow(
                () -> new IllegalArgumentException("unsafe_player_position"));
        surfaces.sort(Comparator.comparingDouble(box -> box.getCenter().distanceToSqr(player.position())));
        for (var surface : surfaces) {
            // Do not send someone into a lower, enclosed recess or leave them falling from height.
            if (surface.maxY < top - EPSILON) continue;
            var destination = new Vec3((surface.minX + surface.maxX) / 2,
                    top + EPSILON, (surface.minZ + surface.maxZ) / 2);
            var box = player.getDimensions(Pose.STANDING).makeBoundingBox(destination);
            if (box.minY < level.getMinBuildHeight() || box.maxY > level.getMaxBuildHeight()
                    || !level.getWorldBorder().isWithinBounds(box)
                    || !level.hasChunksAt(BlockPos.containing(box.minX, box.minY, box.minZ),
                            BlockPos.containing(box.maxX, box.maxY, box.maxZ))
                    || !level.noCollision(player, box) || level.containsAnyLiquid(box)) continue;
            return destination;
        }
        throw new IllegalArgumentException("unsafe_player_position");
    }
}
