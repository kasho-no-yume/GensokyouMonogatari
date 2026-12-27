package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;

import java.util.ArrayList;

/** Resolve contacts in the incident frame so vanilla step height and sliding see continuous space. */
public final class FoldContact {
    private FoldContact() {}

    public static Iterable<VoxelShape> blocks(Level level, Entity actor, AABB box, Vec3 origin) {
        var plan = FoldSpace.plan(level);
        if (!(actor instanceof Player) || plan == null) return level.getBlockCollisions(actor, box);
        int x0 = Mth.floor(box.minX) >> 4, z0 = Mth.floor(box.minZ) >> 4;
        int x1 = Mth.floor(box.maxX) >> 4, z1 = Mth.floor(box.maxZ) >> 4;
        if (x0 == x1 && z0 == z1 && x0 == Mth.floor(origin.x) >> 4 && z0 == Mth.floor(origin.z) >> 4)
            return level.getBlockCollisions(actor, box);
        var result = new ArrayList<VoxelShape>();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            double minX = x * 16, minZ = z * 16;
            AABB tile = new AABB(minX, box.minY - 2, minZ, minX + 16, box.maxY + 2, minZ + 16);
            AABB part = tile.intersect(box);
            if (part.getXsize() <= 0 || part.getZsize() <= 0) continue;
            Vec3 center = part.getCenter();
            var actual = plan.trace(FoldSpace.point(origin), center.x - origin.x, center.z - origin.z).end();
            int dx = (int) Math.round(actual.x() - center.x), dz = (int) Math.round(actual.z() - center.z);
            for (var shape : level.getBlockCollisions(actor, part.move(dx, 0, dz))) {
                var clipped = Shapes.joinUnoptimized(shape.move(-dx, 0, -dz), Shapes.create(tile), BooleanOp.AND);
                if (!clipped.isEmpty()) result.add(clipped);
            }
        }
        return result;
    }

    /** Null means that the ray is wholly local. The traversal epsilon must not include the
     * hidden cell immediately behind either end of the segment. */
    public static BlockHitResult pick(Player player, float partial) {
        var level = player.level();
        var plan = FoldSpace.plan(level);
        if (plan == null) return null;
        Vec3 eye = FoldSpace.sample(player, player.getEyePosition(partial));
        Vec3 delta = player.getViewVector(partial).scale(player.blockInteractionRange());
        var path = plan.trace(FoldSpace.point(eye), delta.x, delta.z);
        if (path.crossings().isEmpty()) return null;
        Vec3 from = eye;
        BambooPlan.Face previous = null;
        for (int i = 0; i <= path.crossings().size(); i++) {
            var face = i == path.crossings().size() ? null : path.crossings().get(i).face();
            final Vec3 virtualEye = eye;
            double t = face == null ? 1 : (face.plane() - face.axis().normal(eye.x, eye.z)) / face.axis().normal(delta.x, delta.z);
            Vec3 end = eye.add(delta.scale(t));
            var context = new ClipContext(from, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player);
            var entry = previous;
            var hit = BlockGetter.traverseBlocks(from, end, context, (ray, pos) -> {
                var mid = Vec3.atCenterOf(pos);
                if (entry != null && entry.sign() * (entry.axis().normal(mid.x - entry.dx(), mid.z - entry.dz()) - entry.plane()) < 0) return null;
                if (face != null && face.sign() * (face.axis().normal(mid.x, mid.z) - face.plane()) >= 0) return null;
                if (!level.hasChunkAt(pos)) return miss(end, delta);
                var state = level.getBlockState(pos);
                return level.clipWithInteractionOverride(virtualEye, end, pos, ray.getBlockShape(state, level, pos), state);
            }, ray -> (BlockHitResult) null);
            if (hit != null) return hit;
            if (face == null || player instanceof ServerPlayer p && !FoldWatch.ready(p, path.crossings().get(i).index())) return miss(end, delta);
            from = end.add(face.dx(), 0, face.dz());
            eye = eye.add(face.dx(), 0, face.dz());
            previous = face;
        }
        return null;
    }

    private static BlockHitResult miss(Vec3 end, Vec3 delta) {
        return BlockHitResult.miss(end, Direction.getNearest(delta.x, delta.y, delta.z), BlockPos.containing(end));
    }

    public static boolean allowed(ServerPlayer player, BlockPos target, Direction side, Vec3 point, double margin) {
        if (FoldSpace.plan(player.level()) == null) return player.canInteractWithBlock(target, margin);
        var hit = pick(player, 1);
        if (hit != null) {
            return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(target) && hit.getDirection() == side
                    && (point == null || point.distanceToSqr(hit.getLocation()) < .01)
                    && player.serverLevel().mayInteract(player, target);
        }
        return player.canInteractWithBlock(target, margin)
                && FoldSpace.first(player.level(), player.getEyePosition(), Vec3.atCenterOf(target)) < 0;
    }
}
