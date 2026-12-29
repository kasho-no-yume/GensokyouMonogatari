package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.bamboo.BambooExitRoute;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Only the columns already present in the local or folded client cache can carry a trail. */
record RabbitHabitat(ClientLevel level) implements RabbitTrail.Ground, RabbitView.Sight {
    private static final ResourceLocation GROVE = Gensokyou.id(GensokyoLayout.Region.BAMBOO.biomePath());

    @Override public boolean inGrove(BlockPos p) {
        return level.hasChunkAt(p) && level.getBiome(p).is(GROVE);
    }

    @Override public boolean ready(int face) { return FoldClient.ready(face); }

    @Override public BlockPos start(BlockPos column) {
        if (!level.hasChunkAt(column)) return null;
        // The gate roof, lamps and bamboo canopy can all be higher than the actual road.
        var nearby = landing(column);
        if (nearby != null) return nearby;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ());
        if (y < column.getY() - 12 || y > column.getY() + 3) return null;
        return landing(column.atY(y));
    }

    @Override public BlockPos landing(BlockPos column) {
        if (!BambooExitRoute.outsideWalls(column.getX(), column.getZ()) || !level.hasChunkAt(column)) return null;
        if (dry(column)) return column;
        if (dry(column.below())) return column.below();
        return dry(column.above()) ? column.above() : null;
    }

    private boolean dry(BlockPos feet) {
        if (feet.getY() <= GensokyoLayout.SEA_LEVEL) return false;
        var floor = feet.below();
        var state = level.getBlockState(floor);
        if (!state.getFluidState().isEmpty() || !state.isFaceSturdy(level, floor, Direction.UP)) return false;
        return clearBody(feet) && clearBody(feet.above());
    }

    private boolean clearBody(BlockPos pos) {
        var state = level.getBlockState(pos);
        if (!state.getFluidState().isEmpty()) return false;
        if (state.is(Blocks.BAMBOO)) return !stalk(pos).contains(RabbitTrail.feet(pos).add(0, .5, 0));
        return state.getCollisionShape(level, pos).isEmpty();
    }

    private AABB stalk(BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).bounds().move(pos).inflate(.19, 0, .19);
    }

    @Override public boolean passage(BlockPos from, BlockPos to, int dx, int dz) {
        // Test the swept body on both real sheets, even if the landing is kilometres away.
        if (!passes(from, 0, 0, dx, dz) || !passes(to, dx, dz, dx, dz)) return false;
        return dx == 0 || dz == 0 || passes(from.offset(dx, 0, 0), dx, 0, dx, dz)
                && passes(from.offset(0, 0, dz), 0, dz, dx, dz);
    }

    private boolean passes(BlockPos pos, int ox, int oz, int dx, int dz) {
        if (!level.getBlockState(pos).is(Blocks.BAMBOO)) return true;
        var start = RabbitTrail.feet(pos).add(-ox, .5, -oz);
        return stalk(pos).clip(start, start.add(dx, 0, dz)).isEmpty();
    }

    private BlockHitResult clip(Vec3 a, Vec3 b) {
        return level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
    }

    @Override public boolean clear(Vec3 start, Vec3 end) {
        // Trim the ends: vanilla extends a ray slightly into the hidden physical neighbour.
        return clip(start.lerp(end, 1e-5), end.lerp(start, 1e-5)).getType() == HitResult.Type.MISS;
    }

    @Override public boolean covered(Vec3 eye, Vec3 center) {
        var hit = clip(eye, center);
        if (hit.getType() != HitResult.Type.BLOCK) return false;
        var pos = hit.getBlockPos();
        var state = level.getBlockState(pos);
        AABB box;
        if (state.isSolidRender(level, pos)) box = new AABB(pos);
        else if (state.is(Blocks.BAMBOO)) box = state.getCollisionShape(level, pos).bounds().move(pos).deflate(.025);
        else return false;
        // A single convex blocker must cover the *entire* silhouette. A thin stalk hit by
        // the middle ray, or a wall belonging to a replaced neighbour, is not enough.
        for (int i = 0; i < 8; i++) {
            var corner = center.add((i & 1) == 0 ? -.62 : .62, (i & 2) == 0 ? -.62 : .62, (i & 4) == 0 ? -.62 : .62);
            var contact = box.clip(eye, corner);
            if (contact.isEmpty() || FoldSpace.first(level, eye, contact.get()) >= 0) return false;
        }
        return true;
    }
}
