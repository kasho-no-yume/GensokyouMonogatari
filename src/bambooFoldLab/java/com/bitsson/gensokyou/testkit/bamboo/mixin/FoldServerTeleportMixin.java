package com.bitsson.gensokyou.testkit.bamboo.mixin;

import com.bitsson.gensokyou.testkit.bamboo.FoldFace;
import com.bitsson.gensokyou.testkit.bamboo.FoldGate;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.teleportation.ServerTeleportationManager;

@Mixin(value = ServerTeleportationManager.class, remap = false)
abstract class FoldServerTeleportMixin {
    @Inject(method = "validatePlayerTeleportationAndGetReason", at = @At("RETURN"), cancellable = true)
    private void checkFold(ServerPlayer player, ResourceKey<Level> dimension, Vec3 before, Portal portal,
                           CallbackInfoReturnable<String> cir) {
        if (cir.getReturnValue() != null || !FoldFace.matches(portal)) return;
        FoldFace face = FoldFace.crossing(player.level(), player.position(), before);
        if (face == null || face.portal() != portal || !FoldGate.ready(player, face)) {
            cir.setReturnValue("Unconfirmed fold or wrong crossing");
        }
    }
}
