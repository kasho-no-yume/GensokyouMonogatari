package com.bitsson.gensokyou.client.resident;

import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Pure resource validation; a bad file does not discard otherwise usable site definitions. */
public final class VillageSiteCatalog {
    private VillageSiteCatalog() {}

    public static LoadResult load(Map<ResourceLocation, String> resources, java.util.function.Predicate<ResourceLocation> validBlock) {
        List<VillageSiteDefinition> definitions = new ArrayList<>();
        List<Error> errors = new ArrayList<>();
        Set<ResourceLocation> blocks = new HashSet<>();
        resources.entrySet().stream().sorted(Map.Entry.comparingByKey(Comparator.comparing(ResourceLocation::toString)))
                .forEach(entry -> {
                    try {
                        var definition = VillageSiteDefinition.parse(JsonParser.parseString(entry.getValue()).getAsJsonObject());
                        if (!validBlock.test(definition.block())) throw new IllegalArgumentException("unknown or non-directional block " + definition.block());
                        if (!blocks.add(definition.block())) throw new IllegalArgumentException("block already has a site definition: " + definition.block());
                        definitions.add(definition);
                    } catch (RuntimeException exception) {
                        errors.add(new Error(entry.getKey(), exception.getMessage() == null
                                ? exception.getClass().getSimpleName() : exception.getMessage()));
                    }
                });
        return new LoadResult(definitions, errors);
    }

    public record Error(ResourceLocation resource, String reason) {}
    public record LoadResult(List<VillageSiteDefinition> definitions, List<Error> errors) {
        public LoadResult {
            definitions = List.copyOf(definitions);
            errors = List.copyOf(errors);
        }
    }
}
