package com.bitsson.gensokyou.ritual.doll;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/** Explicit supported work ports. A furnace or arbitrary modded slot is not a plain chest. */
final class DollStorage {
    private DollStorage() {}

    static Container open(ServerLevel level, BlockPos pos, ServerPlayer owner) {
        if (owner.serverLevel() != level || owner.isSpectator() || !owner.mayBuild()
                || !level.hasChunkAt(pos) || !level.mayInteract(owner, pos)) return null;
        if (!(level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity box)
                || box.getLootTable() != null || !box.canOpen(owner)) return null;
        if (box.getClass() == BarrelBlockEntity.class) return box;
        BlockState state = level.getBlockState(pos);
        if (box.getClass() != ChestBlockEntity.class || !(state.getBlock() instanceof ChestBlock chest)) return null;
        if (state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
            if (!level.hasChunkAt(other) || !level.mayInteract(owner, other)
                    || !(level.getBlockEntity(other) instanceof ChestBlockEntity second)
                    || second.getLootTable() != null || !second.canOpen(owner)) return null;
        }
        return ChestBlock.getContainer(chest, state, level, pos, false);
    }
}
