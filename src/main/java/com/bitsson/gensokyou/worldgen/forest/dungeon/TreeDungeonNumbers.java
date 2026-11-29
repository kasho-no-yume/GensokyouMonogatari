package com.bitsson.gensokyou.worldgen.forest.dungeon;

/** Initial playtest values; combat tuning belongs in code, not a second server config. */
public final class TreeDungeonNumbers {
    public static final float BEAM_DAMAGE = 6;
    public static final int BEAM_HIT_COOLDOWN = 10;
    public static final int MAIN_MEMORY_FRAGMENTS = 8;
    public static final int MAIN_YEN = 12;

    private TreeDungeonNumbers() {}

    public static double guardHealth(int slot) { return 24 + slot / 2 * 8; }
    public static double guardDamage(int slot) { return 6 + slot / 2; }
    public static int guardInterval(int slot) { return 64 - slot / 2 * 8; }
}
