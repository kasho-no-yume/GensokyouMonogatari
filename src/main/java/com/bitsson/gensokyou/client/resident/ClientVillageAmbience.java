package com.bitsson.gensokyou.client.resident;

import com.bitsson.gensokyou.config.GensokyouClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Local, bounded rendering and positional sound scheduler for village landscape sources. */
@EventBusSubscriber(modid = "gensokyou", value = Dist.CLIENT)
public final class ClientVillageAmbience {
    public static final int MAX_ANIMALS = 12;
    public static final int MAX_MICRO_MOTION = 48;
    public static final int MAX_SOUNDS = 4;
    private static final double ACTIVE_RADIUS = 48;
    private static final Map<String, Visual> animals = new LinkedHashMap<>();
    private static final Map<String, Visual> micro = new LinkedHashMap<>();
    private static final Map<String, Long> nextSound = new HashMap<>();
    private static final Map<String, Long> groupLastSound = new HashMap<>();
    private static final List<PlayingSound> playing = new ArrayList<>();
    private static ClientLevel level;
    private static int rejectedLanding;
    private static int recycled;
    private static int lastSoundCount;
    private static long lastTime = Long.MIN_VALUE;
    private static VillageAmbienceTime.Period period;

    private ClientVillageAmbience() {}

    public static void tick(ClientLevel current, ResidentRoute.Point viewer,
                            List<VillageSiteIndex.SiteSource> sources, ResidentGround ground) {
        if (level != current) {
            clear();
            level = current;
        }
        if (current == null || !current.dimension().location().equals(ResourceLocation.parse("gensokyou:gensokyo"))) {
            clearActive();
            return;
        }
        boolean animalsEnabled = GensokyouClientConfig.VILLAGE_ANIMALS_ENABLED.get();
        boolean microEnabled = GensokyouClientConfig.VILLAGE_MICRO_MOTION_ENABLED.get();
        boolean soundEnabled = GensokyouClientConfig.VILLAGE_AMBIENT_AUDIO_ENABLED.get();
        if (!animalsEnabled) removeAll(animals);
        if (!microEnabled) removeAll(micro);
        if (!soundEnabled) stopSounds();
        if (current.getGameTime() == lastTime) return;
        long now = current.getGameTime();
        lastTime = now;
        VillageAmbienceTime.Period nextPeriod = VillageAmbienceTime.at(current.getDayTime());
        if (period != null && period != nextPeriod) {
            period = nextPeriod;
            animals.keySet().removeIf(id -> id.endsWith("butterfly_0") || id.endsWith("butterfly_1"));
            removeAll(micro);
            stopSounds();
        } else period = nextPeriod;
        var visibleSources = sources.stream().filter(source -> distanceSquared(source.position(), viewer) <= ACTIVE_RADIUS * ACTIVE_RADIUS)
                .sorted(Comparator.comparingDouble(source -> distanceSquared(source.position(), viewer))).toList();

        if (animalsEnabled) buildAnimals(current, viewer, visibleSources, ground, now);
        else removeAll(animals);
        if (microEnabled) buildMicro(current, viewer, visibleSources, ground, now);
        else removeAll(micro);
        for (Iterator<PlayingSound> iterator = playing.iterator(); iterator.hasNext();) {
            PlayingSound voice = iterator.next();
            if (!Minecraft.getInstance().getSoundManager().isActive(voice.sound)) { iterator.remove(); continue; }
            if (Math.sqrt(distanceSquared(voice.position, viewer)) > voice.range) {
                voice.sound.stopNow(); iterator.remove(); recycled++;
            }
        }
        if (soundEnabled) scheduleSounds(current, viewer, visibleSources, ground, now);
        lastSoundCount = playing.size();
    }

