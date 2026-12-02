package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.client.renderer.ModelRitualAnimations;
import com.bitsson.gensokyou.ritual.RitualBehaviors;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.RitualRenderState;
import com.bitsson.gensokyou.ritual.behavior.BafangGuiyuanBehavior;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The model layouts reuse Bafang's existing managed Spirit-Core bank behavior. */
class BafangGuiyuanModelTest {
    @Test
    void activeClipFollowsTheExistingEnabledState() {
        var enabled = new RitualRenderState(RitualRenderState.KIND_BAFANG, true, 2, 0, 0, 0,
                new long[0], 0, 0L);
        var disabled = new RitualRenderState(RitualRenderState.KIND_BAFANG, false, 2, 0, 0, 0,
                new long[0], 0, 0L);
        var otherRitual = new RitualRenderState(RitualRenderState.KIND_RELAY, true, 2, 0, 0, 0,
                new long[0], 0, 0L);

        assertEquals("active", ModelRitualAnimations.bafangClip(enabled));
        assertEquals("idle", ModelRitualAnimations.bafangClip(disabled));
        assertEquals("idle", ModelRitualAnimations.bafangClip(otherRitual));
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4, 5})
    void eachTierPreservesAuthoredSlotsAndUsesBothRuntimeClips(int tier) {
        var layout = ModelRituals.current("gensokyou:bafang_guiyuan", tier);
        int slotCount = switch (tier) {
            case 2 -> 4;
            case 3 -> 8;
            case 4 -> 16;
            default -> 24;
        };

        assertEquals("gensokyou:bafang_guiyuan_circle", layout.pattern().toString());
        assertEquals("bafang_guiyuan_t" + tier, layout.id().getPath());
        assertEquals(1, layout.version());
        assertEquals(slotCount, layout.slots().size());
        assertEquals(java.util.stream.IntStream.range(0, slotCount).boxed().toList(), layout.slotOrder());
        assertEquals("gensokyou:model_ritual_core", ModelRituals.registry().item(layout.id()).toString());
        assertEquals(Set.of("idle", "active"), layout.clipNames());
        assertEquals(6.0, layout.clip("idle").period());
        assertEquals(2.0, layout.clip("active").period());
        for (String clipName : List.of("idle", "active")) {
            var bones = layout.clip(clipName).bones().stream().map(ModelRitualLayout.Bone::name).collect(java.util.stream.Collectors.toSet());
            for (int slot = 0; slot < slotCount; slot++) {
                assertTrue(bones.contains("slot_" + slot), clipName + " must retain the slot_" + slot + " locator");
            }
        }

        var match = new RitualMatch(layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", 1);
        assertSame(layout, ModelRitualLayout.forMatch(match));
        var rules = ModelRituals.registry().rules(match);
        assertTrue(rules.toggleable());
        assertEquals(List.of(2, 3, 4, 5), rules.tiers());
        assertTrue(rules.requirements().isEmpty());
        assertInstanceOf(BafangGuiyuanBehavior.class, RitualBehaviors.get(layout.pattern()).orElseThrow());
    }
}
