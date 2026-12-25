package com.bitsson.gensokyou.worldgen.forest;

import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Lifecycle and client synchronization of the saved forest sites. */
@EventBusSubscriber(modid = "gensokyou")
public final class ForestSiteEvents {
    private ForestSiteEvents() {}
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void wheel(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var site = ForestSites.expedition(player.serverLevel()).orElse(null);
        if (site == null) return;
        int gate = site.wheel(player, event.getPos());
        boolean mainHand = event.getHand() == InteractionHand.MAIN_HAND;
        if (gate < 0 && !site.useStation(player, event.getPos(), mainHand) && !site.useReturn(player, event.getPos(), mainHand)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (gate >= 0 && mainHand) site.turn(player, gate, player.isShiftKeyDown());
    }
    @SubscribeEvent public static void load(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) ForestSites.initialize(level);
    }
    @SubscribeEvent public static void chunk(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var sites = ForestSites.existing(level);
        if (sites == null) return;
        var pos = event.getChunk().getPos();
        // The event can precede FULL promotion and still hold generation locks.
        level.getServer().tell(new TickTask(level.getServer().getTickCount(), () -> sites.enqueue(pos)));
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        for (var level : event.getServer().getAllLevels()) {
            var sites = ForestSites.existing(level); if (sites != null) sites.tick();
        }
    }
    @SubscribeEvent public static void sent(ChunkWatchEvent.Sent event) {
        var sites = ForestSites.existing(event.getLevel());
        if (sites != null) sites.sent(event.getPos());
    }
    @SubscribeEvent public static void unwatch(ChunkWatchEvent.UnWatch event) {
        ForestSites.expedition(event.getLevel()).ifPresent(site -> site.changed(event.getPos()));
    }
    @SubscribeEvent public static void chunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level)
            ForestSites.expedition(level).ifPresent(site -> site.changed(event.getChunk().getPos()));
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player);
    }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var previous = player.serverLevel().getServer().getLevel(event.getFrom());
        if (previous != null) ForestSites.expedition(previous).ifPresent(site -> site.forget(player));
        sync(player);
    }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player)
            ForestSites.expedition(player.serverLevel()).ifPresent(site -> site.forget(player));
    }
    private static void sync(ServerPlayer player) {
        var sites = ForestSites.existing(player.serverLevel()); if (sites != null) sites.sync(player);
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) ForestSites.forget(level);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { ForestSites.clear(); }
}
