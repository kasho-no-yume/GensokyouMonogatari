package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualBehaviors;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.RitualRenderState;
import com.bitsson.gensokyou.ritual.behavior.ReiyokuBehavior;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Reiyoku model tiers must keep the original player-in-bath charging contract. */
class ReiyokuModelTest {
    @Test
    void allFiveLayoutsPreserveTheBathAreaAndUseTheOriginalBehavior() {
        var registered = ModelRituals.registry().layouts(net.minecraft.resources.ResourceLocation.parse("gensokyou:reiyoku_circle"));
        assertEquals(5, registered.size());
        assertEquals(List.of(1, 2, 3, 4, 5), registered.stream().map(ModelRitualLayout::level).toList());

        for (int tier = 1; tier <= 5; tier++) {
            var id = "gensokyou:reiyoku_circle" + (tier == 1 ? "" : "_t" + tier);
            var layout = ModelRituals.current(id, tier);
            assertEquals(id, layout.id().toString());
            assertEquals("gensokyou:reiyoku_circle", layout.pattern().toString());
            assertEquals(1, layout.version());
            assertEquals("gensokyou:model_ritual_core", ModelRituals.registry().item(layout.id()).toString());
            assertTrue(layout.slots().isEmpty());
            assertTrue(layout.slotOrder().isEmpty());
            assertEquals(Set.of("idle"), layout.clipNames());
            assertEquals(tier <= 3 ? 6.0 : 8.0, layout.period());

            var visualWater = layout.bones().stream().filter(bone -> bone.name().equals("visual_water"))
                    .findFirst().orElseThrow();
            assertTrue(visualWater.mesh());
            assertFalse(layout.cells().keySet().stream().anyMatch(offset -> offset.getY() > 0
                    && Math.hypot(offset.getX(), offset.getZ()) <= 3.0),
                    "the bath interior must not be blocked by upper proxy cells in " + id);

            // The server behavior uses feet-block coordinates; every eligible r<=3 tile
            // needs a walkable collision top while the separately rendered water stays visual-only.
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
                if (x * x + z * z > 9) continue;
                var cell = layout.cells().get(new BlockPos(x, 0, z));
                assertNotNull(cell, id + " bath floor " + x + "," + z);
                assertTrue(cell.collisionShape().toAabbs().stream().anyMatch(box ->
                        box.minX <= 0.5 && box.maxX >= 0.5 && box.minZ <= 0.5 && box.maxZ >= 0.5
                                && box.maxY >= 0.125), id + " walkable bath floor " + x + "," + z);
            }

            var anchor = layout.cells().get(BlockPos.ZERO);
            assertNotNull(anchor);
            assertEquals(-1, anchor.slot());
            assertTrue(anchor.shape().toAabbs().stream().anyMatch(box -> box.maxY > 0.0),
                    "the central spring remains clickable");
            var match = new RitualMatch(layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", layout.version());
            assertSame(layout, ModelRitualLayout.forMatch(match));
            var rules = ModelRituals.registry().rules(match);
            assertTrue(rules.toggleable());
            assertEquals(List.of(1, 2, 3, 4, 5), rules.tiers());
            assertTrue(rules.requirements().isEmpty());
            assertInstanceOf(ReiyokuBehavior.class, RitualBehaviors.get(layout.pattern()).orElseThrow());
        }
    }

    @Test
    void bathBoundaryAndPlayerTierGateStayIndependentOfModelTier() {
        var core = BlockPos.ZERO;
        assertTrue(ReiyokuBehavior.insideBath(new BlockPos(3, 0, 0), core));
        assertTrue(ReiyokuBehavior.insideBath(new BlockPos(0, 2, 0), core));
        assertFalse(ReiyokuBehavior.insideBath(new BlockPos(3, 0, 1), core));
        assertFalse(ReiyokuBehavior.insideBath(new BlockPos(0, -1, 0), core));
        assertFalse(ReiyokuBehavior.insideBath(new BlockPos(0, 3, 0), core));
        for (int structureTier = 1; structureTier <= 5; structureTier++) {
            assertTrue(ReiyokuBehavior.tierAllowed(structureTier, structureTier));
            assertTrue(ReiyokuBehavior.tierAllowed(1, structureTier));
            if (structureTier < 5) assertFalse(ReiyokuBehavior.tierAllowed(structureTier + 1, structureTier));
        }
    }

    @Test
    void idleArchitectureClipDoesNotReplaceTheExistingEnabledRenderEffect() {
        var layout = ModelRituals.current("gensokyou:reiyoku_circle", 1);
        var enabled = new RitualRenderState(RitualRenderState.KIND_REIYOKU, true, 1, 0, 40,
                0, new long[0], 0, 0L);
        var animation = new ModelRitualAnimationSelector(ModelRituals.registry(), Map.of())
                .sample(layout, enabled, 40);
        assertEquals(Set.of("idle"), layout.clipNames());
        assertTrue(enabled.enabled());
        assertEquals(RitualRenderState.KIND_REIYOKU, enabled.kind());
        assertSame(layout.clip("idle"), animation.clip());
    }
}
