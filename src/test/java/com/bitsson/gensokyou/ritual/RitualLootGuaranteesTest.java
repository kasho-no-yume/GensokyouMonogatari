package com.bitsson.gensokyou.ritual;

import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RitualLootGuaranteesTest {

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.ensureStarted();
    }

    @ParameterizedTest
    @CsvSource({"0,1", "1,2", "2,4"})
    void eachTierFillsAnEmptyPool(int level, int minimum) {
        var pool = List.of(new RitualLootTable.Weighted(Items.DIAMOND, 0.1));
        assertEquals(minimum, RitualLootGuarantees.minimumCount(level));
        assertEquals(Map.of(Items.DIAMOND, minimum), RitualLootGuarantees.supplements(
                level, Map.of(Items.STONE, 20), List.of(pool), RandomSource.create(1)));
    }

    @ParameterizedTest
    @CsvSource({"0,2", "1,1", "2,0", "3,0"})
    void onlyTheDeficitIsAdded(int existing, int expectedAdded) {
        var regular = Map.of(Items.DIAMOND, existing, Items.STONE, 20);
        var pool = List.of(new RitualLootTable.Weighted(Items.DIAMOND, 1));
        var added = RitualLootGuarantees.supplements(1, regular, List.of(pool), RandomSource.create(2));
        assertEquals(expectedAdded, added.getOrDefault(Items.DIAMOND, 0));
        assertEquals(Map.of(Items.DIAMOND, existing, Items.STONE, 20), regular);
    }

    @Test
    void separatePoolsGetSeparateMinimaAndZeroWeightsAreIgnored() {
        var first = List.of(new RitualLootTable.Weighted(Items.DIAMOND, 1));
        var second = List.of(new RitualLootTable.Weighted(Items.EMERALD, 0.01),
                new RitualLootTable.Weighted(Items.COAL, 0));
        assertEquals(Map.of(Items.DIAMOND, 1, Items.EMERALD, 2), RitualLootGuarantees.supplements(
                1, Map.of(Items.DIAMOND, 1, Items.COAL, 10), List.of(first, second), RandomSource.create(3)));
    }

    @Test
    void emptyAndZeroWeightPoolsLeaveOutputAndRandomUntouched() {
        var random = RandomSource.create(4);
        var control = RandomSource.create(4);
        var zero = List.of(new RitualLootTable.Weighted(Items.DIAMOND, 0));
        assertTrue(RitualLootGuarantees.supplements(2, Map.of(), List.of(List.of(), zero), random).isEmpty());
        assertEquals(control.nextLong(), random.nextLong());
    }

    @Test
    void duplicateEntriesCountAnExistingItemOnlyOnce() {
        var pool = List.of(new RitualLootTable.Weighted(Items.DIAMOND, 1),
                new RitualLootTable.Weighted(Items.DIAMOND, 3));
        assertEquals(Map.of(Items.DIAMOND, 1), RitualLootGuarantees.supplements(
                1, Map.of(Items.DIAMOND, 1), List.of(pool), RandomSource.create(5)));
    }

    @Test
    void repeatedWeightsKeepTheirCombinedRelativeWeight() {
        var pool = List.of(new RitualLootTable.Weighted(Items.DIAMOND, 1),
                new RitualLootTable.Weighted(Items.EMERALD, 2),
                new RitualLootTable.Weighted(Items.DIAMOND, 3));
        var random = RandomSource.create(6);
        var control = RandomSource.create(6);
        var expected = RitualLootTable.rollMany(List.of(new RitualLootTable.Weighted(Items.DIAMOND, 4),
                new RitualLootTable.Weighted(Items.EMERALD, 2)), 4, control);
        assertEquals(expected, RitualLootGuarantees.supplements(2, Map.of(), List.of(pool), random));
    }

    @Test
    void overlappingPoolsUseTheCurrentOutputIncludingEarlierSupplements() {
        var first = List.of(new RitualLootTable.Weighted(Items.DIAMOND, 1));
        var second = List.of(new RitualLootTable.Weighted(Items.DIAMOND, 1),
                new RitualLootTable.Weighted(Items.EMERALD, 1));
        var random = RandomSource.create(7);
        var control = RandomSource.create(7);
        control.nextDouble();
        assertEquals(Map.of(Items.DIAMOND, 1), RitualLootGuarantees.supplements(
                1, Map.of(Items.DIAMOND, 1), List.of(first, second), random));
        assertEquals(control.nextLong(), random.nextLong());
    }

    @Test
    void satisfiedPoolsDoNotAdvanceRandomOrChangeRegularOutput() {
        var regular = Map.of(Items.DIAMOND, 3);
        var pool = List.of(new RitualLootTable.Weighted(Items.DIAMOND, 1));
        var random = RandomSource.create(8);
        var control = RandomSource.create(8);
        assertTrue(RitualLootGuarantees.supplements(1, regular, List.of(pool, pool), random).isEmpty());
        assertEquals(Map.of(Items.DIAMOND, 3), regular);
        assertEquals(control.nextLong(), random.nextLong());
    }
}
