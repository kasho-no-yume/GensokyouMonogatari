package com.bitsson.gensokyou.mixin.client;

import com.bitsson.gensokyou.bamboo.FoldContact;
import com.bitsson.gensokyou.bamboo.FoldSpace;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
abstract class FoldPickMixin {
    @Inject(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At("RETURN"), cancellable = true)
    private void bamboo$pick(Entity camera, double blocks, double entities, float partial, CallbackInfoReturnable<HitResult> cir) {
        if (!(camera instanceof Player player)) return;
        var hit = FoldContact.pick(player, partial);
        if (hit == null) return;
        var vanilla = cir.getReturnValue();
        if (vanilla.getType() == HitResult.Type.ENTITY && FoldSpace.first(player.level(), player.getEyePosition(partial), vanilla.getLocation()) < 0) return;
        cir.setReturnValue(hit);
    }
}
