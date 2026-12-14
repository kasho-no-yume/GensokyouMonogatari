package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.entity.AliceDollEntity;
import com.bitsson.gensokyou.network.DollFlightPayload;
import com.bitsson.gensokyou.network.DollFlightPayload.View;
import com.bitsson.gensokyou.registry.ModEntityTypes;
import com.bitsson.gensokyou.ritual.doll.DollThread;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.AABB;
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
    /** Test-kit hook after a visible section of silk has been submitted. */
    public static java.util.function.BiConsumer<DollThread, Boolean> onThreadRendered;

    private static final class Flight {
        AliceDollEntity model;
        final DollFlightPayload.Identity identity;
        final AliceDollEntity.Appearance appearance;
        final DollFlightMotion motion = new DollFlightMotion();

        Flight(DollFlightPayload.Identity identity) {
            this.identity = identity;
            appearance = AliceDollEntity.Appearance.randomFor(new UUID(0L, identity.seed()));
        }

        AliceDollEntity body(ClientLevel level, Vec3 point, int tick) {
            if (model == null) {
                model = ModEntityTypes.ALICE_DOLL.get().create(level);
                model.setUUID(motion.latest().projection());
                model.setNoAi(true); model.setNoGravity(true); model.noPhysics = true;
                model.setAppearance(appearance);
                model.setThreadAnchor(identity.home(), identity.epoch());
            }
            model.setPresentation(motion.hovering() ? AliceDollEntity.Presentation.HOVERING : AliceDollEntity.Presentation.FLYING);
            model.setYRot(motion.yaw()); model.yRotO = motion.yaw();
            model.yBodyRotO = model.yBodyRot = model.yHeadRotO = model.yHeadRot = motion.yaw();
            model.setPos(point); model.xo = point.x; model.yo = point.y; model.zo = point.z;
            model.tickCount = tick;
            return model;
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
            if (sample.view() == View.REMOVE) {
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
                FLIGHTS.computeIfAbsent(key, ignored -> new Flight(id));
            }
            var flight = FLIGHTS.get(key);
            if (flight != null) {
                flight.motion.accept(payload.serverTick(), sample);
                if (sample.view() == View.THREAD) flight.model = null;
            }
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
        // ClientLevel game time is reset by vanilla time sync. Renderer ticks continue monotonically.
        int tick = event.getRenderTick();
        double frame = tick + (double) partial;
        double radius = mc.options.getEffectiveRenderDistance() * 16.0;
        var flights = FLIGHTS.values().iterator();
        while (flights.hasNext()) {
            var flight = flights.next();
            var sample = flight.motion.latest();
            Vec3 point = flight.motion.position(frame);
            // Pedestals render after this pass. Release the seat in the very frame that reaches the locator.
            if (sample.view() == View.LANDING && flight.motion.hovering()) {
                AWAY.remove(flight.identity.doll(), sample.projection());
                flights.remove();
                continue;
            }
            boolean threadOnly = sample.view() == View.THREAD;
            if (!threadOnly && !loaded(mc.level, point)) point = sample.position();
            var silk = DollThread.between(flight.identity.home(), point).clip(camera, radius);
            if (silk != null && event.getFrustum().isVisible(new AABB(silk.start(), silk.end()).inflate(.16))) {
                drawThread(silk, camera, frame, pose, buffers, AliceDollGeoRenderer.silk(flight.appearance.color()));
                if (onThreadRendered != null) onThreadRendered.accept(silk, threadOnly);
            }
            if (threadOnly || !loaded(mc.level, point)) continue;
            var model = flight.body(mc.level, point, tick);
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

    private static boolean loaded(ClientLevel level, Vec3 point) {
        return level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(point.x), SectionPos.blockToSectionCoord(point.z));
    }

    private static void drawThread(DollThread silk, Vec3 camera, double frame, PoseStack pose, MultiBufferSource buffers, int rgb) {
        var lines = buffers.getBuffer(RenderType.lines());
        var start = silk.start().subtract(camera);
        var end = silk.end().subtract(camera);
        int count = Math.clamp((int) Math.ceil(start.distanceTo(end)), 2, 16);
        Vec3 last = start;
        for (int i = 1; i <= count; i++) {
            double t = i / (double) count;
            double wave = Math.sin(Math.PI * t) * (.11 + .04 * Math.sin(frame * .15 + 12 * t));
            Vec3 point = start.lerp(end, t).subtract(0, wave, 0);
            Vec3 normal = point.subtract(last).normalize();
            vertex(lines, pose.last(), last, normal, rgb);
            vertex(lines, pose.last(), point, normal, rgb);
            last = point;
        }
    }

    private static void vertex(VertexConsumer lines, PoseStack.Pose pose, Vec3 point, Vec3 normal, int rgb) {
        lines.addVertex(pose.pose(), (float) point.x, (float) point.y, (float) point.z)
                .setColor(0xCF000000 | rgb).setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }

    private static void clear() { FLIGHTS.clear(); AWAY.clear(); sequence = 0; }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) { if (event.getLevel().isClientSide()) clear(); }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }
}
