package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DollItemFilterTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.ensureStarted();
    }

    @Test
    void idOnlyMatchesSameItemRegardlessOfComponentsOrCountAndDoesNotMutate() {
        ItemStack sample = new ItemStack(Items.IRON_PICKAXE, 7);
        sample.set(DataComponents.CUSTOM_NAME, Component.literal("sample"));
        DollItemFilter filter = DollItemFilter.byItem(sample);

        ItemStack candidate = new ItemStack(Items.IRON_PICKAXE, 31);
        candidate.set(DataComponents.CUSTOM_NAME, Component.literal("different"));
        int sampleCount = sample.getCount();
        int candidateCount = candidate.getCount();

        assertTrue(filter.test(candidate));
        assertFalse(filter.test(new ItemStack(Items.DIAMOND_PICKAXE)));
        assertEquals(sampleCount, sample.getCount());
        assertEquals(candidateCount, candidate.getCount());
        ItemStack snapshot = filter.sampleSnapshot();
        assertNotSame(sample, snapshot);
        assertEquals(1, snapshot.getCount());
        assertEquals(Component.literal("sample"), snapshot.get(DataComponents.CUSTOM_NAME));
        snapshot.set(DataComponents.CUSTOM_NAME, Component.literal("edited snapshot"));
        assertEquals(Component.literal("sample"), filter.sampleSnapshot().get(DataComponents.CUSTOM_NAME));
    }

    @Test
    void selectedComponentComparisonUsesOnlyRequestedEffectiveValues() {
        ResourceLocation damageId = componentId(DataComponents.DAMAGE);
        ItemStack sample = new ItemStack(Items.IRON_PICKAXE);
        sample.set(DataComponents.DAMAGE, 26);
        sample.set(DataComponents.CUSTOM_NAME, Component.literal("sample"));
        DollItemFilter filter = DollItemFilter.byItem(sample, List.of(damageId));

        ItemStack matching = new ItemStack(Items.IRON_PICKAXE, 4);
        matching.set(DataComponents.DAMAGE, 26);
        matching.set(DataComponents.CUSTOM_NAME, Component.literal("other"));
        ItemStack differentDamage = new ItemStack(Items.IRON_PICKAXE);
        differentDamage.set(DataComponents.DAMAGE, 27);

        assertTrue(filter.test(matching));
        assertFalse(filter.test(differentDamage));
        assertEquals(26, filter.sampleSnapshot().get(DataComponents.DAMAGE).intValue());
    }

    @Test
    void allEffectiveComponentsAreComparedButStackCountIsIgnored() {
        ItemStack sample = new ItemStack(Items.POTION);
        sample.set(DataComponents.CUSTOM_NAME, Component.literal("named potion"));
        DollItemFilter filter = DollItemFilter.byItem(sample, DollItemFilter.Comparison.ALL_COMPONENTS);

        ItemStack same = sample.copyWithCount(13);
        ItemStack changed = sample.copyWithCount(2);
        changed.set(DataComponents.CUSTOM_NAME, Component.literal("other potion"));

        assertTrue(filter.test(same));
        assertFalse(filter.test(changed));
        assertEquals(1, filter.sampleSnapshot().getCount());
    }

    @Test
    void filterRoundTripsWithComponentSnapshotAndIgnoresMalformedNbt() {
        ItemStack sample = new ItemStack(Items.IRON_PICKAXE);
        sample.set(DataComponents.DAMAGE, 26);
        ResourceLocation damageId = componentId(DataComponents.DAMAGE);
        DollItemFilter original = DollItemFilter.byItem(sample, List.of(damageId));

        CompoundTag encoded = original.encode(RegistryAccess.EMPTY).orElseThrow();
        DollItemFilter decoded = DollItemFilter.decode(encoded, RegistryAccess.EMPTY).orElseThrow();
        ItemStack matching = new ItemStack(Items.IRON_PICKAXE, 9);
        matching.set(DataComponents.DAMAGE, 26);
        ItemStack wrong = new ItemStack(Items.IRON_PICKAXE);
        wrong.set(DataComponents.DAMAGE, 50);
        assertTrue(decoded.test(matching));
        assertFalse(decoded.test(wrong));

        CompoundTag malformedComponent = encoded.copy();
        ListTag componentList = new ListTag();
        componentList.add(StringTag.valueOf("minecraft:not_a_real_component"));
        malformedComponent.put("Components", componentList);
        assertEquals(Optional.empty(), DollItemFilter.decode(malformedComponent, RegistryAccess.EMPTY));

        CompoundTag malformedId = encoded.copy();
        malformedId.putString("SelectorId", "this is not an id");
        assertEquals(Optional.empty(), DollItemFilter.decode(malformedId, RegistryAccess.EMPTY));
    }

    @Test
    void idWithoutSampleRoundTripsWithoutSerializingAnEmptyStack() {
        ResourceLocation itemId = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.BLAZE_POWDER);
        DollItemFilter filter = DollItemFilter.byItemId(itemId);

        DollItemFilter restored = DollItemFilter.decode(
                filter.encode(RegistryAccess.EMPTY).orElseThrow(), RegistryAccess.EMPTY).orElseThrow();
        assertTrue(restored.test(new ItemStack(Items.BLAZE_POWDER, 12)));
        assertFalse(restored.test(new ItemStack(Items.GUNPOWDER)));
        assertTrue(restored.sampleSnapshot().isEmpty());
    }

    @Test
    void tagSelectorRoundTripsWithoutRequiringAnItemSample() {
        ResourceLocation tagId = ResourceLocation.fromNamespaceAndPath("minecraft", "planks");
        DollItemFilter filter = DollItemFilter.byTag(tagId);

        DollItemFilter restored = DollItemFilter.decode(
                filter.encode(RegistryAccess.EMPTY).orElseThrow(), RegistryAccess.EMPTY).orElseThrow();
        assertEquals(DollItemFilter.SelectorKind.ITEM_TAG, restored.selectorKind());
        assertEquals(tagId, restored.selectorId());
        assertEquals(DollItemFilter.Comparison.ID_ONLY, restored.comparison());
        assertTrue(restored.sampleSnapshot().isEmpty());
    }

    private static ResourceLocation componentId(net.minecraft.core.component.DataComponentType<?> type) {
        ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
        if (id == null) throw new AssertionError("Component is not registered: " + type);
        return id;
    }
}
