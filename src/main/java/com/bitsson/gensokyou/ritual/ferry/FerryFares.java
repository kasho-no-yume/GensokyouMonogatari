package com.bitsson.gensokyou.ritual.ferry;

import net.minecraft.core.GlobalPos;

import static com.bitsson.gensokyou.config.GensokyouServerConfig.*;

/** Immutable tariff snapshot; the server re-quotes before it commits a trip. */
public record FerryFares(long unit, long maximum, long cross) {
    public static FerryFares current() {
        return new FerryFares(FERRY_UNIT_COST.get(), FERRY_LOCAL_CAP.get(), FERRY_CROSS_COST.get());
    }

    public long price(GlobalPos from, GlobalPos to) {
        if (!from.dimension().equals(to.dimension())) return cross;
        double distance = Math.sqrt(from.pos().distSqr(to.pos()));
        return Math.min(maximum, (long) Math.ceil(Math.sqrt(distance)) * unit);
    }
}
