package com.bitsson.gensokyou.testkit.bamboo;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Disposable flat world for the two parallel cuts in design §2. Shared by both opt-in suites. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class BambooFoldScene {
    static final String ROLE = System.getProperty("gensokyou.bambooFoldLab", "");
    private static final Vec3 AB = new Vec3(16, 80, 8);
    private static final Vec3 CD = new Vec3(1040, 80, 520);

    private BambooFoldScene() {}

    @SubscribeEvent
    public static void setup(ServerStartedEvent event) throws IOException {
        if (!ROLE.equals("fixture") && !ROLE.equals("solo") && !ROLE.equals("server")) return;
        var server = event.getServer();
        try {
            var level = server.overworld();
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
            level.setDayTime(6000);
            if (BambooFoldWalk.RABBITS) {
                BambooFoldWalk.begin();
                return;
            }
            if (BambooFoldWalk.GROVE) {
                BambooGroveRun.prepare(server);
                BambooFoldWalk.begin();
                return;
            }
            build(level, AB, Blocks.RED_CONCRETE, Blocks.BLUE_CONCRETE);
            build(level, CD, Blocks.YELLOW_CONCRETE, Blocks.LIME_CONCRETE);
            String report = LabServer.connect(level, AB, CD);
            Files.writeString(Path.of("geometry.txt"), report);
            Gensokyou.LOGGER.info("[BAMBOO] {}", report);
            if (!ROLE.equals("fixture")) BambooFoldWalk.begin();
        } finally {
            if (ROLE.equals("fixture")) server.halt(false);
        }
    }

    private static void build(ServerLevel level, Vec3 cut, Block west, Block east) {
        BlockPos base = BlockPos.containing(cut).below();
        for (int x = -16; x < 16; x++) {
            for (int z = -8; z < 8; z++) {
                Block floor = z == -3 ? (x < 0 ? west : east) : Blocks.SMOOTH_STONE;
                level.setBlock(base.offset(x, 0, z), floor.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        // A clear lane at z=5.5, with a near post and a more distant colour panel on each side.
        for (int y = 1; y <= 4; y++) {
            for (int x : new int[]{-3, 2, -9, 8}) {
                int z = x == -3 || x == 2 ? -1 : 1;
                level.setBlock(base.offset(x, y, z), (x < 0 ? west : east).defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        for (int x : new int[]{-2, 1}) {
            level.setBlock(base.offset(x, 0, -5), Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
            for (int y = 1; y <= 6; y++) {
                level.setBlock(base.offset(x, y, -5), Blocks.BAMBOO.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

}
