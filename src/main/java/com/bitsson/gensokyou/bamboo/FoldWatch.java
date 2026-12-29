package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.bamboo.FoldPackets.*;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.network.ModNetworking;
import com.bitsson.gensokyou.worldgen.GensokyoBiomeSource;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.GensokyoLayoutDensity;
import com.bitsson.gensokyou.worldgen.bamboo.BambooGrove;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

/** Supplement vanilla watches with the near side of each exit. Light and block deltas still use
 * ChunkHolder's ordinary recipient list, and player pairing still belongs to TrackedEntity. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class FoldWatch {
    private static final TicketType<ChunkPos> TYPE = TicketType.create("gensokyou:bamboo", Comparator.comparingLong(ChunkPos::toLong));
    private static final Map<ServerLevel, Map<ChunkPos, Integer>> TICKETS = new HashMap<>();
    private static final Map<ServerPlayer, FoldWatch> WATCHES = new IdentityHashMap<>();
    static final int PERIOD = 4, TTL = 20;
    private final ServerLevel level;
    private final BambooPlan plan;
    private final GensokyoLayout layout;
    private final Set<ChunkPos> centers = new HashSet<>();
    private final Set<ChunkPos> watched = new HashSet<>();
    private final Map<Integer, Lease> active = new HashMap<>();
    private boolean updatePlayers;

    private static final class Lease {
        final List<ChunkPos> columns;
        final Window view;
        final int since;
        int confirmed = -1;
        Lease(int id, List<ChunkPos> columns, List<Integer> roster, int now) {
            this.columns = columns;
            this.view = new Window(id, roster);
            this.since = now;
        }
    }

    private FoldWatch(ServerLevel level, BambooPlan plan) {
        this.level = level;
        this.plan = plan;
        layout = BambooGrove.plan(level) == null ? null : GensokyoLayoutDensity.layoutOf(
                level.getChunkSource().randomState().sampler().continentalness());
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e) { sync(e); }
    @SubscribeEvent public static void changed(PlayerEvent.PlayerChangedDimensionEvent e) { sync(e); }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e) { sync(e); }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        var watch = WATCHES.remove(e.getEntity());
        if (watch == null) return;
        int before = tickets(watch.level);
        release(watch);
        Gensokyou.LOGGER.debug("Bamboo observer disconnected: tickets {} -> {}", before, tickets(watch.level));
    }

    private static void sync(PlayerEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        release(WATCHES.remove(p));
        var level = p.serverLevel();
        var plan = FoldSpace.plan(level);
        if (plan == null) {
            // Legacy groves still need the real land/river boundary for the local exit routes.
            var source = level.getChunkSource();
            if (HakureiShrineLandmark.isGensokyo(level) && source.getGenerator().getBiomeSource() instanceof GensokyoBiomeSource
                    && BambooGrove.plan(level) == null) {
                var layout = GensokyoLayoutDensity.layoutOf(source.randomState().sampler().continentalness());
                ModNetworking.sendToPlayer(p, new Layout(1, false, layout.layoutSeed(), List.of()));
            }
            return;
        }
        var watch = new FoldWatch(level, plan);
        WATCHES.put(p, watch);
        long seed = watch.layout == null ? 0 : watch.layout.layoutSeed();
        ModNetworking.sendToPlayer(p, new Layout(plan.nodeSizeChunks(), plan.staggered(), seed, plan.swaps()));
    }

    private static void release(FoldWatch watch) {
        if (watch != null) watch.tickets(Set.of());
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent e) {
        WATCHES.clear();
        TICKETS.clear();
    }

    @SubscribeEvent public static void tick(ServerTickEvent.Post e) {
        int now = e.getServer().getTickCount();
        if (now % PERIOD != 0) return;
        WATCHES.entrySet().removeIf(entry -> {
            var p = entry.getKey();
            var watch = entry.getValue();
            if (p.isRemoved() || p.level() != watch.level) {
                release(watch);
                return true;
            }
            watch.update(p, now);
            return false;
        });
    }

    private void tickets(Set<ChunkPos> next) {
        if (centers.equals(next)) return;
        var refs = TICKETS.computeIfAbsent(level, ignored -> new HashMap<>());
        for (var pos : next) if (centers.add(pos) && refs.merge(pos, 1, Integer::sum) == 1) {
            // BLOCK_TICKING is sufficient for ChunkHolder.getChunkToSend. Let the visible
            // panes select additional columns rather than expanding every ticket to a 3x3.
            level.getChunkSource().addRegionTicket(TYPE, pos, 1, pos);
        }
        centers.removeIf(pos -> {
            if (next.contains(pos)) return false;
            if (refs.merge(pos, -1, Integer::sum) == 0) {
                refs.remove(pos);
                level.getChunkSource().removeRegionTicket(TYPE, pos, 1, pos);
            }
            return true;
        });
        if (refs.isEmpty()) TICKETS.remove(level);
    }

    // Each isolated cold ticket fans out into hundreds of generation dependencies. Do not
    // enqueue every distant sheet at once ahead of the player's own terrain and next exit.
    private void admit(Set<ChunkPos> desired, Set<ChunkPos> urgent) {
        var map = level.getChunkSource().chunkMap;
        var next = new HashSet<ChunkPos>();
        int pending = 0;
        for (var pos : centers) if (desired.contains(pos)) {
            next.add(pos);
            if (map.getChunkToSend(pos.toLong()) == null) pending++;
        }
        var shared = TICKETS.getOrDefault(level, Map.of());
        for (var pos : desired) {
            if (next.contains(pos)) continue;
            if (!urgent.contains(pos) && !shared.containsKey(pos) && map.getChunkToSend(pos.toLong()) == null) {
                if (pending >= 2) continue;
                pending++;
            }
            next.add(pos);
        }
        tickets(next);
    }

    private void update(ServerPlayer p, int now) {
        var motion = p.getKnownMovement();
        double speed = motion.horizontalDistance();
        int radius = 40 + (int) Math.min(24, speed * (10 + p.connection.latency() / 50.0));
        var nearby = new HashSet<Integer>();
        plan.forEachExit(p.getX(), p.getZ(), radius, nearby::add);
        if (nearby.isEmpty() && active.isEmpty() && centers.isEmpty()) return;
        var columns = new LinkedHashMap<Integer, List<ChunkPos>>();
        var desired = new LinkedHashSet<ChunkPos>();
        var urgent = new HashSet<ChunkPos>();
        if (!nearby.isEmpty()) {
            int range = layout == null ? radius : FoldSpace.mistRange(layout, p.getEyePosition());
            var forward = speed > .01 ? motion : p.getLookAngle();
            // Start the next destination before changing sheets. A straight flight otherwise
            // loses a whole generation cycle to side exits while the vanilla view relocates.
            double length = (radius + 32) / Math.max(.01, forward.horizontalDistance());
            var ids = new LinkedHashSet<Integer>();
            for (var hit : plan.trace(FoldSpace.point(p.position()), length * forward.x, length * forward.z).crossings()) {
                ids.add(hit.index());
                if (ids.size() == 2) break;
            }
            var ahead = Set.copyOf(ids);
            // A flight may reach a cut before it becomes visible in the high-altitude mist.
            int reach = layout == null ? radius : 12;
            nearby.stream().filter(id -> plan.faces().get(id).near(p.getX(), p.getZ(), reach))
                    .sorted(Comparator.comparingDouble(id -> {
                        var f = plan.faces().get(id);
                        return Math.abs(f.plane() - f.axis().normal(p.getX(), p.getZ()));
                    })).forEach(ids::add);
            var layers = layout == null ? List.<List<FoldSight.Pane>>of() : FoldSight.layers(plan, p.getX(), p.getZ(), range);
            for (var layer : layers) for (var pane : layer) {
                var f = plan.faces().get(pane.id());
                if (f.near(p.getX() + pane.dx(), p.getZ() + pane.dz(), reach)) ids.add(pane.id());
            }
            for (int id : ids) {
                // Both directions must already be live for an immediate return step.
                columns.computeIfAbsent(id, i -> FoldSpace.columns(plan.faces().get(i)));
                columns.computeIfAbsent(id ^ 3, i -> FoldSpace.columns(plan.faces().get(i)));
                if (ahead.contains(id)) {
                    urgent.addAll(columns.get(id));
                    urgent.addAll(columns.get(id ^ 3));
                }
            }
            columns.values().forEach(desired::addAll);
            // More distant panes need only the columns intersected by their angular window.
            var look = p.getLookAngle();
            for (var layer : layers) for (var pane : layer) {
                var f = plan.faces().get(pane.id());
                for (var chunk : pane.columns()) {
                    double dx = chunk.getMiddleBlockX() - pane.dx() - f.dx() - p.getX();
                    double dz = chunk.getMiddleBlockZ() - pane.dz() - f.dz() - p.getZ();
                    // Keep the entire near ring and all columns touching the forward half-space.
                    if (dx * look.x + dz * look.z >= -12) desired.add(chunk);
                }
            }
        }
        admit(desired, urgent);
        var chunks = level.getChunkSource();
        var sender = p.connection.chunkSender;
        watched.removeIf(pos -> {
            if (centers.contains(pos)) return false;
            if (!p.getChunkTrackingView().contains(pos)) {
                sender.dropChunk(p, pos);
                net.neoforged.neoforge.event.EventHooks.fireChunkUnWatch(p, pos, level);
            }
            updatePlayers = true;
            return true;
        });
        for (var pos : centers) {
            if (watched.contains(pos)) continue;
            var chunk = chunks.chunkMap.getChunkToSend(pos.toLong());
            if (chunk == null) continue;
            watched.add(pos);
            if (!p.getChunkTrackingView().contains(pos)) {
                sender.markChunkPendingToSend(chunk);
                net.neoforged.neoforge.event.EventHooks.fireChunkWatch(p, chunk, level);
            }
            updatePlayers = true;
        }
        if (updatePlayers) {
            chunks.move(p);
            updatePlayers = watched.stream().anyMatch(pos -> sender.isPending(pos.toLong()));
        }
        var windows = new ArrayList<Window>();
        active.keySet().retainAll(columns.keySet());
        columns.forEach((id, dest) -> {
            if (!delivered(p, dest)) {
                active.remove(id);
                return;
            }
            var roster = roster(p, dest);
            Lease lease = active.get(id);
            if (lease == null || !lease.view.players().equals(roster)) {
                lease = new Lease(id, dest, roster, now);
                active.put(id, lease);
            }
            windows.add(lease.view);
        });
        ModNetworking.sendToPlayer(p, new View(now, windows));
    }

    private boolean delivered(ServerPlayer p, List<ChunkPos> columns) {
        for (var pos : columns) if (!watched.contains(pos) || p.connection.chunkSender.isPending(pos.toLong())
                || level.getChunkSource().chunkMap.getChunkToSend(pos.toLong()) == null) return false;
        return true;
    }

    private List<Integer> roster(ServerPlayer observer, List<ChunkPos> columns) {
        return level.players().stream().filter(p -> p != observer && !p.isRemoved() && p.broadcastToPlayer(observer)
                && columns.contains(p.chunkPosition())).map(ServerPlayer::getId).sorted().toList();
    }

    static void confirm(ServerPlayer p, Ready response) {
        FoldWatch watch = WATCHES.get(p);
        int now = p.server.getTickCount(), tick = response.tick();
        if (watch == null || tick > now || tick < now - TTL || tick % PERIOD != 0) return;
        var confirmed = new ArrayList<Integer>();
        for (int id : response.ids()) {
            var lease = watch.active.get(id);
            if (lease != null && tick >= lease.since && tick > lease.confirmed && watch.valid(p, lease)) {
                lease.confirmed = tick;
                confirmed.add(id);
            }
        }
        if (!confirmed.isEmpty()) ModNetworking.sendToPlayer(p, new Ready(tick, confirmed));
    }

    private boolean valid(ServerPlayer p, Lease lease) {
        return delivered(p, lease.columns) && lease.view.players().equals(roster(p, lease.columns));
    }

    public static boolean ready(ServerPlayer p, int id) {
        var watch = WATCHES.get(p);
        var lease = watch == null ? null : watch.active.get(id);
        return lease != null && lease.confirmed >= lease.since && p.server.getTickCount() - lease.confirmed <= TTL && watch.valid(p, lease);
    }

    public static boolean watches(ServerPlayer p, int x, int z) {
        var watch = WATCHES.get(p);
        return watch != null && watch.watched.contains(new ChunkPos(x, z));
    }

    public static int chunks(ServerPlayer p) { return WATCHES.containsKey(p) ? WATCHES.get(p).watched.size() : 0; }
    public static int faces(ServerPlayer p) { return WATCHES.containsKey(p) ? WATCHES.get(p).active.size() : 0; }
    public static int tickets(ServerLevel level) { return TICKETS.getOrDefault(level, Map.of()).size(); }
}
