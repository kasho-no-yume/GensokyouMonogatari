package com.bitsson.gensokyou.ritual.behavior;

import com.bitsson.gensokyou.ritual.RitualLootTable;
import com.bitsson.gensokyou.ritual.WatatsumiSpecialLoot;
import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WatatsumiTokenGuaranteeTest {

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.ensureStarted();
    }

    private static WatatsumiSpecialLoot table() {
        return new WatatsumiSpecialLoot(List.of(new RitualLootTable.Weighted(Items.PRISMARINE_SHARD, 1)),
                List.of(new RitualLootTable.Weighted(Items.DIAMOND, 0.1)),
                List.of(new RitualLootTable.Weighted(Items.EMERALD, 0.01)));
    }

    private static int count(List<ItemStack> output, Item item) {
        return output.stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void tierZeroUsesOnlyTheUnlockedTokenPools(boolean low, boolean high) {
        var fish = new ItemStack(Items.COD, 5);
        var output = new ArrayList<>(List.of(fish));
        WatatsumiBehavior.supplementTokenPools(output, table(), 0, low, high, RandomSource.create(1));
        assertSame(fish, output.getFirst());
        assertEquals(5, count(output, Items.COD));
        assertEquals(low ? 1 : 0, count(output, Items.DIAMOND));
        assertEquals(high ? 1 : 0, count(output, Items.EMERALD));
        assertEquals(0, count(output, Items.PRISMARINE_SHARD));
        assertTrue(!WatatsumiBehavior.specialUnlocked(0) && !WatatsumiBehavior.treasureUnlocked(0));
    }

    @ParameterizedTest
    @CsvSource({"1,2", "2,4"})
    void higherTiersCountRegularTokenDropsAndOnlyAppendDeficits(int tier, int minimum) {
        var output = new ArrayList<>(List.of(new ItemStack(Items.DIAMOND), new ItemStack(Items.EMERALD, 5)));
        WatatsumiBehavior.supplementTokenPools(output, table(), tier, true, true, RandomSource.create(2));
        assertEquals(minimum, count(output, Items.DIAMOND));
        assertEquals(5, count(output, Items.EMERALD));
    }

    @Test
    void vanillaStacksKeepIdentityComponentsAndStackSizes() {
        var rod = new ItemStack(Items.FISHING_ROD);
        rod.setDamageValue(17);
        rod.set(DataComponents.CUSTOM_NAME, Component.literal("treasure rod"));
        var before = rod.copy();
        var ink = new ItemStack(Items.INK_SAC, 10);
        var heart = new ItemStack(Items.HEART_OF_THE_SEA);
        var output = new ArrayList<>(List.of(rod, ink, heart));
        WatatsumiBehavior.supplementTokenPools(output, table(), 2, true, true, RandomSource.create(3));
        assertSame(rod, output.getFirst());
        assertTrue(ItemStack.isSameItemSameComponents(before, rod));
        assertSame(ink, output.get(1));
        assertEquals(10, ink.getCount());
        assertSame(heart, output.get(2));
        assertEquals(4, count(output, Items.DIAMOND));
        assertEquals(4, count(output, Items.EMERALD));
    }

    @Test
    void supplementalUnstackableItemsAreSplitIntoLegalStacks() {
        var special = new WatatsumiSpecialLoot(List.of(),
                List.of(new RitualLootTable.Weighted(Items.FISHING_ROD, 1)), List.of());
        var output = new ArrayList<ItemStack>();
        WatatsumiBehavior.supplementTokenPools(output, special, 2, true, false, RandomSource.create(4));
        assertEquals(4, output.size());
        assertTrue(output.stream().allMatch(stack -> stack.is(Items.FISHING_ROD) && stack.getCount() == 1));
    }
}
