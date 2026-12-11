package com.bitsson.gensokyou.ritual.model;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Quarter turns about the anchor's center; NORTH is the published, unrotated layout. */
public final class ModelRitualOrientation {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public static Direction facing(BlockState state) {
        return state.hasProperty(FACING) ? state.getValue(FACING) : Direction.NORTH;
    }

    public static int turns(Direction facing) {
        return switch (facing) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> throw new IllegalArgumentException("Horizontal ritual facing required: " + facing);
        };
    }

    public static BlockPos rotate(BlockPos offset, int turns) {
        return switch (Math.floorMod(turns, 4)) {
            case 1 -> new BlockPos(-offset.getZ(), offset.getY(), offset.getX());
            case 2 -> new BlockPos(-offset.getX(), offset.getY(), -offset.getZ());
            case 3 -> new BlockPos(offset.getZ(), offset.getY(), -offset.getX());
            default -> offset.immutable();
        };
    }

    public static Vec3 vector(Vec3 vector, int turns) {
        return switch (Math.floorMod(turns, 4)) {
            case 1 -> new Vec3(-vector.z, vector.y, vector.x);
            case 2 -> new Vec3(-vector.x, vector.y, -vector.z);
            case 3 -> new Vec3(vector.z, vector.y, -vector.x);
            default -> vector;
        };
    }

    public static AABB box(AABB box, int turns) {
        if (Math.floorMod(turns, 4) == 0) return box;
        var a = vector(new Vec3(box.minX - .5, box.minY, box.minZ - .5), turns).add(.5, 0, .5);
        var b = vector(new Vec3(box.maxX - .5, box.maxY, box.maxZ - .5), turns).add(.5, 0, .5);
        return new AABB(a, b);
    }

    private ModelRitualOrientation() {}
}
