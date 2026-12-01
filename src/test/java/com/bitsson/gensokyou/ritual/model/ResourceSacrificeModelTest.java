package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualMatch;
import com.google.gson.*;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import java.util.*;
import java.util.stream.*;

import static org.junit.jupiter.api.Assertions.*;

/** Contracts for the twelve new layouts, not a replacement for published compatibility fixtures. */
class ResourceSacrificeModelTest {
    static Stream<Arguments> tiers() {
        return Stream.of(new String[]{"kukunochi_grove", "kukunochi_circle"},
                        new String[]{"kayanohime_arbor", "kaya_no_hime_circle"},
                        new String[]{"watatsumi_sanctuary", "watatsumi_circle"},
                        new String[]{"haniyasu_kiln", "haniyasu_circle"})
                .flatMap(f -> IntStream.range(0, 3).mapToObj(t -> Arguments.of(f[0], f[1], t)));
    }

    @ParameterizedTest @MethodSource("tiers")
    void explicitIdentitySlotCountsRulesLocatorsAndSmoothIdle(String family, String pattern, int tier) {
        var layout = ModelRituals.current("gensokyou:" + family, tier);
        int count = family.equals("watatsumi_sanctuary") ? 4 : 4 * (tier + 1);
        assertEquals("gensokyou:" + family + (tier == 0 ? "" : "_t" + tier), layout.id().toString());
        assertEquals("gensokyou:" + pattern, layout.pattern().toString());
        assertEquals(1, layout.version());
        assertEquals(count, layout.slots().size());
        assertEquals(IntStream.range(0, count).boxed().toList(), layout.slotOrder());
        assertEquals(count, new HashSet<>(layout.pedestalPositions(BlockPos.ZERO)).size());
        assertEquals("gensokyou:model_ritual_core", ModelRituals.registry().item(layout.id()).toString());
        var match = new RitualMatch(layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", 1);
        assertSame(layout, ModelRitualLayout.forMatch(match));
        var rules = ModelRituals.registry().rules(match);
        assertTrue(rules.toggleable()); assertTrue(rules.requirements().isEmpty());
        assertEquals(List.of(0, 1, 2), rules.tiers());
        assertEquals(Set.of("idle"), layout.clipNames());
        assertEquals(new double[]{6, 8, 12}[tier], layout.period());
        assertEquals(-1, layout.cells().get(BlockPos.ZERO).slot());
        for (int i = 0; i < count; i++) {
            var slot = layout.logicalSlotAt(i);
            assertEquals(i, slot.id()); assertEquals(i, layout.cells().get(slot.cell()).slot());
            var locator = layout.bones().stream().filter(b -> b.name().equals("slot_" + slot.id())).findFirst().orElseThrow();
            assertFalse(locator.mesh(), "preview tools/tokens must not become permanent offerings");
            assertArrayEquals(new double[]{slot.x(), slot.y(), slot.z()}, new double[]{locator.x(), locator.y(), locator.z()});
            assertEquals(Math.round(layout.period() * 20) + 1, locator.tracks().get("position").size(), "smooth source curves are baked, not flattened");
            assertArrayEquals(locator.sample("position", 0), locator.sample("position", layout.period()), 1e-6);
            assertEquals(0, (locator.sample("rotation", layout.period())[1] - locator.sample("rotation", 0)[1]) % 360, 1e-6);
        }
        assertTrue(layout.bones().stream().noneMatch(b -> b.name().startsWith("preview_item_")));
        assertTrue(layout.cells().values().stream().anyMatch(c -> !c.shape().toAabbs().equals(c.collisionShape().toAabbs())));
        assertTrue(layout.cells().keySet().stream().allMatch(p -> p.getY() < 3), "high-air ornaments do not allocate proxies");
    }

    @Test void haniyasuAuthoredOrderIsTerracedRatherThanSpatiallyResorted() {
        var t1 = ModelRituals.current("gensokyou:haniyasu_kiln", 1);
        assertEquals(24.2, t1.logicalSlotAt(0).y()); assertEquals(31.7, t1.logicalSlotAt(4).y());
        var t2 = ModelRituals.current("gensokyou:haniyasu_kiln", 2);
        assertEquals(-56, t2.logicalSlotAt(0).x()); assertEquals(-56, t2.logicalSlotAt(0).z());
        assertEquals(56, t2.logicalSlotAt(3).x()); assertEquals(56, t2.logicalSlotAt(3).z());
        assertEquals(24.7, t2.logicalSlotAt(0).y()); assertEquals(33.2, t2.logicalSlotAt(4).y()); assertEquals(40.7, t2.logicalSlotAt(8).y());
    }

    @Test void mixedTrayCellsResolveEachSubvolumeAndKeepStableAutomationOwnership() {
        int mixed = 0, realMixed = 0;
        for (int tier = 1; tier <= 2; tier++) for (var cell : ModelRituals.current("gensokyou:haniyasu_kiln", tier).cells().values()) {
            if (cell.offeringHits().isEmpty()) continue;
            mixed++; if (cell.slot() >= 0) realMixed++;
            for (var region : cell.offeringHits().entrySet()) for (var box : region.getValue()) {
                var middle = box.getCenter();
                assertEquals(region.getKey().intValue(), cell.slotAt(middle.x, middle.y, middle.z));
            }
            assertEquals(-1, cell.slotAt(-1, -1, -1), "outside all regions never guesses another tray");
            assertThrows(UnsupportedOperationException.class, () -> cell.offeringHits().clear());
        }
        assertTrue(mixed > 0 && realMixed > 0, "both proxy and real-pedestal shared cells are covered");
    }

    @Test void malformedMixedTrayBindingsFailClosed() {
        var original = ModelRitualRegistryTest.fixture("mixed", 3, 9);
        var cell = JsonParser.parseString("""
                {"offset":[4,0,0],"slot":-1,"boxes":[[0,0,0,64,64,64]],"offeringHits":[
                 {"slot":3,"boxes":[[0,0,0,24,64,64]]},{"slot":9,"boxes":[[40,0,0,64,64,64]]}]}
                """).getAsJsonObject();
        original.getAsJsonArray("cells").add(cell);
        var id = net.minecraft.resources.ResourceLocation.parse("framework_test:mixed");
        assertEquals(3, ModelRitualLayoutLoader.parse(id, original).cells().get(new BlockPos(4,0,0)).slotAt(.1,.5,.5));
        cell.getAsJsonArray("offeringHits").get(1).getAsJsonObject().addProperty("slot", 99);
        assertThrows(IllegalArgumentException.class, () -> ModelRitualLayoutLoader.parse(id, original));
        cell.getAsJsonArray("offeringHits").get(1).getAsJsonObject().addProperty("slot", 9);
        cell.getAsJsonArray("offeringHits").get(1).getAsJsonObject().add("boxes", JsonParser.parseString("[[8,0,0,64,64,64]]").getAsJsonArray());
        assertThrows(IllegalArgumentException.class, () -> ModelRitualLayoutLoader.parse(id, original));
    }

    @Test void binaryTrackLookupMatchesThePublishedLinearSamplerAtKeysAndBetweenKeys() {
        for (var layout : ModelRitualLayout.all()) for (var bone : layout.bones()) for (var track : bone.tracks().entrySet()) {
            var frames = track.getValue();
            for (double seconds : new double[]{-1, 0, .137, layout.period()/3, layout.period()/2, layout.period(), layout.period()+1}) {
                if (frames.isEmpty()) continue;
                var a = frames.getFirst(); var b = frames.getLast();
                for (int i=1;i<frames.size();i++) if (seconds<=frames.get(i).time()) {a=frames.get(i-1);b=frames.get(i);break;}
                double t = a.time()==b.time()?0:Math.clamp((seconds-a.time())/(b.time()-a.time()),0,1);
                assertArrayEquals(new double[]{a.x()+(b.x()-a.x())*t,a.y()+(b.y()-a.y())*t,a.z()+(b.z()-a.z())*t},
                        bone.sample(track.getKey(),seconds),1e-9,layout.id()+"/"+bone.name()+"/"+track.getKey());
            }
        }
    }
}
