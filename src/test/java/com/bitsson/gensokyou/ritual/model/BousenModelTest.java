package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.client.renderer.ModelRitualAnimations;
import com.bitsson.gensokyou.ritual.BousenLanterns;
import com.bitsson.gensokyou.ritual.RitualBehaviors;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.RitualRenderState;
import com.bitsson.gensokyou.ritual.behavior.BousenBehavior;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BousenModelTest {
    @Test
    void allTiersRegisterAuthoredSeatsAndKeepCandleCellsOutsideTheModelStructure() {
        for (int tier = 1; tier <= 3; tier++) {
            var layout = ModelRituals.current("gensokyou:bousen_circle", tier);
            int count = 16 << (tier - 1);
            assertEquals("gensokyou:bousen_circle", layout.pattern().toString());
            assertEquals(tier == 1 ? "bousen_circle" : "bousen_circle_t" + tier, layout.id().getPath());
            assertEquals(count, layout.slots().size());
            assertEquals(java.util.stream.IntStream.range(0, count).boxed().toList(), layout.slotOrder());
            assertEquals(Set.of("idle", "active"), layout.clipNames());
            assertEquals(6.0, layout.clip("idle").period());
            assertEquals(4.0, layout.clip("active").period());
            assertEquals("gensokyou:model_ritual_core", ModelRituals.registry().item(layout.id()).toString());

            var candles = BousenLanterns.offsets(layout);
            assertEquals(count, candles.size());
            for (int i = 0; i < count; i++) {
                var slot = layout.logicalSlotAt(i);
                BlockPos candleCell = slot.cell().above();
                assertEquals(candleCell, candles.get(i), "server/client slot sequence must be authored order");
                assertFalse(layout.cells().containsKey(candleCell), "a model proxy must not occupy the candle cell");
                assertFalse(layout.clearance().contains(candleCell), "real candle cells must survive re-placement");
                assertEquals(i, layout.cells().get(slot.cell()).slot(), "the support cell owns its candle seat");
                for (String clip : List.of("idle", "active")) {
                    assertTrue(layout.clip(clip).bones().stream().anyMatch(b -> b.name().equals("slot_" + slot.id())),
                            clip + " must retain the slot locator");
                }
            }

            var match = new RitualMatch(layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", layout.version());
            assertSame(layout, ModelRitualLayout.forMatch(match));
            var rules = ModelRituals.registry().rules(match);
            assertTrue(rules.toggleable());
            assertEquals(List.of(1, 2, 3), rules.tiers());
            assertTrue(rules.requirements().isEmpty());
            assertInstanceOf(BousenBehavior.class, RitualBehaviors.get(layout.pattern()).orElseThrow());
            assertEquals(count, BousenBehavior.lanternCapacity(tier));
        }
    }

    @Test
    void emptySeatsRemainDarkAndStackedCandlesStillOccupyOneLitBit() {
        var fourCandles = Blocks.CANDLE.defaultBlockState()
                .setValue(CandleBlock.CANDLES, 4)
                .setValue(CandleBlock.LIT, true);
        assertTrue(BousenBehavior.isLit(fourCandles));
        assertEquals(0b01L, BousenBehavior.litMask(List.of(fourCandles, Blocks.AIR.defaultBlockState())));
        assertEquals(0L, BousenBehavior.litMask(List.of(Blocks.AIR.defaultBlockState())));

        for (int tier = 1; tier <= 3; tier++) {
            int total = BousenBehavior.lanternCapacity(tier);
            int half = BousenBehavior.halfThreshold(total);
            assertEquals(0, BousenBehavior.rate(tier, 1, total, BousenBehavior.DEFAULT_DECAY_EXPONENT, 100.0));
            assertEquals(0, BousenBehavior.rate(tier, half, total, BousenBehavior.DEFAULT_DECAY_EXPONENT, 100.0));
            assertTrue(BousenBehavior.rate(tier, half + 1, total, BousenBehavior.DEFAULT_DECAY_EXPONENT, 100.0) > 0);
        }
    }

    @Test
    void bousenActiveClipUsesTheSameMoreThanHalfProductionGate() {
        for (int tier = 1; tier <= 3; tier++) {
            int half = BousenBehavior.halfThreshold(BousenBehavior.lanternCapacity(tier));
            assertEquals("idle", ModelRitualAnimations.bousenClip(state(tier, true, half)));
            assertEquals("active", ModelRitualAnimations.bousenClip(state(tier, true, half + 1)));
            assertEquals("idle", ModelRitualAnimations.bousenClip(state(tier, false, half + 1)));
            assertEquals("idle", ModelRitualAnimations.bousenClip(new RitualRenderState(
                    RitualRenderState.KIND_RELAY, true, tier, 0, 0, 0, new long[0], 0, -1L)));
        }
    }

    @Test
    void legacyDecayCurveIsUnchanged() {
        assertEquals(100L, BousenBehavior.rate(1, 16, 16, 2.0, 100.0));
        assertEquals(23L, BousenBehavior.rate(1, 9, 16, 2.0, 100.0));
        assertEquals(0L, BousenBehavior.rate(1, 8, 16, 2.0, 100.0));
    }

    private static RitualRenderState state(int tier, boolean enabled, int lit) {
        long mask = lit == 64 ? -1L : (1L << lit) - 1L;
        return new RitualRenderState(RitualRenderState.KIND_BOUSEN, enabled, tier, 0, 0, 0,
                new long[0], 0, mask);
    }
}
