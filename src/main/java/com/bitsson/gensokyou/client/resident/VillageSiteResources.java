package com.bitsson.gensokyou.client.resident;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/** Individually loads site files so one malformed JSON file cannot discard valid definitions. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class VillageSiteResources implements ResourceManagerReloadListener {
    public VillageSiteResources() {}

    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new VillageSiteResources());
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        Map<ResourceLocation, String> json = new LinkedHashMap<>();
        manager.listResources("village_sites", id -> id.getPath().endsWith(".json")).entrySet().stream()
                .sorted(Map.Entry.comparingByKey(java.util.Comparator.comparing(ResourceLocation::toString)))
                .forEach(entry -> {
                    ResourceLocation id = entry.getKey();
                    try (BufferedReader reader = entry.getValue().openAsReader()) {
                        json.put(id, reader.lines().collect(Collectors.joining("\n")));
                    } catch (IOException | RuntimeException error) {
                        Gensokyou.LOGGER.error("Invalid village site definition {}: {}", id,
                                error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
                        json.put(id, "{}");
                    }
                });
        var result = VillageSiteCatalog.load(json, id -> {
            var block = BuiltInRegistries.BLOCK.get(id);
            return block != net.minecraft.world.level.block.Blocks.AIR
                    && block.defaultBlockState().hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
        });
        result.errors().forEach(error -> Gensokyou.LOGGER.error("Invalid village site definition {}: {}",
                error.resource(), error.reason()));
        VillageSiteIndex.install(result);
        ClientVillageAmbience.resourcesReloaded();
        ClientResidents.siteResourcesReloaded();
    }
}
