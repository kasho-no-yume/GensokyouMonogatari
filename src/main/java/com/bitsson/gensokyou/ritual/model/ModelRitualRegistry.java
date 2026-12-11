package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.block.RitualCoreBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;
import java.util.function.Function;

/** An isolated builder, atomically frozen into immutable, constant-time identity/role indices. */
public final class ModelRitualRegistry {
    public record MatchKey(ResourceLocation pattern, int level, int version) {}
    public record RoleBinding(ModelRitualDefinition definition, ModelRitualDefinition.Role role) {}
    private record AnchorKey(ResourceLocation block, int level) {}
    private final Function<ResourceLocation, ModelRitualLayout> loader;
    private final Map<ResourceLocation, ModelRitualDefinition> pending = new LinkedHashMap<>();
    private Map<ResourceLocation, ModelRitualDefinition> definitions;
    private Map<String, ModelRitualLayout> byId;
    private Map<MatchKey, ModelRitualLayout> byMatch;
    private Map<AnchorKey, ModelRitualLayout> byAnchor;
    private Map<ResourceLocation, RoleBinding> roles;
    private Map<ResourceLocation, List<ModelRitualLayout>> byDefinition;
    private Map<ResourceLocation, ResourceLocation> items;
    private List<ModelRitualLayout> all;

    public ModelRitualRegistry(Function<ResourceLocation, ModelRitualLayout> loader) { this.loader = Objects.requireNonNull(loader); }
    public ModelRitualRegistry register(ModelRitualDefinition definition) {
        if (definitions != null) throw new IllegalStateException("Model registry frozen; cannot register " + definition.id() + " from " + definition.source());
        var previous = pending.putIfAbsent(definition.id(), definition);
        if (previous != null) throw conflict("definition " + definition.id(), previous, definition);
        return this;
    }

    public ModelRitualRegistry freeze() {
        if (definitions != null) return this;
        Map<ResourceLocation, ModelRitualLayout> ids = new LinkedHashMap<>();
        Map<MatchKey, ModelRitualLayout> matches = new HashMap<>();
        Map<AnchorKey, ModelRitualLayout> anchors = new HashMap<>();
        Map<ResourceLocation, RoleBinding> blockRoles = new LinkedHashMap<>();
        Map<ResourceLocation, List<ModelRitualLayout>> groups = new LinkedHashMap<>();
        Map<ResourceLocation, ResourceLocation> coreItems = new LinkedHashMap<>();
        Map<ResourceLocation, ModelRitualDefinition> owners = new HashMap<>();
        for (var definition : pending.values()) {
            for (var role : ModelRitualDefinition.Role.values()) {
                var block = definition.roles().block(role);
                var previous = blockRoles.putIfAbsent(block, new RoleBinding(definition, role));
                if (previous != null) throw conflict("block role " + block + " (" + previous.role() + " / " + role + ")", previous.definition(), definition);
            }
            List<ModelRitualLayout> layouts = new ArrayList<>();
            for (var ref : definition.layouts()) {
                var previousOwner = owners.putIfAbsent(ref.resource(), definition);
                if (previousOwner != null) throw conflict("layout " + ref.resource(), previousOwner, definition);
                final ModelRitualLayout layout;
                try { layout = Objects.requireNonNull(loader.apply(ref.resource()), "loader returned null"); }
                catch (RuntimeException failure) {
                    throw new IllegalArgumentException("Cannot load " + ref.resource() + " for " + definition.id() + " from " + definition.source(), failure);
                }
                if (!layout.id().equals(ref.resource()) || !layout.pattern().equals(definition.pattern()))
                    throw new IllegalArgumentException("Layout identity " + layout.id() + "/" + layout.pattern() + " disagrees with " + definition.id() + " resource " + ref.resource() + " from " + definition.source());
                if (!definition.rules().tiers().contains(layout.level()) || ref.slotCount() >= 0 && ref.slotCount() != layout.slotOrder().size())
                    throw new IllegalArgumentException("Layout tier/slot contract disagrees: " + layout.id() + " from " + definition.source());
                if (!layout.anchorBlockId().equals(definition.roles().anchor()) || !layout.partBlockId().equals(definition.roles().body())
                        || !layout.trayBlockId().equals(definition.roles().tray()) || !layout.pedestalBlockId().equals(definition.roles().pedestal()))
                    throw new IllegalArgumentException("Layout block roles disagree: " + layout.id() + " / " + definition.id() + " from " + definition.source());
                var key = new MatchKey(layout.pattern(), layout.level(), layout.version());
                var previous = matches.putIfAbsent(key, layout);
                if (previous != null) throw conflict("match " + key + " layouts " + previous.id() + " / " + layout.id(), owners.get(previous.id()), definition);
                var anchor = new AnchorKey(definition.roles().anchor(), layout.level());
                previous = anchors.putIfAbsent(anchor, layout);
                if (previous != null) throw new IllegalArgumentException("Ambiguous current anchor " + anchor + " layouts " + previous.id() + " / " + layout.id() + " from " + definition.source());
                ids.put(layout.id(), layout); coreItems.put(layout.id(), ref.item()); layouts.add(layout);
            }
            groups.put(definition.id(), List.copyOf(layouts));
        }
        // Publish only after every validation has succeeded; no partially usable frozen registry.
        Map<String, ModelRitualLayout> persistedIds = new LinkedHashMap<>();
        ids.forEach((id, layout) -> persistedIds.put(id.toString(), layout));
        byId = immutable(persistedIds); byMatch = Map.copyOf(matches); byAnchor = Map.copyOf(anchors);
        roles = immutable(blockRoles); byDefinition = immutable(groups); items = immutable(coreItems);
        all = List.copyOf(ids.values()); definitions = immutable(pending);
        return this;
    }

