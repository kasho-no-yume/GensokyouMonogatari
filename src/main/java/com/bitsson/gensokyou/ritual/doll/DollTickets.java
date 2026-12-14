package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;
import java.util.function.Predicate;

/** Server-wide FIFO per workshop, round-robin between owners. Only extra loads consume budget. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class DollTickets {
    static final int MAX_HELD = 8, MAX_NEW = 1, TIMEOUT_TICKS = 1200, MAX_RETRIES = 2;
    private static final int MAX_OWNER_VISITS = 64;
    private static final TicketController CONTROLLER = new TicketController(Gensokyou.id("doll_jobs"), (level, helper) -> {
        // The persisted job, not the platform ticket (which has no epoch), authorizes requeueing.
        List.copyOf(helper.getEntityTickets().keySet()).forEach(helper::removeAllTickets);
    });
    private static final Budget SERVER = new Budget();
    // NeoForge forceChunk calls getChunk synchronously. Request FULL first so worldgen can run on workers.
    private static final TicketType<ChunkPos> PREPARE = TicketType.create("gensokyou:doll_prepare", Comparator.comparingLong(ChunkPos::toLong));
    record Owner(ServerLevel level, UUID id, long epoch) {}
    record Target(ServerLevel level, long chunk) {}
    record Demand(Owner owner, long chunk, UUID execution) {
        Target target() { return new Target(owner.level, chunk); }
    }
    private static final Set<Target> PREPARING = new HashSet<>();

    private DollTickets() {}

    /** One clock for all dimensions. A skipped workshop visit still counts towards an issued load. */
    static final class Budget {
        private final LinkedHashMap<Owner, LinkedHashSet<Demand>> pending = new LinkedHashMap<>();
        private final Map<Demand, Long> held = new HashMap<>();
        private final Map<Target, Map<UUID, Integer>> owners = new HashMap<>();
        private long tick;

        int request(Demand demand) {
            Long previous = held.replace(demand, tick);
            if (previous != null) return (int) Math.min(TIMEOUT_TICKS, tick - previous);
            pending.computeIfAbsent(demand.owner, ignored -> new LinkedHashSet<>()).add(demand);
            return 0;
        }

        /** Return only the first demand for each new platform ticket, including shared targets. */
        List<Demand> allocate(Predicate<Target> ready) {
            int loads = 0;
            List<Demand> grants = new ArrayList<>();
            // Leave blocked owners at the front. Another owner's head may share a target at capacity.
            for (var owner : pending.keySet().stream().limit(MAX_OWNER_VISITS).toList()) {
                var queue = pending.get(owner);
                var demand = queue.getFirst();
                var target = demand.target();
                if (!ready.test(target)) {
                    if (!owners.containsKey(target)) {
                        if (loads >= MAX_NEW || owners.size() >= MAX_HELD) continue;
                        loads++;
                        owners.put(target, new HashMap<>());
                    }
                    if (owners.get(target).merge(owner.id, 1, Integer::sum) == 1) grants.add(demand);
                    held.put(demand, tick);
                }
                queue.removeFirst();
                if (queue.isEmpty()) pending.remove(owner);
                else pending.putLast(owner, queue);
            }
            tick++;
            return grants;
        }

        /** A platform owner spans activation epochs. Only its last demand removes the ticket. */
        boolean release(Demand demand) {
            var queue = pending.get(demand.owner);
            if (queue != null && queue.remove(demand) && queue.isEmpty()) pending.remove(demand.owner);
            if (held.remove(demand) == null) return false;
            var claims = owners.get(demand.target());
            if (claims.compute(demand.owner.id, (id, count) -> count == 1 ? null : count - 1) != null) return false;
            if (claims.isEmpty()) owners.remove(demand.target());
            return true;
        }
    }

    @SubscribeEvent public static void register(RegisterTicketControllersEvent event) { event.register(CONTROLLER); }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        SERVER.pending.clear();
        SERVER.held.clear();
        SERVER.owners.clear();
        SERVER.tick = 0;
        PREPARING.clear();
    }

    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        if (!event.getServer().tickRateManager().runsNormally()) return;
        for (ServerLevel level : event.getServer().getAllLevels()) {
            DollJobLedger.get(level).tick(level);
            DollFlightObservers.flush(level);
        }
        allocate();
    }

    static boolean ready(ServerLevel level, long chunk) {
        var holder = level.getChunkSource().chunkMap.getVisibleChunkIfPresent(chunk);
        if (holder == null || !level.areEntitiesLoaded(chunk)) return false;
        var ticking = holder.getEntityTickingChunkFuture().getNow(null);
        return ticking != null && ticking.isSuccess();
    }

    static int request(Demand demand) { return SERVER.request(demand); }

    static void release(Demand demand) {
        if (!SERVER.release(demand)) return;
        var target = demand.target();
        if (PREPARING.contains(target)) {
            if (!SERVER.owners.containsKey(target)) prepared(target);
        } else force(target, demand.owner.id, false);
    }

    private static void force(Target target, UUID owner, boolean add) {
        CONTROLLER.forceChunk(target.level, owner, ChunkPos.getX(target.chunk), ChunkPos.getZ(target.chunk), add, true);
    }

    private static void prepared(Target target) {
        var pos = new ChunkPos(target.chunk);
        target.level.getChunkSource().removeRegionTicket(PREPARE, pos, 0, pos);
        PREPARING.remove(target);
    }

    private static void allocate() {
        for (Target target : List.copyOf(PREPARING)) {
            var pos = new ChunkPos(target.chunk);
            if (target.level.getChunkSource().getChunkNow(pos.x, pos.z) == null) continue;
            for (UUID owner : SERVER.owners.get(target).keySet()) force(target, owner, true);
            prepared(target);
        }
        for (Demand d : SERVER.allocate(t -> ready(t.level, t.chunk))) {
            var target = d.target();
            if (PREPARING.contains(target)) continue;
            var pos = new ChunkPos(d.chunk);
            var source = target.level.getChunkSource();
            if (source.getChunkNow(pos.x, pos.z) == null) {
                PREPARING.add(target);
                source.addRegionTicket(PREPARE, pos, 0, pos);
            } else force(target, d.owner.id, true);
        }
    }

    public static int heldCount(UUID workshop) {
        return (int) SERVER.held.keySet().stream().filter(d -> d.owner.id.equals(workshop)).count();
    }

    public static Set<Long> heldChunks(ServerLevel level) {
        Set<Long> result = new HashSet<>();
        for (Target target : SERVER.owners.keySet()) if (target.level == level) result.add(target.chunk);
        return result;
    }

    public static int queuedCount(UUID workshop) {
        return SERVER.pending.entrySet().stream().filter(entry -> entry.getKey().id.equals(workshop))
                .mapToInt(entry -> entry.getValue().size()).sum();
    }
}
