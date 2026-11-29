package com.bitsson.gensokyou.worldgen;

import com.google.gson.JsonParser;
import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MagicForestMicrozonesTest {
    private static final long[] SEEDS = {424242L, 987654321L};

    @Test
    void dualSeedsHaveAllThreeInteriorsAndOrdinaryWoodlandSeparators() {
        for (long seed : SEEDS) {
            var counts = new EnumMap<MagicForestMicrozones.Kind, Integer>(MagicForestMicrozones.Kind.class);
            int research = 0, total = 0;
            for (int cx = -15; cx <= -7; cx++) {
                for (int cz = -15; cz <= -7; cz++) {
                    var patch = MagicForestMicrozones.patch(seed, cx, cz);
                    var core = MagicForestMicrozones.sample(seed, patch.x(), patch.z());
                    assertEquals(patch.kind(), core.kind());
                    assertEquals(1, core.strength());
                    counts.merge(core.kind(), 1, Integer::sum);
                    if (patch.researchTrace()) research++;
                    total++;
                    assertEquals(MagicForestMicrozones.Kind.WOODLAND,
                            MagicForestMicrozones.sample(seed, cx * 160, cz * 160 + 80).kind());
                    assertEquals(MagicForestMicrozones.Kind.WOODLAND,
                            MagicForestMicrozones.sample(seed, cx * 160 + 159, cz * 160 + 80).kind());
                }
            }
            for (var kind : new MagicForestMicrozones.Kind[]{MagicForestMicrozones.Kind.GLADE,
                    MagicForestMicrozones.Kind.MUSHROOM_HOLLOW, MagicForestMicrozones.Kind.THICKET}) {
                assertTrue(counts.getOrDefault(kind, 0) >= 12, seed + " missing dispersed " + kind);
            }
            assertTrue(research > total / 10 && research < total / 2, "Research must stay sparse: " + research);
        }
    }

    @Test
    void transectsBlendMonotonicallyAndHollowsStayShallow() {
        for (long seed : SEEDS) {
            for (int cx = -15; cx <= -7; cx++) {
                var patch = MagicForestMicrozones.patch(seed, cx, -10);
                double lastStrength = 1;
                int lastDepth = patch.kind() == MagicForestMicrozones.Kind.MUSHROOM_HOLLOW ? 3 : 0;
                boolean transition = false;
                for (int dx = 0; dx <= patch.radiusX() + 8; dx++) {
                    var sample = MagicForestMicrozones.sample(seed, patch.x() + dx, patch.z());
                    assertTrue(sample.strength() <= lastStrength);
                    assertTrue(Math.abs(sample.strength() - lastStrength) < 0.09);
                    assertTrue(Math.abs(sample.depression() - lastDepth) <= 1);
                    transition |= sample.strength() > 0 && sample.strength() < 1;
                    lastStrength = sample.strength();
                    lastDepth = sample.depression();
                }
                assertTrue(transition);
                assertEquals(0, lastStrength);
                assertEquals(0, lastDepth);
            }
        }
    }

    @Test
    void canopyAndUnderstoryExpressDifferentSilhouettes() {
        for (var kind : MagicForestMicrozones.Kind.values()) {
            var sample = new MagicForestMicrozones.Sample(
                    new MagicForestMicrozones.Patch(0, 0, 80, 80, 50, 45, kind, false), 1);
            if (kind == MagicForestMicrozones.Kind.GLADE) {
                assertEquals(0, sample.vegetationChance("canopy"));
                assertEquals(0, sample.vegetationChance("understory"));
            } else if (kind == MagicForestMicrozones.Kind.THICKET) {
                assertEquals(1, sample.vegetationChance("canopy"));
                assertTrue(sample.vegetationChance("understory") < 0.2);
            } else if (kind == MagicForestMicrozones.Kind.MUSHROOM_HOLLOW) {
                assertEquals(3, sample.depression());
                assertEquals(1, sample.vegetationChance("ground"));
            } else {
                assertEquals(1, sample.vegetationChance("canopy"));
                assertEquals(1, sample.vegetationChance("ground"));
            }
        }
    }

    @Test
    void hollowGroundScannerFindsTheHumusFloorBelowSeaLevelAndPoolWater() {
        MinecraftTestBootstrap.ensureStarted();
        WorldGenLevel level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getHeight" -> 62;
                    case "getMinBuildHeight" -> -64;
                    case "getBlockState" -> {
                        int y = ((BlockPos) args[0]).getY();
                        yield (y <= 60 ? Blocks.DIRT : y == 61 ? Blocks.WATER : Blocks.AIR).defaultBlockState();
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        assertEquals(60, MagicForestEcologyFeature.groundY(level, -2400, -900));
    }

    @Test
    void undergrowthScannerAcceptsForestAttachmentsAndKeepsSolidGround() {
        MinecraftTestBootstrap.ensureStarted();
        // Reuse a registered HangingRootsBlock; the native bead vine uses this same class.
        var plant = Blocks.HANGING_ROOTS.defaultBlockState();
        assertTrue(MagicForestEcologyFeature.undergrowth(plant));
        assertTrue(MagicForestEcologyFeature.undergrowth(Blocks.GLOW_LICHEN.defaultBlockState()));
        assertTrue(MagicForestEcologyFeature.undergrowth(Blocks.HANGING_ROOTS.defaultBlockState()));
        assertFalse(MagicForestEcologyFeature.undergrowth(Blocks.OAK_LOG.defaultBlockState()));
        assertFalse(MagicForestEcologyFeature.undergrowth(Blocks.STONE.defaultBlockState()));
        WorldGenLevel level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getHeight" -> 66;
                    case "getMinBuildHeight" -> -64;
                    case "getBlockState" -> {
                        int y = ((BlockPos) args[0]).getY();
                        yield y <= 64 ? Blocks.DIRT.defaultBlockState() : y == 65 ? plant : Blocks.AIR.defaultBlockState();
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        assertEquals(64, MagicForestEcologyFeature.groundY(level, -1991, -1350));
    }

    @Test
    void vanillaFeatureSorterKeepsEveryExistingOreSeedIndex() throws Exception {
        MinecraftTestBootstrap.ensureStarted();
        Map<String, PlacedFeature> byName = new HashMap<>();
        Map<PlacedFeature, String> names = new HashMap<>();
        List<List<HolderSet<PlacedFeature>>> current = new ArrayList<>();
        List<List<HolderSet<PlacedFeature>>> baseline = new ArrayList<>();
        Set<String> added = Set.of("gensokyou:magic_forest_floor", "gensokyou:magic_forest_details", "gensokyou:starcrown_thicket");
        // Match GensokyoBiomeSource.collectPossibleBiomes: DFS seed order depends on the source order.
        for (String biome : List.of("sanzu_river", "hakurei_shrine", "moriya_mountain", "magic_forest",
                "misty_bamboo_grove", "hakugyokurou", "chireiden", "scarlet_devil_mansion", "misty_lake", "human_village")) {
            Path path = Path.of("src/main/resources/data/gensokyou/worldgen/biome", biome + ".json");
            var steps = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonArray("features");
            List<HolderSet<PlacedFeature>> now = new ArrayList<>(), before = new ArrayList<>();
            for (var step : steps) {
                List<Holder<PlacedFeature>> nowFeatures = new ArrayList<>(), oldFeatures = new ArrayList<>();
                for (var id : step.getAsJsonArray()) {
                    String name = id.getAsString();
                    PlacedFeature feature = byName.computeIfAbsent(name, key -> {
                        // Distinct configurations give each resource its own real PlacedFeature identity.
                        var value = new PlacedFeature(Holder.direct(new ConfiguredFeature<>(Feature.NO_OP,
                                new NoneFeatureConfiguration())), List.of());
                        names.put(value, key);
                        return value;
                    });
                    var holder = Holder.direct(feature);
                    nowFeatures.add(holder);
                    if (!added.contains(name)) oldFeatures.add(holder);
                }
                now.add(HolderSet.direct(nowFeatures));
                before.add(HolderSet.direct(oldFeatures));
            }
            current.add(now);
            baseline.add(before);
        }
        var actual = FeatureSorter.buildFeaturesPerStep(current, features -> features, true).get(6).features();
        var expected = FeatureSorter.buildFeaturesPerStep(baseline, features -> features, true).get(6).features();
        assertEquals(expected.stream().map(names::get).toList(), actual.stream().map(names::get).toList(),
                "Forest decoration must not reseed ores in any biome");
    }

    @Test
    void datapackKeepsOresAndAllExistingVegetationInTheirOriginalRelativeOrder() throws Exception {
        Path worldgen = Path.of("src/main/resources/data/gensokyou/worldgen");
        var biome = JsonParser.parseString(Files.readString(worldgen.resolve("biome/magic_forest.json"))).getAsJsonObject();
        var steps = biome.getAsJsonArray("features");
        assertEquals(11, steps.size());
        assertEquals(0, steps.get(2).getAsJsonArray().size(), "An early-step root changes vanilla's ore feature seed order");
        for (String ore : new String[]{"spirit_iron_ore", "cinnabar", "star_silver_ore", "inkglow_stone"}) {
            assertTrue(steps.get(6).toString().contains(ore));
        }
        var vegetation = steps.get(9).getAsJsonArray();
        String joined = vegetation.toString();
        int previous = -1;
        for (String feature : new String[]{"magic_forest_floor", "starcrown_grove", "starcrown_thicket", "magic_grove", "bluecurl_fern",
                "bead_vine", "ear_bracket", "magic_mushroom", "magic_forest_details", "salt_whisker"}) {
            int index = joined.indexOf(feature);
            assertTrue(index > previous, feature + " is missing or out of order");
            previous = index;
            assertTrue(Files.isRegularFile(worldgen.resolve("placed_feature/" + feature + ".json")));
        }
    }
}
