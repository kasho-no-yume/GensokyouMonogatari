package com.bitsson.gensokyou.testkit.bamboo.mixin;

import com.bitsson.gensokyou.testkit.bamboo.FoldFace;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.collision.PortalCollisionHandler;
import qouteall.imm_ptl.core.portal.Portal;

import java.util.List;

@Mixin(value = PortalCollisionHandler.class, remap = false)
abstract class FoldCollisionMixin {
    @Inject(method = "processThisSideCollisionShape", at = @At("RETURN"), cancellable = true)
    private static void clipFlushShapes(VoxelShape original, List<Portal> faces, CallbackInfoReturnable<VoxelShape> cir) {
        VoxelShape shape = cir.getReturnValue();
        for (Portal portal : faces) {
            if (shape == null || shape.isEmpty()) break;
            if (FoldFace.matches(portal)) shape = new FoldFace(portal).clip(shape);
        }
        if (shape != cir.getReturnValue()) cir.setReturnValue(shape);
    }
}
