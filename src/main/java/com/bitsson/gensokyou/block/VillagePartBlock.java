package com.bitsson.gensokyou.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Static, full-color landscape component. The same local boxes generate the model and all four shapes. */
public final class VillagePartBlock extends HorizontalDirectionalBlock {
    private final VoxelShape[] shapes;
    private final MapCodec<VillagePartBlock> codec;

    public VillagePartBlock(Properties properties, int[][] boxes) {
        super(properties);
        codec = simpleCodec(p -> new VillagePartBlock(p, boxes));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH));
        shapes = new VoxelShape[4];
        for (int r = 0; r < 4; r++) {
            var shape = Shapes.empty();
            for (var b : boxes) {
                int x = b[0], z = b[2], X = b[3], Z = b[5];
                for (int t = 0; t < r; t++) {
                    int u = x, U = X;
                    x = 16-Z; X = 16-z; z = u; Z = U;
                }
                shape = Shapes.or(shape, Block.box(x,b[1],z,X,b[4],Z));
            }
            shapes[r] = shape;
        }
    }

    @Override protected MapCodec<VillagePartBlock> codec() { return codec; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(FACING); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes[state.getValue(FACING).get2DDataValue()];
    }
}
