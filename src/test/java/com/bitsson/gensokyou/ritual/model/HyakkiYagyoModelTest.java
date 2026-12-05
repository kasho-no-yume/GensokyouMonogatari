package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.behavior.HyakkiYagyoBehavior;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class HyakkiYagyoModelTest {
    private static ModelRitualLayout layout(int tier) {
        return ModelRitualLayout.byId("gensokyou:hyakki_yagyo" + (tier == 1 ? "" : "_t" + tier));
    }

    @ParameterizedTest @ValueSource(ints = {1, 2, 3})
    void registersIndependentSummonRulesAndAllAuthoredOfferingSeats(int tier) {
        var layout = layout(tier);
        int count = tier == 1 ? 4 : 8;
        assertEquals(tier, layout.level());
        assertEquals("gensokyou:hyakki_yagyo_circle", layout.pattern().toString());
        assertEquals(IntStream.range(0, count).boxed().toList(), layout.slotOrder());
        assertEquals(count, layout.slots().size());
        assertEquals(count, layout.pedestalPositions(BlockPos.ZERO).stream().distinct().count());
        var match = new RitualMatch(layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", 1);
        var rules = ModelRituals.registry().rules(match);
        assertFalse(rules.toggleable(), "only the summon/cancel action may consume offerings");
        assertEquals(List.of(1, 2, 3), rules.tiers());
        assertTrue(rules.requirements().isEmpty(), "activation recipes supply the unordered offerings");
        assertTrue(new HyakkiYagyoBehavior().handlesStartViaUiAction());
        assertFalse(new HyakkiYagyoBehavior().redstoneTriggersUiAction());
    }

    @ParameterizedTest @ValueSource(ints = {1, 2, 3})
    void keepsIdleLocatorsAndLoopSeamsWithoutPreviewOfferings(int tier) {
        var layout = layout(tier);
        assertEquals(Set.of("idle"), layout.clipNames());
        assertEquals(6, layout.clip("idle").period());
        for (var bone : layout.clip("idle").bones()) {
            assertFalse(bone.name().startsWith("preview_item_"));
            for (String channel : List.of("position", "rotation", "scale"))
                assertArrayEquals(bone.sample(channel, 0), bone.sample(channel, 6), 1e-6, bone.name());
        }
        for (int slot = 0; slot < layout.slots().size(); slot++) {
            assertNotNull(ModelRitualAnimation.sample(layout, "idle", 37.5).locator(slot));
            assertFalse(layout.logicalSlotAt(slot).cell().equals(BlockPos.ZERO));
        }
    }

    @ParameterizedTest @ValueSource(ints = {1, 2, 3})
    void leavesTheActualBossSpawnAndBeamShaftFreeOfProxies(int tier) {
        var layout = layout(tier);
        for (int y = 1; y <= 24; y++) {
            var cell = new BlockPos(0, y, 0);
            assertFalse(layout.cells().containsKey(cell), "clearY must find air immediately: " + cell);
            assertTrue(layout.clearance().contains(cell));
        }
        assertTrue(layout.bounds().minX <= -24 && layout.bounds().maxX >= 25);
        assertTrue(layout.bounds().maxY >= 40);
        assertTrue(layout.cells().values().stream().anyMatch(cell -> !cell.collisionShape().isEmpty()),
                "the altar still has real walkable collision");
    }
}
