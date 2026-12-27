package com.bitsson.gensokyou.mixin.client;

import com.bitsson.gensokyou.bamboo.FoldSpace;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(RemotePlayer.class)
abstract class FoldInterpolationMixin extends AbstractClientPlayer {
    private FoldInterpolationMixin(ClientLevel level, GameProfile profile) { super(level, profile); }

    @Redirect(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/RemotePlayer;lerpPositionAndRotationStep(IDDDDD)V"))
    private void bamboo$advance(RemotePlayer peer, int steps, double x, double y, double z, double yaw, double pitch) {
        var plan = FoldSpace.plan(level());
        var before = position();
        if (plan == null || before.distanceToSqr(x, y, z) < 8 * 8) {
            super.lerpPositionAndRotationStep(steps, x, y, z, yaw, pitch);
            return;
        }
        Vec3[] target = {new Vec3(x, y, z)};
        plan.forEachExit(before.x, before.z, 16, id -> {
            var f = plan.faces().get(id);
            var local = new Vec3(x - f.dx(), y, z - f.dz());
            if (local.distanceToSqr(before) <= 256 && local.distanceToSqr(before) < target[0].distanceToSqr(before)
                    && FoldSpace.first(level(), before, local) == id) target[0] = local;
        });
        super.lerpPositionAndRotationStep(steps, target[0].x, y, target[0].z, yaw, pitch);
        if (target[0].x != x || target[0].z != z) FoldSpace.rebase(peer, before);
    }
}
