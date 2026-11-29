package com.bitsson.gensokyou.ritual.migration;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.*;

/** Persistent reservations protect an interrupted operation before a core's first runtime scan. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class MigrationGuard {
    private MigrationGuard() {}

    @SubscribeEvent
    public static void reconcile(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        var server = event.getServer();
        if (server.getTickCount() % 100 != 0 || server.overworld() == null) return;
        try {
            for (var record : java.util.List.copyOf(MigrationLedger.get(server.overworld()).records())) RitualMigration.reconcile(server, record);
        } catch (RuntimeException failure) {
            Gensokyou.LOGGER.error("Migration ledger cannot be reconciled; access remains locked", failure);
        }
    }

    @SubscribeEvent
    public static void commands(net.neoforged.neoforge.event.RegisterCommandsEvent event) {
        event.getDispatcher().register(net.minecraft.commands.Commands.literal("gs_migration").requires(source -> source.hasPermission(2))
                .then(net.minecraft.commands.Commands.literal("list").executes(context -> {
                    var ledger = MigrationLedger.get(context.getSource().getServer().overworld());
                    for (var record : ledger.records()) {
                        var data = record.data();
                        context.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(record.id() + " " + record.stage()
                                + " source=" + data.getString("SourceDim") + ":" + net.minecraft.core.BlockPos.of(data.getLong("Source"))
                                + " reason=" + data.getString("Reason")), false);
                    }
                    return ledger.records().size();
                }))
                .then(net.minecraft.commands.Commands.literal("reconcile").executes(context -> {
                    int count = 0;
                    for (var record : java.util.List.copyOf(MigrationLedger.get(context.getSource().getServer().overworld()).records())) {
                        if (RitualMigration.reconcile(context.getSource().getServer(), record)) count++;
                    }
                    int result = count;
                    context.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Reconciled " + result + " migrations; uncertain records remain frozen."), false);
                    return count;
                })));
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.HIGHEST)
    public static void dropping(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        if (RitualMigration.suppressingDrops(event.getLevel())
                && (event.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity
                || event.getEntity() instanceof net.minecraft.world.entity.ExperienceOrb)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void breaking(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && (RitualMigration.reserved(level, event.getPos())
                || !RitualMigration.checkingPermissions() && com.bitsson.gensokyou.block.ChinkonMonumentAssembly.isPart(event.getState()))) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void placing(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof ServerLevel level && (RitualMigration.reserved(level, event.getPos())
                || !RitualMigration.writing(level) && com.bitsson.gensokyou.block.ChinkonMonumentAssembly.isPart(event.getBlockSnapshot().getState()))) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void interacting(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel() instanceof ServerLevel level && RitualMigration.reserved(level, event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void exploding(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level) event.getAffectedBlocks().removeIf(pos -> RitualMigration.reserved(level, pos)
                || com.bitsson.gensokyou.block.ChinkonMonumentAssembly.isPart(level.getBlockState(pos)));
    }

    @SubscribeEvent
    public static void flowing(BlockEvent.FluidPlaceBlockEvent event) {
        if (event.getLevel() instanceof ServerLevel level && RitualMigration.reserved(level, event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void piston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var resolver = event.getStructureHelper();
        if (resolver.resolve() && java.util.stream.Stream.concat(resolver.getToPush().stream(), resolver.getToDestroy().stream())
                .anyMatch(pos -> RitualMigration.reserved(level, pos) || RitualMigration.reserved(level, pos.relative(event.getDirection())))) event.setCanceled(true);
    }
}
