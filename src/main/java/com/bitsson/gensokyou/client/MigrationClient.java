package com.bitsson.gensokyou.client;

import com.bitsson.gensokyou.network.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class MigrationClient {
    private MigrationClient() {}
    public static void handle(MigrationPromptPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            Minecraft client = Minecraft.getInstance();
            var previous = client.screen;
            client.setScreen(new ConfirmScreen(accepted -> {
                client.setScreen(previous);
                PacketDistributor.sendToServer(new MigrationConfirmPayload(payload.pos(), payload.nonce(), accepted));
            }, Component.translatable("gui.gensokyou.migration.confirm_title"),
                    Component.translatable("gui.gensokyou.migration.confirm_body"),
                    Component.translatable("gui.gensokyou.migration.force"), Component.translatable("gui.cancel")));
        });
    }
}
