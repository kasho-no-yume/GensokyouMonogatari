package com.bitsson.gensokyou.ritual.behavior;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.ritual.RitualBehaviors;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.doll.DollWorkshopState;
import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DollOrchestrationBehaviorTest {

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.ensureStarted();
    }

    @Test
    void dedicatedBehaviorIsRegisteredAndUsesTheFrameworkLifecycle() {
        var behavior = RitualBehaviors.get(RitualBehaviors.DOLL_ORCHESTRATION).orElseThrow();
        RitualMatch match = new RitualMatch(RitualBehaviors.DOLL_ORCHESTRATION, 3,
                BlockPos.ZERO, Map.of(), 3, "model", 1);

        assertInstanceOf(DollOrchestrationBehavior.class, behavior);
        assertInstanceOf(DollWorkshopState.class, behavior.newState());
        assertEquals(1_000_000L, behavior.capacity(match.level(), null));
        assertEquals(100_000L, behavior.spiritInRatePerSecond(null, BlockPos.ZERO, match, null));
        assertTrue(behavior.refillsCacheFromSocket());
        assertFalse(behavior.handlesStartViaUiAction());
    }
}
