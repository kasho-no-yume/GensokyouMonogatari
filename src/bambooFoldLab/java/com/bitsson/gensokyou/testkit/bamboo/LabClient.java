package com.bitsson.gensokyou.testkit.bamboo;

import com.bitsson.gensokyou.bamboo.FoldClientGate;
import com.bitsson.gensokyou.bamboo.FoldFace;
import qouteall.imm_ptl.core.block_manipulation.BlockManipulationClient;
import qouteall.imm_ptl.core.miscellaneous.IPortalInitialScreen;
import qouteall.imm_ptl.core.render.context_management.RenderStates;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;
import qouteall.imm_ptl.core.ducks.IEWorldRenderer;
import qouteall.imm_ptl.core.render.ImmPtlViewArea;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class LabClient {
    static boolean initial(Minecraft mc) { return mc.screen instanceof IPortalInitialScreen; }
    static float partial(Minecraft mc) { return RenderStates.getPartialTick(); }
    static HitResult remote(Minecraft mc) { return BlockManipulationClient.remoteHitResult; }
    static boolean ready(Minecraft mc) {
        var face = FoldFace.crossing(mc.level, new Vec3(15, 80, 8), new Vec3(17, 80, 8));
        return face != null && FoldClientGate.ready(face);
    }
    static String details(Minecraft mc) {
        String row = "";
        for (var portal : GlobalPortalStorage.getGlobalPortals(mc.level)) {
            var face = new FoldFace(portal);
            if (!FoldFace.matches(portal) || face.direction() < 0 || portal.getDistanceToNearestPointInPortal(mc.player.position()) > 20) continue;
            row += " ready=" + FoldClientGate.ready(face);
            if (((IEWorldRenderer) mc.levelRenderer).ip_getBuiltChunkStorage() instanceof ImmPtlViewArea area) {
                for (var dest : face.columns(false)) {
                    row += " " + dest + ":" + mc.level.hasChunk(dest.x, dest.z);
                    for (int y = 4; y <= 6; y++) {
                        var section = area.rawGet(dest.x, y, dest.z);
                        row += section == null ? "-" : section.getCompiled() == net.minecraft.client.renderer.chunk.SectionRenderDispatcher.CompiledSection.UNCOMPILED
                                ? (section.hasAllNeighbors() ? "U" : "N") : "C";
                    }
                }
            }
        }
        return row;
    }
}
