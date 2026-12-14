package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.client.resident.ClientResidents;
import com.bitsson.gensokyou.client.resident.ClientVillageAmbience;
import com.bitsson.gensokyou.client.resident.ResidentGround;
import com.bitsson.gensokyou.client.resident.VillageSiteIndex;
import com.bitsson.gensokyou.config.GensokyouClientConfig;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.worldgen.human_village.HumanVillageManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;

import java.nio.file.Files;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/** Scripted observer in a fresh integrated world, enabled only by runVillageLifeProfile. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class VillageLifeRun {
    private static final String MODE = System.getProperty("gensokyou.villageLifeRun", "");
    private static final boolean WALK = MODE.equals("walk");
    private static final boolean LIFECYCLE = MODE.equals("lifecycle");
    private record View(String name, int time, double x, double y, double z, float yaw, float pitch) {}
    private static View corner(String name, int time) {
        return new View(name,time,297.5,87.5,1114.5,-67,-3);
    }
    private static final List<View> VIEWS = List.of(
            corner("noon",6000),corner("dusk",12500),corner("night",18000),
            new View("canopy",6000,299.5,97,1115.5,-90,14),
            new View("kiln",6000,300.5,88,1111.5,-97,-14),
            new View("flowers-noon",6000,-259.5,72,112.5,0,12),
            new View("flowers-night",18000,-259.5,72,112.5,0,12),
            new View("well",6000,-314.5,72,114.5,108,7),
            new View("tree",6000,-152.5,72,147.5,162,5),
            new View("stall",6000,-148.5,72,77.5,121,6),
            new View("field-out",6000,-292.5,75,-412.5,-90,12),
            new View("field-back",6000,-292.5,75,-412.5,-90,12),
            new View("field-return",6000,-292.5,75,-412.5,-90,12));
    private static final View STREET = new View("street",6000,298.5,87,1119.5,-120,3);
    private static final View EXIT = new View("exit",6000,298.5,245,1119.5,-120,3);
    private static final List<View> ROUTE = List.of(STREET, EXIT, STREET, EXIT);
    private static boolean launched, moved, capturing, done;
    private static int index, ticks, waiting;
    private static CompletableFuture<Void> work;

    @SubscribeEvent public static void sound(PlaySoundSourceEvent event) {
        if ((!MODE.equals("views") && !LIFECYCLE) || !event.getName().startsWith("village/")) return;
        var sound = event.getSound();
        if (LIFECYCLE) VillageLifeCleanup.playing(sound);
        Gensokyou.LOGGER.info("LIFE_SOUND {} {} {} {}", sound.getLocation(), sound.getX(), sound.getY(), sound.getZ());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void tick(ClientTickEvent.Post event) {
        if (MODE.isEmpty() || done || capturing) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null) return;
        if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
            launched = true;
            mc.options.enableVsync().set(false);
            mc.options.framerateLimit().set(WALK ? 260 : 120);
            VillageLandscapePreview.startWorld(mc, "life-" + MODE, 42);
            return;
        }
        if (LIFECYCLE && ticks > 0) {
            if (VillageLifeCleanup.tick(mc)) finish(mc);
            return;
        }
        var server = mc.getSingleplayerServer();
        if (!launched || server == null || mc.player == null || mc.level == null) return;
        if (work != null) {
            if (!work.isDone()) return;
            work.join();
            work = null;
            ticks = 0;
        }
        var v = (WALK ? ROUTE : VIEWS).get(index);
        if (!moved) {
            moved = true;
            waiting = 0;
            VillageLifeProbe.phase("travel");
            mc.options.hideGui = true;
            mc.getToasts().clear();
            boolean enabled = !WALK || index >= 2;
            GensokyouClientConfig.VILLAGE_ANIMALS_ENABLED.set(enabled);
            GensokyouClientConfig.VILLAGE_MICRO_MOTION_ENABLED.set(enabled);
            GensokyouClientConfig.VILLAGE_AMBIENT_AUDIO_ENABLED.set(enabled);
            var id = mc.player.getUUID();
            work = CompletableFuture.runAsync(() -> {
                var level = Objects.requireNonNull(server.getLevel(HakureiShrineLandmark.GENSOKYO_DIMENSION));
                var player = Objects.requireNonNull(server.getPlayerList().getPlayer(id));
                player.setGameMode(GameType.SPECTATOR);
                server.overworld().setDayTime(v.time);
                level.setWeatherParameters(12000,0,false,false);
                var manager = HumanVillageManager.get(level);
                int cx = (int)Math.floor(v.x / 16), cz = (int)Math.floor(v.z / 16);
                for (int x=cx-3; x<=cx+3; x++) for (int z=cz-3; z<=cz+3; z++) {
                    level.getChunk(x,z);
                    if (!manager.ensureChunkPopulated(new ChunkPos(x,z))) throw new IllegalStateException("Unfinished " + x + "," + z);
                }
                Gensokyou.LOGGER.info("LIFE_VIEW {}",v);
                player.teleportTo(level,v.x,v.y,v.z,v.yaw,v.pitch);
            },server);
            return;
        }
        if (ticks == 0 && ++waiting > 600) throw new IllegalStateException("Timed out reaching " + v);
        if (!mc.level.dimension().equals(HakureiShrineLandmark.GENSOKYO_DIMENSION) || mc.screen != null) return;
        if (ticks == 0 && (mc.player.distanceToSqr(v.x,v.y,v.z) > .01 || mc.level.getDayTime() != v.time)) return;
        if (LIFECYCLE) {
            ticks = 1;
            return;
        }
        if (WALK) {
            walk(mc,v);
            return;
        }
        mc.player.setYRot(v.yaw);
        mc.player.setXRot(v.pitch);
        if (++ticks == 1) VillageLifeProbe.phase(v.name);
        if (ticks < (v.name.startsWith("field") ? 80 : 120)) return;
        if (ticks < 220 && (v.name.equals("tree") || v.name.equals("kiln")) && ClientVillageAmbience.drawnMicro() == 0) return;
        if (VillageSiteIndex.resourceErrorCount() != 0 || VillageSiteIndex.discoveredCount() == 0)
            throw new IllegalStateException("Missing village sites in " + v);
        Gensokyou.LOGGER.info("LIFE_STATUS {} residents={}/{} {}", v.name, ClientResidents.activeCount(), ClientResidents.drawnCount(), ClientResidents.villageDebugStatus());
        capturing = true;
        String name = "life-" + v.name + ".png";
        Screenshot.grab(mc.gameDirectory,name,mc.getMainRenderTarget(),message -> mc.execute(() -> {
            if (!Files.isRegularFile(mc.gameDirectory.toPath().resolve("screenshots").resolve(name))) throw new IllegalStateException(message.getString());
            advance(mc);
        }));
    }

    /** Stay in one chunk for both walks and exits, so view-distance streaming is identical. */
    private static void walk(Minecraft mc, View v) {
        if (v == EXIT) {
            if (ticks++ == 0) VillageLifeProbe.phase("exit");
            if (ticks < 60) return;
            Gensokyou.LOGGER.info("LIFE_EXIT residents={} routes={} sites={} pending={} ambience={}/{}/{}/{}",
                    ClientResidents.activeCount(), ClientResidents.routeCacheCount(), VillageSiteIndex.discoveredCount(),
                    VillageSiteIndex.pendingCount(), ClientVillageAmbience.animals(), ClientVillageAmbience.micro(),
                    ClientVillageAmbience.sounds(), ClientVillageAmbience.scheduled());
            advance(mc);
            return;
        }
        // Allow initial terrain and lighting to settle, then pre-walk two complete 150-tick laps.
        if (ticks == 0) VillageLifeProbe.phase("warmup");
        if (ticks < 200) {
            ticks++;
            return;
        }
        if (ticks == 500) {
            if (VillageSiteIndex.discoveredCount() == 0 || ClientResidents.activeCount() == 0)
                throw new IllegalStateException("Empty street after warmup");
            VillageLifeProbe.phase("walk");
            Gensokyou.LOGGER.info("LIFE_WALK enabled={} {}x{} distance={}/{} fov={} limit={} vsync={} chunks={}",
                    GensokyouClientConfig.VILLAGE_ANIMALS_ENABLED.get(), mc.getWindow().getWidth(), mc.getWindow().getHeight(),
                    mc.options.renderDistance().get(), mc.options.simulationDistance().get(), mc.options.fov().get(),
                    mc.getWindow().getFramerateLimit(), mc.options.enableVsync().get(), mc.level.getChunkSource().getLoadedChunksCount());
        }
        if (ticks >= 1700) {
            advance(mc);
            return;
        }
        int leg = (ticks++ - 200) % 150;
        double z = v.z - Math.min(leg,150-leg) * .2;
        int y = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING,298,(int)z);
        if (!ResidentGround.isPaving(mc.level.getBlockState(new BlockPos(298,y-1,(int)z))))
            throw new IllegalStateException("Missing lane support at 298," + (y-1) + "," + z);
        mc.player.setPos(v.x,y,z);
        mc.player.setYRot((float)Math.toDegrees(Math.atan2(-8,1114.5-z)));
        mc.player.setXRot(v.pitch);
    }

    private static void advance(Minecraft mc) {
        moved = capturing = false;
        VillageLifeProbe.phase("travel");
        if (++index == (WALK ? ROUTE : VIEWS).size()) finish(mc);
    }

    private static void finish(Minecraft mc) {
        Gensokyou.LOGGER.info("LIFE_COMPLETE {}",MODE);
        done = true;
        VillageLifeProbe.close();
        mc.stop();
    }
}
