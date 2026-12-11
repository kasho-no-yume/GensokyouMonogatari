package com.bitsson.gensokyou.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Ritual pedestal behavior/BE with monument-wide teardown on independent removal. */
public final class ModelRitualPedestalBlock extends RitualPedestalBlock {
    public ModelRitualPedestalBlock(Properties properties) {
        // Protect the real offering inventory when fluids reach this dynamic-shape proxy.
        super(properties.forceSolidOn());
        registerDefaultState(defaultBlockState().setValue(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.FACING, Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.FACING);
    }
    @Override public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, net.minecraft.world.entity.Entity entity) { return false; }
    @Override public net.minecraft.world.item.ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader level, BlockPos pos, BlockState state) {
        return new net.minecraft.world.item.ItemStack(com.bitsson.gensokyou.registry.ModItems.RITUAL_PEDESTAL_ITEM.get());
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

    // Lighting runs off-thread, including while ownership BEs are being unloaded.
    // Like the other invisible model proxies, it must never resolve the assembly.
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
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state,
            Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        var link = ModelRitualAssembly.link(level, pos);
        if (stack.is(Items.CANDLE) && hit.getDirection() == Direction.UP && link != null
                && link.layout().pattern().equals(com.bitsson.gensokyou.ritual.RitualBehaviors.BOUSEN)
                && link.layout().cells().get(link.offset()).slot() >= 0) {
            // Run the vanilla candle item against this real support block, placing above it and
            // preserving CandleItem's normal stacking and item-consumption behavior.
            var result = stack.useOn(new UseOnContext(level, player, hand, stack, hit));
            return result.consumesAction() ? ItemInteractionResult.SUCCESS : ItemInteractionResult.FAIL;
        }
        if (link == null || link.layout().cells().get(link.offset()).offeringHits().isEmpty())
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        if (ModelRitualAssembly.core(level, pos) == null) return ItemInteractionResult.FAIL;
        var target = ModelRitualAssembly.pedestalAt(level, pos, hit.getLocation());
        if (target == null) {
            var anchor = link.anchor(pos);
            return level.getBlockState(anchor).useItemOn(stack, level, player, hand, hit.withPosition(anchor));
        }
        if (!level.isClientSide && ModelRitualAssembly.core(level, pos) != null) handleInteraction(level, target, player, stack);
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        var link = ModelRitualAssembly.link(level, pos);
        if (link == null || link.layout().cells().get(link.offset()).offeringHits().isEmpty())
            return super.useWithoutItem(state, level, pos, player, hit);
        if (ModelRitualAssembly.core(level, pos) == null) return InteractionResult.FAIL;
        var target = ModelRitualAssembly.pedestalAt(level, pos, hit.getLocation());
        if (target == null) {
            var anchor = link.anchor(pos);
            return level.getBlockState(anchor).useWithoutItem(level, player, hit.withPosition(anchor));
        }
        if (!level.isClientSide && ModelRitualAssembly.core(level, pos) != null) handleInteraction(level, target, player, ItemStack.EMPTY);
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos,
                            BlockState newState, boolean movedByPiston) {
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
