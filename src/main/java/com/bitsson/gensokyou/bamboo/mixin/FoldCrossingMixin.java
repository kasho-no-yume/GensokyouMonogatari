package com.bitsson.gensokyou.bamboo.mixin;

import com.bitsson.gensokyou.bamboo.FoldFace;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.teleportation.TeleportationUtil;

/** Use the exact horizontal cut rather than the rounded quaternion projection of a 60M-high rectangle. */
@Mixin(value = TeleportationUtil.class, remap = false)
abstract class FoldCrossingMixin {
    @Inject(method = "checkStaticTeleportation", at = @At("HEAD"), cancellable = true)
    private static void cross(Portal portal, Vec3 last, Vec3 now, Vec3 lastTick, Vec3 thisTick,
                              CallbackInfoReturnable<TeleportationUtil.Teleportation> cir) {
        if (!FoldFace.matches(portal)) return;
        double t = new FoldFace(portal).geometry().fraction(last.x, last.z, now.x, now.z);
        if (!Double.isFinite(t)) {
            cir.setReturnValue(null);
            return;
        }
        var hit = last.lerp(now, t);
        var state = portal.getPortalState();
        cir.setReturnValue(new TeleportationUtil.Teleportation(false, portal, last, now,
                portal.transformFromWorldToPortalLocal(last), portal.transformFromWorldToPortalLocal(now),
                portal.transformFromWorldToPortalLocal(hit), t, hit, portal.getNormal(), state, state, state, state, state,
                TeleportationUtil.PortalPointVelocity.ZERO, portal.transformPoint(hit),
                portal.transformPoint(lastTick), portal.transformPoint(thisTick)));
    }
}
