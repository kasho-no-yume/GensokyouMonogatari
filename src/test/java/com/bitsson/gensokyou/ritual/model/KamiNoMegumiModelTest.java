package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualMatch;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class KamiNoMegumiModelTest {
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5})
    void registeredTiersKeepRealOfferingLocatorsAndTheOpenPlayerShaft(int tier) {
        var layout = ModelRituals.current("gensokyou:kami_no_megumi", tier);
        int count = tier * 4;
        assertEquals("gensokyou:kami_no_megumi" + (tier == 1 ? "" : "_t" + tier),
                layout.id().toString());
        assertEquals(IntStream.range(0, count).boxed().toList(), layout.slotOrder());
        assertEquals(count, new HashSet<>(layout.pedestalPositions(BlockPos.ZERO)).size());
        assertEquals("gensokyou:model_ritual_core", ModelRituals.registry().item(layout.id()).toString());
        assertEquals(List.of(1, 2, 3, 4, 5), ModelRituals.registry().rules(new RitualMatch(
                layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", 1)).tiers());
        assertFalse(ModelRituals.registry().rules(new RitualMatch(
                layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", 1)).toggleable());
        assertEquals(6D, layout.clip("idle").period());
        assertEquals(5D, layout.clip("blessing").period());
        assertEquals(count, layout.clip("idle").bones().stream()
                .filter(bone -> bone.name().startsWith("slot_")).count());
        assertEquals(count, layout.clip("blessing").bones().stream()
                .filter(bone -> bone.name().startsWith("slot_")).count());
        var sigil = layout.clip("blessing").bones().stream()
                .filter(bone -> bone.name().equals("blessing_sigil_0")).findFirst().orElseThrow();
        assertTrue(sigil.mesh());
        assertTrue(sigil.tracks().containsKey("position"));
        assertTrue(sigil.tracks().containsKey("scale"));

        for (int y = 1; y <= 8; y++) {
            var center = new BlockPos(0, y, 0);
            assertFalse(layout.cells().containsKey(center), "player shaft is not occupied at " + center);
            assertTrue(layout.clearance().contains(center), "player shaft is reserved at " + center);
        }
    }
}
