package com.bitsson.gensokyou.ritual.doll;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Immutable item selector and comparison snapshot for doll programs.
 * Matching is read-only and never changes either the candidate or the stored sample.
 */
public final class DollItemFilter implements Predicate<ItemStack> {
    private static final int NBT_VERSION = 1;
    private static final int MAX_ID_LENGTH = 256;
    private static final int MAX_COMPONENTS = 64;
    private static final int MAX_NBT_BYTES = 1_048_576;

    private static final String KEY_VERSION = "Version";
    private static final String KEY_SELECTOR_KIND = "SelectorKind";
    private static final String KEY_SELECTOR_ID = "SelectorId";
    private static final String KEY_COMPARISON = "Comparison";
    private static final String KEY_COMPONENTS = "Components";
    private static final String KEY_SAMPLE = "Sample";

    public enum SelectorKind {
        ITEM_ID,
        ITEM_TAG
    }

    /** ID_ONLY ignores components; the other modes compare the captured sample's component values. */
    public enum Comparison {
        ID_ONLY,
        SELECTED_COMPONENTS,
        ALL_COMPONENTS
    }

    private final SelectorKind selectorKind;
    private final ResourceLocation selectorId;
    private final Comparison comparison;
    private final ItemStack sample;
    private final Set<ResourceLocation> componentIds;

    private DollItemFilter(SelectorKind selectorKind, ResourceLocation selectorId,
                           Comparison comparison, ItemStack sample,
                           Collection<ResourceLocation> componentIds) {
        this.selectorKind = Objects.requireNonNull(selectorKind, "selectorKind");
        this.selectorId = Objects.requireNonNull(selectorId, "selectorId");
        this.comparison = Objects.requireNonNull(comparison, "comparison");
        this.sample = snapshotOf(Objects.requireNonNull(sample, "sample"));

        Set<ResourceLocation> components = new TreeSet<>();
        if (componentIds != null) {
            for (ResourceLocation id : componentIds) {
                ResourceLocation componentId = Objects.requireNonNull(id, "component id");
                requirePersistentComponent(componentId);
                if (!components.add(componentId)) {
                    throw new IllegalArgumentException("Duplicate component id: " + componentId);
                }
            }
        }
        if (components.size() > MAX_COMPONENTS) {
            throw new IllegalArgumentException("Too many selected components");
        }
        this.componentIds = Set.copyOf(components);

        if (selectorKind == SelectorKind.ITEM_ID) {
            Item selectedItem = BuiltInRegistries.ITEM.getOptional(selectorId)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown item id: " + selectorId));
            if (!this.sample.isEmpty() && this.sample.getItem() != selectedItem) {
                throw new IllegalArgumentException("Sample item does not match selector id");
            }
        }

        if (comparison == Comparison.ID_ONLY) {
            if (!this.componentIds.isEmpty()) {
                throw new IllegalArgumentException("ID_ONLY filters cannot select components");
            }
        } else if (this.sample.isEmpty()) {
            throw new IllegalArgumentException("Component comparison requires a non-empty sample");
        }
        if (comparison == Comparison.SELECTED_COMPONENTS && this.componentIds.isEmpty()) {
            throw new IllegalArgumentException("SELECTED_COMPONENTS requires at least one component");
        }
        if (comparison != Comparison.SELECTED_COMPONENTS && !this.componentIds.isEmpty()) {
            throw new IllegalArgumentException("Only SELECTED_COMPONENTS accepts component ids");
        }
    }

    /** Selects an item ID only, using the sample as a display/comparison snapshot. */
    public static DollItemFilter byItem(ItemStack sample) {
        return byItem(sample, Comparison.ID_ONLY);
    }

    /** Selects an item ID and applies the requested component comparison. */
    public static DollItemFilter byItem(ItemStack sample, Comparison comparison) {
        Objects.requireNonNull(sample, "sample");
        if (sample.isEmpty()) throw new IllegalArgumentException("Sample must not be empty");
        return new DollItemFilter(SelectorKind.ITEM_ID, itemId(sample), comparison, sample, Set.of());
    }

    /** Selects an item ID and compares only the listed effective component values. */
    public static DollItemFilter byItem(ItemStack sample, Collection<ResourceLocation> componentIds) {
        return byItem(sample, Comparison.SELECTED_COMPONENTS, componentIds);
    }

    public static DollItemFilter byItem(ItemStack sample, Comparison comparison,
                                        Collection<ResourceLocation> componentIds) {
        Objects.requireNonNull(sample, "sample");
        if (sample.isEmpty()) throw new IllegalArgumentException("Sample must not be empty");
        return new DollItemFilter(SelectorKind.ITEM_ID, itemId(sample), comparison, sample, componentIds);
    }

