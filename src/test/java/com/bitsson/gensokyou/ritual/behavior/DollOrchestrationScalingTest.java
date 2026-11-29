package com.bitsson.gensokyou.ritual.behavior;

import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DollOrchestrationScalingTest {

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.ensureStarted();
    }

    @Test
    void capacityAndIntakeScaleFromTierThreeAndClampToPatternRange() {
        assertEquals(1_000_000L, DollOrchestrationScaling.capacity(3, 1_000_000L, 4));
        assertEquals(4_000_000L, DollOrchestrationScaling.capacity(4, 1_000_000L, 4));
        assertEquals(16_000_000L, DollOrchestrationScaling.capacity(5, 1_000_000L, 4));
        assertEquals(1_000_000L, DollOrchestrationScaling.capacity(2, 1_000_000L, 4));
        assertEquals(16_000_000L, DollOrchestrationScaling.capacity(6, 1_000_000L, 4));

        assertEquals(100_000L, DollOrchestrationScaling.inRatePerSecond(3, 100_000L, 4));
        assertEquals(400_000L, DollOrchestrationScaling.inRatePerSecond(4, 100_000L, 4));
        assertEquals(1_600_000L, DollOrchestrationScaling.inRatePerSecond(5, 100_000L, 4));
    }

    @Test
    void scalingSaturatesAndZeroIntakeRemainsDisabled() {
        assertEquals(Long.MAX_VALUE,
                DollOrchestrationScaling.capacity(5, Long.MAX_VALUE / 2L + 1L, 4));
        assertEquals(0L, DollOrchestrationScaling.inRatePerSecond(5, 0L, 4));
    }

    @Test
    void prototypeBaselinesMatchTheInitialTierThreeCurve() {
        assertEquals(1_000_000L, DollOrchestrationScaling.PROTOTYPE_BASE_CAPACITY);
        assertEquals(4L, DollOrchestrationScaling.PROTOTYPE_CAPACITY_MULTIPLIER);
        assertEquals(100_000L, DollOrchestrationScaling.PROTOTYPE_BASE_IN_RATE_PER_SECOND);
        assertEquals(4L, DollOrchestrationScaling.PROTOTYPE_IN_RATE_MULTIPLIER);
    }
}
