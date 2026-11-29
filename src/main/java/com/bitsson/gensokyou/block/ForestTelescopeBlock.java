package com.bitsson.gensokyou.block;

import com.bitsson.gensokyou.landmark.ForestTelescope;
import com.bitsson.gensokyou.network.ForestTelescopePayload;
import com.bitsson.gensokyou.worldgen.forest.ForestSites;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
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
import net.neoforged.neoforge.network.PacketDistributor;

/** The attic's immovable eyepiece; opening it never searches terrain or reads the target chunk. */
public final class ForestTelescopeBlock extends Block {
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(6, 0, 6, 10, 11, 10), Block.box(3, 10, 1, 13, 15, 15));

    public ForestTelescopeBlock(Properties properties) { super(properties); }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos,
                                  CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                                               BlockPos pos, Player player, InteractionHand hand,
                                               BlockHitResult hit) {
        open(level, pos, player);
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                Player player, BlockHitResult hit) {
        open(level, pos, player);
        return InteractionResult.SUCCESS;
    }

    private void open(Level level, BlockPos pos, Player player) {
        if (!(player instanceof ServerPlayer serverPlayer) || !player.isAlive()
                || player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)
                > ForestTelescope.MAX_USE_DISTANCE_SQUARED) return;
        var serverLevel = serverPlayer.serverLevel();
        // getChunkNow is explicitly non-loading; even the local eyepiece must already be present.
        var chunk = serverLevel.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null || !chunk.getBlockState(pos).is(this)) return;
        var target = ForestTelescope.target(pos, site -> ForestSites.origin(serverLevel, site));
        PacketDistributor.sendToPlayer(serverPlayer,
                new ForestTelescopePayload(serverLevel.dimension().location(), pos, target));
    }
}
