package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.client.screen.ForestTelescopeScreen;
import com.bitsson.gensokyou.landmark.ForestTelescope.Sight;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Optional;

/** One server-authored snapshot per use; clients cannot submit target coordinates. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public record ForestTelescopePayload(ResourceLocation dimension, BlockPos telescope, Optional<Sight> sight)
        implements CustomPacketPayload {
    public static final Type<ForestTelescopePayload> TYPE = new Type<>(Gensokyou.id("forest_telescope"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ForestTelescopePayload> STREAM_CODEC =
            StreamCodec.composite(ResourceLocation.STREAM_CODEC, ForestTelescopePayload::dimension,
                    BlockPos.STREAM_CODEC, ForestTelescopePayload::telescope,
                    ByteBufCodecs.optional(StreamCodec.composite(BlockPos.STREAM_CODEC, Sight::focus,
                            ByteBufCodecs.BOOL, Sight::inverseRain, Sight::new)), ForestTelescopePayload::sight,
                    ForestTelescopePayload::new);

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("4").playToClient(TYPE, STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ForestTelescopeScreen.open(payload)));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
