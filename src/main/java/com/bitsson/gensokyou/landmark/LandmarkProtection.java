package com.bitsson.gensokyou.landmark;

import com.bitsson.gensokyou.worldgen.eientei.Eientei;
import com.bitsson.gensokyou.worldgen.forest.ForestSites;
import com.bitsson.gensokyou.worldgen.scarlet.ScarletMansion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;

/** Protect coordinates, not block identities: chests, rituals and controls remain usable. */
@EventBusSubscriber(modid = "gensokyou")
public final class LandmarkProtection {
    private LandmarkProtection() {}

    public static boolean isProtected(ServerLevel level, BlockPos pos) {
        return com.bitsson.gensokyou.ritual.ferry.SukimaDimension.protectedArea(level, pos)
                || ForestSites.isProtected(level, pos) || ScarletMansion.protects(level, pos) || Eientei.protects(level, pos);
    }

    @SubscribeEvent public static void breaking(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && !event.getPlayer().hasInfiniteMaterials()
                && isProtected(level, event.getPos())) event.setCanceled(true);
    }
    @SubscribeEvent public static void placing(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || event.getEntity() instanceof ServerPlayer player && player.hasInfiniteMaterials()) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            if (multi.getReplacedBlockSnapshots().stream().anyMatch(s -> isProtected(level, s.getPos()))) event.setCanceled(true);
        } else if (isProtected(level, event.getPos())) event.setCanceled(true);
    }
    @SubscribeEvent public static void explosion(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level) event.getAffectedBlocks().removeIf(p -> isProtected(level, p));
    }
    @SubscribeEvent public static void piston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (isProtected(level, event.getPos()) || isProtected(level, event.getFaceOffsetPos())) {
            event.setCanceled(true); return;
        }
        var helper = event.getStructureHelper();
        if (helper == null || !helper.resolve()) return;
        Direction movement = event.getPistonMoveType().isExtend ? event.getDirection() : event.getDirection().getOpposite();
        if (helper.getToPush().stream().anyMatch(p -> isProtected(level, p) || isProtected(level, p.relative(movement)))
                || helper.getToDestroy().stream().anyMatch(p -> isProtected(level, p))) event.setCanceled(true);
    }
    @SubscribeEvent public static void tool(BlockEvent.BlockToolModificationEvent event) {
        if (event.getLevel() instanceof ServerLevel level && isProtected(level, event.getPos())
                && (event.getPlayer() == null || !event.getPlayer().hasInfiniteMaterials())) event.setCanceled(true);
    }
    @SubscribeEvent public static void fluid(BlockEvent.FluidPlaceBlockEvent event) {
        if (event.getLevel() instanceof ServerLevel level && isProtected(level, event.getPos())) event.setCanceled(true);
    }
    @SubscribeEvent public static void trample(BlockEvent.FarmlandTrampleEvent event) {
        if (event.getLevel() instanceof ServerLevel level && isProtected(level, event.getPos())) event.setCanceled(true);
    }
}
