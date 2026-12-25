package com.bitsson.gensokyou.client;

import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.landmark.LocalLandmarkColors;
import com.bitsson.gensokyou.landmark.VillageColorIndex;
import com.bitsson.gensokyou.network.ForestSitesSyncPayload;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Immutable chunk-indexed color snapshot. Whole-site resources are read only for received instances. */
@EventBusSubscriber(modid = "gensokyou", value = Dist.CLIENT)
public final class ClientForestColors {
    private static final VillageColorIndex EMPTY = new VillageColorIndex(List.of(), id -> null);
    private static volatile VillageColorIndex index = EMPTY;
    private static ForestSitesSyncPayload descriptors = new ForestSitesSyncPayload(List.of());
    private ClientForestColors() {}

    public static void handle(ForestSitesSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> install(payload));
    }

    private static void install(ForestSitesSyncPayload payload) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().equals(HakureiShrineLandmark.GENSOKYO_DIMENSION)) {
            clear();
            return;
        }
        descriptors = payload;
        ClientInverseRain.bind(descriptors.inverseRainOrigin());
        rebuild(Minecraft.getInstance().getResourceManager());
    }

    private static void rebuild(ResourceManager manager) {
        Map<ResourceLocation, LocalLandmarkColors> resources = new HashMap<>();
        var next = new VillageColorIndex(descriptors.instances(), id -> resources.computeIfAbsent(id, key -> load(manager, key)));
        var previous = index;
        index = next;
        var minecraft = Minecraft.getInstance();
        var level = minecraft.level;
        if (level == null || !level.dimension().equals(HakureiShrineLandmark.GENSOKYO_DIMENSION)) return;
        var dirty = new java.util.HashSet<>(previous.sections()); dirty.addAll(next.sections());
        for (var section : dirty) if (level.hasChunk(section.x(), section.z()))
            minecraft.levelRenderer.setSectionDirty(section.x(), section.y(), section.z());
    }

    private static LocalLandmarkColors load(ResourceManager manager, ResourceLocation id) {
        var resource = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "landmark/" + id.getPath() + ".local.bin");
        try (var stream = manager.open(resource)) {
            return LocalLandmarkColors.read(stream);
        } catch (IOException error) {
            LogUtils.getLogger().error("Could not load forest site colors {}", resource, error); return null;
        }
    }

    public static int colorAt(int x, int y, int z, ResourceLocation block) {
        return ClientInverseRain.colorAt(x, y, z, block, index);
    }
    @SubscribeEvent public static void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) ClientForestColors::rebuild);
    }
    private static void clear() {
        index = EMPTY;
        descriptors = new ForestSitesSyncPayload(List.of());
        ClientInverseRain.bind(descriptors.inverseRainOrigin());
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) { if (event.getLevel().isClientSide()) clear(); }
}
