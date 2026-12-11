package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualRenderState;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import java.util.function.Function;

/** Content-neutral selection engine; client bindings own the interpretation of existing wire fields. */
public final class ModelRitualAnimationSelector {
    private final ModelRitualRegistry registry;
    private final Map<ResourceLocation, Function<RitualRenderState, String>> byLayout;
    public ModelRitualAnimationSelector(ModelRitualRegistry registry,
            Map<ResourceLocation, Function<RitualRenderState, String>> definitions) {
        this.registry = Objects.requireNonNull(registry);
        Map<ResourceLocation, Function<RitualRenderState, String>> layouts = new HashMap<>();
        for (var entry : definitions.entrySet()) {
            var group = registry.layouts(entry.getKey());
            if (group.isEmpty()) throw new IllegalArgumentException("Unknown animation definition " + entry.getKey());
            for (var layout : group) layouts.put(layout.id(), Objects.requireNonNull(entry.getValue()));
        }
        byLayout = Map.copyOf(layouts);
    }
    public ModelRitualAnimation sample(ModelRitualLayout layout, RitualRenderState state, double ticks) {
        if (registry.byId(layout.id()) != layout.authored()) throw new IllegalArgumentException("Unregistered animation layout " + layout.id());
        var select = byLayout.get(layout.id());
        String clip = select == null || state == null ? "idle" : select.apply(state);
        if (clip == null) throw new IllegalArgumentException("Null animation clip for " + layout.id());
        return ModelRitualAnimation.sample(layout, clip, ticks);
    }
}
