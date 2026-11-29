package com.bitsson.gensokyou.client;

import com.bitsson.gensokyou.config.GensokyouClientConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 构建器冲突红框按批暂存；打包仪式产生的红框另按来源方块分组，以便移除时定向清理。
 */
public final class ClientRitualConflictState {

    private static final Map<BlockPos, Long> CONFLICTS = new HashMap<>();
    private static final MigrationConflictGroups MIGRATION_CONFLICTS = new MigrationConflictGroups();

    private ClientRitualConflictState() {
    }

    /** 服务端下发新一批冲突坐标：整体替换，按配置秒数计算过期刻。 */
    public static void update(List<BlockPos> positions) {
        CONFLICTS.clear();
        Minecraft minecraft = Minecraft.getInstance();
        long now = minecraft.level == null ? 0L : minecraft.level.getGameTime();
        long ttl = GensokyouClientConfig.BUILDER_OUTLINE_SECONDS.get() * 20L;
        long expire = now + ttl;
        for (BlockPos pos : positions) {
            CONFLICTS.put(pos.immutable(), expire);
        }
    }

    public static void updateMigration(BlockPos source, List<BlockPos> positions) {
        Minecraft minecraft = Minecraft.getInstance();
        long now = minecraft.level == null ? 0L : minecraft.level.getGameTime();
        long ttl = GensokyouClientConfig.BUILDER_OUTLINE_SECONDS.get() * 20L;
        MIGRATION_CONFLICTS.update(source, positions, now, ttl);
    }

    public static void clearMigration(BlockPos source) {
        MIGRATION_CONFLICTS.clear(source);
    }

    /** 当前仍在有效期内的冲突坐标（渲染阶段调用，顺带清理过期项）。 */
    public static Map<BlockPos, Long> active() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return Map.of();
        }
        long now = minecraft.level.getGameTime();
        CONFLICTS.values().removeIf(expire -> expire <= now);
        Map<BlockPos, Long> active = new HashMap<>(CONFLICTS);
        MIGRATION_CONFLICTS.active(now).forEach((pos, expires) -> active.merge(pos, expires, Math::max));
        return active;
    }
}