    private static void buildAnimals(ClientLevel level, ResidentRoute.Point viewer,
                                     List<VillageSiteIndex.SiteSource> sources, ResidentGround ground, long now) {
        Map<String, Visual> next = new LinkedHashMap<>();
        rejectedLanding = 0;
        for (var source : sources) {
            if (source.definition().kind().equals("rest_tree")) {
                var animal = slot(source, "animal");
                if (animal != null) {
                    ResidentRoute.Point cat = landing(level, ground, source, animal.offset(), false);
                    if (cat == null) rejectedLanding++;
                    else add(next, make("cat", source, animal.id(), cat, 0.46F, 0.42F, animalSeed(source, animal.id()), now), MAX_ANIMALS);
                }
                addPerch(next, level, ground, source, new VillageSiteDefinition.Vec(-1, 5, 0), "sparrow_a", now);
                addPerch(next, level, ground, source, new VillageSiteDefinition.Vec(1, 6, 1), "sparrow_b", now);
            } else if (source.definition().kind().equals("flowers")
                    && VillageAmbienceTime.at(level.getDayTime()) == VillageAmbienceTime.Period.DAY) {
                var flower = slot(source, "day");
                if (flower == null) continue;
                ResidentRoute.Point base = landing(level, ground, source, flower.offset(), true);
                if (base == null) { rejectedLanding++; continue; }
                double radius = safeFlightRadius(level, base, flower.radius());
                if (radius < .45) { rejectedLanding++; continue; }
                int count = 1 + (int) (hash(source.identity()) & 1);
                for (int i = 0; i < count; i++) {
                    String id = sourceKey(source, "butterfly_" + i);
                    add(next, new Visual(id, "butterfly_" + (i == 0 ? "a" : "b"), base,
                            Math.min(radius, flower.radius() * 0.55), 0.24F, 0.24F, animalSeed(source, id), now, 0), MAX_ANIMALS);
                }
            }
            if (next.size() >= MAX_ANIMALS) break;
        }
        replace(animals, next);
    }

    private static void addPerch(Map<String, Visual> out, ClientLevel level, ResidentGround ground,
                                 VillageSiteIndex.SiteSource source, VillageSiteDefinition.Vec offset,
                                 String id, long now) {
        if (out.size() >= MAX_ANIMALS) return;
        ResidentRoute.Point position = landing(level, ground, source, offset, false);
        if (position == null) { rejectedLanding++; return; }
        add(out, make("sparrow", source, id, position, 0.24F, 0.22F, animalSeed(source, id), now), MAX_ANIMALS);
    }

    private static void buildMicro(ClientLevel level, ResidentRoute.Point viewer,
                                   List<VillageSiteIndex.SiteSource> sources, ResidentGround ground, long now) {
        Map<String, Visual> next = new LinkedHashMap<>();
        VillageAmbienceTime.Period currentPeriod = VillageAmbienceTime.at(level.getDayTime());
        for (var source : sources) {
            if (source.definition().kind().equals("flowers") && currentPeriod == VillageAmbienceTime.Period.NIGHT) {
                var flower = slot(source, "night");
                if (flower != null) {
                    ResidentRoute.Point base = landing(level, ground, source, flower.offset(), true);
                    if (base != null) {
                        double radius = safeFlightRadius(level, base, flower.radius());
                        if (radius < .45) { rejectedLanding++; continue; }
                        int count = 2 + (int) Math.floorMod(hash(source.identity()), 3);
                        for (int i = 0; i < count; i++) {
                            String id = sourceKey(source, "firefly_" + i);
                            add(next, new Visual(id, "firefly", base, Math.min(radius, flower.radius() * (0.25 + i * .1)),
                                    0.10F, 0.10F, animalSeed(source, id), now, i * 43), MAX_MICRO_MOTION);
                        }
                    } else rejectedLanding++;
                }
            } else if (source.definition().kind().equals("chimney")
                    && openAbove(level, source, slot(source, "smoke"))) {
                var smoke = slot(source, "smoke");
                ResidentRoute.Point base = sitePoint(source, smoke.offset());
                if (phase(now, source.identity(), 200, 600) < 70) {
                    add(next, new Visual(sourceKey(source, "smoke"), "smoke", base, 0,
                            0.30F, 0.45F, animalSeed(source, smoke.id()), now, 0), MAX_MICRO_MOTION);
                }
            } else if (source.definition().kind().equals("rest_tree")) {
                var crown = slot(source, "crown");
                if (crown != null && phase(now, source.identity(), 240, 900) < 55) {
                    ResidentRoute.Point base = sitePoint(source, crown.offset());
                    for (int i = 0; i < 3; i++) {
                        String id = sourceKey(source, "leaf_" + i);
                        add(next, new Visual(id, "leaf", base, 0.2 + i * 0.17,
                                0.18F, 0.18F, animalSeed(source, id), now, i * 18), MAX_MICRO_MOTION);
                    }
                }
            }
            if (next.size() >= MAX_MICRO_MOTION) break;
        }
        replace(micro, next);
    }

