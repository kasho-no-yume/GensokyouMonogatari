package com.bitsson.gensokyou.client.resident;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/** Individually loads site files so one malformed JSON file cannot discard valid definitions. */
public final class VillageSiteResources implements ResourceManagerReloadListener {
    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        Map<ResourceLocation, String> json = new HashMap<>();
        var errors = new ArrayList<VillageSiteCatalog.Error>();
        manager.listResources("village_sites", id -> id.getPath().endsWith(".json")).forEach((id, resource) -> {
            try (BufferedReader reader = resource.openAsReader()) {
                json.put(id, reader.lines().collect(Collectors.joining("\n")));
            } catch (IOException | RuntimeException error) {
                errors.add(new VillageSiteCatalog.Error(id, error.toString()));
            }
        });
        var result = VillageSiteCatalog.load(json, id -> {
            var block = BuiltInRegistries.BLOCK.get(id);
            return block != net.minecraft.world.level.block.Blocks.AIR
                    && block.defaultBlockState().hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
        });
        errors.addAll(result.errors());
        errors.forEach(error -> Gensokyou.LOGGER.error("Invalid village site definition {}: {}",
                error.resource(), error.reason()));
        VillageSiteIndex.install(new VillageSiteCatalog.LoadResult(result.definitions(), errors));
    }
}
