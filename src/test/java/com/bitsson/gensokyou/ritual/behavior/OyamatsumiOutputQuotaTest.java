package com.bitsson.gensokyou.ritual.behavior;

import com.bitsson.gensokyou.ritual.RitualLootTable;
import com.bitsson.gensokyou.ritual.RitualLootLoader;
import com.bitsson.gensokyou.ritual.RitualLootGuarantees;
import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OyamatsumiOutputQuotaTest {

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.ensureStarted();
    }

    private static List<RitualLootTable.Weighted> weights(double... values) {
        java.util.ArrayList<RitualLootTable.Weighted> out = new java.util.ArrayList<>();
        for (double value : values) {
            out.add(new RitualLootTable.Weighted(null, value));
        }
        return List.copyOf(out);
    }

    @Test
    void stoneAndMineralQuotasScaleIndependently() {
        assertEquals(30, ToolSacrificeBehavior.scaledCount(30, 4, 0));
        assertEquals(120, ToolSacrificeBehavior.scaledCount(30, 4, 1));
        assertEquals(480, ToolSacrificeBehavior.scaledCount(30, 4, 2));
        assertEquals(10, ToolSacrificeBehavior.scaledCount(10, 2, 0));
        assertEquals(20, ToolSacrificeBehavior.scaledCount(10, 2, 1));
        assertEquals(40, ToolSacrificeBehavior.scaledCount(10, 2, 2));
        assertEquals(140, 120 + 20);
        assertEquals(520, 480 + 40);
    }

    @Test
    void eachChannelHasItsOwnBaseAndConditionalPools() {
        RitualLootTable.TierTable stoneTier = new RitualLootTable.TierTable(
                "wood", List.of(), weights(4), weights(2));
        RitualLootTable.OutputChannel stone = new RitualLootTable.OutputChannel(
                "stone", 100, weights(1), List.of(), List.of(), List.of(stoneTier));
        RitualLootTable.TierTable mineralTier = new RitualLootTable.TierTable(
                "wood", weights(1), weights(3), List.of());
        RitualLootTable.OutputChannel mineral = new RitualLootTable.OutputChannel(
                "mineral", 0, List.of(), weights(5), List.of(), List.of(mineralTier));

        List<RitualLootTable.Weighted> stoneBase = RitualLootTable.buildPool(
                stone, "wood", false, false, false, false);
        List<RitualLootTable.Weighted> mineralBase = RitualLootTable.buildPool(
                mineral, "wood", false, false, false, false);
        assertEquals(1, stoneBase.size());
        assertEquals(100.0, stoneBase.getFirst().weight());
        assertEquals(List.of(1.0), mineralBase.stream().map(RitualLootTable.Weighted::weight).toList());

        List<RitualLootTable.Weighted> stoneWithNether = RitualLootTable.buildPool(
                stone, "wood", true, false, false, false);
        List<RitualLootTable.Weighted> mineralWithNether = RitualLootTable.buildPool(
                mineral, "wood", true, false, false, false);
        assertEquals(List.of(100.0, 4.0), stoneWithNether.stream()
                .map(RitualLootTable.Weighted::weight).toList());
        assertEquals(List.of(1.0, 3.0), mineralWithNether.stream()
                .map(RitualLootTable.Weighted::weight).toList());

        List<RitualLootTable.Weighted> mineralWithToken = RitualLootTable.buildPool(
                mineral, "wood", false, false, true, false);
        assertEquals(List.of(1.0, 5.0), mineralWithToken.stream()
                .map(RitualLootTable.Weighted::weight).toList());
        assertTrue(stoneBase.stream().allMatch(entry -> entry.weight() == 100.0));
    }

    @Test
    void saturationPreventsIntegerOverflow() {
        assertEquals(Integer.MAX_VALUE,
                ToolSacrificeBehavior.scaledCount(30, 1000, 3));
    }

    @Test
    void loaderAcceptsIndependentOutputChannels() {
        var json = JsonParser.parseString("""
                {
                  "pattern": "gensokyou:test",
                  "toolTag": "#minecraft:pickaxes",
                  "tables": [{"tier":"wood"}],
                  "output_channels": [
                    {"id":"stone", "commonsTotal":100,
                     "commons":[["minecraft:stone",1]],
                     "tables":[{"tier":"wood"}]},
                    {"id":"mineral", "commonsTotal":0, "commons":[],
                     "tables":[{"tier":"wood", "special":[["minecraft:iron_ore",1]]}]}
                  ]
                }
                """).getAsJsonObject();
        RitualLootTable table = RitualLootLoader.parseFileForClient(json);

        assertEquals(ResourceLocation.parse("gensokyou:test"), table.patternId());
        assertEquals(List.of("stone", "mineral"), table.outputChannels().stream()
                .map(RitualLootTable.OutputChannel::id).toList());
        assertEquals(100.0, RitualLootTable.sumWeight(RitualLootTable.buildPool(
                table.outputChannels().get(0), "wood", false, false, false, false)));
        assertEquals(1.0, RitualLootTable.sumWeight(RitualLootTable.buildPool(
                table.outputChannels().get(1), "wood", false, false, false, false)));
    }

    @Test
    void sharedNetherPoolHasOneMinimumAcrossBothChannels() {
        var stoneTier = new RitualLootTable.TierTable("wood", List.of(),
                List.of(new RitualLootTable.Weighted(Items.NETHERRACK, 1)), List.of());
        var mineralTier = new RitualLootTable.TierTable("wood", List.of(),
                List.of(new RitualLootTable.Weighted(Items.QUARTZ, 1)), List.of());
        var stone = new RitualLootTable.OutputChannel("stone", 100, List.of(), List.of(), List.of(), List.of(stoneTier));
        var mineral = new RitualLootTable.OutputChannel("mineral", 0, List.of(), List.of(), List.of(), List.of(mineralTier));
        var table = new RitualLootTable(ResourceLocation.parse("gensokyou:test"), null, 100, 3, 1,
                List.of(), List.of(), List.of(), List.of(stoneTier), List.of(stone, mineral));
        var behavior = new OyamatsumiBehavior();
        var regular = Map.of(Items.STONE, 30, Items.COAL, 9, Items.QUARTZ, 1);
        var pools = behavior.guaranteePools(table, "wood", true, true, false, false);
        assertEquals(List.of(Items.NETHERRACK, Items.QUARTZ), pools.getFirst().stream()
                .map(RitualLootTable.Weighted::item).toList());
        assertTrue(pools.get(1).isEmpty());
        var added = RitualLootGuarantees.supplements(1, regular, pools, RandomSource.create(10));
        assertEquals(1, added.values().stream().mapToInt(Integer::intValue).sum());
        assertTrue(added.keySet().stream().allMatch(item -> item == Items.NETHERRACK || item == Items.QUARTZ));
        assertEquals(40, regular.values().stream().mapToInt(Integer::intValue).sum());
        assertTrue(RitualLootGuarantees.supplements(1, regular,
                behavior.guaranteePools(table, "wood", false, true, false, false), RandomSource.create(10)).isEmpty());
    }

    @Test
    void singlePoolFallbackUsesOnlyTheRootTable() {
        var tier = new RitualLootTable.TierTable("wood", List.of(), List.of(),
                List.of(new RitualLootTable.Weighted(Items.END_STONE, 1)));
        var table = new RitualLootTable(ResourceLocation.parse("gensokyou:test"), null, 100, 3, 1,
                List.of(), List.of(), List.of(), List.of(tier));
        assertEquals(Map.of(Items.END_STONE, 4), RitualLootGuarantees.supplements(2, Map.of(),
                new OyamatsumiBehavior().guaranteePools(table, "unknown", true, true, true, true), RandomSource.create(11)));
    }
}
