package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.ritual.migration.RitualMigration;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.UUID;

public record MigrationConfirmPayload(BlockPos pos, UUID nonce, boolean accepted) implements CustomPacketPayload {
    public static final Type<MigrationConfirmPayload> TYPE = new Type<>(Gensokyou.id("migration_confirm"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MigrationConfirmPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> { buffer.writeBlockPos(payload.pos()); buffer.writeUUID(payload.nonce()); buffer.writeBoolean(payload.accepted()); },
            buffer -> new MigrationConfirmPayload(buffer.readBlockPos(), buffer.readUUID(), buffer.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    public static void handle(MigrationConfirmPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) RitualMigration.confirm(player, payload.pos(), payload.nonce(), payload.accepted());
        });
    }
}
