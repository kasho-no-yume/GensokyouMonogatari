package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import java.util.UUID;

public record MigrationPromptPayload(BlockPos pos, UUID nonce) implements CustomPacketPayload {
    public static final Type<MigrationPromptPayload> TYPE = new Type<>(Gensokyou.id("migration_prompt"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MigrationPromptPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> { buffer.writeBlockPos(payload.pos()); buffer.writeUUID(payload.nonce()); },
            buffer -> new MigrationPromptPayload(buffer.readBlockPos(), buffer.readUUID()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
