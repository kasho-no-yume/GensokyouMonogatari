package com.bitsson.gensokyou.network;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ForestTelescopePayloadTest {
    @Test
    void serverSnapshotRoundTripsBothRemoteTargetAndEmptyLens() {
        for (Optional<BlockPos> target : java.util.List.of(
                Optional.of(new BlockPos(-15_000, 74, 16_000)), Optional.<BlockPos>empty())) {
            var packet = new ForestTelescopePayload(ResourceLocation.parse("gensokyou:gensokyo"),
                    new BlockPos(37, 84, -78), target);
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
            try {
                ForestTelescopePayload.STREAM_CODEC.encode(buffer, packet);
                assertEquals(packet, ForestTelescopePayload.STREAM_CODEC.decode(buffer));
                assertEquals(0, buffer.readableBytes());
            } finally {
                buffer.release();
            }
        }
    }
}
