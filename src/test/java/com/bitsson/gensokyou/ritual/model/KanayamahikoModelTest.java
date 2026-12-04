package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualMatch;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class KanayamahikoModelTest {
    @ParameterizedTest @ValueSource(ints = {0, 1, 2})
    void forgeKeepsAuthoredTraysIndependentRulesAndStationaryLocators(int tier) {
        var layout = ModelRituals.current("gensokyou:kanayamahiko_forge", tier);
        int count = 8 << tier;
        assertEquals("gensokyou:kanayamahiko_circle", layout.pattern().toString());
        assertEquals(count, layout.slots().size());
        assertEquals(IntStream.range(0, count).boxed().toList(), layout.slotOrder());
        assertEquals(count, new HashSet<>(layout.pedestalPositions(BlockPos.ZERO)).size());
        assertEquals("gensokyou:model_ritual_core", ModelRituals.registry().item(layout.id()).toString());
        var match = new RitualMatch(layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", 1);
        var rules = ModelRituals.registry().rules(match);
        assertTrue(rules.toggleable());
        assertEquals(List.of(0, 1, 2), rules.tiers());
        assertTrue(rules.requirements().isEmpty());
        assertEquals(Set.of("idle"), layout.clipNames());
        assertEquals(tier == 2 ? 8 : 6, layout.period());
        assertEquals(-1, layout.cells().get(BlockPos.ZERO).slot());
        var animation = ModelRitualAnimation.sample(layout, "idle", 37);
        for (int i = 0; i < count; i++) {
            var slot = layout.logicalSlotAt(i);
            assertEquals(i, layout.cells().get(slot.cell()).slot());
            var locator = animation.locator(i);
            assertFalse(locator.mesh());
            assertArrayEquals(new double[]{slot.x(), slot.y(), slot.z()}, new double[]{locator.x(), locator.y(), locator.z()});
            assertArrayEquals(new double[]{0, 0, 0}, animation.position(locator));
            assertTrue(layout.bounds().contains(.5 + slot.x() / 16, slot.y() / 16, .5 + slot.z() / 16));
        }
        if (tier == 2) {
            assertEquals(16, layout.slots().stream().filter(s -> s.y() == 20.5).count());
            assertEquals(16, layout.slots().stream().filter(s -> s.y() == 54.5).count());
            assertTrue(layout.cells().values().stream().anyMatch(c -> c.offset().getY() == 2 && !c.collisionShape().isEmpty()), "upper deck has real collision");
        }
    }
}
