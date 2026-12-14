package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.client.resident.ClientResidents;
import com.bitsson.gensokyou.client.resident.ClientVillageAmbience;
import com.bitsson.gensokyou.client.resident.VillageSiteIndex;
import com.bitsson.gensokyou.client.resident.VillageSiteResidents;
import com.bitsson.gensokyou.config.GensokyouClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Opt-in per-frame recorder for the village-life on/off comparison. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class VillageLifeProbe {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.villageLifeProbe");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");
    private static BufferedWriter writer;
    private static long lastFlush, previousFrame;
    private static String phase = "manual";
    private static boolean finished;

    private VillageLifeProbe() {}

    static void phase(String name) {
        phase = name;
        previousFrame = 0;
    }

    @SubscribeEvent public static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || finished) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !ensureOpen()) return;
        long now = System.nanoTime();
        long interval = previousFrame == 0 ? 0 : now - previousFrame;
        previousFrame = now;
        var p = mc.player.position();
        try {
            var row = new StringBuilder(192)
                    .append(System.currentTimeMillis()).append(',').append(mc.getFrameTimeNs()).append(',')
                    .append(mc.level.dimension().location()).append(',').append(mc.level.getDayTime()).append(',')
                    .append(p.x).append(',').append(p.y).append(',').append(p.z).append(',')
                    .append(GensokyouClientConfig.VILLAGE_ANIMALS_ENABLED.get()).append(',')
                    .append(GensokyouClientConfig.VILLAGE_MICRO_MOTION_ENABLED.get()).append(',')
                    .append(GensokyouClientConfig.VILLAGE_AMBIENT_AUDIO_ENABLED.get()).append(',')
                    .append(mc.options.getSoundSourceVolume(SoundSource.MASTER)).append(',')
                    .append(mc.options.getSoundSourceVolume(SoundSource.AMBIENT)).append(',')
                    .append(ClientResidents.activeCount()).append(',').append(ClientResidents.drawnCount()).append(',')
                    .append(VillageSiteIndex.discoveredCount()).append(',').append(VillageSiteIndex.scannedPositions()).append(',')
                    .append(VillageSiteIndex.pendingCount()).append(',').append(VillageSiteResidents.cachedCount()).append(',')
                    .append(ClientResidents.routeCacheCount()).append(',').append(ClientVillageAmbience.animals()).append(',')
                    .append(ClientVillageAmbience.micro()).append(',').append(ClientVillageAmbience.sounds()).append(',')
                    .append(ClientVillageAmbience.scheduled()).append(',').append(ClientVillageAmbience.drawnAnimals()).append(',')
                    .append(ClientVillageAmbience.drawnMicro()).append(',')
                    .append(ClientVillageAmbience.invalid()+VillageSiteResidents.rejectedLandings()).append(',')
                    .append(phase).append(',').append(interval).append(',')
                    .append(mc.level.getChunkSource().getLoadedChunksCount()).append('\n');
            writer.write(row.toString());
            if (now-lastFlush >= 1_000_000_000L) { writer.flush(); lastFlush=now; }
        } catch (IOException error) {
            Gensokyou.LOGGER.error("[village-life-probe] write failed",error);
            close();
        }
    }

    private static boolean ensureOpen() {
        if (writer != null) return true;
        Path directory = FMLPaths.GAMEDIR.get().resolve("village_life_profile");
        try {
            Files.createDirectories(directory);
            Path path = directory.resolve("frames-"+LocalDateTime.now().format(STAMP)+".csv");
            writer = Files.newBufferedWriter(path,StandardCharsets.UTF_8);
            writer.write("wall_ms,frame_ns,dimension,day_time,x,y,z,animals_enabled,micro_enabled,audio_enabled,master_volume,ambient_volume,residents,drawn_residents,sites,scan_positions,scan_pending,site_routes,route_cache,animals,micro,sounds,scheduled,drawn_animals,drawn_micro,invalid_landings,phase,interval_ns,chunks\n");
            writer.flush();
            Gensokyou.LOGGER.info("[village-life-probe] writing {}",path.toAbsolutePath());
            return true;
        } catch (IOException error) {
            Gensokyou.LOGGER.error("[village-life-probe] cannot open CSV",error);
            close();
            return false;
        }
    }

    static void close() {
        finished = true;
        try { if (writer != null) writer.close(); }
        catch (IOException ignored) { }
        writer = null;
    }
}
