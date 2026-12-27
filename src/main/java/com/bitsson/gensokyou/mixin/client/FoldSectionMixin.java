package com.bitsson.gensokyou.mixin.client;

import com.bitsson.gensokyou.bamboo.FoldClient;
import com.bitsson.gensokyou.bamboo.FoldRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class FoldSectionMixin {
    @Inject(method = "renderEntity", at = @At("HEAD"), cancellable = true)
    private void bamboo$peer(Entity entity, double x, double y, double z, float partial, PoseStack stack, MultiBufferSource buffers, CallbackInfo ci) {
        if (entity instanceof RemotePlayer && FoldRenderer.drawsPlayers()) ci.cancel();
    }

    @Inject(method = "addRecentlyCompiledSection", at = @At("HEAD"), cancellable = true)
    private void bamboo$separate(RenderSection section, CallbackInfo ci) {
        if (section.index == -1) ci.cancel(); // not part of the vanilla occlusion graph
    }

    @Inject(method = "setSectionDirty(IIIZ)V", at = @At("HEAD"))
    private void bamboo$dirty(int x, int y, int z, boolean direct, CallbackInfo ci) {
        FoldClient.dirty(x, y, z);
    }
}
