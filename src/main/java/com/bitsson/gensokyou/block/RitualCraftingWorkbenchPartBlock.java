package com.bitsson.gensokyou.block;

import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.ritual.crafting.RitualWorkbenchStructure;
import net.minecraft.core.BlockPos;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

/** An inventory-free part whose menu and destruction resolve to the one anchor. */
public final class RitualCraftingWorkbenchPartBlock extends Block {
    public static final IntegerProperty PART = IntegerProperty.create("part", 1, 11);
    public RitualCraftingWorkbenchPartBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PART, 1)
                .setValue(RitualCraftingWorkbenchBlock.FACING, net.minecraft.core.Direction.SOUTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART, RitualCraftingWorkbenchBlock.FACING);
    }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return RitualWorkbenchStructure.shape(state.getValue(PART), state.getValue(RitualCraftingWorkbenchBlock.FACING), false);
    }
    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return RitualWorkbenchStructure.shape(state.getValue(PART), state.getValue(RitualCraftingWorkbenchBlock.FACING), true);
    }
    @Override protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) { return Shapes.empty(); }
    @Override protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) { return 0; }
    @Override protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) { return true; }
    @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(ModItems.RITUAL_CRAFTING_WORKBENCH.get());
    }
    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
            BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        RitualCraftingWorkbenchBlock.open(level, RitualWorkbenchStructure.anchor(pos, state), player);
        return ItemInteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        RitualCraftingWorkbenchBlock.open(level, RitualWorkbenchStructure.anchor(pos, state), player);
        return InteractionResult.SUCCESS;
    }
    private static void destroyAnchor(Level level, BlockPos pos, BlockState state, boolean drops) {
        BlockPos anchor = RitualWorkbenchStructure.anchor(pos, state);
        BlockState root = level.getBlockState(anchor);
        if (root.is(ModBlocks.RITUAL_CRAFTING_WORKBENCH.get())
                && root.getValue(RitualCraftingWorkbenchBlock.FACING) == state.getValue(RitualCraftingWorkbenchBlock.FACING))
            level.destroyBlock(anchor, drops);
    }
    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) destroyAnchor(level, pos, state, !player.isCreative());
        return super.playerWillDestroy(level, pos, state, player);
    }
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moved) {
        if (!state.is(replacement.getBlock()) && !level.isClientSide) destroyAnchor(level, pos, state, true);
        super.onRemove(state, level, pos, replacement, moved);
    }
}
