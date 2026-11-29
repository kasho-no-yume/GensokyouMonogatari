package com.bitsson.gensokyou.block;

import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Invisible per-cell proxy for the monument mesh's picking/collision geometry. */
public final class ChinkonMonumentPartBlock extends Block implements net.minecraft.world.level.block.EntityBlock {
    public ChinkonMonumentPartBlock(Properties properties) {
        super(properties);
    }
    @Override public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, net.minecraft.world.entity.Entity entity) { return false; }
    @Override public ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader level, BlockPos pos, BlockState state) {
        if (ChinkonMonumentAssembly.offeringSlot(level, pos) >= 0) return new ItemStack(com.bitsson.gensokyou.registry.ModItems.RITUAL_PEDESTAL_ITEM.get());
        var link = ChinkonMonumentAssembly.link(level, pos);
        return link == null ? ItemStack.EMPTY : new ItemStack(com.bitsson.gensokyou.registry.ModItems.chinkonModelCores().get(link.layout().level() - 1).get());
    }

    @Override public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new com.bitsson.gensokyou.block.entity.ModelRitualPartBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos,
                                  CollisionContext context) {
        return ChinkonMonumentAssembly.shape(level, pos);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                           CollisionContext context) {
        return getShape(state, level, pos, context);
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return 0;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                                              BlockPos pos, Player player, InteractionHand hand,
                                              BlockHitResult hitResult) {
        BlockPos offset = ChinkonMonumentAssembly.offsetAt(level, pos);
        if (offset != null && ChinkonMonumentAssembly.offeringSlot(level, pos) < 0) {
            BlockPos anchor = pos.subtract(offset);
            return level.getBlockState(anchor).useItemOn(stack, level, player, hand, hitResult.withPosition(anchor));
        }
        if (offset == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        BlockPos pedestalPos = ChinkonMonumentAssembly.pedestalAt(level, pos);
        if (pedestalPos == null || ChinkonMonumentAssembly.core(level, pos) == null) return ItemInteractionResult.FAIL;
        if (level.getBlockEntity(pedestalPos) instanceof RitualPedestalBlockEntity) {
            RitualPedestalBlock.handleInteraction(level, pedestalPos, player, stack);
        }
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        BlockPos offset = ChinkonMonumentAssembly.offsetAt(level, pos);
        if (offset != null && ChinkonMonumentAssembly.offeringSlot(level, pos) < 0) {
            BlockPos anchor = pos.subtract(offset);
            return level.getBlockState(anchor).useWithoutItem(level, player, hitResult.withPosition(anchor));
        }
        if (offset == null) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            BlockPos pedestalPos = ChinkonMonumentAssembly.pedestalAt(level, pos);
            if (pedestalPos == null || ChinkonMonumentAssembly.core(level, pos) == null) return InteractionResult.FAIL;
            if (level.getBlockEntity(pedestalPos) instanceof RitualPedestalBlockEntity) {
                RitualPedestalBlock.handleInteraction(level, pedestalPos, player, ItemStack.EMPTY);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos,
                            BlockState newState, boolean movedByPiston) {
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    public static boolean isOfferingTray(BlockPos offset) {
        return offset.getY() == 0 && Math.abs(offset.getX()) == 1 && Math.abs(offset.getZ()) == 1;
    }

    public static boolean isPedestalOffset(BlockPos offset) {
        return offset.getY() == 1 && Math.abs(offset.getX()) == 1 && Math.abs(offset.getZ()) == 1;
    }

}
