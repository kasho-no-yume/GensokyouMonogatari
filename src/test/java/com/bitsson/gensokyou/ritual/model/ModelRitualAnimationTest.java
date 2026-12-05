package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.client.renderer.ModelRitualAnimations;
import com.bitsson.gensokyou.ritual.RitualRenderState;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.*;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;

class ModelRitualAnimationTest {
    static Stream<ModelRitualLayout> layouts() { return ModelRituals.registry().all().stream(); }

    @Test void flameBindingKeepsOriginalWireInterpretationAcrossStartStopAndBurnTransitions() {
        for (int kind : List.of(RitualRenderState.KIND_NONE, RitualRenderState.KIND_KAGUTSUICHI, RitualRenderState.KIND_KANAYAMAHIKO))
            for (boolean enabled : List.of(false, true)) for (long mask : new long[]{0, 1, 2, 3, -1}) {
                var state = new RitualRenderState(kind, enabled, 0, 0, 1, 20, new long[0], 0, mask);
                String expected = enabled && kind == RitualRenderState.KIND_KAGUTSUICHI && (mask & 1L) != 0 ? "burning" : "idle";
                assertEquals(expected, ModelRitualAnimations.flameClip(state));
                assertEquals(expected, ModelRitualAnimations.flameClip(RitualRenderState.fromTag(state.toTag())));
            }
    }

    @Test void kamiNoMegumiBlessingPlaysOnceFromTheSynchronizedPerformStart() {
        var performing = new RitualRenderState(RitualRenderState.KIND_KAMI_NO_MEGUMI,
                true, 5, 12345, 100, 0, new long[0], 0, 0L);
        var idle = new RitualRenderState(RitualRenderState.KIND_KAMI_NO_MEGUMI,
                false, 5, 12345, 100, 0, new long[0], 0, 0L);
        assertEquals("blessing", ModelRitualAnimations.graceClip(performing));
        assertEquals("idle", ModelRitualAnimations.graceClip(idle));
        assertEquals("idle", ModelRitualAnimations.graceClip(RitualRenderState.EMPTY));
        assertEquals(0D, ModelRitualAnimations.animationTicks(performing, 12345D));
        assertEquals(50.5D, ModelRitualAnimations.animationTicks(performing, 12395.5D));
        assertEquals(99.9999D, ModelRitualAnimations.animationTicks(performing, 13000D), 1e-9);
        assertEquals(13000D, ModelRitualAnimations.animationTicks(idle, 13000D));
        assertEquals(performing,
                RitualRenderState.fromTag(performing.toTag()), "performance start survives the render-state packet");
    }

    @ParameterizedTest @MethodSource("layouts")
    void sharedClockKeepsEveryBoneAndNoMeshLocatorEquivalentAtCycleBoundaries(ModelRitualLayout layout) {
        for (String name : List.of("idle", "burning")) {
            boolean burning = name.equals("burning");
            double period = layout.period(burning);
            for (double tick : new double[]{0, .25, period * 10, period * 20 - .001, period * 20, period * 40 + .25}) {
                var sample = ModelRitualAnimation.sample(layout, name, tick);
                double originalSeconds = (tick / 20) % period;
                assertEquals(originalSeconds, sample.seconds());
                for (var bone : layout.bones(burning)) {
                    assertArrayEquals(bone.sample("position", originalSeconds), sample.position(bone));
                    assertArrayEquals(bone.sample("rotation", originalSeconds), sample.rotation(bone));
                    assertArrayEquals(bone.sample("scale", originalSeconds), sample.scale(bone));
                }
                for (var slot : layout.slots()) {
                    var locator = sample.locator(slot.id());
                    float originalYaw = locator.tracks().containsKey("rotation") ? (float) locator.sample("rotation", originalSeconds)[1]
                            : (float) (360 * originalSeconds / period);
                    assertEquals(originalYaw, sample.offeringYaw(locator));
                }
            }
        }
        assertSame(layout.clip("idle"), ModelRitualAnimations.preview(layout, 71).clip(), "preview always uses idle, never invented runtime state");
    }

    @Test void isolatedThirdDefinitionSelectsCustomClipAndRejectsInvalidBindingsWithoutGlobalMutation() {
        var id = ResourceLocation.parse("framework_test:third");
        var raw = ModelRitualRegistryTest.fixture("third", 21, 3, 9, 45, 12, 8);
        var definition = new ModelRitualDefinition(id, ResourceLocation.parse("framework_test:third_business"),
                new ModelRitualDefinition.Roles(id, ResourceLocation.parse("framework_test:third_part"), ResourceLocation.parse("framework_test:third_tray"), ResourceLocation.parse("framework_test:third_pedestal")),
                List.of(new ModelRitualDefinition.LayoutRef(id, ResourceLocation.parse("framework_test:third_fresh_core"))), "animation test");
        var registry = new ModelRitualRegistry(resource -> ModelRitualLayoutLoader.parse(resource, raw)).register(definition).freeze();
        var layout = registry.byId(id);
        var selector = new ModelRitualAnimationSelector(registry, Map.of(id, s -> s.enabled() ? "pulse" : "idle"));
        var enabled = new RitualRenderState(0, true, 0, 0, 0, 20, new long[0], 0, 0);
        var sample = selector.sample(layout, enabled, 20);
        assertSame(layout.clip("pulse"), sample.clip());
        assertFalse(sample.locator(21).mesh());
        assertArrayEquals(new double[]{0, 1, 0}, sample.position(sample.locator(21)));
        assertSame(layout.clip("idle"), selector.sample(layout, RitualRenderState.EMPTY, 20).clip());
        assertThrows(IllegalArgumentException.class, () -> new ModelRitualAnimationSelector(registry, Map.of(ResourceLocation.parse("missing:definition"), s -> "idle")));
        var invalid = new ModelRitualAnimationSelector(registry, Map.of(id, s -> "missing"));
        assertThrows(IllegalArgumentException.class, () -> invalid.sample(layout, enabled, 0));
        assertThrows(IllegalArgumentException.class, () -> selector.sample(ModelRitualLayout.chinkon(1), enabled, 0));
        assertThrows(IllegalArgumentException.class, () -> ModelRitualAnimation.sample(layout, "pulse", Double.NaN));
        assertNull(ModelRituals.registry().byId(id));
    }
}
