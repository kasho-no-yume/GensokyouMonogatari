package com.bitsson.gensokyou.bamboo.mixin;

import com.bitsson.gensokyou.bamboo.FoldFace;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.block_manipulation.BlockManipulationServer;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;

@Mixin(value = BlockManipulationServer.class, remap = false)
abstract class FoldReachMixin {
    @Inject(method = "canPlayerReach", at = @At("RETURN"), cancellable = true)
    private static void validateFoldTarget(ResourceKey<Level> dimension, ServerPlayer player, BlockPos target,
                                           CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() || GlobalPortalStorage.getGlobalPortals(player.level()).stream().noneMatch(FoldFace::matches)) return;
        var pick = FoldFace.pick(player, 1);
        if (pick == null) {
            if (dimension == player.level().dimension()) {
                Vec3 point = Vec3.atCenterOf(target);
                for (var portal : GlobalPortalStorage.getGlobalPortals(player.level())) {
                    if (FoldFace.matches(portal) && portal.transformPoint(player.position()).distanceToSqr(point) <= 24 * 24) {
                        cir.setReturnValue(false);
                        break;
                    }
                }
            }
            return;
        }
        var context = BlockManipulationServer.REDIRECT_CONTEXT.get();
        cir.setReturnValue(context != null && pick.remote() != null && pick.face().portal().getDestDim() == dimension
                && pick.face().portal().isInteractableBy(player) && pick.remote().getType() == HitResult.Type.BLOCK
                && target.equals(pick.remote().getBlockPos()) && player.serverLevel().mayInteract(player, target)
                && (context.blockHitResult() == null || context.blockHitResult().getDirection() == pick.remote().getDirection()));
    }
}
