package com.bitsson.gensokyou.testkit.bamboo.mixin;

import com.bitsson.gensokyou.testkit.bamboo.FoldFace;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.chunk_loading.ChunkLoader;
import qouteall.imm_ptl.core.chunk_loading.ChunkVisibility;
import qouteall.imm_ptl.core.chunk_loading.ImmPtlChunkTracking;

import java.util.function.Consumer;

@Mixin(value = ChunkVisibility.class, remap = false)
abstract class FoldPrefetchMixin {
    // IP normally centers the remote loader on the translated camera, still well behind
    // the cut at speed. Include the exit and mesh neighbors in this observer's normal cycle.
    @Inject(method = "foreachBaseChunkLoaders", at = @At("TAIL"))
    private static void prepareExit(ServerPlayer player, Consumer<ChunkLoader> loaders, CallbackInfo ci) {
        var velocity = player.getKnownMovement();
        if (velocity.x == 0) return;
        double ticks = 2 * ImmPtlChunkTracking.updateInterval + player.connection.latency() / 50.0;
        var face = FoldFace.crossing(player.level(), player.position(), player.position().add(velocity.scale(ticks)));
        if (face == null || !face.nearby(player.position())) return;
        var dest = face.destination();
        loaders.accept(new ChunkLoader(face.portal().getDestDim(), dest.x, dest.z, 1));
    }
}
