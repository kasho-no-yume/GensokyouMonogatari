package com.bitsson.gensokyou.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.UUID;

/** Stable identity and visual variant seed carried by an orchestration doll item. */
public record DollIdentity(UUID id, long appearanceSeed) {
    public static final Codec<DollIdentity> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(DollIdentity::id),
            Codec.LONG.fieldOf("appearance_seed").forGetter(DollIdentity::appearanceSeed)
    ).apply(instance, DollIdentity::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, DollIdentity> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, DollIdentity::id,
            ByteBufCodecs.VAR_LONG, DollIdentity::appearanceSeed,
            DollIdentity::new);
}
