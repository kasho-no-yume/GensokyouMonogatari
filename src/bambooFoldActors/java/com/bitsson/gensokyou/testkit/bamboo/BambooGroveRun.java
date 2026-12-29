package com.bitsson.gensokyou.testkit.bamboo;

import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.testkit.bamboo.BambooFoldWalk.Shot;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.GensokyoLayoutDensity;
import com.bitsson.gensokyou.worldgen.bamboo.BambooExitRoute;
import com.bitsson.gensokyou.worldgen.bamboo.BambooGrove;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;
import com.bitsson.gensokyou.worldgen.eientei.Eientei;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.List;

/** Fixed seed 424242. Exercise the real saved graph, active portal set and bamboo shader in two clients. */
final class BambooGroveRun {
    private static final Path METRICS = Path.of("metrics.csv");
    private static final StringBuilder rows = new StringBuilder();
    private static BambooPlan.Point east, west, south, north;
    private static BambooPlan.Path run;
    private static BambooPlan.Point diagonal, corner, known;
    private static BambooPlan.Path knownPath;
    private static BambooPlan.Path oblique;
    private static BlockPos roof;
    private static BambooExitRoute rabbitRoute;
    private static final StringBuilder failures = new StringBuilder();
    static final int RUN_TICKS = 320;
    static final double RUN_SPEED = .25;
    private static final BambooPlan.Point CONTROL = new BambooPlan.Point(1650, 2300.5);
    private static final BambooPlan.Point WOODS = new BambooPlan.Point(2896, 2300.5);

    private BambooGroveRun() {}

    static ServerLevel level(MinecraftServer server) { return server.getLevel(HakureiShrineLandmark.GENSOKYO_DIMENSION); }

