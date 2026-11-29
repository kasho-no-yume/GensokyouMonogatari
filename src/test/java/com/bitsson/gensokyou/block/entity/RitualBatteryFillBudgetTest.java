package com.bitsson.gensokyou.block.entity;

import com.bitsson.gensokyou.ritual.FixedPointAccumulator;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RitualBatteryFillBudgetTest {

    @Test
    void twentyTicksTransferOneSecondOfPower() {
        FixedPointAccumulator carry = new FixedPointAccumulator();
        long total = 0L;
        for (int tick = 0; tick < 20; tick++) {
            total += RitualCoreBlockEntity.batteryToCacheFillBudget(carry, 64_000, Long.MAX_VALUE);
        }
        assertEquals(64_000L, total, "每 tick 搬整秒额度会错误地产生 20 倍吞吐");
        assertEquals(0L, carry.carry());
    }

    @Test
    void subUnitTickRatesAccumulateInsteadOfDisappearing() {
        FixedPointAccumulator carry = new FixedPointAccumulator();
        for (int tick = 0; tick < 19; tick++) {
            assertEquals(0L, RitualCoreBlockEntity.batteryToCacheFillBudget(carry, 1, 100L));
        }
        assertEquals(1L, RitualCoreBlockEntity.batteryToCacheFillBudget(carry, 1, 100L));
        assertEquals(0L, carry.carry());
    }

    @Test
    void fullCacheDoesNotBankUnusedQuotaForLater() {
        FixedPointAccumulator carry = new FixedPointAccumulator();
        assertEquals(3L, RitualCoreBlockEntity.batteryToCacheFillBudget(carry, 200, 3L));
        for (int tick = 0; tick < 40; tick++) {
            assertEquals(0L, RitualCoreBlockEntity.batteryToCacheFillBudget(carry, 200, 0L));
        }
        assertEquals(10L, RitualCoreBlockEntity.batteryToCacheFillBudget(carry, 200, 100L));
    }

    @Test
    void fractionalCarrySurvivesSaveAndReload() {
        FixedPointAccumulator beforeSave = new FixedPointAccumulator();
        assertEquals(0L, RitualCoreBlockEntity.batteryToCacheFillBudget(beforeSave, 7, 100L));
        FixedPointAccumulator afterLoad = new FixedPointAccumulator();
        afterLoad.setCarry(beforeSave.carry());
        assertEquals(0L, RitualCoreBlockEntity.batteryToCacheFillBudget(afterLoad, 7, 100L));
        assertEquals(1L, RitualCoreBlockEntity.batteryToCacheFillBudget(afterLoad, 7, 100L));
        assertEquals(50L, afterLoad.carry());
    }

    @Test
    void highestItemRateDoesNotOverflowTheTickBudget() {
        FixedPointAccumulator carry = new FixedPointAccumulator();
        long total = 0L;
        for (int tick = 0; tick < 20; tick++) {
            total += RitualCoreBlockEntity.batteryToCacheFillBudget(carry, Integer.MAX_VALUE, Long.MAX_VALUE);
        }
        assertEquals((long) Integer.MAX_VALUE, total);
    }
}
