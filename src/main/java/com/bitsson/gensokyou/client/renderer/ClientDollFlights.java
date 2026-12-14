package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.entity.AliceDollEntity;
import com.bitsson.gensokyou.network.DollFlightPayload;
import com.bitsson.gensokyou.registry.ModEntityTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** The render pass owns the body and thread together, even when the vanilla tracker enters or leaves. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class ClientDollFlights {
    private static final Map<UUID, Flight> FLIGHTS = new HashMap<>();
    private static final Map<UUID, UUID> AWAY = new HashMap<>();
    private static long sequence;
    private static AliceDollEntity rendering;

    private static final class Flight {
        final AliceDollEntity model;
        final DollFlightPayload.Identity identity;
        Vec3 from, to;
        long tick;
        int elapsed;
        Flight(ClientLevel level, DollFlightPayload.Sample sample) {
            identity = sample.identity();
            model = ModEntityTypes.ALICE_DOLL.get().create(level);
            model.setUUID(sample.projection());
            model.setNoAi(true); model.setNoGravity(true); model.noPhysics = true;
            model.setAppearance(AliceDollEntity.Appearance.randomFor(new UUID(0L, identity.seed())));
            model.setThreadAnchor(identity.home(), identity.epoch());
        }

        void accept(DollFlightPayload.Sample sample, long time) {
            // Interpolate only between committed positions. A suspended or skipped ledger tick has no extrapolation.
            from = to == null || sample.hovering() ? sample.position() : to;
            to = sample.position(); tick = time; elapsed = sample.elapsed();
            model.setPresentation(sample.hovering() ? AliceDollEntity.Presentation.HOVERING : AliceDollEntity.Presentation.FLYING);
            model.setYRot(sample.yaw()); model.yRotO = sample.yaw();
            model.yBodyRotO = model.yBodyRot = model.yHeadRotO = model.yHeadRot = sample.yaw();
        }
    }

    private ClientDollFlights() { }
    static boolean owns(AliceDollEntity doll) { return rendering == doll; }
    static boolean away(UUID doll) { return AWAY.containsKey(doll); }
    public static int visibleCount() { return FLIGHTS.size(); }

    public static void receive(DollFlightPayload payload) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(payload.dimension()) || payload.sequence() <= sequence) return;
        sequence = payload.sequence();
        for (var sample : payload.samples()) {
            var key = sample.projection();
            if (sample.position() == null) {
                Flight old = FLIGHTS.remove(key);
                if (old != null) AWAY.remove(old.identity.doll(), key);
                continue;
            }
            if (sample.identity() != null) {
                var id = sample.identity();
                var old = FLIGHTS.get(AWAY.get(id.doll()));
                if (old != null && old.identity.workshop().equals(id.workshop()) && old.identity.epoch() > id.epoch()) continue;
                var previous = AWAY.put(id.doll(), key);
                if (previous != null && !previous.equals(key)) FLIGHTS.remove(previous);
                FLIGHTS.computeIfAbsent(key, ignored -> new Flight(level, sample));
            }
            var flight = FLIGHTS.get(key);
            if (flight != null) flight.accept(sample, level.getGameTime());
        }
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || FLIGHTS.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var camera = event.getCamera().getPosition();
        var partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        long tick = mc.level.getGameTime();
        for (var flight : FLIGHTS.values()) {
            var model = flight.model;
            var point = flight.from.lerp(flight.to, Math.clamp(tick - flight.tick + partial, 0, 1));
            if (!mc.level.hasChunkAt(BlockPos.containing(point))) point = flight.to;
            if (!mc.level.hasChunkAt(BlockPos.containing(point))) continue;
            model.setPos(point); model.xo = point.x; model.yo = point.y; model.zo = point.z;
            model.tickCount = (int) (tick & Integer.MAX_VALUE);
            if (!event.getFrustum().isVisible(model.getBoundingBox().inflate(1))) continue;
            pose.pushPose();
            try {
                pose.translate(point.x-camera.x, point.y-camera.y, point.z-camera.z);
                rendering = model;
                int light = LevelRenderer.getLightColor(mc.level, model.blockPosition().above());
                mc.getEntityRenderDispatcher().getRenderer(model).render(model, model.getYRot(), partial, pose, buffers, light);
            } finally { rendering = null; pose.popPose(); }
        }
    }

    private static void clear() { FLIGHTS.clear(); AWAY.clear(); sequence = 0; }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) { if (event.getLevel().isClientSide()) clear(); }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }
}
