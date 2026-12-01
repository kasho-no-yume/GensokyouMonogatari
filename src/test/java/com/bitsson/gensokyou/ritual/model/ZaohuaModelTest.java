package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.entity.ZaohuaFlightItem;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class ZaohuaModelTest {
    private static ModelRitualLayout layout(int tier) {
        return ModelRituals.current("gensokyou:zaohua_orrery", tier);
    }

    @ParameterizedTest @ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void everyTierHasIndependentRulesAndAllRealOfferingLocators(int tier) {
        var layout = layout(tier);
        int count = 8 * (tier + 1);
        assertEquals("gensokyou:zaohua_orrery" + (tier == 0 ? "" : "_t" + tier), layout.id().toString());
        assertEquals("gensokyou:zaohua_circle", layout.pattern().toString());
        assertEquals(1, layout.version());
        assertEquals(count, layout.slots().size());
        assertEquals(IntStream.range(0, count).boxed().toList(), layout.slotOrder());
        assertEquals(count, new HashSet<>(layout.pedestalPositions(BlockPos.ZERO)).size());
        assertEquals("gensokyou:model_ritual_core", ModelRituals.registry().item(layout.id()).toString());
        var match = new RitualMatch(layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", 1);
        assertSame(layout, ModelRitualLayout.forMatch(match));
        var rules = ModelRituals.registry().rules(match);
        assertFalse(rules.toggleable());
        assertTrue(rules.requirements().isEmpty());
        assertEquals(List.of(0, 1, 2, 3, 4, 5), rules.tiers());
        assertEquals(Set.of("idle"), layout.clipNames());
        assertEquals(6 + 2 * tier, layout.period());
        assertEquals(-1, layout.cells().get(BlockPos.ZERO).slot());
        var animation = ModelRitualAnimation.sample(layout, "idle", 37);
        for (int i = 0; i < count; i++) {
            var slot = layout.logicalSlotAt(i);
            var locator = animation.locator(slot.id());
            assertFalse(locator.mesh(), "preview offerings must never become permanent geometry");
            assertEquals(i, layout.cells().get(slot.cell()).slot());
            assertArrayEquals(new double[]{slot.x(), slot.y(), slot.z()}, new double[]{locator.x(), locator.y(), locator.z()});
            assertEquals(Math.round(layout.period() * 20) + 1, locator.tracks().get("position").size());
            assertArrayEquals(locator.sample("position", 0), locator.sample("position", layout.period()), 1e-6);
            assertEquals(0, (locator.sample("rotation", layout.period())[1] - locator.sample("rotation", 0)[1]) % 360, 1e-6);
        }
        assertTrue(layout.bones().stream().noneMatch(b -> b.name().startsWith("preview_item_")));
        assertTrue(layout.cells().keySet().stream().allMatch(p -> p.getY() < 3), "high ornaments reserve clearance, not ticking proxies");
    }

    @ParameterizedTest @ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void frozenModelOriginsConvergeAndKeepTheOriginalCurveCompatible(int tier) {
        var layout = layout(tier);
        var anchor = new BlockPos(39, 80, -27);
        var animation = ModelRitualAnimation.sample(layout, "idle", 37);
        for (var slot : layout.slots()) {
            double[] delta = animation.position(animation.locator(slot.id()));
            var expected = new Vec3(anchor.getX() + .5 + (slot.x() + delta[0]) / 16,
                    anchor.getY() + (slot.y() + delta[1]) / 16, anchor.getZ() + .5 + (slot.z() + delta[2]) / 16);
            var origin = anchor.offset(slot.cell());
            var legacy = new Vec3(origin.getX() + .5, origin.getY() + 1.1, origin.getZ() + .5);
            var offset = expected.subtract(legacy);
            assertEquals(0, expected.distanceTo(ZaohuaFlightItem.pathPos(anchor.asLong(), origin.asLong(), offset, 0)), 1e-9);
            assertEquals(0, ZaohuaFlightItem.convergencePoint(anchor).distanceTo(
                    ZaohuaFlightItem.pathPos(anchor.asLong(), origin.asLong(), offset, 1)), 1e-9);
            for (int tick = 0; tick <= 100; tick++) {
                double progress = tick / 100D;
                var point = ZaohuaFlightItem.pathPos(anchor.asLong(), origin.asLong(), offset, progress).subtract(Vec3.atLowerCornerOf(anchor));
                assertTrue(layout.bounds().contains(point), "model render bounds contain the original spiral FX");
                assertEquals(ZaohuaFlightItem.pathPos(anchor.asLong(), origin.asLong(), progress),
                        ZaohuaFlightItem.pathPos(anchor.asLong(), origin.asLong(), Vec3.ZERO, progress));
            }
        }
    }

    @ParameterizedTest @ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void craftingResourcesUseOneSharedItemAndExactPreviousLayout(int tier) throws Exception {
        var layout = layout(tier);
        try (var input = Objects.requireNonNull(getClass().getResourceAsStream("/data/gensokyou/recipe/" + layout.id().getPath() + ".json"));
             var reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            var json = JsonParser.parseReader(reader).getAsJsonObject();
            var result = json.getAsJsonObject("result");
            assertEquals("gensokyou:model_ritual_core", result.get("id").getAsString());
            assertEquals(layout.id().toString(), result.getAsJsonObject("components").get("gensokyou:model_ritual_layout").getAsString());
            var ingredients = json.getAsJsonArray("ingredients");
            assertEquals(9, ingredients.size());
            if (tier > 0) {
                var previous = ingredients.get(0).getAsJsonObject();
                assertEquals("neoforge:components", previous.get("type").getAsString());
                assertEquals("gensokyou:model_ritual_core", previous.getAsJsonArray("items").get(0).getAsString());
                assertEquals(layout(tier - 1).id().toString(), previous.getAsJsonObject("components").get("gensokyou:model_ritual_layout").getAsString());
            }
        }
    }
}
