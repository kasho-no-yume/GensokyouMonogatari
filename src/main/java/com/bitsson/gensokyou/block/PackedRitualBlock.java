package com.bitsson.gensokyou.block;

import com.bitsson.gensokyou.block.entity.PackedRitualBlockEntity;
import com.bitsson.gensokyou.registry.ModDataComponents;
import com.bitsson.gensokyou.network.ModNetworking;
import com.bitsson.gensokyou.ritual.migration.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

public final class PackedRitualBlock extends Block implements EntityBlock {
    /** Zero preserves the legacy package; model previews use their tier's existing core frame. */
    public static final IntegerProperty MODEL_TIER = IntegerProperty.create("model_tier", 0, 5);
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty MODEL_CORE =
            net.minecraft.world.level.block.state.properties.BooleanProperty.create("model_core");

    public PackedRitualBlock(Properties properties) {
        super(properties.noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(MODEL_TIER, 0).setValue(MODEL_CORE, false)
                .setValue(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.FACING, net.minecraft.core.Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MODEL_TIER, MODEL_CORE, com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.FACING);
    }
    @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) {
        return defaultBlockState().setValue(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.FACING,
                context.getHorizontalDirection().getOpposite());
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new PackedRitualBlockEntity(pos, state); }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return !state.getValue(MODEL_CORE) && state.getValue(MODEL_TIER) == 0 ? super.getShape(state, level, pos, context)
                : com.bitsson.gensokyou.registry.ModBlocks.RITUAL_CORE.get().defaultBlockState().getShape(level, pos, context);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return !state.getValue(MODEL_CORE) && state.getValue(MODEL_TIER) == 0 ? super.getCollisionShape(state, level, pos, context)
                : com.bitsson.gensokyou.registry.ModBlocks.RITUAL_CORE.get().defaultBlockState().getCollisionShape(level, pos, context);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.getBlockEntity(pos) instanceof PackedRitualBlockEntity packed) {
            var layout = com.bitsson.gensokyou.item.ModelRitualCoreItem.layout(stack);
            if (layout != null) packed.setFreshLayout(layout);
            else packed.setToken(stack.get(ModDataComponents.RITUAL_MIGRATION.get()), stack.get(ModDataComponents.MODEL_RITUAL_LAYOUT.get()));
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        useWithoutItem(state, level, pos, player, hit);
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof PackedRitualBlockEntity packed) {
            if (packed.token() != null) RitualMigration.use(server, pos, packed.token());
            else RitualMigration.useFresh(server, pos, packed);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel serverLevel) {
            ModNetworking.clearMigrationConflicts(serverLevel, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof PackedRitualBlockEntity packed) {
            ItemStack stack = packed.packageStack();
            return stack.isEmpty() ? List.of() : List.of(stack);
        }
        return List.of();
    }
}
