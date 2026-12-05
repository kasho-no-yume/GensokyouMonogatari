package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.balance.BalanceNumbers;
import com.bitsson.gensokyou.ritual.RitualMatch;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class SeiiModelTest {
    @ParameterizedTest @ValueSource(ints = {1, 3, 5})
    void nonContinuousTiersKeepAuthoredCatalystSlotsAndSessionRules(int tier) {
        var layout = ModelRituals.current("gensokyou:seii_circle", tier);
        int count = tier * 4;
        assertEquals("gensokyou:seii_circle" + (tier == 1 ? "" : "_t" + tier), layout.id().toString());
        assertEquals(IntStream.range(0, count).boxed().toList(), layout.slotOrder());
        assertEquals(count, new HashSet<>(layout.pedestalPositions(BlockPos.ZERO)).size());
        assertEquals("gensokyou:model_ritual_core", ModelRituals.registry().item(layout.id()).toString());
        var rules = ModelRituals.registry().rules(new RitualMatch(layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", 1));
        assertEquals(List.of(1, 3, 5), rules.tiers());
        assertFalse(rules.toggleable(), "start/cancel belong to the wash session's own GUI action");
        assertTrue(rules.requirements().isEmpty(), "catalysts belong to the existing recipe pools");
        assertEquals(Set.of("idle"), layout.clipNames());
        assertEquals(24, layout.period());
        int inner = tier == 1 ? 0 : tier == 3 ? 4 : 8;
        for (int i = 0; i < count; i++) {
            var slot = layout.logicalSlotAt(i);
            assertEquals(i < inner ? 1 : 0, slot.cell().getY(), "real inventory follows the body, not the floating item");
            assertEquals(i, layout.cells().get(slot.cell()).slot());
            assertEquals(i < inner ? 24.6 : 16.6, slot.y(), 1e-6);
            for (double tick : new double[]{0, 31, 120, 240, 479.5, 480}) {
                var animation = ModelRitualAnimation.sample(layout, "idle", tick);
                assertFalse(animation.locator(i).mesh());
                assertArrayEquals(new double[3], animation.position(animation.locator(i)), 1e-9);
            }
        }
        assertEquals(new BlockPos(tier == 5 ? 4 : 2, inner > 0 ? 1 : 0, 2), layout.logicalSlotAt(0).cell());
        assertEquals(-1, layout.cells().get(BlockPos.ZERO).slot());
        assertTrue(layout.cells().values().stream().filter(c -> c.offset().getY() >= 2).allMatch(c -> c.collisionShape().isEmpty()),
                "high rings and crystal decorations cannot become solid walls");
        if (tier == 5) assertTrue(layout.bounds().maxY >= BalanceNumbers.FX_SEII_PILLAR_HEIGHT + 1.5);
    }

    @Test void intermediateTiersAreNotInvented() {
        assertEquals(List.of(1, 3, 5), ModelRitualLayout.all().stream()
                .filter(l -> l.pattern().toString().equals("gensokyou:seii_circle"))
                .map(ModelRitualLayout::level).sorted().toList());
    }
}
