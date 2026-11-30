package com.bitsson.gensokyou.ritual.model;

import net.minecraft.resources.ResourceLocation;
import com.bitsson.gensokyou.ritual.RitualRules;
import java.util.*;

/** Declarative identities only: safe before DeferredRegister resolution and on dedicated servers. */
public record ModelRitualDefinition(ResourceLocation id, ResourceLocation pattern, Roles roles,
                                     List<LayoutRef> layouts, String source, RitualRules rules) {
    public ModelRitualDefinition(ResourceLocation id, ResourceLocation pattern, Roles roles, List<LayoutRef> layouts, String source) {
        this(id, pattern, roles, layouts, source, new RitualRules.Settings(pattern, List.of(), false, RitualRules.ALL_TIERS));
    }
    public enum Role { ANCHOR, BODY, TRAY, PEDESTAL }
    public record Roles(ResourceLocation anchor, ResourceLocation body, ResourceLocation tray, ResourceLocation pedestal) {
        public Roles { Objects.requireNonNull(anchor); Objects.requireNonNull(body); Objects.requireNonNull(tray); Objects.requireNonNull(pedestal); }
        public ResourceLocation block(Role role) {
            return switch (role) { case ANCHOR -> anchor; case BODY -> body; case TRAY -> tray; case PEDESTAL -> pedestal; };
        }
    }
    public record LayoutRef(ResourceLocation resource, ResourceLocation item, int slotCount) {
        public LayoutRef(ResourceLocation resource, ResourceLocation item) { this(resource, item, -1); }
        public LayoutRef { Objects.requireNonNull(resource); Objects.requireNonNull(item); if (slotCount < -1) throw new IllegalArgumentException("Invalid slot count " + resource); }
    }
    public ModelRitualDefinition {
        Objects.requireNonNull(id); Objects.requireNonNull(pattern); Objects.requireNonNull(roles);
        Objects.requireNonNull(rules);
        if (!rules.id().equals(pattern)) throw new IllegalArgumentException(id + " business identity differs from " + pattern);
        layouts = List.copyOf(layouts);
        if (layouts.isEmpty()) throw new IllegalArgumentException(id + " has no layouts (" + source + ")");
        if (source == null || source.isBlank()) throw new IllegalArgumentException(id + " needs a diagnostic source");
    }
}