    private static void scheduleSounds(ClientLevel current, ResidentRoute.Point viewer,
                                       List<VillageSiteIndex.SiteSource> sources, ResidentGround ground, long now) {
        playing.removeIf(voice -> !Minecraft.getInstance().getSoundManager().isActive(voice.sound));
        for (var source : sources) {
            String kind = source.definition().kind();
            String cue;
            String group;
            double range;
            int minTicks, maxTicks;
            VillageSiteDefinition.Slot at;
            if (kind.equals("rest_tree") && VillageAmbienceTime.at(current.getDayTime()) == VillageAmbienceTime.Period.DAY) {
                cue = "minecraft:entity.parrot.ambient"; group = "bird"; range = 24; minTicks = 160; maxTicks = 500;
                at = slot(source, "animal");
            } else if (kind.equals("flowers") && VillageAmbienceTime.at(current.getDayTime()) == VillageAmbienceTime.Period.NIGHT) {
                cue = "minecraft:entity.bee.pollinate"; group = "insect"; range = 24; minTicks = 160; maxTicks = 500;
                at = slot(source, "night");
            } else if (kind.equals("chime")) {
                cue = "minecraft:block.bell.use"; group = "chime"; range = 12; minTicks = 240; maxTicks = 500;
                at = slot(source, "bell");
            } else continue;
            if (at == null) continue;
            ResidentRoute.Point p = sitePoint(source, at.offset());
            if (distanceSquared(p, viewer) > range * range) continue;
            String id = sourceKey(source, group);
            if (nextSound.getOrDefault(id, 0L) > now) continue;
            long delay = minTicks + Math.floorMod(hash(id + "/" + now), Math.max(1, maxTicks - minTicks + 1));
            nextSound.put(id, now + delay);
            long last = groupLastSound.getOrDefault(group, Long.MIN_VALUE / 2);
            if (now - last < (group.equals("chime") ? 240 : 160) || playing.size() >= MAX_SOUNDS) continue;
            play(p, cue, id, range, Math.max(0.12F, 0.42F * (1.0F - (float) Math.sqrt(distanceSquared(p, viewer)) / (float) range)),
                    0.9F + Math.floorMod(hash(id), 20) * 0.01F, 42);
            groupLastSound.put(group, now);
            break;
        }
        nextSound.keySet().removeIf(id -> sources.stream().noneMatch(source -> id.startsWith(sourceKey(source, ""))));
    }

    private static void play(ResidentRoute.Point pos, String name, String sourcePrefix, double range,
                            float volume, float pitch, int lifetime) {
        SoundEvent event = BuiltInRegistries.SOUND_EVENT.get(ResourceLocation.parse(name));
        if (event == null) return;
        var sound = new VillageCallSound(event, pos.x(), pos.y(), pos.z(), volume, pitch, lifetime);
        Minecraft.getInstance().getSoundManager().play(sound);
        playing.add(new PlayingSound(sourcePrefix, pos, range, sound));
    }

