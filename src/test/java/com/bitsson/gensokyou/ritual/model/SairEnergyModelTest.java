package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualMatch;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SairEnergyModelTest {
    @Test void passiveZeroSlotSourceHasIndependentRulesAndAnimatedClearance() {
        var layout = ModelRitualLayout.byId("gensokyou:sair_energy");
        assertNotNull(layout);
        var match = new RitualMatch(layout.pattern(), 0, BlockPos.ZERO, Map.of(), 0, "model", 1);
        assertEquals("gensokyou:sair_energy_circle", layout.pattern().toString());
        assertSame(layout, ModelRitualLayout.forMatch(match));
        var rules = ModelRituals.registry().rules(match);
        assertFalse(rules.toggleable(), "the infinite source runs through serverPassiveTick");
        assertEquals(List.of(0), rules.tiers());
        assertTrue(rules.requirements().isEmpty());
        assertTrue(layout.slots().isEmpty());
        assertTrue(layout.slotOrder().isEmpty());
        assertTrue(layout.pedestalPositions(BlockPos.ZERO).isEmpty());
        assertTrue(layout.cells().values().stream().allMatch(c -> c.slot() == -1));
        assertEquals(Set.of("idle"), layout.clipNames());
        var crystal = layout.bones().stream().filter(b -> b.name().equals("energy_core")).findFirst().orElseThrow();
        assertTrue(crystal.mesh());
        assertArrayEquals(crystal.sample("position", 0), crystal.sample("position", layout.period()), 1e-9);
        assertEquals(1.5, crystal.sample("position", 1.5)[1], 1e-9);
        assertEquals(-1.5, crystal.sample("position", 4.5)[1], 1e-9);
        var upperCrystal = new BlockPos(0, 2, 0);
        assertTrue(layout.clearance().contains(upperCrystal));
        assertFalse(layout.cells().containsKey(upperCrystal), "the floating crystal reserves space without a solid proxy");
        assertNull(getClass().getResource("/data/gensokyou/recipe/sair_energy.json"), "creative source has no survival recipe");
    }
}
