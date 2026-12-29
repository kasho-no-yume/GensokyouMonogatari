package com.bitsson.gensokyou.testkit.bamboo;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.EnumSet;

/** Each observer acknowledges a rendered frame before the next scene is staged. Results are observations, not verdicts. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class BambooFoldWalk {
    static final boolean FLIGHT = Boolean.getBoolean("gensokyou.bambooFoldFlight");
    static final boolean GROVE = Boolean.getBoolean("gensokyou.bambooFoldGrove");
    static final boolean RABBITS = Boolean.getBoolean("gensokyou.bambooFoldRabbits");

    enum Shot {
        ORIGINAL(90), LINKED, STRAFE, PLACE, REMOVE, VISIBLE, PUSH, BREAK, HIDDEN, TRY_HIDDEN, PASS_HIDDEN,
        AD_START, AD_HALF, AD_THROUGH, AD_BACK, CB_START, CB_HALF, CB_THROUGH, CB_BACK,
        FAST_START(100), FAST, FAST_BACK, HIGH_START, HIGH,
        DEPART(200), COLD(290), RETURN, RESET(200), COLD_FAST(110),
        RESET_DELAY(200), DELAY(170), RECOVER, ENTITY_RESET(200), ENTITY_DELAY(150), ENTITY_RECOVER, LEAVE(200),
        WOODS(600), COURT(100), ORDINARY(80), RUN_START(300), RUN(BambooGroveRun.RUN_TICKS + 40),
        GROVE_ORIGINAL(480), GROVE_LINKED(440), GROVE_STEADY(1400), THROUGH, BACK, REPLAY, REVERSE,
        PEER_START(200), PEER_THROUGH, PEER_BACK,
        SAME_EIGHT(80), FOLD_EIGHT(80), APPROACH, AT_FACE, ACROSS, CANOPY(100), CROWN_THROUGH, ABOVE(60), FLY_START(180), FLY, FLY_BACK,
        TUNNEL(180), BELOW, DIAGONAL(200), DOUBLE, SPLIT, TURN, CORNER_START(80), CORNER,
        SOUTH(360), SOUTH_THROUGH, SOUTH_BACK, KNOWN_START(240), KNOWN(80), KNOWN_BACK(80),
        JUNCTION(240), JUNCTION_SIDE, ROOF(540), ROOF_SCALE(100),
        OUTSIDE(420), RELEASE(300), DISCONNECT(180),
        RABBIT_GATE(220), RABBIT_WALK(100), RABBIT_WOODS(220), RABBIT_BACK(220), RABBIT_FOLD(480), RABBIT_LEFT(100);

        final int ticks;
        Shot() { this(36); }
        Shot(int ticks) { this.ticks = ticks; }
    }

    static final Shot[] SHOTS = (RABBITS ? EnumSet.range(Shot.RABBIT_GATE, Shot.RABBIT_LEFT)
            : GROVE ? EnumSet.range(Shot.WOODS, Shot.DISCONNECT) : FLIGHT ? EnumSet.range(Shot.FAST_START, Shot.LEAVE)
            : EnumSet.range(Shot.ORIGINAL, Shot.CB_BACK)).toArray(Shot[]::new);
    private static final BlockPos B = new BlockPos(16, 81, 5);
    private static final BlockPos D = new BlockPos(1040, 81, 517);
    private static final BlockPos MARKER = new BlockPos(1041, 80, 517);
    private static final Path STEP = Path.of("step.txt");
    private static final Path REPORT = Path.of("observations.txt");
    private static int index = -1;
    private static int waiting;
    private static boolean running;
    private static long tickStart;
    private static int loads, generated;

    private BambooFoldWalk() {}

    static void begin() throws IOException {
        Files.deleteIfExists(Path.of("a.ack"));
        Files.deleteIfExists(Path.of("b.ack"));
        Files.writeString(STEP, "WAIT");
        running = true;
    }

    @SubscribeEvent
    public static void loaded(ChunkEvent.Load event) {
        if (GROVE && event.getLevel() instanceof ServerLevel level && level == BambooGroveRun.level(level.getServer())) {
            loads++;
            if (event.isNewChunk()) generated++;
        }
    }

    // Vanilla tallies its ring before Post. Include the watch updates in a second measurement.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void start(ServerTickEvent.Pre event) {
        if (GROVE) tickStart = System.nanoTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(ServerTickEvent.Post event) throws IOException {
        if (!running) return;
        var server = event.getServer();
        if (++waiting > (GROVE ? 12000 : 3600)) {
            Gensokyou.LOGGER.error("[BAMBOO] Timed out at step {}", index);
            server.halt(false);
            running = false;
            return;
        }
        var players = server.getPlayerList();
        boolean pair = server.isDedicatedServer();
        var a = players.getPlayerByName("FoldA");
        var b = players.getPlayerByName("FoldB");
        if (GROVE && index == SHOTS.length) {
            if (a != null || b != null || waiting < 160) return;
            running = false;
            server.halt(false);
            BambooGroveRun.verify(BambooGroveRun.level(server));
            Files.writeString(REPORT, "DONE\n", StandardOpenOption.APPEND);
            return;
        }
        if (GROVE && index >= 0 && (a == null || b == null)) throw new AssertionError("Lost actor during " + SHOTS[index]);
        if (a == null || (pair && b == null)) return;
        var level = GROVE || RABBITS ? BambooGroveRun.level(server) : server.overworld();
        if (GROVE && index >= 0) BambooGroveRun.observe(SHOTS[index], waiting, level, a, b,
                System.nanoTime() - tickStart, loads, generated);
        if (FLIGHT && index >= 0) {
            var chunks = level.getChunkSource();
            String line = SHOTS[index] + " " + waiting + " " + a.getX() + " " + a.getY() + " " + a.getZ()
                    + " " + a.getAbilities().flying + " " + (chunks.getChunkNow(65, 32) != null)
                    + " " + LabServer.watched(a)
                    + " " + LabServer.chunks(a)
                    + " " + LabServer.tracked(level) + " " + chunks.getLoadedChunksCount()
                    + " " + server.getAverageTickTimeNanos() + " " + LabServer.ready(a, new net.minecraft.world.phys.Vec3(15, 80, 8), new net.minecraft.world.phys.Vec3(17, 80, 8));
            Files.writeString(Path.of("loading.txt"), line + "\n", StandardOpenOption.APPEND);
            if (waiting == 80 && SHOTS[index] == Shot.FAST_START) {
                Gensokyou.LOGGER.info("[BAMBOO] shared watches A={} B={} tickets={}", LabServer.chunks(a), LabServer.chunks(b), LabServer.tracked(level));
            }
        }
        if (waiting % 5 != 0) return;
        if (index >= 0) {
            Shot current = SHOTS[index];
            if (!captured("a", current) || (pair && !captured("b", current))) return;
            String row = current + " A=" + a.position() + (pair ? " B=" + b.position() : "")
                    + (RABBITS ? " biome=" + level.getBiome(a.blockPosition()).unwrapKey().orElseThrow().location()
                    : GROVE ? BambooGroveRun.summary(current, level, switch (current) {
                        case PEER_START, PEER_THROUGH, PEER_BACK -> b;
                        default -> a;
                    }) : FLIGHT ? " flying=" + a.getAbilities().flying
                    : " wallB=" + level.getBlockState(B).getBlock() + " wallD=" + level.getBlockState(D).getBlock()
                    + " marker=" + level.getBlockState(MARKER).getBlock()) + " loaded=" + level.getChunkSource().getLoadedChunksCount();
            Gensokyou.LOGGER.info("[BAMBOO] {}", row);
            Files.writeString(REPORT, row + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }
        waiting = 0;
        if (++index == SHOTS.length) {
            Files.writeString(STEP, "DONE");
            if (GROVE) return; // wait for both TCP disconnects while their watches are live
            running = false;
            if (pair) server.halt(false);
            Files.writeString(REPORT, "DONE\n", StandardOpenOption.APPEND);
            return;
        }
        if (RABBITS) BambooGroveRun.rabbit(SHOTS[index], level, a);
        else if (GROVE) BambooGroveRun.stage(SHOTS[index], level, a, b);
        else stage(SHOTS[index], level, a, b);
        Files.writeString(STEP, SHOTS[index].name());
    }

    private static boolean captured(String player, Shot shot) throws IOException {
        Path ack = Path.of(player + ".ack");
        return Files.exists(ack) && Files.readString(ack).equals(shot.name());
    }

    // Teleports only position actors before independent trials. Crossing and collision use client movement.
    private static void stage(Shot shot, ServerLevel level, ServerPlayer a, ServerPlayer b) throws IOException {
        switch (shot) {
            case ORIGINAL -> {
                a.connection.teleport(15, 80, 5.5, -90, 0);
                if (b != null) b.connection.teleport(17, 80, 5.5, 90, 0);
            }
            case LINKED -> {
                if (b != null) b.connection.teleport(1041, 80, 517.5, 90, 0);
            }
            case PLACE, REMOVE -> {
                a.connection.teleport(15, 80, 5.5, -90, b == null ? (shot == Shot.PLACE ? 32 : 27) : 14);
                if (b != null) b.connection.teleport(1043.5, 80, 517.5, 90, shot == Shot.PLACE ? 39 : 32);
                (b == null ? a : b).setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TORCH));
            }
            case VISIBLE, HIDDEN, AD_START, CB_START -> {
                level.setBlockAndUpdate(MARKER, Blocks.AIR.defaultBlockState());
                wall(level, B, shot == Shot.HIDDEN ? Blocks.BLUE_CONCRETE : Blocks.AIR);
                wall(level, D, shot == Shot.VISIBLE ? Blocks.LIME_CONCRETE : Blocks.AIR);
                if (shot == Shot.CB_START) {
                    a.connection.teleport(1039, 80, 517.5, -90, 0);
                    if (b != null) b.connection.teleport(19.5, 80, 5.5, 90, 0);
                } else {
                    a.connection.teleport(15, 80, 5.5, -90, 0);
                    if (b != null) b.connection.teleport(1043.5, 80, 517.5, 90, 0);
                }
            }
            case FAST_START, HIGH_START -> {
                if (shot == Shot.FAST_START) {
                    Files.writeString(Path.of("loading.txt"),
                            "step tick x y z flying DFull DWatched playerChunks trackedChunks chunkHolders avgTickNs ADReady\n");
                }
                int y = shot == Shot.FAST_START ? 81 : 384;
                flyAt(a, 3.75, y, 5.5, -90);
                flyAt(b, 1046, y, 517.5, 90);
            }
            case ENTITY_RESET -> {
                flyAt(a, -176.25, 81, 5.5, -90);
                flyAt(b, 1046, 81, 517.5, 90);
            }
            case DEPART, RESET, RESET_DELAY, LEAVE -> {
                double x = shot == Shot.LEAVE ? -5000.25 : shot == Shot.RESET_DELAY ? -48.25 : -176.25;
                flyAt(a, x, 81, 5.5, -90);
                flyAt(b, shot == Shot.LEAVE ? x : -176.25, 81, 12.5, -90);
            }
            default -> { }
        }
    }

    private static void flyAt(ServerPlayer actor, double x, double y, double z, float yaw) {
        actor.connection.teleport(x, y, z, yaw, 0);
        actor.connection.resetPosition();
        actor.getAbilities().flying = true;
        actor.onUpdateAbilities();
    }

    private static void wall(ServerLevel level, BlockPos center, Block block) {
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(0, -1, -1), center.offset(0, 1, 1))) {
            level.setBlockAndUpdate(pos, block.defaultBlockState());
        }
    }
}
