package com.bitsson.gensokyou.client.resident;

/** Deterministic local-day windows shared by ambient visuals and audio. */
public final class VillageAmbienceTime {
    public enum Period { DAY, DUSK, NIGHT, DAWN }
    private VillageAmbienceTime() {}
    public static Period at(long dayTime) {
        int time = (int) Math.floorMod(dayTime, 24_000L);
        if (time < 12_000) return Period.DAY;
        if (time < 13_000) return Period.DUSK;
        if (time < 23_000) return Period.NIGHT;
        return Period.DAWN;
    }
}
