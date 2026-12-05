package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.client.renderer.WujinzangModelAnimation;
import com.bitsson.gensokyou.ritual.RitualMatch;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class WujinzangModelTest {
    private static ModelRitualLayout layout(int tier) {
        return ModelRitualLayout.byId("gensokyou:wujinzang_vault" + (tier == 0 ? "" : "_t" + tier));
    }

    @ParameterizedTest @ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void independentRulesKeepAllRealCrystalHostsAndAuthoredSlotOrder(int tier) {
        var layout = layout(tier); int count = 4 << tier;
        assertEquals(count, layout.slots().size());
        assertEquals(IntStream.range(0, count).boxed().toList(), layout.slotOrder());
        var rules = ModelRituals.registry().rules(new RitualMatch(layout.pattern(), tier,
                BlockPos.ZERO, Map.of(), tier, "model", 1));
        assertTrue(rules.toggleable());
        assertEquals(List.of(0, 1, 2, 3, 4, 5), rules.tiers());
        Set<BlockPos> hosts = new HashSet<>();
        for (var slot : layout.slots()) {
            assertTrue(hosts.add(slot.cell().above()));
            assertFalse(layout.cells().containsKey(slot.cell().above()), "crystal host cannot be an empty proxy");
            assertFalse(layout.cells().containsKey(slot.cell().above(2)), "crystal headroom");
            assertTrue(layout.clearance().contains(slot.cell().above()));
            assertTrue(layout.clearance().contains(slot.cell().above(2)));
            var offset = WujinzangCrystalAttachment.offset(slot);
            assertEquals(.5 + slot.x() / 16, slot.cell().getX() + .5 + offset.x, 1e-9);
            assertEquals(slot.y() / 16, slot.cell().getY() + 1 + .75 + offset.y, 1e-9);
            assertEquals(.5 + slot.z() / 16, slot.cell().getZ() + .5 + offset.z, 1e-9);
            assertTrue(layout.bounds().maxY >= slot.y() / 16 - .75 + 3.4);
        }
        assertTrue(layout.cells().values().stream().anyMatch(c -> !c.collisionShape().isEmpty()
                && (tier < 2 || c.offset().getY() >= 5)), "upper floors and stairs retain collision");
    }

    @ParameterizedTest @ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void fourAuthoredClipsJoinExactlyAndRetainEveryLocator(int tier) {
        var layout = layout(tier);
        assertEquals(Set.of("idle", "opening", "active", "closing"), layout.clipNames());
        assertEquals(6, layout.clip("idle").period());
        assertEquals(4, layout.clip("active").period());
        assertEquals(2.4, layout.clip("opening").period());
        assertEquals(2.4, layout.clip("closing").period());
        for (String clip : layout.clipNames()) for (var bone : layout.clip(clip).bones())
            assertEquals(bone.name().toLowerCase(Locale.ROOT), bone.name(), "bone meshes must use valid resource paths");
        for (String clip : layout.clipNames()) for (var slot : layout.slots()) {
            var animation = ModelRitualAnimation.sample(layout, clip, 23);
            assertFalse(animation.locator(slot.id()).mesh());
            assertArrayEquals(new double[]{0, 0, 0}, animation.position(animation.locator(slot.id())));
        }
        seam(layout.clip("idle"), 0, layout.clip("opening"), 0);
        seam(layout.clip("opening"), 2.4, layout.clip("active"), 0);
        seam(layout.clip("active"), 0, layout.clip("closing"), 0);
        seam(layout.clip("closing"), 2.4, layout.clip("idle"), 0);
        seam(layout.clip("idle"), 0, layout.clip("idle"), 6);
        seam(layout.clip("active"), 0, layout.clip("active"), 4);
    }

    private static void seam(ModelRitualLayout.Clip first, double a, ModelRitualLayout.Clip second, double b) {
        for (var bone : first.bones()) {
            var other = second.bones().stream().filter(n -> n.name().equals(bone.name())).findFirst().orElseThrow();
            for (String channel : List.of("position", "rotation", "scale")) {
                var before = bone.sample(channel, a); var after = other.sample(channel, b);
                for (int axis = 0; axis < 3; axis++) {
                    double delta = before[axis] - after[axis];
                    if (channel.equals("rotation")) delta = Math.IEEEremainder(delta, 360);
                    assertEquals(0, delta, 1e-5, bone.name() + "/" + channel);
                }
            }
        }
    }

    @ParameterizedTest @ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void startStopUseOneShotsAndAContinuousLocalClockEvenWhenToggledMidTransition(int tier) {
        var layout = layout(tier); var clock = new WujinzangModelAnimation();
        var idle = clock.sample(layout, false, 100);
        assertSame(layout.clip("idle"), idle.clip());
        var before = clock.sample(layout, false, 137);
        var opening = clock.sample(layout, true, 137);
        assertEquals("opening", clock.phase());
        seam(before.clip(), before.seconds(), opening.clip(), opening.seconds());
        assertEquals(.5, clock.sample(layout, false, 147).seconds(), 1e-9);
        assertEquals("opening", clock.phase(), "rapid stop queues the closing clip");
        clock.sample(layout, false, 185);
        assertEquals("closing", clock.phase());
        var idleAgain = clock.sample(layout, false, 233);
        assertEquals("idle", clock.phase()); assertEquals(0, idleAgain.seconds(), 1e-9);
        clock.sample(layout, true, 240);
        assertSame(layout.clip("active"), clock.sample(layout, true, 288).clip());
        assertEquals(.5, clock.sample(layout, true, 298).seconds(), 1e-9);
        var active = clock.sample(layout, true, 310);
        var closing = clock.sample(layout, false, 310);
        seam(active.clip(), active.seconds(), closing.clip(), 0);
        assertEquals("closing", clock.phase());
        clock.sample(layout, true, 320);
        assertEquals("closing", clock.phase());
        clock.sample(layout, true, 358);
        assertEquals("opening", clock.phase());
        var reloaded = new WujinzangModelAnimation();
        assertSame(layout.clip("active"), reloaded.sample(layout, true, 10000).clip(), "tracking an already running core does not replay opening");
        assertSame(layout.clip("idle"), reloaded.sample(layout, false, 10).clip(), "world clock reset drops stale transitions");
    }
}
