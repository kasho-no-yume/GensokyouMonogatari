package com.bitsson.gensokyou.client;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.worldgen.eientei.Eientei;
import com.bitsson.gensokyou.worldgen.eientei.PalacePassage;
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
public final class EienteiEffects {
    private static final DustParticleOptions MIST = new DustParticleOptions(new Vector3f(.68F, .26F, .95F), 3.4F);
    private EienteiEffects() {}

    @SubscribeEvent
    public static void mist(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        var pos = mc.player.blockPosition();
        var origin = Eientei.ORIGIN;
        if (Math.abs(pos.getX()-origin.getX()) > 27 || pos.getZ()-origin.getZ() < -54
                || pos.getZ()-origin.getZ() > 9 || pos.getY() < origin.getY() || pos.getY() > origin.getY()+17
                || !Eientei.protects(mc.level, pos)) return;
        var rng = mc.level.random;
        for (int i = 0; i < 7; i++) {
            boolean seam = i < 3;
            mc.level.addParticle(MIST, (seam ? origin.getX()+.5 : pos.getX())+rng.nextGaussian()*(seam ? 2 : 6),
                    origin.getY()+1+rng.nextDouble()*(seam ? 4 : 1.3),
                    seam ? origin.getZ()-8.9 : pos.getZ()+rng.nextGaussian()*4, .018, .006, .01);
        }
    }

    @SubscribeEvent
    public static void fireRobe(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        var mc = Minecraft.getInstance();
        var camera = event.getCamera().getPosition();
        var pos = BlockPos.containing(camera);
        var origin = Eientei.ORIGIN;
        if (mc.level == null || Math.abs(pos.getX()-origin.getX()) > 30 || pos.getY() >= origin.getY()-6
                || pos.getZ()-origin.getZ() < 30 || pos.getZ()-origin.getZ() > 90 || !Eientei.protects(mc.level, pos)) return;
        var pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(origin.getX()-camera.x, origin.getY()-camera.y, origin.getZ()-camera.z);
        var buffers = mc.renderBuffers().bufferSource();
        var fill = buffers.getBuffer(RenderType.debugFilledBox());
        var passage = PalacePassage.ROBE;
        for (int i = 0; i < 3; i++) {
            double z = passage.row(i)+.5;
            long time = mc.level.getGameTime();
            if (passage.open(time, i)) {
                boolean closing = !passage.open(time+12, i);
                LevelRenderer.addChainedFilledBoxVertices(pose, fill, -10, -31, z-.6, 11, -30.9, z+.6,
                        closing ? 1 : .14F, closing ? .7F : 1, closing ? .06F : .94F, .97F);
            } else {
                LevelRenderer.addChainedFilledBoxVertices(pose, fill, -10, -31, z-.09, 11, -21, z+.09, 1, .14F, .04F, .6F);
                for (int x = -10; x < 11; x += 2) {
                    double top = -28+1.5*Math.sin(x+time*.2);
                    LevelRenderer.addChainedFilledBoxVertices(pose, fill, x, -31, z-.13, x+.8, top, z+.13, 1, .69F, .1F, .8F);
                }
            }
        }
        buffers.endBatch(RenderType.debugFilledBox());
        pose.popPose();
    }
}
