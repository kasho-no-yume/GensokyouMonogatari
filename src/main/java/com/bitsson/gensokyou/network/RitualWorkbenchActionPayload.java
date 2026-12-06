package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.menu.RitualCraftingWorkbenchMenu;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record RitualWorkbenchActionPayload(int containerId, ResourceLocation recipe, int action) implements CustomPacketPayload {
    public static final Type<RitualWorkbenchActionPayload> TYPE = new Type<>(ResourceLocation.parse("gensokyou:ritual_workbench_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RitualWorkbenchActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RitualWorkbenchActionPayload::containerId,
            ResourceLocation.STREAM_CODEC, RitualWorkbenchActionPayload::recipe,
            ByteBufCodecs.VAR_INT, RitualWorkbenchActionPayload::action, RitualWorkbenchActionPayload::new);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    public static void handle(RitualWorkbenchActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player
                    && player.containerMenu instanceof RitualCraftingWorkbenchMenu menu && menu.containerId == payload.containerId)
                menu.act(player, payload.recipe, payload.action);
        });
    }
}
