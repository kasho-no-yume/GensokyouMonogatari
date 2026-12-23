package com.bitsson.gensokyou.testkit.bamboo.mixin;

import com.bitsson.gensokyou.testkit.bamboo.FoldFace;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class FoldServerMoveMixin {
    @Shadow public ServerPlayer player;

    // The ordinary position packet can arrive before IP's frame-driven crossing packet.
    // Never publish the overshoot in the hidden physical neighbor; IP carries the full endpoint.
    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;updateAwaitingTeleport()Z"), cancellable = true)
    private void keepSourcePosition(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (!packet.hasPosition()) return;
        Vec3 to = new Vec3(packet.getX(0), packet.getY(0), packet.getZ(0));
        FoldFace face = FoldFace.crossing(player.level(), player.position(), to);
        if (face != null && face.distance(to) < 0) ci.cancel();
    }
}
