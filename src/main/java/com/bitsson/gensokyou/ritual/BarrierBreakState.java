package com.bitsson.gensokyou.ritual;

import net.minecraft.nbt.CompoundTag;

/** Persistent visual event anchor. The paid, permanent latch remains on the core. */
public final class BarrierBreakState extends RitualBehaviorState {
    private static final String TAG_OPENING_START = "BarrierOpeningStart";
    public static final int OPENING_TICKS = 200;
    private long openingStart = -1;

    public long openingStart() { return openingStart; }

    public void begin(long gameTime) { openingStart = Math.max(0, gameTime); }

    public boolean opening(long gameTime) {
        return openingStart >= 0 && gameTime - openingStart < OPENING_TICKS;
    }

    @Override public void clear() { openingStart = -1; }

    @Override public boolean isEmpty() { return openingStart < 0; }

    @Override public void save(CompoundTag tag) {
        if (!isEmpty()) tag.putLong(TAG_OPENING_START, openingStart);
    }

    @Override public void load(CompoundTag tag) {
        openingStart = tag.contains(TAG_OPENING_START) ? Math.max(-1, tag.getLong(TAG_OPENING_START)) : -1;
    }
}
