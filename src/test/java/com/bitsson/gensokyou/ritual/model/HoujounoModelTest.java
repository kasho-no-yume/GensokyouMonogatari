package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.balance.BalanceNumbers;
import com.bitsson.gensokyou.ritual.RitualMatch;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class HoujounoModelTest {
    @ParameterizedTest @ValueSource(ints = {0, 1, 2})
    void deliveredTiersKeepIndependentRulesAndAllMotherSeedLocators(int tier) {
        var layout = ModelRituals.current("gensokyou:houjouno_teihou", tier);
        int count = 4 * (tier + 1);
        assertEquals("gensokyou:houjouno_teihou" + (tier == 0 ? "" : "_t" + tier), layout.id().toString());
        assertEquals("gensokyou:houjouno_teihou_circle", layout.pattern().toString());
        assertEquals(1, layout.version());
        assertEquals(count, layout.slots().size());
        assertEquals(IntStream.range(0, count).boxed().toList(), layout.slotOrder());
        assertEquals(count, new HashSet<>(layout.pedestalPositions(BlockPos.ZERO)).size());
        assertEquals("gensokyou:model_ritual_core", ModelRituals.registry().item(layout.id()).toString());
        var match = new RitualMatch(layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", 1);
        assertSame(layout, ModelRitualLayout.forMatch(match));
        var rules = ModelRituals.registry().rules(match);
        assertTrue(rules.toggleable());
        assertEquals(List.of(0, 1, 2), rules.tiers());
        assertTrue(rules.requirements().isEmpty());
        assertEquals(Set.of("idle"), layout.clipNames());
        assertEquals(tier == 2 ? 8 : 6, layout.period());
        assertEquals(-1, layout.cells().get(BlockPos.ZERO).slot());
        assertTrue(layout.bounds().maxY >= BalanceNumbers.FX_PILLAR_HEIGHT, "harvest burst fits the render envelope");
        for (int i = 0; i < count; i++) {
            var slot = layout.logicalSlotAt(i);
            assertEquals(i, slot.id());
            assertEquals(i, layout.cells().get(slot.cell()).slot());
            var locator = layout.bones().stream().filter(b -> b.name().equals("slot_" + slot.id())).findFirst().orElseThrow();
            assertFalse(locator.mesh(), "preview seeds must not replace real inventories");
            assertArrayEquals(new double[]{slot.x(), slot.y(), slot.z()}, new double[]{locator.x(), locator.y(), locator.z()});
            assertArrayEquals(locator.sample("position", 0), locator.sample("position", layout.period()), 1e-6);
            assertEquals(0, (locator.sample("rotation", layout.period())[1] - locator.sample("rotation", 0)[1]) % 360, 1e-6);
            var headroom = new AABB(slot.x() / 16 + .35, slot.y() / 16 + .4, slot.z() / 16 + .35,
                    slot.x() / 16 + .65, slot.y() / 16 + 2.4, slot.z() / 16 + .65);
            assertFalse(layout.cells().values().stream().anyMatch(c -> c.collisionShape().toAabbs().stream()
                    .map(b -> b.move(c.offset())).anyMatch(headroom::intersects)), "open top above slot " + i);
        }
        assertTrue(layout.bones().stream().allMatch(b -> b.name().matches("[a-z0-9_]+")));
        assertTrue(layout.cells().keySet().stream().allMatch(p -> p.getY() < 3), "high ornaments reserve air, not walls");
        assertTrue(layout.cells().values().stream().anyMatch(c -> !c.shape().toAabbs().equals(c.collisionShape().toAabbs())));
    }
}
