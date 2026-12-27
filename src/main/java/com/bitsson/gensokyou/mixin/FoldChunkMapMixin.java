package com.bitsson.gensokyou.mixin;

import com.bitsson.gensokyou.bamboo.FoldWatch;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkMap.class)
abstract class FoldChunkMapMixin {
    // A remote column entering ordinary view has already been delivered. Re-queueing it
    // would make isChunkTracked false and unpair its players for a frame at the crossing.
    @Inject(method = "markChunkPendingToSend(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/ChunkPos;)V", at = @At("HEAD"), cancellable = true)
    private void bamboo$handoff(ServerPlayer player, ChunkPos pos, CallbackInfo ci) {
        if (FoldWatch.watches(player, pos.x, pos.z)) ci.cancel();
    }

    @Inject(method = "isChunkTracked", at = @At("RETURN"), cancellable = true)
    private void bamboo$tracked(ServerPlayer player, int x, int z, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() && FoldWatch.watches(player, x, z)
                && !player.connection.chunkSender.isPending(ChunkPos.asLong(x, z))) cir.setReturnValue(true);
    }

    @Inject(method = "dropChunk", at = @At("HEAD"), cancellable = true)
    private static void bamboo$retain(ServerPlayer player, ChunkPos pos, CallbackInfo ci) {
        if (FoldWatch.watches(player, pos.x, pos.z)) ci.cancel();
    }
}
