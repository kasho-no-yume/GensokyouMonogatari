package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.worldgen.bamboo.BambooGrove;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import qouteall.imm_ptl.core.api.PortalAPI;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;

import java.util.HashMap;
import java.util.List;

/** The IP global list is a working set. Keep all four sides alive until the last observer leaves. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class FoldPortals {
    private FoldPortals() {}

    @SubscribeEvent public static void start(ServerStartedEvent event) {
        clear(event.getServer().getLevel(HakureiShrineLandmark.GENSOKYO_DIMENSION));
    }

    @SubscribeEvent public static void stop(ServerStoppingEvent event) {
        clear(event.getServer().getLevel(HakureiShrineLandmark.GENSOKYO_DIMENSION));
    }

    private static void clear(ServerLevel level) {
        if (level == null) return;
        for (Portal portal : List.copyOf(GlobalPortalStorage.getGlobalPortals(level))) {
            if (FoldFace.GROVE.equals(portal.portalTag)) PortalAPI.removeGlobalPortal(level, portal);
        }
    }

    @SubscribeEvent
    public static void tick(LevelTickEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var plan = BambooGrove.plan(level);
        if (plan == null) return;
        var active = new HashMap<BambooPlan.Face, Portal>();
        for (Portal p : GlobalPortalStorage.getGlobalPortals(level)) {
            if (FoldFace.GROVE.equals(p.portalTag)) active.put(new FoldFace(p).geometry(), p);
        }
        if (!level.players().isEmpty()) {
            var faces = plan.faces();
            for (int i = 0; i < faces.size(); i += 4) {
                var a = faces.get(i);
                var b = faces.get(i + 2);
                int radius = active.containsKey(a) ? 144 : 112;
                boolean needed = false;
                for (ServerPlayer player : level.players()) {
                    if (near(a, player.position(), radius) || near(b, player.position(), radius)) {
                        needed = true;
                        break;
                    }
                }
                if (!needed) continue;
                for (int j = 0; j < 4; j++) {
                    var face = faces.get(i + j);
                    if (active.remove(face) == null) spawn(level, face);
                }
            }
        }
        for (var portal : active.values()) PortalAPI.removeGlobalPortal(level, portal);
    }

    private static boolean near(BambooPlan.Face face, Vec3 point, int radius) {
        double along = face.axis().along(point.x, point.z);
        return Math.abs(face.axis().normal(point.x, point.z) - face.plane()) <= radius
                && along >= face.low() - radius && along <= face.high() + radius;
    }

    private static void spawn(ServerLevel level, BambooPlan.Face face) {
        boolean x = face.axis() == BambooPlan.Axis.X;
        double middle = (face.low() + face.high()) * 0.5;
        Vec3 pos = new Vec3(x ? face.plane() : middle, 80, x ? middle : face.plane());
        var portal = new Portal(Portal.ENTITY_TYPE, level);
        portal.setOriginPos(pos);
        portal.setOrientationAndSize(x ? new Vec3(0, 0, face.sign()) : new Vec3(-face.sign(), 0, 0),
                new Vec3(0, 1, 0), face.high() - face.low(), 60_000_000);
        PortalAPI.setPortalTransformation(portal, level.dimension(), pos.add(face.dx(), 0, face.dz()), null, 1);
        portal.portalTag = FoldFace.GROVE;
        PortalAPI.addGlobalPortal(level, portal);
    }
}
