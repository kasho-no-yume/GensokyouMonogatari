package com.bitsson.gensokyou.ritual.ferry;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.network.FerryPayloads;
import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.ritual.RitualBehaviors;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.*;

@EventBusSubscriber(modid = Gensokyou.MODID)
public final class FerryTravel {
    private FerryTravel() {}

    /** Keep a closed visit until the player actually leaves the eye, including after Esc. */
    private static final Map<ServerPlayer, Visit> VISITS = new WeakHashMap<>();

    private static final class Visit {
        final int id;
        final GlobalPos source;
        final int tier;
        final List<FerryData.Station> destinations;
        final FerryFares fares = FerryFares.current();
        long balance;
        boolean closed;

        Visit(ServerPlayer player, RitualCoreBlockEntity core) {
            id = player.getRandom().nextInt();
            source = GlobalPos.of(player.level().dimension(), core.getBlockPos());
            tier = core.activeMatch().level();
            balance = core.getStored();
            destinations = FerryData.get(player.serverLevel()).destinations(source, tier);
        }

        void open(ServerPlayer player) {
            List<FerryPayloads.Row> rows = destinations.stream().map(s -> new FerryPayloads.Row(
                    s.location().dimension().location(), s.location().pos(), s.tier(), s.name(),
                    fares.price(source, s.location()))).toList();
            PacketDistributor.sendToPlayer(player, new FerryPayloads.Open(id, source.pos(), balance, rows));
        }

        void close(ServerPlayer player) {
            if (!closed) PacketDistributor.sendToPlayer(player, new FerryPayloads.Balance(id, -1));
            closed = true;
        }
    }

    @Nullable private static RitualCoreBlockEntity inside(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || player.isPassenger() || player.isSleeping()) return null;
        BlockPos pos = player.blockPosition();
        ServerLevel level = player.serverLevel();
        if (!level.getBlockState(pos).is(ModBlocks.SUKIMA_FERRY.get())) {
            pos = pos.below();
            if (!level.getBlockState(pos).is(ModBlocks.SUKIMA_FERRY.get())) return null;
        }
        if (!(level.getBlockEntity(pos) instanceof RitualCoreBlockEntity core)
                || !core.isPattern(RitualBehaviors.SUKIMA_FERRY) || !core.isEnabled()) return null;
        double depth = core.activeMatch().facing().getAxis().choose(player.getX() - pos.getX() - .5, 0,
                player.getZ() - pos.getZ() - .5);
        return Math.abs(depth) <= .4 ? core : null;
    }

    @SubscribeEvent public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Visit visit = VISITS.get(player);
        RitualCoreBlockEntity core = inside(player);
        if (visit != null && (core == null || !visit.source.dimension().equals(player.level().dimension())
                || !visit.source.pos().equals(core.getBlockPos()))) {
            VISITS.remove(player);
            visit.close(player);
            visit = null;
        }
        if (core == null) return;
        if (visit == null) {
            if (player.containerMenu != player.inventoryMenu) return;
            player.setDeltaMovement(Vec3.ZERO);
            player.hurtMarked = true;
            visit = new Visit(player, core);
            VISITS.put(player, visit);
            visit.open(player);
        } else if (!visit.closed && visit.balance != core.getStored() && player.tickCount % 4 == 0) {
            visit.balance = core.getStored();
            PacketDistributor.sendToPlayer(player, new FerryPayloads.Balance(visit.id, visit.balance));
        }
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) VISITS.remove(player);
    }

    public static void choose(ServerPlayer player, int id, int index) {
        Visit visit = VISITS.get(player);
        if (visit == null || visit.closed || visit.id != id) return;
        visit.close(player);
        if (index < 0 || index > visit.destinations.size()) return;
        RitualCoreBlockEntity core = inside(player);
        ServerLevel level = player.serverLevel();
        if (core == null || player.containerMenu != player.inventoryMenu
                || !visit.source.dimension().equals(level.dimension()) || !visit.source.pos().equals(core.getBlockPos())
                || visit.tier != core.activeMatch().level() || ModelRitualAssembly.match(level, core.getBlockPos()) == null) return;
        FerryData data = FerryData.get(level);
        FerryData.Station station = index == 0 ? null : visit.destinations.get(index - 1);
        long price = station == null ? 0 : visit.fares.price(visit.source, station.location());
        if (station != null && (!station.equals(data.station(station.location()))
                || price != FerryFares.current().price(visit.source, station.location()))) {
            unavailable(player);
            return;
        }
        if (core.getStored() < price) {
            player.displayClientMessage(Component.translatable("gui.gensokyou.ferry.insufficient"), true);
            return;
        }
        FerryLanding.Spot spot = station == null ? SukimaDimension.arrival(player) : destination(player, station);
        if (spot == null || !core.isEnabled() || core.getStored() < price) {
            unavailable(player);
            return;
        }
        // Reserve only after preparing a safe landing; cancellation (including mod hooks) refunds in this tick.
        long paid = core.extract(price);
        boolean arrived = false;
        try {
            arrived = paid == price && spot.place(player);
        } finally {
            if (!arrived) core.receive(paid);
        }
        if (!arrived) unavailable(player);
    }

    private static void unavailable(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("gui.gensokyou.ferry.unavailable"), true);
    }

    @Nullable private static FerryLanding.Spot destination(ServerPlayer player, FerryData.Station station) {
        GlobalPos target = station.location();
        ServerLevel level = player.serverLevel().getServer().getLevel(target.dimension());
        if (level == null || !level.getWorldBorder().isWithinBounds(target.pos())) return null;
        BlockPos pos = target.pos();
        // A freshly loaded core may not have had its first tick. Validate the actual assembled blocks instead.
        ModelRitualLayout layout = ModelRitualLayout.at(level.getBlockState(pos));
        if (layout == null || !layout.pattern().equals(RitualBehaviors.SUKIMA_FERRY)
                || layout.level() != station.tier() || !(level.getBlockEntity(pos) instanceof RitualCoreBlockEntity core)
                || !core.isEnabled()) {
            FerryData.get(level).remove(target);
            return null;
        }
        for (BlockPos offset : layout.cells().keySet()) {
            BlockPos part = pos.offset(offset);
            if (!level.hasChunkAt(part)) level.getChunkAt(part);
        }
        RitualMatch match = ModelRitualAssembly.match(level, pos);
        if (match == null) {
            FerryData.get(level).remove(target);
            return null;
        }
        return FerryLanding.beside(player, level, pos, match.facing());
    }
}
