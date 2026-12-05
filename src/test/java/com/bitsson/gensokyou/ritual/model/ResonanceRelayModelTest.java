package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.RitualBehaviors;
import com.bitsson.gensokyou.ritual.RitualRenderState;
import com.bitsson.gensokyou.client.renderer.ModelRitualAnimations;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The model presentation is independent of the existing wireless-routing behavior. */
class ResonanceRelayModelTest {
    @Test
    void activeClipFollowsTheExistingEnabledState() {
        var enabled = new RitualRenderState(RitualRenderState.KIND_RELAY, true, 2, 0, 20, 1,
                new long[0], 0, 0L);
        var disabled = new RitualRenderState(RitualRenderState.KIND_RELAY, false, 2, 0, 20, 1,
                new long[0], 0, 0L);

        assertEquals("active", ModelRitualAnimations.relayClip(enabled));
        assertEquals("idle", ModelRitualAnimations.relayClip(disabled));
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4, 5})
    void eachSupportedTierUsesTheSharedZeroSlotCoreAndBothClips(int tier) {
        var layout = ModelRituals.current("gensokyou:resonance_relay", tier);

        assertEquals("gensokyou:resonance_relay", layout.pattern().toString());
        assertEquals("resonance_relay_t" + tier, layout.id().getPath());
        assertEquals(1, layout.version());
        assertTrue(layout.slots().isEmpty());
        assertTrue(layout.slotOrder().isEmpty());
        assertEquals("gensokyou:model_ritual_core", ModelRituals.registry().item(layout.id()).toString());
        assertEquals(Set.of("idle", "active"), layout.clipNames());
        double minimumHeight = switch (tier) {
            case 2 -> 18.0;
            case 3 -> 30.0;
            case 4 -> 45.0;
            default -> 60.0;
        };
        assertTrue(layout.bounds().maxY > minimumHeight, "render bounds cover the authored tower height");

        var match = new RitualMatch(layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", 1);
        assertSame(layout, ModelRitualLayout.forMatch(match));
        var rules = ModelRituals.registry().rules(match);
        assertTrue(rules.toggleable());
        assertEquals(List.of(2, 3, 4, 5), rules.tiers());
        assertTrue(rules.requirements().isEmpty());
        var behavior = RitualBehaviors.get(layout.pattern()).orElseThrow();
        assertFalse(behavior.usesCoreSocket());
        assertEquals(0L, behavior.capacity(tier, null));

        var activeCrystal = layout.clip("active").bones().stream()
                .filter(bone -> bone.name().equals("t" + tier + "_crown_crystal"))
                .findFirst().orElseThrow();
        assertTrue(activeCrystal.mesh());
        assertTrue(activeCrystal.tracks().containsKey("position"));
        assertTrue(activeCrystal.tracks().containsKey("rotation"));

        for (String clipName : List.of("idle", "active")) {
            var astrolabe = layout.clip(clipName).bones().stream()
                    .filter(bone -> bone.name().equals("t" + tier + "_core_astrolabe"))
                    .findFirst().orElseThrow();
            assertTrue(astrolabe.mesh());
            var rotation = astrolabe.tracks().get("rotation");
            assertNotNull(rotation);
            double expectedTurns = clipName.equals("idle") ? 360.0 : 1080.0;
            assertEquals(expectedTurns, Math.abs(rotation.get(rotation.size() - 1).y()), 1e-6);
        }

        if (tier >= 3) assertFourRampLandingsAreWalkable(layout, tier);
    }

    private static void assertFourRampLandingsAreWalkable(ModelRitualLayout layout, int tier) {
        double outerRadius = switch (tier) { case 3 -> 68.0; case 4 -> 92.0; default -> 120.0; };
        int steps = tier - 1;
        double rampLength = switch (tier) { case 3 -> 32.0; case 4 -> 40.0; default -> 48.0; };
        double roomEdge = outerRadius * (1.0 - 0.13 * (steps - 1)) * 0.94;
        double rampInnerEdge = outerRadius - rampLength * 0.16;
        int platformY = (int) (switch (tier) { case 3 -> 40; case 4 -> 54; default -> 68; } / 16.0);

        for (int coordinate : cellCoordinates(roomEdge - 1.5, rampInnerEdge + 1.5)) {
            for (var offset : List.of(
                    new BlockPos(0, platformY, coordinate), new BlockPos(0, platformY, -coordinate),
                    new BlockPos(coordinate, platformY, 0), new BlockPos(-coordinate, platformY, 0))) {
                var cell = layout.cells().get(offset);
                assertNotNull(cell, "a ramp landing must occupy each approach cell at " + offset);
                assertFalse(cell.collisionShape().isEmpty(), "each ramp landing must have collision at " + offset);
            }
        }
    }

    private static List<Integer> cellCoordinates(double start, double end) {
        int first = (int) Math.floor((start + 8.0) / 16.0);
        int last = (int) Math.floor((end + 8.0) / 16.0);
        return java.util.stream.IntStream.rangeClosed(first, last).boxed().toList();
    }
}
