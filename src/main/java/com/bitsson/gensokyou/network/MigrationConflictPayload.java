package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/** S2C: conflict outlines owned by one placed package; an empty position list clears that package's marks. */
public record MigrationConflictPayload(BlockPos source, List<BlockPos> positions) implements CustomPacketPayload {
    public static final Type<MigrationConflictPayload> TYPE = new Type<>(Gensokyou.id("migration_conflict"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MigrationConflictPayload> STREAM_CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, MigrationConflictPayload::source,
                    BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), MigrationConflictPayload::positions,
                    MigrationConflictPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
