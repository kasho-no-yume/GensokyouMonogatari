package com.bitsson.gensokyou.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Unlike a distance threshold this catches even a short teleport acknowledged between two server ticks. */
@Mixin(ServerGamePacketListenerImpl.class)
public interface InverseRainTeleportAccessor {
    @Accessor("awaitingTeleport")
    int gensokyou$teleportSequence();
}
