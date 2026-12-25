package com.bitsson.gensokyou.client;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.worldgen.scarlet.ScarletMansion;
import com.bitsson.gensokyou.worldgen.scarlet.ScarletRays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class ScarletMansionEffects {
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(.83F, .035F, .12F), 3F);
    private ScarletMansionEffects() {}

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        var level = Minecraft.getInstance().level;
        var camera = event.getCamera().getPosition();
        var pos = BlockPos.containing(camera);
        if (level == null || !ScarletMansion.inBounds(level, pos)) return;
        var origin = ScarletMansion.ORIGIN;
        var local = pos.subtract(origin);
        if (Math.abs(local.getX()) > 10 || local.getZ() < -17 || local.getZ() > 23
                || local.getY() < -80 || local.getY() > -72 || !ScarletMansion.protects(level, pos)) return;
        var pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(origin.getX()-camera.x, origin.getY()-camera.y, origin.getZ()-camera.z);
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var fill = buffers.getBuffer(RenderType.debugFilledBox());
        for (var b : ScarletRays.BARS) {
            LevelRenderer.addChainedFilledBoxVertices(pose, fill, b.minX(), b.minY(), b.minZ(),
                    b.maxX(), b.maxY(), b.maxZ(), 1, .09F, .23F, .94F);
        }
        buffers.endBatch(RenderType.debugFilledBox());
        pose.popPose();
    }

    @SubscribeEvent
    public static void mist(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        var pos = mc.player.blockPosition();
        if (!ScarletMansion.inBounds(mc.level, pos)) return;
        var p = pos.subtract(ScarletMansion.ORIGIN);
        if (p.getY() < 29 || p.getY() >= 49 || Math.abs(p.getX()) >= 41 || p.getZ() <= -119 || p.getZ() >= -76
                || !ScarletMansion.protects(mc.level, pos)) return;
        var rng = mc.level.random;
        for (int i = 0; i < 6; i++) {
            mc.level.addParticle(BLOOD, pos.getX()+rng.nextGaussian()*6, ScarletMansion.ORIGIN.getY()+29+rng.nextDouble()*1.2,
                    pos.getZ()+rng.nextGaussian()*6, .015, .003, 0);
        }
    }
}
