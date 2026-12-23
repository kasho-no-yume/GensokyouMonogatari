package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.network.ModNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.CompiledSection;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import qouteall.imm_ptl.core.ducks.IEWorldRenderer;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;
import qouteall.imm_ptl.core.render.ImmPtlViewArea;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class FoldClientGate {
    private static final Map<UUID, Window> WINDOWS = new HashMap<>();
    private static final double SAFETY_DISTANCE = 4;

    private FoldClientGate() {}

    private static final class Window {
        FoldGate.View view;
        int received;
        int since;
        int sent = -1;
        int confirmed = -1;
    }

    static void receive(FoldGate.View view, int now) {
        Window window = WINDOWS.computeIfAbsent(view.face(), id -> new Window());
        if (window.view != null && view.tick() <= window.view.tick()) return;
        if (window.view == null || !window.view.players().equals(view.players())) {
            window.since = view.tick();
            window.confirmed = -1;
        }
        window.view = view;
        window.received = now;
    }

    static void confirm(FoldGate.Ready ready) {
        Window window = WINDOWS.get(ready.face());
        // A round trip may take longer than the interval between two views.
        if (window != null && ready.tick() >= window.since && ready.tick() <= window.sent) {
            window.confirmed = Math.max(window.confirmed, ready.tick());
        }
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        WINDOWS.clear();
    }

    @SubscribeEvent
    public static void prepare(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        WINDOWS.values().removeIf(w -> mc.player.tickCount - w.received > FoldGate.LIFETIME);
        for (Portal portal : GlobalPortalStorage.getGlobalPortals(mc.level)) {
            if (!FoldFace.matches(portal)) continue;
            FoldFace face = new FoldFace(portal);
            Window w = WINDOWS.get(portal.getUUID());
            if (w == null || !face.nearby(mc.player.position())) continue;
            if (!drawable(mc, face, w, true)) {
                w.confirmed = -1;
                w.since = Math.max(w.since, w.sent + 1);
            } else if (w.sent != w.view.tick()) {
                w.sent = w.view.tick();
                ModNetworking.sendToServer(new FoldGate.Ready(portal.getUUID(), w.sent));
            }
        }
    }

    private static boolean drawable(Minecraft mc, FoldFace face, Window window, boolean prewarm) {
        var source = mc.level.getChunkSource();
        var columns = face.columns(false);
        for (var behind : face.columns(true)) if (!source.hasChunk(behind.x, behind.z)) return false;
        // The vanilla section lookup wraps by the active camera's view distance. Fetch the actual IP column.
        if (!(((IEWorldRenderer) mc.levelRenderer).ip_getBuiltChunkStorage() instanceof ImmPtlViewArea area)) return false;
        boolean drawable = true;
        for (var dest : columns) {
            if (!source.hasChunk(dest.x, dest.z)) return false;
            drawable &= drawableColumn(mc, dest, area, prewarm);
        }
        for (int id : window.view.players()) {
            if (!(mc.level.getEntity(id) instanceof RemotePlayer peer) || peer.isRemoved() || !columns.contains(peer.chunkPosition())) return false;
        }
        return drawable;
    }

    private static boolean drawableColumn(Minecraft mc, ChunkPos dest, ImmPtlViewArea area, boolean prewarm) {
        boolean drawable = true;
        var chunk = mc.level.getChunk(dest.x, dest.z);
        int eye = SectionPos.blockToSectionCoord(mc.player.getBlockY());
        int ground = SectionPos.blockToSectionCoord(80);
        for (int y = chunk.getMinSection(); y < chunk.getMaxSection(); y++) {
            if (Math.abs(y - ground) > 1 && Math.abs(y - eye) > 1) continue;
            if (chunk.getSection(chunk.getSectionIndexFromSectionY(y)).hasOnlyAir()) continue;
            var section = prewarm ? area.rawFetch(dest.x, y, dest.z, System.nanoTime()) : area.rawGet(dest.x, y, dest.z);
            if (section == null || section.getCompiled() == CompiledSection.UNCOMPILED) {
                drawable = false;
                if (prewarm && section != null && section.isDirty() && section.hasAllNeighbors()) {
                    section.rebuildSectionAsync(mc.levelRenderer.getSectionRenderDispatcher(), new RenderRegionCache());
                    section.setNotDirty();
                }
            }
        }
        return drawable;
    }

    public static boolean ready(FoldFace face) {
        Minecraft mc = Minecraft.getInstance();
        Window w = WINDOWS.get(face.portal().getUUID());
        return w != null && w.confirmed >= 0 && w.view.tick() - w.confirmed + mc.player.tickCount - w.received < FoldGate.LIFETIME
                && drawable(mc, face, w, false);
    }

    /** Hold only the component into a cut. A player can strafe, fly up or retreat while waiting. */
    public static Vec3 limit(LocalPlayer player, Vec3 move) {
        if (move.x == 0 && move.z == 0) return move;
        Vec3 from = player.position();
        Vec3 to = from.add(move);
        FoldFace face = FoldFace.crossing(player.level(), from, to);
        if (face == null) {
            face = FoldFace.crossing(player.level(), to, to.add(move.scale(SAFETY_DISTANCE / move.horizontalDistance())));
        }
        if (face == null || ready(face)) return move;
        double safe = Math.max(0, face.distance(from) - SAFETY_DISTANCE);
        double component = face.normal(move);
        double allowed = Math.copySign(Math.min(safe, Math.abs(component)), component);
        return face.xAxis() ? new Vec3(allowed, move.y, move.z) : new Vec3(move.x, move.y, allowed);
    }
}
