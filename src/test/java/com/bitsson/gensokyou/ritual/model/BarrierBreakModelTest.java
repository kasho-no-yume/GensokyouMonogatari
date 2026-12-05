package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.client.renderer.ModelRitualAnimations;
import com.bitsson.gensokyou.ritual.BarrierBreakState;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.RitualRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BarrierBreakModelTest {
    private static ModelRitualLayout layout() { return ModelRitualLayout.byId("gensokyou:barrier_break_circle"); }

    @Test void registersOnlyT2WithEightUnorderedSingleOfferingSeatsAndAllClips() {
        var layout = layout();
        assertEquals(2, layout.level());
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7), layout.slotOrder());
        assertEquals(8, layout.slots().size());
        assertEquals(Set.of("idle", "opening", "open_idle"), layout.clipNames());
        assertEquals(6, layout.clip("idle").period());
        assertEquals(10, layout.clip("opening").period());
        assertEquals(6, layout.clip("open_idle").period());
        var match = new RitualMatch(layout.pattern(), 2, BlockPos.ZERO, Map.of(), 2, "model", 1);
        var rules = ModelRituals.registry().rules(match);
        assertFalse(rules.toggleable());
        assertEquals(List.of(2), rules.tiers());
        assertTrue(rules.requirements().isEmpty(), "the behavior counts four of each item without slot binding");
        for (String clip : layout.clipNames()) for (int slot = 0; slot < 8; slot++)
            assertNotNull(ModelRitualAnimation.sample(layout, clip, 0).locator(slot));
    }

    @Test void leavesTheRealPortalShaftEmptyAndSupportsItsWalkingDeck() {
        var layout = layout();
        for (int y = 1; y < 8; y++) {
            var pos = new BlockPos(0, y, 0);
            assertFalse(layout.cells().containsKey(pos), "portal/standing cells have no proxy: " + pos);
            assertTrue(layout.clearance().contains(pos));
        }
        assertEquals(1, layout.cells().get(BlockPos.ZERO).collisionShape().max(Direction.Axis.Y));
        assertTrue(layout.bounds().maxY >= 40, "existing portal effects are included in render bounds");
    }

    @Test void openingRunsOnceAndOpenIdleStartsExactlyAtTheHandoff() {
        long start = (long) Integer.MAX_VALUE + 1000;
        var idle = state(false, false, -1);
        var opening = RitualRenderState.fromTag(state(true, true, start).toTag());
        var open = state(true, false, start);
        assertEquals("idle", ModelRitualAnimations.barrierClip(idle));
        assertEquals("opening", ModelRitualAnimations.barrierClip(opening));
        assertEquals("open_idle", ModelRitualAnimations.barrierClip(open));
        assertEquals(start, opening.barrierOpeningStartTick(), "long event clocks survive sync");
        assertEquals(0, ModelRitualAnimations.animationTicks(opening, start));
        assertEquals(80.5, ModelRitualAnimations.animationTicks(opening, start + 80.5));
        assertTrue(ModelRitualAnimations.animationTicks(opening, start + 500) < 200,
                "a delayed transition packet holds the final pose instead of wrapping the opening clip");
        assertEquals(0, ModelRitualAnimations.animationTicks(open, start + 200));
        assertEquals(37.5, ModelRitualAnimations.animationTicks(open, start + 237.5));
        assertEquals("open_idle", ModelRitualAnimations.barrierClip(state(true, false, -1)),
                "older saves and migrated unlocks do not invent an opening event");
    }

    @Test void exportedOpeningEndMatchesOpenIdleStartForEveryBoneAndOffering() {
        var layout = layout();
        for (var bone : layout.clip("opening").bones()) {
            var next = layout.clip("open_idle").bones().stream().filter(b -> b.name().equals(bone.name())).findFirst().orElseThrow();
            for (String channel : List.of("position", "rotation", "scale")) {
                var end = bone.sample(channel, 10); var begin = next.sample(channel, 0);
                if (channel.equals("rotation")) {
                    for (int axis = 0; axis < 3; axis++)
                        assertEquals(0, Math.IEEEremainder(end[axis] - begin[axis], 360), 1e-6, bone.name());
                } else assertArrayEquals(end, begin, 1e-6, bone.name() + "/" + channel);
            }
        }
    }

    @Test void reloadResumesTheEventWhileMissingOldStateStaysOpenWithoutReplay() {
        var state = new BarrierBreakState();
        state.begin(900);
        var saved = new CompoundTag(); state.save(saved);
        var loaded = new BarrierBreakState(); loaded.load(saved);
        assertTrue(loaded.opening(1099));
        assertFalse(loaded.opening(1100));
        loaded.load(new CompoundTag());
        assertTrue(loaded.isEmpty());
        assertFalse(loaded.opening(0));
    }

    private static RitualRenderState state(boolean latched, boolean opening, long start) {
        return new RitualRenderState(RitualRenderState.KIND_BARRIER_BREAK, latched, 2,
                opening ? 1 : 0, BarrierBreakState.OPENING_TICKS, 0, new long[0], 0, start);
    }
}
