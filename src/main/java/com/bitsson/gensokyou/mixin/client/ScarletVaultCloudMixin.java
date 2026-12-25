package com.bitsson.gensokyou.mixin.client;

import com.bitsson.gensokyou.worldgen.scarlet.ScarletMansion;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vanilla's cloud plane at Y=192 cuts through the sealed night sky of the terrace. */
@Mixin(LevelRenderer.class)
abstract class ScarletVaultCloudMixin {
    @Unique private static final BoundingBox gensokyou$terrace = ScarletMansion.arena("remilia");

    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void gensokyou$insideMoonVault(PoseStack pose, Matrix4f view, Matrix4f projection, float partialTick,
                                          double x, double y, double z, CallbackInfo ci) {
        var b = gensokyou$terrace;
        if (x < b.minX() || x >= b.maxX()+1 || z < b.minZ() || z >= b.maxZ()+1 || y < b.minY() || y > b.maxY()+32) return;
        var level = Minecraft.getInstance().level;
        var pos = BlockPos.containing(x, y, z);
        if (level != null && ScarletMansion.protects(level, pos) && !level.canSeeSky(pos)) ci.cancel();
    }
}
