package com.bitsson.gensokyou.block;

import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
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
public final class ModelRitualPartBlock extends Block implements net.minecraft.world.level.block.EntityBlock {
    public ModelRitualPartBlock(Properties properties) {
        // Dynamic collision geometry still needs the legacy solid flag to resist fluid replacement.
        super(properties.forceSolidOn());
        registerDefaultState(defaultBlockState().setValue(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.FACING, net.minecraft.core.Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.FACING);
    }
    @Override
    protected void tick(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos,
                        net.minecraft.util.RandomSource random) {
        com.bitsson.gensokyou.ritual.model.YumewatariDeckRepair.removeObsoletePart(level, pos);
    }
    @Override public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, net.minecraft.world.entity.Entity entity) { return false; }
    @Override public ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader level, BlockPos pos, BlockState state) {
        var link = ModelRitualAssembly.link(level, pos);
        if (link != null && (link.layout().cells().get(link.offset()).slot() >= 0 || !link.layout().cells().get(link.offset()).offeringHits().isEmpty()))
            return new ItemStack(com.bitsson.gensokyou.registry.ModItems.RITUAL_PEDESTAL_ITEM.get());
        return link == null ? ItemStack.EMPTY : link.layout().coreStack();
    }

    @Override public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new com.bitsson.gensokyou.block.entity.ModelRitualPartBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos,
                                  CollisionContext context) {
        return ModelRitualAssembly.shape(level, pos);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                           CollisionContext context) {
        return ModelRitualAssembly.collisionShape(level, pos);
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
        BlockPos offset = ModelRitualAssembly.offsetAt(level, pos);
        if (offset != null && ModelRitualAssembly.core(level, pos) == null) return ItemInteractionResult.FAIL;
        BlockPos pedestalPos = ModelRitualAssembly.pedestalAt(level, pos, hitResult.getLocation());
        if (offset != null && pedestalPos == null) {
            BlockPos anchor = pos.subtract(offset);
            return level.getBlockState(anchor).useItemOn(stack, level, player, hand, hitResult.withPosition(anchor));
        }
        if (offset == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        if (pedestalPos == null || ModelRitualAssembly.core(level, pos) == null) return ItemInteractionResult.FAIL;
        if (level.getBlockEntity(pedestalPos) instanceof RitualPedestalBlockEntity) {
            RitualPedestalBlock.handleInteraction(level, pedestalPos, player, stack);
        }
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        BlockPos offset = ModelRitualAssembly.offsetAt(level, pos);
        if (offset != null && ModelRitualAssembly.core(level, pos) == null) return InteractionResult.FAIL;
        BlockPos pedestalPos = ModelRitualAssembly.pedestalAt(level, pos, hitResult.getLocation());
        if (offset != null && pedestalPos == null) {
            BlockPos anchor = pos.subtract(offset);
            return level.getBlockState(anchor).useWithoutItem(level, player, hitResult.withPosition(anchor));
        }
        if (offset == null) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            if (pedestalPos == null || ModelRitualAssembly.core(level, pos) == null) return InteractionResult.FAIL;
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

}
