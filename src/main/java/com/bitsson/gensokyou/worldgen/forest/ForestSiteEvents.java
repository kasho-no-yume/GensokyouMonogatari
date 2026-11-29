package com.bitsson.gensokyou.worldgen.forest;

import net.minecraft.core.Direction;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Protect coordinates, not block identities: real ritual materials remain recognizable and usable. */
@EventBusSubscriber(modid = "gensokyou")
public final class ForestSiteEvents {
    private ForestSiteEvents() {}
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
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player);
    }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player);
    }
    private static void sync(ServerPlayer player) {
        var sites = ForestSites.existing(player.serverLevel()); if (sites != null) sites.sync(player);
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) ForestSites.forget(level);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { ForestSites.clear(); }

    @SubscribeEvent public static void breaking(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && !event.getPlayer().hasInfiniteMaterials()
                && ForestSites.isProtected(level, event.getPos())) event.setCanceled(true);
    }
    @SubscribeEvent public static void placing(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || event.getEntity() instanceof ServerPlayer player && player.hasInfiniteMaterials()) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            if (multi.getReplacedBlockSnapshots().stream().anyMatch(s -> ForestSites.isProtected(level, s.getPos()))) event.setCanceled(true);
        } else if (ForestSites.isProtected(level, event.getPos())) event.setCanceled(true);
    }
    @SubscribeEvent public static void explosion(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level) event.getAffectedBlocks().removeIf(p -> ForestSites.isProtected(level, p));
    }
    @SubscribeEvent public static void piston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (ForestSites.isProtected(level, event.getPos()) || ForestSites.isProtected(level, event.getFaceOffsetPos())) {
            event.setCanceled(true); return;
        }
        var helper = event.getStructureHelper();
        if (helper == null || !helper.resolve()) return;
        Direction movement = event.getPistonMoveType().isExtend ? event.getDirection() : event.getDirection().getOpposite();
        if (helper.getToPush().stream().anyMatch(p -> ForestSites.isProtected(level, p) || ForestSites.isProtected(level, p.relative(movement)))
                || helper.getToDestroy().stream().anyMatch(p -> ForestSites.isProtected(level, p))) event.setCanceled(true);
    }
    @SubscribeEvent public static void tool(BlockEvent.BlockToolModificationEvent event) {
        if (event.getLevel() instanceof ServerLevel level && ForestSites.isProtected(level, event.getPos())
                && (event.getPlayer() == null || !event.getPlayer().hasInfiniteMaterials())) event.setCanceled(true);
    }
    @SubscribeEvent public static void fluid(BlockEvent.FluidPlaceBlockEvent event) {
        if (event.getLevel() instanceof ServerLevel level && ForestSites.isProtected(level, event.getPos())) event.setCanceled(true);
    }
    @SubscribeEvent public static void trample(BlockEvent.FarmlandTrampleEvent event) {
        if (event.getLevel() instanceof ServerLevel level && ForestSites.isProtected(level, event.getPos())) event.setCanceled(true);
    }
}
