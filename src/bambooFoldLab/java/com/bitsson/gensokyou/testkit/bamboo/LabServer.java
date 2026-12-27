package com.bitsson.gensokyou.testkit.bamboo;

import com.bitsson.gensokyou.bamboo.FoldFace;
import com.bitsson.gensokyou.bamboo.FoldGate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.api.PortalAPI;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;
import qouteall.imm_ptl.core.chunk_loading.ImmPtlChunkTracking;

import java.util.List;

final class LabServer {
    static boolean watched(ServerPlayer p) { return ImmPtlChunkTracking.isPlayerWatchingChunk(p, p.level().dimension(), 65, 32); }
    static int chunks(ServerPlayer p) { return ImmPtlChunkTracking.getPlayerInfo(p).loadedChunks; }
    static int tracked(ServerLevel level) { return ImmPtlChunkTracking.getLoadedChunkNum(level.dimension()); }
    static int faces(ServerPlayer p) { return GlobalPortalStorage.getGlobalPortals(p.level()).size(); }
    static boolean ready(ServerPlayer p, Vec3 from, Vec3 to) { return FoldGate.ready(p, FoldFace.crossing(p.level(), from, to)); }

    static String connect(ServerLevel level, Vec3 AB, Vec3 CD) {
        pair(level, AB, CD); // A east -> D west, D west -> A east
        pair(level, CD, AB); // C east -> B west, B west -> C east
        var faces = GlobalPortalStorage.getGlobalPortals(level);
        if (faces.size() != 4) throw new AssertionError("Expected four directed faces: " + faces);
        return "PASS " + roundTrip(faces, new Vec3(15.75, 80, 5.5), new Vec3(1040.75, 80, 517.5))
                + "\n" + roundTrip(faces, new Vec3(1039.75, 80, 517.5), new Vec3(16.75, 80, 5.5));
    }

    private static void pair(ServerLevel level, Vec3 from, Vec3 to) {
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
