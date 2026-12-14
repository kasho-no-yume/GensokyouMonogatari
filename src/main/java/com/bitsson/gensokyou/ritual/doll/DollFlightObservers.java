package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.network.DollFlightPayload;
import com.bitsson.gensokyou.network.DollFlightPayload.Identity;
import com.bitsson.gensokyou.network.DollFlightPayload.Sample;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

/** Transient display index. A watch event can wake a display without scheduling a suspended workshop. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class DollFlightObservers {
    private static final Map<ServerLevel, DollFlightObservers> LEVELS = new IdentityHashMap<>();
    private final Map<UUID, Flight> flights = new HashMap<>();
    private final Map<Long, Set<Flight>> chunks = new HashMap<>();
    private final Set<Long> changed = new HashSet<>();
    private final Map<ServerPlayer, Map<UUID, Sample>> outgoing = new IdentityHashMap<>();
    private long sequence;
    private long payloadBytes;

    /** Uncompressed flight payloads, excluding the vanilla entity tracker and packet framing. */
    public static long bytes(ServerLevel level) {
        var index = LEVELS.get(level);
        return index == null ? 0 : index.payloadBytes;
    }

    private static final class Flight {
        final DollDeployment doll;
        final Identity identity;
        long chunk;
        boolean hovering, dirty;
        DollJourney lastTrip;
        List<ServerPlayer> observers = List.of();
        Flight(DollDeployment d) {
            doll = d;
            identity = new Identity(d.workshop, d.id, d.epoch, d.seed, d.home);
        }
    }

    private DollFlightObservers() { }

    static void track(ServerLevel level, DollDeployment d, boolean hovering) {
        var index = LEVELS.computeIfAbsent(level, ignored -> new DollFlightObservers());
        long chunk = new ChunkPos(BlockPos.containing(d.position())).toLong();
        var flight = index.flights.computeIfAbsent(d.projection, ignored -> new Flight(d));
        if (flight.chunk != chunk) index.unlink(flight);
        flight.chunk = chunk;
        index.chunks.computeIfAbsent(chunk, ignored -> new HashSet<>()).add(flight);
        // A short move can arrive in a single tick between two hovering samples.
        if (flight.dirty || flight.hovering != hovering || flight.lastTrip != d.trip) {
            flight.dirty = true;
            index.changed.add(chunk);
        }
        flight.lastTrip = d.trip;
        flight.hovering = hovering;
    }

    private void unlink(Flight flight) {
        var bucket = chunks.get(flight.chunk);
        if (bucket != null && bucket.remove(flight) && bucket.isEmpty()) chunks.remove(flight.chunk);
    }

    static void remove(ServerLevel level, DollDeployment d) {
        DollFlights.present(level, d, false, false);
        var index = LEVELS.get(level);
        if (index == null) return;
        Flight flight = index.flights.remove(d.projection);
        if (flight == null) return;
        index.unlink(flight);
        for (var player : flight.observers) index.queue(player, Sample.remove(d.projection));
    }

    private void queue(ServerPlayer player, Sample sample) {
        outgoing.computeIfAbsent(player, ignored -> new LinkedHashMap<>()).merge(sample.projection(), sample,
                (prior, next) -> next.position() != null && next.identity() == null && prior.identity() != null
                        ? new Sample(next.projection(), prior.identity(), next.position(), next.elapsed(), next.yaw(), next.hovering()) : next);
    }

    private void refresh(ServerLevel level, long chunk) {
        var bucket = chunks.get(chunk);
        if (bucket == null) return;
        // ChunkMap excludes pending chunk sends. No chunk lookup here may request generation.
        var viewers = level.getChunkSource().chunkMap.getPlayers(new ChunkPos(chunk), false).stream()
                .filter(p -> p.serverLevel() == level && !p.hasDisconnected()).toList();
        boolean simulate = !viewers.isEmpty() && DollTickets.ready(level, chunk);
        for (var flight : bucket) {
            var d = flight.doll;
            DollFlights.present(level, d, simulate, flight.hovering);
            for (var previous : flight.observers) if (!viewers.contains(previous)) queue(previous, Sample.remove(d.projection));
            if (!viewers.isEmpty()) {
                var direction = d.trip.destination().subtract(d.trip.origin());
                float yaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
                for (var player : viewers) {
                    boolean entering = !flight.observers.contains(player);
                    if (entering || flight.dirty) queue(player, new Sample(d.projection, entering ? flight.identity : null,
                            d.position(), d.trip.elapsedTicks(), yaw, flight.hovering));
                }
            }
            flight.observers = viewers;
            flight.dirty = false;
        }
    }

    static void flush(ServerLevel level) {
        var index = LEVELS.get(level);
        if (index == null) return;
        // Also repair externally removed projections and tracking changes after disconnects.
        if (level.getGameTime() % 20 == 0) index.changed.addAll(index.chunks.keySet());
        for (long chunk : index.changed) index.refresh(level, chunk);
        index.changed.clear();
        index.outgoing.forEach((player, batch) -> {
            if (player.serverLevel() != level || player.hasDisconnected()) return;
            var list = new ArrayList<>(batch.values());
            for (int start = 0; start < list.size(); start += DollFlightPayload.MAX_BATCH) {
                var page = list.subList(start, Math.min(start + DollFlightPayload.MAX_BATCH, list.size()));
                var packet = new DollFlightPayload(level.dimension().location(), ++index.sequence, page);
                index.payloadBytes += packet.encodedBytes();
                PacketDistributor.sendToPlayer(player, packet);
            }
        });
        index.outgoing.clear();
    }

    private static void changed(ChunkWatchEvent event) {
        var index = LEVELS.get(event.getLevel());
        if (index == null) return;
        long chunk = event.getPos().toLong();
        if (index.chunks.containsKey(chunk)) index.changed.add(chunk);
    }
    @SubscribeEvent public static void sent(ChunkWatchEvent.Sent event) { changed(event); }
    @SubscribeEvent public static void left(ChunkWatchEvent.UnWatch event) { changed(event); }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) LEVELS.remove(level);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { LEVELS.clear(); }
}
