package com.bitsson.gensokyou.testkit.bamboo;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.bamboo.FoldFace;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import qouteall.imm_ptl.core.api.PortalAPI;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Disposable flat world for the two parallel cuts in design §2. Only compiled with -PbambooFoldLab. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class BambooFoldScene {
    static final String ROLE = System.getProperty("gensokyou.bambooFoldLab", "");
    private static final Vec3 AB = new Vec3(16, 80, 8);
    private static final Vec3 CD = new Vec3(1040, 80, 520);

    private BambooFoldScene() {}

    static FoldFace eastFromA(Level level) {
        return FoldFace.crossing(level, AB.add(-1, 0, 0), AB.add(1, 0, 0));
    }

    @SubscribeEvent
    public static void setup(ServerStartedEvent event) throws IOException {
        if (!ROLE.equals("fixture") && !ROLE.equals("solo") && !ROLE.equals("server")) return;
        var server = event.getServer();
        try {
            var level = server.overworld();
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
            level.setDayTime(6000);
            if (BambooFoldWalk.GROVE) {
                BambooGroveRun.prepare(server);
                BambooFoldWalk.begin();
                return;
            }
            build(level, AB, Blocks.RED_CONCRETE, Blocks.BLUE_CONCRETE);
            build(level, CD, Blocks.YELLOW_CONCRETE, Blocks.LIME_CONCRETE);
            connect(level, AB, CD); // A east -> D west, D west -> A east
            connect(level, CD, AB); // C east -> B west, B west -> C east
            var faces = GlobalPortalStorage.getGlobalPortals(level);
            if (faces.size() != 4) throw new AssertionError("Expected four directed faces: " + faces);
            String report = "PASS " + roundTrip(faces, new Vec3(15.75, 80, 5.5), new Vec3(1040.75, 80, 517.5))
                    + "\n" + roundTrip(faces, new Vec3(1039.75, 80, 517.5), new Vec3(16.75, 80, 5.5));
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

    private static void connect(ServerLevel level, Vec3 from, Vec3 to) {
        Portal face = new Portal(Portal.ENTITY_TYPE, level);
        face.setOriginPos(from);
        // +Z cross +Y faces west. Keep the plane independent of the build ceiling.
        face.setOrientationAndSize(new Vec3(0, 0, 1), new Vec3(0, 1, 0), 16, 60_000_000);
        PortalAPI.setPortalTransformation(face, level.dimension(), to, null, 1);
        Portal reverse = PortalAPI.createReversePortal(face);
        face.portalTag = reverse.portalTag = FoldFace.TAG;
        PortalAPI.addGlobalPortal(level, face);
        PortalAPI.addGlobalPortal(level, reverse);
    }

    private static String roundTrip(List<Portal> faces, Vec3 start, Vec3 expected) {
        Vec3 end = cross(faces, start, 1);
        Vec3 back = cross(faces, end, -1);
        if (!end.equals(expected) || !back.equals(start)) {
            throw new AssertionError("Wrong destination or return: " + start + " -> " + end + " -> " + back);
        }
        return start + " -> " + end + " -> " + back;
    }

    private static Vec3 cross(List<Portal> faces, Vec3 start, int dx) {
        Vec3 end = start.add(dx, 0, 0);
        Vec3 result = null;
        for (var face : faces) {
            Vec3 hit = face.rayTrace(start, end);
            if (hit == null) continue;
            if (result != null) throw new AssertionError("Ambiguous face at " + hit);
            Vec3 remaining = end.subtract(hit);
            // The portal's quaternion round trip introduces sub-microblock tangential noise.
            // Check the signed normal component here and the exact final coordinates above.
            if (remaining.x != (dx > 0 ? 0.75 : -0.25) || Math.abs(remaining.z) > 1e-6 || remaining.y != 0) {
                throw new AssertionError("Wrong remainder: " + remaining);
            }
            result = face.transformPoint(hit).add(remaining);
        }
        if (result == null) throw new AssertionError("No crossing from " + start + " to " + end);
        return result;
    }
}
