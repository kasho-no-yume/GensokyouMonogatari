package com.bitsson.gensokyou.client.resident;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.client.resident.ResidentRoute.Point;
import com.bitsson.gensokyou.config.GensokyouClientConfig;
import com.bitsson.gensokyou.registry.ModSounds;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.*;

/** Minecraft adapters for the local schedule. The renderer samples a read-only frame. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class ClientVillageAmbience {
    private static final VillageAmbience scene = new VillageAmbience();
    private static final Map<String,RenderType> sprites = new HashMap<>();
    private static ClientLevel level;
    private static VillageAmbience.Settings settings = new VillageAmbience.Settings(false,false,false);
    private static int drawnAnimals, drawnMicro;

    private ClientVillageAmbience() {}

    static void tick(ClientLevel current, Point viewer, List<VillageSiteIndex.SiteSource> sources, ResidentGround ground) {
        if (level != current) { clear(); level = current; }
        var options = Minecraft.getInstance().options;
        settings = new VillageAmbience.Settings(GensokyouClientConfig.VILLAGE_ANIMALS_ENABLED.get(),
                GensokyouClientConfig.VILLAGE_MICRO_MOTION_ENABLED.get(),
                GensokyouClientConfig.VILLAGE_AMBIENT_AUDIO_ENABLED.get()
                        && options.getSoundSourceVolume(SoundSource.MASTER) > 0
                        && options.getSoundSourceVolume(SoundSource.AMBIENT) > 0);
        scene.tick(current.getGameTime(),current.getDayTime(),viewer,sources,new Space(current,ground),settings,
                (call,point,pitch) -> {
                    var event = ModSounds.ALL.get("village/" + call.name).get();
                    var sound = new VillageCallSound(event,point.x(),point.y(),point.z(),call.volume,pitch,46);
                    Minecraft.getInstance().getSoundManager().play(sound);
                    return sound;
                });
    }

    private record Space(ClientLevel level, ResidentGround ground) implements VillageAmbience.Space {
        public Point floor(Point p,boolean perch) {
            var support = BlockPos.containing(p.x(),p.y()-.01,p.z());
            if (!level.hasChunk(support.getX()>>4,support.getZ()>>4)) return null;
            var state = level.getBlockState(support);
            if (perch && !tree(state.getBlock()) || !state.getFluidState().isEmpty()) return null;
            if (!state.isCollisionShapeFullBlock(level,support)) return null;
            return clear(p,perch ? .4 : .46,perch ? .7 : .76) ? p : null;
        }

        public Point canopy(Point p) {
            int x = (int)Math.floor(p.x()), z = (int)Math.floor(p.z());
            if (!level.hasChunk(x>>4,z>>4)) return null;
            for (int dy=0;dy<=3;dy++) {
                var pos = BlockPos.containing(p.x(),p.y()+dy,p.z());
                if (!tree(level.getBlockState(pos).getBlock())) continue;
                if (clear(new Point(p.x(),pos.getY()-3,p.z()),.45,2.99)) return new Point(p.x(),pos.getY(),p.z());
                break;
            }
            return null;
        }

        private static boolean tree(net.minecraft.world.level.block.Block block) {
            var id = BuiltInRegistries.BLOCK.getKey(block);
            return id.getNamespace().equals(Gensokyou.MODID) && (id.getPath().equals("village_zelkova") || id.getPath().equals("village_bark"));
        }

        public boolean clear(Point p,double r,double h) {
            return ground.dryClear(new AABB(p.x()-r,p.y()+.001,p.z()-r,p.x()+r,p.y()+h,p.z()+r));
        }
    }

    static void clear() { scene.clear(); level = null; drawnAnimals = drawnMicro = 0; }
    static void forgetSource(String prefix) { scene.forgetSource(prefix); }
    public static int animals() { return scene.animals().size(); }
    public static int micro() { return scene.micro().size(); }
    public static int sounds() { return scene.sounds(); }
    public static int scheduled() { return scene.scheduled(); }
    public static int drawnAnimals() { return drawnAnimals; }
    public static int drawnMicro() { return drawnMicro; }
    public static int invalid() { return scene.invalid(); }
    public static int budgetRejected() { return scene.refused(); }
    public static int recycledCount() { return scene.recycled(); }
    public static String debugStatus() {
        var counts = new EnumMap<VillageAmbience.Kind,Integer>(VillageAmbience.Kind.class);
        for (var visual : scene.animals()) counts.merge(visual.kind(),1,Integer::sum);
        for (var visual : scene.micro()) counts.merge(visual.kind(),1,Integer::sum);
        return "环境：动物 " + (settings.animals() ? animals()+"/12" : "关") + "，微动态 " + (settings.micro() ? micro()+"/48" : "关")
                + "，声音 " + (settings.sound() ? sounds()+"/4" : "关") + "，待播 " + scheduled()
                + "，绘制 " + drawnAnimals + "/" + drawnMicro + "，落点无效 " + scene.invalid() + "，预算拒绝 " + scene.refused()
                + " " + counts;
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        drawnAnimals = drawnMicro = 0;
        Minecraft mc = Minecraft.getInstance();
        if (level == null || mc.level != level || mc.player == null || animals()+micro()==0) return;
        boolean paused = mc.isPaused();
        double time = level.getGameTime() + (mc.isPaused() ? 0d : (double)event.getPartialTick().getGameTimeDeltaPartialTick(false));
        var buffers = mc.renderBuffers().bufferSource();
        var camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        Set<RenderType> used = new LinkedHashSet<>();
        for (var objects : List.of(scene.animals(),scene.micro())) {
            for (var visual : objects) {
                var frame = visual.frame(time);
                var p = frame.point();
                float size = frame.size();
                if (frame.alpha() < .01 || camera.distanceToSqr(p.x(),p.y(),p.z()) > VillageAmbience.RADIUS*VillageAmbience.RADIUS) continue;
                if (!event.getFrustum().isVisible(new AABB(p.x()-size,p.y()-size,p.z()-size,p.x()+size,p.y()+size,p.z()+size))) continue;
                var block = BlockPos.containing(p.x(),p.y(),p.z());
                if (!level.hasChunk(block.getX()>>4,block.getZ()>>4)) continue;
                int light = visual.kind()==VillageAmbience.Kind.FIREFLY ? 0x00F000F0 : LevelRenderer.getLightColor(level,block);
                var type = sprites.computeIfAbsent(frame.sprite(), name -> RenderType.entityTranslucent(
                        Gensokyou.id("textures/entity/village_ambience/" + name + ".png")));
                used.add(type);
                pose.pushPose();
                pose.translate(p.x()-camera.x,p.y()-camera.y,p.z()-camera.z);
                if (paused) pose.mulPose(event.getCamera().rotation());
                else if (visual.kind()==VillageAmbience.Kind.CAT || visual.kind()==VillageAmbience.Kind.SPARROW)
                    pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-event.getCamera().getYRot()));
                else pose.mulPose(event.getCamera().rotation());
                var out = buffers.getBuffer(type);
                int alpha = Math.round(255*frame.alpha());
                vertex(out,pose,-size,-size,0,1,light,alpha);
                vertex(out,pose,size,-size,1,1,light,alpha);
                vertex(out,pose,size,size,1,0,light,alpha);
                vertex(out,pose,-size,size,0,0,light,alpha);
                pose.popPose();
                if (objects == scene.animals()) drawnAnimals++; else drawnMicro++;
            }
        }
        used.forEach(buffers::endBatch);
    }

    private static void vertex(VertexConsumer out, PoseStack pose, float x, float y, float u, float v, int light, int alpha) {
        out.addVertex(pose.last().pose(),x,y,0).setColor(255,255,255,alpha).setUv(u,v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(),0,0,1);
    }
}
