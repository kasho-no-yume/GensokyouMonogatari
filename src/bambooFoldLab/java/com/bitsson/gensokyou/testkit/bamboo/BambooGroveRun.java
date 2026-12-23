package com.bitsson.gensokyou.testkit.bamboo;

import com.bitsson.gensokyou.bamboo.FoldFace;
import com.bitsson.gensokyou.bamboo.FoldGate;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.testkit.bamboo.BambooFoldWalk.Shot;
import com.bitsson.gensokyou.worldgen.bamboo.BambooGrove;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.chunk_loading.ImmPtlChunkTracking;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Fixed seed 424242. Exercise the real saved graph, active portal set and bamboo shader in two clients. */
final class BambooGroveRun {
    private static final Path METRICS = Path.of("metrics.csv");
    private static final StringBuilder rows = new StringBuilder();
    private static final double Z = 2615.5;

    private BambooGroveRun() {}

    static ServerLevel level(MinecraftServer server) { return server.getLevel(HakureiShrineLandmark.GENSOKYO_DIMENSION); }

    static void prepare(MinecraftServer server) throws IOException {
        var level = level(server);
        var plan = BambooGrove.plan(level);
        if (!plan.trace(new BambooPlan.Point(2159, Z), 2, 0).end().equals(new BambooPlan.Point(2353, Z))
                || !plan.trace(new BambooPlan.Point(1928.5, 2303), 0, 2).end().equals(new BambooPlan.Point(2408.5, 1601)))
            throw new AssertionError("Grove test paths changed");
        Files.writeString(METRICS, "step,tick,x,y,z,faces,tracked,playerChunks,sentA,sentB,avgTickNs\n");
        // Clear two narrow marker lanes in an otherwise naturally generated forest.
        for (int x : new int[]{2160, 2352, 2700}) {
            int z = x == 2700 ? 2732 : 2615;
            clear(level, x - 14, 80, z - 2, x + 12, 102, z + 2);
            if (x != 2700) clear(level, x - 14, 26, z - 1, x + 12, 30, z + 1);
            for (int y = 80; y <= 84; y++) {
                level.setBlockAndUpdate(new BlockPos(x + 5, y, z),
                        (x == 2160 ? Blocks.BLUE_CONCRETE : Blocks.LIME_CONCRETE).defaultBlockState());
                level.setBlockAndUpdate(new BlockPos(x - 5, y, z),
                        (x == 2352 ? Blocks.YELLOW_CONCRETE : Blocks.RED_CONCRETE).defaultBlockState());
            }
        }
        clear(level, 1927, 80, 2296, 1929, 102, 2313);
        clear(level, 2407, 80, 1592, 2409, 102, 1609);
        // Prepare the immediate landing pads before either client logs in. Subsequent movement, view
        // and readiness measurements use IP tracking; there are no forced chunks in the world.
        for (int[] pos : new int[][]{{2697,2732},{2159,2615},{2355,2615},{1928,2303},{2408,1604},{1712,2300},{3072,2300}}) {
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
                level.getChunk((pos[0] >> 4) + dx, (pos[1] >> 4) + dz);
        }
        for (int y = 80; y <= 84; y++) level.setBlockAndUpdate(new BlockPos(2154, y, 2616), Blocks.LIME_CONCRETE.defaultBlockState());
        level.setBlockAndUpdate(new BlockPos(2354, 80, 2616), Blocks.TORCH.defaultBlockState());
    }

    private static void clear(ServerLevel level, int x, int y, int z, int xx, int yy, int zz) {
        for (var p : BlockPos.betweenClosed(x, y, z, xx, yy, zz)) {
            if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    static void observe(Shot shot, int tick, ServerLevel level, ServerPlayer a, ServerPlayer b) {
        rows.append(shot).append(',').append(tick).append(',').append(a.getX()).append(',').append(a.getY()).append(',').append(a.getZ())
                .append(',').append(GlobalPortalStorage.getGlobalPortals(level).size())
                .append(',').append(ImmPtlChunkTracking.getLoadedChunkNum(level.dimension()))
                .append(',').append(ImmPtlChunkTracking.getPlayerInfo(a).loadedChunks)
                .append(',').append(a.connection.getConnection().getAverageSentPackets())
                .append(',').append(b.connection.getConnection().getAverageSentPackets())
                .append(',').append(level.getServer().getAverageTickTimeNanos()).append('\n');
    }

    static String summary(ServerLevel level, ServerPlayer player) throws IOException {
        Files.writeString(METRICS, rows, StandardOpenOption.APPEND);
        rows.setLength(0);
        var face = FoldFace.crossing(level, new Vec3(2159, 80, Z), new Vec3(2161, 80, Z));
        return " faces=" + GlobalPortalStorage.getGlobalPortals(level).size() + " ready=" + FoldGate.ready(player, face)
                + " flying=" + player.getAbilities().flying;
    }

    static void stage(Shot shot, ServerLevel level, ServerPlayer a, ServerPlayer b) {
        switch (shot) {
            case WOODS -> { put(level, a, 2697, 80, 2732.5, -90, 0); put(level, b, 2697, 80, 2735.5, 90, 0); }
            case GROVE_ORIGINAL -> { put(level, a, 2159, 80, Z, -90, 0); put(level, b, 2161, 80, Z, 90, 0); }
            case GROVE_LINKED -> put(level, b, 2355.5, 80, Z, 90, 0);
            case SAME_EIGHT -> { put(level, a, 2146, 80, Z + 1, -90, 0); put(level, b, 2359, 80, Z + 2, 90, 0); }
            case FOLD_EIGHT -> put(level, a, 2157, 80, Z, -90, 0);
            case CANOPY -> put(level, a, 2157, 98, Z, -90, 12);
            case ABOVE -> put(level, a, 2157, 132, Z, -90, 82);
            case FLY_START -> { put(level, a, 2147.75, 384, Z, -90, 0); put(level, b, 2358, 384, Z, 90, 0); }
            case TUNNEL -> { put(level, a, 2147.75, 27, Z, -90, 0); put(level, b, 2358, 27, Z, 90, 0); }
            case SOUTH -> { put(level, a, 1928.5, 80, 2303, 0, 0); put(level, b, 2408.5, 80, 1604, 180, 0); }
            case ROOF -> put(level, a, 1712, 90, 2300, -90, 12);
            case OUTSIDE -> put(level, a, 3072, 128, 2300, 90, 35);
            case RELEASE -> { put(level, a, 2697, 80, 2732.5, 0, 0); put(level, b, 2697, 80, 2734.5, 0, 0); }
            default -> { }
        }
    }

    private static void put(ServerLevel level, ServerPlayer p, double x, double y, double z, float yaw, float pitch) {
        p.teleportTo(level, x, y, z, yaw, pitch);
        p.connection.resetPosition();
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
    }
}
