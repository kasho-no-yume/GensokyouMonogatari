package com.bitsson.gensokyou.bamboo.mixin;

import com.bitsson.gensokyou.bamboo.BambooFog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.renderer.PortalRenderer;

import java.util.function.Supplier;

@Mixin(value = PortalRenderer.class, remap = false)
abstract class FoldCullMixin {
    @Inject(method = "shouldSkipRenderingPortal", at = @At("HEAD"), cancellable = true)
    private static void skipFogged(Portal portal, Supplier<Frustum> frustum, CallbackInfoReturnable<Boolean> cir) {
        if (BambooFog.obscured(portal, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()))
            cir.setReturnValue(true);
    }
}
