package com.bitsson.gensokyou.worldgen.forest.dungeon;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

public final class TreeWaterDialBlock extends Block {
    public static final IntegerProperty MARK = IntegerProperty.create("mark", 1, 3);

    public TreeWaterDialBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(MARK, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(MARK); }

    private void rotate(BlockState state, Level level, BlockPos pos, Player player) {
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer) || player.isSpectator()) return;
        // The three adjacent dials all find the same cache, without loading its chunk.
        for (int offset = 1; offset <= 3; offset++) {
            BlockPos cachePos = pos.offset(offset, 0, 0);
            if (!server.hasChunkAt(cachePos) || !(server.getBlockEntity(cachePos) instanceof TreeCacheBlockEntity cache)
                    || cache.isMain() || !cache.isDial(pos)) continue;
            if (cache.progress(server).puzzleSolved()) {
                player.displayClientMessage(Component.translatable("message.gensokyou.tree.puzzle_open"), true);
                return;
            }
            int mark = state.getValue(MARK) % 3 + 1;
            server.setBlock(pos, state.setValue(MARK, mark), 3);
            cache.checkPuzzle(server);
            player.displayClientMessage(Component.translatable("message.gensokyou.tree.dial", mark), true);
            return;
        }
        player.displayClientMessage(Component.translatable("message.gensokyou.tree.unloaded"), true);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        rotate(state, level, pos, player);
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        rotate(state, level, pos, player);
        return InteractionResult.SUCCESS;
    }
}
