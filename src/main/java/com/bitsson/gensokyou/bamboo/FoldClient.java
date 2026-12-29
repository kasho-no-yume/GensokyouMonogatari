package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.bamboo.FoldPackets.*;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.network.ModNetworking;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.bamboo.BambooCompassRoute;
import com.bitsson.gensokyou.worldgen.bamboo.BambooExitRoute;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Mesh ownership is per real section, not per view. A section can be drawn through several windows. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class FoldClient {
    private static final Map<Long, RenderSection> MESHES = new HashMap<>();
    private static final Map<Integer, Window> WINDOWS = new HashMap<>();
    private static final Map<Integer, Integer> CONFIRMED = new HashMap<>(), SENT = new HashMap<>(), SINCE = new HashMap<>();
    private static ClientLevel world;
    private static CompletableFuture<BambooCompassRoute> compass;
    private static CompletableFuture<BambooExitRoute> exits;
    private static SectionRenderDispatcher dispatcher;
    private static int round, age;

    private FoldClient() {}

    static void layout(Level level, Layout packet) {
        clear();
        world = (ClientLevel) level;
        var plan = new BambooPlan(packet.size(), List.of(), packet.swaps(), packet.staggered());
        boolean folded = !packet.swaps().isEmpty();
        FoldSpace.attach(level, folded ? plan : null);
        if (folded) {
            Minecraft.getInstance().getMainRenderTarget().enableStencil();
        }
        if (HakureiShrineLandmark.isGensokyo(level)) {
            var geography = new GensokyoLayout(packet.geography());
            if (folded) {
                geography.enableBambooFolds();
                GroveMist.set(geography);
                compass = CompletableFuture.supplyAsync(() -> BambooCompassRoute.build(geography, plan), Util.backgroundExecutor());
            }
            exits = CompletableFuture.supplyAsync(() -> new BambooExitRoute(geography, plan), Util.backgroundExecutor());
        }
    }

    static BambooExitRoute exits(Level level) {
        return world == level && exits != null ? exits.getNow(null) : null;
    }

    public static BambooCompassRoute compass(Level level) {
        return world == level && compass != null ? compass.getNow(null) : BambooCompassRoute.ORDINARY;
    }

    static void view(View packet) {
        if (world == null || packet.tick() <= round) return;
        round = packet.tick();
        age = 0;
        var previous = new HashMap<>(WINDOWS);
        WINDOWS.clear();
        for (var window : packet.windows()) WINDOWS.put(window.id(), window);
        CONFIRMED.keySet().removeIf(i -> !Objects.equals(previous.get(i), WINDOWS.get(i)));
        SINCE.keySet().retainAll(WINDOWS.keySet());
        WINDOWS.forEach((id, window) -> {
            if (!window.equals(previous.get(id))) SINCE.put(id, round);
        });
        SENT.keySet().retainAll(WINDOWS.keySet());
    }

    static void confirm(Ready response) {
        for (int id : response.ids()) if (WINDOWS.containsKey(id) && SINCE.get(id) <= response.tick()
                && SENT.getOrDefault(id, -1) >= response.tick()) CONFIRMED.merge(id, response.tick(), Math::max);
    }

    public static boolean ready(int id) {
        return WINDOWS.containsKey(id) && round + age - CONFIRMED.getOrDefault(id, -100) <= FoldWatch.TTL && drawable(WINDOWS.get(id));
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload e) {
        if (e.getLevel() == world) clear();
    }

    private static void clear() {
        GroveMist.close();
        GroveRabbits.clear();
        compass = null;
        exits = null;
        world = null;
        dispatcher = null;
        round = age = 0;
        WINDOWS.clear();
        CONFIRMED.clear();
        SENT.clear();
        SINCE.clear();
        MESHES.values().forEach(RenderSection::releaseBuffers);
        MESHES.clear();
    }

    public static void dirty(int x, int y, int z) {
        if (MESHES.isEmpty()) return;
        var section = MESHES.get(SectionPos.asLong(x, y, z));
        if (section != null) section.setDirty(false);
    }

    static Collection<RenderSection> meshes() { return MESHES.values(); }

    @SubscribeEvent public static void update(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (world == null || mc.level != world || mc.player == null || mc.isPaused()) return;
        GroveRabbits.tick(world, mc.player.blockPosition());
        // Expire permission, not geometry. A slow server tick must not destroy the last
        // visible mesh. The next View (including an empty one on departure) owns eviction.
        if (++age > FoldWatch.TTL) CONFIRMED.clear();
        var renderer = mc.levelRenderer.getSectionRenderDispatcher();
        if (renderer != dispatcher) {
            MESHES.values().forEach(RenderSection::releaseBuffers);
            MESHES.clear();
            dispatcher = renderer;
        }
        if (dispatcher == null) return;
        var plan = FoldSpace.plan(world);
        if (plan == null) return;
        Set<ChunkPos> required = new HashSet<>();
        for (int id : WINDOWS.keySet()) {
            required.addAll(FoldSpace.columns(plan.faces().get(id)));
        }
        if (!WINDOWS.isEmpty() && plan.swaps().size() > 1) {
            var source = new HashSet<ChunkPos>();
            int range = GroveMist.viewDistance(mc.player.getEyePosition());
            for (var layer : FoldSight.layers(plan, mc.player.getX(), mc.player.getZ(), range, source))
                for (var pane : layer) required.addAll(pane.columns());
            // Keep already-built destination columns through the switch to local view. Vanilla's
            // view grid and the interpolated camera catch up later than the player's position.
            for (var section : MESHES.values()) {
                var pos = new ChunkPos(section.getOrigin());
                if (source.contains(pos)) required.add(pos);
            }
        }
        var regions = new RenderRegionCache();
        int y = mc.player.getBlockY() >> 4;
        Set<Long> kept = new HashSet<>();
        for (ChunkPos pos : required) {
            var chunk = world.getChunkSource().getChunk(pos.x, pos.z, false);
            if (chunk == null) continue;
            for (int sy = world.getMinSection(); sy < world.getMaxSection(); sy++) {
                if (!needed(sy, y) || chunk.getSection(world.getSectionIndexFromSectionY(sy)).hasOnlyAir()) continue;
                long key = SectionPos.asLong(pos.x, sy, pos.z);
                kept.add(key);
                var section = MESHES.get(key);
                if (section == null) {
                    // These are near sections in the unfolded scene. Vanilla would otherwise
                    // treat them as kilometres away and wait for four unrelated physical
                    // neighbours behind cuts. Use its near-section path; receiving an adjacent
                    // chunk dirties the border again through LevelRenderer.setSectionDirty.
                    section = dispatcher.new RenderSection(-1, pos.x << 4, sy << 4, pos.z << 4) {
                        @Override protected double getDistToPlayerSqr() { return 0; }
                    };
                    MESHES.put(key, section);
                }
                if (section.isDirty() && section.hasAllNeighbors()) {
                    // createCompileTask cancels the previous task, which itself sets dirty.
                    // Clear *after* queuing, as LevelRenderer does, or we cancel this same
                    // initial mesh every tick while more distant sections wait in the queue.
                    section.rebuildSectionAsync(dispatcher, regions);
                    section.setNotDirty();
                }
            }
        }
        MESHES.entrySet().removeIf(e -> {
            if (kept.contains(e.getKey())) return false;
            e.getValue().releaseBuffers();
            return true;
        });
        var ready = new ArrayList<Integer>();
        for (var window : WINDOWS.values()) {
            int id = window.id();
            if (SENT.getOrDefault(id, -1) != round && drawable(window)) {
                SENT.put(id, round);
                ready.add(id);
            }
        }
        if (!ready.isEmpty()) ModNetworking.sendToServer(new Ready(round, ready));
    }

    private static boolean needed(int sy, int eye) { return Math.abs(sy - eye) <= 2 || sy >= 4 && sy <= 6; }

    private static boolean drawable(Window view) {
        var mc = Minecraft.getInstance();
        if (world == null || mc.player == null || mc.level != world) return false;
        for (int id : view.players()) if (world.getEntity(id) == null) return false;
        var face = FoldSpace.plan(world).faces().get(view.id());
        for (var pos : FoldSpace.columns(face)) {
            var chunk = world.getChunkSource().getChunk(pos.x, pos.z, false);
            if (chunk == null) return false;
            for (int sy = world.getMinSection(); sy < world.getMaxSection(); sy++) {
                if (!needed(sy, mc.player.getBlockY() >> 4) || chunk.getSection(world.getSectionIndexFromSectionY(sy)).hasOnlyAir()) continue;
                var mesh = MESHES.get(SectionPos.asLong(pos.x, sy, pos.z));
                if (mesh == null || mesh.getCompiled() == SectionRenderDispatcher.CompiledSection.UNCOMPILED) return false;
            }
        }
        return true;
    }
}
