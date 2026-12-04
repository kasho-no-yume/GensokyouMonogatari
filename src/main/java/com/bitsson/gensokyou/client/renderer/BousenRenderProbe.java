package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.joml.Quaternionf;

/** Temporary frame-level probe for the Bousen block-entity culling/render path. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class BousenRenderProbe {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.bousenRenderProbe");
    private static boolean armed;
    private static boolean boundsThisFrame;
    private static boolean renderThisFrame;
    private static boolean batchThisFrame;
    private static BlockPos position = BlockPos.ZERO;
    private static int kind;
    private static boolean effectsEnabled;
    private static long mask;
    private static String bounds = "-";
    private static int total = -1;
    private static int unlit = -1;
    private static int emitted = -1;
    private static Quaternionf renderRotation = ENABLED ? new Quaternionf() : null;

    private static boolean lastBounds;
    private static boolean lastRender;
    private static boolean lastBatch;
    private static int lastKind;
    private static boolean lastEffectsEnabled;
    private static long lastMask;
    private static String lastBoundsText = "-";
    private static int lastTotal = -1;
    private static int lastUnlit = -1;
    private static int lastEmitted = -1;
    private static Quaternionf lastRotation = ENABLED ? new Quaternionf() : null;
    private static boolean hasLastRotation;
    private static long frame;

    private BousenRenderProbe() {}

    static void recordBounds(BlockPos pos, int renderKind, long litMask, AABB box, Quaternionf rotation) {
        if (!ENABLED) return;
        position = pos.immutable();
        kind = renderKind;
        mask = litMask;
        bounds = box.toString();
        renderRotation = new Quaternionf(rotation);
        boundsThisFrame = true;
    }

    static void recordRender(BlockPos pos, int renderKind, long litMask, boolean effects, Quaternionf rotation) {
        if (!ENABLED) return;
        position = pos.immutable();
        kind = renderKind;
        mask = litMask;
        effectsEnabled = effects;
        renderRotation = new Quaternionf(rotation);
        renderThisFrame = true;
    }

    static void recordBatch(int candleCount, int unlitCount, int emittedCount) {
        if (!ENABLED) return;
        total = candleCount;
        unlit = unlitCount;
        emitted = emittedCount;
        batchThisFrame = true;
    }

    @SubscribeEvent
    public static void onRenderFrame(RenderFrameEvent.Post event) {
        if (!ENABLED) return;
        boolean seen = boundsThisFrame || renderThisFrame || batchThisFrame;
        if (seen) armed = true;
        if (!armed) return;

        Minecraft minecraft = Minecraft.getInstance();
        Quaternionf camera = minecraft.gameRenderer == null
                ? new Quaternionf(renderRotation)
                : new Quaternionf(minecraft.gameRenderer.getMainCamera().rotation());
        boolean cameraTurned = !hasLastRotation
                || Math.abs(camera.dot(lastRotation)) < 0.99995F;
        boolean stateChanged = !hasLastRotation
                || boundsThisFrame != lastBounds
                || renderThisFrame != lastRender
                || batchThisFrame != lastBatch
                || kind != lastKind
                || effectsEnabled != lastEffectsEnabled
                || mask != lastMask
                || !bounds.equals(lastBoundsText)
                || total != lastTotal
                || unlit != lastUnlit
                || emitted != lastEmitted;

        if (cameraTurned || stateChanged) {
            Gensokyou.LOGGER.info("[bousen-render-probe] frame={} pos={} boundsCalled={} renderCalled={} batchCalled={} kind={} effects={} litMask=0x{} seats={} unlit={} emitted={} box={} cameraQ=({},{},{},{})",
                    frame, position, boundsThisFrame, renderThisFrame, batchThisFrame,
                    kind, effectsEnabled, Long.toHexString(mask), total, unlit, emitted, bounds,
                    camera.x(), camera.y(), camera.z(), camera.w());
        }

        frame++;
        lastBounds = boundsThisFrame;
        lastRender = renderThisFrame;
        lastBatch = batchThisFrame;
        lastKind = kind;
        lastEffectsEnabled = effectsEnabled;
        lastMask = mask;
        lastBoundsText = bounds;
        lastTotal = total;
        lastUnlit = unlit;
        lastEmitted = emitted;
        lastRotation.set(camera);
        hasLastRotation = true;

        boundsThisFrame = false;
        renderThisFrame = false;
        batchThisFrame = false;
        total = -1;
        unlit = -1;
        emitted = -1;
    }
}