    private static boolean openAbove(ClientLevel level, VillageSiteIndex.SiteSource source, VillageSiteDefinition.Slot slot) {
        if (slot == null) return false;
        ResidentRoute.Point point = sitePoint(source, slot.offset());
        int x = (int) Math.floor(point.x()), y = (int) Math.floor(point.y()), z = (int) Math.floor(point.z());
        for (int dy = 0; dy <= 3; dy++) {
            BlockPos pos = new BlockPos(x, y + dy, z);
            if (!level.hasChunk(x >> 4, z >> 4)) return false;
            var state = level.getBlockState(pos);
            if (!state.getFluidState().isEmpty() || !state.getCollisionShape(level, pos).isEmpty()) return false;
        }
        return true;
    }

    private static double safeFlightRadius(ClientLevel level, ResidentRoute.Point center, double requested) {
        for (double radius = Math.min(3, requested); radius >= .4; radius -= .25) {
            boolean clear = true;
            for (int i = 0; i < 8; i++) {
                double angle = Math.PI * 2 * i / 8;
                int x = (int) Math.floor(center.x() + Math.cos(angle) * radius);
                int y = (int) Math.floor(center.y() + .5);
                int z = (int) Math.floor(center.z() + Math.sin(angle) * radius);
                if (!level.hasChunk(x >> 4, z >> 4)) { clear = false; break; }
                BlockPos pos = new BlockPos(x, y, z);
                var state = level.getBlockState(pos);
                if (!state.getFluidState().isEmpty() || !state.getCollisionShape(level, pos).isEmpty()) { clear = false; break; }
            }
            if (clear) return radius;
        }
        return 0;
    }

    private static ResidentRoute.Point landing(ClientLevel level, ResidentGround ground,
                                                VillageSiteIndex.SiteSource source,
                                                VillageSiteDefinition.Vec offset, boolean openAir) {
        ResidentRoute.Point expected = sitePoint(source, offset);
        int x = (int) Math.floor(expected.x()), z = (int) Math.floor(expected.z());
        if (!level.hasChunk(x >> 4, z >> 4)) return null;
        if (openAir && !openAbove(level, source, new VillageSiteDefinition.Slot("probe", "smoke", offset, null, List.of(), 0))) return null;
        return ground.resolve(expected, 1, false);
    }