    /** Selects exactly the given registered item ID and ignores all components. */
    public static DollItemFilter byItemId(ResourceLocation itemId) {
        return new DollItemFilter(SelectorKind.ITEM_ID, itemId, Comparison.ID_ONLY,
                ItemStack.EMPTY, Set.of());
    }

    /** Selects any member of the given item tag, with no component restrictions. */
    public static DollItemFilter byTag(ResourceLocation tagId) {
        return new DollItemFilter(SelectorKind.ITEM_TAG, tagId, Comparison.ID_ONLY,
                ItemStack.EMPTY, Set.of());
    }

    public static DollItemFilter byTag(ResourceLocation tagId, ItemStack sample,
                                       Comparison comparison) {
        return byTag(tagId, sample, comparison, Set.of());
    }

    /** Selects tag members and compares their effective component values with the supplied sample. */
    public static DollItemFilter byTag(ResourceLocation tagId, ItemStack sample,
                                       Comparison comparison,
                                       Collection<ResourceLocation> componentIds) {
        return new DollItemFilter(SelectorKind.ITEM_TAG, tagId, comparison, sample, componentIds);
    }

    public SelectorKind selectorKind() {
        return selectorKind;
    }

    public ResourceLocation selectorId() {
        return selectorId;
    }

    public Comparison comparison() {
        return comparison;
    }

    /** Returns the selected component registry IDs (empty except in SELECTED_COMPONENTS mode). */
    public Set<ResourceLocation> componentIds() {
        return componentIds;
    }

    /** Returns a count-one defensive copy, suitable for a program/editor icon. */
    public ItemStack sampleSnapshot() {
        return sample.isEmpty() ? ItemStack.EMPTY : sample.copyWithCount(1);
    }

    @Override
    public boolean test(ItemStack candidate) {
        if (candidate == null || candidate.isEmpty() || !matchesSelector(candidate)) return false;
        return switch (comparison) {
            case ID_ONLY -> true;
            case SELECTED_COMPONENTS -> matchesSelectedComponents(candidate);
            case ALL_COMPONENTS -> sameEffectiveComponents(sample, candidate);
        };
    }

    private boolean matchesSelector(ItemStack candidate) {
        return switch (selectorKind) {
            case ITEM_ID -> selectorId.equals(BuiltInRegistries.ITEM.getKey(candidate.getItem()));
            case ITEM_TAG -> candidate.is(TagKey.create(Registries.ITEM, selectorId));
        };
    }

    private boolean matchesSelectedComponents(ItemStack candidate) {
        DataComponentMap expected = sample.getComponents();
        DataComponentMap actual = candidate.getComponents();
        for (ResourceLocation componentId : componentIds) {
            DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE
                    .getOptional(componentId).orElse(null);
            if (type == null || !Objects.equals(expected.get(type), actual.get(type))) return false;
        }
        return true;
    }

    /**
     * Compares effective values rather than the storage patch/prototype representation. This also
     * handles tag selectors whose members have different item prototypes but equal component values.
     */
    private static boolean sameEffectiveComponents(ItemStack left, ItemStack right) {
        DataComponentMap leftComponents = left.getComponents();
        DataComponentMap rightComponents = right.getComponents();
        Set<DataComponentType<?>> allTypes = new HashSet<>(leftComponents.keySet());
        allTypes.addAll(rightComponents.keySet());
        for (DataComponentType<?> type : allTypes) {
            if (!Objects.equals(leftComponents.get(type), rightComponents.get(type))) return false;
        }
        return true;
    }

    /**
     * Encodes this filter. Empty stacks are never passed to {@link ItemStack#save}; failures return
     * {@link Optional#empty()} instead of producing a partial, misleading filter record.
     */
    public Optional<CompoundTag> encode(HolderLookup.Provider registries) {
        Objects.requireNonNull(registries, "registries");
        CompoundTag tag = new CompoundTag();
        tag.putInt(KEY_VERSION, NBT_VERSION);
        tag.putString(KEY_SELECTOR_KIND, selectorKind.name());
        tag.putString(KEY_SELECTOR_ID, selectorId.toString());
        tag.putString(KEY_COMPARISON, comparison.name());

        if (!componentIds.isEmpty()) {
            ListTag components = new ListTag();
            for (ResourceLocation id : new TreeSet<>(componentIds)) {
                components.add(StringTag.valueOf(id.toString()));
            }
            tag.put(KEY_COMPONENTS, components);
        }

        if (!sample.isEmpty()) {
            try {
                Tag encodedSample = sample.save(registries);
                if (!(encodedSample instanceof CompoundTag sampleTag)
                        || sampleTag.sizeInBytes() > MAX_NBT_BYTES) return Optional.empty();
                tag.put(KEY_SAMPLE, sampleTag);
            } catch (RuntimeException exception) {
                return Optional.empty();
            }
        }
        return tag.sizeInBytes() <= MAX_NBT_BYTES ? Optional.of(tag) : Optional.empty();
    }

