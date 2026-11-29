package com.bitsson.gensokyou.ritual.behavior;

import com.bitsson.gensokyou.ritual.SpiritPowerAccess;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KanayamahikoPowerContractTest {

    @Test
    void formedForgeRefillsThroughTheHostEvenWhileStopped() {
        AtomicInteger refills = new AtomicInteger();
        SpiritPowerAccess core = (SpiritPowerAccess) Proxy.newProxyInstance(
                SpiritPowerAccess.class.getClassLoader(), new Class<?>[]{SpiritPowerAccess.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "isEnabled" -> false;
                    case "tickBatteryToCacheFill" -> {
                        refills.incrementAndGet();
                        yield 10L;
                    }
                    default -> throw new AssertionError("Unexpected host call: " + method.getName());
                });
        KanayamahikoBehavior behavior = new KanayamahikoBehavior();
        assertTrue(behavior.usesCoreSocket());
        assertTrue(behavior.refillsCacheFromSocket());
        for (int tick = 0; tick < 20; tick++) {
            behavior.serverPassiveTick(null, null, null, core);
        }
        assertEquals(20, refills.get(), "声明供能方向还必须实际接通宿主补灵，停炉不应截断预充");
        assertEquals(0L, behavior.spiritOutRatePerSecond(null, null, null, core));
    }
}
