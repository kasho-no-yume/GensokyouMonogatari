package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.client.renderer.AliceDollGeoRenderer;
import com.bitsson.gensokyou.client.renderer.ClientDollFlights;
import com.bitsson.gensokyou.entity.AliceDollEntity;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.ritual.doll.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

import static com.bitsson.gensokyou.testkit.scenario.DollTerminalGameTests.*;

/** Disposable flat-world follow camera and load matrix. Samples actual renderer submissions at the end of each frame. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class DollFlightAcceptance {
    private static final boolean ENABLED = "flight".equals(System.getProperty("gensokyou.dollTerminalAcceptance"));
    private static final int[] COUNTS = {1, 0, 1, 16, 32, 64, 1};
    private static final int SILK = COUNTS.length - 1;
    private static final List<Long> TICKS = new ArrayList<>(), FRAMES = new ArrayList<>();
    private static final Map<String, Object> RESULTS = new LinkedHashMap<>();
    private static volatile boolean initialized, finished, sampling;
    private static volatile Throwable error;
    private static volatile int phase, elapsed;
    private static int age, submitted, bodies, missing, duplicates, peak, maxDrawn, farFrames, returns, followFrames;
    private static int threads, offscreen, homeOnly, middleOnly, reentry, cleared, threadErrors;
    private static int movingFrames, stationaryFrames, reversedFrames;
    private static double x, lastX, motionTime;
    private static boolean threadOnly;
    private static final List<Double> SPEEDS = new ArrayList<>();
    private static long started, lastFrame, bytes;
    private static BlockPos base, target;
    private static RitualCoreBlockEntity core;
    private static DollWorkshopState state;
    private static boolean unloaded, tick13, farShot, nearShot, returning, returned;
    private static UUID id;
    private static final Set<UUID> DRAWN = new HashSet<>();

    private DollFlightAcceptance() { }

    public static boolean tick(Minecraft mc, Map<String, Object> report) {
        if (error != null) throw new IllegalStateException("Flight fixture", error);
        if (!initialized) {
            mc.options.hideGui = true; mc.options.enableVsync().set(false); mc.getWindow().updateVsync(false);
            mc.options.framerateLimit().set(60); mc.getWindow().setFramerateLimit(60);
            mc.options.fov().set(86);
            AliceDollGeoRenderer.onBodyRendered = DollFlightAcceptance::body;
            ClientDollFlights.onThreadRendered = (silk, only) -> { threads++; threadOnly = only; };
            id = mc.player.getUUID(); initialized = true;
        }
        mc.player.setYRot(0); mc.player.yRotO = 0;
        mc.player.setXRot(0); mc.player.xRotO = 0;
        if (phase == 0 && elapsed > 20 && !nearShot) { shot(mc, "departure"); nearShot = true; }
        if (farFrames > 15 && !farShot) { shot(mc, "outside-tracking"); farShot = true; }
        if (!finished) return false;
        report.putAll(RESULTS);
        report.put("followFrames", followFrames); report.put("missing", missing); report.put("duplicates", duplicates);
        report.put("farFrames", farFrames); report.put("returnFrames", returns); report.put("coreUnloaded", unloaded);
        report.put("view", mc.options.getEffectiveRenderDistance()); report.put("simulation", 4);
        report.put("silkFrames", Map.of("offscreen", offscreen, "homeOnly", homeOnly, "middleOnly", middleOnly,
                "reentry", reentry, "cleared", cleared, "errors", threadErrors));
        SPEEDS.sort(Double::compare);
        report.put("motion", Map.of("samples", movingFrames, "stationary", stationaryFrames, "reversed", reversedFrames,
                "p05", SPEEDS.get(SPEEDS.size() / 20), "median", SPEEDS.get(SPEEDS.size() / 2), "p95", SPEEDS.get(SPEEDS.size() * 19 / 20)));
        if (missing != 0 || duplicates != 0 || farFrames == 0 || returns == 0 || !unloaded || !tick13
                || offscreen == 0 || homeOnly == 0 || middleOnly == 0 || reentry == 0 || cleared == 0 || threadErrors != 0
                || movingFrames == 0 || reversedFrames != 0)
            throw new IllegalStateException("Incomplete flight " + report + " tick13=" + tick13);
        return true;
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, "flight-" + name + ".png", mc.getMainRenderTarget(), result -> {});
    }

    private static void body(AliceDollEntity doll) {
        if (phase == 0 && doll.threadAnchor() == null && doll.position().distanceToSqr(Vec3.atCenterOf(base)) < 256) bodies++;
        if (doll.threadAnchor() == null) return;
        x = doll.getX();
        bodies++;
        if (!DRAWN.add(doll.getUUID())) duplicates++;
        if (phase == 0 && doll.distanceToSqr(Minecraft.getInstance().player) >= 180 * 180) farFrames++;
    }

    @SubscribeEvent public static void frame(RenderLevelStageEvent event) {
        if (!ENABLED || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        long now = System.nanoTime();
        if (phase == SILK) checkSilk();
        if (sampling) {
            if (lastFrame != 0) synchronized (FRAMES) { FRAMES.add(now - lastFrame); }
            lastFrame = now;
            maxDrawn = Math.max(maxDrawn, bodies);
            if (phase == 0) {
                followFrames++;
                if (elapsed == 13) tick13 = true;
                if (returning) returns++;
                double frame = event.getRenderTick() + (double) event.getPartialTick().getGameTimeDeltaPartialTick(false);
                if (elapsed > 40 && elapsed < 1300 && motionTime > 0 && frame > motionTime && bodies == 1) {
                    double speed = (x - lastX) * (returning ? -1 : 1) / (frame - motionTime);
                    SPEEDS.add(speed); movingFrames++;
                    if (speed == 0) stationaryFrames++;
                    if (speed < 0) reversedFrames++;
                }
                lastX = x; motionTime = frame;
                if (bodies == 0 || bodies > 1) {
                    if (missing + duplicates < 8) Gensokyou.LOGGER.warn("[DOLL-FLIGHT] frame elapsed={} returning={} bodies={} tracked={} camera={}",
                            elapsed, returning, bodies, ClientDollFlights.visibleCount(), event.getCamera().getPosition());
                    if (bodies == 0) missing++; else duplicates++;
                }
                if (returning && returns == 100) shot(Minecraft.getInstance(), "return");
            }
        } else lastFrame = 0;
        DRAWN.clear(); bodies = threads = 0; threadOnly = false;
    }

    private static void checkSilk() {
        var mc = Minecraft.getInstance();
        if (elapsed >= 70 && elapsed < 260) {
            if (threads != 1 || bodies != 0) threadErrors++;
            if (threadOnly) {
                if (++homeOnly == 30) shot(mc, "thread-home");
            } else offscreen++;
        } else if (elapsed >= 395 && elapsed < 440) {
            if (threads != 1 || !threadOnly || bodies != 0) threadErrors++;
            if (++middleOnly == 30) shot(mc, "thread-middle");
        } else if (elapsed >= 486 && elapsed < 510) {
            if (threads != 1 || threadOnly || bodies != 1) threadErrors++;
            if (++reentry == 30) shot(mc, "thread-reentry");
        } else if (elapsed >= 535) {
            if (threads != 0 || bodies != 0 || ClientDollFlights.visibleCount() != 0) threadErrors++;
            cleared++;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void before(ServerTickEvent.Pre event) {
        if (!ENABLED || !initialized || finished) return;
        event.getServer().overworld().getChunkSource().setSimulationDistance(4);
        started = System.nanoTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void after(ServerTickEvent.Post event) {
        if (!ENABLED || !initialized || finished || error != null) return;
        try {
            var p = event.getServer().getPlayerList().getPlayer(id);
            if (p != null) advance(p, p.serverLevel());
        } catch (Throwable failure) { error = failure; }
    }

    private static void advance(ServerPlayer p, ServerLevel level) {
        int count = COUNTS[phase], n = Math.max(1, count);
        if (++age > 3900) throw new IllegalStateException("Flight timeout " + phase);
        if (age == 1) {
            base = new BlockPos(1024, 88, 1024 + 1024 * phase);
            target = base.east(phase == SILK ? 10000 : 1040).above(30);
            p.getAbilities().flying = true; p.onUpdateAbilities(); p.setNoGravity(true);
            p.teleportTo(base.getX() + .5, base.getY() + 1, base.getZ() + 2.5);
            level.setDayTime(6000);
            return;
        }
        if (age == 65) {
            core = build(level, base, n == 64 ? 5 : n == 32 ? 4 : 3, Direction.NORTH);
            state = (DollWorkshopState) core.behaviorState();
            for (int i = 0; i < n; i++) ((RitualPedestalBlockEntity) level.getBlockEntity(core.pedestalPositions().get(i)))
                    .setHeld(ModItems.DOLL.get().catalogueSample());
            if (!DollTerminalSessions.open(p, core)) throw new IllegalStateException("Cannot open workshop");
        }
        if (age < 80) return;
        if (submitted < n) {
            for (int i = 0; i < 6 && submitted < n; i++, submitted++) start(core, p, to(level, target, false));
            if (submitted == n) {
                double z = phase == 0 ? -16 : -36;
                p.teleportTo(base.getX(), base.getY()+2, base.getZ()+z);
                age = 80;
            }
            return;
        }
        if (age < 145) return;
        if (age == 145) {
            if (core.receive(n) != n) throw new IllegalStateException("Unable to start flight");
            if (phase == 0) bytes = DollFlightObservers.bytes(level);
            sampling = phase == 0;
            return;
        }
        if (phase == 0) {
            var d = state.migrationSnapshot().getList("Dolls", Tag.TAG_COMPOUND).getCompound(0);
            if (d.contains("Trip")) {
                var trip = DollJourney.load(d.getCompound("Trip"));
                elapsed = trip.elapsedTicks();
                returning = d.getString("Location").equals("RETURNING");
                if (age % 3 == 0) {
                    var point = trip.position();
                    double offset = 16 + Math.clamp((point.x - base.getX() - 200) * .58, 0, 171);
                    p.teleportTo(point.x, point.y - .6, point.z - offset);
                }
                if (!level.hasChunkAt(base)) unloaded = true;
            } else if (returning) returned = true;
        } else if (phase == SILK) {
            elapsed = age - 146;
            if (elapsed == 0) p.teleportTo(base.getX() + 12, base.getY() + 2, base.getZ() - 16);
            if (elapsed == 350) p.teleportTo(base.getX() + 360, base.getY() + 2, base.getZ() - 16);
            if (elapsed == 450) p.teleportTo(base.getX() + 1010, base.getY() + 4, base.getZ() - 70);
            if (elapsed == 520) DollJobLedger.revoke(level, base);
            if (!DollTickets.heldChunks(level).isEmpty()) throw new IllegalStateException("Thread forced path chunks");
            if (elapsed == 555) finished = true;
            return;
        } else {
            elapsed = age - 146;
            if (count == 0 && elapsed == 4) p.teleportTo(base.getX(), base.getY()+2, base.getZ()-480);
            if (elapsed == 40) {
                bytes = DollFlightObservers.bytes(level);
                sampling = true;
            }
            if (count > 0 && elapsed % 4 == 0) p.teleportTo(base.getX() + elapsed * .73, base.getY() + 3, base.getZ() - 36);
        }
        if (!DollTickets.heldChunks(level).stream().allMatch(c -> c == new ChunkPos(target).toLong()))
            throw new IllegalStateException("Extra path ticket");
        if (sampling) {
            TICKS.add(System.nanoTime() - started);
            if (age % 5 == 0) peak = Math.max(peak, level.getEntitiesOfClass(AliceDollEntity.class, new AABB(p.blockPosition()).inflate(256)).size());
        }
        if (phase == 0 ? !returned || ++submitted < 10 : elapsed < 160) return;
        sampling = false;
        var row = new LinkedHashMap<String, Object>();
        row.put("tickP95ms", p95(TICKS)); row.put("ticks", TICKS.size()); TICKS.clear();
        synchronized (FRAMES) { row.put("frameP95ms", p95(FRAMES)); row.put("frames", FRAMES.size()); FRAMES.clear(); }
        row.put("peakEntities", peak); row.put("peakDrawn", maxDrawn); row.put("bytes", DollFlightObservers.bytes(level) - bytes);
        row.put("extraTickets", 0);
        Gensokyou.LOGGER.info("[DOLL-FLIGHT] phase={} count={} {}", phase, count, row);
        RESULTS.put(phase == 0 ? "roundTrip" : "visible" + count, row);
        if (maxDrawn != count || count == 0 && !row.get("bytes").equals(0L)) throw new IllegalStateException("Visibility count " + row);
        if (phase != 0) DollJobLedger.revoke(level, base);
        age = submitted = peak = maxDrawn = elapsed = 0;
        phase++;
    }

    private static double p95(List<Long> samples) {
        samples.sort(Long::compare);
        return samples.get((int) Math.ceil(.95 * samples.size()) - 1) / 1e6;
    }
}
