package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualMatch;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class TsukumogamiModelTest {
    @ParameterizedTest @ValueSource(ints = {0, 1, 2})
    void deliveredTiersKeepBusinessIdentitySlotsAndAnimatedLocators(int tier) {
        var layout = ModelRituals.current("gensokyou:tsukumogami_mound", tier);
        int count = 4 * (tier + 1);
        assertEquals("gensokyou:tsukumogami_mound" + (tier == 0 ? "" : "_t" + tier), layout.id().toString());
        assertEquals("gensokyou:tsukumogami_no_tsuka", layout.pattern().toString());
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
        for (int i = 0; i < count; i++) {
            var slot = layout.logicalSlotAt(i);
            assertEquals(i, slot.id());
            assertEquals(i, layout.cells().get(slot.cell()).slot());
            var locator = layout.bones().stream().filter(b -> b.name().equals("slot_" + slot.id())).findFirst().orElseThrow();
            assertFalse(locator.mesh());
            assertArrayEquals(new double[]{slot.x(), slot.y(), slot.z()}, new double[]{locator.x(), locator.y(), locator.z()});
            assertArrayEquals(locator.sample("position", 0), locator.sample("position", layout.period()), 1e-6);
            assertEquals(0, (locator.sample("rotation", layout.period())[1] - locator.sample("rotation", 0)[1]) % 360, 1e-6);
        }
        var smoke = layout.bones().stream().filter(b -> b.name().equals("burn_origin")).findFirst().orElseThrow();
        assertFalse(smoke.mesh());
        assertEquals(new double[]{21.5, 30.5, 44.5}[tier], smoke.y());
        assertEquals(0, smoke.x()); assertEquals(0, smoke.z());
        assertTrue(layout.bounds().maxY >= smoke.y() / 16 + 2.4 + .5 * 1.3 * (1 + .25 * tier));
        assertTrue(layout.bones().stream().allMatch(b -> b.name().matches("[a-z0-9_]+")), "bone mesh IDs must be valid resource paths");
        assertTrue(layout.bones().stream().noneMatch(b -> b.name().startsWith("preview_item_")));
        assertTrue(layout.cells().keySet().stream().allMatch(p -> p.getY() < 3), "high decoration reserves air without proxy entities");
        assertTrue(layout.cells().values().stream().anyMatch(c -> !c.shape().toAabbs().equals(c.collisionShape().toAabbs())));
    }
}
