package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualMatch;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ShikenModelTest {
    @ParameterizedTest @ValueSource(ints = {1, 2, 3})
    void forgingRetainsFourAuthoredDesksAndIndependentBatchRules(int tier) {
        var layout = ModelRituals.current("gensokyou:shiken_circle", tier);
        assertEquals("gensokyou:shiken_circle" + (tier == 1 ? "" : "_t" + tier), layout.id().toString());
        assertEquals("gensokyou:shiken_circle", layout.pattern().toString());
        assertEquals(List.of(0, 1, 2, 3), layout.slotOrder());
        assertEquals(4, new HashSet<>(layout.pedestalPositions(BlockPos.ZERO)).size());
        assertEquals("gensokyou:model_ritual_core", ModelRituals.registry().item(layout.id()).toString());
        var rules = ModelRituals.registry().rules(new RitualMatch(layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", 1));
        assertFalse(rules.toggleable());
        assertEquals(List.of(1, 2, 3), rules.tiers());
        assertTrue(rules.requirements().isEmpty());
        assertEquals(Set.of("idle"), layout.clipNames());
        assertEquals(8, layout.period());
        assertEquals(-1, layout.cells().get(BlockPos.ZERO).slot());
        for (int tick : new int[]{0, 37, 80, 159, 160}) {
            var animation = ModelRitualAnimation.sample(layout, "idle", tick);
            for (int id : layout.slotOrder()) {
                var slot = layout.slot(id);
                assertEquals(id, layout.cells().get(slot.cell()).slot());
                var locator = animation.locator(id);
                assertFalse(locator.mesh(), "preview books must not become runtime offerings");
                var translation = animation.position(locator);
                assertTrue(layout.bounds().contains(.5 + (slot.x() + translation[0]) / 16,
                        (slot.y() + translation[1]) / 16, .5 + (slot.z() + translation[2]) / 16));
            }
        }
        if (tier == 3) assertTrue(layout.bones().stream().anyMatch(b -> b.name().equals("grand_wisdom_seal") && b.mesh()));
    }
}
