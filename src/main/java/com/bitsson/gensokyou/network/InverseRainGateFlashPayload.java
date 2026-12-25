package com.bitsson.gensokyou.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** An empty source or full destination blinks once without advancing the persistent view. */
public record InverseRainGateFlashPayload(BlockPos wheel) implements CustomPacketPayload {
    public static final Type<InverseRainGateFlashPayload> TYPE = new Type<>(ResourceLocation.parse("gensokyou:inverse_rain_gate_flash"));
    public static final StreamCodec<ByteBuf, InverseRainGateFlashPayload> STREAM_CODEC =
            BlockPos.STREAM_CODEC.map(InverseRainGateFlashPayload::new, InverseRainGateFlashPayload::wheel);

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
