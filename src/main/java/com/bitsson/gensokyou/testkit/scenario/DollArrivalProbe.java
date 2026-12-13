package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.network.DollWorkshopStatePayload;
import com.bitsson.gensokyou.network.DollWorkshopSubmitPayload;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.ritual.doll.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import io.netty.buffer.Unpooled;
import io.netty.channel.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

import static com.bitsson.gensokyou.testkit.scenario.DollRuntimeProbe.check;
import static com.bitsson.gensokyou.testkit.scenario.DollTerminalGameTests.*;

/** One real T3/T4/T5 workshop per size. Revisit the same targets after unloading, then with external tickets. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class DollArrivalProbe {
    private static final int FLIGHT = DollJourney.INITIAL.ticks(384);
    private static final StringBuilder REPORT = new StringBuilder();
    private static final List<Long> TIMES = new ArrayList<>();
    private static final Set<ChunkPos> LOADED = new HashSet<>();
    private static final Map<Long, Integer> GRANTED = new HashMap<>();
    private static final Set<Long> REQUESTED = new HashSet<>();
    private static final Map<ChunkPos, BlockPos> TARGETS = new LinkedHashMap<>();
    private static RitualCoreBlockEntity core;
    private static ServerPlayer player;
    private static DollWorkshopState state;
    private static long time, bytes;
    private static int tier = 3, phase, age, submitted, maxHeld, maxQueued, maxPacket, messages, first;
    private static int maxNew, maxLoadTicks, retries, queueTicks;
    private static boolean measuring, returning;

    private DollArrivalProbe() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void begin(ServerTickEvent.Pre event) {
        if (measuring) time = System.nanoTime();
    }

    @SubscribeEvent public static void loaded(ChunkEvent.Load event) {
        if (measuring && event.getLevel() == core.getLevel()) LOADED.add(event.getChunk().getPos());
    }

    private static void prepare(ServerLevel level) {
        level.getServer().tickRateManager().setTickRate(140);
        var at = new BlockPos(16007 + 2048 * tier, 224, 16007);
        var base = new ChunkPos(at);
        level.setChunkForced(base.x, base.z, true);
        core = build(level, at, tier, Direction.NORTH);
        state = (DollWorkshopState) core.behaviorState();
        var layout = ModelRitualLayout.at(core.getBlockState());
        var stands = core.pedestalPositions();
        TARGETS.clear();
        for (int i = 0; i < stands.size(); i++) {
            var stand = (RitualPedestalBlockEntity) level.getBlockEntity(stands.get(i));
            stand.setHeld(ModItems.DOLL.get().catalogueSample());
            var slot = layout.logicalSlotAt(i);
            var home = Vec3.atBottomCenterOf(at).add(slot.x() / 16, slot.y() / 16, slot.z() / 16);
            // Pick an integer foot point on a common time sphere, one distinct chunk per doll.
            double angle = Math.TAU * i / stands.size();
            BlockPos point = BlockPos.containing(home.add(362 * Math.cos(angle), 0, 362 * Math.sin(angle)));
            int y = (int) Math.floor(home.y - Math.sqrt(384 * 384 - Vec3.atBottomCenterOf(point).subtract(home).horizontalDistanceSqr()));
            while (DollJourney.INITIAL.ticks(home.distanceTo(Vec3.atBottomCenterOf(point.atY(y)))) > FLIGHT) y++;
            point = point.atY(y);
            check(DollJourney.INITIAL.ticks(home.distanceTo(Vec3.atBottomCenterOf(point))) == FLIGHT, "Unequal flight");
            check(TARGETS.put(new ChunkPos(point), point) == null, "Duplicate target chunk");
            state.library().create(UUID.randomUUID(), state.library().revision(), to(level, point, false), dim -> true);
        }
        player = actor(level, at);
        player.connection.getConnection().channel().pipeline().addFirst(new ChannelOutboundHandlerAdapter() {
            @Override public void write(ChannelHandlerContext context, Object packet, ChannelPromise promise) throws Exception {
                if (measuring && packet instanceof ClientboundCustomPayloadPacket p && p.payload() instanceof DollWorkshopStatePayload data) {
                    var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
                    try {
                        DollWorkshopStatePayload.STREAM_CODEC.encode(buf, data);
                        bytes += buf.readableBytes(); maxPacket = Math.max(maxPacket, buf.readableBytes()); messages++;
                    } finally { buf.release(); }
                }
                super.write(context, packet, promise);
            }
        });
        check(DollTerminalSessions.open(player, core), "Could not open stress viewer");
    }

    static String tick(ServerLevel level) {
        if (core == null) {
            prepare(level);
            age = -40;
        }
        int n = TARGETS.size();
        if (age < 0) { age++; return null; }
        if (++age % 40 == 0) DollTerminalSessions.command(player, command(player, "heartbeat", DollWorkshopSubmitPayload.NONE, 0, "", UUID.randomUUID()));
        if (returning) {
            if (age < FLIGHT) return null;
            check(age < FLIGHT + 200, "Missing return");
            for (var pos : core.pedestalPositions()) if (((RitualPedestalBlockEntity) level.getBlockEntity(pos)).locked()) return null;
            if (++phase == 3) {
                for (var c : TARGETS.keySet()) level.setChunkForced(c.x, c.z, false);
                var base = new ChunkPos(core.getBlockPos());
                level.setChunkForced(base.x, base.z, false);
                cleanup(player); core = null; phase = 0;
                if (++tier > 5) return REPORT.toString();
            } else if (phase == 2) for (var c : TARGETS.keySet()) level.setChunkForced(c.x, c.z, true);
            returning = false; submitted = age = 0;
            return null;
        }
        if (submitted < n) {
            var tasks = DollTerminalSessions.summary(core).getAsJsonArray("tasks");
            for (int i = 0; i < 6 && submitted < n; i++) {
                var job = tasks.get(submitted++).getAsJsonObject();
                DollTerminalSessions.command(player, command(player, "start", UUID.fromString(job.get("id").getAsString()),
                        job.get("rev").getAsLong(), "1", UUID.randomUUID()));
            }
            if (submitted == n) {
                check(state.runtime().activeCount() == n && core.receive(n) == n, "Start rejected");
                age = 0;
            }
            return null;
        }
        if (age == 5) {
            for (var entry : DollTerminalSessions.summary(core).getAsJsonArray("tasks")) {
                var job = entry.getAsJsonObject();
                check(job.has("eta") && job.get("eta").getAsInt() == FLIGHT - 4, "Flight times diverged: " + job);
            }
        }
        if (age == FLIGHT - 40) {
            level.getServer().tickRateManager().setTickRate(20);
            for (var pos : TARGETS.keySet()) {
                var holder = level.getChunkSource().chunkMap.getVisibleChunkIfPresent(pos.toLong());
                var ready = holder == null ? null : holder.getEntityTickingChunkFuture().getNow(null);
                check(phase == 2 ? ready != null && ready.isSuccess() : !level.hasChunk(pos.x, pos.z), "Unexpected residency at " + pos);
                if (phase < 2) {
                    var disk = level.getChunkSource().chunkMap.read(pos).join();
                    check(phase == 0 ? disk.isEmpty() : disk.isPresent() && disk.get().getString("Status").endsWith("full"), "Unexpected disk state at " + pos);
                }
            }
            TIMES.clear(); LOADED.clear(); GRANTED.clear(); REQUESTED.clear();
            bytes = messages = maxHeld = maxQueued = maxPacket = first = 0;
            maxNew = maxLoadTicks = retries = queueTicks = 0;
            measuring = true;
        } else if (measuring) {
            TIMES.add(System.nanoTime() - time);
            int held = DollTickets.heldCount(state.library().id()), queue = DollTickets.queuedCount(state.library().id());
            var targets = DollTickets.heldChunks(level);
            check(targets.size() == held, "Expected distinct targets in one workshop");
            GRANTED.keySet().retainAll(targets);
            int issued = 0;
            for (long chunk : targets) {
                if (GRANTED.putIfAbsent(chunk, age) == null) {
                    check(TARGETS.containsKey(new ChunkPos(chunk)), "Ticket outside target set");
                    if (!REQUESTED.add(chunk)) retries++;
                    issued++;
                }
                var holder = level.getChunkSource().chunkMap.getVisibleChunkIfPresent(chunk);
                var result = holder == null ? null : holder.getEntityTickingChunkFuture().getNow(null);
                if (result == null || !result.isSuccess() || !level.areEntitiesLoaded(chunk))
                    maxLoadTicks = Math.max(maxLoadTicks, age - GRANTED.get(chunk) + 1);
            }
            maxNew = Math.max(maxNew, issued);
            if (queue > 0) queueTicks++;
            maxHeld = Math.max(held, maxHeld); maxQueued = Math.max(queue, maxQueued);
            if (first == 0 && state.runtime().activeCount() < n) first = age;
            check(age < FLIGHT + 10000, "Stalled queue " + queue + "/" + held);
            if (state.runtime().activeCount() == 0) {
                measuring = false;
                check(held + queue == 0 && messages > 0 && core.getStored() == 0, "Unsettled queue, network or balance");
                check(phase == 2 ? maxHeld == 0 && maxQueued == 0 : maxHeld > 0 && maxHeld <= 8 && maxNew == 1, "Unexpected allocation");
                for (var t : DollTerminalSessions.summary(core).getAsJsonArray("tasks"))
                    check(t.getAsJsonObject().get("status").getAsString().equals("COMPLETED") && t.getAsJsonObject().get("spent").getAsLong() == 1, "Missing or double-charged arrival");
                // Include the workshop and the entire flight path. Report unrelated world loads separately.
                var base = new ChunkPos(core.getBlockPos());
                var local = LOADED.stream().filter(c -> c.getChessboardDistance(base) <= 64).toList();
                int radius = local.stream().mapToInt(c -> TARGETS.keySet().stream().mapToInt(c::getChessboardDistance).min().orElseThrow()).max().orElse(0);
                Collections.sort(TIMES);
                String row = String.format(Locale.ROOT, "%d %s first=%d last=%d heldPeak=%d queuePeak=%d end=0 newPeak=%d queueTicks=%d loadMax=%d retries=%d targets=%d loads=%d radius=%d outside=%d packets=%d bytes=%d maxPacket=%d ticks=%d p95ms=%.2f maxms=%.2f%n",
                        n, List.of("new", "disk", "ready").get(phase), first, age, maxHeld, maxQueued, maxNew, queueTicks, maxLoadTicks, retries,
                        REQUESTED.size(), local.size(), radius, LOADED.size() - local.size(), messages, bytes, maxPacket,
                        TIMES.size(), TIMES.get((TIMES.size() - 1) * 95 / 100) / 1e6, TIMES.getLast() / 1e6);
                Gensokyou.LOGGER.info("[DOLL-PROBE] {}", row.strip()); REPORT.append(row);
                returning = true; age = 0;
                level.getServer().tickRateManager().setTickRate(140);
            }
        }
        return null;
    }
}
