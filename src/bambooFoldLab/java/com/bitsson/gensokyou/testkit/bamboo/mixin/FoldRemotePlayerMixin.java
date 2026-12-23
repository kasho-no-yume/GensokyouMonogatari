package com.bitsson.gensokyou.testkit.bamboo.mixin;

import com.bitsson.gensokyou.testkit.bamboo.FoldFace;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.ducks.IEEntity;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;
import qouteall.imm_ptl.core.render.CrossPortalEntityRenderer;

/** Keep the packet codec and lerp target in server coordinates. Only unfold the current interpolation step. */
@Mixin(RemotePlayer.class)
abstract class FoldRemotePlayerMixin extends AbstractClientPlayer {
    @Unique private Portal bamboo$crossed;

    private FoldRemotePlayerMixin(ClientLevel level, GameProfile profile) {
        super(level, profile);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        // IP snaps colliding entities to targets >2 blocks away in LivingEntity.lerpTo.
        // A second packet can arrive between crossing and rebasing, especially when flying backwards.
        if (bamboo$crossed != null || bamboo$mapTarget(new Vec3(x, y, z)) != null) {
            lerpX = x;
            lerpY = y;
            lerpZ = z;
            lerpYRot = yaw;
            lerpXRot = pitch;
            lerpSteps = steps;
        } else {
            super.lerpTo(x, y, z, yaw, pitch, steps);
        }
    }

    @Unique
    private Portal bamboo$mapTarget(Vec3 target) {
        if (position().distanceToSqr(target) <= 16 * 16) return null;
        for (Portal portal : GlobalPortalStorage.getGlobalPortals(level())) {
            if (!FoldFace.matches(portal)) continue;
            Vec3 unfolded = portal.inverseTransformPoint(target);
            if (position().distanceToSqr(unfolded) > 16 * 16) continue;
            FoldFace face = FoldFace.crossing(level(), position(), unfolded);
            if (face != null && face.portal() == portal) return portal;
        }
        return null;
    }

    @Redirect(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/RemotePlayer;lerpPositionAndRotationStep(IDDDDD)V"))
    private void interpolateThroughFold(RemotePlayer player, int steps, double x, double y, double z, double yaw, double pitch) {
        Vec3 target = new Vec3(x, y, z);
        Portal portal = bamboo$mapTarget(target);
        if (portal == null) {
            super.lerpPositionAndRotationStep(steps, x, y, z, yaw, pitch);
            return;
        }
        Vec3 unfolded = portal.inverseTransformPoint(target);
        super.lerpPositionAndRotationStep(steps, unfolded.x, unfolded.y, unfolded.z, yaw, pitch);
        if (new FoldFace(portal).distance(position()) <= 0) {
            // Keep both endpoints on one sheet for every frame of the crossing tick. IP clips
            // this same entity into the two views, even when its box skipped the plane.
            bamboo$crossed = portal;
            ((IEEntity) player).ip_notifyCollidingWithPortal(portal);
            CrossPortalEntityRenderer.onEntityTickClient(player);
        }
    }

    @Inject(method = "aiStep", at = @At("HEAD"))
    private void rebaseAfterCrossing(CallbackInfo ci) {
        if (bamboo$crossed == null) return;
        ((IEEntity) this).ip_clearCollidingPortal();
        McHelper.setPosAndLastTickPos(this, bamboo$crossed.transformPoint(position()),
                bamboo$crossed.transformPoint(McHelper.lastTickPosOf(this)));
        McHelper.updateBoundingBox(this);
        bamboo$crossed = null;
    }
}
