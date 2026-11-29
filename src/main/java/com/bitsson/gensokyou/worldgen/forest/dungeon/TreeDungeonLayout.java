package com.bitsson.gensokyou.worldgen.forest.dungeon;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

import java.util.Map;

/** Runtime attachment points only. The landmark generator owns all building geometry. */
public final class TreeDungeonLayout {
    public static final BlockPos TRIAL_CACHE = new BlockPos(12, 40, 0);
    public static final BlockPos RECORD_CACHE = new BlockPos(25, 57, 1);
    public static final BlockPos FIRST_DIAL = new BlockPos(22, 57, 1);
    public static final int GUARD_COUNT = 8;
    private static final BlockPos[] PERCHES = {
            new BlockPos(-9, 4, 7), new BlockPos(8, 7, -9),
            new BlockPos(-12, 28, 9), new BlockPos(10, 33, -8),
            new BlockPos(23, 57, -1), new BlockPos(34, 59, 1),
            new BlockPos(-15, 80, -10), new BlockPos(16, 80, 9)
    };
    private static final AABB[] ZONES = {
            new AABB(-32, 0, -32, 33, 18, 38),
            new AABB(-30, 18, -30, 31, 40, 31),
            new AABB(16, 48, -9, 43, 68, 11),
            new AABB(-26, 76, -26, 27, 98, 27)
    };

    private TreeDungeonLayout() {}

    public static BlockPos originFromCache(BlockPos pos, boolean main) {
        return pos.subtract(main ? TRIAL_CACHE : RECORD_CACHE);
    }

    public static BlockPos perch(int slot) {
        if (slot < 0 || slot >= GUARD_COUNT) throw new IllegalArgumentException("Invalid tree guard slot");
        return PERCHES[slot];
    }

    public static AABB zone(int slot, BlockPos origin) {
        return ZONES[slot / 2].move(origin.getX(), origin.getY(), origin.getZ());
    }

    /** Stable public quest hooks; no current interaction requires a quest. */
    public static Map<String, BlockPos> anchors(BlockPos origin) {
        return Map.of(
                "root_watermarks", origin.offset(-8, 2, 1),
                "broken_bridge", origin.offset(-5, 27, -1),
                "trial_entry", origin.offset(-12, 40, 0),
                "trial_reward", origin.offset(TRIAL_CACHE),
                "observation_record", origin.offset(RECORD_CACHE));
    }
}