    /** Safely decodes a persisted filter; malformed or unsupported input is rejected. */
    public static Optional<DollItemFilter> decode(CompoundTag tag, HolderLookup.Provider registries) {
        if (tag == null || registries == null) return Optional.empty();
        try {
            if (tag.sizeInBytes() > MAX_NBT_BYTES
                    || !tag.contains(KEY_VERSION, Tag.TAG_INT)
                    || tag.getInt(KEY_VERSION) != NBT_VERSION
                    || !hasBoundedString(tag, KEY_SELECTOR_KIND)
                    || !hasBoundedString(tag, KEY_SELECTOR_ID)
                    || !hasBoundedString(tag, KEY_COMPARISON)) return Optional.empty();

            SelectorKind selectorKind = parseSelectorKind(tag.getString(KEY_SELECTOR_KIND));
            Comparison comparison = parseComparison(tag.getString(KEY_COMPARISON));
            ResourceLocation selectorId = parseId(tag.getString(KEY_SELECTOR_ID));
            if (selectorKind == null || comparison == null || selectorId == null) return Optional.empty();

            ItemStack sample = ItemStack.EMPTY;
            if (tag.contains(KEY_SAMPLE)) {
                if (!tag.contains(KEY_SAMPLE, Tag.TAG_COMPOUND)) return Optional.empty();
                CompoundTag sampleTag = tag.getCompound(KEY_SAMPLE);
                if (sampleTag.isEmpty() || sampleTag.sizeInBytes() > MAX_NBT_BYTES) return Optional.empty();
                Optional<ItemStack> parsed = ItemStack.parse(registries, sampleTag);
                if (parsed.isEmpty() || parsed.get().isEmpty()) return Optional.empty();
                sample = parsed.get();
            }

            Set<ResourceLocation> components = new HashSet<>();
            if (tag.contains(KEY_COMPONENTS)) {
                if (!(tag.get(KEY_COMPONENTS) instanceof ListTag list)) return Optional.empty();
                if (list.size() > MAX_COMPONENTS
                        || (list.size() > 0 && list.getElementType() != Tag.TAG_STRING)) return Optional.empty();
                for (int i = 0; i < list.size(); i++) {
                    String raw = list.getString(i);
                    ResourceLocation componentId = parseId(raw);
                    if (componentId == null || !components.add(componentId)) return Optional.empty();
                    if (resolvePersistentComponent(componentId).isEmpty()) return Optional.empty();
                }
            }

            if (selectorKind == SelectorKind.ITEM_ID
                    && BuiltInRegistries.ITEM.getOptional(selectorId).isEmpty()) return Optional.empty();
            if (comparison == Comparison.ID_ONLY && !components.isEmpty()) return Optional.empty();
            if (comparison == Comparison.SELECTED_COMPONENTS
                    && (components.isEmpty() || sample.isEmpty())) return Optional.empty();
            if (comparison == Comparison.ALL_COMPONENTS && sample.isEmpty()) return Optional.empty();

            return Optional.of(new DollItemFilter(selectorKind, selectorId, comparison, sample, components));
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    private static ItemStack snapshotOf(ItemStack stack) {
        return stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
    }

    private static ResourceLocation itemId(ItemStack stack) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null) throw new IllegalArgumentException("Sample item is not registered");
        return id;
    }

    private static void requirePersistentComponent(ResourceLocation id) {
        if (resolvePersistentComponent(id).isEmpty()) {
            throw new IllegalArgumentException("Unknown or non-persistent component: " + id);
        }
    }

    private static Optional<DataComponentType<?>> resolvePersistentComponent(ResourceLocation id) {
        return BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(id)
                .filter(component -> !component.isTransient());
    }

    private static boolean hasBoundedString(CompoundTag tag, String key) {
        return tag.contains(key, Tag.TAG_STRING) && !tag.getString(key).isEmpty()
                && tag.getString(key).length() <= MAX_ID_LENGTH;
    }

    private static ResourceLocation parseId(String raw) {
        if (raw == null || raw.isEmpty() || raw.length() > MAX_ID_LENGTH) return null;
        return ResourceLocation.tryParse(raw);
    }

    private static SelectorKind parseSelectorKind(String raw) {
        return switch (raw) {
            case "ITEM_ID" -> SelectorKind.ITEM_ID;
            case "ITEM_TAG" -> SelectorKind.ITEM_TAG;
            default -> null;
        };
    }

    private static Comparison parseComparison(String raw) {
        return switch (raw) {
            case "ID_ONLY" -> Comparison.ID_ONLY;
            case "SELECTED_COMPONENTS" -> Comparison.SELECTED_COMPONENTS;
            case "ALL_COMPONENTS" -> Comparison.ALL_COMPONENTS;
            default -> null;
        };
    }
}
