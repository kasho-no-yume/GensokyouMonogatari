package com.bitsson.gensokyou.bamboo.mixin;

import com.bitsson.gensokyou.bamboo.FoldFace;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.Redirect;
import qouteall.imm_ptl.core.chunk_loading.ChunkLoader;
import qouteall.imm_ptl.core.chunk_loading.ChunkVisibility;
import qouteall.imm_ptl.core.chunk_loading.ImmPtlChunkTracking;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;
import qouteall.imm_ptl.core.portal.Portal;

import java.util.List;
import java.util.function.Consumer;

@Mixin(value = ChunkVisibility.class, remap = false)
abstract class FoldPrefetchMixin {
    // IP scans global portals in a 4096-block radius and recursively creates more loaders. A grove
    // cut is visible for at most 32 blocks. Supply only the direct near-field loaders below.
    @Redirect(method = "getNearbyPortals", at = @At(value = "INVOKE", target =
            "Lqouteall/imm_ptl/core/portal/global_portals/GlobalPortalStorage;getGlobalPortals(Lnet/minecraft/world/level/Level;)Ljava/util/List;"))
    private static List<Portal> localizeGrove(Level level) {
        var portals = GlobalPortalStorage.getGlobalPortals(level);
        return portals.isEmpty() ? portals : portals.stream().filter(p -> !FoldFace.inGrove(p)).toList();
    }

    // IP normally centers the remote loader on the translated camera, still well behind
    // the cut at speed. Include the exit and mesh neighbors in this observer's normal cycle.
    @Inject(method = "foreachBaseChunkLoaders", at = @At("TAIL"))
    private static void prepareExit(ServerPlayer player, Consumer<ChunkLoader> loaders, CallbackInfo ci) {
        var velocity = player.getKnownMovement();
        double ticks = 2 * ImmPtlChunkTracking.updateInterval + player.connection.latency() / 50.0;
        var ahead = player.position().add(velocity.scale(ticks));
        for (var portal : GlobalPortalStorage.getGlobalPortals(player.level())) {
            if (!FoldFace.matches(portal)) continue;
            var face = new FoldFace(portal);
            if (!face.nearby(player.position())) continue;
            if (portal.getDistanceToNearestPointInPortal(player.position()) > 64
                    && portal.getDistanceToNearestPointInPortal(ahead) > 48
                    && !Double.isFinite(face.geometry().fraction(player.getX(), player.getZ(), ahead.x, ahead.z))) continue;
            // The positive-side loader includes both the exit and its backing column.
            if (FoldFace.inGrove(portal) && face.direction() < 0) continue;
            var columns = face.columns(false);
            for (var dest : columns) {
                int radius = FoldFace.inGrove(portal) ? 2 : 1;
                loaders.accept(new ChunkLoader(portal.getDestDim(), dest.x, dest.z, radius));
            }
        }
    }
}
