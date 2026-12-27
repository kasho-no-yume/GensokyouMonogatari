package com.bitsson.gensokyou.bamboo.mixin;

import com.bitsson.gensokyou.bamboo.FoldFace;
import com.bitsson.gensokyou.worldgen.bamboo.BambooGrove;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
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

import java.util.HashSet;
import java.util.LinkedHashSet;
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
        var plan = BambooGrove.plan(player.serverLevel());
        if (plan != null) {
            // Only this observer's first visible exits, even when another player is on the
            // far side of a wall. Put the approaching exit first in IP's send queue.
            var nearby = new HashSet<Integer>();
            double x = player.getX(), z = player.getZ();
            plan.forEachExit(x, z, 36, nearby::add);
            var urgent = new LinkedHashSet<ChunkPos>();
            var visible = new LinkedHashSet<ChunkPos>();
            // Warm at most one extra exit along the real path. Never fan out recursively
            // across all destinations. Limit the prediction even after a large position jump.
            double speed = velocity.horizontalDistance();
            if (speed > 0.01) {
                double lead = Math.clamp(ticks * speed, 48, 96) / speed;
                var path = plan.trace(new BambooPlan.Point(x, z), velocity.x * lead, velocity.z * lead);
                for (int i = 0; i < Math.min(2, path.crossings().size()); i++) {
                    urgent.addAll(FoldFace.columns(path.crossings().get(i).face(), false));
                }
            }
            for (int index : nearby) {
                var face = plan.faces().get(index);
                // A radius-one mesh ring around the outgoing column includes its backing
                // column. The opposite side of the cut is prepared by its own observer.
                (face.near(x, z, 8) ? urgent : visible).addAll(FoldFace.columns(face, false));
            }
            urgent.addAll(visible);
            for (var dest : urgent) loaders.accept(new ChunkLoader(player.level().dimension(), dest.x, dest.z, 1));
        }
        for (var portal : GlobalPortalStorage.getGlobalPortals(player.level())) {
            if (!FoldFace.TAG.equals(portal.portalTag)) continue;
            var face = new FoldFace(portal);
            if (!face.nearby(player.position())) continue;
            if (portal.getDistanceToNearestPointInPortal(player.position()) > 64
                    && portal.getDistanceToNearestPointInPortal(ahead) > 48
                    && !Double.isFinite(face.geometry().fraction(player.getX(), player.getZ(), ahead.x, ahead.z))) continue;
            for (var dest : face.columns(false)) loaders.accept(new ChunkLoader(portal.getDestDim(), dest.x, dest.z, 1));
        }
    }
}
