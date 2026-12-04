package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualMatch;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class SunakoModelTest {
    @ParameterizedTest @ValueSource(ints = {1, 2, 3})
    void batchBrewingUsesItsOwnRulesAndAuthoredBottleStands(int tier) {
        var layout = ModelRituals.current("gensokyou:sunako_apothecary", tier);
        int count = tier == 3 ? 8 : 4;
        assertEquals("gensokyou:sunako_apothecary" + (tier == 1 ? "" : "_t" + tier), layout.id().toString());
        assertEquals("gensokyou:sunako_circle", layout.pattern().toString());
        assertEquals(count, layout.slots().size());
        assertEquals(IntStream.range(0, count).boxed().toList(), layout.slotOrder());
        assertEquals(count, new HashSet<>(layout.pedestalPositions(BlockPos.ZERO)).size());
        assertEquals("gensokyou:model_ritual_core", ModelRituals.registry().item(layout.id()).toString());
        var match = new RitualMatch(layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", 1);
        var rules = ModelRituals.registry().rules(match);
        assertFalse(rules.toggleable(), "one click runs one batch, without a persistent enabled state");
        assertEquals(List.of(1, 2, 3), rules.tiers());
        assertTrue(rules.requirements().isEmpty());
        assertEquals(Set.of("idle"), layout.clipNames());
        assertEquals(tier == 1 ? 6 : 8, layout.period());
        assertEquals(-1, layout.cells().get(BlockPos.ZERO).slot());
        var animation = ModelRitualAnimation.sample(layout, "idle", 37);
        for (int i = 0; i < count; i++) {
            var slot = layout.logicalSlotAt(i);
            assertEquals(i, layout.cells().get(slot.cell()).slot());
            var locator = animation.locator(i);
            assertFalse(locator.mesh(), "preview bottles must not enter runtime meshes");
            assertArrayEquals(new double[]{slot.x(), slot.y(), slot.z()}, new double[]{locator.x(), locator.y(), locator.z()});
            assertArrayEquals(new double[]{0, 0, 0}, animation.position(locator));
            assertTrue(layout.bounds().contains(.5 + slot.x() / 16, slot.y() / 16, .5 + slot.z() / 16));
        }
        assertTrue(layout.bones(false).stream().anyMatch(b -> b.name().equals("lid_pivot") && b.mesh()), "authored lid animation survives export");
        if (tier > 1) assertTrue(layout.bones(false).stream().anyMatch(b -> b.name().equals("shishi_odoshi") && b.mesh()), "nested bamboo pivot survives export");
    }
}