    private static VillageSiteDefinition.Slot slot(VillageSiteIndex.SiteSource source, String id) {
        return source.definition().slots().stream().filter(slot -> slot.id().equals(id)).findFirst().orElse(null);
    }
    private static ResidentRoute.Point sitePoint(VillageSiteIndex.SiteSource source, VillageSiteDefinition.Vec offset) {
        return VillageSiteIndex.worldPoint(source.position(), offset, source.facing());
    }
    private static long phase(long now, String id, int min, int max) { return Math.floorMod(now + hash(id), max); }
    private static long hash(String id) { return ResidentAppearance.hash(id); }
    private static long animalSeed(VillageSiteIndex.SiteSource source, String id) { return hash(source.identity() + "/" + id); }
    private static String sourceKey(VillageSiteIndex.SiteSource source, String id) {
        return VillageSiteIndex.sourceIdentity(source) + id;
    }
    private static double distanceSquared(BlockPos pos, ResidentRoute.Point viewer) {
        return distanceSquared(new ResidentRoute.Point(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5), viewer);
    }
    private static double distanceSquared(ResidentRoute.Point a, ResidentRoute.Point b) {
        double dx = a.x() - b.x(), dy = a.y() - b.y(), dz = a.z() - b.z();
        return dx * dx + dy * dy + dz * dz;
    }
    private static void add(Map<String, Visual> out, Visual visual, int limit) {
        if (out.size() < limit) out.put(visual.id, visual);
    }
    private static Visual make(String type, VillageSiteIndex.SiteSource source, String slot,
                               ResidentRoute.Point p, float width, float height, long seed, long now) {
        return new Visual(sourceKey(source, slot), type, p, 0, width, height, seed, now, 0);
    }
    private static void replace(Map<String, Visual> target, Map<String, Visual> next) {
        for (String key : List.copyOf(target.keySet())) if (!next.containsKey(key)) {
            target.remove(key); recycled++;
        }
        for (var entry : next.entrySet()) target.putIfAbsent(entry.getKey(), entry.getValue());
    }
    private static void removeAll(Map<String, Visual> target) { recycled += target.size(); target.clear(); }
    private static void stopSounds() {
        for (var voice : playing) voice.sound.stopNow();
        recycled += playing.size();
        playing.clear(); nextSound.clear(); groupLastSound.clear(); lastSoundCount = 0;
    }
    private static void clearActive() {
        removeAll(animals); removeAll(micro); stopSounds();
        rejectedLanding = 0;
    }
    public static void clear() {
        clearActive(); level = null; lastTime = Long.MIN_VALUE; period = null;
    }
    public static void resourcesReloaded() { clearActive(); }
    public static void forgetSource(String prefix) {
        removeByPrefix(animals, prefix); removeByPrefix(micro, prefix);
        for (Iterator<PlayingSound> iterator = playing.iterator(); iterator.hasNext();) {
            var sound = iterator.next();
            if (sound.sourcePrefix.startsWith(prefix)) { sound.sound.stopNow(); iterator.remove(); recycled++; }
        }
        nextSound.keySet().removeIf(key -> key.startsWith(prefix));
    }
    private static void removeByPrefix(Map<String, Visual> values, String prefix) {
        int before = values.size(); values.keySet().removeIf(key -> key.startsWith(prefix)); recycled += before - values.size();
    }
    public static int recycledCount() { return recycled; }
    public static String debugStatus() {
        return "环境：动物 " + animals.size() + "/" + MAX_ANIMALS + "，微动态 " + micro.size() + "/" + MAX_MICRO_MOTION
                + "，声音 " + lastSoundCount + "/" + MAX_SOUNDS + "，落点无效 " + rejectedLanding;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || animals.isEmpty() && micro.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != level || mc.player == null) return;
        var camera = event.getCamera().getPosition();
        var poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        long gameTime = mc.level.getGameTime();
        float partial = mc.isPaused() ? 0 : event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double time = gameTime + partial;
        var frustum = event.getFrustum();
        var orientation = event.getCamera().rotation();
        int drawnAnimals = draw(mc.level, animals.values(), camera, time, poseStack, buffers, frustum, orientation, false);
        int drawnMicro = draw(mc.level, micro.values(), camera, time, poseStack, buffers, frustum, orientation, true);
            if (drawnAnimals + drawnMicro > 0) {
                for (String sprite : List.of("cat", "cat_alert", "sparrow", "sparrow_wing", "butterfly_a", "butterfly_b",
                    "smoke", "leaf", "firefly")) {
                    buffers.endBatch(sprite.equals("smoke") ? RenderType.entityTranslucent(texture(sprite))
                            : RenderType.entityCutoutNoCull(texture(sprite)));
                }
            }
    }

    private static int draw(ClientLevel level, Iterable<Visual> values, Vec3 camera, double time,
                            com.mojang.blaze3d.vertex.PoseStack poses, MultiBufferSource.BufferSource buffers,
                            net.minecraft.client.renderer.culling.Frustum frustum,
                            org.joml.Quaternionf orientation, boolean microMotion) {
        int count = 0;
        for (Visual visual : values) {
            if (visual.type.equals("butterfly_a") || visual.type.equals("butterfly_b") || visual.type.equals("firefly")) {
                double angle = time * (visual.type.equals("firefly") ? .055 : .035) + visual.phase;
                double radius = visual.radius;
                visual.x = visual.base.x() + Math.cos(angle) * radius;
                visual.z = visual.base.z() + Math.sin(angle) * radius;
                visual.y = visual.base.y() + .45 + Math.sin(angle * 1.6) * .17;
            } else if (visual.type.equals("leaf")) {
                double life = fractionalPeriod(time + visual.offset, 120);
                visual.x = visual.base.x() + Math.sin((life + visual.phase) * Math.PI * 2) * .35;
                visual.z = visual.base.z() + Math.cos((life + visual.phase) * Math.PI * 2) * .28;
                visual.y = visual.base.y() + 1.2 - life * 1.2;
            } else if (visual.type.equals("smoke")) {
                double life = fractionalPeriod(time + visual.phase * 70, 70);
                visual.x = visual.base.x() + Math.sin(life * Math.PI * 2) * .12;
                visual.z = visual.base.z() + Math.cos(life * Math.PI * 2) * .12;
                visual.y = visual.base.y() + life * 1.4;
            } else {
                visual.x = visual.base.x(); visual.y = visual.base.y(); visual.z = visual.base.z();
            }
            double distance = camera.distanceToSqr(visual.x, visual.y, visual.z);
            if (distance > ACTIVE_RADIUS * ACTIVE_RADIUS) continue;
            AABB box = new AABB(visual.x - visual.width, visual.y - visual.height, visual.z - visual.width,
                    visual.x + visual.width, visual.y + visual.height, visual.z + visual.width);
            if (!frustum.isVisible(box)) continue;
            String sprite = visual.type;
            if (sprite.equals("cat") && Math.floorMod((long) time + (long) (visual.phase * 260), 260) < 16) sprite = "cat_alert";
            if (sprite.equals("sparrow") && Math.floorMod((long) time + (long) (visual.phase * 8), 8) < 4) sprite = "sparrow_wing";
            if (sprite.equals("butterfly_a") || sprite.equals("butterfly_b")) {
                if (Math.floorMod((long) time + (long) (visual.phase * 18), 18) >= 9) sprite = sprite.equals("butterfly_a") ? "butterfly_b" : "butterfly_a";
            }
            int light = sprite.equals("firefly") ? 0x00F000F0
                    : LevelRenderer.getLightColor(level, BlockPos.containing(visual.x, visual.y, visual.z));
            var type = sprite.equals("smoke") ? RenderType.entityTranslucent(texture(sprite))
                    : RenderType.entityCutoutNoCull(texture(sprite));
            poses.pushPose();
            poses.translate(visual.x - camera.x, visual.y - camera.y, visual.z - camera.z);
            poses.mulPose(orientation);
            poses.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180));
            var out = buffers.getBuffer(type);
            float halfWidth = visual.width, halfHeight = visual.height;
            int alpha = visual.type.equals("smoke") ? 145 : visual.type.equals("leaf") ? 235 : 255;
            vertex(out, poses, -halfWidth, -halfHeight, 0, 0, 1, light, alpha);
            vertex(out, poses, halfWidth, -halfHeight, 0, 1, 1, light, alpha);
            vertex(out, poses, halfWidth, halfHeight, 0, 1, 0, light, alpha);
            vertex(out, poses, -halfWidth, halfHeight, 0, 0, 0, light, alpha);
            poses.popPose();
            count++;
        }
        return count;
    }

    private static void vertex(com.mojang.blaze3d.vertex.VertexConsumer consumer,
                                com.mojang.blaze3d.vertex.PoseStack poses, float x, float y, float z,
                                float u, float v, int light, int alpha) {
        consumer.addVertex(poses.last().pose(), x, y, z).setColor(255, 255, 255, alpha).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(poses.last(), 0, 0, 1);
    }

    private static ResourceLocation texture(String name) { return ResourceLocation.fromNamespaceAndPath("gensokyou", "textures/entity/village_ambience/" + name + ".png"); }
    private static double fractionalPeriod(double time, double period) { return time / period - Math.floor(time / period); }

    private static final class Visual {
        final String id, type;
        final ResidentRoute.Point base;
        final double radius, phase;
        final float width, height;
        final long seed, created;
        final double offset;
        double x, y, z;
        Visual(String id, String type, ResidentRoute.Point base, double radius, float width, float height,
               long seed, long created, double offset) {
            this.id = id; this.type = type; this.base = base; this.radius = radius;
            this.width = width; this.height = height; this.seed = seed; this.phase = (seed & 0xffff) * (Math.PI * 2 / 65536.0);
            this.created = created; this.offset = offset;
            x = base.x(); y = base.y(); z = base.z();
        }
    }
    private record PlayingSound(String sourcePrefix, ResidentRoute.Point position, double range, VillageCallSound sound) {}
}
