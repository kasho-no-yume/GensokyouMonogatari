package com.bitsson.gensokyou.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/** A container-face marker stored directly on a job marker item stack. */
public record JobMarker(ResourceLocation dimension, BlockPos pos, Direction face) {
    public static final Codec<JobMarker> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    ResourceLocation.CODEC.fieldOf("dimension").forGetter(JobMarker::dimension),
                    BlockPos.CODEC.fieldOf("pos").forGetter(JobMarker::pos),
                    Direction.CODEC.fieldOf("face").forGetter(JobMarker::face)
            ).apply(instance, JobMarker::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, JobMarker> STREAM_CODEC =
            StreamCodec.composite(
                    ResourceLocation.STREAM_CODEC, JobMarker::dimension,
                    BlockPos.STREAM_CODEC, JobMarker::pos,
                    Direction.STREAM_CODEC, JobMarker::face,
                    JobMarker::new);

    public JobMarker {
        pos = pos.immutable();
    }
}
