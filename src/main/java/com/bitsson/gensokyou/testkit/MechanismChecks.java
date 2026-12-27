package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.registry.LandmarkBlocks;
import com.bitsson.gensokyou.registry.MechanismBlocks;
import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeDungeonBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Integration probes run in disposable worlds, with actual registered blocks and survival clicks. */
final class MechanismChecks {
    private MechanismChecks() {}

    static void verify(ServerLevel level, ServerPlayer player, BlockPos pos, Block seal) {
        for (var block : MechanismBlocks.all()) checkProperties(level, pos, block);
        checkProperties(level, pos, TreeDungeonBlocks.WATER_DIAL.get());
        checkProperties(level, pos, TreeDungeonBlocks.MAIN_REWARD.get());
        checkProperties(level, pos, TreeDungeonBlocks.SIDE_REWARD.get());
        var original = level.getBlockState(pos);
        if (!original.is(seal)) throw new AssertionError("Missing seal at " + pos);
        player.setPos(Vec3.atBottomCenterOf(pos.south(2).below()));
        try {
            for (var wrong : new Block[]{LandmarkBlocks.LAMP.get(), MechanismBlocks.eienteiKey("compass"), MechanismBlocks.scarletKey("gear")}) {
                level.setBlock(pos, wrong.defaultBlockState(), Block.UPDATE_CLIENTS);
                var result = player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false));
                if (result.consumesAction()) throw new AssertionError("False seal: " + wrong);
            }
        } finally {
            level.setBlock(pos, original, Block.UPDATE_CLIENTS);
        }
    }

    private static void checkProperties(ServerLevel level, BlockPos pos, Block block) {
        var state = block.defaultBlockState();
        if (state.getDestroySpeed(level, pos) >= 0 || state.getPistonPushReaction() != PushReaction.BLOCK)
            throw new AssertionError("Breakable or movable mechanism: " + block);
    }
}