    private static IllegalArgumentException conflict(String identity, ModelRitualDefinition a, ModelRitualDefinition b) {
        return new IllegalArgumentException("Conflicting model " + identity + ": " + a.id() + " from " + a.source() + " versus " + b.id() + " from " + b.source());
    }
    private static <K, V> Map<K, V> immutable(Map<K, V> map) { return Collections.unmodifiableMap(new LinkedHashMap<>(map)); }
    private void ready() { if (definitions == null) throw new IllegalStateException("Model registry not frozen"); }
    public Collection<ModelRitualDefinition> definitions() { ready(); return definitions.values(); }
    public List<ModelRitualLayout> all() { ready(); return all; }
    public ModelRitualLayout byId(ResourceLocation id) { return byId(id == null ? null : id.toString()); }
    /** Persisted ownership already contains the canonical ID; never reparse it per proxy lookup. */
    public ModelRitualLayout byId(String id) { ready(); return byId.get(id); }
    public RoleBinding role(ResourceLocation block) { ready(); return roles.get(block); }
    public RoleBinding role(BlockState state) { return role(BuiltInRegistries.BLOCK.getKey(state.getBlock())); }
    public boolean owns(ModelRitualLayout layout, BlockState state) {
        return owns(layout, role(state));
    }
    public boolean owns(ModelRitualLayout layout, RoleBinding binding) {
        return binding != null && binding.definition().roles().anchor().equals(layout.anchorBlockId());
    }
    public ModelRitualLayout at(BlockState state) {
        var block = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        var binding = role(block);
        if (binding == null || binding.role() != ModelRitualDefinition.Role.ANCHOR || !state.hasProperty(RitualCoreBlock.TIER)) return null;
        var layout = at(block, ChinkonLayoutCompatibility.anchorTier(block, state.getValue(RitualCoreBlock.TIER)));
        return layout == null ? null : layout.facing(ModelRitualOrientation.facing(state));
    }
    public ModelRitualLayout persisted(String id, int tier, int version) {
        var layout = id.isEmpty() ? ChinkonLayoutCompatibility.missingOwnership(this, tier, version) : byId(id);
        return layout != null && layout.version() == version && layout.level() == tier ? layout : null;
    }
    public ModelRitualLayout at(ResourceLocation anchor, int level) { ready(); return byAnchor.get(new AnchorKey(anchor, level)); }
    public List<ModelRitualLayout> layouts(ResourceLocation definition) { ready(); return byDefinition.getOrDefault(definition, List.of()); }
    public ResourceLocation item(ResourceLocation layout) { ready(); return items.get(layout); }
    public com.bitsson.gensokyou.ritual.RitualRules rules(RitualMatch match) {
        var layout = forMatch(match);
        return roles.get(layout.anchorBlockId()).definition().rules();
    }
    public ModelRitualLayout forMatch(RitualMatch match) {
        ready();
        var layout = match.isModel() ? byMatch.get(new MatchKey(match.patternId(), match.level(), match.layoutVersion())) : null;
        if (layout == null) throw new IllegalArgumentException("template_changed");
        return layout.facing(match.facing());
    }
}
