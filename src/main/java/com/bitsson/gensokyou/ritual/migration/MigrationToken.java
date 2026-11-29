package com.bitsson.gensokyou.ritual.migration;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** A compact world-local reference. Inventory never travels over the item component protocol. */
public record MigrationToken(UUID id, ResourceLocation pattern, int level) {
    public static final Codec<MigrationToken> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.xmap(UUID::fromString, UUID::toString).fieldOf("id").forGetter(MigrationToken::id),
            ResourceLocation.CODEC.fieldOf("pattern").forGetter(MigrationToken::pattern),
            Codec.intRange(0, 5).fieldOf("level").forGetter(MigrationToken::level)
    ).apply(instance, MigrationToken::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, MigrationToken> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeUUID(value.id());
                buffer.writeResourceLocation(value.pattern());
                buffer.writeVarInt(value.level());
            }, buffer -> new MigrationToken(buffer.readUUID(), buffer.readResourceLocation(), buffer.readVarInt()));
}
