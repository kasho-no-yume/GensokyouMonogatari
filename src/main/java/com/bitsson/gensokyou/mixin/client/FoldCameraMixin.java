package com.bitsson.gensokyou.mixin.client;

import com.bitsson.gensokyou.bamboo.FoldSpace;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class FoldCameraMixin {
    @Shadow protected abstract void setPosition(Vec3 position);
    @Shadow public abstract Vec3 getPosition();

    @Inject(method = "setup", at = @At("TAIL"))
    private void bamboo$eye(BlockGetter level, Entity entity, boolean detached, boolean reverse, float partial, CallbackInfo ci) {
        if (FoldSpace.plan(entity.level()) != null) setPosition(FoldSpace.sample(entity, getPosition()));
    }
}
