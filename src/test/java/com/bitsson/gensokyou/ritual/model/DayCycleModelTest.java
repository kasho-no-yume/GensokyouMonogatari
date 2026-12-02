package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualMatch;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import java.util.*;
import java.util.stream.*;

import static org.junit.jupiter.api.Assertions.*;

class DayCycleModelTest {
    static Stream<Arguments> tiers() {
        return Stream.of("nichirin_circle", "tsukikage_circle")
                .flatMap(f -> IntStream.rangeClosed(0, 1).mapToObj(t -> Arguments.of(f, t)));
    }

    @ParameterizedTest @MethodSource("tiers")
    void exactIdentityRulesSlotsAndIdle(String family, int tier) {
        var layout = ModelRituals.current("gensokyou:" + family, tier);
        assertEquals("gensokyou:" + family + (tier == 0 ? "" : "_t1"), layout.id().toString());
        assertEquals("gensokyou:" + family, layout.pattern().toString());
        assertEquals(1, layout.version());
        assertEquals("gensokyou:model_ritual_core", ModelRituals.registry().item(layout.id()).toString());
        var match = new RitualMatch(layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", 1);
        assertSame(layout, ModelRitualLayout.forMatch(match));
        var rules = ModelRituals.registry().rules(match);
        assertTrue(rules.toggleable(), "serverTick production must be startable without legacy templates");
        assertTrue(rules.requirements().isEmpty());
        assertEquals(List.of(0, 1), rules.tiers());
        int count = tier == 0 ? 0 : 4;
        assertEquals(count, layout.slots().size());
        assertEquals(IntStream.range(0, count).boxed().toList(), layout.slotOrder());
        assertEquals(count, new HashSet<>(layout.pedestalPositions(BlockPos.ZERO)).size());
        assertEquals(Set.of("idle"), layout.clipNames());
        assertEquals(tier == 0 ? 10 : 12, layout.period());
        assertEquals(-1, layout.cells().get(BlockPos.ZERO).slot());
        assertTrue(layout.bones().stream().noneMatch(b -> b.name().startsWith("preview_item_")));
        if (count > 0) assertTrue(layout.cells().values().stream().anyMatch(c -> !c.shape().toAabbs().equals(c.collisionShape().toAabbs())),
                "offering click space must not become walking collision");
        assertTrue(layout.cells().keySet().stream().allMatch(p -> p.getY() < 3), "sky decoration has clearance, not proxies");
        if (family.equals("nichirin_circle") && tier == 0) {
            for (int x = -1; x <= 1; x++) {
                var arc = new BlockPos(x, 2, -1);
                assertFalse(layout.cells().containsKey(arc), "upper catch arcs must not allocate collision proxies");
                assertTrue(layout.clearance().contains(arc), "visual catch arcs still reserve assembly clearance");
            }
        }
        for (int i = 0; i < count; i++) {
            var slot = layout.logicalSlotAt(i);
            assertEquals(i, slot.id());
            assertEquals(i, layout.cells().get(slot.cell()).slot());
            var locator = layout.bones().stream().filter(b -> b.name().equals("slot_" + slot.id())).findFirst().orElseThrow();
            assertFalse(locator.mesh());
            assertArrayEquals(new double[]{slot.x(), slot.y(), slot.z()}, new double[]{locator.x(), locator.y(), locator.z()});
            assertArrayEquals(locator.sample("position", 0), locator.sample("position", layout.period()), 1e-6);
            assertEquals(241, locator.tracks().get("position").size());
            double horizontal = family.equals("nichirin_circle") ? 34 : 33;
            assertEquals(i % 2 == 0 ? -horizontal : horizontal, slot.x());
            assertEquals(i < 2 ? -horizontal : horizontal, slot.z());
            assertEquals(family.equals("nichirin_circle") ? 28 : 24, slot.y());
        }
    }
}
