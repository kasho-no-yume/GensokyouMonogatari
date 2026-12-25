package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.landmark.ForestTelescope.Sight;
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
        for (Optional<Sight> target : java.util.List.of(Optional.of(new Sight(new BlockPos(-15_000, 149, 16_000), false)),
                Optional.of(new Sight(new BlockPos(-2832, 161, -1008), true)), Optional.<Sight>empty())) {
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