    static void prepare(MinecraftServer server) throws IOException {
        var level = level(server);
        var plan = BambooGrove.plan(level);
        var xFace = select(plan, BambooPlan.Axis.X, 2160, 2615);
        var zFace = select(plan, BambooPlan.Axis.Z, 2304, 1928);
        east = new BambooPlan.Point(xFace.plane(), xFace.low() + 7.5);
        west = xFace.translate(east);
        south = new BambooPlan.Point(zFace.low() + 8.5, zFace.plane());
        north = zFace.translate(south);
        if (!plan.trace(east.add(-1, 0), 2, 0).end().equals(west.add(1, 0))
                || !plan.trace(south.add(0, -1), 0, 2).end().equals(north.add(0, 1))
                || !plan.trace(CONTROL, 16, 0).crossings().isEmpty()) throw new AssertionError("Invalid grove controls");
        run = plan.trace(east.add(-12.25, 0), RUN_SPEED * RUN_TICKS, 0);
        diagonal = east.add(-1, 7);
        corner = east.add(-1, 7.5);
        oblique = plan.trace(diagonal, 3, 2);
        var vertex = plan.trace(corner, 2, 2);
        var first = plan.faces().getFirst();
        known = new BambooPlan.Point(first.plane() + 8, (first.low() + first.high()) * .5);
        knownPath = plan.trace(known, -16, 0);
        if (knownPath.crossings().size() != 1 || knownPath.crossings().getFirst().index() != 0)
            throw new AssertionError("Bad face 0 control: " + knownPath);
        if (run.crossings().size() < 3 || oblique.crossings().size() != 2 || vertex.crossings().size() != 1
                || !plan.trace(oblique.end(), -3, -2).end().equals(diagonal)
                || !plan.trace(vertex.end(), -2, -2).end().equals(corner)) throw new AssertionError("Invalid multi-cut route");
        Files.writeString(Path.of("paths.txt"), "N=" + plan.nodeSizeChunks() + " east=" + east + " -> " + west + " south=" + south + " -> " + north
                + "\nORDINARY " + plan.trace(CONTROL, 16, 0) + "\nTHROUGH " + plan.trace(east.add(-1, 0), 2, 0)
                + "\nSOUTH " + plan.trace(south.add(0, -1), 0, 2)
                + "\nKNOWN " + knownPath
                + "\nDIAGONAL " + oblique + "\nCORNER " + vertex
                + "\nRUN " + run + "\n");
        Files.writeString(METRICS, "step,tick,x,y,z,faces,tracked,playerChunks,sentA,sentB,avgTickNs,tickNs,holders,postNs,loads,newChunks,peerChunks\n");
        var layout = GensokyoLayoutDensity.layoutOf(level.getChunkSource().randomState().sampler().continentalness());
        if (layout.regionAt((int) WOODS.x(), (int) WOODS.z()) != GensokyoLayout.Region.BAMBOO
                || layout.regionAt(3072, 2300) == GensokyoLayout.Region.BAMBOO) throw new AssertionError("Bad forest controls");
        plan.forEachExit(WOODS.x(), WOODS.z(), 40, id -> { throw new AssertionError("Ordinary control near " + id); });
        clear(level, 2894, 80, 2299, 2906, 102, 2301);
        // Clear two narrow marker lanes in an otherwise naturally generated forest.
        for (var point : List.of(east, west)) {
            int x = (int) point.x(), z = (int) point.z();
            clear(level, x - 14, 80, z - 2, x + 12, 102, z + 2);
            clear(level, x - 14, 26, z - 1, x + 12, 30, z + 1);
            for (int y = 80; y <= 84; y++) {
                level.setBlockAndUpdate(new BlockPos(x + 5, y, z),
                        (point == east ? Blocks.BLUE_CONCRETE : Blocks.LIME_CONCRETE).defaultBlockState());
                level.setBlockAndUpdate(new BlockPos(x - 5, y, z),
                        (point == west ? Blocks.YELLOW_CONCRETE : Blocks.RED_CONCRETE).defaultBlockState());
            }
        }
        for (var point : List.of(south, north)) {
            int x = (int) point.x(), z = (int) point.z();
            clear(level, x - 1, 80, z - 8, x + 1, 102, z + 9);
        }
        // Prepare the immediate landing pads before either client logs in. Subsequent movement, view
        // and readiness measurements use live tracking; there are no forced chunks in the world.
        var pads = new java.util.ArrayList<>(List.of(CONTROL, WOODS, east, west, south, north, oblique.end(), known,
                new BambooPlan.Point(1824, 2300), new BambooPlan.Point(3072, 2300)));
        for (var hit : run.crossings()) pads.add(hit.face().translate(hit.hit()));
        for (var pos : pads) {
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++)
                level.getChunk(((int) pos.x() >> 4) + dx, ((int) pos.z() >> 4) + dz);
        }
        // Look out across the eastern wall from an actual roof, within render distance of the forest.
        roof = new BlockPos(1836, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 1836, 2305), 2305);
        if (roof.getY() <= 80) throw new AssertionError("Missing estate roof");
        for (int y = 80; y <= 84; y++) level.setBlockAndUpdate(BlockPos.containing(east.x() - 6, y, east.z() + 1), Blocks.LIME_CONCRETE.defaultBlockState());
        for (int y = 98; y <= 102; y++) level.setBlockAndUpdate(BlockPos.containing(west.x() + 5, y, west.z()), Blocks.LIME_CONCRETE.defaultBlockState());
        level.setBlockAndUpdate(BlockPos.containing(west.x() + 2, 80, west.z() + 1), Blocks.TORCH.defaultBlockState());
        level.setBlockAndUpdate(BlockPos.containing(east.x() - 9, 80, east.z() + 2), Blocks.TORCH.defaultBlockState());
    }

    private static BambooPlan.Face select(BambooPlan plan, BambooPlan.Axis axis, int plane, int along) {
        return plan.faces().stream().filter(f -> f.axis() == axis && f.sign() > 0 && Math.hypot(f.dx(), f.dz()) > 256)
                .min(Comparator.comparingDouble(f -> Math.hypot(f.plane() - plane, f.low() + 8 - along))).orElseThrow();
    }

    private static void clear(ServerLevel level, int x, int y, int z, int xx, int yy, int zz) {
        for (var p : BlockPos.betweenClosed(x, y, z, xx, yy, zz)) {
            if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    static void observe(Shot shot, int tick, ServerLevel level, ServerPlayer a, ServerPlayer b,
                        long postNs, int loads, int generated) {
        var server = level.getServer();
        var times = server.getTickTimesNanos();
        rows.append(shot).append(',').append(tick).append(',').append(a.getX()).append(',').append(a.getY()).append(',').append(a.getZ())
                .append(',').append(LabServer.faces(a))
                .append(',').append(LabServer.tracked(level))
                .append(',').append(LabServer.chunks(a))
                .append(',').append(a.connection.getConnection().getAverageSentPackets())
                .append(',').append(b.connection.getConnection().getAverageSentPackets())
                .append(',').append(server.getAverageTickTimeNanos())
                .append(',').append(times[server.getTickCount() % times.length])
                .append(',').append(level.getChunkSource().getLoadedChunksCount())
                .append(',').append(postNs).append(',').append(loads).append(',').append(generated)
                .append(',').append(LabServer.chunks(b)).append('\n');
    }

    static String summary(Shot shot, ServerLevel level, ServerPlayer player) throws IOException {
        Files.writeString(METRICS, rows, StandardOpenOption.APPEND);
        rows.setLength(0);
        var expected = switch (shot) {
            case ORDINARY -> CONTROL.add(16, 0);
            case KNOWN -> knownPath.end();
            case KNOWN_BACK -> known;
            case APPROACH -> east.add(-.25, 0);
            case AT_FACE -> west;
            case ACROSS -> west.add(.25, 0);
            case CROWN_THROUGH -> west.add(1, 0);
            case DOUBLE, TURN -> diagonal;
            case SPLIT -> oblique.end();
            case CORNER -> corner;
            case PEER_THROUGH -> west.add(1, 0);
            case PEER_BACK -> east.add(-1, 0);
            case RUN -> run.end();
            case THROUGH, REPLAY -> west.add(1, 0);
            case BACK, REVERSE -> east.add(-1, 0);
            case FLY, BELOW -> west.add(2.75, 0);
            case FLY_BACK -> east.add(-12.25, 0);
            case SOUTH_THROUGH -> north.add(0, 1);
            case SOUTH_BACK -> south.add(0, -1);
            default -> null;
        };
        if (expected != null && expected.distance(new BambooPlan.Point(player.getX(), player.getZ())) > 1e-5) {
            failures.append(shot).append(" expected ").append(expected).append(" got ").append(player.position()).append('\n');
        }
        var plan = BambooGrove.plan(level);
        var point = new BambooPlan.Point(player.getX(), player.getZ());
        var probe = switch (shot) {
            case KNOWN_START, KNOWN_BACK -> plan.trace(point, -16, 0);
            case KNOWN -> plan.trace(point, 16, 0);
            case SOUTH, SOUTH_BACK -> plan.trace(point, 0, 2);
            case SOUTH_THROUGH -> plan.trace(point, 0, -2);
            case THROUGH, REPLAY, PEER_THROUGH, AT_FACE, ACROSS, CROWN_THROUGH, FLY, BELOW -> plan.trace(point, -4, 0);
            case DOUBLE, DIAGONAL, TURN -> plan.trace(point, 3, 2);
            case SPLIT -> plan.trace(point, -3, -2);
            case CORNER_START, CORNER -> plan.trace(point, 2, 2);
            default -> plan.trace(point, 16, 0);
        };
        var first = probe.crossings().isEmpty() ? null : probe.crossings().getFirst();
        // A reverse probe starting exactly on a cut has zero distance to its first hit.
        var beyond = first == null ? null : new Vec3(first.hit().x(), player.getY(), first.hit().z()).add(
                first.face().axis() == BambooPlan.Axis.X ? first.face().sign() * .001 : 0, 0,
                first.face().axis() == BambooPlan.Axis.Z ? first.face().sign() * .001 : 0);
        return " faces=" + LabServer.faces(player) + (first == null ? " ordinary" : " probe=" + first.index()
                + " ready=" + LabServer.ready(player, player.position(), beyond))
                + " flying=" + player.getAbilities().flying;
    }

    static void verify(ServerLevel level) {
        if (LabServer.tracked(level) != 0) throw new AssertionError("Leaked watches after logout");
        if (!failures.isEmpty()) throw new AssertionError("Bamboo run diverged from the saved graph:\n" + failures);
    }

    /** Solo natural-terrain walk, with no artificial clearings or markers. */
    static void rabbit(Shot shot, ServerLevel level, ServerPlayer player) {
        var plan = BambooGrove.plan(level);
        if (shot == Shot.RABBIT_WALK) return;
        if (shot == Shot.RABBIT_GATE) {
            var layout = GensokyoLayoutDensity.layoutOf(level.getChunkSource().randomState().sampler().continentalness());
            rabbitRoute = new BambooExitRoute(layout, plan);
            var gate = Eientei.SOUTH_GATE.south(6);
            put(level, player, gate.getX() + .5, gate.getY() + 1, gate.getZ() + .5, 0, 12);
            return;
        }
        if (shot == Shot.RABBIT_LEFT) {
            put(level, player, 3072, 100, 2300, 0, 12);
            return;
        }
        for (int i = 0; i < 64; i++) {
            var cell = shot == Shot.RABBIT_FOLD ? new Cell(134 + i % 8, 163 + i / 8)
                    : Cell.at((int) WOODS.x(), (int) WOODS.z()).offset(-i % 8, i / 8);
            int x = cell.x() * 16 + 8, z = cell.z() * 16 + 8;
            var step = rabbitRoute.step(x, z);
            if (step == null) continue;
            if (shot == Shot.RABBIT_FOLD && plan.neighbor(cell, step.axis(), step.sign()).equals(cell.offset(step.dx(), step.dz()))) continue;
            for (int j = -3; j <= 3; j++) {
                var p = new BlockPos(x + j * step.dz(), 80, z + j * step.dx());
                boolean open = true;
                for (int d = -3; d <= 3; d++) {
                    var ahead = p.offset(d * step.dx(), 1, d * step.dz());
                    if (!level.getBlockState(ahead).getCollisionShape(level, ahead).isEmpty()) open = false;
                }
                if (!open) continue;
                float yaw = (float) Math.toDegrees(Math.atan2(-step.dx(), step.dz()));
                put(level, player, p.getX() + .5, p.getY(), p.getZ() + .5, shot == Shot.RABBIT_BACK ? yaw + 180 : yaw, 12);
                return;
            }
        }
        throw new AssertionError("Missing rabbit observation site: " + shot);
    }

    static void stage(Shot shot, ServerLevel level, ServerPlayer a, ServerPlayer b) {
        switch (shot) {
            case WOODS -> { put(level, a, WOODS.x(), 80, WOODS.z(), -90, 0); put(level, b, WOODS.x() + 4.5, 80, WOODS.z(), 90, 0); }
            case COURT, RELEASE -> { put(level, a, CONTROL.x(), 112, CONTROL.z(), -90, 30); put(level, b, CONTROL.x(), 112, CONTROL.z() + 2, 90, 30); }
            case RUN_START -> put(level, a, east.x() - 12.25, 112, east.z(), -90, 0);
            case GROVE_ORIGINAL -> { put(level, a, east.x() - 1, 80, east.z(), -90, 0); put(level, b, east.x() + 1, 80, east.z(), 90, 0); }
            case GROVE_LINKED -> put(level, b, west.x() + 3.5, 80, west.z(), 90, 0);
            case PEER_START -> { put(level, b, east.x() - 1, 80, east.z(), -90, 0); put(level, a, west.x() + 3.5, 80, west.z(), 90, 0); }
            case SAME_EIGHT -> { put(level, a, east.x() - 14, 80, east.z() + 1, -90, 0); put(level, b, west.x() + 7, 80, west.z() + 2, 90, 0); }
            case FOLD_EIGHT -> put(level, a, east.x() - 3, 80, east.z(), -90, 0);
            case CANOPY -> put(level, a, east.x() - 3, 98, east.z(), -90, 0);
            case ABOVE -> put(level, a, east.x() - 3, 132, east.z(), -90, 82);
            case DIAGONAL -> put(level, a, diagonal.x(), 112, diagonal.z(), -56.31f, 0);
            case CORNER_START -> put(level, a, corner.x(), 112, corner.z(), -45, 0);
            case FLY_START, TUNNEL -> {
                int y = shot == Shot.TUNNEL ? 27 : 384;
                put(level, a, east.x() - 12.25, y, east.z(), -90, 0);
                put(level, b, west.x() + 6, y, west.z(), 90, 0);
            }
            case SOUTH -> { put(level, a, south.x(), 80, south.z() - 1, 0, 0); put(level, b, north.x(), 80, north.z() + 4, 180, 0); }
            case KNOWN_START -> put(level, a, known.x(), 112, known.z(), 90, 0);
            case JUNCTION -> put(level, a, east.x() - 3.5, 80, east.z() - 4, -135, 10);
            case JUNCTION_SIDE -> put(level, a, east.x() - 2.5, 80, east.z() - 4, -135, 10);
            case ROOF -> put(level, a, roof.getX() + .5, roof.getY(), roof.getZ() + .5, -56, 34);
            case ROOF_SCALE -> {
                // After the natural view, use three unobstructed, eye-height targets above the canopy.
                for (var pos : roofMarkers(roof)) {
                    for (int dy = 0; dy < 3; dy++) {
                        if (!level.isEmptyBlock(pos.above(dy))) throw new AssertionError("Obstructed roof target: " + pos);
                        level.setBlockAndUpdate(pos.above(dy), Blocks.LIME_CONCRETE.defaultBlockState());
                    }
                }
                put(level, a, roof.getX() + .5, roof.getY(), roof.getZ() + .5, -90, 0);
            }
            case OUTSIDE -> {
                for (var pos : roofMarkers(roof)) {
                    for (int dy = 0; dy < 3; dy++) level.removeBlock(pos.above(dy), false);
                }
                put(level, a, 3072, 92, 2300, 90, 27);
            }
            case DISCONNECT -> { put(level, a, east.x() - 1, 112, east.z(), -90, 0); put(level, b, east.x() - 1, 112, east.z() + 1, -90, 0); }
            default -> { }
        }
    }

    static List<BlockPos> roofMarkers(BlockPos feet) {
        return List.of(feet.offset(7, 0, -3), feet.offset(18, 0, 0), feet.offset(31, 0, 13));
    }

    private static void put(ServerLevel level, ServerPlayer p, double x, double y, double z, float yaw, float pitch) {
        p.teleportTo(level, x, y, z, yaw, pitch);
        p.connection.resetPosition();
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
    }
}
