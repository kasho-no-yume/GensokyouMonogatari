package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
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

import java.util.ArrayList;
import java.util.List;

/** Interpret IP's two-sided, synchronized geometry in the same axes as the saved chunk graph. */
public record FoldFace(Portal portal) {
    public static final String TAG = "gensokyou:bamboo_fold_lab";
    static final String GROVE = "gensokyou:bamboo_fold";
    static final String CROSSCUT = "gensokyou:bamboo_crosscut";

    public static boolean matches(Portal portal) {
        return inGrove(portal) || TAG.equals(portal.portalTag);
    }

    public static boolean inGrove(Portal portal) {
        return GROVE.equals(portal.portalTag) || CROSSCUT.equals(portal.portalTag);
    }

    public boolean xAxis() {
        return Math.abs(portal.getNormal().x) > 0.5;
    }

    public double normal(Vec3 point) {
        return xAxis() ? point.x : point.z;
    }

    public double along(Vec3 point) {
        return xAxis() ? point.z : point.x;
    }

    public int direction() {
        return normal(portal.getNormal()) < 0 ? 1 : -1;
    }

    public double distance(Vec3 point) {
        return (normal(portal.getOriginPos()) - normal(point)) * direction();
    }

    public BambooPlan.Face geometry() {
        var pos = portal.getOriginPos();
        var translation = portal.getDestPos().subtract(pos);
        return new BambooPlan.Face(xAxis() ? BambooPlan.Axis.X : BambooPlan.Axis.Z, direction(),
                (int) Math.round(normal(pos)), (int) Math.round(along(pos) - portal.getWidth() / 2),
                (int) Math.round(along(pos) + portal.getWidth() / 2),
                (int) Math.round(translation.x), (int) Math.round(translation.z), CROSSCUT.equals(portal.portalTag));
    }

    public List<ChunkPos> columns(boolean backing) {
        return columns(geometry(), backing);
    }

    public static List<ChunkPos> columns(BambooPlan.Face face, boolean backing) {
        var result = new ArrayList<ChunkPos>((face.high() - face.low()) / 16);
        boolean x = face.axis() == BambooPlan.Axis.X;
        int normal = face.plane() - ((face.sign() < 0) != backing ? 1 : 0);
        for (int along = face.low(); along < face.high(); along += 16) {
            result.add(new ChunkPos(((x ? normal : along) + face.dx()) >> 4, ((x ? along : normal) + face.dz()) >> 4));
        }
        return result;
    }

    public Direction hitSide() {
        return xAxis() ? (direction() > 0 ? Direction.WEST : Direction.EAST)
                : (direction() > 0 ? Direction.NORTH : Direction.SOUTH);
    }

    public boolean nearby(Vec3 position) {
        // Prepare the reverse view at the same time so backing up never needs a new round trip.
        if (inGrove(portal)) {
            double other = (normal(portal.getDestPos()) - normal(position)) * direction();
            return distance(position) >= -1 && near(position, portal.getOriginPos())
                    || other <= 1 && near(position, portal.getDestPos());
        }
        return near(position, portal.getOriginPos()) || near(position, portal.getDestPos());
    }

    private boolean near(Vec3 pos, Vec3 center) {
        return Math.abs(normal(pos) - normal(center)) <= 96 && Math.abs(along(pos) - along(center)) <= 96 + portal.getWidth() / 2;
    }

    public static FoldFace crossing(Level level, Vec3 from, Vec3 to) {
        FoldFace first = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (Portal portal : GlobalPortalStorage.getGlobalPortals(level)) {
            if (!matches(portal)) continue;
            FoldFace face = new FoldFace(portal);
            double t = face.geometry().fraction(from.x, from.z, to.x, to.z);
            if (t < nearest) {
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
        double half = portal.getWidth() / 2;
        double x0 = xAxis() ? (direction() > 0 ? Math.max(center.x, b.minX) : b.minX) : Math.max(b.minX, center.x - half);
        double x1 = xAxis() ? (direction() > 0 ? b.maxX : Math.min(center.x, b.maxX)) : Math.min(b.maxX, center.x + half);
        double z0 = xAxis() ? Math.max(b.minZ, center.z - half) : (direction() > 0 ? Math.max(center.z, b.minZ) : b.minZ);
        double z1 = xAxis() ? Math.min(b.maxZ, center.z + half) : (direction() > 0 ? b.maxZ : Math.min(center.z, b.maxZ));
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
        Vec3 cut = eye.lerp(end, face.distance(eye) / (face.distance(eye) - face.distance(end)));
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
            if ((face.normal(Vec3.atCenterOf(pos)) - face.normal(face.portal.getDestPos())) * face.direction() < 0) return null;
            if (!level.hasChunkAt(pos)) return BlockHitResult.miss(from, face.hitSide(), pos.immutable());
            var state = level.getBlockState(pos);
            return level.clipWithInteractionOverride(virtualEye, to, pos, ray.getBlockShape(state, level, pos), state);
        }, ray -> BlockHitResult.miss(to, Direction.getNearest(eye.x - end.x, eye.y - end.y, eye.z - end.z), BlockPos.containing(to)));
        return new Pick(face, cut, remote);
    }
}
