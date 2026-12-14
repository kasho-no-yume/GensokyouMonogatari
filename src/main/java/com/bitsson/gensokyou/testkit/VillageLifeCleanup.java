package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.client.resident.ClientResidents;
import com.bitsson.gensokyou.client.resident.ClientVillageAmbience;
import com.bitsson.gensokyou.client.resident.VillageSiteIndex;
import com.bitsson.gensokyou.client.resident.VillageSiteResidents;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/** Exercise actual client teardown events twice, during discovery and during sound playback. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class VillageLifeCleanup {
    private enum Action { UNLOAD, RELOAD, DIMENSION, DISCONNECT }
    private enum Stage { READY, SETTLE, ABOVE, TRIGGER, OVERWORLD, RELOAD, REOPEN, JOINING, DISCONNECTING }
    private static Stage stage = Stage.READY;
    private static volatile TickableSoundInstance voice;
    private static int test, ticks;
    private static String world;
    private static CompletableFuture<Void> work;
    private static boolean applied;

    static void playing(SoundInstance sound) {
        if (sound instanceof TickableSoundInstance tickable) voice = tickable;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterResidents(RegisterClientReloadListenersEvent event) {
        if (!"lifecycle".equals(System.getProperty("gensokyou.villageLifeRun"))) return;
        event.registerReloadListener((ResourceManagerReloadListener) manager -> {
            if (stage == Stage.RELOAD) {
                assertCleared("reload");
                applied = true;
            }
        });
    }

    static boolean tick(Minecraft mc) {
        if (stage == Stage.DISCONNECTING) return false;
        if (++ticks > 1000) throw new IllegalStateException("LIFE timeout " + test + " " + stage + " " + mc.screen);
        if (work != null) {
            if (!work.isDone()) return false;
            work.join();
            work = null;
        }
        if (stage == Stage.REOPEN) {
            stage = Stage.JOINING;
            mc.createWorldOpenFlows().openWorld(world, () -> { throw new IllegalStateException("Could not reopen " + world); });
            return false;
        }
        if (stage == Stage.JOINING && mc.screen instanceof BackupConfirmScreen backup) {
            // First reopen of this disposable world may ask to back up experimental worldgen.
            String label = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
            var confirm = backup.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(button -> button.getMessage().getString().equals(label)).findFirst().orElseThrow();
            stage = Stage.READY;
            confirm.onPress();
            return false;
        }
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null || mc.screen != null) return false;
        if (stage == Stage.JOINING) stage = Stage.READY;
        if (stage == Stage.OVERWORLD) {
            if (mc.level.dimension() != Level.OVERWORLD) return false;
            assertCleared("overworld");
            stage = Stage.READY;
            travel(mc,true);
            return false;
        }
        if (mc.level.dimension() != HakureiShrineLandmark.GENSOKYO_DIMENSION) return false;
        if (stage == Stage.READY && mc.player.getY() > 200) {
            travel(mc,true);
            return false;
        }
        if (stage == Stage.RELOAD) {
            if (!applied) throw new IllegalStateException("Village reload callback missing");
            stage = Stage.READY;
        }
        boolean playing = voice != null && !voice.isStopped() && ClientVillageAmbience.sounds() > 0;
        if (stage == Stage.READY) {
            if (!playing || ClientVillageAmbience.animals() == 0 || VillageSiteResidents.cachedCount() == 0
                    || VillageSiteIndex.pendingCount() != 0 || VillageSiteIndex.discoveredCount() < 10) return false;
            Gensokyou.LOGGER.info("LIFE_READY after={} sites={} routes={} animals={} voice={}",test,
                    VillageSiteIndex.discoveredCount(),VillageSiteResidents.cachedCount(),ClientVillageAmbience.animals(),voice.getLocation());
            if (test == Action.values().length * 2) return true;
            ticks = 0;
            stage = Stage.SETTLE;
        }
        if (stage == Stage.SETTLE) {
            // Let the integrated server finish terrain generation before saving and reopening.
            if (Action.values()[test / 2] == Action.DISCONNECT && ticks < 240) return false;
            // Leave vertically, retaining the loaded chunks for a repeatable fresh scan next tick.
            mc.player.setPos(297.5,245,1114.5);
            stage = Stage.ABOVE;
            return false;
        }
        if (stage == Stage.ABOVE) {
            assertCleared("above");
            voice = null;
            mc.player.setPos(297.5,87.5,1114.5);
            stage = Stage.TRIGGER;
            return false;
        }
        boolean audio = test % 2 == 1;
        if (audio ? !playing : VillageSiteIndex.pendingCount() == 0) return false;
        var action = Action.values()[test / 2];
        Gensokyou.LOGGER.info("LIFE_TRIGGER {} pending={} voices={} channel={}",action,VillageSiteIndex.pendingCount(),
                ClientVillageAmbience.sounds(),playing ? voice.getLocation() : "none");
        VillageLifeProbe.phase(action.name() + (audio ? "-sound" : "-scan"));
        test++;
        ticks = 0;
        switch (action) {
            case UNLOAD, DIMENSION -> {
                if (action == Action.UNLOAD) {
                    var center = mc.player.chunkPosition();
                    for (int x=-5;x<=5;x++) for (int z=-5;z<=5;z++)
                        mc.level.getChunkSource().drop(new ChunkPos(center.x+x,center.z+z));
                    assertCleared("unload");
                }
                stage = Stage.OVERWORLD;
                travel(mc,false);
            }
            case RELOAD -> {
                stage = Stage.RELOAD;
                applied = false;
                work = mc.reloadResourcePacks();
            }
            case DISCONNECT -> {
                world = mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).normalize().getFileName().toString();
                stage = Stage.DISCONNECTING;
                mc.level.disconnect();
                mc.disconnect();
                mc.setScreen(new TitleScreen());
                assertCleared("logout");
                stage = Stage.REOPEN;
            }
        }
        return false;
    }

    private static void travel(Minecraft mc, boolean village) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        work = CompletableFuture.runAsync(() -> {
            var player = Objects.requireNonNull(server.getPlayerList().getPlayer(id));
            if (village) player.teleportTo(Objects.requireNonNull(server.getLevel(HakureiShrineLandmark.GENSOKYO_DIMENSION)),
                    297.5,87.5,1114.5,-67,-3);
            else player.teleportTo(server.overworld(),0,80,0,0,0);
        },server);
    }

    private static void assertCleared(String point) {
        boolean stopped = voice == null || voice.isStopped();
        Gensokyou.LOGGER.info("LIFE_CLEAR {} sites={} pending={} routes={} animals={} micro={} voices={} scheduled={} stopped={}",
                point,VillageSiteIndex.discoveredCount(),VillageSiteIndex.pendingCount(),VillageSiteResidents.cachedCount(),
                ClientVillageAmbience.animals(),ClientVillageAmbience.micro(),ClientVillageAmbience.sounds(),ClientVillageAmbience.scheduled(),stopped);
        if (VillageSiteIndex.discoveredCount() != 0 || VillageSiteIndex.pendingCount() != 0 || VillageSiteResidents.cachedCount() != 0
                || ClientVillageAmbience.animals() != 0 || ClientVillageAmbience.micro() != 0 || ClientVillageAmbience.sounds() != 0
                || ClientVillageAmbience.scheduled() != 0 || !stopped)
            throw new IllegalStateException("LIFE stale state at " + point + " " + ClientResidents.villageDebugStatus());
    }
}
