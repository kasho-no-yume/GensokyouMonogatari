package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.bitsson.gensokyou.testkit.scenario.DollTerminalGameTests.*;

/** Two real clients. The cameras travel independently of the client-side flight cache. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class DollRelayAcceptance {
    private static final BlockPos BASE = new BlockPos(1024, 88, 1024);
    private static final List<Long> TICKS = new ArrayList<>(), FRAMES = new ArrayList<>();
    private static volatile boolean host, active;
    private static volatile Throwable error;
    private static int age, bodies, missing, duplicates, peak, segments;
    private static long start, bytes, lastFrame;
    private static UUID owner, projection;
    private static boolean previous, cleared, recorded;

    private DollRelayAcceptance() { }

    public static void begin(Minecraft mc, boolean isHost) {
        owner = mc.player.getUUID(); host = isHost;
        mc.options.hideGui = true; mc.options.fov().set(86);
        mc.options.enableVsync().set(false); mc.getWindow().updateVsync(false);
        mc.options.framerateLimit().set(60); mc.getWindow().setFramerateLimit(60);
        AliceDollGeoRenderer.onBodyRendered = doll -> {
            if (doll.threadAnchor() == null) return;
            if (projection != null && !projection.equals(doll.getUUID())) error = new IllegalStateException("Projection identity changed");
            projection = doll.getUUID(); bodies++;
        };
        active = true;
    }

    @SubscribeEvent public static void frame(RenderLevelStageEvent event) {
        if (!active || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        var camera = event.getCamera().getPosition();
        double progress = camera.x - BASE.getX();
        boolean observing = Math.abs(camera.z - (BASE.getZ() - 36)) < 3 &&
                (host ? progress >= 32 && progress < 165 : progress >= 32 && progress < 236 || progress >= 351 && progress < 440);
        if (observing) {
            if (!previous) segments++;
            if (bodies == 0) missing++;
            if (bodies > 1) duplicates++;
            long now = System.nanoTime();
            if (previous) FRAMES.add(now - lastFrame);
            lastFrame = now;
            if (FRAMES.size() == 140 || !host && segments == 2 && !previous) {
                var mc = Minecraft.getInstance();
                Screenshot.grab(mc.gameDirectory, "flight-relay-" + segments + ".png", mc.getMainRenderTarget(), r -> {});
            }
        }
        if (segments > 0 && camera.z < BASE.getZ() - 350 && ClientDollFlights.visibleCount() == 0) cleared = true;
        previous = observing;
        bodies = 0;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void pre(ServerTickEvent.Pre event) {
        if (!active || !host) return;
        event.getServer().overworld().getChunkSource().setSimulationDistance(4);
        start = System.nanoTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void post(ServerTickEvent.Post event) {
        if (!active || !host || error != null || age >= 780) return;
        try {
            var players = event.getServer().getPlayerList();
            var first = players.getPlayer(owner);
            var second = players.getPlayers().stream().filter(p -> p != first).findFirst().orElse(null);
            if (second == null && age >= 730) return;
            var level = first.serverLevel();
            if (++age == 1) {
                for (var p : List.of(first, second)) { p.getAbilities().flying = true; p.onUpdateAbilities(); p.setNoGravity(true); }
                first.teleportTo(BASE.getX()+.5, BASE.getY()+1, BASE.getZ()+2.5);
                move(second, 0, false);
            }
            if (age == 100) {
                var core = build(level, BASE, 3, Direction.NORTH);
                ((RitualPedestalBlockEntity) level.getBlockEntity(core.pedestalPositions().getFirst())).setHeld(ModItems.DOLL.get().catalogueSample());
                core.receive(1);
                if (!DollTerminalSessions.open(first, core)) throw new IllegalStateException("Relay workshop unavailable");
                start(core, first, to(level, BASE.east(1040).above(30), false));
            }
            if (age < 100) return;
            int t = age - 100;
            if (t % 4 == 0) {
                move(first, t, t < 245);
                move(second, t, t >= 12 && t < 340 || t >= 395);
            }
            if (t == 40) bytes = DollFlightObservers.bytes(level);
            if (t >= 40 && t <= 160) {
                TICKS.add(System.nanoTime() - start);
                peak = Math.max(peak, level.getEntitiesOfClass(AliceDollEntity.class, new AABB(first.blockPosition()).inflate(150)).size());
                if (!DollTickets.heldChunks(level).isEmpty()) throw new IllegalStateException("Unexpected path ticket");
                if (t == 160) bytes = DollFlightObservers.bytes(level) - bytes;
            }
        } catch (Throwable failure) { error = failure; }
    }

    private static void move(ServerPlayer player, int t, boolean near) {
        player.connection.teleport(BASE.getX()+t*.73, BASE.getY()+t*.021, BASE.getZ()-(near ? 36 : 480), 0, 0);
    }

    public static String check(Minecraft mc, boolean isHost) {
        if (error != null) throw new IllegalStateException("Relay setup", error);
        if (mc.player.getX() < BASE.getX()+460) return null;
        active = false;
        String report = "projection=" + projection + " segments=" + segments + " frames=" + FRAMES.size() + " missing=" + missing
                + " duplicates=" + duplicates + " cleared=" + cleared + " frameP95ms=" + p95(FRAMES);
        if (isHost) report += " tickP95ms=" + p95(TICKS) + " bytes=" + bytes + " entities=" + peak + " extraTickets=0";
        if (projection == null || missing != 0 || duplicates != 0 || segments != (host ? 1 : 2) || !cleared)
            throw new IllegalStateException(report);
        if (!recorded) Gensokyou.LOGGER.info("[DOLL-RELAY] {}", report);
        recorded = true;
        return report;
    }

    private static double p95(List<Long> values) {
        values.sort(Long::compare);
        return values.isEmpty() ? 0 : values.get((int) Math.ceil(values.size()*.95)-1) / 1e6;
    }
}
