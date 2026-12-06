package com.bitsson.gensokyou.ritual.crafting;

import com.bitsson.gensokyou.block.RitualCraftingWorkbenchBlock;
import com.bitsson.gensokyou.block.RitualCraftingWorkbenchPartBlock;
import com.bitsson.gensokyou.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** One inventory anchor, eight tabletop cells, and three upper rear-rack cells. */
public final class RitualWorkbenchStructure {
    public static final List<BlockPos> OFFSETS = List.of(BlockPos.ZERO,
            new BlockPos(-1, 0, -1), new BlockPos(0, 0, -1), new BlockPos(1, 0, -1),
            new BlockPos(-1, 0, 0), new BlockPos(1, 0, 0),
            new BlockPos(-1, 0, 1), new BlockPos(0, 0, 1), new BlockPos(1, 0, 1),
            new BlockPos(-1, 1, -1), new BlockPos(0, 1, -1), new BlockPos(1, 1, -1));
    private static final Map<Direction, VoxelShape[]> PICKING = new EnumMap<>(Direction.class);
    private static final Map<Direction, VoxelShape[]> COLLISION = new EnumMap<>(Direction.class);
    static {
        List<AABB> solid = new ArrayList<>();
        solid.add(modelBox(-22.7, 10.5, -21.8, 22.7, 14.2, 21.8));
        solid.add(modelBox(-15.5, 13.65, -13, 15.5, 15, 18));
        for (double x : new double[]{-17.5, 17.5}) {
            for (double z : new double[]{-16, 16})
                solid.add(modelBox(x - 2.5, 0, z - 2.5, x + 2.5, 11.2, z + 2.5));
            solid.add(modelBox(x - 1.3, 12.6, -19.5, x + 1.3, 28.7, -16.9));
        }
        solid.add(modelBox(-21, 25.7, -19.6, 21, 28.7, -16.7));
        List<AABB> picking = new ArrayList<>(solid);
        for (double x : new double[]{-10.5, 0, 10.5})
            picking.add(modelBox(x - 2.5, 18, -18.7, x + 2.5, 25.7, -17.1));
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            PICKING.put(facing, shapes(picking, facing));
            COLLISION.put(facing, shapes(solid, facing));
        }
    }
    private static AABB modelBox(double x0, double y0, double z0, double x1, double y1, double z1) {
        return new AABB((x0 + 8) / 16, y0 / 16, (z0 + 8) / 16,
                (x1 + 8) / 16, y1 / 16, (z1 + 8) / 16);
    }
    public static BlockPos offset(int part, Direction facing) {
        BlockPos p = OFFSETS.get(part);
        return switch (facing) {
            case WEST -> new BlockPos(-p.getZ(), p.getY(), p.getX());
            case NORTH -> new BlockPos(-p.getX(), p.getY(), -p.getZ());
            case EAST -> new BlockPos(p.getZ(), p.getY(), -p.getX());
            default -> p;
        };
    }
    private static AABB rotate(AABB b, Direction facing) {
        return switch (facing) {
            case WEST -> new AABB(1 - b.maxZ, b.minY, b.minX, 1 - b.minZ, b.maxY, b.maxX);
            case NORTH -> new AABB(1 - b.maxX, b.minY, 1 - b.maxZ, 1 - b.minX, b.maxY, 1 - b.minZ);
            case EAST -> new AABB(b.minZ, b.minY, 1 - b.maxX, b.maxZ, b.maxY, 1 - b.minX);
            default -> b;
        };
    }
    private static VoxelShape[] shapes(List<AABB> boxes, Direction facing) {
        VoxelShape all = Shapes.empty();
        for (AABB box : boxes) all = Shapes.or(all, Shapes.create(rotate(box, facing)));
        VoxelShape[] result = new VoxelShape[OFFSETS.size()];
        for (int n = 0; n < result.length; n++) {
            BlockPos p = offset(n, facing);
            result[n] = Shapes.join(all, Shapes.create(new AABB(p)), BooleanOp.AND)
                    .move(-p.getX(), -p.getY(), -p.getZ()).optimize();
        }
        return result;
    }
    public static VoxelShape shape(int part, Direction facing, boolean collision) {
        return (collision ? COLLISION : PICKING).get(facing)[part];
    }
    public static boolean canPlace(BlockPlaceContext context, Direction facing) {
        Level level = context.getLevel(); BlockPos anchor = context.getClickedPos();
        var player = context.getPlayer();
        for (int n = 0; n < OFFSETS.size(); n++) {
            BlockPos at = anchor.offset(offset(n, facing));
            if (!level.isInWorldBounds(at) || !level.hasChunkAt(at) || !level.getWorldBorder().isWithinBounds(at)
                    || !level.getBlockState(at).canBeReplaced() || level.getBlockEntity(at) != null
                    || !level.getFluidState(at).isEmpty()) return false;
            if (player != null && (!level.mayInteract(player, at)
                    || !player.mayUseItemAt(at, context.getClickedFace(), context.getItemInHand()))) return false;
            if (!level.isUnobstructed(null, shape(n, facing, true).move(at.getX(), at.getY(), at.getZ()))) return false;
        }
        return true;
    }
    public static BlockPos anchor(BlockPos pos, BlockState part) {
        return pos.subtract(offset(part.getValue(RitualCraftingWorkbenchPartBlock.PART),
                part.getValue(RitualCraftingWorkbenchBlock.FACING)));
    }
    public static boolean belongsTo(BlockState state, int part, Direction facing) {
        return state.is(ModBlocks.RITUAL_CRAFTING_WORKBENCH_PART.get())
                && state.getValue(RitualCraftingWorkbenchPartBlock.PART) == part
                && state.getValue(RitualCraftingWorkbenchBlock.FACING) == facing;
    }
    public static void placeParts(Level level, BlockPos anchor, Direction facing) {
        for (int n = 1; n < OFFSETS.size(); n++)
            level.setBlock(anchor.offset(offset(n, facing)), ModBlocks.RITUAL_CRAFTING_WORKBENCH_PART.get()
                    .defaultBlockState().setValue(RitualCraftingWorkbenchPartBlock.PART, n)
                    .setValue(RitualCraftingWorkbenchBlock.FACING, facing), Block.UPDATE_ALL);
    }
    public static void removeParts(Level level, BlockPos anchor, Direction facing) {
        for (int n = 1; n < OFFSETS.size(); n++) {
            BlockPos at = anchor.offset(offset(n, facing));
            if (belongsTo(level.getBlockState(at), n, facing)) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }
    private RitualWorkbenchStructure() {}
}
