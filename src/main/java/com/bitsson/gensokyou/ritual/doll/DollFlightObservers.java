package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.network.DollFlightPayload;
import com.bitsson.gensokyou.network.DollFlightPayload.Identity;
import com.bitsson.gensokyou.network.DollFlightPayload.Sample;
import com.bitsson.gensokyou.network.DollFlightPayload.View;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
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
    private boolean watchesChanged;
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
        boolean hovering, dirty, threadDirty;
        DollJourney lastTrip;
        final Map<ServerPlayer, View> observers = new IdentityHashMap<>();
        Flight(DollDeployment d) {
            doll = d;
            identity = new Identity(d.workshop, d.id, d.epoch, d.seed, d.home);
        }
    }

    private DollFlightObservers() { }

    static void track(ServerLevel level, DollDeployment d, boolean hovering) {
        var index = LEVELS.computeIfAbsent(level, ignored -> new DollFlightObservers());
        long chunk = new ChunkPos(BlockPos.containing(d.position())).toLong();
        var previous = index.flights.get(d.projection);
        if (previous != null && previous.doll != d) remove(level, previous.doll);
        var flight = index.flights.computeIfAbsent(d.projection, ignored -> new Flight(d));
        if (flight.chunk != chunk) index.unlink(flight);
        flight.chunk = chunk;
        index.chunks.computeIfAbsent(chunk, ignored -> new HashSet<>()).add(flight);
        // A short move can arrive in a single tick between two hovering samples.
        if (flight.dirty || flight.hovering != hovering || flight.lastTrip != d.trip) {
            // Distant endpoints need fewer corrections. Always send starts, turns, stops and pose changes.
            flight.threadDirty |= flight.lastTrip == null || flight.hovering != hovering || hovering
                    || !flight.lastTrip.destination().equals(d.trip.destination()) || d.trip.elapsedTicks() % 4 == 0;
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
        finish(level, d, false);
    }

    static void finish(ServerLevel level, DollDeployment d, boolean seated) {
        DollFlights.present(level, d, false, false);
        var index = LEVELS.get(level);
        if (index == null) return;
        Flight flight = index.flights.remove(d.projection);
        if (flight == null) return;
        index.unlink(flight);
        flight.observers.forEach((player, view) -> index.queue(player, seated && view == View.BODY
                ? new Sample(d.projection, null, d.home, flight.lastTrip.elapsedTicks(), yaw(flight.lastTrip), true, View.LANDING)
                : Sample.remove(d.projection)));
    }

    private void queue(ServerPlayer player, Sample sample) {
        outgoing.computeIfAbsent(player, ignored -> new LinkedHashMap<>()).put(sample.projection(), sample);
    }

    private static float yaw(DollJourney trip) {
        var direction = trip.destination().subtract(trip.origin());
        return (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
    }

    private static boolean seesThread(ServerPlayer player, DollThread thread) {
        if (!(player.getChunkTrackingView() instanceof ChunkTrackingView.Positioned view)) return false;
        var eye = player.getEyePosition();
        var nearest = thread.closestTo(eye);
        double radius = (view.viewDistance() + 1) * 16.0;
        if (nearest.distanceToSqr(eye) > radius * radius) return false;
        var pos = new ChunkPos(BlockPos.containing(nearest));
        return view.contains(pos) && !player.connection.chunkSender.isPending(pos.toLong());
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
            var point = d.position();
            var thread = DollThread.between(d.home, point);
            float yaw = yaw(d.trip);
            flight.observers.keySet().removeIf(p -> p.serverLevel() != level || p.hasDisconnected() || p.isRemoved());
            for (var player : level.players()) {
                if (player.hasDisconnected() || player.isRemoved()) continue;
                View view;
                if (viewers.contains(player)) view = View.BODY;
                else if (seesThread(player, thread)) view = View.THREAD;
                else {
                    if (flight.observers.remove(player) != null) queue(player, Sample.remove(d.projection));
                    continue;
                }
                View previous = flight.observers.put(player, view);
                if (previous != view || (view == View.BODY ? flight.dirty : flight.threadDirty))
                    queue(player, new Sample(d.projection, previous == null ? flight.identity : null,
                            point, d.trip.elapsedTicks(), yaw, flight.hovering, view));
            }
            flight.dirty = flight.threadDirty = false;
        }
    }

    static void flush(ServerLevel level) {
        var index = LEVELS.get(level);
        if (index == null) return;
        // A stationary thread can cross a newly sent chunk far from either endpoint. Coalesce watch events.
        if (index.watchesChanged || level.getGameTime() % 20 == 0) index.changed.addAll(index.chunks.keySet());
        index.watchesChanged = false;
        for (long chunk : index.changed) index.refresh(level, chunk);
        index.changed.clear();
        index.outgoing.forEach((player, batch) -> {
            if (player.serverLevel() != level || player.hasDisconnected()) return;
            var list = new ArrayList<>(batch.values());
            for (int start = 0; start < list.size(); start += DollFlightPayload.MAX_BATCH) {
                var page = list.subList(start, Math.min(start + DollFlightPayload.MAX_BATCH, list.size()));
                var packet = new DollFlightPayload(level.dimension().location(), ++index.sequence, level.getGameTime(), page);
                index.payloadBytes += packet.encodedBytes();
                PacketDistributor.sendToPlayer(player, packet);
            }
        });
        index.outgoing.clear();
    }

    private static void changed(ChunkWatchEvent event) {
        var index = LEVELS.get(event.getLevel());
        if (index == null) return;
        index.watchesChanged = true;
    }
    @SubscribeEvent public static void sent(ChunkWatchEvent.Sent event) { changed(event); }
    @SubscribeEvent public static void left(ChunkWatchEvent.UnWatch event) { changed(event); }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) forget(player);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) forget(player);
    }
    private static void forget(ServerPlayer player) {
        for (var index : LEVELS.values()) {
            index.outgoing.remove(player);
            for (var flight : index.flights.values()) {
                if (flight.observers.remove(player) != null) index.changed.add(flight.chunk);
            }
        }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) LEVELS.remove(level);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { LEVELS.clear(); }
}
