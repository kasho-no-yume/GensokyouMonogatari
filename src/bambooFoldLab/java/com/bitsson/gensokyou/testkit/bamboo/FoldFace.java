package com.bitsson.gensokyou.testkit.bamboo;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;

/** Exact X cuts in the four-chunk fixture. Use the synchronized faces, including their reverse directions. */
public record FoldFace(Portal portal) {
    static final String TAG = "gensokyou:bamboo_fold_lab";

    public static boolean matches(Portal portal) {
        return TAG.equals(portal.portalTag);
    }

    public int direction() {
        return portal.getNormal().x < 0 ? 1 : -1;
    }

    public double distance(Vec3 point) {
        return (portal.getOriginPos().x - point.x) * direction();
    }

    public boolean spans(double z) {
        double along = z - portal.getOriginPos().z;
        return along >= -portal.getWidth() / 2 && along < portal.getWidth() / 2;
    }

    public ChunkPos destination() {
        return new ChunkPos(BlockPos.containing(portal.getDestPos().add(direction() * 0.5, 0, 0)));
    }

    public ChunkPos backing() {
        return new ChunkPos(BlockPos.containing(portal.getDestPos().add(-direction() * 0.5, 0, 0)));
    }

    public boolean nearby(Vec3 position) {
        // Prepare the reverse view at the same time so backing up never needs a new round trip.
        return near(position, portal.getOriginPos()) || near(position, portal.getDestPos());
    }

    private static boolean near(Vec3 pos, Vec3 center) {
        return Math.abs(pos.x - center.x) <= 64 && Math.abs(pos.z - center.z) <= 64;
    }

    public static FoldFace crossing(Level level, Vec3 from, Vec3 to) {
        FoldFace first = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (Portal portal : GlobalPortalStorage.getGlobalPortals(level)) {
            if (!matches(portal)) continue;
            FoldFace face = new FoldFace(portal);
            double start = face.distance(from), end = face.distance(to);
            if (start < 0 || end > 0 || start == end) continue;
            double t = start / (start - end);
            if (t < nearest && face.spans(from.z + t * (to.z - from.z))) {
                nearest = t;
                first = face;
            }
        }
        return first;
    }

    /** Subtract only the hidden part, including shapes whose near face is exactly on the cut. */
    public VoxelShape clip(VoxelShape shape) {
        AABB b = shape.bounds();
        Vec3 center = portal.getOriginPos();
        double x0 = direction() > 0 ? Math.max(center.x, b.minX) : b.minX;
        double x1 = direction() > 0 ? b.maxX : Math.min(center.x, b.maxX);
        double z0 = Math.max(b.minZ, center.z - portal.getWidth() / 2);
        double z1 = Math.min(b.maxZ, center.z + portal.getWidth() / 2);
        if (x0 >= x1 || z0 >= z1) return shape;
        return Shapes.joinUnoptimized(shape, Shapes.box(x0, b.minY, z0, x1, b.maxY, z1), BooleanOp.ONLY_FIRST);
    }

    public record Pick(FoldFace face, Vec3 cut, BlockHitResult remote) {}

    /** Both peers trace from a single eye sample. Only the part after the cut visits destination cells. */
    public static Pick pick(Player player, float partialTick) {
        Level level = player.level();
        Vec3 eye = player.getEyePosition(partialTick);
        Vec3 end = eye.add(player.getViewVector(partialTick).scale(player.blockInteractionRange()));
        FoldFace face = crossing(level, eye, end);
        if (face == null) return null;
        Vec3 cut = eye.lerp(end, (face.portal.getOriginPos().x - eye.x) / (end.x - eye.x));
        BlockHitResult local = level.clip(new ClipContext(eye, cut, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (local.getType() == HitResult.Type.BLOCK && face.distance(Vec3.atCenterOf(local.getBlockPos())) > 0) {
            return new Pick(face, cut, null);
        }

        Vec3 from = face.portal.transformPoint(cut);
        Vec3 to = face.portal.transformPoint(end);
        Vec3 virtualEye = face.portal.transformPoint(eye);
        ClipContext context = new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player);
        BlockHitResult remote = BlockGetter.traverseBlocks(from, to, context, (ray, pos) -> {
            // Vanilla expands the traversal backwards slightly. Skip that cell, then keep tracing.
            if ((pos.getX() + 0.5 - face.portal.getDestPos().x) * face.direction() < 0) return null;
            var state = level.getBlockState(pos);
            return level.clipWithInteractionOverride(virtualEye, to, pos, ray.getBlockShape(state, level, pos), state);
        }, ray -> BlockHitResult.miss(to, Direction.getNearest(eye.x - end.x, eye.y - end.y, eye.z - end.z), BlockPos.containing(to)));
        return new Pick(face, cut, remote);
    }
}
