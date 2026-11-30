package com.bitsson.gensokyou.ritual;

import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;
import javax.annotation.Nullable;
import java.util.*;

/** Business-only rules. No palette, structure cells, symmetry expansion or legacy matcher. */
public interface RitualRules {
    List<Integer> ALL_TIERS = List.of(0,1,2,3,4,5);
    ResourceLocation id();
    List<Offering> requirements();
    boolean toggleable();
    List<Integer> tiers();

    record Settings(ResourceLocation id, List<Offering> requirements, boolean toggleable, List<Integer> tiers) implements RitualRules {
        public Settings { Objects.requireNonNull(id); requirements = List.copyOf(requirements); tiers = List.copyOf(tiers); }
    }
    enum ConsumeMode { NONE, ON_ACTIVATE, PERIODIC }
    /** Business logical slot; a model uses its authored slotOrder, never old world-coordinate order. */
    record Offering(char key, int slot, ItemRequirement item, ConsumeMode consume, int period) {
        public boolean periodic() { return consume == ConsumeMode.PERIODIC; }
    }
    record ItemRequirement(@Nullable Item item, @Nullable TagKey<Item> tag) {
        public boolean matches(ItemStack stack) {
            return !stack.isEmpty() && (tag != null ? stack.is(tag) : item != null && stack.is(item));
        }
        public ItemStack representative() {
            if (item != null) return new ItemStack(item);
            if (tag != null) {
                Optional<HolderSet.Named<Item>> holders = BuiltInRegistries.ITEM.getTag(tag);
                if (holders.isPresent()) for (Holder<Item> holder : holders.get()) return new ItemStack(holder.value());
            }
            return ItemStack.EMPTY;
        }
    }
}
