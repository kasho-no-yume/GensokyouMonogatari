package com.bitsson.gensokyou.mixin;

import com.bitsson.gensokyou.bamboo.FoldWatch;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
abstract class FoldTrackedPlayerMixin {
    @Shadow @Final Entity entity;

    // Only substitute the distance test. Vanilla still owns visibility, pairing and removal.
    @Redirect(method = "updatePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;position()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 bamboo$distance(ServerPlayer observer) {
        return entity instanceof ServerPlayer && FoldWatch.watches(observer, entity.chunkPosition().x, entity.chunkPosition().z)
                ? entity.position() : observer.position();
    }
}
